package org.quarkword.lib.wphtml;

/** The escaping of a plain (non-URI) attribute value written with a new value. */
final class AttributeEscaper {

    private AttributeEscaper() {}

    /**
     * {@code value} with {@code <}, {@code >}, {@code &}, {@code "} and {@code '} as {@code &lt;}, {@code &gt;},
     * {@code &amp;}, {@code &quot;} and {@code &apos;}, in one pass. Everything else, existing character references
     * included, is kept as it is.
     */
    static String plain(String value) {
        int n = value.length();
        int i = 0;
        while (i < n && replacement(value.charAt(i)) == null) {
            i++;
        }
        if (i == n) {
            return value;
        }
        StringBuilder out = new StringBuilder(n + 16);
        out.append(value, 0, i);
        for (; i < n; i++) {
            char c = value.charAt(i);
            String r = replacement(c);
            if (r == null) {
                out.append(c);
            } else {
                out.append(r);
            }
        }
        return out.toString();
    }

    private static String replacement(char c) {
        return switch (c) {
            case '<' -> "&lt;";
            case '>' -> "&gt;";
            case '&' -> "&amp;";
            case '"' -> "&quot;";
            case '\'' -> "&apos;";
            default -> null;
        };
    }
}
