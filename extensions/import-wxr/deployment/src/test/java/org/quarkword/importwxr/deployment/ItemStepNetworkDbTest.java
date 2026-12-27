package org.quarkword.importwxr.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
import org.quarkword.importwxr.runtime.BaseUrlRewriter;
import org.quarkword.importwxr.runtime.ImportWorker;
import org.quarkword.posts.ContentSanitizer;
import org.quarkword.posts.PostImports;
import org.quarkword.posts.SaveFilters;
import org.quarkword.taxonomy.Taxonomy;

/**
 * The items phase in a network: every save of an import is filtered there, whoever imports, as WordPress forces its
 * filters on a network's imports; and ids another site holds are not kept.
 */
class ItemStepNetworkDbTest {

    @Taxonomy(key = "genre", objectTypes = "post", hierarchical = true)
    static class Genre {}

    /** The stub WordPress's recorded run with fetching wrote into content for the photo's URL, and the export's. */
    private static final String FETCHED_STUB = "http://127.0.0.1:8099/wp-content/uploads/2019/03/photo-1";

    private static final String EXPORT_STUB = "http://127.0.0.1:8099/old/wp-content/uploads/2019/03/photo";

    static final FixtureServer SERVER = FixtureServer.get();

    @RegisterExtension
    static final QuarkusExtensionTest app = ImportWxrApp.multisite(
                    ItemStepNetworkDbTest.class,
                    Genre.class,
                    ItemPhaseSteps.class,
                    ItemWorld.class,
                    TermWorld.class,
                    AuthorWorld.class,
                    AuthorWorld.Log.class,
                    FixtureServer.class,
                    AttachmentWorld.class,
                    AttachmentWorld.Media.class)
            .overrideConfigKey("quarkword.import.fetch.allowed-hosts", SERVER.allowedHosts());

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
    ContentSanitizer sanitizer;

    @Inject
    PostImports postImports;

    SiteId site;

    /** The importing user: an administrator of the site, and nothing in the network. */
    UserId importer;

    @BeforeEach
    void aSiteAndItsAdministrator() throws InterruptedException {
        worker.startForTest();
        AuthorWorld.clean(dataSource);
        ItemWorld.clean(dataSource);
        idp.reset();
        site = TestData.site(dataSource);
        importer = AuthorWorld.profile(dataSource, "importer", null);
        TestData.member(dataSource, site, importer, "[\"administrator\"]");
    }

    @AfterEach
    void noJobStaysActive() throws InterruptedException {
        idp.reset();
        worker.startForTest();
        AuthorWorld.awaitNoActiveJob(dataSource);
    }

    @Test
    void aSiteAdministratorsContentIsFiltered() throws Exception {
        run(site, AuthorWorld.fixture(), options(false));

        // WordPress's recorded import with its filters forced on, as a network forces them: the same filters as here.
        // That run was made on a single site and fetched attachments, which rewrote the photo's URL stub; put back.
        JsonNode theirs = ItemWorld.wordpressPosts(ItemWorld.wordpress("r4")).get(100L);
        ItemWorld.Post post = ItemWorld.posts(dataSource, site).get(100L);
        assertThat(post.content())
                .isEqualTo(theirs.path("post_content").asText().replace(FETCHED_STUB, EXPORT_STUB));
        assertThat(post.content())
                .contains("alert(1)<p>kses?</p>")
                .doesNotContain("<script>")
                .doesNotContain("onclick");
        assertThat(post.excerpt())
                .isEqualTo("Exc x")
                .isEqualTo(theirs.path("post_excerpt").asText());
        assertThat(post.title())
                .isEqualTo("Hello <em>World</em>")
                .isEqualTo(theirs.path("post_title").asText());
        // such a user creates no users in a network: every author's content is the importer's
        assertThat(ItemWorld.posts(dataSource, site).values())
                .allSatisfy(stored -> assertThat(stored.author()).isEqualTo(importer.value()));
    }

