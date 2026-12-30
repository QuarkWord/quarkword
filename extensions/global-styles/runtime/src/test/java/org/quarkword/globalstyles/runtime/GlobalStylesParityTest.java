package org.quarkword.globalstyles.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.quarkword.core.PostId;
import org.quarkword.globalstyles.FrontStyles;
import org.quarkword.globalstyles.ResolvedStyles;
import org.quarkword.globalstyles.ThemeSourceSet;
import org.quarkword.lib.wpthemejson.BlockTypeData;
import org.quarkword.lib.wpthemejson.CallerFacts;
import org.quarkword.lib.wpthemejson.GlobalStylesheet;
import org.quarkword.lib.wpthemejson.Origin;
import org.quarkword.lib.wpthemejson.PhpArrays;
import org.quarkword.lib.wpthemejson.StyleVariation;
import org.quarkword.lib.wpthemejson.StylesheetType;
import org.quarkword.lib.wpthemejson.ThemeFileUris;
import org.quarkword.lib.wpthemejson.UserDataLimits;
import org.quarkword.testing.wporacle.OracleJson;
import org.quarkword.testing.wporacle.ParityRun;
import org.quarkword.testing.wporacle.ParitySkipList;

/**
 * Compares each site's resolved global styles with WordPress 7.1.3 booted from the pinned release, one php process
 * per session of {@code parity-sessions.json}: the global settings and styles, whether the theme has a theme.json, the
 * merged data up to each origin, the theme's style variations, the block style registry and whether a user post was
 * found. QuarkWord's side reads the same theme folders, the session's block types, theme supports and declared block
 * styles as WordPress answered them, the release's core theme.json, without caps and without the guard (the parity
 * runs read WordPress's bytes). Every session also compares WordPress's global stylesheet (its sha256 and size) and
 * the front end's {@code global-styles} items for an empty queue, for every core block's style handle and for the
 * session's own queue, and with block assets not loading on demand, the stylesheet of an instance of every block
 * style variation the merged styles hold, and the font faces' element with the notices of the faces left out. The
 * comparison is active only with {@code -Pwp-parity}.
 */
class GlobalStylesParityTest {

    static final Path SESSIONS = Path.of("src/test/resources/parity-sessions.json");
    static final Path SKIPS = Path.of("src/test/resources/wp-parity-skip.txt");
    static final Path FAILURES = Path.of("target/wp-parity-failures.json");
    /**
     * The green run's comparisons (1847: 59 sessions, 30 of them guarded too, each with its front-end and font faces
     * aspects, and the variation instances over all sessions), rounded down to a multiple of 100.
     */
    static final int MIN_COMPARISONS = 1800;
    /**
     * The bound of the whole comparison: eight times its time on the machine it was measured on (24 s; the CI runners
     * are about two and a half times slower), rounded up to whole minutes.
     */
    static final int BOUND_MINUTES = 4;

    /** The id the driver's harness gives the user post it answers. */
    static final long USER_POST_ID = 4242;

    static final List<String> ORIGINS = List.of("default", "blocks", "theme", "custom");
    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    @Timeout(value = BOUND_MINUTES, unit = TimeUnit.MINUTES)
    void matchesWordPress() throws Exception {
        DirectoryThemeSourceFiles folders = folders();
        List<ParitySessions.Session> sessions = sessions(folders);
        ParityRun run = new ParityRun("global-styles", ParitySkipList.load(SKIPS), FAILURES);
        List<String> variationsLeftOut = new ArrayList<>();
        List<String> throwsSeen = compare(folders, sessions, run, variationsLeftOut);
        System.out.println("global-styles parity: " + sessions.size() + " sessions, " + run.comparisons()
                + " comparisons, " + run.mismatches().size() + " differences, " + variationsLeftOut.size()
                + " variation instances left out (a ref, compared through the pages)");
        run.assertParity(MIN_COMPARISONS);
        // a skip entry may excuse a difference from WordPress, never a QuarkWord exception
        assertThat(throwsSeen).as("sessions where QuarkWord threw").isEmpty();
    }

