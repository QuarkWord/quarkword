package org.quarkword.coreblocks.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.jboss.logging.Logger;
import org.quarkword.coreblocks.CoreAssetData;
import org.quarkword.coreblocks.CoreIcons;
import org.quarkword.coreblocks.PlaylistTemplates;
import org.quarkword.coreblocks.SocialServices;
import org.quarkword.lib.wpkses.Allowlist;
import org.quarkword.lib.wpkses.Kses;

/**
 * The WordPress core data on the class path, under {@value #ROOT}: {@code index.txt} lists every file, the
 * {@code wp-includes/} tree holds the files WordPress ships ({@code blocks/<name>/block.json}, the icon library's
 * SVGs), and {@code data/} the icon manifest, the social services, the playlist templates, the core style handles,
 * the order WordPress registers the core blocks in, the core block patterns and the core pattern categories.
 * Everything is read once, when the bean is made, which is before
 * the block type registry asks for the core types; an icon's SVG is sanitised when it is first asked for, and kept. A
 * file the index lists but the class path lacks, or a data file that is not what the layout says, stops the
 * application: the data is incomplete. Without {@code index.txt} the data is absent, and one start-up line says so.
 */
@Singleton
public class ClasspathCoreAssetData implements CoreAssetData, CoreIcons, SocialServices, PlaylistTemplates {

    private static final Logger LOG = Logger.getLogger(ClasspathCoreAssetData.class);

    /** The WordPress release the data comes from. */
    public static final String VERSION = "7.1.3";

    /** The class-path directory of the data, with a final slash. */
    public static final String ROOT = "org/quarkword/wpcoreassets/" + VERSION + "/";

    /** The index of the data, relative to {@link #ROOT}: one path per line. */
    public static final String INDEX = "index.txt";

    private static final String BLOCKS = "wp-includes/blocks/";
    private static final String BLOCK_JSON = "/block.json";
    private static final String ICON_LIBRARY = "wp-includes/images/icon-library/";
    private static final String ICONS = "data/icons.json";
    private static final String SOCIAL_SERVICES = "data/social-services.json";
    private static final String PLAYLIST_TEMPLATES = "data/playlist-templates.html";
    private static final String STYLE_HANDLES = "data/style-handles.json";
    private static final String BLOCK_ORDER = "data/block-order.json";
    private static final String CORE_PATTERNS = "data/core-patterns.json";
    private static final String CORE_PATTERN_CATEGORIES = "data/core-pattern-categories.json";
    private static final String CORE = "core/";

    private static final ObjectMapper JSON = new ObjectMapper();

    /** The elements and attributes WordPress's icon registry keeps when it sanitises an icon's SVG. */
    private static final Allowlist ICON_ALLOWLIST = Allowlist.builder()
            .attribute("svg", "class")
            .attribute("svg", "xmlns")
            .attribute("svg", "width")
            .attribute("svg", "height")
            .attribute("svg", "viewbox")
            .attribute("svg", "aria-hidden")
            .attribute("svg", "role")
            .attribute("svg", "focusable")
            .attribute("path", "fill")
            .attribute("path", "fill-rule")
            .attribute("path", "d")
            .attribute("path", "transform")
            .attribute("polygon", "fill")
            .attribute("polygon", "fill-rule")
            .attribute("polygon", "points")
            .attribute("polygon", "transform")
            .attribute("polygon", "focusable")
            .build();

    private static final Kses KSES = Kses.wordPress();

    private final boolean present;
    private final Map<String, JsonNode> blocks;
    private final Map<String, Icon> icons;
    private final Map<String, Service> services;
    private final Optional<String> playlistTemplates;
    private final List<StyleHandle> styleHandles;
    private final List<CorePattern> corePatterns;
    private final List<CorePatternCategory> corePatternCategories;
    private final Map<String, Optional<String>> sanitizedIcons = new ConcurrentHashMap<>();

    private record StyleHandle(String handle, boolean theme, Optional<String> path) {}

    private record Icon(String label, String file) {}

    private record Service(String name, String icon) {}

    /**
     * A core block pattern as WordPress's pattern file gives it, in English: its name ({@code core/<file>}), title,
     * markup as the file holds it, and the fields the file sets.
     */
    public record CorePattern(
            String name,
            String title,
            String content,
            Optional<String> description,
            Optional<List<String>> categories,
            Optional<List<String>> keywords,
            Optional<List<String>> blockTypes) {}

    /** A core pattern category as WordPress registers it, in English. */
    public record CorePatternCategory(String name, String label, String description) {}

    /** The data on the class path of the application. */
    public ClasspathCoreAssetData() {
        this(classLoader());
    }

