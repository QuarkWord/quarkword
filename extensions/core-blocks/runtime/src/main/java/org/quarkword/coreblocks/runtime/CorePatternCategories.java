package org.quarkword.coreblocks.runtime;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Optional;
import org.quarkword.blocks.BlockPatternCategory;
import org.quarkword.blocks.BlockPatternCategoryProvider;

/**
 * WordPress's core pattern categories from the core data ({@link ClasspathCoreAssetData#corePatternCategories()}),
 * with WordPress's labels and descriptions. Of order 1, so each replaces, where it stands, the category of the same
 * name the blocks module registers first with a description of QuarkWord's own; a category the data adds comes after
 * them. Registered whatever the theme supports, as WordPress registers its core categories. Without the data it
 * registers nothing, and the blocks module's categories stay.
 */
@ApplicationScoped
public class CorePatternCategories implements BlockPatternCategoryProvider {

    /** Right after the blocks module's core categories (order 0). */
    public static final int ORDER = 1;

    private final List<BlockPatternCategory> categories;

    @Inject
    public CorePatternCategories(ClasspathCoreAssetData data) {
        this.categories = data.corePatternCategories().stream()
                .map(category -> new BlockPatternCategory(
                        category.name(), Optional.of(category.label()), Optional.of(category.description())))
                .toList();
    }

    @Override
    public List<BlockPatternCategory> categories() {
        return categories;
    }

    @Override
    public int order() {
        return ORDER;
    }
}
