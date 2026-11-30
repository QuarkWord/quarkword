package org.quarkword.media.markup;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The URL primitives the players are built from, with PHP's and WordPress's results: {@code add_query_arg} and
 * {@code remove_query_arg} for one name (over {@code parse_str}, {@code urlencode_deep} and {@code build_query}),
 * {@code set_url_scheme} to {@code https}, and the host and path of {@code parse_url}. PHP strings are bytes: the
 * query work runs on a byte string, one {@code char} (0 to 255) per byte, converted from and to Java text through
 * UTF-8. Linear scanners, ASCII only.
 */
final class PhpUrl {

    private static final char[] HEX = "0123456789ABCDEF".toCharArray();

    /** PHP's default {@code max_input_vars}: how many pairs one query string sets. */
    private static final int MAX_INPUT_VARS = 1000;

    /** PHP's default {@code max_input_nesting_level}: a name with more brackets than this is dropped. */
    private static final int MAX_NESTING = 64;

    private PhpUrl() {}

    /** WordPress's {@code add_query_arg(name, value, uri)}. */
    static String addQueryArg(String name, String value, String uri) {
        return text(queryArg(bytes(name), bytes(value), bytes(uri)));
    }

    /** WordPress's {@code remove_query_arg(name, uri)}. */
    static String removeQueryArg(String name, String uri) {
        return text(queryArg(bytes(name), null, bytes(uri)));
    }

    /**
     * WordPress's {@code set_url_scheme(url, 'https')}: the URL trimmed as PHP's {@code trim} does, a leading
     * {@code //} given the scheme, and any leading {@code word://} replaced by {@code https://}.
     */
    static String httpsScheme(String url) {
        String trimmed = phpTrim(url);
        if (trimmed.startsWith("//")) {
            return "https:" + trimmed;
        }
        int i = 0;
        while (i < trimmed.length() && isWord(trimmed.charAt(i))) {
            i++;
        }
        if (i > 0 && trimmed.startsWith("://", i)) {
            return "https://" + trimmed.substring(i + 3);
        }
        return trimmed;
    }

    /**
     * The host and path of PHP's {@code parse_url} for a URL starting with a scheme and {@code //}, each empty when
     * absent; both empty where PHP answers {@code false}. Control characters read as {@code _}, as PHP's parser
     * replaces them.
     */
    static String[] hostAndPath(String url) {
        StringBuilder clean = new StringBuilder(url.length());
        for (int i = 0; i < url.length(); i++) {
            char c = url.charAt(i);
            clean.append(c < 0x20 || c == 0x7F ? '_' : c);
        }
        String text = clean.toString();
        int colon = text.indexOf(':');
        if (colon <= 0 || !text.startsWith("//", colon + 1)) {
            return new String[] {"", ""};
        }
        String rest = text.substring(colon + 3);
        int end = 0;
        while (end < rest.length() && rest.charAt(end) != '/' && rest.charAt(end) != '?' && rest.charAt(end) != '#') {
            end++;
        }
        String authority = rest.substring(0, end);
        int at = authority.lastIndexOf('@');
        if (at >= 0) {
            authority = authority.substring(at + 1);
        }
        int portColon = authority.lastIndexOf(':');
        // a bracketed IPv6 host has no port unless one follows its bracket
        if (portColon >= 0 && !(authority.startsWith("[") && authority.endsWith("]"))) {
            String port = authority.substring(portColon + 1);
            authority = authority.substring(0, portColon);
            if (!port.isEmpty() && !validPort(port)) {
                return new String[] {"", ""};
            }
        }
        if (authority.isEmpty()) {
            return new String[] {"", ""};
        }
        String tail = rest.substring(end);
        int cut = tail.length();
        for (int i = 0; i < tail.length(); i++) {
            if (tail.charAt(i) == '?' || tail.charAt(i) == '#') {
                cut = i;
                break;
            }
        }
        return new String[] {authority, tail.substring(0, cut)};
    }

    /**
     * Whether PHP's {@code parse_url} accepts a port: at most five characters read as {@code strtol} reads them
     * (leading white space, an optional {@code +}, at least one digit, anything after), between 0 and 65535.
     */
    private static boolean validPort(String port) {
        if (port.length() > 5) {
            return false;
        }
        int i = 0;
        while (i < port.length() && (port.charAt(i) == ' ' || (port.charAt(i) >= '\t' && port.charAt(i) <= '\r'))) {
            i++;
        }
        if (i < port.length() && (port.charAt(i) == '+' || port.charAt(i) == '-')) {
            if (port.charAt(i) == '-') {
                return false;
            }
            i++;
        }
        int value = 0;
        int digits = 0;
        while (i < port.length() && port.charAt(i) >= '0' && port.charAt(i) <= '9') {
            value = value * 10 + (port.charAt(i) - '0');
            digits++;
            i++;
        }
        return digits > 0 && value <= 65535;
    }

