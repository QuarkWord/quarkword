package org.quarkword.lib.wphtml;

import java.util.List;

/**
 * The document a processor reads and edits: the input string until the first edit, then a buffer with a gap, so that
 * applying edits costs their size plus the distance from the previous edits, not the length of the document. A walk
 * that edits as it goes forward, as the balanced-tag methods do after each element, thus stays linear; the whole text
 * is copied only by {@link #toString()}, which keeps its result until the next edit.
 *
 * <p>The methods mirror those of {@link String} that the tokenizer uses, with the same results.
 */
final class Text implements CharSequence {

    /** The whole text while it has never been edited; null afterwards. */
    private String string;
    /** After the first edit: the text is {@code buf[0, gapStart)} followed by {@code buf[gapEnd, buf.length)}. */
    private char[] buf;

    private int gapStart;
    private int gapEnd;
    /** {@link #toString()} of the edited text; null when an edit came after it. */
    private String cache;

    private Text(String string) {
        this.string = string;
    }

    static Text of(String string) {
        return new Text(string);
    }

    @Override
    public int length() {
        return string != null ? string.length() : buf.length - (gapEnd - gapStart);
    }

    @Override
    public char charAt(int index) {
        if (string != null) {
            return string.charAt(index);
        }
        if (index < 0 || index >= length()) {
            throw new StringIndexOutOfBoundsException(index);
        }
        return index < gapStart ? buf[index] : buf[index + (gapEnd - gapStart)];
    }

    /** {@link String#indexOf(int, int)}. */
    int indexOf(char c, int from) {
        if (string != null) {
            return string.indexOf(c, from);
        }
        int i = Math.max(from, 0);
        for (; i < gapStart; i++) {
            if (buf[i] == c) {
                return i;
            }
        }
        int gap = gapEnd - gapStart;
        for (int p = i + gap; p < buf.length; p++) {
            if (buf[p] == c) {
                return p - gap;
            }
        }
        return -1;
    }

    /** {@link String#indexOf(String, int)} for a non-empty {@code s}. */
    int indexOf(String s, int from) {
        if (string != null) {
            return string.indexOf(s, from);
        }
        char first = s.charAt(0);
        int last = length() - s.length();
        for (int i = indexOf(first, from); i >= 0 && i <= last; i = indexOf(first, i + 1)) {
            if (startsWith(s, i)) {
                return i;
            }
        }
        return -1;
    }

    /** {@link String#startsWith(String, int)}. */
    boolean startsWith(String prefix, int at) {
        if (string != null) {
            return string.startsWith(prefix, at);
        }
        if (at < 0 || at > length() - prefix.length()) {
            return false;
        }
        for (int i = 0; i < prefix.length(); i++) {
            if (charAt(at + i) != prefix.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    /** {@link String#substring(int, int)}. */
    String substring(int start, int end) {
        if (string != null) {
            return string.substring(start, end);
        }
        if (start < 0 || end > length() || start > end) {
            throw new StringIndexOutOfBoundsException("begin " + start + ", end " + end + ", length " + length());
        }
        if (end <= gapStart) {
            return new String(buf, start, end - start);
        }
        int gap = gapEnd - gapStart;
        if (start >= gapStart) {
            return new String(buf, start + gap, end - start);
        }
        return new StringBuilder(end - start)
                .append(buf, start, gapStart - start)
                .append(buf, gapEnd, end - gapStart)
                .toString();
    }

    @Override
    public CharSequence subSequence(int start, int end) {
        return substring(start, end);
    }

    /** The whole text; the same string until the next edit (the input itself while nothing was edited). */
    @Override
    public String toString() {
        if (string != null) {
            return string;
        }
        if (cache == null) {
            cache = new StringBuilder(length())
                    .append(buf, 0, gapStart)
                    .append(buf, gapEnd, buf.length - gapEnd)
                    .toString();
        }
        return cache;
    }

    /**
     * Applies {@code sorted}, replacements of the current text ordered by start that do not overlap, each in turn:
     * the gap moves to it, the replaced chars join the gap and the new text fills it.
     */
    void apply(List<Replacement> sorted) {
        if (sorted.isEmpty()) {
            return;
        }
        if (string != null) {
            buf = string.toCharArray();
            gapStart = buf.length;
            gapEnd = buf.length;
            string = null;
        }
        cache = null;
        long shift = 0;
        for (Replacement r : sorted) {
            moveGap((int) (r.start() + shift));
            gapEnd += r.length();
            String text = r.text();
            ensureGap(text.length());
            text.getChars(0, text.length(), buf, gapStart);
            gapStart += text.length();
            shift += r.delta();
        }
    }

    private void moveGap(int at) {
        if (at < gapStart) {
            int n = gapStart - at;
            System.arraycopy(buf, at, buf, gapEnd - n, n);
            gapStart = at;
            gapEnd -= n;
        } else if (at > gapStart) {
            int n = at - gapStart;
            System.arraycopy(buf, gapEnd, buf, gapStart, n);
            gapStart += n;
            gapEnd += n;
        }
    }

    /** Makes the gap hold at least {@code need} chars, growing the buffer by half its needed size at least. */
    private void ensureGap(int need) {
        if (gapEnd - gapStart >= need) {
            return;
        }
        long size = (long) length() + need;
        long capacity = Math.min(Integer.MAX_VALUE - 16L, Math.max(16L, size + size / 2));
        if (capacity < size) {
            throw new OutOfMemoryError("document too large: " + size + " chars");
        }
        char[] grown = new char[(int) capacity];
        int tail = buf.length - gapEnd;
        System.arraycopy(buf, 0, grown, 0, gapStart);
        System.arraycopy(buf, gapEnd, grown, grown.length - tail, tail);
        gapEnd = grown.length - tail;
        buf = grown;
    }
}
