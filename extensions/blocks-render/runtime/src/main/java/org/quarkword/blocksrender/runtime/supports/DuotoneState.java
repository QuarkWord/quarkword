package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.quarkword.blocksrender.AssetCollector;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.lib.wpstyleengine.CssRuleEntry;
import org.quarkword.lib.wpstyleengine.StyleEngine;
import org.quarkword.lib.wpstyleengine.StyleStores;
import org.quarkword.lib.wpstyleengine.StylesheetOptions;

/**
 * What the duotone support collects during one request, as WordPress keeps it in statics: the block rules (one
 * {@code filter} declaration per duotone block, in render order, duplicates kept), the SVG filters to print (id to
 * slug and colours, first use first) and the presets used (id to preset, first use first). One instance per
 * {@link RenderScope}, so a second post rendered in the same request adds to the first one's.
 *
 * <p>The page renderer prints them as WordPress's hooks do: {@link #storeBlockRules} (the rules into the
 * {@code block-supports} store, where a block theme's head prints them after the other stored rules),
 * {@link #presetsCss} (the {@code :root} custom properties WordPress appends to the {@code global-styles} inline
 * style) and {@link #footerAssets} (the SVG filters at the end of the body and, for a theme without a theme.json, the
 * inline-only style {@code core-block-supports-duotone} with the custom properties and the rules).
 */
public final class DuotoneState {

    /** The inline-only style handle of a theme without a theme.json. */
    public static final String HANDLE = "core-block-supports-duotone";

    /** An SVG filter to print: the slug and the colours of a preset or of a block's colour list. */
    public record Filter(String slug, List<String> colors) {
        public Filter {
            Objects.requireNonNull(slug, "slug");
            colors = List.copyOf(colors);
        }
    }

    private final List<CssRuleEntry> rules = new ArrayList<>();
    private final Map<String, Filter> filters = new LinkedHashMap<>();
    private final Map<String, JsonNode> presets = new LinkedHashMap<>();

    private DuotoneState() {}

    /** The scope's state, created on the first call. */
    public static DuotoneState of(RenderScope scope) {
        Objects.requireNonNull(scope, "scope");
        return scope.slot(DuotoneState.class, DuotoneState::new);
    }

    /**
     * Records the rule of a duotone block: the selector split at every comma, each part trimmed and prefixed with
     * {@code .<id>} without a space, joined by {@code ", "}, with the declaration {@code filter: <value>}.
     */
    void addRule(String id, String selector, String value) {
        StringBuilder scoped = new StringBuilder();
        int from = 0;
        while (true) {
            int comma = selector.indexOf(',', from);
            String part =
                    CustomCssProcessor.phpTrim(comma < 0 ? selector.substring(from) : selector.substring(from, comma));
            if (!scoped.isEmpty()) {
                scoped.append(", ");
            }
            scoped.append('.').append(id).append(part);
            if (comma < 0) {
                break;
            }
            from = comma + 1;
        }
        Map<String, String> declarations = new LinkedHashMap<>();
        declarations.put("filter", value);
        rules.add(CssRuleEntry.of(scoped.toString(), declarations));
    }

    /** Records an SVG filter; an id seen before keeps its place and takes the new data. */
    void addFilter(String id, Filter filter) {
        filters.put(id, filter);
    }

    /** Records a used preset; an id seen before keeps its place. */
    void addPreset(String id, JsonNode preset) {
        presets.put(id, preset);
    }

    /** The block rules, in render order. */
    public List<CssRuleEntry> rules() {
        return Collections.unmodifiableList(rules);
    }

    /** The SVG filters, first use first. */
    public Map<String, Filter> filters() {
        return Collections.unmodifiableMap(filters);
    }

    /** The used presets, first use first. */
    public Map<String, JsonNode> presets() {
        return Collections.unmodifiableMap(presets);
    }

    /**
     * The block rules as one stylesheet (rules of one selector merged, as the style engine merges them), prettified
     * when {@code prettify}; "" when there are none.
     */
    public String rulesCss(boolean prettify) {
        if (rules.isEmpty()) {
            return "";
        }
        return StyleEngine.stylesheetFromCssRules(
                rules, StylesheetOptions.defaults().withPrettify(prettify));
    }

    /** The used presets' {@code :root{--wp--preset--duotone--<slug>:<value>;...}}; "" when none were used. */
    public String presetsCss() {
        return DuotonePresets.rootCss(presets);
    }

    /** Every SVG filter's markup, first use first, unminified when {@code scriptDebug}; "" when there are none. */
    public String svgMarkup(boolean scriptDebug) {
        StringBuilder out = new StringBuilder(filters.size() * (DuotoneSvg.MINIFIED_LENGTH + 64));
        filters.forEach((id, filter) -> DuotoneSvg.appendTo(out, id, filter.colors(), scriptDebug));
        return out.toString();
    }

    /** WordPress's {@code output_block_styles}: the block rules into the {@code block-supports} store, if any. */
    public void storeBlockRules(StyleStores stores) {
        Objects.requireNonNull(stores, "stores");
        if (rules.isEmpty()) {
            return;
        }
        StyleEngine.stylesheetFromCssRules(
                rules,
                StylesheetOptions.defaults()
                        .withContext(stores, "block-supports")
                        .withPrettify(false));
    }

    /**
     * WordPress's {@code output_footer_assets}: each SVG filter as footer markup, first use first; then, for a theme
     * without a theme.json, the inline CSS of {@link #HANDLE} (the used presets' custom properties, then the rules'
     * stylesheet, prettified when {@code scriptDebug}; an empty part is not added) and the handle enqueued.
     */
    public void footerAssets(AssetCollector assets, boolean themeHasThemeJson, boolean scriptDebug) {
        Objects.requireNonNull(assets, "assets");
        filters.forEach((id, filter) -> assets.addFooterMarkup(DuotoneSvg.markup(id, filter.colors(), scriptDebug)));
        if (themeHasThemeJson) {
            return;
        }
        String root = presetsCss();
        String css = rulesCss(scriptDebug);
        if (root.isEmpty() && css.isEmpty()) {
            return;
        }
        if (!root.isEmpty()) {
            assets.addInlineStyle(HANDLE, root);
        }
        if (!css.isEmpty()) {
            assets.addInlineStyle(HANDLE, css);
        }
        assets.enqueueStyle(HANDLE);
    }
}
