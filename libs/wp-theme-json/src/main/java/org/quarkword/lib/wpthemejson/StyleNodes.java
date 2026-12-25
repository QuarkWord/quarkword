package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The style nodes ({@code get_style_nodes}) and setting nodes ({@code get_setting_nodes}) of a theme.json tree, in
 * WordPress's order, with their selectors from the block metadata.
 */
final class StyleNodes {

    private StyleNodes() {}

    /** The selector of the root setting node. */
    static final String ROOT_SETTINGS_SELECTOR = ":root";

    /** The pseudo classes an element may style, per element. */
    static final Map<String, List<String>> ELEMENT_PSEUDO = Map.of(
            "link",
            List.of(":link", ":any-link", ":visited", ":hover", ":focus", ":focus-visible", ":active"),
            "button",
            List.of(":link", ":any-link", ":visited", ":hover", ":focus", ":focus-visible", ":active"));

    /** The pseudo classes a block may style, per block type. */
    static final Map<String, List<String>> BLOCK_PSEUDO = Map.of(
            "core/button",
            List.of(":hover", ":focus", ":focus-visible", ":active"),
            "core/navigation-link",
            List.of(":hover", ":focus", ":focus-visible", ":active"));

    /** The custom states a block may style, per block type. */
    static final Map<String, List<String>> BLOCK_STATES = Map.of("core/navigation-link", List.of("-current"));

    /**
     * {@code get_setting_nodes}: the root settings ({@code :root}) and each block's settings with the block's selector
     * and feature selectors, when the tree has settings.
     */
    static List<StyleNode> settingNodes(JsonNode data, ThemeJsonEnvironment environment) {
        List<StyleNode> nodes = new ArrayList<>();
        JsonNode settings = PhpArrays.get(data, "settings");
        if (!PhpArrays.isSet(settings)) {
            return nodes;
        }
        nodes.add(node(List.of("settings"), ROOT_SETTINGS_SELECTOR, null, null, null));
        JsonNode blocks = PhpArrays.get(settings, "blocks");
        if (!PhpArrays.isSet(blocks)) {
            return nodes;
        }
        for (String name : Merge.keys(blocks)) {
            BlockMetadata meta = environment.metadata(name).orElse(null);
            nodes.add(node(
                    List.of("settings", "blocks", name),
                    meta == null ? null : meta.selector(),
                    null,
                    null,
                    meta == null ? null : selectors(meta)));
        }
        return nodes;
    }

    /**
     * {@code get_style_nodes}: the root ({@code body}), the root elements and their pseudo classes, then each block's
     * nodes; without the block nodes when {@code excludeBlockNodes} (core's block-node filter).
     */
    static List<StyleNode> styleNodes(
            JsonNode data,
            ThemeJsonEnvironment environment,
            boolean includeBlockStyleVariations,
            boolean excludeBlockNodes) {
        List<StyleNode> nodes = new ArrayList<>();
        JsonNode styles = PhpArrays.get(data, "styles");
        if (!PhpArrays.isSet(styles)) {
            return nodes;
        }
        nodes.add(node(List.of("styles"), StyleProperties.ROOT_SELECTOR, null, null, null));
        JsonNode elements = PhpArrays.get(styles, "elements");
        if (PhpArrays.isSet(elements)) {
            for (String[] element : BlockMetadata.ELEMENTS) {
                JsonNode node = PhpArrays.get(elements, element[0]);
                if (!PhpArrays.isSet(node)) {
                    continue;
                }
                List<String> path = List.of("styles", "elements", element[0]);
                nodes.add(node(path, element[1], null, null, null));
                for (String pseudo : ELEMENT_PSEUDO.getOrDefault(element[0], List.of())) {
                    if (PhpArrays.isSet(PhpArrays.get(node, pseudo))) {
                        nodes.add(node(path, Selectors.append(element[1], pseudo), null, null, null));
                    }
                }
            }
        }
        JsonNode blocks = PhpArrays.get(styles, "blocks");
        if (!PhpArrays.isSet(blocks) || excludeBlockNodes) {
            return nodes;
        }
        Map<String, String> queries = Viewports.mediaQueries(PhpArrays.getPath(data, "settings", "viewport"));
        for (String name : Merge.keys(blocks)) {
            blockNodes(nodes, name, PhpArrays.get(blocks, name), environment, queries, includeBlockStyleVariations);
        }
        return nodes;
    }

