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
     * {@code document} rebuilt: the chars between replacements copied, each replacement's text written. A replacement
     * that starts before the end of the one before it (the same duplicate attribute removed twice) is applied as
     * WordPress applies it: the copy before it then runs from the end of the earlier one to as many chars before the
     * end of the document as the two overlap, or is empty.
     */
    String apply(String document) {
        int n = document.length();
        long size = n + (deltas.length == 0 ? 0 : deltas[deltas.length - 1]);
        StringBuilder out = new StringBuilder((int) Math.min(Integer.MAX_VALUE - 16, Math.max(16, size)));
        int copied = 0;
        for (Replacement r : sorted) {
            if (r.start() >= copied) {
                out.append(document, copied, r.start());
            } else {
                int end = n - (copied - r.start());
                if (end > copied) {
                    out.append(document, copied, end);
                }
            }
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
     * Where {@code span} of the old document is in the new one, as WordPress moves a bookmark: a replacement that ends
     * at or before the span's start moves the whole span; one that ends at or before the span's end, inside it,
     * changes its length; one that covers the whole span releases it, which gives null. A replacement that starts
     * inside the span and ends after it leaves the end where it is. Only overlapping replacements (an attribute removed
     * more than once) can move a start or a length below zero; each is then 0.
     */
    HtmlSpan shift(HtmlSpan span) {
        long start = span.start();
        long end = span.end();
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
        start = Math.max(0, start);
        return new HtmlSpan((int) start, (int) Math.max(0, end - start));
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
