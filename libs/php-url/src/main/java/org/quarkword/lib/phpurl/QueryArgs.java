package org.quarkword.lib.phpurl;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * PHP's query-string reader ({@code parse_str}, {@code $_GET}, {@code $_POST}) and WordPress's
 * {@code build_query}, over byte strings. Arrays are {@link LinkedHashMap}s in PHP's key order, with keys as text
 * ({@code "0"}, {@code "-5"}, {@code "05"}).
 */
final class QueryArgs {

    private QueryArgs() {}

    /** An array that parsing builds: it keeps PHP's next free index, the key an appending {@code []} takes. */
    static final class PhpArray extends LinkedHashMap<String, Object> {

        private static final long serialVersionUID = 1L;

        /** The next free index; {@link Long#MIN_VALUE} while no integer key was set (an append then takes 0). */
        private long next = Long.MIN_VALUE;

        /** The key an append takes, or null when that key is taken (after {@link Long#MAX_VALUE}). */
        String appendKey() {
            String key = Long.toString(next == Long.MIN_VALUE ? 0 : next);
            return containsKey(key) ? null : key;
        }

        /** Notes {@code key} as set: an integer key at or past the next free index moves it on. */
        void used(String key) {
            Long index = integerKey(key);
            if (index != null && (next == Long.MIN_VALUE || index >= next)) {
                next = index < Long.MAX_VALUE ? index + 1 : Long.MAX_VALUE;
            }
        }
    }

    /**
     * Reads {@code query} as PHP does. A query string ({@code form} false) is read as a C string, so it ends at its
     * first NUL byte; pairs are split on {@code &}, empty pairs skipped, and only the first {@code maxVars} pairs
     * read. A form body ({@code form} true) counts every pair, an empty one too (not an empty end after a final
     * {@code &}), and stops only after it registered one pair more than the limit.
     */
    static PhpArray parse(String raw, boolean form, int maxVars, int maxNesting) {
        PhpArray result = new PhpArray();
        if (raw == null || raw.isEmpty()) {
            return result;
        }
        String query = raw;
        if (!form) {
            int nul = raw.indexOf('\0');
            query = nul < 0 ? raw : raw.substring(0, nul);
        }
        int limit = form ? maxVars + 1 : maxVars;
        int count = 0;
        int start = 0;
        while (start < query.length() && count < limit) {
            int end = query.indexOf('&', start);
            if (end < 0) {
                end = query.length();
            }
            if (end > start || form) {
                count++;
            }
            if (end > start) {
                int equals = start;
                while (equals < end && query.charAt(equals) != '=') {
                    equals++;
                }
                boolean hasValue = equals < end;
                String name = PhpUrls.urldecode(query.substring(start, hasValue ? equals : end));
                String value = hasValue ? PhpUrls.urldecode(query.substring(equals + 1, end)) : "";
                register(result, name, value, maxNesting);
            }
            start = end + 1;
        }
        return result;
    }

