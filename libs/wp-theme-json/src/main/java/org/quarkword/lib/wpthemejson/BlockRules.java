package org.quarkword.lib.wpthemejson;

import static org.quarkword.lib.wpthemejson.Selectors.split;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The rules of one style node ({@code get_styles_for_block}): the feature declarations on the block's feature
 * selectors, the node's own declarations (plain on {@code body} and on an element's own selector, else inside
 * {@code :root :where(...)}), the duotone rule, the block's layout rules, the feature rules, the block style
 * variations when asked for, then the custom CSS; a viewport node's media query wraps them all.
 */
final class BlockRules {

    private BlockRules() {}

    /** The elements whose selectors are class names, which keep the {@code :root :where()} wrapper. */
    private static final Set<String> CLASS_ELEMENTS = Set.of("button", "caption");

    /** The paragraph's text indent selector and the one it moves to when every paragraph is indented. */
    private static final String TEXT_INDENT_SELECTOR = ".wp-block-paragraph + .wp-block-paragraph";

    private static final String TEXT_INDENT_ALL_SELECTOR = ".wp-block-paragraph";

    /** The button width selector, where a percentage width leaves room for the block gap. */
    private static final String BUTTON_WIDTH_SELECTOR = ".wp-block-button";

    private static final String DIMENSION_PRESET = "var(--wp--preset--dimension--";

    /** The block whose dimension presets the button width reads. */
    private static final String BUTTON_BLOCK = "core/button";

    /**
     * The rules of the node; {@code ""} for a node without a selector.
     *
     * @param siteSettings the site's settings, which feature declarations and font sizes read
     * @param warnings receives WordPress's notices
     */
    static String forNode(
            ThemeJson document,
            StyleNode node,
            StylesheetOptions options,
            JsonNode siteSettings,
            List<String> warnings) {
        String selector = node.selector();
        if (selector == null) {
            return "";
        }
        JsonNode tree = document.tree();
        ThemeJsonEnvironment environment = document.environment();
        JsonNode found = PhpArrays.getPath(tree, node.path().toArray(String[]::new));
        ObjectNode data = PhpArrays.isArray(found) ? PhpArrays.asObject(found) : PhpArrays.NODES.objectNode();
        JsonNode settingsFound = PhpArrays.get(tree, "settings");
        JsonNode settings = PhpArrays.isArray(settingsFound) ? settingsFound : PhpArrays.NODES.objectNode();
        boolean useRootPadding = LayoutRules.useRootPadding(tree);
        boolean root = StyleProperties.ROOT_SELECTOR.equals(selector);
        String name = node.name();
        JsonNode selectors = node.selectors();

        Map<String, List<Rulesets.Declaration>> features =
                featureDeclarations(selectors, data, name, tree, siteSettings, warnings);

        StringBuilder variationCss = new StringBuilder();
        StringBuilder elementPseudoCss = new StringBuilder();
        // a viewport node lists its block's variations, which print only with the block's own node
        for (StyleNode variation : node.mediaQuery() == null ? node.variations() : List.<StyleNode>of()) {
            variation(document, node, variation, options, siteSettings, warnings, variationCss, elementPseudoCss);
        }
        // the pseudo classes of the variations' viewport elements follow every variation
        variationCss.append(elementPseudoCss);

        String element = null;
        if (node.path().contains("elements")) {
            element = node.path().get(node.path().size() - 1);
        }
        String pseudo = null;
        List<String> allowed = element == null ? List.of() : StyleNodes.ELEMENT_PSEUDO.getOrDefault(element, List.of());
        for (String candidate : allowed) {
            if (containsPseudo(selector, candidate)) {
                pseudo = candidate;
                break;
            }
        }
        JsonNode styles = pseudo != null && PhpArrays.isSet(PhpArrays.get(data, pseudo)) ? data.get(pseudo) : data;
        List<Rulesets.Declaration> declarations = StyleProperties.compute(
                styles, settings, StyleProperties.PROPERTIES, tree, selector, useRootPadding, siteSettings, warnings);

        StringBuilder css = new StringBuilder();
        List<Rulesets.Declaration> duotone = new ArrayList<>();
        List<Rulesets.Declaration> general = new ArrayList<>();
        boolean rootMinHeight = false;
        for (Rulesets.Declaration d : declarations) {
            if (d.name().equals("filter")) {
                if (!(d.value().isTextual() && d.value().textValue().equals("unset"))) {
                    duotone.add(d);
                }
            } else {
                general.add(d);
            }
            if (root && (d.name().equals("background-image") || d.name().equals("background"))) {
                rootMinHeight = true;
            }
        }
        if (rootMinHeight) {
            css.append(Rulesets.toRuleset(
                    "html",
                    List.of(Rulesets.Declaration.of(
                            "min-height", "calc(100% - var(--wp-admin--admin-bar--height, 0px))"))));
        }
        if (selector.equals(".wp-block-separator")) {
            general = separator(general);
        }
        boolean elementOnly = root
                || (element != null && !CLASS_ELEMENTS.contains(element) && selector.equals(elementSelector(element)));
        css.append(Rulesets.toRuleset(elementOnly ? selector : ":root :where(" + selector + ")", general));
        String duotoneSelector = duotoneSelector(node, environment);
        if (duotoneSelector != null && !duotone.isEmpty()) {
            css.append(Rulesets.toRuleset(duotoneSelector, duotone));
        }
        if (!root && name != null && !name.isEmpty() && !name.equals("0")) {
            BlockTypeData blockType = environment.blockType(name).orElse(null);
            css.append(LayoutRules.layout(tree, node, blockType, options));
        }
        features.forEach((featureSelector, list) ->
                css.append(Rulesets.toRuleset(":root :where(" + featureSelector + ")", list)));
        css.append(variationCss);
        JsonNode custom = PhpArrays.get(data, "css");
        if (PhpArrays.isSet(custom) && !root) {
            css.append(customCss(custom, PresetCss.featureSelector(selectors, "css", selector)));
        }
        if (node.mediaQuery() != null && !css.isEmpty()) {
            return node.mediaQuery() + "{" + css + "}";
        }
        return css.toString();
    }

