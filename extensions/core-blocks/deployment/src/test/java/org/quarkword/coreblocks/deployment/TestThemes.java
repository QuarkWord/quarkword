package org.quarkword.coreblocks.deployment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Optional;
import org.quarkword.core.runtime.SyntheticThemeConfig;
import org.quarkword.core.runtime.SyntheticThemes;
import org.quarkword.core.theme.ActiveTheme;
import org.quarkword.core.theme.ThemeInfo;
import org.quarkword.core.theme.ThemeSupportSet;
import org.quarkword.core.theme.Themes;

/**
 * The installed themes of a test application whose active theme a test sets: its supports, its stylesheet and whether
 * it is a block theme. Until a test sets one (and again after {@link #reset()}), the active theme is the synthetic
 * theme of the application's configuration, as without this bean. A test application that wants it adds the class.
 * A test may also have the theme declare the stylesheet it is compatible with, which the configured theme never
 * declares.
 */
@Alternative
@Priority(1)
@ApplicationScoped
public class TestThemes implements Themes {

    /** The HTML5 markup the harness's classic theme declares, which the core blocks test applications declare too. */
    public static final String HARNESS_HTML5 = "comment-form,comment-list,search-form,gallery,caption,style,script";

    /** What a test set; null for the configured theme. */
    private static volatile Chosen current;

    private final SyntheticThemes configured;

    @Inject
    public TestThemes(SyntheticThemeConfig config) {
        this.configured = new SyntheticThemes(config);
    }

    /** Makes the active theme one with these supports, this stylesheet (its own template) and this kind. */
    public static void set(ThemeSupportSet supports, String stylesheet, boolean blockTheme) {
        current = new Chosen(supports, stylesheet, blockTheme, Optional.empty());
    }

    /**
     * Makes the active theme one with these supports, this stylesheet (its own template) and this kind, declaring
     * itself compatible with the stylesheet {@code compatibleWith}.
     */
    public static void set(ThemeSupportSet supports, String stylesheet, boolean blockTheme, String compatibleWith) {
        current = new Chosen(supports, stylesheet, blockTheme, Optional.of(compatibleWith));
    }

    /** The configured theme again; each test that sets a theme calls it when it ends. */
    public static void reset() {
        current = null;
    }

    /**
     * A builder holding what the harness's classic theme declares: the two features every theme has and its HTML5
     * markup kinds, followed by {@code more} (further kinds, such as {@code search-element}).
     */
    public static ThemeSupportSet.Builder harness(String... more) {
        ArrayNode html5 = JsonNodeFactory.instance.arrayNode();
        for (String kind : HARNESS_HTML5.split(",")) {
            html5.add(kind);
        }
        for (String kind : more) {
            html5.add(kind);
        }
        return ThemeSupportSet.builder().base().add("html5", List.<JsonNode>of(html5));
    }

    @Override
    public List<ThemeInfo> installed() {
        return List.of(active().theme());
    }

    @Override
    public Optional<ThemeInfo> find(String stylesheet) {
        ThemeInfo theme = active().theme();
        return theme.stylesheet().equals(stylesheet) ? Optional.of(theme) : Optional.empty();
    }

    @Override
    public ActiveTheme active() {
        ActiveTheme base = configured.active();
        Chosen set = current;
        if (set == null) {
            return base;
        }
        ThemeInfo theme = base.theme();
        ThemeInfo replaced = new ThemeInfo(
                set.stylesheet(),
                set.stylesheet(),
                theme.headers(),
                theme.display(),
                theme.tags(),
                set.blockTheme(),
                false,
                Optional.empty(),
                set.compatibleWith());
        return new ActiveTheme(replaced, Optional.empty(), set.supports(), base.contentWidth());
    }

    private record Chosen(
            ThemeSupportSet supports, String stylesheet, boolean blockTheme, Optional<String> compatibleWith) {}
}
