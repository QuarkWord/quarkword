package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * WordPress's layout definitions ({@code wp_get_layout_definitions}): the four layout types in order, each with its
 * container class, its display mode, the base rules every container of the type gets and the spacing rules a block
 * gap fills in. A spacing rule's declaration without a value ({@code null}) takes the gap.
 */
final class LayoutDefinitions {

    private LayoutDefinitions() {}

    /** One rule of a definition: a selector suffix after the container class and its declarations in order. */
    record Rule(String selector, Map<String, String> declarations) {}

    /**
     * One layout type.
     *
     * @param key the definition's key ({@code default} is the flow layout)
     * @param displayMode the display the root gives its containers, or {@code null}
     */
    record Definition(
            String key,
            String name,
            String slug,
            String className,
            String displayMode,
            List<Rule> baseStyles,
            List<Rule> spacingStyles) {}

    private static final List<Rule> ALIGNMENTS = List.of(
            rule(" > .alignleft", "float", "left", "margin-inline-start", "0", "margin-inline-end", "2em"),
            rule(" > .alignright", "float", "right", "margin-inline-start", "2em", "margin-inline-end", "0"),
            rule(" > .aligncenter", "margin-left", "auto !important", "margin-right", "auto !important"));

    private static final List<Rule> FLOW_SPACING = List.of(
            rule(" > :first-child", "margin-block-start", "0"),
            rule(" > :last-child", "margin-block-end", "0"),
            rule(" > *", "margin-block-start", null, "margin-block-end", "0"));

    private static final List<Rule> GAP_SPACING = List.of(rule("", "gap", null));

    /** The definitions in WordPress's order. */
    static final List<Definition> ALL = List.of(
            new Definition("default", "default", "flow", "is-layout-flow", null, ALIGNMENTS, FLOW_SPACING),
            new Definition(
                    "constrained",
                    "constrained",
                    "constrained",
                    "is-layout-constrained",
                    null,
                    List.of(
                            ALIGNMENTS.get(0),
                            ALIGNMENTS.get(1),
                            ALIGNMENTS.get(2),
                            rule(
                                    " > :where(:not(.alignleft):not(.alignright):not(.alignfull))",
                                    "max-width",
                                    "var(--wp--style--global--content-size)",
                                    "margin-left",
                                    "auto !important",
                                    "margin-right",
                                    "auto !important"),
                            rule(" > .alignwide", "max-width", "var(--wp--style--global--wide-size)")),
                    FLOW_SPACING),
            new Definition(
                    "flex",
                    "flex",
                    "flex",
                    "is-layout-flex",
                    "flex",
                    List.of(
                            rule("", "flex-wrap", "wrap", "align-items", "center"),
                            rule(" > :is(*, div)", "margin", "0")),
                    GAP_SPACING),
            new Definition(
                    "grid",
                    "grid",
                    "grid",
                    "is-layout-grid",
                    "grid",
                    List.of(rule(" > :is(*, div)", "margin", "0")),
                    GAP_SPACING));

    /** The definitions as WordPress's array holds them, keyed by definition. */
    static JsonNode asJson() {
        ObjectNode out = PhpArrays.NODES.objectNode();
        for (Definition d : ALL) {
            ObjectNode definition = out.putObject(d.key());
            definition.put("name", d.name());
            definition.put("slug", d.slug());
            definition.put("className", d.className());
            if (d.displayMode() != null) {
                definition.put("displayMode", d.displayMode());
            }
            definition.set("baseStyles", rules(d.baseStyles()));
            definition.set("spacingStyles", rules(d.spacingStyles()));
        }
        return out;
    }

    private static ArrayNode rules(List<Rule> rules) {
        ArrayNode out = PhpArrays.NODES.arrayNode();
        for (Rule r : rules) {
            ObjectNode rule = out.addObject();
            rule.put("selector", r.selector());
            ObjectNode declarations = rule.putObject("rules");
            r.declarations().forEach(declarations::put);
        }
        return out;
    }

    private static Rule rule(String selector, String... namesAndValues) {
        Map<String, String> declarations = new LinkedHashMap<>();
        for (int i = 0; i < namesAndValues.length; i += 2) {
            declarations.put(namesAndValues[i], namesAndValues[i + 1]);
        }
        return new Rule(selector, Collections.unmodifiableMap(declarations));
    }
}
