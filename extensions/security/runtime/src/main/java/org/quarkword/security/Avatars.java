package org.quarkword.security;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.core.SiteOptions;

/**
 * A user's avatar URLs as WordPress gives them: Gravatar addresses at sizes 24, 48 and 96 (or one address at any size,
 * as the editor's lock dialogs need 64 and 128 pixels), keyed by the SHA-256 of the e-mail address trimmed and
 * lower-cased (a user without an address, or with "0", gets the address without a hash), with the site's default image
 * ({@code avatar_default}, {@code mystery} when the option is missing; {@code mystery} and {@code mysteryman} are sent
 * as {@code mm}; {@code gravatar_default} and an empty value send none) and rating ({@code avatar_rating}, {@code G}
 * when the option is missing, sent lower-cased; an empty value sends none); with the {@code initials} default, the
 * name's initials as a last {@code initials} parameter. None when the site's {@code show_avatars} option is off.
 */
public final class Avatars {

    private static final int[] SIZES = {24, 48, 96};

    private static final String BASE = "https://secure.gravatar.com/avatar/";

    /** PHP's {@code abs(PHP_INT_MIN)}, a float, as text with {@code precision} 14, URL-encoded. */
    private static final String SMALLEST_ABSOLUTE = "9.2233720368548E%2B18";

    private Avatars() {}

    /** The name a user's initials come from: its display name, else its nicename. */
    public static String initialsName(UserProfile profile) {
        return profile.displayName().isEmpty() ? profile.nicename() : profile.displayName();
    }

    /** The avatar URLs by size of a user without a name, as text keys; empty when the site does not show avatars. */
    public static Optional<ObjectNode> urls(Optional<String> email, SiteOptions options) {
        return urls(email, "", options);
    }

    /**
     * The avatar URLs by size, as text keys; empty when the site does not show avatars. With the {@code initials}
     * default image, {@code name} (see {@link #initialsName}) gives the {@code initials} parameter.
     */
    public static Optional<ObjectNode> urls(Optional<String> email, String name, SiteOptions options) {
        if (!options.flag("show_avatars", true)) {
            return Optional.empty();
        }
        String path = hash(email.orElse("")) + "?s=";
        String query = query(name, options);
        ObjectNode urls = JsonNodeFactory.instance.objectNode();
        for (int size : SIZES) {
            urls.put(Integer.toString(size), BASE + path + size + query);
        }
        return Optional.of(urls);
    }

    /**
     * One avatar URL of {@code size} pixels for a user without a name, built as {@link #urls} builds each of its
     * entries (the same hash, default image and rating); empty when the site does not show avatars.
     */
    public static Optional<String> url(String email, int size, SiteOptions options) {
        return url(Optional.of(email), "", size, options);
    }

    /**
     * One avatar URL of {@code size} pixels, built as {@link #urls} builds each of its entries; {@code name} gives the
     * {@code initials} parameter with that default image. Empty when the site does not show avatars.
     */
    public static Optional<String> url(Optional<String> email, String name, int size, SiteOptions options) {
        return data(email, name, size, options).map(AvatarData::url);
    }

    /**
     * The avatar of a user with {@code email} at {@code size} pixels, as WordPress's {@code get_avatar_data} gives it:
     * the URL {@link #url} builds ({@code name} gives the {@code initials} parameter with that default image), and
     * whether an avatar was found, which is exactly whether the address was hashed (any address but an empty one and
     * "0"). The size is a PHP integer taken as {@code absint} takes it: its absolute value, 96 for 0, and for the
     * smallest integer, whose absolute value PHP can only hold as a float, that float as PHP writes it
     * ({@code 9.2233720368548E+18}, encoded in the URL). Empty when the site does not show avatars.
     */
    public static Optional<AvatarData> data(Optional<String> email, String name, long size, SiteOptions options) {
        if (!options.flag("show_avatars", true)) {
            return Optional.empty();
        }
        String hash = hash(email.orElse(""));
        return Optional.of(new AvatarData(BASE + hash + "?s=" + size(size) + query(name, options), !hash.isEmpty()));
    }

