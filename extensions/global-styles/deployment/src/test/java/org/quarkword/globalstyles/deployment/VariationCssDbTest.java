package org.quarkword.globalstyles.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.quarkword.globalstyles.deployment.Styles.bean;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.ContextNotActiveException;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Level;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.supports.BlockStyleVariationCss;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteId;
import org.quarkword.core.theme.ThemeSupportSet;
import org.quarkword.globalstyles.GlobalStyles;
import org.quarkword.globalstyles.ResolvedStyles;
import org.quarkword.globalstyles.ThemeSourceFiles;
import org.quarkword.globalstyles.ThemeSourceSet;
import org.quarkword.globalstyles.runtime.GlobalStylesResolver;
import org.quarkword.globalstyles.runtime.ResolutionLog;
import org.quarkword.lib.wpthemejson.VariationInstanceCss;

/**
 * The block style variation instance stylesheets of the global styles module, on both databases: an instance's
 * stylesheet is the one WordPress writes from the current site's merged styles (a user post's own values for a
 * variation of a {@code block.json} style name), each site its own; a stylesheet holding a closing style tag is
 * written as WordPress writes it and logged once per version of the site's styles; a site whose global styles cannot
 * be read gets no stylesheet and one warning; as many instances as one request may render stay within a bound; and
 * the global styles element never holds an instance rule.
 */
class VariationCssDbTest {

    static final String SITE_URL = "http://example.org";

    /** A block theme whose theme.json gives a variation custom CSS holding a closing style tag. */
    static final String NOTICED = "qwgs-var-noticed";

    static final String NOTICED_JSON = "{\"version\":3,\"styles\":{\"blocks\":{\"core/quote\":{\"variations\":{"
            + "\"plain\":{\"color\":{\"text\":\"#0d0e0f\"},\"css\":\"& cite{color:red}</style>\"}}}}}}";

    /** The user post of the first site: the quote's plain style with own colours and an own link colour. */
    static final String USER_A = "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"styles\":{\"blocks\":{"
            + "\"core/quote\":{\"variations\":{\"plain\":{\"color\":{\"background\":\"#123456\",\"text\":\"#fedcba\"},"
            + "\"elements\":{\"link\":{\"color\":{\"text\":\"#abcdef\"}}}}}}}}}";

    /** The user post of the second site: the separator's dots style with an own background. */
    static final String USER_B = "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"styles\":{\"blocks\":{"
            + "\"core/separator\":{\"variations\":{\"dots\":{\"color\":{\"background\":\"#0a0b0c\"}}}}}}}";

    // WordPress's stylesheets of these instances (third instance of the request in each run)
    static final String CSS_A = ":root :where(.is-style-plain--3 a:where(:not(.wp-element-button))){color: #abcdef;}"
            + ":root :where(.wp-block-quote.is-style-plain--3){background-color: #123456;color: #fedcba;}";
    static final String CSS_B = ":root :where(.wp-block-separator.is-style-dots--3){background-color: #0a0b0c;}";
    static final String CSS_NOTICED = ":root :where(.wp-block-quote.is-style-plain--3){color: #0d0e0f;}"
            + ":root :where(.wp-block-quote.is-style-plain--3 cite){color:red</style>}";

    static final String BEAN_LOGGER = "org.quarkword.globalstyles.runtime.ThemeJsonVariationCss";

    /** The most block renders one request may run with the default render budget. */
    static final int RENDER_BUDGET_BLOCKS = 100_000;

    /** Eight times the 500 instances' time measured here (0.6 s), rounded up to whole seconds. */
    static final Duration FIVE_HUNDRED_BOUND = Duration.ofSeconds(5);

    /**
     * Eight times the render budget's instances' time measured here (102 s, about 1 ms an instance), rounded up to
     * whole seconds.
     */
    static final Duration BUDGET_BOUND = Duration.ofSeconds(820);

