package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Block style partials (style variation files with {@code blockTypes}) as block styles. */
public final class Partials {

    static final String NOT_A_BLOCK_NAME = "Block name must be a string or array.";
    static final String NOT_A_STYLE_NAME = "Block style name must be a string.";
    static final String STYLE_NAME_WITH_SPACE = "Block style name must not contain any spaces.";

    private Partials() {}

    /**
     * {@code wp_register_block_style_variations_from_theme_json_partials}: the block styles the partials add to the
     * block style registry. A partial with non-empty {@code styles} and {@code blockTypes} registers, for each block
     * type it lists, a style named by its {@code slug}, or else by its title in kebab case, labelled with its title,
     * unless that block type already has a style of that name. The registry refuses a block type that is not a text,
     * a style name that is not a text and a name holding a space; each refusal is a warning.
     *
     * @param variations the theme's style variations ({@link StyleVariations#list}); theme variations are ignored
     * @param alreadyRegistered the registry's style names per block type before the partials
     */
    public static Registrations registrations(
            List<StyleVariation> variations, Map<String, List<String>> alreadyRegistered) {
        Objects.requireNonNull(variations, "variations");
        Objects.requireNonNull(alreadyRegistered, "alreadyRegistered");
        Map<String, Set<String>> registered = new LinkedHashMap<>();
        alreadyRegistered.forEach((block, names) -> registered.put(block, new LinkedHashSet<>(names)));
        Map<String, List<PartialStyle>> byBlock = new LinkedHashMap<>();
        List<String> warnings = new ArrayList<>();
        for (StyleVariation variation : variations) {
            if (!variation.blockScope()) {
                continue;
            }
            JsonNode data = variation.tree();
            JsonNode types = blockTypes(data);
            JsonNode name = name(data);
            if (types == null || name == null) {
                continue;
            }
            String label = PhpArrays.toPhpString(PhpArrays.get(data, "title"));
            for (JsonNode type : PhpArrays.values(types)) {
                if (type.isContainerNode()) {
                    // WordPress stops on a list of block names here
                    continue;
                }
                String block = key(type);
                if (registered.getOrDefault(block, Set.of()).contains(key(name))) {
                    continue;
                }
                if (!type.isTextual()) {
                    warnings.add(NOT_A_BLOCK_NAME);
                } else if (!name.isTextual()) {
                    warnings.add(NOT_A_STYLE_NAME);
                } else if (name.textValue().indexOf(' ') >= 0) {
                    warnings.add(STYLE_NAME_WITH_SPACE);
                } else {
                    registered
                            .computeIfAbsent(block, k -> new LinkedHashSet<>())
                            .add(name.textValue());
                    byBlock.computeIfAbsent(block, k -> new ArrayList<>())
                            .add(new PartialStyle(name.textValue(), label));
                }
            }
        }
        return new Registrations(byBlock, warnings);
    }

    /**
     * The {@code blockTypes} of a partial that registers or is copied, or null: {@code styles} and {@code blockTypes}
     * non-empty and {@code blockTypes} a list or object.
     */
    static JsonNode blockTypes(JsonNode data) {
        JsonNode styles = PhpArrays.get(data, "styles");
        JsonNode types = PhpArrays.get(data, "blockTypes");
        if (PhpArrays.isEmpty(styles) || PhpArrays.isEmpty(types) || !PhpArrays.isArray(types)) {
            return null;
        }
        return types;
    }

    /**
     * A partial's style name: its {@code slug} unless that is null or missing, else its title in kebab case; null where
     * WordPress stops (a list or object as the slug, or as the title without a slug).
     */
    static JsonNode name(JsonNode data) {
        JsonNode slug = PhpArrays.get(data, "slug");
        if (PhpArrays.isSet(slug)) {
            return slug.isContainerNode() ? null : slug;
        }
        JsonNode title = PhpArrays.get(data, "title");
        if (title.isContainerNode()) {
            return null;
        }
        String text = title.isMissingNode() ? "" : PhpArrays.toPhpString(title);
        return PhpArrays.NODES.textNode(org.quarkword.lib.wpstyleengine.StyleEngine.toKebabCase(text));
    }

    /** The PHP array key a scalar becomes: a text as is, a number truncated, a boolean 1 or 0, null "". */
    static String key(JsonNode scalar) {
        if (scalar.isTextual()) {
            return scalar.textValue();
        }
        if (scalar.isBoolean()) {
            return scalar.booleanValue() ? "1" : "0";
        }
        if (scalar.isNumber()) {
            if (scalar.isIntegralNumber() && scalar.canConvertToLong()) {
                return Long.toString(scalar.longValue());
            }
            double d = scalar.doubleValue();
            return Double.isFinite(d) ? Long.toString((long) d) : "0";
        }
        return "";
    }

    /**
     * The block styles partials register.
     *
     * @param byBlock per block type, the styles registered, in registration order
     * @param warnings the registry's refusals, in order
     */
    public record Registrations(Map<String, List<PartialStyle>> byBlock, List<String> warnings) {

        public Registrations {
            Map<String, List<PartialStyle>> copy = new LinkedHashMap<>();
            Objects.requireNonNull(byBlock, "byBlock").forEach((block, styles) -> copy.put(block, List.copyOf(styles)));
            byBlock = java.util.Collections.unmodifiableMap(copy);
            warnings = List.copyOf(Objects.requireNonNull(warnings, "warnings"));
        }

        /**
         * The registry's style names per block type once these styles are registered after
         * {@code alreadyRegistered}: the registered names follow the earlier ones of their block type, and a block
         * type new to the registry comes after the others. Fit for {@link ThemeJsonEnvironment#withRegisteredStyles}.
         */
        public Map<String, List<String>> registry(Map<String, List<String>> alreadyRegistered) {
            Objects.requireNonNull(alreadyRegistered, "alreadyRegistered");
            Map<String, List<String>> out = new LinkedHashMap<>();
            alreadyRegistered.forEach((block, names) -> out.put(block, new ArrayList<>(names)));
            byBlock.forEach((block, styles) -> styles.forEach(
                    style -> out.computeIfAbsent(block, k -> new ArrayList<>()).add(style.name())));
            Map<String, List<String>> fixed = new LinkedHashMap<>();
            out.forEach((block, names) -> fixed.put(block, List.copyOf(names)));
            return java.util.Collections.unmodifiableMap(fixed);
        }
    }

    /**
     * One registered block style.
     *
     * @param name the style name
     * @param label its label, the partial's title
     */
    public record PartialStyle(String name, String label) {

        public PartialStyle {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(label, "label");
        }
    }
}
