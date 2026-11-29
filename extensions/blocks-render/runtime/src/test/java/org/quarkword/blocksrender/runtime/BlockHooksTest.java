package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;

/**
 * The block-hooks pass (RP14–RP17) with the render-pipeline reader's answers (RP-G62–RP-G75, {@code g-hooks.out},
 * theme {@code qwblock}) and php probes on the WordPress boot (theme {@code qwclassic}): re-serialisation with nothing hooked, the hooked test types {@code test/hooked} and
 * {@code test/single}, the post wrapper, the ignored lists, and the single-instance rule.
 */
class BlockHooksTest {

    static final String QWBLOCK = "qwblock";
    static final String QWCLASSIC = "qwclassic";

    static final Optional<RenderPost> POST = Optional.of(TestBlocks.post(5, "post"));
    static final Optional<RenderPost> NONE = Optional.empty();

    static final String PARAGRAPH_A = "<!-- wp:paragraph --><p>a</p><!-- /wp:paragraph -->";
    static final String PARAGRAPH_B = "<!-- wp:paragraph --><p>b</p><!-- /wp:paragraph -->";
    static final String HEADING_A = "<!-- wp:heading --><h2>a</h2><!-- /wp:heading -->";
    static final String HEADING_B = "<!-- wp:heading --><h2>b</h2><!-- /wp:heading -->";

    static String apply(List<String> types, String content, Optional<RenderPost> post, String theme) {
        return TestBlocks.blockHooks(types).apply(content, post, theme);
    }

    static String plain(String content) {
        return apply(List.of(), content, POST, QWBLOCK);
    }

    static Optional<RenderPost> withMeta(long id, String type, String ignoredJson) {
        return Optional.of(TestBlocks.post(
                id, type, Map.of(BlockHooks.IGNORED_HOOKED_BLOCKS_META, List.of(TextNode.valueOf(ignoredJson)))));
    }

    // --- D. no hooked blocks registered (RP15a) -----------------------------------------------------------------

    @Test
    void rpG62CanonicalContentIsUnchanged() {
        String in = "<!-- wp:paragraph -->\n<p>x</p>\n<!-- /wp:paragraph -->";
        assertThat(plain(in)).isEqualTo(in);
    }

    @Test
    void rpG63CorePrefixIsStrippedAndAttributesReEncoded() {
        assertThat(
                        plain(
                                "<!-- wp:core/paragraph {\"className\":\"a<b>&c\",\"x\":\"--\"} --><p>x</p><!-- /wp:core/paragraph -->"))
                .isEqualTo(
                        "<!-- wp:paragraph {\"className\":\"a\\u003cb\\u003e\\u0026c\",\"x\":\"\\u002d\\u002d\"} --><p>x</p><!-- /wp:paragraph -->");
    }

    @Test
    void rpG64OddDelimiterWhitespaceLeavesTheFreeformWrapper() {
        String in = "<!--   wp:paragraph   {}   --><p>x</p><!--   /wp:paragraph   -->";
        assertThat(plain(in))
                .isEqualTo(
                        "<!-- wp:freeform --><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --><!-- /wp:freeform -->");
        // without a post there is no freeform wrapper: the content is re-serialised as it is (php)
        assertThat(apply(List.of(), in, NONE, QWCLASSIC))
                .isEqualTo("<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->");
    }

    @Test
    void rpG65EmptyBlockBecomesVoid() {
        assertThat(plain("<!-- wp:test/dyn --><!-- /wp:test/dyn -->")).isEqualTo("<!-- wp:test/dyn /-->");
    }

    @Test
    void rpG66ZeroContentBecomesVoid() {
        assertThat(plain("<!-- wp:paragraph -->0<!-- /wp:paragraph -->")).isEqualTo("<!-- wp:paragraph /-->");
    }

    @Test
    void rpG67ClassicPostIsVerbatim() {
        String in = "<p>classic</p>\n\n<!-- not a block -->text";
        assertThat(plain(in)).isEqualTo(in);
    }

    @Test
    void classicPostIsVerbatim() {
        // RP-G67 and RP-G75: classic content with and without hooked types, with and without a post
        assertThat(apply(List.of("hooked", "single"), "<p>classic</p>", POST, QWBLOCK))
                .isEqualTo("<p>classic</p>");
        assertThat(apply(List.of("hooked", "single"), "<p>classic</p>", NONE, QWCLASSIC))
                .isEqualTo("<p>classic</p>");
        assertThat(plain("")).isEqualTo("");
        assertThat(plain("0")).isEqualTo("0");
        assertThat(apply(List.of(), "0", NONE, QWCLASSIC)).isEqualTo("0");
        assertThat(plain("text <!-- wp: --> more")).isEqualTo("text <!-- wp: --> more");
        // a literal freeform block is a block, not classic content
        assertThat(plain("<!-- wp:freeform --><p>x</p><!-- /wp:freeform -->"))
                .isEqualTo("<!-- wp:freeform --><p>x</p><!-- /wp:freeform -->");
    }

