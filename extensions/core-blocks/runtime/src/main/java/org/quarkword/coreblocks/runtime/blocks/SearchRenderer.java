package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.blocksrender.supports.FluidTypography;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.LinkBuilder;

/**
 * {@code core/search}, as WordPress's render callback writes it: a form that sends {@code s} to the home address,
 * {@code <form role="search" method="get" action="H/" wrapper>label<div class="wp-block-search__inside-wrapper">input
 * hidden-inputs button</div></form>}, or the same form inside {@code <search wrapper>} when {@code tagName} is
 * {@code search}, or is empty while the theme declares the {@code html5} kind {@code search-element}.
 *
 * <ul>
 *   <li>The input's id comes from the request's {@code wp_unique_id} counter
 *       ({@code wp-block-search__input-N}), taken before anything is written; the label's {@code for} names it.
 *   <li>A missing {@code label} or {@code buttonText} is {@code Search}. The label shows {@code label} through
 *       {@code wp_kses_post}, or {@code Search} when it is empty as PHP reads it; it is a screen-reader text unless
 *       {@code showLabel} is set and the label is not empty. The input's value is the main query's search
 *       ({@code get_search_query} unescaped); its placeholder is {@code placeholder}.
 *   <li>Each entry of {@code query} adds a hidden input, its key and value attribute-escaped.
 *   <li>The button is left out for {@code buttonPosition} {@code no-button}. It holds {@code buttonText} through
 *       {@code wp_kses_post} (nothing when that is empty as PHP reads it), or WordPress's search icon for
 *       {@code buttonUseIcon}; its {@code aria-label} is {@code buttonText} without tags.
 *   <li>{@code button-only} is interactive: it queues {@code @wordpress/block-library/search/view}, writes WordPress's
 *       directives on the form, the input and the button (not processed on the server), and labels the button
 *       "Expand search field", with WordPress's {@code aria-controls} that repeats the id's prefix.
 *   <li>The form's classes name the button's position and kind, before the wrapper's own; the colours, typography
 *       and borders go on the inner elements ({@link SearchStyles}).
 * </ul>
 *
 * <p>Attributes are written through WordPress's HTML tag processor rules, so the attributes the callback adds come
 * first on each tag, in name order.
 */
@ApplicationScoped
public class SearchRenderer implements BlockRenderer {

    static final String NAME = "core/search";

    /** The script module of the expandable field. */
    static final String VIEW_MODULE = "@wordpress/block-library/search/view";

    /** The id prefix of the search input, on the request's {@code wp_unique_id} counter. */
    static final String INPUT_ID_PREFIX = "wp-block-search__input-";

    /** The search icon WordPress writes, as its run prints it (white space included). */
    static final String SEARCH_ICON = "<svg class=\"search-icon\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\">\n"
            + "\t\t\t\t\t<path d=\"M13 5c-3.3 0-6 2.7-6 6 0 1.4.5 2.7 1.3 3.7l-3.8 3.8 1.1 1.1 3.8-3.8c1 .8 2.3 1.3 3.7"
            + " 1.3 3.3 0 6-2.7 6-6S16.3 5 13 5zm0 10.5c-2.5 0-4.5-2-4.5-4.5s2-4.5 4.5-4.5 4.5 2 4.5 4.5-2 4.5-4.5"
            + " 4.5z\"></path>\n"
            + "\t\t\t\t</svg>";

    private static final String SEARCH = "Search";

    private final BlockRenders renders;
    private final BlockWrapper wrapper;
    private final LinkBuilder links;
    private final ThemeSupports theme;
    private final FluidTypography fluid;
    private final Kses kses = Kses.wordPress();

    @Inject
    public SearchRenderer(
            BlockRenders renders, BlockWrapper wrapper, LinkBuilder links, ThemeSupports theme, FluidTypography fluid) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
        this.links = Objects.requireNonNull(links, "links");
        this.theme = Objects.requireNonNull(theme, "theme");
        this.fluid = Objects.requireNonNull(fluid, "fluid");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        ObjectNode attributes = context.attributes();
        RenderScope scope = renders.scope();
        String inputId = scope.uniqueId(INPUT_ID_PREFIX);
        // wp_parse_args: a label or button text that is missing is "Search"
        JsonNode label = attributes.has("label") ? attributes.get("label") : TextNode.valueOf(SEARCH);
        JsonNode buttonText = attributes.has("buttonText") ? attributes.get("buttonText") : TextNode.valueOf(SEARCH);
        boolean labelSet = PhpValues.truthy(label);
        String position = text(attributes.get("buttonPosition"));
        boolean showLabel = PhpValues.truthy(attributes.get("showLabel"));
        boolean useIcon = PhpValues.truthy(attributes.get("buttonUseIcon"));
        boolean showButton = !position.equals("no-button");
        boolean buttonInside = position.equals("button-inside");
        boolean expandable = showButton && position.equals("button-only");
        String colorClasses = SearchStyles.colorClasses(attributes);
        String typographyClasses = SearchStyles.typographyClasses(attributes);
        String borderClasses = SearchStyles.borderClasses(attributes);
        SearchStyles.Styles styles =
                SearchStyles.styles(attributes, buttonInside, showButton, decorateLabel(attributes), fluid, kses);

