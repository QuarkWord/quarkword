package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jboss.logging.Logger;
import org.quarkword.blocksrender.WpIds;
import org.quarkword.blocksrender.runtime.PhpNumeric;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpstyleengine.CssRuleEntry;
import org.quarkword.lib.wpstyleengine.StyleEngine;
import org.quarkword.lib.wpstyleengine.StyleStores;
import org.quarkword.lib.wpstyleengine.StylesheetOptions;

/**
 * The child layout of a block inside a layout container ({@code style.layout} and the breakpoints'
 * {@code style["@mobile"].layout} and {@code style["@tablet"].layout}: self stretch, flex size, grid column and row
 * starts and spans): WordPress's {@code wp_get_child_layout_style_rules}, and the {@code wp-container-content-*} class
 * whose rules go to the request's {@code block-supports} store. The class is the hash of the child values, the
 * parent layout's {@code minimumColumnWidth} and {@code columnCount} (the {@code parentLayout} the parent layout data
 * filter added), and each breakpoint's child values; it is added only when the rules make CSS. Values reach the CSS as
 * PHP interpolates them; the style engine sanitises every declaration. Internal to blocks-render, no compatibility
 * promise.
 */
public final class ChildLayout {

    private static final Logger LOG = Logger.getLogger(ChildLayout.class);

    /** The child keys of a layout value; every other key is a container key. */
    static final Set<String> CHILD_KEYS =
            Set.of("selfStretch", "flexSize", "columnStart", "columnSpan", "rowStart", "rowSpan");

    /** The extra top-level key of a parsed block that holds its parent's raw {@code layout} attribute. */
    public static final String PARENT_LAYOUT = "parentLayout";

    private static final String CLASS_PREFIX = "wp-container-content-";
    private static final String DEFAULT_COLUMN_WIDTH = "12rem";
    private static final List<String> PARENT_HASH_KEYS = List.of("minimumColumnWidth", "columnCount");

    private ChildLayout() {}

    /** One rule of {@link #rules}: a selector, its declarations as WordPress holds them, and an optional group. */
    public record ChildRule(String selector, ObjectNode declarations, String rulesGroup) {}

    /**
     * {@code wp_get_layout_child_values}: the child-key entries of {@code layout}, in its order; empty for a value
     * that is not an object.
     */
    static ObjectNode childValues(JsonNode layout) {
        ObjectNode out = JsonNodeFactory.instance.objectNode();
        if (layout != null && layout.isObject()) {
            for (Map.Entry<String, JsonNode> e : layout.properties()) {
                if (CHILD_KEYS.contains(e.getKey())) {
                    out.set(e.getKey(), e.getValue());
                }
            }
        }
        return out;
    }

    /**
     * {@code wp_get_layout_container_values}: the entries of {@code layout} whose keys are not child keys, in its
     * order (a list keeps all of its entries); an empty object for a value that is neither an object nor a list.
     */
    static JsonNode containerValues(JsonNode layout) {
        if (layout != null && layout.isArray()) {
            return layout;
        }
        ObjectNode out = JsonNodeFactory.instance.objectNode();
        if (layout != null && layout.isObject()) {
            for (Map.Entry<String, JsonNode> e : layout.properties()) {
                if (!CHILD_KEYS.contains(e.getKey())) {
                    out.set(e.getKey(), e.getValue());
                }
            }
        }
        return out;
    }

