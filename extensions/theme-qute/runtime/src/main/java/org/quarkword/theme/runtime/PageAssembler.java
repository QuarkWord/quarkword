package org.quarkword.theme.runtime;

import io.quarkus.arc.All;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Function;
import org.quarkword.theme.FooterContributor;
import org.quarkword.theme.HeadContributor;
import org.quarkword.theme.PageContext;
import org.quarkword.theme.PagePosition;

/**
 * The head and the footer of a page: every {@link HeadContributor} (WordPress's {@code wp_head} callbacks) and every
 * {@link FooterContributor} ({@code wp_footer}) asked once, in the order of their positions for the page (by priority,
 * then rank; items of one position in the application's bean order), their markup joined as given.
 */
@ApplicationScoped
public class PageAssembler {

    @Inject
    @All
    List<HeadContributor> heads;

    @Inject
    @All
    List<FooterContributor> footers;

    /** The markup {@code wp_head} prints for {@code page}. */
    public String head(PageContext page) {
        return joined(heads, page, HeadContributor::position, HeadContributor::head);
    }

    /** The markup {@code wp_footer} prints for {@code page}. */
    public String footer(PageContext page) {
        return joined(footers, page, FooterContributor::position, FooterContributor::footer);
    }

    private static <T> String joined(
            List<T> items,
            PageContext page,
            BiFunction<T, PageContext, PagePosition> position,
            BiFunction<T, PageContext, String> markup) {
        record Placed<T>(T item, PagePosition position) {}
        List<Placed<T>> placed = new ArrayList<>(items.size());
        for (T item : items) {
            placed.add(new Placed<>(item, position.apply(item, page)));
        }
        // a stable sort: items of one position keep the bean order
        placed.sort(Comparator.comparing((Function<Placed<T>, PagePosition>) Placed::position));
        StringBuilder out = new StringBuilder();
        for (Placed<T> each : placed) {
            String text = markup.apply(each.item(), page);
            if (text != null) {
                out.append(text);
            }
        }
        return out.toString();
    }
}
