package org.quarkword.lib.wpinteractivity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Map;
import java.util.Optional;

/**
 * What a {@link DerivedState} sees while it runs: the namespace of the reference that called it is pushed, so the
 * functions that take no namespace read that namespace, as WordPress's {@code wp_interactivity_state()} and
 * {@code wp_interactivity_get_context()} do inside a closure.
 */
public interface DerivedContext {

    /** The namespace of the reference being evaluated. */
    String namespace();

    /** {@code wp_interactivity_state()} without a namespace: a copy of {@link #namespace()}'s state. */
    ObjectNode state();

    /**
     * {@code wp_interactivity_state(namespace, data)}: merges {@code data} and returns a copy of the namespace's state,
     * as {@link Interactivity#state} does. A closure may write state while it runs; later references see it.
     */
    ObjectNode state(String namespace, ObjectNode data);

    /**
     * {@code wp_interactivity_get_context()}: a copy of the current context's entry for {@link #namespace()}, an empty
     * object outside any context.
     */
    JsonNode context();

    /**
     * {@code wp_interactivity_get_element()}: the attributes of the element being processed, names in lower case and
     * in document order, each mapped to its value as text or to {@code true} for a boolean attribute.
     */
    Optional<Map<String, JsonNode>> element();
}
