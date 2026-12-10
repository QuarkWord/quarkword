package org.quarkword.testing.wprenderparity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.quarkword.testing.wpscenario.ScenarioDatabase;

/**
 * Every kind of fixture content is written through WordPress's APIs: the singular set (a zone with daylight saving
 * time, dated permalinks, markup in names, a post without an author) and the test set with custom types and
 * taxonomies, templates, a synced pattern, a navigation post, a classic menu, audio, video and a deleted author. Both
 * sites share one MySQL server, whose databases they drop on close.
 */
@EnabledIfSystemProperty(named = "wp.version", matches = ".+")
class RenderFixturesInstallDbTest {

    static ScenarioDatabase database;

    @BeforeAll
    static void start() {
        assumeTrue(ScenarioDatabase.runtimeAvailable(), "ASSUMPTION: no container runtime");
        assumeTrue(WordPressRenderSite.phpAvailable(), "ASSUMPTION: no php with mysqli");
        database = ScenarioDatabase.start();
    }

    @AfterAll
    static void stop() {
        if (database != null) {
            database.close();
        }
    }

    static RenderCase probeCase(String id, String url, String markup) {
        return new RenderCase(
                id,
                id,
                url,
                Optional.empty(),
                Map.of(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Map.<String, JsonNode>of("qw_render_probes", TextNode.valueOf("1")),
                markup,
                RenderCase.DO_BLOCKS,
                RenderCase.Writes.NONE);
    }

    @Test
    void theSingularSetInstalls() {
        RenderFixtures fixtures = RenderFixtures.load("singular");
        try (WordPressRenderSite site = WordPressRenderSite.start(fixtures, "twentytwentyfive", database)) {
            assertThat(site.ids().keySet()).containsAll(fixtures.refs());
            RenderResult r = site.render(
                    probeCase(
                            "main",
                            "/?p=" + fixtures.post("main").id(),
                            "<!-- wp:qw-test/probe /--><!-- wp:post-author-name /--><!-- wp:post-date {\"displayType\":\"modified\"} /-->"));
            assertThat(r.html())
                    .startsWith(
                            "<p class=\"qw-probe\">1002|Hello &#8220;World&#8221; &#8212; it&#8217;s &lt;em&gt;here")
                    // WordPress's save filters took the markup out of the display name
                    .contains("<div class=\"wp-block-post-author-name\">Bob Writer &amp; \"Co\"</div>");
            RenderResult modified = site.render(probeCase(
                    "modified",
                    "/?p=" + fixtures.post("modified").id(),
                    "<!-- wp:post-date {\"displayType\":\"modified\",\"format\":\"Y-m-d H:i:s\"} /-->"));
            assertThat(modified.html())
                    .contains(fixtures.post("modified").modifiedLocal().orElseThrow());
            RenderResult photo = site.render(
                    probeCase("photo", "/?p=" + fixtures.post("main").id(), "<!-- wp:post-featured-image /-->"));
            assertThat(photo.html()).contains("2026/03/photo.jpg");
            // the custom type and its taxonomy: a book is a singular post holding a child genre
            RenderResult dune = site.render(probeCase(
                    "dune",
                    "/?post_type=book&p=" + fixtures.post("dune").id(),
                    "<!-- wp:qw-test/probe /--><!-- wp:post-terms {\"term\":\"genre\"} /-->"));
            assertThat(dune.html())
                    .startsWith("<p class=\"qw-probe\">1030|Dune|1030|1|0|0|is_singular|")
                    .contains("/genre/scifi/\" rel=\"tag\">Sci &amp; Fi</a>");
            assertThat(site.checksums()).isEqualTo(site.dumpChecksums());
        }
    }

    @Test
    void everyKindOfContentInstalls() {
        RenderFixtures fixtures = RenderFixtures.load("org/quarkword/testing/wprenderparity/kinds.json");
        try (WordPressRenderSite site = WordPressRenderSite.start(fixtures, "twentytwentyfive", database)) {
            assertThat(site.ids().keySet()).containsAll(fixtures.refs());
            assertThat(site.ids().get("gone")).isGreaterThan(site.ids().get("writer"));
            RenderResult book = site.render(probeCase(
                    "book",
                    "/books-item/dune/",
                    "<!-- wp:qw-test/probe /--><!-- wp:post-terms {\"term\":\"genre\"} /-->"
                            + "<!-- wp:navigation {\"ref\":"
                            + fixtures.post("menu-nav").id()
                            + ",\"overlayMenu\":\"never\"} /--><!-- wp:block {\"ref\":"
                            + fixtures.post("synced").id() + "} /-->"));
            assertThat(book.html())
                    .startsWith("<p class=\"qw-probe\">1011|Dune|1011|1|0|0|is_singular|")
                    .contains("Sci &amp; Fi", ">Synced</p>", "About");
            RenderResult front = site.render(probeCase(
                    "front",
                    "/",
                    "<!-- wp:qw-test/probe /--><!-- wp:template-part {\"slug\":\"header\"} /-->"
                            + "<!-- wp:post-featured-image /-->"));
            assertThat(front.html())
                    .startsWith("<p class=\"qw-probe\">1001|About|1001|")
                    .contains("A &amp; B");
            RenderResult hello = site.render(
                    probeCase("hello", "/?p=" + fixtures.post("hello").id(), "<!-- wp:post-featured-image /-->"));
            assertThat(hello.html()).contains("2026/01/logo.png");
            for (String media : List.of("song", "clip", "tone")) {
                RenderResult r = site.render(probeCase(
                        media, "/?attachment_id=" + fixtures.attachment(media).id(), "<!-- wp:qw-test/probe /-->"));
                assertThat(r.html())
                        .as(media)
                        .startsWith("<p class=\"qw-probe\">"
                                + fixtures.attachment(media).id() + "|");
            }
            assertThat(site.checksums()).isEqualTo(site.dumpChecksums());
        }
    }
}
