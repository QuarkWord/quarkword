package org.quarkword.importwxr.runtime;

import java.lang.Character.UnicodeScript;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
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
 * <p>An old URL with a query, such as {@code …/photo.png?ver=2} or a guid {@code …/?attachment_id=207}, is looked for
 * as it is and nothing else: no sub-size, and no other query. An old URL that holds any other character a path or a
 * query cannot hold here (a bracket, a comma, a quote, a space, a second {@code ://}, …) is never looked for: it is
 * listed by {@link #unmatched()}.
 *
 * <p>URLs are found in plain form and in the escaped form of JSON ({@code http:\/\/…}, with <code>&#92;u002d</code> for a
 * dash and <code>&#92;u0026</code> for an ampersand, as block attributes write {@code --} and {@code &}), which is written back
 * escaped. A match starts at the URL's scheme and must end where the file name ends: at a character that cannot be part
 * of a URL path (a quote, a space, {@code ?}, {@code #}, {@code &}, a bracket, a comma, …), at sentence punctuation
 * ({@code .}, {@code !}, {@code :} or {@code *} not followed by more of a name, as in "see …/photo.png."), at
 * non-ASCII punctuation, or, after a name with an extension, at CJK text. A longer name therefore never matches a
 * shorter entry. A URL with a query ends the same way, except that {@code ?}, {@code &} and {@code ;} continue it: so
 * {@code …?ver=2} does not match {@code …?ver=23} or {@code …?ver=2&x=1}.
 *
 * <p>The old URLs are kept as one sorted array of patterns, a little larger than the URLs themselves, and the text is
 * followed through it by binary search: each place a URL starts costs its length times the logarithm of the number of
 * entries, and a text is read once.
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

    /** Stands for the {@code -WxH} of a sub-size in a pattern; it is no URL character, so no old URL holds it. */
    private static final char SIZE = '\u0001';

    /** The patterns, sorted by key, one per key: the best rank, then the earliest entry. */
    private final Pattern[] patterns;

    private final List<Entry> refused;

    private final List<Entry> unmatched;

    /** What an old or a new URL is to the map. */
    private enum Form {
        /** Not a URL the map deals in: never looked for, and not reported. */
        NONE,
        /** A {@code scheme://} URL with a character that is not looked for. */
        REFUSED,
        /** {@code scheme://} then file-path characters. */
        PLAIN,
        /** A plain URL, then {@code ?} and a query: looked for exactly. */
        QUERY
    }

    private AttachmentUrlRemap(List<Entry> entries, List<String> owners) {
        List<Entry> refusedEntries = new ArrayList<>();
        List<Entry> unmatchedEntries = new ArrayList<>();
        List<Pattern> all = new ArrayList<>(2 * entries.size() + 2 * owners.size());
        for (Entry entry : entries) {
            boolean written = form(entry.newUrl(), true) == Form.PLAIN;
            if (!written) {
                refusedEntries.add(entry);
            }
            Form old = form(entry.oldUrl(), false);
            if (old == Form.PLAIN || old == Form.QUERY) {
                // a refused entry still owns its names: nothing is written for them, and no other entry takes them
                add(all, entry.oldUrl(), written ? entry.newUrl() : null, old == Form.QUERY);
            } else if (old == Form.REFUSED && written) {
                unmatchedEntries.add(entry);
            }
        }
        for (String owner : owners) {
            Form old = form(Objects.requireNonNull(owner, "owner"), false);
            if (old == Form.PLAIN || old == Form.QUERY) {
                add(all, owner, null, old == Form.QUERY);
            }
        }
        this.refused = List.copyOf(refusedEntries);
        this.unmatched = List.copyOf(unmatchedEntries);
        this.patterns = sortedUnique(all);
    }

    /**
     * The patterns of one attachment: its URL, its sub-sizes, and the sub-sizes named after a scaled original; for a
     * URL with a query, the URL alone.
     */
    private static void add(List<Pattern> all, String oldUrl, String newUrl, boolean query) {
        if (query) {
            all.add(new Pattern(oldUrl, newUrl, EXACT, true, true));
            return;
        }
        int stemEnd = nameEnd(oldUrl);
        int nameStart = oldUrl.lastIndexOf('/') + 1;
        boolean extension = stemEnd < oldUrl.length();
        all.add(new Pattern(oldUrl, newUrl, EXACT, extension, false));
        if (stemEnd > nameStart) {
            all.add(new Pattern(sizePattern(oldUrl, stemEnd, stemEnd), newUrl, SUB_SIZE, extension, false));
        }
        if (newUrl == null) {
            return;
        }
        for (int k = 0; k < DERIVED_SUFFIXES.length; k++) {
            int cut = stemEnd - DERIVED_SUFFIXES[k].length();
            if (cut > nameStart && oldUrl.startsWith(DERIVED_SUFFIXES[k], cut)) {
                all.add(new Pattern(sizePattern(oldUrl, cut, stemEnd), newUrl, SUB_SIZE + 1 + k, extension, false));
            }
        }
    }

    private static String sizePattern(String url, int stemEnd, int extensionStart) {
        return new StringBuilder(stemEnd + 1 + url.length() - extensionStart)
                .append(url, 0, stemEnd)
                .append(SIZE)
                .append(url, extensionStart, url.length())
                .toString();
    }

    private static Pattern[] sortedUnique(List<Pattern> all) {
        Pattern[] sorted = all.toArray(new Pattern[0]);
        // stable: of two patterns with one key and one rank, the earlier entry stays first
        Arrays.sort(sorted, (a, b) -> {
            int byKey = a.key.compareTo(b.key);
            return byKey != 0 ? byKey : Byte.compare(a.rank, b.rank);
        });
        int unique = 0;
        for (int i = 0; i < sorted.length; i++) {
            if (unique == 0 || !sorted[unique - 1].key.equals(sorted[i].key)) {
                sorted[unique++] = sorted[i];
            }
        }
        return unique == sorted.length ? sorted : Arrays.copyOf(sorted, unique);
    }

    /**
     * The remap for these attachments, built once for many texts. An entry whose new URL is not an http or https URL of
     * file-path characters is not written and is listed by {@link #refused()}. An entry whose old URL is a {@code
     * scheme://…} URL with a character that is not looked for is listed by {@link #unmatched()}; one whose old URL is no
     * {@code scheme://…} URL at all is ignored. The first of two entries with the same old URL wins.
     */
    public static AttachmentUrlRemap of(List<Entry> entries) {
        return of(entries, List.of());
    }

    /**
     * As {@link #of(List)}, with the URLs of attachments that have no new file: not downloaded, not imported, or not
     * part of this import at all. Such an owner is never rewritten, and neither are the sub-size names of its file; it
     * only keeps another entry from taking them, as a {@code photo.jpg} keeps its {@code photo-300x200.jpg} from an
     * entry {@code photo-scaled.jpg}. A refused entry owns its names in the same way.
     */
    public static AttachmentUrlRemap of(List<Entry> entries, List<String> owners) {
        return new AttachmentUrlRemap(
                Objects.requireNonNull(entries, "entries"), Objects.requireNonNull(owners, "owners"));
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

    /**
     * The entries, with a new URL that can be written, whose old URL holds a character no URL is looked for with (a
     * bracket, a comma, a quote, …): their links stay as they are, for the caller to report.
     */
    public List<Entry> unmatched() {
        return unmatched;
    }

    /** {@code text} (content, an excerpt, an {@code enclosure} value, …) with the attachments' URLs remapped. */
    public String remap(String text) {
        Objects.requireNonNull(text, "text");
        if (patterns.length == 0 || text.isEmpty()) {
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
            if (match.best == null || match.best.newUrl == null) {
                // no entry, or a name owned by an attachment without a new file
                pos = afterSlashes;
                continue;
            }
            if (out == null) {
                out = new StringBuilder(n + 64);
            }
            String replacement = match.replacement(text);
            out.append(text, copied, start).append(escaped ? escape(replacement) : replacement);
            copied = match.end;
            pos = match.end;
        }
        return out == null ? text : out.append(text, copied, n).toString();
    }

    /**
     * The longest acceptable match at one place of the text. The text is followed through the sorted patterns: the
     * patterns that start with what was read so far form a range, which each character narrows by binary search.
     */
    private final class Match {
        Pattern best;
        int end;
        /** Where the {@code WxH} of a sub-size lies, after its dash; empty for an exact match. */
        int sizeStart;

        int sizeEnd;

        void find(String text, int start, boolean escaped) {
            best = null;
            int n = text.length();
            int low = 0;
            int high = patterns.length;
            int depth = 0;
            int i = start;
            while (low < high) {
                if (patterns[low].key.length() == depth) {
                    Pattern exact = patterns[low++];
                    if (endsName(text, i, escaped, exact.extension, exact.query)) {
                        offer(exact, i, i, i);
                    }
                    if (low == high) {
                        return;
                    }
                }
                if (patterns[low].key.charAt(depth) == SIZE) {
                    int sizes = upper(low, high, depth, SIZE);
                    int dash = i < n ? decoded(text, i, escaped) : 0;
                    int digits = i + (dash >>> 16);
                    int suffixEnd = i < n && (char) dash == '-' ? sizeSuffixEnd(text, digits) : -1;
                    if (suffixEnd >= 0) {
                        subSizes(text, low, sizes, depth + 1, digits, suffixEnd, escaped);
                    }
                    low = sizes;
                }
                if (i >= n) {
                    return;
                }
                int read = decoded(text, i, escaped);
                char c = (char) read;
                int step = read >>> 16;
                low = lower(low, high, depth, c);
                high = upper(low, high, depth, c);
                depth++;
                i += step;
            }
        }

        /** Follows the extensions of the sub-size patterns in {@code [low, high)} from the end of a {@code -WxH}. */
        private void subSizes(String text, int low, int high, int depth, int sizeStart, int sizeEnd, boolean escaped) {
            int n = text.length();
            int i = sizeEnd;
            int extensionStart = depth;
            while (low < high) {
                if (patterns[low].key.length() == depth) {
                    Pattern subSize = patterns[low++];
                    if (endsName(text, i, escaped, depth > extensionStart, false)) {
                        offer(subSize, i, sizeStart, sizeEnd);
                    }
                }
                if (i >= n) {
                    return;
                }
                char c = text.charAt(i);
                low = lower(low, high, depth, c);
                high = upper(low, high, depth, c);
                depth++;
                i++;
            }
        }

        /** The first pattern in {@code [low, high)} whose character at {@code depth} is not below {@code c}. */
        private int lower(int low, int high, int depth, char c) {
            while (low < high) {
                int middle = (low + high) >>> 1;
                if (patterns[middle].key.charAt(depth) < c) {
                    low = middle + 1;
                } else {
                    high = middle;
                }
            }
            return low;
        }

        /** The first pattern in {@code [low, high)} whose character at {@code depth} is above {@code c}. */
        private int upper(int low, int high, int depth, char c) {
            while (low < high) {
                int middle = (low + high) >>> 1;
                if (patterns[middle].key.charAt(depth) <= c) {
                    low = middle + 1;
                } else {
                    high = middle;
                }
            }
            return low;
        }

        /** The longer match wins; of two that end at the same place, the better rank. */
        private void offer(Pattern candidate, int candidateEnd, int from, int to) {
            if (best == null || candidateEnd > end || (candidateEnd == end && candidate.rank < best.rank)) {
                best = candidate;
                end = candidateEnd;
                sizeStart = from;
                sizeEnd = to;
            }
        }

        String replacement(String text) {
            String url = best.newUrl;
            if (best.rank == EXACT) {
                return url;
            }
            int stemEnd = nameEnd(url);
            return url.substring(0, stemEnd) + "-" + text.substring(sizeStart, sizeEnd) + url.substring(stemEnd);
        }
    }

    /** Where {@code WxH} (1 to 5 digits each, after the dash) ends when the text has it at {@code at}; -1 otherwise. */
    private static int sizeSuffixEnd(String text, int at) {
        int n = text.length();
        int i = at;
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
     * name with an extension) CJK text. After a URL with a query, {@code ?}, {@code &} and {@code ;} continue it too.
     */
    private static boolean endsName(String text, int at, boolean escaped, boolean hasExtension, boolean query) {
        int n = text.length();
        int q = at;
        while (q < n && SENTENCE_PUNCTUATION.indexOf(text.charAt(q)) >= 0) {
            q++;
        }
        if (q >= n) {
            return true;
        }
        char c = (char) decoded(text, q, escaped);
        if (c < 0x80) {
            return !(query ? isQueryChar(c) : isPathChar(c));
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
     * What {@code url} is to the map: {@code scheme://} then file-path characters, optionally {@code ?} and query
     * characters, and no second {@code ://}. A URL this class writes must be plain, with the scheme http or https.
     */
    private static Form form(String url, boolean written) {
        int colon = url.indexOf("://");
        if (colon <= 0 || colon > MAX_SCHEME || url.length() == colon + 3) {
            return Form.NONE;
        }
        for (int i = 0; i < colon; i++) {
            if (!WebUrl.isAsciiAlpha(url.charAt(i))) {
                return Form.NONE;
            }
        }
        if (written) {
            String scheme = WebUrl.asciiLower(url.substring(0, colon));
            if (!scheme.equals("http") && !scheme.equals("https")) {
                return Form.REFUSED;
            }
        }
        boolean query = false;
        for (int i = colon + 3; i < url.length(); i++) {
            char c = url.charAt(i);
            if (!query && c == '?') {
                query = true;
            } else if (!(query ? isQueryChar(c) : isPathChar(c))) {
                return Form.REFUSED;
            }
        }
        if (url.indexOf("://", colon + 3) >= 0) {
            return Form.REFUSED;
        }
        return query ? Form.QUERY : Form.PLAIN;
    }

    /**
     * The character at {@code i} as the text means it, in the low 16 bits, and how many characters of the text it
     * takes, above them. In the escaped form of JSON, {@code \/}, <code>&#92;u002d</code> and <code>&#92;u0026</code> stand for a slash,
     * a dash and an ampersand.
     */
    private static int decoded(String text, int i, boolean escaped) {
        char c = text.charAt(i);
        if (!escaped || c != '\\' || i + 1 >= text.length()) {
            return 1 << 16 | c;
        }
        if (text.charAt(i + 1) == '/') {
            return 2 << 16 | '/';
        }
        if (text.regionMatches(true, i + 1, "u002d", 0, 5)) {
            return 6 << 16 | '-';
        }
        if (text.regionMatches(true, i + 1, "u0026", 0, 5)) {
            return 6 << 16 | '&';
        }
        return 1 << 16 | c;
    }

    /**
     * A new URL as the escaped form of JSON is written back: slashes escaped, and a {@code --} as block attributes
     * write it, so that it cannot end the comment that holds them.
     */
    private static String escape(String url) {
        return url.replace("/", "\\/").replace("--", "\\u002d\\u002d");
    }

    /** A character that continues a URL's query: those of a path, and {@code ?}, {@code &} and {@code ;}. */
    private static boolean isQueryChar(char c) {
        return isPathChar(c) || c == '?' || c == '&' || c == ';';
    }

    /** A character that continues a URL's host or file path. */
    private static boolean isPathChar(char c) {
        if (c < 0x80) {
            return WebUrl.isAsciiAlpha(c) || WebUrl.isAsciiDigit(c) || "-._~%/+@:=$!*^".indexOf(c) >= 0;
        }
        return c > 0x9F && !Character.isSpaceChar(c);
    }

    /** Where the extension of a URL's file name starts; its length when the name has none. */
    private static int nameEnd(String url) {
        int slash = url.lastIndexOf('/');
        int dot = url.lastIndexOf('.');
        return dot > slash ? dot : url.length();
    }

    /**
     * One thing the text can hold for an attachment: its old URL ({@link #EXACT}), or the old URL with {@link #SIZE}
     * between stem and extension (a sub-size of the file, or one named after a scaled or rotated upload's original).
     *
     * @param key what the text must read, {@link #SIZE} standing for any {@code -WxH}
     * @param newUrl the attachment's new URL; null for an owner without a new file
     * @param rank the kind of match, best first
     * @param extension whether the old file name has an extension
     * @param query whether the old URL has a query, and is looked for exactly
     */
    private record Pattern(String key, String newUrl, byte rank, boolean extension, boolean query) {

        Pattern(String key, String newUrl, int rank, boolean extension, boolean query) {
            this(key, newUrl, (byte) rank, extension, query);
        }
    }
}
