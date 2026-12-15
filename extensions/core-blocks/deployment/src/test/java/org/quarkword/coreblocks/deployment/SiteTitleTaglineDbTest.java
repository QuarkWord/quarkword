package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.Queried;
import org.quarkword.coreblocks.deployment.CoreRenders.Rendered;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.persistence.Options;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.SystemIdentity;

/**
 * {@code core/site-title} and {@code core/site-tagline} on both databases, with the values WordPress 7.1.3 gives for
 * the same options, attributes and requests. Options are written through the application's option writes, so the save
 * filters apply as {@code update_option}'s do, or straight into the database where a test says so. {@code {H}} in an
 * expected value is the test site's home address, which WordPress writes as {@code http://example.org}.
 */
class SiteTitleTaglineDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            SiteTitleTaglineDbTest.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class);

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    BlockRendering rendering;

    @Inject
    LinkBuilder links;

    @Inject
    Options options;

    @Inject
    SiteScope sites;

    @Inject
    SystemIdentity system;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    private final Set<String> remembered = new HashSet<>();

    private final List<Runnable> undo = new ArrayList<>();

    @AfterEach
    void cleanUp() throws Exception {
        for (int i = undo.size() - 1; i >= 0; i--) {
            undo.get(i).run();
        }
        fixtures.cleanUp();
    }

    @Test
    void titleLinksHome() throws Exception {
        option("blogname", "Test");
        String current = "<h1 class=\"wp-block-site-title\"><a href=\"{H}\" target=\"_self\" rel=\"home\""
                + " aria-current=\"page\">Test</a></h1>";
        String plain = "<h1 class=\"wp-block-site-title\"><a href=\"{H}\" target=\"_self\" rel=\"home\">Test</a></h1>";
        // the front page of the latest posts
        assertThat(title(home(0))).isEqualTo(current);
        // a single post
        PostSnapshot post = fixtures.create(PostFixtures.post("A post", "<p>x</p>"));
        assertThat(title(Optional.of(TestMainQueries.singular(post)))).isEqualTo(plain);
        // the second page of the front page
        assertThat(title(home(2))).isEqualTo(plain);
        // a search and a 404
        assertThat(title(listing(Set.of("is_search"), 0, Optional.empty()))).isEqualTo(plain);
        assertThat(title(listing(Set.of("is_404"), 0, Optional.empty()))).isEqualTo(plain);
        // no main query, as a REST render
        assertThat(title(Optional.empty())).isEqualTo(plain);
    }

    @Test
    void titleCurrentWithAStaticFrontPage() throws Exception {
        option("blogname", "Test");
        String current = "<h1 class=\"wp-block-site-title\"><a href=\"{H}\" target=\"_self\" rel=\"home\""
                + " aria-current=\"page\">Test</a></h1>";
        String plain = "<h1 class=\"wp-block-site-title\"><a href=\"{H}\" target=\"_self\" rel=\"home\">Test</a></h1>";
        PostSnapshot front = fixtures.create(PostFixtures.page("Front", "<p>a</p>"));
        PostSnapshot blog = fixtures.create(PostFixtures.page("Blog", "<p>b</p>"));
        option("show_on_front", TextNode.valueOf("page"));
        option("page_on_front", IntNode.valueOf((int) front.id().value()));
        option("page_for_posts", IntNode.valueOf((int) blog.id().value()));
        // the static front page
        assertThat(title(listing(
                        Set.of("is_front_page", "is_page", "is_singular"), 0, Optional.of(new Queried.Post(front)))))
                .isEqualTo(current);
        // its second page as a paginated page: the page query variable, which is not paged
        assertThat(title(Optional.of(new MainQuery(
                        List.of(front),
                        1,
                        0,
                        0,
                        2,
                        Set.of("is_front_page", "is_page", "is_singular"),
                        Optional.of(new Queried.Post(front)),
                        Map.of("page", "2"),
                        Optional.of(front),
                        "/?page=2",
                        Map.of("page", "2")))))
                .isEqualTo(current);
        // the posts page: the blog home, but the posts page is the queried object
        assertThat(title(listing(Set.of("is_home"), 0, Optional.of(new Queried.Post(blog)))))
                .isEqualTo(plain);
        // its second page
        assertThat(title(listing(Set.of("is_home", "is_paged"), 2, Optional.of(new Queried.Post(blog)))))
                .isEqualTo(plain);
        // a site whose front page is a page that is not set: the blog home queries nothing, which is not the posts page
        option("page_on_front", IntNode.valueOf(0));
        assertThat(title(listing(Set.of("is_home"), 0, Optional.empty()))).isEqualTo(current);
        // and without a posts page, nothing queried is the posts page 0
        option("page_for_posts", IntNode.valueOf(0));
        assertThat(title(listing(Set.of("is_home"), 0, Optional.empty()))).isEqualTo(plain);
    }

    @Test
    void titleLevelsAndAttributes() throws Exception {
        option("blogname", "A & B <b>\"bold\"</b> 'q'");
        Rendered styled = render(
                "<!-- wp:site-title {\"level\":0,\"linkTarget\":\"_blank\",\"textAlign\":\"center\",\"style\":"
                        + "{\"elements\":{\"link\":{\"color\":{\"text\":\"#f00\"}}}}} /-->",
                home(0));
        assertThat(styled.html().replace(homeAddress(), "{H}"))
                .isEqualTo("<p class=\"has-text-align-center has-link-color wp-elements-1 wp-block-site-title\">"
                        + "<a href=\"{H}\" target=\"_blank\" rel=\"home\" aria-current=\"page\">A &amp; B &lt;b&gt;"
                        + "&quot;bold&quot;&lt;/b&gt; &#039;q&#039;</a></p>");
        assertThat(styled.supportCss()).isEqualTo(".wp-elements-1 a:where(:not(.wp-element-button)){color:#f00;}");
        assertThat(styled.styles()).containsExactly("wp-block-site-title");
        option("blogname", "Test");
        // "2" is h2; WordPress writes <h7> for 7, the default h1 here
        assertThat(title("<!-- wp:site-title {\"level\":7} /--><!-- wp:site-title {\"level\":\"2\"} /-->", none()))
                .isEqualTo(
                        "<h1 class=\"wp-block-site-title\"><a href=\"{H}\" target=\"_self\" rel=\"home\">Test</a></h1>"
                                + "<h2 class=\"wp-block-site-title\"><a href=\"{H}\" target=\"_self\" rel=\"home\">Test</a>"
                                + "</h2>");
        // each saved level, the WordPress tag in the comment where the default replaces it
        List<String[]> levels = List.of(
                new String[] {"\"3.7\"", "h3"},
                new String[] {"\"1e1\"", "h1"}, // h10
                new String[] {"\" 7\"", "h1"}, // h7
                new String[] {"\"7abc\"", "h1"},
                new String[] {"-0", "p"},
                new String[] {"0", "p"},
                new String[] {"\"0\"", "h1"}, // h0
                new String[] {"9223372036854775807", "h1"}, // h9223372036854775807
                new String[] {"9223372036854775808", "h1"}, // h-9223372036854775808
                new String[] {"2.9", "h2"},
                new String[] {"-1", "h1"}, // h-1
                new String[] {"7", "h1"}, // h7
                new String[] {"true", "h1"},
                new String[] {"[1]", "h1"},
                new String[] {"{\"a\":1}", "h1"},
                new String[] {"1e400", "h1"}, // h0
                new String[] {"0.0", "h1"}, // h0
                new String[] {"-0.0", "h1"}, // h0
                new String[] {"null", "h1"},
                new String[] {"\"\"", "h1"},
                new String[] {"\"+4\"", "h4"},
                new String[] {"\"4.\"", "h4"},
                new String[] {"1e0", "h1"},
                new String[] {"\"6 \"", "h6"},
                new String[] {"false", "h1"});
        for (String[] level : levels) {
            assertThat(title("<!-- wp:site-title {\"level\":" + level[0] + ",\"isLink\":false} /-->", none()))
                    .as("level %s", level[0])
                    .isEqualTo("<" + level[1] + " class=\"wp-block-site-title\">Test</" + level[1] + ">");
        }
    }

    @Test
    void titleAttributeValues() throws Exception {
        option("blogname", "Test");
        String link = "<a href=\"{H}\" target=\"_self\" rel=\"home\">Test</a>";
        assertThat(title(
                        "<!-- wp:site-title {\"style\":{\"elements\":{\"link\":{\"color\":{\"text\":\"#f00\"}}}}} /-->",
                        none()))
                .isEqualTo("<h1 class=\"has-link-color wp-elements-1 wp-block-site-title\">" + link + "</h1>");
        assertThat(title("<!-- wp:site-title {\"textAlign\":\"\"} /-->", none()))
                .isEqualTo("<h1 class=\"wp-block-site-title\">" + link + "</h1>");
        assertThat(title("<!-- wp:site-title {\"textAlign\":\"left\\\" onclick=\\\"x\"} /-->", none()))
                .isEqualTo("<h1 class=\"has-text-align-left&quot; onclick=&quot;x wp-block-site-title\">" + link
                        + "</h1>");
        assertThat(title("<!-- wp:site-title {\"linkTarget\":\"_blank\\\" onclick=\\\"x\\\"><script>\"} /-->", none()))
                .isEqualTo("<h1 class=\"wp-block-site-title\"><a href=\"{H}\" target=\"_blank&quot; onclick=&quot;x"
                        + "&quot;&gt;&lt;script&gt;\" rel=\"home\">Test</a></h1>");
        // "0" and 0 turn the link off, "false" and "yes" do not
        assertThat(title("<!-- wp:site-title {\"isLink\":\"0\"} /--><!-- wp:site-title {\"isLink\":0} /-->", none()))
                .isEqualTo("<h1 class=\"wp-block-site-title\">Test</h1><h1 class=\"wp-block-site-title\">Test</h1>");
        assertThat(title(
                        "<!-- wp:site-title {\"isLink\":\"false\"} /--><!-- wp:site-title {\"isLink\":\"yes\"} /-->",
                        none()))
                .isEqualTo("<h1 class=\"wp-block-site-title\">" + link + "</h1><h1 class=\"wp-block-site-title\">"
                        + link + "</h1>");
        assertThat(title(
                        "<!-- wp:site-title {\"isLink\":false,\"textAlign\":\"center\",\"style\":{\"elements\":{\"link\":"
                                + "{\"color\":{\"text\":\"#f00\"}}}}} /-->",
                        none()))
                .isEqualTo("<h1 class=\"has-text-align-center has-link-color wp-elements-1 wp-block-site-title\">Test"
                        + "</h1>");
        // a link target empty as PHP reads it is _self; one of the wrong type is dropped
        for (String target : List.of("\"\"", "0", "[\"a\"]", "\"0\"")) {
            assertThat(title("<!-- wp:site-title {\"linkTarget\":" + target + "} /-->", none()))
                    .as("target %s", target)
                    .isEqualTo("<h1 class=\"wp-block-site-title\">" + link + "</h1>");
        }
        assertThat(title(
                        "<!-- wp:site-title {\"linkTarget\":\" \"} /--><!-- wp:site-title {\"linkTarget\":\"x\"} /-->",
                        none()))
                .isEqualTo("<h1 class=\"wp-block-site-title\"><a href=\"{H}\" target=\" \" rel=\"home\">Test</a></h1>"
                        + "<h1 class=\"wp-block-site-title\"><a href=\"{H}\" target=\"x\" rel=\"home\">Test</a></h1>");
        // textAlign is not declared, so any value is kept: "0" and null write nothing, PHP's text of the rest is used
        assertThat(title(
                        "<!-- wp:site-title {\"textAlign\":\"0\",\"isLink\":false} /--><!-- wp:site-title {\"textAlign\":"
                                + "null,\"isLink\":false} /--><!-- wp:site-title {\"textAlign\":5,\"isLink\":false} /-->"
                                + "<!-- wp:site-title {\"textAlign\":true,\"isLink\":false} /--><!-- wp:site-title"
                                + " {\"textAlign\":[\"a\"],\"isLink\":false} /-->",
                        none()))
                .isEqualTo("<h1 class=\"wp-block-site-title\">Test</h1><h1 class=\"wp-block-site-title\">Test</h1>"
                        + "<h1 class=\"has-text-align-5 wp-block-site-title\">Test</h1><h1 class=\"has-text-align-1"
                        + " wp-block-site-title\">Test</h1><h1 class=\"has-text-align-Array wp-block-site-title\">Test"
                        + "</h1>");
    }

    @Test
    void emptyNameRendersNothing() throws Exception {
        option("blogname", "   ");
        Rendered spaces = render("<!-- wp:site-title /-->", home(0));
        assertThat(spaces.html()).isEmpty();
        assertThat(spaces.styles()).isEmpty();
        rawOption("blogname", " \u0000 ");
        Rendered nul = render("<!-- wp:site-title /-->", home(0));
        assertThat(nul.html()).isEmpty();
        assertThat(nul.styles()).isEmpty();
    }

    @Test
    void escapedOnce() throws Exception {
        // a value written straight into the database is escaped when printed
        rawOption("blogname", "X <script>alert(1)</script> &amp; Y");
        assertThat(title("<!-- wp:site-title {\"isLink\":false,\"level\":3} /-->", none()))
                .isEqualTo("<h3 class=\"wp-block-site-title\">X &lt;script&gt;alert(1)&lt;/script&gt; &amp; Y</h3>");
        // white space around the name is kept
        option("blogname", "  A b \t");
        assertThat(title("<!-- wp:site-title /-->", none()))
                .isEqualTo("<h1 class=\"wp-block-site-title\"><a href=\"{H}\" target=\"_self\" rel=\"home\">  A b \t"
                        + "</a></h1>");
        rawOption("blogname", "\u0000 \n A&B \t\u0000");
        assertThat(title("<!-- wp:site-title {\"isLink\":false} /-->", none()))
                .isEqualTo("<h1 class=\"wp-block-site-title\">\u0000 \n A&amp;B \t\u0000</h1>");
    }

    @Test
    void tagline() throws Exception {
        option("blogdescription", "");
        Rendered empty = render("<!-- wp:site-tagline /-->", none());
        assertThat(empty.html()).isEmpty();
        assertThat(empty.styles()).isEmpty();
        option("blogdescription", "0");
        assertThat(tagline("<!-- wp:site-tagline /-->")).isEmpty();
        option("blogdescription", "Just <b>another</b> & \"site\" <script>x</script>");
        Rendered saved = render("<!-- wp:site-tagline {\"level\":2,\"textAlign\":\"right\"} /-->", none());
        assertThat(saved.html())
                .isEqualTo("<h2 class=\"has-text-align-right wp-block-site-tagline\">Just &lt;b&gt;another&lt;/b&gt;"
                        + " &amp; &quot;site&quot; &lt;script&gt;x&lt;/script&gt;</h2>");
        assertThat(saved.styles()).containsExactly("wp-block-site-tagline");
        // a value written straight into the database is printed as stored
        rawOption("blogdescription", "Raw <script>alert(1)</script> & co");
        assertThat(tagline("<!-- wp:site-tagline /-->"))
                .isEqualTo("<p class=\"wp-block-site-tagline\">Raw <script>alert(1)</script> & co</p>");
        rawOption("blogdescription", "\u0000");
        assertThat(tagline("<!-- wp:site-tagline /-->")).isEqualTo("<p class=\"wp-block-site-tagline\">\u0000</p>");
        option("blogdescription", "   ");
        assertThat(tagline("<!-- wp:site-tagline /-->")).isEqualTo("<p class=\"wp-block-site-tagline\">   </p>");
    }

    @Test
    void taglineLevelsAndAttributes() throws Exception {
        option("blogdescription", "Tag");
        StringBuilder expected = new StringBuilder();
        StringBuilder markup = new StringBuilder();
        for (int level = 0; level <= 6; level++) {
            markup.append("<!-- wp:site-tagline {\"level\":").append(level).append("} /-->");
            String tag = level == 0 ? "p" : "h" + level;
            expected.append('<')
                    .append(tag)
                    .append(" class=\"wp-block-site-tagline\">Tag</")
                    .append(tag)
                    .append('>');
        }
        assertThat(tagline(markup.toString())).isEqualTo(expected.toString());
        // each saved level, the WordPress tag in the comment where the default replaces it
        List<String[]> levels = List.of(
                new String[] {"\"3.7\"", "h3"},
                new String[] {"\"1e1\"", "p"}, // h10
                new String[] {"\" 7\"", "p"}, // h7
                new String[] {"\"7abc\"", "p"},
                new String[] {"-0", "p"},
                new String[] {"\"0\"", "p"}, // h0
                new String[] {"9223372036854775807", "p"}, // h9223372036854775807
                new String[] {"9223372036854775808", "p"}, // h-9223372036854775808
                new String[] {"2.9", "h2"},
                new String[] {"-1", "p"}, // h-1
                new String[] {"7", "p"}, // h7
                new String[] {"true", "p"},
                new String[] {"[1]", "p"},
                new String[] {"{\"a\":1}", "p"},
                new String[] {"1e400", "p"}, // h0
                new String[] {"0.0", "p"}, // h0
                new String[] {"-0.0", "p"}, // h0
                new String[] {"null", "p"},
                new String[] {"\"\"", "p"},
                new String[] {"\"+4\"", "h4"},
                new String[] {"\"4.\"", "h4"},
                new String[] {"1e0", "h1"},
                new String[] {"\"6 \"", "h6"},
                new String[] {"false", "p"});
        for (String[] level : levels) {
            assertThat(tagline("<!-- wp:site-tagline {\"level\":" + level[0] + "} /-->"))
                    .as("level %s", level[0])
                    .isEqualTo("<" + level[1] + " class=\"wp-block-site-tagline\">Tag</" + level[1] + ">");
        }
        assertThat(tagline("<!-- wp:site-tagline {\"textAlign\":\"left\\\" onclick=\\\"x\"} /-->"))
                .isEqualTo("<p class=\"has-text-align-left&quot; onclick=&quot;x wp-block-site-tagline\">Tag</p>");
        assertThat(tagline("<!-- wp:site-tagline {\"textAlign\":\"\",\"style\":{\"elements\":{\"link\":{\"color\":"
                        + "{\"text\":\"#f00\"}}}}} /-->"))
                .isEqualTo("<p class=\"wp-elements-1 wp-block-site-tagline\">Tag</p>");
        assertThat(tagline(
                        "<!-- wp:site-tagline {\"textAlign\":\"0\"} /--><!-- wp:site-tagline {\"textAlign\":5} /-->"))
                .isEqualTo("<p class=\"wp-block-site-tagline\">Tag</p><p class=\"has-text-align-5"
                        + " wp-block-site-tagline\">Tag</p>");
    }

    // ---- rendering

    private String title(Optional<MainQuery> query) {
        return title("<!-- wp:site-title /-->", query);
    }

    /** {@code markup}'s html under {@code query}, with the test site's home address written {@code {H}}. */
    private String title(String markup, Optional<MainQuery> query) {
        return render(markup, query).html().replace(homeAddress(), "{H}");
    }

    private String tagline(String markup) {
        return render(markup, none()).html();
    }

    private Rendered render(String markup, Optional<MainQuery> query) {
        return CoreRenders.inRequest(scope -> {
            query.ifPresent(queries::set);
            StringBuilder out = new StringBuilder();
            for (Block block : WpBlocks.parse(markup)) {
                out.append(rendering.render(block, OptionalLong.empty()));
            }
            return out.toString();
        });
    }

    /** The test site's home address, as the blocks write it. */
    private String homeAddress() {
        return CoreRenders.inRequest(scope -> links.home()).html();
    }

    private static Optional<MainQuery> none() {
        return Optional.empty();
    }

    /** The latest posts' front page, on page {@code paged} (0 for the first). */
    private static Optional<MainQuery> home(int paged) {
        Set<String> conditionals =
                paged > 1 ? Set.of("is_home", "is_front_page", "is_paged") : Set.of("is_home", "is_front_page");
        return listing(conditionals, paged, Optional.empty());
    }

    private static Optional<MainQuery> listing(Set<String> conditionals, int paged, Optional<Queried> queried) {
        return Optional.of(new MainQuery(
                List.of(), 0, 0, paged, 0, conditionals, queried, Map.of(), Optional.empty(), "/", Map.of()));
    }

    // ---- options

    private void option(String name, String value) throws Exception {
        option(name, TextNode.valueOf(value));
    }

    private void option(String name, JsonNode value) throws Exception {
        remember(name);
        sites.call(PostFixtures.MAIN, () -> system.call(() -> options.set(name, value)));
    }

    /** Stores {@code value} as the option's text as it is, without the save filters. */
    private void rawOption(String name, String value) {
        remember(name);
        Jdbc.update(dataSource, "delete from qw_option where site_id = 1 and name = ?", name);
        insertOption(name, TextNode.valueOf(value).toString());
    }

    /** Puts the main site's option {@code name} back as it was before the test, once the test ends. */
    private void remember(String name) {
        if (!remembered.add(name)) {
            return;
        }
        List<String> row =
                Jdbc.firstRow(dataSource, "select value from qw_option where site_id = 1 and name = ?", name);
        undo.add(() -> {
            Jdbc.update(dataSource, "delete from qw_option where site_id = 1 and name = ?", name);
            if (row != null && !row.isEmpty()) {
                insertOption(name, row.get(0));
            }
        });
    }

    private void insertOption(String name, String json) {
        String value = TestDb.kind().equals("postgresql") ? "cast(? as json)" : "?";
        Jdbc.update(
                dataSource,
                "insert into qw_option (site_id, name, value, autoload) values (1, ?, " + value + ", true)",
                name,
                json);
    }
}
