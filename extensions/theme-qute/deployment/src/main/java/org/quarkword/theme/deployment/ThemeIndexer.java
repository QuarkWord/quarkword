package org.quarkword.theme.deployment;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.quarkword.lib.wpthemejson.PhpArrays;
import org.quarkword.lib.wpthemejson.ThemeJsonFiles;
import org.quarkword.posts.SanitizeTitle;
import org.quarkword.theme.FileHeaders;
import org.quarkword.theme.runtime.RecordedTheme;
import org.quarkword.theme.runtime.ThemeHeaderValues;

/**
 * Finds the themes of the theme roots and checks them as WordPress does, with WordPress's messages for a broken theme.
 * Plain Java: no Quarkus types, so the rules are tested without a build.
 *
 * <p>Discovery: each root is scanned two levels deep. Directories whose name starts with a dot, and {@code CVS}, are
 * skipped. A directory with a {@code style.css} is a theme; one without is a group whose sub-directories with a
 * {@code style.css} are themes named {@code group/sub}, and a group holding none is a broken theme (its
 * {@code style.css} is missing). Themes are ordered by the UTF-8 bytes of {@code <stylesheet>/style.css}.
 *
 * <p>A theme's files are every regular file under its directory, except those with a path segment starting with a dot.
 * A symbolic link is followed only when its target is inside the theme's directory (a theme directory, only when its
 * target is inside the root). The work is bounded by {@link Limits}: a theme over them is a problem, never an
 * exception. Nothing here throws for any input.
 */
final class ThemeIndexer {

    /** Where themes live inside the application and its dependencies. */
    static final String THEMES_PATH = "META-INF/quarkword/themes";

    static final String STYLE = "style.css";

    private static final List<String> SCREENSHOTS = List.of(
            "screenshot.png",
            "screenshot.gif",
            "screenshot.jpg",
            "screenshot.jpeg",
            "screenshot.webp",
            "screenshot.avif");

    private static final ObjectMapper JSON = new ObjectMapper().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    private static final int LISTED_NAMES = 20;

    /**
     * The bounds of the work on one theme.
     *
     * @param entries files and directories under one theme, and entries of one theme root or group directory
     * @param depth directory levels under a theme
     * @param jsonBytes size of a theme's {@code theme.json} or {@code quarkword-theme.json}
     */
    record Limits(int entries, int depth, long jsonBytes) {
        static final Limits DEFAULT = new Limits(20_000, 32, 4L * 1024 * 1024);
    }

    /**
     * What the build learnt.
     *
     * @param themes the valid themes in discovery order
     * @param problems each problem fails the build; each names the file it is about
     * @param warnings files left out of a theme, such as a link pointing outside it
     * @param defaultStylesheet the default theme, or {@code ""} when there are problems
     */
    record Result(List<IndexedTheme> themes, List<String> problems, List<String> warnings, String defaultStylesheet) {}

    /** The candidate themes of one root, read while the root is open. */
    record ScannedRoot(ThemeRoot root, List<Candidate> candidates, List<String> problems, List<String> warnings) {}

    /** A directory that is a theme, or a group directory without themes ({@code hasStyle} false). */
    record Candidate(
            ThemeRoot root,
            String stylesheet,
            String group,
            boolean hasStyle,
            Map<String, String> rawHeaders,
            List<String> files,
            List<Long> sizes,
            Set<String> directories,
            Optional<String> themeJson,
            Optional<String> declaration,
            List<String> problems) {

        String location() {
            return root.jar()
                    ? THEMES_PATH + "/" + stylesheet
                    : root.base()
                            .toAbsolutePath()
                            .normalize()
                            .resolve(stylesheet)
                            .toString();
        }

        String styleLocation() {
            return root.origin() + "/" + stylesheet + "/" + STYLE;
        }

        String header(String key) {
            return rawHeaders.getOrDefault(key, "");
        }

        boolean has(String file) {
            return files.contains(file);
        }

        /** {@code index.php}, or its Qute counterpart: what makes a directory a parent in the root or the group. */
        boolean hasClassicIndex() {
            return has("index.php") || has("qute/index.html");
        }

        boolean hasBlockIndex() {
            return has("templates/index.html") || has("block-templates/index.html");
        }
    }

