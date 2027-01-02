package org.quarkword.lib.wphtml;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.quarkword.testing.gen.Gen;
import org.quarkword.testing.wporacle.DeltaShrinker;
import org.quarkword.testing.wporacle.GeneratedCases;
import org.quarkword.testing.wporacle.OracleJson;
import org.quarkword.testing.wporacle.ParityRun;
import org.quarkword.testing.wporacle.ParitySkipList;
import org.quarkword.testing.wporacle.PhpOracle;
import org.quarkword.testing.wporacle.WordPressRelease;
import org.quarkword.testing.wporacle.WordPressSources;

/**
 * Compares this library with WordPress 7.1.3's HTML API (testing/wp-oracle) on every case of the shared case
 * file, on large programmatic inputs and on generated inputs. A recorded output that differs from WordPress's answer
 * is reported as the aspect "recorded". Active only with {@code -Pwp-parity}.
 */
@EnabledIfSystemProperty(named = "wp.version", matches = ".+")
class HtmlTagProcessorParityTest {

    static final Path DRIVER = Path.of("src/test/php/html-driver.php");
    static final Path SKIPS = Path.of("src/test/resources/wp-parity-skip.txt");
    static final Path FAILURES = Path.of("target/wp-parity-failures.json");
    static final String[] WORDPRESS_FILES = {
        "wp-includes/compat-utf8.php",
        "wp-includes/compat.php",
        "wp-includes/class-wp-token-map.php",
        "wp-includes/utf8.php",
        "wp-includes/formatting.php",
        "wp-includes/kses.php",
        "wp-includes/http.php",
        "wp-includes/html-api/html5-named-character-references.php",
        "wp-includes/html-api/class-wp-html-attribute-token.php",
        "wp-includes/html-api/class-wp-html-span.php",
        "wp-includes/html-api/class-wp-html-doctype-info.php",
        "wp-includes/html-api/class-wp-html-text-replacement.php",
        "wp-includes/html-api/class-wp-html-decoder.php",
        "wp-includes/html-api/class-wp-html-tag-processor.php",
        "wp-includes/html-api/class-wp-html-unsupported-exception.php",
        "wp-includes/html-api/class-wp-html-active-formatting-elements.php",
        "wp-includes/html-api/class-wp-html-open-elements.php",
        "wp-includes/html-api/class-wp-html-token.php",
        "wp-includes/html-api/class-wp-html-stack-event.php",
        "wp-includes/html-api/class-wp-html-processor-state.php",
        "wp-includes/html-api/class-wp-html-processor.php",
        "wp-includes/interactivity-api/class-wp-interactivity-api-directives-processor.php"
    };
    /**
     * Just under the green run's 16,439 comparisons, and under the count of a run that lost the smallest generated fn
     * (is_void, 200): a missing corpus or generator fails the run.
     */
    static final int MIN_COMPARISONS = 16_000;

    static final int SHRUNK_CASES = 3;
    static final int SHRINK_ROUNDS = 12;
    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    /** One case for the oracle; {@code out} is the recorded output or {@code null}. */
    record ParityCase(String id, String fn, JsonNode in, ObjectNode args, JsonNode out) {}

    @Test
    void matchesWordPress() throws Exception {
        Path wordpress = WordPressSources.ensure(WordPressRelease.fromSystemProperty(), WORDPRESS_FILES);
        PhpOracle oracle = PhpOracle.create(wordpress);

        List<ParityCase> cases = new ArrayList<>();
        for (RecordedCase c : RecordedCases.load()) {
            if (c.oracle()) {
                cases.add(new ParityCase(c.id(), c.fn(), c.in(), c.args(), c.out()));
            }
        }
        cases.addAll(programmaticCases());
        cases.addAll(generatedCases());

        List<PhpOracle.Case> batch = new ArrayList<>();
        for (ParityCase c : cases) {
            batch.add(new PhpOracle.Case(c.id(), payload(c)));
        }
        Map<String, JsonNode> results = oracle.run(DRIVER, batch);

        ParityRun run = new ParityRun("lib-wp-html", ParitySkipList.load(SKIPS), FAILURES);
        List<String> throwsSeen = new ArrayList<>();
        Map<String, ParityCase> generated = new LinkedHashMap<>();
        for (ParityCase c : cases) {
            JsonNode wp = results.get(c.id());
            assertThat(wp).as("WordPress's answer for %s", c.id()).isNotNull();
            if (c.id().startsWith(GENERATED)) {
                run.generated(c.id(), c.in().toString());
                generated.put(c.id(), c);
            }
            run.compare(c.id(), c.fn(), wp.get("out"), ours(c, throwsSeen));
            if (c.out() != null) {
                run.compare(c.id(), "recorded", wp.get("out"), c.out());
            }
        }
        for (String id : run.failedGeneratedCases().stream().limit(SHRUNK_CASES).toList()) {
            ParityCase c = generated.get(id);
            run.shrunk(
                    id,
                    DeltaShrinker.shrink(
                            shrinkText(c.in()), candidates -> stillDiffer(oracle, c, candidates), SHRINK_ROUNDS));
        }
        System.out.println("lib-wp-html parity: " + cases.size() + " cases, " + run.comparisons() + " comparisons, "
                + run.mismatches().size() + " differences");
        run.assertParity(MIN_COMPARISONS);
        // a skip entry may excuse a difference from WordPress, never a QuarkWord exception
        assertThat(throwsSeen).as("cases where QuarkWord threw").isEmpty();
    }

