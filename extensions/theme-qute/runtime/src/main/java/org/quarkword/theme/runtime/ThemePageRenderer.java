package org.quarkword.theme.runtime;

import io.quarkus.arc.Arc;
import io.quarkus.arc.ArcContainer;
import io.quarkus.qute.RawString;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.core.PostId;
import org.quarkword.core.RemovedFilters;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteId;
import org.quarkword.front.FrontAnswer;
import org.quarkword.front.FrontRenderer;
import org.quarkword.front.FrontRequest;
import org.quarkword.front.FrontUrls;
import org.quarkword.front.PostUnlocks;
import org.quarkword.front.Viewer;
import org.quarkword.front.runtime.CurrentPage;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostPasswords;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.theme.ActiveThemeView;
import org.quarkword.theme.BlockTemplateHtml;
import org.quarkword.theme.BodyClasses;
import org.quarkword.theme.PageContext;
import org.quarkword.theme.ResolvedTemplate;
import org.quarkword.theme.TemplateResolver;
import org.quarkword.theme.ThemeRegistry;
import org.quarkword.theme.runtime.qute.PageApi;
import org.quarkword.theme.runtime.qute.PageTokens;
import org.quarkword.theme.runtime.qute.PostApis;
import org.quarkword.theme.runtime.qute.QutePage;
import org.quarkword.theme.runtime.qute.QutePage.Kind;
import org.quarkword.theme.runtime.styles.BlockCanvasStyles;
import org.quarkword.theme.runtime.styles.PrintedStyles;

/**
 * The front end's renderer while the theme module is present: a page of the site's active theme, printed as WordPress
 * prints it, the body first.
 *
 * <ol>
 *   <li>A {@code HEAD} request is answered with its status and no body; nothing is rendered, as WordPress exits
 *       before the template.
 *   <li>The template is resolved ({@link TemplateResolver}); when the attachment getter's template wins, the
 *       {@code prepend_attachment} content filter is taken off for the request ({@link RemovedFilters}), as WordPress's
 *       template loader takes it off.
 *   <li>A classic theme with no template for the request (its only index an {@code index.php} file, which QuarkWord
 *       never runs) answers an empty page: no document, head or footer.
 *   <li>The blocks render inside the request's render scope, which first notes the page's render context: the
 *       request's site, scheme, host and post-password cookie, and the main loop when the template's blocks render in
 *       it. A block template renders through {@link BlockTemplateHtml}, and the canvas with no template as its
 *       heading, before anything else, as on WordPress's block canvas.
 *   <li>The document shell ({@link DocumentShell}) renders once, with the page's roots of the Qute API
 *       ({@link QutePage}), the main query's posts among them ({@link PostApis}). For a Qute template the page's
 *       header is marked started first (WordPress's {@code get_header}), so the media the shell prints before the
 *       main loop get WordPress's loading attributes; the template renders where the shell first prints {@code body}
 *       (a repeated {@code body} prints the same text), and the page's footer is marked started (WordPress's
 *       {@code get_footer}) when it is done, or when the pass ends if the shell never prints {@code body}. For
 *       {@code head} and {@code footer} the shell prints the page's stand-ins ({@link PageTokens}); on a block theme's
 *       Qute page the head's styles are taken when the shell first prints {@code head}
 *       ({@link BlockCanvasStyles#headReached}), so the blocks it rendered above the head count as WordPress's blocks
 *       rendered before its head.
 *   <li>Then the head ({@code HeadContributor} beans) and the footer ({@code FooterContributor} beans), so what the
 *       page queued and counted is there when they print; they take the place of their stand-ins. On a classic theme
 *       the footer is assembled first, so the head holds the styles the footer queued, where WordPress's hoist moves
 *       them.
 * </ol>
 *
 * A Qute file that does not parse or fails to render answers 500 with an empty body. Nothing is kept between pages;
 * every page reads the current site's options and active theme.
 */
@ApplicationScoped
public class ThemePageRenderer implements FrontRenderer {

    /** WordPress's name of the content filter an attachment template takes off. */
    static final String PREPEND_ATTACHMENT = "prepend_attachment";

    private static final byte[] NOTHING = new byte[0];

