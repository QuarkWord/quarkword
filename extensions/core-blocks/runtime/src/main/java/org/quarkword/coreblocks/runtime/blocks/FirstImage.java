package org.quarkword.coreblocks.runtime.blocks;

import java.util.Objects;
import java.util.Optional;
import org.quarkword.lib.wphtml.HtmlTagProcessor;

/**
 * The first image of a post's content as the post featured image block copies it when the post has no featured image
 * and {@code useFirstImageFromPost} is set.
 */
final class FirstImage {

    private FirstImage() {}

    /**
     * The first {@code <img>} of {@code rawContent} copied as WordPress copies it: the tag processor finds the first
     * {@code img} opening tag (outside comments and the text of raw-text elements such as {@code script} and
     * {@code textarea}), and each of its attributes is set on a fresh {@code <img>}, the first of duplicate names
     * kept, names ASCII-lowercased, values decoded. The tag processor writes new attributes in the order of their
     * written text (so by name), URI values ({@code src}, {@code href}, ...) through {@code esc_url} (a refused URL
     * drops the attribute) and the others with {@code < > & " '} as character references; a bare attribute stays
     * bare. When {@code blockStyle} is not empty the {@code style} is the image's own style, its trailing {@code ;}
     * removed, then {@code ;} and {@code blockStyle}, or {@code blockStyle} alone when the image has no style text;
     * otherwise the image's own {@code style} is copied as it is. Empty when the content has no {@code img} tag. One
     * pass of the tag processor over the content.
     */
    static Optional<String> copy(String rawContent, String blockStyle) {
        Objects.requireNonNull(rawContent, "rawContent");
        Objects.requireNonNull(blockStyle, "blockStyle");
        HtmlTagProcessor source = new HtmlTagProcessor(rawContent);
        if (!source.nextTag("img")) {
            return Optional.empty();
        }
        HtmlTagProcessor copy = new HtmlTagProcessor("<img>");
        copy.nextTag();
        for (String name : source.getAttributeNamesWithPrefix("")) {
            String value = source.getAttribute(name);
            if (value == null) {
                copy.setAttribute(name, true);
            } else {
                copy.setAttribute(name, value);
            }
        }
        if (!blockStyle.isEmpty()) {
            String own = source.getAttribute("style");
            copy.setAttribute(
                    "style",
                    own == null || own.isEmpty() ? blockStyle : withoutTrailingSemicolons(own) + ";" + blockStyle);
        }
        return Optional.of(copy.getUpdatedHtml());
    }

    /** PHP's {@code rtrim(text, ';')}. */
    private static String withoutTrailingSemicolons(String text) {
        int end = text.length();
        while (end > 0 && text.charAt(end - 1) == ';') {
            end--;
        }
        return text.substring(0, end);
    }
}
