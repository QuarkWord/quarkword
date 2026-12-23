package org.quarkword.theme.runtime;

import io.quarkus.arc.All;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Function;
import org.quarkword.blocksrender.AssetCollector;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.theme.FooterContributor;
import org.quarkword.theme.HeadContributor;
import org.quarkword.theme.PageContext;
import org.quarkword.theme.PagePosition;

/**
 * The head and the footer of a page: every {@link HeadContributor} (WordPress's {@code wp_head} callbacks) and every
 * {@link FooterContributor} ({@code wp_footer}) asked once, in the order of their positions for the page (by priority,
 * then rank; items of one position in the application's bean order), their markup joined as given.
 *
 * <p>Items the page's rendering added to a hook print after every bean of their priority, in the order they were
 * added, as a callback added while the body renders comes after the ones registered before: on the block canvas of a
 * block theme, the bare support style tags ({@code wp_enqueue_block_support_styles}) print in the head at their
 * priority; on any page the footer markup blocks added (the playlist templates at priority 0, the image lightbox's
 * overlay at 10) prints in the footer at its priority, and on a classic theme's page the support style tags join it
 * there, in the one order the two were added in.
 */
@ApplicationScoped
public class PageAssembler {

    /** The rank of an item added while the page rendered: after every bean of its priority. */
    static final int RENDER_TIME = Integer.MAX_VALUE;

    @Inject
    @All
    List<HeadContributor> heads;

    @Inject
    @All
    List<FooterContributor> footers;

    @Inject
    BlockRenders renders;

    /** The markup {@code wp_head} prints for {@code page}. */
    public String head(PageContext page) {
        return joined(heads, page, HeadContributor::position, HeadContributor::head, renderTimeHead(page));
    }

    /** The markup {@code wp_footer} prints for {@code page}. */
    public String footer(PageContext page) {
        return joined(footers, page, FooterContributor::position, FooterContributor::footer, renderTimeFooter(page));
    }

    /**
     * The footer items the page's rendering added: the footer markup and, on a classic theme, the support style tags,
     * in the order they were added.
     */
    private List<AssetCollector.Timed> renderTimeFooter(PageContext page) {
        try {
            return renders.scope().assets().footerItems(!page.blockTheme());
        } catch (IllegalStateException e) {
            // outside a request and outside any render nothing was rendered
            return List.of();
        }
    }

    /** The head items the page's rendering added: the support style tags on a block theme's canvas. */
    private List<AssetCollector.Timed> renderTimeHead(PageContext page) {
        if (!page.canvas() || !page.blockTheme()) {
            return List.of();
        }
        try {
            return renders.scope().assets().supportStyleTags();
        } catch (IllegalStateException e) {
            // outside a request and outside any render nothing was rendered
            return List.of();
        }
    }

    private static <T> String joined(
            List<T> items,
            PageContext page,
            BiFunction<T, PageContext, PagePosition> position,
            BiFunction<T, PageContext, String> markup,
            List<AssetCollector.Timed> late) {
        record Placed(PagePosition position, Function<PageContext, String> markup) {}
        List<Placed> placed = new ArrayList<>(items.size() + late.size());
        for (T item : items) {
            placed.add(new Placed(position.apply(item, page), p -> markup.apply(item, p)));
        }
        for (AssetCollector.Timed item : late) {
            placed.add(new Placed(new PagePosition(item.priority(), RENDER_TIME), p -> item.html()));
        }
        // a stable sort: items of one position keep the bean order, render-time items the order they were added
        placed.sort(Comparator.comparing(Placed::position));
        StringBuilder out = new StringBuilder();
        for (Placed each : placed) {
            String text = each.markup().apply(page);
            if (text != null) {
                out.append(text);
            }
        }
        return out.toString();
    }
}
