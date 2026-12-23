package org.quarkword.blocksrender.runtime;

import io.quarkus.arc.All;
import io.quarkus.arc.InstanceHandle;
import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.UnaryOperator;
import org.jboss.logging.Logger;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.LoopItem;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.MainQueryView;
import org.quarkword.blocksrender.Queried;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.StyleRegistry;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.blocksrender.runtime.chain.AutoEmbedFilter;
import org.quarkword.blocksrender.runtime.chain.DoShortcodeFilter;
import org.quarkword.blocksrender.runtime.chain.RunShortcodeFilter;
import org.quarkword.blocksrender.runtime.chain.ShortcodeUnautopFilter;
import org.quarkword.blocksrender.runtime.chain.SmiliesFilter;
import org.quarkword.blocksrender.runtime.chain.TexturizeFilter;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.ExcerptFilter;
import org.quarkword.core.Filters;
import org.quarkword.core.GetExcerptFilter;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
import org.quarkword.core.TermDescriptionFilter;
import org.quarkword.core.TitleFilter;
import org.quarkword.lib.phpurl.PhpUrls;
import org.quarkword.lib.wpblocks.BlockParseException;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.ContentPages;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PasswordForms;
import org.quarkword.posts.PostPasswords;
import org.quarkword.posts.PostPermissions;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.PostTitles;
import org.quarkword.posts.PostTypes;

/** The shared render chains on the application's chain beans, in the request's render scope. */
@ApplicationScoped
public class ScopeRenderChains implements RenderChains {

    private static final Logger LOG = Logger.getLogger(ScopeRenderChains.class);

    /** The stylesheet the password form's button needs under a block theme. */
    private static final String BUTTON_STYLE = "wp-block-button";

    private static final Kses KSES = Kses.wordPress();

    /** The content-tags context of a block template's text. */
    private static final String TEMPLATE_CONTEXT = "template";

    @Inject
    @All
    List<InstanceHandle<TitleFilter>> titleHandles;

    @Inject
    @All
    List<InstanceHandle<ContentFilter>> contentHandles;

    @Inject
    @All
    List<InstanceHandle<GetExcerptFilter>> getExcerptHandles;

    @Inject
    @All
    List<InstanceHandle<ExcerptFilter>> excerptHandles;

    @Inject
    @All
    List<InstanceHandle<TermDescriptionFilter>> termDescriptionHandles;

    @Inject
    BlockRenders renders;

    @Inject
    LinkBuilder links;

    @Inject
    MainQueryView view;

    @Inject
    ThemeSupports theme;

    @Inject
    PostTypes postTypes;

    @Inject
    StyleRegistry styles;

    @Inject
    Pipeline pipeline;

    @Inject
    ShortcodeUnautopFilter shortcodeUnautop;

    @Inject
    DoShortcodeFilter doShortcode;

    @Inject
    TexturizeFilter texturize;

    @Inject
    SmiliesFilter smilies;

    @Inject
    ContentTags contentTags;

    @Inject
    AutoEmbedFilter autoEmbed;

    @Inject
    RunShortcodeFilter runShortcode;

    @Inject
    EmbedShortcode embed;

    private List<TitleFilter> titleFilters;
    private List<ContentFilter> contentFilters;
    private List<GetExcerptFilter> getExcerptFilters;
    private List<ExcerptFilter> excerptFilters;
    private List<TermDescriptionFilter> termDescriptionFilters;

    @PostConstruct
    void order() {
        titleFilters = Filters.ordered(titleHandles);
        contentFilters = Filters.ordered(contentHandles);
        getExcerptFilters = Filters.ordered(getExcerptHandles);
        excerptFilters = Filters.ordered(excerptHandles);
        termDescriptionFilters = Filters.ordered(termDescriptionHandles);
    }

    @Override
    public ContentState contentState(PostSnapshot post) {
        Objects.requireNonNull(post, "post");
        return ScopeAccess.run(() -> {
            Optional<MainQuery> query = ScopeAccess.current().mainQuery();
            int pages = ContentPages.count(post.content());
            boolean setUp = query.isPresent() && setUpBy(query.get(), post);
            int page = setUp ? Math.max(query.get().page(), 1) : 1;
            boolean more = query.isPresent()
                    && query.get().queried().orElse(null) instanceof Queried.Post queried
                    && samePost(queried.post(), post)
                    && (query.get().is("is_page") || query.get().is("is_single"));
            if (pages > 1 && page > 1) {
                more = true;
            }
            return new ContentState(page, pages, more, pages > 1);
        });
    }

