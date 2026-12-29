package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocksrender.AssetCollector;
import org.quarkword.blocksrender.BlockAssetHandles;
import org.quarkword.blocksrender.BlockAttributes;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpformatting.Formatting;

/**
 * One block while the pipeline renders it, WordPress's {@code WP_Block}. The pipeline changes its parsed block and
 * context through the data and context filters and refreshes what depends on them; the attributes are prepared once,
 * the first time they are read, and kept. Each render first processes the block's bindings ({@link BlockBindings}):
 * their values are merged over the prepared attributes ({@link #renderAttributes()}), which the renderer, the output
 * filters and {@link #attributes()} see from then on, while the children's context keeps the prepared values. Once the
 * inner blocks have rendered, the values are written into the block's markup ({@link BoundHtml}), which the renderer
 * then receives.
 *
 * <p>The context maps are the block's own, but the values in them are shared: a provided attribute's node is the same
 * object in the provider's prepared attributes, in every consumer's context and in every child's available context,
 * as PHP's copy-on-write arrays share it in WordPress. Nothing here changes a value in place after it is built, and
 * the public hand-outs ({@link #attributes()}, {@link #context()}, {@link #availableContext()}) are deep copies, so
 * a renderer cannot change them either; the pipeline's hand-out to the context filters is a map of its own over the
 * shared values ({@link #contextForFilters()}).
 */
final class RenderedBlock implements BlockInstance {

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    /** The namespace of WordPress's own blocks. */
    private static final String CORE_PREFIX = "core/";

    private final Pipeline pipeline;
    private final BlockTypes types;
    private final String name;
    private final BlockType type;
    private Block parsed;
    private ObjectNode availableContext;
    private ObjectNode context = NODES.objectNode();
    private ObjectNode attributes;

    /** The prepared attributes with the bound values merged in, once a render computed any; null until then. */
    private ObjectNode bound;

    /** The parsed block {@link #attributes} were prepared from (a later data filter may replace the parsed block). */
    private Block preparedFrom;

    private String innerHtml = "";
    private List<String> innerContent = List.of();
    private ObjectNode childContext;
    private List<RenderedBlock> children = List.of();
    private boolean childrenStale;

    RenderedBlock(Block parsed, ObjectNode availableContext, BlockTypes types, Pipeline pipeline) {
        this.pipeline = Objects.requireNonNull(pipeline, "pipeline");
        this.types = Objects.requireNonNull(types, "types");
        this.parsed = Objects.requireNonNull(parsed, "parsed");
        this.name = parsed.name();
        this.type = name == null ? null : types.find(name).orElse(null);
        this.availableContext = Objects.requireNonNull(availableContext, "availableContext");
        refreshContextDependents();
    }

    /** Merges the context into the available context, picks the keys the type uses, then refreshes the rest. */
    void refreshContextDependents() {
        ObjectNode merged = shallowCopy(availableContext);
        merged.setAll(context);
        availableContext = merged;
        if (type != null) {
            for (String key : type.usesContext()) {
                if (availableContext.has(key)) {
                    context.set(key, availableContext.get(key));
                }
            }
        }
        refreshParsedBlockDependents();
    }

    /** A new map over the same value nodes. */
    private static ObjectNode shallowCopy(ObjectNode node) {
        ObjectNode copy = NODES.objectNode();
        copy.setAll(node);
        return copy;
    }

    /** Rebuilds the inner HTML, the inner content and the children's context from the parsed block. */
    void refreshParsedBlockDependents() {
        if (!parsed.innerBlocks().isEmpty()) {
            childContext = buildChildContext();
            childrenStale = true;
        }
        String html = parsed.innerHtml();
        if (!html.isEmpty() && !html.equals("0")) {
            innerHtml = html;
        }
        if (!parsed.innerContent().isEmpty()) {
            innerContent = parsed.innerContent();
        }
    }