    @Test
    void rpG68TemplatePartGainsTheTheme() {
        assertThat(plain("<!-- wp:template-part {\"slug\":\"header\"} /-->"))
                .isEqualTo("<!-- wp:template-part {\"slug\":\"header\",\"theme\":\"qwblock\"} /-->");
    }

    @Test
    void templatePartThemeRules() {
        // php: an existing theme (false and 0 included) stays; null counts as missing; nested, prefixed,
        // attribute-less and invalid-attribute parts all gain it; the no-post path injects it too
        assertThat(apply(List.of(), "<!-- wp:template-part {\"slug\":\"h\",\"theme\":\"other\"} /-->", POST, QWCLASSIC))
                .isEqualTo("<!-- wp:template-part {\"slug\":\"h\",\"theme\":\"other\"} /-->");
        assertThat(apply(List.of(), "<!-- wp:template-part {\"slug\":\"h\",\"theme\":false} /-->", POST, QWCLASSIC))
                .isEqualTo("<!-- wp:template-part {\"slug\":\"h\",\"theme\":false} /-->");
        assertThat(apply(List.of(), "<!-- wp:template-part {\"slug\":\"h\",\"theme\":0} /-->", POST, QWCLASSIC))
                .isEqualTo("<!-- wp:template-part {\"slug\":\"h\",\"theme\":0} /-->");
        assertThat(apply(List.of(), "<!-- wp:template-part {\"slug\":\"h\",\"theme\":null} /-->", POST, QWCLASSIC))
                .isEqualTo("<!-- wp:template-part {\"slug\":\"h\",\"theme\":\"qwclassic\"} /-->");
        assertThat(apply(
                        List.of(),
                        "<!-- wp:group --><div><!-- wp:template-part {\"slug\":\"h\"} /--></div><!-- /wp:group -->",
                        POST,
                        QWCLASSIC))
                .isEqualTo(
                        "<!-- wp:group --><div><!-- wp:template-part {\"slug\":\"h\",\"theme\":\"qwclassic\"} /--></div><!-- /wp:group -->");
        assertThat(apply(List.of(), "<!-- wp:core/template-part {\"slug\":\"h\"} /-->", POST, QWCLASSIC))
                .isEqualTo("<!-- wp:template-part {\"slug\":\"h\",\"theme\":\"qwclassic\"} /-->");
        assertThat(apply(List.of(), "<!-- wp:template-part /-->", POST, QWCLASSIC))
                .isEqualTo("<!-- wp:template-part {\"theme\":\"qwclassic\"} /-->");
        assertThat(apply(List.of(), "<!-- wp:template-part {bad} /-->", POST, QWCLASSIC))
                .isEqualTo("<!-- wp:template-part {\"theme\":\"qwclassic\"} /-->");
        assertThat(apply(List.of(), "<!-- wp:template-part {\"slug\":\"h\"} /-->", NONE, QWCLASSIC))
                .isEqualTo("<!-- wp:template-part {\"slug\":\"h\",\"theme\":\"qwclassic\"} /-->");
    }

    @Test
    void rpG69FloatsAndUnicodeAreWrittenAsWordPressDoes() {
        assertThat(plain("<!-- wp:test/dyn {\"label\":\"\u00e9/\u00e9\",\"n\":1.0,\"u\":\"<\"} /-->"))
                .isEqualTo("<!-- wp:test/dyn {\"label\":\"\u00e9/\u00e9\",\"n\":1,\"u\":\"\\u003c\"} /-->");
    }

    @Test
    void rpG70InvalidAttributeJsonGivesNoAttributes() {
        assertThat(plain("<!-- wp:test/dyn {\"label\": broken} /-->")).isEqualTo("<!-- wp:test/dyn /-->");
    }

    /** Review Focus 4: non-BMP text and escapes come back with WordPress's bytes (php). */
    @Test
    void reserialisesNonBmpAttributes() {
        assertThat(plain("<!-- wp:test/dyn {\"label\":\"\uD83D\uDE00\u00e9/<\"} /-->"))
                .isEqualTo("<!-- wp:test/dyn {\"label\":\"\uD83D\uDE00\u00e9/\\u003c\"} /-->");
        assertThat(plain("<!-- wp:test/dyn {\"label\":\"a\\\"b\\\\c\u00e9\\u003c\\ttab\\nnl\"} /-->"))
                .isEqualTo("<!-- wp:test/dyn {\"label\":\"a\\u0022b\\u005cc\u00e9\\u003c\\ttab\\nnl\"} /-->");
        assertThat(plain("<!-- wp:test/dyn {\"a/b\":\"c\\/d\",\"0\":\"x\"} /-->"))
                .isEqualTo("<!-- wp:test/dyn {\"a/b\":\"c/d\",\"0\":\"x\"} /-->");
    }

