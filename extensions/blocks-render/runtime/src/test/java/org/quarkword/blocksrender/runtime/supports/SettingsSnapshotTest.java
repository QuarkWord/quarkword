package org.quarkword.blocksrender.runtime.supports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.blocksrender.runtime.ScopeAccess;

/**
 * BS35 and hazard 17: the global settings and styles are fetched once per request and shared by every support; a
 * fresh scope reads them again.
 */
class SettingsSnapshotTest {

    /** A settings bean that counts how often its trees are copied. */
    static final class Counting implements GlobalSettings {
        final AtomicInteger reads = new AtomicInteger();
        final ThemeFixture fixture;

        Counting(String theme) {
            this.fixture = ThemeFixture.load(theme);
        }

        @Override
        public JsonNode settings() {
            reads.incrementAndGet();
            return fixture.globalSettings().settings();
        }

        @Override
        public JsonNode styles() {
            reads.incrementAndGet();
            return fixture.globalSettings().styles();
        }

        @Override
        public boolean themeHasThemeJson() {
            return fixture.globalSettings().themeHasThemeJson();
        }
    }

    @Test
    void readOncePerScope() {
        Counting block = new Counting("block");
        Counting classic = new Counting("classic");
        SettingsSnapshot first = ScopeAccess.run(() -> {
            SettingsSnapshot a = SettingsSnapshot.of(ScopeAccess.current(), block);
            SettingsSnapshot b = SettingsSnapshot.of(ScopeAccess.current(), block);
            // a later caller with another source still gets the scope's snapshot
            SettingsSnapshot c = SettingsSnapshot.of(ScopeAccess.current(), classic);
            assertThat(b).isSameAs(a);
            assertThat(c).isSameAs(a);
            assertThat(a.settings()).isSameAs(a.settings());
            return a;
        });
        assertThat(block.reads).hasValue(2);
        assertThat(classic.reads).hasValue(0);
        assertThat(first.themeHasThemeJson()).isTrue();
        assertThat(first.setting("spacing", "blockGap").map(JsonNode::asBoolean))
                .contains(true);
        assertThat(first.style("spacing", "blockGap").map(JsonNode::asText)).contains("24px");
        assertThat(first.setting("spacing", "blockGap", "nope")).isEmpty();
        assertThat(first.setting("nope")).isEmpty();
        assertThat(first.style("nope", "deeper")).isEmpty();

        SettingsSnapshot second = ScopeAccess.run(() -> SettingsSnapshot.of(ScopeAccess.current(), classic));
        assertThat(second).isNotSameAs(first);
        assertThat(block.reads).hasValue(2);
        assertThat(classic.reads).hasValue(2);
        assertThat(second.themeHasThemeJson()).isFalse();
        assertThat(second.setting("spacing", "blockGap").map(JsonNode::isNull)).contains(true);
        assertThat(second.style("spacing", "blockGap").map(JsonNode::asText)).contains("24px");
    }

    /** Without a container the one-argument form has no bean to read; a snapshot already held is still answered. */
    @Test
    void containerFormNeedsAContainerOnlyOnTheFirstRead() {
        ScopeAccess.run(() -> {
            assertThatThrownBy(() -> SettingsSnapshot.of(ScopeAccess.current()))
                    .isInstanceOf(IllegalStateException.class);
            SettingsSnapshot held = SettingsSnapshot.of(ScopeAccess.current(), new Counting("tjmin"));
            assertThat(SettingsSnapshot.of(ScopeAccess.current())).isSameAs(held);
            return null;
        });
    }
}
