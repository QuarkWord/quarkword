package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderPost;
import org.quarkword.coreblocks.PostThumbnails;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.lib.wpkses.Kses;

/**
 * {@code core/cover}, as WordPress's render callback writes it:
 *
 * <ul>
 *   <li>A {@code backgroundType} of {@code embed-video} with a {@code url} PHP reads as true gets its embedded video
 *       background ({@link CoverEmbed}).
 *   <li>A {@code backgroundType} of {@code image} with a {@code useFeaturedImage} PHP reads as true shows the current
 *       post's featured image ({@link PostThumbnails}, the post as the viewer reads it), inserted right before the
 *       first {@code <div} tag text (in lower case, followed by no letter, digit or {@code _}) whose text up to its
 *       first {@code >} holds {@code wp-block-cover__inner-container} followed by white space, {@code |} or
 *       {@code "}, as WordPress's pattern finds it, wherever its class is. Without such a tag nothing is inserted.
 *       <ul>
 *         <li>Without {@code hasParallax} and {@code isRepeated}: the thumbnail's {@code <img>} at {@code sizeSlug}
 *             (else {@code post-thumbnail}) with the class {@code wp-block-cover__image-background},
 *             {@code data-object-fit="cover"} and, with a focal point, {@code data-object-position} and
 *             {@code style="object-position:<x>% <y>%;"}; nothing without a thumbnail.
 *         <li>With either: a {@code div} with the thumbnail's alternative text (tags stripped, trimmed) as
 *             {@code aria-label} and {@code role="img"} when PHP reads it as true, the classes
 *             {@code wp-block-cover__image-background wp-image-<id>}, {@code has-parallax} and {@code is-repeated},
 *             and {@code style="background-position:<x>% <y>%;background-image:url(<url>);"} ({@code 50% 50%}
 *             without a focal point), the URL at {@code sizeSlug} (else the full size); the content as saved when
 *             the thumbnail has no URL.
 *       </ul>
 *       A focal point coordinate is PHP's {@code round(<value> * 100)}: a missing one counts 0, a number, a boolean
 *       and a text starting with a number count as PHP reads them, as in WordPress. A coordinate that is a list, an
 *       object or a text starting with no number counts as no focal point at all (WordPress stops the page with a
 *       {@code TypeError}).
 * </ul>
 *
 * The insertion is made only where the markup stays well-formed: at a {@code div} tag, or inside an HTML comment, as
 * WordPress inserts it there too. A match inside another tag's attribute, the text of a special element or another
 * kind of comment is passed over for the next one; WordPress inserts at the first match wherever it lies.
 */
@ApplicationScoped
public class CoverRenderer implements BlockRenderer {

    static final String NAME = "core/cover";

    static final String INNER = "wp-block-cover__inner-container";

    private static final String DIV = "<div";

    private final BlockRenders renders;
    private final PostThumbnails thumbnails;
    private final CoverEmbed embed;