    /** The data on the class path of {@code loader}. */
    public ClasspathCoreAssetData(ClassLoader loader) {
        Objects.requireNonNull(loader, "loader");
        Optional<byte[]> index = resource(loader, INDEX);
        if (index.isEmpty()) {
            LOG.info("QuarkWord: the WordPress core data (org.quarkword:quarkword-wp-core-assets) is not on the class"
                    + " path, so no core block type is registered");
            this.present = false;
            this.blocks = Map.of();
            this.icons = Map.of();
            this.services = Map.of();
            this.playlistTemplates = Optional.empty();
            this.styleHandles = List.of();
            this.corePatterns = List.of();
            this.corePatternCategories = List.of();
            return;
        }
        List<String> paths =
                text(index.get()).lines().filter(line -> !line.isEmpty()).toList();
        Set<String> listed = new HashSet<>(paths);
        for (String required : List.of(
                ICONS,
                SOCIAL_SERVICES,
                PLAYLIST_TEMPLATES,
                STYLE_HANDLES,
                BLOCK_ORDER,
                CORE_PATTERNS,
                CORE_PATTERN_CATEGORIES)) {
            if (!listed.contains(required)) {
                throw incomplete(required + " is not in " + INDEX);
            }
        }
        Map<String, JsonNode> blockJson = new HashMap<>();
        for (String path : paths) {
            if (path.startsWith(BLOCKS) && path.endsWith(BLOCK_JSON)) {
                String name = path.substring(BLOCKS.length(), path.length() - BLOCK_JSON.length());
                if (name.isEmpty() || name.contains("/")) {
                    throw incomplete("unexpected block path " + path);
                }
                blockJson.put(CORE + name, json(loader, path));
            }
        }
        this.present = true;
        this.blocks = inOrder(blockJson, json(loader, BLOCK_ORDER));
        this.icons = icons(loader, listed);
        this.services = services(loader);
        this.playlistTemplates = Optional.of(text(required(loader, PLAYLIST_TEMPLATES)));
        this.styleHandles = styleHandles(loader);
        this.corePatterns = corePatterns(loader);
        this.corePatternCategories = corePatternCategories(loader);
    }

    private static ClassLoader classLoader() {
        ClassLoader context = Thread.currentThread().getContextClassLoader();
        return context != null ? context : ClasspathCoreAssetData.class.getClassLoader();
    }

    // CoreAssetData

    @Override
    public boolean present() {
        return present;
    }

    @Override
    public String wordPressVersion() {
        return VERSION;
    }

    @Override
    public List<String> blockNames() {
        return List.copyOf(blocks.keySet());
    }

    @Override
    public Optional<JsonNode> blockJson(String blockName) {
        Objects.requireNonNull(blockName, "blockName");
        return Optional.ofNullable(blocks.get(blockName)).map(JsonNode::deepCopy);
    }

    // CoreIcons

    /**
     * The icon's SVG as WordPress's icon registry holds it: the shipped file through {@code wp_kses} with the registry's
     * SVG allow-list ({@code svg}, {@code path} and {@code polygon} and their presentation attributes); empty when
     * nothing is left, as WordPress then has no content for the icon.
     */
    @Override
    public Optional<String> svg(String name) {
        Optional<Icon> icon = iconEntry(name);
        if (icon.isEmpty()) {
            return Optional.empty();
        }
        return sanitizedIcons.computeIfAbsent(
                name, key -> sanitizeIcon(icon.get().file()));
    }

    /** {@code wp_kses} with the icon registry's allow-list; PHP's empty ({@code ""}, {@code "0"}) means no content. */
    static Optional<String> sanitizeIcon(String svg) {
        String sanitized = KSES.sanitize(svg, ICON_ALLOWLIST);
        return sanitized.isEmpty() || sanitized.equals("0") ? Optional.empty() : Optional.of(sanitized);
    }

    @Override
    public Optional<String> label(String name) {
        return iconEntry(name).map(Icon::label);
    }

    @Override
    public List<String> names() {
        return List.copyOf(icons.keySet());
    }

    private Optional<Icon> iconEntry(String name) {
        return Optional.ofNullable(icons.get(Objects.requireNonNull(name, "name")));
    }

    // SocialServices

    @Override
    public Optional<String> name(String service) {
        return serviceEntry(service).map(Service::name);
    }

    @Override
    public Optional<String> icon(String service) {
        return serviceEntry(service).map(Service::icon);
    }

    @Override
    public List<String> services() {
        return List.copyOf(services.keySet());
    }

    private Optional<Service> serviceEntry(String service) {
        return Optional.ofNullable(services.get(Objects.requireNonNull(service, "service")));
    }

    // PlaylistTemplates