    /**
     * The outer classes the child layout of {@code parsed} puts on its first tag: the content class when its rules
     * (stored here) make CSS, else none.
     *
     * @param style the block's raw {@code style} attribute
     * @param queries the theme's viewport media queries (no desktop entry), in order
     */
    static List<String> outerClasses(Block parsed, JsonNode style, Map<String, String> queries, StyleStores stores) {
        JsonNode child = LayoutStyle.at(style, "layout");
        ObjectNode base = childValues(child);
        Map<String, ObjectNode> viewports = new LinkedHashMap<>();
        for (String breakpoint : queries.keySet()) {
            ObjectNode values = childValues(LayoutStyle.at(LayoutStyle.at(style, breakpoint), "layout"));
            if (!values.isEmpty()) {
                viewports.put(breakpoint, values);
            }
        }
        if (Supports.phpEmpty(child) && viewports.isEmpty()) {
            return List.of();
        }
        JsonNode parent = parentLayout(parsed);

        ObjectNode input = JsonNodeFactory.instance.objectNode();
        input.set("layout", base);
        ObjectNode parentPart = input.putObject(PARENT_LAYOUT);
        if (parent.isObject()) {
            for (Map.Entry<String, JsonNode> e : parent.properties()) {
                if (PARENT_HASH_KEYS.contains(e.getKey())) {
                    parentPart.set(e.getKey(), e.getValue());
                }
            }
        }
        viewports.forEach(input::set);
        String contentClass = WpIds.fromValues(input, CLASS_PREFIX);

        String selector = "." + contentClass;
        List<CssRuleEntry> entries = new ArrayList<>();
        for (ChildRule rule : rules(selector, base, parent, null)) {
            entries.add(CssRuleEntry.fromJson(rule.selector(), rule.declarations(), rule.rulesGroup()));
        }
        viewports.forEach((breakpoint, values) -> {
            for (ChildRule rule : rules(selector, base, parent, values)) {
                entries.add(CssRuleEntry.fromJson(rule.selector(), rule.declarations(), queries.get(breakpoint)));
            }
        });
        if (entries.isEmpty()) {
            return List.of();
        }
        String css = StyleEngine.stylesheetFromCssRules(
                entries,
                StylesheetOptions.defaults()
                        .withContext(stores, LayoutStyle.STORE)
                        .withPrettify(false));
        return css.isEmpty() ? List.of() : List.of(contentClass);
    }

    /**
     * The parent layout the block carries ({@code parsed.parentLayout}), an empty object without one. A parent layout
     * that is not an object or a list is a PHP type error in WordPress; it counts as an empty one here.
     */
    private static JsonNode parentLayout(Block parsed) {
        JsonNode parent = parsed.extras().get(PARENT_LAYOUT);
        if (parent == null) {
            return JsonNodeFactory.instance.objectNode();
        }
        if (!parent.isContainerNode()) {
            LOG.debugf("wp_render_layout_support_flag: the parent layout of %s is not an array", parsed.name());
            return JsonNodeFactory.instance.objectNode();
        }
        return parent;
    }

    /**
     * {@code wp_get_child_layout_style_rules(selector, child, parent, overrides)}.
     *
     * <p>The effective child is {@code child} with {@code overrides} (when an object or a list) replacing its keys.
     * Without overrides every part runs; with them, only the parts whose keys the overrides carry (present, even
     * null). Flex: a sized {@code selfStretch} ({@code fixed}, {@code fixedNoShrink}) with a {@code flexSize} set gives
     * {@code flex-basis} (and {@code flex-shrink:0} for {@code fixedNoShrink}, {@code box-sizing:border-box});
     * {@code fill} gives {@code flex-grow:1}; a breakpoint going to {@code fit} or {@code fill} from a sized base
     * resets {@code flex-basis} (and {@code flex-shrink}). Grid: {@code grid-column} and {@code grid-row} from the
     * truthy starts and spans. Without overrides, a column start or span also gets a container query rule that drops
     * the span when the grid is too narrow for it: the parent's {@code minimumColumnWidth} ({@code 12rem} by default)
     * times the span, with its unit read the way PHP splits it.
     *
     * @param child the child values (a value that is not an object has none)
     * @param parent the parent layout (a value that is not an object has no keys)
     * @param overrides the breakpoint's child values, or {@code null} for the base rules
     */
    public static List<ChildRule> rules(String selector, JsonNode child, JsonNode parent, JsonNode overrides) {
        JsonNode base = child != null && child.isObject() ? child : JsonNodeFactory.instance.objectNode();
        boolean overridden = overrides != null && overrides.isContainerNode();
        JsonNode eff = base;
        if (overridden && overrides.isObject()) {
            ObjectNode merged = ((ObjectNode) base).deepCopy();
            merged.setAll((ObjectNode) overrides);
            eff = merged;
        }
        ObjectNode declarations = JsonNodeFactory.instance.objectNode();
        if (!overridden || has(overrides, "selfStretch") || has(overrides, "flexSize")) {
            flex(declarations, base, eff, overridden);
        }
        if (!overridden || has(overrides, "columnStart") || has(overrides, "columnSpan")) {
            track(declarations, "grid-column", LayoutStyle.at(eff, "columnStart"), LayoutStyle.at(eff, "columnSpan"));
        }
        if (!overridden || has(overrides, "rowStart") || has(overrides, "rowSpan")) {
            track(declarations, "grid-row", LayoutStyle.at(eff, "rowStart"), LayoutStyle.at(eff, "rowSpan"));
        }
        List<ChildRule> out = new ArrayList<>(2);
        if (!declarations.isEmpty()) {
            out.add(new ChildRule(selector, declarations, null));
        }
        JsonNode start = LayoutStyle.at(eff, "columnStart");
        JsonNode span = LayoutStyle.at(eff, "columnSpan");
        JsonNode width = LayoutStyle.at(parent, "minimumColumnWidth");
        if (!overridden
                && (Supports.truthy(span) || Supports.truthy(start))
                && (Supports.truthy(width) || !Supports.truthy(LayoutStyle.at(parent, "columnCount")))) {
            String query = containerQuery(start, span, Supports.truthy(width) ? width : null);
            if (query != null) {
                ObjectNode reset = JsonNodeFactory.instance.objectNode();
                reset.put("grid-column", Supports.truthy(span) && greaterThanOne(span) ? "1/-1" : "auto");
                reset.put("grid-row", "auto");
                out.add(new ChildRule(selector, reset, query));
            }
        }
        return out;
    }

