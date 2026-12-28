package org.quarkword.lib.wpthemejson;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.quarkword.testing.wporacle.GeneratedCases;
import org.quarkword.testing.wporacle.OracleJson;
import org.quarkword.testing.wporacle.ParityRun;
import org.quarkword.testing.wporacle.ParitySkipList;

/**
 * Whole global stylesheets: the library's against WordPress's for whole theme chains, booted per session. The parity
 * methods are active only with {@code -Pwp-parity}.
 */
class StylesheetParityTest {

    static final Path SHEET_CASES = Path.of("src/test/resources/sheet-cases.json");
    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    /**
     * The driver itself: a session's {@code wp_get_global_stylesheet()} has the SHA-256 recorded when the behaviour was
     * read from WordPress with a database, so booting without one, taking the user's styles from an in-memory post and
     * the own themes' renamed copies change nothing. The two broken user posts (not flagged as global styles, not
     * JSON) leave the default theme's stylesheet as it is without one.
     */
    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    void driverMatchesReader() throws Exception {
        Path tree = ReleaseTree.ensure();
        String defaultTheme = "twentytwentyfive";
        String evening =
                variationContent(tree.resolve("wp-content/themes/" + defaultTheme + "/styles/01-evening.json"));
        Map<String, ParityCases.Session> sessions = new LinkedHashMap<>();
        for (JsonNode c : OracleJson.MAPPER.readTree(SHEET_CASES.toFile()).path("sessions")) {
            if (c.path("id").asText().equals("empty")) {
                sessions.put("empty", session(c, tree));
            }
        }
        sessions.put("tt5", ParityCases.Session.of(defaultTheme));
        sessions.put("tt4", ParityCases.Session.of("twentytwentyfour"));
        sessions.put("tt5-evening", ParityCases.Session.of(defaultTheme).withUserContent(evening));
        sessions.put(
                "tt5-unflagged",
                ParityCases.Session.of(defaultTheme)
                        .withUserContent("{\"version\":3,\"styles\":{\"color\":{\"text\":\"red\"}}}"));
        sessions.put(
                "tt5-undecodable",
                ParityCases.Session.of(defaultTheme)
                        .withUserContent("{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"styles\":"));
        List<ParityCases.ParityCase> cases = new ArrayList<>();
        sessions.forEach((id, session) -> cases.add(
                new ParityCases.ParityCase(id, "stylesheet-global", JsonNodeFactory.instance.objectNode(), session)));
        Map<String, ParityCases.Answer> answers = ParityCases.run(cases);

        Map<String, String> sha256 = new LinkedHashMap<>();
        Map<String, Integer> bytes = new LinkedHashMap<>();
        answers.forEach((id, answer) -> {
            sha256.put(id, answer.value().path("sha256").asText());
            bytes.put(id, answer.value().path("bytes").asInt());
            assertThat(ParityCases.sha256(answer.value().path("css").textValue()))
                    .as(id + " css text")
                    .isEqualTo(answer.value().path("sha256").asText());
        });
        String defaultSheet = "9defcbc6aece0d81964da10d90df14ddf8eedb54a41848dc4cb13bae6409ddb0";
        assertThat(sha256)
                .containsEntry("empty", "2c472912597cb6a600e7632232c097914bab2511c591863de135072a43359a47")
                .containsEntry("tt5", defaultSheet)
                .containsEntry("tt4", "e5b756425bf33920d78d4bb268320eb8244deecf39c8e944eb80b93e7f832be6")
                .containsEntry("tt5-evening", "431f1de667ae6f1a77b22f5a0b1adcdbfcbb14a4b2a09dcb6249501d78f2ab18")
                .containsEntry("tt5-unflagged", defaultSheet)
                .containsEntry("tt5-undecodable", defaultSheet);
        assertThat(bytes)
                .containsEntry("empty", 11_119)
                .containsEntry("tt5", 25_188)
                .containsEntry("tt4", 30_072)
                .containsEntry("tt5-evening", 25_150);
    }

    /** The user post content WordPress stores for a style variation file: its settings and styles, flagged. */
    static String variationContent(Path file) throws IOException {
        JsonNode variation = OracleJson.MAPPER.readTree(file.toFile());
        ObjectNode content = JsonNodeFactory.instance.objectNode();
        content.put("version", 3);
        content.put("isGlobalStylesUserThemeJSON", true);
        for (String key : List.of("settings", "styles")) {
            if (variation.has(key)) {
                content.set(key, variation.get(key));
            }
        }
        return OracleJson.MAPPER.writeValueAsString(content);
    }

    /** The default themes the cases name by placeholder: their content is read from the release tree only. */
    private static final Map<String, String> DEFAULT_THEMES =
            Map.of("@default", "twentytwentyfive", "@previous", "twentytwentyfour");

    private static String theme(JsonNode c) {
        String theme = c.path("theme").asText();
        return DEFAULT_THEMES.getOrDefault(theme, theme);
    }

