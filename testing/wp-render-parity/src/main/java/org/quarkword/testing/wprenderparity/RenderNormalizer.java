package org.quarkword.testing.wprenderparity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.BitSet;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/**
 * Makes one side's render output comparable with the other's. Three steps, in this order, each one linear in the
 * length of the text:
 *
 * <ol>
 *   <li><b>Term and user ids.</b> The two sides assign different ids to terms and users, so the ids in a fixed list of
 *       places become the fixture's ref: {@code {T:<ref>}} for a term, {@code {U:<ref>}} for a user. The places are the
 *       class names {@code cat-item-N}, {@code term-N}, {@code tag-link-N}, {@code category-N} and {@code tag-N}
 *       (terms; the last two are a term archive's body classes) and {@code author-N} (users), when not part of a
 *       longer name; the query parameters {@code cat}, {@code tag_id} (terms) and {@code author} (users) after
 *       {@code ?}, {@code &}, {@code &amp;} or {@code &#038;}; the attribute {@code data-term-id="N"} (or
 *       single-quoted); and the REST paths {@code /wp/v2/categories/N}, {@code /wp/v2/tags/N} (terms) and
 *       {@code /wp/v2/users/N} (users) of a page's alternate links. {@code N} is the whole run of digits, without a
 *       leading zero and not followed by a letter, digit or underscore. An id that names no ref is kept, so it still
 *       differs. Post ids are equal on both sides and never replaced. Each side keeps the ids of each kind in a range
 *       of its own (see {@link RenderFixtures}), so an id of the wrong kind names no ref and stays visible.
 *   <li><b>uniqid values.</b> WordPress's {@code uniqid()} prints the render's clock as 13 lower-case hex digits: 8 for
 *       the second, 5 for the microsecond. A word (a maximal run of letters, digits and underscores, so {@code wp-}
 *       prefixes and quotes are boundaries) of 13 lower-case hex digits becomes {@code {uniqid:n}} only when it has
 *       that shape: its first 8 digits a second within {@link #UNIQID_WINDOW_SECONDS} of the case's render time, its
 *       last 5 at most {@code f423f}. Values are numbered by first appearance across everything one {@link Session}
 *       normalises, so the same value gets the same number in the html and in the interactivity state. Other
 *       13-digit words (an ISBN, a timestamp in milliseconds) are compared as they are.
 *   <li><b>E-mail links.</b> WordPress encodes the characters of an e-mail address at random (each one plain or a
 *       decimal or hex character reference). In the {@code href} of an {@code <a>} whose value is a {@code mailto:}
 *       link (after decoding), and in the text of that link (up to its {@code </a>}, or the next {@code <a>}; text
 *       only, not the attributes of tags inside it), numeric character references are decoded. A decoded
 *       {@code " & ' < >} comes out as {@code &quot; &amp; &#039; &lt; &gt;}, and so does a plain {@code "},
 *       {@code '} or {@code >}, so the result keeps its structure and those characters have one form; a plain
 *       {@code &} or {@code <} is kept. {@code %XX} escapes are kept as written: WordPress's block output never
 *       percent-encodes an address, and a {@code %} in the address itself must stay. References that are malformed,
 *       out of range or a surrogate are kept, and so is a link whose start tag or attribute value never ends.
 * </ol>
 *
 * <p>Because the link text is decoded, a typographic character and its reference ({@code \u2019} and {@code &#8217;})
 * compare equal inside a mailto link. Because plain and encoded addresses compare equal, the {@link Session} counts
 * the mailto links and the encoded {@code @} signs in their hrefs, for the comparison to check that both sides encode.
 */
public final class RenderNormalizer {

    /** How far, in seconds, a uniqid's clock may lie from the render time of its case. */
    public static final long UNIQID_WINDOW_SECONDS = 600;

    /** {@code tag-link-} before {@code tag-}: the longer name is read first. */
    private static final String[] TERM_CLASSES = {"cat-item-", "term-", "tag-link-", "category-", "tag-"};