    private static void flex(ObjectNode declarations, JsonNode base, JsonNode eff, boolean overridden) {
        String stretch = text(LayoutStyle.at(eff, "selfStretch"));
        String baseStretch = text(LayoutStyle.at(base, "selfStretch"));
        JsonNode size = LayoutStyle.at(eff, "flexSize");
        if (overridden
                && ("fit".equals(stretch) || "fill".equals(stretch))
                && sized(baseStretch)
                && LayoutStyle.at(base, "flexSize") != null) {
            declarations.put("flex-basis", "unset");
            if ("fixedNoShrink".equals(baseStretch)) {
                declarations.put("flex-shrink", "unset");
            }
        }
        if (sized(stretch) && size != null) {
            declarations.set("flex-basis", size);
            if ("fixedNoShrink".equals(stretch)) {
                declarations.put("flex-shrink", "0");
            } else if (overridden && "fixedNoShrink".equals(baseStretch)) {
                declarations.put("flex-shrink", "unset");
            }
            declarations.put("box-sizing", "border-box");
        } else if ("fill".equals(stretch)) {
            declarations.put("flex-grow", "1");
        }
    }

    /** {@code grid-column} or {@code grid-row} from a start and a span, each used when truthy. */
    private static void track(ObjectNode declarations, String property, JsonNode start, JsonNode span) {
        boolean hasStart = Supports.truthy(start);
        boolean hasSpan = Supports.truthy(span);
        if (hasStart && hasSpan) {
            declarations.put(property, LayoutStyle.interpolate(start) + " / span " + LayoutStyle.interpolate(span));
        } else if (hasStart) {
            declarations.put(property, LayoutStyle.interpolate(start));
        } else if (hasSpan) {
            declarations.put(property, "span " + LayoutStyle.interpolate(span));
        }
    }

    /**
     * The container query's rules group: {@code @container (max-width: Q )} where {@code Q} is the width the start and
     * span need at the column width ({@code null}: {@code 12rem}), in the width's unit; {@code null} when the width is
     * a non-empty list or map, which is a PHP type error in WordPress.
     */
    private static String containerQuery(JsonNode start, JsonNode span, JsonNode width) {
        if (width != null && width.isContainerNode()) {
            LOG.debug("wp_get_child_layout_style_rules: the parent minimumColumnWidth is not a string");
            return null;
        }
        double spanNumber = floatval(span);
        double startNumber = floatval(start);
        String widthText = width == null ? DEFAULT_COLUMN_WIDTH : PhpText.scalar(width);
        double value = width == null ? 12 : floatval(width);
        String unit;
        String delimiter = PhpText.number(value);
        int first = widthText.indexOf(delimiter);
        if (first < 0) {
            unit = "rem";
            value = 12;
        } else {
            int after = first + delimiter.length();
            int second = widthText.indexOf(delimiter, after);
            unit = widthText.substring(after, second < 0 ? widthText.length() : second);
            if (!"px".equals(unit) && !"rem".equals(unit) && !"em".equals(unit)) {
                unit = "rem";
            }
        }
        double tracks;
        if (startNumber != 0 && spanNumber != 0) {
            tracks = startNumber + spanNumber - 1;
        } else {
            tracks = spanNumber != 0 ? spanNumber : startNumber;
        }
        double gap = "px".equals(unit) ? 24 : 1.5;
        double needed = phpMax(tracks * value + (tracks - 1) * gap, 2 * value + gap - 1);
        return "@container (max-width: " + PhpText.number(needed) + unit + " )";
    }

