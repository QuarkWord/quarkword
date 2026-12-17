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
import java.util.List;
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
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.QuarkWordPrincipal;
import org.quarkword.security.SystemIdentity;
import org.quarkword.security.UserProfile;

/**
 * {@code core/block}, synced patterns, on both databases, as WordPress 7.1.3 renders them (its php runs): the
 * published pattern's blocks in place of the block with no wrapper, nothing for a pattern that is not published or a
 * post of another type, whoever views, the request's guard on the {@code ref}, and the content steps.
 */
class SyncedPatternDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            SyncedPatternDbTest.class,
            CoreRenders.class,
            TestMainQueries.class,
            SitePatterns.class,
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
    void boundParagraphKeepsSavedText() throws Exception {
        // WordPress replaces the bound paragraph's text with the block's override ("Over <b>ridden</b>"); block
        // bindings are not processed yet, so the saved text shows (blocks-render D50)
        PostSnapshot bound = fixtures.syncedPattern(BOUND, "publish", "");
        String markup = "<!-- wp:block {\"ref\":" + id(bound)
                + ",\"content\":{\"Greeting\":{\"content\":\"Over <b>ridden</b>\"}}} /-->"
                + "<!-- wp:block {\"ref\":" + id(bound) + "} /-->";
        assertThat(render(markup).html()).isEqualTo(P_OPEN + "Original</p>" + P_OPEN + "Original</p>");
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
