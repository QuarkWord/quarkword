package org.quarkword.lib.wprestschema;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Every recorded case of the shared case file without php: QuarkWord answers as WordPress answered when the case was
 * recorded. Where WordPress stops with a PHP error, QuarkWord refuses the value (README, D2). The few cases left
 * unrecorded show a deliberate difference (the skip list) and are compared only by the parity tier.
 */
class RecordedCasesTest {

    @Test
    void everyRecordedCaseMatches() {
        List<RecordedCase> cases = RecordedCases.load();
        assertThat(cases).hasSizeGreaterThan(14_000);
        List<String> differences = new ArrayList<>();
        int compared = 0;
        for (RecordedCase c : cases) {
            if (c.out() == null) {
                assertThat(c.id()).as("an unrecorded case").startsWith("pattern-");
                continue;
            }
            JsonNode ours = Functions.ours(c.value(), c.schema(), c.param());
            if (c.fatal()) {
                if (ours.isBoolean()) {
                    differences.add(c.id() + ": WordPress stops with "
                            + c.out().get("fatal").asText() + ", QuarkWord accepts " + c.value() + " for "
                            + c.schema());
                }
                continue;
            }
            compared++;
            if (!ours.toString().equals(c.out().toString())) {
                differences.add(c.id() + ": " + c.value() + " for " + c.schema() + "\n    wp   " + c.out()
                        + "\n    ours " + ours);
            }
        }
        System.out.println("lib-wp-rest-schema recorded cases: " + cases.size() + " cases, " + compared
                + " compared, " + (cases.size() - compared) + " where WordPress stops, " + differences.size()
                + " differences");
        assertThat(compared).isGreaterThan(14_000);
        assertThat(differences).as("differences from the recorded answers").isEmpty();
    }

    @Test
    void idsAreUniqueAndPrefixed() {
        Set<String> seen = new HashSet<>();
        for (RecordedCase c : RecordedCases.load()) {
            assertThat(seen.add(c.id())).as("duplicate id %s", c.id()).isTrue();
            String id = c.id().startsWith("fatal-") ? c.id().substring("fatal-".length()) : c.id();
            assertThat(List.of("pairs-", "random-", "cross-", "hand-", "shape-", "pattern-").stream()
                            .anyMatch(id::startsWith))
                    .as("the id %s names its source", c.id())
                    .isTrue();
            assertThat(c.fatal()).as("the fatal- prefix of %s", c.id()).isEqualTo(c.id().startsWith("fatal-"));
        }
    }
}
