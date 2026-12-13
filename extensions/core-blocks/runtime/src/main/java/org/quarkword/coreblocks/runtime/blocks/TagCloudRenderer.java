package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.security.ForbiddenException;
import io.quarkus.security.UnauthorizedException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostException;
import org.quarkword.taxonomy.Taxonomies;
import org.quarkword.taxonomy.TermException;
import org.quarkword.taxonomy.TermOrder;
import org.quarkword.taxonomy.TermQuery;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;

/**
 * {@code core/tag-cloud}, as WordPress's render callback writes it from {@code wp_tag_cloud}:
 *
 * <ul>
 *   <li>The {@code numberOfTags} most used terms of the {@code taxonomy} attribute ({@code post_tag} by default; 45
 *       terms by default, 1 to 100 as the block type allows, read as PHP's integer cast reads them), empty terms
 *       hidden (an empty category stays while a category below it has posts), then sorted by name in PHP's natural
 *       order, ignoring the case of A to Z. Counts are the stored counts of published posts, whoever views. A
 *       format's name is its label. Terms are read as the viewer may read them: a taxonomy the viewer may not read
 *       shows none (D61).
 *   <li>Each term is a link {@code <a href class="tag-cloud-link tag-link-<id> tag-link-position-<n>" style="font-size:
 *       <size><unit>;" aria-label="<name> (<count> items)">}, its name escaped, with {@code showTagCounts} a
 *       {@code <span class="tag-link-count"> (<count>)</span>} inside; the links are joined by a line feed inside
 *       {@code <p wrapper>}.
 *   <li>Sizes go from {@code smallestFontSize} to {@code largestFontSize} (PHP's float of each text), by the rounded
 *       hundredfold logarithm of each count plus one, written as PHP writes a float; the unit is the letters (or
 *       {@code %}) ending {@code smallestFontSize} after its digits and dots, else {@code pt}. A
 *       {@code smallestFontSize} whose unit is longer than {@value #MAX_UNIT} letters counts as absent (D65).
 *   <li>Without terms (none, an unknown taxonomy, or one the viewer may not read) the block writes nothing, and, in a
 *       REST request, {@code <p wrapper>There&#8217;s no content to show here yet.</p>}.
 * </ul>
 */
@ApplicationScoped
public class TagCloudRenderer implements BlockRenderer {

    static final String NAME = "core/tag-cloud";

    /** The longest {@code smallestFontSize} unit followed; a longer one counts as no {@code smallestFontSize}. */
    static final int MAX_UNIT = 100;

    /** WordPress's number of terms when the block saves none. */
    private static final int DEFAULT_NUMBER = 45;

    private static final Kses KSES = Kses.wordPress();

    private final BlockRenders renders;
    private final BlockWrapper wrapper;
    private final Terms terms;
    private final Taxonomies taxonomies;
    private final LinkBuilder links;

