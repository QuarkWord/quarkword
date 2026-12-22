package org.quarkword.theme.runtime.head;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.TextNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import org.quarkword.core.runtime.PhpValues;
import org.quarkword.core.theme.ThemeMods;
import org.quarkword.core.theme.ThemeSupportSet;
import org.quarkword.front.FrontUrls;
import org.quarkword.front.runtime.UrlSchemes;
import org.quarkword.lib.wpformatting.Formatting;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.theme.HeadContributor;
import org.quarkword.theme.PageContext;
import org.quarkword.theme.PagePosition;

/**
 * WordPress's custom background styles ({@code _custom_background_cb}) at priority 10, after the custom logo styles
 * (and after the script-module items of a block theme). For a theme supporting {@code custom-background} with
 * WordPress's own head callback, it prints
 * {@code <style id="custom-background-css">\nbody.custom-background { ... }\n</style>\n} when the background colour
 * (the {@code background_color} mod, else the theme's default colour) is not identical to the default colour or the
 * background image is set:
 *
 * <ul>
 *   <li>the colour: {@code background-color: #RRGGBB;} with a {@code #} put before a three- or six-digit hexadecimal
 *       value, any other value printed as stored;
 *   <li>the image (the {@code background_image} mod, else the theme's default image, with the request's scheme put on
 *       an absolute URL, then sanitised as {@code esc_url_raw} sanitises it): {@code background-image: url("...");}
 *       and the position, size, repeat and attachment mods (else the theme's defaults), each replaced by WordPress's
 *       own default ({@code left}, {@code top}, {@code auto}, {@code repeat}, {@code scroll}) when it is not one of
 *       the values WordPress accepts.
 * </ul>
 *
 * A {@code </style} in the text, in any case, is written with the CSS escapes {@code \3c\2f}. A mod of the wrong shape
 * (a list) counts as unset. A theme naming another head callback prints nothing: QuarkWord runs no theme code. Block
 * themes and Qute themes alike: WordPress prints it for any theme with that support.
 */
@ApplicationScoped
public class CustomBackgroundStyles implements HeadContributor {

    static final PagePosition POSITION = new PagePosition(10, 120);

    static final String FEATURE = "custom-background";

    static final String CALLBACK = "_custom_background_cb";

    @Inject
    ThemeMods mods;

    @Inject
    FrontUrls urls;

    @Override
    public PagePosition position(PageContext page) {
        return POSITION;
    }

    @Override
    public String head(PageContext page) {
        ThemeSupportSet supports = page.theme().active().supports();
        if (!supports.has(FEATURE)
                || !supports.get(FEATURE, "wp-head-callback")
                        .map(JsonNode::asText)
                        .orElse("")
                        .equals(CALLBACK)) {
            return "";
        }
        String siteUrl = page.siteUrl();
        JsonNode defaultColor = supports.get(FEATURE, "default-color").orElse(BooleanNode.FALSE);
        JsonNode color = mods.get("background_color", defaultColor, siteUrl);
        if (identical(color, defaultColor) || (color != null && color.isContainerNode())) {
            color = BooleanNode.FALSE;
        }
        JsonNode image = mods.get(
                "background_image", supports.get(FEATURE, "default-image").orElse(BooleanNode.FALSE), siteUrl);
        String background = image == null || image.isContainerNode()
                ? ""
                : UrlSchemes.set(PhpValues.toPhpString(image), null, urls.isSsl(), false);
        boolean hasColor = !PhpValues.isEmpty(color);
        boolean hasImage = !PhpValues.isEmpty(TextNode.valueOf(background));
        if (!hasColor && !hasImage) {
            return "";
        }
        StringBuilder style = new StringBuilder();
        if (hasColor) {
            style.append("background-color: ")
                    .append(hashed(PhpValues.toPhpString(color)))
                    .append(';');
        }
        if (hasImage) {
            style.append(" background-image: url(\"")
                    .append(Kses.wordPress().escUrlRaw(background))
                    .append("\");");
            String x = choice(supports, siteUrl, "position_x", "position-x", List.of("left", "center", "right"));
            String y = choice(supports, siteUrl, "position_y", "position-y", List.of("top", "center", "bottom"));
            style.append(" background-position: ")
                    .append(x)
                    .append(' ')
                    .append(y)
                    .append(';');
            style.append(" background-size: ")
                    .append(choice(supports, siteUrl, "size", "size", List.of("auto", "contain", "cover")))
                    .append(';');
            style.append(" background-repeat: ")
                    .append(choice(
                            supports,
                            siteUrl,
                            "repeat",
                            "repeat",
                            List.of("repeat-x", "repeat-y", "repeat", "no-repeat")))
                    .append(';');
            style.append(" background-attachment: ")
                    .append(choice(supports, siteUrl, "attachment", "attachment", List.of("fixed", "scroll")))
                    .append(';');
        }
        String css = "\nbody.custom-background { " + Formatting.phpTrim(style.toString()) + " }\n";
        return "<style id=\"custom-background-css\">" + escapeCloser(css) + "</style>\n";
    }

