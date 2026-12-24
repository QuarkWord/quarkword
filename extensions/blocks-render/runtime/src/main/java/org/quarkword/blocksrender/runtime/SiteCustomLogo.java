package org.quarkword.blocksrender.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.UnaryOperator;
import org.quarkword.blocksrender.CustomLogo;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.Queried;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.blocksrender.RenderMedia.AttachmentView;
import org.quarkword.blocksrender.RenderMedia.ImageSource;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteOptions;
import org.quarkword.core.runtime.PhpValues;
import org.quarkword.core.theme.ThemeMods;
import org.quarkword.lib.wpformatting.Formatting;
import org.quarkword.lib.wpformatting.Texturize;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.LinkBuilder;

/**
 * The current site's custom logo ({@link CustomLogo}), read from its options, theme mods and active theme on every call,
 * the image through the renderer's media access with the loading attributes of the {@code wp_get_attachment_image}
 * context in the request's render scope.
 */
@ApplicationScoped
public class SiteCustomLogo implements CustomLogo {

    /** WordPress's loading context for {@code wp_get_attachment_image}. */
    static final String LOADING_CONTEXT = "wp_get_attachment_image";

    private static final RenderMedia.Named FULL = new RenderMedia.Named("full");

    private static final Texturize TEXTURIZE = Texturize.wordPress();

    private final RenderMedia media;
    private final LoadingOptimization loading;
    private final ThemeSupports theme;
    private final LinkBuilder links;
    private final SiteContext site;
    private final ThemeMods mods;
    private final Kses kses = Kses.wordPress();

    @Inject
    public SiteCustomLogo(
            RenderMedia media,
            LoadingOptimization loading,
            ThemeSupports theme,
            LinkBuilder links,
            SiteContext site,
            ThemeMods mods) {
        this.media = Objects.requireNonNull(media, "media");
        this.loading = Objects.requireNonNull(loading, "loading");
        this.theme = Objects.requireNonNull(theme, "theme");
        this.links = Objects.requireNonNull(links, "links");
        this.site = Objects.requireNonNull(site, "site");
        this.mods = Objects.requireNonNull(mods, "mods");
    }

    @Override
    public String html() {
        return logo(UnaryOperator.identity()).map(Logo::html).orElse("");
    }

    @Override
    public Optional<Logo> logo(UnaryOperator<Size> resize) {
        Objects.requireNonNull(resize, "resize");
        long id = logoId(mods.get("custom_logo").orElse(null));
        if (id <= 0) {
            return Optional.empty();
        }
        Optional<AttachmentView> view = media.attachment(id);
        if (view.isEmpty() || !view.get().mimeType().startsWith("image/")) {
            return Optional.empty();
        }
        Optional<ImageSource> shown = media.imageSrc(id, FULL);
        if (shown.isEmpty()) {
            return Optional.empty();
        }
        RenderScope scope = ScopeAccess.current();
        SiteOptions options = site.options();
        boolean unlinked = !PhpValues.isEmpty(
                        theme.support("custom-logo", "unlink-homepage-logo").orElse(null))
                && unpagedFrontPage(scope);
        String img = image(view.get(), shown.get(), resize, alt(view.get(), unlinked, options), scope);
        return Optional.of(
                new Logo(img, unlinked, kses.escUrl(links.home() + "/"), currentHome(scope, options, false)));
    }

    /**
     * The attachment id the {@code custom_logo} theme mod names, as WordPress reads it: a value PHP reads as true that
     * is a number or a numeric text, by its PHP {@code (int)}; 0 for anything else.
     */
    static long logoId(JsonNode value) {
        if (PhpValues.isEmpty(value)) {
            return 0;
        }
        if (value.isNumber() || (value.isTextual() && PhpValues.isNumeric(value.textValue()))) {
            return PhpValues.toLong(value);
        }
        return 0;
    }

