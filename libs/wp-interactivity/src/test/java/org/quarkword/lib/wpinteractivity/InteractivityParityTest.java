package org.quarkword.lib.wpinteractivity;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.quarkword.testing.wporacle.OracleJson;
import org.quarkword.testing.wporacle.ParityRun;
import org.quarkword.testing.wporacle.ParitySkipList;

/**
 * Compares this library with WordPress 7.1.3's Interactivity API booted from the pinned release without a database
 * (one php process per case, {@link ParityCases}): the hand cases of {@code parity-cases.json} and the programmatic
 * cases below, each aspect the driver answers ({@code out}, {@code returns}, {@code data}, {@code dataJson},
 * {@code notices}). Active only with {@code -Pwp-parity}.
 */
@EnabledIfSystemProperty(named = "wp.version", matches = ".+")
class InteractivityParityTest {

    static final Path CASES = Path.of("src/test/resources/parity-cases.json");
    static final Path SKIPS = Path.of("src/test/resources/wp-parity-skip.txt");
    static final Path FAILURES = Path.of("target/wp-parity-failures.json");
    static final List<String> ASPECTS = List.of("out", "returns", "data", "dataJson", "notices");

    /** The least number of comparisons a complete run makes. */
    static final int MIN_COMPARISONS = 1000;

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    @Test
    void matchesWordPress() throws Exception {
        List<ObjectNode> cases = new ArrayList<>();
        for (JsonNode c : OracleJson.MAPPER.readTree(CASES.toFile())) {
            cases.add((ObjectNode) c);
        }
        cases.addAll(programmaticCases());
        Map<String, JsonNode> answers = ParityCases.run(cases);

        ParityRun run = new ParityRun("lib-wp-interactivity", ParitySkipList.load(SKIPS), FAILURES);
        List<String> throwsSeen = new ArrayList<>();
        List<String> phpThrew = new ArrayList<>();
        for (ObjectNode c : cases) {
            String id = c.get("id").asText();
            JsonNode wp = answers.get(id);
            if (wp.has("throwable")) {
                phpThrew.add(id + ": " + wp.get("throwable").asText());
            }
            JsonNode ours;
            try {
                ours = Functions.ours(c);
            } catch (RuntimeException e) {
                throwsSeen.add(id + ": " + e);
                ours = NODES.objectNode();
            }
            for (String aspect : ASPECTS) {
                run.compare(id, aspect, text(wp.get(aspect)), text(ours.get(aspect)));
            }
        }
        System.out.println("lib-wp-interactivity parity: " + cases.size() + " cases, " + run.comparisons()
                + " comparisons, " + run.mismatches().size() + " differences");
        assertThat(phpThrew).as("cases WordPress could not run").isEmpty();
        run.assertParity(MIN_COMPARISONS);
        // a skip entry may excuse a difference from WordPress, never a QuarkWord exception
        assertThat(throwsSeen).as("cases where QuarkWord threw").isEmpty();
    }

    private static String text(JsonNode node) throws IOException {
        return node == null ? "<missing>" : OracleJson.MAPPER.writeValueAsString(node);
    }

    /** Cases too deep to write by hand: nested lists under a state key and in a context. */
    static List<ObjectNode> programmaticCases() {
        List<ObjectNode> cases = new ArrayList<>();
        // the client data adds three arrays (the data, state and the namespace): 509 lists print, 510 do not
        for (int depth : new int[] {508, 509, 510, 511}) {
            ObjectNode c =
                    NODES.objectNode().put("id", "store-deep-state-" + depth).put("fn", "merge");
            ObjectNode value = NODES.objectNode();
            value.set("a", nested(depth));
            c.putArray("steps").addArray().add("state").add("qw").add(value);
            cases.add(c);
        }
        for (int depth : new int[] {511, 512, 513}) {
            ObjectNode c = NODES.objectNode().put("id", "context-deep-" + depth).put("fn", "context_attr");
            c.set("context", nested(depth));
            cases.add(c);
            ObjectNode named =
                    c.deepCopy().put("id", "context-deep-ns-" + depth).put("namespace", "my/ns");
            cases.add(named);
        }
        cases.addAll(processingCases());
        return cases;
    }

    /** Processing cases too large to write by hand: the seek limit, deep contexts, deep elements, deep JSON. */
    static List<ObjectNode> processingCases() {
        List<ObjectNode> cases = new ArrayList<>();
        ObjectNode x = NODES.objectNode().put("x", "X");
        ArrayNode seeks = processCase(cases, "process-text-seek-limit", x);
        for (int n : new int[] {999, 1000, 1001, 1100}) {
            seeks.add(Functions.wrap("<p data-wp-text=\"state.x\">.</p>".repeat(n)));
        }
        ArrayNode contexts = processCase(cases, "process-context-deep-512-5000", null);
        for (int n : new int[] {512, 5000}) {
            contexts.add(Functions.deepContexts(n));
        }
        ArrayNode json = processCase(cases, "process-context-json-depth", null);
        for (int n : new int[] {511, 512, 513}) {
            json.add(Functions.wrap("<div data-wp-context='" + Functions.deepJson(n)
                    + "'><p data-wp-bind--data-ok=\"!context.a\">x</p></div>"));
        }
        processCase(cases, "process-walk-deep-divs", x).add(Functions.deepDivs(10_000));
        processCase(cases, "process-hostile-deep-divs", x).add(Functions.deepDivs(100_000));
        processCase(cases, "process-hostile-less-than-signs", x)
                .add(Functions.wrap("<p data-wp-text=\"state.x\">x</p>" + "<".repeat(1_000_000)));
        processCase(cases, "process-hostile-many-suffixes", NODES.objectNode().put("s", "S"))
                .add(Functions.manySuffixes(10_000));
        return cases;
    }

    private static ArrayNode processCase(List<ObjectNode> cases, String id, ObjectNode state) {
        ObjectNode c = NODES.objectNode().put("id", id).put("fn", "process");
        if (state != null) {
            c.putArray("steps").addArray().add("state").add("qw").add(state);
        }
        cases.add(c);
        return c.putArray("htmls");
    }

    /** {@code depth} lists nested around the string "x". */
    static JsonNode nested(int depth) {
        JsonNode value = NODES.textNode("x");
        for (int i = 0; i < depth; i++) {
            ArrayNode list = NODES.arrayNode();
            list.add(value);
            value = list;
        }
        return value;
    }
}
