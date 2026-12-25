package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.lib.wpstyleengine.CssRuleEntry;
import org.quarkword.lib.wpstyleengine.StyleEngine;
import org.quarkword.lib.wpstyleengine.StyleStores;
import org.quarkword.lib.wpstyleengine.StylesheetOptions;

/**
 * WordPress's {@code wp_get_layout_style}: the container rules of one layout (flow, constrained, flex or grid) for a
 * selector, stored in the request's {@code block-supports} store and returned as the CSS of just these rules. Layout
 * values go into the CSS as PHP interpolates them (numbers in PHP's form, a list or a map as {@code Array}); the
 * constrained sizes are cut at the first {@code ;} and sanitised, the gaps were sanitised by the caller
 * ({@link GapValues#sanitize}), and the style engine sanitises every declaration. Internal to blocks-render, no
 * compatibility promise.
 */
public final class LayoutStyle {

    /** The style store the layout rules go to. */
    public static final String STORE = "block-supports";

    private static final String WHERE = " > :where(:not(.alignleft):not(.alignright):not(.alignfull))";
    private static final String CONTENT_SIZE_VAR = "var(--wp--style--global--content-size, none)";
    private static final String WIDE_SIZE_VAR = "var(--wp--style--global--wide-size, none)";
    private static final String DEFAULT_COLUMN_WIDTH = "12rem";
    private static final Kses KSES = Kses.wordPress();

    /**
     * The options of one call: the layout keys a breakpoint overrides ({@code null} for the base layout), the rules
     * group (a media query, {@code ""} or {@code null} for none) every rule gets, and whether the breakpoint sets its
     * own block gap.
     */
    public record LayoutOptions(JsonNode viewportOverrides, String rulesGroup, boolean hasBlockGapOverride) {

        /** The base layout: no overrides, no rules group. */
        public static final LayoutOptions NONE = new LayoutOptions(null, null, false);
    }

    private LayoutStyle() {}

    /**
     * {@code wp_get_layout_style(selector, layout, hasGapSupport, gap, skipGap, fallback, blockSpacing, options)}.
     *
     * @param selector the container selector, used as given
     * @param layout the layout (its {@code type} picks the rules; no type is {@code default})
     * @param hasGapSupport whether the theme sets {@code settings.spacing.blockGap}
     * @param gap the sanitised block gap: text, a number, a map or list of sides, or {@code null}
     * @param skipGap whether the block type skips serialising its block gap
     * @param fallback the gap fallback: text, a map of sides, or {@code null}
     * @param blockSpacing the block's {@code style.spacing}, or {@code null}
     * @param options the breakpoint options, {@link LayoutOptions#NONE} for the base layout
     * @param stores the request's style stores; the rules are added to {@link #STORE}
     * @return the CSS of these rules, {@code ""} when the layout makes none
     */
    public static String of(
            String selector,
            JsonNode layout,
            boolean hasGapSupport,
            JsonNode gap,
            boolean skipGap,
            JsonNode fallback,
            JsonNode blockSpacing,
            LayoutOptions options,
            StyleStores stores) {
        Objects.requireNonNull(selector, "selector");
        Objects.requireNonNull(options, "options");
        Objects.requireNonNull(stores, "stores");
        JsonNode base = layout == null || layout.isNull() ? JsonNodeFactory.instance.objectNode() : layout;
        JsonNode overrides = Supports.isSet(options.viewportOverrides()) ? options.viewportOverrides() : null;
        JsonNode eff = merged(base, overrides);
        JsonNode type = at(base, "type");
        String typeName = type == null ? "default" : type.isTextual() ? type.textValue() : null;
        Rules rules = new Rules(selector);
        Context c =
                new Context(eff, base, overrides, hasGapSupport, gap, skipGap, fallback, blockSpacing, options, rules);
        if ("default".equals(typeName)) {
            flowGap(c);
        } else if ("constrained".equals(typeName)) {
            constrained(c);
        } else if ("flex".equals(typeName)) {
            flex(c);
        } else if ("grid".equals(typeName)) {
            grid(c);
        }
        if (rules.entries.isEmpty()) {
            return "";
        }
        String group = options.rulesGroup() == null || options.rulesGroup().isEmpty() ? null : options.rulesGroup();
        List<CssRuleEntry> entries = new ArrayList<>(rules.entries.size());
        for (Rule rule : rules.entries) {
            entries.add(CssRuleEntry.fromJson(rule.selector(), rule.declarations(), group));
        }
        return StyleEngine.stylesheetFromCssRules(
                entries, StylesheetOptions.defaults().withContext(stores, STORE).withPrettify(false));
    }

