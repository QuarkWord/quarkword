package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.arc.Arc;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.core.UserId;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.QuarkWordPrincipal;
import org.quarkword.security.UserProfile;

/**
 * {@code core/navigation-submenu} on both databases, with the values WordPress 7.1.3 gives for the same markup,
 * context and request (its php runs; no output holds a post id): the item's link or toggle button in each submenu
 * mode, which items a post's status hides, the current item and its ancestors, the overlay colours of the submenu's
 * list, and the colour support WordPress switches on for the rest of the request once a submenu with a submenu has
 * rendered. Context cases render each top-level block with the context a navigation gives, in one request.
 */
class NavigationSubmenuDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            NavigationSubmenuDbTest.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class);

    private static final ObjectMapper JSON = new ObjectMapper();

    /** The child link of most cases. */
    private static final String KID = link("{'label':'c','url':'/c'}");

    private static final String COLOURS = "'textColor':'accent-1','backgroundColor':'base'";

    private static final String CUSTOM = "'style':{'color':{'text':'#123456','background':'#abcdef'}}";

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    BlockRendering rendering;

    @Inject
    BlockRenders renders;

    @AfterEach
    void cleanUp() throws Exception {
        fixtures.cleanUp();
    }

    @Test
    void hoverAndAlways() throws Exception {
        // the item is a link (href only for a URL PHP calls not empty, esc_url without maybe_urldecode, then the
        // link attributes); the toggle button follows when there is a submenu and the icon is shown; hover with the
        // icon gives open-on-hover-click, always gives open-always; the toggle's label is the stripped label
        assertThat(contexts(MODES_MARKUP, modes())).isEqualTo(B_MODES);
        // the navigation's overlay colours on the submenu's list, the support class after them
        assertThat(inContext(
                        submenu("{'label':'P','url':'/p'}", KID),
                        "{'overlayTextColor':'base','customOverlayBackgroundColor':'#111','showSubmenuIcon':true}"))
                .isEqualTo(C_OVERLAY);
        // labels that strip to nothing, keep their entities, or lose a style element's text
        assertThat(inContext(
                        submenu("{'label':' ','url':'/a'}", KID)
                                + submenu("{'label':'<b></b>','url':'/b'}", KID)
                                + submenu("{'label':'&amp; &lt;x&gt; &quot; \\u0027','url':'/c'}", KID)
                                + submenu("{'label':'<style>s</style>t','url':'/d'}", KID),
                        "{'showSubmenuIcon':true}"))
                .isEqualTo(L_SPACE);
        // a hostile label in the toggle's label, white space kept, and the current page's item
        PostSnapshot about = fixtures.create(PostFixtures.page("About", ""));
        String hostile = submenu(
                        "{'label':'\\\"><script>alert(1)</script><img src=x onerror=y> & <b>b</b>','url':'/h'}", KID)
                + submenu("{'label':'a\\nb\\tc  d','url':'/w'}", KID)
                + submenu("{'label':'cur','kind':'post-type','type':'page','id':" + id(about) + ",'url':'/c'}", KID);
        assertThat(inContext(
                        Optional.empty(),
                        Optional.of(TestMainQueries.singular(about)),
                        hostile,
                        "{'submenuVisibility':'hover','showSubmenuIcon':true}"))
                .isEqualTo(B_HOVER_HOSTILE);
    }

    @Test
    void clickMode() throws Exception {
        // the item is a toggle button holding the label and the description, with no URL and no link attributes;
        // the chevron follows when there is a submenu, whatever showSubmenuIcon says; a submenu whose children all
        // render nothing has no has-child and no list; the current item has no aria-current on its button
        PostSnapshot about = fixtures.create(PostFixtures.page("About", ""));
        PostSnapshot draft = fixtures.create(PostFixtures.page("Draft", "").status("draft"));
        String markup = submenu(
                        "{'label':'P','url':'https://example.com/p','description':'<b>d</b>','title':'T','rel':'r',"
                                + "'opensInNewTab':true}",
                        KID)
                + submenu(
                        "{'label':'Empty','url':'https://example.com/e'}",
                        link("{'label':'Draft','id':" + id(draft) + ",'kind':'post-type','url':'/d'}"))
                + submenu("{'label':'\\\"><script>alert(1)</script><img src=x onerror=y>','url':'/h'}", KID)
                + submenu("{'label':'cur','kind':'post-type','type':'page','id':" + id(about) + ",'url':'/c'}", KID);
        assertThat(inContext(
                        Optional.empty(),
                        Optional.of(TestMainQueries.singular(about)),
                        markup,
                        "{'submenuVisibility':'click','showSubmenuIcon':true}"))
                .isEqualTo(B_CLICK);
    }

    @Test
    void noUrlDecode() {
        // the submenu's URL goes through esc_url only: a double-encoded query stays encoded (a navigation link
        // decodes it); javascript: gives an empty href; "0", "" and a number give none; spaces become %20
        assertThat(render(Optional.empty(), Optional.empty(), ATTRS_MARKUP)).isEqualTo(A_ATTRS);
    }

    @Test
    void labelsAndSupports() {
        // an empty, "0", missing, numeric or boolean label writes nothing; a space is a label; a NUL is dropped
        assertThat(render(Optional.empty(), Optional.empty(), LABELS_MARKUP)).isEqualTo(A_LABELS);
        assertThat(render(
                        Optional.empty(),
                        Optional.empty(),
                        "[0]" + submenu("{'label':'a\\u0000b','url':'/x\\u0000y','description':'d\\u0000e'}", KID)
                                + "[end]"))
                .isEqualTo(H_NUL);
        // the wrapper's support attributes (class name, anchor, typography) on the item and on its list
        assertThat(render(
                        Optional.empty(),
                        Optional.empty(),
                        "[0]"
                                + submenu("{'label':'cls','className':'c1 c2','anchor':'anc','url':'/c'}", KID)
                                + "[1]"
                                + submenu(
                                        "{'label':'font','fontSize':'large','style':{'typography':"
                                                + "{'lineHeight':'2','fontSize':'20px'}},'url':'/f'}",
                                        KID)
                                + "[2]"
                                + submenu("{'label':'leafcls','className':'c3','anchor':'a2','url':'/l'}", null)
                                + "[end]"))
                .isEqualTo(A_SUPPORTS);
    }

    @Test
    void hiddenItems() throws Exception {
        // a post-type item with a numeric id renders only for a published post, whoever views; other ids render
        PostSnapshot about = fixtures.create(PostFixtures.page("About", ""));
        PostSnapshot draft = fixtures.create(PostFixtures.page("Draft", "").status("draft"));
        PostSnapshot secret = fixtures.create(PostFixtures.page("Secret", "").status("private"));
        long d = id(draft);
        String markup = "[0]"
                + submenu("{'label':'about','kind':'post-type','type':'page','id':" + id(about) + ",'url':'/1'}", KID)
                + "[1]" + submenu("{'label':'draft','kind':'post-type','id':" + d + ",'url':'/2'}", KID)
                + "[2]" + submenu("{'label':'private','type':'page','id':" + id(secret) + ",'url':'/3'}", KID)
                + "[3]" + submenu("{'label':'missing','kind':'post-type','id':2147483000,'url':'/4'}", KID)
                + "[4]" + submenu("{'label':'custom','kind':'custom','id':" + d + ",'url':'/5'}", KID)
                + "[5]" + submenu("{'label':'zero','kind':'post-type','id':0,'url':'/6'}", KID)
                + "[6]" + submenu("{'label':'sid','kind':'post-type','id':'" + d + "','url':'/7'}", KID)
                + "[7]" + submenu("{'label':'neg','kind':'post-type','id':-1,'url':'/8'}", KID)
                + "[8]" + submenu("{'label':'str','kind':'post-type','id':'7abc','url':'/9'}", KID)
                + "[end]";
        assertThat(render(Optional.empty(), Optional.empty(), markup)).isEqualTo(A_RENDER);
        String admin = "[0]" + submenu("{'label':'draft','kind':'post-type','id':" + d + ",'url':'/2'}", KID)
                + "[1]" + submenu("{'label':'private','type':'page','id':" + id(secret) + ",'url':'/3'}", KID)
                + "[end]";
        assertThat(render(Optional.of(administrator()), Optional.empty(), admin))
                .isEqualTo(A_RENDER_ADMIN);
        // the id as PHP casts it
        String casts = "[0]" + submenu("{'label':'big','kind':'post-type','id':9223372036854775807,'url':'/b'}", KID)
                + "[1]" + submenu("{'label':'exp','kind':'post-type','id':" + id(about) + ".0,'url':'/e'}", KID)
                + "[2]" + submenu("{'label':'obj','kind':'post-type','id':{'a':1},'url':'/o'}", KID)
                + "[3]" + submenu("{'label':'sp','kind':'post-type','id':' " + d + "','url':'/sp'}", KID)
                + "[4]" + submenu("{'label':'true','kind':'post-type','id':true,'url':'/t'}", KID)
                + "[end]";
        assertThat(render(Optional.empty(), Optional.empty(), casts)).isEqualTo(H_CASTS);
    }

    @Test
    void currentAndTheGlobalPost() throws Exception {
        // on a page: id 0 names the global post; the page's item is current, with aria-current on its link; an item
        // holding the current item is its ancestor, after the support class
        PostSnapshot about = fixtures.create(PostFixtures.page("About", ""));
        long a = id(about);
        String child = link("{'label':'child','kind':'post-type','type':'page','id':" + a + ",'url':'/ch'}");
        String markup = "[0]" + submenu("{'label':'zero','kind':'post-type','id':0,'url':'/z'}", KID)
                + "[1]" + submenu("{'label':'cur','kind':'post-type','type':'page','id':" + a + ",'url':'/c'}", KID)
                + "[2]"
                + submenu("{'label':'curleaf','kind':'post-type','type':'page','id':" + a + ",'url':'/cl'}", null)
                + "[3]" + submenu("{'label':'parent','url':'/p'}", child)
                + "[4]" + submenu("{'label':'both','kind':'post-type','type':'page','id':" + a + ",'url':'/b'}", child)
                + "[5]" + submenu("{'label':'tax','kind':'taxonomy','id':" + a + ",'url':'/t'}", KID)
                + "[end]";
        assertThat(render(Optional.empty(), Optional.of(TestMainQueries.singular(about)), markup))
                .isEqualTo(A_GLOBAL);
    }

    @Test
    void nestingNotEnforced() {
        // maxNestingLevel is passed down but not enforced: three submenus deep under a level of 2
        String markup = submenu(
                "{'label':'L1','url':'/1'}",
                submenu(
                        "{'label':'L2','url':'/2'}",
                        submenu("{'label':'L3','url':'/3'}", link("{'label':'L4','url':'/L4'}"))));
        assertThat(inContext(markup, "{'maxNestingLevel':2,'showSubmenuIcon':true,'submenuVisibility':'hover'}"))
                .isEqualTo(B_NESTING);
    }

    @Test
    void ancestorBySubstring() throws Exception {
        // current-menu-ancestor when the submenu's HTML holds the text current-menu-item, even in a label; not for
        // the submenu's own description; added last, once, compared case-sensitively
        PostSnapshot draft = fixtures.create(PostFixtures.page("Draft", "").status("draft"));
        String markup = "[0]"
                + submenu(
                        "{'label':'hidden','url':'/h'}",
                        link("{'label':'D','kind':'post-type','id':" + id(draft) + ",'url':'/d'}"))
                + "[1]" + submenu("{'label':'ws','url':'/w'}", "\n  \n")
                + "[2]" + submenu("{'label':'p','url':'/p'}", "<p> </p>\n")
                + "[3]" + submenu("{'label':'nest','url':'/n'}", submenu("{'label':'inner','url':'/i'}", KID))
                + "[4]" + submenu("{'label':'anc','url':'/a'}", link("{'label':'about current-menu-item','url':'/c'}"))
                + "[5]" + submenu("{'label':'anc2','url':'/a2','description':'current-menu-item'}", KID)
                + "[end]";
        assertThat(render(Optional.empty(), Optional.empty(), markup)).isEqualTo(A_CHILDREN);
        String current = link("{'label':'x current-menu-item','url':'/x'}");
        String classes = "[0]" + submenu("{'label':'a','url':'/a','className':'c1'}", current)
                + "[1]" + submenu("{'label':'b','url':'/b','className':'current-menu-ancestor'}", current)
                + "[2]" + submenu("{'label':'c','url':'/c','anchor':'z','fontSize':'large'}", current)
                + "[3]" + submenu("{'label':'d','url':'/d','className':'CURRENT-MENU-ANCESTOR'}", current)
                + "[end]";
        assertThat(render(Optional.empty(), Optional.empty(), classes)).isEqualTo(K_ANCESTOR);
        // every element of the item with the class wp-block-navigation-item gets the class, those a label or a
        // description keeps included; a match at the very start of the submenu's HTML does not count, one after it does
        assertThat(render(
                        Optional.empty(),
                        Optional.empty(),
                        submenu(
                                "{'label':'<span class=\\\"wp-block-navigation-item\\\">s</span>','url':'/a',"
                                        + "'description':'<span class=\\\"wp-block-navigation-item\\\">d</span>'}",
                                current)))
                .isEqualTo(R_ANC_SPAN);
        assertThat(render(
                        Optional.empty(),
                        Optional.empty(),
                        submenu("{'label':'A','url':'/a'}", "<!-- wp:html -->current-menu-item<!-- /wp:html -->")))
                .isEqualTo(R_ANC_POS0);
        assertThat(render(
                        Optional.empty(),
                        Optional.empty(),
                        submenu("{'label':'A','url':'/a'}", "<!-- wp:html --> current-menu-item<!-- /wp:html -->")))
                .isEqualTo(R_ANC_POS1);
        Map<String, String> modes = new LinkedHashMap<>();
        modes.put("click", "{'submenuVisibility':'click'}");
        modes.put("hover", "{'showSubmenuIcon':true}");
        assertThat(contexts(submenu("{'label':'a','url':'/a'}", current), modes))
                .isEqualTo(K_ANCESTOR_CTX);
    }

    @Test
    void legacyVisibilityWins() {
        // a set openSubmenusOnClick decides (not empty as PHP reads it: click; else hover); else submenuVisibility,
        // compared strictly (a wrong case, another type or an unknown mode is no mode); else hover
        Map<String, String> casts = new LinkedHashMap<>();
        casts.put("vis-bogus", "{'submenuVisibility':'bogus','showSubmenuIcon':true}");
        casts.put("vis-empty", "{'submenuVisibility':'','showSubmenuIcon':true}");
        casts.put("vis-Click", "{'submenuVisibility':'Click','showSubmenuIcon':true}");
        casts.put("vis-num", "{'submenuVisibility':5,'showSubmenuIcon':true}");
        casts.put("vis-null", "{'submenuVisibility':null,'showSubmenuIcon':true}");
        casts.put("legacy-0", "{'submenuVisibility':'always','openSubmenusOnClick':0,'showSubmenuIcon':true}");
        casts.put("legacy-1", "{'submenuVisibility':'always','openSubmenusOnClick':1,'showSubmenuIcon':true}");
        casts.put("legacy-s1", "{'openSubmenusOnClick':'1','showSubmenuIcon':true}");
        casts.put("legacy-s0", "{'submenuVisibility':'click','openSubmenusOnClick':'0','showSubmenuIcon':true}");
        casts.put("legacy-empty", "{'submenuVisibility':'click','openSubmenusOnClick':'','showSubmenuIcon':true}");
        casts.put("legacy-x", "{'openSubmenusOnClick':'x','showSubmenuIcon':true}");
        casts.put("legacy-list", "{'openSubmenusOnClick':[],'showSubmenuIcon':true}");
        casts.put("icon-0", "{'showSubmenuIcon':'0'}");
        casts.put("icon-1", "{'showSubmenuIcon':1}");
        casts.put("icon-s", "{'showSubmenuIcon':'no'}");
        casts.put("icon-click-0", "{'submenuVisibility':'click','showSubmenuIcon':0}");
        assertThat(contexts(submenu("{'label':'P','url':'/p'}", KID), casts)).isEqualTo(B_CASTS);
        Map<String, String> values = new LinkedHashMap<>();
        values.put("true", "{'submenuVisibility':true,'showSubmenuIcon':true}");
        values.put("zero", "{'submenuVisibility':0,'showSubmenuIcon':true}");
        values.put("false", "{'submenuVisibility':false,'showSubmenuIcon':true}");
        values.put("list", "{'submenuVisibility':['click'],'showSubmenuIcon':true}");
        values.put(
                "legacy-false-click",
                "{'submenuVisibility':'click','openSubmenusOnClick':false,'showSubmenuIcon':false}");
        assertThat(contexts(submenu("{'label':'P','url':'/p'}", KID), values)).isEqualTo(V_VALUES);
    }

    @Test
    void overlayColours() {
        // each overlay colour the context has replaces the block's own for the list (a named one wins over a custom
        // one); the list then gets the block's own colours too, support style first; the navigation's own colours
        // and fonts do not reach it
        String plain = submenu("{'label':'P','url':'/p'}", KID);
        assertThat(inContext(plain, "{'customOverlayTextColor':'#123','overlayBackgroundColor':'contrast'}"))
                .isEqualTo(C_OVERLAY_CUSTOM);
        assertThat(inContext(
                        plain,
                        "{'overlayTextColor':'base','customOverlayTextColor':'#123','overlayBackgroundColor':"
                                + "'contrast','customOverlayBackgroundColor':'#456'}"))
                .isEqualTo(C_OVERLAY_BOTH);
        String own = "'textColor':'accent-1','style':{'color':{'background':'#abcdef'}}";
        assertThat(inContext(
                        submenu("{'label':'A','url':'/a'," + own + "}", KID)
                                + submenu("{'label':'B','url':'/b'," + own + "}", KID),
                        "{'overlayTextColor':'base'}"))
                .isEqualTo(C_OWN_AND_OVERLAY);
        assertThat(inContext(
                        submenu(
                                "{'label':'A','url':'/a','backgroundColor':'base','style':{'color':{'text':'#abcdef'}}}",
                                KID),
                        "{'customOverlayTextColor':'#123456','customOverlayBackgroundColor':'#654321'}"))
                .isEqualTo(C_OWN_AND_OVERLAY_CUSTOM);
        assertThat(inContext(
                        plain,
                        "{'textColor':'base','customTextColor':'#111','backgroundColor':'contrast',"
                                + "'customBackgroundColor':'#222','fontSize':'large','customFontSize':30,'style':"
                                + "{'color':{'text':'#333'},'typography':{'fontSize':'9px'}}}"))
                .isEqualTo(C_NAV_COLORS);
        // values of other types, as the colour support casts them (a list slug is "Array", with PHP's warning)
        assertThat(inContext(
                        plain,
                        "{'overlayTextColor':5,'customOverlayBackgroundColor':['x'],'overlayBackgroundColor':''}"))
                .isEqualTo(C_OVERLAY_TYPES);
        Map<String, String> values = new LinkedHashMap<>();
        values.put("bg-empty", "{'overlayBackgroundColor':''}");
        values.put("bg-zero", "{'overlayBackgroundColor':'0'}");
        values.put("bg-null", "{'overlayBackgroundColor':null}");
        values.put("bg-false", "{'overlayBackgroundColor':false}");
        values.put("bg-true", "{'overlayBackgroundColor':true}");
        values.put("bg-int0", "{'overlayBackgroundColor':0}");
        values.put("cbg-empty", "{'customOverlayBackgroundColor':''}");
        values.put("cbg-zero", "{'customOverlayBackgroundColor':'0'}");
        values.put("cbg-list", "{'customOverlayBackgroundColor':['x']}");
        values.put("cbg-num", "{'customOverlayBackgroundColor':5}");
        values.put("tx-true", "{'overlayTextColor':true}");
        values.put("tx-list", "{'overlayTextColor':['a']}");
        values.put("tx-upper", "{'overlayTextColor':'Accent 1'}");
        values.put("ctx-space", "{'customOverlayTextColor':' #123 '}");
        assertThat(contexts(plain, values)).isEqualTo(O_VALUES);
        assertThat(inContext(
                        submenu("{'label':'P','url':'/p','textColor':'accent-1','backgroundColor':'base'}", KID),
                        "{'overlayTextColor':'','customOverlayBackgroundColor':''}"))
                .isEqualTo(O_OWN_OVERRIDES_OVERLAY_EMPTY);
        // a null custom overlay replaces the block's own custom colour with nothing
        String withOwn = submenu("{'label':'P','url':'/p','style':{'color':{'text':'#abcdef'}}}", KID);
        assertThat(inRequest(
                        Optional.empty(),
                        Optional.empty(),
                        scope -> "[t]"
                                + contextHere(plain, "{'customOverlayTextColor':null}")
                                + "[b]"
                                + contextHere(plain, "{'customOverlayBackgroundColor':null}")
                                + "[own]"
                                + contextHere(withOwn, "{'customOverlayTextColor':null}")))
                .isEqualTo(R_NULL_CUSTOM);
        // a style that is a list holds no colour; a custom overlay safecss drops whole gives no style attribute
        assertThat(inContext(
                        submenu("{'label':'P','url':'/p','style':['a','b']}", KID),
                        "{'customOverlayTextColor':'#123'}"))
                .isEqualTo(R_STYLE_LIST);
        assertThat(inContext(plain, "{'customOverlayTextColor':'url(javascript:x)'}"))
                .isEqualTo(R_UNSAFE_ONLY);
        // quotes in a slug, and a declaration in a custom value, as the colour support writes them
        assertThat(inContext(
                        plain,
                        "{'overlayTextColor':'a\\\" onmouseover=\\\"x','customOverlayBackgroundColor':"
                                + "'red;position:fixed','customOverlayTextColor':'url(javascript:x)'}"))
                .isEqualTo(C_OVERLAY_HOSTILE);
    }

    /**
     * The known difference D80: a saved {@code style.color} WordPress cannot write the custom overlay colour into
     * counts as absent, where WordPress stops the page. Pins QuarkWord's output.
     */
    @Test
    void anUnwritableStyleColourCountsAsAbsent() {
        // a saved style.color WordPress cannot write the custom overlay into (a text, a number or true) stops its
        // page; here it counts as absent, so the list gets the overlay colour alone, as for a style.color of false,
        // null or a list, which WordPress writes into
        String expected = "<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a"
                + " class=\"wp-block-navigation-item__content\" href=\"/p\"><span"
                + " class=\"wp-block-navigation-item__label\">P</span></a><ul style=\"color:#123\""
                + " class=\"wp-block-navigation__submenu-container has-text-color wp-block-navigation-submenu\">"
                + "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a"
                + " class=\"wp-block-navigation-item__content\"  href=\"/c\"><span"
                + " class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>";
        for (String color : new String[] {"'x'", "5", "true", "''", "'0'", "false", "null", "['a']"}) {
            assertThat(inContext(
                            submenu("{'label':'P','url':'/p','style':{'color':" + color + "}}", KID),
                            "{'customOverlayTextColor':'#123'}"))
                    .as("style.color %s", color)
                    .isEqualTo(expected);
        }
    }

    @Test
    void colourSupportFlag() throws Exception {
        // once a submenu with a submenu has rendered, every later submenu's item carries its own colours too; a
        // childless submenu, or one whose children all render nothing, does not switch it on
        String a = submenu("{'label':'A','url':'/a'}", KID);
        String b = submenu("{'label':'B','url':'/b'," + COLOURS + "}", KID);
        String bCustom = submenu("{'label':'C','url':'/c'," + CUSTOM + "}", KID);
        assertThat(render(
                        Optional.empty(),
                        Optional.empty(),
                        submenu("{'label':'A','url':'/a'," + COLOURS + "}", KID) + b))
                .isEqualTo(F_TWO_COLOURED);
        assertThat(render(Optional.empty(), Optional.empty(), a + b + bCustom)).isEqualTo(F_PLAIN_FIRST);
        assertThat(render(Optional.empty(), Optional.empty(), submenu("{'label':'A','url':'/a'}", null) + b))
                .isEqualTo(F_CHILDLESS_FIRST);
        PostSnapshot draft = fixtures.create(PostFixtures.page("Draft", "").status("draft"));
        String hidden = link("{'label':'D','kind':'post-type','id':" + id(draft) + ",'url':'/d'}");
        assertThat(render(Optional.empty(), Optional.empty(), submenu("{'label':'A','url':'/a'}", hidden) + b))
                .isEqualTo(F_HIDDEN_CHILDREN_FIRST);
        // WordPress's discarded first render of a submenu's or a link's children switches the support on before the
        // kept one, so the first coloured submenu inside one carries its colours
        assertThat(render(Optional.empty(), Optional.empty(), submenu("{'label':'A','url':'/a'}", b)))
                .isEqualTo(F_NESTED);
        String deep = submenu(
                "{'label':'A','url':'/a'}",
                submenu("{'label':'B','url':'/b'}", submenu("{'label':'C','url':'/c'," + COLOURS + "}", KID))
                        + submenu("{'label':'D','url':'/d'," + CUSTOM + "}", KID));
        assertThat(render(Optional.empty(), Optional.empty(), deep)).isEqualTo(F_NESTED_DEEP);
        assertThat(render(
                        Optional.empty(),
                        Optional.empty(),
                        submenu(
                                "{'label':'A','url':'/a'," + COLOURS + "}",
                                submenu("{'label':'B','url':'/b'," + CUSTOM + "}", KID))))
                .isEqualTo(F_COLOURED_PARENT);
        String bInB = submenu("{'label':'B','url':'/b'," + COLOURS + "}", KID);
        assertThat(render(Optional.empty(), Optional.empty(), link("{'label':'L','url':'/l'}", bInB)))
                .isEqualTo(F_IN_LINK);
        String c = submenu("{'label':'C','url':'/c'," + COLOURS + "}", KID);
        String plainB = submenu("{'label':'B','url':'/b'}", KID);
        assertThat(render(Optional.empty(), Optional.empty(), link("{'label':'L','url':'/l'}", plainB) + c))
                .isEqualTo(F_IN_LINK_AFTER);
        // a link or submenu that writes nothing still renders its children in WordPress's discarded render
        assertThat(render(
                        Optional.empty(),
                        Optional.empty(),
                        link("{'label':'H','kind':'post-type','id':" + id(draft) + ",'url':'/h'}", plainB) + c))
                .isEqualTo(F_HIDDEN_LINK);
        assertThat(render(Optional.empty(), Optional.empty(), link("{'label':'','url':'/h'}", plainB) + c))
                .isEqualTo(F_EMPTY_LABEL_LINK);
        assertThat(render(Optional.empty(), Optional.empty(), submenu("{'label':'','url':'/h'}", plainB) + c))
                .isEqualTo(F_EMPTY_LABEL_SUB);
        // a submenu inside that writes nothing (an empty label, a hidden post) switches nothing on
        assertThat(render(
                        Optional.empty(),
                        Optional.empty(),
                        submenu("{'label':'A','url':'/a'}", submenu("{'label':'','url':'/b'}", KID)) + c))
                .isEqualTo(F_EMPTY_LABEL_INNER);
        assertThat(render(
                        Optional.empty(),
                        Optional.empty(),
                        submenu(
                                        "{'label':'A','url':'/a'}",
                                        submenu(
                                                "{'label':'B','kind':'post-type','id':" + id(draft) + ",'url':'/b'}",
                                                KID))
                                + c))
                .isEqualTo(F_HIDDEN_INNER);
        // nor does one whose only child writes nothing
        assertThat(render(
                        Optional.empty(),
                        Optional.empty(),
                        submenu(
                                "{'label':'A','url':'/a'}",
                                submenu("{'label':'B','url':'/b'," + COLOURS + "}", hidden))))
                .isEqualTo(F_MISS);
        String accent = "'textColor':'accent-1'";
        assertThat(render(
                        Optional.empty(),
                        Optional.empty(),
                        submenu(
                                        "{'label':'A','url':'/a'}",
                                        submenu(
                                                "{'label':'B','url':'/b'," + accent + "}",
                                                link("{'label':'','url':'/x'}")))
                                + submenu("{'label':'C','url':'/c'," + accent + "}", KID)))
                .isEqualTo(P_EMPTY_CHILD_LABEL);
        assertThat(render(
                        Optional.empty(),
                        Optional.empty(),
                        submenu(
                                        "{'label':'A','url':'/a'}",
                                        submenu("{'label':'B','url':'/b'}", submenu("{'label':'','url':'/x'}", KID)))
                                + submenu("{'label':'C','url':'/c'," + accent + "}", KID)))
                .isEqualTo(P_EMPTY_CHILD_SUB);
        assertThat(render(
                        Optional.empty(),
                        Optional.empty(),
                        submenu("{'label':'A','url':'/a'}", "<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->")
                                + submenu("{'label':'C','url':'/c'," + accent + "}", KID)))
                .isEqualTo(P_OTHER_CHILD);
        assertThat(render(
                        Optional.empty(),
                        Optional.empty(),
                        submenu(
                                "{'label':'A','url':'/a'}",
                                submenu(
                                        "{'label':'B','url':'/b','textColor':'accent-1'}",
                                        "<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->"))))
                .isEqualTo(E_OTHER_NESTED);
        assertThat(render(
                        Optional.empty(),
                        Optional.empty(),
                        submenu(
                                        "{'label':'A','url':'/a'}",
                                        submenu("{'label':'B','url':'/b'}", link("{'label':' ','url':'/x'}")))
                                + submenu("{'label':'C','url':'/c'," + accent + "}", KID)))
                .isEqualTo(P_LABEL_SPACE_CHILD);
        assertThat(render(
                        Optional.empty(),
                        Optional.empty(),
                        link(
                                        "{'label':'L','url':'/l'," + accent + "}",
                                        submenu("{'label':'B','url':'/b'," + accent + "}", KID))
                                + link("{'label':'M','url':'/m'," + accent + "}")))
                .isEqualTo(P_LINK_FLAG_FIRST);
        assertThat(render(
                        Optional.empty(),
                        Optional.empty(),
                        submenu("{'label':'B','url':'/b'}", "<!-- wp:html --><!-- /wp:html -->")
                                + submenu("{'label':'C','url':'/c'," + accent + "}", KID)))
                .isEqualTo(R_MISS_HTML_ALONE);
        // a group renders its children once: the first coloured submenu inside it has none on its item
        assertThat(render(
                        Optional.empty(),
                        Optional.empty(),
                        "<!-- wp:group --><div class=\"wp-block-group\">"
                                + submenu("{'label':'A','url':'/a'," + COLOURS + "}", KID)
                                + "</div><!-- /wp:group -->"
                                + submenu("{'label':'B','url':'/b'," + COLOURS + "}", KID)))
                .isEqualTo(F_GROUP);
        // with the support on: the item and the list with a class name, an anchor, a font size and colours; empty
        // and injected colour values as the colour support writes them; the ancestor class after the colours
        assertThat(render(
                        Optional.empty(),
                        Optional.empty(),
                        a
                                + submenu(
                                        "{'label':'B','url':'/b','className':'x','anchor':'y','fontSize':'large',"
                                                + "'textColor':'accent-1','style':{'color':{'background':'#abcdef'}}}",
                                        KID)))
                .isEqualTo(F_SUPPORTS_LI);
        assertThat(render(
                        Optional.empty(),
                        Optional.empty(),
                        a
                                + submenu("{'label':'B','url':'/b','textColor':'','backgroundColor':'0'}", KID)
                                + submenu(
                                        "{'label':'C','url':'/c','style':{'color':{'text':'','background':"
                                                + "'red;position:fixed'}}}",
                                        KID)))
                .isEqualTo(O_OWN_EMPTY);
        assertThat(render(
                        Optional.empty(),
                        Optional.empty(),
                        a
                                + submenu(
                                        "{'label':'B','url':'/b'," + COLOURS + "}",
                                        link("{'label':'x current-menu-item','url':'/x'}"))))
                .isEqualTo(F_ANCESTOR_COLOURS);
        // the overlay colours of a later submenu with the support on
        assertThat(inContext(
                        a
                                + submenu(
                                        "{'label':'B','url':'/b','textColor':'accent-1','style':{'color':"
                                                + "{'background':'#abcdef'}}}",
                                        KID),
                        "{'overlayTextColor':'base','customOverlayBackgroundColor':'#111'}"))
                .isEqualTo(F_OVERLAY_AFTER);
    }

    @Test
    void colourSwitchMissesAChildOfAnotherKindThatWritesNothing() {
        // the one case where the switch differs from WordPress's: a coloured submenu whose only child is an empty
        // HTML block, inside another submenu. WordPress's discarded render finds that it has no submenu, so its item
        // has no colours; QuarkWord switches the support on before rendering it, as for any child that is not a
        // navigation link or submenu, so its item carries them. QuarkWord's own output, pinned.
        String html = render(
                Optional.empty(),
                Optional.empty(),
                submenu(
                        "{'label':'A','url':'/a'}",
                        submenu(
                                "{'label':'B','url':'/b','textColor':'accent-1'}",
                                "<!-- wp:html --><!-- /wp:html -->")));
        assertThat(html).isEqualTo(QW_R_MISS_HTML).isNotEqualTo(R_MISS_HTML);
    }

    // ---- helpers

    /** {@code <!-- wp:navigation-submenu … -->}; {@code attributes} is JSON with ' for "; no inner content when null. */
    private static String submenu(String attributes, String inner) {
        return block("navigation-submenu", attributes, inner);
    }

    private static String link(String attributes) {
        return block("navigation-link", attributes, null);
    }

    private static String link(String attributes, String inner) {
        return block("navigation-link", attributes, inner);
    }

    private static String block(String name, String attributes, String inner) {
        String json = attributes.replace('\'', '"');
        return inner == null
                ? "<!-- wp:" + name + " " + json + " /-->"
                : "<!-- wp:" + name + " " + json + " -->" + inner + "<!-- /wp:" + name + " -->";
    }

    private static long id(PostSnapshot post) {
        return post.id().value();
    }

    /** An administrator of the main site. */
    private UserId administrator() throws Exception {
        UserProfile admin = fixtures.user("Submenu Admin", Optional.empty());
        fixtures.member(PostFixtures.MAIN, admin.id(), "administrator");
        return admin.id();
    }

    /** WordPress's {@code do_blocks(markup)} as {@code viewer} (a visitor when empty) under {@code query}. */
    private String render(Optional<UserId> viewer, Optional<MainQuery> query, String markup) {
        return inRequest(viewer, query, scope -> {
            StringBuilder out = new StringBuilder();
            for (Block block : WpBlocks.parse(markup)) {
                out.append(rendering.render(block, OptionalLong.empty()));
            }
            return out.toString();
        });
    }

    /** {@link #contextHere} as a visitor's request of its own. */
    private String inContext(String markup, String context) {
        return inContext(Optional.empty(), Optional.empty(), markup, context);
    }

    private String inContext(Optional<UserId> viewer, Optional<MainQuery> query, String markup, String context) {
        return inRequest(viewer, query, scope -> contextHere(markup, context));
    }

    /** Each context of {@code contexts}, its key in brackets first, over {@code markup}, in one request. */
    private String contexts(String markup, Map<String, String> contexts) {
        return inRequest(Optional.empty(), Optional.empty(), scope -> {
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

    /** The context cases of the hover and always modes, over {@link #MODES_MARKUP}. */
    private static Map<String, String> modes() {
        Map<String, String> modes = new LinkedHashMap<>();
        modes.put("hover-icon", "{'submenuVisibility':'hover','showSubmenuIcon':true}");
        modes.put("hover-noicon", "{'submenuVisibility':'hover','showSubmenuIcon':false}");
        modes.put("click-icon", "{'submenuVisibility':'click','showSubmenuIcon':true}");
        modes.put("click-noicon", "{'submenuVisibility':'click','showSubmenuIcon':false}");
        modes.put("always-icon", "{'submenuVisibility':'always','showSubmenuIcon':true}");
        modes.put("always-noicon", "{'submenuVisibility':'always'}");
        modes.put("none", "{}");
        modes.put("icon-only", "{'showSubmenuIcon':true}");
        modes.put("legacy-true", "{'submenuVisibility':'hover','openSubmenusOnClick':true,'showSubmenuIcon':true}");
        modes.put("legacy-false", "{'submenuVisibility':'always','openSubmenusOnClick':false,'showSubmenuIcon':true}");
        modes.put("legacy-null", "{'submenuVisibility':'click','openSubmenusOnClick':null,'showSubmenuIcon':true}");
        return modes;
    }

    /** A submenu with every link attribute and a child, then a childless one. */
    private static final String MODES_MARKUP = submenu(
                    "{'label':'<em>Par</em>ent \\\"q\\\"','url':'https://e.x/p','description':'desc','title':'T',"
                            + "'opensInNewTab':true,'rel':'r'}",
                    KID)
            + submenu("{'label':'Leaf','url':'https://e.x/l'}", null);

    /** Labels, descriptions, URLs, title, rel, nofollow and opensInNewTab, standalone. */
    private static final String ATTRS_MARKUP = "[0]"
            + submenu(
                    "{'label':'<strong>Bold</strong> <script>x</script><img src=x onerror=y>','url':"
                            + "'javascript:alert(1)','title':'T \\\"q\\\" <b>','rel':'nofollow \\\"x\\\"',"
                            + "'opensInNewTab':true,'description':'<em>D</em><script>z</script>'}",
                    KID)
            + "[1]" + submenu("{'label':'enc','url':'https://example.com/a%2Fb?q=a%2520b'}", KID)
            + "[2]" + submenu("{'label':'empty','url':''}", KID)
            + "[3]" + submenu("{'label':'zero','url':'0'}", KID)
            + "[4]" + submenu("{'label':'nourl'}", KID)
            + "[5]" + submenu("{'label':'num','url':5}", KID)
            + "[6]" + submenu("{'label':'leaf','url':'/leaf'}", null)
            + "[7]" + submenu("{'label':'nf','nofollow':true,'url':'/nf'}", KID)
            + "[8]" + submenu("{'label':'rel0','rel':'0','title':'','url':'/r0'}", KID)
            + "[9]" + submenu("{'label':'ot1','opensInNewTab':1,'url':'/o1'}", KID)
            + "[10]" + submenu("{'label':'d0','description':'0','url':'/d0'}", KID)
            + "[11]" + submenu("{'label':'spaces','url':'/a b','description':' '}", KID)
            + "[12]" + submenu("{'label':'tel','url':'tel:+1 555'}", KID)
            + "[end]";

    /** Labels PHP reads as empty or the schema drops, and two it keeps. */
    private static final String LABELS_MARKUP = "[0]" + submenu("{'label':'','url':'/e'}", KID)
            + "[1]" + submenu("{'label':'0','url':'/z'}", KID)
            + "[2]" + submenu("{'url':'/m'}", KID)
            + "[3]" + submenu("{'label':5,'url':'/n'}", KID)
            + "[4]" + submenu("{'label':true,'url':'/t'}", KID)
            + "[5]" + submenu("{'label':' ','url':'/s'}", KID)
            + "[6]" + submenu("{'label':'nul\\u0000l','url':'/nul'}", KID)
            + "[end]";

    // ---- WordPress's outputs for the same markup and context (copied from its php runs)

    /** WordPress's output for this case. */
    private static final String A_ATTRS =
            "[0]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"\" target=\"_blank\"   rel=\"nofollow &quot;x&quot;\" title=\"T &quot;q&quot; &lt;b&gt;\"><span class=\"wp-block-navigation-item__label\"><strong>Bold</strong> x<img src=\"x\"></span><span class=\"wp-block-navigation-item__description\"><em>D</em>z</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[1]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"https://example.com/a%2Fb?q=a%2520b\"><span class=\"wp-block-navigation-item__label\">enc</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[2]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\"><span class=\"wp-block-navigation-item__label\">empty</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[3]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\"><span class=\"wp-block-navigation-item__label\">zero</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[4]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\"><span class=\"wp-block-navigation-item__label\">nourl</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[5]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\"><span class=\"wp-block-navigation-item__label\">num</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[6]<li class=\"wp-block-navigation-item wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/leaf\"><span class=\"wp-block-navigation-item__label\">leaf</span></a></li>[7]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/nf\" rel=\"nofollow\"><span class=\"wp-block-navigation-item__label\">nf</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[8]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/r0\" rel=\"0\" title=\"\"><span class=\"wp-block-navigation-item__label\">rel0</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[9]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/o1\"><span class=\"wp-block-navigation-item__label\">ot1</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[10]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/d0\"><span class=\"wp-block-navigation-item__label\">d0</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[11]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/a%20b\"><span class=\"wp-block-navigation-item__label\">spaces</span><span class=\"wp-block-navigation-item__description\"> </span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[12]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"tel:+1%20555\"><span class=\"wp-block-navigation-item__label\">tel</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[end]";

    /** WordPress's output for this case. */
    private static final String A_LABELS =
            "[0][1][2][3][4][5]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/s\"><span class=\"wp-block-navigation-item__label\"> </span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[6]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/nul\"><span class=\"wp-block-navigation-item__label\">null</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[end]";

    /** WordPress's output for this case. */
    private static final String A_CHILDREN =
            "[0]<li class=\"wp-block-navigation-item wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/h\"><span class=\"wp-block-navigation-item__label\">hidden</span></a></li>[1]<li class=\"wp-block-navigation-item wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/w\"><span class=\"wp-block-navigation-item__label\">ws</span></a></li>[2]<li class=\"wp-block-navigation-item wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">p</span></a></li>[3]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/n\"><span class=\"wp-block-navigation-item__label\">nest</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/i\"><span class=\"wp-block-navigation-item__label\">inner</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li></ul></li>[4]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu current-menu-ancestor\"><a class=\"wp-block-navigation-item__content\" href=\"/a\"><span class=\"wp-block-navigation-item__label\">anc</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">about current-menu-item</span></a></li></ul></li>[5]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/a2\"><span class=\"wp-block-navigation-item__label\">anc2</span><span class=\"wp-block-navigation-item__description\">current-menu-item</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[end]";

    /** WordPress's output for this case. */
    private static final String A_RENDER =
            "[0]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/1\"><span class=\"wp-block-navigation-item__label\">about</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[1][2][3][4]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/5\"><span class=\"wp-block-navigation-item__label\">custom</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[5][6][7][8]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/9\"><span class=\"wp-block-navigation-item__label\">str</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[end]";

    /** WordPress's output for this case. */
    private static final String A_RENDER_ADMIN = "[0][1][end]";

    /** WordPress's output for this case. */
    private static final String A_GLOBAL =
            "[0]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/z\"><span class=\"wp-block-navigation-item__label\">zero</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[1]<li class=\"wp-block-navigation-item has-child current-menu-item wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/c\" aria-current=\"page\"><span class=\"wp-block-navigation-item__label\">cur</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[2]<li class=\"wp-block-navigation-item current-menu-item wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/cl\" aria-current=\"page\"><span class=\"wp-block-navigation-item__label\">curleaf</span></a></li>[3]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu current-menu-ancestor\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">parent</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item current-menu-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/ch\" aria-current=\"page\"><span class=\"wp-block-navigation-item__label\">child</span></a></li></ul></li>[4]<li class=\"wp-block-navigation-item has-child current-menu-item wp-block-navigation-submenu current-menu-ancestor\"><a class=\"wp-block-navigation-item__content\" href=\"/b\" aria-current=\"page\"><span class=\"wp-block-navigation-item__label\">both</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item current-menu-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/ch\" aria-current=\"page\"><span class=\"wp-block-navigation-item__label\">child</span></a></li></ul></li>[5]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/t\"><span class=\"wp-block-navigation-item__label\">tax</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[end]";

    /** WordPress's output for this case. */
    private static final String A_SUPPORTS =
            "[0]<li class=\"wp-block-navigation-item has-child c1 c2 wp-block-navigation-submenu\" id=\"anc\"><a class=\"wp-block-navigation-item__content\" href=\"/c\"><span class=\"wp-block-navigation-item__label\">cls</span></a><ul class=\"wp-block-navigation__submenu-container c1 c2 wp-block-navigation-submenu\" id=\"anc\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[1]<li style=\"line-height:2\" class=\"wp-block-navigation-item has-child wp-block-navigation-submenu has-large-font-size\"><a class=\"wp-block-navigation-item__content\" href=\"/f\"><span class=\"wp-block-navigation-item__label\">font</span></a><ul style=\"line-height:2\" class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu has-large-font-size\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[2]<li class=\"wp-block-navigation-item c3 wp-block-navigation-submenu\" id=\"a2\"><a class=\"wp-block-navigation-item__content\" href=\"/l\"><span class=\"wp-block-navigation-item__label\">leafcls</span></a></li>[end]";

    /** WordPress's output for this case. */
    private static final String B_MODES =
            "[hover-icon]<li class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"https://e.x/p\" target=\"_blank\"   rel=\"r\" title=\"T\"><span class=\"wp-block-navigation-item__label\"><em>Par</em>ent \"q\"</span><span class=\"wp-block-navigation-item__description\">desc</span></a><button aria-label=\"Parent &quot;q&quot; submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li><li class=\"wp-block-navigation-item open-on-hover-click wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"https://e.x/l\"><span class=\"wp-block-navigation-item__label\">Leaf</span></a></li>[hover-noicon]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"https://e.x/p\" target=\"_blank\"   rel=\"r\" title=\"T\"><span class=\"wp-block-navigation-item__label\"><em>Par</em>ent \"q\"</span><span class=\"wp-block-navigation-item__description\">desc</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li><li class=\"wp-block-navigation-item wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"https://e.x/l\"><span class=\"wp-block-navigation-item__label\">Leaf</span></a></li>[click-icon]<li class=\"wp-block-navigation-item has-child open-on-click wp-block-navigation-submenu\"><button aria-label=\"Parent &quot;q&quot; submenu\" class=\"wp-block-navigation-item__content wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><span class=\"wp-block-navigation-item__label\"><em>Par</em>ent \"q\"</span><span class=\"wp-block-navigation-item__description\">desc</span></button><span class=\"wp-block-navigation__submenu-icon\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></span><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li><li class=\"wp-block-navigation-item open-on-click wp-block-navigation-submenu\"><button aria-label=\"Leaf submenu\" class=\"wp-block-navigation-item__content wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><span class=\"wp-block-navigation-item__label\">Leaf</span></button></li>[click-noicon]<li class=\"wp-block-navigation-item has-child open-on-click wp-block-navigation-submenu\"><button aria-label=\"Parent &quot;q&quot; submenu\" class=\"wp-block-navigation-item__content wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><span class=\"wp-block-navigation-item__label\"><em>Par</em>ent \"q\"</span><span class=\"wp-block-navigation-item__description\">desc</span></button><span class=\"wp-block-navigation__submenu-icon\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></span><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li><li class=\"wp-block-navigation-item open-on-click wp-block-navigation-submenu\"><button aria-label=\"Leaf submenu\" class=\"wp-block-navigation-item__content wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><span class=\"wp-block-navigation-item__label\">Leaf</span></button></li>[always-icon]<li class=\"wp-block-navigation-item has-child open-always wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"https://e.x/p\" target=\"_blank\"   rel=\"r\" title=\"T\"><span class=\"wp-block-navigation-item__label\"><em>Par</em>ent \"q\"</span><span class=\"wp-block-navigation-item__description\">desc</span></a><button aria-label=\"Parent &quot;q&quot; submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li><li class=\"wp-block-navigation-item open-always wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"https://e.x/l\"><span class=\"wp-block-navigation-item__label\">Leaf</span></a></li>[always-noicon]<li class=\"wp-block-navigation-item has-child open-always wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"https://e.x/p\" target=\"_blank\"   rel=\"r\" title=\"T\"><span class=\"wp-block-navigation-item__label\"><em>Par</em>ent \"q\"</span><span class=\"wp-block-navigation-item__description\">desc</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li><li class=\"wp-block-navigation-item open-always wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"https://e.x/l\"><span class=\"wp-block-navigation-item__label\">Leaf</span></a></li>[none]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"https://e.x/p\" target=\"_blank\"   rel=\"r\" title=\"T\"><span class=\"wp-block-navigation-item__label\"><em>Par</em>ent \"q\"</span><span class=\"wp-block-navigation-item__description\">desc</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li><li class=\"wp-block-navigation-item wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"https://e.x/l\"><span class=\"wp-block-navigation-item__label\">Leaf</span></a></li>[icon-only]<li class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"https://e.x/p\" target=\"_blank\"   rel=\"r\" title=\"T\"><span class=\"wp-block-navigation-item__label\"><em>Par</em>ent \"q\"</span><span class=\"wp-block-navigation-item__description\">desc</span></a><button aria-label=\"Parent &quot;q&quot; submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li><li class=\"wp-block-navigation-item open-on-hover-click wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"https://e.x/l\"><span class=\"wp-block-navigation-item__label\">Leaf</span></a></li>[legacy-true]<li class=\"wp-block-navigation-item has-child open-on-click wp-block-navigation-submenu\"><button aria-label=\"Parent &quot;q&quot; submenu\" class=\"wp-block-navigation-item__content wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><span class=\"wp-block-navigation-item__label\"><em>Par</em>ent \"q\"</span><span class=\"wp-block-navigation-item__description\">desc</span></button><span class=\"wp-block-navigation__submenu-icon\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></span><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li><li class=\"wp-block-navigation-item open-on-click wp-block-navigation-submenu\"><button aria-label=\"Leaf submenu\" class=\"wp-block-navigation-item__content wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><span class=\"wp-block-navigation-item__label\">Leaf</span></button></li>[legacy-false]<li class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"https://e.x/p\" target=\"_blank\"   rel=\"r\" title=\"T\"><span class=\"wp-block-navigation-item__label\"><em>Par</em>ent \"q\"</span><span class=\"wp-block-navigation-item__description\">desc</span></a><button aria-label=\"Parent &quot;q&quot; submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li><li class=\"wp-block-navigation-item open-on-hover-click wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"https://e.x/l\"><span class=\"wp-block-navigation-item__label\">Leaf</span></a></li>[legacy-null]<li class=\"wp-block-navigation-item has-child open-on-click wp-block-navigation-submenu\"><button aria-label=\"Parent &quot;q&quot; submenu\" class=\"wp-block-navigation-item__content wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><span class=\"wp-block-navigation-item__label\"><em>Par</em>ent \"q\"</span><span class=\"wp-block-navigation-item__description\">desc</span></button><span class=\"wp-block-navigation__submenu-icon\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></span><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li><li class=\"wp-block-navigation-item open-on-click wp-block-navigation-submenu\"><button aria-label=\"Leaf submenu\" class=\"wp-block-navigation-item__content wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><span class=\"wp-block-navigation-item__label\">Leaf</span></button></li>";

    /** WordPress's output for this case. */
    private static final String B_CASTS =
            "[vis-bogus]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><button aria-label=\"P submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[vis-empty]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><button aria-label=\"P submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[vis-Click]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><button aria-label=\"P submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[vis-num]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><button aria-label=\"P submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[vis-null]<li class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><button aria-label=\"P submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[legacy-0]<li class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><button aria-label=\"P submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[legacy-1]<li class=\"wp-block-navigation-item has-child open-on-click wp-block-navigation-submenu\"><button aria-label=\"P submenu\" class=\"wp-block-navigation-item__content wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><span class=\"wp-block-navigation-item__label\">P</span></button><span class=\"wp-block-navigation__submenu-icon\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></span><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[legacy-s1]<li class=\"wp-block-navigation-item has-child open-on-click wp-block-navigation-submenu\"><button aria-label=\"P submenu\" class=\"wp-block-navigation-item__content wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><span class=\"wp-block-navigation-item__label\">P</span></button><span class=\"wp-block-navigation__submenu-icon\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></span><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[legacy-s0]<li class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><button aria-label=\"P submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[legacy-empty]<li class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><button aria-label=\"P submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[legacy-x]<li class=\"wp-block-navigation-item has-child open-on-click wp-block-navigation-submenu\"><button aria-label=\"P submenu\" class=\"wp-block-navigation-item__content wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><span class=\"wp-block-navigation-item__label\">P</span></button><span class=\"wp-block-navigation__submenu-icon\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></span><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[legacy-list]<li class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><button aria-label=\"P submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[icon-0]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[icon-1]<li class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><button aria-label=\"P submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[icon-s]<li class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><button aria-label=\"P submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[icon-click-0]<li class=\"wp-block-navigation-item has-child open-on-click wp-block-navigation-submenu\"><button aria-label=\"P submenu\" class=\"wp-block-navigation-item__content wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><span class=\"wp-block-navigation-item__label\">P</span></button><span class=\"wp-block-navigation__submenu-icon\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></span><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String B_CLICK =
            "<li class=\"wp-block-navigation-item has-child open-on-click wp-block-navigation-submenu\"><button aria-label=\"P submenu\" class=\"wp-block-navigation-item__content wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><span class=\"wp-block-navigation-item__label\">P</span><span class=\"wp-block-navigation-item__description\"><b>d</b></span></button><span class=\"wp-block-navigation__submenu-icon\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></span><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li><li class=\"wp-block-navigation-item open-on-click wp-block-navigation-submenu\"><button aria-label=\"Empty submenu\" class=\"wp-block-navigation-item__content wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><span class=\"wp-block-navigation-item__label\">Empty</span></button></li><li class=\"wp-block-navigation-item has-child open-on-click wp-block-navigation-submenu\"><button aria-label=\"&quot;&gt;alert(1) submenu\" class=\"wp-block-navigation-item__content wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><span class=\"wp-block-navigation-item__label\">\"&gt;alert(1)<img src=\"x\"></span></button><span class=\"wp-block-navigation__submenu-icon\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></span><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li><li class=\"wp-block-navigation-item has-child open-on-click current-menu-item wp-block-navigation-submenu\"><button aria-label=\"cur submenu\" class=\"wp-block-navigation-item__content wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><span class=\"wp-block-navigation-item__label\">cur</span></button><span class=\"wp-block-navigation__submenu-icon\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></span><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String B_HOVER_HOSTILE =
            "<li class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/h\"><span class=\"wp-block-navigation-item__label\">\"&gt;alert(1)<img src=\"x\"> &amp; <b>b</b></span></a><button aria-label=\"&quot;&gt;alert(1) &amp; b submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li><li class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/w\"><span class=\"wp-block-navigation-item__label\">a\nb\tc  d</span></a><button aria-label=\"a\nb\tc  d submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li><li class=\"wp-block-navigation-item has-child open-on-hover-click current-menu-item wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/c\" aria-current=\"page\"><span class=\"wp-block-navigation-item__label\">cur</span></a><button aria-label=\"cur submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String B_NESTING =
            "<li class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/1\"><span class=\"wp-block-navigation-item__label\">L1</span></a><button aria-label=\"L1 submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/2\"><span class=\"wp-block-navigation-item__label\">L2</span></a><button aria-label=\"L2 submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/3\"><span class=\"wp-block-navigation-item__label\">L3</span></a><button aria-label=\"L3 submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/L4\"><span class=\"wp-block-navigation-item__label\">L4</span></a></li></ul></li></ul></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String C_OVERLAY =
            "<li class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><button aria-label=\"P submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul style=\"background-color:#111\" class=\"wp-block-navigation__submenu-container has-text-color has-base-color has-background wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String C_OVERLAY_CUSTOM =
            "<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><ul style=\"color:#123\" class=\"wp-block-navigation__submenu-container has-text-color has-background has-contrast-background-color wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String C_OVERLAY_BOTH =
            "<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><ul class=\"wp-block-navigation__submenu-container has-text-color has-base-color has-background has-contrast-background-color wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String C_OWN_AND_OVERLAY =
            "<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/a\"><span class=\"wp-block-navigation-item__label\">A</span></a><ul style=\"background-color:#abcdef;background-color:#abcdef\" class=\"wp-block-navigation__submenu-container has-text-color has-base-color has-background wp-block-navigation-submenu has-accent-1-color\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li><li style=\"background-color:#abcdef\" class=\"wp-block-navigation-item has-child wp-block-navigation-submenu has-text-color has-accent-1-color has-background\"><a class=\"wp-block-navigation-item__content\" href=\"/b\"><span class=\"wp-block-navigation-item__label\">B</span></a><ul style=\"background-color:#abcdef;background-color:#abcdef\" class=\"wp-block-navigation__submenu-container has-text-color has-base-color has-background wp-block-navigation-submenu has-accent-1-color\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String C_OWN_AND_OVERLAY_CUSTOM =
            "<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/a\"><span class=\"wp-block-navigation-item__label\">A</span></a><ul style=\"color:#abcdef;color:#123456\" class=\"wp-block-navigation__submenu-container has-text-color has-background has-base-background-color wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String C_NAV_COLORS =
            "<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String C_OVERLAY_TYPES =
            "<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><ul class=\"wp-block-navigation__submenu-container has-text-color has-5-color has-background wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String C_OVERLAY_HOSTILE =
            "<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><ul style=\"background-color:red;position:fixed\" class=\"wp-block-navigation__submenu-container has-text-color has-a-onmouseover-x-color has-background wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String F_TWO_COLOURED =
            "<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/a\"><span class=\"wp-block-navigation-item__label\">A</span></a><ul class=\"wp-block-navigation__submenu-container has-text-color has-accent-1-color has-background has-base-background-color wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li><li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu has-text-color has-accent-1-color has-background has-base-background-color\"><a class=\"wp-block-navigation-item__content\" href=\"/b\"><span class=\"wp-block-navigation-item__label\">B</span></a><ul class=\"wp-block-navigation__submenu-container has-text-color has-accent-1-color has-background has-base-background-color wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String F_PLAIN_FIRST =
            "<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/a\"><span class=\"wp-block-navigation-item__label\">A</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li><li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu has-text-color has-accent-1-color has-background has-base-background-color\"><a class=\"wp-block-navigation-item__content\" href=\"/b\"><span class=\"wp-block-navigation-item__label\">B</span></a><ul class=\"wp-block-navigation__submenu-container has-text-color has-accent-1-color has-background has-base-background-color wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li><li style=\"color:#123456;background-color:#abcdef\" class=\"wp-block-navigation-item has-child wp-block-navigation-submenu has-text-color has-background\"><a class=\"wp-block-navigation-item__content\" href=\"/c\"><span class=\"wp-block-navigation-item__label\">C</span></a><ul style=\"color:#123456;background-color:#abcdef;color:#123456;background-color:#abcdef\" class=\"wp-block-navigation__submenu-container has-text-color has-background wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String F_CHILDLESS_FIRST =
            "<li class=\"wp-block-navigation-item wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/a\"><span class=\"wp-block-navigation-item__label\">A</span></a></li><li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/b\"><span class=\"wp-block-navigation-item__label\">B</span></a><ul class=\"wp-block-navigation__submenu-container has-text-color has-accent-1-color has-background has-base-background-color wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String F_HIDDEN_CHILDREN_FIRST =
            "<li class=\"wp-block-navigation-item wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/a\"><span class=\"wp-block-navigation-item__label\">A</span></a></li><li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/b\"><span class=\"wp-block-navigation-item__label\">B</span></a><ul class=\"wp-block-navigation__submenu-container has-text-color has-accent-1-color has-background has-base-background-color wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String F_NESTED =
            "<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/a\"><span class=\"wp-block-navigation-item__label\">A</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu has-text-color has-accent-1-color has-background has-base-background-color\"><a class=\"wp-block-navigation-item__content\" href=\"/b\"><span class=\"wp-block-navigation-item__label\">B</span></a><ul class=\"wp-block-navigation__submenu-container has-text-color has-accent-1-color has-background has-base-background-color wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String F_NESTED_DEEP =
            "<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/a\"><span class=\"wp-block-navigation-item__label\">A</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/b\"><span class=\"wp-block-navigation-item__label\">B</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu has-text-color has-accent-1-color has-background has-base-background-color\"><a class=\"wp-block-navigation-item__content\" href=\"/c\"><span class=\"wp-block-navigation-item__label\">C</span></a><ul class=\"wp-block-navigation__submenu-container has-text-color has-accent-1-color has-background has-base-background-color wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li></ul></li><li style=\"color:#123456;background-color:#abcdef\" class=\"wp-block-navigation-item has-child wp-block-navigation-submenu has-text-color has-background\"><a class=\"wp-block-navigation-item__content\" href=\"/d\"><span class=\"wp-block-navigation-item__label\">D</span></a><ul style=\"color:#123456;background-color:#abcdef;color:#123456;background-color:#abcdef\" class=\"wp-block-navigation__submenu-container has-text-color has-background wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String F_COLOURED_PARENT =
            "<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu has-text-color has-accent-1-color has-background has-base-background-color\"><a class=\"wp-block-navigation-item__content\" href=\"/a\"><span class=\"wp-block-navigation-item__label\">A</span></a><ul class=\"wp-block-navigation__submenu-container has-text-color has-accent-1-color has-background has-base-background-color wp-block-navigation-submenu\"><li style=\"color:#123456;background-color:#abcdef\" class=\"wp-block-navigation-item has-child wp-block-navigation-submenu has-text-color has-background\"><a class=\"wp-block-navigation-item__content\" href=\"/b\"><span class=\"wp-block-navigation-item__label\">B</span></a><ul style=\"color:#123456;background-color:#abcdef;color:#123456;background-color:#abcdef\" class=\"wp-block-navigation__submenu-container has-text-color has-background wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String F_IN_LINK =
            "<li class=\"wp-block-navigation-item has-child wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/l\"><span class=\"wp-block-navigation-item__label\">L</span></a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu has-text-color has-accent-1-color has-background has-base-background-color\"><a class=\"wp-block-navigation-item__content\" href=\"/b\"><span class=\"wp-block-navigation-item__label\">B</span></a><ul class=\"wp-block-navigation__submenu-container has-text-color has-accent-1-color has-background has-base-background-color wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String F_IN_LINK_AFTER =
            "<li class=\"wp-block-navigation-item has-child wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/l\"><span class=\"wp-block-navigation-item__label\">L</span></a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/b\"><span class=\"wp-block-navigation-item__label\">B</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li></ul></li><li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu has-text-color has-accent-1-color has-background has-base-background-color\"><a class=\"wp-block-navigation-item__content\" href=\"/c\"><span class=\"wp-block-navigation-item__label\">C</span></a><ul class=\"wp-block-navigation__submenu-container has-text-color has-accent-1-color has-background has-base-background-color wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String F_HIDDEN_LINK =
            "<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu has-text-color has-accent-1-color has-background has-base-background-color\"><a class=\"wp-block-navigation-item__content\" href=\"/c\"><span class=\"wp-block-navigation-item__label\">C</span></a><ul class=\"wp-block-navigation__submenu-container has-text-color has-accent-1-color has-background has-base-background-color wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String F_EMPTY_LABEL_LINK =
            "<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu has-text-color has-accent-1-color has-background has-base-background-color\"><a class=\"wp-block-navigation-item__content\" href=\"/c\"><span class=\"wp-block-navigation-item__label\">C</span></a><ul class=\"wp-block-navigation__submenu-container has-text-color has-accent-1-color has-background has-base-background-color wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String F_EMPTY_LABEL_SUB =
            "<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu has-text-color has-accent-1-color has-background has-base-background-color\"><a class=\"wp-block-navigation-item__content\" href=\"/c\"><span class=\"wp-block-navigation-item__label\">C</span></a><ul class=\"wp-block-navigation__submenu-container has-text-color has-accent-1-color has-background has-base-background-color wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String F_EMPTY_LABEL_INNER =
            "<li class=\"wp-block-navigation-item wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/a\"><span class=\"wp-block-navigation-item__label\">A</span></a></li><li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/c\"><span class=\"wp-block-navigation-item__label\">C</span></a><ul class=\"wp-block-navigation__submenu-container has-text-color has-accent-1-color has-background has-base-background-color wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String F_HIDDEN_INNER =
            "<li class=\"wp-block-navigation-item wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/a\"><span class=\"wp-block-navigation-item__label\">A</span></a></li><li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/c\"><span class=\"wp-block-navigation-item__label\">C</span></a><ul class=\"wp-block-navigation__submenu-container has-text-color has-accent-1-color has-background has-base-background-color wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String F_MISS =
            "<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/a\"><span class=\"wp-block-navigation-item__label\">A</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/b\"><span class=\"wp-block-navigation-item__label\">B</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String F_GROUP =
            "<div class=\"wp-block-group\"><div class=\"wp-block-group__inner-container is-layout-flow wp-block-group-is-layout-flow\"><li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/a\"><span class=\"wp-block-navigation-item__label\">A</span></a><ul class=\"wp-block-navigation__submenu-container has-text-color has-accent-1-color has-background has-base-background-color wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li></div></div><li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu has-text-color has-accent-1-color has-background has-base-background-color\"><a class=\"wp-block-navigation-item__content\" href=\"/b\"><span class=\"wp-block-navigation-item__label\">B</span></a><ul class=\"wp-block-navigation__submenu-container has-text-color has-accent-1-color has-background has-base-background-color wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String F_SUPPORTS_LI =
            "<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/a\"><span class=\"wp-block-navigation-item__label\">A</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li><li style=\"background-color:#abcdef\" class=\"wp-block-navigation-item has-child x wp-block-navigation-submenu has-text-color has-accent-1-color has-background has-large-font-size\" id=\"y\"><a class=\"wp-block-navigation-item__content\" href=\"/b\"><span class=\"wp-block-navigation-item__label\">B</span></a><ul style=\"background-color:#abcdef;background-color:#abcdef\" class=\"wp-block-navigation__submenu-container has-text-color has-accent-1-color has-background x wp-block-navigation-submenu has-large-font-size\" id=\"y\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String F_OVERLAY_AFTER =
            "<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/a\"><span class=\"wp-block-navigation-item__label\">A</span></a><ul style=\"background-color:#111\" class=\"wp-block-navigation__submenu-container has-text-color has-base-color has-background wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li><li style=\"background-color:#abcdef\" class=\"wp-block-navigation-item has-child wp-block-navigation-submenu has-text-color has-accent-1-color has-background\"><a class=\"wp-block-navigation-item__content\" href=\"/b\"><span class=\"wp-block-navigation-item__label\">B</span></a><ul style=\"background-color:#abcdef;background-color:#111\" class=\"wp-block-navigation__submenu-container has-text-color has-base-color has-background wp-block-navigation-submenu has-accent-1-color\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String F_ANCESTOR_COLOURS =
            "<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/a\"><span class=\"wp-block-navigation-item__label\">A</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li><li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu has-text-color has-accent-1-color has-background has-base-background-color current-menu-ancestor\"><a class=\"wp-block-navigation-item__content\" href=\"/b\"><span class=\"wp-block-navigation-item__label\">B</span></a><ul class=\"wp-block-navigation__submenu-container has-text-color has-accent-1-color has-background has-base-background-color wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/x\"><span class=\"wp-block-navigation-item__label\">x current-menu-item</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String H_CASTS =
            "[0][1]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/e\"><span class=\"wp-block-navigation-item__label\">exp</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[2]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/o\"><span class=\"wp-block-navigation-item__label\">obj</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[3][4]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/t\"><span class=\"wp-block-navigation-item__label\">true</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[end]";

    /** WordPress's output for this case. */
    private static final String H_NUL =
            "[0]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/xy\"><span class=\"wp-block-navigation-item__label\">ab</span><span class=\"wp-block-navigation-item__description\">de</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[end]";

    /** WordPress's output for this case. */
    private static final String O_VALUES =
            "[bg-empty]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><ul class=\"wp-block-navigation__submenu-container has-background wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[bg-zero]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><ul class=\"wp-block-navigation__submenu-container has-background wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[bg-null]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><ul class=\"wp-block-navigation__submenu-container has-background wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[bg-false]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><ul class=\"wp-block-navigation__submenu-container has-background wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[bg-true]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><ul class=\"wp-block-navigation__submenu-container has-background has-1-background-color wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[bg-int0]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><ul class=\"wp-block-navigation__submenu-container has-background wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[cbg-empty]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[cbg-zero]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><ul style=\"background-color:0\" class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[cbg-list]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><ul class=\"wp-block-navigation__submenu-container has-background wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[cbg-num]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><ul class=\"wp-block-navigation__submenu-container has-background wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[tx-true]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><ul class=\"wp-block-navigation__submenu-container has-text-color has-1-color wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[tx-list]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><ul class=\"wp-block-navigation__submenu-container has-text-color has-array-color wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[tx-upper]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><ul class=\"wp-block-navigation__submenu-container has-text-color has-accent-1-color wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[ctx-space]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><ul style=\"color:#123\" class=\"wp-block-navigation__submenu-container has-text-color wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String O_OWN_EMPTY =
            "<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/a\"><span class=\"wp-block-navigation-item__label\">A</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li><li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu has-text-color has-background\"><a class=\"wp-block-navigation-item__content\" href=\"/b\"><span class=\"wp-block-navigation-item__label\">B</span></a><ul class=\"wp-block-navigation__submenu-container has-text-color has-background wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li><li style=\"background-color:red;position:fixed\" class=\"wp-block-navigation-item has-child wp-block-navigation-submenu has-background\"><a class=\"wp-block-navigation-item__content\" href=\"/c\"><span class=\"wp-block-navigation-item__label\">C</span></a><ul style=\"background-color:red;position:fixed;background-color:red;position:fixed\" class=\"wp-block-navigation__submenu-container has-background wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String O_OWN_OVERRIDES_OVERLAY_EMPTY =
            "<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><ul class=\"wp-block-navigation__submenu-container has-text-color has-background has-base-background-color wp-block-navigation-submenu has-accent-1-color\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String V_VALUES =
            "[true]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><button aria-label=\"P submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[zero]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><button aria-label=\"P submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[false]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><button aria-label=\"P submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[list]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><button aria-label=\"P submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[legacy-false-click]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String K_ANCESTOR =
            "[0]<li class=\"wp-block-navigation-item has-child c1 wp-block-navigation-submenu current-menu-ancestor\"><a class=\"wp-block-navigation-item__content\" href=\"/a\"><span class=\"wp-block-navigation-item__label\">a</span></a><ul class=\"wp-block-navigation__submenu-container c1 wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/x\"><span class=\"wp-block-navigation-item__label\">x current-menu-item</span></a></li></ul></li>[1]<li class=\"wp-block-navigation-item has-child current-menu-ancestor wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/b\"><span class=\"wp-block-navigation-item__label\">b</span></a><ul class=\"wp-block-navigation__submenu-container current-menu-ancestor wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/x\"><span class=\"wp-block-navigation-item__label\">x current-menu-item</span></a></li></ul></li>[2]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu has-large-font-size current-menu-ancestor\" id=\"z\"><a class=\"wp-block-navigation-item__content\" href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu has-large-font-size\" id=\"z\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/x\"><span class=\"wp-block-navigation-item__label\">x current-menu-item</span></a></li></ul></li>[3]<li class=\"wp-block-navigation-item has-child CURRENT-MENU-ANCESTOR wp-block-navigation-submenu current-menu-ancestor\"><a class=\"wp-block-navigation-item__content\" href=\"/d\"><span class=\"wp-block-navigation-item__label\">d</span></a><ul class=\"wp-block-navigation__submenu-container CURRENT-MENU-ANCESTOR wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/x\"><span class=\"wp-block-navigation-item__label\">x current-menu-item</span></a></li></ul></li>[end]";

    /** WordPress's output for this case. */
    private static final String K_ANCESTOR_CTX =
            "[click]<li class=\"wp-block-navigation-item has-child open-on-click wp-block-navigation-submenu current-menu-ancestor\"><button aria-label=\"a submenu\" class=\"wp-block-navigation-item__content wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><span class=\"wp-block-navigation-item__label\">a</span></button><span class=\"wp-block-navigation__submenu-icon\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></span><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/x\"><span class=\"wp-block-navigation-item__label\">x current-menu-item</span></a></li></ul></li>[hover]<li class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu current-menu-ancestor\"><a class=\"wp-block-navigation-item__content\" href=\"/a\"><span class=\"wp-block-navigation-item__label\">a</span></a><button aria-label=\"a submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/x\"><span class=\"wp-block-navigation-item__label\">x current-menu-item</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String L_SPACE =
            "<li class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/a\"><span class=\"wp-block-navigation-item__label\"> </span></a><button aria-label=\" submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li><li class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/b\"><span class=\"wp-block-navigation-item__label\"><b></b></span></a><button aria-label=\" submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li><li class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/c\"><span class=\"wp-block-navigation-item__label\">&amp; &lt;x&gt; &quot; '</span></a><button aria-label=\"&amp; &lt;x&gt; &quot; &#039; submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li><li class=\"wp-block-navigation-item has-child open-on-hover-click wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/d\"><span class=\"wp-block-navigation-item__label\">st</span></a><button aria-label=\"st submenu\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\" aria-expanded=\"false\"><svg xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\" stroke-width=\"1.5\"></path></svg></button><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String P_EMPTY_CHILD_LABEL =
            "<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/a\"><span class=\"wp-block-navigation-item__label\">A</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/b\"><span class=\"wp-block-navigation-item__label\">B</span></a></li></ul></li><li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu has-text-color has-accent-1-color\"><a class=\"wp-block-navigation-item__content\" href=\"/c\"><span class=\"wp-block-navigation-item__label\">C</span></a><ul class=\"wp-block-navigation__submenu-container has-text-color has-accent-1-color wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String P_EMPTY_CHILD_SUB =
            "<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/a\"><span class=\"wp-block-navigation-item__label\">A</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/b\"><span class=\"wp-block-navigation-item__label\">B</span></a></li></ul></li><li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu has-text-color has-accent-1-color\"><a class=\"wp-block-navigation-item__content\" href=\"/c\"><span class=\"wp-block-navigation-item__label\">C</span></a><ul class=\"wp-block-navigation__submenu-container has-text-color has-accent-1-color wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String P_OTHER_CHILD =
            "<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/a\"><span class=\"wp-block-navigation-item__label\">A</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><p class=\"wp-block-paragraph\">x</p></ul></li><li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu has-text-color has-accent-1-color\"><a class=\"wp-block-navigation-item__content\" href=\"/c\"><span class=\"wp-block-navigation-item__label\">C</span></a><ul class=\"wp-block-navigation__submenu-container has-text-color has-accent-1-color wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String P_LABEL_SPACE_CHILD =
            "<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/a\"><span class=\"wp-block-navigation-item__label\">A</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/b\"><span class=\"wp-block-navigation-item__label\">B</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/x\"><span class=\"wp-block-navigation-item__label\"> </span></a></li></ul></li></ul></li><li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu has-text-color has-accent-1-color\"><a class=\"wp-block-navigation-item__content\" href=\"/c\"><span class=\"wp-block-navigation-item__label\">C</span></a><ul class=\"wp-block-navigation__submenu-container has-text-color has-accent-1-color wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String P_LINK_FLAG_FIRST =
            "<li class=\"wp-block-navigation-item has-child wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/l\"><span class=\"wp-block-navigation-item__label\">L</span></a><ul class=\"wp-block-navigation__submenu-container\"><li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu has-text-color has-accent-1-color\"><a class=\"wp-block-navigation-item__content\" href=\"/b\"><span class=\"wp-block-navigation-item__label\">B</span></a><ul class=\"wp-block-navigation__submenu-container has-text-color has-accent-1-color wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li></ul></li><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/m\"><span class=\"wp-block-navigation-item__label\">M</span></a></li>";

    /** WordPress's output for this case. */
    private static final String R_NULL_CUSTOM =
            "[t]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[b]<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>[own]<li style=\"color:#abcdef\" class=\"wp-block-navigation-item has-child wp-block-navigation-submenu has-text-color\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><ul style=\"color:#abcdef\" class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu has-text-color\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String R_STYLE_LIST =
            "<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><ul style=\"color:#123\" class=\"wp-block-navigation__submenu-container has-text-color wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String R_UNSAFE_ONLY =
            "<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/p\"><span class=\"wp-block-navigation-item__label\">P</span></a><ul class=\"wp-block-navigation__submenu-container has-text-color wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String R_MISS_HTML =
            "<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/a\"><span class=\"wp-block-navigation-item__label\">A</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/b\"><span class=\"wp-block-navigation-item__label\">B</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String R_MISS_HTML_ALONE =
            "<li class=\"wp-block-navigation-item wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/b\"><span class=\"wp-block-navigation-item__label\">B</span></a></li><li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/c\"><span class=\"wp-block-navigation-item__label\">C</span></a><ul class=\"wp-block-navigation__submenu-container has-text-color has-accent-1-color wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">c</span></a></li></ul></li>";

    /** QuarkWord's output for the same markup: the inner submenu's item carries its colours (core-blocks D78). */
    private static final String QW_R_MISS_HTML =
            "<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/a\"><span class=\"wp-block-navigation-item__label\">A</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-submenu has-text-color has-accent-1-color\"><a class=\"wp-block-navigation-item__content\" href=\"/b\"><span class=\"wp-block-navigation-item__label\">B</span></a></li></ul></li>";

    /** WordPress's output for this case. */
    private static final String E_OTHER_NESTED =
            "<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/a\"><span class=\"wp-block-navigation-item__label\">A</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu has-text-color has-accent-1-color\"><a class=\"wp-block-navigation-item__content\" href=\"/b\"><span class=\"wp-block-navigation-item__label\">B</span></a><ul class=\"wp-block-navigation__submenu-container has-text-color has-accent-1-color wp-block-navigation-submenu\"><p class=\"wp-block-paragraph\">x</p></ul></li></ul></li>";

    /** WordPress's output for this case (from the review's php run). */
    private static final String R_ANC_SPAN =
            "<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu current-menu-ancestor\"><a class=\"wp-block-navigation-item__content\" href=\"/a\"><span class=\"wp-block-navigation-item__label\"><span class=\"wp-block-navigation-item current-menu-ancestor\">s</span></span><span class=\"wp-block-navigation-item__description\"><span class=\"wp-block-navigation-item current-menu-ancestor\">d</span></span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"><li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/x\"><span class=\"wp-block-navigation-item__label\">x current-menu-item</span></a></li></ul></li>";

    /** WordPress's output for this case (from the review's php run). */
    private static final String R_ANC_POS0 =
            "<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu\"><a class=\"wp-block-navigation-item__content\" href=\"/a\"><span class=\"wp-block-navigation-item__label\">A</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\">current-menu-item</ul></li>";

    /** WordPress's output for this case (from the review's php run). */
    private static final String R_ANC_POS1 =
            "<li class=\"wp-block-navigation-item has-child wp-block-navigation-submenu current-menu-ancestor\"><a class=\"wp-block-navigation-item__content\" href=\"/a\"><span class=\"wp-block-navigation-item__label\">A</span></a><ul class=\"wp-block-navigation__submenu-container wp-block-navigation-submenu\"> current-menu-item</ul></li>";
}