    private ThemeIndexer() {}

    static Result index(List<ThemeRoot> roots, Optional<String> defaultTheme) {
        return index(roots, defaultTheme, Limits.DEFAULT);
    }

    static Result index(List<ThemeRoot> roots, Optional<String> defaultTheme, Limits limits) {
        List<ScannedRoot> scanned = new ArrayList<>();
        for (ThemeRoot root : roots) {
            scanned.add(scan(root, limits));
        }
        return resolve(scanned, defaultTheme);
    }

    /** Reads the candidate themes of a root. Never throws: a root that cannot be read is a problem. */
    static ScannedRoot scan(ThemeRoot root, Limits limits) {
        List<Candidate> candidates = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        try {
            scanRoot(root, limits, candidates, problems, warnings);
        } catch (IOException | RuntimeException e) {
            problems.add(root.origin() + ": the themes cannot be read: " + e);
        }
        return new ScannedRoot(root, candidates, problems, warnings);
    }

    private static void scanRoot(
            ThemeRoot root, Limits limits, List<Candidate> candidates, List<String> problems, List<String> warnings)
            throws IOException {
        Path base = root.base();
        if (!Files.isDirectory(base)) {
            problems.add(root.origin() + ": not a directory");
            return;
        }
        Path realBase = realPath(base);
        List<Path> entries = new ArrayList<>();
        if (!list(base, limits, entries)) {
            problems.add(root.origin() + ": more than " + limits.entries() + " entries");
            return;
        }
        for (Path entry : entries) {
            String name = name(entry);
            if (skipped(name) || !directoryInside(entry, name, realBase, root, warnings)) {
                continue;
            }
            if (Files.isRegularFile(entry.resolve(STYLE))) {
                candidates.add(theme(root, entry, name, null, limits, warnings));
                continue;
            }
            List<Path> subs = new ArrayList<>();
            if (!list(entry, limits, subs)) {
                problems.add(root.origin() + "/" + name + ": more than " + limits.entries() + " entries");
                continue;
            }
            boolean found = false;
            for (Path sub : subs) {
                String subName = name(sub);
                if (skipped(subName)
                        || !directoryInside(sub, name + "/" + subName, realBase, root, warnings)
                        || !Files.isRegularFile(sub.resolve(STYLE))) {
                    continue;
                }
                candidates.add(theme(root, sub, name + "/" + subName, name, limits, warnings));
                found = true;
            }
            if (!found) {
                candidates.add(new Candidate(
                        root,
                        name,
                        null,
                        false,
                        Map.of(),
                        List.of(),
                        List.of(),
                        Set.of(),
                        Optional.empty(),
                        Optional.empty(),
                        List.of()));
            }
        }
    }

    private static boolean skipped(String name) {
        return name.isEmpty() || name.startsWith(".") || name.equals("CVS");
    }

    /**
     * Whether entry (at relative, its path under the root) is a directory whose target stays inside the root; a link
     * out of it is left out with a warning.
     */
    private static boolean directoryInside(
            Path entry, String relative, Path realBase, ThemeRoot root, List<String> warnings) {
        if (!Files.isDirectory(entry)) {
            return false;
        }
        if (!Files.isSymbolicLink(entry)) {
            return true;
        }
        Path target = realPath(entry);
        if (target != null && realBase != null && target.startsWith(realBase)) {
            return true;
        }
        warnings.add(root.origin() + "/" + relative + ": left out, a link pointing outside the theme root");
        return false;
    }