    /**
     * The session of a case: its theme and template, its theme supports, its customizer CSS, the block styles it
     * registers and its user post content (given, or a style variation of the theme taken by its position among the
     * theme's style files).
     */
    static ParityCases.Session session(JsonNode c, Path tree) throws IOException {
        String theme = theme(c);
        String content =
                c.path("userContent").isTextual() ? c.get("userContent").asText() : null;
        if (c.has("userVariation")) {
            Path styles = tree.resolve("wp-content/themes/" + theme + "/styles");
            List<Path> files;
            try (Stream<Path> list = Files.list(styles)) {
                files = list.filter(p -> p.getFileName().toString().endsWith(".json"))
                        .sorted()
                        .toList();
            }
            content = variationContent(files.get(c.get("userVariation").asInt()));
        }
        return new ParityCases.Session(
                theme,
                c.has("template") ? c.get("template").asText() : null,
                c.path("supports").isObject() ? (ObjectNode) c.get("supports") : null,
                content,
                c.path("customizerCss").isTextual() ? c.get("customizerCss").asText() : null,
                null,
                c.path("blockStyles").isObject() ? (ObjectNode) c.get("blockStyles") : null);
    }

    /** The global stylesheet types compared one by one, by WordPress's names. */
    static final List<String> TYPES = List.of("variables", "styles", "presets", "base-layout-styles", "custom-css");

    /**
     * Every sheet case of {@code sheet-cases.json} (the inputs the behaviour was read with: own and default themes,
     * theme supports, user posts): the library's chain (the core origin from the release tree, the session's block
     * types, the theme folders' texts, the theme supports php reports, the user post read by {@link UserContent}) gives
     * WordPress's {@code wp_get_global_stylesheet()}, each type alone and {@code wp_get_global_settings()}: seven
     * comparisons per session, the stylesheets compared as text.
     */
    @TestFactory
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    Stream<DynamicTest> wholeStylesheetsMatchWordPress() throws Exception {
        Path tree = ReleaseTree.ensure();
        TestThemes.writeHostile();
        long start = System.nanoTime();
        JsonNode sessions = OracleJson.MAPPER.readTree(SHEET_CASES.toFile()).path("sessions");
        List<ParityCases.ParityCase> cases = new ArrayList<>();
        Map<String, ObjectNode> args = new LinkedHashMap<>();
        Map<String, ParityCases.Session> bySession = new LinkedHashMap<>();
        for (JsonNode c : sessions) {
            String id = c.path("id").asText();
            ParityCases.Session session = session(c, tree);
            ObjectNode in = NODES.objectNode();
            in.put("stylesheet", session.theme());
            in.put("template", session.template() == null ? session.theme() : session.template());
            in.put("userContent", session.userContent());
            args.put(id, in);
            bySession.put(id, session);
            cases.add(new ParityCases.ParityCase(id + "-supports", "supports_settings", in, session));
            cases.add(new ParityCases.ParityCase(id + "-default", "global_stylesheet", in, session));
            for (String type : TYPES) {
                ObjectNode typed = in.deepCopy();
                typed.putArray("types").add(type);
                cases.add(new ParityCases.ParityCase(id + "-" + type, "global_stylesheet", typed, session));
            }
            cases.add(new ParityCases.ParityCase(id + "-settings", "global_settings", in, session));
        }
        Map<String, ParityCases.Answer> answers = ParityCases.run(cases);
        AtomicInteger comparisons = new AtomicInteger();
        List<DynamicTest> tests = new ArrayList<>();
        for (Map.Entry<String, ObjectNode> e : args.entrySet()) {
            String id = e.getKey();
            tests.add(DynamicTest.dynamicTest(id, () -> {
                ThemeJsonEnvironment environment = ParityCases.environment(bySession.get(id), PhpSanitizeTitle.ascii())
                        .withLimits(UserDataLimits.none());
                ObjectNode in = e.getValue().deepCopy();
                in.set("supportValues", answers.get(id + "-supports").value().path("support"));
                List<String> differences = new ArrayList<>();
                compare(differences, id + "-default", Functions.ours("global_stylesheet", in, environment), answers);
                for (String type : TYPES) {
                    ObjectNode typed = in.deepCopy();
                    typed.putArray("types").add(type);
                    compare(
                            differences,
                            id + "-" + type,
                            Functions.ours("global_stylesheet", typed, environment),
                            answers);
                }
                String settings = Functions.comparable(Functions.ours("global_settings", in, environment));
                if (!settings.equals(
                        Functions.comparable(answers.get(id + "-settings").value()))) {
                    differences.add(id + "-settings differs");
                }
                comparisons.addAndGet(2 + TYPES.size());
                assertThat(differences).as(id).isEmpty();
            }));
        }
        tests.add(DynamicTest.dynamicTest("every session compared", () -> {
            System.out.printf(
                    "lib-wp-theme-json whole stylesheets: %d sessions, %d comparisons, %.1f s%n",
                    args.size(), comparisons.get(), (System.nanoTime() - start) / 1e9);
            assertThat(comparisons.get()).isEqualTo(args.size() * (2 + TYPES.size()));
        }));
        return tests.stream();
    }

