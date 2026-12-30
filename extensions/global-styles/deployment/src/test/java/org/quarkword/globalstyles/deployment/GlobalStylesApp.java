package org.quarkword.globalstyles.deployment;

import io.quarkus.test.QuarkusExtensionTest;
import java.util.List;

/**
 * Test applications with the global styles module (and so the posts, taxonomy, blocks and blocks-render modules) on
 * QuarkWord's datasource; Dev Services starts the database. No Keycloak: requests are anonymous. The WordPress core
 * data is on the test class path.
 */
public final class GlobalStylesApp {

    /** The files of the test themes {@link FolderThemeSourceFiles} reads, below {@code themes/}. */
    static final List<String> THEME_FILES = List.of(
            "qwgs-db-a/style.css",
            "qwgs-db-a/theme.json",
            "qwgs-db-a/templates/index.html",
            "qwgs-db-b/style.css",
            "qwgs-db-b/quarkword-theme.json",
            "qwgs-db-b/theme.json",
            "qwgs-db-b/templates/index.html",
            "qwgs-db-classic/style.css",
            "qwgs-db-classic/qute/index.html",
            "qwgs-db-kid/style.css",
            "qwgs-db-partials/style.css",
            "qwgs-db-partials/quarkword-theme.json",
            "qwgs-db-partials/theme.json",
            "qwgs-db-partials/templates/index.html",
            "qwgs-db-partials/styles/blocks/broken.json",
            "qwgs-db-partials/styles/blocks/card.json",
            "qwgs-db-partials/styles/blocks/fancy-only.json",
            "qwgs-db-partials/styles/blocks/old.json",
            "qwgs-db-partials/styles/blocks/spaced.json",
            "qwgs-db-partials/styles/null-types.json",
            "qwgs-db-partials-kid/style.css",
            "qwgs-db-partials-kid/styles/blocks/card.json",
            "qwgs-duotone/style.css",
            "qwgs-duotone/styles/01-alt.json",
            "qwgs-duotone/templates/index.html",
            "qwgs-duotone/theme.json",
            "qwrest/assets/day.png",
            "qwrest/assets/editor.css",
            "qwrest/assets/group.png",
            "qwrestkid/assets/bg.png",
            "qwrestkid/parts/kid-footer.html",
            "qwrestkid/style.css",
            "qwrestkid/styles/kid-dark.json",
            "qwrestkid/templates/kid-wide.html",
            "qwrestkid/templates/single.html",
            "qwrestkid/theme.json",
            "qwrest/parts/extra.html",
            "qwrest/parts/footer.html",
            "qwrest/parts/header.html",
            "qwrest/parts/sidebar.html",
            "qwrest/quarkword-theme.json",
            "qwrest/style.css",
            "qwrest/styles/01-night.json",
            "qwrest/styles/02-day.json",
            "qwrest/styles/blocks/card.json",
            "qwrest/styles/colors/warm.json",
            "qwrest/styles/sections/band.json",
            "qwrest/styles/typography/serif.json",
            "qwrest/templates/404.html",
            "qwrest/templates/archive.html",
            "qwrest/templates/home.html",
            "qwrest/templates/index.html",
            "qwrest/templates/page.html",
            "qwrest/templates/page-wide.html",
            "qwrest/templates/post-plain.html",
            "qwrest/templates/search.html",
            "qwrest/templates/single.html",
            "qwrest/theme.json");

    private GlobalStylesApp() {}

    public static QuarkusExtensionTest with(Class<?>... classes) {
        return app(false, classes);
    }

    /**
     * As {@link #with}, with the test themes ({@link FolderThemeSourceFiles}) and the JDBC, identity, race and styles
     * helpers.
     */
    public static QuarkusExtensionTest withThemes(Class<?>... classes) {
        return app(true, classes);
    }

    private static QuarkusExtensionTest app(boolean themes, Class<?>... classes) {
        return new QuarkusExtensionTest()
                .withApplicationRoot(jar -> {
                    jar.addClasses(classes).addClasses(TestDb.class, GlobalStylesApp.class);
                    if (themes) {
                        jar.addClasses(
                                FolderThemeSourceFiles.class,
                                TestData.class,
                                Jdbc.class,
                                Identities.class,
                                Races.class,
                                Eventually.class,
                                Styles.class);
                        for (String file : THEME_FILES) {
                            jar.addAsResource("themes/" + file);
                        }
                    }
                })
                .overrideConfigKey("quarkus.datasource.\"quarkword\".db-kind", TestDb.kind())
                .overrideConfigKey("quarkus.datasource.devservices.enabled", "false")
                .overrideConfigKey("quarkus.keycloak.devservices.enabled", "false")
                .overrideConfigKey("quarkus.oidc.tenant-enabled", "false")
                .overrideConfigKey("quarkus.http.test-port", "0")
                .overrideConfigKey("quarkus.http.test-ssl-port", "0");
    }
}