    @Test
    void aNetworkAdministratorsImportIsFilteredAsWordPressFiltersIt() throws Exception {
        // the user holds unfiltered_html and edit_css, and creates users: in a network the import is filtered all
        // the same, as WordPress forces its filters on every import there
        AuthorWorld.networkAdmin(dataSource, importer);

        ImportId id = run(site, ItemWorld.kses(), options(false));

        assertSameAsWordPress(ItemWorld.wordpress("kses-network-superadmin"), id);
        // what that user saves by hand is still unfiltered
        assertThat(Identities.onSite(site, Identities.user(importer), () -> postImports.saveFilters()))
                .isEqualTo(SaveFilters.NONE);
        assertThat(ItemWorld.posts(dataSource, site).get(8001L).author())
                .isEqualTo(AuthorWorld.created(dataSource, "alice").value());

        // found again by title, date and type: the title is compared as these saves stored it
        Map<Long, ItemWorld.Post> stored = ItemWorld.posts(dataSource, site);
        Jdbc.update(dataSource, "delete from qw_import_map where site_id = ? and kind = 'post'", site.value());
        ImportId again = run(site, ItemWorld.kses(), options(false));
        assertThat(ItemWorld.posts(dataSource, site)).isEqualTo(stored);
        ImportStatus status = status(site, again);
        assertThat(status.counts()).containsEntry("posts_existing", 2L);
        assertThat(status.counts()).doesNotContainKey("posts_created");
    }

    @Test
    void aSiteAdministratorsImportOfTheSameExport() throws Exception {
        ImportId id = run(site, ItemWorld.kses(), options(false));

        assertSameAsWordPress(ItemWorld.wordpress("kses-network-siteadmin"), id);
    }

    /**
     * The site holds what WordPress's recorded network import of the same export stored: the two posts in every
     * field a save filters or leaves alone, their meta, and the terms. The global styles are left out here, where no
     * module filters them.
     */
    private void assertSameAsWordPress(JsonNode wordpress, ImportId id) throws Exception {
        assertThat(wordpress.path("who").path("multisite").asBoolean()).isTrue();
        assertThat(wordpress.path("who").path("forced").asBoolean()).isTrue();
        Map<Long, ItemWorld.Post> stored = ItemWorld.posts(dataSource, site);
        Map<Long, JsonNode> theirs = ItemWorld.wordpressPosts(wordpress);
        assertThat(stored.keySet()).containsExactly(8001L, 8003L);
        for (long post : List.of(8001L, 8003L)) {
            ItemWorld.Post ours = stored.get(post);
            JsonNode their = theirs.get(post);
            assertThat(ours.title()).isEqualTo(their.path("post_title").asText());
            assertThat(ours.content()).isEqualTo(their.path("post_content").asText());
            assertThat(ours.excerpt()).isEqualTo(their.path("post_excerpt").asText());
            assertThat(ours.password()).isEqualTo(their.path("post_password").asText());
            assertThat(ours.commentStatus())
                    .isEqualTo(their.path("comment_status").asText());
            assertThat(ours.guid()).isEqualTo(their.path("guid").asText());
            assertThat(ours.status()).isEqualTo(their.path("post_status").asText());
            assertThat(ItemWorld.terms(dataSource, post)).isEqualTo(ItemWorld.wordpressTerms(wordpress, post));
        }
        // filtered: nothing that runs is left in title, content and excerpt, and the block's custom CSS is gone
        ItemWorld.Post one = stored.get(8001L);
        assertThat(one.title()).isEqualTo("Title alert(1)<b>bold</b> <a href=\"alert(1)\">l</a> &amp; plain");
        assertThat(one.content())
                .startsWith("<!-- wp:paragraph -->\n<p style=\"color:red;position:fixed\">c</p>")
                .doesNotContain("<script")
                .doesNotContain("onclick")
                .doesNotContain("<iframe");
        assertThat(one.guid()).isEqualTo("http://old.example.test/?p=8001&amp;x=");
        // the meta: footnotes sanitized, every other value as written
        List<Map.Entry<String, String>> theirMeta = ItemWorld.wordpressMeta(wordpress, 8001);
        assertThat(theirMeta)
                .extracting(Map.Entry::getKey)
                .containsExactly("footnotes", "plain_meta", "_wp_page_template", "ser_meta");
        assertThat(one.meta().size()).isEqualTo(4);
        assertThat(one.meta().get("footnotes").get(0).asText())
                .isEqualTo(theirMeta.get(0).getValue())
                .contains("\"id\":\"a1b\"")
                .doesNotContain("<script")
                .doesNotContain("onclick");
        assertThat(one.meta().get("plain_meta").get(0).asText())
                .isEqualTo(theirMeta.get(1).getValue())
                .contains("<script>alert(1)</script>");
        assertThat(one.meta().get("_wp_page_template").get(0).asText())
                .isEqualTo(theirMeta.get(2).getValue());
        assertThat(one.meta().get("ser_meta").get(0).path("h").asText()).startsWith("Ser <script>alert(1)</script>");
        assertThat(theirMeta.get(3).getValue()).contains("Ser <script>alert(1)</script>");
        // terms are filtered for every user, forced or not: names and descriptions as WordPress stores them
        Map<String, TermWorld.Term> terms = TermWorld.terms(dataSource, site);
        for (Map.Entry<String, JsonNode> their :
                TermWorld.wordpressTerms(wordpress).entrySet()) {
            if (their.getKey().equals("category/uncategorized")) {
                continue;
            }
            TermWorld.Term ours = terms.get(their.getKey());
            assertThat(ours).as(their.getKey()).isNotNull();
            assertThat(ours.name()).isEqualTo(their.getValue().path("name").asText());
            assertThat(ours.description())
                    .isEqualTo(their.getValue().path("description").asText());
        }
        // the global styles: WordPress stored them filtered; this application has no module that filters them
        assertThat(theirs.get(8002L).path("post_type").asText()).isEqualTo("wp_global_styles");
        ImportStatus status = status(site, id);
        assertThat(status.skipped()).containsEntry("wp_global_styles", 1L).containsEntry("comments", 1L);
        assertThat(status.counts()).containsEntry("posts_created", 2L);
        assertThat(status.problems())
                .filteredOn(problem -> problem.code().startsWith("post_"))
                .containsExactly(ImportProblem.about(
                        "post_global_styles_filtered",
                        "Styles",
                        "The global styles \u201cStyles\u201d were left out: the import's saves are filtered, and"
                                + " global styles cannot be filtered without the global styles module."));
    }

