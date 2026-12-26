package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * QuarkWord's guard against CSS injection through the user's styles, a deliberate difference from WordPress applied
 * when the user origin is read (so imported and unfiltered saves are covered too). WordPress prints the user's values
 * as stored, and its content filter lets through a value whose first part is safe, so a colour such as
 * {@code red;}body{display:none} adds a page-wide rule. The guard removes every user-origin value whose text holds
 * {@code ;}, <code>{</code>, <code>}</code> or {@code </}, except custom CSS ({@code css}), which is CSS by design and
 * is removed only when it holds {@code </}. Font sources and family names, which WordPress prints unescaped inside
 * {@code url('...')} and the {@code @font-face} rule, are also removed when they hold {@code '}, {@code )},
 * {@code "} or a backslash. Documents of the other origins are returned unchanged: theme files are trusted, as in
 * WordPress.
 */
public final class UserOriginGuard {

    private static final String CSS = "css";
    private static final String CLOSING_TAG = "</";

    private UserOriginGuard() {}

    /**
     * The user origin without its CSS-injecting values: a preset item holding such a text anywhere is dropped whole
     * (from the root settings and each block's settings, its presets keyed by origin); any other settings value holding
     * one ({@code custom} values and keys, layout sizes, every other text) is removed; every style value holding one
     * (declaration values, indirect values such as the block gap, {@code ref} paths) is removed; a style's
     * {@code css} text is removed only when it holds {@code </}; in each font family, a {@code name} or
     * {@code fontFamily} text holding {@code '}, {@code )}, {@code "} or a backslash is removed, and so is each face's
     * {@code src} text (or text entry of a {@code src} list or object) holding one. A document of another origin is
     * returned as it is.
     */
    public static ThemeJson apply(ThemeJson userOrigin) {
        Objects.requireNonNull(userOrigin, "userOrigin");
        if (userOrigin.origin() != Origin.CUSTOM) {
            return userOrigin;
        }
        JsonNode data = userOrigin.rawData();
        if (data.isObject()) {
            ObjectNode document = (ObjectNode) data;
            JsonNode settings = document.get("settings");
            if (settings != null && settings.isObject()) {
                settingsNode((ObjectNode) settings);
                JsonNode blocks = settings.get("blocks");
                if (blocks != null && blocks.isObject()) {
                    for (JsonNode block : blocks) {
                        if (block.isObject()) {
                            settingsNode((ObjectNode) block);
                        }
                    }
                }
            }
            JsonNode styles = document.get("styles");
            if (styles != null && PhpArrays.isArray(styles)) {
                removeInjecting(styles, List.of(), true);
            }
        }
        return new ThemeJson(userOrigin.environment(), userOrigin.origin(), data, userOrigin.warnings());
    }

    /**
     * Whether a text value is removed: custom CSS in the styles only when it could close the style element it is
     * printed in, any other text when it holds one of the four delimiters.
     */
    private static boolean removed(Map.Entry<String, JsonNode> entry, boolean cssFields) {
        String text = entry.getValue().textValue();
        return cssFields && CSS.equals(entry.getKey()) ? text.contains(CLOSING_TAG) : injects(text);
    }

    /** True for a text that could end a declaration, a rule or the style element it is printed in. */
    static boolean injects(String text) {
        return text.indexOf(';') >= 0 || text.indexOf('{') >= 0 || text.indexOf('}') >= 0 || text.contains(CLOSING_TAG);
    }

    /** One settings node: preset items holding an injecting text dropped, then every other injecting value. */
    private static void settingsNode(ObjectNode settings) {
        List<JsonNode> presetLists = new ArrayList<>();
        for (String[] kind : Sanitizer.PRESETS) {
            JsonNode presets = PhpArrays.getPath(settings, kind);
            if (!PhpArrays.isArray(presets)) {
                continue;
            }
            // a built document holds its presets keyed by origin
            for (JsonNode list : presets) {
                if (PhpArrays.isArray(list)) {
                    dropInjectingItems(list);
                    if (kind[1].equals("fontFamilies")) {
                        list.forEach(UserOriginGuard::fontFamily);
                    }
                    presetLists.add(list);
                }
            }
        }
        List<JsonNode> skip = new ArrayList<>(presetLists);
        JsonNode blocks = settings.get("blocks");
        if (blocks != null) {
            skip.add(blocks);
        }
        removeInjecting(settings, skip, false);
    }

    /**
     * True for a font source or family name that could end the {@code url('...')} or name it is printed in, open a
     * CSS string or escape the closing quote.
     */
    static boolean breaksFontText(String text) {
        return text.indexOf('\'') >= 0 || text.indexOf(')') >= 0 || text.indexOf('"') >= 0 || text.indexOf('\\') >= 0;
    }

    /** One font family: its name texts and its faces' source texts that break out of their place removed. */
    private static void fontFamily(JsonNode family) {
        if (!family.isObject()) {
            return;
        }
        ObjectNode object = (ObjectNode) family;
        for (String key : List.of("name", "fontFamily")) {
            JsonNode value = object.get(key);
            if (value != null && value.isTextual() && breaksFontText(value.textValue())) {
                object.remove(key);
            }
        }
        JsonNode faces = object.get("fontFace");
        if (faces == null || !PhpArrays.isArray(faces)) {
            return;
        }
        for (JsonNode face : faces) {
            if (!face.isObject()) {
                continue;
            }
            JsonNode src = face.get("src");
            if (src == null) {
                continue;
            }
            if (src.isTextual()) {
                if (breaksFontText(src.textValue())) {
                    ((ObjectNode) face).remove("src");
                }
            } else if (src.isArray()) {
                ArrayNode entries = (ArrayNode) src;
                for (int i = entries.size() - 1; i >= 0; i--) {
                    if (entries.get(i).isTextual()
                            && breaksFontText(entries.get(i).textValue())) {
                        entries.remove(i);
                    }
                }
            } else if (src.isObject()) {
                for (Iterator<Map.Entry<String, JsonNode>> it = src.fields(); it.hasNext(); ) {
                    JsonNode entry = it.next().getValue();
                    if (entry.isTextual() && breaksFontText(entry.textValue())) {
                        it.remove();
                    }
                }
            }
        }
    }

    /** Removes each item of a preset list that holds an injecting text, in a key or a value, at any depth. */
    private static void dropInjectingItems(JsonNode list) {
        if (list.isArray()) {
            ArrayNode items = (ArrayNode) list;
            for (int i = items.size() - 1; i >= 0; i--) {
                if (holdsInjecting(items.get(i))) {
                    items.remove(i);
                }
            }
        } else {
            for (Iterator<Map.Entry<String, JsonNode>> it = list.fields(); it.hasNext(); ) {
                if (holdsInjecting(it.next().getValue())) {
                    it.remove();
                }
            }
        }
    }

    private static boolean holdsInjecting(JsonNode tree) {
        Deque<JsonNode> work = new ArrayDeque<>();
        work.push(tree);
        while (!work.isEmpty()) {
            JsonNode node = work.pop();
            if (node.isTextual() && injects(node.textValue())) {
                return true;
            }
            if (node.isObject()) {
                for (Iterator<Map.Entry<String, JsonNode>> it = node.fields(); it.hasNext(); ) {
                    Map.Entry<String, JsonNode> e = it.next();
                    if (injects(e.getKey())) {
                        return true;
                    }
                    work.push(e.getValue());
                }
            } else if (node.isArray()) {
                node.forEach(work::push);
            }
        }
        return false;
    }

    /**
     * Removes every text value holding an injecting text, and every entry whose key holds one, from the tree
     * (without recursion), leaving the given subtrees alone; with {@code cssFields}, a {@code css} text is removed
     * only when it holds {@code </}.
     */
    private static void removeInjecting(JsonNode tree, List<JsonNode> skip, boolean cssFields) {
        Deque<JsonNode> work = new ArrayDeque<>();
        work.push(tree);
        while (!work.isEmpty()) {
            JsonNode node = work.pop();
            if (skip.stream().anyMatch(s -> s == node)) {
                continue;
            }
            if (node.isObject()) {
                for (Iterator<Map.Entry<String, JsonNode>> it = node.fields(); it.hasNext(); ) {
                    Map.Entry<String, JsonNode> e = it.next();
                    if (injects(e.getKey()) || (e.getValue().isTextual() && removed(e, cssFields))) {
                        it.remove();
                    } else {
                        work.push(e.getValue());
                    }
                }
            } else if (node.isArray()) {
                ArrayNode items = (ArrayNode) node;
                for (int i = items.size() - 1; i >= 0; i--) {
                    if (items.get(i).isTextual() && injects(items.get(i).textValue())) {
                        items.remove(i);
                    }
                }
                items.forEach(work::push);
            }
        }
    }
}
