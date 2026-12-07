package org.quarkword.testing.wprestparity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.quarkword.testing.wporacle.OracleJson;
import org.quarkword.testing.wpscenario.ScenarioDatabase;
import org.quarkword.testing.wpscenario.WordPressTree;

/**
 * The pinned WordPress Importer in the served tree: installed from the pin's files alone, able to import an export into
 * a site of the network through {@code import_wxr}, and removed from the tree when the site closes.
 */
@EnabledIfSystemProperty(named = "wp.version", matches = ".+")
class ImporterInstallDbTest {

    static final String EXPORT = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0" xmlns:excerpt="http://wordpress.org/export/1.2/excerpt/"
             xmlns:content="http://purl.org/rss/1.0/modules/content/" xmlns:dc="http://purl.org/dc/elements/1.1/"
             xmlns:wp="http://wordpress.org/export/1.2/">
            <channel>
            <title>Old</title>
            <link>http://old.example</link>
            <wp:wxr_version>1.2</wp:wxr_version>
            <wp:base_site_url>http://old.example</wp:base_site_url>
            <wp:base_blog_url>http://old.example</wp:base_blog_url>
            <wp:author><wp:author_id>3</wp:author_id><wp:author_login><![CDATA[frank]]></wp:author_login>\
            <wp:author_email><![CDATA[frank@example.test]]></wp:author_email>\
            <wp:author_display_name><![CDATA[Frank]]></wp:author_display_name></wp:author>
            <item>
            <title><![CDATA[Imported]]></title>
            <dc:creator><![CDATA[frank]]></dc:creator>
            <content:encoded><![CDATA[<p>Hello</p>]]></content:encoded>
            <excerpt:encoded><![CDATA[]]></excerpt:encoded>
            <wp:post_id>321</wp:post_id>
            <wp:post_date><![CDATA[2020-01-02 03:04:05]]></wp:post_date>
            <wp:post_date_gmt><![CDATA[2020-01-02 03:04:05]]></wp:post_date_gmt>
            <wp:post_name><![CDATA[imported]]></wp:post_name>
            <wp:status><![CDATA[publish]]></wp:status>
            <wp:post_parent>0</wp:post_parent>
            <wp:menu_order>0</wp:menu_order>
            <wp:post_type><![CDATA[post]]></wp:post_type>
            </item>
            </channel>
            </rss>
            """;

    @Test
    void theImporterRunsFromItsPinnedFilesAndLeavesWithTheSite() throws Exception {
        assumeTrue(ScenarioDatabase.runtimeAvailable(), "ASSUMPTION: no container runtime");
        Path tree = WordPressTree.ensure(System.getProperty("wp.version"));
        Path plugin =
                tree.toAbsolutePath().normalize().resolve("wp-content/plugins").resolve(ImporterPlugin.DIRECTORY);
        try (ScenarioDatabase database = ScenarioDatabase.start();
                WordPressRestSite site = WordPressRestSite.start(tree, database, System.getProperty("wp.php", "php"))) {
            Set<String> files = site.installImporter();
            for (String file : files) {
                assertThat(plugin.resolve(file)).isRegularFile();
            }
            ObjectNode create =
                    OracleJson.MAPPER.createObjectNode().put("path", "/imp/").put("title", "Import");
            site.operation("create_site", create);
            Path export = Files.createTempFile(Path.of("target"), "import-install", ".xml");
            Files.writeString(export, EXPORT, StandardCharsets.UTF_8);
            ObjectNode input = OracleJson.MAPPER
                    .createObjectNode()
                    .put("site", "/imp/")
                    .put("as", "alice")
                    .put("file", export.toAbsolutePath().toString())
                    .put("fetch", false)
                    .put("rewrite", false);
            input.putArray("authors").add("frank");
            input.putObject("author_map").put("frank", "create");

            JsonNode answer = site.operation("import_wxr", input);

            assertThat(answer.path("processed_posts").path("321").asLong()).isEqualTo(321);
            assertThat(answer.path("processed_authors").path("3").asLong()).isPositive();
            assertThat(answer.path("output").toString()).contains("All done.");
            List<String> included = new ArrayList<>();
            answer.path("included").forEach(path -> included.add(path.asText()));
            assertThat(included).contains("src/wordpress-importer.php", "src/class-wp-import.php");
            assertThat(files).containsAll(included);
        }
        assertThat(plugin).doesNotExist();
    }
}
