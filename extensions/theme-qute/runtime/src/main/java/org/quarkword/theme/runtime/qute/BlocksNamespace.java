package org.quarkword.theme.runtime.qute;

import io.quarkus.qute.EvalContext;
import io.quarkus.qute.NamespaceResolver;
import io.quarkus.qute.RawString;
import io.quarkus.qute.TemplateException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import org.quarkword.blocksrender.BlockRenders;

/**
 * The {@code blocks:} namespace of theme Qute files: {@code {blocks:render(text)}} prints {@code text} rendered as
 * WordPress's {@code do_blocks(text)} renders it ({@link BlockRenders#doBlocks}), unescaped, as WordPress prints it.
 * The text is a literal or a value of the page's data; a raw value is rendered as its markup. Any other name of the
 * namespace fails the render.
 */
@ApplicationScoped
public class BlocksNamespace implements NamespaceResolver {

    /** The namespace's name. */
    public static final String NAMESPACE = "blocks";

    private final BlockRenders renders;

    @Inject
    public BlocksNamespace(BlockRenders renders) {
        this.renders = renders;
    }

    @Override
    public String getNamespace() {
        return NAMESPACE;
    }

    @Override
    public CompletionStage<Object> resolve(EvalContext context) {
        if (!"render".equals(context.getName()) || context.getParams().size() != 1) {
            // a missing member fails the render, as strict rendering fails any other
            return CompletableFuture.failedFuture(new TemplateException("the namespace " + NAMESPACE
                    + ": has no member " + context.getName() + " with "
                    + context.getParams().size()
                    + " parameter(s); it has render(text)"));
        }
        return context.evaluate(context.getParams().get(0)).thenApply(value -> new RawString(render(value)));
    }

    private String render(Object value) {
        String text = value instanceof RawString raw ? raw.getValue() : value == null ? "" : value.toString();
        return renders.doBlocks(text);
    }
}
