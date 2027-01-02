package org.quarkword.lib.wpinteractivity;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.quarkword.lib.phpjson.PhpJson;

/** WordPress's {@code wp_interactivity_data_wp_context}: a {@code data-wp-context} attribute for a context. */
public final class ContextAttribute {

    /**
     * The flags WordPress writes the context with: {@code <}, {@code >}, {@code '}, {@code "} and {@code &} as
     * escapes, slashes and characters outside ASCII escaped too.
     */
    static final Set<PhpJson.Flag> FLAGS =
            EnumSet.of(PhpJson.Flag.HEX_TAG, PhpJson.Flag.HEX_APOS, PhpJson.Flag.HEX_QUOT, PhpJson.Flag.HEX_AMP);

    private ContextAttribute() {}

    /**
     * {@code wp_interactivity_data_wp_context(context, namespace)}: {@code data-wp-context='...'} in single quotes,
     * with {@code namespace::} before the JSON when the namespace is given and not empty ({@code ""} or {@code "0"},
     * which PHP reads as false, add nothing; the namespace is written as it is, unescaped, as WordPress writes it),
     * {@code {}} for an empty array, else the JSON with the flags above (a derived value as {@code {}}); the JSON is
     * left out (so {@code data-wp-context=''}, or {@code data-wp-context='ns::'} with a namespace) when
     * {@code json_encode} fails: an infinite or NaN number, or more than 512 nested arrays.
     *
     * @param context an object or array node (a PHP array, as WordPress's signature requires)
     * @throws IllegalArgumentException when {@code context} is not an object or array node, or holds a node that is
     *     not a PHP value
     */
    public static String of(JsonNode context, Optional<String> namespace) {
        Objects.requireNonNull(context, "context");
        Objects.requireNonNull(namespace, "namespace");
        if (!PhpMerge.isArray(context)) {
            throw new IllegalArgumentException("the context must be a PHP array: a " + context.getNodeType() + " node");
        }
        StringBuilder out = new StringBuilder("data-wp-context='");
        String ns = namespace.orElse("");
        if (!ns.isEmpty() && !ns.equals("0")) {
            out.append(ns).append("::");
        }
        JsonNode value = PhpMerge.forOutput(context);
        if (value.isEmpty()) {
            out.append("{}");
        } else {
            out.append(PhpJson.encode(value, FLAGS).orElse(""));
        }
        return out.append('\'').toString();
    }
}
