package org.quarkword.blocksrender.runtime;

import java.util.ArrayList;
import java.util.Collection;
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
 * {@code SupportOrder}. Each block support appends its filters to {@link #filters}; the parity harness and the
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

    private static final Map<String, Pipeline> WITH_TEST_FILTERS = new ConcurrentHashMap<>();

    /**
     * The pipeline for {@code theme} with the php harness's test filters {@code testFilters} added after the support
     * filters ({@link TestBlocks#filters}), as the driver adds them for one case.
     */
    public static Pipeline pipeline(String theme, Collection<String> testFilters) {
        if (testFilters.isEmpty()) {
            return pipeline(theme);
        }
        List<String> names = List.copyOf(testFilters);
        return WITH_TEST_FILTERS.computeIfAbsent(
                theme + "|" + String.join(",", names),
                k -> new Pipeline(RenderFunctions.supportsTypes(), filterSet(filters(theme), names)));
    }

    /**
     * A pipeline for {@code theme} whose variation filter asks {@code variationCss} for the instance
     * stylesheets (the shared pipelines ask {@link LibraryVariationCss}); not cached.
     */
    public static Pipeline pipeline(String theme, BlockStyleVariationCss variationCss) {
        return new Pipeline(RenderFunctions.supportsTypes(), filterSet(filters(theme, variationCss)));
    }

    /**
     * The harness filter set with the support filters; a filter with {@code @ForBlock} is
     * {@code render_block_<name>} for the names it lists, after the harness's own filters for that name.
     */
    static Pipeline.FilterSet filterSet(List<Object> filters) {
        return filterSet(filters, List.of());
    }

    /** {@link #filterSet(List)} with the harness's named test filters after the support filters. */
    static Pipeline.FilterSet filterSet(List<Object> filters, Collection<String> testFilters) {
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
        Pipeline.FilterSet base = TestBlocks.filters(testFilters, plain);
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
     * ({@link SupportsHarness#inTheme}).
     */
    public static String doBlocks(String theme, String markup) {
        return SupportsHarness.inTheme(
                theme, () -> ScopeAccess.run(() -> pipeline(theme).doBlocks(markup, TestBlocks.Context.NONE)));
    }

    /**
     * The support filters on the theme's settings, in the order WordPress runs them (the {@code SupportOrder}), the
     * instance stylesheets of block style variations written by the theme.json library ({@link LibraryVariationCss}).
     */
    static List<Object> filters(String theme) {
        return filters(theme, LibraryVariationCss.of(theme));
    }

    /** {@link #filters(String)} with {@code variationCss} behind the variation filter. */
    static List<Object> filters(String theme, BlockStyleVariationCss variationCss) {
        ThemeFixture fixture = ThemeFixture.load(theme);
        BlockTypes types = RenderFunctions.supportsTypes();
        return List.of(
                // render_block 10.0 and 10.1
                new TypographyFilter(new DefaultFluidTypography(fixture.globalSettings())),
                new InlineNoteMarkersFilter(),
                // render_block 10.2
                new PresetsClassFilter(),
                // render_block 10.3
                new ElementsClassFilter(),
                // render_block 10.4, render_block_core/group 10.0, render_block_core/image 10.0
                new LayoutFilter(fixture.globalSettings(), fixture.themeSupports(), fixture.blockStyles()),
                new GroupInnerContainerFilter(fixture.globalSettings()),
                new ImageOuterContainerFilter(fixture.globalSettings()),
                // render_block 10.5, 10.6 and 10.8
                new PositionFilter(fixture.globalSettings()),
                new AspectRatioFilter(),
                // render_block 10.7 and render_block_core/image 10.1
                new DuotoneFilter(fixture.globalSettings()),
                new DuotoneImageFilter(fixture.globalSettings()),
                new BackgroundFilter(),
                // render_block 10.9 and 10.11, render_block_data 10.4
                new VariationClassFilter(),
                // render_block 10.10
                new VisibilityFilter(fixture.globalSettings()),
                new CustomCssClassFilter(),
                // render_block 10.12
                new StatesFilter(fixture.globalSettings()),
                new ElementsDataFilter(types::find),
                // render_block_data 10.5
                new ParentLayoutDataFilter(),
                // render_block_data 10.6 and 10.7
                new VariationDataFilter(fixture.globalSettings(), variationCss),
                new CustomCssDataFilter(types::find),
                // pre_render_block 10.0
                new PresetsPreRender(types::find, new DefaultFluidTypography(fixture.globalSettings())));
    }

    /** What a recorded item holds, the rendered HTML and the {@code block-supports} store's CSS after it. */
    public record Rendered(String html, String css) {}

    /**
     * A render with the inline CSS of the two style handles the render-time supports write to (each handle's
     * entries joined by a line feed, as the parity driver reports them; handles without CSS are absent).
     */
    public record Page(String html, String css, Map<String, String> inline) {}

    /** {@link #render} through {@code pipeline}, with the scope's inline styles. */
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

    /** {@link #page(String, Pipeline, String)} through the theme's shared pipeline. */
    public static Page page(String theme, String markup) {
        return page(theme, pipeline(theme), markup);
    }

    /** The inline CSS of {@code block-style-variation-styles} and {@code wp-block-custom-css}, as the driver reports it. */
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

    /** {@link #doBlocks} on a fresh scope, with the CSS that scope's {@code block-supports} store holds after. */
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
     * A render with the stored {@code block-supports} CSS and the bare support style tags it added
     * ({@code AssetCollector.printSupportStyles}).
     */
    public record Styled(String html, String css, String supportStyles) {}

    /** {@link #render} on a fresh scope with the printed support style tags. */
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
     * A render through a pipeline whose only support filter is the visibility filter on {@code settings}, on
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
     * A render through a pipeline whose only support filter is the states filter on {@code settings}, on a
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
