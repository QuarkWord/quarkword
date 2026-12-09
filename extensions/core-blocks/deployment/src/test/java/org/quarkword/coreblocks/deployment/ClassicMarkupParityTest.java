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

/** The core blocks' markup compared with WordPress 7.1.3 on {@code qwclassic}, the classic theme without theme.json: see {@link CoreBlocksMarkupParity}. */
@EnabledIfSystemProperty(named = "wp.version", matches = ".+")
class ClassicMarkupParityTest {

    static final String THEME = "qwclassic";

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksMarkupParity.app(THEME, ClassicMarkupParityTest.class);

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
