package org.quarkword.it.theme;

import io.quarkus.test.junit.QuarkusIntegrationTest;

/**
 * The packaged application (the JVM jar, or the native executable in CI) seeds the default theme, serves the installed
 * themes and serves their files, with the themes and their files read from the application itself. The site switch and
 * the block editor settings run in JVM mode only: they are overridden here without {@code @Test}, so they do not run.
 */
@QuarkusIntegrationTest
class ThemeAppIT extends ThemeAppDbTest {

    @Override
    void aSiteSwitchedToAChild() {}

    @Override
    void editorSettingsFollowTheTheme() {}
}
