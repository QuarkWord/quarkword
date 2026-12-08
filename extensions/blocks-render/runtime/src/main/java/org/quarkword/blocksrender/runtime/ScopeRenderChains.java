package org.quarkword.blocksrender.runtime;

import io.quarkus.arc.All;
import io.quarkus.arc.InstanceHandle;
import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.UnaryOperator;
import org.jboss.logging.Logger;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.MainQueryView;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.runtime.chain.AutoEmbedFilter;
import org.quarkword.blocksrender.runtime.chain.DoShortcodeFilter;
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
import org.quarkword.core.TitleFilter;
import org.quarkword.lib.wpblocks.BlockParseException;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PasswordForms;
import org.quarkword.posts.PostPasswords;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.PostTitles;

/** The shared render chains on the application's chain beans, in the request's render scope. */
@ApplicationScoped
public class ScopeRenderChains implements RenderChains {

    private static final Logger LOG = Logger.getLogger(ScopeRenderChains.class);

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
    BlockRenders renders;

    @Inject
    LinkBuilder links;

    @Inject
    MainQueryView view;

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

    private List<TitleFilter> titleFilters;
    private List<ContentFilter> contentFilters;
    private List<GetExcerptFilter> getExcerptFilters;
    private List<ExcerptFilter> excerptFilters;

    @PostConstruct
    void order() {
        titleFilters = Filters.ordered(titleHandles);
        contentFilters = Filters.ordered(contentHandles);
        getExcerptFilters = Filters.ordered(getExcerptHandles);
        excerptFilters = Filters.ordered(excerptHandles);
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
        return PasswordForms.html(post, view.loginUrl(), links.post(post), view.passwordFormInvalid(post.id()));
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

    /** The seven steps, with {@code around} wrapped around the {@code do_blocks} step. */
    private String applyBlockContentFilters(
            String content, String contentTagsContext, UnaryOperator<UnaryOperator<String>> around) {
        RenderScope scope = ScopeAccess.current();
        RenderContext outer = scope.renderContext();
        RenderContext ctx =
                new ItemContext(outer.site(), scope.currentPost(), outer.mainLoop(), outer, OptionalInt.empty());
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
     * A render context for a post with the outer request's scheme, host and password verdicts, and an excerpt length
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
    }
}