    @Test
    void numbersAreWrittenAsPhpWritesThem() {
        assertThat(plain("<!-- wp:test/dyn {\"a\":1.5,\"b\":1e2,\"c\":0.1,\"d\":-0.0,\"f\":1.0E+25} /-->"))
                .isEqualTo("<!-- wp:test/dyn {\"a\":1.5,\"b\":100,\"c\":0.1,\"d\":-0,\"f\":1.0e+25} /-->");
    }

    /** lib-wp-blocks D10, carried into this pass (README): WordPress writes {@code 1.2345678901234567e+19}. */
    @Test
    void integersBeyondLongStayExact() {
        assertThat(plain("<!-- wp:test/dyn {\"e\":12345678901234567890} /-->"))
                .isEqualTo("<!-- wp:test/dyn {\"e\":12345678901234567890} /-->");
    }

    // --- the "0" chunks of the parser and the wrapper (controller ruling E2-T4-K, php) -----------------

    @Test
    void zeroChunksFollowTheParserThenTheWrapper() {
        // a post wraps the content: a "0" that ends the wrapper or comes before an inner block is dropped
        assertThat(plain("<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->0"))
                .isEqualTo("<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->");
        assertThat(plain("0<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->"))
                .isEqualTo("<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->");
        assertThat(plain("a<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->b"))
                .isEqualTo("a<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->b");
        // a "0" that ends a nested block stays
        assertThat(
                        plain(
                                "<!-- wp:group --><div><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->0</div><!-- /wp:group -->"))
                .isEqualTo(
                        "<!-- wp:group --><div><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->0</div><!-- /wp:group -->");
        // without a post, free text "0" at the top level stays and a "0" before an inner block goes
        assertThat(apply(List.of(), "<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->0", NONE, QWCLASSIC))
                .isEqualTo("<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->0");
        assertThat(apply(List.of(), "x<!-- wp:paragraph /-->0", NONE, QWCLASSIC))
                .isEqualTo("x<!-- wp:paragraph /-->0");
        assertThat(apply(
                        List.of(), "<!-- wp:group -->0<!-- wp:paragraph /--></div><!-- /wp:group -->", NONE, QWCLASSIC))
                .isEqualTo("<!-- wp:group --><!-- wp:paragraph /--></div><!-- /wp:group -->");
        // a nested block whose whole content is "0" is written void, as the wrapper's post-content is
        assertThat(plain("<!-- wp:group --><!-- wp:paragraph --><!-- /wp:paragraph --><!-- /wp:group -->"))
                .isEqualTo("<!-- wp:group --><!-- wp:paragraph /--><!-- /wp:group -->");
    }

    // --- the wrapper's edges (php) --------------------------------------------------------------------------

    @Test
    void unclosedBlocksAndStrayClosersComeBackAsWordPressWritesThem() {
        assertThat(plain("<!-- wp:group --><div><!-- wp:paragraph --><p>x</p>"))
                .isEqualTo(
                        "<div><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --><!-- /wp:group --><!-- wp:post-content --><!-- wp:group --><div><!-- wp:paragraph --><p>x</p><!-- /wp:post-content -->");
        assertThat(plain("<!-- wp:paragraph --><p>x</p>tail"))
                .isEqualTo("<!-- wp:paragraph --><p>x</p>tail<!-- /wp:paragraph -->");
        assertThat(plain("a<!-- /wp:paragraph -->b"))
                .isEqualTo("<!-- wp:freeform -->a<!-- /wp:freeform -->b<!-- /wp:post-content -->");
        assertThat(plain("a<!-- /wp:post-content -->b"))
                .isEqualTo("<!-- wp:freeform -->a<!-- /wp:freeform -->b<!-- /wp:post-content -->");
        assertThat(plain("x<!-- /wp:freeform -->y"))
                .isEqualTo("<!-- wp:freeform -->x<!-- /wp:freeform -->y<!-- /wp:post-content -->");
        assertThat(plain("<!-- wp:post-content /-->x")).isEqualTo("<!-- wp:post-content /-->x");
    }

    @Test
    void wrapperHelpers() {
        assertThat(BlockHooks.delimited("core/freeform", null, "")).isEqualTo("<!-- wp:freeform /-->");
        assertThat(BlockHooks.delimited("core/freeform", null, "0")).isEqualTo("<!-- wp:freeform /-->");
        assertThat(BlockHooks.delimited("core/post-content", null, "x"))
                .isEqualTo("<!-- wp:post-content -->x<!-- /wp:post-content -->");
        assertThat(BlockHooks.removeWrapper("<!-- wp:post-content -->x<!-- /wp:post-content -->"))
                .isEqualTo("x");
        assertThat(BlockHooks.removeWrapper("<!-- wp:post-content /-->")).isEqualTo("");
        assertThat(BlockHooks.removeWrapper("")).isEqualTo("");
    }

