package org.quarkword.importwxr.runtime;

import java.net.IDN;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * An {@code http:} or {@code https:} URL parsed and serialised as the WHATWG URL standard does, which is how WordPress's
 * importer reads and writes the URLs it rewrites: the scheme and host lower-cased, a default port dropped, dot segments
 * resolved, a backslash read as a slash, and spaces, quotes, non-ASCII and the other characters of each component's
 * percent-encode set percent-encoded as UTF-8. Other schemes are not parsed, and neither is a host name longer than 253
 * characters. Every step is linear in the input.
 */
final class WebUrl {

    final String scheme;
    /** {@code user[:password]} as serialised, or null. */
    final String userinfo;

    final String host;
    /** -1 for none or the scheme's default. */
    final int port;
    /** The serialised path segments: {@code /a/b/} is {@code [a, b, ""]}, {@code /} is {@code [""]}. */
    final List<String> segments;
    /** Without the {@code ?}; null for none. */
    final String query;
    /** Without the {@code #}; null for none. */
    final String fragment;

    private WebUrl(
            String scheme,
            String userinfo,
            String host,
            int port,
            List<String> segments,
            String query,
            String fragment) {
        this.scheme = scheme;
        this.userinfo = userinfo;
        this.host = host;
        this.port = port;
        this.segments = segments;
        this.query = query;
        this.fragment = fragment;
    }

    WebUrl withOrigin(WebUrl origin, List<String> newSegments) {
        return new WebUrl(origin.scheme, userinfo, origin.host, origin.port, newSegments, query, fragment);
    }

    /**
     * Parses {@code input} against {@code base} (null for none); null when it fails, when the scheme is not http or
     * https, or when it is relative and there is no base.
     */
    static WebUrl parse(String input, WebUrl base) {
        String s = stripTabsAndNewlines(trim(input));
        int schemeEnd = schemeEnd(s);
        String reference = s;
        if (schemeEnd > 0) {
            String scheme = asciiLower(s.substring(0, schemeEnd));
            if (!scheme.equals("http") && !scheme.equals("https")) {
                return null;
            }
            String rest = s.substring(schemeEnd + 1);
            if (base == null || !base.scheme.equals(scheme)) {
                return authority(scheme, skipSlashes(rest));
            }
            // the base's own scheme: what follows is a relative reference (http:x, http:/x, http:#f)
            reference = rest;
        } else if (base == null) {
            return null;
        }
        if (reference.length() >= 2 && isSlash(reference.charAt(0)) && isSlash(reference.charAt(1))) {
            return authority(base.scheme, skipSlashes(reference));
        }
        return relative(reference, base);
    }

    /** The segments of a serialised path (starting with a slash), dot segments resolved. */
    static List<String> segmentsOf(String path) {
        return List.copyOf(path(List.of(), path));
    }

    /** {@code scheme://host[:port]}, without credentials. */
    String origin() {
        StringBuilder out = new StringBuilder(scheme).append("://").append(host);
        if (port >= 0) {
            out.append(':').append(port);
        }
        return out.toString();
    }

    /** The URL as WHATWG serialises it. */
    String serialize() {
        StringBuilder out = new StringBuilder(scheme).append("://");
        if (userinfo != null) {
            out.append(userinfo).append('@');
        }
        out.append(host);
        if (port >= 0) {
            out.append(':').append(port);
        }
        appendPathQueryFragment(out);
        return out.toString();
    }

    private void appendPathQueryFragment(StringBuilder out) {
        for (String segment : segments) {
            out.append('/').append(segment);
        }
        if (query != null) {
            out.append('?').append(query);
        }
        if (fragment != null) {
            out.append('#').append(fragment);
        }
    }

    /** The serialised path: {@code /} and the segments joined by slashes. */
    String path() {
        StringBuilder out = new StringBuilder();
        for (String segment : segments) {
            out.append('/').append(segment);
        }
        return out.toString();
    }

    /** Whether the serialised path ends with a slash: {@code /} and {@code /a/} do, {@code /a} does not. */
    boolean pathEndsWithSlash() {
        return segments.get(segments.size() - 1).isEmpty();
    }

    // ---- parsing ----

