package org.quarkword.core.theme;

import java.nio.charset.StandardCharsets;

/** WordPress's theme directory and theme file URLs. */
public final class ThemeUrls {

    private static final String THEMES_PATH = "/wp-content/themes/";
    private static final char[] HEX = "0123456789ABCDEF".toCharArray();

    private ThemeUrls() {}

    /**
     * A theme's directory URL, as {@code get_stylesheet_directory_uri()} gives it: the site URL, then
     * {@code /wp-content/themes/}, then the stylesheet encoded as PHP's {@code rawurlencode} does with each {@code %2F}
     * turned back into {@code /}.
     */
    public static String directory(String siteUrl, String stylesheet) {
        String site = siteUrl == null ? "" : siteUrl;
        String name = stylesheet == null ? "" : stylesheet;
        return site + THEMES_PATH + rawUrlEncodeKeepingSlashes(name);
    }

    /**
     * A file's URL in a theme directory, as {@code get_theme_file_uri()} writes it: every leading {@code /} of the file
     * is dropped, and the directory URL itself answers a name that is then empty as PHP's {@code empty()} reads it ({@code ""}
     * or {@code "0"}). The file name is not encoded.
     */
    public static String file(String directoryUri, String file) {
        String directory = directoryUri == null ? "" : directoryUri;
        String name = file == null ? "" : file;
        int start = 0;
        while (start < name.length() && name.charAt(start) == '/') {
            start++;
        }
        String rest = name.substring(start);
        return rest.isEmpty() || rest.equals("0") ? directory : directory + "/" + rest;
    }

    /** PHP's {@code rawurlencode} over the UTF-8 bytes, except that {@code /} stays as it is. */
    private static String rawUrlEncodeKeepingSlashes(String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        StringBuilder out = new StringBuilder(bytes.length);
        for (byte b : bytes) {
            int c = b & 0xFF;
            if (unreserved(c) || c == '/') {
                out.append((char) c);
            } else {
                out.append('%').append(HEX[c >> 4]).append(HEX[c & 0xF]);
            }
        }
        return out.toString();
    }

    private static boolean unreserved(int c) {
        return (c >= 'A' && c <= 'Z')
                || (c >= 'a' && c <= 'z')
                || (c >= '0' && c <= '9')
                || c == '-'
                || c == '_'
                || c == '.'
                || c == '~';
    }
}
