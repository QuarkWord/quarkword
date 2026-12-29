package org.quarkword.taxonomy.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.TermId;
import org.quarkword.persistence.SiteScopedNativeSql;
import org.quarkword.taxonomy.ThemeTermPosts;
import org.quarkword.taxonomy.ThemeTermPosts.TemplateRow;

/**
 * The stored templates the block templates view reads, on both databases: rows of any asked status under a theme term
 * named exactly as asked, or one post by id whatever its type, status and theme, each whole with all its theme and
 * area term names, the names in the order WordPress's term table gives them (MariaDB's {@code utf8mb4_unicode_520_ci},
 * whatever QuarkWord's database collates by). Only the current site's rows are read.
 */
@SiteScopedNativeSql
class ThemeTemplateRowsDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = TaxonomyApp.multisite(ThemeTemplateRowsDbTest.class);

    private static final String TEMPLATE = "wp_template";
    private static final String PART = "wp_template_part";
    private static final List<String> FOUND = List.of("auto-draft", "draft", "publish", "trash");

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    ThemeTermPosts themePosts;

    @Test
    void rowsOfTheAskedStatusesTypeThemeAndSlug() throws Exception {
        SiteId site = TestData.site(dataSource);
        TermId rest = theme(site, "qwrest");
        TermId other = theme(site, "qwother");
        PostId single = row(site, TEMPLATE, "publish", "single", "2026-01-10T09:00:00Z", rest);
        PostId draft = row(site, TEMPLATE, "draft", "archive", "2026-01-14T09:00:00Z", rest);
        PostId auto = row(site, TEMPLATE, "auto-draft", "search", "2026-01-15T09:00:00Z", rest);
        PostId trash = row(site, TEMPLATE, "trash", "date", "2026-01-16T09:00:00Z", rest);
        row(site, TEMPLATE, "private", "private-one", "2026-01-17T09:00:00Z", rest);
        PostId home = row(site, TEMPLATE, "publish", "home", "2026-01-18T09:00:00Z", other);
        PostId part = row(site, PART, "publish", "single", "2026-01-19T09:00:00Z", rest);
        row(site, TEMPLATE, "publish", "bare", "2026-01-20T09:00:00Z");

        assertThat(ids(onSite(
                        site,
                        () -> themePosts.templateRows(
                                TEMPLATE, List.of("publish"), List.of("qwrest"), Optional.empty()))))
                .containsExactly(single);
        assertThat(ids(onSite(
                        site, () -> themePosts.templateRows(TEMPLATE, FOUND, List.of("qwrest"), Optional.empty()))))
                .containsExactly(trash, auto, draft, single);
        assertThat(ids(onSite(
                        site,
                        () -> themePosts.templateRows(
                                TEMPLATE, FOUND, List.of("qwrest", "qwother"), Optional.empty()))))
                .containsExactly(home, trash, auto, draft, single);
        assertThat(ids(onSite(
                        site,
                        () -> themePosts.templateRows(TEMPLATE, FOUND, List.of("qwrest"), Optional.of("single")))))
                .containsExactly(single);
        assertThat(ids(onSite(
                        site, () -> themePosts.templateRows(PART, FOUND, List.of("qwrest"), Optional.of("single")))))
                .containsExactly(part);
        // names and slugs are compared exactly on both databases
        for (Optional<String> slug : List.of(Optional.of("SINGLE"), Optional.of("single "), Optional.of("singl"))) {
            assertThat(onSite(site, () -> themePosts.templateRows(TEMPLATE, FOUND, List.of("qwrest"), slug)))
                    .isEmpty();
        }
        for (String name : List.of("QWREST", "qwrest ", "qwres")) {
            assertThat(onSite(site, () -> themePosts.templateRows(TEMPLATE, FOUND, List.of(name), Optional.empty())))
                    .isEmpty();
        }
        // the whole post comes back, with its terms
        TemplateRow found = onSite(
                        site, () -> themePosts.templateRows(TEMPLATE, FOUND, List.of("qwrest"), Optional.of("archive")))
                .get(0);
        assertThat(found.post().status()).isEqualTo("draft");
        assertThat(found.post().slug()).isEqualTo("archive");
        assertThat(found.post().publishedAt()).contains(Instant.parse("2026-01-14T09:00:00Z"));
        assertThat(found.themes()).containsExactly("qwrest");
        assertThat(found.areas()).isEmpty();
        // nothing for an empty status or theme list, nor outside a site
        assertThat(onSite(
                        site, () -> themePosts.templateRows(TEMPLATE, List.of(), List.of("qwrest"), Optional.empty())))
                .isEmpty();
        assertThat(onSite(site, () -> themePosts.templateRows(TEMPLATE, FOUND, List.of(), Optional.empty())))
                .isEmpty();
        assertThat(themePosts.templateRows(TEMPLATE, FOUND, List.of("qwrest"), Optional.empty()))
                .isEmpty();
    }

    @Test
    void newestFirstAndTheLowerIdAmongEqualDates() throws Exception {
        SiteId site = TestData.site(dataSource);
        TermId rest = theme(site, "qwrest");
        PostId older = row(site, TEMPLATE, "publish", "older", "2026-01-01T09:00:00Z", rest);
        PostId b = row(site, TEMPLATE, "publish", "eq-b", "2026-02-01T09:00:00Z", rest);
        PostId a = row(site, TEMPLATE, "publish", "eq-a", "2026-02-01T09:00:00Z", rest);
        assertThat(ids(onSite(
                        site, () -> themePosts.templateRows(TEMPLATE, FOUND, List.of("qwrest"), Optional.empty()))))
                .containsExactly(b, a, older);
    }

    @Test
    void hc27TermNamesInWordPressOrder() throws Exception {
        SiteId site = TestData.site(dataSource);
        List<List<String>> pairs = List.of(
                List.of("Zeta", "alpha"),
                List.of("b_x", "b-x"),
                List.of("bx", "b_x"),
                List.of("qwrest", "QWother"),
                List.of("a10", "a9"),
                List.of("qwrest", "aaa-theme"));
        List<List<String>> expected = List.of(
                List.of("alpha", "Zeta"),
                List.of("b_x", "b-x"),
                List.of("b_x", "bx"),
                List.of("QWother", "qwrest"),
                List.of("a10", "a9"),
                List.of("aaa-theme", "qwrest"));
        for (int i = 0; i < pairs.size(); i++) {
            List<String> pair = pairs.get(i);
            String slug = "pair-" + i;
            PostId post = row(
                    site,
                    TEMPLATE,
                    "publish",
                    slug,
                    "2026-01-01T09:00:00Z",
                    theme(site, pair.get(0)),
                    theme(site, pair.get(1)));
            assertThat(onSite(site, () -> themePosts.templateRow(post))
                            .orElseThrow()
                            .themes())
                    .as("%s", pair)
                    .isEqualTo(expected.get(i));
            assertThat(onSite(
                                    site,
                                    () -> themePosts.templateRows(
                                            TEMPLATE, FOUND, List.of(pair.get(0)), Optional.of(slug)))
                            .get(0)
                            .themes())
                    .isEqualTo(expected.get(i));
        }
    }

    @Test
    void onePostByIdWithItsAreasWhateverItsTypeAndStatus() throws Exception {
        SiteId site = TestData.site(dataSource);
        TermId rest = theme(site, "qwrest");
        TermId header = TestData.term(dataSource, site, "wp_template_part_area", "header", "header", null);
        TermId footer = TestData.term(dataSource, site, "wp_template_part_area", "footer", "footer", null);
        PostId part = row(site, PART, "trash", "header", "2026-01-20T09:00:00Z", rest, header, footer);
        TemplateRow found = onSite(site, () -> themePosts.templateRow(part)).orElseThrow();
        assertThat(found.post().type()).isEqualTo(PART);
        assertThat(found.post().status()).isEqualTo("trash");
        assertThat(found.themes()).containsExactly("qwrest");
        assertThat(found.areas()).containsExactly("footer", "header");
        // a revision has no terms of its own
        PostId revision = TestData.post(dataSource, site, "revision", "inherit", part.value() + "-revision-v1", "");
        Jdbc.update(dataSource, "update qw_post set parent_id = ? where id = ?", part.value(), revision.value());
        TemplateRow stored =
                onSite(site, () -> themePosts.templateRow(revision)).orElseThrow();
        assertThat(stored.post().parent()).contains(part);
        assertThat(stored.themes()).isEmpty();
        assertThat(stored.areas()).isEmpty();
        // another site's post and a missing one are nothing
        SiteId other = TestData.site(dataSource);
        assertThat(onSite(other, () -> themePosts.templateRow(part))).isEmpty();
        assertThat(onSite(site, () -> themePosts.templateRow(PostId.of(Long.MAX_VALUE))))
                .isEmpty();
        assertThat(themePosts.templateRow(part)).isEmpty();
        assertThat(onSite(other, () -> themePosts.templateRows(PART, FOUND, List.of("qwrest"), Optional.empty())))
                .isEmpty();
    }

    @Test
    void hostileNamesAndSlugsFindNothing() throws Exception {
        SiteId site = TestData.site(dataSource);
        row(site, TEMPLATE, "publish", "single", "2026-01-01T09:00:00Z", theme(site, "qwrest"));
        String nul = "single\u0000";
        String lone = "single\ud800";
        String overlong = "s".repeat(201);
        for (String slug : List.of(nul, lone, overlong)) {
            assertThat(onSite(
                            site, () -> themePosts.templateRows(TEMPLATE, FOUND, List.of("qwrest"), Optional.of(slug))))
                    .isEmpty();
        }
        for (String name : List.of("qwrest\u0000", "qwrest\ud800", "q".repeat(201), "")) {
            assertThat(onSite(site, () -> themePosts.templateRows(TEMPLATE, FOUND, List.of(name), Optional.empty())))
                    .isEmpty();
        }
        assertThat(onSite(site, () -> themePosts.templateRows("wp_\u0000", FOUND, List.of("qwrest"), Optional.empty())))
                .isEmpty();
        assertThat(onSite(site, () -> themePosts.templateRows(TEMPLATE, FOUND, List.of("qwrest"), null)))
                .isEmpty();
        assertThat(onSite(site, () -> themePosts.templateRow(null))).isEmpty();
    }

    private <T> T onSite(SiteId site, Callable<T> work) throws Exception {
        return Identities.onSite(site, Identities.anonymous(), work);
    }

    private static List<PostId> ids(List<TemplateRow> rows) {
        return rows.stream().map(row -> row.post().id()).toList();
    }

    private TermId theme(SiteId site, String name) {
        String slug = "theme-" + name.toLowerCase().replace('_', 'u');
        List<String> known = Jdbc.strings(
                dataSource,
                "select id from qw_term where site_id = ? and taxonomy = 'wp_theme' and slug = ?",
                site.value(),
                slug);
        if (!known.isEmpty()) {
            return TermId.of(Long.parseLong(known.get(0)));
        }
        return TestData.term(dataSource, site, "wp_theme", name, slug, null);
    }

    /** A row of {@code type} and {@code status} with the stored slug {@code slug}, dated {@code date}, in each term. */
    private PostId row(SiteId site, String type, String status, String slug, String date, TermId... terms) {
        PostId post = TestData.post(dataSource, site, type, status, slug, slug);
        Jdbc.update(
                dataSource,
                "update qw_post set published_at = " + instant() + " where id = ?",
                text(date),
                post.value());
        for (TermId term : terms) {
            TestData.assign(dataSource, site, post, term);
        }
        return post;
    }

    private static String instant() {
        return TestDb.kind().equals("postgresql") ? "cast(? as timestamp with time zone)" : "cast(? as datetime(6))";
    }

    private static String text(String iso) {
        return TestDb.kind().equals("postgresql") ? iso : iso.replace("T", " ").replace("Z", "");
    }
}