    private static WebUrl relative(String s, WebUrl base) {
        if (!s.isEmpty() && isSlash(s.charAt(0))) {
            return rest(base.scheme, base.userinfo, base.host, base.port, new ArrayList<>(), s, false);
        }
        if (s.isEmpty()) {
            return new WebUrl(base.scheme, base.userinfo, base.host, base.port, base.segments, base.query, null);
        }
        if (s.charAt(0) == '?') {
            return rest(base.scheme, base.userinfo, base.host, base.port, base.segments, s, true);
        }
        if (s.charAt(0) == '#') {
            String fragment = encode(s.substring(1), FRAGMENT);
            return new WebUrl(base.scheme, base.userinfo, base.host, base.port, base.segments, base.query, fragment);
        }
        List<String> merged = new ArrayList<>(base.segments);
        merged.remove(merged.size() - 1);
        return rest(base.scheme, base.userinfo, base.host, base.port, merged, "/" + s, false);
    }

    private static WebUrl authority(String scheme, String s) {
        int end = 0;
        while (end < s.length()) {
            char c = s.charAt(end);
            if (isSlash(c) || c == '?' || c == '#') {
                break;
            }
            end++;
        }
        String authority = s.substring(0, end);
        String userinfo = null;
        int at = authority.lastIndexOf('@');
        if (at >= 0) {
            userinfo = userinfo(authority.substring(0, at));
            authority = authority.substring(at + 1);
        }
        int colon = portColon(authority);
        String hostText = colon < 0 ? authority : authority.substring(0, colon);
        int port = -1;
        if (colon >= 0) {
            port = port(authority.substring(colon + 1), scheme);
            if (port == -2) {
                return null;
            }
        }
        String host = host(hostText);
        if (host == null) {
            return null;
        }
        return rest(scheme, userinfo, host, port, new ArrayList<>(), s.substring(end), false);
    }

    /** Path (when not keepPath), query and fragment from {@code s}, which starts with a slash, '?', '#' or nothing. */
    private static WebUrl rest(
            String scheme, String userinfo, String host, int port, List<String> segments, String s, boolean keepPath) {
        int hash = s.indexOf('#');
        String fragment = hash < 0 ? null : encode(s.substring(hash + 1), FRAGMENT);
        String beforeHash = hash < 0 ? s : s.substring(0, hash);
        int question = beforeHash.indexOf('?');
        String query = question < 0 ? null : encode(beforeHash.substring(question + 1), QUERY);
        String path = question < 0 ? beforeHash : beforeHash.substring(0, question);
        List<String> resolved = keepPath ? segments : path(segments, path);
        return new WebUrl(scheme, userinfo, host, port, List.copyOf(resolved), query, fragment);
    }

    /** Appends the segments of {@code path} (empty or starting with a slash) to {@code into}, resolving dots. */
    private static List<String> path(List<String> into, String path) {
        List<String> out = new ArrayList<>(into);
        if (path.isEmpty()) {
            if (out.isEmpty()) {
                out.add("");
            }
            return out;
        }
        int start = 1;
        while (true) {
            int end = start;
            while (end < path.length() && !isSlash(path.charAt(end))) {
                end++;
            }
            String raw = path.substring(start, end);
            boolean last = end >= path.length();
            if (isDoubleDot(raw)) {
                if (!out.isEmpty()) {
                    out.remove(out.size() - 1);
                }
                if (last) {
                    out.add("");
                }
            } else if (isSingleDot(raw)) {
                if (last) {
                    out.add("");
                }
            } else {
                out.add(encode(raw, PATH));
            }
            if (last) {
                break;
            }
            start = end + 1;
        }
        if (out.isEmpty()) {
            out.add("");
        }
        return out;
    }

    private static String userinfo(String raw) {
        int colon = raw.indexOf(':');
        String user = encode(colon < 0 ? raw : raw.substring(0, colon), USERINFO);
        String password = colon < 0 ? "" : encode(raw.substring(colon + 1), USERINFO);
        if (user.isEmpty() && password.isEmpty()) {
            return null;
        }
        return password.isEmpty() ? user : user + ":" + password;
    }

    /** The colon that starts the port, outside an IPv6 literal; -1 for none. */
    private static int portColon(String authority) {
        boolean inBrackets = false;
        for (int i = 0; i < authority.length(); i++) {
            char c = authority.charAt(i);
            if (c == '[') {
                inBrackets = true;
            } else if (c == ']') {
                inBrackets = false;
            } else if (c == ':' && !inBrackets) {
                return i;
            }
        }
        return -1;
    }

