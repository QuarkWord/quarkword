package org.quarkword.theme.runtime.patterns;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.quarkword.blocks.BlockPatternCategory;
import org.quarkword.theme.ActiveThemeView;
import org.quarkword.theme.InstalledTheme;
import org.quarkword.theme.ThemeDeclaration;

/**
 * The pattern categories an active theme registers: the {@code patternCategories} of the theme's
 * {@code quarkword-theme.json}, then its parent's, as WordPress runs a child theme's {@code functions.php} before its
 * parent's. A name both declare is the parent's, in the child's place (the registry replaces in place).
 */
public final class ThemePatternCategories {

    private ThemePatternCategories() {}

    /** The categories of {@code view}'s theme, then of its parent. */
    public static List<BlockPatternCategory> of(ActiveThemeView view) {
        List<BlockPatternCategory> categories = new ArrayList<>();
        for (InstalledTheme theme : view.chain()) {
            for (ThemeDeclaration.PatternCategory category : theme.declaration().patternCategories()) {
                categories.add(new BlockPatternCategory(
                        category.name(), Optional.of(category.label()), category.description()));
            }
        }
        return List.copyOf(categories);
    }
}
