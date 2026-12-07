package org.quarkword.importwxr.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.jboss.logging.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.importwxr.ImportId;
import org.quarkword.importwxr.ImportOptions;
import org.quarkword.importwxr.ImportProblem;
import org.quarkword.importwxr.ImportSource;
import org.quarkword.importwxr.ImportStatus;
import org.quarkword.importwxr.WxrImports;
import org.quarkword.importwxr.runtime.ImportWorker;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.posts.ContentSanitizer;
import org.quarkword.posts.SaveFilters;

/**
 * Hostile shapes through the fix-ups, against the database: fifty thousand posts to rewrite, parents ten thousand
 * deep, rings of parents, featured images that are no images, ten thousand images in one post, and markup built to
 * slip through the rewrite of a filtered user's posts. Every import here must end, done, within the limit its test
 * gives it, about five times what it takes on the slower database.
 *
 * <p>The application is a network, so every save of an import is filtered. Where a test needs more posts than an
 * import of a real export would make in reasonable time, the items phase is replaced by a script that writes the
 * posts and their map rows straight into the tables, as that phase would have left them.
 */
class HostileFixupsDbTest {

    private static final Logger LOG = Logger.getLogger(HostileFixupsDbTest.class);

    static final FixtureServer SERVER = FixtureServer.get();

    /** The first id of the posts a script writes: far from every id an export of these tests names. */
    private static final long SEEDED = 5_000_000;

    @RegisterExtension
    static final QuarkusExtensionTest app = ImportWxrApp.multisite(
                    HostileFixupsDbTest.class,
                    SeededSteps.class,
                    FixupWorld.class,
                    FixupWorld.SeedPost.class,
                    FixupWorld.SeedRow.class,
                    FixtureServer.class,
                    AttachmentWorld.class,
                    AttachmentWorld.Media.class,
                    ItemWorld.class,
                    TermWorld.class,
                    AuthorWorld.class,
                    AuthorWorld.Log.class)
            .overrideConfigKey("quarkword.import.fetch.allowed-hosts", SERVER.allowedHosts());

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    WxrImports imports;

    @Inject
    ImportWorker worker;

    @Inject
    SeededSteps steps;

    @Inject
    ContentSanitizer sanitizer;

    SiteId site;

    UserId importer;

    @BeforeEach
    void aSiteAndItsImporter() throws InterruptedException {
        worker.startForTest();
        steps.reset();
        AuthorWorld.clean(dataSource);
        unlinked();
        ItemWorld.clean(dataSource);
        site = TestData.site(dataSource);
        AttachmentWorld.clear(site);
        importer = AuthorWorld.profile(dataSource, "importer", null);
        TestData.member(dataSource, site, importer, "[\"administrator\"]");
    }

    @AfterEach
    void noJobStaysActive() throws InterruptedException {
        steps.reset();
        worker.startForTest();
        AuthorWorld.awaitNoActiveJob(dataSource);
        unlinked();
    }

    /**
     * Takes every post's parent away, so that the posts can be deleted: MySQL follows a delete down a chain of
     * parents no further than fifteen posts.
     */
    private void unlinked() {
        Jdbc.update(dataSource, "update qw_post set parent_id = null where parent_id is not null");
    }

