package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.AssetCollector;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.lib.wpstyleengine.CssRuleEntry;
import org.quarkword.lib.wpstyleengine.StyleEngine;
import org.quarkword.lib.wpstyleengine.StyleStores;
import org.quarkword.lib.wpstyleengine.StylesheetOptions;

/**
 * Printing the stored block-support styles and the asset collector's
 * inline styles. Values not in the behaviour document were recorded with php on WordPress 7.1.3.
 */
class StoredStylesTest {

    private static final String CORE_OPEN = "<style id=\"core-block-supports-inline-css\">\n";
    private static final String CORE_CLOSE = "\n/*# sourceURL=core-block-supports-inline-css */\n</style>\n";

    /** Stores {@code rules} into the store {@code context} of {@code scope}, as a block support does. */
    static void store(RequestRenderScope scope, String context, List<CssRuleEntry> rules) {
        StyleEngine.stylesheetFromCssRules(
                rules, StylesheetOptions.defaults().withContext(scope.styleStores(), context));
    }

    private static CssRuleEntry rule(String selector, String property, String value) {
        return CssRuleEntry.of(selector, Map.of(property, value));
    }

    private static void g93Rules(RequestRenderScope scope) {
        store(scope, "block-supports", List.of(rule(".b", "color", "red"), rule(".a", "color", "red")));
        store(scope, "block-supports", List.of(rule(".b", "margin", "0")));
    }

    /** The rules merge by selector in first-added order and print as one inline-only style. */
    @Test
    void coreBlockSupportsMarkup() {
        RequestRenderScope scope = new RequestRenderScope();
        g93Rules(scope);
        assertThat(scope.assets().printStoredStyles())
                .isEqualTo(CORE_OPEN + ".b{color:red;margin:0;}.a{color:red;}" + CORE_CLOSE);
        // printing again gives the same text; nothing accumulates
        assertThat(scope.assets().printStoredStyles())
                .isEqualTo(CORE_OPEN + ".b{color:red;margin:0;}.a{color:red;}" + CORE_CLOSE);
        assertThat(scope.assets().styles()).isEmpty();
    }

    /** SCRIPT_DEBUG prettifies and puts the banner first; an unknown context gives nothing. */
    @Test
    void scriptDebugPrettifiesWithTheBanner() {
        RequestRenderScope scope = new RequestRenderScope(true);
        g93Rules(scope);
        assertThat(scope.assets().printStoredStyles())
                .isEqualTo(CORE_OPEN + "/**\n * Core styles: block-supports\n */\n"
                        + ".b {\n\tcolor: red;\n\tmargin: 0;\n}\n.a {\n\tcolor: red;\n}\n" + CORE_CLOSE);
        StyleStores stores = scope.styleStores();
        assertThat(StyleEngine.stylesheetFromContext(
                        stores, "nope", StylesheetOptions.defaults().withPrettify(true)))
                .isEmpty();
        // the unknown store now exists, empty, and prints nothing
        assertThat(stores.names()).containsExactly("block-supports", "nope");
        assertThat(scope.assets().printStoredStyles()).doesNotContain("nope");
    }

    /** Bare tags at one priority in insertion order, the closing tag escaped. */
    @Test
    void supportStylesPrintBareTags() {
        RequestRenderScope scope = new RequestRenderScope();
        AssetCollector assets = scope.assets();
        assets.addSupportStyle(".x{color:red}", 3);
        assets.addSupportStyle("a</style><b>", 3);
        assertThat(assets.printSupportStyles())
                .isEqualTo("<style>.x{color:red}</style>\n<style>a\\3c\\2fstyle><b></style>\n");
        assertThat(assets.printStoredStyles()).isEmpty();
    }

    /** php: priorities order the tags, insertion order within one; an empty css still prints a tag. */
    @Test
    void supportStylesSortByPriority() {
        CollectedAssets assets = new CollectedAssets(new StyleStores(), false);
        assets.addSupportStyle(".p10a{}", 10);
        assets.addSupportStyle(".p3{}", 3);
        assets.addSupportStyle(".p10b{}", 10);
        assets.addSupportStyle("a</style><b>", 3);
        assets.addSupportStyle("", 1);
        assets.addSupportStyle(".n{}", -5);
        assets.addSupportStyle("multi\nline</STYLE>", 0);
        assertThat(assets.printSupportStyles())
                .isEqualTo("<style>.n{}</style>\n<style>multi\nline\\3c\\2fSTYLE></style>\n<style></style>\n"
                        + "<style>.p3{}</style>\n<style>a\\3c\\2fstyle><b></style>\n"
                        + "<style>.p10a{}</style>\n<style>.p10b{}</style>\n");
    }

