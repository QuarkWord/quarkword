package org.quarkword.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.lib.phpserialize.PhpFloat;

/**
 * A block type as WordPress's block type registry knows it: the keys of a {@code block.json} file and the script and
 * style handles of its assets. Every JSON node handed out is a copy.
 */
public final class BlockType {

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private final String name;
    private final String title;
    private final String description;
    private final int apiVersion;
    private final JsonNode icon;
    private final String category;
    private final List<String> keywords;
    private final List<String> parent;
    private final List<String> ancestor;
    private final List<String> allowedBlocks;
    private final ObjectNode attributes;
    private final ObjectNode providesContext;
    private final List<String> usesContext;
    private final ObjectNode selectors;
    private final ObjectNode supports;
    private final ArrayNode styles;
    private final String textdomain;
    private final JsonNode example;
    private final ArrayNode variations;
    private final ObjectNode blockHooks;
    private final List<String> editorScriptHandles;
    private final List<String> scriptHandles;
    private final List<String> viewScriptHandles;
    private final List<String> viewScriptModuleIds;
    private final List<String> editorStyleHandles;
    private final List<String> styleHandles;
    private final List<String> viewStyleHandles;

    private BlockType(Builder builder) {
        this.name = builder.name;
        this.title = builder.title;
        this.description = builder.description;
        this.apiVersion = builder.apiVersion;
        this.icon = builder.icon;
        this.category = builder.category;
        this.keywords = builder.keywords;
        this.parent = builder.parent;
        this.ancestor = builder.ancestor;
        this.allowedBlocks = builder.allowedBlocks;
        this.attributes = builder.attributes;
        this.providesContext = builder.providesContext;
        this.usesContext = builder.usesContext;
        this.selectors = builder.selectors;
        this.supports = frozen(builder.supports);
        this.styles = builder.styles;
        this.textdomain = builder.textdomain;
        this.example = builder.example;
        this.variations = builder.variations;
        this.blockHooks = builder.blockHooks;
        this.editorScriptHandles = builder.editorScriptHandles;
        this.scriptHandles = builder.scriptHandles;
        this.viewScriptHandles = builder.viewScriptHandles;
        this.viewScriptModuleIds = builder.viewScriptModuleIds;
        this.editorStyleHandles = builder.editorStyleHandles;
        this.styleHandles = builder.styleHandles;
        this.viewStyleHandles = builder.viewStyleHandles;
    }

    /**
     * A builder for the block type {@code name}.
     *
     * @throws IllegalArgumentException unless the name is {@code <namespace>/<name>}, each part starting with a
     *     lower-case ASCII letter and holding only lower-case ASCII letters, digits and dashes
     */
    public static Builder builder(String name) {
        return new Builder(name);
    }

