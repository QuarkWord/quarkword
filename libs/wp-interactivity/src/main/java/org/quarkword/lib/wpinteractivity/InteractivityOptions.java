package org.quarkword.lib.wpinteractivity;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * The limits and the request facts one {@link Interactivity} works with.
 *
 * @param selfLink the request's own address as WordPress's {@code get_self_link()} gives it (see {@link SelfLink}),
 *     asked for when the first router region of the request is processed
 * @param maxEachItems the most items {@code data-wp-each} expands in one processing call; 0 turns the limit off
 * @param maxEachNesting the deepest nesting of expanded {@code data-wp-each} templates, from 1 to
 *     {@link #EACH_NESTING_CEILING}
 * @param maxEachChars the most characters {@code data-wp-each} expands in one processing call; 0 turns the limit off
 */
public record InteractivityOptions(Supplier<String> selfLink, int maxEachItems, int maxEachNesting, long maxEachChars) {

    /** The default of {@link #maxEachItems()}. */
    public static final int DEFAULT_MAX_EACH_ITEMS = 10_000;

    /** The default of {@link #maxEachNesting()}. */
    public static final int DEFAULT_MAX_EACH_NESTING = 64;

    /** The default of {@link #maxEachChars()}: 8 Mi characters. */
    public static final long DEFAULT_MAX_EACH_CHARS = 8L * 1024 * 1024;

    /** The hard ceiling of expanded template nesting, also when the limits are off. */
    public static final int EACH_NESTING_CEILING = 512;

    /**
     * @throws IllegalArgumentException when {@code maxEachItems} or {@code maxEachChars} is below 0, or
     *     {@code maxEachNesting} is below 1 or above {@link #EACH_NESTING_CEILING}
     */
    public InteractivityOptions {
        Objects.requireNonNull(selfLink, "selfLink");
        if (maxEachItems < 0) {
            throw new IllegalArgumentException("maxEachItems must be 0 (off) or more: " + maxEachItems);
        }
        if (maxEachNesting < 1 || maxEachNesting > EACH_NESTING_CEILING) {
            throw new IllegalArgumentException(
                    "maxEachNesting must be between 1 and " + EACH_NESTING_CEILING + ": " + maxEachNesting);
        }
        if (maxEachChars < 0) {
            throw new IllegalArgumentException("maxEachChars must be 0 (off) or more: " + maxEachChars);
        }
    }

    /** The default limits. */
    public static InteractivityOptions defaults(Supplier<String> selfLink) {
        return new InteractivityOptions(
                selfLink, DEFAULT_MAX_EACH_ITEMS, DEFAULT_MAX_EACH_NESTING, DEFAULT_MAX_EACH_CHARS);
    }

    /** WordPress's behaviour for parity runs: no item or size limit, nesting at the ceiling. */
    public static InteractivityOptions unlimited(Supplier<String> selfLink) {
        return new InteractivityOptions(selfLink, 0, EACH_NESTING_CEILING, 0);
    }
}
