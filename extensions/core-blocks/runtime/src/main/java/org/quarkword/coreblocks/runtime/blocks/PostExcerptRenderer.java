package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.blocksrender.RenderChains.ExcerptOverrides;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.lib.wpformatting.Excerpts;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostSnapshot;

/**
 * {@code core/post-excerpt}, as WordPress's render callback writes it: the excerpt of the post the context's
 * {@code postId} names, {@code <div wrapper><p class="wp-block-post-excerpt__excerpt">excerpt</p></div>}, with an
 * optional more link.
 *
 * <ul>
 *   <li>Nothing is written without a context {@code postId}, or when that id names no post the viewer may read (a
 *       junk id, a draft, another author's private post, a post of another site).
 *   <li>The excerpt is {@code get_the_excerpt} of the post ({@link RenderChains#getExcerpt}) with an excerpt length of
 *       101 words and, when {@code moreText} is not empty as PHP reads it, an empty excerpt more text: WordPress's
 *       literal for a post whose password the visitor has not given, a stored excerpt as it is, else one generated
 *       from the content page the request shows. The generated excerpt drops the blocks an excerpt may not hold
 *       (post content and post excerpt blocks among them), so it never renders itself again. It is then cut with
 *       {@code wp_trim_words} to {@code excerptLength} words with {@code &hellip;}, which strips every tag, a stored
 *       excerpt's included.
 *   <li>The more link, for a non-empty {@code moreText}, is {@code <a class="wp-block-post-excerpt__more-link"
 *       href="P">text</a>}: {@code P} the escaped permalink of the post, the text {@code moreText} through
 *       {@code wp_kses_post}. It follows in a paragraph of its own ({@code wp-block-post-excerpt__more-text}) unless
 *       {@code showMoreOnNewLine} is set and false as PHP reads it; else it follows the excerpt after a space inside
 *       the excerpt's paragraph, and that space is written even without a link.
 *   <li>The wrapper's extra classes are {@code has-text-align-<textAlign>} for the legacy attribute that the type no
 *       longer declares, and {@code has-link-color} when {@code style.elements.link.color.text} is set.
 * </ul>
 */
@ApplicationScoped
public class PostExcerptRenderer implements BlockRenderer {

    static final String NAME = "core/post-excerpt";

    /** The excerpt length WordPress forces while the block reads the excerpt. */
    static final int EXCERPT_LENGTH = 101;

    private final BlockRenders renders;
    private final RenderChains chains;
    private final BlockWrapper wrapper;
    private final LinkBuilder links;
    private final Kses kses = Kses.wordPress();

    @Inject
    public PostExcerptRenderer(BlockRenders renders, RenderChains chains, BlockWrapper wrapper, LinkBuilder links) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.chains = Objects.requireNonNull(chains, "chains");
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
        this.links = Objects.requireNonNull(links, "links");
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
        Optional<PostSnapshot> post = PostReads.contextPost(context, renders.scope());
        if (post.isEmpty()) {
            return "";
        }
        ObjectNode attributes = context.attributes();
        JsonNode moreAttribute = attributes.get("moreText");
        boolean hasMore = PhpValues.truthy(moreAttribute);
        String moreText = hasMore
                ? "<a class=\"wp-block-post-excerpt__more-link\" href=\"" + kses.escUrl(links.post(post.get())) + "\">"
                        + kses.post(PhpValues.phpString(moreAttribute)) + "</a>"
                : "";
        String excerpt = chains.getExcerpt(
                post.get(),
                new ExcerptOverrides(OptionalInt.of(EXCERPT_LENGTH), hasMore ? Optional.of("") : Optional.empty()));
        excerpt = Excerpts.trimWords(excerpt, wordLimit(attributes.get("excerptLength")), Excerpts.DEFAULT_MORE);