    @Inject
    CurrentPage currentPage;

    @Inject
    ThemeRegistry registry;

    @Inject
    TemplateResolver resolver;

    @Inject
    RemovedFilters removedFilters;

    @Inject
    BlockTemplateHtml blockTemplates;

    @Inject
    QuteFiles quteFiles;

    @Inject
    DocumentShell shell;

    @Inject
    PageAssembler assembler;

    @Inject
    BodyClasses bodyClasses;

    @Inject
    SiteContext site;

    @Inject
    LinkBuilder links;

    @Inject
    FrontUrls urls;

    @Inject
    Posts posts;

    @Inject
    PostUnlocks unlocks;

    @Inject
    BlockRenders renders;

    @Inject
    PageApi api;

    @Inject
    PostApis postApis;

    @Inject
    BlockCanvasStyles canvasStyles;

    /** The source of each page's stand-ins for its head and footer. */
    private final SecureRandom random = new SecureRandom();

    /** The render context of a page: the request's part, and the main loop's flag of the template pass. */
    private record PageRendering(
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

    @Override
    public FrontAnswer render(FrontRequest request, Viewer viewer, PasswordState password) {
        Objects.requireNonNull(request, "request");
        Optional<CurrentPage.Page> current = currentPage();
        if (current.map(page -> page.entry().method()).filter("HEAD"::equals).isPresent()) {
            return new FrontAnswer(request.status(), Map.of(), NOTHING);
        }
        Viewer shown = viewer == null ? Viewer.anonymous() : viewer;
        ActiveThemeView theme = registry.active();
        ResolvedTemplate template = resolver.resolve(request, shown);
        if (template instanceof ResolvedTemplate.None) {
            // a classic theme with no template for the request: WordPress runs a PHP file QuarkWord never runs
            return new FrontAnswer(request.status(), Map.of(), NOTHING);
        }
        if ("attachment".equals(template.type())
                && (template instanceof ResolvedTemplate.Block || template instanceof ResolvedTemplate.Qute)) {
            removedFilters.remove(PREPEND_ATTACHMENT);
        }
        Optional<RenderScope> scope = scope();
        scope.ifPresent(s -> s.noteRenderContext(rendering(request, template, current)));
        boolean qute = template instanceof ResolvedTemplate.Qute;
        if (qute) {
            // the Qute template prints the whole page, its header first: WordPress's get_header has run
            scope.ifPresent(RenderScope::startHeader);
            if (!theme.active().blockTheme()) {
                // a classic theme's head, and its wp_enqueue_scripts, run before its content renders
                scope.ifPresent(s -> PrintedStyles.of(s).enqueueScriptsRan());
            }
        }
        // a block template (or the canvas) renders before anything else, as WordPress's block canvas renders it first
        String blockBody = switch (template) {
            case ResolvedTemplate.Block block -> blockTemplates.html(block, request, shown);
            case ResolvedTemplate.Canvas canvas -> blockTemplates.noTemplate(shown);
            case ResolvedTemplate.Qute ignored -> "";
            case ResolvedTemplate.None none -> "";
        };
        PageTokens tokens = PageTokens.create(random);
        PageContext context = new PageContext(
                request,
                shown,
                password == null ? PasswordState.NOT_REQUIRED : password,
                template,
                theme,
                links.siteUrl());
        // the main query's posts, shared by the roots posts and post
        PostApis.PagePosts[] posts = new PostApis.PagePosts[1];
        Supplier<PostApis.PagePosts> pagePosts = () -> {
            if (posts[0] == null) {
                posts[0] = postApis.posts(request);
            }
            return posts[0];
        };
        QutePage[] page = new QutePage[1];
        boolean[] bodyFailed = new boolean[1];
        page[0] = QutePage.builder()
                .root("lang", () -> new RawString(languageAttributes()))
                .root("charset", () -> new RawString(Kses.escAttr(api.charset())))
                .root("head", () -> {
                    // a block theme's Qute page takes its head's styles when the shell first prints the head (a root
                    // is computed once), as WordPress's head prints before a PHP template's content
                    canvasStyles.headReached(context);
                    return tokens.head();
                })
                .root(
                        "bodyClass",
                        () -> new RawString(String.join(" ", bodyClasses.classes(request, shown, List.of()))))
                .root("bodyOpen", () -> new RawString(""))
                .root("body", () -> {
                    if (!(template instanceof ResolvedTemplate.Qute slot)) {
                        return new RawString(blockBody);
                    }
                    // the page's template renders where the shell prints the body, once; then the footer starts
                    Optional<String> text = quteFiles.render(slot.theme(), slot.file(), page[0].as(Kind.TEMPLATE));
                    scope.ifPresent(RenderScope::startFooter);
                    bodyFailed[0] = text.isEmpty();
                    return new RawString(text.orElse(""));
                })
                .root("footer", () -> {
                    // what was queued and stored so far is the body's, as WordPress's wp_footer reads it
                    scope.ifPresent(s -> PrintedStyles.of(s).footerStarted(s));
                    return tokens.footer();
                })
                .root("site", api::site)
                .root("request", () -> api.request(request))
                .root("posts", pagePosts::get)
                .root("post", () -> postApis.global(pagePosts.get()))
                .build(Kind.SHELL);
        Optional<String> html = shell.render(theme, page[0]);
        if (html.isEmpty() || bodyFailed[0]) {
            return failed();
        }
        if (qute) {
            // a shell that never printed the body: the page's footer starts when the pass ends
            scope.ifPresent(RenderScope::startFooter);
        }
        scope.ifPresent(s -> PrintedStyles.of(s).bodyRendered(s.assets().styles()));
        String headMarkup;
        String footer;
        if (theme.active().blockTheme()) {
            headMarkup = assembler.head(context);
            footer = assembler.footer(context);
        } else {
            // a classic theme's head holds what the footer queued too, as WordPress's hoist moves it there
            footer = assembler.footer(context);
            headMarkup = assembler.head(context);
        }
        String filled = tokens.fill(html.get(), headMarkup, footer);
        return new FrontAnswer(request.status(), Map.of(), filled.getBytes(StandardCharsets.UTF_8));
    }

    /** A theme file that failed: 500 and an empty body (the error is logged where it failed). */
    private static FrontAnswer failed() {
        return new FrontAnswer(500, Map.of(), NOTHING);
    }

    /**
     * WordPress's {@code language_attributes()} for an HTML page: {@code lang="..."} from
     * {@code get_bloginfo('language')} ({@link PageApi#language()}), attribute-escaped.
     */
    private String languageAttributes() {
        return "lang=\"" + Kses.escAttr(api.language()) + "\"";
    }

    /** The request's render scope; empty outside a request and outside any render. */
    private Optional<RenderScope> scope() {
        try {
            return Optional.of(renders.scope());
        } catch (IllegalStateException e) {
            return Optional.empty();
        }
    }

    /** The front-end page being rendered, as the front end noted it; empty outside a request. */
    private Optional<CurrentPage.Page> currentPage() {
        ArcContainer container = Arc.container();
        if (container == null || !container.requestContext().isActive()) {
            return Optional.empty();
        }
        return currentPage.page();
    }

    /**
     * The page's render context: the request's site, scheme and host, the global post (the shown post, else the main
     * query's first), the main loop when the template's blocks render in it, and the posts the request's
     * post-password cookie unlocks.
     */
    private RenderContext rendering(
            FrontRequest request, ResolvedTemplate template, Optional<CurrentPage.Page> current) {
        boolean mainLoop = template instanceof ResolvedTemplate.Block block && blockTemplates.inTheLoop(block, request);
        Optional<PostSnapshot> global = request.shownPost().isPresent()
                ? request.shownPost()
                : request.posts().posts().stream().findFirst();
        Optional<String> host = current.map(page -> page.entry().host()).filter(value -> !value.isEmpty());
        return new PageRendering(
                site.siteId(), global.map(PostSnapshot::renderPost), mainLoop, urls.isSsl(), host, this::passwordGiven);
    }

    /** Whether the request's post-password cookie unlocks the post {@code id}, a post with a password. */
    private boolean passwordGiven(PostId id) {
        return posts.find(id)
                .filter(PostPasswords::required)
                .map(unlocks::unlocked)
                .orElse(false);
    }
}