    /**
     * An avatar: its URL, and whether the user's address gave a hash ({@code found_avatar}); an avatar not found shows
     * the site's default image, which WordPress marks with the {@code avatar-default} class.
     */
    public record AvatarData(String url, boolean found) {

        public AvatarData {
            Objects.requireNonNull(url, "url");
        }
    }

    /**
     * The default image at {@code size} pixels, forced whatever address a user has (WordPress's {@code force_default},
     * as the editor's discussion settings show it): the address-less URL with the site's default image and rating,
     * {@code f=y} between them, shown whether or not the site shows avatars.
     */
    public static String forcedDefault(int size, SiteOptions options) {
        return BASE + "?s=" + size(size) + query("", options, true);
    }

    /**
     * The size parameter as WordPress's {@code get_avatar_data} writes it: the absolute value, 96 for 0, and PHP's
     * float text for the absolute value of the smallest integer, which {@code rawurlencode} encodes.
     */
    private static String size(long size) {
        if (size == Long.MIN_VALUE) {
            return SMALLEST_ABSOLUTE;
        }
        long absolute = Math.abs(size);
        return Long.toString(absolute == 0 ? 96 : absolute);
    }

    /** The hash of the address: none for an empty address or "0" (PHP's truth). */
    private static String hash(String address) {
        return address.isEmpty() || address.equals("0") ? "" : sha256(asciiLower(trim(address)));
    }

    /** The parameters after the size: the default image, the rating and, with the initials image, the initials. */
    private static String query(String name, SiteOptions options) {
        return query(name, options, false);
    }

    /** The parameters after the size, with {@code f=y} after the default image when the default is forced. */
    private static String query(String name, SiteOptions options, boolean forced) {
        String image = options.string("avatar_default", "mystery");
        image = switch (image) {
            case "mystery", "mysteryman" -> "mm";
            case "gravatar_default" -> "";
            default -> image;
        };
        String rating = asciiLower(options.string("avatar_rating", "G"));
        StringBuilder query = new StringBuilder();
        // PHP's truth, as WordPress filters the parameters: an empty value or "0" is dropped ("00" is kept)
        if (phpTrue(image)) {
            query.append("&d=").append(encode(image));
        }
        if (forced) {
            query.append("&f=y");
        }
        if (phpTrue(rating)) {
            query.append("&r=").append(encode(rating));
        }
        if (image.equals("initials")) {
            String initials = initials(name);
            if (phpTrue(initials)) {
                query.append("&initials=").append(encode(initials));
            }
        }
        return query.toString();
    }

    /**
     * WordPress's initials of a name: the first two characters when the name has no space or holds a Han, Hiragana,
     * Katakana or Hangul character ({@link #cjk}); else the first character and the one after the last space, where
     * WordPress takes the last space's position in UTF-8 bytes as a position in characters (so a multibyte name may
     * give another character, or none); the case is kept.
     */
    static String initials(String name) {
        if (name.isEmpty()) {
            return "";
        }
        int[] points = name.codePoints().toArray();
        boolean cjk = false;
        for (int point : points) {
            if (cjk(point)) {
                cjk = true;
                break;
            }
        }
        int space = name.lastIndexOf(' ');
        if (space < 0 || cjk) {
            return new String(points, 0, Math.min(2, points.length));
        }
        int byteOffset = name.substring(0, space).getBytes(StandardCharsets.UTF_8).length;
        StringBuilder initials = new StringBuilder().appendCodePoint(points[0]);
        if (byteOffset + 1 < points.length) {
            initials.appendCodePoint(points[byteOffset + 1]);
        }
        return initials.toString();
    }

    /**
     * Whether the code point is Han, Hiragana, Katakana or Hangul as PHP's PCRE {@code \p{...}} classes match them:
     * by script extension, so marks and punctuation these scripts share (such as U+00B7, U+3001 and U+30FC) count.
     */
    private static boolean cjk(int point) {
        int low = 0;
        int high = CJK.length / 2 - 1;
        while (low <= high) {
            int mid = (low + high) >>> 1;
            if (point < CJK[2 * mid]) {
                high = mid - 1;
            } else if (point > CJK[2 * mid + 1]) {
                low = mid + 1;
            } else {
                return true;
            }
        }
        return false;
    }