    @Test
    void aCreatorWhoIsAUserOutsideTheExportsAuthorsGetsNothing() throws Exception {
        // users the network has, whom the export's author list does not name
        UserId victim = AuthorWorld.profile(dataSource, "victim-subject", "victim@example.test");
        idp.existing("victim", "victim-subject");
        TestData.member(dataSource, site, victim, "[\"editor\"]");
        UserId outsider = AuthorWorld.profile(dataSource, "outsider-subject", "outsider@example.test");
        idp.existing("outsider", "outsider-subject");
        AuthorWorld.networkAdmin(dataSource, outsider);
        AuthorWorld.networkAdmin(dataSource, importer);
        // the export's one author has the id 2: neither user is that
        assertThat(List.of(victim.value(), outsider.value())).doesNotContain(2L);
        ImportSource export = ItemWorld.export(
                "http://authors.example.test",
                creator(9201, "By victim", "victim", ""),
                creator(9202, "By outsider", "outsider", ""),
                creator(9203, "By victim id", Long.toString(victim.value()), ""),
                creator(9204, "By victim subject", "victim-subject", ""),
                creator(9205, "By importer", "importer", ItemWorld.meta("_edit_last", Long.toString(victim.value()))),
                creator(
                        9206,
                        "By alice",
                        "alice",
                        ItemWorld.meta("_edit_last", Long.toString(outsider.value()))
                                + ItemWorld.meta("post_author", Long.toString(victim.value()))
                                + ItemWorld.meta("_wp_post_author", Long.toString(victim.value()))),
                creator(9207, "By victim e-mail", "victim@example.test", ""));

        run(site, export, options(false));

        // a creator is an author of the export or nobody: naming a user of the network gives that user nothing
        Map<Long, ItemWorld.Post> stored = ItemWorld.posts(dataSource, site);
        for (long post : List.of(9201L, 9202L, 9203L, 9204L, 9205L, 9207L)) {
            assertThat(stored.get(post).author()).as("author of %d", post).isEqualTo(importer.value());
        }
        assertThat(stored.get(9206L).author())
                .isEqualTo(AuthorWorld.created(dataSource, "alice").value());
        assertThat(stored.values())
                .noneMatch(post -> List.of(victim.value(), outsider.value()).contains(post.author()));
        // the last editor is an author of the export too: an id that is a user's here names nobody
        assertThat(stored.get(9205L).meta()).isEqualTo(TermWorld.json("{}"));
        // and meta that looks like an author field is meta
        assertThat(stored.get(9206L).meta())
                .isEqualTo(TermWorld.json("{\"post_author\":[\"" + victim.value() + "\"],\"_wp_post_author\":[\""
                        + victim.value() + "\"]}"));
    }