    private static Candidate theme(
            ThemeRoot root, Path dir, String stylesheet, String group, Limits limits, List<String> warnings) {
        List<String> problems = new ArrayList<>();
        String where = root.origin() + "/" + stylesheet;
        Map<String, Long> found = new LinkedHashMap<>();
        Set<String> directories = new HashSet<>();
        try {
            walk(dir, where, limits, found, directories, problems, warnings);
        } catch (IOException | RuntimeException e) {
            problems.add(where + ": the theme cannot be read: " + e);
        }
        List<String> files = new ArrayList<>(found.keySet());
        sortByUtf8(files, name -> name);
        List<Long> sizes = new ArrayList<>(files.size());
        files.forEach(file -> sizes.add(found.get(file)));

        Map<String, String> raw = Map.of();
        boolean hasStyle = found.containsKey(STYLE);
        if (hasStyle) {
            byte[] head = read(dir.resolve(STYLE), FileHeaders.READ_LIMIT, where + "/" + STYLE, problems);
            raw = FileHeaders.read(head, ThemeHeaderValues.STYLE_HEADERS);
        }
        Optional<String> themeJson = Optional.empty();
        if (found.containsKey("theme.json")) {
            themeJson = jsonText(
                    dir.resolve("theme.json"), found.get("theme.json"), where + "/theme.json", limits, problems);
            themeJson.ifPresent(text -> requireObject(text, where + "/theme.json", problems));
            themeJson.ifPresent(text -> versionWarning(text, where + "/theme.json", warnings));
            themeJson.ifPresent(text -> fontSourceWarnings(text, where + "/theme.json", warnings));
        }
        for (String file : files) {
            if (file.startsWith("styles/") && file.toLowerCase(Locale.ROOT).endsWith(".json")) {
                variationText(dir.resolve(file), found.get(file), limits).ifPresent(text -> {
                    versionWarning(text, where + "/" + file, warnings);
                    fontSourceWarnings(text, where + "/" + file, warnings);
                });
            }
        }
        Optional<String> declaration = Optional.empty();
        if (found.containsKey("quarkword-theme.json")) {
            declaration = jsonText(
                    dir.resolve("quarkword-theme.json"),
                    found.get("quarkword-theme.json"),
                    where + "/quarkword-theme.json",
                    limits,
                    problems);
        }
        return new Candidate(
                root, stylesheet, group, hasStyle, raw, files, sizes, directories, themeJson, declaration, problems);
    }

    /**
     * Collects the regular files under dir (path to size) and the names of its own sub-directories. Links are followed
     * only into the theme's directory, and never into a directory they are already inside.
     */
    private static void walk(
            Path dir,
            String where,
            Limits limits,
            Map<String, Long> files,
            Set<String> directories,
            List<String> problems,
            List<String> warnings)
            throws IOException {
        Path realTheme = realPath(dir);
        record Level(Path dir, Path real, String prefix, int depth, List<Path> chain) {}
        Deque<Level> pending = new ArrayDeque<>();
        pending.push(new Level(dir, realTheme, "", 0, realTheme == null ? List.of() : List.of(realTheme)));
        int entries = 0;
        while (!pending.isEmpty()) {
            Level level = pending.pop();
            List<Path> children = new ArrayList<>();
            if (!list(level.dir(), limits, children)) {
                problems.add(where + ": more than " + limits.entries() + " files and directories");
                return;
            }
            for (Path child : children) {
                String name = name(child);
                if (name.isEmpty() || name.startsWith(".")) {
                    continue;
                }
                String relative = level.prefix() + name;
                if (++entries > limits.entries()) {
                    problems.add(where + ": more than " + limits.entries() + " files and directories");
                    return;
                }
                if (name.indexOf('\uFFFD') >= 0
                        && !Files.exists(level.dir().resolve(name), LinkOption.NOFOLLOW_LINKS)) {
                    warnings.add(where + "/" + relative + ": left out, its name is not UTF-8");
                    continue;
                }
                BasicFileAttributes attributes =
                        Files.readAttributes(child, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                Path real = level.real() == null ? null : level.real().resolve(name);
                if (attributes.isSymbolicLink()) {
                    real = realPath(child);
                    if (real == null) {
                        warnings.add(where + "/" + relative + ": left out, a link whose target does not exist");
                        continue;
                    }
                    if (realTheme == null || !real.startsWith(realTheme)) {
                        warnings.add(where + "/" + relative + ": left out, a link pointing outside the theme");
                        continue;
                    }
                    if (level.chain().contains(real)) {
                        warnings.add(where + "/" + relative + ": left out, a link to a directory it is inside");
                        continue;
                    }
                    attributes = Files.readAttributes(child, BasicFileAttributes.class);
                }
                if (attributes.isDirectory()) {
                    if (level.depth() + 1 > limits.depth()) {
                        problems.add(where + ": directories deeper than " + limits.depth() + " levels");
                        return;
                    }
                    if (level.depth() == 0) {
                        directories.add(name);
                    }
                    List<Path> chain = real == null ? level.chain() : append(level.chain(), real);
                    pending.push(new Level(child, real, relative + "/", level.depth() + 1, chain));
                } else if (attributes.isRegularFile()) {
                    files.put(relative, attributes.size());
                }
            }
        }
    }

    private static List<Path> append(List<Path> chain, Path dir) {
        List<Path> longer = new ArrayList<>(chain.size() + 1);
        longer.addAll(chain);
        longer.add(dir);
        return longer;
    }

    /**
     * Lists dir into entries, sorted by file name, so the index, its warnings and its problems come in the same order
     * on every filesystem; false when it holds more than the limit.
     */
    private static boolean list(Path dir, Limits limits, List<Path> entries) throws IOException {
        int start = entries.size();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
            for (Path entry : stream) {
                if (entries.size() >= limits.entries()) {
                    return false;
                }
                entries.add(entry);
            }
        }
        entries.subList(start, entries.size()).sort(Comparator.comparing(ThemeIndexer::name));
        return true;
    }