    /** The available context with what the type provides from its prepared attributes: the children's context. */
    private ObjectNode buildChildContext() {
        ObjectNode built = shallowCopy(availableContext);
        if (type != null) {
            ObjectNode provides = type.providesContext();
            if (!provides.isEmpty()) {
                ObjectNode prepared = preparedAttributes();
                for (Map.Entry<String, JsonNode> provided : provides.properties()) {
                    String attribute = provided.getValue().asText();
                    if (prepared.has(attribute)) {
                        built.set(provided.getKey(), prepared.get(attribute));
                    }
                }
            }
        }
        return built;
    }

    /** The inner block instances, built from the parsed block the first time they are needed after a refresh. */
    List<RenderedBlock> children() {
        if (childrenStale) {
            List<RenderedBlock> built = new ArrayList<>(parsed.innerBlocks().size());
            for (Block inner : parsed.innerBlocks()) {
                built.add(new RenderedBlock(inner, childContext, types, pipeline));
            }
            children = built;
            childrenStale = false;
        }
        return children;
    }

    private ObjectNode preparedAttributes() {
        if (attributes == null) {
            preparedFrom = parsed;
            ObjectNode given = parsed.attributes();
            // the parsed block's attributes are a fresh copy: the prepared node takes their values without a copy
            attributes = type == null ? given : BlockAttributes.prepareTaking(type, given, types.attributes(type));
        }
        return attributes;
    }

    @Override
    public Optional<String> name() {
        return Optional.ofNullable(name);
    }

    @Override
    public Optional<BlockType> type() {
        return Optional.ofNullable(type);
    }

    /**
     * The attributes the block renders with: the prepared ones, with the values its bindings computed merged in key
     * order once a render processed them (PHP's {@code array_merge}: a bound key keeps its place, a new one follows),
     * and the expanded {@code metadata} of a {@code __default} binding. Read only.
     */
    ObjectNode renderAttributes() {
        return bound == null ? preparedAttributes() : bound;
    }

    @Override
    public ObjectNode attributes() {
        return renderAttributes().deepCopy();
    }

    @Override
    public ObjectNode context() {
        return context.deepCopy();
    }

    @Override
    public ObjectNode availableContext() {
        return availableContext.deepCopy();
    }

    @Override
    public Block parsedBlock() {
        return parsed;
    }

    @Override
    public List<BlockInstance> innerBlocks() {
        return List.copyOf(children());
    }

    @Override
    public String innerHtml() {
        return innerHtml;
    }

    @Override
    public List<String> innerContent() {
        return innerContent;
    }

    /**
     * The context for the context filters: a map of the block's own that a filter may add to, remove from or replace
     * keys in, over the shared value nodes (a copy of the tree would cost every consumer of a large provided value a
     * copy of it, which WordPress's copy-on-write arrays never pay).
     */
    ObjectNode contextForFilters() {
        return shallowCopy(context);
    }

    /**
     * Copies the keys of {@code keys} that the available context holds into the block's own context, as WordPress does
     * for a bindings source's {@code uses_context}; a key the available context lacks is not added. The children's
     * context is not changed.
     */
    void copyAvailableContext(List<String> keys) {
        for (String key : keys) {
            if (availableContext.has(key)) {
                context.set(key, availableContext.get(key));
            }
        }
    }

    /** Merges what the bindings computed into the attributes the block renders with. */
    private void merge(BlockBindings.Computed computed) {
        if (computed.isEmpty()) {
            return;
        }
        ObjectNode merged = shallowCopy(renderAttributes());
        computed.metadata().ifPresent(metadata -> merged.set("metadata", metadata));
        computed.values().forEach((attribute, value) -> merged.set(attribute, value.node()));
        bound = merged;
    }

    /** The context as a filter left it; refreshing is the pipeline's call. */
    void context(ObjectNode context) {
        this.context = Objects.requireNonNull(context, "context");
    }

    /** The parsed block as a filter left it; refreshing is the pipeline's call. */
    void parsedBlock(Block parsed) {
        this.parsed = Objects.requireNonNull(parsed, "parsed");
    }

