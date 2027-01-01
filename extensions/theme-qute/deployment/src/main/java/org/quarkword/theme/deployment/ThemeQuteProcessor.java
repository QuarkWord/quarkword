package org.quarkword.theme.deployment;

import io.quarkus.arc.deployment.SyntheticBeanBuildItem;
import io.quarkus.arc.deployment.UnremovableBeanBuildItem;
import io.quarkus.arc.deployment.ValidationPhaseBuildItem.ValidationErrorBuildItem;
import io.quarkus.deployment.ApplicationArchive;
import io.quarkus.deployment.annotations.BuildProducer;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.annotations.ExecutionTime;
import io.quarkus.deployment.annotations.Record;
import io.quarkus.deployment.builditem.AdditionalApplicationArchiveMarkerBuildItem;
import io.quarkus.deployment.builditem.ApplicationArchivesBuildItem;
import io.quarkus.deployment.builditem.FeatureBuildItem;
import io.quarkus.deployment.builditem.HotDeploymentWatchedFileBuildItem;
import io.quarkus.deployment.builditem.nativeimage.NativeImageResourceBuildItem;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.jboss.logging.Logger;
import org.quarkword.core.deployment.spi.QuarkWordConfigKeysBuildItem;
import org.quarkword.theme.BlockTemplateHtml;
import org.quarkword.theme.BodyClasses;
import org.quarkword.theme.DocumentTitle;
import org.quarkword.theme.FooterContributor;
import org.quarkword.theme.HeadContributor;
import org.quarkword.theme.TemplateResolver;
import org.quarkword.theme.ThemeDeclaration;
import org.quarkword.theme.ThemeFile;
import org.quarkword.theme.ThemeRegistry;
import org.quarkword.theme.runtime.DeclarationException;
import org.quarkword.theme.runtime.DeclarationReader;
import org.quarkword.theme.runtime.DeclaredSupports;
import org.quarkword.theme.runtime.DocumentShell;
import org.quarkword.theme.runtime.EmptyTemplateAlert;
import org.quarkword.theme.runtime.FormatBindingSource;
import org.quarkword.theme.runtime.PageAssembler;
import org.quarkword.theme.runtime.QuteFiles;
import org.quarkword.theme.runtime.RecordedTheme;
import org.quarkword.theme.runtime.RecordedThemes;
import org.quarkword.theme.runtime.RegistryThemeSourceFiles;
import org.quarkword.theme.runtime.RegistryThemes;
import org.quarkword.theme.runtime.ThemeBlockStyles;
import org.quarkword.theme.runtime.ThemeBlockTemplates;
import org.quarkword.theme.runtime.ThemeBlockTemplatesView;
import org.quarkword.theme.runtime.ThemeBuildConfig;
import org.quarkword.theme.runtime.ThemeConfig;
import org.quarkword.theme.runtime.ThemeEditorAssets;
import org.quarkword.theme.runtime.ThemeOptionsSeed;
import org.quarkword.theme.runtime.ThemePageRenderer;
import org.quarkword.theme.runtime.ThemePageTemplates;
import org.quarkword.theme.runtime.ThemeRecorder;
import org.quarkword.theme.runtime.ThemeTemplatePartFiles;
import org.quarkword.theme.runtime.footer.DuotoneFilters;
import org.quarkword.theme.runtime.footer.LateStyles;
import org.quarkword.theme.runtime.footer.SpeculationRules;
import org.quarkword.theme.runtime.head.CanonicalLink;
import org.quarkword.theme.runtime.head.CustomBackgroundStyles;
import org.quarkword.theme.runtime.head.CustomLogoStyles;
import org.quarkword.theme.runtime.head.FontFacesStyle;
import org.quarkword.theme.runtime.head.HeadEndStyles;
import org.quarkword.theme.runtime.head.PrintStyles;
import org.quarkword.theme.runtime.head.RestLinks;
import org.quarkword.theme.runtime.head.RobotsMeta;
import org.quarkword.theme.runtime.head.ShortlinkTag;
import org.quarkword.theme.runtime.head.SiteIcon;
import org.quarkword.theme.runtime.head.TitleTag;
import org.quarkword.theme.runtime.head.ViewportMeta;
import org.quarkword.theme.runtime.patterns.PatternFiles;
import org.quarkword.theme.runtime.patterns.ThemePatternSource;
import org.quarkword.theme.runtime.qute.BlocksNamespace;
import org.quarkword.theme.runtime.qute.PageApi;
import org.quarkword.theme.runtime.qute.ThemeEngine;
import org.quarkword.theme.runtime.qute.ThemeNamespace;
import org.quarkword.theme.runtime.qute.ThemeQuteCheck;
import org.quarkword.theme.runtime.styles.BlockCanvasStyles;
import org.quarkword.theme.runtime.styles.BlockLibraryStyles;
import org.quarkword.theme.runtime.styles.BlockRegistryOrder;
import org.quarkword.theme.runtime.styles.GlobalStylesSource;
import org.quarkword.theme.runtime.styles.HoistedStyles;
import org.quarkword.theme.runtime.styles.PageGlobalStylesItems;
import org.quarkword.theme.runtime.styles.PageStyleQueue;
import org.quarkword.theme.runtime.styles.StylePrinter;
import org.quarkword.theme.runtime.styles.ThemeStyleSource;

