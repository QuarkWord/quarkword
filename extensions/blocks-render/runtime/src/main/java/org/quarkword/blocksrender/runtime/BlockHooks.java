package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeRegistry;
import org.quarkword.core.RenderPost;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.ParseOptions;
import org.quarkword.lib.wpblocks.WpBlocks;

/**
 * WordPress's block-hooks pass over post content ({@code apply_block_hooks_to_content_from_post_object}, on
 * {@code the_content} at priority 8). It parses the content and writes it back in canonical form, inserting the
 * blocks that registered block types hook before, after, as the first child or as the last child of the blocks it
 * finds, and giving every {@code core/template-part} block without a {@code theme} the active stylesheet. With no
 * hooked blocks registered the pass still normalises the markup: {@code core/} prefixes go, attribute JSON is
 * re-encoded, delimiters get their canonical spacing, a block without content becomes void.
 *
 * <p>With a post, the content is first wrapped in a block that stands for the post ({@code core/post-content};
 * {@code core/block} for a {@code wp_block}, {@code core/navigation} for a {@code wp_navigation}), which carries the
 * post's {@code _wp_ignored_hooked_blocks} meta as its {@code metadata.ignoredHookedBlocks} and whose first-child
 * and last-child positions are the start and the end of the content; nothing is inserted before or after a block
 * of the wrapper's type. Content that has no block delimiter is wrapped in {@code core/freeform} first and put back
 * as it was when the wrapper comes out unchanged. Without a post, the content is re-serialised as it is.
 *
 * <p>A hooked type whose {@code supports.multiple} is set and is neither {@code true} nor a list is inserted at most
 * once per pass, and not at all when the content already names it; an anchor block whose
 * {@code metadata.ignoredHookedBlocks} lists a type does not get it, after that type has used its one insertion. The
 * hook map is read from the types once, in registry order, so a {@code BlockHooks} is built after the registry.
 *
 * <p>The pass WordPress runs when it reads a template part, from the database or from a theme file
 * ({@link #applyToTemplatePart}), a block template ({@link #applyToTemplate}) or a registered pattern
 * ({@link #applyToPattern}) also writes down, on every anchor block, the hooked types it has at the positions
 * it was visited for, as {@code metadata.ignoredHookedBlocks}: before, after, then first child and last child, each
 * once, after the values it held (PHP's {@code array_unique(array_merge(...))}: text keys kept, number keys counted
 * again from 0). Single-instance types are not written down.
 */
public final class BlockHooks {

    /** The post meta WordPress keeps for the hooked blocks the editor dismissed at the post's edges. */
    public static final String IGNORED_HOOKED_BLOCKS_META = "_wp_ignored_hooked_blocks";

    static final String POST_CONTENT = "core/post-content";
    static final String BLOCK = "core/block";
    static final String NAVIGATION = "core/navigation";
    static final String FREEFORM = "core/freeform";
    static final String TEMPLATE_PART = "core/template-part";

    private static final String FIRST_CHILD = "first_child";
    private static final String LAST_CHILD = "last_child";
    private static final String BEFORE = "before";
    private static final String AFTER = "after";

    /** Reads the meta as PHP's {@code json_decode} does: one value, nothing after it. */
    private static final ObjectMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();

    /** Anchor type name, then position, then the hooked type names in registry order. */
    private final Map<String, Map<String, List<String>>> hooks;

    /** The hooked types that may appear once per pass. */
    private final Set<String> singleInstance;

    /** The parser's limits for the content of a pass. */
    private final ParseOptions parseOptions;

    /** The pass over the types as the registry lists them. */
    public BlockHooks(List<BlockType> types) {
        Objects.requireNonNull(types, "types");
        Map<String, Map<String, List<String>>> byAnchor = new HashMap<>();
        Set<String> single = new HashSet<>();
        for (BlockType type : types) {
            ObjectNode blockHooks = type.blockHooks();
            if (blockHooks.isEmpty()) {
                continue;
            }
            for (Map.Entry<String, JsonNode> hook : blockHooks.properties()) {
                if (!hook.getValue().isTextual()) {
                    continue;
                }
                byAnchor.computeIfAbsent(hook.getKey(), k -> new LinkedHashMap<>())
                        .computeIfAbsent(hook.getValue().textValue(), k -> new ArrayList<>())
                        .add(type.name());
            }
            if (!allowsMultiple(type)) {
                single.add(type.name());
            }
        }
        this.hooks = byAnchor;
        this.singleInstance = single;
        this.parseOptions = ParseOptions.DEFAULTS;
    }

