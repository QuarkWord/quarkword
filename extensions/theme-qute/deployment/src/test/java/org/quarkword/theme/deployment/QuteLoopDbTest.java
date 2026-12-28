package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import io.quarkus.test.common.http.TestHTTPResource;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.media.Media;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.security.SystemIdentity;

/**
 * The loop of the Qute API, on both databases: {@code {#loop}} prints the main query's posts as WordPress's
 * {@code while ( have_posts() ) : the_post();} prints them, each member of {@code post} printing what its template tag
 * prints for the same post and viewer, and {@code {#else}} when the page shows no post.
 *
 * <p>The expected values are what WordPress 7.1.3 printed for the PHP twin of the test theme {@code qwapiq} (its
 * template: the search heading, then for each post an article with the post classes, the title (linked on a list
 * page), the featured image, the content on a singular page and the excerpt on a list page; "Nothing found." without
 * posts), every stylesheet linked, the feed links taken off and no site icon, on WordPress's fixture reduced to the
 * posts the test site has. A whole page is compared byte for byte with WordPress's page, its {@code global-styles}
 * element written as its digest line in both (the page printed here is digested the same way). The host, the ids of
 * the posts, terms and image, the test image's uploads folder and the order of its sizes in a {@code srcset} (the
 * order this test's upload stored them, where the recorded fixture lists them by width), the authors' names and the
 * names of variant themes are this test's own.
 */
class QuteLoopDbTest {

    static final String SINGLE = "/2026/01/05/first-post/";
    static final String SECRET = "/2026/01/06/secret/";

    /** A template printing every member of each post of the loop, one post per line, then the counts. */
    static final String VALUES = "{#loop}{post.id}|{post.type}|{post.slug}|{post.title}|{post.titleAttribute}"
            + "|{post.permalink}|{post.author.name}|{post.author.link}"
            + "|{#for t in post.terms('category')}{t.name},{t.slug},{t.link};{/for}"
            + "|{#for t in post.terms('post_tag')}{t.name},{t.slug},{t.link};{/for}|{post.classes}\n"
            + "{/loop}{posts.empty} {posts.size} {posts.found} {posts.maxPages}\n";

    /** A loop holding a loop. */
    static final String NESTED = "{#loop}[{post.id}{#loop}x{/loop}]{/loop}\n";

    /** A template asking for the terms of a name that is no taxonomy and of a taxonomy that is not public. */
    static final String TERMS =
            "{#loop}{#for t in post.terms('\"><x')}{t.name}{/for}|{post.terms('wp_theme').size}" + "{/loop}\n";

    /** A template printing the post outside the loop. */
    static final String OUTSIDE = "[{post.id}|{post.title}|{post.permalink}]\n";

    /** A template printing every member of the post outside the loop. */
    static final String EVERY = "{post.id}|{post.title}|{post.titleAttribute}|{post.permalink}|{post.content}"
            + "|{post.excerpt}|class=\"{post.classes}\"|{post.thumbnail}|{post.type}|{post.slug}|{post.author.name}"
            + "|{post.author.link}|{post.terms('category').size}\n";

    /** A template rendering the post title block for each post of the loop. */
    static final String BLOCKS = "{#loop}{blocks:render('<!-- wp:post-title /-->')}\n{/loop}";

    /** A template printing each post's author name. */
    static final String AUTHOR = "{#loop}{post.author.name}\n{/loop}";

    /** A template printing the global post's featured image and content outside the loop. */
    static final String IMAGES_OUTSIDE = "[OUT-THUMB:{post.thumbnail}]\n[OUT-CONTENT:{post.content}]\n";

    /** The same inside the loop. */
    static final String IMAGES_LOOP = "{#loop}[IN-THUMB:{post.thumbnail}]\n[IN-CONTENT:{post.content}]\n{/loop}";

    /** The global post before, in and after the loop. */
    static final String AFTER =
            "[before:{post.id}]\n{#loop}[in:{post.id}]\n{/loop}[after:{post.id}|{post.title}|" + "{post.content}]\n";

    /** A template printing the content of each post of the loop. */
    static final String CONTENT = "{#loop}<article>{post.content}</article>\n{/loop}";