    @RegisterExtension
    static final QuarkusExtensionTest app = GlobalStylesApp.withThemes(
                    VariationCssDbTest.class, VariationThemeSourceFiles.class, SwitchableGlobalStyles.class)
            // the render budget's instances run in one site scope, whose transaction outlasts the default timeout
            .overrideConfigKey("quarkus.transaction-manager.default-transaction-timeout", "30m")
            .setLogRecordPredicate(record -> record.getLoggerName().equals(BEAN_LOGGER)
                    || (record.getLoggerName().equals(ResolutionLog.class.getName())
                            && record.getMessage().contains("block style variation")))
            .assertLogRecords(records -> {
                // one warning for the failing styles over two instances of one site
                assertThat(records)
                        .filteredOn(record -> record.getLoggerName().equals(BEAN_LOGGER))
                        .extracting(record -> record.getLevel())
                        .containsExactly(Level.WARNING);
                // the closing style tag: once for the first site, once again after its styles were resolved again,
                // once for the second site, whatever the number of instances
                assertThat(records)
                        .filteredOn(record -> record.getLoggerName().equals(ResolutionLog.class.getName()))
                        .extracting(record -> record.getMessage().replaceFirst("^Site [0-9]+,", "Site N,"))
                        .containsExactly(noticedLine(), noticedLine(), noticedLine());
            });

    private static String noticedLine() {
        return "Site N, theme " + NOTICED + ", block style variation plain of core/quote: the stylesheet holds a"
                + " closing style tag, which WordPress reports as style tags passed to wp_add_inline_style() and adds"
                + " all the same";
    }

    /** The module's test themes, and {@link #NOTICED} for a site whose {@code stylesheet} option names it. */
    @Alternative
    @Priority(2)
    @ApplicationScoped
    public static class VariationThemeSourceFiles implements ThemeSourceFiles {

        @Inject
        SiteContext site;

        @Inject
        FolderThemeSourceFiles folders;

        @Override
        public String activeStylesheet() {
            try {
                if (site.isResolved() && NOTICED.equals(site.options().string("stylesheet", ""))) {
                    return NOTICED;
                }
            } catch (ContextNotActiveException e) {
                // outside a request: the module's default test theme
            }
            return folders.activeStylesheet();
        }

        @Override
        public Map<String, Optional<String>> installed() {
            Map<String, Optional<String>> installed = new LinkedHashMap<>(folders.installed());
            installed.put(NOTICED, Optional.empty());
            return installed;
        }

        @Override
        public Optional<ThemeSourceSet> read(String stylesheet) {
            if (!NOTICED.equals(stylesheet)) {
                return folders.read(stylesheet);
            }
            return Optional.of(new ThemeSourceSet(
                    stylesheet,
                    stylesheet,
                    true,
                    true,
                    Optional.empty(),
                    ThemeSupportSet.builder().build(),
                    Optional.of(NOTICED_JSON),
                    false,
                    Optional.empty(),
                    List.of(),
                    List.of(),
                    Map.of()));
        }

        @Override
        public String themeFileUri(String stylesheet, String siteUrl, String path) {
            return folders.themeFileUri(stylesheet, siteUrl, path);
        }
    }

    /** The resolver's global styles, or a failure on every read while {@link #failing} is set. */
    @Alternative
    @Priority(3)
    @ApplicationScoped
    public static class SwitchableGlobalStyles implements GlobalStyles {

        @Inject
        GlobalStylesResolver resolver;

        private volatile boolean failing;

        void failing(boolean failing) {
            this.failing = failing;
        }

