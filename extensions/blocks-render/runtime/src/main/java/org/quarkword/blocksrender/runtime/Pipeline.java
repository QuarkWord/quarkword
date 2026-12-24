package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.arc.All;
import io.quarkus.arc.InstanceHandle;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.lang.annotation.Annotation;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import org.jboss.logging.Logger;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocks.BlockTypeRegistry;
import org.quarkword.blocksrender.BlockContextFilter;
import org.quarkword.blocksrender.BlockDataFilter;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.blocksrender.BlockPreRender;
import org.quarkword.blocksrender.BlocksRenderConfig;
import org.quarkword.blocksrender.ForBlock;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.blocksrender.supports.RegisteredBlockStyles;
import org.quarkword.core.Filters;
import org.quarkword.core.RenderContext;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.BlockParseException;
import org.quarkword.lib.wpblocks.ParseOptions;
import org.quarkword.lib.wpblocks.WpBlocks;

/**
 * WordPress's block render pipeline: {@code do_blocks} parses the content and renders each top-level block (free
 * text between blocks included) through {@code render_block}, which runs the pre-render, data and context filters,
 * builds the block instance with its context, processes its bindings ({@link BlockBindings}), renders the inner
 * blocks and the renderer, enqueues the type's assets
 * and runs the output filters. A parsed tree first loses the {@code 0} chunks WordPress's parser drops. Everything
 * happens in the current render scope ({@link ScopeAccess}); outside a request each top-level call gets a fresh one.
 */
@ApplicationScoped
public class Pipeline {

    private static final Logger LOG = Logger.getLogger(Pipeline.class);

    /** The free-text key of the named output filters. */
    static final String FREE_TEXT = "";

    /**
     * The levels a render started from inside a running render takes, its block's own level included: sixteen
     * re-entries at the default depth of 512. A renderer that re-enters the pipeline puts its own frames, the API's,
     * the content chain's and its data reads on the stack, many times what one more nested block needs, and a cold
     * (interpreted) frame is several times a compiled one; real content re-enters six to eight times (template,
     * template part, query, post template, post content, synced pattern, a nested loop).
     */
    static final int REENTRY_LEVELS = 32;

    /** The filter beans in running order. */
    record FilterSet(
            List<BlockPreRender> preRender,
            List<BlockDataFilter> data,
            List<BlockContextFilter> context,
            List<BlockOutputFilter> output,
            Map<String, List<BlockOutputFilter>> named) {

        FilterSet {
            preRender = List.copyOf(preRender);
            data = List.copyOf(data);
            context = List.copyOf(context);
            output = List.copyOf(output);
            Map<String, List<BlockOutputFilter>> copy = new LinkedHashMap<>();
            named.forEach((name, filters) -> copy.put(name, List.copyOf(filters)));
            named = Map.copyOf(copy);
        }

        static FilterSet none() {
            return new FilterSet(List.of(), List.of(), List.of(), List.of(), Map.of());
        }
    }

    private final BlockTypes types;
    private final FilterSet filters;
    private final ParseOptions parseOptions;
    private final RenderBudget budget;
    private final BlockBindings bindings;
    private final RegisteredBlockStyles registeredStyles;
    private BooleanSupplier blockStyles = () -> false;

    @Inject
    public Pipeline(
            BlockTypeRegistry registry,
            @All List<InstanceHandle<BlockPreRender>> preRender,
            @All List<InstanceHandle<BlockDataFilter>> data,
            @All List<InstanceHandle<BlockContextFilter>> context,
            @All List<InstanceHandle<BlockOutputFilter>> output,
            BlocksRenderConfig config,
            BindingSources bindingSources,
            ThemeSupports theme,
            RegisteredBlockStyles registeredStyles) {
        this(
                BlockTypes.of(registry),
                fromBeans(preRender, data, context, output),
                parseOptions(config.maxDepth()),
                RenderBudget.of(config.maxBlocks(), config.maxOutput()),
                bindingSources,
                registeredStyles);
        this.blockStyles = () -> theme.blockTheme() && theme.has(BLOCK_STYLES);
    }

