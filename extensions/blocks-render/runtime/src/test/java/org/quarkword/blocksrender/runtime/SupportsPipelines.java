package org.quarkword.blocksrender.runtime;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.quarkword.blocksrender.runtime.supports.DefaultFluidTypography;
import org.quarkword.blocksrender.runtime.supports.InlineNoteMarkersFilter;
import org.quarkword.blocksrender.runtime.supports.ThemeFixture;
import org.quarkword.blocksrender.runtime.supports.TypographyFilter;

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
                theme, t -> new Pipeline(RenderFunctions.supportsTypes(), TestBlocks.filters(List.of(), filters(t))));
    }

    /** {@code do_blocks(markup)} on a fresh scope with the theme's filters. */
    public static String doBlocks(String theme, String markup) {
        return ScopeAccess.run(() -> pipeline(theme).doBlocks(markup, TestBlocks.Context.NONE));
    }

    /** The support filters on the theme's settings, in the order WordPress runs them (the {@code SupportOrder}). */
    static List<Object> filters(String theme) {
        ThemeFixture fixture = ThemeFixture.load(theme);
        return List.of(
                // Task 3: render_block 10.0 and 10.1
                new TypographyFilter(new DefaultFluidTypography(fixture.globalSettings())),
                new InlineNoteMarkersFilter());
    }
}
