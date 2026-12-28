package org.quarkword.blocksrender.runtime.supports;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.runtime.DuotoneHarness;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.blocksrender.runtime.PipelineBeanOrder;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.blocksrender.runtime.SupportsPipelines;
import org.quarkword.core.WordPressPriority;

/**
 * The supports composed: the filter beans run in WordPress 7.1.3's order (its live hook dump, Twenty Twenty-Five, 133
 * block types), so a block with many supports gets its classes, stored rules and inline styles in WordPress's order;
 * every support patches the first tag WordPress patches, whatever the content starts with; and a block whose type
 * is not registered gets what WordPress gives an unregistered block. Expected outputs are WordPress's recorded items
 * (bt.jsonl) and php answers through the parity driver ({@code supports_render},
 * {@code /supports-cases/first-tags.jsonl}).
 */
class FilterOrderTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String THEME = "twentytwentyfive";

    /** WordPress 7.1.3's live callbacks of the three hooks and the support registry (verbatim dump). */
    static final String WORDPRESS_DUMP = """
            == render_block
              10  wp_render_typography_support  args=2
              10  wp_strip_inline_note_markers  args=1
              10  _wp_add_block_level_presets_class  args=2
              10  wp_render_elements_class_name  args=2
              10  wp_render_layout_support_flag  args=2
              10  wp_render_position_support  args=2
              10  wp_render_dimensions_support  args=2
              10  WP_Duotone::render_duotone_support  args=3
              10  wp_render_background_support  args=2
              10  wp_render_block_style_variation_class_name  args=2
              10  wp_render_block_visibility_support  args=2
              10  wp_render_custom_css_class_name  args=2
              10  wp_render_block_states_support  args=2
              11  block_core_navigation_add_support_classes_to_container  args=2
            == render_block_data
              10  block_core_gallery_data_id_backcompatibility  args=1
              10  block_core_latest_posts_migrate_categories  args=1
              10  block_core_navigation_typographic_presets_backcompatibility  args=1
              10  block_core_query_disable_enhanced_pagination  args=1
              10  wp_render_elements_support_styles  args=1
              10  wp_add_parent_layout_to_parsed_block  args=3
              10  wp_render_block_style_variation_support_styles  args=2
              10  wp_render_custom_css_support_styles  args=1
            == pre_render_block
              10  _wp_add_block_level_preset_styles  args=2
            == WP_Block_Supports registry order
              align: register_attribute,apply
              custom-classname: register_attribute,apply
              generated-classname: apply
              colors: register_attribute,apply
              typography: register_attribute,apply
              border: register_attribute,apply
              layout: register_attribute
              position: register_attribute
              spacing: register_attribute,apply
              dimensions: register_attribute,apply
              duotone: register_attribute
              shadow: register_attribute,apply
              background: register_attribute
              block-style-variation:\s
              aria-label: register_attribute,apply
              anchor: register_attribute,apply
              custom-css: register_attribute
            block types: 133 theme=twentytwentyfive block theme=1
            """;

    /**
     * WordPress's callbacks as QuarkWord's beans; the core blocks' own callbacks (gallery, latest posts,
     * navigation, query) are beans of the core blocks module, which checks their order in its own application; here
     * they keep their sub-orders free.
     */
    static final Map<String, String> BEANS = Map.ofEntries(
            Map.entry("wp_render_typography_support", "TypographyFilter"),
            Map.entry("wp_strip_inline_note_markers", "InlineNoteMarkersFilter"),
            Map.entry("_wp_add_block_level_presets_class", "PresetsClassFilter"),
            Map.entry("wp_render_elements_class_name", "ElementsClassFilter"),
            Map.entry("wp_render_layout_support_flag", "LayoutFilter"),
            Map.entry("wp_render_position_support", "PositionFilter"),
            Map.entry("wp_render_dimensions_support", "AspectRatioFilter"),
            Map.entry("WP_Duotone::render_duotone_support", "DuotoneFilter"),
            Map.entry("wp_render_background_support", "BackgroundFilter"),
            Map.entry("wp_render_block_style_variation_class_name", "VariationClassFilter"),
            Map.entry("wp_render_block_visibility_support", "VisibilityFilter"),
            Map.entry("wp_render_custom_css_class_name", "CustomCssClassFilter"),
            Map.entry("wp_render_block_states_support", "StatesFilter"),
            Map.entry("block_core_navigation_add_support_classes_to_container", "core blocks module"),
            Map.entry("block_core_gallery_data_id_backcompatibility", "core blocks module"),
            Map.entry("block_core_latest_posts_migrate_categories", "core blocks module"),
            Map.entry("block_core_navigation_typographic_presets_backcompatibility", "core blocks module"),
            Map.entry("block_core_query_disable_enhanced_pagination", "core blocks module"),
            Map.entry("wp_render_elements_support_styles", "ElementsDataFilter"),
            Map.entry("wp_add_parent_layout_to_parsed_block", "ParentLayoutDataFilter"),
            Map.entry("wp_render_block_style_variation_support_styles", "VariationDataFilter"),
            Map.entry("wp_render_custom_css_support_styles", "CustomCssDataFilter"),
            Map.entry("_wp_add_block_level_preset_styles", "PresetsPreRender"));

    /** The dump's callbacks of one hook: priority then name, in run order. */
    private static List<String[]> dumped(String hook) {
        List<String[]> out = new ArrayList<>();
        boolean in = false;
        for (String line : WORDPRESS_DUMP.lines().toList()) {
            if (line.startsWith("== ")) {
                in = line.equals("== " + hook);
                continue;
            }
            String trimmed = line.strip();
            if (in && !trimmed.isEmpty()) {
                int space = trimmed.indexOf(' ');
                String rest = trimmed.substring(space).strip();
                out.add(new String[] {trimmed.substring(0, space), rest.substring(0, rest.indexOf(' '))});
            }
        }
        return out;
    }

    /** WordPress's callbacks of {@code hook} at priority 10 as bean names, without the core blocks module's. */
    private static List<String> wordPressBeans(String hook) {
        List<String> out = new ArrayList<>();
        for (String[] callback : dumped(hook)) {
            String bean = BEANS.get(callback[1]);
            assertThat(bean).as("a bean for %s", callback[1]).isNotNull();
            if ("10".equals(callback[0]) && !"core blocks module".equals(bean)) {
                out.add(bean);
            }
        }
        return out;
    }

    @Test
    void beanOrderIsWordPressOrder() {
        Map<String, List<String>> order = PipelineBeanOrder.ofMainBeans();
        // the plain render_block filters, then render_block_<name>, as WordPress runs them
        assertThat(order.get("render_block")).isEqualTo(wordPressBeans("render_block"));
        assertThat(order.get("render_block_data")).isEqualTo(wordPressBeans("render_block_data"));
        assertThat(order.get("pre_render_block")).isEqualTo(wordPressBeans("pre_render_block"));
        assertThat(order.get("render_block_core/group")).containsExactly("GroupInnerContainerFilter");
        assertThat(order.get("render_block_core/image"))
                .containsExactly("ImageOuterContainerFilter", "DuotoneImageFilter");
        assertThat(order.get("render_block_core/paragraph")).containsExactly("ParagraphClassFilter");
        assertThat(order.keySet())
                .containsExactly(
                        "pre_render_block",
                        "render_block_data",
                        "render_block",
                        "render_block_core/group",
                        "render_block_core/image",
                        "render_block_core/paragraph");
        // the Support order table: render_block 10.0 to 10.12; render_block_data 10.4 to 10.7 (0 to 3 stay free for
        // the core blocks' callbacks); pre_render_block 10.0
        List<Integer> renderBlock = List.of(
                SupportOrder.TYPOGRAPHY,
                SupportOrder.INLINE_NOTES,
                SupportOrder.PRESETS_CLASS,
                SupportOrder.ELEMENTS_CLASS,
                SupportOrder.LAYOUT,
                SupportOrder.POSITION,
                SupportOrder.DIMENSIONS,
                SupportOrder.DUOTONE,
                SupportOrder.BACKGROUND,
                SupportOrder.VARIATION_CLASS,
                SupportOrder.VISIBILITY,
                SupportOrder.CUSTOM_CSS_CLASS,
                SupportOrder.STATES);
        for (int sub = 0; sub < renderBlock.size(); sub++) {
            assertThat(renderBlock.get(sub)).isEqualTo(WordPressPriority.of(10, sub));
        }
        List<Integer> data = List.of(
                SupportOrder.DATA_ELEMENTS,
                SupportOrder.DATA_PARENT_LAYOUT,
                SupportOrder.DATA_VARIATION,
                SupportOrder.DATA_CUSTOM_CSS);
        for (int i = 0; i < data.size(); i++) {
            assertThat(data.get(i)).isEqualTo(WordPressPriority.of(10, 4 + i));
        }
        assertThat(SupportOrder.PRE_PRESETS).isEqualTo(WordPressPriority.of(10, 0));
        assertThat(List.of(
                        SupportOrder.GROUP_RESTORE,
                        SupportOrder.IMAGE_RESTORE_LAYOUT,
                        SupportOrder.IMAGE_RESTORE_DUOTONE))
                .containsExactly(WordPressPriority.of(10, 0), WordPressPriority.of(10, 0), WordPressPriority.of(10, 1));
        // the beans carry those priorities
        assertThat(PipelineBeanOrder.priority(TypographyFilter.class)).isEqualTo(SupportOrder.TYPOGRAPHY);
        assertThat(PipelineBeanOrder.priority(InlineNoteMarkersFilter.class)).isEqualTo(SupportOrder.INLINE_NOTES);
        assertThat(PipelineBeanOrder.priority(StatesFilter.class)).isEqualTo(SupportOrder.STATES);
        assertThat(PipelineBeanOrder.priority(CustomCssDataFilter.class)).isEqualTo(SupportOrder.DATA_CUSTOM_CSS);
        // the wrapper registry: WordPress's apply order, highest position first
        List<String> registry = new ArrayList<>();
        boolean in = false;
        for (String line : WORDPRESS_DUMP.lines().toList()) {
            if (line.startsWith("== ")) {
                in = line.equals("== WP_Block_Supports registry order");
                continue;
            }
            if (in && line.contains("apply")) {
                registry.add(line.strip().substring(0, line.strip().indexOf(':')));
            }
        }
        List<String> byPosition = SupportOrder.WRAPPER_POSITIONS.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .map(Map.Entry::getKey)
                .toList();
        assertThat(byPosition).isEqualTo(registry);
    }

    /** A render on a fresh scope: the driver's {@code html}, {@code css}, {@code inline} and {@code duotone}. */
    static ObjectNode render(String theme, String markup) {
        return render(theme, SupportsPipelines.pipeline(theme), markup);
    }

    /** {@link #render(String, String)} through {@code pipeline}. */
    static ObjectNode render(String theme, Pipeline pipeline, String markup) {
        return ScopeAccess.run(() -> {
            RenderScope scope = ScopeAccess.current();
            SupportsPipelines.Page page = SupportsPipelines.page(theme, pipeline, markup);
            ObjectNode out = JSON.createObjectNode();
            out.put("html", page.html());
            out.put("css", page.css());
            ObjectNode inline = out.putObject("inline");
            page.inline().forEach(inline::put);
            out.set("duotone", DuotoneHarness.collected(scope));
            return out;
        });
    }

    private static ObjectNode recorded(JsonNode item) {
        ObjectNode out = JSON.createObjectNode();
        out.set("html", item.get("html"));
        out.set("css", item.get("css"));
        out.set("inline", item.get("inline"));
        out.set("duotone", item.get("duotone"));
        return out;
    }

    @ParameterizedTest(name = "recorded supports item {0}")
    @ValueSource(ints = {161, 162, 170})
    void classesStoreAndInlineStylesInFilterOrder(int g) {
        JsonNode item = ReaderItems.readerD(g);
        assertThat(item.path("theme").asText()).isEqualTo(THEME);
        assertThat(render(THEME, item.path("markup").asText()))
                .as("recorded supports item " + g + ": " + item.path("title").asText())
                .isEqualTo(recorded(item));
    }

    /**
     * A group with ten render-time supports and the theme's {@code is-style-section-1} variation: WordPress's class
     * order, store, custom CSS and instance stylesheet. The hashed {@code wp-settings-} and {@code wp-custom-css-}
     * classes cover the {@code className} with the instance class in it, as in WordPress.
     */
    @Test
    void manyRenderTimeSupportsOnOneGroup() {
        JsonNode item = ReaderItems.readerD(160);
        assertThat(item.path("html").asText())
                .endsWith("class=\"wp-block-group is-style-section-1 wp-settings-c02cc94b89f27bd452779a3af0e6cf72"
                        + " wp-elements-1 has-global-padding is-layout-constrained wp-block-group-is-layout-constrained"
                        + " has-background is-style-section-1--1 wp-block-hidden-tablet has-custom-css"
                        + " wp-custom-css-b7f9037b wp-states-d55333b9\"><p>a</p></div>");
        assertThat(render(THEME, item.path("markup").asText())).isEqualTo(recorded(item));
    }

    /**
     * The same group with the shipped {@link NoVariationCss} (an application without the global styles module, README
     * D33): the group lacks {@code is-style-section-1--1} and {@code block-style-variation-styles}, and as its
     * {@code className} keeps no instance class, the hashed {@code wp-settings-} and {@code wp-custom-css-} classes
     * are those WordPress gives the same block where the variation is not registered (php, theme {@code qwclassic}:
     * {@code wp-settings-0c0e10fb616b760ffa7f01ba5ea7d69c}, {@code wp-custom-css-8a2179e0}).
     */
    @Test
    void manyRenderTimeSupportsOnOneGroupWithoutVariationCss() {
        JsonNode item = ReaderItems.readerD(160);
        String html = item.path("html").asText();
        ObjectNode expected = recorded(item);
        expected.put(
                "html",
                html.replace(" is-style-section-1--1 ", " ")
                        .replace(
                                "wp-settings-c02cc94b89f27bd452779a3af0e6cf72",
                                "wp-settings-0c0e10fb616b760ffa7f01ba5ea7d69c")
                        .replace("wp-custom-css-b7f9037b", "wp-custom-css-8a2179e0"));
        ObjectNode inline = (ObjectNode) expected.get("inline");
        inline.remove("block-style-variation-styles");
        inline.put(
                "wp-block-custom-css",
                inline.path("wp-block-custom-css")
                        .asText()
                        .replace("wp-custom-css-b7f9037b", "wp-custom-css-8a2179e0"));
        Pipeline shipped = SupportsPipelines.pipeline(THEME, new NoVariationCss());
        assertThat(render(THEME, shipped, item.path("markup").asText())).isEqualTo(expected);
    }

    /** One php answer of {@code /supports-cases/first-tags.jsonl}. */
    record FirstTag(String theme, String name, String markup, ObjectNode expected) {

        @Override
        public String toString() {
            return theme + " " + name;
        }
    }

    static List<FirstTag> firstTags() {
        List<FirstTag> out = new ArrayList<>();
        try (InputStream in = FilterOrderTest.class.getResourceAsStream("/supports-cases/first-tags.jsonl")) {
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                JsonNode rec = JSON.readTree(line);
                out.add(new FirstTag(
                        rec.path("theme").asText(),
                        rec.path("name").asText(),
                        rec.path("markup").asText(),
                        recorded(rec)));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out;
    }

    static Stream<FirstTag> registeredFirstTags() {
        return firstTags().stream().filter(t -> !t.name().startsWith("qw/unreg|"));
    }

    static Stream<FirstTag> unregisteredFirstTags() {
        return firstTags().stream().filter(t -> t.name().startsWith("qw/unreg|"));
    }

    /**
     * Content that starts with text, a comment, a closer, an upper-case or unquoted tag, a void element, a
     * self-closing SVG, a boolean {@code class}, or holds no tag at all, under a block with every render-time support
     * at once (presets, elements, layout, position, aspect ratio, duotone, background, variation, visibility, custom
     * CSS, states): every support patches the same element WordPress patches, classes in filter order.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("registeredFirstTags")
    void everySupportPatchesTheSameFirstTag(FirstTag tag) {
        assertThat(render(tag.theme(), tag.markup())).isEqualTo(tag.expected());
    }

    /**
     * The same blocks under a type nobody registered: custom CSS still applies, the viewport
     * visibility, layout, elements and every other support do nothing (php answers on both themes).
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("unregisteredFirstTags")
    void unregisteredBlocksGetWhatWordPressGivesUnregistered(FirstTag tag) {
        assertThat(render(tag.theme(), tag.markup())).isEqualTo(tag.expected());
        assertThat(tag.expected().path("css").asText()).isEmpty();
        assertThat(tag.expected().path("inline").has("wp-block-custom-css")).isTrue();
    }

    @Test
    void anUnregisteredBlockIsNeverHiddenAndKeepsItsCustomCss() {
        // php (twentytwentyfive): blockVisibility false does not hide an unregistered block, the layout adds
        // nothing, its custom CSS applies
        ObjectNode expected = JSON.createObjectNode();
        expected.put("html", "<div class=\"has-custom-css wp-custom-css-ab8cfebc\">x</div>");
        expected.put("css", "");
        expected.putObject("inline").put("wp-block-custom-css", ":root :where(.wp-custom-css-ab8cfebc){color:red}");
        expected.putObject("duotone");
        assertThat(render(
                        THEME,
                        "<!-- wp:qw/unreg {\"metadata\":{\"blockVisibility\":false},\"style\":{\"css\":\"color:red\"},"
                                + "\"layout\":{\"type\":\"flex\"}} --><div>x</div><!-- /wp:qw/unreg -->"))
                .isEqualTo(expected);
    }
}