    @Test
    void fiftyThousandPostsToRewrite() throws Exception {
        int count = 50_000;
        String source = "http://many.example.test";
        String old = source + "/wp-content/uploads/2019/03/p.png";
        String now = "http://new.example.test/wp-content/uploads/2019/03/p-1.png";
        steps.items(context -> {
            List<FixupWorld.SeedPost> posts = new ArrayList<>(count + 1);
            List<FixupWorld.SeedRow> rows = new ArrayList<>(count + 1);
            posts.add(new FixupWorld.SeedPost(SEEDED, "attachment", "inherit", "P", "", null));
            rows.add(new FixupWorld.SeedRow(
                    "post", "7", SEEDED, true, "{\"urls\":[\"" + old + "\"],\"url\":\"" + now + "\"}", null));
            for (int i = 1; i <= count; i++) {
                posts.add(new FixupWorld.SeedPost(
                        SEEDED + i,
                        "post",
                        "publish",
                        "Post " + i,
                        "<p>" + i + "</p><img class=\"wp-image-7\" src=\"" + old + "\">",
                        null));
                rows.add(new FixupWorld.SeedRow("post", Integer.toString(1000 + i), SEEDED + i, true, null, null));
            }
            FixupWorld.posts(dataSource, site, posts);
            FixupWorld.rows(dataSource, site, source, context.id().value(), rows);
        });

        ImportStatus status = run(ItemWorld.export(source), Duration.ofMinutes(15), false);

        assertThat(status.counts()).containsEntry("posts_rewritten", (long) count);
        assertThat(Jdbc.count(
                        dataSource,
                        "select count(*) from qw_post where site_id = ? and content like ?",
                        site.value(),
                        "<p>%</p><img class=\"wp-image-" + SEEDED + "\" src=\"" + now + "\">"))
                .isEqualTo(count);
        assertThat(Jdbc.strings(dataSource, "select content from qw_post where id = ?", SEEDED + 49_999))
                .containsExactly("<p>49999</p><img class=\"wp-image-" + SEEDED + "\" src=\"" + now + "\">");
        assertThat(fixupProblems(status)).isEmpty();
    }

    @Test
    void aParentChainTenThousandDeep() throws Exception {
        // every page names the next as its parent, which came later: ten thousand marks, one chain
        int depth = 10_000;
        String source = "http://deep.example.test";
        steps.items(context -> {
            List<FixupWorld.SeedPost> posts = new ArrayList<>(depth);
            List<FixupWorld.SeedRow> rows = new ArrayList<>(depth);
            for (int i = 1; i <= depth; i++) {
                posts.add(new FixupWorld.SeedPost(SEEDED + i, "page", "publish", "Page " + i, "", null));
                rows.add(new FixupWorld.SeedRow(
                        "post",
                        Integer.toString(i),
                        SEEDED + i,
                        true,
                        null,
                        i < depth ? "{\"parent\":" + (i + 1) + "}" : null));
            }
            FixupWorld.posts(dataSource, site, posts);
            FixupWorld.rows(dataSource, site, source, context.id().value(), rows);
        });

        ImportStatus status = run(ItemWorld.export(source), Duration.ofMinutes(5), false);

        assertThat(status.counts()).containsEntry("post_parents_set", depth - 1L);
        assertThat(Jdbc.count(
                        dataSource,
                        "select count(*) from qw_post where site_id = ? and parent_id = id + 1",
                        site.value()))
                .isEqualTo(depth - 1L);
        assertThat(FixupWorld.pending(dataSource, site)).isEmpty();
        assertThat(fixupProblems(status)).isEmpty();
    }

    @Test
    void tenThousandChildrenUnderADeepChain() throws Exception {
        // a chain five thousand deep that the items phase had linked, and ten thousand pages that came before it and
        // name its lowest page: each of them asks whether it is above that page
        int depth = 5_000;
        int children = 10_000;
        String source = "http://under.example.test";
        steps.items(context -> {
            List<FixupWorld.SeedPost> chain = new ArrayList<>(depth);
            List<FixupWorld.SeedPost> below = new ArrayList<>(children);
            List<FixupWorld.SeedRow> rows = new ArrayList<>(depth + children);
            for (int i = 1; i <= children; i++) {
                below.add(new FixupWorld.SeedPost(SEEDED + depth + i, "page", "publish", "Child " + i, "", null));
                rows.add(new FixupWorld.SeedRow(
                        "post",
                        Integer.toString(depth + i),
                        SEEDED + depth + i,
                        true,
                        null,
                        "{\"parent\":" + depth + "}"));
            }
            for (int i = 1; i <= depth; i++) {
                chain.add(new FixupWorld.SeedPost(
                        SEEDED + i, "page", "publish", "Link " + i, "", i == 1 ? null : SEEDED + i - 1));
                rows.add(new FixupWorld.SeedRow("post", Integer.toString(i), SEEDED + i, true, null, null));
            }
            FixupWorld.posts(dataSource, site, chain);
            FixupWorld.posts(dataSource, site, below);
            FixupWorld.rows(dataSource, site, source, context.id().value(), rows);
        });

        ImportStatus status = run(ItemWorld.export(source), Duration.ofMinutes(6), false);

        assertThat(status.counts()).containsEntry("post_parents_set", (long) children);
        assertThat(Jdbc.count(
                        dataSource,
                        "select count(*) from qw_post where site_id = ? and parent_id = ?",
                        site.value(),
                        SEEDED + depth))
                .isEqualTo(children);
        assertThat(fixupProblems(status)).isEmpty();
    }