    /** -1 for none or the default, -2 when invalid. */
    private static int port(String digits, String scheme) {
        if (digits.isEmpty()) {
            return -1;
        }
        long value = 0;
        for (int i = 0; i < digits.length(); i++) {
            char c = digits.charAt(i);
            if (!isAsciiDigit(c)) {
                return -2;
            }
            value = value * 10 + (c - '0');
            if (value > 65535) {
                return -2;
            }
        }
        int defaultPort = scheme.equals("https") ? 443 : 80;
        return value == defaultPort ? -1 : (int) value;
    }

    // ---- hosts ----

    /** The longest host name, in characters, before and after its IDN encoding; a longer one does not parse. */
    static final int MAX_HOST_CHARS = 253;

    private static String host(String text) {
        if (text.isEmpty()) {
            return null;
        }
        if (text.charAt(0) == '[') {
            if (text.charAt(text.length() - 1) != ']') {
                return null;
            }
            String ipv6 = Ipv6.parse(text.substring(1, text.length() - 1));
            return ipv6 == null ? null : "[" + ipv6 + "]";
        }
        String decoded = percentDecode(text);
        if (decoded.length() > MAX_HOST_CHARS) {
            return null;
        }
        String ascii;
        if (isAscii(decoded)) {
            ascii = asciiLower(decoded);
        } else {
            try {
                ascii = asciiLower(IDN.toASCII(decoded, IDN.ALLOW_UNASSIGNED));
            } catch (RuntimeException e) {
                // a label the IDN rules refuse, in whatever way the platform reports it: not a host
                return null;
            }
        }
        if (ascii.isEmpty() || ascii.length() > MAX_HOST_CHARS) {
            return null;
        }
        for (int i = 0; i < ascii.length(); i++) {
            if (isForbiddenDomainChar(ascii.charAt(i))) {
                return null;
            }
        }
        if (endsInNumber(ascii)) {
            return ipv4(ascii);
        }
        return ascii;
    }

    private static boolean isForbiddenDomainChar(char c) {
        return c <= 0x20 || c == 0x7F || c >= 0x80 || "#%/:<>?@[\\]^|".indexOf(c) >= 0;
    }

    private static boolean endsInNumber(String host) {
        int end = host.length();
        if (host.endsWith(".")) {
            if (host.length() == 1) {
                return false;
            }
            end--;
        }
        int start = host.lastIndexOf('.', end - 1) + 1;
        if (start >= end) {
            return false;
        }
        boolean digits = true;
        for (int i = start; i < end; i++) {
            if (!isAsciiDigit(host.charAt(i))) {
                digits = false;
                break;
            }
        }
        if (digits) {
            return true;
        }
        if (end - start >= 2 && host.charAt(start) == '0' && (host.charAt(start + 1) == 'x')) {
            for (int i = start + 2; i < end; i++) {
                if (Character.digit(host.charAt(i), 16) < 0) {
                    return false;
                }
            }
            return true;
        }
        return false;
    }

    private static String ipv4(String host) {
        List<String> parts = new ArrayList<>();
        int from = 0;
        for (int dot = host.indexOf('.'); dot >= 0; dot = host.indexOf('.', from)) {
            parts.add(host.substring(from, dot));
            from = dot + 1;
        }
        parts.add(host.substring(from));
        if (parts.size() > 1 && parts.get(parts.size() - 1).isEmpty()) {
            parts.remove(parts.size() - 1);
        }
        if (parts.size() > 4) {
            return null;
        }
        long[] numbers = new long[parts.size()];
        for (int i = 0; i < parts.size(); i++) {
            long n = ipv4Number(parts.get(i));
            if (n < 0) {
                return null;
            }
            numbers[i] = n;
        }
        for (int i = 0; i < numbers.length - 1; i++) {
            if (numbers[i] > 255) {
                return null;
            }
        }
        long last = numbers[numbers.length - 1];
        if (last >= 1L << (8 * (5 - numbers.length))) {
            return null;
        }
        long address = last;
        for (int i = 0; i < numbers.length - 1; i++) {
            address += numbers[i] << (8 * (3 - i));
        }
        return ((address >> 24) & 255) + "." + ((address >> 16) & 255) + "." + ((address >> 8) & 255) + "."
                + (address & 255);
    }

