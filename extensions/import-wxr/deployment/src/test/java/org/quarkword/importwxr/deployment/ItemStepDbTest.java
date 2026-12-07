package org.quarkword.importwxr.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.IntNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.importwxr.ImportId;
import org.quarkword.importwxr.ImportOptions;
import org.quarkword.importwxr.ImportProblem;
import org.quarkword.importwxr.ImportSource;
import org.quarkword.importwxr.ImportStatus;
import org.quarkword.importwxr.WxrImports;
import org.quarkword.importwxr.runtime.ImportWorker;
import org.quarkword.posts.MetaKeyDefinition;
import org.quarkword.posts.MetaKeyProvider;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostType;
import org.quarkword.posts.PostTypes;
import org.quarkword.posts.Posts;
import org.quarkword.taxonomy.Taxonomy;
import org.quarkword.taxonomy.TermChanges;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;

/**
 * The items phase on a single site, where the importing administrator's content is not filtered: the fixture export
 * against WordPress's recorded imports of it, into a site set up as WordPress's was (a post that holds the id 10, a
 * post titled Dup, the tag t1). Attachments are not fetched here: each is a post without a file. Batches hold seven
 * items, so the export spans
 * several.
 */
class ItemStepDbTest {

    @Taxonomy(key = "genre", objectTypes = "post", hierarchical = true)
    static class Genre {}

    /** A type whose posts an administrator may not create: its capabilities are its own. */
    @PostType(
            key = "book",
            capabilityType = "book",
            supports = {"title", "editor"})
    static class Book {}

    /** Registers the post meta key {@code rating}: a whole number, stored as a number; anything else is refused. */
    @ApplicationScoped
    public static class Ratings implements MetaKeyProvider {
        @Override
        public List<MetaKeyDefinition> metaKeys(PostTypes types) {
            return List.of(MetaKeyDefinition.builder("rating")
                    .subtype("post")
                    .type("integer")
                    .sanitizer((value, context) -> {
                        if (!value.isTextual() || !value.asText().chars().allMatch(c -> c >= '0' && c <= '9')) {
                            throw new IllegalArgumentException("not a rating");
                        }
                        return IntNode.valueOf(Integer.parseInt(value.asText()));
                    })
                    .build());
        }
    }

    /** The stub WordPress's recorded run with fetching wrote into content for the photo's URL, and the export's. */
    private static final String FETCHED_STUB = "http://127.0.0.1:8099/wp-content/uploads/2019/03/photo-1";

    private static final String EXPORT_STUB = "http://127.0.0.1:8099/old/wp-content/uploads/2019/03/photo";

    /** Inserts a post past the services: its id, then its site. */
    private static final String HELD_POST =
            "insert into qw_post (id, site_id, type, status, title, content, excerpt, created_at, modified_at,"
                    + " comment_status, ping_status, guid) values (?, ?, 'post', 'draft', 'held', '', '', "
                    + TestDb.now() + ", " + TestDb.now() + ", 'open', 'open', 'held')";

    @RegisterExtension
    static final QuarkusExtensionTest app = ImportWxrApp.with(
                    ItemStepDbTest.class,
                    Genre.class,
                    Book.class,
                    Ratings.class,
                    ItemPhaseSteps.class,
                    PostProbe.class,
                    ItemWorld.class,
                    TermWorld.class,
                    AuthorWorld.class,
                    AuthorWorld.Log.class)
            .overrideConfigKey("quarkword.import.batch-size", "7");

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    WxrImports imports;

    @Inject
    ImportWorker worker;

    @Inject
    FakeUserProvisioner idp;

    @Inject
    PostProbe probe;

    @Inject
    Posts posts;

    @Inject
    Terms terms;

    SiteId site;

    /** The importing user: an administrator of the site. */
    UserId importer;

    PostId existingTen;

    PostId dup;

    @BeforeEach
    void theSiteAsWordPressFoundIt() throws Exception {
        worker.startForTest();
        AuthorWorld.clean(dataSource);
        ItemWorld.clean(dataSource);
        idp.reset();
        probe.reset();
        importer = AuthorWorld.profile(dataSource, "importer", null);
        // on a single site the administrator of its one site creates users
        TestData.member(dataSource, TestData.MAIN, importer, "[\"administrator\"]");
        site = site();
        existingTen = asImporter(
                        site,
                        () -> posts.create(PostChanges.builder()
                                .title("Existing ten")
                                .status("publish")
                                .content("pre-existing post 10")
                                .importId(10)
                                .build()))
                .id();
        assertThat(existingTen.value()).isEqualTo(10);
        dup = asImporter(
                        site,
                        () -> posts.create(PostChanges.builder()
                                .title("Dup")
                                .status("publish")
                                .content("pre-existing dup")
                                .date(LocalDateTime.of(2015, 5, 5, 10, 0))
                                .build()))
                .id();
        asImporter(
                site,
                () -> terms.create(
                        "post_tag",
                        TermChanges.builder().name("T1 original").slug("t1").build()));
    }

    @AfterEach
    void noJobStaysActive() throws InterruptedException {
        probe.reset();
        idp.reset();
        worker.startForTest();
        AuthorWorld.awaitNoActiveJob(dataSource);
    }

