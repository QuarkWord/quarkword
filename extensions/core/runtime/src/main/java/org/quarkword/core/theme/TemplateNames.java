package org.quarkword.core.theme;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * WordPress's rules for template names: the file check of its template lists, the slug of a list entry, and its
 * default template types and template part areas.
 */
public final class TemplateNames {

    private static final String PHP = ".php";
    private static final String HTML = ".html";

    /**
     * The class path resource holding WordPress's default template types and template part areas, as WordPress 7.1.3
     * gives them.
     */
    public static final String DEFAULTS_RESOURCE = "org/quarkword/core/theme/template-defaults.json";

    private TemplateNames() {}

    /**
     * WordPress's {@code get_default_block_template_types()}: the sixteen default template types, then one
     * {@code taxonomy-post_format-post-format-{format}} type per post format, by slug in WordPress's order. A template
     * whose slug is one of them is no custom template, and a theme file of that slug takes its title. Read once from
     * {@link #DEFAULTS_RESOURCE}; the map cannot be changed.
     */
    public static Map<String, DefaultTemplateType> defaultTypes() {
        return Defaults.TYPES;
    }

    /**
     * WordPress's {@code get_allowed_block_template_part_areas()}: the template part areas in WordPress's order. Read
     * once from {@link #DEFAULTS_RESOURCE}; the list cannot be changed.
     */
    public static List<TemplatePartArea> defaultPartAreas() {
        return Defaults.AREAS;
    }

    /**
     * One default template type.
     *
     * @param slug the template slug
     * @param title its title
     * @param description its description
     */
    public record DefaultTemplateType(String slug, String title, String description) {}

    /**
     * One template part area.
     *
     * @param area its name, as a part's area holds it
     * @param label its label
     * @param description its description
     * @param icon its icon's name
     * @param areaTag the HTML tag of a part of the area
     */
    public record TemplatePartArea(String area, String label, String description, String icon, String areaTag) {}

    /** The data file, read when first asked for. */
    private static final class Defaults {

        static final Map<String, DefaultTemplateType> TYPES;
        static final List<TemplatePartArea> AREAS;

        static {
            JsonNode root = read();
            Map<String, DefaultTemplateType> types = new LinkedHashMap<>();
            for (JsonNode type : root.path("default_template_types")) {
                String slug = text(type, "slug");
                types.put(slug, new DefaultTemplateType(slug, text(type, "title"), text(type, "description")));
            }
            List<TemplatePartArea> areas = new ArrayList<>();
            for (JsonNode area : root.path("default_template_part_areas")) {
                areas.add(new TemplatePartArea(
                        text(area, "area"),
                        text(area, "label"),
                        text(area, "description"),
                        text(area, "icon"),
                        text(area, "area_tag")));
            }
            TYPES = Collections.unmodifiableMap(types);
            AREAS = List.copyOf(areas);
        }

        private static JsonNode read() {
            ClassLoader loader = TemplateNames.class.getClassLoader();
            try (InputStream in = loader.getResourceAsStream(DEFAULTS_RESOURCE)) {
                if (in == null) {
                    throw new IllegalStateException("missing resource " + DEFAULTS_RESOURCE);
                }
                return new ObjectMapper().readTree(in);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        private static String text(JsonNode entry, String key) {
            JsonNode value = entry.get(key);
            if (value == null || !value.isTextual()) {
                throw new IllegalStateException(DEFAULTS_RESOURCE + " must hold the text " + key);
            }
            return value.textValue();
        }
    }

    /**
     * WordPress's {@code validate_file(path)} without an allowed list, on the path as {@code wp_normalize_path} gives
     * it (backslashes as slashes; a run of slashes after a character other than a line feed as one slash, so a leading
     * {@code //} stays): 1 for {@code ../} alone, for more than one {@code ../}, and for a {@code ../} anywhere but at
     * the end; 2 for a {@code :} as the second character (a Windows drive); else 0 (the empty path included). Linear in
     * the path.
     */
    public static int validateFile(String path) {
        // wp_normalize_path: backslashes as slashes, and (?<=.)/+ as one slash: a run after a character other than a
        // line feed becomes one slash; a run at the start or after a line feed keeps its first slash, and the rest of
        // it (which follows that slash) becomes one more
        StringBuilder collapsed = new StringBuilder(path.length());
        int run = 0;
        boolean folds = false;
        for (int i = 0; i < path.length(); i++) {
            char c = path.charAt(i) == '\\' ? '/' : path.charAt(i);
            if (c != '/') {
                run = 0;
                collapsed.append(c);
                continue;
            }
            if (run == 0) {
                folds = i > 0 && path.charAt(i - 1) != '\n';
            }
            run++;
            if (run == 1 || (run == 2 && !folds)) {
                collapsed.append('/');
            }
        }
        String normalized = collapsed.toString();
        if (normalized.equals("../")) {
            return 1;
        }
        int first = normalized.indexOf("../");
        if (first >= 0 && (normalized.indexOf("../", first + 1) >= 0 || !normalized.endsWith("../"))) {
            return 1;
        }
        if (normalized.length() > 1 && normalized.charAt(1) == ':') {
            return 2;
        }
        return 0;
    }

    /**
     * The block template slug WordPress looks a template list entry up by: the entry with one trailing {@code .php} or
     * {@code .html} removed, and nothing else. The extension is matched in lower case only ({@code single.PHP} stays
     * as it is), folders stay ({@code page-templates/full.php} gives {@code page-templates/full}), and an extension
     * followed by one final line feed is removed before it ({@code single.php} and a line feed give {@code single} and
     * the line feed), as WordPress's end-of-text match allows. Entries without such an extension are their own slug;
     * {@code null} gives {@code ""}.
     */
    public static String slugOf(String candidate) {
        if (candidate == null) {
            return "";
        }
        String stripped = withoutExtension(candidate);
        if (stripped != null) {
            return stripped;
        }
        if (candidate.endsWith("\n")) {
            String head = withoutExtension(candidate.substring(0, candidate.length() - 1));
            if (head != null) {
                return head + "\n";
            }
        }
        return candidate;
    }

    /** {@code name} without its trailing {@code .php} or {@code .html}; null when it ends with neither. */
    private static String withoutExtension(String name) {
        if (name.endsWith(PHP)) {
            return name.substring(0, name.length() - PHP.length());
        }
        if (name.endsWith(HTML)) {
            return name.substring(0, name.length() - HTML.length());
        }
        return null;
    }
}
