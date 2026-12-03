package org.quarkword.lib.wprestschema;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.quarkword.testing.wporacle.GeneratedCases;
import org.quarkword.testing.wporacle.ParityRun;
import org.quarkword.testing.wporacle.ParitySkipList;
import org.quarkword.testing.wporacle.PhpOracle;
import org.quarkword.testing.wporacle.WordPressRelease;
import org.quarkword.testing.wporacle.WordPressSources;

/**
 * Compares {@link RestSchema#sanitize} with WordPress 7.1.3's {@code rest_sanitize_value_from_schema}
 * (testing/wp-oracle) on every value and schema pair of the shared case file, on the large inputs of
 * {@link HostileCases} and on generated pairs of {@link SchemaCases#sanitizingPairs()}: the sanitized value as PHP
 * holds it (keys, integers, floats and text exact, one line per value) or the error is the aspect "sanitize"; a pair
 * WordPress stops on
 * with a PHP error must be refused (aspect "fatal", README D2). Active only with {@code -Pwp-parity}.
 */
@EnabledIfSystemProperty(named = "wp.version", matches = ".+")
class RestSchemaSanitizeParityTest {

    static final Path DRIVER = Path.of("src/test/php/rest-schema-sanitize-driver.php");
    static final Path SKIPS = Path.of("src/test/resources/wp-parity-sanitize-skip.txt");
    static final Path FAILURES = Path.of("target/wp-parity-sanitize-failures.json");

    /** The id prefix of generated cases: {@code sanitize-gen/<i>}. */
    static final String GENERATED = "sanitize-gen/";

    static final int GENERATED_CASES = 6_000;

    /** The green run's comparisons (every case once), rounded down to a multiple of 100. */
    static final int MIN_COMPARISONS = 20_900;

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    @Test
    void matchesWordPress() throws Exception {
        Path wordpress =
                WordPressSources.ensure(WordPressRelease.fromSystemProperty(), RestSchemaParityTest.WORDPRESS_FILES);
        PhpOracle oracle = PhpOracle.create(wordpress);

        List<RecordedCase> cases = new ArrayList<>(RecordedCases.load());
        for (HostileCases.Hostile h : HostileCases.all()) {
            cases.add(new RecordedCase("hostile-" + h.id(), h.value(), h.schema(), "p", null));
        }
        List<SchemaCases.Pair> pairs =
                GeneratedCases.sample(SchemaCases.sanitizingPairs(), "lib-wp-rest-schema-sanitize", GENERATED_CASES);
        for (int i = 0; i < pairs.size(); i++) {
            cases.add(new RecordedCase(
                    GENERATED + i, pairs.get(i).value(), pairs.get(i).schema(), "p", null));
        }

        List<PhpOracle.Case> batch = new ArrayList<>();
        for (RecordedCase c : cases) {
            ObjectNode in = NODES.objectNode();
            in.put("value", c.value());
            in.put("schema", c.schema());
            in.put("param", c.param());
            batch.add(new PhpOracle.Case(c.id(), in));
        }
        Map<String, JsonNode> results = oracle.run(DRIVER, batch);

        ParityRun run = new ParityRun("lib-wp-rest-schema sanitize", ParitySkipList.load(SKIPS), FAILURES);
        List<String> throwsSeen = new ArrayList<>();
        for (RecordedCase c : cases) {
            JsonNode wp = results.get(c.id());
            assertThat(wp).as("WordPress's answer for %s", c.id()).isNotNull();
            if (c.id().startsWith(GENERATED)) {
                run.generated(c.id(), c.value() + " for " + c.schema());
            }
            JsonNode mine = ours(c, throwsSeen);
            if (wp.has("fatal")) {
                // WordPress stops with a PHP error; QuarkWord answers an error (README, D2)
                boolean refused = mine != null && mine.has("error");
                run.compare(c.id(), "fatal", "refused", refused ? "refused" : "accepted " + mine);
            } else {
                run.compare(c.id(), "sanitize", wp.toString(), String.valueOf(mine));
            }
        }
        System.out.println("lib-wp-rest-schema sanitize parity: " + cases.size() + " cases, " + run.comparisons()
                + " comparisons, " + run.mismatches().size() + " differences");
        run.assertParity(MIN_COMPARISONS);
        // a skip entry may excuse a difference from WordPress, never a QuarkWord exception
        assertThat(throwsSeen).as("cases where QuarkWord threw").isEmpty();
    }

    /** QuarkWord's answer; an exception is recorded in {@code throwsSeen} and answers null. */
    private static JsonNode ours(RecordedCase c, List<String> throwsSeen) {
        try {
            return Functions.oursSanitized(c.value(), c.schema(), c.param());
        } catch (RuntimeException e) {
            throwsSeen.add(c.id() + ": " + e);
            return null;
        }
    }
}
