package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.Unremovable;
import io.quarkus.test.QuarkusExtensionTest;
import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.vertx.http.runtime.CurrentVertxRequest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeProvider;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.core.PostId;
import org.quarkword.media.Media;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.security.SystemIdentity;
import org.quarkword.theme.FooterContributor;
import org.quarkword.theme.PageContext;
import org.quarkword.theme.PagePosition;

/**
 * The Qute API a theme's files print, on both databases: the {@code site} and {@code request} roots and the
 * {@code theme:} namespace print what WordPress's template tags print for the same site and request; the page renders
 * in one pass of its shell, the template where the shell prints {@code body}, with the page's header started before
 * the pass and its footer started once the body is done.
 *
 * <p>The expected values are what WordPress 7.1.3 printed for PHP twins of the test themes ({@code qwapiq}: a header
 * with the custom logo, the site title and the header image; the template; a footer line with the tagline and an image
 * of the theme), every stylesheet linked, the feed links taken off and no site icon. A whole page is compared byte for
 * byte with WordPress's page minus its {@code global-styles} element (exactly the bytes from
 * {@code <style id="global-styles-inline-css">} through its {@code </style>} and the one line feed after it), which
 * QuarkWord does not print yet. The host, the post's id, the uploads folder of the test image and the name of a
 * variant theme are this test's own.
 */
class QutePageApiDbTest {

    static final String SINGLE = "/2026/01/05/first-post/";
    static final String PROBE_THEME = "qwapiqprobe";

    /** A shell printing every member of the API's roots, one per line. */
    static final String PROBE = "name={site.name}\n"
            + "description={site.description}\n"
            + "url={site.url}\n"
            + "charset={site.charset}\n"
            + "language={site.language}\n"
            + "lang={lang}\n"
            + "pageCharset={charset}\n"
            + "singular={request.singular} single={request.single} page={request.page}"
            + " attachment={request.attachment} home={request.home} frontPage={request.frontPage}"
            + " archive={request.archive} category={request.category} tag={request.tag} tax={request.tax}"
            + " author={request.author} date={request.date} search={request.search} notFound={request.notFound}"
            + " paged={request.paged}\n"
            + "pageNumber={request.pageNumber}\n"
            + "searchQuery={request.searchQuery}\n"
            + "searchText={request.searchText}\n"
            + "asset={theme:asset('assets/header.png')} {theme:asset('../x')} {theme:asset('a b.png')}"
            + " {theme:asset('\"><script>')} {theme:asset('/assets/header.png')} {theme:asset('')}"
            + " {theme:asset('style.css')} {theme:asset('missing.png')}\n"
            + "parentAsset={theme:parentAsset('assets/header.png')} {theme:parentAsset('../x')}"
            + " {theme:parentAsset('a b.png')} {theme:parentAsset('\"><script>')}"
            + " {theme:parentAsset('/assets/header.png')} {theme:parentAsset('')} {theme:parentAsset('style.css')}"
            + " {theme:parentAsset('missing.png')}\n"
            + "templateUri={theme:templateUri}\n";

    /** The conditional members, in the order the probe prints them. */
    static final List<String> FLAGS = List.of(
            "singular",
            "single",
            "page",
            "attachment",
            "home",
            "frontPage",
            "archive",
            "category",
            "tag",
            "tax",
            "author",
            "date",
            "search",
            "notFound",
            "paged");

    /** The template printing the counting block. */
    static final String COUNTED = "{blocks:render('<!-- wp:qwcount/once /-->')}\n";

