package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.IntFunction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.quarkword.testing.gen.Gen;
import org.quarkword.testing.wporacle.DeltaShrinker;
import org.quarkword.testing.wporacle.GeneratedCases;
import org.quarkword.testing.wporacle.OracleJson;
import org.quarkword.testing.wporacle.ParityRun;
import org.quarkword.testing.wporacle.ParitySkipList;
import org.quarkword.testing.wporacle.PhpOracle;
import org.quarkword.testing.wpscenario.WordPressTree;

/**
 * Compares this module with WordPress 7.1.3 booted without a database (testing/wp-scenario's release tree, the
 * driver {@code src/test/php/render-driver.php}) on every case of {@code render-parity-cases.json} and on the
 * block-supports readers' recorded items ({@link ReaderCases}). The cases are grouped by theme: one driver process
 * boots per theme ({@code QW_THEME}), and inside it one child is forked per request group, so the cases of a group
 * see one WordPress "request". A recorded output that differs from WordPress's answer is reported as the aspect
 * "recorded". The generated families ({@link #generatedCases}) add {@value #GENERATED_PER_FAMILY} cases per driver
 * function; a generated case that differs is shrunk and written with its input to {@code target/}. A QuarkWord
 * exception fails the run whatever the skip list says. Active only with {@code -Pwp-parity}.
 */
@EnabledIfSystemProperty(named = "wp.version", matches = ".+")
class BlocksRenderParityTest {

    static final Path DRIVER = Path.of("src/test/php/render-driver.php");
    static final Path SKIPS = Path.of("src/test/resources/render-parity-skip.txt");
    static final Path FAILURES = Path.of("target/wp-parity-failures.json");
    /**
     * Pinned in Task 16 at the first green total with the generated families (71,513 comparisons on twelve themes),
     * rounded down to the next 1,000.
     */
    static final int MIN_COMPARISONS = 71_000;
    /** Generated cases per family, each family seeded {@code blocks-render-<family>}. */
    static final int GENERATED_PER_FAMILY = 2_000;

    static final int SHRUNK_CASES = 3;
    static final int SHRINK_ROUNDS = 12;
    /** The id prefix of generated cases. */
    static final String GENERATED = "g-";