    @Test
    void fixtureMain() throws Exception {
        ImportId id = run(site, AuthorWorld.fixture(), options(false, true));

        Map<Long, ItemWorld.Post> stored = ItemWorld.posts(dataSource, site);
        Map<String, ItemWorld.Row> rows = ItemWorld.rows(dataSource, site);
        JsonNode wordpress = AuthorWorld.wordpressRun();
        Map<Long, JsonNode> theirs = ItemWorld.wordpressPosts(wordpress);

        // every post keeps the id it had, as in WordPress
        List<Long> kept = List.of(100L, 101L, 102L, 103L, 104L, 105L, 109L, 110L, 112L, 113L, 114L, 115L, 116L, 300L);
        assertThat(stored.keySet()).containsAll(kept);
        assertThat(theirs.keySet()).containsAll(kept);
        for (long post : kept) {
            assertThat(rows.get(Long.toString(post))).as("the row of %d", post).satisfies(row -> {
                assertThat(row.post()).isEqualTo(post);
                assertThat(row.created()).isTrue();
                assertThat(row.job()).isEqualTo(id.value());
            });
        }
        // the id the site's own post holds stays that post's
        assertThat(stored.get(10L).title()).isEqualTo("Existing ten");
        assertThat(stored.get(10L).content()).isEqualTo("pre-existing post 10");

        // a page whose parent comes later in the export has none yet, and says which it waits for
        assertThat(stored.get(104L).parent()).isNull();
        assertThat(rows.get("104").pending()).isEqualTo(TermWorld.json("{\"parent\":105,\"text\":true}"));
        assertThat(theirs.get(104L).path("post_parent").asText()).isEqualTo("105");

        // the id written twice is imported once: the first item of the two
        assertThat(stored.get(116L).title()).isEqualTo("Empty");
        assertThat(stored.values()).noneMatch(post -> post.title().equals("Same id again"));
        assertThat(theirs.values())
                .noneMatch(post -> post.path("post_title").asText().equals("Same id again"));

        // the two items without an id get new ids, and a row each under a key of their own
        ItemWorld.Post zero = ItemWorld.post(dataSource, site, "Zero id");
        ItemWorld.Post zeroTwo = ItemWorld.post(dataSource, site, "Zero id two");
        assertThat(zero.id()).isNotEqualTo(zeroTwo.id()).isGreaterThan(300);
        assertThat(zero.content()).isEqualTo("zero id item");
        assertThat(rows.values())
                .filteredOn(row -> row.key().startsWith("noid:"))
                .extracting(ItemWorld.Row::post)
                .containsExactlyInAnyOrder(zero.id(), zeroTwo.id());

        // statuses are stored as WordPress stores them
        assertThat(stored.get(101L).status())
                .isEqualTo("future")
                .isEqualTo(theirs.get(101L).path("post_status").asText());
        assertThat(stored.get(110L).status())
                .isEqualTo("weird")
                .isEqualTo(theirs.get(110L).path("post_status").asText());
        assertThat(stored.get(109L).status()).isEqualTo("pending");
        assertThat(stored.get(109L).slug()).isEqualTo("pending-slug");
        // a private post loses its password (the export has "secret")
        assertThat(stored.get(103L).status()).isEqualTo("private");
        assertThat(stored.get(103L).password())
                .isEqualTo("")
                .isEqualTo(theirs.get(103L).path("post_password").asText());
        // a draft without a GMT date keeps a floating date, and no slug
        assertThat(stored.get(102L).status()).isEqualTo("draft");
        assertThat(stored.get(102L).publishedAt()).isNull();
        assertThat(stored.get(102L).modifiedAt()).isEqualTo("2020-01-02 03:04:05");
        assertThat(stored.get(102L).slug()).isEmpty();
        assertThat(theirs.get(102L).path("post_date_gmt").asText()).isEqualTo("0000-00-00 00:00:00");

        // only the sticky item is sticky
        assertThat(stored.values().stream().filter(ItemWorld.Post::sticky).map(ItemWorld.Post::id))
                .containsExactly(100L);
        assertThat(wordpress.path("sticky").toString()).isEqualTo("[100]");

        // every type the site has is imported
        assertThat(stored.get(113L).type()).isEqualTo("wp_block");
        assertThat(stored.get(114L).type()).isEqualTo("wp_navigation");
        assertThat(stored.get(104L).type()).isEqualTo("page");
        assertThat(stored.get(104L).menuOrder()).isEqualTo(3);

        // the author is the user the item's creator was mapped to; a creator nobody is mapped for is the importer
        assertThat(stored.get(100L).author())
                .isEqualTo(AuthorWorld.created(dataSource, "alice").value());
        assertThat(stored.get(101L).author())
                .isEqualTo(AuthorWorld.created(dataSource, "bob").value());
        assertThat(stored.get(112L).author()).isEqualTo(importer.value());
        assertThat(stored.get(110L).author()).isEqualTo(importer.value());

        // the terms of an item replace the default category; a missing one is created from name and slug
        assertThat(ItemWorld.terms(dataSource, 100))
                .containsExactly(
                        "category/brand-new",
                        "category/news",
                        "genre/rock",
                        "post_format/post-format-gallery",
                        "post_tag/t1",
                        "post_tag/t3");
        // WordPress has the same and the menu, which is left out here
        List<String> theirTerms = new ArrayList<>(ItemWorld.wordpressTerms(wordpress, 100));
        assertThat(theirTerms.remove("nav_menu/main")).isTrue();
        assertThat(ItemWorld.terms(dataSource, 100)).isEqualTo(theirTerms);
        // a post without categories has the default one, a page has none
        assertThat(ItemWorld.terms(dataSource, 101)).containsExactly("category/uncategorized");
        assertThat(ItemWorld.terms(dataSource, 104)).isEmpty();
        // the terms created for an item have their rows
        Map<String, TermWorld.Row> termRows = TermWorld.rows(dataSource, site);
        Map<String, TermWorld.Term> storedTerms = TermWorld.terms(dataSource, site);
        assertThat(storedTerms.get("category/brand-new").name()).isEqualTo("Brand New");
        assertThat(storedTerms.get("post_tag/t3").name()).isEqualTo("T3 via tag domain");
        assertThat(termRows.get("category:slug:brand-new"))
                .isEqualTo(new TermWorld.Row(
                        "category:slug:brand-new",
                        storedTerms.get("category/brand-new").id(),
                        true,
                        null));
        assertThat(termRows.get("post_tag:slug:t3").term())
                .isEqualTo(storedTerms.get("post_tag/t3").id());
        assertThat(termRows.get("post_tag:slug:dup-tag").created()).isTrue();

        ImportStatus status = status(site, id);
        assertThat(status.counts())
                .containsEntry("posts_created", 16L)
                .containsEntry("posts_existing", 1L)
                // seven by their definitions, three by the items that name them
                .containsEntry("terms_created", 10L)
                // files are not fetched: every attachment is a post of its own, without one
                .containsEntry("attachments_without_file", 11L);
        assertThat(status.counts()).doesNotContainKeys("posts_mapped", "posts_failed", "attachments_created");
        // WordPress inserted as many posts
        assertThat(wordpress.path("hooks").path("wp_import_insert_post").asInt())
                .isEqualTo(16);
        assertThat(status.skipped())
                .containsOnly(
                        // the definition of each, and the item that names it
                        Map.entry("nav_menu", 2L),
                        Map.entry("unknown_taxonomy:mystery", 2L),
                        Map.entry("comments", 7L),
                        Map.entry("unknown_type:product", 1L),
                        Map.entry("auto_draft", 1L),
                        Map.entry("duplicate_id", 1L),
                        Map.entry("nav_menu_item", 10L));
        // the lines WordPress prints for the same items
        assertThat(status.problems())
                .filteredOn(problem -> !problem.code().startsWith("author_"))
                .containsExactly(
                        ImportProblem.about("term_failed", "X", "Failed to import mystery X"),
                        ImportProblem.about("term_failed", "X", "Failed to import mystery X"),
                        ImportProblem.about(
                                "post_invalid_type",
                                "Product",
                                "Failed to import “Product”: Invalid post type product"),
                        ImportProblem.about("post_exists", "Dup", "Post “Dup” already exists."));
        assertThat(ItemWorld.wordpressLines(wordpress))
                .containsSubsequence(
                        "Failed to import mystery X",
                        "Failed to import mystery X",
                        "Failed to import “Product”: Invalid post type product",
                        "Post “Dup” already exists.");
        // every item is done
        assertThat(status.total()).isEqualTo(41);
        // the two posts the site had, the sixteen created, and the eleven attachment posts
        assertThat(Jdbc.count(dataSource, "select count(*) from qw_post where site_id = ?", site.value()))
                .isEqualTo(29);
    }

