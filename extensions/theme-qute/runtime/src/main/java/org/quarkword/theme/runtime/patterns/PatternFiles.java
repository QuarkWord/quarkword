package org.quarkword.theme.runtime.patterns;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import org.quarkword.blocks.BlockPattern;
import org.quarkword.blocks.HeaderList;
import org.quarkword.theme.FileHeaders;
import org.quarkword.theme.runtime.ThemeFileOrder;

/**
 * A theme's pattern files, as WordPress reads a theme's {@code patterns/*.php} files: every {@code .html} file under
 * the theme's {@code patterns} folder, at any depth, except in a folder named {@code CVS}, {@code node_modules},
 * {@code vendor} or {@code bower_components}, in WordPress's order ({@link #ORDER}). A plain {@code .html} file
 * holds its header in a leading {@code <!-- ... -->} comment and its block markup after it; a {@code .qute.html}
 * file holds its header in a leading Qute comment <code>{! ... !}</code> and is rendered by the theme engine each
 * time its markup is read.
 *
 * <p>The header is read as WordPress reads a pattern file's ({@link FileHeaders#read}: the first 8,192 bytes,
 * {@code Name: value} lines, the name in any case, the first such line only), with WordPress's pattern rules:
 * <ul>
 *   <li>a value on the comment's closing line ends before the closer ({@code -->}, or <code>!}</code> in a Qute
 *       file) and the white space before it, as WordPress cuts {@code *}{@code /} in a PHP file;
 *   <li>{@code Slug} and {@code Title} are required: empty, missing or {@code 0}, the file is not a pattern;
 *   <li>a slug holding anything but ASCII letters, digits, {@code /}, {@code _}, {@code -} and the characters between
 *       {@code Z} and {@code a} ({@code [ \ ] ^ _} and the backtick) is warned about and registered as it is;
 *   <li>{@code Description} is always set ({@code ""} when missing);
 *   <li>the other headers are left out when empty or {@code 0}; {@code Viewport Width} is the integer PHP reads at
 *       the start of the text ({@code 1200px} is 1200, {@code abc} 0, {@code 1e3} 1000, beyond PHP's integers the
 *       largest or smallest one, but 0 for an exponent past a float's range such as {@code 1e999});
 *       {@code Inserter} is true only for {@code yes} or {@code true} in any case;
 *       {@code Categories}, {@code Keywords}, {@code Block Types}, {@code Post Types} and {@code Template Types} are
 *       split on commas and white space, the empty pieces and the pieces {@code 0} dropped and duplicates kept (a
 *       value of separators only is an empty list); each piece keeps the key WordPress's PHP array gives it, its
 *       place among the non-empty pieces, so a dropped {@code 0} leaves a gap.
 * </ul>
 */
public final class PatternFiles {

    /** The folder of a theme's pattern files. */
    public static final String FOLDER = "patterns";

    private static final String PREFIX = FOLDER + "/";
    private static final String HTML = ".html";
    private static final String QUTE = ".qute.html";
    private static final String OPEN = "<!--";
    private static final String CLOSE = "-->";

    /** The header keys and the names a file writes them under, as WordPress names them. */
    static final Map<String, String> HEADERS = headers();

    private PatternFiles() {}

    private static Map<String, String> headers() {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("title", "Title");
        headers.put("slug", "Slug");
        headers.put("description", "Description");
        headers.put("viewportWidth", "Viewport Width");
        headers.put("inserter", "Inserter");
        headers.put("categories", "Categories");
        headers.put("keywords", "Keywords");
        headers.put("blockTypes", "Block Types");
        headers.put("postTypes", "Post Types");
        headers.put("templateTypes", "Template Types");
        return headers;
    }

    /** Whether the theme file at {@code path} (relative to its theme) is a pattern file. */
    public static boolean isPatternFile(String path) {
        return path != null
                && path.startsWith(PREFIX)
                && path.endsWith(HTML)
                && !ThemeFileOrder.inSkippedFolder(path.substring(PREFIX.length()));
    }

    /**
     * Pattern files in WordPress's order ({@code WP_Theme::scandir}): by name within each folder, byte by byte, a
     * folder's files where the folder's name sorts ({@code sub/a.html} before {@code sub-a.html}).
     */
    public static final Comparator<String> ORDER = ThemeFileOrder.PATHS;

    /** Whether the theme file at {@code path} is a pattern written in Qute. */
    public static boolean isQute(String path) {
        return isPatternFile(path) && path.endsWith(QUTE);
    }