    /**
     * The {@code background_<mod>} mod, else the theme's {@code default-<setting>}, when it is exactly one of
     * {@code accepted} (a text, compared strictly); else the first of WordPress's defaults, which is {@code
     * accepted}'s entry WordPress falls back to.
     */
    private String choice(ThemeSupportSet supports, String siteUrl, String mod, String setting, List<String> accepted) {
        JsonNode fallback = supports.get(FEATURE, "default-" + setting).orElse(BooleanNode.FALSE);
        JsonNode value = mods.get("background_" + mod, fallback, siteUrl);
        if (value != null && value.isTextual() && accepted.contains(value.textValue())) {
            return value.textValue();
        }
        return switch (mod) {
            case "position_x" -> "left";
            case "position_y" -> "top";
            case "size" -> "auto";
            case "repeat" -> "repeat";
            default -> "scroll";
        };
    }

    /**
     * {@code maybe_hash_hex_color}: {@code #} and the value without its leading {@code #}s when that is three or six
     * hexadecimal digits (a final line feed allowed, as the pattern's {@code $} allows it), else the value as it is.
     */
    static String hashed(String color) {
        int start = 0;
        while (start < color.length() && color.charAt(start) == '#') {
            start++;
        }
        String unhashed = color.substring(start);
        String digits = unhashed.endsWith("\n") ? unhashed.substring(0, unhashed.length() - 1) : unhashed;
        boolean hex = digits.length() == 3 || digits.length() == 6;
        for (int i = 0; hex && i < digits.length(); i++) {
            char c = digits.charAt(i);
            hex = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
        }
        return hex ? "#" + unhashed : color;
    }

    /** {@code css} with every {@code </style}, in any ASCII case, written as {@code \3c\2f} and the rest of it. */
    static String escapeCloser(String css) {
        StringBuilder out = new StringBuilder(css.length());
        int i = 0;
        while (i < css.length()) {
            if (closerAt(css, i)) {
                out.append("\\3c\\2f");
                i += 2;
            } else {
                out.append(css.charAt(i));
                i++;
            }
        }
        return out.toString();
    }

    private static boolean closerAt(String css, int at) {
        String closer = "</style";
        if (at + closer.length() > css.length()) {
            return false;
        }
        for (int k = 0; k < closer.length(); k++) {
            char c = css.charAt(at + k);
            if (c >= 'A' && c <= 'Z') {
                c = (char) (c + ('a' - 'A'));
            }
            if (c != closer.charAt(k)) {
                return false;
            }
        }
        return true;
    }

    /** PHP's {@code ===} of two stored values: the same type and the same value. */
    static boolean identical(JsonNode a, JsonNode b) {
        if (a == null || a.isNull() || b == null || b.isNull()) {
            return (a == null || a.isNull()) && (b == null || b.isNull());
        }
        if (a.isIntegralNumber() && b.isIntegralNumber()) {
            return a.bigIntegerValue().equals(b.bigIntegerValue());
        }
        if (a.isFloatingPointNumber() && b.isFloatingPointNumber()) {
            return a.doubleValue() == b.doubleValue();
        }
        return a.getNodeType() == b.getNodeType() && a.equals(b);
    }
}
