package org.quarkword.importwxr.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.importwxr.AuthorChoice;
import org.quarkword.importwxr.ImportId;
import org.quarkword.importwxr.ImportOptions;
import org.quarkword.importwxr.ImportSource;
import org.quarkword.importwxr.WxrImports;
import org.quarkword.importwxr.runtime.ImportWorker;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.Posts;

/**
 * The site's fallback navigation menu after an import: WordPress creates its published "Navigation" menu, a page list,
 * the first time a navigation without a menu is viewed; QuarkWord never writes during a page view, so the import makes
 * it when it ends, as the importing user, unless the site then has a published menu.
 */
class NavigationImportDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = ImportWxrApp.with(
            NavigationImportDbTest.class, ItemWorld.class, TermWorld.class, AuthorWorld.class, AuthorWorld.Log.class);

    private static final String SOURCE = "http://menus.example.test";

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
    Posts posts;

    SiteId site;

    UserId importer;

    @BeforeEach
    void aSiteAndItsImporter() throws Exception {
        worker.startForTest();
        AuthorWorld.clean(dataSource);
        ItemWorld.clean(dataSource);
        idp.reset();
        importer = AuthorWorld.profile(dataSource, "importer", null);
        TestData.member(dataSource, TestData.MAIN, importer, "[\"administrator\"]");
        site = TestData.site(dataSource);
        TestData.member(dataSource, site, importer, "[\"administrator\"]");
    }

    @AfterEach
    void noJobStaysActive() throws InterruptedException {
        idp.reset();
        worker.startForTest();
        AuthorWorld.awaitNoActiveJob(dataSource);
    }

    private <T> T asImporter(Callable<T> work) throws Exception {
        return Identities.onSite(site, Identities.user(importer), work);
    }

    private void run(ImportSource export) throws Exception {
        ImportId id = asImporter(() -> imports.start(
                site, export, new ImportOptions(false, false, true, Map.of(), Optional.empty(), Optional.empty())));
        assertThat(AuthorWorld.awaitEnd(dataSource, id))
                .as("the state of import %s: %s", id.value(), AuthorWorld.jobRow(dataSource, id))
                .isEqualTo("DONE");
    }

    private List<ItemWorld.Post> menus() {
        return ItemWorld.everyPost(dataSource, site).values().stream()
                .filter(post -> post.type().equals("wp_navigation"))
                .toList();
    }

    @Test
    void anExportWithoutAMenuLeavesTheNavigationMenu() throws Exception {
        run(ItemWorld.export(SOURCE, ItemWorld.item(501L, "A post", "")));
        List<ItemWorld.Post> menus = menus();
        assertThat(menus).hasSize(1);
        ItemWorld.Post menu = menus.get(0);
        assertThat(menu.title()).isEqualTo("Navigation");
        assertThat(menu.slug()).isEqualTo("navigation");
        assertThat(menu.status()).isEqualTo("publish");
        assertThat(menu.content()).isEqualTo("<!-- wp:page-list /-->");
        assertThat(menu.author()).isEqualTo(importer.value());
        // importing again keeps the one menu
        run(ItemWorld.export(SOURCE, ItemWorld.item(502L, "Another post", "")));
        assertThat(menus()).extracting(ItemWorld.Post::id).containsExactly(menu.id());
    }

    @Test
    void anExportWithAPublishedMenuAddsNone() throws Exception {
        run(ItemWorld.export(
                SOURCE,
                ItemWorld.item(
                        601L,
                        "wp_navigation",
                        "publish",
                        "Main menu",
                        "<!-- wp:navigation-link {\"label\":\"Home\",\"url\":\"/\"} /-->",
                        "")));
        assertThat(menus()).extracting(ItemWorld.Post::title).containsExactly("Main menu");
    }

    @Test
    void anExportWithADraftMenuOnlyGetsTheNavigationMenuToo() throws Exception {
        run(ItemWorld.export(
                SOURCE, ItemWorld.item(701L, "wp_navigation", "draft", "Draft menu", "<!-- wp:page-list /-->", "")));
        assertThat(menus())
                .extracting(post -> post.title() + "/" + post.status())
                .containsExactlyInAnyOrder("Draft menu/draft", "Navigation/publish");
    }

    @Test
    void anImporterWhoMayNotCreateMenusLeavesTheSiteWithoutOne() throws Exception {
        // an editor given the import capability: it saves the export's posts but may not create menus
        // (edit_theme_options), so the import ends as usual and the site has no menu, as after WordPress's importer
        UserId editor = AuthorWorld.profile(dataSource, "editor-importer", null);
        for (SiteId member : List.of(TestData.MAIN, site)) {
            TestData.member(dataSource, member, editor, "[\"editor\"]");
            Jdbc.update(
                    dataSource,
                    "update qw_site_membership set capabilities = " + TestDb.json()
                            + " where site_id = ? and user_id = ?",
                    "{\"import\":true}",
                    member.value(),
                    editor.value());
        }
        ImportId id = Identities.onSite(
                site,
                Identities.user(editor),
                () -> imports.start(
                        site,
                        ItemWorld.export(SOURCE, ItemWorld.item(901L, "An editor's post", "")),
                        new ImportOptions(
                                false,
                                false,
                                true,
                                Map.of("alice", new AuthorChoice.Existing(editor)),
                                Optional.empty(),
                                Optional.empty())));
        assertThat(AuthorWorld.awaitEnd(dataSource, id))
                .as("the state of import %s: %s", id.value(), AuthorWorld.jobRow(dataSource, id))
                .isEqualTo("DONE");
        assertThat(ItemWorld.everyPost(dataSource, site).values())
                .extracting(ItemWorld.Post::title)
                .containsExactly("An editor's post");
    }

    @Test
    void aSiteWithAPublishedMenuGetsNoOther() throws Exception {
        asImporter(() -> posts.create(PostChanges.builder()
                .type("wp_navigation")
                .title("Site menu")
                .status("publish")
                .dateGmt(Instant.parse("2025-01-01T00:00:00Z"))
                .build()));
        run(ItemWorld.export(SOURCE, ItemWorld.item(801L, "A post", "")));
        assertThat(menus()).extracting(ItemWorld.Post::title).containsExactly("Site menu");
    }
}
