package org.quarkword.lib.wpinteractivity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.quarkword.lib.phpjson.PhpJson;
import org.quarkword.lib.phpjson.PhpNumbers;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.lib.wphtml.TagQuery;
import org.quarkword.lib.wpkses.Kses;

/**
 * One {@code process_directives} call: WordPress's walk over the tags of the markup, its namespace and context stacks,
 * and the directives it runs on each element. Iterative: no input depth reaches the Java stack.
 *
 * <p>The walk visits every opening and closing tag in document order on one {@link HtmlTagProcessor}. An opener with
 * a {@code data-wp-each-child} attribute is skipped with its content; SVG and MATH elements are skipped with their
 * content; an opener whose element visits its closer is pushed on the tag stack, and a closer must match the top of
 * it. The directives of an element run on its opener ("enter", in the order interactive, router region, context, bind,
 * class, style, text, each) and on its closer ("exit", in the reverse order), both on the opener for an element that
 * never visits its closer. A closer that does not match, or an element left open, makes the walk unbalanced: the
 * markup then comes back unprocessed.
 */
final class Walk {

    /** The directives with a server side, in the order they run on an opener. */
    static final List<String> PREFIXES =
            List.of("interactive", "router-region", "context", "bind", "class", "style", "text", "each");

    /** WordPress's function name for the notices of the walk. */
    static final String WALK_FUNCTION = "WP_Interactivity_API::_process_directives";

    /** WordPress's function name for the notices raised while skipping an SVG or MATH element. */
    static final String SKIP_FUNCTION = "WP_Interactivity_API_Directives_Processor::skip_to_tag_closer";

    /** WordPress's function name for the notices of {@code data-wp-bind}. */
    static final String BIND_FUNCTION = "WP_Interactivity_API::data_wp_bind_processor";

    /** WordPress's function name for the notice of a refused seek. */
    static final String SEEK_FUNCTION = "WP_HTML_Tag_Processor::seek";

    /** WordPress's text, taken from its output: a refused seek of the tag processor. */
    static final String SEEK_MESSAGE = "Too many calls to seek() - this can lead to performance issues.";

    /** QuarkWord's function name for the notice of a namespace that is a JSON array or object. */
    static final String INTERACTIVE_FUNCTION = "WP_Interactivity_API::data_wp_interactive_processor";

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;
    private static final TagQuery ALL_TAGS = TagQuery.any().visitingClosers();

    private final Interactivity api;
    private final Evaluation evaluation;
    /** The namespace stack: strings, or the other values WordPress pushes ({@code false} at the top level). */
    private final List<JsonNode> namespaces = new ArrayList<>();
    /** The context stack: each entry maps namespaces to their context. */
    private final List<ObjectNode> contexts = new ArrayList<>();
    /** The attributes of the element whose directives are running; null between elements. */
    private Map<String, JsonNode> element;

    Walk(Interactivity api) {
        this.api = api;
        this.evaluation = new Evaluation(api, this);
    }

    /** An element on the tag stack: its upper-case tag name and the known directive prefixes it carries. */
    private record Tag(String name, List<String> prefixes) {}

