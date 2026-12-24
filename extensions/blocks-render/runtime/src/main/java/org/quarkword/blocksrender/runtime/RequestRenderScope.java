package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.arc.Arc;
import io.quarkus.arc.ArcContainer;
import io.quarkus.arc.InstanceHandle;
import io.quarkus.security.ForbiddenException;
import io.quarkus.security.UnauthorizedException;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.identity.SecurityIdentity;
import jakarta.enterprise.context.RequestScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.Reception;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.function.Supplier;
import org.jboss.logging.Logger;
import org.quarkword.blocksrender.BlocksRenderConfig;
import org.quarkword.blocksrender.ContentMedia;
import org.quarkword.blocksrender.InteractivityData;
import org.quarkword.blocksrender.LoopItem;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.MainQueryView;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.StyleRegistry;
import org.quarkword.core.PostId;
import org.quarkword.core.QuarkWordClock;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteId;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpstyleengine.StyleStores;
import org.quarkword.posts.AttachmentAdded;
import org.quarkword.posts.AttachmentEdited;
import org.quarkword.posts.PostDeleted;
import org.quarkword.posts.PostMetaChanged;
import org.quarkword.posts.PostParentChanged;
import org.quarkword.posts.PostRestored;
import org.quarkword.posts.PostSaved;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.PostTrashed;
import org.quarkword.posts.Posts;
import org.quarkword.security.QuarkWordPrincipal;
import org.quarkword.security.SystemIdentity;

/**
 * The render scope of one request: the counters, stores, guards, caches and the post stack WordPress keeps in statics
 * and globals for one PHP process. Outside a request context, {@link ScopeAccess#run} creates one for the outermost
 * call. The site, the viewer, the clock and the posts come from the container's beans; a scope made outside the
 * container reads the system clock, knows no site and finds no post.
 */
@RequestScoped
public class RequestRenderScope implements RenderScope {

    private static final Logger LOG = Logger.getLogger(RequestRenderScope.class);

    private final StyleStores styleStores = new StyleStores();
    private final ScopeContentMedia contentMedia;
    private final Ids ids = new Ids();
    private final CollectedAssets assets;
    private final ContentPass contentPass = new ContentPass(true);
    private final Deque<Frame> posts = new ArrayDeque<>();
    private final Deque<LoopItem> loopItems = new ArrayDeque<>();
    private Optional<PostData> postData = Optional.empty();
    private final Map<Class<?>, Object> slots = new LinkedHashMap<>();
    private final boolean scriptDebug;
    private Optional<Block> blockToRender = Optional.empty();
    private int renderDepth;
    private boolean depthLimitWarned;
    private long blocksRendered;
    private long outputWritten;
    private boolean budgetWarned;
    private final List<ObjectNode> contextLayers = new ArrayList<>();
    private final Supplier<SiteId> site;
    private final Supplier<String> viewer;
    private final Supplier<Instant> clock;
    private final Function<PostId, Optional<PostSnapshot>> postReader;
    private final Function<Collection<PostId>, List<PostSnapshot>> postsReader;
    private final Supplier<Optional<MainQuery>> mainQueryReader;
    private Optional<MainQuery> mainQuery = Optional.empty();
    private final RenderContext siteOnly;
    private RenderContext outerContext;
    private boolean secureNoted;
    private boolean headerStarted;
    private boolean footerStarted;
    private boolean mainLoopStarted;
    private Optional<String> secureHost = Optional.empty();
    private final Deque<RenderContext> stepContexts = new ArrayDeque<>();
    private long uniqidLast = -1;

    /**
     * The last uniqid value any request of the application took, so no two requests take the same one, as PHP's
     * {@code uniqid} never repeats within its process. Shared on purpose: it holds no request's data.
     */
    private static final AtomicLong UNIQID_TAKEN = new AtomicLong(-1);

    private final Map<String, Set<String>> guards = new HashMap<>();
    private final Map<PostKey, Optional<PostSnapshot>> postCache = new HashMap<>();
    private Optional<String> excerptMore = Optional.empty();
    private final ScopeInteractivityData interactivity = new ScopeInteractivityData();

    /** A scope outside the container, with the configuration defaults and every style handle registered. */
    RequestRenderScope() {
        this(false);
    }

