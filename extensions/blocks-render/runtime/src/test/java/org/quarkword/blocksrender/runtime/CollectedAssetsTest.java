package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.quarkword.lib.wpstyleengine.StyleStores;

/** The style queue against the registered handles, with WordPress 7.1.3's answers recorded in php. */
class CollectedAssetsTest {

    private static CollectedAssets collector(FixtureStyleRegistry registry) {
        return new CollectedAssets(new StyleStores(), false, registry);
    }

    @Test
    void unknownHandleIsNotQueued() {
        CollectedAssets assets = collector(FixtureStyleRegistry.knowing(List.of("wp-block-paragraph")));
        assets.enqueueStyle("wp-block-query");
        assertThat(assets.styles()).isEmpty();
        assets.enqueueStyle("wp-block-paragraph");
        assertThat(assets.styles()).containsExactly("wp-block-paragraph");
        // the handle before a "?" is the one asked for
        assets.enqueueStyle("wp-block-query?ver=1");
        assertThat(assets.styles()).containsExactly("wp-block-paragraph");
    }

    @Test
    void coreHandlesWithoutAStylesheetAreQueuedAndPrintNothing() {
        // php: wp_enqueue_style of qw-nobody, wp-block-query, wp-block-shortcode and wp-block-paragraph queues the
        // last three, on a classic theme and on Twenty Twenty-Five; the two without a stylesheet print ""
        for (boolean blockTheme : List.of(false, true)) {
            CollectedAssets assets = collector(FixtureStyleRegistry.of(blockTheme));
            for (String handle : List.of("qw-nobody", "wp-block-query", "wp-block-shortcode", "wp-block-paragraph")) {
                assets.enqueueStyle(handle);
            }
            assertThat(assets.styles())
                    .as("block theme %s", blockTheme)
                    .containsExactly("wp-block-query", "wp-block-shortcode", "wp-block-paragraph");
            assertThat(assets.printStoredStyles()).isEmpty();
        }
    }

    @Test
    void dequeueTakesTheHandleOutOfTheQueue() {
        // php: wp_dequeue_style of a queued handle (with "?ver=1") and of one never queued, then wp_enqueue_style again
        CollectedAssets assets = collector(FixtureStyleRegistry.of(false));
        assets.enqueueStyle("wp-block-paragraph");
        assets.enqueueStyle("wp-block-query");
        assets.enqueueStyle("wp-block-shortcode");
        assets.dequeueStyle("wp-block-query?ver=1");
        assets.dequeueStyle("qw-nobody");
        assertThat(assets.styles()).containsExactly("wp-block-paragraph", "wp-block-shortcode");
        // queued again, it joins the end of the queue
        assets.enqueueStyle("wp-block-query");
        assertThat(assets.styles()).containsExactly("wp-block-paragraph", "wp-block-shortcode", "wp-block-query");
    }

    @Test
    void inlineStyleOnUnknownHandleRegistersIt() {
        // php: wp_register_style('qw-inline', false), wp_add_inline_style('qw-inline', 'b{color:blue}') and
        // wp_enqueue_style('qw-inline') queue the handle and print this tag; WordPress's own callers register the
        // handle first, which addInlineStyle does for them
        CollectedAssets assets = collector(FixtureStyleRegistry.of(false));
        assets.addInlineStyle("qw-inline", "b{color:blue}");
        assets.enqueueStyle("qw-inline");
        assertThat(assets.styles()).containsExactly("qw-inline");
        assertThat(assets.printStoredStyles())
                .isEqualTo("<style id=\"qw-inline-inline-css\">\nb{color:blue}\n/*# sourceURL=qw-inline-inline-css */\n"
                        + "</style>\n");
    }

    @Test
    void handleEnqueuedBeforeItIsRegisteredJoinsTheQueueAtRegistration() {
        // php: wp_enqueue_style('qw-late') leaves the queue empty; wp_register_style('qw-late', false) and
        // wp_add_inline_style('qw-late', 'a{color:red}') queue it and it prints its tag; then qw-a1 enqueued, then
        // wp-block-paragraph, then qw-a1 again, then qw-a1 registered gives [qw-late, wp-block-paragraph, qw-a1]
        // (a classic theme and Twenty Twenty-Five alike)
        CollectedAssets assets = collector(FixtureStyleRegistry.of(false));
        assets.enqueueStyle("qw-late");
        assertThat(assets.styles()).isEmpty();
        assets.addInlineStyle("qw-late", "a{color:red}");
        assertThat(assets.styles()).containsExactly("qw-late");
        assertThat(assets.printStoredStyles())
                .isEqualTo("<style id=\"qw-late-inline-css\">\na{color:red}\n/*# sourceURL=qw-late-inline-css */\n"
                        + "</style>\n");
        assets.enqueueStyle("qw-a1");
        assets.enqueueStyle("wp-block-paragraph");
        assets.enqueueStyle("qw-a1");
        // registered here through the collector's one way to register, an inline style (empty, so no CSS)
        assets.addInlineStyle("qw-a1", "");
        assertThat(assets.styles()).containsExactly("qw-late", "wp-block-paragraph", "qw-a1");
    }

    @Test
    void inlineStyleWithoutCssStillRegistersTheHandle() {
        // CSS that the inline step drops ("0") leaves the handle registered, as wp_register_style did before it
        CollectedAssets assets = collector(FixtureStyleRegistry.knowing(List.of()));
        assets.addInlineStyle("qw-empty", "0");
        assets.enqueueStyle("qw-empty");
        assertThat(assets.styles()).containsExactly("qw-empty");
        assertThat(assets.printStoredStyles()).isEmpty();
    }

    @Test
    void scriptsAreQueuedAsGiven() {
        CollectedAssets assets = collector(FixtureStyleRegistry.knowing(List.of()));
        assets.enqueueScript("qw-script");
        assets.enqueueScriptModule("@qw/module");
        assertThat(assets.scripts()).containsExactly("qw-script");
        assertThat(assets.scriptModules()).containsExactly("@qw/module");
    }

    @Test
    void theDefaultRegistryKnowsEveryHandle() {
        CollectedAssets assets = new CollectedAssets(new StyleStores(), false);
        assets.enqueueStyle("qw-nobody");
        assertThat(assets.styles()).containsExactly("qw-nobody");
    }
}
