package org.quarkword.core.theme;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Optional;
import org.junit.jupiter.api.Test;

class ThemeTermNamesTest {

    @Test
    void theStylesheetComesFirstThenTheCompatibleName() {
        assertThat(ThemeTermNames.of("qwa-kid", Optional.of("qwa-block"))).containsExactly("qwa-kid", "qwa-block");
    }

    @Test
    void withoutACompatibleNameOnlyTheStylesheet() {
        assertThat(ThemeTermNames.of("qwa-block", Optional.empty())).containsExactly("qwa-block");
    }

    @Test
    void anEmptyOrOwnCompatibleNameAddsNothing() {
        assertThat(ThemeTermNames.of("qwa-block", Optional.of(""))).containsExactly("qwa-block");
        assertThat(ThemeTermNames.of("qwa-block", Optional.of("qwa-block"))).containsExactly("qwa-block");
        // compared exactly: another case is another name
        assertThat(ThemeTermNames.of("qwa-block", Optional.of("QWA-Block"))).containsExactly("qwa-block", "QWA-Block");
    }

    @Test
    void theListCannotBeChanged() {
        assertThatThrownBy(() -> ThemeTermNames.of("a", Optional.of("b")).add("c"))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void nullArgumentsAreRefused() {
        assertThatThrownBy(() -> ThemeTermNames.of(null, Optional.empty())).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> ThemeTermNames.of("a", null)).isInstanceOf(NullPointerException.class);
    }
}