    private static final String USER_CLASS = "author-";
    private static final String[] AMPERSANDS = {"&#038;", "&amp;", "&"};
    private static final String[] TERM_PARAMS = {"cat=", "tag_id="};
    private static final String USER_PARAM = "author=";
    private static final String TERM_ATTRIBUTE = "data-term-id=";
    private static final String[] TERM_PATHS = {"/wp/v2/categories/", "/wp/v2/tags/"};
    private static final String USER_PATH = "/wp/v2/users/";
    private static final String POST_FORMAT_REF = "post-format-";
    /** More digits than a long holds are never an id. */
    private static final int MAX_ID_DIGITS = 18;

    private static final int MAX_MICROSECOND = 999_999;

    private RenderNormalizer() {}

    /**
     * Normalises one text on its own (a session of one text). {@code termIds} and {@code userIds} map that side's
     * ids to fixture refs; {@code renderedAtEpochSecond} is the second the case was rendered.
     */
    public static String normalize(
            String html, Map<Long, String> termIds, Map<Long, String> userIds, long renderedAtEpochSecond) {
        return new Session(termIds, userIds, renderedAtEpochSecond).html(html);
    }

    /**
     * The namespaces of an interactivity state or config whose store holds something, in order. WordPress prints only
     * non-empty stores, so a namespace that was read and never written (its store an empty PHP array, {@code []}) is
     * never seen on a page; a comparison drops it on both sides.
     */
    public static ObjectNode nonEmptyStores(JsonNode stores) {
        ObjectNode out = JsonNodeFactory.instance.objectNode();
        stores.fields().forEachRemaining(entry -> {
            JsonNode store = entry.getValue();
            if (!((store.isArray() || store.isObject()) && store.isEmpty())) {
                out.set(entry.getKey(), store);
            }
        });
        return out;
    }

    /** Normalises one text on its own; see {@link #session(RenderFixtures, RenderCase, Map, long)}. */
    public static String normalize(String html, RenderFixtures fixtures, Map<String, Long> ids, long renderedAt) {
        return session(fixtures, null, ids, renderedAt).html(html);
    }

    /**
     * A session for one side of one case, from that side's id of every ref ({@code ids}): user refs name users; term
     * and menu refs ({@link RenderFixtures#termRefs()}) and refs of the form {@code post-format-<slug>} (the term of
     * a post format, which a side creates without a fixture) name terms; post, attachment and menu item refs (also
     * those the case writes) are checked but not used. Refused: a ref the fixtures and the case do not know, a ref
     * that fails the ref rules, and an id given to two refs (of the same kind or not).
     *
     * @param c the case, for the posts it writes; may be null
     */
    public static Session session(RenderFixtures fixtures, RenderCase c, Map<String, Long> ids, long renderedAt) {
        Set<String> known = new java.util.HashSet<>(fixtures.refs());
        if (c != null) {
            c.writes().posts().forEach(p -> known.add(p.ref()));
        }
        Set<String> userRefs = fixtures.userRefs();
        Set<String> termRefs = fixtures.termRefs();
        Map<Long, String> byId = new HashMap<>();
        Map<Long, String> terms = new HashMap<>();
        Map<Long, String> users = new HashMap<>();
        ids.forEach((ref, id) -> {
            RenderFixtures.checkRef(ref, "ids");
            boolean postFormat = ref.startsWith(POST_FORMAT_REF) && ref.length() > POST_FORMAT_REF.length();
            if (!known.contains(ref) && !postFormat) {
                throw new IllegalArgumentException("ids: " + ref + " names no fixture");
            }
            String other = byId.putIfAbsent(id, ref);
            if (other != null) {
                throw new IllegalArgumentException("ids: " + other + " and " + ref + " share the id " + id);
            }
            if (userRefs.contains(ref)) {
                users.put(id, ref);
            } else if (termRefs.contains(ref) || postFormat) {
                terms.put(id, ref);
            }
        });
        return new Session(terms, users, renderedAt);
    }