    /**
     * When a link to the site's home marks itself as the current page, as WordPress's custom logo, site title and
     * home link decide: the request shows the front page ({@code is_front_page()}), or the blog home
     * ({@code is_home()}) while the queried object's id differs from the posts page option ({@code page_for_posts}
     * read as PHP's {@code (int)}), and, unless {@code anyPage}, it is not paged. So the posts page itself is not
     * current, and neither is a blog home that queries nothing on a site with no posts page set (both ids 0). False
     * without a main query, as in a REST render.
     */
    public static boolean currentHome(RenderScope scope, SiteOptions options, boolean anyPage) {
        Optional<MainQuery> found = scope.mainQuery();
        if (found.isEmpty()) {
            return false;
        }
        MainQuery query = found.get();
        if (!anyPage && query.is("is_paged")) {
            return false;
        }
        if (query.is("is_front_page")) {
            return true;
        }
        return query.is("is_home") && queriedId(query) != options.integer("page_for_posts", 0);
    }

    /** {@code get_queried_object_id()}: the queried post's, term's or user's id, 0 for a post type or none. */
    public static long queriedId(MainQuery query) {
        if (query.queried().isEmpty()) {
            return 0;
        }
        return switch (query.queried().get()) {
            case Queried.Post post -> post.post().id().value();
            case Queried.Term term -> term.term().value();
            case Queried.Author author -> author.user().value();
            case Queried.PostType type -> 0;
        };
    }

    /** Whether the request shows the front page and is not paged; false without a main query. */
    private static boolean unpagedFrontPage(RenderScope scope) {
        Optional<MainQuery> query = scope.mainQuery();
        return query.isPresent()
                && query.get().is("is_front_page")
                && !query.get().is("is_paged");
    }

    /** The logo's alternative text, before the attribute escaping. */
    private static String alt(AttachmentView view, boolean unlinked, SiteOptions options) {
        if (unlinked) {
            return "";
        }
        String stored = view.alt();
        if (stored.isEmpty() || stored.equals("0")) {
            String name = options.get("blogname").map(PhpValues::toPhpString).orElse("");
            return Kses.escAttr(Formatting.convertChars(TEXTURIZE.apply(name)));
        }
        return Formatting.phpTrim(Kses.stripTags(stored));
    }

    /**
     * The {@code <img>} tag: the shown file at the dimensions {@code resize} gives, with the loading attributes, and
     * the srcset and sizes of the written dimensions.
     */
    private String image(
            AttachmentView view, ImageSource shown, UnaryOperator<Size> resize, String alt, RenderScope scope) {
        Size size = Objects.requireNonNull(resize.apply(new Size(shown.width(), shown.height())), "size");
        long w = size.width();
        long h = size.height();
        // the loading attributes are decided on the dimensions before absint, as WordPress passes them
        Map<String, String> input = new LinkedHashMap<>();
        input.put("width", Long.toString(w));
        input.put("height", Long.toString(h));
        input.put("loading", "");
        w = absint(w);
        h = absint(h);
        Map<String, String> loadingAttributes = loading.attributes("img", input, LOADING_CONTEXT, scope.inTheLoop());
        StringBuilder out = new StringBuilder("<img");
        if (w != 0) {
            out.append(" width=\"").append(w).append('"');
        }
        if (h != 0) {
            out.append(" height=\"").append(h).append('"');
        }
        attribute(out, "src", shown.url());
        attribute(out, "class", "custom-logo");
        attribute(out, "alt", alt);
        loadingAttributes.forEach((name, value) -> attribute(out, name, value));
        Optional<String> srcset = view.srcset(shown.url(), w, h);
        Optional<String> sizes = view.sizesFor(w);
        if (srcset.isPresent() && sizes.isPresent()) {
            attribute(out, "srcset", srcset.get());
            attribute(out, "sizes", sizes.get());
        }
        return out.append(" />").toString();
    }

    /**
     * WordPress's {@code absint} as an image dimension is then written: the absolute value, except that the least
     * 64-bit integer, whose absolute value PHP holds as a float, is written back as itself.
     */
    private static long absint(long value) {
        return value == Long.MIN_VALUE ? value : Math.abs(value);
    }

    private static void attribute(StringBuilder out, String name, String value) {
        out.append(' ').append(name).append("=\"").append(Kses.escAttr(value)).append('"');
    }
}
