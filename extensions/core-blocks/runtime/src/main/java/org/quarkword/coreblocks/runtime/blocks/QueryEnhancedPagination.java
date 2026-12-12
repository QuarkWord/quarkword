package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeRegistry;
import org.quarkword.blocksrender.BlockDataFilter;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.blocksrender.ForBlock;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.core.WordPressPriority;
import org.quarkword.lib.wpblocks.Block;

/**
 * WordPress's {@code render_block_data} filter of the Query block, fourth at priority 10: it turns a Query's enhanced
 * pagination off in the browser when a block inside the Query cannot follow client-side navigation. The markup keeps
 * its directives; the request's interactivity configuration gets {@code core/router}
 * {@code {"clientNavigationDisabled":true}}.
 *
 * <p>The filter reads the blocks as saved, before their attributes are checked against their types: a Query counts
 * when its saved {@code enhancedPagination} is the boolean {@code true} and its saved {@code queryId} is set (present
 * and not null), even a {@code queryId} its type then drops, such as a text that is not numeric. Such a Query opens an
 * entry, filed under its {@code queryId} as PHP files an array key, on the request's stack of open Queries. Every
 * other named block rendered while the stack holds an entry marks each open key when its type does not support client
 * navigation: a type whose {@code supports.interactivity} is {@code true} or whose
 * {@code supports.interactivity.clientNavigation} is {@code true} supports it, and a block whose type is not
 * registered does not. Text outside blocks, which has no name, marks nothing. When a Query that counts is rendered,
 * {@link Closing} adds the configuration if its key is marked, clears the mark, and closes the newest entry.
 *
 * <p>A {@code queryId} that is a list or an object does not count (README D53), where WordPress stops the page with a
 * {@code TypeError}.
 */
@ApplicationScoped
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 10 - 3)
public class QueryEnhancedPagination implements BlockDataFilter {

    /** The interactivity store whose configuration turns client navigation off. */
    static final String ROUTER = "core/router";

    /**
     * The open Queries of one request, newest last, and the keys marked for a block without client navigation. Equal
     * keys share one instance (the first one filed), so that marking a long text key again finds it by identity; and
     * {@code allMarked} says that every open key is marked already, so that the next block without client navigation
     * has nothing to add. Opening and closing a Query clear it. The cost of marking is then linear in the markup,
     * however long and alike the open keys are.
     */
    static final class Stack {
        final List<Object> open = new ArrayList<>();
        final Set<Object> marked = new HashSet<>();
        final Map<Object, Object> keys = new HashMap<>();
        boolean allMarked;
    }

    private final BlockTypeRegistry registry;

    @Inject
    public QueryEnhancedPagination(BlockTypeRegistry registry) {
        this.registry = Objects.requireNonNull(registry, "registry");
    }

    @Override
    public Block filter(Block parsed, Block source, Optional<BlockInstance> parent, RenderScope scope) {
        String name = parsed.name();
        if (name == null) {
            return parsed;
        }
        Optional<Object> key = QueryRenderer.NAME.equals(name) ? key(parsed) : Optional.empty();
        Stack stack = scope.slot(Stack.class, Stack::new);
        if (key.isPresent()) {
            stack.open.add(stack.keys.computeIfAbsent(key.get(), k -> k));
            stack.allMarked = false;
        } else if (!stack.open.isEmpty() && !stack.allMarked && !supportsClientNavigation(name)) {
            stack.marked.addAll(stack.open);
            stack.allMarked = true;
        }
        return parsed;
    }

    /** {@code supports.interactivity} is {@code true}, or {@code supports.interactivity.clientNavigation} is. */
    private boolean supportsClientNavigation(String name) {
        Optional<BlockType> type = registry.find(name);
        if (type.isEmpty()) {
            return false;
        }
        JsonNode interactivity = type.get().supports().get("interactivity");
        if (interactivity == null) {
            return false;
        }
        if (interactivity.isBoolean()) {
            return interactivity.booleanValue();
        }
        JsonNode navigation = interactivity.isObject() ? interactivity.get("clientNavigation") : null;
        return navigation != null && navigation.isBoolean() && navigation.booleanValue();
    }

    /**
     * The key a Query that counts is filed under: its saved {@code queryId} as a PHP array key (an integer, or a text
     * that is not an integer's canonical form); empty when the Query does not count.
     */
    static Optional<Object> key(Block parsed) {
        JsonNode enhanced = parsed.attribute("enhancedPagination");
        if (enhanced == null || !enhanced.isBoolean() || !enhanced.booleanValue()) {
            return Optional.empty();
        }
        JsonNode id = parsed.attribute("queryId");
        if (id == null || id.isNull() || id.isContainerNode()) {
            return Optional.empty();
        }
        return Optional.of(arrayKey(id));
    }

    /**
     * PHP's array key of a scalar: an integer as it is; an integer beyond 64 bits or a float through PHP's float to
     * integer conversion (truncated, modulo 2^64 beyond the range, 0 when not finite), as {@code json_decode} reads
     * such numbers as floats; {@code true} 1 and {@code false} 0; a text that is an integer's canonical decimal form
     * ({@code 0}, or digits without a leading zero after an optional {@code -}) within 64 bits as that integer, any
     * other text as it is.
     */
    static Object arrayKey(JsonNode value) {
        if (value.isBoolean()) {
            return value.booleanValue() ? 1L : 0L;
        }
        if (value.isIntegralNumber() && value.canConvertToLong()) {
            return value.longValue();
        }
        if (value.isNumber()) {
            return org.quarkword.core.runtime.PhpValues.doubleToLong(value.doubleValue());
        }
        String text = value.asText();
        return canonicalInteger(text) ? (Object) Long.parseLong(text) : text;
    }

    /** {@code 0}, or {@code -}? then a digit 1-9 then digits, within the range of a 64-bit integer. */
    private static boolean canonicalInteger(String text) {
        int start = text.startsWith("-") ? 1 : 0;
        int digits = text.length() - start;
        if (digits < 1 || digits > 19) {
            return false;
        }
        if (text.charAt(start) == '0') {
            return text.length() == 1;
        }
        for (int i = start; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        if (digits < 19) {
            return true;
        }
        String limit = start == 1 ? "9223372036854775808" : "9223372036854775807";
        return text.substring(start).compareTo(limit) <= 0;
    }

    /**
     * The second half, WordPress's {@code render_block_core/query} callback at priority 10, hooked while a Query that
     * counts is open: for a rendered Query that counts, the router configuration when its key is marked (the mark is
     * then cleared), and the newest open entry closed. The HTML is left as it is.
     */
    @ApplicationScoped
    @ForBlock(QueryRenderer.NAME)
    @Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 10)
    public static class Closing implements BlockOutputFilter {

        @Override
        public String filter(String content, Block parsed, BlockInstance block, RenderScope scope) {
            Optional<Object> key = key(parsed);
            if (key.isEmpty()) {
                return content;
            }
            Stack stack = scope.slot(Stack.class, Stack::new);
            if (stack.open.isEmpty()) {
                return content;
            }
            if (stack.marked.remove(key.get())) {
                ObjectNode config = JsonNodeFactory.instance.objectNode();
                config.put("clientNavigationDisabled", true);
                scope.interactivity().mergeConfig(ROUTER, config);
            }
            stack.open.remove(stack.open.size() - 1);
            stack.allMarked = false;
            return content;
        }
    }
}
