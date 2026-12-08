package org.quarkword.blocksrender.runtime;

import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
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

    private final StyleStores styleStores = new StyleStores();
    private final ScopeContentMedia contentMedia;
    private final Ids ids = new Ids();
    private final CollectedAssets assets;
    private final ContentPass contentPass = new ContentPass(true);
    private final Deque<Optional<RenderPost>> posts = new ArrayDeque<>();
    private final Map<Class<?>, Object> slots = new LinkedHashMap<>();
    private final boolean scriptDebug;
    private Optional<Block> blockToRender = Optional.empty();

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

    /** The state of the {@code the_content} chain in this request: the wpautop guard's flags. */
    ContentPass contentPass() {
        return contentPass;
    }
}
