package org.quarkword.front.runtime;

import io.quarkus.arc.Arc;
import io.quarkus.vertx.http.runtime.CurrentVertxRequest;
import io.vertx.core.http.HttpServerRequest;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.RequestScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import org.quarkword.blocksrender.MainQueryView;
import org.quarkword.blocksrender.Queried;
import org.quarkword.core.PostId;
import org.quarkword.core.RequestTargets;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteOptions;
import org.quarkword.front.FrontFlags;
import org.quarkword.front.FrontRequest;
import org.quarkword.front.FrontUrls;
import org.quarkword.front.Permalinks;
import org.quarkword.front.QueriedObject;
import org.quarkword.lib.phpurl.PagenumLinks;
import org.quarkword.lib.phpurl.PhpUrls;
import org.quarkword.posts.PostQuery;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.runtime.PostEntity;
import org.quarkword.posts.runtime.PostRepository;

/**
 * The main-query view of a front-end page, for the blocks-render module (left out of an application without it): the
 * main query the front end resolved for the page, with WordPress's conditional tags by name ({@code is_front_page}
 * computed from the options and the queried object, as WordPress computes it), the queried object, the main query's
 * variables, the shown post as WordPress's global post, the request URI and its query string as {@code $_GET} (empty
 * for a request outside the front end's bounds, whose query is never read); {@code get_pagenum_link} from the page's
 * own address; {@code wp_login_url()} and the logout address in the login scheme; and the invalid-password notice by
 * the front end's rule.
 * Outside a front-end page (a REST request) it answers as WordPress's REST requests do: no main query, and {@code
 * get_pagenum_link} from the request's own address.
 */
@RequestScoped
public class FrontMainQueryView implements MainQueryView {

    @Inject
    CurrentPage currentPage;

    @Inject
    SiteContext site;

    @Inject
    FrontUrls urls;

    @Inject
    Permalinks permalinks;

    @Inject
    PostRepository posts;

    @Inject
    Instance<CurrentVertxRequest> requests;

    private Optional<org.quarkword.blocksrender.MainQuery> built = Optional.empty();

    @Override
    public Optional<org.quarkword.blocksrender.MainQuery> mainQuery() {
        if (built.isEmpty()) {
            built = currentPage.page().map(page -> of(page, site.options(), this::hiddenPostExists));
        }
        return built;
    }

    @Override
    public String pagenumLink(long page) {
        return PagenumLinks.link(
                urls.home(), requestUri(), site.options().string("permalink_structure", ""), page, true);
    }

    @Override
    public String loginUrl() {
        return urls.login();
    }

    /** {@code wp_logout_url(redirect)} on {@link FrontUrls#login()}, without its nonce. */
    @Override
    public String logoutUrl(String redirect) {
        return MainQueryView.logoutUrlOn(urls.login(), redirect);
    }

    @Override
    public boolean passwordFormInvalid(PostId post) {
        Optional<CurrentPage.Page> page = currentPage.page();
        if (page.isEmpty()
                || !page.get().passCookieSent()
                || page.get().rawReferer().isEmpty()) {
            return false;
        }
        return posts.findPost(site.siteId(), post)
                .map(PostEntity::toSnapshot)
                .map(found -> PostPassCookies.invalid(page.get().rawReferer(), permalinks.post(found), true))
                .orElse(false);
    }

    /**
     * The page's address as sent, slashed as {@code wp_magic_quotes} leaves {@code $_SERVER['REQUEST_URI']}; else the
     * current HTTP request's (a REST request's) raw path and query, slashed; empty outside one.
     */
    @Override
    public String requestUri() {
        return PhpStrings.addslashes(rawRequestUri());
    }