        StringBuilder classes = new StringBuilder();
        JsonNode textAlign = attributes.get("textAlign");
        if (textAlign != null && !textAlign.isNull()) {
            classes.append("has-text-align-").append(PhpValues.phpString(textAlign));
        }
        if (PostTitleRenderer.linkColour(attributes.get("style"))) {
            if (!classes.isEmpty()) {
                classes.append(' ');
            }
            classes.append("has-link-color");
        }
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("class", classes.toString());
        StringBuilder html = new StringBuilder("<div ")
                .append(wrapper.attributes(extra))
                .append("><p class=\"wp-block-post-excerpt__excerpt\">")
                .append(excerpt);
        JsonNode newLine = attributes.get("showMoreOnNewLine");
        boolean onNewLine = newLine == null || newLine.isNull() || PhpValues.truthy(newLine);
        if (onNewLine && hasMore) {
            html.append("</p><p class=\"wp-block-post-excerpt__more-text\">")
                    .append(moreText)
                    .append("</p>");
        } else {
            html.append(' ').append(moreText).append("</p>");
        }
        return html.append("</div>").toString();
    }

    /**
     * The word count {@code wp_trim_words} keeps for a prepared {@code excerptLength}, as PHP computes it: the length is
     * cast with {@code (int)}, then the text is split into at most that number plus one pieces and the last piece is
     * dropped when there are more pieces than the number. So {@code -1} and {@code -2} keep all words but the last,
     * and lower numbers keep none. The cast is PHP's: a float loses its fraction toward zero ({@code 2.5} as 2,
     * {@code -0.9} as 0) and wraps modulo 2^64 beyond the integer range ({@code 1e300} as 0), and infinity and NaN are
     * 0; a numeric text is read as its number and saturates at the range's ends ({@code "1e300"} as the largest
     * integer), except an infinite one, which is 0. A length cast to the largest integer stops WordPress's page (adding
     * one leaves the integer range and the split refuses the float); it counts as absent, so the default 55 applies.
     * A value the type's schema refuses never arrives here: its default replaces it.
     */
    static int wordLimit(JsonNode length) {
        if (length == null || length.isNull()) {
            return Excerpts.DEFAULT_WORDS;
        }
        long number;
        if (PhpValues.isInt(length)) {
            number = length.longValue();
        } else if (length.isNumber()) {
            // a JSON integer beyond 64 bits is a float to PHP's json_decode, as is any fraction or exponent
            number = wrappingCast(length.doubleValue());
        } else if (length.isTextual()
                // the schema's numeric-text rule (core's is_numeric); this module's PhpValues has no such test
                && org.quarkword.core.runtime.PhpValues.isNumeric(length.textValue())) {
            number = textCast(length.textValue().strip());
        } else {
            return Excerpts.DEFAULT_WORDS;
        }
        if (number == Long.MAX_VALUE) {
            return Excerpts.DEFAULT_WORDS;
        }
        if (number <= -3) {
            return -3;
        }
        return (int) Math.min(number, Integer.MAX_VALUE - 1L);
    }

    /** PHP's {@code (int)} of a float: 0 when not finite, else truncated toward zero and wrapped modulo 2^64. */
    static long wrappingCast(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return 0;
        }
        return new BigDecimal(value).toBigInteger().longValue();
    }

    /**
     * PHP's {@code (int)} of a numeric text: an integer text (an optional sign and digits) saturating at the integer
     * range's ends; any other number truncated toward zero and saturating, 0 when it is infinite.
     */
    static long textCast(String text) {
        int start = text.startsWith("+") || text.startsWith("-") ? 1 : 0;
        boolean digits = start < text.length();
        for (int i = start; i < text.length() && digits; i++) {
            digits = text.charAt(i) >= '0' && text.charAt(i) <= '9';
        }
        if (digits) {
            BigInteger whole = new BigInteger(text.startsWith("+") ? text.substring(1) : text);
            return whole.max(BigInteger.valueOf(Long.MIN_VALUE))
                    .min(BigInteger.valueOf(Long.MAX_VALUE))
                    .longValue();
        }
        double value = PhpValues.toDouble(text);
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return 0;
        }
        // a cast in Java saturates at the range's ends and truncates toward zero, as PHP's does for a numeric text
        return (long) value;
    }
}
