package org.quarkword.lib.wpthemejson;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Themes a parity test writes at test time into the unpacked release's theme folder ({@code target/}), where the
 * driver finds a theme that is not one of the committed own themes. Each is named {@code qwtj-gen-<name>} and holds
 * QuarkWord's own text only.
 */
final class GeneratedThemes {

    static final String PREFIX = "qwtj-gen-";

    private GeneratedThemes() {}

    private static Path root;

    /** The release tree's theme folder. */
    static synchronized Path root() throws IOException, InterruptedException {
        if (root == null) {
            root = ReleaseTree.ensure().resolve("wp-content/themes");
        }
        return root;
    }

    /**
     * Writes the theme {@code qwtj-gen-<name>} (replacing an earlier one): a {@code style.css} naming it (and its
     * parent), a block template unless it is a child theme, and the given files (path below the theme folder, text).
     * Returns the theme's folder name.
     */
    static String write(String name, String parent, Map<String, String> files)
            throws IOException, InterruptedException {
        String theme = PREFIX + name;
        Path dir = root().resolve(theme);
        delete(dir);
        Files.createDirectories(dir);
        StringBuilder css = new StringBuilder("/*\nTheme Name: QWTJ generated ")
                .append(name)
                .append('\n');
        if (parent != null) {
            css.append("Template: ").append(parent).append('\n');
        }
        css.append("*/\n");
        Files.writeString(dir.resolve("style.css"), css, StandardCharsets.UTF_8);
        if (parent == null) {
            Files.createDirectories(dir.resolve("templates"));
            Files.writeString(
                    dir.resolve("templates/index.html"),
                    "<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->\n",
                    StandardCharsets.UTF_8);
        }
        for (Map.Entry<String, String> file : files.entrySet()) {
            Path target = dir.resolve(file.getKey());
            Files.createDirectories(target.getParent());
            Files.writeString(target, file.getValue(), StandardCharsets.UTF_8);
        }
        return theme;
    }

    /** A theme's folder: a committed own theme's, or one in the release tree. */
    static Path dir(String theme) throws IOException, InterruptedException {
        Path own = TestThemes.DIR.resolve(theme);
        return (Files.isDirectory(own) ? own : root().resolve(theme)).toAbsolutePath();
    }

    /** Every file below the theme's {@code styles/} whose name ends in {@code .json} in any case, as a caller lists. */
    static List<VariationFile> variationFiles(Path themeDir) {
        Path styles = themeDir.resolve("styles");
        List<VariationFile> out = new ArrayList<>();
        if (!Files.isDirectory(styles)) {
            return out;
        }
        try (Stream<Path> walk = Files.walk(styles)) {
            for (Path file : walk.filter(Files::isRegularFile).toList()) {
                if (file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json")) {
                    String relative = styles.relativize(file).toString().replace('\\', '/');
                    out.add(new VariationFile(relative, Files.readString(file, StandardCharsets.UTF_8)));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out;
    }

    private static void delete(Path dir) throws IOException {
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(p);
            }
        }
    }
}
