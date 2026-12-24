package org.quarkword.blocksrender.runtime;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import org.jboss.logging.Logger;
import org.quarkword.blocksrender.BlocksRenderConfig;
import org.quarkword.blocksrender.ContentMedia;

/**
 * WordPress's {@code wp_get_loading_optimization_attributes}: the {@code decoding}, {@code loading} and
 * {@code fetchpriority} attributes an image or an iframe should get, from its attributes, the context it is filtered
 * in and the request's content-media count. In the loop of the main query, the first media of the request (as many
 * as {@link ContentMedia#omitThreshold()}) are taken as in the viewport and the rest lazy; the first in-viewport image
 * of at least {@link ContentMedia#minPriorityPixels()} pixels gets {@code fetchpriority="high"}, once per request.
 * Outside the loop every medium is lazy. In the context of a header template part ({@code template_part_header}) every
 * medium is taken as in the viewport, in the loop or not, and a medium counts only when it has at least
 * {@link ContentMedia#minPriorityPixels()} pixels; the context of a header image ({@code get_header_image_tag}) is
 * followed the same way, wherever the image renders (before the header, in the loop, after the footer). Once the
 * page's header has started ({@link org.quarkword.blocksrender.RenderScope#startHeader()}, WordPress's
 * {@code get_header}), before the main query's loop starts and before the page's footer starts
 * ({@link org.quarkword.blocksrender.RenderScope#startFooter()}, WordPress's {@code get_footer}), every medium outside
 * the loop is taken as in the viewport too, and counts by the same pixel rule; after the footer has started such a
 * medium is lazy again, whether a loop ran or not. The content tags hand an iframe over as 100 by 100 pixels, as
 * WordPress does, so an iframe they filter in either case is never counted. An existing {@code loading} or
 * {@code fetchpriority} decides instead and is not counted, and an existing {@code decoding} is answered as given,
 * an empty one included.
 */
@ApplicationScoped
public class LoadingOptimization {

    private static final Logger LOG = Logger.getLogger(LoadingOptimization.class);

    /** The content-tags context of a template part of the {@code header} area. */
    static final String HEADER_CONTEXT = "template_part_header";

    /** The context of a header image, {@code get_header_image_tag}. */
    static final String HEADER_IMAGE_CONTEXT = "get_header_image_tag";

    private final boolean lazyLoading;

    @Inject
    public LoadingOptimization(BlocksRenderConfig config) {
        this(config.lazyLoading());
    }

    /** With {@code lazyLoading} as WordPress's {@code wp_lazy_loading_enabled} for images and iframes. */
    public LoadingOptimization(boolean lazyLoading) {
        this.lazyLoading = lazyLoading;
    }

    /** {@code wp_lazy_loading_enabled(tag, context)}: true for {@code img} and {@code iframe} unless switched off. */
    public boolean lazyLoadingEnabled(String tag, String context) {
        Objects.requireNonNull(context, "context");
        return lazyLoading && ("img".equals(tag) || "iframe".equals(tag));
    }

    /** {@link #attributes(ContentMedia, String, Map, String, boolean, boolean)} on the current scope's count. */
    public Map<String, String> attributes(
            String tag,
            Map<String, String> attr,
            String context,
            boolean inTheContentOfAnotherContext,
            boolean mainLoop) {
        return attributes(
                ScopeAccess.current().contentMedia(), tag, attr, context, inTheContentOfAnotherContext, mainLoop);
    }

    /**
     * Whether the current render scope's page is between the start of its header and the start of the main query's
     * loop or of its footer ({@link org.quarkword.blocksrender.RenderScope#headerStarted()}, and neither
     * {@link org.quarkword.blocksrender.RenderScope#mainLoopStarted()} nor
     * {@link org.quarkword.blocksrender.RenderScope#footerStarted()}); false outside a render scope.
     */
    static boolean afterTheHeaderBeforeTheLoop() {
        RequestRenderScope scope = ScopeAccess.currentImplOrNull();
        return scope != null && scope.headerStarted() && !scope.mainLoopStarted() && !scope.footerStarted();
    }

    /**
     * {@link #attributes(String, Map, String, boolean, boolean)} for an image or an iframe a renderer makes itself (a
     * featured image, for one): inside another content filter when {@code the_content}'s {@code do_blocks} step is
     * rendering it ({@link ContentPass#inTheContent()}) and {@code context} is not {@code the_content}, as WordPress
     * gives such media nothing and leaves them to the content tags of {@code the_content}.
     */
    public Map<String, String> attributes(String tag, Map<String, String> attr, String context, boolean mainLoop) {
        Objects.requireNonNull(context, "context");
        boolean another = !"the_content".equals(context) && ContentPass.inTheContent();
        return attributes(tag, attr, context, another, mainLoop);
    }