    @Test
    void settingsMatchWordPress() throws Exception {
        Path wordpress = WordPressTree.ensure(System.getProperty("wp.version"));
        PhpOracle oracle = PhpOracle.create(wordpress);
        RenderFunctions functions = new RenderFunctions(new ClassicGlobalSettings());

        List<RecordedRenderCase> cases = new ArrayList<>();
        List<RecordedRenderCase> recordedOnly = new ArrayList<>();
        for (RecordedRenderCase c : RecordedRenderCase.load()) {
            if (c.oracle()) {
                cases.add(c);
            }
        }
        cases.addAll(generatedCases());
        for (RecordedRenderCase c : ReaderCases.load()) {
            if (c.oracle()) {
                cases.add(c);
            } else {
                recordedOnly.add(c);
            }
        }
        cases.addAll(NoteMarkerCases.load());
        // E3 Task 5: the layout support and the classic group and image fix-ups
        cases.addAll(LayoutCases.load());
        // E3 Task 6: the child layout, the parent layout and the responsive layouts
        cases.addAll(ChildLayoutCases.load());
        // E3 Task 9: the duotone support, its selectors, colours, presets and the classic image fix-up
        cases.addAll(DuotoneCases.load());
        // E3 Task 11: the states support, its selectors and its preset normalisation
        cases.addAll(StatesCases.load());

        // one oracle process per theme, the request groups forked inside it
        Map<String, List<PhpOracle.Case>> byTheme = new LinkedHashMap<>();
        for (RecordedRenderCase c : cases) {
            byTheme.computeIfAbsent(c.theme(), k -> new ArrayList<>()).add(new PhpOracle.Case(c.id(), payload(c)));
        }
        Map<String, JsonNode> results = new HashMap<>();
        for (Map.Entry<String, List<PhpOracle.Case>> theme : byTheme.entrySet()) {
            results.putAll(oracle.withEnvironment("QW_THEME", theme.getKey()).run(DRIVER, theme.getValue()));
        }

        ParityRun run = new ParityRun("blocks-render", ParitySkipList.load(SKIPS), FAILURES);
        int unanswered = 0;
        List<String> throwsSeen = new ArrayList<>();
        Map<String, RecordedRenderCase> generated = new LinkedHashMap<>();
        for (RecordedRenderCase c : cases) {
            JsonNode wp = results.get(c.id());
            assertThat(wp).as("WordPress's answer for %s", c.id()).isNotNull();
            if (c.id().startsWith(GENERATED)) {
                run.generated(c.id(), payload(c).toString());
                generated.put(c.id(), c);
                if (wp.has("error")) {
                    // a generated input WordPress fails on is reported with its input, not as a broken driver
                    run.compare(c.id(), "error", wp.get("error").asText(), "");
                    continue;
                }
            }
            assertThat(wp.has("out"))
                    .as("the driver's result for %s has 'out'", c.id())
                    .isTrue();
            assertThat(wp.path("styles").isTextual())
                    .as("the driver's result for %s has 'styles'", c.id())
                    .isTrue();
            assertThat(wp.path("queued").isArray())
                    .as("the driver's result for %s has 'queued'", c.id())
                    .isTrue();
            Optional<JsonNode> ours = ours(functions, c, throwsSeen);
            if (ReaderCases.isReaderFn(c.fn())) {
                // the reader-cases family: WordPress against the recording, field by field, then ours field by field
                if (ours.isEmpty()) {
                    unanswered++;
                }
                compareReaderCase(run, c, wp.get("out"), ours);
                continue;
            }
            if (ours.isEmpty()) {
                unanswered++;
            } else {
                compareCase(run, c, wp, ours.get());
            }
            if (c.out() != null) {
                run.compare(
                        c.id(), "recorded", wp.get("out").toString(), c.out().toString());
            }
        }
        // reader items php cannot replay: the Java side against the recording alone
        for (RecordedRenderCase c : recordedOnly) {
            Optional<JsonNode> ours = functions.ours(c);
            if (ours.isEmpty()) {
                unanswered++;
                continue;
            }
            compareFields(run, c.id(), c.out(), ours.get());
        }
        for (String id : run.failedGeneratedCases().stream().limit(SHRUNK_CASES).toList()) {
            RecordedRenderCase c = generated.get(id);
            String shrunk = DeltaShrinker.shrink(
                    RenderArbitraries.text(c), candidates -> stillDiffer(oracle, c, candidates), SHRINK_ROUNDS);
            run.shrunk(id, payload(RenderArbitraries.withText(c, shrunk)).toString());
        }
        System.out.println("blocks-render parity: " + cases.size() + " cases, " + run.comparisons() + " comparisons, "
                + run.mismatches().size() + " differences");
        System.out.println("blocks-render parity: " + byTheme.size() + " themes, " + generated.size()
                + " generated cases, " + unanswered + " cases answered by WordPress only");
        writeMismatches(run);
        Path whole = Path.of("target/wp-parity-generated-differences.json");
        if (GENERATED_DIFFERENCES.isEmpty()) {
            Files.deleteIfExists(whole);
        } else {
            Files.writeString(
                    whole,
                    OracleJson.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(GENERATED_DIFFERENCES));
        }
        run.assertParity(MIN_COMPARISONS);
        // a skip entry may excuse a difference from WordPress, never a QuarkWord exception
        assertThat(throwsSeen).as("cases where QuarkWord threw").isEmpty();
    }

    /** One case's comparisons: the settings part by part, the block functions' three answers, else the answer. */
    private static void compareCase(ParityRun run, RecordedRenderCase c, JsonNode wp, JsonNode ours) {
        if ("settings".equals(c.fn())) {
            for (String part : List.of("theme_has_theme_json", "settings", "styles")) {
                compare(
                        run,
                        c,
                        part,
                        wp.get("out").path(part).toString(),
                        ours.path(part).toString());
            }
        } else if (ours.has("queued")) {
            // Task 4: the block functions answer the HTML, the queued handles and the stored CSS
            compare(run, c, c.fn(), wp.get("out").toString(), ours.get("out").toString());
            compare(
                    run,
                    c,
                    "queued",
                    wp.get("queued").toString(),
                    ours.get("queued").toString());
            compare(
                    run,
                    c,
                    "styles",
                    wp.get("styles").toString(),
                    ours.get("styles").toString());
        } else {
            compare(run, c, c.fn(), wp.get("out").toString(), ours.toString());
        }
    }

    /** The whole values of the generated cases that differ, which the failures file shortens. */
    private static final List<ObjectNode> GENERATED_DIFFERENCES = new ArrayList<>();