    /**
     * Walks {@code html} with a new tag processor and tag stack (the namespace and context stacks are this call's):
     * the processed markup, or null when the markup is unbalanced for the walk, the two stacks then cut back to their
     * sizes at the start.
     *
     * @param eachNesting how many expanded {@code data-wp-each} templates enclose {@code html}: 0 for the markup of
     *     the call, one more for each nested item walk
     */
    String process(String html, int eachNesting) {
        HtmlTagProcessor p = new HtmlTagProcessor(html);
        Deque<Tag> tags = new ArrayDeque<>();
        int namespaceDepth = namespaces.size();
        int contextDepth = contexts.size();
        boolean unbalanced = false;
        int[] seeks = {0};
        while (p.nextTag(ALL_TAGS)) {
            String tagName = p.getTag();
            if (tagName.equals("SVG") || tagName.equals("MATH")) {
                skipForeignElement(p, tagName);
                continue;
            }
            if (p.isTagCloser()) {
                Tag top = tags.peek();
                if (top == null || !top.name().equals(tagName)) {
                    unbalanced = true;
                    break;
                }
                tags.pop();
                if (!top.prefixes().isEmpty()) {
                    runExit(p, top.prefixes());
                }
                continue;
            }
            Optional<List<String>> eachChild = p.attributeNamesIfOpener("data-wp-each-child");
            if (eachChild.isEmpty()) {
                continue;
            }
            if (!eachChild.get().isEmpty()) {
                p.nextBalancedTagCloserTag();
                continue;
            }
            List<String> prefixes = prefixes(p);
            boolean visitsCloser = p.hasAndVisitsItsCloserTag();
            if (visitsCloser) {
                tags.push(new Tag(tagName, prefixes));
            }
            if (prefixes.isEmpty()) {
                continue;
            }
            element = attributes(p);
            try {
                for (String prefix : prefixes) {
                    enter(p, prefix, seeks);
                }
                if (!visitsCloser) {
                    runExit(p, prefixes);
                }
            } finally {
                element = null;
            }
        }
        if (unbalanced || !tags.isEmpty()) {
            cut(namespaces, namespaceDepth);
            cut(contexts, contextDepth);
            return null;
        }
        return p.getUpdatedHtml();
    }

    private static void cut(List<?> stack, int size) {
        while (stack.size() > size) {
            stack.remove(stack.size() - 1);
        }
    }

    /** The known directive prefixes of the opener, once each, in the order they run. */
    private static List<String> prefixes(HtmlTagProcessor p) {
        List<String> found = new ArrayList<>(2);
        for (String name : p.getAttributeNamesWithPrefix(DirectiveNames.PREFIX)) {
            DirectiveNames.Name parsed = DirectiveNames.parse(name);
            if (parsed != null && PREFIXES.contains(parsed.prefix()) && !found.contains(parsed.prefix())) {
                found.add(parsed.prefix());
            }
        }
        if (found.size() > 1) {
            found.sort((a, b) -> Integer.compare(PREFIXES.indexOf(a), PREFIXES.indexOf(b)));
        }
        return found;
    }

    /** The opener's attributes as WordPress's current element records them: lower-case names, boolean ones true. */
    private static Map<String, JsonNode> attributes(HtmlTagProcessor p) {
        Map<String, JsonNode> attributes = new LinkedHashMap<>();
        for (String name : p.getAttributeNamesWithPrefix("")) {
            String value = p.getAttribute(name);
            attributes.put(name, value == null ? BooleanNode.TRUE : TextNode.valueOf(value));
        }
        return Collections.unmodifiableMap(attributes);
    }

    /** On an SVG or MATH tag: the notice for its directives, then on to its closer, noticing directives inside. */
    private void skipForeignElement(HtmlTagProcessor p, String tagName) {
        Optional<List<String>> names = p.attributeNamesIfOpener(DirectiveNames.PREFIX);
        if (names.isPresent() && !names.get().isEmpty()) {
            api.notice(new Notice(WALK_FUNCTION, directivesOnForeignTag(tagName, namespaceText(top()))));
        }
        p.skipToTagCloser(() -> api.notice(new Notice(SKIP_FUNCTION, directivesInsideForeignTag(tagName))));
    }

    private void runExit(HtmlTagProcessor p, List<String> prefixes) {
        for (int i = prefixes.size() - 1; i >= 0; i--) {
            switch (prefixes.get(i)) {
                case "interactive" -> namespaces.remove(namespaces.size() - 1);
                case "context" -> contexts.remove(contexts.size() - 1);
                default -> {}
            }
        }
    }

    private void enter(HtmlTagProcessor p, String prefix, int[] seeks) {
        switch (prefix) {
            case "interactive" -> interactive(p);
            case "router-region" -> routerRegion(p);
            case "context" -> context(p);
            case "bind" -> bind(p);
            case "class" -> classes(p);
            case "style" -> style(p);
            case "text" -> text(p, seeks);
            case "each" -> each(p);
            default -> throw new IllegalStateException(prefix);
        }
    }

