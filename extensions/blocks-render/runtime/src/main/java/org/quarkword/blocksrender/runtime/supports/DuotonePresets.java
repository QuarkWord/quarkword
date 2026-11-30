package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.jboss.logging.Logger;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.lib.wpstyleengine.StyleEngine;

/**
 * The duotone presets of the request's merged theme settings and the duotone the merged styles give whole block
 * types, read once per request as WordPress caches them.
 *
 * <p>The preset table holds every preset of {@code settings.color.duotone}, origin by origin ({@code default},
 * {@code theme}, {@code custom}), under {@code wp-duotone-} plus the kebab case of its {@code slug} (a slug that is
 * not text is written as PHP writes it, a missing one as {@code ""}); a later preset with the same id replaces the
 * earlier one in its place. A preset that is not an object, or whose slug is an array, is skipped and logged at debug
 * (WordPress stops with a type error there).
 *
 * <p>A block type's styles duotone is {@code styles.blocks.<name>.filter.duotone} when it is text and names a
 * preset ({@link #slug}) other than the text itself, for a type whose duotone selector WordPress's theme.json
 * metadata knows: a truthy legacy {@code color.__experimentalDuotone} support, or a {@code selectors.filter.duotone}
 * entry ({@link BlockSelectors} without the root fallback). A type with only the root selector has none.
 */
public final class DuotonePresets {

    private static final Logger LOG = Logger.getLogger(DuotonePresets.class);
    static final String PREFIX = "wp-duotone-";
    private static final List<String> ORIGINS = List.of("default", "theme", "custom");
    private static final String PRESET_FORM = "var:preset|duotone|";
    private static final String VARIABLE_FORM = "var(--wp--preset--duotone--";

    private final Map<String, JsonNode> table;
    private final JsonNode blockStyles;

    private DuotonePresets(SettingsSnapshot snapshot) {
        Map<String, JsonNode> presets = new LinkedHashMap<>();
        JsonNode duotone = snapshot.setting("color", "duotone").orElse(null);
        if (duotone != null && duotone.isObject()) {
            for (String origin : ORIGINS) {
                JsonNode list = duotone.get(origin);
                if (list == null || !list.isContainerNode()) {
                    continue;
                }
                for (JsonNode preset : list) {
                    if (!preset.isObject()) {
                        LOG.debugf("a duotone preset that is not an object is skipped: %s", preset);
                        continue;
                    }
                    JsonNode slug = preset.get("slug");
                    if (slug != null && slug.isContainerNode()) {
                        LOG.debugf("a duotone preset whose slug is an array is skipped: %s", preset);
                        continue;
                    }
                    presets.put(PREFIX + StyleEngine.toKebabCase(rawSlug(preset)), preset);
                }
            }
        }
        this.table = Collections.unmodifiableMap(presets);
        this.blockStyles = snapshot.style("blocks").orElse(null);
    }

    /** The request's presets, built from the scope's settings snapshot on the first call. */
    public static DuotonePresets of(RenderScope scope, SettingsSnapshot snapshot) {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(snapshot, "snapshot");
        return scope.slot(DuotonePresets.class, () -> new DuotonePresets(snapshot));
    }

    /** The presets of {@code snapshot}, not cached (for a caller outside a render). */
    public static DuotonePresets of(SettingsSnapshot snapshot) {
        return new DuotonePresets(Objects.requireNonNull(snapshot, "snapshot"));
    }

    /** The preset table: id to preset, in table order. */
    public Map<String, JsonNode> table() {
        return table;
    }

    /** The preset under {@code id}, if any. */
    public Optional<JsonNode> preset(String id) {
        return Optional.ofNullable(table.get(id));
    }

    /**
     * The duotone slug a block type's styles give it, as described in the class comment; empty when the type has
     * none.
     */
    public Optional<String> blockSlug(BlockType type) {
        if (blockStyles == null || !blockStyles.isObject()) {
            return Optional.empty();
        }
        JsonNode node = blockStyles.path(type.name()).path("filter").path("duotone");
        if (!node.isTextual() || node.textValue().isEmpty() || !hasThemeJsonSelector(type)) {
            return Optional.empty();
        }
        String value = node.textValue();
        String slug = slug(value);
        return slug.isEmpty() || slug.equals(value) ? Optional.empty() : Optional.of(slug);
    }

    private static boolean hasThemeJsonSelector(BlockType type) {
        JsonNode supports = type.supports();
        if (Supports.truthy(supports.path("color").get("__experimentalDuotone"))) {
            return true;
        }
        return BlockSelectors.of(type, List.of("filter", "duotone"), false).isPresent();
    }

