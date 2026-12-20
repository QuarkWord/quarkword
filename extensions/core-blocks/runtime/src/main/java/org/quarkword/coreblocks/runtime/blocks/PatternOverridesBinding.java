package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import java.util.Optional;
import org.quarkword.blocksrender.BindingCall;
import org.quarkword.blocksrender.BindingValue;
import org.quarkword.blocksrender.BlockBindingSource;

/**
 * WordPress's {@code core/pattern-overrides} block bindings source: the value a synced pattern's {@code core/block}
 * gives one of the pattern's blocks, {@code context["pattern/overrides"][metadata.name][attribute]}.
 *
 * <ul>
 *   <li>The context {@code pattern/overrides} is the {@code content} attribute of the nearest {@code core/block} the
 *       block renders in ({@link SyncedPatternRenderer}); every {@code core/block} provides its own, so overrides
 *       never reach into a nested synced pattern, and outside one there is none.
 *   <li>The block's {@code metadata.name} names its overrides when it is a text or an integer that PHP does not call
 *       empty: {@code ""}, {@code "0"} and {@code 0} name nothing, and so do a float, a boolean, a list and a map. A
 *       text is the key as written ({@code " 5"}, {@code "05"} and {@code "5.0"} are keys of their own), an integer
 *       the key of its decimal form, so {@code 5} and {@code "5"} name the same overrides. Inside a synced pattern an
 *       integral float below 1e17 in magnitude ({@code 1.0}, {@code 1e3}, {@code -1e16}; not {@code 1e17}) is already
 *       the integer, as the content pass the pattern goes through writes it in plain digits.
 *   <li>The overrides may be a map or a list (PHP holds both as an array): a list is keyed {@code 0}, {@code 1}, ...,
 *       so a name {@code 1} or {@code "1"} finds its second entry. A name's overrides that are not a map, and an
 *       attribute they do not hold, give no value.
 *   <li>The value is the JSON value as PHP decodes it ({@link BindingValue#of}): {@code null} keeps the saved value,
 *       a text, a number or a boolean replaces it, and a list or a map keeps it, with the warning of a value WordPress
 *       cannot print. The override is author content and is written as any bound value is: rich text through
 *       {@code wp_kses_post}, attributes escaped.
 * </ul>
 *
 * The source takes no arguments.
 */
@ApplicationScoped
public class PatternOverridesBinding implements BlockBindingSource {

    /** The source's name in {@code metadata.bindings}. */
    static final String SOURCE = "core/pattern-overrides";

    /** The context key {@code core/block} provides from its {@code content}. */
    static final String CONTEXT = "pattern/overrides";

    @Override
    public String name() {
        return SOURCE;
    }

    @Override
    public String label() {
        return "Pattern Overrides";
    }

    @Override
    public List<String> usesContext() {
        return List.of(CONTEXT);
    }

    @Override
    public BindingValue value(BindingCall call) {
        JsonNode metadata = call.block().attributes().get("metadata");
        if (metadata == null || !metadata.isObject()) {
            return BindingValue.NONE;
        }
        JsonNode name = metadata.get("name");
        if (!PhpValues.truthy(name)) {
            return BindingValue.NONE;
        }
        JsonNode overrides = call.block().context().get(CONTEXT);
        // overrides that are not a map hold no attribute: a text or a list answers no value for a name
        return BindingValue.of(
                entry(overrides, name).map(mine -> mine.get(call.attribute())).orElse(null));
    }

    /**
     * {@code container[name]} as PHP reads an array with a text or integer key; empty for any other name, a container
     * that is not an array, or a missing key.
     */
    private static Optional<JsonNode> entry(JsonNode container, JsonNode name) {
        if (container == null || !container.isContainerNode()) {
            return Optional.empty();
        }
        String key;
        if (name.isTextual()) {
            key = name.textValue();
        } else if (PhpValues.isInt(name)) {
            key = Long.toString(name.longValue());
        } else {
            return Optional.empty();
        }
        if (container.isObject()) {
            return Optional.ofNullable(container.get(key));
        }
        // a list: PHP's integer keys 0, 1, ...; a text names one only in canonical decimal form ("1", not "01")
        int index = listIndex(key);
        return index >= 0 && index < container.size() ? Optional.of(container.get(index)) : Optional.empty();
    }

    /**
     * The list position PHP makes of an array key written as {@code key}: a canonical non-negative decimal of at most
     * nine digits ({@code "1"}, not {@code "01"}, {@code "+1"} or {@code " 1"}); -1 for any other key (a negative one
     * names no list entry either).
     */
    private static int listIndex(String key) {
        if (key.isEmpty() || key.length() > 9 || (key.charAt(0) == '0' && key.length() > 1)) {
            return -1;
        }
        int index = 0;
        for (int i = 0; i < key.length(); i++) {
            char c = key.charAt(i);
            if (c < '0' || c > '9') {
                return -1;
            }
            index = index * 10 + (c - '0');
        }
        return index;
    }
}