    /**
     * Whether the main loop set {@code post} up: its global post or one of its posts. A secondary loop's items take
     * their own query's flags only as the post data ({@link #contentState()}), never here.
     */
    private static boolean setUpBy(MainQuery query, PostSnapshot post) {
        return query.globalPost().filter(global -> samePost(global, post)).isPresent()
                || query.posts().stream().anyMatch(listed -> samePost(listed, post));
    }

    private static boolean samePost(PostSnapshot a, PostSnapshot b) {
        return a.id().equals(b.id()) && a.site().equals(b.site());
    }

    @Override
    public String getTheContent(PostSnapshot post) {
        Objects.requireNonNull(post, "post");
        return ScopeAccess.run(() -> {
            if (passwordRequired(post)) {
                return passwordForm(post);
            }
            ContentState state = contentState(post);
            String label = "<span aria-label=\"Continue reading " + titleAttribute(post) + "\">(more&hellip;)</span>";
            return ContentPages.shown(
                    post.content(), post.id().value(), state.page(), state.more(), links.post(post), label);
        });
    }

    @Override
    public String getTheContent() {
        return ScopeAccess.run(() -> {
            Optional<PostSnapshot> global = globalPost();
            if (global.isEmpty()) {
                return "";
            }
            PostSnapshot post = global.get();
            if (passwordRequired(post)) {
                return passwordForm(post);
            }
            Optional<PostData> data = postData();
            if (data.isEmpty()) {
                return "";
            }
            PostSnapshot shown = data.get().post();
            if (!samePost(shown, post) && passwordRequired(shown)) {
                // a protected post's content never shows through another post's blocks: its own password form, as on
                // its own page (WordPress shows the content here)
                return passwordForm(shown);
            }
            ContentState state = data.get().state();
            String label = "<span aria-label=\"Continue reading " + titleAttribute(post) + "\">(more&hellip;)</span>";
            return ContentPages.shown(
                    data.get().post().content(),
                    post.id().value(),
                    state.page(),
                    state.more(),
                    links.post(post),
                    label);
        });
    }

    @Override
    public Optional<ContentState> contentState() {
        return ScopeAccess.run(() -> postData().map(PostData::state));
    }

    /** The post data's post and its page state; empty without a readable post. */
    private record PostData(PostSnapshot post, ContentState state) {}

    /**
     * WordPress's post data globals: the post the last loop item, reset or setup set up, with the page and more flag
     * of the query that did; until one does, the global post with the main query's flags. Empty when there is no such
     * post or the viewer may not read it.
     */
    private Optional<PostData> postData() {
        RequestRenderScope scope = ScopeAccess.currentImpl();
        Optional<RequestRenderScope.PostData> data = scope.postData();
        if (data.isEmpty()) {
            return globalPost().map(post -> new PostData(post, contentState(post)));
        }
        LoopItem item = data.get().item();
        return snapshot(scope, data.get().post()).map(post -> {
            if (item.mainQuery()) {
                return new PostData(post, contentState(post));
            }
            int pages = ContentPages.count(post.content());
            int page = item.page();
            return new PostData(post, new ContentState(page, pages, pages > 1 && page > 1, pages > 1));
        });
    }

    /** The global post: the scope's current post as the request shows it ({@link #snapshot}). */
    private Optional<PostSnapshot> globalPost() {
        RequestRenderScope scope = ScopeAccess.currentImpl();
        return scope.currentPost().flatMap(post -> snapshot(scope, post));
    }

    /**
     * {@code post} as the request shows it: the main query's global post when it is that post (with a preview's
     * changes), else as the viewer may read it.
     */
    private static Optional<PostSnapshot> snapshot(RequestRenderScope scope, RenderPost post) {
        Optional<PostSnapshot> global = scope.mainQuery()
                .flatMap(MainQuery::globalPost)
                .filter(main -> main.id().equals(post.id()));
        return global.isPresent() ? global : scope.post(post.id());
    }

    /** {@code the_title_attribute} of {@code post}: its front-end title, tags stripped, attribute-escaped. */
    private String titleAttribute(PostSnapshot post) {
        String title = title(post);
        return title.isEmpty() ? "" : Kses.escAttr(Kses.stripTags(title));
    }

