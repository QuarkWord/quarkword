package org.quarkword.importwxr.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.importwxr.ImportId;
import org.quarkword.importwxr.ImportOptions;
import org.quarkword.importwxr.ImportSource;
import org.quarkword.importwxr.WxrImports;
import org.quarkword.importwxr.runtime.ImportWorker;
import org.quarkword.taxonomy.ThemeTermPosts;
import org.quarkword.taxonomy.ThemeTermPosts.ThemeTermPost;

/**
 * Template parts imported for several themes keep their slugs per theme: each part's slug is checked against the parts
 * of the theme its item names (its first {@code wp_theme} term that carries a slug), not against the active theme's,
 * so every theme's {@code header} is found again under its own name. The active theme is {@code qwhybrid}.
 */
class ImportTemplatePartsDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = ImportWxrApp.with(
                    ImportTemplatePartsDbTest.class,
                    ItemPhaseSteps.class,
                    ItemWorld.class,
                    TermWorld.class,
                    AuthorWorld.class,
                    AuthorWorld.Log.class)
            .overrideConfigKey("quarkword.theme.synthetic.stylesheet", "qwhybrid");

    private static final String PART = "wp_template_part";

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    WxrImports imports;

    @Inject
    ImportWorker worker;

    @Inject
    FakeUserProvisioner idp;

    @Inject
    ThemeTermPosts themePosts;

    SiteId site;

    /** The importing user: an administrator of the site. */
    UserId importer;

    @BeforeEach
    void aSiteRunningQwhybrid() throws Exception {
        worker.startForTest();
        AuthorWorld.clean(dataSource);
        ItemWorld.clean(dataSource);
        idp.reset();
        importer = AuthorWorld.profile(dataSource, "importer", null);
        TestData.member(dataSource, TestData.MAIN, importer, "[\"administrator\"]");
        site = TestData.site(dataSource);
        TestData.member(dataSource, site, importer, "[\"administrator\"]");
    }

    @AfterEach
    void noJobStaysActive() throws InterruptedException {
        idp.reset();
        worker.startForTest();
        AuthorWorld.awaitNoActiveJob(dataSource);
    }

    @Test
    void twoThemesKeepTheirSlugs() throws Exception {
        run(ItemWorld.export(
                "http://parts.example.test",
                part(201L, "Hybrid header", "header", theme("qwhybrid")),
                part(202L, "Hybrid footer", "footer", theme("qwhybrid")),
                part(203L, "Classic header", "header", theme("qwclassicb")),
                part(204L, "Classic footer", "footer", theme("qwclassicb")),
                // a theme term without a slug is not read: the part is checked under the next one
                part(
                        205L,
                        "Other footer",
                        "footer",
                        "<category domain=\"wp_theme\"><![CDATA[qwhybrid]]></category>" + theme("qwother"))));

        Map<String, ItemWorld.Post> stored = Map.of(
                "Hybrid header", ItemWorld.post(dataSource, site, "Hybrid header"),
                "Hybrid footer", ItemWorld.post(dataSource, site, "Hybrid footer"),
                "Classic header", ItemWorld.post(dataSource, site, "Classic header"),
                "Classic footer", ItemWorld.post(dataSource, site, "Classic footer"),
                "Other footer", ItemWorld.post(dataSource, site, "Other footer"));
        assertThat(stored.get("Hybrid header").slug()).isEqualTo("header");
        assertThat(stored.get("Hybrid footer").slug()).isEqualTo("footer");
        assertThat(stored.get("Classic header").slug()).isEqualTo("header");
        assertThat(stored.get("Classic footer").slug()).isEqualTo("footer");
        assertThat(stored.get("Other footer").slug()).isEqualTo("footer");
        assertThat(stored.values()).extracting(ItemWorld.Post::type).containsOnly(PART);
        assertThat(ItemWorld.terms(dataSource, stored.get("Classic header").id()))
                .containsExactly("wp_theme/qwclassicb");
        assertThat(ItemWorld.terms(dataSource, stored.get("Other footer").id())).containsExactly("wp_theme/qwother");

        // each theme's header lookup finds its own imported part
        assertThat(headers("qwhybrid"))
                .containsExactly(PostId.of(stored.get("Hybrid header").id()));
        assertThat(headers("qwclassicb"))
                .containsExactly(PostId.of(stored.get("Classic header").id()));
        assertThat(onSite(() -> themePosts.templates(PART, List.of("qwother"), List.of("footer"), 1)))
                .extracting(ThemeTermPost::id)
                .containsExactly(PostId.of(stored.get("Other footer").id()));

        // a second import of the same export finds every part and adds none
        run(ItemWorld.export("http://parts.example.test", part(203L, "Classic header", "header", theme("qwclassicb"))));
        assertThat(Jdbc.count(dataSource, "select count(*) from qw_post where site_id = ?", site.value()))
                .isEqualTo(5);
    }

    @Test
    void aThemeTermTheSiteHasGivesItsName() throws Exception {
        // the site's theme term with the slug qwclassicb is named otherwise, and holds a header part
        Jdbc.update(
                dataSource,
                "insert into qw_term (site_id, taxonomy, name, slug, description) values (?, 'wp_theme', ?, ?, '')",
                site.value(),
                "Classic B",
                "qwclassicb");
        long term = Jdbc.count(
                dataSource,
                "select id from qw_term where site_id = ? and taxonomy = 'wp_theme' and slug = 'qwclassicb'",
                site.value());
        Jdbc.update(
                dataSource,
                "insert into qw_post (site_id, type, status, slug, title, content, excerpt, created_at, modified_at,"
                        + " comment_status, ping_status, guid) values (?, ?, 'publish', 'header', 'Stored header', '',"
                        + " '', " + TestDb.now() + ", " + TestDb.now() + ", 'open', 'open', 'stored-header')",
                site.value(),
                PART);
        long stored = Jdbc.count(dataSource, "select id from qw_post where guid = 'stored-header'");
        Jdbc.update(
                dataSource,
                "insert into qw_term_assignment (site_id, post_id, term_id) values (?, ?, ?)",
                site.value(),
                stored,
                term);

        run(ItemWorld.export("http://parts.example.test", part(211L, "Classic header", "header", theme("qwclassicb"))));

        // the item's part gets that term, and its slug is checked under that term's name
        ItemWorld.Post imported = ItemWorld.post(dataSource, site, "Classic header");
        assertThat(ItemWorld.terms(dataSource, imported.id())).containsExactly("wp_theme/qwclassicb");
        assertThat(imported.slug()).isEqualTo("header-2");
    }

    private List<PostId> headers(String theme) throws Exception {
        return onSite(() -> themePosts.templates(PART, List.of(theme), List.of("header"), 1)).stream()
                .map(ThemeTermPost::id)
                .toList();
    }

    private static String part(Long id, String title, String slug, String terms) {
        return ItemWorld.item(
                id,
                PART,
                "publish",
                title,
                "<!-- wp:paragraph --><p>" + title + "</p><!-- /wp:paragraph -->",
                "<wp:post_name>" + ItemWorld.cdata(slug) + "</wp:post_name>" + terms);
    }

    private static String theme(String name) {
        return ItemWorld.term("wp_theme", name, name);
    }

    private <T> T onSite(Callable<T> work) throws Exception {
        return Identities.onSite(site, Identities.user(importer), work);
    }

    private void run(ImportSource export) throws Exception {
        ImportId id = onSite(() -> imports.start(
                site, export, new ImportOptions(false, false, true, Map.of(), Optional.empty(), Optional.empty())));
        assertThat(AuthorWorld.awaitEnd(dataSource, id))
                .as("the state of import %s: %s", id.value(), AuthorWorld.jobRow(dataSource, id))
                .isEqualTo("DONE");
    }
}
