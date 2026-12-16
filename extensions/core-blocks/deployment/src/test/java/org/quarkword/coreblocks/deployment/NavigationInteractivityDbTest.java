package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.coreblocks.deployment.SubmenuExpected.AFTER;
import static org.quarkword.coreblocks.deployment.SubmenuExpected.CASTS;
import static org.quarkword.coreblocks.deployment.SubmenuExpected.CHILDLESS_SUBMENU;
import static org.quarkword.coreblocks.deployment.SubmenuExpected.CLICK_NO_ICON;
import static org.quarkword.coreblocks.deployment.SubmenuExpected.CURSOR_CLICK;
import static org.quarkword.coreblocks.deployment.SubmenuExpected.CURSOR_WITHOUT_TOGGLES;
import static org.quarkword.coreblocks.deployment.SubmenuExpected.CUSTOM_HTML;
import static org.quarkword.coreblocks.deployment.SubmenuExpected.CUSTOM_HTML_ONLY;
import static org.quarkword.coreblocks.deployment.SubmenuExpected.FALLBACK_PAGES;
import static org.quarkword.coreblocks.deployment.SubmenuExpected.FALLBACK_PAGES_RESPONSIVE;
import static org.quarkword.coreblocks.deployment.SubmenuExpected.GROUPED_SUBMENU;
import static org.quarkword.coreblocks.deployment.SubmenuExpected.KEPT_RENDER_SEES_THE_FLAG;
import static org.quarkword.coreblocks.deployment.SubmenuExpected.MODES;
import static org.quarkword.coreblocks.deployment.SubmenuExpected.NAVIGATION_VIEW;
import static org.quarkword.coreblocks.deployment.SubmenuExpected.NESTED_HOVER;
import static org.quarkword.coreblocks.deployment.SubmenuExpected.NOT_YET_STICKY;
import static org.quarkword.coreblocks.deployment.SubmenuExpected.NO_ICON;
import static org.quarkword.coreblocks.deployment.SubmenuExpected.NO_SUBMENUS;
import static org.quarkword.coreblocks.deployment.SubmenuExpected.OVERLAY_SUBMENU;
import static org.quarkword.coreblocks.deployment.SubmenuExpected.PAGES_CLICK;
import static org.quarkword.coreblocks.deployment.SubmenuExpected.PAGES_DRAFT_PARENT;
import static org.quarkword.coreblocks.deployment.SubmenuExpected.PAGES_FLAT;
import static org.quarkword.coreblocks.deployment.SubmenuExpected.PAGES_HOVER;
import static org.quarkword.coreblocks.deployment.SubmenuExpected.PAGES_LEAF_PARENT;
import static org.quarkword.coreblocks.deployment.SubmenuExpected.PAGES_PRIVATE_PARENT;
import static org.quarkword.coreblocks.deployment.SubmenuExpected.PART_IN_MENU;
import static org.quarkword.coreblocks.deployment.SubmenuExpected.PART_IN_OWN_BLOCKS;
import static org.quarkword.coreblocks.deployment.SubmenuExpected.PART_IN_OWN_BLOCKS_THEN_PLAIN;
import static org.quarkword.coreblocks.deployment.SubmenuExpected.RESPONSIVE_MODES;
import static org.quarkword.coreblocks.deployment.SubmenuExpected.STICKY;
import static org.quarkword.coreblocks.deployment.SubmenuExpected.STICKY_AFTER_NO_ICON;
import static org.quarkword.coreblocks.deployment.SubmenuExpected.STICKY_SYNCED_SUBMENU;
import static org.quarkword.coreblocks.deployment.SubmenuExpected.STICKY_THEN_NO_ICON;
import static org.quarkword.coreblocks.deployment.SubmenuExpected.SYNCED_SUBMENU;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.coreblocks.deployment.CoreRenders.Rendered;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostSnapshot;

/**
 * The interactivity of {@code core/navigation} with submenus, on both databases, with the values WordPress 7.1.3
 * writes for the same blocks, menus and pages (its php runs, directive processing off): which navigations are
 * interactive and queue the navigation's script module, the request's sticky "has submenus" flag, and the submenu
 * directives its forward walk writes over the navigation's markup.
 */
class NavigationInteractivityDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            NavigationInteractivityDbTest.class,
            NavigationExpected.class,
            SubmenuExpected.class,
            CoreRenders.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class);

    @Inject
    PostFixtures fixtures;

    @Inject
    BlockRendering rendering;

    @Inject
    LinkBuilder links;

    @Inject
    ThemeSupports theme;

    private final Map<String, PostSnapshot> named = new LinkedHashMap<>();

    @AfterEach
    void cleanUp() throws Exception {
        named.clear();
        fixtures.cleanUp();
    }

    @Test
    void submenuWalk() {
        // a hover navigation with a submenu holding a submenu: each item gets its directives (before its class),
        // each toggle and each submenu list theirs; the module is queued
        Rendered rendered = render(nav("", sub("P", link("c") + sub("I", link("l")))));
        assertThat(rendered.html()).isEqualTo(NESTED_HOVER);
        assertThat(rendered.scriptModules()).containsExactly(NAVIGATION_VIEW);
    }

    @Test
    void modesAndLegacyClick() {
        // click and always write no hover pair; without the icon only click is interactive; a legacy
        // openSubmenusOnClick that is set decides the mode as PHP reads it
        String sub = sub("P", link("c"));
        String markup = list(
                "click", nav(label("click") + ",\"submenuVisibility\":\"click\"", sub),
                "hover", nav(label("hover") + ",\"submenuVisibility\":\"hover\"", sub),
                "always", nav(label("always") + ",\"submenuVisibility\":\"always\"", sub),
                "always-noicon",
                        nav(
                                label("always-noicon") + ",\"submenuVisibility\":\"always\",\"showSubmenuIcon\":false",
                                sub),
                "click-noicon",
                        nav(label("click-noicon") + ",\"submenuVisibility\":\"click\",\"showSubmenuIcon\":false", sub),
                "legacy-true", nav(label("legacy-true") + ",\"openSubmenusOnClick\":true", sub),
                "legacy-false-always",
                        nav(
                                label("legacy-false-always")
                                        + ",\"openSubmenusOnClick\":false,\"submenuVisibility\":\"always\"",
                                sub),
                "legacy-null-click",
                        nav(
                                label("legacy-null-click")
                                        + ",\"openSubmenusOnClick\":null,\"submenuVisibility\":\"click\"",
                                sub),
                "legacy-one", nav(label("legacy-one") + ",\"openSubmenusOnClick\":1", sub),
                "legacy-zero-str",
                        nav(
                                label("legacy-zero-str")
                                        + ",\"openSubmenusOnClick\":\"0\",\"submenuVisibility\":\"click\"",
                                sub),
                "legacy-x", nav(label("legacy-x") + ",\"openSubmenusOnClick\":\"x\"", sub),
                "legacy-list",
                        nav(label("legacy-list") + ",\"openSubmenusOnClick\":[],\"submenuVisibility\":\"click\"", sub));
        Rendered rendered = render(markup);
        assertThat(rendered.html()).isEqualTo(MODES);
        assertThat(rendered.scriptModules()).containsExactly(NAVIGATION_VIEW);
    }

    @Test
    void iconAndVisibilityCasts() {
        // showSubmenuIcon and submenuVisibility values the attribute schema keeps or drops (to the defaults: the icon
        // on, hover): "0" and 0 turn the icon off, so a hover navigation is not interactive; a visibility that is
        // not one of the three names (as written, or a number) opens no submenu on click
        String sub = sub("P", link("c"));
        String markup = list(
                "icon-zero-str", nav(label("icon-zero-str") + ",\"showSubmenuIcon\":\"0\"", sub),
                "icon-one-str", nav(label("icon-one-str") + ",\"showSubmenuIcon\":\"1\"", sub),
                "icon-empty", nav(label("icon-empty") + ",\"showSubmenuIcon\":\"\"", sub),
                "icon-zero", nav(label("icon-zero") + ",\"showSubmenuIcon\":0", sub),
                "icon-null", nav(label("icon-null") + ",\"showSubmenuIcon\":null", sub),
                "icon-false-str", nav(label("icon-false-str") + ",\"showSubmenuIcon\":\"false\"", sub),
                "icon-list", nav(label("icon-list") + ",\"showSubmenuIcon\":[1]", sub),
                "vis-case", nav(label("vis-case") + ",\"submenuVisibility\":\"Click\",\"showSubmenuIcon\":false", sub),
                "vis-num", nav(label("vis-num") + ",\"submenuVisibility\":5,\"showSubmenuIcon\":false", sub),
                "vis-bogus", nav(label("vis-bogus") + ",\"submenuVisibility\":\"bogus\"", sub),
                "vis-null", nav(label("vis-null") + ",\"submenuVisibility\":null", sub));
        Rendered rendered = render(markup);
        assertThat(rendered.html()).isEqualTo(CASTS);
        assertThat(rendered.scriptModules()).containsExactly(NAVIGATION_VIEW);
    }

    @Test
    void responsiveDirectives() {
        // responsive navigations are interactive whatever their mode: the nav's directives, the container's, and the
        // submenu walk, with the hover pair for hover only; their modal ids follow one another
        String sub = sub("P", link("c"));
        String markup = list(
                "always", rnav(label("always") + ",\"submenuVisibility\":\"always\"", sub),
                "click", rnav(label("click") + ",\"submenuVisibility\":\"click\",\"hasIcon\":false", sub),
                "bogus", rnav(label("bogus") + ",\"submenuVisibility\":\"bogus\",\"hasIcon\":false", sub),
                "legacy-x", rnav(label("legacy-x") + ",\"openSubmenusOnClick\":\"x\",\"hasIcon\":false", sub),
                "legacy-empty",
                        rnav(
                                label("legacy-empty")
                                        + ",\"openSubmenusOnClick\":\"\",\"submenuVisibility\":\"click\",\"hasIcon\":false",
                                sub));
        Rendered rendered = render(markup);
        assertThat(rendered.html()).isEqualTo(RESPONSIVE_MODES);
        assertThat(rendered.scriptModules()).containsExactly(NAVIGATION_VIEW);
    }

    @Test
    void forwardCursor() {
        // a responsive hover navigation without submenu icons: the first item is decorated, then the cursor looks for
        // a toggle and runs to the end, so its list and the second item are left as they are
        Rendered noToggles = render(rnav("\"showSubmenuIcon\":false", sub("P1", link("c1")) + sub("P2", link("c2"))));
        assertThat(noToggles.html()).isEqualTo(CURSOR_WITHOUT_TOGGLES);
        assertThat(noToggles.scriptModules()).containsExactly(NAVIGATION_VIEW);
        // click: a submenu without children is no item, so its toggle is skipped on the way to the next item
        Rendered click = render(
                nav("\"submenuVisibility\":\"click\"", sub("P1", link("c1")) + sub("P2", "") + sub("P3", link("c3"))));
        assertThat(click.html()).isEqualTo(CURSOR_CLICK);
    }

    @Test
    void customMarkupIsWalkedToo() {
        // an item of custom HTML is walked as the submenu's are: attributes it already has are rewritten in place, new
        // ones go first; the class is matched as written
        String html = "<!-- wp:html --><ul><li class=\"x has-child\" tabindex=\"5\" data-wp-watch=\"mine\"><button"
                + " class=\"wp-block-navigation-submenu__toggle\" data-wp-on--click=\"mine\">t</button><ul"
                + " class=\"wp-block-navigation__submenu-container\">x</ul></li><li class=\"HAS-CHILD\">u</li></ul>"
                + "<!-- /wp:html -->";
        assertThat(render(nav("", sub("P", link("c")) + html)).html()).isEqualTo(CUSTOM_HTML);
        // without a submenu block the walk does not run, even in a responsive navigation
        String only = "<!-- wp:html --><ul><li class=\"has-child\">u</li></ul><!-- /wp:html -->";
        assertThat(render(rnav("\"hasIcon\":false", only)).html()).isEqualTo(CUSTOM_HTML_ONLY);
    }

    @Test
    void notInteractive() {
        // no submenus and not responsive; a hover submenu without the icon: nothing queued, nothing written
        Rendered none = render(nav("", link("a")));
        assertThat(none.html()).isEqualTo(NO_SUBMENUS);
        assertThat(none.scriptModules()).isEmpty();
        Rendered noIcon = render(nav("\"showSubmenuIcon\":false", sub("P", link("c"))));
        assertThat(noIcon.html()).isEqualTo(NO_ICON);
        assertThat(noIcon.scriptModules()).isEmpty();
        // click without the icon is interactive
        Rendered click = render(nav("\"showSubmenuIcon\":false,\"submenuVisibility\":\"click\"", sub("P", link("c"))));
        assertThat(click.html()).isEqualTo(CLICK_NO_ICON);
        assertThat(click.scriptModules()).containsExactly(NAVIGATION_VIEW);
    }

    @Test
    void stickyFlag() throws Exception {
        String sub = sub("P", link("c"));
        String second = nav(label("Second"), link("a"));
        // a navigation without submenus after one with them counts as having them: it is interactive
        Rendered sticky = render(nav("", sub) + second);
        assertThat(sticky.html()).isEqualTo(STICKY);
        assertThat(sticky.scriptModules()).containsExactly(NAVIGATION_VIEW);
        // even after one that was not interactive itself (no icon)
        Rendered afterNoIcon = render(nav("\"showSubmenuIcon\":false", sub) + second);
        assertThat(afterNoIcon.html()).isEqualTo(STICKY_AFTER_NO_ICON);
        assertThat(afterNoIcon.scriptModules()).containsExactly(NAVIGATION_VIEW);
        // the flag is set by a navigation, never before it: one without submenus first, then one without the icon
        Rendered notYet = render(nav(label("First"), link("a")) + nav("\"showSubmenuIcon\":false", sub));
        assertThat(notYet.html()).isEqualTo(NOT_YET_STICKY);
        assertThat(notYet.scriptModules()).isEmpty();
        // a later navigation without the icon is still not interactive
        Rendered thenNoIcon = render(nav("", sub) + nav(label("Second") + ",\"showSubmenuIcon\":false", link("a")));
        assertThat(thenNoIcon.html()).isEqualTo(STICKY_THEN_NO_ICON);
        assertThat(thenNoIcon.scriptModules()).containsExactly(NAVIGATION_VIEW);
        // a submenu without children is a submenu
        Rendered childless =
                render(nav("\"showSubmenuIcon\":false,\"submenuVisibility\":\"click\"", sub("P", "")) + second);
        assertThat(childless.html()).isEqualTo(CHILDLESS_SUBMENU);
        assertThat(childless.scriptModules()).containsExactly(NAVIGATION_VIEW);
        // with the flag set, a navigation whose submenu comes from a synced pattern is walked
        named.put("wpb", fixtures.syncedPattern(sub("Q", link("d")), "publish", ""));
        Rendered synced = render(nav(label("First"), sub) + nav(label("Second"), block("wpb")));
        assertThat(synced.html()).isEqualTo(STICKY_SYNCED_SUBMENU);
        assertThat(synced.scriptModules()).containsExactly(NAVIGATION_VIEW);
    }

    @Test
    void onlyTopLevelSubmenusCount() throws Exception {
        // a submenu inside a group or a synced pattern is not one of the navigation's own: no flag, no walk
        Rendered grouped = render(nav(
                "",
                "<!-- wp:group --><div class=\"wp-block-group\">" + sub("P", link("c")) + "</div><!-- /wp:group -->"));
        assertThat(grouped.html()).isEqualTo(GROUPED_SUBMENU);
        assertThat(grouped.scriptModules()).isEmpty();
        named.put("wpb", fixtures.syncedPattern(sub("P", link("c")), "publish", ""));
        Rendered synced = render(nav("", block("wpb")));
        assertThat(synced.html()).isEqualTo(SYNCED_SUBMENU);
        assertThat(synced.scriptModules()).isEmpty();
    }

    @Test
    void pageListSubmenus() throws Exception {
        // a page list counts as submenus while a published page sits under a published parent
        pages("publish", "publish");
        Rendered hover = render(nav("", "<!-- wp:page-list /-->"));
        assertThat(hover.html()).isEqualTo(expected(PAGES_HOVER));
        assertThat(hover.scriptModules()).containsExactly(NAVIGATION_VIEW);
        Rendered click = render(nav(
                "\"submenuVisibility\":\"click\",\"overlayBackgroundColor\":\"contrast\"", "<!-- wp:page-list /-->"));
        assertThat(click.html()).isEqualTo(expected(PAGES_CLICK));
        assertThat(click.scriptModules()).containsExactly(NAVIGATION_VIEW);
        // a page list naming a leaf writes nothing, yet the site's child page counts
        Rendered leaf = render(nav(label("N"), "<!-- wp:page-list {\"parentPageID\":" + id("about") + "} /-->")
                + nav(label("Second"), link("a")));
        assertThat(leaf.html()).isEqualTo(expected(PAGES_LEAF_PARENT));
        assertThat(leaf.scriptModules()).containsExactly(NAVIGATION_VIEW);
    }

    @Test
    void pagesOutsideTheTreeDoNotCount() throws Exception {
        // a draft child; a published child of a private parent; a published child of a draft parent: no submenus
        pages("draft", "publish");
        Rendered flat = render(nav("", "<!-- wp:page-list /-->"));
        assertThat(flat.html()).isEqualTo(expected(PAGES_FLAT));
        assertThat(flat.scriptModules()).isEmpty();
        fixtures.cleanUp();
        named.clear();
        pages("publish", "private");
        Rendered privateParent = render(nav("", "<!-- wp:page-list /-->"));
        assertThat(privateParent.html()).isEqualTo(expected(PAGES_PRIVATE_PARENT));
        assertThat(privateParent.scriptModules()).isEmpty();
        fixtures.cleanUp();
        named.clear();
        pages("publish", "draft");
        Rendered draftParent = render(nav("", "<!-- wp:page-list /-->"));
        assertThat(draftParent.html()).isEqualTo(expected(PAGES_DRAFT_PARENT));
        assertThat(draftParent.scriptModules()).isEmpty();
    }

    @Test
    void fallbackPageList() throws Exception {
        // the fallback's page list with a child page: the walk decorates its item; responsive too
        pages("publish", "publish");
        Rendered plain = render(nav("", null));
        assertThat(plain.html()).isEqualTo(expected(FALLBACK_PAGES));
        assertThat(plain.scriptModules()).containsExactly(NAVIGATION_VIEW);
        Rendered responsive = render(rnav("", null));
        assertThat(responsive.html()).isEqualTo(expected(FALLBACK_PAGES_RESPONSIVE));
        assertThat(responsive.scriptModules()).containsExactly(NAVIGATION_VIEW);
    }

    @Test
    void flagOrder() throws Exception {
        String inner = nav(label("Inner") + ",\"submenuVisibility\":\"click\"", sub("P", link("c")));
        fixtures.templatePart(theme.stylesheet(), "np", "uncategorized", inner, "publish");
        String part = "<!-- wp:template-part {\"slug\":\"np\"} /-->";
        // a menu's blocks: the flag is read before they render, so a navigation in a part among them sets it too late
        // for the outer walk
        named.put(
                "menu",
                fixtures.navigation("Outer", link("a") + part, "publish", Instant.parse("2026-01-01T00:00:00Z")));
        Rendered menu = render(nav("\"ref\":" + id("menu"), null) + nav(label("Third"), link("b")));
        assertThat(menu.html()).isEqualTo(PART_IN_MENU);
        assertThat(menu.scriptModules()).containsExactly(NAVIGATION_VIEW);
        // the block's own blocks: WordPress has rendered them once before it reads the flag, so the navigation in the
        // part has set it and the outer walk adds the hover pair to that navigation's item (WordPress names that
        // navigation "Inner 2": its discarded render counted the name once, which QuarkWord does not)
        Rendered own = render(nav(label("Outer"), link("a") + part));
        assertThat(own.html()).isEqualTo(PART_IN_OWN_BLOCKS.replace("aria-label=\"Inner 2\"", "aria-label=\"Inner\""));
        assertThat(own.scriptModules()).containsExactly(NAVIGATION_VIEW);
        Rendered ownThen = render(nav(label("Outer"), link("a") + part) + nav(label("Third"), link("b")));
        assertThat(ownThen.html())
                .isEqualTo(PART_IN_OWN_BLOCKS_THEN_PLAIN.replace("aria-label=\"Inner 2\"", "aria-label=\"Inner\""));
    }

    @Test
    void theKeptRenderSeesTheFlagOfItsNavigationsOwnSubmenus() throws Exception {
        // a hover navigation without the icon (not interactive itself) holding its own submenu and a template part
        // whose navigation has a has-child item of custom HTML: WordPress reads the outer's submenus between its two
        // renders of its blocks, so the inner navigation's kept render is interactive and walks its item (WordPress
        // names it "Inner 2": its discarded render counted the name once, which QuarkWord does not)
        fixtures.templatePart(
                theme.stylesheet(),
                "kp",
                "uncategorized",
                nav(label("Inner"), link("i") + "<!-- wp:html --><li class=\"has-child\">h</li><!-- /wp:html -->"),
                "publish");
        Rendered rendered = render(nav(
                label("Outer") + ",\"showSubmenuIcon\":false",
                sub("P", link("c")) + "<!-- wp:template-part {\"slug\":\"kp\"} /-->"));
        assertThat(rendered.html())
                .isEqualTo(KEPT_RENDER_SEES_THE_FLAG.replace("aria-label=\"Inner 2\"", "aria-label=\"Inner\""));
        assertThat(rendered.scriptModules()).containsExactly(NAVIGATION_VIEW);
    }

    @Test
    void overlayNavigationSetsTheFlagAfterItsNavigation() throws Exception {
        fixtures.templatePart(
                theme.stylesheet(), "ov", "navigation-overlay", nav(label("In"), sub("P", link("c"))), "publish");
        Rendered rendered = render(
                rnav(label("R") + ",\"hasIcon\":false,\"overlay\":\"ov\"", link("a")) + nav(label("After"), link("b")));
        assertThat(rendered.html()).isEqualTo(OVERLAY_SUBMENU);
        assertThat(rendered.scriptModules()).containsExactly(NAVIGATION_VIEW);
    }

    @Test
    void otherTypeRefSetsTheFlag() throws Exception {
        // a ref naming a published page writes nothing (WordPress writes the page's blocks), but its submenu sets the
        // flag as in WordPress, so the next navigation is interactive
        named.put("pg", fixtures.create(PostFixtures.page("Pg", sub("P", link("c")))));
        Rendered withSubmenu = render(nav("\"ref\":" + id("pg"), null) + nav(label("After"), link("b")));
        assertThat(withSubmenu.html()).isEqualTo(AFTER);
        assertThat(withSubmenu.scriptModules()).containsExactly(NAVIGATION_VIEW);
        fixtures.cleanUp();
        named.clear();
        named.put("pg", fixtures.create(PostFixtures.page("Pg", link("c"))));
        Rendered withLink = render(nav("\"ref\":" + id("pg"), null) + nav(label("After"), link("b")));
        // WordPress writes the page's link in a navigation of its own first
        assertThat(withLink.html()).isEqualTo(AFTER);
        assertThat(withLink.scriptModules()).isEmpty();
    }

    @Test
    void guardedNavigationSetsNoFlag() throws Exception {
        String after = nav(label("After"), link("b"));
        // the nesting guard stops a navigation before it reads its submenus
        Rendered outer = render(nav("", sub("Q", link("q")) + nav("", link("c"))) + after);
        assertThat(outer.html()).isEqualTo(AFTER);
        assertThat(outer.scriptModules()).isEmpty();
        // a menu naming itself
        PostSnapshot self = fixtures.navigation("M", "", "publish", Instant.parse("2026-01-01T00:00:00Z"));
        fixtures.update(self, sub("P", link("c")) + nav("\"ref\":" + self.id().value(), null));
        Rendered ring = render(nav("\"ref\":" + self.id().value(), null) + after);
        assertThat(ring.html()).isEqualTo(AFTER);
        assertThat(ring.scriptModules()).isEmpty();
        // WordPress's discarded render of the guarded navigation's own blocks renders the navigation inside it, whose
        // submenu sets the flag, so WordPress queues the module for the next navigation; QuarkWord renders those
        // blocks once, after the guard, so nothing sets it
        Rendered inner = render(nav("", link("q") + nav("", sub("P", link("c")))) + after);
        assertThat(inner.html()).isEqualTo(AFTER);
        assertThat(inner.scriptModules()).isEmpty();
    }

    @Test
    void moduleOrder() throws Exception {
        // a menu's navigation queues its module before its blocks render; the block's own blocks render first
        String accordion =
                "<!-- wp:accordion --><div role=\"group\" class=\"wp-block-accordion\"><!-- wp:accordion-item"
                        + " --><div class=\"wp-block-accordion-item\"><!-- wp:accordion-heading --><h3"
                        + " class=\"wp-block-accordion-heading\"><button class=\"wp-block-accordion-heading__toggle\"><span"
                        + " class=\"wp-block-accordion-heading__toggle-title\">T</span><span"
                        + " class=\"wp-block-accordion-heading__toggle-icon\" aria-hidden=\"true\">+</span></button></h3><!--"
                        + " /wp:accordion-heading --><!-- wp:accordion-panel --><div role=\"region\""
                        + " class=\"wp-block-accordion-panel\"><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --></div><!--"
                        + " /wp:accordion-panel --></div><!-- /wp:accordion-item --></div><!-- /wp:accordion -->";
        named.put("menu", fixtures.navigation("M", accordion, "publish", Instant.parse("2026-01-01T00:00:00Z")));
        assertThat(render(rnav("\"ref\":" + id("menu") + ",\"hasIcon\":false", null))
                        .scriptModules())
                .containsExactly(NAVIGATION_VIEW, "@wordpress/block-library/accordion/view");
        assertThat(render(rnav("\"hasIcon\":false", accordion)).scriptModules())
                .containsExactly("@wordpress/block-library/accordion/view", NAVIGATION_VIEW);
    }

    @Test
    void sharedUniqueIds() {
        // the walk takes no id: two responsive navigations with submenus take modal-1 and modal-2
        String html = render(
                        rnav("\"hasIcon\":false", sub("P", link("c"))) + rnav("\"hasIcon\":false", sub("Q", link("d"))))
                .html();
        assertThat(html)
                .contains("id=\"modal-1\"", "id=\"modal-1-content\"", "id=\"modal-2\"", "id=\"modal-2-content\"");
        assertThat(html).doesNotContain("modal-3");
    }

    // ---- fixtures

    /** About and Contact at the top, Team under Contact, with the statuses given. */
    private void pages(String childStatus, String parentStatus) throws Exception {
        named.put("about", fixtures.create(PostFixtures.page("About", 0, 0, "publish")));
        named.put("contact", fixtures.create(PostFixtures.page("Contact", 0, 1, parentStatus)));
        named.put("team", fixtures.create(PostFixtures.page("Team", id("contact"), 0, childStatus)));
    }

    private long id(String name) {
        return named.get(name).id().value();
    }

    // ---- markup

    /** A navigation, {@code overlayMenu: never}, with {@code more} attributes and {@code inner} blocks (none: null). */
    private static String nav(String more, String inner) {
        return navigation("\"overlayMenu\":\"never\"" + (more.isEmpty() ? "" : "," + more), inner);
    }

    /** A navigation with {@code attributes} (responsive unless they say otherwise) and {@code inner} blocks. */
    private static String rnav(String attributes, String inner) {
        return navigation(attributes, inner);
    }

    private static String navigation(String attributes, String inner) {
        String json = attributes.isEmpty() ? "" : " {" + attributes + "}";
        return inner == null
                ? "<!-- wp:navigation" + json + " /-->"
                : "<!-- wp:navigation" + json + " -->" + inner + "<!-- /wp:navigation -->";
    }

    private static String label(String label) {
        return "\"ariaLabel\":\"" + label + "\"";
    }

    private static String sub(String label, String inner) {
        return "<!-- wp:navigation-submenu {\"label\":\"" + label + "\",\"url\":\"https://example.com/" + label
                + "\"} -->" + inner + "<!-- /wp:navigation-submenu -->";
    }

    private static String link(String label) {
        return "<!-- wp:navigation-link {\"label\":\"" + label + "\",\"url\":\"https://example.com/" + label
                + "\"} /-->";
    }

    private String block(String name) {
        return "<!-- wp:block {\"ref\":" + id(name) + "} /-->";
    }

    /** {@code [key]markup} for each key and markup in turn, then {@code [end]}. */
    private static String list(String... keysAndMarkup) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < keysAndMarkup.length; i += 2) {
            out.append('[').append(keysAndMarkup[i]).append(']').append(keysAndMarkup[i + 1]);
        }
        return out.append("[end]").toString();
    }

    /** {@code expected} with the home address and each named post's id in place of their placeholders. */
    private String expected(String expected) {
        String out = expected.replace(
                "{home}", CoreRenders.inRequest(scope -> links.home()).html());
        for (Map.Entry<String, PostSnapshot> post : named.entrySet()) {
            out = out.replace(
                    "{" + post.getKey() + "}",
                    Long.toString(post.getValue().id().value()));
        }
        return out;
    }

    /** WordPress's {@code do_blocks(markup)} for a visitor, with no post. */
    private Rendered render(String markup) {
        return CoreRenders.doBlocks(rendering, markup, Optional.empty());
    }
}
