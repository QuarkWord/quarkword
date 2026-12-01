package org.quarkword.blocksrender.runtime;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.blocksrender.ForBlock;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.blocksrender.runtime.supports.AspectRatioFilter;
import org.quarkword.blocksrender.runtime.supports.BackgroundFilter;
import org.quarkword.blocksrender.runtime.supports.CustomCssClassFilter;
import org.quarkword.blocksrender.runtime.supports.CustomCssDataFilter;
import org.quarkword.blocksrender.runtime.supports.DefaultFluidTypography;
import org.quarkword.blocksrender.runtime.supports.DuotoneFilter;
import org.quarkword.blocksrender.runtime.supports.DuotoneImageFilter;
import org.quarkword.blocksrender.runtime.supports.ElementsClassFilter;
import org.quarkword.blocksrender.runtime.supports.ElementsDataFilter;
import org.quarkword.blocksrender.runtime.supports.GroupInnerContainerFilter;
import org.quarkword.blocksrender.runtime.supports.ImageOuterContainerFilter;
import org.quarkword.blocksrender.runtime.supports.InlineNoteMarkersFilter;
import org.quarkword.blocksrender.runtime.supports.LayoutFilter;
import org.quarkword.blocksrender.runtime.supports.NoVariationCss;
import org.quarkword.blocksrender.runtime.supports.ParentLayoutDataFilter;
import org.quarkword.blocksrender.runtime.supports.PositionFilter;
import org.quarkword.blocksrender.runtime.supports.PresetsClassFilter;
import org.quarkword.blocksrender.runtime.supports.PresetsPreRender;
import org.quarkword.blocksrender.runtime.supports.StatesFilter;
import org.quarkword.blocksrender.runtime.supports.ThemeFixture;
import org.quarkword.blocksrender.runtime.supports.TypographyFilter;
import org.quarkword.blocksrender.runtime.supports.VariationClassFilter;
import org.quarkword.blocksrender.runtime.supports.VariationDataFilter;
import org.quarkword.blocksrender.runtime.supports.VisibilityFilter;
import org.quarkword.blocksrender.supports.BlockStyleVariationCss;
import org.quarkword.lib.wpstyleengine.StyleEngine;
import org.quarkword.lib.wpstyleengine.StylesheetOptions;

/**
 * The block pipeline of the block-supports tests, one per theme fixture: the supports parity types
 * ({@link RenderFunctions#supportsTypes}) and the support filter beans built on the theme's dumped settings, in
 * {@code SupportOrder}. Each block-supports task appends its filters to {@link #filters}; the parity harness and the
 * supports unit tests render through {@link #doBlocks}.
 */
public final class SupportsPipelines {

    private static final Map<String, Pipeline> PIPELINES = new ConcurrentHashMap<>();

    private SupportsPipelines() {}

    /** The pipeline for {@code theme} (a {@link ThemeFixture} name). */
    public static Pipeline pipeline(String theme) {
        return PIPELINES.computeIfAbsent(
                theme, t -> new Pipeline(RenderFunctions.supportsTypes(), filterSet(filters(t))));
    }

    /**
     * Task 8: a pipeline for {@code theme} whose variation filter asks {@code variationCss} for the instance
     * stylesheets (the shared pipelines ask the shipped {@code NoVariationCss}); not cached.
     */
    public static Pipeline pipeline(String theme, BlockStyleVariationCss variationCss) {
        return new Pipeline(RenderFunctions.supportsTypes(), filterSet(filters(theme, variationCss)));
    }