    // --- D2. hooked blocks (RP16) ------------------------------------------------------------------------------

    @Test
    void rpG72HookedAfterParagraphAndAsLastChildOfGroup() {
        String in = PARAGRAPH_A + "<!-- wp:group --><div class=\"wp-block-group\">" + PARAGRAPH_B
                + "</div><!-- /wp:group -->";
        assertThat(apply(List.of("hooked"), in, POST, QWBLOCK))
                .isEqualTo(PARAGRAPH_A + "<!-- wp:test/hooked /--><!-- wp:group --><div class=\"wp-block-group\">"
                        + PARAGRAPH_B + "<!-- wp:test/hooked /--><!-- wp:test/hooked /--></div><!-- /wp:group -->");
    }

    @Test
    void rpG73IgnoredHookedBlocksMetadataSuppressesTheInsertion() {
        String in =
                "<!-- wp:paragraph {\"metadata\":{\"ignoredHookedBlocks\":[\"test/hooked\"]}} --><p>a</p><!-- /wp:paragraph -->";
        assertThat(apply(List.of("hooked"), in, POST, QWBLOCK)).isEqualTo(in);
    }

    @Test
    void rpG74SingleInstanceTypeIsInsertedOnce() {
        assertThat(apply(List.of("hooked", "single"), PARAGRAPH_A + PARAGRAPH_B, POST, QWBLOCK))
                .isEqualTo("<!-- wp:test/single /-->" + PARAGRAPH_A + "<!-- wp:test/hooked /-->" + PARAGRAPH_B
                        + "<!-- wp:test/hooked /-->");
    }

    @Test
    void rpG75NothingIsInsertedAroundTheWrapperOfClassicContent() {
        assertThat(apply(List.of("hooked", "single"), "<p>classic</p>", POST, QWBLOCK))
                .isEqualTo("<p>classic</p>");
    }

    /** php: the single-instance rule is per pass, not per request; a present type is never inserted. */
    @Test
    void singleInstanceRuleIsPerPassAndSkipsPresentTypes() {
        BlockHooks hooks = TestBlocks.blockHooks(List.of("single"));
        assertThat(hooks.apply("<!-- wp:test/single /-->" + PARAGRAPH_A, POST, QWCLASSIC))
                .isEqualTo("<!-- wp:test/single /-->" + PARAGRAPH_A);
        assertThat(hooks.apply(PARAGRAPH_A, POST, QWCLASSIC)).isEqualTo("<!-- wp:test/single /-->" + PARAGRAPH_A);
        assertThat(hooks.apply(PARAGRAPH_B, POST, QWCLASSIC)).isEqualTo("<!-- wp:test/single /-->" + PARAGRAPH_B);
        assertThat(hooks.apply(PARAGRAPH_A + "<!-- wp:test/single /-->" + PARAGRAPH_B, POST, QWCLASSIC))
                .isEqualTo(PARAGRAPH_A + "<!-- wp:test/single /-->" + PARAGRAPH_B);
        // the presence test is has_block's literal one: the delimiter inside HTML counts, an escaped one does not
        String literal = "<!-- wp:paragraph --><p><!-- wp:test/single /--></p><!-- /wp:paragraph -->";
        assertThat(hooks.apply(literal, POST, QWCLASSIC)).isEqualTo(literal);
        String escaped = "<!-- wp:paragraph --><p>&lt;!-- wp:test/single /--&gt;</p><!-- /wp:paragraph -->";
        assertThat(hooks.apply(escaped, POST, QWCLASSIC)).isEqualTo("<!-- wp:test/single /-->" + escaped);
        assertThat(hooks.apply(PARAGRAPH_A + "<!-- wp:test/single/-->", POST, QWCLASSIC))
                .isEqualTo("<!-- wp:test/single /-->" + PARAGRAPH_A + "<!-- wp:test/single/-->");
        // an ignored anchor uses up the one insertion (php)
        String ignoredFirst =
                "<!-- wp:paragraph {\"metadata\":{\"ignoredHookedBlocks\":[\"test/single\"]}} --><p>a</p><!-- /wp:paragraph -->";
        assertThat(hooks.apply(ignoredFirst + PARAGRAPH_B, POST, QWCLASSIC)).isEqualTo(ignoredFirst + PARAGRAPH_B);
    }

