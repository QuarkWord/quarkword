package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import org.quarkword.blocks.BlockType;
import org.quarkword.lib.wphtml.HtmlTagProcessor;

/**
 * The helpers every block support shares: WordPress's {@code block_has_support},
 * {@code wp_should_skip_block_supports_serialization}, PHP's {@code empty()} and truthiness on JSON values, and the
 * first-tag patch the render filters apply through one tag processor per call. Internal to blocks-render, no
 * compatibility promise.
 */
public final class Supports {

    static final String SKIP_SERIALIZATION = "__experimentalSkipSerialization";

    private Supports() {}

    /**
     * {@code block_has_support(type, feature, default)}: for an unregistered block, {@code dflt}; a one-element path
     * is a key of {@code supports} ({@code isset}: missing or {@code null} gives {@code dflt}); a longer path walks into
     * it, through objects by key and through lists by a canonical integer step ({@code _wp_array_get}): a missing step
     * gives {@code dflt}, a {@code null} value at the end of a longer path is not support whatever the default. The
     * feature is supported only when the value found is exactly {@code true} or any array (a JSON array or object,
     * even empty): {@code 1}, {@code "true"} and {@code false} are not support.
     */
    public static boolean hasSupport(Optional<BlockType> type, List<String> path, boolean dflt) {
        Objects.requireNonNull(type, "type");
        if (path.isEmpty()) {
            throw new IllegalArgumentException("block_has_support needs a feature path");
        }
        if (type.isEmpty()) {
            return dflt;
        }
        return hasSupport(type.get().supports(), path, dflt);
    }

    /**
     * {@link #hasSupport(Optional, List, boolean)} on a registered type's {@code supports} object, for a caller that
     * reads several features of one type ({@code BlockType.supports()} copies the tree on every call).
     */
    public static boolean hasSupport(JsonNode supports, List<String> path, boolean dflt) {
        Objects.requireNonNull(supports, "supports");
        if (path.isEmpty()) {
            throw new IllegalArgumentException("block_has_support needs a feature path");
        }
        JsonNode node = supports;
        for (String step : path) {
            if (node == null) {
                return dflt;
            }
            if (node.isObject()) {
                node = node.get(step);
            } else if (node.isArray()) {
                int index = listIndex(step);
                if (index < 0 || index >= node.size()) {
                    return dflt;
                }
                node = node.get(index);
            } else {
                return dflt;
            }
        }
        if (node == null) {
            return dflt;
        }
        if (node.isNull()) {
            // isset() on a one-step path gives the default; _wp_array_get returns the null, which is not support
            return path.size() == 1 ? dflt : false;
        }
        return node.isContainerNode() || (node.isBoolean() && node.booleanValue());
    }

    /** The position a PHP string key addresses in a list: canonical decimal text ({@code 0}, no leading zero), else -1. */
    private static int listIndex(String step) {
        if (step.isEmpty() || step.length() > 9 || (step.length() > 1 && step.charAt(0) == '0')) {
            return -1;
        }
        int value = 0;
        for (int i = 0; i < step.length(); i++) {
            char ch = step.charAt(i);
            if (ch < '0' || ch > '9') {
                return -1;
            }
            value = value * 10 + (ch - '0');
        }
        return value;
    }

    /**
     * {@code wp_should_skip_block_supports_serialization(type, featureSet, feature)}: false for an unregistered block
     * or a PHP-empty feature set; otherwise {@code supports[featureSet].__experimentalSkipSerialization}, missing
     * counting as false: a list answers whether {@code feature} is in it (strict: text equals text, a null feature
     * equals a null entry), any other value its PHP truthiness. Only the prefixed key counts; {@code skipSerialization}
     * is ignored, as on WordPress's server side.
     */
    public static boolean skipSerialization(Optional<BlockType> type, String featureSet, String feature) {
        Objects.requireNonNull(type, "type");
        if (type.isEmpty()) {
            return false;
        }
        return skipSerialization(type.get().supports(), featureSet, feature);
    }

    /** {@link #skipSerialization(Optional, String, String)} on a registered type's {@code supports} object. */
    public static boolean skipSerialization(JsonNode supports, String featureSet, String feature) {
        Objects.requireNonNull(supports, "supports");
        if (featureSet == null || featureSet.isEmpty() || "0".equals(featureSet)) {
            return false;
        }
        JsonNode set = supports.get(featureSet);
        if (set == null || !set.isObject()) {
            return false;
        }
        JsonNode skip = set.get(SKIP_SERIALIZATION);
        if (skip == null) {
            return false;
        }
        if (skip.isArray()) {
            for (JsonNode entry : skip) {
                if (feature == null ? entry.isNull() : entry.isTextual() && feature.equals(entry.textValue())) {
                    return true;
                }
            }
            return false;
        }
        if (skip.isObject()) {
            // a PHP array with string keys: in_array looks at the values
            for (JsonNode entry : skip) {
                if (feature == null ? entry.isNull() : entry.isTextual() && feature.equals(entry.textValue())) {
                    return true;
                }
            }
            return false;
        }
        return truthy(skip);
    }

    /**
     * PHP's {@code empty()} on a decoded JSON value: a missing node, {@code null}, {@code false}, {@code 0},
     * {@code 0.0}, {@code ""}, {@code "0"} and an empty array or object are empty.
     */
    public static boolean phpEmpty(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return true;
        }
        if (node.isBoolean()) {
            return !node.booleanValue();
        }
        if (node.isNumber()) {
            return node.isIntegralNumber() ? node.bigIntegerValue().signum() == 0 : node.doubleValue() == 0.0;
        }
        if (node.isTextual()) {
            String text = node.textValue();
            return text.isEmpty() || "0".equals(text);
        }
        if (node.isContainerNode()) {
            return node.isEmpty();
        }
        return false;
    }

    /** PHP's truthiness of a decoded JSON value: the opposite of {@link #phpEmpty}. */
    public static boolean truthy(JsonNode node) {
        return !phpEmpty(node);
    }

    /** PHP's {@code isset()}: the node is present and not {@code null}. */
    public static boolean isSet(JsonNode node) {
        return node != null && !node.isMissingNode() && !node.isNull();
    }

    /**
     * Patches the first tag of {@code html} through one new tag processor and returns the updated HTML; content
     * without a tag comes back as it is, and {@code patch} is not called.
     */
    public static String firstTag(String html, Consumer<HtmlTagProcessor> patch) {
        Objects.requireNonNull(html, "html");
        Objects.requireNonNull(patch, "patch");
        HtmlTagProcessor processor = new HtmlTagProcessor(html);
        if (!processor.nextTag()) {
            return html;
        }
        patch.accept(processor);
        return processor.getUpdatedHtml();
    }
}
