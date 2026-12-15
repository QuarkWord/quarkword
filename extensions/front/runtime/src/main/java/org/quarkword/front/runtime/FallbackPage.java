package org.quarkword.front.runtime;

import io.quarkus.arc.All;
import io.quarkus.arc.DefaultBean;
import io.quarkus.arc.InstanceHandle;
import io.quarkus.vertx.http.runtime.CurrentVertxRequest;
import io.vertx.ext.web.RoutingContext;
import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import java.nio.charset.StandardCharsets;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.Filters;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.RenderedAssets;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteId;
import org.quarkword.core.TitleFilter;
import org.quarkword.front.FrontAnswer;
import org.quarkword.front.FrontFlags;
import org.quarkword.front.FrontRenderer;
import org.quarkword.front.FrontRequest;
import org.quarkword.front.FrontUrls;
import org.quarkword.front.Permalinks;
import org.quarkword.front.Viewer;
import org.quarkword.posts.ContentPages;
import org.quarkword.posts.FeaturedImages;
import org.quarkword.posts.PostPassCookie;
import org.quarkword.posts.PostPasswords;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.PostTitles;
import org.quarkword.posts.runtime.PostEntity;
import org.quarkword.posts.runtime.PostRepository;
import org.quarkword.taxonomy.PostFormats;

/**
 * The front end's own renderer while no theme provides one: a minimal HTML page. A singular request shows the site's
 * name, the post's title (with WordPress's {@code Protected: } or {@code Private: } prefix in the heading, not in the
 * document's title), its date and its content through the registered title and content filters (WordPress's
 * password form in its place, with the invalid-password notice when the state says so, when the post's password is
 * required). The content is what WordPress's {@code the_content()} prints on the post's own page: the requested
 * content page with its more tag as a {@code more-{id}} span ({@link ContentPages}), rendered as the main loop's
 * post (the post as WordPress's global post, the request's scheme, a post's password given when the request's cookie
 * unlocks it), then {@code ]]>} written {@code ]]&gt;}; a list (the home, an archive, a search) the titles of
 * its posts (prefixed as the heading) linked to their permalinks, with links to the previous and next page of the list when they exist; a request
 * that was not found (its flags say so, or its status is 404) {@value #NOT_FOUND}. Texts are HTML-escaped (an entity
 * already written is kept); the content is HTML as the filters leave it. The body's classes name the page as
 * WordPress's do ({@code single single-<type> postid-<id>}, {@code home blog}, {@code archive}, {@code search},
 * {@code error404}). Once the page's content is rendered, the {@link RenderedAssets} bean, when the application has one,
 * gives the markup printed right before {@code </head>} (the collected styles WordPress hoists into the head) and at
 * the end of the body.
 */
@DefaultBean
@ApplicationScoped
public class FallbackPage implements FrontRenderer {

    /** The heading of a request that was not found. */
    static final String NOT_FOUND = "Page not found";

    private static final DateTimeFormatter MACHINE_DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssxxx");

