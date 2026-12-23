package org.quarkword.theme.runtime;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.jboss.logging.Logger;
import org.quarkword.core.WordPressKeys;
import org.quarkword.theme.FileHeaders;
import org.quarkword.theme.InstalledTheme;
import org.quarkword.theme.ThemeFile;
import org.quarkword.theme.ThemeRegistry;

/**
 * The page-template headers of each installed theme's Qute files, read once per theme when the bean is made, as
 * WordPress reads the {@code Template Name} and {@code Template Post Type} headers of a theme's PHP files.
 *
 * <p>A Qute file {@code qute/<name>.html} stands for the PHP file {@code <name>.php}. The files read are those
 * directly in {@code qute/} and one folder down ({@code qute/page-templates/full.html}), except in a folder named
 * {@code CVS}, {@code node_modules}, {@code vendor} or {@code bower_components}, which WordPress skips; dot-named
 * files and folders are never indexed. The document shell, {@code qute/document.html}, is never one of them, even
 * with a {@code Template Name} header. They are listed in WordPress's order: by name within each folder, byte by
 * byte, each file by the name of the PHP file it stands for, a folder's files where the folder's name sorts. Only the
 * first 8,192 bytes of each file are read.
 */
@ApplicationScoped
public class QuteTemplateHeaders {

    private static final Logger LOG = Logger.getLogger(QuteTemplateHeaders.class);

    private static final String QUTE = "qute/";
    private static final String HTML = ".html";
    private static final String PHP = ".php";

    /** The folders WordPress never looks into for theme files. */
    private static final Set<String> SKIPPED = Set.of("CVS", "node_modules", "vendor", "bower_components");

    private static final Map<String, String> HEADERS = headers();

    private static final List<String> PAGE_ONLY = List.of("page");

    /**
     * One Qute file that may be a page template.
     *
     * @param key the PHP file it stands for, by its path in the theme ({@code page-templates/full.php})
     * @param name its {@code Template Name}; empty when it has none, or one PHP takes as false ({@code 0})
     * @param postTypes its {@code Template Post Type} entries, each sanitised as a key ({@code ["page"]} without
     *     the header, or when it is {@code 0})
     */
    public record QuteTemplate(String key, String name, List<String> postTypes) {

        /** Copies the post types. */
        public QuteTemplate {
            postTypes = List.copyOf(postTypes);
        }

        /** Whether it is a page template offered to {@code postType}. */
        public boolean offeredTo(String postType) {
            return !name.isEmpty() && postTypes.contains(postType);
        }
    }

    /** Each installed theme's own Qute files, keyed by the theme's stylesheet. */
    private final Map<String, List<QuteTemplate>> byTheme;

    @Inject
    public QuteTemplateHeaders(ThemeRegistry registry) {
        Map<String, List<QuteTemplate>> made = new HashMap<>();
        for (InstalledTheme theme : registry.all()) {
            made.put(theme.stylesheet(), read(theme));
        }
        this.byTheme = Collections.unmodifiableMap(made);
    }

    /**
     * The theme's own Qute files that WordPress would read for page-template headers, in WordPress's order, with
     * their headers; a file without a {@code Template Name} is listed too, since it hides its parent's file of the
     * same path. Empty for a theme that is not installed.
     */
    public List<QuteTemplate> of(InstalledTheme theme) {
        if (theme == null) {
            return List.of();
        }
        return byTheme.getOrDefault(theme.stylesheet(), List.of());
    }

    private static List<QuteTemplate> read(InstalledTheme theme) {
        List<Candidate> candidates = new ArrayList<>();
        for (ThemeFile file : theme.files("qute")) {
            candidate(file).ifPresent(candidates::add);
        }
        candidates.sort(Comparator.comparing(Candidate::segments, QuteTemplateHeaders::compareSegments));
        List<QuteTemplate> out = new ArrayList<>(candidates.size());
        for (Candidate candidate : candidates) {
            out.add(header(candidate));
        }
        return List.copyOf(out);
    }

    /**
     * A file at {@code qute/<name>.html} or {@code qute/<folder>/<name>.html}, outside the skipped folders, other than
     * the document shell.
     */
    private static Optional<Candidate> candidate(ThemeFile file) {
        String path = file.path();
        if (!path.startsWith(QUTE) || !path.endsWith(HTML) || path.length() <= QUTE.length() + HTML.length()) {
            return Optional.empty();
        }
        // the document shell prints around every page and is never a template, whatever its headers say
        if (path.equals(DocumentShell.FILE)) {
            return Optional.empty();
        }
        String rest = path.substring(QUTE.length());
        String[] segments = rest.split("/", -1);
        if (segments.length > 2 || (segments.length == 2 && SKIPPED.contains(segments[0]))) {
            return Optional.empty();
        }
        String last = segments[segments.length - 1];
        if (last.length() <= HTML.length()) {
            return Optional.empty();
        }
        String phpName = last.substring(0, last.length() - HTML.length()) + PHP;
        String key = rest.substring(0, rest.length() - HTML.length()) + PHP;
        List<byte[]> names = new ArrayList<>(segments.length);
        for (int i = 0; i < segments.length - 1; i++) {
            names.add(segments[i].getBytes(StandardCharsets.UTF_8));
        }
        names.add(phpName.getBytes(StandardCharsets.UTF_8));
        return Optional.of(new Candidate(file, key, names));
    }

    /** Folder by folder, by the bytes of each name; a shorter path first when one is the start of the other. */
    private static int compareSegments(List<byte[]> a, List<byte[]> b) {
        for (int i = 0; i < Math.min(a.size(), b.size()); i++) {
            int order = Arrays.compareUnsigned(a.get(i), b.get(i));
            if (order != 0) {
                return order;
            }
        }
        return Integer.compare(a.size(), b.size());
    }

    private static QuteTemplate header(Candidate candidate) {
        Map<String, String> values = FileHeaders.read(head(candidate.file()), HEADERS);
        String name = values.getOrDefault("name", "");
        if (name.equals("0")) {
            name = "";
        }
        String types = values.getOrDefault("types", "");
        List<String> postTypes;
        // PHP takes "0" as false, so it names no type either
        if (types.isEmpty() || types.equals("0")) {
            postTypes = PAGE_ONLY;
        } else {
            postTypes = new ArrayList<>();
            for (String type : types.split(",", -1)) {
                postTypes.add(WordPressKeys.sanitize(type));
            }
        }
        return new QuteTemplate(candidate.key(), name, postTypes);
    }

    /** The first {@link FileHeaders#READ_LIMIT} bytes of the file, or none when it cannot be read. */
    private static byte[] head(ThemeFile file) {
        Optional<ThemeFile.Opened> opened = file.open();
        if (opened.isEmpty()) {
            return new byte[0];
        }
        try (ThemeFile.Opened open = opened.get()) {
            ByteBuffer buffer = ByteBuffer.allocate(FileHeaders.READ_LIMIT);
            while (buffer.hasRemaining() && open.channel().read(buffer) >= 0) {
                // reading on until the limit or the end of the file
            }
            return Arrays.copyOf(buffer.array(), buffer.position());
        } catch (IOException | RuntimeException e) {
            LOG.debugf("theme file %s cannot be read for its headers: %s", file.path(), e);
            return new byte[0];
        }
    }

    private static Map<String, String> headers() {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("name", "Template Name");
        headers.put("types", "Template Post Type");
        return Collections.unmodifiableMap(headers);
    }

    private record Candidate(ThemeFile file, String key, List<byte[]> segments) {}
}
