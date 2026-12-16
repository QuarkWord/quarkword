package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Map;
import java.util.Objects;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.LinkBuilder;

/**
 * {@code core/navigation-link}, as WordPress's render callback writes it:
 * {@code <li wrapper><a class="wp-block-navigation-item__content"  href="…">…</a>[icon][<ul>submenu</ul>]</li>}.
 *
 * <ul>
 *   <li>Nothing for an item {@link NavigationItems#shouldRender} hides, and nothing for a {@code label} that is empty
 *       as PHP reads it ({@code ""}, {@code "0"}), its inner blocks included.
 *   <li>The inner blocks are rendered once, in order, with the context they get from this block; the item has a
 *       submenu when their output is not empty once PHP's {@code trim} has run. WordPress renders them twice and keeps
 *       the second output, so counters the first render advanced differ (core-blocks D78); the submenu colour switch
 *       its first render may turn on is kept ({@link SubmenuColors#noteDiscardedRender}), even when the link itself
 *       writes nothing.
 *   <li>The wrapper's extra classes are {@code wp-block-navigation-item}, then {@code has-child} with a submenu and
 *       {@code current-menu-item} when {@link NavigationItems#active} holds.
 *   <li>The link has {@code href} when {@code url} is set (even to {@code ""}): the URL after
 *       {@link NavigationUrls#maybeUrldecode}, through {@code esc_url} (so {@code javascript:}, {@code data:} and
 *       {@code vbscript:} give {@code href=""}); then {@link NavigationItems#linkAttributes}.
 *   <li>The label and a {@code description} that is not empty as PHP reads it go through {@code wp_kses_post}, each
 *       in its span.
 *   <li>With a submenu, the chevron follows the link when the context's {@code showSubmenuIcon} is not empty as PHP
 *       reads it (outside a navigation there is none), and the inner output goes in
 *       {@code <ul class="wp-block-navigation__submenu-container">}.
 * </ul>
 */
@ApplicationScoped
public class NavigationLinkRenderer implements BlockRenderer {

    static final String NAME = "core/navigation-link";

    private final BlockRenders renders;
    private final BlockWrapper wrapper;
    private final LinkBuilder links;
    private final QueriedProperties properties;
    private final Kses kses = Kses.wordPress();

    @Inject
    public NavigationLinkRenderer(
            BlockRenders renders, BlockWrapper wrapper, LinkBuilder links, QueriedProperties properties) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
        this.links = Objects.requireNonNull(links, "links");
        this.properties = Objects.requireNonNull(properties, "properties");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public boolean skipInnerBlocks() {
        return true;
    }

    @Override
    public String render(BlockRenderContext context) {
        RenderScope scope = renders.scope();
        context.block()
                .ifPresent(block ->
                        SubmenuColors.noteDiscardedRender(block.parsedBlock().innerBlocks(), scope));
        ObjectNode attributes = context.attributes();
        if (!NavigationItems.shouldRender(attributes, scope)) {
            return "";
        }
        JsonNode label = attributes.get("label");
        if (!PhpValues.truthy(label)) {
            return "";
        }
        StringBuilder inner = new StringBuilder();
        if (context.block().isPresent()) {
            for (BlockInstance block : context.block().get().innerBlocks()) {
                inner.append(block.render());
            }
        }
        boolean submenu = !PhpValues.trim(inner.toString()).isEmpty();
        boolean active = NavigationItems.active(attributes, scope, links, properties);

        String classes =
                "wp-block-navigation-item" + (submenu ? " has-child" : "") + (active ? " current-menu-item" : "");
        StringBuilder out = new StringBuilder();
        out.append("<li ").append(wrapper.attributes(Map.of("class", classes))).append('>');
        out.append("<a class=\"wp-block-navigation-item__content\" ");
        JsonNode url = attributes.get("url");
        if (url != null && !url.isNull()) {
            out.append(" href=\"")
                    .append(kses.escUrl(NavigationUrls.maybeUrldecode(PhpValues.phpString(url))))
                    .append('"');
        }
        out.append(NavigationItems.linkAttributes(attributes, active)).append('>');
        out.append("<span class=\"wp-block-navigation-item__label\">")
                .append(kses.post(PhpValues.phpString(label)))
                .append("</span>");
        JsonNode description = attributes.get("description");
        if (PhpValues.truthy(description)) {
            out.append("<span class=\"wp-block-navigation-item__description\">")
                    .append(kses.post(PhpValues.phpString(description)))
                    .append("</span>");
        }
        out.append("</a>");
        if (submenu) {
            if (PhpValues.truthy(context.blockContext().get("showSubmenuIcon"))) {
                out.append("<span class=\"wp-block-navigation__submenu-icon\">")
                        .append(NavigationItems.SUBMENU_ICON)
                        .append("</span>");
            }
            out.append("<ul class=\"wp-block-navigation__submenu-container\">")
                    .append(inner)
                    .append("</ul>");
        }
        return out.append("</li>").toString();
    }
}
