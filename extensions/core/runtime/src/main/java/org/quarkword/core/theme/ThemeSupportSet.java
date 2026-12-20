package org.quarkword.core.theme;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.LongNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.quarkword.core.runtime.PhpValues;

/**
 * A theme's supports as WordPress holds them in {@code $_wp_theme_features} once it has loaded: each feature's stored
 * value is {@code true} or the list of arguments it was added with, the first argument shaped by WordPress's rules for
 * that feature. Immutable; JSON values are copied in and out.
 *
 * <p>{@link #has(String)} and {@link #has(String, String)} answer as {@code current_theme_supports()},
 * {@link #get(String)} and {@link #get(String, String)} as {@code get_theme_support()}. A {@link Builder} makes the
 * calls a theme makes ({@code add_theme_support()}, {@code remove_theme_support()}) with WordPress's merge rules.
 */
public final class ThemeSupportSet {

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private static final String CUSTOM_HEADER = "custom-header";
    private static final String CUSTOM_BACKGROUND = "custom-background";
    private static final String CUSTOM_LOGO = "custom-logo";
    private static final String CUSTOM_HEADER_UPLOADS = "custom-header-uploads";
    private static final String WIDGETS_BLOCK_EDITOR = "widgets-block-editor";

    /** The features whose argument is an array of named settings, looked up by key. */
    private static final Set<String> KEYED = Set.of(CUSTOM_LOGO, CUSTOM_HEADER, CUSTOM_BACKGROUND);

    private final Map<String, JsonNode> features;

    private ThemeSupportSet(Map<String, JsonNode> features) {
        this.features = Collections.unmodifiableMap(features);
    }

    /** An empty builder: no feature at all, not even the two every WordPress theme has (see {@link Builder#base()}). */
    public static Builder builder() {
        return new Builder();
    }

    /** {@code current_theme_supports(feature)}: whether the feature was added and not removed. */
    public boolean has(String feature) {
        if (feature == null) {
            return false;
        }
        if (CUSTOM_HEADER_UPLOADS.equals(feature)) {
            return has(CUSTOM_HEADER, "uploads");
        }
        return features.containsKey(feature);
    }

    /**
     * {@code current_theme_supports(feature, argument)}:
     * <ul>
     *   <li>{@code post-thumbnails}: true when added for every type, else whether the argument is in its list;
     *   <li>{@code html5} and {@code post-formats}: whether the argument is in the list (exact text);
     *   <li>{@code custom-logo}, {@code custom-header} and {@code custom-background}: whether the setting named by the
     *       argument is truthy as PHP reads it;
     *   <li>any other feature: true when it was added, whatever the argument.
     * </ul>
     */
    public boolean has(String feature, String argument) {
        if (feature == null) {
            return false;
        }
        if (CUSTOM_HEADER_UPLOADS.equals(feature)) {
            return has(CUSTOM_HEADER, "uploads");
        }
        JsonNode stored = features.get(feature);
        if (stored == null) {
            return false;
        }
        return switch (feature) {
            case "post-thumbnails" -> stored.isBoolean() || containsText(firstArgument(stored), argument);
            case "html5", "post-formats" -> containsText(firstArgument(stored), argument);
            case CUSTOM_LOGO, CUSTOM_HEADER, CUSTOM_BACKGROUND ->
                !PhpValues.isEmpty(setting(firstArgument(stored), argument == null ? "" : argument));
            default -> true;
        };
    }

    /** {@code get_theme_support(feature)}: {@code true} or the stored argument list; empty when not supported. */
    public Optional<JsonNode> get(String feature) {
        if (feature == null) {
            return Optional.empty();
        }
        JsonNode stored = features.get(feature);
        return stored == null ? Optional.empty() : Optional.of(stored.deepCopy());
    }

    /**
     * {@code get_theme_support(feature, key)}: for {@code custom-logo}, {@code custom-header} and
     * {@code custom-background} the setting named by the key, empty when it is missing or null (WordPress answers
     * false); for any other feature its whole stored value, whatever the key. Empty when not supported.
     */
    public Optional<JsonNode> get(String feature, String key) {
        if (feature == null) {
            return Optional.empty();
        }
        JsonNode stored = features.get(feature);
        if (stored == null) {
            return Optional.empty();
        }
        if (!KEYED.contains(feature)) {
            return Optional.of(stored.deepCopy());
        }
        JsonNode value = setting(firstArgument(stored), key == null ? "" : key);
        return value == null || value.isNull() ? Optional.empty() : Optional.of(value.deepCopy());
    }

