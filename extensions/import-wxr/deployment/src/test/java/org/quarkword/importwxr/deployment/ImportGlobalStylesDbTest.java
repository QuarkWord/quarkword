package org.quarkword.importwxr.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.Arc;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.core.theme.GlobalStylesData;
import org.quarkword.core.theme.Themes;
import org.quarkword.importwxr.ImportId;
import org.quarkword.importwxr.ImportOptions;
import org.quarkword.importwxr.ImportSource;
import org.quarkword.importwxr.ImportStatus;
import org.quarkword.importwxr.WxrImports;
import org.quarkword.importwxr.runtime.ImportWorker;

/**
 * Global styles imported by an administrator of a single site, in an application with the global styles module: the
 * import's saves are not filtered, so the styles are stored as the export holds them, and they become the site's user
 * styles at once, also when the site already had its untouched seeded styles post.
 */
@EnabledIfSystemProperty(named = "with.global.styles", matches = "true")
class ImportGlobalStylesDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = ImportWxrApp.withGlobalStyles(
            false,
            ImportGlobalStylesDbTest.class,
            GlobalStylesExports.class,
            GlobalStylesProbe.class,
            ItemWorld.class,
            TermWorld.class,
            AuthorWorld.class,
            AuthorWorld.Log.class);

    /** The content WordPress gives the user global styles post it creates, which the seeded post holds. */
    static final String SEEDED = "{\"version\": 3, \"isGlobalStylesUserThemeJSON\": true }";

    /** How long the seeded post may take to go once the import has committed (the module replaces it after). */
    static final long WAIT_MILLIS = 20_000;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    WxrImports imports;

    @Inject
    ImportWorker worker;

    @Inject
    FakeUserProvisioner idp;

    SiteId site;

    UserId importer;

    @BeforeEach
    void aSiteAndItsAdministrator() throws InterruptedException {
        worker.startForTest();
        AuthorWorld.clean(dataSource);
        ItemWorld.clean(dataSource);
        idp.reset();
        importer = AuthorWorld.profile(dataSource, "importer", null);
        // on a single site the administrator of its one site imports, as the items phase tests set it up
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

    @Test
    void unfilteredImportStoresAsWritten() throws Exception {
        String stylesheet = stylesheet();

        ImportId id = run(GlobalStylesExports.styles(stylesheet));

        ItemWorld.Post stored = styles();
        assertThat(stored.content()).isEqualTo(GlobalStylesExports.STYLES);
        assertThat(ItemWorld.terms(dataSource, stored.id())).hasSize(1);
        assertThat(status(id).skipped()).doesNotContainKey("wp_global_styles");
        assertThat(status(id).problems())
                .filteredOn(problem -> problem.code().startsWith("post_"))
                .isEmpty();
        assertThat(userPostId()).contains(PostId.of(stored.id()));
    }

    @Test
    void hc51ImportedStylesApply() throws Exception {
        String stylesheet = stylesheet();
        PostId seeded = GlobalStylesProbe.seed(site, stylesheet);
        assertThat(userPostId()).contains(seeded);

        run(GlobalStylesExports.styles(stylesheet));

        // the untouched seeded post, newer than the imported one, goes so that the imported styles apply
        ItemWorld.Post imported = styles();
        assertThat(imported.content()).isEqualTo(GlobalStylesExports.STYLES);
        assertThat(seededGone(seeded)).isTrue();
        assertThat(userPostId()).contains(PostId.of(imported.id()));
    }

    private String stylesheet() throws Exception {
        return Identities.onSite(
                site,
                Identities.system(),
                () -> Arc.container().instance(Themes.class).get().active().stylesheet());
    }

    private Optional<PostId> userPostId() throws Exception {
        return Identities.onSite(
                site,
                Identities.system(),
                () -> Arc.container().instance(GlobalStylesData.class).get().userPostId());
    }

    /** The site's only global styles post besides a seeded one. */
    private ItemWorld.Post styles() {
        List<ItemWorld.Post> found = ItemWorld.posts(dataSource, site).values().stream()
                .filter(post -> post.type().equals("wp_global_styles"))
                .filter(post -> post.title().equals("Custom Styles"))
                .filter(post -> !post.content().equals(SEEDED))
                .toList();
        assertThat(found).hasSize(1);
        return found.get(0);
    }

    private boolean seededGone(PostId seeded) throws InterruptedException {
        long until = System.currentTimeMillis() + WAIT_MILLIS;
        while (System.currentTimeMillis() < until) {
            if (!ItemWorld.everyPost(dataSource, site).containsKey(seeded.value())) {
                return true;
            }
            Thread.sleep(50);
        }
        return false;
    }

    private ImportId run(ImportSource export) throws Exception {
        ImportOptions options = new ImportOptions(false, false, true, Map.of(), Optional.empty(), Optional.empty());
        ImportId id = Identities.onSite(site, Identities.user(importer), () -> imports.start(site, export, options));
        assertThat(AuthorWorld.awaitEnd(dataSource, id))
                .as("the state of import %s: %s", id.value(), AuthorWorld.jobRow(dataSource, id))
                .isEqualTo("DONE");
        return id;
    }

    private ImportStatus status(ImportId id) throws Exception {
        Optional<ImportStatus> status = Identities.onSite(site, Identities.user(importer), () -> imports.status(id));
        assertThat(status).isPresent();
        return status.get();
    }
}
