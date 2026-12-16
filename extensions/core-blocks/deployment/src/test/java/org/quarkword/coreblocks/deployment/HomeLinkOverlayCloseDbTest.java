package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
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
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.persistence.Options;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.SystemIdentity;

/**
 * {@code core/home-link} and {@code core/navigation-overlay-close} on both databases, with the values WordPress 7.1.3
 * gives for the same markup, context, options and request (its php runs). Expected values write the home address as
 * {@code {home}}.
 */
class HomeLinkOverlayCloseDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            HomeLinkOverlayCloseDbTest.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class);

    private static final ObjectMapper JSON = new ObjectMapper();

    private static final String HOME_LINK = "<!-- wp:home-link /-->";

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

    @AfterEach
    void cleanUp() throws Exception {
        for (int i = undo.size() - 1; i >= 0; i--) {
            undo.get(i).run();
        }
        undo.clear();
        fixtures.cleanUp();
    }

    @Test
    void homeLinkCurrent() throws Exception {
        // current on the front page and the blog home, on any of their pages; not on the posts page, a single post
        // or without a main query; the link has no trailing slash, rel="home" and WordPress's spaces before target
        // and aria-current
        option("show_on_front", "posts");
        assertThat(inContext(
                        Optional.of(listing(Set.of("is_home", "is_front_page"), Optional.empty())),
                        HOME_LINK,
                        "{'textColor':'accent-1','style':{'color':{'background':'#eee'}}}"))
                .isEqualTo(expected(H_FRONT));
        PostSnapshot post = fixtures.create(PostFixtures.post("A post", ""));
        assertThat(render(
                        Optional.of(TestMainQueries.singular(post)),
                        "<!-- wp:home-link {\"label\":\"<b>Start</b><script>x</script>\",\"opensInNewTab\":true,"
                                + "\"description\":\"d <i>i</i>\"} /-->"))
                .isEqualTo(expected(H_SINGLE));
        assertThat(render(Optional.empty(), HOME_LINK)).isEqualTo(expected(H_NO_QUERY));
        assertThat(render(
                        Optional.of(listing(Set.of("is_home", "is_front_page"), Optional.empty())),
                        "<!-- wp:home-link {\"opensInNewTab\":true} /-->"))
                .isEqualTo(expected(H_FRONT_TAB));
        assertThat(render(
                        Optional.of(listing(Set.of("is_home", "is_front_page", "is_paged"), Optional.empty())),
                        HOME_LINK))
                .isEqualTo(expected(H_PAGED2));
        PostSnapshot about = fixtures.create(PostFixtures.page("About", ""));
        PostSnapshot blog = fixtures.create(PostFixtures.page("Blog", ""));
        option("show_on_front", "page");
        option("page_on_front", IntNode.valueOf((int) about.id().value()));
        Set<String> front = Set.of("is_front_page", "is_page", "is_singular");
        assertThat(render(Optional.of(listing(front, Optional.of(new Queried.Post(about)))), HOME_LINK))
                .isEqualTo(expected(H_STATIC_FRONT));
        assertThat(render(
                        Optional.of(listing(
                                Set.of("is_front_page", "is_page", "is_singular", "is_paged"),
                                Optional.of(new Queried.Post(about)))),
                        HOME_LINK))
                .isEqualTo(expected(H_FRONT_PAGED));
        option("page_for_posts", IntNode.valueOf((int) blog.id().value()));
        assertThat(render(Optional.of(listing(Set.of("is_home"), Optional.of(new Queried.Post(blog)))), HOME_LINK))
                .isEqualTo(expected(H_POSTS_PAGE));
    }

    @Test
    void homeLinkLabels() throws Exception {
        // an empty label is "Home" (a number or a boolean is no label); labels and descriptions go through
        // wp_kses_post; a description PHP calls empty is left out; only a true opensInNewTab opens a new tab
        PostSnapshot post = fixtures.create(PostFixtures.post("Hello", ""));
        Map<String, String> labels = new LinkedHashMap<>();
        labels.put("empty", "{'label':''}");
        labels.put("zero", "{'label':'0'}");
        labels.put("space", "{'label':' '}");
        labels.put("num", "{'label':5}");
        labels.put("true", "{'label':true}");
        labels.put("null", "{'label':null}");
        labels.put("nul", "{'label':'a\\u0000b','description':'d\\u0000e'}");
        labels.put("d0", "{'description':'0'}");
        labels.put("dsp", "{'description':' '}");
        labels.put("dnum", "{'description':5}");
        labels.put("nt1", "{'opensInNewTab':1}");
        labels.put("nts", "{'opensInNewTab':'true'}");
        labels.put("ntf", "{'opensInNewTab':false}");
        labels.put("q", "{'label':'\\\"><img src=x onerror=y>','description':'<script>z</script><em>e</em>'}");
        assertThat(render(Optional.of(TestMainQueries.singular(post)), list("home-link", labels)))
                .isEqualTo(expected(H_LABELS));
    }

    @Test
    void homeLinkColours() {
        // the context's named colours as given (no kebab case), else style.color's custom ones inline; the legacy
        // custom colours, overlay colours and font sizes of the context are not read, nor the block's own colours
        Map<String, String> contexts = new LinkedHashMap<>();
        contexts.put("named", "{'textColor':'base','backgroundColor':'contrast'}");
        contexts.put("custom-legacy", "{'customTextColor':'#111111','customBackgroundColor':'#222222'}");
        contexts.put("style", "{'style':{'color':{'text':'#333333','background':'#444444'}}}");
        contexts.put(
                "both",
                "{'textColor':'base','backgroundColor':'contrast','style':{'color':{'text':'#333333',"
                        + "'background':'#444444'}}}");
        contexts.put("overlay", "{'overlayTextColor':'base','customOverlayBackgroundColor':'#666666'}");
        contexts.put("fonts", "{'fontSize':'large','customFontSize':20,'style':{'typography':{'fontSize':'30px'}}}");
        contexts.put("empty", "{'textColor':'','style':{'color':{'text':'','background':''}}}");
        contexts.put(
                "hostile",
                "{'textColor':'a b\\\"c','style':{'color':{'text':'red;position:fixed','background':"
                        + "'#1\\\"><script>'}}}");
        contexts.put("types", "{'textColor':5,'backgroundColor':true,'style':{'color':{'text':7,'background':['x']}}}");
        contexts.put("style-str", "{'style':'color:red'}");
        contexts.put("color-str", "{'style':{'color':'red'}}");
        contexts.put("nav", "{'showSubmenuIcon':true,'submenuVisibility':'click'}");
        assertThat(contexts(HOME_LINK, contexts)).isEqualTo(expected(H_COLOURS));
        Map<String, String> css = new LinkedHashMap<>();
        css.put("inject", "{'style':{'color':{'text':'red;position:fixed','background':'url(javascript:x)'}}}");
        css.put("null", "{'style':{'color':{'text':null}}}");
        css.put("false", "{'style':{'color':{'text':false,'background':0}}}");
        css.put("bg-named-text-custom", "{'backgroundColor':'base','style':{'color':{'text':'#123'}}}");
        css.put("kebab", "{'textColor':'Accent One','backgroundColor':'x<y'}");
        assertThat(contexts(HOME_LINK, css)).isEqualTo(expected(H_CSS));
        // a named colour the context has as null still writes its classes, with an empty name
        Map<String, String> nulls = new LinkedHashMap<>();
        nulls.put("tn", "{'textColor':null}");
        nulls.put("bn", "{'backgroundColor':null}");
        assertThat(contexts(HOME_LINK, nulls)).isEqualTo(expected(RV_HL_NULL_NAMED));
        Map<String, String> supports = new LinkedHashMap<>();
        supports.put("0", "{'className':'c1','anchor':'anc'}");
        supports.put("1", "{'fontSize':'large','style':{'typography':{'lineHeight':'2'}}}");
        supports.put("2", "{'textColor':'base','style':{'color':{'text':'#123456'}}}");
        assertThat(render(Optional.empty(), list("home-link", supports))).isEqualTo(expected(H_SUPPORTS));
        assertThat(inContext(
                        Optional.empty(),
                        "<!-- wp:home-link {\"className\":\"c1\",\"textColor\":\"accent-1\"} /-->",
                        "{'textColor':'base','style':{'color':{'background':'#444444'}}}"))
                .isEqualTo(expected(H_SUPPORTS_CTX));
    }

    @Test
    void overlayClose() {
        // the icon unless the mode is exactly "text", the text in "text" and "both" ("Close" when PHP calls it
        // empty), aria-label="Close" when no text shows, whatever the text; the text through wp_kses_post
        Map<String, String> modes = new LinkedHashMap<>();
        modes.put("icon", null);
        modes.put("text", "{'displayMode':'text','text':'Shut <b>it</b><script>x</script>'}");
        modes.put("both", "{'displayMode':'both'}");
        modes.put("icon-text", "{'displayMode':'icon','text':'Bye'}");
        modes.put("text-empty", "{'displayMode':'text','text':''}");
        modes.put("text-zero", "{'displayMode':'text','text':'0'}");
        modes.put("text-space", "{'displayMode':'text','text':' '}");
        modes.put("text-default", "{'displayMode':'text'}");
        modes.put("bogus", "{'displayMode':'bogus','text':'T'}");
        modes.put("Text", "{'displayMode':'Text'}");
        modes.put("num", "{'displayMode':5}");
        modes.put("list", "{'displayMode':['text']}");
        modes.put("null", "{'displayMode':null}");
        modes.put("text-num", "{'displayMode':'both','text':5}");
        modes.put("text-true", "{'displayMode':'both','text':true}");
        modes.put("nul", "{'displayMode':'both','text':'a\\u0000b'}");
        modes.put("q", "{'displayMode':'text','text':'\\\"><img src=x onerror=y>'}");
        assertThat(render(Optional.empty(), list("navigation-overlay-close", modes)))
                .isEqualTo(O_MODES);
        Map<String, String> supports = new LinkedHashMap<>();
        supports.put("0", "{'className':'c1','anchor':'anc'}");
        supports.put(
                "1",
                "{'textColor':'base','backgroundColor':'contrast','style':{'color':{'text':'#123456'},"
                        + "'typography':{'fontSize':'20px'},'spacing':{'padding':'10px'}}}");
        supports.put("2", "{'fontSize':'large'}");
        assertThat(render(Optional.empty(), list("navigation-overlay-close", supports)))
                .isEqualTo(O_SUPPORTS);
    }

    // ---- helpers

    /** Each block of {@code name} with the attributes (JSON with ' for ", none when null), its key first. */
    private static String list(String name, Map<String, String> attributes) {
        StringBuilder out = new StringBuilder();
        attributes.forEach((key, json) -> out.append('[')
                .append(key)
                .append("]<!-- wp:")
                .append(name)
                .append(json == null ? "" : " " + json.replace('\'', '"'))
                .append(" /-->"));
        return out.append("[end]").toString();
    }

    private String expected(String expected) {
        return expected.replace(
                "{home}", CoreRenders.inRequest(scope -> links.home()).html());
    }

    private static MainQuery listing(Set<String> conditionals, Optional<Queried> queried) {
        return new MainQuery(List.of(), 0, 0, 0, 0, conditionals, queried, Map.of(), Optional.empty(), "/", Map.of());
    }

    /** WordPress's {@code do_blocks(markup)} under {@code query}. */
    private String render(Optional<MainQuery> query, String markup) {
        return CoreRenders.inRequest(scope -> {
                    query.ifPresent(queries::set);
                    StringBuilder out = new StringBuilder();
                    for (Block block : WpBlocks.parse(markup)) {
                        out.append(rendering.render(block, OptionalLong.empty()));
                    }
                    return out.toString();
                })
                .html();
    }

    private String inContext(Optional<MainQuery> query, String markup, String context) {
        return CoreRenders.inRequest(scope -> {
                    query.ifPresent(queries::set);
                    return contextHere(markup, context);
                })
                .html();
    }

    /** Each context of {@code contexts}, its key in brackets first, over {@code markup}, in one request. */
    private String contexts(String markup, Map<String, String> contexts) {
        return CoreRenders.inRequest(scope -> {
                    StringBuilder out = new StringBuilder();
                    contexts.forEach((key, context) ->
                            out.append('[').append(key).append(']').append(contextHere(markup, context)));
                    return out.toString();
                })
                .html();
    }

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

    // ---- options

    private void option(String name, String value) throws Exception {
        option(name, TextNode.valueOf(value));
    }

    private void option(String name, JsonNode value) throws Exception {
        remember(name);
        sites.call(PostFixtures.MAIN, () -> system.call(() -> options.set(name, value)));
    }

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
                String value = TestDb.kind().equals("postgresql") ? "cast(? as json)" : "?";
                Jdbc.update(
                        dataSource,
                        "insert into qw_option (site_id, name, value, autoload) values (1, ?, " + value + ", true)",
                        name,
                        row.get(0));
            }
        });
    }

    // ---- WordPress's output

    /** WordPress's output. */
    private static final String H_FRONT =
            "<li style=\"background-color: #eee\" class=\"has-text-color has-accent-1-color has-background wp-bl"
                    + "ock-navigation-item current-menu-item wp-block-home-link\"><a class=\"wp-block-home-link__content "
                    + "wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\"  aria-current=\"page\">Home</a></li>";

    /** WordPress's output. */
    private static final String H_SINGLE =
            "<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__content wp"
                    + "-block-navigation-item__content\" href=\"{home}\" rel=\"home\"  target=\"_blank\"><b>Start</b>x<span cl"
                    + "ass=\"wp-block-navigation-item__description\">d <i>i</i></span></a></li>";

    /** WordPress's output. */
    private static final String H_NO_QUERY =
            "<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__content wp"
                    + "-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>";

    /** WordPress's output. */
    private static final String H_FRONT_TAB =
            "<li class=\"wp-block-navigation-item current-menu-item wp-block-home-link\"><a class=\"wp-block-hom"
                    + "e-link__content wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\"  target=\"_blank\" ari"
                    + "a-current=\"page\">Home</a></li>";

    /** WordPress's output. */
    private static final String H_PAGED2 =
            "<li class=\"wp-block-navigation-item current-menu-item wp-block-home-link\"><a class=\"wp-block-hom"
                    + "e-link__content wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\"  aria-current=\"page\""
                    + ">Home</a></li>";

    /** WordPress's output. */
    private static final String H_STATIC_FRONT =
            "<li class=\"wp-block-navigation-item current-menu-item wp-block-home-link\"><a class=\"wp-block-hom"
                    + "e-link__content wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\"  aria-current=\"page\""
                    + ">Home</a></li>";

    /** WordPress's output. */
    private static final String H_FRONT_PAGED =
            "<li class=\"wp-block-navigation-item current-menu-item wp-block-home-link\"><a class=\"wp-block-hom"
                    + "e-link__content wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\"  aria-current=\"page\""
                    + ">Home</a></li>";

    /** WordPress's output. */
    private static final String H_POSTS_PAGE =
            "<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__content wp"
                    + "-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>";

    /** WordPress's output. */
    private static final String H_LABELS =
            "[empty]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__con"
                    + "tent wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[zero]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__cont"
                    + "ent wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[space]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__con"
                    + "tent wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" > </a></li>"
                    + "[num]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__conte"
                    + "nt wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[true]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__cont"
                    + "ent wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[null]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__cont"
                    + "ent wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[nul]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__conte"
                    + "nt wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >ab<span class=\"wp-block-navigati"
                    + "on-item__description\">de</span></a></li>"
                    + "[d0]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__conten"
                    + "t wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[dsp]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__conte"
                    + "nt wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home<span class=\"wp-block-naviga"
                    + "tion-item__description\"> </span></a></li>"
                    + "[dnum]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__cont"
                    + "ent wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[nt1]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__conte"
                    + "nt wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[nts]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__conte"
                    + "nt wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[ntf]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__conte"
                    + "nt wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[q]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__content"
                    + " wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >\"&gt;<img src=\"x\"><span class=\"wp-"
                    + "block-navigation-item__description\">z<em>e</em></span></a></li>"
                    + "[end]";

    /** WordPress's output. */
    private static final String H_COLOURS =
            "[named]<li class=\"has-text-color has-base-color has-background has-contrast-background-color wp-"
                    + "block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__content wp-block-navigat"
                    + "ion-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[custom-legacy]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-l"
                    + "ink__content wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[style]<li style=\"color: #333333;background-color: #444444\" class=\"has-text-color has-background"
                    + " wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__content wp-block-nav"
                    + "igation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[both]<li class=\"has-text-color has-base-color has-background has-contrast-background-color wp-b"
                    + "lock-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__content wp-block-navigati"
                    + "on-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[overlay]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__c"
                    + "ontent wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[fonts]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__con"
                    + "tent wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[empty]<li style=\"background-color:\" class=\"has-text-color has--color has-background wp-block-na"
                    + "vigation-item wp-block-home-link\"><a class=\"wp-block-home-link__content wp-block-navigation-item"
                    + "__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[hostile]<li style=\"background-color: #1&quot;&gt;&lt;script&gt;\" class=\"has-text-color has-a b&"
                    + "quot;c-color has-background wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home"
                    + "-link__content wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[types]<li class=\"has-text-color has-5-color has-background has-1-background-color wp-block-navi"
                    + "gation-item wp-block-home-link\"><a class=\"wp-block-home-link__content wp-block-navigation-item__"
                    + "content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[style-str]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link_"
                    + "_content wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[color-str]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link_"
                    + "_content wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[nav]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__conte"
                    + "nt wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>";

    /** WordPress's output. */
    private static final String H_CSS =
            "[inject]<li style=\"color: red;position:fixed\" class=\"has-text-color has-background wp-block-navi"
                    + "gation-item wp-block-home-link\"><a class=\"wp-block-home-link__content wp-block-navigation-item__"
                    + "content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[null]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__cont"
                    + "ent wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[false]<li style=\"color:;background-color: 0\" class=\"has-text-color has-background wp-block-navi"
                    + "gation-item wp-block-home-link\"><a class=\"wp-block-home-link__content wp-block-navigation-item__"
                    + "content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[bg-named-text-custom]<li style=\"color: #123\" class=\"has-text-color has-background has-base-back"
                    + "ground-color wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__content "
                    + "wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[kebab]<li class=\"has-text-color has-Accent One-color has-background has-x&lt;y-background-color"
                    + " wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__content wp-block-nav"
                    + "igation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>";

    /** WordPress's output. */
    private static final String H_SUPPORTS =
            "[0]<li class=\"wp-block-navigation-item c1 wp-block-home-link\" id=\"anc\"><a class=\"wp-block-home-l"
                    + "ink__content wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[1]<li style=\"line-height:2\" class=\"wp-block-navigation-item wp-block-home-link has-large-font-s"
                    + "ize\"><a class=\"wp-block-home-link__content wp-block-navigation-item__content\" href=\"{home}\" rel="
                    + "\"home\" >Home</a></li>"
                    + "[2]<li class=\"wp-block-navigation-item wp-block-home-link\"><a class=\"wp-block-home-link__content"
                    + " wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>"
                    + "[end]";

    /** WordPress's output. */
    private static final String H_SUPPORTS_CTX =
            "<li style=\"background-color: #444444\" class=\"has-text-color has-base-color has-background wp-blo"
                    + "ck-navigation-item c1 wp-block-home-link\"><a class=\"wp-block-home-link__content wp-block-navigat"
                    + "ion-item__content\" href=\"{home}\" rel=\"home\" >Home</a></li>";

    /** WordPress's output. */
    private static final String O_MODES =
            "[icon]<button class=\"wp-block-navigation-overlay-close\" type=\"button\" aria-label=\"Close\" ><svg x"
                    + "mlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" aria-hidden=\"true\" "
                    + "focusable=\"false\"><path d=\"M13 11.8l6.1-6.3-1.1-1-6.1 6.2-6.1-6.2-1.1 1 6.1 6.3-6.5 6.7 1.1 1 6."
                    + "5-6.6 6.5 6.6 1.1-1z\" /></svg></button>"
                    + "[text]<button class=\"wp-block-navigation-overlay-close\" type=\"button\"  ><span class=\"wp-block-na"
                    + "vigation-overlay-close__text\">Shut <b>it</b>x</span></button>"
                    + "[both]<button class=\"wp-block-navigation-overlay-close\" type=\"button\"  ><svg xmlns=\"http://www.w"
                    + "3.org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" aria-hidden=\"true\" focusable=\"false\">"
                    + "<path d=\"M13 11.8l6.1-6.3-1.1-1-6.1 6.2-6.1-6.2-1.1 1 6.1 6.3-6.5 6.7 1.1 1 6.5-6.6 6.5 6.6 1.1-"
                    + "1z\" /></svg><span class=\"wp-block-navigation-overlay-close__text\">Close</span></button>"
                    + "[icon-text]<button class=\"wp-block-navigation-overlay-close\" type=\"button\" aria-label=\"Close\" ><"
                    + "svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" aria-hidden=\"t"
                    + "rue\" focusable=\"false\"><path d=\"M13 11.8l6.1-6.3-1.1-1-6.1 6.2-6.1-6.2-1.1 1 6.1 6.3-6.5 6.7 1.1"
                    + " 1 6.5-6.6 6.5 6.6 1.1-1z\" /></svg></button>"
                    + "[text-empty]<button class=\"wp-block-navigation-overlay-close\" type=\"button\"  ><span class=\"wp-bl"
                    + "ock-navigation-overlay-close__text\">Close</span></button>"
                    + "[text-zero]<button class=\"wp-block-navigation-overlay-close\" type=\"button\"  ><span class=\"wp-blo"
                    + "ck-navigation-overlay-close__text\">Close</span></button>"
                    + "[text-space]<button class=\"wp-block-navigation-overlay-close\" type=\"button\"  ><span class=\"wp-bl"
                    + "ock-navigation-overlay-close__text\"> </span></button>"
                    + "[text-default]<button class=\"wp-block-navigation-overlay-close\" type=\"button\"  ><span class=\"wp-"
                    + "block-navigation-overlay-close__text\">Close</span></button>"
                    + "[bogus]<button class=\"wp-block-navigation-overlay-close\" type=\"button\" aria-label=\"Close\" ><svg "
                    + "xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" aria-hidden=\"true\""
                    + " focusable=\"false\"><path d=\"M13 11.8l6.1-6.3-1.1-1-6.1 6.2-6.1-6.2-1.1 1 6.1 6.3-6.5 6.7 1.1 1 6"
                    + ".5-6.6 6.5 6.6 1.1-1z\" /></svg></button>"
                    + "[Text]<button class=\"wp-block-navigation-overlay-close\" type=\"button\" aria-label=\"Close\" ><svg x"
                    + "mlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" aria-hidden=\"true\" "
                    + "focusable=\"false\"><path d=\"M13 11.8l6.1-6.3-1.1-1-6.1 6.2-6.1-6.2-1.1 1 6.1 6.3-6.5 6.7 1.1 1 6."
                    + "5-6.6 6.5 6.6 1.1-1z\" /></svg></button>"
                    + "[num]<button class=\"wp-block-navigation-overlay-close\" type=\"button\" aria-label=\"Close\" ><svg xm"
                    + "lns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" aria-hidden=\"true\" f"
                    + "ocusable=\"false\"><path d=\"M13 11.8l6.1-6.3-1.1-1-6.1 6.2-6.1-6.2-1.1 1 6.1 6.3-6.5 6.7 1.1 1 6.5"
                    + "-6.6 6.5 6.6 1.1-1z\" /></svg></button>"
                    + "[list]<button class=\"wp-block-navigation-overlay-close\" type=\"button\" aria-label=\"Close\" ><svg x"
                    + "mlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" aria-hidden=\"true\" "
                    + "focusable=\"false\"><path d=\"M13 11.8l6.1-6.3-1.1-1-6.1 6.2-6.1-6.2-1.1 1 6.1 6.3-6.5 6.7 1.1 1 6."
                    + "5-6.6 6.5 6.6 1.1-1z\" /></svg></button>"
                    + "[null]<button class=\"wp-block-navigation-overlay-close\" type=\"button\" aria-label=\"Close\" ><svg x"
                    + "mlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" aria-hidden=\"true\" "
                    + "focusable=\"false\"><path d=\"M13 11.8l6.1-6.3-1.1-1-6.1 6.2-6.1-6.2-1.1 1 6.1 6.3-6.5 6.7 1.1 1 6."
                    + "5-6.6 6.5 6.6 1.1-1z\" /></svg></button>"
                    + "[text-num]<button class=\"wp-block-navigation-overlay-close\" type=\"button\"  ><svg xmlns=\"http://w"
                    + "ww.w3.org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" aria-hidden=\"true\" focusable=\"fal"
                    + "se\"><path d=\"M13 11.8l6.1-6.3-1.1-1-6.1 6.2-6.1-6.2-1.1 1 6.1 6.3-6.5 6.7 1.1 1 6.5-6.6 6.5 6.6 "
                    + "1.1-1z\" /></svg><span class=\"wp-block-navigation-overlay-close__text\">Close</span></button>"
                    + "[text-true]<button class=\"wp-block-navigation-overlay-close\" type=\"button\"  ><svg xmlns=\"http://"
                    + "www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" aria-hidden=\"true\" focusable=\"fa"
                    + "lse\"><path d=\"M13 11.8l6.1-6.3-1.1-1-6.1 6.2-6.1-6.2-1.1 1 6.1 6.3-6.5 6.7 1.1 1 6.5-6.6 6.5 6.6"
                    + " 1.1-1z\" /></svg><span class=\"wp-block-navigation-overlay-close__text\">Close</span></button>"
                    + "[nul]<button class=\"wp-block-navigation-overlay-close\" type=\"button\"  ><svg xmlns=\"http://www.w3"
                    + ".org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" aria-hidden=\"true\" focusable=\"false\"><"
                    + "path d=\"M13 11.8l6.1-6.3-1.1-1-6.1 6.2-6.1-6.2-1.1 1 6.1 6.3-6.5 6.7 1.1 1 6.5-6.6 6.5 6.6 1.1-1"
                    + "z\" /></svg><span class=\"wp-block-navigation-overlay-close__text\">ab</span></button>"
                    + "[q]<button class=\"wp-block-navigation-overlay-close\" type=\"button\"  ><span class=\"wp-block-navig"
                    + "ation-overlay-close__text\">\"&gt;<img src=\"x\"></span></button>"
                    + "[end]";

    /** WordPress's output. */
    private static final String O_SUPPORTS =
            "[0]<button class=\"c1 wp-block-navigation-overlay-close\" type=\"button\" aria-label=\"Close\" ><svg x"
                    + "mlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" aria-hidden=\"true\" "
                    + "focusable=\"false\"><path d=\"M13 11.8l6.1-6.3-1.1-1-6.1 6.2-6.1-6.2-1.1 1 6.1 6.3-6.5 6.7 1.1 1 6."
                    + "5-6.6 6.5 6.6 1.1-1z\" /></svg></button>"
                    + "[1]<button style=\"font-size:20px;padding:10px\" class=\"wp-block-navigation-overlay-close has-text"
                    + "-color has-base-color has-background has-contrast-background-color\" type=\"button\" aria-label=\"Cl"
                    + "ose\" ><svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" aria-hi"
                    + "dden=\"true\" focusable=\"false\"><path d=\"M13 11.8l6.1-6.3-1.1-1-6.1 6.2-6.1-6.2-1.1 1 6.1 6.3-6.5 "
                    + "6.7 1.1 1 6.5-6.6 6.5 6.6 1.1-1z\" /></svg></button>"
                    + "[2]<button class=\"wp-block-navigation-overlay-close has-large-font-size\" type=\"button\" aria-labe"
                    + "l=\"Close\" ><svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\" height=\"24\" ar"
                    + "ia-hidden=\"true\" focusable=\"false\"><path d=\"M13 11.8l6.1-6.3-1.1-1-6.1 6.2-6.1-6.2-1.1 1 6.1 6.3"
                    + "-6.5 6.7 1.1 1 6.5-6.6 6.5 6.6 1.1-1z\" /></svg></button>"
                    + "[end]";

    /** WordPress's output. */
    private static final String RV_HL_NULL_NAMED =
            "[tn]<li class=\"has-text-color has--color wp-block-navigation-item wp-block-home-link\"><a class=\""
                    + "wp-block-home-link__content wp-block-navigation-item__content\" href=\"{home}\" rel=\"home\" >Home</a"
                    + "></li>"
                    + "[bn]<li class=\"has-background has--background-color wp-block-navigation-item wp-block-home-link\""
                    + "><a class=\"wp-block-home-link__content wp-block-navigation-item__content\" href=\"{home}\" rel=\"hom"
                    + "e\" >Home</a></li>";
}