    /**
     * Unicode data: the code points PHP 8.4.28's {@code /\p{Han}|\p{Hiragana}|\p{Katakana}|\p{Hangul}/u} matches
     * (PCRE2 10.49, Unicode 17.0), as sorted, disjoint first and last pairs. Listed from a php run over every code
     * point, so the answer does not depend on the JDK's Unicode version.
     */
    private static final int[] CJK = {
        0xB7, 0xB7,
        0x305, 0x305,
        0x323, 0x323,
        0x1100, 0x11FF,
        0x2E80, 0x2E99,
        0x2E9B, 0x2EF3,
        0x2F00, 0x2FD5,
        0x2FF0, 0x2FFF,
        0x3001, 0x3003,
        0x3005, 0x3011,
        0x3013, 0x301F,
        0x3021, 0x3035,
        0x3037, 0x303F,
        0x3041, 0x3096,
        0x3099, 0x30FF,
        0x3131, 0x318E,
        0x3190, 0x319F,
        0x31C0, 0x31E5,
        0x31EF, 0x321E,
        0x3220, 0x3247,
        0x3260, 0x327E,
        0x3280, 0x32B0,
        0x32C0, 0x32CB,
        0x32D0, 0x3370,
        0x337B, 0x337F,
        0x33E0, 0x33FE,
        0x3400, 0x4DBF,
        0x4E00, 0x9FFF,
        0xA700, 0xA707,
        0xA960, 0xA97C,
        0xAC00, 0xD7A3,
        0xD7B0, 0xD7C6,
        0xD7CB, 0xD7FB,
        0xF900, 0xFA6D,
        0xFA70, 0xFAD9,
        0xFE45, 0xFE46,
        0xFF61, 0xFFBE,
        0xFFC2, 0xFFC7,
        0xFFCA, 0xFFCF,
        0xFFD2, 0xFFD7,
        0xFFDA, 0xFFDC,
        0x16FE2, 0x16FE3,
        0x16FF0, 0x16FF6,
        0x1AFF0, 0x1AFF3,
        0x1AFF5, 0x1AFFB,
        0x1AFFD, 0x1AFFE,
        0x1B000, 0x1B122,
        0x1B132, 0x1B132,
        0x1B150, 0x1B152,
        0x1B155, 0x1B155,
        0x1B164, 0x1B167,
        0x1D360, 0x1D371,
        0x1F200, 0x1F200,
        0x1F250, 0x1F251,
        0x20000, 0x2A6DF,
        0x2A700, 0x2B81D,
        0x2B820, 0x2CEAD,
        0x2CEB0, 0x2EBE0,
        0x2EBF0, 0x2EE5D,
        0x2F800, 0x2FA1D,
        0x30000, 0x3134A,
        0x31350, 0x33479
    };

    /** Whether PHP reads the text as true: neither empty nor {@code "0"}. */
    private static boolean phpTrue(String text) {
        return !text.isEmpty() && !text.equals("0");
    }

    /** PHP's {@code trim}: spaces, tabs, line feeds, carriage returns, NUL and vertical tabs off both ends. */
    private static String trim(String text) {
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

    private static String sha256(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    /** PHP 8's {@code strtolower}: ASCII letters only. */
    private static String asciiLower(String text) {
        StringBuilder lower = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            lower.append(c >= 'A' && c <= 'Z' ? (char) (c + 32) : c);
        }
        return lower.toString();
    }

    /** PHP's {@code rawurlencode} of the text's UTF-8 bytes. */
    private static String encode(String text) {
        StringBuilder encoded = new StringBuilder(text.length());
        for (byte b : text.getBytes(StandardCharsets.UTF_8)) {
            int c = b & 0xff;
            if ((c >= 'a' && c <= 'z')
                    || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9')
                    || c == '-'
                    || c == '_'
                    || c == '.'
                    || c == '~') {
                encoded.append((char) c);
            } else {
                encoded.append('%').append(HexFormat.of().withUpperCase().toHexDigits((byte) c));
            }
        }
        return encoded.toString();
    }
}
