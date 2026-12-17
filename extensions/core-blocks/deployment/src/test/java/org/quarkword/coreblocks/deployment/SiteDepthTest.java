package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocksrender.BlockPreRender;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostSnapshot;

/**
 * Site and structure blocks that reach themselves, rendered cold: in a JVM that only interprets ({@code -Xint}, the
 * {@code cold-depth} test run, {@code -Dcold.depth=true}), on a 512 KB stack. Synced patterns, patterns, template parts
 * and navigation menus that hold themselves, each other or a ring stop where WordPress 7.1.3's guards stop them (its
 * php runs give the expected markup, {@code ""} for each guarded copy), never overflow the stack, and stay within {@link Bounded}'s allocation
 * bound and the cold time budget. The default test run skips this class.
 */
@EnabledIf("cold")
class SiteDepthTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            SiteDepthTest.class,
            CoreRenders.class,
            Bounded.class,
            SitePatterns.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class,
            ParagraphRenders.class);

    private static final long STACK = 512 * 1024;

    /** As {@code PostContentDepthTest}'s budget: an interpreting JVM on a shared runner is many times slower. */
    private static final Duration COLD_LIMIT = Duration.ofSeconds(60);

    private static final String P_OPEN = "<p class=\"wp-block-paragraph\">";

    /** Whether this JVM is the cold run's: asked for, and interpreting only. */
    static boolean cold() {
        return "true".equals(System.getProperty("cold.depth"))
                && ManagementFactory.getRuntimeMXBean().getInputArguments().contains("-Xint");
    }

    @Inject
    PostFixtures fixtures;

    @Inject
    BlockRendering rendering;

    @Inject
    ThemeSupports theme;

    @AfterEach
    void cleanUp() throws Exception {
        fixtures.cleanUp();
    }

    @Test
    void selfReachingStructureStopsAsWordPressDoes() throws Exception {
        // a synced pattern holding itself, and a ring of two: each shows once
        PostSnapshot self = fixtures.syncedPattern("tmp", "publish", "");
        fixtures.update(self, SitePatterns.paragraph("s") + block(self));
        PostSnapshot a = fixtures.syncedPattern("tmp", "publish", "");
        PostSnapshot b = fixtures.syncedPattern(SitePatterns.paragraph("b") + block(a), "publish", "");
        fixtures.update(a, SitePatterns.paragraph("a") + block(b));
        assertThat(render(block(self) + block(a))).isEqualTo(P_OPEN + "s</p>" + P_OPEN + "a</p>" + P_OPEN + "b</p>");

        // a pattern holding itself, and a ring of two
        assertThat(render("<!-- wp:pattern {\"slug\":\"qw-test/self\"} /-->"
                        + "<!-- wp:pattern {\"slug\":\"qw-test/ring-a\"} /-->"))
                .isEqualTo(P_OPEN + "self</p>\n" + P_OPEN + "a</p>\n\n\n\n" + P_OPEN + "b</p>\n\n\n");

        // a pattern holding a synced pattern that holds the pattern, entered from either end
        PostSnapshot back = fixtures.create(PostChanges.builder()
                .type("wp_block")
                .status("publish")
                .title("Synced")
                .content(SitePatterns.paragraph("b") + "<!-- wp:pattern {\"slug\":\"qw-test/to-block\"} /-->")
                .importId(SitePatterns.TO_BLOCK_REF));
        assertThat(render("<!-- wp:pattern {\"slug\":\"qw-test/to-block\"} /-->"))
                .isEqualTo(P_OPEN + "x</p>" + P_OPEN + "b</p>");
        assertThat(render(block(back))).isEqualTo(P_OPEN + "b</p>" + P_OPEN + "x</p>");

        // a synced pattern holding itself inside a group, twice side by side: the guard holds only while it renders
        PostSnapshot grouped = fixtures.syncedPattern("tmp", "publish", "");
        fixtures.update(
                grouped,
                SitePatterns.paragraph("g") + "<!-- wp:group --><div class=\"wp-block-group\">" + block(grouped)
                        + "</div><!-- /wp:group -->");
        String group = "<div class=\"wp-block-group\"><div class=\"wp-block-group__inner-container is-layout-flow"
                + " wp-block-group-is-layout-flow\"></div></div>";
        assertThat(render(block(grouped) + block(grouped)))
                .isEqualTo(P_OPEN + "g</p>" + group + P_OPEN + "g</p>" + group);
    }

    @Test
    void templatePartsReachingThemselvesStopAsWordPressDoes() throws Exception {
        String stylesheet = theme.stylesheet();
        String div = "<div class=\"wp-block-template-part\">";
        String inner = "<div class=\"wp-block-group\"><div class=\"wp-block-group__inner-container is-layout-flow"
                + " wp-block-group-is-layout-flow\">";
        // a part holding itself two groups down shows once; a ring of two parts shows a, then b
        fixtures.templatePart(
                stylesheet,
                "deep",
                null,
                SitePatterns.paragraph("deep") + "<!-- wp:group --><div class=\"wp-block-group\"><!-- wp:group -->"
                        + "<div class=\"wp-block-group\">" + part("deep") + "</div><!-- /wp:group --></div>"
                        + "<!-- /wp:group -->",
                "publish");
        fixtures.templatePart(stylesheet, "ring-a", null, SitePatterns.paragraph("a") + part("ring-b"), "publish");
        fixtures.templatePart(stylesheet, "ring-b", null, SitePatterns.paragraph("b") + part("ring-a"), "publish");
        assertThat(render(part("deep") + "[ring]" + part("ring-a")))
                .isEqualTo(div + P_OPEN + "deep</p>" + inner + inner + "</div></div></div></div></div>[ring]" + div
                        + P_OPEN + "a</p>" + div + P_OPEN + "b</p></div></div>");

        // a part holding a pattern holding a synced pattern that holds the part, entered from the part and from the
        // synced pattern
        fixtures.templatePart(
                stylesheet,
                "chain",
                null,
                SitePatterns.paragraph("t") + "<!-- wp:pattern {\"slug\":\"qw-test/to-block\"} /-->",
                "publish");
        PostSnapshot back = fixtures.create(PostChanges.builder()
                .type("wp_block")
                .status("publish")
                .title("Synced")
                .content(SitePatterns.paragraph("b") + part("chain"))
                .importId(SitePatterns.TO_BLOCK_REF));
        assertThat(render(part("chain") + "[block]" + block(back)))
                .isEqualTo(div + P_OPEN + "t</p>" + P_OPEN + "x</p>" + P_OPEN + "b</p></div>[block]" + P_OPEN + "b</p>"
                        + div + P_OPEN + "t</p>" + P_OPEN + "x</p></div>");
    }

    @Test
    void menusReachingThemselvesStopAsWordPressDoes() throws Exception {
        // a menu holding a synced pattern that holds a navigation of the same menu: entered from the navigation, the
        // menu shows, then the pattern with its navigation and the menu's link, where the synced pattern's guard stops
        // the ring; entered from the synced pattern, the same from there
        PostSnapshot ring = menu("tmp");
        PostSnapshot sync = fixtures.syncedPattern(
                SitePatterns.paragraph("s")
                        + navigation("ring-inner", "\"ref\":" + ring.id().value()),
                "publish",
                "");
        fixtures.update(ring, menuLink("r") + block(sync));
        assertThat(render(navigation("synced", "\"ref\":" + ring.id().value())))
                .isEqualTo(nav(
                        "synced",
                        list(
                                "synced",
                                item("r") + P_OPEN + "s</p>" + nav("ring-inner", list("ring-inner", item("r"))))));
        assertThat(render(block(sync))).isEqualTo(P_OPEN + "s</p>" + nav("ring-inner", list("ring-inner", item("r"))));

        // a menu naming itself, an inline navigation inside another, one deep in a submenu's group, and a menu holding
        // a group holding a navigation: nothing
        PostSnapshot self = menu("tmp");
        fixtures.update(
                self,
                menuLink("s") + navigation("selfref", "\"ref\":" + self.id().value()));
        PostSnapshot grouped = menu(menuLink("g") + "<!-- wp:group --><div class=\"wp-block-group\">"
                + navigation("in-group", "") + "</div><!-- /wp:group -->");
        assertThat(render("[self]" + navigation("self", "\"ref\":" + self.id().value()) + "[inline]"
                        + "<!-- wp:navigation {\"overlayMenu\":\"never\",\"ariaLabel\":\"inline\"} -->" + menuLink("a")
                        + navigation("inner", "") + "<!-- /wp:navigation -->[deep]"
                        + "<!-- wp:navigation {\"overlayMenu\":\"never\",\"ariaLabel\":\"deep\"} -->"
                        + "<!-- wp:navigation-submenu {\"label\":\"S\",\"url\":\"/s\"} --><!-- wp:group --><div"
                        + " class=\"wp-block-group\">" + navigation("deeper", "") + "</div><!-- /wp:group -->"
                        + "<!-- /wp:navigation-submenu --><!-- /wp:navigation -->[grouped]"
                        + navigation("grouped", "\"ref\":" + grouped.id().value()) + "[end]"))
                .isEqualTo("[self][inline][deep][grouped][end]");
    }

    private PostSnapshot menu(String content) throws Exception {
        return fixtures.navigation("", content, "publish", Instant.parse("2024-01-01T00:00:00Z"));
    }

    private static String navigation(String label, String more) {
        return "<!-- wp:navigation {\"overlayMenu\":\"never\",\"ariaLabel\":\"" + label + "\""
                + (more.isEmpty() ? "" : "," + more) + "} /-->";
    }

    private static String menuLink(String label) {
        return "<!-- wp:navigation-link {\"label\":\"" + label + "\",\"url\":\"https://example.com/" + label
                + "\"} /-->";
    }

    /** WordPress's navigation labelled {@code label} around {@code inner}. */
    private static String nav(String label, String inner) {
        return "<nav class=\"wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\" aria-label=\""
                + label + "\">" + inner + "</nav>";
    }

    /** WordPress's container list labelled {@code label} around {@code items}. */
    private static String list(String label, String items) {
        return "<ul class=\"wp-block-navigation__container wp-block-navigation\" aria-label=\"" + label + "\">" + items
                + "</ul>";
    }

    /** WordPress's item of {@link #menuLink}. */
    private static String item(String label) {
        return "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a"
                + " class=\"wp-block-navigation-item__content\"  href=\"https://example.com/" + label + "\"><span"
                + " class=\"wp-block-navigation-item__label\">" + label + "</span></a></li>";
    }

    private static String part(String slug) {
        return "<!-- wp:template-part {\"slug\":\"" + slug + "\"} /-->";
    }

    @Test
    void aPartPatternSyncedPatternNavigationAndMenuChainStopsAsWordPressDoes() throws Exception {
        // a template part holding a pattern holding a synced pattern holding a navigation whose menu holds the same
        // synced pattern, entered from the part, the synced pattern and the menu: the synced pattern's guard writes
        // "" for its copy in the menu, as WordPress's php runs show; each paragraph renders once per copy shown, so
        // no stored content is parsed and rendered a second time
        PostSnapshot menu = fixtures.navigation(
                "",
                "<!-- wp:navigation-link {\"label\":\"m\",\"url\":\"https://example.com/m\"} /-->"
                        + "<!-- wp:block {\"ref\":" + SitePatterns.TO_BLOCK_REF + "} /-->",
                "publish",
                Instant.parse("2026-01-01T00:00:00Z"));
        PostSnapshot synced = fixtures.create(PostChanges.builder()
                .type("wp_block")
                .status("publish")
                .title("Synced")
                .content(SitePatterns.paragraph("b") + "<!-- wp:navigation {\"overlayMenu\":\"never\",\"ariaLabel\":"
                        + "\"chain\",\"ref\":" + menu.id().value() + "} /-->")
                .importId(SitePatterns.TO_BLOCK_REF));
        fixtures.templatePart(
                theme.stylesheet(),
                "five",
                null,
                SitePatterns.paragraph("t") + "<!-- wp:pattern {\"slug\":\"qw-test/to-block\"} /-->",
                "publish");
        String chainNav = "<nav class=\"wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\""
                + " aria-label=\"chain\"><ul class=\"wp-block-navigation__container wp-block-navigation\""
                + " aria-label=\"chain\">" + MENU_LINK + "</ul></nav>";
        ParagraphRenders.COUNT.set(0);
        assertThat(render(part("five")))
                .isEqualTo("<div class=\"wp-block-template-part\">" + P_OPEN + "t</p>" + P_OPEN + "x</p>" + P_OPEN
                        + "b</p>" + chainNav + "</div>");
        // rendered twice (warm, then measured), three paragraphs each
        assertThat(ParagraphRenders.COUNT.get()).isEqualTo(6);
        ParagraphRenders.COUNT.set(0);
        assertThat(render(block(synced))).isEqualTo(P_OPEN + "b</p>" + chainNav);
        assertThat(ParagraphRenders.COUNT.get()).isEqualTo(2);
        ParagraphRenders.COUNT.set(0);
        assertThat(render("<!-- wp:navigation {\"overlayMenu\":\"never\",\"ariaLabel\":\"menu\",\"ref\":"
                        + menu.id().value() + "} /-->"))
                .isEqualTo("<nav class=\"wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\""
                        + " aria-label=\"menu\"><ul class=\"wp-block-navigation__container wp-block-navigation\""
                        + " aria-label=\"menu\">" + MENU_LINK + P_OPEN + "b</p>" + chainNav + "</ul></nav>");
        assertThat(ParagraphRenders.COUNT.get()).isEqualTo(2);
    }

    @Test
    void aSyncedPatternNamingItselfInANavigationLinkLabelIsText() throws Exception {
        // a synced pattern whose navigation link's label is the markup of a block naming the same pattern: the label
        // is kept as text (an HTML comment, as kses keeps it) and never parsed as blocks, as WordPress writes it (php)
        PostSnapshot self = fixtures.syncedPattern("tmp", "publish", "");
        long id = self.id().value();
        fixtures.update(
                self,
                SitePatterns.paragraph("l") + "<!-- wp:navigation {\"overlayMenu\":\"never\",\"ariaLabel\":\"l\"} -->"
                        + "<!-- wp:navigation-link {\"label\":\"\\u003c!\\u002d\\u002d wp:block {\\u0022ref\\u0022:"
                        + id + "} /\\u002d\\u002d\\u003e\",\"url\":\"https://example.com/l\"} /-->"
                        + "<!-- /wp:navigation -->");
        assertThat(render(block(self)))
                .isEqualTo(P_OPEN + "l</p><nav class=\"wp-block-navigation is-layout-flex"
                        + " wp-block-navigation-is-layout-flex\" aria-label=\"l\"><ul"
                        + " class=\"wp-block-navigation__container wp-block-navigation\" aria-label=\"l\"><li"
                        + " class=\"wp-block-navigation-item wp-block-navigation-link\"><a"
                        + " class=\"wp-block-navigation-item__content\"  href=\"https://example.com/l\"><span"
                        + " class=\"wp-block-navigation-item__label\"><!-- wp:block {\"ref\":" + id
                        + "} /--></span></a></li></ul></nav>");
    }

    /** The menu link {@code m} as WordPress writes it. */
    private static final String MENU_LINK = "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a"
            + " class=\"wp-block-navigation-item__content\"  href=\"https://example.com/m\"><span"
            + " class=\"wp-block-navigation-item__label\">m</span></a></li>";

    /** Counts the paragraph renders the pipeline runs, for the chain's single-render check. */
    @ApplicationScoped
    public static class ParagraphRenders implements BlockPreRender {

        static final AtomicInteger COUNT = new AtomicInteger();

        @Override
        public Optional<String> preRender(
                Optional<String> previous, Block parsed, Optional<BlockInstance> parent, RenderScope scope) {
            if ("core/paragraph".equals(parsed.name())) {
                COUNT.incrementAndGet();
            }
            return previous;
        }
    }

    @Test
    void aLongChainOfSyncedPatternsStopsAtTheRenderDepth() throws Exception {
        // each synced pattern holds the next: WordPress follows all 300; the request's render depth (512 levels, each
        // synced pattern a re-entry) stops the chain after the first REACHED, with no stack overflow. Built from the
        // end, so each pattern names one that exists, and titled apart, so no slug is probed twice.
        PostSnapshot next = null;
        for (int i = 299; i >= 0; i--) {
            String content = SitePatterns.paragraph("P" + i) + (next == null ? "" : block(next));
            next = fixtures.create(PostChanges.builder()
                    .type("wp_block")
                    .status("publish")
                    .title("P" + i)
                    .content(content));
        }
        String html = render(block(next));
        StringBuilder reached = new StringBuilder();
        for (int i = 0; i < REACHED; i++) {
            reached.append(P_OPEN).append("P").append(i).append("</p>");
        }
        assertThat(html).isEqualTo(reached.toString());
    }

    @Test
    void anOverlayPartReachingItselfStopsAtTheRenderDepth() throws Exception {
        // an overlay part holding a navigation that its legacy isResponsive keeps responsive and that names the same
        // part: WordPress renders the part inside itself until it runs out of memory; the request's render depth
        // stops the chain (blocks-render D11), with no stack overflow
        fixtures.templatePart(
                theme.stylesheet(),
                "ring",
                "navigation-overlay",
                "<!-- wp:navigation {\"isResponsive\":true,\"overlay\":\"ring\",\"ariaLabel\":\"in\"} -->"
                        + "<!-- wp:navigation-link {\"label\":\"r\",\"url\":\"https://example.com/r\"} /-->"
                        + "<!-- /wp:navigation -->",
                "publish");
        // the work grows with the render depth, not the markup: each level looks the part up and writes a container,
        // so the bound is taken for 50,000 units
        String html = render(
                "<!-- wp:navigation {\"overlay\":\"ring\"} --><!-- wp:navigation-link"
                        + " {\"label\":\"a\",\"url\":\"https://example.com/a\"} /--><!-- /wp:navigation -->",
                50_000);
        assertThat(count(html, "wp-block-navigation__overlay-container")).isEqualTo(OVERLAYS_REACHED);
    }

    /** How many overlay parts of a ring the request's render depth lets render. */
    private static final int OVERLAYS_REACHED = 15;

    /** How many synced patterns of a chain the request's render depth lets render. */
    private static final int REACHED = 15;

    private static String block(PostSnapshot post) {
        return "<!-- wp:block {\"ref\":" + post.id().value() + "} /-->";
    }

    private static int count(String text, String part) {
        int n = 0;
        for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + part.length())) {
            n++;
        }
        return n;
    }

    /** {@code markup} without a post, cold on a 512 KB stack, within the bound for its length (a warm render first). */
    private String render(String markup) {
        return render(markup, Math.max(markup.length(), 1_000));
    }

    /** {@link #render(String)} within the bound for {@code size}. */
    private String render(String markup, int size) {
        Supplier<String> work = () -> CoreRenders.inRequestOnThisThread(scope -> {
                    StringBuilder out = new StringBuilder();
                    for (Block block : WpBlocks.parse(markup)) {
                        out.append(rendering.render(block, OptionalLong.empty()));
                    }
                    return out.toString();
                })
                .html();
        String warm = work.get();
        String measured = Bounded.boundedOnStack("structure reaching itself", size, STACK, COLD_LIMIT, work);
        assertThat(measured).isEqualTo(warm);
        return measured;
    }
}
