package org.quarkword.importwxr.deployment;

import io.quarkus.maven.dependency.ArtifactKey;
import io.quarkus.test.QuarkusExtensionTest;
import java.util.Set;

/**
 * Test applications with the import module (and so the posts, taxonomy, outbound and security modules) on QuarkWord's
 * datasource; Dev Services starts the database. No Keycloak: identities are made by the tests (see
 * {@link Identities}), and {@link FakeUserProvisioner} stands in for the identity provider. The spool is under
 * {@code target}, as are the media files, and an idle worker looks for jobs every 200 ms. The global styles module and
 * the core blocks it needs are left out, unless asked for ({@link #withGlobalStyles}): they are on the test class path
 * only for the run of the global styles import tests.
 */
public final class ImportWxrApp {

    /** The spool directory of the test applications, relative to the module. */
    public static final String SPOOL = "target/import-spool";

    /** The modules only the global styles import tests have. */
    static final Set<ArtifactKey> GLOBAL_STYLES_MODULES = Set.of(
            ArtifactKey.of("org.quarkword", "quarkword-global-styles", "", "jar"),
            ArtifactKey.of("org.quarkword", "quarkword-global-styles-deployment", "", "jar"),
            ArtifactKey.of("org.quarkword", "quarkword-core-blocks", "", "jar"),
            ArtifactKey.of("org.quarkword", "quarkword-core-blocks-deployment", "", "jar"));

    private ImportWxrApp() {}

    public static QuarkusExtensionTest with(Class<?>... classes) {
        return app(false, false, classes);
    }

    /** As {@link #with}, with security in multisite mode ({@link TestMultisiteMode}): checks name their site. */
    public static QuarkusExtensionTest multisite(Class<?>... classes) {
        return app(true, false, classes);
    }

    /**
     * As {@link #with} or {@link #multisite}, with the global styles module and the core blocks; only for the test run
     * that has them on its class path.
     */
    public static QuarkusExtensionTest withGlobalStyles(boolean multisite, Class<?>... classes) {
        return app(multisite, true, classes);
    }

    private static QuarkusExtensionTest app(boolean multisite, boolean globalStyles, Class<?>... classes) {
        QuarkusExtensionTest app = new QuarkusExtensionTest();
        if (!globalStyles) {
            app.setExcludedDependencies(GLOBAL_STYLES_MODULES);
        }
        return app.withApplicationRoot(jar -> {
                    jar.addClasses(classes)
                            .addClasses(
                                    TestDb.class,
                                    ImportWxrApp.class,
                                    Jdbc.class,
                                    Failures.class,
                                    Identities.class,
                                    TestData.class,
                                    FakeUserProvisioner.class);
                    if (multisite) {
                        jar.addClasses(TestMultisiteMode.class);
                    }
                })
                .overrideConfigKey("quarkus.datasource.\"quarkword\".db-kind", TestDb.kind())
                .overrideConfigKey("quarkus.datasource.devservices.enabled", "false")
                .overrideConfigKey("quarkus.keycloak.devservices.enabled", "false")
                .overrideConfigKey("quarkus.oidc.tenant-enabled", "false")
                .overrideConfigKey("quarkus.http.test-port", "0")
                .overrideConfigKey("quarkus.http.test-ssl-port", "0")
                .overrideConfigKey("quarkword.import.spool-directory", SPOOL)
                .overrideConfigKey("quarkword.import.poll-interval", "200ms")
                .overrideConfigKey("quarkword.media.fs.directory", "target/media");
    }
}
