package org.quarkword.lib.wpinteractivity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * One request's {@code WP_Interactivity_API}: the state and config store and the client data. Mutable, one owner, not
 * thread-safe; nothing is shared between instances.
 *
 * <p>Values are Jackson trees as PHP's {@code json_decode($text, true)} gives them: an object or array node is a PHP
 * array (an object's keys read as PHP reads array keys, so keys {@code 0..n-1} in order make a list), any other node a
 * scalar, and a {@link DerivedState} node a closure. Every walk of a value is iterative, so no depth overflows the
 * stack.
 */
public final class Interactivity {

    /** WordPress's function name for the state notices. */
    static final String STATE_FUNCTION = "WP_Interactivity_API::state";

    /** WordPress's text, taken from its output: {@code state()} with an empty namespace and data. */
    static final String NAMESPACE_REQUIRED = "The namespace is required when state data is passed.";

    /** WordPress's text, taken from its output: {@code state()} with an empty namespace and no data. */
    static final String NAMESPACE_NOT_EMPTY = "The namespace should be a non-empty string.";

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private final InteractivityOptions options;
    private final Store store = new Store();
    private final List<Notice> notices = new ArrayList<>();

    public Interactivity(InteractivityOptions options) {
        this.options = Objects.requireNonNull(options, "options");
    }

    /**
     * {@code wp_interactivity_state(namespace, data)}: {@code data} merged into the namespace's state as PHP's
     * {@code array_replace_recursive} merges (a derived value is a leaf that replaces and is replaced, never merged;
     * an empty array merges nothing; {@code null} replaces), the namespace created when missing; a copy of the
     * namespace's state afterwards, derived values as they are held. An empty namespace ({@code ""}, or {@code "0"},
     * which PHP reads as false) changes nothing and answers an empty object with WordPress's notice: "The namespace is
     * required when state data is passed." when {@code data} is not empty, else "The namespace should be a non-empty
     * string.".
     *
     * @throws IllegalArgumentException when {@code data} holds a node that is not a PHP value (a binary node, or a POJO
     *     node other than a {@link DerivedState} node or {@code PhpJson.emptyObject()}); nothing is changed then
     */
    public ObjectNode state(String namespace, ObjectNode data) {
        Objects.requireNonNull(namespace, "namespace");
        Objects.requireNonNull(data, "data");
        if (!mergeState0(namespace, data)) {
            return NODES.objectNode();
        }
        return (ObjectNode) PhpMerge.copy(store.state(namespace));
    }

    /**
     * {@code wp_interactivity_config(namespace, data)}: {@code data} merged into the namespace's config as
     * {@link #state} merges; a copy of the namespace's config afterwards. WordPress checks no namespace here: an empty
     * namespace is a namespace like any other.
     *
     * @throws IllegalArgumentException as {@link #state}
     */
    public ObjectNode config(String namespace, ObjectNode data) {
        Objects.requireNonNull(namespace, "namespace");
        Objects.requireNonNull(data, "data");
        mergeConfig0(namespace, data);
        return (ObjectNode) PhpMerge.copy(store.config(namespace));
    }

    /**
     * {@link #state} without its answer: {@code node} (an object or array node, a PHP array) merged in place, in time
     * linear in {@code node}'s size whatever the namespace already holds.
     *
     * @throws IllegalArgumentException when {@code node} is not an object or array node, or as {@link #state}
     */
    public void mergeState(String namespace, JsonNode node) {
        Objects.requireNonNull(namespace, "namespace");
        Objects.requireNonNull(node, "node");
        mergeState0(namespace, array(node));
    }

    /**
     * {@link #config} without its answer: {@code node} (an object or array node) merged in place.
     *
     * @throws IllegalArgumentException as {@link #mergeState}
     */
    public void mergeConfig(String namespace, JsonNode node) {
        Objects.requireNonNull(namespace, "namespace");
        Objects.requireNonNull(node, "node");
        mergeConfig0(namespace, array(node));
    }

    /**
     * The state value at {@code path} (keys of maps, indexes of lists as PHP keys them: {@code "1"} reads a list's
     * second item, {@code "01"} does not), a copy; the namespace's whole state for an empty path; empty when the
     * namespace or a key is missing. A derived value is returned as it is held, never called; a path does not go
     * through it.
     */
    public Optional<JsonNode> stateValue(String namespace, String... path) {
        Objects.requireNonNull(namespace, "namespace");
        Objects.requireNonNull(path, "path");
        for (String key : path) {
            Objects.requireNonNull(key, "path");
        }
        JsonNode value = store.existingState(namespace);
        for (int i = 0; value != null && i < path.length; i++) {
            value = PhpMerge.isArray(value) ? PhpMerge.get(value, path[i]) : null;
        }
        return value == null ? Optional.empty() : Optional.of(PhpMerge.copy(value));
    }

    /**
     * {@code filter_script_module_interactivity_data([])}: {@code config}, {@code state} and
     * {@code derivedStateClosures}, each present only when it keeps a namespace; namespaces in first-creation order,
     * a namespace whose array is empty dropped, a list (keys {@code 0..n-1} in order) as an array node, derived values
     * as {@code PhpJson.emptyObject()} (printed {@code {}}); empty when all three are empty. A copy.
     */
    public Optional<ObjectNode> clientData() {
        return ClientData.data(store);
    }

    /**
     * The module data element's body for {@code @wordpress/interactivity}: {@link #clientData()} written with the
     * module data flags of a UTF-8 site ({@code <} and {@code >} escaped; {@code /}, {@code &}, {@code '}, characters
     * outside ASCII and U+2028/U+2029 as they are; {@code "} as {@code \"}); empty when {@link #clientData()} is
     * empty; {@code ""} when {@code json_encode} fails (an infinite or NaN number anywhere, or data nested more than
     * 512 arrays deep), as WordPress then prints an empty body. The library prints no element.
     */
    public Optional<String> clientDataJson() {
        return ClientData.json(store);
    }

    /** The notices raised so far, in order (WordPress's {@code _doing_it_wrong} function and message). */
    public List<Notice> notices() {
        return List.copyOf(notices);
    }

    InteractivityOptions options() {
        return options;
    }

    Store store() {
        return store;
    }

    void notice(Notice notice) {
        notices.add(notice);
    }

    /** Merges into the namespace's state; false, with WordPress's notice, when the namespace is empty. */
    private boolean mergeState0(String namespace, JsonNode data) {
        if (namespace.isEmpty() || namespace.equals("0")) {
            notice(new Notice(STATE_FUNCTION, data.isEmpty() ? NAMESPACE_NOT_EMPTY : NAMESPACE_REQUIRED));
            return false;
        }
        JsonNode copy = PhpMerge.copy(data);
        PhpMerge.replaceRecursive(store.state(namespace), copy);
        return true;
    }

    private void mergeConfig0(String namespace, JsonNode data) {
        JsonNode copy = PhpMerge.copy(data);
        PhpMerge.replaceRecursive(store.config(namespace), copy);
    }

    private static JsonNode array(JsonNode node) {
        if (!PhpMerge.isArray(node)) {
            throw new IllegalArgumentException("not a PHP array: a " + node.getNodeType() + " node");
        }
        return node;
    }
}