    /**
     * Task 5: the harness filter set with the support filters; a filter with {@code @ForBlock} is
     * {@code render_block_<name>} for the names it lists, after the harness's own filters for that name.
     */
    static Pipeline.FilterSet filterSet(List<Object> filters) {
        List<Object> plain = new ArrayList<>();
        Map<String, List<BlockOutputFilter>> named = new LinkedHashMap<>();
        for (Object filter : filters) {
            ForBlock forBlock = filter.getClass().getAnnotation(ForBlock.class);
            if (forBlock != null && filter instanceof BlockOutputFilter output) {
                for (String name : forBlock.value()) {
                    named.computeIfAbsent(name, k -> new ArrayList<>()).add(output);
                }
            } else {
                plain.add(filter);
            }
        }
        Pipeline.FilterSet base = TestBlocks.filters(List.of(), plain);
        Map<String, List<BlockOutputFilter>> all = new LinkedHashMap<>(base.named());
        named.forEach((name, list) -> all.merge(name, list, (a, b) -> {
            List<BlockOutputFilter> joined = new ArrayList<>(a);
            joined.addAll(b);
            return joined;
        }));
        return new Pipeline.FilterSet(base.preRender(), base.data(), base.context(), base.output(), all);
    }

    /**
     * {@code do_blocks(markup)} on a fresh scope with the theme's filters, the probe renderers on the theme's wrapper
     * (Task 4: {@link SupportsHarness#inTheme}).
     */
    public static String doBlocks(String theme, String markup) {
        return SupportsHarness.inTheme(
                theme, () -> ScopeAccess.run(() -> pipeline(theme).doBlocks(markup, TestBlocks.Context.NONE)));
    }

    /** The support filters on the theme's settings, in the order WordPress runs them (the {@code SupportOrder}). */
    static List<Object> filters(String theme) {
        return filters(theme, new NoVariationCss());
    }

    /** {@link #filters(String)} with {@code variationCss} behind the variation filter (Task 8). */
    static List<Object> filters(String theme, BlockStyleVariationCss variationCss) {
        ThemeFixture fixture = ThemeFixture.load(theme);
        BlockTypes types = RenderFunctions.supportsTypes();
        return List.of(
                // Task 3: render_block 10.0 and 10.1
                new TypographyFilter(new DefaultFluidTypography(fixture.globalSettings())),
                new InlineNoteMarkersFilter(),
                // Task 10: render_block 10.2
                new PresetsClassFilter(),
                // Task 8: render_block 10.3
                new ElementsClassFilter(),
                // Task 5: render_block 10.4, render_block_core/group 10.0, render_block_core/image 10.0
                new LayoutFilter(fixture.globalSettings(), fixture.themeSupports(), fixture.blockStyles()),
                new GroupInnerContainerFilter(fixture.globalSettings()),
                new ImageOuterContainerFilter(fixture.globalSettings()),
                // Task 7: render_block 10.5, 10.6 and 10.8
                new PositionFilter(fixture.globalSettings()),
                new AspectRatioFilter(),
                // Task 9: render_block 10.7 and render_block_core/image 10.1
                new DuotoneFilter(fixture.globalSettings()),
                new DuotoneImageFilter(fixture.globalSettings()),
                new BackgroundFilter(),
                // Task 8: render_block 10.9 and 10.11, render_block_data 10.4
                new VariationClassFilter(),
                // Task 10: render_block 10.10
                new VisibilityFilter(fixture.globalSettings()),
                new CustomCssClassFilter(),
                // Task 11: render_block 10.12
                new StatesFilter(fixture.globalSettings()),
                new ElementsDataFilter(types::find),
                // Task 6: render_block_data 10.5
                new ParentLayoutDataFilter(),
                // Task 8: render_block_data 10.6 and 10.7
                new VariationDataFilter(fixture.globalSettings(), variationCss),
                new CustomCssDataFilter(types::find),
                // Task 10: pre_render_block 10.0
                new PresetsPreRender(types::find, new DefaultFluidTypography(fixture.globalSettings())));
    }

    /** Task 5: what a reader item records, the rendered HTML and the {@code block-supports} store's CSS after it. */
    public record Rendered(String html, String css) {}

    /**
     * Task 8: a render with the inline CSS of the two style handles the render-time supports write to (each handle's
     * entries joined by a line feed, as the parity driver reports them; handles without CSS are absent).
     */
    public record Page(String html, String css, Map<String, String> inline) {}