    /**
     * The normalisation of one side of one case: one uniqid numbering across every text and JSON value it is given,
     * in the order given (the html first, then the interactivity state, then the config), and the mailto counts.
     */
    public static final class Session {

        private final Map<Long, String> termIds;
        private final Map<Long, String> userIds;
        private final long renderedAt;
        private final Map<String, Integer> uniqids = new HashMap<>();
        private int mailtoLinks;
        private int encodedAtSigns;

        /**
         * {@code termIds} and {@code userIds} map this side's ids to refs; an id in both, or a ref that fails the ref
         * rules, is refused.
         */
        public Session(Map<Long, String> termIds, Map<Long, String> userIds, long renderedAtEpochSecond) {
            for (Long id : termIds.keySet()) {
                if (userIds.containsKey(id)) {
                    throw new IllegalArgumentException("ids: the id " + id + " names a term and a user");
                }
            }
            termIds.values().forEach(r -> RenderFixtures.checkRef(r, "term ids"));
            userIds.values().forEach(r -> RenderFixtures.checkRef(r, "user ids"));
            this.termIds = Collections.unmodifiableMap(new HashMap<>(termIds));
            this.userIds = Collections.unmodifiableMap(new HashMap<>(userIds));
            this.renderedAt = renderedAtEpochSecond;
        }

        /** Normalises a text: html, or any string the side printed. */
        public String html(String text) {
            return mailtoLinks(uniqids(ids(text, termIds, userIds)));
        }

        /** Normalises every object key and string value of {@code value}, in document order. */
        public JsonNode json(JsonNode value) {
            if (value.isTextual()) {
                return JsonNodeFactory.instance.textNode(html(value.textValue()));
            }
            if (value.isArray()) {
                ArrayNode out = JsonNodeFactory.instance.arrayNode();
                value.forEach(v -> out.add(json(v)));
                return out;
            }
            if (value.isObject()) {
                ObjectNode out = JsonNodeFactory.instance.objectNode();
                for (Iterator<Map.Entry<String, JsonNode>> it = value.fields(); it.hasNext(); ) {
                    Map.Entry<String, JsonNode> e = it.next();
                    out.set(html(e.getKey()), json(e.getValue()));
                }
                return out;
            }
            return value.deepCopy();
        }

        /** The mailto links seen so far. */
        public int mailtoLinks() {
            return mailtoLinks;
        }

        /** The {@code @} signs written as character references in the hrefs of those links. */
        public int encodedAtSigns() {
            return encodedAtSigns;
        }

        // ---- uniqid values

        private String uniqids(String s) {
            StringBuilder out = null;
            int n = s.length();
            int copied = 0;
            int i = 0;
            while (i < n) {
                char c = s.charAt(i);
                if (c == '{'
                        && i + 2 < n
                        && (s.charAt(i + 1) == 'T' || s.charAt(i + 1) == 'U')
                        && s.charAt(i + 2) == ':') {
                    // A ref the first step wrote: skip to its closing brace (refs hold no brace).
                    int close = i + 3;
                    while (close < n && RenderFixtures.isRefChar(s.charAt(close))) {
                        close++;
                    }
                    i = close < n && s.charAt(close) == '}' ? close + 1 : i + 1;
                    continue;
                }
                if (!isWordChar(c)) {
                    i++;
                    continue;
                }
                int end = i;
                boolean hex = true;
                while (end < n && isWordChar(s.charAt(end))) {
                    hex &= isLowerHex(s.charAt(end));
                    end++;
                }
                if (hex && end - i == 13 && isUniqid(s, i)) {
                    String value = s.substring(i, end);
                    Integer number = uniqids.get(value);
                    if (number == null) {
                        number = uniqids.size() + 1;
                        uniqids.put(value, number);
                    }
                    if (out == null) {
                        out = new StringBuilder(n + 64);
                    }
                    out.append(s, copied, i).append("{uniqid:").append(number).append('}');
                    copied = end;
                }
                i = end;
            }
            return out == null ? s : out.append(s, copied, n).toString();
        }