    /** The page's address as sent; else the current HTTP request's raw path and query; empty outside one. */
    private String rawRequestUri() {
        Optional<CurrentPage.Page> page = currentPage.page();
        if (page.isPresent()) {
            return page.get().entry().target();
        }
        if (!Arc.container().requestContext().isActive() || !requests.isResolvable()) {
            return "";
        }
        RoutingContext context = requests.get().getCurrent();
        if (context == null) {
            return "";
        }
        if (context.get(RequestTargets.ORIGINAL) instanceof String original) {
            // a request the server routed again (a REST request): the address the client asked for
            return original;
        }
        HttpServerRequest request = context.request();
        String path = request.path() == null ? "" : request.path();
        return request.query() == null ? path : path + "?" + request.query();
    }

    /** Whether the post a one-post query names by id exists with one of its types, whoever may read it. */
    private boolean hiddenPostExists(PostQuery query) {
        return query.id().isPresent()
                && posts.findPost(site.siteId(), query.id().get())
                        .map(PostEntity::toSnapshot)
                        .filter(post -> query.types().isEmpty() || query.types().contains(post.type()))
                        .isPresent();
    }

    /**
     * The main query of a rendered page. {@code hiddenExists} tells whether a one-post query's post exists although
     * the viewer may not see it (WordPress counts it in {@code found_posts}).
     */
    static org.quarkword.blocksrender.MainQuery of(
            CurrentPage.Page page, SiteOptions options, Predicate<PostQuery> hiddenExists) {
        FrontRequest request = page.request();
        List<PostSnapshot> shown = request.posts().posts();
        boolean onePost = request.query().map(PostQuery::singular).orElse(false);
        long found;
        int maxPages;
        if (onePost) {
            // WordPress counts the post a one-post query matched, seen or not, and no pages
            found = !shown.isEmpty()
                    ? shown.size()
                    : hiddenExists.test(request.query().get()) ? 1 : 0;
            maxPages = 0;
        } else {
            found = request.posts().found();
            maxPages = (int) Math.min(request.posts().maxPages(), Integer.MAX_VALUE);
        }
        boolean bounded =
                RequestLimits.check(page.entry().rawPath(), page.entry().rawQuery());
        return new org.quarkword.blocksrender.MainQuery(
                shown,
                found,
                maxPages,
                request.paged(),
                request.page(),
                conditionals(request.flags(), request.flags().isFrontPage(options, request.queriedObject())),
                queriedObject(request),
                queryVars(request),
                // the $post wp() leaves: the shown post, else (a 404 that found posts) the main query's first post
                request.shownPost().or(() -> shown.stream().findFirst()),
                PhpStrings.addslashes(page.entry().target()),
                // a request outside the bounds is answered without reading its query
                bounded ? get(page.entry().rawQuery()) : Map.of());
    }

    /**
     * {@code get_queried_object()}: the front end's queried object, except on a 404, where WordPress keeps only the
     * page a {@code pagename} path named and the posts page, and has none for a request by id or name, nor for a term
     * or an author beyond the last page.
     */
    static Optional<Queried> queriedObject(FrontRequest request) {
        Optional<QueriedObject> queried = request.queriedObject();
        if (request.flags().is404()) {
            boolean pagePath = !request.vars().get("pagename").orElse("").isEmpty();
            queried = queried.filter(object ->
                    object instanceof QueriedObject.PostsPage || (pagePath && object instanceof QueriedObject.Post));
        }
        return queried.map(FrontMainQueryView::queried);
    }

