package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.lib.wphtml.TagQuery;
import org.quarkword.lib.wphtml.TokenType;
import org.quarkword.lib.wpstyleengine.StyleEngine;

/**
 * {@code core/button}, as WordPress's render callback writes it.
 *
 * <ul>
 *   <li><b>Empty buttons render nothing.</b> The content's tags are read up to the first {@code a} or {@code button}.
 *       Content without any tag comes back as it is. Otherwise the button is empty, and renders {@code ""}, unless a
 *       token other than a comment follows that tag before a tag of the same name: an empty link, a link holding only
 *       comments, and content without a link or button element (the scan reached its end) are all empty.
 *   <li><b>The width.</b> A truthy {@code style.dimensions.width} goes on the first tag with the class
 *       {@code wp-block-button} (none: the content as it is), which gets {@code has-custom-width}. A preset
 *       {@code var:preset|dimension|<slug>} is looked up in the button's own {@code dimensionSizes} setting, by origin
 *       custom, theme, then default (never the top-level presets); the first preset with the slug answers, and its
 *       size stands for the width when it ends in {@code %}. A width ending in {@code %} adds
 *       {@code wp-block-button__width}, for exactly 25, 50, 75 or 100% also {@code wp-block-button__width-<n>}, and the
 *       declaration {@code --wp--block-button--width: <number>} (the number PHP reads, printed as PHP prints a float).
 *       Any other preset gives {@code width: var(--wp--preset--dimension--<slug in kebab case>)}, and any other value
 *       {@code width: <value>}. The declaration and a {@code ;} go before the tag's style, with one space when it has
 *       one.
 *   <li><b>Where QuarkWord differs.</b> WordPress writes a raw width as saved, so a width such as {@code 1px;color:red}
 *       adds a declaration; QuarkWord leaves out the whole width (class and declaration) when the value is not one
 *       declaration that WordPress's safecss keeps as it is. A width saved as a list or an object, or a preset whose
 *       size is one (both a fatal error in WordPress), counts as no width.
 * </ul>
 *
 * Markup saved before the width attribute (the {@code width} attribute and its classes) is left as saved.
 */
@ApplicationScoped
public class ButtonRenderer implements BlockRenderer {

    static final String NAME = "core/button";

    static final String WRAPPER_CLASS = "wp-block-button";

    private static final String PRESET = "var:preset|dimension|";

    private static final List<String> ORIGINS = List.of("custom", "theme", "default");

    private static final Set<String> SIZED = Set.of("25%", "50%", "75%", "100%");

    private final GlobalSettings settings;

    @Inject
    public ButtonRenderer(GlobalSettings settings) {
        this.settings = Objects.requireNonNull(settings, "settings");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        String content = context.content();
        HtmlTagProcessor scan = new HtmlTagProcessor(content);
        String tag = null;
        while (scan.nextTag()) {
            tag = scan.getTag();
            if (tag.equals("A") || tag.equals("BUTTON")) {
                break;
            }
        }
        if (tag == null) {
            return content;
        }
        if (isEmpty(scan, tag)) {
            return "";
        }
        return width(context.attributes())
                .map(width -> withWidth(content, width))
                .orElse(content);
    }

    /** Whether nothing but comments follows the current position before a tag named {@code tag} or the end. */
    private static boolean isEmpty(HtmlTagProcessor scan, String tag) {
        while (scan.nextToken()) {
            if (tag.equals(scan.tokenName())) {
                return true;
            }
            if (scan.tokenType() != TokenType.COMMENT) {
                return false;
            }
        }
        return true;
    }

    /** The saved width as PHP's string, when it is truthy and a scalar; a list or object counts as absent. */
    private static Optional<String> width(JsonNode attributes) {
        JsonNode style = attributes.get("style");
        JsonNode dimensions = style != null && style.isObject() ? style.get("dimensions") : null;
        JsonNode width = dimensions != null && dimensions.isObject() ? dimensions.get("width") : null;
        if (!PhpValues.truthy(width)) {
            return Optional.empty();
        }
        return Optional.ofNullable(PhpValues.scalarString(width));
    }

    private String withWidth(String content, String width) {
        HtmlTagProcessor processor = new HtmlTagProcessor(content);
        if (!processor.nextTag(TagQuery.ofClass(WRAPPER_CLASS))) {
            return content;
        }
        String resolved = width;
        String presetSlug = null;
        if (width.startsWith(PRESET)) {
            presetSlug = width.substring(PRESET.length());
            Optional<Optional<String>> size = presetSize(presetSlug, width);
            if (size.isPresent() && size.get().isEmpty()) {
                return content;
            }
            resolved = size.map(Optional::get).orElse(width);
        }
        String declaration;
        List<String> classes;
        if (resolved.endsWith("%")) {
            double percent = PhpValues.toDouble(resolved.substring(0, resolved.length() - 1));
            declaration = "--wp--block-button--width: " + PhpValues.floatString(percent);
            classes = SIZED.contains(resolved)
                    ? List.of(
                            "has-custom-width",
                            "wp-block-button__width",
                            "wp-block-button__width-" + resolved.substring(0, resolved.length() - 1))
                    : List.of("has-custom-width", "wp-block-button__width");
        } else if (presetSlug != null) {
            declaration = "width: var(--wp--preset--dimension--" + StyleEngine.toKebabCase(presetSlug) + ")";
            classes = List.of("has-custom-width");
        } else {
            Optional<String> single = CssValues.singleDeclaration("width", width);
            if (single.isEmpty()) {
                return content;
            }
            declaration = single.get();
            classes = List.of("has-custom-width");
        }
        classes.forEach(processor::addClass);
        String existing = processor.getAttribute("style");
        boolean keep = existing != null && !existing.isEmpty() && !existing.equals("0");
        processor.setAttribute("style", declaration + ";" + (keep ? " " + existing : ""));
        return processor.getUpdatedHtml();
    }

    /**
     * The size of the first of the button's dimension presets named {@code slug}, by origin custom, theme, then
     * default, as PHP's string: a text as it is, another scalar converted, a missing or null size the saved
     * {@code width}. Empty when no preset has the slug; an empty size when it is a list or an object, which WordPress
     * cannot read as text (a fatal error there; no width here).
     */
    private Optional<Optional<String>> presetSize(String slug, String width) {
        Optional<JsonNode> sizes = settings.setting("blocks", NAME, "dimensions", "dimensionSizes");
        if (sizes.isEmpty() || !sizes.get().isObject()) {
            return Optional.empty();
        }
        for (String origin : ORIGINS) {
            JsonNode presets = sizes.get().get(origin);
            if (presets == null || !presets.isArray()) {
                continue;
            }
            for (JsonNode preset : presets) {
                if (preset.isObject()
                        && preset.path("slug").isTextual()
                        && preset.path("slug").textValue().equals(slug)) {
                    JsonNode size = preset.get("size");
                    if (size == null || size.isNull()) {
                        return Optional.of(Optional.of(width));
                    }
                    return Optional.of(Optional.ofNullable(PhpValues.scalarString(size)));
                }
            }
        }
        return Optional.empty();
    }
}