    /**
     * Every sheet case through WordPress's callers: the front end's {@code global-styles} items with block assets on
     * demand (the session's style queue, if any) and without, each in a php process of its own; the block editor's
     * global styles entries; and the styles with the variables resolved. The library's items, entries, notices and
     * styles equal WordPress's, and the theme facts the library is given equal php's.
     */
    @TestFactory
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    Stream<DynamicTest> callersMatchWordPress() throws Exception {
        Path tree = ReleaseTree.ensure();
        TestThemes.writeHostile();
        long start = System.nanoTime();
        JsonNode sessions = OracleJson.MAPPER.readTree(SHEET_CASES.toFile()).path("sessions");
        List<ParityCases.ParityCase> shared = new ArrayList<>();
        List<ParityCases.ParityCase> alone = new ArrayList<>();
        Map<String, ObjectNode> args = new LinkedHashMap<>();
        Map<String, ParityCases.Session> bySession = new LinkedHashMap<>();
        for (JsonNode c : sessions) {
            String id = c.path("id").asText();
            ParityCases.Session session = session(c, tree);
            ObjectNode in = NODES.objectNode();
            in.put("stylesheet", session.theme());
            in.put("template", session.template() == null ? session.theme() : session.template());
            in.put("userContent", session.userContent());
            in.put("customizerCss", session.customizerCss());
            args.put(id, in);
            bySession.put(id, session);
            shared.add(new ParityCases.ParityCase(id + "-supports", "supports_settings", in, session));
            shared.add(new ParityCases.ParityCase(id + "-editor", "editor_styles", in, session));
            shared.add(new ParityCases.ParityCase(id + "-resolve", "resolve_vars", in, session));
            for (boolean onDemand : new boolean[] {true, false}) {
                ObjectNode page = in.deepCopy().put("onDemand", onDemand);
                page.set("queue", c.path("queue").isArray() ? c.get("queue") : NODES.arrayNode());
                alone.add(new ParityCases.ParityCase(id + (onDemand ? "-page" : "-pageall"), "page", page, session));
            }
        }
        Map<String, ParityCases.Answer> answers = new LinkedHashMap<>(ParityCases.run(shared));
        answers.putAll(ParityCases.runEach(alone));
        AtomicInteger comparisons = new AtomicInteger();
        List<DynamicTest> tests = new ArrayList<>();
        for (Map.Entry<String, ObjectNode> e : args.entrySet()) {
            String id = e.getKey();
            tests.add(DynamicTest.dynamicTest(id, () -> {
                ThemeJsonEnvironment environment = ParityCases.environment(bySession.get(id), PhpSanitizeTitle.ascii())
                        .withLimits(UserDataLimits.none());
                ObjectNode in = e.getValue().deepCopy();
                in.set("supportValues", answers.get(id + "-supports").value().path("support"));
                List<String> differences = new ArrayList<>();
                for (String mode : List.of("-page", "-pageall")) {
                    JsonNode wordpress = answers.get(id + mode).value();
                    CallerFacts facts = Functions.facts(in);
                    assertThat(new boolean[] {facts.blockTheme(), facts.hasThemeJson()})
                            .as(id + mode + " facts")
                            .containsExactly(
                                    wordpress.path("blockTheme").asBoolean(),
                                    wordpress.path("hasThemeJson").asBoolean());
                    ObjectNode page = in.deepCopy();
                    page.put("onDemand", wordpress.path("onDemand").asBoolean());
                    page.set("queue", wordpress.path("queue"));
                    JsonNode ours = Functions.ours("page", page, environment);
                    comparePart(differences, id + mode, ours, wordpress);
                }
                compareJson(differences, id + "-editor", Functions.ours("editor_styles", in, environment), answers);
                compareJson(differences, id + "-resolve", Functions.ours("resolve_vars", in, environment), answers);
                comparisons.addAndGet(4);
                assertThat(differences).as(id).isEmpty();
            }));
        }
        tests.add(DynamicTest.dynamicTest("every session compared", () -> {
            System.out.printf(
                    "lib-wp-theme-json callers: %d sessions, %d comparisons, %.1f s%n",
                    args.size(), comparisons.get(), (System.nanoTime() - start) / 1e9);
            assertThat(comparisons.get()).isEqualTo(args.size() * 4);
        }));
        return tests.stream();
    }

    /** The front-end items and notices of one page case. */
    static void comparePart(List<String> differences, String id, JsonNode ours, JsonNode wordpress) {
        JsonNode theirs = wordpress.path("parts");
        JsonNode mine = ours.path("parts");
        if (theirs.size() != mine.size()) {
            differences.add(id + ": " + theirs.size() + " items, ours " + mine.size());
        }
        for (int i = 0; i < Math.min(theirs.size(), mine.size()); i++) {
            if (!theirs.get(i).asText().equals(mine.get(i).asText())) {
                differences.add(id + " item " + i + ": "
                        + firstDifference(theirs.get(i).asText(), mine.get(i).asText()));
            }
        }
        if (!Functions.comparable(ours.path("warnings")).equals(Functions.comparable(wordpress.path("warnings")))) {
            differences.add(id + " notices: " + wordpress.path("warnings") + " | ours " + ours.path("warnings"));
        }
    }

    private static void compareJson(
            List<String> differences, String id, JsonNode ours, Map<String, ParityCases.Answer> answers) {
        String wordpress = Functions.comparable(answers.get(id).value());
        String mine = Functions.comparable(ours);
        if (!mine.equals(wordpress)) {
            differences.add(id + ": " + firstDifference(wordpress, mine));
        }
    }

    private static void compare(
            List<String> differences, String id, JsonNode ours, Map<String, ParityCases.Answer> answers) {
        String wordpress = answers.get(id).value().path("css").asText();
        String css = ours.path("css").asText();
        if (!css.equals(wordpress)) {
            differences.add(id + ": " + firstDifference(wordpress, css));
        }
    }