    private static String creator(long id, String title, String creator, String more) {
        return ItemWorld.item(id, title, more)
                .replace(
                        "<dc:creator><![CDATA[alice]]></dc:creator>",
                        "<dc:creator>" + ItemWorld.cdata(creator) + "</dc:creator>");
    }

    @Test
    void theBaseUrlRewriteRunsBeforeTheSaveFilters() throws Exception {
        String old = "http://old.example.test/blog";
        // an old link inside a script is no link to the rewrite; the filters then take the script's tags away
        String content = "<p>See http://old.example.test/blog/a and <a href=\"/blog/b\" onclick=\"e()\">b</a></p>"
                + "<script>var u = 'http://old.example.test/blog/c';</script>"
                + "<!-- wp:image {\"url\":\"http://old.example.test/blog/d.png\"} -->"
                + "<img src=\"http://old.example.test/blog/d.png\" onerror=\"e()\"><!-- /wp:image -->";
        String excerpt = "<a href=\"http://old.example.test/blog/e\" onclick=\"e()\">e</a>";
        ImportSource export = ItemWorld.export(
                old,
                ItemWorld.item(100L, "post", "publish", "Links", content, "")
                        .replace(
                                "<excerpt:encoded><![CDATA[]]></excerpt:encoded>",
                                "<excerpt:encoded>" + ItemWorld.cdata(excerpt) + "</excerpt:encoded>"));
        String siteUrl = ItemWorld.siteUrl(dataSource, site);

        run(site, export, options(true));

        ItemWorld.Post post = ItemWorld.posts(dataSource, site).get(100L);
        // what is stored is the rewritten content after the filters
        String rewritten = BaseUrlRewriter.rewrite(content, old, siteUrl);
        assertThat(rewritten).contains("onclick").contains("<script>").contains(siteUrl + "/d.png");
        assertThat(post.content()).isEqualTo(sanitizer.content(rewritten, new SaveFilters(true, true)));
        assertThat(post.content())
                .contains("See " + siteUrl + "/a and <a href=\"/b\">b</a>")
                .contains("{\"url\":\"" + siteUrl + "/d.png\"}")
                .contains("<img src=\"" + siteUrl + "/d.png\">")
                // the link in the script was not rewritten, and the script is text now
                .contains("var u = 'http://old.example.test/blog/c';")
                .doesNotContain("<script>")
                .doesNotContain("onclick")
                .doesNotContain("onerror");
        // the excerpt takes the same way
        assertThat(post.excerpt()).isEqualTo("<a href=\"" + siteUrl + "/e\">e</a>");
        // filtering first would have left the script's link as text for the rewrite to move
        String filteredFirst =
                BaseUrlRewriter.rewrite(sanitizer.content(content, new SaveFilters(true, true)), old, siteUrl);
        assertThat(filteredFirst).contains("var u = '" + siteUrl + "/c';").isNotEqualTo(post.content());
    }

