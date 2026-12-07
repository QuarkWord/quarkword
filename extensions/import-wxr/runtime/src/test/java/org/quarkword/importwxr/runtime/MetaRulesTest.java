package org.quarkword.importwxr.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.LongNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;
import org.quarkword.core.UserId;
import org.quarkword.lib.wxr.WxrMeta;
import org.quarkword.posts.PostImports;

/**
 * Which meta rows of an export get a row, and what a value is stored as. The post meta cases follow what WordPress
 * stored for the same rows in its recorded imports; where QuarkWord keeps a value WordPress loses, the test says so.
 */
class MetaRulesTest {

    /** The export's author 2 is the user 71 here; nobody else is known. */
    private static final Map<Long, UserId> AUTHORS = Map.of(2L, UserId.of(71));

    private static MetaRules.PostRows rows(String... pairs) {
        List<WxrMeta> meta = new ArrayList<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            meta.add(new WxrMeta(pairs[i], pairs[i + 1]));
        }
        return MetaRules.postMeta(meta, AUTHORS);
    }

    private static PostImports.MetaEntry text(String key, String value) {
        return new PostImports.MetaEntry(key, TextNode.valueOf(value));
    }

    @Test
    void theKeysWordPressNeverImportsForAPostAreLeftOut() {
        MetaRules.PostRows rows = rows(
                "_edit_lock", "1600000000:1",
                "_wp_attached_file", "2019/03/photo.png",
                "_wp_attachment_metadata", "a:0:{}",
                "_wp_font_face_file", "font.woff2",
                "kept", "v");

        assertThat(rows.entries()).containsExactly(text("kept", "v"));
        assertThat(rows.leftOut()).isEmpty();
        assertThat(rows.thumbnail()).isEmpty();
    }

    @Test
    void onlyTheExactKeysAreLeftOut() {
        // WordPress stored the upper-case key of the same rows
        assertThat(rows("_EDIT_LOCK", "1:1", "_edit_lock ", "1:1", "x_edit_lock", "1:1")
                        .entries())
                .containsExactly(text("_EDIT_LOCK", "1:1"), text("_edit_lock ", "1:1"), text("x_edit_lock", "1:1"));
    }

    @Test
    void theLastEditorIsTheUserTheAuthorWasMappedTo() {
        assertThat(rows("_edit_last", "2").entries())
                .containsExactly(new PostImports.MetaEntry("_edit_last", LongNode.valueOf(71)));
    }

    @Test
    void aNumberIsBuiltAsItReadsBackFromAJsonColumn() throws Exception {
        // the featured image the fix-ups set is stored as a JSON column reads it back
        for (long value :
                new long[] {0, 71, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MAX_VALUE + 1L, -9_000_000_000L}) {
            JsonNode built = MetaRules.number(value);
            assertThat(built).as("%d", value).isEqualTo(new ObjectMapper().readTree(built.toString()));
            assertThat(built.longValue()).isEqualTo(value);
        }
        assertThat(LongNode.valueOf(71)).isNotEqualTo(new ObjectMapper().readTree("71"));
    }

    @Test
    void theLastEditorIsReadAsWordPressReadsANumber() {
        // WordPress stored the mapped user for the first three; the others are numbers to PHP the same way
        for (String value : List.of(" 2", "2abc", "02", "+2", "2.9", "\t2")) {
            assertThat(rows("_edit_last", value).entries())
                    .as(value)
                    .containsExactly(new PostImports.MetaEntry("_edit_last", LongNode.valueOf(71)));
        }
    }

    @Test
    void aLastEditorTheExportDoesNotListIsLeftOut() {
        assertThat(rows("_edit_last", "77").entries()).isEmpty();
        assertThat(rows("_edit_last", "").entries()).isEmpty();
        assertThat(rows("_edit_last", "alice").entries()).isEmpty();
        assertThat(rows("_edit_last", "-2").entries()).isEmpty();
        assertThat(rows("_edit_last", "9".repeat(5_000)).entries()).isEmpty();
        assertThat(rows("_edit_last", "a:1:{i:0;i:2;}").entries()).isEmpty();
        assertThat(MetaRules.postMeta(List.of(new WxrMeta("_edit_last", null)), AUTHORS)
                        .entries())
                .isEmpty();
    }

    @Test
    void aFeaturedImageIsNotARowButTheItemsImage() {
        MetaRules.PostRows rows = rows("a", "1", "_thumbnail_id", "10", "b", "2");

        assertThat(rows.entries()).containsExactly(text("a", "1"), text("b", "2"));
        assertThat(rows.thumbnail()).isEqualTo(OptionalLong.of(10));
    }

    @Test
    void ofSeveralFeaturedImagesTheLastCounts() {
        assertThat(rows("_thumbnail_id", "540", "_thumbnail_id", "544").thumbnail())
                .isEqualTo(OptionalLong.of(544));
        assertThat(rows("_thumbnail_id", " 12abc").thumbnail()).isEqualTo(OptionalLong.of(12));
    }

    @Test
    void aFeaturedImageThatNamesNoPostIsAnOrdinaryRow() {
        MetaRules.PostRows rows = rows("_thumbnail_id", "abc", "_thumbnail_id", "0", "_thumbnail_id", "-5");

        assertThat(rows.thumbnail()).isEmpty();
        assertThat(rows.entries())
                .containsExactly(text("_thumbnail_id", "abc"), text("_thumbnail_id", "0"), text("_thumbnail_id", "-5"));
    }

    @Test
    void keysWordPressGivesNoRowGetNone() {
        String longest = "k".repeat(255);

        MetaRules.PostRows rows = rows("", "empty", "0", "zero", longest, "255", longest + "k", "256", "00", "kept");

        // WordPress stored the key of 255 characters and not the one of 256
        assertThat(rows.entries()).containsExactly(text(longest, "255"), text("00", "kept"));
        assertThat(MetaRules.postMeta(List.of(new WxrMeta(null, "v")), AUTHORS).entries())
                .isEmpty();
        assertThat(MetaRules.key("\uD83D\uDE00".repeat(255))).isTrue();
        assertThat(MetaRules.key("\uD83D\uDE00".repeat(256))).isFalse();
    }

    @Test
    void rowsKeepTheirOrderAndTheirDuplicates() {
        assertThat(rows("dup", "1", "plain", "back\\slash 'q'", "dup", "1").entries())
                .containsExactly(text("dup", "1"), text("plain", "back\\slash 'q'"), text("dup", "1"));
    }

    @Test
    void postMetaValuesAreReadAsEveryMetaValue() {
        MetaRules.PostRows rows = rows(
                "obj", "O:8:\"DateTime\":1:{s:4:\"date\";s:10:\"2020-01-01\";}",
                "list", "a:3:{i:0;s:1:\"a\";i:1;s:1:\"b\";i:2;s:1:\"c\";}",
                "padded", "  i:5;  ",
                // WordPress stores an empty text for the two that only look serialized, and no value for the null
                "bad_ser", "s:5:\"abc\";",
                "arr", "a:2:{s:1:\"a\";i:1;s:1:\"b\";s:5:\"x\\\"y\\z\";}",
                "null", "N;");

        assertThat(rows.entries())
                .extracting(PostImports.MetaEntry::key, entry -> entry.value().toString())
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("obj", "{\"date\":\"2020-01-01\"}"),
                        org.assertj.core.groups.Tuple.tuple("list", "[\"a\",\"b\",\"c\"]"),
                        org.assertj.core.groups.Tuple.tuple("padded", "5"),
                        org.assertj.core.groups.Tuple.tuple("bad_ser", "\"s:5:\\\"abc\\\";\""),
                        org.assertj.core.groups.Tuple.tuple(
                                "arr", "\"a:2:{s:1:\\\"a\\\";i:1;s:1:\\\"b\\\";s:5:\\\"x\\\\\\\"y\\\\z\\\";}\""),
                        org.assertj.core.groups.Tuple.tuple("null", "\"N;\""));
    }

    @Test
    void aValueThatCannotBeStoredIsNamed() {
        MetaRules.PostRows rows = rows("fits", "v", "huge", "v".repeat(MetaRules.MAX_TEXT + 1), "after", "w");

        assertThat(rows.entries()).containsExactly(text("fits", "v"), text("after", "w"));
        assertThat(rows.leftOut()).containsExactly("huge");
    }

    @Test
    void aNumberAtTheStartOfTextIsReadAsPhpReadsIt() {
        assertThat(MetaRules.phpInt("12")).isEqualTo(12);
        assertThat(MetaRules.phpInt(" \t\n\r\u000b\f12")).isEqualTo(12);
        assertThat(MetaRules.phpInt("-12abc")).isEqualTo(-12);
        assertThat(MetaRules.phpInt("+7")).isEqualTo(7);
        assertThat(MetaRules.phpInt("1e3")).isEqualTo(1000);
        assertThat(MetaRules.phpInt("1.9e1x")).isEqualTo(19);
        assertThat(MetaRules.phpInt(".5")).isZero();
        assertThat(MetaRules.phpInt("2.")).isEqualTo(2);
        assertThat(MetaRules.phpInt("")).isZero();
        assertThat(MetaRules.phpInt("abc")).isZero();
        assertThat(MetaRules.phpInt("-")).isZero();
        assertThat(MetaRules.phpInt("e5")).isZero();
        assertThat(MetaRules.phpInt("\u00a012")).isZero();
        assertThat(MetaRules.phpInt("99999999999999999999")).isEqualTo(Long.MAX_VALUE);
        assertThat(MetaRules.phpInt("-99999999999999999999")).isEqualTo(Long.MIN_VALUE);
        assertThat(MetaRules.phpInt("1e999")).isZero();
        assertThat(MetaRules.phpInt("9999999999999999999")).isEqualTo(Long.MAX_VALUE);
        assertThat(MetaRules.phpInt("0".repeat(30) + "5")).isEqualTo(5);
        // beyond any double: 0, as in PHP
        assertThat(MetaRules.phpInt("9".repeat(100_000))).isZero();
        assertThat(MetaRules.phpInt("1e" + "9".repeat(100_000))).isZero();
        assertThat(MetaRules.phpInt("0x1A")).isZero();
        assertThat(MetaRules.phpInt("1_000")).isEqualTo(1);
        assertThat(MetaRules.phpInt("\u0661\u0662")).isZero();
    }

    private static Optional<JsonNode> value(String raw) {
        return MetaRules.value(new WxrMeta("key", raw));
    }

    /** The stored value of {@code raw} as compact JSON text; "none" when it is left out. */
    private static String stored(String raw) {
        return value(raw).map(JsonNode::toString).orElse("none");
    }

    @Test
    void plainTextStaysText() {
        assertThat(value("red")).contains(TextNode.valueOf("red"));
        assertThat(value("42")).contains(TextNode.valueOf("42"));
        assertThat(value("  padded  ")).contains(TextNode.valueOf("  padded  "));
        assertThat(value("a\\b \"q\" &amp; <b>")).contains(TextNode.valueOf("a\\b \"q\" &amp; <b>"));
        assertThat(value("")).contains(TextNode.valueOf(""));
        assertThat(value(null)).contains(TextNode.valueOf(""));
        // not serialized to WordPress either
        assertThat(value("a:1:{broken")).contains(TextNode.valueOf("a:1:{broken"));
        assertThat(value("d:NAN;")).contains(TextNode.valueOf("d:NAN;"));
        assertThat(value("d:INF;")).contains(TextNode.valueOf("d:INF;"));
        assertThat(value("C:3:\"Foo\":2:{ab}")).contains(TextNode.valueOf("C:3:\"Foo\":2:{ab}"));
    }

    @Test
    void serializedValuesBecomeJson() {
        assertThat(stored("a:2:{i:0;s:1:\"x\";s:1:\"k\";i:5;}")).isEqualTo("{\"0\":\"x\",\"k\":5}");
        assertThat(stored("a:2:{i:0;s:1:\"x\";i:1;s:1:\"y\";}")).isEqualTo("[\"x\",\"y\"]");
        assertThat(stored("a:0:{}")).isEqualTo("[]");
        assertThat(stored("a:1:{s:1:\"a\";a:1:{s:1:\"b\";s:1:\"c\";}}")).isEqualTo("{\"a\":{\"b\":\"c\"}}");
        assertThat(stored("a:2:{s:1:\"a\";i:1;s:1:\"b\";b:0;}")).isEqualTo("{\"a\":1,\"b\":false}");
        assertThat(stored("a:2:{i:0;N;i:1;d:0.5;}")).isEqualTo("[null,0.5]");
        // surrounding whitespace is trimmed first, as WordPress trims it
        assertThat(stored(" a:1:{i:0;s:1:\"x\";} ")).isEqualTo("[\"x\"]");
        assertThat(stored("i:5;")).isEqualTo("5");
        assertThat(stored("i:-7;")).isEqualTo("-7");
        assertThat(stored("b:1;")).isEqualTo("true");
        assertThat(stored("b:0;")).isEqualTo("false");
        assertThat(stored("d:1.5;")).isEqualTo("1.5");
        assertThat(stored("d:1.0E+25;")).isEqualTo("1.0E+25");
        assertThat(stored("s:3:\"abc\";")).isEqualTo("\"abc\"");
    }

    @Test
    void anObjectIsAJsonObjectWhateverItsClass() {
        assertThat(stored("O:8:\"DateTime\":1:{s:4:\"date\";s:10:\"2020-01-01\";}"))
                .isEqualTo("{\"date\":\"2020-01-01\"}");
        assertThat(stored("O:8:\"stdClass\":2:{s:1:\"a\";i:1;s:1:\"b\";a:1:{i:0;i:2;}}"))
                .isEqualTo("{\"a\":1,\"b\":[2]}");
    }

    @Test
    void aBackReferenceIsACopy() {
        assertThat(stored("a:2:{i:0;a:1:{i:0;i:1;}i:1;R:2;}")).isEqualTo("[[1],[1]]");
        // an object named twice
        assertThat(stored("a:2:{i:0;O:1:\"A\":1:{s:1:\"p\";i:1;}i:1;r:2;}")).isEqualTo("[{\"p\":1},{\"p\":1}]");
    }

    @Test
    void backReferencesWhoseCopiesWouldBeTooLargeKeepTheValueAsText() {
        // a megabyte of text and the back-references to it: the copies of 16 hold as much as a value may, to the byte
        String megabyte = "x".repeat(1024 * 1024);
        String sixteen = repeated(megabyte, 16);
        String seventeen = repeated(megabyte, 17);
        // with fourteen the whole value, the text itself included, still fits
        String fourteen = repeated(megabyte, 14);

        assertThat(value(seventeen)).contains(TextNode.valueOf(seventeen));
        // sixteen copies are allowed, but with the text itself the value is longer than a value may be
        assertThat(value(sixteen)).contains(TextNode.valueOf(sixteen));
        assertThat(value(fourteen)).hasValueSatisfying(value -> {
            assertThat(value.size()).isEqualTo(15);
            assertThat(value.get(14).asText()).isEqualTo(megabyte);
        });
        // many back-references to little text are written out
        assertThat(value(repeated("abc", 500))).hasValueSatisfying(value -> {
            assertThat(value.size()).isEqualTo(501);
            assertThat(value.get(500).asText()).isEqualTo("abc");
        });
    }

    /** A serialized list of {@code text} and {@code references} back-references to it. */
    private static String repeated(String text, int references) {
        StringBuilder serialized = new StringBuilder("a:")
                .append(references + 1)
                .append(":{i:0;s:")
                .append(text.length())
                .append(":\"")
                .append(text)
                .append("\";");
        for (int i = 1; i <= references; i++) {
            serialized.append("i:").append(i).append(";R:2;");
        }
        return serialized.append('}').toString();
    }

    @Test
    void whatCannotBeReadOrKeptStaysTheTextItWas() {
        for (String raw : List.of(
                // looks serialized and is not
                "s:5:\"abc\";",
                "a:1:{s:1:\"x\";}",
                // PHP's null as the whole value
                "N;",
                // a class no site here has
                "E:7:\"Foo:Bar\";",
                "a:1:{i:0;E:7:\"Foo:Bar\";}",
                "a:1:{i:0;C:3:\"Foo\":2:{ab}}",
                // not a finite number, or beyond a double
                "d:1.0E+400;",
                "a:1:{i:0;d:INF;}",
                "a:1:{i:0;d:NAN;}",
                // a reference that loops
                "a:1:{i:0;R:1;}")) {
            assertThat(value(raw)).as(raw).contains(TextNode.valueOf(raw));
        }
    }

    @Test
    void nestingStopsAtWhatAStoredValueTakes() {
        String fits = "a:1:{i:0;".repeat(64) + "i:1;" + "}".repeat(64);
        String tooDeep = "a:1:{i:0;".repeat(65) + "i:1;" + "}".repeat(65);

        assertThat(stored(fits)).isEqualTo("[".repeat(64) + "1" + "]".repeat(64));
        assertThat(value(tooDeep)).contains(TextNode.valueOf(tooDeep));
    }

    @Test
    void aNameTheDatabaseCouldNotReadBackKeepsTheValueAsText() {
        String name = "k".repeat(MetaRules.MAX_NAME + 1);
        String raw = "a:1:{s:" + name.length() + ":\"" + name + "\";i:1;}";
        String shorter = "k".repeat(MetaRules.MAX_NAME);

        assertThat(value(raw)).contains(TextNode.valueOf(raw));
        assertThat(value("a:1:{s:" + shorter.length() + ":\"" + shorter + "\";i:1;}"))
                .hasValueSatisfying(
                        value -> assertThat(value.path(shorter).asInt()).isEqualTo(1));
    }

    @Test
    void textTheDatabaseCouldNotReadBackIsLeftOut() {
        assertThat(value("v".repeat(MetaRules.MAX_TEXT)))
                .hasValueSatisfying(value -> assertThat(value.asText()).hasSize(MetaRules.MAX_TEXT));
        assertThat(value("v".repeat(MetaRules.MAX_TEXT + 1))).isEmpty();
    }
}
