package org.quarkword.theme;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import org.quarkword.core.theme.ThemeInfo;
import org.quarkword.core.theme.ThemeSupportSet;

/**
 * One installed theme as the running application has it: its {@code style.css} values, its declaration, its supports
 * (with its parent's, as WordPress has them when the theme is active), its own {@code theme.json} and its indexed
 * files. Made once when the application starts; it never changes.
 */
public final class InstalledTheme {

    /** The longest path the file system resolves; a longer name does not exist. */
    static final int PATH_MAX = 4096;

    private final ThemeInfo info;
    private final ThemeDeclaration declaration;
    private final ThemeSupportSet supports;
    private final OptionalInt contentWidth;
    private final Optional<JsonNode> themeJson;
    private final String templatesFolder;
    private final String partsFolder;
    private final Map<String, ThemeFile> files;
    private final Set<String> directories;

    InstalledTheme(
            ThemeInfo info,
            ThemeDeclaration declaration,
            ThemeSupportSet supports,
            OptionalInt contentWidth,
            Optional<JsonNode> themeJson,
            String templatesFolder,
            String partsFolder,
            List<ThemeFile> files) {
        this.info = info;
        this.declaration = declaration;
        this.supports = supports;
        this.contentWidth = contentWidth;
        this.themeJson = themeJson.map(JsonNode::deepCopy);
        this.templatesFolder = templatesFolder;
        this.partsFolder = partsFolder;
        Map<String, ThemeFile> byPath = new LinkedHashMap<>();
        Set<String> dirs = new HashSet<>();
        for (ThemeFile file : files) {
            byPath.put(file.path(), file);
            String path = file.path();
            for (int slash = path.indexOf('/'); slash > 0; slash = path.indexOf('/', slash + 1)) {
                dirs.add(path.substring(0, slash));
            }
        }
        this.files = Collections.unmodifiableMap(byPath);
        this.directories = Set.copyOf(dirs);
    }

    /** The theme as WordPress's {@code WP_Theme} answers it. */
    public ThemeInfo info() {
        return info;
    }

    /** WordPress's {@code get_stylesheet()} for this theme: its directory name. */
    public String stylesheet() {
        return info.stylesheet();
    }

    /** WordPress's {@code get_template()} for this theme: its parent's stylesheet, or its own without a parent. */
    public String template() {
        return info.template();
    }

    /** The theme's own {@code quarkword-theme.json}, or {@link ThemeDeclaration#NONE} without one. */
    public ThemeDeclaration declaration() {
        return declaration;
    }

    /**
     * The theme supports WordPress has while this theme is active: the theme's declaration and its parent's, applied
     * in WordPress's order. Made once when the application starts.
     */
    public ThemeSupportSet supports() {
        return supports;
    }

    /** The content width the theme declares, else the one its parent declares. */
    public OptionalInt contentWidth() {
        return contentWidth;
    }

    /** The theme's own {@code theme.json}, not merged with its parent's or WordPress's; a copy. */
    public Optional<JsonNode> themeJson() {
        return themeJson.map(JsonNode::deepCopy);
    }

    /** The folder of the theme's block templates: {@code templates}, or {@code block-templates} in older themes. */
    public String templatesFolder() {
        return templatesFolder;
    }

    /** The folder of the theme's template parts: {@code parts}, or {@code block-template-parts} in older themes. */
    public String partsFolder() {
        return partsFolder;
    }

    /**
     * The theme's own indexed file at {@code path} (every leading {@code /} dropped, as WordPress's
     * {@code get_file_path} drops them); empty for any other name, also one with {@code .} or {@code ..} segments.
     */
    public Optional<ThemeFile> file(String path) {
        if (path == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(files.get(withoutLeadingSlashes(path)));
    }

    /**
     * The theme's own indexed files under {@code folder}, at any depth, in index order (by the UTF-8 bytes of their
     * paths). Leading and trailing {@code /} of the folder are ignored; an empty folder lists every file.
     */
    public List<ThemeFile> files(String folder) {
        String name = folder == null ? "" : trimSlashes(folder);
        if (name.isEmpty()) {
            return List.copyOf(files.values());
        }
        String prefix = name + "/";
        List<ThemeFile> under = new ArrayList<>();
        for (Map.Entry<String, ThemeFile> entry : files.entrySet()) {
            if (entry.getKey().startsWith(prefix)) {
                under.add(entry.getValue());
            }
        }
        return List.copyOf(under);
    }

    /**
     * Whether {@code name} (leading {@code /} already dropped) names a file or directory of this theme as the file
     * system resolves it: {@code .} and empty segments stay where they are, {@code ..} goes up, and each of them needs
     * the path before it to be a directory. A name leaving the theme names nothing here, and so does a name longer
     * than the file system takes ({@value #PATH_MAX} characters) or holding a NUL.
     */
    boolean exists(String name) {
        Optional<List<String>> resolved = resolve(name);
        return resolved.isPresent()
                && (directory(resolved.get()) || files.containsKey(String.join("/", resolved.get())));
    }

    /**
     * The indexed file that {@code name} (leading {@code /} already dropped) names as the file system resolves it, by
     * the rule of {@link #exists}, when it lies under the theme's folder {@code folder}; empty when the name leaves
     * that folder, names a directory or nothing, or is longer than {@value #PATH_MAX} characters or holds a NUL, and
     * for a null folder or name.
     */
    public Optional<ThemeFile> resolvedFile(String folder, String name) {
        if (folder == null || name == null) {
            return Optional.empty();
        }
        String prefix = folder + "/";
        return resolve(name)
                .map(path -> String.join("/", path))
                .filter(path -> path.startsWith(prefix))
                .map(files::get);
    }

    /**
     * The segments of the path {@code name} resolves to by the rule of {@link #exists}, without checking that its last
     * segment exists; empty when a step of the resolution fails.
     */
    private Optional<List<String>> resolve(String name) {
        if (name.length() > PATH_MAX || name.indexOf('\u0000') >= 0) {
            return Optional.empty();
        }
        List<String> stack = new ArrayList<>();
        String[] segments = name.split("/", -1);
        for (int i = 0; i < segments.length; i++) {
            String segment = segments[i];
            if (segment.isEmpty() || segment.equals(".")) {
                if (!directory(stack)) {
                    return Optional.empty();
                }
            } else if (segment.equals("..")) {
                if (!directory(stack) || stack.isEmpty()) {
                    return Optional.empty();
                }
                stack.remove(stack.size() - 1);
            } else {
                stack.add(segment);
            }
        }
        return Optional.of(stack);
    }

    private boolean directory(List<String> stack) {
        return stack.isEmpty() || directories.contains(String.join("/", stack));
    }

    static String withoutLeadingSlashes(String path) {
        int start = 0;
        while (start < path.length() && path.charAt(start) == '/') {
            start++;
        }
        return path.substring(start);
    }

    private static String trimSlashes(String path) {
        String rest = withoutLeadingSlashes(path);
        int end = rest.length();
        while (end > 0 && rest.charAt(end - 1) == '/') {
            end--;
        }
        return rest.substring(0, end);
    }

    @Override
    public String toString() {
        return "InstalledTheme[" + info.stylesheet() + "]";
    }
}