    @Override
    public String linkPages(PostSnapshot post) {
        Objects.requireNonNull(post, "post");
        return ScopeAccess.run(() -> linkPages(post, contentState(post)));
    }

    @Override
    public String linkPages() {
        return ScopeAccess.run(() -> {
            Optional<PostSnapshot> global = globalPost();
            if (global.isEmpty()) {
                return "";
            }
            return postData().map(data -> linkPages(global.get(), data.state())).orElse("");
        });
    }

    /** {@code wp_link_pages} with the page state {@code state}, every address one of {@code post}'s pages. */
    private String linkPages(PostSnapshot post, ContentState state) {
        if (!state.multipage()) {
            return "";
        }
        Optional<MainQuery> query = ScopeAccess.current().mainQuery();
        Optional<Map<String, Object>> previewArgs =
                query.filter(q -> q.is("is_preview")).map(q -> previewArgs(q, post));
        StringBuilder html = new StringBuilder("<p class=\"post-nav-links\">Pages:");
        for (int i = 1; i <= state.pages(); i++) {
            html.append(' ');
            if (i != state.page() || (!state.more() && state.page() == 1)) {
                html.append("<a href=\"")
                        .append(KSES.escUrl(pageLink(post, i, previewArgs)))
                        .append("\" class=\"post-page-numbers\">")
                        .append(i)
                        .append("</a>");
            } else {
                html.append("<span class=\"post-page-numbers current\" aria-current=\"page\">")
                        .append(i)
                        .append("</span>");
            }
        }
        return html.append("</p>").toString();
    }

    /** {@code _wp_link_page(i)}'s address: the page's link, through {@code get_preview_post_link} in a preview. */
    private String pageLink(PostSnapshot post, int page, Optional<Map<String, Object>> previewArgs) {
        String url = links.postPage(post, page);
        if (previewArgs.isEmpty()
                || !postTypes
                        .find(post.type())
                        .map(PostPermissions::typeViewable)
                        .orElse(false)) {
            return url;
        }
        return PhpUrls.addQueryArg(previewArgs.get(), url);
    }

    /**
     * The arguments a preview adds to a page link: the request's {@code preview_id} and {@code preview_nonce},
     * unslashed, for a post that is not a draft when both are set; then {@code preview=true}.
     */
    private static Map<String, Object> previewArgs(MainQuery query, PostSnapshot post) {
        Map<String, Object> args = new LinkedHashMap<>();
        Object id = query.get().get("preview_id");
        Object nonce = query.get().get("preview_nonce");
        if (!post.status().equals("draft") && id != null && nonce != null) {
            args.put("preview_id", unslash(id));
            args.put("preview_nonce", unslash(nonce));
        }
        args.put("preview", "true");
        return args;
    }