    /**
     * The integer PHP makes of an array key written in decimal ({@code 0}, or an optional {@code -} and digits
     * without a leading zero, within the 64-bit range); null for any other key ({@code 05}, {@code -0}, {@code  7}).
     */
    static Long integerKey(String key) {
        int from = key.startsWith("-") ? 1 : 0;
        int length = key.length() - from;
        if (length < 1 || length > 19) {
            return null;
        }
        for (int i = from; i < key.length(); i++) {
            if (key.charAt(i) < '0' || key.charAt(i) > '9') {
                return null;
            }
        }
        if (key.charAt(from) == '0' && (length > 1 || from == 1)) {
            return null;
        }
        try {
            return Long.parseLong(key);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static void register(Map<String, Object> target, String decodedName, String value, int maxNesting) {
        // the name is a C string: it ends at a NUL byte
        int nul = decodedName.indexOf('\0');
        String rawName = nul < 0 ? decodedName : decodedName.substring(0, nul);
        int skip = 0;
        while (skip < rawName.length() && rawName.charAt(skip) == ' ') {
            skip++;
        }
        String name = rawName.substring(skip);
        int bracket = name.indexOf('[');
        if (bracket == 0) {
            // no variable name before the bracket
            return;
        }
        if (bracket < 0 || name.indexOf(']', bracket) < 0) {
            String base = bracket < 0
                    ? underscores(name, false)
                    // an unmatched bracket is no index: it becomes an underscore, and so do the spaces, dots and
                    // brackets after it
                    : underscores(name.substring(0, bracket), false) + "_"
                            + underscores(name.substring(bracket + 1), true);
            if (!base.isEmpty()) {
                put(target, base, false, value);
            }
            return;
        }
        String base = underscores(name.substring(0, bracket), false);
        if (base.isEmpty()) {
            return;
        }
        // PHP walks the brackets in order: at each level it checks the nesting limit, reads the index, and makes
        // the array the previous index names (appending where that index was empty)
        Map<String, Object> level = target;
        String key = base;
        boolean append = false;
        int at = bracket;
        int nesting = 0;
        while (true) {
            nesting++;
            if (nesting > maxNesting) {
                // PHP gives up on the whole variable, dropping what earlier pairs set in it
                target.remove(base);
                return;
            }
            int close = name.indexOf(']', at + 1);
            if (close < 0) {
                // the rest is no index; the value goes to the index before it
                break;
            }
            String index = name.substring(at + 1, close);
            PhpArray child;
            if (append) {
                PhpArray array = (PhpArray) level;
                String next = array.appendKey();
                if (next == null) {
                    // the next index is taken: PHP cannot append and drops the pair
                    return;
                }
                child = new PhpArray();
                array.put(next, child);
                array.used(next);
            } else if (level.get(key) instanceof PhpArray existing) {
                child = existing;
            } else {
                child = new PhpArray();
                level.put(key, child);
                if (level instanceof PhpArray array) {
                    array.used(key);
                }
            }
            level = child;
            key = index;
            // PHP skips one white-space byte after the bracket before it looks for the closing one
            append = index.isEmpty() || (index.length() == 1 && " \t\n\u000B\f\r".indexOf(index.charAt(0)) >= 0);
            at = close + 1;
            if (at >= name.length() || name.charAt(at) != '[') {
                // text after a closing bracket that opens no other is ignored
                break;
            }
        }
        put(level, key, append, value);
    }

    /** Sets {@code key} (or appends, when {@code append}) in {@code level}; an append that finds its index taken is dropped. */
    private static void put(Map<String, Object> level, String key, boolean append, String value) {
        String name = key;
        if (append) {
            name = ((PhpArray) level).appendKey();
            if (name == null) {
                return;
            }
        }
        level.put(name, value);
        if (level instanceof PhpArray array) {
            array.used(name);
        }
    }

    /** {@code name} with spaces and dots (and brackets, when {@code brackets}) as underscores. */
    private static String underscores(String name, boolean brackets) {
        StringBuilder out = null;
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c == ' ' || c == '.' || (brackets && c == '[')) {
                if (out == null) {
                    out = new StringBuilder(name);
                }
                out.setCharAt(i, '_');
            }
        }
        return out == null ? name : out.toString();
    }

    /**
     * WordPress's {@code build_query}: {@code name=value} joined by {@code &}, nothing encoded; nested names
     * bracketed as {@code %5B…%5D}; a null value skipped, false written {@code 0} and true {@code 1}; an empty array
     * an empty piece; the members of an array under the name {@code 0} written without that name.
     */
    static String build(Map<String, ?> data) {
        StringBuilder out = new StringBuilder();
        build(data, "", out);
        return out.toString();
    }

    private static void build(Map<String, ?> data, String prefix, StringBuilder out) {
        boolean first = true;
        // PHP's empty(): a prefix of "" or "0" adds nothing to the names below it
        boolean noPrefix = prefix.isEmpty() || prefix.equals("0");
        for (Map.Entry<String, ?> entry : data.entrySet()) {
            Object value = entry.getValue();
            if (value == null) {
                continue;
            }
            String name = noPrefix ? entry.getKey() : prefix + "%5B" + entry.getKey() + "%5D";
            if (!first) {
                out.append('&');
            }
            first = false;
            if (value instanceof Map<?, ?> map) {
                @SuppressWarnings("unchecked")
                Map<String, ?> nested = (Map<String, ?>) map;
                build(nested, name, out);
            } else {
                out.append(name).append('=').append(scalar(value));
            }
        }
    }

    /** A scalar as PHP writes it into a string: false as 0, true as 1, a string as it is. */
    static String scalar(Object value) {
        if (value instanceof Boolean flag) {
            return flag ? "1" : "0";
        }
        return value.toString();
    }
}
