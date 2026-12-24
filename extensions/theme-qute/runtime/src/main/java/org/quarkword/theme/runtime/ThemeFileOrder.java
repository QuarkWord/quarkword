package org.quarkword.theme.runtime;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * How WordPress walks a theme folder ({@code WP_Theme::scandir}): the entries of each folder by name, byte by byte, a
 * sub-folder's files where the folder's name sorts, and the folders {@code CVS}, {@code node_modules}, {@code vendor}
 * and {@code bower_components} never looked into. Dot-named files and folders are never indexed.
 */
public final class ThemeFileOrder {

    /** The folders WordPress never looks into for theme files. */
    public static final Set<String> SKIPPED = Set.of("CVS", "node_modules", "vendor", "bower_components");

    /** Theme paths (relative, with {@code /}) in WordPress's order: folder by folder, by the bytes of each name. */
    public static final Comparator<String> PATHS =
            Comparator.comparing(ThemeFileOrder::segments, ThemeFileOrder::compare);

    private ThemeFileOrder() {}

    /** Whether a folder of {@code path} (relative to the folder walked, with {@code /}) is one WordPress skips. */
    public static boolean inSkippedFolder(String path) {
        String[] segments = path.split("/", -1);
        for (int i = 0; i < segments.length - 1; i++) {
            if (SKIPPED.contains(segments[i])) {
                return true;
            }
        }
        return false;
    }

    /** The names of a path, each as UTF-8 bytes. */
    public static List<byte[]> segments(String path) {
        List<byte[]> names = new ArrayList<>();
        for (String name : path.split("/", -1)) {
            names.add(name.getBytes(StandardCharsets.UTF_8));
        }
        return names;
    }

    /** Folder by folder, by the bytes of each name; a shorter path first when one is the start of the other. */
    public static int compare(List<byte[]> a, List<byte[]> b) {
        for (int i = 0; i < Math.min(a.size(), b.size()); i++) {
            int order = Arrays.compareUnsigned(a.get(i), b.get(i));
            if (order != 0) {
                return order;
            }
        }
        return Integer.compare(a.size(), b.size());
    }
}