    private record Context(
            JsonNode eff,
            JsonNode base,
            JsonNode overrides,
            boolean hasGapSupport,
            JsonNode gap,
            boolean skipGap,
            JsonNode fallback,
            JsonNode blockSpacing,
            LayoutOptions options,
            Rules rules) {

        boolean overridden() {
            return overrides != null;
        }

        /** Whether the overrides carry {@code key} (present, even null). */
        boolean overrides(String key) {
            return overrides != null && overrides.isObject() && overrides.has(key);
        }

        boolean outputGap() {
            return overrides == null || options.hasBlockGapOverride();
        }
    }

    private record Rule(String selector, ObjectNode declarations) {}

    /** The rules in order; each is one selector with its declarations in insertion order. */
    private static final class Rules {
        private final String selector;
        private final List<Rule> entries = new ArrayList<>();

        Rules(String selector) {
            this.selector = selector;
        }

        ObjectNode add(String suffix) {
            ObjectNode declarations = JsonNodeFactory.instance.objectNode();
            entries.add(new Rule(selector + suffix, declarations));
            return declarations;
        }
    }

    // --- flow ----------------------------------------------------------------------------------------------------

    private static void flowGap(Context c) {
        if (!c.hasGapSupport() || !c.outputGap()) {
            return;
        }
        JsonNode value = c.gap();
        if (value != null && value.isContainerNode()) {
            value = at(value, "top");
        }
        if (!Supports.isSet(value) || c.skipGap()) {
            return;
        }
        value = GapValues.toCss(value);
        ObjectNode reset = c.rules().add(" > *");
        reset.put("margin-block-start", "0");
        reset.put("margin-block-end", "0");
        ObjectNode spaced = c.rules().add(" > * + *");
        spaced.set("margin-block-start", value);
        spaced.put("margin-block-end", "0");
    }

    // --- constrained ---------------------------------------------------------------------------------------------

    private static void constrained(Context c) {
        JsonNode eff = c.eff();
        JsonNode content = textOrNull(at(eff, "contentSize"));
        JsonNode wide = textOrNull(at(eff, "wideSize"));
        JsonNode justifyNode = at(eff, "justifyContent");
        boolean overContent = c.overrides("contentSize");
        boolean overWide = c.overrides("wideSize");
        boolean overJustify = c.overrides("justifyContent");
        boolean outputSizes = !c.overridden() || overContent || overWide;
        boolean resetting = c.overridden()
                && ((overContent && Supports.phpEmpty(content)) || (overWide && Supports.phpEmpty(wide)));
        String allMax = Supports.truthy(content)
                ? interpolate(content)
                : !overContent && Supports.truthy(wide) ? interpolate(wide) : CONTENT_SIZE_VAR;
        String wideMax = Supports.truthy(wide)
                ? interpolate(wide)
                : !overWide && Supports.truthy(content) ? interpolate(content) : WIDE_SIZE_VAR;
        allMax = KSES.safeCss(beforeSemicolon(allMax));
        wideMax = KSES.safeCss(beforeSemicolon(wideMax));
        boolean left = justifyNode != null && justifyNode.isTextual() && "left".equals(justifyNode.textValue());
        boolean right = justifyNode != null && justifyNode.isTextual() && "right".equals(justifyNode.textValue());
        String marginLeft = left ? "0 !important" : "auto !important";
        String marginRight = right ? "0 !important" : "auto !important";

        if (outputSizes && (Supports.truthy(content) || Supports.truthy(wide) || resetting)) {
            ObjectNode where = c.rules().add(WHERE);
            where.put("max-width", allMax);
            if (!c.overridden() || overJustify) {
                where.put("margin-left", marginLeft);
                where.put("margin-right", marginRight);
            }
            c.rules().add(" > .alignwide").put("max-width", wideMax);
            c.rules().add(" .alignfull").put("max-width", "none");
        }
        if (!c.overridden() && Supports.isSet(c.blockSpacing())) {
            ObjectNode spacing = JsonNodeFactory.instance.objectNode();
            spacing.set("spacing", c.blockSpacing());
            Map<String, JsonNode> declarations = StyleEngine.getStyles(spacing).declarations();
            alignFullMargin(c, declarations.get("padding-right"), "margin-right");
            alignFullMargin(c, declarations.get("padding-left"), "margin-left");
        }
        if (c.overridden() && overJustify && !outputSizes) {
            ObjectNode where = c.rules().add(WHERE);
            where.put("margin-left", marginLeft);
            where.put("margin-right", marginRight);
        } else if (!c.overridden()) {
            if (left) {
                c.rules().add(WHERE).put("margin-left", "0 !important");
            }
            if (right) {
                c.rules().add(WHERE).put("margin-right", "0 !important");
            }
        }
        flowGap(c);
    }

