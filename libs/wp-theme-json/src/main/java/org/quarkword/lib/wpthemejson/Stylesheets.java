package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * {@code get_stylesheet}: the setting and style nodes, scoped and with the root selector replaced as the options ask,
 * then the asked types in WordPress's order.
 */
final class Stylesheets {

    private Stylesheets() {}

    static String write(
            ThemeJson document,
            Collection<StylesheetType> types,
            Collection<Origin> origins,
            StylesheetOptions options,
            List<String> warnings) {
        JsonNode tree = document.tree();
        List<StyleNode> styleNodes = new ArrayList<>(
                document.styleNodes(options.includeBlockStyleVariations(), options.excludeBlockNodes()));
        List<StyleNode> settingNodes = new ArrayList<>(document.settingNodes());
        int rootStyle = indexOf(styleNodes, StyleProperties.ROOT_SELECTOR);
        // a settings node takes the root selector only when its selector is body (a block declaring that selector)
        int rootSettings = indexOf(settingNodes, StyleProperties.ROOT_SELECTOR);
        String scope = options.scope();
        if (!phpEmpty(scope)) {
            for (int i = 0; i < settingNodes.size(); i++) {
                StyleNode n = settingNodes.get(i);
                settingNodes.set(i, withSelector(n, scope(scope, n.selector()), n.selectors()));
            }
            for (int i = 0; i < styleNodes.size(); i++) {
                StyleNode n = styleNodes.get(i);
                styleNodes.set(i, withSelector(n, scope(scope, n.selector()), scopeSelectors(scope, n)));
            }
        }
        if (!phpEmpty(options.rootSelector())) {
            if (rootSettings >= 0) {
                StyleNode root = settingNodes.get(rootSettings);
                settingNodes.set(rootSettings, withSelector(root, options.rootSelector(), root.selectors()));
            }
            if (rootStyle >= 0) {
                StyleNode root = styleNodes.get(rootStyle);
                styleNodes.set(rootStyle, withSelector(root, options.rootSelector(), root.selectors()));
            }
        }
        JsonNode given = options.siteSettings();
        JsonNode siteSettings = given == null ? document.settings() : given;
        StringBuilder css = new StringBuilder();
        if (types.contains(StylesheetType.VARIABLES)) {
            css.append(PresetCss.variables(tree, settingNodes, origins, siteSettings, warnings));
        }
        if (types.contains(StylesheetType.STYLES)) {
            if (rootStyle >= 0 && !options.skipRootLayoutStyles()) {
                css.append(LayoutRules.root(tree, styleNodes.get(rootStyle), options));
            }
            for (StyleNode node : styleNodes) {
                css.append(BlockRules.forNode(document, node, options, siteSettings, warnings));
            }
        }
        if (types.contains(StylesheetType.PRESETS)) {
            css.append(PresetCss.classes(tree, settingNodes, origins));
        }
        if (types.contains(StylesheetType.CUSTOM_CSS)) {
            JsonNode custom = PhpArrays.getPath(tree, "styles", "css");
            if (PhpArrays.isSet(custom)) {
                css.append(PhpArrays.toPhpString(custom));
            }
        }
        return css.toString();
    }

    private static int indexOf(List<StyleNode> nodes, String selector) {
        for (int i = 0; i < nodes.size(); i++) {
            if (selector.equals(nodes.get(i).selector())) {
                return i;
            }
        }
        return -1;
    }

    private static String scope(String scope, String selector) {
        return selector == null ? null : Selectors.scope(scope, selector);
    }

    /** {@code scope_style_node_selectors}: each text feature selector and subfeature selector scoped. */
    private static JsonNode scopeSelectors(String scope, StyleNode node) {
        JsonNode selectors = node.selectors();
        if (selectors == null || PhpArrays.isEmpty(selectors) || !selectors.isObject()) {
            return selectors;
        }
        ObjectNode out = (ObjectNode) selectors;
        for (Map.Entry<String, JsonNode> e : out.properties()) {
            JsonNode value = e.getValue();
            if (value.isTextual()) {
                e.setValue(PhpArrays.NODES.textNode(Selectors.scope(scope, value.textValue())));
            } else if (value.isObject()) {
                for (Map.Entry<String, JsonNode> sub : value.properties()) {
                    if (sub.getValue().isTextual()) {
                        sub.setValue(PhpArrays.NODES.textNode(
                                Selectors.scope(scope, sub.getValue().textValue())));
                    }
                }
            }
        }
        return out;
    }

    private static StyleNode withSelector(StyleNode node, String selector, JsonNode selectors) {
        return new StyleNode(node.path(), selector, node.mediaQuery(), node.name(), selectors, node.variations());
    }

    private static boolean phpEmpty(String text) {
        return text == null || text.isEmpty() || text.equals("0");
    }
}
