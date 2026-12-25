package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.lib.wpformatting.ReadingTime;
import org.quarkword.lib.wpformatting.WordCountType;
import org.quarkword.posts.PostSnapshot;

/**
 * {@code core/post-time-to-read}, as WordPress's render callback writes it: {@code <div wrapper>text</div>}, where the
 * text is the time it takes to read the shown content, or its word count.
 *
 * <ul>
 *   <li>Nothing is written without a context {@code postId}, or without a global post ({@link PostReads#globalPost}).
 *       The context's post is only a gate.
 *   <li>The text counted is {@code get_the_content()} without a post ({@link RenderChains#getTheContent()}): the
 *       content page of the post data's post (the global post, except after a post loop nested in a loop item, where
 *       it is the main query's current post), the more tag as the query that set it up decides it, or the global
 *       post's password form while its password is required. It is counted with the time-to-read counter
 *       ({@link ReadingTime#count}) in the site's word count type, {@code words} for English.
 *   <li>{@code displayMode} {@code time} (the default) writes minutes at {@code averageReadingSpeed} words a minute
 *       (189 by default): with a truthy {@code displayAsRange} (the default) {@code min\u2013max minutes}, where the
 *       bounds are the minutes times 0.8 and times 1.2, and the upper bound is one more than the lower when both are
 *       equal; otherwise {@code n minute} or {@code n minutes}. Each number is rounded half away from zero, cast with
 *       PHP's {@code (int)} (a value beyond the integer range wraps, an infinite one is 0) and raised to at least 1,
 *       and is written without a thousands separator. A speed PHP reads as zero ({@code 0}, {@code 0.0}, {@code "0"},
 *       or a number too small for a double) counts as absent, so the default applies; WordPress stops the page with a
 *       division by zero. A negative speed gives negative minutes, raised to 1.
 *   <li>{@code displayMode} {@code words} writes {@code n word} or {@code n words} ({@code n character(s)} under a
 *       character count type), the number with a thousands separator. Any other mode writes an empty {@code <div>}.
 *   <li>The wrapper's extra class is {@code has-text-align-<textAlign>} for the legacy attribute the type no longer
 *       declares, when it is not empty as PHP reads it.
 * </ul>
 */
@ApplicationScoped
public class PostTimeToReadRenderer implements BlockRenderer {

    static final String NAME = "core/post-time-to-read";

    /** The reading speed WordPress assumes, in words a minute. */
    static final double DEFAULT_SPEED = 189;

    /** The site's word count type as its locale names it: English counts words. */
    static final String WORD_COUNT_TYPE = "words";

    private final BlockRenders renders;
    private final RenderChains chains;
    private final BlockWrapper wrapper;