    private BlockHooks(BlockHooks pass, ParseOptions parseOptions) {
        this.hooks = pass.hooks;
        this.singleInstance = pass.singleInstance;
        this.parseOptions = Objects.requireNonNull(parseOptions, "parseOptions");
    }

    public static BlockHooks of(BlockTypeRegistry registry) {
        return new BlockHooks(Objects.requireNonNull(registry, "registry").all());
    }

    /**
     * The same pass over content parsed with at most {@code maxDepth} nesting levels (the parser's own cap, 1,024, by
     * default); deeper content makes {@link #apply} throw the parser's {@code BlockParseException}.
     */
    public BlockHooks withMaxDepth(int maxDepth) {
        return new BlockHooks(this, Pipeline.parseOptions(maxDepth));
    }

    /** {@code block_has_support(type, 'multiple', true)}: a missing or null value, {@code true} or any list. */
    private static boolean allowsMultiple(BlockType type) {
        JsonNode multiple = type.supports().get("multiple");
        if (multiple == null || multiple.isNull() || multiple.isContainerNode()) {
            return true;
        }
        return multiple.isBoolean() && multiple.booleanValue();
    }

    /**
     * The content after the pass, for the given post ({@code null} when no post is current) and the active
     * stylesheet (the theme of a template part).
     */
    public String apply(String content, Optional<RenderPost> post, String stylesheet) {
        Objects.requireNonNull(content, "content");
        Objects.requireNonNull(post, "post");
        Objects.requireNonNull(stylesheet, "stylesheet");
        if (post.isEmpty()) {
            return reserialise(content, stylesheet, null, false);
        }
        RenderPost current = post.get();
        String original = content;
        String freeformWrapper = null;
        if (!WpBlocks.hasBlocks(content)) {
            freeformWrapper = delimited(FREEFORM, null, content);
            content = freeformWrapper;
        }
        String wrapper = switch (current.type()) {
            case "wp_navigation" -> NAVIGATION;
            case "wp_block" -> BLOCK;
            default -> POST_CONTENT;
        };
        String wrapped = delimited(wrapper, wrapperAttributes(current), content);
        String out = removeWrapper(reserialise(wrapped, stylesheet, wrapper, false));
        if (freeformWrapper != null) {
            out = out.replace(freeformWrapper, original);
        }
        return out;
    }

    /**
     * The pass WordPress runs over a template part's content when it reads the part ({@code get_block_template} for a
     * database part, {@code get_block_file_template} for a theme file): the content wrapped in a
     * {@code core/template-part} block that carries the part's {@code _wp_ignored_hooked_blocks} meta (none for a
     * file part), the hooked blocks inserted, every anchor's ignored list written down, the wrapper taken off as
     * WordPress takes it off (the text after the first delimiter's end and before the last delimiter's start).
     * Content without a block delimiter is not wrapped in {@code core/freeform} first, so a type hooked as the part's
     * first or last child is not inserted into it. Unlike the post-object pass, nothing is kept from before or after
     * a {@code core/template-part}, the wrapper included: a type hooked before or after one leaves the wrapper's
     * delimiters in the content, as in WordPress.
     */
    public String applyToTemplatePart(String content, Optional<RenderPost> part, String stylesheet) {
        Objects.requireNonNull(content, "content");
        Objects.requireNonNull(part, "part");
        Objects.requireNonNull(stylesheet, "stylesheet");
        String wrapped =
                delimited(TEMPLATE_PART, part.map(BlockHooks::wrapperAttributes).orElse(null), content);
        return removeWrapper(reserialise(wrapped, stylesheet, null, true));
    }