    /** Where two texts first differ, with some context from each. */
    static String firstDifference(String wordpress, String ours) {
        int i = 0;
        while (i < wordpress.length() && i < ours.length() && wordpress.charAt(i) == ours.charAt(i)) {
            i++;
        }
        int from = Math.max(0, i - 80);
        return "at " + i + " of " + wordpress.length() + "/" + ours.length() + ": WordPress ..."
                + wordpress.substring(from, Math.min(wordpress.length(), i + 160)) + " | ours ..."
                + ours.substring(from, Math.min(ours.length(), i + 160));
    }

    /**
     * Constructed documents on own block types (layout supports, gap defaults, feature, duotone and custom CSS
     * selectors, variations) through {@code get_stylesheet} with every option (scope, root selector, variations, root
     * layout rules left out, base layout rules only), the block-node filter, the {@code disable-layout-styles} support
     * and the custom origin; the custom CSS helper on its inputs; and the layout definitions.
     */
    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    void stylesheetOptionsMatchWordPress() throws Exception {
        JsonNode all = OracleJson.MAPPER.readTree(SHEET_CASES.toFile());
        ParityCases.Session session = ParityCases.Session.of("qwtj-empty")
                .withBlockTypes((ArrayNode) all.path("blockTypes"))
                .withBlockStyles((ObjectNode) all.path("blockStyles"));
        List<ParityCases.ParityCase> cases = new ArrayList<>();
        cases.add(new ParityCases.ParityCase("site", "global_settings", NODES.objectNode(), session));
        cases.add(new ParityCases.ParityCase("definitions", "layout_definitions", NODES.objectNode(), session));
        List<List<String>> typeSets = List.of(TYPES, List.of("styles"));
        for (Map.Entry<String, JsonNode> doc : all.path("documents").properties()) {
            int n = 0;
            for (JsonNode options : all.path("options")) {
                for (List<String> types : typeSets) {
                    ObjectNode in = NODES.objectNode();
                    in.set("data", doc.getValue());
                    types.forEach(in.putArray("types")::add);
                    in.set("options", options);
                    cases.add(new ParityCases.ParityCase(
                            doc.getKey() + "-" + n++ + "-" + types.size(), "sheet", in, session));
                }
            }
            for (String flag : List.of("excludeBlockNodes", "disableLayoutStyles")) {
                ObjectNode in = NODES.objectNode().put(flag, true);
                in.set("data", doc.getValue());
                in.putArray("types").add("styles");
                cases.add(new ParityCases.ParityCase(doc.getKey() + "-" + flag, "sheet", in, session));
            }
            ObjectNode custom = NODES.objectNode().put("origin", "custom");
            custom.set("data", doc.getValue());
            custom.putArray("types").add("styles").add("variables");
            cases.add(new ParityCases.ParityCase(doc.getKey() + "-custom-origin", "sheet", custom, session));
        }
        int n = 0;
        for (JsonNode css : all.path("customCss").path("css")) {
            for (JsonNode selector : all.path("customCss").path("selectors")) {
                ObjectNode in = NODES.objectNode();
                in.set("css", css);
                in.set("selector", selector);
                cases.add(new ParityCases.ParityCase("custom-css-" + n++, "custom_css", in, session));
            }
        }
        Map<String, ParityCases.Answer> answers = ParityCases.run(cases);
        ThemeJsonEnvironment environment =
                ParityCases.environment(session, PhpSanitizeTitle.ascii()).withLimits(UserDataLimits.none());
        JsonNode site = answers.get("site").value();
        List<String> differences = new ArrayList<>();
        for (ParityCases.ParityCase c : cases.subList(1, cases.size())) {
            ObjectNode in = c.in().deepCopy();
            in.set("siteSettings", site);
            String ours = Functions.comparable(Functions.ours(c.fn(), in, environment));
            String wordpress = Functions.comparable(answers.get(c.id()).value());
            if (!ours.equals(wordpress)) {
                differences.add(c.id() + ": " + firstDifference(wordpress, ours));
            }
        }
        System.out.println("lib-wp-theme-json stylesheet options: " + (cases.size() - 1) + " comparisons");
        assertThat(differences).isEmpty();
    }

    /**
     * The user's block style variations reach the merged data (the session registers them) and print when variations
     * are asked for, but never in the global stylesheet.
     */
    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    void userVariationsStayOutOfGlobalStyles() throws Exception {
        Path tree = ReleaseTree.ensure();
        JsonNode entry = null;
        for (JsonNode c : OracleJson.MAPPER.readTree(SHEET_CASES.toFile()).path("sessions")) {
            if (c.path("id").asText().equals("u-section")) {
                entry = c;
            }
        }
        assertThat(entry).isNotNull();
        ParityCases.Session session = session(entry, tree);
        ObjectNode in = NODES.objectNode();
        in.put("stylesheet", session.theme());
        in.put("template", session.theme());
        in.put("userContent", session.userContent());
        in.put("merged", true);
        in.putArray("types").add("styles");
        in.putObject("options").put("include_block_style_variations", true);
        ObjectNode global = in.deepCopy();
        global.remove("options");
        global.remove("merged");
        List<ParityCases.ParityCase> cases = List.of(
                new ParityCases.ParityCase("supports", "supports_settings", in, session),
                new ParityCases.ParityCase("variations", "sheet", in, session),
                new ParityCases.ParityCase("global", "global_stylesheet", global, session));
        Map<String, ParityCases.Answer> answers = ParityCases.run(cases);
        ThemeJsonEnvironment environment =
                ParityCases.environment(session, PhpSanitizeTitle.ascii()).withLimits(UserDataLimits.none());
        in.set("supportValues", answers.get("supports").value().path("support"));
        global.set("supportValues", answers.get("supports").value().path("support"));
        String wordpress = answers.get("variations").value().path("css").asText();
        assertThat(wordpress.split("is-style-qwtj-part-", -1)).hasSize(3);
        assertThat(Functions.ours("sheet", in, environment).path("css").asText())
                .isEqualTo(wordpress);
        String sheet = answers.get("global").value().path("css").asText();
        assertThat(sheet).doesNotContain("is-style-");
        assertThat(Functions.ours("global_stylesheet", global, environment)
                        .path("css")
                        .asText())
                .isEqualTo(sheet);
    }

