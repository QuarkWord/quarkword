package org.quarkword.theme;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteOptions;
import org.quarkword.core.runtime.PhpValues;
import org.quarkword.core.theme.ActiveTheme;
import org.quarkword.core.theme.ThemeMods;
import org.quarkword.core.theme.ThemeSupportSet;
import org.quarkword.front.FrontFlags;
import org.quarkword.front.FrontRequest;
import org.quarkword.front.QueriedObject;
import org.quarkword.front.Viewer;
import org.quarkword.lib.wpformatting.Formatting;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PageTemplates;
import org.quarkword.posts.PostQuery;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.PostTypes;
import org.quarkword.posts.Posts;
import org.quarkword.security.UserProfile;
import org.quarkword.taxonomy.PostFormats;
import org.quarkword.taxonomy.TermSnapshot;

/**
 * WordPress's {@code get_body_class(extra)} for a front-end request, its viewer and the site's active theme, in
 * WordPress's order:
 *
 * <ol>
 *   <li>{@code home} (the front page), {@code blog} (the posts list), {@code privacy-policy};
 *   <li>{@code archive}, {@code date}; {@code search} with {@code search-results} or {@code search-no-results};
 *       {@code paged} (a later page of a list); {@code attachment}; {@code error404};
 *   <li>for a singular request, {@code wp-singular}, then the page-template classes of the stored
 *       {@code _wp_page_template} whatever the theme offers ({@code {type}-template}, one
 *       {@code {type}-template-{part}} per {@code /}-separated part, without a {@code .php} ending, dots to dashes,
 *       through {@code sanitize_html_class}, and {@code {type}-template-{whole value, dots to dashes, sanitised}}), or
 *       {@code {type}-template-default} when none is stored ({@code ""}, {@code 0} or {@code default}); then for a
 *       single post {@code single}, {@code single-{type}}, {@code postid-{id}} and, for a type with post formats,
 *       {@code single-format-{format}}; for an attachment {@code attachmentid-{id}} and {@code attachment-{its type
 *       with application/, image/, text/, audio/, video/ and music/ removed}}; for a page {@code page},
 *       {@code page-id-{id}}, {@code page-parent} when a published page is its child, and {@code page-child
 *       parent-pageid-{parent}};
 *   <li>for an archive, one of {@code post-type-archive post-type-archive-{type}}, {@code author author-{nicename}
 *       author-{id}}, {@code category category-{slug} category-{id}}, {@code tag tag-{slug} tag-{id}} and
 *       {@code tax-{taxonomy} term-{slug} term-{id}}, where a term slug that {@code sanitize_html_class} leaves empty,
 *       numeric or made of dashes (and zeros) gives the term id, and a nicename it leaves empty the user id;
 *   <li>{@code logged-in}; {@code custom-background} when the theme supports it and the background colour differs from
 *       the theme's default colour or there is a background image (mod or default); {@code wp-custom-logo} when the
 *       {@code custom_logo} mod (the {@code site_logo} option whenever that exists) names an image attachment of the
 *       site, whatever the theme supports; {@code wp-embed-responsive} with the {@code responsive-embeds} support;
 *   <li>{@code paged-{n}} and the kind's {@code single-paged-}, {@code page-paged-}, {@code category-paged-},
 *       {@code tag-paged-}, {@code date-paged-}, {@code author-paged-}, {@code search-paged-} or
 *       {@code post-type-paged-{n}}, for a content page or list page {@code n} of 2 or more, never on a 404;
 *   <li>{@code wp-theme-{template}} and, for a child theme, {@code wp-child-theme-{stylesheet}}, each through
 *       {@code sanitize_html_class};
 *   <li>the caller's extra classes, escaped and never sanitised.
 * </ol>
 *
 * Every class is attribute-escaped and a class given twice is kept at its first place. The admin bar's classes and
 * {@code rtl} never print: the admin bar is not part of QuarkWord's front end, and no locale reads right to left.
 * Nothing is kept between calls; every call reads the current site's options, theme, mods and posts.
 */
@ApplicationScoped
public class BodyClasses {

    /** The type prefixes WordPress removes from an attachment's type, in its order. */
    private static final List<String> TYPE_PREFIXES =
            List.of("application/", "image/", "text/", "audio/", "video/", "music/");

    @Inject
    SiteContext site;

    @Inject
    ThemeRegistry themes;