    /** Another store prints as {@code wp-style-engine-{store}} after the core handle, even when created first. */
    @Test
    void otherStoresFollowTheCoreHandleInCreationOrder() {
        BlockOutputFilter myStore = (content, parsed, block, scope) -> {
            StyleEngine.stylesheetFromCssRules(
                    List.of(rule(".my-x", "color", "blue")),
                    StylesheetOptions.defaults().withContext(scope.styleStores(), "my-store"));
            return content;
        };
        Pipeline pipeline = new Pipeline(TestBlocks.types(), TestBlocks.filters(List.of(), List.of(myStore)));
        RequestRenderScope scope = new RequestRenderScope();
        ScopeAccess.runIn(
                scope,
                () -> pipeline.doBlocks(
                        "<!-- wp:paragraph --><p>a</p><!-- /wp:paragraph -->", TestBlocks.Context.NONE));
        assertThat(scope.styleStores().names()).containsExactly("my-store");
        store(scope, "block-supports", List.of(rule(".wp-elements-1 a", "color", "#f00")));
        store(scope, "zz", List.of(rule(".z", "color", "green")));
        assertThat(scope.styleStores().names()).containsExactly("my-store", "block-supports", "zz");
        assertThat(scope.assets().printStoredStyles())
                .isEqualTo(CORE_OPEN + ".wp-elements-1 a{color:#f00;}" + CORE_CLOSE
                        + "<style id=\"wp-style-engine-my-store-inline-css\">\n.my-x{color:blue;}\n"
                        + "/*# sourceURL=wp-style-engine-my-store-inline-css */\n</style>\n"
                        + "<style id=\"wp-style-engine-zz-inline-css\">\n.z{color:green;}\n"
                        + "/*# sourceURL=wp-style-engine-zz-inline-css */\n</style>\n");
    }

    /** The tags with their priorities in the order they were added, each as the bare tag prints. */
    @Test
    void supportStyleTagsKeepTheirPriorityInInsertionOrder() {
        CollectedAssets assets = new CollectedAssets(new StyleStores(), false);
        assets.addSupportStyle(".p10a{}", 10);
        assets.addSupportStyle(".p1{}", 1);
        assets.addSupportStyle("a</style><b>", 10);
        assertThat(assets.supportStyleTags())
                .containsExactly(
                        new AssetCollector.Timed(10, "<style>.p10a{}</style>\n"),
                        new AssetCollector.Timed(1, "<style>.p1{}</style>\n"),
                        new AssetCollector.Timed(10, "<style>a\\3c\\2fstyle><b></style>\n"));
        assertThat(new CollectedAssets(new StyleStores(), false).supportStyleTags())
                .isEmpty();
    }

    /** The stored CSS by handle in store order, the core store first, as the printed elements hold it. */
    @Test
    void storedStyleCssByHandle() {
        RequestRenderScope scope = new RequestRenderScope();
        store(scope, "zz", List.of(rule(".z", "color", "green")));
        g93Rules(scope);
        store(scope, "empty", List.of());
        assertThat(scope.assets().storedStyleCss())
                .containsExactly(
                        Map.entry("core-block-supports", ".b{color:red;margin:0;}.a{color:red;}"),
                        Map.entry("wp-style-engine-zz", ".z{color:green;}"));
        assertThat(new RequestRenderScope().assets().storedStyleCss()).isEmpty();
        // the banner of a prettified page is part of the core handle's CSS
        RequestRenderScope debug = new RequestRenderScope(true);
        assertThat(debug.assets().storedStyleCss())
                .containsExactly(Map.entry("core-block-supports", "/**\n * Core styles: block-supports\n */\n"));
    }