    @Test
    void postsAgainstWordPress() throws Exception {
        run(site, AuthorWorld.fixture(), options(false, true));

        // WordPress's import of the export without fetching: every post it made is here, field by field
        JsonNode wordpress = ItemWorld.wordpress("r5");
        Map<Long, ItemWorld.Post> stored = ItemWorld.posts(dataSource, site);
        int compared = 0;
        for (JsonNode theirs : wordpress.path("posts")) {
            String type = theirs.path("post_type").asText();
            String title = theirs.path("post_title").asText();
            if (type.equals("nav_menu_item") || List.of("Existing ten", "Dup").contains(title)) {
                continue;
            }
            ItemWorld.Post ours = title.startsWith("Zero id")
                    ? ItemWorld.post(dataSource, site, title)
                    : stored.get(theirs.path("ID").asLong());
            assertThat(ours).as(title).isNotNull();
            assertThat(ours.type()).as(title).isEqualTo(type);
            assertThat(ours.status())
                    .as(title)
                    .isEqualTo(theirs.path("post_status").asText());
            assertThat(ours.title()).isEqualTo(title);
            assertThat(ours.content())
                    .as(title)
                    .isEqualTo(theirs.path("post_content").asText());
            assertThat(ours.excerpt())
                    .as(title)
                    .isEqualTo(theirs.path("post_excerpt").asText());
            assertThat(ours.slug()).as(title).isEqualTo(theirs.path("post_name").asText());
            assertThat(ours.password())
                    .as(title)
                    .isEqualTo(theirs.path("post_password").asText());
            assertThat(ours.commentStatus())
                    .as(title)
                    .isEqualTo(theirs.path("comment_status").asText());
            assertThat(ours.pingStatus())
                    .as(title)
                    .isEqualTo(theirs.path("ping_status").asText());
            assertThat(ours.menuOrder())
                    .as(title)
                    .isEqualTo(theirs.path("menu_order").asInt());
            assertThat(ours.guid()).as(title).isEqualTo(theirs.path("guid").asText());
            String gmt = theirs.path("post_date_gmt").asText();
            assertThat(ours.publishedAt()).as(title).isEqualTo(gmt.startsWith("0000") ? null : gmt);
            compared++;
        }
        assertThat(compared).isEqualTo(16);
    }

    @Test
    void post100Meta() throws Exception {
        run(site, AuthorWorld.fixture(), options(false, true));

        ItemWorld.Post post = ItemWorld.posts(dataSource, site).get(100L);
        long alice = AuthorWorld.created(dataSource, "alice").value();
        Map<String, ItemWorld.Row> rows = ItemWorld.rows(dataSource, site);
        long photo = rows.get("10").post();
        assertThat(post.meta())
                .isEqualTo(TermWorld.json("{\"_edit_last\":[" + alice + "],"
                        + "\"obj\":[{\"date\":\"2020-01-01\"}],"
                        + "\"arr\":[\"a:2:{s:1:\\\"a\\\";i:1;s:1:\\\"b\\\";s:5:\\\"x\\\\\\\"y\\\\z\\\";}\"],"
                        + "\"_wp_old_slug\":[\"old-hello\"],"
                        + "\"_wp_old_date\":[\"2019-12-31\"],"
                        + "\"plain\":[\"back\\\\slash 'q'\"],"
                        + "\"dup\":[\"1\",\"1\"],"
                        + "\"enclosure\":[\"http://127.0.0.1:8099/old/wp-content/uploads/2019/03/photo.png\\n123\\n"
                        + "image/png\\n\"],"
                        + "\"_wp_page_template\":[\"default\"],"
                        + "\"bad_ser\":[\"s:5:\\\"abc\\\";\"],"
                        // the featured image is the attachment's post, which is there although no file was fetched
                        + "\"_thumbnail_id\":[" + photo + "]}"));
        assertThat(photo).isNotEqualTo(10);
        // the keys WordPress's importer leaves out, and the row without a key
        assertThat(post.meta().has("_edit_lock")).isFalse();
        assertThat(post.meta().has("")).isFalse();
        assertThat(rows.get("100").pending()).isEqualTo(TermWorld.json("{\"text\":true}"));

        // WordPress holds the same rows, except the two it emptied; it imported no attachment, so its featured image
        // keeps the export's id, which names a post of its own
        JsonNode wordpress = ItemWorld.wordpress("r5");
        List<Map.Entry<String, String>> theirs = ItemWorld.wordpressMeta(wordpress, 100);
        assertThat(theirs)
                .extracting(Map.Entry::getKey, Map.Entry::getValue)
                .containsExactly(
                        Tuple.tuple("_thumbnail_id", "10"),
                        Tuple.tuple("obj", "O:8:\"stdClass\":1:{s:4:\"date\";s:10:\"2020-01-01\";}"),
                        Tuple.tuple("arr", ""),
                        Tuple.tuple("_wp_old_slug", "old-hello"),
                        Tuple.tuple("_wp_old_date", "2019-12-31"),
                        Tuple.tuple("plain", "back\\slash 'q'"),
                        Tuple.tuple("dup", "1"),
                        Tuple.tuple("dup", "1"),
                        Tuple.tuple(
                                "enclosure",
                                "http://127.0.0.1:8099/old/wp-content/uploads/2019/03/photo.png\n123\nimage/png\n"),
                        Tuple.tuple("_wp_page_template", "default"),
                        Tuple.tuple("bad_ser", ""));
        // with its author form WordPress stores the mapped author too
        assertThat(ItemWorld.wordpressMeta(AuthorWorld.wordpressRun(), 100))
                .extracting(Map.Entry::getKey, Map.Entry::getValue)
                .contains(Tuple.tuple("_edit_last", "2"));
    }