    /**
     * {@code get_query_var} after the query ran: the front end's resolved variables with WordPress's write-backs of the
     * queried term or author ({@code cat} and {@code category_name} of a category, {@code tag_id} of a tag,
     * {@code taxonomy} and {@code term} of a custom taxonomy, {@code author} of an {@code author_name}), and
     * {@code post_type} {@code any} for a search that names no type (an empty one too). They hold on a 404 too, as in
     * WordPress.
     */
    static Map<String, String> queryVars(FrontRequest request) {
        Map<String, String> vars = new LinkedHashMap<>(request.queryVars().asMap());
        switch (request.queriedObject().orElse(null)) {
            case QueriedObject.Term term
            when term.term().taxonomy().equals("category") -> {
                vars.put("cat", Long.toString(term.term().id().value()));
                vars.put("category_name", term.term().slug());
            }
            case QueriedObject.Term term
            when term.term().taxonomy().equals("post_tag") ->
                vars.put("tag_id", Long.toString(term.term().id().value()));
            case QueriedObject.Term term -> {
                vars.put("taxonomy", term.term().taxonomy());
                vars.put("term", term.term().slug());
            }
            case QueriedObject.Author author
            when !vars.getOrDefault("author_name", "").isEmpty() ->
                vars.put("author", Long.toString(author.user().id().value()));
            case null, default -> {}
        }
        if ((request.flags().search() || !vars.getOrDefault("s", "").isEmpty())
                && vars.getOrDefault("post_type", "").isEmpty()) {
            vars.put("post_type", "any");
        }
        if (vars.containsKey("post_format")) {
            // WordPress's format filter makes post_type an array, which no scalar query variable holds
            vars.remove("post_type");
        }
        return vars;
    }

    /** The conditional tags that hold, by WordPress name. */
    static Set<String> conditionals(FrontFlags flags, boolean frontPage) {
        Set<String> names = new LinkedHashSet<>();
        add(names, flags.home(), "is_home");
        add(names, frontPage, "is_front_page");
        add(names, flags.singular(), "is_singular");
        add(names, flags.single(), "is_single");
        add(names, flags.page(), "is_page");
        add(names, flags.attachment(), "is_attachment");
        add(names, flags.archive(), "is_archive");
        add(names, flags.category(), "is_category");
        add(names, flags.tag(), "is_tag");
        add(names, flags.tax(), "is_tax");
        add(names, flags.author(), "is_author");
        add(names, flags.date(), "is_date");
        add(names, flags.year(), "is_year");
        add(names, flags.month(), "is_month");
        add(names, flags.day(), "is_day");
        add(names, flags.time(), "is_time");
        add(names, flags.search(), "is_search");
        add(names, flags.is404(), "is_404");
        add(names, flags.paged(), "is_paged");
        add(names, flags.postTypeArchive(), "is_post_type_archive");
        add(names, flags.preview(), "is_preview");
        return names;
    }

    private static void add(Set<String> names, boolean holds, String name) {
        if (holds) {
            names.add(name);
        }
    }

    /** The front end's queried object as the blocks read it; the posts page is the page it is. */
    static Queried queried(QueriedObject object) {
        // each branch returns on its own: a switch expression joins the branches' types, and computing that join's
        // stack frame loads blocks-render's classes when Quarkus rewrites this class, which fails without the module
        switch (object) {
            case QueriedObject.Post post -> {
                return new Queried.Post(post.post());
            }
            case QueriedObject.PostsPage postsPage -> {
                return new Queried.Post(postsPage.page());
            }
            case QueriedObject.Term term -> {
                return new Queried.Term(term.term().id(), term.term().taxonomy());
            }
            case QueriedObject.Author author -> {
                return new Queried.Author(author.user().id());
            }
            case QueriedObject.PostTypeArchive archive -> {
                return new Queried.PostType(archive.type().key());
            }
        }
    }

    /**
     * {@code $_GET} of a raw query string, as PHP parses it, read as UTF-8, with WordPress's {@code wp_magic_quotes}:
     * every value (not the keys) slashed by {@code addslashes}.
     */
    static Map<String, Object> get(String rawQuery) {
        return text(PhpUrls.parseStr(PhpUrls.bytes(rawQuery)));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> text(Map<String, Object> parsed) {
        Map<String, Object> out = new LinkedHashMap<>();
        parsed.forEach((key, value) -> out.put(
                PhpUrls.text(key),
                value instanceof Map<?, ?> nested
                        ? text((Map<String, Object>) nested)
                        : PhpStrings.addslashes(PhpUrls.text(String.valueOf(value)))));
        return Collections.unmodifiableMap(out);
    }
}