    @Inject
    public PostTimeToReadRenderer(BlockRenders renders, RenderChains chains, BlockWrapper wrapper) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.chains = Objects.requireNonNull(chains, "chains");
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        if (!PostReads.hasContextPostId(context)) {
            return "";
        }
        Optional<PostSnapshot> global = PostReads.globalPost(renders.scope());
        if (global.isEmpty()) {
            return "";
        }
        ObjectNode attributes = context.attributes();
        JsonNode modeAttribute = attributes.get("displayMode");
        String mode = modeAttribute != null && modeAttribute.isTextual() ? modeAttribute.textValue() : "time";
        String text = "";
        if (mode.equals("time") || mode.equals("words")) {
            WordCountType type = countType(WORD_COUNT_TYPE);
            int count = ReadingTime.count(chains.getTheContent(), type);
            text = mode.equals("words")
                    ? countText(count, type)
                    : timeText(
                            count,
                            speed(attributes.get("averageReadingSpeed")),
                            isRange(attributes.get("displayAsRange")));
        }
        Map<String, Object> extra = new LinkedHashMap<>();
        JsonNode textAlign = attributes.get("textAlign");
        if (PhpValues.truthy(textAlign)) {
            extra.put("class", "has-text-align-" + PhpValues.phpString(textAlign));
        }
        return "<div " + wrapper.attributes(extra) + ">" + text + "</div>";
    }

    /**
     * The block's reading of a locale's word count type name: {@code characters_excluding_spaces} and
     * {@code characters_including_spaces} exactly are the character types, and any other name counts words. (This is
     * narrower than {@link WordCountType#fromWordPress}, which {@code wp_trim_words} uses.)
     */
    static WordCountType countType(String name) {
        return switch (name) {
            case "characters_excluding_spaces" -> WordCountType.CHARACTERS_EXCLUDING_SPACES;
            case "characters_including_spaces" -> WordCountType.CHARACTERS_INCLUDING_SPACES;
            default -> WordCountType.WORDS;
        };
    }

    /** {@code displayAsRange} as PHP reads it; absent or null is the default, true. */
    static boolean isRange(JsonNode value) {
        return value == null || value.isNull() || PhpValues.truthy(value);
    }

    /**
     * The prepared {@code averageReadingSpeed} as the number PHP divides by: an integer or a float as it is, a numeric
     * text by its number. A value PHP reads as zero, and any value that is not a number (which the type's schema
     * replaces by the default before it gets here), is the default 189.
     */
    static double speed(JsonNode value) {
        double speed;
        if (value == null || value.isNull()) {
            speed = DEFAULT_SPEED;
        } else if (value.isNumber()) {
            speed = value.doubleValue();
        } else if (value.isTextual() && org.quarkword.core.runtime.PhpValues.isNumeric(value.textValue())) {
            speed = PhpValues.toDouble(value.textValue());
        } else {
            speed = DEFAULT_SPEED;
        }
        return speed == 0 ? DEFAULT_SPEED : speed;
    }

    /** The time text for {@code words} at {@code speed}: a range of minutes, or the minutes alone. */
    static String timeText(int words, double speed, boolean range) {
        if (!range) {
            long minutes = minutes(words, speed, 1);
            return minutes + (minutes == 1 ? " minute" : " minutes");
        }
        long low = minutes(words, speed, 0.8);
        long high = minutes(words, speed, 1.2);
        if (low == high) {
            // the cast never gives the largest integer (an odd number) from a float beyond 2^53, so this cannot
            // overflow
            high = low + 1;
        }
        return low + "\u2013" + high + " minutes";
    }

    /**
     * The minutes for {@code words} at {@code speed} times {@code factor}, as PHP computes them: the words divided by
     * the speed, times the factor, rounded half away from zero, cast with {@code (int)} (wrapped modulo 2^64 beyond the
     * integer range, 0 when not finite), and at least 1.
     */
    static long minutes(int words, double speed, double factor) {
        double value = words / speed * factor;
        return Math.max(1, PostExcerptRenderer.wrappingCast(roundHalfAwayFromZero(value)));
    }

    /** PHP's {@code round} to an integer: half away from zero; not finite values are kept. */
    static double roundHalfAwayFromZero(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return value;
        }
        double magnitude = Math.abs(value);
        double whole = Math.floor(magnitude);
        if (magnitude - whole >= 0.5) {
            whole += 1;
        }
        return Math.copySign(whole, value);
    }

    /**
     * The count text: {@code n word(s)}, or {@code n character(s)} for a character type, with a thousands separator.
     */
    static String countText(int count, WordCountType type) {
        String number = thousands(count);
        if (type == WordCountType.WORDS) {
            return number + (count == 1 ? " word" : " words");
        }
        return number + (count == 1 ? " character" : " characters");
    }

    /** English {@code number_format_i18n} of a count: a comma between each group of three digits. */
    static String thousands(long count) {
        String digits = Long.toString(Math.abs(count));
        StringBuilder out = new StringBuilder(digits.length() + digits.length() / 3 + 1);
        if (count < 0) {
            out.append('-');
        }
        int head = digits.length() % 3;
        if (head == 0) {
            head = 3;
        }
        out.append(digits, 0, head);
        for (int i = head; i < digits.length(); i += 3) {
            out.append(',').append(digits, i, i + 3);
        }
        return out.toString();
    }
}
