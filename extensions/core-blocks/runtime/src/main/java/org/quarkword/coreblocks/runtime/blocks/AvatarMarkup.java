package org.quarkword.coreblocks.runtime.blocks;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.runtime.LoadingOptimization;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteOptions;
import org.quarkword.core.runtime.PhpValues;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.security.Avatars;
import org.quarkword.security.Avatars.AvatarData;
import org.quarkword.security.UserProfile;

/**
 * WordPress's {@code get_avatar} for the core renderers: the {@code <img>} of a user's Gravatar, or of the site's
 * default image for a user that does not exist.
 *
 * <ul>
 *   <li>The loading attributes come first, in the context {@code get_avatar}, with the size as both dimensions (0
 *       included: such an avatar is counted, and too small for the high priority). They take part in the request's
 *       content-media count even when the site does not show avatars, as WordPress counts them before it checks.
 *   <li>Nothing is written when the site's {@code show_avatars} option is off.
 *   <li>The address of the image is the user's Gravatar ({@link Avatars#data}) at the size, and the {@code srcset}'s
 *       at twice the size, multiplied as PHP multiplies integers (a product beyond the integer range becomes a float,
 *       which {@code absint} reads back modulo 2^64). Neither ever holds the e-mail address, only its hash; the
 *       initials of the {@code initials} default image come from the display name.
 *   <li>The markup: {@code <img alt='A' src='S' srcset='S2 2x' class='C' height='N' width='N' E/>} with single
 *       quotes, the alt and class attribute-escaped and the addresses through {@code esc_url} ({@code &} written
 *       {@code &#038;}). {@code C} is {@code avatar avatar-N photo}, then {@code avatar-default} for a user without a
 *       hashed address, then the given class. {@code N} is the size's absolute value (96 for 0). {@code E} is the
 *       given extra attributes followed by {@code loading}, {@code fetchpriority} and {@code decoding} as
 *       {@code name='value'}, each unless the extra attributes already set it.
 * </ul>
 */
@ApplicationScoped
public class AvatarMarkup {

    /** WordPress's loading context for an avatar. */
    static final String CONTEXT = "get_avatar";

    /** The loading attributes in the order {@code get_avatar} appends them. */
    private static final List<String> LOADING_NAMES = List.of("loading", "fetchpriority", "decoding");

    private final BlockRenders renders;
    private final LoadingOptimization loading;
    private final SiteContext site;
    private final Kses kses = Kses.wordPress();

    @Inject
    public AvatarMarkup(BlockRenders renders, LoadingOptimization loading, SiteContext site) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.loading = Objects.requireNonNull(loading, "loading");
        this.site = Objects.requireNonNull(site, "site");
    }

    /**
     * {@code get_avatar(user, size, '', alt, {class, extra_attr})} for a user, or for a user id that names no user
     * (empty {@code user}): empty when the site does not show avatars, else the {@code <img>} described on the class.
     *
     * @param size PHP's {@code (int)} of the size asked for
     * @param alt the alternative text, attribute-escaped here
     * @param imgClass classes added after WordPress's own; empty, or {@code "0"}, adds none
     * @param extraAttr attributes written as given after {@code width}, such as {@code  style="..."}
     */
    public Optional<String> image(
            Optional<UserProfile> user, long size, String alt, String imgClass, String extraAttr) {
        Objects.requireNonNull(user, "user");
        Objects.requireNonNull(alt, "alt");
        Objects.requireNonNull(imgClass, "imgClass");
        Objects.requireNonNull(extraAttr, "extraAttr");
        Map<String, String> dimensions = new LinkedHashMap<>();
        dimensions.put("width", Long.toString(size));
        dimensions.put("height", Long.toString(size));
        Map<String, String> loadingAttributes =
                loading.attributes("img", dimensions, CONTEXT, renders.scope().inTheLoop());

        SiteOptions options = site.options();
        Optional<String> email = user.flatMap(UserProfile::email);
        String name = user.map(Avatars::initialsName).orElse("");
        Optional<AvatarData> one = Avatars.data(email, name, size, options);
        Optional<AvatarData> two = Avatars.data(email, name, twice(size), options);
        if (one.isEmpty() || two.isEmpty()) {
            return Optional.empty();
        }

        String dimension = Long.toString(dimension(size));
        StringBuilder classes =
                new StringBuilder("avatar avatar-").append(dimension).append(" photo");
        if (!one.get().found()) {
            classes.append(" avatar-default");
        }
        if (!imgClass.isEmpty() && !imgClass.equals("0")) {
            classes.append(' ').append(imgClass);
        }
        StringBuilder extra = new StringBuilder(extraAttr);
        for (String attribute : LOADING_NAMES) {
            String value = loadingAttributes.get(attribute);
            if (value != null && !sets(extraAttr, attribute)) {
                if (!extra.isEmpty()) {
                    extra.append(' ');
                }
                extra.append(attribute).append("='").append(value).append('\'');
            }
        }
        return Optional.of("<img alt='" + Kses.escAttr(alt) + "' src='"
                + kses.escUrl(one.get().url()) + "' srcset='"
                + kses.escUrl(two.get().url()) + " 2x' class='" + Kses.escAttr(classes.toString()) + "' height='"
                + dimension + "' width='" + dimension + "' " + extra + "/>");
    }

    /**
     * PHP's {@code $size * 2}, as {@code absint} then reads it: the product when it fits in an integer, else the
     * float product converted back to an integer as PHP converts it (modulo 2^64).
     */
    static long twice(long size) {
        long product = size * 2;
        if ((size ^ product) < 0) {
            return PhpValues.doubleToLong((double) size * 2);
        }
        return product;
    }

    /**
     * The height and width {@code get_avatar} writes for a size: its absolute value, 96 for 0, and for the smallest
     * integer PHP's {@code %d} of the float {@code absint} gives, which is that integer again.
     */
    static long dimension(long size) {
        if (size == 0) {
            return 96;
        }
        return size == Long.MIN_VALUE ? Long.MIN_VALUE : Math.abs(size);
    }

    /**
     * Whether {@code extra} already sets {@code attribute}: the name, not preceded by a letter, digit or underscore,
     * then optional white space and {@code =} (case-sensitive), as WordPress looks for it.
     */
    static boolean sets(String extra, String attribute) {
        int from = 0;
        while (true) {
            int at = extra.indexOf(attribute, from);
            if (at < 0) {
                return false;
            }
            from = at + 1;
            if (at > 0 && isWordCharacter(extra.charAt(at - 1))) {
                continue;
            }
            int i = at + attribute.length();
            while (i < extra.length() && isSpace(extra.charAt(i))) {
                i++;
            }
            if (i < extra.length() && extra.charAt(i) == '=') {
                return true;
            }
        }
    }

    private static boolean isWordCharacter(char c) {
        return c == '_' || (c >= '0' && c <= '9') || (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }

    private static boolean isSpace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\u000B' || c == '\f' || c == '\r';
    }
}
