package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.TextNode;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import org.jboss.logging.Logger;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeRegistry;
import org.quarkword.blocksrender.BlockDataFilter;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpstyleengine.StyleEngine;

/**
 * WordPress's {@code wp_render_elements_support_styles}: the link, heading and button colours a registered block
 * keeps in {@code style.elements}. A group whose colour serialization the type skips ({@code color} skip list naming
 * {@code link}, {@code heading} or {@code button}) is left out; with all three left out, or when no remaining group
 * has a colour other than {@code null} (button text, background or gradient; link text or {@code :hover} text;
 * heading or {@code h1}–{@code h6} text, background or gradient), nothing happens: other element styles alone, and
 * caption or cite colours, give nothing.
 *
 * <p>Otherwise the block takes the request's next {@code wp-elements-<n>} ({@code wp_unique_prefixed_id}), appended
 * to its {@code className} after a space (a set {@code className} as PHP writes it as text), and each remaining
 * element that is not PHP-empty has its whole style object stored in the {@code block-supports} store: the button
 * under {@code .C .wp-element-button, .C .wp-block-button__link}, the link under
 * {@code .C a:where(:not(.wp-element-button))} and its {@code :hover} object under that selector with {@code :hover},
 * the heading under {@code .C h1, …, .C h6} and each of {@code h1}–{@code h6} under {@code .C hN}. The elements class
 * filter copies the class to the first tag.
 */
@ApplicationScoped
@Priority(SupportOrder.DATA_ELEMENTS)
public class ElementsDataFilter implements BlockDataFilter {

    static final String PREFIX = "wp-elements-";

    private static final Logger LOG = Logger.getLogger(ElementsDataFilter.class);
    private static final List<String> COLORS = List.of("text", "background", "gradient");
    private static final List<String> HEADINGS = List.of("h1", "h2", "h3", "h4", "h5", "h6");
    private static final String STORE = "block-supports";

    private final Function<String, Optional<BlockType>> types;
    private final TypeSupports supports = new TypeSupports();

    @Inject
    public ElementsDataFilter(BlockTypeRegistry registry) {
        this(registry::find);
    }

    /** A filter over {@code types}, the registered type of a block name. */
    public ElementsDataFilter(Function<String, Optional<BlockType>> types) {
        this.types = Objects.requireNonNull(types, "types");
    }

    @Override
    public Block filter(Block parsed, Block source, Optional<BlockInstance> parent, RenderScope scope) {
        JsonNode elements = parsed.attribute("style", "elements");
        if (parsed.name() == null || Supports.phpEmpty(elements)) {
            return parsed;
        }
        Optional<JsonNode> found = supports.of(types.apply(parsed.name()));
        if (found.isEmpty()) {
            return parsed;
        }
        JsonNode typeSupports = found.get();
        boolean skipLink = Supports.skipSerialization(typeSupports, "color", "link");
        boolean skipHeading = Supports.skipSerialization(typeSupports, "color", "heading");
        boolean skipButton = Supports.skipSerialization(typeSupports, "color", "button");
        if (skipLink && skipHeading && skipButton) {
            return parsed;
        }
        if (!hasColor(elements, skipButton, skipLink, skipHeading)) {
            return parsed;
        }
        String id = scope.uniquePrefixedId(PREFIX);
        JsonNode className = parsed.attribute("className");
        String classes = className == null || className.isNull() ? id : text(className) + " " + id;

        String c = "." + id;
        if (!skipButton) {
            store(scope, elements.get("button"), c, Selector.BUTTON);
        }
        if (!skipLink) {
            JsonNode link = elements.get("link");
            if (store(scope, link, c, Selector.LINK) && link.isObject()) {
                store(scope, link.get(":hover"), c, Selector.LINK_HOVER);
            }
        }
        if (!skipHeading) {
            store(scope, elements.get("heading"), c, Selector.HEADING);
            for (String heading : HEADINGS) {
                store(scope, elements.get(heading), c, heading);
            }
        }
        return parsed.withAttribute("className", TextNode.valueOf(classes));
    }

    /** Whether a group that is not skipped has a colour value other than {@code null}. */
    private static boolean hasColor(JsonNode elements, boolean skipButton, boolean skipLink, boolean skipHeading) {
        if (!skipButton && anyColor(elements.get("button"), COLORS)) {
            return true;
        }
        if (!skipLink
                && (anyColor(elements.get("link"), List.of("text"))
                        || anyColor(at(elements.get("link"), ":hover"), List.of("text")))) {
            return true;
        }
        if (!skipHeading) {
            if (anyColor(elements.get("heading"), COLORS)) {
                return true;
            }
            for (String heading : HEADINGS) {
                if (anyColor(elements.get(heading), COLORS)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Whether {@code element.color.<key>} holds a value other than {@code null} for one of {@code keys}. */
    private static boolean anyColor(JsonNode element, List<String> keys) {
        JsonNode color = at(element, "color");
        if (color == null || !color.isObject()) {
            return false;
        }
        for (String key : keys) {
            if (Supports.isSet(color.get(key))) {
                return true;
            }
        }
        return false;
    }

    /** The selector kinds of the element types; any other kind is a heading level ({@code .C hN}). */
    private static final class Selector {
        static final String BUTTON = "button";
        static final String LINK = "link";
        static final String LINK_HOVER = "link:hover";
        static final String HEADING = "heading";

        private Selector() {}

        static String of(String c, String kind) {
            return switch (kind) {
                case BUTTON -> c + " .wp-element-button, " + c + " .wp-block-button__link";
                case LINK -> c + " a:where(:not(.wp-element-button))";
                case LINK_HOVER -> c + " a:where(:not(.wp-element-button)):hover";
                case HEADING -> {
                    StringBuilder all = new StringBuilder();
                    for (String heading : HEADINGS) {
                        all.append(all.isEmpty() ? "" : ", ")
                                .append(c)
                                .append(' ')
                                .append(heading);
                    }
                    yield all.toString();
                }
                default -> c + " " + kind;
            };
        }
    }

    /**
     * Stores one element's styles under the selector of {@code kind} for the class selector {@code c} when the element
     * is not PHP-empty (the selector is built only then); whether it was given to the style engine.
     */
    private static boolean store(RenderScope scope, JsonNode element, String c, String kind) {
        if (Supports.phpEmpty(element)) {
            return false;
        }
        StyleEngine.storeStyles(element, Selector.of(c, kind), scope.styleStores(), STORE);
        return true;
    }

    /** A set {@code className} as PHP's string concatenation writes it. */
    private static String text(JsonNode className) {
        String scalar = PhpText.scalar(className);
        if (scalar != null) {
            return scalar;
        }
        LOG.debug("elements support: a className that is an array is written as \"Array\"");
        return "Array";
    }

    /** {@code node[key]} of an object, else {@code null} (PHP's {@code ??} on a string or list offset). */
    private static JsonNode at(JsonNode node, String key) {
        return node != null && node.isObject() ? node.get(key) : null;
    }
}
