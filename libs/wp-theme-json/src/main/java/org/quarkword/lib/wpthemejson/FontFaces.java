package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.quarkword.lib.wpkses.Kses;

/**
 * The {@code @font-face} rules of WordPress's {@code wp-fonts-local} element ({@code WP_Font_Face}), for font
 * families as {@link FontFamilies} reads them.
 */
public final class FontFaces {

    static final String FAMILY_WARNING = "Font font-family must be a non-empty string.";
    static final String SRC_WARNING = "Font src must be a non-empty string or an array of strings.";
    static final String SRC_ENTRY_WARNING = "Each font src must be a non-empty string.";
    static final String WEIGHT_WARNING = "Font font-weight must be a properly formatted string or integer.";

    private static final String OPEN = "<style class=\"wp-fonts-local\">\n";
    private static final String CLOSE = "\n</style>\n";

    /** The properties a face keeps, as WordPress lists them. */
    private static final Set<String> PROPERTIES = Set.of(
            "ascent-override",
            "descent-override",
            "font-display",
            "font-family",
            "font-stretch",
            "font-style",
            "font-weight",
            "font-variant",
            "font-feature-settings",
            "font-variation-settings",
            "line-gap-override",
            "size-adjust",
            "src",
            "unicode-range");

    private static final Set<String> DISPLAYS = Set.of("auto", "block", "fallback", "swap", "optional");

    /** The file formats in the order a face lists them: extension, then the name {@code format()} gives. */
    private static final String[][] FORMATS = {
        {"woff2", "woff2"}, {"woff", "woff"}, {"ttf", "truetype"}, {"eot", "embedded-opentype"}, {"otf", "opentype"}
    };

    private FontFaces() {}

    /**
     * The faces' text and the notices WordPress raised for the faces it dropped.
     *
     * @param css the {@code @font-face} rules ({@link FontFaces#css})
     * @param warnings the notices, one per dropped face, in order
     */
    public record Result(String css, List<String> warnings) {

        public Result {
            Objects.requireNonNull(css, "css");
            warnings = List.copyOf(warnings);
        }
    }

    /**
     * The faces' text with WordPress's notices ({@code _doing_it_wrong}) for the faces it drops: a face whose
     * {@code font-family} is not a non-empty text, whose {@code src} is empty or neither a text nor a list, has an
     * entry that is not a non-empty text, or whose {@code font-weight} is neither a text nor an integer.
     *
     * @param families the families in order, each a list (or object) of faces; a family that is not a list or object,
     *     and a face that is not an object or list (WordPress stops with a type error), are skipped without a notice
     */
    public static Result write(List<JsonNode> families) {
        Objects.requireNonNull(families, "families");
        List<String> warnings = new ArrayList<>();
        List<ObjectNode> faces = new ArrayList<>();
        for (JsonNode family : families) {
            if (family == null || !PhpArrays.isArray(family)) {
                continue;
            }
            for (JsonNode face : PhpArrays.values(family)) {
                if (!PhpArrays.isArray(face)) {
                    continue;
                }
                ObjectNode valid = validate(face, warnings);
                if (valid != null) {
                    faces.add(valid);
                }
            }
        }
        if (faces.isEmpty()) {
            return new Result("", warnings);
        }
        StringBuilder css = new StringBuilder();
        for (ObjectNode face : faces) {
            if (!css.isEmpty()) {
                css.append('\n');
            }
            css.append("@font-face{");
            declarations(face, css);
            css.append('}');
        }
        return new Result(Kses.stripAllTags(css.toString(), false), warnings);
    }

    /**
     * The faces' text as {@code WP_Font_Face::generate_and_print} prints it inside the element: each valid face's
     * {@code @font-face{...}} rule, joined by a line feed, passed through {@code wp_strip_all_tags}; {@code ""} when no
     * face survives.
     *
     * <p>A face's declarations are {@code font-family}, {@code font-style} (default {@code normal}),
     * {@code font-weight} (default {@code 400}), {@code font-display} ({@code fallback} by default and for any value
     * other than {@code auto}, {@code block}, {@code fallback}, {@code swap} or {@code optional}), then its other valid
     * properties in their order; a value PHP's {@code empty} treats as empty ({@code 0}, {@code "0"}, {@code ""}) is
     * left out. A family name with a space and no quote is put in double quotes. {@code src} lists the {@code data:}
     * URLs first, as {@code url(...)}, then the last file of each extension woff2, woff, ttf, eot and otf, as
     * {@code url('...') format('...')}; the extension is PHP's {@code pathinfo} extension of the whole URL, so a URL
     * with a query string or another extension is left out. An object {@code font-variation-settings} is written as
     * its keys and values with no separator between pairs. Values are written as PHP writes them in text (a list or
     * object as {@code Array}).
     *
     * @param families as for {@link #write}
     */
    public static String css(List<JsonNode> families) {
        return write(families).css();
    }

    /**
     * The {@code wp-fonts-local} element: {@code <style class="wp-fonts-local">}, a line feed, {@link #css}, a line
     * feed, {@code </style>} and a line feed; {@code ""} when the text is empty.
     *
     * @param families as for {@link #write}
     */
    public static String element(List<JsonNode> families) {
        return element(write(families));
    }

    /** The element for the faces' text, or {@code ""} when it is empty. */
    public static String element(Result faces) {
        Objects.requireNonNull(faces, "faces");
        return faces.css().isEmpty() ? "" : OPEN + faces.css() + CLOSE;
    }