    @Inject
    public CoverRenderer(BlockRenders renders, PostThumbnails thumbnails, CoverEmbed embed) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.thumbnails = Objects.requireNonNull(thumbnails, "thumbnails");
        this.embed = Objects.requireNonNull(embed, "embed");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        String content = context.content();
        JsonNode attributes = context.attributes();
        String type = text(attributes.get("backgroundType"));
        JsonNode url = attributes.get("url");
        if ("embed-video".equals(type) && url != null && url.isTextual() && PhpValues.truthy(url)) {
            return embed.apply(content, url.textValue());
        }
        if (!"image".equals(type) || !PhpValues.truthy(attributes.get("useFeaturedImage"))) {
            return content;
        }
        Optional<RenderPost> current = renders.scope().currentPost();
        if (current.isEmpty()) {
            return content;
        }
        PostId post = current.get().id();
        Optional<String> position = focalPosition(attributes.get("focalPoint"));
        String sizeSlug = text(attributes.get("sizeSlug"));
        String image;
        if (!PhpValues.truthy(attributes.get("hasParallax")) && !PhpValues.truthy(attributes.get("isRepeated"))) {
            Map<String, String> attr = new LinkedHashMap<>();
            attr.put("class", "wp-block-cover__image-background");
            attr.put("data-object-fit", "cover");
            position.ifPresent(value -> {
                attr.put("data-object-position", value);
                attr.put("style", "object-position:" + value + ";");
            });
            image = thumbnails.html(post, sizeSlug == null ? "post-thumbnail" : sizeSlug, attr);
        } else {
            Optional<String> source = thumbnails.url(post, sizeSlug == null ? "full" : sizeSlug);
            if (source.isEmpty()) {
                return content;
            }
            image = backgroundDiv(
                    thumbnails.thumbnailId(post),
                    phpTrim(Kses.stripTags(thumbnails.alt(post))),
                    PhpValues.truthy(attributes.get("hasParallax")),
                    PhpValues.truthy(attributes.get("isRepeated")),
                    position.orElse("50% 50%"),
                    source.get());
        }
        int at = innerContainer(content);
        return at < 0 ? content : content.substring(0, at) + image + content.substring(at);
    }

    /** The parallax or repeated background: an empty {@code div} built as WordPress builds it. */
    private static String backgroundDiv(
            long id, String alt, boolean parallax, boolean repeated, String position, String url) {
        HtmlTagProcessor processor = new HtmlTagProcessor("<div></div>");
        processor.nextTag();
        if (!alt.isEmpty() && !alt.equals("0")) {
            processor.setAttribute("aria-label", alt);
            processor.setAttribute("role", "img");
        }
        String classes = "wp-block-cover__image-background wp-image-" + id;
        if (parallax) {
            classes += " has-parallax";
        }
        if (repeated) {
            classes += " is-repeated";
        }
        processor.setAttribute("class", classes);
        processor.setAttribute(
                "style",
                "background-position:" + position + ";background-image:url("
                        + Kses.wordPress().escUrl(url) + ");");
        return processor.getUpdatedHtml();
    }

    /**
     * {@code <x>% <y>%} from a focal point, each PHP's {@code round(<coordinate> * 100)} written as PHP writes a float;
     * empty without a focal point (no object or list saved) and when a coordinate is one PHP cannot multiply.
     */
    static Optional<String> focalPosition(JsonNode focalPoint) {
        if (focalPoint == null || !focalPoint.isContainerNode()) {
            return Optional.empty();
        }
        Double x = percent(focalPoint.get("x"));
        Double y = percent(focalPoint.get("y"));
        if (x == null || y == null) {
            return Optional.empty();
        }
        return Optional.of(PhpValues.floatString(x) + "% " + PhpValues.floatString(y) + "%");
    }

    /**
     * PHP's {@code round(<value> * 100)}, rounding half away from zero; null for a value PHP cannot multiply (a list,
     * an object, a text that starts with no number). A missing value and null count 0, a boolean 1 or 0, an integer
     * as an integer while the product fits, a text by its leading number.
     */
    static Double percent(JsonNode value) {
        if (value == null || value.isNull() || value.isMissingNode()) {
            return 0.0;
        }
        if (value.isBoolean()) {
            return value.booleanValue() ? 100.0 : 0.0;
        }
        if (value.isIntegralNumber() && value.canConvertToLong()) {
            return round(product(value.longValue()));
        }
        if (value.isNumber()) {
            return round(value.doubleValue() * 100);
        }
        if (value.isTextual()) {
            String text = value.textValue();
            int length = leadingNumber(text);
            if (length < 0) {
                return null;
            }
            String number = text.substring(0, length).strip();
            if (isInteger(number)) {
                try {
                    return round(product(Long.parseLong(number)));
                } catch (NumberFormatException e) {
                    // beyond a long: PHP reads it as a float
                }
            }
            return round(PhpValues.toDouble(number) * 100);
        }
        return null;
    }

    /** PHP's {@code <int> * 100}: exact while it fits, else the product of the floats. */
    private static double product(long value) {
        try {
            return (double) Math.multiplyExact(value, 100L);
        } catch (ArithmeticException e) {
            return (double) value * 100;
        }
    }

    /** PHP 8.4's {@code round(value)}: to the nearest integer, halves away from zero. */
    static double round(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return value;
        }
        double magnitude = Math.abs(value);
        double floor = Math.floor(magnitude);
        double rounded = magnitude - floor >= 0.5 ? floor + 1 : floor;
        return Math.copySign(rounded, value);
    }

    /**
     * The length of the number a PHP numeric or leading-numeric text starts with (white space, an optional sign,
     * digits with an optional fraction, an optional exponent), the leading white space included; -1 when it starts
     * with none.
     */
    static int leadingNumber(String text) {
        int length = text.length();
        int i = 0;
        while (i < length && isPhpWhitespace(text.charAt(i))) {
            i++;
        }
        if (i < length && (text.charAt(i) == '+' || text.charAt(i) == '-')) {
            i++;
        }
        int digits = 0;
        while (i < length && isDigit(text.charAt(i))) {
            i++;
            digits++;
        }
        if (i < length && text.charAt(i) == '.') {
            int fraction = 0;
            int j = i + 1;
            while (j < length && isDigit(text.charAt(j))) {
                j++;
                fraction++;
            }
            if (digits + fraction > 0) {
                i = j;
                digits += fraction;
            }
        }
        if (digits == 0) {
            return -1;
        }
        if (i < length && (text.charAt(i) == 'e' || text.charAt(i) == 'E')) {
            int j = i + 1;
            if (j < length && (text.charAt(j) == '+' || text.charAt(j) == '-')) {
                j++;
            }
            int start = j;
            while (j < length && isDigit(text.charAt(j))) {
                j++;
            }
            if (j > start) {
                i = j;
            }
        }
        return i;
    }

    private static boolean isInteger(String number) {
        int start = number.startsWith("+") || number.startsWith("-") ? 1 : 0;
        if (start == number.length()) {
            return false;
        }
        for (int i = start; i < number.length(); i++) {
            if (!isDigit(number.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    /**
     * Where WordPress's pattern for the inner container starts, among the places where the markup stays well-formed;
     * -1 when there is none.
     */
    static int innerContainer(String content) {
        TokenPositions positions = null;
        int from = 0;
        int lastClose = -1;
        // the next occurrence of the name and of a following character that ends it, each searched once
        int name = -2;
        while (true) {
            int start = content.indexOf(DIV, from);
            if (start < 0) {
                return -1;
            }
            from = start + 1;
            int next = start + DIV.length();
            if (next >= content.length()) {
                return -1;
            }
            char c = content.charAt(next);
            if (CoverEmbed.isWord(c) || c == '>') {
                continue;
            }
            int close = content.indexOf('>', next);
            if (close < 0) {
                return -1;
            }
            if (close == lastClose) {
                // a later start inside tag text an earlier one searched without a match finds none either
                continue;
            }
            lastClose = close;
            boolean found = false;
            while (true) {
                if (name < next + 1) {
                    name = content.indexOf(INNER, next + 1);
                    if (name < 0) {
                        return -1;
                    }
                }
                int after = name + INNER.length();
                if (after >= close) {
                    break;
                }
                char following = content.charAt(after);
                if (CoverEmbed.isSpace(following) || following == '|' || following == '"') {
                    found = true;
                    break;
                }
                name = content.indexOf(INNER, name + 1);
                if (name < 0) {
                    return -1;
                }
            }
            if (!found) {
                continue;
            }
            if (positions == null) {
                positions = new TokenPositions(content);
            }
            if (positions.kind(start) != TokenPositions.Kind.OTHER) {
                return start;
            }
            // passed over: a later start inside the same tag text may still match
            lastClose = -1;
        }
    }

    private static String text(JsonNode value) {
        return value != null && value.isTextual() ? value.textValue() : null;
    }

    private static String phpTrim(String text) {
        int start = 0;
        int end = text.length();
        while (start < end && isTrimmed(text.charAt(start))) {
            start++;
        }
        while (end > start && isTrimmed(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(start, end);
    }

    /** PHP's {@code trim} characters: space, tab, line feed, carriage return, NUL and vertical tab. */
    private static boolean isTrimmed(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\u0000' || c == '\u000B';
    }

    private static boolean isPhpWhitespace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\u000B' || c == '\f';
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }
}