    @Inject
    public TagCloudRenderer(
            BlockRenders renders, BlockWrapper wrapper, Terms terms, Taxonomies taxonomies, LinkBuilder links) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
        this.terms = Objects.requireNonNull(terms, "terms");
        this.taxonomies = Objects.requireNonNull(taxonomies, "taxonomies");
        this.links = Objects.requireNonNull(links, "links");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        ObjectNode attributes = context.attributes();
        String taxonomy = text(attributes.get("taxonomy"), "post_tag");
        String smallest = text(attributes.get("smallestFontSize"), "8pt");
        String unit = unit(smallest);
        if (unit != null && unit.length() > MAX_UNIT) {
            // a saved unit repeated in every link: as if none was saved
            smallest = "8pt";
            unit = "pt";
        }
        List<TermSnapshot> found = read(taxonomy, number(attributes.get("numberOfTags")));
        if (found.isEmpty()) {
            return renders.scope().renderContext().servingRest()
                    ? "<p " + wrapper.attributes() + ">There&#8217;s no content to show here yet.</p>"
                    : "";
        }
        String cloud = cloud(
                found,
                PhpValues.toDouble(smallest),
                PhpValues.toDouble(text(attributes.get("largestFontSize"), "22pt")),
                unit == null ? "pt" : unit,
                PhpValues.truthy(attributes.get("showTagCounts")));
        return "<p " + wrapper.attributes() + ">" + cloud + "</p>";
    }

    /**
     * The links of {@code tags}: sorted by name, sized between {@code smallest} and {@code largest} by their counts'
     * rounded hundredfold logarithms, as WordPress's {@code wp_generate_tag_cloud} sizes them.
     */
    private String cloud(List<TermSnapshot> tags, double smallest, double largest, String unit, boolean showCounts) {
        List<TermSnapshot> sorted = new ArrayList<>(tags);
        // a stable sort: names PHP sees as equal keep the count order
        sorted.sort(Comparator.comparing(TermSnapshot::name, TagCloudRenderer::naturalCaseInsensitive));
        double[] scaled = new double[sorted.size()];
        double min = Double.POSITIVE_INFINITY;
        double max = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < scaled.length; i++) {
            scaled[i] = scaled(sorted.get(i).count());
            min = Math.min(min, scaled[i]);
            max = Math.max(max, scaled[i]);
        }
        double spread = max - min;
        if (spread <= 0) {
            spread = 1;
        }
        double fontSpread = largest - smallest;
        if (fontSpread < 0) {
            fontSpread = 1;
        }
        double fontStep = fontSpread / spread;
        StringBuilder out = new StringBuilder(sorted.size() * 200);
        for (int i = 0; i < sorted.size(); i++) {
            TermSnapshot tag = sorted.get(i);
            String name = Kses.escAttr(tag.name());
            double size = smallest + (scaled[i] - min) * fontStep;
            if (i > 0) {
                out.append('\n');
            }
            out.append("<a href=\"")
                    .append(KSES.escUrl(TermNameRenderer.link(links, tag)))
                    .append("\" class=\"tag-cloud-link tag-link-")
                    .append(tag.id().value())
                    .append(" tag-link-position-")
                    .append(i + 1)
                    .append("\" style=\"font-size: ")
                    .append(Kses.escAttr(PhpValues.floatString(size) + unit))
                    .append(";\" aria-label=\"")
                    .append(Kses.escAttr(tag.name() + " (" + items(tag.count()) + ")"))
                    .append("\">")
                    .append(name);
            if (showCounts) {
                out.append("<span class=\"tag-link-count\"> (")
                        .append(tag.count())
                        .append(")</span>");
            }
            out.append("</a>");
        }
        return out.toString();
    }

    /**
     * The terms the cloud shows: the {@code number} most used of {@code taxonomy}, empty ones hidden; none for a
     * taxonomy that is not registered or that the viewer may not read.
     */
    private List<TermSnapshot> read(String taxonomy, int number) {
        if (taxonomies.find(taxonomy).isEmpty()) {
            return List.of();
        }
        TermQuery query = TermQuery.builder()
                .taxonomies(taxonomy)
                .orderBy(TermOrder.COUNT)
                .order("DESC")
                .number(number)
                .build();
        try {
            List<TermSnapshot> found = terms.query(query);
            if (!taxonomy.equals("post_format")) {
                return found;
            }
            // a format's name is its label, as WordPress reads format terms
            return found.stream()
                    .map(term -> new TermSnapshot(
                            term.id(),
                            term.site(),
                            term.taxonomy(),
                            PostTermsRenderer.name(taxonomy, term),
                            term.slug(),
                            term.description(),
                            term.parent(),
                            term.count(),
                            term.version()))
                    .toList();
        } catch (UnauthorizedException | ForbiddenException | TermException | PostException refused) {
            return List.of();
        }
    }

    /**
     * The prepared {@code numberOfTags} as PHP's integer cast reads it ({@code "1e1"} is 10, {@code 2.5} is 2); the
     * default 45 when absent or outside the 1 to 100 the block type allows.
     */
    static int number(JsonNode value) {
        if (value == null || value.isNull()) {
            return DEFAULT_NUMBER;
        }
        long number = PhpValues.toLong(value);
        return number < 1 || number > 100 ? DEFAULT_NUMBER : (int) number;
    }

    /** A prepared text attribute, or {@code fallback} when it is absent or not a text. */
    private static String text(JsonNode value, String fallback) {
        return value != null && value.isTextual() ? value.textValue() : fallback;
    }

    /**
     * The unit of a font size text, as WordPress's {@code /^[0-9.]+(?P<unit>[a-z%]+)$/i} finds it: after one or more
     * digits and dots, one or more ASCII letters or {@code %} to the end of the text or to a line feed that ends it;
     * null when the text has no such form.
     */
    static String unit(String text) {
        int end = text.length();
        if (end > 0 && text.charAt(end - 1) == '\n') {
            end--;
        }
        int i = 0;
        while (i < end && (isDigit(text.charAt(i)) || text.charAt(i) == '.')) {
            i++;
        }
        if (i == 0) {
            return null;
        }
        int j = i;
        while (j < end && isUnitCharacter(text.charAt(j))) {
            j++;
        }
        return j == i || j != end ? null : text.substring(i, end);
    }

    /** WordPress's scale of a count: the hundredfold logarithm of the count plus one, rounded. */
    static double scaled(long count) {
        return Math.round(Math.log10(count + 1.0) * 100);
    }

    /** The count text of an aria label: {@code 1 item}, else {@code <count> items} with a thousands separator. */
    static String items(long count) {
        return PostTimeToReadRenderer.thousands(count) + (count == 1 ? " item" : " items");
    }

    /**
     * PHP's {@code strnatcasecmp} over the UTF-8 bytes of two texts: runs of digits compare as numbers (leading zeros
     * once skipped at the start, a run starting with 0 compared digit by digit), white space is skipped, the letters a
     * to z compare as A to Z, and other bytes by value; an empty text comes first.
     */
    static int naturalCaseInsensitive(String left, String right) {
        byte[] a = left.getBytes(StandardCharsets.UTF_8);
        byte[] b = right.getBytes(StandardCharsets.UTF_8);
        if (a.length == 0 || b.length == 0) {
            return Integer.compare(a.length, b.length);
        }
        int ap = 0;
        int bp = 0;
        boolean leading = true;
        while (true) {
            int ca = at(a, ap);
            int cb = at(b, bp);
            while (leading && ca == '0' && ap + 1 < a.length && isDigit(at(a, ap + 1))) {
                ca = at(a, ++ap);
            }
            while (leading && cb == '0' && bp + 1 < b.length && isDigit(at(b, bp + 1))) {
                cb = at(b, ++bp);
            }
            leading = false;
            while (isSpace(ca)) {
                ca = at(a, ++ap);
            }
            while (isSpace(cb)) {
                cb = at(b, ++bp);
            }
            if (isDigit(ca) && isDigit(cb)) {
                int[] positions = {ap, bp};
                int result = ca == '0' || cb == '0' ? leftAligned(a, b, positions) : rightAligned(a, b, positions);
                ap = positions[0];
                bp = positions[1];
                if (result != 0) {
                    return result;
                }
                if (ap == a.length && bp == b.length) {
                    return 0;
                }
                if (ap == a.length) {
                    return -1;
                }
                if (bp == b.length) {
                    return 1;
                }
                ca = at(a, ap);
                cb = at(b, bp);
            }
            ca = upper(ca);
            cb = upper(cb);
            if (ca != cb) {
                return ca < cb ? -1 : 1;
            }
            ap++;
            bp++;
            if (ap >= a.length && bp >= b.length) {
                return 0;
            }
            if (ap >= a.length) {
                return -1;
            }
            if (bp >= b.length) {
                return 1;
            }
        }
    }

    /** Two runs of digits as fractions: the first digit that differs decides, then the shorter run comes first. */
    private static int leftAligned(byte[] a, byte[] b, int[] positions) {
        for (; ; positions[0]++, positions[1]++) {
            boolean aEnds = !isDigit(at(a, positions[0]));
            boolean bEnds = !isDigit(at(b, positions[1]));
            if (aEnds || bEnds) {
                return aEnds == bEnds ? 0 : aEnds ? -1 : 1;
            }
            int difference = at(a, positions[0]) - at(b, positions[1]);
            if (difference != 0) {
                return difference < 0 ? -1 : 1;
            }
        }
    }

    /** Two runs of digits as integers: the longer run is larger, else the first digit that differs decides. */
    private static int rightAligned(byte[] a, byte[] b, int[] positions) {
        int bias = 0;
        for (; ; positions[0]++, positions[1]++) {
            boolean aEnds = !isDigit(at(a, positions[0]));
            boolean bEnds = !isDigit(at(b, positions[1]));
            if (aEnds || bEnds) {
                return aEnds == bEnds ? bias : aEnds ? -1 : 1;
            }
            int difference = at(a, positions[0]) - at(b, positions[1]);
            if (bias == 0 && difference != 0) {
                bias = difference < 0 ? -1 : 1;
            }
        }
    }

    /** The byte at {@code i}, 0 past the end (PHP's strings end with a NUL). */
    private static int at(byte[] text, int i) {
        return i < text.length ? text[i] & 0xFF : 0;
    }

    private static boolean isDigit(int c) {
        return c >= '0' && c <= '9';
    }

    /** C's {@code isspace}: space, tab, line feed, vertical tab, form feed, carriage return. */
    private static boolean isSpace(int c) {
        return c == ' ' || (c >= '\t' && c <= '\r');
    }

    private static int upper(int c) {
        return c >= 'a' && c <= 'z' ? c - ('a' - 'A') : c;
    }

    private static boolean isUnitCharacter(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || c == '%';
    }
}
