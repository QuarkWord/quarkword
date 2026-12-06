package org.quarkword.importwxr.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.Set;
import java.util.function.LongFunction;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.lib.wpshortcode.ShortcodeRegistry;
import org.quarkword.lib.wpshortcode.ShortcodeSpan;
import org.quarkword.lib.wpshortcode.Shortcodes;

/**
 * Points the post and term ids written into imported content at the ids this import gave them. WordPress's importer
 * leaves them, so a post whose id was taken on the new site is silently pointed at another post.
 *
 * <p>Remapped, when the mapping knows the old id:
 *
 * <ul>
 *   <li>block attributes: {@code id} of image, cover, file, video and audio; {@code mediaId} of media-text; the
 *       gallery's {@code ids}; {@code ref} of block and navigation; {@code query.include} and {@code query.exclude} of
 *       query; {@code id} of navigation-link and navigation-submenu, a term id when their {@code kind} is {@code
 *       taxonomy} and a post id when it is {@code post-type}. A navigation link with another kind, or with none (as
 *       blocks saved before WordPress 5.9), is left: its id could name a post or a term;
 *   <li>{@code wp-image-N} classes on {@code img} tags;
 *   <li>{@code data-id} on {@code img} tags in the markup of a gallery block and of the image blocks directly inside
 *       it;
 *   <li>{@code ids}, {@code include}, {@code exclude} and {@code id} of {@code [gallery]} shortcodes in the text, all
 *       post ids.
 * </ul>
 *
 * <p>An id is a JSON integer, or a string of digits (kept a string); a list of ids is a JSON array of those. Unmapped
 * ids stay. A block whose attributes or markup change is written again as lib-wp-blocks writes it, keeping the attribute
 * order; every other byte is kept. Linear in the content.
 */
public final class BlockIdRemap {

    private static final String GALLERY = "gallery";

    private static final Shortcodes SHORTCODES = Shortcodes.builder(ShortcodeRegistry.builder()
                    .add(GALLERY, (shortcode, context) -> "")
                    .build())
            .build();

    /** The gallery shortcode's attributes that hold post ids. */
    private static final Set<String> GALLERY_ID_ATTRIBUTES = Set.of("ids", "include", "exclude", "id");

    private static final int MAX_ID_DIGITS = 18;

    private BlockIdRemap() {}

    /** {@code content} with its post and term ids remapped through {@code ids}. */
    public static String remap(String content, IdMapping ids) {
        Objects.requireNonNull(content, "content");
        Objects.requireNonNull(ids, "ids");
        if (content.isEmpty()) {
            return content;
        }
        String blocks = BlockPass.map(content, block -> remapBlock(block, ids));
        String tags = blocks.contains("wp-image-")
                ? HtmlPasses.openers(blocks, processor -> remapImageClass(processor, ids))
                : blocks;
        return tags.contains("[" + GALLERY) ? HtmlPasses.texts(tags, raw -> remapGalleries(raw, ids)) : tags;
    }

    // ---- block attributes ----

    private static Block remapBlock(Block block, IdMapping ids) {
        if (block.isFreeform() || !block.attributesValid()) {
            return block;
        }
        return switch (block.name()) {
            case "core/image", "core/cover", "core/file", "core/video", "core/audio" -> withId(block, "id", ids::post);
            case "core/media-text" -> withId(block, "mediaId", ids::post);
            case "core/gallery" -> galleryMarkup(withIds(block, "ids", ids::post), ids);
            case "core/block", "core/navigation" -> withId(block, "ref", ids::post);
            case "core/query" -> query(block, ids);
            case "core/navigation-link", "core/navigation-submenu" -> navigationLink(block, ids);
            default -> block;
        };
    }

    /** One id. */
    private static Block withId(Block block, String key, LongFunction<OptionalLong> map) {
        JsonNode value = block.attribute(key);
        JsonNode remapped = value == null ? null : remapScalar(value, map);
        return remapped == null ? block : block.withAttribute(key, remapped);
    }