    /** The own test themes, then the release's themes. */
    static DirectoryThemeSourceFiles folders() throws IOException, InterruptedException {
        return new DirectoryThemeSourceFiles(
                "",
                List.of(
                        DirectoryThemeSourceFiles.OWN_THEMES,
                        ReleaseTree.ensure().resolve("wp-content/themes")));
    }

    /**
     * Runs every session in php, then compares QuarkWord's answers with WordPress's in {@code run}; returns the
     * sessions where QuarkWord threw. The variation instances left out of the comparison are added to
     * {@code variationsLeftOut}.
     */
    static List<String> compare(
            DirectoryThemeSourceFiles folders,
            List<ParitySessions.Session> sessions,
            ParityRun run,
            List<String> variationsLeftOut)
            throws IOException, InterruptedException {
        String core = Files.readString(ReleaseTree.ensure().resolve("wp-includes/theme.json"));
        Map<String, ParitySessions.Answers> answers = new LinkedHashMap<>();
        for (ParitySessions.Session session : sessions) {
            answers.put(
                    session.id(),
                    ParitySessions.run(
                            session, withVariationCss(withFonts(withFront(cases(guarded(session)), session)))));
        }
        List<String> units = new ArrayList<>(unitsIn(OracleJson.MAPPER.readTree(core)));
        for (ParitySessions.Session session : sessions) {
            units.addAll(unitsOf(folders, session));
        }
        PhpSanitizeTitle titles = PhpSanitizeTitle.fromPhp(units);
        List<String> throwsSeen = new ArrayList<>();
        for (ParitySessions.Session session : sessions) {
            ParitySessions.Answers wordpress = answers.get(session.id());
            Map<String, String> ours;
            try {
                ours = ours(folders, session, wordpress, core, titles);
            } catch (RuntimeException e) {
                throwsSeen.add(session.id() + ": " + e);
                ours = Map.of();
            }
            for (String aspect : ASPECTS) {
                String theirs = aspect.equals("user_post")
                        ? String.valueOf(!wordpress.value(aspect).isNull())
                        : comparable(wordpress.value(aspect));
                run.compare(session.id(), aspect, theirs, ours.getOrDefault(aspect, "missing"));
            }
            if (guarded(session)) {
                for (String aspect : GUARDED_ASPECTS) {
                    String theirs = aspect.equals(STYLESHEET)
                            ? comparable(wordpress.value(STYLESHEET))
                            : comparable(wordpress.value(aspect.substring(0, aspect.length() - GUARD.length())));
                    run.compare(session.id(), aspect, theirs, ours.getOrDefault(aspect, "missing"));
                }
            }
            for (String aspect : FRONT_ASPECTS) {
                run.compare(
                        session.id(),
                        aspect,
                        comparable(wordpress.value(aspect)),
                        ours.getOrDefault(aspect, "missing"));
            }
            compareFonts(session, wordpress, ours, run);
            compareVariationCss(session, wordpress, ours, run, variationsLeftOut);
        }
        return throwsSeen;
    }

    /** What each session compares, by the driver case that answers it. */
    static final List<String> ASPECTS = List.of(
            "settings",
            "styles",
            "has_json",
            "merged-default",
            "merged-blocks",
            "merged-theme",
            "merged-custom",
            "variations",
            "registry",
            "user_post");

    static final String GUARD = "-guard-on";
    static final String STYLESHEET = "stylesheet";

    /**
     * What a session of a release theme's style variation as the user post also compares with the guard on: the
     * guard keeps every value of those files, so the user origin, the merged data and WordPress's global stylesheet
     * (its sha256 and size) stay WordPress's.
     */
    static final List<String> GUARDED_ASPECTS =
            List.of("settings" + GUARD, "styles" + GUARD, "merged-custom" + GUARD, STYLESHEET);

    /** Whether the session is one of a release theme's style variations as the user post. */
    static boolean guarded(ParitySessions.Session session) {
        return session.id().startsWith("tt5-user/") || session.id().startsWith("tt4-user/");
    }