    /**
     * The rules of one block style variation of a block node: its feature rules on the variation's feature selectors,
     * its own declarations, its layout rules (when it sets a block gap) and its custom CSS; then per viewport (in media
     * query order), each in its own media query: the feature rules, the declarations, the custom CSS, the layout rules
     * and the elements with their custom CSS; then the block's pseudo classes, of the variation and of each viewport.
     * The pseudo classes of the viewports' elements go to {@code elementPseudoOut}, which prints after every
     * variation. The variation's duotone filter stays with its declarations.
     */
    private static void variation(
            ThemeJson document,
            StyleNode node,
            StyleNode variation,
            StylesheetOptions options,
            JsonNode siteSettings,
            List<String> warnings,
            StringBuilder out,
            StringBuilder elementPseudoOut) {
        JsonNode tree = document.tree();
        ThemeJsonEnvironment environment = document.environment();
        String blockName = node.name();
        JsonNode selectors = node.selectors();
        String selector = variation.selector() == null ? "" : variation.selector();
        String name = variation.name() == null ? "" : variation.name();
        BlockMetadata meta =
                blockName == null ? null : environment.metadata(blockName).orElse(null);
        BlockTypeData blockType =
                blockName == null ? null : environment.blockType(blockName).orElse(null);
        String layoutSelector = selector + (meta == null ? "" : meta.selector());
        List<String> path = variation.path();
        JsonNode found = PhpArrays.getPath(tree, path.toArray(String[]::new));
        ObjectNode data = PhpArrays.isArray(found) ? PhpArrays.asObject(found) : PhpArrays.NODES.objectNode();

        Map<String, List<Rulesets.Declaration>> rules = new LinkedHashMap<>();
        featureDeclarations(selectors, data, blockName, tree, siteSettings, warnings)
                .forEach((key, list) -> rules.put(variationFeatureSelector(name, key), list));
        rules.put(selector, declarations(data, tree, siteSettings, warnings));
        rules.forEach((key, list) -> out.append(Rulesets.toRuleset(":root :where(" + key + ")", list)));
        out.append(variationLayout(tree, path, layoutSelector, blockName, blockType, options));
        JsonNode css = PhpArrays.get(data, "css");
        if (PhpArrays.isSet(css)) {
            out.append(customCss(css, selector));
        }

        Map<String, String> queries = Viewports.mediaQueries(PhpArrays.getPath(tree, "settings", "viewport"));
        List<String> viewports = new ArrayList<>();
        for (String viewport : queries.keySet()) {
            if (!viewport.equals("@desktop") && PhpArrays.isArray(PhpArrays.get(data, viewport))) {
                viewports.add(viewport);
            }
        }
        for (String viewport : viewports) {
            String query = queries.get(viewport);
            List<String> viewportPath = new ArrayList<>(path);
            viewportPath.add(viewport);
            ObjectNode viewportData = PhpArrays.asObject(data.get(viewport));
            featureDeclarations(selectors, viewportData, blockName, tree, siteSettings, warnings)
                    .forEach((key, list) -> wrap(
                            out,
                            query,
                            Rulesets.toRuleset(":root :where(" + variationFeatureSelector(name, key) + ")", list)));
            List<Rulesets.Declaration> own = declarations(viewportData, tree, siteSettings, warnings);
            if (!own.isEmpty()) {
                wrap(out, query, Rulesets.toRuleset(":root :where(" + selector + ")", own));
            }
            JsonNode viewportCss = PhpArrays.get(viewportData, "css");
            if (PhpArrays.isSet(viewportCss)) {
                wrap(out, query, customCss(viewportCss, selector));
            }
            String layout = variationLayout(tree, viewportPath, layoutSelector, blockName, blockType, options);
            if (!layout.isEmpty()) {
                wrap(out, query, layout);
            }
            JsonNode elements = PhpArrays.get(viewportData, "elements");
            for (String element : Merge.keys(elements)) {
                String elementSelector = meta == null ? null : meta.elements().get(element);
                JsonNode elementData = PhpArrays.get(elements, element);
                if (elementSelector == null || !PhpArrays.isArray(elementData)) {
                    continue;
                }
                String scoped = Selectors.variation(name, elementSelector);
                List<Rulesets.Declaration> list = declarations(elementData, tree, siteSettings, warnings);
                if (!list.isEmpty()) {
                    wrap(out, query, Rulesets.toRuleset(":root :where(" + scoped + ")", list));
                }
                JsonNode elementCss = PhpArrays.get(elementData, "css");
                if (PhpArrays.isSet(elementCss)) {
                    wrap(out, query, customCss(elementCss, scoped));
                }
            }
        }

        List<String> pseudos =
                blockName == null ? List.of() : StyleNodes.BLOCK_PSEUDO.getOrDefault(blockName, List.of());
        for (String pseudo : pseudos) {
            pseudo(out, null, data, pseudo, selectors, selector, name, blockName, tree, siteSettings, warnings);
        }
        for (String viewport : viewports) {
            String query = queries.get(viewport);
            ObjectNode viewportData = PhpArrays.asObject(data.get(viewport));
            for (String pseudo : pseudos) {
                pseudo(
                        out,
                        query,
                        viewportData,
                        pseudo,
                        selectors,
                        selector,
                        name,
                        blockName,
                        tree,
                        siteSettings,
                        warnings);
            }
            JsonNode elements = PhpArrays.get(viewportData, "elements");
            for (String element : Merge.keys(elements)) {
                String elementSelector = meta == null ? null : meta.elements().get(element);
                JsonNode elementData = PhpArrays.get(elements, element);
                if (elementSelector == null || !PhpArrays.isArray(elementData)) {
                    continue;
                }
                String scoped = Selectors.variation(name, elementSelector);
                for (String pseudo : StyleNodes.ELEMENT_PSEUDO.getOrDefault(element, List.of())) {
                    JsonNode pseudoData = PhpArrays.get(elementData, pseudo);
                    if (!PhpArrays.isArray(pseudoData)) {
                        continue;
                    }
                    List<Rulesets.Declaration> pseudoList = declarations(pseudoData, tree, siteSettings, warnings);
                    if (!pseudoList.isEmpty()) {
                        wrap(
                                elementPseudoOut,
                                query,
                                Rulesets.toRuleset(
                                        ":root :where(" + Selectors.append(scoped, pseudo) + ")", pseudoList));
                    }
                }
            }
        }
    }