    @Test
    void dupGetsMetaAndTermsButNoDoubles() throws Exception {
        ImportId first = run(site, AuthorWorld.fixture(), options(false, true));

        // the post the site had is used: it gets the item's meta and tag, and keeps what it was
        Map<Long, ItemWorld.Post> stored = ItemWorld.posts(dataSource, site);
        ItemWorld.Post existing = stored.get(dup.value());
        assertThat(existing.content()).isEqualTo("pre-existing dup");
        assertThat(existing.meta()).isEqualTo(TermWorld.json("{\"dupmeta\":[\"v\"]}"));
        assertThat(existing.sticky()).isFalse();
        assertThat(ItemWorld.terms(dataSource, dup.value()))
                .containsExactly("category/uncategorized", "post_tag/dup-tag");
        assertThat(stored).doesNotContainKey(108L);
        assertThat(ItemWorld.rows(dataSource, site).get("108"))
                .isEqualTo(new ItemWorld.Row("108", dup.value(), false, null, first.value()));

        // a second import of the export leaves every mapped item alone
        ImportId second = run(site, AuthorWorld.fixture(), options(false, true));
        assertThat(ItemWorld.posts(dataSource, site)).isEqualTo(stored);
        ImportStatus again = status(site, second);
        // seventeen posts, one of them for both items that write the id 116, and the eleven attachments
        assertThat(again.counts()).containsEntry("posts_mapped", 29L);
        assertThat(again.counts()).doesNotContainKeys("posts_created", "posts_existing", "terms_created");
        assertThat(again.problems()).noneMatch(problem -> problem.code().equals("post_exists"));
        // an item without a post of its own is counted as the first time
        assertThat(again.skipped())
                .containsEntry("nav_menu_item", 10L)
                .containsEntry("unknown_type:product", 1L)
                .containsEntry("auto_draft", 1L);
        assertThat(again.skipped()).doesNotContainKeys("comments", "duplicate_id");

        // found again by title, date and type alone (the map is gone), every post gets no row it already holds
        Jdbc.update(dataSource, "delete from qw_import_map where site_id = ? and kind = 'post'", site.value());
        ImportId third = run(site, AuthorWorld.fixture(), options(false, true));
        Map<Long, ItemWorld.Post> after = ItemWorld.posts(dataSource, site);
        assertThat(after.get(dup.value()).meta()).isEqualTo(TermWorld.json("{\"dupmeta\":[\"v\"]}"));
        assertThat(after.get(100L).meta()).isEqualTo(stored.get(100L).meta());
        assertThat(ItemWorld.terms(dataSource, dup.value()))
                .containsExactly("category/uncategorized", "post_tag/dup-tag");
        ImportStatus found = status(site, third);
        // the floating draft and the two posts dated in a way no stored date equals are made again, as in WordPress
        assertThat(found.counts().get("posts_existing")).isGreaterThanOrEqualTo(14L);
        assertThat(after.values())
                .filteredOn(post -> post.title().equals("Dup"))
                .hasSize(1);
        assertThat(after.values())
                .filteredOn(post -> post.title().equals("Hello <em>World</em>"))
                .hasSize(1);

        // WordPress's second import doubled the rows
        JsonNode twice = ItemWorld.wordpress("r3");
        long theirDup = ItemWorld.wordpressPost(twice, "Dup").path("ID").asLong();
        assertThat(ItemWorld.wordpressMeta(twice, theirDup))
                .extracting(Map.Entry::getKey)
                .filteredOn("dupmeta"::equals)
                .hasSize(2);
        assertThat(ItemWorld.wordpressMeta(twice, 100))
                .extracting(Map.Entry::getKey)
                .filteredOn("_wp_old_slug"::equals)
                .hasSize(2);
    }

    @Test
    void anExistingPostIsNotMadeStickyAndKeepsWhatItIs() throws Exception {
        // an item with the title, date and type of the post the site has, sticky, with other content and a password
        String item = ItemWorld.item(
                        950L,
                        "post",
                        "private",
                        "Dup",
                        "the item's content",
                        "<wp:is_sticky>1</wp:is_sticky><wp:post_password><![CDATA[pw]]></wp:post_password>"
                                + ItemWorld.parent(10)
                                + ItemWorld.meta("from_item", "m"))
                .replace("2020-01-02 03:04:05", "2015-05-05 10:00:00")
                .replace("2020-01-02 01:04:05", "2015-05-05 10:00:00");

        ImportId id = run(
                site,
                ItemWorld.export(
                        "http://sticky.example.test",
                        item,
                        ItemWorld.item(951L, "New and sticky", "<wp:is_sticky>1</wp:is_sticky>")),
                options(false, true));

        // as WordPress's recorded run: the post gets the item's meta and nothing else of it
        Map<Long, ItemWorld.Post> stored = ItemWorld.posts(dataSource, site);
        ItemWorld.Post existing = stored.get(dup.value());
        assertThat(existing.sticky()).isFalse();
        assertThat(existing.content()).isEqualTo("pre-existing dup");
        assertThat(existing.status()).isEqualTo("publish");
        assertThat(existing.password()).isEmpty();
        assertThat(existing.parent()).isNull();
        assertThat(existing.meta()).isEqualTo(TermWorld.json("{\"from_item\":[\"m\"]}"));
        assertThat(stored).doesNotContainKey(950L);
        assertThat(ItemWorld.rows(dataSource, site).get("950"))
                .isEqualTo(new ItemWorld.Row("950", dup.value(), false, null, id.value()));
        // a new post is made sticky
        assertThat(stored.get(951L).sticky()).isTrue();
    }

