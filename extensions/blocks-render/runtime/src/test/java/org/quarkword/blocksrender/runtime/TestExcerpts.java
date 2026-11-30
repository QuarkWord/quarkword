package org.quarkword.blocksrender.runtime;

import jakarta.annotation.Priority;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import org.quarkword.blocksrender.runtime.chain.ContentTagsFilter;
import org.quarkword.blocksrender.runtime.chain.DoBlocksFilter;
import org.quarkword.blocksrender.runtime.chain.ExcerptAutopFilter;
import org.quarkword.blocksrender.runtime.chain.ExcerptContentTagsFilter;
import org.quarkword.blocksrender.runtime.chain.ExcerptConvertCharsFilter;
import org.quarkword.blocksrender.runtime.chain.ExcerptInsecureHomeUrlFilter;
import org.quarkword.blocksrender.runtime.chain.ExcerptSmiliesFilter;
import org.quarkword.blocksrender.runtime.chain.ExcerptTexturizeFilter;
import org.quarkword.blocksrender.runtime.chain.ExcerptUnautopFilter;
import org.quarkword.blocksrender.runtime.chain.SmiliesFilter;
import org.quarkword.blocksrender.runtime.chain.TexturizeFilter;
import org.quarkword.blocksrender.runtime.chain.TitleCapitalPFilter;
import org.quarkword.blocksrender.runtime.chain.TitleConvertCharsFilter;
import org.quarkword.blocksrender.runtime.chain.TitleTexturizeFilter;
import org.quarkword.blocksrender.runtime.chain.TitleTrimFilter;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.ExcerptFilter;
import org.quarkword.core.Filters;
import org.quarkword.core.GetExcerptFilter;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
import org.quarkword.core.TitleFilter;

/**
 * The {@code the_title}, {@code get_the_excerpt} and {@code the_excerpt} chains outside the container, built on a
 * {@link TestChain}: its {@code the_content} beans without {@code do_blocks} feed the excerpt generation, its
 * shortcode registry the stripper, its pipeline the block remover. The beans are ordered as {@code Filters.ordered}
 * orders them.
 */
final class TestExcerpts {

    private final TestChain chain;
    private final ExcerptBlocks blocks;
    private final List<GetExcerptFilter> getExcerpt;
    private final List<ExcerptFilter> theExcerpt;
    private final List<TitleFilter> theTitle;

    private TestExcerpts(TestChain chain, ContentTags contentTags) {
        this.chain = chain;
        this.blocks = new ExcerptBlocks(chain.pipeline());
        TexturizeFilter texturize = bean(chain, TexturizeFilter.class);
        SmiliesFilter smilies = bean(chain, SmiliesFilter.class);
        List<ContentFilter> inner = new ArrayList<>(chain.beans());
        inner.removeIf(bean -> bean instanceof DoBlocksFilter || bean instanceof ContentTagsFilter);
        this.getExcerpt = List.of(new TrimExcerptFilter(blocks, chain.shortcodes(), inner));
        List<ExcerptFilter> excerptBeans = new ArrayList<>(List.of(
                new ExcerptTexturizeFilter(texturize),
                new ExcerptSmiliesFilter(smilies),
                new ExcerptConvertCharsFilter(),
                new ExcerptAutopFilter(),
                new ExcerptUnautopFilter(chain.shortcodes())));
        if (contentTags != null) {
            excerptBeans.add(new ExcerptContentTagsFilter(contentTags));
        }
        // Task 13: wp_replace_insecure_home_url (10, last) over the chain's options
        excerptBeans.add(new ExcerptInsecureHomeUrlFilter(chain.insecureHomeUrl()));
        this.theExcerpt = ordered(excerptBeans);
        this.theTitle = ordered(List.of(
                new TitleTexturizeFilter(texturize),
                new TitleConvertCharsFilter(),
                new TitleTrimFilter(),
                new TitleCapitalPFilter()));
    }

    static TestExcerpts standard() {
        return of(TestChain.standard());
    }

    static TestExcerpts of(TestChain chain) {
        return new TestExcerpts(chain, null);
    }

    /** Task 9: with {@code wp_filter_content_tags} on {@code the_excerpt} (priority 12) through {@code tags}. */
    static TestExcerpts of(TestChain chain, ContentTags tags) {
        return new TestExcerpts(chain, tags);
    }

    TestChain chain() {
        return chain;
    }

    ExcerptBlocks blocks() {
        return blocks;
    }

    List<GetExcerptFilter> getExcerptBeans() {
        return getExcerpt;
    }

    List<ExcerptFilter> theExcerptBeans() {
        return theExcerpt;
    }

    List<TitleFilter> theTitleBeans() {
        return theTitle;
    }

    /** {@code apply_filters('get_the_excerpt', excerpt, post)}. */
    String getTheExcerpt(String excerpt, RenderContext ctx) {
        return ScopeAccess.run(() -> Filters.apply(getExcerpt, excerpt, (f, v) -> f.apply(v, ctx)));
    }

    /** {@code apply_filters('the_excerpt', excerpt)}. */
    String theExcerpt(String excerpt, RenderContext ctx) {
        return ScopeAccess.run(() -> Filters.apply(theExcerpt, excerpt, (f, v) -> f.apply(v, ctx)));
    }

    /** The REST field: {@code the_excerpt} applied to {@code get_the_excerpt}, outside the loop. */
    String rendered(String excerpt, RenderContext ctx) {
        return ScopeAccess.run(() -> theExcerpt(getTheExcerpt(excerpt, ctx), ctx));
    }

    /** {@code apply_filters('the_title', title)}. */
    String title(String title, RenderContext ctx) {
        return Filters.apply(theTitle, title, (f, v) -> f.apply(v, ctx));
    }

    String title(String title) {
        return title(title, Ctx.NONE);
    }

    static int priority(Object bean) {
        Priority priority = bean.getClass().getAnnotation(Priority.class);
        return priority == null ? 0 : priority.value();
    }

    private static <F> List<F> ordered(List<F> beans) {
        List<F> sorted = new ArrayList<>(beans);
        sorted.sort(Comparator.<F>comparingInt(TestExcerpts::priority)
                .reversed()
                .thenComparing(bean -> bean.getClass().getName()));
        return List.copyOf(sorted);
    }

    private static <T> T bean(TestChain chain, Class<T> type) {
        for (ContentFilter bean : chain.beans()) {
            if (type.isInstance(bean)) {
                return type.cast(bean);
            }
        }
        throw new IllegalStateException("no " + type.getSimpleName() + " in the chain");
    }

    /** A render context with a post and an optional {@code excerpt_length}. */
    record Ctx(Optional<RenderPost> post, OptionalInt excerptLength) implements RenderContext {
        static final Ctx NONE = new Ctx(Optional.empty(), OptionalInt.empty());

        static Ctx of(String content, String excerpt) {
            return new Ctx(Optional.of(TestExcerpts.post(7, content, excerpt)), OptionalInt.empty());
        }

        static Ctx of(String content, String excerpt, int length) {
            return new Ctx(Optional.of(TestExcerpts.post(7, content, excerpt)), OptionalInt.of(length));
        }

        @Override
        public SiteId site() {
            return SiteId.of(1);
        }
    }

    static RenderPost post(long id, String content, String excerpt) {
        return new RenderPost(PostId.of(id), "post", "publish", Optional.empty(), content, excerpt, "", Map.of());
    }
}
