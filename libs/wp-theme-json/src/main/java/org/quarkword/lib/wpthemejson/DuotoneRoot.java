package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.quarkword.lib.wpstyleengine.StyleEngine;

/**
 * The {@code :root} rule WordPress adds to the front end's global styles for the duotone presets the rendered blocks
 * used ({@code WP_Duotone::output_global_styles}), and the block editor's duotone entries, which cover every preset.
 */
public final class DuotoneRoot {

    private static final String FILTER_PREFIX = "wp-duotone-";

    private DuotoneRoot() {}

    /**
     * {@code :root{--wp--preset--duotone--<slug>:url(#wp-duotone-<kebab slug>);...}} for the used presets in first-use
     * order, or {@code ""} when none is used.
     *
     * <p>The presets are the merged settings' root {@code color.duotone} lists of every origin in order, each known by
     * {@code wp-duotone-} and its slug in kebab case; a later preset with the same key replaces the earlier one at the
     * earlier one's position. A used slug is matched as written ({@code wp-duotone-<slug>}), so a slug that is not in
     * kebab case finds nothing; unknown slugs, {@code null} and repeats are skipped. A preset prints its own slug as
     * written and, for a text {@code colors} value, that text instead of the filter URL. Block-level presets are never
     * used. The rule is stored as an inline item ({@link GlobalStylesheet#frontParts}); its notice is not returned.
     *
     * @param usedSlugsInOrder the duotone preset slugs the rendered blocks referenced, in rendering order
     */
    public static String css(ThemeJson merged, List<String> usedSlugsInOrder) {
        Objects.requireNonNull(merged, "merged");
        Objects.requireNonNull(usedSlugsInOrder, "usedSlugsInOrder");
        if (usedSlugsInOrder.isEmpty()) {
            return "";
        }
        Map<String, JsonNode> presets = presets(merged.tree());
        Map<String, JsonNode> used = new LinkedHashMap<>();
        for (String slug : usedSlugsInOrder) {
            if (slug == null) {
                continue;
            }
            String key = FILTER_PREFIX + slug;
            JsonNode preset = presets.get(key);
            if (preset != null) {
                used.putIfAbsent(key, preset);
            }
        }
        if (used.isEmpty()) {
            return "";
        }
        StringBuilder css = new StringBuilder(":root{");
        used.forEach((key, preset) -> appendDeclaration(css, key, preset));
        return GlobalStylesheet.inlineItem(css.append('}').toString(), new ArrayList<>());
    }

    /**
     * The block editor's duotone variables: {@code :root{--wp--preset--duotone--<slug>:<value>;...}} for every preset
     * of the merged settings' root {@code color.duotone} lists, in the order {@link #css} finds them (origin by origin,
     * a later preset of the same key in the earlier one's place), used or not; each written as {@link #css} writes a
     * used one. {@code ""} when there is no preset (WordPress's core data always has some). Not an inline item: the
     * editor settings carry the text as it is.
     */
    public static String allPresetsCss(ThemeJson merged) {
        Objects.requireNonNull(merged, "merged");
        Map<String, JsonNode> presets = presets(merged.tree());
        if (presets.isEmpty()) {
            return "";
        }
        StringBuilder css = new StringBuilder(":root{");
        presets.forEach((key, preset) -> appendDeclaration(css, key, preset));
        return css.append('}').toString();
    }

    /**
     * The SVG filter of every preset {@link #allPresetsCss} prints, in its order: the filter id
     * ({@code wp-duotone-<kebab slug>}) and the preset's colours, each value of a {@code colors} list as PHP writes it
     * as text (a value that is itself a list or an object left out); no colour when {@code colors} is not a list.
     */
    public static List<PresetFilter> allPresetFilters(ThemeJson merged) {
        Objects.requireNonNull(merged, "merged");
        List<PresetFilter> filters = new ArrayList<>();
        presets(merged.tree()).forEach((key, preset) -> {
            List<String> colors = new ArrayList<>();
            JsonNode list = PhpArrays.get(preset, "colors");
            if (PhpArrays.isArray(list)) {
                for (JsonNode color : PhpArrays.values(list)) {
                    if (!PhpArrays.isArray(color)) {
                        colors.add(PhpArrays.toPhpString(color));
                    }
                }
            }
            filters.add(new PresetFilter(key, colors));
        });
        return filters;
    }

    /**
     * One preset's SVG filter.
     *
     * @param id the filter id, {@code wp-duotone-} and the preset's slug in kebab case
     * @param colors the colours as text, in order
     */
    public record PresetFilter(String id, List<String> colors) {

        public PresetFilter {
            Objects.requireNonNull(id, "id");
            colors = List.copyOf(colors);
        }
    }

    private static void appendDeclaration(StringBuilder css, String key, JsonNode preset) {
        JsonNode slug = PhpArrays.get(preset, "slug");
        JsonNode colors = PhpArrays.get(preset, "colors");
        css.append("--wp--preset--duotone--")
                .append(PhpArrays.toPhpString(slug))
                .append(':');
        if (colors.isTextual()) {
            css.append(colors.textValue());
        } else {
            css.append("url(#").append(key).append(')');
        }
        css.append(';');
    }

    /** The duotone presets of every origin by their filter key, a later one replacing an earlier one in place. */
    private static Map<String, JsonNode> presets(JsonNode data) {
        Map<String, JsonNode> out = new LinkedHashMap<>();
        JsonNode byOrigin = PhpArrays.getPath(data, "settings", "color", "duotone");
        if (!PhpArrays.isArray(byOrigin)) {
            return out;
        }
        for (JsonNode presets : PhpArrays.values(byOrigin)) {
            if (!PhpArrays.isArray(presets)) {
                continue;
            }
            for (JsonNode preset : PhpArrays.values(presets)) {
                if (preset.isTextual()) {
                    continue;
                }
                JsonNode slug = PhpArrays.get(preset, "slug");
                if (PhpArrays.isArray(slug)) {
                    continue;
                }
                String kebab = StyleEngine.toKebabCase(PhpArrays.toPhpString(slug));
                out.put(FILTER_PREFIX + kebab, preset);
            }
        }
        return out;
    }
}
