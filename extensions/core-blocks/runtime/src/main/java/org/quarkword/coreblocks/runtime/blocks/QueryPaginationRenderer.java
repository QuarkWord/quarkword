package org.quarkword.coreblocks.runtime.blocks;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.supports.BlockWrapper;

/**
 * {@code core/query-pagination}, the container of the pagination links, as WordPress's render callback writes it:
 * {@code ""} when its rendered inner blocks are empty in PHP's sense after its {@code trim} (nothing, or {@code 0}), else
 * {@code <nav wrapper attributes>content</nav>}. The wrapper gets the class {@code has-link-color} when the block has a
 * link text colour ({@code style.elements.link.color.text}), and {@code aria-label="Pagination"}. Its
 * {@code paginationArrow} and {@code showLabel} reach the links through the block context.
 */
@ApplicationScoped
public class QueryPaginationRenderer implements BlockRenderer {

    static final String NAME = "core/query-pagination";

    private final BlockWrapper wrapper;

    @Inject
    public QueryPaginationRenderer(BlockWrapper wrapper) {
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        String content = context.content();
        String trimmed = PhpValues.trim(content);
        if (trimmed.isEmpty() || trimmed.equals("0")) {
            return "";
        }
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("aria-label", "Pagination");
        extra.put("class", PostTitleRenderer.linkColour(context.attributes().get("style")) ? "has-link-color" : "");
        return "<nav " + wrapper.attributes(extra) + ">" + content + "</nav>";
    }
}
