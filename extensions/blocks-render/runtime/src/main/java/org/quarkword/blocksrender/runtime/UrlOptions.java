package org.quarkword.blocksrender.runtime;

import java.util.Objects;

/** The site's {@code home} and {@code siteurl} as WordPress's {@code get_option} gives them. */
public final class UrlOptions {

    private UrlOptions() {}

    /**
     * WordPress's {@code untrailingslashit}, which {@code get_option} applies to a stored {@code home} or
     * {@code siteurl}: every trailing {@code /} and {@code \} removed (a trailing space protects them).
     */
    public static String untrailingslashit(String value) {
        Objects.requireNonNull(value, "value");
        int end = value.length();
        while (end > 0 && (value.charAt(end - 1) == '/' || value.charAt(end - 1) == '\\')) {
            end--;
        }
        return value.substring(0, end);
    }

    /**
     * WordPress's {@code set_url_scheme} for a site URL (or a link built from one): PHP's {@code trim}, {@code http:} before a URL that starts
     * with {@code //}, then a leading scheme of ASCII letters, digits and underscores followed by {@code ://} replaced
     * by {@code https} when {@code secure}, else {@code http}; any other text keeps its start.
     */
    public static String withScheme(String url, boolean secure) {
        Objects.requireNonNull(url, "url");
        String trimmed = phpTrim(url);
        if (trimmed.startsWith("//")) {
            trimmed = "http:" + trimmed;
        }
        int end = 0;
        while (end < trimmed.length() && word(trimmed.charAt(end))) {
            end++;
        }
        if (end == 0 || !trimmed.startsWith("://", end)) {
            return trimmed;
        }
        return (secure ? "https" : "http") + trimmed.substring(end);
    }

    private static boolean word(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_';
    }

    /** PHP's {@code trim}: spaces, tabs, line feeds, carriage returns, NULs and vertical tabs at both ends. */
    private static String phpTrim(String text) {
        int start = 0;
        int end = text.length();
        while (start < end && trimmed(text.charAt(start))) {
            start++;
        }
        while (end > start && trimmed(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(start, end);
    }

    private static boolean trimmed(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\0' || c == '\u000B';
    }
}
