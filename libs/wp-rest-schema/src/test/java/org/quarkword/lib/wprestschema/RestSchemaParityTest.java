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
 * Compares this library with WordPress 7.1.3's {@code rest_validate_value_from_schema} (testing/wp-oracle) on every
 * case of the shared case file, on the large inputs of {@link HostileCases} and on generated value and schema pairs: the answer (valid, or the error's code,
 * message and data) is the aspect "validate". A recorded answer that differs from WordPress's is reported as the
 * aspect "recorded". Active only with {@code -Pwp-parity}.
 */
@EnabledIfSystemProperty(named = "wp.version", matches = ".+")
class RestSchemaParityTest {

    static final Path DRIVER = Path.of("src/test/php/rest-schema-driver.php");
    static final Path SKIPS = Path.of("src/test/resources/wp-parity-skip.txt");
    static final Path FAILURES = Path.of("target/wp-parity-failures.json");
    static final String[] WORDPRESS_FILES = {
        "wp-includes/compat.php",
        "wp-includes/formatting.php",
        "wp-includes/kses.php",
        "wp-includes/functions.php",
        "wp-includes/load.php",
        "wp-includes/http.php",
        "wp-includes/class-wp-token-map.php",
        "wp-includes/html-api/html5-named-character-references.php",
        "wp-includes/html-api/class-wp-html-decoder.php",
        "wp-includes/class-wp-error.php",
        "wp-includes/class-wp-list-util.php",
        "wp-includes/Requests/src/Exception.php",
        "wp-includes/Requests/src/Exception/InvalidArgument.php",
        "wp-includes/Requests/src/Utility/InputValidator.php",
        "wp-includes/Requests/src/Ipv6.php",
        "wp-includes/rest-api.php"
    };
    /** The id prefix of generated cases: {@code gen/<i>}. */
    static final String GENERATED = "gen/";

    static final int GENERATED_CASES = 6_000;
    /**
     * The green run's comparisons (every case once with "validate", the recorded ones once more with "recorded"),
     * rounded down to a multiple of 100: below the count of a run that lost the generated cases or the hand cases.
     */
    static final int MIN_COMPARISONS = 35_800;

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    @Test
    void matchesWordPress() throws Exception {
        Path wordpress = WordPressSources.ensure(WordPressRelease.fromSystemProperty(), WORDPRESS_FILES);
        PhpOracle oracle = PhpOracle.create(wordpress);

        List<RecordedCase> cases = new ArrayList<>(RecordedCases.load());
        for (HostileCases.Hostile h : HostileCases.all()) {
            cases.add(new RecordedCase("hostile-" + h.id(), h.value(), h.schema(), "p", null));
        }
        List<SchemaCases.Pair> pairs =
                GeneratedCases.sample(SchemaCases.pairs(), "lib-wp-rest-schema", GENERATED_CASES);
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

        ParityRun run = new ParityRun("lib-wp-rest-schema", ParitySkipList.load(SKIPS), FAILURES);
        List<String> throwsSeen = new ArrayList<>();
        for (RecordedCase c : cases) {
            JsonNode wp = results.get(c.id());
            assertThat(wp).as("WordPress's answer for %s", c.id()).isNotNull();
            if (c.id().startsWith(GENERATED)) {
                run.generated(c.id(), c.value() + " for " + c.schema());
            }
            JsonNode answer = wp;
            String mine = ours(c, throwsSeen);
            if (answer.has("fatal")) {
                // WordPress stops with a PHP error; QuarkWord refuses the value (README, D2)
                run.compare(c.id(), "fatal", "refused", mine.equals("true") ? "accepted" : "refused");
            } else {
                run.compare(c.id(), "validate", answer.toString(), mine);
            }
            if (c.out() != null) {
                run.compare(c.id(), "recorded", wp.toString(), c.out().toString());
            }
        }
        System.out.println("lib-wp-rest-schema parity: " + cases.size() + " cases, " + run.comparisons()
                + " comparisons, " + run.mismatches().size() + " differences");
        run.assertParity(MIN_COMPARISONS);
        // a skip entry may excuse a difference from WordPress, never a QuarkWord exception
        assertThat(throwsSeen).as("cases where QuarkWord threw").isEmpty();
    }

    /** QuarkWord's answer as text; an exception is an answer too, recorded in {@code throwsSeen}. */
    private static String ours(RecordedCase c, List<String> throwsSeen) {
        try {
            return Functions.ours(c.value(), c.schema(), c.param()).toString();
        } catch (RuntimeException e) {
            throwsSeen.add(c.id() + ": " + e);
            return "threw " + e;
        }
    }
}