/** The build steps of the theme module. */
class ThemeQuteProcessor {

    static final String FEATURE = "quarkword-theme-qute";

    private static final Logger LOG = Logger.getLogger(ThemeQuteProcessor.class);

    /** The most characters of one recorded string part: well under the 65,535 bytes of a class file constant. */
    static final int RECORDED_PART = 16_000;

    @BuildStep
    FeatureBuildItem feature() {
        return new FeatureBuildItem(FEATURE);
    }

    /** The keys fixed at build time (where the themes are, the default theme) and those read at start-up. */
    @BuildStep
    void configKeys(BuildProducer<QuarkWordConfigKeysBuildItem> keys) {
        keys.produce(QuarkWordConfigKeysBuildItem.of("theme-qute", "quarkword.theme", ThemeBuildConfig.class));
        keys.produce(QuarkWordConfigKeysBuildItem.of("theme-qute", "quarkword.theme", ThemeConfig.class));
    }

    /**
     * The registry, core's theme interface over it, the template part files, the block templates and their REST view,
     * the editor's theme assets, the template resolver, the page templates, the block template markup (with its
     * empty-template alert) and the theme's patterns are reached only through interfaces and injection points of other
     * modules or the page renderer, and the option seeding only through its observers: none of them may be removed.
     */
    @BuildStep
    UnremovableBeanBuildItem unremovable() {
        return UnremovableBeanBuildItem.beanTypes(
                ThemeRegistry.class,
                RegistryThemes.class,
                ThemeOptionsSeed.class,
                ThemeTemplatePartFiles.class,
                ThemeBlockTemplates.class,
                ThemeBlockTemplatesView.class,
                ThemeEditorAssets.class,
                TemplateResolver.class,
                ThemePageTemplates.class,
                BlockTemplateHtml.class,
                EmptyTemplateAlert.class,
                BodyClasses.class,
                ThemePageRenderer.class,
                PageAssembler.class,
                DocumentShell.class,
                QuteFiles.class,
                ThemeEngine.class,
                BlocksNamespace.class,
                ThemeNamespace.class,
                PageApi.class,
                ThemePatternSource.class,
                ThemeBlockStyles.class,
                FormatBindingSource.class,
                RegistryThemeSourceFiles.class,
                HeadContributor.class,
                FooterContributor.class,
                DocumentTitle.class,
                TitleTag.class,
                ViewportMeta.class,
                RobotsMeta.class,
                RestLinks.class,
                CanonicalLink.class,
                ShortlinkTag.class,
                CustomLogoStyles.class,
                CustomBackgroundStyles.class,
                SiteIcon.class,
                FontFacesStyle.class,
                StylePrinter.class,
                ThemeStyleSource.class,
                GlobalStylesSource.class,
                PageGlobalStylesItems.class,
                PrintStyles.class,
                PageStyleQueue.class,
                BlockCanvasStyles.class,
                HoistedStyles.class,
                BlockLibraryStyles.class,
                BlockRegistryOrder.class,
                HeadEndStyles.class,
                LateStyles.class,
                SpeculationRules.class,
                DuotoneFilters.class);
    }

