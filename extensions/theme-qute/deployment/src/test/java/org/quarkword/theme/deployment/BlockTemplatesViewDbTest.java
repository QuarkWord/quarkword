package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.stream.Stream;
import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.core.theme.BlockTemplatesView;
import org.quarkword.core.theme.BlockTemplatesView.TemplateQuery;
import org.quarkword.core.theme.BlockTemplatesView.TemplateRevision;
import org.quarkword.core.theme.BlockTemplatesView.TemplateView;
import org.quarkword.core.theme.TemplateNames;
import org.quarkword.multisite.NewSite;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.security.SystemIdentity;
import org.quarkword.theme.runtime.ThemeBlockTemplatesView;

/**
 * The block templates and template parts the REST routes read, on both databases, as WordPress 7.1.3 builds them for
 * the same themes and rows: {@code get_block_templates} with its filters, {@code get_block_template},
 * {@code get_block_file_template}, the template lookup and the objects of stored posts and their revisions. Every
 * expected value is WordPress's for the own block theme {@code qwrest}, its child {@code qwrestkid} and the classic
 * {@code qwshellq}, with the rows of WordPress's run written here past the services (ids are the test's own). Theme
 * files are listed in the theme's index order (by the bytes of each name, so {@code page-wide.html} comes before
 * {@code page.html}), where WordPress uses the directory's; their set is WordPress's.
 */
class BlockTemplatesViewDbTest {

    static final String JAR_THEMES = "src/test/resources/jar-themes/";
    static final String THEMES = "META-INF/quarkword/themes/";

    static final String TEMPLATE = BlockTemplatesView.TEMPLATE;
    static final String PART = BlockTemplatesView.PART;

    /** The header block of the own themes' templates, as the block-hooks pass stamps it for {@code qwrest}. */
    static final String HEADER = "<!-- wp:template-part {\"slug\":\"header\",\"theme\":\"qwrest\"} /-->";