    @Inject
    ThemeMods mods;

    @Inject
    RenderMedia media;

    @Inject
    PostTypes types;

    @Inject
    PostFormats formats;

    @Inject
    Posts posts;

    @Inject
    LinkBuilder links;

    /**
     * {@code get_body_class(extra)} with an extra text, which WordPress splits on white space (space, tab, line feed,
     * vertical tab, form feed, carriage return), keeping the empty pieces a leading or trailing space leaves; a text
     * PHP reads as empty ({@code ""} or {@code 0}) adds nothing.
     */
    public List<String> classes(FrontRequest request, Viewer viewer, String extra) {
        return classes(request, viewer, splitExtra(extra == null ? "" : extra));
    }

    /** {@code get_body_class(extra)} with a list of extra classes, each kept whole. */
    public List<String> classes(FrontRequest request, Viewer viewer, List<String> extra) {
        List<String> classes = new ArrayList<>();
        SiteOptions options = site.options();
        FrontFlags flags = request.flags();
        Optional<QueriedObject> queried = request.queriedObject();
        if (flags.isFrontPage(options, queried)) {
            classes.add("home");
        }
        if (flags.home()) {
            classes.add("blog");
        }
        if (flags.isPrivacyPolicy(options, queried)) {
            classes.add("privacy-policy");
        }
        if (flags.archive()) {
            classes.add("archive");
        }
        if (flags.date()) {
            classes.add("date");
        }
        if (flags.search()) {
            classes.add("search");
            classes.add(request.posts().posts().isEmpty() ? "search-no-results" : "search-results");
        }
        if (flags.paged()) {
            classes.add("paged");
        }
        if (flags.attachment()) {
            classes.add("attachment");
        }
        if (flags.is404()) {
            classes.add("error404");
        }
        if (flags.singular()) {
            singular(classes, request, flags, queried);
        } else if (flags.archive()) {
            archive(classes, flags, queried);
        }
        if (viewer != null && viewer.user().isPresent()) {
            classes.add("logged-in");
        }
        ActiveTheme theme = themes.active().active();
        ThemeSupportSet supports = theme.supports();
        if (customBackground(supports)) {
            classes.add("custom-background");
        }
        if (hasCustomLogo()) {
            classes.add("wp-custom-logo");
        }
        if (supports.has("responsive-embeds")) {
            classes.add("wp-embed-responsive");
        }
        paged(classes, request, flags);
        classes.add("wp-theme-" + Formatting.sanitizeHtmlClass(theme.template()));
        if (theme.theme().child()) {
            classes.add("wp-child-theme-" + Formatting.sanitizeHtmlClass(theme.stylesheet()));
        }
        if (extra != null) {
            classes.addAll(extra);
        }
        LinkedHashSet<String> escaped = new LinkedHashSet<>();
        for (String one : classes) {
            escaped.add(Kses.escAttr(one == null ? "" : one));
        }
        return new ArrayList<>(escaped);
    }

    private void singular(
            List<String> classes, FrontRequest request, FrontFlags flags, Optional<QueriedObject> queried) {
        classes.add("wp-singular");
        Optional<PostSnapshot> shown = queried.filter(QueriedObject.Post.class::isInstance)
                .map(object -> ((QueriedObject.Post) object).post());
        if (shown.isEmpty()) {
            return;
        }
        PostSnapshot post = shown.get();
        long id = post.id().value();
        String type = post.type();
        templateClasses(classes, type, PageTemplates.of(post));
        if (flags.single()) {
            classes.add("single");
            classes.add("single-" + sanitizeOr(type, Long.toString(id)));
            classes.add("postid-" + id);
            if (types.supports(type, "post-formats")) {
                classes.add("single-format-" + format(request, post));
            }
        }
        if (flags.attachment()) {
            classes.add("attachmentid-" + id);
            String mimeType = media.attachment(id)
                    .map(RenderMedia.AttachmentView::mimeType)
                    .orElse("");
            classes.add("attachment-" + withoutTypePrefixes(mimeType));
        } else if (flags.page()) {
            classes.add("page");
            classes.add("page-id-" + id);
            if (hasPublishedChildPage(id)) {
                classes.add("page-parent");
            }
            post.parent().ifPresent(parent -> {
                classes.add("page-child");
                classes.add("parent-pageid-" + parent.value());
            });
        }
    }