    @Override
    public Optional<String> html() {
        return playlistTemplates;
    }

    // style handles (implementation: the style registry reads them)

    /**
     * The style handles WordPress registers for its core blocks, each with its stylesheet's path relative to the site
     * root, empty when WordPress registers the handle without one (its {@code src} {@code false}). In order: each
     * block's {@code wp-block-<name>} and {@code -editor} handle and, under a block theme only, its {@code -theme}
     * handle, then the shared handles ({@code wp-block-library}, ...). Empty without the data.
     *
     * @param blockTheme whether the active theme is a block theme
     */
    public Map<String, Optional<String>> styleHandles(boolean blockTheme) {
        Map<String, Optional<String>> handles = new LinkedHashMap<>();
        for (StyleHandle handle : styleHandles) {
            if (blockTheme || !handle.theme()) {
                handles.put(handle.handle(), handle.path());
            }
        }
        return Collections.unmodifiableMap(handles);
    }

    // core patterns (implementation: the core pattern source and categories read them)

    /** The core block patterns, in the order WordPress registers them; empty without the data. */
    public List<CorePattern> corePatterns() {
        return corePatterns;
    }

    /** The core pattern categories, in the order WordPress registers them; empty without the data. */
    public List<CorePatternCategory> corePatternCategories() {
        return corePatternCategories;
    }

    // reading

    /**
     * The block files in WordPress's registration order: the order file names every core block that has a
     * {@code block.json} exactly once.
     */
    private static Map<String, JsonNode> inOrder(Map<String, JsonNode> blockJson, JsonNode order) {
        if (!order.isArray()) {
            throw incomplete(BLOCK_ORDER + " is not a list");
        }
        Map<String, JsonNode> ordered = new LinkedHashMap<>();
        for (JsonNode name : order) {
            if (!name.isTextual() || !blockJson.containsKey(name.textValue())) {
                throw incomplete(BLOCK_ORDER + " names " + name + ", which has no block.json");
            }
            if (ordered.put(name.textValue(), blockJson.get(name.textValue())) != null) {
                throw incomplete(BLOCK_ORDER + " names " + name + " twice");
            }
        }
        if (ordered.size() != blockJson.size()) {
            List<String> missing = new ArrayList<>(blockJson.keySet());
            missing.removeAll(ordered.keySet());
            missing.sort(null);
            throw incomplete(BLOCK_ORDER + " does not name " + String.join(", ", missing));
        }
        return ordered;
    }

    private static List<StyleHandle> styleHandles(ClassLoader loader) {
        JsonNode data = json(loader, STYLE_HANDLES);
        List<StyleHandle> handles = new ArrayList<>();
        for (String group : List.of("blocks", "shared")) {
            JsonNode list = data.get(group);
            if (list == null || !list.isArray()) {
                throw incomplete(STYLE_HANDLES + " has no " + group + " list");
            }
            for (JsonNode entry : list) {
                String kind = textField(entry, "kind", STYLE_HANDLES);
                JsonNode path = entry.get("path");
                if (path == null || !(path.isNull() || path.isTextual())) {
                    throw incomplete(STYLE_HANDLES + " has an entry without a path");
                }
                handles.add(new StyleHandle(
                        textField(entry, "handle", STYLE_HANDLES),
                        kind.equals("theme"),
                        Optional.ofNullable(path.textValue())));
            }
        }
        return List.copyOf(handles);
    }

    /** The icon manifest: each manifest name, prefixed {@code core/}, with its label and its file's SVG. */
    private static Map<String, Icon> icons(ClassLoader loader, Set<String> listed) {
        JsonNode manifest = json(loader, ICONS);
        if (!manifest.isObject()) {
            throw incomplete(ICONS + " is not an object");
        }
        Map<String, Icon> icons = new LinkedHashMap<>();
        for (Map.Entry<String, JsonNode> entry : manifest.properties()) {
            String label = textField(entry.getValue(), "label", ICONS);
            String file = textField(entry.getValue(), "filePath", ICONS);
            String path = ICON_LIBRARY + file;
            if (file.contains("/") || !listed.contains(path)) {
                throw incomplete("the icon file " + file + " is not in " + INDEX);
            }
            icons.put(CORE + entry.getKey(), new Icon(label, text(required(loader, path))));
        }
        return icons;
    }

    private static Map<String, Service> services(ClassLoader loader) {
        JsonNode table = json(loader, SOCIAL_SERVICES);
        if (!table.isObject()) {
            throw incomplete(SOCIAL_SERVICES + " is not an object");
        }
        Map<String, Service> services = new LinkedHashMap<>();
        for (Map.Entry<String, JsonNode> entry : table.properties()) {
            services.put(
                    entry.getKey(),
                    new Service(
                            textField(entry.getValue(), "name", SOCIAL_SERVICES),
                            textField(entry.getValue(), "icon", SOCIAL_SERVICES)));
        }
        return services;
    }

