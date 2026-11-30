package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.lib.wpblocks.Block;

/**
 * WordPress's {@code wp_render_elements_class_name}: when the parsed {@code className} is text holding
 * {@code wp-elements-}, its first class starting with that prefix ({@link #firstClass}) is added to the first tag. A
 * hand-written {@code wp-elements-…} class is copied as well, on any block, and a class already on the tag (a dynamic
 * block's wrapper has it through {@code className}) is not repeated.
 */
@ApplicationScoped
@Priority(SupportOrder.ELEMENTS_CLASS)
public class ElementsClassFilter implements BlockOutputFilter {

    @Override
    public String filter(String content, Block parsed, BlockInstance block, RenderScope scope) {
        String found = firstClass(parsed.attribute("className"), ElementsDataFilter.PREFIX);
        if (found == null) {
            return content;
        }
        return Supports.firstTag(content, processor -> processor.addClass(found));
    }

    /**
     * The first class of a text {@code className} that starts with {@code prefix}, the classes separated by runs of
     * space, tab, line feed, carriage return and form feed (not the vertical tab); {@code null} when the value is not
     * text, does not contain the prefix, or no class starts with it.
     */
    static String firstClass(JsonNode className, String prefix) {
        if (className == null || !className.isTextual()) {
            return null;
        }
        String text = className.textValue();
        int at = text.indexOf(prefix);
        while (at >= 0) {
            if (at == 0 || separator(text.charAt(at - 1))) {
                int end = at;
                while (end < text.length() && !separator(text.charAt(end))) {
                    end++;
                }
                return text.substring(at, end);
            }
            at = text.indexOf(prefix, at + 1);
        }
        return null;
    }

    private static boolean separator(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\f';
    }
}
