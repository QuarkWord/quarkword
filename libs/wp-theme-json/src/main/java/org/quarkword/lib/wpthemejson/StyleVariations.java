package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** A theme's style variation files as WordPress lists them. */
public final class StyleVariations {

    private StyleVariations() {}

    /**
     * {@code WP_Theme_JSON_Resolver::get_style_variations()}, both scopes in one list: the child theme's files, then
     * the parent theme's files whose name (the last part of the path) no child file has, sorted by their full path
     * ({@code <prefix>/styles/<path>}, compared byte by byte); each file decoded as the resolver decodes a theme file
     * ({@link ThemeJsonFiles#decode}), constructed for the theme origin and returned as raw data, with the file's name
     * without {@code .json} as the title when the title is missing or empty. A variation whose file sets
     * {@code blockTypes} is a block style partial (even when construction drops it, as for a file without
     * {@code version}). The caller lists every file below {@code styles/}, at any depth,
     * whose name ends in {@code .json} in any letter case; {@code parent} is empty for a theme without a parent.
     *
     * @param childPrefix the child theme's folder as WordPress names it, for the sort
     * @param parentPrefix the parent theme's folder, for the sort
     */
    public static List<StyleVariation> list(
            ThemeJsonEnvironment environment,
            List<VariationFile> child,
            List<VariationFile> parent,
            String childPrefix,
            String parentPrefix) {
        Objects.requireNonNull(environment, "environment");
        Objects.requireNonNull(child, "child");
        Objects.requireNonNull(parent, "parent");
        Objects.requireNonNull(childPrefix, "childPrefix");
        Objects.requireNonNull(parentPrefix, "parentPrefix");
        Set<String> childNames = new HashSet<>();
        List<Entry> entries = new ArrayList<>();
        for (VariationFile file : child) {
            childNames.add(name(file.path()));
            entries.add(new Entry(fullPath(childPrefix, file.path()), file));
        }
        for (VariationFile file : parent) {
            if (!childNames.contains(name(file.path()))) {
                entries.add(new Entry(fullPath(parentPrefix, file.path()), file));
            }
        }
        entries.sort((a, b) -> Arrays.compareUnsigned(a.sortKey, b.sortKey));
        List<StyleVariation> out = new ArrayList<>();
        for (Entry entry : entries) {
            JsonNode decoded = ThemeJsonFiles.decode(entry.file.text()).data();
            ObjectNode data =
                    (ObjectNode) environment.create(decoded, Origin.THEME).rawData();
            if (PhpArrays.isEmpty(PhpArrays.get(data, "title"))) {
                data.put("title", baseName(entry.file.path()));
            }
            JsonNode title = data.get("title");
            out.add(new StyleVariation(
                    entry.file.path(),
                    title.isContainerNode() ? "" : PhpArrays.toPhpString(title),
                    data,
                    // the scope is read from the file, before construction (which empties a file without version)
                    PhpArrays.isSet(PhpArrays.get(decoded, "blockTypes"))));
        }
        return out;
    }

    /** The last part of a path. */
    static String name(String path) {
        int slash = path.lastIndexOf('/');
        return slash < 0 ? path : path.substring(slash + 1);
    }

    /** PHP's {@code basename($path, '.json')}: the name without a {@code .json} ending (not when that is all). */
    static String baseName(String path) {
        String name = name(path);
        return name.endsWith(".json") && name.length() > ".json".length()
                ? name.substring(0, name.length() - ".json".length())
                : name;
    }

    private static String fullPath(String prefix, String path) {
        return prefix + "/styles/" + path;
    }

    private record Entry(byte[] sortKey, VariationFile file) {

        Entry(String fullPath, VariationFile file) {
            this(fullPath.getBytes(StandardCharsets.UTF_8), file);
        }
    }
}
