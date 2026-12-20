package org.quarkword.posts.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class MetaRowsTest {

    @Test
    void addAppendsAndUniqueRefusesAKeyThatHasValues() {
        ObjectNode meta = JsonNodeFactory.instance.objectNode();
        assertThat(MetaRows.add(meta, "color", TextNode.valueOf("red"), false)).isTrue();
        assertThat(MetaRows.add(meta, "color", TextNode.valueOf("red"), false)).isTrue();
        assertThat(MetaRows.add(meta, "color", TextNode.valueOf("blue"), true)).isFalse();
        assertThat(MetaRows.values(meta, "color")).containsExactly(TextNode.valueOf("red"), TextNode.valueOf("red"));
        assertThat(meta.toString()).isEqualTo("{\"color\":[\"red\",\"red\"]}");
    }

    @Test
    void updateAddsChangesEveryValueAndReportsNoChange() {
        ObjectNode meta = JsonNodeFactory.instance.objectNode();
        assertThat(MetaRows.update(meta, "size", IntNode.valueOf(1))).isTrue();
        assertThat(MetaRows.update(meta, "size", IntNode.valueOf(1))).isFalse();
        MetaRows.add(meta, "size", IntNode.valueOf(2), false);
        assertThat(MetaRows.update(meta, "size", IntNode.valueOf(3))).isTrue();
        assertThat(MetaRows.values(meta, "size")).containsExactly(IntNode.valueOf(3), IntNode.valueOf(3));
        assertThat(MetaRows.update(meta, "size", IntNode.valueOf(3))).isFalse();
    }

    @Test
    void deleteRemovesAKeyOrMatchingValues() {
        ObjectNode meta = JsonNodeFactory.instance.objectNode();
        MetaRows.add(meta, "tag", TextNode.valueOf("a"), false);
        MetaRows.add(meta, "tag", TextNode.valueOf("b"), false);
        MetaRows.add(meta, "tag", TextNode.valueOf("a"), false);
        assertThat(MetaRows.delete(meta, "tag", TextNode.valueOf("a"))).isTrue();
        assertThat(MetaRows.values(meta, "tag")).containsExactly(TextNode.valueOf("b"));
        assertThat(MetaRows.delete(meta, "tag", TextNode.valueOf("z"))).isFalse();
        assertThat(MetaRows.delete(meta, "tag")).isTrue();
        assertThat(meta.has("tag")).isFalse();
        assertThat(MetaRows.delete(meta, "tag")).isFalse();
    }

    @Test
    void deleteWithAnEmptyNullOrFalseValueDeletesEveryValue() {
        for (JsonNode all : Arrays.asList(TextNode.valueOf(""), NullNode.instance, BooleanNode.FALSE, null)) {
            ObjectNode meta = JsonNodeFactory.instance.objectNode();
            MetaRows.add(meta, "tag", TextNode.valueOf("a"), false);
            MetaRows.add(meta, "tag", TextNode.valueOf("b"), false);
            assertThat(MetaRows.delete(meta, "tag", all)).isTrue();
            assertThat(meta.has("tag")).isFalse();
            assertThat(MetaRows.delete(meta, "tag", all)).isFalse();
        }
        ObjectNode meta = JsonNodeFactory.instance.objectNode();
        MetaRows.add(meta, "n", IntNode.valueOf(0), false);
        MetaRows.add(meta, "n", IntNode.valueOf(1), false);
        assertThat(MetaRows.delete(meta, "n", IntNode.valueOf(0))).isTrue();
        assertThat(MetaRows.values(meta, "n")).containsExactly(IntNode.valueOf(1));
    }

    @Test
    void emptyKeysAndZeroAreNotKeys() {
        assertThat(MetaRows.validKey("")).isFalse();
        assertThat(MetaRows.validKey("0")).isFalse();
        assertThat(MetaRows.validKey("_wp_old_slug")).isTrue();
    }

    @Test
    void keysAreProtectedAsWordPressDecides() {
        // WordPress 7.1.3's is_protected_meta: printable ASCII and the bytes of Latin-1 letters count, every other
        // byte of the key's UTF-8 is skipped, and the key is protected when what counts starts with an underscore
        String zeroWidthSpace = "\u200B";
        String control = "\u0001";
        assertThat(MetaRows.protectedKey("_secret")).isTrue();
        assertThat(MetaRows.protectedKey("\t_secret")).isTrue();
        assertThat(MetaRows.protectedKey("\u007F_secret")).isTrue();
        assertThat(MetaRows.protectedKey("_")).isTrue();
        assertThat(MetaRows.protectedKey("secret")).isFalse();
        assertThat(MetaRows.protectedKey("a_secret")).isFalse();
        assertThat(MetaRows.protectedKey(" _secret")).isFalse();
        assertThat(MetaRows.protectedKey("")).isFalse();
        assertThat(MetaRows.protectedKey(zeroWidthSpace + control)).isFalse();
        // the zero-width space's first byte (0xE2) is a Latin-1 letter, so it hides the underscore
        assertThat(MetaRows.protectedKey(zeroWidthSpace + "_secret")).isFalse();
        assertThat(MetaRows.protectedKey(control + zeroWidthSpace + "_secret")).isFalse();
        assertThat(MetaRows.protectedKey("\u00E9_x")).isFalse();
        // a Hebrew letter's bytes (0xD7 0x90) are both skipped; 0xD7 0xAA (U+05EA) keeps its second byte
        assertThat(MetaRows.protectedKey("\u05D0_x")).isTrue();
        assertThat(MetaRows.protectedKey("\u05D0\u05D1_x")).isTrue();
        assertThat(MetaRows.protectedKey("\t\u05D0_x")).isTrue();
        assertThat(MetaRows.protectedKey("\u05D0_")).isTrue();
        assertThat(MetaRows.protectedKey("\u05EA_x")).isFalse();
        assertThat(MetaRows.protectedKey("\u05D0a_x")).isFalse();
        assertThat(MetaRows.protectedKey("\u00E9\u05D0_x")).isFalse();
        assertThat(MetaRows.protectedKey("\u05D0\u00E9_x")).isFalse();
        assertThat(MetaRows.protectedKey("\u05D0\u200B_x")).isFalse();
        assertThat(MetaRows.protectedKey("\u05C0\u05D0 _x")).isFalse();
        assertThat(MetaRows.protectedKey("\u05D0")).isFalse();
        assertThat(MetaRows.protectedKey("\u05D0\uD83D\uDE00_x")).isFalse();
    }

    @Test
    void everyCharacterBeforeAnUnderscoreIsJudgedAsWordPressJudgesIt() {
        // the code points c for which WordPress 7.1.3 holds c + "_x" protected, in the locales C, C.UTF-8 and
        // en_US.UTF-8 alike
        String expected = "0-1F,5F,7F,5C0-5E9,5EB-5F4,5F6-5F9,5FB-5FF";
        StringBuilder ranges = new StringBuilder();
        int start = -1;
        int previous = -2;
        for (int c = 0; c <= Character.MAX_CODE_POINT; c++) {
            if (c >= Character.MIN_SURROGATE && c <= Character.MAX_SURROGATE) {
                continue;
            }
            if (!MetaRows.protectedKey(new String(Character.toChars(c)) + "_x")) {
                continue;
            }
            if (start >= 0 && previous != c - 1) {
                ranges.append(range(start, previous)).append(',');
                start = c;
            } else if (start < 0) {
                start = c;
            }
            previous = c;
        }
        if (start >= 0) {
            ranges.append(range(start, previous));
        }
        assertThat(ranges.toString()).isEqualTo(expected);
    }

    private static String range(int from, int to) {
        return from == to
                ? Integer.toHexString(from).toUpperCase()
                : Integer.toHexString(from).toUpperCase() + "-"
                        + Integer.toHexString(to).toUpperCase();
    }
}
