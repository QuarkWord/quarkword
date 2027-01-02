package org.quarkword.lib.wpinteractivity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.POJONode;
import java.util.Objects;
import java.util.Optional;

/**
 * A PHP closure in the state (derived state). In the store it is a leaf: merging data over it replaces it and merging
 * it over anything replaces that, it is never merged into. The client data prints it as {@code {}}. It is called only
 * when a directive reads it, with the reference's namespace pushed.
 */
@FunctionalInterface
public interface DerivedState {

    /**
     * The value, as the closure returns it. A closure that throws reads as {@code null}.
     *
     * @param context what the closure sees while it runs
     */
    JsonNode compute(DerivedContext context) throws Exception;

    /** The node to put in a state object: a leaf holding this function. */
    static JsonNode value(DerivedState function) {
        Objects.requireNonNull(function, "function");
        return JsonNodeFactory.instance.pojoNode(function);
    }

    /** The function a node made by {@link #value} holds; empty for any other node. */
    static Optional<DerivedState> of(JsonNode node) {
        Objects.requireNonNull(node, "node");
        if (node instanceof POJONode pojo && pojo.getPojo() instanceof DerivedState function) {
            return Optional.of(function);
        }
        return Optional.empty();
    }
}
