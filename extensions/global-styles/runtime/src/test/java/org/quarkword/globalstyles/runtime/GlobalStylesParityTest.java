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
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.quarkword.core.PostId;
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
 * runs read WordPress's bytes). The comparison is active only with {@code -Pwp-parity}.
 */
class GlobalStylesParityTest {

    static final Path SESSIONS = Path.of("src/test/resources/parity-sessions.json");
    static final Path SKIPS = Path.of("src/test/resources/wp-parity-skip.txt");
    static final Path FAILURES = Path.of("target/wp-parity-failures.json");
    /** The green run's comparisons (50 sessions, 30 of them guarded too), rounded down to a multiple of 100. */
    static final int MIN_COMPARISONS = 600;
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
        List<String> throwsSeen = compare(folders, sessions, run);
        System.out.println("global-styles parity: " + sessions.size() + " sessions, " + run.comparisons()
                + " comparisons, " + run.mismatches().size() + " differences");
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
     * sessions where QuarkWord threw.
     */
    static List<String> compare(DirectoryThemeSourceFiles folders, List<ParitySessions.Session> sessions, ParityRun run)
            throws IOException, InterruptedException {
        String core = Files.readString(ReleaseTree.ensure().resolve("wp-includes/theme.json"));
        Map<String, ParitySessions.Answers> answers = new LinkedHashMap<>();
        for (ParitySessions.Session session : sessions) {
            answers.put(session.id(), ParitySessions.run(session, cases(guarded(session))));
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
        ObjectNode registry = NODES.objectNode();
        bundle.partials().registry(declared).forEach((block, names) -> {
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
        return out;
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
            out.add(new ParitySessions.Session(id, theme, template, supports, content));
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
}