    /** QuarkWord's own document shell, read from the class path when the application starts. */
    @BuildStep
    NativeImageResourceBuildItem documentShell() {
        return new NativeImageResourceBuildItem(DocumentShell.BUILT_IN);
    }

    /** A jar holding themes is an application archive, with or without a Jandex index. */
    @BuildStep
    AdditionalApplicationArchiveMarkerBuildItem themeArchives() {
        return new AdditionalApplicationArchiveMarkerBuildItem(ThemeIndexer.THEMES_PATH);
    }

    /**
     * Indexes the themes of every application archive (the application included) and of every configured directory,
     * fails the build on each broken theme, each {@code quarkword-theme.json} that cannot be read, each Qute file
     * that fails the check of {@link #quteProblems} and each pattern file without a Title or a Slug
     * ({@link #patternChecks}), and records the index for the running application.
     */
    @BuildStep
    @Record(ExecutionTime.STATIC_INIT)
    void themes(
            ThemeRecorder recorder,
            ApplicationArchivesBuildItem archives,
            ThemeBuildConfig config,
            BuildProducer<SyntheticBeanBuildItem> beans,
            BuildProducer<ValidationErrorBuildItem> errors,
            BuildProducer<NativeImageResourceBuildItem> resources,
            BuildProducer<HotDeploymentWatchedFileBuildItem> watched) {
        List<ThemeIndexer.ScannedRoot> scanned = new ArrayList<>();
        List<String> fileProblems = new ArrayList<>();
        List<String> patternWarnings = new ArrayList<>();
        for (ApplicationArchive archive : archives.getAllArchives()) {
            String origin =
                    archiveName(archive, archive == archives.getRootArchive()) + "!/" + ThemeIndexer.THEMES_PATH;
            archive.accept(tree -> {
                Path base = tree.getPath(ThemeIndexer.THEMES_PATH);
                if (base != null) {
                    ThemeIndexer.ScannedRoot root =
                            ThemeIndexer.scan(new ThemeRoot(origin, base, true), ThemeIndexer.Limits.DEFAULT);
                    scanned.add(root);
                    // read while the archive is open
                    fileProblems.addAll(quteProblems(root));
                    PatternCheck patterns = patternChecks(root);
                    fileProblems.addAll(patterns.problems());
                    patternWarnings.addAll(patterns.warnings());
                }
            });
        }
        for (String directory : config.directories().orElse(List.of())) {
            Path base = Path.of(directory).toAbsolutePath().normalize();
            ThemeIndexer.ScannedRoot root =
                    ThemeIndexer.scan(new ThemeRoot(base.toString(), base, false), ThemeIndexer.Limits.DEFAULT);
            scanned.add(root);
            fileProblems.addAll(quteProblems(root));
            PatternCheck patterns = patternChecks(root);
            fileProblems.addAll(patterns.problems());
            patternWarnings.addAll(patterns.warnings());
        }
        patternWarnings.forEach(LOG::warn);
        ThemeIndexer.Result result = ThemeIndexer.resolve(scanned, config.defaultTheme());
        result.warnings().forEach(LOG::warn);
        DeclarationCheck declarations = declarations(result.themes());
        declarations.warnings().forEach(LOG::warn);
        List<String> problems = new ArrayList<>(result.problems());
        problems.addAll(declarations.problems());
        problems.addAll(fileProblems);
        for (String problem : problems) {
            errors.produce(new ValidationErrorBuildItem(new IllegalStateException("QuarkWord theme: " + problem)));
        }

        List<RecordedTheme> themes = new ArrayList<>();
        List<String> jarFiles = new ArrayList<>();
        for (IndexedTheme indexed : result.themes()) {
            RecordedTheme theme = indexed.theme();
            themes.add(theme);
            for (String file : theme.files()) {
                String path = theme.location() + "/" + file;
                if (theme.jar()) {
                    jarFiles.add(path);
                }
                watched.produce(new HotDeploymentWatchedFileBuildItem(path));
            }
        }
        if (!jarFiles.isEmpty()) {
            resources.produce(new NativeImageResourceBuildItem(jarFiles));
        }
        String json = new RecordedThemes(themes, result.defaultStylesheet()).toJson();
        beans.produce(SyntheticBeanBuildItem.configure(RecordedThemes.class)
                .scope(Singleton.class)
                .unremovable()
                .supplier(recorder.themes(parts(json)))
                .done());
    }