    @Inject
    RequestRenderScope(
            BlocksRenderConfig config,
            StyleRegistry styleRegistry,
            SiteContext siteContext,
            QuarkWordClock clock,
            Posts posts,
            CurrentIdentityAssociation identities,
            MainQueryView mainQueryView) {
        this(
                config.scriptDebug(),
                config.omitLoadingThreshold(),
                styleRegistry,
                siteContext::siteId,
                () -> viewerOf(identities.getIdentity()),
                clock::now,
                posts::find,
                posts::find,
                mainQueryView::mainQuery);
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
        this(
                scriptDebug,
                omitLoadingThreshold,
                styleRegistry,
                RequestRenderScope::containerSite,
                RequestRenderScope::containerViewer,
                Instant::now,
                RequestRenderScope::containerPost,
                RequestRenderScope::containerPosts,
                RequestRenderScope::containerMainQuery);
    }

    private RequestRenderScope(
            boolean scriptDebug,
            int omitLoadingThreshold,
            StyleRegistry styleRegistry,
            Supplier<SiteId> site,
            Supplier<String> viewer,
            Supplier<Instant> clock,
            Function<PostId, Optional<PostSnapshot>> postReader,
            Function<Collection<PostId>, List<PostSnapshot>> postsReader,
            Supplier<Optional<MainQuery>> mainQueryReader) {
        this.site = site;
        this.viewer = viewer;
        this.clock = clock;
        this.postReader = postReader;
        this.postsReader = postsReader;
        this.mainQueryReader = mainQueryReader;
        this.siteOnly = new SiteOnly(site);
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
        if (!posts.isEmpty()) {
            return posts.peek().post();
        }
        // the $post wp() leaves, before any render or loop sets one
        return mainQuery().flatMap(MainQuery::globalPost).map(PostSnapshot::renderPost);
    }

    @Override
    public Optional<MainQuery> mainQuery() {
        if (mainQuery.isEmpty()) {
            // kept once the view has one; asked again until then, as the front end fills it before it renders
            mainQuery = Objects.requireNonNull(mainQueryReader.get(), "main query");
        }
        return mainQuery;
    }

