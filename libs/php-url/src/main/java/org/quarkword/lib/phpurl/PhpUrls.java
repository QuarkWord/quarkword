package org.quarkword.lib.phpurl;

import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * PHP's URL functions and WordPress's query-argument helpers, with their results: {@code parse_url},
 * {@code parse_str} (and PHP's reading of a form body), {@code urlencode}, {@code rawurlencode}, {@code urldecode},
 * {@code rawurldecode}, and WordPress's {@code build_query}, {@code urlencode_deep}, {@code rawurlencode_deep},
 * {@code add_query_arg}, {@code remove_query_arg}, {@code trailingslashit} and {@code untrailingslashit}.
 *
 * <p>PHP strings are bytes. Every function here works on a <em>byte string</em>: a Java string with one {@code char}
 * (0 to 255) per byte. {@link #bytes} makes one from Java text (its UTF-8 bytes) and {@link #text} reads one back as
 * UTF-8. A {@code char} above 255 in an argument is not a byte, so it is read as its UTF-8 bytes: plain Java text
 * without Latin-1 letters can be passed as it is ({@code rawurlencode("☃")} is {@code %E2%98%83}), while
 * {@code "é"} must go through {@link #bytes} to be read as UTF-8 ({@code %C3%A9}) rather than as the single byte
 * 0xE9.
 *
 * <p>Arrays are maps in PHP's key order, keys as text ({@code "0"}, {@code "05"}); a value is a byte string or a
 * nested map. Where a function takes values ({@link #buildQuery}, {@link #addQueryArg(Map, String)}), a value may also
 * be a {@link Boolean} (written {@code 1} or {@code 0}), a number (its decimal text) or null (left out).
 *
 * <p>Every function reads its input once, in time and memory linear in its length. Stateless and thread-safe.
 */
public final class PhpUrls {

    /** PHP's default {@code max_input_vars}: how many variables one query string or form body sets. */
    public static final int MAX_INPUT_VARS = 1000;

    /** PHP's default {@code max_input_nesting_level}: a name with more brackets than this is dropped. */
    public static final int MAX_INPUT_NESTING_LEVEL = 64;

    private static final char[] HEX = "0123456789ABCDEF".toCharArray();

    private PhpUrls() {}

    // ---- bytes ----------------------------------------------------------------------------------------------------

    /** The UTF-8 bytes of {@code text} as a byte string. */
    public static String bytes(String text) {
        Objects.requireNonNull(text, "text");
        return new String(text.getBytes(StandardCharsets.UTF_8), StandardCharsets.ISO_8859_1);
    }

    /** The byte string {@code bytes} read as UTF-8; a byte sequence that is not UTF-8 reads as U+FFFD. */
    public static String text(String bytes) {
        Objects.requireNonNull(bytes, "bytes");
        return new String(raw(bytes).getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8);
    }

    /** {@code text} as a byte string: each {@code char} above 255 replaced by its UTF-8 bytes. */
    static String raw(String text) {
        int i = 0;
        while (i < text.length() && text.charAt(i) <= 0xFF) {
            i++;
        }
        if (i == text.length()) {
            return text;
        }
        StringBuilder out = new StringBuilder(text.length() + 16);
        out.append(text, 0, i);
        while (i < text.length()) {
            char c = text.charAt(i);
            if (c <= 0xFF) {
                out.append(c);
                i++;
                continue;
            }
            int end = i + 1;
            if (Character.isHighSurrogate(c) && end < text.length() && Character.isLowSurrogate(text.charAt(end))) {
                end++;
            }
            byte[] utf8 = text.substring(i, end).getBytes(StandardCharsets.UTF_8);
            for (byte b : utf8) {
                out.append((char) (b & 0xFF));
            }
            i = end;
        }
        return out.toString();
    }

    // ---- encoding -------------------------------------------------------------------------------------------------

    /** PHP's {@code urlencode}: letters, digits and {@code -_.} kept, a space as {@code +}, every other byte {@code %XX}. */
    public static String urlencode(String bytes) {
        return encode(raw(Objects.requireNonNull(bytes, "bytes")), false);
    }

    /** PHP's {@code rawurlencode}: letters, digits and {@code -_.~} kept, every other byte {@code %XX}. */
    public static String rawurlencode(String bytes) {
        return encode(raw(Objects.requireNonNull(bytes, "bytes")), true);
    }

    private static String encode(String bytes, boolean raw) {
        StringBuilder out = new StringBuilder(bytes.length() + 8);
        for (int i = 0; i < bytes.length(); i++) {
            char c = bytes.charAt(i);
            if ((c >= 'a' && c <= 'z')
                    || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9')
                    || c == '-'
                    || c == '_'
                    || c == '.'
                    || (raw && c == '~')) {
                out.append(c);
            } else if (!raw && c == ' ') {
                out.append('+');
            } else {
                out.append('%').append(HEX[(c >> 4) & 0xF]).append(HEX[c & 0xF]);
            }
        }
        return out.toString();
    }

    /** PHP's {@code urldecode}: {@code +} is a space, {@code %XX} a byte; a {@code %} not followed by two hex digits stays. */
    public static String urldecode(String bytes) {
        return decode(raw(Objects.requireNonNull(bytes, "bytes")), true);
    }

    /** PHP's {@code rawurldecode}: {@code %XX} is a byte, {@code +} stays. */
    public static String rawurldecode(String bytes) {
        return decode(raw(Objects.requireNonNull(bytes, "bytes")), false);
    }

    private static String decode(String bytes, boolean plusIsSpace) {
        if (bytes.indexOf('%') < 0 && (!plusIsSpace || bytes.indexOf('+') < 0)) {
            return bytes;
        }
        StringBuilder out = new StringBuilder(bytes.length());
        for (int i = 0; i < bytes.length(); i++) {
            char c = bytes.charAt(i);
            if (plusIsSpace && c == '+') {
                out.append(' ');
            } else if (c == '%'
                    && i + 2 < bytes.length()
                    && hex(bytes.charAt(i + 1)) >= 0
                    && hex(bytes.charAt(i + 2)) >= 0) {
                out.append((char) (hex(bytes.charAt(i + 1)) * 16 + hex(bytes.charAt(i + 2))));
                i += 2;
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    /** The value of an ASCII hex digit, or -1. */
    static int hex(char c) {
        if (c >= '0' && c <= '9') {
            return c - '0';
        }
        if (c >= 'a' && c <= 'f') {
            return c - 'a' + 10;
        }
        if (c >= 'A' && c <= 'F') {
            return c - 'A' + 10;
        }
        return -1;
    }

    // ---- parse_url ------------------------------------------------------------------------------------------------

    /**
     * PHP 8.4's {@code parse_url}: the URL's parts, or empty where PHP answers {@code false} (no host after
     * {@code //}, a port that is not a number from 0 to 65535 or is longer than five characters). Control characters
     * in the parts read as {@code _}.
     */
    public static Optional<ParsedUrl> parseUrl(String url) {
        return UrlParser.parse(raw(Objects.requireNonNull(url, "url")));
    }

    // ---- parse_str / build_query ----------------------------------------------------------------------------------

    /**
     * PHP 8.4's {@code parse_str} (and its {@code $_GET}). The query ends at its first NUL byte. Pairs are split on
     * {@code &}, empty pairs skipped, and names and values url-decoded; a pair with an empty name is dropped.
     *
     * <p>In a name, which ends at a decoded NUL byte, leading spaces are dropped, and spaces and dots before the first
     * bracket become {@code _}. {@code a[]} appends to an array at its next free index, and so does an index of exactly one
     * white-space byte ({@code a[ ]}, {@code a[%09]}; {@code a[  ]} and {@code a[ x]} keep their text); {@code a[k]}
     * sets its key {@code k}, nested as written; text after a closing bracket that does not open another is ignored. An opening
     * bracket with no closing bracket after it is no index: in the first one, it and the spaces, dots and brackets
     * after it become {@code _} ({@code a[b.c} is {@code a_b_c}); in a later one the value goes to the index before
     * it. A later value replaces an earlier one in its place, and an index on a string makes it an array.
     *
     * <p>PHP's default limits apply: only the first {@value #MAX_INPUT_VARS} pairs that are not empty are read (a
     * pair without a name counts), and a name nested more than {@value #MAX_INPUT_NESTING_LEVEL} levels deep removes
     * its variable.
     */
    public static Map<String, Object> parseStr(String query) {
        return QueryArgs.parse(
                raw(Objects.requireNonNull(query, "query")), false, MAX_INPUT_VARS, MAX_INPUT_NESTING_LEVEL);
    }

    /**
     * PHP's {@code $_POST} of an {@code application/x-www-form-urlencoded} body: read as {@link #parseStr} reads a
     * query, except that a NUL byte does not end it, every pair counts towards {@code max_input_vars}, an empty one
     * too (not an empty end after a final {@code &}), and PHP stops only after it registered one pair more than the
     * limit.
     */
    public static Map<String, Object> parsePost(String body) {
        return QueryArgs.parse(
                raw(Objects.requireNonNull(body, "body")), true, MAX_INPUT_VARS, MAX_INPUT_NESTING_LEVEL);
    }

    /**
     * WordPress's {@code build_query}: {@code name=value} joined by {@code &}, nothing encoded; nested names written
     * {@code a%5Bk%5D}; a null value left out, false written {@code 0}; an empty array writes an empty piece. As in
     * WordPress, the members of an array named {@code 0} are written without that name.
     */
    public static String buildQuery(Map<String, ?> data) {
        return raw(QueryArgs.build(Objects.requireNonNull(data, "data")));
    }

    /** WordPress's {@code urlencode_deep}: every value, nested ones too, passed through {@link #urlencode}. */
    public static Map<String, Object> urlencodeDeep(Map<String, ?> data) {
        return deep(Objects.requireNonNull(data, "data"), false);
    }

    /** WordPress's {@code rawurlencode_deep}: every value, nested ones too, passed through {@link #rawurlencode}. */
    public static Map<String, Object> rawurlencodeDeep(Map<String, ?> data) {
        return deep(Objects.requireNonNull(data, "data"), true);
    }

    private static Map<String, Object> deep(Map<String, ?> data, boolean raw) {
        Map<String, Object> encoded = new LinkedHashMap<>();
        data.forEach((key, value) -> {
            if (value instanceof Map<?, ?> map) {
                @SuppressWarnings("unchecked")
                Map<String, ?> nested = (Map<String, ?>) map;
                encoded.put(key, deep(nested, raw));
            } else if (value == null) {
                encoded.put(key, null);
            } else {
                String text = raw(QueryArgs.scalar(value));
                encoded.put(key, raw ? encode(text, true) : encode(text, false));
            }
        });
        return encoded;
    }

    // ---- add_query_arg / remove_query_arg -------------------------------------------------------------------------

    /**
     * WordPress's {@code add_query_arg(args, uri)}. The fragment is set aside, and a leading {@code http://} or
     * {@code https://} (in any case) is set aside and written back in lower case. The query is what follows the
     * first {@code ?}; without one, a {@code uri} that has no scheme but an {@code =} is all query. That query is
     * parsed, url-encoded again, and {@code args} are set into it in order (an existing name keeps its place; a null
     * or false value removes the name). It is rebuilt with {@link #buildQuery}, {@code ?} trimmed from both ends of
     * it, and an {@code =} before an empty value dropped; a {@code ?} left at the end, or before the fragment, is
     * removed. {@code args} values are written as they are, not encoded.
     */
    public static String addQueryArg(Map<String, ?> args, String uri) {
        Objects.requireNonNull(args, "args");
        Objects.requireNonNull(uri, "uri");
        String rest = raw(uri);
        String fragment = "";
        int hash = rest.indexOf('#');
        if (hash >= 0) {
            fragment = rest.substring(hash);
            rest = rest.substring(0, hash);
        }
        String protocol = "";
        if (startsWithAsciiIgnoreCase(rest, "http://")) {
            protocol = "http://";
            rest = rest.substring(7);
        } else if (startsWithAsciiIgnoreCase(rest, "https://")) {
            protocol = "https://";
            rest = rest.substring(8);
        }
        String base;
        String query;
        int question = rest.indexOf('?');
        if (question >= 0) {
            base = rest.substring(0, question + 1);
            query = rest.substring(question + 1);
        } else if (!protocol.isEmpty() || rest.indexOf('=') < 0) {
            base = rest + "?";
            query = "";
        } else {
            base = "";
            query = rest;
        }
        Map<String, Object> qs = urlencodeDeep(parseStr(query));
        args.forEach((key, value) -> {
            String name = raw(Objects.requireNonNull(key, "key"));
            if (value == null || Boolean.FALSE.equals(value)) {
                qs.remove(name);
            } else {
                qs.put(name, value instanceof Map<?, ?> ? value : raw(QueryArgs.scalar(value)));
            }
        });
        String built = dropEqualsBeforeEmpty(trim(buildQuery(qs), '?'));
        String result = rtrim(protocol + base + built + fragment, '?');
        return result.contains("?#") ? result.replace("?#", "#") : result;
    }

    /** WordPress's {@code add_query_arg(key, value, uri)}; a null {@code value} removes {@code key}. */
    public static String addQueryArg(String key, String value, String uri) {
        Map<String, Object> args = new LinkedHashMap<>();
        args.put(Objects.requireNonNull(key, "key"), value);
        return addQueryArg(args, uri);
    }

    /** WordPress's {@code remove_query_arg(key, uri)}: {@code add_query_arg(key, false, uri)}. */
    public static String removeQueryArg(String key, String uri) {
        return addQueryArg(key, null, uri);
    }

    /** WordPress's {@code remove_query_arg(keys, uri)}: {@link #removeQueryArg(String, String)} for each key in turn. */
    public static String removeQueryArg(Collection<String> keys, String uri) {
        String result = Objects.requireNonNull(uri, "uri");
        for (String key : List.copyOf(keys)) {
            result = removeQueryArg(key, result);
        }
        return result;
    }

    /**
     * {@code text} with every {@code =} removed that is followed by {@code &}, by the end, or by a line feed that ends
     * the text (where PCRE's {@code $} also matches).
     */
    private static String dropEqualsBeforeEmpty(String text) {
        StringBuilder out = new StringBuilder(text.length());
        int last = text.length() - 1;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '=' && (i == last || text.charAt(i + 1) == '&' || (i + 1 == last && text.charAt(i + 1) == '\n'))) {
                continue;
            }
            out.append(c);
        }
        return out.toString();
    }

    /** Whether {@code text} starts with the lower-case ASCII {@code prefix}, ignoring ASCII case only. */
    static boolean startsWithAsciiIgnoreCase(String text, String prefix) {
        if (text.length() < prefix.length()) {
            return false;
        }
        for (int i = 0; i < prefix.length(); i++) {
            char c = text.charAt(i);
            char lower = c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c;
            if (lower != prefix.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    // ---- slashes --------------------------------------------------------------------------------------------------

    /** WordPress's {@code trailingslashit}: trailing slashes and backslashes replaced by one slash. */
    public static String trailingslashit(String text) {
        return untrailingslashit(text) + "/";
    }

    /** WordPress's {@code untrailingslashit}: trailing slashes and backslashes removed. */
    public static String untrailingslashit(String text) {
        int end = text.length();
        while (end > 0 && (text.charAt(end - 1) == '/' || text.charAt(end - 1) == '\\')) {
            end--;
        }
        return text.substring(0, end);
    }

    static String trim(String text, char c) {
        int start = 0;
        while (start < text.length() && text.charAt(start) == c) {
            start++;
        }
        return rtrim(text.substring(start), c);
    }

    static String rtrim(String text, char c) {
        int end = text.length();
        while (end > 0 && text.charAt(end - 1) == c) {
            end--;
        }
        return text.substring(0, end);
    }
}