    /** -1 when invalid; values past 2^32 are reported as 2^32 so the range check fails. */
    private static long ipv4Number(String part) {
        if (part.isEmpty()) {
            return -1;
        }
        int radix = 10;
        String digits = part;
        if (part.length() >= 2 && part.charAt(0) == '0' && (part.charAt(1) == 'x' || part.charAt(1) == 'X')) {
            radix = 16;
            digits = part.substring(2);
        } else if (part.length() >= 2 && part.charAt(0) == '0') {
            radix = 8;
            digits = part.substring(1);
        }
        long value = 0;
        for (int i = 0; i < digits.length(); i++) {
            int d = digits.charAt(i) > 0x7F ? -1 : Character.digit(digits.charAt(i), radix);
            if (d < 0) {
                return -1;
            }
            value = Math.min(value * radix + d, 1L << 32);
        }
        return value;
    }

    // ---- percent-encoding ----

    private static final int FRAGMENT = 1;
    private static final int QUERY = 2;
    private static final int PATH = 3;
    private static final int USERINFO = 4;

    private static boolean inSet(int c, int set) {
        if (c < 0x20 || c > 0x7E) {
            return true;
        }
        if (c == ' ' || c == '"' || c == '<' || c == '>') {
            return true;
        }
        return switch (set) {
            case FRAGMENT -> c == '`';
            case QUERY -> c == '#' || c == '\'';
            case PATH -> c == '#' || c == '?' || c == '`' || c == '{' || c == '}';
            default -> "#?`{}/:;=@[\\]^|".indexOf(c) >= 0;
        };
    }

