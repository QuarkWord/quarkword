package org.quarkword.importwxr.runtime;

import java.lang.Character.UnicodeScript;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Points the URLs of imported attachments at their new files, exactly: only an attachment's original URL and the
 * sub-size names of that very file change, where WordPress's importer runs an unbounded text replace over every post of
 * the site.
 *
 * <p>For an entry {@code …/2019/03/photo.png → …/2019/03/photo-1.png}:
 *
 * <ul>
 *   <li>{@code …/2019/03/photo.png} becomes {@code …/2019/03/photo-1.png};
 *   <li>a sub-size, {@code …/2019/03/photo-300x200.png} (the full original name, then {@code -WxH} with 1 to 5 digits
 *       each, then the same extension, in the same directory), becomes {@code …/2019/03/photo-1-300x200.png};
 *   <li>{@code …/2019/03/photo2.png}, {@code …/2019/03/photo.png.bak} and another file {@code …/2019/03/photo-1.png}
 *       are not touched.
 * </ul>
 *
 * <p>WordPress names the sub-sizes of a scaled or rotated upload after the file it was made from: the attachment is
 * {@code photo-scaled.jpg}, its sub-sizes are {@code photo-1024x683.jpg}. So for an entry whose name ends in {@code
 * -scaled} or {@code -rotated}, {@code photo-WxH.jpg} maps to the new attachment's sub-size as well, unless another
 * entry is {@code photo.jpg} itself, which then owns those names.
 *
 * <p>URLs are found in plain form and in the escaped-slash form of JSON ({@code http:\/\/…}), which is written back
 * escaped. A match starts at the URL's scheme and must end where the file name ends: at a character that cannot be part
 * of a URL path (a quote, a space, {@code ?}, {@code #}, {@code &}, a bracket, a comma, …), at sentence punctuation
 * ({@code .}, {@code !}, {@code :} or {@code *} not followed by more of a name, as in "see …/photo.png."), at
 * non-ASCII punctuation, or, after a name with an extension, at CJK text. A longer name therefore never matches a
 * shorter entry.
 * The text is walked once along a trie of the old URLs: linear in the text, whatever the number of entries.
 *
 * <p>After {@link BaseUrlRewriter} has run, give each attachment twice: under its original URL, which {@code srcset}
 * keeps, and under that URL as {@link BaseUrlRewriter#rewriteUrl} writes it.
 */
public final class AttachmentUrlRemap {

    /** One attachment: its original full URL and the full URL of its new file. */
    public record Entry(String oldUrl, String newUrl) {

        public Entry {
            Objects.requireNonNull(oldUrl, "oldUrl");
            Objects.requireNonNull(newUrl, "newUrl");
        }
    }

    private static final int MAX_SCHEME = 32;
    private static final int MAX_SIZE_DIGITS = 5;
    private static final String SENTENCE_PUNCTUATION = ".!:*";
    private static final String[] DERIVED_SUFFIXES = {"-scaled", "-rotated"};

    /** The ranks of what a match can be, best first. */
    private static final int EXACT = 0;

    private static final int SUB_SIZE = 1;
    private static final int RANKS = 2 + DERIVED_SUFFIXES.length;

    private final Trie trie = new Trie();
    private final List<Entry> refused;
    private final boolean empty;

    private AttachmentUrlRemap(List<Entry> entries) {
        List<Entry> refusedEntries = new ArrayList<>();
        boolean any = false;
        for (Entry entry : entries) {
            if (!isPlainUrl(entry.newUrl(), true)) {
                refusedEntries.add(entry);
            } else if (isPlainUrl(entry.oldUrl(), false)) {
                trie.add(entry.oldUrl(), new Target(entry.newUrl()));
                any = true;
            }
        }
        this.refused = List.copyOf(refusedEntries);
        this.empty = !any;
    }

    /**
     * The remap for these attachments, built once for many texts. An entry whose new URL is not an http or https URL of
     * file-path characters is left out and listed by {@link #refused()}. An entry whose old URL is not a plain {@code
     * scheme://…} URL can never be found and is ignored. The first of two entries with the same old URL wins.
     */
    public static AttachmentUrlRemap of(List<Entry> entries) {
        return new AttachmentUrlRemap(Objects.requireNonNull(entries, "entries"));
    }

    /** {@code text} with the URLs of {@code entries} remapped, as {@code of(entries).remap(text)}. */
    public static String remap(String text, List<Entry> entries) {
        return of(entries).remap(text);
    }

    /**
     * The entries left out because their new URL could not be written safely into markup: for the caller to report.
     * They never fail a remap.
     */
    public List<Entry> refused() {
        return refused;
    }

    /** {@code text} (content, an excerpt, an {@code enclosure} value, …) with the attachments' URLs remapped. */
    public String remap(String text) {
        Objects.requireNonNull(text, "text");
        if (empty || text.isEmpty()) {
            return text;
        }
        StringBuilder out = null;
        int copied = 0;
        int pos = 0;
        int n = text.length();
        int nextPlain = text.indexOf("://");
        int nextEscaped = text.indexOf(":\\/\\/");
        Match match = new Match();
        while (true) {
            if (nextPlain >= 0 && nextPlain < pos) {
                nextPlain = text.indexOf("://", pos);
            }
            if (nextEscaped >= 0 && nextEscaped < pos) {
                nextEscaped = text.indexOf(":\\/\\/", pos);
            }
            if (nextPlain < 0 && nextEscaped < 0) {
                break;
            }
            boolean escaped = nextPlain < 0 || (nextEscaped >= 0 && nextEscaped < nextPlain);
            int colon = escaped ? nextEscaped : nextPlain;
            int start = colon;
            while (start > pos && colon - start < MAX_SCHEME && WebUrl.isAsciiAlpha(text.charAt(start - 1))) {
                start--;
            }
            int afterSlashes = colon + (escaped ? 5 : 3);
            if (start == colon || (start > 0 && WebUrl.isAsciiAlpha(text.charAt(start - 1)))) {
                pos = afterSlashes;
                continue;
            }
            match.find(text, start, escaped);
            if (match.target == null) {
                pos = afterSlashes;
                continue;
            }
            if (out == null) {
                out = new StringBuilder(n + 64);
            }
            String replacement = match.replacement(text);
            out.append(text, copied, start).append(escaped ? replacement.replace("/", "\\/") : replacement);
            copied = match.end;
            pos = match.end;
        }
        return out == null ? text : out.append(text, copied, n).toString();
    }

    /** The longest acceptable match of an entry at one place of the text. */
    private final class Match {
        Target target;
        int rank;
        int end;
        /** Where the {@code -WxH} of a sub-size lies; empty for an exact match. */
        int sizeStart;

        int sizeEnd;

        void find(String text, int start, boolean escaped) {
            target = null;
            int n = text.length();
            int node = Trie.ROOT;
            int i = start;
            while (true) {
                Node data = trie.data(node);
                if (data != null) {
                    if (data.exact != null && endsName(text, i, escaped, data.exactHasExtension)) {
                        offer(data.exact, EXACT, i, i, i);
                    }
                    if (data.sizes >= 0) {
                        int sizeEnd = sizeSuffixEnd(text, i);
                        if (sizeEnd >= 0) {
                            subSizes(text, data.sizes, i, sizeEnd, escaped);
                        }
                    }
                }
                if (i >= n) {
                    return;
                }
                char c = text.charAt(i);
                int step = 1;
                if (escaped && c == '\\' && i + 1 < n && text.charAt(i + 1) == '/') {
                    c = '/';
                    step = 2;
                }
                node = trie.child(node, c);
                if (node < 0) {
                    return;
                }
                i += step;
            }
        }

        /** Walks the extensions kept for one stem, from the end of a {@code -WxH} in the text. */
        private void subSizes(String text, int node, int sizeStart, int sizeEnd, boolean escaped) {
            int n = text.length();
            int i = sizeEnd;
            int depth = 0;
            while (node >= 0) {
                Node data = trie.data(node);
                if (data != null && data.subSizes != null && endsName(text, i, escaped, depth > 0)) {
                    for (int rank = SUB_SIZE; rank < RANKS; rank++) {
                        if (data.subSizes[rank] != null) {
                            offer(data.subSizes[rank], rank, i, sizeStart, sizeEnd);
                            break;
                        }
                    }
                }
                if (i >= n) {
                    return;
                }
                node = trie.child(node, text.charAt(i));
                i++;
                depth++;
            }
        }

        /** The longer match wins; of two that end at the same place, the better rank. */
        private void offer(Target candidate, int candidateRank, int candidateEnd, int from, int to) {
            if (target == null || candidateEnd > end || (candidateEnd == end && candidateRank < rank)) {
                target = candidate;
                rank = candidateRank;
                end = candidateEnd;
                sizeStart = from;
                sizeEnd = to;
            }
        }

        String replacement(String text) {
            return rank == EXACT ? target.url : target.stem + text.substring(sizeStart, sizeEnd) + target.extension;
        }
    }

    /** Where {@code -WxH} (1 to 5 digits each) ends when the text has it at {@code at}; -1 otherwise. */
    private static int sizeSuffixEnd(String text, int at) {
        int n = text.length();
        if (at >= n || text.charAt(at) != '-') {
            return -1;
        }
        int i = at + 1;
        int width = i;
        while (i < n && i - width <= MAX_SIZE_DIGITS && WebUrl.isAsciiDigit(text.charAt(i))) {
            i++;
        }
        if (i == width || i - width > MAX_SIZE_DIGITS || i >= n || text.charAt(i) != 'x') {
            return -1;
        }
        i++;
        int height = i;
        while (i < n && i - height <= MAX_SIZE_DIGITS && WebUrl.isAsciiDigit(text.charAt(i))) {
            i++;
        }
        return i == height || i - height > MAX_SIZE_DIGITS ? -1 : i;
    }

    /**
     * Whether a file name that ends at {@code at} really ends there: nothing follows, or a character that cannot be
     * part of a path, or sentence punctuation that no name character follows, or non-ASCII punctuation, or (after a
     * name with an extension) CJK text.
     */
    private static boolean endsName(String text, int at, boolean escaped, boolean hasExtension) {
        int n = text.length();
        int q = at;
        while (q < n && SENTENCE_PUNCTUATION.indexOf(text.charAt(q)) >= 0) {
            q++;
        }
        if (q >= n) {
            return true;
        }
        char c = text.charAt(q);
        if (c == '\\') {
            return !(escaped && q + 1 < n && text.charAt(q + 1) == '/');
        }
        if (c < 0x80) {
            return !isPathChar(c);
        }
        if (!isPathChar(c)) {
            return true;
        }
        int codePoint = text.codePointAt(q);
        if (!Character.isLetterOrDigit(codePoint)) {
            return true;
        }
        // CJK text is written without spaces: it follows a finished name, but it could also continue a bare one
        return isCjk(codePoint) && (hasExtension || q > at);
    }

    private static boolean isCjk(int codePoint) {
        UnicodeScript script = UnicodeScript.of(codePoint);
        return script == UnicodeScript.HAN
                || script == UnicodeScript.HIRAGANA
                || script == UnicodeScript.KATAKANA
                || script == UnicodeScript.HANGUL
                || script == UnicodeScript.BOPOMOFO;
    }

    /**
     * {@code scheme://} then file-path characters only, and no second {@code ://}; for a URL this class writes, the
     * scheme must be http or https.
     */
    private static boolean isPlainUrl(String url, boolean written) {
        int colon = url.indexOf("://");
        if (colon <= 0 || colon > MAX_SCHEME || url.length() == colon + 3) {
            return false;
        }
        for (int i = 0; i < colon; i++) {
            if (!WebUrl.isAsciiAlpha(url.charAt(i))) {
                return false;
            }
        }
        if (written) {
            String scheme = WebUrl.asciiLower(url.substring(0, colon));
            if (!scheme.equals("http") && !scheme.equals("https")) {
                return false;
            }
        }
        for (int i = colon + 3; i < url.length(); i++) {
            if (!isPathChar(url.charAt(i))) {
                return false;
            }
        }
        return url.indexOf("://", colon + 3) < 0;
    }

    /** A character that continues a URL's host or file path. */
    private static boolean isPathChar(char c) {
        if (c < 0x80) {
            return WebUrl.isAsciiAlpha(c) || WebUrl.isAsciiDigit(c) || "-._~%/+@:=$!*^".indexOf(c) >= 0;
        }
        return c > 0x9F && !Character.isSpaceChar(c);
    }

    /** An entry's new URL, split for writing its sub-sizes: {@code stem + "-WxH" + extension}. */
    private static final class Target {
        final String url;
        final String stem;
        final String extension;

        Target(String url) {
            this.url = url;
            int nameEnd = nameEnd(url);
            this.stem = url.substring(0, nameEnd);
            this.extension = url.substring(nameEnd);
        }
    }

    /** Where the extension of a URL's file name starts; its length when the name has none. */
    private static int nameEnd(String url) {
        int slash = url.lastIndexOf('/');
        int dot = url.lastIndexOf('.');
        return dot > slash ? dot : url.length();
    }

    /** What ends at one trie node. */
    private static final class Node {
        /** The entry whose old URL ends here. */
        Target exact;

        boolean exactHasExtension;
        /** The node the extensions of this stem's sub-sizes hang from; -1 for none. */
        int sizes = -1;
        /** Under a {@link #sizes} node: the targets of the sub-size whose extension ends here, by rank. */
        Target[] subSizes;
    }

    /** The old URLs, character by character; nodes are numbers and edges live in one map. */
    private static final class Trie {
        static final int ROOT = 0;
        private final Map<Long, Integer> edges = new HashMap<>();
        private final Map<Integer, Node> data = new HashMap<>();
        private int nodes = 1;

        int child(int node, char c) {
            Integer next = edges.get(((long) node << 16) | c);
            return next == null ? -1 : next;
        }

        Node data(int node) {
            return data.get(node);
        }

        private int descend(int node, char c) {
            return edges.computeIfAbsent(((long) node << 16) | c, key -> nodes++);
        }

        private Node node(int node) {
            return data.computeIfAbsent(node, key -> new Node());
        }

        void add(String oldUrl, Target target) {
            int stemEnd = nameEnd(oldUrl);
            int nameStart = oldUrl.lastIndexOf('/') + 1;
            String extension = oldUrl.substring(stemEnd);
            int derivedEnd = -1;
            int derivedRank = -1;
            for (int k = 0; k < DERIVED_SUFFIXES.length; k++) {
                int cut = stemEnd - DERIVED_SUFFIXES[k].length();
                if (cut > nameStart && oldUrl.startsWith(DERIVED_SUFFIXES[k], cut)) {
                    derivedEnd = cut;
                    derivedRank = SUB_SIZE + 1 + k;
                }
            }
            int node = ROOT;
            for (int i = 0; i <= oldUrl.length(); i++) {
                if (i == derivedEnd) {
                    addSubSize(node, extension, target, derivedRank);
                }
                if (i == stemEnd && stemEnd > nameStart) {
                    addSubSize(node, extension, target, SUB_SIZE);
                }
                if (i == oldUrl.length()) {
                    Node end = node(node);
                    if (end.exact == null) {
                        end.exact = target;
                        end.exactHasExtension = !extension.isEmpty();
                    }
                } else {
                    node = descend(node, oldUrl.charAt(i));
                }
            }
        }

        private void addSubSize(int stemNode, String extension, Target target, int rank) {
            Node stem = node(stemNode);
            if (stem.sizes < 0) {
                stem.sizes = nodes++;
            }
            int node = stem.sizes;
            for (int i = 0; i < extension.length(); i++) {
                node = descend(node, extension.charAt(i));
            }
            Node end = node(node);
            if (end.subSizes == null) {
                end.subSizes = new Target[RANKS];
            }
            if (end.subSizes[rank] == null) {
                end.subSizes[rank] = target;
            }
        }
    }
}