    /** The theme support that queues a core block's {@code -theme} stylesheet with its style. */
    static final String BLOCK_STYLES = "wp-block-styles";

    /** The pipeline with the parser's own nesting cap, 1,024 levels, and the default render budget. */
    Pipeline(BlockTypes types, FilterSet filters) {
        this(types, filters, ParseOptions.DEFAULTS);
    }

    /** The pipeline with the default render budget. */
    Pipeline(BlockTypes types, FilterSet filters, ParseOptions parseOptions) {
        this(types, filters, parseOptions, RenderBudget.DEFAULTS);
    }

    /** The pipeline with no block bindings source. */
    Pipeline(BlockTypes types, FilterSet filters, ParseOptions parseOptions, RenderBudget budget) {
        this(types, filters, parseOptions, budget, BindingSources.none());
    }

    /** The pipeline with no block style registering inline CSS. */
    Pipeline(
            BlockTypes types,
            FilterSet filters,
            ParseOptions parseOptions,
            RenderBudget budget,
            BindingSources bindingSources) {
        this(types, filters, parseOptions, budget, bindingSources, (block, style) -> false);
    }

    Pipeline(
            BlockTypes types,
            FilterSet filters,
            ParseOptions parseOptions,
            RenderBudget budget,
            BindingSources bindingSources,
            RegisteredBlockStyles registeredStyles) {
        this.registeredStyles = Objects.requireNonNull(registeredStyles, "registeredStyles");
        this.types = Objects.requireNonNull(types, "types");
        this.filters = Objects.requireNonNull(filters, "filters");
        this.parseOptions = Objects.requireNonNull(parseOptions, "parseOptions");
        this.budget = Objects.requireNonNull(budget, "budget");
        this.bindings = new BlockBindings(Objects.requireNonNull(bindingSources, "bindingSources"), budget);
    }

    /**
     * The parser's limits with the configured nesting depth.
     *
     * @throws IllegalArgumentException when the depth is outside 1 to 1,024
     */
    static ParseOptions parseOptions(int maxDepth) {
        if (maxDepth < 1 || maxDepth > ParseOptions.MAX_DEPTH_LIMIT) {
            throw new IllegalArgumentException("quarkword.blocks-render.max-depth must be between 1 and "
                    + ParseOptions.MAX_DEPTH_LIMIT + ", not " + maxDepth);
        }
        return ParseOptions.DEFAULTS.withMaxDepth(maxDepth);
    }

    /** The parser's limits for the content this pipeline parses. */
    ParseOptions parseOptions() {
        return parseOptions;
    }

    /**
     * The request-wide render depth: how many levels the block renders running nested in one another in one request
     * may take, whoever starts them (the pipeline, a renderer through {@code BlockInstance.render} or the render API,
     * a renderer's own {@code doBlocks}). Each block render takes one level and a re-entry {@link #REENTRY_LEVELS}. It
     * is the parser's nesting cap, so content the parser accepts at the top level renders in full.
     */
    int maxDepth() {
        return parseOptions.maxDepth();
    }

    /**
     * Whether a rendered core block also queues its {@code wp-block-{name}-theme} stylesheet after its style handles:
     * the active theme is a block theme declaring {@code wp-block-styles}, as WordPress queues those stylesheets only
     * there (a classic theme's pages, Qute pages and block canvases alike, queue none).
     */
    boolean blockStyles() {
        return blockStyles.getAsBoolean();
    }

    /**
     * The inline CSS of the styles registered for the block type {@code name}
     * ({@link RegisteredBlockStyles#inlineStyles}); empty when the registry fails, which is logged.
     */
    List<String> registeredInlineStyles(String name) {
        List<String> css;
        try {
            css = registeredStyles.inlineStyles(name);
        } catch (RuntimeException e) {
            LOG.debugf(e, "the registered block styles of %s could not be read", name);
            return List.of();
        }
        return css == null ? List.of() : css;
    }

    /** The block bindings processor over the registered sources. */
    BlockBindings bindings() {
        return bindings;
    }

    /** The request's render budget: the block renders and the re-entered characters one request may take. */
    RenderBudget budget() {
        return budget;
    }

