package org.quarkword.blocksrender.runtime.supports;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wphtml.HtmlElements;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.lib.wphtml.TagQuery;

/**
 * The inner wrapper of a block with inner blocks, where the layout support puts its classes: the element of the
 * saved markup that is still open where the first inner block starts (a cover's
 * {@code wp-block-cover__inner-container}). Internal to blocks-render, no compatibility promise.
 */
public final class InnerWrapper {

    private InnerWrapper() {}

    /**
     * The class value of the inner wrapper: when the block's inner content has more than one chunk and the first is
     * text, that chunk is scanned tag by tag, closers included; a closer pops the stack, an opener that is not a void
     * element pushes its class value (none when it has no value); the answer is the last value still on the stack that
     * is not PHP-empty ({@code ""} and {@code "0"} are). Empty when there is none.
     */
    public static Optional<String> find(Block parsed) {
        Objects.requireNonNull(parsed, "parsed");
        List<String> chunks = parsed.innerContent();
        if (chunks.size() <= 1 || chunks.get(0) == null) {
            return Optional.empty();
        }
        HtmlTagProcessor processor = new HtmlTagProcessor(chunks.get(0));
        List<String> stack = new ArrayList<>();
        TagQuery everyTag = TagQuery.any().visitingClosers();
        while (processor.nextTag(everyTag)) {
            if (processor.isTagCloser()) {
                if (!stack.isEmpty()) {
                    stack.remove(stack.size() - 1);
                }
            } else if (!HtmlElements.isVoid(processor.getTag())) {
                stack.add(processor.getAttribute("class"));
            }
        }
        for (int i = stack.size() - 1; i >= 0; i--) {
            String value = stack.get(i);
            if (value != null && !value.isEmpty() && !"0".equals(value)) {
                return Optional.of(value);
            }
        }
        return Optional.empty();
    }
}