    /**
     * A block type whose selector list has 100,000 parts, styled with declarations, a block gap, custom CSS, an element
     * with a pseudo class and a viewport: WordPress's whole stylesheet of it.
     */
    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    void longSelectorMatchesWordPress() throws Exception {
        String selector = ".a, ".repeat(99_999) + ".a";
        ArrayNode types = NODES.arrayNode();
        ObjectNode type = types.addObject().put("name", "qwtj/x");
        type.putObject("selectors").put("root", selector);
        type.putObject("supports").put("layout", true);
        ParityCases.Session session = ParityCases.Session.of("qwtj-empty").withBlockTypes(types);
        ObjectNode in = NODES.objectNode();
        in.set("data", SanitizerTest.json(HostileInputTest.everyRule("qwtj/x")));
        TYPES.forEach(in.putArray("types")::add);
        ParityCases.ParityCase c = new ParityCases.ParityCase("long-selector", "sheet", in, session);
        JsonNode wordpress = ParityCases.run(List.of(c)).get(c.id()).value();
        ThemeJsonEnvironment environment =
                ParityCases.environment(session, PhpSanitizeTitle.ascii()).withLimits(UserDataLimits.none());
        String ours = Functions.ours("sheet", in, environment).path("css").asText();
        assertThat(ours.length()).isGreaterThan(10_000_000);
        assertThat(ours.equals(wordpress.path("css").asText()))
                .as(firstDifference(wordpress.path("css").asText(), ours))
                .isTrue();
    }

    /**
     * The committed test themes are QuarkWord's: each names itself "QWTJ ..." with its folder as text domain, children
     * name the own parent, each has an index, and no file holds a default theme's or WordPress's name or PHP code.
     */
    @Test
    void ownThemesAreQuarkWordsOwn() throws IOException {
        List<String> folders;
        try (Stream<Path> list = Files.list(TestThemes.DIR)) {
            folders = list.map(p -> p.getFileName().toString()).sorted().toList();
        }
        assertThat(folders).containsExactlyInAnyOrderElementsOf(TestThemes.OWN);
        for (String theme : TestThemes.OWN) {
            Path dir = TestThemes.DIR.resolve(theme);
            String style = Files.readString(dir.resolve("style.css"), StandardCharsets.UTF_8);
            assertThat(style).as(theme).contains("\nTheme Name: QWTJ ").contains("\nText Domain: " + theme + "\n");
            assertThat(style.contains("\nTemplate: qwtj-parent\n"))
                    .as(theme)
                    .isEqualTo(TestThemes.CHILDREN.contains(theme));
            if (TestThemes.CLASSIC.contains(theme)) {
                assertThat(Files.readString(dir.resolve("index.php"))).as(theme).isEqualTo("<?php\n");
                assertThat(dir.resolve("templates")).as(theme).doesNotExist();
            } else {
                assertThat(dir.resolve("templates/index.html")).as(theme).isRegularFile();
            }
            List<Path> files;
            try (Stream<Path> walk = Files.walk(dir)) {
                files = walk.filter(Files::isRegularFile).toList();
            }
            for (Path file : files) {
                String name = file.getFileName().toString();
                assertThat(name).as(file.toString()).isNotEqualTo("functions.php");
                if (name.endsWith(".png")) {
                    continue;
                }
                String text = Files.readString(file, StandardCharsets.UTF_8);
                assertThat(text)
                        .as(file.toString())
                        .doesNotContain("Twenty", "WordPress", "qwa-")
                        .endsWith("\n");
            }
        }
    }

    // user data safety

    /** The SHA-256 of the default theme's global stylesheet with the filtered hostile user styles, as recorded. */
    static final String HOSTILE_FILTERED_SHEET_SHA256 =
            "0ed5677c89d938aff9ca2affbba7e833357c08e909003db62e93ba1ed4a79917";

