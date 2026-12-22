package org.quarkword.theme;

import io.quarkus.arc.Arc;
import io.quarkus.arc.ArcContainer;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.blocksrender.runtime.chain.TexturizeFilter;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteOptions;
import org.quarkword.front.FrontFlags;
import org.quarkword.front.FrontRequest;
import org.quarkword.front.QueriedObject;
import org.quarkword.lib.phpdate.DateLocale;
import org.quarkword.lib.phpdate.SiteZone;
import org.quarkword.lib.phpdate.WpDates;
import org.quarkword.lib.phpdate.WpTimezone;
import org.quarkword.lib.wpformatting.CapitalPMode;
import org.quarkword.lib.wpformatting.Formatting;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.PostTypes;

/**
 * WordPress's {@code wp_get_document_title()} for a front-end request: the text of the page's {@code <title>}, read
 * afresh from the current site on every call.
 *
 * <ol>
 *   <li>The title part, from the first kind that matches: a 404 gives {@code Page not found}; a search
 *       {@code Search Results for &#8220;...&#8221;} around the search query, attribute-escaped
 *       ({@code get_search_query()}); the front page the site name; a post type archive the name label of the main
 *       query's {@code post_type} (also when a taxonomy filters it); a custom taxonomy's term archive the term's name;
 *       the posts page or a singular request the shown post's title (for an armed preview, its latest autosave's)
 *       through {@code wptexturize} then {@code strip_tags} ({@code single_post_title}: no {@code Protected:} or
 *       {@code Private:} prefix); a category or tag archive the term's name through the same two steps; an author
 *       archive the author's display name; a year, month or day archive the date of the main query's first post as
 *       {@code Y}, {@code F Y} or the site's {@code date_format} writes it.
 *   <li>{@code Page n} when the list page or the content page is 2 or more, except on a 404.
 *   <li>The site's tagline on the front page, else the site name; both as {@code get_bloginfo(..., 'display')} gives
 *       them ({@code wptexturize}, {@code convert_chars}, {@code esc_html}).
 *   <li>The parts PHP reads as empty ({@code ""}, {@code "0"}) are dropped, the rest joined with {@code " - "}, and the
 *       whole goes through {@code wptexturize}, {@code convert_chars}, {@code esc_html} and {@code capital_P_dangit},
 *       so the separator prints as {@code &#8211;}.
 * </ol>
 *
 * There are no {@code document_title_*} filters yet.
 */
@ApplicationScoped
public class DocumentTitle {

    /** WordPress's default {@code document_title_separator}. */
    static final String SEPARATOR = "-";

    @Inject
    SiteContext site;

    @Inject
    RenderChains chains;

    @Inject
    BlockRenders renders;

    @Inject
    TexturizeFilter texturize;

    @Inject
    PostTypes types;

    /** The document title of {@code request}, escaped for the page as WordPress prints it. */
    public String title(FrontRequest request) {
        SiteOptions options = site.options();
        FrontFlags flags = request.flags();
        Optional<QueriedObject> queried = request.queriedObject();
        boolean front = flags.isFrontPage(options, queried);
        List<String> parts = new ArrayList<>(3);
        parts.add(titlePart(request, flags, queried, front, options));
        long page = Math.max(request.paged(), request.page());
        if (page >= 2 && !flags.is404()) {
            parts.add("Page " + page);
        }
        parts.add(front ? display(options.string("blogdescription", "")) : display(options.string("blogname", "")));
        List<String> kept = new ArrayList<>(parts.size());
        for (String part : parts) {
            if (!part.isEmpty() && !part.equals("0")) {
                kept.add(part);
            }
        }
        return escaped(String.join(" " + SEPARATOR + " ", kept));
    }

    /** The title part of the request; {@code ""} when none applies. */
    private String titlePart(
            FrontRequest request,
            FrontFlags flags,
            Optional<QueriedObject> queried,
            boolean front,
            SiteOptions options) {
        QueriedObject object = queried.orElse(null);
        if (flags.is404()) {
            return "Page not found";
        }
        if (flags.search()) {
            String search = request.queryVars().get("s").orElse("");
            return "Search Results for &#8220;" + Kses.escAttr(search) + "&#8221;";
        }
        if (front) {
            return display(options.string("blogname", ""));
        }
        if (flags.postTypeArchive()) {
            // post_type_archive_title(): the main query's post type, whatever the queried object is
            return types.find(request.queryVars().get("post_type").orElse(""))
                    .map(type -> type.labels().getOrDefault("name", ""))
                    .orElse("");
        }
        if (flags.tax()) {
            return termTitle(object);
        }
        if (flags.home() || flags.singular()) {
            return switch (object) {
                case QueriedObject.Post post -> postTitle(post.post().title());
                case QueriedObject.PostsPage posts -> postTitle(posts.page().title());
                case null, default -> "";
            };
        }
        if (flags.category() || flags.tag()) {
            return termTitle(object);
        }
        if (flags.author() && object != null) {
            return object instanceof QueriedObject.Author author ? author.user().displayName() : "";
        }
        if (flags.year()) {
            return theDate(request, "Y");
        }
        if (flags.month()) {
            return theDate(request, "F Y");
        }
        if (flags.day()) {
            return theDate(request, options.string("date_format", ""));
        }
        return "";
    }

    /** {@code single_term_title}: the queried term's name through its taxonomy's filters; {@code ""} for no term. */
    private String termTitle(QueriedObject object) {
        return object instanceof QueriedObject.Term term
                ? chains.termTitle(term.term().name(), term.term().taxonomy())
                : "";
    }

    /** {@code single_post_title}: the queried post's title through {@code wptexturize}, then {@code strip_tags}. */
    private String postTitle(String title) {
        return Kses.stripTags(texturize(title));
    }

    /**
     * {@code get_the_date(format)} of the global post, the main query's first post: its local date in the site's zone,
     * written with the format; {@code ""} with no post or an empty format.
     */
    private String theDate(FrontRequest request, String format) {
        List<PostSnapshot> posts = request.posts().posts();
        if (posts.isEmpty() || format.isEmpty()) {
            return "";
        }
        SiteOptions options = site.options();
        SiteZone zone = WpTimezone.resolve(options.string("timezone_string", ""), options.string("gmt_offset", ""));
        var local = posts.get(0).localDate(zone.zone());
        String mysql = String.format(
                "%04d-%02d-%02d %02d:%02d:%02d",
                local.getYear(),
                local.getMonthValue(),
                local.getDayOfMonth(),
                local.getHour(),
                local.getMinute(),
                local.getSecond());
        return WpDates.mysql2date(format, mysql, true, zone, DateLocale.enUs()).orElse("");
    }

    /** {@code get_bloginfo(..., 'display')}'s filters: {@code wptexturize}, {@code convert_chars}, {@code esc_html}. */
    private String display(String value) {
        return Kses.escAttr(Formatting.convertChars(texturize(value)));
    }

    /** The {@code document_title} filters: the display filters, then {@code capital_P_dangit}. */
    private String escaped(String title) {
        return Formatting.capitalPDangit(display(title), CapitalPMode.JUDICIOUS);
    }

    /**
     * {@code wptexturize}: the content's texturize, which reads no render context; the request's context is passed
     * while a request is active, none outside one.
     */
    private String texturize(String text) {
        ArcContainer container = Arc.container();
        boolean inRequest = container != null && container.requestContext().isActive();
        return texturize.apply(text, inRequest ? renders.scope().renderContext() : null);
    }
}
