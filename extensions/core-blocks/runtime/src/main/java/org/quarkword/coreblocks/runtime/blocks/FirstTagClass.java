package org.quarkword.coreblocks.runtime.blocks;

import java.util.function.Predicate;
import org.quarkword.lib.wphtml.HtmlTagProcessor;

/** The heading and list renderers' one step: a class added to the first opening tag of some names. */
final class FirstTagClass {

    private FirstTagClass() {}

    /**
     * {@code html} with {@code className} added to its first opening tag whose name {@code names} accepts (the tag
     * processor's uppercase name); {@code html} itself when it is empty or has no such tag.
     */
    static String add(String html, String className, Predicate<String> names) {
        if (html.isEmpty()) {
            return html;
        }
        HtmlTagProcessor processor = new HtmlTagProcessor(html);
        while (processor.nextTag()) {
            if (names.test(processor.getTag())) {
                processor.addClass(className);
                return processor.getUpdatedHtml();
            }
        }
        return html;
    }

    /** {@code H1} to {@code H6}. */
    static boolean isHeading(String tag) {
        return tag.length() == 2 && tag.charAt(0) == 'H' && tag.charAt(1) >= '1' && tag.charAt(1) <= '6';
    }

    /** {@code OL} and {@code UL}. */
    static boolean isList(String tag) {
        return tag.equals("OL") || tag.equals("UL");
    }
}
