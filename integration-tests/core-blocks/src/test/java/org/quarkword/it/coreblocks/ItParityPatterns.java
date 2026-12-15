package org.quarkword.it.coreblocks;

import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import org.quarkword.blocks.BlockPattern;
import org.quarkword.blocks.BlockPatternProvider;
import org.quarkword.testing.wprenderparity.RenderFixtures;

/**
 * Test scaffolding, not part of any API: registers the render comparison's {@code base} fixture patterns, each with
 * only its name, title and markup, as the WordPress side's must-use plugin registers them with
 * {@code register_block_pattern}. The pattern registry reads its providers once, when the application starts, so the
 * patterns are those of the {@code base} fixtures for every test of the application.
 */
@ApplicationScoped
public class ItParityPatterns implements BlockPatternProvider {

    /** The fixture set whose patterns are registered. */
    static final String FIXTURES = "base";

    @Override
    public List<BlockPattern> patterns() {
        return RenderFixtures.load(FIXTURES).patterns().stream()
                .map(p -> BlockPattern.builder(p.name(), p.title(), p.content()).build())
                .toList();
    }
}