    /** Task 8: {@link #render} through {@code pipeline}, with the scope's inline styles. */
    public static Page page(String theme, Pipeline pipeline, String markup) {
        return ScopeAccess.run(() -> {
            String html = SupportsHarness.inTheme(theme, () -> pipeline.doBlocks(markup, TestBlocks.Context.NONE));
            String css = StyleEngine.stylesheetFromContext(
                    ScopeAccess.current().styleStores(),
                    "block-supports",
                    StylesheetOptions.defaults().withPrettify(false));
            return new Page(html, css, inlineStyles(ScopeAccess.currentImpl()));
        });
    }

    /** Task 8: {@link #page(String, Pipeline, String)} through the theme's shared pipeline. */
    public static Page page(String theme, String markup) {
        return page(theme, pipeline(theme), markup);
    }

    /** Task 8: the inline CSS of {@code block-style-variation-styles} and {@code wp-block-custom-css}, as the driver reports it. */
    static Map<String, String> inlineStyles(RequestRenderScope scope) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String handle : List.of("block-style-variation-styles", "wp-block-custom-css")) {
            List<String> css = scope.assets().inlineStyles(handle);
            if (!css.isEmpty()) {
                out.put(handle, String.join("\n", css));
            }
        }
        return out;
    }

    /** Task 5: {@link #doBlocks} on a fresh scope, with the CSS that scope's {@code block-supports} store holds after. */
    public static Rendered render(String theme, String markup) {
        return ScopeAccess.run(() -> {
            String html = doBlocks(theme, markup);
            String css = StyleEngine.stylesheetFromContext(
                    ScopeAccess.current().styleStores(),
                    "block-supports",
                    StylesheetOptions.defaults().withPrettify(false));
            return new Rendered(html, css);
        });
    }

    /**
     * Task 10: a render with the stored {@code block-supports} CSS and the bare support style tags it added
     * ({@code AssetCollector.printSupportStyles}).
     */
    public record Styled(String html, String css, String supportStyles) {}

    /** Task 10: {@link #render} on a fresh scope with the printed support style tags. */
    public static Styled styled(String theme, String markup) {
        return ScopeAccess.run(() -> {
            String html = doBlocks(theme, markup);
            String css = StyleEngine.stylesheetFromContext(
                    ScopeAccess.current().styleStores(),
                    "block-supports",
                    StylesheetOptions.defaults().withPrettify(false));
            return new Styled(html, css, ScopeAccess.current().assets().printSupportStyles());
        });
    }

    /**
     * Task 10: a render through a pipeline whose only support filter is the visibility filter on {@code settings}, on
     * a fresh scope, with the stored {@code block-supports} CSS.
     */
    public static Rendered renderVisibility(GlobalSettings settings, String markup) {
        Pipeline pipeline =
                new Pipeline(RenderFunctions.supportsTypes(), filterSet(List.of(new VisibilityFilter(settings))));
        return ScopeAccess.run(() -> {
            String html = pipeline.doBlocks(markup, TestBlocks.Context.NONE);
            String css = StyleEngine.stylesheetFromContext(
                    ScopeAccess.current().styleStores(),
                    "block-supports",
                    StylesheetOptions.defaults().withPrettify(false));
            return new Rendered(html, css);
        });
    }

    /**
     * Task 11: a render through a pipeline whose only support filter is the states filter on {@code settings}, on a
     * fresh scope, with the stored {@code block-supports} CSS.
     */
    public static Rendered renderStates(GlobalSettings settings, String markup) {
        Pipeline pipeline =
                new Pipeline(RenderFunctions.supportsTypes(), filterSet(List.of(new StatesFilter(settings))));
        return ScopeAccess.run(() -> {
            String html = pipeline.doBlocks(markup, TestBlocks.Context.NONE);
            String css = StyleEngine.stylesheetFromContext(
                    ScopeAccess.current().styleStores(),
                    "block-supports",
                    StylesheetOptions.defaults().withPrettify(false));
            return new Rendered(html, css);
        });
    }
}