    /**
     * QuarkWord's answer; an exception is an answer too, so a generated input that makes us throw is reported as a
     * difference and recorded in {@code throwsSeen}, which the run asserts empty whatever the skip list says.
     */
    private static JsonNode ours(ParityCase c, List<String> throwsSeen) {
        try {
            return Functions.ours(c.fn(), c.in(), c.args());
        } catch (RuntimeException e) {
            throwsSeen.add(c.id() + " (" + c.fn() + "): " + e);
            return NODES.textNode("threw " + e);
        }
    }

    /** The text the shrinker cuts: a text input itself, any other input as its JSON text. */
    private static String shrinkText(JsonNode in) {
        return in.isTextual() ? in.asText() : in.toString();
    }

    /**
     * The input a shrinking candidate stands for, or {@code null} when a cut JSON text no longer parses or no longer
     * has the shape the driver expects for {@code fn} (a missing op argument would stop php with a TypeError).
     */
    private static JsonNode shrinkInput(ParityCase c, String candidate) {
        if (c.in().isTextual()) {
            return NODES.textNode(candidate);
        }
        try {
            JsonNode in = OracleJson.MAPPER.readTree(candidate);
            return validInput(c.fn(), in) ? in : null;
        } catch (JsonProcessingException e) {
            return null;
        }
    }

    /** Whether {@code in} has the shape html-driver.php reads for {@code fn}. */
    private static boolean validInput(String fn, JsonNode in) {
        return switch (fn) {
            case "toks" -> in.isTextual();
            case "is_void" -> in.isArray() && allTextual(in);
            case "tags" -> in.isObject() && in.path("html").isTextual();
            case "script" ->
                in.isObject()
                        && in.path("html").isTextual()
                        && validOps(in.get("ops"))
                        && (!in.has("uri_attributes_add") || allTextual(in.get("uri_attributes_add")));
            default -> false;
        };
    }

    private static boolean allTextual(JsonNode list) {
        if (!list.isArray()) {
            return false;
        }
        for (JsonNode item : list) {
            if (!item.isTextual()) {
                return false;
            }
        }
        return true;
    }

    /** Whether every op is [name, args...] with the arity and argument types the driver's ops take. */
    private static boolean validOps(JsonNode ops) {
        if (ops == null || !ops.isArray()) {
            return false;
        }
        for (JsonNode op : ops) {
            if (!op.isArray() || op.isEmpty() || !op.get(0).isTextual()) {
                return false;
            }
            int args = op.size() - 1;
            boolean valid = switch (op.get(0).asText()) {
                case "next_token",
                        "get_tag",
                        "is_tag_closer",
                        "has_self_closing_flag",
                        "paused",
                        "token_type",
                        "token_name",
                        "text",
                        "comment_type",
                        "class_list",
                        "html",
                        "string",
                        "visits_closer",
                        "next_balanced_closer",
                        "skip_to_closer",
                        "template_content",
                        "notices" -> args == 0;
                case "next_tag" -> args <= 1;
                case "get",
                        "remove",
                        "add_class",
                        "remove_class",
                        "has_class",
                        "names",
                        "bookmark",
                        "has_bookmark",
                        "release",
                        "seek",
                        "span",
                        "copy",
                        "names_or_null",
                        "set_balanced_content",
                        "append_after_template" -> args == 1 && op.get(1).isTextual();
                case "set" -> args == 2 && op.get(1).isTextual();
                case "each_tag" -> args == 1 ? validOps(op.get(1)) : args == 2 && validOps(op.get(2));
                case "each_token" -> args == 1 && validOps(op.get(1));
                default -> false;
            };
            if (!valid) {
                return false;
            }
        }
        return true;
    }

