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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.core.SiteContext;
import org.quarkword.core.theme.ThemeSupportSet;
import org.quarkword.core.theme.ThemeUrls;
import org.quarkword.globalstyles.ThemeSourceFiles;
import org.quarkword.globalstyles.ThemeSourceSet;

/**
 * The test themes of this module, read from the class path folders {@code themes/<stylesheet>/}: the active theme is
 * the one the site's {@code stylesheet} option names when it is one of them, else {@link #DEFAULT}. A folder's
 * {@code style.css} may name its parent ({@code Template:}), its {@code quarkword-theme.json} the stylesheet it
 * declares compatible; a {@code templates/index.html} makes it a block theme. No theme declares supports.
 */
@Alternative
@Priority(1)
@ApplicationScoped
public class FolderThemeSourceFiles implements ThemeSourceFiles {

    /** The test themes, in discovery order. */
    static final List<String> THEMES = List.of("qwgs-db-a", "qwgs-db-b", "qwgs-db-classic", "qwgs-db-kid");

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
                List.of(),
                List.of(),
                Map.of()));
    }

    @Override
    public String themeFileUri(String stylesheet, String siteUrl, String path) {
        return ThemeUrls.file(ThemeUrls.directory(siteUrl, stylesheet), path);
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