    /** One pseudo class of a variation (or of one of its viewports, wrapped in its media query). */
    private static void pseudo(
            StringBuilder out,
            String query,
            ObjectNode data,
            String pseudo,
            JsonNode selectors,
            String selector,
            String name,
            String blockName,
            JsonNode tree,
            JsonNode siteSettings,
            List<String> warnings) {
        JsonNode found = PhpArrays.get(data, pseudo);
        if (!PhpArrays.isArray(found)) {
            return;
        }
        ObjectNode pseudoData = PhpArrays.asObject(found);
        featureDeclarations(selectors, pseudoData, blockName, tree, siteSettings, warnings)
                .forEach((key, list) -> {
                    String rule = Rulesets.toRuleset(
                            ":root :where(" + Selectors.append(variationFeatureSelector(name, key), pseudo) + ")",
                            list);
                    if (query == null) {
                        out.append(rule);
                    } else {
                        wrap(out, query, rule);
                    }
                });
        List<Rulesets.Declaration> own = declarations(pseudoData, tree, siteSettings, warnings);
        if (!own.isEmpty()) {
            String rule = Rulesets.toRuleset(":root :where(" + Selectors.append(selector, pseudo) + ")", own);
            if (query == null) {
                out.append(rule);
            } else {
                wrap(out, query, rule);
            }
        }
    }