    static final String HOSTILE =
            "A \"q\" </title><script>x</script> \"><img src=x onerror=1> 'y' {site.name} & -- <b>b</b>";

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    QuteLoopDbTest::themes,
                    QuteLoopDbTest.class,
                    GlobalStylesDigests.class,
                    PageSites.class,
                    Jdbc.class,
                    RawHttp.class)
            .overrideConfigKey("quarkword.theme.default", "qwapiq")
            .overrideConfigKey("quarkword.theme.inline-styles-limit", "0");

    /** {@code qwapiq} and variants of it under other names, each with a template of its own. */
    static void themes(JavaArchive jar) {
        PageSites.theme(jar, "qwapiq", Map.of());
        variant(jar, "qwapiqvalues", VALUES);
        variant(jar, "qwapiqnest", NESTED);
        variant(jar, "qwapiqmore", CONTENT);
        variant(jar, "qwapiqterms", TERMS);
        variant(jar, "qwapiqoutside", OUTSIDE);
        variant(jar, "qwapiqevery", EVERY);
        variant(jar, "qwapiqauthor", AUTHOR);
        variant(jar, "qwapiqout", IMAGES_OUTSIDE);
        variant(jar, "qwapiqin", IMAGES_LOOP);
        variant(jar, "qwapiqafter", AFTER);
        variant(jar, "qwapiqblocks", BLOCKS);
    }

    /** {@code qwapiq}'s files under the name {@code name}, with {@code index} as its template. */
    private static void variant(JavaArchive jar, String name, String index) {
        Path root = Path.of(PageSites.JAR_THEMES + "qwapiq");
        try (Stream<Path> files = Files.walk(root)) {
            files.filter(Files::isRegularFile)
                    .filter(file -> !root.relativize(file).toString().equals("qute/index.html"))
                    .forEach(file ->
                            jar.addAsResource(file.toFile(), PageSites.THEMES + name + "/" + root.relativize(file)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        jar.addAsResource(new StringAsset(index), PageSites.THEMES + name + "/qute/index.html");
    }

    // ---- the tests

    @Test
    void pagesAsWordPress() throws Exception {
        Fixture site = fixture("qwapiq");
        PostId contact = site.post(
                "page",
                "contact",
                "Contact",
                "<!-- wp:paragraph -->\n<p>Write to us.</p>\n<!-- /wp:paragraph -->",
                "",
                "2026-01-04T11:00:00Z",
                site.site.admin);
        Map<String, String> ids = Map.of("first", id(site.site.first), "contact", id(contact), "news", site.news);
        Map<String, String> pages = new LinkedHashMap<>();
        pages.put("front", "/");
        pages.put("single", SINGLE);
        pages.put("page", "/contact/");
        pages.put("category", "/category/news/");
        pages.put("search", "/?s=first");
        pages.put("nothing", "/?s=zzzz");
        pages.put("404", "/nope/");
        for (Map.Entry<String, String> page : pages.entrySet()) {
            RawHttp.Answer answer = site.site.get(page.getValue(), "");
            assertThat(answer.status())
                    .as(page.getKey())
                    .isEqualTo(page.getKey().equals("404") ? 404 : 200);
            assertThat(GlobalStylesDigests.digested(answer.text()))
                    .as(page.getKey())
                    .isEqualTo(expected(page.getKey(), site, ids));
        }
        // a later list page
        Fixture paged = fixture("qwapiq");
        paged.second();
        paged.site.option("posts_per_page", IntNode.valueOf(1));
        assertThat(GlobalStylesDigests.digested(paged.site.get("/page/2/", "").text()))
                .isEqualTo(expected("paged", paged, Map.of("first", id(paged.site.first))));
        // a protected post, locked, then unlocked by its cookie
        Fixture locked = fixture("qwapiq");
        PostId secret = locked.secrets().get(0);
        Map<String, String> secretIds = Map.of("secret", id(secret));
        assertThat(GlobalStylesDigests.digested(locked.site.get(SECRET, "").text()))
                .isEqualTo(expected("locked", locked, secretIds));
        assertThat(GlobalStylesDigests.digested(
                        locked.site.get(SECRET, locked.cookie("pw1")).text()))
                .isEqualTo(expected("unlocked", locked, secretIds));
    }

    @Test
    void listsUnlockPerPost() throws Exception {
        Fixture site = fixture("qwapiq");
        List<PostId> secrets = site.secrets();
        Map<String, String> ids =
                Map.of("first", id(site.site.first), "secret", id(secrets.get(0)), "secret2", id(secrets.get(1)));
        // the cookie unlocks the post of its password only: its excerpt shows, the other keeps WordPress's text
        assertThat(GlobalStylesDigests.digested(
                        site.site.get("/", site.cookie("pw1")).text()))
                .isEqualTo(expected("list-protected", site, ids));
        // without it both are locked
        String h = site.site.home;
        assertThat(main(site.site.get("/", "").text()))
                .startsWith("<main id=\"main\">\n<article id=\"post-" + ids.get("secret2") + "\" class=\"post-"
                        + ids.get("secret2") + " post type-post status-publish format-standard post-password-required"
                        + " hentry category-uncategorized\">\n<h2><a href=\"" + h + "/2026/01/07/secret-two/\">"
                        + "Protected: Secret two</a></h2>\n\n<p>There is no excerpt because this is a protected"
                        + " post.</p>\n\n</article>\n<article id=\"post-" + ids.get("secret") + "\" class=\"post-"
                        + ids.get("secret") + " post type-post status-publish format-standard post-password-required"
                        + " hentry category-uncategorized\">\n<h2><a href=\"" + h + "/2026/01/06/secret/\">"
                        + "Protected: Secret</a></h2>\n\n<p>There is no excerpt because this is a protected"
                        + " post.</p>\n\n</article>\n");
    }

    @Test
    void postClassesAsWordPress() throws Exception {
        Fixture site = fixture("qwapiq");
        String first = id(site.site.first);
        String classes = "post-" + first + " post type-post status-publish format-standard has-post-thumbnail hentry"
                + " category-news tag-featured";
        assertThat(articles(site.site.get("/", "").text())).containsExactly("post-" + first + "|" + classes);
        assertThat(articles(site.site.get(SINGLE, "").text())).containsExactly("post-" + first + "|" + classes);
        List<PostId> secrets = site.secrets();
        String locked = id(secrets.get(0));
        assertThat(articles(site.site.get(SECRET, "").text()))
                .containsExactly("post-" + locked + "|post-" + locked + " post type-post status-publish"
                        + " format-standard post-password-required hentry category-uncategorized");
        assertThat(articles(site.site.get(SECRET, site.cookie("pw1")).text()))
                .containsExactly("post-" + locked + "|post-" + locked + " post type-post status-publish"
                        + " format-standard post-password-protected hentry category-uncategorized");
        PostId contact = site.post(
                "page",
                "contact",
                "Contact",
                "<!-- wp:paragraph -->\n<p>Write to us.</p>\n<!-- /wp:paragraph -->",
                "",
                "2026-01-04T11:00:00Z",
                site.site.admin);
        assertThat(articles(site.site.get("/contact/", "").text()))
                .containsExactly(
                        "post-" + id(contact) + "|post-" + id(contact) + " page type-page status-publish hentry");
    }

    @Test
    void loopImagesCount() throws Exception {
        Fixture site = fixture("qwapiq");
        String u = uploads(site.site);
        String thumbnail = "<img width=\"1200\" height=\"800\" src=\"" + u + ".png\" class=\"attachment-post-thumbnail"
                + " size-post-thumbnail wp-post-image\" alt=\"A sunset\" decoding=\"async\"";
        String thumbnailEnd = " srcset=\"" + srcsetFull(u) + "\" sizes=\"(max-width: 1200px) 100vw, 1200px\" />";
        String content = "<img decoding=\"async\" width=\"1024\" height=\"683\" src=\"" + u + "-1024x683.png\""
                + " alt=\"A sunset\" class=\"wp-image-" + site.site.image + "\" srcset=\"" + srcsetLarge(u) + "\""
                + " sizes=\"(max-width: 1024px) 100vw, 1024px\" />";
        // the header image takes the high priority before the loop: the loop's images are only decoded asynchronously
        assertThat(images(site.site.get(SINGLE, "").text()))
                .containsExactly(headerImage(site.site, true), thumbnail + thumbnailEnd, content);
        // without a header image the loop's first image, the featured image, takes it
        site.site.option(
                "theme_mods_qwapiq", JsonNodeFactory.instance.objectNode().put("header_image", "remove-header"));
        assertThat(images(site.site.get(SINGLE, "").text()))
                .containsExactly(thumbnail + " fetchpriority=\"high\"" + thumbnailEnd, content);
        assertThat(images(site.site.get("/", "").text()))
                .containsExactly(thumbnail + " fetchpriority=\"high\"" + thumbnailEnd);
        // the logo, printed before the loop, takes it
        site.site.option(
                "theme_mods_qwapiq", JsonNodeFactory.instance.objectNode().put("custom_logo", site.site.image));
        assertThat(images(site.site.get(SINGLE, "").text()))
                .containsExactly(
                        "<img width=\"1200\" height=\"800\" src=\"" + u
                                + ".png\" class=\"custom-logo\" alt=\"A sunset\""
                                + " decoding=\"async\" fetchpriority=\"high\" srcset=\"" + srcsetFull(u) + "\""
                                + " sizes=\"(max-width: 1200px) 100vw, 1200px\" />",
                        headerImage(site.site, false),
                        thumbnail + thumbnailEnd,
                        content);
    }

    @Test
    void valuesAsWordPress() throws Exception {
        Fixture site = fixture("qwapiqvalues");
        String h = site.site.home;
        PostId secret = site.post(
                "post",
                "secret",
                "Secret",
                "<!-- wp:paragraph -->\n<p>Hidden body.</p>\n<!-- /wp:paragraph -->",
                "pw1",
                "2026-01-06T09:00:00Z",
                site.site.admin);
        site.assign(secret, site.uncategorized());
        long jane = site.author(site.site.first, "Jane Doe");
        Jdbc.update(dataSource, "update qw_user_profile set display_name = 'Site Admin' where id = ?", site.site.admin);
        String first = id(site.site.first);
        assertThat(main(site.site.get("/", "").text()))
                .isEqualTo("<main id=\"main\">\n" + id(secret) + "|post|secret|Protected: Secret|Protected: Secret|" + h
                        + "/2026/01/06/secret/|Site Admin|" + h + "/author/" + nicename(site.site.admin) + "/"
                        + "|Uncategorized,uncategorized," + h + "/category/uncategorized/;||post-" + id(secret)
                        + " post type-post status-publish format-standard post-password-required hentry"
                        + " category-uncategorized\n"
                        + first + "|post|first-post|First post|First post|" + h + "/2026/01/05/first-post/|Jane Doe|"
                        + h
                        + "/author/" + nicename(jane) + "/|News,news," + h + "/category/news/;|Featured,featured," + h
                        + "/tag/featured/;|post-" + first + " post type-post status-publish format-standard"
                        + " has-post-thumbnail hentry category-news tag-featured\n"
                        + "false 2 2 1\n</main>\n");
        // a later list page: its posts, the posts found and the list pages
        site.site.option("posts_per_page", IntNode.valueOf(1));
        assertThat(main(site.site.get("/page/2/", "").text())).startsWith("<main id=\"main\">\n" + first + "|");
        assertThat(main(site.site.get("/page/2/", "").text())).endsWith("\nfalse 1 2 2\n</main>\n");
        // a page without posts
        assertThat(main(site.site.get("/nope/", "").text())).isEqualTo("<main id=\"main\">\ntrue 0 0 0\n</main>\n");
    }

    @Test
    void contentStopsAtTheMoreTagOnAListPage() throws Exception {
        Fixture site = fixture("qwapiqmore");
        Jdbc.update(dataSource, "update qw_post set status = 'draft' where id = ?", site.site.first.value());
        PostId more = site.post(
                "post",
                "more-post",
                "More post",
                "<!-- wp:paragraph -->\n<p>Before</p>\n<!-- /wp:paragraph -->\n\n<!-- wp:more -->\n<!--more-->\n"
                        + "<!-- /wp:more -->\n\n<!-- wp:paragraph -->\n<p>After</p>\n<!-- /wp:paragraph -->",
                "",
                "2026-01-08T09:00:00Z",
                site.site.admin);
        String h = site.site.home;
        assertThat(main(site.site.get("/", "").text()))
                .isEqualTo(
                        "<main id=\"main\">\n<article>\n<p class=\"wp-block-paragraph\">Before</p>\n\n\n\n <a href=\""
                                + h + "/2026/01/08/more-post/#more-" + id(more) + "\" class=\"more-link\"><span"
                                + " aria-label=\"Continue reading More post\">(more&hellip;)</span></a></article>\n"
                                + "</main>\n");
        assertThat(main(site.site.get("/2026/01/08/more-post/", "").text()))
                .isEqualTo("<main id=\"main\">\n<article>\n<p class=\"wp-block-paragraph\">Before</p>\n\n\n\n<span"
                        + " id=\"more-" + id(more) + "\"></span>\n\n\n\n<p class=\"wp-block-paragraph\">After</p>\n"
                        + "</article>\n</main>\n");
    }

    @Test
    void hostilePostsStayEscaped() throws Exception {
        String title = "A &#8220;q&#8221; </title><script>x</script> &#8220;><img src=x onerror=1> &#8216;y&#8217;"
                + " {site.name} &#038; &#8212; <b>b</b>";
        String attribute = "A &#8220;q&#8221; x &#8220;&gt; &#8216;y&#8217; {site.name} &#038; &#8212; b";
        String escaped = "A &quot;q&quot; &lt;/title&gt;&lt;script&gt;x&lt;/script&gt; &quot;&gt;&lt;img src=x"
                + " onerror=1&gt; &#039;y&#039; {site.name} &amp; -- &lt;b&gt;b&lt;/b&gt;";
        Fixture values = fixture("qwapiqvalues");
        Fixture page = fixture("qwapiq");
        Fixture terms = fixture("qwapiqterms");
        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
            // a title stored as given, a term name and a display name stored as given
            String h = values.site.home;
            Jdbc.update(dataSource, "update qw_post set title = ? where id = ?", HOSTILE, values.site.first.value());
            long bad = values.term("category", HOSTILE, "bad-cat");
            values.assign(values.site.first, bad);
            long author = values.author(values.site.first, HOSTILE);
            String first = id(values.site.first);
            assertThat(main(values.site.get("/", "").text()))
                    .isEqualTo("<main id=\"main\">\n" + first + "|post|first-post|" + title + "|" + attribute + "|" + h
                            + "/2026/01/05/first-post/|" + escaped + "|" + h + "/author/" + nicename(author) + "/|"
                            + escaped + ",bad-cat," + h + "/category/bad-cat/;News,news," + h + "/category/news/;"
                            + "|Featured,featured," + h + "/tag/featured/;|post-" + first + " post type-post"
                            + " status-publish format-standard has-post-thumbnail hentry category-bad-cat category-news"
                            + " tag-featured\nfalse 1 1 1\n</main>\n");
            // a term name as WordPress stores it, its references not encoded again
            Jdbc.update(
                    dataSource,
                    "update qw_term set name = ? where id = ?",
                    "A \"q\" \"&gt; 'y' {site.name} &amp; -- b",
                    bad);
            assertThat(main(values.site.get("/", "").text()))
                    .contains("|A &quot;q&quot; &quot;&gt; &#039;y&#039; {site.name} &amp; -- b,bad-cat," + h
                            + "/category/bad-cat/;News,");
            // the theme's own template: the title printed as the_title() prints it, linked on a list page
            Jdbc.update(dataSource, "update qw_post set title = ? where id = ?", HOSTILE, page.site.first.value());
            String hp = page.site.home;
            assertThat(main(page.site.get("/", "").text()))
                    .contains("\n<h2><a href=\"" + hp + "/2026/01/05/first-post/\">" + title + "</a></h2>\n");
            String single = page.site.get(SINGLE, "").text();
            assertThat(main(single)).contains("\n<h1>" + title + "</h1>\n");
            assertThat(single).contains("<title>" + attribute + " &#8211; Test</title>");
            // no terms for a name that is no taxonomy, nor for a taxonomy that is not public
            assertThat(main(terms.site.get("/", "").text())).isEqualTo("<main id=\"main\">\n|0\n</main>\n");
        });
    }

    @Test
    void postOutsideTheLoopIsTheGlobalPost() throws Exception {
        Fixture site = fixture("qwapiqoutside");
        String h = site.site.home;
        String first = "[" + id(site.site.first) + "|First post|" + h + "/2026/01/05/first-post/]\n";
        // the post a singular page shows, else the list's first post; nothing without posts
        assertThat(main(site.site.get(SINGLE, "").text())).isEqualTo("<main id=\"main\">\n" + first + "</main>\n");
        assertThat(main(site.site.get("/", "").text())).isEqualTo("<main id=\"main\">\n" + first + "</main>\n");
        assertThat(main(site.site.get("/nope/", "").text())).isEqualTo("<main id=\"main\">\n[||]\n</main>\n");
        PostId second = site.second();
        assertThat(main(site.site.get("/", "").text()))
                .isEqualTo("<main id=\"main\">\n[" + id(second) + "|Second post|" + h + "/2026/01/08/second-post/]\n"
                        + "</main>\n");
    }

    @Test
    void postWithoutPostsPrintsWhatWordPressPrints() throws Exception {
        Fixture site = fixture("qwapiqevery");
        // no global post: every tag prints nothing, the author's archive base aside, and the terms are none
        String expected = "<main id=\"main\">\n||||||class=\"\"|||||" + site.site.home + "/author/|0\n</main>\n";
        assertThat(main(site.site.get("/nope/", "").text())).isEqualTo(expected);
        assertThat(main(site.site.get("/?s=zzzz", "").text())).isEqualTo(expected);
    }

    @Test
    void authorNamesAsTheAuthorFilterGivesThem() throws Exception {
        Fixture site = fixture("qwapiqauthor");
        // display names stored as WordPress stores them, references already written: ent2ncr, then esc_html
        site.author(site.site.first, "Tom &amp; Jerry x");
        assertThat(main(site.site.get("/", "").text())).isEqualTo("<main id=\"main\">\nTom &#038; Jerry x\n</main>\n");
        site.author(site.site.first, "Tom &amp; Jerry x \"q\" 's' &nbsp; &copy;");
        assertThat(main(site.site.get("/", "").text()))
                .isEqualTo("<main id=\"main\">\nTom &#038; Jerry x &quot;q&quot; &#039;s&#039; &#160; &#169;\n"
                        + "</main>\n");
    }

    @Test
    void imagesOutsideTheLoopAreNotTheLoops() throws Exception {
        StringBuilder content = new StringBuilder();
        for (int i = 1; i <= 5; i++) {
            content.append("<!-- wp:html -->\n<p><img src=\"http://example.org/i")
                    .append(i)
                    .append(".png\" width=\"900\" height=\"700\" alt=\"\"></p>\n<!-- /wp:html -->\n\n");
        }
        for (String theme : List.of("qwapiqout", "qwapiqin")) {
            boolean loop = theme.equals("qwapiqin");
            Fixture site = fixture(theme);
            site.site.content(site.site.first, content.toString());
            site.site.option(
                    "theme_mods_" + theme, JsonNodeFactory.instance.objectNode().put("header_image", "remove-header"));
            String u = uploads(site.site);
            List<String> images = new ArrayList<>();
            for (int i = 1; i <= 5; i++) {
                // inside the loop the images past the first two are lazy; outside none is
                images.add("<p><img" + (loop && i > 2 ? " loading=\"lazy\"" : "") + " decoding=\"async\""
                        + " src=\"http://example.org/i" + i + ".png\" width=\"900\" height=\"700\" alt=\"\"></p>");
            }
            String tag = loop ? "IN" : "OUT";
            String expected = "<main id=\"main\">\n[" + tag + "-THUMB:<img width=\"1200\" height=\"800\" src=\"" + u
                    + ".png\" class=\"attachment-post-thumbnail size-post-thumbnail wp-post-image\" alt=\"A sunset\""
                    + " decoding=\"async\" fetchpriority=\"high\" srcset=\"" + srcsetFull(u) + "\""
                    + " sizes=\"(max-width: 1200px) 100vw, 1200px\" />]\n[" + tag + "-CONTENT:\n"
                    + String.join("\n\n\n\n", images) + "\n\n\n]\n</main>\n";
            // the post's own page and the list
            assertThat(main(site.site.get(SINGLE, "").text())).as(theme).isEqualTo(expected);
            assertThat(main(site.site.get("/", "").text())).as(theme + " list").isEqualTo(expected);
        }
    }

    @Test
    void postAfterTheLoopIsItsLastPost() throws Exception {
        Fixture site = fixture("qwapiqafter");
        PostId second = site.second();
        String first = id(site.site.first);
        String u = uploads(site.site);
        String page = main(site.site.get("/", "").text());
        // the global post stays the loop's last item when the loop ends; its images come after the loop: lazy
        assertThat(page)
                .startsWith("<main id=\"main\">\n[before:" + id(second) + "]\n[in:" + id(second) + "]\n[in:" + first
                        + "]\n[after:" + first
                        + "|First post|\n<p class=\"wp-block-paragraph\">Hello &#8220;quoted&#8221;"
                        + " world &#8212; it&#8217;s here&#8230;</p>\n\n\n\n"
                        + "<figure class=\"wp-block-image size-large\">"
                        + "<img loading=\"lazy\" decoding=\"async\" width=\"1024\" height=\"683\" src=\"" + u
                        + "-1024x683.png\" alt=\"A sunset\" class=\"wp-image-" + site.site.image + "\" srcset=\""
                        + srcsetLarge(u) + "\" sizes=\"auto, (max-width: 1024px) 100vw, 1024px\" /></figure>")
                .endsWith(
                        "<p class=\"wp-block-paragraph\">Inside a group \uD83D\uDE42</p>\n</div></div>\n]\n</main>\n");
    }

    @Test
    void blocksInTheLoopReadTheLoopsPost() throws Exception {
        Fixture site = fixture("qwapiqblocks");
        site.second();
        assertThat(main(site.site.get("/", "").text()))
                .isEqualTo("<main id=\"main\">\n<h2 class=\"wp-block-post-title\">Second post</h2>\n"
                        + "<h2 class=\"wp-block-post-title\">First post</h2>\n</main>\n");
    }

    @Test
    void nestedLoopsRenderNothing() throws Exception {
        Fixture site = fixture("qwapiqnest");
        PostId second = site.second();
        assertTimeoutPreemptively(
                Duration.ofSeconds(10),
                () -> assertThat(main(site.site.get("/", "").text()))
                        .isEqualTo("<main id=\"main\">\n[" + id(second) + "][" + id(site.site.first) + "]\n</main>\n"));
    }

    // ---- the expected values

    /** A recorded page with this test's host, ids and image. */
    private static String expected(String name, Fixture site, Map<String, String> ids) throws IOException {
        String page = Files.readString(
                Path.of("src/test/resources/pages/qwapiqloop", name + ".html"), StandardCharsets.UTF_8);
        String u = uploads(site.site);
        page = page.replace("{srcset-full}", srcsetFull(u))
                .replace("{srcset-large}", srcsetLarge(u))
                .replace("{u}", u)
                .replace("{image}", Long.toString(site.site.image))
                .replace("{H}", site.site.home);
        for (Map.Entry<String, String> id : ids.entrySet()) {
            page = page.replace("{" + id.getKey() + "}", id.getValue());
        }
        return page;
    }

    /**
     * The test image's {@code srcset} at its full size: its sizes in the order this test's upload stored them (medium,
     * large, medium large: the order WordPress makes them in), where the recorded fixture's rows list them by width.
     */
    private static String srcsetFull(String u) {
        return u + ".png 1200w, " + u + "-300x200.png 300w, " + u + "-1024x683.png 1024w, " + u + "-768x512.png 768w";
    }

    /** The test image's {@code srcset} at its large size. */
    private static String srcsetLarge(String u) {
        return u + "-1024x683.png 1024w, " + u + "-300x200.png 300w, " + u + "-768x512.png 768w, " + u + ".png 1200w";
    }

    /** The test image's address without {@code .png}: this test's uploads folder. */
    private static String uploads(PageSites.Site site) {
        return site.large.substring(0, site.large.length() - "-1024x683.png".length());
    }

    /** The default header image of {@code qwapiq}, with or without the high priority. */
    private static String headerImage(PageSites.Site site, boolean high) {
        return "<img src=\"" + site.home + "/wp-content/themes/qwapiq/assets/header.png\" width=\"1200\""
                + " height=\"300\" alt=\"\" decoding=\"async\"" + (high ? " fetchpriority=\"high\"" : "") + " />";
    }

    /** The page's {@code main} element and its line end. */
    private static String main(String page) {
        int start = page.indexOf("<main id=\"main\">");
        int end = page.indexOf("</main>\n");
        if (start < 0 || end < start) {
            throw new AssertionError("no main in " + page);
        }
        return page.substring(start, end + "</main>\n".length());
    }

    /** Each article of the page's main element as {@code id|classes}. */
    private static List<String> articles(String page) {
        Matcher matcher =
                Pattern.compile("<article id=\"([^\"]*)\" class=\"([^\"]*)\">").matcher(main(page));
        List<String> found = new ArrayList<>();
        while (matcher.find()) {
            found.add(matcher.group(1) + "|" + matcher.group(2));
        }
        return found;
    }

    /** The images of the page's header and main element, in order. */
    private static List<String> images(String page) {
        String part = page.substring(page.indexOf("<header"), page.indexOf("</main>"));
        Matcher matcher = Pattern.compile("<img [^>]*>").matcher(part);
        List<String> found = new ArrayList<>();
        while (matcher.find()) {
            found.add(matcher.group());
        }
        return found;
    }

    private static String id(PostId post) {
        return Long.toString(post.value());
    }

    // ---- the fixture

    /** A site on {@code theme}: the first post in News and Featured, with the test image as its featured image. */
    private Fixture fixture(String theme) throws Exception {
        PageSites.Site site = sites().site(theme);
        Fixture fixture = new Fixture(site);
        long news = fixture.term("category", "News", "news");
        fixture.news = Long.toString(news);
        fixture.assign(site.first, news);
        fixture.assign(site.first, fixture.term("post_tag", "Featured", "featured"));
        Jdbc.update(
                dataSource,
                "update qw_post set meta = " + json() + " where id = ?",
                "{\"_thumbnail_id\": [\"" + site.image + "\"]}",
                site.first.value());
        return fixture;
    }

    /** A test site and the rows this test adds to it. */
    private final class Fixture {
        final PageSites.Site site;
        String news;

        Fixture(PageSites.Site site) {
            this.site = site;
        }

        /** The post {@code second-post} of 2026-01-08, uncategorized. */
        PostId second() {
            PostId second = post(
                    "post",
                    "second-post",
                    "Second post",
                    "<!-- wp:paragraph -->\n<p>Two</p>\n<!-- /wp:paragraph -->",
                    "",
                    "2026-01-08T09:00:00Z",
                    site.admin);
            assign(second, uncategorized());
            return second;
        }

        /** The protected posts {@code secret} (password {@code pw1}) and {@code secret-two} ({@code pw2}). */
        List<PostId> secrets() {
            PostId secret = post(
                    "post",
                    "secret",
                    "Secret",
                    "<!-- wp:paragraph -->\n<p>Hidden body.</p>\n<!-- /wp:paragraph -->",
                    "pw1",
                    "2026-01-06T09:00:00Z",
                    site.admin);
            PostId two = post(
                    "post",
                    "secret-two",
                    "Secret two",
                    "<!-- wp:paragraph -->\n<p>Other hidden body.</p>\n<!-- /wp:paragraph -->",
                    "pw2",
                    "2026-01-07T09:00:00Z",
                    site.admin);
            assign(secret, uncategorized());
            assign(two, uncategorized());
            return List.of(secret, two);
        }

        /** The site's {@code Uncategorized} category. */
        long uncategorized() {
            return firstId(
                    "select id from qw_term where site_id = ? and taxonomy = 'category' and slug = 'uncategorized'",
                    site.id.value());
        }

        /** A published post of {@code type}, its rows written past the services. */
        PostId post(String type, String slug, String title, String content, String password, String date, long author) {
            String guid = "guid-" + UUID.randomUUID();
            String open = type.equals("page") ? "closed" : "open";
            Jdbc.update(
                    dataSource,
                    "insert into qw_post (site_id, type, status, slug, title, content, excerpt, password, author_id,"
                            + " published_at, created_at, modified_at, comment_status, ping_status, guid) values"
                            + " (?, ?, 'publish', ?, ?, ?, '', ?, ?, " + instant() + ", " + instant() + ", "
                            + instant() + ", ?, ?, ?)",
                    site.id.value(),
                    type,
                    slug,
                    title,
                    content,
                    password,
                    author,
                    instantText(date),
                    instantText(date),
                    instantText(date),
                    open,
                    open,
                    guid);
            return PostId.of(firstId("select id from qw_post where guid = ?", guid));
        }

        long term(String taxonomy, String name, String slug) {
            Jdbc.update(
                    dataSource,
                    "insert into qw_term (site_id, taxonomy, name, slug, parent_id, description) values (?, ?, ?, ?,"
                            + " null, '')",
                    site.id.value(),
                    taxonomy,
                    name,
                    slug);
            return firstId(
                    "select id from qw_term where site_id = ? and taxonomy = ? and slug = ?",
                    site.id.value(),
                    taxonomy,
                    slug);
        }

        void assign(PostId post, long term) {
            Jdbc.update(
                    dataSource,
                    "insert into qw_term_assignment (site_id, post_id, term_id) values (?, ?, ?)",
                    site.id.value(),
                    post.value(),
                    term);
        }

        /** A new member of the site named {@code name}, made the author of {@code post}. */
        long author(PostId post, String name) {
            long user = site.member();
            Jdbc.update(dataSource, "update qw_user_profile set display_name = ? where id = ?", name, user);
            Jdbc.update(dataSource, "update qw_post set author_id = ? where id = ?", user, post.value());
            return user;
        }

        /** The header line of the cookie the {@code postpass} action sets for {@code password}. */
        String cookie(String password) throws IOException {
            byte[] body = ("post_password=" + password).getBytes(StandardCharsets.UTF_8);
            RawHttp.Answer answer = RawHttp.send(
                    server,
                    site.domain,
                    "POST",
                    "/wp-login.php?action=postpass",
                    "Content-Type: application/x-www-form-urlencoded\r\nContent-Length: " + body.length + "\r\n",
                    body);
            String set = answer.header("set-cookie");
            assertThat(set).as("postpass answer %s", answer.status()).isNotNull();
            return "Cookie: " + set.substring(0, set.indexOf(';')) + "\r\n";
        }
    }

    private String nicename(long user) {
        return (String) Jdbc.rows(dataSource, "select nicename from qw_user_profile where id = ?", user)
                .get(0)
                .get(0);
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

    private PageSites sites() {
        return new PageSites(server, dataSource, sites, scope, options, system, media);
    }
}
