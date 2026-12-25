package org.quarkword.it.coreblocks;

import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import org.eclipse.microprofile.config.ConfigProvider;
import org.quarkword.blocks.BlockPattern;
import org.quarkword.blocks.BlockPatternProvider;
import org.quarkword.testing.wprenderparity.RenderFixtures;

/**
 * Test scaffolding, not part of any API: registers the patterns of the render comparison's fixture set, each with only
 * its name, title and markup, as the WordPress side's must-use plugin registers them with
 * {@code register_block_pattern}. The fixture set is the one the application's run builds, named by
 * {@value #FIXTURES_KEY} ({@value #DEFAULT_FIXTURES} unless a test profile names another), so the application
 * registers what WordPress's site of that run registers. The pattern registry reads its providers once, when the
 * application starts.
 */
@ApplicationScoped
public class ItParityPatterns implements BlockPatternProvider {

    /** The configuration key naming the fixture set of the application's run. */
    static final String FIXTURES_KEY = "it.render-parity.fixtures";

    /** The fixture set of a run whose profile names none. */
    static final String DEFAULT_FIXTURES = "base";

    /** The fixture set of the application's run. */
    static String fixtures() {
        return ConfigProvider.getConfig()
                .getOptionalValue(FIXTURES_KEY, String.class)
                .orElse(DEFAULT_FIXTURES);
    }

    @Override
    public List<BlockPattern> patterns() {
        return RenderFixtures.load(fixtures()).patterns().stream()
                .map(p -> BlockPattern.builder(p.name(), p.title(), p.content()).build())
                .toList();
    }
}
