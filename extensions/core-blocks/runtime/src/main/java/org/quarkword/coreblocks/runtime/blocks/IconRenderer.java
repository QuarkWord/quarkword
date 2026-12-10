package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.coreblocks.CoreIcons;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.lib.wpstyleengine.StyleEngine;
import org.quarkword.lib.wpstyleengine.StyleResult;

/**
 * {@code core/icon}, as WordPress's render callback writes it: an icon of WordPress's icon library ({@link CoreIcons})
 * inside the block's wrapper, {@code <div <wrapper attributes>><svg …></div>}.
 *
 * <ul>
 *   <li><b>Which icon.</b> The prepared {@code icon} names it ({@code core/arrow-left}); a missing or empty name, or a
 *       name the library does not hold (no {@code core/} prefix, another case, extra white space), renders nothing.
 *   <li><b>The icon's style.</b> The style engine builds CSS and class names from the text, background and border
 *       colours, the border's radius, style, width and sides, {@code style.spacing.padding} and
 *       {@code style.dimensions.width}; nothing else of the saved style reaches the icon. A saved
 *       {@code textColor}, {@code backgroundColor} or {@code borderColor} (any text, {@code ""} included) is a
 *       {@code var:preset|color|<name>} that wins over the custom colour; the border preset leaves the sides'
 *       colours alone. Each side keeps its colour, style and width only, in that order, whatever order they were
 *       saved in, so their declarations come out in that order. The CSS and the class names are the style engine's,
 *       so a value holding a second declaration gives what the style engine gives, as for the same value of any
 *       block's colour, border, spacing or dimensions support.
 *   <li><b>The {@code svg} tag, as WordPress writes it in two passes.</b> First, with a non-empty {@code ariaLabel}
 *       (as PHP reads emptiness, so {@code "0"} is none) it gets {@code role="img"} and the label as
 *       {@code aria-label}, else {@code aria-hidden="true"} and {@code focusable="false"}, and the style engine's class
 *       names as {@code class}. Then {@code is-flip-horizontal} and {@code is-flip-vertical} are added to the class for
 *       a truthy flip, and {@code style} is written: the CSS, and for a rotation whose PHP integer is not 0,
 *       {@code rotate: <n>deg;} after a space ({@code 45.7} is 45, {@code "90"} is 90). Attributes new in a pass go
 *       right after the tag name, in the order of their text, as WordPress's tag processor writes them.
 *   <li><b>The wrapper</b> carries the block's other supports: {@code className}, alignment, anchor and margin.
 * </ul>
 */
@ApplicationScoped
public class IconRenderer implements BlockRenderer {

    static final String NAME = "core/icon";

    private static final String PRESET = "var:preset|color|";

    /** The border keys copied from the saved border as they are. */
    private static final List<String> BORDER = List.of("color", "radius", "style", "width");

    /** The border sides, each rebuilt from its colour, style and width, in that order. */
    private static final List<String> SIDES = List.of("top", "right", "bottom", "left");

    private static final List<String> SIDE = List.of("color", "style", "width");

    private final CoreIcons icons;

    private final BlockWrapper wrapper;