    @Test
    void anAdministratorsContentIsNotFiltered() throws Exception {
        run(site, AuthorWorld.fixture(), options(false, true));

        // as WordPress on a single site: the script and the event handler stay
        ItemWorld.Post post = ItemWorld.posts(dataSource, site).get(100L);
        JsonNode theirs = ItemWorld.wordpressPosts(AuthorWorld.wordpressRun()).get(100L);
        assertThat(post.content()).contains("<script>alert(1)</script><p onclick=\"x()\">kses?</p>");
        assertThat(post.content())
                .isEqualTo(theirs.path("post_content").asText().replace(FETCHED_STUB, EXPORT_STUB));
        assertThat(post.excerpt())
                .isEqualTo("Exc <script>x</script>")
                .isEqualTo(theirs.path("post_excerpt").asText());
        assertThat(post.title())
                .isEqualTo("Hello <em>World</em>")
                .isEqualTo(theirs.path("post_title").asText());
    }

    @Test
    void rewriteUrlsDefaultOn() throws Exception {
        assertThat(ImportOptions.defaults().rewriteUrls()).isTrue();
        String siteUrl = ItemWorld.siteUrl(dataSource, site);

        run(site, AuthorWorld.fixture(), options(true, true));

        ItemWorld.Post post = ItemWorld.posts(dataSource, site).get(100L);
        // links to the old site point at this one
        assertThat(post.content())
                .contains("<a href=\"" + siteUrl + "/?p=104\">page</a>")
                .contains("\"url\":\"" + siteUrl + "/wp-content/uploads/2019/03/photo.png\"")
                .contains("<img src=\"" + siteUrl + "/wp-content/uploads/2019/03/photo-300x200.png\"")
                // what the rewrite does not read stays: srcset, and another host
                .contains("srcset=\"http://127.0.0.1:8099/old/wp-content/uploads/2019/03/photo-300x200.png 300w")
                .contains("http://elsewhere.test/a.png")
                .contains("<script>alert(1)</script>");
        // the guid is the old one, as in WordPress, and meta is not rewritten
        assertThat(post.guid()).isEqualTo("http://127.0.0.1:8099/old/?p=100");
        assertThat(post.meta().path("enclosure").get(0).asText())
                .startsWith("http://127.0.0.1:8099/old/wp-content/uploads/2019/03/photo.png");
        assertThat(ItemWorld.wordpressPosts(ItemWorld.wordpress("r5"))
                        .get(100L)
                        .path("guid")
                        .asText())
                .isEqualTo(post.guid());
    }

    @Test
    void linksAreRewrittenToTheSchemeTheSiteIsStoredWith() throws Exception {
        // the site is served over https: no request is at hand in a job to say so, the stored address is
        String domain = Jdbc.strings(dataSource, "select domain from qw_site where id = ?", site.value())
                .get(0);
        TestData.siteOption(dataSource, site, "siteurl", "\"https://" + domain + "\"");
        TestData.siteOption(dataSource, site, "home", "\"https://" + domain + "\"");

        run(site, AuthorWorld.fixture(), options(true, true));

        assertThat(ItemWorld.posts(dataSource, site).get(100L).content())
                .contains("<a href=\"https://" + domain + "/?p=104\">page</a>");
    }

    @Test
    void preserveIdsOff() throws Exception {
        ImportId id = run(site, AuthorWorld.fixture(), options(false, false));

        // every post gets a new id, and its row says which
        Map<Long, ItemWorld.Post> stored = ItemWorld.posts(dataSource, site);
        Map<String, ItemWorld.Row> rows = ItemWorld.rows(dataSource, site);
        assertThat(stored.keySet()).doesNotContain(100L, 101L, 104L, 105L, 113L, 300L);
        for (String old : List.of("100", "101", "104", "105", "113", "300")) {
            assertThat(rows.get(old).post()).as(old).isNotEqualTo(Long.parseLong(old));
            assertThat(stored).containsKey(rows.get(old).post());
        }
        ItemWorld.Post hello = stored.get(rows.get("100").post());
        assertThat(hello.title()).isEqualTo("Hello <em>World</em>");
        assertThat(hello.sticky()).isTrue();
        // the parent that comes later is still marked by its id in the export
        assertThat(rows.get("104").pending()).isEqualTo(TermWorld.json("{\"parent\":105,\"text\":true}"));
        // ids written in content are left for the fix-ups
        assertThat(hello.content()).contains("<!-- wp:block {\"ref\":113} /-->");
        assertThat(status(site, id).counts()).containsEntry("posts_created", 16L);
    }

    @Test
    void aParentTheImportAlreadyHasIsSetAtOnce() throws Exception {
        ImportSource export = ItemWorld.export(
                "http://parents.example.test",
                ItemWorld.item(700L, "page", "publish", "Parent", "p", ""),
                ItemWorld.item(701L, "page", "publish", "Child", "c", ItemWorld.parent(700)),
                ItemWorld.item(702L, "page", "publish", "Own parent", "o", ItemWorld.parent(702)),
                ItemWorld.item(703L, "page", "publish", "Orphan", "x", ItemWorld.parent(999)),
                ItemWorld.item(704L, "post", "publish", "Featured", "f", ItemWorld.meta("_thumbnail_id", "700")));

        run(site, export, options(false, false));

        Map<String, ItemWorld.Row> rows = ItemWorld.rows(dataSource, site);
        Map<Long, ItemWorld.Post> stored = ItemWorld.posts(dataSource, site);
        long parent = rows.get("700").post();
        assertThat(parent).isNotEqualTo(700);
        // the parent's new id, although no id was kept
        assertThat(stored.get(rows.get("701").post()).parent()).isEqualTo(parent);
        assertThat(rows.get("701").pending()).isEqualTo(TermWorld.json("{\"text\":true}"));
        // a post is never its own parent (WordPress stores it as its own)
        assertThat(stored.get(rows.get("702").post()).parent()).isNull();
        assertThat(rows.get("702").pending()).isEqualTo(TermWorld.json("{\"text\":true}"));
        JsonNode wordpress = ItemWorld.wordpress("items-edge");
        assertThat(ItemWorld.wordpressPost(wordpress, "Own parent")
                        .path("post_parent")
                        .asText())
                .isEqualTo(ItemWorld.wordpressPost(wordpress, "Own parent")
                        .path("ID")
                        .asText());
        // a parent the export does not have stays marked: the fix-ups find nothing for it
        assertThat(stored.get(rows.get("703").post()).parent()).isNull();
        assertThat(rows.get("703").pending()).isEqualTo(TermWorld.json("{\"parent\":999,\"text\":true}"));
        // a featured image the import already has is stored under its new id
        assertThat(stored.get(rows.get("704").post()).meta())
                .isEqualTo(TermWorld.json("{\"_thumbnail_id\":[" + parent + "]}"));
        assertThat(rows.get("704").pending()).isEqualTo(TermWorld.json("{\"text\":true}"));
    }