    private static List<CorePattern> corePatterns(ClassLoader loader) {
        JsonNode list = json(loader, CORE_PATTERNS);
        if (!list.isArray()) {
            throw incomplete(CORE_PATTERNS + " is not a list");
        }
        Set<String> known = Set.of("name", "title", "content", "description", "categories", "keywords", "blockTypes");
        List<CorePattern> patterns = new ArrayList<>();
        Set<String> names = new HashSet<>();
        for (JsonNode entry : list) {
            if (!entry.isObject()) {
                throw incomplete(CORE_PATTERNS + " has an entry that is not an object");
            }
            for (Map.Entry<String, JsonNode> field : entry.properties()) {
                if (!known.contains(field.getKey())) {
                    throw incomplete(CORE_PATTERNS + " has an entry with the unknown field " + field.getKey());
                }
            }
            String name = textField(entry, "name", CORE_PATTERNS);
            if (!name.startsWith(CORE) || !names.add(name)) {
                throw incomplete(CORE_PATTERNS + " names " + name + ", not a core pattern or twice");
            }
            patterns.add(new CorePattern(
                    name,
                    textField(entry, "title", CORE_PATTERNS),
                    textField(entry, "content", CORE_PATTERNS),
                    entry.has("description")
                            ? Optional.of(textField(entry, "description", CORE_PATTERNS))
                            : Optional.empty(),
                    texts(entry, "categories"),
                    texts(entry, "keywords"),
                    texts(entry, "blockTypes")));
        }
        return List.copyOf(patterns);
    }

    private static Optional<List<String>> texts(JsonNode entry, String field) {
        JsonNode value = entry.get(field);
        if (value == null) {
            return Optional.empty();
        }
        if (!value.isArray()) {
            throw incomplete(CORE_PATTERNS + " has a " + field + " that is not a list");
        }
        List<String> texts = new ArrayList<>();
        for (JsonNode item : value) {
            if (!item.isTextual()) {
                throw incomplete(CORE_PATTERNS + " has a " + field + " item that is not a text");
            }
            texts.add(item.textValue());
        }
        return Optional.of(List.copyOf(texts));
    }

    private static List<CorePatternCategory> corePatternCategories(ClassLoader loader) {
        JsonNode list = json(loader, CORE_PATTERN_CATEGORIES);
        if (!list.isArray()) {
            throw incomplete(CORE_PATTERN_CATEGORIES + " is not a list");
        }
        List<CorePatternCategory> categories = new ArrayList<>();
        for (JsonNode entry : list) {
            categories.add(new CorePatternCategory(
                    textField(entry, "name", CORE_PATTERN_CATEGORIES),
                    textField(entry, "label", CORE_PATTERN_CATEGORIES),
                    textField(entry, "description", CORE_PATTERN_CATEGORIES)));
        }
        return List.copyOf(categories);
    }

    private static String textField(JsonNode object, String field, String file) {
        JsonNode value = object.get(field);
        if (value == null || !value.isTextual()) {
            throw incomplete(file + " has an entry without a text " + field);
        }
        return value.textValue();
    }

    private static JsonNode json(ClassLoader loader, String path) {
        try {
            return JSON.readTree(required(loader, path));
        } catch (IOException e) {
            throw new IllegalStateException(
                    "QuarkWord: the WordPress core data file " + ROOT + path + " is not JSON", e);
        }
    }

    private static byte[] required(ClassLoader loader, String path) {
        return resource(loader, path).orElseThrow(() -> incomplete(path + " is listed but missing"));
    }

    private static Optional<byte[]> resource(ClassLoader loader, String path) {
        try (InputStream in = loader.getResourceAsStream(ROOT + path)) {
            return in == null ? Optional.empty() : Optional.of(in.readAllBytes());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String text(byte[] bytes) {
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static IllegalStateException incomplete(String detail) {
        return new IllegalStateException(
                "QuarkWord: the WordPress core data on the class path is incomplete: " + detail);
    }

    /** The paths {@code index.txt} lists, relative to {@link #ROOT}; empty without the data. */
    public static List<String> indexedPaths(ClassLoader loader) {
        Optional<byte[]> index = resource(loader, INDEX);
        if (index.isEmpty()) {
            return List.of();
        }
        List<String> paths = new ArrayList<>();
        text(index.get()).lines().filter(line -> !line.isEmpty()).forEach(paths::add);
        return List.copyOf(paths);
    }
}
