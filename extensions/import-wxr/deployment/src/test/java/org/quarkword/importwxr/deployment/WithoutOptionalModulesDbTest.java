package org.quarkword.importwxr.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.Arc;
import io.quarkus.maven.dependency.ArtifactKey;
import io.quarkus.test.QuarkusExtensionTest;
import io.restassured.RestAssured;
import jakarta.enterprise.inject.Any;
import jakarta.enterprise.inject.spi.Bean;
import jakarta.inject.Inject;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.importwxr.ImportId;
import org.quarkword.importwxr.ImportOptions;
import org.quarkword.importwxr.ImportStatus;
import org.quarkword.importwxr.WxrImports;
import org.quarkword.importwxr.runtime.ImportWorker;

/**
 * An application with the import module and without its optional neighbours: the media library (with its storage
 * and image processor), the REST API and the front are left out of the build. It starts; an import of the fixture
 * export leaves the attachments out and counts them, imports everything else, and rewrites the export's links to the
 * site's address, which comes from the site's own record without the front; and there are no import routes.
 */
@EnabledIfSystemProperty(named = "without.optional.modules", matches = "media,rest-wp-v2,front")
class WithoutOptionalModulesDbTest {

    private static final Set<ArtifactKey> OPTIONAL_MODULES = Set.of(
            ArtifactKey.of("org.quarkword", "quarkword-media", "", "jar"),
            ArtifactKey.of("org.quarkword", "quarkword-media-deployment", "", "jar"),
            ArtifactKey.of("org.quarkword", "quarkword-media-storage-fs", "", "jar"),
            ArtifactKey.of("org.quarkword", "quarkword-media-storage-fs-deployment", "", "jar"),
            ArtifactKey.of("org.quarkword", "quarkword-media-image-imageio", "", "jar"),
            ArtifactKey.of("org.quarkword", "quarkword-media-image-imageio-deployment", "", "jar"),
            ArtifactKey.of("org.quarkword", "quarkword-rest-wp-v2", "", "jar"),
            ArtifactKey.of("org.quarkword", "quarkword-rest-wp-v2-deployment", "", "jar"),
            ArtifactKey.of("org.quarkword", "quarkword-front", "", "jar"),
            ArtifactKey.of("org.quarkword", "quarkword-front-deployment", "", "jar"));

    private static final Duration WAIT = Duration.ofSeconds(120);

    /** The optional neighbours, and the global styles modules no application of this run has. */
    private static Set<ArtifactKey> withoutGlobalStyles() {
        Set<ArtifactKey> excluded = new HashSet<>(OPTIONAL_MODULES);
        excluded.addAll(ImportWxrApp.GLOBAL_STYLES_MODULES);
        return excluded;
    }

    @RegisterExtension
    static final QuarkusExtensionTest app = new QuarkusExtensionTest()
            .setExcludedDependencies(withoutGlobalStyles())
            .withApplicationRoot(jar -> jar.addClasses(
                    WithoutOptionalModulesDbTest.class,
                    ItemWorld.class,
                    TermWorld.class,
                    AuthorWorld.class,
                    AuthorWorld.Log.class,
                    TestDb.class,
                    ImportWxrApp.class,
                    Jdbc.class,
                    Failures.class,
                    Identities.class,
                    TestData.class,
                    FakeUserProvisioner.class))
            // as ImportWxrApp's applications, without the media library's setting
            .overrideConfigKey("quarkus.datasource.\"quarkword\".db-kind", TestDb.kind())
            .overrideConfigKey("quarkus.datasource.devservices.enabled", "false")
            .overrideConfigKey("quarkus.keycloak.devservices.enabled", "false")
            .overrideConfigKey("quarkus.oidc.tenant-enabled", "false")
            .overrideConfigKey("quarkus.http.test-port", "0")
            .overrideConfigKey("quarkus.http.test-ssl-port", "0")
            .overrideConfigKey("quarkword.import.spool-directory", ImportWxrApp.SPOOL)
            .overrideConfigKey("quarkword.import.poll-interval", "200ms");

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    WxrImports imports;

    @Inject
    ImportWorker worker;

