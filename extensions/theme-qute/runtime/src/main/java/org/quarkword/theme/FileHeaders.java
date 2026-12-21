package org.quarkword.theme;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * WordPress's {@code get_file_data}: the header comment of a theme's {@code style.css} or of a pattern file.
 *
 * <p>Only the first 8,192 bytes of a file are read. A header line has the form {@code Name: value}, at the start of a
 * line, after an optional {@code <?php} or {@code <?} (with spaces or tabs before it) and any run of spaces, tabs,
 * {@code /}, {@code *}, {@code #} and {@code @}. The work is done on bytes, as WordPress does; each value is then read
 * as UTF-8, where every byte sequence that is not UTF-8 reads as {@code ?}, which is how WordPress's JSON output prints
 * it.
 */
public final class FileHeaders {

    /** How many bytes of a file are read. */
    public static final int READ_LIMIT = 8192;

    private static final byte CR = '\r';
    private static final byte LF = '\n';

    private FileHeaders() {}

    /**
     * The values of headers (key -> header name, e.g. "Name" -> "Theme Name") in the first 8,192 bytes of file: CR
     * and CRLF read as LF; a header starts a line, after an optional "<?php" or "<?" and any run of spaces, tabs, '/',
     * '*', '#', '@'; its name matches ignoring ASCII case, then ':'; the value is the rest of the line cut at the first
     * "*&#47;" or "?>" with the whitespace before it, trimmed; only the first matching line counts; a missing header
     * gives "". Bytes are read as UTF-8, a cut multi-byte sequence as WordPress reads it.
     *
     * <p>The answer has the keys of {@code headers} in their order. A null file reads as empty; a null header name
     * matches nothing. Never throws for any input.
     */
    public static Map<String, String> read(byte[] file, Map<String, String> headers) {
        if (headers == null || headers.isEmpty()) {
            return Map.of();
        }
        byte[] data = file == null ? new byte[0] : Arrays.copyOf(file, Math.min(file.length, READ_LIMIT));
        for (int i = 0; i < data.length; i++) {
            if (data[i] == CR) {
                data[i] = LF;
            }
        }
        int[] lineStarts = lineStarts(data);
        Map<String, String> values = new LinkedHashMap<>();
        for (Map.Entry<String, String> header : headers.entrySet()) {
            String name = header.getValue();
            values.put(header.getKey(), name == null ? "" : value(data, lineStarts, ascii(name)));
        }
        return Collections.unmodifiableMap(values);
    }

    private static int[] lineStarts(byte[] data) {
        int count = 1;
        for (byte b : data) {
            if (b == LF) {
                count++;
            }
        }
        int[] starts = new int[count];
        int n = 1;
        for (int i = 0; i < data.length; i++) {
            if (data[i] == LF) {
                starts[n++] = i + 1;
            }
        }
        return starts;
    }

    /** The header name as bytes: its UTF-8 encoding, compared byte by byte with ASCII letters folded. */
    private static byte[] ascii(String name) {
        return name.getBytes(StandardCharsets.UTF_8);
    }

    private static String value(byte[] data, int[] lineStarts, byte[] name) {
        for (int line = 0; line < lineStarts.length; line++) {
            int start = lineStarts[line];
            int end = line + 1 < lineStarts.length ? lineStarts[line + 1] - 1 : data.length;
            int valueStart = match(data, start, end, name);
            if (valueStart >= 0) {
                return cleanup(data, valueStart, end);
            }
        }
        return "";
    }

    /**
     * Where the value starts when the line {@code [start, end)} holds the header, else -1. The optional opening tag is
     * tried first, then the line without it, as a backtracking match would.
     */
    private static int match(byte[] data, int start, int end, byte[] name) {
        int afterTag = openingTag(data, start, end, true);
        if (afterTag >= 0) {
            int found = afterMarks(data, afterTag, end, name);
            if (found >= 0) {
                return found;
            }
        }
        afterTag = openingTag(data, start, end, false);
        if (afterTag >= 0) {
            int found = afterMarks(data, afterTag, end, name);
            if (found >= 0) {
                return found;
            }
        }
        return afterMarks(data, start, end, name);
    }

    /** After spaces or tabs and {@code <?php} (or {@code <?} when {@code php} is false), or -1. */
    private static int openingTag(byte[] data, int start, int end, boolean php) {
        int i = start;
        while (i < end && (data[i] == ' ' || data[i] == '\t')) {
            i++;
        }
        if (i + 1 >= end || data[i] != '<' || data[i + 1] != '?') {
            return -1;
        }
        i += 2;
        if (!php) {
            return i;
        }
        if (i + 3 > end || lower(data[i]) != 'p' || lower(data[i + 1]) != 'h' || lower(data[i + 2]) != 'p') {
            return -1;
        }
        return i + 3;
    }

    /** After a run of comment marks, the header name and ':' (trying every shorter run as well), or -1. */
    private static int afterMarks(byte[] data, int from, int end, byte[] name) {
        int marks = from;
        while (marks < end && isMark(data[marks])) {
            marks++;
        }
        for (int at = marks; at >= from; at--) {
            int after = at + name.length;
            if (after < end && data[after] == ':' && sameName(data, at, name)) {
                return after + 1;
            }
        }
        return -1;
    }

    private static boolean isMark(byte b) {
        return b == ' ' || b == '\t' || b == '/' || b == '*' || b == '#' || b == '@';
    }

    private static boolean sameName(byte[] data, int at, byte[] name) {
        for (int i = 0; i < name.length; i++) {
            if (lower(data[at + i]) != lower(name[i])) {
                return false;
            }
        }
        return true;
    }

    private static int lower(byte b) {
        return b >= 'A' && b <= 'Z' ? b + ('a' - 'A') : b & 0xff;
    }

    /**
     * The value after the colon: empty when nothing or only "0" follows it (WordPress tests the text for truth before
     * cleaning it), else cut at the first "*&#47;" or "?>" with the whitespace before it, then trimmed as PHP's trim
     * does.
     */
    private static String cleanup(byte[] data, int from, int end) {
        if (end == from || (end - from == 1 && data[from] == '0')) {
            return "";
        }
        int stop = end;
        for (int i = from; i + 1 < end; i++) {
            if ((data[i] == '*' && data[i + 1] == '/') || (data[i] == '?' && data[i + 1] == '>')) {
                stop = i;
                while (stop > from && isPcreSpace(data[stop - 1])) {
                    stop--;
                }
                break;
            }
        }
        int first = from;
        while (first < stop && isPhpTrimmed(data[first])) {
            first++;
        }
        int last = stop;
        while (last > first && isPhpTrimmed(data[last - 1])) {
            last--;
        }
        return Utf8.decode(data, first, last);
    }

    /** PCRE's {@code \s} without the Unicode flag. */
    private static boolean isPcreSpace(byte b) {
        return b == ' ' || b == '\t' || b == '\n' || b == 0x0B || b == '\f' || b == '\r';
    }

    /** The bytes PHP's trim removes by default. */
    private static boolean isPhpTrimmed(byte b) {
        return b == ' ' || b == '\t' || b == '\n' || b == '\r' || b == 0 || b == 0x0B;
    }

    /** UTF-8 decoding that writes each maximal invalid subpart as {@code ?}. */
    static final class Utf8 {

        private Utf8() {}

        static String decode(byte[] data, int from, int to) {
            StringBuilder out = new StringBuilder(to - from);
            int i = from;
            while (i < to) {
                int b = data[i] & 0xff;
                if (b < 0x80) {
                    out.append((char) b);
                    i++;
                    continue;
                }
                int length;
                int low = 0x80;
                int high = 0xBF;
                if (b >= 0xC2 && b <= 0xDF) {
                    length = 2;
                } else if (b >= 0xE0 && b <= 0xEF) {
                    length = 3;
                    if (b == 0xE0) {
                        low = 0xA0;
                    } else if (b == 0xED) {
                        high = 0x9F;
                    }
                } else if (b >= 0xF0 && b <= 0xF4) {
                    length = 4;
                    if (b == 0xF0) {
                        low = 0x90;
                    } else if (b == 0xF4) {
                        high = 0x8F;
                    }
                } else {
                    out.append('?');
                    i++;
                    continue;
                }
                int codePoint = b & (0xFF >> (length + 1));
                int j = i + 1;
                boolean complete = true;
                for (int k = 1; k < length; k++, j++) {
                    int next = j < to ? data[j] & 0xff : -1;
                    int min = k == 1 ? low : 0x80;
                    int max = k == 1 ? high : 0xBF;
                    if (next < min || next > max) {
                        complete = false;
                        break;
                    }
                    codePoint = (codePoint << 6) | (next & 0x3F);
                }
                if (complete) {
                    out.appendCodePoint(codePoint);
                } else {
                    out.append('?');
                }
                i = j;
            }
            return out.toString();
        }
    }
}
