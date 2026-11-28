package org.quarkword.lib.wphtml;

import java.util.ArrayList;
import java.util.List;

/**
 * Applies queued replacements to a document in one pass. Replacements are ordered by start, then by their text in
 * code-point order (the byte order of the UTF-8 text), then by the replaced length; the sort is stable.
 */
final class Flush {

    private final List<Replacement> sorted;
    /** For each replacement in {@link #sorted}, the total length change of it and every one before it. */
    private final long[] deltas;

    Flush(List<Replacement> replacements) {
        this.sorted = new ArrayList<>(replacements);
        sorted.sort(Flush::compare);
        this.deltas = new long[sorted.size()];
        long total = 0;
        for (int i = 0; i < sorted.size(); i++) {
            total += sorted.get(i).delta();
            deltas[i] = total;
        }
    }

    /**
     * {@code document} rebuilt: the chars between replacements copied, each replacement's text written. Replacements
     * never overlap: a tag's attributes have distinct spans, new attributes are insertions at the end of the tag
     * name, and a name's duplicates are queued once per tag.
     */
    String apply(String document) {
        int n = document.length();
        long size = n + (deltas.length == 0 ? 0 : deltas[deltas.length - 1]);
        StringBuilder out = new StringBuilder((int) Math.min(Integer.MAX_VALUE - 16, Math.max(16, size)));
        int copied = 0;
        for (Replacement r : sorted) {
            out.append(document, copied, r.start());
            out.append(r.text());
            copied = r.end();
        }
        out.append(document, copied, n);
        return out.toString();
    }

    /** Where {@code offset} of the old document is in the new one: moved by every replacement that starts before. */
    int shift(int offset) {
        int lo = 0;
        int hi = sorted.size();
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (sorted.get(mid).start() < offset) {
                lo = mid + 1;
            } else {
                hi = mid;
            }
        }
        return lo == 0 ? offset : (int) (offset + deltas[lo - 1]);
    }

    /**
     * Where {@code span} of the old document is in the new one, as WordPress moves a bookmark; equal to WordPress's
     * for replacements inside one tag, which are the only ones the processor queues. A replacement that ends at or
     * before the span's start moves the whole span; one that ends at or before the span's end, inside it, changes its
     * length; one that covers the whole span and more releases it, which gives null (a token span never lies inside
     * an attribute's span, so no bookmark is released in practice). A replacement that starts inside the span and
     * ends after it leaves the end where it is.
     */
    HtmlSpan shift(HtmlSpan span) {
        int start = span.start();
        int end = span.end();
        for (Replacement r : sorted) {
            if (r.start() <= span.start() && r.end() >= span.end() && r.length() > 0) {
                return null;
            }
            if (r.end() <= span.start()) {
                start += r.delta();
                end += r.delta();
            } else if (r.end() <= span.end()) {
                end += r.delta();
            }
        }
        return new HtmlSpan(start, end - start);
    }

    private static int compare(Replacement a, Replacement b) {
        if (a.start() != b.start()) {
            return Integer.compare(a.start(), b.start());
        }
        int byText = compareCodePoints(a.text(), b.text());
        return byText != 0 ? byText : Integer.compare(a.length(), b.length());
    }

    /**
     * Compares two strings by code point, which for well-formed text is the byte order of their UTF-8 forms: a
     * supplementary character sorts after U+E000 to U+FFFF, unlike {@link String#compareTo}.
     */
    static int compareCodePoints(String a, String b) {
        int n = Math.min(a.length(), b.length());
        for (int i = 0; i < n; i++) {
            char x = a.charAt(i);
            char y = b.charAt(i);
            if (x != y) {
                return Integer.compare(codePointOrder(x), codePointOrder(y));
            }
        }
        return Integer.compare(a.length(), b.length());
    }

    /** Moves surrogates above U+E000 to U+FFFF, so that comparing chars compares code points. */
    private static int codePointOrder(char c) {
        if (c < 0xD800) {
            return c;
        }
        return c <= 0xDFFF ? c + 0x2000 : c - 0x800;
    }
}