    /** The supported features, in the order they were first added. */
    public List<String> features() {
        return List.copyOf(features.keySet());
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ThemeSupportSet set
                && features.equals(set.features)
                && features().equals(set.features());
    }

    @Override
    public int hashCode() {
        return features.hashCode();
    }

    @Override
    public String toString() {
        return "ThemeSupportSet" + features;
    }

    private static JsonNode firstArgument(JsonNode stored) {
        return stored.isArray() && !stored.isEmpty() ? stored.get(0) : null;
    }

    private static boolean containsText(JsonNode list, String text) {
        if (list == null || text == null || !PhpArray.isArray(list)) {
            return false;
        }
        for (JsonNode value : list) {
            if (value.isTextual() && value.textValue().equals(text)) {
                return true;
            }
        }
        return false;
    }

    private static JsonNode setting(JsonNode settings, String key) {
        if (settings == null || !PhpArray.isArray(settings)) {
            return null;
        }
        return PhpArray.of(settings).get(key);
    }

    /**
     * The calls a theme makes while WordPress sets it up, in order. {@link #build()} then fills what WordPress fills
     * once it has loaded (the {@code custom-header} and {@code custom-background} defaults).
     */
    public static final class Builder {

        private static final String HTML5_NOTICE = "add_theme_support( 'html5' ): You need to pass an array of types.";
        private static final String FORMATS_NOTICE =
                "add_theme_support( 'post-formats' ): You need to pass an array of post formats.";

        private static final List<String> LEGACY_HTML5 = List.of("comment-list", "comment-form", "search-form");
        private static final List<String> BLOCK_HTML5 =
                List.of("comment-form", "comment-list", "search-form", "gallery", "caption", "style", "script");
        private static final Set<String> POST_FORMATS =
                Set.of("aside", "chat", "gallery", "link", "image", "quote", "status", "video", "audio");
        private static final Set<String> UNREMOVABLE = Set.of("editor-style", "widgets", "menus");

        /** The header settings that WordPress turns into constants: once set, their first value always wins. */
        private static final List<String> HEADER_CONSTANTS =
                List.of("header-text", "width", "height", "default-text-color", "default-image");
        /** The background settings that WordPress turns into constants. */
        private static final List<String> BACKGROUND_CONSTANTS = List.of("default-image", "default-color");
        /** The key WordPress uses for its own loaded-time call; it never survives in a theme's settings. */
        private static final String JIT_KEY = "__jit";

        private final LinkedHashMap<String, JsonNode> features = new LinkedHashMap<>();
        private final Map<String, JsonNode> headerConstants = new LinkedHashMap<>();
        private final Map<String, JsonNode> backgroundConstants = new LinkedHashMap<>();
        private final List<String> notices = new ArrayList<>();

        private Builder() {}

        /** The two features every theme has: {@code core-block-patterns} and {@code widgets-block-editor}. */
        public Builder base() {
            add("core-block-patterns", List.of());
            return add(WIDGETS_BLOCK_EDITOR, List.of());
        }

        /**
         * What WordPress adds for a block theme before the theme's own calls: {@code post-thumbnails},
         * {@code responsive-embeds}, {@code editor-styles}, {@code html5} (seven types) and
         * {@code automatic-feed-links}, before {@code widgets-block-editor}; then {@code block-templates} when
         * {@code blockTemplates} is set.
         */
        public Builder blockThemeDefaults(boolean blockTemplates) {
            addBefore(WIDGETS_BLOCK_EDITOR, "post-thumbnails", List.of());
            addBefore(WIDGETS_BLOCK_EDITOR, "responsive-embeds", List.of());
            addBefore(WIDGETS_BLOCK_EDITOR, "editor-styles", List.of());
            addBefore(WIDGETS_BLOCK_EDITOR, "html5", List.of(texts(BLOCK_HTML5)));
            addBefore(WIDGETS_BLOCK_EDITOR, "automatic-feed-links", List.of());
            if (blockTemplates) {
                add("block-templates", List.of());
            }
            return this;
        }

