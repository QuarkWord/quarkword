package org.quarkword.it.theme;

import static io.restassured.RestAssured.given;

import io.quarkus.test.junit.QuarkusIntegrationTest;
import io.restassured.specification.RequestSpecification;
import java.util.function.BiFunction;
import org.junit.jupiter.api.Test;

/**
 * The packaged application (the JVM jar, or the native executable in CI) seeds the default theme, serves the installed
 * themes and serves their files, with the themes and their files read from the application itself, resolves a hybrid
 * theme's templates through the application's test probe, renders whole pages of a block theme, a Qute theme and a
 * theme written with the Qute API, and renders and serves WordPress's default theme, read from the application.
 * The site switch and the block editor settings run in JVM mode only: they are overridden here without {@code @Test},
 * so they do not run.
 */
@QuarkusIntegrationTest
class ThemeAppIT extends ThemeAppDbTest {

    @Override
    void aSiteSwitchedToAChild() {}

    @Override
    void editorSettingsFollowTheTheme() {}

    /** The packaged application's database is not reachable from the test: the JVM-mode run checks the post. */
    @Override
    void seededStylesPost(String host, String stylesheet, long post) {}

    /** As {@code ThemePagesDbTest}: whole pages of the block theme and the Qute theme, as WordPress prints them. */
    @Test
    void rendersThemePages() {
        ThemePagesDbTest.pagesAsWordPress((user, host) -> {
            RequestSpecification request =
                    given().header("Host", host).redirects().follow(false);
            return user == null ? request : request.auth().oauth2(keycloak.getAccessToken(user));
        });
    }

    /** As {@code ThemeApiPagesDbTest}: whole pages of the theme written with the Qute API, as WordPress prints them. */
    @Test
    void rendersApiThemePages() {
        ThemeApiPagesDbTest.pagesAsWordPress((user, host) -> {
            RequestSpecification request =
                    given().header("Host", host).redirects().follow(false);
            return user == null ? request : request.auth().oauth2(keycloak.getAccessToken(user));
        });
    }

    /**
     * As {@code DefaultThemeAppDbTest}: the default theme's pages carry its structure, and its files (patterns, Qute
     * patterns and theme files read from the application) are served.
     */
    @Test
    void rendersTheDefaultTheme() {
        BiFunction<String, String, RequestSpecification> as = (user, host) -> {
            RequestSpecification request =
                    given().header("Host", host).redirects().follow(false);
            return user == null ? request : request.auth().oauth2(keycloak.getAccessToken(user));
        };
        DefaultThemeAppDbTest.pagesCarryTheThemesStructure(as);
        DefaultThemeAppDbTest.servesTheThemesFiles(as);
    }

    /** As {@code TemplatesAppDbTest}: a single post and a category archive on a site of the hybrid theme. */
    @Test
    void resolvesHybridTemplates() {
        TemplatesAppDbTest.resolvesHybridTemplates(this::as);
    }
}