    /**
     * The preset slug a duotone value names: at the leftmost {@code var} that starts either
     * {@code var:preset|duotone|} followed by a run of non-white-space characters (the run), or
     * {@code var(--wp--preset--duotone--} followed by a run that holds a {@code )} after at least one character (the
     * run up to its last {@code )}); {@code ""} when there is none. White space is ASCII space, tab, line feed,
     * vertical tab, form feed and carriage return.
     */
    public static String slug(String value) {
        Objects.requireNonNull(value, "value");
        int at = value.indexOf("var");
        while (at >= 0) {
            if (value.startsWith(PRESET_FORM, at)) {
                int start = at + PRESET_FORM.length();
                int end = runEnd(value, start);
                if (end > start) {
                    return value.substring(start, end);
                }
            } else if (value.startsWith(VARIABLE_FORM, at)) {
                int start = at + VARIABLE_FORM.length();
                int end = runEnd(value, start);
                int close = value.lastIndexOf(')', end - 1);
                if (close > start) {
                    return value.substring(start, close);
                }
            }
            at = value.indexOf("var", at + 1);
        }
        return "";
    }

    private static int runEnd(String value, int from) {
        int i = from;
        while (i < value.length() && !space(value.charAt(i))) {
            i++;
        }
        return i;
    }

    private static boolean space(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == 0x0B || c == '\f' || c == '\r';
    }

    /** The preset's {@code slug} as PHP writes it as text; {@code ""} when missing or null. */
    static String rawSlug(JsonNode preset) {
        String text = PhpText.scalar(preset.get("slug"));
        return text == null ? "" : text;
    }

    /**
     * The custom property value of a used preset: its {@code colors} when they are text, else {@code url(#<id>)}.
     */
    static String propertyValue(String id, JsonNode preset) {
        JsonNode colors = preset.get("colors");
        return colors != null && colors.isTextual() ? colors.textValue() : "url(#" + id + ")";
    }

    /**
     * The colours of a preset as the SVG filter reads them: each value of an array {@code colors} as PHP writes it as
     * text (an array value is left out and logged, where WordPress stops with a type error); none for anything else.
     */
    static List<String> colors(JsonNode colors) {
        List<String> out = new ArrayList<>();
        if (colors == null || !colors.isContainerNode()) {
            return out;
        }
        for (JsonNode color : colors) {
            String text = PhpText.scalar(color);
            if (text == null) {
                LOG.debugf("a duotone colour that is an array is left out: %s", color);
                continue;
            }
            out.add(text);
        }
        return out;
    }

    /** {@code :root{--wp--preset--duotone--<slug>:<value>;...}} for {@code used} (id to preset); "" when empty. */
    static String rootCss(Map<String, JsonNode> used) {
        if (used.isEmpty()) {
            return "";
        }
        StringBuilder css = new StringBuilder(":root{");
        used.forEach((id, preset) -> css.append("--wp--preset--duotone--")
                .append(rawSlug(preset))
                .append(':')
                .append(propertyValue(id, preset))
                .append(';'));
        return css.append('}').toString();
    }

    /**
     * WordPress's duotone editor settings: when the table has presets, {@code styles} gains the SVG filters of every
     * preset ({@code {"assets", "__unstableType": "svgs", "isGlobalStyles": false}}) and their custom properties
     * ({@code {"css", "__unstableType": "presets", "isGlobalStyles": false}}); {@code settings} is returned changed
     * (a copy), or as it is when there are no presets.
     */
    public ObjectNode editorSettings(ObjectNode settings, boolean scriptDebug) {
        Objects.requireNonNull(settings, "settings");
        ObjectNode out = settings.deepCopy();
        if (table.isEmpty()) {
            return out;
        }
        StringBuilder svgs = new StringBuilder();
        table.forEach((id, preset) -> svgs.append(DuotoneSvg.markup(id, colors(preset.get("colors")), scriptDebug)));
        JsonNode existing = out.get("styles");
        ArrayNode styles;
        if (existing instanceof ArrayNode list) {
            styles = list;
        } else {
            styles = JsonNodeFactory.instance.arrayNode();
            out.set("styles", styles);
        }
        ObjectNode assets = styles.addObject();
        assets.put("assets", svgs.toString());
        assets.put("__unstableType", "svgs");
        assets.put("isGlobalStyles", false);
        ObjectNode css = styles.addObject();
        css.put("css", rootCss(table));
        css.put("__unstableType", "presets");
        css.put("isGlobalStyles", false);
        return out;
    }
}