        /**
         * {@code add_theme_support(feature, ...args)}: stores {@code true} without arguments, else the arguments,
         * with WordPress's rule for the feature applied to the first one. A call WordPress refuses with a
         * {@code _doing_it_wrong} notice ({@code html5} or {@code post-formats} without a list) is recorded in
         * {@link #notices()}.
         *
         * @throws IllegalArgumentException for an argument that makes WordPress fail: a {@code post-thumbnails}
         *     argument that is not a list, a {@code custom-logo} argument that is not an array, or a
         *     {@code custom-header} or {@code custom-background} argument that is a text, a number or true
         */
        public Builder add(String feature, List<JsonNode> args) {
            if (feature == null) {
                return this;
            }
            List<JsonNode> copy = new ArrayList<>();
            if (args != null) {
                for (JsonNode arg : args) {
                    copy.add(arg == null ? NODES.nullNode() : arg.deepCopy());
                }
            }
            switch (feature) {
                case "post-thumbnails" -> addPostThumbnails(copy);
                case "html5" -> addHtml5(copy);
                case "post-formats" -> addPostFormats(copy);
                case CUSTOM_LOGO -> addCustomLogo(copy);
                case CUSTOM_HEADER_UPLOADS -> addSettings(features, CUSTOM_HEADER, List.of(uploads(true)), false);
                case CUSTOM_HEADER, CUSTOM_BACKGROUND -> addSettings(features, feature, copy, false);
                default -> store(features, feature, copy);
            }
            return this;
        }

        /**
         * {@code remove_theme_support(feature)}: false for {@code editor-style}, {@code widgets} and {@code menus}
         * and for a feature not supported; true once removed. {@code custom-header-uploads} adds {@code uploads}
         * false to {@code custom-header}, which an earlier value wins over.
         */
        public boolean remove(String feature) {
            if (feature == null || UNREMOVABLE.contains(feature)) {
                return false;
            }
            if (CUSTOM_HEADER_UPLOADS.equals(feature)) {
                if (!features.containsKey(CUSTOM_HEADER)) {
                    return false;
                }
                addSettings(features, CUSTOM_HEADER, List.of(uploads(false)), false);
                return true;
            }
            return features.remove(feature) != null;
        }

        /** The {@code _doing_it_wrong} notices WordPress gives for the calls so far, in order. */
        public List<String> notices() {
            return List.copyOf(notices);
        }

        /** The supports once WordPress has loaded: the {@code custom-header} and {@code custom-background} defaults. */
        public ThemeSupportSet build() {
            LinkedHashMap<String, JsonNode> loaded = new LinkedHashMap<>();
            features.forEach((feature, value) -> loaded.put(feature, value.deepCopy()));
            for (String feature : List.of(CUSTOM_HEADER, CUSTOM_BACKGROUND)) {
                if (loaded.containsKey(feature)) {
                    addSettings(loaded, feature, List.of(NODES.objectNode()), true);
                }
            }
            return new ThemeSupportSet(loaded);
        }

        private void addPostThumbnails(List<JsonNode> args) {
            if (args.isEmpty()) {
                store(features, "post-thumbnails", args);
                return;
            }
            JsonNode types = args.get(0);
            if (!PhpArray.isArray(types)) {
                throw new IllegalArgumentException(
                        "post-thumbnails takes a list of post types; WordPress fails on " + types.getNodeType());
            }
            JsonNode existing = features.get("post-thumbnails");
            if (existing != null && existing.isBoolean()) {
                return;
            }
            JsonNode existingTypes = existing == null ? null : firstArgument(existing);
            if (PhpArray.isArray(existingTypes)) {
                args.set(
                        0,
                        PhpArray.merge(PhpArray.of(existingTypes), PhpArray.of(types))
                                .unique()
                                .toJson());
            }
            store(features, "post-thumbnails", args);
        }

        private void addHtml5(List<JsonNode> args) {
            if (args.isEmpty() || PhpValues.isEmpty(args.get(0))) {
                notices.add(HTML5_NOTICE);
                args.clear();
                args.add(texts(LEGACY_HTML5));
            } else if (!PhpArray.isArray(args.get(0))) {
                notices.add(HTML5_NOTICE);
                return;
            }
            JsonNode existing = features.get("html5");
            JsonNode existingTypes = existing == null ? null : firstArgument(existing);
            if (PhpArray.isArray(existingTypes)) {
                args.set(
                        0,
                        PhpArray.merge(PhpArray.of(existingTypes), PhpArray.of(args.get(0)))
                                .toJson());
            }
            store(features, "html5", args);
        }

