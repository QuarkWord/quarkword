package org.quarkword.lib.wpinteractivity;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * One request's state, config and derived-state paths, as WordPress's {@code WP_Interactivity_API} keeps them: one
 * PHP array per namespace in the order the namespaces were first written, and per namespace the paths of the derived
 * values evaluated so far, in the order first evaluated.
 */
final class Store {

    private final Map<String, ObjectNode> state = new LinkedHashMap<>();
    private final Map<String, ObjectNode> config = new LinkedHashMap<>();
    private final Map<String, Set<String>> derived = new LinkedHashMap<>();

    /** The namespace's state, created empty when missing; the store's own node. */
    ObjectNode state(String namespace) {
        return state.computeIfAbsent(namespace, ns -> JsonNodeFactory.instance.objectNode());
    }

    /** The namespace's config, created empty when missing; the store's own node. */
    ObjectNode config(String namespace) {
        return config.computeIfAbsent(namespace, ns -> JsonNodeFactory.instance.objectNode());
    }

    /** The namespace's state, or {@code null} when it was never written; the store's own node. */
    ObjectNode existingState(String namespace) {
        return state.get(namespace);
    }

    /** Records a derived value's path ({@code state.a.b}) the first time it is evaluated. */
    void recordDerived(String namespace, String path) {
        derived.computeIfAbsent(namespace, ns -> new LinkedHashSet<>()).add(path);
    }

    Map<String, ObjectNode> allState() {
        return Collections.unmodifiableMap(state);
    }

    Map<String, ObjectNode> allConfig() {
        return Collections.unmodifiableMap(config);
    }

    Map<String, Set<String>> allDerived() {
        return Collections.unmodifiableMap(derived);
    }
}