        @Override
        public ResolvedStyles current() {
            if (failing) {
                throw new IllegalStateException("the global styles cannot be read in this test");
            }
            return resolver.current();
        }
    }

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    /**
     * The stylesheet of the instance {@code instance} of the variation {@code name} of {@code block}, as the block
     * supports ask for it in a request on {@code site}: the variation from the site's merged styles, its elements and
     * inner blocks apart, the merged settings' viewport.
     */
    private static String instance(SiteId site, String block, String name, String instance) throws Exception {
        return Identities.onSite(site, Identities.anonymous(), () -> {
            ResolvedStyles current = bean(GlobalStyles.class).current();
            Parts parts = parts(current, block, name);
            return bean(BlockStyleVariationCss.class)
                    .css(block, instance, parts.variation(), parts.elements(), parts.blocks(), parts.viewport());
        });
    }

    /** A variation as the block supports pass it. */
    record Parts(JsonNode variation, JsonNode elements, JsonNode blocks, JsonNode viewport) {}

    private static Parts parts(ResolvedStyles current, String block, String name) {
        JsonNode found =
                current.styles().path("blocks").path(block).path("variations").path(name);
        assertThat(found.isObject()).as(block + " " + name).isTrue();
        ObjectNode variation = (ObjectNode) found.deepCopy();
        JsonNode elements = variation.remove("elements");
        JsonNode blocks = variation.remove("blocks");
        JsonNode viewport = current.settings().path("viewport");
        return new Parts(
                variation,
                elements == null ? JsonNodeFactory.instance.objectNode() : elements,
                blocks == null ? JsonNodeFactory.instance.objectNode() : blocks,
                viewport.isMissingNode() ? NullNode.getInstance() : viewport);
    }

    @Test
    void theSitesStylesWriteTheInstance() throws Exception {
        SiteId a = TestData.site(dataSource, "qwgs-db-a");
        TestData.stylesPost(dataSource, a, "qwgs-db-a", "publish", "2026-01-01T09:00:00Z", USER_A);
        SiteId b = TestData.site(dataSource, "qwgs-db-b");
        TestData.stylesPost(dataSource, b, "qwgs-db-b", "publish", "2026-01-01T09:00:00Z", USER_B);

        assertThat(instance(a, "core/quote", "plain", "plain--3")).isEqualTo(CSS_A);
        assertThat(instance(b, "core/separator", "dots", "dots--3")).isEqualTo(CSS_B);

        // each site's styles hold only their own user variation
        assertThat(Styles.current(a)
                        .styles()
                        .path("blocks")
                        .path("core/separator")
                        .has("variations"))
                .isFalse();
        assertThat(Styles.current(b).styles().path("blocks").path("core/quote").has("variations"))
                .isFalse();

        // the bean writes what the theme.json library writes over the site's resolved styles
        for (SiteId site : List.of(a, b)) {
            String block = site.equals(a) ? "core/quote" : "core/separator";
            String name = site.equals(a) ? "plain" : "dots";
            ResolvedStyles current = Styles.current(site);
            Parts parts = parts(current, block, name);
            String library = VariationInstanceCss.css(
                            current.environment(),
                            block,
                            name + "--3",
                            parts.variation(),
                            parts.elements(),
                            parts.blocks(),
                            parts.viewport(),
                            current.settings())
                    .css();
            assertThat(instance(site, block, name, name + "--3")).isEqualTo(library);
        }
    }

    @Test
    void closingStyleTagIsWrittenAndLoggedOncePerVersion() throws Exception {
        SiteId first = TestData.site(dataSource, NOTICED);
        SiteId second = TestData.site(dataSource, NOTICED);
        for (int i = 0; i < 3; i++) {
            assertThat(instance(first, "core/quote", "plain", "plain--3")).isEqualTo(CSS_NOTICED);
        }
        // the site's styles resolved again: one more line
        bean(GlobalStylesResolver.class).drop(first);
        for (int i = 0; i < 2; i++) {
            assertThat(instance(first, "core/quote", "plain", "plain--3")).isEqualTo(CSS_NOTICED);
            assertThat(instance(second, "core/quote", "plain", "plain--3")).isEqualTo(CSS_NOTICED);
        }
    }

