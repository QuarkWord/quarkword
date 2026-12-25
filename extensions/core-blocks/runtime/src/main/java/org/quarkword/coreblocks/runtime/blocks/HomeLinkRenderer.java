package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.core.SiteContext;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.LinkBuilder;

/**
 * {@code core/home-link}, as WordPress's render callback writes it:
 * {@code <li wrapper><a class="wp-block-home-link__content wp-block-navigation-item__content" href="H" rel="home"
 * \u2026>label</a></li>}.
 *
 * <ul>
 *   <li>{@code H} is the escaped home address, without a trailing slash. {@code target="_blank"} follows
 *       {@code rel="home" } for an {@code opensInNewTab} that is exactly true, then {@code aria-current="page"} when
 *       {@link HomeLinks#currentOnAnyPage} holds (a later page of the front page included).
 *   <li>The label is {@code label} through {@code wp_kses_post}, or {@code Home} when it is empty as PHP reads it; a
 *       {@code description} that is not empty as PHP reads it follows in its own span, through {@code wp_kses_post}.
 *   <li>The wrapper's extra classes are the context's colours, as given (not in kebab case): {@code textColor} when the
 *       context has it (even as null), else a {@code style.color.text} that is set and not null as an inline colour;
 *       the same for the background; then {@code wp-block-navigation-item}, then {@code current-menu-item} when
 *       current. The block's own colour attributes and the context's {@code customTextColor} and font sizes are not
 *       read.
 * </ul>
 */
@ApplicationScoped
public class HomeLinkRenderer implements BlockRenderer {

    static final String NAME = "core/home-link";

    private final BlockRenders renders;
    private final BlockWrapper wrapper;
    private final LinkBuilder links;
    private final SiteContext site;
    private final Kses kses = Kses.wordPress();

    @Inject
    public HomeLinkRenderer(BlockRenders renders, BlockWrapper wrapper, LinkBuilder links, SiteContext site) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
        this.links = Objects.requireNonNull(links, "links");
        this.site = Objects.requireNonNull(site, "site");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        ObjectNode attributes = context.attributes();
        ObjectNode values = context.blockContext();
        boolean current = HomeLinks.currentOnAnyPage(renders.scope(), site.options());
        StringBuilder classes = new StringBuilder();
        StringBuilder style = new StringBuilder();
        colour(values, "textColor", "text", "has-text-color", "color", "-color", classes, style);
        colour(
                values,
                "backgroundColor",
                "background",
                "has-background",
                "background-color",
                "-background-color",
                classes,
                style);
        if (!classes.isEmpty()) {
            classes.append(' ');
        }
        classes.append("wp-block-navigation-item");
        if (current) {
            classes.append(" current-menu-item");
        }
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("class", classes.toString());
        if (!style.isEmpty()) {
            extra.put("style", style.toString());
        }
        JsonNode label = attributes.get("label");
        JsonNode description = attributes.get("description");
        JsonNode newTab = attributes.get("opensInNewTab");
        return "<li " + wrapper.attributes(extra) + ">"
                + "<a class=\"wp-block-home-link__content wp-block-navigation-item__content\" href=\""
                + kses.escUrl(links.home()) + "\" rel=\"home\" "
                + (newTab != null && newTab.isBoolean() && newTab.booleanValue() ? " target=\"_blank\"" : "")
                + (current ? " aria-current=\"page\"" : "")
                + ">"
                + (PhpValues.truthy(label) ? kses.post(PhpValues.phpString(label)) : "Home")
                + (PhpValues.truthy(description)
                        ? "<span class=\"wp-block-navigation-item__description\">"
                                + kses.post(PhpValues.phpString(description)) + "</span>"
                        : "")
                + "</a></li>";
    }

    /**
     * One colour of the context: the named one when the context has it (even as null, which names {@code ""}), as
     * {@code <hasClass> has-<name><suffix>};
     * else {@code style.color.<styleKey>} when it is set and not null, as {@code hasClass} and an inline declaration.
     */
    private static void colour(
            ObjectNode values,
            String named,
            String styleKey,
            String hasClass,
            String property,
            String suffix,
            StringBuilder classes,
            StringBuilder style) {
        if (values.has(named)) {
            append(classes, hasClass + " has-" + PhpValues.phpString(values.get(named)) + suffix);
            return;
        }
        JsonNode custom = PageListRenderer.styleColour(values.get("style"), styleKey);
        if (custom == null) {
            return;
        }
        append(classes, hasClass);
        if (!style.isEmpty()) {
            style.append(';');
        }
        style.append(property).append(": ").append(PhpValues.phpString(custom));
    }

    private static void append(StringBuilder classes, String more) {
        if (!classes.isEmpty()) {
            classes.append(' ');
        }
        classes.append(more);
    }
}
