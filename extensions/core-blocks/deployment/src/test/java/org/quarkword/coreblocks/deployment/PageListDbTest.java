package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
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
import java.util.HashSet;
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
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.Queried;
import org.quarkword.core.TermId;
import org.quarkword.core.UserId;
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
 * {@code core/page-list} on both databases, with the values WordPress 7.1.3 gives for the same pages, options, markup,
 * context and request (its php runs). Expected values write the home address as {@code {home}} and each page's id as
 * {@code {<name>}}, the name the test gives the page. Context cases render each top-level block with the context a
 * navigation or a submenu gives, in one request.
 */
class PageListDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            PageListDbTest.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class);

    private static final ObjectMapper JSON = new ObjectMapper();

    private static final String PAGE_LIST = "<!-- wp:page-list /-->";

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    BlockRendering rendering;

    @Inject
    BlockRenders renders;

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

    private final Set<String> remembered = new HashSet<>();

    private final List<Runnable> undo = new ArrayList<>();

    /** The pages of the running test, by the names the expected values use. */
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
    void tree() throws Exception {
        // a private parent drops its subtree, drafts are absent; menu order then title; an empty title is
        // "(no title)"; the queried page is current with aria-current and its parents are ancestors; the front page
        // (page_on_front) is menu-item-home and links to the home address while the front shows a page; nested items
        // keep the trailing space of their empty overlay classes
        pages();
        option("show_on_front", "page");
        option("page_on_front", page("about"));
        assertThat(render(Optional.of(singular(named.get("deep"))), PAGE_LIST)).isEqualTo(expected(P_TREE));
        assertThat(render(Optional.of(front(named.get("about"))), PAGE_LIST)).isEqualTo(expected(P_TREE_HOME));
        option("page_for_posts", page("team"));
        assertThat(render(Optional.of(postsPage(named.get("team"))), PAGE_LIST)).isEqualTo(expected(P_POSTS_PAGE));
        // page_on_front alone marks the home item, whatever show_on_front says; the link is then the page's own
        option("show_on_front", "posts");
        option("page_for_posts", IntNode.valueOf(0));
        assertThat(render(Optional.of(home()), PAGE_LIST)).isEqualTo(expected(P_FRONT_POSTS));
        option("page_on_front", IntNode.valueOf(0));
        assertThat(render(Optional.empty(), PAGE_LIST)).isEqualTo(expected(P_NO_QUERY));
    }

    @Test
    void pageOnFrontAsStoredText() throws Exception {
        // the option is read as PHP's (int) reads it
        name("a", fixtures.create(PostFixtures.page("A", 0, 0, "publish")));
        rawOption("page_on_front", " " + page("a"));
        assertThat(render(Optional.empty(), PAGE_LIST)).isEqualTo(expected(P_PAGE_ON_FRONT_STR));
    }

    @Test
    void order() throws Exception {
        // menu order (negative first), then title without regard to case; "0" and an empty title are "(no title)";
        // a protected page is listed with its title
        PostSnapshot apple = create("a", "Apple", 0, 0, "publish");
        create("b", "banana", 0, 0, "publish");
        create("c", "cherry", 0, 0, "publish");
        create("neg", "Zed", 0, -5, "publish");
        create("m9", "Nine", 0, 9, "publish");
        create("zero", "0", 0, 1, "publish");
        create("sp", " ", 0, 1, "publish");
        name("pw", fixtures.create(PostFixtures.page("Locked", 0, 2, "publish").password("pw")));
        create("kid1", "b kid", id(apple), 0, "publish");
        create("kid2", "A kid", id(apple), 0, "publish");
        assertThat(render(Optional.empty(), PAGE_LIST)).isEqualTo(expected(P_ORDER));
    }

    @Test
    void statuses() throws Exception {
        // a draft, pending, scheduled, private or trashed parent drops its children; a page under a post is
        // dropped
        PostSnapshot top = create("top", "Top", 0, 0, "publish");
        for (String status : List.of("draft", "pending", "private")) {
            PostSnapshot parent =
                    create(status, status.substring(0, 1).toUpperCase() + status.substring(1), 0, 0, status);
            create(status + "k", status + " kid", id(parent), 0, "publish");
        }
        PostSnapshot future = name(
                "future",
                fixtures.create(
                        PostFixtures.page("Future", 0, 0, "future").dateGmt(Instant.parse("2030-01-01T00:00:00Z"))));
        create("futurek", "future kid", id(future), 0, "publish");
        PostSnapshot trash = create("trash", "Trash", 0, 0, "publish");
        create("trashk", "trash kid", id(trash), 0, "publish");
        fixtures.trash(trash);
        PostSnapshot post = name("post", fixtures.create(PostFixtures.post("A post", "")));
        create("postk", "post kid", id(post), 0, "publish");
        create("topk", "top kid", id(top), 0, "publish");
        assertThat(render(Optional.empty(), PAGE_LIST)).isEqualTo(expected(P_STATUSES));
    }

    @Test
    void statusesForAnAdministrator() throws Exception {
        create("top", "Top", 0, 0, "publish");
        PostSnapshot privatePage = create("private", "Private", 0, 0, "private");
        create("privatek", "private kid", id(privatePage), 0, "publish");
        create("draft", "Draft", 0, 0, "draft");
        assertThat(render(Optional.of(administrator()), Optional.empty(), PAGE_LIST))
                .isEqualTo(expected(P_STATUSES_ADMIN));
    }

    @Test
    void rawTitles() throws Exception {
        // titles through wp_kses_post with no title filters: entities kept, script elements' text kept, unsafe
        // attributes dropped, no texturize; white space kept
        stored("t1", "Tom's \"page\" -- & more", 0, 1, "publish");
        stored("t2", "<b>Bold</b> <script>alert(1)</script><img src=x onerror=y> &amp; &lt;x&gt;", 0, 2, "publish");
        // a NUL cannot be stored on every database; the save filters drop it, as WordPress's output does
        create("t3", "a\u0000b", 0, 3, "publish");
        stored("t4", "\"><svg onload=x>", 0, 4, "publish");
        stored("t5", "line\nbreak\ttab", 0, 5, "publish");
        assertThat(render(Optional.empty(), PAGE_LIST)).isEqualTo(expected(P_TITLES));
    }

    @Test
    void titlesThatMayBeEmpty() throws Exception {
        // titles as the save filters store them (trimmed): an empty or "0" title is "(no title)", markup that writes
        // nothing is not
        int order = 0;
        Map<String, String> titles = new LinkedHashMap<>();
        titles.put("tab", "");
        titles.put("nl", "");
        titles.put("emptyb", "<b></b>");
        titles.put("script", "<script>x</script>");
        titles.put("scriptonly", "<script></script>");
        titles.put("img", "<img src=x>");
        titles.put("nbsp", "&nbsp;");
        titles.put("sp0", "0");
        titles.put("padx", "x");
        titles.put("z0", "00");
        titles.put("nul", "");
        titles.put("ent", "&amp;");
        for (Map.Entry<String, String> title : titles.entrySet()) {
            stored(title.getKey(), title.getValue(), 0, ++order, "publish");
        }
        assertThat(render(Optional.empty(), PAGE_LIST)).isEqualTo(expected(P_TITLES2));
    }

    @Test
    void titlesStoredUntrimmed() throws Exception {
        // a title stored with its white space is printed with it, and " 0 " is a title; the toggles' labels are
        // stripped and trimmed
        int order = 0;
        Map<String, String> titles = new LinkedHashMap<>();
        titles.put("sp0", " 0 ");
        titles.put("padx", "  x  ");
        titles.put("tab", "\t");
        titles.put("sp", " ");
        titles.put("nl", "\n");
        for (Map.Entry<String, String> title : titles.entrySet()) {
            PostSnapshot page = create(title.getKey(), "tmp" + title.getKey(), 0, ++order, "publish");
            Jdbc.update(dataSource, "update qw_post set title = ? where id = ?", title.getValue(), id(page));
            create(title.getKey() + "k", "k", id(page), 0, "publish");
        }
        assertThat(inRequest(
                        Optional.empty(),
                        Optional.empty(),
                        scope -> doBlocks(PAGE_LIST)
                                + "[hover]"
                                + contextHere(PAGE_LIST, "{'showSubmenuIcon':true}")
                                + "[click]"
                                + contextHere(PAGE_LIST, "{'showSubmenuIcon':true,'submenuVisibility':'click'}")))
                .isEqualTo(expected(P_RAW_TITLES));
    }

    @Test
    void titlesInToggles() throws Exception {
        // a toggle's label is the raw title stripped of its tags (a script's text included), attribute-escaped;
        // the toggle button holds the title through wp_kses_post
        int order = 0;
        Map<String, String> titles = new LinkedHashMap<>();
        titles.put("tab", "");
        titles.put("emptyb", "<b></b>");
        titles.put("script", "<script>x</script>");
        titles.put("nbsp", "&nbsp;");
        titles.put("padx", "x");
        titles.put("ent", "a &amp; b &lt;c&gt; &quot;");
        titles.put("lt", "a < b > c");
        titles.put("style", "<style>s</style>t");
        for (Map.Entry<String, String> title : titles.entrySet()) {
            PostSnapshot page = stored(title.getKey(), title.getValue(), 0, ++order, "publish");
            create(title.getKey() + "k", "k", id(page), 0, "publish");
        }
        Map<String, String> modes = new LinkedHashMap<>();
        modes.put("hover", "{'showSubmenuIcon':true}");
        modes.put("click", "{'showSubmenuIcon':true,'submenuVisibility':'click'}");
        assertThat(contexts(PAGE_LIST, modes)).isEqualTo(expected(P_TITLES2_CTX));
    }

    @Test
    void hostileTitlesInToggles() throws Exception {
        PostSnapshot hostile = stored("h", "<b>B</b> \"q\" & <script>x</script><img src=x onerror=y>", 0, 0, "publish");
        create("hk", "kid", id(hostile), 0, "publish");
        PostSnapshot empty = stored("e", "", 0, 1, "publish");
        create("ek", "kid2", id(empty), 0, "publish");
        Map<String, String> modes = new LinkedHashMap<>();
        modes.put("hover-icon", "{'showSubmenuIcon':true,'submenuVisibility':'hover'}");
        modes.put("click-icon", "{'showSubmenuIcon':true,'submenuVisibility':'click'}");
        assertThat(contexts(PAGE_LIST, modes)).isEqualTo(expected(P_MODES_TITLES));
    }

    @Test
    void parentPageId() throws Exception {
        // a page's subtree; a leaf, a private or draft page (whose children are dropped), a post and a missing page
        // write nothing; 0 is the whole list
        pages();
        create("draftk", "draft kid", page("draft"), 0, "publish");
        PostSnapshot post = fixtures.create(PostFixtures.post("Hello", ""));
        String markup = "[0]" + parent(page("contact")) + "[1]" + parent(page("about")) + "[2]"
                + parent(page("secret")) + "[3]" + parent(page("draft")) + "[4]" + parent(id(post)) + "[5]"
                + parent(2_147_483_000L) + "[6]" + parent(0) + "[end]";
        assertThat(render(Optional.empty(), markup)).isEqualTo(expected(P_PARENT));
    }

    @Test
    void parentPageIdCasts() throws Exception {
        // the attribute is an integer, so text and fractions that are not integers count as absent (the whole
        // list); what is left names a page as a PHP array key: an integer, an integral float, or a canonical
        // decimal text; "0", " 7", "07", "+7", "7.0", "1e1" and 0.0 name none
        pages();
        long c = page("contact");
        Map<String, String> casts = new LinkedHashMap<>();
        casts.put("c37", "\"" + c + ".7\"");
        casts.put("cs", "\"" + c + "\"");
        casts.put("csp", "\" " + c + "\"");
        casts.put("cabc", "\"" + c + "abc\"");
        casts.put("cf", c + ".7");
        casts.put("e1", "\"1e1\"");
        casts.put("neg0", "-0");
        casts.put("sneg0", "\"-0\"");
        casts.put("big", "9223372036854775807");
        casts.put("big1", "9223372036854775808");
        casts.put("inf", "1e400");
        casts.put("true", "true");
        casts.put("false", "false");
        casts.put("list", "[" + c + "]");
        casts.put("obj", "{\"a\":" + c + "}");
        casts.put("null", "null");
        casts.put("neg", "-" + c);
        casts.put("nul", "\"" + c + "\\u0000\"");
        assertThat(render(Optional.empty(), rawParents(casts))).isEqualTo(expected(P_PARENT_CASTS));
        Map<String, String> more = new LinkedHashMap<>();
        more.put("f0", c + ".0");
        more.put("fe", c + "e0");
        more.put("s0", "\"0\"");
        more.put("sz", "\"0" + c + "\"");
        more.put("splus", "\"+" + c + "\"");
        more.put("sf", "\"" + c + ".0\"");
        more.put("sempty", "\"\"");
        more.put("team", Long.toString(page("team")));
        more.put("deep", Long.toString(page("deep")));
        more.put("sneg1", "\"-1\"");
        more.put("fz", "0.0");
        more.put("fneg0", "-0.0");
        assertThat(render(Optional.empty(), rawParents(more))).isEqualTo(expected(P_PARENT_CASTS2));
    }

    @Test
    void inNavigationContext() throws Exception {
        // the context of a navigation (showSubmenuIcon present, even as null): item classes, the mode's class,
        // the hover toggle when showSubmenuIcon is not empty as PHP reads it, click mode's leading-space toggle
        // button and its icon; legacy openSubmenusOnClick wins; no navigation without showSubmenuIcon; inside a
        // submenu (core/isInsideSubmenu not empty) no wrapper and every item nested
        PostSnapshot about = create("about", "About", 0, 0, "publish");
        PostSnapshot contact = create("contact", "Contact", 0, 1, "publish");
        PostSnapshot team = create("team", "Team", id(contact), 0, "publish");
        create("deep", "Deep", id(team), 0, "publish");
        assertThat(about).isNotNull();
        Map<String, String> modes = new LinkedHashMap<>();
        modes.put("hover-icon", "{'showSubmenuIcon':true,'submenuVisibility':'hover'}");
        modes.put("hover-noicon", "{'showSubmenuIcon':false,'submenuVisibility':'hover'}");
        modes.put("click-icon", "{'showSubmenuIcon':true,'submenuVisibility':'click'}");
        modes.put("click-noicon", "{'showSubmenuIcon':false,'submenuVisibility':'click'}");
        modes.put("always-icon", "{'showSubmenuIcon':true,'submenuVisibility':'always'}");
        modes.put("always-noicon", "{'showSubmenuIcon':false,'submenuVisibility':'always'}");
        modes.put("icon-only", "{'showSubmenuIcon':true}");
        modes.put("vis-only", "{'submenuVisibility':'click'}");
        modes.put("icon-null", "{'showSubmenuIcon':null,'submenuVisibility':'click'}");
        modes.put("legacy-true", "{'showSubmenuIcon':true,'submenuVisibility':'hover','openSubmenusOnClick':true}");
        modes.put("legacy-false", "{'showSubmenuIcon':true,'submenuVisibility':'click','openSubmenusOnClick':false}");
        modes.put("bogus", "{'showSubmenuIcon':true,'submenuVisibility':'bogus'}");
        modes.put("sub", "{'core/isInsideSubmenu':true}");
        modes.put("sub-icon", "{'core/isInsideSubmenu':true,'showSubmenuIcon':true,'submenuVisibility':'hover'}");
        modes.put("sub-false", "{'core/isInsideSubmenu':false,'showSubmenuIcon':true}");
        modes.put("sub-1", "{'core/isInsideSubmenu':1}");
        modes.put("icon-s0", "{'showSubmenuIcon':'0','submenuVisibility':'hover'}");
        assertThat(contexts(PAGE_LIST, modes)).isEqualTo(expected(P_MODES));
        Map<String, String> others = new LinkedHashMap<>();
        others.put("sub-click", "{'core/isInsideSubmenu':true,'submenuVisibility':'click'}");
        others.put("legacy", "{'openSubmenusOnClick':true}");
        fixtures.trash(about);
        fixtures.trash(named.get("deep"));
        assertThat(contexts(PAGE_LIST, others)).isEqualTo(expected(P_VIS_SUB));
    }

    @Test
    void currentInNavigationContext() throws Exception {
        // the current page in each mode: aria-current on links only; the front page's home item
        PostSnapshot contact = create("contact", "Contact", 0, 1, "publish");
        PostSnapshot team = create("team", "Team", id(contact), 0, "publish");
        create("deep", "Deep", id(team), 0, "publish");
        option("show_on_front", "page");
        option("page_on_front", page("contact"));
        Map<String, String> modes = new LinkedHashMap<>();
        modes.put("hover-icon", "{'showSubmenuIcon':true,'submenuVisibility':'hover'}");
        modes.put("click-icon", "{'showSubmenuIcon':true,'submenuVisibility':'click'}");
        modes.put("always-icon", "{'showSubmenuIcon':true,'submenuVisibility':'always'}");
        modes.put("sub", "{'core/isInsideSubmenu':true}");
        assertThat(contexts(Optional.of(singular(team)), PAGE_LIST, modes)).isEqualTo(expected(P_MODES_CURRENT));
    }

    @Test
    void colours() throws Exception {
        // the wrapper takes the context's textColor (kebab case), else customTextColor, else style.color.text, and
        // the same for the background; nested items take the overlay colours, custom ones as an escaped style;
        // font sizes are not read
        PostSnapshot about = create("about", "About", 0, 0, "publish");
        PostSnapshot contact = create("contact", "Contact", 0, 1, "publish");
        create("team", "Team", id(contact), 0, "publish");
        Map<String, String> colours = new LinkedHashMap<>();
        colours.put("named", "'textColor':'base','backgroundColor':'contrast'");
        colours.put("custom", "'customTextColor':'#111111','customBackgroundColor':'#222222'");
        colours.put(
                "both",
                "'textColor':'base','customTextColor':'#111111','backgroundColor':'contrast',"
                        + "'customBackgroundColor':'#222222'");
        colours.put("style", "'style':{'color':{'text':'#333333','background':'#444444'}}");
        colours.put("overlay-named", "'overlayTextColor':'base','overlayBackgroundColor':'contrast'");
        colours.put("overlay-custom", "'customOverlayTextColor':'#555555','customOverlayBackgroundColor':'#666666'");
        colours.put(
                "overlay-both",
                "'overlayTextColor':'base','customOverlayTextColor':'#555555','overlayBackgroundColor':'contrast',"
                        + "'customOverlayBackgroundColor':'#666666'");
        colours.put(
                "all",
                "'textColor':'base','customBackgroundColor':'#222222','overlayTextColor':'accent-1',"
                        + "'customOverlayBackgroundColor':'#666666'");
        colours.put("fonts", "'fontSize':'large','customFontSize':20,'style':{'typography':{'fontSize':'30px'}}");
        colours.put("cfont", "'customFontSize':20");
        colours.put(
                "empty", "'textColor':'','customTextColor':'','overlayTextColor':'','customOverlayBackgroundColor':''");
        colours.put(
                "hostile",
                "'textColor':'a b\\\"c','customTextColor':'red;position:fixed','overlayBackgroundColor':"
                        + "'x\\\" onmouseover=\\\"y','customOverlayTextColor':'#1\\\"><script>'");
        colours.put(
                "sub-overlay",
                "'core/isInsideSubmenu':true,'overlayTextColor':'base','customOverlayBackgroundColor':'#666666',"
                        + "'textColor':'contrast'");
        Map<String, String> contexts = new LinkedHashMap<>();
        colours.forEach((key, value) ->
                contexts.put(key, "{" + value + ",'showSubmenuIcon':true,'submenuVisibility':'hover'}"));
        assertThat(contexts(PAGE_LIST, contexts)).isEqualTo(expected(P_COLOURS));
        fixtures.trash(about);
        assertThat(contexts(
                        PAGE_LIST,
                        Map.of(
                                "n",
                                "{'textColor':'base','overlayBackgroundColor':'contrast',"
                                        + "'customOverlayTextColor':'#555555'}")))
                .isEqualTo(expected(P_COLOURS_NOCTX));
    }

    @Test
    void coloursOfOtherShapes() throws Exception {
        // declarations in custom colours pass through the wrapper's CSS filter, and unfiltered into an item's style
        // attribute, escaped; null values; style next to custom colours; values of other types as PHP prints them
        PostSnapshot contact = create("contact", "Contact", 0, 1, "publish");
        create("team", "Team", id(contact), 0, "publish");
        Map<String, String> css = new LinkedHashMap<>();
        css.put("inject", "{'customTextColor':'red;position:fixed','customBackgroundColor':'url(javascript:x)'}");
        css.put("null-custom", "{'customTextColor':null,'customOverlayTextColor':null}");
        css.put("null-named", "{'textColor':null}");
        css.put(
                "style-and-custom",
                "{'customTextColor':'#111111','style':{'color':{'text':'#333333','background':'#444444'}},"
                        + "'customBackgroundColor':'#222222'}");
        css.put("style-and-named", "{'textColor':'base','style':{'color':{'text':'#333333'}}}");
        css.put("style-only-bg", "{'style':{'color':{'background':'#444444'}}}");
        css.put("style-null", "{'style':{'color':{'text':null}}}");
        css.put("style-str", "{'style':'x'}");
        css.put(
                "overlay-inject",
                "{'customOverlayTextColor':'red;position:fixed','customOverlayBackgroundColor':"
                        + "'#1\\\" onmouseover=\\\"y'}");
        css.put("overlay-style", "{'style':{'color':{'text':'#333333'}},'overlayTextColor':'base'}");
        css.put("kebab", "{'textColor':'Accent One','overlayBackgroundColor':'x<y'}");
        assertThat(contexts(PAGE_LIST, css)).isEqualTo(expected(P_CSS));
        Map<String, String> types = new LinkedHashMap<>();
        types.put(
                "num",
                "{'showSubmenuIcon':true,'textColor':5,'customBackgroundColor':7,'overlayTextColor':6,"
                        + "'customOverlayBackgroundColor':8}");
        types.put(
                "bool",
                "{'showSubmenuIcon':true,'textColor':true,'customBackgroundColor':true,'overlayTextColor':true,"
                        + "'customOverlayBackgroundColor':true}");
        types.put(
                "false", "{'showSubmenuIcon':true,'textColor':false,'customTextColor':false,'overlayTextColor':false}");
        types.put(
                "null",
                "{'showSubmenuIcon':true,'textColor':null,'overlayTextColor':null,'customOverlayTextColor':null}");
        types.put(
                "zero",
                "{'showSubmenuIcon':true,'textColor':'0','customBackgroundColor':'0','overlayTextColor':'0',"
                        + "'customOverlayBackgroundColor':'0'}");
        assertThat(contexts(PAGE_LIST, types)).isEqualTo(expected(P_COLOUR_TYPES));
        assertThat(inRequest(
                        Optional.empty(),
                        Optional.empty(),
                        scope -> contextHere(PAGE_LIST, "{'showSubmenuIcon':true,'customOverlayTextColor':['a']}")))
                .isEqualTo(expected(P_COLOUR_LIST4));
        fixtures.trash(named.get("team"));
        assertThat(inRequest(
                        Optional.empty(),
                        Optional.empty(),
                        scope -> contextHere(PAGE_LIST, "{'showSubmenuIcon':true,'customTextColor':['a']}")))
                .isEqualTo(expected(P_COLOUR_LIST3));
    }

    @Test
    void insideSubmenusAndLinks() throws Exception {
        // a submenu gives core/isInsideSubmenu: no wrapper, every item nested; a navigation link gives nothing, so
        // the list keeps its wrapper inside the link's submenu
        PostSnapshot contact = create("contact", "Contact", 0, 1, "publish");
        create("team", "Team", id(contact), 0, "publish");
        String submenu = "<!-- wp:navigation-submenu {\"label\":\"Pages\",\"url\":\"/p\"} -->" + PAGE_LIST
                + "<!-- /wp:navigation-submenu -->";
        String link = "<!-- wp:navigation-link {\"label\":\"L\",\"url\":\"/l\"} -->" + PAGE_LIST
                + "<!-- /wp:navigation-link -->";
        assertThat(render(Optional.empty(), submenu + link)).isEqualTo(expected(P_IN_SUBMENU));
        Map<String, String> contexts = new LinkedHashMap<>();
        contexts.put("hover", "{'showSubmenuIcon':true,'submenuVisibility':'hover','overlayTextColor':'base'}");
        contexts.put("click", "{'showSubmenuIcon':true,'submenuVisibility':'click'}");
        assertThat(contexts(submenu, contexts)).isEqualTo(expected(P_IN_SUBMENU_CTX));
    }

    @Test
    void parentPageIdInContexts() throws Exception {
        pages();
        Map<String, String> contexts = new LinkedHashMap<>();
        contexts.put("hover", "{'showSubmenuIcon':true,'submenuVisibility':'hover','overlayTextColor':'base'}");
        contexts.put("click", "{'showSubmenuIcon':true,'submenuVisibility':'click'}");
        contexts.put("sub", "{'core/isInsideSubmenu':true}");
        assertThat(contexts(parent(page("contact")), contexts)).isEqualTo(expected(P_PL_PARENT_CTX));
    }

    @Test
    void noPages() throws Exception {
        // no published page reached from the top level writes nothing, in every context
        assertThat(inRequest(
                        Optional.empty(),
                        Optional.empty(),
                        scope -> doBlocks(PAGE_LIST)
                                + "[ctx]"
                                + contextHere(PAGE_LIST, "{'showSubmenuIcon':true}")
                                + "[sub]"
                                + contextHere(PAGE_LIST, "{'core/isInsideSubmenu':true}")))
                .isEqualTo(expected(P_NONE));
        PostSnapshot secret = create("s", "S", 0, 0, "private");
        create("orphan", "orphan", id(secret), 0, "publish");
        assertThat(render(Optional.empty(), PAGE_LIST)).isEqualTo(expected(P_ONLY_PRIVATE));
    }

    @Test
    void supportsAndItems() throws Exception {
        // the block's own supports on the wrapper; page-list-item inner blocks are never rendered
        create("one", "One", 0, 0, "publish");
        String markup = "[0]<!-- wp:page-list {\"className\":\"c1 c2\",\"anchor\":\"anc\"} /-->"
                + "[1]<!-- wp:page-list {\"fontSize\":\"large\",\"style\":{\"typography\":{\"lineHeight\":\"2\"}}} /-->"
                + "[2]<!-- wp:page-list {\"textColor\":\"accent-1\",\"backgroundColor\":\"base\",\"style\":{\"color\":"
                + "{\"text\":\"#123456\"}}} /-->"
                + "[3]<!-- wp:page-list {\"isNested\":true} /-->[end]";
        assertThat(render(Optional.empty(), markup)).isEqualTo(expected(P_SUPPORTS));
        fixtures.trash(named.remove("one"));
        PostSnapshot contact = create("contact", "Contact", 0, 1, "publish");
        create("team", "Team", id(contact), 0, "publish");
        assertThat(render(
                        Optional.empty(),
                        "<!-- wp:page-list --><!-- wp:page-list-item {\"id\":5,\"label\":\"Ghost\",\"link\":\"/ghost\"}"
                                + " /--><!-- /wp:page-list -->"))
                .isEqualTo(expected(P_ITEMS));
    }

    @Test
    void theQueriedObject() throws Exception {
        // current is the queried object's id, whatever its kind (a term or an author with a page's id); its listed
        // parents are ancestors; nothing is marked for a queried object that is not a listed page, even when its
        // parents are listed
        pages();
        assertThat(render(Optional.of(term(page("team"))), PAGE_LIST)).isEqualTo(expected(P_ACTIVE_TERM));
        assertThat(render(Optional.of(singular(fixtures.create(PostFixtures.post("x", "")))), PAGE_LIST))
                .isEqualTo(expected(P_ACTIVE_POST));
        assertThat(render(Optional.of(singular(named.get("team"))), PAGE_LIST)).isEqualTo(expected(P_ACTIVE_TEAM));
        assertThat(render(Optional.of(administrator()), Optional.of(singular(named.get("hidden"))), PAGE_LIST))
                .isEqualTo(expected(P_ACTIVE_PRIVATE));
    }

    @Test
    void theQueriedObjectOutsideTheList() throws Exception {
        PostSnapshot contact = create("contact", "Contact", 0, 0, "publish");
        PostSnapshot team = create("team", "Team", id(contact), 0, "publish");
        PostSnapshot privatePage = create("priv", "Priv", id(contact), 0, "private");
        PostSnapshot privateKid = create("pkid", "Pkid", id(privatePage), 0, "publish");
        create("other", "Other", 0, 0, "publish");
        PostSnapshot child = fixtures.create(PostFixtures.post("child post", "").parent(id(team)));
        PostSnapshot attachment = new PostSnapshot(
                child.id(),
                child.site(),
                "attachment",
                "inherit",
                child.slug(),
                "att",
                "",
                "",
                child.author(),
                child.parent(),
                0,
                child.publishedAt(),
                child.createdAt(),
                child.modifiedAt(),
                "closed",
                "closed",
                "",
                false,
                child.guid(),
                Map.of(),
                child.version());
        assertThat(render(Optional.of(singular(attachment)), PAGE_LIST)).isEqualTo(expected(A_ATTACHMENT));
        assertThat(render(Optional.of(singular(child)), PAGE_LIST)).isEqualTo(expected(A_POST_CHILD));
        UserId admin = administrator();
        assertThat(render(Optional.of(admin), Optional.of(singular(privateKid)), PAGE_LIST))
                .isEqualTo(expected(A_PRIVATE_KID));
        assertThat(render(Optional.of(admin), Optional.of(singular(privatePage)), PAGE_LIST))
                .isEqualTo(expected(A_PRIVATE));
        assertThat(render(Optional.of(term(id(privateKid))), PAGE_LIST)).isEqualTo(expected(A_TERM_PRIVATE_KID));
    }

    @Test
    void anAuthorWithAPageId() throws Exception {
        PostSnapshot one = create("one", "One", 0, 0, "publish");
        create("kid", "Kid", id(one), 0, "publish");
        assertThat(render(Optional.of(author(id(one))), PAGE_LIST)).isEqualTo(expected(P_ACTIVE_AUTHOR));
    }

    @Test
    void anAuthorWithAChildPageId() throws Exception {
        PostSnapshot top = create("top", "Top", 0, 0, "publish");
        PostSnapshot one = create("one", "One", id(top), 0, "publish");
        assertThat(render(Optional.of(author(id(one))), PAGE_LIST)).isEqualTo(expected(P_ACTIVE_KID_AUTHOR));
    }

    @Test
    void loopsOfParents() throws Exception {
        // pages in a loop of parents, or their own parent, are never reached from the top level
        create("top", "Top", 0, 0, "publish");
        PostSnapshot a = create("a", "A", 0, 0, "publish");
        PostSnapshot b = create("b", "B", id(a), 0, "publish");
        PostSnapshot self = create("self", "Self", 0, 0, "publish");
        Jdbc.update(dataSource, "update qw_post set parent_id = ? where id = ?", id(b), id(a));
        Jdbc.update(dataSource, "update qw_post set parent_id = ? where id = ?", id(self), id(self));
        try {
            assertThat(render(Optional.empty(), PAGE_LIST)).isEqualTo(expected(A_LOOP));
        } finally {
            Jdbc.update(dataSource, "update qw_post set parent_id = null where id in (?, ?)", id(a), id(self));
        }
    }

    @Test
    void aViewedChainOfParents() throws Exception {
        PostSnapshot top = create("top", "Top", 0, 0, "publish");
        PostSnapshot self = create("self", "Self", id(top), 0, "publish");
        PostSnapshot kid = create("kid", "Kid", id(self), 0, "publish");
        assertThat(render(Optional.of(singular(kid)), PAGE_LIST)).isEqualTo(expected(A_LOOP_VIEW));
    }

    // ---- fixtures

    /**
     * About (order 0), Contact (1) with Team and Team's Deep, Secret (private, 2) with Hidden child, Draft (a
     * draft), a page titled with markup (3) and an untitled page (4).
     */
    private void pages() throws Exception {
        create("about", "About", 0, 0, "publish");
        PostSnapshot contact = create("contact", "Contact", 0, 1, "publish");
        PostSnapshot team = create("team", "Team", id(contact), 0, "publish");
        create("deep", "Deep", id(team), 0, "publish");
        PostSnapshot secret = create("secret", "Secret", 0, 2, "private");
        create("hidden", "Hidden child", id(secret), 0, "publish");
        create("draft", "Draft", 0, 0, "draft");
        stored("html", "A <em>\"quoted\"</em> & <script>x</script> page", 0, 3, "publish");
        name("untitled", fixtures.create(PostFixtures.page("", 0, 4, "publish").slug("untitled")));
    }

    private PostSnapshot create(String name, String title, long parent, int menuOrder, String status) throws Exception {
        return name(name, fixtures.create(PostFixtures.page(title, parent, menuOrder, status)));
    }

    /**
     * A page whose stored title is {@code title} as it is, as WordPress stores an administrator's title once its save
     * filters trimmed it; the title is written to the row directly, past QuarkWord's save filters.
     */
    private PostSnapshot stored(String name, String title, long parent, int menuOrder, String status) throws Exception {
        PostSnapshot page = create(name, "stored " + name, parent, menuOrder, status);
        Jdbc.update(dataSource, "update qw_post set title = ? where id = ?", title, id(page));
        return page;
    }

    private PostSnapshot name(String name, PostSnapshot page) {
        named.put(name, page);
        return page;
    }

    private long page(String name) {
        return id(named.get(name));
    }

    private static long id(PostSnapshot post) {
        return post.id().value();
    }

    /** {@code expected} with the home address and each named page's id in place of their placeholders. */
    private String expected(String expected) {
        String out = expected.replace(
                "{home}", CoreRenders.inRequest(scope -> links.home()).html());
        for (Map.Entry<String, PostSnapshot> page : named.entrySet()) {
            out = out.replace("{" + page.getKey() + "}", Long.toString(id(page.getValue())));
        }
        return out;
    }

    private static String parent(long id) {
        return "<!-- wp:page-list {\"parentPageID\":" + id + "} /-->";
    }

    /** Each cast's page list, its key in brackets first, then {@code [end]}. */
    private static String rawParents(Map<String, String> casts) {
        StringBuilder out = new StringBuilder();
        casts.forEach((key, value) -> out.append('[')
                .append(key)
                .append("]<!-- wp:page-list {\"parentPageID\":")
                .append(value)
                .append("} /-->"));
        return out.append("[end]").toString();
    }

    /** An administrator of the main site. */
    private UserId administrator() throws Exception {
        UserProfile admin = fixtures.user("Page List Admin", Optional.empty());
        fixtures.member(PostFixtures.MAIN, admin.id(), "administrator");
        return admin.id();
    }

    // ---- main queries

    private static MainQuery singular(PostSnapshot post) {
        return query(List.of(post), Set.of("is_page", "is_singular"), Optional.of(new Queried.Post(post)), post);
    }

    private static MainQuery front(PostSnapshot page) {
        return query(
                List.of(page),
                Set.of("is_front_page", "is_page", "is_singular"),
                Optional.of(new Queried.Post(page)),
                page);
    }

    private static MainQuery postsPage(PostSnapshot page) {
        return query(List.of(), Set.of("is_home"), Optional.of(new Queried.Post(page)), null);
    }

    private static MainQuery home() {
        return query(List.of(), Set.of("is_home", "is_front_page"), Optional.empty(), null);
    }

    private static MainQuery term(long id) {
        return query(
                List.of(),
                Set.of("is_category", "is_archive"),
                Optional.of(new Queried.Term(TermId.of(id), "category")),
                null);
    }

    private static MainQuery author(long id) {
        return query(
                List.of(), Set.of("is_author", "is_archive"), Optional.of(new Queried.Author(UserId.of(id))), null);
    }

    private static MainQuery query(
            List<PostSnapshot> posts, Set<String> conditionals, Optional<Queried> queried, PostSnapshot global) {
        return new MainQuery(
                posts,
                posts.size(),
                0,
                0,
                0,
                conditionals,
                queried,
                Map.of(),
                Optional.ofNullable(global),
                "/",
                Map.of());
    }

    // ---- rendering

    private String render(Optional<MainQuery> query, String markup) {
        return render(Optional.empty(), query, markup);
    }

    /** WordPress's {@code do_blocks(markup)} as {@code viewer} (a visitor when empty) under {@code query}. */
    private String render(Optional<UserId> viewer, Optional<MainQuery> query, String markup) {
        return inRequest(viewer, query, scope -> doBlocks(markup));
    }

    private String doBlocks(String markup) {
        StringBuilder out = new StringBuilder();
        for (Block block : WpBlocks.parse(markup)) {
            out.append(rendering.render(block, OptionalLong.empty()));
        }
        return out.toString();
    }

    private String contexts(String markup, Map<String, String> contexts) {
        return contexts(Optional.empty(), markup, contexts);
    }

    /** Each context of {@code contexts}, its key in brackets first, over {@code markup}, in one request. */
    private String contexts(Optional<MainQuery> query, String markup, Map<String, String> contexts) {
        return inRequest(Optional.empty(), query, scope -> {
            StringBuilder out = new StringBuilder();
            contexts.forEach(
                    (key, context) -> out.append('[').append(key).append(']').append(contextHere(markup, context)));
            return out.toString();
        });
    }

    /**
     * Each top-level block of {@code markup} rendered with {@code context} (JSON with ' for ") as the context a
     * navigation makes available to it, in the request already open; free text as it is.
     */
    private String contextHere(String markup, String context) {
        ObjectNode values;
        try {
            values = (ObjectNode) JSON.readTree(context.replace('\'', '"'));
        } catch (Exception e) {
            throw new IllegalArgumentException(context, e);
        }
        StringBuilder out = new StringBuilder();
        for (Block block : WpBlocks.parse(markup)) {
            out.append(block.name() == null ? block.innerHtml() : renders.render(block, values, true));
        }
        return out.toString();
    }

    private String inRequest(Optional<UserId> viewer, Optional<MainQuery> query, CoreRenders.Work work) {
        return CoreRenders.inRequest(scope -> {
                    viewer.ifPresent(user -> Arc.container()
                            .instance(CurrentIdentityAssociation.class)
                            .get()
                            .setIdentity(identity(user)));
                    query.ifPresent(queries::set);
                    return work.render(scope);
                })
                .html();
    }

    /** The identity a logged-in user's request has. */
    private static QuarkusSecurityIdentity identity(UserId user) {
        String subject = "user-" + user.value();
        return QuarkusSecurityIdentity.builder()
                .setPrincipal(new QuarkusPrincipal(subject))
                .addAttribute(QuarkWordPrincipal.ATTRIBUTE, new QuarkWordPrincipal(user, subject))
                .build();
    }

    // ---- options

    private void option(String name, String value) throws Exception {
        option(name, TextNode.valueOf(value));
    }

    private void option(String name, long value) throws Exception {
        option(name, IntNode.valueOf((int) value));
    }

    private void option(String name, JsonNode value) throws Exception {
        remember(name);
        sites.call(PostFixtures.MAIN, () -> system.call(() -> options.set(name, value)));
    }

    /** Stores {@code value} as the option's text as it is, without the save filters. */
    private void rawOption(String name, String value) {
        remember(name);
        Jdbc.update(dataSource, "delete from qw_option where site_id = 1 and name = ?", name);
        insertOption(name, TextNode.valueOf(value).toString());
    }

    /** Puts the main site's option {@code name} back as it was before the test, once the test ends. */
    private void remember(String name) {
        if (!remembered.add(name)) {
            return;
        }
        List<String> row =
                Jdbc.firstRow(dataSource, "select value from qw_option where site_id = 1 and name = ?", name);
        undo.add(() -> {
            remembered.remove(name);
            Jdbc.update(dataSource, "delete from qw_option where site_id = 1 and name = ?", name);
            if (row != null && !row.isEmpty()) {
                insertOption(name, row.get(0));
            }
        });
    }

    private void insertOption(String name, String json) {
        String value = TestDb.kind().equals("postgresql") ? "cast(? as json)" : "?";
        Jdbc.update(
                dataSource,
                "insert into qw_option (site_id, name, value, autoload) values (1, ?, " + value + ", true)",
                name,
                json);
    }

    // ---- WordPress's output

    /** WordPress's output. */
    private static final String P_TREE =
            "<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item menu-item-home\"><a class=\"wp"
                    + "-block-pages-list__item__link\" href=\"{home}/\">About</a></li><li class=\"wp-block-pages-list__item"
                    + " current-menu-ancestor has-child\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_"
                    + "id={contact}\">Contact</a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-"
                    + "pages-list__item current-menu-ancestor has-child \"><a class=\"wp-block-pages-list__item__link\" hr"
                    + "ef=\"{home}/?page_id={team}\">Team</a><ul class=\"wp-block-navigation__submenu-container\"><li class"
                    + "=\"wp-block-pages-list__item current-menu-item \"><a class=\"wp-block-pages-list__item__link\" href="
                    + "\"{home}/?page_id={deep}\" aria-current=\"page\">Deep</a></li></ul></li></ul></li><li class=\"wp-bloc"
                    + "k-pages-list__item\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={html}\">A <"
                    + "em>\"quoted\"</em> &amp; x page</a></li><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-p"
                    + "ages-list__item__link\" href=\"{home}/?page_id={untitled}\">(no title)</a></li></ul>";

    /** WordPress's output. */
    private static final String P_TREE_HOME =
            "<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item current-menu-item menu-item-"
                    + "home\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/\" aria-current=\"page\">About</a></l"
                    + "i><li class=\"wp-block-pages-list__item has-child\"><a class=\"wp-block-pages-list__item__link\" hre"
                    + "f=\"{home}/?page_id={contact}\">Contact</a><ul class=\"wp-block-navigation__submenu-container\"><li "
                    + "class=\"wp-block-pages-list__item has-child \"><a class=\"wp-block-pages-list__item__link\" href=\"{h"
                    + "ome}/?page_id={team}\">Team</a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-b"
                    + "lock-pages-list__item \"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={deep}\""
                    + ">Deep</a></li></ul></li></ul></li><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages"
                    + "-list__item__link\" href=\"{home}/?page_id={html}\">A <em>\"quoted\"</em> &amp; x page</a></li><li cl"
                    + "ass=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id"
                    + "={untitled}\">(no title)</a></li></ul>";

    /** WordPress's output. */
    private static final String P_POSTS_PAGE =
            "<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item menu-item-home\"><a class=\"wp"
                    + "-block-pages-list__item__link\" href=\"{home}/\">About</a></li><li class=\"wp-block-pages-list__item"
                    + " current-menu-ancestor has-child\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_"
                    + "id={contact}\">Contact</a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-"
                    + "pages-list__item current-menu-item has-child \"><a class=\"wp-block-pages-list__item__link\" href=\""
                    + "{home}/?page_id={team}\" aria-current=\"page\">Team</a><ul class=\"wp-block-navigation__submenu-cont"
                    + "ainer\"><li class=\"wp-block-pages-list__item \"><a class=\"wp-block-pages-list__item__link\" href=\"{"
                    + "home}/?page_id={deep}\">Deep</a></li></ul></li></ul></li><li class=\"wp-block-pages-list__item\"><a"
                    + " class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={html}\">A <em>\"quoted\"</em> &amp;"
                    + " x page</a></li><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-list__item__link\""
                    + " href=\"{home}/?page_id={untitled}\">(no title)</a></li></ul>";

    /** WordPress's output. */
    private static final String P_FRONT_POSTS =
            "<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item menu-item-home\"><a class=\"wp"
                    + "-block-pages-list__item__link\" href=\"{home}/?page_id={about}\">About</a></li><li class=\"wp-block-"
                    + "pages-list__item has-child\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={co"
                    + "ntact}\">Contact</a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-"
                    + "list__item has-child \"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={team}\">"
                    + "Team</a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item "
                    + "\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={deep}\">Deep</a></li></ul></l"
                    + "i></ul></li><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-list__item__link\" hre"
                    + "f=\"{home}/?page_id={html}\">A <em>\"quoted\"</em> &amp; x page</a></li><li class=\"wp-block-pages-li"
                    + "st__item\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={untitled}\">(no title"
                    + ")</a></li></ul>";

    /** WordPress's output. */
    private static final String P_NO_QUERY =
            "<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-li"
                    + "st__item__link\" href=\"{home}/?page_id={about}\">About</a></li><li class=\"wp-block-pages-list__ite"
                    + "m has-child\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={contact}\">Contact"
                    + "</a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item has-"
                    + "child \"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={team}\">Team</a><ul cla"
                    + "ss=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item \"><a class=\"wp-"
                    + "block-pages-list__item__link\" href=\"{home}/?page_id={deep}\">Deep</a></li></ul></li></ul></li><li"
                    + " class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page"
                    + "_id={html}\">A <em>\"quoted\"</em> &amp; x page</a></li><li class=\"wp-block-pages-list__item\"><a cl"
                    + "ass=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={untitled}\">(no title)</a></li></ul>";

    /** WordPress's output. */
    private static final String P_ORDER =
            "<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-li"
                    + "st__item__link\" href=\"{home}/?page_id={neg}\">Zed</a></li><li class=\"wp-block-pages-list__item ha"
                    + "s-child\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={a}\">Apple</a><ul clas"
                    + "s=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item \"><a class=\"wp-b"
                    + "lock-pages-list__item__link\" href=\"{home}/?page_id={kid2}\">A kid</a></li><li class=\"wp-block-pag"
                    + "es-list__item \"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={kid1}\">b kid</"
                    + "a></li></ul></li><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-list__item__link"
                    + "\" href=\"{home}/?page_id={b}\">banana</a></li><li class=\"wp-block-pages-list__item\"><a class=\"wp-b"
                    + "lock-pages-list__item__link\" href=\"{home}/?page_id={c}\">cherry</a></li><li class=\"wp-block-pages"
                    + "-list__item\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={sp}\">(no title)</"
                    + "a></li><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-list__item__link\" href=\"{h"
                    + "ome}/?page_id={zero}\">(no title)</a></li><li class=\"wp-block-pages-list__item\"><a class=\"wp-bloc"
                    + "k-pages-list__item__link\" href=\"{home}/?page_id={pw}\">Locked</a></li><li class=\"wp-block-pages-l"
                    + "ist__item\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={m9}\">Nine</a></li><"
                    + "/ul>";

    /** WordPress's output. */
    private static final String P_STATUSES =
            "<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item has-child\"><a class=\"wp-bloc"
                    + "k-pages-list__item__link\" href=\"{home}/?page_id={top}\">Top</a><ul class=\"wp-block-navigation__su"
                    + "bmenu-container\"><li class=\"wp-block-pages-list__item \"><a class=\"wp-block-pages-list__item__lin"
                    + "k\" href=\"{home}/?page_id={topk}\">top kid</a></li></ul></li></ul>";

    /** WordPress's output. */
    private static final String P_STATUSES_ADMIN =
            "<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-li"
                    + "st__item__link\" href=\"{home}/?page_id={top}\">Top</a></li></ul>";

    /** WordPress's output. */
    private static final String P_TITLES =
            "<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-li"
                    + "st__item__link\" href=\"{home}/?page_id={t1}\">Tom's \"page\" -- &amp; more</a></li><li class=\"wp-blo"
                    + "ck-pages-list__item\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={t2}\"><b>B"
                    + "old</b> alert(1)<img src=\"x\"> &amp; &lt;x&gt;</a></li><li class=\"wp-block-pages-list__item\"><a c"
                    + "lass=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={t3}\">ab</a></li><li class=\"wp-bloc"
                    + "k-pages-list__item\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={t4}\">\"&gt;"
                    + "</a></li><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-list__item__link\" href=\""
                    + "{home}/?page_id={t5}\">line\nbreak\ttab</a></li></ul>";

    /** WordPress's output. */
    private static final String P_TITLES2 =
            "<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-li"
                    + "st__item__link\" href=\"{home}/?page_id={tab}\">(no title)</a></li><li class=\"wp-block-pages-list__"
                    + "item\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={nl}\">(no title)</a></li>"
                    + "<li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?p"
                    + "age_id={emptyb}\"><b></b></a></li><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-"
                    + "list__item__link\" href=\"{home}/?page_id={script}\">x</a></li><li class=\"wp-block-pages-list__item"
                    + "\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={scriptonly}\"></a></li><li cl"
                    + "ass=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id"
                    + "={img}\"><img src=\"x\"></a></li><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-lis"
                    + "t__item__link\" href=\"{home}/?page_id={nbsp}\">&nbsp;</a></li><li class=\"wp-block-pages-list__item"
                    + "\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={sp0}\">(no title)</a></li><li"
                    + " class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page"
                    + "_id={padx}\">x</a></li><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-list__item_"
                    + "_link\" href=\"{home}/?page_id={z0}\">00</a></li><li class=\"wp-block-pages-list__item\"><a class=\"wp"
                    + "-block-pages-list__item__link\" href=\"{home}/?page_id={nul}\">(no title)</a></li><li class=\"wp-blo"
                    + "ck-pages-list__item\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={ent}\">&am"
                    + "p;</a></li></ul>";

    /** WordPress's output. */
    private static final String P_TITLES2_CTX =
            "[hover]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item has-child wp-block-na"
                    + "vigation-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation"
                    + "-item__content\" href=\"{home}/?page_id={tab}\">(no title)</a><button aria-label=\"(no title) submen"
                    + "u\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\""
                    + "false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\""
                    + "none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1"
                    + ".5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block"
                    + "-pages-list__item wp-block-navigation-item open-on-hover-click \"><a class=\"wp-block-pages-list__"
                    + "item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={tabk}\">k</a></li></ul></li>"
                    + "<li class=\"wp-block-pages-list__item has-child wp-block-navigation-item open-on-hover-click\"><a "
                    + "class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id="
                    + "{emptyb}\"><b></b></a><button aria-label=\" submenu\" class=\"wp-block-navigation__submenu-icon wp-b"
                    + "lock-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" w"
                    + "idth=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path"
                    + " d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-na"
                    + "vigation__submenu-container\"><li class=\"wp-block-pages-list__item wp-block-navigation-item open-"
                    + "on-hover-click \"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" hr"
                    + "ef=\"{home}/?page_id={emptybk}\">k</a></li></ul></li><li class=\"wp-block-pages-list__item has-chil"
                    + "d wp-block-navigation-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp-blo"
                    + "ck-navigation-item__content\" href=\"{home}/?page_id={script}\">x</a><button aria-label=\" submenu\" "
                    + "class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"fal"
                    + "se\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"non"
                    + "e\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\""
                    + "></path></svg></button><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pa"
                    + "ges-list__item wp-block-navigation-item open-on-hover-click \"><a class=\"wp-block-pages-list__ite"
                    + "m__link wp-block-navigation-item__content\" href=\"{home}/?page_id={scriptk}\">k</a></li></ul></li>"
                    + "<li class=\"wp-block-pages-list__item has-child wp-block-navigation-item open-on-hover-click\"><a "
                    + "class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id="
                    + "{nbsp}\">&nbsp;</a><button aria-label=\"&nbsp; submenu\" class=\"wp-block-navigation__submenu-icon w"
                    + "p-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg"
                    + "\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><p"
                    + "ath d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block"
                    + "-navigation__submenu-container\"><li class=\"wp-block-pages-list__item wp-block-navigation-item op"
                    + "en-on-hover-click \"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\""
                    + " href=\"{home}/?page_id={nbspk}\">k</a></li></ul></li><li class=\"wp-block-pages-list__item has-chi"
                    + "ld wp-block-navigation-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp-bl"
                    + "ock-navigation-item__content\" href=\"{home}/?page_id={padx}\">x</a><button aria-label=\"x submenu\" "
                    + "class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"fal"
                    + "se\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"non"
                    + "e\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\""
                    + "></path></svg></button><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pa"
                    + "ges-list__item wp-block-navigation-item open-on-hover-click \"><a class=\"wp-block-pages-list__ite"
                    + "m__link wp-block-navigation-item__content\" href=\"{home}/?page_id={padxk}\">k</a></li></ul></li><l"
                    + "i class=\"wp-block-pages-list__item has-child wp-block-navigation-item open-on-hover-click\"><a cl"
                    + "ass=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={e"
                    + "nt}\">a &amp; b &lt;c&gt; &quot;</a><button aria-label=\"a &amp; b &lt;c&gt; &quot; submenu\" class"
                    + "=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><"
                    + "svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" ar"
                    + "ia-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></pa"
                    + "th></svg></button><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-l"
                    + "ist__item wp-block-navigation-item open-on-hover-click \"><a class=\"wp-block-pages-list__item__li"
                    + "nk wp-block-navigation-item__content\" href=\"{home}/?page_id={entk}\">k</a></li></ul></li><li clas"
                    + "s=\"wp-block-pages-list__item has-child wp-block-navigation-item open-on-hover-click\"><a class=\"w"
                    + "p-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={lt}\">a "
                    + "<b> c</a><button aria-label=\"a &lt; b &gt; c submenu\" class=\"wp-block-navigation__submenu-icon w"
                    + "p-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg"
                    + "\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><p"
                    + "ath d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block"
                    + "-navigation__submenu-container\"><li class=\"wp-block-pages-list__item wp-block-navigation-item op"
                    + "en-on-hover-click \"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\""
                    + " href=\"{home}/?page_id={ltk}\">k</a></li></ul></li><li class=\"wp-block-pages-list__item has-child"
                    + " wp-block-navigation-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp-bloc"
                    + "k-navigation-item__content\" href=\"{home}/?page_id={style}\">st</a><button aria-label=\"t submenu\" "
                    + "class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"fal"
                    + "se\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"non"
                    + "e\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\""
                    + "></path></svg></button><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pa"
                    + "ges-list__item wp-block-navigation-item open-on-hover-click \"><a class=\"wp-block-pages-list__ite"
                    + "m__link wp-block-navigation-item__content\" href=\"{home}/?page_id={stylek}\">k</a></li></ul></li><"
                    + "/ul>"
                    + "[click]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item has-child wp-block-na"
                    + "vigation-item open-on-click\"><button aria-label=\"(no title) submenu\" class=\" wp-block-navigation"
                    + "-item__content wp-block-navigation-submenu__toggle\" aria-expanded=\"false\">(no title)</button><sp"
                    + "an class=\"wp-block-page-list__submenu-icon wp-block-navigation__submenu-icon\"><svg xmlns=\"http:/"
                    + "/www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" "
                    + "focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></span><"
                    + "ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item wp-block-"
                    + "navigation-item open-on-click \"><a class=\"wp-block-pages-list__item__link wp-block-navigation-it"
                    + "em__content\" href=\"{home}/?page_id={tabk}\">k</a></li></ul></li><li class=\"wp-block-pages-list__i"
                    + "tem has-child wp-block-navigation-item open-on-click\"><button aria-label=\" submenu\" class=\" wp-b"
                    + "lock-navigation-item__content wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><b></b>"
                    + "</button><span class=\"wp-block-page-list__submenu-icon wp-block-navigation__submenu-icon\"><svg x"
                    + "mlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hi"
                    + "dden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></"
                    + "svg></span><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__it"
                    + "em wp-block-navigation-item open-on-click \"><a class=\"wp-block-pages-list__item__link wp-block-n"
                    + "avigation-item__content\" href=\"{home}/?page_id={emptybk}\">k</a></li></ul></li><li class=\"wp-bloc"
                    + "k-pages-list__item has-child wp-block-navigation-item open-on-click\"><button aria-label=\" submen"
                    + "u\" class=\" wp-block-navigation-item__content wp-block-navigation-submenu__toggle\" aria-expanded="
                    + "\"false\">x</button><span class=\"wp-block-page-list__submenu-icon wp-block-navigation__submenu-ico"
                    + "n\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none"
                    + "\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\">"
                    + "</path></svg></span><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages"
                    + "-list__item wp-block-navigation-item open-on-click \"><a class=\"wp-block-pages-list__item__link w"
                    + "p-block-navigation-item__content\" href=\"{home}/?page_id={scriptk}\">k</a></li></ul></li><li class"
                    + "=\"wp-block-pages-list__item has-child wp-block-navigation-item open-on-click\"><button aria-label"
                    + "=\"&nbsp; submenu\" class=\" wp-block-navigation-item__content wp-block-navigation-submenu__toggle\""
                    + " aria-expanded=\"false\">&nbsp;</button><span class=\"wp-block-page-list__submenu-icon wp-block-nav"
                    + "igation__submenu-icon\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0"
                    + " 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\""
                    + " stroke-width=\"1.5\"></path></svg></span><ul class=\"wp-block-navigation__submenu-container\"><li c"
                    + "lass=\"wp-block-pages-list__item wp-block-navigation-item open-on-click \"><a class=\"wp-block-page"
                    + "s-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={nbspk}\">k</a></li><"
                    + "/ul></li><li class=\"wp-block-pages-list__item has-child wp-block-navigation-item open-on-click\">"
                    + "<button aria-label=\"x submenu\" class=\" wp-block-navigation-item__content wp-block-navigation-sub"
                    + "menu__toggle\" aria-expanded=\"false\">x</button><span class=\"wp-block-page-list__submenu-icon wp-b"
                    + "lock-navigation__submenu-icon\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" vi"
                    + "ewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8"
                    + "L10.5 4\" stroke-width=\"1.5\"></path></svg></span><ul class=\"wp-block-navigation__submenu-containe"
                    + "r\"><li class=\"wp-block-pages-list__item wp-block-navigation-item open-on-click \"><a class=\"wp-bl"
                    + "ock-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={padxk}\">k</"
                    + "a></li></ul></li><li class=\"wp-block-pages-list__item has-child wp-block-navigation-item open-on"
                    + "-click\"><button aria-label=\"a &amp; b &lt;c&gt; &quot; submenu\" class=\" wp-block-navigation-item"
                    + "__content wp-block-navigation-submenu__toggle\" aria-expanded=\"false\">a &amp; b &lt;c&gt; &quot;<"
                    + "/button><span class=\"wp-block-page-list__submenu-icon wp-block-navigation__submenu-icon\"><svg xm"
                    + "lns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hid"
                    + "den=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></s"
                    + "vg></span><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__ite"
                    + "m wp-block-navigation-item open-on-click \"><a class=\"wp-block-pages-list__item__link wp-block-na"
                    + "vigation-item__content\" href=\"{home}/?page_id={entk}\">k</a></li></ul></li><li class=\"wp-block-pa"
                    + "ges-list__item has-child wp-block-navigation-item open-on-click\"><button aria-label=\"a &lt; b &g"
                    + "t; c submenu\" class=\" wp-block-navigation-item__content wp-block-navigation-submenu__toggle\" ari"
                    + "a-expanded=\"false\">a <b> c</button><span class=\"wp-block-page-list__submenu-icon wp-block-naviga"
                    + "tion__submenu-icon\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 "
                    + "12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" st"
                    + "roke-width=\"1.5\"></path></svg></span><ul class=\"wp-block-navigation__submenu-container\"><li clas"
                    + "s=\"wp-block-pages-list__item wp-block-navigation-item open-on-click \"><a class=\"wp-block-pages-l"
                    + "ist__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={ltk}\">k</a></li></ul><"
                    + "/li><li class=\"wp-block-pages-list__item has-child wp-block-navigation-item open-on-click\"><butt"
                    + "on aria-label=\"t submenu\" class=\" wp-block-navigation-item__content wp-block-navigation-submenu_"
                    + "_toggle\" aria-expanded=\"false\">st</button><span class=\"wp-block-page-list__submenu-icon wp-block"
                    + "-navigation__submenu-icon\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBo"
                    + "x=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10."
                    + "5 4\" stroke-width=\"1.5\"></path></svg></span><ul class=\"wp-block-navigation__submenu-container\"><"
                    + "li class=\"wp-block-pages-list__item wp-block-navigation-item open-on-click \"><a class=\"wp-block-"
                    + "pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={stylek}\">k</a><"
                    + "/li></ul></li></ul>";

    /** WordPress's output. */
    private static final String P_PARENT =
            "[0]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item has-child\"><a class=\"wp-b"
                    + "lock-pages-list__item__link\" href=\"{home}/?page_id={team}\">Team</a><ul class=\"wp-block-navigatio"
                    + "n__submenu-container\"><li class=\"wp-block-pages-list__item \"><a class=\"wp-block-pages-list__item"
                    + "__link\" href=\"{home}/?page_id={deep}\">Deep</a></li></ul></li></ul>"
                    + "[1]"
                    + "[2]"
                    + "[3]"
                    + "[4]"
                    + "[5]"
                    + "[6]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages"
                    + "-list__item__link\" href=\"{home}/?page_id={about}\">About</a></li><li class=\"wp-block-pages-list__"
                    + "item has-child\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={contact}\">Cont"
                    + "act</a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item h"
                    + "as-child \"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={team}\">Team</a><ul "
                    + "class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item \"><a class=\""
                    + "wp-block-pages-list__item__link\" href=\"{home}/?page_id={deep}\">Deep</a></li></ul></li></ul></li>"
                    + "<li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?p"
                    + "age_id={html}\">A <em>\"quoted\"</em> &amp; x page</a></li><li class=\"wp-block-pages-list__item\"><a"
                    + " class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={untitled}\">(no title)</a></li></"
                    + "ul>"
                    + "[end]";

    /** WordPress's output. */
    private static final String P_PARENT_CASTS =
            "[c37]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pag"
                    + "es-list__item__link\" href=\"{home}/?page_id={about}\">About</a></li><li class=\"wp-block-pages-list"
                    + "__item has-child\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={contact}\">Co"
                    + "ntact</a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item"
                    + " has-child \"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={team}\">Team</a><u"
                    + "l class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item \"><a class"
                    + "=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={deep}\">Deep</a></li></ul></li></ul></l"
                    + "i><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/"
                    + "?page_id={html}\">A <em>\"quoted\"</em> &amp; x page</a></li><li class=\"wp-block-pages-list__item\">"
                    + "<a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={untitled}\">(no title)</a></li>"
                    + "</ul>"
                    + "[cs]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item has-child\"><a class=\"wp-"
                    + "block-pages-list__item__link\" href=\"{home}/?page_id={team}\">Team</a><ul class=\"wp-block-navigati"
                    + "on__submenu-container\"><li class=\"wp-block-pages-list__item \"><a class=\"wp-block-pages-list__ite"
                    + "m__link\" href=\"{home}/?page_id={deep}\">Deep</a></li></ul></li></ul>"
                    + "[csp]"
                    + "[cabc]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pa"
                    + "ges-list__item__link\" href=\"{home}/?page_id={about}\">About</a></li><li class=\"wp-block-pages-lis"
                    + "t__item has-child\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={contact}\">C"
                    + "ontact</a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__ite"
                    + "m has-child \"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={team}\">Team</a><"
                    + "ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item \"><a clas"
                    + "s=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={deep}\">Deep</a></li></ul></li></ul></"
                    + "li><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}"
                    + "/?page_id={html}\">A <em>\"quoted\"</em> &amp; x page</a></li><li class=\"wp-block-pages-list__item\""
                    + "><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={untitled}\">(no title)</a></li"
                    + "></ul>"
                    + "[cf]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-page"
                    + "s-list__item__link\" href=\"{home}/?page_id={about}\">About</a></li><li class=\"wp-block-pages-list_"
                    + "_item has-child\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={contact}\">Con"
                    + "tact</a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item "
                    + "has-child \"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={team}\">Team</a><ul"
                    + " class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item \"><a class="
                    + "\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={deep}\">Deep</a></li></ul></li></ul></li"
                    + "><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?"
                    + "page_id={html}\">A <em>\"quoted\"</em> &amp; x page</a></li><li class=\"wp-block-pages-list__item\"><"
                    + "a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={untitled}\">(no title)</a></li><"
                    + "/ul>"
                    + "[e1]"
                    + "[neg0]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pa"
                    + "ges-list__item__link\" href=\"{home}/?page_id={about}\">About</a></li><li class=\"wp-block-pages-lis"
                    + "t__item has-child\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={contact}\">C"
                    + "ontact</a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__ite"
                    + "m has-child \"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={team}\">Team</a><"
                    + "ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item \"><a clas"
                    + "s=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={deep}\">Deep</a></li></ul></li></ul></"
                    + "li><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}"
                    + "/?page_id={html}\">A <em>\"quoted\"</em> &amp; x page</a></li><li class=\"wp-block-pages-list__item\""
                    + "><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={untitled}\">(no title)</a></li"
                    + "></ul>"
                    + "[sneg0]"
                    + "[big]"
                    + "[big1]"
                    + "[inf]"
                    + "[true]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pa"
                    + "ges-list__item__link\" href=\"{home}/?page_id={about}\">About</a></li><li class=\"wp-block-pages-lis"
                    + "t__item has-child\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={contact}\">C"
                    + "ontact</a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__ite"
                    + "m has-child \"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={team}\">Team</a><"
                    + "ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item \"><a clas"
                    + "s=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={deep}\">Deep</a></li></ul></li></ul></"
                    + "li><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}"
                    + "/?page_id={html}\">A <em>\"quoted\"</em> &amp; x page</a></li><li class=\"wp-block-pages-list__item\""
                    + "><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={untitled}\">(no title)</a></li"
                    + "></ul>"
                    + "[false]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-p"
                    + "ages-list__item__link\" href=\"{home}/?page_id={about}\">About</a></li><li class=\"wp-block-pages-li"
                    + "st__item has-child\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={contact}\">"
                    + "Contact</a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__it"
                    + "em has-child \"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={team}\">Team</a>"
                    + "<ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item \"><a cla"
                    + "ss=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={deep}\">Deep</a></li></ul></li></ul><"
                    + "/li><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-list__item__link\" href=\"{home"
                    + "}/?page_id={html}\">A <em>\"quoted\"</em> &amp; x page</a></li><li class=\"wp-block-pages-list__item"
                    + "\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={untitled}\">(no title)</a></l"
                    + "i></ul>"
                    + "[list]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pa"
                    + "ges-list__item__link\" href=\"{home}/?page_id={about}\">About</a></li><li class=\"wp-block-pages-lis"
                    + "t__item has-child\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={contact}\">C"
                    + "ontact</a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__ite"
                    + "m has-child \"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={team}\">Team</a><"
                    + "ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item \"><a clas"
                    + "s=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={deep}\">Deep</a></li></ul></li></ul></"
                    + "li><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}"
                    + "/?page_id={html}\">A <em>\"quoted\"</em> &amp; x page</a></li><li class=\"wp-block-pages-list__item\""
                    + "><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={untitled}\">(no title)</a></li"
                    + "></ul>"
                    + "[obj]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pag"
                    + "es-list__item__link\" href=\"{home}/?page_id={about}\">About</a></li><li class=\"wp-block-pages-list"
                    + "__item has-child\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={contact}\">Co"
                    + "ntact</a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item"
                    + " has-child \"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={team}\">Team</a><u"
                    + "l class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item \"><a class"
                    + "=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={deep}\">Deep</a></li></ul></li></ul></l"
                    + "i><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/"
                    + "?page_id={html}\">A <em>\"quoted\"</em> &amp; x page</a></li><li class=\"wp-block-pages-list__item\">"
                    + "<a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={untitled}\">(no title)</a></li>"
                    + "</ul>"
                    + "[null]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pa"
                    + "ges-list__item__link\" href=\"{home}/?page_id={about}\">About</a></li><li class=\"wp-block-pages-lis"
                    + "t__item has-child\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={contact}\">C"
                    + "ontact</a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__ite"
                    + "m has-child \"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={team}\">Team</a><"
                    + "ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item \"><a clas"
                    + "s=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={deep}\">Deep</a></li></ul></li></ul></"
                    + "li><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}"
                    + "/?page_id={html}\">A <em>\"quoted\"</em> &amp; x page</a></li><li class=\"wp-block-pages-list__item\""
                    + "><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={untitled}\">(no title)</a></li"
                    + "></ul>"
                    + "[neg]"
                    + "[nul]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pag"
                    + "es-list__item__link\" href=\"{home}/?page_id={about}\">About</a></li><li class=\"wp-block-pages-list"
                    + "__item has-child\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={contact}\">Co"
                    + "ntact</a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item"
                    + " has-child \"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={team}\">Team</a><u"
                    + "l class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item \"><a class"
                    + "=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={deep}\">Deep</a></li></ul></li></ul></l"
                    + "i><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/"
                    + "?page_id={html}\">A <em>\"quoted\"</em> &amp; x page</a></li><li class=\"wp-block-pages-list__item\">"
                    + "<a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={untitled}\">(no title)</a></li>"
                    + "</ul>"
                    + "[end]";

    /** WordPress's output. */
    private static final String P_PARENT_CASTS2 =
            "[f0]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item has-child\"><a class=\"wp-"
                    + "block-pages-list__item__link\" href=\"{home}/?page_id={team}\">Team</a><ul class=\"wp-block-navigati"
                    + "on__submenu-container\"><li class=\"wp-block-pages-list__item \"><a class=\"wp-block-pages-list__ite"
                    + "m__link\" href=\"{home}/?page_id={deep}\">Deep</a></li></ul></li></ul>"
                    + "[fe]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item has-child\"><a class=\"wp-"
                    + "block-pages-list__item__link\" href=\"{home}/?page_id={team}\">Team</a><ul class=\"wp-block-navigati"
                    + "on__submenu-container\"><li class=\"wp-block-pages-list__item \"><a class=\"wp-block-pages-list__ite"
                    + "m__link\" href=\"{home}/?page_id={deep}\">Deep</a></li></ul></li></ul>"
                    + "[s0]"
                    + "[sz]"
                    + "[splus]"
                    + "[sf]"
                    + "[sempty]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-"
                    + "pages-list__item__link\" href=\"{home}/?page_id={about}\">About</a></li><li class=\"wp-block-pages-l"
                    + "ist__item has-child\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={contact}\""
                    + ">Contact</a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__i"
                    + "tem has-child \"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={team}\">Team</a"
                    + "><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item \"><a cl"
                    + "ass=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={deep}\">Deep</a></li></ul></li></ul>"
                    + "</li><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-list__item__link\" href=\"{hom"
                    + "e}/?page_id={html}\">A <em>\"quoted\"</em> &amp; x page</a></li><li class=\"wp-block-pages-list__ite"
                    + "m\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={untitled}\">(no title)</a></"
                    + "li></ul>"
                    + "[team]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pa"
                    + "ges-list__item__link\" href=\"{home}/?page_id={deep}\">Deep</a></li></ul>"
                    + "[deep]"
                    + "[sneg1]"
                    + "[fz]"
                    + "[fneg0]"
                    + "[end]";

    /** WordPress's output. */
    private static final String P_MODES =
            "[hover-icon]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item wp-block-navigat"
                    + "ion-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item"
                    + "__content\" href=\"{home}/?page_id={about}\">About</a></li><li class=\"wp-block-pages-list__item has"
                    + "-child wp-block-navigation-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link w"
                    + "p-block-navigation-item__content\" href=\"{home}/?page_id={contact}\">Contact</a><button aria-label"
                    + "=\"Contact submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\""
                    + " aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0"
                    + " 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\""
                    + " stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container\"><li"
                    + " class=\"wp-block-pages-list__item has-child wp-block-navigation-item open-on-hover-click \"><a cl"
                    + "ass=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={t"
                    + "eam}\">Team</a><button aria-label=\"Team submenu\" class=\"wp-block-navigation__submenu-icon wp-bloc"
                    + "k-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" widt"
                    + "h=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d="
                    + "\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navig"
                    + "ation__submenu-container\"><li class=\"wp-block-pages-list__item wp-block-navigation-item open-on-"
                    + "hover-click \"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href="
                    + "\"{home}/?page_id={deep}\">Deep</a></li></ul></li></ul></li></ul>"
                    + "[hover-noicon]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item wp-block-navig"
                    + "ation-item\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{"
                    + "home}/?page_id={about}\">About</a></li><li class=\"wp-block-pages-list__item has-child wp-block-na"
                    + "vigation-item\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href"
                    + "=\"{home}/?page_id={contact}\">Contact</a><ul class=\"wp-block-navigation__submenu-container\"><li c"
                    + "lass=\"wp-block-pages-list__item has-child wp-block-navigation-item \"><a class=\"wp-block-pages-li"
                    + "st__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={team}\">Team</a><ul clas"
                    + "s=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item wp-block-navigat"
                    + "ion-item \"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{h"
                    + "ome}/?page_id={deep}\">Deep</a></li></ul></li></ul></li></ul>"
                    + "[click-icon]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item wp-block-navigat"
                    + "ion-item open-on-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__cont"
                    + "ent\" href=\"{home}/?page_id={about}\">About</a></li><li class=\"wp-block-pages-list__item has-child"
                    + " wp-block-navigation-item open-on-click\"><button aria-label=\"Contact submenu\" class=\" wp-block-n"
                    + "avigation-item__content wp-block-navigation-submenu__toggle\" aria-expanded=\"false\">Contact</butt"
                    + "on><span class=\"wp-block-page-list__submenu-icon wp-block-navigation__submenu-icon\"><svg xmlns=\""
                    + "http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\""
                    + "true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></"
                    + "span><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item has"
                    + "-child wp-block-navigation-item open-on-click \"><button aria-label=\"Team submenu\" class=\" wp-blo"
                    + "ck-navigation-item__content wp-block-navigation-submenu__toggle\" aria-expanded=\"false\">Team</but"
                    + "ton><span class=\"wp-block-page-list__submenu-icon wp-block-navigation__submenu-icon\"><svg xmlns="
                    + "\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden="
                    + "\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg><"
                    + "/span><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item wp"
                    + "-block-navigation-item open-on-click \"><a class=\"wp-block-pages-list__item__link wp-block-naviga"
                    + "tion-item__content\" href=\"{home}/?page_id={deep}\">Deep</a></li></ul></li></ul></li></ul>"
                    + "[click-noicon]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item wp-block-navig"
                    + "ation-item open-on-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__co"
                    + "ntent\" href=\"{home}/?page_id={about}\">About</a></li><li class=\"wp-block-pages-list__item has-chi"
                    + "ld wp-block-navigation-item open-on-click\"><button aria-label=\"Contact submenu\" class=\" wp-block"
                    + "-navigation-item__content wp-block-navigation-submenu__toggle\" aria-expanded=\"false\">Contact</bu"
                    + "tton><span class=\"wp-block-page-list__submenu-icon wp-block-navigation__submenu-icon\"><svg xmlns"
                    + "=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden"
                    + "=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg>"
                    + "</span><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item h"
                    + "as-child wp-block-navigation-item open-on-click \"><button aria-label=\"Team submenu\" class=\" wp-b"
                    + "lock-navigation-item__content wp-block-navigation-submenu__toggle\" aria-expanded=\"false\">Team</b"
                    + "utton><span class=\"wp-block-page-list__submenu-icon wp-block-navigation__submenu-icon\"><svg xmln"
                    + "s=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidde"
                    + "n=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg"
                    + "></span><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item "
                    + "wp-block-navigation-item open-on-click \"><a class=\"wp-block-pages-list__item__link wp-block-navi"
                    + "gation-item__content\" href=\"{home}/?page_id={deep}\">Deep</a></li></ul></li></ul></li></ul>"
                    + "[always-icon]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item wp-block-naviga"
                    + "tion-item open-always\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__conte"
                    + "nt\" href=\"{home}/?page_id={about}\">About</a></li><li class=\"wp-block-pages-list__item has-child "
                    + "wp-block-navigation-item open-always\"><a class=\"wp-block-pages-list__item__link wp-block-navigat"
                    + "ion-item__content\" href=\"{home}/?page_id={contact}\">Contact</a><button aria-label=\"Contact subme"
                    + "nu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded="
                    + "\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill="
                    + "\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\""
                    + "1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-bloc"
                    + "k-pages-list__item has-child wp-block-navigation-item open-always \"><a class=\"wp-block-pages-lis"
                    + "t__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={team}\">Team</a><button a"
                    + "ria-label=\"Team submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__t"
                    + "oggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" view"
                    + "Box=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L1"
                    + "0.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-containe"
                    + "r\"><li class=\"wp-block-pages-list__item wp-block-navigation-item open-always \"><a class=\"wp-bloc"
                    + "k-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={deep}\">Deep</"
                    + "a></li></ul></li></ul></li></ul>"
                    + "[always-noicon]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item wp-block-navi"
                    + "gation-item open-always\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__con"
                    + "tent\" href=\"{home}/?page_id={about}\">About</a></li><li class=\"wp-block-pages-list__item has-chil"
                    + "d wp-block-navigation-item open-always\"><a class=\"wp-block-pages-list__item__link wp-block-navig"
                    + "ation-item__content\" href=\"{home}/?page_id={contact}\">Contact</a><ul class=\"wp-block-navigation_"
                    + "_submenu-container\"><li class=\"wp-block-pages-list__item has-child wp-block-navigation-item open"
                    + "-always \"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{ho"
                    + "me}/?page_id={team}\">Team</a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-bl"
                    + "ock-pages-list__item wp-block-navigation-item open-always \"><a class=\"wp-block-pages-list__item_"
                    + "_link wp-block-navigation-item__content\" href=\"{home}/?page_id={deep}\">Deep</a></li></ul></li></"
                    + "ul></li></ul>"
                    + "[icon-only]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item wp-block-navigati"
                    + "on-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item_"
                    + "_content\" href=\"{home}/?page_id={about}\">About</a></li><li class=\"wp-block-pages-list__item has-"
                    + "child wp-block-navigation-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp"
                    + "-block-navigation-item__content\" href=\"{home}/?page_id={contact}\">Contact</a><button aria-label="
                    + "\"Contact submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" "
                    + "aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 "
                    + "0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" "
                    + "stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container\"><li "
                    + "class=\"wp-block-pages-list__item has-child wp-block-navigation-item open-on-hover-click \"><a cla"
                    + "ss=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={te"
                    + "am}\">Team</a><button aria-label=\"Team submenu\" class=\"wp-block-navigation__submenu-icon wp-block"
                    + "-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width"
                    + "=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\""
                    + "M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-naviga"
                    + "tion__submenu-container\"><li class=\"wp-block-pages-list__item wp-block-navigation-item open-on-h"
                    + "over-click \"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\""
                    + "{home}/?page_id={deep}\">Deep</a></li></ul></li></ul></li></ul>"
                    + "[vis-only]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item\"><a class=\"wp-bloc"
                    + "k-pages-list__item__link\" href=\"{home}/?page_id={about}\">About</a></li><li class=\"wp-block-pages"
                    + "-list__item has-child\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={contact"
                    + "}\">Contact</a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list_"
                    + "_item has-child \"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={team}\">Team<"
                    + "/a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item \"><a "
                    + "class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={deep}\">Deep</a></li></ul></li></u"
                    + "l></li></ul>"
                    + "[icon-null]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item wp-block-navigati"
                    + "on-item open-on-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__conte"
                    + "nt\" href=\"{home}/?page_id={about}\">About</a></li><li class=\"wp-block-pages-list__item has-child "
                    + "wp-block-navigation-item open-on-click\"><button aria-label=\"Contact submenu\" class=\" wp-block-na"
                    + "vigation-item__content wp-block-navigation-submenu__toggle\" aria-expanded=\"false\">Contact</butto"
                    + "n><span class=\"wp-block-page-list__submenu-icon wp-block-navigation__submenu-icon\"><svg xmlns=\"h"
                    + "ttp://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"t"
                    + "rue\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></s"
                    + "pan><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item has-"
                    + "child wp-block-navigation-item open-on-click \"><button aria-label=\"Team submenu\" class=\" wp-bloc"
                    + "k-navigation-item__content wp-block-navigation-submenu__toggle\" aria-expanded=\"false\">Team</butt"
                    + "on><span class=\"wp-block-page-list__submenu-icon wp-block-navigation__submenu-icon\"><svg xmlns=\""
                    + "http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\""
                    + "true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></"
                    + "span><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item wp-"
                    + "block-navigation-item open-on-click \"><a class=\"wp-block-pages-list__item__link wp-block-navigat"
                    + "ion-item__content\" href=\"{home}/?page_id={deep}\">Deep</a></li></ul></li></ul></li></ul>"
                    + "[legacy-true]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item wp-block-naviga"
                    + "tion-item open-on-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__con"
                    + "tent\" href=\"{home}/?page_id={about}\">About</a></li><li class=\"wp-block-pages-list__item has-chil"
                    + "d wp-block-navigation-item open-on-click\"><button aria-label=\"Contact submenu\" class=\" wp-block-"
                    + "navigation-item__content wp-block-navigation-submenu__toggle\" aria-expanded=\"false\">Contact</but"
                    + "ton><span class=\"wp-block-page-list__submenu-icon wp-block-navigation__submenu-icon\"><svg xmlns="
                    + "\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden="
                    + "\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg><"
                    + "/span><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item ha"
                    + "s-child wp-block-navigation-item open-on-click \"><button aria-label=\"Team submenu\" class=\" wp-bl"
                    + "ock-navigation-item__content wp-block-navigation-submenu__toggle\" aria-expanded=\"false\">Team</bu"
                    + "tton><span class=\"wp-block-page-list__submenu-icon wp-block-navigation__submenu-icon\"><svg xmlns"
                    + "=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden"
                    + "=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg>"
                    + "</span><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item w"
                    + "p-block-navigation-item open-on-click \"><a class=\"wp-block-pages-list__item__link wp-block-navig"
                    + "ation-item__content\" href=\"{home}/?page_id={deep}\">Deep</a></li></ul></li></ul></li></ul>"
                    + "[legacy-false]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item wp-block-navig"
                    + "ation-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-it"
                    + "em__content\" href=\"{home}/?page_id={about}\">About</a></li><li class=\"wp-block-pages-list__item h"
                    + "as-child wp-block-navigation-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link"
                    + " wp-block-navigation-item__content\" href=\"{home}/?page_id={contact}\">Contact</a><button aria-lab"
                    + "el=\"Contact submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggl"
                    + "e\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox="
                    + "\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 "
                    + "4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container\"><"
                    + "li class=\"wp-block-pages-list__item has-child wp-block-navigation-item open-on-hover-click \"><a "
                    + "class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id="
                    + "{team}\">Team</a><button aria-label=\"Team submenu\" class=\"wp-block-navigation__submenu-icon wp-bl"
                    + "ock-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" wi"
                    + "dth=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path "
                    + "d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-nav"
                    + "igation__submenu-container\"><li class=\"wp-block-pages-list__item wp-block-navigation-item open-o"
                    + "n-hover-click \"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" hre"
                    + "f=\"{home}/?page_id={deep}\">Deep</a></li></ul></li></ul></li></ul>"
                    + "[bogus]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item wp-block-navigation-i"
                    + "tem\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?"
                    + "page_id={about}\">About</a></li><li class=\"wp-block-pages-list__item has-child wp-block-navigatio"
                    + "n-item\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home"
                    + "}/?page_id={contact}\">Contact</a><button aria-label=\"Contact submenu\" class=\"wp-block-navigation"
                    + "__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www"
                    + ".w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focu"
                    + "sable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul"
                    + " class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item has-child w"
                    + "p-block-navigation-item \"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__co"
                    + "ntent\" href=\"{home}/?page_id={team}\">Team</a><button aria-label=\"Team submenu\" class=\"wp-block-n"
                    + "avigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"h"
                    + "ttp://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"t"
                    + "rue\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></b"
                    + "utton><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item wp"
                    + "-block-navigation-item \"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__con"
                    + "tent\" href=\"{home}/?page_id={deep}\">Deep</a></li></ul></li></ul></li></ul>"
                    + "[sub]<li class=\"wp-block-pages-list__item \"><a class=\"wp-block-pages-list__item__link\" href=\"{ho"
                    + "me}/?page_id={about}\">About</a></li><li class=\"wp-block-pages-list__item has-child \"><a class=\"w"
                    + "p-block-pages-list__item__link\" href=\"{home}/?page_id={contact}\">Contact</a><ul class=\"wp-block-"
                    + "navigation__submenu-container\"><li class=\"wp-block-pages-list__item has-child \"><a class=\"wp-blo"
                    + "ck-pages-list__item__link\" href=\"{home}/?page_id={team}\">Team</a><ul class=\"wp-block-navigation_"
                    + "_submenu-container\"><li class=\"wp-block-pages-list__item \"><a class=\"wp-block-pages-list__item__"
                    + "link\" href=\"{home}/?page_id={deep}\">Deep</a></li></ul></li></ul></li>"
                    + "[sub-icon]<li class=\"wp-block-pages-list__item wp-block-navigation-item open-on-hover-click \"><a"
                    + " class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id"
                    + "={about}\">About</a></li><li class=\"wp-block-pages-list__item has-child wp-block-navigation-item "
                    + "open-on-hover-click \"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__conten"
                    + "t\" href=\"{home}/?page_id={contact}\">Contact</a><button aria-label=\"Contact submenu\" class=\"wp-bl"
                    + "ock-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xml"
                    + "ns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidd"
                    + "en=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></sv"
                    + "g></button><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__it"
                    + "em has-child wp-block-navigation-item open-on-hover-click \"><a class=\"wp-block-pages-list__item_"
                    + "_link wp-block-navigation-item__content\" href=\"{home}/?page_id={team}\">Team</a><button aria-labe"
                    + "l=\"Team submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" a"
                    + "ria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0"
                    + " 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" s"
                    + "troke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container\"><li c"
                    + "lass=\"wp-block-pages-list__item wp-block-navigation-item open-on-hover-click \"><a class=\"wp-bloc"
                    + "k-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={deep}\">Deep</"
                    + "a></li></ul></li></ul></li>"
                    + "[sub-false]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item wp-block-navigati"
                    + "on-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item_"
                    + "_content\" href=\"{home}/?page_id={about}\">About</a></li><li class=\"wp-block-pages-list__item has-"
                    + "child wp-block-navigation-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp"
                    + "-block-navigation-item__content\" href=\"{home}/?page_id={contact}\">Contact</a><button aria-label="
                    + "\"Contact submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" "
                    + "aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 "
                    + "0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" "
                    + "stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container\"><li "
                    + "class=\"wp-block-pages-list__item has-child wp-block-navigation-item open-on-hover-click \"><a cla"
                    + "ss=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={te"
                    + "am}\">Team</a><button aria-label=\"Team submenu\" class=\"wp-block-navigation__submenu-icon wp-block"
                    + "-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width"
                    + "=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\""
                    + "M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-naviga"
                    + "tion__submenu-container\"><li class=\"wp-block-pages-list__item wp-block-navigation-item open-on-h"
                    + "over-click \"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\""
                    + "{home}/?page_id={deep}\">Deep</a></li></ul></li></ul></li></ul>"
                    + "[sub-1]<li class=\"wp-block-pages-list__item \"><a class=\"wp-block-pages-list__item__link\" href=\"{"
                    + "home}/?page_id={about}\">About</a></li><li class=\"wp-block-pages-list__item has-child \"><a class="
                    + "\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={contact}\">Contact</a><ul class=\"wp-bloc"
                    + "k-navigation__submenu-container\"><li class=\"wp-block-pages-list__item has-child \"><a class=\"wp-b"
                    + "lock-pages-list__item__link\" href=\"{home}/?page_id={team}\">Team</a><ul class=\"wp-block-navigatio"
                    + "n__submenu-container\"><li class=\"wp-block-pages-list__item \"><a class=\"wp-block-pages-list__item"
                    + "__link\" href=\"{home}/?page_id={deep}\">Deep</a></li></ul></li></ul></li>"
                    + "[icon-s0]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item wp-block-navigation"
                    + "-item\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}"
                    + "/?page_id={about}\">About</a></li><li class=\"wp-block-pages-list__item has-child wp-block-navigat"
                    + "ion-item\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{ho"
                    + "me}/?page_id={contact}\">Contact</a><ul class=\"wp-block-navigation__submenu-container\"><li class="
                    + "\"wp-block-pages-list__item has-child wp-block-navigation-item \"><a class=\"wp-block-pages-list__i"
                    + "tem__link wp-block-navigation-item__content\" href=\"{home}/?page_id={team}\">Team</a><ul class=\"wp"
                    + "-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item wp-block-navigation-i"
                    + "tem \"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/"
                    + "?page_id={deep}\">Deep</a></li></ul></li></ul></li></ul>";

    /** WordPress's output. */
    private static final String P_VIS_SUB =
            "[sub-click]<li class=\"wp-block-pages-list__item has-child \"><a class=\"wp-block-pages-list__item_"
                    + "_link\" href=\"{home}/?page_id={contact}\">Contact</a><ul class=\"wp-block-navigation__submenu-conta"
                    + "iner\"><li class=\"wp-block-pages-list__item \"><a class=\"wp-block-pages-list__item__link\" href=\"{h"
                    + "ome}/?page_id={team}\">Team</a></li></ul></li>"
                    + "[legacy]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item has-child\"><a class="
                    + "\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={contact}\">Contact</a><ul class=\"wp-bloc"
                    + "k-navigation__submenu-container\"><li class=\"wp-block-pages-list__item \"><a class=\"wp-block-pages"
                    + "-list__item__link\" href=\"{home}/?page_id={team}\">Team</a></li></ul></li></ul>";

    /** WordPress's output. */
    private static final String P_MODES_CURRENT =
            "[hover-icon]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item current-menu-anc"
                    + "estor has-child wp-block-navigation-item open-on-hover-click menu-item-home\"><a class=\"wp-block-"
                    + "pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/\">Contact</a><button aria"
                    + "-label=\"Contact submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__t"
                    + "oggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" view"
                    + "Box=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L1"
                    + "0.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-containe"
                    + "r\"><li class=\"wp-block-pages-list__item current-menu-item has-child wp-block-navigation-item ope"
                    + "n-on-hover-click \"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" "
                    + "href=\"{home}/?page_id={team}\" aria-current=\"page\">Team</a><button aria-label=\"Team submenu\" clas"
                    + "s=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\">"
                    + "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" a"
                    + "ria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></p"
                    + "ath></svg></button><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-"
                    + "list__item wp-block-navigation-item open-on-hover-click \"><a class=\"wp-block-pages-list__item__l"
                    + "ink wp-block-navigation-item__content\" href=\"{home}/?page_id={deep}\">Deep</a></li></ul></li></ul"
                    + "></li></ul>"
                    + "[click-icon]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item current-menu-anc"
                    + "estor has-child wp-block-navigation-item open-on-click menu-item-home\"><button aria-label=\"Conta"
                    + "ct submenu\" class=\" wp-block-navigation-item__content wp-block-navigation-submenu__toggle\" aria-"
                    + "expanded=\"false\">Contact</button><span class=\"wp-block-page-list__submenu-icon wp-block-navigati"
                    + "on__submenu-icon\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12"
                    + " 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stro"
                    + "ke-width=\"1.5\"></path></svg></span><ul class=\"wp-block-navigation__submenu-container\"><li class="
                    + "\"wp-block-pages-list__item current-menu-item has-child wp-block-navigation-item open-on-click \">"
                    + "<button aria-label=\"Team submenu\" class=\" wp-block-navigation-item__content wp-block-navigation-"
                    + "submenu__toggle\" aria-expanded=\"false\">Team</button><span class=\"wp-block-page-list__submenu-ico"
                    + "n wp-block-navigation__submenu-icon\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\""
                    + "12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.0"
                    + "0002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></span><ul class=\"wp-block-navigation__submenu-co"
                    + "ntainer\"><li class=\"wp-block-pages-list__item wp-block-navigation-item open-on-click \"><a class="
                    + "\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={deep}"
                    + "\">Deep</a></li></ul></li></ul></li></ul>"
                    + "[always-icon]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item current-menu-an"
                    + "cestor has-child wp-block-navigation-item open-always menu-item-home\"><a class=\"wp-block-pages-l"
                    + "ist__item__link wp-block-navigation-item__content\" href=\"{home}/\">Contact</a><button aria-label="
                    + "\"Contact submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" "
                    + "aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 "
                    + "0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" "
                    + "stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container\"><li "
                    + "class=\"wp-block-pages-list__item current-menu-item has-child wp-block-navigation-item open-alway"
                    + "s \"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?p"
                    + "age_id={team}\" aria-current=\"page\">Team</a><button aria-label=\"Team submenu\" class=\"wp-block-nav"
                    + "igation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"htt"
                    + "p://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"tru"
                    + "e\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></but"
                    + "ton><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item wp-b"
                    + "lock-navigation-item open-always \"><a class=\"wp-block-pages-list__item__link wp-block-navigation"
                    + "-item__content\" href=\"{home}/?page_id={deep}\">Deep</a></li></ul></li></ul></li></ul>"
                    + "[sub]<li class=\"wp-block-pages-list__item current-menu-ancestor has-child  menu-item-home\"><a cl"
                    + "ass=\"wp-block-pages-list__item__link\" href=\"{home}/\">Contact</a><ul class=\"wp-block-navigation__"
                    + "submenu-container\"><li class=\"wp-block-pages-list__item current-menu-item has-child \"><a class=\""
                    + "wp-block-pages-list__item__link\" href=\"{home}/?page_id={team}\" aria-current=\"page\">Team</a><ul c"
                    + "lass=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item \"><a class=\"w"
                    + "p-block-pages-list__item__link\" href=\"{home}/?page_id={deep}\">Deep</a></li></ul></li></ul></li>";

    /** WordPress's output. */
    private static final String P_MODES_TITLES =
            "[hover-icon]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item has-child wp-blo"
                    + "ck-navigation-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp-block-navig"
                    + "ation-item__content\" href=\"{home}/?page_id={h}\"><b>B</b> \"q\" &amp; x<img src=\"x\"></a><button ari"
                    + "a-label=\"B &quot;q&quot; &amp; submenu\" class=\"wp-block-navigation__submenu-icon wp-block-naviga"
                    + "tion-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" h"
                    + "eight=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.5000"
                    + "2 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__s"
                    + "ubmenu-container\"><li class=\"wp-block-pages-list__item wp-block-navigation-item open-on-hover-cl"
                    + "ick \"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/"
                    + "?page_id={hk}\">kid</a></li></ul></li><li class=\"wp-block-pages-list__item has-child wp-block-nav"
                    + "igation-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-"
                    + "item__content\" href=\"{home}/?page_id={e}\">(no title)</a><button aria-label=\"(no title) submenu\" "
                    + "class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"fal"
                    + "se\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"non"
                    + "e\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\""
                    + "></path></svg></button><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pa"
                    + "ges-list__item wp-block-navigation-item open-on-hover-click \"><a class=\"wp-block-pages-list__ite"
                    + "m__link wp-block-navigation-item__content\" href=\"{home}/?page_id={ek}\">kid2</a></li></ul></li></"
                    + "ul>"
                    + "[click-icon]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item has-child wp-blo"
                    + "ck-navigation-item open-on-click\"><button aria-label=\"B &quot;q&quot; &amp; submenu\" class=\" wp-"
                    + "block-navigation-item__content wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><b>B</"
                    + "b> \"q\" &amp; x<img src=\"x\"></button><span class=\"wp-block-page-list__submenu-icon wp-block-navig"
                    + "ation__submenu-icon\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0"
                    + " 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" s"
                    + "troke-width=\"1.5\"></path></svg></span><ul class=\"wp-block-navigation__submenu-container\"><li cla"
                    + "ss=\"wp-block-pages-list__item wp-block-navigation-item open-on-click \"><a class=\"wp-block-pages-"
                    + "list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={hk}\">kid</a></li></ul"
                    + "></li><li class=\"wp-block-pages-list__item has-child wp-block-navigation-item open-on-click\"><bu"
                    + "tton aria-label=\"(no title) submenu\" class=\" wp-block-navigation-item__content wp-block-navigati"
                    + "on-submenu__toggle\" aria-expanded=\"false\">(no title)</button><span class=\"wp-block-page-list__su"
                    + "bmenu-icon wp-block-navigation__submenu-icon\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\""
                    + " height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50"
                    + "002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></span><ul class=\"wp-block-navigation__s"
                    + "ubmenu-container\"><li class=\"wp-block-pages-list__item wp-block-navigation-item open-on-click \">"
                    + "<a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_"
                    + "id={ek}\">kid2</a></li></ul></li></ul>";

    /** WordPress's output. */
    private static final String P_COLOURS =
            "[named]<ul class=\"has-text-color has-base-color has-background has-contrast-background-color wp-"
                    + "block-page-list\"><li class=\"wp-block-pages-list__item wp-block-navigation-item open-on-hover-cli"
                    + "ck\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?p"
                    + "age_id={about}\">About</a></li><li class=\"wp-block-pages-list__item has-child wp-block-navigation"
                    + "-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__c"
                    + "ontent\" href=\"{home}/?page_id={contact}\">Contact</a><button aria-label=\"Contact submenu\" class=\""
                    + "wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><sv"
                    + "g xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria"
                    + "-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path"
                    + "></svg></button><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-lis"
                    + "t__item wp-block-navigation-item open-on-hover-click \"><a class=\"wp-block-pages-list__item__link"
                    + " wp-block-navigation-item__content\" href=\"{home}/?page_id={team}\">Team</a></li></ul></li></ul>"
                    + "[custom]<ul style=\"color: #111111;background-color: #222222\" class=\"has-text-color has-backgroun"
                    + "d wp-block-page-list\"><li class=\"wp-block-pages-list__item wp-block-navigation-item open-on-hove"
                    + "r-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{hom"
                    + "e}/?page_id={about}\">About</a></li><li class=\"wp-block-pages-list__item has-child wp-block-navig"
                    + "ation-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-it"
                    + "em__content\" href=\"{home}/?page_id={contact}\">Contact</a><button aria-label=\"Contact submenu\" cl"
                    + "ass=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false"
                    + "\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\""
                    + " aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"><"
                    + "/path></svg></button><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-page"
                    + "s-list__item wp-block-navigation-item open-on-hover-click \"><a class=\"wp-block-pages-list__item_"
                    + "_link wp-block-navigation-item__content\" href=\"{home}/?page_id={team}\">Team</a></li></ul></li></"
                    + "ul>"
                    + "[both]<ul class=\"has-text-color has-base-color has-background has-contrast-background-color wp-b"
                    + "lock-page-list\"><li class=\"wp-block-pages-list__item wp-block-navigation-item open-on-hover-clic"
                    + "k\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?pa"
                    + "ge_id={about}\">About</a></li><li class=\"wp-block-pages-list__item has-child wp-block-navigation-"
                    + "item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__co"
                    + "ntent\" href=\"{home}/?page_id={contact}\">Contact</a><button aria-label=\"Contact submenu\" class=\"w"
                    + "p-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg"
                    + " xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-"
                    + "hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path>"
                    + "</svg></button><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list"
                    + "__item wp-block-navigation-item open-on-hover-click \"><a class=\"wp-block-pages-list__item__link "
                    + "wp-block-navigation-item__content\" href=\"{home}/?page_id={team}\">Team</a></li></ul></li></ul>"
                    + "[style]<ul style=\"color: #333333;background-color: #444444\" class=\"has-text-color has-background"
                    + " wp-block-page-list\"><li class=\"wp-block-pages-list__item wp-block-navigation-item open-on-hover"
                    + "-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home"
                    + "}/?page_id={about}\">About</a></li><li class=\"wp-block-pages-list__item has-child wp-block-naviga"
                    + "tion-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-ite"
                    + "m__content\" href=\"{home}/?page_id={contact}\">Contact</a><button aria-label=\"Contact submenu\" cla"
                    + "ss=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\""
                    + "><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" "
                    + "aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></"
                    + "path></svg></button><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages"
                    + "-list__item wp-block-navigation-item open-on-hover-click \"><a class=\"wp-block-pages-list__item__"
                    + "link wp-block-navigation-item__content\" href=\"{home}/?page_id={team}\">Team</a></li></ul></li></u"
                    + "l>"
                    + "[overlay-named]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item wp-block-navi"
                    + "gation-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-i"
                    + "tem__content\" href=\"{home}/?page_id={about}\">About</a></li><li class=\"wp-block-pages-list__item "
                    + "has-child wp-block-navigation-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__lin"
                    + "k wp-block-navigation-item__content\" href=\"{home}/?page_id={contact}\">Contact</a><button aria-la"
                    + "bel=\"Contact submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__togg"
                    + "le\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox"
                    + "=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5"
                    + " 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container\">"
                    + "<li class=\"wp-block-pages-list__item wp-block-navigation-item open-on-hover-click has-text-color"
                    + " has-base-color has-background has-contrast-background-color\"><a class=\"wp-block-pages-list__ite"
                    + "m__link wp-block-navigation-item__content\" href=\"{home}/?page_id={team}\">Team</a></li></ul></li>"
                    + "</ul>"
                    + "[overlay-custom]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item wp-block-nav"
                    + "igation-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-"
                    + "item__content\" href=\"{home}/?page_id={about}\">About</a></li><li class=\"wp-block-pages-list__item"
                    + " has-child wp-block-navigation-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__li"
                    + "nk wp-block-navigation-item__content\" href=\"{home}/?page_id={contact}\">Contact</a><button aria-l"
                    + "abel=\"Contact submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__tog"
                    + "gle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBo"
                    + "x=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10."
                    + "5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container\""
                    + "><li class=\"wp-block-pages-list__item wp-block-navigation-item open-on-hover-click has-text-colo"
                    + "r has-background\" style=\"color: #555555;background-color: #666666;\"><a class=\"wp-block-pages-lis"
                    + "t__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={team}\">Team</a></li></ul"
                    + "></li></ul>"
                    + "[overlay-both]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item wp-block-navig"
                    + "ation-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-it"
                    + "em__content\" href=\"{home}/?page_id={about}\">About</a></li><li class=\"wp-block-pages-list__item h"
                    + "as-child wp-block-navigation-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link"
                    + " wp-block-navigation-item__content\" href=\"{home}/?page_id={contact}\">Contact</a><button aria-lab"
                    + "el=\"Contact submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggl"
                    + "e\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox="
                    + "\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 "
                    + "4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container\"><"
                    + "li class=\"wp-block-pages-list__item wp-block-navigation-item open-on-hover-click has-text-color "
                    + "has-base-color has-background has-contrast-background-color\"><a class=\"wp-block-pages-list__item"
                    + "__link wp-block-navigation-item__content\" href=\"{home}/?page_id={team}\">Team</a></li></ul></li><"
                    + "/ul>"
                    + "[all]<ul style=\"background-color: #222222\" class=\"has-text-color has-base-color has-background w"
                    + "p-block-page-list\"><li class=\"wp-block-pages-list__item wp-block-navigation-item open-on-hover-c"
                    + "lick\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/"
                    + "?page_id={about}\">About</a></li><li class=\"wp-block-pages-list__item has-child wp-block-navigati"
                    + "on-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item_"
                    + "_content\" href=\"{home}/?page_id={contact}\">Contact</a><button aria-label=\"Contact submenu\" class"
                    + "=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><"
                    + "svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" ar"
                    + "ia-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></pa"
                    + "th></svg></button><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-l"
                    + "ist__item wp-block-navigation-item open-on-hover-click has-text-color has-accent-1-color has-bac"
                    + "kground\" style=\"background-color: #666666;\"><a class=\"wp-block-pages-list__item__link wp-block-n"
                    + "avigation-item__content\" href=\"{home}/?page_id={team}\">Team</a></li></ul></li></ul>"
                    + "[fonts]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item wp-block-navigation-i"
                    + "tem open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__con"
                    + "tent\" href=\"{home}/?page_id={about}\">About</a></li><li class=\"wp-block-pages-list__item has-chil"
                    + "d wp-block-navigation-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp-blo"
                    + "ck-navigation-item__content\" href=\"{home}/?page_id={contact}\">Contact</a><button aria-label=\"Con"
                    + "tact submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria"
                    + "-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12"
                    + " 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stro"
                    + "ke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container\"><li clas"
                    + "s=\"wp-block-pages-list__item wp-block-navigation-item open-on-hover-click \"><a class=\"wp-block-p"
                    + "ages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={team}\">Team</a><"
                    + "/li></ul></li></ul>"
                    + "[cfont]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item wp-block-navigation-i"
                    + "tem open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__con"
                    + "tent\" href=\"{home}/?page_id={about}\">About</a></li><li class=\"wp-block-pages-list__item has-chil"
                    + "d wp-block-navigation-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp-blo"
                    + "ck-navigation-item__content\" href=\"{home}/?page_id={contact}\">Contact</a><button aria-label=\"Con"
                    + "tact submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria"
                    + "-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12"
                    + " 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stro"
                    + "ke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container\"><li clas"
                    + "s=\"wp-block-pages-list__item wp-block-navigation-item open-on-hover-click \"><a class=\"wp-block-p"
                    + "ages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={team}\">Team</a><"
                    + "/li></ul></li></ul>"
                    + "[empty]<ul class=\"has-text-color has--color wp-block-page-list\"><li class=\"wp-block-pages-list__"
                    + "item wp-block-navigation-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp-"
                    + "block-navigation-item__content\" href=\"{home}/?page_id={about}\">About</a></li><li class=\"wp-block"
                    + "-pages-list__item has-child wp-block-navigation-item open-on-hover-click\"><a class=\"wp-block-pag"
                    + "es-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={contact}\">Contact<"
                    + "/a><button aria-label=\"Contact submenu\" class=\"wp-block-navigation__submenu-icon wp-block-naviga"
                    + "tion-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" h"
                    + "eight=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.5000"
                    + "2 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__s"
                    + "ubmenu-container\"><li class=\"wp-block-pages-list__item wp-block-navigation-item open-on-hover-cl"
                    + "ick has-text-color has--color has-background\" style=\"background-color: ;\"><a class=\"wp-block-pag"
                    + "es-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={team}\">Team</a></l"
                    + "i></ul></li></ul>"
                    + "[hostile]<ul class=\"has-text-color has-a-b-c-color wp-block-page-list\"><li class=\"wp-block-pages"
                    + "-list__item wp-block-navigation-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__l"
                    + "ink wp-block-navigation-item__content\" href=\"{home}/?page_id={about}\">About</a></li><li class=\"w"
                    + "p-block-pages-list__item has-child wp-block-navigation-item open-on-hover-click\"><a class=\"wp-bl"
                    + "ock-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={contact}\">C"
                    + "ontact</a><button aria-label=\"Contact submenu\" class=\"wp-block-navigation__submenu-icon wp-block"
                    + "-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width"
                    + "=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\""
                    + "M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-naviga"
                    + "tion__submenu-container\"><li class=\"wp-block-pages-list__item wp-block-navigation-item open-on-h"
                    + "over-click has-text-color has-background has-x-onmouseover-y-background-color\" style=\"color: #1&"
                    + "quot;&gt;&lt;script&gt;;\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__co"
                    + "ntent\" href=\"{home}/?page_id={team}\">Team</a></li></ul></li></ul>"
                    + "[sub-overlay]<li class=\"wp-block-pages-list__item wp-block-navigation-item open-on-hover-click h"
                    + "as-text-color has-base-color has-background\" style=\"background-color: #666666;\"><a class=\"wp-blo"
                    + "ck-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={about}\">Abou"
                    + "t</a></li><li class=\"wp-block-pages-list__item has-child wp-block-navigation-item open-on-hover-"
                    + "click has-text-color has-base-color has-background\" style=\"background-color: #666666;\"><a class="
                    + "\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={conta"
                    + "ct}\">Contact</a><button aria-label=\"Contact submenu\" class=\"wp-block-navigation__submenu-icon wp"
                    + "-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\""
                    + " width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><pa"
                    + "th d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-"
                    + "navigation__submenu-container\"><li class=\"wp-block-pages-list__item wp-block-navigation-item ope"
                    + "n-on-hover-click has-text-color has-base-color has-background\" style=\"background-color: #666666;"
                    + "\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?pag"
                    + "e_id={team}\">Team</a></li></ul></li>";

    /** WordPress's output. */
    private static final String P_COLOURS_NOCTX =
            "[n]<ul class=\"has-text-color has-base-color wp-block-page-list\"><li class=\"wp-block-pages-list__"
                    + "item has-child\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={contact}\">Cont"
                    + "act</a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item h"
                    + "as-text-color has-background has-contrast-background-color\" style=\"color: #555555;\"><a class=\"wp"
                    + "-block-pages-list__item__link\" href=\"{home}/?page_id={team}\">Team</a></li></ul></li></ul>";

    /** WordPress's output. */
    private static final String P_CSS =
            "[inject]<ul style=\"color: red;position:fixed\" class=\"has-text-color has-background wp-block-page"
                    + "-list\"><li class=\"wp-block-pages-list__item has-child\"><a class=\"wp-block-pages-list__item__link"
                    + "\" href=\"{home}/?page_id={contact}\">Contact</a><ul class=\"wp-block-navigation__submenu-container\""
                    + "><li class=\"wp-block-pages-list__item \"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/"
                    + "?page_id={team}\">Team</a></li></ul></li></ul>"
                    + "[null-custom]<ul style=\"color:\" class=\"has-text-color wp-block-page-list\"><li class=\"wp-block-pa"
                    + "ges-list__item has-child\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={cont"
                    + "act}\">Contact</a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-li"
                    + "st__item has-text-color\" style=\"color: ;\"><a class=\"wp-block-pages-list__item__link\" href=\"{home"
                    + "}/?page_id={team}\">Team</a></li></ul></li></ul>"
                    + "[null-named]<ul class=\"has-text-color has--color wp-block-page-list\"><li class=\"wp-block-pages-l"
                    + "ist__item has-child\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={contact}\""
                    + ">Contact</a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__i"
                    + "tem \"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={team}\">Team</a></li></ul"
                    + "></li></ul>"
                    + "[style-and-custom]<ul style=\"color: #111111;background-color: #222222\" class=\"has-text-color has"
                    + "-background wp-block-page-list\"><li class=\"wp-block-pages-list__item has-child\"><a class=\"wp-blo"
                    + "ck-pages-list__item__link\" href=\"{home}/?page_id={contact}\">Contact</a><ul class=\"wp-block-navig"
                    + "ation__submenu-container\"><li class=\"wp-block-pages-list__item \"><a class=\"wp-block-pages-list__"
                    + "item__link\" href=\"{home}/?page_id={team}\">Team</a></li></ul></li></ul>"
                    + "[style-and-named]<ul class=\"has-text-color has-base-color wp-block-page-list\"><li class=\"wp-bloc"
                    + "k-pages-list__item has-child\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={"
                    + "contact}\">Contact</a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-page"
                    + "s-list__item \"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={team}\">Team</a>"
                    + "</li></ul></li></ul>"
                    + "[style-only-bg]<ul style=\"background-color: #444444\" class=\"has-background wp-block-page-list\"><"
                    + "li class=\"wp-block-pages-list__item has-child\"><a class=\"wp-block-pages-list__item__link\" href=\""
                    + "{home}/?page_id={contact}\">Contact</a><ul class=\"wp-block-navigation__submenu-container\"><li cla"
                    + "ss=\"wp-block-pages-list__item \"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id"
                    + "={team}\">Team</a></li></ul></li></ul>"
                    + "[style-null]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item has-child\"><a cl"
                    + "ass=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={contact}\">Contact</a><ul class=\"wp-"
                    + "block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item \"><a class=\"wp-block-p"
                    + "ages-list__item__link\" href=\"{home}/?page_id={team}\">Team</a></li></ul></li></ul>"
                    + "[style-str]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item has-child\"><a cla"
                    + "ss=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={contact}\">Contact</a><ul class=\"wp-b"
                    + "lock-navigation__submenu-container\"><li class=\"wp-block-pages-list__item \"><a class=\"wp-block-pa"
                    + "ges-list__item__link\" href=\"{home}/?page_id={team}\">Team</a></li></ul></li></ul>"
                    + "[overlay-inject]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item has-child\"><"
                    + "a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={contact}\">Contact</a><ul class="
                    + "\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item has-text-color has"
                    + "-background\" style=\"color: red;position:fixed;background-color: #1&quot; onmouseover=&quot;y;\"><"
                    + "a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={team}\">Team</a></li></ul></li><"
                    + "/ul>"
                    + "[overlay-style]<ul style=\"color: #333333\" class=\"has-text-color wp-block-page-list\"><li class=\"w"
                    + "p-block-pages-list__item has-child\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?pag"
                    + "e_id={contact}\">Contact</a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-bloc"
                    + "k-pages-list__item has-text-color has-base-color\"><a class=\"wp-block-pages-list__item__link\" hre"
                    + "f=\"{home}/?page_id={team}\">Team</a></li></ul></li></ul>"
                    + "[kebab]<ul class=\"has-text-color has-accent-one-color wp-block-page-list\"><li class=\"wp-block-pa"
                    + "ges-list__item has-child\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={cont"
                    + "act}\">Contact</a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-li"
                    + "st__item has-background has-x-y-background-color\"><a class=\"wp-block-pages-list__item__link\" hre"
                    + "f=\"{home}/?page_id={team}\">Team</a></li></ul></li></ul>";

    /** WordPress's output. */
    private static final String P_COLOUR_TYPES =
            "[num]<ul style=\"background-color: 7\" class=\"has-text-color has-5-color has-background wp-block-p"
                    + "age-list\"><li class=\"wp-block-pages-list__item has-child wp-block-navigation-item open-on-hover-"
                    + "click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}"
                    + "/?page_id={contact}\">Contact</a><button aria-label=\"Contact submenu\" class=\"wp-block-navigation_"
                    + "_submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www."
                    + "w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focus"
                    + "able=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul "
                    + "class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item wp-block-nav"
                    + "igation-item open-on-hover-click has-text-color has-6-color has-background\" style=\"background-co"
                    + "lor: 8;\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{hom"
                    + "e}/?page_id={team}\">Team</a></li></ul></li></ul>"
                    + "[bool]<ul style=\"background-color: 1\" class=\"has-text-color has-1-color has-background wp-block-"
                    + "page-list\"><li class=\"wp-block-pages-list__item has-child wp-block-navigation-item open-on-hover"
                    + "-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home"
                    + "}/?page_id={contact}\">Contact</a><button aria-label=\"Contact submenu\" class=\"wp-block-navigation"
                    + "__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www"
                    + ".w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focu"
                    + "sable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul"
                    + " class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item wp-block-na"
                    + "vigation-item open-on-hover-click has-text-color has-1-color has-background\" style=\"background-c"
                    + "olor: 1;\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{ho"
                    + "me}/?page_id={team}\">Team</a></li></ul></li></ul>"
                    + "[false]<ul class=\"has-text-color has--color wp-block-page-list\"><li class=\"wp-block-pages-list__"
                    + "item has-child wp-block-navigation-item open-on-hover-click\"><a class=\"wp-block-pages-list__item"
                    + "__link wp-block-navigation-item__content\" href=\"{home}/?page_id={contact}\">Contact</a><button ar"
                    + "ia-label=\"Contact submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu_"
                    + "_toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" vi"
                    + "ewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8"
                    + "L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-contai"
                    + "ner\"><li class=\"wp-block-pages-list__item wp-block-navigation-item open-on-hover-click has-text-"
                    + "color has--color\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" h"
                    + "ref=\"{home}/?page_id={team}\">Team</a></li></ul></li></ul>"
                    + "[null]<ul class=\"has-text-color has--color wp-block-page-list\"><li class=\"wp-block-pages-list__i"
                    + "tem has-child wp-block-navigation-item open-on-hover-click\"><a class=\"wp-block-pages-list__item_"
                    + "_link wp-block-navigation-item__content\" href=\"{home}/?page_id={contact}\">Contact</a><button ari"
                    + "a-label=\"Contact submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__"
                    + "toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" vie"
                    + "wBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L"
                    + "10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-contain"
                    + "er\"><li class=\"wp-block-pages-list__item wp-block-navigation-item open-on-hover-click has-text-c"
                    + "olor has--color\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" hr"
                    + "ef=\"{home}/?page_id={team}\">Team</a></li></ul></li></ul>"
                    + "[zero]<ul style=\"background-color: 0\" class=\"has-text-color has-0-color has-background wp-block-"
                    + "page-list\"><li class=\"wp-block-pages-list__item has-child wp-block-navigation-item open-on-hover"
                    + "-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home"
                    + "}/?page_id={contact}\">Contact</a><button aria-label=\"Contact submenu\" class=\"wp-block-navigation"
                    + "__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www"
                    + ".w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focu"
                    + "sable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul"
                    + " class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item wp-block-na"
                    + "vigation-item open-on-hover-click has-text-color has-0-color has-background\" style=\"background-c"
                    + "olor: 0;\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{ho"
                    + "me}/?page_id={team}\">Team</a></li></ul></li></ul>";

    /** WordPress's output. */
    private static final String P_COLOUR_LIST3 =
            "<ul style=\"color: Array\" class=\"has-text-color wp-block-page-list\"><li class=\"wp-block-pages-lis"
                    + "t__item wp-block-navigation-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link "
                    + "wp-block-navigation-item__content\" href=\"{home}/?page_id={contact}\">Contact</a></li></ul>";

    /** WordPress's output. */
    private static final String P_COLOUR_LIST4 =
            "<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item has-child wp-block-navigatio"
                    + "n-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__"
                    + "content\" href=\"{home}/?page_id={contact}\">Contact</a><button aria-label=\"Contact submenu\" class="
                    + "\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><s"
                    + "vg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" ari"
                    + "a-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></pat"
                    + "h></svg></button><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-li"
                    + "st__item wp-block-navigation-item open-on-hover-click has-text-color\" style=\"color: Array;\"><a c"
                    + "lass=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={"
                    + "team}\">Team</a></li></ul></li></ul>";

    /** WordPress's output. */
    private static final String P_IN_SUBMENU =
            "<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-na"
                    + "vigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">Pages</span></a>"
                    + "<ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-blo"
                    + "ck-pages-list__item has-child \"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id"
                    + "={contact}\">Contact</a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pa"
                    + "ges-list__item \"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={team}\">Team</"
                    + "a></li></ul></li></ul></li><li class=\"wp-block-navigation-item has-child wp-block-navigation-lin"
                    + "k\"><a class=\"wp-block-navigation-item__content\"  href=\"/l\"><span class=\"wp-block-navigation-item"
                    + "__label\">L</span></a><ul class=\"wp-block-navigation__submenu-container\"><ul class=\"wp-block-page"
                    + "-list\"><li class=\"wp-block-pages-list__item has-child\"><a class=\"wp-block-pages-list__item__link"
                    + "\" href=\"{home}/?page_id={contact}\">Contact</a><ul class=\"wp-block-navigation__submenu-container\""
                    + "><li class=\"wp-block-pages-list__item \"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/"
                    + "?page_id={team}\">Team</a></li></ul></li></ul></ul></li>";

    /** WordPress's output. */
    private static final String P_IN_SUBMENU_CTX =
            "[hover]<li class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-sub"
                    + "menu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-it"
                    + "em__label\">Pages</span></a><button aria-label=\"Pages submenu\" class=\"wp-block-navigation__submen"
                    + "u-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/"
                    + "2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"f"
                    + "alse\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\""
                    + "wp-block-navigation__submenu-container has-text-color has-base-color wp-block-navigation-submenu"
                    + "\"><li class=\"wp-block-pages-list__item has-child wp-block-navigation-item open-on-hover-click ha"
                    + "s-text-color has-base-color\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item_"
                    + "_content\" href=\"{home}/?page_id={contact}\">Contact</a><button aria-label=\"Contact submenu\" class"
                    + "=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><"
                    + "svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" ar"
                    + "ia-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></pa"
                    + "th></svg></button><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-l"
                    + "ist__item wp-block-navigation-item open-on-hover-click has-text-color has-base-color\"><a class=\""
                    + "wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={team}\""
                    + ">Team</a></li></ul></li></ul></li>"
                    + "[click]<li class=\"wp-block-navigation-item has-child open-on-click wp-block-navigation-submenu\">"
                    + "<button aria-label=\"Pages submenu\" class=\"wp-block-navigation-item__content wp-block-navigation-"
                    + "submenu__toggle\" aria-expanded=\"false\"><span class=\"wp-block-navigation-item__label\">Pages</span"
                    + "></button><span class=\"wp-block-navigation__submenu-icon\"><svg xmlns=\"http://www.w3.org/2000/svg"
                    + "\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><p"
                    + "ath d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></span><ul class=\"wp-block-n"
                    + "avigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-pages-list__item h"
                    + "as-child wp-block-navigation-item open-on-click \"><button aria-label=\"Contact submenu\" class=\" w"
                    + "p-block-navigation-item__content wp-block-navigation-submenu__toggle\" aria-expanded=\"false\">Cont"
                    + "act</button><span class=\"wp-block-page-list__submenu-icon wp-block-navigation__submenu-icon\"><sv"
                    + "g xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria"
                    + "-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path"
                    + "></svg></span><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list_"
                    + "_item wp-block-navigation-item open-on-click \"><a class=\"wp-block-pages-list__item__link wp-bloc"
                    + "k-navigation-item__content\" href=\"{home}/?page_id={team}\">Team</a></li></ul></li></ul></li>";

    /** WordPress's output. */
    private static final String P_PL_PARENT_CTX =
            "[hover]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item has-child wp-block-na"
                    + "vigation-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation"
                    + "-item__content\" href=\"{home}/?page_id={team}\">Team</a><button aria-label=\"Team submenu\" class=\"w"
                    + "p-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg"
                    + " xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-"
                    + "hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path>"
                    + "</svg></button><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list"
                    + "__item wp-block-navigation-item open-on-hover-click has-text-color has-base-color\"><a class=\"wp-"
                    + "block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={deep}\">De"
                    + "ep</a></li></ul></li></ul>"
                    + "[click]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item has-child wp-block-na"
                    + "vigation-item open-on-click\"><button aria-label=\"Team submenu\" class=\" wp-block-navigation-item_"
                    + "_content wp-block-navigation-submenu__toggle\" aria-expanded=\"false\">Team</button><span class=\"wp"
                    + "-block-page-list__submenu-icon wp-block-navigation__submenu-icon\"><svg xmlns=\"http://www.w3.org/"
                    + "2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"f"
                    + "alse\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></span><ul class=\"wp"
                    + "-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item wp-block-navigation-i"
                    + "tem open-on-click \"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\""
                    + " href=\"{home}/?page_id={deep}\">Deep</a></li></ul></li></ul>"
                    + "[sub]<li class=\"wp-block-pages-list__item has-child \"><a class=\"wp-block-pages-list__item__link\""
                    + " href=\"{home}/?page_id={team}\">Team</a><ul class=\"wp-block-navigation__submenu-container\"><li cl"
                    + "ass=\"wp-block-pages-list__item \"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_i"
                    + "d={deep}\">Deep</a></li></ul></li>";

    /** WordPress's output. */
    private static final String P_NONE = "[ctx][sub]";

    /** WordPress's output. */
    private static final String P_ONLY_PRIVATE = "";

    /** WordPress's output. */
    private static final String P_SUPPORTS =
            "[0]<ul class=\"c1 c2 wp-block-page-list\" id=\"anc\"><li class=\"wp-block-pages-list__item\"><a class="
                    + "\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={one}\">One</a></li></ul>"
                    + "[1]<ul style=\"line-height:2\" class=\"wp-block-page-list has-large-font-size\"><li class=\"wp-block-"
                    + "pages-list__item\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={one}\">One</a"
                    + "></li></ul>"
                    + "[2]<ul class=\"wp-block-page-list has-text-color has-accent-1-color has-background has-base-backg"
                    + "round-color\"><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-list__item__link\" hr"
                    + "ef=\"{home}/?page_id={one}\">One</a></li></ul>"
                    + "[3]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages"
                    + "-list__item__link\" href=\"{home}/?page_id={one}\">One</a></li></ul>"
                    + "[end]";

    /** WordPress's output. */
    private static final String P_ITEMS =
            "<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item has-child\"><a class=\"wp-bloc"
                    + "k-pages-list__item__link\" href=\"{home}/?page_id={contact}\">Contact</a><ul class=\"wp-block-naviga"
                    + "tion__submenu-container\"><li class=\"wp-block-pages-list__item \"><a class=\"wp-block-pages-list__i"
                    + "tem__link\" href=\"{home}/?page_id={team}\">Team</a></li></ul></li></ul>";

    /** WordPress's output. */
    private static final String P_ACTIVE_TERM =
            "<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-li"
                    + "st__item__link\" href=\"{home}/?page_id={about}\">About</a></li><li class=\"wp-block-pages-list__ite"
                    + "m current-menu-ancestor has-child\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page"
                    + "_id={contact}\">Contact</a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block"
                    + "-pages-list__item current-menu-item has-child \"><a class=\"wp-block-pages-list__item__link\" href="
                    + "\"{home}/?page_id={team}\" aria-current=\"page\">Team</a><ul class=\"wp-block-navigation__submenu-con"
                    + "tainer\"><li class=\"wp-block-pages-list__item \"><a class=\"wp-block-pages-list__item__link\" href=\""
                    + "{home}/?page_id={deep}\">Deep</a></li></ul></li></ul></li><li class=\"wp-block-pages-list__item\"><"
                    + "a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={html}\">A <em>\"quoted\"</em> &amp"
                    + "; x page</a></li><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-list__item__link"
                    + "\" href=\"{home}/?page_id={untitled}\">(no title)</a></li></ul>";

    /** WordPress's output. */
    private static final String P_ACTIVE_POST =
            "<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-li"
                    + "st__item__link\" href=\"{home}/?page_id={about}\">About</a></li><li class=\"wp-block-pages-list__ite"
                    + "m has-child\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={contact}\">Contact"
                    + "</a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item has-"
                    + "child \"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={team}\">Team</a><ul cla"
                    + "ss=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item \"><a class=\"wp-"
                    + "block-pages-list__item__link\" href=\"{home}/?page_id={deep}\">Deep</a></li></ul></li></ul></li><li"
                    + " class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page"
                    + "_id={html}\">A <em>\"quoted\"</em> &amp; x page</a></li><li class=\"wp-block-pages-list__item\"><a cl"
                    + "ass=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={untitled}\">(no title)</a></li></ul>";

    /** WordPress's output. */
    private static final String P_ACTIVE_TEAM =
            "<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-li"
                    + "st__item__link\" href=\"{home}/?page_id={about}\">About</a></li><li class=\"wp-block-pages-list__ite"
                    + "m current-menu-ancestor has-child\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page"
                    + "_id={contact}\">Contact</a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block"
                    + "-pages-list__item current-menu-item has-child \"><a class=\"wp-block-pages-list__item__link\" href="
                    + "\"{home}/?page_id={team}\" aria-current=\"page\">Team</a><ul class=\"wp-block-navigation__submenu-con"
                    + "tainer\"><li class=\"wp-block-pages-list__item \"><a class=\"wp-block-pages-list__item__link\" href=\""
                    + "{home}/?page_id={deep}\">Deep</a></li></ul></li></ul></li><li class=\"wp-block-pages-list__item\"><"
                    + "a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={html}\">A <em>\"quoted\"</em> &amp"
                    + "; x page</a></li><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-list__item__link"
                    + "\" href=\"{home}/?page_id={untitled}\">(no title)</a></li></ul>";

    /** WordPress's output. */
    private static final String P_ACTIVE_PRIVATE =
            "<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-li"
                    + "st__item__link\" href=\"{home}/?page_id={about}\">About</a></li><li class=\"wp-block-pages-list__ite"
                    + "m has-child\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={contact}\">Contact"
                    + "</a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item has-"
                    + "child \"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={team}\">Team</a><ul cla"
                    + "ss=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item \"><a class=\"wp-"
                    + "block-pages-list__item__link\" href=\"{home}/?page_id={deep}\">Deep</a></li></ul></li></ul></li><li"
                    + " class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page"
                    + "_id={html}\">A <em>\"quoted\"</em> &amp; x page</a></li><li class=\"wp-block-pages-list__item\"><a cl"
                    + "ass=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={untitled}\">(no title)</a></li></ul>";

    /** WordPress's output. */
    private static final String P_ACTIVE_AUTHOR =
            "<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item current-menu-item has-child\""
                    + "><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={one}\" aria-current=\"page\">One"
                    + "</a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item \"><a"
                    + " class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={kid}\">Kid</a></li></ul></li></ul"
                    + ">";

    /** WordPress's output. */
    private static final String P_ACTIVE_KID_AUTHOR =
            "<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item current-menu-ancestor has-ch"
                    + "ild\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={top}\">Top</a><ul class=\"w"
                    + "p-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item current-menu-item \">"
                    + "<a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={one}\" aria-current=\"page\">One<"
                    + "/a></li></ul></li></ul>";

    /** WordPress's output. */
    private static final String A_ATTACHMENT =
            "<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item has-child\"><a class=\"wp-bloc"
                    + "k-pages-list__item__link\" href=\"{home}/?page_id={contact}\">Contact</a><ul class=\"wp-block-naviga"
                    + "tion__submenu-container\"><li class=\"wp-block-pages-list__item \"><a class=\"wp-block-pages-list__i"
                    + "tem__link\" href=\"{home}/?page_id={team}\">Team</a></li></ul></li><li class=\"wp-block-pages-list__"
                    + "item\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={other}\">Other</a></li></"
                    + "ul>";

    /** WordPress's output. */
    private static final String A_POST_CHILD =
            "<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item has-child\"><a class=\"wp-bloc"
                    + "k-pages-list__item__link\" href=\"{home}/?page_id={contact}\">Contact</a><ul class=\"wp-block-naviga"
                    + "tion__submenu-container\"><li class=\"wp-block-pages-list__item \"><a class=\"wp-block-pages-list__i"
                    + "tem__link\" href=\"{home}/?page_id={team}\">Team</a></li></ul></li><li class=\"wp-block-pages-list__"
                    + "item\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={other}\">Other</a></li></"
                    + "ul>";

    /** WordPress's output. */
    private static final String A_PRIVATE_KID =
            "<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item has-child\"><a class=\"wp-bloc"
                    + "k-pages-list__item__link\" href=\"{home}/?page_id={contact}\">Contact</a><ul class=\"wp-block-naviga"
                    + "tion__submenu-container\"><li class=\"wp-block-pages-list__item \"><a class=\"wp-block-pages-list__i"
                    + "tem__link\" href=\"{home}/?page_id={team}\">Team</a></li></ul></li><li class=\"wp-block-pages-list__"
                    + "item\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={other}\">Other</a></li></"
                    + "ul>";

    /** WordPress's output. */
    private static final String A_PRIVATE =
            "<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item has-child\"><a class=\"wp-bloc"
                    + "k-pages-list__item__link\" href=\"{home}/?page_id={contact}\">Contact</a><ul class=\"wp-block-naviga"
                    + "tion__submenu-container\"><li class=\"wp-block-pages-list__item \"><a class=\"wp-block-pages-list__i"
                    + "tem__link\" href=\"{home}/?page_id={team}\">Team</a></li></ul></li><li class=\"wp-block-pages-list__"
                    + "item\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={other}\">Other</a></li></"
                    + "ul>";

    /** WordPress's output. */
    private static final String A_TERM_PRIVATE_KID =
            "<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item has-child\"><a class=\"wp-bloc"
                    + "k-pages-list__item__link\" href=\"{home}/?page_id={contact}\">Contact</a><ul class=\"wp-block-naviga"
                    + "tion__submenu-container\"><li class=\"wp-block-pages-list__item \"><a class=\"wp-block-pages-list__i"
                    + "tem__link\" href=\"{home}/?page_id={team}\">Team</a></li></ul></li><li class=\"wp-block-pages-list__"
                    + "item\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={other}\">Other</a></li></"
                    + "ul>";

    /** WordPress's output. */
    private static final String A_LOOP =
            "<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-li"
                    + "st__item__link\" href=\"{home}/?page_id={top}\">Top</a></li></ul>";

    /** WordPress's output. */
    private static final String A_LOOP_VIEW =
            "<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item current-menu-ancestor has-ch"
                    + "ild\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={top}\">Top</a><ul class=\"w"
                    + "p-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item current-menu-ancesto"
                    + "r has-child \"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={self}\">Self</a><"
                    + "ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item current-m"
                    + "enu-item \"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={kid}\" aria-current="
                    + "\"page\">Kid</a></li></ul></li></ul></li></ul>";

    /** WordPress's output. */
    private static final String P_PAGE_ON_FRONT_STR =
            "<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item menu-item-home\"><a class=\"wp"
                    + "-block-pages-list__item__link\" href=\"{home}/?page_id={a}\">A</a></li></ul>";

    /** WordPress's output. */
    private static final String P_RAW_TITLES =
            "<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item has-child\"><a class=\"wp-bloc"
                    + "k-pages-list__item__link\" href=\"{home}/?page_id={sp0}\"> 0 </a><ul class=\"wp-block-navigation__su"
                    + "bmenu-container\"><li class=\"wp-block-pages-list__item \"><a class=\"wp-block-pages-list__item__lin"
                    + "k\" href=\"{home}/?page_id={sp0k}\">k</a></li></ul></li><li class=\"wp-block-pages-list__item has-ch"
                    + "ild\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={padx}\">  x  </a><ul class"
                    + "=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item \"><a class=\"wp-bl"
                    + "ock-pages-list__item__link\" href=\"{home}/?page_id={padxk}\">k</a></li></ul></li><li class=\"wp-blo"
                    + "ck-pages-list__item has-child\"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id="
                    + "{tab}\">\t</a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__i"
                    + "tem \"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={tabk}\">k</a></li></ul></"
                    + "li><li class=\"wp-block-pages-list__item has-child\"><a class=\"wp-block-pages-list__item__link\" hr"
                    + "ef=\"{home}/?page_id={sp}\"> </a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-"
                    + "block-pages-list__item \"><a class=\"wp-block-pages-list__item__link\" href=\"{home}/?page_id={spk}\""
                    + ">k</a></li></ul></li><li class=\"wp-block-pages-list__item has-child\"><a class=\"wp-block-pages-li"
                    + "st__item__link\" href=\"{home}/?page_id={nl}\">\n</a><ul class=\"wp-block-navigation__submenu-contain"
                    + "er\"><li class=\"wp-block-pages-list__item \"><a class=\"wp-block-pages-list__item__link\" href=\"{hom"
                    + "e}/?page_id={nlk}\">k</a></li></ul></li></ul>"
                    + "[hover]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item has-child wp-block-na"
                    + "vigation-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation"
                    + "-item__content\" href=\"{home}/?page_id={sp0}\"> 0 </a><button aria-label=\"0 submenu\" class=\"wp-blo"
                    + "ck-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmln"
                    + "s=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidde"
                    + "n=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg"
                    + "></button><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__ite"
                    + "m wp-block-navigation-item open-on-hover-click \"><a class=\"wp-block-pages-list__item__link wp-bl"
                    + "ock-navigation-item__content\" href=\"{home}/?page_id={sp0k}\">k</a></li></ul></li><li class=\"wp-bl"
                    + "ock-pages-list__item has-child wp-block-navigation-item open-on-hover-click\"><a class=\"wp-block-"
                    + "pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={padx}\">  x  </a"
                    + "><button aria-label=\"x submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-sub"
                    + "menu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"1"
                    + "2\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00"
                    + "002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-c"
                    + "ontainer\"><li class=\"wp-block-pages-list__item wp-block-navigation-item open-on-hover-click \"><a"
                    + " class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id"
                    + "={padxk}\">k</a></li></ul></li><li class=\"wp-block-pages-list__item has-child wp-block-navigation"
                    + "-item open-on-hover-click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__c"
                    + "ontent\" href=\"{home}/?page_id={tab}\">\t</a><button aria-label=\" submenu\" class=\"wp-block-navigati"
                    + "on__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://w"
                    + "ww.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" fo"
                    + "cusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><"
                    + "ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item wp-block-"
                    + "navigation-item open-on-hover-click \"><a class=\"wp-block-pages-list__item__link wp-block-navigat"
                    + "ion-item__content\" href=\"{home}/?page_id={tabk}\">k</a></li></ul></li><li class=\"wp-block-pages-l"
                    + "ist__item has-child wp-block-navigation-item open-on-hover-click\"><a class=\"wp-block-pages-list_"
                    + "_item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={sp}\"> </a><button aria-lab"
                    + "el=\" submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria"
                    + "-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12"
                    + " 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stro"
                    + "ke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container\"><li clas"
                    + "s=\"wp-block-pages-list__item wp-block-navigation-item open-on-hover-click \"><a class=\"wp-block-p"
                    + "ages-list__item__link wp-block-navigation-item__content\" href=\"{home}/?page_id={spk}\">k</a></li>"
                    + "</ul></li><li class=\"wp-block-pages-list__item has-child wp-block-navigation-item open-on-hover-"
                    + "click\"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" href=\"{home}"
                    + "/?page_id={nl}\">\n</a><button aria-label=\" submenu\" class=\"wp-block-navigation__submenu-icon wp-b"
                    + "lock-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" w"
                    + "idth=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path"
                    + " d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-na"
                    + "vigation__submenu-container\"><li class=\"wp-block-pages-list__item wp-block-navigation-item open-"
                    + "on-hover-click \"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" hr"
                    + "ef=\"{home}/?page_id={nlk}\">k</a></li></ul></li></ul>"
                    + "[click]<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item has-child wp-block-na"
                    + "vigation-item open-on-click\"><button aria-label=\"0 submenu\" class=\" wp-block-navigation-item__co"
                    + "ntent wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"> 0 </button><span class=\"wp-blo"
                    + "ck-page-list__submenu-icon wp-block-navigation__submenu-icon\"><svg xmlns=\"http://www.w3.org/2000"
                    + "/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false"
                    + "\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></span><ul class=\"wp-blo"
                    + "ck-navigation__submenu-container\"><li class=\"wp-block-pages-list__item wp-block-navigation-item "
                    + "open-on-click \"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__content\" hre"
                    + "f=\"{home}/?page_id={sp0k}\">k</a></li></ul></li><li class=\"wp-block-pages-list__item has-child wp"
                    + "-block-navigation-item open-on-click\"><button aria-label=\"x submenu\" class=\" wp-block-navigation"
                    + "-item__content wp-block-navigation-submenu__toggle\" aria-expanded=\"false\">  x  </button><span cl"
                    + "ass=\"wp-block-page-list__submenu-icon wp-block-navigation__submenu-icon\"><svg xmlns=\"http://www."
                    + "w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focus"
                    + "able=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></span><ul cl"
                    + "ass=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item wp-block-navig"
                    + "ation-item open-on-click \"><a class=\"wp-block-pages-list__item__link wp-block-navigation-item__c"
                    + "ontent\" href=\"{home}/?page_id={padxk}\">k</a></li></ul></li><li class=\"wp-block-pages-list__item "
                    + "has-child wp-block-navigation-item open-on-click\"><button aria-label=\" submenu\" class=\" wp-block"
                    + "-navigation-item__content wp-block-navigation-submenu__toggle\" aria-expanded=\"false\">\t</button><"
                    + "span class=\"wp-block-page-list__submenu-icon wp-block-navigation__submenu-icon\"><svg xmlns=\"http"
                    + "://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true"
                    + "\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></span"
                    + "><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item wp-bloc"
                    + "k-navigation-item open-on-click \"><a class=\"wp-block-pages-list__item__link wp-block-navigation-"
                    + "item__content\" href=\"{home}/?page_id={tabk}\">k</a></li></ul></li><li class=\"wp-block-pages-list_"
                    + "_item has-child wp-block-navigation-item open-on-click\"><button aria-label=\" submenu\" class=\" wp"
                    + "-block-navigation-item__content wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"> </bu"
                    + "tton><span class=\"wp-block-page-list__submenu-icon wp-block-navigation__submenu-icon\"><svg xmlns"
                    + "=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden"
                    + "=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg>"
                    + "</span><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__item w"
                    + "p-block-navigation-item open-on-click \"><a class=\"wp-block-pages-list__item__link wp-block-navig"
                    + "ation-item__content\" href=\"{home}/?page_id={spk}\">k</a></li></ul></li><li class=\"wp-block-pages-"
                    + "list__item has-child wp-block-navigation-item open-on-click\"><button aria-label=\" submenu\" class"
                    + "=\" wp-block-navigation-item__content wp-block-navigation-submenu__toggle\" aria-expanded=\"false\">"
                    + "\n</button><span class=\"wp-block-page-list__submenu-icon wp-block-navigation__submenu-icon\"><svg "
                    + "xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-h"
                    + "idden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path><"
                    + "/svg></span><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-pages-list__i"
                    + "tem wp-block-navigation-item open-on-click \"><a class=\"wp-block-pages-list__item__link wp-block-"
                    + "navigation-item__content\" href=\"{home}/?page_id={nlk}\">k</a></li></ul></li></ul>";
}
