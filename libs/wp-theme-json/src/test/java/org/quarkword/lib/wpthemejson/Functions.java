package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.quarkword.testing.wporacle.OracleJson;

/**
 * The library's side of each driver function: {@link #ours} answers a parity case as the driver answers it, and
 * {@link #comparable} brings both answers to one text (PHP's array shapes, key order kept).
 */
final class Functions {

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private Functions() {}

    /** The library's answer to {@code fn} with the arguments {@code in}. */
    static JsonNode ours(String fn, ObjectNode in, ThemeJsonEnvironment environment) {
        return switch (fn) {
            case "migrate" -> ThemeJsonSchema.migrate(in.path("data"), origin(in));
            case "construct" ->
                in.has("data")
                        ? environment.create(in.get("data"), origin(in)).rawData()
                        : environment.empty().rawData();
            case "meta" ->
                environment
                        .metadata(in.path("block").asText())
                        .map(Functions::metadata)
                        .orElse(NODES.nullNode());
            case "decode" -> decoded(PhpArrays.decode(in.path("text").textValue()));
            case "php_string" -> phpString(in.path("value"));
            case "php_round" ->
                typed(NODES.numberNode(PhpText.round(
                        in.path("value").doubleValue(), in.path("places").intValue())));
            default -> construction(fn, in, environment);
        };
    }

    // construction

    /** The decode warning WordPress raises for a theme file, with the file path written as {@code <path>}. */
    static final String FILE_WARNING =
            "wp_trigger_error(wp_json_file_decode): Error when decoding a JSON file at path <path>: ";

    private static JsonNode construction(String fn, ObjectNode in, ThemeJsonEnvironment environment) {
        return switch (fn) {
            case "spacing" ->
                in.has("scale")
                        ? SpacingSizes.compute(
                                in.get("scale"),
                                environment.sanitizeTitle(),
                                environment.limits(),
                                new java.util.ArrayList<>())
                        : SpacingSizes.merge(in.path("base"), in.path("incoming"));
            case "viewport_queries" -> {
                ObjectNode out = NODES.objectNode();
                Viewports.mediaQueries(in.path("viewport")).forEach(out::put);
                yield out;
            }
            case "decode_file" -> {
                ThemeJsonFiles.Decoded decoded =
                        ThemeJsonFiles.decode(in.path("text").textValue());
                ObjectNode out = NODES.objectNode();
                out.set("data", environment.create(decoded.data(), Origin.THEME).rawData());
                ArrayNode warnings = out.putArray("warnings");
                decoded.warnings().forEach(w -> warnings.add(FILE_WARNING + w));
                yield out;
            }
            default -> merging(fn, in, environment);
        };
    }

    // merge

    private static JsonNode merging(String fn, ObjectNode in, ThemeJsonEnvironment environment) {
        if (!fn.equals("merge")) {
            return origins(fn, in, environment);
        }
        ThemeJson result = environment.empty();
        ArrayNode steps = NODES.arrayNode();
        for (JsonNode doc : in.path("docs")) {
            Origin origin = doc.has("origin") ? Origin.of(doc.get("origin").asText()) : Origin.THEME;
            result = result.merge(environment.create(doc.get("data"), origin));
            ObjectNode step = steps.addObject();
            step.set("raw", result.rawData());
            step.set("settings", result.settings());
            step.set("data", result.data());
        }
        return steps;
    }

    // origins

    /** WordPress's prefix of a refused block style registration's notice. */
    static final String REGISTER_NOTICE = "_doing_it_wrong(WP_Block_Styles_Registry::register): ";
    /** WordPress's prefix of the user data decode warning. */
    static final String USER_NOTICE = "wp_trigger_error(WP_Theme_JSON_Resolver::get_user_data): ";

