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
import org.quarkword.lib.wpstyleengine.StyleEngine;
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
                default -> styles(fn, in, environment);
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
    static java.util.function.UnaryOperator<String> uris(ObjectNode in) {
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

    // nodes, declarations, fluid sizes, preset variables and classes

    /** WordPress's origins in their order: the stylesheet's default. */
    static final List<Origin> VALID_ORIGINS = List.of(Origin.values());

    private static JsonNode styles(String fn, ObjectNode in, ThemeJsonEnvironment environment)
            throws IOException, InterruptedException {
        return switch (fn) {
            case "nodes" -> nodes(in, environment);
            case "fluid" -> fluid(in);
            case "stylesheet" -> stylesheet(in, environment);
            case "kebab" -> NODES.textNode(StyleEngine.toKebabCase(PhpArrays.toPhpString(in.path("text"))));
            case "properties" -> properties(in);
            case "protected" -> protectedCall(in.path("name").asText(), in.path("args"));
            default -> sheets(fn, in, environment);
        };
    }

    /** The case's document: the merged data of its theme context, or its data constructed for its origin. */
    static ThemeJson document(ObjectNode in, ThemeJsonEnvironment environment)
            throws IOException, InterruptedException {
        if (in.path("merged").asBoolean(false)) {
            return merged(in, environment, Origin.CUSTOM);
        }
        return environment.create(in.path("data"), origin(in));
    }

    /** The site's settings the case was run with: given by php, or the merged document's own. */
    private static JsonNode siteSettings(ObjectNode in, ThemeJson document) {
        return in.has("siteSettings") ? in.get("siteSettings") : document.settings();
    }

    private static JsonNode nodes(ObjectNode in, ThemeJsonEnvironment environment)
            throws IOException, InterruptedException {
        ThemeJson document = document(in, environment);
        ObjectNode out = NODES.objectNode();
        ArrayNode style = out.putArray("style");
        document.styleNodes(
                        in.path("includeVariations").asBoolean(false),
                        in.path("excludeBlockNodes").asBoolean(false))
                .forEach(n -> style.add(node(n)));
        ArrayNode setting = out.putArray("setting");
        document.settingNodes().forEach(n -> setting.add(node(n)));
        return out;
    }

    /** A node as the driver writes it. */
    static JsonNode node(StyleNode n) {
        ObjectNode out = NODES.objectNode();
        out.set("path", keys(n.path()));
        out.put("selector", n.selector());
        out.put("media_query", n.mediaQuery());
        out.put("name", n.name());
        out.set("selectors", n.selectors() == null ? NODES.nullNode() : n.selectors());
        ArrayNode variations = out.putArray("variations");
        for (StyleNode v : n.variations()) {
            ObjectNode variation = variations.addObject();
            variation.set("path", keys(v.path()));
            variation.put("selector", v.selector());
            variation.set("name", key(v.name()));
        }
        return out;
    }

    /** Keys as PHP holds them: a canonical decimal integer is an integer key. */
    private static ArrayNode keys(List<String> path) {
        ArrayNode out = NODES.arrayNode();
        path.forEach(k -> out.add(key(k)));
        return out;
    }

    private static JsonNode key(String k) {
        return isIntegerKey(k) ? NODES.numberNode(Long.parseLong(k)) : NODES.textNode(k);
    }

    private static JsonNode fluid(ObjectNode in) {
        List<String> warnings = new ArrayList<>();
        JsonNode value;
        if (in.has("args")) {
            JsonNode args = in.get("args");
            JsonNode scale = PhpArrays.get(args, "scale_factor");
            value = FluidTypography.computed(
                            arg(args, "minimum_viewport_width"),
                            arg(args, "maximum_viewport_width"),
                            arg(args, "minimum_font_size"),
                            arg(args, "maximum_font_size"),
                            PhpArrays.isSet(scale) ? scale.asDouble() : 0,
                            warnings)
                    .<JsonNode>map(NODES::textNode)
                    .orElse(NODES.nullNode());
        } else if (in.has("raw")) {
            JsonNode options = in.path("options");
            List<String> units = new ArrayList<>();
            if (options.has("acceptable_units")) {
                options.get("acceptable_units").forEach(u -> units.add(u.asText()));
            } else {
                units.addAll(FluidTypography.DEFAULT_UNITS);
            }
            value = FluidTypography.valueAndUnit(
                            in.get("raw"),
                            options.path("coerce_to").asText(""),
                            options.has("root_size_value")
                                    ? options.get("root_size_value").asDouble()
                                    : FluidTypography.DEFAULT_ROOT_SIZE,
                            units,
                            warnings)
                    .<JsonNode>map(v -> {
                        ObjectNode o = NODES.objectNode();
                        o.put("value", v.value());
                        o.put("unit", v.unit());
                        return o;
                    })
                    .orElse(NODES.nullNode());
        } else {
            value = FluidTypography.sizeNode(
                    in.path("preset"),
                    in.has("settings") ? in.get("settings") : null,
                    in.get("siteSettings"),
                    warnings);
            if (value.isMissingNode()) {
                value = NODES.nullNode();
            }
        }
        return answer(value, warnings);
    }

    private static JsonNode arg(JsonNode args, String key) {
        JsonNode value = PhpArrays.get(args, key);
        return PhpArrays.isSet(value) ? value : NODES.nullNode();
    }

    private static JsonNode stylesheet(ObjectNode in, ThemeJsonEnvironment environment)
            throws IOException, InterruptedException {
        return sheet(in, environment);
    }

    private static JsonNode properties(ObjectNode in) {
        JsonNode args = in.path("args");
        Map<String, List<String>> properties = StyleProperties.PROPERTIES;
        JsonNode given = args.path(2);
        if (given.isObject()) {
            properties = new LinkedHashMap<>();
            for (Map.Entry<String, JsonNode> e : given.properties()) {
                List<String> path = new ArrayList<>();
                e.getValue().forEach(k -> path.add(k.asText()));
                properties.put(e.getKey(), path);
            }
        }
        List<String> warnings = new ArrayList<>();
        JsonNode selector = args.path(4);
        List<Rulesets.Declaration> declarations = StyleProperties.compute(
                args.path(0),
                args.has(1) ? args.get(1) : NODES.objectNode(),
                properties,
                args.has(3) && !args.get(3).isNull() ? args.get(3) : null,
                selector.isTextual() ? selector.textValue() : null,
                !PhpArrays.isEmpty(args.path(5)),
                in.get("siteSettings"),
                warnings);
        return answer(declarations(declarations), warnings);
    }

    private static JsonNode protectedCall(String name, JsonNode args) {
        return switch (name) {
            case "append_to_selector" ->
                NODES.textNode(
                        Selectors.append(args.path(0).asText(), args.path(1).asText()));
            case "prepend_to_selector" ->
                NODES.textNode(
                        Selectors.prepend(args.path(0).asText(), args.path(1).asText()));
            case "split_selector_list" -> {
                ArrayNode out = NODES.arrayNode();
                Selectors.split(args.path(0).asText()).forEach(out::add);
                yield out;
            }
            case "scope_selector" ->
                NODES.textNode(
                        Selectors.scope(args.path(0).asText(), args.path(1).asText()));
            case "get_block_style_variation_selector" ->
                NODES.textNode(
                        Selectors.variation(args.path(0).asText(), args.path(1).asText()));
            case "to_ruleset" -> {
                List<Rulesets.Declaration> list = new ArrayList<>();
                for (JsonNode d : args.path(1)) {
                    list.add(new Rulesets.Declaration(
                            d.path("name").asText(), d.has("value") ? d.get("value") : NODES.nullNode()));
                }
                yield NODES.textNode(Rulesets.toRuleset(args.path(0).asText(), list));
            }
            case "compute_theme_vars" -> declarations(PresetCss.themeVariables(args.path(0)));
            case "get_feature_selector" ->
                NODES.textNode(PresetCss.featureSelector(
                        args.path(0), args.path(1).asText(), args.path(2).asText()));
            default -> throw new IllegalArgumentException("no library side for " + name);
        };
    }

    private static JsonNode declarations(List<Rulesets.Declaration> declarations) {
        ArrayNode out = NODES.arrayNode();
        for (Rulesets.Declaration d : declarations) {
            out.addObject().put("name", d.name()).set("value", d.value());
        }
        return out;
    }

    private static JsonNode answer(JsonNode value, List<String> warnings) {
        ObjectNode out = NODES.objectNode();
        out.set("value", value);
        ArrayNode list = out.putArray("warnings");
        warnings.forEach(list::add);
        return out;
    }

    // layout, block and element rules, custom CSS and whole stylesheets

    private static JsonNode sheets(String fn, ObjectNode in, ThemeJsonEnvironment environment)
            throws IOException, InterruptedException {
        return switch (fn) {
            case "layout_definitions" -> LayoutDefinitions.asJson();
            case "sheet" -> sheet(in, environment);
            case "global_stylesheet" -> globalStylesheet(in, environment);
            case "global_settings" -> merged(in, environment, Origin.CUSTOM).settings();
            case "custom_css" ->
                NODES.textNode(CustomCss.process(
                        in.path("css").asText(), in.path("selector").asText()));
            default -> callers(fn, in, environment);
        };
    }

    /** The types of a case by WordPress's names. */
    static java.util.Set<StylesheetType> types(JsonNode names) {
        java.util.Set<StylesheetType> out = java.util.EnumSet.noneOf(StylesheetType.class);
        for (JsonNode name : names) {
            for (StylesheetType type : StylesheetType.values()) {
                if (type.key().equals(name.asText())) {
                    out.add(type);
                }
            }
        }
        return out;
    }

    /** The case's {@code get_stylesheet} options, filter and theme support as the library's options. */
    static StylesheetOptions options(ObjectNode in, JsonNode siteSettings) {
        JsonNode o = in.path("options");
        return StylesheetOptions.defaults()
                .withScope(o.path("scope").isTextual() ? o.path("scope").textValue() : null)
                .withRootSelector(
                        o.path("root_selector").isTextual()
                                ? o.path("root_selector").textValue()
                                : null)
                .withIncludeBlockStyleVariations(
                        o.path("include_block_style_variations").asBoolean(false))
                .withSkipRootLayoutStyles(o.path("skip_root_layout_styles").asBoolean(false))
                .withBaseLayoutStyles(o.path("base_layout_styles").asBoolean(false))
                .withExcludeBlockNodes(in.path("excludeBlockNodes").asBoolean(false))
                .withDisableLayoutStyles(in.path("disableLayoutStyles").asBoolean(false))
                .withSiteSettings(siteSettings);
    }

    private static JsonNode sheet(ObjectNode in, ThemeJsonEnvironment environment)
            throws IOException, InterruptedException {
        ThemeJson document = document(in, environment);
        java.util.Set<Origin> origins = new java.util.LinkedHashSet<>(VALID_ORIGINS);
        if (in.has("origins")) {
            origins.clear();
            for (JsonNode o : in.get("origins")) {
                origins.add(Origin.of(o.asText()));
            }
        }
        List<String> warnings = new ArrayList<>();
        String css = document.stylesheet(
                types(in.path("types")), origins, options(in, siteSettings(in, document)), warnings);
        ObjectNode out = NODES.objectNode();
        out.put("css", css);
        ArrayNode list = out.putArray("warnings");
        warnings.forEach(list::add);
        return out;
    }

    /** {@code wp_get_global_stylesheet(types)}: {@link GlobalStylesheet#of} on the case's merged data and facts. */
    private static JsonNode globalStylesheet(ObjectNode in, ThemeJsonEnvironment environment)
            throws IOException, InterruptedException {
        java.util.Set<StylesheetType> types =
                in.has("types") ? types(in.get("types")) : java.util.EnumSet.noneOf(StylesheetType.class);
        GlobalStylesheet.Css sheet = GlobalStylesheet.of(callerMerged(in, environment), types, facts(in));
        ObjectNode out = NODES.objectNode();
        out.put("css", sheet.css());
        ArrayNode list = out.putArray("warnings");
        sheet.warnings().forEach(list::add);
        return out;
    }

    // the callers: global stylesheet, front-end parts, editor entries, duotone root, resolved variables

    private static JsonNode callers(String fn, ObjectNode in, ThemeJsonEnvironment environment)
            throws IOException, InterruptedException {
        return switch (fn) {
            case "page" -> page(in, environment, false);
            case "duotone_page" -> page(in, environment, true);
            case "editor_styles" -> editorStyles(in, environment);
            case "resolve_vars" -> Variables.resolveStyles(merged(in, environment, Origin.CUSTOM));
            default -> userData(fn, in, environment);
        };
    }

    /** The merged data of the case's theme context with the theme's file URIs resolved, as the callers read it. */
    static ThemeJson callerMerged(ObjectNode in, ThemeJsonEnvironment environment)
            throws IOException, InterruptedException {
        return ThemeFileUris.resolve(merged(in, environment, Origin.CUSTOM), uris(in));
    }

    /**
     * The facts of the case's theme: a block theme has {@code templates/index.html} in the theme or its parent, a theme
     * has theme.json when either has the file, and the supports php reported say whether layout styles are disabled.
     */
    static CallerFacts facts(ObjectNode in) throws IOException, InterruptedException {
        Path child = GeneratedThemes.dir(in.path("stylesheet").asText());
        Path parent = parentDir(in);
        boolean hasThemeJson = Files.isRegularFile(child.resolve("theme.json"))
                || (parent != null && Files.isRegularFile(parent.resolve("theme.json")));
        boolean blockTheme = Files.isRegularFile(child.resolve("templates/index.html"))
                || (parent != null && Files.isRegularFile(parent.resolve("templates/index.html")));
        return new CallerFacts(
                blockTheme,
                hasThemeJson,
                !PhpArrays.isEmpty(in.path("supportValues").path("disable-layout-styles")));
    }

    /**
     * {@code page}: the front-end items for the case's {@code onDemand} and the style {@code queue} php reported, the
     * customizer CSS of {@code customizerCss}; {@code duotone_page} adds the duotone root of the {@code usedDuotone}
     * slugs as one more item when it is not empty.
     */
    private static JsonNode page(ObjectNode in, ThemeJsonEnvironment environment, boolean duotone)
            throws IOException, InterruptedException {
        ThemeJson merged = callerMerged(in, environment);
        java.util.Set<String> queue = new java.util.HashSet<>();
        in.path("queue").forEach(h -> queue.add(h.asText()));
        GlobalStylesheet.Parts parts = GlobalStylesheet.frontParts(
                merged,
                facts(in),
                in.path("customizerCss").isTextual() ? in.get("customizerCss").textValue() : "",
                in.path("onDemand").asBoolean(),
                queue::contains);
        ObjectNode out = NODES.objectNode();
        ArrayNode list = out.putArray("parts");
        parts.parts().forEach(list::add);
        if (duotone) {
            List<String> used = new ArrayList<>();
            in.path("usedDuotone").forEach(s -> used.add(s.asText()));
            String root = DuotoneRoot.css(merged, used);
            if (!root.isEmpty()) {
                list.add(root);
            }
        }
        ArrayNode warnings = out.putArray("warnings");
        parts.warnings().forEach(warnings::add);
        return out;
    }

    /** {@code editor_styles}: the entries as {@code {entries: [{css, __unstableType, isGlobalStyles}], warnings}}. */
    private static JsonNode editorStyles(ObjectNode in, ThemeJsonEnvironment environment)
            throws IOException, InterruptedException {
        GlobalStylesheet.EditorEntries entries =
                GlobalStylesheet.editorEntries(callerMerged(in, environment), facts(in));
        ObjectNode out = NODES.objectNode();
        ArrayNode list = out.putArray("entries");
        for (EditorStyle e : entries.entries()) {
            list.addObject()
                    .put("css", e.css())
                    .put("__unstableType", e.type())
                    .put("isGlobalStyles", e.isGlobalStyles());
        }
        ArrayNode warnings = out.putArray("warnings");
        entries.warnings().forEach(warnings::add);
        return out;
    }

    // user data safety: remove_insecure_properties, the global styles kses filter, is_safe_css_declaration

    /**
     * {@code insecure} and {@code kses_filter} as {@code {value, editCss}} ({@code false} for content the filter
     * empties); {@code safe_decl} as a boolean. The property and value of {@code safe_decl} are read as PHP's string
     * cast reads them.
     */
    private static JsonNode userData(String fn, ObjectNode in, ThemeJsonEnvironment environment) {
        boolean editCss = in.path("editCss").asBoolean(false);
        ObjectNode out = NODES.objectNode();
        switch (fn) {
            case "insecure" -> {
                Origin origin = in.has("origin") ? Origin.of(in.get("origin").asText()) : Origin.THEME;
                out.set("value", InsecureProperties.remove(environment, in.path("data"), origin, editCss));
            }
            case "kses_filter" ->
                out.set(
                        "value",
                        GlobalStylesFilter.filter(
                                        environment, in.path("content").textValue(), editCss)
                                .<JsonNode>map(NODES::textNode)
                                .orElse(NODES.booleanNode(false)));
            case "safe_decl" -> {
                return NODES.booleanNode(InsecureProperties.isSafeDeclaration(
                        PhpArrays.toPhpString(in.path("property")), PhpArrays.toPhpString(in.path("value"))));
            }
            default -> {
                return fonts(fn, in, environment);
            }
        }
        out.put("editCss", editCss);
        return out;
    }

    // font faces: wp-fonts-local

    /**
     * The font face functions: {@code font_faces} prints the given {@code fonts} (when not empty) or the case's theme
     * context's fonts ({@code stylesheet}, {@code template}, {@code userContent}), {@code variation_font_faces} the
     * theme's style variations' fonts, each as {@code {css, warnings}}; {@code fonts_from_theme_json},
     * {@code fonts_from_variations} and {@code fonts_from_settings} give the families.
     */
    private static JsonNode fonts(String fn, ObjectNode in, ThemeJsonEnvironment environment) {
        try {
            return switch (fn) {
                case "font_faces" -> {
                    JsonNode given = in.path("fonts");
                    yield faces(
                            PhpArrays.isEmpty(given) ? fontsFromThemeJson(in, environment) : PhpArrays.values(given));
                }
                case "variation_font_faces" -> faces(fontsFromVariations(in, environment));
                case "fonts_from_theme_json" -> families(fontsFromThemeJson(in, environment));
                case "fonts_from_variations" -> families(fontsFromVariations(in, environment));
                case "fonts_from_settings" -> families(FontFamilies.fromSettings(in.path("settings"), uris(in)));
                default -> throw new IllegalArgumentException("no library function for " + fn);
            };
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private static List<JsonNode> fontsFromThemeJson(ObjectNode in, ThemeJsonEnvironment environment)
            throws IOException, InterruptedException {
        return FontFamilies.fromSettings(merged(in, environment, Origin.CUSTOM).settings(), uris(in));
    }

    private static List<JsonNode> fontsFromVariations(ObjectNode in, ThemeJsonEnvironment environment)
            throws IOException, InterruptedException {
        return FontFamilies.fromVariations(styleVariations(in, environment), uris(in));
    }

    private static JsonNode faces(List<JsonNode> families) {
        FontFaces.Result faces = FontFaces.write(families);
        ObjectNode out = NODES.objectNode();
        out.put("css", FontFaces.element(faces));
        ArrayNode warnings = out.putArray("warnings");
        faces.warnings().forEach(warnings::add);
        return out;
    }

    private static JsonNode families(List<JsonNode> families) {
        ArrayNode out = NODES.arrayNode();
        families.forEach(out::add);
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
