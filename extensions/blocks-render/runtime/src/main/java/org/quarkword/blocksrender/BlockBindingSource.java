package org.quarkword.blocksrender;

import java.util.List;

/**
 * A block bindings source, WordPress's {@code register_block_bindings_source}: a CDI bean that gives the value of a
 * block attribute bound to it in the block's {@code metadata.bindings} ({@code {"content":{"source":"acme/greeting",
 * "args":{...}}}}). The render pipeline asks the source while it renders a block of a supported type, before the
 * block's inner blocks and its renderer, for each bound attribute of that type's supported list, in the order of the
 * bindings; the renderer and the output filters then see the value in the block's attributes.
 *
 * <p>Every source bean is built when the application starts, because its {@link #name()} and {@link #label()} are
 * checked then: a name that is not {@code namespace/name} in lower-case ASCII letters, digits and hyphens, a blank
 * label, or a name two beans give stops the start-up, naming the beans. A source's constructor therefore must not
 * render blocks; inject what it needs (the render API's beans are client proxies) and use it in {@link #value}. The
 * checks run without a request context, so declare a source {@code @ApplicationScoped}, {@code @Singleton} or
 * {@code @Dependent}: a request- or session-scoped source fails the start-up. {@link #usesContext()} is read once, at
 * start-up.
 *
 * <p>One source bean answers every request at once, on the requests' own threads: a source must be thread-safe.
 */
public interface BlockBindingSource {

    /** The source's name, {@code namespace/name} in lower-case ASCII letters, digits and hyphens; unique. */
    String name();

    /** The source's human-readable label; not blank. */
    String label();

    /**
     * The block context keys the source reads, WordPress's {@code uses_context}: before each call, each key the
     * block's available context holds is copied into the block's own context, where the renderer and the output
     * filters see it too. Empty by default.
     */
    default List<String> usesContext() {
        return List.of();
    }

    /**
     * The value for one bound attribute. {@link BindingValue#NONE} (or {@code null}) keeps the saved value; every
     * other value replaces it, {@code ""} and {@code false} included. A {@linkplain BindingValue#unusable list or
     * map} and an exception (checked or not) keep the saved value too, with one warning per request, the exception's
     * stack trace in the server log only (WordPress fails the page). Past the request's render budget the source is not
     * called, and every value it gives counts against that budget's output. Runs on the render's thread, inside the
     * request's render scope ({@link BlockRenders#scope()}).
     */
    BindingValue value(BindingCall call);
}
