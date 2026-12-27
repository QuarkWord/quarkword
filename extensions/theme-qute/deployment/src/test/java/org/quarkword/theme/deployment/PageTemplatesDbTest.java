package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.theme.deployment.Bounded.bounded;

import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.stream.Stream;
import org.jboss.shrinkwrap.api.asset.ByteArrayAsset;
import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.theme.PageTemplateCatalog;
import org.quarkword.multisite.NewSite;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.posts.PostType;
import org.quarkword.security.SystemIdentity;

/**
 * The page templates the active theme offers per post type, on both databases, as WordPress 7.1.3's
 * {@code get_page_templates} lists them for the same themes, files and rows: the Qute templates with a
 * {@code Template Name} header (each standing for the PHP file of its path, with the same text), the theme's before
 * its parent's, then the block custom templates. The application holds {@code qwclassicb}, {@code qwhybrid} (declaring
 * {@code qwlegacy} compatible) and its child {@code qwhybridkid} with a {@code theme.json} of its own, {@code qwjsonkid}
 * (another child of {@code qwhybrid}), {@code qwheaders} (Qute files with odd headers), {@code qwptparent} and its
 * child {@code qwptkid}, {@code qwptdoc} (a shell with a {@code Template Name} header) and its child
 * {@code qwptdockid}; {@code book} is a public post type and {@code secret} a private one. Rows are written past the
 * services and read by an anonymous visitor.
 */
class PageTemplatesDbTest {

    static final String JAR_THEMES = "src/test/resources/jar-themes/";
    static final String THEMES = "META-INF/quarkword/themes/";

    static final String DATE = "2026-01-01T00:00:00Z";

