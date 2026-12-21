package org.quarkword.taxonomy.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.TermId;
import org.quarkword.persistence.SiteScopedNativeSql;
import org.quarkword.taxonomy.ThemeTermPosts;
import org.quarkword.taxonomy.ThemeTermPosts.ThemeTermPost;

/**
 * The database templates of a theme, read as WordPress's {@code get_block_templates} reads them: published rows of the
 * current site only, under a theme term named exactly as asked, with a stored slug equal to an asked slug once that is
 * sanitized as a query slug, the newest first and the lower id first among equal dates, and no more rows than the
 * caller's limit, counted after the exact comparison. Names and slugs that differ by case, accent or a trailing space
 * find nothing on either database.
 */
@SiteScopedNativeSql
class ThemeTermTemplatesDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = TaxonomyApp.multisite(ThemeTermTemplatesDbTest.class);

    private static final String TEMPLATE = "wp_template";

    /** The slugs the template loader asks for on the single post {@code hello-world}. */
    private static final List<String> SINGLE = List.of("single-post-hello-world", "single-post", "single");

    private static final List<String> THEME = List.of("qwhybrid");

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    ThemeTermPosts themePosts;

    @Test
    void publishedRowsOfTheThemeOnly() throws Exception {
        // one row in each status but publish: anonymous or logged in, none is a template
        SiteId site = TestData.site(dataSource);
        TermId hybrid = themeTerm(site, "qwhybrid", "qwhybrid");
        for (String status : List.of("draft", "private", "pending", "trash", "auto-draft")) {
            row(site, TEMPLATE, status, "single", "2026-01-01T00:00:00Z", hybrid);
        }
        row(site, TEMPLATE, "future", "single", "2099-01-01T00:00:00Z", hybrid);
        for (SecurityIdentity identity : List.of(Identities.anonymous(), Identities.system())) {
            assertThat(onSite(site, identity, () -> themePosts.templates(TEMPLATE, THEME, SINGLE, 3)))
                    .isEmpty();
        }
        // a row stored for another theme only
        SiteId other = TestData.site(dataSource);
        row(other, TEMPLATE, "publish", "single", "2026-01-01T00:00:00Z", themeTerm(other, "qwclassicb", "qwclassicb"));
        themeTerm(other, "qwhybrid", "qwhybrid");
        assertThat(templates(other, THEME, SINGLE, 3)).isEmpty();
        // a row without a theme term
        SiteId bare = TestData.site(dataSource);
        themeTerm(bare, "qwhybrid", "qwhybrid");
        row(bare, TEMPLATE, "publish", "single", "2026-01-01T00:00:00Z");
        // nor one in a term of another taxonomy that has the theme's name
        row(
                bare,
                TEMPLATE,
                "publish",
                "single",
                "2026-01-01T00:00:00Z",
                TestData.term(dataSource, bare, "category", "qwhybrid", "qwhybrid", null));
        assertThat(templates(bare, THEME, SINGLE, 3)).isEmpty();
        assertThat(templates(bare, THEME)).isEmpty();
        // a row under two theme terms, another theme's first: it is the asked theme's
        SiteId two = TestData.site(dataSource);
        PostId both = row(
                two,
                TEMPLATE,
                "publish",
                "single",
                "2026-01-01T00:00:00Z",
                themeTerm(two, "qwclassicb", "qwclassicb"),
                themeTerm(two, "qwhybrid", "qwhybrid"));
        assertThat(templates(two, THEME, SINGLE, 3))
                .containsExactly(new ThemeTermPost(both, "single", "qwhybrid", Instant.parse("2026-01-01T00:00:00Z")));
        // one published row: found, whoever asks; a part of the same slug is not a template
        SiteId one = TestData.site(dataSource);
        TermId own = themeTerm(one, "qwhybrid", "qwhybrid");
        PostId single = row(one, TEMPLATE, "publish", "single", "2026-01-01T00:00:00Z", own);
        row(one, "wp_template_part", "publish", "single", "2026-02-01T00:00:00Z", own);
        assertThat(onSite(one, Identities.anonymous(), () -> themePosts.templates(TEMPLATE, THEME, SINGLE, 3)))
                .containsExactly(
                        new ThemeTermPost(single, "single", "qwhybrid", Instant.parse("2026-01-01T00:00:00Z")));
        // the private row of the first site stays hidden from a logged-in administrator too
        SiteId hidden = TestData.site(dataSource);
        row(hidden, TEMPLATE, "private", "single", "2026-01-01T00:00:00Z", themeTerm(hidden, "qwhybrid", "qwhybrid"));
        assertThat(onSite(hidden, Identities.system(), () -> themePosts.templates(TEMPLATE, THEME, SINGLE, 3)))
                .isEmpty();
    }

    @Test
    void newestFirst() throws Exception {
        // the newer row first, whatever the insert order
        SiteId site = TestData.site(dataSource);
        TermId hybrid = themeTerm(site, "qwhybrid", "qwhybrid");
        PostId newer = row(site, TEMPLATE, "publish", "single", "2025-01-01T00:00:00Z", hybrid);
        PostId older = row(site, TEMPLATE, "publish", "single", "2020-01-01T00:00:00Z", hybrid);
        assertThat(ids(templates(site, THEME, SINGLE, 3))).containsExactly(newer, older);
        // equal dates: the row inserted first (the lower id) first
        SiteId tie = TestData.site(dataSource);
        TermId tieTheme = themeTerm(tie, "qwhybrid", "qwhybrid");
        PostId first = row(tie, TEMPLATE, "publish", "single", "2025-01-01T00:00:00Z", tieTheme);
        PostId second = row(tie, TEMPLATE, "publish", "single", "2025-01-01T00:00:00Z", tieTheme);
        assertThat(ids(templates(tie, THEME, SINGLE, 3))).containsExactly(first, second);
        assertThat(templates(tie, THEME, SINGLE, 3))
                .extracting(ThemeTermPost::date)
                .containsOnly(Instant.parse("2025-01-01T00:00:00Z"));
    }

    @Test
    void rowLimitAsWordPress() throws Exception {
        // three newer rows of one slug fill the three rows: the specific template is not among them
        SiteId crowded = TestData.site(dataSource);
        TermId hybrid = themeTerm(crowded, "qwhybrid", "qwhybrid");
        row(crowded, TEMPLATE, "publish", "single-post-hello-world", "2020-01-01T00:00:00Z", hybrid);
        PostId s1 = row(crowded, TEMPLATE, "publish", "single", "2025-01-01T00:00:00Z", hybrid);
        PostId s2 = row(crowded, TEMPLATE, "publish", "single", "2025-01-02T00:00:00Z", hybrid);
        PostId s3 = row(crowded, TEMPLATE, "publish", "single", "2025-01-03T00:00:00Z", hybrid);
        assertThat(ids(templates(crowded, THEME, SINGLE, 3))).containsExactly(s3, s2, s1);
        // two newer rows leave room for it
        SiteId room = TestData.site(dataSource);
        TermId roomTheme = themeTerm(room, "qwhybrid", "qwhybrid");
        PostId specific = row(room, TEMPLATE, "publish", "single-post-hello-world", "2020-01-01T00:00:00Z", roomTheme);
        PostId r1 = row(room, TEMPLATE, "publish", "single", "2025-01-01T00:00:00Z", roomTheme);
        PostId r2 = row(room, TEMPLATE, "publish", "single", "2025-01-02T00:00:00Z", roomTheme);
        assertThat(templates(room, THEME, SINGLE, 3))
                .extracting(ThemeTermPost::id, ThemeTermPost::slug)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(r2, "single"),
                        org.assertj.core.groups.Tuple.tuple(r1, "single"),
                        org.assertj.core.groups.Tuple.tuple(specific, "single-post-hello-world"));
        // newer rows whose slug or theme name only pads the asked one never take the limited rows
        SiteId padded = TestData.site(dataSource);
        TermId paddedTheme = themeTerm(padded, "qwhybrid", "qwhybrid");
        TermId spaced = themeTerm(padded, "qwhybrid ", "qwhybrid-2");
        PostId exact = row(padded, TEMPLATE, "publish", "single", "2020-01-01T00:00:00Z", paddedTheme);
        row(padded, TEMPLATE, "publish", "single ", "2025-01-01T00:00:00Z", paddedTheme);
        row(padded, TEMPLATE, "publish", "single", "2025-01-02T00:00:00Z", spaced);
        assertThat(ids(templates(padded, THEME, List.of("single"), 1))).containsExactly(exact);
    }

    @Test
    void exactOnBothDatabases() throws Exception {
        SiteId site = TestData.site(dataSource);
        TermId hybrid = themeTerm(site, "qwhybrid", "qwhybrid");
        row(site, TEMPLATE, "publish", "single", "2026-01-01T00:00:00Z", themeTerm(site, "QWHybrid", "qwhybrid-2"));
        row(
                site,
                TEMPLATE,
                "publish",
                "single",
                "2026-01-01T00:00:00Z",
                themeTerm(site, "qwhybrid\u00e9", "qwhybride"));
        row(
                site,
                TEMPLATE,
                "publish",
                "single",
                "2026-01-01T00:00:00Z",
                themeTerm(site, "qwh\u00fdbrid", "qwhybrid-4"));
        row(site, TEMPLATE, "publish", "single", "2026-01-01T00:00:00Z", themeTerm(site, "qwhybrid ", "qwhybrid-3"));
        row(site, TEMPLATE, "publish", "SINGLE", "2026-01-01T00:00:00Z", hybrid);
        row(site, TEMPLATE, "publish", "s\u00edngle", "2026-01-01T00:00:00Z", hybrid);
        row(site, TEMPLATE, "publish", "single ", "2026-01-01T00:00:00Z", hybrid);
        assertThat(templates(site, THEME, List.of("single"), 10)).isEmpty();
        assertThat(templates(site, THEME, SINGLE, 3)).isEmpty();
        // the listing has every slug of the exact name, and none of the other names
        assertThat(templates(site, THEME))
                .extracting(ThemeTermPost::slug)
                .containsExactly("SINGLE", "s\u00edngle", "single ");
        // each stored name still finds its own rows
        assertThat(templates(site, List.of("QWHybrid"), List.of("single"), 10)).hasSize(1);
        assertThat(templates(site, List.of("qwhybrid\u00e9"), List.of("single"), 10))
                .extracting(ThemeTermPost::theme)
                .containsExactly("qwhybrid\u00e9");
        assertThat(templates(site, List.of("qwhybrid "), List.of("single"), 10))
                .extracting(ThemeTermPost::theme)
                .containsExactly("qwhybrid ");
    }

    @Test
    void askedSlugsAreSanitised() throws Exception {
        SiteId site = TestData.site(dataSource);
        TermId hybrid = themeTerm(site, "qwhybrid", "qwhybrid");
        PostId single = row(site, TEMPLATE, "publish", "single", "2026-01-01T00:00:00Z", hybrid);
        PostId page = row(site, TEMPLATE, "publish", "page-%e6%97%a5%e6%9c%ac", "2026-01-01T00:00:00Z", hybrid);
        PostId header = row(site, "wp_template_part", "publish", "header", "2026-01-01T00:00:00Z", hybrid);
        assertThat(templates(site, THEME, List.of("SINGLE"), 1))
                .containsExactly(
                        new ThemeTermPost(single, "single", "qwhybrid", Instant.parse("2026-01-01T00:00:00Z")));
        assertThat(ids(templates(site, THEME, List.of(" single "), 1))).containsExactly(single);
        assertThat(templates(site, THEME, List.of("page-\u65e5\u672c"), 1))
                .extracting(ThemeTermPost::id, ThemeTermPost::slug)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(page, "page-%e6%97%a5%e6%9c%ac"));
        assertThat(ids(templates(site, THEME, List.of("SINGLE", "page-\u65e5\u672c"), 2)))
                .containsExactly(single, page);
        assertThat(ids(templates(site, THEME, List.of("single", "single"), 2))).containsExactly(single);
        assertThat(ids(onSite(
                        site,
                        Identities.anonymous(),
                        () -> themePosts.templates("wp_template_part", THEME, List.of("HEADER"), 1))))
                .containsExactly(header);
    }

    @Test
    void listsEveryRow() throws Exception {
        SiteId site = TestData.site(dataSource);
        TermId hybrid = themeTerm(site, "qwhybrid", "qwhybrid");
        PostId a = row(site, TEMPLATE, "publish", "my-a", "2020-01-01T00:00:00Z", hybrid);
        PostId b = row(site, TEMPLATE, "publish", "my-b", "2025-03-01T00:00:00Z", hybrid);
        PostId c = row(site, TEMPLATE, "publish", "my-c", "2025-02-01T00:00:00Z", hybrid);
        PostId d = row(site, TEMPLATE, "publish", "my-d", "2025-02-01T00:00:00Z", hybrid);
        row(site, TEMPLATE, "draft", "my-e", "2026-01-01T00:00:00Z", hybrid);
        row(site, TEMPLATE, "publish", "my-f", "2026-01-01T00:00:00Z", themeTerm(site, "qwclassicb", "qwclassicb"));
        row(site, "wp_template_part", "publish", "my-g", "2026-01-01T00:00:00Z", hybrid);
        assertThat(templates(site, THEME))
                .extracting(ThemeTermPost::id, ThemeTermPost::slug)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(b, "my-b"),
                        org.assertj.core.groups.Tuple.tuple(c, "my-c"),
                        org.assertj.core.groups.Tuple.tuple(d, "my-d"),
                        org.assertj.core.groups.Tuple.tuple(a, "my-a"));
    }

    @Test
    void twoThemeNames() throws Exception {
        // the stylesheet and the slug it declares itself compatible with: one list, newest first
        SiteId site = TestData.site(dataSource);
        TermId hybrid = themeTerm(site, "qwhybrid", "qwhybrid");
        TermId compatible = themeTerm(site, "qwcompatible", "qwcompatible");
        PostId own = row(site, TEMPLATE, "publish", "single", "2025-01-01T00:00:00Z", hybrid);
        PostId newer = row(site, TEMPLATE, "publish", "single", "2025-06-01T00:00:00Z", compatible);
        PostId page = row(site, TEMPLATE, "publish", "page", "2024-01-01T00:00:00Z", compatible);
        List<String> both = List.of("qwhybrid", "qwcompatible");
        assertThat(templates(site, both, List.of("single", "page"), 2))
                .extracting(ThemeTermPost::id, ThemeTermPost::theme)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(newer, "qwcompatible"),
                        org.assertj.core.groups.Tuple.tuple(own, "qwhybrid"));
        assertThat(ids(templates(site, both, List.of("single", "page"), 3))).containsExactly(newer, own, page);
        assertThat(ids(templates(site, both))).containsExactly(newer, own, page);
        // a row under both names comes once, as the first name's
        SiteId shared = TestData.site(dataSource);
        PostId twice = row(
                shared,
                TEMPLATE,
                "publish",
                "single",
                "2025-01-01T00:00:00Z",
                themeTerm(shared, "qwcompatible", "qwcompatible"),
                themeTerm(shared, "qwhybrid", "qwhybrid"));
        assertThat(templates(shared, both, List.of("single"), 5))
                .containsExactly(new ThemeTermPost(twice, "single", "qwhybrid", Instant.parse("2025-01-01T00:00:00Z")));
        assertThat(templates(shared, both.reversed()))
                .extracting(ThemeTermPost::theme)
                .containsExactly("qwcompatible");
    }

    @Test
    void eachSiteItsOwnRows() throws Exception {
        SiteId site = TestData.site(dataSource);
        SiteId other = TestData.site(dataSource);
        PostId own = row(
                site, TEMPLATE, "publish", "single", "2025-01-01T00:00:00Z", themeTerm(site, "qwhybrid", "qwhybrid"));
        PostId foreign = row(
                other, TEMPLATE, "publish", "single", "2026-01-01T00:00:00Z", themeTerm(other, "qwhybrid", "qwhybrid"));
        assertThat(ids(templates(site, THEME, SINGLE, 3))).containsExactly(own);
        assertThat(ids(templates(other, THEME, SINGLE, 3))).containsExactly(foreign);
        assertThat(ids(templates(site, THEME))).containsExactly(own);
        assertThat(ids(templates(other, THEME))).containsExactly(foreign);
        SiteId empty = TestData.site(dataSource);
        assertThat(templates(empty, THEME, SINGLE, 3)).isEmpty();
        assertThat(templates(empty, THEME)).isEmpty();
        // without a site bound, nothing
        assertThat(themePosts.templates(TEMPLATE, THEME, SINGLE, 3)).isEmpty();
        assertThat(themePosts.templates(TEMPLATE, THEME)).isEmpty();
    }

    @Test
    void hostileArguments() throws Exception {
        SiteId site = TestData.site(dataSource);
        TermId hybrid = themeTerm(site, "qwhybrid", "qwhybrid");
        PostId single = row(site, TEMPLATE, "publish", "single", "2025-01-01T00:00:00Z", hybrid);
        many(site, hybrid, 10_000);
        long started = System.nanoTime();
        List<String> withNull = Arrays.asList(null, "single");
        List<String> themesWithNull = Arrays.asList(null, "qwhybrid");
        assertThat(templates(site, List.of(), SINGLE, 3)).isEmpty();
        assertThat(templates(site, null, SINGLE, 3)).isEmpty();
        assertThat(templates(site, THEME, List.of(), 3)).isEmpty();
        assertThat(templates(site, THEME, null, 3)).isEmpty();
        assertThat(templates(site, THEME, SINGLE, 0)).isEmpty();
        assertThat(templates(site, THEME, SINGLE, -1)).isEmpty();
        assertThat(templates(site, THEME, SINGLE, Integer.MIN_VALUE)).isEmpty();
        assertThat(ids(templates(site, THEME, SINGLE, Integer.MAX_VALUE))).containsExactly(single);
        assertThat(ids(templates(site, THEME, withNull, 3))).containsExactly(single);
        assertThat(ids(templates(site, themesWithNull, SINGLE, 3))).containsExactly(single);
        assertThat(onSite(site, Identities.system(), () -> themePosts.templates(null, THEME, SINGLE, 3)))
                .isEmpty();
        assertThat(onSite(site, Identities.system(), () -> themePosts.templates(TEMPLATE + "\u0000", THEME, SINGLE, 3)))
                .isEmpty();
        assertThat(onSite(site, Identities.system(), () -> themePosts.templates(null, THEME)))
                .isEmpty();
        // odd names and slugs find nothing, and fail nothing
        for (String odd : new String[] {"", "\u0000", "qwhybrid\u0000", "qwhybrid".repeat(1_200), "../qwhybrid"}) {
            assertThat(templates(site, List.of(odd), SINGLE, 3)).as(odd).isEmpty();
            assertThat(templates(site, List.of(odd))).as(odd).isEmpty();
        }
        for (String odd : new String[] {"", "\u0000", "single".repeat(1_200), "\ud800"}) {
            assertThat(templates(site, THEME, List.of(odd), 3)).as(odd).isEmpty();
        }
        // a NUL in an asked slug is dropped by the query sanitizing, as in WordPress
        assertThat(ids(templates(site, THEME, List.of("single\u0000"), 3))).containsExactly(single);
        assertThat(ids(templates(site, THEME, List.of("\u0000single"), 3))).containsExactly(single);
        assertThat(templates(site, List.of("qwhybrid\u0000"))).isEmpty();
        // ten thousand asked slugs, the stored one last
        List<String> slugs = new ArrayList<>();
        for (int i = 0; i < 10_000; i++) {
            slugs.add("nope-" + i);
        }
        slugs.add("single");
        assertThat(ids(templates(site, THEME, slugs, slugs.size()))).containsExactly(single);
        // ten thousand theme names, the stored one last
        List<String> names = new ArrayList<>(Collections.nCopies(10_000, "qwother"));
        names.add("qwhybrid");
        assertThat(ids(templates(site, names, List.of("single"), 1))).containsExactly(single);
        // the listing of ten thousand rows and one
        List<ThemeTermPost> listed = templates(site, THEME);
        assertThat(listed).hasSize(10_001);
        assertThat(listed.get(0).id()).isEqualTo(single);
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(10));
    }

    private List<ThemeTermPost> templates(SiteId site, List<String> themes, List<String> slugs, int limit)
            throws Exception {
        return onSite(site, Identities.system(), () -> themePosts.templates(TEMPLATE, themes, slugs, limit));
    }

    private List<ThemeTermPost> templates(SiteId site, List<String> themes) throws Exception {
        return onSite(site, Identities.system(), () -> themePosts.templates(TEMPLATE, themes));
    }

    private static <T> T onSite(SiteId site, SecurityIdentity identity, Callable<T> work) throws Exception {
        return Identities.onSite(site, identity, work);
    }

    private static List<PostId> ids(List<ThemeTermPost> rows) {
        return rows.stream().map(ThemeTermPost::id).toList();
    }

    private TermId themeTerm(SiteId site, String name, String slug) {
        return TestData.term(dataSource, site, "wp_theme", name, slug, null);
    }

    /** A row of {@code type} and {@code status} whose stored slug is {@code slug}, dated {@code date}, in each term. */
    private PostId row(SiteId site, String type, String status, String slug, String date, TermId... themes) {
        PostId post = TestData.post(dataSource, site, type, status, slug, slug);
        Jdbc.update(
                dataSource,
                "update qw_post set published_at = " + instant() + " where id = ?",
                text(date),
                post.value());
        for (TermId theme : themes) {
            TestData.assign(dataSource, site, post, theme);
        }
        return post;
    }

    /** {@code count} older published templates {@code bulk-<n>} in {@code theme}, written 500 rows per statement. */
    private void many(SiteId site, TermId theme, int count) throws Exception {
        String marker = "bulk-" + UUID.randomUUID();
        String values = "(?, '" + TEMPLATE + "', 'publish', ?, ?, '', '', " + TestDb.now() + ", " + TestDb.now() + ", "
                + instant() + ", 'open', 'open', ?)";
        try (Connection connection = dataSource.getConnection()) {
            for (int from = 0; from < count; from += 500) {
                int rows = Math.min(500, count - from);
                try (PreparedStatement insert = connection.prepareStatement(
                        "insert into qw_post (site_id, type, status, slug, title, content, excerpt, created_at,"
                                + " modified_at, published_at, comment_status, ping_status, guid) values "
                                + String.join(", ", Collections.nCopies(rows, values)))) {
                    int p = 1;
                    for (int i = from; i < from + rows; i++) {
                        insert.setLong(p++, site.value());
                        insert.setString(p++, "bulk-" + i);
                        insert.setString(p++, marker);
                        insert.setString(p++, text("2020-01-01T00:00:00Z"));
                        insert.setString(p++, marker + "-" + i);
                    }
                    insert.executeUpdate();
                }
            }
            try (PreparedStatement assign = connection.prepareStatement(
                    "insert into qw_term_assignment (site_id, post_id, term_id) select site_id, id, ? from qw_post"
                            + " where site_id = ? and title = ?")) {
                assign.setLong(1, theme.value());
                assign.setLong(2, site.value());
                assign.setString(3, marker);
                assign.executeUpdate();
            }
            if (!connection.getAutoCommit()) {
                connection.commit();
            }
        }
    }

    /** A timestamp parameter written as the given UTC instant on either database. */
    private static String instant() {
        return TestDb.kind().equals("postgresql") ? "cast(? as timestamp with time zone)" : "cast(? as datetime(6))";
    }

    /** The parameter text of {@link #instant()}: ISO on PostgreSQL, {@code Y-m-d H:i:s} in UTC on MySQL. */
    private static String text(String iso) {
        return TestDb.kind().equals("postgresql") ? iso : iso.replace("T", " ").replace("Z", "");
    }
}