    /** {@code add_query_arg} on byte strings; a null value removes the name. */
    private static String queryArg(String name, String value, String uri) {
        String fragment = "";
        String rest = uri;
        int hash = uri.indexOf('#');
        if (hash >= 0) {
            fragment = uri.substring(hash);
            rest = uri.substring(0, hash);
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
        if (value == null) {
            qs.remove(name);
        } else {
            qs.put(name, value);
        }
        String built = dropEqualsBeforeEmpty(trim(buildQuery(qs), '?'));
        String result = rtrim(protocol + base + built + fragment, '?');
        return result.replace("?#", "#");
    }

    // ---- parse_str / build_query ----------------------------------------------------------------------------------

    /**
     * PHP's {@code parse_str}: the pairs split on {@code &}, names and values url-decoded, empty names dropped; in a
     * name, leading spaces are dropped and spaces and dots before any bracket become {@code _}; {@code a[]} appends at
     * the array's next free index and {@code a[k]} sets its key {@code k}, nested as written; a later value replaces
     * an earlier one in its place; a name nested more than 64 levels deep removes its variable. Only the first
     * {@value #MAX_INPUT_VARS} pairs that are not empty are read.
     */
    private static Map<String, Object> parseStr(String raw) {
        Map<String, Object> result = new LinkedHashMap<>();
        // PHP reads the query as a C string: it ends at the first NUL byte
        int nul = raw.indexOf('\0');
        String query = nul < 0 ? raw : raw.substring(0, nul);
        int count = 0;
        int start = 0;
        while (start < query.length() && count < MAX_INPUT_VARS) {
            int end = query.indexOf('&', start);
            if (end < 0) {
                end = query.length();
            }
            if (end > start) {
                count++;
                int equals = start;
                while (equals < end && query.charAt(equals) != '=') {
                    equals++;
                }
                boolean hasValue = equals < end;
                String name = urldecode(query.substring(start, hasValue ? equals : end));
                String value = hasValue ? urldecode(query.substring(equals + 1, end)) : "";
                register(result, name, value);
            }
            start = end + 1;
        }
        return result;
    }

    /** An array that parsing builds: it keeps PHP's next free index, the key an appending {@code []} takes. */
    private static final class PhpArray extends LinkedHashMap<String, Object> {

        private static final long serialVersionUID = 1L;

        private long next = Long.MIN_VALUE;

        String appendKey() {
            String key = Long.toString(next == Long.MIN_VALUE ? 0 : next);
            return containsKey(key) ? null : key;
        }

        void used(String key) {
            Long index = integerKey(key);
            if (index != null && (next == Long.MIN_VALUE || index >= next)) {
                next = index < Long.MAX_VALUE ? index + 1 : Long.MAX_VALUE;
            }
        }
    }

    /** The integer PHP makes of a decimal array key, or null ({@code 05}, {@code -0}, {@code  7}). */
    private static Long integerKey(String key) {
        int from = key.startsWith("-") ? 1 : 0;
        String number = key.substring(from);
        if (!digits(number)
                || number.length() > 19
                || (number.charAt(0) == '0' && (number.length() > 1 || from == 1))) {
            return null;
        }
        try {
            return Long.parseLong(key);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static void register(Map<String, Object> target, String decodedName, String value) {
        // a decoded name ends at a NUL byte
        int nul = decodedName.indexOf('\0');
        String rawName = nul < 0 ? decodedName : decodedName.substring(0, nul);
        int skip = 0;
        while (skip < rawName.length() && rawName.charAt(skip) == ' ') {
            skip++;
        }
        String name = rawName.substring(skip);
        int bracket = name.indexOf('[');
        if (bracket == 0) {
            // a name that starts with a bracket has no variable name
            return;
        }
        String base;
        List<String> indexes = new ArrayList<>();
        int levels = 0;
        if (bracket < 0) {
            base = underscores(name);
        } else {
            int close = name.indexOf(']', bracket);
            if (close < 0) {
                // an unmatched bracket becomes an underscore, and so do the spaces, dots and brackets after it
                base = underscores(name.substring(0, bracket)) + "_"
                        + underscores(name.substring(bracket + 1)).replace('[', '_');
            } else {
                base = underscores(name.substring(0, bracket));
                int at = bracket;
                while (at < name.length() && name.charAt(at) == '[') {
                    levels++;
                    int end = name.indexOf(']', at);
                    if (end < 0) {
                        break;
                    }
                    indexes.add(name.substring(at + 1, end));
                    at = end + 1;
                }
            }
        }
        if (base.isEmpty()) {
            return;
        }
        if (levels > MAX_NESTING) {
            target.remove(base);
            return;
        }
        Map<String, Object> level = target;
        String key = base;
        for (String index : indexes) {
            Object existing = level.get(key);
            PhpArray child;
            if (existing instanceof PhpArray array) {
                child = array;
            } else {
                child = new PhpArray();
                level.put(key, child);
            }
            level = child;
            key = index.isEmpty() ? child.appendKey() : index;
            if (key == null) {
                return;
            }
            child.used(key);
        }
        level.put(key, value);
    }

    private static String underscores(String name) {
        return name.replace(' ', '_').replace('.', '_');
    }

    /** WordPress's {@code build_query}: {@code name=value} joined by {@code &}, nothing encoded; nested names bracketed. */
    private static String buildQuery(Map<String, Object> data) {
        StringBuilder out = new StringBuilder();
        build(data, "", out);
        return out.toString();
    }

    @SuppressWarnings("unchecked")
    private static void build(Map<String, Object> data, String prefix, StringBuilder out) {
        for (Map.Entry<String, Object> entry : data.entrySet()) {
            String name = prefix.isEmpty() ? entry.getKey() : prefix + "%5B" + entry.getKey() + "%5D";
            Object value = entry.getValue();
            if (value instanceof Map<?, ?> map) {
                build((Map<String, Object>) map, name, out);
            } else {
                if (!out.isEmpty()) {
                    out.append('&');
                }
                out.append(name).append('=').append(value);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> urlencodeDeep(Map<String, Object> data) {
        Map<String, Object> encoded = new LinkedHashMap<>();
        data.forEach((key, value) -> encoded.put(
                key,
                value instanceof Map<?, ?> map ? urlencodeDeep((Map<String, Object>) map) : urlencode((String) value)));
        return encoded;
    }

    // ---- encoding -------------------------------------------------------------------------------------------------

    /** The UTF-8 bytes of {@code text} as a byte string. */
    private static String bytes(String text) {
        return new String(text.getBytes(StandardCharsets.UTF_8), StandardCharsets.ISO_8859_1);
    }

    /** The byte string {@code bytes} read as UTF-8. */
    private static String text(String bytes) {
        return new String(bytes.getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8);
    }

    /** PHP's {@code urlencode}: letters, digits and {@code -_.} kept, a space as {@code +}, every other byte {@code %XX}. */
    private static String urlencode(String bytes) {
        StringBuilder out = new StringBuilder(bytes.length() + 8);
        for (int i = 0; i < bytes.length(); i++) {
            char c = bytes.charAt(i);
            if ((c >= 'a' && c <= 'z')
                    || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9')
                    || c == '-'
                    || c == '_'
                    || c == '.') {
                out.append(c);
            } else if (c == ' ') {
                out.append('+');
            } else {
                out.append('%').append(HEX[(c >> 4) & 0xF]).append(HEX[c & 0xF]);
            }
        }
        return out.toString();
    }

    /** PHP's {@code urldecode}: {@code +} is a space, {@code %XX} a byte; a {@code %} not followed by two hex digits stays. */
    private static String urldecode(String bytes) {
        StringBuilder out = new StringBuilder(bytes.length());
        for (int i = 0; i < bytes.length(); i++) {
            char c = bytes.charAt(i);
            if (c == '+') {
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

    private static int hex(char c) {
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

    // ---- small string helpers -------------------------------------------------------------------------------------

    /** {@code text} with every {@code =} followed by {@code &} or the end removed. */
    private static String dropEqualsBeforeEmpty(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '=' && (i + 1 == text.length() || text.charAt(i + 1) == '&')) {
                continue;
            }
            out.append(c);
        }
        return out.toString();
    }

    private static boolean startsWithAsciiIgnoreCase(String text, String prefix) {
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

    private static String trim(String text, char c) {
        int start = 0;
        while (start < text.length() && text.charAt(start) == c) {
            start++;
        }
        return rtrim(text.substring(start), c);
    }

    private static String rtrim(String text, char c) {
        int end = text.length();
        while (end > 0 && text.charAt(end - 1) == c) {
            end--;
        }
        return text.substring(0, end);
    }

    /** PHP's {@code trim}: spaces, tabs, line feeds, carriage returns, NUL and vertical tabs off both ends. */
    static String phpTrim(String text) {
        int from = 0;
        int to = text.length();
        while (from < to && trimmed(text.charAt(from))) {
            from++;
        }
        while (to > from && trimmed(text.charAt(to - 1))) {
            to--;
        }
        return text.substring(from, to);
    }

    private static boolean trimmed(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\u0000' || c == '\u000B';
    }

    private static boolean isWord(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_';
    }

    private static boolean digits(String text) {
        if (text.isEmpty()) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) < '0' || text.charAt(i) > '9') {
                return false;
            }
        }
        return true;
    }
}
