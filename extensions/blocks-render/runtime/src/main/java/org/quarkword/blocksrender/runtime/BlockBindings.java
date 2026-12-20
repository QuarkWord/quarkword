package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.SequencedMap;
import org.jboss.logging.Logger;
import org.quarkword.blocksrender.BindingCall;
import org.quarkword.blocksrender.BindingValue;
import org.quarkword.blocksrender.BlockBindingSource;

/**
 * WordPress's {@code WP_Block::process_block_bindings}: the values of a block's bound attributes, asked of their
 * sources when the block renders. Only a registered type with supported attributes ({@link SupportedBindingAttributes})
 * whose parsed {@code metadata.bindings} (after the data filters) is a non-empty map is processed. A
 * {@code __default} binding of {@code core/pattern-overrides} first expands to one binding per supported attribute,
 * keeping the explicit ones, and the expanded {@code metadata} becomes a computed attribute. Then, in the order of the
 * bindings, each supported attribute whose binding names a registered source (exact name) has the source's
 * {@code usesContext} keys copied from the available context into the block's context, and its value asked with the
 * binding's {@code args}. No value keeps the attribute; a list, a map or a source that throws keeps it too, with one
 * warning per request, where WordPress fails the page. The parsed block is never changed. Internal to the module.
 */
final class BlockBindings {

    private static final Logger LOG = Logger.getLogger(BlockBindings.class);

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    /** The source name whose {@code __default} binding expands. */
    static final String PATTERN_OVERRIDES = "core/pattern-overrides";

    static final String DEFAULT = "__default";

    /**
     * What processing gave: the bound attributes' values in order, and the expanded {@code metadata} when a
     * {@code __default} binding was expanded.
     */
    record Computed(SequencedMap<String, BindingValue> values, Optional<ObjectNode> metadata) {

        /** Nothing computed; its map is unmodifiable, as it is shared by every request. */
        static final Computed NONE =
                new Computed(Collections.unmodifiableSequencedMap(new LinkedHashMap<>()), Optional.empty());

        Computed {
            Objects.requireNonNull(values, "values");
            Objects.requireNonNull(metadata, "metadata");
        }

        /** Whether nothing was computed: the block renders with its saved attributes. */
        boolean isEmpty() {
            return values.isEmpty() && metadata.isEmpty();
        }
    }

    private final BindingSources sources;
    private final RenderBudget budget;

    BlockBindings(BindingSources sources, RenderBudget budget) {
        this.sources = Objects.requireNonNull(sources, "sources");
        this.budget = Objects.requireNonNull(budget, "budget");
    }

    /** {@code process_block_bindings} for one render of {@code block}; {@link Computed#NONE} when the gate fails. */
    Computed process(RenderedBlock block, RequestRenderScope scope) {
        if (block.type().isEmpty()) {
            return Computed.NONE;
        }
        String name = block.name().orElse(null);
        List<String> supported = SupportedBindingAttributes.of(name);
        if (supported.isEmpty()) {
            return Computed.NONE;
        }
        JsonNode metadata = block.parsedBlock().attribute("metadata");
        if (metadata == null || !metadata.isObject()) {
            return Computed.NONE;
        }
        JsonNode bindings = metadata.get("bindings");
        if (bindings == null || !bindings.isObject() || bindings.isEmpty()) {
            return Computed.NONE;
        }
        Optional<ObjectNode> expanded = Optional.empty();
        if (PATTERN_OVERRIDES.equals(bindings.path(DEFAULT).path("source").textValue())) {
            ObjectNode rebuilt = NODES.objectNode();
            for (String attribute : supported) {
                JsonNode explicit = bindings.get(attribute);
                if (explicit != null && !explicit.isNull()) {
                    rebuilt.set(attribute, explicit);
                } else {
                    rebuilt.set(attribute, NODES.objectNode().put("source", PATTERN_OVERRIDES));
                }
            }
            ObjectNode withRebuilt = ((ObjectNode) metadata).deepCopy();
            withRebuilt.set("bindings", rebuilt.deepCopy());
            expanded = Optional.of(withRebuilt);
            bindings = rebuilt;
        }
        LinkedHashMap<String, BindingValue> values = new LinkedHashMap<>();
        for (Map.Entry<String, JsonNode> binding : bindings.properties()) {
            String attribute = binding.getKey();
            if (!supported.contains(attribute)) {
                continue;
            }
            String sourceName = binding.getValue().path("source").textValue();
            Optional<BindingSources.Registered> found = sources.find(sourceName);
            if (found.isEmpty()) {
                continue;
            }
            if (scope.pastBudget(budget)) {
                // past the request's render budget no source is called: the saved value stays (the budget's warning)
                continue;
            }
            BlockBindingSource source = found.get().source();
            block.copyAvailableContext(found.get().usesContext());
            BindingValue value;
            try {
                value = source.value(new BindingCall(args(binding.getValue().get("args")), block, attribute));
            } catch (Exception failed) {
                // checked ones too: a source written in a language without them, or rethrowing one, keeps the page
                warnOnce(
                        scope,
                        failed,
                        sourceName,
                        name,
                        attribute,
                        "threw " + failed.getClass().getName());
                continue;
            }
            if (value instanceof BindingValue.Unusable unusable) {
                warnOnce(scope, null, sourceName, name, attribute, "gave " + unusable.what());
            } else if (value != null && !(value instanceof BindingValue.None)) {
                // a bound value counts against the request's output budget, wherever its block renders
                scope.countOutput(value.phpString().length());
                values.put(attribute, value);
            }
        }
        if (values.isEmpty() && expanded.isEmpty()) {
            return Computed.NONE;
        }
        return new Computed(values, expanded);
    }

    /** WordPress's {@code args}: a non-empty map, or a non-empty list as a map of its indexes; otherwise empty. */
    static ObjectNode args(JsonNode given) {
        ObjectNode args = NODES.objectNode();
        if (given == null) {
            return args;
        }
        if (given.isObject()) {
            args.setAll((ObjectNode) given);
        } else if (given.isArray()) {
            for (int i = 0; i < given.size(); i++) {
                args.set(Integer.toString(i), given.get(i));
            }
        }
        return args;
    }

    /** The warning that a binding kept its saved value where WordPress fails the page, once per request. */
    private static void warnOnce(
            RequestRenderScope scope, Throwable cause, String source, String block, String attribute, String what) {
        Warned warned = scope.slot(Warned.class, Warned::new);
        if (!warned.done) {
            warned.done = true;
            // the cause's stack trace goes to the server log only, never to the page
            LOG.warnf(
                    cause,
                    "QuarkWord: the block bindings source %s %s for %s %s, which WordPress cannot render: the saved"
                            + " value stays (further such bindings in this request are not reported)",
                    source,
                    what,
                    block,
                    attribute);
        }
    }

    /** Whether this request has had its warning. */
    private static final class Warned {
        boolean done;
    }
}
