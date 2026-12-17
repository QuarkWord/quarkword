package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.Arc;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocksrender.ShortcodeProvider;
import org.quarkword.blocksrender.TemplatePartFiles;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.core.UserId;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.lib.wpshortcode.ShortcodeHandler;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.QuarkWordPrincipal;
import org.quarkword.security.SystemIdentity;
import org.quarkword.security.UserProfile;
import org.quarkword.taxonomy.TermRef;
import org.quarkword.taxonomy.Terms;

/**
 * {@code core/template-part} from the database, on both databases, as WordPress 7.1.3 renders it on a classic theme
 * (its php runs, with the theme's name put in): the published part of the active theme, found by its sanitized slug,
 * in its area's tag with the block content filters and no {@code wpautop}; nothing for a part that is not published,
 * of another theme, or missing; the request's guard on {@code theme//slug} with the slug as written; the
 * {@code tagName} kept only when {@code tag_escape} keeps it; and a theme's file part through
 * {@link TemplatePartFiles}.
 */
class TemplatePartDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            TemplatePartDbTest.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class,
            Shortcodes.class,
            Files.class);

    private static final String P_OPEN = "<p class=\"wp-block-paragraph\">";
    private static final String DIV = "<div class=\"wp-block-template-part\">";
    private static final String HEADER = "<header class=\"wp-block-template-part\">";
    private static final String FOOTER = "<footer class=\"wp-block-template-part\">";

    @Inject
    PostFixtures fixtures;

    @Inject
    BlockRendering rendering;

    @Inject
    ThemeSupports theme;

    @Inject
    Files files;

    @Inject
    Terms terms;

    @Inject
    SiteScope sites;

    @Inject
    SystemIdentity system;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @AfterEach
    void cleanUp() throws Exception {
        files.answer(false);
        fixtures.cleanUp();
    }

    /** The {@code [qw_sc]} shortcode of the php run: {@code <b>sc</b>}. */
    @ApplicationScoped
    public static class Shortcodes implements ShortcodeProvider {

        @Override
        public Map<String, ShortcodeHandler> shortcodes() {
            return Map.of("qw_sc", (sc, ctx) -> "<b>sc</b>");
        }
    }

    /**
     * A theme engine's file parts: while answering, the active theme's part {@code from-file} and the part
     * {@code footer}, both of the footer area; every slug asked is recorded.
     */
    @Alternative
    @Priority(1)
    @ApplicationScoped
    public static class Files implements TemplatePartFiles {

        private final AtomicBoolean answering = new AtomicBoolean();
        private final List<String> asked = new CopyOnWriteArrayList<>();

        /** Answers from now on, or stops answering, and forgets what was asked. */
        public void answer(boolean value) {
            answering.set(value);
            asked.clear();
        }

        /** The {@code theme//slug} of every part asked since the last {@link #answer}. */
        public List<String> asked() {
            return List.copyOf(asked);
        }

        @Override
        public Optional<FilePart> find(String theme, String slug) {
            asked.add(theme + "//" + slug);
            if (!answering.get() || !(slug.equals("from-file") || slug.equals("footer"))) {
                return Optional.empty();
            }
            return Optional.of(
                    new FilePart("<!-- wp:paragraph --><p>file " + slug + "</p><!-- /wp:paragraph -->", "footer"));
        }
    }

    @Test
    void databasePart() throws Exception {
        // the block content filters: texturize, smilies and shortcodes, no wpautop; the area's tag
        part(
                "header",
                "header",
                "<!-- wp:paragraph --><p>\"Hi\" -- it's [qw_sc] :)</p><!-- /wp:paragraph -->"
                        + "\n\nline one\nline two");
        CoreRenders.Rendered html = render("<!-- wp:template-part {\"slug\":\"header\"} /-->");
        assertThat(html.html())
                .isEqualTo(HEADER + P_OPEN + "&#8220;Hi&#8221; &#8212; it&#8217;s <b>sc</b> \uD83D\uDE42</p>"
                        + "\n\nline one\nline two</header>");
        assertThat(styles(html)).containsExactly("wp-block-paragraph", "wp-block-template-part");
        // an empty published part writes its wrapper
        part("empty", null, "");
        CoreRenders.Rendered empty = render("[e]<!-- wp:template-part {\"slug\":\"empty\"} /-->[end]");
        assertThat(empty.html()).isEqualTo("[e]" + DIV + "</div>[end]");
        assertThat(styles(empty)).containsExactly("wp-block-template-part");
    }

    @Test
    void draftIgnored() throws Exception {
        // a draft, private, pending or trashed part is never used, for a visitor and for an administrator
        fixtures.templatePart(theme.stylesheet(), "d", "header", "<p>d</p>", "draft");
        fixtures.templatePart(theme.stylesheet(), "pr", "header", "<p>pr</p>", "private");
        fixtures.templatePart(theme.stylesheet(), "pe", "header", "<p>pe</p>", "pending");
        fixtures.trash(fixtures.templatePart(theme.stylesheet(), "tr", "header", "<p>tr</p>", "publish"));
        String markup = "[draft]" + tp("{\"slug\":\"d\"}") + "[private]" + tp("{\"slug\":\"pr\"}") + "[pending]"
                + tp("{\"slug\":\"pe\"}") + "[trash]" + tp("{\"slug\":\"tr\"}") + "[end]";
        for (Optional<UserId> viewer : List.of(Optional.<UserId>empty(), Optional.of(administrator()))) {
            CoreRenders.Rendered html = render(viewer, markup);
            assertThat(html.html()).isEqualTo("[draft][private][pending][trash][end]");
            assertThat(styles(html)).isEmpty();
        }
        // a draft part and a published part of another theme with the same slug: nothing
        fixtures.templatePart(theme.stylesheet(), "footer", "footer", "<p>draft</p>", "draft");
        fixtures.templatePart("twentytwentyfive", "footer", "footer", "<p>other theme</p>", "publish");
        assertThat(render(tp("{\"slug\":\"footer\"}") + "[end]").html()).isEqualTo("[end]");
    }

    @Test
    void refusals() throws Exception {
        // no slug, an unknown slug, a foreign theme, a traversal to a part that does not exist, an empty theme, an
        // empty slug and a slug that is no text: nothing; the area attribute is not read
        part("plain", null, par("p"));
        CoreRenders.Rendered html = render("[none]" + tp("") + "[unknown]" + tp("{\"slug\":\"nope\"}") + "[foreign]"
                + tp("{\"slug\":\"plain\",\"theme\":\"twentytwentyfive\"}") + "[traversal]"
                + tp("{\"slug\":\"../header\"}") + "[emptytheme]" + tp("{\"slug\":\"plain\",\"theme\":\"\"}")
                + "[emptyslug]" + tp("{\"slug\":\"\"}") + "[slug5]" + tp("{\"slug\":5}") + "[area]"
                + tp("{\"slug\":\"plain\",\"area\":\"header\"}") + "[end]");
        assertThat(html.html())
                .isEqualTo("[none][unknown][foreign][traversal][emptytheme][emptyslug][slug5][area]" + DIV + P_OPEN
                        + "p</p></div>[end]");
        // a refused part queues nothing
        assertThat(styles(render(tp("{\"slug\":\"nope\"}")))).isEmpty();
        // a published part stored only for another theme is not the active theme's
        fixtures.templatePart("twentytwentyfive", "elsewhere", "header", "<p>e</p>", "publish");
        assertThat(render(tp("{\"slug\":\"elsewhere\"}") + "[end]").html()).isEqualTo("[end]");
    }

    @Test
    void slugsAreSanitizedForTheQuery() throws Exception {
        // a part plain holding ../plain: ../plain, PLAIN, " plain " and Plain find it; pla%69n does not. The guard key
        // is the slug as written, so PLAIN renders its nested ../plain once more
        part("plain", null, par("p") + tp("{\"slug\":\"../plain\"}"));
        String once = DIV + P_OPEN + "p</p></div>";
        String twice = DIV + P_OPEN + "p</p>" + once + "</div>";
        assertThat(render("[a]" + tp("{\"slug\":\"../plain\"}") + "[b]" + tp("{\"slug\":\"PLAIN\"}") + "[c]"
                                + tp("{\"slug\":\" plain \"}") + "[d]" + tp("{\"slug\":\"pla%69n\"}") + "[e]"
                                + tp("{\"slug\":\"Plain\"}") + "[end]")
                        .html())
                .isEqualTo("[a]" + once + "[b]" + twice + "[c]" + twice + "[d][e]" + twice + "[end]");
    }

    @Test
    void moreSlugForms() throws Exception {
        part("plain", null, par("p"));
        part("plainx", null, par("px"));
        part("pl-ain", null, par("dash"));
        part("pl_ain", null, par("under"));
        part("cplain", null, par("cp"));
        part("aplain", null, par("ap"));
        part("0", null, par("zero"));
        assertThat(render("[a]" + tp("{\"slug\":\"a/plain\"}") + "[b]" + tp("{\"slug\":\"plain/\"}") + "[c]"
                                + tp("{\"slug\":\"./plain\"}") + "[d]" + tp("{\"slug\":\"plain..\"}") + "[e]"
                                + tp("{\"slug\":\"c:plain\"}") + "[f]" + tp("{\"slug\":\"plain\\\\x\"}") + "[g]"
                                + tp("{\"slug\":\"pl ain\"}") + "[h]" + tp("{\"slug\":\"pl_ain\"}") + "[zero]"
                                + tp("{\"slug\":\"0\"}") + "[end]")
                        .html())
                .isEqualTo("[a]" + DIV + P_OPEN + "ap</p></div>[b]" + DIV + P_OPEN + "p</p></div>[c]" + DIV + P_OPEN
                        + "p</p></div>[d]" + DIV + P_OPEN + "p</p></div>[e]" + DIV + P_OPEN + "cp</p></div>[f]" + DIV
                        + P_OPEN + "px</p></div>[g]" + DIV + P_OPEN + "dash</p></div>[h]" + DIV + P_OPEN
                        + "under</p></div>[zero]" + DIV + P_OPEN + "zero</p></div>[end]");
    }

    @Test
    void themeAndSlugCasts() throws Exception {
        // a theme that is no text is the active one; a text other than the stylesheet, exactly, names nothing
        part("plain", null, par("p"));
        String once = DIV + P_OPEN + "p</p></div>";
        String stylesheet = theme.stylesheet();
        assertThat(render("[int]" + tp("{\"slug\":\"plain\",\"theme\":5}") + "[null]"
                                + tp("{\"slug\":\"plain\",\"theme\":null}") + "[true]"
                                + tp("{\"slug\":\"plain\",\"theme\":true}") + "[list]"
                                + tp("{\"slug\":\"plain\",\"theme\":[\"" + stylesheet + "\"]}") + "[obj]"
                                + tp("{\"slug\":\"plain\",\"theme\":{\"a\":\"" + stylesheet + "\"}}") + "[upper]"
                                + tp("{\"slug\":\"plain\",\"theme\":\"" + stylesheet.toUpperCase() + "\"}") + "[space]"
                                + tp("{\"slug\":\"plain\",\"theme\":\" " + stylesheet + "\"}") + "[zero]"
                                + tp("{\"slug\":\"plain\",\"theme\":\"0\"}") + "[nul]"
                                + tp("{\"slug\":\"plain\",\"theme\":\"" + stylesheet + "\\u0000\"}") + "[end]")
                        .html())
                .isEqualTo("[int]" + once + "[null]" + once + "[true]" + once + "[list]" + once + "[obj]" + once
                        + "[upper][space][zero][nul][end]");
        // a slug that is no text names nothing; a NUL inside or at the end is dropped by the sanitizing
        assertThat(render("[true]" + tp("{\"slug\":true}") + "[list]" + tp("{\"slug\":[\"plain\"]}") + "[obj]"
                                + tp("{\"slug\":{\"a\":\"plain\"}}") + "[null]" + tp("{\"slug\":null}") + "[float]"
                                + tp("{\"slug\":1.5}") + "[in]" + tp("{\"slug\":\"pla\\u0000in\"}") + "[at]"
                                + tp("{\"slug\":\"plain\\u0000\"}") + "[end]")
                        .html())
                .isEqualTo("[true][list][obj][null][float][in]" + once + "[at]" + once + "[end]");
    }

    @Test
    void selfInclusion() throws Exception {
        // a part including itself shows its outer copy once, two levels down too; a ring a -> b -> a shows a, then b;
        // the same part again later in the request renders again
        part("loop", "footer", par("outer") + tp("{\"slug\":\"loop\"}"));
        part(
                "deep",
                null,
                par("deep") + "<!-- wp:group --><div class=\"wp-block-group\"><!-- wp:group -->"
                        + "<div class=\"wp-block-group\">" + tp("{\"slug\":\"deep\"}")
                        + "</div><!-- /wp:group --></div><!-- /wp:group -->");
        part("ring-a", null, par("a") + tp("{\"slug\":\"ring-b\"}"));
        part("ring-b", null, par("b") + tp("{\"slug\":\"ring-a\"}"));
        String group = "<div class=\"wp-block-group\"><div class=\"wp-block-group__inner-container is-layout-flow"
                + " wp-block-group-is-layout-flow\">";
        CoreRenders.Rendered html = render(tp("{\"slug\":\"loop\"}") + "[deep]" + tp("{\"slug\":\"deep\"}") + "[ring]"
                + tp("{\"slug\":\"ring-a\"}") + "[again]" + tp("{\"slug\":\"loop\"}"));
        assertThat(html.html())
                .isEqualTo(FOOTER + P_OPEN + "outer</p></footer>[deep]" + DIV + P_OPEN + "deep</p>" + group + group
                        + "</div></div></div></div></div>[ring]" + DIV + P_OPEN + "a</p>" + DIV + P_OPEN
                        + "b</p></div></div>[again]" + FOOTER + P_OPEN + "outer</p></footer>");
        assertThat(styles(html)).containsExactly("wp-block-paragraph", "wp-block-template-part", "wp-block-group");
        // the guard key is the slug as written: PLAIN holding plain renders plain once more inside
        part("plain", null, par("p") + tp("{\"slug\":\"plain\"}"));
        assertThat(render(tp("{\"slug\":\"PLAIN\"}") + "[x]" + tp("{\"slug\":\"plain\"}"))
                        .html())
                .isEqualTo(
                        DIV + P_OPEN + "p</p>" + DIV + P_OPEN + "p</p></div></div>[x]" + DIV + P_OPEN + "p</p></div>");
    }

    @Test
    void areasAndTags() throws Exception {
        // the area's tag; an unknown area is uncategorized
        part("plain", null, "<p>p</p>");
        part("weird", "sidebar", "<p>w</p>");
        part("hd", "header", "<p>h</p>");
        part("ft", "footer", "<p>f</p>");
        part("ov", "navigation-overlay", "<p>o</p>");
        part("un", "uncategorized", "<p>u</p>");
        assertThat(render("[none]" + tp("{\"slug\":\"plain\"}") + "[sidebar]" + tp("{\"slug\":\"weird\"}")
                                + "[header]" + tp("{\"slug\":\"hd\"}") + "[footer]" + tp("{\"slug\":\"ft\"}")
                                + "[overlay]" + tp("{\"slug\":\"ov\"}") + "[uncat]" + tp("{\"slug\":\"un\"}") + "[end]")
                        .html())
                .isEqualTo("[none]" + DIV + "<p>p</p></div>[sidebar]" + DIV + "<p>w</p></div>[header]" + HEADER
                        + "<p>h</p></header>[footer]" + FOOTER + "<p>f</p></footer>[overlay]" + DIV
                        + "<p>o</p></div>[uncat]" + DIV + "<p>u</p></div>[end]");
        // a part with two area terms takes the first by name: footer before header
        PostSnapshot two = fixtures.templatePart(theme.stylesheet(), "two", "header", "<p>t</p>", "publish");
        sites.call(
                PostFixtures.MAIN,
                () -> system.call(() ->
                        terms.setPostTerms(two.id(), "wp_template_part_area", List.of(TermRef.name("footer")), true)));
        assertThat(render(tp("{\"slug\":\"two\"}")).html()).isEqualTo(FOOTER + "<p>t</p></footer>");
        // the tagName is kept only when tag_escape keeps it; a script tag is mirrored
        String[][] tags = {
            {"\"section\"", "section"},
            {"\"h<1\"", "header"},
            {"\"H2\"", "header"},
            {"\"script\"", "script"},
            {"\"\"", "header"},
            {"\"0\"", "header"},
            {"\"img src=x\"", "header"},
            {"\"div\\u0000\"", "header"},
            {"\"my-tag:x_1\"", "my-tag:x_1"},
            {"\" section\"", "header"},
            {"\"Section\"", "header"},
            {"5", "header"},
            {"true", "header"},
            {"[\"div\"]", "header"}
        };
        for (String[] tag : tags) {
            assertThat(render(tp("{\"slug\":\"hd\",\"tagName\":" + tag[0] + "}"))
                            .html())
                    .as("tagName %s", tag[0])
                    .isEqualTo("<" + tag[1] + " class=\"wp-block-template-part\"><p>h</p></" + tag[1] + ">");
        }
        assertThat(render("[H2]" + tp("{\"slug\":\"plain\",\"tagName\":\"H2\"}") + "[empty]"
                                + tp("{\"slug\":\"plain\",\"tagName\":\"\"}") + "[img]"
                                + tp("{\"slug\":\"plain\",\"tagName\":\"img src=x\"}") + "[end]")
                        .html())
                .isEqualTo("[H2]" + DIV + "<p>p</p></div>[empty]" + DIV + "<p>p</p></div>[img]" + DIV
                        + "<p>p</p></div>[end]");
        // the wrapper: a class name, no anchor and no colour support
        assertThat(render(tp("{\"slug\":\"hd\",\"className\":\"x\",\"anchor\":\"top\",\"style\":{\"color\":"
                                + "{\"text\":\"#123456\"}}}"))
                        .html())
                .isEqualTo("<header class=\"x wp-block-template-part\"><p>h</p></header>");
    }

    @Test
    void cdataReplaced() throws Exception {
        // stored as an import or a user with unfiltered_html may store it
        PostSnapshot cdata = fixtures.templatePart(theme.stylesheet(), "cdata", null, "x", "publish");
        assertThat(Jdbc.update(
                        dataSource,
                        "update qw_post set content = ? where id = ?",
                        "<!-- wp:html --><script>//<![CDATA[ x ]]></script><!-- /wp:html --><p>a ]]> b</p>",
                        cdata.id().value()))
                .isEqualTo(1);
        CoreRenders.Rendered html = render(tp("{\"slug\":\"cdata\"}"));
        assertThat(html.html()).isEqualTo(DIV + "<script>//<![CDATA[ x ]]&gt;</script><p>a ]]&gt; b</p></div>");
        assertThat(styles(html)).containsExactly("wp-block-html", "wp-block-template-part");
    }

    /**
     * The known difference D76: a part only a theme file holds renders nothing, where WordPress renders the file's
     * blocks. Pins QuarkWord's output.
     */
    @Test
    void filePartAbsent() throws Exception {
        // a part only a theme file holds renders nothing while no theme engine answers
        assertThat(render("[f]" + tp("{\"slug\":\"from-file\"}") + "[end]").html())
                .isEqualTo("[f][end]");
        // once one answers, the file renders in its area; a database part wins over the file of the same slug
        files.answer(true);
        part("footer", "footer", "<p>db footer</p>");
        CoreRenders.Rendered html =
                render("[f]" + tp("{\"slug\":\"from-file\"}") + "[db]" + tp("{\"slug\":\"footer\"}") + "[end]");
        assertThat(html.html())
                .as("asked %s", files.asked())
                .isEqualTo("[f]" + FOOTER + P_OPEN + "file from-file</p></footer>[db]" + FOOTER
                        + "<p>db footer</p></footer>[end]");
        assertThat(styles(html)).containsExactly("wp-block-paragraph", "wp-block-template-part");
        // the file lookup is asked only for a slug that is not empty and passes validate_file
        files.answer(true);
        render(tp("{\"slug\":\"../from-file\"}")
                + tp("{\"slug\":\"a/../b\"}")
                + tp("{\"slug\":\"c:x\"}")
                + tp("{\"slug\":\"\"}")
                + tp("{\"slug\":\"x/..\"}")
                + tp("{\"slug\":\"..\\\\x\"}")
                + tp("{\"slug\":\"....//\"}"));
        assertThat(files.asked()).containsExactly(theme.stylesheet() + "//x/..", theme.stylesheet() + "//....//");
    }

    private static String par(String text) {
        return "<!-- wp:paragraph --><p>" + text + "</p><!-- /wp:paragraph -->";
    }

    /** The styles queued, without the content tags' {@code wp-img-auto-sizes-contain} (D6). */
    private static List<String> styles(CoreRenders.Rendered html) {
        return html.styles().stream()
                .filter(handle -> !handle.equals("wp-img-auto-sizes-contain"))
                .toList();
    }

    private void part(String slug, String area, String content) throws Exception {
        fixtures.templatePart(theme.stylesheet(), slug, area, content, "publish");
    }

    private static String tp(String attributes) {
        return "<!-- wp:template-part " + attributes + " /-->";
    }

    private UserId administrator() throws Exception {
        UserProfile admin = fixtures.user("Part Admin", Optional.empty());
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
}
