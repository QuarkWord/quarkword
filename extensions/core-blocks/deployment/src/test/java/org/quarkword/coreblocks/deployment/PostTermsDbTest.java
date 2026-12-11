package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.security.SystemIdentity;
import org.quarkword.taxonomy.Taxonomy;
import org.quarkword.taxonomy.TermSnapshot;

/**
 * {@code core/post-terms} on both databases, with the values WordPress 7.1.3 gives for the same terms and attributes
 * (ids and links are this test's own): the context post's terms of a publicly queryable taxonomy, ordered by name
 * ignoring case, each linked to its archive with the name as stored, between kses'd prefix and suffix spans.
 */
class PostTermsDbTest {

    /** A hierarchical taxonomy of posts, public. */
    @Taxonomy(key = "genre", objectTypes = "post", hierarchical = true)
    static class Genre {}

    /**
     * A taxonomy of posts that is not public, so not publicly queryable, but shown in REST, so anyone may read its
     * terms: only the block's own check keeps them out.
     */
    @Taxonomy(key = "ledger", objectTypes = "post", publicly = false, restBase = "ledgers")
    static class Ledger {}

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            PostTermsDbTest.class,
            Genre.class,
            Ledger.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class,
            FootnotesDbTest.LoopType.class,
            FootnotesDbTest.Loop.class,
            FootnotesDbTest.LoopRenderer.class);

    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;

    private static final String SEPARATOR = "<span class=\"wp-block-post-terms__separator\">, </span>";

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    BlockRendering rendering;

    @Inject
    LinkBuilder links;

    @Inject
    FootnotesDbTest.Loop loop;

    @Inject
    Posts posts;

    @Inject
    SiteScope sites;

    @Inject
    SystemIdentity system;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    TermSnapshot news;

    TermSnapshot local;

    PostSnapshot main;

    @BeforeEach
    void posts() throws Exception {
        news = fixtures.category("News & Views", 0);
        local = fixtures.category("Local", news.id().value());
        main = fixtures.create(PostFixtures.post("Main", "<p>Body.</p>"));
        fixtures.terms(main, "category", news.id(), local.id());
    }

    @AfterEach
    void cleanUp() throws Exception {
        loop.items = List.of();
        fixtures.cleanUp();
    }

    @Test
    void categoriesDefault() throws Exception {
        assertThat(news.name()).isEqualTo("News &amp; Views");
        assertThat(on(main, "<!-- wp:post-terms {\"term\":\"category\"} /-->"))
                .isEqualTo("<div class=\"taxonomy-category wp-block-post-terms\">" + link(local, "Local") + SEPARATOR
                        + link(news, "News &amp; Views") + "</div>");
        // nothing names a post outside a request's post
        assertThat(CoreRenders.doBlocks(rendering, "<!-- wp:post-terms {\"term\":\"category\"} /-->", Optional.empty())
                        .html())
                .isEmpty();
    }

    @Test
    void tagsPrefixSuffixSeparator() throws Exception {
        TermSnapshot zeta = fixtures.term("post_tag", "Zeta", 0);
        TermSnapshot alpha = fixtures.term("post_tag", "alpha <i>x</i>", 0);
        fixtures.terms(main, "post_tag", zeta.id(), alpha.id());
        assertThat(alpha.name()).isEqualTo("alpha x");
        assertThat(on(
                        main,
                        "<!-- wp:post-terms {\"term\":\"post_tag\",\"prefix\":\"Tags: <b>x</b><script>s</script>\","
                                + "\"suffix\":\"<i>end</i>\",\"separator\":\" <|> \",\"textAlign\":\"center\"} /-->"))
                .isEqualTo("<div class=\"taxonomy-post_tag has-text-align-center wp-block-post-terms\"><span"
                        + " class=\"wp-block-post-terms__prefix\">Tags: <b>x</b>s</span>" + link(alpha, "alpha x")
                        + "<span class=\"wp-block-post-terms__separator\"> &lt;|&gt; </span>" + link(zeta, "Zeta")
                        + "<span class=\"wp-block-post-terms__suffix\"><i>end</i></span></div>");
    }

    @Test
    void emptySeparatorIsASpace() throws Exception {
        String space = "<div class=\"taxonomy-category wp-block-post-terms\">" + link(local, "Local")
                + "<span class=\"wp-block-post-terms__separator\"> </span>" + link(news, "News &amp; Views") + "</div>";
        // empty as PHP reads it: "" and "0"; a space is kept as it is
        for (String separator : List.of("\"\"", "\"0\"", "\" \"")) {
            assertThat(on(main, "<!-- wp:post-terms {\"term\":\"category\",\"separator\":" + separator + "} /-->"))
                    .as("separator %s", separator)
                    .isEqualTo(space);
        }
        // a separator the type's schema refuses takes the default
        String standard = "<div class=\"taxonomy-category wp-block-post-terms\">" + link(local, "Local") + SEPARATOR
                + link(news, "News &amp; Views") + "</div>";
        for (String separator : List.of("5", "null", "true", "[\"x\"]")) {
            assertThat(on(main, "<!-- wp:post-terms {\"term\":\"category\",\"separator\":" + separator + "} /-->"))
                    .as("separator %s", separator)
                    .isEqualTo(standard);
        }
    }

    @Test
    void separatorIsEscaped() throws Exception {
        assertThat(on(
                        main,
                        "<!-- wp:post-terms {\"term\":\"category\",\"separator\":\"a\\u0000b&amp;c&x\\\"y'z"
                                + " &lt; &#039; &nbsp; &bogus; &#0; &#x110000; \\u00e9\\ud83d\\ude00\"} /-->"))
                .contains("<span class=\"wp-block-post-terms__separator\">a\u0000b&amp;c&amp;x&quot;y&#039;z &lt;"
                        + " &#039; &nbsp; &amp;bogus; &amp;#0; &amp;#x110000; é😀</span>");
    }

    @Test
    void gates() throws Exception {
        TermSnapshot entry = fixtures.term("ledger", "Entry", 0);
        fixtures.terms(main, "ledger", entry.id());
        // no taxonomy, one that is not registered or not publicly queryable, a post without a format, and taxonomy
        // names WordPress does not find (case, space, "", "0", a number the schema refuses)
        for (String term : List.of(
                "",
                "{\"term\":\"nav_menu\"}",
                "{\"term\":\"nope\"}",
                "{\"term\":\"post_format\"}",
                "{\"term\":\"ledger\"}",
                "{\"term\":\"Category\"}",
                "{\"term\":\"category \"}",
                "{\"term\":\"\"}",
                "{\"term\":\"0\"}",
                "{\"term\":5}")) {
            assertThat(on(main, "<!-- wp:post-terms " + term + " /-->"))
                    .as("attributes %s", term)
                    .isEmpty();
        }
    }

    @Test
    void noTermsAndPageGiveNothing() throws Exception {
        assertThat(on(main, "<!-- wp:post-terms {\"term\":\"post_tag\",\"prefix\":\"P\"} /-->"))
                .isEmpty();
        PostSnapshot page = fixtures.create(PostFixtures.page("Page", "<p>Page.</p>"));
        assertThat(on(page, "<!-- wp:post-terms {\"term\":\"category\"} /-->")).isEmpty();
    }

    @Test
    void prefixAndSuffixGoThroughKses() throws Exception {
        String terms = link(local, "Local") + SEPARATOR + link(news, "News &amp; Views");
        // a NUL, a broken script tag, quotes, an event handler and a javascript: link
        assertThat(on(
                        main,
                        "<!-- wp:post-terms {\"term\":\"category\",\"prefix\":\"a\\u0000<scr\\u0000ipt>x</script>\\\""
                                + " onclick=\\\"y\",\"suffix\":\"<img src=x onerror=y><a"
                                + " href=\\\"javascript:z\\\">q</a>\"} /-->"))
                .isEqualTo(
                        "<div class=\"taxonomy-category wp-block-post-terms\"><span"
                                + " class=\"wp-block-post-terms__prefix\">ax\" onclick=\"y</span>" + terms
                                + "<span class=\"wp-block-post-terms__suffix\"><img src=\"x\"><a href=\"z\">q</a></span></div>");
        // a style kses filters, a data attribute it keeps, references normalized; unclosed tags are left as written
        assertThat(on(
                        main,
                        "<!-- wp:post-terms {\"term\":\"category\",\"prefix\":\"<p style=\\\"color:red;behavior:url(x)"
                                + "\\\" data-x=\\\"1\\\" onclick=\\\"y\\\">p</p>&amp; &lt; &#039; &nbsp; &bogus; & x\","
                                + "\"suffix\":\"<em>z\"} /-->"))
                .isEqualTo("<div class=\"taxonomy-category wp-block-post-terms\"><span"
                        + " class=\"wp-block-post-terms__prefix\"><p style=\"color:red\" data-x=\"1\">p</p>&amp; &lt;"
                        + " &#039; &nbsp; &amp;bogus; &amp; x</span>" + terms
                        + "<span class=\"wp-block-post-terms__suffix\"><em>z</span></div>");
        // empty as PHP reads it ("0") writes no span; a space does
        assertThat(on(main, "<!-- wp:post-terms {\"term\":\"category\",\"prefix\":\"0\",\"suffix\":\"0\"} /-->"))
                .isEqualTo("<div class=\"taxonomy-category wp-block-post-terms\">" + terms + "</div>");
        assertThat(on(main, "<!-- wp:post-terms {\"term\":\"category\",\"prefix\":\" \",\"suffix\":\" \"} /-->"))
                .isEqualTo("<div class=\"taxonomy-category wp-block-post-terms\"><span"
                        + " class=\"wp-block-post-terms__prefix\"> </span>" + terms
                        + "<span class=\"wp-block-post-terms__suffix\"> </span></div>");
    }

    @Test
    void wrapperClasses() throws Exception {
        String terms = link(local, "Local") + SEPARATOR + link(news, "News &amp; Views") + "</div>";
        // the legacy alignment when it is set, written as PHP writes the value; then the link colour class
        List<List<String>> alignments = List.of(
                List.of("\"\"", "has-text-align- "),
                List.of("\"0\"", "has-text-align-0 "),
                List.of("\"a\\\" b\"", "has-text-align-a&quot; b "),
                List.of("5", "has-text-align-5 "),
                List.of("1.5", "has-text-align-1.5 "),
                List.of("1e20", "has-text-align-1.0E+20 "),
                List.of("0.1", "has-text-align-0.1 "),
                List.of("true", "has-text-align-1 "),
                List.of("false", "has-text-align- "),
                List.of("[\"x\"]", "has-text-align-Array "),
                List.of("null", ""));
        for (List<String> alignment : alignments) {
            assertThat(on(
                            main,
                            "<!-- wp:post-terms {\"term\":\"category\",\"textAlign\":" + alignment.get(0) + "} /-->"))
                    .as("textAlign %s", alignment.get(0))
                    .isEqualTo("<div class=\"taxonomy-category " + alignment.get(1) + "wp-block-post-terms\">" + terms);
        }
        assertThat(on(
                        main,
                        "<!-- wp:post-terms {\"term\":\"category\",\"textAlign\":\"center\",\"style\":{\"elements\":"
                                + "{\"link\":{\"color\":{\"text\":\"\"}}}}} /-->"))
                .startsWith("<div class=\"taxonomy-category has-text-align-center has-link-color ");
        assertThat(on(
                        main,
                        "<!-- wp:post-terms {\"term\":\"category\",\"style\":{\"elements\":{\"link\":{\"color\":"
                                + "{\"background\":\"red\"}}}}} /-->"))
                .startsWith("<div class=\"taxonomy-category wp-block-post-terms\">");
        // a class name and an anchor breaking out are escaped where the wrapper writes them
        assertThat(on(
                        main,
                        "<!-- wp:post-terms {\"term\":\"category\",\"className\":\"a\\\" onclick=\\\"b\",\"anchor\":"
                                + "\"x\\\" y=\\\"z\",\"prefix\":\"P\"} /-->"))
                .isEqualTo("<div class=\"taxonomy-category a&quot; onclick=&quot;b wp-block-post-terms\""
                        + " id=\"x&quot; y=&quot;z\"><span class=\"wp-block-post-terms__prefix\">P</span>" + terms);
    }

    @Test
    void hierarchicalCustomTaxonomy() throws Exception {
        TermSnapshot fiction = fixtures.term("genre", "Fiction", 0);
        TermSnapshot scifi = fixtures.term("genre", "Sci & Fi", fiction.id().value());
        fixtures.terms(main, "genre", scifi.id());
        assertThat(on(main, "<!-- wp:post-terms {\"term\":\"genre\"} /-->"))
                .isEqualTo(
                        "<div class=\"taxonomy-genre wp-block-post-terms\">" + link(scifi, "Sci &amp; Fi") + "</div>");
    }

    /**
     * A post format's term is written with the format's label, as WordPress reads format terms ({@code Aside}); a
     * format term whose slug names no format has an empty name.
     */
    @Test
    void postFormatTermsShowTheirLabel() throws Exception {
        fixtures.format(main, "aside");
        String html = on(main, "<!-- wp:post-terms {\"term\":\"post_format\"} /-->");
        assertThat(html)
                .startsWith("<div class=\"taxonomy-post_format wp-block-post-terms\"><a href=\"")
                .endsWith("\" rel=\"tag\">Aside</a></div>");
        PostSnapshot odd = fixtures.create(PostFixtures.post("Odd", "<p>Odd.</p>"));
        TermSnapshot bogus = fixtures.term("post_format", "post-format-bogus", 0);
        assertThat(bogus.slug()).isEqualTo("post-format-bogus");
        fixtures.terms(odd, "post_format", bogus.id());
        assertThat(on(odd, "<!-- wp:post-terms {\"term\":\"post_format\"} /-->"))
                .startsWith("<div class=\"taxonomy-post_format wp-block-post-terms\"><a href=\"")
                .endsWith("\" rel=\"tag\"></a></div>");
    }

    /**
     * The plain links WordPress writes without a permalink structure: a category by id, a tag and a custom taxonomy's
     * term by their own slug (a child's alone; {@code sci-fi} is the slug WordPress derives from {@code Sci &amp; Fi}).
     */
    @Test
    void plainTermLinks() throws Exception {
        TermSnapshot alpha = fixtures.term("post_tag", "alpha", 0);
        TermSnapshot fiction = fixtures.term("genre", "Fiction", 0);
        TermSnapshot scifi = fixtures.term("genre", "Sci & Fi", fiction.id().value());
        fixtures.terms(main, "post_tag", alpha.id());
        fixtures.terms(main, "genre", scifi.id());
        String home = CoreRenders.inRequest(scope -> links.home()).html();
        assertThat(on(main, "<!-- wp:post-terms {\"term\":\"category\"} /-->"))
                .contains("<a href=\"" + home + "/?cat=" + local.id().value() + "\" rel=\"tag\">Local</a>")
                .contains("<a href=\"" + home + "/?cat=" + news.id().value() + "\" rel=\"tag\">News &amp; Views</a>");
        assertThat(on(main, "<!-- wp:post-terms {\"term\":\"post_tag\"} /-->"))
                .contains("<a href=\"" + home + "/?tag=alpha\" rel=\"tag\">alpha</a>");
        assertThat(on(main, "<!-- wp:post-terms {\"term\":\"genre\"} /-->"))
                .contains("<a href=\"" + home + "/?genre=sci-fi\" rel=\"tag\">Sci &amp; Fi</a>");
    }

    /**
     * Context ids: WordPress reads digits (with leading zeros) as the post, and also {@code " 6"}, {@code "6 "},
     * {@code "+6"}, {@code "6.0"} and {@code 6.7}; QuarkWord only an integer above 0 or a text of ASCII digits, so the
     * others show nothing. Both show nothing for the rest.
     */
    @Test
    void contextIds() throws Exception {
        long id = main.id().value();
        String shown = "<li><div class=\"taxonomy-category wp-block-post-terms\">" + link(local, "Local") + SEPARATOR
                + link(news, "News &amp; Views") + "</div></li>";
        loop.items = List.of(
                item(JSON.numberNode(id)),
                item(JSON.textNode(Long.toString(id))),
                item(JSON.textNode("0" + id)),
                item(JSON.textNode(" " + id)),
                item(JSON.textNode(id + " ")),
                item(JSON.textNode("+" + id)),
                item(JSON.textNode(id + ".0")),
                item(JSON.numberNode(id + 0.7)),
                item(JSON.textNode(id + "abc")),
                item(JSON.numberNode(-id)),
                item(JSON.numberNode(0)),
                item(JSON.booleanNode(true)),
                item(JSON.arrayNode().add(id)),
                item(JSON.nullNode()),
                item(JSON.numberNode(999999999L)));
        PostSnapshot page = fixtures.create(PostFixtures.page("Host", "<p>Host.</p>"));
        assertThat(on(
                        page,
                        "<!-- wp:qw-test/notes-loop --><!-- wp:post-terms {\"term\":\"category\"} /-->"
                                + "<!-- /wp:qw-test/notes-loop -->"))
                .isEqualTo(shown.repeat(3) + "<li></li>".repeat(12));
    }

    /**
     * A post deleted after the request read it (by another request, so this one's read is not forgotten) has no
     * terms to show, and the page still renders.
     */
    @Test
    void aPostDeletedAfterTheRequestReadItShowsNothing() throws Exception {
        PostSnapshot gone = sites.call(
                PostFixtures.MAIN,
                () -> system.call(() ->
                        posts.create(PostFixtures.post("Gone", "<p>Gone.</p>").build())));
        fixtures.terms(gone, "category", news.id());
        String markup = "<!-- wp:post-terms {\"term\":\"category\"} /-->";
        assertThat(on(gone, markup))
                .isEqualTo("<div class=\"taxonomy-category wp-block-post-terms\">" + link(news, "News &amp; Views")
                        + "</div>");
        String html = CoreRenders.inRequest(scope -> {
                    queries.set(TestMainQueries.singular(gone));
                    return scope.withPost(Optional.of(gone.renderPost()), () -> {
                        assertThat(scope.post(gone.id())).isPresent();
                        Jdbc.update(
                                dataSource,
                                "delete from qw_post where id = ?",
                                gone.id().value());
                        StringBuilder out = new StringBuilder();
                        for (Block block : WpBlocks.parse(markup + "|")) {
                            out.append(rendering.render(
                                    block, OptionalLong.of(gone.id().value())));
                        }
                        return out.toString();
                    });
                })
                .html();
        assertThat(html).isEqualTo("|");
    }

    /** {@code markup} rendered on {@code post}'s own request: the post is the main query's and the global post. */
    private String on(PostSnapshot post, String markup) {
        return CoreRenders.inRequest(scope -> {
                    queries.set(TestMainQueries.singular(post));
                    return scope.withPost(Optional.of(post.renderPost()), () -> {
                        StringBuilder out = new StringBuilder();
                        for (Block block : WpBlocks.parse(markup)) {
                            out.append(rendering.render(
                                    block, OptionalLong.of(post.id().value())));
                        }
                        return out.toString();
                    });
                })
                .html();
    }

    /** The term's link as the block writes it, with {@code name}. */
    private String link(TermSnapshot term, String name) {
        String href = CoreRenders.inRequest(scope -> links.term(term.taxonomy(), term.id(), term.slug()))
                .html();
        return "<a href=\"" + href + "\" rel=\"tag\">" + name + "</a>";
    }

    private static ObjectNode item(JsonNode postId) {
        ObjectNode item = JSON.objectNode();
        item.set("postId", postId);
        item.put("postType", "post");
        return item;
    }
}