    private static void compare(ParityRun run, RecordedRenderCase c, String aspect, String wp, String ours) {
        if (!run.compare(c.id(), aspect, wp, ours) && c.id().startsWith(GENERATED)) {
            GENERATED_DIFFERENCES.add(OracleJson.MAPPER
                    .createObjectNode()
                    .put("id", c.id())
                    .put("aspect", aspect)
                    .put("wordpress", wp)
                    .put("quarkword", ours));
        }
    }

    /**
     * QuarkWord's answer; an exception is an answer too, so an input that makes us throw is reported as a difference
     * and recorded in {@code throwsSeen}, which the run asserts empty whatever the skip list says.
     */
    private static Optional<JsonNode> ours(RenderFunctions functions, RecordedRenderCase c, List<String> throwsSeen) {
        try {
            return functions.ours(c);
        } catch (RuntimeException e) {
            throwsSeen.add(c.id() + " (" + c.fn() + "): " + e);
            ObjectNode threw = OracleJson.MAPPER.createObjectNode();
            threw.put("out", "threw " + e);
            threw.put("styles", "");
            threw.putArray("queued");
            return Optional.of(threw);
        }
    }

    private static int shrinkRound;

    /** One oracle run for a shrinking round: which candidates, with the case's other inputs, still differ. */
    private static List<Boolean> stillDiffer(PhpOracle oracle, RecordedRenderCase c, List<String> candidates) {
        try {
            int round = shrinkRound++;
            List<RecordedRenderCase> probes = new ArrayList<>();
            List<PhpOracle.Case> batch = new ArrayList<>();
            for (int i = 0; i < candidates.size(); i++) {
                String id = "shrink-" + round + "-" + i;
                RecordedRenderCase probe = RenderArbitraries.withText(c, candidates.get(i));
                probe = new RecordedRenderCase(id, id, probe.fn(), probe.in(), null, true, probe.theme());
                probes.add(probe);
                // a cut through a surrogate pair cannot travel as JSON to PHP; such a candidate does not count
                if (!hasUnpairedSurrogate(candidates.get(i))) {
                    batch.add(new PhpOracle.Case(id, payload(probe)));
                }
            }
            Map<String, JsonNode> results =
                    oracle.withEnvironment("QW_THEME", c.theme()).run(DRIVER, batch);
            RenderFunctions functions = new RenderFunctions(new ClassicGlobalSettings());
            List<Boolean> verdicts = new ArrayList<>();
            for (RecordedRenderCase probe : probes) {
                JsonNode wp = results.get(probe.id());
                if (wp == null || !wp.has("out")) {
                    verdicts.add(wp != null && wp.has("error"));
                    continue;
                }
                ParityRun check =
                        new ParityRun("shrink", ParitySkipList.empty(), Path.of("target/wp-parity-shrink.json"));
                compareCase(
                        check,
                        probe,
                        wp,
                        ours(functions, probe, new ArrayList<>()).orElseThrow());
                verdicts.add(!check.mismatches().isEmpty());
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

    /** Every difference of the run, for the skip-list upkeep of the tasks that implement the supports. */
    private static void writeMismatches(ParityRun run) throws IOException {
        Path file = Path.of("target/wp-parity-mismatches.json");
        if (run.mismatches().isEmpty()) {
            Files.deleteIfExists(file);
            return;
        }
        ArrayNode out = OracleJson.MAPPER.createArrayNode();
        for (ParityRun.Mismatch m : run.mismatches()) {
            out.addObject()
                    .put("id", m.caseId())
                    .put("aspect", m.aspect())
                    .put("wordpress", m.wordpress())
                    .put("quarkword", m.quarkword());
        }
        Files.writeString(
                file, OracleJson.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(out));
    }

    /**
     * A reader case: WordPress's answer restricted to the recorded fields must equal the recording (aspect
     * {@code recorded}); every field QuarkWord answers is compared with WordPress's under the field's name.
     */
    private static void compareReaderCase(ParityRun run, RecordedRenderCase c, JsonNode wp, Optional<JsonNode> ours) {
        if (c.out() != null) {
            JsonNode expected = c.out();
            JsonNode actual = wp;
            if (expected.isObject() && !ReaderCases.DUMP_THEME.equals(c.fn())) {
                ObjectNode subset = OracleJson.MAPPER.createObjectNode();
                expected.fieldNames()
                        .forEachRemaining(field -> subset.set(
                                field, wp.path(field).isMissingNode() ? NullNode.getInstance() : wp.get(field)));
                actual = subset;
            }
            run.compare(c.id(), "recorded", actual.toString(), expected.toString());
        }
        if (ours.isPresent()) {
            if (ReaderCases.DUMP_THEME.equals(c.fn())) {
                run.compare(c.id(), c.fn(), wp.toString(), ours.get().toString());
            } else {
                compareFields(run, c.id(), wp, ours.get());
            }
        }
    }

    /** Compares every field of {@code ours} with the same field of {@code reference}, under the field's name. */
    private static void compareFields(ParityRun run, String id, JsonNode reference, JsonNode ours) {
        ours.fieldNames()
                .forEachRemaining(field -> run.compare(
                        id,
                        field,
                        reference.path(field).toString(),
                        ours.get(field).toString()));
    }

    /**
     * The generated families: {@value #GENERATED_PER_FAMILY} cases of each driver function from
     * {@link RenderArbitraries}, seeded {@code blocks-render-<family>}, plus the full-chain family ({@code chains}:
     * one text through {@code the_content}, {@code the_title} and the generated and the manual {@code the_excerpt}).
     * Every case is a request of its own.
     */
    static List<RecordedRenderCase> generatedCases() {
        List<RecordedRenderCase> out = new ArrayList<>();
        family(
                out,
                "do_blocks",
                "do_blocks",
                RenderArbitraries.blocksCase(false),
                i -> RecordedRenderCase.DEFAULT_THEME);
        family(
                out,
                "render_block",
                "render_block",
                RenderArbitraries.blocksCase(true),
                i -> RecordedRenderCase.DEFAULT_THEME);
        family(
                out,
                "apply_block_hooks",
                "apply_block_hooks",
                RenderArbitraries.blockHooksCase(),
                i -> RecordedRenderCase.DEFAULT_THEME);
        family(
                out,
                "the_content",
                "the_content",
                RenderArbitraries.contentCase(),
                i -> RecordedRenderCase.DEFAULT_THEME);
        family(out, "the_title", "the_title", RenderArbitraries.titleCase(), i -> RecordedRenderCase.DEFAULT_THEME);
        family(
                out,
                "get_the_excerpt",
                "get_the_excerpt",
                RenderArbitraries.excerptCase(),
                i -> RecordedRenderCase.DEFAULT_THEME);
        family(
                out,
                "the_excerpt",
                "the_excerpt",
                RenderArbitraries.excerptCase(),
                i -> RecordedRenderCase.DEFAULT_THEME);
        family(
                out,
                "excerpt_remove_blocks",
                "excerpt_remove_blocks",
                RenderArbitraries.excerptBlocksCase(),
                i -> RecordedRenderCase.DEFAULT_THEME);
        family(
                out,
                "content_tags",
                "content_tags",
                RenderArbitraries.contentTagsCase(),
                i -> RecordedRenderCase.DEFAULT_THEME);
        family(
                out,
                "do_shortcode",
                "do_shortcode",
                RenderArbitraries.shortcodeCase(),
                i -> i % 3 == 0 ? "quarkword" : RecordedRenderCase.DEFAULT_THEME);
        family(
                out,
                "insecure_home_url",
                "with_options",
                RenderArbitraries.insecureCase(),
                i -> RecordedRenderCase.DEFAULT_THEME);
        family(
                out,
                "page",
                "page",
                RenderArbitraries.pageCase(),
                i -> i % 2 == 0 ? "quarkword" : RecordedRenderCase.DEFAULT_THEME);
        List<String> texts =
                GeneratedCases.sample(RenderArbitraries.chainText(), "blocks-render-chains", GENERATED_PER_FAMILY / 4);
        for (int i = 0; i < texts.size(); i++) {
            out.addAll(RenderArbitraries.chainCases(GENERATED + "chains-" + i, texts.get(i)));
        }
        return out;
    }

    private static void family(
            List<RecordedRenderCase> out, String family, String fn, Gen<ObjectNode> inputs, IntFunction<String> theme) {
        List<ObjectNode> sample = GeneratedCases.sample(inputs, "blocks-render-" + family, GENERATED_PER_FAMILY);
        for (int i = 0; i < sample.size(); i++) {
            String id = GENERATED + family + "-" + i;
            out.add(new RecordedRenderCase(id, id, fn, sample.get(i), null, true, theme.apply(i)));
        }
    }

    private static ObjectNode payload(RecordedRenderCase c) {
        ObjectNode in = OracleJson.MAPPER.createObjectNode();
        in.put("request", c.request());
        in.put("fn", c.fn());
        in.set("in", c.in());
        return in;
    }
}
