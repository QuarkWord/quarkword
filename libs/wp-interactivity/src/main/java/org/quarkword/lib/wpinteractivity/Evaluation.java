package org.quarkword.lib.wpinteractivity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.quarkword.lib.phpjson.PhpJson;

/**
 * WordPress's {@code evaluate}: a directive's reference ({@code state.a.b}, {@code !context.c},
 * {@code state.list.length}) read from the store and the current context, derived values called on the way. Iterative
 * over the path.
 */
final class Evaluation {

    /** WordPress's function name for the notices of evaluation. */
    static final String FUNCTION = "WP_Interactivity_API::evaluate";

    /** WordPress's text, taken from its output: the start of the notice for an entry without namespace or value. */
    static final String EMPTY_REFERENCE = "Namespace or reference path cannot be empty. Directive value referenced: ";

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private final Interactivity api;
    private final Walk walk;

    Evaluation(Interactivity api, Walk walk) {
        this.api = api;
        this.walk = walk;
    }

    /**
     * The value of the entry's reference, or {@code null} (Java's) where PHP gives {@code null}:
     * <ul>
     *   <li>no namespace, or a value PHP reads as empty, gives null and WordPress's notice;
     *   <li>a value that decodes to a non-empty JSON array or object, where WordPress stops with a {@code TypeError},
     *       reads as missing, with QuarkWord's notice;
     *   <li>any other value is read as text (a number or {@code true} by PHP's string cast), a leading {@code !}
     *       negates the result, and the text splits on {@code .}: the first segment must be {@code state} (the
     *       namespace's state) or {@code context} (the namespace's entry of the current context), each further
     *       segment reads a key of an array, {@code length} gives the count of a list or the byte length of a string
     *       and ends the path, and anything else gives null;
     *   <li>a derived value met on the way is called with the namespace as its own and its result read on; it is listed
     *       (the path up to it) once it returned; one that throws gives null with WordPress's notice, and one reached
     *       again while it runs gives null with QuarkWord's notice.
     * </ul>
     */
    JsonNode evaluate(Directive entry) {
        String namespace = entry.namespace();
        JsonNode value = entry.value();
        if (namespace == null || namespace.isEmpty() || namespace.equals("0") || !PhpValues.truthy(value)) {
            api.notice(new Notice(FUNCTION, EMPTY_REFERENCE + referenced(entry)));
            return null;
        }
        if (PhpValues.isArray(value)) {
            readAsMissing(entry);
            return null;
        }
        String path = PhpValues.string(value);
        boolean negate = value.isTextual() && path.startsWith("!");
        if (negate) {
            path = path.substring(1);
        }
        JsonNode current = store(namespace);
        int start = 0;
        while (true) {
            int dot = path.indexOf('.', start);
            int end = dot < 0 ? path.length() : dot;
            String segment = path.substring(start, end);
            if (segment.equals("length") && current != null) {
                if (PhpValues.isArray(current) && PhpJson.isList(current)) {
                    current = IntNode.valueOf(current.size());
                    break;
                }
                if (current.isTextual()) {
                    current = IntNode.valueOf(PhpValues.utf8Length(current.textValue()));
                    break;
                }
            }
            JsonNode next = PhpValues.isArray(current) ? PhpMerge.get(current, segment) : null;
            if (PhpValues.isNull(next)) {
                current = null;
                break;
            }
            current = next;
            Optional<DerivedState> derived = DerivedState.of(current);
            if (derived.isPresent()) {
                String derivedPath = path.substring(0, end);
                Called called = call(derived.get(), namespace, path, derivedPath);
                if (called.failed()) {
                    return null;
                }
                current = called.value();
            }
            if (dot < 0) {
                break;
            }
            start = dot + 1;
        }
        if (negate) {
            return BooleanNode.valueOf(!PhpValues.truthy(current));
        }
        return PhpValues.isNull(current) ? null : current;
    }

    /** QuarkWord's notice for a value WordPress cannot read (a {@code TypeError} there): it is read as missing. */
    void readAsMissing(Directive entry) {
        String reference = entry.written() == null ? "" : entry.written();
        api.notice(new Notice(FUNCTION, arrayValue(reference)));
    }