    static final String FEATURED = "{blocks:render('<!-- wp:post-featured-image /-->')}";

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    QutePageApiDbTest::themes,
                    QutePageApiDbTest.class,
                    PageSites.class,
                    Jdbc.class,
                    RawHttp.class,
                    Counted.class,
                    CountedType.class,
                    FooterFlag.class)
            .overrideConfigKey("quarkword.theme.default", "qwapiq")
            .overrideConfigKey("quarkword.theme.inline-styles-limit", "0");

    /** The template these pages print: a line of text, where the theme's own template prints the main loop. */
    static final String INDEX = "qwapiq index\n";

    /**
     * {@code qwapiq} with the template {@link #INDEX}, its child, and variants of it under other names, each with some
     * files of its own.
     */
    static void themes(JavaArchive jar) {
        PageSites.theme(jar, "qwapiq", Map.of("qute/index.html", INDEX));
        jar.addAsResource(
                new StringAsset("/*\nTheme Name: QW Api Qute Kid\nTemplate: qwapiq\nVersion: 1.0\n*/\n"),
                PageSites.THEMES + "qwapiqkid/style.css");
        jar.addAsResource(new StringAsset(PROBE), PageSites.THEMES + "qwapiqkid/qute/document.html");
        String shell = read("qute/document.html");
        variant(jar, PROBE_THEME, Map.of("qute/document.html", PROBE));
        variant(jar, "qwapiqf", Map.of("qute/index.html", FEATURED + "\n"));
        variant(
                jar,
                "qwapiqfoot",
                Map.of(
                        "qute/document.html",
                        shell.replace("</footer>\n{footer}", "</footer>\n" + FEATURED + "{footer}")));
        variant(
                jar,
                "qwapiqtwice",
                Map.of(
                        "qute/document.html",
                        shell.replace("{head}", "{head}{head}").replace("{body}", "{body}{body}"),
                        "qute/index.html",
                        COUNTED));
        variant(jar, "qwapiqslot", Map.of("qute/index.html", "{bodyClass}\n"));
        variant(
                jar,
                "qwapiqnobody",
                Map.of("qute/document.html", shell.replace("{body}", ""), "qute/index.html", COUNTED));
    }

    /**
     * {@code qwapiq}'s files under the name {@code name}, its template {@link #INDEX}, those of {@code given} with the
     * given text.
     */
    private static void variant(JavaArchive jar, String name, Map<String, String> given) {
        Map<String, String> replaced = new LinkedHashMap<>();
        replaced.put("qute/index.html", INDEX);
        replaced.putAll(given);
        Path root = Path.of(PageSites.JAR_THEMES + "qwapiq");
        try (Stream<Path> files = Files.walk(root)) {
            files.filter(Files::isRegularFile)
                    .filter(file -> !replaced.containsKey(root.relativize(file).toString()))
                    .forEach(file ->
                            jar.addAsResource(file.toFile(), PageSites.THEMES + name + "/" + root.relativize(file)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        replaced.forEach(
                (path, text) -> jar.addAsResource(new StringAsset(text), PageSites.THEMES + name + "/" + path));
    }

    private static String read(String path) {
        try {
            return Files.readString(Path.of(PageSites.JAR_THEMES + "qwapiq", path), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // ---- the tests

    @Test
    void apiPrintsWhatTheTagsPrint() throws Exception {
        PageSites.Site site = sites().site(PROBE_THEME);
        String h = site.home;
        String nicename = nicename(site.admin);
        site.post("second-post", "Second post", "<p>Two</p>");
        long news = term(site, "category", "News", "news");
        long featured = term(site, "post_tag", "Featured", "featured");
        assign(site, site.first, news);
        assign(site, site.first, featured);
        PostId about = page(site, "about", "About");
        PostId contact = page(site, "contact", "Contact");
        site.option("wp_attachment_pages_enabled", TextNode.valueOf("1"));
        String values = "name=Test\ndescription=Just another test site\nurl=" + h + "/\ncharset=UTF-8\n"
                + "language=en-US\nlang=lang=\"en-US\"\npageCharset=UTF-8\n";
        Map<String, String> kinds = new LinkedHashMap<>();
        kinds.put("/", flags("home frontPage") + "pageNumber=1\nsearchQuery=\nsearchText=\n");
        kinds.put(SINGLE, flags("singular single") + "pageNumber=1\nsearchQuery=\nsearchText=\n");
        kinds.put("/nope/", flags("notFound") + "pageNumber=1\nsearchQuery=\nsearchText=\n");
        kinds.put("/?s=first", flags("search") + "pageNumber=1\nsearchQuery=first\nsearchText=first\n");
        kinds.put("/?s=zzzz", flags("search") + "pageNumber=1\nsearchQuery=zzzz\nsearchText=zzzz\n");
        kinds.put("/?s=", flags("search") + "pageNumber=1\nsearchQuery=\nsearchText=\n");
        kinds.put("/about/", flags("singular page") + "pageNumber=1\nsearchQuery=\nsearchText=\n");
        kinds.put("/category/news/", flags("archive category") + "pageNumber=1\nsearchQuery=\nsearchText=\n");
        kinds.put("/tag/featured/", flags("archive tag") + "pageNumber=1\nsearchQuery=\nsearchText=\n");
        kinds.put("/author/" + nicename + "/", flags("archive author") + "pageNumber=1\nsearchQuery=\nsearchText=\n");
        kinds.put("/2026/", flags("archive date") + "pageNumber=1\nsearchQuery=\nsearchText=\n");
        kinds.put(
                "/?attachment_id=" + site.image,
                flags("singular single attachment") + "pageNumber=1\nsearchQuery=\nsearchText=\n");
        for (Map.Entry<String, String> kind : kinds.entrySet()) {
            assertThat(probe(site, kind.getKey()))
                    .as(kind.getKey())
                    .isEqualTo(values + kind.getValue() + uris(h, PROBE_THEME, PROBE_THEME));
        }
        // a later list page
        site.option("posts_per_page", IntNode.valueOf(1));
        assertThat(probe(site, "/page/2/"))
                .isEqualTo(values + flags("home frontPage paged") + "pageNumber=2\nsearchQuery=\nsearchText=\n"
                        + uris(h, PROBE_THEME, PROBE_THEME));
        // a static front page and the posts page
        site.option("show_on_front", TextNode.valueOf("page"));
        site.option("page_on_front", IntNode.valueOf((int) contact.value()));
        site.option("page_for_posts", IntNode.valueOf((int) about.value()));
        assertThat(probe(site, "/"))
                .isEqualTo(values + flags("singular page frontPage") + "pageNumber=1\nsearchQuery=\nsearchText=\n"
                        + uris(h, PROBE_THEME, PROBE_THEME));
        assertThat(probe(site, "/about/"))
                .isEqualTo(values + flags("home") + "pageNumber=1\nsearchQuery=\nsearchText=\n"
                        + uris(h, PROBE_THEME, PROBE_THEME));
        // a child theme's files: its own when it has them, else its parent's; each site reads its own theme
        PageSites.Site kid = sites().site("qwapiqkid");
        kid.option("template", TextNode.valueOf("qwapiq"));
        String k = kid.home;
        assertThat(probe(kid, "/"))
                .isEqualTo("name=Test\ndescription=Just another test site\nurl=" + k + "/\ncharset=UTF-8\n"
                        + "language=en-US\nlang=lang=\"en-US\"\npageCharset=UTF-8\n" + flags("home frontPage")
                        + "pageNumber=1\nsearchQuery=\nsearchText=\n"
                        + "asset=" + k + "/wp-content/themes/qwapiq/assets/header.png " + k
                        + "/wp-content/themes/qwapiq/../x " + k + "/wp-content/themes/qwapiq/a%20b.png " + k
                        + "/wp-content/themes/qwapiq/script " + k + "/wp-content/themes/qwapiq/assets/header.png " + k
                        + "/wp-content/themes/qwapiqkid " + k + "/wp-content/themes/qwapiqkid/style.css " + k
                        + "/wp-content/themes/qwapiq/missing.png\n"
                        + "parentAsset=" + k + "/wp-content/themes/qwapiq/assets/header.png " + k
                        + "/wp-content/themes/qwapiq/../x " + k + "/wp-content/themes/qwapiq/a%20b.png " + k
                        + "/wp-content/themes/qwapiq/script " + k + "/wp-content/themes/qwapiq/assets/header.png " + k
                        + "/wp-content/themes/qwapiq " + k + "/wp-content/themes/qwapiq/style.css " + k
                        + "/wp-content/themes/qwapiq/missing.png\n"
                        + "templateUri=" + k + "/wp-content/themes/qwapiq\n");
        assertThat(probe(site, "/about/")).contains(h + "/wp-content/themes/" + PROBE_THEME + "/a%20b.png");
    }

    @Test
    void qwapiqPagesAsWordPress() throws Exception {
        PageSites.Site site = sites().site("qwapiq");
        Map<String, String> pages = new LinkedHashMap<>();
        pages.put("front", "/");
        pages.put("single", SINGLE);
        pages.put("404", "/nope/");
        pages.put("search", "/?s=first");
        for (Map.Entry<String, String> page : pages.entrySet()) {
            RawHttp.Answer answer = site.get(page.getValue(), "");
            assertThat(answer.status())
                    .as(page.getKey())
                    .isEqualTo(page.getKey().equals("404") ? 404 : 200);
            assertThat(answer.text()).as(page.getKey()).isEqualTo(expected(page.getKey(), site));
        }
    }

    @Test
    void logoBeforeTheLoopTakesThePriority() throws Exception {
        PageSites.Site site = sites().site("qwapiqf");
        thumbnail(site);
        String u = uploads(site);
        String figure = "<figure class=\"wp-block-post-featured-image\"><img width=\"1200\" height=\"800\" src=\"" + u
                + ".png\" class=\"attachment-post-thumbnail size-post-thumbnail wp-post-image\" alt=\"A sunset\""
                + " style=\"object-fit:cover;\" decoding=\"async\" srcset=\"" + srcset(u) + "\""
                + " sizes=\"(max-width: 1200px) 100vw, 1200px\" /></figure>\n";
        // no logo: the header image takes the high priority, the featured image is only decoded asynchronously
        assertThat(body(site.get(SINGLE, "")))
                .isEqualTo(header(site, "", "qwapiqf", true) + "<main id=\"main\">\n" + figure + "</main>\n"
                        + footerLine(site, "Just another test site", "qwapiqf"));
        // the logo, printed first, takes it
        site.option("theme_mods_qwapiqf", JsonNodeFactory.instance.objectNode().put("custom_logo", site.image));
        assertThat(body(site.get(SINGLE, "")))
                .isEqualTo(header(site, logo(site, "A sunset", true), "qwapiqf", false) + "<main id=\"main\">\n"
                        + figure + "</main>\n" + footerLine(site, "Just another test site", "qwapiqf"));
        // on the front page the logo of a theme asking for it is not linked
        PageSites.Site front = sites().site("qwapiq");
        front.option("theme_mods_qwapiq", JsonNodeFactory.instance.objectNode().put("custom_logo", front.image));
        assertThat(body(front.get("/", "")))
                .isEqualTo(header(front, logo(front, "", false), "qwapiq", false)
                        + "<main id=\"main\">\nqwapiq index\n</main>\n"
                        + footerLine(front, "Just another test site", "qwapiq"));
        assertThat(body(front.get(SINGLE, "")))
                .isEqualTo(header(front, logo(front, "A sunset", true), "qwapiq", false)
                        + "<main id=\"main\">\nqwapiq index\n</main>\n"
                        + footerLine(front, "Just another test site", "qwapiq"));
    }

    @Test
    void footerAreaImagesAreLazy() throws Exception {
        PageSites.Site site = sites().site("qwapiqfoot");
        thumbnail(site);
        String u = uploads(site);
        String figure = "<figure class=\"wp-block-post-featured-image\"><img width=\"1200\" height=\"800\" src=\"" + u
                + ".png\" class=\"attachment-post-thumbnail size-post-thumbnail wp-post-image\" alt=\"A sunset\""
                + " style=\"object-fit:cover;\" decoding=\"async\" loading=\"lazy\" srcset=\"" + srcset(u) + "\""
                + " sizes=\"auto, (max-width: 1200px) 100vw, 1200px\" /></figure>";
        String main = "<main id=\"main\">\nqwapiq index\n</main>\n";
        // printed after the body: the footer has started, so the image is lazy
        assertThat(body(site.get(SINGLE, "")))
                .isEqualTo(header(site, "", "qwapiqfoot", true)
                        + main
                        + footerLine(site, "Just another test site", "qwapiqfoot")
                        + figure);
        // also when the header printed no image: the high priority stays free
        site.option(
                "theme_mods_qwapiqfoot", JsonNodeFactory.instance.objectNode().put("header_image", "remove-header"));
        assertThat(body(site.get(SINGLE, "")))
                .isEqualTo("<header class=\"site-header\"><p class=\"site-title\"><a href=\"" + site.home
                        + "/\">Test</a></p></header>\n" + main
                        + footerLine(site, "Just another test site", "qwapiqfoot") + figure);
        // the footer line's own image is the theme's text, untouched (the 404 page has no loop)
        PageSites.Site plain = sites().site("qwapiq");
        assertThat(body(plain.get("/nope/", "")))
                .endsWith("<footer class=\"site-footer\"><p>Just another test site</p><img src=\"" + plain.home
                        + "/wp-content/themes/qwapiq/assets/header.png\" alt=\"\" width=\"1200\" height=\"300\">"
                        + "</footer>\n");
    }

    @Test
    void hostileValuesStayEscaped() throws Exception {
        String bad = "A \"q\" </title><script>x</script> \"><img src=x onerror=1> 'y' {site.name} & -- <b>b</b>";
        String shown = "A &quot;q&quot; &lt;/title&gt;&lt;script&gt;x&lt;/script&gt; &quot;&gt;&lt;img src=x"
                + " onerror=1&gt; &#039;y&#039; {site.name} &amp; &#8212; &lt;b&gt;b&lt;/b&gt;";
        PageSites.Site site = sites().site("qwapiq");
        site.option("blogname", TextNode.valueOf(bad));
        site.option("blogdescription", TextNode.valueOf("D " + bad));
        PageSites.Site probe = sites().site(PROBE_THEME);
        PageSites.Site searched = sites().site("qwapiq");
        String query = "\"><img src=x onerror=1> 'y' {site.name} </title><script>x</script> & <b>";
        String search = "/?s=" + URLEncoder.encode(query, StandardCharsets.UTF_8);
        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
            for (String path : List.of("/", "/nope/")) {
                RawHttp.Answer answer = site.get(path, "");
                assertThat(body(answer))
                        .as(path)
                        .isEqualTo("<header class=\"site-header\"><p class=\"site-title\"><a href=\"" + site.home
                                + "/\">" + shown + "</a></p>" + headerImage(site, "qwapiq", true) + "</header>\n"
                                + "<main id=\"main\">\nqwapiq index\n</main>\n"
                                + footerLine(site, "D " + shown, "qwapiq"));
                assertThat(answer.text())
                        .contains(
                                path.equals("/")
                                        ? "<title>" + shown + " &#8211; D " + shown + "</title>"
                                        : "<title>Page not found &#8211; " + shown + "</title>");
            }
            // a search query: the tag's value escaped for an attribute, the plain text escaped by Qute
            assertThat(probe(probe, search))
                    .contains("searchQuery=&quot;&gt;&lt;img src=x onerror=1&gt; &#039;y&#039; {site.name}"
                            + " &lt;/title&gt;&lt;script&gt;x&lt;/script&gt; &amp; &lt;b&gt;\n")
                    .contains("searchText=&quot;&gt;&lt;img src=x onerror=1&gt; &#39;y&#39; {site.name}"
                            + " &lt;/title&gt;&lt;script&gt;x&lt;/script&gt; &amp; &lt;b&gt;\n")
                    .contains(" " + probe.home + "/wp-content/themes/" + PROBE_THEME + "/script ");
            assertThat(searched.get(search, "").text())
                    .contains("<title>Search Results for &#8220;&quot;&gt;&lt;img src=x onerror=1&gt; &#039;y&#039;"
                            + " {site.name} &lt;/title&gt;&lt;script&gt;x&lt;/script&gt; &amp; &lt;b&gt;&#8221;"
                            + " &#8211; Test</title>");
            // a header image mod with a refused protocol prints no image
            searched.option(
                    "theme_mods_qwapiq",
                    JsonNodeFactory.instance.objectNode().put("header_image", "javascript:alert(1)"));
            assertThat(body(searched.get("/", "")))
                    .startsWith("<header class=\"site-header\"><p class=\"site-title\"><a href=\"" + searched.home
                            + "/\">Test</a></p></header>\n");
        });
    }

    @Test
    void shellsThatMisuseTheBody() throws Exception {
        PageSites.Site twice = sites().site("qwapiqtwice");
        int before = counted.count();
        RawHttp.Answer page = twice.get(SINGLE, FooterFlag.HEADER);
        assertThat(page.status()).isEqualTo(200);
        String text = page.text();
        // the template rendered once, printed twice; the footer started once the body was done
        assertThat(counted.count()).isEqualTo(before + 1);
        assertThat(text).contains("<main id=\"main\">\n<p>counted</p>\n<p>counted</p>\n</main>\n");
        assertThat(text).contains(FooterFlag.STARTED);
        // the head printed twice: the same bytes twice, nothing else between the charset line and the head's end
        String head = PageSites.head(page, HeadLines.CHARSET);
        assertThat(head.length() % 2).isZero();
        assertThat(head.substring(0, head.length() / 2)).isEqualTo(head.substring(head.length() / 2));
        assertThat(head).contains("<title>First post &#8211; Test</title>");
        PageSites.Site single = sites().site("qwapiq");
        assertThat(head.substring(0, head.length() / 2))
                .isEqualTo(PageSites.head(single.get(SINGLE, ""), HeadLines.CHARSET)
                        .replace("themes/qwapiq/", "themes/qwapiqtwice/")
                        .replace(single.home, twice.home)
                        .replace("postid-" + single.first.value(), "postid-" + twice.first.value())
                        .replace("posts/" + single.first.value(), "posts/" + twice.first.value())
                        .replace("?p=" + single.first.value(), "?p=" + twice.first.value()));
        // a shell that never prints the body: no template is rendered, and the footer has started when the pass ends
        PageSites.Site none = sites().site("qwapiqnobody");
        int then = counted.count();
        RawHttp.Answer bare = none.get(SINGLE, FooterFlag.HEADER);
        assertThat(bare.status()).isEqualTo(200);
        assertThat(counted.count()).isEqualTo(then);
        assertThat(bare.text())
                .contains("<main id=\"main\">\n</main>\n")
                .doesNotContain("counted")
                .contains(FooterFlag.STARTED);
        // a template reaches only the page's data roots: one printing a part of the shell fails
        RawHttp.Answer slot = sites().site("qwapiqslot").get(SINGLE, "");
        assertThat(slot.status()).isEqualTo(500);
        assertThat(slot.body()).isEmpty();
    }

    // ---- the expected values

    /** The probe's conditional members, those named in {@code on} true. */
    private static String flags(String on) {
        Set<String> set = Set.of(on.split(" "));
        StringBuilder out = new StringBuilder();
        for (String flag : FLAGS) {
            out.append(out.isEmpty() ? "" : " ").append(flag).append('=').append(set.contains(flag));
        }
        return out.append('\n').toString();
    }

    /** The probe's theme file addresses for a theme without a parent. */
    private static String uris(String h, String theme, String parent) {
        String t = h + "/wp-content/themes/" + theme;
        String p = h + "/wp-content/themes/" + parent;
        return "asset=" + t + "/assets/header.png " + t + "/../x " + t + "/a%20b.png " + t + "/script " + t
                + "/assets/header.png " + t + " " + t + "/style.css " + t + "/missing.png\n"
                + "parentAsset=" + p + "/assets/header.png " + p + "/../x " + p + "/a%20b.png " + p + "/script " + p
                + "/assets/header.png " + p + " " + p + "/style.css " + p + "/missing.png\n"
                + "templateUri=" + p + "\n";
    }

    /** A recorded page with this test's host and post id. */
    private static String expected(String name, PageSites.Site site) throws IOException {
        String page =
                Files.readString(Path.of("src/test/resources/pages/qwapiq", name + ".html"), StandardCharsets.UTF_8);
        return page.replace("{H}", site.home).replace("{first}", Long.toString(site.first.value()));
    }

    /** The page's header element and its line end. */
    private static String header(PageSites.Site site, String logo, String theme, boolean high) {
        return "<header class=\"site-header\">" + logo + "<p class=\"site-title\"><a href=\"" + site.home
                + "/\">Test</a></p>" + headerImage(site, theme, high) + "</header>\n";
    }

    /** The default header image of {@code theme}, with or without the high priority. */
    private static String headerImage(PageSites.Site site, String theme, boolean high) {
        return "<img src=\"" + site.home + "/wp-content/themes/" + theme + "/assets/header.png\" width=\"1200\""
                + " height=\"300\" alt=\"\" decoding=\"async\"" + (high ? " fetchpriority=\"high\"" : "") + " />";
    }

    /** The custom logo: linked with {@code alt} on a page other than the front page, else in a span. */
    private static String logo(PageSites.Site site, String alt, boolean linked) {
        String u = uploads(site);
        String image = "<img width=\"1200\" height=\"800\" src=\"" + u + ".png\" class=\"custom-logo\" alt=\"" + alt
                + "\" decoding=\"async\" fetchpriority=\"high\" srcset=\"" + srcset(u) + "\""
                + " sizes=\"(max-width: 1200px) 100vw, 1200px\" />";
        return linked
                ? "<a href=\"" + site.home + "/\" class=\"custom-logo-link\" rel=\"home\">" + image + "</a>"
                : "<span class=\"custom-logo-link\">" + image + "</span>";
    }

    private static String footerLine(PageSites.Site site, String tagline, String theme) {
        return "<footer class=\"site-footer\"><p>" + tagline + "</p><img src=\"" + site.home + "/wp-content/themes/"
                + theme + "/assets/header.png\" alt=\"\" width=\"1200\" height=\"300\"></footer>\n";
    }

    /**
     * The test image's {@code srcset}: its sizes in the order this test's upload stored them (medium, large, medium
     * large: the order WordPress makes them in), where the recorded fixture's rows list them by width.
     */
    private static String srcset(String u) {
        return u + ".png 1200w, " + u + "-300x200.png 300w, " + u + "-1024x683.png 1024w, " + u + "-768x512.png 768w";
    }

    /** The test image's address without {@code .png}: this test's uploads folder. */
    private static String uploads(PageSites.Site site) {
        return site.large.substring(0, site.large.length() - "-1024x683.png".length());
    }

    /** The page from its header to the speculation rules. */
    private static String body(RawHttp.Answer answer) {
        String page = answer.text();
        int start = page.indexOf("<header");
        int end = page.indexOf("<script type=\"speculationrules\">");
        if (start < 0 || end < start) {
            throw new AssertionError("no header in " + page);
        }
        return page.substring(start, end);
    }

    /** The probe shell's text for {@code path}, after one redirect. */
    private static String probe(PageSites.Site site, String path) throws Exception {
        RawHttp.Answer answer = site.get(path, "");
        String location = answer.header("location");
        if ((answer.status() == 301 || answer.status() == 302) && location != null) {
            answer = site.get(location.substring(location.indexOf('/', location.indexOf("//") + 2)), "");
        }
        return answer.text();
    }

    // ---- the fixture

    /** The test image as the first post's featured image. */
    private void thumbnail(PageSites.Site site) {
        Jdbc.update(
                dataSource,
                "update qw_post set meta = " + json() + " where id = ?",
                "{\"_thumbnail_id\": [\"" + site.image + "\"]}",
                site.first.value());
    }

    private String nicename(long user) {
        return (String) Jdbc.rows(dataSource, "select nicename from qw_user_profile where id = ?", user)
                .get(0)
                .get(0);
    }

    /** A published page of 2026-01-04 by the site's administrator. */
    private PostId page(PageSites.Site site, String slug, String title) {
        String guid = "guid-" + UUID.randomUUID();
        Jdbc.update(
                dataSource,
                "insert into qw_post (site_id, type, status, slug, title, content, excerpt, author_id, published_at,"
                        + " created_at, modified_at, comment_status, ping_status, guid) values (?, 'page', 'publish',"
                        + " ?, ?, '', '', ?, " + instant() + ", " + instant() + ", " + instant()
                        + ", 'closed', 'closed', ?)",
                site.id.value(),
                slug,
                title,
                site.admin,
                instantText("2026-01-04T09:00:00Z"),
                instantText("2026-01-04T09:00:00Z"),
                instantText("2026-01-04T09:00:00Z"),
                guid);
        return PostId.of(firstId("select id from qw_post where guid = ?", guid));
    }

    private long term(PageSites.Site site, String taxonomy, String name, String slug) {
        Jdbc.update(
                dataSource,
                "insert into qw_term (site_id, taxonomy, name, slug, parent_id, description) values (?, ?, ?, ?, null,"
                        + " '')",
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

    private void assign(PageSites.Site site, PostId post, long term) {
        Jdbc.update(
                dataSource,
                "insert into qw_term_assignment (site_id, post_id, term_id) values (?, ?, ?)",
                site.id.value(),
                post.value(),
                term);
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

    @Inject
    Counted counted;

    private PageSites sites() {
        return new PageSites(server, dataSource, sites, scope, options, system, media);
    }

    /** The test block {@code qwcount/once}: prints a paragraph and counts how often it was rendered. */
    @ApplicationScoped
    @Unremovable
    public static class Counted implements BlockRenderer {

        private final AtomicInteger renders = new AtomicInteger();

        @Override
        public String blockName() {
            return "qwcount/once";
        }

        @Override
        public String render(BlockRenderContext context) {
            renders.incrementAndGet();
            return "<p>counted</p>";
        }

        int count() {
            return renders.get();
        }
    }

    /** The {@code qwcount/once} block type. */
    @ApplicationScoped
    public static class CountedType implements BlockTypeProvider {

        @Override
        public List<BlockType> blockTypes() {
            return List.of(BlockType.builder("qwcount/once")
                    .attributes(JsonNodeFactory.instance.objectNode())
                    .build());
        }
    }

    /** With the {@code x-case: footer-flag} header, a footer comment telling whether the page's footer has started. */
    @ApplicationScoped
    public static class FooterFlag implements FooterContributor {

        static final String HEADER = "x-case: footer-flag\r\n";
        static final String STARTED = "<!-- footer started: true -->";

        @Inject
        BlockRenders renders;

        @Inject
        CurrentVertxRequest current;

        @Override
        public PagePosition position(PageContext page) {
            return new PagePosition(1, 0);
        }

        @Override
        public String footer(PageContext page) {
            if (current.getCurrent() == null
                    || !"footer-flag".equals(current.getCurrent().request().getHeader("x-case"))) {
                return "";
            }
            return "<!-- footer started: " + renders.scope().footerStarted() + " -->";
        }
    }
}
