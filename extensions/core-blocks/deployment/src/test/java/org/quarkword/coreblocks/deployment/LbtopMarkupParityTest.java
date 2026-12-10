package org.quarkword.coreblocks.deployment;

import io.quarkus.arc.All;
import io.quarkus.arc.InstanceHandle;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.Filters;

/**
 * The core blocks' markup compared with WordPress 7.1.3 on {@code lbtop}, the block theme whose theme.json sets the
 * lightbox at the top level only and gives the button width presets of its own: see {@link CoreBlocksMarkupParity}.
 */
@EnabledIfSystemProperty(named = "wp.version", matches = ".+")
class LbtopMarkupParityTest {

    static final String THEME = "lbtop";

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksMarkupParity.app(THEME, LbtopMarkupParityTest.class);

    @Inject
    BlockRendering rendering;

    @Inject
    @All
    List<InstanceHandle<ContentFilter>> contentFilters;

    @Test
    void markupMatchesWordPress() throws Exception {
        CoreBlocksMarkupParity.run(THEME, rendering, Filters.ordered(contentFilters));
    }
}
