package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.coreblocks.SocialServices;
import org.quarkword.lib.phpurl.ParsedUrl;
import org.quarkword.lib.phpurl.PhpUrls;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.lib.wpkses.Emails;
import org.quarkword.lib.wpkses.Kses;

/**
 * {@code core/social-link}, as WordPress's render callback writes it:
 * {@code <li wrapper><a href="U" class="wp-block-social-link-anchor">icon<span class="wp-block-social-link-label">
 * text</span></a></li>}, or nothing when {@code url} is empty as PHP reads it.
 *
 * <ul>
 *   <li>{@code U} is {@code url} through {@code esc_url}. An address {@code is_email} accepts becomes a {@code mailto:}
 *       link of its characters, each written as it is or as a decimal character reference at random, the {@code @}
 *       always as a reference ({@link AntiSpamBot}). Then {@code https://} goes in front of an address that has no
 *       scheme as {@code parse_url} reads it, unless it starts with {@code //} or {@code #}. That check runs on the
 *       {@code mailto:} link too, as in WordPress: when the address starts with one to five digits and a {@code /}
 *       that are written as they are, {@code parse_url} reads {@code mailto} as a host, and the link becomes
 *       {@code https://mailto:\u2026}.
 *   <li>The icon and the name are the service's from the table ({@link SocialServices}), keyed exactly; a service the
 *       table does not know gets the share icon and name. A missing service is {@code Icon}. The text is the label
 *       trimmed with PHP's {@code trim}, or the name when that is empty as PHP reads it, HTML-escaped; it is a
 *       screen-reader text unless the context's {@code showLabels} is set.
 *   <li>The wrapper's classes are {@code wp-social-link wp-social-link-<service>} (the service as saved, escaped by the
 *       wrapper), then the context's {@code iconColor} and {@code iconBackgroundColor} as given; its inline style is
 *       the context's {@code iconColorValue} and {@code iconBackgroundColorValue} as given.
 *   <li>With the context's {@code openInNewTab} the link gets {@code rel} (the saved {@code rel} and
 *       {@code noopener nofollow}, trimmed) and {@code target="_blank"}; otherwise a saved {@code rel} that is not
 *       empty is set, trimmed. They are written by the HTML tag processor, so they come before {@code href}.
 * </ul>
 */
@ApplicationScoped
public class SocialLinkRenderer implements BlockRenderer {

    static final String NAME = "core/social-link";

    /** The service of a link whose {@code service} is not set. */
    static final String DEFAULT_SERVICE = "Icon";

    /** The service whose icon and name stand for a service the table does not know. */
    static final String SHARE = "share";

    private final BlockRenders renders;
    private final BlockWrapper wrapper;
    private final SocialServices services;
    private final Kses kses = Kses.wordPress();

    @Inject
    public SocialLinkRenderer(BlockRenders renders, BlockWrapper wrapper, SocialServices services) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
        this.services = Objects.requireNonNull(services, "services");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        ObjectNode attributes = context.attributes();
        ObjectNode values = context.blockContext();
        String url = text(attributes.get("url"));
        if (url.isEmpty() || url.equals("0")) {
            return "";
        }
        JsonNode savedService = attributes.get("service");
        String service = savedService != null && savedService.isTextual() ? savedService.textValue() : DEFAULT_SERVICE;
        String label = PhpValues.trim(text(attributes.get("label")));
        String rel = text(attributes.get("rel"));
        boolean newTab = PhpValues.truthy(values.get("openInNewTab"));
        boolean showLabels = PhpValues.truthy(values.get("showLabels"));

        if (isEmail(url)) {
            url = "mailto:" + AntiSpamBot.of(renders.scope()).encode(url);
        }
        // a second check, on the mailto: link too: parse_url reads "mailto:1/\u2026" as a host and a port
        if (!hasScheme(url) && !url.startsWith("//") && !url.startsWith("#")) {
            url = "https://" + url;
        }
        String icon = services.icon(service).or(() -> services.icon(SHARE)).orElse("");
        String name = services.name(service).or(() -> services.name(SHARE)).orElse("");
        String shown = label.isEmpty() || label.equals("0") ? name : label;

        StringBuilder classes = new StringBuilder("wp-social-link wp-social-link-").append(service);
        StringBuilder style = new StringBuilder();
        JsonNode iconColor = values.get("iconColor");
        if (iconColor != null && iconColor.isTextual()) {
            classes.append(" has-").append(iconColor.textValue()).append("-color");
        }
        JsonNode iconBackground = values.get("iconBackgroundColor");
        if (iconBackground != null && iconBackground.isTextual()) {
            classes.append(" has-").append(iconBackground.textValue()).append("-background-color");
        }
        JsonNode iconColorValue = values.get("iconColorValue");
        if (iconColorValue != null && iconColorValue.isTextual()) {
            style.append("color:").append(iconColorValue.textValue()).append(';');
        }
        JsonNode iconBackgroundValue = values.get("iconBackgroundColorValue");
        if (iconBackgroundValue != null && iconBackgroundValue.isTextual()) {
            style.append("background-color:")
                    .append(iconBackgroundValue.textValue())
                    .append(';');
        }
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("class", classes.toString());
        if (!style.isEmpty()) {
            extra.put("style", style.toString());
        }

        String anchor = "<a href=\"" + kses.escUrl(url) + "\" class=\"wp-block-social-link-anchor\">";
        if (newTab || !rel.isEmpty()) {
            HtmlTagProcessor tag = new HtmlTagProcessor(anchor);
            if (tag.nextTag("a")) {
                if (newTab) {
                    tag.setAttribute("rel", PhpValues.trim(rel + " noopener nofollow"));
                    tag.setAttribute("target", "_blank");
                } else {
                    tag.setAttribute("rel", PhpValues.trim(rel));
                }
            }
            anchor = tag.getUpdatedHtml();
        }
        return "<li " + wrapper.attributes(extra) + ">" + anchor + icon
                + "<span class=\"wp-block-social-link-label" + (showLabels ? "" : " screen-reader-text") + "\">"
                + Kses.escAttr(shown) + "</span></a></li>";
    }

    /** A saved text value, or {@code ""} for anything else (the schema keeps only texts). */
    private static String text(JsonNode value) {
        return value != null && value.isTextual() ? value.textValue() : "";
    }

    /**
     * Whether {@code url} is an address as {@code is_email} decides it. WordPress's check also accepts a local part
     * that ends in one line feed after at least one other character, which {@link Emails#isEmail} refuses; that case
     * is checked with the line feed read as a letter, so the length rule still counts it.
     */
    static boolean isEmail(String url) {
        if (Emails.isEmail(url)) {
            return true;
        }
        int at = url.indexOf('@');
        if (at < 2 || url.charAt(at - 1) != '\n') {
            return false;
        }
        return Emails.isEmail(url.substring(0, at - 1) + "a" + url.substring(at));
    }

    /** Whether {@code parse_url} reads a scheme PHP calls non-empty in {@code url}. */
    private static boolean hasScheme(String url) {
        Optional<String> scheme = PhpUrls.parseUrl(url).flatMap(ParsedUrl::scheme);
        return scheme.isPresent() && !scheme.get().isEmpty() && !scheme.get().equals("0");
    }
}