    private static void alignFullMargin(Context c, JsonNode padding, String margin) {
        if (!Supports.isSet(padding)) {
            return;
        }
        String value = padding.isTextual() && "0".equals(padding.textValue()) ? "0px" : interpolate(padding);
        c.rules().add(" > .alignfull").put(margin, "calc(" + value + " * -1)");
    }

    // --- flex ----------------------------------------------------------------------------------------------------

    private static void flex(Context c) {
        JsonNode eff = c.eff();
        JsonNode orientation = at(eff, "orientation");
        boolean horizontal =
                orientation == null || (orientation.isTextual() && "horizontal".equals(orientation.textValue()));
        boolean wrapFlag = !c.overridden() || c.overrides("flexWrap");
        boolean orientationFlag = !c.overridden() || c.overrides("orientation");
        boolean justifyFlag = !c.overridden() || c.overrides("justifyContent") || c.overrides("orientation");
        boolean alignFlag = !c.overridden() || c.overrides("verticalAlignment") || c.overrides("orientation");

        JsonNode wrap = at(eff, "flexWrap");
        if (wrapFlag && wrap != null && wrap.isTextual() && "nowrap".equals(wrap.textValue())) {
            c.rules().add("").put("flex-wrap", "nowrap");
        }
        if (c.hasGapSupport() && c.outputGap() && Supports.isSet(c.gap())) {
            String combined = combinedGap(c.gap(), c.fallback());
            if (!c.skipGap()) {
                c.rules().add("").put("gap", combined);
            }
        }
        String justify = justifyValue(at(eff, "justifyContent"), horizontal);
        String vertical = verticalValue(at(eff, "verticalAlignment"), horizontal);
        if (horizontal) {
            if (justifyFlag && justify != null) {
                c.rules().add("").put("justify-content", justify);
            }
            if (alignFlag && vertical != null) {
                c.rules().add("").put("align-items", vertical);
            }
        } else {
            if (orientationFlag) {
                c.rules().add("").put("flex-direction", "column");
            }
            if (justifyFlag) {
                c.rules().add("").put("align-items", justify != null ? justify : "flex-start");
            }
            if (alignFlag && vertical != null) {
                c.rules().add("").put("justify-content", vertical);
            }
        }
    }

    private static String justifyValue(JsonNode value, boolean horizontal) {
        if (!Supports.truthy(value) || !value.isTextual()) {
            return null;
        }
        return switch (value.textValue()) {
            case "left" -> "flex-start";
            case "right" -> "flex-end";
            case "center" -> "center";
            case "space-between" -> horizontal ? "space-between" : null;
            case "stretch" -> horizontal ? null : "stretch";
            default -> null;
        };
    }

    private static String verticalValue(JsonNode value, boolean horizontal) {
        if (!Supports.truthy(value) || !value.isTextual()) {
            return null;
        }
        return switch (value.textValue()) {
            case "top" -> "flex-start";
            case "center" -> "center";
            case "bottom" -> "flex-end";
            case "stretch" -> horizontal ? "stretch" : null;
            case "space-between" -> horizontal ? null : "space-between";
            default -> null;
        };
    }

    /**
     * The gap as one CSS value: a text or other scalar gives its one side ({@code top}); a map or a list gives
     * {@code top} then {@code left}, a missing side taking the fallback's side (a map's own side, or its first value)
     * or the fallback itself; each side converted ({@link GapValues#toCss}), joined with spaces and trimmed.
     */
    private static String combinedGap(JsonNode gap, JsonNode fallback) {
        boolean sides = gap.isContainerNode();
        StringBuilder out = new StringBuilder();
        for (String side : sides ? List.of("top", "left") : List.of("top")) {
            JsonNode value = gap;
            if (sides) {
                value = at(gap, side);
                if (value == null) {
                    value = fallbackSide(fallback, side);
                }
            }
            out.append(interpolate(GapValues.toCss(value))).append(' ');
        }
        return phpTrim(out.toString());
    }

    private static JsonNode fallbackSide(JsonNode fallback, String side) {
        if (fallback != null && fallback.isContainerNode()) {
            JsonNode value = at(fallback, side);
            return value != null ? value : first(fallback);
        }
        return fallback;
    }

    // --- grid ----------------------------------------------------------------------------------------------------

