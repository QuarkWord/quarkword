package org.quarkword.theme.runtime;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.core.exc.StreamConstraintsException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import org.quarkword.theme.ThemeDeclaration;
import org.quarkword.theme.ThemeDeclaration.BlockStyle;
import org.quarkword.theme.ThemeDeclaration.PatternCategory;
import org.quarkword.theme.ThemeDeclaration.Style;
import org.quarkword.theme.ThemeDeclaration.SupportCall;

/**
 * Reads a theme's {@code quarkword-theme.json} and checks it: every key is known, every value has its type, and every
 * file it names is a file of the theme that the theme file route serves. The first problem found is a
 * {@link DeclarationException} naming the JSON pointer of the value at fault. Nothing else is thrown, for any input,
 * and the work is linear in the size of the text.
 *
 * <p>Support arguments WordPress would store and then fail on are refused here: a {@code post-thumbnails} argument
 * that is not a list, a {@code custom-logo} argument that is not an object or list, and a {@code custom-header} or
 * {@code custom-background} argument that is a text, a number or true. The calls WordPress refuses with a notice are
 * read as they are; {@link DeclaredSupports} gives the notices.
 */
public final class DeclarationReader {

    /** The file name, in a theme's directory. */
    public static final String FILE = "quarkword-theme.json";

    /** The most characters a declaration may have (4 MiB). */
    public static final int MAX_CHARACTERS = 4 * 1024 * 1024;

    /** The most JSON values (objects, lists, texts, numbers, booleans and nulls) in a declaration. */
    public static final int MAX_VALUES = 20_000;

    /** The most entries in one of the declaration's lists ({@code supports}, {@code styles} and the others). */
    public static final int MAX_ENTRIES = 1_000;

    /** The deepest nesting of lists and objects. */
    public static final int MAX_DEPTH = 64;

    /** The longest key. */
    public static final int MAX_KEY_LENGTH = 50_000;

    /** The longest number, in characters. */
    public static final int MAX_NUMBER_LENGTH = 1_000;

    /** The widest content width. */
    public static final int MAX_CONTENT_WIDTH = 100_000;

    private static final ObjectMapper JSON = new ObjectMapper(JsonFactory.builder()
            .streamReadConstraints(StreamReadConstraints.builder()
                    .maxNestingDepth(MAX_DEPTH)
                    .maxNameLength(MAX_KEY_LENGTH)
                    .maxNumberLength(MAX_NUMBER_LENGTH)
                    .build())
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .build());

    private static final Set<String> ROOT_KEYS = Set.of(
            "version",
            "compatibleWith",
            "contentWidth",
            "supports",
            "removeSupports",
            "editorStyles",
            "styles",
            "blockStyles",
            "patternCategories",
            "bindingSources");
    private static final Set<String> STYLE_KEYS = Set.of("handle", "src", "deps", "ver", "media", "path");
    private static final Set<String> BLOCK_STYLE_KEYS = Set.of("block", "name", "label", "inlineStyle");
    private static final Set<String> CATEGORY_KEYS = Set.of("name", "label", "description");

    /**
     * The block bindings sources a theme may declare: the sources QuarkWord implements in Java for the themes whose
     * {@code functions.php} registers them, each answering only while a theme declaring it (or a child of one)
     * is active.
     */
    private static final List<String> BINDING_SOURCES = List.of(FormatBindingSource.NAME);

    /** The characters WordPress's stylesheet pattern leaves out of a theme directory name. */
    private static final String NOT_IN_STYLESHEET = "/:<>*?\"|";

    private static final int SHOWN = 80;
    private static final int PARSER_SHOWN = 300;

    private DeclarationReader() {}

    /**
     * Reads a declaration.
     *
     * @param json the text of the file
     * @param themeFiles the indexed files of the declaring theme, relative to it
     * @return the declaration
     * @throws DeclarationException at the first problem
     */
    public static ThemeDeclaration read(String json, Set<String> themeFiles) throws DeclarationException {
        return read(json, themeFiles, null);
    }