    @Test
    void aMappedPostThatWasDeletedIsImportedAgain() throws Exception {
        ImportSource export = ItemWorld.export(
                "http://again.example.test",
                ItemWorld.item(710L, "Kept", ""),
                ItemWorld.item(711L, "Deleted", ItemWorld.meta("k", "v")));
        run(site, export, options(false, true));
        asImporter(site, () -> posts.delete(PostId.of(711), true));

        ImportId id = run(site, export, options(false, true));

        Map<Long, ItemWorld.Post> stored = ItemWorld.posts(dataSource, site);
        assertThat(stored.get(711L).title()).isEqualTo("Deleted");
        assertThat(stored.get(711L).meta()).isEqualTo(TermWorld.json("{\"k\":[\"v\"]}"));
        assertThat(ItemWorld.rows(dataSource, site).get("711"))
                .isEqualTo(new ItemWorld.Row("711", 711, true, TermWorld.json("{\"text\":true}"), id.value()));
        ImportStatus status = status(site, id);
        assertThat(status.counts()).containsEntry("posts_mapped", 1L).containsEntry("posts_created", 1L);
    }

    @Test
    void anIdAnotherSiteHoldsGivesANewIdWithoutASecondTry() throws Exception {
        // ids are the network's: a post of another site holds 5000, and an insert not yet committed holds 5002
        SiteId other = TestData.site(dataSource);
        Jdbc.update(dataSource, HELD_POST, 5000L, other.value());
        ImportId id;
        Connection holding = Jdbc.uncommitted(dataSource, HELD_POST, 5002L, other.value());
        try {
            id = start(
                    site,
                    ItemWorld.export(
                            "http://taken.example.test",
                            ItemWorld.item(5000L, "Taken", ""),
                            ItemWorld.item(5002L, "Held", ""),
                            ItemWorld.item(6000L, "Free", "")),
                    options(false, true));
            // the import meets the insert that holds its id: it waits for it, or takes the id as taken at once
            Thread.sleep(1_500);
            holding.commit();
        } finally {
            holding.close();
        }
        assertThat(AuthorWorld.awaitEnd(dataSource, id)).isEqualTo("DONE");

        Map<String, ItemWorld.Row> rows = ItemWorld.rows(dataSource, site);
        Map<Long, ItemWorld.Post> stored = ItemWorld.posts(dataSource, site);
        assertThat(rows.get("5000").post()).isNotEqualTo(5000);
        assertThat(rows.get("5002").post()).isNotEqualTo(5002);
        assertThat(rows.get("6000").post()).isEqualTo(6000);
        assertThat(stored.get(rows.get("5000").post()).title()).isEqualTo("Taken");
        assertThat(stored.get(rows.get("5002").post()).title()).isEqualTo("Held");
        assertThat(stored.get(6000L).title()).isEqualTo("Free");
        // the other site's posts are as they were
        assertThat(Jdbc.strings(dataSource, "select title from qw_post where site_id = ? order by id", other.value()))
                .containsExactly("held", "held");
        // one batch, written once: nothing failed and nothing was done again
        ImportStatus status = status(site, id);
        assertThat(status.counts()).containsEntry("posts_created", 3L);
        assertThat(status.counts()).doesNotContainKey("posts_failed");
        assertThat(status.problems())
                .filteredOn(problem -> problem.code().startsWith("post_"))
                .isEmpty();
    }

    @Test
    void aJobTakenUpAgainGoesOnAfterItsLastBatch() throws Exception {
        // while the second batch runs, another worker takes the job over: that batch is not written
        List<String> items = new ArrayList<>();
        for (long i = 1; i <= 20; i++) {
            items.add(ItemWorld.item(800 + i, "Post " + i, ItemWorld.meta("n", Long.toString(i))));
        }
        List<ImportId> running = new ArrayList<>();
        AtomicBoolean taken = new AtomicBoolean();
        probe.whenCreated(created -> {
            if (created.post().title().equals("Post 10") && taken.compareAndSet(false, true)) {
                Jdbc.update(
                        dataSource,
                        "update qw_import_job set version = version + 1 where id = ?",
                        running.get(0).value());
            }
        });
        worker.stopForTest();
        ImportId id = start(
                site,
                ItemWorld.export("http://resume.example.test", items.toArray(String[]::new)),
                options(false, true));
        running.add(id);
        worker.startForTest();
        long deadline = System.nanoTime() + AuthorWorld.WAIT.toNanos();
        while (System.nanoTime() < deadline && !taken.get()) {
            Thread.sleep(20);
        }
        assertThat(taken).isTrue();
        Thread.sleep(1_000);
        assertThat(AuthorWorld.state(dataSource, id)).isEqualTo("RUNNING");
        // the first batch is there, whole, and nothing of the second
        assertThat(ItemWorld.rows(dataSource, site).keySet())
                .containsExactly("801", "802", "803", "804", "805", "806", "807");
        assertThat(Jdbc.count(dataSource, "select position from qw_import_job where id = ?", id.value()))
                .isEqualTo(7);

        // the job's heartbeat grows old and it is taken up again
        Jdbc.update(
                dataSource,
                "update qw_import_job set heartbeat_at = " + TestDb.instant() + " where id = ?",
                TestDb.instantText("2000-01-01T00:00:00Z"),
                id.value());
        assertThat(AuthorWorld.awaitEnd(dataSource, id)).isEqualTo("DONE");

        // every post once, with its meta once
        Map<Long, ItemWorld.Post> stored = ItemWorld.posts(dataSource, site);
        for (long i = 1; i <= 20; i++) {
            assertThat(stored.get(800 + i).meta()).isEqualTo(TermWorld.json("{\"n\":[\"" + i + "\"]}"));
        }
        assertThat(stored.values())
                .filteredOn(post -> post.title().startsWith("Post "))
                .hasSize(20);
        ImportStatus status = status(site, id);
        assertThat(status.counts()).containsEntry("posts_created", 20L);
        assertThat(status.skipped()).doesNotContainKey("duplicate_id");
    }