        HtmlTagProcessor labelTag = new HtmlTagProcessor("<label " + styles.label() + ">"
                + (labelSet ? kses.post(PhpValues.phpString(label)) : SEARCH) + "</label>");
        if (labelTag.nextTag()) {
            labelTag.setAttribute("for", inputId);
            labelTag.addClass("wp-block-search__label");
            if (showLabel && labelSet) {
                if (!typographyClasses.isEmpty()) {
                    labelTag.addClass(typographyClasses);
                }
            } else {
                labelTag.addClass("screen-reader-text");
            }
        }

        HtmlTagProcessor input =
                new HtmlTagProcessor("<input type=\"search\" name=\"s\" required " + styles.input() + "/>");
        List<String> inputClasses = new ArrayList<>();
        inputClasses.add("wp-block-search__input");
        if (!buttonInside && !borderClasses.isEmpty()) {
            inputClasses.add(borderClasses);
        }
        if (!typographyClasses.isEmpty()) {
            inputClasses.add(typographyClasses);
        }
        if (!showButton && !colorClasses.isEmpty()) {
            inputClasses.add(colorClasses);
        }
        if (input.nextTag()) {
            input.addClass(String.join(" ", inputClasses));
            input.setAttribute("id", inputId);
            input.setAttribute("value", searchQuery(scope));
            input.setAttribute("placeholder", PhpValues.phpString(attributes.get("placeholder")));
            if (expandable) {
                scope.assets().enqueueScriptModule(VIEW_MODULE);
                input.setAttribute("data-wp-bind--aria-hidden", "!context.isSearchInputVisible");
                input.setAttribute("data-wp-bind--tabindex", "state.tabindex");
                input.setAttribute("aria-hidden", "true");
                input.setAttribute("tabindex", "-1");
            }
        }

        StringBuilder hidden = new StringBuilder();
        JsonNode query = attributes.get("query");
        if (PhpValues.truthy(query)) {
            Iterator<Map.Entry<String, JsonNode>> entries = entries(query);
            while (entries.hasNext()) {
                Map.Entry<String, JsonNode> entry = entries.next();
                hidden.append("<input type=\"hidden\" name=\"")
                        .append(Kses.escAttr(entry.getKey()))
                        .append("\" value=\"")
                        .append(Kses.escAttr(PhpValues.phpString(entry.getValue())))
                        .append("\" />");
            }
        }

        String button = "";
        if (showButton) {
            List<String> buttonClasses = new ArrayList<>();
            buttonClasses.add("wp-block-search__button");
            if (!colorClasses.isEmpty()) {
                buttonClasses.add(colorClasses);
            }
            if (!typographyClasses.isEmpty()) {
                buttonClasses.add(typographyClasses);
            }
            if (!buttonInside && !borderClasses.isEmpty()) {
                buttonClasses.add(borderClasses);
            }
            String inner;
            if (useIcon) {
                buttonClasses.add("has-icon");
                inner = SEARCH_ICON;
            } else {
                inner = PhpValues.truthy(buttonText) ? kses.post(PhpValues.phpString(buttonText)) : "";
            }
            buttonClasses.add("wp-element-button");
            HtmlTagProcessor tag =
                    new HtmlTagProcessor("<button type=\"submit\" " + styles.button() + ">" + inner + "</button>");
            if (tag.nextTag()) {
                tag.addClass(String.join(" ", buttonClasses));
                if (expandable) {
                    tag.setAttribute("data-wp-bind--aria-label", "state.ariaLabel");
                    tag.setAttribute("data-wp-bind--aria-controls", "state.ariaControls");
                    tag.setAttribute("data-wp-bind--aria-expanded", "context.isSearchInputVisible");
                    tag.setAttribute("data-wp-bind--type", "state.type");
                    tag.setAttribute("data-wp-on--click", "actions.openSearchInput");
                    tag.setAttribute("aria-label", "Expand search field");
                    tag.setAttribute("aria-controls", INPUT_ID_PREFIX + inputId);
                    tag.setAttribute("aria-expanded", "false");
                    tag.setAttribute("type", "button");
                } else {
                    tag.setAttribute("aria-label", Kses.stripAllTags(PhpValues.phpString(buttonText), false));
                }
            }
            button = tag.getUpdatedHtml();
        }

