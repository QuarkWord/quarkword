package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.arc.Arc;
import io.quarkus.arc.InjectableBean;
import io.quarkus.arc.InstanceHandle;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.inject.Any;
import java.lang.annotation.Annotation;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.BlockContextFilter;
import org.quarkword.blocksrender.BlockDataFilter;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.blocksrender.ForBlock;
import org.quarkword.core.WordPressPriority;

/**
 * The core blocks' hooks run where WordPress 7.1.3 runs them, among blocks-render's own filters, in an application with
 * the core blocks module. WordPress's callbacks of the hooks at priority 10, in their order (its live hook table, the
 * same on a classic and a block theme):
 *
 * <pre>
 * render_block_data:       block_core_gallery_data_id_backcompatibility, block_core_latest_posts_migrate_categories,
 *                          block_core_navigation_typographic_presets_backcompatibility,
 *                          block_core_query_disable_enhanced_pagination, wp_render_elements_support_styles,
 *                          wp_add_parent_layout_to_parsed_block, wp_render_block_style_variation_support_styles,
 *                          wp_render_custom_css_support_styles
 * render_block_core/query: block_core_query_disable_enhanced_pagination's callback (added while an enhanced Query
 *                          renders)
 * render_block_context:    _block_template_render_without_post_block_context, block_core_gallery_render_context,
 *                          block_core_tabs_provide_context
 * render_block_core/image: wp_restore_image_outer_container, WP_Duotone::restore_image_outer_container; while a
 *                          lightbox image renders, block_core_image_render_lightbox at 15
 * render_block at 11:      block_core_navigation_add_support_classes_to_container (its only callback)
 * </pre>
 *
 * The beans run in {@code @Priority} order, the higher first.
 */
class CoreFilterOrderTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(CoreFilterOrderTest.class);

    /** The beans of {@code type} with their priorities, in run order, kept when {@code forBlock} names it (or any). */
    private static Map<String, Integer> beans(Class<?> type, String forBlock) {
        List<InjectableBean<?>> found = new ArrayList<>();
        for (InstanceHandle<?> handle :
                Arc.container().select(type, Any.Literal.INSTANCE).handles()) {
            InjectableBean<?> bean = handle.getBean();
            if (forBlock == null || names(bean).contains(forBlock)) {
                found.add(bean);
            }
        }
        found.sort(Comparator.comparingInt((InjectableBean<?> bean) -> bean.getPriority())
                .reversed());
        Map<String, Integer> out = new LinkedHashMap<>();
        found.forEach(bean -> out.put(bean.getBeanClass().getSimpleName(), bean.getPriority()));
        return out;
    }

    private static List<String> names(InjectableBean<?> bean) {
        for (Annotation qualifier : bean.getQualifiers()) {
            if (qualifier instanceof ForBlock forBlock) {
                return Arrays.asList(forBlock.value());
            }
        }
        return List.of();
    }

    @Test
    void coreHooksTakeWordPressSubOrders() {
        Map<String, Integer> data = beans(BlockDataFilter.class, null);
        assertThat(data.get("GalleryDataFilter")).isEqualTo(WordPressPriority.of(10, 0));
        assertThat(data.get("LatestPostsCategoriesFilter")).isEqualTo(WordPressPriority.of(10, 1));
        assertThat(data.get("NavigationTypographyFilter")).isEqualTo(WordPressPriority.of(10, 2));
        assertThat(data.get("QueryEnhancedPagination")).isEqualTo(WordPressPriority.of(10, 3));
        assertThat(data.keySet())
                .containsExactly(
                        "GalleryDataFilter",
                        "LatestPostsCategoriesFilter",
                        "NavigationTypographyFilter",
                        "QueryEnhancedPagination",
                        "ElementsDataFilter",
                        "ParentLayoutDataFilter",
                        "VariationDataFilter",
                        "CustomCssDataFilter");

        Map<String, Integer> context = beans(BlockContextFilter.class, null);
        assertThat(context.get("TemplateContextFilter")).isEqualTo(WordPressPriority.of(10, 0));
        assertThat(context.get("GalleryContextFilter")).isEqualTo(WordPressPriority.of(10, 1));
        assertThat(context.keySet()).startsWith("TemplateContextFilter", "GalleryContextFilter");

        Map<String, Integer> image = beans(BlockOutputFilter.class, "core/image");
        assertThat(image)
                .containsExactly(
                        Map.entry("ImageOuterContainerFilter", WordPressPriority.of(10, 0)),
                        Map.entry("DuotoneImageFilter", WordPressPriority.of(10, 1)),
                        Map.entry("ImageLightboxFilter", WordPressPriority.of(15, 0)));

        // the enhanced pagination's callback at 10; the style handle's removal after every other callback
        Map<String, Integer> query = beans(BlockOutputFilter.class, "core/query");
        assertThat(query)
                .containsExactly(
                        Map.entry("Closing", WordPressPriority.of(10, 0)),
                        Map.entry("QueryStyleFilter", WordPressPriority.of(WordPressPriority.MAX_PRIORITY, 0)));

        // the navigation's support classes, the only callback at 11, after every block support at 10
        Map<String, Integer> navigation = beans(BlockOutputFilter.class, "core/navigation");
        assertThat(navigation).containsExactly(Map.entry("NavigationContainerFilter", WordPressPriority.of(11, 0)));
    }

    @Test
    void tabsContextFilterRunsAfterTheGallerys() {
        Map<String, Integer> context = beans(BlockContextFilter.class, null);
        assertThat(context.get("TabsContextFilter")).isEqualTo(WordPressPriority.of(10, 2));
        assertThat(context.keySet())
                .containsExactly("TemplateContextFilter", "GalleryContextFilter", "TabsContextFilter");
    }
}
