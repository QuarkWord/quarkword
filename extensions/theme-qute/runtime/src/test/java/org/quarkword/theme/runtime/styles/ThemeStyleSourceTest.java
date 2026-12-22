package org.quarkword.theme.runtime.styles;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * A declared stylesheet's text is read only when the file still has the size the inline budget counted: a file of a
 * theme directory that grew or shrank since the build is linked instead, so the budget is never passed.
 */
class ThemeStyleSourceTest {

    @Test
    void aFileWhoseSizeChangedIsNotRead() {
        byte[] css = "body { margin: 0; }\n".getBytes(StandardCharsets.UTF_8);
        assertThat(ThemeStyleSource.sized(Optional.of(css), css.length)).contains("body { margin: 0; }\n");
        assertThat(ThemeStyleSource.sized(Optional.of(css), css.length - 1)).isEmpty();
        assertThat(ThemeStyleSource.sized(Optional.of(css), css.length + 1)).isEmpty();
        assertThat(ThemeStyleSource.sized(Optional.empty(), 0)).isEmpty();
        // bytes that are not UTF-8 are read as U+FFFD, the size counted in bytes
        byte[] latin = {'a', (byte) 0xE9, 'b'};
        assertThat(ThemeStyleSource.sized(Optional.of(latin), 3)).contains("a\uFFFDb");
    }
}