    /** WordPress's {@code wp_unslash}: PHP's {@code stripslashes} on every string, through nested arrays. */
    private static Object unslash(Object value) {
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> out = new LinkedHashMap<>();
            map.forEach((key, nested) -> out.put((String) key, unslash(nested)));
            return out;
        }
        String text = (String) value;
        if (text.indexOf('\\') < 0) {
            return text;
        }
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c != '\\') {
                out.append(c);
            } else if (i + 1 < text.length()) {
                char next = text.charAt(++i);
                out.append(next == '0' ? '\u0000' : next);
            }
        }
        return out.toString();
    }

    @Override
    public String contentFilters(String text) {
        Objects.requireNonNull(text, "text");
        return ScopeAccess.run(() -> {
            RenderScope scope = ScopeAccess.current();
            RenderContext outer = scope.renderContext();
            RenderContext ctx = new ItemContext(
                    outer.site(),
                    scope.currentPost(),
                    outer.mainLoop() || scope.inTheLoop(),
                    outer,
                    OptionalInt.empty());
            return Filters.apply(contentFilters, text, (filter, value) -> filter.apply(value, ctx));
        });
    }

    @Override
    public String texturize(String text) {
        Objects.requireNonNull(text, "text");
        return ScopeAccess.run(() -> texturize.apply(text, ScopeAccess.current().renderContext()));
    }

    @Override
    public String termDescription(String description) {
        Objects.requireNonNull(description, "description");
        return ScopeAccess.run(() -> {
            RenderContext ctx = ScopeAccess.current().renderContext();
            return Filters.apply(termDescriptionFilters, description, (filter, value) -> filter.apply(value, ctx));
        });
    }

    @Override
    public String termTitle(String name, String taxonomy) {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(taxonomy, "taxonomy");
        if (!taxonomy.equals("category") && !taxonomy.equals("post_tag")) {
            return name;
        }
        return ScopeAccess.run(
                () -> Kses.stripTags(texturize.apply(name, ScopeAccess.current().renderContext())));
    }

    @Override
    public String filterTitle(String text, PostSnapshot post) {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(post, "post");
        return ScopeAccess.run(() -> {
            RenderContext ctx = itemContext(post);
            return Filters.apply(titleFilters, text, (filter, value) -> filter.apply(value, ctx));
        });
    }

    @Override
    public String title(PostSnapshot post) {
        Objects.requireNonNull(post, "post");
        return ScopeAccess.run(() -> {
            RenderContext ctx = itemContext(post);
            return Filters.apply(
                    titleFilters, PostTitles.prefixed(post, post.title()), (filter, value) -> filter.apply(value, ctx));
        });
    }

    @Override
    public boolean passwordRequired(PostSnapshot post) {
        Objects.requireNonNull(post, "post");
        return PostPasswords.required(post)
                && !ScopeAccess.run(() -> ScopeAccess.current().renderContext().passwordGiven(post.id()));
    }

    @Override
    public String passwordForm(PostSnapshot post) {
        Objects.requireNonNull(post, "post");
        boolean blockTheme = theme.blockTheme();
        String form = PasswordForms.html(
                post, view.loginUrl(), links.post(post), view.passwordFormInvalid(post.id()), blockTheme);
        // wp_style_is(handle, 'registered') at this moment, as WordPress asks before it enqueues
        if (blockTheme && styles.registered(BUTTON_STYLE)) {
            ScopeAccess.run(() -> {
                ScopeAccess.current().assets().enqueueStyle(BUTTON_STYLE);
                return null;
            });
        }
        return form;
    }

    @Override
    public String content(PostSnapshot post) {
        Objects.requireNonNull(post, "post");
        return ScopeAccess.run(() -> renders.withLoopPost(post.renderPost(), () -> {
            RenderContext ctx = itemContext(post);
            String shown = passwordRequired(post) ? passwordForm(post) : post.content();
            return Filters.apply(contentFilters, shown, (filter, value) -> filter.apply(value, ctx))
                    .replace("]]>", "]]&gt;");
        }));
    }

    @Override
    public String excerpt(PostSnapshot post) {
        Objects.requireNonNull(post, "post");
        return ScopeAccess.run(() -> renders.withLoopPost(post.renderPost(), () -> {
            RenderContext ctx = itemContext(post);
            String excerpt = theExcerptSource(post, ctx);
            return Filters.apply(excerptFilters, excerpt, (filter, value) -> filter.apply(value, ctx));
        }));
    }

    @Override
    public String getExcerpt(PostSnapshot post, ExcerptOverrides overrides) {
        Objects.requireNonNull(post, "post");
        Objects.requireNonNull(overrides, "overrides");
        return ScopeAccess.run(() -> {
            RequestRenderScope scope = ScopeAccess.currentImpl();
            RenderContext ctx = new ItemContext(
                    post.site(), Optional.of(post.renderPost()), false, scope.renderContext(), overrides.length());
            return scope.withExcerptMore(overrides.more(), () -> theExcerptSource(post, ctx));
        });
    }

    /** {@code get_the_excerpt}: the protected literal while the password is required, else the chain. */
    private String theExcerptSource(PostSnapshot post, RenderContext ctx) {
        return passwordRequired(post)
                ? PasswordForms.PROTECTED_EXCERPT
                : Filters.apply(getExcerptFilters, post.excerpt(), (filter, value) -> filter.apply(value, ctx));
    }

    @Override
    public String blockContentFilters(String content, String contentTagsContext) {
        Objects.requireNonNull(content, "content");
        Objects.requireNonNull(contentTagsContext, "contentTagsContext");
        return ScopeAccess.run(() -> applyBlockContentFilters(content, contentTagsContext, UnaryOperator.identity()));
    }

    @Override
    public Optional<String> blockContentFilters(
            String content, String contentTagsContext, String guardKind, String guardKey) {
        Objects.requireNonNull(content, "content");
        Objects.requireNonNull(contentTagsContext, "contentTagsContext");
        Objects.requireNonNull(guardKind, "guardKind");
        Objects.requireNonNull(guardKey, "guardKey");
        return ScopeAccess.run(() -> {
            RequestRenderScope scope = ScopeAccess.currentImpl();
            if (scope.marked(guardKind, guardKey)) {
                return Optional.<String>empty();
            }
            // the key is held around do_blocks only; were it taken meanwhile, do_blocks renders nothing
            return Optional.of(applyBlockContentFilters(
                    content,
                    contentTagsContext,
                    doBlocks -> html -> scope.guarded(guardKind, guardKey, () -> doBlocks.apply(html))
                            .orElse("")));
        });
    }

    @Override
    public String runEmbedShortcode(String content) {
        Objects.requireNonNull(content, "content");
        return ScopeAccess.run(() -> {
            try {
                return runShortcode.apply(content, chainContext());
            } finally {
                // the cache writes of this run_shortcode, in one write per post
                embed.flush();
            }
        });
    }

    @Override
    public String autoembed(String content) {
        Objects.requireNonNull(content, "content");
        return ScopeAccess.run(() -> autoEmbed.apply(content, chainContext()));
    }

    @Override
    public String expandShortcodes(String content) {
        Objects.requireNonNull(content, "content");
        return ScopeAccess.run(() -> {
            RenderContext ctx = chainContext();
            return doShortcode.apply(shortcodeUnautop.apply(content, ctx), ctx);
        });
    }

    @Override
    public String templateText(String html) {
        Objects.requireNonNull(html, "html");
        return ScopeAccess.run(() -> {
            RenderContext ctx = chainContext();
            String text = texturize.apply(html, ctx);
            text = smilies.apply(text, ctx);
            return contentTags.filter(text, TEMPLATE_CONTEXT, ctx);
        });
    }

    /** The render context a content step runs in here: the scope's current post, the outer request's rest. */
    private static RenderContext chainContext() {
        RenderScope scope = ScopeAccess.current();
        RenderContext outer = scope.renderContext();
        return new ItemContext(outer.site(), scope.currentPost(), outer.mainLoop(), outer, OptionalInt.empty());
    }

    /** The seven steps, with {@code around} wrapped around the {@code do_blocks} step. */
    private String applyBlockContentFilters(
            String content, String contentTagsContext, UnaryOperator<UnaryOperator<String>> around) {
        RenderContext ctx = chainContext();
        String html = shortcodeUnautop.apply(content, ctx);
        html = doShortcode.apply(html, ctx);
        UnaryOperator<String> doBlocks = text -> {
            try {
                // do_blocks itself: the wpautop guard belongs to the_content's own do_blocks step
                return pipeline.doBlocks(text, ctx);
            } catch (BlockParseException e) {
                LOG.warnf("the block parser stopped in do_blocks (%s); the content is left as stored", e.getMessage());
                return text;
            }
        };
        html = around.apply(doBlocks).apply(html);
        html = texturize.apply(html, ctx);
        html = smilies.apply(html, ctx);
        html = contentTags.filter(html, contentTagsContext, ctx);
        return autoEmbed.apply(html, ctx);
    }

    /** The render context of {@code post} as a loop item: the post, outside the main loop, the outer request's rest. */
    private static RenderContext itemContext(PostSnapshot post) {
        RenderContext outer = ScopeAccess.current().renderContext();
        return new ItemContext(post.site(), Optional.of(post.renderPost()), false, outer, OptionalInt.empty());
    }

    /**
     * A render context for a post with the outer request's scheme, host, password verdicts and REST flag, and an excerpt length
     * when a {@code get_the_excerpt} call overrides it.
     */
    private record ItemContext(
            SiteId site, Optional<RenderPost> post, boolean mainLoop, RenderContext outer, OptionalInt excerptLength)
            implements DerivedRenderContext {

        @Override
        public boolean passwordGiven(PostId id) {
            return outer.passwordGiven(id);
        }

        @Override
        public boolean secure() {
            return outer.secure();
        }

        @Override
        public Optional<String> requestHost() {
            return outer.requestHost();
        }

        @Override
        public boolean servingRest() {
            return outer.servingRest();
        }

        @Override
        public Optional<Object> queryParameter(String name) {
            return outer.queryParameter(name);
        }
    }
}
