package org.quarkword.it.coreblocks;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystemNotFoundException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.quarkword.testing.wprenderparity.RenderCase;

/**
 * The default theme comparison's generated cases: one {@code do_blocks} case per pattern file of the converted default
 * theme on the class path, in file-name order, each rendering the pattern block of the file's {@code Slug} header on
 * the front page, so every pattern the theme ships is rendered by both sides without a case file listing them.
 */
final class DefaultThemePatternCases {

    /** The theme whose pattern files are read. */
    static final String THEME = "twentytwentyfive";

    /** The class path folder of the converted theme's pattern files. */
    static final String PATTERNS = "META-INF/quarkword/themes/" + THEME + "/patterns";

    /** The start of every generated case id. */
    static final String ID_PREFIX = "pages-pattern-";

    private static final String HTML = ".html";
    private static final String QUTE_HTML = ".qute.html";

    private DefaultThemePatternCases() {}

    /**
     * One case per pattern file: id {@code "pages-pattern-" + the file's stem}, url {@code /}, markup
     * {@code <!-- wp:pattern {"slug":"<its Slug header>"} /-->}.
     */
    static List<RenderCase> cases() {
        List<RenderCase> cases = new ArrayList<>();
        files().forEach((name, text) -> {
            String stem = name.endsWith(QUTE_HTML)
                    ? name.substring(0, name.length() - QUTE_HTML.length())
                    : name.substring(0, name.length() - HTML.length());
            String slug = slug(text)
                    .orElseThrow(() -> new IllegalStateException("pattern file " + name + " has no Slug header"));
            cases.add(new RenderCase(
                    ID_PREFIX + stem,
                    "the pattern " + slug + " through the pattern block",
                    "/",
                    Optional.empty(),
                    Map.of(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Map.of(),
                    "<!-- wp:pattern {\"slug\":\"" + slug + "\"} /-->",
                    RenderCase.DO_BLOCKS,
                    RenderCase.Writes.NONE));
        });
        if (cases.isEmpty()) {
            throw new IllegalStateException("no pattern file under " + PATTERNS + " on the class path");
        }
        return List.copyOf(cases);
    }

    /**
     * The {@code Slug} header of a converted pattern file: the value of the header comment's line reading
     * {@code Slug:} once its leading white space and {@code *} are taken off.
     */
    static Optional<String> slug(String text) {
        String opening = text.startsWith("<!--") ? "<!--" : text.startsWith("{!") ? "{!" : null;
        if (opening == null) {
            return Optional.empty();
        }
        int end = text.indexOf(opening.equals("<!--") ? "-->" : "!}");
        if (end < 0) {
            return Optional.empty();
        }
        for (String line : text.substring(opening.length(), end).split("\n", -1)) {
            String header = line.strip();
            while (header.startsWith("*")) {
                header = header.substring(1).strip();
            }
            if (header.startsWith("Slug:")) {
                String value = header.substring("Slug:".length()).strip();
                return value.isEmpty() ? Optional.empty() : Optional.of(value);
            }
        }
        return Optional.empty();
    }

    /** Every pattern file of the converted theme, by file name, with its text. */
    private static Map<String, String> files() {
        URL folder = Thread.currentThread().getContextClassLoader().getResource(PATTERNS);
        if (folder == null) {
            folder = DefaultThemePatternCases.class.getClassLoader().getResource(PATTERNS);
        }
        if (folder == null) {
            throw new IllegalStateException(PATTERNS + " is not on the class path");
        }
        try {
            URI uri = folder.toURI();
            if (uri.getScheme().equals("jar")) {
                FileSystem jar;
                boolean opened = false;
                try {
                    jar = FileSystems.getFileSystem(uri);
                } catch (FileSystemNotFoundException e) {
                    jar = FileSystems.newFileSystem(uri, Map.of());
                    opened = true;
                }
                try {
                    return read(jar.provider().getPath(uri));
                } finally {
                    if (opened) {
                        jar.close();
                    }
                }
            }
            return read(Path.of(uri));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Map<String, String> read(Path folder) throws IOException {
        Map<String, String> files = new TreeMap<>();
        try (Stream<Path> listed = Files.list(folder)) {
            for (Path file : listed.toList()) {
                String name = file.getFileName().toString().replace("/", "");
                if (name.endsWith(HTML)) {
                    files.put(name, Files.readString(file, StandardCharsets.UTF_8));
                }
            }
        }
        return files;
    }
}