    /** Every post type asked for: public, private, the attachment type, one not registered, and the empty name. */
    static final List<String> TYPES = List.of("page", "post", "book", "secret", "attachment", "nope", "");

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    PageTemplatesDbTest::themes,
                    PageTemplatesDbTest.class,
                    BookType.class,
                    SecretType.class,
                    Bounded.class,
                    Jdbc.class)
            .overrideConfigKey("quarkword.theme.default", "qwhybrid");

    /** A public type, as the recorded {@code book}. */
    @PostType(
            key = "book",
            publicly = true,
            hasArchive = true,
            rewrite = false,
            supports = {"title", "editor"})
    static final class BookType {}

    /** A type that is not public. */
    @PostType(key = "secret")
    static final class SecretType {}

    /** The themes and the extra files, byte for byte as the php runs had them (each PHP file as its Qute file). */
    static void themes(JavaArchive jar) {
        for (String theme : List.of("qwhybrid", "qwclassicb")) {
            Path root = Path.of(JAR_THEMES + theme);
            try (Stream<Path> files = java.nio.file.Files.walk(root)) {
                files.filter(java.nio.file.Files::isRegularFile)
                        .forEach(file -> jar.addAsResource(
                                file.toFile(),
                                THEMES + theme + "/" + root.relativize(file).toString()));
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }
        jar.addAsResource(Path.of(JAR_THEMES + "qwhybridkid/style.css").toFile(), THEMES + "qwhybridkid/style.css");
        for (String file : List.of("theme.json", "templates/kidtpl.html")) {
            jar.addAsResource(
                    Path.of(JAR_THEMES + "qwhybridkid-json/custom-templates/" + file)
                            .toFile(),
                    THEMES + "qwhybridkid/" + file);
        }
        Map<String, String> extra = new LinkedHashMap<>();
        extra.put("qwhybrid/quarkword-theme.json", "{\"version\": 1, \"compatibleWith\": \"qwlegacy\"}\n");

        extra.put("qwheaders/style.css", "/*\nTheme Name: QW Headers\nVersion: 1.0\n*/\n");
        extra.put("qwheaders/qute/index.html", "qwheaders qute index");
        extra.put(
                "qwheaders/qute/hd/oneline.html",
                "{! Template Name: One Line\nTemplate Post Type: post, page !}\nqwheaders qute hd/oneline");
        extra.put("qwheaders/qute/hd/endmark.html", "{!\nTemplate Name: End Mark !}\n!}\nqwheaders qute hd/endmark");
        extra.put(
                "qwheaders/qute/hd/late.html",
                "{!\n" + "x".repeat(8200) + "\nTemplate Name: Late\n!}\nqwheaders qute hd/late");
        extra.put("qwheaders/qute/hd/empty.html", qute("Template Name:\n", "qwheaders qute hd/empty"));
        extra.put("qwheaders/qute/hd/space.html", qute("Template Name: \n", "qwheaders qute hd/space"));
        extra.put("qwheaders/qute/hd/zero.html", qute("Template Name: 0\n", "qwheaders qute hd/zero"));
        extra.put("qwheaders/qute/hd/zero-tight.html", qute("Template Name:0\n", "qwheaders qute hd/zero-tight"));
        extra.put("qwheaders/qute/hd/zero-float.html", qute("Template Name: 0.0\n", "qwheaders qute hd/zero-float"));
        extra.put("qwheaders/qute/hd/zero-neg.html", qute("Template Name: -0.0\n", "qwheaders qute hd/zero-neg"));
        extra.put(
                "qwheaders/qute/hd/script.html",
                qute("Template Name: <script>alert(1)</script>\n", "qwheaders qute hd/script"));
        extra.put(
                "qwheaders/qute/hd/twice.html",
                qute("Template Name: First\nTemplate Name: Second\n", "qwheaders qute hd/twice"));
        extra.put(
                "qwheaders/qute/hd/types.html",
                qute("Template Name: Odd Types\nTemplate Post Type: Post, page ,BOOK!,,\n", "qwheaders qute hd/types"));
        extra.put(
                "qwheaders/qute/hd/secret.html",
                qute(
                        "Template Name: Secret And Attachment\nTemplate Post Type: secret, attachment\n",
                        "qwheaders qute hd/secret"));
        extra.put(
                "qwheaders/qute/hd/notypes.html",
                qute("Template Name: No Types\nTemplate Post Type:\n", "qwheaders qute hd/notypes"));
        extra.put(
                "qwheaders/qute/hd/crlf.html",
                "{!\r\nTemplate Name: Crlf\r\nTemplate Post Type: post\r\n!}\r\nqwheaders qute hd/crlf");
        extra.put("qwheaders/qute/hd/lower.html", qute("template name: Lower Case\n", "qwheaders qute hd/lower"));
        extra.put("qwheaders/qute/rootpt.html", qute("Template Name: Root\n", "qwheaders qute rootpt"));
        extra.put(
                "qwheaders/qute/page-templates/deep/x.html",
                qute("Template Name: Too Deep\n", "qwheaders qute page-templates/deep/x"));
        extra.put("qwheaders/qute/vendor/v.html", qute("Template Name: Vendor\n", "qwheaders qute vendor/v"));
        extra.put(
                "qwheaders/qute/node_modules/n.html",
                qute("Template Name: Node Modules\n", "qwheaders qute node_modules/n"));
        extra.put(
                "qwheaders/qute/bower_components/b.html",
                qute("Template Name: Bower\n", "qwheaders qute bower_components/b"));
        extra.put("qwheaders/qute/CVS/c.html", qute("Template Name: Cvs\n", "qwheaders qute CVS/c"));
        extra.put("qwheaders/qute/Vendor/v.html", qute("Template Name: Upper Vendor\n", "qwheaders qute Vendor/v"));
        extra.put("qwheaders/qute/o/a.html", qute("Template Name: Order a\n", "qwheaders qute o/a"));
        extra.put("qwheaders/qute/o/a.i.html", qute("Template Name: Order a.i\n", "qwheaders qute o/a.i"));
        extra.put("qwheaders/qute/o/a-b.html", qute("Template Name: Order a-b\n", "qwheaders qute o/a-b"));
        extra.put("qwheaders/qute/o/B.html", qute("Template Name: Order B\n", "qwheaders qute o/B"));
        extra.put("qwheaders/qute/o.html", qute("Template Name: Order o\n", "qwheaders qute o"));
        extra.put("qwheaders/qute/n.html", qute("Template Name: Order n\n", "qwheaders qute n"));
        extra.put(
                "qwheaders/qute/hd/types-zero.html",
                qute("Template Name: Types Zero\nTemplate Post Type: 0\n", "qwheaders qute hd/types-zero"));
        extra.put(
                "qwheaders/qute/hd/nul.html",
                qute("Template Name: Nul\u0000Name\nTemplate Post Type: post\u0000x, page\n", "qwheaders qute hd/nul"));
        extra.put("qwheaders/qute/hd/bang.html", qute("Template Name: A !} B\n", "qwheaders qute hd/bang"));
        extra.put(
                "qwheaders/qute/hd/long.html",
                "{!\nTemplate Name: " + "y".repeat(9000) + "\n!}\nqwheaders qute hd/long");

        extra.put("qwptparent/style.css", "/*\nTheme Name: QW Page Templates Parent\nVersion: 1.0\n*/\n");
        extra.put("qwptparent/qute/index.html", "qwptparent qute index");
        extra.put(
                "qwptparent/qute/page-templates/classic-tpl.html",
                qute(
                        "Template Name: Classic Tpl\nTemplate Post Type: post, page\n",
                        "qwptparent qute page-templates/classic-tpl"));
        extra.put(
                "qwptparent/qute/page-templates/parent-only.html",
                qute("Template Name: Parent Only\n", "qwptparent qute page-templates/parent-only"));
        extra.put(
                "qwptparent/qute/page-templates/retitled.html",
                qute("Template Name: Parent Title\n", "qwptparent qute page-templates/retitled"));
        extra.put("qwptparent/qute/z-parent.html", qute("Template Name: Parent Root\n", "qwptparent qute z-parent"));
        extra.put(
                "qwptkid/style.css", "/*\nTheme Name: QW Page Templates Kid\nTemplate: qwptparent\nVersion: 1.0\n*/\n");
        extra.put("qwptkid/qute/page-templates/classic-tpl.html", "qwptkid qute page-templates/classic-tpl");
        extra.put(
                "qwptkid/qute/page-templates/kid.html",
                qute("Template Name: Kid File\nTemplate Post Type: post, page\n", "qwptkid qute page-templates/kid"));
        extra.put(
                "qwptkid/qute/page-templates/retitled.html",
                qute("Template Name: Kid Title\n", "qwptkid qute page-templates/retitled"));
        extra.put("qwptkid/qute/a-first.html", qute("Template Name: Kid Root\n", "qwptkid qute a-first"));

        extra.put("qwptdoc/style.css", "/*\nTheme Name: QW Page Templates Doc\nVersion: 1.0\n*/\n");
        extra.put("qwptdoc/qute/index.html", "qwptdoc qute index");
        extra.put(
                "qwptdoc/qute/document.html",
                qute("Template Name: Doc Shell\nTemplate Post Type: post\n", "<html>{body}</html>"));
        extra.put("qwptdoc/qute/sub/document.html", qute("Template Name: Sub Document\n", "qwptdoc qute sub/document"));
        extra.put(
                "qwptdoc/qute/page-templates/full.html",
                qute("Template Name: Full Width\n", "qwptdoc qute page-templates/full"));
        extra.put(
                "qwptdockid/style.css",
                "/*\nTheme Name: QW Page Templates Doc Kid\nTemplate: qwptdoc\nVersion: 1.0\n*/\n");
        extra.put("qwptdockid/qute/document.html", qute("Template Name: Kid Shell\n", "<html>{body}</html>"));

        extra.put("qwjsonkid/style.css", "/*\nTheme Name: QW Json Kid\nTemplate: qwhybrid\nVersion: 1.0\n*/\n");
        extra.put(
                "qwjsonkid/theme.json",
                "{\"version\":3,\"customTemplates\":[{},{},{},{\"name\":\"tpl-unlisted\",\"title\":\"No Types\","
                        + "\"postTypes\":[]},{\"name\":\"category-news\",\"title\":\"Upper Page\",\"postTypes\":"
                        + "[\"Page\"]},{\"name\":\"z-int\",\"title\":0},{\"name\":\"z-float\",\"title\":0.0},{\"name\":"
                        + "\"z-neg\",\"title\":-0.0},{\"name\":\"z-str\",\"title\":\"0\"},{\"name\":\"z-empty\","
                        + "\"title\":\"\"},{\"name\":\"z-obj\",\"title\":\"Obj\",\"postTypes\":{\"a\":\"book\"}}]}\n");
        for (String name : List.of("z-int", "z-float", "z-neg", "z-str", "z-empty", "z-obj")) {
            extra.put("qwjsonkid/templates/" + name + ".html", para(name) + "\n");
        }
        extra.forEach((path, text) -> jar.addAsResource(new StringAsset(text), THEMES + path));
        // a name in Latin-1 bytes, not UTF-8
        jar.addAsResource(
                new ByteArrayAsset(qute("Template Name: Lat\u00e9n \u00c3\n", "qwheaders qute hd/latin")
                        .getBytes(java.nio.charset.StandardCharsets.ISO_8859_1)),
                THEMES + "qwheaders/qute/hd/latin.html");
    }

    @Inject
    Sites sites;

    @Inject
    SiteScope scope;

    @Inject
    OptionWrites options;

    @Inject
    SystemIdentity system;

    @Inject
    PageTemplateCatalog catalog;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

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
    void classicQuteTemplates() throws Exception {
        SiteId site = site("qwclassicb", "qwclassicb");
        for (String type : List.of("page", "post", "book")) {
            assertThat(templates(site, type))
                    .as(type)
                    .containsExactlyEntriesOf(map("page-templates/full.php", "Full Width"));
        }
        for (String type : List.of("secret", "attachment", "nope", "")) {
            assertThat(templates(site, type)).as(type).isEmpty();
        }
    }

    @Test
    void hybridLists() throws Exception {
        SiteId site = site("qwhybrid", "qwhybrid");
        listing(
                templates(site, "page"),
                map("page-templates/classic-tpl.php", "Classic Tpl"),
                map("tpl-unlisted", "tpl-unlisted", "category-news", "category-news", "tpl-default", "Default Types"));
        listing(
                templates(site, "post"),
                map("page-templates/classic-tpl.php", "Classic Tpl"),
                map("tpl-posts", "For Posts", "tpl-unlisted", "tpl-unlisted", "category-news", "category-news"));
        listing(templates(site, "book"), map(), map("tpl-unlisted", "tpl-unlisted", "category-news", "category-news"));
        listing(
                templates(site, "attachment"),
                map(),
                map("tpl-unlisted", "tpl-unlisted", "category-news", "category-news"));
        for (String type : List.of("secret", "nope", "")) {
            assertThat(templates(site, type)).as(type).isEmpty();
        }
    }

    @Test
    void childThemeLists() throws Exception {
        SiteId site = site("qwhybridkid", "qwhybrid");
        listing(
                templates(site, "page"),
                map("page-templates/classic-tpl.php", "Classic Tpl"),
                map(
                        "tpl-posts",
                        "tpl-posts",
                        "tpl-unlisted",
                        "tpl-unlisted",
                        "category-news",
                        "category-news",
                        "tpl-default",
                        "Default Types"));
        listing(
                templates(site, "post"),
                map("page-templates/classic-tpl.php", "Classic Tpl"),
                map(
                        "kidtpl",
                        "Kid Tpl",
                        "tpl-posts",
                        "tpl-posts",
                        "tpl-unlisted",
                        "tpl-unlisted",
                        "category-news",
                        "category-news"));
        listing(
                templates(site, "book"),
                map(),
                map("tpl-posts", "tpl-posts", "tpl-unlisted", "tpl-unlisted", "category-news", "category-news"));
    }

    @Test
    void childQuteFilesComeFirstAndHideTheParentsSamePath() throws Exception {
        SiteId site = site("qwptkid", "qwptparent");
        assertThat(templates(site, "page"))
                .containsExactlyEntriesOf(map(
                        "a-first.php",
                        "Kid Root",
                        "page-templates/kid.php",
                        "Kid File",
                        "page-templates/retitled.php",
                        "Kid Title",
                        "page-templates/parent-only.php",
                        "Parent Only",
                        "z-parent.php",
                        "Parent Root"));
        assertThat(templates(site, "post")).containsExactlyEntriesOf(map("page-templates/kid.php", "Kid File"));
        assertThat(templates(site, "book")).isEmpty();
    }

    /**
     * {@code qute/document.html} is the shell printed around every page, never a page template, even with a
     * {@code Template Name} header: WordPress has no shell file and lists a theme's {@code document.php} with such a
     * header like any other, for the post types its {@code Template Post Type} header names (here {@code post} for
     * the parent's shell; the child's has none, so pages). A {@code document.html} one folder down is an ordinary
     * template file.
     */
    @Test
    void theDocumentShellIsNeverAPageTemplate() throws Exception {
        SiteId site = site("qwptdoc", "qwptdoc");
        for (String type : List.of("page", "post")) {
            assertThat(templates(site, type)).as(type).doesNotContainKey("document.php");
        }
        assertThat(templates(site, "page"))
                .containsExactlyEntriesOf(
                        map("page-templates/full.php", "Full Width", "sub/document.php", "Sub Document"));
        assertThat(templates(site, "post")).isEmpty();
        SiteId kid = site("qwptdockid", "qwptdoc");
        assertThat(templates(kid, "page"))
                .containsExactlyEntriesOf(
                        map("page-templates/full.php", "Full Width", "sub/document.php", "Sub Document"));
        assertThat(templates(kid, "post")).isEmpty();
        assertThat(logged).isEmpty();
    }

    @Test
    void childThemeJsonEntries() throws Exception {
        SiteId site = site("qwjsonkid", "qwhybrid");
        listing(
                templates(site, "page"),
                map("page-templates/classic-tpl.php", "Classic Tpl"),
                map(
                        "z-int",
                        "z-int",
                        "z-neg",
                        "z-neg",
                        "z-str",
                        "z-str",
                        "z-empty",
                        "z-empty",
                        "z-float",
                        "z-float",
                        "tpl-default",
                        "Default Types"));
        listing(
                templates(site, "post"),
                map("page-templates/classic-tpl.php", "Classic Tpl"),
                map("tpl-posts", "For Posts"));
        assertThat(templates(site, "book")).containsExactlyEntriesOf(map("z-obj", "Obj"));
        assertThat(templates(site, "attachment")).isEmpty();
    }

    @Test
    void databaseCustomTemplates() throws Exception {
        SiteId site = site("qwhybrid", "qwhybrid");
        row(site, "my-tpl", "My Tpl", "publish", "qwhybrid");
        row(site, "my-draft", "My Draft", "draft", "qwhybrid");
        row(site, "other-tpl", "Other Theme", "publish", "qwclassicb");
        Map<String, String> files =
                map("tpl-unlisted", "tpl-unlisted", "category-news", "category-news", "tpl-default", "Default Types");
        listing(
                templates(site, "page"),
                map("page-templates/classic-tpl.php", "Classic Tpl", "my-tpl", "My Tpl"),
                files);
        listing(
                templates(site, "post"),
                map("page-templates/classic-tpl.php", "Classic Tpl", "my-tpl", "My Tpl"),
                map("tpl-posts", "For Posts", "tpl-unlisted", "tpl-unlisted", "category-news", "category-news"));
        Map<String, String> anyType = map("tpl-unlisted", "tpl-unlisted", "category-news", "category-news");
        listing(templates(site, "book"), map("my-tpl", "My Tpl"), anyType);
        listing(templates(site, "attachment"), map("my-tpl", "My Tpl"), anyType);
        assertThat(templates(site, "secret")).isEmpty();

        // a row under the name the theme declares compatible is the theme's own
        SiteId legacy = site("qwhybrid", "qwhybrid");
        row(legacy, "my-tpl", "My Tpl", "publish", "qwlegacy");
        listing(
                templates(legacy, "page"),
                map("page-templates/classic-tpl.php", "Classic Tpl", "my-tpl", "My Tpl"),
                files);
        listing(templates(legacy, "book"), map("my-tpl", "My Tpl"), anyType);

        // a row with a file takes the file's post types; a default type is never offered; a row keyed as a Qute
        // template takes its place, with the row's title
        SiteId rows = site("qwhybrid", "qwhybrid");
        row(rows, "tpl-posts", "DB Posts", "publish", "qwhybrid");
        row(rows, "single", "DB Single", "publish", "qwhybrid");
        row(rows, "my-empty", "", "publish", "qwhybrid");
        row(rows, "page-templates/classic-tpl.php", "Overwritten", "publish", "qwhybrid");
        listing(templates(rows, "page"), map("page-templates/classic-tpl.php", "Overwritten", "my-empty", ""), files);
        listing(
                templates(rows, "post"),
                map("page-templates/classic-tpl.php", "Overwritten", "tpl-posts", "DB Posts", "my-empty", ""),
                map("tpl-unlisted", "tpl-unlisted", "category-news", "category-news"));
        listing(templates(rows, "book"), map("my-empty", "", "page-templates/classic-tpl.php", "Overwritten"), anyType);
    }

    @Test
    void siteEditorSuggestionsAreNotOffered() throws Exception {
        SiteId site = site("qwhybrid", "qwhybrid");
        // each row's is_wp_suggestion values, in order; WordPress reads the first one and takes it as PHP's empty()
        Map<String, String> rows = new LinkedHashMap<>();
        rows.put("tpl-sugg", "[\"1\"]");
        rows.put("tpl-plain", null);
        rows.put("tpl-zero", "[\"0\"]");
        rows.put("tpl-empty", "[\"\"]");
        rows.put("tpl-false", "[\"false\"]");
        rows.put("tpl-zerof", "[\"0.0\"]");
        rows.put("tpl-space", "[\" \"]");
        rows.put("tpl-arr", "[[]]");
        rows.put("tpl-multi01", "[\"0\", \"1\"]");
        rows.put("tpl-multi10", "[\"1\", \"0\"]");
        rows.put("tpl-unlisted", "[\"1\"]");
        rows.put("single-post-hello-world", "[\"1\"]");
        rows.forEach((slug, values) -> {
            PostId row = row(site, slug, "Row " + slug, "publish", "qwhybrid");
            if (values != null) {
                meta(row, "{\"is_wp_suggestion\": " + values + "}");
            }
        });
        Map<String, String> offered = map(
                "page-templates/classic-tpl.php",
                "Classic Tpl",
                "tpl-plain",
                "Row tpl-plain",
                "tpl-zero",
                "Row tpl-zero",
                "tpl-empty",
                "Row tpl-empty",
                "tpl-arr",
                "Row tpl-arr",
                "tpl-multi01",
                "Row tpl-multi01");
        // a suggestion stored under a file's slug hides the file and is not offered either
        listing(
                templates(site, "page"),
                offered,
                map("category-news", "category-news", "tpl-default", "Default Types"));
        listing(templates(site, "post"), offered, map("tpl-posts", "For Posts", "category-news", "category-news"));
    }

    @Test
    void oddHeadersAsWordPress() throws Exception {
        SiteId site = site("qwheaders", "qwheaders");
        assertThat(templates(site, "page"))
                .containsExactlyEntriesOf(map(
                        "Vendor/v.php",
                        "Upper Vendor",
                        "hd/bang.php",
                        "A !} B",
                        "hd/endmark.php",
                        "End Mark !}",
                        "hd/latin.php",
                        "Lat?n ?",
                        "hd/long.php",
                        "y".repeat(8174),
                        "hd/lower.php",
                        "Lower Case",
                        "hd/notypes.php",
                        "No Types",
                        "hd/nul.php",
                        "Nul\u0000Name",
                        "hd/script.php",
                        "<script>alert(1)</script>",
                        "hd/twice.php",
                        "First",
                        "hd/types-zero.php",
                        "Types Zero",
                        "hd/types.php",
                        "Odd Types",
                        "hd/zero-float.php",
                        "0.0",
                        "hd/zero-neg.php",
                        "-0.0",
                        "n.php",
                        "Order n",
                        "o/B.php",
                        "Order B",
                        "o/a-b.php",
                        "Order a-b",
                        "o/a.i.php",
                        "Order a.i",
                        "o/a.php",
                        "Order a",
                        "o.php",
                        "Order o",
                        "rootpt.php",
                        "Root"));
        assertThat(templates(site, "post"))
                .containsExactlyEntriesOf(map("hd/crlf.php", "Crlf", "hd/types.php", "Odd Types"));
        assertThat(templates(site, "book")).containsExactlyEntriesOf(map("hd/types.php", "Odd Types"));
        assertThat(templates(site, "")).containsExactlyEntriesOf(map("hd/types.php", "Odd Types"));
        assertThat(templates(site, "nope")).isEmpty();
        // a 0 type names no type; a NUL inside a type is removed with the rest of what a key cannot hold
        assertThat(templates(site, "0")).isEmpty();
        assertThat(templates(site, "postx")).containsExactlyEntriesOf(map("hd/nul.php", "Nul\u0000Name"));
        assertThat(logged).isEmpty();
    }

    @Test
    void onlyPublicTypesGetBlockTemplates() throws Exception {
        SiteId hybrid = site("qwhybrid", "qwhybrid");
        row(hybrid, "my-tpl", "My Tpl", "publish", "qwhybrid");
        assertThat(templates(hybrid, "secret")).isEmpty();
        assertThat(templates(hybrid, "nope")).isEmpty();
        listing(
                templates(hybrid, "attachment"),
                map("my-tpl", "My Tpl"),
                map("tpl-unlisted", "tpl-unlisted", "category-news", "category-news"));
        // a Qute template naming a type is offered to it, public or not
        SiteId headers = site("qwheaders", "qwheaders");
        assertThat(templates(headers, "secret"))
                .containsExactlyEntriesOf(map("hd/secret.php", "Secret And Attachment"));
        assertThat(templates(headers, "attachment"))
                .containsExactlyEntriesOf(map("hd/secret.php", "Secret And Attachment"));
    }

    @Test
    void deeperFilesAreNotListed() throws Exception {
        SiteId site = site("qwheaders", "qwheaders");
        for (String type : TYPES) {
            assertThat(templates(site, type))
                    .as(type)
                    .doesNotContainKeys(
                            "page-templates/deep/x.php",
                            "vendor/v.php",
                            "node_modules/n.php",
                            "bower_components/b.php",
                            "CVS/c.php",
                            "hd/oneline.php",
                            "hd/late.php",
                            "hd/empty.php",
                            "hd/space.php",
                            "hd/zero.php",
                            "hd/zero-tight.php",
                            "index.php");
        }
    }

    @Test
    void eachSiteGetsItsOwnTemplates() throws Exception {
        SiteId withRow = site("qwhybrid", "qwhybrid");
        row(withRow, "my-tpl", "My Tpl", "publish", "qwhybrid");
        SiteId without = site("qwhybrid", "qwhybrid");
        SiteId classic = site("qwclassicb", "qwclassicb");
        for (int i = 0; i < 20; i++) {
            assertThat(templates(withRow, "book")).containsKey("my-tpl");
            assertThat(templates(without, "book")).doesNotContainKey("my-tpl").containsKey("tpl-unlisted");
            assertThat(templates(classic, "book"))
                    .containsExactlyEntriesOf(map("page-templates/full.php", "Full Width"));
        }
    }

    @Test
    void hostilePostTypesNeverThrow() throws Exception {
        SiteId site = site("qwhybrid", "qwhybrid");
        String longName = "p".repeat(100_000);
        for (String type : new String[] {null, longName, "page\u0000", "PAGE", " page", "\uDCE6", "../page"}) {
            Map<String, String> found = bounded("post type", 100_000, () -> templates(site, type));
            assertThat(found)
                    .as("type of %d characters", type == null ? -1 : type.length())
                    .isEmpty();
        }
        assertThat(logged).isEmpty();
    }

    // ---- helpers

    /** The listing: {@code ordered} first, in that order, then {@code files} in any order. */
    static void listing(Map<String, String> found, Map<String, String> ordered, Map<String, String> files) {
        Map<String, String> all = new LinkedHashMap<>(ordered);
        all.putAll(files);
        assertThat(found).containsExactlyInAnyOrderEntriesOf(all);
        assertThat(new ArrayList<>(found.keySet()).subList(0, ordered.size()))
                .containsExactlyElementsOf(ordered.keySet());
    }

    static Map<String, String> map(String... keysAndValues) {
        Map<String, String> out = new LinkedHashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            out.put(keysAndValues[i], keysAndValues[i + 1]);
        }
        return out;
    }

    /** A Qute file with page-template headers: the comment opening alone, the header lines, the closing alone. */
    static String qute(String headers, String body) {
        return "{!\n" + headers + "!}\n" + body;
    }

    static String para(String text) {
        return "<!-- wp:paragraph --><p>" + text + "</p><!-- /wp:paragraph -->";
    }

    private Map<String, String> templates(SiteId site, String type) {
        return call(site, () -> catalog.pageTemplates(type));
    }

    private <T> T call(SiteId site, Callable<T> work) {
        try {
            return scope.call(site, work);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** A new site whose active theme is {@code stylesheet}. */
    private SiteId site(String stylesheet, String template) throws Exception {
        String domain = "page-templates-" + UUID.randomUUID().toString().substring(0, 8) + ".test";
        SiteId site = system.call(
                () -> sites.create(NewSite.of(domain, "/", "Page templates")).id());
        scope.run(site, () -> {
            options.set(site, "stylesheet", TextNode.valueOf(stylesheet), true);
            options.set(site, "template", TextNode.valueOf(template), true);
        });
        ThemeApp.settleSeeding(site);
        return site;
    }

    /** A {@code wp_template} row written past the services, dated {@link #DATE}, under one theme term. */
    private PostId row(SiteId site, String slug, String title, String status, String theme) {
        String guid = "guid-" + UUID.randomUUID();
        Jdbc.update(
                dataSource,
                "insert into qw_post (site_id, type, status, slug, title, content, excerpt, published_at, created_at,"
                        + " modified_at, comment_status, ping_status, guid) values (?, 'wp_template', ?, ?, ?, ?, '', "
                        + instant() + ", " + instant() + ", " + instant() + ", 'closed', 'closed', ?)",
                site.value(),
                status,
                slug,
                title,
                para("db " + slug),
                instantText(DATE),
                instantText(DATE),
                instantText(DATE),
                guid);
        PostId post = PostId.of(firstId("select id from qw_post where guid = ?", guid));
        List<List<Object>> known = Jdbc.rows(
                dataSource,
                "select id from qw_term where site_id = ? and taxonomy = 'wp_theme' and slug = ?",
                site.value(),
                theme);
        long term;
        if (known.isEmpty()) {
            Jdbc.update(
                    dataSource,
                    "insert into qw_term (site_id, taxonomy, name, slug, parent_id, description) values (?,"
                            + " 'wp_theme', ?, ?, null, '')",
                    site.value(),
                    theme,
                    theme);
            term = firstId(
                    "select id from qw_term where site_id = ? and taxonomy = 'wp_theme' and slug = ?",
                    site.value(),
                    theme);
        } else {
            term = ((Number) known.get(0).get(0)).longValue();
        }
        Jdbc.update(
                dataSource,
                "insert into qw_term_assignment (site_id, post_id, term_id) values (?, ?, ?)",
                site.value(),
                post.value(),
                term);
        return post;
    }

    /** Replaces the post's meta object with {@code json}, past the services. */
    private void meta(PostId post, String json) {
        Jdbc.update(
                dataSource,
                "update qw_post set meta = "
                        + (TestDb.kind().equals("postgresql") ? "cast(? as json)" : "?")
                        + " where id = ?",
                json,
                post.value());
    }

    private long firstId(String sql, Object... params) {
        return ((Number) Jdbc.rows(dataSource, sql, params).get(0).get(0)).longValue();
    }

    private static String instant() {
        return TestDb.kind().equals("postgresql") ? "cast(? as timestamp with time zone)" : "cast(? as datetime(6))";
    }

    private static String instantText(String iso) {
        return TestDb.kind().equals("postgresql") ? iso : iso.replace("T", " ").replace("Z", "");
    }
}
