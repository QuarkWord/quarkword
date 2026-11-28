package org.quarkword.blocksrender.deployment;

import io.quarkus.test.QuarkusExtensionTest;
import java.util.UUID;

/**
 * Test applications with the blocks-render module (and so the blocks, posts, oembed, outbound, security and
 * persistence modules) on QuarkWord's datasource; Dev Services starts the database. No Keycloak: requests are
 * anonymous. The optional media module is on the test class path (with the file-system storage and the ImageIO
 * processor), so each application keeps its uploads apart.
 */
public final class BlocksRenderApp {

    private BlocksRenderApp() {}

    public static QuarkusExtensionTest with(Class<?>... classes) {
        return new QuarkusExtensionTest()
                .withApplicationRoot(jar -> jar.addClasses(classes).addClasses(TestDb.class, BlocksRenderApp.class))
                .overrideConfigKey("quarkus.datasource.\"quarkword\".db-kind", TestDb.kind())
                .overrideConfigKey("quarkus.datasource.devservices.enabled", "false")
                .overrideConfigKey("quarkus.keycloak.devservices.enabled", "false")
                .overrideConfigKey("quarkus.oidc.tenant-enabled", "false")
                .overrideConfigKey("quarkus.http.test-port", "0")
                .overrideConfigKey("quarkus.http.test-ssl-port", "0")
                .overrideConfigKey("quarkword.media.fs.directory", "target/media-" + UUID.randomUUID());
    }
}