        String field = "<div class=\"wp-block-search__inside-wrapper"
                + (buttonInside && !borderClasses.isEmpty() ? " " + Kses.escAttr(borderClasses) : "") + "\" "
                + styles.wrapper() + ">" + input.getUpdatedHtml() + hidden + button + "</div>";
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("class", formClasses(position, useIcon));
        String wrapperAttributes = wrapper.attributes(extra);
        String directives = expandable ? directives(inputId) : "";
        String action = kses.escUrl(links.home() + "/");
        String body = labelTag.getUpdatedHtml() + field;
        JsonNode tagName = attributes.get("tagName");
        String tag = tagName == null ? "" : PhpValues.phpString(tagName);
        if (tag.equals("search") || (tag.isEmpty() && theme.has("html5", "search-element"))) {
            return "<search " + wrapperAttributes + " " + directives + "><form method=\"get\" action=\"" + action
                    + "\">" + body + "</form></search>";
        }
        return "<form role=\"search\" method=\"get\" action=\"" + action + "\" " + wrapperAttributes + " " + directives
                + ">" + body + "</form>";
    }

    /**
     * The form's classes: the button's position ({@code wp-block-search__button-inside}, {@code -outside},
     * {@code wp-block-search__no-button}, or {@code wp-block-search__button-only} with
     * {@code wp-block-search__searchfield-hidden}), then, when there is a position other than {@code no-button}, the
     * button's kind ({@code wp-block-search__icon-button} or {@code wp-block-search__text-button}). A position that
     * is empty as PHP reads it gives neither.
     */
    private static String formClasses(String position, boolean useIcon) {
        List<String> classes = new ArrayList<>();
        if (PhpValues.truthy(TextNode.valueOf(position))) {
            switch (position) {
                case "button-inside" -> classes.add("wp-block-search__button-inside");
                case "button-outside" -> classes.add("wp-block-search__button-outside");
                case "no-button" -> classes.add("wp-block-search__no-button");
                case "button-only" -> {
                    classes.add("wp-block-search__button-only");
                    classes.add("wp-block-search__searchfield-hidden");
                }
                default -> {}
            }
            if (!position.equals("no-button")) {
                classes.add(useIcon ? "wp-block-search__icon-button" : "wp-block-search__text-button");
            }
        }
        return String.join(" ", classes);
    }

    /** The expandable form's directives and context, byte for byte as WordPress writes them. */
    private static String directives(String inputId) {
        return "\n\t\t data-wp-interactive=\"core/search\"\n\t\t data-wp-context='{\"isSearchInputVisible\":false,"
                + "\"inputId\":\"" + inputId + "\",\"ariaLabelExpanded\":\"Submit Search\","
                + "\"ariaLabelCollapsed\":\"Expand search field\"}'\n\t\t"
                + " data-wp-class--wp-block-search__searchfield-hidden=\"!context.isSearchInputVisible\"\n\t\t"
                + " data-wp-on--keydown=\"actions.handleSearchKeydown\"\n\t\t"
                + " data-wp-on--focusout=\"actions.handleSearchFocusout\"\n\t\t";
    }

    /** Whether the label gets the text decoration: unless {@code showLabel} is exactly {@code false}. */
    private static boolean decorateLabel(ObjectNode attributes) {
        JsonNode showLabel = attributes.get("showLabel");
        return showLabel == null || !showLabel.isBoolean() || showLabel.booleanValue();
    }

    /** {@code get_search_query( false )}: the main query's {@code s} after the query ran, or {@code ""}. */
    private static String searchQuery(RenderScope scope) {
        return scope.mainQuery().flatMap(query -> query.queryVar("s")).orElse("");
    }

    /** The entries of a list (keys 0, 1, …) or an object, in order. */
    private static Iterator<Map.Entry<String, JsonNode>> entries(JsonNode node) {
        if (node.isObject()) {
            return node.fields();
        }
        List<Map.Entry<String, JsonNode>> entries = new ArrayList<>();
        for (int i = 0; i < node.size(); i++) {
            entries.add(Map.entry(Integer.toString(i), node.get(i)));
        }
        return entries.iterator();
    }

    /** The attribute as PHP's string, {@code ""} when missing (the schema keeps text only). */
    private static String text(JsonNode value) {
        return value == null ? "" : PhpValues.phpString(value);
    }
}
