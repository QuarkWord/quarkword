package org.quarkword.coreblocks.runtime.blocks;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;
import org.quarkword.blocks.BlockRenderContext;

/**
 * A tabs block's panels find its counter by the identity of the tabs id node its context filter made: the node is one
 * of its own, equal to the saved value, and every copy a panel's renderer receives keeps it.
 */
class TabPanelCountersTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static final List<String> SCALARS =
            List.of("\"t\"", "\"\"", "0", "5", "-1", "1.5", "1e400", "123456789012345678901234567890", "true", "false");

    @Test
    void freshNodesAreEqualButNeverShared() throws Exception {
        for (String text : SCALARS) {
            JsonNode saved = JSON.readTree(text);
            JsonNode fresh = TabPanelCounters.fresh(saved);
            assertThat(fresh).as(text).isEqualTo(saved).isNotSameAs(saved);
            assertThat(TabPanelCounters.fresh(saved)).as(text).isNotSameAs(fresh);
        }
    }

    @Test
    void theNodeReachesARendererAsTheSameObject() throws Exception {
        TabPanelCounters counters = new TabPanelCounters();
        for (String text : SCALARS) {
            JsonNode tabsId = TabPanelCounters.fresh(JSON.readTree(text));
            String block = counters.register(tabsId);
            ObjectNode context = JSON.createObjectNode();
            context.set(TabsContextFilter.TABS_ID, tabsId);
            // the copies the pipeline and the render context make
            BlockRenderContext render = new BlockRenderContext(
                    TabsContextFilter.TAB_PANEL,
                    JSON.createObjectNode(),
                    OptionalLong.empty(),
                    "",
                    context.deepCopy(),
                    Optional.empty());
            JsonNode received = render.blockContext().get(TabsContextFilter.TABS_ID);
            assertThat(received).as(text).isSameAs(tabsId);
            assertThat(counters.blockOf(received)).as(text).isEqualTo(block);
            // an equal node of another block, or of the saved markup, names no block
            assertThat(counters.blockOf(JSON.readTree(text))).as(text).isNull();
        }
    }
}
