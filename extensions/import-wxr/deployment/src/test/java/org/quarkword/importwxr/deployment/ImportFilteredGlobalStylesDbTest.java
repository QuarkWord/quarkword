package org.quarkword.importwxr.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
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
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.core.theme.Themes;
import org.quarkword.importwxr.ImportId;
import org.quarkword.importwxr.ImportOptions;
import org.quarkword.importwxr.ImportSource;
import org.quarkword.importwxr.ImportStatus;
import org.quarkword.importwxr.WxrImports;
import org.quarkword.importwxr.runtime.ImportWorker;

/**
 * Global styles imported in a network, where every save of an import is filtered, in an application with the global
 * styles module: they are stored as WordPress's global styles filter leaves them (no custom CSS, no unsafe background,
 * the flag last), not left out.
 */
@EnabledIfSystemProperty(named = "with.global.styles", matches = "true")
class ImportFilteredGlobalStylesDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = ImportWxrApp.withGlobalStyles(
            true,
            ImportFilteredGlobalStylesDbTest.class,
            GlobalStylesExports.class,
            ItemWorld.class,
            TermWorld.class,
            AuthorWorld.class,
            AuthorWorld.Log.class);

    /** What WordPress stores for {@link GlobalStylesExports#STYLES} imported with its filters on. */
    static final String FILTERED = "{\"version\":3,\"settings\":{\"color\":{\"palette\":{\"custom\":[{\"slug\":\"bad\","
            + "\"color\":\"red;}body{background:red\",\"name\":\"Bad\"},{\"slug\":\"ok\",\"color\":\"#00ff00\","
            + "\"name\":\"Ok\"}]}}},\"styles\":{\"color\":{\"text\":\"#0000ff\"},\"blocks\":{\"core/paragraph\":"
            + "{\"color\":{\"text\":\"#010101\"}}}},\"isGlobalStylesUserThemeJSON\":true}";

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
    void hc50FilteredImportStoresFilteredStyles() throws Exception {
        String stylesheet = Identities.onSite(
                site,
                Identities.system(),
                () -> Arc.container().instance(Themes.class).get().active().stylesheet());

        ImportId id = run(GlobalStylesExports.styles(stylesheet));

        ItemWorld.Post stored = styles();
        assertThat(stored.content()).isEqualTo(FILTERED);
        assertThat(ItemWorld.terms(dataSource, stored.id())).hasSize(1);
        ImportStatus status = status(id);
        assertThat(status.skipped()).doesNotContainKey("wp_global_styles");
        assertThat(status.problems())
                .filteredOn(problem -> problem.code().startsWith("post_"))
                .isEmpty();
    }

    @Test
    void aNetworkImportStoresTheStylesWordPressStored() throws Exception {
        // WordPress's recorded import of the same export by a site administrator of a network
        JsonNode wordpress = ItemWorld.wordpress("kses-network-siteadmin");
        JsonNode theirs = ItemWorld.wordpressPosts(wordpress).get(8002L);
        assertThat(theirs.path("post_type").asText()).isEqualTo("wp_global_styles");

        run(ItemWorld.kses());

        assertThat(styles().content()).isEqualTo(theirs.path("post_content").asText());
    }

    /** The site's only global styles post. */
    private ItemWorld.Post styles() {
        List<ItemWorld.Post> found = ItemWorld.posts(dataSource, site).values().stream()
                .filter(post -> post.type().equals("wp_global_styles"))
                .toList();
        assertThat(found).hasSize(1);
        return found.get(0);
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
