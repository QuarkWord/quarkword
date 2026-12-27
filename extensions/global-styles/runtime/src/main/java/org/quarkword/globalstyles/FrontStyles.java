package org.quarkword.globalstyles;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;
import org.quarkword.lib.wpthemejson.BlockChunk;
import org.quarkword.lib.wpthemejson.CallerFacts;
import org.quarkword.lib.wpthemejson.GlobalStylesheet;
import org.quarkword.lib.wpthemejson.ThemeJson;

/**
 * The global styles a front-end page prints, for one site's resolved styles and one page address; immutable, text
 * only. Built once: the items WordPress's {@code wp_enqueue_global_styles()} leaves with every block item kept, the
 * block each block item belongs to, and the notices. A page then picks the items of the blocks whose styles it queued
 * ({@link #items}), without writing the stylesheet again.
 */
public final class FrontStyles {

    private static final String CORE_PREFIX = "core/";

    private static final String BLOCK_HANDLE_PREFIX = "wp-block-";

    /** The first item, then one item per block chunk; empty when WordPress registers no {@code global-styles}. */
    private final List<String> parts;

    /** The block name of each block item: {@code blockNames.get(i)} belongs to {@code parts.get(i + 1)}. */
    private final List<String> blockNames;

    private final List<String> warnings;

    private FrontStyles(List<String> parts, List<String> blockNames, List<String> warnings) {
        this.parts = List.copyOf(parts);
        this.blockNames = List.copyOf(blockNames);
        this.warnings = List.copyOf(warnings);
    }

    /**
     * Writes the front styles of {@code styles} for pages of {@code siteUrl} (the theme's file URIs resolved for that
     * address), as WordPress writes them without Customizer CSS and with no block item left out.
     *
     * @throws IllegalStateException when the library's block items and block chunks disagree in number, which they
     *     cannot by construction
     */
    public static FrontStyles of(ResolvedStyles styles, String siteUrl) {
        Objects.requireNonNull(styles, "styles");
        Objects.requireNonNull(siteUrl, "siteUrl");
        ThemeJson merged = styles.mergedWithThemeFileUris(siteUrl);
        CallerFacts facts = styles.callerFacts();
        GlobalStylesheet.Parts all = GlobalStylesheet.frontParts(merged, facts, "", false, handle -> true);
        if (all.parts().isEmpty()) {
            return new FrontStyles(List.of(), List.of(), all.warnings());
        }
        List<BlockChunk> chunks = GlobalStylesheet.blockChunks(merged, facts);
        if (all.parts().size() != chunks.size() + 1) {
            throw new IllegalStateException(
                    "the global styles hold " + all.parts().size() + " items for " + chunks.size()
                            + " block chunks; one more item than chunks was expected");
        }
        List<String> names = new ArrayList<>(chunks.size());
        chunks.forEach(chunk -> names.add(chunk.blockName()));
        return new FrontStyles(all.parts(), names, all.warnings());
    }

    /**
     * The items of {@code global-styles} for a page whose style queue holds what {@code queued} accepts, block assets
     * loading on demand: the first item, then each block item of a non-core block, or of a core block whose style
     * handle ({@code wp-block-<name>}) {@code queued} accepts; empty when WordPress registers no {@code global-styles}.
     */
    public List<String> items(Predicate<String> queued) {
        Objects.requireNonNull(queued, "queued");
        if (parts.isEmpty()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        out.add(parts.get(0));
        for (int i = 0; i < blockNames.size(); i++) {
            String name = blockNames.get(i);
            if (!name.startsWith(CORE_PREFIX)
                    || queued.test(BLOCK_HANDLE_PREFIX + name.substring(CORE_PREFIX.length()))) {
                out.add(parts.get(i + 1));
            }
        }
        return List.copyOf(out);
    }

    /** Every item, no block item left out (block assets not loading on demand). */
    public List<String> allItems() {
        return parts;
    }

    /** The notices WordPress raises while writing the items, in order. */
    public List<String> warnings() {
        return warnings;
    }

    /** The characters the front styles hold: their items, block names and notices. */
    long characters() {
        long characters = 0;
        for (List<String> texts : List.of(parts, blockNames, warnings)) {
            for (String text : texts) {
                characters += text.length();
            }
        }
        return characters;
    }
}