    /** php: {@code block_has_support(type, 'multiple', true)} decides which types are single. */
    @Test
    void multipleSupportIsTrueOrAList() {
        assertThat(apply(List.of("first", "single2", "m0", "mnull"), HEADING_A + HEADING_B, POST, QWCLASSIC))
                .isEqualTo("<!-- wp:test/first /--><!-- wp:test/single2 /--><!-- wp:test/m0 /--><!-- wp:test/mnull /-->"
                        + HEADING_A + "<!-- wp:test/mnull /-->" + HEADING_B);
        assertThat(apply(List.of("marr", "mstr"), HEADING_A + HEADING_B, POST, QWCLASSIC))
                .isEqualTo("<!-- wp:test/marr /--><!-- wp:test/mstr /-->" + HEADING_A + "<!-- wp:test/marr /-->"
                        + HEADING_B);
    }

    @Test
    void firstAndLastChildOfTheWrapperByPostType() {
        List<String> types = List.of("hooked", "first", "before", "sep");
        String expected = "<!-- wp:test/first /--><!-- wp:test/before /-->" + PARAGRAPH_A + "<!-- wp:test/hooked /-->";
        assertThat(apply(types, PARAGRAPH_A, POST, QWCLASSIC)).isEqualTo(expected);
        assertThat(apply(types, PARAGRAPH_A, Optional.of(TestBlocks.post(8, "page")), QWCLASSIC))
                .isEqualTo(expected);
        assertThat(apply(types, PARAGRAPH_A, Optional.of(TestBlocks.post(7, "wp_navigation")), QWCLASSIC))
                .isEqualTo(expected);
        assertThat(apply(types, PARAGRAPH_A, Optional.of(TestBlocks.post(6, "wp_block")), QWCLASSIC))
                .isEqualTo(
                        "<!-- wp:test/before /-->" + PARAGRAPH_A + "<!-- wp:test/hooked /--><!-- wp:test/first /-->");
        assertThat(apply(types, "<p>classic</p>", POST, QWCLASSIC)).isEqualTo("<!-- wp:test/first /--><p>classic</p>");
        assertThat(apply(types, "<p>c</p>", Optional.of(TestBlocks.post(16, "wp_block")), QWCLASSIC))
                .isEqualTo("<p>c</p><!-- wp:test/first /-->");
        assertThat(apply(types, "", POST, QWCLASSIC)).isEqualTo("<!-- wp:test/first /-->");
        // without a post there is no wrapper: top-level blocks get their before and after, no edge insertions
        assertThat(apply(types, PARAGRAPH_A, NONE, QWCLASSIC))
                .isEqualTo("<!-- wp:test/before /-->" + PARAGRAPH_A + "<!-- wp:test/hooked /-->");
        assertThat(apply(types, "a" + PARAGRAPH_A.replace("a</p>", "x</p>") + "b", POST, QWCLASSIC))
                .isEqualTo(
                        "a<!-- wp:test/first /--><!-- wp:test/before /--><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --><!-- wp:test/hooked /-->b");
    }

    @Test
    void visitorsOrderInsideAGroup() {
        List<String> types = List.of("hooked", "first", "before", "sep");
        String in = "<!-- wp:group --><div>" + PARAGRAPH_B + "<!-- wp:heading --><h2>h</h2><!-- /wp:heading -->"
                + "</div><!-- /wp:group -->";
        assertThat(apply(types, in, POST, QWCLASSIC))
                .isEqualTo(
                        "<!-- wp:test/first /--><!-- wp:group --><div><!-- wp:test/first /--><!-- wp:test/before /-->"
                                + PARAGRAPH_B + "<!-- wp:test/hooked /--><!-- wp:test/separator-hook /-->"
                                + "<!-- wp:heading --><h2>h</h2><!-- /wp:heading --><!-- wp:test/before /--><!-- wp:test/hooked /-->"
                                + "</div><!-- /wp:group -->");
        // a parent without inner blocks has no first or last child
        assertThat(apply(types, "<!-- wp:group --><div>text</div><!-- /wp:group -->", POST, QWCLASSIC))
                .isEqualTo("<!-- wp:test/first /--><!-- wp:group --><div>text</div><!-- /wp:group -->");
        assertThat(apply(types, "<!-- wp:group /-->", POST, QWCLASSIC))
                .isEqualTo("<!-- wp:test/first /--><!-- wp:group /-->");
        assertThat(apply(types, "<!-- wp:core/heading --><h2>a</h2><!-- /wp:core/heading -->", POST, QWCLASSIC))
                .isEqualTo("<!-- wp:test/first /--><!-- wp:test/separator-hook /-->" + HEADING_A
                        + "<!-- wp:test/before /-->");
        assertThat(apply(types, "<!-- wp:paragraph -->0<!-- /wp:paragraph -->", POST, QWCLASSIC))
                .isEqualTo(
                        "<!-- wp:test/first /--><!-- wp:test/before /--><!-- wp:paragraph /--><!-- wp:test/hooked /-->");
        assertThat(apply(types, "<!--   wp:paragraph   {}   --><p>x</p><!--   /wp:paragraph   -->", POST, QWCLASSIC))
                .isEqualTo(
                        "<!-- wp:test/first /--><!-- wp:freeform --><!-- wp:test/before /--><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --><!-- wp:test/hooked /--><!-- /wp:freeform -->");
        assertThat(apply(types, "<!-- wp:group --><div><!-- wp:paragraph --><p>x</p>", POST, QWCLASSIC))
                .isEqualTo(
                        "<div><!-- wp:test/first /--><!-- wp:test/before /--><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --><!-- wp:test/hooked /--><!-- wp:test/hooked /--><!-- /wp:group --><!-- wp:post-content --><!-- wp:group --><div><!-- wp:paragraph --><p>x</p><!-- /wp:post-content -->");
    }

