package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.Arc;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.core.UserId;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.persistence.Options;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.QuarkWordPrincipal;
import org.quarkword.security.SystemIdentity;
import org.quarkword.security.UserProfile;

/**
 * Where {@code core/navigation} takes its blocks from, on both databases, with the values WordPress 7.1.3 gives for
 * the same menus, pages, markup and request (its php runs): a {@code ref} or a legacy {@code navigationMenuId}, the
 * block's own inner blocks, and the fallback (the newest published menu, else a page list), with WordPress's nesting
 * guard. Every navigation is {@code overlayMenu: never} and named apart by its {@code ariaLabel}. Where WordPress writes
 * a published post of another type inside the navigation, QuarkWord writes nothing (core-blocks D70); where WordPress
 * creates its fallback menu during the page view, QuarkWord renders its page list and writes nothing (D69). Expected
 * values write the home address as {@code {home}} and each page's id as {@code {<name>}}.
 */
class NavigationSourcesDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            NavigationSourcesDbTest.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class);

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    BlockRendering rendering;

    @Inject
    LinkBuilder links;

    @Inject
    Options options;

    @Inject
    SiteScope sites;

    @Inject
    SystemIdentity system;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    private final List<Runnable> undo = new ArrayList<>();

    private final Map<String, PostSnapshot> named = new LinkedHashMap<>();

    @AfterEach
    void cleanUp() throws Exception {
        for (int i = undo.size() - 1; i >= 0; i--) {
            undo.get(i).run();
        }
        undo.clear();
        named.clear();
        fixtures.cleanUp();
    }

    @Test
    void refRules() throws Exception {
        // a missing post: no blocks and no fallback; the published menu; a draft, private, pending, scheduled, trashed
        // menu: the fallback (the newest published menu), whoever views; a protected menu: its blocks; a published
        // page and a synced pattern: nothing (WordPress writes their content in the navigation); a draft page: the
        // fallback; no ref: the fallback
        refSite();
        String markup = navs(
                "missing", "\"ref\":999999",
                "menu", ref("m"),
                "draft", ref("draft"),
                "private", ref("private"),
                "pending", ref("pending"),
                "future", ref("future"),
                "trash", ref("trash"),
                "locked", ref("locked"),
                "page", ref("page"),
                "dpage", ref("dpage"),
                "block", ref("block"),
                "fallback", "");
        String expected = "[missing]" + nav("missing", "") + "[menu]" + nav("menu", list("menu", link("M")))
                + fallback("draft") + fallback("private") + fallback("pending") + fallback("future")
                + fallback("trash") + "[locked]" + nav("locked", list("locked", link("locked"))) + "[page]"
                + fallback("dpage") + "[block]" + fallback("fallback") + "[end]";
        assertThat(render(Optional.empty(), Optional.empty(), markup).html()).isEqualTo(expected);
        assertThat(render(Optional.of(administrator()), Optional.empty(), markup)
                        .html())
                .isEqualTo(expected);
    }

    @Test
    void legacyMenuId() throws Exception {
        // navigationMenuId, even null or "", takes the place of ref, and is used without a ref
        refSite();
        String markup = navs(
                "missing-over-menu", ref("m") + ",\"navigationMenuId\":999999",
                "menu-over-missing", "\"ref\":999999,\"navigationMenuId\":" + id("m"),
                "draft-over-menu", ref("m") + ",\"navigationMenuId\":" + id("draft"),
                "null-over-menu", ref("m") + ",\"navigationMenuId\":null",
                "empty-over-menu", ref("m") + ",\"navigationMenuId\":\"\"",
                "menuid-with-inline", "\"navigationMenuId\":" + id("m"));
        assertThat(render(Optional.empty(), Optional.empty(), markup).html())
                .isEqualTo("[missing-over-menu]" + nav("missing-over-menu", "") + "[menu-over-missing]"
                        + nav("menu-over-missing", list("menu-over-missing", link("M")))
                        + fallback("draft-over-menu") + "[null-over-menu]" + nav("null-over-menu", "")
                        + "[empty-over-menu]" + nav("empty-over-menu", "") + "[menuid-with-inline]"
                        + nav("menuid-with-inline", list("menuid-with-inline", link("M"))) + "[end]");
    }

    @Test
    void menuContent() throws Exception {
        // the free text around and between a menu's blocks is dropped; a menu with nothing else (free text, white
        // space, nothing, "0") writes the navigation with no blocks, not the fallback
        pages();
        menus();
        named.put(
                "free",
                menu(
                        "free <b>x</b>\n" + linkBlock("A") + "\n<p>between</p>\n" + paragraph("para") + " tail",
                        "publish",
                        "2024-01-01"));
        named.put("onlyfree", menu("<p>only free</p>", "publish", "2024-01-01"));
        named.put("blank", menu("  \n\t ", "publish", "2024-01-01"));
        named.put("empty", menu("", "publish", "2024-01-01"));
        named.put("zero", menu("0", "publish", "2024-01-01"));
        named.put("zeroish", menu(linkBlock("Z") + "0" + linkBlock("Y"), "publish", "2024-01-01"));
        String markup = navs(
                "free", ref("free"),
                "onlyfree", ref("onlyfree"),
                "blank", ref("blank"),
                "empty", ref("empty"),
                "zero", ref("zero"),
                "zeroish", ref("zeroish"));
        assertThat(render(Optional.empty(), Optional.empty(), markup).html())
                .isEqualTo("[free]" + nav("free", list("free", link("A")) + "<p class=\"wp-block-paragraph\">para</p>")
                        + "[onlyfree]" + nav("onlyfree", "") + "[blank]" + nav("blank", "") + "[empty]"
                        + nav("empty", "") + "[zero]" + nav("zero", "") + "[zeroish]"
                        + nav("zeroish", list("zeroish", link("Z") + link("Y"))) + "[end]");
    }

    @Test
    void inlineBlocks() throws Exception {
        // the block's own blocks; a ref wins over them, even a missing one; free text alone is no block, so the
        // fallback; outputs without an <li> (a paragraph, a hidden link, an empty site logo) close the list, and the
        // site title is wrapped in an item
        refSite();
        option("blogname", "Test");
        String hidden = "<!-- wp:navigation-link {\"label\":\"hidden\",\"kind\":\"post-type\",\"type\":\"page\",\"id\":"
                + id("dpage") + ",\"url\":\"/h\"} /-->";
        String markup = "[inline]" + inline("inline", "", linkBlock("a") + linkBlock("b"))
                + "[ref-and-inline]" + inline("ref-and-inline", "," + ref("m"), linkBlock("inl"))
                + "[missing-and-inline]" + inline("missing-and-inline", ",\"ref\":999999", linkBlock("inl"))
                + "[free-only]" + inline("free-only", "", " <p>free</p> ")
                + "[split]"
                + inline(
                        "split",
                        "",
                        linkBlock("a") + paragraph("p") + linkBlock("b") + hidden + linkBlock("c")
                                + "<!-- wp:site-title /--><!-- wp:site-logo /-->" + linkBlock("d"))
                + "[end]";
        assertThat(render(Optional.empty(), Optional.empty(), markup).html())
                .isEqualTo(expected("[inline]" + nav("inline", list("inline", link("a") + link("b")))
                        + "[ref-and-inline]" + nav("ref-and-inline", list("ref-and-inline", link("M")))
                        + "[missing-and-inline]" + nav("missing-and-inline", "") + fallback("free-only")
                        + "[split]"
                        + nav(
                                "split",
                                list("split", link("a")) + "<p class=\"wp-block-paragraph\">p</p>"
                                        + list("split", link("b"))
                                        + list(
                                                "split",
                                                link("c") + "<li class=\"wp-block-navigation-item\"><h1"
                                                        + " class=\"wp-block-site-title\"><a href=\"{home}\""
                                                        + " target=\"_self\" rel=\"home\">Test</a></h1></li>")
                                        + list("split", link("d")))
                        + "[end]"));
    }

    @Test
    void readBlocksGetTheNavigationsAttributesAsTheirContext() throws Exception {
        // on a single post: a menu's blocks see the navigation's attributes and no post (the post title writes
        // nothing, the page list follows submenuVisibility); the block's own blocks see the post; the fallback's
        // blocks are read as a menu's
        pages();
        named.put("ctx", menu("<!-- wp:post-title /--><!-- wp:page-list /-->", "publish", "2024-01-01"));
        PostSnapshot hello = fixtures.create(PostFixtures.post("Hello world!", paragraph("Welcome")));
        String markup = "[ref]" + navigation("ref", ref("ctx") + ",\"submenuVisibility\":\"click\"")
                + "[inline]"
                + inline("inline", ",\"submenuVisibility\":\"always\"", "<!-- wp:post-title /--><!-- wp:page-list /-->")
                + "[fallback]" + navigation("fallback", "\"submenuVisibility\":\"click\"") + "[end]";
        // the fallback is the menu: it is the newest published one
        assertThat(render(Optional.empty(), Optional.of(hello), markup).html())
                .isEqualTo(expected("[ref]" + nav("ref", list("ref", pageList("open-on-click"))) + "[inline]"
                        + nav(
                                "inline",
                                "<h2 class=\"wp-block-post-title\">Hello world!</h2>"
                                        + list("inline", pageList("open-always")))
                        + "[fallback]" + nav("fallback", list("fallback", pageList("open-on-click"))) + "[end]"));
    }

    @Test
    void legacyColoursReachAMenusBlocks() throws Exception {
        // a legacy rgb colour (even "") replaces the custom one unless a named colour is set (even ""); the page
        // list of a menu shows it, the block's own page list does not
        pages();
        named.put("pl", menu("<!-- wp:page-list /-->", "publish", "2024-01-01"));
        String markup = navs(
                "ref", ref("pl") + ",\"rgbTextColor\":\"#f00\",\"rgbBackgroundColor\":\"#0f0\"",
                "named",
                        ref("pl") + ",\"rgbTextColor\":\"#f00\",\"textColor\":\"red\",\"rgbBackgroundColor\":\"#0f0\","
                                + "\"customBackgroundColor\":\"#00f\"",
                "empty-rgb", ref("pl") + ",\"rgbTextColor\":\"\",\"customTextColor\":\"#00f\"",
                "zero-rgb", ref("pl") + ",\"rgbTextColor\":\"0\",\"customTextColor\":\"#00f\"",
                "empty-named", ref("pl") + ",\"rgbTextColor\":\"#f00\",\"textColor\":\"\"",
                "zero-named", ref("pl") + ",\"rgbTextColor\":\"#f00\",\"textColor\":\"0\"",
                "number-rgb", ref("pl") + ",\"rgbTextColor\":5",
                "bg-empty-named", ref("pl") + ",\"rgbBackgroundColor\":\"#0f0\",\"backgroundColor\":\"\"");
        String html = render(Optional.empty(), Optional.empty(), markup).html();
        String items = expected(pageItems("open-on-hover-click"));
        assertThat(html)
                .contains("<ul style=\"color: #f00;background-color: #0f0\" class=\"has-text-color has-background"
                        + " wp-block-page-list\">" + items + "</ul>")
                .contains("<ul style=\"background-color: #0f0\" class=\"has-text-color has-red-color has-background"
                        + " wp-block-page-list\">" + items + "</ul>")
                .contains("<ul style=\"color:\" class=\"has-text-color wp-block-page-list\">" + items + "</ul>")
                .contains("<ul style=\"color: 0\" class=\"has-text-color wp-block-page-list\">" + items + "</ul>")
                .contains("<ul class=\"has-text-color has--color wp-block-page-list\">" + items + "</ul>")
                .contains("<ul class=\"has-text-color has-0-color wp-block-page-list\">" + items + "</ul>")
                .contains(expected(
                        "[number-rgb]" + nav("number-rgb", list("number-rgb", pageList("open-on-hover-click")))))
                .contains("<ul class=\"has-background has--background-color wp-block-page-list\">" + items + "</ul>");
        String inline = render(
                        Optional.empty(),
                        Optional.empty(),
                        inline("inline", ",\"rgbTextColor\":\"#f00\"", "<!-- wp:page-list /-->"))
                .html();
        assertThat(inline).contains("<ul class=\"wp-block-page-list\">" + items + "</ul>");
    }

    /**
     * WordPress's {@code block_core_navigation_render_inner_blocks} filter has no hook point here, so only
     * the block's own inner blocks render, as WordPress writes them without a filter (php).
     */
    @Test
    void onlyTheBlocksOwnInnerBlocksRender() throws Exception {
        assertThat(render(Optional.empty(), Optional.empty(), inline("own", "", linkBlock("a") + linkBlock("b")))
                        .html())
                .isEqualTo(nav("own", list("own", link("a") + link("b"))));
    }

    /**
     * {@code block_core_navigation_render_fallback} and {@code wp_navigation_should_create_fallback} have
     * no hook point here, classic menus (which WordPress's fallback turns into a menu) are not stored, and the
     * {@code __unstableLocation} attribute (the Gutenberg plugin's) is not read. With no menu the fallback is the page
     * list, as WordPress writes it on a site without a classic menu (php), and no menu is written (D69); with a
     * published menu, a navigation naming a location shows the newest menu, as WordPress's (php).
     */
    @Test
    void onlyTheFallbackItFindsRenders() throws Exception {
        pages();
        assertThat(render(
                                Optional.empty(),
                                Optional.empty(),
                                navs("fb", "", "loc", "\"__unstableLocation\":\"primary\""))
                        .html())
                .isEqualTo(expected("[fb]" + nav("fb", list("fb", pageList("open-on-hover-click"))) + "[loc]"
                        + nav("loc", list("loc", pageList("open-on-hover-click"))) + "[end]"));
        assertThat(menuRows()).isEqualTo("0");
        menu(linkBlock("FB"), "publish", "2026-01-01");
        assertThat(render(Optional.empty(), Optional.empty(), navs("loc", "\"__unstableLocation\":\"primary\""))
                        .html())
                .isEqualTo("[loc]" + nav("loc", list("loc", link("FB"))) + "[end]");
    }

    /**
     * {@code block_core_navigation_listable_blocks} has no hook point here, so only the site title, the
     * site logo and the social links are wrapped in an item; empty social links write nothing, as WordPress writes
     * them without a filter (php).
     */
    @Test
    void onlyTheListedBlocksAreWrapped() throws Exception {
        option("blogname", "Test");
        String markup = inline("listed", "", "<!-- wp:site-title /-->" + linkBlock("a") + "<!-- wp:social-links /-->");
        assertThat(render(Optional.empty(), Optional.empty(), markup).html())
                .isEqualTo(expected(nav(
                        "listed",
                        list(
                                "listed",
                                "<li class=\"wp-block-navigation-item\"><h1 class=\"wp-block-site-title\"><a"
                                        + " href=\"{home}\" target=\"_self\" rel=\"home\">Test</a></h1></li>"
                                        + link("a")))));
    }

    @Test
    void fallbackPageListWritesNothing() throws Exception {
        // no menu: a page list, for a visitor and an administrator, twice in one page, and no menu is written
        pages();
        String markup = navs("one", "", "two", "");
        assertThat(render(Optional.empty(), Optional.empty(), markup).html())
                .isEqualTo(expected("[one]" + nav("one", list("one", pageList("open-on-hover-click"))) + "[two]"
                        + nav("two", list("two", pageList("open-on-hover-click"))) + "[end]"));
        assertThat(render(Optional.of(administrator()), Optional.empty(), SINGLE)
                        .html())
                .isEqualTo(expected(NAV_PLAIN + UL_PLAIN + pageList("open-on-hover-click") + "</ul></nav>"));
        assertThat(menuRows()).isEqualTo("0");
    }

    @Test
    void fallbackWithoutPages() throws Exception {
        assertThat(single()).isEqualTo(NAV_PLAIN + "</nav>");
        assertThat(menuRows()).isEqualTo("0");
    }

    @Test
    void fallbackNewestPublished() throws Exception {
        // the newest published menu wins over older ones and newer drafts, private and pending menus; of two on one
        // date, the higher id
        pages();
        menu(linkBlock("old"), "publish", "2025-01-01");
        menu(linkBlock("tieLow"), "publish", "2026-02-01");
        menu(linkBlock("tieHigh"), "publish", "2026-02-01");
        menu(linkBlock("draft"), "draft", "2026-03-01");
        menu(linkBlock("private"), "private", "2026-03-01");
        menu(linkBlock("pending"), "pending", "2026-03-01");
        assertThat(single()).isEqualTo(NAV_PLAIN + UL_PLAIN + link("tieHigh") + "</ul></nav>");
    }

    @Test
    void fallbackMenuContent() throws Exception {
        // the newest menu's free text is dropped; with nothing else, or only white space, the page list; holding a
        // navigation, nothing (the nesting guard)
        pages();
        PostSnapshot free = menu("<p>only free</p>", "publish", "2026-01-01");
        assertThat(single())
                .isEqualTo(expected(NAV_PLAIN + UL_PLAIN + pageList("open-on-hover-click") + "</ul></nav>"));
        fixtures.update(free, " \n ");
        assertThat(single())
                .isEqualTo(expected(NAV_PLAIN + UL_PLAIN + pageList("open-on-hover-click") + "</ul></nav>"));
        fixtures.update(free, "<p>x</p>" + linkBlock("L") + " y");
        assertThat(single()).isEqualTo(NAV_PLAIN + UL_PLAIN + link("L") + "</ul></nav>");
        fixtures.update(free, linkBlock("L") + "<!-- wp:navigation {\"overlayMenu\":\"never\"} /-->");
        assertThat(single()).isEmpty();
    }

    @Test
    void selfReference() throws Exception {
        // a menu naming itself, an inline navigation inside another, one deep in a submenu's group, a menu holding a
        // group holding a navigation: nothing, and nothing queued; a link after them renders
        pages();
        PostSnapshot self = menu("tmp", "publish", "2024-01-01");
        fixtures.update(
                self,
                linkBlock("s") + navigation("selfref", "\"ref\":" + self.id().value()));
        PostSnapshot grouped = menu(
                linkBlock("g") + "<!-- wp:group --><div class=\"wp-block-group\">" + navigation("in-group", "")
                        + "</div><!-- /wp:group -->",
                "publish",
                "2024-01-01");
        String markup = "[self]" + navigation("self", "\"ref\":" + self.id().value())
                + "[inline]" + inline("inline", "", linkBlock("a") + navigation("inner", ""))
                + "[deep]"
                + inline(
                        "deep",
                        "",
                        "<!-- wp:navigation-submenu {\"label\":\"S\",\"url\":\"/s\"} --><!-- wp:group --><div"
                                + " class=\"wp-block-group\">" + navigation("deeper", "")
                                + "</div><!-- /wp:group --><!-- /wp:navigation-submenu -->")
                + "[grouped]" + navigation("grouped", "\"ref\":" + grouped.id().value()) + "[after]"
                + linkBlock("after") + "[end]";
        CoreRenders.Rendered html = render(Optional.empty(), Optional.empty(), markup);
        assertThat(html.html()).isEqualTo("[self][inline][deep][grouped][after]" + link("after") + "[end]");
        assertThat(html.styles()).containsExactly("wp-block-navigation-link");
    }

    @Test
    void syncedPatternsInTheBlocksOwnBlocks() throws Exception {
        // WordPress's first, discarded render of a navigation's own blocks puts each synced pattern's blocks into it,
        // so a navigation a synced pattern holds (in a group, through another synced pattern, under a submenu or a
        // hidden link) stops the navigation; a draft or protected synced pattern, one rendering already, a missing
        // one and one in a menu do not
        pages();
        PostSnapshot leaf = menu(linkBlock("leaf"), "publish", "2024-01-01");
        PostSnapshot sync = synced(
                "<!-- wp:group --><div class=\"wp-block-group\">"
                        + navigation("x", "\"ref\":" + leaf.id().value()) + "</div><!-- /wp:group -->",
                "publish",
                "");
        PostSnapshot plain = synced(paragraph("plain"), "publish", "");
        PostSnapshot outer = synced(paragraph("o") + block(sync), "publish", "");
        PostSnapshot draft = synced(navigation("d", "\"ref\":" + leaf.id().value()), "draft", "");
        PostSnapshot locked = synced(navigation("l", "\"ref\":" + leaf.id().value()), "publish", "pw");
        PostSnapshot self = synced("tmp", "publish", "");
        fixtures.update(self, inline("in-self", "", linkBlock("a") + block(self)));
        String markup = in("sync", block(sync)) + in("plain", block(plain)) + in("nested", block(outer))
                + in("draft", block(draft)) + in("protected", block(locked))
                + in(
                        "submenu",
                        "<!-- wp:navigation-submenu {\"label\":\"S\",\"url\":\"/s\"} -->" + block(sync)
                                + "<!-- /wp:navigation-submenu -->")
                + in(
                        "hidden",
                        "<!-- wp:navigation-link {\"label\":\"H\",\"kind\":\"post-type\",\"type\":\"page\",\"id\":999999,"
                                + "\"url\":\"/h\"} -->" + block(sync) + "<!-- /wp:navigation-link -->")
                + in("missing", "<!-- wp:block {\"ref\":999999} /-->") + "[end]";
        assertThat(render(Optional.empty(), Optional.empty(), markup).html())
                .isEqualTo("[sync][plain]"
                        + nav("o-plain", list("o-plain", link("a")) + "<p class=\"wp-block-paragraph\">plain</p>")
                        + "[nested][draft]" + nav("o-draft", list("o-draft", link("a"))) + "[protected]"
                        + nav("o-protected", list("o-protected", link("a"))) + "[submenu][hidden][missing]"
                        + nav("o-missing", list("o-missing", link("a"))) + "[end]");
        assertThat(render(Optional.empty(), Optional.empty(), block(self)).html())
                .isEqualTo(nav("in-self", list("in-self", link("a"))));
        PostSnapshot holder = menu(linkBlock("a") + block(sync), "publish", "2024-01-01");
        assertThat(render(
                                Optional.empty(),
                                Optional.empty(),
                                navigation("r", "\"ref\":" + holder.id().value()))
                        .html())
                .isEqualTo(nav(
                        "r",
                        list(
                                "r",
                                link("a") + "<div class=\"wp-block-group\"><div class=\"wp-block-group__inner-container"
                                        + " is-layout-flow wp-block-group-is-layout-flow\">"
                                        + nav("x", list("x", link("leaf"))) + "</div></div>")));
    }

    @Test
    void syncedPatternsTheDiscardedRenderLeavesAlone() throws Exception {
        // as an administrator: a synced pattern's blocks take the place of the block's saved inner blocks, so a
        // navigation saved inside a published pattern's block no longer counts, while one saved inside a draft's
        // block does; a private synced pattern is not expanded; nor is one in a query loop's post template, which
        // WordPress renders from copies, so the navigation renders with the pattern's navigation in the loop item
        pages();
        UserId admin = administrator();
        PostSnapshot leaf = menu(linkBlock("leaf"), "publish", "2024-01-01");
        PostSnapshot sync = synced(navigation("x", "\"ref\":" + leaf.id().value()), "publish", "");
        PostSnapshot hidden = fixtures.create(org.quarkword.posts.PostChanges.builder()
                .type("wp_block")
                .status("private")
                .title("Pv")
                .content(navigation("pv", "\"ref\":" + leaf.id().value())));
        PostSnapshot plain = synced(paragraph("pp"), "publish", "");
        PostSnapshot draft = synced(paragraph("dp"), "draft", "");
        fixtures.create(PostFixtures.post("Looped", paragraph("looped")));
        String markup = in(
                        "expanded",
                        "<!-- wp:block {\"ref\":" + plain.id().value() + "} -->" + navigation("saved", "")
                                + "<!-- /wp:block -->")
                + in(
                        "kept",
                        "<!-- wp:block {\"ref\":" + draft.id().value() + "} -->" + navigation("saved2", "")
                                + "<!-- /wp:block -->")
                + in("private", block(hidden)) + "[end]";
        assertThat(render(Optional.of(admin), Optional.empty(), markup).html())
                .isEqualTo("[expanded]"
                        + nav("o-expanded", list("o-expanded", link("a")) + "<p class=\"wp-block-paragraph\">pp</p>")
                        + "[kept][private]" + nav("o-private", list("o-private", link("a"))) + "[end]");
        // a block naming a synced pattern being expanded on its own path (a pattern holding itself, a ring) is
        // stopped by the pattern's guard and keeps its saved inner blocks, so a navigation saved there counts; the
        // same pattern twice side by side is expanded both times, so the saved navigation of the second does not
        PostSnapshot self = synced("tmp", "publish", "");
        fixtures.update(
                self,
                paragraph("sa") + "<!-- wp:block {\"ref\":" + self.id().value() + "} -->" + navigation("insa", "")
                        + "<!-- /wp:block -->");
        PostSnapshot ringA = synced("tmp", "publish", "");
        PostSnapshot ringB = synced(
                "<!-- wp:block {\"ref\":" + ringA.id().value() + "} -->" + navigation("inring", "")
                        + "<!-- /wp:block -->",
                "publish",
                "");
        fixtures.update(ringA, paragraph("a2") + block(ringB));
        PostSnapshot twice = synced(paragraph("p2"), "publish", "");
        assertThat(render(
                                Optional.of(admin),
                                Optional.empty(),
                                in("self", block(self)) + in("ring", block(ringA))
                                        + in(
                                                "twice",
                                                block(twice) + "<!-- wp:block {\"ref\":"
                                                        + twice.id().value() + "} -->" + navigation("sv", "")
                                                        + "<!-- /wp:block -->")
                                        + "[end]")
                        .html())
                .isEqualTo("[self][ring][twice]"
                        + nav(
                                "o-twice",
                                list("o-twice", link("a")) + "<p class=\"wp-block-paragraph\">p2</p>"
                                        + "<p class=\"wp-block-paragraph\">p2</p>")
                        + "[end]");
        String loop = render(
                        Optional.of(admin),
                        Optional.empty(),
                        in(
                                "ptpl",
                                "<!-- wp:query {\"queryId\":1,\"query\":{\"perPage\":1,\"postType\":\"post\","
                                        + "\"inherit\":false}} --><div class=\"wp-block-query\"><!-- wp:post-template -->"
                                        + block(sync) + "<!-- /wp:post-template --></div><!-- /wp:query -->"))
                .html();
        // WordPress names the pattern's navigation "x 2": its discarded render counted the name once (D78)
        assertThat(loop)
                .startsWith("[ptpl]<nav class=\"wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\""
                        + " aria-label=\"o-ptpl\"><ul class=\"wp-block-navigation__container wp-block-navigation\""
                        + " aria-label=\"o-ptpl\">" + link("a") + "<div class=\"wp-block-query is-layout-flow"
                        + " wp-block-query-is-layout-flow\"><ul class=\"wp-block-post-template is-layout-flow"
                        + " wp-block-post-template-is-layout-flow\"><li class=\"wp-block-post post-")
                .endsWith("\">" + nav("x", list("x", link("leaf"))) + "</li></ul></div></ul></nav>");
    }

    @Test
    void submenuColourSwitchFollowsTheDiscardedRender() throws Exception {
        // a coloured submenu with a child, first in its request: as the navigation's own block, WordPress's first,
        // discarded render switches the submenu colour support on, so its item carries its colours; as a menu's
        // block there is no such render, so it does not
        String submenu = "<!-- wp:navigation-submenu {\"label\":\"Two\",\"url\":\"https://e.x/Two\",\"textColor\":"
                + "\"accent-1\"} --><!-- wp:navigation-link {\"label\":\"c\",\"url\":\"https://e.x/c\"} /-->"
                + "<!-- /wp:navigation-submenu -->";
        PostSnapshot menu = menu(submenu, "publish", "2024-01-01");
        assertThat(render(
                                Optional.empty(),
                                Optional.empty(),
                                "<!-- wp:navigation {\"overlayMenu\":\"never\"} -->" + submenu
                                        + "<!-- /wp:navigation -->")
                        .html())
                .contains("class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu"
                        + " has-text-color has-accent-1-color\"><a");
        assertThat(render(
                                Optional.empty(),
                                Optional.empty(),
                                "<!-- wp:navigation {\"overlayMenu\":\"never\",\"ref\":"
                                        + menu.id().value() + "} /-->")
                        .html())
                .contains("class=\"wp-block-navigation-item has-child open-on-hover-click"
                        + " wp-block-navigation-submenu\"><a");
    }

    // ---- the sites

    /**
     * The pages and menus of the ref cases: About and Contact; the fallback menu FB (the newest published), the
     * published menu M; a draft, private, pending, scheduled, trashed and protected menu; a published page, a draft
     * page and a synced pattern.
     */
    private void refSite() throws Exception {
        pages();
        menus();
        for (String status : List.of("draft", "private", "pending")) {
            named.put(status, menu(linkBlock(status), status, "2024-01-01"));
        }
        named.put("future", menu(linkBlock("future"), "future", "2030-01-01"));
        PostSnapshot trash = menu(linkBlock("trash"), "publish", "2024-01-01");
        fixtures.trash(trash);
        named.put("trash", trash);
        named.put(
                "locked",
                fixtures.create(PostChanges.builder()
                        .type("wp_navigation")
                        .status("publish")
                        .title("")
                        .content(linkBlock("locked"))
                        .password("pw")
                        .dateGmt(Instant.parse("2024-01-01T00:00:00Z"))));
        named.put(
                "page",
                fixtures.create(PostFixtures.page("A page", paragraph("page body"))
                        .dateGmt(Instant.parse("2024-01-01T00:00:00Z"))));
        named.put(
                "dpage", fixtures.create(PostFixtures.page("D page", "<p>d</p>").status("draft")));
        named.put("block", synced(paragraph("synced"), "publish", ""));
    }

    /** About (menu order 0) and Contact (1). */
    private void pages() throws Exception {
        named.put("about", fixtures.create(PostFixtures.page("About", 0, 0, "publish")));
        named.put("contact", fixtures.create(PostFixtures.page("Contact", 0, 1, "publish")));
    }

    /** The fallback menu FB (2026-01-01) and the menu M (2025-01-01), both untitled and published. */
    private void menus() throws Exception {
        named.put("fb", menu(linkBlock("FB"), "publish", "2026-01-01"));
        named.put("m", menu(linkBlock("M"), "publish", "2025-01-01"));
    }

    private PostSnapshot menu(String content, String status, String day) throws Exception {
        return fixtures.navigation("", content, status, Instant.parse(day + "T00:00:00Z"));
    }

    private PostSnapshot synced(String content, String status, String password) throws Exception {
        return fixtures.syncedPattern(content, status, password);
    }

    private UserId administrator() throws Exception {
        UserProfile admin = fixtures.user("Navigation Admin", Optional.empty());
        fixtures.member(PostFixtures.MAIN, admin.id(), "administrator");
        return admin.id();
    }

    private long id(String name) {
        return named.get(name).id().value();
    }

    private String ref(String name) {
        return "\"ref\":" + id(name);
    }

    private String menuRows() {
        return Jdbc.firstRow(dataSource, "select count(*) from qw_post where type = 'wp_navigation'")
                .get(0);
    }

    // ---- markup

    private static String navigation(String label, String more) {
        return "<!-- wp:navigation {\"overlayMenu\":\"never\",\"ariaLabel\":\"" + label + "\""
                + (more.isEmpty() ? "" : "," + more) + "} /-->";
    }

    private static String inline(String label, String more, String inner) {
        return "<!-- wp:navigation {\"overlayMenu\":\"never\",\"ariaLabel\":\"" + label + "\"" + more + "} -->" + inner
                + "<!-- /wp:navigation -->";
    }

    /** Each navigation of {@code pairs} (label, more attributes), its label in brackets first, then {@code [end]}. */
    private static String navs(String... pairs) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < pairs.length; i += 2) {
            out.append('[').append(pairs[i]).append(']').append(navigation(pairs[i], pairs[i + 1]));
        }
        return out.append("[end]").toString();
    }

    /** An inline navigation labelled {@code o-<key>}, a link then {@code inner}, its key in brackets first. */
    private static String in(String key, String inner) {
        return "[" + key + "]" + inline("o-" + key, "", linkBlock("a") + inner);
    }

    private static String linkBlock(String label) {
        return "<!-- wp:navigation-link {\"label\":\"" + label + "\",\"url\":\"https://example.com/" + label
                + "\"} /-->";
    }

    private static String paragraph(String text) {
        return "<!-- wp:paragraph --><p>" + text + "</p><!-- /wp:paragraph -->";
    }

    private static String block(PostSnapshot post) {
        return "<!-- wp:block {\"ref\":" + post.id().value() + "} /-->";
    }

    // ---- WordPress's output, in the pieces its runs print

    private static final String NAV_PLAIN =
            "<nav class=\"wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\">";

    private static final String SINGLE = "<!-- wp:navigation {\"overlayMenu\":\"never\"} /-->";

    private static final String UL_PLAIN = "<ul class=\"wp-block-navigation__container wp-block-navigation\">";

    private static String nav(String label, String inner) {
        return "<nav class=\"wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\" aria-label=\""
                + label + "\">" + inner + "</nav>";
    }

    private static String list(String label, String items) {
        return "<ul class=\"wp-block-navigation__container wp-block-navigation\" aria-label=\"" + label + "\">" + items
                + "</ul>";
    }

    private static String link(String label) {
        return "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a"
                + " class=\"wp-block-navigation-item__content\"  href=\"https://example.com/" + label + "\"><span"
                + " class=\"wp-block-navigation-item__label\">" + label + "</span></a></li>";
    }

    /** The navigation labelled {@code label} showing the fallback menu FB, its label in brackets first. */
    private static String fallback(String label) {
        return "[" + label + "]" + nav(label, list(label, link("FB")));
    }

    private static String pageItems(String mode) {
        return "<li class=\"wp-block-pages-list__item wp-block-navigation-item " + mode + "\"><a"
                + " class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\""
                + " href=\"{home}/?page_id={about}\">About</a></li><li class=\"wp-block-pages-list__item"
                + " wp-block-navigation-item " + mode + "\"><a class=\"wp-block-pages-list__item__link"
                + " wp-block-navigation-item__content\" href=\"{home}/?page_id={contact}\">Contact</a></li>";
    }

    private static String pageList(String mode) {
        return "<ul class=\"wp-block-page-list\">" + pageItems(mode) + "</ul>";
    }

    /** {@code expected} with the home address and each named post's id in place of their placeholders. */
    private String expected(String expected) {
        String out = expected.replace("{home}", home());
        for (Map.Entry<String, PostSnapshot> post : named.entrySet()) {
            out = out.replace(
                    "{" + post.getKey() + "}",
                    Long.toString(post.getValue().id().value()));
        }
        return out;
    }

    private String home() {
        return CoreRenders.inRequest(scope -> links.home()).html();
    }

    // ---- rendering

    /** One unnamed navigation with no attribute but {@code overlayMenu: never}, for a visitor. */
    private String single() {
        return render(Optional.empty(), Optional.empty(), SINGLE).html();
    }

    /**
     * WordPress's {@code do_blocks(markup)} as {@code viewer} (a visitor when empty), on {@code post}'s own page (its
     * main query, global post and context) when given, else without a main query.
     */
    private CoreRenders.Rendered render(Optional<UserId> viewer, Optional<PostSnapshot> post, String markup) {
        return CoreRenders.inRequest(scope -> {
            viewer.ifPresent(user -> Arc.container()
                    .instance(CurrentIdentityAssociation.class)
                    .get()
                    .setIdentity(identity(user)));
            post.ifPresent(single -> queries.set(TestMainQueries.singular(single)));
            OptionalLong postId =
                    post.map(single -> OptionalLong.of(single.id().value())).orElse(OptionalLong.empty());
            StringBuilder out = new StringBuilder();
            for (Block block : WpBlocks.parse(markup)) {
                out.append(rendering.render(block, postId));
            }
            return out.toString();
        });
    }

    private static QuarkusSecurityIdentity identity(UserId user) {
        String subject = "user-" + user.value();
        return QuarkusSecurityIdentity.builder()
                .setPrincipal(new QuarkusPrincipal(subject))
                .addAttribute(QuarkWordPrincipal.ATTRIBUTE, new QuarkWordPrincipal(user, subject))
                .build();
    }

    // ---- options

    private void option(String name, String value) throws Exception {
        List<String> row =
                Jdbc.firstRow(dataSource, "select value from qw_option where site_id = 1 and name = ?", name);
        undo.add(() -> {
            Jdbc.update(dataSource, "delete from qw_option where site_id = 1 and name = ?", name);
            if (row != null && !row.isEmpty()) {
                String cast = TestDb.kind().equals("postgresql") ? "cast(? as json)" : "?";
                Jdbc.update(
                        dataSource,
                        "insert into qw_option (site_id, name, value, autoload) values (1, ?, " + cast + ", true)",
                        name,
                        row.get(0));
            }
        });
        sites.call(PostFixtures.MAIN, () -> system.call(() -> options.set(name, TextNode.valueOf(value))));
    }
}