    /** One oracle run for a shrinking round: which candidates, with the case's fn and args, still differ. */
    private static List<Boolean> stillDiffer(PhpOracle oracle, ParityCase c, List<String> candidates) {
        try {
            List<PhpOracle.Case> batch = new ArrayList<>();
            List<ParityCase> shrunk = new ArrayList<>();
            for (int i = 0; i < candidates.size(); i++) {
                JsonNode in = shrinkInput(c, candidates.get(i));
                // a cut through a surrogate pair cannot travel as JSON to PHP; such a candidate does not count
                ParityCase candidate = in == null || hasUnpairedSurrogate(candidates.get(i))
                        ? null
                        : new ParityCase(c.id(), c.fn(), in, c.args(), null);
                shrunk.add(candidate);
                if (candidate != null) {
                    batch.add(new PhpOracle.Case("shrink-" + i, payload(candidate)));
                }
            }
            Map<String, JsonNode> results = oracle.run(DRIVER, batch);
            List<Boolean> verdicts = new ArrayList<>();
            for (int i = 0; i < candidates.size(); i++) {
                JsonNode wp = results.get("shrink-" + i);
                ParityCase candidate = shrunk.get(i);
                if (wp == null || candidate == null) {
                    verdicts.add(false);
                    continue;
                }
                ParityRun probe =
                        new ParityRun("shrink", ParitySkipList.empty(), Path.of("target/wp-parity-shrink.json"));
                probe.compare(candidate.id(), candidate.fn(), wp.get("out"), ours(candidate, new ArrayList<>()));
                verdicts.add(!probe.mismatches().isEmpty());
            }
            return verdicts;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private static boolean hasUnpairedSurrogate(String s) {
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (Character.isHighSurrogate(ch)) {
                if (i + 1 < s.length() && Character.isLowSurrogate(s.charAt(i + 1))) {
                    i++;
                } else {
                    return true;
                }
            } else if (Character.isLowSurrogate(ch)) {
                return true;
            }
        }
        return false;
    }

    private static ObjectNode payload(ParityCase c) {
        ObjectNode in = NODES.objectNode();
        in.put("fn", c.fn());
        in.set("in", c.in());
        in.set("args", c.args());
        return in;
    }

    /** Inputs too large for the case file; each task adds its own. */
    private static List<ParityCase> programmaticCases() {
        List<ParityCase> cases = new ArrayList<>();
        // Task 2: the tokenizer inputs of HostileInputTest.tokenizerIsLinear, with WordPress's recorded answers
        cases.add(script("ht-g337", "a<3 ".repeat(1_300_000), ops(op("next_tag"), op("paused")), "[false,false]"));
        cases.add(script("ht-g338", "<div>".repeat(50_000), ops(op("each_tag", NODES.arrayNode())), "[50000]"));
        cases.add(script(
                "ht-g339",
                "<" + "a".repeat(100_000) + ">",
                ops(op("next_tag"), op("get_tag")),
                "[true,\"" + "A".repeat(100_000) + "\"]"));
        cases.add(toks("t2-comment-1mb", "<!--" + "a".repeat(1_000_000), "INCOMPLETE"));
        cases.add(toks("t2-style-partials", "<style>" + "</styl".repeat(200_000) + "</style>", "STYLE"));
        cases.add(toks("t2-script-escapes", "<script>" + "<!--<script>".repeat(100_000), "INCOMPLETE"));
        String lts = "<".repeat(1_000_000);
        cases.add(toks("t2-lt-1mb", lts, "#text{" + lts + "}"));
        cases.add(toks("t2-attrs-unclosed", "<a " + "b=\"".repeat(200_000), "INCOMPLETE"));
        cases.add(toks("t2-funky-1mb", "</%".repeat(300_000), "INCOMPLETE"));
        // smaller than HostileInputTest's: WordPress takes quadratic time on these
        cases.add(toks("t2-script-names-run-out", "<script>" + "</script a".repeat(2_000), "INCOMPLETE"));
        cases.add(toks(
                "t2-script-closer-in-value",
                "<script>" + "</script x=\"</script>\" c".repeat(1_000),
                "SCRIPT #text{\" c} INCOMPLETE"));
        // Task 3: the reading inputs of HostileInputTest.readingIsLinear, with WordPress's recorded answers
        String x = "x".repeat(1 << 20);
        cases.add(script("ht-g334", "<a t=\"" + x + "\">", ops(op("next_tag"), get("t")), answer(true, x)));
        ArrayNode names100 = NODES.arrayNode();
        for (int i = 0; i < 100; i++) {
            names100.add("a" + i);
        }
        cases.add(script(
                "ht-g335a",
                HostileInputTest.manyAttributes(),
                ops(op("next_tag"), op("names", NODES.textNode("")), get("a7")),
                answer(true, names100, "7")));
        cases.add(script(
                "t3-entities",
                "<a t=\"" + "&amp;".repeat(200_000) + "\">",
                ops(op("next_tag"), get("t")),
                answer(true, "&".repeat(200_000))));
        String legacy = "&notit;".repeat(100_000);
        cases.add(script("t3-legacy", "<a t=\"" + legacy + "\">", ops(op("next_tag"), get("t")), answer(true, legacy)));
        // smaller than HostileInputTest's: WordPress takes quadratic time in has_class here
        ArrayNode classes = NODES.arrayNode();
        for (int i = 0; i < 20_000; i++) {
            classes.add("c" + i);
        }
        cases.add(script(
                "t3-many-classes",
                HostileInputTest.manyClasses(20_000),
                ops(op("next_tag"), op("class_list"), op("has_class", NODES.textNode("c19999"))),
                answer(true, classes, true)));
        cases.add(script(
                "t3-dup-classes",
                "<a class=\"" + "a ".repeat(500_000) + "\">",
                ops(op("next_tag"), op("class_list")),
                answer(true, NODES.arrayNode().add("a"))));
        cases.add(script(
                "t3-many-attrs",
                "<a " + "b ".repeat(500_000) + ">",
                ops(op("next_tag"), op("names", NODES.textNode(""))),
                answer(true, NODES.arrayNode().add("b"))));
        // review of Tasks 2 and 3: smaller than HostileInputTest's, as WordPress is slow on many of them
        cases.add(toks(
                "t2-script-alternating-quotes",
                "<script>" + "</script=\"</script='".repeat(2_000) + "x",
                "INCOMPLETE"));
        cases.add(script(
                "t3-class-query-50k",
                "<p class=\"a b c d\">".repeat(50_000),
                ops(op("next_tag", NODES.objectNode().put("class_name", "zz"))),
                "[false]"));
        // Task 4: the writing inputs of HostileInputTest.writingIsLinear, with WordPress's recorded answers
        cases.add(script(
                "ht-g336",
                "<p>x</p>".repeat(100_000),
                ops(op("each_tag", NODES.textNode("p"), ops(op("add_class", NODES.textNode("c")))), op("html")),
                answer(100_000, "<p class=\"c\">x</p>".repeat(100_000))));
        cases.add(script(
                "ht-g335",
                HostileInputTest.manyAttributes(),
                ops(
                        op("next_tag"),
                        op("names", NODES.textNode("")),
                        get("a7"),
                        op("remove", NODES.textNode("a5")),
                        op("html")),
                answer(true, names100, "7", true, HostileInputTest.manyAttributesWithout5())));
        cases.add(script(
                "ht-g274",
                "<i>".repeat(1500),
                ops(op("each_tag", ops(op("set", NODES.textNode("a"), NODES.textNode("1")))), op("html")),
                answer(1500, "<i a=\"1\">".repeat(1500))));
        ArrayNode manyNew = ops(op("next_tag"));
        ArrayNode manyNewAnswer = answer(true);
        for (int i = 0; i < 10_000; i++) {
            manyNew.add(op("set", NODES.textNode("n" + i), NODES.textNode("1")));
            manyNewAnswer.add(true);
        }
        manyNew.add(op("html"));
        manyNewAnswer.add(HostileInputTest.manyNewAttributes());
        cases.add(script("t4-many-new", "<a>", manyNew, manyNewAnswer));
        String specials = "<>&\"'".repeat(200_000);
        cases.add(script(
                "t4-escape-1mb",
                "<a>",
                ops(op("next_tag"), op("set", NODES.textNode("t"), NODES.textNode(specials)), op("html")),
                answer(true, true, "<a t=\"" + "&lt;&gt;&amp;&quot;&apos;".repeat(200_000) + "\">")));
        ArrayNode classOps = ops(op("next_tag"));
        ArrayNode classAnswer = answer(true);
        for (int i = 0; i < 10_000; i++) {
            classOps.add(op("add_class", NODES.textNode("c" + i)));
            classAnswer.add(true);
        }
        classOps.add(op("html"));
        classAnswer.add(HostileInputTest.manyClasses(10_000));
        cases.add(script("t4-class-10k", "<a>", classOps, classAnswer));
        // Task 5: the bookmark inputs of HostileInputTest.bookmarksAreBounded, with WordPress's recorded answers
        ArrayNode seekOps = ops(
                op("next_tag"),
                op("bookmark", NODES.textNode("a")),
                op("next_tag"),
                op("bookmark", NODES.textNode("b")));
        ArrayNode seekAnswer = answer(true, true, true, true);
        for (int i = 0; i < 1001; i++) {
            seekOps.add(op("seek", NODES.textNode(i % 2 == 0 ? "a" : "b")));
            seekAnswer.add(i < 1000);
        }
        cases.add(script("t5-seeks", "<a><b>", seekOps, seekAnswer));
        ArrayNode editOps = ops(op("next_tag"), op("bookmark", NODES.textNode("f")));
        ArrayNode editAnswer = answer(true, true);
        for (int i = 0; i < 100; i++) {
            editOps.add(op("seek", NODES.textNode("f")));
            editOps.add(op("add_class", NODES.textNode("r" + i)));
            editOps.add(op("next_tag"));
            editOps.add(op("set", NODES.textNode("data-i"), NODES.numberNode(i)));
            editAnswer.add(true).add(true).add(true).add(true);
        }
        editOps.add(op("html"));
        editAnswer.add(HostileInputTest.seekEditsAnswer());
        cases.add(script("t5-seek-edits", "<p>x</p>".repeat(10_000), editOps, editAnswer));
        // D3: WordPress applies the queued edits on moving on once more than 1,000 are queued, which moves
        // bookmarks before getUpdatedHtml(); QuarkWord applies them on getUpdatedHtml() and seek only
        cases.add(internalFlush("t5-internal-flush", false));
        // its neighbour: once the edits are applied, both give the same span
        cases.add(internalFlush("t5-internal-flush-applied", true));
        // Task 4 fix round, D6: the same duplicated attribute removed twice on one tag. WordPress queues the
        // duplicates again and its flush copies overlapping tails (t4-remove-twice-2, -3, -4) and moves bookmarks
        // by the summed deltas (t5-remove-twice-bookmark); QuarkWord queues each duplicate once. The answers are
        // WordPress's. Neighbours that agree: t4-remove-twice-agrees in the case file, where the overlap copy
        // happens to rebuild the same text, and t5-remove-twice-negative below, where WordPress's cursor falls
        // below zero but the next token read and the set that follows give the same answers
        cases.add(script(
                "t4-remove-twice-2",
                "<a id=1 ID>tail",
                ops(op("next_tag"), op("remove", NODES.textNode("id")), op("remove", NODES.textNode("id")), op("html")),
                answer(true, true, true, "<a  >ta>tail")));
        cases.add(script(
                "t4-remove-twice-3",
                "<a x=1 x=2 y=\uD83D\uDE00>tail",
                ops(
                        op("next_tag"),
                        op("remove", NODES.textNode("x")),
                        op("set", NODES.textNode("x"), NODES.booleanNode(false)),
                        op("html")),
                answer(true, true, true, "<a   y=\uD83D\uDE00>t y=\uD83D\uDE00>tail")));
        cases.add(script(
                "t4-remove-twice-4",
                "<a x=1 x=2><b>tail",
                ops(
                        op("next_tag"),
                        op("remove", NODES.textNode("x")),
                        op("remove", NODES.textNode("X")),
                        op("next_tag"),
                        op("set", NODES.textNode("y"), NODES.textNode("1")),
                        op("html")),
                answer(true, true, true, true, true, "<a  ><b>t><b y=\"1\">tail")));
        cases.add(script(
                "t5-remove-twice-bookmark",
                "<a id=1 ID>tail<b>",
                ops(
                        op("next_tag"),
                        op("bookmark", NODES.textNode("a")),
                        op("remove", NODES.textNode("id")),
                        op("remove", NODES.textNode("id")),
                        op("next_tag"),
                        op("bookmark", NODES.textNode("b")),
                        op("seek", NODES.textNode("a")),
                        op("span", NODES.textNode("a")),
                        op("span", NODES.textNode("b")),
                        op("seek", NODES.textNode("b")),
                        op("get_tag"),
                        op("token_type"),
                        op("html")),
                answer(
                        true,
                        true,
                        true,
                        true,
                        true,
                        true,
                        true,
                        NODES.arrayNode().add(0).add(3),
                        NODES.arrayNode().add(7).add(3),
                        true,
                        NODES.nullNode(),
                        "#text",
                        "<a  >tail<>tail<b>")));
        cases.add(script(
                "t5-remove-twice-negative",
                "<a id ID=oID>t",
                ops(
                        op("next_token"),
                        op("remove", NODES.textNode("id")),
                        op("remove", NODES.textNode("ID")),
                        op("next_token"),
                        op("html"),
                        op("set", NODES.textNode("title"), NODES.textNode(""))),
                answer(true, true, true, true, "<a  >t", false)));
        // D5: an attribute name PHP stores as an integer key keeps its queued edit across tags in WordPress. The
        // answers are WordPress's; the neighbours t4-int-attr-1 to -5 (one tag, or distinct names) agree
        cases.add(script(
                "t4-int-attr-cross-set",
                "<a><b>",
                ops(
                        op("next_tag"),
                        op("set", NODES.textNode("1"), NODES.textNode("x")),
                        op("names", NODES.textNode("")),
                        op("next_tag"),
                        get("1"),
                        op("set", NODES.textNode("1"), NODES.textNode("y")),
                        op("html")),
                answer(true, true, NODES.arrayNode(), true, "x", true, "<a><b 1=\"y\">")));
        cases.add(script(
                "t4-int-attr-cross-remove",
                "<a id=1><b>",
                ops(
                        op("next_tag"),
                        op("set", NODES.textNode("id"), NODES.textNode("q")),
                        op("next_tag"),
                        op("remove", NODES.textNode("0")),
                        op("html")),
                answer(true, true, true, false, "<a id=1><b>")));
        // Task 6, D5 (found by the generated edit scripts): get_attribute of an integer-key name on a later tag reads
        // whichever queued edit of an earlier tag sits at that index, even when no such name was ever written; the
        // class rewrite queued on leaving a tag counts too. The answers are WordPress's
        cases.add(script(
                "t6-int-attr-cross-get",
                "<a><b>",
                ops(
                        op("next_tag"),
                        op("set", NODES.textNode("x"), NODES.textNode("1")),
                        op("next_tag"),
                        get("0"),
                        get("1"),
                        op("html")),
                answer(true, true, true, "1", NODES.nullNode(), "<a x=\"1\"><b>")));
        cases.add(script(
                "t6-int-attr-cross-get-class",
                "<a class=\"q\"><b>",
                ops(
                        op("next_tag"),
                        op("add_class", NODES.textNode("z")),
                        op("set", NODES.textNode("y"), NODES.textNode("2")),
                        op("next_tag"),
                        get("0"),
                        get("1"),
                        get("2"),
                        op("html")),
                answer(true, true, true, true, "2", "q z", NODES.nullNode(), "<a y=\"2\" class=\"q z\"><b>")));
        // the balanced-tag methods: the inputs of HostileInputTest.balancedWalksAreLinear, smaller where WordPress
        // rebuilds its document for each edit, with WordPress's answers
        String nested = "<div>".repeat(100_000) + "</div>".repeat(100_000);
        cases.add(script(
                "t7-hostile-nested",
                nested,
                ops(op("next_tag"), op("next_balanced_closer"), op("bookmark", text("c")), op("span", text("c"))),
                answer(
                        true,
                        true,
                        true,
                        NODES.arrayNode().add(nested.length() - 6).add(6))));
        ArrayNode appendOps = ops(op("append_after_template", text("<i>a</i>")));
        ObjectNode templates = NODES.objectNode().put("tag_name", "template").put("tag_closers", "visit");
        cases.add(script(
                "t7-hostile-append",
                "<template>t</template>".repeat(2_000),
                ops(op("each_tag", templates, appendOps), op("html")),
                answer(4_000, "<template>t</template><i>a</i>".repeat(2_000))));
        cases.add(script(
                "t7-hostile-set",
                "<p>.</p>".repeat(2_000),
                ops(op("each_tag", text("p"), ops(op("set_balanced_content", text("X")))), op("notices"), op("html")),
                answer(2_000, seekNotices(1_000), "<p>X</p>".repeat(2_000))));
        String content = "x".repeat(1 << 20);
        cases.add(script(
                "t7-hostile-content",
                "<template>" + content + "</template>",
                ops(op("next_tag"), op("template_content")),
                answer(true, content)));
        cases.add(script(
                "t7-hostile-svg",
                "<svg>".repeat(200_000),
                ops(op("next_tag"), op("skip_to_closer"), op("token_type"), op("notices")),
                answer(true, false, NODES.nullNode(), NODES.arrayNode())));
        // D8: with nine or ten bookmarks set by the caller, WordPress's methods cannot take their own two: the content
        // is written over the whole document from its start, the template content reads as "", and the text appended
        // after a template goes to the start. The answers are WordPress's; with eight (t7-sc-eight-bookmarks in the
        // case file) both agree
        cases.add(script(
                "t7-bookmarks-nine-set",
                BOOKMARKED + "<div><p>old</p></div><template>a</template>",
                bookmarked(9, op("next_tag", text("div")), op("set_balanced_content", text("<b>&amp;")), op("html")),
                bookmarkedAnswer(
                        9,
                        true,
                        true,
                        "<i>x</i>".repeat(10) + "<div>&lt;b&gt;&amp;" + "<i>x</i>".repeat(10)
                                + "<div><p>old</p></div><template>a</template>")));
        cases.add(script(
                "t7-bookmarks-ten-set",
                BOOKMARKED + "<div><p>old</p></div><template>a</template>",
                bookmarked(10, op("next_tag", text("div")), op("set_balanced_content", text("<b>&amp;")), op("html")),
                bookmarkedAnswer(
                        10,
                        true,
                        true,
                        "&lt;b&gt;&amp;" + "<i>x</i>".repeat(10) + "<div><p>old</p></div><template>a</template>")));
        cases.add(script(
                "t7-bookmarks-nine-template",
                BOOKMARKED + "<template>a</template><p>",
                bookmarked(9, op("next_tag", text("template")), op("template_content")),
                bookmarkedAnswer(9, true, "")));
        cases.add(script(
                "t7-bookmarks-ten-append",
                BOOKMARKED + "<template>a</template><p>",
                bookmarked(
                        10,
                        op("next_tag", text("template")),
                        op("next_tag", NODES.objectNode().put("tag_closers", "visit")),
                        op("append_after_template", text("A")),
                        op("html")),
                bookmarkedAnswer(10, true, true, true, "A" + "<i>x</i>".repeat(10) + "<template>a</template><p>")));
        return cases;
    }

    /** Ten {@code <i>x</i>}, the tags a caller bookmarks before the D8 cases. */
    private static final String BOOKMARKED = "<i>x</i>".repeat(10);

    /** {@code held} rounds of next_tag and set_bookmark, then {@code rest}. */
    private static ArrayNode bookmarked(int held, ArrayNode... rest) {
        ArrayNode all = NODES.arrayNode();
        for (int i = 0; i < held; i++) {
            all.add(op("next_tag"));
            all.add(op("bookmark", text("u" + i)));
        }
        for (ArrayNode op : rest) {
            all.add(op);
        }
        return all;
    }

    /** {@code held} pairs of true for {@link #bookmarked}, then {@code rest}. */
    private static ArrayNode bookmarkedAnswer(int held, Object... rest) {
        ArrayNode all = NODES.arrayNode();
        for (int i = 0; i < 2 * held; i++) {
            all.add(true);
        }
        all.addAll(answer(rest));
        return all;
    }

    /** WordPress's notice for each of {@code n} refused seeks, as the driver's notices op lists them. */
    private static ArrayNode seekNotices(int n) {
        ArrayNode notices = NODES.arrayNode();
        for (int i = 0; i < n; i++) {
            notices.add(Functions.SEEK_NOTICE);
        }
        return notices;
    }

    private static JsonNode text(String s) {
        return NODES.textNode(s);
    }

    /**
     * 1,001 edits on {@code <i>} x 1003, then a bookmark on the next tag and its span, read with or without
     * getUpdatedHtml() first; WordPress's answer is the span [9009, 3] either way.
     */
    private static ParityCase internalFlush(String id, boolean applied) {
        ArrayNode ops = ops(op("next_tag"), op("set", NODES.textNode("a"), NODES.textNode("1")));
        ArrayNode answer = answer(true, true);
        for (int i = 0; i < 1000; i++) {
            ops.add(op("next_tag"));
            ops.add(op("set", NODES.textNode("a"), NODES.textNode("1")));
            answer.add(true).add(true);
        }
        ops.add(op("next_tag"));
        ops.add(op("bookmark", NODES.textNode("z")));
        answer.add(true).add(true);
        if (applied) {
            ops.add(op("html"));
            answer.add("<i a=\"1\">".repeat(1001) + "<i><i>");
        }
        ops.add(op("span", NODES.textNode("z")));
        answer.add(NODES.arrayNode().add(9009).add(3));
        return script(id, "<i>".repeat(1003), ops, answer);
    }

    private static ArrayNode get(String name) {
        return op("get", NODES.textNode(name));
    }

    /** A JSON list of booleans, texts and nodes, as WordPress's answer to an op script. */
    private static ArrayNode answer(Object... values) {
        ArrayNode out = NODES.arrayNode();
        for (Object v : values) {
            switch (v) {
                case Boolean b -> out.add(b);
                case Integer n -> out.add(n);
                case String s -> out.add(s);
                case JsonNode n -> out.add(n);
                default -> throw new IllegalArgumentException(String.valueOf(v));
            }
        }
        return out;
    }

    private static ParityCase script(String id, String html, ArrayNode ops, JsonNode out) {
        ObjectNode in = NODES.objectNode();
        in.put("html", html);
        in.set("ops", ops);
        return new ParityCase(id, "script", in, NODES.objectNode(), out);
    }

    private static ParityCase toks(String id, String html, String out) {
        return new ParityCase(id, "toks", NODES.textNode(html), NODES.objectNode(), NODES.textNode(out));
    }

    private static ParityCase script(String id, String html, ArrayNode ops, String out) {
        ObjectNode in = NODES.objectNode();
        in.put("html", html);
        in.set("ops", ops);
        try {
            return new ParityCase(id, "script", in, NODES.objectNode(), OracleJson.MAPPER.readTree(out));
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException(e);
        }
    }

    private static ArrayNode ops(ArrayNode... ops) {
        ArrayNode all = NODES.arrayNode();
        for (ArrayNode op : ops) {
            all.add(op);
        }
        return all;
    }

    private static ArrayNode op(String name, JsonNode... args) {
        ArrayNode op = NODES.arrayNode().add(name);
        for (JsonNode arg : args) {
            op.add(arg);
        }
        return op;
    }

    /** The id prefix of generated cases: {@code gen/<fn>-<i>}. */
    static final String GENERATED = "gen/";

    /**
     * Generated inputs: {@code count} values of {@code inputs} for {@code fn}, seeded {@code lib-wp-html-<fn>}.
     */
    private static void generate(List<ParityCase> cases, String fn, Gen<JsonNode> inputs, int count) {
        List<JsonNode> values = GeneratedCases.sample(inputs, "lib-wp-html-" + fn, count);
        for (int i = 0; i < values.size(); i++) {
            cases.add(new ParityCase(GENERATED + fn + "-" + i, fn, values.get(i), NODES.objectNode(), null));
        }
    }

    /**
     * Generated inputs for {@code fn} under their own label: {@code count} values of {@code inputs}, seeded
     * {@code lib-wp-html-<label>}, with ids {@code gen/<label>-<i>}; for the three script groups.
     */
    private static void generate(List<ParityCase> cases, String label, String fn, Gen<JsonNode> inputs, int count) {
        List<JsonNode> values = GeneratedCases.sample(inputs, "lib-wp-html-" + label, count);
        for (int i = 0; i < values.size(); i++) {
            cases.add(new ParityCase(GENERATED + label + "-" + i, fn, values.get(i), NODES.objectNode(), null));
        }
    }

    /** Task 6: the permanent generators (HtmlArbitraries); the counts are the plan's table. */
    private static List<ParityCase> generatedCases() {
        List<ParityCase> cases = new ArrayList<>();
        generate(cases, "toks", HtmlArbitraries.markup().map(NODES::textNode), 4_000);
        generate(cases, "tags", HtmlArbitraries.tagsInputs(), 2_000);
        generate(cases, "script-read", "script", HtmlArbitraries.scripts(false), 2_000);
        generate(cases, "script-edit", "script", HtmlArbitraries.scripts(true), 5_000);
        generate(cases, "script-uri", "script", HtmlArbitraries.uriScripts(), 1_000);
        generate(cases, "is_void", HtmlArbitraries.voidNames(), 200);
        // the balanced-tag methods of WordPress's interactivity directives processor, mixed with the other ops
        generate(cases, "balanced", "script", HtmlArbitraries.balancedScripts(), 1_000);
        return cases;
    }
}
