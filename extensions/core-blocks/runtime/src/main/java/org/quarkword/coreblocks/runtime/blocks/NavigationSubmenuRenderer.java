package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.LinkBuilder;

/**
 * {@code core/navigation-submenu}, as WordPress's render callback writes it:
 * {@code <li wrapper>(<a \u2026>label</a>[toggle] | <button \u2026>label</button>[icon])[<ul
 * wrapper>submenu</ul>]</li>}.
 *
 * <ul>
 *   <li>Nothing for an item {@link NavigationItems#shouldRender} hides, and nothing for a {@code label} that is empty
 *       as PHP reads it, its inner blocks included.
 *   <li>The inner blocks are rendered once, in order, with the context they get from this block; the item has a
 *       submenu when their output is not empty once PHP's {@code trim} has run. WordPress renders them twice and keeps
 *       the second output (core-blocks D78); {@link SubmenuColors#noteDiscardedRender} keeps the one trace of the
 *       discarded render this block reads.
 *   <li>The mode is {@link SubmenuVisibility#of} the context. The wrapper's extra classes are
 *       {@code wp-block-navigation-item}, then {@code has-child} with a submenu, {@code open-on-click} (click),
 *       {@code open-on-hover-click} (hover, with the context's {@code showSubmenuIcon} not empty as PHP reads it),
 *       {@code open-always} (always) and {@code current-menu-item} when {@link NavigationItems#active} holds. The
 *       wrapper carries the block's colours too once {@link SubmenuColors#on} holds.
 *   <li>In click mode the label is a toggle {@code <button>} (no URL, no link attributes), followed by the chevron when
 *       there is a submenu. Otherwise it is a link: {@code href} when {@code url} is not empty as PHP reads it, through
 *       {@code esc_url} only (no {@code maybe_urldecode}), then {@link NavigationItems#linkAttributes}; the toggle
 *       button with the chevron follows when there is a submenu and {@code showSubmenuIcon} holds. Both toggles are
 *       labelled {@code "<label> submenu"}, the label after {@code wp_kses_post} and {@code wp_strip_all_tags}.
 *   <li>The label and a {@code description} that is not empty as PHP reads it go through {@code wp_kses_post}.
 *   <li>The submenu's {@code <ul>} has the wrapper attributes with the colour support on, plus the colours of the
 *       block's attributes after the context's overlay colours replaced them ({@code overlayTextColor} for
 *       {@code textColor}, {@code customOverlayTextColor} for {@code style.color.text}, and the same for the
 *       background, each when the context has the key, even as null). Writing a submenu switches the colour support
 *       on for the rest of the request ({@link SubmenuColors#switchOn}).
 *   <li>When the submenu's HTML holds the text {@code current-menu-item} anywhere but at its very start (PHP's
 *       {@code strpos} read as a truth value; a label holding it counts), {@code current-menu-ancestor} is added,
 *       last and only where it is not there already, to every element of the item's own HTML (before the
 *       {@code <ul>}) whose classes include {@code wp-block-navigation-item}: the {@code <li>}, and any such element a
 *       label or description keeps through {@code wp_kses_post}.
 * </ul>
 */
@ApplicationScoped
public class NavigationSubmenuRenderer implements BlockRenderer {

    static final String NAME = SubmenuColors.SUBMENU;

    private static final String[][] OVERLAY = {
        {"overlayTextColor", "textColor", null},
        {"overlayBackgroundColor", "backgroundColor", null},
        {"customOverlayTextColor", null, "text"},
        {"customOverlayBackgroundColor", null, "background"},
    };

    private final BlockRenders renders;
    private final BlockWrapper wrapper;
    private final LinkBuilder links;
    private final QueriedProperties properties;
    private final Kses kses = Kses.wordPress();