    @Test
    void anItemThatCannotBeStoredIsLeftOutWhole() throws Exception {
        // an observer of the application fails every transaction that creates this post
        probe.whenCreated(created -> {
            if (created.post().title().equals("Unlucky")) {
                throw new IllegalStateException("no luck");
            }
        });
        List<String> items = new ArrayList<>();
        for (long i = 1; i <= 9; i++) {
            items.add(ItemWorld.item(
                    900 + i,
                    i == 4 ? "Unlucky" : "Lucky " + i,
                    ItemWorld.term("category", "luck-" + i, "Luck " + i) + ItemWorld.meta("n", "v")));
        }

        ImportId id = run(
                site, ItemWorld.export("http://luck.example.test", items.toArray(String[]::new)), options(false, true));

        // nothing of the item stays: not its post, not the term it alone names, not its row
        Map<Long, ItemWorld.Post> stored = ItemWorld.posts(dataSource, site);
        assertThat(stored.keySet()).contains(901L, 902L, 903L, 905L, 906L, 907L, 908L, 909L);
        assertThat(stored).doesNotContainKey(904L);
        assertThat(TermWorld.terms(dataSource, site)).doesNotContainKey("category/luck-4");
        assertThat(TermWorld.terms(dataSource, site)).containsKeys("category/luck-3", "category/luck-5");
        assertThat(ItemWorld.rows(dataSource, site)).doesNotContainKey("904");
        assertThat(ItemWorld.terms(dataSource, 905)).containsExactly("category/luck-5");
        ImportStatus status = status(site, id);
        assertThat(status.counts())
                .containsEntry("posts_created", 8L)
                .containsEntry("posts_failed", 1L)
                .containsEntry("terms_created", 8L);
        assertThat(status.problems())
                .contains(ImportProblem.about("post_failed", "Unlucky", "Failed to import Post “Unlucky”"));
    }

    @Test
    void whenItemAfterItemCannotBeStoredTheImportStops() throws Exception {
        probe.whenCreated(created -> {
            if (created.post().title().startsWith("Doomed")) {
                throw new IllegalStateException("the server is in trouble");
            }
        });
        List<String> items = new ArrayList<>();
        items.add(ItemWorld.item(951L, "Fine", ""));
        for (long i = 2; i <= 12; i++) {
            items.add(ItemWorld.item(950 + i, "Doomed " + i, ""));
        }

        ImportId id = start(
                site, ItemWorld.export("http://doom.example.test", items.toArray(String[]::new)), options(false, true));

        assertThat(AuthorWorld.awaitEnd(dataSource, id)).isEqualTo("FAILED");
        // what was done before stays; four items were left out, the fifth in a row stopped the import
        assertThat(ItemWorld.posts(dataSource, site)).containsKey(951L);
        ImportStatus status = status(site, id);
        assertThat(status.counts()).containsEntry("posts_created", 1L).containsEntry("posts_failed", 4L);
        assertThat(status.problems())
                .extracting(ImportProblem::code)
                .contains("post_failed", "quarkword_import_failed");
    }

    @Test
    void itemsThePostsModuleRefusesAreReportedAndTheBatchGoesOn() throws Exception {
        ImportSource export = ItemWorld.export(
                "http://refused.example.test",
                ItemWorld.item(960L, "Before", ""),
                // a type whose posts the administrator may not create
                ItemWorld.item(961L, "book", "publish", "A book", "b", ""),
                ItemWorld.item(962L, "post", "s".repeat(21), "Status too long", "c", ""),
                // nothing in it; dated apart, since an item without a title is any post of its date
                ItemWorld.item(963L, "post", "publish", "", "", "").replace("2020-01-02", "2021-03-03"),
                ItemWorld.item(964L, "post", "publish", "Bad date", "d", "")
                        .replace("2020-01-02 03:04:05", "2020-02-31 10:00:00"),
                ItemWorld.item(
                        965L,
                        "post",
                        "publish",
                        "Long slug ok",
                        "e",
                        "<wp:post_password>" + ItemWorld.cdata("p".repeat(300)) + "</wp:post_password>"),
                ItemWorld.item(966L, "After", ""));

        ImportId id = run(site, export, options(false, true));

        assertThat(ItemWorld.posts(dataSource, site).keySet())
                .contains(960L, 966L)
                .doesNotContain(961L, 962L, 964L, 965L);
        ImportStatus status = status(site, id);
        assertThat(status.counts()).containsEntry("posts_created", 2L).containsEntry("posts_failed", 5L);
        assertThat(status.problems())
                .filteredOn(problem -> problem.code().equals("post_failed"))
                .extracting(ImportProblem::message)
                .containsExactly(
                        "Failed to import Post “A book”: The importing user may not create this post.",
                        "Failed to import Post “Status too long”: Could not insert post into the database.",
                        "Failed to import Post “”: Content, title, and excerpt are empty.",
                        "Failed to import Post “Bad date”: Invalid date.",
                        "Failed to import Post “Long slug ok”: Could not insert post into the database.");
        // the lines WordPress prints for a date that is none, with its debug output on
        assertThat(ItemWorld.wordpressLines(ItemWorld.wordpress("f2a")))
                .contains("Failed to import Post “Bad date”: Invalid date.");
    }