    /**
     * The hostile user styles saved through WordPress's content filter, by an author and by a user who may edit CSS:
     * the library's stored content equals WordPress's, and the default theme's global stylesheet with that content as
     * the user's styles equals WordPress's, the default call, each type alone and the settings. The author's stylesheet
     * has the SHA-256 recorded when the behaviour was read with a database.
     */
    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    void filteredUserStylesMatchWordPress() throws Exception {
        ReleaseTree.ensure();
        String content = InsecurePropertiesTest.hostileContent();
        List<ParityCases.ParityCase> filters = new ArrayList<>();
        for (boolean editCss : new boolean[] {false, true}) {
            ObjectNode in = NODES.objectNode().put("content", content).put("editCss", editCss);
            filters.add(new ParityCases.ParityCase("stored-" + editCss, "kses_filter", in, ThemeJsonParityTest.EMPTY));
        }
        Map<String, ParityCases.Answer> stored = ParityCases.run(filters);
        ThemeJsonEnvironment empty = ParityCases.environment(ThemeJsonParityTest.EMPTY, PhpSanitizeTitle.ascii())
                .withLimits(UserDataLimits.none());
        List<ParityCases.ParityCase> cases = new ArrayList<>();
        Map<String, ObjectNode> args = new LinkedHashMap<>();
        Map<String, ParityCases.Session> sessions = new LinkedHashMap<>();
        for (boolean editCss : new boolean[] {false, true}) {
            String wordpress =
                    stored.get("stored-" + editCss).value().path("value").asText();
            assertThat(GlobalStylesFilter.filter(empty, content, editCss))
                    .as("stored with edit_css " + editCss)
                    .contains(wordpress);
            String id = "u-hostile-kses-" + editCss;
            ParityCases.Session session =
                    ParityCases.Session.of(ThemeJsonParityTest.DEFAULT_THEME).withUserContent(wordpress);
            ObjectNode in = NODES.objectNode();
            in.put("stylesheet", session.theme());
            in.put("template", session.theme());
            in.put("userContent", wordpress);
            args.put(id, in);
            sessions.put(id, session);
            cases.add(new ParityCases.ParityCase(id + "-supports", "supports_settings", in, session));
            cases.add(new ParityCases.ParityCase(id + "-default", "global_stylesheet", in, session));
            for (String type : TYPES) {
                ObjectNode typed = in.deepCopy();
                typed.putArray("types").add(type);
                cases.add(new ParityCases.ParityCase(id + "-" + type, "global_stylesheet", typed, session));
            }
            cases.add(new ParityCases.ParityCase(id + "-settings", "global_settings", in, session));
        }
        assertThat(ParityCases.sha256(
                        stored.get("stored-false").value().path("value").asText()))
                .isEqualTo(UserDataSafetyTest.HOSTILE_STORED_SHA256);
        Map<String, ParityCases.Answer> answers = ParityCases.run(cases);
        List<String> differences = new ArrayList<>();
        for (Map.Entry<String, ObjectNode> e : args.entrySet()) {
            String id = e.getKey();
            ThemeJsonEnvironment environment = ParityCases.environment(sessions.get(id), PhpSanitizeTitle.ascii())
                    .withLimits(UserDataLimits.none());
            ObjectNode in = e.getValue().deepCopy();
            in.set("supportValues", answers.get(id + "-supports").value().path("support"));
            compare(differences, id + "-default", Functions.ours("global_stylesheet", in, environment), answers);
            for (String type : TYPES) {
                ObjectNode typed = in.deepCopy();
                typed.putArray("types").add(type);
                compare(differences, id + "-" + type, Functions.ours("global_stylesheet", typed, environment), answers);
            }
            compareJson(differences, id + "-settings", Functions.ours("global_settings", in, environment), answers);
        }
        assertThat(differences).isEmpty();
        assertThat(ParityCases.sha256(answers.get("u-hostile-kses-false-default")
                        .value()
                        .path("css")
                        .asText()))
                .isEqualTo(HOSTILE_FILTERED_SHEET_SHA256);
    }

    // font faces

    /**
     * The default theme with each of its full style variations as the user's styles: the library's
     * {@code wp-fonts-local} element is WordPress's, and its faces follow the files: every face of the theme's
     * families, then every face of the variation's, with no de-duplication, so a family both name prints twice.
     */
    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    void hb23VariationFontsFollowThemeFonts() throws Exception {
        Path tree = ReleaseTree.ensure();
        Path theme = tree.resolve("wp-content/themes/" + ThemeJsonParityTest.DEFAULT_THEME);
        List<String> themeFaces = faceFamilies(
                OracleJson.MAPPER.readTree(theme.resolve("theme.json").toFile()));
        Map<String, String> variations = ThemeJsonParityTest.defaultThemeVariations();
        assertThat(variations).hasSize(8);
        List<ParityCases.ParityCase> cases = new ArrayList<>();
        for (Map.Entry<String, String> v : variations.entrySet()) {
            cases.add(new ParityCases.ParityCase(
                    v.getKey(),
                    "font_faces",
                    ThemeJsonParityTest.fontArgs(
                            ThemeJsonParityTest.DEFAULT_THEME, ThemeJsonParityTest.DEFAULT_THEME, v.getValue()),
                    ParityCases.Session.of(ThemeJsonParityTest.DEFAULT_THEME).withUserContent(v.getValue())));
        }
        Map<String, ParityCases.Answer> answers = ParityCases.run(cases);
        int repeated = 0;
        for (ParityCases.ParityCase c : cases) {
            ThemeJsonEnvironment environment = ParityCases.environment(c.session(), PhpSanitizeTitle.ascii())
                    .withLimits(UserDataLimits.none());
            String wordpress = answers.get(c.id()).value().path("css").asText();
            assertThat(Functions.ours("font_faces", c.in(), environment)
                            .path("css")
                            .asText())
                    .as(c.id())
                    .isEqualTo(wordpress);
            List<String> expected = new ArrayList<>(themeFaces);
            expected.addAll(faceFamilies(OracleJson.MAPPER.readTree(
                    theme.resolve("styles/" + c.id() + ".json").toFile())));
            String[] parts = wordpress.split("@font-face\\{font-family:", -1);
            List<String> printed = new ArrayList<>();
            for (int i = 1; i < parts.length; i++) {
                printed.add(parts[i].substring(0, parts[i].indexOf(';')).replace("\"", ""));
            }
            assertThat(printed).as(c.id()).hasSize(expected.size());
            for (int i = 0; i < expected.size(); i++) {
                assertThat(expected.get(i)).as(c.id() + " face " + i).startsWith(printed.get(i));
            }
            if (expected.subList(themeFaces.size(), expected.size()).stream().anyMatch(themeFaces::contains)) {
                repeated++;
            }
        }
        assertThat(repeated).as("variations repeating a theme family").isPositive();
    }

