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
}