    /**
     * {@code WP_Block::render()} for a caller outside the pipeline, in the request's render scope: from inside a render
     * it re-enters the pipeline ({@link Pipeline#reentered}).
     */
    @Override
    public String render(boolean dynamic) {
        return ScopeAccess.run(() -> {
            RequestRenderScope scope = ScopeAccess.currentImpl();
            return pipeline.reentered(scope, () -> render(scope, dynamic));
        });
    }

    /**
     * Renders the block: the inner content with the inner blocks rendered in place (unless a dynamic renderer skips
     * them) and the bound values written into it, the renderer when the block is dynamic, the type's assets
     * enqueued, the output filters, and the assets taken back when the result is white space only. The render takes
     * one level of the request's render depth for its duration; at the pipeline's depth limit it renders {@code ""}
     * and nothing else runs.
     */
    String render(RequestRenderScope scope, boolean dynamic) {
        if (scope.atDepthLimit(pipeline.maxDepth(), 1)) {
            return "";
        }
        scope.countBlock();
        scope.takeLevels(1);
        try {
            return renderAtItsLevel(scope, dynamic);
        } finally {
            scope.releaseLevels(1);
        }
    }

    /**
     * WordPress's post-template item render: a {@code core/null} copy of this block's parsed block (its saved markup
     * and inner blocks, no type and no renderer) rendered non-dynamically with an empty available context, while
     * {@code overrides} are a context layer every block rendered meanwhile receives before the context filter beans,
     * as post-template's {@code render_block_context} callback at priority 1. The block's own context and its
     * ancestors' are not passed on. From inside a render it re-enters the pipeline.
     */
    String renderInnerWith(ObjectNode overrides, RequestRenderScope scope) {
        RenderedBlock copy = new RenderedBlock(nullCopy(parsed), NODES.objectNode(), types, pipeline);
        return pipeline.reentered(
                scope, () -> scope.withContextLayer(overrides.deepCopy(), () -> copy.render(scope, false)));
    }

    /** {@code parsed} renamed {@code core/null}, with the same attributes, inner content and extras. */
    private static Block nullCopy(Block parsed) {
        Block.Builder copy = Block.builder("core/null").attributes(parsed.attributes());
        int index = 0;
        for (String chunk : parsed.innerContent()) {
            if (chunk == null) {
                if (index < parsed.innerBlocks().size()) {
                    copy.inner(parsed.innerBlocks().get(index++));
                }
            } else {
                copy.text(chunk);
            }
        }
        for (Map.Entry<String, JsonNode> extra : parsed.extras().properties()) {
            copy.extra(extra.getKey(), extra.getValue());
        }
        return copy.build();
    }

    /** The render of a block whose level the caller has taken. */
    String renderAtItsLevel(RequestRenderScope scope, boolean dynamic) {
        BlockBindings.Computed computed = pipeline.bindings().process(this, scope);
        merge(computed);
        CollectedAssets assets = scope.assets();
        AssetCollector.Snapshot snapshot = assets.snapshot();
        BlockRenderer renderer =
                dynamic && name != null && type != null ? types.renderer(name).orElse(null) : null;
        String content = "";
        if (renderer == null || !renderer.skipInnerBlocks()) {
            InnerBlockStarts starts = computed.isEmpty() ? null : new InnerBlockStarts();
            content = renderInnerContent(scope, starts);
            if (starts != null && type != null && !content.isEmpty() && !content.equals("0")) {
                // PHP's empty(): saved markup of "" or "0" is not replaced
                content = BoundHtml.apply(content, computed, types.attributes(type), starts.toArray());
            }
        }
        if (renderer != null) {
            content = callRenderer(renderer, content, scope);
        }
        if (type != null) {
            for (String handle : type.scriptHandles()) {
                assets.enqueueScript(handle);
            }
            for (String handle : type.viewScriptHandles()) {
                assets.enqueueScript(handle);
            }
            for (String id : type.viewScriptModuleIds()) {
                assets.enqueueScriptModule(id);
            }
            for (String handle : type.styleHandles()) {
                assets.enqueueStyle(handle);
            }
            addRegisteredStyles(assets);
            if (name.startsWith(CORE_PREFIX) && pipeline.blockStyles()) {
                // wp-block-styles on a block theme: the core block's own theme stylesheet after its style
                assets.enqueueStyle("wp-block-" + name.substring(CORE_PREFIX.length()) + "-theme");
            }
            for (String handle : type.viewStyleHandles()) {
                assets.enqueueStyle(handle);
            }
        }
        content = pipeline.filterOutput(content, parsed, this, scope);
        if (assets.changedSince(snapshot) && Formatting.phpTrim(content).isEmpty()) {
            assets.rollbackTo(snapshot);
        }
        return content;
    }