        private boolean isUniqid(String s, int at) {
            long second = Long.parseLong(s, at, at + 8, 16);
            int micro = Integer.parseInt(s, at + 8, at + 13, 16);
            return micro <= MAX_MICROSECOND && Math.abs(second - renderedAt) <= UNIQID_WINDOW_SECONDS;
        }

        // ---- e-mail links

        private String mailtoLinks(String s) {
            int n = s.length();
            StringBuilder out = null;
            int copied = 0;
            TagScanner scanner = new TagScanner(s);
            int[] ats = new int[1];
            int i = s.indexOf('<');
            while (i >= 0 && i < n) {
                if (!isLinkStart(s, i)) {
                    i = s.indexOf('<', i + 1);
                    continue;
                }
                Tag tag = scanner.parse(i);
                if (tag == null || tag.hrefStart < 0) {
                    // An unterminated tag is skipped; the scan goes on after its "<a".
                    i = s.indexOf('<', tag == null ? i + 1 : tag.end);
                    continue;
                }
                ats[0] = 0;
                String decoded = decode(s.substring(tag.hrefStart, tag.hrefEnd), ats);
                if (!startsWithMailto(decoded)) {
                    i = s.indexOf('<', tag.end);
                    continue;
                }
                mailtoLinks++;
                encodedAtSigns += ats[0];
                if (out == null) {
                    out = new StringBuilder(n);
                }
                out.append(s, copied, tag.hrefStart).append(decoded).append(s, tag.hrefEnd, tag.end);
                // The link text: up to the next <a or </a; tags inside it are copied with their attributes.
                int j = tag.end;
                int text = j;
                while (j < n) {
                    if (s.charAt(j) != '<') {
                        j++;
                        continue;
                    }
                    if (isLinkStart(s, j) || isLinkEnd(s, j)) {
                        break;
                    }
                    out.append(decode(s.substring(text, j), null));
                    int close = s.indexOf('>', j);
                    int tagEnd = close < 0 ? n : close + 1;
                    out.append(s, j, tagEnd);
                    j = tagEnd;
                    text = j;
                }
                if (text < j) {
                    out.append(decode(s.substring(text, j), null));
                }
                copied = j;
                i = j < n ? j : -1;
            }
            return out == null ? s : out.append(s, copied, n).toString();
        }
    }

    // ---- term and user ids