    /**
     * Runs a render that may have been started from inside a running render: at the top of the request as it is;
     * otherwise with {@link #REENTRY_LEVELS} levels taken for its duration (the block render itself takes the last
     * one), or {@code ""} without running it when they would go past the limit, or when the request has used its
     * render budget ({@link RenderBudget}); the characters it writes count against that budget.
     */
    String reentered(RequestRenderScope scope, Supplier<String> work) {
        if (scope.renderDepth() == 0) {
            return work.get();
        }
        if (scope.atDepthLimit(maxDepth(), REENTRY_LEVELS)) {
            return "";
        }
        if (scope.pastBudget(budget)) {
            return "";
        }
        int reserved = REENTRY_LEVELS - 1;
        scope.takeLevels(reserved);
        String out;
        try {
            out = work.get();
        } finally {
            scope.releaseLevels(reserved);
        }
        scope.countOutput(out.length());
        return out;
    }

    /**
     * The filter beans by priority; an output filter with {@link ForBlock} goes to the names it lists, once per name.
     *
     * @throws IllegalStateException for an output filter with {@code @ForBlock({})}, which would never run
     */
    static FilterSet fromBeans(
            List<InstanceHandle<BlockPreRender>> preRender,
            List<InstanceHandle<BlockDataFilter>> data,
            List<InstanceHandle<BlockContextFilter>> context,
            List<InstanceHandle<BlockOutputFilter>> output) {
        List<InstanceHandle<BlockOutputFilter>> plain = new ArrayList<>();
        Map<String, List<InstanceHandle<BlockOutputFilter>>> byName = new LinkedHashMap<>();
        for (InstanceHandle<BlockOutputFilter> handle : output) {
            ForBlock forBlock = null;
            for (Annotation qualifier : handle.getBean().getQualifiers()) {
                if (qualifier instanceof ForBlock f) {
                    forBlock = f;
                }
            }
            if (forBlock == null) {
                plain.add(handle);
            } else {
                for (String name : forBlockNames(
                        forBlock.value(), handle.getBean().getBeanClass().getName())) {
                    byName.computeIfAbsent(name, k -> new ArrayList<>()).add(handle);
                }
            }
        }
        Map<String, List<BlockOutputFilter>> named = new LinkedHashMap<>();
        byName.forEach((name, handles) -> named.put(name, Filters.ordered(handles)));
        return new FilterSet(
                Filters.ordered(preRender),
                Filters.ordered(data),
                Filters.ordered(context),
                Filters.ordered(plain),
                named);
    }

    /**
     * The block names an output filter bean's {@link ForBlock} lists, each once.
     *
     * @throws IllegalStateException for an empty list, which would make the bean never run
     */
    static Set<String> forBlockNames(String[] listed, String beanClass) {
        if (listed.length == 0) {
            throw new IllegalStateException("the block output filter " + beanClass
                    + " has @ForBlock({}) and would never run: list the block names it is for, \"\" for the free"
                    + " text between blocks, or drop the qualifier to run for every block");
        }
        return new LinkedHashSet<>(Arrays.asList(listed));
    }

    /**
     * WordPress's {@code do_blocks}: the content's top-level blocks rendered and joined, nothing trimmed and nothing
     * added. When {@code ctx} names a post, it is the current post for the duration; otherwise the scope's current
     * post stands. A call outside any render and any loop item that names a post sets the post data up for it first
     * ({@code setup_postdata}, with the main query's flags), as WordPress does for each post it renders on its own
     * (a REST answer's post, the main loop's post), so a loop in one post's content never leaves its post data to the
     * next post. The scope notes {@code ctx} (the first render context of a request is its outer one). Called from
     * inside a render (a renderer's own {@code do_blocks}), it re-enters the pipeline ({@link #reentered}): the content
     * is parsed with what is left of the request's render depth as its nesting cap (at least one level), its blocks
     * render on top of the running ones, and content the parser refuses there renders as {@code ""}, as any render past
     * the depth limit does.
     *
     * @throws BlockParseException when the parser refuses the content at the top of the request
     */
    public String doBlocks(String content, RenderContext ctx) {
        Objects.requireNonNull(content, "content");
        Objects.requireNonNull(ctx, "ctx");
        return ScopeAccess.run(() -> {
            RequestRenderScope scope = ScopeAccess.currentImpl();
            scope.noteRenderContext(ctx);
            if (scope.renderDepth() == 0
                    && ctx.post().isPresent()
                    && scope.loopItem().isEmpty()) {
                // setup_postdata(post), as WordPress's REST controller and the_post() do before a post's content
                scope.setupPostData(ctx.post().get());
            }
            Supplier<String> work = () -> {
                List<Block> blocks = parseBlocks(content, scope);
                StringBuilder out = new StringBuilder(content.length());
                for (Block block : blocks) {
                    out.append(renderTopLevel(block, scope));
                }
                return out.toString();
            };
            return reentered(scope, () -> ctx.post().isPresent() ? scope.withPost(ctx.post(), work) : work.get());
        });
    }