    SiteId site;

    UserId importer;

    @BeforeEach
    void aSiteAndItsImporter() throws InterruptedException {
        worker.startForTest();
        AuthorWorld.clean(dataSource);
        ItemWorld.clean(dataSource);
        site = TestData.site(dataSource);
        importer = AuthorWorld.profile(dataSource, "importer", null);
        // on a single site the main site's roles count
        TestData.member(dataSource, TestData.MAIN, importer, "[\"administrator\"]");
        TestData.member(dataSource, site, importer, "[\"administrator\"]");
    }

    @AfterEach
    void noJobStaysActive() throws InterruptedException {
        worker.startForTest();
        AuthorWorld.awaitNoActiveJob(dataSource);
    }

    @Test
    void theModulesThatNeedTheNeighboursAreLeftOut() {
        for (Bean<?> bean : Arc.container().beanManager().getBeans(Object.class, Any.Literal.INSTANCE)) {
            assertThat(bean.getBeanClass().getName())
                    .doesNotEndWith(".AttachmentStep")
                    .doesNotEndWith(".AttachmentFetcher")
                    .doesNotEndWith(".ImportRoutes")
                    .doesNotStartWith("org.quarkword.media.")
                    .doesNotStartWith("org.quarkword.restwp.")
                    .doesNotStartWith("org.quarkword.front.");
        }
        // no REST API: the import route is no route
        assertThat(RestAssured.given()
                        .header("Host", "localhost")
                        .get("/wp-json/quarkword/v1/imports")
                        .statusCode())
                .isEqualTo(404);
    }

    @Test
    void attachmentsAreLeftOutAndCountedAndTheRestIsImported() throws Exception {
        // fetching on, as by default: there is no media library to hold a file
        ImportId id = Identities.onSite(
                site,
                Identities.user(importer),
                () -> imports.start(
                        site,
                        AuthorWorld.fixture(),
                        new ImportOptions(true, true, true, Map.of(), Optional.empty(), Optional.empty())));
        assertThat(TermWorld.awaitEnd(dataSource, id, WAIT)).isEqualTo("DONE");
        ImportStatus status = Identities.onSite(site, Identities.user(importer), () -> imports.status(id))
                .orElseThrow();
        // the eleven attachments of the export, which the media library stores elsewhere, are skipped here
        assertThat(status.skipped()).containsEntry("attachments", 11L);
        assertThat(status.counts())
                // the site has no post the export's "Dup" matches: it is created too
                .containsEntry("posts_created", 17L)
                .doesNotContainKey("posts_existing")
                .doesNotContainKey("attachments_created")
                .doesNotContainKey("attachments_without_file");
        assertThat(ItemWorld.posts(dataSource, site).values())
                .isNotEmpty()
                .noneMatch(post -> post.type().equals("attachment"));
        // the links of the export moved to the site's address, from its record
        ItemWorld.Post hundred = ItemWorld.posts(dataSource, site).get(100L);
        String siteUrl = ItemWorld.siteUrl(dataSource, site);
        assertThat(hundred.content())
                .contains("<a href=\"" + siteUrl + "/?p=104\">page</a>")
                .contains("<img src=\"" + siteUrl + "/wp-content/uploads/2019/03/photo-300x200.png\"")
                .doesNotContain("href=\"http://127.0.0.1:8099/old");
        // the featured image names an attachment the import does not have: it stays unset
        assertThat(hundred.meta().has("_thumbnail_id")).isFalse();
    }

    /** The classes of the modules this application leaves out, which the test class path must not hold either. */
    private static final List<String> LEFT_OUT_CLASSES =
            List.of("org.quarkword.media.Media", "org.quarkword.restwp.Endpoint", "org.quarkword.front.FrontFlags");

    @Test
    void theLeftOutModulesAreNotOnTheClassPath() {
        for (String type : LEFT_OUT_CLASSES) {
            assertThatThrownBy(() ->
                            Class.forName(type, false, Thread.currentThread().getContextClassLoader()))
                    .as(type)
                    .isInstanceOf(ClassNotFoundException.class);
        }
    }
}