    /** The page-template classes of {@code template} on a post of {@code type}. */
    static void templateClasses(List<String> classes, String type, String template) {
        if (template.isEmpty() || template.equals("0") || template.equals("default")) {
            classes.add(type + "-template-default");
            return;
        }
        classes.add(type + "-template");
        int start = 0;
        while (true) {
            int slash = template.indexOf('/', start);
            String part = slash < 0 ? template.substring(start) : template.substring(start, slash);
            // basename(part, '.php'): the ending goes unless it is the whole name
            if (part.endsWith(".php") && part.length() > ".php".length()) {
                part = part.substring(0, part.length() - ".php".length());
            }
            classes.add(type + "-template-" + Formatting.sanitizeHtmlClass(part.replace('.', '-')));
            if (slash < 0) {
                break;
            }
            start = slash + 1;
        }
        classes.add(type + "-template-" + Formatting.sanitizeHtmlClass(template.replace('.', '-')));
    }

    /**
     * The post's format class part: a preview's format first, else its {@code post_format} term; {@code standard}
     * for none and for {@code 0}, else the format through {@code sanitize_html_class}, even when that leaves nothing.
     */
    private String format(FrontRequest request, PostSnapshot post) {
        Optional<String> previewed = request.shownPost()
                .filter(shown -> shown.id().equals(post.id()))
                .flatMap(shown -> shown.metaText("post_format"))
                .filter(value -> !value.isEmpty());
        String format = previewed.orElseGet(() -> formats.of(post.id()));
        // a format PHP reads as false is the standard one; any other is sanitised with no fallback
        return format.isEmpty() || format.equals("0") ? "standard" : Formatting.sanitizeHtmlClass(format);
    }

    private void archive(List<String> classes, FrontFlags flags, Optional<QueriedObject> queried) {
        QueriedObject object = queried.orElse(null);
        if (flags.postTypeArchive()) {
            classes.add("post-type-archive");
            if (object instanceof QueriedObject.PostTypeArchive archive) {
                classes.add("post-type-archive-"
                        + Formatting.sanitizeHtmlClass(archive.type().key()));
            }
        } else if (flags.author()) {
            classes.add("author");
            if (object instanceof QueriedObject.Author author) {
                UserProfile user = author.user();
                String id = Long.toString(user.id().value());
                classes.add("author-" + sanitizeOr(user.nicename(), id));
                classes.add("author-" + id);
            }
        } else if (flags.category()) {
            classes.add("category");
            termClasses(classes, "category-", "category-", object);
        } else if (flags.tag()) {
            classes.add("tag");
            termClasses(classes, "tag-", "tag-", object);
        } else if (flags.tax()) {
            if (object instanceof QueriedObject.Term term) {
                classes.add("tax-" + Formatting.sanitizeHtmlClass(term.term().taxonomy()));
                termClasses(classes, "term-", "term-", object);
            }
        }
    }

    private static void termClasses(List<String> classes, String slugPrefix, String idPrefix, QueriedObject object) {
        if (!(object instanceof QueriedObject.Term queried)) {
            return;
        }
        TermSnapshot term = queried.term();
        String id = Long.toString(term.id().value());
        String slug = sanitizeOr(term.slug(), id);
        if (PhpValues.isNumeric(slug)
                || trimDashes(slug).isEmpty()
                || trimDashes(slug).equals("0")) {
            slug = id;
        }
        classes.add(slugPrefix + slug);
        classes.add(idPrefix + id);
    }

    private void paged(List<String> classes, FrontRequest request, FrontFlags flags) {
        long page = request.page();
        if (page < 2) {
            page = request.paged();
        }
        if (page < 2 || flags.is404()) {
            return;
        }
        classes.add("paged-" + page);
        String kind = flags.single()
                ? "single"
                : flags.page()
                        ? "page"
                        : flags.category()
                                ? "category"
                                : flags.tag()
                                        ? "tag"
                                        : flags.date()
                                                ? "date"
                                                : flags.author()
                                                        ? "author"
                                                        : flags.search()
                                                                ? "search"
                                                                : flags.postTypeArchive() ? "post-type" : null;
        if (kind != null) {
            classes.add(kind + "-paged-" + page);
        }
    }

    /** Whether a published page has {@code id} as its parent. */
    private boolean hasPublishedChildPage(long id) {
        PostQuery query = PostQuery.builder()
                .types("page")
                .statuses("publish")
                .parent(id)
                .perPage(1)
                .noFoundRows(true)
                .build();
        return !posts.query(query).posts().isEmpty();
    }

