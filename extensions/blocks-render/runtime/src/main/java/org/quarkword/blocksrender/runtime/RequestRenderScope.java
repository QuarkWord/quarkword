package org.quarkword.blocksrender.runtime;

import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import org.quarkword.blocksrender.AssetCollector;
import org.quarkword.blocksrender.BlocksRenderConfig;
import org.quarkword.blocksrender.ContentMedia;
import org.quarkword.blocksrender.RenderScope;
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
    private final ContentMedia contentMedia = new ContentMedia() {};
    private final AssetCollector assets = new AssetCollector() {};
    private final Deque<Optional<RenderPost>> posts = new ArrayDeque<>();
    private final Map<String, Long> prefixedCounters = new HashMap<>();
    private final boolean scriptDebug;
    private long sharedCounter;
    private int galleryInstances;
    private Optional<Block> blockToRender = Optional.empty();

    /** A scope outside the container, with the configuration defaults. */
    RequestRenderScope() {
        this(false);
    }

    @Inject
    RequestRenderScope(BlocksRenderConfig config) {
        this(config.scriptDebug());
    }

    RequestRenderScope(boolean scriptDebug) {
        this.scriptDebug = scriptDebug;
    }

    @Override
    public String uniqueId(String prefix) {
        Objects.requireNonNull(prefix, "prefix");
        sharedCounter++;
        return prefix + sharedCounter;
    }

    @Override
    public String uniquePrefixedId(String prefix) {
        Objects.requireNonNull(prefix, "prefix");
        long next = prefixedCounters.merge(prefix, 1L, Long::sum);
        return prefix + next;
    }

    @Override
    public int nextGalleryInstance() {
        galleryInstances++;
        return galleryInstances;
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
    public AssetCollector assets() {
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
}