    @Test
    void failingVariationCssServesThePage() throws Exception {
        SiteId site = TestData.site(dataSource, "qwgs-db-a");
        TestData.stylesPost(dataSource, site, "qwgs-db-a", "publish", "2026-01-01T09:00:00Z", USER_A);
        ObjectNode own = JsonNodeFactory.instance.objectNode();
        own.putObject("color").put("text", "#010203");
        SwitchableGlobalStyles styles = bean(SwitchableGlobalStyles.class);
        styles.failing(true);
        try {
            for (int i = 1; i <= 2; i++) {
                String instance = "plain--" + i;
                assertThat(Identities.onSite(
                                site,
                                Identities.anonymous(),
                                () -> bean(BlockStyleVariationCss.class)
                                        .css(
                                                "core/quote",
                                                instance,
                                                own,
                                                JsonNodeFactory.instance.objectNode(),
                                                JsonNodeFactory.instance.objectNode(),
                                                NullNode.getInstance())))
                        .isEmpty();
            }
        } finally {
            styles.failing(false);
        }
        // readable again: the next instance has its stylesheet
        assertThat(instance(site, "core/quote", "plain", "plain--3")).isEqualTo(CSS_A);
    }

    @Test
    void instancesUpToTheRenderBudgetWithinBound() throws Exception {
        SiteId site = TestData.site(dataSource, "qwgs-db-a");
        TestData.stylesPost(dataSource, site, "qwgs-db-a", "publish", "2026-01-01T09:00:00Z", USER_A);
        // 500 instances of one variation of core/button on one request, the first resolving the site's styles
        long started = System.nanoTime();
        long first = assertTimeoutPreemptively(FIVE_HUNDRED_BOUND, () -> instances(site, 500));
        long fiveHundred = System.nanoTime() - started;
        // as many as the default render budget lets one request render, the site's styles already resolved
        started = System.nanoTime();
        assertTimeoutPreemptively(BUDGET_BOUND, () -> instances(site, RENDER_BUDGET_BLOCKS));
        long budget = System.nanoTime() - started;
        System.out.printf(
                "variation instances: first %d ms, 500 in %d ms, %d in %d ms (%.3f ms each)%n",
                first / 1_000_000,
                fiveHundred / 1_000_000,
                RENDER_BUDGET_BLOCKS,
                budget / 1_000_000,
                budget / 1e6 / RENDER_BUDGET_BLOCKS);
    }

    /**
     * Writes {@code count} instances of the button's outline style in one request on {@code site}, each with its own
     * class; answers the first one's time in nanoseconds.
     */
    private static long instances(SiteId site, int count) throws Exception {
        return Identities.onSite(site, Identities.anonymous(), () -> {
            BlockStyleVariationCss css = bean(BlockStyleVariationCss.class);
            long started = System.nanoTime();
            Parts parts = parts(bean(GlobalStyles.class).current(), "core/button", "outline");
            long first = 0;
            for (int i = 1; i <= count; i++) {
                String written = css.css(
                        "core/button",
                        "outline--" + i,
                        parts.variation(),
                        parts.elements(),
                        parts.blocks(),
                        parts.viewport());
                if (i == 1) {
                    first = System.nanoTime() - started;
                }
                assertThat(written).contains(".is-style-outline--" + i + " ");
            }
            return first;
        });
    }

    @Test
    void ha55NoInstanceRuleInGlobalStyles() throws Exception {
        SiteId site = TestData.site(dataSource, "qwgs-db-a");
        TestData.stylesPost(dataSource, site, "qwgs-db-a", "publish", "2026-01-01T09:00:00Z", USER_A);
        assertThat(instance(site, "core/quote", "plain", "plain--3")).isEqualTo(CSS_A);
        List<String> items = Styles.front(site, SITE_URL).allItems();
        assertThat(items).isNotEmpty();
        assertThat(items).noneMatch(item -> item.contains("is-style-"));
    }
}