        private void addPostFormats(List<JsonNode> args) {
            if (args.isEmpty() || !PhpArray.isArray(args.get(0))) {
                notices.add(FORMATS_NOTICE);
                return;
            }
            PhpArray known = new PhpArray();
            for (Map.Entry<String, JsonNode> entry : PhpArray.of(args.get(0)).entries()) {
                JsonNode format = entry.getValue();
                if (!PhpArray.isArray(format) && POST_FORMATS.contains(PhpValues.toPhpString(format))) {
                    known.put(entry.getKey(), format);
                }
            }
            args.set(0, known.toJson());
            store(features, "post-formats", args);
        }

        private void addCustomLogo(List<JsonNode> args) {
            JsonNode given = args.isEmpty() ? NODES.objectNode() : args.get(0);
            if (!PhpArray.isArray(given)) {
                throw new IllegalArgumentException(
                        "custom-logo takes an array of settings; WordPress fails on " + given.getNodeType());
            }
            PhpArray settings = PhpArray.of(given);
            ObjectNode logo = NODES.objectNode();
            logo.set("width", keptOr(settings, "width", NODES.nullNode()));
            logo.set("height", keptOr(settings, "height", NODES.nullNode()));
            logo.set("flex-width", keptOr(settings, "flex-width", BooleanNode.FALSE));
            logo.set("flex-height", keptOr(settings, "flex-height", BooleanNode.FALSE));
            logo.set("header-text", keptOr(settings, "header-text", NODES.textNode("")));
            logo.set("unlink-homepage-logo", keptOr(settings, "unlink-homepage-logo", BooleanNode.FALSE));
            if (logo.get("width").isNull() && logo.get("height").isNull()) {
                logo.set("flex-width", BooleanNode.TRUE);
                logo.set("flex-height", BooleanNode.TRUE);
            }
            if (args.isEmpty()) {
                args.add(logo);
            } else {
                args.set(0, logo);
            }
            store(features, CUSTOM_LOGO, args);
        }

        /**
         * {@code custom-header} and {@code custom-background}: the earlier value of a setting wins, a setting that
         * became a constant always wins, and once loaded ({@code jit}) the defaults are filled in.
         */
        private void addSettings(Map<String, JsonNode> target, String feature, List<JsonNode> args, boolean jit) {
            boolean header = CUSTOM_HEADER.equals(feature);
            JsonNode given = args.isEmpty() ? null : args.get(0);
            PhpArray settings;
            if (given == null || given.isNull() || (given.isBoolean() && !given.booleanValue())) {
                settings = new PhpArray();
            } else if (PhpArray.isArray(given)) {
                settings = PhpArray.of(given);
            } else {
                throw new IllegalArgumentException(
                        feature + " takes an array of settings; WordPress fails on " + given.getNodeType());
            }
            if (!jit) {
                settings.remove(JIT_KEY);
            }
            JsonNode existing = target.get(feature);
            JsonNode existingSettings = existing == null ? null : firstArgument(existing);
            if (PhpArray.isArray(existingSettings)) {
                settings = PhpArray.merge(settings, PhpArray.of(existingSettings));
            }
            Map<String, JsonNode> constants = header ? headerConstants : backgroundConstants;
            for (String key : header ? HEADER_CONSTANTS : BACKGROUND_CONSTANTS) {
                JsonNode constant = constants.get(key);
                if (constant != null) {
                    settings.put(key, constant.deepCopy());
                } else if (settings.isSet(key)) {
                    JsonNode value = header ? headerConstant(key, settings.get(key)) : settings.get(key);
                    constants.put(key, value.deepCopy());
                    settings.put(key, value);
                }
            }
            List<JsonNode> stored = new ArrayList<>(args.isEmpty() ? List.of(NODES.nullNode()) : args);
            if (jit) {
                PhpArray loaded = PhpArray.merge(header ? headerDefaults() : backgroundDefaults(), settings);
                if (header) {
                    flexWhenEmpty(loaded, "width", "flex-width");
                    flexWhenEmpty(loaded, "height", "flex-height");
                    if (!PhpValues.isEmpty(loaded.get("default-image"))) {
                        loaded.put("random-default", BooleanNode.FALSE);
                    }
                }
                stored = new ArrayList<>(List.of(loaded.toJson()));
            } else {
                stored.set(0, settings.toJson());
            }
            store(target, feature, stored);
        }