    @Test
    void emptyStoresPrintNothing() {
        RequestRenderScope scope = new RequestRenderScope();
        assertThat(scope.assets().printStoredStyles()).isEmpty();
        assertThat(scope.assets().printSupportStyles()).isEmpty();
        scope.styleStores().store("block-supports");
        scope.styleStores().store("my-store");
        assertThat(scope.assets().printStoredStyles()).isEmpty();
        // an entry without a selector stores nothing
        store(scope, "block-supports", List.of(rule("", "color", "red")));
        assertThat(scope.assets().printStoredStyles()).isEmpty();
    }

    /** php: with prettify, WordPress registers the core handle for the banner alone and prints it. */
    @Test
    void emptyStoreWithScriptDebugPrintsTheBannerAlone() {
        RequestRenderScope scope = new RequestRenderScope(true);
        assertThat(scope.assets().printStoredStyles())
                .isEqualTo(CORE_OPEN + "/**\n * Core styles: block-supports\n */\n" + CORE_CLOSE);
        scope.styleStores().store("my-store");
        assertThat(scope.assets().printStoredStyles())
                .isEqualTo(CORE_OPEN + "/**\n * Core styles: block-supports\n */\n" + CORE_CLOSE);
    }

    /** php: an enqueued inline-only handle prints in enqueue order, before the stores enqueued last. */
    @Test
    void inlineOnlyHandlesPrintInEnqueueOrder() {
        RequestRenderScope scope = new RequestRenderScope();
        AssetCollector assets = scope.assets();
        assets.addInlineStyle("qw-b", ".b{}");
        assets.addInlineStyle("qw-a", ".a{color:red}");
        assets.addInlineStyle("qw-a", ".a2{}");
        assets.addInlineStyle("qw-never", ".n{}");
        assets.enqueueStyle("wp-block-paragraph");
        assets.enqueueStyle("qw-a");
        assets.enqueueStyle("qw-b");
        assets.enqueueStyle("qw-a");
        store(scope, "block-supports", List.of(rule(".s", "color", "red")));
        assertThat(assets.styles()).containsExactly("wp-block-paragraph", "qw-a", "qw-b");
        assertThat(assets.printStoredStyles())
                .isEqualTo(
                        "<style id=\"qw-a-inline-css\">\n.a{color:red}\n.a2{}\n/*# sourceURL=qw-a-inline-css */\n</style>\n"
                                + "<style id=\"qw-b-inline-css\">\n.b{}\n/*# sourceURL=qw-b-inline-css */\n</style>\n"
                                + CORE_OPEN + ".s{color:red;}" + CORE_CLOSE);
    }

