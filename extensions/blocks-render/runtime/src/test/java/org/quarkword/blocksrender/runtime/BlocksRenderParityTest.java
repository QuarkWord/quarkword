package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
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
 * "recorded". Active only with {@code -Pwp-parity}.
 */
@EnabledIfSystemProperty(named = "wp.version", matches = ".+")
class BlocksRenderParityTest {

    static final Path DRIVER = Path.of("src/test/php/render-driver.php");
    static final Path SKIPS = Path.of("src/test/resources/render-parity-skip.txt");
    static final Path FAILURES = Path.of("target/wp-parity-failures.json");
    /** Re-pinned in Task 13: 8,959 comparisons on twelve themes then (E2 Tasks 3–13, E3 Tasks 1a–10 in progress). */
    static final int MIN_COMPARISONS = 8900;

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
        for (RecordedRenderCase c : cases) {
            JsonNode wp = results.get(c.id());
            assertThat(wp).as("WordPress's answer for %s", c.id()).isNotNull();
            assertThat(wp.has("out"))
                    .as("the driver's result for %s has 'out'", c.id())
                    .isTrue();
            assertThat(wp.path("styles").isTextual())
                    .as("the driver's result for %s has 'styles'", c.id())
                    .isTrue();
            assertThat(wp.path("queued").isArray())
                    .as("the driver's result for %s has 'queued'", c.id())
                    .isTrue();
            Optional<JsonNode> ours = functions.ours(c);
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
            } else if ("settings".equals(c.fn())) {
                for (String part : List.of("theme_has_theme_json", "settings", "styles")) {
                    run.compare(
                            c.id(),
                            part,
                            wp.get("out").path(part).toString(),
                            ours.get().path(part).toString());
                }
            } else if (ours.get().has("queued")) {
                // Task 4: the block functions answer the HTML, the queued handles and the stored CSS
                run.compare(
                        c.id(),
                        c.fn(),
                        wp.get("out").toString(),
                        ours.get().get("out").toString());
                run.compare(
                        c.id(),
                        "queued",
                        wp.get("queued").toString(),
                        ours.get().get("queued").toString());
                run.compare(
                        c.id(),
                        "styles",
                        wp.get("styles").toString(),
                        ours.get().get("styles").toString());
            } else {
                run.compare(c.id(), c.fn(), wp.get("out").toString(), ours.get().toString());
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
        System.out.println("blocks-render parity: " + cases.size() + " cases on " + byTheme.size() + " themes, "
                + run.comparisons() + " comparisons, " + run.mismatches().size() + " differences, " + unanswered
                + " cases answered by WordPress only");
        writeMismatches(run);
        run.assertParity(MIN_COMPARISONS);
    }

    /** Every difference of the run, for the skip-list upkeep of the tasks that implement the supports. */
    private static void writeMismatches(ParityRun run) throws java.io.IOException {
        Path file = Path.of("target/wp-parity-mismatches.json");
        if (run.mismatches().isEmpty()) {
            java.nio.file.Files.deleteIfExists(file);
            return;
        }
        com.fasterxml.jackson.databind.node.ArrayNode out = OracleJson.MAPPER.createArrayNode();
        for (ParityRun.Mismatch m : run.mismatches()) {
            out.addObject()
                    .put("id", m.caseId())
                    .put("aspect", m.aspect())
                    .put("wordpress", m.wordpress())
                    .put("quarkword", m.quarkword());
        }
        java.nio.file.Files.writeString(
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

    /** Generated cases; Task 16 owns the permanent generators, and the fuzz runs of earlier tasks edit this locally. */
    static List<RecordedRenderCase> generatedCases() {
        List<RecordedRenderCase> out = new ArrayList<>();
        return out;
    }

    private static ObjectNode payload(RecordedRenderCase c) {
        ObjectNode in = OracleJson.MAPPER.createObjectNode();
        in.put("request", c.request());
        in.put("fn", c.fn());
        in.set("in", c.in());
        return in;
    }
}
