package org.quarkword.blocksrender;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Map;

/**
 * The interactivity state and configuration of one request, WordPress's {@code wp_interactivity_state} and
 * {@code wp_interactivity_config}, per store namespace. A value is merged into what the namespace holds as PHP's
 * {@code array_replace_recursive} merges arrays: a key whose old and new values are both containers (a map or a list;
 * a list's keys are its indexes) is merged again inside, any other key takes the new value, keeping its place, and a
 * new key goes last. A merged container whose keys are {@code 0, 1, ...} in order is a list, as PHP would encode it.
 * The values given and returned are copies. Held by the request's {@link RenderScope}; nothing prints it until the
 * interactivity module does.
 */
public interface InteractivityData {

    /**
     * {@code wp_interactivity_state(namespace, state)}: {@code state} merged into the namespace's state (an empty
     * {@code state} only reads it); the namespace's state afterwards, empty for a namespace with none.
     */
    ObjectNode state(String namespace, ObjectNode state);

    /** {@code wp_interactivity_config(namespace, config)}, merged as {@link #state} merges. */
    ObjectNode config(String namespace, ObjectNode config);

    /** Every namespace's state, in the order the namespaces were first given. */
    Map<String, ObjectNode> allState();

    /** Every namespace's configuration, in the order the namespaces were first given. */
    Map<String, ObjectNode> allConfig();
}