    /**
     * Reads a declaration, also refusing a {@code compatibleWith} that names the declaring theme itself.
     *
     * @param json the text of the file
     * @param themeFiles the indexed files of the declaring theme, relative to it
     * @param stylesheet the declaring theme's stylesheet, or null
     * @return the declaration
     * @throws DeclarationException at the first problem
     */
    public static ThemeDeclaration read(String json, Set<String> themeFiles, String stylesheet)
            throws DeclarationException {
        try {
            return new DeclarationReader.Reading(themeFiles == null ? Set.of() : themeFiles, stylesheet)
                    .declaration(parse(json));
        } catch (DeclarationException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new DeclarationException("", "cannot be read (" + e.getClass().getSimpleName() + ")");
        }
    }

    private static JsonNode parse(String json) throws DeclarationException {
        if (json == null || json.isBlank()) {
            throw new DeclarationException("", "is empty, not a JSON object");
        }
        if (json.length() > MAX_CHARACTERS) {
            throw new DeclarationException("", "is larger than " + MAX_CHARACTERS + " characters");
        }
        JsonNode root;
        JsonParser parser = null;
        try {
            parser = JSON.getFactory().createParser(json);
            root = JSON.readTree(parser);
            if (parser.nextToken() != null) {
                throw new DeclarationException("", "not valid JSON: more text after the JSON object");
            }
        } catch (StreamConstraintsException e) {
            throw new DeclarationException(where(parser), limit(e));
        } catch (JsonProcessingException e) {
            throw new DeclarationException(
                    where(parser), "not valid JSON: " + shown(e.getOriginalMessage(), PARSER_SHOWN));
        } catch (IOException e) {
            throw new DeclarationException("", "cannot be read (" + e.getClass().getSimpleName() + ")");
        } finally {
            if (parser != null) {
                try {
                    parser.close();
                } catch (IOException e) {
                    // a parser over a string holds nothing to release
                }
            }
        }
        if (root == null || root.isMissingNode()) {
            throw new DeclarationException("", "is empty, not a JSON object");
        }
        return root;
    }

    /** Which of the parser's limits the text is over. */
    private static String limit(StreamConstraintsException e) {
        String message = e.getOriginalMessage() == null ? "" : e.getOriginalMessage();
        if (message.startsWith("Document nesting depth")) {
            return "nested deeper than " + MAX_DEPTH + " levels";
        }
        if (message.startsWith("Name length")) {
            return "has a key longer than " + MAX_KEY_LENGTH + " characters";
        }
        if (message.startsWith("Number value length") || message.startsWith("Number length")) {
            return "has a number longer than " + MAX_NUMBER_LENGTH + " characters";
        }
        return "is over a limit of the JSON reader: " + shown(message, PARSER_SHOWN);
    }

    /** The pointer of the place the parser stopped at, when it can tell. */
    private static String where(JsonParser parser) {
        if (parser != null && parser.getParsingContext() != null) {
            return printable(parser.getParsingContext().pathAsPointer().toString());
        }
        return "";
    }

    /** One reading of one file. */
    private static final class Reading {

        private final Set<String> files;
        private final String stylesheet;

        Reading(Set<String> files, String stylesheet) {
            this.files = files;
            this.stylesheet = stylesheet;
        }

        ThemeDeclaration declaration(JsonNode root) throws DeclarationException {
            scan(root);
            object(root, "", ROOT_KEYS);
            JsonNode version = root.get("version");
            if (version == null) {
                throw new DeclarationException("/version", "is missing");
            }
            if (!version.isIntegralNumber() || !version.canConvertToInt() || version.intValue() != 1) {
                throw new DeclarationException("/version", "must be 1");
            }
            return new ThemeDeclaration(
                    1,
                    compatibleWith(root.get("compatibleWith")),
                    contentWidth(root.get("contentWidth")),
                    supports(root.get("supports")),
                    texts(root.get("removeSupports"), "/removeSupports"),
                    editorStyles(root.get("editorStyles")),
                    styles(root.get("styles")),
                    blockStyles(root.get("blockStyles")),
                    patternCategories(root.get("patternCategories")),
                    bindingSources(root.get("bindingSources")));
        }

