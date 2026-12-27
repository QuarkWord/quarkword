package org.quarkword.theme;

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
import org.quarkword.lib.wpthemejson.PhpArrays;
import org.quarkword.lib.wpthemejson.ThemeJsonEnvironment;
import org.quarkword.lib.wpthemejson.ThemeJsonOrigins;
import org.quarkword.lib.wpthemejson.ThemeSources;
import org.quarkword.posts.SanitizeTitle;

/**
 * The lists WordPress reads from a theme's {@code theme.json} merged over its parent's: the template parts
 * ({@code wp_get_theme_data_template_parts()}), the custom templates ({@code wp_get_theme_data_custom_templates()}),
 * the pattern slugs, and whether layout settings are present. Nothing else of {@code theme.json} is read here.
 *
 * <p>The files are read and merged by the theme.json library as WordPress builds a theme's data (without the theme
 * supports, which hold none of these lists): each file decoded as PHP decodes it, a file without a {@code version} (or
 * with a {@code null} one) read as holding nothing, an older version migrated, unknown keys dropped, and the child's
 * file merged over the parent's key by key and list index by index, recursively, the child's value winning. The lists
 * are then read from the merged data.
 *
 * <p>Odd values read as WordPress reads them: an entry that is not an object, or has no {@code name}, is skipped; a
 * name, title or area that is not a text takes PHP's form of it (a number as its digits, {@code true} as {@code 1});
 * a name that is a list or an object, on which WordPress stops with an error, is skipped. The lists are read whole:
 * WordPress reads a list of 100,000 entries in about 50 ms. A file nested deeper than PHP decodes
 * ({@value #MAX_DEPTH} levels) reads as holding nothing, as in WordPress.
 *
 * <p>Made once per installed theme when the application starts; immutable.
 */
public final class ThemeJsonLists {

    /** No {@code theme.json} in the theme or its parent. */
    public static final ThemeJsonLists NONE = new ThemeJsonLists(false, Map.of(), Map.of(), List.of(), false);

    /** PHP's {@code json_decode} depth: no decoded value is nested deeper. */
    static final int MAX_DEPTH = PhpArrays.JSON_DEPTH;

    private static final List<String> DEFAULT_POST_TYPES = List.of("page");

    /** The environment the files are read in: no block types are needed for these lists. */
    private static final ThemeJsonEnvironment ENVIRONMENT = ThemeJsonEnvironment.of(List.of(), SanitizeTitle::of);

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
     * The lists of a theme whose own {@code theme.json} text is {@code child} and whose parent's is {@code parent}
     * (empty without a parent, or when that theme has none). Never throws: a text of any shape reads as WordPress
     * reads it, or as absent.
     */
    public static ThemeJsonLists of(Optional<String> child, Optional<String> parent) {
        Optional<String> own = child == null ? Optional.empty() : child;
        Optional<String> inherited = parent == null ? Optional.empty() : parent;
        if (own.isEmpty() && inherited.isEmpty()) {
            return NONE;
        }
        ThemeSources sources = own.isPresent()
                ? ThemeSources.of(own, inherited, Optional.empty())
                : ThemeSources.of(inherited, Optional.empty(), Optional.empty());
        JsonNode data = ThemeJsonOrigins.theme(ENVIRONMENT, sources).rawData();
        return new ThemeJsonLists(
                true,
                templateParts(php(data.get("templateParts"), 1)),
                customTemplates(php(data.get("customTemplates"), 1)),
                patterns(php(data.get("patterns"), 1)),
                layout(data));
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

    /** Whether the merged data keeps {@code settings.layout}, as WordPress keeps it once it has read the files. */
    private static boolean layout(JsonNode data) {
        JsonNode settings = data.get("settings");
        return settings != null && settings.isObject() && settings.has("layout");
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

    // ---- the PHP form of a JSON value: lists and objects become ordered arrays keyed as PHP keys them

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

    @Override
    public String toString() {
        return "ThemeJsonLists[parts=" + templateParts.keySet() + ", custom=" + customTemplates.keySet() + "]";
    }
}