    /**
     * WordPress's {@code do_blocks(content)} as a renderer calls it: the content's top-level blocks rendered and joined
     * for the scope's current post, with no render context noted, no post set up and no current post changed. It
     * re-enters the pipeline ({@link #reentered}) when called from inside a render. Content the parser refuses
     * renders as {@code ""} wherever it is called, with a warning.
     */
    String doBlocksForRenderer(String content) {
        Objects.requireNonNull(content, "content");
        return ScopeAccess.run(() -> {
            RequestRenderScope scope = ScopeAccess.currentImpl();
            return reentered(scope, () -> {
                List<Block> blocks;
                try {
                    blocks = parseBlocks(content, scope);
                } catch (BlockParseException refused) {
                    // only at the top of the request: inside a render parseBlocks gives no blocks instead
                    LOG.warnf("the block parser stopped in do_blocks (%s); it renders nothing", refused.getMessage());
                    return "";
                }
                StringBuilder out = new StringBuilder(content.length());
                for (Block block : blocks) {
                    out.append(renderTopLevel(block, scope));
                }
                return out.toString();
            });
        });
    }

    /**
     * WordPress's {@code parse_blocks} as this pipeline parses: the parser's limits with the render depth left as the
     * nesting cap (at least one level), then the {@code 0} chunks WordPress's parser drops dropped. Inside a render a
     * refusal gives no blocks, with the depth warning; at the top of the request it throws.
     *
     * @throws BlockParseException when the parser refuses the content at the top of the request
     */
    List<Block> parseBlocks(String content, RequestRenderScope scope) {
        int depth = scope.renderDepth();
        if (depth == 0) {
            return ZeroChunks.normalise(WpBlocks.parse(content, parseOptions));
        }
        try {
            return ZeroChunks.normalise(
                    WpBlocks.parse(content, parseOptions.withMaxDepth(Math.max(1, maxDepth() - depth))));
        } catch (BlockParseException refused) {
            scope.warnDepthLimit(maxDepth());
            return List.of();
        }
    }

    /** WordPress's {@code render_block} of one parsed block, top level, for the scope's current post. */
    public String renderBlock(Block parsed) {
        Objects.requireNonNull(parsed, "parsed");
        return ScopeAccess.run(() -> {
            RequestRenderScope scope = ScopeAccess.currentImpl();
            return reentered(scope, () -> renderTopLevel(ZeroChunks.normalise(parsed, false), scope));
        });
    }

    /**
     * WordPress's {@code new WP_Block(parsed, availableContext)}: an instance of {@code parsed} as given, with exactly
     * that available context (copied), whose render runs no block filter for the block itself.
     */
    RenderedBlock instance(Block parsed, ObjectNode availableContext) {
        Objects.requireNonNull(parsed, "parsed");
        Objects.requireNonNull(availableContext, "availableContext");
        return new RenderedBlock(parsed, availableContext.deepCopy(), types, this);
    }

    /**
     * One top-level block: the block takes its level before its filters run and keeps it until its render is done, so
     * a filter that renders blocks itself re-enters the pipeline.
     */
    private String renderTopLevel(Block parsed, RequestRenderScope scope) {
        if (scope.atDepthLimit(maxDepth(), 1)) {
            return "";
        }
        scope.countBlock();
        scope.takeLevels(1);
        try {
            return renderTopLevelAtItsLevel(parsed, scope);
        } finally {
            scope.releaseLevels(1);
        }
    }

