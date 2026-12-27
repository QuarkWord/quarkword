package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.Arc;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.stream.Stream;
import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.front.FrontRequest;
import org.quarkword.front.FrontResolver;
import org.quarkword.front.Viewer;
import org.quarkword.multisite.NewSite;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.posts.PageTemplates;
import org.quarkword.security.QuarkWordPrincipal;
import org.quarkword.security.SystemIdentity;
import org.quarkword.theme.ResolvedTemplate;
import org.quarkword.theme.TemplateResolver;

/**
 * The template WordPress 7.1.3's template loader settles on, on both databases: real front-end requests of sites with
 * {@code /%postname%/} permalinks, resolved against the active theme's Qute templates (each standing for the PHP file
 * of the same name), its block template files, its parent's and the site's stored templates. Each expected winner is
 * the one WordPress chose for the same theme files, rows and request, a recorded PHP winner written as its Qute
 * template ({@code qwhybrid/single.php} as {@code qute/single.html} of {@code qwhybrid}).
 *
 * <p>The application holds {@code qwhybrid}, {@code qwclassicb} and {@code qwclassicjson} as copied, and these child
 * themes of {@code qwhybrid}: {@code qwhybridkid} with Qute {@code page}, {@code index}, {@code archive} and
 * {@code category} templates; {@code qwhtmlkid} with a Qute {@code archive} and block templates {@code single} (with a
 * template part), {@code archive}, {@code page-\u65e5\u672c}, its encoded twin, an encoded tag template and a nested
 * {@code sub/page-about}; {@code qwemptykid} with an empty block template {@code single}. {@code qwclassicnoindex} and
 * {@code qwjsonnoindex} are {@code qwclassicb} and {@code qwclassicjson} with an {@code index.php} presence file in
 * place of their Qute index template.
 */
class TemplateResolverDbTest {