    /** The top of the namespace stack; {@code false} when it is empty, as PHP's {@code end} gives it. */
    JsonNode top() {
        return namespaces.isEmpty() ? BooleanNode.FALSE : namespaces.get(namespaces.size() - 1);
    }

    /** The default namespace of a directive: the top of the namespace stack when it is a string, else null. */
    String defaultNamespace() {
        JsonNode top = top();
        return top.isTextual() ? top.textValue() : null;
    }

    /** The top of the context stack; null when it is empty. */
    ObjectNode context() {
        return contexts.isEmpty() ? null : contexts.get(contexts.size() - 1);
    }

    /** The attributes of the element whose directives are running; empty between elements. */
    Optional<Map<String, JsonNode>> element() {
        return Optional.ofNullable(element);
    }

    /** A namespace as PHP's string conversion prints it in a notice. */
    private static String namespaceText(JsonNode namespace) {
        return PhpValues.isArray(namespace) ? "Array" : PhpValues.string(namespace);
    }

    /** The entries of {@code prefix} on the current opener, in WordPress's order. */
    private List<Directive> entries(HtmlTagProcessor p, String prefix) {
        List<Directive> entries = new ArrayList<>(2);
        String defaultNamespace = defaultNamespace();
        for (String name : p.getAttributeNamesWithPrefix(DirectiveNames.PREFIX + prefix)) {
            DirectiveNames.Name parsed = DirectiveNames.parse(name);
            if (parsed == null || !parsed.prefix().equals(prefix)) {
                continue;
            }
            String written = p.getAttribute(name);
            DirectiveNames.Value value = DirectiveNames.value(written, defaultNamespace);
            entries.add(new Directive(
                    prefix, parsed.suffix(), parsed.uniqueId(), value.namespace(), value.value(), written));
        }
        if (entries.size() > 1) {
            Directive.sort(entries);
        }
        return entries;
    }

    /**
     * {@code data-wp-interactive} on enter: the value of the plain attribute, read as JSON, names the namespace (an
     * array by its {@code namespace} member, anything else by the text as written); it is pushed when PHP reads it as
     * true and it starts with a letter, digit, {@code _}, {@code -} or {@code /}, otherwise the current top is pushed
     * again. A namespace member that is a non-empty array, where WordPress stops with a {@code TypeError}, counts as
     * missing, with a notice.
     */
    private void interactive(HtmlTagProcessor p) {
        String written = p.getAttribute("data-wp-interactive");
        JsonNode candidate = null;
        if (written != null && !written.isEmpty() && !written.equals("0")) {
            Optional<JsonNode> decoded = PhpJson.decode(written).value();
            if (decoded.isPresent() && PhpValues.isArray(decoded.get())) {
                candidate = PhpMerge.get(decoded.get(), "namespace");
            } else {
                candidate = TextNode.valueOf(written);
            }
        }
        if (PhpValues.truthy(candidate) && (PhpValues.isArray(candidate) || PhpValues.isObject(candidate))) {
            api.notice(new Notice(INTERACTIVE_FUNCTION, arrayNamespace(written)));
            candidate = null;
        }
        if (PhpValues.truthy(candidate) && startsLikeNamespace(PhpValues.string(candidate))) {
            namespaces.add(candidate);
        } else {
            namespaces.add(top());
        }
    }

    private static boolean startsLikeNamespace(String text) {
        return !text.isEmpty() && DirectiveNames.isNamespaceChar(text.charAt(0));
    }

    /** {@code data-wp-router-region}: the first region of the request has effects outside the markup. */
    private void routerRegion(HtmlTagProcessor p) {
        // the router region's effects (router state, style, loading bar) are not built yet; the markup never changes
    }