    /**
     * Whether the theme supports {@code custom-background} and the background colour (its mod, else the theme's
     * default colour) is not identical to the default colour, or the background image (its mod, else the theme's
     * default image) is not empty as PHP reads it.
     */
    private boolean customBackground(ThemeSupportSet supports) {
        if (!supports.has("custom-background")) {
            return false;
        }
        String siteUrl = links.siteUrl();
        JsonNode defaultColor =
                supports.get("custom-background", "default-color").orElse(BooleanNode.FALSE);
        JsonNode defaultImage =
                supports.get("custom-background", "default-image").orElse(BooleanNode.FALSE);
        JsonNode color = mods.get("background_color", defaultColor, siteUrl);
        JsonNode image = mods.get("background_image", defaultImage, siteUrl);
        return !identical(color, defaultColor) || !PhpValues.isEmpty(image);
    }

    /**
     * {@code has_custom_logo()}: the {@code custom_logo} mod names an attachment (a value PHP reads as true that is a
     * number or a numeric text, by its integer value, above 0) that is an image with a file.
     */
    private boolean hasCustomLogo() {
        JsonNode value = mods.get("custom_logo").orElse(null);
        if (PhpValues.isEmpty(value)) {
            return false;
        }
        long id;
        if (value.isNumber()) {
            id = PhpValues.toLong(value);
        } else if (value.isTextual() && PhpValues.isNumeric(value.textValue())) {
            id = PhpValues.toLong(value);
        } else {
            return false;
        }
        if (id <= 0) {
            return false;
        }
        return media.attachment(id)
                        .filter(view -> view.mimeType().startsWith("image/"))
                        .isPresent()
                && media.imageSrc(id, new RenderMedia.Named("full")).isPresent();
    }

    /** PHP's {@code ===} for two stored values: the same type and the same value. */
    static boolean identical(JsonNode a, JsonNode b) {
        if (a == null || a.isNull() || b == null || b.isNull()) {
            return (a == null || a.isNull()) && (b == null || b.isNull());
        }
        if (a.isIntegralNumber() && b.isIntegralNumber()) {
            return a.bigIntegerValue().equals(b.bigIntegerValue());
        }
        if (a.isFloatingPointNumber() && b.isFloatingPointNumber()) {
            return a.doubleValue() == b.doubleValue();
        }
        return a.getNodeType() == b.getNodeType() && a.equals(b);
    }

    /** {@code sanitize_html_class(text, fallback)}: the fallback when the sanitised text is empty. */
    private static String sanitizeOr(String text, String fallback) {
        String sanitized = Formatting.sanitizeHtmlClass(text);
        return sanitized.isEmpty() ? fallback : sanitized;
    }

    private static String trimDashes(String text) {
        int start = 0;
        int end = text.length();
        while (start < end && text.charAt(start) == '-') {
            start++;
        }
        while (end > start && text.charAt(end - 1) == '-') {
            end--;
        }
        return text.substring(start, end);
    }

    /** The attachment type with WordPress's type prefixes removed, each everywhere, in order, case-sensitively. */
    static String withoutTypePrefixes(String mimeType) {
        String out = mimeType;
        for (String prefix : TYPE_PREFIXES) {
            out = out.replace(prefix, "");
        }
        return out;
    }

    /**
     * PHP's {@code preg_split('#\s+#', extra)} for a text PHP does not read as empty: pieces between runs of space, tab,
     * line feed, vertical tab, form feed and carriage return, with an empty piece before a leading run and after a
     * trailing one; nothing for {@code ""} and {@code 0}.
     */
    static List<String> splitExtra(String extra) {
        List<String> pieces = new ArrayList<>();
        if (extra.isEmpty() || extra.equals("0")) {
            return pieces;
        }
        int start = 0;
        int i = 0;
        int n = extra.length();
        while (i < n) {
            if (isPcreSpace(extra.charAt(i))) {
                pieces.add(extra.substring(start, i));
                while (i < n && isPcreSpace(extra.charAt(i))) {
                    i++;
                }
                start = i;
            } else {
                i++;
            }
        }
        pieces.add(extra.substring(start));
        return pieces;
    }

    private static boolean isPcreSpace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\u000B' || c == '\f' || c == '\r';
    }
}
