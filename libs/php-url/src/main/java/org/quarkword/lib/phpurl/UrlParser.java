package org.quarkword.lib.phpurl;

import java.util.Optional;
import java.util.OptionalInt;

/**
 * PHP 8.4's {@code parse_url} over a byte string: one linear pass that reads the scheme, the authority (user,
 * password, host, port), the path, the query and the fragment as PHP does, including its readings of
 * {@code host:port}, {@code //host} and {@code file:///c:/x}, and its {@code false} answers.
 */
final class UrlParser {

    private String scheme;
    private String user;
    private String pass;
    private String host;
    private int port = -1;
    private String path;
    private String query;
    private String fragment;

    private UrlParser() {}

    static Optional<ParsedUrl> parse(String u) {
        UrlParser parts = new UrlParser();
        return parts.run(u) ? Optional.of(parts.result()) : Optional.empty();
    }

    private ParsedUrl result() {
        return new ParsedUrl(
                Optional.ofNullable(scheme),
                Optional.ofNullable(host),
                port < 0 ? OptionalInt.empty() : OptionalInt.of(port),
                Optional.ofNullable(user),
                Optional.ofNullable(pass),
                Optional.ofNullable(path),
                Optional.ofNullable(query),
                Optional.ofNullable(fragment));
    }

    private enum Next {
        PORT,
        HOST,
        PATH
    }

    /** False where PHP answers {@code false}. */
    private boolean run(String u) {
        int ue = u.length();
        int s = 0;
        int e = u.indexOf(':');
        Next next;
        if (e > 0) {
            int invalid = -1;
            for (int p = 0; p < e; p++) {
                if (!schemeChar(u.charAt(p))) {
                    invalid = p;
                    break;
                }
            }
            if (invalid >= 0) {
                // a colon before any "?" and "#" may still start a port ("host:80" with a host PHP cannot read as a
                // scheme)
                int question = u.indexOf('?');
                int hash = u.indexOf('#');
                if (e + 1 < ue && (question < 0 || e < question) && (hash < 0 || e < hash)) {
                    next = Next.PORT;
                } else if (doubleSlash(u, s)) {
                    s += 2;
                    next = Next.HOST;
                } else {
                    next = Next.PATH;
                }
            } else if (e + 1 == ue) {
                // only a scheme
                scheme = control(u.substring(s, e));
                return true;
            } else if (u.charAt(e + 1) != '/') {
                // "host:port[/path]" reads as a host and a port; anything else after the colon is a path
                int p = e + 1;
                while (p < ue && digit(u.charAt(p))) {
                    p++;
                }
                if ((p == ue || u.charAt(p) == '/') && p - e < 7) {
                    next = Next.PORT;
                } else {
                    scheme = control(u.substring(s, e));
                    s = e + 1;
                    next = Next.PATH;
                }
            } else {
                scheme = control(u.substring(s, e));
                if (e + 2 < ue && u.charAt(e + 2) == '/') {
                    s = e + 3;
                    next = Next.HOST;
                    if (scheme.equalsIgnoreCase("file") && e + 3 < ue && u.charAt(e + 3) == '/') {
                        // file:///path, and file:///c:/path keeps the drive letter in the path
                        if (e + 5 < ue && u.charAt(e + 5) == ':') {
                            s = e + 4;
                        }
                        next = Next.PATH;
                    }
                } else {
                    s = e + 1;
                    next = Next.PATH;
                }
            }
        } else if (e == 0) {
            next = Next.PORT;
        } else if (doubleSlash(u, s)) {
            s += 2;
            next = Next.HOST;
        } else {
            next = Next.PATH;
        }

        if (next == Next.PORT) {
            int p = e + 1;
            int pp = p;
            while (pp < ue && pp - p < 6 && digit(u.charAt(pp))) {
                pp++;
            }
            if (pp - p > 0 && pp - p < 6 && (pp == ue || u.charAt(pp) == '/')) {
                int number = Integer.parseInt(u.substring(p, pp));
                if (number > 65535) {
                    return false;
                }
                port = number;
                if (doubleSlash(u, s)) {
                    s += 2;
                }
                next = Next.HOST;
            } else if (p == pp && pp == ue) {
                return false;
            } else if (doubleSlash(u, s)) {
                s += 2;
                next = Next.HOST;
            } else {
                next = Next.PATH;
            }
        }

        if (next == Next.HOST) {
            int end = s;
            while (end < ue && u.charAt(end) != '/' && u.charAt(end) != '?' && u.charAt(end) != '#') {
                end++;
            }
            int at = u.lastIndexOf('@', end - 1);
            if (at >= s) {
                int colon = u.indexOf(':', s);
                if (colon >= 0 && colon < at) {
                    user = control(u.substring(s, colon));
                    pass = control(u.substring(colon + 1, at));
                } else {
                    user = control(u.substring(s, at));
                }
                s = at + 1;
            }
            int p;
            if (s < ue && u.charAt(s) == '[' && end > s && u.charAt(end - 1) == ']') {
                // a bracketed IPv6 address: no port after it
                p = -1;
            } else {
                p = u.lastIndexOf(':', end - 1);
                if (p < s) {
                    p = -1;
                }
            }
            if (p >= 0) {
                if (port <= 0) {
                    int from = p + 1;
                    if (end - from > 5) {
                        return false;
                    }
                    if (end - from > 0) {
                        int number = strtolPort(u.substring(from, end));
                        if (number < 0) {
                            return false;
                        }
                        port = number;
                    }
                }
            } else {
                p = end;
            }
            if (p - s < 1) {
                return false;
            }
            host = control(u.substring(s, p));
            if (end == ue) {
                return true;
            }
            s = end;
        }

        int e2 = ue;
        int hash = u.indexOf('#', s);
        if (hash >= 0) {
            fragment = hash + 1 < e2 ? control(u.substring(hash + 1, e2)) : "";
            e2 = hash;
        }
        int question = u.indexOf('?', s);
        if (question >= 0 && question < e2) {
            query = question + 1 < e2 ? control(u.substring(question + 1, e2)) : "";
            e2 = question;
        }
        if (s < e2 || s == ue) {
            path = control(u.substring(s, e2));
        }
        return true;
    }

