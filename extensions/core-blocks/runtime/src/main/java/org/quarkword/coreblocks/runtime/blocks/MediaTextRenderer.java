package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.PostThumbnails;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderPost;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.lib.wphtml.TagQuery;
import org.quarkword.lib.wpkses.Kses;

/**
 * {@code core/media-text}, as WordPress's render callback writes it. With a {@code useFeaturedImage} PHP reads as true
 * and a current post whose featured image ({@link PostThumbnails}, the post as the viewer reads it) has a URL at the
 * {@code post-thumbnail} size, in this order:
 *
 * <ol>
 *   <li>With an {@code imageFill} PHP reads as true, every {@code div} with the class {@code wp-block-media-text} loses
 *       {@code is-image-fill} and gains {@code is-image-fill-element}.
 *   <li>The first {@code figure} with the class {@code wp-block-media-text__media} (the last one when
 *       {@code mediaPosition} is {@code right}) gets the id {@code wp-block-media-text__media-<n>}, from the request's
 *       shared counter; the counter is drawn even when there is no such figure.
 *   <li>Right after every opener text {@code <figure id="<that id>" class="wp-block-media-text__media">}, white space
 *       of any length between the name and the attributes and before the {@code >} (but none other, and in lower
 *       case), an empty {@code <img class="wp-block-media-text__featured_image">} is written, as WordPress's pattern
 *       finds them.
 *   <li>The content's first {@code figure} tag, whatever its class, loses its {@code id}, and the first {@code img}
 *       after it with the class {@code wp-block-media-text__featured_image} gets the URL as its {@code src}, the class
 *       {@code wp-image-<thumbnail id> size-<mediaSizeSlug, else full>}, the alternative text (tags stripped, trimmed)
 *       and, with {@code imageFill}, {@code style="object-position:<x>% <y>%;"} ({@code 50% 50%} without a focal
 *       point). Without such an {@code img} this step changes nothing, and the id written in step 2 stays.
 * </ol>
 *
 * So, as in WordPress, the media figure on the left loses the id it was just given (leaving its opener with two
 * spaces), and with the media on the right a figure in the content column (an image with an anchor) loses its own id
 * while the media figure keeps the generated one. A focal point coordinate is PHP's {@code round(<value> * 100)}, read
 * as for the cover: a coordinate that is a list, an object or a text starting with no number makes the whole focal
 * point count as absent (WordPress stops the page with a {@code TypeError}).
 *
 * <p>Step 3 writes only where the markup stays well-formed: right after a token the opener text ends (a real tag, or a
 * bogus comment whose {@code >} it holds), or inside a closed HTML comment, as WordPress writes it there too. An opener
 * text inside the text of a raw-text element ({@code script}, {@code style}, {@code textarea}, {@code title},
 * {@code xmp}, {@code iframe}, {@code noembed}, {@code noframes}), an attribute value, an unclosed comment or an
 * unclosed tag at the end of the content is passed over; WordPress writes the image text into it.
 */
@ApplicationScoped
public class MediaTextRenderer implements BlockRenderer {

    static final String NAME = "core/media-text";

    static final String ID_PREFIX = "wp-block-media-text__media-";

    static final String MEDIA = "wp-block-media-text__media";

    static final String FEATURED = "wp-block-media-text__featured_image";

    static final String PLACEHOLDER = "<img class=\"" + FEATURED + "\">";

    private static final String FIGURE = "<figure";

    private static final String CLASS = "class=\"" + MEDIA + "\"";

    private final BlockRenders renders;
    private final PostThumbnails thumbnails;

