package org.quarkword.it.coreblocks;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.arc.All;
import io.quarkus.arc.InstanceHandle;
import io.quarkus.vertx.http.runtime.CurrentVertxRequest;
import io.vertx.ext.web.RoutingContext;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.Filters;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteId;
import org.quarkword.front.FrontAnswer;
import org.quarkword.front.FrontRenderer;
import org.quarkword.front.FrontRequest;
import org.quarkword.front.Viewer;
import org.quarkword.lib.wpstyleengine.StyleEngine;
import org.quarkword.lib.wpstyleengine.StylesheetOptions;
import org.quarkword.posts.PostPassCookie;
import org.quarkword.posts.PostPasswords;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.testing.wprenderparity.RenderCase;
import org.quarkword.theme.runtime.ThemePageRenderer;

/**
 * The front-end renderer of the render parity comparison: for the page of the case being run ({@link RenderCaseState})
 * it renders the case's markup after the front end resolved the request and filled the main-query view, as
 * WordPress's side renders it after {@code wp()}: {@code do_blocks}, or the {@code the_content} filters with the main
 * query's first post as the loop's post. It answers what the comparison reads as JSON: the html, the queued style,
 * script and script module handles, the interactivity state and config, the {@code block-supports} styles the render
 * stored, the footer markup it added, and the main query. A case of the {@code page} mode is answered by the theme
 * engine's renderer ({@link ThemePageRenderer}), as WordPress's template loader answers it: the whole page as the html,
 * the status it gives and the main query. Without a case it answers an empty page. It replaces the theme engine's
 * renderer in this application (an alternative of priority 1).
 */
@Alternative
@Priority(1)
@ApplicationScoped
public class ParityFrontRenderer implements FrontRenderer {

    /** The header that marks an answer of this renderer. */
    public static final String MARK = "X-QW-Render-Case";

    /** The host the comparison's requests name, the WordPress side's. */
    public static final String HOST = "example.org";

    private static final ObjectMapper JSON = new ObjectMapper();

    /** The page's rendering: the site, the post being rendered, the main loop and the visitor's post passwords. */
    private record PageRendering(SiteId site, Optional<RenderPost> post, boolean mainLoop, Predicate<PostId> given)
            implements RenderContext {

        @Override
        public boolean passwordGiven(PostId id) {
            return given.test(id);
        }

        @Override
        public Optional<String> requestHost() {
            return Optional.of(HOST);
        }
    }

    @Inject
    RenderCaseState state;

    @Inject
    ThemePageRenderer pages;

    @Inject
    Pipeline pipeline;

    @Inject
    RenderScope scope;

    @Inject
    BlockRenders renders;

    @Inject
    SiteContext site;

    @Inject
    PostPassCookie passCookies;

    @Inject
    CurrentVertxRequest current;

    @Inject
    @All
    List<InstanceHandle<ContentFilter>> contentHandles;

    private List<ContentFilter> contentFilters;

    @PostConstruct
    void order() {
        contentFilters = Filters.ordered(contentHandles);
    }

    @Override
    public FrontAnswer render(FrontRequest request, Viewer viewer, PasswordState password) {
        Optional<RenderCaseState.Active> active = state.active();
        if (active.isEmpty()) {
            return new FrontAnswer(request.status(), Map.of(), new byte[0]);
        }
        if (active.get().mode().equals(RenderCase.PAGE)) {
            return page(request, viewer, password);
        }
        Optional<MainQuery> main = scope.mainQuery();
        String html;
        if (active.get().mode().equals("the_content")) {
            // WordPress's the_post() for the main query's first post, then the the_content filters over the markup
            Optional<PostSnapshot> first =
                    main.flatMap(query -> query.posts().stream().findFirst());
            if (first.isPresent()) {
                RenderPost post = first.get().renderPost();
                html = renders.withLoopPost(
                        post,
                        () -> Filters.apply(
                                contentFilters,
                                active.get().markup(),
                                (filter, value) -> filter.apply(value, rendering(Optional.of(post), true))));
            } else {
                html = Filters.apply(
                        contentFilters,
                        active.get().markup(),
                        (filter, value) -> filter.apply(value, rendering(Optional.empty(), false)));
            }
        } else {
            html = pipeline.doBlocks(active.get().markup(), rendering(Optional.empty(), false));
        }
        ObjectNode out = JSON.createObjectNode();
        out.put("html", html);
        scope.assets().styles().forEach(out.putArray("styles")::add);
        scope.assets().scripts().forEach(out.putArray("scripts")::add);
        scope.assets().scriptModules().forEach(out.putArray("scriptModules")::add);
        ObjectNode stateOut = out.putObject("interactivityState");
        scope.interactivity().allState().forEach(stateOut::set);
        ObjectNode configOut = out.putObject("interactivityConfig");
        scope.interactivity().allConfig().forEach(configOut::set);
        out.put(
                "supportCss",
                StyleEngine.stylesheetFromContext(scope.styleStores(), "block-supports", StylesheetOptions.defaults()));
        scope.assets().footerMarkup().forEach(out.putArray("footer")::add);
        out.put(
                "mainQuery",
                main.map(query -> query.found() + " " + query.maxPages() + " " + query.paged())
                        .orElse("0 0 0"));
        return answer(out);
    }

    /** A page case: the theme engine's page, its status and the main query. */
    private FrontAnswer page(FrontRequest request, Viewer viewer, PasswordState password) {
        FrontAnswer page = pages.render(request, viewer, password);
        ObjectNode out = JSON.createObjectNode();
        out.put("html", new String(page.body(), StandardCharsets.UTF_8));
        out.put("status", page.status());
        out.put(
                "mainQuery",
                scope.mainQuery()
                        .map(query -> query.found() + " " + query.maxPages() + " " + query.paged())
                        .orElse("0 0 0"));
        return answer(out);
    }

    private static FrontAnswer answer(ObjectNode out) {
        byte[] body;
        try {
            body = JSON.writeValueAsBytes(out);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new UncheckedIOException(e);
        }
        return new FrontAnswer(
                200, Map.of("Content-Type", List.of("application/json; charset=UTF-8"), MARK, List.of("1")), body);
    }

    private PageRendering rendering(Optional<RenderPost> post, boolean mainLoop) {
        return new PageRendering(site.siteId(), post, mainLoop, this::passwordGiven);
    }

    /** Whether the request's post-password cookie holds the password of the post {@code id}. */
    private boolean passwordGiven(PostId id) {
        RoutingContext context = current.getCurrent();
        List<String> cookies =
                context == null ? List.of() : context.request().headers().getAll("Cookie");
        if (cookies.isEmpty()) {
            return false;
        }
        return scope.post(id)
                .filter(PostPasswords::required)
                .map(post -> passCookies.unlocks(post, cookies))
                .orElse(false);
    }
}
