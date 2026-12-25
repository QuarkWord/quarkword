package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Random;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.runtime.BlocksConfig;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.blocksrender.PhpJsonEncode;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.blocksrender.RenderMedia.GalleryAttachment;
import org.quarkword.blocksrender.RenderMedia.GalleryQuery;
import org.quarkword.blocksrender.RenderMedia.ImageSource;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.runtime.LoadingOptimization;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.blocksrender.supports.ViewportMediaQueries;
import org.quarkword.core.PostId;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.OrderKey;
import org.quarkword.posts.PostOrder;
import org.quarkword.posts.PostSnapshot;

/**
 * {@code core/gallery}, as WordPress's render callback writes it, in this order:
 *
 * <ol>
 *   <li>With a {@code dynamicContent} that is not empty, the gallery shows the images attached to a post: its
 *       {@code source} must be {@code core/attached-media} (anything else renders {@code ""}); the post is the
 *       context's {@code postId}, else the current post (none renders {@code ""}); a post the viewer may not read,
 *       or whose password the request has not given, renders {@code ""} (core-blocks D34). Its image attachments of
 *       status {@code inherit} are read, at most 100 (or {@code quarkword.blocks.max-query-items} when lower), by
 *       date or by
 *       {@code title} ({@code args.orderBy}), descending unless {@code args.order} is {@code asc} in any case; none
 *       renders {@code ""}. Each one renders as an image block
 *       ({@link #imageBlock}) in the gallery's context, inside {@code <figure <wrapper attributes>>} with the classes
 *       {@code wp-block-gallery has-nested-images columns-<n>} (or {@code columns-default}) and {@code is-cropped}
 *       when the images are cropped, followed by the saved content (the gallery's caption).
 *   <li>The request's next {@code wp-block-gallery-<n>} ({@link RenderScope#uniqueId}) goes on the first tag, after
 *       the images rendered; a gallery that renders nothing still takes one and stores its gap.
 *   <li>The gap rule ({@link GalleryGap}), with the theme's global gallery styles read once per request.
 *   <li>With {@code randomOrder}, the image figures are shuffled in place.
 *   <li>When the {@code core/image} state holds lightbox images of this gallery (their {@code galleryId} is the
 *       gallery's context's), the first tag gets {@code data-wp-interactive="core/gallery"} and the context
 *       {@code {"galleryId":\u2026}}, and each later {@code figure} whose {@code data-wp-key} names an image of the
 *       state gets, in the order of the markup, {@code Enlarged image N of T} ({@code : <alt>} after it when the alt is
 *       not empty as PHP reads it), {@code Enlarge N of T} and the {@code order} N - 1, T being the number of this
 *       gallery's lightbox images. As in WordPress, the figures of a gallery nested in it count too.
 * </ol>
 *
 * The post is read through the viewer's visibility ({@link RenderScope#post}) and its password
 * ({@link RenderChains#passwordRequired}), as footnotes, featured images and the {@code [gallery]} and
 * {@code [playlist]} shortcodes read theirs; WordPress checks neither for this block. Its attachments are then read
 * through {@link RenderMedia}.
 */
@ApplicationScoped
public class GalleryRenderer implements BlockRenderer {

    static final String NAME = GalleryDataFilter.GALLERY;

    static final String SOURCE = "core/attached-media";

    /**
     * The most images a dynamic gallery shows, WordPress's own number; {@code quarkword.blocks.max-query-items} lowers
     * it when set below.
     */
    static final int LIMIT = 100;

    /** WordPress's loading context of {@code wp_get_attachment_image}. */
    static final String LOADING_CONTEXT = "wp_get_attachment_image";

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private static final String IMAGE_CLASS = "wp-block-image";

    private static final Kses KSES = Kses.wordPress();

    private final BlockRenders renders;
    private final RenderMedia media;
    private final BlockWrapper wrapper;
    private final GlobalSettings settings;
    private final ViewportMediaQueries viewports;
    private final LoadingOptimization loading;
    private final RenderChains chains;
    private final int limit;

