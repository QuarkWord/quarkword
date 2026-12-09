package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.quarkword.coreblocks.deployment.CoreBlocksMarkupParity.MarkupCase;
import org.quarkword.testing.wporacle.ParitySkipList;

/**
 * How the markup comparison normalises the interactivity stores and applies its known differences: each run asserts only the entries whose case-glob matches
 * one of its cases, so a run of one theme or one family never fails on the entries of the others. Reads the files
 * only: no application, no php.
 */
class MarkupParityKnownDifferencesTest {

    @Test
    void aRunAssertsOnlyTheEntriesOfItsCases() throws Exception {
        MarkupCase other = new MarkupCase("lb/paragraph-void", "t", "lb", "paragraph", "<!-- wp:paragraph /-->", false);
        ParitySkipList none = CoreBlocksMarkupParity.knownDifferencesOf("unit-lb", List.of(other));
        assertThat(none.find("qwclassic/paragraph-in-the-content", "styles")).isEmpty();
        assertThat(none.problems()).isEmpty();

        MarkupCase own =
                new MarkupCase("qwclassic/paragraph-in-the-content", "t", "qwclassic", "paragraph", "<p>a</p>", true);
        ParitySkipList some = CoreBlocksMarkupParity.knownDifferencesOf("unit-qwclassic", List.of(own));
        assertThat(some.find(own.id(), "styles")).isPresent();
        // an entry of the run that covers nothing is still reported
        assertThat(some.problems()).hasSize(1);
    }

    @Test
    void everyEntryMatchesACaseAndNamesAnAspect() throws Exception {
        assertThat(CoreBlocksMarkupParity.checkKnownDifferences(CoreBlocksMarkupParity.allCases(), false))
                .isEmpty();
    }

    @Test
    void familyGlobsMatchAFamily() {
        assertThat(CoreBlocksMarkupParity.matchesAny(List.of("image*", "para*"), "paragraph"))
                .isTrue();
    }
}