    /** Each face's family as written in a file's settings ({@code fontFamily} without quotes), in order. */
    private static List<String> faceFamilies(JsonNode file) {
        List<String> out = new ArrayList<>();
        for (JsonNode family : file.path("settings").path("typography").path("fontFamilies")) {
            for (int i = 0; i < family.path("fontFace").size(); i++) {
                out.add(family.path("fontFamily").asText().replace("\"", "").replace("'", ""));
            }
        }
        return out;
    }

    /**
     * The block editor's second element for the default theme: every face of every theme-scope style variation file,
     * 192 in all, as WordPress prints them.
     */
    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    void hb24EditorPrintsEveryVariationsFonts() throws Exception {
        ReleaseTree.ensure();
        ParityCases.Session session = ParityCases.Session.of(ThemeJsonParityTest.DEFAULT_THEME);
        ObjectNode in = ThemeJsonParityTest.fontArgs(
                ThemeJsonParityTest.DEFAULT_THEME, ThemeJsonParityTest.DEFAULT_THEME, null);
        String wordpress = ParityCases.run(
                        List.of(new ParityCases.ParityCase("variations", "variation_font_faces", in, session)))
                .get("variations")
                .value()
                .path("css")
                .asText();
        assertThat(wordpress.split("@font-face\\{", -1)).hasSize(193);
        ThemeJsonEnvironment environment =
                ParityCases.environment(session, PhpSanitizeTitle.ascii()).withLimits(UserDataLimits.none());
        assertThat(Functions.ours("variation_font_faces", in, environment)
                        .path("css")
                        .asText())
                .isEqualTo(wordpress);
    }

    // block style variation instances

    /** The generated variation instances, spread over four sessions. */
    static final int VARIATION_INSTANCE_CASES = 480;
    /** The green run's comparisons rounded down to a multiple of 100. */
    static final int VARIATION_INSTANCE_MIN_COMPARISONS = 1_400;

    /**
     * The site settings of the four sessions: none, fluid typography, viewport breakpoints, and fluid typography with
     * a wide size and one breakpoint.
     */
    private static final List<String> INSTANCE_SETTINGS = List.of(
            "{}",
            "{\"typography\":{\"fluid\":true}}",
            "{\"viewport\":{\"mobile\":\"600px\",\"tablet\":\"64em\"}}",
            "{\"typography\":{\"fluid\":true},\"viewport\":{\"mobile\":\"40em\"},"
                    + "\"layout\":{\"wideSize\":\"1120px\"}}");