    /** {@code validate_font_face_declarations}: the face with the defaults merged in, or null when it is dropped. */
    private static ObjectNode validate(JsonNode face, List<String> warnings) {
        ObjectNode f = PhpArrays.NODES.objectNode();
        f.put("font-family", "");
        f.put("font-style", "normal");
        f.put("font-weight", "400");
        f.put("font-display", "fallback");
        for (Iterator<Map.Entry<String, JsonNode>> it = PhpArrays.asObject(face).fields(); it.hasNext(); ) {
            Map.Entry<String, JsonNode> e = it.next();
            // integer keys are renumbered by the merge and never a property: they cannot survive
            if (!PhpArrays.isIntegerKey(e.getKey())) {
                f.set(e.getKey(), e.getValue());
            }
        }
        JsonNode family = f.get("font-family");
        if (PhpArrays.isEmpty(family) || !family.isTextual()) {
            warnings.add(FAMILY_WARNING);
            return null;
        }
        JsonNode src = f.path("src");
        if (PhpArrays.isEmpty(src) || (!src.isTextual() && !PhpArrays.isArray(src))) {
            warnings.add(SRC_WARNING);
            return null;
        }
        for (JsonNode url : urls(src)) {
            if (PhpArrays.isEmpty(url) || !url.isTextual()) {
                warnings.add(SRC_ENTRY_WARNING);
                return null;
            }
        }
        JsonNode weight = f.get("font-weight");
        if (!weight.isTextual() && !(weight.isIntegralNumber() && weight.canConvertToLong())) {
            warnings.add(WEIGHT_WARNING);
            return null;
        }
        JsonNode display = f.get("font-display");
        if (!display.isTextual() || !DISPLAYS.contains(display.textValue())) {
            f.put("font-display", "fallback");
        }
        f.retain(f.properties().stream()
                .map(Map.Entry::getKey)
                .filter(PROPERTIES::contains)
                .toList());
        return f;
    }

    /** {@code (array) $src}: a text as a one-entry list, a list or object's values. */
    private static List<JsonNode> urls(JsonNode src) {
        return src.isTextual() ? List.of(src) : PhpArrays.values(src);
    }

    /** {@code build_font_face_css} with {@code order_src}: the face's declarations. */
    private static void declarations(ObjectNode face, StringBuilder css) {
        String family = face.get("font-family").textValue();
        if (family.indexOf(' ') >= 0 && family.indexOf('"') < 0 && family.indexOf('\'') < 0) {
            family = '"' + family + '"';
        }
        for (Iterator<Map.Entry<String, JsonNode>> it = face.fields(); it.hasNext(); ) {
            Map.Entry<String, JsonNode> e = it.next();
            String key = e.getKey();
            String value;
            if (key.equals("font-family")) {
                value = family;
            } else if (key.equals("src")) {
                value = src(urls(e.getValue()));
            } else if (key.equals("font-variation-settings") && PhpArrays.isArray(e.getValue())) {
                value = variations(e.getValue());
            } else {
                if (PhpArrays.isEmpty(e.getValue())) {
                    continue;
                }
                value = PhpArrays.toPhpString(e.getValue());
            }
            if (!value.isEmpty() && !value.equals("0")) {
                css.append(key).append(':').append(value).append(';');
            }
        }
    }

    /** {@code order_src} then {@code compile_src}: the {@code src} value. */
    private static String src(List<JsonNode> urls) {
        List<String> data = new ArrayList<>();
        Map<String, String> byExtension = new HashMap<>();
        for (JsonNode node : urls) {
            String url = node.textValue();
            if (trim(url).startsWith("data:")) {
                data.add(url);
            } else {
                byExtension.put(extension(url), url);
            }
        }
        StringBuilder out = new StringBuilder();
        for (String url : data) {
            out.append(", url(").append(url).append(')');
        }
        for (String[] format : FORMATS) {
            String url = byExtension.get(format[0]);
            if (url != null && !url.isEmpty() && !url.equals("0")) {
                out.append(", url('")
                        .append(url)
                        .append("') format('")
                        .append(format[1])
                        .append("')");
            }
        }
        return out.isEmpty() ? "" : out.substring(2);
    }

    /** {@code compile_variations}: each key and value joined by a space, the pairs with nothing between them. */
    private static String variations(JsonNode settings) {
        StringBuilder out = new StringBuilder();
        for (Iterator<Map.Entry<String, JsonNode>> it =
                        PhpArrays.asObject(settings).fields();
                it.hasNext(); ) {
            Map.Entry<String, JsonNode> e = it.next();
            out.append(e.getKey()).append(' ').append(PhpArrays.toPhpString(e.getValue()));
        }
        return out.toString();
    }

    /**
     * PHP's {@code pathinfo($url, PATHINFO_EXTENSION)}: the text after the last dot of the last part of the path
     * (trailing slashes ignored); {@code ""} when that part has no dot.
     */
    static String extension(String url) {
        int end = url.length();
        while (end > 0 && url.charAt(end - 1) == '/') {
            end--;
        }
        int start = url.lastIndexOf('/', end - 1) + 1;
        int dot = url.lastIndexOf('.', end - 1);
        return dot < start ? "" : url.substring(dot + 1, end);
    }

    /** PHP's {@code trim}: space, tab, line feed, carriage return, NUL and vertical tab removed from both ends. */
    private static String trim(String text) {
        int start = 0;
        int end = text.length();
        while (start < end && isTrimmed(text.charAt(start))) {
            start++;
        }
        while (end > start && isTrimmed(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(start, end);
    }

    private static boolean isTrimmed(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\0' || c == '\u000B';
    }
}