    /**
     * A block type from the contents of a {@code block.json} file. The keys {@code apiVersion}, {@code name},
     * {@code title}, {@code category}, {@code parent}, {@code ancestor}, {@code allowedBlocks}, {@code icon},
     * {@code description}, {@code keywords}, {@code textdomain}, {@code attributes}, {@code providesContext},
     * {@code usesContext}, {@code selectors}, {@code supports}, {@code styles}, {@code example}, {@code variations}
     * and {@code blockHooks} are read; others are ignored, as is a key whose value has another JSON type than the key
     * takes.
     *
     * <p>The asset keys {@code editorScript}, {@code script}, {@code viewScript}, {@code viewScriptModule},
     * {@code editorStyle}, {@code style} and {@code viewStyle} (text or a list of text) become the type's handles as
     * WordPress's {@code register_block_type_from_metadata} names them, without reading any file: a handle or module
     * id is kept as written; a {@code file:} path gets a generated name, for a {@code core/} type {@code wp-block-}
     * and the block's name, then {@code -editor}, {@code -view} or {@code -view-script-module} by key, for any other
     * type the name with its slash as a dash, then the key in dashed form ({@code acme-box-editor-style}), and in both
     * cases {@code -2}, {@code -3} ... after the first place of a list. A number or {@code true} is a handle in PHP's
     * string form ({@code 5} is {@code "5"}, {@code true} is {@code "1"}); what PHP calls empty ({@code ""},
     * {@code "0"}, {@code 0}, {@code false}, {@code null}) and lists or objects give no handle but keep their place.
     * For a {@code core/} type, the item at the first place of {@code style}, {@code editorStyle} and
     * {@code viewStyle}, when it gives a handle, is the block's own {@code wp-block-<name>}, {@code -editor} or
     * {@code -view}, whatever it names, and a type whose file sets no {@code style} or {@code editorStyle} (missing or null) gets
     * {@code wp-block-<name>} and {@code wp-block-<name>-editor}, as WordPress registers them for every core block.
     *
     * @throws IllegalArgumentException when the name is missing or not a block type name
     */
    public static BlockType fromBlockJson(JsonNode blockJson) {
        JsonNode nameNode = blockJson.get("name");
        Builder builder =
                builder(nameNode != null && nameNode.isTextual() ? nameNode.textValue() : String.valueOf(nameNode));
        JsonNode value = blockJson.get("apiVersion");
        if (value != null && value.isIntegralNumber()) {
            builder.apiVersion(value.intValue());
        }
        text(blockJson, "title").ifPresent(builder::title);
        text(blockJson, "category").ifPresent(builder::category);
        strings(blockJson, "parent").ifPresent(builder::parent);
        strings(blockJson, "ancestor").ifPresent(builder::ancestor);
        strings(blockJson, "allowedBlocks").ifPresent(builder::allowedBlocks);
        value = blockJson.get("icon");
        if (value != null && !value.isNull()) {
            builder.icon(value);
        }
        text(blockJson, "description").ifPresent(builder::description);
        strings(blockJson, "keywords").ifPresent(builder::keywords);
        text(blockJson, "textdomain").ifPresent(builder::textdomain);
        object(blockJson, "attributes").ifPresent(builder::attributes);
        object(blockJson, "providesContext").ifPresent(builder::providesContext);
        strings(blockJson, "usesContext").ifPresent(builder::usesContext);
        object(blockJson, "selectors").ifPresent(builder::selectors);
        object(blockJson, "supports").map(BlockType::migrateDuotone).ifPresent(builder::supports);
        value = blockJson.get("styles");
        if (value instanceof ArrayNode array) {
            builder.styles(array);
        }
        value = blockJson.get("example");
        if (value != null && !value.isNull()) {
            builder.example(value);
        }
        value = blockJson.get("variations");
        if (value instanceof ArrayNode array) {
            builder.variations(array);
        }
        object(blockJson, "blockHooks").ifPresent(builder::blockHooks);
        String name = builder.name;
        builder.editorScriptHandles(handles(blockJson, name, AssetKey.EDITOR_SCRIPT));
        builder.scriptHandles(handles(blockJson, name, AssetKey.SCRIPT));
        builder.viewScriptHandles(handles(blockJson, name, AssetKey.VIEW_SCRIPT));
        builder.viewScriptModuleIds(handles(blockJson, name, AssetKey.VIEW_SCRIPT_MODULE));
        builder.editorStyleHandles(handles(blockJson, name, AssetKey.EDITOR_STYLE));
        builder.styleHandles(handles(blockJson, name, AssetKey.STYLE));
        builder.viewStyleHandles(handles(blockJson, name, AssetKey.VIEW_STYLE));
        return builder.build();
    }

    /** The asset keys of a {@code block.json}, with the parts of the handles WordPress generates for them. */
    private enum AssetKey {
        EDITOR_SCRIPT("editorScript", "-editor", "editor-script", false, false),
        SCRIPT("script", "", "script", false, false),
        VIEW_SCRIPT("viewScript", "-view", "view-script", false, false),
        VIEW_SCRIPT_MODULE("viewScriptModule", "-view-script-module", "view-script-module", false, false),
        EDITOR_STYLE("editorStyle", "-editor", "editor-style", true, true),
        STYLE("style", "", "style", true, true),
        VIEW_STYLE("viewStyle", "-view", "view-style", false, true);

        final String key;
        final String coreSuffix;
        final String dashed;
        final boolean coreDefault;
        final boolean stylesheet;

        AssetKey(String key, String coreSuffix, String dashed, boolean coreDefault, boolean stylesheet) {
            this.key = key;
            this.coreSuffix = coreSuffix;
            this.dashed = dashed;
            this.coreDefault = coreDefault;
            this.stylesheet = stylesheet;
        }

        /** The name WordPress generates for the {@code file:} path at {@code index} of this key's list. */
        String generated(String blockName, int index) {
            String base = blockName.startsWith(CORE_PREFIX)
                    ? "wp-block-" + blockName.substring(CORE_PREFIX.length()) + coreSuffix
                    : blockName.replace('/', '-') + "-" + dashed;
            return index == 0 ? base : base + "-" + (index + 1);
        }
    }

    private static final String CORE_PREFIX = "core/";

    private static final String FILE_PREFIX = "file:";