    /** php: wp_add_inline_style refuses PHP-empty data ("" and "0"); the store css follows earlier inline css. */
    @Test
    void inlineStyleEdgeCases() {
        RequestRenderScope scope = new RequestRenderScope();
        AssetCollector assets = scope.assets();
        assets.addInlineStyle("z0", "");
        assets.addInlineStyle("z0", "0");
        assets.enqueueStyle("z0");
        assertThat(assets.printStoredStyles()).isEmpty();
        assets.addInlineStyle("z0", " ");
        assertThat(assets.printStoredStyles())
                .isEqualTo("<style id=\"z0-inline-css\">\n \n/*# sourceURL=z0-inline-css */\n</style>\n");
        // the escape sees the joined text, so a closer split over two entries is not escaped
        assets.addInlineStyle("z2", "a</");
        assets.addInlineStyle("z2", "style>b");
        assets.enqueueStyle("z2");
        assertThat(assets.printStoredStyles())
                .endsWith("<style id=\"z2-inline-css\">\na</\nstyle>b\n/*# sourceURL=z2-inline-css */\n</style>\n");
        // inline css added to the core handle comes before the store's css, as WordPress appends the store; the
        // core handle, not enqueued by a block, prints after the enqueued handles
        assets.addInlineStyle("core-block-supports", ".mine{}");
        store(scope, "block-supports", List.of(rule(".s", "color", "red")));
        assertThat(assets.printStoredStyles()).endsWith(CORE_OPEN + ".mine{}\n.s{color:red;}" + CORE_CLOSE);
        assertThat(assets.printStoredStyles()).startsWith("<style id=\"z0-inline-css\">");
        assertThatThrownBy(() -> assets.addInlineStyle(null, "x")).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> assets.addInlineStyle("h", null)).isInstanceOf(NullPointerException.class);
    }

    /** php: a block that enqueued core-block-supports itself keeps its place in the queue; the stores follow the queue. */
    @Test
    void anEnqueuedStoreHandleKeepsItsPlace() {
        RequestRenderScope scope = new RequestRenderScope();
        AssetCollector assets = scope.assets();
        assets.addInlineStyle("qw-a", ".a{}");
        assets.enqueueStyle("qw-a");
        assets.enqueueStyle("core-block-supports");
        assets.addInlineStyle("qw-b", ".b{}");
        assets.enqueueStyle("qw-b");
        store(scope, "my-store", List.of(rule(".m", "color", "blue")));
        store(scope, "block-supports", List.of(rule(".s", "color", "red")));
        assertThat(assets.printStoredStyles())
                .isEqualTo("<style id=\"qw-a-inline-css\">\n.a{}\n/*# sourceURL=qw-a-inline-css */\n</style>\n"
                        + CORE_OPEN + ".s{color:red;}" + CORE_CLOSE
                        + "<style id=\"qw-b-inline-css\">\n.b{}\n/*# sourceURL=qw-b-inline-css */\n</style>\n"
                        + "<style id=\"wp-style-engine-my-store-inline-css\">\n.m{color:blue;}\n"
                        + "/*# sourceURL=wp-style-engine-my-store-inline-css */\n</style>\n");
        // an enqueued core handle without store css prints nothing of its own
        RequestRenderScope empty = new RequestRenderScope();
        empty.assets().enqueueStyle("core-block-supports");
        assertThat(empty.assets().printStoredStyles()).isEmpty();
    }

    /** php: wp_add_inline_style cuts a wrapping style tag out of data that holds {@code </style>} and trims it. */
    @Test
    void inlineStyleDropsAWrappingStyleTag() {
        assertThat(StoredStyles.inlineData(" x ")).contains(" x ");
        assertThat(StoredStyles.inlineData(" x</style> ")).contains("x</style>");
        assertThat(StoredStyles.inlineData(" x</style ")).contains(" x</style ");
        assertThat(StoredStyles.inlineData(" x</STYLE> ")).contains("x</STYLE>");
        assertThat(StoredStyles.inlineData("a<style>b</style>c")).contains("abc");
        assertThat(StoredStyles.inlineData("a<STYLE x>b</style>c<style>d</STYLE>e"))
                .contains("ab</style>c<style>de");
        assertThat(StoredStyles.inlineData("a</style>b<style>c")).contains("a</style>b<style>c");
        assertThat(StoredStyles.inlineData("\t<style\n>x</style>\n")).contains("x");
        assertThat(StoredStyles.inlineData("<style</style>")).contains("<style</style>");
        assertThat(StoredStyles.inlineData("<style>a</style")).contains("<style>a</style");
        assertThat(StoredStyles.inlineData("<style></style>")).isEmpty();
        assertThat(StoredStyles.inlineData("<style>0</style>")).isEmpty();
        assertThat(StoredStyles.inlineData("<style> 0 </style>")).isEmpty();
        assertThat(StoredStyles.inlineData(" <style>\n</style> ")).isEmpty();
        assertThat(StoredStyles.inlineData(" 0 ")).contains(" 0 ");
        assertThat(StoredStyles.inlineData("0")).isEmpty();
        assertThat(StoredStyles.inlineData("")).isEmpty();
        assertThat(StoredStyles.inlineData("\u0000x</style>\u000b")).contains("x</style>");
        assertThat(StoredStyles.inlineData("\u00a0x</style>\u00a0")).contains("\u00a0x</style>\u00a0");
        assertThat(StoredStyles.inlineData("a<style>b</style>c<style x")).contains("abc<style x");
        assertThat(StoredStyles.inlineData("<style x>y</STYLE >")).contains("<style x>y</STYLE >");
        assertThat(StoredStyles.inlineData("<style>a</style>b</style>")).contains("a</style>b");
        assertThat(StoredStyles.inlineData("a</style><style>b</style>")).contains("a</style>b");
        assertThat(StoredStyles.inlineData("<styles>a</style>")).contains("a");
        assertThat(StoredStyles.inlineData("x<stylez>y</style>")).contains("xy");
        assertThat(StoredStyles.inlineData("x<style\u00a0>y</style>")).contains("xy");
        assertThat(StoredStyles.inlineData("<style/>a</style>")).contains("a");
        assertThat(StoredStyles.inlineData("x<style >y</style>z")).contains("xyz");
        assertThat(StoredStyles.inlineData("<style>a</style >b</style>")).contains("a</style >b");
        assertThat(StoredStyles.inlineData(" <style>a</style> b </style> ")).contains("a</style> b");
        assertThat(StoredStyles.inlineData("\r\n x </style>\t")).contains("x </style>");
        assertThat(StoredStyles.inlineData("a<b>c</style>")).contains("a<b>c</style>");
        assertThat(StoredStyles.inlineData("<style>a<style>b</style>c</style>")).contains("a<style>b</style>c");
        // through the collector, and through the store's css
        RequestRenderScope scope = new RequestRenderScope();
        AssetCollector assets = scope.assets();
        assets.addInlineStyle("h", " <style>.h{}</style> ");
        assets.addInlineStyle("h", "<style></style>");
        assets.enqueueStyle("h");
        assertThat(assets.printStoredStyles())
                .isEqualTo("<style id=\"h-inline-css\">\n.h{}\n/*# sourceURL=h-inline-css */\n</style>\n");
    }

    /** php: the id is attribute-escaped, the sourceURL is rawurlencoded. */
    @Test
    void handleTextIsEscapedTwice() {
        assertThat(StoredStyles.inlineStyleTag("a b/\u00E9.~_-", List.of(".z{}")))
                .isEqualTo(
                        "<style id=\"a b/\u00E9.~_--inline-css\">\n.z{}\n/*# sourceURL=a%20b%2F%C3%A9.~_--inline-css */\n</style>\n");
        assertThat(StoredStyles.inlineStyleTag("q'\"<>&", List.of(".z{}")))
                .isEqualTo(
                        "<style id=\"q&apos;&quot;&lt;&gt;&amp;-inline-css\">\n.z{}\n/*# sourceURL=q%27%22%3C%3E%26-inline-css */\n</style>\n");
        assertThat(StoredStyles.inlineStyleTag("e=+~*()!$,;:@[]", List.of(".z{}")))
                .isEqualTo(
                        "<style id=\"e=+~*()!$,;:@[]-inline-css\">\n.z{}\n/*# sourceURL=e%3D%2B~%2A%28%29%21%24%2C%3B%3A%40%5B%5D-inline-css */\n</style>\n");
        assertThat(StoredStyles.inlineStyleTag("\uD83D\uDE00", List.of(".z{}")))
                .isEqualTo(
                        "<style id=\"\uD83D\uDE00-inline-css\">\n.z{}\n/*# sourceURL=%F0%9F%98%80-inline-css */\n</style>\n");
        assertThat(StoredStyles.inlineStyleTag("tab\there\nx\u00A0", List.of(".z{}")))
                .isEqualTo(
                        "<style id=\"tab\there\nx\u00A0-inline-css\">\n.z{}\n/*# sourceURL=tab%09here%0Ax%C2%A0-inline-css */\n</style>\n");
        assertThat(StoredStyles.inlineStyleTag("", List.of(".z{}")))
                .isEqualTo("<style id=\"-inline-css\">\n.z{}\n/*# sourceURL=-inline-css */\n</style>\n");
        assertThat(StoredStyles.inlineStyleTag("h", List.of())).isEmpty();
    }

    /** php: only an ASCII case-insensitive {@code </style} is escaped, and its own letters are kept. */
    @Test
    void styleTextEscapesTheCloser() {
        assertThat(StyleText.escape("</STYLE")).isEqualTo("\\3c\\2fSTYLE");
        assertThat(StyleText.escape("a</style >b")).isEqualTo("a\\3c\\2fstyle >b");
        assertThat(StyleText.escape("</ style")).isEqualTo("</ style");
        assertThat(StyleText.escape("<\\/style")).isEqualTo("<\\/style");
        assertThat(StyleText.escape("</styles")).isEqualTo("\\3c\\2fstyles");
        assertThat(StyleText.escape("x</stylE>y")).isEqualTo("x\\3c\\2fstylE>y");
        assertThat(StyleText.escape("</style</style")).isEqualTo("\\3c\\2fstyle\\3c\\2fstyle");
        assertThat(StyleText.escape("<style>")).isEqualTo("<style>");
        assertThat(StyleText.escape("</")).isEqualTo("</");
        assertThat(StyleText.escape("a</styl")).isEqualTo("a</styl");
        assertThat(StyleText.escape("")).isEmpty();
        // Kelvin sign and other non-ASCII folds are not letters of the closer
        assertThat(StyleText.escape("</\u212Atyle")).isEqualTo("</\u212Atyle");
        String plain = ".a{color:red}";
        assertThat(StyleText.escape(plain)).isSameAs(plain);
    }

    /** php: wp_enqueue_* splits {@code handle?args} and queues the handle; a second enqueue keeps the first place. */
    @Test
    void enqueueSplitsTheQueryArgs() {
        CollectedAssets assets = new CollectedAssets(new StyleStores(), false);
        assets.enqueueStyle("q1");
        assets.enqueueStyle("q2?v=2");
        assets.enqueueStyle("q1?v=3");
        assets.enqueueStyle("q3?a=1?b=2");
        assets.enqueueScript("s1?v=3");
        assets.enqueueScriptModule("m1?x");
        assertThat(assets.styles()).containsExactly("q1", "q2", "q3");
        assertThat(assets.scripts()).containsExactly("s1");
        assertThat(assets.scriptModules()).containsExactly("m1?x");
    }

    @Test
    void footerItemsKeepTheirPrioritiesAndTheOrderTheyWereAddedIn() {
        CollectedAssets assets = new CollectedAssets(new StyleStores(), false);
        assets.addFooterMarkup("<div id=\"overlay\"></div>");
        assets.addSupportStyle(".a{}", 10);
        assets.addFooterMarkup("<script id=\"templates\"></script>", 0);
        assets.addSupportStyle(".b{}", 1);
        // printed by priority, the order they were added in within one
        assertThat(assets.footerMarkup())
                .containsExactly("<script id=\"templates\"></script>", "<div id=\"overlay\"></div>");
        assertThat(assets.footerItems())
                .containsExactly(
                        new AssetCollector.Timed(10, "<div id=\"overlay\"></div>"),
                        new AssetCollector.Timed(0, "<script id=\"templates\"></script>"));
        assertThat(assets.footerItems(true))
                .containsExactly(
                        new AssetCollector.Timed(10, "<div id=\"overlay\"></div>"),
                        new AssetCollector.Timed(10, "<style>.a{}</style>\n"),
                        new AssetCollector.Timed(0, "<script id=\"templates\"></script>"),
                        new AssetCollector.Timed(1, "<style>.b{}</style>\n"));
    }

    @Test
    void footerMarkupIsKeptInOrder() {
        CollectedAssets assets = new CollectedAssets(new StyleStores(), false);
        assertThat(assets.footerMarkup()).isEmpty();
        assets.addFooterMarkup("<svg id=\"a\"></svg>");
        assets.addFooterMarkup("<svg id=\"b\"></svg>");
        assertThat(assets.footerMarkup()).containsExactly("<svg id=\"a\"></svg>", "<svg id=\"b\"></svg>");
        // a rollback touches the queues only
        AssetCollector.Snapshot snapshot = assets.snapshot();
        assets.enqueueStyle("x");
        assets.addFooterMarkup("<svg id=\"c\"></svg>");
        assets.addSupportStyle(".c{}", 10);
        assets.addInlineStyle("x", ".x{}");
        assets.rollbackTo(snapshot);
        assertThat(assets.styles()).isEmpty();
        assertThat(assets.footerMarkup()).hasSize(3);
        assertThat(assets.printSupportStyles()).isEqualTo("<style>.c{}</style>\n");
        assets.enqueueStyle("x");
        assertThat(assets.printStoredStyles()).contains("<style id=\"x-inline-css\">\n.x{}\n");
    }
}