    private static final DateTimeFormatter HUMAN_DATE = DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.ENGLISH);

    /**
     * A post as the page shows it: the title already filtered for the document's title, the entry title (with its
     * {@code Protected: } or {@code Private: } prefix) already filtered for the heading, the content already filtered
     * (the form when locked).
     */
    record Singular(
            String siteName,
            String title,
            String entryTitle,
            String type,
            long id,
            String format,
            ZonedDateTime date,
            long thumbnail,
            Optional<String> content) {

        Singular {
            Objects.requireNonNull(siteName, "siteName");
            Objects.requireNonNull(title, "title");
            Objects.requireNonNull(entryTitle, "entryTitle");
            Objects.requireNonNull(type, "type");
            Objects.requireNonNull(format, "format");
            Objects.requireNonNull(date, "date");
            Objects.requireNonNull(content, "content");
        }
    }

    /** A list item: the post's link and its filtered entry title. */
    record Item(String link, String title) {}

    /** The markup the collected assets add: before {@code </head>} and at the end of the body. */
    record Assets(String head, String footer) {

        static final Assets NONE = new Assets("", "");

        Assets {
            Objects.requireNonNull(head, "head");
            Objects.requireNonNull(footer, "footer");
        }
    }

    /**
     * The rendering of one post: the post as WordPress's global post, in the main loop for the shown post of a
     * singular page, the request's scheme and host, and whose password the request's cookie gives.
     */
    private record Rendering(
            SiteId site,
            Optional<RenderPost> post,
            boolean mainLoop,
            boolean secure,
            Optional<String> requestHost,
            Predicate<PostId> given)
            implements RenderContext {

        @Override
        public boolean passwordGiven(PostId id) {
            return given.test(id);
        }
    }

    @Inject
    SiteContext site;

    @Inject
    Permalinks permalinks;

    @Inject
    PostFormats formats;

    @Inject
    CurrentVertxRequest current;

    @Inject
    FrontUrls urls;

    @Inject
    PostPassCookie passCookies;

    @Inject
    PostRepository posts;

    @Inject
    Instance<RenderedAssets> renderedAssets;

    @Inject
    FallbackPasswordForm passwordForm;

    @Inject
    @All
    List<InstanceHandle<TitleFilter>> titleHandles;

    @Inject
    @All
    List<InstanceHandle<ContentFilter>> contentHandles;

    private List<TitleFilter> titleFilters;
    private List<ContentFilter> contentFilters;

    @PostConstruct
    void order() {
        titleFilters = Filters.ordered(titleHandles);
        contentFilters = Filters.ordered(contentHandles);
    }

    @Override
    public FrontAnswer render(FrontRequest request, Viewer viewer, PasswordState password) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(password, "password");
        String siteName = site.options().string("blogname", "");
        FrontFlags flags = request.flags();
        String html;
        // a 404 decided before the flags say so (the variables of pages not served yet) is a not-found page too
        if (flags.is404()
                || request.status() == 404
                || (flags.singular() && request.shownPost().isEmpty())) {
            html = notFound(siteName, assets());
        } else if (flags.singular()) {
            Singular shown = singularOf(request.shownPost().get(), request, siteName, password);
            html = singular(shown, assets());
        } else {
            List<Item> items = items(request);
            html = list(siteName, bodyClass(flags), items, pageLink(request, -1), pageLink(request, 1), assets());
        }
        return new FrontAnswer(request.status(), Map.of(), html.getBytes(StandardCharsets.UTF_8));
    }

    /** What the page prints for the assets its rendering collected; nothing without a {@link RenderedAssets} bean. */
    private Assets assets() {
        if (!renderedAssets.isResolvable()) {
            return Assets.NONE;
        }
        RenderedAssets assets = renderedAssets.get();
        return new Assets(assets.lateHeadMarkup(), assets.footerMarkup());
    }

    private Singular singularOf(PostSnapshot post, FrontRequest request, String siteName, PasswordState password) {
        Rendering rendering = rendering(post, true);
        String title = Filters.apply(titleFilters, post.title(), (filter, value) -> filter.apply(value, rendering));
        String entryTitle = filteredEntryTitle(post, rendering);
        // the_content() filters what get_the_content() gives: the shown text, or the password form while it is required
        String shown = password == PasswordState.NOT_REQUIRED
                ? ContentPages.shown(post.content(), post.id().value(), request.page(), true, "", "")
                : passwordForm.html(post, password == PasswordState.INVALID);
        Optional<String> content =
                Optional.of(Filters.apply(contentFilters, shown, (filter, value) -> filter.apply(value, rendering))
                        .replace("]]>", "]]&gt;"));
        String format =
                post.metaText("post_format").filter(value -> !value.isEmpty()).orElseGet(() -> formats.of(post.id()));
        return new Singular(
                siteName,
                title,
                entryTitle,
                post.type(),
                post.id().value(),
                format,
                request.shownAt().atZone(site.zone()),
                FeaturedImages.of(post),
                content);
    }

    private List<Item> items(FrontRequest request) {
        List<Item> items = new ArrayList<>();
        for (PostSnapshot post : request.posts().posts()) {
            items.add(new Item(permalinks.post(post), filteredEntryTitle(post, rendering(post, false))));
        }
        return items;
    }

    /** The link to the list page before ({@code step} -1) or after ({@code step} 1) the shown one, when it exists. */
    private Optional<String> pageLink(FrontRequest request, int step) {
        long shown = Math.max(1, request.paged());
        long target = shown == Long.MAX_VALUE && step > 0 ? shown : shown + step;
        if (target < 1 || target > request.posts().maxPages()) {
            return Optional.empty();
        }
        return Optional.of(permalinks.paged(requestTarget(), target));
    }

    /** The request's path and query as sent, from the front end's entry; {@code /} outside a front-end request. */
    private String requestTarget() {
        RoutingContext context = current.getCurrent();
        if (context != null && context.get(FrontRoute.ENTRY) instanceof FrontRoute.Entry entry) {
            return entry.target();
        }
        return "/";
    }

    /** The rendering of {@code post}, as the main loop's post or not. */
    private Rendering rendering(PostSnapshot post, boolean mainLoop) {
        return new Rendering(
                post.site(),
                Optional.of(post.renderPost()),
                mainLoop,
                urls.isSsl(),
                requestHost(),
                this::passwordGiven);
    }

    /**
     * The host the request named ({@code Host}, or HTTP/2's {@code :authority}) with its port when one was given, from
     * the front end's entry, as PHP's {@code $_SERVER['HTTP_HOST']} holds it; empty without one.
     */
    private Optional<String> requestHost() {
        RoutingContext context = current.getCurrent();
        if (context != null
                && context.get(FrontRoute.ENTRY) instanceof FrontRoute.Entry entry
                && !entry.host().isEmpty()) {
            return Optional.of(entry.host());
        }
        return Optional.empty();
    }

    /**
     * Whether the request's post-password cookie holds the password of the post {@code id} of the current site, read
     * whoever asks; false for a post without a password, and without a front-end request.
     */
    private boolean passwordGiven(PostId id) {
        RoutingContext context = current.getCurrent();
        List<String> cookies =
                context == null ? List.of() : context.request().headers().getAll("Cookie");
        if (cookies.isEmpty()) {
            return false;
        }
        return posts.findPost(site.siteId(), id)
                .map(PostEntity::toSnapshot)
                .filter(PostPasswords::required)
                .map(post -> passCookies.unlocks(post, cookies))
                .orElse(false);
    }

    /** The post's entry title, prefixed as {@link #entryTitle} says, through the title filters. */
    private String filteredEntryTitle(PostSnapshot post, Rendering rendering) {
        return Filters.apply(
                titleFilters,
                entryTitle(post.title(), post.password(), post.status()),
                (filter, value) -> filter.apply(value, rendering));
    }

    /**
     * WordPress's {@code get_the_title} prefixes on the front end, as {@link PostTitles} adds them; the document's title
     * ({@code single_post_title}) takes neither.
     */
    static String entryTitle(String title, String password, String status) {
        return PostTitles.prefixed(title, password, status);
    }

    private static String bodyClass(FrontFlags flags) {
        if (flags.search()) {
            return "search";
        }
        if (flags.home()) {
            return "home blog";
        }
        return "archive";
    }

    // ---- the HTML -------------------------------------------------------------------------------------------------

    /** The page of one post, without collected assets. */
    static String singular(Singular post) {
        return singular(post, Assets.NONE);
    }

    /** The page of one post. */
    static String singular(Singular post, Assets assets) {
        StringBuilder html = new StringBuilder();
        head(html, post.title(), post.siteName(), assets);
        html.append("<body class=\"single single-")
                .append(escape(post.type()))
                .append(" postid-")
                .append(post.id())
                .append(" single-format-")
                .append(escape(post.format()))
                .append("\">\n");
        header(html, post.siteName());
        html.append("<main>\n<article id=\"post-").append(post.id()).append("\">\n");
        html.append("<h1 class=\"entry-title\">")
                .append(escape(post.entryTitle()))
                .append("</h1>\n");
        html.append("<p class=\"entry-date\"><time datetime=\"")
                .append(MACHINE_DATE.format(post.date()))
                .append("\">")
                .append(HUMAN_DATE.format(post.date()))
                .append("</time></p>\n");
        if (post.thumbnail() > 0) {
            html.append("<figure class=\"post-thumbnail\" data-attachment-id=\"")
                    .append(post.thumbnail())
                    .append("\"></figure>\n");
        }
        html.append("<div class=\"entry-content\">")
                .append(post.content().orElse(""))
                .append("</div>\n");
        html.append("</article>\n</main>\n");
        end(html, assets);
        return html.toString();
    }

    /** A list of posts with the links to its previous and next page, without collected assets. */
    static String list(
            String siteName, String bodyClass, List<Item> items, Optional<String> previous, Optional<String> next) {
        return list(siteName, bodyClass, items, previous, next, Assets.NONE);
    }

    /** A list of posts with the links to its previous and next page. */
    static String list(
            String siteName,
            String bodyClass,
            List<Item> items,
            Optional<String> previous,
            Optional<String> next,
            Assets assets) {
        StringBuilder html = new StringBuilder();
        head(html, "", siteName, assets);
        html.append("<body class=\"").append(bodyClass).append("\">\n");
        header(html, siteName);
        html.append("<main>\n<ul class=\"posts\">\n");
        for (Item item : items) {
            html.append("<li><a href=\"")
                    .append(escape(item.link()))
                    .append("\">")
                    .append(escape(item.title()))
                    .append("</a></li>\n");
        }
        html.append("</ul>\n");
        if (previous.isPresent() || next.isPresent()) {
            html.append("<nav class=\"pagination\">");
            previous.ifPresent(link -> html.append("<a class=\"prev\" href=\"")
                    .append(escape(link))
                    .append("\">Previous page</a>"));
            next.ifPresent(link -> html.append("<a class=\"next\" href=\"")
                    .append(escape(link))
                    .append("\">Next page</a>"));
            html.append("</nav>\n");
        }
        html.append("</main>\n");
        end(html, assets);
        return html.toString();
    }

    /** The page of a request that was not found, without collected assets. */
    static String notFound(String siteName) {
        return notFound(siteName, Assets.NONE);
    }

    /** The page of a request that was not found. */
    static String notFound(String siteName, Assets assets) {
        StringBuilder html = new StringBuilder();
        head(html, NOT_FOUND, siteName, assets);
        html.append("<body class=\"error404\">\n");
        header(html, siteName);
        html.append("<main>\n<h1 class=\"entry-title\">").append(NOT_FOUND).append("</h1>\n</main>\n");
        end(html, assets);
        return html.toString();
    }

    /**
     * The document's head: the title (the site's name alone when the title is empty), the charset, then the assets'
     * head markup right before {@code </head>}.
     */
    private static void head(StringBuilder html, String title, String siteName, Assets assets) {
        html.append("<!DOCTYPE html>\n<html lang=\"en-US\">\n<head>\n<meta charset=\"UTF-8\">\n<title>");
        String plain = title.strip();
        if (!plain.isEmpty()) {
            html.append(escape(plain)).append(" &#8211; ");
        }
        html.append(escape(siteName)).append("</title>\n").append(assets.head()).append("</head>\n");
    }

    /** The assets' footer markup, then the end of the body and the document. */
    private static void end(StringBuilder html, Assets assets) {
        html.append(assets.footer()).append("</body>\n</html>\n");
    }

    private static void header(StringBuilder html, String siteName) {
        html.append("<header class=\"site-header\"><p class=\"site-title\">")
                .append(escape(siteName))
                .append("</p></header>\n");
    }

    /**
     * The text with {@code <}, {@code >}, {@code "} and {@code '} written as entities, and every {@code &} that does
     * not already start an entity ({@code &name;}, {@code &#123;}, {@code &#x1f;}) as {@code &amp;}, as WordPress's
     * {@code esc_html} writes it.
     */
    static String escape(String text) {
        StringBuilder out = new StringBuilder(text.length() + 16);
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                case '\'' -> out.append("&#039;");
                case '&' -> out.append(entityAt(text, i) ? "&" : "&amp;");
                default -> out.append(c);
            }
        }
        return out.toString();
    }

    /** Whether an entity starts at {@code at} (an {@code &}): a name, a decimal or a hexadecimal number, then {@code ;}. */
    private static boolean entityAt(String text, int at) {
        int i = at + 1;
        int start;
        if (i < text.length() && text.charAt(i) == '#') {
            i++;
            boolean hex = i < text.length() && (text.charAt(i) == 'x' || text.charAt(i) == 'X');
            if (hex) {
                i++;
            }
            start = i;
            while (i < text.length() && i - start < 10 && (hex ? hexDigit(text.charAt(i)) : digit(text.charAt(i)))) {
                i++;
            }
        } else {
            start = i;
            while (i < text.length() && i - start < 32 && (letter(text.charAt(i)) || digit(text.charAt(i)))) {
                i++;
            }
            if (i > start && !letter(text.charAt(start))) {
                return false;
            }
        }
        return i > start && i < text.length() && text.charAt(i) == ';';
    }

    private static boolean letter(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }

    private static boolean digit(char c) {
        return c >= '0' && c <= '9';
    }

    private static boolean hexDigit(char c) {
        return digit(c) || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
    }
}
