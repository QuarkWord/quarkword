package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.coreblocks.deployment.NavigationExpected.CLOSE;
import static org.quarkword.coreblocks.deployment.NavigationExpected.CLOSE_TEXT;
import static org.quarkword.coreblocks.deployment.NavigationExpected.HANDLE;
import static org.quarkword.coreblocks.deployment.NavigationExpected.MENU;
import static org.quarkword.coreblocks.deployment.NavigationExpected.OPEN;
import static org.quarkword.coreblocks.deployment.NavigationExpected.OPEN_ALWAYS;
import static org.quarkword.coreblocks.deployment.NavigationExpected.OPEN_TEXT;
import static org.quarkword.coreblocks.deployment.NavigationExpected.OVERLAY_CLOSE;
import static org.quarkword.coreblocks.deployment.NavigationExpected.RESPONSIVE_CLASS;
import static org.quarkword.coreblocks.deployment.NavigationExpected.container;
import static org.quarkword.coreblocks.deployment.NavigationExpected.div;
import static org.quarkword.coreblocks.deployment.NavigationExpected.item;
import static org.quarkword.coreblocks.deployment.NavigationExpected.named;
import static org.quarkword.coreblocks.deployment.NavigationExpected.ul;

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
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.persistence.Options;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.QuarkWordPrincipal;
import org.quarkword.security.SystemIdentity;
import org.quarkword.security.UserProfile;

/**
 * The markup {@code core/navigation} writes around its blocks, on both databases, with the values WordPress 7.1.3
 * writes for the same attributes, menus and pages (its php runs): the classes and styles of the {@code <nav>} and its
 * lists, the names and their per-request count, the grouping of the blocks into lists, the responsive container and
 * the overlay template part. Directives are compared as written (WordPress's directive processing off). Expected
 * values write the home address as {@code {home}} and each page's id as {@code {<name>}}.
 */
class NavigationMarkupDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            NavigationMarkupDbTest.class,
            NavigationExpected.class,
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
    ThemeSupports theme;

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
    void colourAndLayoutClasses() {
        // each navigation is labelled by its key and holds one link; the nav and its list carry the colours, the font
        // size, the layout and decoration classes and the inline styles, as WordPress writes them
        Row[] rows = {
            row(
                    "tc",
                    "\"textColor\":\"accent-1\"",
                    "class=\"has-text-color has-accent-1-color wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\"",
                    "class=\"wp-block-navigation__container has-text-color has-accent-1-color wp-block-navigation\""),
            row(
                    "ctc",
                    "\"customTextColor\":\"#f00\"",
                    "style=\"color: #f00\" class=\"has-text-color wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\"",
                    "style=\"color: #f00\" class=\"wp-block-navigation__container has-text-color wp-block-navigation\""),
            row(
                    "tc-ctc",
                    "\"textColor\":\"accent-1\",\"customTextColor\":\"#f00\"",
                    "class=\"has-text-color has-accent-1-color wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\"",
                    "class=\"wp-block-navigation__container has-text-color has-accent-1-color wp-block-navigation\""),
            row(
                    "bg-cbg",
                    "\"backgroundColor\":\"base\",\"customBackgroundColor\":\"#123456\"",
                    "class=\"has-background has-base-background-color wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\"",
                    "class=\"wp-block-navigation__container has-background has-base-background-color wp-block-navigation\""),
            row(
                    "ctc-cbg",
                    "\"customTextColor\":\"#f00\",\"customBackgroundColor\":\"#123456\"",
                    "style=\"color: #f00;background-color: #123456\" class=\"has-text-color has-background wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\"",
                    "style=\"color: #f00;background-color: #123456\" class=\"wp-block-navigation__container has-text-color has-background wp-block-navigation\""),
            row(
                    "tc-empty",
                    "\"textColor\":\"\",\"customTextColor\":\"#f00\"",
                    "class=\"has-text-color has--color wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\"",
                    "class=\"wp-block-navigation__container has-text-color has--color wp-block-navigation\""),
            row(
                    "tc-null",
                    "\"textColor\":null,\"customTextColor\":\"#f00\"",
                    "style=\"color: #f00\" class=\"has-text-color wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\"",
                    "style=\"color: #f00\" class=\"wp-block-navigation__container has-text-color wp-block-navigation\""),
            row(
                    "ctc-empty",
                    "\"customTextColor\":\"\"",
                    "style=\"color:\" class=\"has-text-color wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\"",
                    "style=\"color:\" class=\"wp-block-navigation__container has-text-color wp-block-navigation\""),
            row(
                    "tc-odd",
                    "\"textColor\":\"a_b<\\\"x>\"",
                    "class=\"has-text-color has-a_b&lt;&quot;x&gt;-color wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\"",
                    "class=\"wp-block-navigation__container has-text-color has-a_b&lt;&quot;x&gt;-color wp-block-navigation\""),
            row(
                    "rgb",
                    "\"rgbTextColor\":\"#abc\",\"rgbBackgroundColor\":\"#def\"",
                    "style=\"color: #abc;background-color: #def\" class=\"has-text-color has-background wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\"",
                    "style=\"color: #abc;background-color: #def\" class=\"wp-block-navigation__container has-text-color has-background wp-block-navigation\""),
            row(
                    "rgb-named",
                    "\"rgbTextColor\":\"#abc\",\"textColor\":\"accent-1\",\"rgbBackgroundColor\":\"#def\",\"customBackgroundColor\":\"#123\"",
                    "style=\"background-color: #def\" class=\"has-text-color has-accent-1-color has-background wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\"",
                    "style=\"background-color: #def\" class=\"wp-block-navigation__container has-text-color has-accent-1-color has-background wp-block-navigation\""),
            row(
                    "style",
                    "\"style\":{\"color\":{\"text\":\"#0f0\",\"background\":\"#00f\"}}",
                    "class=\"wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\"",
                    "class=\"wp-block-navigation__container wp-block-navigation\""),
            row(
                    "num",
                    "\"customTextColor\":5,\"customBackgroundColor\":1.5",
                    "class=\"wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\"",
                    "class=\"wp-block-navigation__container wp-block-navigation\""),
            row(
                    "quote",
                    "\"customTextColor\":\"red\\\" onclick=\\\"x\"",
                    "style=\"\" class=\"has-text-color wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\"",
                    "style=\"\" class=\"wp-block-navigation__container has-text-color wp-block-navigation\""),
            row(
                    "fs",
                    "\"fontSize\":\"small\"",
                    "class=\"has-small-font-size wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\"",
                    "class=\"wp-block-navigation__container has-small-font-size wp-block-navigation\""),
            row(
                    "both",
                    "\"fontSize\":\"small\",\"customFontSize\":12",
                    "class=\"has-small-font-size wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\"",
                    "class=\"wp-block-navigation__container has-small-font-size wp-block-navigation\""),
            row(
                    "cfs-float",
                    "\"customFontSize\":12.5",
                    "style=\"font-size: 12.5px\" class=\"wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\"",
                    "style=\"font-size: 12.5px\" class=\"wp-block-navigation__container wp-block-navigation\""),
            row(
                    "cfs-unit",
                    "\"customFontSize\":\"12px\"",
                    "style=\"font-size: 12pxpx\" class=\"wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\"",
                    "style=\"font-size: 12pxpx\" class=\"wp-block-navigation__container wp-block-navigation\""),
            row(
                    "cfs-zero",
                    "\"customFontSize\":0",
                    "style=\"font-size: 0px\" class=\"wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\"",
                    "style=\"font-size: 0px\" class=\"wp-block-navigation__container wp-block-navigation\""),
            row(
                    "fs-empty",
                    "\"fontSize\":\"\",\"customFontSize\":14",
                    "class=\"has--font-size wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\"",
                    "class=\"wp-block-navigation__container has--font-size wp-block-navigation\""),
            row(
                    "fs-case",
                    "\"fontSize\":\"X Large\"",
                    "class=\"has-X Large-font-size wp-block-navigation has-x-large-font-size is-layout-flex wp-block-navigation-is-layout-flex\"",
                    "class=\"wp-block-navigation__container has-X Large-font-size wp-block-navigation has-x-large-font-size\""),
            row(
                    "colour-font",
                    "\"customTextColor\":\"#f00\",\"customBackgroundColor\":\"#123456\",\"customFontSize\":12",
                    "style=\"color: #f00;background-color: #123456;font-size: 12px\" class=\"has-text-color has-background wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\"",
                    "style=\"color: #f00;background-color: #123456;font-size: 12px\" class=\"wp-block-navigation__container has-text-color has-background wp-block-navigation\""),
            row(
                    "cfs-true",
                    "\"customFontSize\":true",
                    "style=\"font-size: 1px\" class=\"wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\"",
                    "style=\"font-size: 1px\" class=\"wp-block-navigation__container wp-block-navigation\""),
            row(
                    "cfs-null",
                    "\"customFontSize\":null",
                    "style=\"font-size: px\" class=\"wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\"",
                    "style=\"font-size: px\" class=\"wp-block-navigation__container wp-block-navigation\""),
            row(
                    "cfs-big",
                    "\"customFontSize\":1.0e+20",
                    "style=\"font-size: 1.0E+20px\" class=\"wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\"",
                    "style=\"font-size: 1.0E+20px\" class=\"wp-block-navigation__container wp-block-navigation\""),
            row(
                    "between",
                    "\"layout\":{\"type\":\"flex\",\"justifyContent\":\"space-between\"}",
                    "class=\"items-justified-space-between wp-block-navigation is-content-justification-space-between is-layout-flex wp-container-core-navigation-is-layout-cfe5ce44 wp-block-navigation-is-layout-flex\"",
                    "class=\"wp-block-navigation__container items-justified-space-between wp-block-navigation\""),
            row(
                    "stretch",
                    "\"layout\":{\"type\":\"flex\",\"justifyContent\":\"stretch\"}",
                    "class=\"wp-block-navigation is-content-justification-stretch is-layout-flex wp-block-navigation-is-layout-flex\"",
                    "class=\"wp-block-navigation__container wp-block-navigation\""),
            row(
                    "horizontal",
                    "\"layout\":{\"type\":\"flex\",\"orientation\":\"horizontal\"}",
                    "class=\"wp-block-navigation is-horizontal is-layout-flex wp-block-navigation-is-layout-flex\"",
                    "class=\"wp-block-navigation__container wp-block-navigation\""),
            row(
                    "all",
                    "\"layout\":{\"type\":\"flex\",\"justifyContent\":\"center\",\"orientation\":\"vertical\",\"flexWrap\":\"nowrap\"}",
                    "class=\"items-justified-center is-vertical no-wrap wp-block-navigation is-content-justification-center is-nowrap is-layout-flex wp-container-core-navigation-is-layout-db8284a4 wp-block-navigation-is-layout-flex\"",
                    "class=\"wp-block-navigation__container items-justified-center is-vertical no-wrap wp-block-navigation\""),
            row(
                    "just-num",
                    "\"layout\":{\"type\":\"flex\",\"justifyContent\":5}",
                    "class=\"wp-block-navigation is-content-justification-5 is-layout-flex wp-block-navigation-is-layout-flex\"",
                    "class=\"wp-block-navigation__container wp-block-navigation\""),
            row(
                    "wrap-true",
                    "\"layout\":{\"type\":\"flex\",\"flexWrap\":true}",
                    "class=\"wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\"",
                    "class=\"wp-block-navigation__container wp-block-navigation\""),
            row(
                    "dec-odd",
                    "\"style\":{\"typography\":{\"textDecoration\":\"a b\\\"c\"}}",
                    "class=\"has-text-decoration-a b&quot;c wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\"",
                    "class=\"wp-block-navigation__container has-text-decoration-a b&quot;c wp-block-navigation\""),
            row(
                    "dec-zero",
                    "\"style\":{\"typography\":{\"textDecoration\":\"0\"}}",
                    "class=\"wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\"",
                    "class=\"wp-block-navigation__container wp-block-navigation\""),
            row(
                    "dec-true",
                    "\"style\":{\"typography\":{\"textDecoration\":true}}",
                    "class=\"has-text-decoration-1 wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\"",
                    "class=\"wp-block-navigation__container has-text-decoration-1 wp-block-navigation\""),
            row(
                    "transform",
                    "\"style\":{\"typography\":{\"textTransform\":\"uppercase\",\"textDecoration\":\"underline\"}}",
                    "style=\"text-transform:uppercase\" class=\"has-text-decoration-underline wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\"",
                    "style=\"text-transform:uppercase\" class=\"wp-block-navigation__container has-text-decoration-underline wp-block-navigation\""),
            row(
                    "styles",
                    "\"styles\":\"margin:0;\",\"customTextColor\":\"#f00\"",
                    "style=\"margin:0;color: #f00\" class=\"has-text-color wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\"",
                    "style=\"margin:0;color: #f00\" class=\"wp-block-navigation__container has-text-color wp-block-navigation\""),
        };
        StringBuilder markup = new StringBuilder();
        StringBuilder expected = new StringBuilder();
        for (Row row : rows) {
            markup.append('[').append(row.key()).append(']').append(row.markup());
            expected.append('[').append(row.key()).append(']').append(row.expected());
        }
        assertThat(render(Optional.empty(), markup.append("[end]").toString()))
                .isEqualTo(expected.append("[end]").toString());
    }

    @Test
    void names() throws Exception {
        // the ref's title, counted per name with the empty name included; ariaLabel wins unless PHP calls it empty;
        // a missing ref's empty navigation and a page ref's title count (QuarkWord writes nothing for the page,
        // core-blocks D70); a draft or private ref, the legacy menu id and the fallback name nothing; a navigation
        // stopped by its guard counts nothing; the name reads ref, not navigationMenuId
        pages();
        named.put("primary", menu("Primary", link("a"), "publish", "2024-01-01"));
        named.put("html", menu("A <b>\"q\"</b> & 's'", link("h"), "publish", "2024-01-01"));
        named.put("blank", menu("", link("b"), "publish", "2024-01-01"));
        named.put("draftnav", menu("Drafted", link("d"), "draft", "2024-01-01"));
        named.put("privnav", menu("Privy", link("p"), "private", "2024-01-01"));
        named.put("page", fixtures.create(PostFixtures.page("A page", paragraph("page body"))));
        PostSnapshot self = menu("Selfish", "", "publish", "2024-01-01");
        named.put("self", fixtures.update(self, nav("\"ref\":" + self.id().value())));
        named.put("fb", menu("Fallback title", link("fb"), "publish", "2026-01-01"));
        String markup = "[p1]" + nav(ref("primary")) + "[p2]" + nav(ref("primary")) + "[p-label]"
                + nav(ref("primary") + ",\"ariaLabel\":\"Footer\"") + "[p3]" + nav(ref("primary"))
                + "[label-primary]" + nav("\"ariaLabel\":\"Primary\"", link("x")) + "[label-primary-2]"
                + nav("\"ariaLabel\":\"Primary 2\"", link("x")) + "[html]" + nav(ref("html")) + "[blank]"
                + nav(ref("blank")) + "[unnamed]" + nav("", link("u")) + "[missing]" + nav("\"ref\":999999")
                + "[page]" + nav(ref("page")) + "[page2]" + nav("\"ariaLabel\":\"A page\"", link("x")) + "[draft]"
                + nav(ref("draftnav")) + "[private]" + nav(ref("privnav")) + "[menuid]"
                + nav("\"navigationMenuId\":" + id("primary")) + "[ref-over-menuid]"
                + nav(ref("html") + ",\"navigationMenuId\":" + id("primary")) + "[self]" + nav(ref("self"))
                + "[after-self]" + nav("\"ariaLabel\":\"Selfish\"", link("x")) + "[fallback]" + nav("")
                + "[empty-label]" + nav("\"ariaLabel\":\"\"," + ref("primary")) + "[zero-label]"
                + nav("\"ariaLabel\":\"0\"," + ref("primary")) + "[end]";
        String expected = "[p1]" + named("Primary", null, item("a")) + "[p2]" + named("Primary 2", null, item("a"))
                + "[p-label]" + named("Footer", "Footer", item("a")) + "[p3]" + named("Primary 3", null, item("a"))
                + "[label-primary]" + named("Primary 4", "Primary", item("x")) + "[label-primary-2]"
                + named("Primary 2", "Primary 2", item("x")) + "[html]"
                + named("A &lt;b&gt;&quot;q&quot;&lt;/b&gt; &amp; &#039;s&#039;", null, item("h")) + "[blank]"
                + named(null, null, item("b")) + "[unnamed]" + named(" 2", null, item("u")) + "[missing]"
                + "<nav class=\"wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\""
                + " aria-label=\" 3\"></nav>" + "[page]" + "[page2]" + named("A page 2", "A page", item("x"))
                + "[draft]" + named(" 4", null, item("fb")) + "[private]" + named(" 5", null, item("fb"))
                + "[menuid]" + named(" 6", null, item("a")) + "[ref-over-menuid]"
                + named("A &lt;b&gt;&quot;q&quot;&lt;/b&gt; &amp; &#039;s&#039; 2", null, item("a")) + "[self]"
                + "[after-self]" + named("Selfish", "Selfish", item("x")) + "[fallback]"
                + named(" 7", null, item("fb")) + "[empty-label]" + named("Primary 5", null, item("a"))
                + "[zero-label]" + named("Primary 6", "0", item("a")) + "[end]";
        assertThat(render(Optional.empty(), markup)).isEqualTo(expected);
    }

    @Test
    void namesOfTheViewedPost() throws Exception {
        // on a post: a ref of 0 names it (QuarkWord writes nothing, D70, and counts its title); a null legacy menu id
        // names it for the blocks while the name reads no ref; a legacy menu id of 0 next to a missing ref names it
        // too, with the missing ref's empty name
        PostSnapshot hello = fixtures.create(PostFixtures.post("Hello world!", "Welcome"));
        String markup = "[zero]" + nav("\"ref\":0") + "[menuid-null]" + nav("\"navigationMenuId\":null")
                + "[menuid-zero-ref]" + nav("\"navigationMenuId\":0,\"ref\":999999") + "[unnamed]"
                + nav("", link("u")) + "[hello]" + nav("\"ariaLabel\":\"Hello world!\"", link("x")) + "[end]";
        assertThat(render(Optional.of(hello), markup))
                .isEqualTo("[zero][menuid-null][menuid-zero-ref][unnamed]" + named(" 3", null, item("u")) + "[hello]"
                        + named("Hello world! 2", "Hello world!", item("x")) + "[end]");
    }

    @Test
    void nameReadsAPublishedRefOnly() throws Exception {
        // with a legacy menu id taking ref's place for the blocks, the name still reads ref, and a draft ref names
        // nothing, even for an administrator who may read it: the menu id's menu is written unnamed, and the next
        // unnamed navigation is " 2"
        named.put("primary", menu("Primary", link("a"), "publish", "2024-01-01"));
        named.put("draftnav", menu("Drafted", link("d"), "draft", "2024-01-01"));
        String markup = "[draft-over-menuid]" + nav(ref("draftnav") + ",\"navigationMenuId\":" + id("primary"))
                + "[after]" + nav("", link("u")) + "[end]";
        UserProfile admin = fixtures.user("Markup Admin", Optional.empty());
        fixtures.member(PostFixtures.MAIN, admin.id(), "administrator");
        String html = CoreRenders.inRequest(scope -> {
                    Arc.container()
                            .instance(CurrentIdentityAssociation.class)
                            .get()
                            .setIdentity(QuarkusSecurityIdentity.builder()
                                    .setPrincipal(new QuarkusPrincipal(
                                            "user-" + admin.id().value()))
                                    .addAttribute(
                                            QuarkWordPrincipal.ATTRIBUTE,
                                            new QuarkWordPrincipal(
                                                    admin.id(),
                                                    "user-" + admin.id().value()))
                                    .build());
                    StringBuilder out = new StringBuilder();
                    for (Block block : WpBlocks.parse(markup)) {
                        out.append(rendering.render(block, OptionalLong.empty()));
                    }
                    return out.toString();
                })
                .html();
        assertThat(html)
                .isEqualTo("[draft-over-menuid]" + named(null, null, item("a")) + "[after]"
                        + named(" 2", null, item("u")) + "[end]");
    }

    @Test
    void guardedOtherTypeNavigationCountsNothing() throws Exception {
        // a ref naming a page whose blocks hold a navigation: WordPress's nesting guard writes nothing before the
        // name is counted or the modal id taken, so a navigation named by the page's title next is the first use
        named.put("other", fixtures.create(PostFixtures.page("Other", paragraph("x") + nav("", link("in")))));
        String markup = "[d70]" + responsiveNav(ref("other"), null) + "[after]"
                + responsiveNav("\"ariaLabel\":\"Other\"", link("a")) + "[end]";
        assertThat(render(Optional.empty(), markup)).isEqualTo("[d70][after]" + labelled("Other", "", 1) + "[end]");
    }

    @Test
    void anOverlayPHPCallsEmptyNamesNoPart() throws Exception {
        // overlay "0" names no part, as PHP calls it empty; theme//0 names the part whose slug is 0
        part(theme.stylesheet(), "0", paragraph("zero part"));
        String markup = "[zero]" + labelledNav("zero", "\"overlay\":\"0\"") + "[themed]"
                + labelledNav("themed", "\"overlay\":\"" + theme.stylesheet() + "//0\"") + "[end]";
        assertThat(render(Optional.empty(), markup))
                .isEqualTo("[zero]" + labelled("zero", "", 1) + "[themed]"
                        + overlaid(
                                "themed",
                                2,
                                CLOSE,
                                "<div class=\"wp-block-navigation__overlay-container\"><p class=\"wp-block-paragraph\">"
                                        + "zero part</p></div>")
                        + "[end]");
    }

    @Test
    void otherTypeNavigationTakesItsModalId() throws Exception {
        // a responsive navigation naming the post being viewed writes nothing (D70) but takes its modal id, as
        // WordPress's does when it writes the post: the next one is modal-2
        PostSnapshot hello = fixtures.create(PostFixtures.post("Hello world!", "Welcome"));
        String markup = "[zero]" + responsiveNav("\"ref\":0,\"hasIcon\":false", null) + "[after]"
                + responsiveNav("\"hasIcon\":false", link("u")) + "[end]";
        assertThat(render(Optional.of(hello), markup))
                .isEqualTo("[zero][after]"
                        + container(
                                RESPONSIVE_CLASS,
                                OPEN_TEXT,
                                "Menu",
                                "",
                                2,
                                CLOSE_TEXT,
                                ul("is-responsive ", null, "u"),
                                "")
                        + "[end]");
    }

    @Test
    void labelCasts() {
        // an ariaLabel that is not text is dropped by the attribute schema; text PHP does not call empty names it
        String markup = "[int]" + nav("\"ariaLabel\":5", link("x")) + "[int2]" + nav("\"ariaLabel\":\"5\"", link("x"))
                + "[float]" + nav("\"ariaLabel\":1.5", link("x")) + "[true]" + nav("\"ariaLabel\":true", link("x"))
                + "[false]" + nav("\"ariaLabel\":false", link("x")) + "[null]" + nav("\"ariaLabel\":null", link("x"))
                + "[list]" + nav("\"ariaLabel\":[\"a\"]", link("x")) + "[nul]"
                + nav("\"ariaLabel\":\"a\\u0000b\"", link("x")) + "[space]" + nav("\"ariaLabel\":\" \"", link("x"))
                + "[unnamed]" + nav("", link("x")) + "[end]";
        assertThat(render(Optional.empty(), markup))
                .isEqualTo("[int]" + named(null, null, item("x")) + "[int2]" + named("5", "5", item("x")) + "[float]"
                        + named(" 2", null, item("x")) + "[true]" + named(" 3", null, item("x")) + "[false]"
                        + named(" 4", null, item("x")) + "[null]" + named(" 5", null, item("x")) + "[list]"
                        + named(" 6", null, item("x")) + "[nul]" + named("a\u0000b", "a\u0000b", item("x"))
                        + "[space]" + named(" ", " ", item("x")) + "[unnamed]" + named(" 7", null, item("x"))
                        + "[end]");
    }

    @Test
    void grouping() throws Exception {
        // site-title wrapped in an item, a paragraph splitting the list; a hidden link splitting it; page-list
        // nested in the list, with the navigation's colours and click mode; home-link with the navigation's colours
        pages();
        named.put("draft", fixtures.create(PostFixtures.page("Draft", 0, 0, "draft")));
        option("blogname", "Test");
        String grouping =
                nav("", "<!-- wp:site-title {\"level\":0} /-->" + link("A") + paragraph("between") + link("B"));
        assertThat(render(Optional.empty(), grouping))
                .isEqualTo(expected("<nav class=\"wp-block-navigation is-layout-flex"
                        + " wp-block-navigation-is-layout-flex\"><ul class=\"wp-block-navigation__container"
                        + " wp-block-navigation\"><li class=\"wp-block-navigation-item\"><p"
                        + " class=\"wp-block-site-title\"><a href=\"{home}\" target=\"_self\""
                        + " rel=\"home\">Test</a></p></li>" + item("A") + "</ul><p class=\"wp-block-paragraph\">"
                        + "between</p><ul class=\"wp-block-navigation__container wp-block-navigation\">" + item("B")
                        + "</ul></nav>"));
        String hidden = nav(
                "",
                "<!-- wp:navigation-link {\"label\":\"About\",\"type\":\"page\",\"id\":" + id("about")
                        + ",\"kind\":\"post-type\",\"url\":\"/about\"} /--><!-- wp:navigation-link"
                        + " {\"label\":\"Draft\",\"id\":" + id("draft") + ",\"kind\":\"post-type\",\"url\":\"/d\"}"
                        + " /--><!-- wp:navigation-link {\"label\":\"Custom\",\"kind\":\"custom\",\"url\":\"/c\"} /-->");
        assertThat(render(Optional.empty(), hidden))
                .isEqualTo("<nav class=\"wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\"><ul"
                        + " class=\"wp-block-navigation__container wp-block-navigation\"><li"
                        + " class=\"wp-block-navigation-item wp-block-navigation-link\"><a"
                        + " class=\"wp-block-navigation-item__content\"  href=\"/about\"><span"
                        + " class=\"wp-block-navigation-item__label\">About</span></a></li></ul><ul"
                        + " class=\"wp-block-navigation__container wp-block-navigation\"><li"
                        + " class=\"wp-block-navigation-item wp-block-navigation-link\"><a"
                        + " class=\"wp-block-navigation-item__content\"  href=\"/c\"><span"
                        + " class=\"wp-block-navigation-item__label\">Custom</span></a></li></ul></nav>");
        String lists = "[list-hover]" + nav("\"ariaLabel\":\"list-hover\"", "<!-- wp:page-list /-->") + "[list-click]"
                + nav(
                        "\"ariaLabel\":\"list-click\",\"submenuVisibility\":\"click\",\"overlayBackgroundColor\":\"contrast\","
                                + "\"textColor\":\"base\"",
                        "<!-- wp:page-list /-->")
                + "[home]"
                + nav(
                        "\"ariaLabel\":\"home\",\"textColor\":\"accent-1\",\"style\":{\"color\":{\"background\":\"#eee\"}}",
                        "<!-- wp:home-link /-->")
                + "[end]";
        assertThat(renderFront(lists))
                .isEqualTo(expected("[list-hover]<nav class=\"wp-block-navigation is-layout-flex"
                        + " wp-block-navigation-is-layout-flex\" aria-label=\"list-hover\"><ul"
                        + " class=\"wp-block-navigation__container wp-block-navigation\" aria-label=\"list-hover\"><ul"
                        + " class=\"wp-block-page-list\">" + pageItems("open-on-hover-click") + "</ul></ul></nav>"
                        + "[list-click]<nav class=\"has-text-color has-base-color wp-block-navigation is-layout-flex"
                        + " wp-block-navigation-is-layout-flex\" aria-label=\"list-click\"><ul"
                        + " class=\"wp-block-navigation__container has-text-color has-base-color wp-block-navigation\""
                        + " aria-label=\"list-click\"><ul class=\"has-text-color has-base-color wp-block-page-list\">"
                        + pageItems("open-on-click") + "</ul></ul></nav>"
                        + "[home]<nav class=\"has-text-color has-accent-1-color wp-block-navigation is-layout-flex"
                        + " wp-block-navigation-is-layout-flex\" aria-label=\"home\"><ul"
                        + " class=\"wp-block-navigation__container has-text-color has-accent-1-color"
                        + " wp-block-navigation\" aria-label=\"home\"><li style=\"background-color: #eee\""
                        + " class=\"has-text-color has-accent-1-color has-background wp-block-navigation-item"
                        + " current-menu-item wp-block-home-link\"><a class=\"wp-block-home-link__content"
                        + " wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" "
                        + " aria-current=\"page\">Home</a></li></ul></nav>[end]"));
    }

    @Test
    void pageListWithoutPages() {
        assertThat(render(Optional.empty(), nav("\"ariaLabel\":\"N\"", "<!-- wp:page-list /-->")))
                .isEqualTo("<nav class=\"wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\""
                        + " aria-label=\"N\"></nav>");
    }

    @Test
    void duplicateAnchor() {
        // the anchor and the class name are written on the list too, so two elements share the id, as in WordPress
        assertThat(render(Optional.empty(), nav("\"anchor\":\"main-nav\",\"className\":\"my-nav\"", link("A"))))
                .isEqualTo("<nav class=\"my-nav wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\""
                        + " id=\"main-nav\"><ul class=\"wp-block-navigation__container my-nav wp-block-navigation\""
                        + " id=\"main-nav\">" + item("A") + "</ul></nav>");
    }

    @Test
    void responsive() {
        // the default container (mobile), hasIcon false with its double spaces, the menu icon without aria-hidden
        // and always-shown, an unknown icon, a label; modal ids counted per request
        String markup = "[default]" + responsiveNav("", link("a")) + "[noicon]"
                + responsiveNav("\"hasIcon\":false", link("b")) + "[menu]"
                + responsiveNav("\"overlayMenu\":\"always\",\"icon\":\"menu\"", link("c")) + "[odd-icon]"
                + responsiveNav("\"icon\":\"x\"", link("d")) + "[label]"
                + responsiveNav("\"ariaLabel\":\"Main <&> \\\"q\\\" 's'\"", link("e")) + "[end]";
        String label = "Main &lt;&amp;&gt; &quot;q&quot; &#039;s&#039;";
        assertThat(render(Optional.empty(), markup))
                .isEqualTo("[default]"
                        + container(RESPONSIVE_CLASS, OPEN, HANDLE, "", 1, CLOSE, ul("is-responsive ", null, "a"), "")
                        + "[noicon]"
                        + container(
                                RESPONSIVE_CLASS + " aria-label=\" 2\"",
                                OPEN_TEXT,
                                "Menu",
                                "",
                                2,
                                CLOSE_TEXT,
                                ul("is-responsive ", null, "b"),
                                "")
                        + "[menu]"
                        + container(
                                RESPONSIVE_CLASS + " aria-label=\" 3\"",
                                OPEN_ALWAYS,
                                MENU,
                                " hidden-by-default",
                                3,
                                CLOSE,
                                ul("is-responsive ", null, "c"),
                                "")
                        + "[odd-icon]"
                        + container(
                                RESPONSIVE_CLASS + " aria-label=\" 4\"",
                                OPEN,
                                HANDLE,
                                "",
                                4,
                                CLOSE,
                                ul("is-responsive ", null, "d"),
                                "")
                        + "[label]"
                        + container(
                                RESPONSIVE_CLASS + " aria-label=\"" + label + "\"",
                                OPEN,
                                HANDLE,
                                "",
                                5,
                                CLOSE,
                                ul("is-responsive ", label, "e"),
                                "")
                        + "[end]");
    }

    @Test
    void whenResponsive() {
        // overlayMenu other than never (empty included; a number or null is dropped, so the default mobile) and a
        // legacy isResponsive PHP calls true; hasIcon as text is dropped, so the icon shows
        String markup = "[never]" + labelledNav("never", "\"overlayMenu\":\"never\"") + "[mobile]"
                + labelledNav("mobile", "\"overlayMenu\":\"mobile\"") + "[always]"
                + labelledNav("always", "\"overlayMenu\":\"always\"") + "[empty]"
                + labelledNav("empty", "\"overlayMenu\":\"\"") + "[num]" + labelledNav("num", "\"overlayMenu\":5")
                + "[null]" + labelledNav("null", "\"overlayMenu\":null") + "[legacy-on]"
                + labelledNav("legacy-on", "\"overlayMenu\":\"never\",\"isResponsive\":true") + "[legacy-off]"
                + labelledNav("legacy-off", "\"isResponsive\":false") + "[legacy-str]"
                + labelledNav("legacy-str", "\"overlayMenu\":\"never\",\"isResponsive\":\"x\"") + "[legacy-zero]"
                + labelledNav("legacy-zero", "\"overlayMenu\":\"never\",\"isResponsive\":0") + "[icon-str]"
                + labelledNav("icon-str", "\"hasIcon\":\"\"") + "[end]";
        assertThat(render(Optional.empty(), markup))
                .isEqualTo("[never]" + named("never", "never", item("a")) + "[mobile]" + labelled("mobile", "", 1)
                        + "[always]"
                        + container(
                                RESPONSIVE_CLASS + " aria-label=\"always\"",
                                OPEN_ALWAYS,
                                HANDLE,
                                " hidden-by-default",
                                2,
                                CLOSE,
                                ul("is-responsive ", "always", "a"),
                                "")
                        + "[empty]" + labelled("empty", "", 3) + "[num]" + labelled("num", "", 4) + "[null]"
                        + labelled("null", "", 5) + "[legacy-on]" + labelled("legacy-on", "", 6) + "[legacy-off]"
                        + labelled("legacy-off", "", 7) + "[legacy-str]" + labelled("legacy-str", "", 8)
                        + "[legacy-zero]" + named("legacy-zero", "legacy-zero", item("a")) + "[icon-str]"
                        + labelled("icon-str", "", 9) + "[end]");
    }

    @Test
    void overlayColours() {
        // the overlay colours as the navigation's own are built: a named colour wins; the custom ones pass through
        // the style sanitiser (a declaration it keeps is written, as in WordPress; one it drops leaves no style)
        String markup = "[named]"
                + labelledNav("named", "\"overlayTextColor\":\"contrast\",\"overlayBackgroundColor\":\"base\"")
                + "[custom]"
                + labelledNav("custom", "\"customOverlayTextColor\":\"#fff\",\"customOverlayBackgroundColor\":\"#000\"")
                + "[both]"
                + labelledNav(
                        "both",
                        "\"overlayTextColor\":\"contrast\",\"customOverlayTextColor\":\"#fff\","
                                + "\"overlayBackgroundColor\":\"base\",\"customOverlayBackgroundColor\":\"#000\"")
                + "[text-only]" + labelledNav("text-only", "\"customOverlayTextColor\":\"#fff\"") + "[bg-only]"
                + labelledNav("bg-only", "\"customOverlayBackgroundColor\":\"#000\"") + "[inject]"
                + labelledNav(
                        "inject",
                        "\"customOverlayTextColor\":\"red;position:fixed\",\"customOverlayBackgroundColor\":\"blue; top: 0\"")
                + "[url]" + labelledNav("url", "\"customOverlayBackgroundColor\":\"url(javascript:alert(1))\"")
                + "[quote]"
                + labelledNav("quote", "\"customOverlayTextColor\":\"red\\\" onclick=\\\"x\"") + "[expr]"
                + labelledNav("expr", "\"customOverlayTextColor\":\"expression(x)\"") + "[empty]"
                + labelledNav("empty", "\"overlayTextColor\":\"\",\"customOverlayTextColor\":\"\"") + "[null]"
                + labelledNav("null", "\"overlayTextColor\":null,\"customOverlayTextColor\":\"#fff\"") + "[nav-too]"
                + labelledNav(
                        "nav-too",
                        "\"textColor\":\"accent-1\",\"customBackgroundColor\":\"#123\",\"overlayTextColor\":\"contrast\","
                                + "\"customOverlayBackgroundColor\":\"#000\"")
                + "[num]" + labelledNav("num", "\"customOverlayTextColor\":5,\"overlayBackgroundColor\":7") + "[case]"
                + labelledNav("case", "\"overlayTextColor\":\"Accent 1\"") + "[end]";
        String colours = " has-text-color has-contrast-color has-background has-base-background-color\" ";
        assertThat(render(Optional.empty(), markup))
                .isEqualTo("[named]" + labelled("named", colours, 1) + "[custom]"
                        + labelled(
                                "custom",
                                " has-text-color has-background\" style=\"color: #fff;background-color: #000\"",
                                2)
                        + "[both]" + labelled("both", colours, 3) + "[text-only]"
                        + labelled("text-only", " has-text-color\" style=\"color: #fff\"", 4) + "[bg-only]"
                        + labelled("bg-only", " has-background\" style=\"background-color: #000\"", 5) + "[inject]"
                        + labelled(
                                "inject",
                                " has-text-color has-background\" style=\"color: red;position:fixed;background-color:"
                                        + " blue;top: 0\"",
                                6)
                        + "[url]" + labelled("url", " has-background\" ", 7) + "[quote]"
                        + labelled("quote", " has-text-color\" ", 8) + "[expr]"
                        + labelled("expr", " has-text-color\" ", 9)
                        + "[empty]" + labelled("empty", " has-text-color has--color\" ", 10) + "[null]"
                        + labelled("null", " has-text-color\" style=\"color: #fff\"", 11) + "[nav-too]"
                        + container(
                                "style=\"background-color: #123\" class=\"has-text-color has-accent-1-color has-background"
                                        + " is-responsive wp-block-navigation is-layout-flex"
                                        + " wp-block-navigation-is-layout-flex\" aria-label=\"nav-too\"",
                                OPEN,
                                HANDLE,
                                " has-text-color has-contrast-color has-background\" style=\"background-color: #000\"",
                                12,
                                CLOSE,
                                "<ul style=\"background-color: #123\" class=\"wp-block-navigation__container has-text-color"
                                        + " has-accent-1-color has-background is-responsive wp-block-navigation\""
                                        + " aria-label=\"nav-too\">" + item("a") + "</ul>",
                                "")
                        + "[num]" + labelled("num", "", 13) + "[case]"
                        + labelled("case", " has-text-color has-Accent 1-color\" ", 14) + "[end]");
    }

    @Test
    void responsiveWithoutBlocksAndIdOrder() throws Exception {
        // a missing ref and a hidden link give an empty container, a paragraph is written without a list
        String markup = "[missing]" + responsiveNav("\"ariaLabel\":\"missing\",\"ref\":999999", null) + "[hidden]"
                + responsiveNav(
                        "\"ariaLabel\":\"hidden\"",
                        "<!-- wp:navigation-link {\"label\":\"H\",\"kind\":\"post-type\",\"id\":999999,\"url\":\"/h\"}"
                                + " /-->")
                + "[para]" + responsiveNav("\"ariaLabel\":\"para\"", paragraph("p")) + "[end]";
        assertThat(render(Optional.empty(), markup))
                .isEqualTo("[missing]"
                        + container(RESPONSIVE_CLASS + " aria-label=\"missing\"", OPEN, HANDLE, "", 1, CLOSE, "", "")
                        + "[hidden]"
                        + container(RESPONSIVE_CLASS + " aria-label=\"hidden\"", OPEN, HANDLE, "", 2, CLOSE, "", "")
                        + "[para]"
                        + container(
                                RESPONSIVE_CLASS + " aria-label=\"para\"",
                                OPEN,
                                HANDLE,
                                "",
                                3,
                                CLOSE,
                                "<p class=\"wp-block-paragraph\">p</p>",
                                "")
                        + "[end]");
        // a menu's own navigation (through a synced pattern) is written inside the list and takes its modal id
        // before the outer one, whose name was counted first
        PostSnapshot pattern = fixtures.syncedPattern(responsiveNav("", link("inner")), "publish", "");
        named.put(
                "menu",
                menu(
                        "",
                        link("m") + "<!-- wp:block {\"ref\":" + pattern.id().value() + "} /-->",
                        "publish",
                        "2024-01-01"));
        String outer =
                "[outer]" + responsiveNav(ref("menu"), null) + "[after]" + responsiveNav("", link("z")) + "[end]";
        String inner = container(
                RESPONSIVE_CLASS + " aria-label=\" 2\"",
                OPEN,
                HANDLE,
                "",
                1,
                CLOSE,
                ul("is-responsive ", null, "inner"),
                "");
        assertThat(render(Optional.empty(), outer))
                .isEqualTo("[outer]"
                        + container(
                                RESPONSIVE_CLASS,
                                OPEN,
                                HANDLE,
                                "",
                                2,
                                CLOSE,
                                "<ul class=\"wp-block-navigation__container is-responsive wp-block-navigation\">"
                                        + item("m") + inner + "</ul>",
                                "")
                        + "[after]"
                        + container(
                                RESPONSIVE_CLASS + " aria-label=\" 3\"",
                                OPEN,
                                HANDLE,
                                "",
                                3,
                                CLOSE,
                                ul("is-responsive ", null, "z"),
                                "")
                        + "[end]");
    }

    @Test
    void overlayPart() throws Exception {
        // the overlay part: disable-default-overlay, its close block decorated and the default close dropped, its
        // images given fetchpriority low (in place of another value), its navigations written as divs
        String stylesheet = theme.stylesheet();
        part(
                stylesheet,
                "my-overlay",
                "<!-- wp:navigation-overlay-close /--><!-- wp:image --><figure class=\"wp-block-image\"><img"
                        + " src=\"https://example.org/a.jpg\" alt=\"\" /></figure><!-- /wp:image -->"
                        + nav("\"ariaLabel\":\"Inner\"", link("in")));
        part(
                stylesheet,
                "plain-overlay",
                paragraph("\"Quoted\" -- text :) [caption]c[/caption]") + "\nfree \"text\" [gallery]\n"
                        + "<!-- wp:image --><figure class=\"wp-block-image\"><img fetchpriority=\"high\""
                        + " src=\"https://example.org/b.jpg\" alt=\"\" /><img src=\"https://example.org/c.jpg\""
                        + " alt=\"\" /></figure><!-- /wp:image -->");
        assertThat(render(Optional.empty(), responsiveNav("\"overlay\":\"my-overlay\"", link("A"))))
                .isEqualTo(container(
                        RESPONSIVE_CLASS,
                        OPEN,
                        HANDLE,
                        " disable-default-overlay\" ",
                        1,
                        "",
                        ul("is-responsive ", null, "A"),
                        "<div class=\"wp-block-navigation__overlay-container\">" + OVERLAY_CLOSE
                                + "<figure class=\"wp-block-image\"><img fetchpriority=\"low\""
                                + " src=\"https://example.org/a.jpg\" alt=\"\" /></figure><div"
                                + " class=\"wp-block-navigation is-layout-flex wp-block-navigation-is-layout-flex\""
                                + " aria-label=\"Inner\"><ul class=\"wp-block-navigation__container wp-block-navigation\""
                                + " aria-label=\"Inner\">" + item("in") + "</ul></div></div>"));
        assertThat(render(Optional.empty(), responsiveNav("\"overlay\":\"plain-overlay\"", link("A"))))
                .isEqualTo(
                        container(
                                RESPONSIVE_CLASS,
                                OPEN,
                                HANDLE,
                                " disable-default-overlay\" ",
                                1,
                                CLOSE,
                                ul("is-responsive ", null, "A"),
                                "<div class=\"wp-block-navigation__overlay-container\"><p class=\"wp-block-paragraph\">"
                                        + "\"Quoted\" -- text :) c</p><figure class=\"wp-block-image\"><img"
                                        + " fetchpriority=\"low\" src=\"https://example.org/b.jpg\" alt=\"\" /><img"
                                        + " fetchpriority=\"low\" src=\"https://example.org/c.jpg\" alt=\"\" /></figure></div>"));
    }

    @Test
    void overlayLookup() throws Exception {
        // the active theme only, its name compared exactly, as slug or theme//slug; a draft part, an empty one, a
        // missing one, an empty value and a number are no overlay; a part of any area counts; a navigation that is
        // not responsive has none; overlay colours give way to the part
        String stylesheet = theme.stylesheet();
        part(
                stylesheet,
                "two-closes",
                "<!-- wp:navigation-overlay-close /--><!-- wp:navigation-overlay-close"
                        + " {\"displayMode\":\"text\",\"text\":\"X\"} /-->");
        fixtures.templatePart("other" + stylesheet, "other-theme", "navigation-overlay", paragraph("other"), "publish");
        fixtures.templatePart(stylesheet, "draft-part", "navigation-overlay", paragraph("draft"), "draft");
        fixtures.templatePart(stylesheet, "header-area", "header", paragraph("header area"), "publish");
        part(stylesheet, "empty-part", "");
        String markup = "[themed]" + labelledNav("themed", "\"overlay\":\"" + stylesheet + "//two-closes\"") + "[other]"
                + labelledNav("other", "\"overlay\":\"other" + stylesheet + "//other-theme\"") + "[other-slug]"
                + labelledNav("other-slug", "\"overlay\":\"other-theme\"") + "[missing]"
                + labelledNav("missing", "\"overlay\":\"nope\"") + "[draft]"
                + labelledNav("draft", "\"overlay\":\"draft-part\"") + "[header]"
                + labelledNav("header", "\"overlay\":\"header-area\"") + "[empty]"
                + labelledNav("empty", "\"overlay\":\"empty-part\"") + "[blank]"
                + labelledNav("blank", "\"overlay\":\"\"")
                + "[num]" + labelledNav("num", "\"overlay\":5") + "[never]"
                + nav("\"ariaLabel\":\"never\",\"overlay\":\"my-overlay\"", link("a")) + "[colours]"
                + labelledNav(
                        "colours",
                        "\"overlay\":\"two-closes\",\"overlayTextColor\":\"contrast\","
                                + "\"customOverlayBackgroundColor\":\"#000\"")
                + "[end]";
        String closes = "<div class=\"wp-block-navigation__overlay-container\">" + OVERLAY_CLOSE + "<button"
                + " data-wp-on--click=\"actions.closeMenuOnClick\" class=\"wp-block-navigation-overlay-close\""
                + " type=\"button\"  ><span class=\"wp-block-navigation-overlay-close__text\">X</span></button></div>";
        assertThat(render(Optional.empty(), markup))
                .isEqualTo("[themed]" + overlaid("themed", 1, "", closes) + "[other]" + labelled("other", "", 2)
                        + "[other-slug]" + labelled("other-slug", "", 3) + "[missing]" + labelled("missing", "", 4)
                        + "[draft]" + labelled("draft", "", 5) + "[header]"
                        + overlaid(
                                "header",
                                6,
                                CLOSE,
                                "<div class=\"wp-block-navigation__overlay-container\"><p class=\"wp-block-paragraph\">"
                                        + "header area</p></div>")
                        + "[empty]" + labelled("empty", "", 7) + "[blank]" + labelled("blank", "", 8) + "[num]"
                        + labelled("num", "", 9) + "[never]" + named("never", "never", item("a")) + "[colours]"
                        + overlaid("colours", 10, "", closes) + "[end]");
    }

    @Test
    void overlayContent() throws Exception {
        // shortcodes run before the part is parsed (block delimiters left alone; a shortcode alone in a paragraph
        // loses it); raw and grouped close buttons count; a part of free text or white space, or of "0" text, is no
        // overlay; the slug is sanitised; a theme of other case or an empty one names nothing
        String stylesheet = theme.stylesheet();
        part(
                stylesheet,
                "sc-label",
                "<!-- wp:navigation-link {\"label\":\"[caption]x[/caption]\",\"url\":\"/x\"} /-->"
                        + paragraph("[caption]p[/caption]"));
        part(stylesheet, "free-only", "just free text");
        part(stylesheet, "blank", " \n\t ");
        part(
                stylesheet,
                "raw-close",
                "<!-- wp:html --><div><button class=\"wp-block-navigation-overlay-close x\">raw</button></div>"
                        + "<!-- /wp:html --><!-- wp:group --><div class=\"wp-block-group\">"
                        + "<!-- wp:navigation-overlay-close /--></div><!-- /wp:group -->");
        part(stylesheet, "zero", "0");
        String markup = "[sc]" + labelledNav("sc", "\"overlay\":\"sc-label\"") + "[free]"
                + labelledNav("free", "\"overlay\":\"free-only\"") + "[blank]"
                + labelledNav("blank", "\"overlay\":\"blank\"")
                + "[raw]" + labelledNav("raw", "\"overlay\":\"raw-close\"") + "[zero]"
                + labelledNav("zero", "\"overlay\":\"zero\"") + "[case]"
                + labelledNav("case", "\"overlay\":\"" + stylesheet.toUpperCase() + "//sc-label\"") + "[no-theme]"
                + labelledNav("no-theme", "\"overlay\":\"//sc-label\"") + "[no-slug]"
                + labelledNav("no-slug", "\"overlay\":\"" + stylesheet + "//\"") + "[three]"
                + labelledNav("three", "\"overlay\":\"" + stylesheet + "//sc-label//x\"") + "[upper-slug]"
                + labelledNav("upper-slug", "\"overlay\":\"SC-LABEL\"") + "[end]";
        String sc = "<div class=\"wp-block-navigation__overlay-container\"><li class=\"wp-block-navigation-item"
                + " wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/x\"><span"
                + " class=\"wp-block-navigation-item__label\">[caption]x[/caption]</span></a></li>p</div>";
        String raw = "<div class=\"wp-block-navigation__overlay-container\"><div><button"
                + " data-wp-on--click=\"actions.closeMenuOnClick\" class=\"wp-block-navigation-overlay-close"
                + " x\">raw</button></div><div class=\"wp-block-group\"><div class=\"wp-block-group__inner-container"
                + " is-layout-flow wp-block-group-is-layout-flow\">" + OVERLAY_CLOSE + "</div></div></div>";
        assertThat(render(Optional.empty(), markup))
                .isEqualTo("[sc]" + overlaid("sc", 1, CLOSE, sc) + "[free]" + labelled("free", "", 2) + "[blank]"
                        + labelled("blank", "", 3) + "[raw]" + overlaid("raw", 4, "", raw) + "[zero]"
                        + labelled("zero", "", 5) + "[case]" + labelled("case", "", 6) + "[no-theme]"
                        + labelled("no-theme", "", 7) + "[no-slug]" + labelled("no-slug", "", 8) + "[three]"
                        + labelled("three", "", 9) + "[upper-slug]" + overlaid("upper-slug", 10, CLOSE, sc) + "[end]");
    }

    @Test
    void overlayRendersNothing() throws Exception {
        // shortcode_unautop: a shortcode alone in a paragraph loses it, not one with text or an unknown one; a part
        // whose blocks write nothing, or "0", is no overlay
        String stylesheet = theme.stylesheet();
        part(
                stylesheet,
                "unautop",
                paragraph("[caption]p[/caption]") + paragraph("x [caption]q[/caption]") + paragraph("[nope]")
                        + "<!-- wp:html --><p>[caption]h[/caption]</p>\n<!-- /wp:html -->");
        part(stylesheet, "empty-render", "<!-- wp:site-logo /-->");
        part(
                stylesheet,
                "hidden-link",
                "<!-- wp:navigation-link {\"label\":\"H\",\"kind\":\"post-type\",\"id\":999999,\"url\":\"/h\"} /-->");
        part(stylesheet, "zero-html", "<!-- wp:html -->0<!-- /wp:html -->");
        String markup = "[unautop]" + labelledNav("unautop", "\"overlay\":\"unautop\"") + "[empty-render]"
                + labelledNav("empty-render", "\"overlay\":\"empty-render\"") + "[hidden]"
                + labelledNav("hidden", "\"overlay\":\"hidden-link\"") + "[end]";
        assertThat(render(Optional.empty(), markup))
                .isEqualTo("[unautop]"
                        + overlaid(
                                "unautop",
                                1,
                                CLOSE,
                                "<div class=\"wp-block-navigation__overlay-container\">p<p class=\"wp-block-paragraph\">x"
                                        + " q</p><p class=\"wp-block-paragraph\">[nope]</p>h\n</div>")
                        + "[empty-render]" + labelled("empty-render", "", 2) + "[hidden]" + labelled("hidden", "", 3)
                        + "[end]");
        assertThat(render(Optional.empty(), responsiveNav("\"overlay\":\"zero-html\"", link("a"))))
                .isEqualTo(
                        container(RESPONSIVE_CLASS, OPEN, HANDLE, "", 1, CLOSE, ul("is-responsive ", null, "a"), ""));
    }

    @Test
    void overlayBlocksGetTheNavigationsContext() throws Exception {
        // on a post: post-title writes nothing (no postId), page-list follows the navigation's click mode and
        // colour, a navigation in a group is a div
        pages();
        part(
                theme.stylesheet(),
                "ctx",
                "<!-- wp:post-title /--><!-- wp:page-list /--><!-- wp:group --><div class=\"wp-block-group\">"
                        + nav("", link("g")) + "</div><!-- /wp:group -->");
        PostSnapshot hello = fixtures.create(PostFixtures.post("Hello world!", "Welcome"));
        String overlay = "<div class=\"wp-block-navigation__overlay-container\"><ul class=\"has-text-color"
                + " has-base-color wp-block-page-list\">" + pageItems("open-on-click") + "</ul><div"
                + " class=\"wp-block-group\"><div class=\"wp-block-group__inner-container is-layout-flow"
                + " wp-block-group-is-layout-flow\"><div class=\"wp-block-navigation is-layout-flex"
                + " wp-block-navigation-is-layout-flex\"><ul class=\"wp-block-navigation__container"
                + " wp-block-navigation\">" + item("g") + "</ul></div></div></div></div>";
        assertThat(render(
                        Optional.of(hello),
                        responsiveNav(
                                "\"overlay\":\"ctx\",\"submenuVisibility\":\"click\",\"textColor\":\"base\"",
                                link("a"))))
                .isEqualTo(expected(container(
                        "class=\"has-text-color has-base-color is-responsive wp-block-navigation is-layout-flex"
                                + " wp-block-navigation-is-layout-flex\"",
                        OPEN,
                        HANDLE,
                        " disable-default-overlay\" ",
                        1,
                        CLOSE,
                        "<ul class=\"wp-block-navigation__container has-text-color has-base-color is-responsive"
                                + " wp-block-navigation\">" + item("a") + "</ul>",
                        overlay)));
    }

    @Test
    void overlayNavigationsAreUncounted() throws Exception {
        // navigations inside the overlay part are divs without the count, whatever their attributes; the
        // navigations around keep theirs
        String stylesheet = theme.stylesheet();
        part(stylesheet, "my-overlay", paragraph("o"));
        part(
                stylesheet,
                "nested-navs",
                nav("", link("n1")) + responsiveNav("\"overlay\":\"my-overlay\"", link("n2"))
                        + "<!-- wp:navigation {\"ariaLabel\":\"Kept\"} -->" + link("n3") + "<!-- /wp:navigation -->");
        String markup = "[before]" + nav("", link("b")) + "[outer]"
                + responsiveNav("\"overlay\":\"nested-navs\"", link("o")) + "[after]" + nav("", link("c")) + "[end]";
        String overlay = "<div class=\"wp-block-navigation__overlay-container\">" + div(null, "n1") + div(null, "n2")
                + div("Kept", "n3") + "</div>";
        assertThat(render(Optional.empty(), markup))
                .isEqualTo("[before]" + named(null, null, item("b")) + "[outer]"
                        + container(
                                RESPONSIVE_CLASS + " aria-label=\" 2\"",
                                OPEN,
                                HANDLE,
                                " disable-default-overlay\" ",
                                1,
                                CLOSE,
                                ul("is-responsive ", null, "o"),
                                overlay)
                        + "[after]" + named(" 3", null, item("c")) + "[end]");
    }

    // ---- fixtures

    private void pages() throws Exception {
        named.put("about", fixtures.create(PostFixtures.page("About", 0, 0, "publish")));
        named.put("contact", fixtures.create(PostFixtures.page("Contact", 0, 1, "publish")));
    }

    private PostSnapshot menu(String title, String content, String status, String day) throws Exception {
        return fixtures.navigation(title, content, status, Instant.parse(day + "T00:00:00Z"));
    }

    private void part(String theme, String slug, String content) throws Exception {
        fixtures.templatePart(theme, slug, "navigation-overlay", content, "publish");
    }

    private long id(String name) {
        return named.get(name).id().value();
    }

    private String ref(String name) {
        return "\"ref\":" + id(name);
    }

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

    // ---- markup

    /** A navigation, {@code overlayMenu: never}, with {@code more} attributes and no inner blocks. */
    private static String nav(String more) {
        return "<!-- wp:navigation {\"overlayMenu\":\"never\"" + (more.isEmpty() ? "" : "," + more) + "} /-->";
    }

    /** A navigation, {@code overlayMenu: never}, with {@code more} attributes and {@code inner} blocks. */
    private static String nav(String more, String inner) {
        return "<!-- wp:navigation {\"overlayMenu\":\"never\"" + (more.isEmpty() ? "" : "," + more) + "} -->" + inner
                + "<!-- /wp:navigation -->";
    }

    /** A navigation with {@code more} attributes (responsive unless they say otherwise) and {@code inner} blocks. */
    private static String responsiveNav(String more, String inner) {
        String attributes = more.isEmpty() ? "" : " {" + more + "}";
        return inner == null
                ? "<!-- wp:navigation" + attributes + " /-->"
                : "<!-- wp:navigation" + attributes + " -->" + inner + "<!-- /wp:navigation -->";
    }

    /** A responsive navigation labelled {@code label} with {@code more} attributes and the link {@code a}. */
    private static String labelledNav(String label, String more) {
        return responsiveNav("\"ariaLabel\":\"" + label + "\"," + more, link("a"));
    }

    private static String link(String label) {
        return "<!-- wp:navigation-link {\"label\":\"" + label + "\",\"url\":\"https://example.com/" + label
                + "\"} /-->";
    }

    private static String paragraph(String text) {
        return "<!-- wp:paragraph --><p>" + text + "</p><!-- /wp:paragraph -->";
    }

    // ---- WordPress's output, in the pieces its runs print

    private record Row(String key, String markup, String expected) {}

    /**
     * A navigation labelled {@code key} with {@code more} attributes and one link {@code a}; WordPress writes
     * {@code navAttributes} and {@code listAttributes} before the label on the nav and on its list.
     */
    private static Row row(String key, String more, String navAttributes, String listAttributes) {
        return new Row(
                key,
                nav("\"ariaLabel\":\"" + key + "\"," + more, link("a")),
                "<nav " + navAttributes + " aria-label=\"" + key + "\"><ul " + listAttributes + " aria-label=\"" + key
                        + "\">" + item("a") + "</ul></nav>");
    }

    /** A default responsive navigation labelled {@code label}, with link {@code a}, and {@code containerTail}. */
    private static String labelled(String label, String containerTail, int modal) {
        return container(
                RESPONSIVE_CLASS + " aria-label=\"" + label + "\"",
                OPEN,
                HANDLE,
                containerTail,
                modal,
                CLOSE,
                ul("is-responsive ", label, "a"),
                "");
    }

    /** A default responsive navigation labelled {@code label}, with link {@code a}, and an overlay part. */
    private static String overlaid(String label, int modal, String close, String overlay) {
        return container(
                RESPONSIVE_CLASS + " aria-label=\"" + label + "\"",
                OPEN,
                HANDLE,
                " disable-default-overlay\" ",
                modal,
                close,
                ul("is-responsive ", label, "a"),
                overlay);
    }

    private static String pageItems(String mode) {
        return "<li class=\"wp-block-pages-list__item wp-block-navigation-item " + mode + "\"><a"
                + " class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\""
                + " href=\"{home}/?page_id={about}\">About</a></li><li class=\"wp-block-pages-list__item"
                + " wp-block-navigation-item " + mode + "\"><a class=\"wp-block-pages-list__item__link"
                + " wp-block-navigation-item__content\" href=\"{home}/?page_id={contact}\">Contact</a></li>";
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

    /** WordPress's {@code do_blocks(markup)} for a visitor, on {@code post}'s own page when given. */
    private String render(Optional<PostSnapshot> post, String markup) {
        return CoreRenders.inRequest(scope -> {
                    post.ifPresent(single -> queries.set(TestMainQueries.singular(single)));
                    OptionalLong postId = post.map(
                                    single -> OptionalLong.of(single.id().value()))
                            .orElse(OptionalLong.empty());
                    StringBuilder out = new StringBuilder();
                    for (Block block : WpBlocks.parse(markup)) {
                        out.append(rendering.render(block, postId));
                    }
                    return out.toString();
                })
                .html();
    }

    /** {@link #render} on the front page. */
    private String renderFront(String markup) {
        return CoreRenders.inRequest(scope -> {
                    queries.set(new MainQuery(
                            List.of(),
                            0,
                            0,
                            0,
                            0,
                            Set.of("is_home", "is_front_page"),
                            Optional.empty(),
                            Map.of(),
                            Optional.empty(),
                            "/",
                            Map.of()));
                    StringBuilder out = new StringBuilder();
                    for (Block block : WpBlocks.parse(markup)) {
                        out.append(rendering.render(block, OptionalLong.empty()));
                    }
                    return out.toString();
                })
                .html();
    }
}