    @Test
    void anItemWithoutTitleAndDateIsNoPostTheSiteHas() throws Exception {
        String undated = "<wp:post_date><![CDATA[]]></wp:post_date><wp:post_date_gmt><![CDATA[]]></wp:post_date_gmt>";
        String dated = "<wp:post_date><![CDATA[2020-01-02 03:04:05]]></wp:post_date>"
                + "<wp:post_date_gmt><![CDATA[2020-01-02 01:04:05]]></wp:post_date_gmt>";
        String more = ItemWorld.meta("probe", "p") + ItemWorld.term("category", "probe-cat", "Probe Cat");
        ImportSource export = ItemWorld.export(
                "http://untitled.example.test",
                ItemWorld.item(990L, "post", "publish", "", "untitled and undated", more)
                        .replace(dated, undated),
                ItemWorld.item(991L, "post", "publish", "0", "title zero, undated", more)
                        .replace(dated, undated));
        Map<Long, ItemWorld.Post> before = ItemWorld.posts(dataSource, site);

        ImportId id = run(site, export, options(false, true));

        // WordPress takes a post of the type for each (its recorded run gave one post both items' meta and terms);
        // here each is a post of its own, and the posts the site had are as they were
        Map<Long, ItemWorld.Post> stored = ItemWorld.posts(dataSource, site);
        assertThat(stored.get(990L).content()).isEqualTo("untitled and undated");
        assertThat(stored.get(990L).meta()).isEqualTo(TermWorld.json("{\"probe\":[\"p\"]}"));
        assertThat(stored.get(991L).title()).isEqualTo("0");
        assertThat(ItemWorld.terms(dataSource, 990)).containsExactly("category/probe-cat");
        for (Map.Entry<Long, ItemWorld.Post> had : before.entrySet()) {
            assertThat(stored.get(had.getKey())).isEqualTo(had.getValue());
            assertThat(ItemWorld.terms(dataSource, had.getKey())).doesNotContain("category/probe-cat");
        }
        ImportStatus status = status(site, id);
        assertThat(status.counts()).containsEntry("posts_created", 2L);
        assertThat(status.counts()).doesNotContainKey("posts_existing");
    }

    @Test
    void globalStylesAreImportedWhileNothingIsFiltered() throws Exception {
        // an administrator of a single site: the styles are stored as written, as WordPress stores them unfiltered
        String styles = "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"styles\":{\"css\":\"body{color:red}\","
                + "\"color\":{\"background\":\"#fff\"}}}";
        ImportSource export = ItemWorld.export(
                "http://styles.example.test",
                ItemWorld.item(985L, "wp_global_styles", "publish", "Styles", styles, ""));

        ImportId id = run(site, export, options(false, true));

        ItemWorld.Post stored = ItemWorld.posts(dataSource, site).get(985L);
        assertThat(stored.type()).isEqualTo("wp_global_styles");
        assertThat(stored.content()).isEqualTo(styles);
        ImportStatus status = status(site, id);
        assertThat(status.skipped()).doesNotContainKey("wp_global_styles");
        assertThat(status.problems())
                .filteredOn(problem -> problem.code().startsWith("post_"))
                .isEmpty();
    }

    @Test
    void aRegisteredKeyIsSanitizedAndARefusedValueIsReported() throws Exception {
        ImportSource export = ItemWorld.export(
                "http://ratings.example.test",
                ItemWorld.item(
                        970L,
                        "Rated",
                        ItemWorld.meta("rating", "5")
                                + ItemWorld.meta("rating", "five")
                                + ItemWorld.meta("other", "five")
                                + ItemWorld.meta("rating", "7")),
                ItemWorld.item(971L, "page", "publish", "Unrated", "p", ItemWorld.meta("rating", "five")));

        ImportId id = run(site, export, options(false, true));

        Map<Long, ItemWorld.Post> stored = ItemWorld.posts(dataSource, site);
        // the accepted values as the key's sanitizer stores them; the refused one is left out, the post is imported
        assertThat(stored.get(970L).meta()).isEqualTo(TermWorld.json("{\"rating\":[5,7],\"other\":[\"five\"]}"));
        // the key is the post type's alone: a page keeps the text
        assertThat(stored.get(971L).meta()).isEqualTo(TermWorld.json("{\"rating\":[\"five\"]}"));
        ImportStatus status = status(site, id);
        assertThat(status.counts()).containsEntry("posts_created", 2L);
        assertThat(status.problems())
                .filteredOn(problem -> problem.code().equals("post_meta_failed"))
                .containsExactly(ImportProblem.about(
                        "post_meta_failed",
                        "rating",
                        "The meta value rating of the Post “Rated” could not be stored and was left out."));
    }

    @Test
    void aValueLongerThanAnExportMayHoldFailsTheImportBeforeItWrites() throws Exception {
        // 50 MB of content, with the limit of 33,554,432 characters a value has unless set otherwise
        ImportSource export = ItemWorld.export(
                "http://large.example.test",
                ItemWorld.item(980L, "Small", ""),
                ItemWorld.item(981L, "post", "publish", "Large", "0123456789".repeat(5_000_000), ""));

        ImportId id = start(site, export, options(false, true));

        assertThat(TermWorld.awaitEnd(dataSource, id, java.time.Duration.ofMinutes(2)))
                .isEqualTo("FAILED");
        ImportStatus status = status(site, id);
        assertThat(status.problems()).extracting(ImportProblem::code).containsExactly("quarkword_import_unreadable");
        assertThat(ItemWorld.posts(dataSource, site).keySet()).containsExactly(existingTen.value(), dup.value());
        assertThat(ItemWorld.rows(dataSource, site)).isEmpty();
    }

    /** A new site with WordPress's default category, administered by the importer. */
    private SiteId site() throws Exception {
        SiteId created = TestData.site(dataSource);
        TestData.member(dataSource, created, importer, "[\"administrator\"]");
        TermSnapshot uncategorized = asImporter(
                created,
                () -> terms.create(
                        "category",
                        TermChanges.builder()
                                .name("Uncategorized")
                                .slug("uncategorized")
                                .build()));
        TestData.siteOption(
                dataSource,
                created,
                "default_category",
                Long.toString(uncategorized.id().value()));
        return created;
    }

    /** Options: no fetching, every author mapped automatically. */
    private static ImportOptions options(boolean rewriteUrls, boolean preserveIds) {
        return new ImportOptions(false, rewriteUrls, preserveIds, Map.of(), Optional.empty(), Optional.empty());
    }

    private <T> T asImporter(SiteId where, java.util.concurrent.Callable<T> work) throws Exception {
        return Identities.onSite(where, Identities.user(importer), work);
    }

    private ImportId start(SiteId where, ImportSource export, ImportOptions options) throws Exception {
        return asImporter(where, () -> imports.start(where, export, options));
    }

    private ImportId run(SiteId where, ImportSource export, ImportOptions options) throws Exception {
        ImportId id = start(where, export, options);
        assertThat(AuthorWorld.awaitEnd(dataSource, id))
                .as("the state of import %s: %s", id.value(), AuthorWorld.jobRow(dataSource, id))
                .isEqualTo("DONE");
        return id;
    }

    private ImportStatus status(SiteId where, ImportId id) throws Exception {
        Optional<ImportStatus> status = asImporter(where, () -> imports.status(id));
        assertThat(status).isPresent();
        return status.get();
    }
}