    static String ids(String s, Map<Long, String> termIds, Map<Long, String> userIds) {
        StringBuilder out = new StringBuilder(s.length() + 64);
        int n = s.length();
        int copied = 0;
        int i = 0;
        while (i < n) {
            char c = s.charAt(i);
            int digits = -1;
            Map<Long, String> kind = null;
            char tag = 0;
            if ((c == 'c' || c == 't' || c == 'a' || c == 'd') && (i == 0 || !isNameChar(s.charAt(i - 1)))) {
                for (String prefix : TERM_CLASSES) {
                    if (s.startsWith(prefix, i)) {
                        digits = i + prefix.length();
                        kind = termIds;
                        tag = 'T';
                        break;
                    }
                }
                if (kind == null && s.startsWith(USER_CLASS, i)) {
                    digits = i + USER_CLASS.length();
                    kind = userIds;
                    tag = 'U';
                }
                if (kind == null && s.startsWith(TERM_ATTRIBUTE, i)) {
                    int q = i + TERM_ATTRIBUTE.length();
                    if (q < n && (s.charAt(q) == '"' || s.charAt(q) == '\'')) {
                        digits = q + 1;
                        kind = termIds;
                        tag = 'T';
                    }
                }
            } else if (c == '/') {
                for (String path : TERM_PATHS) {
                    if (s.startsWith(path, i)) {
                        digits = i + path.length();
                        kind = termIds;
                        tag = 'T';
                        break;
                    }
                }
                if (kind == null && s.startsWith(USER_PATH, i)) {
                    digits = i + USER_PATH.length();
                    kind = userIds;
                    tag = 'U';
                }
            } else if (c == '?' || c == '&') {
                int key = i + 1;
                if (c == '&') {
                    for (String amp : AMPERSANDS) {
                        if (s.startsWith(amp, i)) {
                            key = i + amp.length();
                            break;
                        }
                    }
                }
                for (String param : TERM_PARAMS) {
                    if (s.startsWith(param, key)) {
                        digits = key + param.length();
                        kind = termIds;
                        tag = 'T';
                        break;
                    }
                }
                if (kind == null && s.startsWith(USER_PARAM, key)) {
                    digits = key + USER_PARAM.length();
                    kind = userIds;
                    tag = 'U';
                }
            }
            if (kind == null) {
                i++;
                continue;
            }
            int end = digits;
            while (end < n && isDigit(s.charAt(end))) {
                end++;
            }
            int length = end - digits;
            String ref = null;
            if (length > 0
                    && length <= MAX_ID_DIGITS
                    && (length == 1 || s.charAt(digits) != '0')
                    && (end == n || !isWordChar(s.charAt(end)))) {
                ref = kind.get(Long.parseLong(s, digits, end, 10));
            }
            if (ref != null) {
                out.append(s, copied, digits)
                        .append('{')
                        .append(tag)
                        .append(':')
                        .append(ref)
                        .append('}');
                copied = end;
            }
            // Past the digits either way, so a long run is read once.
            i = Math.max(end, i + 1);
        }
        return copied == 0 ? s : out.append(s, copied, n).toString();
    }

    private static boolean startsWithMailto(String value) {
        int i = 0;
        while (i < value.length() && isAsciiSpace(value.charAt(i))) {
            i++;
        }
        return value.regionMatches(true, i, "mailto:", 0, 7);
    }

    private static boolean isLinkStart(String s, int i) {
        return i + 2 < s.length()
                && s.charAt(i) == '<'
                && (s.charAt(i + 1) == 'a' || s.charAt(i + 1) == 'A')
                && (isAsciiSpace(s.charAt(i + 2)) || s.charAt(i + 2) == '>' || s.charAt(i + 2) == '/');
    }

    private static boolean isLinkEnd(String s, int i) {
        return i + 3 < s.length()
                && s.charAt(i + 1) == '/'
                && (s.charAt(i + 2) == 'a' || s.charAt(i + 2) == 'A')
                && (isAsciiSpace(s.charAt(i + 3)) || s.charAt(i + 3) == '>');
    }

    /** A start tag: where it ends (after its {@code >}) and where its first {@code href} value lies. */
    private record Tag(int end, int hrefStart, int hrefEnd) {}

    /**
     * Parses start tags of one text. A parse that runs off the end of the text fails, and every attribute boundary it
     * passed is remembered: a later parse that reaches one of them would fail the same way, so it stops there. With
     * the last index of each quote known, each character is passed by failing parses a bounded number of times.
     */
    private static final class TagScanner {

        private final String s;
        private final int lastDouble;
        private final int lastSingle;
        private final BitSet failed;
        private int[] visited = new int[16];

        TagScanner(String s) {
            this.s = s;
            this.lastDouble = s.lastIndexOf('"');
            this.lastSingle = s.lastIndexOf('\'');
            this.failed = new BitSet(s.length());
        }