    /**
     * The pass WordPress runs over a block template's content when {@code get_block_templates} reads the template, a
     * database row ({@code template} its post) or a theme file (no post): no wrapper and no post, the hooked blocks
     * inserted and every anchor's ignored list written down, as for a pattern. A row's
     * {@code _wp_ignored_hooked_blocks} meta is not read: without a wrapper WordPress has nothing to apply it to, so a
     * type hooked around {@code core/post-content} is placed there as around any block.
     */
    public String applyToTemplate(String content, Optional<RenderPost> template, String stylesheet) {
        Objects.requireNonNull(content, "content");
        Objects.requireNonNull(template, "template");
        Objects.requireNonNull(stylesheet, "stylesheet");
        return reserialise(content, stylesheet, null, true);
    }

    /**
     * The pass WordPress's pattern registry runs over a registered pattern's content
     * ({@code apply_block_hooks_to_content} with the pattern as its context): no wrapper and no post, the hooked
     * blocks inserted and every anchor's ignored list written down. The blocks are written as WordPress writes the
     * blocks it decoded itself ({@link WpBlocks#serializeCanonicalAsPhpArrays}): an empty attribute object comes out
     * as {@code []}.
     */
    public String applyToPattern(String content, String stylesheet) {
        Objects.requireNonNull(content, "content");
        Objects.requireNonNull(stylesheet, "stylesheet");
        return reserialise(content, stylesheet, null, true, true);
    }

    /** The wrapper's attributes: the decoded {@code _wp_ignored_hooked_blocks} meta, or none. */
    private static ObjectNode wrapperAttributes(RenderPost post) {
        List<JsonNode> values = post.meta(IGNORED_HOOKED_BLOCKS_META);
        if (values.isEmpty()) {
            return null;
        }
        JsonNode value = values.get(0);
        JsonNode decoded;
        if (value.isContainerNode()) {
            decoded = value;
        } else {
            String text = metaText(value);
            if (text.isEmpty() || text.equals("0")) {
                return null;
            }
            try {
                decoded = JSON.readTree(text);
            } catch (Exception e) {
                decoded = JsonNodeFactory.instance.nullNode();
            }
            if (decoded == null || decoded.isMissingNode() || !phpAccepts(decoded, 1)) {
                // blank text, a lone surrogate escape or nesting beyond 511: PHP's json_decode gives null
                decoded = JsonNodeFactory.instance.nullNode();
            }
        }
        if (containerDepth(decoded) + 2 > ENCODE_DEPTH) {
            // the block parser's json_decode (depth 512) refuses the wrapper's attributes, and the wrapper gets none
            return null;
        }
        ObjectNode attributes = JsonNodeFactory.instance.objectNode();
        attributes.putObject("metadata").set("ignoredHookedBlocks", decoded);
        return attributes;
    }

    /** The deepest container nesting PHP's {@code json_encode} writes; the attributes and {@code metadata} add two. */
    private static final int ENCODE_DEPTH = 511;

    private static int containerDepth(JsonNode node) {
        if (!node.isContainerNode()) {
            return 0;
        }
        int deepest = 0;
        for (JsonNode child : node) {
            deepest = Math.max(deepest, containerDepth(child));
        }
        return deepest + 1;
    }

