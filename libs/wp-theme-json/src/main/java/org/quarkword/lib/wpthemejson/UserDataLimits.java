package org.quarkword.lib.wpthemejson;

/**
 * Caps QuarkWord applies to theme.json data where WordPress has none. A value above a cap is read as absent and the
 * document reports a warning (see {@link ThemeJson#warnings()}); WordPress itself would build it, or run out of memory
 * trying. {@link #defaults()} holds the documented defaults; {@link #none()} turns every cap off, as WordPress runs.
 *
 * @param maxSpacingScaleSteps the most {@code steps} a spacing scale may ask for; 0 for no cap
 */
public record UserDataLimits(long maxSpacingScaleSteps) {

    /** The default cap on spacing scale steps: two million (about one million sizes). */
    public static final long DEFAULT_MAX_SPACING_SCALE_STEPS = 2_000_000L;

    private static final UserDataLimits DEFAULTS = new UserDataLimits(DEFAULT_MAX_SPACING_SCALE_STEPS);
    private static final UserDataLimits NONE = new UserDataLimits(0);

    /**
     * @throws IllegalArgumentException for a negative cap
     */
    public UserDataLimits {
        if (maxSpacingScaleSteps < 0) {
            throw new IllegalArgumentException("maxSpacingScaleSteps must not be negative: " + maxSpacingScaleSteps);
        }
    }

    /** The documented default caps. */
    public static UserDataLimits defaults() {
        return DEFAULTS;
    }

    /** No caps: every document is read as WordPress reads it. */
    public static UserDataLimits none() {
        return NONE;
    }

    /** True when a spacing scale with this many steps is above the cap. */
    boolean spacingScaleStepsAbove(double steps) {
        return maxSpacingScaleSteps > 0 && !(steps <= maxSpacingScaleSteps);
    }
}
