package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.BigIntegerNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.DecimalNode;
import com.fasterxml.jackson.databind.node.DoubleNode;
import com.fasterxml.jackson.databind.node.FloatNode;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.LongNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import org.quarkword.blocksrender.RenderScope;

/**
 * The tab-panel counters of one request, held in the request's render scope (WordPress keeps them in a static of its
 * tab-panel callback, for the whole request): the tabs blocks seen, each known by the tabs id node its context
 * filter made for it (a node of its own, which reaches its panels' contexts as the same object), and the next panel
 * index of each counter.
 */
final class TabPanelCounters {

    private final Map<JsonNode, String> blocks = new IdentityHashMap<>();

    private final Map<String, Integer> next = new HashMap<>();

    /** The request's counters. */
    static TabPanelCounters of(RenderScope scope) {
        return scope.slot(TabPanelCounters.class, TabPanelCounters::new);
    }

    /**
     * A tabs block whose context holds {@code tabsId}, a node made for it by {@link #fresh}: its name, distinct from
     * every other block's of the request.
     */
    String register(JsonNode tabsId) {
        String name = Integer.toString(blocks.size() + 1);
        blocks.put(tabsId, name);
        return name;
    }

    /** The name of the tabs block whose context filter made the node {@code tabsId}; null for any other node. */
    String blockOf(JsonNode tabsId) {
        return tabsId == null ? null : blocks.get(tabsId);
    }

    /** The next index of the counter {@code key}, from 0. */
    int next(String key) {
        int index = next.getOrDefault(key, 0);
        next.put(key, index + 1);
        return index;
    }

    /** A new node equal to the scalar {@code value}: never one shared with another block's context. */
    static JsonNode fresh(JsonNode value) {
        return switch (value.getNodeType()) {
            case STRING -> new TextNode(value.textValue());
            case BOOLEAN -> new OwnBoolean(value.booleanValue());
            case NUMBER ->
                switch (value.numberType()) {
                    case INT -> new IntNode(value.intValue());
                    case LONG -> new LongNode(value.longValue());
                    case BIG_INTEGER -> new BigIntegerNode(value.bigIntegerValue());
                    case FLOAT -> new FloatNode(value.floatValue());
                    case DOUBLE -> new DoubleNode(value.doubleValue());
                    case BIG_DECIMAL -> new DecimalNode(value.decimalValue());
                };
            default -> throw new IllegalArgumentException("not a scalar: " + value.getNodeType());
        };
    }

    /** A boolean node of its own: Jackson shares one instance per value. */
    private static final class OwnBoolean extends BooleanNode {

        private static final long serialVersionUID = 1L;

        OwnBoolean(boolean value) {
            super(value);
        }
    }

    /**
     * {@code value} as a PHP array key, in its text form: a text as it is, an integer in decimal, a float by its
     * integer part (PHP's conversion), {@code true} "1", {@code false} "0", null or a missing value {@code ""}.
     */
    static String phpKey(JsonNode value) {
        if (value == null || value.isNull() || value.isMissingNode() || value.isContainerNode()) {
            return "";
        }
        if (value.isTextual()) {
            return value.textValue();
        }
        return Long.toString(PhpValues.toLong(value));
    }
}
