package org.quarkword.blocksrender.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.arc.All;
import io.quarkus.arc.Arc;
import io.quarkus.arc.InstanceHandle;
import io.quarkus.arc.ManagedContext;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.ShortcodeProvider;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.ExcerptFilter;
import org.quarkword.core.Filters;
import org.quarkword.core.GetExcerptFilter;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
import org.quarkword.core.TitleFilter;
import org.quarkword.lib.wpshortcode.ShortcodeHandler;

/**
 * The {@code the_title}, {@code get_the_excerpt} and {@code the_excerpt} chains wired by CDI: the beans in
 * WordPress's order, a generated excerpt of block content and a manual excerpt as the REST API renders them, a title,
 * and the request's content-chain state left untouched by the excerpt, on both databases.
 */
class ExcerptChainDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = BlocksRenderApp.with(ExcerptChainDbTest.class, Codes.class);

    @Inject
    @All
    List<InstanceHandle<ContentFilter>> content;

    @Inject
    @All
    List<InstanceHandle<GetExcerptFilter>> getExcerpt;

    @Inject
    @All
    List<InstanceHandle<ExcerptFilter>> theExcerpt;

    @Inject
    @All
    List<InstanceHandle<TitleFilter>> theTitle;

    record Ctx(Optional<RenderPost> post, OptionalInt excerptLength) implements RenderContext {
        static Ctx of(String content, String excerpt) {
            return new Ctx(
                    Optional.of(new RenderPost(
                            PostId.of(7001), "post", "publish", Optional.empty(), content, excerpt, "", Map.of())),
                    OptionalInt.empty());
        }

        @Override
        public SiteId site() {
            return SiteId.of(1);
        }
    }

    @ApplicationScoped
    public static class Codes implements ShortcodeProvider {
        @Override
        public Map<String, ShortcodeHandler> shortcodes() {
            return Map.of(
                    "u", (sc, ctx) -> "http://x.org/" + sc.attributes().get("p").orElse(""),
                    "qt", (sc, ctx) -> "\"" + sc.content() + "\" -- raw");
        }
    }

    @Test
    void beansRunInWordPressOrder() {
        assertThat(Filters.ordered(theTitle).stream().map(ExcerptChainDbTest::beanName))
                .containsExactly(
                        "TitleTexturizeFilter", "TitleConvertCharsFilter", "TitleTrimFilter", "TitleCapitalPFilter");
        assertThat(Filters.ordered(theExcerpt).stream().map(ExcerptChainDbTest::beanName))
                .containsExactly(
                        "ExcerptTexturizeFilter",
                        "ExcerptSmiliesFilter",
                        "ExcerptConvertCharsFilter",
                        "ExcerptAutopFilter",
                        "ExcerptUnautopFilter",
                        // Task 13
                        "ExcerptInsecureHomeUrlFilter",
                        "ExcerptContentTagsFilter");
        assertThat(Filters.ordered(getExcerpt).stream().map(ExcerptChainDbTest::beanName))
                .containsExactly("TrimExcerptFilter");
    }

    @Test
    void rendersExcerptsAndTitles() throws Exception {
        String blocks = inRequest(() -> rendered(
                "",
                Ctx.of(
                        "<!-- wp:paragraph --><p>\"a\" :) [u p=1]</p><!-- /wp:paragraph -->\n\nloose <b>words</b>",
                        "")));
        assertThat(blocks).isEqualTo("<p>&#8220;a&#8221; 🙂 loose words</p>\n");
        String manual =
                inRequest(() -> rendered("Manual \"excerpt\" :) [u]", Ctx.of("ignored", "Manual \"excerpt\" :) [u]")));
        assertThat(manual).isEqualTo("<p>Manual &#8220;excerpt&#8221; 🙂 [u]</p>\n");
        String title = inRequest(() -> Filters.apply(
                Filters.ordered(theTitle), " \"Wordpress\" it's & more ", (f, v) -> f.apply(v, Ctx.of("", ""))));
        assertThat(title).isEqualTo("&#8220;WordPress&#8221; it&#8217;s &#038; more");
        // one request: the excerpt of a block post leaves the content chain's hook state as it was
        String[] sequence = inRequest(() -> new String[] {
            rendered("", Ctx.of("<!-- wp:paragraph --><p>b</p><!-- /wp:paragraph -->", "")),
            Filters.apply(Filters.ordered(content), "[qt]a[/qt]", (f, v) -> f.apply(v, Ctx.of("", ""))),
            rendered("", Ctx.of("[qt]x[/qt] y", ""))
        });
        assertThat(sequence).containsExactly("<p>b</p>\n", "\"a\" -- raw\n", "<p>y</p>\n");
    }

    /** The REST API's rendered excerpt: {@code the_excerpt} applied to {@code get_the_excerpt}. */
    private String rendered(String excerpt, Ctx ctx) {
        String generated = Filters.apply(Filters.ordered(getExcerpt), excerpt, (f, v) -> f.apply(v, ctx));
        return Filters.apply(Filters.ordered(theExcerpt), generated, (f, v) -> f.apply(v, ctx));
    }

    /** The bean class behind a client proxy. */
    private static String beanName(Object bean) {
        String name = bean.getClass().getSimpleName();
        int proxy = name.indexOf("_ClientProxy");
        return proxy > 0 ? name.substring(0, proxy) : name;
    }

    /** Runs {@code work} on a new thread inside a new request context, as one HTTP request would. */
    private static <T> T inRequest(Supplier<T> work) throws Exception {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread thread = new Thread(() -> {
            ManagedContext requestContext = Arc.container().requestContext();
            requestContext.activate();
            try {
                result.set(work.get());
            } catch (Throwable t) {
                failure.set(t);
            } finally {
                requestContext.terminate();
            }
        });
        thread.start();
        thread.join();
        if (failure.get() instanceof Exception e) {
            throw e;
        }
        if (failure.get() != null) {
            throw new AssertionError(failure.get());
        }
        return result.get();
    }
}