    @Inject
    public GalleryRenderer(
            BlockRenders renders,
            RenderMedia media,
            BlockWrapper wrapper,
            GlobalSettings settings,
            ViewportMediaQueries viewports,
            LoadingOptimization loading,
            RenderChains chains,
            BlocksConfig config) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.media = Objects.requireNonNull(media, "media");
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
        this.settings = Objects.requireNonNull(settings, "settings");
        this.viewports = Objects.requireNonNull(viewports, "viewports");
        this.loading = Objects.requireNonNull(loading, "loading");
        this.chains = Objects.requireNonNull(chains, "chains");
        this.limit = Math.min(LIMIT, config.maxQueryItems());
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        ObjectNode attributes = context.attributes();
        RenderScope scope = renders.scope();
        String content = context.content();
        if (PhpValues.truthy(attributes.get("dynamicContent"))) {
            Optional<String> dynamic = dynamic(context, attributes, scope);
            if (dynamic.isEmpty()) {
                return "";
            }
            content = dynamic.get();
        }
        RequestState state = RequestState.of(scope, settings);
        String uniqueClass = scope.uniqueId("wp-block-gallery-");
        String html = FirstTagClass.add(content, uniqueClass, tag -> true);
        GalleryGap.store(
                uniqueClass,
                attributes.get("style"),
                state.globalStyles,
                viewports.current(false),
                scope.styleStores());
        if (PhpValues.truthy(attributes.get("randomOrder"))) {
            html = shuffle(html, state.random);
        }
        return navigation(html, context.blockContext().get("galleryId"), scope);
    }

    /** The dynamic gallery's markup; empty when it renders nothing. */
    private Optional<String> dynamic(BlockRenderContext context, ObjectNode attributes, RenderScope scope) {
        JsonNode dynamicContent = attributes.get("dynamicContent");
        JsonNode source = dynamicContent.get("source");
        if (source == null || !source.isTextual() || !source.textValue().equals(SOURCE)) {
            return Optional.empty();
        }
        long post = postId(context, scope);
        if (post <= 0) {
            return Optional.empty();
        }
        // only a post the viewer may read, and whose password the request gave (core-blocks D34)
        Optional<PostSnapshot> parent = scope.post(PostId.of(post));
        if (parent.isEmpty() || chains.passwordRequired(parent.get())) {
            return Optional.empty();
        }
        JsonNode args = dynamicContent.get("args");
        GalleryQuery query =
                new GalleryQuery(Optional.empty(), post, List.of(), order(args), false, false, OptionalInt.of(limit));
        List<GalleryAttachment> attachments = media.galleryAttachments(query);
        if (attachments.isEmpty()) {
            return Optional.empty();
        }
        ObjectNode imageContext = context.blockContext();
        for (String key : List.of("allowResize", "imageCrop", "fixedHeight", "navigationButtonType")) {
            JsonNode value = attributes.get(key);
            if (value != null) {
                imageContext.set(key, value);
            }
        }
        StringBuilder images = new StringBuilder();
        for (GalleryAttachment attachment : attachments) {
            imageBlock(attachment, attributes, scope)
                    .ifPresent(block -> images.append(renders.render(block, imageContext, true)));
        }
        StringBuilder classes = new StringBuilder("wp-block-gallery has-nested-images");
        JsonNode columns = attributes.get("columns");
        classes.append(
                columns == null || columns.isNull() ? " columns-default" : " columns-" + PhpValues.toLong(columns));
        if (PhpValues.truthy(attributes.get("imageCrop"))) {
            classes.append(" is-cropped");
        }
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("class", classes.toString());
        return Optional.of("<figure " + wrapper.attributes(extra) + ">" + images + context.content() + "</figure>");
    }

    /**
     * The post whose attachments the gallery shows: the context's {@code postId} when it names one
     * ({@link PhpValues#positiveId}), the current post when the context has none or null, as WordPress's {@code ??}
     * reads it; 0 (no images) for any other value.
     */
    private static long postId(BlockRenderContext context, RenderScope scope) {
        JsonNode value = context.blockContext().get("postId");
        if (value == null || value.isNull()) {
            return scope.currentPost().map(post -> post.id().value()).orElse(0L);
        }
        return PhpValues.positiveId(value);
    }

    /**
     * The query's order: {@code args.orderBy} {@code date} or {@code title} (anything else by date), descending unless
     * {@code args.order} upper-cases to {@code ASC}; ties by id. An {@code order} that is a list or an object counts as
     * none (WordPress stops the page with a type error there).
     */
    static List<PostOrder> order(JsonNode args) {
        JsonNode orderBy = args != null && args.isObject() ? args.get("orderBy") : null;
        JsonNode order = args != null && args.isObject() ? args.get("order") : null;
        OrderKey key =
                orderBy != null && orderBy.isTextual() && orderBy.textValue().equals("title")
                        ? OrderKey.TITLE
                        : OrderKey.DATE;
        String direction =
                order == null || order.isNull() || order.isContainerNode() ? "" : PhpValues.scalarString(order);
        boolean ascending = asciiUpper(direction).equals("ASC");
        return List.of(new PostOrder(key, ascending), new PostOrder(OrderKey.ID, true));
    }

    /**
     * The image block WordPress makes for one attachment of a dynamic gallery; empty when the attachment has no image
     * at the gallery's size. Its figure is {@code <figure class="wp-block-image size-<sizeSlug>">}, the {@code img}
     * that {@code wp_get_attachment_image} writes at that size (class {@code wp-image-<id>}, the style
     * {@code aspect-ratio:<r>;object-fit:cover} through safecss when an aspect ratio other than {@code auto} is set,
     * and the loading attributes) inside a link to the file ({@code media}, {@code file}) or the attachment's page
     * ({@code attachment}, {@code post}), with {@code target="_blank" rel="noopener"} for a {@code _blank} target, and
     * the raw caption through kses in a {@code figcaption} when it is not empty. Its attributes are {@code id},
     * {@code data-id}, {@code sizeSlug}, the link destination, the lightbox for {@code lightbox}, and the aspect ratio
     * with {@code scale} {@code cover}.
     */
    private Optional<Block> imageBlock(GalleryAttachment attachment, ObjectNode attributes, RenderScope scope) {
        long id = attachment.id();
        JsonNode slug = attributes.get("sizeSlug");
        String size = slug == null || slug.isNull() ? "large" : Objects.toString(PhpValues.scalarString(slug), "");
        RenderMedia.Named named = new RenderMedia.Named(size);
        Optional<ImageSource> shown = media.imageSrc(id, named);
        if (shown.isEmpty()) {
            return Optional.empty();
        }
        Map<String, String> attr = new LinkedHashMap<>();
        attr.put("class", "wp-image-" + id);
        JsonNode aspectRatio = attributes.get("aspectRatio");
        String ratio = PhpValues.truthy(aspectRatio) ? PhpValues.scalarString(aspectRatio) : null;
        if (ratio != null && ratio.equals("auto")) {
            ratio = null;
        }
        if (ratio != null) {
            attr.put("style", KSES.safeCss("aspect-ratio:" + ratio + ";object-fit:cover;"));
        }
        Map<String, String> input = new LinkedHashMap<>(attr);
        input.put("width", Integer.toString(shown.get().width()));
        input.put("height", Integer.toString(shown.get().height()));
        Map<String, String> loadingAttributes = loading.attributes("img", input, LOADING_CONTEXT, scope.inTheLoop());
        String img = media.attachmentImage(id, named, attr, loadingAttributes);
        if (img.isEmpty()) {
            return Optional.empty();
        }
        ObjectNode imageAttributes = NODES.objectNode();
        imageAttributes.put("id", id);
        imageAttributes.put("data-id", Long.toString(id));
        imageAttributes.put("sizeSlug", size);
        String linkTo = text(attributes.get("linkTo"));
        String href = null;
        switch (linkTo) {
            case "media", "file" -> {
                href = attachment.fileUrl();
                imageAttributes.put("linkDestination", "media");
            }
            case "attachment", "post" -> {
                href = attachment.pageLink();
                imageAttributes.put("linkDestination", "attachment");
            }
            case "lightbox" -> {
                imageAttributes.put("linkDestination", "none");
                imageAttributes.putObject("lightbox").put("enabled", true);
            }
            default -> {}
        }
        if (ratio != null) {
            imageAttributes.put("aspectRatio", ratio);
            imageAttributes.put("scale", "cover");
        }
        StringBuilder figure = new StringBuilder("<figure class=\"")
                .append(Kses.escAttr(IMAGE_CLASS + " size-" + size))
                .append("\">");
        if (href != null) {
            figure.append("<a href=\"").append(KSES.escUrl(href)).append('"');
            if (text(attributes.get("linkTarget")).equals("_blank")) {
                figure.append(" target=\"_blank\" rel=\"noopener\"");
            }
            figure.append('>').append(img).append("</a>");
        } else {
            figure.append(img);
        }
        String caption = attachment.caption();
        if (!caption.isEmpty()) {
            figure.append("<figcaption class=\"wp-element-caption\">")
                    .append(KSES.post(caption))
                    .append("</figcaption>");
        }
        figure.append("</figure>");
        return Optional.of(Block.builder(ImageRenderer.NAME)
                .attributes(imageAttributes)
                .text(figure.toString())
                .build());
    }

    /**
     * {@code html} with each image figure moved to another one's place at random: every {@code <figure} whose opening
     * tag holds the word {@code wp-block-image}, through the first {@code </figure>} after it (a nested figure ends
     * it), as WordPress matches them; the text between them stays where it is.
     */
    static String shuffle(String html, Random random) {
        List<int[]> spans = new ArrayList<>();
        int from = 0;
        // openers before one '>' share it, and the last word before it: each stretch of the markup is read once
        int close = -1;
        int lastWord = -1;
        while (true) {
            int at = html.indexOf("<figure", from);
            if (at < 0) {
                break;
            }
            int attributes = at + "<figure".length();
            if (attributes > close) {
                close = html.indexOf('>', attributes);
                if (close < 0) {
                    break;
                }
                lastWord = lastWord(html, attributes, close, IMAGE_CLASS);
            }
            if (lastWord < attributes) {
                from = at + 1;
                continue;
            }
            int end = html.indexOf("</figure>", close + 1);
            if (end < 0) {
                break;
            }
            end += "</figure>".length();
            spans.add(new int[] {at, end});
            from = end;
        }
        if (spans.size() < 2) {
            return html;
        }
        List<String> figures = new ArrayList<>(spans.size());
        for (int[] span : spans) {
            figures.add(html.substring(span[0], span[1]));
        }
        Collections.shuffle(figures, random);
        StringBuilder out = new StringBuilder(html.length());
        int last = 0;
        for (int i = 0; i < spans.size(); i++) {
            out.append(html, last, spans.get(i)[0]).append(figures.get(i));
            last = spans.get(i)[1];
        }
        return out.append(html, last, html.length()).toString();
    }

    /**
     * Where the last {@code word} between {@code start} and {@code end} of {@code text} with no word character next to
     * it starts; -1 when there is none.
     */
    private static int lastWord(String text, int start, int end, String word) {
        for (int at = end - word.length(); at >= start; at--) {
            if (text.charAt(at) == word.charAt(0)
                    && text.startsWith(word, at)
                    && (at == 0 || !isWordChar(text.charAt(at - 1)))
                    && (at + word.length() >= text.length() || !isWordChar(text.charAt(at + word.length())))) {
                return at;
            }
        }
        return -1;
    }

    private static boolean isWordChar(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '_';
    }

    /** The lightbox navigation of the gallery's images (step 5); {@code html} itself without lightbox images. */
    private static String navigation(String html, JsonNode galleryId, RenderScope scope) {
        if (galleryId == null || galleryId.isNull()) {
            return html;
        }
        int total = ImageRenders.of(scope).lightboxImages(galleryId);
        if (total == 0) {
            return html;
        }
        HtmlTagProcessor processor = new HtmlTagProcessor(html);
        if (!processor.nextTag()) {
            return html;
        }
        processor.setAttribute("data-wp-interactive", "core/gallery");
        // a value PHP cannot encode (an infinite number another context filter gave) makes wp_json_encode give false,
        // which removes the attribute
        PhpJsonEncode.tryEncode(galleryId)
                .ifPresentOrElse(
                        json -> processor.setAttribute("data-wp-context", "{\"galleryId\":" + json + "}"),
                        () -> processor.removeAttribute("data-wp-context"));
        ObjectNode labels = NODES.objectNode();
        int n = 0;
        while (processor.nextTag("figure")) {
            String key = processor.getAttribute("data-wp-key");
            JsonNode image = key == null
                    ? null
                    : scope.interactivity()
                            .stateValue(ImageLightboxFilter.NAMESPACE, "metadata", key)
                            .orElse(null);
            if (image == null || !image.isObject()) {
                continue;
            }
            n++;
            JsonNode alt = image.get("alt");
            String label = "Enlarged image " + n + " of " + total;
            if (PhpValues.truthy(alt) && !alt.isContainerNode()) {
                label += ": " + PhpValues.scalarString(alt);
            }
            ObjectNode entry = labels.putObject(key);
            entry.put("customAriaLabel", label);
            entry.put("triggerButtonAriaLabel", "Enlarge " + n + " of " + total);
            entry.put("order", n - 1);
        }
        if (!labels.isEmpty()) {
            ObjectNode update = NODES.objectNode();
            update.set("metadata", labels);
            scope.interactivity().mergeState(ImageLightboxFilter.NAMESPACE, update);
        }
        return processor.getUpdatedHtml();
    }

    /** A text value as it is; {@code ""} for anything else. */
    private static String text(JsonNode value) {
        return value != null && value.isTextual() ? value.textValue() : "";
    }

    private static String asciiUpper(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            out.append(c >= 'a' && c <= 'z' ? (char) (c - ('a' - 'A')) : c);
        }
        return out.toString();
    }

    /**
     * What WordPress keeps in statics for the gallery during one request: the global styles, and the shuffle's
     * source.
     */
    static final class RequestState {

        final JsonNode globalStyles;

        final Random random = new Random();

        private RequestState(JsonNode globalStyles) {
            this.globalStyles = globalStyles;
        }

        static RequestState of(RenderScope scope, GlobalSettings settings) {
            return scope.slot(
                    RequestState.class,
                    () -> new RequestState(settings.style("blocks", NAME).orElse(null)));
        }
    }
}
