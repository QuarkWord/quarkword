package org.quarkword.testing.wprestparity;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * The requests WordPress's edit screen preloads for the block editor, as WordPress lists them (Part G fact v08: the
 * paths verbatim, parameters unsorted, no {@code _locale}): WordPress's side takes the list its own edit screen builds
 * for the post and the caller (the setup operation {@code editor_settings}) and sends each entry as the caller, keeping
 * the 200s; QuarkWord's side asks its editor route, whose map the parity run compares key by key.
 */
public final class EditorPreloadPaths {

    /** The editor route both sides address: {@code /wp-json/quarkword/v1/editor/<type>/<id>}. */
    public static final String EDITOR_ROUTE = "/wp-json/quarkword/v1/editor/";

    /** The key of the map holding the OPTIONS entries. */
    public static final String OPTIONS = "OPTIONS";

    /** One preloaded request: its method ({@code GET} or {@code OPTIONS}) and its path, the map's key. */
    public record Entry(String method, String path) {
        public Entry {
            Objects.requireNonNull(method, "method");
            Objects.requireNonNull(path, "path");
        }

        public boolean options() {
            return method.equals(OPTIONS);
        }
    }

    /** The post an editor target names: its type and its id. */
    public record Target(String type, long id) {}

    private EditorPreloadPaths() {}

    /**
     * The entries of WordPress's preload list, in its order: each element a path (a {@code GET}) or a
     * {@code [path, method]} pair; anything else is refused.
     */
    public static List<Entry> fromWordPress(JsonNode paths) {
        if (paths == null || !paths.isArray()) {
            throw new IllegalArgumentException("the preload list is not a list: " + paths);
        }
        List<Entry> entries = new ArrayList<>();
        for (JsonNode path : paths) {
            if (path.isTextual()) {
                entries.add(get(path.textValue()));
            } else if (path.isArray()
                    && path.size() == 2
                    && path.get(0).isTextual()
                    && path.get(1).isTextual()) {
                entries.add(new Entry(path.get(1).textValue(), path.get(0).textValue()));
            } else {
                throw new IllegalArgumentException("a preload entry is neither a path nor [path, method]: " + path);
            }
        }
        return List.copyOf(entries);
    }

    /**
     * The top-level keys of the map the entries produce when every answer is 200: the GET paths in order, with the
     * single {@code OPTIONS} key where the first OPTIONS entry falls.
     */
    public static List<String> keys(List<Entry> entries) {
        List<String> keys = new ArrayList<>();
        for (Entry entry : entries) {
            if (entry.options()) {
                if (!keys.contains(OPTIONS)) {
                    keys.add(OPTIONS);
                }
            } else {
                keys.add(entry.path());
            }
        }
        return List.copyOf(keys);
    }

    /** The keys under {@code OPTIONS}: the OPTIONS paths in order. */
    public static List<String> optionsKeys(List<Entry> entries) {
        List<String> keys = new ArrayList<>();
        for (Entry entry : entries) {
            if (entry.options()) {
                keys.add(entry.path());
            }
        }
        return List.copyOf(keys);
    }

    /** The REST base of a post type both sides register. */
    public static String restBase(String type) {
        return switch (type) {
            case "post" -> "posts";
            case "page" -> "pages";
            case "attachment" -> "media";
            case "wp_block" -> "blocks";
            case "book" -> "books";
            default -> type;
        };
    }

    /** The editor route's target for a post of {@code type} named by {@code post}, an id or a ref in braces. */
    public static String editorTarget(String type, String post) {
        return EDITOR_ROUTE + type + "/" + post;
    }

    /** Whether a request target is the editor route (a preload comparison). */
    public static boolean isEditorTarget(String target) {
        return target.startsWith(EDITOR_ROUTE);
    }

    /** The type and id an editor target names, once its ref is resolved; empty for any other target. */
    public static Optional<Target> parse(String target) {
        if (!isEditorTarget(target)) {
            return Optional.empty();
        }
        String rest = target.substring(EDITOR_ROUTE.length());
        int slash = rest.indexOf('/');
        if (slash <= 0 || slash == rest.length() - 1) {
            return Optional.empty();
        }
        String id = rest.substring(slash + 1);
        for (int i = 0; i < id.length(); i++) {
            if (id.charAt(i) < '0' || id.charAt(i) > '9') {
                return Optional.empty();
            }
        }
        if (id.length() > 18) {
            return Optional.empty();
        }
        return Optional.of(new Target(rest.substring(0, slash), Long.parseLong(id)));
    }

    private static Entry get(String path) {
        return new Entry("GET", path);
    }
}
