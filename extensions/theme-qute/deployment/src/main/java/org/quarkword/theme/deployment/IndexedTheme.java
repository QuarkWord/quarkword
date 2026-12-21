package org.quarkword.theme.deployment;

import org.quarkword.theme.runtime.RecordedTheme;

/**
 * A theme the build indexed.
 *
 * @param theme the theme as the running application sees it
 * @param styleLocation where its {@code style.css} is, for the build's messages
 */
record IndexedTheme(RecordedTheme theme, String styleLocation) {}
