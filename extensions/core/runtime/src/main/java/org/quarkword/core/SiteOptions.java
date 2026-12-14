package org.quarkword.core;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Optional;
import org.quarkword.core.runtime.PhpValues;

/**
 * The options of one site, read through a per-request cache: all autoloaded options are read together the first time
 * one is needed. Names are trimmed the way WordPress trims them. Values are copies.
 */
public interface SiteOptions {

    Optional<JsonNode> get(String name);

    /**
     * A text, number or boolean value as PHP converts it to a string ({@code true} is "1", {@code false} is "",
     * {@code 5.0} is "5"); otherwise {@code fallback}.
     */
    String string(String name, String fallback);

    /** An integral number, or a text holding a decimal integer; otherwise {@code fallback}. */
    long number(String name, long fallback);

    /**
     * The value as PHP's {@code (int)} casts it ({@link PhpValues#toLong}): a text by its leading number
     * ({@code "12abc"} is 12, {@code "abc"} and {@code ""} are 0, {@code "1e2"} is 100), a float truncated, true 1;
     * {@code fallback} when the option does not exist.
     */
    default long integer(String name, long fallback) {
        return get(name).map(PhpValues::toLong).orElse(fallback);
    }

    /**
     * Truthiness as WordPress code sees option values: false for {@code false}, {@code 0}, {@code ""}, {@code "0"} and
     * empty arrays or objects, true for other values; {@code fallback} when the option does not exist.
     */
    boolean flag(String name, boolean fallback);
}
