package org.quarkword.importwxr.deployment;

import io.quarkus.test.QuarkusExtensionTest;

/**
 * Test applications with the import module (and so the posts, taxonomy, outbound and security modules) on QuarkWord's
 * datasource; Dev Services starts the database. No Keycloak: identities are made by the tests (see
 * {@link Identities}), and {@link FakeUserProvisioner} stands in for the identity provider. The spool is under
 * {@code target}, as are the media files, and an idle worker looks for jobs every 200 ms.
 */
public final class ImportWxrApp {

    /** The spool directory of the test applications, relative to the module. */
    public static final String SPOOL = "target/import-spool";

    private ImportWxrApp() {}

    public static QuarkusExtensionTest with(Class<?>... classes) {
        return app(false, classes);
    }

    /** As {@link #with}, with security in multisite mode ({@link TestMultisiteMode}): checks name their site. */
    public static QuarkusExtensionTest multisite(Class<?>... classes) {
        return app(true, classes);
    }

    private static QuarkusExtensionTest app(boolean multisite, Class<?>... classes) {
        return new QuarkusExtensionTest()
                .withApplicationRoot(jar -> {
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