    /**
     * The loading attributes of a {@code tag} ({@code img} or {@code iframe}) with the attributes {@code attr} (a
     * missing key is an absent attribute, an empty value a present one; {@code width} and {@code height} are decimal
     * digits) filtered in {@code context}, in WordPress's order: {@code decoding} for an image (its own value, an
     * empty one included, else {@code async}), then {@code fetchpriority} or {@code loading}. Empty for the
     * {@code template} context, for another tag, and when {@code inTheContentOfAnotherContext} (the content filter is
     * running and this is not its own pass: WordPress decides those media when the content filter reaches them).
     * Without both dimensions an image gets only its {@code decoding} and nothing is counted. {@code mainLoop} is
     * whether the rendering is in the loop of the main query. Whether the page's header has started before the main
     * loop and the footer is the current render scope's.
     */
    public Map<String, String> attributes(
            ContentMedia media,
            String tag,
            Map<String, String> attr,
            String context,
            boolean inTheContentOfAnotherContext,
            boolean mainLoop) {
        return attributes(
                media, tag, attr, context, inTheContentOfAnotherContext, mainLoop, afterTheHeaderBeforeTheLoop());
    }

    /**
     * {@link #attributes(ContentMedia, String, Map, String, boolean, boolean)} with {@code afterTheHeader}: whether the
     * page's header has started and neither the main query's loop nor the page's footer has (WordPress's
     * {@code did_action('get_header')}, {@code $wp_query->before_loop} and not {@code did_action('get_footer')}).
     * Outside the loop such a medium is taken as in the viewport and counts when it has at least
     * {@link ContentMedia#minPriorityPixels()} pixels, an image or an iframe alike.
     */
    public Map<String, String> attributes(
            ContentMedia media,
            String tag,
            Map<String, String> attr,
            String context,
            boolean inTheContentOfAnotherContext,
            boolean mainLoop,
            boolean afterTheHeader) {
        Objects.requireNonNull(media, "media");
        Objects.requireNonNull(attr, "attr");
        Objects.requireNonNull(context, "context");
        Map<String, String> out = new LinkedHashMap<>();
        if ("template".equals(context)) {
            return out;
        }
        boolean img = "img".equals(tag);
        if (!img && !"iframe".equals(tag)) {
            return out;
        }
        if (inTheContentOfAnotherContext) {
            return out;
        }
        if (img) {
            String decoding = attr.get("decoding");
            out.put("decoding", decoding == null ? "async" : decoding);
        }
        String width = attr.get("width");
        String height = attr.get("height");
        if (width == null || height == null) {
            return out;
        }
        String loading = attr.get("loading");
        String fetchpriority = attr.get("fetchpriority");
        boolean priorityGiven = fetchpriority != null;
        Boolean inViewport = null;
        boolean counted = false;
        if (loading != null) {
            inViewport = !"lazy".equals(loading);
        }
        if (priorityGiven) {
            switch (fetchpriority) {
                case "high" -> {
                    if ("lazy".equals(loading)) {
                        LOG.debugf(
                                "an image should not be lazy-loaded and marked as high priority at the same time"
                                        + " (%s)",
                                context);
                        out.put("fetchpriority", "high");
                    } else {
                        inViewport = true;
                    }
                }
                case "low" -> {
                    inViewport = false;
                    out.put("fetchpriority", "low");
                }
                case "auto" -> out.put("fetchpriority", "auto");
                default -> {}
            }
        }
        boolean countedWhenLarge = false;
        if (inViewport == null && (HEADER_CONTEXT.equals(context) || HEADER_IMAGE_CONTEXT.equals(context))) {
            // a header part or image is taken as in the viewport wherever it renders; only a large medium counts
            inViewport = true;
            countedWhenLarge = true;
        } else if (inViewport == null && mainLoop) {
            inViewport = media.count() < media.omitThreshold();
            counted = true;
        } else if (inViewport == null && afterTheHeader) {
            // between the header and the main loop: in the viewport; only a large medium counts
            inViewport = true;
            countedWhenLarge = true;
        }
        if (Boolean.TRUE.equals(inViewport)) {
            if (img) {
                highPriority(media, out, width, height, priorityGiven ? fetchpriority : null);
            }
        } else if (!"low".equals(fetchpriority) && lazyLoadingEnabled(tag, context)) {
            out.put("loading", "lazy");
        }
        if (!"auto".equals(fetchpriority)
                && (counted || (countedWhenLarge && pixels(width, height) >= media.minPriorityPixels()))) {
            media.increment();
        }
        return out;
    }

    /** {@code wp_maybe_add_fetchpriority_high_attr}: the one high-priority slot of the request. */
    private static void highPriority(
            ContentMedia media, Map<String, String> out, String width, String height, String existing) {
        if (existing != null && !"auto".equals(existing)) {
            if ("high".equals(existing)) {
                out.put("fetchpriority", "high");
                media.usePrioritySlot();
            }
            return;
        }
        if ("lazy".equals(out.get("loading")) || media.prioritySlotUsed()) {
            return;
        }
        if (pixels(width, height) >= media.minPriorityPixels()) {
            if (!"auto".equals(existing)) {
                out.put("fetchpriority", "high");
            }
            media.usePrioritySlot();
        }
    }

    /** {@code width * height} as PHP multiplies two numeric strings. */
    private static double pixels(String width, String height) {
        return number(width) * number(height);
    }

    private static double number(String digits) {
        try {
            return Double.parseDouble(digits);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