        /** Counts the values and refuses a NUL character in any key or text, before anything else is read. */
        private void scan(JsonNode root) throws DeclarationException {
            record Pending(JsonNode node, String pointer) {}
            Deque<Pending> pending = new ArrayDeque<>();
            pending.push(new Pending(root, ""));
            int values = 0;
            while (!pending.isEmpty()) {
                Pending next = pending.pop();
                if (++values > MAX_VALUES) {
                    throw new DeclarationException("", "has more than " + MAX_VALUES + " values");
                }
                JsonNode node = next.node();
                if (node.isTextual() && node.textValue().indexOf('\u0000') >= 0) {
                    throw new DeclarationException(next.pointer(), "contains a NUL character");
                }
                if (node.isObject()) {
                    for (Map.Entry<String, JsonNode> field : node.properties()) {
                        String pointer = child(next.pointer(), field.getKey());
                        if (field.getKey().indexOf('\u0000') >= 0) {
                            throw new DeclarationException(pointer, "the key contains a NUL character");
                        }
                        pending.push(new Pending(field.getValue(), pointer));
                    }
                } else if (node.isArray()) {
                    for (int i = 0; i < node.size(); i++) {
                        pending.push(new Pending(node.get(i), next.pointer() + "/" + i));
                    }
                }
            }
        }

        private Optional<String> compatibleWith(JsonNode node) throws DeclarationException {
            if (node == null) {
                return Optional.empty();
            }
            String value = text(node, "/compatibleWith");
            if (!stylesheetName(value)) {
                throw new DeclarationException(
                        "/compatibleWith",
                        "\"" + shown(value) + "\" is not a theme directory name (one or two non-empty parts"
                                + " separated by /, without : < > * ? \" or |)");
            }
            if (value.equals(stylesheet)) {
                throw new DeclarationException("/compatibleWith", "names the theme itself");
            }
            return Optional.of(value);
        }

        private OptionalInt contentWidth(JsonNode node) throws DeclarationException {
            if (node == null) {
                return OptionalInt.empty();
            }
            if (!node.isIntegralNumber()
                    || !node.canConvertToInt()
                    || node.intValue() < 1
                    || node.intValue() > MAX_CONTENT_WIDTH) {
                throw new DeclarationException(
                        "/contentWidth", "must be a whole number of pixels from 1 to " + MAX_CONTENT_WIDTH);
            }
            return OptionalInt.of(node.intValue());
        }

        private List<SupportCall> supports(JsonNode node) throws DeclarationException {
            List<SupportCall> calls = new ArrayList<>();
            int i = 0;
            for (JsonNode entry : list(node, "/supports")) {
                String pointer = "/supports/" + i++;
                if (!entry.isArray()
                        || entry.isEmpty()
                        || !entry.get(0).isTextual()
                        || entry.get(0).textValue().isEmpty()) {
                    throw new DeclarationException(
                            pointer, "must be a list starting with the feature name, as [\"align-wide\"]");
                }
                String feature = entry.get(0).textValue();
                List<JsonNode> args = new ArrayList<>();
                for (int a = 1; a < entry.size(); a++) {
                    args.add(entry.get(a));
                }
                if (!args.isEmpty()) {
                    checkArgument(feature, args.get(0), pointer + "/1");
                }
                calls.add(new SupportCall(feature, args));
            }
            return calls;
        }

        /** Refuses the first arguments that WordPress stores and then fails on. */
        private static void checkArgument(String feature, JsonNode arg, String pointer) throws DeclarationException {
            boolean array = arg.isArray() || arg.isObject();
            switch (feature) {
                case "post-thumbnails" -> {
                    if (!array) {
                        throw new DeclarationException(
                                pointer, "post-thumbnails takes a list of post types (WordPress fails on any other)");
                    }
                }
                case "custom-logo" -> {
                    if (!array) {
                        throw new DeclarationException(
                                pointer, "custom-logo takes an object of settings (WordPress fails on any other)");
                    }
                }
                case "custom-header", "custom-background" -> {
                    if (arg.isTextual() || arg.isNumber() || (arg.isBoolean() && arg.booleanValue())) {
                        throw new DeclarationException(
                                pointer,
                                feature + " takes an object of settings (WordPress fails on a text, a number or"
                                        + " true)");
                    }
                }
                default -> {
                    // stored as given
                }
            }
        }

        private List<String> editorStyles(JsonNode node) throws DeclarationException {
            List<String> styles = texts(node, "/editorStyles");
            for (int i = 0; i < styles.size(); i++) {
                servedFile(styles.get(i), "/editorStyles/" + i);
            }
            return styles;
        }

