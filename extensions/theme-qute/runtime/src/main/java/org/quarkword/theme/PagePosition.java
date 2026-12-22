package org.quarkword.theme;

/**
 * Where a head or footer item prints: the priority of WordPress's {@code wp_head} or {@code wp_footer} hook it stands
 * for and, within that priority, its rank in WordPress's registration order. Items print by priority, then rank,
 * lowest first.
 *
 * @param priority the hook priority ({@code 10} for most items)
 * @param rank the order within the priority
 */
public record PagePosition(int priority, int rank) implements Comparable<PagePosition> {

    @Override
    public int compareTo(PagePosition other) {
        int byPriority = Integer.compare(priority, other.priority);
        return byPriority != 0 ? byPriority : Integer.compare(rank, other.rank);
    }
}
