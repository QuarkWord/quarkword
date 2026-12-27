package org.quarkword.globalstyles.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import org.quarkword.core.theme.ThemeSupportSet;
import org.quarkword.globalstyles.ThemeSourceFiles;
import org.quarkword.globalstyles.ThemeSourceSet;
import org.quarkword.lib.wpthemejson.VariationFile;

/**
 * The theme sources of theme folders on disk, read as WordPress reads a theme: its {@code style.css} {@code Template}
 * header, its {@code theme.json} or else its parent's, the parent's when both have one, and every {@code .json} file
 * below {@code styles/}. Supports and declared block styles are not in the folder: the caller gives them (from a php
 * run, or the test's own).
 */
final class DirectoryThemeSourceFiles implements ThemeSourceFiles {

    /** QuarkWord's own test themes. */
    static final Path OWN_THEMES = Path.of("src/test/php/wp-content/themes");

    private final List<Path> roots;
    private final String active;

    /** Themes found in {@code roots}, searched in order; {@code active} is the active stylesheet. */
    DirectoryThemeSourceFiles(String active, List<Path> roots) {
        this.active = active;
        this.roots = List.copyOf(roots);
    }

    /** The own test themes alone. */
    static DirectoryThemeSourceFiles own(String active) {
        return new DirectoryThemeSourceFiles(active, List.of(OWN_THEMES));
    }

    /** The theme supports {@code get_theme_support} answers (true, or the argument list; false: not supported). */
    static ThemeSupportSet supports(JsonNode answers) {
        ThemeSupportSet.Builder builder = ThemeSupportSet.builder();
        answers.properties().forEach(e -> {
            JsonNode value = e.getValue();
            if (value.isBoolean() && value.booleanValue()) {
                builder.add(e.getKey(), List.of());
            } else if (value.isArray()) {
                List<JsonNode> args = new ArrayList<>();
                value.forEach(args::add);
                builder.add(e.getKey(), args);
            } else if (value.isObject()) {
                List<JsonNode> args = new ArrayList<>();
                value.properties().forEach(arg -> args.add(arg.getValue()));
                builder.add(e.getKey(), args);
            }
        });
        return builder.build();
    }

    /** The block style registry's names per block type, as the driver writes it. */
    static Map<String, List<String>> registry(JsonNode answer) {
        Map<String, List<String>> out = new LinkedHashMap<>();
        answer.properties().forEach(e -> {
            List<String> names = new ArrayList<>();
            e.getValue().forEach(n -> names.add(n.asText()));
            out.put(e.getKey(), names);
        });
        return out;
    }

    @Override
    public String activeStylesheet() {
        return active;
    }

    @Override
    public Map<String, Optional<String>> installed() {
        Map<String, Optional<String>> out = new LinkedHashMap<>();
        for (Path root : roots) {
            try (Stream<Path> dirs = Files.list(root)) {
                dirs.filter(Files::isDirectory)
                        .map(dir -> dir.getFileName().toString())
                        .sorted()
                        .forEach(name -> out.putIfAbsent(name, Optional.empty()));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return out;
    }

    @Override
    public Optional<ThemeSourceSet> read(String stylesheet) {
        return dir(stylesheet)
                .map(dir -> sources(stylesheet, ThemeSupportSet.builder().base().build(), Map.of()));
    }

    @Override
    public String themeFileUri(String stylesheet, String siteUrl, String path) {
        String file = path.replaceFirst("^/+", "");
        String template = template(stylesheet);
        boolean inChild = template.equals(stylesheet)
                || dir(stylesheet).map(d -> Files.exists(d.resolve(file))).orElse(false);
        return siteUrl + "/wp-content/themes/" + (inChild ? stylesheet : template) + (file.isEmpty() ? "" : "/" + file);
    }

    /** The sources of the theme {@code stylesheet} with these supports and declared block styles. */
    ThemeSourceSet sources(String stylesheet, ThemeSupportSet supports, Map<String, List<String>> declared) {
        Path child = dir(stylesheet).orElseThrow(() -> new IllegalArgumentException("no theme " + stylesheet));
        String template = template(stylesheet);
        Path parent = template.equals(stylesheet)
                ? null
                : dir(template).orElseThrow(() -> new IllegalArgumentException("no theme " + template));
        Optional<String> own = text(child.resolve("theme.json"));
        Optional<String> parents = parent == null ? Optional.empty() : text(parent.resolve("theme.json"));
        boolean blockTheme = Files.isRegularFile(child.resolve("templates/index.html"))
                || Files.isRegularFile(child.resolve("block-templates/index.html"))
                || (parent != null
                        && (Files.isRegularFile(parent.resolve("templates/index.html"))
                                || Files.isRegularFile(parent.resolve("block-templates/index.html"))));
        return new ThemeSourceSet(
                stylesheet,
                template,
                blockTheme,
                own.isPresent() || parents.isPresent(),
                Optional.empty(),
                supports,
                own.isPresent() ? own : parents,
                own.isEmpty() && parents.isPresent(),
                own.isPresent() ? parents : Optional.empty(),
                styles(child),
                parent == null ? List.of() : styles(parent),
                declared);
    }

    /** The theme's folder. */
    Optional<Path> dir(String stylesheet) {
        for (Path root : roots) {
            Path dir = root.resolve(stylesheet);
            if (Files.isDirectory(dir)) {
                return Optional.of(dir);
            }
        }
        return Optional.empty();
    }

    /** The {@code Template} header of the theme's {@code style.css}, or the stylesheet itself. */
    String template(String stylesheet) {
        Optional<String> css = dir(stylesheet).flatMap(dir -> text(dir.resolve("style.css")));
        if (css.isPresent()) {
            for (String line : css.get().split("\n", -1)) {
                String trimmed = line.strip();
                if (trimmed.startsWith("Template:")) {
                    return trimmed.substring("Template:".length()).strip();
                }
            }
        }
        return stylesheet;
    }

    /** Every file below the theme's {@code styles/} whose name ends in {@code .json} in any case. */
    static List<VariationFile> styles(Path theme) {
        Path styles = theme.resolve("styles");
        if (!Files.isDirectory(styles)) {
            return List.of();
        }
        List<VariationFile> files = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(styles)) {
            for (Path file : walk.filter(Files::isRegularFile).sorted().toList()) {
                if (file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json")) {
                    String relative = styles.relativize(file).toString().replace('\\', '/');
                    files.add(new VariationFile(relative, Files.readString(file, StandardCharsets.UTF_8)));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return files;
    }

    private static Optional<String> text(Path file) {
        if (!Files.isRegularFile(file)) {
            return Optional.empty();
        }
        try {
            return Optional.of(Files.readString(file, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