    /**
     * {@code data-wp-context} on enter: the top context merged, as {@code array_replace_recursive} merges, with
     * {@code [namespace => value]} for each entry without a suffix that has a namespace (a value that is not an array
     * adds an empty array), then pushed.
     */
    private void context(HtmlTagProcessor p) {
        ObjectNode current = context();
        ObjectNode merged = current == null ? NODES.objectNode() : current;
        for (Directive entry : entries(p, "context")) {
            if (entry.suffix() != null || entry.namespace() == null) {
                continue;
            }
            ObjectNode source = NODES.objectNode();
            source.set(entry.namespace(), PhpValues.isArray(entry.value()) ? entry.value() : NODES.objectNode());
            merged = PhpMerge.replaceRecursiveShared(merged, source);
        }
        contexts.add(merged);
    }

    /**
     * {@code data-wp-bind--<attribute>}: for each entry with a suffix and no unique id, the attribute set to the value
     * or removed. Suffixes starting with {@code on} are refused with a notice.
     */
    private void bind(HtmlTagProcessor p) {
        for (Directive entry : entries(p, "bind")) {
            if (entry.suffixEmpty() || entry.uniqueId() != null) {
                continue;
            }
            String name = entry.suffix();
            if (name.startsWith("on")) {
                api.notice(new Notice(BIND_FUNCTION, eventHandlerRefused(name)));
                continue;
            }
            JsonNode result = evaluation.evaluate(entry);
            if (PhpValues.isFloat(result) && !Double.isFinite(result.doubleValue())) {
                api.notice(new Notice(BIND_FUNCTION, nonFiniteBind(name)));
                p.removeAttribute(name);
                continue;
            }
            if (PhpValues.isArray(result) || PhpValues.isObject(result)) {
                api.notice(new Notice(BIND_FUNCTION, nonScalarBind(name)));
                p.removeAttribute(name);
                continue;
            }
            boolean spelledOut = name.length() > 5 && name.charAt(4) == '-';
            if (PhpValues.isNull(result) || (result.isBoolean() && !result.booleanValue() && !spelledOut)) {
                p.removeAttribute(name);
            } else if (result.isBoolean()) {
                if (spelledOut) {
                    p.setAttribute(name, result.booleanValue() ? "true" : "false");
                } else {
                    p.setAttribute(name, true);
                }
            } else if (PhpValues.isInt(result)) {
                p.setAttribute(name, Long.toString(result.longValue()));
            } else if (result.isNumber()) {
                p.setAttribute(name, PhpNumbers.jsonFloat(result.doubleValue()));
            } else {
                p.setAttribute(name, result.textValue());
            }
        }
    }

    /**
     * {@code data-wp-class--<name>}: for each entry with a suffix, the class (the suffix, then {@code ---} and the
     * unique id when PHP reads it as true, so not for {@code "0"}) added when the value is true for PHP and removed
     * otherwise.
     */
    private void classes(HtmlTagProcessor p) {
        for (Directive entry : entries(p, "class")) {
            if (entry.suffixEmpty()) {
                continue;
            }
            String id = entry.uniqueId();
            String className = id == null || id.equals("0") ? entry.suffix() : entry.suffix() + "---" + id;
            if (PhpValues.truthy(evaluation.evaluate(entry))) {
                p.addClass(className);
            } else {
                p.removeClass(className);
            }
        }
    }

    /**
     * {@code data-wp-style--<property>}: for each entry with a suffix and no unique id, the {@code style} attribute
     * rebuilt ({@link StyleMerge}) when the value is true for PHP or the attribute is not empty, and removed when the
     * rebuilt text is empty. A value that is a non-empty array or an object, where WordPress stops with a
     * {@code TypeError}, counts as false, with a notice.
     */
    private void style(HtmlTagProcessor p) {
        for (Directive entry : entries(p, "style")) {
            if (entry.suffixEmpty() || entry.uniqueId() != null) {
                continue;
            }
            JsonNode value = evaluation.evaluate(entry);
            if (PhpValues.truthy(value) && (PhpValues.isArray(value) || PhpValues.isObject(value))) {
                evaluation.readAsMissing(entry);
                value = null;
            }
            String style = p.getAttribute("style");
            if (style == null || style.equals("0")) {
                style = "";
            }
            boolean truthy = PhpValues.truthy(value);
            if (truthy || !style.isEmpty()) {
                String merged = StyleMerge.merge(style, entry.suffix(), truthy ? PhpValues.string(value) : null);
                if (merged.isEmpty()) {
                    p.removeAttribute("style");
                } else {
                    p.setAttribute("style", merged);
                }
            }
        }
    }

