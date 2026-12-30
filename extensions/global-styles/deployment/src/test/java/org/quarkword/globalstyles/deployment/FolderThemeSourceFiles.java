package org.quarkword.globalstyles.deployment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.ContextNotActiveException;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.quarkword.core.SiteContext;
import org.quarkword.core.theme.ThemeSupportSet;
import org.quarkword.core.theme.ThemeUrls;
import org.quarkword.globalstyles.ThemeSourceFiles;
import org.quarkword.globalstyles.ThemeSourceSet;
import org.quarkword.lib.wpthemejson.VariationFile;

/**
 * The test themes of this module, read from the class path folders {@code themes/<stylesheet>/}: the active theme is
 * the one the site's {@code stylesheet} option names when it is one of them, else {@link #DEFAULT}. A folder's
 * {@code style.css} may name its parent ({@code Template:}), its {@code quarkword-theme.json} the stylesheet it
 * declares compatible and the block styles it declares ({@code blockStyles}, read as the theme module reads them: the
 * theme's, then its parent's); a {@code templates/index.html} makes it a block theme. A child's theme file URL is its
 * own file's when it has one, else its parent's. The files below a theme's
 * {@code styles/} are the ones {@link #STYLE_FILES} lists (a class path folder cannot be listed). No theme declares
 * supports.
 */
@Alternative
@Priority(1)
@ApplicationScoped
public class FolderThemeSourceFiles implements ThemeSourceFiles {

    /** The test themes, in discovery order. */
    static final List<String> THEMES = List.of(
            "qwgs-db-a",
            "qwgs-db-b",
            "qwgs-db-classic",
            "qwgs-db-kid",
            "qwgs-db-partials",
            "qwgs-db-partials-kid",
            "qwrest",
            "qwrestkid",
            "qwgs-duotone");

    /** The files below each test theme's {@code styles/} folder, in no particular order; none for a theme not named. */
    static final Map<String, List<String>> STYLE_FILES = Map.of(
            "qwgs-db-partials",
            List.of(
                    "blocks/broken.json",
                    "blocks/card.json",
                    "blocks/fancy-only.json",
                    "blocks/old.json",
                    "blocks/spaced.json",
                    "null-types.json"),
            "qwgs-db-partials-kid",
            List.of("blocks/card.json"),
            "qwrest",
            List.of(
                    "01-night.json",
                    "02-day.json",
                    "blocks/card.json",
                    "colors/warm.json",
                    "sections/band.json",
                    "typography/serif.json"),
            "qwrestkid",
            List.of("kid-dark.json"),
            "qwgs-duotone",
            List.of("01-alt.json"));

    /** The theme of a site without a {@code stylesheet} option naming a test theme. */
    static final String DEFAULT = "qwgs-db-a";

    private static final ObjectMapper JSON = new ObjectMapper();

    @Inject
    SiteContext site;

    @Override
    public String activeStylesheet() {
        try {
            if (!site.isResolved()) {
                return DEFAULT;
            }
            String named = site.options().string("stylesheet", "");
            return THEMES.contains(named) ? named : DEFAULT;
        } catch (ContextNotActiveException e) {
            return DEFAULT;
        }
    }

    @Override
    public Map<String, Optional<String>> installed() {
        Map<String, Optional<String>> installed = new LinkedHashMap<>();
        for (String theme : THEMES) {
            installed.put(theme, compatibleWith(theme));
        }
        return installed;
    }

    @Override
    public Optional<ThemeSourceSet> read(String stylesheet) {
        Objects.requireNonNull(stylesheet, "stylesheet");
        if (!THEMES.contains(stylesheet)) {
            return Optional.empty();
        }
        String template = template(stylesheet).orElse(stylesheet);
        boolean child = !template.equals(stylesheet);
        Optional<String> own = file(stylesheet, "theme.json");
        Optional<String> parent = child ? file(template, "theme.json") : Optional.empty();
        boolean block = file(stylesheet, "templates/index.html").isPresent()
                || (child && file(template, "templates/index.html").isPresent());
        return Optional.of(new ThemeSourceSet(
                stylesheet,
                template,
                block,
                own.isPresent() || parent.isPresent(),
                compatibleWith(stylesheet),
                ThemeSupportSet.builder().build(),
                own.or(() -> parent),
                own.isEmpty() && parent.isPresent(),
                own.isPresent() ? parent : Optional.empty(),
                styles(stylesheet),
                child ? styles(template) : List.of(),
                declared(child ? List.of(stylesheet, template) : List.of(stylesheet))));
    }

    /** WordPress's {@code get_theme_file_uri}: the child's file when it has one, else the parent's folder. */
    @Override
    public String themeFileUri(String stylesheet, String siteUrl, String path) {
        String template = template(stylesheet).orElse(stylesheet);
        int start = 0;
        while (start < path.length() && path.charAt(start) == '/') {
            start++;
        }
        String file = path.substring(start);
        // get_theme_file_uri answers the theme's own folder for an empty name or "0", as for a file it has
        boolean own = template.equals(stylesheet)
                || file.isEmpty()
                || file.equals("0")
                || file(stylesheet, file).isPresent();
        return ThemeUrls.file(ThemeUrls.directory(siteUrl, own ? stylesheet : template), path);
    }

    private static Optional<String> compatibleWith(String theme) {
        return file(theme, "quarkword-theme.json").map(text -> {
            try {
                JsonNode declared = JSON.readTree(text).path("compatibleWith");
                return declared.isTextual() ? declared.textValue() : null;
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }

    /** The theme's files below {@code styles/}, as {@link #STYLE_FILES} lists them. */
    private static List<VariationFile> styles(String theme) {
        List<VariationFile> files = new ArrayList<>();
        for (String path : STYLE_FILES.getOrDefault(theme, List.of())) {
            file(theme, "styles/" + path).ifPresent(text -> files.add(new VariationFile(path, text)));
        }
        return files;
    }

    /**
     * The block styles the {@code quarkword-theme.json} of each theme of {@code chain} declares, the theme's own
     * first: by block type in registration order, a name registered again for the same block keeping its first place.
     */
    private static Map<String, List<String>> declared(List<String> chain) {
        Map<String, Set<String>> byBlock = new LinkedHashMap<>();
        for (String theme : chain) {
            Optional<String> text = file(theme, "quarkword-theme.json");
            if (text.isEmpty()) {
                continue;
            }
            try {
                for (JsonNode style : JSON.readTree(text.get()).path("blockStyles")) {
                    byBlock.computeIfAbsent(style.path("block").asText(), unused -> new LinkedHashSet<>())
                            .add(style.path("name").asText());
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        Map<String, List<String>> declared = new LinkedHashMap<>();
        byBlock.forEach((block, names) -> declared.put(block, List.copyOf(names)));
        return declared;
    }

    private static Optional<String> template(String theme) {
        return file(theme, "style.css")
                .flatMap(css -> css.lines()
                        .filter(line -> line.startsWith("Template:"))
                        .map(line -> line.substring("Template:".length()).trim())
                        .findFirst());
    }

    private static Optional<String> file(String theme, String path) {
        try (InputStream in =
                FolderThemeSourceFiles.class.getClassLoader().getResourceAsStream("themes/" + theme + "/" + path)) {
            return in == null ? Optional.empty() : Optional.of(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
