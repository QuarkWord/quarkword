package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.coreblocks.deployment.BoundRenderersTest.BUTTON;
import static org.quarkword.coreblocks.deployment.BoundRenderersTest.CAPTION;
import static org.quarkword.coreblocks.deployment.BoundRenderersTest.FIGURE;

import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.Arc;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.core.UserId;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.persistence.Options;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.QuarkWordPrincipal;
import org.quarkword.security.SystemIdentity;
import org.quarkword.security.UserProfile;

/**
 * {@code core/block}, synced patterns, on both databases, as WordPress 7.1.3 renders them (its php runs): the
 * published pattern's blocks in place of the block with no wrapper, nothing for a pattern that is not published or a
 * post of another type, whoever views, the request's guard on the {@code ref}, and the content steps; and the block
 * bindings of the pattern's blocks taking the overrides the {@code core/block} gives in its {@code content}: the
 * names, values and shapes read as WordPress reads them, hostile overrides written as WordPress writes them (an
 * override is the post author's content), and a megabyte override written whole within {@link Bounded}'s bound.
 */
class SyncedPatternDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            SyncedPatternDbTest.class,
            CoreRenders.class,
            TestMainQueries.class,
            SitePatterns.class,
            BoundRenderersTest.class,
            Bounded.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class);

    private static final String P_OPEN = "<p class=\"wp-block-paragraph\">";

    @Inject
    PostFixtures fixtures;

    @Inject
    BlockRendering rendering;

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

    @AfterEach
    void cleanUp() throws Exception {
        for (int i = undo.size() - 1; i >= 0; i--) {
            undo.get(i).run();
        }
        undo.clear();
        fixtures.cleanUp();
    }

    @Test
    void published() throws Exception {
        // no wrapper, the comment's className dropped, the quotes not texturized, the two styles queued
        PostSnapshot synced = fixtures.syncedPattern(
                "<!-- wp:paragraph --><p>\"Synced\" -- :)</p><!-- /wp:paragraph -->", "publish", "");
        CoreRenders.Rendered html = render("<!-- wp:block {\"ref\":" + id(synced) + ",\"className\":\"x\"} /-->");
        assertThat(html.html()).isEqualTo(P_OPEN + "\"Synced\" -- :)</p>");
        assertThat(html.styles()).containsExactly("wp-block-paragraph", "wp-block-block");
    }

    @Test
    void refusals() throws Exception {
        // no ref, a missing post, a post, a page, a navigation menu, and a synced pattern that is a draft, pending,
        // private, scheduled, protected or trashed: nothing, for a visitor and for an administrator, no style queued
        String content = SitePatterns.paragraph("x");
        PostSnapshot post = fixtures.create(PostFixtures.post("A post", content));
        PostSnapshot page = fixtures.create(PostFixtures.page("A page", content));
        PostSnapshot menu = fixtures.create(PostChanges.builder()
                .type("wp_navigation")
                .status("publish")
                .title("Menu")
                .content(content));
        PostSnapshot draft = fixtures.syncedPattern(content, "draft", "");
        PostSnapshot pending = fixtures.syncedPattern(content, "pending", "");
        PostSnapshot privateOne = fixtures.syncedPattern(content, "private", "");
        PostSnapshot future = fixtures.create(PostChanges.builder()
                .type("wp_block")
                .status("future")
                .title("Synced")
                .content(content)
                .dateGmt(Instant.parse("2030-01-01T00:00:00Z")));
        PostSnapshot password = fixtures.syncedPattern(content, "publish", "pw");
        PostSnapshot trashed = fixtures.syncedPattern(content, "publish", "");
        fixtures.trash(trashed);
        String markup = "[none]<!-- wp:block /-->[missing]<!-- wp:block {\"ref\":2147483000} /-->"
                + "[post]" + block(post) + "[page]" + block(page) + "[nav]" + block(menu)
                + "[draft]" + block(draft) + "[pending]" + block(pending) + "[private]" + block(privateOne)
                + "[future]" + block(future) + "[password]" + block(password) + "[trash]" + block(trashed) + "[end]";
        String nothing = "[none][missing][post][page][nav][draft][pending][private][future][password][trash][end]";
        CoreRenders.Rendered visitor = render(markup);
        assertThat(visitor.html()).isEqualTo(nothing);
        assertThat(visitor.styles()).isEmpty();
        CoreRenders.Rendered admin = render(Optional.of(administrator()), markup);
        assertThat(admin.html()).isEqualTo(nothing);
        assertThat(admin.styles()).isEmpty();
    }

    @Test
    void guards() throws Exception {
        // a pattern holding itself shows once; a ring A -> B -> A shows a, then b
        PostSnapshot self = fixtures.syncedPattern("tmp", "publish", "");
        self = fixtures.update(self, SitePatterns.paragraph("s") + block(self));
        PostSnapshot a = fixtures.syncedPattern("tmp", "publish", "");
        PostSnapshot b = fixtures.syncedPattern(SitePatterns.paragraph("b") + block(a), "publish", "");
        fixtures.update(a, SitePatterns.paragraph("a") + block(b));
        CoreRenders.Rendered html = render(block(self) + block(a));
        assertThat(html.html()).isEqualTo(P_OPEN + "s</p>" + P_OPEN + "a</p>" + P_OPEN + "b</p>");
        assertThat(html.styles()).containsExactly("wp-block-paragraph", "wp-block-block");
    }

    @Test
    void selfInsideAGroupTwiceSideBySide() throws Exception {
        // the guard holds only while the pattern renders: its second copy beside the first renders again (the
        // group as a classic theme writes it)
        PostSnapshot self = fixtures.syncedPattern("tmp", "publish", "");
        fixtures.update(
                self,
                SitePatterns.paragraph("g") + "<!-- wp:group --><div class=\"wp-block-group\">" + block(self)
                        + "</div><!-- /wp:group -->");
        String group = "<div class=\"wp-block-group\"><div class=\"wp-block-group__inner-container is-layout-flow"
                + " wp-block-group-is-layout-flow\"></div></div>";
        CoreRenders.Rendered html = render(block(self) + block(self));
        assertThat(html.html()).isEqualTo(P_OPEN + "g</p>" + group + P_OPEN + "g</p>" + group);
        assertThat(html.styles()).containsExactly("wp-block-paragraph", "wp-block-group", "wp-block-block");
    }

    @Test
    void guardKeysAreThePostIdTheRefNames() throws Exception {
        // the pattern holds a block of its own ref as an integer: every outer ref naming the same post (its text, a
        // leading space or zero, a fraction, a plus) is the same key, so the inner block writes nothing. WordPress keys
        // the ref as a PHP array key: there an outer " n", "0n", "n.0" or "+n" is another key than the inner n, so
        // the pattern renders once more (php: two paragraphs) (blocks-render D11)
        PostSnapshot self = fixtures.syncedPattern("tmp", "publish", "");
        long n = self.id().value();
        fixtures.update(self, SitePatterns.paragraph("s") + "<!-- wp:block {\"ref\":" + n + "} /-->");
        String once = P_OPEN + "s</p>";
        for (String outer : List.of(
                Long.toString(n),
                "\"" + n + "\"",
                "\" " + n + "\"",
                "\"0" + n + "\"",
                n + ".9",
                "\"" + n + ".9\"",
                n + ".0",
                "\"" + n + ".0\"",
                "\"+" + n + "\"")) {
            assertThat(render(ref(outer)).html()).as(outer).isEqualTo(once);
        }
        // the pattern holding its own id spelled four ways: once; WordPress renders each spelling once more inside
        // every other (php: sixteen paragraphs)
        fixtures.update(
                self,
                SitePatterns.paragraph("s") + "<!-- wp:block {\"ref\":\"" + n + "\"} /--><!-- wp:block {\"ref\":\" " + n
                        + "\"} /--><!-- wp:block {\"ref\":\"0" + n + "\"} /--><!-- wp:block {\"ref\":\"" + n
                        + ".0\"} /-->");
        assertThat(render(ref(Long.toString(n))).html()).isEqualTo(once);
    }

    @Test
    void refCasts() throws Exception {
        // the attribute schema keeps numbers and numeric texts; get_post reads them as PHP's (int)
        PostSnapshot seven = fixtures.syncedPattern(SitePatterns.paragraph("seven"), "publish", "");
        long n = seven.id().value();
        String shown = P_OPEN + "seven</p>";
        String[][] casts = {
            {Long.toString(n), shown},
            {"\"" + n + "\"", shown},
            {"\" " + n + "\"", shown},
            {"\"" + n + " \"", shown},
            {"\"" + n + ".9\"", shown},
            {"\"0" + n + "\"", shown},
            {"\"0x7\"", ""},
            {"\"" + n + "abc\"", ""},
            {n + ".9", shown},
            {n + ".0", shown},
            {"\"" + exponent(n) + "\"", shown},
            {exponent(n), shown},
            {"-" + n, ""},
            {"-0", ""},
            {"0", ""},
            {"\"0\"", ""},
            {"\"\"", ""},
            {"9223372036854775807", ""},
            {"9223372036854775808", ""},
            {"1e400", ""},
            {"true", ""},
            {"false", ""},
            {"null", ""},
            {"[" + n + "]", ""},
            {"{\"a\":" + n + "}", ""},
            {"\"-0\"", ""},
        };
        for (String[] cast : casts) {
            assertThat(render(ref(cast[0])).html()).as("ref %s", cast[0]).isEqualTo(cast[1]);
        }
    }

    @Test
    void refZeroNamesNothingEvenWithASyncedPatternAsTheGlobalPost() throws Exception {
        // the block checks for an empty ref before it reads the post, so a ref of 0 never reaches the global post
        PostSnapshot global = fixtures.syncedPattern(SitePatterns.paragraph("global"), "publish", "");
        String markup = "[0]" + ref("0") + "[s0]" + ref("\"0\"") + "[f0]" + ref("0.0") + "[s00]" + ref("\"0.0\"")
                + "[sp0]" + ref("\" 0\"") + "[none]<!-- wp:block /-->[half]" + ref("0.5") + "[sm0]" + ref("\"-0\"")
                + "[end]";
        CoreRenders.Rendered html = CoreRenders.doBlocks(rendering, markup, Optional.of(global.renderPost()));
        assertThat(html.html()).isEqualTo("[0][s0][f0][s00][sp0][none][half][sm0][end]");
        assertThat(html.styles()).isEmpty();
    }

    @Test
    void classicTextNotAutop() throws Exception {
        // only [embed] runs, and its failed fetch writes a link; the URL alone on its line stays as written; no
        // paragraphs are added
        String text = "Classic \"text\"\n\n[embed]https://x.test/v[/embed]\n\nhttps://x.test/w";
        PostSnapshot classic = fixtures.syncedPattern(text, "publish", "");
        CoreRenders.Rendered html = render(block(classic));
        assertThat(html.html())
                .isEqualTo("Classic \"text\"\n\n<a href=\"https://x.test/v\">https://x.test/v</a>\n\nhttps://x.test/w");
        assertThat(html.styles()).containsExactly("wp-block-block");
        // a registered pattern runs no shortcode at all
        assertThat(render("<!-- wp:pattern {\"slug\":\"qw-test/classic\"} /-->").html())
                .isEqualTo(text);
    }

    @Test
    void onlyTheEmbedShortcodeRuns() throws Exception {
        PostSnapshot codes = fixtures.syncedPattern("[gallery ids=\"1\"] [caption]c[/caption]", "publish", "");
        assertThat(render(block(codes)).html()).isEqualTo("[gallery ids=\"1\"] [caption]c[/caption]");
    }

    @Test
    void embedsRunBeforeTheBlocksOfASyncedPatternAndAfterThoseOfAPattern() throws Exception {
        // a video file URL is embedded without a fetch: in a synced pattern autoembed runs over the stored content,
        // so a tagline the blocks print is not embedded; in a pattern it runs over the rendered blocks
        option("blogdescription", "https://example.com/t.mp4");
        PostSnapshot tagline = fixtures.syncedPattern("<!-- wp:site-tagline /-->", "publish", "");
        CoreRenders.Rendered html = render(block(tagline) + "[p]<!-- wp:pattern {\"slug\":\"qw-test/tagline\"} /-->");
        assertThat(html.html())
                .isEqualTo("<p class=\"wp-block-site-tagline\">https://example.com/t.mp4</p>[p]"
                        + "<p class=\"wp-block-site-tagline\">[video  src=\"https://example.com/t.mp4\" /]</p>");
        assertThat(html.styles()).containsExactly("wp-block-site-tagline", "wp-block-block", "wp-block-pattern");

        PostSnapshot line =
                fixtures.syncedPattern("https://example.com/u.mp4\n" + SitePatterns.paragraph("after"), "publish", "");
        assertThat(render(block(line) + "[p]<!-- wp:pattern {\"slug\":\"qw-test/video-line\"} /-->")
                        .html())
                .isEqualTo("[video  src=\"https://example.com/u.mp4\" /]\n" + P_OPEN + "after</p>[p]"
                        + "[video  src=\"https://example.com/u.mp4\" /]\n" + P_OPEN + "after</p>");

        PostSnapshot embed = fixtures.syncedPattern("[embed]https://example.com/e.mp4[/embed]", "publish", "");
        assertThat(render(block(embed) + "[p]<!-- wp:pattern {\"slug\":\"qw-test/embed\"} /-->")
                        .html())
                .isEqualTo("[video  src=\"https://example.com/e.mp4\" /][p][embed]https://example.com/e.mp4[/embed]");

        PostSnapshot paragraph =
                fixtures.syncedPattern(SitePatterns.paragraph("https://example.com/p.mp4"), "publish", "");
        assertThat(render(block(paragraph) + "[p]<!-- wp:pattern {\"slug\":\"qw-test/para\"} /-->")
                        .html())
                .isEqualTo(P_OPEN + "[video  src=\"https://example.com/p.mp4\" /]</p>[p]" + P_OPEN
                        + "[video  src=\"https://example.com/p.mp4\" /]</p>");
    }

    @Test
    void legacyShapesHaveNoEffect() throws Exception {
        PostSnapshot bound = fixtures.syncedPattern(BOUND, "publish", "");
        String markup =
                "<!-- wp:block {\"ref\":" + id(bound) + ",\"overrides\":{\"Greeting\":{\"content\":\"v1\"}}} /-->"
                        + "<!-- wp:block {\"ref\":" + id(bound)
                        + ",\"content\":{\"Greeting\":{\"values\":{\"content\":\"v2\"}}}} /-->";
        CoreRenders.Rendered html = render(markup);
        assertThat(html.html()).isEqualTo(P_OPEN + "Original</p>" + P_OPEN + "Original</p>");
        assertThat(html.styles()).containsExactly("wp-block-paragraph", "wp-block-block");
    }

    @Test
    void boundParagraphTakesTheOverride() throws Exception {
        // the first ref's override replaces the text through kses, the second ref has none, the third empties the p
        PostSnapshot bound = fixtures.syncedPattern(BOUND, "publish", "");
        String markup = withContent(bound, "{\"Greeting\":{\"content\":\"Over <b>ridden</b><script>x</script>\"}}")
                + block(bound)
                + withContent(bound, "{\"Greeting\":{\"content\":\"\"}}");
        CoreRenders.Rendered html = render(markup);
        assertThat(html.html())
                .isEqualTo(P_OPEN + "Over <b>ridden</b>x</p>" + P_OPEN + "Original</p>" + P_OPEN + "</p>");
        assertThat(html.styles()).containsExactly("wp-block-paragraph", "wp-block-block");
    }

    @Test
    void overridesNeedANameAndASupportedAttribute() throws Exception {
        // a __default binding without a name keeps the saved text; an explicit content binding with a name (its
        // arguments ignored) takes the override; a name the pattern does not hold, or an attribute that is not
        // bindable, changes nothing; outside a synced pattern there are no overrides
        PostSnapshot nameless = fixtures.syncedPattern(
                "<!-- wp:paragraph {\"metadata\":{\"bindings\":{\"__default\":{\"source\":"
                        + "\"core/pattern-overrides\"}}}} --><p>Original</p><!-- /wp:paragraph -->",
                "publish",
                "");
        PostSnapshot explicit = fixtures.syncedPattern(
                "<!-- wp:paragraph {\"metadata\":{\"name\":\"Greeting\",\"bindings\":{\"content\":{\"source\":"
                        + "\"core/pattern-overrides\",\"args\":{\"key\":\"Other\"}}}}} --><p>Original</p>"
                        + "<!-- /wp:paragraph -->",
                "publish",
                "");
        PostSnapshot bound = fixtures.syncedPattern(BOUND, "publish", "");
        String override = "{\"Greeting\":{\"content\":\"X\"}}";
        assertThat(render(withContent(nameless, override)).html()).isEqualTo(P_OPEN + "Original</p>");
        assertThat(render(withContent(explicit, override)).html()).isEqualTo(P_OPEN + "X</p>");
        assertThat(render(withContent(bound, "{\"Other\":{\"content\":\"X\"},\"Greeting\":{\"className\":\"c\"}}"))
                        .html())
                .isEqualTo(P_OPEN + "Original</p>");
        assertThat(render(BOUND).html()).isEqualTo(P_OPEN + "Original</p>");
    }

    @Test
    void imageButtonHeadingAndListItemOverrides() throws Exception {
        // an image's __default beside an explicit url binding to post meta: alt and caption come from the overrides,
        // the url from post meta, which has none here, so the saved src stays
        PostSnapshot image = unfiltered(
                "<!-- wp:image {\"id\":7,\"sizeSlug\":\"full\",\"metadata\":{\"bindings\":{\"__default\":{\"source\":"
                        + "\"core/pattern-overrides\"},\"url\":{\"source\":\"core/post-meta\",\"args\":{\"key\":"
                        + "\"nosuch\"}}},\"name\":\"Pic\"}} -->" + IMAGE + "<!-- /wp:image -->");
        assertThat(render(withContent(
                                image,
                                "{\"Pic\":{\"url\":\"https://e.com/over.png\",\"alt\":\"Over alt\",\"caption\":"
                                        + "\"Over cap\"}}"))
                        .html())
                .isEqualTo("<figure class=\"wp-block-image size-full\"><img src=\"http://example.org/old.png\""
                        + " alt=\"Over alt\" class=\"wp-image-7\" title=\"Old title\"/><figcaption"
                        + " class=\"wp-element-caption\">Over cap</figcaption></figure>");
        // a button: the text through kses, a javascript: url refused (the saved href stays), the target taken
        PostSnapshot button = fixtures.syncedPattern(named("button", "\"B\"", BUTTON), "publish", "");
        assertThat(render(withContent(
                                button,
                                "{\"B\":{\"text\":\"Go <i>i</i>\",\"url\":\"javascript:alert(1)\",\"linkTarget\":"
                                        + "\"_blank\"}}"))
                        .html())
                .isEqualTo("<div class=\"wp-block-button\"><a class=\"wp-block-button__link wp-element-button\""
                        + " href=\"http://example.org/old\" target=\"_blank\" rel=\"old\">Go <i>i</i></a></div>");
        // a heading, and a list item that keeps its nested list
        PostSnapshot headingAndItem = fixtures.syncedPattern(
                named("heading", "\"H\"", "<h2 class=\"wp-block-heading\">Old H</h2>")
                        + "<!-- wp:list --><ul class=\"wp-block-list\">"
                        + named(
                                "list-item",
                                "\"L\"",
                                "<li>Item<!-- wp:list --><ul class=\"wp-block-list\"><!-- wp:list-item --><li>Child</li>"
                                        + "<!-- /wp:list-item --></ul><!-- /wp:list --></li>")
                        + "</ul><!-- /wp:list -->",
                "publish",
                "");
        assertThat(render(withContent(
                                headingAndItem, "{\"H\":{\"content\":\"Over H\"},\"L\":{\"content\":\"Over L\"}}"))
                        .html())
                .isEqualTo("<h2 class=\"wp-block-heading\">Over H</h2><ul class=\"wp-block-list\"><li>Over L<ul"
                        + " class=\"wp-block-list\"><li>Child</li></ul></li></ul>");
    }

    @Test
    void aDefaultOfAnotherSourceOrOnABlockWithoutBindableAttributesDoesNothing() throws Exception {
        // a quote has no bindable attribute, so its __default does nothing; a paragraph's __default of another
        // source is an ordinary binding of an attribute nobody binds
        PostSnapshot pattern = fixtures.syncedPattern(
                named("quote", "\"Q\"", "<blockquote class=\"wp-block-quote\"><cite>Old</cite></blockquote>")
                        + "<!-- wp:paragraph {\"metadata\":{\"name\":\"P\",\"bindings\":{\"__default\":{\"source\":"
                        + "\"core/post-meta\",\"args\":{\"key\":\"x\"}}}}} --><p>Original P</p><!-- /wp:paragraph -->",
                "publish",
                "");
        assertThat(render(withContent(pattern, "{\"Q\":{\"citation\":\"X\"},\"P\":{\"content\":\"Y\"}}"))
                        .html())
                .isEqualTo("<blockquote class=\"wp-block-quote is-layout-flow wp-block-quote-is-layout-flow\"><cite>Old"
                        + "</cite></blockquote>" + P_OPEN + "Original P</p>");
    }

    @Test
    void overridesNeverReachANestedSyncedPattern() throws Exception {
        // the outer pattern's overrides stop at each inner core/block, which provides its own (or none)
        PostSnapshot inner = fixtures.syncedPattern(BOUND, "publish", "");
        PostSnapshot outer = fixtures.syncedPattern(
                block(inner)
                        + withContent(inner, "{\"Greeting\":{\"content\":\"From inner\"}}")
                        + withContent(inner, "[]"),
                "publish",
                "");
        assertThat(render(withContent(outer, "{\"Greeting\":{\"content\":\"From outer\"}}"))
                        .html())
                .isEqualTo(P_OPEN + "Original</p>" + P_OPEN + "From inner</p>" + P_OPEN + "Original</p>");
        // the overrides reach the pattern's blocks through a group
        PostSnapshot grouped = fixtures.syncedPattern(
                "<!-- wp:group --><div class=\"wp-block-group\">" + BOUND + "</div><!-- /wp:group -->", "publish", "");
        assertThat(render(withContent(grouped, "{\"Greeting\":{\"content\":\"In group\"}}"))
                        .html())
                .isEqualTo("<div class=\"wp-block-group\"><div class=\"wp-block-group__inner-container is-layout-flow"
                        + " wp-block-group-is-layout-flow\">" + P_OPEN + "In group</p></div></div>");
    }

    @Test
    void contentThatIsNotAMapOfMapsHasNoOverrides() throws Exception {
        // a content attribute that is a text, a list, "", a number, true, null or an empty map, and a name whose
        // overrides are a text, a list or a map without the attribute: the saved text stays (WordPress warns for "",
        // with the same output)
        PostSnapshot bound = fixtures.syncedPattern(BOUND, "publish", "");
        StringBuilder markup = new StringBuilder();
        List<String> contents = List.of(
                "\"x\"",
                "[\"a\"]",
                "\"\"",
                "5",
                "true",
                "null",
                "{}",
                "{\"Greeting\":\"str\"}",
                "{\"Greeting\":[\"X\"]}",
                "{\"Greeting\":{\"0\":\"Z\"}}");
        for (String content : contents) {
            markup.append(withContent(bound, content));
        }
        assertThat(render(markup.toString()).html()).isEqualTo((P_OPEN + "Original</p>").repeat(contents.size()));
    }

    @Test
    void overrideValuesAreWrittenAsPhpWritesThem() throws Exception {
        // numbers and booleans as PHP prints them, null keeps the saved text, "" and false empty the element, a NUL
        // byte is dropped by kses
        PostSnapshot bound = fixtures.syncedPattern(BOUND, "publish", "");
        String[][] values = {
            {"5", "5"},
            {"-7", "-7"},
            {"1.5", "1.5"},
            {"2.0", "2"},
            {"1e20", "1.0E+20"},
            {"true", "1"},
            {"false", ""},
            {"null", "Original"},
            {"\"\"", ""},
            {"\"0\"", "0"},
            {"\"a\\u0000b\"", "ab"},
        };
        for (String[] value : values) {
            assertThat(render(withContent(bound, "{\"Greeting\":{\"content\":" + value[0] + "}}"))
                            .html())
                    .as(value[0])
                    .isEqualTo(P_OPEN + value[1] + "</p>");
        }
    }

    @Test
    void anOverrideThatIsAListOrAMapKeepsTheSavedTextWithOneWarning() throws Exception {
        // WordPress fails the page on such a value (blocks-render D52): the saved text stays, warned once per request
        PostSnapshot bound = fixtures.syncedPattern(BOUND, "publish", "");
        List<String> warnings = new CopyOnWriteArrayList<>();
        Handler recorder = new Handler() {
            @Override
            public void publish(LogRecord record) {
                if (record.getLevel().intValue() >= Level.WARNING.intValue()) {
                    warnings.add(String.valueOf(record.getMessage()));
                }
            }

            @Override
            public void flush() {}

            @Override
            public void close() {}
        };
        Logger bindings = Logger.getLogger("org.quarkword.blocksrender.runtime.BlockBindings");
        bindings.addHandler(recorder);
        try {
            String markup = withContent(bound, "{\"Greeting\":{\"content\":[\"x\"]}}")
                    + withContent(bound, "{\"Greeting\":{\"content\":{\"a\":1}}}")
                    + withContent(bound, "{\"Greeting\":{\"content\":[]}}");
            assertThat(render(markup).html()).isEqualTo((P_OPEN + "Original</p>").repeat(3));
            assertThat(warnings).hasSize(1);
            // the next request warns again
            assertThat(render(withContent(bound, "{\"Greeting\":{\"content\":[\"x\"]}}"))
                            .html())
                    .isEqualTo(P_OPEN + "Original</p>");
            assertThat(warnings).hasSize(2);
        } finally {
            bindings.removeHandler(recorder);
        }
    }

    @Test
    void patternOverrideNamesAreReadAsWordPressReadsThem() throws Exception {
        // a name finds its overrides when it is a text (as written) or an integer (its decimal form) that PHP does not
        // call empty; floats, booleans, lists and maps find nothing
        assertThat(overrides(
                        List.of(
                                "5",
                                "\"5\"",
                                "\"05\"",
                                "5.5",
                                "\"5.5\"",
                                "true",
                                "false",
                                "[\"x\"]",
                                "{\"a\":1}",
                                "\"\"",
                                "null"),
                        "{\"5\":{\"content\":\"Five\"},\"1\":{\"content\":\"One\"},\"\":{\"content\":\"Empty\"},"
                                + "\"5.5\":{\"content\":\"FiveFive\"},\"x\":{\"content\":\"X\"}}"))
                .containsExactly(
                        p("Five"),
                        p("Five"),
                        p("Saved \"05\""),
                        p("Saved 5.5"),
                        p("FiveFive"),
                        p("Saved true"),
                        p("Saved false"),
                        p("Saved [\"x\"]"),
                        p("Saved {\"a\":1}"),
                        p("Saved \"\""),
                        p("Saved null"));
        assertThat(overrides(
                        List.of(
                                "0",
                                "\"0\"",
                                "-5",
                                "\"-5\"",
                                "\" 5\"",
                                "\"5 \"",
                                "\"1e1\"",
                                "\"05\"",
                                "9223372036854775807",
                                "\"9223372036854775807\"",
                                "9223372036854775808",
                                "-0",
                                "\"-0\"",
                                "\"\u00e9\"",
                                "\"a b\"",
                                "1.0",
                                "\"5.0\""),
                        "{\"0\":{\"content\":\"Zero\"},\"-5\":{\"content\":\"MinusFive\"},\" 5\":{\"content\":"
                                + "\"SpaceFive\"},\"5 \":{\"content\":\"FiveSpace\"},\"1e1\":{\"content\":\"OneEOne\"},"
                                + "\"05\":{\"content\":\"OhFive\"},\"9223372036854775807\":{\"content\":\"Max\"},"
                                + "\"9223372036854775808\":{\"content\":\"MaxPlus\"},\"-0\":{\"content\":\"MinusZero\"},"
                                + "\"\u00e9\":{\"content\":\"Accent\"},\"a b\":{\"content\":\"AB\"},\"1\":{\"content\":"
                                + "\"One\"},\"5.0\":{\"content\":\"FiveDot\"},\"10\":{\"content\":\"Ten\"}}"))
                .containsExactly(
                        p("Saved 0"),
                        p("Saved \"0\""),
                        p("MinusFive"),
                        p("MinusFive"),
                        p("SpaceFive"),
                        p("FiveSpace"),
                        p("OneEOne"),
                        p("OhFive"),
                        p("Max"),
                        p("Max"),
                        p("Saved 9223372036854775808"),
                        p("Saved -0"),
                        p("MinusZero"),
                        p("Accent"),
                        p("AB"),
                        p("One"),
                        p("FiveDot"));
        // inside a synced pattern an integral float below 1e17 in magnitude is written back in plain digits, and read
        // again as an integer: 1.0, 1e3 and 1e15 find their integer keys, 1e18 and 1.5 nothing
        assertThat(overrides(
                        List.of(
                                "1.0",
                                "2.0",
                                "1.5",
                                "0.5",
                                "1e0",
                                "1e3",
                                "-1.0",
                                "-1.5",
                                "0.0",
                                "1e25",
                                "-0.0",
                                "2.9",
                                "\"1.0\"",
                                "[1]",
                                "{\"1\":1}"),
                        "{\"0\":{\"content\":\"key[0]\"},\"1\":{\"content\":\"key[1]\"},\"2\":{\"content\":"
                                + "\"key[2]\"},\"-1\":{\"content\":\"key[-1]\"},\"1000\":{\"content\":\"key[1000]\"},"
                                + "\"1.0\":{\"content\":\"key[1.0]\"},\"1.5\":{\"content\":\"key[1.5]\"},\"2.9\":"
                                + "{\"content\":\"key[2.9]\"},\"-2\":{\"content\":\"key[-2]\"},\"-1.5\":{\"content\":"
                                + "\"key[-1.5]\"}}"))
                .containsExactly(
                        p("key[1]"),
                        p("key[2]"),
                        p("Saved 1.5"),
                        p("Saved 0.5"),
                        p("key[1]"),
                        p("key[1000]"),
                        p("key[-1]"),
                        p("Saved -1.5"),
                        p("Saved 0.0"),
                        p("Saved 1e25"),
                        p("Saved -0.0"),
                        p("Saved 2.9"),
                        p("key[1.0]"),
                        p("Saved [1]"),
                        p("Saved {\"1\":1}"));
        assertThat(overrides(
                        List.of("1e14", "1e15", "999999999999999.0", "123456789012345.0", "1e18"),
                        "{\"100000000000000\":{\"content\":\"key[1e14]\"},\"1000000000000000\":{\"content\":"
                                + "\"key[1e15]\"},\"1.0E+15\":{\"content\":\"key[1.0E+15]\"},\"999999999999999\":"
                                + "{\"content\":\"key[999999999999999]\"},\"123456789012345\":{\"content\":"
                                + "\"key[123456789012345]\"},\"1.0E+18\":{\"content\":\"key[1.0E+18]\"}}"))
                .containsExactly(
                        p("key[1e14]"),
                        p("key[1e15]"),
                        p("key[999999999999999]"),
                        p("key[123456789012345]"),
                        p("Saved 1e18"));
        // the edge is 1e17: up to there the float's plain digits are its integer key (rounded to the double),
        // from there on it is written with an exponent and names nothing
        assertThat(overrides(
                        List.of("1e16", "1.5e16", "-1e16", "12345678901234567.0", "1e17"),
                        "{\"10000000000000000\":{\"content\":\"key[1e16]\"},\"15000000000000000\":{\"content\":"
                                + "\"key[1.5e16]\"},\"-10000000000000000\":{\"content\":\"key[-1e16]\"},"
                                + "\"12345678901234568\":{\"content\":\"key[12345678901234568]\"},"
                                + "\"100000000000000000\":{\"content\":\"key[1e17]\"}}"))
                .containsExactly(
                        p("key[1e16]"),
                        p("key[1.5e16]"),
                        p("key[-1e16]"),
                        p("key[12345678901234568]"),
                        p("Saved 1e17"));
        assertThat(overrides(
                        List.of("true", "false", "null"),
                        "{\"1\":{\"content\":\"key[1]\"},\"0\":{\"content\":\"key[0]\"},\"\":{\"content\":\"key[]\"}}"))
                .containsExactly(p("Saved true"), p("Saved false"), p("Saved null"));
        // overrides given as a list are keyed 0, 1, ...: the names 1 and "1" find the second entry
        assertThat(overrides(
                        List.of("0", "\"0\"", "1", "\"1\"", "\"x\"", "\"01\"", "2"),
                        "[{\"content\":\"L0\"},{\"content\":\"L1\"}]"))
                .containsExactly(
                        p("Saved 0"),
                        p("Saved \"0\""),
                        p("L1"),
                        p("L1"),
                        p("Saved \"x\""),
                        p("Saved \"01\""),
                        p("Saved 2"));
    }

    @Test
    void megabyteOverridesAreWrittenWhole() throws Exception {
        // WordPress's outputs, by length and MD5 (php): a paragraph and a button text
        PostSnapshot paragraph = unfiltered(
                "<!-- wp:paragraph {\"metadata\":{\"name\":\"Greeting\",\"bindings\":{\"__default\":{\"source\":"
                        + "\"core/pattern-overrides\"}}}} --><p>Original</p><!-- /wp:paragraph -->");
        assertThat(summary(bounded(
                        "a megabyte paragraph override",
                        withContent(
                                paragraph, "{\"Greeting\":{\"content\":\"" + "abcd<i>e</i>".repeat(UNITS) + "\"}}"))))
                .isEqualTo("1048618 43c2ab2399ffaa39306c053207adf174");
        PostSnapshot button = unfiltered(namedButton());
        assertThat(summary(bounded(
                        "a megabyte button override",
                        withContent(button, "{\"B\":{\"text\":\"" + UNIT.repeat(UNITS) + "\"}}"))))
                .isEqualTo("1048729 6b9655784ccccc794b26e0bd1091e0ee");
    }

    @Test
    void hostileOverridesReachThePageAsWordPressWritesThem() throws Exception {
        PostSnapshot both =
                unfiltered("<!-- wp:image {\"id\":7,\"sizeSlug\":\"full\",\"metadata\":{\"bindings\":{\"__default\":"
                        + "{\"source\":\"core/pattern-overrides\"}},\"name\":\"Pic\"}} -->" + FIGURE + CAPTION
                        + "</figure><!-- /wp:image -->" + namedButton());
        // attribute break-outs escaped, a data: url refused, the caption through kses; the button text holding a link
        // nests a link in the button's, which then counts as empty and is not rendered
        assertThat(bounded(
                        "hostile image and button overrides",
                        withContent(
                                both,
                                "{\"Pic\":{\"alt\":\"\\\"><script>alert(1)</script>\",\"title\":\"' onmouseover='x\","
                                        + "\"caption\":\"<img src=x onerror=y>c<a href=\\\"javascript:z\\\">l</a>\","
                                        + "\"url\":\"data:text/html,x\"},\"B\":{\"text\":\"<a href=\\\"javascript:x\\\""
                                        + " onclick=\\\"y\\\">t</a><script>s</script>\",\"url\":\"https://e.com/a b?x=1&y="
                                        + "\\\"2\\\"\",\"rel\":\"\\\" onclick=\\\"x\",\"linkTarget\":\"_blank\\\""
                                        + " onclick=\\\"x\"}}")))
                .isEqualTo("<figure class=\"wp-block-image size-full\"><img src=\"http://example.org/old.png\""
                        + " alt=\"&quot;&gt;&lt;script&gt;alert(1)&lt;/script&gt;\" class=\"wp-image-7\""
                        + " title=\"&apos; onmouseover=&apos;x\"/><figcaption class=\"wp-element-caption\"><img"
                        + " src=\"x\">c<a href=\"z\">l</a></figcaption></figure>");
        PostSnapshot button = unfiltered(namedButton());
        assertThat(bounded(
                        "button url override",
                        withContent(button, "{\"B\":{\"url\":\"https://e.com/a b?x=1&y=\\\"2\\\"\"}}")))
                .isEqualTo(BUTTON.replace("http://example.org/old", "https://e.com/a%20b?x=1&#038;y=2"));
        assertThat(bounded(
                        "button rel and target overrides",
                        withContent(
                                button,
                                "{\"B\":{\"rel\":\"\\\" onclick=\\\"x\",\"linkTarget\":\"_blank\\\""
                                        + " onclick=\\\"x\"}}")))
                .isEqualTo(BUTTON.replace(
                        "target=\"_self\" rel=\"old\"",
                        "target=\"_blank&quot; onclick=&quot;x\" rel=\"&quot; onclick=&quot;x\""));
        // an image id override rewrites the image's class as written; true and false into attributes
        PostSnapshot images = unfiltered(namedImage("Pic") + namedImage("Pic2"));
        assertThat(bounded(
                        "image id overrides",
                        withContent(
                                images,
                                "{\"Pic\":{\"id\":12,\"title\":true,\"alt\":false},\"Pic2\":{\"id\":" + "\"12abc\"}}")))
                .isEqualTo("<figure class=\"wp-block-image size-full\"><img src=\"http://example.org/old.png\" "
                        + " class=\"wp-image-12\" title/>" + CAPTION + "</figure>"
                        + FIGURE.replace("wp-image-7", "wp-image-12abc") + CAPTION + "</figure>");
    }

    /**
     * One paragraph per name (raw JSON), each bound by a pattern-overrides __default under that name and saved as
     * "Saved " and the name, in a synced pattern rendered through a core/block whose content is the JSON
     * {@code overrides}; the paragraphs written.
     */
    private List<String> overrides(List<String> names, String overrides) throws Exception {
        StringBuilder pattern = new StringBuilder();
        for (String name : names) {
            pattern.append("<!-- wp:paragraph {\"metadata\":{\"name\":")
                    .append(name)
                    .append(",\"bindings\":{\"__default\":{\"source\":\"core/pattern-overrides\"}}}} --><p>Saved ")
                    .append(name)
                    .append("</p><!-- /wp:paragraph -->");
        }
        PostSnapshot synced = unfiltered(pattern.toString());
        return paragraphs(bounded("override names", withContent(synced, overrides)));
    }

    private static String namedButton() {
        return "<!-- wp:button {\"metadata\":{\"bindings\":{\"__default\":{\"source\":\"core/pattern-overrides\"}},"
                + "\"name\":\"B\"}} -->" + BUTTON + "<!-- /wp:button -->";
    }

    private static String namedImage(String name) {
        return "<!-- wp:image {\"id\":7,\"sizeSlug\":\"full\",\"metadata\":{\"bindings\":{\"__default\":{\"source\":"
                + "\"core/pattern-overrides\"}},\"name\":\"" + name + "\"}} -->" + FIGURE + CAPTION
                + "</figure><!-- /wp:image -->";
    }

    @Test
    void chainsThroughPatterns() throws Exception {
        // a pattern holding the synced pattern that holds the pattern again, entered from either end
        PostSnapshot synced = fixtures.create(PostChanges.builder()
                .type("wp_block")
                .status("publish")
                .title("Synced")
                .content(SitePatterns.paragraph("b") + "<!-- wp:pattern {\"slug\":\"qw-test/to-block\"} /-->")
                .importId(SitePatterns.TO_BLOCK_REF));
        assertThat(synced.id().value()).isEqualTo(SitePatterns.TO_BLOCK_REF);
        CoreRenders.Rendered patternFirst = render("<!-- wp:pattern {\"slug\":\"qw-test/to-block\"} /-->");
        assertThat(patternFirst.html()).isEqualTo(P_OPEN + "x</p>" + P_OPEN + "b</p>");
        assertThat(patternFirst.styles()).containsExactly("wp-block-paragraph", "wp-block-block", "wp-block-pattern");
        CoreRenders.Rendered blockFirst = render(block(synced));
        assertThat(blockFirst.html()).isEqualTo(P_OPEN + "b</p>" + P_OPEN + "x</p>");
        assertThat(blockFirst.styles()).containsExactly("wp-block-paragraph", "wp-block-pattern", "wp-block-block");
    }

    // ---- helpers

    /** A paragraph bound to the pattern overrides under the name Greeting. */
    private static final String BOUND = "<!-- wp:paragraph {\"metadata\":{\"name\":\"Greeting\",\"bindings\":"
            + "{\"__default\":{\"source\":\"core/pattern-overrides\"}}}} --><p>Original</p><!-- /wp:paragraph -->";

    /** The saved image every image override case binds. */
    private static final String IMAGE = FIGURE + CAPTION + "</figure>";

    /** The repeated unit of the megabyte button override: 12 characters, 87,382 times. */
    private static final String UNIT = "abcd<b>e</b>";

    private static final int UNITS = 87_382;

    /**
     * A synced pattern holding {@code content} byte for byte, as an administrator's save stores it: the
     * WordPress runs saved as an administrator, who has {@code unfiltered_html}, so kses leaves the markup as
     * written, and QuarkWord's save path does the same for such a user. The fixtures write as the system
     * identity, which never has {@code unfiltered_html} (the security module's D15), so its save would add a
     * space before an {@code img}'s {@code />} as WordPress does for an author; this helper writes the content
     * past the save filters to stand for the administrator's save.
     */
    private PostSnapshot unfiltered(String content) throws Exception {
        PostSnapshot synced =
                fixtures.syncedPattern("<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->", "publish", "");
        assertThat(Jdbc.update(dataSource, "update qw_post set content = ? where id = ?", content, id(synced)))
                .isEqualTo(1);
        return synced;
    }

    /** {@code markup} rendered without a post on this thread, within {@link Bounded}'s bound. */
    private String bounded(String label, String markup) {
        return Bounded.bounded(label, markup.length(), () -> CoreRenders.doBlocksOnThisThread(rendering, markup));
    }

    private static String p(String text) {
        return P_OPEN + text + "</p>";
    }

    /** The paragraphs of {@code html}, each with its tags. */
    private static List<String> paragraphs(String html) {
        List<String> found = new ArrayList<>();
        int at = html.indexOf(P_OPEN);
        while (at >= 0) {
            int end = html.indexOf("</p>", at);
            found.add(html.substring(at, end + 4));
            at = html.indexOf(P_OPEN, end);
        }
        return found;
    }

    /** The UTF-8 length and MD5 of {@code html}. */
    private static String summary(String html) {
        byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
        try {
            return bytes.length + " "
                    + HexFormat.of().formatHex(MessageDigest.getInstance("MD5").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A {@code core/<type>} block named {@code name} (JSON) whose bindings are a pattern-overrides __default. */
    private static String named(String type, String name, String html) {
        return "<!-- wp:" + type
                + " {\"metadata\":{\"bindings\":{\"__default\":{\"source\":\"core/pattern-overrides\"}}," + "\"name\":"
                + name + "}} -->" + html + "<!-- /wp:" + type + " -->";
    }

    /** A {@code core/block} of {@code post} with its {@code content} attribute written as the JSON {@code content}. */
    private static String withContent(PostSnapshot post, String content) {
        return "<!-- wp:block {\"ref\":" + id(post) + ",\"content\":" + content + "} /-->";
    }

    private static String block(PostSnapshot post) {
        return "<!-- wp:block {\"ref\":" + id(post) + "} /-->";
    }

    private static String ref(String json) {
        return "<!-- wp:block {\"ref\":" + json + "} /-->";
    }

    private static long id(PostSnapshot post) {
        return post.id().value();
    }

    /** {@code n} written as a float with an exponent, {@code 1.234e3} for 1234. */
    private static String exponent(long n) {
        String digits = Long.toString(n);
        if (digits.length() == 1) {
            return digits + "e0";
        }
        return digits.charAt(0) + "." + digits.substring(1) + "e" + (digits.length() - 1);
    }

    /** An administrator of the main site. */
    private UserId administrator() throws Exception {
        UserProfile admin = fixtures.user("Synced Admin", Optional.empty());
        fixtures.member(PostFixtures.MAIN, admin.id(), "administrator");
        return admin.id();
    }

    private CoreRenders.Rendered render(String markup) {
        return render(Optional.empty(), markup);
    }

    /** WordPress's {@code do_blocks(markup)} as {@code viewer} (a visitor when empty), without a post. */
    private CoreRenders.Rendered render(Optional<UserId> viewer, String markup) {
        return CoreRenders.inRequest(scope -> {
            viewer.ifPresent(user -> Arc.container()
                    .instance(CurrentIdentityAssociation.class)
                    .get()
                    .setIdentity(identity(user)));
            StringBuilder out = new StringBuilder();
            for (Block block : WpBlocks.parse(markup)) {
                out.append(rendering.render(block, OptionalLong.empty()));
            }
            return out.toString();
        });
    }

    /** The identity a logged-in user's request has. */
    private static QuarkusSecurityIdentity identity(UserId user) {
        String subject = "user-" + user.value();
        return QuarkusSecurityIdentity.builder()
                .setPrincipal(new QuarkusPrincipal(subject))
                .addAttribute(QuarkWordPrincipal.ATTRIBUTE, new QuarkWordPrincipal(user, subject))
                .build();
    }

    /** Sets the main site's option through the save filters, put back as it was when the test ends. */
    private void option(String name, String value) throws Exception {
        List<String> row =
                Jdbc.firstRow(dataSource, "select value from qw_option where site_id = 1 and name = ?", name);
        undo.add(() -> {
            Jdbc.update(dataSource, "delete from qw_option where site_id = 1 and name = ?", name);
            if (row != null && !row.isEmpty()) {
                String json = TestDb.kind().equals("postgresql") ? "cast(? as json)" : "?";
                Jdbc.update(
                        dataSource,
                        "insert into qw_option (site_id, name, value, autoload) values (1, ?, " + json + ", true)",
                        name,
                        row.get(0));
            }
        });
        sites.call(PostFixtures.MAIN, () -> system.call(() -> options.set(name, TextNode.valueOf(value))));
    }
}