    private static List<String> handles(JsonNode blockJson, String blockName, AssetKey key) {
        JsonNode value = blockJson.get(key.key);
        boolean core = blockName.startsWith(CORE_PREFIX);
        if (value == null || value.isNull()) {
            return key.coreDefault && core ? List.of(key.generated(blockName, 0)) : List.of();
        }
        List<JsonNode> items = new ArrayList<>();
        if (value instanceof ArrayNode array) {
            array.forEach(items::add);
        } else {
            items.add(value);
        }
        List<String> handles = new ArrayList<>(items.size());
        for (int i = 0; i < items.size(); i++) {
            String text = phpText(items.get(i));
            if (text == null) {
                continue;
            }
            if (core && key.stylesheet && i == 0) {
                // a core block's first stylesheet is its own, whatever the file names
                handles.add(key.generated(blockName, 0));
            } else {
                handles.add(text.startsWith(FILE_PREFIX) ? key.generated(blockName, i) : text);
            }
        }
        return handles;
    }

    /**
     * An asset item as PHP's string form of it, or null when it gives no handle: what PHP's {@code empty()} calls
     * empty ({@code ""}, {@code "0"}, {@code 0}, {@code 0.0}, {@code false}, {@code null}), and lists and objects.
     */
    private static String phpText(JsonNode item) {
        if (item.isTextual()) {
            String text = item.textValue();
            return text.isEmpty() || "0".equals(text) ? null : text;
        }
        if (item.isBoolean()) {
            return item.booleanValue() ? "1" : null;
        }
        if (item.isIntegralNumber() && item.canConvertToLong()) {
            return item.longValue() == 0 ? null : Long.toString(item.longValue());
        }
        if (item.isNumber()) {
            double d = item.doubleValue();
            return d == 0.0 ? null : PhpFloat.castToString(d);
        }
        return null;
    }

    /**
     * WordPress's {@code migrate_experimental_duotone_support_flag}: a legacy {@code color.__experimentalDuotone}
     * that is set (not null) gives {@code filter.duotone} its PHP truthiness when {@code filter.duotone} is not set
     * yet; a {@code filter} that is not an object becomes one in its place (a list keeps its entries under their
     * index keys), and a missing one is added at the end.
     */
    private static ObjectNode migrateDuotone(ObjectNode supports) {
        JsonNode color = supports.get("color");
        JsonNode legacy = color instanceof ObjectNode ? color.get("__experimentalDuotone") : null;
        if (legacy == null || legacy.isNull()) {
            return supports;
        }
        JsonNode filter = supports.get("filter");
        JsonNode current = filter instanceof ObjectNode ? filter.get("duotone") : null;
        if (current != null && !current.isNull()) {
            return supports;
        }
        ObjectNode migrated = supports.deepCopy();
        ObjectNode target;
        if (filter instanceof ObjectNode) {
            target = (ObjectNode) migrated.get("filter");
        } else {
            target = NODES.objectNode();
            if (filter instanceof ArrayNode list) {
                for (int i = 0; i < list.size(); i++) {
                    target.set(Integer.toString(i), list.get(i).deepCopy());
                }
            }
            migrated.set("filter", target);
        }
        target.put("duotone", phpTruthy(legacy));
        return migrated;
    }

    /** PHP's {@code (bool)} cast of a decoded JSON value. */
    static boolean phpTruthy(JsonNode node) {
        if (node.isBoolean()) {
            return node.booleanValue();
        }
        if (node.isNumber()) {
            return node.isIntegralNumber() ? node.bigIntegerValue().signum() != 0 : node.doubleValue() != 0.0;
        }
        if (node.isTextual()) {
            return !node.textValue().isEmpty() && !"0".equals(node.textValue());
        }
        if (node.isContainerNode()) {
            return !node.isEmpty();
        }
        return false;
    }

    private static Optional<String> text(JsonNode json, String key) {
        JsonNode value = json.get(key);
        return value != null && value.isTextual() ? Optional.of(value.textValue()) : Optional.empty();
    }

    private static Optional<ObjectNode> object(JsonNode json, String key) {
        return json.get(key) instanceof ObjectNode object ? Optional.of(object) : Optional.empty();
    }

    private static Optional<List<String>> strings(JsonNode json, String key) {
        if (!(json.get(key) instanceof ArrayNode array)) {
            return Optional.empty();
        }
        List<String> list = new ArrayList<>(array.size());
        for (JsonNode item : array) {
            if (!item.isTextual()) {
                return Optional.empty();
            }
            list.add(item.textValue());
        }
        return Optional.of(list);
    }