    /**
     * One pattern file's pattern, as its header gives it.
     *
     * @param body the markup of a plain {@code .html} file: its text after the leading comment's {@code -->} and one
     *     line end ({@code \n} or {@code \r\n}), or its whole text without such a comment; empty for a Qute file,
     *     whose markup is its rendering
     */
    public record Pattern(
            String slug,
            String title,
            String description,
            Optional<Long> viewportWidth,
            Optional<Boolean> inserter,
            Optional<HeaderList> categories,
            Optional<HeaderList> keywords,
            Optional<HeaderList> blockTypes,
            Optional<HeaderList> postTypes,
            Optional<HeaderList> templateTypes,
            boolean qute,
            String body) {

        /** The registry's pattern, its markup given by {@code content} each time it is read; no {@code source}. */
        public BlockPattern blockPattern(Supplier<String> content) {
            BlockPattern.Builder builder =
                    BlockPattern.builder(slug, title, content).description(description);
            viewportWidth.ifPresent(builder::viewportWidth);
            inserter.ifPresent(builder::inserter);
            categories.ifPresent(builder::categories);
            keywords.ifPresent(builder::keywords);
            blockTypes.ifPresent(builder::blockTypes);
            postTypes.ifPresent(builder::postTypes);
            templateTypes.ifPresent(builder::templateTypes);
            return builder.build();
        }
    }

    /**
     * What a pattern file gives: its pattern, or why it is not one ({@code problem}); and what is worth a warning.
     */
    public record Parsed(Optional<Pattern> pattern, Optional<String> problem, Optional<String> warning) {}

    /** The pattern of the file at {@code path} with the content {@code bytes}, or why it is not one. Never throws. */
    public static Parsed parse(String path, byte[] bytes) {
        byte[] data = bytes == null ? new byte[0] : bytes;
        Map<String, String> header =
                closed(FileHeaders.read(data, HEADERS), path != null && path.endsWith(QUTE) ? "!}" : CLOSE);
        String slug = header.getOrDefault("slug", "");
        if (empty(slug)) {
            return new Parsed(Optional.empty(), Optional.of("the pattern has no Slug"), Optional.empty());
        }
        String title = header.getOrDefault("title", "");
        if (empty(title)) {
            return new Parsed(Optional.empty(), Optional.of("the pattern has no Title"), Optional.empty());
        }
        Optional<String> warning = validSlug(slug)
                ? Optional.empty()
                : Optional.of("the pattern slug \"" + slug + "\" holds characters WordPress warns about;"
                        + " it is registered as it is");
        boolean qute = path != null && path.endsWith(QUTE);
        Pattern pattern = new Pattern(
                slug,
                title,
                header.getOrDefault("description", ""),
                present(header, "viewportWidth").map(PatternFiles::phpInt),
                present(header, "inserter").map(PatternFiles::inserter),
                present(header, "categories").map(PatternFiles::list),
                present(header, "keywords").map(PatternFiles::list),
                present(header, "blockTypes").map(PatternFiles::list),
                present(header, "postTypes").map(PatternFiles::list),
                present(header, "templateTypes").map(PatternFiles::list),
                qute,
                qute ? "" : body(new String(data, StandardCharsets.UTF_8)));
        return new Parsed(Optional.of(pattern), Optional.empty(), warning);
    }

    /** The values, each cut before {@code closer} and the white space before it, as WordPress cuts a PHP closer. */
    private static Map<String, String> closed(Map<String, String> header, String closer) {
        Map<String, String> values = new LinkedHashMap<>();
        header.forEach((key, value) -> {
            int at = value.indexOf(closer);
            if (at >= 0) {
                int end = at;
                while (end > 0 && isSpace(value.charAt(end - 1))) {
                    end--;
                }
                value = value.substring(0, end);
            }
            values.put(key, value);
        });
        return values;
    }

