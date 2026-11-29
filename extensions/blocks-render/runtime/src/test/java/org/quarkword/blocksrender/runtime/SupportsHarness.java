package org.quarkword.blocksrender.runtime;

import jakarta.annotation.Priority;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockSupports;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocksrender.runtime.supports.DefaultBlockWrapper;
import org.quarkword.blocksrender.runtime.supports.SupportTestBlocks;
import org.quarkword.blocksrender.runtime.supports.wrapper.AlignSupport;
import org.quarkword.blocksrender.runtime.supports.wrapper.AnchorSupport;
import org.quarkword.blocksrender.runtime.supports.wrapper.AriaLabelSupport;
import org.quarkword.blocksrender.runtime.supports.wrapper.CustomClassNameSupport;
import org.quarkword.blocksrender.runtime.supports.wrapper.GeneratedClassNameSupport;
import org.quarkword.blocksrender.runtime.supports.wrapper.ShadowSupport;
import org.quarkword.blocksrender.supports.WrapperSupport;
import org.quarkword.core.RenderContext;

/**
 * The block-supports pipeline without a container, for the supports tests of the sub-package: the parity type set
 * ({@link RenderFunctions#supportsTypes}), the module's wrapper beans in their priority order behind a
 * {@link DefaultBlockWrapper}, and the readers' probe renderers wired to it. Loading this class installs the wrapper
 * on {@link SupportTestBlocks#wrapper}.
 */
public final class SupportsHarness {

    private static final BlockTypes TYPES = RenderFunctions.supportsTypes();

    /** The wrapper over the parity type set and the module's own wrapper supports. */
    public static final DefaultBlockWrapper WRAPPER =
            new DefaultBlockWrapper(TYPES::find, TYPES::attributes, coreWrapperSupports());

    /** The pipeline over the parity type set with WordPress's core filters. */
    public static final Pipeline PIPELINE = new Pipeline(TYPES, TestBlocks.filters(List.of(), List.of()));

    /** A render context without a post. */
    public static final RenderContext NO_POST = TestBlocks.Context.NONE;

    static {
        SupportTestBlocks.wrapper = (context, extra) -> WRAPPER.attributes(SupportTestBlocks.extras(extra));
    }

    private SupportsHarness() {}

    /** Makes sure the wrapper is installed on the probe renderers. */
    public static void install() {
        // the static initializer did the work
    }

    /** The module's wrapper support beans, ordered as {@code Filters.ordered} orders them: higher priority first. */
    public static List<WrapperSupport> coreWrapperSupports() {
        List<WrapperSupport> beans = new ArrayList<>(List.of(
                new AnchorSupport(),
                new AriaLabelSupport(),
                new ShadowSupport(),
                new GeneratedClassNameSupport(),
                new CustomClassNameSupport(),
                new AlignSupport()));
        beans.sort(Comparator.comparingInt(SupportsHarness::priority)
                .reversed()
                .thenComparing(bean -> bean.getClass().getName()));
        return List.copyOf(beans);
    }

    /** The bean's {@code @Priority}, 0 without one. */
    public static int priority(Object bean) {
        Priority priority = bean.getClass().getAnnotation(Priority.class);
        return priority == null ? 0 : priority.value();
    }

    /** {@code do_blocks} on the harness pipeline inside a fresh scope. */
    public static String doBlocks(String markup) {
        return ScopeAccess.run(() -> PIPELINE.doBlocks(markup, NO_POST));
    }

    /** {@link #doBlocks} with {@code extra} as the probe renderers' wrapper extras for the call. */
    public static String doBlocksWithExtra(String markup, Map<String, ?> extra) {
        SupportTestBlocks.Wrapper previous = SupportTestBlocks.wrapper;
        SupportTestBlocks.wrapper = (context, ignored) -> WRAPPER.attributes(extra);
        try {
            return doBlocks(markup);
        } finally {
            SupportTestBlocks.wrapper = previous;
        }
    }

    /**
     * A pipeline over the parity type set plus {@code type} rendered by {@code renderer}, for a case that needs a type
     * the readers did not probe.
     */
    public static Pipeline pipelineWith(BlockType type, BlockRenderer renderer) {
        Map<String, BlockType> types = new LinkedHashMap<>();
        for (String name : SupportTestBlocks.names()) {
            types.put(name, SupportTestBlocks.type(name));
        }
        types.put(type.name(), type);
        Map<String, BlockRenderer> renderers = new LinkedHashMap<>(SupportTestBlocks.renderers());
        renderers.put(type.name(), renderer);
        Map<String, com.fasterxml.jackson.databind.node.ObjectNode> attributes = new LinkedHashMap<>();
        types.forEach((name, t) -> attributes.put(name, BlockSupports.attributes(t)));
        BlockTypes set = new BlockTypes(
                name -> Optional.ofNullable(types.get(name)),
                name -> Optional.ofNullable(renderers.get(name)),
                t -> attributes.get(t.name()).deepCopy());
        return new Pipeline(set, TestBlocks.filters(List.of(), List.of()));
    }

    /** A wrapper over a type set of the caller's own. */
    public static DefaultBlockWrapper wrapperOver(List<BlockType> types, List<WrapperSupport> supports) {
        Map<String, BlockType> byName = new LinkedHashMap<>();
        Map<String, com.fasterxml.jackson.databind.node.ObjectNode> attributes = new LinkedHashMap<>();
        for (BlockType type : types) {
            byName.put(type.name(), type);
            attributes.put(type.name(), BlockSupports.attributes(type));
        }
        return new DefaultBlockWrapper(
                name -> Optional.ofNullable(byName.get(name)),
                t -> attributes.get(t.name()).deepCopy(),
                supports);
    }
}
