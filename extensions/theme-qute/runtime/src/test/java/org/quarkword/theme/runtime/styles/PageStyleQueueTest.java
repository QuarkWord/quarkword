package org.quarkword.theme.runtime.styles;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.AssetCollector;

/**
 * The block style variation styles in a block theme's head queue: WordPress queues the handle at
 * {@code wp_enqueue_scripts} priority 1, before {@code wp-block-library}, on a page whose rendering wrote a variation
 * instance, and leaves it out of the queue on a page without one. The rendering itself never queues it.
 */
class PageStyleQueueTest {

    static final String VARIATIONS = GlobalStylesSource.VARIATION_STYLES;

    @Test
    void variationStylesJoinAtPriorityOneOnlyWithInlineCss() {
        // a page with an instance: the render added inline CSS, queued only its block's style
        AssetCollector instance = assets(List.of("wp-block-button"), Map.of(VARIATIONS, List.of(".x{color:red}")));
        assertThat(PageStyleQueue.queue(
                        true,
                        PageStyleQueue.rendered(instance),
                        Set.of("core-block-supports"),
                        true,
                        List.of("qw-theme-style")))
                .containsExactly(
                        AssetCollector.AUTO_SIZES_HANDLE,
                        "wp-block-button",
                        VARIATIONS,
                        "wp-block-library",
                        "global-styles",
                        "core-block-supports",
                        "wp-block-template-skip-link",
                        "qw-theme-style");

        // no instance: the handle is not queued at all
        AssetCollector none = assets(List.of("wp-block-button"), Map.of());
        assertThat(PageStyleQueue.queue(
                        true,
                        PageStyleQueue.rendered(none),
                        Set.of("core-block-supports"),
                        true,
                        List.of("qw-theme-style")))
                .containsExactly(
                        AssetCollector.AUTO_SIZES_HANDLE,
                        "wp-block-button",
                        "wp-block-library",
                        "global-styles",
                        "core-block-supports",
                        "wp-block-template-skip-link",
                        "qw-theme-style");

        // with the blocks' custom CSS too: the variation styles first, both at priority 1
        AssetCollector both = assets(
                List.of(GlobalStylesSource.CUSTOM_CSS, "wp-block-button"),
                Map.of(VARIATIONS, List.of(".x{color:red}")));
        assertThat(PageStyleQueue.queue(true, PageStyleQueue.rendered(both), Set.of(), false, List.of()))
                .containsExactly(
                        AssetCollector.AUTO_SIZES_HANDLE,
                        "wp-block-button",
                        VARIATIONS,
                        GlobalStylesSource.CUSTOM_CSS,
                        "wp-block-library",
                        "global-styles");
    }

    /** A request's assets as far as the queue reads them: the queued styles and the inline CSS of each handle. */
    private static AssetCollector assets(List<String> styles, Map<String, List<String>> inline) {
        return new AssetCollector() {
            @Override
            public List<String> inlineStyles(String handle) {
                return inline.getOrDefault(handle, List.of());
            }

            @Override
            public void enqueueStyle(String handle) {}

            @Override
            public void dequeueStyle(String handle) {}

            @Override
            public void enqueueScript(String handle) {}

            @Override
            public void enqueueScriptModule(String id) {}

            @Override
            public void addInlineStyle(String handle, String css) {}

            @Override
            public void addSupportStyle(String css, int priority) {}

            @Override
            public void addFooterMarkup(String html) {}

            @Override
            public String printStoredStyles() {
                return "";
            }

            @Override
            public String printSupportStyles() {
                return "";
            }

            @Override
            public List<String> footerMarkup() {
                return List.of();
            }

            @Override
            public Snapshot snapshot() {
                return new Snapshot(0, 0, 0);
            }

            @Override
            public void rollbackTo(Snapshot snapshot) {}

            @Override
            public List<String> styles() {
                return styles;
            }

            @Override
            public List<String> scripts() {
                return List.of();
            }

            @Override
            public List<String> scriptModules() {
                return List.of();
            }
        };
    }
}