    /**
     * The origin functions. The case's arguments carry the theme context the library's side reads as a resolver would:
     * {@code stylesheet}, {@code template}, {@code userContent} (null: no post), {@code supportValues} (what
     * {@code get_theme_support} answers, from php), {@code alreadyRegistered} (the block styles registered before the
     * partials), {@code registry} and {@code styleData} (block styles with style data the case registers).
     */
    private static JsonNode origins(String fn, ObjectNode in, ThemeJsonEnvironment environment) {
        try {
            return switch (fn) {
                case "blocks_origin" -> ThemeJsonOrigins.blocks(environment).rawData();
                case "core_origin" ->
                    ThemeJsonOrigins.core(environment, Optional.of(coreText())).rawData();
                case "theme_origin" ->
                    themeOrigin(
                                    in,
                                    withStyleData(in, environment),
                                    in.path("supports").asBoolean(true))
                            .rawData();
                case "supports_settings" -> supportsSettings(in);
                case "merged" ->
                    merged(
                                    in,
                                    withStyleData(in, environment),
                                    Origin.of(in.path("origin").asText()))
                            .rawData();
                case "variations" ->
                    variations(in, environment, in.path("scope").asText());
                case "registry" -> registry(in, environment);
                case "theme_uris" ->
                    ThemeFileUris.resolve(merged(in, environment, Origin.CUSTOM), uris(in))
                            .rawData();
                case "user_content" -> userContent(in, environment);
                default -> throw new IllegalArgumentException("no library function for " + fn);
            };
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private static String coreText;

    /** WordPress's {@code wp-includes/theme.json}, read from the release tree. */
    static synchronized String coreText() throws IOException, InterruptedException {
        if (coreText == null) {
            coreText = Files.readString(ReleaseTree.ensure().resolve("wp-includes/theme.json"));
        }
        return coreText;
    }

    /** The theme origin as a resolver builds it from the case's theme folders. */
    static ThemeJson themeOrigin(ObjectNode in, ThemeJsonEnvironment environment, boolean withSupports)
            throws IOException, InterruptedException {
        Path child = GeneratedThemes.dir(in.path("stylesheet").asText());
        Path parent = parentDir(in);
        Path childFile = child.resolve("theme.json");
        Path parentFile = parent == null ? null : parent.resolve("theme.json");
        boolean childHas = Files.isRegularFile(childFile);
        boolean parentHas = parentFile != null && Files.isRegularFile(parentFile);
        Optional<String> childText = childHas
                ? Optional.of(Files.readString(childFile))
                : parentHas ? Optional.of(Files.readString(parentFile)) : Optional.empty();
        Optional<String> parentText =
                childHas && parentHas ? Optional.of(Files.readString(parentFile)) : Optional.empty();
        Optional<ThemeJson> supports = withSupports
                ? Optional.of(ThemeSupportsData.toThemeJson(environment, supportValues(in), childHas || parentHas))
                : Optional.empty();
        Map<String, Map<String, JsonNode>> styleData = new LinkedHashMap<>();
        in.path("styleData").properties().forEach(block -> {
            Map<String, JsonNode> styles = new LinkedHashMap<>();
            block.getValue().properties().forEach(style -> styles.put(style.getKey(), style.getValue()));
            styleData.put(block.getKey(), styles);
        });
        return ThemeJsonOrigins.theme(
                environment,
                new ThemeSources(childText, parentText, supports, styleVariations(in, environment), styleData));
    }

    private static Path parentDir(ObjectNode in) throws IOException, InterruptedException {
        String template = in.path("template").asText(in.path("stylesheet").asText());
        return template.equals(in.path("stylesheet").asText()) ? null : GeneratedThemes.dir(template);
    }

    /** Both scopes of the theme's style variations. */
    static List<StyleVariation> styleVariations(ObjectNode in, ThemeJsonEnvironment environment)
            throws IOException, InterruptedException {
        Path child = GeneratedThemes.dir(in.path("stylesheet").asText());
        Path parent = parentDir(in);
        return StyleVariations.list(
                environment,
                GeneratedThemes.variationFiles(child),
                parent == null ? List.of() : GeneratedThemes.variationFiles(parent),
                child.toString(),
                parent == null ? "" : parent.toString());
    }

    private static Map<String, JsonNode> supportValues(ObjectNode in) {
        Map<String, JsonNode> values = new LinkedHashMap<>();
        in.path("supportValues").properties().forEach(e -> values.put(e.getKey(), e.getValue()));
        return values;
    }

    /** The environment with the block styles the case registers with style data. */
    private static ThemeJsonEnvironment withStyleData(ObjectNode in, ThemeJsonEnvironment environment) {
        if (!in.has("styleData")) {
            return environment;
        }
        Map<String, List<String>> registry = names(in.path("registry"));
        in.path("styleData")
                .properties()
                .forEach(block -> block.getValue()
                        .properties()
                        .forEach(style -> registry.computeIfAbsent(block.getKey(), k -> new ArrayList<>())
                                .add(style.getKey())));
        return environment.withRegisteredStyles(registry);
    }

    private static Map<String, List<String>> names(JsonNode byBlock) {
        Map<String, List<String>> out = new LinkedHashMap<>();
        byBlock.properties().forEach(e -> {
            List<String> names = new ArrayList<>();
            e.getValue().forEach(n -> names.add(n.asText()));
            out.put(e.getKey(), names);
        });
        return out;
    }

    private static JsonNode supportsSettings(ObjectNode in) throws IOException, InterruptedException {
        ObjectNode out = NODES.objectNode();
        out.set("support", in.path("supportValues").deepCopy());
        out.set("editor", ThemeSupportsData.editorSettings(supportValues(in)));
        Path child = GeneratedThemes.dir(in.path("stylesheet").asText());
        Path parent = parentDir(in);
        out.put(
                "hasThemeJson",
                Files.isRegularFile(child.resolve("theme.json"))
                        || (parent != null && Files.isRegularFile(parent.resolve("theme.json"))));
        return out;
    }

    /** The merged data up to an origin, each origin built as a resolver builds it. */
    static ThemeJson merged(ObjectNode in, ThemeJsonEnvironment environment, Origin upTo)
            throws IOException, InterruptedException {
        JsonNode content = in.path("userContent");
        ThemeJson user = content.isTextual()
                ? UserContent.read(environment, content.textValue()).data()
                : environment.create(NODES.objectNode(), Origin.CUSTOM);
        return ThemeJsonOrigins.merged(
                core(environment), blocks(environment), themeOrigin(in, environment, true), user, upTo);
    }

    /** The core and blocks origins per environment (documents are immutable, so one serves every case). */
    private static final Map<ThemeJsonEnvironment, ThemeJson[]> ORIGINS = new java.util.IdentityHashMap<>();

    private static synchronized ThemeJson[] cached(ThemeJsonEnvironment environment)
            throws IOException, InterruptedException {
        ThemeJson[] known = ORIGINS.get(environment);
        if (known == null) {
            known = new ThemeJson[] {
                ThemeJsonOrigins.core(environment, Optional.of(coreText())), ThemeJsonOrigins.blocks(environment)
            };
            ORIGINS.put(environment, known);
        }
        return known;
    }

    private static ThemeJson core(ThemeJsonEnvironment environment) throws IOException, InterruptedException {
        return cached(environment)[0];
    }

    private static ThemeJson blocks(ThemeJsonEnvironment environment) throws IOException, InterruptedException {
        return cached(environment)[1];
    }

    private static JsonNode variations(ObjectNode in, ThemeJsonEnvironment environment, String scope)
            throws IOException, InterruptedException {
        ArrayNode out = NODES.arrayNode();
        for (StyleVariation v : styleVariations(in, environment)) {
            if (v.blockScope() == scope.equals("block")) {
                out.add(v.data());
            }
        }
        return out;
    }

    private static JsonNode registry(ObjectNode in, ThemeJsonEnvironment environment)
            throws IOException, InterruptedException {
        Map<String, List<String>> already = names(in.path("alreadyRegistered"));
        Partials.Registrations registrations = Partials.registrations(styleVariations(in, environment), already);
        ObjectNode registry = NODES.objectNode();
        registrations.registry(already).forEach((block, names) -> {
            ObjectNode labels = registry.putObject(block);
            for (String name : names) {
                labels.put(name, name);
            }
        });
        registrations
                .byBlock()
                .forEach((block, styles) ->
                        styles.forEach(style -> ((ObjectNode) registry.get(block)).put(style.name(), style.label())));
        ObjectNode out = NODES.objectNode();
        out.set("registry", registry);
        ArrayNode notices = out.putArray("notices");
        registrations.warnings().forEach(w -> notices.add(REGISTER_NOTICE + w));
        return out;
    }

    /** {@code get_theme_file_uri} for the case's own theme: the child's file when it has it, else the parent's. */
    private static java.util.function.UnaryOperator<String> uris(ObjectNode in) {
        String stylesheet = in.path("stylesheet").asText();
        String template = in.path("template").asText(stylesheet);
        return rest -> {
            int start = 0;
            while (start < rest.length() && rest.charAt(start) == '/') {
                start++;
            }
            String file = rest.substring(start);
            String base = "http://example.org/wp-content/themes/";
            if (file.isEmpty() || file.equals("0")) {
                return base + stylesheet;
            }
            boolean inChild = !template.equals(stylesheet)
                    && Files.exists(TestThemes.DIR.resolve(stylesheet).resolve(file));
            return base + (inChild || template.equals(stylesheet) ? stylesheet : template) + "/" + file;
        };
    }

    private static JsonNode userContent(ObjectNode in, ThemeJsonEnvironment environment) {
        UserContent.Read read =
                UserContent.read(environment, in.path("userContent").textValue());
        ObjectNode out = NODES.objectNode();
        out.set("data", read.data().rawData());
        ArrayNode warnings = out.putArray("warnings");
        read.warnings().forEach(w -> warnings.add(USER_NOTICE + w));
        return out;
    }

    private static Origin origin(ObjectNode in) {
        return in.has("origin") ? Origin.of(in.get("origin").asText()) : Origin.THEME;
    }

    /** One answer as a comparable text: {@link PhpArrays#canonical} written out, key order kept. */
    static String comparable(JsonNode value) {
        try {
            return OracleJson.MAPPER.writeValueAsString(PhpArrays.canonical(value));
        } catch (JsonProcessingException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The block metadata as WordPress's array holds it, in WordPress's key order. */
    static JsonNode metadata(BlockMetadata m) {
        ObjectNode out = NODES.objectNode();
        out.put("selector", m.selector());
        ObjectNode selectors = out.putObject("selectors");
        m.selectors().forEach(selectors::set);
        ObjectNode elements = out.putObject("elements");
        m.elements().forEach(elements::put);
        if (m.duotone() != null) {
            out.put("duotone", m.duotone());
        }
        if (!m.styleVariations().isEmpty()) {
            ObjectNode variations = out.putObject("styleVariations");
            m.styleVariations().forEach(variations::put);
        }
        if (m.states() != null) {
            out.set("states", m.states());
        }
        return out;
    }

    private static JsonNode decoded(PhpArrays.Decoded decoded) {
        ObjectNode out = NODES.objectNode();
        out.set("value", decoded.value().map(Functions::typed).orElse(NODES.nullNode()));
        out.put("error", decoded.error().orElse("No error"));
        return out;
    }

    private static JsonNode phpString(JsonNode value) {
        ObjectNode out = NODES.objectNode();
        out.put("string", PhpArrays.toPhpString(value));
        out.put(
                "json",
                value.isFloatingPointNumber() ? PhpText.json(value.doubleValue()) : PhpArrays.toPhpString(value));
        return out;
    }

    /**
     * A decoded value in the driver's typed form: {@code ["a", [[key, value]...]]} with keys {@code ["i", n]} or
     * {@code ["s", text]}, {@code ["i", digits]}, {@code ["f", IEEE 754 bits in hex]}, {@code ["s", text]},
     * {@code ["b", flag]}, {@code ["n"]}.
     */
    static JsonNode typed(JsonNode v) {
        ArrayNode out = NODES.arrayNode();
        if (v.isObject() || v.isArray()) {
            out.add("a");
            ArrayNode entries = out.addArray();
            if (v.isArray()) {
                for (int i = 0; i < v.size(); i++) {
                    entries.addArray()
                            .add(NODES.arrayNode().add("i").add(Integer.toString(i)))
                            .add(typed(v.get(i)));
                }
            } else {
                for (Iterator<Map.Entry<String, JsonNode>> it = v.properties().iterator(); it.hasNext(); ) {
                    Map.Entry<String, JsonNode> e = it.next();
                    ArrayNode key = NODES.arrayNode()
                            .add(isIntegerKey(e.getKey()) ? "i" : "s")
                            .add(e.getKey());
                    entries.addArray().add(key).add(typed(e.getValue()));
                }
            }
        } else if (v.isIntegralNumber() && v.canConvertToLong()) {
            out.add("i").add(Long.toString(v.longValue()));
        } else if (v.isNumber()) {
            out.add("f").add(String.format(Locale.ROOT, "%016x", Double.doubleToRawLongBits(v.doubleValue())));
        } else if (v.isTextual()) {
            out.add("s").add(v.textValue());
        } else if (v.isBoolean()) {
            out.add("b").add(v.booleanValue());
        } else {
            out.add("n");
        }
        return out;
    }

    /** PHP turns a key that is a canonical decimal integer within 64 bits into an integer key. */
    static boolean isIntegerKey(String key) {
        if (key.isEmpty() || key.equals("-0") || key.equals("-")) {
            return false;
        }
        int start = key.charAt(0) == '-' ? 1 : 0;
        if (start == key.length() || (key.charAt(start) == '0' && key.length() > start + 1)) {
            return false;
        }
        for (int i = start; i < key.length(); i++) {
            if (key.charAt(i) < '0' || key.charAt(i) > '9') {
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
}
