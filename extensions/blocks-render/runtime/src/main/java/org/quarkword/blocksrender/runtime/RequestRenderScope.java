package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import org.jboss.logging.Logger;
import org.quarkword.blocksrender.BlocksRenderConfig;
import org.quarkword.blocksrender.ContentMedia;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.StyleRegistry;
import org.quarkword.core.RenderPost;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpstyleengine.StyleStores;

/**
 * The render scope of one request: the counters, stores and the post stack WordPress keeps in statics and globals
 * for one PHP process. Outside a request context, {@link ScopeAccess#run} creates one for the outermost call.
 */
@RequestScoped
public class RequestRenderScope implements RenderScope {

    private static final Logger LOG = Logger.getLogger(RequestRenderScope.class);

    private final StyleStores styleStores = new StyleStores();
    private final ScopeContentMedia contentMedia;
    private final Ids ids = new Ids();
    private final CollectedAssets assets;
    private final ContentPass contentPass = new ContentPass(true);
    private final Deque<Optional<RenderPost>> posts = new ArrayDeque<>();
    private final Map<Class<?>, Object> slots = new LinkedHashMap<>();
    private final boolean scriptDebug;
    private Optional<Block> blockToRender = Optional.empty();
    private int renderDepth;
    private boolean depthLimitWarned;
    private boolean inTheLoop;
    private final List<ObjectNode> contextLayers = new ArrayList<>();

    /** A scope outside the container, with the configuration defaults and every style handle registered. */
    RequestRenderScope() {
        this(false);
    }

    @Inject
    RequestRenderScope(BlocksRenderConfig config, StyleRegistry styleRegistry) {
        this(config.scriptDebug(), config.omitLoadingThreshold(), styleRegistry);
    }

    RequestRenderScope(boolean scriptDebug) {
        this(scriptDebug, ScopeContentMedia.DEFAULT_THRESHOLD);
    }

    RequestRenderScope(boolean scriptDebug, int omitLoadingThreshold) {
        this(scriptDebug, omitLoadingThreshold, AllHandlesStyleRegistry.INSTANCE);
    }

    /** A scope outside the container whose style queue takes only the handles {@code styleRegistry} knows. */
    RequestRenderScope(StyleRegistry styleRegistry) {
        this(false, ScopeContentMedia.DEFAULT_THRESHOLD, styleRegistry);
    }

    RequestRenderScope(boolean scriptDebug, int omitLoadingThreshold, StyleRegistry styleRegistry) {
        this.scriptDebug = scriptDebug;
        this.assets = new CollectedAssets(styleStores, scriptDebug, styleRegistry);
        this.contentMedia = new ScopeContentMedia(omitLoadingThreshold);
    }

    @Override
    public String uniqueId(String prefix) {
        return ids.uniqueId(prefix);
    }

    @Override
    public String uniquePrefixedId(String prefix) {
        return ids.uniquePrefixedId(prefix);
    }

    @Override
    public int nextGalleryInstance() {
        return ids.nextGalleryInstance();
    }

    @Override
    public ContentMedia contentMedia() {
        return contentMedia;
    }

    @Override
    public StyleStores styleStores() {
        return styleStores;
    }

    @Override
    public CollectedAssets assets() {
        return assets;
    }

    @Override
    public Optional<RenderPost> currentPost() {
        return posts.isEmpty() ? Optional.empty() : posts.peek();
    }

    @Override
    public <T> T withPost(Optional<RenderPost> post, Supplier<T> work) {
        Objects.requireNonNull(post, "post");
        Objects.requireNonNull(work, "work");
        posts.push(post);
        try {
            return work.get();
        } finally {
            posts.pop();
        }
    }

    @Override
    public Optional<Block> blockToRender() {
        return blockToRender;
    }

    /** Sets WordPress's {@code $block_to_render} for a render callback; the pipeline restores the previous value. */
    void blockToRender(Optional<Block> block) {
        this.blockToRender = Objects.requireNonNull(block, "block");
    }

    @Override
    public boolean scriptDebug() {
        return scriptDebug;
    }

    @Override
    public <T> T slot(Class<T> type, Supplier<T> create) {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(create, "create");
        Object held = slots.get(type);
        if (held == null) {
            held = Objects.requireNonNull(create.get(), "slot value");
            slots.put(type, held);
        }
        return type.cast(held);
    }

    /** How many block renders are running in this request, nested in one another, whoever started them. */
    int renderDepth() {
        return renderDepth;
    }

    /**
     * Whether {@code levels} more levels would go past {@code maxDepth}: true at the limit, with the one warning of the
     * request, and then the render asked for gives {@code ""}.
     */
    boolean atDepthLimit(int maxDepth, int levels) {
        if (renderDepth + levels <= maxDepth) {
            return false;
        }
        warnDepthLimit(maxDepth);
        return true;
    }

    /** The warning that the render stopped at the depth limit, once per request. */
    void warnDepthLimit(int maxDepth) {
        if (!depthLimitWarned) {
            depthLimitWarned = true;
            LOG.warnf("QuarkWord: block rendering stopped at the depth limit of %d levels", maxDepth);
        }
    }

    /** Takes {@code levels} levels of the render depth; the caller gives them back with {@link #releaseLevels}. */
    void takeLevels(int levels) {
        renderDepth += levels;
    }

    /** Gives back levels {@link #takeLevels} took. */
    void releaseLevels(int levels) {
        renderDepth -= levels;
    }

    /** The context layers of the running inner renders, outermost first; the pipeline applies them in this order. */
    List<ObjectNode> contextLayers() {
        return contextLayers;
    }

    /** Runs {@code work} with {@code layer} as the innermost context layer, removed afterwards whatever happens. */
    <T> T withContextLayer(ObjectNode layer, Supplier<T> work) {
        Objects.requireNonNull(layer, "layer");
        contextLayers.add(layer);
        try {
            return work.get();
        } finally {
            contextLayers.remove(contextLayers.size() - 1);
        }
    }

    /** True inside {@link #withLoopPost}, WordPress's {@code in_the_loop()}. */
    boolean inTheLoop() {
        return inTheLoop;
    }

    /**
     * Runs {@code work} as one loop item, WordPress's {@code the_post()}: {@code post} is the current post and
     * {@link #inTheLoop()} is true; both are restored afterwards, whatever happens.
     */
    <T> T withLoopPost(RenderPost post, Supplier<T> work) {
        Objects.requireNonNull(post, "post");
        Objects.requireNonNull(work, "work");
        boolean wasInTheLoop = inTheLoop;
        inTheLoop = true;
        try {
            return withPost(Optional.of(post), work);
        } finally {
            inTheLoop = wasInTheLoop;
        }
    }

    /** The state of the {@code the_content} chain in this request: the wpautop guard's flags. */
    ContentPass contentPass() {
        return contentPass;
    }
}