        private List<Style> styles(JsonNode node) throws DeclarationException {
            List<Style> styles = new ArrayList<>();
            Map<String, Integer> handles = new HashMap<>();
            int i = 0;
            for (JsonNode entry : list(node, "/styles")) {
                String pointer = "/styles/" + i;
                object(entry, pointer, STYLE_KEYS);
                String handle = name(required(entry, "handle", pointer), pointer + "/handle");
                Integer earlier = handles.putIfAbsent(handle, i);
                if (earlier != null) {
                    throw new DeclarationException(
                            pointer + "/handle",
                            "the handle \"" + shown(handle) + "\" is used by /styles/" + earlier + " too");
                }
                String src = text(required(entry, "src", pointer), pointer + "/src");
                servedFile(src, pointer + "/src");
                JsonNode ver = entry.get("ver");
                JsonNode media = entry.get("media");
                JsonNode path = entry.get("path");
                if (path != null && !path.isBoolean()) {
                    throw new DeclarationException(pointer + "/path", "must be true or false");
                }
                styles.add(new Style(
                        handle,
                        src,
                        texts(entry.get("deps"), pointer + "/deps"),
                        ver == null ? Optional.empty() : Optional.of(text(ver, pointer + "/ver")),
                        media == null ? "all" : text(media, pointer + "/media"),
                        path != null && path.booleanValue()));
                i++;
            }
            return styles;
        }

        private List<BlockStyle> blockStyles(JsonNode node) throws DeclarationException {
            List<BlockStyle> styles = new ArrayList<>();
            int i = 0;
            for (JsonNode entry : list(node, "/blockStyles")) {
                String pointer = "/blockStyles/" + i++;
                object(entry, pointer, BLOCK_STYLE_KEYS);
                JsonNode inline = entry.get("inlineStyle");
                styles.add(new BlockStyle(
                        name(required(entry, "block", pointer), pointer + "/block"),
                        name(required(entry, "name", pointer), pointer + "/name"),
                        text(required(entry, "label", pointer), pointer + "/label"),
                        inline == null ? Optional.empty() : Optional.of(text(inline, pointer + "/inlineStyle"))));
            }
            return styles;
        }

        private List<PatternCategory> patternCategories(JsonNode node) throws DeclarationException {
            List<PatternCategory> categories = new ArrayList<>();
            int i = 0;
            for (JsonNode entry : list(node, "/patternCategories")) {
                String pointer = "/patternCategories/" + i++;
                object(entry, pointer, CATEGORY_KEYS);
                JsonNode description = entry.get("description");
                categories.add(new PatternCategory(
                        name(required(entry, "name", pointer), pointer + "/name"),
                        text(required(entry, "label", pointer), pointer + "/label"),
                        description == null
                                ? Optional.empty()
                                : Optional.of(text(description, pointer + "/description"))));
            }
            return categories;
        }

        private List<String> bindingSources(JsonNode node) throws DeclarationException {
            List<String> sources = texts(node, "/bindingSources");
            for (int i = 0; i < sources.size(); i++) {
                if (!bindingName(sources.get(i))) {
                    throw new DeclarationException(
                            "/bindingSources/" + i,
                            "\"" + shown(sources.get(i)) + "\" is not a namespace and a name of lower-case letters,"
                                    + " digits and hyphens separated by / (as theme/format)");
                }
                if (!BINDING_SOURCES.contains(sources.get(i))) {
                    throw new DeclarationException(
                            "/bindingSources/" + i,
                            "\"" + shown(sources.get(i)) + "\" is not a block bindings source QuarkWord provides (only "
                                    + String.join(", ", BINDING_SOURCES) + ")");
                }
            }
            return sources;
        }

        /** A file the theme file route serves: an indexed file of the theme, not under qute/ and not PHP. */
        private void servedFile(String file, String pointer) throws DeclarationException {
            if (file.equals("qute") || file.startsWith("qute/")) {
                throw new DeclarationException(
                        pointer, "\"" + shown(file) + "\" is under qute/, which is never served");
            }
            if (file.toLowerCase(Locale.ROOT).endsWith(".php")) {
                throw new DeclarationException(pointer, "\"" + shown(file) + "\" is a PHP file, which is never served");
            }
            if (!files.contains(file)) {
                throw new DeclarationException(pointer, "\"" + shown(file) + "\" is not a file of the theme");
            }
        }

