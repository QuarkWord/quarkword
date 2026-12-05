package org.quarkword.blocksrender.runtime.supports;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.blocksrender.runtime.SupportsPipelines;

/**
 * The custom CSS support: the {@code render_block_data} filter that hashes the block into its
 * {@code wp-custom-css-*} class and adds the scoped CSS to {@code wp-block-custom-css}, the scoping itself
 * ({@code WP_Theme_JSON::process_blocks_custom_css} and {@code scope_selector}), and the {@code render_block} filter
 * that copies {@code has-custom-css} and the class. The verification items as WordPress 7.1.3 recorded them (bt.jsonl,
 * Twenty Twenty-Five), then inputs settled with php through the parity driver ({@code supports_render} and
 * {@code supports_call}, theme {@code twentytwentyfive}).
 */
class CustomCssTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String THEME = "twentytwentyfive";

    @BeforeEach
    void noExtras() {
        SupportTestBlocks.extra = JSON.createObjectNode();
    }

    @ParameterizedTest(name = "BT-G{0}")
    @ValueSource(ints = {119, 120, 121, 122, 123, 124, 125, 126, 127})
    void itemsRenderAsWordPressRecordedThem(int g) {
        ElementsTest.assertRecorded(
                g,
                SupportsPipelines.page(
                        THEME, ReaderItems.readerD(g).path("markup").asText()));
    }

    @Test
    void aHiddenBlockStillAddsItsCss() {
        // the custom CSS is added by render_block_data before the visibility filter empties the block
        SupportsPipelines.Page page = SupportsPipelines.page(
                THEME, ReaderItems.readerD(162).path("markup").asText());
        assertThat(page.inline())
                .containsExactly(Map.entry(
                        "wp-block-custom-css",
                        ReaderItems.readerD(162)
                                .path("inline")
                                .path("wp-block-custom-css")
                                .asText()));
        assertThat(page.html())
                .isEqualTo(ReaderItems.readerD(162).path("html").asText())
                .isEmpty();
    }

    @Test
    void theClassHashesTheParsedBlock() {
        // the hash of the block as parse_blocks gives it
        assertThat(ReaderItems.readerD(163).path("result").asText()).isEqualTo("wp-custom-css-024ef401");
        assertThat(SupportsPipelines.page(
                                THEME,
                                "<!-- wp:paragraph {\"style\":{\"css\":\"color: red; padding: 4px;\"}} --><p>a</p><!-- /wp:paragraph -->")
                        .html())
                .contains("wp-custom-css-024ef401");
    }

    private static String css(String css) {
        try {
            return "<!-- wp:paragraph {\"style\":{\"css\":" + JSON.writeValueAsString(css)
                    + "}} --><p>a</p><!-- /wp:paragraph -->";
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void cssWithStyleCloserIsRefused() {
        // bt-121 and its variants (php): "<", an optional "/", then an ASCII word character refuses the CSS; text
        // that is empty after PHP's trim gives nothing; "0", "&" and "&&" give the class without a rule
        List<String[]> rows = new ArrayList<>();
        rows.add(new String[] {"a</style", "<p class=\"wp-block-paragraph\">a</p>", ""});
        rows.add(new String[] {"a<script", "<p class=\"wp-block-paragraph\">a</p>", ""});
        rows.add(new String[] {
            "a< /x",
            "<p class=\"has-custom-css wp-custom-css-5958a181 wp-block-paragraph\">a</p>",
            ":root :where(.wp-custom-css-5958a181){a< /x}"
        });
        rows.add(new String[] {
            "a</ x",
            "<p class=\"has-custom-css wp-custom-css-c0a4114c wp-block-paragraph\">a</p>",
            ":root :where(.wp-custom-css-c0a4114c){a</ x}"
        });
        rows.add(new String[] {"a<x", "<p class=\"wp-block-paragraph\">a</p>", ""});
        rows.add(new String[] {"a<1", "<p class=\"wp-block-paragraph\">a</p>", ""});
        rows.add(new String[] {"a<_", "<p class=\"wp-block-paragraph\">a</p>", ""});
        rows.add(new String[] {
            "a<-",
            "<p class=\"has-custom-css wp-custom-css-0298a0db wp-block-paragraph\">a</p>",
            ":root :where(.wp-custom-css-0298a0db){a<-}"
        });
        rows.add(new String[] {
            "a</",
            "<p class=\"has-custom-css wp-custom-css-60e27453 wp-block-paragraph\">a</p>",
            ":root :where(.wp-custom-css-60e27453){a</}"
        });
        rows.add(new String[] {
            "a<",
            "<p class=\"has-custom-css wp-custom-css-d8d49e67 wp-block-paragraph\">a</p>",
            ":root :where(.wp-custom-css-d8d49e67){a<}"
        });
        rows.add(new String[] {
            "a<\u00e9",
            "<p class=\"has-custom-css wp-custom-css-e864319f wp-block-paragraph\">a</p>",
            ":root :where(.wp-custom-css-e864319f){a<\u00e9}"
        });
        rows.add(new String[] {
            "a<\u00a0x",
            "<p class=\"has-custom-css wp-custom-css-613eb3f7 wp-block-paragraph\">a</p>",
            ":root :where(.wp-custom-css-613eb3f7){a<\u00a0x}"
        });
        rows.add(new String[] {
            "a<\nx",
            "<p class=\"has-custom-css wp-custom-css-73b0ceff wp-block-paragraph\">a</p>",
            ":root :where(.wp-custom-css-73b0ceff){a<\nx}"
        });
        rows.add(new String[] {
            "a</\nx",
            "<p class=\"has-custom-css wp-custom-css-e1608797 wp-block-paragraph\">a</p>",
            ":root :where(.wp-custom-css-e1608797){a</\nx}"
        });
        rows.add(new String[] {
            "a<//x",
            "<p class=\"has-custom-css wp-custom-css-fcf119ec wp-block-paragraph\">a</p>",
            ":root :where(.wp-custom-css-fcf119ec){a<//x}"
        });
        rows.add(new String[] {
            "a<!x",
            "<p class=\"has-custom-css wp-custom-css-19529965 wp-block-paragraph\">a</p>",
            ":root :where(.wp-custom-css-19529965){a<!x}"
        });
        rows.add(new String[] {
            "a<?x",
            "<p class=\"has-custom-css wp-custom-css-3006c4a3 wp-block-paragraph\">a</p>",
            ":root :where(.wp-custom-css-3006c4a3){a<?x}"
        });
        rows.add(new String[] {
            "a< x",
            "<p class=\"has-custom-css wp-custom-css-1a0049c6 wp-block-paragraph\">a</p>",
            ":root :where(.wp-custom-css-1a0049c6){a< x}"
        });
        rows.add(new String[] {
            "a<\tx",
            "<p class=\"has-custom-css wp-custom-css-e82576bd wp-block-paragraph\">a</p>",
            ":root :where(.wp-custom-css-e82576bd){a<\tx}"
        });
        rows.add(new String[] {"a</X", "<p class=\"wp-block-paragraph\">a</p>", ""});
        rows.add(new String[] {"a<A", "<p class=\"wp-block-paragraph\">a</p>", ""});
        rows.add(new String[] {
            "x<\u0130",
            "<p class=\"has-custom-css wp-custom-css-39228237 wp-block-paragraph\">a</p>",
            ":root :where(.wp-custom-css-39228237){x<\u0130}"
        });
        rows.add(new String[] {"color:red;</style><script>", "<p class=\"wp-block-paragraph\">a</p>", ""});
        rows.add(new String[] {
            "color:red;< /style>",
            "<p class=\"has-custom-css wp-custom-css-14fa9672 wp-block-paragraph\">a</p>",
            ":root :where(.wp-custom-css-14fa9672){color:red;< /style>}"
        });
        rows.add(new String[] {"\u000b", "<p class=\"wp-block-paragraph\">a</p>", ""});
        rows.add(new String[] {"\u0000", "<p class=\"wp-block-paragraph\">a</p>", ""});
        rows.add(new String[] {
            "\u00a0",
            "<p class=\"has-custom-css wp-custom-css-05f7c170 wp-block-paragraph\">a</p>",
            ":root :where(.wp-custom-css-05f7c170){\u00a0}"
        });
        rows.add(new String[] {"\t\n\r ", "<p class=\"wp-block-paragraph\">a</p>", ""});
        rows.add(new String[] {"0", "<p class=\"has-custom-css wp-custom-css-05eb7de5 wp-block-paragraph\">a</p>", ""});
        rows.add(new String[] {
            "00",
            "<p class=\"has-custom-css wp-custom-css-dbbceb8c wp-block-paragraph\">a</p>",
            ":root :where(.wp-custom-css-dbbceb8c){00}"
        });
        rows.add(new String[] {
            " 0 ",
            "<p class=\"has-custom-css wp-custom-css-e0d3598f wp-block-paragraph\">a</p>",
            ":root :where(.wp-custom-css-e0d3598f){0}"
        });
        rows.add(new String[] {"&", "<p class=\"has-custom-css wp-custom-css-03c8c68d wp-block-paragraph\">a</p>", ""});
        rows.add(
                new String[] {"&&", "<p class=\"has-custom-css wp-custom-css-d6782f45 wp-block-paragraph\">a</p>", ""});
        rows.add(new String[] {
            "{}",
            "<p class=\"has-custom-css wp-custom-css-8a457fc3 wp-block-paragraph\">a</p>",
            ":root :where(.wp-custom-css-8a457fc3){}"
        });
        rows.add(new String[] {
            " & ",
            "<p class=\"has-custom-css wp-custom-css-9c5000c3 wp-block-paragraph\">a</p>",
            ":root :where(.wp-custom-css-9c5000c3){}:root :where(.wp-custom-css-9c5000c3){}"
        });
        rows.add(new String[] {
            "x&0",
            "<p class=\"has-custom-css wp-custom-css-3b588553 wp-block-paragraph\">a</p>",
            ":root :where(.wp-custom-css-3b588553){x}"
        });
        for (String[] row : rows) {
            SupportsPipelines.Page page = SupportsPipelines.page(THEME, css(row[0]));
            assertThat(page.html()).as(row[0]).isEqualTo(row[1]);
            assertThat(page.inline().getOrDefault("wp-block-custom-css", ""))
                    .as(row[0])
                    .isEqualTo(row[2]);
        }
        // php: a style.css that is not text gives nothing
        for (String value : new String[] {"5", "true", "[\"a\"]", "{\"a\":\"b\"}", "null"}) {
            SupportsPipelines.Page page = SupportsPipelines.page(
                    THEME, "<!-- wp:paragraph {\"style\":{\"css\":" + value + "}} --><p>a</p><!-- /wp:paragraph -->");
            assertThat(page.html()).as(value).isEqualTo("<p class=\"wp-block-paragraph\">a</p>");
            assertThat(page.inline()).as(value).isEmpty();
        }
    }

    @Test
    void theClassIsAppendedToATextClassName() {
        // php (a dynamic block's wrapper prints the className): text gets " " and the class, anything else is
        // replaced by the class
        Map<String, String> forms = new LinkedHashMap<>();
        forms.put("5", "wp-custom-css-c915223d wp-block-qw-dyn has-custom-css");
        forms.put("true", "wp-custom-css-3a14111e wp-block-qw-dyn has-custom-css");
        forms.put("false", "wp-custom-css-0b5b89b0 wp-block-qw-dyn has-custom-css");
        forms.put("\"0\"", "0 wp-custom-css-f4a7e66a wp-block-qw-dyn has-custom-css");
        forms.put("null", "wp-custom-css-1a28107e wp-block-qw-dyn has-custom-css");
        forms.put("[\"a\",\"b\"]", "wp-custom-css-e37d8122 wp-block-qw-dyn has-custom-css");
        forms.put("\"a \"", "a wp-custom-css-eee0791d wp-block-qw-dyn has-custom-css");
        forms.forEach((className, classes) -> assertThat(SupportsPipelines.page(
                                THEME,
                                "<!-- wp:qw/dyn {\"className\":" + className
                                        + ",\"style\":{\"css\":\"color:red\"}} /-->")
                        .html())
                .as(className)
                .isEqualTo("<div class=\"" + classes + "\"></div>"));
    }

    @Test
    void theHandleIsQueuedWithTheRequestsFirstTextOnly() {
        // php's page: a hidden group's inner block adds the first text, the group's empty render takes the handle
        // back, and the later visible block's text does not queue it again; with the visible block first, both print
        String hidden = "<!-- wp:group {\"metadata\":{\"blockVisibility\":false}} --><div class=\"wp-block-group\">"
                + css("color: blue;") + "</div><!-- /wp:group -->";
        String visible = css("color: red;");
        assertThat(ScopeAccess.run(() -> {
                    SupportsPipelines.page(THEME, hidden + visible);
                    return ScopeAccess.current().assets().styles();
                }))
                .doesNotContain("wp-block-custom-css");
        assertThat(ScopeAccess.run(() -> {
                    SupportsPipelines.page(THEME, visible + hidden);
                    return ScopeAccess.current().assets().styles();
                }))
                .contains("wp-block-custom-css");
    }

    @Test
    void equalTextIsAddedOncePerRequest() {
        // bt-125 across two requests and within one: the dedupe set is the request's
        String markup = css("color:green");
        assertThat(ScopeAccess.run(
                        () -> SupportsPipelines.page(THEME, markup + markup).inline()))
                .containsExactly(
                        Map.entry("wp-block-custom-css", ":root :where(.wp-custom-css-13e9099c){color:green}"));
        assertThat(ScopeAccess.run(() -> SupportsPipelines.page(THEME, markup).inline()))
                .containsExactly(
                        Map.entry("wp-block-custom-css", ":root :where(.wp-custom-css-13e9099c){color:green}"));
        assertThat(ScopeAccess.run(() -> {
                    SupportsPipelines.page(THEME, markup);
                    return ScopeAccess.current().assets().styles();
                }))
                .contains("wp-block-custom-css");
    }

    @Test
    void processScopesEachPart() {
        // php: WP_Theme_JSON::process_blocks_custom_css(css, selector)
        List<String[]> process = new ArrayList<>();
        process.add(new String[] {" a, b{x}", ".c", ":root :where(.c a, .c b){x}"});
        process.add(new String[] {"a,b{x}", ".c", ":root :where(.ca,b){x}"});
        process.add(new String[] {" a,,b{x}", ".c", ":root :where(.c a, .c, .c b){x}"});
        process.add(new String[] {" a, {x}", ".c", ":root :where(.c a, .c){x}"});
        process.add(new String[] {"a{b{c}}", ".c", ""});
        process.add(new String[] {"a{b}c{d}", ".c", ""});
        process.add(new String[] {"a}b{c", ".c", ":root :where(.cab){c}"});
        process.add(new String[] {"{x", ".c", ":root :where(.c){x}"});
        process.add(new String[] {"x{", ".c", ":root :where(.cx){}"});
        process.add(new String[] {"a::before{x}", ".c", ":root :where(.ca)::before{x}"});
        process.add(new String[] {" ::before{x}", ".c", ":root :where(.c) ::before{x}"});
        process.add(new String[] {" > ::after{x}", ".c", ":root :where(.c) > ::after{x}"});
        process.add(new String[] {"::a::a{x}", ".c", ":root :where(.c)::a{x}"});
        process.add(new String[] {" ::a, ::b{x}", ".c", ":root :where(.c, ::b) ::a{x}"});
        process.add(new String[] {":hover::before{x}", ".c", ":root :where(.c:hover)::before{x}"});
        process.add(new String[] {"a ::Before-x{y}", ".c", ":root :where(.ca) ::Before-x{y}"});
        process.add(new String[] {"::{x}", ".c", ":root :where(.c::){x}"});
        process.add(new String[] {"::1{x}", ".c", ":root :where(.c::1){x}"});
        process.add(new String[] {"\t::a{x}", ".c", ":root :where(.c)\t::a{x}"});
        process.add(new String[] {"\u000b::a{x}", ".c", ":root :where(.c)\u000b::a{x}"});
        process.add(new String[] {"\u00a0::a{x}", ".c", ":root :where(.c\u00a0)::a{x}"});
        process.add(new String[] {"  a{ x }", ".c", ":root :where(.c a){x}"});
        process.add(new String[] {" a{x}}}}", ".c", ":root :where(.c a){x}"});
        process.add(new String[] {"\n a{x}", ".c", ":root :where(.c\n a){x}"});
        process.add(new String[] {" a{x} b{y}", ".c", ""});
        process.add(new String[] {"x;y{a}", ".c", ":root :where(.cx;y){a}"});
        process.add(new String[] {"::a b{c}", ".c", ":root :where(.c b)::a{c}"});
        process.add(new String[] {" > a{x}", ".c", ":root :where(.c > a){x}"});
        process.add(new String[] {",a{x}", ".c", ":root :where(.c,a){x}"});
        process.add(new String[] {" a ,b{x}", ".c", ":root :where(.c a, .c b){x}"});
        process.add(new String[] {" a{x}\u0000", ".c", ":root :where(.c a){x}"});
        process.add(new String[] {" ::a::b{x}", ".c", ":root :where(.c::b) ::a{x}"});
        process.add(new String[] {"+::a{x}", ".c", ":root :where(.c)+::a{x}"});
        process.add(new String[] {"~ ::a{x}", ".c", ":root :where(.c)~ ::a{x}"});
        process.add(new String[] {"a~::a{x}", ".c", ":root :where(.ca)~::a{x}"});
        process.add(new String[] {"0{x}", ".c", ":root :where(.c0){x}"});
        process.add(new String[] {" 0{x}", ".c", ":root :where(.c){x}"});
        process.add(new String[] {"a{0}", ".c", ":root :where(.ca){0}"});
        process.add(new String[] {"a{ 0 }", ".c", ":root :where(.ca){0}"});
        process.add(new String[] {" :is(a,b) ::before{x}", ".c", ":root :where(.c :is(a,b)) ::before{x}"});
        process.add(new String[] {"  ::before{x}", ".c", ":root :where(.c)  ::before{x}"});
        process.add(new String[] {"0", ".c", ""});
        process.add(new String[] {"", ".c", ""});
        process.add(new String[] {"&", ".c", ""});
        process.add(new String[] {"&&", ".c", ""});
        process.add(new String[] {" & ", ".c", ":root :where(.c){}:root :where(.c){}"});
        process.add(new String[] {"x&0", ".c", ":root :where(.c){x}"});
        process.add(new String[] {"x&&y", ".c", ":root :where(.c){x}:root :where(.c){y}"});
        process.add(new String[] {"{}", ".c", ":root :where(.c){}"});
        process.add(new String[] {"a{b}", ".c", ":root :where(.ca){b}"});
        process.add(new String[] {"&{}", ".c", ":root :where(.c){}"});
        process.add(new String[] {
            "color:red; & a{color:blue} &:hover{opacity:.5} & ::before{content:'x'}",
            ".c",
            ":root :where(.c){color:red;}:root :where(.c a){color:blue}:root :where(.c:hover){opacity:.5}:root :where(.c) ::before{content:'x'}"
        });
        process.add(new String[] {" a, b{x}", ".c, .d", ":root :where(.c a, .c b, .d a, .d b){x}"});
        process.add(new String[] {"a{x}", ".c, .d", ":root :where(.ca, .da){x}"});
        process.add(new String[] {"x", ".c, .d", ":root :where(.c, .d){x}"});
        process.add(new String[] {"x", " .c ", ":root :where(.c){x}"});
        process.add(new String[] {"a{x}", " .c ", ":root :where(.ca){x}"});
        process.add(new String[] {" a{x}", "", ":root :where( a){x}"});
        process.add(new String[] {"x", "", ":root :where(){x}"});
        process.add(new String[] {"a{x}", ".c,", ":root :where(.ca, a){x}"});
        process.add(new String[] {" a{x}", ".c,", ":root :where(.c a){x}"});
        process.add(new String[] {" a{x}", ",.c", ":root :where(a, .c a){x}"});
        process.add(new String[] {" a, b{x}", " .c , .d ", ":root :where(.c a, .c b, .d a, .d b){x}"});
        process.add(new String[] {"x", "\u000b.c\u000b", ":root :where(.c){x}"});
        process.add(new String[] {"a{x}", "\u000b.c\u000b", ":root :where(\u000b.c\u000ba){x}"});
        process.add(new String[] {"a{x}", "\t.c,\n.d", ":root :where(.ca, .da){x}"});
        process.add(new String[] {" a{x}", "\t.c\t", ":root :where(.c a){x}"});
        process.add(new String[] {"a{x}", "\u000b.c,\u000b.d\u0000", ":root :where(\u000b.ca, \u000b.d\u0000a){x}"});
        process.add(new String[] {"a{x}", ".c,(x,y)", ":root :where(.ca, (x,y)a){x}"});
        process.add(new String[] {"a{x}", "(x,y),.c", ":root :where((x,y)a, .ca){x}"});
        process.add(new String[] {"x", "\u0000.c\u0000", ":root :where(.c){x}"});
        process.add(new String[] {" a{x}", "\u000b.c\u000b", ":root :where(\u000b.c\u000b a){x}"});
        process.add(new String[] {" a{x}", "0", ":root :where( a){x}"});
        process.add(new String[] {"x", "0", ":root :where(0){x}"});
        process.add(new String[] {"a{x}", "0", ":root :where(0a){x}"});
        process.add(new String[] {"a{x}", "", ":root :where(a){x}"});
        process.add(new String[] {"a{x}", " ", ":root :where(a){x}"});
        process.add(new String[] {"a{x}", ".c,,", ":root :where(.ca, a, a){x}"});
        process.add(new String[] {"x", ".c,,", ":root :where(.c,,){x}"});
        process.add(new String[] {"a{x}", ".c,\"x,y\"", ":root :where(.ca, \"x,y\"a){x}"});
        process.add(new String[] {"a{x}", ".c\r,\r.d", ":root :where(.c\ra, \r.da){x}"});
        process.add(new String[] {"a{x}", ".c\\,.d", ":root :where(.c\\,.da){x}"});
        process.add(new String[] {" a{x}", ".c\r,\r.d", ":root :where(.c\r a, \r.d a){x}"});
        process.add(new String[] {" a{x}", ".c,\"x,y\"", ":root :where(.c a, \"x,y\" a){x}"});
        process.add(new String[] {" a{x}", ".c,,", ":root :where(.c a, a){x}"});
        process.add(new String[] {" a{x}", ".c, ,", ":root :where(.c a, a){x}"});
        process.add(new String[] {"a{x}", ".c, ,", ":root :where(.ca, a, a){x}"});
        process.add(new String[] {"a{x}", ",", ":root :where(a, a){x}"});
        process.add(new String[] {" a{x}", ",", ":root :where(a){x}"});
        process.add(new String[] {"x", ",", ":root :where(,){x}"});
        process.add(new String[] {"a{x}", "0,0", ":root :where(0a, 0a){x}"});
        process.add(new String[] {" a{x}", "0,.c", ":root :where(a, .c a){x}"});
        process.add(new String[] {" a{x}", ".c,0", ":root :where(.c a, a){x}"});
        process.add(new String[] {"a{x}", "(.c", ":root :where((.ca){x}"});
        process.add(new String[] {" a{x}", "(.c,.d", ":root :where((.c,.d a){x}"});
        process.add(new String[] {" a{x}", ".c\u000b,.d", ":root :where(.c\u000b a, .d a){x}"});
        process.add(new String[] {" a,b{x}", ".c\t,\n.d", ":root :where(.c a, .c b, .d a, .d b){x}"});
        for (String[] c : process) {
            assertThat(CustomCssProcessor.process(c[0], c[1]))
                    .as("%s | %s", c[0], c[1])
                    .isEqualTo(c[2]);
        }
    }

    @Test
    void scopeSelectorSplitsBothLists() {
        // php: WP_Theme_JSON::scope_selector(scope, selector)
        List<String[]> scopes = new ArrayList<>();
        scopes.add(new String[] {".c,", " a", ".c a"});
        scopes.add(new String[] {",.c", " a", "a, .c a"});
        scopes.add(new String[] {".c,,.d", " a", ".c a, a, .d a"});
        scopes.add(new String[] {".c", " a,,b", ".c a, .c, .c b"});
        scopes.add(new String[] {".c", " ", ".c"});
        scopes.add(new String[] {".c", "", ""});
        scopes.add(new String[] {"", "", ""});
        scopes.add(new String[] {"", " a", " a"});
        scopes.add(new String[] {".c", " a, a", ".c a, .c a"});
        scopes.add(new String[] {".c, .c", " a", ".c a, .c a"});
        scopes.add(new String[] {" , ", " a", "a, a"});
        scopes.add(new String[] {".c", "a,", ".c a"});
        scopes.add(new String[] {".c", ",a", ".c, .c a"});
        scopes.add(new String[] {".c,.d", " a,", ".c a, .d a"});
        scopes.add(new String[] {".c", ",", ".c"});
        scopes.add(new String[] {".c", " , ", ".c, .c"});
        scopes.add(new String[] {",", ",", ""});
        scopes.add(new String[] {".c", " a , a ", ".c a, .c a"});
        scopes.add(new String[] {".c", "a,,", ".c a, .c"});
        scopes.add(new String[] {".c", "a, ,", ".c a, .c"});
        scopes.add(new String[] {".c", "a,, ", ".c a, .c, .c"});
        scopes.add(new String[] {".c", ",", ".c"});
        scopes.add(new String[] {".c", ",,", ".c, .c"});
        scopes.add(new String[] {".c", ", ", ".c, .c"});
        scopes.add(new String[] {".c", "a,b,", ".c a, .c b"});
        scopes.add(new String[] {".c", "a,b, ", ".c a, .c b, .c"});
        scopes.add(new String[] {".c", "0", "0"});
        scopes.add(new String[] {".c", " 0", ".c"});
        scopes.add(new String[] {".c", "a,0", ".c a, .c"});
        scopes.add(new String[] {".c", "0,a", ".c, .c a"});
        scopes.add(new String[] {".c", " a,", ".c a"});
        scopes.add(new String[] {".c", " a,,", ".c a, .c"});
        scopes.add(new String[] {".c", "a\t,b", ".c a, .c b"});
        scopes.add(new String[] {".c", "a\u000b,b", ".c a\u000b, .c b"});
        scopes.add(new String[] {".c", "\u0000a", ".c \u0000a"});
        scopes.add(new String[] {".c", " a\u0000", ".c a\u0000"});
        scopes.add(new String[] {".c", "a,\u000b", ".c a, .c \u000b"});
        scopes.add(new String[] {".c", ", a", ".c, .c a"});
        scopes.add(new String[] {".c", ",,a", ".c, .c, .c a"});
        scopes.add(new String[] {".c", " :is(a,b)", ".c :is(a,b)"});
        scopes.add(new String[] {".c", " :is(a,(b,c)),d", ".c :is(a,(b,c)), .c d"});
        scopes.add(new String[] {".c", " a[x=\",\"]", ".c a[x=\",\"]"});
        scopes.add(new String[] {".c", " a)(,b", ".c a)(, .c b"});
        scopes.add(new String[] {".c", " a\\,b", ".c a\\,b"});
        scopes.add(new String[] {
            ".c", "\ta,\nb,\rc,a\r,a\n,\u000ba,\fa,a\f", ".c a, .c b, .c \rc, .c a\r, .c a, .c \u000ba, .c \fa, .c a\f"
        });
        scopes.add(new String[] {".c", "a ,  b  ", ".c a, .c b"});
        scopes.add(new String[] {".c", "  ,a", ".c, .c a"});
        scopes.add(new String[] {".c", " (a,b", ".c (a,b"});
        scopes.add(new String[] {".c", " a),b", ".c a),b"});
        scopes.add(new String[] {".c", " a((,))b,c", ".c a((,))b, .c c"});
        scopes.add(new String[] {".c", " [a,b]", ".c [a, .c b]"});
        scopes.add(new String[] {".c", " \"a,b\"", ".c \"a,b\""});
        scopes.add(new String[] {".c", " 'a,b'", ".c 'a,b'"});
        scopes.add(new String[] {".c", " \\\"a,b", ".c \\\"a, .c b"});
        scopes.add(new String[] {".c", " \"a\\\",b\",c", ".c \"a\\\",b\", .c c"});
        scopes.add(new String[] {".c", " 'a\"b',c", ".c 'a\"b', .c c"});
        scopes.add(new String[] {".c", " \"a'b\",c", ".c \"a'b\", .c c"});
        scopes.add(new String[] {".c", " (a\"),b\"),c", ".c (a\"),b\"), .c c"});
        scopes.add(new String[] {".c", " (a,b))),c,(d", ".c (a,b))),c,(d"});
        scopes.add(new String[] {".c", " a\\(,b", ".c a\\(, .c b"});
        scopes.add(new String[] {".c", " a\\", ".c a\\"});
        scopes.add(new String[] {".c", "\"a,b", ".c \"a,b"});
        for (String[] c : scopes) {
            assertThat(SupportsAccess.scopeSelector(c[0], c[1]))
                    .as("%s | %s", c[0], c[1])
                    .isEqualTo(c[2]);
        }
    }

    @Test
    void theClassTokenIsCopiedFromAnyClassString() {
        // php: as the elements token, then has-custom-css first; an unregistered block gets it too
        assertThat(SupportsPipelines.page(
                                THEME,
                                "<!-- wp:paragraph {\"className\":\"a\\twp-custom-css-1 wp-custom-css-2\"} --><p>a</p><!-- /wp:paragraph -->")
                        .html())
                .isEqualTo("<p class=\"has-custom-css wp-custom-css-1 wp-block-paragraph\">a</p>");
        assertThat(SupportsPipelines.page(
                                THEME,
                                "<!-- wp:paragraph {\"className\":\"a\\u000bwp-custom-css-1\"} --><p>a</p><!-- /wp:paragraph -->")
                        .html())
                .isEqualTo("<p class=\"wp-block-paragraph\">a</p>");
        assertThat(SupportsPipelines.page(
                                THEME,
                                "<!-- wp:qw/nope {\"className\":\"x wp-custom-css-abc\"} --><div class=\"has-custom-css\">a</div><!-- /wp:qw/nope -->")
                        .html())
                .isEqualTo("<div class=\"has-custom-css wp-custom-css-abc\">a</div>");
    }
}