    private static void wrap(StringBuilder out, String query, String css) {
        out.append(query).append('{').append(css).append('}');
    }

    private static List<Rulesets.Declaration> declarations(
            JsonNode data, JsonNode tree, JsonNode siteSettings, List<String> warnings) {
        JsonNode settingsFound = PhpArrays.get(tree, "settings");
        JsonNode settings = PhpArrays.isArray(settingsFound) ? settingsFound : PhpArrays.NODES.objectNode();
        return StyleProperties.compute(
                data, settings, StyleProperties.PROPERTIES, tree, null, false, siteSettings, warnings);
    }

    /**
     * The layout rules of a variation (or one of its viewports) that sets {@code spacing.blockGap}: the block's layout
     * rules on the variation selector followed by the block's own selector.
     */
    private static String variationLayout(
            JsonNode tree,
            List<String> path,
            String layoutSelector,
            String blockName,
            BlockTypeData blockType,
            StylesheetOptions options) {
        JsonNode data = PhpArrays.getPath(tree, path.toArray(String[]::new));
        if (blockName == null || !PhpArrays.isSet(PhpArrays.getPath(data, "spacing", "blockGap"))) {
            return "";
        }
        StyleNode layoutNode = new StyleNode(path, layoutSelector, null, blockName, null, List.of());
        return LayoutRules.layout(tree, layoutNode, blockType, options);
    }

    /**
     * {@code get_block_style_variation_feature_selector}: each selector of the list loses a leading
     * {@code .is-style-<name> }, then the variation's class follows the first compound selector of each.
     */
    static String variationFeatureSelector(String name, String selector) {
        String prefix = ".is-style-" + name + " ";
        StringBuilder stripped = new StringBuilder();
        for (String part : split(selector)) {
            if (!stripped.isEmpty()) {
                stripped.append(", ");
            }
            stripped.append(part.startsWith(prefix) ? part.substring(prefix.length()) : part);
        }
        return Selectors.variation(name, stripped.toString());
    }

    /** The duotone selector a block node carries (not its viewport nodes), or {@code null}. */
    private static String duotoneSelector(StyleNode node, ThemeJsonEnvironment environment) {
        if (node.name() == null || node.mediaQuery() != null) {
            return null;
        }
        return environment.metadata(node.name()).map(BlockMetadata::duotone).orElse(null);
    }

    /** The custom CSS of a {@code css} value PHP can read as text; nothing for an array (PHP stops there). */
    private static String customCss(JsonNode css, String selector) {
        if (PhpArrays.isArray(css)) {
            return "";
        }
        return CustomCss.process(PhpArrays.toPhpString(css), selector);
    }

    /** The selector of a root element, or {@code null}. */
    private static String elementSelector(String element) {
        for (String[] e : BlockMetadata.ELEMENTS) {
            if (e[0].equals(element)) {
                return e[1];
            }
        }
        return null;
    }

    /** Whether the selector holds the pseudo class where no hyphen follows it. */
    private static boolean containsPseudo(String selector, String pseudo) {
        int from = 0;
        while (true) {
            int at = selector.indexOf(pseudo, from);
            if (at < 0) {
                return false;
            }
            int after = at + pseudo.length();
            if (after >= selector.length() || selector.charAt(after) != '-') {
                return true;
            }
            from = at + 1;
        }
    }

