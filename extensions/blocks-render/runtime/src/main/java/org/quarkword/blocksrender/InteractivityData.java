package org.quarkword.blocksrender;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Map;
import java.util.Optional;

/**
 * The interactivity state and configuration of one request, WordPress's {@code wp_interactivity_state} and
 * {@code wp_interactivity_config}, per store namespace. A value is merged into what the namespace holds as PHP's
 * {@code array_replace_recursive} merges arrays: a key whose old and new values are both containers (a map or a list;
 * a list's keys are its indexes) is merged again inside, any other key takes the new value, keeping its place, and a
 * new key goes last. A merged container whose keys are {@code 0, 1, ...} in order is a list, as PHP would encode it.
 * The values given and returned are copies. A merge costs what the value given holds, whatever the namespace already
 * holds; reading a whole namespace back copies it, so a renderer that adds to the state on every block merges with
 * {@link #mergeState} and reads the one value it needs with {@link #stateValue}. Held by the request's
 * {@link RenderScope}; nothing prints it until the interactivity module does.
 */
public interface InteractivityData {

    /**
     * {@code wp_interactivity_state(namespace, state)}: {@code state} merged into the namespace's state (an empty
     * {@code state} only reads it); the namespace's state afterwards, empty for a namespace with none.
     */
    ObjectNode state(String namespace, ObjectNode state);

    /** {@code wp_interactivity_config(namespace, config)}, merged as {@link #state} merges. */
    ObjectNode config(String namespace, ObjectNode config);

    /** {@link #state} without reading the namespace's state back. */
    void mergeState(String namespace, ObjectNode state);

    /** {@link #config} without reading the namespace's configuration back. */
    void mergeConfig(String namespace, ObjectNode config);

    /**
     * The value at {@code path} in the namespace's state (each key a map's key or a list's index, as PHP keys it), as a
     * copy; empty when the namespace or a key on the path holds none. No path gives the namespace's whole state.
     */
    Optional<JsonNode> stateValue(String namespace, String... path);

    /** Every namespace's state, in the order the namespaces were first given. */
    Map<String, ObjectNode> allState();

    /** Every namespace's configuration, in the order the namespaces were first given. */
    Map<String, ObjectNode> allConfig();
}
