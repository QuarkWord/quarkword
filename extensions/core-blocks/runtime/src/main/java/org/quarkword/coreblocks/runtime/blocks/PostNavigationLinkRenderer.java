package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.core.SiteContext;
import org.quarkword.lib.phpdate.DateLocale;
import org.quarkword.lib.phpdate.SiteZone;
import org.quarkword.lib.phpdate.WpDates;
import org.quarkword.lib.phpdate.WpTimezone;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.AdjacentPosts;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostSnapshot;

/**
 * {@code core/post-navigation-link}, as WordPress's render callback writes it with {@code get_adjacent_post_link}:
 * {@code <div wrapper>link</div>}, the link to the post before ({@code type} {@code previous}) or after ({@code next},
 * the default) the global post.
 *
 * <ul>
 *   <li>Nothing is written outside a singular request, or for a {@code type} other than {@code next} and
 *       {@code previous}. The wrapper is written even when there is no adjacent post.
 *   <li>The adjacent post is {@link AdjacentPosts#adjacent} of the global post ({@link PostReads#globalPost}), among
 *       the posts of its type the viewer may see, in the same term of {@code taxonomy} when that is not empty as PHP
 *       reads it ({@code category} otherwise, with no term condition). On an attachment's page the previous post is the
 *       attachment's parent, as the viewer may read it, or the attachment itself when it has none.
 *   <li>The link is {@code <a href="permalink" rel="prev|next">text</a>}: the permalink is not escaped, as WordPress
 *       writes it. The text is {@code Next} or {@code Previous}, or the {@code label} as saved (not escaped: its kses
 *       happened when it was saved), or with {@code showTitle} the adjacent post's title. With {@code showTitle} and
 *       {@code linkLabel} it is a label span ({@code Next:} or {@code Previous:} without a label) and a title span;
 *       with {@code showTitle} alone a label is written before the link, through {@code wp_kses_post}. In the text,
 *       {@code %title} is the title ({@code Next Post} or {@code Previous Post} when it is empty as PHP reads it)
 *       through the {@code the_title} filters without a {@code Protected: } or {@code Private: } prefix, then
 *       {@code %date} its date in the {@code date_format} option. A link its placeholders would grow beyond
 *       {@link #limit} is left out, so the wrapper is written empty.
 *   <li>An {@code arrow} of {@code arrow} (\u2192, \u2190) or {@code chevron} (\u00bb, \u00ab) is written after a next
 *       link or before a previous one, and takes the place of a label written before the link. Any other arrow adds
 *       none.
 *   <li>The wrapper's extra classes are {@code post-navigation-link-<type>}, then {@code has-text-align-<textAlign>}
 *       for the legacy attribute (which the type no longer declares) when it is set.
 * </ul>
 */
@ApplicationScoped
public class PostNavigationLinkRenderer implements BlockRenderer {

    static final String NAME = "core/post-navigation-link";

    /** The taxonomy {@code get_adjacent_post} checks when the block asks for no term. */
    private static final String DEFAULT_TAXONOMY = "category";

    /** How many times its input a link may grow to through its placeholders. */
    static final long GROWTH = 16;

    /** The characters a link may hold beyond {@link #GROWTH} times its input. */
    static final long ALLOWANCE = 65_536;

    private final BlockRenders renders;
    private final RenderChains chains;
    private final BlockWrapper wrapper;
    private final LinkBuilder links;
    private final AdjacentPosts adjacent;
    private final SiteContext site;
    private final Kses kses = Kses.wordPress();

    @Inject
    public PostNavigationLinkRenderer(
            BlockRenders renders,
            RenderChains chains,
            BlockWrapper wrapper,
            LinkBuilder links,
            AdjacentPosts adjacent,
            SiteContext site) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.chains = Objects.requireNonNull(chains, "chains");
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
        this.links = Objects.requireNonNull(links, "links");
        this.adjacent = Objects.requireNonNull(adjacent, "adjacent");
        this.site = Objects.requireNonNull(site, "site");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        RenderScope scope = renders.scope();
        Optional<MainQuery> query = scope.mainQuery();
        if (query.isEmpty() || !query.get().is("is_singular")) {
            return "";
        }
        ObjectNode attributes = context.attributes();
        String type = text(attributes.get("type"), "next");
        if (!type.equals("next") && !type.equals("previous")) {
            return "";
        }
        boolean previous = type.equals("previous");

        JsonNode labelValue = attributes.get("label");
        boolean labelled = PhpValues.truthy(labelValue);
        String label = labelled ? PhpValues.phpString(labelValue) : "";
        String format = "%link";
        String text = labelled ? label : previous ? "Previous" : "Next";
        if (PhpValues.truthy(attributes.get("showTitle"))) {
            if (PhpValues.truthy(attributes.get("linkLabel"))) {
                String shown = labelled ? label : previous ? "Previous:" : "Next:";
                text = "<span class=\"post-navigation-link__label\">" + kses.post(shown)
                        + "</span> <span class=\"post-navigation-link__title\">%title</span>";
            } else {
                text = "%title";
                if (labelled) {
                    format = "<span class=\"post-navigation-link__label\">" + kses.post(label) + "</span> %link";
                }
            }
        }
        String arrowName = text(attributes.get("arrow"), "none");
        String arrow = arrow(arrowName, previous);
        if (!arrow.isEmpty()) {
            String span = "<span class=\"wp-block-post-navigation-link__arrow-" + type + " is-arrow-" + arrowName
                    + "\" aria-hidden=\"true\">" + arrow + "</span>";
            format = previous ? span + "%link" : "%link" + span;
        }