    /**
     * {@code get_feature_declarations_for_node}: for each feature the block has a selector for (not {@code root} or
     * {@code css}) and the node styles, the subfeatures with their own selectors, then the rest of the feature when
     * the feature has a text or {@code root} selector; each part's declarations go to its selector (merged in order
     * when selectors repeat) and leave the node. Font sizes read the document's settings over the site's;
     * {@code ref} values are looked up in the document.
     */
    static Map<String, List<Rulesets.Declaration>> featureDeclarations(
            JsonNode selectors,
            ObjectNode data,
            String blockName,
            JsonNode tree,
            JsonNode siteSettings,
            List<String> warnings) {
        Map<String, List<Rulesets.Declaration>> out = new LinkedHashMap<>();
        JsonNode settingsFound = PhpArrays.get(tree, "settings");
        JsonNode settings = PhpArrays.isArray(settingsFound) ? settingsFound : PhpArrays.NODES.objectNode();
        if (selectors == null || !PhpArrays.isArray(selectors)) {
            return out;
        }
        for (Map.Entry<String, JsonNode> entry : PhpArrays.asObject(selectors).properties()) {
            String feature = entry.getKey();
            JsonNode featureSelectors = entry.getValue();
            if (feature.equals("root") || feature.equals("css") || PhpArrays.isEmpty(PhpArrays.get(data, feature))) {
                continue;
            }
            if (PhpArrays.isArray(featureSelectors)) {
                for (Map.Entry<String, JsonNode> sub :
                        PhpArrays.asObject(featureSelectors).properties()) {
                    String subfeature = sub.getKey();
                    JsonNode featureData = PhpArrays.get(data, feature);
                    JsonNode value = PhpArrays.get(featureData, subfeature);
                    if (subfeature.equals("root") || PhpArrays.isEmpty(value)) {
                        continue;
                    }
                    String key = selectorKey(sub.getValue());
                    if (key == null) {
                        continue;
                    }
                    if (blockName != null
                            && blockName.equals("core/paragraph")
                            && key.equals(TEXT_INDENT_SELECTOR)
                            && textIndentAll(settings)) {
                        key = TEXT_INDENT_ALL_SELECTOR;
                    }
                    ObjectNode subNode = PhpArrays.NODES.objectNode();
                    subNode.putObject(feature).set(subfeature, value);
                    add(out, key, compute(subNode, settings, tree, warnings, siteSettings));
                    ObjectNode rest = PhpArrays.asObject(featureData);
                    rest.remove(subfeature);
                    data.set(feature, rest);
                }
            }
            JsonNode rootSelector = PhpArrays.get(featureSelectors, "root");
            String key = featureSelectors.isTextual()
                    ? featureSelectors.textValue()
                    : PhpArrays.isSet(rootSelector) && !PhpArrays.isEmpty(rootSelector)
                            ? selectorKey(rootSelector)
                            : null;
            if (key != null) {
                ObjectNode featureNode = PhpArrays.NODES.objectNode();
                featureNode.set(feature, PhpArrays.get(data, feature));
                add(out, key, compute(featureNode, settings, tree, warnings, siteSettings));
                data.remove(feature);
            }
        }
        List<Rulesets.Declaration> button = out.get(BUTTON_WIDTH_SELECTOR);
        if (button != null) {
            out.put(BUTTON_WIDTH_SELECTOR, buttonWidth(button, settings));
        }
        return out;
    }

    private static List<Rulesets.Declaration> compute(
            ObjectNode node, JsonNode settings, JsonNode tree, List<String> warnings, JsonNode siteSettings) {
        return StyleProperties.compute(
                node, settings, StyleProperties.PROPERTIES, tree, null, false, siteSettings, warnings);
    }

    private static void add(
            Map<String, List<Rulesets.Declaration>> out, String key, List<Rulesets.Declaration> declarations) {
        out.computeIfAbsent(key, k -> new ArrayList<>()).addAll(declarations);
    }

    /**
     * A selector as a PHP array key: text as it is, an integer as its digits, a float cut to its integer part (beyond
     * 64 bits wrapped modulo 2^64 as a signed value, not finite as {@code 0}), a boolean as {@code 1} or {@code 0};
     * {@code null} for an array (PHP stops there).
     */
    private static String selectorKey(JsonNode selector) {
        if (PhpArrays.isArray(selector)) {
            return null;
        }
        if (selector.isBoolean()) {
            return selector.booleanValue() ? "1" : "0";
        }
        if (selector.isNumber() && !(selector.isIntegralNumber() && selector.canConvertToLong())) {
            double value = selector.doubleValue();
            if (!Double.isFinite(value)) {
                return "0";
            }
            return PhpText.number(new java.math.BigDecimal(value).toBigInteger().longValue());
        }
        return PhpArrays.toPhpString(selector);
    }