    /** PHP's {@code max($a, $b)} on two floats: {@code $b} replaces {@code $a} when it compares greater (NaN does). */
    private static double phpMax(double a, double b) {
        return b == a || b < a ? a : b;
    }

    /** PHP's {@code $value > 1} on a decoded JSON value. */
    private static boolean greaterThanOne(JsonNode value) {
        if (value == null || value.isNull() || value.isBoolean()) {
            // null and booleans compare as booleans with true
            return false;
        }
        if (value.isContainerNode()) {
            return true;
        }
        if (value.isNumber()) {
            return value.isIntegralNumber() && !value.isBigInteger() ? value.longValue() > 1 : value.doubleValue() > 1;
        }
        String text = value.asText();
        if (PhpNumeric.isNumeric(text)) {
            return floatval(value) > 1;
        }
        // a non-numeric string against the integer's text, byte by byte
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (bytes.length == 0) {
            return false;
        }
        int lead = bytes[0] & 0xFF;
        return lead > '1' || (lead == '1' && bytes.length > 1);
    }

    /**
     * PHP's {@code floatval} of a decoded JSON value: a string's leading number (after white space; 0 without one), a
     * number's value, 1 or 0 for a boolean, null as 0, a list or map as 1 when it has entries.
     */
    static double floatval(JsonNode value) {
        if (value == null || value.isNull() || value.isMissingNode()) {
            return 0;
        }
        if (value.isBoolean()) {
            return value.booleanValue() ? 1 : 0;
        }
        if (value.isNumber()) {
            return value.doubleValue();
        }
        if (value.isContainerNode()) {
            return value.isEmpty() ? 0 : 1;
        }
        return leadingNumber(value.asText());
    }

    /** The number a string starts with, as PHP's string-to-float conversion reads it. */
    private static double leadingNumber(String text) {
        int i = 0;
        int n = text.length();
        while (i < n && isSpace(text.charAt(i))) {
            i++;
        }
        int start = i;
        if (i < n && (text.charAt(i) == '+' || text.charAt(i) == '-')) {
            i++;
        }
        int digits = 0;
        while (i < n && isDigit(text.charAt(i))) {
            i++;
            digits++;
        }
        if (i < n && text.charAt(i) == '.') {
            int dot = i;
            i++;
            int fraction = 0;
            while (i < n && isDigit(text.charAt(i))) {
                i++;
                fraction++;
            }
            if (fraction == 0 && digits == 0) {
                i = dot;
            }
            digits += fraction;
        }
        if (digits == 0) {
            return 0;
        }
        if (i < n && (text.charAt(i) == 'e' || text.charAt(i) == 'E')) {
            int mark = i;
            i++;
            if (i < n && (text.charAt(i) == '+' || text.charAt(i) == '-')) {
                i++;
            }
            int exponent = 0;
            while (i < n && isDigit(text.charAt(i))) {
                i++;
                exponent++;
            }
            if (exponent == 0) {
                i = mark;
            }
        }
        String number = text.substring(start, i);
        if (number.endsWith(".")) {
            number = number.substring(0, number.length() - 1);
        }
        return Double.parseDouble(number);
    }

    private static boolean isDigit(char ch) {
        return ch >= '0' && ch <= '9';
    }

    private static boolean isSpace(char ch) {
        return ch == ' ' || ch == '\t' || ch == '\n' || ch == '\r' || ch == 0x0B || ch == '\f';
    }

    private static boolean sized(String stretch) {
        return "fixed".equals(stretch) || "fixedNoShrink".equals(stretch);
    }

    private static String text(JsonNode value) {
        return value != null && value.isTextual() ? value.textValue() : null;
    }

    private static boolean has(JsonNode overrides, String key) {
        return overrides.isObject() && overrides.has(key);
    }

    /** The rules as WordPress returns them: {@code [{rules_group?, selector, declarations}]}. */
    public static ArrayNode toJson(List<ChildRule> rules) {
        ArrayNode out = JsonNodeFactory.instance.arrayNode();
        for (ChildRule rule : rules) {
            ObjectNode entry = out.addObject();
            if (rule.rulesGroup() != null) {
                entry.set("rules_group", TextNode.valueOf(rule.rulesGroup()));
            }
            entry.put("selector", rule.selector());
            entry.set("declarations", rule.declarations());
        }
        return out;
    }
}