        String taxonomy = text(attributes.get("taxonomy"), "");
        // PHP's empty() of the text: "" and "0" ask for no term
        boolean inSameTerm = !taxonomy.isEmpty() && !taxonomy.equals("0");
        Optional<PostSnapshot> target =
                target(scope, query.get(), previous, inSameTerm, inSameTerm ? taxonomy : DEFAULT_TAXONOMY);
        String link = target.isPresent() ? link(target.get(), previous, text, format) : "";

        StringBuilder classes = new StringBuilder("post-navigation-link-").append(type);
        JsonNode textAlign = attributes.get("textAlign");
        if (textAlign != null && !textAlign.isNull()) {
            classes.append(" has-text-align-").append(PhpValues.phpString(textAlign));
        }
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("class", classes.toString());
        return "<div " + wrapper.attributes(extra) + ">" + link + "</div>";
    }

    /**
     * The post the link names: an attachment page's parent for a previous link (the attachment itself when it has no
     * parent, as WordPress's {@code get_post(0)} gives the global post), else the adjacent post of the global post.
     */
    private Optional<PostSnapshot> target(
            RenderScope scope, MainQuery query, boolean previous, boolean inSameTerm, String taxonomy) {
        Optional<PostSnapshot> global = PostReads.globalPost(scope);
        if (global.isEmpty()) {
            return Optional.empty();
        }
        if (previous && query.is("is_attachment")) {
            return global.get().parent().map(scope::post).orElse(global);
        }
        return adjacent.adjacent(global.get(), previous, inSameTerm, List.of(), taxonomy);
    }

    /** {@code get_adjacent_post_link}'s output for {@code post}: the link text in the anchor, in the format. */
    private String link(PostSnapshot post, boolean previous, String text, String format) {
        String title = post.title();
        if (title.isEmpty() || title.equals("0")) {
            title = previous ? "Previous Post" : "Next Post";
        }
        title = chains.filterTitle(title, post);
        SiteZone zone = WpTimezone.resolve(
                site.options().string("timezone_string", ""), site.options().string("gmt_offset", ""));
        String date = WpDates.mysql2date(
                        site.options().string("date_format", ""),
                        PostDataBinding.mysqlDate(post.localDate(zone.zone())),
                        true,
                        zone,
                        DateLocale.enUs())
                .orElse("");
        String href = links.post(post);
        long limit = limit(text, format, title, date, href);
        if (replacedLength(text, "%title", title) > limit) {
            return "";
        }
        String titled = text.replace("%title", title);
        if (replacedLength(titled, "%date", date) > limit) {
            return "";
        }
        String inner = titled.replace("%date", date);
        String anchor = "<a href=\"" + href + "\" rel=\"" + (previous ? "prev" : "next") + "\">" + inner + "</a>";
        if (replacedLength(format, "%link", anchor) > limit) {
            return "";
        }
        return format.replace("%link", anchor);
    }

    /**
     * The longest link written: {@value #GROWTH} times the length of what it is made of (the link text and format,
     * which hold the label, the title, the date and the permalink) plus {@value #ALLOWANCE} characters. Each
     * placeholder repeats a replacement, so a label of many placeholders could otherwise grow the page without bound,
     * where WordPress stops the page at its memory limit.
     */
    static long limit(String text, String format, String title, String date, String href) {
        long input = (long) text.length() + format.length() + title.length() + date.length() + href.length();
        return GROWTH * input + ALLOWANCE;
    }

    /**
     * The length of {@code text} with every {@code placeholder} replaced by {@code replacement}, counted without
     * building it; {@link Long#MAX_VALUE} when it overflows.
     */
    static long replacedLength(String text, String placeholder, String replacement) {
        long count = 0;
        for (int at = text.indexOf(placeholder); at >= 0; at = text.indexOf(placeholder, at + placeholder.length())) {
            count++;
        }
        try {
            return Math.addExact(
                    text.length(), Math.multiplyExact(count, (long) replacement.length() - placeholder.length()));
        } catch (ArithmeticException overflow) {
            return Long.MAX_VALUE;
        }
    }

    /** The arrow {@code name} gives a link of its direction; empty for a name not in WordPress's map. */
    private static String arrow(String name, boolean previous) {
        return switch (name) {
            case "arrow" -> previous ? "\u2190" : "\u2192";
            case "chevron" -> previous ? "\u00ab" : "\u00bb";
            default -> "";
        };
    }

    /** A prepared string attribute, or {@code fallback} when it is missing or not a string. */
    private static String text(JsonNode value, String fallback) {
        return value != null && value.isTextual() ? value.textValue() : fallback;
    }
}