    /** A list of ids. */
    private static Block withIds(Block block, String key, LongFunction<OptionalLong> map) {
        JsonNode value = block.attribute(key);
        JsonNode remapped = value == null ? null : remapList(value, map);
        return remapped == null ? block : block.withAttribute(key, remapped);
    }

    /**
     * The gallery with {@code data-id} remapped on the images in its own markup and in the markup of the image blocks
     * directly inside it.
     */
    private static Block galleryMarkup(Block gallery, IdMapping ids) {
        List<Block> children = gallery.innerBlocks();
        List<Block> changedChildren = null;
        for (int i = 0; i < children.size(); i++) {
            Block child = children.get(i);
            if (!"core/image".equals(child.name())) {
                continue;
            }
            List<String> markup = dataIds(child.innerContent(), ids);
            if (markup != null) {
                if (changedChildren == null) {
                    changedChildren = new ArrayList<>(children);
                }
                changedChildren.set(i, child.withInnerContent(child.innerBlocks(), markup));
            }
        }
        List<String> markup = dataIds(gallery.innerContent(), ids);
        if (changedChildren == null && markup == null) {
            return gallery;
        }
        return gallery.withInnerContent(
                changedChildren == null ? children : changedChildren, markup == null ? gallery.innerContent() : markup);
    }

    /** A block's text chunks with {@code data-id} remapped on their images; null when nothing changes. */
    private static List<String> dataIds(List<String> chunks, IdMapping ids) {
        List<String> out = null;
        for (int i = 0; i < chunks.size(); i++) {
            String chunk = chunks.get(i);
            if (chunk == null || TextUrls.Search.indexOfIgnoreCase(chunk, "data-id", 0) < 0) {
                continue;
            }
            String remapped = HtmlPasses.openers(chunk, processor -> remapDataId(processor, ids));
            if (!remapped.equals(chunk)) {
                if (out == null) {
                    out = new ArrayList<>(chunks);
                }
                out.set(i, remapped);
            }
        }
        return out;
    }

    private static Block navigationLink(Block block, IdMapping ids) {
        JsonNode kind = block.attribute("kind");
        if (kind == null || !kind.isTextual()) {
            return block;
        }
        return switch (kind.textValue()) {
            case "taxonomy" -> withId(block, "id", ids::term);
            case "post-type" -> withId(block, "id", ids::post);
            default -> block;
        };
    }

    private static Block query(Block block, IdMapping ids) {
        JsonNode query = block.attribute("query");
        if (query == null || !query.isObject()) {
            return block;
        }
        ObjectNode updated = null;
        for (String key : List.of("include", "exclude")) {
            JsonNode value = query.get(key);
            JsonNode remapped = value == null ? null : remapList(value, ids::post);
            if (remapped != null) {
                if (updated == null) {
                    updated = query.deepCopy();
                }
                updated.set(key, remapped);
            }
        }
        return updated == null ? block : block.withAttribute("query", updated);
    }

    /** The array of ids remapped; null when nothing changes or the value is not an array. */
    private static JsonNode remapList(JsonNode value, LongFunction<OptionalLong> map) {
        if (!value.isArray()) {
            return null;
        }
        ArrayNode copy = null;
        for (int i = 0; i < value.size(); i++) {
            JsonNode remapped = remapScalar(value.get(i), map);
            if (remapped != null) {
                if (copy == null) {
                    copy = value.deepCopy();
                }
                copy.set(i, remapped);
            }
        }
        return copy;
    }

    private static JsonNode remapScalar(JsonNode value, LongFunction<OptionalLong> map) {
        if (value.isIntegralNumber() && value.canConvertToLong()) {
            long old = value.longValue();
            OptionalLong mapped = map.apply(old);
            return mapped.isPresent() && mapped.getAsLong() != old
                    ? JsonNodeFactory.instance.numberNode(mapped.getAsLong())
                    : null;
        }
        if (value.isTextual() && isId(value.textValue())) {
            String mapped = mapId(value.textValue(), map);
            return mapped == null ? null : JsonNodeFactory.instance.textNode(mapped);
        }
        return null;
    }