    private static boolean isSpace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == 0x0B || c == '\f';
    }

    /**
     * The markup of a plain pattern file's text: after the leading {@code <!-- ... -->} comment and one line end; the
     * whole text when it does not start with such a comment.
     */
    static String body(String text) {
        if (!text.startsWith(OPEN)) {
            return text;
        }
        int close = text.indexOf(CLOSE, OPEN.length());
        if (close < 0) {
            return text;
        }
        int start = close + CLOSE.length();
        if (text.startsWith("\r\n", start)) {
            start += 2;
        } else if (text.startsWith("\n", start)) {
            start += 1;
        }
        return text.substring(start);
    }

    /** What PHP calls empty for a header's text. */
    private static boolean empty(String value) {
        return value.isEmpty() || value.equals("0");
    }

    private static Optional<String> present(Map<String, String> header, String key) {
        String value = header.getOrDefault(key, "");
        return empty(value) ? Optional.empty() : Optional.of(value);
    }

    /** WordPress's slug check: {@code ^[A-z0-9/_-]+$} on the bytes. */
    static boolean validSlug(String slug) {
        for (int i = 0; i < slug.length(); i++) {
            char c = slug.charAt(i);
            boolean ok = (c >= 'A' && c <= 'z') || (c >= '0' && c <= '9') || c == '/' || c == '-';
            if (!ok) {
                return false;
            }
        }
        return !slug.isEmpty();
    }

    /** {@code yes} or {@code true} in any ASCII case. */
    private static boolean inserter(String value) {
        String lower = asciiLower(value);
        return lower.equals("yes") || lower.equals("true");
    }

    private static String asciiLower(String value) {
        StringBuilder lower = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            lower.append(c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c);
        }
        return lower.toString();
    }

    /**
     * The value split on runs of commas and white space (space, tab, line ends, vertical tab, form feed), duplicates
     * kept, as WordPress keeps it in a PHP array: each piece keyed by its place among the non-empty pieces, and a piece
     * {@code 0} dropped with its key, so {@code a, 0, b} keeps {@code a} at 0 and {@code b} at 2. A value whose pieces
     * are all dropped is an empty list.
     */
    static HeaderList list(String value) {
        List<String> pieces = new ArrayList<>();
        List<Integer> keys = new ArrayList<>();
        int key = 0;
        int start = 0;
        for (int i = 0; i <= value.length(); i++) {
            if (i == value.length() || separator(value.charAt(i))) {
                String piece = value.substring(start, i);
                if (!piece.isEmpty()) {
                    if (!piece.equals("0")) {
                        pieces.add(piece);
                        keys.add(key);
                    }
                    key++;
                }
                start = i + 1;
            }
        }
        return new HeaderList(pieces, keys);
    }

    private static boolean separator(char c) {
        return c == ',' || c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == 0x0B || c == '\f';
    }

    /**
     * PHP's integer cast of a text: the number at its start after white space ({@code 12px} is 12, {@code abc} 0); a
     * decimal or exponent form is read as a float and cut toward zero ({@code 12.7} is 12, {@code 1e3} 1000); past
     * PHP's integers, the largest or smallest one; a float past its own range ({@code 1e999}) is 0, as PHP casts an
     * infinite float.
     */
    static long phpInt(String value) {
        int i = 0;
        int n = value.length();
        while (i < n
                && (value.charAt(i) == ' '
                        || value.charAt(i) == '\t'
                        || value.charAt(i) == '\n'
                        || value.charAt(i) == '\r'
                        || value.charAt(i) == 0x0B
                        || value.charAt(i) == '\f')) {
            i++;
        }
        int start = i;
        if (i < n && (value.charAt(i) == '+' || value.charAt(i) == '-')) {
            i++;
        }
        int digits = i;
        while (i < n && isDigit(value.charAt(i))) {
            i++;
        }
        boolean integer = true;
        int intDigits = i - digits;
        int fraction = 0;
        if (i < n && value.charAt(i) == '.') {
            int dot = i + 1;
            int j = dot;
            while (j < n && isDigit(value.charAt(j))) {
                j++;
            }
            fraction = j - dot;
            if (intDigits + fraction > 0) {
                integer = false;
                i = j;
            }
        }
        if (intDigits + fraction == 0) {
            return 0;
        }
        if (i < n && (value.charAt(i) == 'e' || value.charAt(i) == 'E')) {
            int j = i + 1;
            if (j < n && (value.charAt(j) == '+' || value.charAt(j) == '-')) {
                j++;
            }
            int expDigits = j;
            while (j < n && isDigit(value.charAt(j))) {
                j++;
            }
            if (j > expDigits) {
                integer = false;
                i = j;
            }
        }
        String number = value.substring(start, i);
        if (integer) {
            try {
                return Long.parseLong(number.startsWith("+") ? number.substring(1) : number);
            } catch (NumberFormatException e) {
                return number.startsWith("-") ? Long.MIN_VALUE : Long.MAX_VALUE;
            }
        }
        double parsed;
        try {
            parsed = Double.parseDouble(number);
        } catch (NumberFormatException e) {
            return 0;
        }
        if (Double.isInfinite(parsed)) {
            // PHP casts an infinite float to 0
            return 0;
        }
        // a cast toward zero, the largest or smallest integer past the range
        return (long) parsed;
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }
}