    /**
     * The inline CSS of the type's registered block styles, added to the type's generated style handle
     * ({@link BlockAssetHandles#style}) the first time the type renders in the request, as WordPress adds it to that
     * handle once ({@code wp_add_inline_style}) when the handle is registered: it prints whenever the handle is
     * queued, which a render of the type does. A generated handle that is not queued (the style registry does not know
     * it, or the type's own style is another handle) gets none here; the theme module prints that CSS in the block
     * library's styles, where WordPress adds it.
     */
    private void addRegisteredStyles(CollectedAssets assets) {
        if (!assets.firstStylesOf(name)) {
            return;
        }
        String handle = BlockAssetHandles.style(name);
        if (!assets.queued(handle)) {
            return;
        }
        for (String css : pipeline.registeredInlineStyles(name)) {
            if (css != null) {
                assets.addInlineStyle(handle, css);
            }
        }
    }

    /**
     * The inner content with the inner blocks rendered in place; where each inner block's markup starts is added to
     * {@code starts} when it is not null.
     */
    private String renderInnerContent(RequestRenderScope scope, InnerBlockStarts starts) {
        if (innerContent.isEmpty()) {
            return "";
        }
        if (innerContent.size() == 1 && innerContent.get(0) != null) {
            return innerContent.get(0);
        }
        StringBuilder out = new StringBuilder();
        int index = 0;
        List<RenderedBlock> inner = children();
        for (String chunk : innerContent) {
            if (chunk != null) {
                out.append(chunk);
            } else if (index < inner.size()) {
                if (starts != null) {
                    starts.add(out.length());
                }
                out.append(pipeline.renderInner(this, inner.get(index++), scope));
            }
        }
        return out.toString();
    }

    /** Where the inner blocks' markup starts in the inner content, in characters, ascending. */
    private static final class InnerBlockStarts {
        private int[] offsets = new int[4];
        private int size;

        void add(int offset) {
            if (size == offsets.length) {
                offsets = Arrays.copyOf(offsets, size * 2);
            }
            offsets[size++] = offset;
        }

        int[] toArray() {
            return Arrays.copyOf(offsets, size);
        }
    }

    private String callRenderer(BlockRenderer renderer, String content, RequestRenderScope scope) {
        OptionalLong postId = scope.currentPost()
                .map(post -> OptionalLong.of(post.id().value()))
                .orElse(OptionalLong.empty());
        BlockRenderContext call =
                new BlockRenderContext(name, renderAttributes(), postId, content, context, Optional.of(this));
        return scope.withPost(scope.currentPost(), () -> {
            Optional<Block> previous = scope.blockToRender();
            scope.blockToRender(Optional.of(parsed));
            ObjectNode prepared = preparedAttributes();
            if (type != null && preparedFrom == parsed) {
                // the wrapper supports prepare the same attributes for the same parsed block and type: they read these
                // (not when a data filter replaced the parsed block after they were prepared); bound values never
                // reach them, as WordPress's wrapper reads the parsed block
                PreparedAttributes.keep(scope, parsed, type, prepared);
            }
            try {
                String html = renderer.render(call);
                return html == null ? "" : html;
            } finally {
                scope.blockToRender(previous);
            }
        });
    }
}
