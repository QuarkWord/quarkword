package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Path;
import java.util.ArrayList;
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
 * driver {@code src/test/php/render-driver.php}) on every case of {@code render-parity-cases.json}. The driver
 * boots once and forks one child per request group, so the cases of a group see one WordPress "request". A
 * recorded output that differs from WordPress's answer is reported as the aspect "recorded". Active only with
 * {@code -Pwp-parity}.
 */
@EnabledIfSystemProperty(named = "wp.version", matches = ".+")
class BlocksRenderParityTest {

    static final Path DRIVER = Path.of("src/test/php/render-driver.php");
    static final Path SKIPS = Path.of("src/test/resources/render-parity-skip.txt");
    static final Path FAILURES = Path.of("target/wp-parity-failures.json");
    /** Task 3 compares the three parts of the settings; Task 4 adds the block functions. */
    static final int MIN_COMPARISONS = 300;

    @Test
    void settingsMatchWordPress() throws Exception {
        Path wordpress = WordPressTree.ensure(System.getProperty("wp.version"));
        PhpOracle oracle = PhpOracle.create(wordpress);
        RenderFunctions functions = new RenderFunctions(new ClassicGlobalSettings());

        List<RecordedRenderCase> cases = new ArrayList<>();
        for (RecordedRenderCase c : RecordedRenderCase.load()) {
            if (c.oracle()) {
                cases.add(c);
            }
        }
        cases.addAll(generatedCases());

        List<PhpOracle.Case> batch = new ArrayList<>();
        for (RecordedRenderCase c : cases) {
            batch.add(new PhpOracle.Case(c.id(), payload(c)));
        }
        Map<String, JsonNode> results = oracle.run(DRIVER, batch);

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
        System.out.println("blocks-render parity: " + cases.size() + " cases, " + run.comparisons()
                + " comparisons, " + run.mismatches().size() + " differences, " + unanswered
                + " cases answered by WordPress only");
        run.assertParity(MIN_COMPARISONS);
    }

    /** Generated cases; Task 16 owns the permanent generators, and the fuzz runs of earlier tasks edit this locally. */
    static List<RecordedRenderCase> generatedCases() {
        return List.of();
    }

    private static ObjectNode payload(RecordedRenderCase c) {
        ObjectNode in = OracleJson.MAPPER.createObjectNode();
        in.put("request", c.request());
        in.put("fn", c.fn());
        in.set("in", c.in());
        return in;
    }
}
