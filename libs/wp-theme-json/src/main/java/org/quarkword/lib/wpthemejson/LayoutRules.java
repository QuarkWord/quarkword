package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.quarkword.lib.wpkses.Kses;

/**
 * The layout part of the global stylesheet: the root layout rules ({@code get_root_layout_rules}) and the layout rules
 * of the root and of each block that supports a layout ({@code get_layout_styles}). The root rules are written in
 * their own spacing style, with spaces inside the braces; the layout rules as {@code to_ruleset} writes them.
 */
final class LayoutRules {

    private LayoutRules() {}

    /** The selector the root layout variables are declared on. */
    static final String ROOT_PROPERTIES_SELECTOR = ":root";

    private static final Kses KSES = Kses.wordPress();

    /**
     * {@code is_safe_css_declaration}: whether {@code safecss_filter_attr} keeps anything of
     * {@code "<property>: <value>"} once escaped for HTML (it keeps a value whose first part is safe).
     */
    static boolean isSafeDeclaration(String property, String value) {
        return !Kses.escAttr(KSES.safeCss(property + ": " + value)).isEmpty();
    }

    /**
     * {@code get_root_layout_rules}: the content and wide size variables (a size failing the check is
     * {@code initial}), the body margin reset, the root padding rules when {@code useRootPaddingAwareAlignments} is
     * {@code true}, the root alignment rules (not with {@code baseLayoutStyles}), the root block gap rules when the
     * settings set {@code spacing.blockGap} (the root's gap printed as it is), then the root's layout rules.
     */
    static String root(JsonNode tree, StyleNode root, StylesheetOptions options) {
        StringBuilder css = new StringBuilder();
        JsonNode settings = PhpArrays.get(tree, "settings");
        JsonNode contentSize = PhpArrays.getPath(settings, "layout", "contentSize");
        JsonNode wideSize = PhpArrays.getPath(settings, "layout", "wideSize");
        if (PhpArrays.isSet(contentSize) || PhpArrays.isSet(wideSize)) {
            String content = PhpArrays.toPhpString(PhpArrays.isSet(contentSize) ? contentSize : wideSize);
            String wide = PhpArrays.toPhpString(PhpArrays.isSet(wideSize) ? wideSize : contentSize);
            css.append(ROOT_PROPERTIES_SELECTOR)
                    .append(" { --wp--style--global--content-size: ")
                    .append(isSafeDeclaration("max-width", content) ? content : "initial")
                    .append(";--wp--style--global--wide-size: ")
                    .append(isSafeDeclaration("max-width", wide) ? wide : "initial")
                    .append("; }");
        }
        css.append(":where(body) { margin: 0; }");
        if (useRootPadding(tree)) {
            css.append(".wp-site-blocks { padding-top: var(--wp--style--root--padding-top);"
                    + " padding-bottom: var(--wp--style--root--padding-bottom); }");
            css.append(".has-global-padding { padding-right: var(--wp--style--root--padding-right);"
                    + " padding-left: var(--wp--style--root--padding-left); }");
            css.append(".has-global-padding > .alignfull { margin-right: calc(var(--wp--style--root--padding-right)"
                    + " * -1); margin-left: calc(var(--wp--style--root--padding-left) * -1); }");
            css.append(".has-global-padding :where(:not(.alignfull.is-layout-flow) > .has-global-padding"
                    + ":not(.wp-block-block, .alignfull)) { padding-right: 0; padding-left: 0; }");
            css.append(".has-global-padding :where(:not(.alignfull.is-layout-flow) > .has-global-padding"
                    + ":not(.wp-block-block, .alignfull)) > .alignfull { margin-left: 0; margin-right: 0; }");
        }
        if (!options.baseLayoutStyles()) {
            css.append(".wp-site-blocks > .alignleft { float: left; margin-right: 2em; }");
            css.append(".wp-site-blocks > .alignright { float: right; margin-left: 2em; }");
            css.append(".wp-site-blocks > .aligncenter { justify-content: center; margin-left: auto;"
                    + " margin-right: auto; }");
        }
        if (PhpArrays.isSet(PhpArrays.getPath(settings, "spacing", "blockGap"))) {
            String gap = PhpArrays.toPhpString(
                    StyleProperties.propertyValue(tree, List.of("styles", "spacing", "blockGap"), null, List.of()));
            css.append(":where(.wp-site-blocks) > * { margin-block-start: ")
                    .append(gap)
                    .append("; margin-block-end: 0; }");
            css.append(":where(.wp-site-blocks) > :first-child { margin-block-start: 0; }");
            css.append(":where(.wp-site-blocks) > :last-child { margin-block-end: 0; }");
            css.append(ROOT_PROPERTIES_SELECTOR)
                    .append(" { --wp--style--block-gap: ")
                    .append(gap)
                    .append("; }");
        }
        css.append(layout(tree, root, null, options));
        return css.toString();
    }

    /** Whether the settings say {@code useRootPaddingAwareAlignments: true} (the boolean itself). */
    static boolean useRootPadding(JsonNode tree) {
        JsonNode value = PhpArrays.getPath(tree, "settings", "useRootPaddingAwareAlignments");
        return value.isBoolean() && value.booleanValue();
    }