    /** The cases every session runs, in this order; the guarded sessions also ask for the global stylesheet. */
    static List<ParitySessions.Case> cases(boolean stylesheet) {
        List<ParitySessions.Case> cases = cases();
        if (stylesheet) {
            cases.add(ParitySessions.Case.of(STYLESHEET, "stylesheet-global"));
        }
        return cases;
    }

    /** The cases every session runs, in this order. */
    static List<ParitySessions.Case> cases() {
        List<ParitySessions.Case> cases = new ArrayList<>();
        cases.add(ParitySessions.Case.of("blocks", "blocks"));
        cases.add(ParitySessions.Case.of("declared", "declared_styles"));
        cases.add(ParitySessions.Case.of("supports", "supports"));
        cases.add(ParitySessions.Case.of("has_json", "has_json"));
        cases.add(ParitySessions.Case.of("settings", "settings"));
        cases.add(ParitySessions.Case.of("styles", "styles"));
        for (String origin : ORIGINS) {
            ParitySessions.Case merged = ParitySessions.Case.of("merged-" + origin, "merged");
            merged.in().put("origin", origin);
            cases.add(merged);
        }
        ParitySessions.Case variations = ParitySessions.Case.of("variations", "variations");
        variations.in().put("scope", "theme");
        cases.add(variations);
        cases.add(ParitySessions.Case.of("registry", "registry"));
        cases.add(ParitySessions.Case.of("user_post", "user_post"));
        return cases;
    }

    /** QuarkWord's answers for one session, as comparable texts by aspect. */
    static Map<String, String> ours(
            DirectoryThemeSourceFiles folders,
            ParitySessions.Session session,
            ParitySessions.Answers wordpress,
            String core,
            PhpSanitizeTitle titles)
            throws IOException {
        Map<String, List<String>> declared = DirectoryThemeSourceFiles.registry(wordpress.value("declared"));
        ThemeSourceSet sources = folders.sources(
                session.theme(), DirectoryThemeSourceFiles.supports(wordpress.value("supports")), declared);
        ThemeBundle bundle = ThemeBundle.build(
                sources, blockTypes(wordpress.value("blocks")), Optional.of(core), titles, UserDataLimits.none());
        Optional<SiteResolution.UserPost> post = Optional.ofNullable(session.userContent())
                .map(content -> new SiteResolution.UserPost(
                        PostId.of(USER_POST_ID), content, Instant.parse("2026-01-01T00:00:00Z")));
        SiteResolution site = SiteResolution.of(bundle, post, false);

        Map<String, String> out = new LinkedHashMap<>();
        out.put("settings", comparable(site.settings()));
        out.put("styles", comparable(site.styles()));
        out.put("has_json", comparable(NODES.booleanNode(bundle.themeHasThemeJson())));
        for (String origin : ORIGINS) {
            out.put(
                    "merged-" + origin,
                    comparable(site.merged(Origin.of(origin)).rawData()));
        }
        ArrayNode variations = NODES.arrayNode();
        for (StyleVariation variation : bundle.styleVariations()) {
            if (!variation.blockScope()) {
                variations.add(variation.data());
            }
        }
        out.put("variations", comparable(variations));
        // the registry the resolved styles answer: the declared styles (WordPress's), then the partials'
        ObjectNode registry = NODES.objectNode();
        ResolvedSiteStyles.of(site, sources.blockTheme(), folders)
                .blockStyleRegistry()
                .forEach((block, names) -> {
                    ArrayNode list = registry.putArray(block);
                    names.forEach(list::add);
                });
        out.put("registry", comparable(registry));
        out.put("user_post", String.valueOf(site.userPostId().isPresent()));
        if (guarded(session)) {
            SiteResolution guardedSite = SiteResolution.of(bundle, post, true);
            out.put("settings" + GUARD, comparable(guardedSite.settings()));
            out.put("styles" + GUARD, comparable(guardedSite.styles()));
            out.put("merged-custom" + GUARD, comparable(guardedSite.merged().rawData()));
            String css = GlobalStylesheet.of(
                            ThemeFileUris.resolve(
                                    guardedSite.merged(),
                                    path -> folders.themeFileUri(session.theme(), "http://example.org", path)),
                            EnumSet.noneOf(StylesheetType.class),
                            new CallerFacts(
                                    sources.blockTheme(),
                                    bundle.themeHasThemeJson(),
                                    sources.supports().has("disable-layout-styles")))
                    .css();
            ObjectNode sheet = NODES.objectNode().put("sha256", sha256(css));
            sheet.put("bytes", css.getBytes(StandardCharsets.UTF_8).length);
            out.put(STYLESHEET, comparable(sheet));
        }
        out.putAll(oursFront(folders, session, wordpress, sources, site));
        out.putAll(oursFonts(folders, sources, site));
        out.putAll(oursVariationCss(folders, wordpress, sources, site));
        return out;
    }