    private static String encode(String s, int set) {
        StringBuilder out = null;
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            int width = Character.charCount(cp);
            if (inSet(cp, set)) {
                if (out == null) {
                    out = new StringBuilder(s.length() + 16).append(s, 0, i);
                }
                if (cp >= 0xD800 && cp <= 0xDFFF) {
                    cp = 0xFFFD;
                }
                for (byte b : new String(Character.toChars(cp)).getBytes(StandardCharsets.UTF_8)) {
                    out.append('%').append(HEX[(b >> 4) & 15]).append(HEX[b & 15]);
                }
            } else if (out != null) {
                out.append((char) cp);
            }
            i += width;
        }
        return out == null ? s : out.toString();
    }

    private static final char[] HEX = "0123456789ABCDEF".toCharArray();

    /** Percent-decodes to UTF-8 text; a malformed sequence stays as written. */
    static String percentDecode(String s) {
        if (s.indexOf('%') < 0) {
            return s;
        }
        byte[] bytes = s.getBytes(StandardCharsets.UTF_8);
        byte[] out = new byte[bytes.length];
        int n = 0;
        for (int i = 0; i < bytes.length; i++) {
            byte b = bytes[i];
            if (b == '%' && i + 2 < bytes.length) {
                int hi = Character.digit(bytes[i + 1], 16);
                int lo = Character.digit(bytes[i + 2], 16);
                if (hi >= 0 && lo >= 0) {
                    out[n++] = (byte) (hi * 16 + lo);
                    i += 2;
                    continue;
                }
            }
            out[n++] = b;
        }
        return new String(out, 0, n, StandardCharsets.UTF_8);
    }

    // ---- small helpers ----

    private static boolean isDoubleDot(String s) {
        String lower = asciiLower(s);
        return lower.equals("..") || lower.equals(".%2e") || lower.equals("%2e.") || lower.equals("%2e%2e");
    }

    private static boolean isSingleDot(String s) {
        return s.equals(".") || asciiLower(s).equals("%2e");
    }

    private static int schemeEnd(String s) {
        if (s.isEmpty() || !isAsciiAlpha(s.charAt(0))) {
            return -1;
        }
        for (int i = 1; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == ':') {
                return i;
            }
            if (!isAsciiAlpha(c) && !isAsciiDigit(c) && c != '+' && c != '-' && c != '.') {
                return -1;
            }
        }
        return -1;
    }

    private static String skipSlashes(String s) {
        int i = 0;
        while (i < s.length() && isSlash(s.charAt(i))) {
            i++;
        }
        return s.substring(i);
    }

    private static boolean isSlash(char c) {
        return c == '/' || c == '\\';
    }

    static String trim(String s) {
        int start = 0;
        int end = s.length();
        while (start < end && s.charAt(start) <= 0x20) {
            start++;
        }
        while (end > start && s.charAt(end - 1) <= 0x20) {
            end--;
        }
        return s.substring(start, end);
    }

    private static String stripTabsAndNewlines(String s) {
        if (s.indexOf('\t') < 0 && s.indexOf('\n') < 0 && s.indexOf('\r') < 0) {
            return s;
        }
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c != '\t' && c != '\n' && c != '\r') {
                out.append(c);
            }
        }
        return out.toString();
    }

    static boolean isAsciiAlpha(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }

    static boolean isAsciiDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static boolean isAscii(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) > 0x7F) {
                return false;
            }
        }
        return true;
    }

    static String asciiLower(String s) {
        StringBuilder out = null;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 'A' && c <= 'Z') {
                if (out == null) {
                    out = new StringBuilder(s);
                }
                out.setCharAt(i, (char) (c + 32));
            }
        }
        return out == null ? s : out.toString();
    }

    /** The WHATWG IPv6 parser and serialiser. */
    private static final class Ipv6 {

        private Ipv6() {}

        static String parse(String s) {
            int[] pieces = new int[8];
            int pieceIndex = 0;
            int compress = -1;
            int i = 0;
            int n = s.length();
            if (n > 0 && s.charAt(0) == ':') {
                if (n < 2 || s.charAt(1) != ':') {
                    return null;
                }
                i = 2;
                compress = ++pieceIndex;
            }
            while (i < n) {
                if (pieceIndex == 8) {
                    return null;
                }
                if (s.charAt(i) == ':') {
                    if (compress >= 0) {
                        return null;
                    }
                    i++;
                    compress = ++pieceIndex;
                    continue;
                }
                int value = 0;
                int length = 0;
                while (length < 4 && i < n && Character.digit(s.charAt(i), 16) >= 0 && s.charAt(i) < 0x80) {
                    value = value * 16 + Character.digit(s.charAt(i), 16);
                    i++;
                    length++;
                }
                if (i < n && s.charAt(i) == '.') {
                    if (length == 0 || pieceIndex > 6) {
                        return null;
                    }
                    i -= length;
                    int numbersSeen = 0;
                    while (i < n) {
                        int ipv4Piece = -1;
                        if (numbersSeen > 0) {
                            if (s.charAt(i) == '.' && numbersSeen < 4) {
                                i++;
                            } else {
                                return null;
                            }
                        }
                        if (i >= n || !isAsciiDigit(s.charAt(i))) {
                            return null;
                        }
                        while (i < n && isAsciiDigit(s.charAt(i))) {
                            int number = s.charAt(i) - '0';
                            if (ipv4Piece == -1) {
                                ipv4Piece = number;
                            } else if (ipv4Piece == 0) {
                                return null;
                            } else {
                                ipv4Piece = ipv4Piece * 10 + number;
                            }
                            if (ipv4Piece > 255) {
                                return null;
                            }
                            i++;
                        }
                        pieces[pieceIndex] = pieces[pieceIndex] * 0x100 + ipv4Piece;
                        numbersSeen++;
                        if (numbersSeen == 2 || numbersSeen == 4) {
                            pieceIndex++;
                        }
                    }
                    if (numbersSeen != 4) {
                        return null;
                    }
                    break;
                } else if (i < n && s.charAt(i) == ':') {
                    i++;
                    if (i >= n) {
                        return null;
                    }
                } else if (i < n) {
                    return null;
                }
                pieces[pieceIndex++] = value;
            }
            if (compress >= 0) {
                int swaps = pieceIndex - compress;
                pieceIndex = 7;
                while (pieceIndex != 0 && swaps > 0) {
                    int tmp = pieces[pieceIndex];
                    pieces[pieceIndex] = pieces[compress + swaps - 1];
                    pieces[compress + swaps - 1] = tmp;
                    pieceIndex--;
                    swaps--;
                }
            } else if (pieceIndex != 8) {
                return null;
            }
            return serialize(pieces);
        }

        private static String serialize(int[] pieces) {
            int bestStart = -1;
            int bestLength = 1;
            for (int i = 0; i < 8; ) {
                if (pieces[i] != 0) {
                    i++;
                    continue;
                }
                int j = i;
                while (j < 8 && pieces[j] == 0) {
                    j++;
                }
                if (j - i > bestLength) {
                    bestStart = i;
                    bestLength = j - i;
                }
                i = j;
            }
            StringBuilder out = new StringBuilder();
            boolean ignore0 = false;
            for (int i = 0; i < 8; i++) {
                if (ignore0 && pieces[i] == 0) {
                    continue;
                }
                ignore0 = false;
                if (i == bestStart) {
                    out.append(i == 0 ? "::" : ":");
                    ignore0 = true;
                    continue;
                }
                out.append(Integer.toHexString(pieces[i]));
                if (i != 7) {
                    out.append(':');
                }
            }
            return out.toString();
        }
    }
}
