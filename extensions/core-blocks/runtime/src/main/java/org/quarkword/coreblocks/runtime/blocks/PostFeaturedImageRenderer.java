package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.coreblocks.PostThumbnails;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.lib.wpstyleengine.StyleEngine;
import org.quarkword.lib.wpstyleengine.StyleResult;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostSnapshot;

/**
 * {@code core/post-featured-image}, as WordPress's render callback writes it: {@code <figure wrapper>image
 * overlay</figure>}, the two inside a link to the post when {@code isLink} is truthy.
 *
 * <ul>
 *   <li>The post is the one the context's {@code postId} names, read as the viewer may read it: nothing is written
 *       without a context {@code postId}, for an id that is not an integer above 0 or a text of ASCII digits, or for a
 *       post the viewer may not read. A password-protected post's featured image is shown, as WordPress shows it.
 *   <li>The image is the post's featured image at {@code sizeSlug} ({@code post-thumbnail} when the attribute is not
 *       set), through {@link PostThumbnails#html}: its class is the border classes when there are any (in place of
 *       {@code attachment-<size> size-<size>}); with {@code isLink} its alternative text is the post's title (with
 *       its {@code Protected: } or {@code Private: } prefix and the title filters, tags stripped, trimmed), or
 *       {@code Untitled post <id>} when the title is empty as PHP reads it; its style is the block style below.
 *   <li>The block style: the border declarations, then {@code aspect-ratio:<v>;} (unless {@code auto}) and
 *       {@code width:100%;} for a non-empty {@code aspectRatio}, {@code height:<v>;} for a non-empty {@code height}
 *       or else {@code height:auto;} with a {@code width}, {@code width:<v>;}, {@code object-fit:<scale>;} for a
 *       non-empty {@code scale}, then the shadow declarations. Each value's declaration is written as WordPress's
 *       {@code safecss_filter_attr} keeps it, attribute-escaped. A value whose declaration safecss would drop or
 *       change, or that holds a {@code ;} (where safecss ends a declaration), counts as not set (WordPress writes what
 *       safecss keeps of it, its {@code ;} included, extra declarations too).
 *   <li>Without a featured image, and with {@code useFirstImageFromPost}, the first image of the post's raw content
 *       ({@link FirstImage#copy}) with the block style; it is not read while the post's password is required. Without
 *       an image nothing is written.
 *   <li>The overlay, when {@code dimRatio} is truthy: {@code <span class="C" style="S" aria-hidden="true"></span>},
 *       {@code C} the overlay class, the border classes, {@code has-background-dim}, {@code has-background-dim-<d>},
 *       the overlay colour's and the gradient's classes; {@code S} the border declarations, then
 *       {@code background-image: <customGradient>;} and {@code background-color: <customOverlayColor>;}, joined by
 *       spaces and passed through safecss. A custom value that holds a {@code ;} or that safecss would not keep
 *       whole counts as not set.
 *   <li>The link: {@code <a href="P" target="T" R>}, {@code P} the escaped permalink, {@code T} the
 *       attribute-escaped {@code linkTarget} and {@code R} {@code rel="..."} for a non-empty {@code rel}, else
 *       nothing, which leaves a space before {@code >}.
 * </ul>
 */
@ApplicationScoped
public class PostFeaturedImageRenderer implements BlockRenderer {

    static final String NAME = "core/post-featured-image";

    private static final Kses KSES = Kses.wordPress();

    private final BlockRenders renders;
    private final RenderChains chains;
    private final BlockWrapper wrapper;
    private final LinkBuilder links;
    private final PostThumbnails thumbnails;

    @Inject
    public PostFeaturedImageRenderer(
            BlockRenders renders,
            RenderChains chains,
            BlockWrapper wrapper,
            LinkBuilder links,
            PostThumbnails thumbnails) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.chains = Objects.requireNonNull(chains, "chains");
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
        this.links = Objects.requireNonNull(links, "links");
        this.thumbnails = Objects.requireNonNull(thumbnails, "thumbnails");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        if (!PostReads.hasContextPostId(context)) {
            return "";
        }
        Optional<PostSnapshot> found = PostReads.contextPost(context, renders.scope());
        if (found.isEmpty()) {
            return "";
        }
        PostSnapshot post = found.get();
        ObjectNode attributes = context.attributes();
        boolean isLink = PhpValues.truthy(attributes.get("isLink"));
        JsonNode sizeSlug = attributes.get("sizeSlug");
        String size = sizeSlug == null || sizeSlug.isNull() ? "post-thumbnail" : PhpValues.phpString(sizeSlug);

        StyleResult border = StyleEngine.getStyles(AvatarRenderer.borderStyles(attributes));
        String blockStyle = border.css() + extraStyles(attributes) + shadow(attributes);
        Map<String, String> attr = new LinkedHashMap<>();
        if (!border.classnames().isEmpty()) {
            attr.put("class", border.classnames());
        }
        if (isLink) {
            String title = chains.title(post);
            attr.put(
                    "alt",
                    phpNonEmpty(title)
                            ? PhpValues.trim(Kses.stripTags(title))
                            : "Untitled post " + post.id().value());
        }
        if (!blockStyle.isEmpty()) {
            attr.put("style", blockStyle);
        }