    private static void grid(Context c) {
        JsonNode eff = c.eff();
        JsonNode fallback = c.fallback();
        JsonNode responsive;
        if (fallback != null && fallback.isContainerNode()) {
            JsonNode left = at(fallback, "left");
            responsive = left != null ? left : first(fallback);
        } else {
            responsive = fallback;
        }
        String gapValue = null;
        if (c.hasGapSupport() && Supports.isSet(c.gap())) {
            gapValue = combinedGap(c.gap(), fallback);
            responsive = TextNode.valueOf(gapValue);
        }
        String responsiveGap = responsive != null
                        && ((responsive.isTextual() && "0".equals(responsive.textValue()))
                                || (responsive.isIntegralNumber()
                                        && responsive.canConvertToLong()
                                        && responsive.longValue() == 0))
                ? "0px"
                : interpolate(responsive);

        JsonNode count = at(eff, "columnCount");
        JsonNode width = at(eff, "minimumColumnWidth");
        JsonNode rows = at(eff, "rowCount");
        boolean outputColumns = !c.overridden()
                || c.overrides("minimumColumnWidth")
                || c.overrides("columnCount")
                || c.overrides("autoFit")
                || (c.options().hasBlockGapOverride() && Supports.truthy(count) && Supports.truthy(width));
        boolean outputRows =
                (!c.overridden() || c.overrides("rowCount")) && Supports.truthy(count) && Supports.truthy(rows);
        String fit = Supports.truthy(at(eff, "autoFit")) ? "auto-fit" : "auto-fill";
        if (outputColumns) {
            String columns;
            if (Supports.truthy(count) && Supports.truthy(width)) {
                String n = interpolate(count);
                columns = "repeat(" + fit + ", minmax(max(min(" + interpolate(width) + ", 100%), (100% - ("
                        + responsiveGap + " * (" + n + " - 1))) /" + n + "), 1fr))";
            } else if (Supports.truthy(count)) {
                columns = "repeat(" + interpolate(count) + ", minmax(0, 1fr))";
            } else {
                String w = Supports.truthy(width) ? interpolate(width) : DEFAULT_COLUMN_WIDTH;
                columns = "repeat(" + fit + ", minmax(min(" + w + ", 100%), 1fr))";
            }
            ObjectNode rule = c.rules().add("");
            rule.put("grid-template-columns", columns);
            boolean containerType = !Supports.truthy(count) || Supports.truthy(width);
            JsonNode baseCount = at(c.base(), "columnCount");
            boolean baseHadContainerType = !Supports.truthy(baseCount)
                    || (Supports.truthy(baseCount) && Supports.truthy(at(c.base(), "minimumColumnWidth")));
            if (containerType && !(c.overridden() && baseHadContainerType)) {
                rule.put("container-type", "inline-size");
            }
        }
        if (outputRows) {
            c.rules().add("").put("grid-template-rows", "repeat(" + interpolate(rows) + ", minmax(1rem, auto))");
        }
        if (c.hasGapSupport() && c.outputGap() && gapValue != null && !c.skipGap()) {
            c.rules().add("").put("gap", gapValue);
        }
    }

    // --- PHP values ----------------------------------------------------------------------------------------------

    /** {@code $node[key]} with {@code isset}: the entry of an object, {@code null} when missing, null or not a map. */
    static JsonNode at(JsonNode node, String key) {
        if (node == null || !node.isObject()) {
            return null;
        }
        JsonNode value = node.get(key);
        return value == null || value.isNull() ? null : value;
    }

    /** PHP's {@code reset($array)}: the first value, {@code false} for an empty array. */
    private static JsonNode first(JsonNode container) {
        Iterator<JsonNode> values = container.elements();
        return values.hasNext() ? values.next() : JsonNodeFactory.instance.booleanNode(false);
    }

    /** The overrides merged over the base, as {@code array_merge}; the base when there are none. */
    private static JsonNode merged(JsonNode base, JsonNode overrides) {
        if (overrides == null || !overrides.isObject()) {
            return base;
        }
        ObjectNode out = base.isObject() ? ((ObjectNode) base).deepCopy() : JsonNodeFactory.instance.objectNode();
        out.setAll((ObjectNode) overrides);
        return out;
    }

    /** A size for the constrained rules: text and scalars as they are; a list or a map is no size. */
    private static JsonNode textOrNull(JsonNode value) {
        return value == null || value.isContainerNode() ? null : value;
    }

    /**
     * PHP's string interpolation of a decoded JSON value: scalars as {@code (string)} casts them, containers
     * {@code Array}.
     */
    static String interpolate(JsonNode value) {
        if (value == null) {
            return "";
        }
        if (value.isContainerNode()) {
            return "Array";
        }
        return PhpText.scalar(value);
    }

    private static String beforeSemicolon(String text) {
        int semicolon = text.indexOf(';');
        return semicolon < 0 ? text : text.substring(0, semicolon);
    }

    /** PHP's {@code trim()}: space, TAB, LF, CR, NUL and VT off both ends. */
    private static String phpTrim(String text) {
        int start = 0;
        int end = text.length();
        while (start < end && trimmable(text.charAt(start))) {
            start++;
        }
        while (end > start && trimmable(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(start, end);
    }

    private static boolean trimmable(char ch) {
        return ch == ' ' || ch == '\t' || ch == '\n' || ch == '\r' || ch == '\0' || ch == '\u000B';
    }
}
