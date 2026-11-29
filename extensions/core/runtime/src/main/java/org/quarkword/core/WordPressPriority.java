package org.quarkword.core;

/**
 * The bean priority that stands for a WordPress hook priority. WordPress runs a filter with a lower priority number
 * first; {@link Filters#ordered} runs a higher {@code @Priority} first. {@code of(p, sub)} maps WordPress's
 * priority {@code p} and a sub-order {@code sub} (the position among the callbacks WordPress adds at that
 * priority, 0 first) to {@code 100_000 - 100 * p - sub}, so that WordPress's order is kept. A bean sits between
 * WordPress's steps by taking a pair WordPress leaves unused: {@code @Priority(WordPressPriority.of(9, 0))} runs
 * after every callback of priority 8 and before those of priority 10, and {@code of(10, 50)} after WordPress's
 * callbacks of priority 10 (which number far fewer than 50) and before those of priority 11. Consecutive pairs map
 * to consecutive integers, so nothing fits between two callbacks of one priority. A bean without a priority (0) runs
 * after every WordPress step, which maps priorities up to 999.
 *
 * <p>An annotation value must be a constant expression, which a method call is not, so a bean class writes the same
 * value as {@code @Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 10 - 0)} for {@code of(10, 0)}.
 */
public final class WordPressPriority {

    /** The smallest WordPress priority the mapping covers. */
    public static final int MIN_PRIORITY = -999;

    /** The largest WordPress priority the mapping covers. */
    public static final int MAX_PRIORITY = 999;

    /** How many sub-orders one WordPress priority has: {@code 0 <= sub < SUB_ORDERS}. */
    public static final int SUB_ORDERS = 100;

    /** The bean priority of WordPress priority 0, sub-order 0: {@code of(p, sub)} is {@code BASE - SUB_ORDERS * p - sub}. */
    public static final int BASE = 100_000;

    private WordPressPriority() {}

    /**
     * The bean priority for WordPress priority {@code wordPressPriority} and position {@code subOrder} among that
     * priority's callbacks.
     *
     * @throws IllegalArgumentException when the priority is outside {@code -999..999} or the sub-order outside
     *     {@code 0..99}
     */
    public static int of(int wordPressPriority, int subOrder) {
        if (wordPressPriority < MIN_PRIORITY || wordPressPriority > MAX_PRIORITY) {
            throw new IllegalArgumentException(
                    "WordPress priority " + wordPressPriority + " is outside " + MIN_PRIORITY + ".." + MAX_PRIORITY);
        }
        if (subOrder < 0 || subOrder >= SUB_ORDERS) {
            throw new IllegalArgumentException("sub-order " + subOrder + " is outside 0.." + (SUB_ORDERS - 1));
        }
        return BASE - SUB_ORDERS * wordPressPriority - subOrder;
    }
}
