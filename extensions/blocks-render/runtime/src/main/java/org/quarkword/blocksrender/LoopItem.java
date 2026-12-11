package org.quarkword.blocksrender;

/**
 * The query that set a loop item up, as WordPress's {@code generate_postdata}, {@code in_the_loop()} and
 * {@code wp_reset_postdata()} read it.
 *
 * <ul>
 *   <li>An item of the main query, or of an inherit post-template outside the main loop (which loops over the main
 *       query itself), takes the main query's page and {@code more} flag, {@code in_the_loop()} is true while it runs,
 *       and it moves the main query's current post, so a {@code wp_reset_postdata()} inside it comes back to it.
 *   <li>An item of an inherit post-template inside the main loop loops over a clone of the main query: the same flags
 *       and {@code in_the_loop()}, but the main query's current post stays the main loop's, so a reset inside it comes
 *       back to the main loop's post.
 *   <li>An item of a secondary query (a custom post-template, latest-posts) takes that query's own page, 1 for a block
 *       query, and is shown in full only past its first page. {@code in_the_loop()} keeps answering for the main
 *       query, so it is what it was outside the item.
 * </ul>
 *
 * @param mainQuery the item was set up by the main query or a clone of it (the main query's page and flags)
 * @param movesMainQuery the item is the main query's current post ({@code $wp_query->post}) while it runs
 * @param inTheLoop what {@code in_the_loop()} answers while the item runs
 * @param page the content page the item's own query gives (at least 1); a main-query item takes the main query's
 *     page instead
 */
public record LoopItem(boolean mainQuery, boolean movesMainQuery, boolean inTheLoop, int page) {

    private static final LoopItem MAIN_LOOP = new LoopItem(true, true, true, 1);

    private static final LoopItem MAIN_QUERY_CLONE = new LoopItem(true, false, true, 1);

    public LoopItem {
        if (page < 1) {
            throw new IllegalArgumentException("page must be at least 1: " + page);
        }
        if (movesMainQuery && !mainQuery) {
            throw new IllegalArgumentException("only a main-query item moves the main query");
        }
    }

    /**
     * {@code the_post()} of the main query: the main loop's items, and an inherit post-template's items while the main
     * loop is not running ({@code !scope.inTheLoop()}).
     */
    public static LoopItem mainLoop() {
        return MAIN_LOOP;
    }

    /**
     * {@code the_post()} of the clone of the main query an inherit post-template loops over while the main loop is
     * running ({@code scope.inTheLoop()}).
     */
    public static LoopItem mainQueryClone() {
        return MAIN_QUERY_CLONE;
    }

    /**
     * {@code the_post()} of a secondary block query (a custom post-template, latest-posts): page 1, and
     * {@code in_the_loop()} as it is outside the item ({@code mainLoopRunning}, the scope's
     * {@link RenderScope#inTheLoop()}).
     */
    public static LoopItem secondary(boolean mainLoopRunning) {
        return new LoopItem(false, false, mainLoopRunning, 1);
    }
}
