package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.test.QuarkusExtensionTest;
import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.vertx.http.runtime.CurrentVertxRequest;
import io.vertx.core.http.HttpServerRequest;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import org.jboss.shrinkwrap.api.asset.ByteArrayAsset;
import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.StyleRegistry;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.coreblocks.runtime.CoreStyleRegistry;
import org.quarkword.front.FrontAnswer;
import org.quarkword.front.FrontRenderer;
import org.quarkword.front.FrontRequest;
import org.quarkword.front.Viewer;
import org.quarkword.media.Media;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.media.Upload;
import org.quarkword.multisite.NewSite;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.posts.PostType;
import org.quarkword.security.QuarkWordPrincipal;
import org.quarkword.security.SystemIdentity;
import org.quarkword.taxonomy.Taxonomy;
import org.quarkword.theme.BlockTemplate;
import org.quarkword.theme.BlockTemplateHtml;
import org.quarkword.theme.BlockTemplates;
import org.quarkword.theme.ResolvedTemplate;
import org.quarkword.theme.TemplateResolver;

/**
 * The markup of WordPress 7.1.3's block canvas for a block template ({@code get_the_block_template_html}), on both
 * databases. Each expected value is what WordPress printed for the same template text, theme files, rows and request,
 * the host and ids written as this test's own: the template pass (shortcodes, blocks in the shown post's loop,
 * texturize, smilies, image attributes of the {@code template} context, {@code ]]>}), the {@code wp-site-blocks}
 * wrapper, the skip link, the empty-template alert, the heading of a canvas with no template, and the titles WordPress
 * derives for stored templates.
 *
 * <p>Pages are real front-end requests of sites with {@code /%year%/%monthnum%/%day%/%postname%/} permalinks, answered
 * by a probe renderer: it renders the template the resolver settles on, or a template text the request names in a
 * header (as WordPress's {@code get_the_block_template_html} renders the current template's text), for a viewer the
 * request names; it answers the markup and the queued style handles.
 *
 * <p>The application holds {@code qwcanvas} (a block theme), {@code qwhybrid}, {@code qwhybridkid} with empty
 * {@code templates/single.html} and {@code templates/404.html}, and {@code qwbytekid}, a child of {@code qwhybrid}
 * whose {@code templates/single.html} holds a byte that is not UTF-8.
 */
class BlockTemplateHtmlDbTest {

