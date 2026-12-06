package org.quarkword.importwxr.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.quarkword.importwxr.ImportProblem;
import org.quarkword.importwxr.runtime.TermEntries.Entry;
import org.quarkword.importwxr.runtime.TermEntries.Group;
import org.quarkword.lib.wxr.WxrMeta;

/** The parts of the terms phase that need no database: meta values, problem lines and skipped kinds. */
class TermStepTest {

    private static Optional<JsonNode> value(String raw) {
        return TermStep.metaValue(new WxrMeta("key", raw));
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
        String name = "k".repeat(TermStep.MAX_META_NAME + 1);
        String raw = "a:1:{s:" + name.length() + ":\"" + name + "\";i:1;}";
        String shorter = "k".repeat(TermStep.MAX_META_NAME);

        assertThat(value(raw)).contains(TextNode.valueOf(raw));
        assertThat(value("a:1:{s:" + shorter.length() + ":\"" + shorter + "\";i:1;}"))
                .hasValueSatisfying(
                        value -> assertThat(value.path(shorter).asInt()).isEqualTo(1));
    }

    @Test
    void textTheDatabaseCouldNotReadBackIsLeftOut() {
        assertThat(value("v".repeat(TermStep.MAX_META_TEXT)))
                .hasValueSatisfying(value -> assertThat(value.asText()).hasSize(TermStep.MAX_META_TEXT));
        assertThat(value("v".repeat(TermStep.MAX_META_TEXT + 1))).isEmpty();
    }

    @Test
    void problemsCarryTheLineWordPressPrints() {
        assertThat(TermStep.problem(entry(Group.CATEGORY, "category", "news", "News")))
                .isEqualTo(ImportProblem.about("term_failed", "news", "Failed to import category news"));
        assertThat(TermStep.problem(entry(Group.TAG, "post_tag", "t1", "T One")))
                .isEqualTo(ImportProblem.about("term_failed", "T One", "Failed to import post tag T One"));
        assertThat(TermStep.problem(entry(Group.TERM, "mystery", "x", "X")))
                .isEqualTo(ImportProblem.about("term_failed", "X", "Failed to import mystery X"));
        assertThat(TermStep.problem(entry(Group.TERM, "", "no-tax", "No Tax")))
                .isEqualTo(ImportProblem.about("term_failed", "No Tax", "Failed to import  No Tax"));
    }

    @Test
    void longNamesAreCutInProblems() {
        String cut = "n".repeat(80) + "…";

        ImportProblem problem = TermStep.problem(entry(Group.TERM, "t".repeat(500), "s".repeat(500), "n".repeat(500)));

        assertThat(problem.item()).contains(cut);
        assertThat(problem.message()).isEqualTo("Failed to import " + "t".repeat(80) + "… " + cut);
    }

    @Test
    void unknownTaxonomiesAreCountedByNameUpToALimit() {
        Counts counts = Counts.empty();
        for (int round = 0; round < 2; round++) {
            for (int i = 0; i < TermStep.MAX_UNKNOWN_KINDS + 10; i++) {
                TermStep.skipUnknownTaxonomy(counts, "ghost-" + i);
            }
        }
        TermStep.skipUnknownTaxonomy(counts, "g".repeat(500));

        assertThat(counts.skipped()).hasSize(TermStep.MAX_UNKNOWN_KINDS + 1);
        assertThat(counts.skipped("unknown_taxonomy:ghost-0")).isEqualTo(2);
        assertThat(counts.skipped("unknown_taxonomy:ghost-" + (TermStep.MAX_UNKNOWN_KINDS - 1)))
                .isEqualTo(2);
        assertThat(counts.skipped("unknown_taxonomy:ghost-" + TermStep.MAX_UNKNOWN_KINDS))
                .isZero();
        assertThat(counts.skipped("unknown_taxonomy:(others)")).isEqualTo(21);
        assertThat(counts.skipped().keySet())
                .allSatisfy(kind -> assertThat(kind.length()).isLessThan(120));
    }

    private static Entry entry(Group group, String taxonomy, String slug, String name) {
        return new Entry(group, taxonomy, slug, name, "", "", List.of(), taxonomy + ":slug:" + slug);
    }
}
