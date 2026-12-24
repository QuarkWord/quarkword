package org.quarkword.coreblocks.runtime;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import org.quarkword.blocks.BlockPattern;
import org.quarkword.blocks.BlockPatternCategory;
import org.quarkword.blocks.SitePatternSource;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.ThemeSupports;

/**
 * WordPress's core block patterns from the core data ({@link ClasspathCoreAssetData#corePatterns()}), registered first
 * for every site whose active theme supports {@code core-block-patterns} (every theme does unless it removes the
 * support), as {@code core/<name>} with the {@code source} {@code core}; none for another site, and none without the
 * data. Each pattern's markup is made when it is read: the file's markup after the block-hooks pass WordPress's pattern
 * registry runs when it reads a pattern ({@link BlockRenders#applyBlockHooksToPattern}). The categories are
 * {@link CorePatternCategories}'. The support is read on every call; the patterns are built once.
 */
@ApplicationScoped
public class CorePatternSource implements SitePatternSource {

    /** Before a theme's patterns, as WordPress registers its core patterns first. */
    public static final int ORDER = 0;

    /** The theme support that turns the core patterns on. */
    static final String SUPPORT = "core-block-patterns";

    private final ThemeSupports theme;
    private final List<BlockPattern> patterns;

    @Inject
    public CorePatternSource(ClasspathCoreAssetData data, ThemeSupports theme, BlockRenders renders) {
        this.theme = theme;
        this.patterns = data.corePatterns().stream()
                .map(pattern -> pattern(pattern, renders))
                .toList();
    }

    private static BlockPattern pattern(ClasspathCoreAssetData.CorePattern pattern, BlockRenders renders) {
        String content = pattern.content();
        BlockPattern.Builder builder = BlockPattern.builder(
                        pattern.name(), pattern.title(), () -> renders.applyBlockHooksToPattern(content))
                .source("core");
        pattern.description().ifPresent(builder::description);
        pattern.categories().ifPresent(builder::categories);
        pattern.keywords().ifPresent(builder::keywords);
        pattern.blockTypes().ifPresent(builder::blockTypes);
        return builder.build();
    }

    @Override
    public List<BlockPattern> patterns() {
        return patterns.isEmpty() || !theme.has(SUPPORT) ? List.of() : patterns;
    }

    @Override
    public List<BlockPatternCategory> categories() {
        return List.of();
    }

    @Override
    public int order() {
        return ORDER;
    }
}