    static final String JAR_THEMES = "src/test/resources/jar-themes/";
    static final String THEMES = "META-INF/quarkword/themes/";
    static final String SINGLE = "/2026/01/05/first-post/";
    static final String LINK = "<a class=\"skip-link screen-reader-text\" id=\"wp-skip-link\" href=\"";
    static final String ALERT_TEXT =
            "<p>This page is blank because the template is empty. You can reset or customize it"
                    + " in the Site Editor.</p>";

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    BlockTemplateHtmlDbTest::themes,
                    BlockTemplateHtmlDbTest.class,
                    Bounded.class,
                    Jdbc.class,
                    RawHttp.class,
                    ProbeRenderer.class,
                    AlertStyleRegistered.class,
                    GenreTaxonomy.class,
                    PostFirstType.class,
                    AType.class,
                    AbType.class)
            .overrideConfigKey("quarkword.theme.default", "qwcanvas");

    /** The themes: {@code qwcanvas} and {@code qwhybrid} copied whole, and the two children of {@code qwhybrid}. */
    static void themes(JavaArchive jar) {
        for (String theme : List.of("qwcanvas", "qwhybrid")) {
            Path root = Path.of(JAR_THEMES + theme);
            try (Stream<Path> files = Files.walk(root)) {
                files.filter(Files::isRegularFile)
                        .forEach(
                                file -> jar.addAsResource(file.toFile(), THEMES + theme + "/" + root.relativize(file)));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        jar.addAsResource(Path.of(JAR_THEMES + "qwhybridkid/style.css").toFile(), THEMES + "qwhybridkid/style.css");
        jar.addAsResource(new StringAsset(""), THEMES + "qwhybridkid/templates/single.html");
        jar.addAsResource(new StringAsset(""), THEMES + "qwhybridkid/templates/404.html");
        jar.addAsResource(
                new StringAsset("/*\nTheme Name: QW Byte Kid\nTemplate: qwhybrid\nVersion: 1.0\n*/\n"),
                THEMES + "qwbytekid/style.css");
        byte[] latin1 =
                "<!-- wp:paragraph --><p>caf\u00e9</p><!-- /wp:paragraph -->\n".getBytes(StandardCharsets.ISO_8859_1);
        jar.addAsResource(new ByteArrayAsset(latin1), THEMES + "qwbytekid/templates/single.html");
    }

    /** A taxonomy on posts whose singular name is {@code Genre}. */
    @Taxonomy(key = "genre", objectTypes = "post", singularName = "Genre")
    static final class GenreTaxonomy {}

    /** A type whose name starts with another type's name and a hyphen. */
    @PostType(key = "post-first", singularName = "PF", publicly = true, rewrite = false)
    static final class PostFirstType {}

    @PostType(key = "a", singularName = "A", publicly = true, rewrite = false)
    static final class AType {}

    @PostType(key = "a-b", singularName = "AB", publicly = true, rewrite = false)
    static final class AbType {}

    /**
     * The style registry of the core blocks module, which also knows the empty-template alert's handle, as WordPress
     * registers it; the core style data does not list that handle.
     */
    @Alternative
    @Priority(1)
    @Singleton
    public static class AlertStyleRegistered implements StyleRegistry {

        @Inject
        CoreStyleRegistry core;

        @Override
        public boolean registered(String handle) {
            return handle.equals("wp-empty-template-alert") || core.registered(handle);
        }

        @Override
        public List<String> dependencies(String handle) {
            return core.dependencies(handle);
        }
    }

    /**
     * Renders a front-end page as the block canvas renders its template: the template the resolver settles on (the
     * canvas with no template when there is none), or the template text of the {@code x-probe-template} header with
     * the id of {@code x-probe-id} (both Base64), for the viewer {@code x-probe-user} names (a visitor without it).
     * The answer carries the queued style handles in {@code x-probe-styles}.
     * It takes the place of the theme module's page renderer.
     */
    @Alternative
    @Priority(1)
    @ApplicationScoped
    public static class ProbeRenderer implements FrontRenderer {

        @Inject
        TemplateResolver resolver;

        @Inject
        BlockTemplateHtml html;

        @Inject
        BlockRenders renders;

        @Inject
        CurrentVertxRequest current;

        @Override
        public FrontAnswer render(FrontRequest request, Viewer viewer, PasswordState password) {
            HttpServerRequest http = current.getCurrent().request();
            Viewer who = viewerOf(http.getHeader("x-probe-user"));
            String text = http.getHeader("x-probe-template");
            String body;
            if (text != null) {
                String content = decode(text);
                BlockTemplate probe = new BlockTemplate(
                        decode(http.getHeader("x-probe-id")),
                        "qwcanvas",
                        "probe",
                        BlockTemplate.CUSTOM,
                        Optional.empty(),
                        false,
                        true,
                        "probe",
                        List.of(),
                        content,
                        Optional.empty());
                body = html.html(new ResolvedTemplate.Block("index", probe, content, false), request, who);
            } else {
                body = switch (resolver.resolve(request, who)) {
                    case ResolvedTemplate.Block block -> html.html(block, request, who);
                    case ResolvedTemplate.Canvas canvas -> html.noTemplate(who);
                    default -> "not a block template";
                };
            }
            String styles = String.join(" ", renders.scope().assets().styles());
            return new FrontAnswer(
                    request.status(), Map.of("x-probe-styles", List.of(styles)), body.getBytes(StandardCharsets.UTF_8));
        }

        private static String decode(String base64) {
            return new String(Base64.getDecoder().decode(base64), StandardCharsets.UTF_8);
        }

        private static Viewer viewerOf(String user) {
            if (user == null || user.isEmpty()) {
                return Viewer.anonymous();
            }
            long id = Long.parseLong(user);
            String subject = "user-" + id;
            return new Viewer(
                    Optional.of(UserId.of(id)),
                    QuarkusSecurityIdentity.builder()
                            .setPrincipal(new QuarkusPrincipal(subject))
                            .addAttribute(QuarkWordPrincipal.ATTRIBUTE, new QuarkWordPrincipal(UserId.of(id), subject))
                            .build());
        }
    }

    @TestHTTPResource("/")
    URL server;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    Sites sites;

    @Inject
    SiteScope scope;

    @Inject
    OptionWrites options;

    @Inject
    SystemIdentity system;

    @Inject
    Media media;

    @Inject
    BlockTemplates templates;

    @Inject
    BlockTemplateHtml html;

    @Test
    void pipelineAsWordPress() throws Exception {
        Site site = site("qwcanvas", "qwcanvas");
        // a caption shortcode in the template's own text, texturized quotes, smilies and ]]>
        assertThat(site.probe(
                        "<main>\"Hi\" -- it's 1990's... :) ;-) ]]> [caption id=\"x\" width=\"10\"]<img src=\"a.png\""
                                + " width=\"10\" height=\"10\"> cap[/caption] <code>\"raw\" --</code></main>"))
                .isEqualTo(LINK + "#wp--skip-link--target\">Skip to content</a><div class=\"wp-site-blocks\"><main"
                        + " id=\"wp--skip-link--target\">&#8220;Hi&#8221; &#8212; it&#8217;s 1990&#8217;s&#8230;"
                        + " \uD83D\uDE42 \uD83D\uDE09 ]]&gt; <figure id=\"x\" aria-describedby=\"caption-x\""
                        + " style=\"width: 10px\" class=\"wp-caption alignnone\"><img src=\"a.png\" width=\"10\""
                        + " height=\"10\"><figcaption id=\"caption-x\" class=\"wp-caption-text\">cap</figcaption>"
                        + "</figure> <code>\"raw\" --</code></main></div>");
        assertThat(site.probe("<p>:) x</p>")).isEqualTo("<div class=\"wp-site-blocks\"><p>\uD83D\uDE42 x</p></div>");
        site.option("use_smilies", TextNode.valueOf("0"));
        assertThat(site.probe("<p>:) x</p>")).isEqualTo("<div class=\"wp-site-blocks\"><p>:) x</p></div>");
    }

    @Test
    void singularLoop() throws Exception {
        Site site = site("qwcanvas", "qwcanvas");
        String title = "<div class=\"wp-site-blocks\"><h2 class=\"wp-block-post-title\">First post</h2></div>";
        assertThat(site.probe("<!-- wp:post-title /-->")).isEqualTo(title);
        assertThat(site.probe(SINGLE, "<!-- wp:post-title /-->", "other//single", 0))
                .isEqualTo(title);
        // a list page sets up no loop: the title is the global post's, the first post of the list
        assertThat(site.probe("/", "<!-- wp:post-title /-->", "qwcanvas//probe", 0))
                .isEqualTo("<div class=\"wp-site-blocks\"><h2 class=\"wp-block-post-title\">Protected: Secret</h2>"
                        + "</div>");
        assertThat(site.probe("/about/", "<!-- wp:post-title /-->", "qwcanvas//probe", 0))
                .isEqualTo("<div class=\"wp-site-blocks\"><h2 class=\"wp-block-post-title\">About</h2></div>");
        // inside the loop the featured image takes the request's high priority; outside the loop it is lazy
        String u = site.uploads;
        String image = "<figure class=\"wp-block-post-featured-image\"><img width=\"1200\" height=\"800\" src=\"" + u
                + "sunset.png\" class=\"attachment-post-thumbnail size-post-thumbnail wp-post-image\" alt=\"A sunset\""
                + " style=\"object-fit:cover;\" decoding=\"async\" ";
        String srcset = "srcset=\"" + u + "sunset.png 1200w, " + u + "sunset-300x200.png 300w, " + u
                + "sunset-1024x683.png 1024w, " + u + "sunset-768x512.png 768w\" ";
        assertThat(site.probe("<!-- wp:post-featured-image /-->"))
                .isEqualTo("<div class=\"wp-site-blocks\">" + image + "fetchpriority=\"high\" " + srcset
                        + "sizes=\"(max-width: 1200px) 100vw, 1200px\" /></figure></div>");
        String lazy = "<div class=\"wp-site-blocks\">" + image + "loading=\"lazy\" " + srcset
                + "sizes=\"auto, (max-width: 1200px) 100vw, 1200px\" /></figure></div>";
        assertThat(site.probe(SINGLE, "<!-- wp:post-featured-image /-->", "other//single", 0))
                .isEqualTo(lazy);
        // a list whose main query holds one post is not singular: no loop
        site.assign(site.first, site.term("category", "News", "news"));
        assertThat(site.probe("/category/news/", "<!-- wp:post-featured-image /-->", "qwcanvas//probe", 0))
                .isEqualTo(lazy);
    }

    @Test
    void templateContextImages() throws Exception {
        Site site = site("qwcanvas", "qwcanvas");
        String u = site.uploads;
        String raw =
                "<img src=\"" + u + "sunset.png\" width=\"1200\" height=\"800\" class=\"wp-image-" + site.image + "\">";
        String done = "<img src=\"" + u + "sunset.png\" width=\"1200\" height=\"800\" class=\"wp-image-" + site.image
                + "\" srcset=\"" + u + "sunset.png 1200w, " + u + "sunset-300x200.png 300w, " + u
                + "sunset-1024x683.png 1024w, " + u + "sunset-768x512.png 768w\" sizes=\"(max-width: 1200px) 100vw,"
                + " 1200px\" />";
        assertThat(site.probe("<main>" + raw.repeat(4) + "</main>"))
                .isEqualTo(LINK + "#wp--skip-link--target\">Skip to content</a><div class=\"wp-site-blocks\"><main"
                        + " id=\"wp--skip-link--target\">" + done.repeat(4) + "</main></div>");
    }

    @Test
    void wrapperAndSkipLink() throws Exception {
        Site site = site("qwcanvas", "qwcanvas");
        String wrapper = "<div class=\"wp-site-blocks\">";
        // an id the main has is kept and used
        assertThat(site.probe("<main id=\"content\" class=\"wp-block-group\"><p>x</p></main>"))
                .isEqualTo(LINK + "#content\">Skip to content</a>" + wrapper
                        + "<main id=\"content\" class=\"wp-block-group\"><p>x</p></main></div>");
        assertThat(site.probe("<!-- wp:paragraph --><p>no main</p><!-- /wp:paragraph -->"))
                .isEqualTo(wrapper + "<p class=\"wp-block-paragraph\">no main</p></div>");
        assertThat(site.probe("<main id=\"\">a</main>"))
                .isEqualTo(LINK + "#wp--skip-link--target\">Skip to content</a>" + wrapper
                        + "<main id=\"wp--skip-link--target\">a</main></div>");
        assertThat(site.probe("<MAIN Class=x>b</MAIN><main>c</main>"))
                .isEqualTo(LINK + "#wp--skip-link--target\">Skip to content</a>" + wrapper
                        + "<MAIN id=\"wp--skip-link--target\" Class=x>b</MAIN><main>c</main></div>");
        // the fragment as esc_url writes it
        assertThat(site.probe("<main id=\"a b&quot;c&amp;d \u00e9\">x</main>"))
                .isEqualTo(LINK + "#a%20bc&#038;d%20\u00e9\">Skip to content</a>" + wrapper
                        + "<main id=\"a b&quot;c&amp;d \u00e9\">x</main></div>");
        assertThat(site.probe("<main id=\"#x\">y</main>"))
                .isEqualTo(LINK + "##x\">Skip to content</a>" + wrapper + "<main id=\"#x\">y</main></div>");
        assertThat(site.probe("<main id=\"javascript:alert(1)\">z</main>"))
                .isEqualTo(
                        LINK + "\">Skip to content</a>" + wrapper + "<main id=\"javascript:alert(1)\">z</main></div>");
        // white space alone is wrapped
        assertThat(site.probe(" ")).isEqualTo(wrapper + " </div>");
        assertThat(site.probe("\n")).isEqualTo(wrapper + "\n</div>");
        // the theme's single template: the link before the wrapper, the id on its main group
        String page = site.page(SINGLE, 0).text();
        assertThat(page)
                .startsWith(LINK + "#wp--skip-link--target\">Skip to content</a>" + wrapper
                        + "<header class=\"wp-block-template-part\"><h1 class=\"wp-block-site-title\"><a href=\""
                        + site.home + "\" target=\"_self\" rel=\"home\">Test</a></h1>\n</header>\n\n<main"
                        + " id=\"wp--skip-link--target\" class=\"wp-block-group")
                .endsWith("</main>\n\n<footer class=\"wp-block-template-part\"><p class=\"wp-block-site-tagline\">"
                        + "Just another test site</p>\n</footer>\n</div>");
    }

    @Test
    void emptyAndMissing() throws Exception {
        Site site = site("qwcanvas", "qwcanvas");
        assertThat(site.probe("")).isEmpty();
        assertThat(site.probe("0")).isEmpty();
        assertThat(site.probe(SINGLE, "", "qwcanvas//probe", site.admin))
                .isEqualTo("<h1>No matching template found</h1>");
        assertThat(site.probe(SINGLE, "0", "qwcanvas//probe", site.admin))
                .isEqualTo("<h1>No matching template found</h1>");
        assertThat(html.noTemplate(Viewer.anonymous())).isEmpty();
        assertThat(html.noTemplate(null)).isEmpty();
        assertThat(html.noTemplate(viewer(site.admin))).isEqualTo("<h1>No matching template found</h1>");
        // an empty stored template without a theme file shows a visitor nothing at all
        site.row("single-post", "", "single-post", "");
        RawHttp.Answer visitor = site.page(SINGLE, 0);
        assertThat(visitor.text()).isEmpty();
        assertThat(styles(visitor)).isEmpty();
    }

    @Test
    void emptyTemplateAlert() throws Exception {
        Site site = site("qwcanvas", "qwcanvas");
        site.row("single", "", "single", "");
        RawHttp.Answer admin = site.page(SINGLE, site.admin);
        assertThat(admin.text())
                .isEqualTo(alert(
                        "single",
                        site.home + "/wp-admin/site-editor.php?p=/wp_template/qwcanvas%2F%2Fsingle"
                                + "&#038;canvas=edit"));
        // queued before anything the page renders
        assertThat(styles(admin)).startsWith("wp-empty-template-alert ");
        assertThat(site.page(SINGLE, site.subscriber).text()).isEqualTo(alert("single", ""));

        Site zero = site("qwcanvas", "qwcanvas");
        zero.row("single-post", "0", "single-post", "");
        assertThat(zero.page(SINGLE, zero.admin).text())
                .isEqualTo(
                        alert(
                                "single-post",
                                zero.home
                                        + "/wp-admin/site-editor.php?p=/wp_template/qwcanvas%2F%2Fsingle-post&#038;canvas=edit"));

        // an empty template file: the link edits the page's global post, when there is one the viewer may edit
        Site kid = site("qwhybridkid", "qwhybrid");
        assertThat(kid.page(SINGLE, kid.admin).text())
                .isEqualTo(alert(
                        "Single Posts",
                        kid.home + "/wp-admin/post.php?post=" + kid.first.value() + "&#038;action=edit"));
        assertThat(kid.page("/nope/", kid.admin).text()).isEqualTo(alert("Page: 404", ""));
        assertThat(kid.page(SINGLE, kid.subscriber).text()).isEqualTo(alert("Single Posts", ""));
        RawHttp.Answer visitor = kid.page(SINGLE, 0);
        assertThat(visitor.text()).isEmpty();
        assertThat(styles(visitor)).isEmpty();
    }

    @Test
    void derivedTitles() throws Exception {
        Site site = site("qwcanvas", "qwcanvas");
        long jane = site.user("author", "Jane Doe", "jane");
        // only a user of the site who can edit posts is an author
        site.user("subscriber", "Sub Name", "subby");
        site.user("contributor", "Conny Name", "conny");
        site("qwcanvas", "qwcanvas").user("author", "Else Where", "elsewhere");
        site.assignAuthor(site.first, jane);
        long news = site.term("category", "News", "news");
        long featured = site.term("post_tag", "Featured", "featured");
        // the name as WordPress stores it
        site.term("genre", "Sci-Fi &amp; more", "scifi");
        site.post("page", "team", "Team", "2026-01-04T10:00:00Z", "", Optional.of(site.about));
        site.post("post", "drafty", "Drafty", "2026-01-08T09:00:00Z", "", Optional.empty(), "draft");
        site.post("post", "notitle", "", "2026-01-08T09:00:00Z", "", Optional.empty());
        site.post("post-first", "post", "PF post", "2026-01-08T09:00:00Z", "", Optional.empty());
        site.post("a", "b-c", "A item", "2026-01-08T09:00:00Z", "", Optional.empty());
        site.post("a-b", "c", "AB item", "2026-01-08T09:00:00Z", "", Optional.empty());

        Map<String, String> expected = new LinkedHashMap<>();
        expected.put("single-post-first-post", "Post: First post");
        expected.put("single-page-about", "Page: About");
        expected.put("single-post-secret", "Post: Secret");
        expected.put("single-post-" + site.first.value(), "Not found: Post (" + site.first.value() + ")");
        expected.put("single-post-sunset", "Not found: Post (sunset)");
        expected.put("single-attachment-sunset", "Not found: Media (sunset)");
        expected.put("single-post-drafty", "Not found: Post (drafty)");
        expected.put("single-post-notitle", "Post: ");
        expected.put("page-about", "Page: About");
        expected.put("page-team", "Page: Team");
        expected.put("page-about-team", "Not found: Page (about-team)");
        expected.put("page-" + site.about.value(), "Not found: Page (" + site.about.value() + ")");
        expected.put("page-nosuch", "Not found: Page (nosuch)");
        expected.put("author-jane", "Author: Jane Doe");
        expected.put("author-" + jane, "Deleted author: " + jane);
        expected.put("author-nosuch", "Deleted author: nosuch");
        expected.put("author-subby", "Deleted author: subby");
        expected.put("author-conny", "Author: Conny Name");
        expected.put("author-elsewhere", "Deleted author: elsewhere");
        expected.put("category-news", "Category: News");
        expected.put("category-" + news, "Not found: Category (" + news + ")");
        expected.put("category-nosuch", "Not found: Category (nosuch)");
        expected.put("tag-featured", "Tag: Featured");
        expected.put("tag-" + featured, "Not found: Tag (" + featured + ")");
        expected.put("taxonomy-category-news", "Category: News");
        expected.put("taxonomy-post_tag-featured", "Tag: Featured");
        expected.put("taxonomy-genre-scifi", "Genre: Sci-Fi &amp; more");
        expected.put("taxonomy-genre-nosuch", "Not found: Genre (nosuch)");
        // with several types matching, the first whose post is found wins, else the last one names the post
        expected.put("single-a-b-c", "A: A item");
        expected.put("single-post-first-x", "Not found: PF (x)");
        // not derived: no object part, or an unknown type or taxonomy
        for (String kept : List.of(
                "single",
                "single-post",
                "single-nosuch",
                "single-book-x",
                "page",
                "author",
                "category",
                "tag",
                "taxonomy-genre",
                "taxonomy-nosuch-scifi",
                "custom-x")) {
            expected.put(kept, null);
        }

        // titled "" and titled the slug, without an excerpt
        for (boolean slugTitle : List.of(false, true)) {
            List<PostId> made = new ArrayList<>();
            for (String slug : expected.keySet()) {
                made.add(site.row(slug, "x", slugTitle ? slug : "", ""));
            }
            Map<String, String> titles = site.titles(new ArrayList<>(expected.keySet()));
            for (Map.Entry<String, String> entry : expected.entrySet()) {
                String want = entry.getValue() != null ? entry.getValue() : slugTitle ? entry.getKey() : "";
                assertThat(titles.get(entry.getKey()))
                        .as("%s titled %s", entry.getKey(), slugTitle ? "the slug" : "nothing")
                        .isEqualTo(want);
            }
            made.forEach(site::delete);
        }
        // an excerpt keeps the stored title; "0" is empty as PHP reads it
        site.row("page-about", "x", "", "An excerpt");
        site.row("author-jane", "x", "author-jane", "An excerpt");
        site.row("category-news", "x", "", " ");
        site.row("tag-featured", "x", "0", "");
        site.row("taxonomy-category-news", "x", "", "0");
        site.row("single-post-first-post", "x", "Single-Post-First-Post", "");
        Map<String, String> titles = site.titles(List.of(
                "page-about",
                "author-jane",
                "category-news",
                "tag-featured",
                "taxonomy-category-news",
                "single-post-first-post"));
        assertThat(titles)
                .containsEntry("page-about", "")
                .containsEntry("author-jane", "author-jane")
                .containsEntry("category-news", "")
                .containsEntry("tag-featured", "Tag: Featured")
                .containsEntry("taxonomy-category-news", "Category: News")
                .containsEntry("single-post-first-post", "Single-Post-First-Post");
    }

    @Test
    void rawFileTextIsUtf8() throws Exception {
        // WordPress prints the file's Latin-1 byte as it is; QuarkWord reads theme files as UTF-8
        Site site = site("qwbytekid", "qwhybrid");
        site.row("single", "", "single", "");
        assertThat(site.page(SINGLE, 0).text())
                .isEqualTo("<div class=\"wp-site-blocks\"><p class=\"wp-block-paragraph\">caf\uFFFD</p>\n</div>");
    }

    @Test
    void hostileIdsAndTitles() throws Exception {
        Site site = site("qwcanvas", "qwcanvas");
        String wrapper = "<div class=\"wp-site-blocks\">";
        Map<String, String> cases = new LinkedHashMap<>();
        cases.put(
                "<main id=\"&quot;&gt;&lt;script&gt;x&lt;/script&gt;\">a</main>",
                LINK + "#scriptx/script\">Skip to content</a>" + wrapper
                        + "<main id=\"&quot;&gt;&lt;script&gt;x&lt;/script&gt;\">a</main></div>");
        cases.put(
                "<main id=\" \">b</main>",
                LINK + "#%20\">Skip to content</a>" + wrapper + "<main id=\" \">b</main></div>");
        cases.put(
                "<main id='a\"b'>c</main>",
                LINK + "#ab\">Skip to content</a>" + wrapper + "<main id='a\"b'>c</main></div>");
        cases.put(
                "<main id=\"x\" id=\"y\">d</main>",
                LINK + "#x\">Skip to content</a>" + wrapper + "<main id=\"x\" id=\"y\">d</main></div>");
        cases.put(
                "<div class=\"wp-site-blocks\"><main>e</main></div>",
                LINK + "#wp--skip-link--target\">Skip to content</a>" + wrapper + wrapper
                        + "<main id=\"wp--skip-link--target\">e</main></div></div>");
        cases.put(
                "<main id>f</main>",
                LINK + "#wp--skip-link--target\">Skip to content</a>" + wrapper
                        + "<main id=\"wp--skip-link--target\">f</main></div>");
        cases.put(
                "<main id=\"0\">g</main>",
                LINK + "#0\">Skip to content</a>" + wrapper + "<main id=\"0\">g</main></div>");
        cases.put(
                "<main id=\"&quot;&gt;&lt;script&gt;\" class=\"wp-block-group\"><p>h</p></main>",
                LINK + "#script\">Skip to content</a>" + wrapper
                        + "<main id=\"&quot;&gt;&lt;script&gt;\" class=\"wp-block-group\"><p>h</p></main></div>");
        for (Map.Entry<String, String> entry : cases.entrySet()) {
            String shown =
                    Bounded.bounded(entry.getKey(), entry.getKey().length(), () -> site.probeQuietly(entry.getKey()));
            assertThat(shown).as(entry.getKey()).isEqualTo(entry.getValue());
        }
        site.row("single", "", "<b>x</b>", "");
        String alert = Bounded.bounded("title", 1, () -> site.pageQuietly(SINGLE, site.admin));
        assertThat(alert)
                .isEqualTo(alert(
                        "&lt;b&gt;x&lt;/b&gt;",
                        site.home + "/wp-admin/site-editor.php?p=/wp_template/qwcanvas%2F%2Fsingle&#038;canvas=edit"));
    }

    /** The alert WordPress prints for an empty template, in the wrapper, with an escaped title and link. */
    private static String alert(String title, String link) {
        return "<div class=\"wp-site-blocks\"><div id=\"wp-empty-template-alert\">\n\t\t\t<h2>" + title
                + "</h2>\n\t\t\t"
                + ALERT_TEXT + "\n\t\t\t<a href=\"" + link + "\" class=\"wp-element-button\">\n\t\t\t\tEdit template\n"
                + "\t\t\t</a>\n\t\t</div></div>";
    }

    /** The style handles the page queued, space-separated. */
    private static String styles(RawHttp.Answer answer) {
        String styles = answer.header("x-probe-styles");
        return styles == null ? "" : styles;
    }

    private static Viewer viewer(long user) {
        String subject = "user-" + user;
        return new Viewer(
                Optional.of(UserId.of(user)),
                QuarkusSecurityIdentity.builder()
                        .setPrincipal(new QuarkusPrincipal(subject))
                        .addAttribute(QuarkWordPrincipal.ATTRIBUTE, new QuarkWordPrincipal(UserId.of(user), subject))
                        .build());
    }

    // ---- the fixture

    /**
     * A new site with WordPress's fixture: {@code /%year%/%monthnum%/%day%/%postname%/} permalinks, posts on the
     * front, {@code stylesheet} active, the site "Test" and its tagline, an administrator and a subscriber, the image
     * {@code sunset.png} (1200 by 800), the post {@code first-post} of 2026-01-05 holding a paragraph and that image,
     * with the image as its featured image, the protected post {@code secret} of 2026-01-06 and the page {@code about} of
     * 2026-01-04.
     */
    private Site site(String stylesheet, String template) throws Exception {
        String domain = "canvas-" + UUID.randomUUID().toString().substring(0, 8) + ".test";
        SiteId id =
                system.call(() -> sites.create(NewSite.of(domain, "/", "Test")).id());
        Site site = new Site(id, domain, stylesheet);
        site.option("permalink_structure", TextNode.valueOf("/%year%/%monthnum%/%day%/%postname%/"));
        site.option("show_on_front", TextNode.valueOf("posts"));
        site.option("blogname", TextNode.valueOf("Test"));
        site.option("blogdescription", TextNode.valueOf("Just another test site"));
        site.option("stylesheet", TextNode.valueOf(stylesheet));
        site.option("template", TextNode.valueOf(template));
        site.admin = site.member("administrator");
        site.subscriber = site.member("subscriber");
        MediaSnapshot image = site.upload();
        site.image = image.post().id().value();
        site.uploads = image.url().substring(0, image.url().lastIndexOf('/') + 1);
        String large = image.sizeUrls().get("large");
        site.first = site.post(
                "post",
                "first-post",
                "First post",
                "2026-01-05T09:00:00Z",
                "<!-- wp:paragraph -->\n<p>Hello \"quoted\" world -- it's here...</p>\n<!-- /wp:paragraph -->\n\n"
                        + "<!-- wp:image {\"id\":" + site.image + ",\"sizeSlug\":\"large\"} -->\n<figure"
                        + " class=\"wp-block-image size-large\"><img src=\"" + large + "\" alt=\"A sunset\""
                        + " class=\"wp-image-" + site.image + "\"/></figure>\n<!-- /wp:image -->",
                Optional.empty());
        site.secret = site.post(
                "post",
                "secret",
                "Secret",
                "2026-01-06T09:00:00Z",
                "<!-- wp:paragraph -->\n<p>Hidden body.</p>\n<!-- /wp:paragraph -->",
                Optional.empty());
        Jdbc.update(dataSource, "update qw_post set password = 'pw1' where id = ?", site.secret.value());
        site.meta(site.first, "{\"_thumbnail_id\": [\"" + site.image + "\"]}");
        site.about = site.post(
                "page",
                "about",
                "About",
                "2026-01-04T09:00:00Z",
                "<!-- wp:paragraph -->\n<p>About us.</p>\n<!-- /wp:paragraph -->",
                Optional.empty());
        return site;
    }

    /** One test site. */
    final class Site {

        final SiteId id;
        final String domain;
        final String home;
        final String stylesheet;
        long admin;
        long subscriber;
        long image;
        String uploads;
        PostId first;
        PostId secret;
        PostId about;

        Site(SiteId id, String domain, String stylesheet) {
            this.id = id;
            this.domain = domain;
            this.home = "http://" + domain;
            this.stylesheet = stylesheet;
        }

        /** The canvas markup of {@code content} under the active theme's id, on the single post, for a visitor. */
        String probe(String content) throws IOException {
            return probe(SINGLE, content, "qwcanvas//probe", 0);
        }

        String probeQuietly(String content) {
            try {
                return probe(content);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        /** The canvas markup of {@code content} with the template id {@code id}, at {@code path}, for {@code user}. */
        String probe(String path, String content, String id, long user) throws IOException {
            String headers = "x-probe-template: " + encode(content) + "\r\nx-probe-id: " + encode(id) + "\r\n"
                    + (user == 0 ? "" : "x-probe-user: " + user + "\r\n");
            return RawHttp.send(server, domain, "GET", path, headers, new byte[0])
                    .text();
        }

        /** The page at {@code path} rendered from the resolved template, for {@code user} (a visitor for 0). */
        RawHttp.Answer page(String path, long user) throws IOException {
            String headers = user == 0 ? "" : "x-probe-user: " + user + "\r\n";
            return RawHttp.send(server, domain, "GET", path, headers, new byte[0]);
        }

        String pageQuietly(String path, long user) {
            try {
                return page(path, user).text();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        /** The titles {@code get_block_templates} gives the asked slugs, by slug. */
        Map<String, String> titles(List<String> slugs) throws Exception {
            return scope.call(id, () -> {
                Map<String, String> titles = new LinkedHashMap<>();
                for (BlockTemplate template : templates.find(slugs)) {
                    titles.put(template.slug(), template.title());
                }
                return titles;
            });
        }

        void option(String name, JsonNode value) {
            scope.run(id, () -> options.set(id, name, value, true));
        }

        MediaSnapshot upload() throws Exception {
            BufferedImage picture = new BufferedImage(1200, 800, BufferedImage.TYPE_INT_RGB);
            Path file = Files.createTempFile(Path.of("target"), "sunset", ".png");
            try {
                ImageIO.write(picture, "png", file.toFile());
                // media stores and processes outside the site scope's transaction, committing each save on its own
                return scope.call(
                        id,
                        () -> QuarkusTransaction.suspendingExisting()
                                .call(() -> system.call(() -> media.upload(Upload.builder("sunset.png", file)
                                        .declaredType("image/png")
                                        .title("Sunset")
                                        .altText("A sunset")
                                        .build()))));
            } finally {
                Files.deleteIfExists(file);
            }
        }

        PostId post(String type, String slug, String title, String date, String content, Optional<PostId> parent) {
            return post(type, slug, title, date, content, parent, "publish");
        }

        /** A post row written past the services, by the site's administrator. */
        PostId post(
                String type,
                String slug,
                String title,
                String date,
                String content,
                Optional<PostId> parent,
                String status) {
            String guid = "guid-" + UUID.randomUUID();
            Jdbc.update(
                    dataSource,
                    "insert into qw_post (site_id, type, status, slug, title, content, excerpt, author_id, parent_id,"
                            + " published_at, created_at, modified_at, comment_status, ping_status, guid) values"
                            + " (?, ?, ?, ?, ?, ?, '', ?, ?, " + instant() + ", " + instant() + ", " + instant()
                            + ", 'open', 'open', ?)",
                    id.value(),
                    type,
                    status,
                    slug,
                    title,
                    content,
                    admin,
                    parent.map(PostId::value).orElse(null),
                    instantText(date),
                    instantText(date),
                    instantText(date),
                    guid);
            return PostId.of(firstId("select id from qw_post where guid = ?", guid));
        }

        /** A published {@code wp_template} row under the active stylesheet's {@code wp_theme} term. */
        PostId row(String slug, String content, String title, String excerpt) {
            String guid = "guid-" + UUID.randomUUID();
            Jdbc.update(
                    dataSource,
                    "insert into qw_post (site_id, type, status, slug, title, content, excerpt, published_at,"
                            + " created_at, modified_at, comment_status, ping_status, guid) values (?, 'wp_template',"
                            + " 'publish', ?, ?, ?, ?, " + instant() + ", " + instant() + ", " + instant()
                            + ", 'closed', 'closed', ?)",
                    id.value(),
                    slug,
                    title,
                    content,
                    excerpt,
                    instantText("2026-01-08T09:00:00Z"),
                    instantText("2026-01-08T09:00:00Z"),
                    instantText("2026-01-08T09:00:00Z"),
                    guid);
            PostId post = PostId.of(firstId("select id from qw_post where guid = ?", guid));
            List<List<Object>> known = Jdbc.rows(
                    dataSource,
                    "select id from qw_term where site_id = ? and taxonomy = 'wp_theme' and slug = ?",
                    id.value(),
                    stylesheet);
            long term = known.isEmpty()
                    ? term("wp_theme", stylesheet, stylesheet)
                    : ((Number) known.get(0).get(0)).longValue();
            Jdbc.update(
                    dataSource,
                    "insert into qw_term_assignment (site_id, post_id, term_id) values (?, ?, ?)",
                    id.value(),
                    post.value(),
                    term);
            return post;
        }

        /** Replaces the post's meta object with {@code json}, past the services. */
        void meta(PostId post, String json) {
            Jdbc.update(dataSource, "update qw_post set meta = " + json() + " where id = ?", json, post.value());
        }

        void delete(PostId post) {
            Jdbc.update(dataSource, "delete from qw_term_assignment where post_id = ?", post.value());
            Jdbc.update(dataSource, "delete from qw_post where id = ?", post.value());
        }

        void assign(PostId post, long term) {
            Jdbc.update(
                    dataSource,
                    "insert into qw_term_assignment (site_id, post_id, term_id) values (?, ?, ?)",
                    id.value(),
                    post.value(),
                    term);
        }

        void assignAuthor(PostId post, long user) {
            Jdbc.update(dataSource, "update qw_post set author_id = ? where id = ?", user, post.value());
        }

        /** A term row written past the services. */
        long term(String taxonomy, String name, String slug) {
            Jdbc.update(
                    dataSource,
                    "insert into qw_term (site_id, taxonomy, name, slug, parent_id, description) values (?, ?, ?, ?,"
                            + " null, '')",
                    id.value(),
                    taxonomy,
                    name,
                    slug);
            return firstId(
                    "select id from qw_term where site_id = ? and taxonomy = ? and slug = ?",
                    id.value(),
                    taxonomy,
                    slug);
        }

        /** A member of the site with {@code role} and a generated name. */
        long member(String role) {
            String nicename = "user-" + UUID.randomUUID().toString().substring(0, 8);
            return user(role, nicename, nicename);
        }

        /** A member of the site with {@code role}, {@code displayName} and {@code nicename}. */
        long user(String role, String displayName, String nicename) {
            String subject = nicename + "-" + UUID.randomUUID();
            Jdbc.update(
                    dataSource,
                    "insert into qw_user_profile (subject, display_name, nicename) values (?, ?, ?)",
                    subject,
                    displayName,
                    nicename);
            long user = firstId("select id from qw_user_profile where subject = ?", subject);
            Jdbc.update(
                    dataSource,
                    "insert into qw_site_membership (site_id, user_id, roles, capabilities) values (?, ?, " + json()
                            + ", " + json() + ")",
                    id.value(),
                    user,
                    "[\"" + role + "\"]",
                    "{}");
            return user;
        }
    }

    private static String encode(String text) {
        return Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }

    private long firstId(String sql, Object... params) {
        return ((Number) Jdbc.rows(dataSource, sql, params).get(0).get(0)).longValue();
    }

    private static String json() {
        return TestDb.kind().equals("postgresql") ? "cast(? as json)" : "?";
    }

    private static String instant() {
        return TestDb.kind().equals("postgresql") ? "cast(? as timestamp with time zone)" : "cast(? as datetime(6))";
    }

    private static String instantText(String iso) {
        return TestDb.kind().equals("postgresql") ? iso : iso.replace("T", " ").replace("Z", "");
    }
}
