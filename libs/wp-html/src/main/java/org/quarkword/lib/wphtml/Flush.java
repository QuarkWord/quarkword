package org.quarkword.lib.wphtml;

import java.util.ArrayList;
import java.util.List;

/**
 * Applies queued replacements to a document in one pass and tells where offsets and bookmark spans move. Replacements
 * are ordered by start, then by their text in code-point order (the byte order of the UTF-8 text), then by the
 * replaced length; the sort is stable.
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
     * Applies the replacements to {@code document}, in place. Replacements never overlap: a tag's attributes have
     * distinct spans, new attributes are insertions at the end of the tag name, a name's duplicates are queued once
     * per tag, and the content between two tags or the text after a closer is queued only once every earlier edit
     * has been applied. Such a text replacement may cover later tags; moving on to the next token applies it first
     * (the processor's after-tag flush), so no edit is ever queued inside it.
     */
    void apply(Text document) {
        document.apply(sorted);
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
     * Where {@code span} of the old document is in the new one, as WordPress moves a bookmark: a replacement that
     * starts at or before the span's start moves the start by its length change, and one that ends at or before the
     * span's end changes the end by it. A span that starts inside a replacement, or at its start, and ends before
     * the replacement's end is released, which gives null; so is a span whose start would fall before the start of
     * the document, which a content replacement can cause for a bookmark ending exactly where the replaced content
     * ends (WordPress keeps that bookmark at a negative offset, where a later seek reads the text from the end of the
     * document). A span that ends exactly where a replacement ends is kept and moved, so it can point into the new
     * text, as WordPress's does.
     */
    HtmlSpan shift(HtmlSpan span) {
        long head = 0;
        long tail = 0;
        for (Replacement r : sorted) {
            if (span.end() < r.start()) {
                break;
            }
            if (span.start() >= r.start() && span.end() < r.end()) {
                return null;
            }
            if (span.start() >= r.start()) {
                head += r.delta();
            }
            if (span.end() >= r.end()) {
                tail += r.delta();
            }
        }
        long start = span.start() + head;
        long length = span.length() + tail - head;
        if (start < 0 || length < 0) {
            return null;
        }
        return new HtmlSpan((int) start, (int) length);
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