    @Inject
    public NavigationSubmenuRenderer(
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
        ObjectNode blockContext = context.blockContext();
        String visibility = SubmenuVisibility.of(blockContext);
        boolean click = visibility.equals("click");
        boolean icon = PhpValues.truthy(blockContext.get("showSubmenuIcon"));

        String classes = "wp-block-navigation-item" + (submenu ? " has-child" : "") + (click ? " open-on-click" : "")
                + (visibility.equals("hover") && icon ? " open-on-hover-click" : "")
                + (visibility.equals("always") ? " open-always" : "")
                + (active ? " current-menu-item" : "");
        Map<String, Object> item = Map.of("class", classes);
        StringBuilder out = new StringBuilder("<li ")
                .append(SubmenuColors.on(scope) ? wrapper.attributesWithColors(item) : wrapper.attributes(item))
                .append('>');

        String labelHtml = kses.post(PhpValues.phpString(label));
        String toggleLabel = Kses.escAttr(Kses.stripAllTags(labelHtml, false) + " submenu");
        String labelSpans = "<span class=\"wp-block-navigation-item__label\">" + labelHtml + "</span>"
                + description(attributes.get("description"));
        if (click) {
            out.append("<button aria-label=\"")
                    .append(toggleLabel)
                    .append("\" class=\"wp-block-navigation-item__content wp-block-navigation-submenu__toggle\""
                            + " aria-expanded=\"false\">")
                    .append(labelSpans)
                    .append("</button>");
            if (submenu) {
                out.append("<span class=\"wp-block-navigation__submenu-icon\">")
                        .append(NavigationItems.SUBMENU_ICON)
                        .append("</span>");
            }
        } else {
            out.append("<a class=\"wp-block-navigation-item__content\"");
            JsonNode url = attributes.get("url");
            if (PhpValues.truthy(url)) {
                out.append(" href=\"")
                        .append(kses.escUrl(PhpValues.phpString(url)))
                        .append('"');
            }
            out.append(NavigationItems.linkAttributes(attributes, active))
                    .append('>')
                    .append(labelSpans)
                    .append("</a>");
            if (icon && submenu) {
                out.append("<button aria-label=\"")
                        .append(toggleLabel)
                        .append("\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\""
                                + " aria-expanded=\"false\">")
                        .append(NavigationItems.SUBMENU_ICON)
                        .append("</button>");
            }
        }
        if (inner.indexOf("current-menu-item") > 0) {
            HtmlTagProcessor tags = new HtmlTagProcessor(out.toString());
            while (tags.nextTag()) {
                if (tags.hasClass("wp-block-navigation-item")) {
                    tags.addClass("current-menu-ancestor");
                }
            }
            out = new StringBuilder(tags.getUpdatedHtml());
        }
        if (submenu) {
            SubmenuColors.switchOn(scope);
            Map<String, String> colors = wrapper.colorsSupport(overlaid(attributes, blockContext));
            String colorClasses = colors.getOrDefault("class", "");
            Map<String, Object> list = new LinkedHashMap<>();
            list.put(
                    "class",
                    "wp-block-navigation__submenu-container" + (colorClasses.isEmpty() ? "" : " " + colorClasses));
            String colorStyle = colors.getOrDefault("style", "");
            if (!colorStyle.isEmpty()) {
                list.put("style", colorStyle);
            }
            out.append("<ul ")
                    .append(wrapper.attributesWithColors(list))
                    .append('>')
                    .append(inner)
                    .append("</ul>");
        }
        return out.append("</li>").toString();
    }

    /** The description's span when the description is not empty as PHP reads it; {@code ""} otherwise. */
    private String description(JsonNode description) {
        if (!PhpValues.truthy(description)) {
            return "";
        }
        return "<span class=\"wp-block-navigation-item__description\">" + kses.post(PhpValues.phpString(description))
                + "</span>";
    }

    /**
     * The attributes the submenu's colours are read from: the block's own, with each overlay colour the context has
     * (even as null) in place of the block's value. A {@code style} or {@code style.color} that is not an object, which
     * WordPress cannot write into and stops the page on, is replaced by one holding only the overlay's value
     * (core-blocks D80).
     */
    private static ObjectNode overlaid(ObjectNode attributes, ObjectNode blockContext) {
        ObjectNode result = attributes.deepCopy();
        for (String[] overlay : OVERLAY) {
            if (!blockContext.has(overlay[0])) {
                continue;
            }
            JsonNode value = blockContext.get(overlay[0]);
            if (overlay[1] != null) {
                result.set(overlay[1], value);
                continue;
            }
            JsonNode style = result.get("style");
            ObjectNode styleObject = style instanceof ObjectNode object ? object : result.putObject("style");
            JsonNode color = styleObject.get("color");
            ObjectNode colorObject = color instanceof ObjectNode object ? object : styleObject.putObject("color");
            colorObject.set(overlay[2], value);
        }
        return result;
    }
}