    private static String name(Path path) {
        Path file = path.getFileName();
        if (file == null) {
            return "";
        }
        String name = file.toString();
        return name.endsWith("/") ? name.substring(0, name.length() - 1) : name;
    }

    private static Path realPath(Path path) {
        try {
            return path.toRealPath();
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static byte[] read(Path file, int limit, String where, List<String> problems) {
        try (InputStream in = Files.newInputStream(file)) {
            return in.readNBytes(limit);
        } catch (IOException | RuntimeException e) {
            problems.add(where + ": cannot be read: " + e);
            return new byte[0];
        }
    }

    private static Optional<String> jsonText(Path file, long size, String where, Limits limits, List<String> problems) {
        if (size > limits.jsonBytes()) {
            problems.add(where + ": larger than " + limits.jsonBytes() + " bytes");
            return Optional.empty();
        }
        byte[] bytes = read(file, (int) limits.jsonBytes() + 1, where, problems);
        if (bytes.length > limits.jsonBytes()) {
            problems.add(where + ": larger than " + limits.jsonBytes() + " bytes");
            return Optional.empty();
        }
        return Optional.of(new String(bytes, StandardCharsets.UTF_8));
    }

    /**
     * Warns about a {@code theme.json} or style variation file that decodes, as PHP decodes it, to an object without a
     * {@code version} (or with a {@code null} one): WordPress reads such a file as holding nothing.
     */
    private static void versionWarning(String text, String where, List<String> warnings) {
        ThemeJsonFiles.Decoded decoded = ThemeJsonFiles.decode(text);
        if (decoded.warnings().isEmpty() && !PhpArrays.isSet(decoded.data().path("version"))) {
            warnings.add(where + ": no \"version\"; WordPress reads it as empty, so its settings and styles are not"
                    + " used.");
        }
    }

    /** The file extensions whose font sources WordPress prints, in the order it lists them. */
    private static final List<String> FONT_EXTENSIONS = List.of("woff2", "woff", "ttf", "eot", "otf");

    /**
     * Warns about each font face source of a {@code theme.json} or style variation file
     * ({@code settings.typography.fontFamilies[].fontFace[].src}, a text or a list of texts) that WordPress leaves out
     * of the font faces it prints: a source that is not a {@code data:} URL and whose extension (PHP's
     * {@code pathinfo} extension of the whole text, so a query string defeats it) is none of woff2, woff, ttf, eot
     * and otf. The source is quoted with its control characters escaped, so a theme file cannot forge log lines.
     */
    static void fontSourceWarnings(String text, String where, List<String> warnings) {
        ThemeJsonFiles.Decoded decoded = ThemeJsonFiles.decode(text);
        if (!decoded.warnings().isEmpty()) {
            return;
        }
        JsonNode families = decoded.data().path("settings").path("typography").path("fontFamilies");
        for (JsonNode family : containerValues(families)) {
            for (JsonNode face : containerValues(family.path("fontFace"))) {
                JsonNode src = face.path("src");
                List<JsonNode> sources = src.isTextual() ? List.of(src) : containerValues(src);
                for (JsonNode source : sources) {
                    if (!source.isTextual()) {
                        continue;
                    }
                    String url = source.textValue();
                    if (phpTrim(url).startsWith("data:") || FONT_EXTENSIONS.contains(pathExtension(url))) {
                        continue;
                    }
                    warnings.add(where + ": font face source \"" + escapeControls(url)
                            + "\" has no extension WordPress reads (woff2, woff, ttf, eot, otf); WordPress leaves it"
                            + " out");
                }
            }
        }
    }

    /** The values of a JSON list or object (a PHP array); none for anything else. */
    private static List<JsonNode> containerValues(JsonNode node) {
        if (!node.isArray() && !node.isObject()) {
            return List.of();
        }
        List<JsonNode> values = new ArrayList<>();
        node.elements().forEachRemaining(values::add);
        return values;
    }

    /**
     * PHP's {@code pathinfo($url, PATHINFO_EXTENSION)}: the text after the last dot of the last part of the path
     * (trailing slashes ignored); {@code ""} when that part has no dot.
     */
    static String pathExtension(String url) {
        int end = url.length();
        while (end > 0 && url.charAt(end - 1) == '/') {
            end--;
        }
        int start = url.lastIndexOf('/', end - 1) + 1;
        int dot = url.lastIndexOf('.', end - 1);
        return dot < start ? "" : url.substring(dot + 1, end);
    }

    /** PHP's {@code trim}: space, tab, line feed, carriage return, NUL and vertical tab removed from both ends. */
    private static String phpTrim(String text) {
        int start = 0;
        int end = text.length();
        while (start < end && trimmed(text.charAt(start))) {
            start++;
        }
        while (end > start && trimmed(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(start, end);
    }

    private static boolean trimmed(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\0' || c == '\u000B';
    }

    /**
     * {@code text} with its control characters escaped for one log line: line feed, carriage return and tab as a
     * backslash followed by {@code n}, {@code r} or {@code t}; every other C0 control, DEL, the C1 controls and the
     * line and paragraph separators as a backslash, {@code u} and four upper-case hexadecimal digits.
     */
    static String escapeControls(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20 || (c >= 0x7F && c <= 0x9F) || c == '\u2028' || c == '\u2029') {
                        out.append(String.format(Locale.ROOT, "\\u%04X", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.toString();
    }

    /** A style variation file's text, when it is within the size bound and can be read; never a problem. */
    private static Optional<String> variationText(Path file, long size, Limits limits) {
        if (size > limits.jsonBytes()) {
            return Optional.empty();
        }
        try (InputStream in = Files.newInputStream(file)) {
            byte[] bytes = in.readNBytes((int) limits.jsonBytes() + 1);
            return bytes.length > limits.jsonBytes()
                    ? Optional.empty()
                    : Optional.of(new String(bytes, StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            return Optional.empty();
        }
    }

    private static void requireObject(String text, String where, List<String> problems) {
        try {
            JsonNode node = JSON.readTree(text);
            if (node == null || !node.isObject()) {
                problems.add(where + ": not a JSON object");
            }
        } catch (IOException | RuntimeException e) {
            String reason = e instanceof JsonProcessingException json ? json.getOriginalMessage() : e.toString();
            problems.add(where + ": not a JSON object (" + reason + ")");
        }
    }

    /** Checks every candidate of every root together: duplicates, parents, indexes, and the default theme. */
    static Result resolve(List<ScannedRoot> roots, Optional<String> defaultTheme) {
        List<String> problems = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        List<Candidate> all = new ArrayList<>();
        for (ScannedRoot root : roots) {
            problems.addAll(root.problems());
            warnings.addAll(root.warnings());
            all.addAll(root.candidates());
        }
        sortByUtf8(all, candidate -> candidate.stylesheet() + "/" + STYLE);
        Map<String, List<Candidate>> byStylesheet = new LinkedHashMap<>();
        for (Candidate candidate : all) {
            byStylesheet
                    .computeIfAbsent(candidate.stylesheet(), key -> new ArrayList<>())
                    .add(candidate);
        }
        Map<Candidate, Resolution> resolutions = new IdentityHashMap<>();
        for (Candidate candidate : all) {
            if (byStylesheet.get(candidate.stylesheet()).size() == 1
                    && candidate.problems().isEmpty()
                    && candidate.hasStyle()) {
                resolutions.put(candidate, resolution(candidate, byStylesheet));
            }
        }
        List<IndexedTheme> themes = new ArrayList<>();
        for (Candidate candidate : all) {
            List<Candidate> same = byStylesheet.get(candidate.stylesheet());
            if (same.size() > 1) {
                if (same.get(0) == candidate) {
                    List<String> places = new ArrayList<>();
                    same.forEach(each -> places.add(each.styleLocation()));
                    problems.add("The theme " + candidate.stylesheet() + " is installed more than once: "
                            + String.join(", ", places));
                }
                continue;
            }
            if (!candidate.problems().isEmpty()) {
                problems.addAll(candidate.problems());
                continue;
            }
            if (!candidate.hasStyle()) {
                problems.add(candidate.styleLocation() + ": Stylesheet is missing.");
                continue;
            }
            Resolution own = resolutions.get(candidate);
            if (own.error() != null) {
                problems.add(own.error());
                continue;
            }
            Candidate parent = own.parent();
            String template = candidate.stylesheet();
            if (parent != null) {
                Resolution ofParent = resolutions.get(parent);
                if (ofParent == null || ofParent.error() != null) {
                    // WordPress gives the child no error of its own; the parent's problem fails the build.
                    continue;
                }
                if (ofParent.parent() != null) {
                    problems.add(candidate.styleLocation() + ": The \"" + parent.stylesheet()
                            + "\" theme is not a valid parent theme.");
                    continue;
                }
                template = parent.stylesheet();
            }
            themes.add(indexed(candidate, template, parent));
        }
        termSlugWarnings(themes, warnings);
        String chosen = "";
        if (problems.isEmpty()) {
            chosen = chooseDefault(themes, defaultTheme, problems);
        }
        return new Result(List.copyOf(themes), List.copyOf(problems), List.copyOf(warnings), chosen);
    }

    /**
     * How a theme's {@code Template} header resolves: a parent, no parent (a standalone theme), or WordPress's error.
     *
     * @param parent the parent theme, or null for a standalone theme or an error
     * @param error the problem, or null
     */
    private record Resolution(Candidate parent, String error) {}

    private static Resolution resolution(Candidate candidate, Map<String, List<Candidate>> byStylesheet) {
        String header = candidate.header("Template");
        if (header.isEmpty()) {
            if (!candidate.hasClassicIndex() && !candidate.hasBlockIndex()) {
                return new Resolution(
                        null,
                        candidate.styleLocation() + ": Template is missing. Standalone themes need to have a"
                                + " templates/index.html or index.php template file. Child themes need to have a"
                                + " Template header in the style.css stylesheet.");
            }
            return new Resolution(null, null);
        }
        if (header.equals(candidate.stylesheet())) {
            return new Resolution(null, selfParent(candidate));
        }
        Candidate parent = parent(candidate, header, byStylesheet);
        if (parent == null) {
            return new Resolution(
                    null,
                    candidate.styleLocation() + ": The parent theme is missing. Please install the \"" + header
                            + "\" parent theme.");
        }
        // A theme in a group naming its own folder resolves to itself: WordPress keeps it as a standalone theme.
        return parent == candidate ? new Resolution(null, null) : new Resolution(parent, null);
    }

    private static String selfParent(Candidate candidate) {
        return candidate.styleLocation()
                + ": The theme defines itself as its parent theme. Please check the Template header.";
    }

    /**
     * WordPress's parent lookup: the directory named by the header in the child's own root when it has an index, then
     * the one beside the child in its group, then any directory discovery found under exactly that name (a broken one
     * included).
     */
    private static Candidate parent(Candidate child, String header, Map<String, List<Candidate>> byStylesheet) {
        Candidate inRoot = inRoot(child, header, byStylesheet);
        if (inRoot != null && inRoot.hasClassicIndex()) {
            return inRoot;
        }
        if (child.group() != null) {
            Candidate beside = inRoot(child, child.group() + "/" + header, byStylesheet);
            if (beside != null && beside.hasClassicIndex()) {
                return beside;
            }
        }
        List<Candidate> named = byStylesheet.get(header);
        if (named != null) {
            return named.get(0);
        }
        return null;
    }

    private static Candidate inRoot(Candidate child, String stylesheet, Map<String, List<Candidate>> byStylesheet) {
        for (Candidate candidate : byStylesheet.getOrDefault(stylesheet, List.of())) {
            if (candidate.root() == child.root() && candidate.hasStyle()) {
                return candidate;
            }
        }
        return null;
    }

    private static IndexedTheme indexed(Candidate candidate, String template, Candidate parent) {
        boolean oldFolders = candidate.directories().contains("block-templates")
                || candidate.directories().contains("block-template-parts");
        boolean block = candidate.hasBlockIndex() || (parent != null && parent.hasBlockIndex());
        Optional<String> screenshot = Optional.empty();
        for (String name : SCREENSHOTS) {
            if (candidate.has(name)) {
                screenshot = Optional.of(name);
                break;
            }
        }
        RecordedTheme theme = new RecordedTheme(
                candidate.stylesheet(),
                template,
                candidate.rawHeaders(),
                candidate.root().jar(),
                candidate.location(),
                candidate.files(),
                candidate.sizes(),
                oldFolders ? "block-templates" : "templates",
                oldFolders ? "block-template-parts" : "parts",
                block,
                candidate.themeJson(),
                candidate.declaration(),
                screenshot);
        return new IndexedTheme(theme, candidate.styleLocation());
    }

    /**
     * Warns about installed themes whose stylesheets give one {@code wp_theme} term slug: WordPress looks a theme's
     * term up by that slug, so their saved templates, template parts and global styles share one term and one of
     * them never finds its own.
     */
    private static void termSlugWarnings(List<IndexedTheme> themes, List<String> warnings) {
        Map<String, List<String>> bySlug = new LinkedHashMap<>();
        for (IndexedTheme indexed : themes) {
            String stylesheet = indexed.theme().stylesheet();
            bySlug.computeIfAbsent(SanitizeTitle.of(stylesheet), slug -> new ArrayList<>())
                    .add(stylesheet);
        }
        bySlug.forEach((slug, stylesheets) -> {
            if (stylesheets.size() > 1) {
                String named = String.join(", ", stylesheets.subList(0, stylesheets.size() - 1)) + " and "
                        + stylesheets.get(stylesheets.size() - 1);
                warnings.add("The themes " + named + " share the theme term slug \"" + slug
                        + "\": WordPress files the saved templates, template parts and global styles of each under one"
                        + " term, so one of them never finds its own; rename all but one theme's folder.");
            }
        });
    }

    private static String chooseDefault(List<IndexedTheme> themes, Optional<String> configured, List<String> problems) {
        List<String> names = new ArrayList<>();
        themes.forEach(theme -> names.add(theme.theme().stylesheet()));
        if (configured.isPresent()) {
            if (names.contains(configured.get())) {
                return configured.get();
            }
            problems.add("quarkword.theme.default is \"" + configured.get() + "\", which names no installed theme"
                    + " (installed: " + listed(names) + ")");
            return "";
        }
        if (names.size() == 1) {
            return names.get(0);
        }
        if (names.isEmpty()) {
            problems.add("No theme is installed: add one under " + THEMES_PATH + "/ in the application or a"
                    + " dependency, or a directory of themes to quarkword.theme.directories");
        } else {
            problems.add(names.size() + " themes are installed (" + listed(names)
                    + "): set quarkword.theme.default to the one sites use by default");
        }
        return "";
    }

    private static String listed(List<String> names) {
        if (names.isEmpty()) {
            return "none";
        }
        if (names.size() <= LISTED_NAMES) {
            return String.join(", ", names);
        }
        return String.join(", ", names.subList(0, LISTED_NAMES)) + " and " + (names.size() - LISTED_NAMES) + " more";
    }

    private static <T> void sortByUtf8(List<T> list, Function<T, String> key) {
        Map<T, byte[]> bytes = new IdentityHashMap<>();
        list.forEach(item -> bytes.put(item, key.apply(item).getBytes(StandardCharsets.UTF_8)));
        list.sort(Comparator.comparing(bytes::get, Arrays::compareUnsigned));
    }
}