    /** What a derived value gave: its result, or that it failed (threw, or was reached again). */
    private record Called(JsonNode value, boolean failed) {}

    private Called call(DerivedState function, String namespace, String path, String derivedPath) {
        Set<String> running = api.runningDerived();
        String key = namespace + '\u0000' + derivedPath;
        if (!running.add(key)) {
            api.notice(new Notice(FUNCTION, derivedReachedAgain(derivedPath, namespace)));
            return new Called(null, true);
        }
        JsonNode result;
        try {
            result = function.compute(new Context(namespace));
            if (result != null && !PhpValues.isNull(result)) {
                PhpMerge.copy(result);
            }
        } catch (StackOverflowError | Exception e) {
            api.notice(new Notice(FUNCTION, derivedThrew(path, namespace)));
            return new Called(null, true);
        } finally {
            running.remove(key);
        }
        api.store().recordDerived(namespace, derivedPath);
        return new Called(result == null ? NullNode.getInstance() : result, false);
    }

    /** WordPress's text, taken from its output: a derived value that threw ({@code path} as the reference has it). */
    static String derivedThrew(String path, String namespace) {
        return "Uncaught error executing a derived state callback with path \"" + path + "\" and namespace \""
                + namespace + "\".";
    }

    /** QuarkWord's text: a derived value reached again while it is evaluated (a PHP fatal error there). */
    static String derivedReachedAgain(String path, String namespace) {
        return "The derived state callback with path \"" + path + "\" and namespace \"" + namespace
                + "\" was reached again while it was evaluated; it is read as null.";
    }

    /** QuarkWord's text: a value that is a non-empty JSON array or object (a PHP fatal error there). */
    static String arrayValue(String written) {
        return written + " decodes to a JSON array or object; it is read as missing.";
    }

    /** {@code {state: the namespace's state, context: the current context's entry}}, as WordPress builds the store. */
    private JsonNode store(String namespace) {
        ObjectNode store = NODES.objectNode();
        ObjectNode state = api.store().existingState(namespace);
        store.set("state", state == null ? NODES.objectNode() : state);
        ObjectNode context = walk.context();
        JsonNode entry = context == null ? null : context.get(namespace);
        store.set("context", PhpValues.isNull(entry) ? NODES.objectNode() : entry);
        return store;
    }

    /** The entry as WordPress writes it into its notice: {@code json_encode} of its four parts, default flags. */
    private static String referenced(Directive entry) {
        ObjectNode json = NODES.objectNode();
        if (entry.namespace() == null) {
            json.putNull("namespace");
        } else {
            json.put("namespace", entry.namespace());
        }
        json.set("value", entry.value() == null ? NODES.nullNode() : entry.value());
        if (entry.suffix() == null) {
            json.putNull("suffix");
        } else {
            json.put("suffix", entry.suffix());
        }
        if (entry.uniqueId() == null) {
            json.putNull("unique_id");
        } else {
            json.put("unique_id", entry.uniqueId());
        }
        return PhpJson.encode(json, Set.of()).orElse("");
    }

    /** What a derived value sees while it runs. */
    private final class Context implements DerivedContext {

        private final String namespace;

        Context(String namespace) {
            this.namespace = namespace;
        }

        @Override
        public String namespace() {
            return namespace;
        }

        @Override
        public ObjectNode state() {
            ObjectNode state = api.store().existingState(namespace);
            return state == null ? NODES.objectNode() : (ObjectNode) PhpMerge.copy(state);
        }

        @Override
        public ObjectNode state(String namespace, ObjectNode data) {
            return api.state(namespace, data);
        }

        @Override
        public JsonNode context() {
            ObjectNode context = walk.context();
            JsonNode entry = context == null ? null : context.get(namespace);
            return PhpValues.isNull(entry) ? NODES.objectNode() : PhpMerge.copy(entry);
        }

        @Override
        public Optional<Map<String, JsonNode>> element() {
            return walk.element();
        }
    }
}