    /** {@code qwrestpt}'s custom templates: a default slug with post types, empty and non-text post types, none. */
    static final String PT_JSON =
            "{\"version\":3,\"customTemplates\":[{\"name\":\"single\",\"title\":\"Single Custom\","
                    + "\"postTypes\":[\"post\"]},{\"name\":\"empty-pt\",\"title\":\"Empty PT\","
                    + "\"postTypes\":[]},{\"name\":\"num-pt\",\"title\":\"Num PT\",\"postTypes\":[1]},"
                    + "{\"name\":\"plain\",\"title\":\"Plain\"}]}\n";

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    BlockTemplatesViewDbTest::themes, BlockTemplatesViewDbTest.class, Bounded.class, Jdbc.class)
            .overrideConfigKey("quarkword.theme.default", "qwrest");

    /**
     * The own themes as copied, {@code qwrestcompat}, which declares itself compatible with {@code qwrest}, and
     * {@code qwrestpt}, whose custom templates name a default slug, empty and non-text post types.
     */
    static void themes(JavaArchive jar) {
        for (String theme : List.of("qwrest", "qwrestkid", "qwshellq")) {
            Path root = Path.of(JAR_THEMES + theme);
            try (Stream<Path> files = Files.walk(root)) {
                files.filter(Files::isRegularFile)
                        .forEach(
                                file -> jar.addAsResource(file.toFile(), THEMES + theme + "/" + root.relativize(file)));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        Map<String, String> extra = new LinkedHashMap<>();
        extra.put("qwrestcompat/style.css", "/*\nTheme Name: QW Rest Compat\nText Domain: qwrestcompat\n*/\n");
        extra.put("qwrestcompat/quarkword-theme.json", "{\"version\":1,\"compatibleWith\":\"qwrest\"}\n");
        extra.put("qwrestcompat/theme.json", "{\"version\":3}\n");
        extra.put("qwrestcompat/templates/index.html", para("compat index") + "\n");
        extra.put("qwrestcompat/templates/single.html", para("compat single") + "\n");
        extra.put("qwrestpt/style.css", "/*\nTheme Name: QW Rest PT\nText Domain: qwrestpt\nVersion: 1.0\n*/\n");
        extra.put("qwrestpt/theme.json", PT_JSON);
        for (String slug : List.of("index", "single", "empty-pt", "num-pt", "plain", "free")) {
            extra.put("qwrestpt/templates/" + slug + ".html", para("qwrestpt " + slug) + "\n");
        }
        extra.forEach((path, text) -> jar.addAsResource(new StringAsset(text), THEMES + path));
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
    BlockTemplatesView view;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Test
    void theThemeModuleAnswersTheView() {
        assertThat(view.getClass().getName()).startsWith(ThemeBlockTemplatesView.class.getName());
    }

    @Test
    void hc24ListsRowsNewestFirstThenFiles() throws Exception {
        Fixture f = fixture("qwrest");
        assertThat(ids(f.site, TEMPLATE, TemplateQuery.none()))
                .containsExactly(
                        "aaa-theme//index",
                        "qwrest//page-sample-page",
                        "qwrest//my-landing",
                        "qwrest//single",
                        "qwrest//404",
                        "qwrest//archive",
                        "qwrest//home",
                        "qwrest//page-wide",
                        "qwrest//page",
                        "qwrest//post-plain",
                        "qwrest//search");
        // WordPress's files, in its directory order
        assertThat(ids(f.site, TEMPLATE, TemplateQuery.none()).subList(4, 11))
                .containsExactlyInAnyOrder(
                        "qwrest//home",
                        "qwrest//page-wide",
                        "qwrest//page",
                        "qwrest//search",
                        "qwrest//404",
                        "qwrest//archive",
                        "qwrest//post-plain");
        assertThat(ids(f.site, PART, TemplateQuery.none()))
                .containsExactly(
                        "qwrest//no-area",
                        "qwrest//my-part",
                        "qwrest//header",
                        "qwrest//extra",
                        "qwrest//footer",
                        "qwrest//sidebar");
    }

    @Test
    void hc24DraftRowLeavesTheFileListed() throws Exception {
        Fixture f = fixture("qwrest");
        Map<String, TemplateView> listed = byId(list(f.site, TEMPLATE, TemplateQuery.none()));
        assertThat(listed.get("qwrest//archive").source()).isEqualTo("theme");
        assertThat(listed.get("qwrest//archive").wpId()).isEmpty();
        assertThat(listed.get("qwrest//search").source()).isEqualTo("theme");
        assertThat(listed).doesNotContainKey("qwrest//date");
    }

    @Test
    void hc24EqualDatesTakeTheLowerIdFirst() throws Exception {
        SiteId site = site("qwrest");
        PostId b = row(site, TEMPLATE, "publish", "eq-b", "Eq eq-b", "", null, "2026-02-01T09:00:00Z", null, "qwrest");
        PostId a = row(site, TEMPLATE, "publish", "eq-a", "Eq eq-a", "", null, "2026-02-01T09:00:00Z", null, "qwrest");
        List<TemplateView> listed = list(site, TEMPLATE, TemplateQuery.none());
        assertThat(listed.subList(0, 2)).extracting(TemplateView::wpId).containsExactly(Optional.of(b), Optional.of(a));
        assertThat(listed.subList(0, 2)).extracting(TemplateView::id).containsExactly("qwrest//eq-b", "qwrest//eq-a");
    }

    @Test
    void hc25FileTemplateFields() throws Exception {
        Fixture f = fixture("qwrest");
        Map<String, TemplateView> listed = byId(list(f.site, TEMPLATE, TemplateQuery.none()));
        assertThat(listed.get("qwrest//home"))
                .isEqualTo(file(
                        "qwrest", "home", "Blog Home", defaults("home"), false, List.of(), para("qwrest home") + "\n"));
        assertThat(listed.get("qwrest//search").description())
                .isEqualTo("Displays when a visitor performs a search on your website.");
        assertThat(listed.get("qwrest//page-wide"))
                .isEqualTo(file(
                        "qwrest",
                        "page-wide",
                        "Page Wide",
                        "",
                        true,
                        List.of("page"),
                        para("qwrest page-wide") + "\n"));
        assertThat(listed.get("qwrest//post-plain"))
                .isEqualTo(file(
                        "qwrest",
                        "post-plain",
                        "Post Plain",
                        "",
                        true,
                        List.of("page"),
                        para("qwrest post-plain") + "\n"));
        // the theme attribute pass on file content
        assertThat(listed.get("qwrest//page"))
                .isEqualTo(file(
                        "qwrest",
                        "page",
                        "Pages",
                        defaults("page"),
                        false,
                        List.of(),
                        HEADER + "\n\n" + para("qwrest page") + "\n"));
        Map<String, TemplateView> parts = byId(list(f.site, PART, TemplateQuery.none()));
        assertThat(parts.get("qwrest//extra"))
                .isEqualTo(part("qwrest", "extra", "extra", "uncategorized", para("qwrest part extra") + "\n"));
        assertThat(parts.get("qwrest//footer"))
                .isEqualTo(part("qwrest", "footer", "Footer", "footer", para("qwrest part footer") + "\n"));
        assertThat(parts.get("qwrest//sidebar"))
                .isEqualTo(part("qwrest", "sidebar", "Sidebar", "uncategorized", para("qwrest part sidebar") + "\n"));
    }

    @Test
    void hc26RowTemplateFields() throws Exception {
        Fixture f = fixture("qwrest");
        Map<String, TemplateView> listed = byId(list(f.site, TEMPLATE, TemplateQuery.none()));
        assertThat(listed.get("qwrest//single"))
                .isEqualTo(row(
                        "qwrest",
                        "single",
                        TEMPLATE,
                        "Single Posts",
                        "Single row",
                        "publish",
                        f.single,
                        true,
                        false,
                        Optional.of("theme"),
                        f.admin,
                        Optional.empty(),
                        "2026-01-11T09:00",
                        "2026-01-10T09:00",
                        HEADER + "\n\n" + para("DB single v3")));
        assertThat(listed.get("qwrest//my-landing"))
                .isEqualTo(row(
                        "qwrest",
                        "my-landing",
                        TEMPLATE,
                        "My Landing",
                        "Landing page",
                        "publish",
                        f.landing,
                        false,
                        true,
                        Optional.empty(),
                        f.jane,
                        Optional.empty(),
                        "2026-01-12T09:00",
                        "2026-01-12T09:00",
                        para("DB my-landing")));
        TemplateView sample = listed.get("qwrest//page-sample-page");
        assertThat(sample.title()).isEqualTo("Page: Sample Page");
        assertThat(sample.description()).isEqualTo("Template for Sample Page");
        assertThat(sample.isCustom()).isFalse();
        assertThat(sample.hasThemeFile()).isFalse();
        assertThat(sample.origin()).isEmpty();
        // the draft and the auto-draft have the theme's file
        assertThat(item(f.site, "qwrest//archive", TEMPLATE).orElseThrow().hasThemeFile())
                .isTrue();
        assertThat(item(f.site, "qwrest//search", TEMPLATE).orElseThrow().hasThemeFile())
                .isTrue();
        Map<String, TemplateView> parts = byId(list(f.site, PART, TemplateQuery.none()));
        assertThat(parts.get("qwrest//header"))
                .isEqualTo(row(
                        "qwrest",
                        "header",
                        PART,
                        "Header",
                        "",
                        "publish",
                        f.header,
                        true,
                        true,
                        Optional.of("theme"),
                        f.admin,
                        Optional.of("header"),
                        "2026-01-20T09:00",
                        "2026-01-20T09:00",
                        partPara("header")));
        assertThat(parts.get("qwrest//no-area").area()).isEmpty();
        assertThat(parts.get("qwrest//no-area").hasThemeFile()).isFalse();
        assertThat(parts.get("qwrest//my-part").area()).contains("uncategorized");
    }

    @Test
    void hc26DerivedTitlesAndDescriptions() throws Exception {
        SiteId site = site("qwrest");
        long jane = user(site, "author", "jane", "Jane Doe");
        long sue = user(site, "subscriber", "sue", "Sue Subscriber");
        post(site, "post", "first-post", "First post", jane);
        Jdbc.update(
                dataSource,
                "insert into qw_term (site_id, taxonomy, name, slug, parent_id, description) values (?, 'category',"
                        + " 'News', 'news', null, ''), (?, 'post_tag', 'Tagged', 'tagged', null, '')",
                site.value(),
                site.value());
        Map<String, String[]> cases = new LinkedHashMap<>();
        cases.put("single-post-first-post", new String[] {"", "", "Post: First post", "Template for First post"});
        cases.put("single-post-nosuch", new String[] {"", "", "Not found: Post (nosuch)", ""});
        cases.put("page-sample-page", new String[] {"", "", "Page: Sample Page", "Template for Sample Page"});
        cases.put("page-nosuch", new String[] {"", "", "Not found: Page (nosuch)", ""});
        cases.put("author-jane", new String[] {"", "", "Author: Jane Doe", "Template for Jane Doe"});
        cases.put("author-nosuch", new String[] {"", "", "Deleted author: nosuch", ""});
        cases.put("author-sue", new String[] {"", "", "Deleted author: sue", ""});
        cases.put("category-news", new String[] {"", "", "Category: News", "Template for News"});
        cases.put("category-nosuch", new String[] {"", "", "Not found: Category (nosuch)", ""});
        cases.put("tag-tagged", new String[] {"", "", "Tag: Tagged", "Template for Tagged"});
        cases.put("taxonomy-category-news", new String[] {"", "", "Category: News", "Template for News"});
        cases.put("taxonomy-nosuch-x", new String[] {"", "", "", ""});
        cases.put("single-page-sample-page", new String[] {"", "", "Page: Sample Page", "Template for Sample Page"});
        cases.put("my-plain", new String[] {"", "", "", ""});
        cases.put("single-post-first-post|Titled", new String[] {"Titled", "", "Titled", ""});
        cases.put(
                "single-post-first-post|slug",
                new String[] {"single-post-first-post", "", "Post: First post", "Template for First post"});
        cases.put("single-post-first-post|0", new String[] {"0", "", "Post: First post", "Template for First post"});
        cases.put("page-sample-page|excerpt", new String[] {"", "Has excerpt", "", "Has excerpt"});
        post(site, "page", "sample-page", "Sample Page", jane);
        for (Map.Entry<String, String[]> each : cases.entrySet()) {
            String slug = each.getKey().split("\\|")[0];
            String[] expected = each.getValue();
            PostId id = row(
                    site,
                    TEMPLATE,
                    "draft",
                    slug,
                    expected[0],
                    expected[1],
                    jane,
                    "2026-01-01T09:00:00Z",
                    null,
                    "qwrest");
            TemplateView built = call(site, () -> view.fromPost(id, TEMPLATE)).orElseThrow();
            assertThat(built.title()).as(each.getKey()).isEqualTo(expected[2]);
            assertThat(built.description()).as(each.getKey()).isEqualTo(expected[3]);
            assertThat(built.isCustom()).as(each.getKey()).isTrue();
        }
        assertThat(sue).isPositive();
        // a part keeps its stored title and excerpt
        for (String slug : List.of("category-news", "single-post-first-post", "page-sample-page")) {
            PostId id = row(site, PART, "draft", slug, "", "", jane, "2026-01-01T09:00:00Z", null, "qwrest");
            TemplateView built = call(site, () -> view.fromPost(id, PART)).orElseThrow();
            assertThat(built.title()).as(slug).isEmpty();
            assertThat(built.description()).as(slug).isEmpty();
        }
    }

    @Test
    void hc27TwoThemeTermsTakeTheFirstByName() throws Exception {
        Fixture f = fixture("qwrest");
        TemplateView index = byId(list(f.site, TEMPLATE, TemplateQuery.none())).get("aaa-theme//index");
        assertThat(index.theme()).isEqualTo("aaa-theme");
        assertThat(index.wpId()).contains(f.index);
        assertThat(index.hasThemeFile()).isFalse();
        assertThat(index.isCustom()).isFalse();
        assertThat(ids(f.site, TEMPLATE, TemplateQuery.none())).doesNotContain("qwrest//index");
        assertThat(item(f.site, "qwrest//index", TEMPLATE)).contains(index);
        assertThat(item(f.site, "aaa-theme//index", TEMPLATE)).contains(index);
    }

    @Test
    void hc27FirstTermFollowsWordPressCollation() throws Exception {
        SiteId site = site("qwrest");
        List<List<String>> pairs = List.of(
                List.of("Zeta", "alpha"),
                List.of("b_x", "b-x"),
                List.of("bx", "b_x"),
                List.of("qwrest", "QWother"),
                List.of("a10", "a9"));
        List<String> expected = List.of("alpha", "b_x", "b_x", "QWother", "a10");
        for (int i = 0; i < pairs.size(); i++) {
            String slug = "pfterm" + (i + 1);
            row(
                    site,
                    TEMPLATE,
                    "publish",
                    slug,
                    "",
                    "",
                    null,
                    "2026-01-01T09:00:00Z",
                    null,
                    pairs.get(i).toArray(String[]::new));
            TemplateView found =
                    item(site, pairs.get(i).get(0) + "//" + slug, TEMPLATE).orElseThrow();
            assertThat(found.id()).isEqualTo(expected.get(i) + "//" + slug);
            assertThat(found.theme()).isEqualTo(expected.get(i));
        }
    }

    @Test
    void hc28ItemStatusesAndAnyTheme() throws Exception {
        Fixture f = fixture("qwrest");
        assertThat(item(f.site, "qwrest//date", TEMPLATE).orElseThrow().status())
                .isEqualTo("trash");
        assertThat(item(f.site, "qwrest//archive", TEMPLATE).orElseThrow().status())
                .isEqualTo("draft");
        assertThat(item(f.site, "qwrest//search", TEMPLATE).orElseThrow().status())
                .isEqualTo("auto-draft");
        TemplateView home = item(f.site, "qwother//home", TEMPLATE).orElseThrow();
        assertThat(home.id()).isEqualTo("qwother//home");
        assertThat(home.hasThemeFile()).isFalse();
        assertThat(item(f.site, "qwother//page", TEMPLATE)).isEmpty();
        assertThat(item(f.site, "qwrest//nosuch", TEMPLATE)).isEmpty();
        assertThat(item(f.site, "qwrest//header", TEMPLATE)).isEmpty();
        assertThat(item(f.site, "qwrest//page", TEMPLATE))
                .contains(byId(list(f.site, TEMPLATE, TemplateQuery.none())).get("qwrest//page"));
        // the file only
        assertThat(call(f.site, () -> view.template("qwrest//single", TEMPLATE, true)))
                .contains(file(
                        "qwrest",
                        "single",
                        "Single Posts",
                        defaults("single"),
                        false,
                        List.of(),
                        HEADER + "\n\n" + para("qwrest single") + "\n"));
        assertThat(call(f.site, () -> view.template("qwrest//my-landing", TEMPLATE, true)))
                .isEmpty();
        // a name the file system resolves inside the templates folder
        assertThat(item(f.site, "qwrest//../templates/index", TEMPLATE))
                .contains(file(
                        "qwrest",
                        "../templates/index",
                        "../templates/index",
                        "",
                        true,
                        List.of(),
                        HEADER + "\n\n" + para("qwrest index") + "\n"));
        // parts
        assertThat(item(f.site, "qwrest//header", PART).orElseThrow().wpId()).contains(f.header);
        assertThat(item(f.site, "qwrest//footer", PART))
                .contains(part("qwrest", "footer", "Footer", "footer", para("qwrest part footer") + "\n"));
        assertThat(call(f.site, () -> view.template("qwrest//header", PART, true)))
                .contains(part("qwrest", "header", "Header", "header", para("qwrest part header") + "\n"));
        TemplateView kidFooter = item(f.site, "qwrestkid//kid-footer", PART).orElseThrow();
        assertThat(kidFooter.hasThemeFile()).isFalse();
        assertThat(kidFooter.area()).contains("footer");
        assertThat(item(f.site, "qwrest//../parts/header", PART))
                .contains(part(
                        "qwrest",
                        "../parts/header",
                        "../parts/header",
                        "uncategorized",
                        para("qwrest part header") + "\n"));
        assertThat(item(f.site, "qwrest//index", PART)).isEmpty();
        // a template name leaving the templates folder finds nothing
        assertThat(item(f.site, "qwrest//../parts/header", TEMPLATE)).isEmpty();
    }

    @Test
    void hc29WpIdIgnoresTheTheme() throws Exception {
        Fixture f = fixture("qwrest");
        assertThat(ids(f.site, TEMPLATE, byWpId(f.archive))).containsExactly("qwrest//archive");
        assertThat(ids(f.site, TEMPLATE, byWpId(f.search))).containsExactly("qwrest//search");
        assertThat(ids(f.site, TEMPLATE, byWpId(f.date))).isEmpty();
        assertThat(ids(f.site, TEMPLATE, byWpId(f.home))).containsExactly("qwother//home");
        assertThat(ids(f.site, TEMPLATE, byWpId(f.index))).containsExactly("aaa-theme//index");
        assertThat(ids(f.site, TEMPLATE, byWpId(f.header))).isEmpty();
        assertThat(ids(f.site, PART, byWpId(f.noArea))).containsExactly("qwrest//no-area");
        TemplateView kidFooter = list(f.site, PART, byWpId(f.kidFooter)).get(0);
        assertThat(kidFooter.id()).isEqualTo("qwrestkid//kid-footer");
        assertThat(kidFooter.hasThemeFile()).isFalse();
    }

    @Test
    void hc29WpIdOfZeroListsTheStoredRowsAlone() throws Exception {
        // php run: a wp_id of zero or less lists the stylesheet's rows in publish, draft and auto-draft, newest first,
        // and no file; the post type and area filters still apply
        Fixture f = fixture("qwrest");
        assertThat(ids(f.site, TEMPLATE, storedOnly(null, null)))
                .containsExactly(
                        "aaa-theme//index",
                        "qwrest//search",
                        "qwrest//archive",
                        "qwrest//page-sample-page",
                        "qwrest//my-landing",
                        "qwrest//single");
        assertThat(ids(f.site, TEMPLATE, storedOnly(null, "page"))).containsExactly("qwrest//my-landing");
        assertThat(ids(f.site, PART, storedOnly(null, null)))
                .containsExactly("qwrest//no-area", "qwrest//my-part", "qwrest//header");
        assertThat(ids(f.site, PART, storedOnly("header", null))).containsExactly("qwrest//header");
        // a wp_id given with the flag wins over it
        assertThat(ids(f.site, TEMPLATE, new TemplateQuery(Optional.of(f.archive), null, null, true)))
                .containsExactly("qwrest//archive");
    }

    @Test
    void hc29EmptyPostTypeFiltersTheFilesAlone() throws Exception {
        // php run: an empty or "0" post type lists every published row, and only the files offered for it
        Fixture f = fixture("qwrest");
        SiteId pt = site("qwrestpt");
        for (String empty : List.of("", "0")) {
            assertThat(ids(f.site, TEMPLATE, postType(empty)))
                    .as(empty)
                    .containsExactly(
                            "aaa-theme//index", "qwrest//page-sample-page", "qwrest//my-landing", "qwrest//single");
            assertThat(ids(pt, TEMPLATE, postType(empty))).as(empty).containsExactly("qwrestpt//free");
        }
    }

    @Test
    void hc29PostTypeFilters() throws Exception {
        Fixture f = fixture("qwrest");
        assertThat(ids(f.site, TEMPLATE, new TemplateQuery(null, null, Optional.of("page"))))
                .containsExactly("qwrest//my-landing", "qwrest//page-wide", "qwrest//post-plain");
        assertThat(ids(f.site, TEMPLATE, new TemplateQuery(null, null, Optional.of("post"))))
                .containsExactly("qwrest//my-landing");
        // rows of slugs with a customTemplates entry carry its post types
        SiteId site = site("qwrest");
        row(site, TEMPLATE, "publish", "page-wide", "", "", null, "2026-03-01T09:00:00Z", null, "qwrest");
        row(site, TEMPLATE, "publish", "post-plain", "Row", "", null, "2026-03-01T09:00:00Z", null, "qwrest");
        List<TemplateView> rows = list(site, TEMPLATE, TemplateQuery.none()).subList(0, 2);
        assertThat(rows).extracting(TemplateView::id).containsExactly("qwrest//page-wide", "qwrest//post-plain");
        assertThat(rows).extracting(TemplateView::postTypes).containsOnly(List.of("page"));
        assertThat(rows.get(0).title()).isEqualTo("Not found: Page (wide)");
        assertThat(ids(site, TEMPLATE, new TemplateQuery(null, null, Optional.of("post"))))
                .isEmpty();
        // a file is offered by its entry (a default slug included, an empty or non-text list for no type), else when
        // it is no default type; a stored custom template unless its entry and file exclude the type
        SiteId pt = site("qwrestpt");
        assertThat(ids(pt, TEMPLATE, TemplateQuery.none()))
                .containsExactly(
                        "qwrestpt//empty-pt",
                        "qwrestpt//free",
                        "qwrestpt//index",
                        "qwrestpt//num-pt",
                        "qwrestpt//plain",
                        "qwrestpt//single");
        assertThat(ids(pt, TEMPLATE, postType("post"))).containsExactly("qwrestpt//free", "qwrestpt//single");
        assertThat(ids(pt, TEMPLATE, postType("page"))).containsExactly("qwrestpt//free", "qwrestpt//plain");
        assertThat(ids(pt, TEMPLATE, postType("xyz"))).containsExactly("qwrestpt//free");
        SiteId ptRows = site("qwrestpt");
        PostId single =
                row(ptRows, TEMPLATE, "publish", "single", "Row", "", null, "2026-03-01T09:00:00Z", null, "qwrestpt");
        PostId empty =
                row(ptRows, TEMPLATE, "publish", "empty-pt", "Row", "", null, "2026-03-01T09:00:00Z", null, "qwrestpt");
        PostId free =
                row(ptRows, TEMPLATE, "publish", "free", "Row", "", null, "2026-03-01T09:00:00Z", null, "qwrestpt");
        List<TemplateView> listed = list(ptRows, TEMPLATE, TemplateQuery.none());
        assertThat(listed.subList(0, 3))
                .extracting(TemplateView::wpId)
                .containsExactly(Optional.of(single), Optional.of(empty), Optional.of(free));
        assertThat(listed.subList(3, 6))
                .extracting(TemplateView::id)
                .containsExactly("qwrestpt//index", "qwrestpt//num-pt", "qwrestpt//plain");
        List<TemplateView> forPosts = list(ptRows, TEMPLATE, postType("post"));
        assertThat(forPosts).extracting(TemplateView::id).containsExactly("qwrestpt//free", "qwrestpt//single");
        assertThat(forPosts).extracting(TemplateView::wpId).containsExactly(Optional.of(free), Optional.empty());
        List<TemplateView> forPages = list(ptRows, TEMPLATE, postType("page"));
        assertThat(forPages).extracting(TemplateView::id).containsExactly("qwrestpt//free", "qwrestpt//plain");
        assertThat(forPages).extracting(TemplateView::wpId).containsExactly(Optional.of(free), Optional.empty());
    }

    @Test
    void hc29AreaFiltersParts() throws Exception {
        Fixture f = fixture("qwrest");
        // with wp_id the area is ignored, the post type is not
        assertThat(ids(f.site, PART, new TemplateQuery(Optional.of(f.header), Optional.of("footer"), null)))
                .containsExactly("qwrest//header");
        assertThat(ids(f.site, PART, new TemplateQuery(Optional.of(f.noArea), Optional.of("header"), null)))
                .containsExactly("qwrest//no-area");
        assertThat(ids(f.site, TEMPLATE, new TemplateQuery(Optional.of(f.single), null, Optional.of("post"))))
                .isEmpty();
        assertThat(ids(f.site, TEMPLATE, new TemplateQuery(Optional.of(f.landing), null, Optional.of("post"))))
                .containsExactly("qwrest//my-landing");
        assertThat(ids(f.site, PART, area("header"))).containsExactly("qwrest//header");
        assertThat(ids(f.site, PART, area("uncategorized")))
                .containsExactly("qwrest//my-part", "qwrest//extra", "qwrest//sidebar");
        assertThat(ids(f.site, PART, area("nosuch"))).isEmpty();
        assertThat(ids(f.site, PART, area("footer"))).containsExactly("qwrest//footer");
        assertThat(ids(f.site, TEMPLATE, area("header"))).isEqualTo(ids(f.site, TEMPLATE, TemplateQuery.none()));
        // a part with two area terms is listed under each; its area is the first by name
        SiteId site = site("qwrest");
        PostId two = row(site, PART, "publish", "two-areas", "Two", "", null, "2026-03-01T09:00:00Z", null, "qwrest");
        area(site, two, "header");
        area(site, two, "footer");
        assertThat(ids(site, PART, area("header"))).containsExactly("qwrest//two-areas", "qwrest//header");
        assertThat(ids(site, PART, area("footer"))).containsExactly("qwrest//two-areas", "qwrest//footer");
        assertThat(item(site, "qwrest//two-areas", PART).orElseThrow().area()).contains("footer");
    }

    @Test
    void hc30ChildThemeListsAndEntriesByIndex() throws Exception {
        Fixture f = fixture("qwrestkid");
        List<TemplateView> templates = list(f.site, TEMPLATE, TemplateQuery.none());
        assertThat(templates)
                .extracting(TemplateView::id)
                .containsExactly(
                        "qwrestkid//page",
                        "qwrestkid//kid-wide",
                        "qwrestkid//single",
                        "qwrestkid//404",
                        "qwrestkid//archive",
                        "qwrestkid//home",
                        "qwrestkid//index",
                        "qwrestkid//page-wide",
                        "qwrestkid//post-plain",
                        "qwrestkid//search");
        assertThat(templates).extracting(TemplateView::theme).containsOnly("qwrestkid");
        Map<String, TemplateView> listed = byId(templates);
        assertThat(listed.get("qwrestkid//page").hasThemeFile()).isTrue();
        assertThat(listed.get("qwrestkid//page").wpId()).contains(f.kidPage);
        assertThat(listed.get("qwrestkid//page-wide").title()).isEqualTo("page-wide");
        assertThat(listed.get("qwrestkid//page-wide").isCustom()).isTrue();
        assertThat(listed.get("qwrestkid//page-wide").postTypes()).isEmpty();
        assertThat(listed.get("qwrestkid//kid-wide").title()).isEqualTo("Kid Wide");
        assertThat(listed.get("qwrestkid//kid-wide").postTypes()).containsExactly("page");
        assertThat(listed.get("qwrestkid//index").content())
                .isEqualTo(HEADER.replace("qwrest", "qwrestkid") + "\n\n" + para("qwrest index") + "\n");
        List<TemplateView> parts = list(f.site, PART, TemplateQuery.none());
        assertThat(parts)
                .extracting(TemplateView::id)
                .containsExactly(
                        "qwrestkid//kid-footer",
                        "qwrestkid//extra",
                        "qwrestkid//footer",
                        "qwrestkid//header",
                        "qwrestkid//sidebar");
        Map<String, TemplateView> listedParts = byId(parts);
        assertThat(listedParts.get("qwrestkid//kid-footer").hasThemeFile()).isTrue();
        assertThat(listedParts.get("qwrestkid//header"))
                .isEqualTo(part("qwrestkid", "header", "header", "uncategorized", para("qwrest part header") + "\n"));
        assertThat(listedParts.get("qwrestkid//footer").area()).contains("footer");
        assertThat(listedParts.get("qwrestkid//sidebar").area()).contains("uncategorized");
        // items
        TemplateView single = item(f.site, "qwrest//single", TEMPLATE).orElseThrow();
        assertThat(single.wpId()).contains(f.single);
        assertThat(single.hasThemeFile()).isFalse();
        assertThat(item(f.site, "qwrestkid//home", TEMPLATE).orElseThrow().id()).isEqualTo("qwrestkid//home");
        assertThat(item(f.site, "qwrest//page", TEMPLATE)).isEmpty();
        assertThat(item(f.site, "qwrest//header", PART).orElseThrow().hasThemeFile())
                .isFalse();
        assertThat(call(f.site, () -> view.template("qwrestkid//kid-footer", PART, true)))
                .contains(part(
                        "qwrestkid", "kid-footer", "Kid Footer", "footer", para("qwrestkid part kid-footer") + "\n"));
        // lookups
        assertThat(lookup(f.site, "front-page")).isEqualTo("qwrestkid//home");
        assertThat(lookup(f.site, "single-post-first-post")).isEqualTo("qwrestkid//single");
        assertThat(lookup(f.site, "page-sample-page")).isEqualTo("qwrestkid//page");
        assertThat(lookup(f.site, "nosuch-slug")).isEqualTo("qwrestkid//index");
    }

    @Test
    void hc31ClassicThemeListsOnlyItsOwnRows() throws Exception {
        SiteId site = site("qwshellq");
        assertThat(list(site, TEMPLATE, TemplateQuery.none())).isEmpty();
        assertThat(list(site, PART, TemplateQuery.none())).isEmpty();
        assertThat(item(site, "qwshellq//index", TEMPLATE)).isEmpty();
        assertThat(call(site, () -> view.lookup("front-page", false, Optional.empty())))
                .isEmpty();
        // its own rows are listed, found and looked up
        PostId index =
                row(site, TEMPLATE, "publish", "index", "Row", "", null, "2026-03-01T09:00:00Z", null, "qwshellq");
        row(site, PART, "publish", "header", "Row", "", null, "2026-03-01T09:00:00Z", null, "qwshellq");
        assertThat(ids(site, TEMPLATE, TemplateQuery.none())).containsExactly("qwshellq//index");
        assertThat(ids(site, PART, TemplateQuery.none())).containsExactly("qwshellq//header");
        assertThat(item(site, "qwshellq//index", TEMPLATE).orElseThrow().wpId()).contains(index);
        assertThat(lookup(site, "front-page")).isEqualTo("qwshellq//index");
    }

    @Test
    void hc34LookupResolvesAsAFrontRequest() throws Exception {
        Fixture f = fixture("qwrest");
        assertThat(lookup(f.site, "single-post-first-post")).isEqualTo("qwrest//single");
        assertThat(call(f.site, () -> view.lookup("single-post-first-post", false, Optional.empty())))
                .isEqualTo(item(f.site, "qwrest//single", TEMPLATE));
        assertThat(lookup(f.site, "front-page")).isEqualTo("qwrest//home");
        assertThat(lookup(f.site, "page-sample-page")).isEqualTo("qwrest//page-sample-page");
        assertThat(lookup(f.site, "category-news")).isEqualTo("qwrest//archive");
        assertThat(call(f.site, () -> view.lookup("taxonomy-books", false, Optional.of("taxonomy")))
                        .orElseThrow()
                        .id())
                .isEqualTo("qwrest//archive");
        assertThat(lookup(f.site, "nosuch-slug")).isEqualTo("aaa-theme//index");
        assertThat(call(f.site, () -> view.lookup("page-wide", true, Optional.empty()))
                        .orElseThrow()
                        .id())
                .isEqualTo("qwrest//page");
        assertThat(call(f.site, () -> view.lookup("x", false, Optional.of("single")))
                        .orElseThrow()
                        .id())
                .isEqualTo("qwrest//single");
        assertThat(lookup(f.site, " ")).isEqualTo("aaa-theme//index");
        assertThat(lookup(f.site, "00")).isEqualTo("aaa-theme//index");
        // each hierarchy entry is resolved without a final .php or .html
        assertThat(lookup(f.site, "home.html")).isEqualTo("qwrest//home");
        assertThat(lookup(f.site, "home.php")).isEqualTo("qwrest//home");
        assertThat(lookup(f.site, "page-sample-page.php")).isEqualTo("qwrest//page-sample-page");
        assertThat(lookup(f.site, "home.htm")).isEqualTo("aaa-theme//index");
        assertThat(lookup(f.site, "home.HTML")).isEqualTo("aaa-theme//index");
        assertThat(lookup(f.site, "search.html\n")).isEqualTo("aaa-theme//index");
        for (String falsy : List.of("", "0")) {
            assertThat(call(f.site, () -> view.lookup(falsy, false, Optional.empty())))
                    .isEmpty();
        }
        // an empty single row: entries are dropped until a template with content
        Fixture empty = fixture("qwrest");
        content(empty.single, "");
        assertThat(lookup(empty.site, "single-post-first-post")).isEqualTo("aaa-theme//index");
        assertThat(lookup(empty.site, "front-page")).isEqualTo("qwrest//home");
        // "0" is empty too; the last entry is answered even when empty
        Fixture zero = fixture("qwrest");
        content(zero.single, "0");
        content(zero.index, "");
        TemplateView last = call(zero.site, () -> view.lookup("single", false, Optional.empty()))
                .orElseThrow();
        assertThat(last.id()).isEqualTo("aaa-theme//index");
        assertThat(last.content()).isEmpty();
    }

    /**
     * A revision or autosave the revisions module keeps is shown as its stored template with the revision's texts,
     * author, time and id, status {@code inherit}; a row under {@code qwrest} and {@code aaa} takes its id and theme
     * from {@code aaa}, the first term by name (php runs of the revisions routes).
     */
    @Test
    void hc36RevisionsShowTheirStoredTemplate() throws Exception {
        Fixture f = fixture("qwrest");
        Instant time = Instant.parse("2026-02-01T10:00:00Z");
        Optional<LocalDateTime> local = Optional.of(LocalDateTime.parse("2026-02-01T10:00:00"));
        TemplateRevision single = new TemplateRevision(
                901,
                Optional.empty(),
                "Single Posts",
                "Single row",
                HEADER.replace(",\"theme\":\"qwrest\"", "") + "\n\n" + para("DB single v3"),
                time);
        assertThat(call(f.site, () -> view.fromRevision(f.single, TEMPLATE, single)))
                .contains(new TemplateView(
                        "qwrest//single",
                        "qwrest",
                        HEADER + "\n\n" + para("DB single v3"),
                        "single",
                        "custom",
                        Optional.of("theme"),
                        TEMPLATE,
                        "Single row",
                        "Single Posts",
                        "inherit",
                        Optional.of(PostId.of(901)),
                        true,
                        false,
                        Optional.empty(),
                        Optional.empty(),
                        local,
                        local,
                        List.of()));
        TemplateRevision header = new TemplateRevision(
                902, Optional.of(f.jane), "Header v2", "part excerpt", para("DB part header v2"), time);
        assertThat(call(f.site, () -> view.fromRevision(f.header, PART, header)))
                .contains(new TemplateView(
                        "qwrest//header",
                        "qwrest",
                        para("DB part header v2"),
                        "header",
                        "custom",
                        Optional.of("theme"),
                        PART,
                        "part excerpt",
                        "Header v2",
                        "inherit",
                        Optional.of(PostId.of(902)),
                        true,
                        true,
                        Optional.of(f.jane),
                        Optional.of("header"),
                        local,
                        local,
                        List.of()));
        PostId two = row(
                f.site,
                TEMPLATE,
                "publish",
                "two",
                "Two themes",
                "",
                f.admin.value(),
                "2026-01-24T09:00:00Z",
                null,
                "qwrest",
                "aaa");
        TemplateRevision twoRevision =
                new TemplateRevision(903, Optional.empty(), "Two themes", "", para("DB two v3"), time);
        assertThat(call(f.site, () -> view.fromRevision(two, TEMPLATE, twoRevision)))
                .contains(new TemplateView(
                        "aaa//two",
                        "aaa",
                        para("DB two v3"),
                        "two",
                        "custom",
                        Optional.empty(),
                        TEMPLATE,
                        "",
                        "Two themes",
                        "inherit",
                        Optional.of(PostId.of(903)),
                        false,
                        true,
                        Optional.empty(),
                        Optional.empty(),
                        local,
                        local,
                        List.of()));
        // the type must be the stored template's; a page, another site's row and a revision id below 1 show nothing
        assertThat(call(f.site, () -> view.fromRevision(f.header, TEMPLATE, header)))
                .isEmpty();
        assertThat(call(f.site, () -> view.fromRevision(f.single, "page", single)))
                .isEmpty();
        PostId page = post(f.site, "page", "rev-page", "Rev page", f.admin.value());
        assertThat(call(f.site, () -> view.fromRevision(page, TEMPLATE, single)))
                .isEmpty();
        assertThat(call(site("qwrest"), () -> view.fromRevision(f.single, TEMPLATE, single)))
                .isEmpty();
        TemplateRevision zero = new TemplateRevision(0, Optional.empty(), "", "", "", time);
        assertThat(call(f.site, () -> view.fromRevision(f.single, TEMPLATE, zero)))
                .isEmpty();
    }

    @Test
    void fromPostBuildsTemplatesAndTheirRevisions() throws Exception {
        Fixture f = fixture("qwrest");
        assertThat(call(f.site, () -> view.fromPost(f.single, TEMPLATE)))
                .isEqualTo(item(f.site, "qwrest//single", TEMPLATE));
        assertThat(call(f.site, () -> view.fromPost(f.single, PART))).isEmpty();
        assertThat(call(f.site, () -> view.fromPost(f.header, TEMPLATE))).isEmpty();
        PostId revision = revision(
                f.site,
                f.single,
                "Single Posts",
                "Single row",
                HEADER.replace(",\"theme\":\"qwrest\"", "") + "\n\n" + para("DB single v2"),
                "2026-12-29T18:05:57Z");
        assertThat(call(f.site, () -> view.fromPost(revision, TEMPLATE)))
                .contains(new TemplateView(
                        "qwrest//single",
                        "qwrest",
                        HEADER + "\n\n" + para("DB single v2"),
                        "single",
                        "custom",
                        Optional.of("theme"),
                        TEMPLATE,
                        "Single row",
                        "Single Posts",
                        "inherit",
                        Optional.of(revision),
                        true,
                        false,
                        Optional.empty(),
                        Optional.empty(),
                        Optional.of(LocalDateTime.parse("2026-12-29T18:05:57")),
                        Optional.of(LocalDateTime.parse("2026-12-29T18:05:57")),
                        List.of()));
        PostId sampleRevision = revision(f.site, f.sample, "", "", "sample v2", "2026-12-29T18:05:57Z");
        TemplateView sample =
                call(f.site, () -> view.fromPost(sampleRevision, TEMPLATE)).orElseThrow();
        assertThat(sample.id()).isEqualTo("qwrest//page-sample-page");
        assertThat(sample.title()).isEqualTo("Page: Sample Page");
        assertThat(sample.description()).isEqualTo("Template for Sample Page");
        assertThat(sample.isCustom()).isFalse();
        assertThat(sample.hasThemeFile()).isFalse();
        PostId partRevision =
                revision(f.site, f.header, "Header v2", "part excerpt", "part v2", "2026-12-29T18:05:57Z");
        TemplateView header =
                call(f.site, () -> view.fromPost(partRevision, PART)).orElseThrow();
        assertThat(header.id()).isEqualTo("qwrest//header");
        assertThat(header.area()).contains("header");
        assertThat(header.origin()).contains("theme");
        assertThat(header.title()).isEqualTo("Header v2");
        assertThat(header.description()).isEqualTo("part excerpt");
        assertThat(header.status()).isEqualTo("inherit");
        assertThat(call(f.site, () -> view.fromPost(partRevision, TEMPLATE))).isEmpty();
        // a page and a revision of a page are no templates; nor is another site's row
        PostId page = post(f.site, "page", "other-page", "Other", f.admin.value());
        assertThat(call(f.site, () -> view.fromPost(page, TEMPLATE))).isEmpty();
        PostId pageRevision = revision(f.site, page, "Other", "", "x", "2026-12-29T18:05:57Z");
        assertThat(call(f.site, () -> view.fromPost(pageRevision, TEMPLATE))).isEmpty();
        SiteId other = site("qwrest");
        assertThat(call(other, () -> view.fromPost(f.single, TEMPLATE))).isEmpty();
    }

    @Test
    void rowsUnderTheCompatibleNameKeepTheirTermName() throws Exception {
        SiteId site = site("qwrestcompat");
        PostId single = row(
                site, TEMPLATE, "publish", "single", "Single row", "", null, "2026-01-10T09:00:00Z", null, "qwrest");
        row(site, TEMPLATE, "publish", "my-landing", "My Landing", "", null, "2026-01-12T09:00:00Z", null, "qwrest");
        List<TemplateView> listed = list(site, TEMPLATE, TemplateQuery.none());
        assertThat(listed)
                .extracting(TemplateView::id)
                .containsExactly("qwrest//my-landing", "qwrest//single", "qwrestcompat//index");
        Map<String, TemplateView> byId = byId(listed);
        assertThat(byId.get("qwrest//single").theme()).isEqualTo("qwrest");
        assertThat(byId.get("qwrest//single").hasThemeFile()).isTrue();
        assertThat(byId.get("qwrest//my-landing").hasThemeFile()).isFalse();
        assertThat(item(site, "qwrest//single", TEMPLATE).orElseThrow().wpId()).contains(single);
        assertThat(lookup(site, "single")).isEqualTo("qwrest//single");
    }

    @Test
    void eachSiteSeesItsOwnTemplates() throws Exception {
        Fixture a = fixture("qwrest");
        SiteId b = site("qwrestkid");
        PostId kidPage =
                row(b, TEMPLATE, "publish", "page", "B page", "", null, "2026-01-19T09:00:00Z", null, "qwrestkid");
        assertThat(ids(b, TEMPLATE, TemplateQuery.none()).get(0)).isEqualTo("qwrestkid//page");
        assertThat(ids(b, TEMPLATE, TemplateQuery.none())).doesNotContain("aaa-theme//index", "qwrest//single");
        assertThat(ids(a.site, TEMPLATE, TemplateQuery.none())).doesNotContain("qwrestkid//page");
        assertThat(ids(b, TEMPLATE, byWpId(a.single))).isEmpty();
        assertThat(ids(a.site, TEMPLATE, byWpId(kidPage))).isEmpty();
        assertThat(item(b, "qwrest//single", TEMPLATE)).isEmpty();
        assertThat(item(b, "qwrestkid//page", TEMPLATE).orElseThrow().wpId()).contains(kidPage);
        assertThat(item(a.site, "qwrestkid//page", TEMPLATE).orElseThrow().wpId())
                .contains(a.kidPage);
        assertThat(lookup(b, "page-sample-page")).isEqualTo("qwrestkid//page");
        assertThat(lookup(a.site, "page-sample-page")).isEqualTo("qwrest//page-sample-page");
        assertThat(call(b, () -> view.fromPost(a.single, TEMPLATE))).isEmpty();
        // a theme switch shows on the next call
        scope.run(b, () -> {
            options.set(b, "stylesheet", TextNode.valueOf("qwrest"), true);
            options.set(b, "template", TextNode.valueOf("qwrest"), true);
        });
        assertThat(ids(b, TEMPLATE, TemplateQuery.none()))
                .containsExactly(
                        "qwrest//404",
                        "qwrest//archive",
                        "qwrest//home",
                        "qwrest//index",
                        "qwrest//page-wide",
                        "qwrest//page",
                        "qwrest//post-plain",
                        "qwrest//search",
                        "qwrest//single");
        assertThat(lookup(b, "page-sample-page")).isEqualTo("qwrest//page");
    }

    @Test
    void idsAndSlugsNeverThrow() throws Exception {
        Fixture f = fixture("qwrest");
        List<String> ids = new ArrayList<>(List.of(
                "qwrest",
                "//",
                "qwrest//",
                "//single",
                "qwrest//a%00b",
                "qwrest//a\u0000b",
                "qwrest\u0000//single",
                "qwrest//" + "a".repeat(3000),
                "a//b//c",
                "qwrest//sub/../../etc/passwd",
                "qwrest//../../templates/index",
                "qwrest//\ud800",
                "qwrest//%2e%2e/x",
                "qwrest//" + "b".repeat(20_001),
                "q".repeat(20_001) + "//index",
                "qwrest//..\\templates\\index"));
        for (String id : ids) {
            for (String type : List.of(TEMPLATE, PART, "page")) {
                for (boolean fileOnly : List.of(false, true)) {
                    Optional<TemplateView> found = Bounded.bounded(
                            "item " + id.length(),
                            id.length(),
                            () -> call(f.site, () -> view.template(id, type, fileOnly)));
                    assertThat(found)
                            .as("%s %s %s", id.length() > 40 ? id.substring(0, 40) : id, type, fileOnly)
                            .isEmpty();
                }
            }
        }
        StringBuilder segments = new StringBuilder("single");
        for (int i = 0; i < 10_000; i++) {
            segments.append("-a");
        }
        List<String> slugs = List.of(
                "single-post-a\u0001b",
                "\u0000",
                "single-\u0000",
                "taxonomy-\ud800",
                segments.toString(),
                "page-\n",
                "x".repeat(3000));
        for (String slug : slugs) {
            Optional<TemplateView> found = Bounded.bounded(
                    "lookup " + slug.length(),
                    slug.length(),
                    () -> call(f.site, () -> view.lookup(slug, false, Optional.of(slug))));
            assertThat(found).isPresent();
        }
        assertThat(lookup(f.site, "single-post-a\u0001b")).isEqualTo("qwrest//single");
        assertThat(call(f.site, () -> view.templates("page", TemplateQuery.none())))
                .isEmpty();
        assertThat(call(f.site, () -> view.templates(TEMPLATE, byWpId(PostId.of(Long.MAX_VALUE)))))
                .isEmpty();
    }

    // ---- the fixture

    /** The rows of WordPress's run on one site, and its users. */
    final class Fixture {
        SiteId site;
        UserId admin;
        UserId jane;
        PostId single;
        PostId landing;
        PostId sample;
        PostId archive;
        PostId search;
        PostId date;
        PostId index;
        PostId home;
        PostId kidPage;
        PostId header;
        PostId myPart;
        PostId noArea;
        PostId kidFooter;
    }

    /** A new site with {@code stylesheet} active and WordPress's rows: the templates and parts of the php run. */
    private Fixture fixture(String stylesheet) throws Exception {
        Fixture f = new Fixture();
        f.site = site(stylesheet);
        f.admin = UserId.of(user(f.site, "administrator", "admin-" + uuid(), "Site Admin"));
        f.jane = UserId.of(user(f.site, "author", "jane-" + uuid(), "Jane Doe"));
        long admin = f.admin.value();
        post(f.site, "page", "sample-page", "Sample Page", admin);
        f.single = row(
                f.site,
                TEMPLATE,
                "publish",
                "single",
                "Single Posts",
                "Single row",
                admin,
                "2026-01-10T09:00:00Z",
                "2026-01-11T09:00:00Z",
                "qwrest");
        content(f.single, HEADER.replace(",\"theme\":\"qwrest\"", "") + "\n\n" + para("DB single v3"));
        meta(f.single, "{\"origin\":[\"theme\"]}");
        f.landing = row(
                f.site,
                TEMPLATE,
                "publish",
                "my-landing",
                "My Landing",
                "Landing page",
                f.jane.value(),
                "2026-01-12T09:00:00Z",
                null,
                "qwrest");
        f.sample = row(
                f.site, TEMPLATE, "publish", "page-sample-page", "", "", admin, "2026-01-13T09:00:00Z", null, "qwrest");
        meta(f.sample, "{\"is_wp_suggestion\":[\"1\"]}");
        f.archive = row(
                f.site,
                TEMPLATE,
                "draft",
                "archive",
                "Archive draft",
                "",
                admin,
                "2026-01-14T09:00:00Z",
                null,
                "qwrest");
        f.search = row(
                f.site,
                TEMPLATE,
                "auto-draft",
                "search",
                "Search auto-draft",
                "",
                admin,
                "2026-01-15T09:00:00Z",
                null,
                "qwrest");
        f.date = row(
                f.site, TEMPLATE, "trash", "date", "Date trashed", "", admin, "2026-01-16T09:00:00Z", null, "qwrest");
        f.index = row(
                f.site,
                TEMPLATE,
                "publish",
                "index",
                "Index two themes",
                "",
                admin,
                "2026-01-17T09:00:00Z",
                null,
                "qwrest",
                "aaa-theme");
        f.home = row(
                f.site, TEMPLATE, "publish", "home", "Home other", "", admin, "2026-01-18T09:00:00Z", null, "qwother");
        f.kidPage = row(
                f.site, TEMPLATE, "publish", "page", "Kid page", "", admin, "2026-01-19T09:00:00Z", null, "qwrestkid");
        f.header = row(f.site, PART, "publish", "header", "Header", "", admin, "2026-01-20T09:00:00Z", null, "qwrest");
        area(f.site, f.header, "header");
        meta(f.header, "{\"origin\":[\"theme\"]}");
        f.myPart =
                row(f.site, PART, "publish", "my-part", "My part", "", admin, "2026-01-21T09:00:00Z", null, "qwrest");
        area(f.site, f.myPart, "uncategorized");
        f.noArea =
                row(f.site, PART, "publish", "no-area", "No area", "", admin, "2026-01-22T09:00:00Z", null, "qwrest");
        f.kidFooter = row(
                f.site,
                PART,
                "publish",
                "kid-footer",
                "Kid footer DB",
                "",
                admin,
                "2026-01-23T09:00:00Z",
                null,
                "qwrestkid");
        area(f.site, f.kidFooter, "footer");
        return f;
    }

    private TemplateView file(
            String theme,
            String slug,
            String title,
            String description,
            boolean custom,
            List<String> types,
            String content) {
        return new TemplateView(
                theme + "//" + slug,
                theme,
                content,
                slug,
                "theme",
                Optional.empty(),
                TEMPLATE,
                description,
                title,
                "publish",
                Optional.empty(),
                true,
                custom,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                types);
    }

    private static TemplateView part(String theme, String slug, String title, String area, String content) {
        return new TemplateView(
                theme + "//" + slug,
                theme,
                content,
                slug,
                "theme",
                Optional.empty(),
                PART,
                "",
                title,
                "publish",
                Optional.empty(),
                true,
                true,
                Optional.empty(),
                Optional.of(area),
                Optional.empty(),
                Optional.empty(),
                List.of());
    }

    private static TemplateView row(
            String theme,
            String slug,
            String type,
            String title,
            String description,
            String status,
            PostId id,
            boolean hasThemeFile,
            boolean custom,
            Optional<String> origin,
            UserId author,
            Optional<String> area,
            String modified,
            String date,
            String content) {
        return new TemplateView(
                theme + "//" + slug,
                theme,
                content,
                slug,
                "custom",
                origin,
                type,
                description,
                title,
                status,
                Optional.of(id),
                hasThemeFile,
                custom,
                Optional.of(author),
                area,
                Optional.of(LocalDateTime.parse(modified)),
                Optional.of(LocalDateTime.parse(date)),
                List.of());
    }

    /** The description WordPress gives a default template type. */
    private static String defaults(String slug) {
        return TemplateNames.defaultTypes().get(slug).description();
    }

    static String para(String text) {
        return "<!-- wp:paragraph -->\n<p>" + text + "</p>\n<!-- /wp:paragraph -->";
    }

    static String partPara(String slug) {
        return para("DB part " + slug);
    }

    private static TemplateQuery byWpId(PostId id) {
        return new TemplateQuery(Optional.of(id), null, null);
    }

    private static TemplateQuery storedOnly(String area, String type) {
        return new TemplateQuery(null, Optional.ofNullable(area), Optional.ofNullable(type), true);
    }

    private static TemplateQuery postType(String type) {
        return new TemplateQuery(null, null, Optional.of(type));
    }

    private static TemplateQuery area(String area) {
        return new TemplateQuery(null, Optional.of(area), null);
    }

    private List<TemplateView> list(SiteId site, String type, TemplateQuery query) {
        return call(site, () -> view.templates(type, query));
    }

    private List<String> ids(SiteId site, String type, TemplateQuery query) {
        return list(site, type, query).stream().map(TemplateView::id).toList();
    }

    private static Map<String, TemplateView> byId(List<TemplateView> templates) {
        Map<String, TemplateView> byId = new LinkedHashMap<>();
        templates.forEach(template -> byId.put(template.id(), template));
        return byId;
    }

    private Optional<TemplateView> item(SiteId site, String id, String type) {
        return call(site, () -> view.template(id, type, false));
    }

    private String lookup(SiteId site, String slug) {
        return call(site, () -> view.lookup(slug, false, Optional.empty()))
                .map(TemplateView::id)
                .orElse("(none)");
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

    private static String uuid() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    /** A new site whose active theme is {@code stylesheet} (its parent from its own header). */
    private SiteId site(String stylesheet) throws Exception {
        String template = stylesheet.equals("qwrestkid") ? "qwrest" : stylesheet;
        String domain = "view-" + uuid() + ".test";
        SiteId site =
                system.call(() -> sites.create(NewSite.of(domain, "/", "View")).id());
        scope.run(site, () -> {
            options.set(site, "stylesheet", TextNode.valueOf(stylesheet), true);
            options.set(site, "template", TextNode.valueOf(template), true);
        });
        ThemeApp.settleSeeding(site);
        return site;
    }

    /** A user of {@code site} with {@code role}. */
    private long user(SiteId site, String role, String nicename, String displayName) {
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
                "insert into qw_site_membership (site_id, user_id, roles, capabilities) values (?, ?, " + json() + ", "
                        + json() + ")",
                site.value(),
                user,
                "[\"" + role + "\"]",
                "{}");
        return user;
    }

    /** A published post of {@code type}, written past the services. */
    private PostId post(SiteId site, String type, String slug, String title, long author) {
        return insert(
                site,
                type,
                "publish",
                slug,
                title,
                "",
                author,
                "2026-01-05T09:00:00Z",
                "2026-01-05T09:00:00Z",
                "hello",
                null);
    }

    /**
     * A stored template or part written past the services, dated {@code date} and modified {@code modified} (the
     * date when {@code null}), under each theme term (made when the site has none of that name).
     */
    private PostId row(
            SiteId site,
            String type,
            String status,
            String slug,
            String title,
            String excerpt,
            Long author,
            String date,
            String modified,
            String... themes) {
        PostId post = insert(
                site,
                type,
                status,
                slug,
                title,
                excerpt,
                author,
                date,
                modified == null ? date : modified,
                para(type.equals(PART) ? "DB part " + slug : "DB " + slug),
                null);
        for (String theme : themes) {
            assign(site, post, term(site, "wp_theme", theme));
        }
        return post;
    }

    /** A revision of {@code parent}, by no author, dated {@code date}. */
    private PostId revision(SiteId site, PostId parent, String title, String excerpt, String content, String date) {
        return insert(
                site,
                "revision",
                "inherit",
                parent.value() + "-revision-v1",
                title,
                excerpt,
                null,
                date,
                date,
                content,
                parent);
    }

    private PostId insert(
            SiteId site,
            String type,
            String status,
            String slug,
            String title,
            String excerpt,
            Long author,
            String date,
            String modified,
            String content,
            PostId parent) {
        String guid = "guid-" + UUID.randomUUID();
        Jdbc.update(
                dataSource,
                "insert into qw_post (site_id, type, status, slug, title, content, excerpt, author_id, parent_id,"
                        + " published_at, created_at, modified_at, comment_status, ping_status, guid) values (?, ?, ?,"
                        + " ?, ?, ?, ?, ?, ?, " + instant() + ", " + instant() + ", " + instant()
                        + ", 'closed', 'closed', ?)",
                site.value(),
                type,
                status,
                slug,
                title,
                content,
                excerpt,
                author,
                parent == null ? null : parent.value(),
                instantText(date),
                instantText(date),
                instantText(modified),
                guid);
        return PostId.of(firstId("select id from qw_post where guid = ?", guid));
    }

    private void area(SiteId site, PostId post, String area) {
        assign(site, post, term(site, "wp_template_part_area", area));
    }

    /** The term of {@code taxonomy} named {@code name} on {@code site}, made when it has none. */
    private long term(SiteId site, String taxonomy, String name) {
        List<List<Object>> known = Jdbc.rows(
                dataSource, "select id, name from qw_term where site_id = ? and taxonomy = ?", site.value(), taxonomy);
        for (List<Object> each : known) {
            if (name.equals(each.get(1))) {
                return ((Number) each.get(0)).longValue();
            }
        }
        String slug = "t-" + uuid();
        Jdbc.update(
                dataSource,
                "insert into qw_term (site_id, taxonomy, name, slug, parent_id, description) values (?, ?, ?, ?, null,"
                        + " '')",
                site.value(),
                taxonomy,
                name,
                slug);
        return firstId("select id from qw_term where site_id = ? and slug = ?", site.value(), slug);
    }

    private void assign(SiteId site, PostId post, long term) {
        Jdbc.update(
                dataSource,
                "insert into qw_term_assignment (site_id, post_id, term_id) values (?, ?, ?)",
                site.value(),
                post.value(),
                term);
    }

    private void content(PostId post, String content) {
        Jdbc.update(dataSource, "update qw_post set content = ? where id = ?", content, post.value());
    }

    private void meta(PostId post, String json) {
        Jdbc.update(dataSource, "update qw_post set meta = " + json() + " where id = ?", json, post.value());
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