        private static JsonNode headerConstant(String key, JsonNode value) {
            return switch (key) {
                case "width", "height" -> integer(PhpValues.toLong(value));
                case "header-text" -> BooleanNode.valueOf(!PhpValues.isEmpty(value));
                default -> value;
            };
        }

        private static void flexWhenEmpty(PhpArray settings, String size, String flex) {
            if (PhpValues.isEmpty(settings.get(size)) && PhpValues.isEmpty(settings.get(flex))) {
                settings.put(flex, BooleanNode.TRUE);
            }
        }

        private static PhpArray headerDefaults() {
            PhpArray defaults = new PhpArray();
            defaults.put("default-image", NODES.textNode(""));
            defaults.put("random-default", BooleanNode.FALSE);
            defaults.put("width", IntNode.valueOf(0));
            defaults.put("height", IntNode.valueOf(0));
            defaults.put("flex-height", BooleanNode.FALSE);
            defaults.put("flex-width", BooleanNode.FALSE);
            defaults.put("default-text-color", NODES.textNode(""));
            defaults.put("header-text", BooleanNode.TRUE);
            defaults.put("uploads", BooleanNode.TRUE);
            defaults.put("wp-head-callback", NODES.textNode(""));
            defaults.put("admin-head-callback", NODES.textNode(""));
            defaults.put("admin-preview-callback", NODES.textNode(""));
            defaults.put("video", BooleanNode.FALSE);
            defaults.put("video-active-callback", NODES.textNode("is_front_page"));
            return defaults;
        }

        private static PhpArray backgroundDefaults() {
            PhpArray defaults = new PhpArray();
            defaults.put("default-image", NODES.textNode(""));
            defaults.put("default-preset", NODES.textNode("default"));
            defaults.put("default-position-x", NODES.textNode("left"));
            defaults.put("default-position-y", NODES.textNode("top"));
            defaults.put("default-size", NODES.textNode("auto"));
            defaults.put("default-repeat", NODES.textNode("repeat"));
            defaults.put("default-attachment", NODES.textNode("scroll"));
            defaults.put("default-color", NODES.textNode(""));
            defaults.put("wp-head-callback", NODES.textNode("_custom_background_cb"));
            defaults.put("admin-head-callback", NODES.textNode(""));
            defaults.put("admin-preview-callback", NODES.textNode(""));
            return defaults;
        }

        private void addBefore(String anchor, String feature, List<JsonNode> args) {
            boolean existed = features.containsKey(feature);
            add(feature, args);
            if (existed || !features.containsKey(feature) || !features.containsKey(anchor)) {
                return;
            }
            JsonNode value = features.remove(feature);
            LinkedHashMap<String, JsonNode> reordered = new LinkedHashMap<>();
            features.forEach((name, stored) -> {
                if (name.equals(anchor)) {
                    reordered.put(feature, value);
                }
                reordered.put(name, stored);
            });
            features.clear();
            features.putAll(reordered);
        }

        private static void store(Map<String, JsonNode> target, String feature, List<JsonNode> args) {
            if (args.isEmpty()) {
                target.put(feature, BooleanNode.TRUE);
                return;
            }
            ArrayNode stored = NODES.arrayNode();
            for (JsonNode arg : args) {
                stored.add(PhpArray.normalize(arg));
            }
            target.put(feature, stored);
        }

        private static JsonNode keptOr(PhpArray settings, String key, JsonNode fallback) {
            return settings.has(key) ? settings.get(key) : fallback;
        }

        private static ObjectNode uploads(boolean value) {
            ObjectNode settings = NODES.objectNode();
            settings.put("uploads", value);
            return settings;
        }

        private static ArrayNode texts(List<String> values) {
            ArrayNode list = NODES.arrayNode();
            values.forEach(list::add);
            return list;
        }

        private static JsonNode integer(long value) {
            return value >= Integer.MIN_VALUE && value <= Integer.MAX_VALUE
                    ? IntNode.valueOf((int) value)
                    : LongNode.valueOf(value);
        }
    }
}