    // The page side: WordPress's global stylesheet and the front end's global-styles items, for every session.

    /** The front-end aspects every session compares, each answered by the driver case of the same id. */
    static final List<String> FRONT_ASPECTS =
            List.of("stylesheet-global", "front-empty", "front-core", "front-own", "front-all");

    /** The key of a session's own queue in {@code parity-sessions.json}. */
    static final String QUEUE_KEY = "queue";

    /**
     * {@code cases} followed by the front-end cases, last since WordPress's front-end call leaves a filter in place:
     * the global stylesheet, then the items for an empty queue, for every core block's style handle and for the
     * session's own queue, block assets loading on demand, and for an empty queue with them not on demand.
     */
    static List<ParitySessions.Case> withFront(List<ParitySessions.Case> cases, ParitySessions.Session session)
            throws IOException {
        List<ParitySessions.Case> out = new ArrayList<>(cases);
        out.add(ParitySessions.Case.of("stylesheet-global", "stylesheet-global"));
        out.add(front("front-empty", NODES.arrayNode(), true));
        out.add(front("front-core", NODES.textNode("core"), true));
        ArrayNode own = NODES.arrayNode();
        ownQueue(session).forEach(own::add);
        out.add(front("front-own", own, true));
        out.add(front("front-all", NODES.arrayNode(), false));
        return out;
    }

    private static ParitySessions.Case front(String id, JsonNode queue, boolean onDemand) {
        ParitySessions.Case c = ParitySessions.Case.of(id, "front");
        c.in().set(QUEUE_KEY, queue);
        c.in().put("onDemand", onDemand);
        return c;
    }

    /**
     * The session's own queue: its {@code queue} in {@code parity-sessions.json} (a variation-file session reads its
     * session's), else the file's {@code frontQueue}.
     */
    static List<String> ownQueue(ParitySessions.Session session) throws IOException {
        JsonNode file = OracleJson.MAPPER.readTree(SESSIONS.toFile());
        JsonNode queue = file.path("frontQueue");
        for (JsonNode s : file.path("sessions")) {
            String id = s.path("id").asText();
            if ((session.id().equals(id) || session.id().startsWith(id + "/")) && s.has(QUEUE_KEY)) {
                queue = s.get(QUEUE_KEY);
            }
        }
        List<String> out = new ArrayList<>();
        queue.forEach(handle -> out.add(handle.asText()));
        return out;
    }

    /**
     * QuarkWord's front-end answers for a session, through the site's {@link ResolvedStyles} for the driver's
     * address: the global stylesheet's digest and the items each front-end case asks for.
     */
    static Map<String, String> oursFront(
            DirectoryThemeSourceFiles folders,
            ParitySessions.Session session,
            ParitySessions.Answers wordpress,
            ThemeSourceSet sources,
            SiteResolution site)
            throws IOException {
        ResolvedStyles styles = ResolvedSiteStyles.of(
                site, sources.blockTheme(), sources.supports().has("disable-layout-styles"), folders);
        Map<String, String> out = new LinkedHashMap<>();
        String css = styles.stylesheet(SITE_URL);
        ObjectNode sheet = NODES.objectNode().put("sha256", sha256(css));
        sheet.put("bytes", css.getBytes(StandardCharsets.UTF_8).length);
        out.put("stylesheet-global", comparable(sheet));
        FrontStyles front = styles.front(SITE_URL);
        Set<String> core = new HashSet<>();
        for (JsonNode type : wordpress.value("blocks").path("types")) {
            String name = type.path("name").asText();
            if (name.startsWith("core/")) {
                core.add("wp-block-" + name.substring("core/".length()));
            }
        }
        Set<String> own = new HashSet<>(ownQueue(session));
        out.put("front-empty", items(front.items(handle -> false)));
        out.put("front-core", items(front.items(core::contains)));
        out.put("front-own", items(front.items(own::contains)));
        out.put("front-all", items(front.allItems()));
        return out;
    }

