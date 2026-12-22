package org.quarkword.it.theme;

import io.quarkus.test.junit.QuarkusIntegrationTest;
import org.junit.jupiter.api.Test;

/**
 * The packaged application (the JVM jar, or the native executable in CI) seeds the default theme, serves the installed
 * themes and serves their files, with the themes and their files read from the application itself, and resolves a
 * hybrid theme's templates through the application's test probe. The site switch and the block editor settings run in
 * JVM mode only: they are overridden here without {@code @Test}, so they do not run.
 */
@QuarkusIntegrationTest
class ThemeAppIT extends ThemeAppDbTest {

    @Override
    void aSiteSwitchedToAChild() {}

    @Override
    void editorSettingsFollowTheTheme() {}

    /** As {@code TemplatesAppDbTest}: a single post and a category archive on a site of the hybrid theme. */
    @Test
    void resolvesHybridTemplates() {
        TemplatesAppDbTest.resolvesHybridTemplates(this::as);
    }
}