    private String renderTopLevelAtItsLevel(Block parsed, RequestRenderScope scope) {
        Optional<String> pre = preRender(parsed, Optional.empty(), scope);
        if (pre.isPresent()) {
            return pre.get();
        }
        Block block = filterData(parsed, parsed, Optional.empty(), scope);
        ObjectNode context = JsonNodeFactory.instance.objectNode();
        scope.currentPost().ifPresent(post -> {
            context.put("postId", post.id().value());
            context.put("postType", post.type());
        });
        ObjectNode filtered = filterContext(context, block, Optional.empty(), scope);
        return new RenderedBlock(block, filtered, types, this).renderAtItsLevel(scope, true);
    }

    /**
     * One inner block of {@code parent}, in place of a {@code null} chunk of its inner content; at the request's
     * render depth limit {@code ""} before any filter runs. The block holds its level across its filters and its
     * render.
     */
    String renderInner(RenderedBlock parent, RenderedBlock inner, RequestRenderScope scope) {
        if (scope.atDepthLimit(maxDepth(), 1)) {
            return "";
        }
        scope.countBlock();
        scope.takeLevels(1);
        try {
            return renderInnerAtItsLevel(parent, inner, scope);
        } finally {
            scope.releaseLevels(1);
        }
    }

    private String renderInnerAtItsLevel(RenderedBlock parent, RenderedBlock inner, RequestRenderScope scope) {
        Optional<BlockInstance> parentInstance = Optional.of(parent);
        Optional<String> pre = preRender(inner.parsedBlock(), parentInstance, scope);
        if (pre.isPresent()) {
            return pre.get();
        }
        Block source = inner.parsedBlock();
        ObjectNode sourceContext = inner.contextForFilters();
        Block block = filterData(source, source, parentInstance, scope);
        inner.parsedBlock(block);
        ObjectNode context = filterContext(inner.contextForFilters(), block, parentInstance, scope);
        inner.context(context);
        if (!context.equals(sourceContext)) {
            inner.refreshContextDependents();
        } else if (!block.equals(source)) {
            inner.refreshParsedBlockDependents();
        }
        return inner.renderAtItsLevel(scope, true);
    }

    /** {@code pre_render_block}: every bean sees the answer so far; the last answer, when present, is the output. */
    private Optional<String> preRender(Block parsed, Optional<BlockInstance> parent, RequestRenderScope scope) {
        return Filters.apply(
                filters.preRender(),
                Optional.<String>empty(),
                (filter, current) -> filter.preRender(current, parsed, parent, scope));
    }

    private Block filterData(Block parsed, Block source, Optional<BlockInstance> parent, RequestRenderScope scope) {
        return Filters.apply(
                filters.data(), parsed, (filter, current) -> filter.filter(current, source, parent, scope));
    }

    /**
     * {@code render_block_context}: first the context layers of the running inner renders (post-template's
     * {@code postId} and {@code postType} per item, WordPress's filter at priority 1, the innermost last), then the
     * context filter beans.
     */
    private ObjectNode filterContext(
            ObjectNode context, Block parsed, Optional<BlockInstance> parent, RequestRenderScope scope) {
        List<ObjectNode> layers = scope.contextLayers();
        for (int i = 0; i < layers.size(); i++) {
            context.setAll(layers.get(i));
        }
        return Filters.apply(
                filters.context(), context, (filter, current) -> filter.filter(current, parsed, parent, scope));
    }

    /** {@code render_block}, then {@code render_block_{name}}. */
    String filterOutput(String content, Block parsed, RenderedBlock block, RequestRenderScope scope) {
        String filtered = Filters.apply(
                filters.output(), content, (filter, current) -> filter.filter(current, parsed, block, scope));
        List<BlockOutputFilter> named = filters.named().get(parsed.name() == null ? FREE_TEXT : parsed.name());
        if (named == null) {
            return filtered;
        }
        return Filters.apply(named, filtered, (filter, current) -> filter.filter(current, parsed, block, scope));
    }
}