    /** The address the driver's WordPress answers for. */
    static final String SITE_URL = "http://example.org";

    private static String items(List<String> items) {
        ArrayNode list = NODES.arrayNode();
        items.forEach(list::add);
        return comparable(list);
    }

    /** The block types of a session's {@code blocks} answer, as the theme.json library takes them. */
    static List<BlockTypeData> blockTypes(JsonNode blocks) {
        List<BlockTypeData> types = new ArrayList<>();
        for (JsonNode type : blocks.path("types")) {
            List<String> styles = new ArrayList<>();
            type.path("styles").forEach(s -> {
                if (s.isTextual()) {
                    styles.add(s.asText());
                }
            });
            types.add(new BlockTypeData(
                    type.path("name").asText(), type.path("selectors"), type.path("supports"), styles));
        }
        return types;
    }

    /** The sessions of {@code parity-sessions.json}, the variation-file sessions expanded. */
    static List<ParitySessions.Session> sessions(DirectoryThemeSourceFiles folders) throws IOException {
        List<ParitySessions.Session> out = new ArrayList<>();
        for (JsonNode s : OracleJson.MAPPER.readTree(SESSIONS.toFile()).path("sessions")) {
            String id = s.path("id").asText();
            String theme = s.path("theme").asText();
            String template = folders.template(theme);
            ObjectNode supports = s.path("supports").isObject() ? (ObjectNode) s.get("supports") : null;
            if (s.path("userFromThemeVariations").asBoolean(false)) {
                Path dir = folders.dir(theme).orElseThrow();
                for (var file : DirectoryThemeSourceFiles.styles(dir)) {
                    JsonNode data = OracleJson.MAPPER.readTree(file.text());
                    if (data.has("blockTypes")) {
                        continue;
                    }
                    ObjectNode content = NODES.objectNode().put("version", 3).put("isGlobalStylesUserThemeJSON", true);
                    if (data.has("settings")) {
                        content.set("settings", data.get("settings"));
                    }
                    if (data.has("styles")) {
                        content.set("styles", data.get("styles"));
                    }
                    out.add(new ParitySessions.Session(
                            id + "/" + file.path(),
                            theme,
                            template,
                            supports,
                            OracleJson.MAPPER.writeValueAsString(content)));
                }
                continue;
            }
            String content =
                    s.path("userContent").isTextual() ? s.get("userContent").asText() : null;
            ObjectNode blockStyles = s.path("blockStyles").isObject() ? (ObjectNode) s.get("blockStyles") : null;
            out.add(new ParitySessions.Session(id, theme, template, supports, content, blockStyles));
        }
        return out;
    }