    /**
     * Generated variation data on core blocks, held by the user's styles of a session that registers each variation
     * name for its block: WordPress renders a block whose class names the variation and adds the instance's stylesheet
     * to {@code block-style-variation-styles}; the library writes the same stylesheet, and raises the same notices,
     * for the instance name WordPress took, from the generated data and from the variation as WordPress's merged data
     * holds it (the form the callers pass). Inner block variations, registered or not, never print.
     */
    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    void variationInstancesMatchWordPress() throws Exception {
        ReleaseTree.ensure();
        long start = System.nanoTime();
        List<ObjectNode> data = GeneratedCases.sample(
                ThemeJsonArbitraries.variationInstances(), "variation-instance", VARIATION_INSTANCE_CASES);
        List<String> blocks = ThemeJsonArbitraries.INSTANCE_BLOCKS;
        List<ParityCases.ParityCase> cases = new ArrayList<>();
        Map<String, ParityCases.Session> sessions = new LinkedHashMap<>();
        for (int s = 0; s < INSTANCE_SETTINGS.size(); s++) {
            ObjectNode content = NODES.objectNode().put("version", 3).put("isGlobalStylesUserThemeJSON", true);
            JsonNode settings = OracleJson.MAPPER.readTree(INSTANCE_SETTINGS.get(s));
            if (!settings.isEmpty()) {
                content.set("settings", settings);
            }
            ObjectNode variations = content.putObject("styles").putObject("blocks");
            ObjectNode registry = NODES.objectNode();
            // an inner block variation name the registry knows, so the removal is seen with the name registered
            registry.putArray("core/paragraph").add("qwtj-soft");
            List<String> ids = new ArrayList<>();
            for (int i = s; i < data.size(); i += INSTANCE_SETTINGS.size()) {
                String block = blocks.get(i % blocks.size());
                String name = "qwv-" + i;
                variations
                        .withObjectProperty(block)
                        .withObjectProperty("variations")
                        .set(name, data.get(i));
                (registry.has(block) ? (ArrayNode) registry.get(block) : registry.putArray(block)).add(name);
                ids.add("instance-" + i);
            }
            ParityCases.Session session = ParityCases.Session.of("qwtj-empty")
                    .withUserContent(OracleJson.MAPPER.writeValueAsString(content))
                    .withBlockStyles(registry);
            String settingsId = "instance-settings-" + s;
            cases.add(new ParityCases.ParityCase(settingsId, "global_settings", NODES.objectNode(), session));
            sessions.put(settingsId, session);
            for (String id : ids) {
                int i = Integer.parseInt(id.substring("instance-".length()));
                String block = blocks.get(i % blocks.size());
                ObjectNode in = NODES.objectNode().put("block", block).put("className", "is-style-qwv-" + i);
                cases.add(new ParityCases.ParityCase(id, "variation_instance", in, session));
            }
        }
        Map<String, ParityCases.Answer> answers = ParityCases.run(cases);
        // no difference is excused: the aspect has no skip entries of its own
        ParityRun run = new ParityRun("lib-wp-theme-json", ParitySkipList.empty(), INSTANCE_FAILURES);
        Map<String, ThemeJsonEnvironment> environments = new LinkedHashMap<>();
        int printed = 0;
        int innerVariations = 0;
        for (ParityCases.ParityCase c : cases) {
            if (!c.fn().equals("variation_instance")) {
                continue;
            }
            int i = Integer.parseInt(c.id().substring("instance-".length()));
            String settingsId = "instance-settings-" + i % INSTANCE_SETTINGS.size();
            JsonNode site = answers.get(settingsId).value();
            ThemeJsonEnvironment environment = environments.get(settingsId);
            if (environment == null) {
                environment = ParityCases.environment(sessions.get(settingsId), PhpSanitizeTitle.ascii())
                        .withLimits(UserDataLimits.none());
                environments.put(settingsId, environment);
            }
            JsonNode wordpress = answers.get(c.id()).value();
            String name = "qwv-" + i;
            String instance = instanceName(wordpress.path("className").asText(), name);
            ObjectNode variation = data.get(i).deepCopy();
            JsonNode elements = variation.remove("elements");
            JsonNode inner = variation.remove("blocks");
            if (inner != null && inner.toString().contains("\"variations\"")) {
                innerVariations++;
            }
            JsonNode viewport = site.path("viewport").isMissingNode() ? NODES.nullNode() : site.get("viewport");
            VariationInstanceCss.Result ours = VariationInstanceCss.css(
                    environment,
                    c.in().path("block").asText(),
                    instance,
                    variation,
                    elements == null ? NODES.objectNode() : elements,
                    inner == null ? NODES.objectNode() : inner,
                    viewport,
                    site);
            String css = wordpress.path("css").asText();
            if (!css.isEmpty()) {
                printed++;
            }
            run.compare(c.id(), "variation-instance", css, ours.css());
            run.compare(
                    c.id(),
                    "variation-instance-notices",
                    Functions.comparable(wordpress.path("warnings")),
                    Functions.comparable(OracleJson.MAPPER.valueToTree(ours.warnings())));
            // the form the callers pass: the variation as WordPress's merged data holds it (none when it sanitised
            // away)
            JsonNode held = wordpress.path("variations").path(name);
            ObjectNode merged = held.isObject() ? (ObjectNode) held.deepCopy() : NODES.objectNode();
            JsonNode mergedElements = merged.remove("elements");
            JsonNode mergedBlocks = merged.remove("blocks");
            run.compare(
                    c.id(),
                    "variation-instance-merged",
                    css,
                    VariationInstanceCss.css(
                                    environment,
                                    c.in().path("block").asText(),
                                    instance,
                                    merged,
                                    mergedElements == null ? NODES.objectNode() : mergedElements,
                                    mergedBlocks == null ? NODES.objectNode() : mergedBlocks,
                                    viewport,
                                    site)
                            .css());
        }
        System.out.printf(
                "lib-wp-theme-json variation instances: %d cases (%d printing, %d with inner variations),"
                        + " %d comparisons,"
                        + " %d differences, %.1f s%n",
                data.size(),
                printed,
                innerVariations,
                run.comparisons(),
                run.mismatches().size(),
                (System.nanoTime() - start) / 1e9);
        assertThat(printed).as("instances WordPress printed").isGreaterThan(data.size() / 2);
        assertThat(innerVariations).as("instances with inner block variations").isPositive();
        run.assertParity(VARIATION_INSTANCE_MIN_COMPARISONS);
    }

    static final Path INSTANCE_FAILURES = Path.of("target/wp-parity-variation-instance-failures.json");

    /**
     * The instance name WordPress gave the block: the class after {@code is-style-<name>--}, or the name with
     * {@code --0} when WordPress added none (the variation printed nothing).
     */
    static String instanceName(String className, String name) {
        String prefix = "is-style-" + name + "--";
        for (String token : className.split(" ")) {
            if (token.startsWith(prefix)) {
                return token.substring("is-style-".length());
            }
        }
        return name + "--0";
    }
}
