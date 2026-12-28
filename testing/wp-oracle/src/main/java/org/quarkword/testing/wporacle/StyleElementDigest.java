package org.quarkword.testing.wporacle;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;

/**
 * Replaces a style element of a page by a digest line, so a test can compare a page with WordPress's without holding
 * WordPress's CSS: the expected page keeps the digest line of WordPress's element, and the page under test is digested
 * the same way before the byte comparison.
 */
public final class StyleElementDigest {

    private static final String CLOSE = "</style";

    private StyleElementDigest() {}

    /**
     * The page with the first {@code <style id="{id}">} element (its start tag through its {@code </style>}, the line
     * feed after it kept) replaced by {@code <!-- {id} {length in UTF-8 bytes} {sha256 lower-case hex} -->};
     * unchanged without one.
     *
     * <p>The start tag is {@code <style id="{id}"} followed by {@code >} or a space, the {@code id} attribute first, as
     * WordPress prints it. The element ends at the first end tag after it ({@code </style} in any letter case, then a
     * space, tab, line feed, form feed, carriage return, {@code /} or {@code >}, through the next {@code >}), as an
     * HTML parser ends raw text: a {@code </style>} inside a CSS comment ends it too. Without such an end tag the page
     * is unchanged.
     */
    public static String digest(String page, String id) {
        Objects.requireNonNull(page, "page");
        Objects.requireNonNull(id, "id");
        String open = "<style id=\"" + id + "\"";
        int start = page.indexOf(open);
        while (start >= 0) {
            int next = start + open.length();
            if (next < page.length() && (page.charAt(next) == '>' || page.charAt(next) == ' ')) {
                break;
            }
            start = page.indexOf(open, start + 1);
        }
        if (start < 0) {
            return page;
        }
        int end = endTag(page, page.indexOf('>', start) + 1);
        if (end < 0) {
            return page;
        }
        String element = page.substring(start, end);
        return page.substring(0, start) + line(id, element) + page.substring(end);
    }

    /** The digest line of {@code element}, an element whose {@code id} is {@code id}. */
    public static String line(String id, String element) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(element, "element");
        byte[] bytes = element.getBytes(StandardCharsets.UTF_8);
        return "<!-- " + id + " " + bytes.length + " " + HexFormat.of().formatHex(sha256(bytes)) + " -->";
    }

    /** The index after the first style end tag at or after {@code from}; -1 when there is none. */
    private static int endTag(String page, int from) {
        if (from <= 0) {
            return -1;
        }
        int at = from;
        while (true) {
            int close = indexOfIgnoreCase(page, at);
            if (close < 0) {
                return -1;
            }
            int after = close + CLOSE.length();
            if (after < page.length() && " \t\n\f\r/>".indexOf(page.charAt(after)) >= 0) {
                int gt = page.indexOf('>', after);
                return gt < 0 ? -1 : gt + 1;
            }
            at = close + 1;
        }
    }

    /** The first {@code </style} at or after {@code from}, ASCII letters in any case; -1 when there is none. */
    private static int indexOfIgnoreCase(String page, int from) {
        for (int i = from; i + CLOSE.length() <= page.length(); i++) {
            boolean match = true;
            for (int k = 0; k < CLOSE.length() && match; k++) {
                char c = page.charAt(i + k);
                match = (c >= 'A' && c <= 'Z' ? (char) (c + 32) : c) == CLOSE.charAt(k);
            }
            if (match) {
                return i;
            }
        }
        return -1;
    }

    private static byte[] sha256(byte[] bytes) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(bytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is part of every Java runtime", e);
        }
    }
}