    /** The spacing scale units every document of the session names, for {@code sanitize_title}. */
    static List<String> unitsOf(DirectoryThemeSourceFiles folders, ParitySessions.Session session) {
        List<String> units = new ArrayList<>();
        List<Path> dirs = new ArrayList<>();
        folders.dir(session.theme()).ifPresent(dirs::add);
        folders.dir(session.template()).ifPresent(dirs::add);
        for (Path dir : dirs) {
            List<String> texts = new ArrayList<>();
            if (Files.isRegularFile(dir.resolve("theme.json"))) {
                try {
                    texts.add(Files.readString(dir.resolve("theme.json")));
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
            DirectoryThemeSourceFiles.styles(dir).forEach(file -> texts.add(file.text()));
            for (String text : texts) {
                PhpArrays.decode(text).value().ifPresent(tree -> units.addAll(unitsIn(tree)));
            }
        }
        if (session.userContent() != null) {
            PhpArrays.decode(session.userContent()).value().ifPresent(tree -> units.addAll(unitsIn(tree)));
        }
        return units;
    }

    /** Every {@code unit} value of the tree, as text. */
    static List<String> unitsIn(JsonNode root) {
        List<String> units = new ArrayList<>();
        Deque<JsonNode> work = new ArrayDeque<>();
        work.push(root);
        while (!work.isEmpty()) {
            JsonNode node = work.pop();
            node.properties().forEach(e -> {
                if (e.getKey().equals("unit")
                        && e.getValue().isValueNode()
                        && !e.getValue().isNull()) {
                    units.add(PhpArrays.toPhpString(e.getValue()));
                }
            });
            node.elements().forEachRemaining(v -> {
                if (v.isContainerNode()) {
                    work.push(v);
                }
            });
        }
        return units;
    }

    static String sha256(String text) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** One answer as a comparable text: {@link PhpArrays#canonical} written out, key order kept. */
    static String comparable(JsonNode value) {
        try {
            return OracleJson.MAPPER.writeValueAsString(PhpArrays.canonical(value));
        } catch (JsonProcessingException e) {
            throw new UncheckedIOException(e);
        }
    }

    // Block style variation instances: the stylesheet of an instance of every variation the merged styles hold.

    /** The aspect of one variation instance, followed by {@code /<block>/<name>}. */
    static final String VARIATION_CSS = "variation-css";

    /**
     * {@code cases} followed by the case answering every variation instance's stylesheet, last: once WordPress has
     * written an instance, the global stylesheet it writes in the same process differs.
     */
    static List<ParitySessions.Case> withVariationCss(List<ParitySessions.Case> cases) {
        List<ParitySessions.Case> out = new ArrayList<>(cases);
        out.add(ParitySessions.Case.of(VARIATION_CSS, "variation_css"));
        return out;
    }

    /**
     * Compares each variation instance WordPress wrote, by block type and variation name: its class names and its
     * stylesheet. An instance whose variation holds a {@code ref} is left out (its values are resolved against the
     * page's merged data, which the pages compare) and added to {@code leftOut}.
     */
    static void compareVariationCss(
            ParitySessions.Session session,
            ParitySessions.Answers wordpress,
            Map<String, String> ours,
            ParityRun run,
            List<String> leftOut)
            throws IOException {
        for (JsonNode pair : wordpress.value(VARIATION_CSS)) {
            String key =
                    variationKey(pair.path("block").asText(), pair.path("name").asText());
            if (pair.path("ref").asBoolean(false)) {
                leftOut.add(session.id() + " " + key);
                continue;
            }
            ObjectNode theirs = NODES.objectNode();
            theirs.set("className", pair.path("className"));
            theirs.set("css", pair.path("css"));
            run.compare(session.id(), key, comparable(theirs), ours.getOrDefault(key, "missing"));
        }
    }

    private static String variationKey(String block, String name) {
        return VARIATION_CSS + "/" + block + "/" + name;
    }

    /**
     * QuarkWord's instance of every variation WordPress wrote one for, through the global styles module's bean over
     * the site's {@link ResolvedStyles}: the variation as the merged styles hold it, without its {@code elements} and
     * {@code blocks}, which go apart, the merged settings' viewport, and WordPress's instance name (a variation
     * WordPress wrote no instance class for takes {@code <name>--0}). The class names are the variation's class, then
     * the instance class when the stylesheet is not empty.
     */
    static Map<String, String> oursVariationCss(
            DirectoryThemeSourceFiles folders,
            ParitySessions.Answers wordpress,
            ThemeSourceSet sources,
            SiteResolution site)
            throws IOException {
        ResolvedStyles styles = ResolvedSiteStyles.of(
                site, sources.blockTheme(), sources.supports().has("disable-layout-styles"), folders);
        ThemeJsonVariationCss bean =
                new ThemeJsonVariationCss(() -> styles, (resolved, block, variation, notices) -> {}, () -> "");
        JsonNode merged = styles.styles();
        JsonNode viewport = styles.settings().path("viewport");
        Map<String, String> out = new LinkedHashMap<>();
        for (JsonNode pair : wordpress.value(VARIATION_CSS)) {
            String block = pair.path("block").asText();
            String name = pair.path("name").asText();
            String theirsClass = pair.path("className").asText("");
            String prefix = "is-style-" + name + "--";
            int at = theirsClass.lastIndexOf(" " + prefix);
            String instance = at < 0 ? name + "--0" : theirsClass.substring(at + 1 + "is-style-".length());
            JsonNode found =
                    merged.path("blocks").path(block).path("variations").path(name);
            JsonNode variation = found.isMissingNode() ? NODES.objectNode() : found.deepCopy();
            JsonNode elements = NODES.objectNode();
            JsonNode blocks = NODES.objectNode();
            if (variation instanceof ObjectNode object) {
                JsonNode e = object.remove("elements");
                JsonNode b = object.remove("blocks");
                elements = e == null ? elements : e;
                blocks = b == null ? blocks : b;
            }
            String css = bean.css(
                    block,
                    instance,
                    variation,
                    elements,
                    blocks,
                    viewport.isMissingNode() ? NODES.nullNode() : viewport);
            ObjectNode answer = NODES.objectNode();
            answer.put("className", "is-style-" + name + (css.isEmpty() ? "" : " is-style-" + instance));
            answer.put("css", css);
            out.put(variationKey(block, name), comparable(answer));
        }
        return out;
    }

    // Font faces: the wp-fonts-local element and the notices of the faces WordPress leaves out.

    /** The aspect of the font faces' element, answered by the driver case of the same id. */
    static final String FONTS = "fonts";

    /** The aspect of the notices of the faces left out: the notices of the driver's font faces case. */
    static final String FONTS_NOTICES = "fonts-notices";

    /** {@code cases} followed by the case printing the font faces. */
    static List<ParitySessions.Case> withFonts(List<ParitySessions.Case> cases) {
        List<ParitySessions.Case> out = new ArrayList<>(cases);
        out.add(ParitySessions.Case.of(FONTS, "fonts"));
        return out;
    }

    /**
     * Compares the font faces' element and the notices WordPress raised while printing it, each notice's text after
     * the name of the function it names.
     */
    static void compareFonts(
            ParitySessions.Session session, ParitySessions.Answers wordpress, Map<String, String> ours, ParityRun run)
            throws IOException {
        run.compare(session.id(), FONTS, wordpress.value(FONTS).asText(), ours.getOrDefault(FONTS, "missing"));
        ArrayNode notices = NODES.arrayNode();
        for (String notice : wordpress.notices().getOrDefault(FONTS, List.of())) {
            int at = notice.indexOf("): ");
            notices.add(at < 0 ? notice : notice.substring(at + "): ".length()));
        }
        run.compare(session.id(), FONTS_NOTICES, comparable(notices), ours.getOrDefault(FONTS_NOTICES, "missing"));
    }

    /**
     * QuarkWord's font faces for the driver's address through the site's {@link ResolvedStyles}: the element its
     * front styles print and the notices of the faces left out.
     */
    static Map<String, String> oursFonts(
            DirectoryThemeSourceFiles folders, ThemeSourceSet sources, SiteResolution site) {
        ResolvedStyles styles = ResolvedSiteStyles.of(
                site, sources.blockTheme(), sources.supports().has("disable-layout-styles"), folders);
        Map<String, String> out = new LinkedHashMap<>();
        out.put(FONTS, styles.front(SITE_URL).fontFaces());
        ArrayNode notices = NODES.arrayNode();
        styles.fontFaces(SITE_URL).warnings().forEach(notices::add);
        out.put(FONTS_NOTICES, comparable(notices));
        return out;
    }
}