    // ---- HTML ----

    private static void remapImageClass(HtmlTagProcessor processor, IdMapping ids) {
        if (!"IMG".equals(processor.getTag())) {
            return;
        }
        String classes = processor.getAttribute("class");
        if (classes != null && classes.contains("wp-image-")) {
            String remapped = remapClasses(classes, ids);
            if (remapped != null) {
                processor.setAttribute("class", remapped);
            }
        }
    }

    private static void remapDataId(HtmlTagProcessor processor, IdMapping ids) {
        if (!"IMG".equals(processor.getTag())) {
            return;
        }
        String dataId = processor.getAttribute("data-id");
        if (dataId != null && isId(dataId)) {
            String mapped = mapId(dataId, ids::post);
            if (mapped != null) {
                processor.setAttribute("data-id", mapped);
            }
        }
    }

    /** The class list with each {@code wp-image-N} remapped and every separator kept; null when nothing changes. */
    private static String remapClasses(String classes, IdMapping ids) {
        StringBuilder out = null;
        int copied = 0;
        int i = 0;
        int n = classes.length();
        while (i < n) {
            while (i < n && isClassSpace(classes.charAt(i))) {
                i++;
            }
            int start = i;
            while (i < n && !isClassSpace(classes.charAt(i))) {
                i++;
            }
            String name = classes.substring(start, i);
            if (!name.startsWith("wp-image-") || !isId(name.substring("wp-image-".length()))) {
                continue;
            }
            String mapped = mapId(name.substring("wp-image-".length()), ids::post);
            if (mapped == null) {
                continue;
            }
            if (out == null) {
                out = new StringBuilder(classes.length() + 8);
            }
            out.append(classes, copied, start).append("wp-image-").append(mapped);
            copied = i;
        }
        return out == null ? null : out.append(classes, copied, n).toString();
    }