    /**
     * {@code data-wp-text}: the plain entry, when its value is not empty for PHP, replaces the element's content up to
     * its balanced closer with the value escaped twice as {@code esc_html} escapes (a string, or a number as PHP's
     * string cast writes it), or with nothing for any other value. A string holding an unpaired surrogate, which no
     * UTF-8 text can hold, counts as the invalid text {@code esc_html} empties.
     */
    private void text(HtmlTagProcessor p, int[] seeks) {
        Directive plain = null;
        for (Directive entry : entries(p, "text")) {
            if (entry.suffix() == null && entry.uniqueId() == null && PhpValues.truthy(entry.value())) {
                plain = entry;
                break;
            }
        }
        if (plain == null) {
            return;
        }
        JsonNode result = evaluation.evaluate(plain);
        String content = "";
        if (result != null && (result.isTextual() || result.isNumber())) {
            String text = PhpValues.string(result);
            content = PhpValues.hasLoneSurrogate(text) ? "" : Kses.escAttr(text);
        }
        p.setContentBetweenBalancedTags(content);
        noticeRefusedSeeks(p, seeks);
    }

    /** {@code data-wp-each}: expands a template's items after it. */
    private void each(HtmlTagProcessor p) {
        // the template expansion is not built yet; the template is walked as any element
    }

    /** WordPress's text, taken from its output: directives on an SVG or MATH tag ({@code tag} upper case). */
    static String directivesOnForeignTag(String tag, String namespace) {
        return "Interactivity directives were detected on an incompatible " + tag + " tag when processing \""
                + namespace + "\". These directives will be ignored in the server side render.";
    }

    /** WordPress's text, taken from its output: directives inside an SVG or MATH element ({@code tag} upper case). */
    static String directivesInsideForeignTag(String tag) {
        return "Interactivity directives were detected inside an incompatible " + tag
                + " tag. These directives will be ignored in the server side render.";
    }

    /** WordPress's text, taken from its output: a bind whose attribute name starts with {@code on}. */
    static String eventHandlerRefused(String name) {
        return "Binding event handler attributes is not supported. Please use \"data-wp-on--" + name.substring(2)
                + "\" instead.";
    }

    /** WordPress's text, taken from its output: a bind of an infinite or NaN number. */
    static String nonFiniteBind(String name) {
        return "Attempted to bind a non-finite number to the \"" + name + "\" attribute. Ensure the state/context"
                + " property or the derived state closure resolves to a finite number or a string.";
    }

    /** WordPress's text, taken from its output: a bind of an array or an object. */
    static String nonScalarBind(String name) {
        return "Attempted to bind a non-scalar value to the \"" + name + "\" attribute. Ensure the state/context"
                + " property or the derived state closure resolves to a string, number, or boolean.";
    }

    /** QuarkWord's text: a namespace member that is a non-empty array or an object (a PHP fatal error there). */
    static String arrayNamespace(String written) {
        return written + " names a namespace that is a JSON array or object; it is read as missing.";
    }

    /** One notice for each seek the processor refused since the last call. */
    void noticeRefusedSeeks(HtmlTagProcessor p, int[] seeks) {
        while (seeks[0] < p.refusedSeeks()) {
            seeks[0]++;
            api.notice(new Notice(SEEK_FUNCTION, SEEK_MESSAGE));
        }
    }
}
