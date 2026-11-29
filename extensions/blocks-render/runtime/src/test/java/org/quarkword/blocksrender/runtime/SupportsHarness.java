package org.quarkword.blocksrender.runtime;

import jakarta.annotation.Priority;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockSupports;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocksrender.runtime.supports.DefaultBlockWrapper;
import org.quarkword.blocksrender.runtime.supports.DefaultFluidTypography;
import org.quarkword.blocksrender.runtime.supports.SupportTestBlocks;
import org.quarkword.blocksrender.runtime.supports.ThemeFixture;
import org.quarkword.blocksrender.runtime.supports.wrapper.AlignSupport;
import org.quarkword.blocksrender.runtime.supports.wrapper.AnchorSupport;
import org.quarkword.blocksrender.runtime.supports.wrapper.AriaLabelSupport;
import org.quarkword.blocksrender.runtime.supports.wrapper.BorderSupport;
import org.quarkword.blocksrender.runtime.supports.wrapper.ColorsSupport;
import org.quarkword.blocksrender.runtime.supports.wrapper.CustomClassNameSupport;
import org.quarkword.blocksrender.runtime.supports.wrapper.DimensionsSupport;
import org.quarkword.blocksrender.runtime.supports.wrapper.GeneratedClassNameSupport;
import org.quarkword.blocksrender.runtime.supports.wrapper.ShadowSupport;
import org.quarkword.blocksrender.runtime.supports.wrapper.SpacingSupport;
import org.quarkword.blocksrender.runtime.supports.wrapper.TypographySupport;
import org.quarkword.blocksrender.supports.FluidTypography;
import org.quarkword.blocksrender.supports.WrapperSupport;
import org.quarkword.core.RenderContext;

/**
 * The block-supports pipeline without a container, for the supports tests of the sub-package: the parity type set
 * ({@link RenderFunctions#supportsTypes}), the module's wrapper beans in their priority order behind a
 * {@link DefaultBlockWrapper}, and the readers' probe renderers wired to it. Loading this class installs the wrapper
 * on {@link SupportTestBlocks#wrapper}. The wrapper's typography support reads fluid typography from WordPress's
 * classic stub, or, inside {@link #inTheme}, from that theme fixture's settings (one wrapper per theme).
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

    /** Task 4: the theme whose wrapper the probe renderers use on this thread, {@code null} for {@link #WRAPPER}. */
    private static final ThreadLocal<String> THEME = new ThreadLocal<>();

    private static final Map<String, DefaultBlockWrapper> THEME_WRAPPERS = new ConcurrentHashMap<>();

    static {
        SupportTestBlocks.wrapper = (context, extra) -> current().attributes(SupportTestBlocks.extras(extra));
    }

    /** The wrapper of the thread's theme ({@link #inTheme}), else {@link #WRAPPER}. */
    public static DefaultBlockWrapper current() {
        String theme = THEME.get();
        return theme == null ? WRAPPER : wrapper(theme);
    }

    /** The wrapper over the parity type set whose typography support reads the theme fixture's settings. */
    public static DefaultBlockWrapper wrapper(String theme) {
        return THEME_WRAPPERS.computeIfAbsent(
                theme,
                t -> new DefaultBlockWrapper(
                        TYPES::find,
                        TYPES::attributes,
                        coreWrapperSupports(
                                new DefaultFluidTypography(ThemeFixture.load(t).globalSettings()))));
    }

    /** Runs {@code work} with the probe renderers on the wrapper of {@code theme}. */
    public static <T> T inTheme(String theme, Supplier<T> work) {
        String previous = THEME.get();
        THEME.set(theme);
        try {
            return work.get();
        } finally {
            if (previous == null) {
                THEME.remove();
            } else {
                THEME.set(previous);
            }
        }
    }

    private SupportsHarness() {}

    /** Makes sure the wrapper is installed on the probe renderers. */
    public static void install() {
        // the static initializer did the work
    }

    /**
     * The module's wrapper support beans, ordered as {@code Filters.ordered} orders them: higher priority first; the
     * typography support reads WordPress's classic stub settings.
     */
    public static List<WrapperSupport> coreWrapperSupports() {
        return coreWrapperSupports(new DefaultFluidTypography(new ClassicGlobalSettings()));
    }

    /** {@link #coreWrapperSupports()} with the typography support on {@code fluid}. */
    public static List<WrapperSupport> coreWrapperSupports(FluidTypography fluid) {
        List<WrapperSupport> beans = new ArrayList<>(List.of(
                new AnchorSupport(),
                new AriaLabelSupport(),
                new ShadowSupport(),
                new DimensionsSupport(),
                new SpacingSupport(),
                new BorderSupport(),
                new TypographySupport(fluid),
                new ColorsSupport(),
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
