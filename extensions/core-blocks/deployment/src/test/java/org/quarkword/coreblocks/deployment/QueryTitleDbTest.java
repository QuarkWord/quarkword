package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.builder.BuildContext;
import io.quarkus.builder.BuildStep;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.Queried;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.core.PostId;
import org.quarkword.core.PostTypeDefinition;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
import org.quarkword.core.TaxonomyDefinition;
import org.quarkword.core.TermId;
import org.quarkword.core.deployment.spi.PostTypeBuildItem;
import org.quarkword.core.deployment.spi.TaxonomyBuildItem;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.UserProfile;
import org.quarkword.taxonomy.TermSnapshot;

/**
 * {@code core/query-title} on both databases, on the list blocks' site, with what WordPress 7.1.3 writes for the same
 * blocks and request kinds. The main queries are set as the front end sets them for each request; the render parity
 * family checks the front end's own.
 */
class QueryTitleDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
                    QueryTitleDbTest.class,
                    CoreRenders.class,
                    TestMainQueries.class,
                    PostFixtures.class,
                    PostFixtures.Provisioner.class,
                    Jdbc.class,
                    Bounded.class)
            .addBuildChainCustomizer(chain -> chain.addBuildStep(new BuildStep() {
                        @Override
                        public void execute(BuildContext context) {
                            context.produce(new TaxonomyBuildItem(TaxonomyDefinition.builder("genre", List.of("post"))
                                    .hierarchical(true)
                                    .labels(Map.of("name", "Genres", "singular_name", "Genre <b>g</b>"))
                                    .build()));
                            context.produce(new TaxonomyBuildItem(TaxonomyDefinition.builder("mood", List.of("post"))
                                    .build()));
                            context.produce(new TaxonomyBuildItem(TaxonomyDefinition.builder("shape", List.of("post"))
                                    .hierarchical(true)
                                    .build()));
                            // not public, but publicly queryable
                            context.produce(new TaxonomyBuildItem(TaxonomyDefinition.builder("inner", List.of("post"))
                                    .publicly(false)
                                    .publiclyQueryable(true)
                                    .build()));
                        }
                    })
                    .produces(TaxonomyBuildItem.class)
                    .build())
            .addBuildChainCustomizer(chain -> chain.addBuildStep(new BuildStep() {
                        @Override
                        public void execute(BuildContext context) {
                            context.produce(new PostTypeBuildItem(PostTypeDefinition.builder("book")
                                    .publicly(true)
                                    .hasArchive(true)
                                    .labels(Map.of(
                                            "name", "Books", "singular_name", "Book", "archives", "Book Archives"))
                                    .build()));
                            context.produce(new PostTypeBuildItem(PostTypeDefinition.builder("plain")
                                    .publicly(true)
                                    .hasArchive(true)
                                    .build()));
                        }
                    })
                    .produces(PostTypeBuildItem.class)
                    .build());

    /** Each kind of title, each after a label that keeps an empty one visible. */
    static final String MATRIX = "[a]" + title("{\"type\":\"archive\"}")
            + "[an]" + title("{\"type\":\"archive\",\"showPrefix\":false}")
            + "[s]" + title("{\"type\":\"search\"}")
            + "[sn]" + title("{\"type\":\"search\",\"showSearchTerm\":false}")
            + "[p]" + title("{\"type\":\"post-type\"}")
            + "[pn]" + title("{\"type\":\"post-type\",\"showPrefix\":false}")
            + "[none]" + title("")
            + "[bogus]" + title("{\"type\":\"bogus\"}")
            + "[empty]" + title("{\"type\":\"\"}")
            + "[Arch]" + title("{\"type\":\"Archive\"}");

    static final String ARCHIVE = title("{\"type\":\"archive\"}");

    static final String DIV = "<div class=\"wp-block-query is-layout-flow wp-block-query-is-layout-flow\">";

    static String title(String attributes) {
        return "<!-- wp:query-title " + (attributes.isEmpty() ? "" : attributes + " ") + "/-->";
    }

    /** A custom Query of {@code perPage} posts of {@code postType} around {@code inner}. */
    static String query(String postType, int perPage, String inner) {
        return "<!-- wp:query {\"queryId\":1,\"query\":{\"perPage\":" + perPage + ",\"pages\":0,\"offset\":0,"
                + "\"postType\":" + postType + ",\"order\":\"desc\",\"orderBy\":\"date\",\"author\":\"\","
                + "\"search\":\"\",\"exclude\":[],\"sticky\":\"ignore\",\"inherit\":false}} -->"
                + "<div class=\"wp-block-query\">" + inner + "</div><!-- /wp:query -->";
    }

    static String template(String inner) {
        return "<!-- wp:post-template -->" + inner + "<!-- /wp:post-template -->";
    }

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    Pipeline pipeline;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    PostFixtures.ListSite site;

    @BeforeEach
    void site() throws Exception {
        site = fixtures.listSite();
    }

    @AfterEach
    void cleanUp() throws Exception {
        fixtures.cleanUp();
    }

    @Test
    void titlesOfEachRequestKind() {
        // the home: the post type titles only; a type WordPress does not know writes an empty heading
        assertThat(render(main(Set.of("is_home", "is_front_page"), null, Map.of(), "kilo"), MATRIX))
                .isEqualTo(
                        "[a][an][s][sn][p]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Post&#8221;</h1>[pn]<h1 class=\"wp-block-query-title\">Post</h1>[none][bogus]<h1 class=\"wp-block-query-title\"></h1>[empty][Arch]<h1 class=\"wp-block-query-title\"></h1>");
        assertThat(render(category("news"), MATRIX))
                .isEqualTo(
                        "[a]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[an]<h1 class=\"wp-block-query-title\">News</h1>[s][sn][p]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Post&#8221;</h1>[pn]<h1 class=\"wp-block-query-title\">Post</h1>[none][bogus]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[empty][Arch]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>");
        // an empty category is still an archive; it has no global post, so no post type title
        assertThat(render(main(Set.of("is_archive", "is_category"), term("empty", "category"), Map.of(), null), MATRIX))
                .isEqualTo(
                        "[a]<h1 class=\"wp-block-query-title\">Category: <span>Empty Cat</span></h1>[an]<h1 class=\"wp-block-query-title\">Empty Cat</h1>[s][sn][p][pn][none][bogus]<h1 class=\"wp-block-query-title\">Category: <span>Empty Cat</span></h1>[empty][Arch]<h1 class=\"wp-block-query-title\">Category: <span>Empty Cat</span></h1>");
        assertThat(render(main(Set.of("is_archive", "is_tag"), term("cars", "post_tag"), Map.of(), "charlie"), MATRIX))
                .isEqualTo(
                        "[a]<h1 class=\"wp-block-query-title\">Tag: <span>Cars</span></h1>[an]<h1 class=\"wp-block-query-title\">Cars</h1>[s][sn][p]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Post&#8221;</h1>[pn]<h1 class=\"wp-block-query-title\">Post</h1>[none][bogus]<h1 class=\"wp-block-query-title\">Tag: <span>Cars</span></h1>[empty][Arch]<h1 class=\"wp-block-query-title\">Tag: <span>Cars</span></h1>");
        assertThat(render(author("carol", "charlie"), MATRIX))
                .isEqualTo(
                        "[a]<h1 class=\"wp-block-query-title\">Author: <span>Carol Author</span></h1>[an]<h1 class=\"wp-block-query-title\">Carol Author</h1>[s][sn][p]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Post&#8221;</h1>[pn]<h1 class=\"wp-block-query-title\">Post</h1>[none][bogus]<h1 class=\"wp-block-query-title\">Author: <span>Carol Author</span></h1>[empty][Arch]<h1 class=\"wp-block-query-title\">Author: <span>Carol Author</span></h1>");
        // a subscriber without posts: the user is queried, and there is no global post
        assertThat(render(author("bob", null), MATRIX))
                .isEqualTo(
                        "[a]<h1 class=\"wp-block-query-title\">Author: <span>Reader</span></h1>[an]<h1 class=\"wp-block-query-title\">Reader</h1>[s][sn][p][pn][none][bogus]<h1 class=\"wp-block-query-title\">Author: <span>Reader</span></h1>[empty][Arch]<h1 class=\"wp-block-query-title\">Author: <span>Reader</span></h1>"
                                .replace("Reader", "Bob Editor"));
        // dates come from the global post
        assertThat(render(date("is_year", "classic"), MATRIX))
                .isEqualTo(
                        "[a]<h1 class=\"wp-block-query-title\">Year: <span>2025</span></h1>[an]<h1 class=\"wp-block-query-title\">2025</h1>[s][sn][p]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Post&#8221;</h1>[pn]<h1 class=\"wp-block-query-title\">Post</h1>[none][bogus]<h1 class=\"wp-block-query-title\">Year: <span>2025</span></h1>[empty][Arch]<h1 class=\"wp-block-query-title\">Year: <span>2025</span></h1>");
        assertThat(render(date("is_month", "bravo"), MATRIX))
                .isEqualTo(
                        "[a]<h1 class=\"wp-block-query-title\">Month: <span>January 2025</span></h1>[an]<h1 class=\"wp-block-query-title\">January 2025</h1>[s][sn][p]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Post&#8221;</h1>[pn]<h1 class=\"wp-block-query-title\">Post</h1>[none][bogus]<h1 class=\"wp-block-query-title\">Month: <span>January 2025</span></h1>[empty][Arch]<h1 class=\"wp-block-query-title\">Month: <span>January 2025</span></h1>");
        assertThat(render(date("is_day", "alpha"), MATRIX))
                .isEqualTo(
                        "[a]<h1 class=\"wp-block-query-title\">Day: <span>January 5, 2025</span></h1>[an]<h1 class=\"wp-block-query-title\">January 5, 2025</h1>[s][sn][p]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Post&#8221;</h1>[pn]<h1 class=\"wp-block-query-title\">Post</h1>[none][bogus]<h1 class=\"wp-block-query-title\">Day: <span>January 5, 2025</span></h1>[empty][Arch]<h1 class=\"wp-block-query-title\">Day: <span>January 5, 2025</span></h1>");
        assertThat(render(date("is_time", "alpha"), MATRIX))
                .isEqualTo(
                        "[a]<h1 class=\"wp-block-query-title\">Archives</h1>[an]<h1 class=\"wp-block-query-title\">Archives</h1>[s][sn][p]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Post&#8221;</h1>[pn]<h1 class=\"wp-block-query-title\">Post</h1>[none][bogus]<h1 class=\"wp-block-query-title\">Archives</h1>[empty][Arch]<h1 class=\"wp-block-query-title\">Archives</h1>");
        // a search inside a category: the search title wins over the archive title
        assertThat(render(
                        main(
                                Set.of("is_archive", "is_category", "is_search"),
                                term("news", "category"),
                                Map.of("s", "News"),
                                null),
                        MATRIX))
                .isEqualTo(
                        "[a]<h1 class=\"wp-block-query-title\">Search results for: &#8220;News&#8221;</h1>[an]<h1 class=\"wp-block-query-title\">Search results for: &#8220;News&#8221;</h1>[s]<h1 class=\"wp-block-query-title\">Search results for: &#8220;News&#8221;</h1>[sn]<h1 class=\"wp-block-query-title\">Search results</h1>[p][pn][none][bogus]<h1 class=\"wp-block-query-title\">Search results for: &#8220;News&#8221;</h1>[empty][Arch]<h1 class=\"wp-block-query-title\">Search results for: &#8220;News&#8221;</h1>");
        assertThat(render(search("<script>x\"&"), MATRIX))
                .isEqualTo(
                        "[a][an][s]<h1 class=\"wp-block-query-title\">Search results for: &#8220;&lt;script&gt;x&quot;&amp;&#8221;</h1>[sn]<h1 class=\"wp-block-query-title\">Search results</h1>[p][pn][none][bogus]<h1 class=\"wp-block-query-title\">Search results for: &#8220;&lt;script&gt;x&quot;&amp;&#8221;</h1>[empty][Arch]<h1 class=\"wp-block-query-title\">Search results for: &#8220;&lt;script&gt;x&quot;&amp;&#8221;</h1>");
        // a single post, a page, a request that found nothing
        assertThat(render(main(Set.of("is_single", "is_singular"), null, Map.of(), "alpha"), MATRIX))
                .isEqualTo(
                        "[a][an][s][sn][p]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Post&#8221;</h1>[pn]<h1 class=\"wp-block-query-title\">Post</h1>[none][bogus]<h1 class=\"wp-block-query-title\"></h1>[empty][Arch]<h1 class=\"wp-block-query-title\"></h1>");
        assertThat(render(main(Set.of("is_page", "is_singular"), null, Map.of(), "parent"), MATRIX))
                .isEqualTo(
                        "[a][an][s][sn][p]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Page&#8221;</h1>[pn]<h1 class=\"wp-block-query-title\">Page</h1>[none][bogus]<h1 class=\"wp-block-query-title\"></h1>[empty][Arch]<h1 class=\"wp-block-query-title\"></h1>");
        assertThat(render(main(Set.of("is_404"), null, Map.of(), null), MATRIX))
                .isEqualTo(
                        "[a][an][s][sn][p][pn][none][bogus]<h1 class=\"wp-block-query-title\"></h1>[empty][Arch]<h1 class=\"wp-block-query-title\"></h1>");
    }

    @Test
    void postFormatsAndTypes() throws Exception {
        long aside = Long.parseLong(Jdbc.firstRow(
                        dataSource,
                        "select id from qw_term where site_id = 1 and taxonomy = 'post_format'"
                                + " and slug = 'post-format-aside'")
                .get(0));
        assertThat(render(
                        main(
                                Set.of("is_archive", "is_tax"),
                                new Queried.Term(TermId.of(aside), "post_format"),
                                Map.of(),
                                "delta"),
                        MATRIX))
                .isEqualTo(
                        "[a]<h1 class=\"wp-block-query-title\">Asides</h1>[an]<h1 class=\"wp-block-query-title\">Asides</h1>[s][sn][p]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Post&#8221;</h1>[pn]<h1 class=\"wp-block-query-title\">Post</h1>[none][bogus]<h1 class=\"wp-block-query-title\">Asides</h1>[empty][Arch]<h1 class=\"wp-block-query-title\">Asides</h1>");
        Map<String, String> formats = new LinkedHashMap<>();
        formats.put("gallery", "Galleries");
        formats.put("link", "Links");
        formats.put("image", "Images");
        formats.put("quote", "Quotes");
        formats.put("status", "Statuses");
        formats.put("video", "Videos");
        formats.put("audio", "Audio");
        formats.put("chat", "Chats");
        for (Map.Entry<String, String> format : formats.entrySet()) {
            fixtures.format(site.post("bravo"), format.getKey());
            long id = Long.parseLong(Jdbc.firstRow(
                            dataSource,
                            "select id from qw_term where site_id = 1 and taxonomy = 'post_format' and slug = ?",
                            "post-format-" + format.getKey())
                    .get(0));
            assertThat(render(
                            main(
                                    Set.of("is_archive", "is_tax"),
                                    new Queried.Term(TermId.of(id), "post_format"),
                                    Map.of(),
                                    "bravo"),
                            "[a]" + ARCHIVE + "[an]" + title("{\"type\":\"archive\",\"showPrefix\":false}")))
                    .as(format.getKey())
                    .isEqualTo("[a]<h1 class=\"wp-block-query-title\">" + format.getValue() + "</h1>[an]"
                            + "<h1 class=\"wp-block-query-title\">" + format.getValue() + "</h1>");
        }
        // a post type archive: the type's name label; its posts give the post type title
        PostSnapshot book = fixtures.create(PostFixtures.post("B1", "<p>B1</p>")
                .type("book")
                .dateGmt(java.time.Instant.parse("2025-02-02T10:00:00Z")));
        assertThat(render(postTypeArchive("book", book), MATRIX))
                .isEqualTo(
                        "[a]<h1 class=\"wp-block-query-title\">Archives: <span>Books</span></h1>[an]<h1 class=\"wp-block-query-title\">Books</h1>[s][sn][p]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Book&#8221;</h1>[pn]<h1 class=\"wp-block-query-title\">Book</h1>[none][bogus]<h1 class=\"wp-block-query-title\">Archives: <span>Books</span></h1>[empty][Arch]<h1 class=\"wp-block-query-title\">Archives: <span>Books</span></h1>");
        PostSnapshot plain =
                fixtures.create(PostFixtures.post("P1", "<p>P1</p>").type("plain"));
        assertThat(render(postTypeArchive("plain", plain), MATRIX))
                .isEqualTo(
                        "[a]<h1 class=\"wp-block-query-title\">Archives: <span>Posts</span></h1>[an]<h1 class=\"wp-block-query-title\">Posts</h1>[s][sn][p]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Post&#8221;</h1>[pn]<h1 class=\"wp-block-query-title\">Post</h1>[none][bogus]<h1 class=\"wp-block-query-title\">Archives: <span>Posts</span></h1>[empty][Arch]<h1 class=\"wp-block-query-title\">Archives: <span>Posts</span></h1>");
        // a date inside a post type archive is a date archive
        assertThat(render(
                        mainOf(
                                Set.of("is_archive", "is_post_type_archive", "is_date", "is_year"),
                                new Queried.PostType("book"),
                                Map.of("post_type", "book"),
                                book),
                        "[a]" + ARCHIVE))
                .isEqualTo("[a]<h1 class=\"wp-block-query-title\">Year: <span>2025</span></h1>");
        // the Query's post type, whatever the request; a type that is not registered, or not text, names none
        assertThat(render(
                        main(Set.of("is_home", "is_front_page"), null, Map.of(), "kilo"), query("\"book\"", 3, MATRIX)))
                .isEqualTo(
                        "<div class=\"wp-block-query is-layout-flow wp-block-query-is-layout-flow\">[a][an][s][sn][p]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Book&#8221;</h1>[pn]<h1 class=\"wp-block-query-title\">Book</h1>[none][bogus]<h1 class=\"wp-block-query-title\"></h1>[empty][Arch]<h1 class=\"wp-block-query-title\"></h1></div>");
        Map<String, String> types = new LinkedHashMap<>();
        types.put(
                "\"page\"",
                "<div class=\"wp-block-query is-layout-flow wp-block-query-is-layout-flow\">[a]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[an]<h1 class=\"wp-block-query-title\">News</h1>[s][sn][p]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Page&#8221;</h1>[pn]<h1 class=\"wp-block-query-title\">Page</h1>[none][bogus]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[empty][Arch]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1></div>");
        types.put(
                "\"post\"",
                "<div class=\"wp-block-query is-layout-flow wp-block-query-is-layout-flow\">[a]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[an]<h1 class=\"wp-block-query-title\">News</h1>[s][sn][p]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Post&#8221;</h1>[pn]<h1 class=\"wp-block-query-title\">Post</h1>[none][bogus]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[empty][Arch]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1></div>");
        types.put(
                "\"\"",
                "<div class=\"wp-block-query is-layout-flow wp-block-query-is-layout-flow\">[a]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[an]<h1 class=\"wp-block-query-title\">News</h1>[s][sn][p][pn][none][bogus]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[empty][Arch]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1></div>");
        types.put(
                "\"nope\"",
                "<div class=\"wp-block-query is-layout-flow wp-block-query-is-layout-flow\">[a]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[an]<h1 class=\"wp-block-query-title\">News</h1>[s][sn][p][pn][none][bogus]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[empty][Arch]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1></div>");
        types.put(
                "[\"page\"]",
                "<div class=\"wp-block-query is-layout-flow wp-block-query-is-layout-flow\">[a]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[an]<h1 class=\"wp-block-query-title\">News</h1>[s][sn][p][pn][none][bogus]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[empty][Arch]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1></div>");
        types.put(
                "5",
                "<div class=\"wp-block-query is-layout-flow wp-block-query-is-layout-flow\">[a]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[an]<h1 class=\"wp-block-query-title\">News</h1>[s][sn][p][pn][none][bogus]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[empty][Arch]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1></div>");
        types.put(
                "null",
                "<div class=\"wp-block-query is-layout-flow wp-block-query-is-layout-flow\">[a]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[an]<h1 class=\"wp-block-query-title\">News</h1>[s][sn][p]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Post&#8221;</h1>[pn]<h1 class=\"wp-block-query-title\">Post</h1>[none][bogus]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[empty][Arch]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1></div>");
        types.put(
                "\"wp_block\"",
                "<div class=\"wp-block-query is-layout-flow wp-block-query-is-layout-flow\">[a]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[an]<h1 class=\"wp-block-query-title\">News</h1>[s][sn][p]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Pattern&#8221;</h1>[pn]<h1 class=\"wp-block-query-title\">Pattern</h1>[none][bogus]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[empty][Arch]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1></div>");
        types.put(
                "\"attachment\"",
                "<div class=\"wp-block-query is-layout-flow wp-block-query-is-layout-flow\">[a]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[an]<h1 class=\"wp-block-query-title\">News</h1>[s][sn][p]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Media&#8221;</h1>[pn]<h1 class=\"wp-block-query-title\">Media</h1>[none][bogus]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[empty][Arch]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1></div>");
        types.put(
                "\"wp_navigation\"",
                "<div class=\"wp-block-query is-layout-flow wp-block-query-is-layout-flow\">[a]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[an]<h1 class=\"wp-block-query-title\">News</h1>[s][sn][p]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Navigation Menu&#8221;</h1>[pn]<h1 class=\"wp-block-query-title\">Navigation Menu</h1>[none][bogus]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[empty][Arch]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1></div>");
        types.put(
                "true",
                "<div class=\"wp-block-query is-layout-flow wp-block-query-is-layout-flow\">[a]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[an]<h1 class=\"wp-block-query-title\">News</h1>[s][sn][p][pn][none][bogus]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[empty][Arch]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1></div>");
        types.put(
                "{\"a\":\"page\"}",
                "<div class=\"wp-block-query is-layout-flow wp-block-query-is-layout-flow\">[a]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[an]<h1 class=\"wp-block-query-title\">News</h1>[s][sn][p][pn][none][bogus]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[empty][Arch]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1></div>");
        for (Map.Entry<String, String> type : types.entrySet()) {
            assertThat(render(
                            category("news"),
                            "<!-- wp:query {\"queryId\":1,\"query\":{\"perPage\":3,\"postType\":" + type.getKey()
                                    + ",\"inherit\":false}} --><div class=\"wp-block-query\">" + MATRIX
                                    + "</div><!-- /wp:query -->"))
                    .as(type.getKey())
                    .isEqualTo(type.getValue());
        }
        assertThat(render(
                        main(Set.of("is_home", "is_front_page"), null, Map.of(), "kilo"),
                        "<!-- wp:query {\"queryId\":1,\"query\":\"page\"} --><div class=\"wp-block-query\">" + MATRIX
                                + "</div><!-- /wp:query -->"))
                .isEqualTo(
                        "<div class=\"wp-block-query is-layout-flow wp-block-query-is-layout-flow\">[a][an][s][sn][p]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Post&#8221;</h1>[pn]<h1 class=\"wp-block-query-title\">Post</h1>[none][bogus]<h1 class=\"wp-block-query-title\"></h1>[empty][Arch]<h1 class=\"wp-block-query-title\"></h1></div>");
    }

    @Test
    void customTaxonomies() throws Exception {
        TermSnapshot rock = fixtures.term("genre", "Rock", 0);
        TermSnapshot indie = fixtures.term("genre", "Indie", rock.id().value());
        TermSnapshot happy = fixtures.term("mood", "Happy", 0);
        TermSnapshot round = fixtures.term("shape", "Round", 0);
        TermSnapshot deep = fixtures.term("inner", "Deep", 0);
        // the taxonomy's singular name, as registered, is the prefix; flat and hierarchical defaults
        assertThat(render(taxonomy(rock), MATRIX))
                .isEqualTo(
                        "[a]<h1 class=\"wp-block-query-title\">Genre <b>g</b>: <span>Rock</span></h1>[an]<h1 class=\"wp-block-query-title\">Rock</h1>[s][sn][p]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Post&#8221;</h1>[pn]<h1 class=\"wp-block-query-title\">Post</h1>[none][bogus]<h1 class=\"wp-block-query-title\">Genre <b>g</b>: <span>Rock</span></h1>[empty][Arch]<h1 class=\"wp-block-query-title\">Genre <b>g</b>: <span>Rock</span></h1>");
        assertThat(render(taxonomy(indie), MATRIX))
                .isEqualTo(
                        "[a]<h1 class=\"wp-block-query-title\">Genre <b>g</b>: <span>Indie</span></h1>[an]<h1 class=\"wp-block-query-title\">Indie</h1>[s][sn][p]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Post&#8221;</h1>[pn]<h1 class=\"wp-block-query-title\">Post</h1>[none][bogus]<h1 class=\"wp-block-query-title\">Genre <b>g</b>: <span>Indie</span></h1>[empty][Arch]<h1 class=\"wp-block-query-title\">Genre <b>g</b>: <span>Indie</span></h1>");
        assertThat(render(taxonomy(happy), MATRIX))
                .isEqualTo(
                        "[a]<h1 class=\"wp-block-query-title\">Tag: <span>Happy</span></h1>[an]<h1 class=\"wp-block-query-title\">Happy</h1>[s][sn][p]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Post&#8221;</h1>[pn]<h1 class=\"wp-block-query-title\">Post</h1>[none][bogus]<h1 class=\"wp-block-query-title\">Tag: <span>Happy</span></h1>[empty][Arch]<h1 class=\"wp-block-query-title\">Tag: <span>Happy</span></h1>");
        assertThat(render(taxonomy(round), MATRIX))
                .isEqualTo(
                        "[a]<h1 class=\"wp-block-query-title\">Category: <span>Round</span></h1>[an]<h1 class=\"wp-block-query-title\">Round</h1>[s][sn][p]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Post&#8221;</h1>[pn]<h1 class=\"wp-block-query-title\">Post</h1>[none][bogus]<h1 class=\"wp-block-query-title\">Category: <span>Round</span></h1>[empty][Arch]<h1 class=\"wp-block-query-title\">Category: <span>Round</span></h1>");
        assertThat(render(taxonomy(deep), MATRIX))
                .isEqualTo(
                        "[a]<h1 class=\"wp-block-query-title\">Tag: <span>Deep</span></h1>[an]<h1 class=\"wp-block-query-title\">Deep</h1>[s][sn][p]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Post&#8221;</h1>[pn]<h1 class=\"wp-block-query-title\">Post</h1>[none][bogus]<h1 class=\"wp-block-query-title\">Tag: <span>Deep</span></h1>[empty][Arch]<h1 class=\"wp-block-query-title\">Tag: <span>Deep</span></h1>");
        // a raw name, as only a direct write stores it, is printed as stored: no filter runs on it
        Jdbc.update(
                dataSource,
                "update qw_term set name = ? where id = ?",
                "R <b>b</b> & \"q\"",
                rock.id().value());
        assertThat(render(taxonomy(rock), MATRIX))
                .isEqualTo(
                        "[a]<h1 class=\"wp-block-query-title\">Genre <b>g</b>: <span>R <b>b</b> & \"q\"</span></h1>[an]<h1 class=\"wp-block-query-title\">R <b>b</b> & \"q\"</h1>[s][sn][p]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Post&#8221;</h1>[pn]<h1 class=\"wp-block-query-title\">Post</h1>[none][bogus]<h1 class=\"wp-block-query-title\">Genre <b>g</b>: <span>R <b>b</b> & \"q\"</span></h1>[empty][Arch]<h1 class=\"wp-block-query-title\">Genre <b>g</b>: <span>R <b>b</b> & \"q\"</span></h1>");
        Jdbc.update(
                dataSource,
                "update qw_term set name = '0' where id = ?",
                round.id().value());
        assertThat(render(taxonomy(round), ARCHIVE))
                .isEqualTo("<h1 class=\"wp-block-query-title\">Category: <span></span></h1>");
    }

    @Test
    void rawStoredNames() throws Exception {
        // categories and tags go through the single term title filters: texturized, then tags stripped
        Jdbc.update(
                dataSource,
                "update qw_term set name = ? where id = ?",
                "Z <b>bold</b> & <script>x</script> \"q\" it's -- ...",
                site.terms().get("zeta").id().value());
        assertThat(render(category("zeta"), MATRIX))
                .isEqualTo(
                        "[a]<h1 class=\"wp-block-query-title\">Category: <span>Z bold &#038; x &#8220;q&#8221; it&#8217;s &#8212; &#8230;</span></h1>[an]<h1 class=\"wp-block-query-title\">Z bold &#038; x &#8220;q&#8221; it&#8217;s &#8212; &#8230;</h1>[s][sn][p]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Post&#8221;</h1>[pn]<h1 class=\"wp-block-query-title\">Post</h1>[none][bogus]<h1 class=\"wp-block-query-title\">Category: <span>Z bold &#038; x &#8220;q&#8221; it&#8217;s &#8212; &#8230;</span></h1>[empty][Arch]<h1 class=\"wp-block-query-title\">Category: <span>Z bold &#038; x &#8220;q&#8221; it&#8217;s &#8212; &#8230;</span></h1>");
        // php: the texturize is the content's, so a registered shortcode's tag keeps its quotes
        Jdbc.update(
                dataSource,
                "update qw_term set name = ? where id = ?",
                "[gallery ids=\"1\"] \"Q\" & <b>x</b>",
                site.terms().get("zeta").id().value());
        assertThat(render(category("zeta"), ARCHIVE))
                .isEqualTo(
                        "<h1 class=\"wp-block-query-title\">Category: <span>[gallery ids=\"1\"] &#8220;Q&#8221; &#038; x"
                                + "</span></h1>");
        Jdbc.update(
                dataSource,
                "update qw_term set name = ? where id = ?",
                "<i>C</i> &amp; \"D\"",
                site.terms().get("cars").id().value());
        assertThat(render(main(Set.of("is_archive", "is_tag"), term("cars", "post_tag"), Map.of(), "charlie"), MATRIX))
                .isEqualTo(
                        "[a]<h1 class=\"wp-block-query-title\">Tag: <span>C &amp; &#8220;D&#8221;</span></h1>[an]<h1 class=\"wp-block-query-title\">C &amp; &#8220;D&#8221;</h1>[s][sn][p]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Post&#8221;</h1>[pn]<h1 class=\"wp-block-query-title\">Post</h1>[none][bogus]<h1 class=\"wp-block-query-title\">Tag: <span>C &amp; &#8220;D&#8221;</span></h1>[empty][Arch]<h1 class=\"wp-block-query-title\">Tag: <span>C &amp; &#8220;D&#8221;</span></h1>");
        // the author's display name is printed as stored
        Jdbc.update(
                dataSource,
                "update qw_user_profile set display_name = ? where id = ?",
                "<b>C</b> & \"q\" it's",
                site.carol().id().value());
        assertThat(render(author("carol", "charlie"), MATRIX))
                .isEqualTo(
                        "[a]<h1 class=\"wp-block-query-title\">Author: <span><b>C</b> & \"q\" it's</span></h1>[an]<h1 class=\"wp-block-query-title\"><b>C</b> & \"q\" it's</h1>[s][sn][p]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Post&#8221;</h1>[pn]<h1 class=\"wp-block-query-title\">Post</h1>[none][bogus]<h1 class=\"wp-block-query-title\">Author: <span><b>C</b> & \"q\" it's</span></h1>[empty][Arch]<h1 class=\"wp-block-query-title\">Author: <span><b>C</b> & \"q\" it's</span></h1>");
        // empty names, and a name of 0, leave an empty span
        Jdbc.update(
                dataSource,
                "update qw_term set name = '' where id = ?",
                site.terms().get("zeta").id().value());
        assertThat(render(category("zeta"), MATRIX))
                .isEqualTo(
                        "[a]<h1 class=\"wp-block-query-title\">Category: <span></span></h1>[an]<h1 class=\"wp-block-query-title\"></h1>[s][sn][p]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Post&#8221;</h1>[pn]<h1 class=\"wp-block-query-title\">Post</h1>[none][bogus]<h1 class=\"wp-block-query-title\">Category: <span></span></h1>[empty][Arch]<h1 class=\"wp-block-query-title\">Category: <span></span></h1>");
        Jdbc.update(
                dataSource,
                "update qw_term set name = '0' where id = ?",
                site.terms().get("zeta").id().value());
        assertThat(render(category("zeta"), MATRIX))
                .isEqualTo(
                        "[a]<h1 class=\"wp-block-query-title\">Category: <span></span></h1>[an]<h1 class=\"wp-block-query-title\"></h1>[s][sn][p]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Post&#8221;</h1>[pn]<h1 class=\"wp-block-query-title\">Post</h1>[none][bogus]<h1 class=\"wp-block-query-title\">Category: <span></span></h1>[empty][Arch]<h1 class=\"wp-block-query-title\">Category: <span></span></h1>");
        Jdbc.update(
                dataSource,
                "update qw_user_profile set display_name = '' where id = ?",
                site.carol().id().value());
        assertThat(render(author("carol", "charlie"), MATRIX))
                .isEqualTo(
                        "[a]<h1 class=\"wp-block-query-title\">Author: <span></span></h1>[an]<h1 class=\"wp-block-query-title\"></h1>[s][sn][p]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Post&#8221;</h1>[pn]<h1 class=\"wp-block-query-title\">Post</h1>[none][bogus]<h1 class=\"wp-block-query-title\">Author: <span></span></h1>[empty][Arch]<h1 class=\"wp-block-query-title\">Author: <span></span></h1>");
        // a term name that the filters leave as 0 is empty; an author's 0 is not
        Jdbc.update(
                dataSource,
                "update qw_term set name = ? where id = ?",
                "<i>0</i>",
                site.terms().get("cars").id().value());
        assertThat(render(main(Set.of("is_archive", "is_tag"), term("cars", "post_tag"), Map.of(), "charlie"), ARCHIVE))
                .isEqualTo("<h1 class=\"wp-block-query-title\">Tag: <span></span></h1>");
        Jdbc.update(
                dataSource,
                "update qw_term set name = ? where id = ?",
                "<b></b>",
                site.terms().get("cars").id().value());
        assertThat(render(main(Set.of("is_archive", "is_tag"), term("cars", "post_tag"), Map.of(), "charlie"), ARCHIVE))
                .isEqualTo("<h1 class=\"wp-block-query-title\">Tag: <span></span></h1>");
        Jdbc.update(
                dataSource,
                "update qw_user_profile set display_name = '0' where id = ?",
                site.carol().id().value());
        assertThat(render(author("carol", "charlie"), ARCHIVE))
                .isEqualTo("<h1 class=\"wp-block-query-title\">Author: <span>0</span></h1>");
    }

    @Test
    void levelsAlignmentsAndFlags() {
        // the level as WordPress reads it, with the default h1 where WordPress writes a tag outside h1 to h6
        Map<String, String> levels = new LinkedHashMap<>();
        levels.put("0", "p");
        levels.put("\"0\"", "p");
        levels.put("1", "h1");
        levels.put("6", "h6");
        levels.put("2.5", "h2");
        levels.put("\"3\"", "h3");
        levels.put("\"3x\"", "h1");
        levels.put("\" 2\"", "h2");
        levels.put("\"2 \"", "h2");
        levels.put("\"+3\"", "h3");
        levels.put("1e400", "p");
        levels.put("true", "h1");
        levels.put("false", "h1");
        levels.put("null", "h1");
        levels.put("[]", "h1");
        levels.put("{}", "h1");
        levels.put("\"\"", "h1");
        levels.put("0.5", "p");
        levels.put("-0.0", "p");
        levels.put("\"0.0\"", "p");
        levels.put("\"-0\"", "p");
        levels.put("\"0x1A\"", "h1");
        levels.put("\"  \"", "h1");
        levels.put("\"-1e400\"", "p");
        levels.put("18446744073709551616", "p");
        levels.put("\" 0\"", "p");
        levels.put("\"+0\"", "p");
        levels.put("\"0e5\"", "p");
        levels.put("\".0\"", "p");
        levels.put("\"0.\"", "p");
        levels.put("-0.5", "p");
        levels.put("1e-400", "p");
        levels.put("\"\\u00a00\"", "h1");
        levels.put("\"0\\n\"", "p");
        levels.put("\"\\n6\"", "h6");
        levels.put("6.9", "h6");
        levels.put("\"6.9\"", "h6");
        levels.put("\"1e0\"", "h1");
        // WordPress: h7, h-1, h10, h9223372036854775807, h-8446744073709551616, h9223372036854775807,
        // h-9223372036854775808, h-9223372036854775808, h9223372036854775807, h9223372036854775807
        for (String level : List.of(
                "7",
                "-1",
                "\"1e1\"",
                "\"1e19\"",
                "1e19",
                "9223372036854775807",
                "9223372036854775808",
                "-9223372036854775808",
                "\"9223372036854775808\"",
                "\"18446744073709551616\"")) {
            levels.put(level, "h1");
        }
        for (Map.Entry<String, String> level : levels.entrySet()) {
            String tag = level.getValue();
            assertThat(render(category("news"), title("{\"type\":\"archive\",\"level\":" + level.getKey() + "}")))
                    .as(level.getKey())
                    .isEqualTo("<" + tag + " class=\"wp-block-query-title\">Category: <span>News</span></" + tag + ">");
        }
        StringBuilder aligns = new StringBuilder();
        for (String align : List.of(
                "\"center\"",
                "\"\"",
                "\"0\"",
                "0",
                "1",
                "false",
                "true",
                "null",
                "[]",
                "{\"a\":1}",
                "\"x\\\" onclick=\\\"y\"",
                "\"a b\"",
                "\"<b>\"",
                "\"0.0\"",
                "\" \"")) {
            aligns.append('[')
                    .append(align)
                    .append(']')
                    .append(title("{\"type\":\"archive\",\"textAlign\":" + align + "}"));
        }
        assertThat(render(category("news"), aligns.toString()))
                .isEqualTo(
                        "[\"center\"]<h1 class=\"has-text-align-center wp-block-query-title\">Category: <span>News</span></h1>[\"\"]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[\"0\"]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[0]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[1]<h1 class=\"has-text-align-1 wp-block-query-title\">Category: <span>News</span></h1>[false]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[true]<h1 class=\"has-text-align-1 wp-block-query-title\">Category: <span>News</span></h1>[null]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[[]]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[{\"a\":1}]<h1 class=\"has-text-align-Array wp-block-query-title\">Category: <span>News</span></h1>[\"x\\\" onclick=\\\"y\"]<h1 class=\"has-text-align-x&quot; onclick=&quot;y wp-block-query-title\">Category: <span>News</span></h1>[\"a b\"]<h1 class=\"has-text-align-a b wp-block-query-title\">Category: <span>News</span></h1>[\"<b>\"]<h1 class=\"has-text-align-&lt;b&gt; wp-block-query-title\">Category: <span>News</span></h1>[\"0.0\"]<h1 class=\"has-text-align-0.0 wp-block-query-title\">Category: <span>News</span></h1>[\" \"]<h1 class=\"has-text-align- wp-block-query-title\">Category: <span>News</span></h1>");
        assertThat(render(category("news"), title("{\"type\":\"archive\",\"textAlign\":[\"x\"]}")))
                .isEqualTo("<h1 class=\"has-text-align-Array wp-block-query-title\">Category: <span>News</span></h1>");
        StringBuilder prefixes = new StringBuilder();
        StringBuilder terms = new StringBuilder();
        for (String flag : List.of("false", "true", "0", "1", "\"0\"", "\"\"", "null", "\"false\"", "[]", "\"x\"")) {
            prefixes.append("[p")
                    .append(flag)
                    .append(']')
                    .append(title("{\"type\":\"archive\",\"showPrefix\":" + flag + "}"));
            prefixes.append("[t")
                    .append(flag)
                    .append(']')
                    .append(title("{\"type\":\"post-type\",\"showPrefix\":" + flag + "}"));
            terms.append('[')
                    .append(flag)
                    .append(']')
                    .append(title("{\"type\":\"search\",\"showSearchTerm\":" + flag + "}"));
        }
        assertThat(render(category("news"), prefixes.toString()))
                .isEqualTo(
                        "[pfalse]<h1 class=\"wp-block-query-title\">News</h1>[tfalse]<h1 class=\"wp-block-query-title\">Post</h1>[ptrue]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[ttrue]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Post&#8221;</h1>[p0]<h1 class=\"wp-block-query-title\">News</h1>[t0]<h1 class=\"wp-block-query-title\">Post</h1>[p1]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[t1]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Post&#8221;</h1>[p\"0\"]<h1 class=\"wp-block-query-title\">News</h1>[t\"0\"]<h1 class=\"wp-block-query-title\">Post</h1>[p\"\"]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[t\"\"]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Post&#8221;</h1>[pnull]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[tnull]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Post&#8221;</h1>[p\"false\"]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[t\"false\"]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Post&#8221;</h1>[p[]]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[t[]]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Post&#8221;</h1>[p\"x\"]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[t\"x\"]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Post&#8221;</h1>");
        assertThat(render(search("News"), terms.toString()))
                .isEqualTo(
                        "[false]<h1 class=\"wp-block-query-title\">Search results</h1>[true]<h1 class=\"wp-block-query-title\">Search results for: &#8220;News&#8221;</h1>[0]<h1 class=\"wp-block-query-title\">Search results</h1>[1]<h1 class=\"wp-block-query-title\">Search results for: &#8220;News&#8221;</h1>[\"0\"]<h1 class=\"wp-block-query-title\">Search results</h1>[\"\"]<h1 class=\"wp-block-query-title\">Search results for: &#8220;News&#8221;</h1>[null]<h1 class=\"wp-block-query-title\">Search results for: &#8220;News&#8221;</h1>[\"false\"]<h1 class=\"wp-block-query-title\">Search results for: &#8220;News&#8221;</h1>[[]]<h1 class=\"wp-block-query-title\">Search results for: &#8220;News&#8221;</h1>[\"x\"]<h1 class=\"wp-block-query-title\">Search results for: &#8220;News&#8221;</h1>");
        StringBuilder types = new StringBuilder();
        for (String type : List.of(
                "1",
                "true",
                "[\"archive\"]",
                "{\"a\":1}",
                "null",
                "\"search\"",
                "\"post-type\"",
                "\" archive\"",
                "\"post_type\"")) {
            types.append('[').append(type).append(']').append(title("{\"type\":" + type + "}"));
        }
        assertThat(render(category("news"), types.toString()))
                .isEqualTo(
                        "[1][true][[\"archive\"]][{\"a\":1}][null][\"search\"][\"post-type\"]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Post&#8221;</h1>[\" archive\"]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[\"post_type\"]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>");
        assertThat(render(
                        category("news"),
                        title("{\"type\":\"archive\",\"className\":\"x y\",\"anchor\":\"top\",\"align\":\"wide\","
                                + "\"textColor\":\"red\",\"fontSize\":\"small\",\"style\":{\"typography\":{\"textAlign\":"
                                + "\"right\"},\"spacing\":{\"padding\":{\"top\":\"1px\"}},\"elements\":{\"link\":{\"color\":"
                                + "{\"text\":\"#f00\"}}}},\"textAlign\":\"left\"}")))
                .isEqualTo(
                        "<h1 style=\"padding-top:1px\" class=\"has-text-align-left alignwide x y wp-elements-1 wp-block-query-title has-text-color has-red-color has-small-font-size has-text-align-right\" id=\"top\">Category: <span>News</span></h1>");
    }

    @Test
    void datesAndAuthorsFollowTheLoop() {
        // a date title reads the global post: each item's own, then the main query's again
        assertThat(titles(render(
                        date("is_year", "classic"),
                        query("\"post\"", 2, template("<!-- wp:post-title /-->" + ARCHIVE) + ARCHIVE))))
                .containsExactly("Year: <span>2026</span>", "Year: <span>2025</span>", "Year: <span>2025</span>");
        assertThat(titles(render(
                        date("is_month", "bravo"),
                        query("\"post\"", 2, template(ARCHIVE + title("{\"type\":\"post-type\"}"))))))
                .containsExactly(
                        "Month: <span>December 2026</span>",
                        "Post Type: &#8220;Post&#8221;",
                        "Month: <span>July 2025</span>",
                        "Post Type: &#8220;Post&#8221;");
        assertThat(titles(render(
                        date("is_month", "bravo"),
                        query("\"post\"", 2, template("<!-- wp:post-title /-->")) + ARCHIVE)))
                .containsExactly("Month: <span>January 2025</span>");
        // the numbers block sets up its query's first post's data, not the global post
        assertThat(titles(render(
                        date("is_year", "classic"),
                        query(
                                        "\"post\"",
                                        2,
                                        "<!-- wp:query-pagination --><!-- wp:query-pagination-numbers /-->"
                                                + "<!-- /wp:query-pagination -->" + ARCHIVE)
                                + ARCHIVE)))
                .containsExactly("Year: <span>2025</span>", "Year: <span>2025</span>");
        // an author title in a loop item names the item's author; after the loop the queried author
        assertThat(titles(render(
                        author("carol", "charlie"),
                        query("\"post\"", 3, template("<!-- wp:post-title /-->" + ARCHIVE) + ARCHIVE))))
                .containsExactly(
                        "Author: <span>alice</span>",
                        "Author: <span>alice</span>",
                        "Author: <span>alice</span>",
                        "Author: <span>Carol Author</span>");
        // post type titles: each item's type in a loop, the page's own after it
        assertThat(titles(render(
                        main(Set.of("is_page", "is_singular"), null, Map.of(), "parent"),
                        query("\"post\"", 2, template(title("{\"type\":\"post-type\"}")))
                                + title("{\"type\":\"post-type\"}"))))
                .containsExactly(
                        "Post Type: &#8220;Post&#8221;",
                        "Post Type: &#8220;Post&#8221;",
                        "Post Type: &#8220;Page&#8221;");
    }

    @Test
    void authorDataAfterBlocksThatSetUpPosts() {
        // the author whose post was set up last: the numbers block's first post's (alice), and after a loop on an
        // archive that found nothing, the loop's last post's (Bob Editor)
        assertThat(titles(render(
                        author("carol", "charlie"),
                        query(
                                        "\"post\"",
                                        2,
                                        "<!-- wp:query-pagination --><!-- wp:query-pagination-numbers /-->"
                                                + "<!-- /wp:query-pagination -->" + ARCHIVE)
                                + ARCHIVE)))
                .containsExactly("Author: <span>alice</span>", "Author: <span>alice</span>");
        assertThat(titles(render(
                        author("carol", null),
                        ARCHIVE
                                + "<!-- wp:query {\"queryId\":1,\"query\":{\"perPage\":2,\"postType\":\"post\",\"author\":\""
                                + site.bob().id().value() + "\",\"sticky\":\"ignore\",\"inherit\":false}} -->"
                                + "<div class=\"wp-block-query\">" + template("<!-- wp:post-title /-->")
                                + "</div><!-- /wp:query -->" + ARCHIVE)))
                .containsExactly("Author: <span>Carol Author</span>", "Author: <span>Bob Editor</span>");
    }

    @Test
    void searchesAndRendersWithoutAMainQuery() {
        // the search query as WordPress keeps it (unslashed), attribute-escaped; entities are not escaped twice
        assertThat(render(search("a'b\\\"c\\d"), title("{\"type\":\"search\"}")))
                .isEqualTo(
                        "<h1 class=\"wp-block-query-title\">Search results for: &#8220;a&#039;b\\&quot;c\\d&#8221;</h1>");
        assertThat(render(search("&amp;&#38;"), title("{\"type\":\"search\"}")))
                .isEqualTo("<h1 class=\"wp-block-query-title\">Search results for: &#8220;&amp;&#038;&#8221;</h1>");
        assertThat(render(search(""), title("{\"type\":\"search\"}")))
                .isEqualTo("<h1 class=\"wp-block-query-title\">Search results for: &#8220;&#8221;</h1>");
        assertThat(render(search("x\u0000y"), title("{\"type\":\"search\"}")))
                .isEqualTo("<h1 class=\"wp-block-query-title\">Search results for: &#8220;x\u0000y&#8221;</h1>");
        // a REST render has no main query: only a Query's own post type writes a title
        assertThat(rest(MATRIX))
                .isEqualTo(
                        "[a][an][s][sn][p][pn][none][bogus]<h1 class=\"wp-block-query-title\"></h1>[empty][Arch]<h1 class=\"wp-block-query-title\"></h1>");
        assertThat(rest(query("\"page\"", 3, MATRIX)))
                .isEqualTo(
                        "<div class=\"wp-block-query is-layout-flow wp-block-query-is-layout-flow\">[a][an][s][sn][p]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Page&#8221;</h1>[pn]<h1 class=\"wp-block-query-title\">Page</h1>[none][bogus]<h1 class=\"wp-block-query-title\"></h1>[empty][Arch]<h1 class=\"wp-block-query-title\"></h1></div>");
    }

    @Test
    void hostileValuesStayBounded() {
        // the front end blanks a search of more than 1,600 bytes; a longer one given to the block is escaped in
        // linear time
        String big = "<\"&'".repeat(250_000);
        String html = Bounded.bounded(
                "query title of a 1 MB search",
                big.length(),
                () -> renderHere(search(big), title("{\"type\":\"search\"}")));
        assertThat(html)
                .startsWith("<h1 class=\"wp-block-query-title\">Search results for: &#8220;&lt;&quot;&amp;&#039;")
                .endsWith("&#8221;</h1>")
                .doesNotContain("<\"");
        // the alignment's repeated class names are written once each
        String align = "x\" onclick=\"y".repeat(80_000);
        assertThat(Bounded.bounded(
                        "query title of a 1 MB alignment",
                        align.length(),
                        () -> renderHere(
                                category("news"),
                                title("{\"type\":\"archive\",\"textAlign\":\"" + align.replace("\"", "\\\"") + "\"}"))))
                .isEqualTo(
                        "<h1 class=\"has-text-align-x&quot; onclick=&quot;yx&quot; onclick=&quot;y wp-block-query-title\">"
                                + "Category: <span>News</span></h1>");
        // a post type of a megabyte names none
        String type = "p".repeat(1_000_000);
        assertThat(Bounded.bounded(
                        "query title of a 1 MB post type",
                        type.length(),
                        () -> renderHere(
                                main(Set.of("is_home", "is_front_page"), null, Map.of(), "kilo"),
                                "<!-- wp:query {\"queryId\":1,\"query\":{\"postType\":\"" + type + "\"}} -->"
                                        + "<div class=\"wp-block-query\">" + title("{\"type\":\"post-type\"}")
                                        + "</div><!-- /wp:query -->")))
                .isEqualTo(DIV + "</div>");
        // NUL bytes: a level or a type with one is not WordPress's; one in the alignment is kept
        assertThat(render(
                        category("news"),
                        "[l]" + title("{\"type\":\"archive\",\"level\":\"3\\u0000\"}")
                                + "[t]" + title("{\"type\":\"archive\\u0000\"}")
                                + "[a]" + title("{\"type\":\"archive\",\"textAlign\":\"c\\u0000d\"}")
                                + "[p]" + title("{\"type\":\"post-type\",\"showPrefix\":\"\\u0000\"}")))
                .isEqualTo(
                        "[l]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[t]<h1 class=\"wp-block-query-title\">Category: <span>News</span></h1>[a]<h1 class=\"has-text-align-c\u0000d wp-block-query-title\">Category: <span>News</span></h1>[p]<h1 class=\"wp-block-query-title\">Post Type: &#8220;Post&#8221;</h1>");
    }

    /** The texts of the query titles in {@code html}, in order. */
    private static List<String> titles(String html) {
        List<String> found = new ArrayList<>();
        String open = "<h1 class=\"wp-block-query-title\">";
        for (int at = html.indexOf(open); at >= 0; at = html.indexOf(open, at + 1)) {
            int start = at + open.length();
            found.add(html.substring(start, html.indexOf("</h1>", start)));
        }
        return found;
    }

    private MainQuery category(String key) {
        return main(Set.of("is_archive", "is_category"), term(key, "category"), Map.of(), "alpha");
    }

    private MainQuery author(String user, String global) {
        UserProfile profile = switch (user) {
            case "carol" -> site.carol();
            case "bob" -> site.bob();
            default -> site.alice();
        };
        return main(Set.of("is_archive", "is_author"), new Queried.Author(profile.id()), Map.of(), global);
    }

    private MainQuery date(String kind, String global) {
        return main(Set.of("is_archive", "is_date", kind), null, Map.of(), global);
    }

    private MainQuery search(String s) {
        return main(Set.of("is_search"), null, Map.of("s", s), null);
    }

    private MainQuery taxonomy(TermSnapshot term) {
        return main(Set.of("is_archive", "is_tax"), new Queried.Term(term.id(), term.taxonomy()), Map.of(), "alpha");
    }

    private MainQuery postTypeArchive(String type, PostSnapshot first) {
        return mainOf(
                Set.of("is_archive", "is_post_type_archive"),
                new Queried.PostType(type),
                Map.of("post_type", type),
                first);
    }

    private Queried term(String key, String taxonomy) {
        return new Queried.Term(site.terms().get(key).id(), taxonomy);
    }

    private MainQuery main(Set<String> conditionals, Queried queried, Map<String, String> vars, String global) {
        return mainOf(conditionals, queried, vars, global == null ? null : site.post(global));
    }

    private MainQuery mainOf(Set<String> conditionals, Queried queried, Map<String, String> vars, PostSnapshot global) {
        List<PostSnapshot> posts = global == null ? List.of() : List.of(global);
        return new MainQuery(
                posts,
                posts.size(),
                posts.isEmpty() ? 0 : 1,
                0,
                0,
                conditionals,
                Optional.ofNullable(queried),
                vars,
                Optional.ofNullable(global),
                "/",
                Map.of());
    }

    private String render(MainQuery main, String markup) {
        return CoreRenders.inRequest(scope -> {
                    queries.set(main);
                    queries.requestUri(main.requestUri());
                    Optional<RenderPost> global = main.globalPost().map(PostSnapshot::renderPost);
                    return pipeline.doBlocks(markup, context(global));
                })
                .html();
    }

    /** {@link #render} on the calling thread, so that a bound covers it. */
    private String renderHere(MainQuery main, String markup) {
        return CoreRenders.inRequestOnThisThread(scope -> {
                    queries.set(main);
                    queries.requestUri(main.requestUri());
                    Optional<RenderPost> global = main.globalPost().map(PostSnapshot::renderPost);
                    return pipeline.doBlocks(markup, context(global));
                })
                .html();
    }

    /** {@code markup} without a main query, as a REST render has none. */
    private String rest(String markup) {
        return CoreRenders.inRequest(scope -> pipeline.doBlocks(markup, context(Optional.empty())))
                .html();
    }

    private static RenderContext context(Optional<RenderPost> post) {
        return new RenderContext() {
            @Override
            public SiteId site() {
                return PostFixtures.MAIN;
            }

            @Override
            public Optional<RenderPost> post() {
                return post;
            }

            @Override
            public boolean passwordGiven(PostId id) {
                return false;
            }
        };
    }
}
