package org.quarkword.globalstyles.deployment;

import io.quarkus.test.QuarkusExtensionTest;

/**
 * Test applications with the global styles module (and so the posts, taxonomy, blocks and blocks-render modules) on
 * QuarkWord's datasource; Dev Services starts the database. No Keycloak: requests are anonymous. The WordPress core
 * data is on the test class path.
 */
public final class GlobalStylesApp {

    private GlobalStylesApp() {}

    public static QuarkusExtensionTest with(Class<?>... classes) {
        return new QuarkusExtensionTest()
                .withApplicationRoot(jar -> jar.addClasses(classes).addClasses(TestDb.class, GlobalStylesApp.class))
                .overrideConfigKey("quarkus.datasource.\"quarkword\".db-kind", TestDb.kind())
                .overrideConfigKey("quarkus.datasource.devservices.enabled", "false")
                .overrideConfigKey("quarkus.keycloak.devservices.enabled", "false")
                .overrideConfigKey("quarkus.oidc.tenant-enabled", "false")
                .overrideConfigKey("quarkus.http.test-port", "0")
                .overrideConfigKey("quarkus.http.test-ssl-port", "0");
    }
}
