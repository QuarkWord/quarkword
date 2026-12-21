package org.quarkword.theme.runtime;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.quarkword.core.theme.ThemeSupportSet;
import org.quarkword.theme.ThemeDeclaration;
import org.quarkword.theme.ThemeDeclaration.SupportCall;

/**
 * A theme's supports as WordPress has them once the theme has loaded, made from the declarations of the theme and its
 * parent in WordPress's order:
 * <ol>
 *   <li>the two features every theme has ({@code core-block-patterns}, {@code widgets-block-editor});
 *   <li>for a block theme, WordPress's block-theme defaults and {@code block-templates}; for any other theme with a
 *       {@code theme.json} (its own or its parent's), {@code block-templates} alone;
 *   <li>the theme's {@code supports} calls, then one {@code editor-style} per editor style sheet;
 *   <li>the same for the parent (WordPress loads both {@code functions.php} files, the child's first);
 *   <li>the {@code removeSupports} of the theme, then of the parent, after every call, as a child theme's
 *       {@code remove_theme_support} at a later {@code after_setup_theme} priority.
 * </ol>
 * Never throws: a declaration is checked by {@link DeclarationReader} before it gets here, and a call that WordPress
 * would fail on is left out with a notice.
 */
public final class DeclaredSupports {

    private static final Set<String> UNREMOVABLE = Set.of("editor-style", "widgets", "menus");

    /**
     * What WordPress notices about one call of a declaration.
     *
     * @param stylesheet the declaring theme
     * @param pointer the JSON pointer of the call in its {@code quarkword-theme.json}
     * @param message what WordPress says, or why the call does nothing
     */
    public record Notice(String stylesheet, String pointer, String message) {}

    /**
     * The supports and the notices of the calls.
     *
     * @param supports the theme's supports
     * @param notices WordPress's {@code _doing_it_wrong} notices and the removals that do nothing, in call order
     */
    public record Outcome(ThemeSupportSet supports, List<Notice> notices) {}

    private DeclaredSupports() {}

    /**
     * The theme's supports.
     *
     * @param theme the theme
     * @param parent its parent theme, if it has one
     * @param own the theme's declaration
     * @param parentDeclaration the parent's declaration (ignored without a parent)
     * @param hasThemeJson whether the theme or its parent has a {@code theme.json}
     */
    public static ThemeSupportSet of(
            RecordedTheme theme,
            Optional<RecordedTheme> parent,
            ThemeDeclaration own,
            ThemeDeclaration parentDeclaration,
            boolean hasThemeJson) {
        return apply(theme, parent, own, parentDeclaration, hasThemeJson).supports();
    }

    /** As {@link #of}, with the notices of the calls. */
    public static Outcome apply(
            RecordedTheme theme,
            Optional<RecordedTheme> parent,
            ThemeDeclaration own,
            ThemeDeclaration parentDeclaration,
            boolean hasThemeJson) {
        ThemeSupportSet.Builder builder = ThemeSupportSet.builder().base();
        if (theme.blockTheme()) {
            builder.blockThemeDefaults(true);
        } else if (hasThemeJson) {
            builder.add("block-templates", List.of());
        }
        List<Notice> notices = new ArrayList<>();
        List<Declared> declared = new ArrayList<>();
        declared.add(new Declared(theme.stylesheet(), own == null ? ThemeDeclaration.NONE : own));
        if (parent != null && parent.isPresent() && parentDeclaration != null) {
            declared.add(new Declared(parent.get().stylesheet(), parentDeclaration));
        }
        for (Declared each : declared) {
            List<SupportCall> calls = each.declaration().supports();
            for (int i = 0; i < calls.size(); i++) {
                call(builder, each.stylesheet(), "/supports/" + i, calls.get(i), notices);
            }
            List<String> editorStyles = each.declaration().editorStyles();
            for (int i = 0; i < editorStyles.size(); i++) {
                call(
                        builder,
                        each.stylesheet(),
                        "/editorStyles/" + i,
                        new SupportCall("editor-style", List.of()),
                        notices);
            }
        }
        for (Declared each : declared) {
            List<String> removals = each.declaration().removeSupports();
            for (int i = 0; i < removals.size(); i++) {
                String feature = removals.get(i);
                if (!builder.remove(feature)) {
                    notices.add(new Notice(
                            each.stylesheet(),
                            "/removeSupports/" + i,
                            UNREMOVABLE.contains(feature)
                                    ? "remove_theme_support( '" + feature + "' ) does nothing: WordPress never"
                                            + " removes editor-style, widgets or menus"
                                    : "remove_theme_support( '" + feature + "' ) does nothing: the theme does not"
                                            + " support it"));
                }
            }
        }
        return new Outcome(builder.build(), List.copyOf(notices));
    }

    private static void call(
            ThemeSupportSet.Builder builder,
            String stylesheet,
            String pointer,
            SupportCall call,
            List<Notice> notices) {
        int before = builder.notices().size();
        try {
            builder.add(call.feature(), call.args());
        } catch (IllegalArgumentException e) {
            notices.add(new Notice(stylesheet, pointer, "left out: " + e.getMessage()));
            return;
        }
        List<String> all = builder.notices();
        for (int i = before; i < all.size(); i++) {
            notices.add(new Notice(stylesheet, pointer, all.get(i)));
        }
    }

    private record Declared(String stylesheet, ThemeDeclaration declaration) {}
}