    @Test
    void hookedCoreTypesAreWrittenShortAndUnknownPositionsNeverEmit() {
        assertThat(apply(List.of("coreshort", "badpos"), "<!-- wp:test/static /-->", POST, QWCLASSIC))
                .isEqualTo("<!-- wp:test/static /--><!-- wp:qw-hooked /-->");
    }

    @Test
    void ignoredListsOnAnAnchor() {
        List<String> types = List.of("hooked", "first", "before", "sep");
        String heading =
                "<!-- wp:heading {\"metadata\":{\"ignoredHookedBlocks\":%s}} --><h2>a</h2><!-- /wp:heading -->";
        // a list or a map of names: exact text matches only
        assertThat(apply(types, heading.formatted("[\"test/separator-hook\"]"), POST, QWCLASSIC))
                .isEqualTo("<!-- wp:test/first /-->" + heading.formatted("[\"test/separator-hook\"]")
                        + "<!-- wp:test/before /-->");
        assertThat(apply(types, heading.formatted("{\"a\":\"test/before\"}"), POST, QWCLASSIC))
                .isEqualTo("<!-- wp:test/first /--><!-- wp:test/separator-hook /-->"
                        + heading.formatted("{\"a\":\"test/before\"}"));
        assertThat(apply(types, heading.formatted("[0,\"test/before\"]"), POST, QWCLASSIC))
                .isEqualTo("<!-- wp:test/first /--><!-- wp:test/separator-hook /-->"
                        + heading.formatted("[0,\"test/before\"]"));
        assertThat(apply(types, heading.formatted("[true]"), POST, QWCLASSIC))
                .isEqualTo("<!-- wp:test/first /--><!-- wp:test/separator-hook /-->" + heading.formatted("[true]")
                        + "<!-- wp:test/before /-->");
        assertThat(apply(types, heading.formatted("null"), POST, QWCLASSIC))
                .isEqualTo("<!-- wp:test/first /--><!-- wp:test/separator-hook /-->" + heading.formatted("null")
                        + "<!-- wp:test/before /-->");
        // README D3: a scalar list stops WordPress with a type error; QuarkWord ignores nothing
        assertThat(apply(types, heading.formatted("\"test/separator-hook\""), POST, QWCLASSIC))
                .isEqualTo("<!-- wp:test/first /--><!-- wp:test/separator-hook /-->"
                        + heading.formatted("\"test/separator-hook\"") + "<!-- wp:test/before /-->");
    }

