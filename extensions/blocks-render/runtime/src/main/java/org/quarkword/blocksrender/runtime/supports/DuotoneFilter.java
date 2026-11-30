package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.TextNode;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.jboss.logging.Logger;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpstyleengine.StyleEngine;

/**
 * WordPress's {@code WP_Duotone::render_duotone_support}: the duotone filter of a registered block whose type
 * supports {@code filter.duotone}, for static and dynamic blocks alike.
 *
 * <p>The selector is the type's legacy {@code color.__experimentalDuotone} when that is truthy (text scoped under
 * the root selector, anything else the root selector), else its {@code filter.duotone} selector with the root
 * fallback ({@link BlockSelectors}); a selector that is PHP-empty leaves the block alone. The saved
 * {@code style.color.duotone} wins over the duotone the theme's styles give the type ({@link DuotonePresets}); with
 * neither, nothing happens. A text naming a preset of the table (a text that names none counts as the slug
 * {@code ""}) gives {@code wp-duotone-<slug>} with {@code filter:var(--wp--preset--duotone--<slug>)} and marks the
 * preset used; any other text gives {@code wp-duotone-} plus the request's next unique id of the sanitised text and
 * a dash ({@code unset} gives {@code wp-duotone-unset-1}) with the text as the filter; an array of colours (a JSON
 * list or object) gives {@code wp-duotone-} plus the next unique id of the sanitised colours joined by dashes and a
 * dash, the filter {@code url(#<id>)}, and an SVG filter to print. Any other value (a number, a boolean) adds the
 * empty class, which leaves a trailing space after the existing classes as WordPress's {@code add_class(null)}
 * does, and records nothing. The block's rule is recorded in {@link DuotoneState} even when the content has no
 * tag; the class goes on the first tag.
 */
@ApplicationScoped
@Priority(SupportOrder.DUOTONE)
public class DuotoneFilter implements BlockOutputFilter {

    private static final Logger LOG = Logger.getLogger(DuotoneFilter.class);
    private static final List<String> SUPPORT = List.of("filter", "duotone");
    private static final List<String> SELECTOR = List.of("filter", "duotone");
    private static final int MAX_REMEMBERED = 4096;

    private final GlobalSettings settings;
    private final TypeSupports supports = new TypeSupports();
    private final Map<BlockType, Optional<String>> selectors = new ConcurrentHashMap<>();

    @Inject
    public DuotoneFilter(GlobalSettings settings) {
        this.settings = Objects.requireNonNull(settings, "settings");
    }

    @Override
    public String filter(String content, Block parsed, BlockInstance block, RenderScope scope) {
        Optional<BlockType> found = block.type();
        if (found.isEmpty()) {
            return content;
        }
        BlockType type = found.get();
        Optional<String> selector = selector(type);
        if (selector.isEmpty()) {
            return content;
        }
        JsonNode value = at(at(parsed.attribute("style"), "color"), "duotone");
        boolean hasAttribute = Supports.isSet(value);
        DuotonePresets presets = DuotonePresets.of(scope, SettingsSnapshot.of(scope, settings));
        Optional<String> styled = hasAttribute ? Optional.empty() : presets.blockSlug(type);
        if (!hasAttribute && styled.isEmpty()) {
            return content;
        }
        DuotoneState state = DuotoneState.of(scope);
        String id;
        if (!hasAttribute) {
            id = usePreset(styled.get(), presets, state, selector.get());
        } else if (value.isTextual()) {
            String text = value.textValue();
            String slug = DuotonePresets.slug(text);
            if (presets.preset(DuotonePresets.PREFIX + slug).isPresent()) {
                id = usePreset(slug, presets, state, selector.get());
            } else {
                id = DuotonePresets.PREFIX + scope.uniqueId(StyleEngine.sanitizeKey(text + "-"));
                state.addRule(id, selector.get(), text);
            }
        } else if (value.isContainerNode()) {
            List<String> joined = new ArrayList<>(value.size());
            List<String> colors = new ArrayList<>(value.size());
            for (JsonNode color : value) {
                String text = PhpText.scalar(color);
                if (text == null) {
                    // PHP's implode writes an array as "Array"; its SVG step then stops with a type error
                    LOG.debugf("a duotone colour that is an array is left out of the SVG filter: %s", color);
                    joined.add("Array");
                } else {
                    joined.add(text);
                    colors.add(text);
                }
            }
            String slug = scope.uniqueId(StyleEngine.sanitizeKey(String.join("-", joined) + "-"));
            id = DuotonePresets.PREFIX + slug;
            state.addFilter(id, new DuotoneState.Filter(slug, colors));
            state.addRule(id, selector.get(), "url(#" + id + ")");
        } else {
            LOG.debugf("a duotone value that is neither text nor colours adds an empty class: %s", value);
            id = "";
        }
        return Supports.firstTag(content, processor -> processor.addClass(id));
    }

    /**
     * A preset reference: the class {@code wp-duotone-<slug>}; when the table holds that id, the rule
     * {@code filter:var(--wp--preset--duotone--<slug>)} and the preset and its SVG filter marked used. An id the table
     * does not hold (only the theme's styles can name one) records nothing and is logged, as WordPress reports it.
     */
    private static String usePreset(String slug, DuotonePresets presets, DuotoneState state, String selector) {
        String id = DuotonePresets.PREFIX + slug;
        Optional<JsonNode> preset = presets.preset(id);
        if (preset.isEmpty()) {
            LOG.debugf("The duotone id \"%s\" is not registered in theme.json settings", id);
        } else {
            state.addRule(id, selector, "var(--wp--preset--duotone--" + slug + ")");
            state.addPreset(id, preset.get());
            state.addFilter(
                    id,
                    new DuotoneState.Filter(
                            DuotonePresets.rawSlug(preset.get()),
                            DuotonePresets.colors(preset.get().get("colors"))));
        }
        return id;
    }

    /** The duotone selector of {@code type} as text; empty when it has none or it is PHP-empty. */
    Optional<String> selector(BlockType type) {
        Optional<String> known = selectors.get(type);
        if (known != null) {
            return known;
        }
        Optional<String> computed = computeSelector(type);
        if (selectors.size() < MAX_REMEMBERED) {
            selectors.putIfAbsent(type, computed);
        }
        return computed;
    }

    private Optional<String> computeSelector(BlockType type) {
        JsonNode typeSupports = supports.of(Optional.of(type)).orElseThrow();
        if (!Supports.hasSupport(typeSupports, SUPPORT, false)) {
            return Optional.empty();
        }
        JsonNode legacy = at(at(typeSupports, "color"), "__experimentalDuotone");
        JsonNode selector;
        if (Supports.truthy(legacy)) {
            JsonNode root = BlockSelectors.root(type);
            if (legacy.isTextual()) {
                String rootText = PhpText.scalar(root);
                selector = TextNode.valueOf(
                        CustomCssProcessor.scope(rootText == null ? "" : rootText, legacy.textValue()));
            } else {
                selector = root;
            }
        } else {
            selector = BlockSelectors.of(type, SELECTOR, true).orElse(null);
        }
        if (Supports.phpEmpty(selector)) {
            return Optional.empty();
        }
        String text = PhpText.scalar(selector);
        if (text == null) {
            // WordPress splits the selector and stops with a type error on an array
            LOG.debugf("the duotone selector of %s is not text: %s", type.name(), selector);
            return Optional.empty();
        }
        return Optional.of(text);
    }

    private static JsonNode at(JsonNode node, String key) {
        return node != null && node.isObject() ? node.get(key) : null;
    }
}
