package org.quarkword.lib.wpthemejson;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

/** QuarkWord's caps on the user's styles (WordPress has none). */
class UserDataLimitsTest {

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private static ObjectNode palette(int size, boolean keyed) {
        ObjectNode data = NODES.objectNode().put("version", 3);
        ObjectNode color = data.putObject("settings").putObject("color");
        ArrayNode list = keyed ? color.putObject("palette").putArray("custom") : color.putArray("palette");
        for (int i = 0; i < size; i++) {
            list.addObject().put("slug", "c" + i).put("color", "#000").put("name", "C" + i);
        }
        return data;
    }

    /** A document whose {@code settings.custom} holds this many nested arrays, the custom tree itself included. */
    private static ObjectNode deepCustom(int levels) {
        ObjectNode data = NODES.objectNode().put("version", 3);
        ObjectNode node = data.putObject("settings").putObject("custom");
        for (int i = 1; i < levels; i++) {
            node = node.putObject("a");
        }
        node.put("leaf", "1px");
        return data;
    }

    @Test
    void noneAcceptsTheHostileThemesSizes() {
        assertThat(UserDataLimits.none().check(TestThemes.hostile())).isEmpty();
        assertThat(UserDataLimits.none().check(palette(100_000, true))).isEmpty();
        assertThat(UserDataLimits.none().check(deepCustom(509))).isEmpty();
    }

    @Test
    void capsRejectWithTheReasonNamingThePath() {
        UserDataLimits limits = new UserDataLimits(100, 64);
        assertThat(limits.check(palette(100, true))).isEmpty();
        assertThat(limits.check(palette(101, true)))
                .contains("settings.color.palette.custom holds 101 presets, more than 100");
        assertThat(limits.check(palette(101, false)))
                .contains("settings.color.palette holds 101 presets, more than 100");
        // the document and settings count as two of the 64 arrays
        assertThat(limits.check(deepCustom(62))).isEmpty();
        assertThat(limits.check(deepCustom(63)))
                .contains("the user's styles nest more than 64 arrays at settings.custom" + ".a".repeat(62));
    }

    @Test
    void blockPresetListsAreCapped() {
        ObjectNode data = NODES.objectNode();
        ArrayNode sizes = data.putObject("settings")
                .putObject("blocks")
                .putObject("core/group")
                .putObject("typography")
                .putObject("fontSizes")
                .putArray("theme");
        for (int i = 0; i < 3; i++) {
            sizes.addObject().put("slug", "s" + i).put("size", "1px");
        }
        assertThat(new UserDataLimits(2, 0).check(data))
                .contains("settings.blocks.core/group.typography.fontSizes.theme holds 3 presets, more than 2");
        assertThat(new UserDataLimits(3, 0).check(data)).isEmpty();
    }

    @Test
    void defaultsAreOnAndDocumented() {
        UserDataLimits defaults = UserDataLimits.defaults();
        assertThat(defaults.maxSpacingScaleSteps()).isEqualTo(2_000_000L);
        assertThat(defaults.maxPresetsPerList()).isEqualTo(1_000);
        assertThat(defaults.maxDepth()).isEqualTo(64);
        assertThat(ThemeJsonEnvironment.of(java.util.List.of(), PhpSanitizeTitle.ascii())
                        .limits())
                .isEqualTo(defaults);
        assertThat(defaults.check(palette(1_000, true))).isEmpty();
        assertThat(defaults.check(palette(1_001, true))).isPresent();
        assertThat(defaults.check(TestThemes.hostile()))
                .contains("settings.blocks.core/paragraph.color.palette holds 3000 presets, more than 1000");
        assertThat(new UserDataLimits(10L))
                .isEqualTo(new UserDataLimits(10L, UserDataLimits.DEFAULT_MAX_PRESETS_PER_LIST, 64));
        assertThat(UserDataLimits.none()).isEqualTo(new UserDataLimits(0L, 0, 0));
    }

    @Test
    void negativeCapsAreRefused() {
        assertThatThrownBy(() -> new UserDataLimits(-1L, 0, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new UserDataLimits(0L, -1, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new UserDataLimits(0L, 0, -1)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void anyShapeIsChecked() {
        UserDataLimits limits = new UserDataLimits(1, 2);
        assertThat(limits.check(NODES.textNode("x"))).isEmpty();
        assertThat(limits.check(NODES.nullNode())).isEmpty();
        assertThat(limits.check(NODES.arrayNode().add(NODES.arrayNode()))).isEmpty();
        assertThat(limits.check(NODES.arrayNode().add(NODES.arrayNode().add(NODES.arrayNode()))))
                .contains("the user's styles nest more than 2 arrays at 0.0");
        ObjectNode odd = NODES.objectNode();
        odd.putObject("settings").putObject("color").put("palette", "red");
        assertThat(new UserDataLimits(1, 0).check(odd)).isEmpty();
    }

    @Test
    void reasonsAreSafeToLog() {
        // a key with control characters cannot start a new log line, and a long key is cut
        ObjectNode data = NODES.objectNode();
        String forged = "x\nERROR forged line\r\u007f";
        String longKey = "k".repeat(100);
        data.putObject(forged).putObject(longKey).putObject("a").put("b", 1);
        assertThat(new UserDataLimits(0, 3).check(data))
                .contains("the user's styles nest more than 3 arrays at x\\u000AERROR forged line\\u000D\\u007F."
                        + "k".repeat(64) + "....a");
        ObjectNode presets = NODES.objectNode();
        presets.putObject("settings")
                .putObject("blocks")
                .putObject("q/\u0000" + longKey)
                .putObject("color")
                .putArray("palette")
                .add(1)
                .add(2);
        assertThat(new UserDataLimits(1, 0).check(presets))
                .contains("settings.blocks.q/\\u0000" + "k".repeat(61)
                        + "....color.palette holds 2 presets, more than 1");
    }
}