        /** The tag at {@code at}, or null when it or one of its values never ends. */
        Tag parse(int at) {
            int count = 0;
            int n = s.length();
            int i = at + 2;
            int hrefStart = -1;
            int hrefEnd = -1;
            while (true) {
                while (i < n && (isAsciiSpace(s.charAt(i)) || s.charAt(i) == '/')) {
                    i++;
                }
                if (i >= n || failed.get(i)) {
                    return fail(count);
                }
                if (count == visited.length) {
                    visited = java.util.Arrays.copyOf(visited, count * 2);
                }
                visited[count++] = i;
                if (s.charAt(i) == '>') {
                    return new Tag(i + 1, hrefStart, hrefEnd);
                }
                int name = i;
                while (i < n && !isAsciiSpace(s.charAt(i)) && "=>/".indexOf(s.charAt(i)) < 0) {
                    i++;
                }
                boolean href = i - name == 4 && s.regionMatches(true, name, "href", 0, 4);
                int k = i;
                while (k < n && isAsciiSpace(s.charAt(k))) {
                    k++;
                }
                if (k >= n || s.charAt(k) != '=') {
                    continue;
                }
                k++;
                while (k < n && isAsciiSpace(s.charAt(k))) {
                    k++;
                }
                if (k >= n) {
                    return fail(count);
                }
                int start;
                int end;
                char q = s.charAt(k);
                if (q == '"' || q == '\'') {
                    start = k + 1;
                    if (start > (q == '"' ? lastDouble : lastSingle)) {
                        return fail(count);
                    }
                    end = s.indexOf(q, start);
                    i = end + 1;
                } else {
                    start = k;
                    end = k;
                    while (end < n && !isAsciiSpace(s.charAt(end)) && s.charAt(end) != '>') {
                        end++;
                    }
                    i = end;
                }
                if (href && hrefStart < 0) {
                    hrefStart = start;
                    hrefEnd = end;
                }
            }
        }

        private Tag fail(int count) {
            for (int v = 0; v < count; v++) {
                failed.set(visited[v]);
            }
            return null;
        }
    }

    /**
     * Decodes numeric character references and writes the markup characters in their fixed forms, as the class
     * comment says. When {@code ats} is given, its first element counts the references that decode to {@code @}.
     */
    static String decode(String s, int[] ats) {
        StringBuilder out = new StringBuilder(s.length());
        int n = s.length();
        int i = 0;
        while (i < n) {
            char c = s.charAt(i);
            if (c == '&' && i + 2 < n && s.charAt(i + 1) == '#') {
                int j = i + 2;
                boolean hex = s.charAt(j) == 'x' || s.charAt(j) == 'X';
                if (hex) {
                    j++;
                }
                int start = j;
                int max = hex ? 6 : 8;
                while (j < n && j - start <= max && (hex ? isHex(s.charAt(j)) : isDigit(s.charAt(j)))) {
                    j++;
                }
                int length = j - start;
                if (length > 0 && length <= max && j < n && s.charAt(j) == ';') {
                    int cp = Integer.parseInt(s, start, j, hex ? 16 : 10);
                    if (cp > 0 && cp <= Character.MAX_CODE_POINT && (cp < 0xD800 || cp > 0xDFFF)) {
                        if (cp == '@' && ats != null) {
                            ats[0]++;
                        }
                        appendDecoded(out, cp);
                        i = j + 1;
                        continue;
                    }
                }
            }
            if (c == '"' || c == '\'' || c == '>') {
                appendDecoded(out, c);
            } else {
                out.append(c);
            }
            i++;
        }
        return out.toString();
    }

    private static void appendDecoded(StringBuilder out, int cp) {
        switch (cp) {
            case '"' -> out.append("&quot;");
            case '&' -> out.append("&amp;");
            case '\'' -> out.append("&#039;");
            case '<' -> out.append("&lt;");
            case '>' -> out.append("&gt;");
            default -> out.appendCodePoint(cp);
        }
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static boolean isHex(char c) {
        return isDigit(c) || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
    }

    private static boolean isLowerHex(char c) {
        return isDigit(c) || (c >= 'a' && c <= 'f');
    }

    private static boolean isWordChar(char c) {
        return isDigit(c) || (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || c == '_';
    }

    /** A character of a class or attribute name: a class token preceded by one is part of a longer name. */
    private static boolean isNameChar(char c) {
        return isWordChar(c) || c == '-';
    }

    private static boolean isAsciiSpace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\f' || c == '\r';
    }
}
