package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.hibernate.orm.PersistenceUnit;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeProvider;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.LoopItem;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.PostImports;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.SystemIdentity;
import org.quarkword.security.UserProfile;
import org.quarkword.taxonomy.TermSnapshot;

/**
 * A post-template loop reads its posts' authors, terms and featured images once per query, as WordPress primes its
 * caches for a query's posts, never once per item per block: a loop of 10 posts and one of 50 run the same number of
 * statements. What the blocks show is what they show without priming, for the request's viewer, and a write in the
 * request (a new parent, new terms) is seen by the next read.
 */
class LoopPrimingDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            LoopPrimingDbTest.class,
            LoopPrimingDbTest.Types.class,
            LoopPrimingDbTest.EachRenderer.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class);

    /** The loop the php run measured: title, author with avatar and biography, name, avatar, terms, image, date. */
    static final String TEMPLATE =
            "<!-- wp:post-title /--><!-- wp:post-author {\"showAvatar\":true,\"showBio\":true} /-->"
                    + "<!-- wp:post-author-name /--><!-- wp:avatar /--><!-- wp:post-terms {\"term\":\"category\"} /-->"
                    + "<!-- wp:post-terms {\"term\":\"post_tag\"} /--><!-- wp:post-featured-image /--><!-- wp:post-date /-->";

    /** Three featured images per item. */
    static final String THREE_IMAGES =
            "<!-- wp:post-featured-image /--><!-- wp:post-featured-image {\"isLink\":true} /-->"
                    + "<!-- wp:post-featured-image {\"sizeSlug\":\"thumbnail\"} /-->";

    /** The test block: each post its {@code ids} name, rendered as post-template renders an item, unprimed. */
    @ApplicationScoped
    public static class Types implements BlockTypeProvider {
        @Override
        public List<BlockType> blockTypes() {
            return List.of(BlockType.builder("qw-test/each").build());
        }
    }

    /**
     * Each post of the {@code ids} attribute as post-template renders its item (the post as the global post of a
     * secondary loop item, {@code postId} and {@code postType} in the context), each between {@code <li>} and
     * {@code </li>}, with nothing primed.
     */
    @ApplicationScoped
    public static class EachRenderer implements BlockRenderer {

        @Inject
        BlockRenders renders;

        @Override
        public String blockName() {
            return "qw-test/each";
        }

        @Override
        public boolean skipInnerBlocks() {
            return true;
        }

        @Override
        public String render(BlockRenderContext context) {
            BlockInstance block = context.block().orElseThrow();
            StringBuilder out = new StringBuilder();
            for (JsonNode id : context.attributes().get("ids")) {
                Optional<PostSnapshot> post = renders.scope().post(PostId.of(id.asLong()));
                if (post.isEmpty()) {
                    out.append("<li></li>");
                    continue;
                }
                ObjectNode item = JsonNodeFactory.instance.objectNode();
                item.put("postType", post.get().type());
                item.put("postId", id.asLong());
                out.append("<li>")
                        .append(renders.withLoopPost(
                                post.get().renderPost(),
                                LoopItem.secondary(false),
                                () -> renders.renderInner(block, item)))
                        .append("</li>");
            }
            renders.resetPostData();
            return out.toString();
        }
    }

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    Pipeline pipeline;

    @Inject
    PostImports imports;

    @Inject
    SystemIdentity system;

    @Inject
    SiteScope sites;

    @Inject
    @PersistenceUnit("quarkword")
    SessionFactory sessions;

    /** The loop's posts, newest first, and the page the requests show. */
    private final List<PostSnapshot> loop = new ArrayList<>();

    private PostSnapshot page;

    @AfterEach
    void cleanUp() throws Exception {
        // one instance runs every test of the class
        loop.clear();
        fixtures.cleanUp();
    }

    @Test
    void statementsGrowWithQueriesNotItems() throws Exception {
        posts(50);
        // a first render reads what every render of the site reads once
        render(query(10, TEMPLATE));
        long[] ten = statements(() -> render(query(10, TEMPLATE)));
        long[] fifty = statements(() -> render(query(50, TEMPLATE)));
        long[] titles = statements(() -> render(query(50, "<!-- wp:post-title /-->")));
        assertThat(ten[1]).isEqualTo(10);
        assertThat(fifty[1]).isEqualTo(50);
        assertThat(titles[1]).isEqualTo(50);
        // a 10-post loop with title, author, biography, name, avatar, terms, featured image and date reads 32
        // statements (WordPress reads 13), as does a 50-post one; before the loop primed, 241 and 1,121
        assertThat(ten[0]).isEqualTo(32);
        assertThat(fifty[0]).isEqualTo(32);
        // a 50-post loop of titles reads 12 (454 before)
        assertThat(titles[0]).isEqualTo(12);
    }

    @Test
    void thumbnailReadOncePerPost() throws Exception {
        posts(10);
        render(query(10, THREE_IMAGES));
        long[] one = statements(() -> render(query(10, "<!-- wp:post-featured-image /-->")));
        long[] three = statements(() -> render(query(10, THREE_IMAGES)));
        assertThat(three[1]).isEqualTo(10);
        // three featured images per item read what one reads: 29 statements for 10 posts (168 and 288 before)
        assertThat(one[0]).isEqualTo(29);
        assertThat(three[0]).isEqualTo(29);
    }

    @Test
    void primedValuesEqualUnprimed() throws Exception {
        posts(10);
        String primed = render(query(10, TEMPLATE + THREE_IMAGES));
        StringBuilder ids = new StringBuilder();
        for (PostSnapshot post : loop.subList(0, 10)) {
            ids.append(ids.isEmpty() ? "" : ",").append(post.id().value());
        }
        String unprimed = render("<!-- wp:qw-test/each {\"ids\":[" + ids + "]} -->" + TEMPLATE + THREE_IMAGES
                + "<!-- /wp:qw-test/each -->");
        List<String> primedItems = items(primed);
        assertThat(primedItems).hasSize(10);
        assertThat(primedItems).containsExactlyElementsOf(items(unprimed));
        // every block wrote something for each item
        for (String item : primedItems) {
            assertThat(item)
                    .contains("wp-block-post-title", "wp-block-post-author__bio", "wp-block-post-author-name")
                    .contains("wp-block-avatar", "taxonomy-category", "taxonomy-post_tag", "wp-post-image")
                    .contains("wp-block-post-date");
        }
    }

    @Test
    void writesInTheRequestAreSeen() throws Exception {
        posts(3);
        PostSnapshot first = loop.get(0);
        PostSnapshot parent = fixtures.create(PostFixtures.post("Parent", "<p>Parent.</p>"));
        TermSnapshot moved = fixtures.category("Moved", 0);
        String each = "<!-- wp:qw-test/each {\"ids\":[" + first.id().value() + "]} -->"
                + "<!-- wp:post-terms {\"term\":\"category\"} /--><!-- /wp:qw-test/each -->";
        List<String> seen = new ArrayList<>();
        List<Optional<PostId>> parents = new ArrayList<>();
        // one request of the main site, so the writes join it as a write of the request's own does
        sites.call(
                PostFixtures.MAIN,
                () -> ScopeAccess.run(() -> {
                    RenderScope scope = ScopeAccess.current();
                    queries.set(TestMainQueries.singular(page));
                    seen.add(pipeline.doBlocks(query(3, TEMPLATE), context()));
                    parents.add(scope.post(first.id()).flatMap(PostSnapshot::parent));
                    try {
                        fixtures.terms(first, "category", moved.id());
                        seen.add(pipeline.doBlocks(each, context()));
                        system.call(() -> {
                            imports.setParent(first.id(), parent.id());
                            return null;
                        });
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                    parents.add(scope.post(first.id()).flatMap(PostSnapshot::parent));
                    return "";
                }));
        assertThat(seen.get(0)).contains(">Loop cat 0</a>");
        // the new category is read again
        assertThat(seen.get(1)).contains(">Moved</a>").doesNotContain(">Loop cat 0<");
        // and so is the new parent
        assertThat(parents.get(0)).isEmpty();
        assertThat(parents.get(1)).contains(parent.id());
    }

    // ---- helpers

    /**
     * {@code n} published posts, newest first, by three authors in turn (the second with a biography), each with a
     * category, a tag and a featured image of its own; and the page the requests show.
     */
    private void posts(int n) throws Exception {
        List<UserProfile> authors = List.of(
                fixtures.user("Ann Loop", Optional.of("ann@example.org")),
                fixtures.user("Ben Loop", Optional.empty(), "Ben writes."),
                fixtures.user("Cat Loop", Optional.of("cat@example.org")));
        for (UserProfile author : authors) {
            fixtures.member(PostFixtures.MAIN, author.id(), "author");
        }
        page = fixtures.create(PostFixtures.page("Front", "<p>Front.</p>"));
        for (int i = 0; i < n; i++) {
            TermSnapshot category = fixtures.category("Loop cat " + i, 0);
            TermSnapshot tag = fixtures.term("post_tag", "Loop tag " + i, 0);
            PostSnapshot post = fixtures.create(PostFixtures.post("Loop " + i, "<p>Loop " + i + ".</p>")
                    .author(authors.get(i % 3).id())
                    .dateGmt(Instant.parse("2026-11-01T00:00:00Z").minusSeconds(3600L * i)));
            fixtures.terms(post, "category", category.id());
            fixtures.terms(post, "post_tag", tag.id());
            MediaSnapshot image = fixtures.image(PostFixtures.MAIN, "loop" + i + ".jpg", 4, 3, "Pic " + i);
            fixtures.thumbnail(post, image.post().id().value());
            loop.add(post);
        }
    }

    /** A Query of {@code perPage} posts, newest first, holding a post-template of {@code inner}. */
    private static String query(int perPage, String inner) {
        return "<!-- wp:query {\"queryId\":1,\"query\":{\"perPage\":" + perPage + ",\"pages\":0,\"offset\":0,"
                + "\"postType\":\"post\",\"order\":\"desc\",\"orderBy\":\"date\",\"author\":\"\",\"search\":\"\","
                + "\"exclude\":[],\"sticky\":\"ignore\",\"inherit\":false}} --><div class=\"wp-block-query\">"
                + "<!-- wp:post-template -->" + inner + "<!-- /wp:post-template --></div><!-- /wp:query -->";
    }

    /** {@code markup} on the page's own address, for a visitor, in a request of its own. */
    private String render(String markup) {
        return CoreRenders.inRequest(scope -> {
                    queries.set(TestMainQueries.singular(page));
                    return pipeline.doBlocks(markup, context());
                })
                .html();
    }

    /** The statements {@code work} prepared, and the items it wrote. */
    private long[] statements(Supplier<String> work) {
        Statistics statistics = sessions.getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            long start = statistics.getPrepareStatementCount();
            String html = work.get();
            return new long[] {
                statistics.getPrepareStatementCount() - start, items(html).size()
            };
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    /** The inner HTML of each {@code <li>} of {@code html}. */
    private static List<String> items(String html) {
        List<String> out = new ArrayList<>();
        for (int at = html.indexOf("<li"); at >= 0; at = html.indexOf("<li", at + 1)) {
            int start = html.indexOf('>', at) + 1;
            out.add(html.substring(start, html.indexOf("</li>", start)));
        }
        return out;
    }

    /** The page's render context: the main site, the page as the global post, no password given. */
    private RenderContext context() {
        RenderPost global = page.renderPost();
        return new RenderContext() {
            @Override
            public SiteId site() {
                return PostFixtures.MAIN;
            }

            @Override
            public Optional<RenderPost> post() {
                return Optional.of(global);
            }
        };
    }
}