        private static void object(JsonNode node, String pointer, Set<String> keys) throws DeclarationException {
            if (!node.isObject()) {
                throw new DeclarationException(pointer, "must be a JSON object");
            }
            Iterator<String> names = node.fieldNames();
            while (names.hasNext()) {
                String key = names.next();
                if (!keys.contains(key)) {
                    throw new DeclarationException(child(pointer, key), "unknown key");
                }
            }
        }

        private static JsonNode required(JsonNode object, String key, String pointer) throws DeclarationException {
            JsonNode value = object.get(key);
            if (value == null) {
                throw new DeclarationException(pointer + "/" + key, "is missing");
            }
            return value;
        }

        private static JsonNode list(JsonNode node, String pointer) throws DeclarationException {
            if (node == null) {
                return JSON.createArrayNode();
            }
            if (!node.isArray()) {
                throw new DeclarationException(pointer, "must be a list");
            }
            if (node.size() > MAX_ENTRIES) {
                throw new DeclarationException(pointer, "has more than " + MAX_ENTRIES + " entries");
            }
            return node;
        }

        private static List<String> texts(JsonNode node, String pointer) throws DeclarationException {
            List<String> texts = new ArrayList<>();
            int i = 0;
            for (JsonNode entry : list(node, pointer)) {
                texts.add(name(entry, pointer + "/" + i++));
            }
            return texts;
        }

        private static String text(JsonNode node, String pointer) throws DeclarationException {
            if (!node.isTextual()) {
                throw new DeclarationException(pointer, "must be a string");
            }
            return node.textValue();
        }

        /** A text that must not be empty. */
        private static String name(JsonNode node, String pointer) throws DeclarationException {
            String text = text(node, pointer);
            if (text.isEmpty()) {
                throw new DeclarationException(pointer, "must not be empty");
            }
            return text;
        }
    }

    /** WordPress's stylesheet pattern: one or two non-empty parts without {@code / : < > * ? " |}. */
    static boolean stylesheetName(String value) {
        int slash = value.indexOf('/');
        if (slash < 0) {
            return part(value);
        }
        return part(value.substring(0, slash)) && part(value.substring(slash + 1));
    }

    private static boolean part(String part) {
        if (part.isEmpty()) {
            return false;
        }
        for (int i = 0; i < part.length(); i++) {
            if (NOT_IN_STYLESHEET.indexOf(part.charAt(i)) >= 0) {
                return false;
            }
        }
        return true;
    }

    /** {@code namespace/name}, each part of {@code a-z}, {@code 0-9} and {@code -}. */
    static boolean bindingName(String value) {
        int slash = value.indexOf('/');
        return slash > 0
                && slash < value.length() - 1
                && bindingPart(value, 0, slash)
                && bindingPart(value, slash + 1, value.length());
    }

    private static boolean bindingPart(String value, int from, int to) {
        for (int i = from; i < to; i++) {
            char c = value.charAt(i);
            if (!((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-')) {
                return false;
            }
        }
        return true;
    }

    /** The pointer of a key inside an object: {@code ~} and {@code /} escaped, as JSON pointers do. */
    private static String child(String pointer, String key) {
        return pointer + "/" + printable(key.replace("~", "~0").replace("/", "~1"));
    }

    /** A value for a message: control characters escaped, cut after {@value #SHOWN} characters. */
    private static String shown(String value) {
        return shown(value, SHOWN);
    }

    private static String shown(String value, int limit) {
        String text = value == null ? "" : value;
        String cut = text.length() > limit ? text.substring(0, limit) : text;
        return printable(cut) + (cut.length() < text.length() ? "\u2026" : "");
    }

    private static String printable(String text) {
        StringBuilder out = null;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < 0x20 || c == 0x7f) {
                if (out == null) {
                    out = new StringBuilder(text.length() + 8).append(text, 0, i);
                }
                out.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
            } else if (out != null) {
                out.append(c);
            }
        }
        return out == null ? text : out.toString();
    }
}