    /**
     * What the build learnt from the themes' {@code quarkword-theme.json} files.
     *
     * @param problems each fails the build, naming the file and the JSON pointer
     * @param warnings the calls WordPress gives a notice for, and removals that do nothing, naming the file and pointer
     */
    record DeclarationCheck(List<String> problems, List<String> warnings) {}

    /**
     * Reads every theme's declaration with its own indexed files, then makes each theme's supports from its
     * declaration and its parent's, as the running application will, to collect WordPress's notices.
     */
    static DeclarationCheck declarations(List<IndexedTheme> themes) {
        Map<String, IndexedTheme> byStylesheet = new HashMap<>();
        themes.forEach(indexed -> byStylesheet.put(indexed.theme().stylesheet(), indexed));
        Map<String, ThemeDeclaration> declared = new HashMap<>();
        List<String> problems = new ArrayList<>();
        for (IndexedTheme indexed : themes) {
            RecordedTheme theme = indexed.theme();
            if (theme.declaration().isEmpty()) {
                continue;
            }
            try {
                declared.put(
                        theme.stylesheet(),
                        DeclarationReader.read(
                                theme.declaration().get(), Set.copyOf(theme.files()), theme.stylesheet()));
            } catch (DeclarationException e) {
                problems.add(indexed.location(DeclarationReader.FILE) + ": " + e.getMessage());
            }
        }
        if (!problems.isEmpty()) {
            return new DeclarationCheck(List.copyOf(problems), List.of());
        }
        Set<String> warnings = new LinkedHashSet<>();
        for (IndexedTheme indexed : themes) {
            RecordedTheme theme = indexed.theme();
            IndexedTheme parent =
                    theme.template().equals(theme.stylesheet()) ? null : byStylesheet.get(theme.template());
            Optional<RecordedTheme> parentTheme = parent == null ? Optional.empty() : Optional.of(parent.theme());
            boolean hasThemeJson = theme.themeJson().isPresent()
                    || parentTheme.flatMap(RecordedTheme::themeJson).isPresent();
            DeclaredSupports.Outcome outcome = DeclaredSupports.apply(
                    theme,
                    parentTheme,
                    declared.getOrDefault(theme.stylesheet(), ThemeDeclaration.NONE),
                    parent == null
                            ? ThemeDeclaration.NONE
                            : declared.getOrDefault(parent.theme().stylesheet(), ThemeDeclaration.NONE),
                    hasThemeJson);
            for (DeclaredSupports.Notice notice : outcome.notices()) {
                IndexedTheme from = byStylesheet.getOrDefault(notice.stylesheet(), indexed);
                warnings.add(from.location(DeclarationReader.FILE) + ": " + notice.pointer() + ": " + notice.message());
            }
        }
        return new DeclarationCheck(List.of(), List.copyOf(warnings));
    }

