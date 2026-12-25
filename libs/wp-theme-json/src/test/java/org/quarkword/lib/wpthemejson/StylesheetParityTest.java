package org.quarkword.lib.wpthemejson;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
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
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.quarkword.testing.wporacle.OracleJson;

/**
 * Whole global stylesheets: the library's against WordPress's for whole theme chains, booted per session. The parity
 * methods are active only with {@code -Pwp-parity}.
 */
class StylesheetParityTest {

    static final Path SHEET_CASES = Path.of("src/test/resources/sheet-cases.json");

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
        for (JsonNode c : OracleJson.MAPPER.readTree(SHEET_CASES.toFile())) {
            sessions.put(c.path("id").asText(), session(c));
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
    private static String variationContent(Path file) throws IOException {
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

    private static ParityCases.Session session(JsonNode c) {
        ParityCases.Session session = ParityCases.Session.of(c.path("theme").asText());
        if (c.has("template")) {
            session = session.withTemplate(c.get("template").asText());
        }
        if (c.has("userContent")) {
            session = session.withUserContent(c.get("userContent").asText());
        }
        return session;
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
}