    /**
     * The port C's {@code strtol} reads from at most five bytes (leading white space, a sign, decimal digits, anything
     * after ignored), or -1 where PHP rejects it (no digit, or outside 0 to 65535).
     */
    private static int strtolPort(String text) {
        int i = 0;
        while (i < text.length() && cSpace(text.charAt(i))) {
            i++;
        }
        boolean negative = false;
        if (i < text.length() && (text.charAt(i) == '+' || text.charAt(i) == '-')) {
            negative = text.charAt(i) == '-';
            i++;
        }
        int value = 0;
        int digits = 0;
        while (i < text.length() && digit(text.charAt(i))) {
            value = value * 10 + (text.charAt(i) - '0');
            digits++;
            i++;
        }
        if (digits == 0) {
            return -1;
        }
        if (negative) {
            return value == 0 ? 0 : -1;
        }
        return value <= 65535 ? value : -1;
    }

    private static boolean cSpace(char c) {
        return c == ' ' || (c >= '\t' && c <= '\r');
    }

    private static boolean doubleSlash(String u, int s) {
        return s + 1 < u.length() && u.charAt(s) == '/' && u.charAt(s + 1) == '/';
    }

    private static boolean schemeChar(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || digit(c) || c == '+' || c == '.' || c == '-';
    }

    private static boolean digit(char c) {
        return c >= '0' && c <= '9';
    }

    /** PHP's control-character replacement: every byte below 0x20 and 0x7F becomes {@code _}. */
    private static String control(String part) {
        int i = 0;
        while (i < part.length() && part.charAt(i) >= 0x20 && part.charAt(i) != 0x7F) {
            i++;
        }
        if (i == part.length()) {
            return part;
        }
        char[] chars = part.toCharArray();
        for (; i < chars.length; i++) {
            if (chars[i] < 0x20 || chars[i] == 0x7F) {
                chars[i] = '_';
            }
        }
        return new String(chars);
    }
}