        String image = thumbnails.html(post.id(), size, attr);
        if (image.isEmpty()
                && PhpValues.truthy(attributes.get("useFirstImageFromPost"))
                && !chains.passwordRequired(post)) {
            image = FirstImage.copy(post.content(), blockStyle).orElse("");
        }
        if (image.isEmpty()) {
            return "";
        }
        String inner = image + overlay(attributes, border);
        if (isLink) {
            JsonNode rel = attributes.get("rel");
            inner = "<a href=\"" + KSES.escUrl(links.post(post)) + "\" target=\""
                    + Kses.escAttr(PhpValues.phpString(attributes.get("linkTarget"))) + "\" "
                    + (PhpValues.truthy(rel) ? "rel=\"" + Kses.escAttr(PhpValues.phpString(rel)) + "\"" : "") + ">"
                    + inner + "</a>";
        }
        return "<figure " + wrapper.attributes() + ">" + inner + "</figure>";
    }

    /** The declarations of {@code aspectRatio}, {@code height}, {@code width} and {@code scale}, each with its ";". */
    private static String extraStyles(ObjectNode attributes) {
        StringBuilder styles = new StringBuilder();
        Optional<String> aspect = text(attributes, "aspectRatio").filter(PostFeaturedImageRenderer::phpNonEmpty);
        if (aspect.isPresent()) {
            if (aspect.get().equals("auto")) {
                styles.append("width:100%;");
            } else {
                declaration("aspect-ratio", aspect.get())
                        .ifPresent(kept -> styles.append(kept).append("width:100%;"));
            }
        }
        Optional<String> height =
                text(attributes, "height").filter(v -> !v.isEmpty()).flatMap(v -> declaration("height", v));
        Optional<String> width =
                text(attributes, "width").filter(v -> !v.isEmpty()).flatMap(v -> declaration("width", v));
        if (height.isPresent()) {
            styles.append(height.get());
        } else if (width.isPresent()) {
            styles.append("height:auto;");
        }
        width.ifPresent(styles::append);
        text(attributes, "scale")
                .filter(PostFeaturedImageRenderer::phpNonEmpty)
                .flatMap(v -> declaration("object-fit", v))
                .ifPresent(styles::append);
        return styles.toString();
    }

    /**
     * {@code <property>:<value>} as safecss keeps it, attribute-escaped, with its ";"; empty when the value is not
     * {@link #oneDeclaration one declaration safecss keeps whole}.
     */
    private static Optional<String> declaration(String property, String value) {
        if (!oneDeclaration(property, value)) {
            return Optional.empty();
        }
        String written = property + ":" + value;
        String kept = KSES.safeCss(written);
        return kept.equals(PhpValues.trim(written)) ? Optional.of(Kses.escAttr(kept) + ";") : Optional.empty();
    }

    /**
     * Whether {@code value} stays one declaration of {@code property} that safecss keeps as it is: no {@code ;} at all
     * (safecss reads each one as the end of a declaration, even inside a quoted string, and keeps the declarations it
     * makes of the rest: {@code 1";background:url(x)} is two to it), and {@link CssValues#singleDeclaration}'s check.
     */
    private static boolean oneDeclaration(String property, String value) {
        return value.indexOf(';') < 0
                && CssValues.singleDeclaration(property, value).isPresent();
    }

    /** The shadow declarations of {@code style.shadow}, through the style engine. */
    private static String shadow(ObjectNode attributes) {
        JsonNode style = attributes.get("style");
        JsonNode shadow = style != null && style.isObject() ? style.get("shadow") : null;
        if (!PhpValues.truthy(shadow)) {
            return "";
        }
        ObjectNode styles = JsonNodeFactory.instance.objectNode();
        styles.set("shadow", shadow);
        return StyleEngine.getStyles(styles).css();
    }

    /** The overlay span, or {@code ""} when {@code dimRatio} is not truthy. */
    private static String overlay(ObjectNode attributes, StyleResult border) {
        JsonNode dimRatio = attributes.get("dimRatio");
        if (!PhpValues.truthy(dimRatio)) {
            return "";
        }
        List<String> classes = new ArrayList<>();
        classes.add("wp-block-post-featured-image__overlay");
        if (!border.classnames().isEmpty()) {
            classes.add(border.classnames());
        }
        classes.add("has-background-dim");
        classes.add("has-background-dim-" + PhpValues.phpString(dimRatio));
        Optional<String> overlayColor = text(attributes, "overlayColor").filter(PostFeaturedImageRenderer::phpNonEmpty);
        Optional<String> gradient = text(attributes, "gradient").filter(PostFeaturedImageRenderer::phpNonEmpty);
        Optional<String> customGradient = text(attributes, "customGradient")
                .filter(PostFeaturedImageRenderer::phpNonEmpty)
                .filter(v -> oneDeclaration("background-image", v));
        Optional<String> customOverlayColor = text(attributes, "customOverlayColor")
                .filter(PostFeaturedImageRenderer::phpNonEmpty)
                .filter(v -> oneDeclaration("background-color", v));
        overlayColor.ifPresent(slug -> classes.add("has-" + slug + "-background-color"));
        if (gradient.isPresent() || customGradient.isPresent()) {
            classes.add("has-background-gradient");
        }
        gradient.ifPresent(slug -> classes.add("has-" + slug + "-gradient-background"));

        List<String> parts = new ArrayList<>();
        parts.add(border.css());
        customGradient.ifPresent(v -> parts.add("background-image: " + v + ";"));
        customOverlayColor.ifPresent(v -> parts.add("background-color: " + v + ";"));
        String style = KSES.safeCss(String.join(" ", parts));
        return "<span class=\"" + Kses.escAttr(String.join(" ", classes)) + "\" style=\"" + Kses.escAttr(style)
                + "\" aria-hidden=\"true\"></span>";
    }

    /** The attribute's text, when it is a text. */
    private static Optional<String> text(ObjectNode attributes, String name) {
        JsonNode value = attributes.get(name);
        return value != null && value.isTextual() ? Optional.of(value.textValue()) : Optional.empty();
    }

    /** PHP's {@code !empty} of a text: neither {@code ""} nor {@code "0"}. */
    private static boolean phpNonEmpty(String text) {
        return !text.isEmpty() && !text.equals("0");
    }
}