    /** {@code get_block_nodes} for one block type. */
    private static void blockNodes(
            List<StyleNode> nodes,
            String name,
            JsonNode node,
            ThemeJsonEnvironment environment,
            Map<String, String> queries,
            boolean includeVariations) {
        BlockMetadata meta = environment.metadata(name).orElse(null);
        String selector = meta == null ? null : meta.selector();
        JsonNode selectors = meta == null ? null : selectors(meta);
        List<String> path = List.of("styles", "blocks", name);
        List<StyleNode> variations = includeVariations ? variations(node, meta, path) : List.of();
        List<String> viewports = new ArrayList<>();
        for (String viewport : queries.keySet()) {
            if (!viewport.equals("@desktop")) {
                viewports.add(viewport);
            }
        }

        nodes.add(new StyleNode(path, selector, null, name, selectors, variations));
        for (String viewport : viewports) {
            if (PhpArrays.isSet(PhpArrays.get(node, viewport))) {
                nodes.add(new StyleNode(
                        append(path, viewport), selector, queries.get(viewport), name, selectors, variations));
            }
        }
        for (String pseudo : BLOCK_PSEUDO.getOrDefault(name, List.of())) {
            String pseudoSelector = selector == null ? null : Selectors.append(selector, pseudo);
            JsonNode pseudoSelectors = selectors == null ? null : appendToLeaves(selectors, pseudo);
            if (PhpArrays.isSet(PhpArrays.get(node, pseudo))) {
                nodes.add(new StyleNode(append(path, pseudo), pseudoSelector, null, name, pseudoSelectors, variations));
            }
            for (String viewport : viewports) {
                if (PhpArrays.isSet(PhpArrays.getPath(node, viewport, pseudo))) {
                    nodes.add(new StyleNode(
                            append(path, viewport, pseudo),
                            pseudoSelector,
                            queries.get(viewport),
                            name,
                            pseudoSelectors,
                            variations));
                }
            }
        }
        for (String state : BLOCK_STATES.getOrDefault(name, List.of())) {
            JsonNode stateNode = PhpArrays.get(node, state);
            if (!PhpArrays.isSet(stateNode)) {
                continue;
            }
            JsonNode stateSelector = meta == null || meta.states() == null
                    ? PhpArrays.NODES.missingNode()
                    : PhpArrays.get(meta.states(), state);
            String text = stateSelector.isTextual() ? stateSelector.textValue() : null;
            nodes.add(new StyleNode(append(path, state), text, null, name, selectors, variations));
            for (String pseudo : BLOCK_PSEUDO.getOrDefault(name, List.of())) {
                if (PhpArrays.isSet(PhpArrays.get(stateNode, pseudo))) {
                    nodes.add(new StyleNode(
                            append(path, state, pseudo),
                            text == null ? null : Selectors.append(text, pseudo),
                            null,
                            name,
                            selectors,
                            variations));
                }
            }
        }
        Set<String> elementNames = new LinkedHashSet<>(Merge.keys(PhpArrays.get(node, "elements")));
        for (String viewport : viewports) {
            elementNames.addAll(Merge.keys(PhpArrays.getPath(node, viewport, "elements")));
        }
        for (String element : elementNames) {
            String elementSelector = meta == null ? null : meta.elements().get(element);
            if (elementSelector == null) {
                continue;
            }
            List<String> elementPath = append(path, "elements", element);
            if (PhpArrays.isSet(PhpArrays.getPath(node, "elements", element))) {
                nodes.add(node(elementPath, elementSelector, null, null, null));
            }
            for (String viewport : viewports) {
                if (PhpArrays.isSet(PhpArrays.getPath(node, viewport, "elements", element))) {
                    nodes.add(node(
                            append(path, viewport, "elements", element),
                            elementSelector,
                            queries.get(viewport),
                            null,
                            null));
                }
            }
            for (String pseudo : ELEMENT_PSEUDO.getOrDefault(element, List.of())) {
                // the pseudo selector is built only for a pseudo class the tree styles (a selector may be long)
                String pseudoSelector = null;
                if (PhpArrays.isSet(PhpArrays.getPath(node, "elements", element, pseudo))) {
                    pseudoSelector = Selectors.append(elementSelector, pseudo);
                    nodes.add(node(elementPath, pseudoSelector, null, null, null));
                }
                for (String viewport : viewports) {
                    if (PhpArrays.isSet(PhpArrays.getPath(node, viewport, "elements", element, pseudo))) {
                        if (pseudoSelector == null) {
                            pseudoSelector = Selectors.append(elementSelector, pseudo);
                        }
                        nodes.add(node(
                                append(path, viewport, "elements", element),
                                pseudoSelector,
                                queries.get(viewport),
                                null,
                                null));
                    }
                }
            }
        }
    }

    /**
     * The block style variations the tree styles for the block, in the tree's order, each with the block's selector
     * for it ({@code null} for a name the block does not register).
     */
    private static List<StyleNode> variations(JsonNode node, BlockMetadata meta, List<String> path) {
        List<StyleNode> out = new ArrayList<>();
        for (String variation : Merge.keys(PhpArrays.get(node, "variations"))) {
            String selector = meta == null ? null : meta.styleVariations().get(variation);
            out.add(node(append(path, "variations", variation), selector, null, variation, null));
        }
        return out;
    }

    /** The block's feature selectors as WordPress's metadata holds them. */
    private static JsonNode selectors(BlockMetadata meta) {
        ObjectNode out = PhpArrays.NODES.objectNode();
        meta.selectors().forEach(out::set);
        return out;
    }

    /** A copy of the selectors with the pseudo class appended to every text in it. */
    private static JsonNode appendToLeaves(JsonNode selectors, String pseudo) {
        JsonNode copy = PhpArrays.copy(selectors);
        Deque<JsonNode> work = new ArrayDeque<>();
        work.push(copy);
        while (!work.isEmpty()) {
            JsonNode container = work.pop();
            if (!container.isObject()) {
                continue;
            }
            ObjectNode object = (ObjectNode) container;
            for (Map.Entry<String, JsonNode> e : object.properties()) {
                if (e.getValue().isTextual()) {
                    object.put(e.getKey(), Selectors.append(e.getValue().textValue(), pseudo));
                } else if (e.getValue().isContainerNode()) {
                    work.push(e.getValue());
                }
            }
        }
        return copy;
    }

    private static StyleNode node(
            List<String> path, String selector, String mediaQuery, String name, JsonNode selectors) {
        return new StyleNode(path, selector, mediaQuery, name, selectors, List.of());
    }

    private static List<String> append(List<String> path, String... keys) {
        List<String> out = new ArrayList<>(path);
        out.addAll(List.of(keys));
        return out;
    }
}