    @Inject
    public IconRenderer(CoreIcons icons, BlockWrapper wrapper) {
        this.icons = Objects.requireNonNull(icons, "icons");
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        JsonNode attributes = context.attributes();
        JsonNode name = attributes.get("icon");
        if (name == null || !name.isTextual() || name.textValue().isEmpty()) {
            return "";
        }
        Optional<String> svg = icons.svg(name.textValue());
        if (svg.isEmpty()) {
            return "";
        }
        StyleResult styles = StyleEngine.getStyles(styleObject(attributes));

        List<String> flips = new ArrayList<>();
        if (PhpValues.truthy(attributes.get("flipHorizontal"))) {
            flips.add("is-flip-horizontal");
        }
        if (PhpValues.truthy(attributes.get("flipVertical"))) {
            flips.add("is-flip-vertical");
        }
        JsonNode label = attributes.get("ariaLabel");
        boolean labelled = label != null && label.isTextual() && PhpValues.truthy(label);

        HtmlTagProcessor icon = new HtmlTagProcessor(svg.get());
        if (!icon.nextTag("svg")) {
            return "";
        }
        if (labelled) {
            icon.setAttribute("role", "img");
            icon.setAttribute("aria-label", label.textValue());
        } else {
            icon.setAttribute("aria-hidden", "true");
            icon.setAttribute("focusable", "false");
        }
        if (!styles.classnames().isEmpty()) {
            icon.setAttribute("class", styles.classnames());
        }
        String markup = icon.getUpdatedHtml();

        String style = styles.css();
        long rotation = PhpValues.toLong(attributes.get("rotation"));
        if (rotation != 0) {
            style = (style.isEmpty() ? "" : style + " ") + "rotate: " + rotation + "deg;";
        }
        if (!style.isEmpty() || !flips.isEmpty()) {
            HtmlTagProcessor styled = new HtmlTagProcessor(markup);
            if (styled.nextTag("svg")) {
                flips.forEach(styled::addClass);
                if (!style.isEmpty()) {
                    styled.setAttribute("style", style);
                }
                markup = styled.getUpdatedHtml();
            }
        }
        return "<div " + wrapper.attributes() + ">" + markup + "</div>";
    }

    /** The block style object the icon's CSS comes from: colours, border, padding and width. */
    private static ObjectNode styleObject(JsonNode attributes) {
        JsonNode saved = object(attributes.get("style"));
        JsonNodeFactory nodes = JsonNodeFactory.instance;
        ObjectNode style = nodes.objectNode();

        JsonNode color = object(saved == null ? null : saved.get("color"));
        ObjectNode colors = nodes.objectNode();
        put(colors, "text", preset(attributes, "textColor").orElseGet(() -> field(color, "text")));
        put(colors, "background", preset(attributes, "backgroundColor").orElseGet(() -> field(color, "background")));
        if (!colors.isEmpty()) {
            style.set("color", colors);
        }

        JsonNode savedBorder = object(saved == null ? null : saved.get("border"));
        ObjectNode border = nodes.objectNode();
        for (String key : BORDER) {
            put(border, key, field(savedBorder, key));
        }
        for (String key : SIDES) {
            JsonNode savedSide = object(field(savedBorder, key));
            ObjectNode side = nodes.objectNode();
            for (String property : SIDE) {
                put(side, property, field(savedSide, property));
            }
            if (!side.isEmpty()) {
                border.set(key, side);
            }
        }
        preset(attributes, "borderColor").ifPresent(value -> border.set("color", value));
        if (!border.isEmpty()) {
            style.set("border", border);
        }

        JsonNode padding = field(object(saved == null ? null : saved.get("spacing")), "padding");
        if (padding != null) {
            style.set("spacing", nodes.objectNode().set("padding", padding));
        }
        JsonNode width = field(object(saved == null ? null : saved.get("dimensions")), "width");
        if (width != null) {
            style.set("dimensions", nodes.objectNode().set("width", width));
        }
        return style;
    }

    /** {@code var:preset|color|<name>} for a saved preset attribute that is text, whatever its value. */
    private static Optional<JsonNode> preset(JsonNode attributes, String attribute) {
        JsonNode name = attributes.get(attribute);
        if (name == null || !name.isTextual()) {
            return Optional.empty();
        }
        return Optional.of(JsonNodeFactory.instance.textNode(PRESET + name.textValue()));
    }

    /** The node when it is a JSON object, else null: PHP finds no key in a text or a list of this shape. */
    private static JsonNode object(JsonNode node) {
        return node != null && node.isObject() ? node : null;
    }

    private static JsonNode field(JsonNode object, String key) {
        if (object == null) {
            return null;
        }
        JsonNode value = object.get(key);
        return value == null || value.isNull() ? null : value;
    }

    private static void put(ObjectNode target, String key, JsonNode value) {
        if (value != null) {
            target.set(key, value);
        }
    }
}