    @Test
    void ignoredHookedBlocksMetaOfThePostAppliesToTheWrapper() {
        List<String> types = List.of("hooked", "first", "before", "sep");
        assertThat(apply(types, PARAGRAPH_A, withMeta(9, "post", "[\"test/first\",\"test/before\"]"), QWCLASSIC))
                .isEqualTo("<!-- wp:test/before /-->" + PARAGRAPH_A + "<!-- wp:test/hooked /-->");
        assertThat(apply(types, HEADING_A, withMeta(10, "post", "[\"test/first\"]"), QWCLASSIC))
                .isEqualTo("<!-- wp:test/separator-hook /-->" + HEADING_A + "<!-- wp:test/before /-->");
        assertThat(apply(types, HEADING_A, withMeta(13, "post", "{\"x\":\"test/first\"}"), QWCLASSIC))
                .isEqualTo("<!-- wp:test/separator-hook /-->" + HEADING_A + "<!-- wp:test/before /-->");
        String unsuppressed =
                "<!-- wp:test/first /--><!-- wp:test/separator-hook /-->" + HEADING_A + "<!-- wp:test/before /-->";
        assertThat(apply(types, HEADING_A, withMeta(11, "post", ""), QWCLASSIC)).isEqualTo(unsuppressed);
        // blank text is not PHP-empty, and json_decode of it is null: nothing is ignored (review finding 1)
        assertThat(apply(types, HEADING_A, withMeta(11, "post", "  "), QWCLASSIC))
                .isEqualTo(unsuppressed);
        assertThat(apply(types, HEADING_A, withMeta(11, "post", "\t\n"), QWCLASSIC))
                .isEqualTo(unsuppressed);
        assertThat(apply(types, HEADING_A, withMeta(11, "post", "abc"), QWCLASSIC))
                .isEqualTo(unsuppressed);
        assertThat(apply(types, HEADING_A, withMeta(12, "post", "{bad"), QWCLASSIC))
                .isEqualTo(unsuppressed);
        assertThat(apply(types, HEADING_A, withMeta(12, "post", "[\"test/first\"] x"), QWCLASSIC))
                .isEqualTo(unsuppressed);
        // only the first stored value counts; a stored JSON value counts as its decoded form
        Optional<RenderPost> two = Optional.of(TestBlocks.post(
                14,
                "post",
                Map.of(
                        BlockHooks.IGNORED_HOOKED_BLOCKS_META,
                        List.of(TextNode.valueOf("[\"test/first\"]"), TextNode.valueOf("[]")))));
        assertThat(apply(types, HEADING_A, two, QWCLASSIC))
                .isEqualTo("<!-- wp:test/separator-hook /-->" + HEADING_A + "<!-- wp:test/before /-->");
        JsonNode stored = TestBlocks.json("[\"test/first\"]", JsonNode.class);
        Optional<RenderPost> storedList = Optional.of(
                TestBlocks.post(14, "post", Map.of(BlockHooks.IGNORED_HOOKED_BLOCKS_META, List.of(stored))));
        assertThat(apply(types, HEADING_A, storedList, QWCLASSIC))
                .isEqualTo("<!-- wp:test/separator-hook /-->" + HEADING_A + "<!-- wp:test/before /-->");
        // what PHP's json_decode refuses decodes to nothing: a lone surrogate escape, nesting beyond 511. The wrapper
        // then carries a null list, which shows only when an unclosed block leaks the wrapper's opener
        String leak = "<!-- wp:group --><div><!-- wp:paragraph --><p>x</p>";
        String leaked =
                "<div><!-- wp:paragraph --><p>x</p><!-- /wp:paragraph --><!-- /wp:group --><!-- wp:post-content %s-->"
                        + "<!-- wp:group --><div><!-- wp:paragraph --><p>x</p><!-- /wp:post-content -->";
        String nullList = "{\"metadata\":{\"ignoredHookedBlocks\":null}} ";
        assertThat(apply(List.of(), leak, withMeta(12, "post", "[\"\\ud83d\"]"), QWCLASSIC))
                .isEqualTo(leaked.formatted(nullList));
        assertThat(apply(List.of(), leak, withMeta(12, "post", "[".repeat(512) + "]".repeat(512)), QWCLASSIC))
                .isEqualTo(leaked.formatted(nullList));
        // a list nested 510 or 511 deep decodes, but the wrapper's attributes exceed what json_encode writes: none
        assertThat(apply(List.of(), leak, withMeta(12, "post", "[".repeat(511) + "]".repeat(511)), QWCLASSIC))
                .isEqualTo(leaked.formatted(""));
        assertThat(apply(List.of(), leak, withMeta(12, "post", "[".repeat(510) + "]".repeat(510)), QWCLASSIC))
                .isEqualTo(leaked.formatted(""));
        assertThat(apply(List.of(), leak, withMeta(12, "post", "[".repeat(509) + "]".repeat(509)), QWCLASSIC))
                .isEqualTo(leaked.formatted(
                        "{\"metadata\":{\"ignoredHookedBlocks\":" + "[".repeat(509) + "]".repeat(509) + "}} "));
        assertThat(apply(List.of(), leak, withMeta(12, "post", "[\"\\ud83d\\ude00\"]"), QWCLASSIC))
                .isEqualTo(leaked.formatted("{\"metadata\":{\"ignoredHookedBlocks\":[\"\uD83D\uDE00\"]}} "));
        // classic content: the meta still shapes the wrapper
        assertThat(apply(types, "<p>c</p>", withMeta(15, "post", "[\"test/first\"]"), QWCLASSIC))
                .isEqualTo("<p>c</p>");
    }

    @Test
    void singleInstanceTypeIsUsedUpByTheWrapperFirst() {
        List<String> types = List.of("hooked", "first", "before", "single2");
        assertThat(apply(types, PARAGRAPH_A, POST, QWCLASSIC))
                .isEqualTo("<!-- wp:test/first /--><!-- wp:test/single2 /--><!-- wp:test/before /-->" + PARAGRAPH_A
                        + "<!-- wp:test/hooked /-->");
        assertThat(apply(types, PARAGRAPH_A, withMeta(36, "post", "[\"test/single2\"]"), QWCLASSIC))
                .isEqualTo(
                        "<!-- wp:test/first /--><!-- wp:test/before /-->" + PARAGRAPH_A + "<!-- wp:test/hooked /-->");
    }