    /** Whether {@code name} is {@code <namespace>/<name>} in lower-case ASCII letters, digits and dashes. */
    static boolean validName(String name) {
        int slash = name.indexOf('/');
        return slash > 0 && validPart(name, 0, slash) && validPart(name, slash + 1, name.length());
    }

    private static boolean validPart(String name, int from, int to) {
        if (from >= to || !lowerLetter(name.charAt(from))) {
            return false;
        }
        for (int i = from + 1; i < to; i++) {
            char c = name.charAt(i);
            if (!lowerLetter(c) && !(c >= '0' && c <= '9') && c != '-') {
                return false;
            }
        }
        return true;
    }

    private static boolean lowerLetter(char c) {
        return c >= 'a' && c <= 'z';
    }

    public String name() {
        return name;
    }

    /** The title; empty when none is set. */
    public String title() {
        return title;
    }

    /** The description; empty when none is set. */
    public String description() {
        return description;
    }

    /** The block API version; 1 when none is set. */
    public int apiVersion() {
        return apiVersion;
    }

    /** The icon: a Dashicon name, an SVG string or an object. */
    public Optional<JsonNode> icon() {
        return Optional.ofNullable(icon).map(JsonNode::deepCopy);
    }

    public Optional<String> category() {
        return Optional.ofNullable(category);
    }

    public List<String> keywords() {
        return keywords;
    }

    public Optional<List<String>> parent() {
        return Optional.ofNullable(parent);
    }

    public Optional<List<String>> ancestor() {
        return Optional.ofNullable(ancestor);
    }

    public Optional<List<String>> allowedBlocks() {
        return Optional.ofNullable(allowedBlocks);
    }

    /** The attributes the type declares, in declaration order (without those its supports add). */
    public ObjectNode declaredAttributes() {
        return attributes.deepCopy();
    }

    public ObjectNode providesContext() {
        return providesContext.deepCopy();
    }

    public List<String> usesContext() {
        return usesContext;
    }

    public ObjectNode selectors() {
        return selectors.deepCopy();
    }

    /**
     * The type's {@code supports}, read only: the same tree on every call, which refuses any change with {@link
     * UnsupportedOperationException} (take {@code deepCopy()} for a tree to change). Renders ask for it once per block,
     * so it is not copied.
     */
    public ObjectNode supports() {
        return supports;
    }

    /** A read-only copy of {@code node}: its objects and arrays, at every depth, refuse any change. */
    static ObjectNode frozen(ObjectNode node) {
        return (ObjectNode) freeze(node);
    }

    private static JsonNode freeze(JsonNode node) {
        if (node instanceof ObjectNode object) {
            Map<String, JsonNode> children = new LinkedHashMap<>();
            object.properties().forEach(entry -> children.put(entry.getKey(), freeze(entry.getValue())));
            return new ObjectNode(NODES, Collections.unmodifiableMap(children));
        }
        if (node instanceof ArrayNode array) {
            List<JsonNode> items = new ArrayList<>(array.size());
            array.forEach(item -> items.add(freeze(item)));
            return new ArrayNode(NODES, Collections.unmodifiableList(items));
        }
        // the other nodes are values that cannot change
        return node;
    }

    public ArrayNode styles() {
        return styles.deepCopy();
    }

    public Optional<String> textdomain() {
        return Optional.ofNullable(textdomain);
    }

    public Optional<JsonNode> example() {
        return Optional.ofNullable(example).map(JsonNode::deepCopy);
    }

    public ArrayNode variations() {
        return variations.deepCopy();
    }

    public ObjectNode blockHooks() {
        return blockHooks.deepCopy();
    }

    public List<String> editorScriptHandles() {
        return editorScriptHandles;
    }

    public List<String> scriptHandles() {
        return scriptHandles;
    }

    public List<String> viewScriptHandles() {
        return viewScriptHandles;
    }

    public List<String> viewScriptModuleIds() {
        return viewScriptModuleIds;
    }

    public List<String> editorStyleHandles() {
        return editorStyleHandles;
    }

    public List<String> styleHandles() {
        return styleHandles;
    }

    public List<String> viewStyleHandles() {
        return viewStyleHandles;
    }

    @Override
    public String toString() {
        return "BlockType[" + name + "]";
    }

    /** Builds a {@link BlockType}; every node passed in is copied. */
    public static final class Builder {

