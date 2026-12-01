package org.quarkword.front.deployment;

import io.quarkus.maven.dependency.ArtifactKey;
import io.quarkus.test.QuarkusExtensionTest;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.jboss.shrinkwrap.api.spec.JavaArchive;

/**
 * Test applications with the front module (and so the posts, taxonomy, security and persistence modules) on
 * QuarkWord's datasource; Dev Services starts the database. No Keycloak: requests are anonymous. The multisite module
 * is on the test class path and turns itself on, so {@link #with} turns it off for a single site and
 * {@link #multisite} keeps it on. The HTTP layer trusts {@code X-Forwarded-Proto}, so a test can make an https request.
 * The blocks-render module (with the blocks, oembed and outbound modules it brings) is on the test class path for
 * {@link #withBlocksRender} alone: every other application is built without it, as an application without that module
 * is.
 */
public final class FrontApp {

    /** The blocks-render module and the modules only it brings to the test class path. */
    private static final Set<ArtifactKey> BLOCKS_RENDER = Set.of(
            ArtifactKey.of("org.quarkword", "quarkword-blocks-render", "", "jar"),
            ArtifactKey.of("org.quarkword", "quarkword-blocks-render-deployment", "", "jar"),
            ArtifactKey.of("org.quarkword", "quarkword-blocks", "", "jar"),
            ArtifactKey.of("org.quarkword", "quarkword-blocks-deployment", "", "jar"),
            ArtifactKey.of("org.quarkword", "quarkword-oembed", "", "jar"),
            ArtifactKey.of("org.quarkword", "quarkword-oembed-deployment", "", "jar"),
            ArtifactKey.of("org.quarkword", "quarkword-outbound", "", "jar"),
            ArtifactKey.of("org.quarkword", "quarkword-outbound-deployment", "", "jar"));

    private FrontApp() {}

    /** A single-site install with the blocks-render module: pages render through WordPress's chains. */
    public static QuarkusExtensionTest withBlocksRender(Class<?>... classes) {
        return app(jar -> {}, true, classes).overrideConfigKey("quarkword.multisite.enabled", "false");
    }

    /** A single-site install: every request belongs to the main site. */
    public static QuarkusExtensionTest with(Class<?>... classes) {
        return app(classes).overrideConfigKey("quarkword.multisite.enabled", "false");
    }

    /** A multisite install: the multisite module (an optional dependency of this one) turned on. */
    public static QuarkusExtensionTest multisite(Class<?>... classes) {
        return app(classes).overrideConfigKey("quarkword.multisite.enabled", "true");
    }

    /** A single-site install whose application archive {@code more} adds to (resources, say). */
    public static QuarkusExtensionTest with(Consumer<JavaArchive> more, Class<?>... classes) {
        return app(more, classes).overrideConfigKey("quarkword.multisite.enabled", "false");
    }

    /** For tests whose build or start must fail: no database is started. */
    public static QuarkusExtensionTest buildOnly(Class<?>... classes) {
        return with(classes).overrideConfigKey("quarkus.datasource.\"quarkword\".devservices.enabled", "false");
    }

    private static QuarkusExtensionTest app(Class<?>... classes) {
        return app(jar -> {}, classes);
    }

    private static QuarkusExtensionTest app(Consumer<JavaArchive> more, Class<?>... classes) {
        return app(more, false, classes);
    }

    private static QuarkusExtensionTest app(Consumer<JavaArchive> more, boolean blocksRender, Class<?>... classes) {
        return new QuarkusExtensionTest()
                .setExcludedDependencies(blocksRender ? Set.of() : BLOCKS_RENDER)
                .withApplicationRoot(jar -> more.accept(jar.addClasses(classes)
                        .addClasses(
                                TestDb.class,
                                FrontApp.class,
                                Http.class,
                                Jdbc.class,
                                Failures.class,
                                TestData.class,
                                Identities.class)))
                .overrideConfigKey("quarkus.datasource.\"quarkword\".db-kind", TestDb.kind())
                .overrideConfigKey("quarkus.datasource.devservices.enabled", "false")
                .overrideConfigKey("quarkus.keycloak.devservices.enabled", "false")
                .overrideConfigKey("quarkus.oidc.tenant-enabled", "false")
                .overrideConfigKey("quarkus.http.test-port", "0")
                .overrideConfigKey("quarkus.http.test-ssl-port", "0")
                .overrideConfigKey("quarkus.http.proxy.proxy-address-forwarding", "true")
                // the optional media module is on the test class path: each application keeps its uploads apart
                .overrideConfigKey("quarkword.media.fs.directory", "target/media-" + UUID.randomUUID());
    }
}