    /** php: nothing goes before or after a block of the wrapper's type, wherever it is. */
    @Test
    void theWrapperTypeGetsNothingBeforeOrAfter() {
        List<String> types = List.of("pc", "pc2");
        assertThat(apply(types, "a<!-- wp:post-content /-->b", POST, QWCLASSIC))
                .isEqualTo("a<!-- wp:post-content /-->b");
        assertThat(apply(types, "a<!-- wp:post-content /-->b", Optional.of(TestBlocks.post(6, "wp_block")), QWCLASSIC))
                .isEqualTo("a<!-- wp:test/pc /--><!-- wp:post-content /--><!-- wp:test/pc2 /-->b");
        assertThat(apply(
                        types,
                        "a<!-- wp:block {\"ref\":1} /-->b",
                        Optional.of(TestBlocks.post(7, "wp_block")),
                        QWCLASSIC))
                .isEqualTo("a<!-- wp:block {\"ref\":1} /-->b");
        assertThat(apply(types, "a<!-- wp:post-content /-->b", NONE, QWCLASSIC))
                .isEqualTo("a<!-- wp:test/pc /--><!-- wp:post-content /--><!-- wp:test/pc2 /-->b");
    }

    /** php and the fuzz: what follows a block is decided before its children are visited. */
    @Test
    void afterAndLastChildAreDecidedBeforeTheChildren() {
        List<String> s3 = List.of("s3");
        String group = "<!-- wp:group --><!-- wp:paragraph /--><!-- /wp:group -->";
        assertThat(apply(s3, group, NONE, QWCLASSIC)).isEqualTo(group + "<!-- wp:test/s3 /-->");
        assertThat(apply(s3, group, POST, QWCLASSIC)).isEqualTo(group + "<!-- wp:test/s3 /-->");
        assertThat(apply(s3, group + "<!-- wp:group /-->", NONE, QWCLASSIC))
                .isEqualTo(group + "<!-- wp:test/s3 /--><!-- wp:group /-->");
        assertThat(apply(s3, "<!-- wp:heading /--><!-- wp:paragraph /-->", POST, QWCLASSIC))
                .isEqualTo("<!-- wp:heading /--><!-- wp:test/s3 /--><!-- wp:paragraph /-->");
        // fuzz-hooks-318's shape: the group's last child wins over the paragraph inside it
        String nested =
                "<!-- wp:group --><!-- wp:nope/x --><!-- wp:paragraph /--><!-- /wp:nope/x --><!-- /wp:group -->";
        assertThat(apply(List.of("single2", "single"), nested, POST, QWCLASSIC))
                .isEqualTo("<!-- wp:test/single2 /--><!-- wp:group --><!-- wp:nope/x --><!-- wp:test/single /-->"
                        + "<!-- wp:paragraph /--><!-- /wp:nope/x --><!-- /wp:group -->");
    }

    // --- the filter bean ---------------------------------------------------------------------------------------

    @Test
    void theFilterUsesTheContextPostThenTheScopePostAndTheStylesheet() {
        ThemeSupports theme = new ThemeSupports() {
            @Override
            public boolean has(String feature) {
                return false;
            }

            @Override
            public boolean has(String feature, String argument) {
                return false;
            }

            @Override
            public java.util.OptionalInt contentWidth() {
                return java.util.OptionalInt.empty();
            }

            @Override
            public String stylesheet() {
                return "qwtheme";
            }

            @Override
            public boolean blockTheme() {
                return false;
            }
        };
        var filter = new org.quarkword.blocksrender.runtime.chain.BlockHooksFilter(
                TestBlocks.blockHooks(List.of("first")), theme);
        // the context's post: the wrapper's first child is inserted; the theme comes from ThemeSupports
        assertThat(filter.apply("<!-- wp:template-part /-->", TestBlocks.Context.of(5, "post")))
                .isEqualTo("<!-- wp:test/first /--><!-- wp:template-part {\"theme\":\"qwtheme\"} /-->");
        // no context post, no scope: the no-post path
        assertThat(filter.apply("<p>x</p>", TestBlocks.Context.NONE)).isEqualTo("<p>x</p>");
        assertThat(filter.apply("<!-- wp:paragraph /-->", TestBlocks.Context.NONE))
                .isEqualTo("<!-- wp:paragraph /-->");
        // the scope's current post stands in for a missing context post
        RequestRenderScope scope = new RequestRenderScope();
        String out = ScopeAccess.runIn(
                scope,
                () -> scope.withPost(
                        Optional.of(TestBlocks.post(6, "wp_block")),
                        () -> filter.apply("<p>x</p>", TestBlocks.Context.NONE)));
        assertThat(out).isEqualTo("<p>x</p><!-- wp:test/first /-->");
        assertThat(TestBlocks.Context.NONE.site()).isEqualTo(SiteId.of(1));
    }
}
