package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.Arc;
import io.quarkus.arc.ManagedContext;
import io.quarkus.test.QuarkusExtensionTest;
import io.quarkus.test.common.http.TestHTTPResource;
import jakarta.inject.Inject;
import java.net.URL;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.supports.RegisteredBlockStyles;
import org.quarkword.core.SiteId;
import org.quarkword.media.Media;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.security.SystemIdentity;

/**
 * The block styles a theme's style partials register, on both databases: a partial with styles and block types
 * registers its slug, or the kebab case of its title, for each of its block types, after the styles the theme's code
 * declares; a type's own {@code block.json} styles are never registered. The registry decides a block's layout gap
 * fallback (the gap of its first registered {@code is-style-*} variation), which enters its container class and rule.
 *
 * <p>The themes are {@code qwvarblock}, its child {@code qwvarchild} (whose {@code styles/blocks/card.json} replaces
 * the parent's) and its child {@code qwvarpill} (declaring the social links' {@code pill-shape} style). Each
 * expectation is WordPress 7.1.3's answer for the PHP twins of these themes, the same post content and the same
 * request: the registry after the page, the container rule and the block's class attribute. The host and the post's
 * date are this test's own.
 */
class PartialStylesDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    PartialStylesDbTest::themes,
                    PartialStylesDbTest.class,
                    PageSites.class,
                    Jdbc.class,
                    RawHttp.class,
                    VarBlockTypes.class,
                    VarBlockTypes.Types.class,
                    VarBlockTypes.BoxRenderer.class,
                    VarBlockTypes.BoxedRenderer.class)
            .overrideConfigKey("quarkword.theme.default", "qwvarblock");

    static void themes(JavaArchive jar) {
        PageSites.theme(jar, "qwvarblock", Map.of());
        PageSites.theme(jar, "qwvarchild", Map.of());
        PageSites.theme(jar, "qwvarpill", Map.of());
    }

    /** Social links of the block.json style {@code pill-shape} with only a left gap. */
    static final String PILL = "<!-- wp:social-links {\"className\":\"is-style-pill-shape\",\"style\":{\"spacing\":"
            + "{\"blockGap\":{\"left\":\"7px\"}}},\"layout\":{\"type\":\"flex\"}} --><ul class=\"wp-block-social-links"
            + " is-style-pill-shape\"><!-- wp:social-link {\"url\":\"https://example.org\",\"service\":\"wordpress\"}"
            + " /--></ul><!-- /wp:social-links -->";

    /** A grid group of the partial style {@code qw-card} with a column count and a minimum column width. */
    static final String GRID = "<!-- wp:group {\"className\":\"is-style-qw-card\",\"layout\":{\"type\":\"grid\","
            + "\"columnCount\":3,\"minimumColumnWidth\":\"10rem\"}} --><div class=\"wp-block-group is-style-qw-card\">"
            + "<!-- wp:paragraph --><p>g</p><!-- /wp:paragraph --></div><!-- /wp:group -->";

    /** Two groups of the partial style {@code qw-card}: a flex one and a grid one without a column count. */
    static final String CARDS =
            "<!-- wp:group {\"className\":\"is-style-qw-card\",\"layout\":{\"type\":\"flex\"}} -->\n"
                    + "<div class=\"wp-block-group is-style-qw-card\"><!-- wp:paragraph -->\n"
                    + "<p>Card one <a href=\"#\">link</a></p>\n"
                    + "<!-- /wp:paragraph --></div>\n"
                    + "<!-- /wp:group -->\n"
                    + "\n"
                    + "<!-- wp:group {\"className\":\"is-style-qw-card\",\"layout\":{\"type\":\"grid\"}} -->\n"
                    + "<div class=\"wp-block-group is-style-qw-card\"><!-- wp:paragraph -->\n"
                    + "<p>Card two grid</p>\n"
                    + "<!-- /wp:paragraph --></div>\n"
                    + "<!-- /wp:group -->";

    @Test
    void hb8PartialsRegisterBySlugOrTitle() throws Exception {
        SiteId block = site("qwvarblock").id;
        // by the kebab case of the title, for each block type of the partial
        assertThat(has(block, "core/group", "qw-card")).isTrue();
        assertThat(has(block, "core/quote", "qw-card")).isTrue();
        // by the slug
        assertThat(has(block, "core/group", "qw-panel")).isTrue();
        // a partial below styles/ at any depth
        assertThat(has(block, "core/paragraph", "quiet-note")).isTrue();
        // a partial with empty styles registers nothing
        assertThat(has(block, "core/group", "empty")).isFalse();
        // the theme's declared styles stay registered
        assertThat(has(block, "core/paragraph", "qw-inline")).isTrue();
        assertThat(has(block, "qw/box", "qw-boxy")).isTrue();
        assertThat(has(block, "qw/boxed", "qw-boxed-x")).isTrue();
        assertThat(has(block, "core/paragraph", "qw-card")).isFalse();
        // the child's card.json replaces the parent's: its own title registers, the parent's does not
        SiteId child = site("qwvarchild").id;
        assertThat(has(child, "core/group", "child-card")).isTrue();
        assertThat(has(child, "core/group", "qw-card")).isFalse();
        assertThat(has(child, "core/quote", "qw-card")).isFalse();
        assertThat(has(child, "core/group", "qw-panel")).isTrue();
        // outside any site: the default theme's
        assertThat(blockStyles.has("core/group", "qw-card")).isTrue();
    }

    @Test
    void hb11BlockJsonStylesAreNotRegistered() throws Exception {
        SiteId block = site("qwvarblock").id;
        assertThat(has(block, "core/button", "outline")).isFalse();
        assertThat(has(block, "core/social-links", "pill-shape")).isFalse();
        assertThat(has(block, "core/image", "rounded")).isFalse();
        // registered only where a theme declares it
        SiteId pill = site("qwvarpill").id;
        assertThat(has(pill, "core/social-links", "pill-shape")).isTrue();
        assertThat(has(pill, "core/button", "outline")).isFalse();
    }

    @Test
    void hb12PillShapeGapFallsBackToTheRootGap() throws Exception {
        String page = page("qwvarblock", "pill", PILL);
        assertThat(page)
                .contains(".wp-container-core-social-links-is-layout-dd661701{gap:1.5rem 7px;}")
                .contains("<ul class=\"wp-block-social-links is-style-pill-shape is-layout-flex"
                        + " wp-container-core-social-links-is-layout-dd661701 wp-block-social-links-is-layout-flex"
                        + " is-style-pill-shape--2\">");
    }

    @Test
    void hb12RegisteredPillShapeTakesItsGap() throws Exception {
        String page = page("qwvarpill", "pill", PILL);
        assertThat(page)
                .contains(".wp-container-core-social-links-is-layout-1cd9f479{gap:3rem 7px;}")
                .contains("<ul class=\"wp-block-social-links is-style-pill-shape is-layout-flex"
                        + " wp-container-core-social-links-is-layout-1cd9f479 wp-block-social-links-is-layout-flex"
                        + " is-style-pill-shape--2\">")
                .doesNotContain("dd661701");
    }

    @Test
    void hb12GridCardTakesThePartialsGap() throws Exception {
        String page = page("qwvarblock", "grid", GRID);
        assertThat(page)
                .contains(".wp-container-core-group-is-layout-4d2a2456{grid-template-columns:repeat(auto-fill,"
                        + " minmax(max(min(10rem, 100%), (100% - (4rem * (3 - 1))) /3), 1fr));"
                        + "container-type:inline-size;}")
                .contains("<div class=\"wp-block-group is-style-qw-card is-layout-grid"
                        + " wp-container-core-group-is-layout-4d2a2456 wp-block-group-is-layout-grid"
                        + " is-style-qw-card--2\">");
        // on the child, where qw-card is not registered: the root gap
        String child = page("qwvarchild", "grid", GRID);
        assertThat(child)
                .contains(".wp-container-core-group-is-layout-9f82c718{grid-template-columns:repeat(auto-fill,"
                        + " minmax(max(min(10rem, 100%), (100% - (1.5rem * (3 - 1))) /3), 1fr));"
                        + "container-type:inline-size;}")
                .contains("<div class=\"wp-block-group is-style-qw-card is-layout-grid"
                        + " wp-container-core-group-is-layout-9f82c718 wp-block-group-is-layout-grid\">")
                .doesNotContain("4d2a2456");
    }

    @Test
    void hb10ChildDropsTheParentsVariation() throws Exception {
        String parent = page("qwvarblock", "cards", CARDS);
        assertThat(parent)
                .contains("<div class=\"wp-block-group is-style-qw-card is-layout-flex wp-block-group-is-layout-flex"
                        + " is-style-qw-card--2\">")
                .contains("<div class=\"wp-block-group is-style-qw-card is-layout-grid"
                        + " wp-container-core-group-is-layout-9f7ce413 wp-block-group-is-layout-grid"
                        + " is-style-qw-card--3\">");
        String child = page("qwvarchild", "cards", CARDS);
        assertThat(child)
                .contains("<div class=\"wp-block-group is-style-qw-card is-layout-flex"
                        + " wp-block-group-is-layout-flex\">")
                .contains("<div class=\"wp-block-group is-style-qw-card is-layout-grid"
                        + " wp-container-core-group-is-layout-7d05cc0d wp-block-group-is-layout-grid\">")
                .doesNotContain("is-style-qw-card--");
    }

    // ---- helpers

    /** The single page of a new post holding {@code content} on a new site of {@code theme}. */
    private String page(String theme, String slug, String content) throws Exception {
        PageSites.Site site = site(theme);
        site.post(slug, "Styled", content);
        RawHttp.Answer answer = site.get("/2026/01/05/" + slug + "/", "");
        assertThat(answer.status()).isEqualTo(200);
        return answer.text();
    }

    /** A new site on {@code theme}; a child theme's site is made on its parent and switched to the child. */
    private PageSites.Site site(String theme) throws Exception {
        if (theme.equals("qwvarblock")) {
            return sites().site(theme);
        }
        PageSites.Site site = sites().site("qwvarblock");
        site.option("stylesheet", TextNode.valueOf(theme));
        return site;
    }

    private boolean has(SiteId site, String block, String style) throws Exception {
        return inRequest(site, () -> blockStyles.has(block, style));
    }

    private <T> T inRequest(SiteId site, Callable<T> work) throws Exception {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread thread = new Thread(() -> {
            ManagedContext requestContext = Arc.container().requestContext();
            requestContext.activate();
            try {
                result.set(scope.call(site, work));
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

    @TestHTTPResource("/")
    URL server;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    Sites sites;

    @Inject
    SiteScope scope;

    @Inject
    OptionWrites options;

    @Inject
    SystemIdentity system;

    @Inject
    Media media;

    @Inject
    RegisteredBlockStyles blockStyles;

    private PageSites sites() {
        return new PageSites(server, dataSource, sites, scope, options, system, media);
    }
}
