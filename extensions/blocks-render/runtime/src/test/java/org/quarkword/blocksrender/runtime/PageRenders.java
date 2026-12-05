package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * The parity driver's {@code page} function for tests outside this package: a single-post page of the classic
 * {@code quarkword} harness theme through the chains, every block support and {@link CollectedRenderedAssets}, cut as
 * the driver cuts WordPress's page.
 */
public final class PageRenders {

    private PageRenders() {}

    /** The page of the driver input {@code in} ({@code {"post": {...}, ...}}). */
    public static String page(ObjectNode in) {
        RenderFunctions functions = new RenderFunctions(new ClassicGlobalSettings());
        return functions
                .ours(new RecordedRenderCase("page", "page", "page", in, null, true, "quarkword"))
                .orElseThrow()
                .asText();
    }
}