    @Override
    public <T> T withPost(Optional<RenderPost> post, Supplier<T> work) {
        Objects.requireNonNull(post, "post");
        Objects.requireNonNull(work, "work");
        posts.push(new Frame(post, Optional.empty()));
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

    /** Counts one block render of this request against its render budget. */
    void countBlock() {
        blocksRendered++;
    }

    /** Counts the characters a render started from inside a running render wrote against the render budget. */
    void countOutput(int characters) {
        outputWritten += characters;
    }

    /** How many block renders this request has run. */
    long blocksRendered() {
        return blocksRendered;
    }

    /** How many characters the renders started from inside a running render have written in this request. */
    long outputWritten() {
        return outputWritten;
    }

    /**
     * Whether this request has used {@code budget}: as many block renders as it allows, or as many re-entered
     * characters; true with the one warning of the request, and then the re-entered render asked for gives
     * {@code ""}.
     */
    boolean pastBudget(RenderBudget budget) {
        if (blocksRendered < budget.maxBlocks() && outputWritten < budget.maxOutput()) {
            return false;
        }
        if (!budgetWarned) {
            budgetWarned = true;
            LOG.warnf(
                    "QuarkWord: block rendering stopped at the request's render budget (%d of %d blocks, %d of %d"
                            + " characters): renders started from inside a render write nothing, and no block bindings"
                            + " source is called, from here on",
                    blocksRendered, budget.maxBlocks(), outputWritten, budget.maxOutput());
        }
        return true;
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

    @Override
    public boolean inTheLoop() {
        return loopItem().map(LoopItem::inTheLoop).orElse(false);
    }

    @Override
    public Optional<LoopItem> loopItem() {
        return Optional.ofNullable(loopItems.peek());
    }

    /**
     * Runs {@code work} as one loop item set up by {@code item}: {@code post} is the current post and the innermost
     * loop item is {@code item}, both restored afterwards, whatever happens; the post data becomes {@code post} with
     * {@code item}'s flags and is not restored, as WordPress's globals are not.
     */
    <T> T withLoopPost(RenderPost post, LoopItem item, Supplier<T> work) {
        Objects.requireNonNull(post, "post");
        Objects.requireNonNull(item, "item");
        Objects.requireNonNull(work, "work");
        postData = Optional.of(new PostData(post, item));
        if (item.movesMainQuery()) {
            mainLoopStarted = true;
        }
        posts.push(new Frame(Optional.of(post), Optional.of(item)));
        loopItems.push(item);
        try {
            return work.get();
        } finally {
            loopItems.pop();
            posts.pop();
        }
    }

    /**
     * {@code wp_reset_postdata()}: the post data becomes the post of the innermost item that moves the main query
     * (not a clone's), else the main query's first post, with the main query's flags; left as it is without either.
     */
    void resetPostData() {
        Optional<RenderPost> main = Optional.empty();
        for (Frame frame : posts) {
            if (frame.item().filter(LoopItem::movesMainQuery).isPresent()) {
                main = frame.post();
                break;
            }
        }
        if (main.isEmpty()) {
            main = mainQuery().flatMap(MainQuery::globalPost).map(PostSnapshot::renderPost);
        }
        main.ifPresent(post -> postData = Optional.of(new PostData(post, LoopItem.mainLoop())));
    }

    /** The global {@code setup_postdata(previous)}: the post data becomes {@code previous} with the main flags. */
    void setupPostData(RenderPost previous) {
        Objects.requireNonNull(previous, "previous");
        postData = Optional.of(new PostData(previous, LoopItem.mainLoop()));
    }

    /**
     * The post data {@code get_the_content()} without a post reads: the post and the item that last set it up; empty
     * until a loop item, a reset or a setup sets one (the current post with the main query's flags is meant then).
     */
    Optional<PostData> postData() {
        return postData;
    }

    @Override
    public Optional<RenderPost> postDataPost() {
        return postData.map(PostData::post);
    }

    /** One entry of the current-post stack: the post, and the loop item that pushed it (none for a plain post). */
    private record Frame(Optional<RenderPost> post, Optional<LoopItem> item) {}

    /** WordPress's post data globals: the post set up and the query that set it up. */
    record PostData(RenderPost post, LoopItem item) {}

    /** The state of the {@code the_content} chain in this request: the wpautop guard's flags. */
    ContentPass contentPass() {
        return contentPass;
    }

    @Override
    public RenderContext renderContext() {
        return outerContext != null ? outerContext : siteOnly;
    }

    /**
     * Notes a render context a render or a chain step of this request was given: the first one becomes the request's
     * outer render context (a context the shared chains derive from it for a loop item is never noted), and once one
     * says the request is secure, the rest of the request renders secure (with the host the last such context named).
     */
    @Override
    public void noteRenderContext(RenderContext ctx) {
        Objects.requireNonNull(ctx, "ctx");
        if (ctx instanceof DerivedRenderContext) {
            // a loop item's or a block content pass's context: its request part is the outer context's already
            return;
        }
        if (outerContext == null) {
            outerContext = ctx;
        }
        if (ctx.secure()) {
            secureNoted = true;
            if (ctx.requestHost().isPresent()) {
                secureHost = ctx.requestHost();
            }
        }
    }

    @Override
    public void startHeader() {
        headerStarted = true;
    }

    @Override
    public boolean headerStarted() {
        return headerStarted;
    }

    @Override
    public void startFooter() {
        footerStarted = true;
    }

    @Override
    public boolean footerStarted() {
        return footerStarted;
    }

    @Override
    public boolean mainLoopStarted() {
        return mainLoopStarted;
    }

    /** Whether a render context of this request said the request is secure. */
    boolean secureNoted() {
        return secureNoted;
    }

    /** The host the last secure render context of this request named. */
    Optional<String> secureHost() {
        return secureHost;
    }

    /**
     * Runs {@code work} as a chain step for {@code ctx} (noted as {@link #noteRenderContext} notes): {@code ctx} is the
     * running step's context until {@code work} ends, whatever happens; a nested step sets its own.
     */
    <T> T withStepContext(RenderContext ctx, Supplier<T> work) {
        Objects.requireNonNull(work, "work");
        noteRenderContext(ctx);
        stepContexts.push(ctx);
        try {
            return work.get();
        } finally {
            stepContexts.pop();
        }
    }

    /** The context of the innermost running chain step; empty outside one. */
    Optional<RenderContext> stepContext() {
        return Optional.ofNullable(stepContexts.peek());
    }

    @Override
    public String uniqid(String prefix) {
        Objects.requireNonNull(prefix, "prefix");
        long next;
        if (uniqidLast < 0) {
            Instant now = clock.get();
            next = Math.max(0, now.getEpochSecond() * 1_000_000L + now.getNano() / 1_000);
        } else {
            next = uniqidLast + 1;
        }
        // above every value taken before, in any request
        uniqidLast = UNIQID_TAKEN.updateAndGet(taken -> Math.max(next, taken + 1));
        StringBuilder id = new StringBuilder(prefix.length() + 13).append(prefix);
        hex(id, uniqidLast / 1_000_000L, 8);
        hex(id, uniqidLast % 1_000_000L, 5);
        return id.toString();
    }

    /** {@code value} in lower-case hexadecimal, padded with zeros to {@code width} digits, as PHP's {@code %0Nx}. */
    private static void hex(StringBuilder out, long value, int width) {
        String digits = Long.toHexString(value);
        for (int i = digits.length(); i < width; i++) {
            out.append('0');
        }
        out.append(digits);
    }

    @Override
    public <T> Optional<T> guarded(String kind, String key, Supplier<T> work) {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(work, "work");
        Set<String> marked = guards.computeIfAbsent(kind, k -> new HashSet<>());
        if (!marked.add(key)) {
            return Optional.empty();
        }
        try {
            return Optional.of(Objects.requireNonNull(work.get(), "the guarded work's result"));
        } finally {
            marked.remove(key);
        }
    }

    /** Whether a running render holds {@code key} for {@code kind}. */
    boolean marked(String kind, String key) {
        Set<String> marked = guards.get(kind);
        return marked != null && marked.contains(key);
    }

    @Override
    public Optional<PostSnapshot> post(PostId id) {
        Objects.requireNonNull(id, "id");
        PostKey key = new PostKey(site.get().value(), viewer.get(), id.value());
        Optional<PostSnapshot> held = postCache.get(key);
        if (held == null) {
            try {
                held = Objects.requireNonNull(postReader.apply(id), "post");
            } catch (UnauthorizedException | ForbiddenException refused) {
                // the viewer may not read it: as absent for this viewer
                held = Optional.empty();
            }
            postCache.put(key, held);
        }
        return held;
    }

    @Override
    public void primePosts(Collection<PostId> ids) {
        Objects.requireNonNull(ids, "ids");
        long siteId = site.get().value();
        String who = viewer.get();
        Set<PostId> missing = new LinkedHashSet<>();
        for (PostId id : ids) {
            if (!postCache.containsKey(
                    new PostKey(siteId, who, Objects.requireNonNull(id, "id").value()))) {
                missing.add(id);
            }
        }
        if (missing.isEmpty()) {
            return;
        }
        Map<Long, PostSnapshot> found = new HashMap<>();
        for (PostSnapshot post : Objects.requireNonNull(postsReader.apply(List.copyOf(missing)), "posts")) {
            found.put(post.id().value(), post);
        }
        for (PostId id : missing) {
            // what post(id) would hold: the post, or absent when it is missing or the viewer may not read it
            postCache.put(new PostKey(siteId, who, id.value()), Optional.ofNullable(found.get(id.value())));
        }
    }

    /**
     * Forgets every cached read of the post {@code id}, for every viewer, and the request's read of it as an
     * attachment: the next read goes to the database.
     */
    void forgetPost(long id) {
        postCache.keySet().removeIf(key -> key.id() == id);
        Object attachments = slots.get(AttachmentMemo.class);
        if (attachments != null) {
            ((AttachmentMemo) attachments).forget(id);
        }
    }

    void postSaved(@Observes(notifyObserver = Reception.IF_EXISTS) PostSaved event) {
        forgetPost(event.post().id().value());
    }

    void postDeleted(@Observes(notifyObserver = Reception.IF_EXISTS) PostDeleted event) {
        forgetPost(event.id().value());
    }

    void postTrashed(@Observes(notifyObserver = Reception.IF_EXISTS) PostTrashed event) {
        forgetPost(event.post().id().value());
    }

    void postRestored(@Observes(notifyObserver = Reception.IF_EXISTS) PostRestored event) {
        forgetPost(event.post().id().value());
    }

    void parentChanged(@Observes(notifyObserver = Reception.IF_EXISTS) PostParentChanged event) {
        forgetPost(event.id().value());
    }

    void metaChanged(@Observes(notifyObserver = Reception.IF_EXISTS) PostMetaChanged event) {
        forgetPost(event.post().value());
    }

    void attachmentAdded(@Observes(notifyObserver = Reception.IF_EXISTS) AttachmentAdded event) {
        forgetPost(event.post().id().value());
    }

    void attachmentEdited(@Observes(notifyObserver = Reception.IF_EXISTS) AttachmentEdited event) {
        forgetPost(event.after().id().value());
    }

    /** The {@code excerpt_more} the running {@code get_the_excerpt} call overrides, if any. */
    Optional<String> excerptMore() {
        return excerptMore;
    }

    /** Runs {@code work} with {@code more} as the {@code excerpt_more} override, restored afterwards. */
    <T> T withExcerptMore(Optional<String> more, Supplier<T> work) {
        Objects.requireNonNull(more, "more");
        Optional<String> previous = excerptMore;
        excerptMore = more;
        try {
            return work.get();
        } finally {
            excerptMore = previous;
        }
    }

    /** A cached post read: the site, the viewer the read was made for, and the post. */
    private record PostKey(long site, String viewer, long id) {}

    /** The cache key of an identity: the system, a QuarkWord user, another principal, or nobody. */
    static String viewerOf(SecurityIdentity identity) {
        if (identity == null || identity.isAnonymous()) {
            return "anonymous";
        }
        if (SystemIdentity.isSystem(identity)) {
            return "system";
        }
        return QuarkWordPrincipal.of(identity)
                .map(principal -> "user:" + principal.user().value())
                .orElseGet(() -> "principal:" + identity.getPrincipal().getName());
    }

    @Override
    public InteractivityData interactivity() {
        return interactivity;
    }

    /** The current site from the container, for a scope made outside it (a standalone render scope). */
    private static SiteId containerSite() {
        ArcContainer container = Arc.container();
        if (container == null) {
            throw new IllegalStateException("no site: the render scope runs outside the container");
        }
        return container.instance(SiteContext.class).get().siteId();
    }

    /** The viewer as the container's identity association gives it; nobody outside the container. */
    private static String containerViewer() {
        ArcContainer container = Arc.container();
        if (container == null) {
            return "anonymous";
        }
        InstanceHandle<CurrentIdentityAssociation> handle = container.instance(CurrentIdentityAssociation.class);
        return handle.isAvailable() ? viewerOf(handle.get().getIdentity()) : "anonymous";
    }

    /** The post as the container's posts module gives it; none outside the container. */
    private static Optional<PostSnapshot> containerPost(PostId id) {
        ArcContainer container = Arc.container();
        if (container == null) {
            return Optional.empty();
        }
        InstanceHandle<Posts> handle = container.instance(Posts.class);
        return handle.isAvailable() ? handle.get().find(id) : Optional.empty();
    }

    /** The posts as the container's posts module gives them; none outside the container. */
    private static List<PostSnapshot> containerPosts(Collection<PostId> ids) {
        ArcContainer container = Arc.container();
        if (container == null) {
            return List.of();
        }
        InstanceHandle<Posts> handle = container.instance(Posts.class);
        return handle.isAvailable() ? handle.get().find(ids) : List.of();
    }

    /**
     * The main query as the container's view gives it; none outside the container or outside an active request
     * context (a request-scoped view cannot answer there).
     */
    private static Optional<MainQuery> containerMainQuery() {
        ArcContainer container = Arc.container();
        if (container == null || !container.requestContext().isActive()) {
            return Optional.empty();
        }
        InstanceHandle<MainQueryView> handle = container.instance(MainQueryView.class);
        return handle.isAvailable() ? handle.get().mainQuery() : Optional.empty();
    }

    /** The render context before any render: the request's site, nothing else known. */
    private record SiteOnly(Supplier<SiteId> current) implements RenderContext {
        @Override
        public SiteId site() {
            return current.get();
        }
    }
}