    /** Whether the paragraph's text indent setting (the block's, else the root's) is {@code all}. */
    private static boolean textIndentAll(JsonNode settings) {
        JsonNode value = PhpArrays.getPath(settings, "blocks", "core/paragraph", "typography", "textIndent");
        if (!PhpArrays.isSet(value)) {
            value = PhpArrays.getPath(settings, "typography", "textIndent");
        }
        return value.isTextual() && value.textValue().equals("all");
    }

    /**
     * A percentage button width (given, or the first dimension preset of the document with its slug holding one) as a
     * width that leaves room for the block gap:
     * {@code calc(<n> * 1% - (var(--wp--style--block-gap, 0.5em) * (1 - <n> / 100)))}.
     */
    private static List<Rulesets.Declaration> buttonWidth(List<Rulesets.Declaration> declarations, JsonNode settings) {
        List<Rulesets.Declaration> out = new ArrayList<>();
        for (Rulesets.Declaration d : declarations) {
            if (!d.name().equals("width") || !d.value().isTextual()) {
                out.add(d);
                continue;
            }
            String value = d.value().textValue();
            if (value.startsWith(DIMENSION_PRESET) && value.endsWith(")")) {
                String slug = value.substring(DIMENSION_PRESET.length(), value.length() - 1);
                String preset = dimensionPreset(settings, slug);
                if (preset != null) {
                    value = preset;
                }
            }
            if (value.endsWith("%")) {
                String n = PhpText.number(SpacingSizes.leadingNumber(value));
                out.add(Rulesets.Declaration.of(
                        "width",
                        "calc(" + n + " * 1% - (var(--wp--style--block-gap, 0.5em) * (1 - " + n + " / 100)))"));
            } else {
                out.add(d);
            }
        }
        return out;
    }

    /**
     * The size of the first dimension preset with the slug, in the button block's presets joined with the root's by
     * origin (the button's list of an origin hides the root's), whatever block the rule is for; {@code null} when no
     * preset has the slug or the first one's size is not text.
     */
    private static String dimensionPreset(JsonNode settings, String slug) {
        Map<String, JsonNode> byOrigin = new LinkedHashMap<>();
        JsonNode button = PhpArrays.getPath(settings, "blocks", BUTTON_BLOCK, "dimensions", "dimensionSizes");
        JsonNode root = PhpArrays.getPath(settings, "dimensions", "dimensionSizes");
        for (String key : Merge.keys(button)) {
            byOrigin.put(key, PhpArrays.get(button, key));
        }
        for (String key : Merge.keys(root)) {
            byOrigin.putIfAbsent(key, PhpArrays.get(root, key));
        }
        for (JsonNode presets : byOrigin.values()) {
            for (JsonNode preset : PhpArrays.values(presets)) {
                JsonNode presetSlug = PhpArrays.get(preset, "slug");
                if (presetSlug.isTextual() && presetSlug.textValue().equals(slug)) {
                    JsonNode size = PhpArrays.get(preset, "size");
                    return size.isTextual() ? size.textValue() : null;
                }
            }
        }
        return null;
    }

    /**
     * {@code update_separator_declarations}: a separator with a background colour and neither a text nor a border
     * colour also gets the background colour as its text colour.
     */
    private static List<Rulesets.Declaration> separator(List<Rulesets.Declaration> declarations) {
        JsonNode background = null;
        boolean border = false;
        boolean text = false;
        for (Rulesets.Declaration d : declarations) {
            if (d.name().equals("background-color")
                    && (background == null || PhpArrays.isEmpty(background))
                    && PhpArrays.isSet(d.value())) {
                background = d.value();
            } else if (d.name().equals("border-color")) {
                border = true;
            } else if (d.name().equals("color")) {
                text = true;
            }
        }
        if (background == null || PhpArrays.isEmpty(background) || border || text) {
            return declarations;
        }
        List<Rulesets.Declaration> out = new ArrayList<>(declarations);
        out.add(new Rulesets.Declaration("color", background));
        return out;
    }
}