    static final String JAR_THEMES = "src/test/resources/jar-themes/";
    static final String THEMES = "META-INF/quarkword/themes/";
    static final String DATE = "2026-01-05T08:00:00Z";

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    TemplateResolverDbTest::themes, TemplateResolverDbTest.class, Bounded.class, Jdbc.class)
            .overrideConfigKey("quarkword.theme.default", "qwhybrid");

    /** The themes: three copied whole, the child themes and the two copies without a Qute index template. */
    static void themes(JavaArchive jar) {
        for (String theme : List.of("qwhybrid", "qwclassicb", "qwclassicjson")) {
            copy(jar, theme, theme, path -> true);
        }
        copy(jar, "qwclassicb", "qwclassicnoindex", path -> !path.equals("qute/index.html"));
        copy(jar, "qwclassicjson", "qwjsonnoindex", path -> !path.equals("qute/index.html"));
        jar.addAsResource(Path.of(JAR_THEMES + "qwhybridkid/style.css").toFile(), THEMES + "qwhybridkid/style.css");
        Map<String, String> extra = new LinkedHashMap<>();
        extra.put("qwclassicnoindex/index.php", "<?php\n");
        extra.put("qwjsonnoindex/index.php", "<?php\n");
        for (String name : List.of("page", "index", "archive", "category")) {
            extra.put("qwhybridkid/qute/" + name + ".html", "qwhybridkid qute " + name);
        }
        extra.put("qwhtmlkid/style.css", kidStyle("QW Html Kid"));
        extra.put(
                "qwhtmlkid/templates/single.html",
                "<!-- wp:template-part {\"slug\":\"header\"} /-->" + para("qwhtmlkid file single") + "\n");
        extra.put("qwhtmlkid/qute/archive.html", "qwhtmlkid qute archive");
        extra.put("qwhtmlkid/qute/ab:c.html", "qwhtmlkid qute ab:c");
        extra.put("qwhtmlkid/templates/archive.html", para("qwhtmlkid file archive") + "\n");
        extra.put("qwhtmlkid/templates/page-\u65e5\u672c.html", para("qwhtmlkid file decoded") + "\n");
        extra.put("qwhtmlkid/templates/page-%e6%97%a5%e6%9c%ac.html", para("qwhtmlkid file encoded") + "\n");
        extra.put("qwhtmlkid/templates/tag-%e6%97%a5%e6%9c%ac.html", para("qwhtmlkid file encoded tag") + "\n");
        extra.put("qwhtmlkid/templates/sub/page-about.html", para("qwhtmlkid file nested") + "\n");
        extra.put("qwemptykid/style.css", kidStyle("QW Empty Kid"));
        extra.put("qwemptykid/templates/single.html", "");
        extra.forEach((path, text) -> jar.addAsResource(new StringAsset(text), THEMES + path));
    }

    private static void copy(JavaArchive jar, String from, String to, java.util.function.Predicate<String> keep) {
        Path root = Path.of(JAR_THEMES + from);
        try (Stream<Path> files = Files.walk(root)) {
            files.filter(Files::isRegularFile).forEach(file -> {
                String path = root.relativize(file).toString();
                if (keep.test(path)) {
                    jar.addAsResource(file.toFile(), THEMES + to + "/" + path);
                }
            });
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String kidStyle(String name) {
        return "/*\nTheme Name: " + name + "\nTemplate: qwhybrid\nVersion: 1.0\n*/\n";
    }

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
    PageTemplates pageTemplates;

    @Inject
    FrontResolver front;

    @Inject
    TemplateResolver resolver;

    final List<String> logged = new CopyOnWriteArrayList<>();

    final Handler recorder = new Handler() {
        @Override
        public void publish(LogRecord record) {
            if (record.getLevel().intValue() > Level.FINE.intValue()) {
                logged.add(record.getLoggerName() + ": " + record.getMessage());
            }
        }

        @Override
        public void flush() {}

        @Override
        public void close() {}
    };

    @BeforeEach
    void listen() {
        logged.clear();
        Logger.getLogger("org.quarkword").addHandler(recorder);
    }

    @AfterEach
    void stop() {
        Logger.getLogger("org.quarkword").removeHandler(recorder);
    }

    @Test
    void hybridSlices() throws Exception {
        Site site = site("qwhybrid", "qwhybrid");
        PostId about = site.page("about");
        site.page("other");
        long news = site.term("category", "News", "news");
        site.assign(site.hello, news);
        site.assign(site.hello, site.term("post_tag", "t1", "t1"));

        assertThat(site.win("/hello-world/")).isEqualTo(qute("single", "qwhybrid", "single"));
        assertThat(site.win("/about/")).isEqualTo(qute("page", "qwhybrid", "page-about"));
        assertThat(site.win("/", Map.of("page_id", id(about)))).isEqualTo(qute("page", "qwhybrid", "page-about"));
        assertThat(site.win("/other/")).isEqualTo(file("page", "qwhybrid//page", para("qwhybrid file page") + "\n"));
        assertThat(site.win("/category/news/"))
                .isEqualTo(file("category", "qwhybrid//category-news", para("qwhybrid file category-news") + "\n"));
        assertThat(site.win("/category/uncategorized/")).isEqualTo(qute("category", "qwhybrid", "category"));
        assertThat(site.win("/tag/t1/"))
                .isEqualTo(file("archive", "qwhybrid//archive", para("qwhybrid file archive") + "\n"));
        assertThat(site.win("/no-such-thing/")).isEqualTo(qute("404", "qwhybrid", "404"));
        assertThat(site.win("/")).isEqualTo(file("home", "qwhybrid//index", para("qwhybrid file index") + "\n"));
        assertThat(site.win("/", Map.of("s", "hello")))
                .isEqualTo(file("index", "qwhybrid//index", para("qwhybrid file index") + "\n"));
    }

    @Test
    void childSlotRule() throws Exception {
        // a Qute template of the child over the parent's block template of the same name
        Site kid = site("qwhybridkid", "qwhybrid");
        kid.page("other");
        kid.assign(kid.hello, kid.term("category", "News", "news"));
        kid.assign(kid.hello, kid.term("post_tag", "t1", "t1"));
        assertThat(kid.win("/tag/t1/")).isEqualTo(qute("archive", "qwhybridkid", "archive"));
        assertThat(kid.win("/2026/")).isEqualTo(qute("archive", "qwhybridkid", "archive"));
        assertThat(kid.win("/", Map.of("s", "hello"))).isEqualTo(qute("index", "qwhybridkid", "index"));
        assertThat(kid.win("/other/")).isEqualTo(qute("page", "qwhybridkid", "page"));
        // a more specific parent block template still wins
        assertThat(kid.win("/category/news/"))
                .isEqualTo(file("category", "qwhybridkid//category-news", para("qwhybrid file category-news") + "\n"));
        assertThat(kid.win("/category/uncategorized/")).isEqualTo(qute("category", "qwhybridkid", "category"));
        // the parent's stored single is not the child's; the parent's Qute single answers
        kid.row("single", null, "qwhybrid");
        assertThat(kid.win("/hello-world/")).isEqualTo(qute("single", "qwhybrid", "single"));

        // a database template of the child is never dropped
        Site stored = site("qwhybridkid", "qwhybrid");
        stored.page("other");
        stored.row("page", null, "qwhybridkid");
        assertThat(stored.win("/other/")).isEqualTo(row("page", "qwhybridkid//page", para("db page")));

        // the child's own block templates
        Site html = site("qwhtmlkid", "qwhybrid");
        html.page("other");
        html.page("about");
        html.page("%e6%97%a5%e6%9c%ac");
        html.assign(html.hello, html.term("post_tag", "t1", "t1"));
        html.assign(html.hello, html.term("post_tag", "\u65e5\u672c", "%e6%97%a5%e6%9c%ac"));
        assertThat(html.win("/hello-world/"))
                .isEqualTo(file(
                        "single",
                        "qwhtmlkid//single",
                        "<!-- wp:template-part {\"slug\":\"header\",\"theme\":\"qwhtmlkid\"} /-->"
                                + para("qwhtmlkid file single") + "\n"));
        assertThat(html.win("/tag/t1/"))
                .isEqualTo(file("archive", "qwhtmlkid//archive", para("qwhtmlkid file archive") + "\n"));
        assertThat(html.win("/other/")).isEqualTo(file("page", "qwhtmlkid//page", para("qwhybrid file page") + "\n"));
        assertThat(html.win("/", Map.of("s", "hello")))
                .isEqualTo(file("index", "qwhtmlkid//index", para("qwhybrid file index") + "\n"));
        assertThat(html.win("/%E6%97%A5%E6%9C%AC/"))
                .isEqualTo(file("page", "qwhtmlkid//page-\u65e5\u672c", para("qwhtmlkid file decoded") + "\n"));
        assertThat(html.win("/tag/%E6%97%A5%E6%9C%AC/"))
                .isEqualTo(file("tag", "qwhtmlkid//tag-%e6%97%a5%e6%9c%ac", para("qwhtmlkid file encoded tag") + "\n"));
        // a nested block template is no page-about template: the parent's Qute page-about answers
        assertThat(html.win("/about/")).isEqualTo(qute("page", "qwhybrid", "page-about"));
    }

    @Test
    void pageTemplateMeta() throws Exception {
        Site site = site("qwhybrid", "qwhybrid");
        PostId classic = site.page("other");
        site.template(classic, "page-templates/classic-tpl.php");
        assertThat(site.win("/other/")).isEqualTo(qute("page", "qwhybrid", "page-templates/classic-tpl"));
        site.template(site.hello, "tpl-posts");
        assertThat(site.win("/hello-world/"))
                .isEqualTo(file("single", "qwhybrid//tpl-posts", para("qwhybrid file tpl-posts") + "\n"));
        site.template(classic, "tpl-posts");
        assertThat(site.win("/other/"))
                .isEqualTo(file("page", "qwhybrid//tpl-posts", para("qwhybrid file tpl-posts") + "\n"));
        // a page template the theme offers to pages only, used on a post
        site.template(site.hello, "tpl-default");
        assertThat(site.win("/hello-world/"))
                .isEqualTo(file("single", "qwhybrid//tpl-default", para("qwhybrid file tpl-default") + "\n"));
        // a stored template the Site Editor made from a suggestion is not offered, yet a post naming it still uses it
        PostId suggestion = site.row("tpl-sugg", null, "qwhybrid");
        site.meta(suggestion, "{\"is_wp_suggestion\": [\"1\"]}");
        site.template(site.hello, "tpl-sugg");
        assertThat(site.win("/hello-world/")).isEqualTo(row("single", "qwhybrid//tpl-sugg", para("db tpl-sugg")));

        // on a page that has its own Qute page-about template
        Map<String, ResolvedTemplateSeen> about = new LinkedHashMap<>();
        about.put("archive", file("page", "qwhybrid//archive", para("qwhybrid file archive") + "\n"));
        about.put("index", file("page", "qwhybrid//index", para("qwhybrid file index") + "\n"));
        about.put("index.php", file("page", "qwhybrid//index", para("qwhybrid file index") + "\n"));
        ResolvedTemplateSeen own = qute("page", "qwhybrid", "page-about");
        for (String value : List.of(
                "404",
                "nothing-here",
                "default",
                "../../index",
                "header",
                // a file of the theme and a core compatibility file name no template: the next candidate answers
                "templates/index.html",
                "header.php")) {
            about.put(value, own);
        }
        for (Map.Entry<String, ResolvedTemplateSeen> entry : about.entrySet()) {
            PostId page = site.page("about");
            site.template(page, entry.getKey());
            assertThat(site.win("/", Map.of("page_id", id(page))))
                    .as("page template %s", entry.getKey())
                    .isEqualTo(entry.getValue());
        }

        // a static front page with a page template
        Site front = site("qwhybrid", "qwhybrid");
        PostId frontPage = front.page("front");
        PostId blog = front.page("blog");
        front.template(frontPage, "tpl-default");
        front.option("show_on_front", TextNode.valueOf("page"));
        front.option("page_on_front", number(frontPage.value()));
        front.option("page_for_posts", number(blog.value()));
        assertThat(front.win("/"))
                .isEqualTo(file("page", "qwhybrid//tpl-default", para("qwhybrid file tpl-default") + "\n"));
    }

    @Test
    void databaseTemplates() throws Exception {
        Site single = site("qwhybrid", "qwhybrid");
        single.row("single", null, "qwhybrid");
        assertThat(single.win("/hello-world/")).isEqualTo(row("single", "qwhybrid//single", para("db single")));

        Site specific = site("qwhybrid", "qwhybrid");
        specific.row("single-post-hello-world", null, "qwhybrid");
        specific.row("index", null, "qwhybrid");
        assertThat(specific.win("/hello-world/"))
                .isEqualTo(row("single", "qwhybrid//single-post-hello-world", para("db single-post-hello-world")));

        Site privacy = site("qwhybrid", "qwhybrid");
        PostId policy = privacy.page("privacy-policy");
        privacy.option("wp_page_for_privacy_policy", number(policy.value()));
        privacy.row("privacy-policy", null, "qwhybrid");
        assertThat(privacy.win("/privacy-policy/"))
                .isEqualTo(row("privacypolicy", "qwhybrid//privacy-policy", para("db privacy-policy")));

        Site front = site("qwhybrid", "qwhybrid");
        PostId frontPage = front.page("front");
        PostId blog = front.page("blog");
        front.template(frontPage, "tpl-default");
        front.option("show_on_front", TextNode.valueOf("page"));
        front.option("page_on_front", number(frontPage.value()));
        front.option("page_for_posts", number(blog.value()));
        front.row("front-page", null, "qwhybrid");
        assertThat(front.win("/")).isEqualTo(row("frontpage", "qwhybrid//front-page", para("db front-page")));

        // a slug that decodes to a byte that is not UTF-8: the byte is stripped for the stored templates
        Site badByte = site("qwhybrid", "qwhybrid");
        PostId post = badByte.post("post", "a%e6");
        badByte.row("single-post-a", null, "qwhybrid");
        assertThat(badByte.win("/", Map.of("p", id(post))))
                .isEqualTo(row("single", "qwhybrid//single-post-a", para("db single-post-a")));
    }

    @Test
    void classicThemes() throws Exception {
        Site classic = site("qwclassicb", "qwclassicb");
        assertThat(classic.win("/hello-world/")).isEqualTo(qute("single", "qwclassicb", "single"));
        // a stored template of a theme without block-templates support is never used
        classic.row("single", null, "qwclassicb");
        assertThat(classic.win("/hello-world/")).isEqualTo(qute("single", "qwclassicb", "single"));

        Site json = site("qwclassicjson", "qwclassicjson");
        json.page("about");
        json.row("single", null, "qwclassicjson");
        assertThat(json.win("/hello-world/")).isEqualTo(row("single", "qwclassicjson//single", para("db single")));
        assertThat(json.win("/about/")).isEqualTo(qute("index", "qwclassicjson", "index"));

        // without a Qute index template and without block-templates support nothing is found
        Site none = site("qwclassicnoindex", "qwclassicnoindex");
        assertThat(none.win("/", Map.of("s", "hello"))).isEqualTo(none("index"));
        assertThat(none.win("/hello-world/")).isEqualTo(qute("single", "qwclassicnoindex", "single"));
    }

    @Test
    void emptyAndMissing() throws Exception {
        // an empty block template file
        Site empty = site("qwemptykid", "qwhybrid");
        assertThat(empty.win("/hello-world/")).isEqualTo(file("single", "qwemptykid//single", ""));
        assertThat(empty.win("/hello-world/", Map.of(), empty.admin()))
                .isEqualTo(alert("single", "qwemptykid//single", "theme", ""));
        ResolvedTemplate.Block block = (ResolvedTemplate.Block) empty.resolve("/hello-world/", Map.of(), empty.admin());
        assertThat(block.template().title()).isEqualTo("Single Posts");

        // an empty stored template with a theme file: its raw text for visitors, the alert for users
        Site anon = site("qwhybrid", "qwhybrid");
        anon.page("other");
        anon.row("page", "", "qwhybrid");
        assertThat(anon.win("/other/")).isEqualTo(row("page", "qwhybrid//page", para("qwhybrid file page") + "\n"));
        assertThat(anon.win("/other/", Map.of(), anon.admin()))
                .isEqualTo(alert("page", "qwhybrid//page", "custom", ""));
        Site kid = site("qwhtmlkid", "qwhybrid");
        kid.row("single", "", "qwhtmlkid");
        assertThat(kid.win("/hello-world/"))
                .isEqualTo(row(
                        "single",
                        "qwhtmlkid//single",
                        "<!-- wp:template-part {\"slug\":\"header\"} /-->" + para("qwhtmlkid file single") + "\n"));

        // an empty stored template without a theme file stays empty
        Site nofile = site("qwhybrid", "qwhybrid");
        nofile.row("single-post", "", "qwhybrid");
        assertThat(nofile.win("/hello-world/")).isEqualTo(row("single", "qwhybrid//single-post", ""));
        assertThat(nofile.win("/hello-world/", Map.of(), nofile.admin()))
                .isEqualTo(alert("single", "qwhybrid//single-post", "custom", ""));

        // one space is not empty; 0 is
        Site space = site("qwhybrid", "qwhybrid");
        space.page("other");
        space.row("page", " ", "qwhybrid");
        assertThat(space.win("/other/")).isEqualTo(row("page", "qwhybrid//page", " "));
        Site zero = site("qwhybrid", "qwhybrid");
        zero.row("single-post", "0", "qwhybrid");
        assertThat(zero.win("/hello-world/")).isEqualTo(row("single", "qwhybrid//single-post", "0"));
        Site zeroFile = site("qwhybrid", "qwhybrid");
        zeroFile.page("other");
        zeroFile.row("page", "0", "qwhybrid");
        assertThat(zeroFile.win("/other/")).isEqualTo(row("page", "qwhybrid//page", para("qwhybrid file page") + "\n"));

        // the index getter finds nothing on a theme with block-templates support: the canvas with no template
        Site canvas = site("qwjsonnoindex", "qwjsonnoindex");
        assertThat(canvas.win("/", Map.of("s", "hello"))).isEqualTo(canvas("index"));
        assertThat(canvas.win("/", Map.of("s", "hello"), canvas.admin())).isEqualTo(canvas("index"));
    }

    @Test
    void hostileNamesNeverLeaveTheTheme() throws Exception {
        Site site = site("qwhybrid", "qwhybrid");
        ResolvedTemplateSeen page = file("page", "qwhybrid//page", para("qwhybrid file page") + "\n");
        List<String> values = List.of(
                "../../index",
                "templates/index.html",
                "header.php",
                "qute/single.html",
                "/etc/passwd",
                "C:x",
                "single.php/../../x",
                "a%2f..%2fb",
                "single.php\u0000",
                "x\u0000y",
                "a".repeat(2048),
                "a".repeat(2044) + ".php",
                "index.PHP",
                "../templates/index",
                "sub/../../x",
                ".hidden",
                "x\u0000",
                "HEADER",
                // names WordPress finds as files of the theme, which name no template here
                "./single.php",
                "/single.php",
                "page-templates//classic-tpl.php",
                "page-templates\\classic-tpl.php");
        for (String value : values) {
            String label = value.length() > 64 ? "a long name" : value.replace("\u0000", "\\0");
            PostId other = site.page("other");
            site.template(other, value);
            ResolvedTemplateSeen won = Bounded.bounded(
                    label, value.length() + 1, () -> site.winQuietly("/", Map.of("page_id", id(other))));
            assertThat(won).as(label).isEqualTo(page);
        }
        // a child's Qute template whose name holds a colon names nothing either
        Site kid = site("qwhtmlkid", "qwhybrid");
        PostId other = kid.page("other");
        kid.template(other, "ab:c.php");
        assertThat(kid.win("/", Map.of("page_id", id(other))))
                .isEqualTo(file("page", "qwhtmlkid//page", para("qwhybrid file page") + "\n"));
        // post slugs that decode to paths
        for (String slug : List.of("a%2f..%2fb", ".%2fx", "x%2f")) {
            PostId post = site.post("post", slug);
            assertThat(site.win("/", Map.of("p", id(post)))).as(slug).isEqualTo(qute("single", "qwhybrid", "single"));
        }
        assertThat(logged).isEmpty();
    }

    @Test
    void eachSiteResolvesItsOwnTemplates() throws Exception {
        Site stored = site("qwhybrid", "qwhybrid");
        stored.row("single", null, "qwhybrid");
        Site classic = site("qwclassicb", "qwclassicb");
        classic.row("single", null, "qwclassicb");
        Site plain = site("qwhybrid", "qwhybrid");
        List<Site> order = List.of(stored, classic, plain);
        List<ResolvedTemplateSeen> expected = List.of(
                row("single", "qwhybrid//single", para("db single")),
                qute("single", "qwclassicb", "single"),
                qute("single", "qwhybrid", "single"));
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<List<String>>> runs = new ArrayList<>();
            for (int thread = 0; thread < 2; thread++) {
                int offset = thread;
                runs.add(pool.submit(() -> {
                    List<String> wrong = new ArrayList<>();
                    for (int i = 0; i < 100; i++) {
                        int which = (i + offset) % order.size();
                        ResolvedTemplateSeen won = order.get(which).win("/hello-world/");
                        if (!won.equals(expected.get(which))) {
                            wrong.add(which + ": " + won);
                        }
                    }
                    return wrong;
                }));
            }
            for (Future<List<String>> run : runs) {
                assertThat(run.get()).isEmpty();
            }
        } finally {
            pool.shutdownNow();
        }
    }

    // ---- what a resolution is compared as

    /**
     * A resolved template as the tests compare it: the getter type, the kind, what was found (a block template's id
     * and source; a Qute template's theme and path) and the content (a block template's; a Qute template's name).
     */
    record ResolvedTemplateSeen(String type, String kind, String found, String content, boolean alert) {}

    static ResolvedTemplateSeen seen(ResolvedTemplate resolved) {
        return switch (resolved) {
            case ResolvedTemplate.Block b ->
                new ResolvedTemplateSeen(
                        b.type(),
                        "block",
                        b.template().id() + " " + b.template().source(),
                        b.content(),
                        b.emptyAlert());
            case ResolvedTemplate.Qute q ->
                new ResolvedTemplateSeen(
                        q.type(),
                        "qute",
                        q.theme().stylesheet() + " " + q.file().path(),
                        q.name(),
                        false);
            case ResolvedTemplate.Canvas c -> new ResolvedTemplateSeen(c.type(), "canvas", "", "", false);
            case ResolvedTemplate.None n -> new ResolvedTemplateSeen(n.type(), "none", "", "", false);
        };
    }

    /** A block template file of the theme or its parent. */
    static ResolvedTemplateSeen file(String type, String id, String content) {
        return new ResolvedTemplateSeen(type, "block", id + " theme", content, false);
    }

    /** A stored block template. */
    static ResolvedTemplateSeen row(String type, String id, String content) {
        return new ResolvedTemplateSeen(type, "block", id + " custom", content, false);
    }

    /** An empty block template for a logged-in viewer. */
    static ResolvedTemplateSeen alert(String type, String id, String source, String content) {
        return new ResolvedTemplateSeen(type, "block", id + " " + source, content, true);
    }

    /** The Qute template {@code qute/<name>.html} of {@code theme}. */
    static ResolvedTemplateSeen qute(String type, String theme, String name) {
        return new ResolvedTemplateSeen(type, "qute", theme + " qute/" + name + ".html", name, false);
    }

    static ResolvedTemplateSeen canvas(String type) {
        return new ResolvedTemplateSeen(type, "canvas", "", "", false);
    }

    static ResolvedTemplateSeen none(String type) {
        return new ResolvedTemplateSeen(type, "none", "", "", false);
    }

    static String para(String text) {
        return "<!-- wp:paragraph --><p>" + text + "</p><!-- /wp:paragraph -->";
    }

    private static String id(PostId post) {
        return Long.toString(post.value());
    }

    private static JsonNode number(long value) {
        return JsonNodeFactory.instance.numberNode(value);
    }

    // ---- the fixture

    /** A new site with {@code /%postname%/} permalinks, posts on the front, {@code stylesheet} active and a post. */
    private Site site(String stylesheet, String template) throws Exception {
        String domain = "resolve-" + UUID.randomUUID().toString().substring(0, 8) + ".test";
        SiteId id = system.call(
                () -> sites.create(NewSite.of(domain, "/", "Resolve")).id());
        Site site = new Site(id);
        site.option("permalink_structure", TextNode.valueOf("/%postname%/"));
        site.option("show_on_front", TextNode.valueOf("posts"));
        site.option("stylesheet", TextNode.valueOf(stylesheet));
        site.option("template", TextNode.valueOf(template));
        ThemeApp.settleSeeding(site.id);
        site.author = site.user("administrator");
        site.hello = site.post("post", "hello-world");
        site.assign(
                site.hello,
                firstId(
                        "select id from qw_term where site_id = ? and taxonomy = 'category' and slug = 'uncategorized'",
                        id.value()));
        return site;
    }

    /** One test site: its id, its administrator and its {@code hello-world} post. */
    final class Site {

        final SiteId id;
        long author;
        PostId hello;

        Site(SiteId id) {
            this.id = id;
        }

        ResolvedTemplateSeen win(String path) throws Exception {
            return win(path, Map.of());
        }

        ResolvedTemplateSeen win(String path, Map<String, String> query) throws Exception {
            return win(path, query, Viewer.anonymous());
        }

        ResolvedTemplateSeen win(String path, Map<String, String> query, Viewer viewer) throws Exception {
            return seen(resolve(path, query, viewer));
        }

        /** As {@link #win(String, Map)}, for use inside a bounded block. */
        ResolvedTemplateSeen winQuietly(String path, Map<String, String> query) {
            try {
                return win(path, query);
            } catch (RuntimeException e) {
                throw e;
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }

        ResolvedTemplate resolve(String path, Map<String, String> query, Viewer viewer) throws Exception {
            return scope.call(id, () -> {
                Arc.container().instance(CurrentIdentityAssociation.class).get().setIdentity(viewer.identity());
                Map<String, List<String>> parameters = new LinkedHashMap<>();
                query.forEach((name, value) -> parameters.put(name, List.of(value)));
                FrontRequest request = front.resolve(path, parameters, viewer);
                return resolver.resolve(request, viewer);
            });
        }

        /** The site's administrator, logged in. */
        Viewer admin() {
            String subject = "user-" + author;
            return new Viewer(
                    Optional.of(UserId.of(author)),
                    QuarkusSecurityIdentity.builder()
                            .setPrincipal(new QuarkusPrincipal(subject))
                            .addAttribute(
                                    QuarkWordPrincipal.ATTRIBUTE, new QuarkWordPrincipal(UserId.of(author), subject))
                            .build());
        }

        void option(String name, JsonNode value) {
            scope.run(id, () -> options.set(id, name, value, true));
        }

        void template(PostId post, String template) {
            scope.run(id, () -> system.run(() -> pageTemplates.set(post, template)));
        }

        PostId page(String slug) {
            return post("page", slug);
        }

        /** A published post row written past the services, dated {@link #DATE}, by the site's administrator. */
        PostId post(String type, String slug) {
            String guid = "guid-" + UUID.randomUUID();
            Jdbc.update(
                    dataSource,
                    "insert into qw_post (site_id, type, status, slug, title, content, excerpt, author_id,"
                            + " published_at, created_at, modified_at, comment_status, ping_status, guid) values"
                            + " (?, ?, 'publish', ?, ?, 'hello', '', ?, " + instant() + ", " + instant() + ", "
                            + instant() + ", 'open', 'open', ?)",
                    id.value(),
                    type,
                    slug,
                    slug,
                    author,
                    instantText(DATE),
                    instantText(DATE),
                    instantText(DATE),
                    guid);
            return PostId.of(firstId("select id from qw_post where guid = ?", guid));
        }

        /**
         * A published {@code wp_template} row titled {@code slug} under each theme term, holding {@code content}, or
         * a paragraph {@code db <slug>} when it is {@code null}, as WordPress's runs stored them.
         */
        PostId row(String slug, String content, String... themes) {
            String guid = "guid-" + UUID.randomUUID();
            Jdbc.update(
                    dataSource,
                    "insert into qw_post (site_id, type, status, slug, title, content, excerpt, published_at,"
                            + " created_at, modified_at, comment_status, ping_status, guid) values (?, 'wp_template',"
                            + " 'publish', ?, ?, ?, '', " + instant() + ", " + instant() + ", " + instant()
                            + ", 'closed', 'closed', ?)",
                    id.value(),
                    slug,
                    slug,
                    content == null ? para("db " + slug) : content,
                    instantText(DATE),
                    instantText(DATE),
                    instantText(DATE),
                    guid);
            PostId post = PostId.of(firstId("select id from qw_post where guid = ?", guid));
            for (String theme : themes) {
                List<List<Object>> known = Jdbc.rows(
                        dataSource,
                        "select id from qw_term where site_id = ? and taxonomy = 'wp_theme' and slug = ?",
                        id.value(),
                        theme);
                long term = known.isEmpty()
                        ? term("wp_theme", theme, theme)
                        : ((Number) known.get(0).get(0)).longValue();
                assign(post, term);
            }
            return post;
        }

        /** Replaces the post's meta object with {@code json}, past the services. */
        void meta(PostId post, String json) {
            Jdbc.update(
                    dataSource,
                    "update qw_post set meta = "
                            + (TestDb.kind().equals("postgresql") ? "cast(? as json)" : "?")
                            + " where id = ?",
                    json,
                    post.value());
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

        void assign(PostId post, long term) {
            Jdbc.update(
                    dataSource,
                    "insert into qw_term_assignment (site_id, post_id, term_id) values (?, ?, ?)",
                    id.value(),
                    post.value(),
                    term);
        }

        /** A user who is a member of the site with {@code role}. */
        long user(String role) {
            String nicename = "user-" + UUID.randomUUID().toString().substring(0, 8);
            String subject = nicename + "-" + UUID.randomUUID();
            Jdbc.update(
                    dataSource,
                    "insert into qw_user_profile (subject, display_name, nicename) values (?, ?, ?)",
                    subject,
                    nicename,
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