    private static boolean isClassSpace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\f' || c == '\r';
    }

    // ---- [gallery ids] ----

    private static String remapGalleries(String raw, IdMapping ids) {
        if (!raw.contains("[" + GALLERY)) {
            return null;
        }
        StringBuilder out = null;
        int copied = 0;
        for (ShortcodeSpan span : SHORTCODES.spans(raw)) {
            if (span.escaped() || !GALLERY.equals(span.shortcode().tag())) {
                continue;
            }
            for (int[] value : idValues(raw, span.attributesStart(), span.attributesEnd())) {
                String remapped = remapIdList(raw.substring(value[0], value[1]), ids);
                if (remapped == null) {
                    continue;
                }
                if (out == null) {
                    out = new StringBuilder(raw.length() + 16);
                }
                out.append(raw, copied, value[0]).append(remapped);
                copied = value[1];
            }
        }
        return out == null ? null : out.append(raw, copied, raw.length()).toString();
    }

    /**
     * Where the values of the id attributes ({@code ids}, {@code include}, {@code exclude}, {@code id}) lie in {@code
     * raw[from, to)}, in text order, read the way WordPress reads shortcode attributes ({@code name="v"}, {@code
     * name='v'} or {@code name=v}, then a space or the end; names are case-insensitive). Of an attribute written twice,
     * only the last one counts, as in WordPress.
     */
    private static List<int[]> idValues(String raw, int from, int to) {
        Map<String, int[]> found = new HashMap<>();
        int i = from;
        while (i < to) {
            char c = raw.charAt(i);
            if (isAttributeSpace(c)) {
                i++;
                continue;
            }
            int nameEnd = i;
            while (nameEnd < to && isNameChar(raw.charAt(nameEnd))) {
                nameEnd++;
            }
            int p = nameEnd;
            while (p < to && isAttributeSpace(raw.charAt(p))) {
                p++;
            }
            if (nameEnd > i && p < to && raw.charAt(p) == '=') {
                p++;
                while (p < to && isAttributeSpace(raw.charAt(p))) {
                    p++;
                }
                int valueStart;
                int valueEnd;
                int next;
                if (p < to && (raw.charAt(p) == '"' || raw.charAt(p) == '\'')) {
                    int close = raw.indexOf(raw.charAt(p), p + 1);
                    if (close < 0 || close >= to) {
                        close = -1;
                    }
                    valueStart = p + 1;
                    valueEnd = close;
                    next = close + 1;
                } else {
                    int end = p;
                    while (end < to
                            && !isAttributeSpace(raw.charAt(end))
                            && raw.charAt(end) != '"'
                            && raw.charAt(end) != '\'') {
                        end++;
                    }
                    valueStart = p;
                    valueEnd = end > p ? end : -1;
                    next = end;
                }
                if (valueEnd >= 0 && (next >= to || isAttributeSpace(raw.charAt(next)))) {
                    String name = raw.substring(i, nameEnd).toLowerCase(Locale.ROOT);
                    if (GALLERY_ID_ATTRIBUTES.contains(name)) {
                        found.put(name, new int[] {valueStart, valueEnd});
                    }
                    i = next;
                    continue;
                }
            }
            // not name=value here: skip one positional value
            if (c == '"' || c == '\'') {
                int close = raw.indexOf(c, i + 1);
                i = close < 0 || close >= to ? to : close + 1;
            } else {
                while (i < to && !isAttributeSpace(raw.charAt(i))) {
                    i++;
                }
            }
        }
        List<int[]> values = new ArrayList<>(found.values());
        values.sort((a, b) -> Integer.compare(a[0], b[0]));
        return values;
    }

    private static boolean isNameChar(char c) {
        return WebUrl.isAsciiAlpha(c) || WebUrl.isAsciiDigit(c) || c == '_' || c == '-';
    }

    private static boolean isAttributeSpace(char c) {
        return c == ' '
                || c == '\t'
                || c == '\n'
                || c == '\r'
                || c == '\f'
                || c == 0x0B
                || c == '\u00A0'
                || c == '\u200B';
    }

    /** A comma-separated id list remapped, each item's spaces kept; null when nothing changes. */
    private static String remapIdList(String list, IdMapping ids) {
        StringBuilder out = null;
        int copied = 0;
        int start = 0;
        int n = list.length();
        while (start <= n) {
            int comma = list.indexOf(',', start);
            int end = comma < 0 ? n : comma;
            int a = start;
            int b = end;
            while (a < b && list.charAt(a) == ' ') {
                a++;
            }
            while (b > a && list.charAt(b - 1) == ' ') {
                b--;
            }
            String item = list.substring(a, b);
            if (isId(item)) {
                String mapped = mapId(item, ids::post);
                if (mapped != null) {
                    if (out == null) {
                        out = new StringBuilder(n + 16);
                    }
                    out.append(list, copied, a).append(mapped);
                    copied = b;
                }
            }
            if (comma < 0) {
                break;
            }
            start = comma + 1;
        }
        return out == null ? null : out.append(list, copied, n).toString();
    }

    // ---- ids ----

    private static boolean isId(String s) {
        if (s.isEmpty() || s.length() > MAX_ID_DIGITS) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            if (!WebUrl.isAsciiDigit(s.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    /** The mapped id as decimal text; null when unmapped or unchanged. */
    private static String mapId(String digits, LongFunction<OptionalLong> map) {
        long old = Long.parseLong(digits);
        OptionalLong mapped = map.apply(old);
        if (mapped.isEmpty() || mapped.getAsLong() == old) {
            return null;
        }
        return Long.toString(mapped.getAsLong());
    }
}
