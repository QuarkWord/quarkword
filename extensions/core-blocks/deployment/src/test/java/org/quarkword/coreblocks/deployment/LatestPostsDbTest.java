package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.Arc;
import io.quarkus.hibernate.orm.PersistenceUnit;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.persistence.Options;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.QuarkWordPrincipal;
import org.quarkword.security.SystemIdentity;

/**
 * {@code core/latest-posts} on both databases, on the list blocks' site (the cast WordPress 7.1.3's php runs used:
 * same titles, dates, authors, categories, sticky post and password), with what WordPress writes for the same blocks
 * (its php runs name the posts by title; the ids and addresses here are this site's).
 */
class LatestPostsDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            LatestPostsDbTest.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            LatestPostsLists.class,
            Jdbc.class);

    static final String UL = "<ul class=\"wp-block-latest-posts__list wp-block-latest-posts is-layout-flow"
            + " wp-block-latest-posts-is-layout-flow\">";

    /** Mike's content in the php runs: a block post of two paragraphs, the first of 83 words. */
    static final String BLOCK_POST = "<!-- wp:paragraph -->\n<p>Block para one" + words(80)
            + "</p>\n<!-- /wp:paragraph -->\n\n<!-- wp:paragraph -->\n<p>Second</p>\n<!-- /wp:paragraph -->";

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    Pipeline pipeline;

    @Inject
    LinkBuilder links;

    @Inject
    RenderChains chains;

    @Inject
    Options options;

    @Inject
    SiteScope sites;

    @Inject
    SystemIdentity system;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    @PersistenceUnit("quarkword")
    SessionFactory sessions;

    PostFixtures.ListSite site;

    private final List<Runnable> undo = new ArrayList<>();

    @BeforeEach
    void site() throws Exception {
        site = fixtures.listSite();
        option("date_format", "F j, Y");
    }

    @AfterEach
    void cleanUp() throws Exception {
        for (Runnable step : undo) {
            step.run();
        }
        undo.clear();
        fixtures.cleanUp();
    }

    @Test
    void defaults() {
        // php: the five newest published posts, the sticky one in its place, each a title link and a line feed
        assertThat(home(lp("{}")))
                .isEqualTo(UL + li("kilo", "Kilo") + li("classic", "Classic") + li("mike", "Mike")
                        + li("juliet", "(no title)") + li("india", "India") + "</ul>");
    }

    @Test
    void dateAuthorExcerpt() throws Exception {
        PostSnapshot zulu = blockPost("Zulu", "2026-12-04");
        PostSnapshot iota = fixtures.create(PostFixtures.post("Iota", "<p>Body.</p>")
                .excerpt("Hand <em>made</em> excerpt and more than five words")
                .author(site.alice().id())
                .dateGmt(Instant.parse("2026-12-05T10:00:00Z")));
        String html = home(lp("{\"postsToShow\":20,\"displayPostDate\":true,\"displayAuthor\":true,"
                + "\"displayPostContent\":true,\"excerptLength\":5}"));
        assertThat(html)
                .startsWith("<ul class=\"wp-block-latest-posts__list has-dates has-author wp-block-latest-posts"
                        + " is-layout-flow wp-block-latest-posts-is-layout-flow\"><li>" + title(iota, "Iota")
                        + "<div class=\"wp-block-latest-posts__post-author\">by alice</div>"
                        + "<time datetime=\"2026-12-05T10:00:00+00:00\" class=\"wp-block-latest-posts__post-date\">"
                        + "December 5, 2026</time>"
                        // php: a manual excerpt is neither cut nor escaped
                        + "<div class=\"wp-block-latest-posts__post-excerpt\">Hand <em>made</em> excerpt and more than"
                        + " five words</div>"
                        + "</li>\n<li>" + title(zulu, "Zulu"))
                .contains("<div class=\"wp-block-latest-posts__post-excerpt\">Block para one word1 word2&hellip;"
                                .replace("&hellip;", "… ")
                        + readMore(zulu, "Zulu") + "</div>")
                .contains(title(site.post("echo"), "Protected: Echo")
                        + "<div class=\"wp-block-latest-posts__post-author\">by alice</div>"
                        + "<time datetime=\"2025-03-15T10:00:00+00:00\" class=\"wp-block-latest-posts__post-date\">"
                        + "March 15, 2025</time>"
                        + "<div class=\"wp-block-latest-posts__post-excerpt\">This content is password protected."
                        + "</div></li>\n")
                .contains(title(site.post("charlie"), "Charlie")
                        + "<div class=\"wp-block-latest-posts__post-author\">by Carol Author</div>"
                        + "<time datetime=\"2025-02-10T10:00:00+00:00\" class=\"wp-block-latest-posts__post-date\">"
                        + "February 10, 2025</time>"
                        + "<div class=\"wp-block-latest-posts__post-excerpt\">Content of Charlie.</div></li>\n")
                .contains(title(site.post("bravo"), "Bravo")
                        + "<div class=\"wp-block-latest-posts__post-author\">by Bob Editor</div>")
                .contains(title(site.post("juliet"), "(no title)"))
                .endsWith(title(site.post("alpha"), "Alpha")
                        + "<div class=\"wp-block-latest-posts__post-author\">by alice</div>"
                        + "<time datetime=\"2025-01-05T10:00:00+00:00\" class=\"wp-block-latest-posts__post-date\">"
                        + "January 5, 2025</time><div class=\"wp-block-latest-posts__post-excerpt\">Content of Alpha."
                        + "</div></li>\n</ul>");
        assertThat(count(html, "<li>")).isEqualTo(13);
        // php: the date format's markup is printed as it is (a format stored raw, as WordPress's harness gave it)
        rawOption("date_format", "j \\<\\b\\>F");
        assertThat(home(lp("{\"postsToShow\":1,\"displayPostDate\":true}")))
                .contains("<time datetime=\"2026-12-05T10:00:00+00:00\" class=\"wp-block-latest-posts__post-date\">"
                        + "5 <b>December</time>");
    }

    @Test
    void excerptLengthAndReadMore() throws Exception {
        PostSnapshot zulu = blockPost("Zulu", "2026-12-04");
        String more = readMore(zulu, "Zulu");
        String all = "Block para one" + words(80);
        String allButLast = all;
        // php: the excerpt of the first item, by excerptLength (its block post the same as here)
        Map<String, String> excerpts = new LinkedHashMap<>();
        excerpts.put("0", "… " + more);
        excerpts.put("-1", allButLast + "… " + more);
        excerpts.put("-2", allButLast + "… " + more);
        excerpts.put("-3", "… " + more);
        excerpts.put("1", "Block… " + more);
        excerpts.put("\"3.7\"", "Block para one… " + more);
        excerpts.put("\"1e1\"", "Block para one word1 word2 word3 word4 word5 word6 word7… " + more);
        excerpts.put("\" 7\"", "Block para one word1 word2 word3 word4… " + more);
        excerpts.put("\"7 \"", "Block para one word1 word2 word3 word4… " + more);
        excerpts.put("2.5", "Block para… " + more);
        excerpts.put("-0", "… " + more);
        excerpts.put("\"-0\"", "… " + more);
        excerpts.put("1e300", "… " + more);
        excerpts.put("1e400", "… " + more);
        excerpts.put("1e19", "… " + more);
        excerpts.put("9223372036854775808", "… " + more);
        excerpts.put("-9223372036854775808", "… " + more);
        excerpts.put("-9223372036854775809", "… " + more);
        excerpts.put("true", "Block para one" + words(52) + "… " + more);
        excerpts.put("\"x\"", "Block para one" + words(52) + "… " + more);
        excerpts.put("100", all + " Second");
        excerpts.put("9223372036854775806", all + " Second");
        // php: the cast length (-2) is above the length (-2.5), and PHP's integer of "-1e300" above it: no link
        excerpts.put("-2.5", all + " [&hellip;]");
        excerpts.put("\"-1e300\"", " [&hellip;]");
        // WordPress stops the page for these (one more than its largest integer is a float): the default 55
        excerpts.put("9223372036854775807", "Block para one" + words(52) + "… " + more);
        excerpts.put("\"1e300\"", "Block para one" + words(52) + "… " + more);
        excerpts.forEach((length, excerpt) -> assertThat(home(
                        lp("{\"postsToShow\":1,\"displayPostContent\":true,\"orderBy\":\"title\",\"order\":\"desc\","
                                + "\"excerptLength\":" + length + "}")))
                .as(length)
                .isEqualTo(UL + "<li>" + title(zulu, "Zulu") + "<div class=\"wp-block-latest-posts__post-excerpt\">"
                        + excerpt + "</div></li>\n</ul>"));
        assertThat(allButLast).doesNotContain("Second");
    }

    @Test
    void onlyTheBlocksExcerptLengthApplies() throws Exception {
        // QuarkWord has no excerpt_length filter: the excerpt is cut by the block's excerptLength, as WordPress's is
        // without a theme filter (php; a theme filter at 999 returning 3 would make both three words)
        PostSnapshot zulu = blockPost("Zulu", "2026-12-04");
        String more = readMore(zulu, "Zulu");
        String ten = lp("{\"postsToShow\":1,\"displayPostContent\":true,\"excerptLength\":10,\"orderBy\":\"title\","
                + "\"order\":\"desc\"}");
        String two = lp("{\"postsToShow\":1,\"displayPostContent\":true,\"excerptLength\":2,\"orderBy\":\"title\","
                + "\"order\":\"desc\"}");
        assertThat(home(ten + two))
                .isEqualTo(UL + "<li>" + title(zulu, "Zulu") + "<div class=\"wp-block-latest-posts__post-excerpt\">"
                        + "Block para one word1 word2 word3 word4 word5 word6 word7… " + more + "</div></li>\n</ul>"
                        + UL + "<li>" + title(zulu, "Zulu") + "<div class=\"wp-block-latest-posts__post-excerpt\">"
                        + "Block para… " + more + "</div></li>\n</ul>");
    }

    @Test
    void fullPost() throws Exception {
        PostSnapshot zulu = blockPost("Zulu", "2026-12-04");
        PostSnapshot classic =
                post("Classic two", "First classic line\nsecond line\n\nNew para [gallery] tail", "2026-12-05");
        String full = "<div class=\"wp-block-latest-posts__post-full-content\">";
        assertThat(home(lp(
                        "{\"postsToShow\":2,\"displayPostContent\":true,\"displayPostContentRadio\":\"full_post\"}")))
                // php: no autop, the empty gallery removed; a block post keeps its rendered blocks
                .isEqualTo(UL + "<li>" + title(classic, "Classic two") + full
                        + "First classic line\nsecond line\n\nNew para  tail</div></li>\n"
                        + "<li>" + title(zulu, "Zulu") + full + "\n<p class=\"wp-block-paragraph\">Block para one"
                        + words(80) + "</p>\n\n\n\n<p class=\"wp-block-paragraph\">Second</p>\n</div></li>\n</ul>");
        assertThat(home(lp("{\"displayPostContent\":true,\"displayPostContentRadio\":\"full_post\","
                        + "\"orderBy\":\"title\",\"order\":\"asc\",\"selectedAuthor\":"
                        + site.alice().id().value()
                        + ",\"postsToShow\":20}")))
                .contains(title(site.post("echo"), "Protected: Echo") + full + "This content is password protected.");
        // php: entities and markup kept, ]]> escaped, shortcodes, texturize, smilies and content tags, a nested list
        option("use_smilies", "1");
        PostSnapshot filters = post(
                "Filters",
                "A &amp; B &lt;b&gt; <em>e</em> ]]> [caption]Cap[/caption] \"q\" -- x\n\n"
                        + lp(
                                "{\"postsToShow\":1,\"displayPostContent\":true,\"excerptLength\":2,\"categories\":[{\"id\":"
                                        + category("zeta") + "}]}")
                        + "\n\n<img src=\"http://wp.test/i.jpg\" width=\"5\" height=\"5\">",
                "2026-12-06");
        assertThat(home(lp(
                        "{\"postsToShow\":1,\"displayPostContent\":true,\"displayPostContentRadio\":\"full_post\"}")))
                .isEqualTo(UL + "<li>" + title(filters, "Filters") + full
                        + "A &amp; B &lt;b&gt; <em>e</em> ]]&gt; Cap &#8220;q&#8221; &#8212; x\n\n" + UL + "<li>"
                        + title(site.post("delta"), "Delta") + "<div class=\"wp-block-latest-posts__post-excerpt\">"
                        + "Content of… " + readMore(site.post("delta"), "Delta") + "</div></li>\n</ul>\n\n"
                        + "<img loading=\"lazy\" decoding=\"async\" src=\"http://wp.test/i.jpg\" width=\"5\""
                        + " height=\"5\"></div></li>\n</ul>");
    }

    @Test
    void recursionShowsItselfOnce() throws Exception {
        String block = lp("{\"postsToShow\":1,\"displayPostContent\":true,\"displayPostContentRadio\":\"full_post\"}");
        PostSnapshot rec = post("Rec", block, "2026-12-06");
        String full = "<div class=\"wp-block-latest-posts__post-full-content\">";
        // php: the post shows itself once; its own list shows it again with an empty content
        assertThat(home(block))
                .isEqualTo(UL + "<li>" + title(rec, "Rec") + full + UL + "<li>" + title(rec, "Rec") + full
                        + "</div></li>\n</ul></div></li>\n</ul>");
    }

    @Test
    void recursionThroughTwoPosts() throws Exception {
        String block = lp("{\"postsToShow\":2,\"displayPostContent\":true,\"displayPostContentRadio\":\"full_post\"}");
        PostSnapshot one = post("Rec1", block, "2026-12-06");
        PostSnapshot two = post("Rec2", block, "2026-12-05");
        String full = "<div class=\"wp-block-latest-posts__post-full-content\">";
        String emptyOne = "<li>" + title(one, "Rec1") + full + "</div></li>\n";
        String emptyTwo = "<li>" + title(two, "Rec2") + full + "</div></li>\n";
        // php: each post's content shows once along a render; a post already shown above is empty
        String expected = UL + "<li>" + title(one, "Rec1") + full + UL + emptyOne + "<li>" + title(two, "Rec2") + full
                + UL + emptyOne + emptyTwo + "</ul></div></li>\n</ul></div></li>\n" + "<li>" + title(two, "Rec2")
                + full + UL + "<li>" + title(one, "Rec1") + full + UL + emptyOne + emptyTwo + "</ul></div></li>\n"
                + emptyTwo + "</ul></div></li>\n</ul>";
        assertThat(home(block)).isEqualTo(expected);
    }

    @Test
    void categoriesAndAuthor() {
        String news = category("news");
        String europe = category("europe");
        // php: a category's own posts (Europe's Bravo is not News's), a text category, an author
        assertThat(LatestPostsLists.titles(home(lp("{\"categories\":[{\"id\":\"" + news + "\"}]}"))))
                .containsExactly("Alpha");
        assertThat(LatestPostsLists.titles(home(lp("{\"categories\":\"" + europe + "\"}"))))
                .containsExactly("Bravo");
        assertThat(LatestPostsLists.titles(
                        home(lp("{\"selectedAuthor\":\"" + site.carol().id().value() + "\"}"))))
                .containsExactly("Charlie");
        // php: absint of each id; ids that are all 0 find nothing; no id at all is no condition
        Map<String, List<String>> shapes = new LinkedHashMap<>();
        shapes.put("[{\"id\":\"" + news + "abc\"}]", List.of("Alpha"));
        shapes.put("[{\"id\":-" + news + "}]", List.of("Alpha"));
        shapes.put("[{\"id\":\"x\"}]", List.of());
        shapes.put("[{\"id\":null}]", List.of());
        shapes.put("\"x\"", List.of());
        shapes.put("\" \"", List.of());
        shapes.put("\"" + europe + "abc\"", List.of("Bravo"));
        shapes.put("[{\"id\":" + news + "},{\"id\":" + category("zeta") + "}]", List.of("Delta", "Alpha"));
        shapes.put("[{\"id\":" + category("empty") + "}]", List.of());
        List<String> every = List.of(
                "Kilo",
                "Classic",
                "Mike",
                "(no title)",
                "India",
                "Hotel",
                "Protected: Echo",
                "Delta",
                "Charlie",
                "Bravo",
                "Alpha");
        shapes.put("[{}]", every);
        shapes.put("[]", every);
        shapes.put("\"0\"", every);
        shapes.put("\"\"", every);
        shapes.put("[\"" + news + "\"]", every);
        shapes.put("{\"id\":" + news + "}", every);
        shapes.forEach((value, expected) -> assertThat(
                        LatestPostsLists.titles(home(lp("{\"postsToShow\":20,\"categories\":" + value + "}"))))
                .as(value)
                .containsExactlyElementsOf(expected));
        // php: an author's posts, or every other author's for a hyphen first
        assertThat(LatestPostsLists.titles(home(lp("{\"postsToShow\":20,\"selectedAuthor\":-"
                        + site.carol().id().value() + "}"))))
                .containsExactlyElementsOf(
                        every.stream().filter(t -> !t.equals("Charlie")).toList());
        assertThat(LatestPostsLists.titles(home(lp("{\"postsToShow\":20,\"selectedAuthor\":0}"))))
                .containsExactlyElementsOf(every);
    }

    @Test
    void limits() {
        // php: 0 takes the posts_per_page option (10); -1 and 1e9 every post; an injected order is dropped
        assertThat(LatestPostsLists.titles(home(lp("{\"postsToShow\":0}"))))
                .hasSize(10)
                .startsWith("Kilo")
                .endsWith("Bravo");
        assertThat(LatestPostsLists.titles(
                        home(lp("{\"postsToShow\":-1,\"orderBy\":\"post_title DESC, SLEEP(1)\",\"order\":\"x\"}"))))
                .containsExactly(
                        "Mike",
                        "Kilo",
                        "India",
                        "Hotel",
                        "Protected: Echo",
                        "Delta",
                        "Classic",
                        "Charlie",
                        "Bravo",
                        "Alpha",
                        "(no title)");
        assertThat(LatestPostsLists.titles(home(lp("{\"postsToShow\":1000000000}"))))
                .hasSize(11);
        // php: casts
        assertThat(LatestPostsLists.titles(home(lp("{\"postsToShow\":\"3.7\"}"))))
                .containsExactly("Kilo", "Classic", "Mike");
        assertThat(LatestPostsLists.titles(home(lp("{\"postsToShow\":\"-0\"}"))))
                .containsExactly("Kilo");
        assertThat(LatestPostsLists.titles(home(lp("{\"postsToShow\":-2}")))).containsExactly("Kilo", "Classic");
        // php: a query the database refuses (LIMIT 0, -1) leaves the list empty
        assertThat(home(lp("{\"postsToShow\":-1.5}"))).isEqualTo(UL + "</ul>");
        assertThat(home(lp("{\"postsToShow\":9223372036854775808}"))).isEqualTo(UL + "</ul>");
    }

    @Test
    void privateNeverListed() {
        // php: an administrator sees the published posts only: no private, draft or scheduled one
        String html =
                render(lp("{\"postsToShow\":20}"), Optional.of(site.alice().id()), 0);
        assertThat(LatestPostsLists.titles(html))
                .hasSize(11)
                .doesNotContain("Foxtrot", "Private: Foxtrot", "Golf", "Lima");
        assertThat(LatestPostsLists.titles(render(
                        lp("{\"postsToShow\":3}"), Optional.of(site.alice().id()), 0)))
                .containsExactly("Kilo", "Classic", "Mike");
        // the protected post's excerpt with its password given
        String unlocked = render(
                lp("{\"postsToShow\":20,\"displayPostContent\":true,\"orderBy\":\"title\",\"order\":\"asc\"}"),
                Optional.empty(),
                site.post("echo").id().value());
        assertThat(unlocked)
                .contains(title(site.post("echo"), "Protected: Echo")
                        + "<div class=\"wp-block-latest-posts__post-excerpt\">Content of Echo.</div>");
    }

    @Test
    void featuredImages() throws Exception {
        MediaSnapshot photo = fixtures.image(PostFixtures.MAIN, "photo.jpg", 2000, 1500, "Alt <x>");
        fixtures.thumbnail(site.post("alpha"), photo.post().id().value());
        fixtures.thumbnail(site.post("echo"), photo.post().id().value());
        String news = category("news");
        String img = "<img width=\"2000\" height=\"1500\" src=\"" + photo.url()
                + "\" class=\"attachment-full size-full wp-post-image\" alt=\"Alt\""
                + " style=\"max-width:100px;max-height:80px;\" decoding=\"async\" loading=\"lazy\" />";
        // php: the image in its div, aligned and linked with the title as its label; the alt's tags stripped
        assertThat(home(lp("{\"postsToShow\":2,\"displayFeaturedImage\":true,\"featuredImageAlign\":\"left\","
                        + "\"featuredImageSizeSlug\":\"full\",\"featuredImageSizeWidth\":100,"
                        + "\"featuredImageSizeHeight\":80,\"addLinkToFeaturedImage\":true,\"categories\":[{\"id\":"
                        + news + "}]}")))
                .isEqualTo(UL + "<li><div class=\"wp-block-latest-posts__featured-image alignleft\"><a href=\""
                        + link(site.post("alpha")) + "\" aria-label=\"Alpha\">" + img + "</a></div>"
                        + title(site.post("alpha"), "Alpha") + "</li>\n</ul>");
        // php: an alignment the type refuses and a width it refuses count as absent; style="" is still written
        assertThat(home(lp("{\"postsToShow\":1,\"displayFeaturedImage\":true,\"featuredImageSizeSlug\":\"full\","
                        + "\"featuredImageAlign\":\"bogus\",\"featuredImageSizeWidth\":\"1;color:red\",\"categories\":"
                        + "[{\"id\":" + news + "}]}")))
                .contains("<li><div class=\"wp-block-latest-posts__featured-image\">"
                        + img.replace("max-width:100px;max-height:80px;", "") + "</div>");
        // php: widths as PHP prints them
        Map<String, String> widths = new LinkedHashMap<>();
        widths.put("0", "max-width:0px;");
        widths.put("2.5", "max-width:2.5px;");
        widths.put("\" 7\"", "max-width: 7px;");
        widths.put("\"1e1\"", "max-width:1e1px;");
        widths.put("-5", "max-width:-5px;");
        widths.put("1e400", "max-width:INFpx;");
        widths.put("9223372036854775808", "max-width:9.2233720368548E+18px;");
        widths.forEach((width, style) -> assertThat(home(lp("{\"postsToShow\":1,\"displayFeaturedImage\":true,"
                        + "\"featuredImageSizeSlug\":\"full\",\"featuredImageSizeWidth\":" + width
                        + ",\"categories\":[{\"id\":" + news + "}]}")))
                .as(width)
                .contains(" style=\"" + style + "\""));
        // php: the protected post's image is shown, labelled with its prefixed title
        assertThat(home(lp("{\"postsToShow\":20,\"displayFeaturedImage\":true,\"addLinkToFeaturedImage\":true,"
                        + "\"featuredImageSizeSlug\":\"full\"}")))
                .contains("<li><div class=\"wp-block-latest-posts__featured-image\"><a href=\""
                        + link(site.post("echo")) + "\" aria-label=\"Protected: Echo\">"
                        + img.replace("max-width:100px;max-height:80px;", "") + "</a></div>"
                        + title(site.post("echo"), "Protected: Echo") + "</li>\n");
        // php: a thumbnail id naming no image still writes the div, with an empty link
        fixtures.thumbnail(site.post("kilo"), 99999);
        assertThat(home(lp("{\"postsToShow\":1,\"displayFeaturedImage\":true,\"addLinkToFeaturedImage\":true}")))
                .isEqualTo(UL + "<li><div class=\"wp-block-latest-posts__featured-image\"><a href=\""
                        + link(site.post("kilo")) + "\" aria-label=\"Kilo\"></a></div>"
                        + title(site.post("kilo"), "Kilo")
                        + "</li>\n</ul>");
    }

    @Test
    void gridAndClasses() {
        // php: the legacy grid columns, then a grid layout's columns and link colour
        assertThat(home(lp("{\"postsToShow\":1,\"postLayout\":\"grid\",\"columns\":3}")))
                .isEqualTo(
                        "<ul class=\"wp-block-latest-posts__list is-grid columns-3 wp-block-latest-posts is-layout-flow"
                                + " wp-block-latest-posts-is-layout-flow\">" + li("kilo", "Kilo") + "</ul>");
        assertThat(home(lp("{\"postsToShow\":1,\"layout\":{\"type\":\"grid\",\"columnCount\":2,"
                        + "\"minimumColumnWidth\":\"10rem\"},\"style\":{\"elements\":{\"link\":{\"color\":{\"text\":"
                        + "\"#f00\"}}}}}")))
                .startsWith("<ul class=\"wp-block-latest-posts__list is-grid columns-2 has-native-responsive-grid"
                        + " has-link-color wp-elements-1 wp-block-latest-posts is-layout-grid"
                        + " wp-container-core-latest-posts-is-layout-");
    }

    @Test
    void rawTitleAndName() {
        PostSnapshot kilo = site.post("kilo");
        raw(
                "update qw_post set title = ? where id = ?",
                "K <b>t</b> & <script>t</script>",
                kilo.id().value());
        raw(
                "update qw_user_profile set display_name = ? where id = ?",
                "<i>Al</i> & <script>a</script>",
                site.alice().id().value());
        // php: the title keeps its markup (texturized), the display name is printed raw, the read-more text escaped
        assertThat(home(lp(
                        "{\"postsToShow\":1,\"displayAuthor\":true,\"displayPostContent\":true,\"excerptLength\":1}")))
                .isEqualTo("<ul class=\"wp-block-latest-posts__list has-author wp-block-latest-posts is-layout-flow"
                        + " wp-block-latest-posts-is-layout-flow\"><li>"
                        + title(kilo, "K <b>t</b> &#038; <script>t</script>")
                        + "<div class=\"wp-block-latest-posts__post-author\">by <i>Al</i> & <script>a</script></div>"
                        + "<div class=\"wp-block-latest-posts__post-excerpt\">Content… "
                        + readMore(kilo, "K &lt;b&gt;t&lt;/b&gt; &#038; &lt;script&gt;t&lt;/script&gt;")
                        + "</div></li>\n</ul>");
        // php: a title of "0" and a blank one are (no title); a display name of "0" writes no author
        raw("update qw_post set title = ? where id = ?", "0", kilo.id().value());
        raw(
                "update qw_post set title = ? where id = ?",
                " ",
                site.post("classic").id().value());
        raw(
                "update qw_user_profile set display_name = ? where id = ?",
                "0",
                site.alice().id().value());
        assertThat(home(lp("{\"postsToShow\":2,\"displayAuthor\":true}")))
                .isEqualTo("<ul class=\"wp-block-latest-posts__list has-author wp-block-latest-posts is-layout-flow"
                        + " wp-block-latest-posts-is-layout-flow\">" + li("kilo", "(no title)")
                        + li("classic", "(no title)") + "</ul>");
    }

    @Test
    void inPassExcerpt() throws Exception {
        PostSnapshot zulu = blockPost("Zulu", "2026-12-04");
        String block = lp("{\"postsToShow\":2,\"displayPostContent\":true,\"excerptLength\":6,\"orderBy\":\"title\","
                + "\"order\":\"desc\",\"selectedAuthor\":" + site.alice().id().value() + "}");
        PostSnapshot outer = post(
                "Aaa outer", "<!-- wp:paragraph -->\n<p>outer</p>\n<!-- /wp:paragraph -->\n" + block, "2020-01-01");
        String standalone = home(block);
        // php: the list inside a block post's the_content equals the list on its own
        String inPass = CoreRenders.inRequest(scope -> {
                    queries.set(TestMainQueries.singular(outer));
                    return scope.withPost(Optional.of(outer.renderPost()), () -> chains.content(outer));
                })
                .html();
        assertThat(standalone)
                .isEqualTo(UL + "<li>" + title(zulu, "Zulu") + "<div class=\"wp-block-latest-posts__post-excerpt\">"
                        + "Block para one word1 word2 word3… " + readMore(zulu, "Zulu") + "</div></li>\n<li>"
                        + title(site.post("mike"), "Mike") + "<div class=\"wp-block-latest-posts__post-excerpt\">"
                        + "Content of Mike.</div></li>\n</ul>");
        assertThat(inPass).isEqualTo("\n<p class=\"wp-block-paragraph\">outer</p>\n\n" + standalone);
    }

    @Test
    void postDataAfterTheList() {
        // php: inside a custom loop item, after a nested loop resets the post data to the main query's post, a
        // latest-posts list (empty or not) sets the item's post up again, so post-content shows the item's content
        String query = "<!-- wp:query {\"queryId\":%d,\"query\":{\"perPage\":1,\"pages\":0,\"offset\":0,\"postType\":"
                + "\"post\",\"order\":\"%s\",\"orderBy\":\"%s\",\"author\":\"\",\"search\":\"\",\"exclude\":[],"
                + "\"sticky\":\"ignore\",\"inherit\":false}} --><div class=\"wp-block-query\"><!-- wp:post-template -->"
                + "%s<!-- /wp:post-template --></div><!-- /wp:query -->";
        String nested = String.format(query, 2, "desc", "title", "<!-- wp:post-title /-->");
        String inner = "<!-- wp:post-title /-->" + nested + "<!-- wp:post-content /-->"
                + lp("{\"categories\":[{\"id\":" + category("empty") + "}]}") + "<!-- wp:post-content /-->";
        String html = render(String.format(query, 1, "asc", "date", inner), Optional.empty(), 0);
        String content = "<div class=\"entry-content wp-block-post-content is-layout-flow"
                + " wp-block-post-content-is-layout-flow\">";
        assertThat(html)
                .contains(content + "<p>Content of Charlie.</p>\n</div>" + UL + "</ul>" + content
                        + "<p>Content of Alpha.</p>\n</div>");
    }

    @Test
    void statementsStayFlat() throws Exception {
        MediaSnapshot photo = fixtures.image(PostFixtures.MAIN, "flat.jpg", 20, 10, "Flat");
        for (String key : List.of("alpha", "bravo", "charlie", "delta", "hotel", "india", "kilo")) {
            fixtures.thumbnail(site.post(key), photo.post().id().value());
        }
        String shape = "\"displayAuthor\":true,\"displayPostDate\":true,\"displayPostContent\":true,"
                + "\"displayFeaturedImage\":true,\"addLinkToFeaturedImage\":true";
        home(lp("{\"postsToShow\":3," + shape + "}"));
        long three = statements(() -> home(lp("{\"postsToShow\":3," + shape + "}")));
        long eleven = statements(() -> home(lp("{\"postsToShow\":11," + shape + "}")));
        assertThat(eleven)
                .as("3 posts: %d statements; 11 posts: %d", three, eleven)
                .isEqualTo(three);
        assertThat(three).isBetween(1L, 40L);
    }

    // ---- helpers

    /** The identity a logged-in user's request has. */
    static QuarkusSecurityIdentity identity(UserId user) {
        String subject = "user-" + user.value();
        return QuarkusSecurityIdentity.builder()
                .setPrincipal(new QuarkusPrincipal(subject))
                .addAttribute(QuarkWordPrincipal.ATTRIBUTE, new QuarkWordPrincipal(user, subject))
                .build();
    }

    static String lp(String attributes) {
        return "<!-- wp:latest-posts " + attributes + " /-->";
    }

    /** {@code " word1 … wordN"}. */
    static String words(int n) {
        StringBuilder out = new StringBuilder();
        for (int i = 1; i <= n; i++) {
            out.append(" word").append(i);
        }
        return out.toString();
    }

    private PostSnapshot blockPost(String title, String day) throws Exception {
        return post(title, BLOCK_POST, day);
    }

    private PostSnapshot post(String title, String content, String day) throws Exception {
        return fixtures.create(
                PostFixtures.post(title, content).author(site.alice().id()).dateGmt(Instant.parse(day + "T10:00:00Z")));
    }

    private String category(String key) {
        return Long.toString(site.terms().get(key).id().value());
    }

    private String link(PostSnapshot post) {
        return CoreRenders.inRequest(scope -> links.post(post)).html();
    }

    private String title(PostSnapshot post, String title) {
        return "<a class=\"wp-block-latest-posts__post-title\" href=\"" + link(post) + "\">" + title + "</a>";
    }

    private String li(String key, String title) {
        return "<li>" + title(site.post(key), title) + "</li>\n";
    }

    private String readMore(PostSnapshot post, String text) {
        return "<a class=\"wp-block-latest-posts__read-more\" href=\"" + link(post) + "\" rel=\"noopener\">Read more"
                + "<span class=\"screen-reader-text\">: " + text + "</span></a>";
    }

    static int count(String text, String part) {
        int n = 0;
        for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + part.length())) {
            n++;
        }
        return n;
    }

    private void option(String name, String value) throws Exception {
        sites.call(PostFixtures.MAIN, () -> system.call(() -> options.set(name, TextNode.valueOf(value))));
    }

    /** Stores {@code value} as the option's text as it is, without the save filters. */
    private void rawOption(String name, String value) {
        String json = TestDb.kind().equals("postgresql") ? "cast(? as json)" : "?";
        Jdbc.update(dataSource, "delete from qw_option where site_id = 1 and name = ?", name);
        Jdbc.update(
                dataSource,
                "insert into qw_option (site_id, name, value, autoload) values (1, ?, " + json + ", true)",
                name,
                new com.fasterxml.jackson.databind.node.TextNode(value).toString());
        undo.add(() -> Jdbc.update(dataSource, "delete from qw_option where site_id = 1 and name = ?", name));
    }

    private void raw(String sql, Object... params) {
        assertThat(Jdbc.update(dataSource, sql, params)).isEqualTo(1);
    }

    private long statements(Supplier<String> work) {
        Statistics statistics = sessions.getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            long start = statistics.getPrepareStatementCount();
            work.get();
            return statistics.getPrepareStatementCount() - start;
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    /** The home page's first page: the sticky post first, as the main query lists it. */
    private MainQuery homeMain() {
        List<PostSnapshot> found = List.of(site.post("charlie"), site.post("kilo"));
        return new MainQuery(
                found,
                11,
                2,
                0,
                0,
                Set.of("is_home", "is_front_page"),
                Optional.empty(),
                Map.of(),
                found.stream().findFirst(),
                "/",
                Map.of());
    }

    /** {@code markup} on the home page, for a visitor. */
    private String home(String markup) {
        return render(markup, Optional.empty(), 0);
    }

    private String render(String markup, Optional<UserId> user, long given) {
        return CoreRenders.inRequest(scope -> {
                    user.ifPresent(id -> Arc.container()
                            .instance(CurrentIdentityAssociation.class)
                            .get()
                            .setIdentity(identity(id)));
                    MainQuery main = homeMain();
                    queries.set(main);
                    Optional<RenderPost> global = main.globalPost().map(PostSnapshot::renderPost);
                    return pipeline.doBlocks(markup, new RenderContext() {
                        @Override
                        public SiteId site() {
                            return PostFixtures.MAIN;
                        }

                        @Override
                        public Optional<RenderPost> post() {
                            return global;
                        }

                        @Override
                        public boolean passwordGiven(PostId id) {
                            return id.value() == given;
                        }
                    });
                })
                .html();
    }
}
