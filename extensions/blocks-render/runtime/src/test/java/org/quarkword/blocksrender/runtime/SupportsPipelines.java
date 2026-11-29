package org.quarkword.blocksrender.runtime;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.blocksrender.ForBlock;
import org.quarkword.blocksrender.runtime.supports.DefaultFluidTypography;
import org.quarkword.blocksrender.runtime.supports.GroupInnerContainerFilter;
import org.quarkword.blocksrender.runtime.supports.ImageOuterContainerFilter;
import org.quarkword.blocksrender.runtime.supports.InlineNoteMarkersFilter;
import org.quarkword.blocksrender.runtime.supports.LayoutFilter;
import org.quarkword.blocksrender.runtime.supports.ThemeFixture;
import org.quarkword.blocksrender.runtime.supports.TypographyFilter;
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
        ThemeFixture fixture = ThemeFixture.load(theme);
        return List.of(
                // Task 3: render_block 10.0 and 10.1
                new TypographyFilter(new DefaultFluidTypography(fixture.globalSettings())),
                new InlineNoteMarkersFilter(),
                // Task 5: render_block 10.4, render_block_core/group 10.0, render_block_core/image 10.0
                new LayoutFilter(fixture.globalSettings(), fixture.themeSupports(), fixture.blockStyles()),
                new GroupInnerContainerFilter(fixture.globalSettings()),
                new ImageOuterContainerFilter(fixture.globalSettings()));
    }

    /** Task 5: what a reader item records, the rendered HTML and the {@code block-supports} store's CSS after it. */
    public record Rendered(String html, String css) {}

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
}
