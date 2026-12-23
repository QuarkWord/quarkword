package org.quarkword.theme.runtime;

import io.quarkus.arc.Arc;
import io.quarkus.arc.ArcContainer;
import io.quarkus.qute.RawString;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;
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
 *   <li>The body: a block template through {@link BlockTemplateHtml}, the canvas with no template as its heading, a
 *       Qute template rendered with no data.
 *       The blocks render inside the request's render scope, which first notes the page's render context: the
 *       request's site, scheme, host and post-password cookie, and the main loop when the template's blocks render in
 *       it. Before a Qute template renders, the page's header is marked started (WordPress's {@code get_header}), so
 *       the media it prints before the main loop get WordPress's loading attributes.
 *   <li>Then the head ({@code HeadContributor} beans) and the footer ({@code FooterContributor} beans), so what the
 *       body queued and counted is there when they print. On a classic theme the footer is assembled first, so the
 *       head holds the styles the footer queued, where WordPress's hoist moves them.
 *   <li>Then the document shell ({@link DocumentShell}) around them.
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
        if (template instanceof ResolvedTemplate.Qute) {
            // the Qute template prints the whole page, its header first: WordPress's get_header has run
            scope.ifPresent(RenderScope::startHeader);
        }
        Optional<String> body = switch (template) {
            case ResolvedTemplate.Block block -> Optional.of(blockTemplates.html(block, request, shown));
            case ResolvedTemplate.Canvas canvas -> Optional.of(blockTemplates.noTemplate(shown));
            case ResolvedTemplate.Qute qute -> quteFiles.render(qute.theme(), qute.file(), Map.of());
            case ResolvedTemplate.None none -> Optional.of("");
        };
        if (body.isEmpty()) {
            return failed();
        }
        scope.ifPresent(s -> PrintedStyles.of(s).bodyRendered(s.assets().styles()));
        PageContext page = new PageContext(
                request,
                shown,
                password == null ? PasswordState.NOT_REQUIRED : password,
                template,
                theme,
                links.siteUrl());
        String head;
        String footer;
        if (theme.active().blockTheme()) {
            head = assembler.head(page);
            footer = assembler.footer(page);
        } else {
            // a classic theme's head holds what the footer queued too, as WordPress's hoist moves it there
            footer = assembler.footer(page);
            head = assembler.head(page);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("lang", new RawString(languageAttributes()));
        data.put("charset", new RawString(charset()));
        data.put("head", new RawString(head));
        data.put("bodyClass", new RawString(String.join(" ", bodyClasses.classes(request, shown, List.of()))));
        data.put("bodyOpen", new RawString(""));
        data.put("body", new RawString(body.get()));
        data.put("footer", new RawString(footer));
        Optional<String> html = shell.render(theme, data);
        if (html.isEmpty()) {
            return failed();
        }
        return new FrontAnswer(request.status(), Map.of(), html.get().getBytes(StandardCharsets.UTF_8));
    }

    /** A theme file that failed: 500 and an empty body (the error is logged where it failed). */
    private static FrontAnswer failed() {
        return new FrontAnswer(500, Map.of(), NOTHING);
    }

    /**
     * WordPress's {@code language_attributes()} for an HTML page: {@code lang="..."} from {@code get_bloginfo('language')},
     * the site's {@code WPLANG} option ({@code en_US} when PHP reads it as empty) with {@code _} written {@code -},
     * attribute-escaped.
     */
    private String languageAttributes() {
        String locale = site.options().string("WPLANG", "");
        if (locale.isEmpty() || locale.equals("0")) {
            locale = "en_US";
        }
        return "lang=\"" + Kses.escAttr(locale.replace('_', '-')) + "\"";
    }

    /** {@code bloginfo('charset')}: the site's {@code blog_charset} option, {@code UTF-8} when empty, escaped. */
    private String charset() {
        String charset = site.options().string("blog_charset", "");
        return Kses.escAttr(charset.isEmpty() ? "UTF-8" : charset);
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