        private final String name;
        private String title = "";
        private String description = "";
        private int apiVersion = 1;
        private JsonNode icon;
        private String category;
        private List<String> keywords = List.of();
        private List<String> parent;
        private List<String> ancestor;
        private List<String> allowedBlocks;
        private ObjectNode attributes = NODES.objectNode();
        private ObjectNode providesContext = NODES.objectNode();
        private List<String> usesContext = List.of();
        private ObjectNode selectors = NODES.objectNode();
        private ObjectNode supports = NODES.objectNode();
        private ArrayNode styles = NODES.arrayNode();
        private String textdomain;
        private JsonNode example;
        private ArrayNode variations = NODES.arrayNode();
        private ObjectNode blockHooks = NODES.objectNode();
        private List<String> editorScriptHandles = List.of();
        private List<String> scriptHandles = List.of();
        private List<String> viewScriptHandles = List.of();
        private List<String> viewScriptModuleIds = List.of();
        private List<String> editorStyleHandles = List.of();
        private List<String> styleHandles = List.of();
        private List<String> viewStyleHandles = List.of();

        private Builder(String name) {
            if (name == null || !validName(name)) {
                throw new IllegalArgumentException("QuarkWord: a block type name is <namespace>/<name> in lower-case"
                        + " letters, digits and dashes: " + name);
            }
            this.name = name;
        }

        public Builder title(String title) {
            this.title = Objects.requireNonNull(title, "title");
            return this;
        }

        public Builder description(String description) {
            this.description = Objects.requireNonNull(description, "description");
            return this;
        }

        public Builder apiVersion(int apiVersion) {
            this.apiVersion = apiVersion;
            return this;
        }

        public Builder icon(JsonNode icon) {
            this.icon = icon.deepCopy();
            return this;
        }

        public Builder category(String category) {
            this.category = Objects.requireNonNull(category, "category");
            return this;
        }

        public Builder keywords(List<String> keywords) {
            this.keywords = List.copyOf(keywords);
            return this;
        }

        public Builder parent(List<String> parent) {
            this.parent = List.copyOf(parent);
            return this;
        }

        public Builder ancestor(List<String> ancestor) {
            this.ancestor = List.copyOf(ancestor);
            return this;
        }

        public Builder allowedBlocks(List<String> allowedBlocks) {
            this.allowedBlocks = List.copyOf(allowedBlocks);
            return this;
        }

        /** The declared attributes, in declaration order. */
        public Builder attributes(ObjectNode attributes) {
            this.attributes = attributes.deepCopy();
            return this;
        }

        public Builder providesContext(ObjectNode providesContext) {
            this.providesContext = providesContext.deepCopy();
            return this;
        }

        public Builder usesContext(List<String> usesContext) {
            this.usesContext = List.copyOf(usesContext);
            return this;
        }

        public Builder selectors(ObjectNode selectors) {
            this.selectors = selectors.deepCopy();
            return this;
        }

        public Builder supports(ObjectNode supports) {
            this.supports = supports.deepCopy();
            return this;
        }

        public Builder styles(ArrayNode styles) {
            this.styles = styles.deepCopy();
            return this;
        }

        public Builder textdomain(String textdomain) {
            this.textdomain = Objects.requireNonNull(textdomain, "textdomain");
            return this;
        }

        public Builder example(JsonNode example) {
            this.example = example.deepCopy();
            return this;
        }

        public Builder variations(ArrayNode variations) {
            this.variations = variations.deepCopy();
            return this;
        }

        public Builder blockHooks(ObjectNode blockHooks) {
            this.blockHooks = blockHooks.deepCopy();
            return this;
        }

        public Builder editorScriptHandles(List<String> handles) {
            this.editorScriptHandles = List.copyOf(handles);
            return this;
        }

        public Builder scriptHandles(List<String> handles) {
            this.scriptHandles = List.copyOf(handles);
            return this;
        }

        public Builder viewScriptHandles(List<String> handles) {
            this.viewScriptHandles = List.copyOf(handles);
            return this;
        }

        public Builder viewScriptModuleIds(List<String> ids) {
            this.viewScriptModuleIds = List.copyOf(ids);
            return this;
        }

        public Builder editorStyleHandles(List<String> handles) {
            this.editorStyleHandles = List.copyOf(handles);
            return this;
        }

        public Builder styleHandles(List<String> handles) {
            this.styleHandles = List.copyOf(handles);
            return this;
        }

        public Builder viewStyleHandles(List<String> handles) {
            this.viewStyleHandles = List.copyOf(handles);
            return this;
        }

        public BlockType build() {
            return new BlockType(this);
        }
    }
}