    @Test
    void aChainTooLongToFollow() throws Exception {
        // a chain the items phase had linked, deeper than the fix-ups follow, and three pages that name its lowest
        // page: whether one of them is above that page cannot be seen
        int depth = 20_010;
        String source = "http://endless.example.test";
        steps.items(context -> {
            List<FixupWorld.SeedPost> posts = new ArrayList<>(depth + 3);
            List<FixupWorld.SeedRow> rows = new ArrayList<>(depth + 3);
            for (int i = 1; i <= depth; i++) {
                posts.add(new FixupWorld.SeedPost(
                        SEEDED + i, "page", "publish", "Link " + i, "", i == 1 ? null : SEEDED + i - 1));
                rows.add(new FixupWorld.SeedRow("post", Integer.toString(i), SEEDED + i, true, null, null));
            }
            for (int i = 1; i <= 3; i++) {
                posts.add(new FixupWorld.SeedPost(SEEDED + depth + i, "page", "publish", "Child " + i, "", null));
                rows.add(new FixupWorld.SeedRow(
                        "post",
                        Integer.toString(depth + i),
                        SEEDED + depth + i,
                        true,
                        null,
                        "{\"parent\":" + depth + "}"));
            }
            FixupWorld.posts(dataSource, site, posts);
            FixupWorld.rows(dataSource, site, source, context.id().value(), rows);
        });

        ImportStatus status = run(ItemWorld.export(source), Duration.ofMinutes(3), false);

        assertThat(Jdbc.count(
                        dataSource,
                        "select count(*) from qw_post where site_id = ? and parent_id = ?",
                        site.value(),
                        SEEDED + depth))
                .isZero();
        assertThat(fixupProblems(status))
                .extracting(ImportProblem::code, problem -> problem.item().orElse(""))
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("post_parent_failed", Long.toString(SEEDED + depth + 1)),
                        org.assertj.core.groups.Tuple.tuple("post_parent_failed", Long.toString(SEEDED + depth + 2)),
                        org.assertj.core.groups.Tuple.tuple("post_parent_failed", Long.toString(SEEDED + depth + 3)));
        assertThat(fixupProblems(status).get(0).message())
                .isEqualTo("The parent of the post " + (SEEDED + depth + 1) + " was not set: to see whether it would"
                        + " be its own ancestor, more than 20000 posts above it would have to be read.");
        assertThat(FixupWorld.pending(dataSource, site)).isEmpty();
        assertThat(status.counts()).doesNotContainKey("post_parents_set");
    }

    @Test
    void aMarkedPostThatWasMovedSince() throws Exception {
        // a chain Top <- Middle <- Low, and a pair Root <- Leaf. Three marks, in this order: Waiting goes under Low;
        // Middle, which has a parent although it is marked (someone moved it since), goes under Leaf; Root goes
        // under Waiting. After the second, Waiting's chain ends at Root, so the third would close a ring.
        String source = "http://moved.example.test";
        steps.items(context -> {
            FixupWorld.posts(
                    dataSource,
                    site,
                    List.of(
                            new FixupWorld.SeedPost(SEEDED + 1, "page", "publish", "Top", "", null),
                            new FixupWorld.SeedPost(SEEDED + 2, "page", "publish", "Middle", "", SEEDED + 1),
                            new FixupWorld.SeedPost(SEEDED + 3, "page", "publish", "Low", "", SEEDED + 2),
                            new FixupWorld.SeedPost(SEEDED + 4, "page", "publish", "Root", "", null),
                            new FixupWorld.SeedPost(SEEDED + 5, "page", "publish", "Leaf", "", SEEDED + 4),
                            new FixupWorld.SeedPost(SEEDED + 6, "page", "publish", "Waiting", "", null)));
            FixupWorld.rows(
                    dataSource,
                    site,
                    source,
                    context.id().value(),
                    List.of(
                            new FixupWorld.SeedRow("post", "6", SEEDED + 6, true, null, "{\"parent\":3}"),
                            new FixupWorld.SeedRow("post", "2", SEEDED + 2, true, null, "{\"parent\":5}"),
                            new FixupWorld.SeedRow("post", "4", SEEDED + 4, true, null, "{\"parent\":6}"),
                            new FixupWorld.SeedRow("post", "1", SEEDED + 1, true, null, null),
                            new FixupWorld.SeedRow("post", "3", SEEDED + 3, true, null, null),
                            new FixupWorld.SeedRow("post", "5", SEEDED + 5, true, null, null)));
        });

        ImportStatus status = run(ItemWorld.export(source), Duration.ofMinutes(1), false);

        Map<Long, ItemWorld.Post> stored = ItemWorld.posts(dataSource, site);
        assertThat(stored.get(SEEDED + 6).parent()).isEqualTo(SEEDED + 3);
        assertThat(stored.get(SEEDED + 2).parent()).isEqualTo(SEEDED + 5);
        assertThat(stored.get(SEEDED + 4).parent()).isNull();
        assertThat(fixupProblems(status))
                .containsExactly(ImportProblem.about(
                        "post_parent_loop",
                        "Root",
                        "The parent of “Root” was not set: the post would be its own ancestor."));
        assertThat(status.counts()).containsEntry("post_parents_set", 2L);
        assertThat(FixupWorld.pending(dataSource, site)).isEmpty();
    }

    @Test
    void ringsOfParents() throws Exception {
        // three pages in a ring and a ring of a thousand: in each, every page names the next and the last names the
        // first
        List<CharSequence> items = new ArrayList<>();
        ring(items, "page", 100, 3);
        ring(items, "post", 2_000, 1_000);
        // a page that names a page of the first ring, and one that names a page nobody has
        items.add(ItemWorld.item(900L, "page", "publish", "Outside", "x", ItemWorld.parent(101)));
        items.add(ItemWorld.item(901L, "page", "publish", "Lost", "x", ItemWorld.parent(77_777)));
        ImportSource export = ItemWorld.export("http://rings.example.test", items.toArray(CharSequence[]::new));

        ImportStatus status = run(export, Duration.ofMinutes(2), false);

        // no page is its own ancestor: from each, the way up ends
        Map<Long, ItemWorld.Post> stored = ItemWorld.posts(dataSource, site);
        assertThat(stored).hasSize(3 + 1_000 + 2);
        for (ItemWorld.Post post : stored.values()) {
            Set<Long> seen = new HashSet<>();
            Long current = post.id();
            while (current != null) {
                assertThat(seen.add(current))
                        .as("the way up from %d", post.id())
                        .isTrue();
                current = stored.get(current).parent();
            }
        }
        // each ring lacks one link, the one that would have closed it, and that is told
        assertThat(stored.values().stream().filter(post -> post.parent() == null))
                .extracting(ItemWorld.Post::title)
                .containsExactlyInAnyOrder("Ring 100 page 2", "Ring 2000 page 999", "Lost");
        assertThat(fixupProblems(status))
                .containsExactly(
                        ImportProblem.about(
                                "post_parent_loop",
                                "Ring 100 page 2",
                                "The parent of “Ring 100 page 2” was not set: the post would be its own ancestor."),
                        ImportProblem.about(
                                "post_parent_loop",
                                "Ring 2000 page 999",
                                "The parent of “Ring 2000 page 999” was not set: the post would be its own"
                                        + " ancestor."));
        assertThat(stored.get(900L).parent()).isEqualTo(101L);
        assertThat(status.counts()).containsEntry("post_parents_set", 1L + 998L);
        assertThat(FixupWorld.pending(dataSource, site)).isEmpty();
    }

    /** Posts {@code first} to {@code first + size - 1}: each names the next, the last names the first. */
    private static void ring(List<CharSequence> items, String type, long first, int size) {
        for (int i = 1; i <= size; i++) {
            long parent = i == size ? first : first + i;
            items.add(ItemWorld.item(
                    first + i - 1, type, "publish", "Ring " + first + " page " + i, "x", ItemWorld.parent(parent)));
        }
    }

    @Test
    void featuredImagesThatAreNoImages() throws Exception {
        ImportSource export = ItemWorld.export(
                "http://images.example.test",
                ItemWorld.item(300L, "Shows a page", ItemWorld.meta("_thumbnail_id", "310")),
                ItemWorld.item(301L, "Shows a block", ItemWorld.meta("_thumbnail_id", "311")),
                ItemWorld.item(302L, "Shows a menu item", ItemWorld.meta("_thumbnail_id", "312")),
                ItemWorld.item(303L, "Shows a product", ItemWorld.meta("_thumbnail_id", "313")),
                ItemWorld.item(304L, "Shows nothing", ItemWorld.meta("_thumbnail_id", "99999999999")),
                ItemWorld.item(305L, "Shows a file that is gone", ItemWorld.meta("_thumbnail_id", "314")),
                ItemWorld.item(310L, "page", "publish", "A page", "x", ""),
                ItemWorld.item(311L, "wp_block", "publish", "A block", "x", ""),
                ItemWorld.item(312L, "nav_menu_item", "publish", "A menu item", "x", ""),
                ItemWorld.item(313L, "product", "publish", "A product", "x", ""),
                AttachmentWorld.attachment(314L, "Gone", SERVER.url("/wp-content/uploads/missing/gone.png"), null, ""));

        ImportStatus status = run(export, Duration.ofMinutes(1), true);

        Map<Long, ItemWorld.Post> stored = ItemWorld.posts(dataSource, site);
        // whatever the import has for the id is set, as WordPress sets it
        assertThat(stored.get(300L).meta()).isEqualTo(TermWorld.json("{\"_thumbnail_id\":[310]}"));
        assertThat(stored.get(301L).meta()).isEqualTo(TermWorld.json("{\"_thumbnail_id\":[311]}"));
        // an attachment whose file could not be fetched is a post all the same
        assertThat(stored.get(305L).meta()).isEqualTo(TermWorld.json("{\"_thumbnail_id\":[314]}"));
        assertThat(stored.get(314L).type()).isEqualTo("attachment");
        // what the import left out, or never saw, is no image
        assertThat(stored.get(302L).meta()).isEqualTo(TermWorld.json("{}"));
        assertThat(stored.get(303L).meta()).isEqualTo(TermWorld.json("{}"));
        assertThat(stored.get(304L).meta()).isEqualTo(TermWorld.json("{}"));
        assertThat(status.counts()).containsEntry("featured_images_set", 3L);
        assertThat(FixupWorld.pending(dataSource, site)).isEmpty();
        assertThat(status.problems()).noneMatch(problem -> problem.code().equals("post_thumbnail_failed"));
    }

    @Test
    void aPostWithTenThousandImages() throws Exception {
        int images = 10_000;
        String source = "http://gallery.example.test";
        String old = source + "/wp-content/uploads/2019/03/img-";
        String now = "http://new.example.test/wp-content/uploads/2019/03/pic-";
        StringBuilder content = new StringBuilder("<!-- wp:gallery {\"ids\":[");
        for (int i = 1; i <= images; i++) {
            content.append(i == 1 ? "" : ",").append(i);
        }
        content.append("]} -->\n<figure class=\"wp-block-gallery\">");
        for (int i = 1; i <= images; i++) {
            content.append("<img src=\"")
                    .append(old)
                    .append(i)
                    .append("-150x150.png\" data-id=\"")
                    .append(i)
                    .append("\" class=\"wp-image-")
                    .append(i)
                    .append("\"/>");
        }
        content.append("</figure>\n<!-- /wp:gallery -->\n[gallery ids=\"");
        for (int i = 1; i <= images; i++) {
            content.append(i == 1 ? "" : ",").append(i);
        }
        content.append("\"]");
        steps.items(context -> {
            List<FixupWorld.SeedPost> posts = new ArrayList<>(images + 1);
            List<FixupWorld.SeedRow> rows = new ArrayList<>(images + 1);
            for (int i = 1; i <= images; i++) {
                posts.add(new FixupWorld.SeedPost(SEEDED + i, "attachment", "inherit", "Image " + i, "", null));
                rows.add(new FixupWorld.SeedRow(
                        "post",
                        Integer.toString(i),
                        SEEDED + i,
                        true,
                        "{\"urls\":[\"" + old + i + ".png\"],\"url\":\"" + now + i + ".png\"}",
                        null));
            }
            posts.add(new FixupWorld.SeedPost(SEEDED, "post", "publish", "Gallery", content.toString(), null));
            rows.add(new FixupWorld.SeedRow("post", "20000", SEEDED, true, null, null));
            FixupWorld.posts(dataSource, site, posts);
            FixupWorld.rows(dataSource, site, source, context.id().value(), rows);
        });

        ImportStatus status = run(ItemWorld.export(source), Duration.ofSeconds(90), false);

        String stored = ItemWorld.post(dataSource, site, "Gallery").content();
        StringBuilder expected = new StringBuilder("<!-- wp:gallery {\"ids\":[");
        for (int i = 1; i <= images; i++) {
            expected.append(i == 1 ? "" : ",").append(SEEDED + i);
        }
        expected.append("]} -->\n<figure class=\"wp-block-gallery\">");
        for (int i = 1; i <= images; i++) {
            expected.append("<img src=\"")
                    .append(now)
                    .append(i)
                    .append("-150x150.png\" data-id=\"")
                    .append(SEEDED + i)
                    .append("\" class=\"wp-image-")
                    .append(SEEDED + i)
                    .append("\"/>");
        }
        expected.append("</figure>\n<!-- /wp:gallery -->\n[gallery ids=\"");
        for (int i = 1; i <= images; i++) {
            expected.append(i == 1 ? "" : ",").append(SEEDED + i);
        }
        expected.append("\"]");
        assertThat(stored).isEqualTo(expected.toString());
        assertThat(status.counts()).containsEntry("posts_rewritten", 1L);
        assertThat(fixupProblems(status)).isEmpty();
    }

    @Test
    void aNewAddressThatCannotBeWrittenIsReported() throws Exception {
        // the new URL of the first attachment holds a quote: nothing is written for it, and its names stay its own,
        // so the entry of the scaled upload beside it does not take its generated sizes
        String source = "http://refused.example.test";
        String old = source + "/wp-content/uploads/2019/03/";
        String now = "http://new.example.test/wp-content/uploads/2019/03/";
        String content = "<img src=\"" + old + "a.png\"><img src=\"" + old + "a-300x200.png\"><img src=\"" + old
                + "a-scaled.png\"><img src=\"" + old + "b-300x200.png\"><img src=\"" + old + "b-scaled.png\">";
        steps.items(context -> {
            FixupWorld.posts(
                    dataSource,
                    site,
                    List.of(
                            new FixupWorld.SeedPost(SEEDED + 1, "attachment", "inherit", "A", "", null),
                            new FixupWorld.SeedPost(SEEDED + 2, "attachment", "inherit", "A scaled", "", null),
                            new FixupWorld.SeedPost(SEEDED + 3, "attachment", "inherit", "B scaled", "", null),
                            new FixupWorld.SeedPost(SEEDED + 4, "post", "publish", "Shows", content, null)));
            FixupWorld.rows(
                    dataSource,
                    site,
                    source,
                    context.id().value(),
                    List.of(
                            new FixupWorld.SeedRow(
                                    "post",
                                    "1",
                                    SEEDED + 1,
                                    true,
                                    "{\"urls\":[\"" + old + "a.png\"],\"url\":\"" + now + "a\\\" onload=\\\"x.png\"}",
                                    null),
                            new FixupWorld.SeedRow(
                                    "post",
                                    "2",
                                    SEEDED + 2,
                                    true,
                                    "{\"urls\":[\"" + old + "a-scaled.png\"],\"url\":\"" + now + "a-scaled-1.png\"}",
                                    null),
                            new FixupWorld.SeedRow(
                                    "post",
                                    "3",
                                    SEEDED + 3,
                                    true,
                                    "{\"urls\":[\"" + old + "b-scaled.png\"],\"url\":\"" + now + "b-scaled-1.png\"}",
                                    null),
                            new FixupWorld.SeedRow("post", "4", SEEDED + 4, true, null, null)));
        });

        ImportStatus status = run(ItemWorld.export(source), Duration.ofMinutes(1), false);

        assertThat(ItemWorld.post(dataSource, site, "Shows").content())
                .isEqualTo("<img src=\"" + old + "a.png\"><img src=\"" + old + "a-300x200.png\"><img src=\"" + now
                        + "a-scaled-1.png\"><img src=\"" + now + "b-scaled-1-300x200.png\"><img src=\"" + now
                        + "b-scaled-1.png\">");
        assertThat(fixupProblems(status))
                .containsExactly(ImportProblem.about(
                        "attachment_url_refused",
                        now + "a\" onload=\"x.png",
                        "The address " + now + "a\" onload=\"x.png of an imported file cannot be written into posts:"
                                + " links to " + old + "a.png stay as they are."));
    }

    @Test
    void markupBuiltToSlipThroughTheRewrite() throws Exception {
        // two attachments with files, and posts that put their URLs and ids where a careless replace would open an
        // attribute or a tag; the importing user's saves are filtered
        String source = "http://slip.example.test";
        String a = SERVER.url("/wp-content/uploads/x/slip-a.png");
        String b = SERVER.url("/kind/png/slip%22onload%3D%22x.png");
        String quoted = SERVER.url("/kind/png/sl'ip(b).png");
        List<String> hostile = List.of(
                "<img src=\"" + a + "\"><img src='" + a + "' onerror='alert(1)'><img src=" + a + " onload=alert(1)>",
                "<a href=\"" + a + "&quot; onmouseover=&quot;alert(1)\">x</a> " + a + "\"><script>alert(1)</script>",
                "<a href=\"javascript:" + a + "\">x</a><a href=\"" + a + "#\" onclick=\"x\">y</a>",
                "<!-- wp:image {\"id\":701,\"url\":\"" + a
                        + "\\u0022 onload=\\u0022alert(1)\"} -->\n<figure><img src=\"" + a
                        + "\" class=\"wp-image-701\" onload=\"alert(1)\"/></figure>\n<!-- /wp:image -->",
                "<!-- wp:image {\"id\":701,\"url\":\"" + a.replace("/", "\\/")
                        + "--><script>alert(1)</script>\"} -->\n<img src=\"" + a + "\">\n<!-- /wp:image -->",
                "<img class=\"wp-image-701&quot; onload=&quot;alert(1)\" src=\"" + a + "\">"
                        + "<img class='wp-image-701' data-id='701\" onerror=\"alert(1)' src=\"" + b + "\">",
                "[gallery ids=\"701,702\" onclick=\"alert(1)\"] [gallery ids='701\"><script>alert(1)</script>']"
                        + " [gallery ids=701<script>alert(1)</script>]",
                "<p style=\"background:url(" + a + ")\">x</p><div title=\"" + a + "\">" + a + "<!-- " + a
                        + " --></div><textarea>" + a + "</textarea>",
                a.replace(".png", "-150x150.png") + "<b onclick=\"x\">" + a + ".</b> " + a + "-150x150.png " + b + " "
                        + quoted,
                "<img src=\"" + a.replace("://", ":&#47;&#47;") + "\"><img src=\"" + a.replace("slip-a", "slip-a%22")
                        + "\">");
        List<CharSequence> items = new ArrayList<>();
        items.add(AttachmentWorld.attachment(701L, "Slip a", a, a + "\"><script>alert(1)</script>", ""));
        items.add(AttachmentWorld.attachment(702L, "Slip b", b, null, ""));
        items.add(AttachmentWorld.attachment(703L, "Slip c", quoted, null, ""));
        for (int i = 0; i < hostile.size(); i++) {
            items.add(ItemWorld.item(
                    800L + i,
                    "post",
                    "publish",
                    "Hostile " + i,
                    hostile.get(i),
                    "<excerpt:encoded>" + ItemWorld.cdata(hostile.get(i)) + "</excerpt:encoded>"));
        }
        // the ids of the two attachments are taken by posts of another site, so each id in the text has another to
        // follow
        FixupWorld.posts(
                dataSource,
                TestData.MAIN,
                List.of(
                        new FixupWorld.SeedPost(701, "post", "draft", "taken", "", null),
                        new FixupWorld.SeedPost(702, "post", "draft", "taken", "", null)));

        ImportStatus status =
                run(ItemWorld.export(source, items.toArray(CharSequence[]::new)), Duration.ofMinutes(1), true);

        Map<String, ItemWorld.Row> rows = ItemWorld.rows(dataSource, site);
        long newA = rows.get("701").post();
        long newB = rows.get("702").post();
        assertThat(newA).isNotEqualTo(701);
        assertThat(newB).isNotEqualTo(702);
        Map<Long, ItemWorld.Post> stored = ItemWorld.posts(dataSource, site);
        String uploads =
                ItemWorld.siteUrl(dataSource, site) + "/wp-content/uploads/sites/" + site.value() + "/2020/01/";
        assertThat(AttachmentWorld.files(site)).contains("2020/01/slip-a.png");
        SaveFilters filtered = new SaveFilters(true, true);
        int rewritten = 0;
        for (int i = 0; i < hostile.size(); i++) {
            ItemWorld.Post post = stored.get(800L + i);
            assertThat(post).as("the post %d", i).isNotNull();
            // what the save filters make of the rewritten text is that text: the rewrite added nothing they remove
            assertThat(sanitizer.content(post.content(), filtered))
                    .as("the content of post %d", i)
                    .isEqualTo(post.content());
            assertThat(sanitizer.excerpt(post.excerpt(), filtered))
                    .as("the excerpt of post %d", i)
                    .isEqualTo(post.excerpt());
            for (String text : List.of(post.content(), post.excerpt())) {
                assertThat(text).as("a text of post %d", i).doesNotContain("<script");
                HtmlTagProcessor tags = new HtmlTagProcessor(text);
                while (tags.nextTag()) {
                    assertThat(tags.getAttributeNamesWithPrefix("on"))
                            .as("the event handlers of a %s in post %d", tags.getTag(), i)
                            .isEmpty();
                    String link = tags.getAttribute("href");
                    assertThat(link == null ? "" : link)
                            .as("a link of post %d", i)
                            .doesNotStartWith("javascript:");
                }
            }
            if (post.content().contains(uploads + "slip-a")) {
                rewritten++;
            }
            LOG.infof("hostile post %d is stored as: %s", i, post.content());
        }
        // the rewrite did happen: the uses of the first attachment's URL name its new file, and its id is followed
        assertThat(stored.get(800L).content()).startsWith("<img src=\"" + uploads + "slip-a.png\">");
        // a generated size follows its file; a longer name that only starts like the file's is another file's
        assertThat(stored.get(808L).content())
                .startsWith(uploads + "slip-a-150x150.png<b>" + uploads + "slip-a.png.</b> " + a + "-150x150.png "
                        + uploads + "slip22onload3D22x.png ");
        assertThat(stored.get(803L).content())
                .contains("\"id\":" + newA + ",")
                .contains("class=\"wp-image-" + newA + "\"");
        assertThat(rewritten).isGreaterThanOrEqualTo(7);
        assertThat(status.counts().get("posts_rewritten")).isGreaterThanOrEqualTo(7);
        assertThat(newB).isPositive();
    }

    /** The problems of a job but those of its authors: in a network the importer here may not create users. */
    private static List<ImportProblem> fixupProblems(ImportStatus status) {
        return status.problems().stream()
                .filter(problem -> !problem.code().startsWith("author_"))
                .toList();
    }

    /** Imports {@code export} and answers how the job ended: done, within {@code limit}. */
    private ImportStatus run(ImportSource export, Duration limit, boolean fetch) throws Exception {
        long started = System.nanoTime();
        ImportId id = Identities.onSite(
                site,
                Identities.user(importer),
                () -> imports.start(
                        site,
                        export,
                        new ImportOptions(fetch, false, true, Map.of(), Optional.empty(), Optional.empty())));
        assertThat(TermWorld.awaitEnd(dataSource, id, limit))
                .as("the state of import %s after %s: %s", id.value(), limit, AuthorWorld.jobRow(dataSource, id))
                .isEqualTo("DONE");
        Duration took = Duration.ofNanos(System.nanoTime() - started);
        LOG.infof("import %d took %d ms of the %d ms it may take", id.value(), took.toMillis(), limit.toMillis());
        assertThat(took).isLessThan(limit);
        Optional<ImportStatus> status = Identities.onSite(site, Identities.user(importer), () -> imports.status(id));
        assertThat(status).isPresent();
        return status.get();
    }
}
