package org.quarkword.coreblocks.deployment;

import io.quarkus.maven.dependency.ArtifactKey;
import io.quarkus.test.QuarkusExtensionTest;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.jboss.shrinkwrap.api.spec.JavaArchive;

/**
 * Test applications with the core blocks module (and so the blocks, blocks-render, posts, taxonomy, security and
 * persistence modules) on QuarkWord's datasource; Dev Services starts the database. No Keycloak: requests are
 * anonymous. The WordPress core data is on the test class path ({@code testing/wp-core-blocks}, in the data jar's
 * layout) for {@link #with} and left out by {@link #withoutCoreData}. The optional media module is on the test class
 * path (with the file-system storage and the ImageIO processor), so each application keeps its uploads apart.
 */
public final class CoreBlocksApp {

    /** The test module that holds the WordPress core data. */
    static final ArtifactKey CORE_DATA =
            ArtifactKey.of("org.quarkword.testing", "quarkword-test-wp-core-blocks", "", "jar");

    /** Where the values recorded with php for the tests are. */
    private static final String RESOURCES = "org/quarkword/coreblocks/deployment/";

    private CoreBlocksApp() {}

    /** An application with the WordPress core data. */
    public static QuarkusExtensionTest with(Class<?>... classes) {
        return app(Set.of(), jar -> {}, classes);
    }

    /** An application with the WordPress core data, whose archive {@code more} adds to (resources, for example). */
    public static QuarkusExtensionTest with(Consumer<JavaArchive> more, Class<?>... classes) {
        return app(Set.of(), more, classes);
    }

    /** An application without the WordPress core data, as an application without the data jar is. */
    public static QuarkusExtensionTest withoutCoreData(Class<?>... classes) {
        return app(Set.of(CORE_DATA), jar -> {}, classes);
    }

    private static QuarkusExtensionTest app(
            Set<ArtifactKey> excluded, Consumer<JavaArchive> more, Class<?>... classes) {
        return new QuarkusExtensionTest()
                .setExcludedDependencies(excluded)
                .withApplicationRoot(jar -> {
                    jar.addClasses(classes)
                            .addClasses(TestDb.class, CoreBlocksApp.class, Failures.class)
                            .addAsResource(RESOURCES + "icon-registry-7.1.3.sha256")
                            .addAsResource(RESOURCES + "registration-order-7.1.3.txt");
                    more.accept(jar);
                })
                .overrideConfigKey("quarkus.datasource.\"quarkword\".db-kind", TestDb.kind())
                .overrideConfigKey("quarkus.datasource.devservices.enabled", "false")
                .overrideConfigKey("quarkus.keycloak.devservices.enabled", "false")
                .overrideConfigKey("quarkus.oidc.tenant-enabled", "false")
                .overrideConfigKey("quarkus.http.test-port", "0")
                .overrideConfigKey("quarkus.http.test-ssl-port", "0")
                .overrideConfigKey("quarkword.media.fs.directory", "target/media-" + UUID.randomUUID());
    }
}
