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
import java.util.function.Supplier;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocks.BlockTypeRegistry;
import org.quarkword.blocksrender.BlockContextFilter;
import org.quarkword.blocksrender.BlockDataFilter;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.blocksrender.BlockPreRender;
import org.quarkword.blocksrender.BlocksRenderConfig;
import org.quarkword.blocksrender.ForBlock;
import org.quarkword.core.Filters;
import org.quarkword.core.RenderContext;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.ParseOptions;
import org.quarkword.lib.wpblocks.WpBlocks;

/**
 * WordPress's block render pipeline: {@code do_blocks} parses the content and renders each top-level block (free
 * text between blocks included) through {@code render_block}, which runs the pre-render, data and context filters,
 * builds the block instance with its context, renders the inner blocks and the renderer, enqueues the type's assets
 * and runs the output filters. A parsed tree first loses the {@code 0} chunks WordPress's parser drops. Everything happens in the current render scope ({@link ScopeAccess}); outside a
 * request each top-level call gets a fresh one.
 */
@ApplicationScoped
public class Pipeline {

    /** The free-text key of the named output filters. */
    static final String FREE_TEXT = "";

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

    @Inject
    public Pipeline(
            BlockTypeRegistry registry,
            @All List<InstanceHandle<BlockPreRender>> preRender,
            @All List<InstanceHandle<BlockDataFilter>> data,
            @All List<InstanceHandle<BlockContextFilter>> context,
            @All List<InstanceHandle<BlockOutputFilter>> output,
            BlocksRenderConfig config) {
        this(BlockTypes.of(registry), fromBeans(preRender, data, context, output), parseOptions(config.maxDepth()));
    }

    /** The pipeline with the parser's own nesting cap, 1,024 levels. */
    Pipeline(BlockTypes types, FilterSet filters) {
        this(types, filters, ParseOptions.DEFAULTS);
    }

    Pipeline(BlockTypes types, FilterSet filters, ParseOptions parseOptions) {
        this.types = Objects.requireNonNull(types, "types");
        this.filters = Objects.requireNonNull(filters, "filters");
        this.parseOptions = Objects.requireNonNull(parseOptions, "parseOptions");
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
     * post stands.
     */
    public String doBlocks(String content, RenderContext ctx) {
        Objects.requireNonNull(content, "content");
        Objects.requireNonNull(ctx, "ctx");
        return ScopeAccess.run(() -> {
            RequestRenderScope scope = ScopeAccess.currentImpl();
            Supplier<String> work = () -> {
                StringBuilder out = new StringBuilder(content.length());
                for (Block block : ZeroChunks.normalise(WpBlocks.parse(content, parseOptions))) {
                    out.append(renderTopLevel(block, scope));
                }
                return out.toString();
            };
            return ctx.post().isPresent() ? scope.withPost(ctx.post(), work) : work.get();
        });
    }

    /** WordPress's {@code render_block} of one parsed block, top level, for the scope's current post. */
    public String renderBlock(Block parsed) {
        Objects.requireNonNull(parsed, "parsed");
        return ScopeAccess.run(() -> renderTopLevel(ZeroChunks.normalise(parsed, false), ScopeAccess.currentImpl()));
    }

    RequestRenderScope scope() {
        return ScopeAccess.currentImpl();
    }

    private String renderTopLevel(Block parsed, RequestRenderScope scope) {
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
        return new RenderedBlock(block, filtered, types, this).render(true);
    }

    /** One inner block of {@code parent}, in place of a {@code null} chunk of its inner content. */
    String renderInner(RenderedBlock parent, RenderedBlock inner) {
        RequestRenderScope scope = scope();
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
        return inner.render(true);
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

    private ObjectNode filterContext(
            ObjectNode context, Block parsed, Optional<BlockInstance> parent, RequestRenderScope scope) {
        return Filters.apply(
                filters.context(), context, (filter, current) -> filter.filter(current, parsed, parent, scope));
    }

    /** {@code render_block}, then {@code render_block_{name}}. */
    String filterOutput(String content, Block parsed, RenderedBlock block) {
        RequestRenderScope scope = scope();
        String filtered = Filters.apply(
                filters.output(), content, (filter, current) -> filter.filter(current, parsed, block, scope));
        List<BlockOutputFilter> named = filters.named().get(parsed.name() == null ? FREE_TEXT : parsed.name());
        if (named == null) {
            return filtered;
        }
        return Filters.apply(named, filtered, (filter, current) -> filter.filter(current, parsed, block, scope));
    }
}