    /**
     * The problems of every Qute file of the themes of one root ({@link ThemeQuteCheck}), each naming the file and the
     * line: a file that does not parse, or prints a section, namespace, root or member outside the Qute API, stops the
     * build. A file too large to be read when the application runs stops it too.
     */
    static List<String> quteProblems(ThemeIndexer.ScannedRoot scanned) {
        List<String> problems = new ArrayList<>();
        for (ThemeIndexer.Candidate candidate : scanned.candidates()) {
            Path theme = scanned.root().base().resolve(candidate.stylesheet());
            for (int i = 0; i < candidate.files().size(); i++) {
                String file = candidate.files().get(i);
                Optional<ThemeQuteCheck.Kind> kind = ThemeQuteCheck.kindOf(file);
                if (kind.isEmpty()) {
                    continue;
                }
                String where = scanned.root().origin() + "/" + candidate.stylesheet() + "/" + file;
                if (candidate.sizes().get(i) > ThemeFile.READ_LIMIT) {
                    problems.add(where + ": larger than " + ThemeFile.READ_LIMIT + " bytes, so it is never read");
                    continue;
                }
                String text;
                try {
                    text = new String(Files.readAllBytes(theme.resolve(file)), StandardCharsets.UTF_8);
                } catch (IOException | RuntimeException e) {
                    problems.add(where + ": the file cannot be read: " + e);
                    continue;
                }
                for (String problem : ThemeQuteCheck.problems(text, kind.get())) {
                    problems.add(where + ": " + problem);
                }
            }
        }
        return problems;
    }

    /**
     * What the build learnt from the pattern files of one root's themes.
     *
     * @param problems each fails the build, naming the file
     * @param warnings the slugs WordPress warns about, naming the file
     */
    record PatternCheck(List<String> problems, List<String> warnings) {}

    /**
     * The header of every pattern file ({@link PatternFiles}) of the themes of one root, read once: a file without a
     * Slug, or with a missing or empty Title, stops the build, naming it (WordPress skips it with a notice); a slug
     * WordPress warns about is a warning. A plain pattern file too large to be read stops the build as a Qute file
     * does ({@link #quteProblems} names a Qute pattern file that is).
     */
    static PatternCheck patternChecks(ThemeIndexer.ScannedRoot scanned) {
        List<String> problems = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        for (ThemeIndexer.Candidate candidate : scanned.candidates()) {
            Path theme = scanned.root().base().resolve(candidate.stylesheet());
            for (int i = 0; i < candidate.files().size(); i++) {
                String file = candidate.files().get(i);
                if (!PatternFiles.isPatternFile(file)) {
                    continue;
                }
                String where = scanned.root().origin() + "/" + candidate.stylesheet() + "/" + file;
                if (candidate.sizes().get(i) > ThemeFile.READ_LIMIT) {
                    if (!PatternFiles.isQute(file)) {
                        problems.add(where + ": larger than " + ThemeFile.READ_LIMIT + " bytes, so it is never read");
                    }
                    continue;
                }
                byte[] bytes;
                try {
                    bytes = Files.readAllBytes(theme.resolve(file));
                } catch (IOException | RuntimeException e) {
                    if (!PatternFiles.isQute(file)) {
                        problems.add(where + ": the file cannot be read: " + e);
                    }
                    continue;
                }
                PatternFiles.Parsed parsed = PatternFiles.parse(file, bytes);
                parsed.problem().ifPresent(problem -> problems.add(where + ": " + problem));
                parsed.warning().ifPresent(warning -> warnings.add("QuarkWord theme: " + where + ": " + warning));
            }
        }
        return new PatternCheck(List.copyOf(problems), List.copyOf(warnings));
    }

    private static String archiveName(ApplicationArchive archive, boolean root) {
        if (root) {
            return "the application";
        }
        return archive.getKey() != null
                ? archive.getKey().toString()
                : archive.getResolvedPaths().toString();
    }

    /** The text in consecutive parts of at most {@link #RECORDED_PART} characters, never splitting a surrogate pair. */
    static List<String> parts(String text) {
        List<String> parts = new ArrayList<>();
        int start = 0;
        while (start < text.length()) {
            int end = Math.min(text.length(), start + RECORDED_PART);
            if (end < text.length() && Character.isHighSurrogate(text.charAt(end - 1))) {
                end--;
            }
            parts.add(text.substring(start, end));
            start = end;
        }
        return parts;
    }
}