    @Test
    void anAttachmentsTextsAreFilteredInANetwork() throws Exception {
        // the user holds unfiltered_html: in a network the attachment's title, description and caption are filtered
        // all the same, with its file and without
        AuthorWorld.networkAdmin(dataSource, importer);
        AttachmentWorld.clear(site);
        String markup = "<content:encoded><![CDATA[<p onclick=\"x()\">Described</p><script>alert(1)</script>]]>"
                + "</content:encoded><excerpt:encoded><![CDATA[Captioned<script>alert(2)</script>]]></excerpt:encoded>";
        String empty = "<content:encoded><![CDATA[]]></content:encoded><excerpt:encoded><![CDATA[]]></excerpt:encoded>";

        ImportId id = run(
                site,
                ItemWorld.export(
                        "http://network-files.example.test",
                        AttachmentWorld.attachment(
                                        8101L,
                                        "Stored <script>alert(3)</script>",
                                        SERVER.url("/wp-content/uploads/n/stored.png"),
                                        null,
                                        "")
                                .replace(empty, markup),
                        AttachmentWorld.attachment(
                                        8102L,
                                        "Missing <script>alert(3)</script>",
                                        SERVER.url("/wp-content/uploads/n/missing.png"),
                                        null,
                                        "")
                                .replace(empty, markup)),
                new ImportOptions(true, false, true, Map.of(), Optional.empty(), Optional.empty()));

        Map<Long, ItemWorld.Post> stored = ItemWorld.posts(dataSource, site);
        assertThat(AttachmentWorld.media(dataSource, site).keySet()).containsExactly(8101L);
        for (long attachment : List.of(8101L, 8102L)) {
            assertThat(stored.get(attachment)).satisfies(post -> {
                assertThat(post.type()).isEqualTo("attachment");
                assertThat(post.title()).endsWith(" alert(3)").doesNotContain("<");
                assertThat(post.content()).isEqualTo("<p>Described</p>alert(1)");
                assertThat(post.excerpt()).isEqualTo("Captionedalert(2)");
            });
        }
        assertThat(status(site, id).counts())
                .containsEntry("attachments_created", 1L)
                .containsEntry("attachments_without_file", 1L);
        // the files go to the site's own folder of the network's storage
        assertThat(AttachmentWorld.files(site)).containsExactly("2020/01/stored.png");
        assertThat(AttachmentWorld.media(dataSource, site).get(8101L).key())
                .isEqualTo("sites/" + site.value() + "/2020/01/stored.png");
    }

    @Test
    void anotherSiteOfTheNetworkGetsNewIds() throws Exception {
        ImportSource export = ItemWorld.export(
                "http://twice.example.test",
                ItemWorld.item(700L, "page", "publish", "Parent", "p", ""),
                ItemWorld.item(701L, "page", "publish", "Child", "c", ItemWorld.parent(700)),
                ItemWorld.item(702L, "post", "publish", "Featured", "f", ItemWorld.meta("_thumbnail_id", "700")));
        SiteId other = TestData.site(dataSource);
        TestData.member(dataSource, other, importer, "[\"administrator\"]");

        run(site, export, options(false));
        Map<Long, ItemWorld.Post> here = ItemWorld.posts(dataSource, site);
        ImportId id = run(other, export, options(false));

        // the first site kept the ids, so the second cannot: its posts get new ones, and follow them
        assertThat(here.keySet()).containsExactly(700L, 701L, 702L);
        Map<String, ItemWorld.Row> rows = ItemWorld.rows(dataSource, other);
        Map<Long, ItemWorld.Post> there = ItemWorld.posts(dataSource, other);
        assertThat(there.keySet()).doesNotContain(700L, 701L, 702L).hasSize(3);
        long parent = rows.get("700").post();
        assertThat(there.get(rows.get("701").post()).parent()).isEqualTo(parent);
        assertThat(there.get(rows.get("702").post()).meta())
                .isEqualTo(TermWorld.json("{\"_thumbnail_id\":[" + parent + "]}"));
        // the first site is as it was
        assertThat(ItemWorld.posts(dataSource, site)).isEqualTo(here);
        assertThat(here.get(701L).parent()).isEqualTo(700);
        ImportStatus status = status(other, id);
        assertThat(status.counts()).containsEntry("posts_created", 3L);
        assertThat(status.counts()).doesNotContainKeys("posts_mapped", "posts_existing");
    }

    private static ImportOptions options(boolean rewriteUrls) {
        return new ImportOptions(false, rewriteUrls, true, Map.of(), Optional.empty(), Optional.empty());
    }

    private ImportId run(SiteId where, ImportSource export, ImportOptions options) throws Exception {
        ImportId id = Identities.onSite(where, Identities.user(importer), () -> imports.start(where, export, options));
        assertThat(AuthorWorld.awaitEnd(dataSource, id))
                .as("the state of import %s: %s", id.value(), AuthorWorld.jobRow(dataSource, id))
                .isEqualTo("DONE");
        return id;
    }

    private ImportStatus status(SiteId where, ImportId id) throws Exception {
        Optional<ImportStatus> status = Identities.onSite(where, Identities.user(importer), () -> imports.status(id));
        assertThat(status).isPresent();
        return status.get();
    }
}
