package org.quarkword.lib.wpinteractivity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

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

    /** WordPress's function name for {@code process_directives}. */
    static final String PROCESS_FUNCTION = "WP_Interactivity_API::process_directives";

    /** The most calls of {@link #processDirectives} running at once, one inside another through derived values. */
    static final int MAX_NESTED_PROCESSING = 16;

    /** QuarkWord's text: a call of {@link #processDirectives} nested deeper than {@link #MAX_NESTED_PROCESSING}. */
    static final String TOO_DEEP = "Directive processing was entered again more than " + MAX_NESTED_PROCESSING
            + " times from derived state callbacks; the markup is returned unprocessed.";

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private final InteractivityOptions options;
    private final Store store = new Store();
    private final List<Notice> notices = new ArrayList<>();
    /** The derived values being evaluated (namespace, NUL, path), so one reached again reads as null. */
    private final Set<String> runningDerived = new HashSet<>();
    /** The calls of {@link #processDirectives} running. */
    private int processing;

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

    /**
     * {@code wp_interactivity_process_directives(html)}: the markup with its interactivity directives processed as
     * WordPress processes them on the server ({@code data-wp-interactive}, {@code data-wp-context},
     * {@code data-wp-bind--*}, {@code data-wp-class--*}, {@code data-wp-style--*}, {@code data-wp-text}); other
     * directives are left as written, for the client. The markup itself comes back when it does not contain the text
     * {@code data-wp-} (the test is case-sensitive, although directive names are not), and when it is unbalanced for
     * the walk: a closing tag that does not close the last open element, an element left open, an optional end tag
     * left out, more than {@value org.quarkword.lib.wphtml.HtmlTagProcessor#MAX_SEEK_OPS} {@code data-wp-text}
     * elements side by side, a self-closing or unclosed SVG element. Notices WordPress raises are added to
     * {@link #notices()}; state that derived values write stays. Each call starts with empty namespace and context
     * stacks.
     *
     * <p>Where WordPress stops with a PHP error, the value is read as missing, with a notice: a directive value that
     * decodes to a non-empty JSON array or object, a {@code data-wp-style} value that is one, a namespace that is one.
     * A derived value reached again while it is evaluated reads as null, with a notice, where WordPress recurses until
     * PHP runs out of memory. A derived value may call this method again on the same instance (WordPress then stops
     * with a {@code TypeError}): the inner call has stacks of its own, and at most {@value #MAX_NESTED_PROCESSING}
     * calls run one inside another; a deeper one returns its markup unprocessed, with a notice.
     */
    public String processDirectives(String html) {
        Objects.requireNonNull(html, "html");
        if (!html.contains("data-wp-")) {
            return html;
        }
        if (processing >= MAX_NESTED_PROCESSING) {
            notice(new Notice(PROCESS_FUNCTION, TOO_DEEP));
            return html;
        }
        processing++;
        try {
            String processed = new Walk(this).process(html, 0);
            return processed == null ? html : processed;
        } finally {
            processing--;
        }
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

    Set<String> runningDerived() {
        return runningDerived;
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