    /**
     * Where PHP's {@code json_decode} is stricter than Jackson: containers nest at most 511 deep, surrogates pair up.
     */
    private static boolean phpAccepts(JsonNode node, int depth) {
        if (node.isContainerNode() && depth > 511) {
            return false;
        }
        if (node.isTextual()) {
            return pairedSurrogates(node.textValue());
        }
        if (node.isObject()) {
            for (Map.Entry<String, JsonNode> e : node.properties()) {
                if (!pairedSurrogates(e.getKey()) || !phpAccepts(e.getValue(), depth + 1)) {
                    return false;
                }
            }
        } else if (node.isArray()) {
            for (JsonNode child : node) {
                if (!phpAccepts(child, depth + 1)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean pairedSurrogates(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isHighSurrogate(c)) {
                if (i + 1 >= s.length() || !Character.isLowSurrogate(s.charAt(i + 1))) {
                    return false;
                }
                i++;
            } else if (Character.isLowSurrogate(c)) {
                return false;
            }
        }
        return true;
    }

    /** A stored scalar as PHP reads a meta value: {@code true} is "1", {@code false} and {@code null} are "". */
    private static String metaText(JsonNode value) {
        if (value.isTextual()) {
            return value.textValue();
        }
        if (value.isBoolean()) {
            return value.booleanValue() ? "1" : "";
        }
        if (value.isNull() || value.isMissingNode()) {
            return "";
        }
        return value.asText();
    }

    /**
     * WordPress's {@code get_comment_delimited_block_content}: the void form when the content is PHP-empty
     * ({@code ""} or {@code "0"}), else opener, content and closer; the attributes as the block serialiser writes
     * them.
     */
    static String delimited(String name, ObjectNode attributes, String content) {
        Block shape = attributes == null ? Block.of(name) : Block.of(name, attributes);
        String voidForm = WpBlocks.serializeCanonical(List.of(shape));
        if (content.isEmpty() || content.equals("0")) {
            return voidForm;
        }
        String shortName = WpBlocks.stripCoreNamespace(name);
        return voidForm.substring(0, voidForm.length() - "/-->".length()) + "-->" + content + "<!-- /wp:" + shortName
                + " -->";
    }

    /** The text after the first delimiter and before the last one, as WordPress unwraps the serialised wrapper. */
    static String removeWrapper(String serialised) {
        int start = serialised.indexOf("-->");
        if (start < 0) {
            return "";
        }
        start += "-->".length();
        int end = serialised.lastIndexOf("<!--");
        if (end < start) {
            return "";
        }
        return serialised.substring(start, end);
    }

    /**
     * {@code apply_block_hooks_to_content}: the parsed content with the hooked blocks in place, written in canonical
     * form. {@code suppressedType} is the wrapper's type, whose blocks get nothing before or after them.
     */
    private String reserialise(String content, String stylesheet, String suppressedType, boolean record) {
        return reserialise(content, stylesheet, suppressedType, record, false);
    }

    /** The pass; with {@code phpArrays}, the blocks written as {@link WpBlocks#serializeCanonicalAsPhpArrays} does. */
    private String reserialise(
            String content, String stylesheet, String suppressedType, boolean record, boolean phpArrays) {
        List<Block> blocks = ZeroChunks.normalise(WpBlocks.parse(content, parseOptions));
        Pass pass = new Pass(stylesheet, suppressedType, presentSingles(content), record);
        List<Block> out = new ArrayList<>(blocks.size());
        for (List<Block> group : visit(blocks, null, new ArrayList<>(0), pass)) {
            out.addAll(group);
        }
        return phpArrays ? WpBlocks.serializeCanonicalAsPhpArrays(out) : WpBlocks.serializeCanonical(out);
    }

    /** The single-instance hooked types the content already names: they are left out of this pass. */
    private Set<String> presentSingles(String content) {
        if (singleInstance.isEmpty()) {
            return Set.of();
        }
        Set<String> present = new HashSet<>();
        for (String name : singleInstance) {
            if (WpBlocks.hasBlock(content, name)) {
                present.add(name);
            }
        }
        return present;
    }

    /** The state of one pass. */
    private static final class Pass {
        final String stylesheet;
        final String suppressedType;
        final Set<String> excluded;
        final Set<String> used = new HashSet<>();
        /** Whether anchors get the hooked types written into their {@code metadata.ignoredHookedBlocks}. */
        final boolean record;

        Pass(String stylesheet, String suppressedType, Set<String> excluded, boolean record) {
            this.stylesheet = stylesheet;
            this.suppressedType = suppressedType;
            this.excluded = excluded;
            this.record = record;
        }
    }

    /**
     * The visitors over a run of sibling blocks: each sibling becomes a group of the hooked blocks before it (the
     * parent's first children ahead of the first sibling), the sibling with its own children visited, and the hooked
     * blocks after it (the parent's last children behind the last sibling), the latter decided before the children
     * are visited, as WordPress's traversal does. Hooked blocks are free-text blocks that hold their void delimiter.
     */
    private List<List<Block>> visit(List<Block> siblings, Block parent, List<String> parentRecord, Pass pass) {
        List<List<Block>> groups = new ArrayList<>(siblings.size());
        int last = siblings.size() - 1;
        for (int i = 0; i <= last; i++) {
            Block block = withTheme(siblings.get(i), pass.stylesheet);
            List<Block> group = new ArrayList<>(1);
            List<String> record = new ArrayList<>(0);
            if (parent != null && i == 0) {
                emit(group, parent, FIRST_CHILD, pass, parentRecord);
            }
            emit(group, block, BEFORE, pass, record);
            // WordPress decides what follows a block before it descends into the block's children, so a
            // single-instance type hooked after this block (or as the parent's last child) wins over the same type
            // hooked inside it
            List<Block> following = new ArrayList<>(1);
            emit(following, block, AFTER, pass, record);
            if (parent != null && i == last) {
                emit(following, parent, LAST_CHILD, pass, parentRecord);
            }
            group.add(visitChildren(block, record, pass));
            group.addAll(following);
            groups.add(group);
        }
        return groups;
    }

    /**
     * The block with its inner blocks visited and, in a recording pass, {@code record} and the types its children
     * recorded for it written into its ignored list; a block whose whole content is {@code "0"} is written void.
     */
    private Block visitChildren(Block block, List<String> record, Pass pass) {
        if (block.name() == null) {
            return block;
        }
        List<Block> inner = block.innerBlocks();
        List<String> chunks = block.innerContent();
        if (inner.isEmpty()) {
            if (chunks.size() == 1 && "0".equals(chunks.get(0))) {
                return recorded(block.withInnerContent(List.of(), List.of()), record);
            }
            return recorded(block, record);
        }
        List<List<Block>> groups = visit(inner, block, record, pass);
        boolean changed = false;
        for (int i = 0; i < inner.size(); i++) {
            List<Block> group = groups.get(i);
            if (group.size() != 1 || group.get(0) != inner.get(i)) {
                changed = true;
                break;
            }
        }
        if (!changed) {
            return recorded(block, record);
        }
        List<Block> newInner = new ArrayList<>();
        List<String> newChunks = new ArrayList<>(chunks.size());
        int next = 0;
        for (String chunk : chunks) {
            if (chunk != null) {
                newChunks.add(chunk);
                continue;
            }
            for (Block replacement : groups.get(next++)) {
                newInner.add(replacement);
                newChunks.add(null);
            }
        }
        return recorded(block.withInnerContent(newInner, newChunks), record);
    }

    /**
     * {@code block} with {@code names} merged into its {@code metadata.ignoredHookedBlocks} as PHP's
     * {@code array_unique(array_merge(ignored, names))} merges them; the block itself when there is nothing to add.
     * A list {@code metadata} becomes a map of its items under the keys {@code 0}, {@code 1}, ... with the ignored list
     * after them, as PHP writes a key into a list. A {@code metadata} that is text, a number or {@code true}, and an
     * ignored list that is not a container, stop WordPress with a type error; here they are replaced (README D3).
     */
    static Block recorded(Block block, List<String> names) {
        if (names.isEmpty()) {
            return block;
        }
        ObjectNode attributes = block.attributes();
        JsonNode metadata = attributes.get("metadata");
        ObjectNode meta;
        if (metadata != null && metadata.isObject()) {
            meta = (ObjectNode) metadata;
        } else {
            meta = JsonNodeFactory.instance.objectNode();
            if (metadata != null && metadata.isArray()) {
                for (int i = 0; i < metadata.size(); i++) {
                    meta.set(Integer.toString(i), metadata.get(i));
                }
            }
        }
        meta.set("ignoredHookedBlocks", mergeUnique(meta.get("ignoredHookedBlocks"), names));
        attributes.set("metadata", meta);
        return block.withAttributes(attributes);
    }

    /**
     * PHP's {@code array_unique(array_merge(ignored, names))} over a decoded list: text keys keep their place, number
     * keys are counted again from 0, the names follow, and a value equal (as PHP's string cast compares) to an earlier
     * one is dropped with its key. A result whose keys run 0, 1, ... is a list, anything else a map.
     */
    static JsonNode mergeUnique(JsonNode ignored, List<String> names) {
        List<String> keys = new ArrayList<>();
        List<JsonNode> values = new ArrayList<>();
        long next = 0;
        if (ignored != null && ignored.isArray()) {
            for (JsonNode value : ignored) {
                keys.add(Long.toString(next++));
                values.add(value);
            }
        } else if (ignored != null && ignored.isObject()) {
            for (Map.Entry<String, JsonNode> entry : ignored.properties()) {
                keys.add(isPhpIntKey(entry.getKey()) ? Long.toString(next++) : entry.getKey());
                values.add(entry.getValue());
            }
        }
        for (String name : names) {
            keys.add(Long.toString(next++));
            values.add(JsonNodeFactory.instance.textNode(name));
        }
        Set<String> seen = new HashSet<>();
        List<String> keptKeys = new ArrayList<>(keys.size());
        List<JsonNode> keptValues = new ArrayList<>(values.size());
        for (int i = 0; i < keys.size(); i++) {
            if (seen.add(phpString(values.get(i)))) {
                keptKeys.add(keys.get(i));
                keptValues.add(values.get(i));
            }
        }
        boolean list = true;
        for (int i = 0; i < keptKeys.size() && list; i++) {
            list = keptKeys.get(i).equals(Integer.toString(i));
        }
        if (list) {
            ArrayNode out = JsonNodeFactory.instance.arrayNode();
            keptValues.forEach(out::add);
            return out;
        }
        ObjectNode out = JsonNodeFactory.instance.objectNode();
        for (int i = 0; i < keptKeys.size(); i++) {
            out.set(keptKeys.get(i), keptValues.get(i));
        }
        return out;
    }

    /** Whether PHP turns an array key given as text into an integer key: a canonical decimal integer in range. */
    private static boolean isPhpIntKey(String key) {
        if (key.isEmpty() || key.length() > 20) {
            return false;
        }
        int start = key.charAt(0) == '-' ? 1 : 0;
        if (start == key.length()) {
            return false;
        }
        if (key.charAt(start) == '0' && (key.length() > start + 1 || start == 1)) {
            return false;
        }
        for (int i = start; i < key.length(); i++) {
            char c = key.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        try {
            Long.parseLong(key);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /** A decoded value as {@code array_unique} compares it: PHP's string cast ({@code Array} for a container). */
    private static String phpString(JsonNode value) {
        if (value.isContainerNode()) {
            return "Array";
        }
        return metaText(value);
    }

    /** {@code _inject_theme_attribute_in_template_part_block}: a template part without a theme gets the stylesheet. */
    private static Block withTheme(Block block, String stylesheet) {
        if (!TEMPLATE_PART.equals(block.name())) {
            return block;
        }
        ObjectNode attributes = block.attributes();
        JsonNode theme = attributes.get("theme");
        if (theme != null && !theme.isNull()) {
            return block;
        }
        attributes.put("theme", stylesheet);
        return block.withAttributes(attributes);
    }

    /**
     * The hooked blocks of {@code anchor} at {@code position}, as WordPress's visitors emit them; in a recording pass
     * the position's hooked types that may appear more than once are added to {@code record}, inserted or not.
     */
    private void emit(List<Block> into, Block anchor, String position, Pass pass, List<String> record) {
        String anchorName = anchor.name();
        if (anchorName == null) {
            return;
        }
        Map<String, List<String>> positions = hooks.get(anchorName);
        if (positions == null) {
            return;
        }
        List<String> names = positions.get(position);
        if (names == null) {
            return;
        }
        if (anchorName.equals(pass.suppressedType) && (BEFORE.equals(position) || AFTER.equals(position))) {
            return;
        }
        JsonNode ignored = null;
        boolean ignoredRead = false;
        for (String name : names) {
            if (pass.record && !singleInstance.contains(name) && !record.contains(name)) {
                record.add(name);
            }
            if (pass.excluded.contains(name)) {
                continue;
            }
            if (singleInstance.contains(name) && !pass.used.add(name)) {
                continue;
            }
            if (!ignoredRead) {
                ignored = anchor.attributes().path("metadata").path("ignoredHookedBlocks");
                ignoredRead = true;
            }
            if (isIgnored(ignored, name)) {
                continue;
            }
            into.add(Block.freeform("<!-- wp:" + WpBlocks.stripCoreNamespace(name) + " /-->"));
        }
    }

    /**
     * Whether a list of ignored hooked blocks names the type: an exact text match in a list or a map. A value that
     * is neither (WordPress stops with a type error) ignores nothing.
     */
    private static boolean isIgnored(JsonNode ignored, String name) {
        if (ignored == null || !ignored.isContainerNode()) {
            return false;
        }
        for (JsonNode entry : ignored) {
            if (entry.isTextual() && entry.textValue().equals(name)) {
                return true;
            }
        }
        return false;
    }
}
