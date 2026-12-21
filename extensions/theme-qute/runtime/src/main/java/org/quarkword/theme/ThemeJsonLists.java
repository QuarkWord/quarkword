package org.quarkword.theme;

import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The lists WordPress reads from a theme's {@code theme.json} merged over its parent's: the template parts
 * ({@code wp_get_theme_data_template_parts()}), the custom templates ({@code wp_get_theme_data_custom_templates()}),
 * the pattern slugs, and whether layout settings are present. Nothing else of {@code theme.json} is read here.
 *
 * <p>The merge is WordPress's: each of these values is merged key by key, lists index by index, recursively, the
 * child's value winning; a value that is not a list or object on either side replaces the other, a {@code null}
 * included, and an empty list or object changes nothing. A list on one side only is taken as it is. A
 * {@code theme.json} without a {@code version} (or with a {@code null} one) adds nothing, as in WordPress.
 *
 * <p>Odd values read as WordPress reads them: an entry that is not an object, or has no {@code name}, is skipped; a
 * name, title or area that is not a text takes PHP's form of it (a number as its digits, {@code true} as {@code 1});
 * a name that is a list or an object, on which WordPress stops with an error, is skipped. The lists are read whole:
 * WordPress reads a list of 100,000 entries in about 50 ms. Nesting is bounded by the JSON reader's own depth limit
 * ({@value #MAX_DEPTH} levels), which every {@code theme.json} the build accepts stays within; anything deeper reads
 * as absent.
 *
 * <p>Made once per installed theme when the application starts; immutable.
 */
public final class ThemeJsonLists {

    /** No {@code theme.json} in the theme or its parent. */
    public static final ThemeJsonLists NONE = new ThemeJsonLists(false, Map.of(), Map.of(), List.of(), false);

    /** The deepest nesting read: the JSON reader's default bound, so never reached by a file it has read. */
    static final int MAX_DEPTH = StreamReadConstraints.DEFAULT_MAX_DEPTH;

    /** The keys WordPress keeps under {@code settings.layout}; an object with none of them is dropped. */
    private static final Set<String> LAYOUT_KEYS =
            Set.of("contentSize", "wideSize", "allowEditing", "allowCustomContentAndWideSize");

    private static final List<String> DEFAULT_POST_TYPES = List.of("page");

    private final boolean present;
    private final Map<String, TemplatePartEntry> templateParts;
    private final Map<String, CustomTemplateEntry> customTemplates;
    private final List<String> patterns;
    private final boolean hasLayoutSettings;

    private ThemeJsonLists(
            boolean present,
            Map<String, TemplatePartEntry> templateParts,
            Map<String, CustomTemplateEntry> customTemplates,
            List<String> patterns,
            boolean hasLayoutSettings) {
        this.present = present;
        this.templateParts = templateParts;
        this.customTemplates = customTemplates;
        this.patterns = patterns;
        this.hasLayoutSettings = hasLayoutSettings;
    }

    /**
     * The lists of a theme whose own {@code theme.json} is {@code child} and whose parent's is {@code parent} (empty
     * without a parent, or when that theme has none). Never throws: a value of any shape reads as WordPress reads it,
     * or as absent.
     */
    public static ThemeJsonLists of(Optional<JsonNode> child, Optional<JsonNode> parent) {
        Optional<JsonNode> own = child == null ? Optional.empty() : child;
        Optional<JsonNode> inherited = parent == null ? Optional.empty() : parent;
        if (own.isEmpty() && inherited.isEmpty()) {
            return NONE;
        }
        JsonNode childRoot = counted(own);
        JsonNode parentRoot = counted(inherited);
        Object parts = merged(parentRoot, childRoot, "templateParts");
        Object custom = merged(parentRoot, childRoot, "customTemplates");
        Object patterns = merged(parentRoot, childRoot, "patterns");
        boolean layout = layout(childRoot) || layout(parentRoot);
        return new ThemeJsonLists(true, templateParts(parts), customTemplates(custom), patterns(patterns), layout);
    }

    /** Whether the theme or its parent has a {@code theme.json} file. */
    public boolean present() {
        return present;
    }

    /**
     * WordPress's {@code wp_get_theme_data_template_parts()}: each entry by its name, in list order. A name given
     * twice keeps its first place and its last entry, whole.
     */
    public Map<String, TemplatePartEntry> templateParts() {
        return templateParts;
    }

    /**
     * WordPress's {@code wp_get_theme_data_custom_templates()}: each entry by its name, in list order, its post types
     * {@code ["page"]} when it names none. A name given twice keeps its first place and its last entry, whole.
     */
    public Map<String, CustomTemplateEntry> customTemplates() {
        return customTemplates;
    }

    /** The texts of the merged {@code patterns} value, in order; other values are left out. */
    public List<String> patterns() {
        return patterns;
    }

    /** Whether the merged settings hold {@code settings.layout}, as WordPress keeps it in the theme's data. */
    public boolean hasLayoutSettings() {
        return hasLayoutSettings;
    }

    /**
     * One {@code templateParts} entry.
     *
     * @param name its name (the part's slug)
     * @param title its title, {@code ""} when absent; a float zero of either sign as {@code "0"}
     * @param area its area as given, {@code ""} when absent; not yet checked against the known areas
     */
    public record TemplatePartEntry(String name, String title, String area) {}

    /**
     * One {@code customTemplates} entry.
     *
     * @param name its name (the template's slug)
     * @param title its title, {@code ""} when absent; a float zero of either sign as {@code "0"}
     * @param postTypes the post types it is offered for: the texts of its {@code postTypes} list (WordPress compares
     *     them exactly, so no other value ever matches) or the values of its {@code postTypes} object, {@code ["page"]}
     *     when it gives none or a value that is neither a list nor an object (a text, a number, {@code true}, {@code
     *     false})
     */
    public record CustomTemplateEntry(String name, String title, List<String> postTypes) {}

    // ---- reading

    /** A {@code theme.json} root that counts: an object with a {@code version} that is not {@code null}. */
    private static JsonNode counted(Optional<JsonNode> root) {
        if (root.isEmpty() || !root.get().isObject()) {
            return null;
        }
        JsonNode version = root.get().get("version");
        return version == null || version.isNull() ? null : root.get();
    }

    /** The PHP form of {@code key} merged child over parent; {@link #ABSENT} when neither has it. */
    private static Object merged(JsonNode parent, JsonNode child, String key) {
        Object base = parent == null || !parent.has(key) ? ABSENT : php(parent.get(key), 1);
        if (child == null || !child.has(key)) {
            return base;
        }
        Object over = php(child.get(key), 1);
        return base instanceof PhpArray a && over instanceof PhpArray b ? replaceRecursive(a, b, 1) : over;
    }

    private static Map<String, TemplatePartEntry> templateParts(Object list) {
        if (!(list instanceof PhpArray entries)) {
            return Map.of();
        }
        Map<String, TemplatePartEntry> out = new LinkedHashMap<>();
        for (Object item : entries.values()) {
            if (item instanceof PhpArray entry) {
                Optional<String> name = name(entry.get("name"));
                if (name.isPresent()) {
                    out.put(
                            name.get(),
                            new TemplatePartEntry(name.get(), partTitle(entry.get("title")), text(entry.get("area"))));
                }
            }
        }
        return Collections.unmodifiableMap(out);
    }

    private static Map<String, CustomTemplateEntry> customTemplates(Object list) {
        if (!(list instanceof PhpArray entries)) {
            return Map.of();
        }
        Map<String, CustomTemplateEntry> out = new LinkedHashMap<>();
        for (Object item : entries.values()) {
            if (item instanceof PhpArray entry) {
                Optional<String> name = name(entry.get("name"));
                if (name.isPresent()) {
                    out.put(
                            name.get(),
                            new CustomTemplateEntry(
                                    name.get(), partTitle(entry.get("title")), postTypes(entry.get("postTypes"))));
                }
            }
        }
        return Collections.unmodifiableMap(out);
    }

    private static List<String> postTypes(Object value) {
        if (!(value instanceof PhpArray types)) {
            return DEFAULT_POST_TYPES;
        }
        List<String> out = new ArrayList<>();
        for (Object type : types.values()) {
            if (type instanceof JsonNode node && node.isTextual()) {
                out.add(node.textValue());
            }
        }
        return List.copyOf(out);
    }

    private static List<String> patterns(Object value) {
        if (!(value instanceof PhpArray slugs)) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (Object slug : slugs.values()) {
            if (slug instanceof JsonNode node && node.isTextual()) {
                out.add(node.textValue());
            }
        }
        return List.copyOf(out);
    }

    /**
     * Whether this {@code theme.json} keeps {@code settings.layout}: a list, an empty object or an object whose keys
     * are all whole numbers is kept as it is; another object keeps only the known layout keys, and is dropped when
     * none is left; any other value is dropped.
     */
    private static boolean layout(JsonNode root) {
        if (root == null) {
            return false;
        }
        JsonNode settings = root.get("settings");
        if (settings == null || !settings.isObject()) {
            return false;
        }
        JsonNode layout = settings.get("layout");
        if (layout == null || !layout.isContainerNode()) {
            return false;
        }
        if (layout.isArray() || layout.isEmpty()) {
            return true;
        }
        boolean numeric = true;
        for (Iterator<String> keys = layout.fieldNames(); keys.hasNext(); ) {
            String key = keys.next();
            if (LAYOUT_KEYS.contains(key)) {
                return true;
            }
            numeric &= integerKey(key);
        }
        return numeric;
    }

    /** PHP's array key for a name: skipped when absent, {@code null}, a list or an object. */
    private static Optional<String> name(Object value) {
        if (!(value instanceof JsonNode node) || node.isNull() || node.isMissingNode()) {
            return Optional.empty();
        }
        if (node.isTextual()) {
            return Optional.of(node.textValue());
        }
        if (node.isBoolean()) {
            return Optional.of(node.booleanValue() ? "1" : "0");
        }
        if (node.isIntegralNumber() && node.canConvertToLong()) {
            return Optional.of(Long.toString(node.longValue()));
        }
        if (node.isNumber()) {
            return Optional.of(Long.toString(phpInt(node.doubleValue())));
        }
        return Optional.empty();
    }

    /** PHP's string form of a title or area: {@code ""} when absent or {@code null}. */
    /**
     * A part's or custom template's title: as {@link #text}, but a float zero of either sign reads as {@code "0"}
     * ({@code -0.0}, which PHP prints as {@code -0}, is false to PHP as {@code 0} is), so the title is taken as absent
     * where a part or a template is built.
     */
    private static String partTitle(Object value) {
        if (value instanceof JsonNode node && node.isFloatingPointNumber() && node.doubleValue() == 0) {
            return "0";
        }
        return text(value);
    }

    private static String text(Object value) {
        if (value instanceof PhpArray array) {
            return array.isEmpty() ? "" : "Array";
        }
        if (!(value instanceof JsonNode node) || node.isNull() || node.isMissingNode()) {
            return "";
        }
        if (node.isTextual()) {
            return node.textValue();
        }
        if (node.isBoolean()) {
            return node.booleanValue() ? "1" : "";
        }
        if (node.isIntegralNumber() && node.canConvertToLong()) {
            return Long.toString(node.longValue());
        }
        if (node.isNumber()) {
            return phpFloat(node.doubleValue());
        }
        return "";
    }

    /** PHP's float-to-integer conversion: truncated, wrapped to 64 bits; {@code 0} for infinities and NaN. */
    static long phpInt(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return 0;
        }
        return new BigDecimal(value).toBigInteger().longValue();
    }

    /** PHP's string form of a float (14 significant digits; exponent form below 1e-4 and from 1e14). */
    static String phpFloat(double value) {
        if (Double.isNaN(value)) {
            return "NAN";
        }
        if (Double.isInfinite(value)) {
            return value > 0 ? "INF" : "-INF";
        }
        if (value == 0) {
            return 1 / value < 0 ? "-0" : "0";
        }
        BigDecimal rounded = new BigDecimal(value)
                .round(new MathContext(14, RoundingMode.HALF_EVEN))
                .stripTrailingZeros();
        int exponent = rounded.precision() - rounded.scale() - 1;
        if (exponent < -4 || exponent >= 14) {
            String digits = rounded.unscaledValue().abs().toString();
            String mantissa = digits.charAt(0) + "." + (digits.length() > 1 ? digits.substring(1) : "0");
            return (rounded.signum() < 0 ? "-" : "") + mantissa + "E" + (exponent < 0 ? "-" : "+") + Math.abs(exponent);
        }
        return rounded.toPlainString();
    }

    /** Whether PHP keeps {@code key} as an integer array key: a canonical decimal that fits 64 bits. */
    private static boolean integerKey(String key) {
        if (key.isEmpty() || key.length() > 20) {
            return false;
        }
        int start = key.charAt(0) == '-' ? 1 : 0;
        if (start == key.length() || key.charAt(start) == '0' && key.length() > start + 1) {
            return false;
        }
        if (start == 1 && key.equals("-0")) {
            return false;
        }
        for (int i = start; i < key.length(); i++) {
            char c = key.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        try {
            Long.parseLong(key);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    // ---- the PHP form of a JSON value: lists and objects become ordered arrays keyed as PHP keys them

    private static final Object ABSENT = new Object();

    /** A PHP array: keys in order, values a {@link JsonNode} scalar or another {@code PhpArray}. */
    private static final class PhpArray extends LinkedHashMap<String, Object> {
        private static final long serialVersionUID = 1L;
    }

    /**
     * The PHP form of {@code node}: a list's keys are its indexes, an object's its names (PHP turns a canonical
     * decimal name into the same integer key as an index, which the shared text form gives too).
     */
    private static Object php(JsonNode node, int depth) {
        if (node == null || !node.isContainerNode()) {
            return node;
        }
        if (depth > MAX_DEPTH) {
            return null;
        }
        PhpArray out = new PhpArray();
        if (node.isArray()) {
            for (int i = 0; i < node.size(); i++) {
                out.put(Integer.toString(i), php(node.get(i), depth + 1));
            }
        } else {
            for (Iterator<Map.Entry<String, JsonNode>> fields = node.fields(); fields.hasNext(); ) {
                Map.Entry<String, JsonNode> field = fields.next();
                out.put(field.getKey(), php(field.getValue(), depth + 1));
            }
        }
        return out;
    }

    /** PHP's {@code array_replace_recursive(base, over)}, without changing either. */
    private static PhpArray replaceRecursive(PhpArray base, PhpArray over, int depth) {
        PhpArray out = new PhpArray();
        out.putAll(base);
        for (Map.Entry<String, Object> entry : over.entrySet()) {
            Object old = out.get(entry.getKey());
            Object value = entry.getValue();
            if (old instanceof PhpArray a && value instanceof PhpArray b && depth < MAX_DEPTH) {
                out.put(entry.getKey(), replaceRecursive(a, b, depth + 1));
            } else {
                out.put(entry.getKey(), value);
            }
        }
        return out;
    }

    @Override
    public String toString() {
        return "ThemeJsonLists[parts=" + templateParts.keySet() + ", custom=" + customTemplates.keySet() + "]";
    }
}