    /**
     * {@code get_layout_styles} of one node: nothing when the theme disables layout styles or a named node's block
     * type supports no layout. With block gap support (the settings set {@code spacing.blockGap} to anything but
     * {@code null}) every definition's spacing rules carry the node's gap; without it only flex and grid get rules,
     * with {@code 0.5em} on the root and the block type's default gap otherwise. An object gap needs {@code top} and
     * {@code left} and gives one value when they are identical, else both. The root also gets each definition's display
     * and base rules. Declarations failing the check are left out.
     *
     * @param blockType the node's registered block type, or {@code null}; looked up by name when the node has one
     */
    static String layout(JsonNode tree, StyleNode node, BlockTypeData blockType, StylesheetOptions options) {
        if (options.disableLayoutStyles()) {
            return "";
        }
        if (node.name() != null
                && (blockType == null
                        || (!hasSupport(blockType, "layout") && !hasSupport(blockType, "__experimentalLayout")))) {
            return "";
        }
        StringBuilder css = new StringBuilder();
        String selector = node.selector() == null ? "" : node.selector();
        boolean root = StyleProperties.ROOT_SELECTOR.equals(selector);
        boolean gapSupport = PhpArrays.isSet(PhpArrays.getPath(tree, "settings", "spacing", "blockGap"));
        JsonNode data = PhpArrays.getPath(tree, node.path().toArray(String[]::new));
        JsonNode gap;
        if (!gapSupport) {
            gap = root ? PhpArrays.NODES.textNode("0.5em") : null;
            if (blockType != null) {
                JsonNode fallback =
                        PhpArrays.getPath(blockType.supportsTree(), "spacing", "blockGap", "__experimentalDefault");
                gap = PhpArrays.isSet(fallback) ? fallback : null;
            }
        } else {
            gap = StyleProperties.propertyValue(data, List.of("spacing", "blockGap"), null, new ArrayList<>());
        }
        if (gap != null && PhpArrays.isArray(gap)) {
            if (PhpArrays.isSet(PhpArrays.get(gap, "top")) && PhpArrays.isSet(PhpArrays.get(gap, "left"))) {
                JsonNode row =
                        StyleProperties.propertyValue(data, List.of("spacing", "blockGap", "top"), null, List.of());
                JsonNode column =
                        StyleProperties.propertyValue(data, List.of("spacing", "blockGap", "left"), null, List.of());
                gap = PhpArrays.identical(row, column)
                        ? row
                        : PhpArrays.NODES.textNode(PhpArrays.toPhpString(row) + " " + PhpArrays.toPhpString(column));
            } else {
                gap = null;
            }
        }
        if (gap != null
                && !gap.isNull()
                && !gap.isMissingNode()
                && !(gap.isBoolean() && !gap.booleanValue())
                && !(gap.isTextual() && gap.textValue().isEmpty())) {
            for (LayoutDefinitions.Definition definition : LayoutDefinitions.ALL) {
                if (!gapSupport
                        && !definition.key().equals("flex")
                        && !definition.key().equals("grid")) {
                    continue;
                }
                String className = definition.className();
                for (LayoutDefinitions.Rule rule : definition.spacingStyles()) {
                    List<Rulesets.Declaration> declarations = new ArrayList<>();
                    for (Map.Entry<String, String> d : rule.declarations().entrySet()) {
                        JsonNode value = d.getValue() == null ? gap : PhpArrays.NODES.textNode(d.getValue());
                        if (isSafeDeclaration(d.getKey(), PhpArrays.toPhpString(value))) {
                            declarations.add(new Rulesets.Declaration(d.getKey(), value));
                        }
                    }
                    String layoutSelector;
                    if (!gapSupport) {
                        layoutSelector = root
                                ? ":where(." + className + rule.selector() + ")"
                                : ":where(" + selector + "." + className + rule.selector() + ")";
                    } else {
                        layoutSelector = root
                                ? ":root :where(." + className + ")" + rule.selector()
                                : ":root :where(" + selector + "-" + className + ")" + rule.selector();
                    }
                    css.append(Rulesets.toRuleset(layoutSelector, declarations));
                }
            }
        }
        if (root) {
            boolean sizes = PhpArrays.isSet(PhpArrays.getPath(tree, "settings", "layout", "contentSize"))
                    || PhpArrays.isSet(PhpArrays.getPath(tree, "settings", "layout", "wideSize"));
            for (LayoutDefinitions.Definition definition : LayoutDefinitions.ALL) {
                String className = definition.className();
                if (definition.displayMode() != null) {
                    css.append(Rulesets.toRuleset(
                            selector + " ." + className,
                            List.of(Rulesets.Declaration.of("display", definition.displayMode()))));
                }
                if (options.baseLayoutStyles()
                        && (definition.name().equals("default")
                                || definition.name().equals("constrained"))) {
                    continue;
                }
                for (LayoutDefinitions.Rule rule : definition.baseStyles()) {
                    List<Rulesets.Declaration> declarations = new ArrayList<>();
                    for (Map.Entry<String, String> d : rule.declarations().entrySet()) {
                        String value = d.getValue();
                        if ((value.contains("--global--content-size") || value.contains("--global--wide-size"))
                                && !sizes) {
                            continue;
                        }
                        if (isSafeDeclaration(d.getKey(), value)) {
                            declarations.add(Rulesets.Declaration.of(d.getKey(), value));
                        }
                    }
                    css.append(Rulesets.toRuleset("." + className + rule.selector(), declarations));
                }
            }
        }
        return css.toString();
    }

    /** {@code block_has_support}: the block type's support is {@code true} or an array. */
    static boolean hasSupport(BlockTypeData blockType, String feature) {
        JsonNode support = PhpArrays.get(blockType.supportsTree(), feature);
        return (support.isBoolean() && support.booleanValue()) || PhpArrays.isArray(support);
    }
}
