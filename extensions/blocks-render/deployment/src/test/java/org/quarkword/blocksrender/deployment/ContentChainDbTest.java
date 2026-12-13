package org.quarkword.blocksrender.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.TextNode;
import io.quarkus.arc.All;
import io.quarkus.arc.Arc;
import io.quarkus.arc.InstanceHandle;
import io.quarkus.arc.ManagedContext;
import io.quarkus.hibernate.orm.PersistenceUnit;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.ShortcodeProvider;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.Filters;
import org.quarkword.core.RenderContext;
import org.quarkword.core.SiteId;
import org.quarkword.lib.wpshortcode.ShortcodeHandler;
import org.quarkword.persistence.Options;
import org.quarkword.security.SystemIdentity;

/**
 * The {@code the_content} chain wired by CDI: the beans in WordPress's order, a provider's shortcodes in the
 * registry, and one block and one classic rendering per request on both databases. No block type is registered here:
 * the paragraph class comes from the pipeline's named output filter whatever the registry holds.
 */
class ContentChainDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app =
            BlocksRenderApp.with(ContentChainDbTest.class, Codes.class, EarlierCodes.class, LaterCodes.class);

    @Inject
    @All
    List<InstanceHandle<ContentFilter>> handles;

    @Inject
    @PersistenceUnit("quarkword")
    SessionFactory sessions;

    @Inject
    Options options;

    @Inject
    SystemIdentity system;

    record Site() implements RenderContext {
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

    /** Registered before {@link LaterCodes}: {@code Filters.ordered} puts the higher {@code @Priority} first. */
    @ApplicationScoped
    @Priority(10)
    public static class EarlierCodes implements ShortcodeProvider {
        @Override
        public Map<String, ShortcodeHandler> shortcodes() {
            return Map.of("dup", (sc, ctx) -> "earlier");
        }
    }

    /** Registered last, so its handlers replace the earlier ones, WordPress's {@code caption} among them. */
    @ApplicationScoped
    @Priority(-10)
    public static class LaterCodes implements ShortcodeProvider {
        @Override
        public Map<String, ShortcodeHandler> shortcodes() {
            return Map.of("dup", (sc, ctx) -> "later", "caption", (sc, ctx) -> "<mine>" + sc.content() + "</mine>");
        }
    }

    @Test
    void aLaterRegistrationReplacesTheEarlierHandler() throws Exception {
        List<ContentFilter> chain = Filters.ordered(handles);
        Site site = new Site();
        String out = inRequest(() -> Filters.apply(
                chain,
                "[dup] [caption width=\"300\"]x[/caption] [wp_caption]y[/wp_caption]",
                (f, v) -> f.apply(v, site)));
        assertThat(out).isEqualTo("<p>later <mine>x</mine> y</p>\n");
    }

    @Test
    void beansRunInWordPressOrder() {
        List<ContentFilter> chain = Filters.ordered(handles);
        assertThat(chain.stream().map(ContentChainDbTest::beanName))
                .containsExactly(
                        "ContentPassStart",
                        "BlockHooksFilter",
                        "RunShortcodeFilter",
                        "AutoEmbedFilter",
                        "DoBlocksFilter",
                        "TexturizeFilter",
                        "AutopFilter",
                        "ShortcodeUnautopFilter",
                        // the media module's prepend_attachment (media is on the test class path)
                        "PrependAttachmentFilter",
                        "InsecureHomeUrlFilter",
                        "RestoredAutopFilter",
                        "CapitalPDangitFilter",
                        "DoShortcodeFilter",
                        "ContentTagsFilter",
                        "SmiliesFilter");
    }

    @Test
    void rendersBlockAndClassicContent() throws Exception {
        List<ContentFilter> chain = Filters.ordered(handles);
        Site site = new Site();
        String blocks = inRequest(() -> Filters.apply(
                chain,
                "<!-- wp:paragraph --><p>\"a\" :) [u p=1]</p><!-- /wp:paragraph -->\n\nloose",
                (f, v) -> f.apply(v, site)));
        assertThat(blocks).isEqualTo("<p class=\"wp-block-paragraph\">&#8220;a&#8221; 🙂 http://x.org/1</p>\n\nloose");
        String classic = inRequest(
                () -> Filters.apply(chain, "Hello \"x\"\n\nWordpress [qt]y[/qt]", (f, v) -> f.apply(v, site)));
        assertThat(classic).isEqualTo("<p>Hello &#8220;x&#8221;</p>\n<p>WordPress \"y\" -- raw</p>\n");
        // a lone shortcode in a fresh request loses its paragraph; after a block post of the same request it keeps it
        String[] sequence = inRequest(() -> new String[] {
            Filters.apply(chain, "[qt]a[/qt]", (f, v) -> f.apply(v, site)),
            Filters.apply(chain, "<!-- wp:paragraph --><p>b</p><!-- /wp:paragraph -->", (f, v) -> f.apply(v, site)),
            Filters.apply(chain, "[qt]a[/qt]", (f, v) -> f.apply(v, site))
        });
        assertThat(sequence)
                .containsExactly("\"a\" -- raw\n", "<p class=\"wp-block-paragraph\">b</p>", "<p>\"a\" -- raw</p>\n");
    }

    @Test
    void optionsAreReadOncePerRequest() throws Exception {
        // WordPress keeps the options it read for the rest of the request (a missing one too): the chain run again in
        // the same request, as for each post of a list, reads none of them again
        List<ContentFilter> chain = Filters.ordered(handles);
        Site site = new Site();
        Statistics statistics = sessions.getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            long[] counts = inRequest(() -> {
                long start = statistics.getPrepareStatementCount();
                Filters.apply(chain, "<p>\"a\" :) b</p>", (f, v) -> f.apply(v, site));
                long first = statistics.getPrepareStatementCount() - start;
                start = statistics.getPrepareStatementCount();
                for (int i = 0; i < 5; i++) {
                    Filters.apply(chain, "<p>\"a\" :) b " + i + "</p>", (f, v) -> f.apply(v, site));
                }
                return new long[] {first, statistics.getPrepareStatementCount() - start};
            });
            assertThat(counts[0]).isPositive();
            assertThat(counts[1]).isZero();
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }

    @Test
    void anOptionWrittenInTheRequestIsReadAgain() throws Exception {
        // update_option drops what get_option kept: smilies turned off mid-request are off for the next post
        List<ContentFilter> chain = Filters.ordered(handles);
        Site site = new Site();
        try {
            String[] runs = inRequest(() -> {
                String before = Filters.apply(chain, "<p>a :) b</p>", (f, v) -> f.apply(v, site));
                system.run(() -> options.set("use_smilies", TextNode.valueOf("0")));
                String after = Filters.apply(chain, "<p>a :) b</p>", (f, v) -> f.apply(v, site));
                return new String[] {before, after};
            });
            assertThat(runs[0]).isEqualTo("<p>a \uD83D\uDE42 b</p>\n");
            assertThat(runs[1]).isEqualTo("<p>a :) b</p>\n");
        } finally {
            system.run(() -> options.delete("use_smilies"));
        }
    }

    /** The bean class behind a client proxy. */
    private static String beanName(ContentFilter bean) {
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
