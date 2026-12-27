package org.quarkword.theme.runtime;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.quarkword.core.theme.ThemeUrls;
import org.quarkword.globalstyles.ThemeSourceFiles;
import org.quarkword.globalstyles.ThemeSourceSet;
import org.quarkword.lib.wpthemejson.VariationFile;
import org.quarkword.theme.ActiveThemeView;
import org.quarkword.theme.InstalledTheme;
import org.quarkword.theme.ThemeDeclaration;
import org.quarkword.theme.ThemeFile;
import org.quarkword.theme.ThemeRegistry;

/**
 * The installed themes as the global styles resolver reads them: each theme's {@code style.css} values and supports,
 * its {@code theme.json} and its parent's, the style variation files under {@code styles/} of both, and the block
 * styles both declare. The active theme is the current site's ({@link ThemeRegistry#active()}), so it is always an
 * installed theme: a {@code stylesheet} option naming no installed theme gives the default theme.
 */
@ApplicationScoped
public class RegistryThemeSourceFiles implements ThemeSourceFiles {

    private static final String STYLES = "styles";

    private final ThemeRegistry registry;

    @Inject
    public RegistryThemeSourceFiles(ThemeRegistry registry) {
        this.registry = Objects.requireNonNull(registry, "registry");
    }

    @Override
    public String activeStylesheet() {
        return registry.active().theme().stylesheet();
    }

    @Override
    public Map<String, Optional<String>> installed() {
        Map<String, Optional<String>> installed = new LinkedHashMap<>();
        for (InstalledTheme theme : registry.all()) {
            installed.putIfAbsent(theme.stylesheet(), theme.info().compatibleWith());
        }
        return Collections.unmodifiableMap(installed);
    }

    @Override
    public Optional<ThemeSourceSet> read(String stylesheet) {
        Objects.requireNonNull(stylesheet, "stylesheet");
        return registry.view(stylesheet).map(RegistryThemeSourceFiles::sources);
    }

    @Override
    public String themeFileUri(String stylesheet, String siteUrl, String path) {
        Objects.requireNonNull(stylesheet, "stylesheet");
        Objects.requireNonNull(siteUrl, "siteUrl");
        Objects.requireNonNull(path, "path");
        return registry.view(stylesheet)
                .map(view -> view.fileUri(siteUrl, path))
                .orElseGet(() -> ThemeUrls.file(ThemeUrls.directory(siteUrl, stylesheet), path));
    }

    private static ThemeSourceSet sources(ActiveThemeView view) {
        InstalledTheme theme = view.theme();
        Optional<InstalledTheme> parent = view.parent();
        Optional<String> own = themeJson(theme);
        Optional<String> inherited = parent.flatMap(RegistryThemeSourceFiles::themeJson);
        return new ThemeSourceSet(
                theme.stylesheet(),
                theme.template(),
                theme.info().blockTheme(),
                theme.info().hasThemeJson(),
                theme.info().compatibleWith(),
                theme.supports(),
                own.isPresent() ? own : inherited,
                own.isEmpty() && inherited.isPresent(),
                own.isPresent() ? inherited : Optional.empty(),
                styles(theme),
                parent.map(RegistryThemeSourceFiles::styles).orElse(List.of()),
                declaredBlockStyles(view.chain()));
    }

    private static Optional<String> themeJson(InstalledTheme theme) {
        return theme.file("theme.json").map(ThemeFile::text);
    }

    /** The theme's files below {@code styles/}, at any depth, whose name ends in {@code .json} in any case. */
    private static List<VariationFile> styles(InstalledTheme theme) {
        List<VariationFile> files = new ArrayList<>();
        for (ThemeFile file : theme.files(STYLES)) {
            if (file.path().toLowerCase(Locale.ROOT).endsWith(".json")) {
                files.add(new VariationFile(file.path().substring(STYLES.length() + 1), file.text()));
            }
        }
        return List.copyOf(files);
    }

    /**
     * The block styles the theme's declaration and then its parent's register, by block type in registration order: a
     * name registered again for the same block keeps its first place, as WordPress's registry keeps it.
     */
    private static Map<String, List<String>> declaredBlockStyles(List<InstalledTheme> chain) {
        Map<String, Set<String>> byBlock = new LinkedHashMap<>();
        for (InstalledTheme theme : chain) {
            for (ThemeDeclaration.BlockStyle style : theme.declaration().blockStyles()) {
                byBlock.computeIfAbsent(style.block(), unused -> new LinkedHashSet<>())
                        .add(style.name());
            }
        }
        Map<String, List<String>> declared = new LinkedHashMap<>();
        byBlock.forEach((block, names) -> declared.put(block, List.copyOf(names)));
        return Collections.unmodifiableMap(declared);
    }
}
