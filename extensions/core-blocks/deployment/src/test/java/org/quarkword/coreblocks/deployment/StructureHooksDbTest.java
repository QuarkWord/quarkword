package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeProvider;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostMeta;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.SystemIdentity;

/**
 * The block hooks in synced patterns and patterns, on both databases, as WordPress 7.1.3 inserts them (its php run,
 * with the same hooked type): a type hooked as the first child of {@code core/block} opens every synced pattern
 * except one whose post lists it in {@code _wp_ignored_hooked_blocks}, and a type hooked after
 * {@code core/separator} follows a pattern's separator. A type hooked as the first child of {@code core/template-part}
 * opens a database template part, unless the part's post lists it. A type hooked as the last child of
 * {@code core/navigation} closes every menu a navigation reads, the fallback's included (the newest menu, or the page
 * list of the menu WordPress creates when there is none), unless the menu lists it; never a navigation's own blocks.
 */
class StructureHooksDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            StructureHooksDbTest.class,
            Hooked.class,
            HookedRenderer.class,
            CoreRenders.class,
            SitePatterns.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class);

    /**
     * {@code qw/hooked}: the first child of {@code core/block} and of {@code core/template-part}, after
     * {@code core/separator}, and the last child of {@code core/navigation}.
     */
    @ApplicationScoped
    public static class Hooked implements BlockTypeProvider {
        @Override
        public List<BlockType> blockTypes() {
            try {
                ObjectNode hooks = (ObjectNode) new ObjectMapper()
                        .readTree("{\"core/block\":\"first_child\",\"core/separator\":\"after\","
                                + "\"core/template-part\":\"first_child\",\"core/navigation\":\"last_child\"}");
                return List.of(BlockType.builder("qw/hooked").blockHooks(hooks).build());
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }
    }

    /** Writes {@code <i>hooked</i>}. */
    @ApplicationScoped
    public static class HookedRenderer implements BlockRenderer {
        @Override
        public String blockName() {
            return "qw/hooked";
        }

        @Override
        public String render(BlockRenderContext context) {
            return "<i>hooked</i>";
        }
    }

    @Inject
    PostFixtures fixtures;

    @Inject
    BlockRendering rendering;

    @Inject
    PostMeta meta;

    @Inject
    SiteScope sites;

    @Inject
    SystemIdentity system;

    @Inject
    ThemeSupports theme;

    @Inject
    LinkBuilder links;

    @AfterEach
    void cleanUp() throws Exception {
        fixtures.cleanUp();
    }

    @Test
    void hookedBlocksInSyncedPatternsAndPatterns() throws Exception {
        PostSnapshot hooked = fixtures.syncedPattern(SitePatterns.paragraph("s"), "publish", "");
        PostSnapshot ignoring = fixtures.syncedPattern(SitePatterns.paragraph("i"), "publish", "");
        sites.call(
                PostFixtures.MAIN,
                () -> system.call(() -> {
                    meta.update(ignoring.id(), "_wp_ignored_hooked_blocks", TextNode.valueOf("[\"qw/hooked\"]"));
                    return null;
                }));
        CoreRenders.Rendered html = CoreRenders.doBlocks(
                rendering,
                "<!-- wp:block {\"ref\":" + hooked.id().value() + "} /-->[i]<!-- wp:block {\"ref\":"
                        + ignoring.id().value() + "} /-->[p]<!-- wp:pattern {\"slug\":\"qw-test/sep\"} /-->",
                Optional.empty());
        assertThat(html.html())
                .isEqualTo("<i>hooked</i><p class=\"wp-block-paragraph\">s</p>[i]<p class=\"wp-block-paragraph\">i</p>"
                        + "[p]<hr class=\"wp-block-separator has-alpha-channel-opacity\"/><i>hooked</i>");
        assertThat(html.styles())
                .containsExactly("wp-block-paragraph", "wp-block-block", "wp-block-separator", "wp-block-pattern");
    }

    @Test
    void hookedBlocksInDatabaseTemplateParts() throws Exception {
        fixtures.templatePart(theme.stylesheet(), "h", null, SitePatterns.paragraph("p"), "publish");
        PostSnapshot ignoring =
                fixtures.templatePart(theme.stylesheet(), "hi", null, SitePatterns.paragraph("q"), "publish");
        sites.call(
                PostFixtures.MAIN,
                () -> system.call(() -> {
                    meta.update(ignoring.id(), "_wp_ignored_hooked_blocks", TextNode.valueOf("[\"qw/hooked\"]"));
                    return null;
                }));
        CoreRenders.Rendered html = CoreRenders.doBlocks(
                rendering,
                "<!-- wp:template-part {\"slug\":\"h\"} /-->[i]<!-- wp:template-part {\"slug\":\"hi\"} /-->",
                Optional.empty());
        assertThat(html.html())
                .isEqualTo("<div class=\"wp-block-template-part\"><i>hooked</i><p class=\"wp-block-paragraph\">p</p>"
                        + "</div>[i]<div class=\"wp-block-template-part\"><p class=\"wp-block-paragraph\">q</p></div>");
        // the content tags queue their wp-img-auto-sizes-contain style here, in the page's head in WordPress (D6)
        assertThat(html.styles())
                .containsExactly("wp-block-paragraph", "wp-img-auto-sizes-contain", "wp-block-template-part");
    }

    @Test
    void hookedBlocksInMenus() throws Exception {
        // a ref menu, a menu that ignores the type, the newest menu as the fallback, and the block's own blocks
        fixtures.create(PostFixtures.page("About", 0, 0, "publish"));
        fixtures.create(PostFixtures.page("Contact", 0, 1, "publish"));
        fixtures.navigation("", menuLink("FB"), "publish", Instant.parse("2026-01-01T00:00:00Z"));
        PostSnapshot menu = fixtures.navigation("", menuLink("M"), "publish", Instant.parse("2025-01-01T00:00:00Z"));
        PostSnapshot ignoring =
                fixtures.navigation("", menuLink("ign"), "publish", Instant.parse("2020-01-01T00:00:00Z"));
        ignore(ignoring);
        CoreRenders.Rendered html = CoreRenders.doBlocks(
                rendering,
                "[ref]" + navigation("ref", "\"ref\":" + menu.id().value()) + "[ignoring]"
                        + navigation("ignoring", "\"ref\":" + ignoring.id().value()) + "[fallback]"
                        + navigation("fallback", "") + "[end]"
                        + "<!-- wp:navigation {\"overlayMenu\":\"never\",\"ariaLabel\":\"inline\"} -->"
                        + menuLink("i") + "<!-- /wp:navigation -->",
                Optional.empty());
        assertThat(html.html())
                .isEqualTo("[ref]" + nav("ref", list("ref", item("M")) + HOOKED) + "[ignoring]"
                        + nav("ignoring", list("ignoring", item("ign"))) + "[fallback]"
                        + nav("fallback", list("fallback", item("FB")) + HOOKED) + "[end]"
                        + nav("inline", list("inline", item("i"))));
        assertThat(html.styles()).containsExactly("wp-block-navigation-link", "wp-block-navigation");

        // a ref menu of white space only, and one of free text only: the hooked block alone
        PostSnapshot blank = fixtures.navigation("", " \n ", "publish", Instant.parse("2024-01-01T00:00:00Z"));
        PostSnapshot free = fixtures.navigation("", "<p>f</p>", "publish", Instant.parse("2024-01-01T00:00:00Z"));
        assertThat(CoreRenders.doBlocks(
                                rendering,
                                "[blank]"
                                        + navigation(
                                                "blank", "\"ref\":" + blank.id().value()) + "[free]"
                                        + navigation(
                                                "free", "\"ref\":" + free.id().value()) + "[end]",
                                Optional.empty())
                        .html())
                .isEqualTo("[blank]" + nav("blank", HOOKED) + "[free]" + nav("free", HOOKED) + "[end]");
    }

    @Test
    void hookedBlocksInTheDefaultFallback() throws Exception {
        // no menu: the page list of the menu WordPress creates, closed by the hooked block; the newest menu holding
        // only white space: the page list, closed by it; one that ignores the type and holds only free text: the
        // page list alone
        PostSnapshot about = fixtures.create(PostFixtures.page("About", 0, 0, "publish"));
        PostSnapshot contact = fixtures.create(PostFixtures.page("Contact", 0, 1, "publish"));
        String home = CoreRenders.inRequest(scope -> links.home()).html();
        String pages = "<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item wp-block-navigation-item"
                + " open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\""
                + " href=\"" + home + "/?page_id=" + about.id().value() + "\">About</a></li><li"
                + " class=\"wp-block-pages-list__item wp-block-navigation-item open-on-hover-click\"><a"
                + " class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"" + home
                + "/?page_id=" + contact.id().value() + "\">Contact</a></li></ul>";
        String single = "<!-- wp:navigation {\"overlayMenu\":\"never\"} /-->";
        String plain = "<nav class=\"wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\"><ul"
                + " class=\"wp-block-navigation__container wp-block-navigation\">";
        assertThat(CoreRenders.doBlocks(rendering, single, Optional.empty()).html())
                .isEqualTo(plain + pages + "</ul>" + HOOKED + "</nav>");
        PostSnapshot blank = fixtures.navigation("", " \n ", "publish", Instant.parse("2026-01-01T00:00:00Z"));
        assertThat(CoreRenders.doBlocks(rendering, single, Optional.empty()).html())
                .isEqualTo(plain + pages + "</ul>" + HOOKED + "</nav>");
        fixtures.update(blank, "<p>x</p>");
        ignore(blank);
        assertThat(CoreRenders.doBlocks(rendering, single, Optional.empty()).html())
                .isEqualTo(plain + pages + "</ul></nav>");
    }

    private static final String HOOKED = "<i>hooked</i>";

    private void ignore(PostSnapshot post) throws Exception {
        sites.call(
                PostFixtures.MAIN,
                () -> system.call(() -> {
                    meta.update(post.id(), "_wp_ignored_hooked_blocks", TextNode.valueOf("[\"qw/hooked\"]"));
                    return null;
                }));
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
}