    @Inject
    public MediaTextRenderer(BlockRenders renders, PostThumbnails thumbnails) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.thumbnails = Objects.requireNonNull(thumbnails, "thumbnails");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        String content = context.content();
        JsonNode attributes = context.attributes();
        if (!PhpValues.truthy(attributes.get("useFeaturedImage"))) {
            return content;
        }
        RenderScope scope = renders.scope();
        Optional<RenderPost> current = scope.currentPost();
        if (current.isEmpty()) {
            return content;
        }
        PostId post = current.get().id();
        Optional<String> url = thumbnails.url(post, "post-thumbnail");
        if (url.isEmpty()) {
            return content;
        }
        String sizeSlug = text(attributes.get("mediaSizeSlug"));
        Featured featured = new Featured(
                scope.uniqueId(ID_PREFIX),
                url.get(),
                PhpValues.trim(Kses.stripTags(thumbnails.alt(post))),
                thumbnails.thumbnailId(post),
                sizeSlug == null ? "full" : sizeSlug,
                PhpValues.truthy(attributes.get("imageFill")),
                CoverRenderer.focalPosition(attributes.get("focalPoint")).orElse("50% 50%"),
                "right".equals(text(attributes.get("mediaPosition"))));
        return apply(content, featured);
    }

    /**
     * What the featured image path writes.
     *
     * @param id the generated id of the media figure
     * @param url the thumbnail's URL
     * @param alt the alternative text, tags stripped and trimmed
     * @param thumbnailId the thumbnail attachment's id
     * @param sizeSlug the size name written in the class
     * @param imageFill whether the image fills its column
     * @param position the object position written with {@code imageFill}
     * @param mediaRight whether the media is on the right
     */
    record Featured(
            String id,
            String url,
            String alt,
            long thumbnailId,
            String sizeSlug,
            boolean imageFill,
            String position,
            boolean mediaRight) {}

    /** The four steps over the saved content. */
    static String apply(String content, Featured featured) {
        return apply(content, featured, true);
    }

    /**
     * The four steps; with {@code wellFormedOnly} false, the empty image is written after every opener text, as in
     * WordPress.
     */
    static String apply(String content, Featured featured, boolean wellFormedOnly) {
        String html = content;
        if (featured.imageFill()) {
            HtmlTagProcessor fill = new HtmlTagProcessor(html);
            while (fill.nextTag(TagQuery.tag("div").withClassName("wp-block-media-text"))) {
                fill.removeClass("is-image-fill");
                fill.addClass("is-image-fill-element");
            }
            html = fill.getUpdatedHtml();
        }
        html = withMediaId(html, featured.id(), featured.mediaRight());
        html = withPlaceholders(html, featured.id(), wellFormedOnly);
        HtmlTagProcessor processor = new HtmlTagProcessor(html);
        if (!processor.nextTag("figure")) {
            return html;
        }
        processor.removeAttribute("id");
        if (!processor.nextTag(TagQuery.tag("img").withClassName(FEATURED))) {
            return html;
        }
        processor.setAttribute("src", Kses.wordPress().escUrl(featured.url()));
        processor.setAttribute("class", "wp-image-" + featured.thumbnailId() + " size-" + featured.sizeSlug());
        processor.setAttribute("alt", featured.alt());
        if (featured.imageFill()) {
            processor.setAttribute("style", "object-position:" + featured.position() + ";");
        }
        return processor.getUpdatedHtml();
    }

    /** The first media figure, or the last one, given the generated id. */
    private static String withMediaId(String html, String id, boolean last) {
        HtmlTagProcessor processor = new HtmlTagProcessor(html);
        TagQuery media = TagQuery.tag("figure").withClassName(MEDIA);
        boolean found = false;
        while (processor.nextTag(media)) {
            found = true;
            if (!last) {
                break;
            }
            processor.setBookmark("media");
        }
        if (!found) {
            return html;
        }
        if (last && !processor.seek("media")) {
            return html;
        }
        processor.setAttribute("id", id);
        return processor.getUpdatedHtml();
    }

    /**
     * The content with the empty featured image written after every opener text WordPress's pattern finds; with
     * {@code wellFormedOnly}, only after those whose {@code >} ends a token (a tag, or a bogus comment, after which the
     * image is a tag of its own) and those inside one HTML comment.
     */
    static String withPlaceholders(String html, String id, boolean wellFormedOnly) {
        TokenPositions positions = null;
        StringBuilder out = null;
        int copied = 0;
        int from = 0;
        while (true) {
            int start = html.indexOf(FIGURE, from);
            if (start < 0) {
                break;
            }
            int end = openerEnd(html, start, id);
            if (end < 0) {
                from = start + 1;
                continue;
            }
            from = end;
            if (wellFormedOnly) {
                if (positions == null) {
                    positions = new TokenPositions(html);
                }
                if (!positions.endsToken(end)
                        && !(positions.kind(start) == TokenPositions.Kind.IN_COMMENT
                                && positions.sameComment(start, end))) {
                    continue;
                }
            }
            if (out == null) {
                out = new StringBuilder(html.length() + PLACEHOLDER.length());
            }
            out.append(html, copied, end).append(PLACEHOLDER);
            copied = end;
        }
        if (out == null) {
            return html;
        }
        return out.append(html, copied, html.length()).toString();
    }

    /**
     * Where the opener text {@code <figure id="<id>" class="wp-block-media-text__media">} starting at {@code start}
     * ends (after its {@code >}), with white space of one or more characters after the name and between the attributes
     * and of any length before the {@code >}; -1 when the text there is not one.
     */
    static int openerEnd(String html, int start, String id) {
        int i = start + FIGURE.length();
        int spaces = spaces(html, i);
        if (spaces == i) {
            return -1;
        }
        String identity = "id=\"" + id + "\"";
        if (!html.startsWith(identity, spaces)) {
            return -1;
        }
        i = spaces + identity.length();
        spaces = spaces(html, i);
        if (spaces == i || !html.startsWith(CLASS, spaces)) {
            return -1;
        }
        i = spaces(html, spaces + CLASS.length());
        return i < html.length() && html.charAt(i) == '>' ? i + 1 : -1;
    }

    /**
     * The offset after the white space (PCRE's {@code \s}: space, tab, line feed, vertical tab, form feed, carriage
     * return) at {@code at}.
     */
    private static int spaces(String html, int at) {
        int i = at;
        while (i < html.length() && isSpace(html.charAt(i))) {
            i++;
        }
        return i;
    }

    private static boolean isSpace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\u000B' || c == '\f' || c == '\r';
    }

    private static String text(JsonNode value) {
        return value != null && value.isTextual() ? value.textValue() : null;
    }
}
