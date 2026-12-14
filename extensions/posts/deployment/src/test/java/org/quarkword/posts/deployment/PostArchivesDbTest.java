package org.quarkword.posts.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.posts.deployment.Bounded.bounded;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.SortedSet;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.SiteId;
import org.quarkword.persistence.SiteScopedNativeSql;
import org.quarkword.posts.ArchiveGroup;
import org.quarkword.posts.ArchiveKind;
import org.quarkword.posts.PostArchives;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;

/**
 * The archive and calendar counts as WordPress 7.1.3 gives them ({@code wp_get_archives} with counts, {@code
 * get_calendar}'s linked days and neighbour months, the calendar block's published-posts check), on a site shaped
 * like the recorded WordPress one: eleven published posts at 10:00 on 3 December 2026 and on 8, 7 July, 6 June, 20, 5
 * May, 15, 3 March, 10 February, 20 and 5 January 2025, a private post in April 2025, a draft, a post scheduled for
 * January 2027 and four pages in January 2025; time zone UTC, weeks starting on Monday.
 */
@SiteScopedNativeSql
class PostArchivesDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = PostsApp.with(PostArchivesDbTest.class, TestClock.class, Bounded.class);

    private static final List<String> PUBLISHED = List.of(
            "2026-12-03",
            "2025-07-08",
            "2025-07-07",
            "2025-06-06",
            "2025-05-20",
            "2025-05-05",
            "2025-03-15",
            "2025-03-03",
            "2025-02-10",
            "2025-01-20",
            "2025-01-05");

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    Posts posts;

    @Inject
    PostArchives archives;

    @Inject
    TestClock clock;

    SiteId site;

    @BeforeEach
    void setUp() throws Exception {
        clock.set(Instant.parse("2026-12-08T09:00:00Z"));
        site = fixtureSite("UTC");
    }

    /** A site in {@code zone} with the recorded posts, dated in local time. */
    private SiteId fixtureSite(String zone) throws Exception {
        SiteId created = TestData.siteIn(dataSource, zone);
        TestData.siteOption(dataSource, created, "start_of_week", "1");
        for (String day : PUBLISHED) {
            post(created, "post", "publish", day + " 10:00:00");
        }
        post(created, "post", "private", "2025-04-10 10:00:00");
        post(created, "post", "draft", "2025-04-11 10:00:00");
        post(created, "post", "publish", "2027-01-10 10:00:00");
        for (int i = 1; i <= 4; i++) {
            post(created, "page", "publish", "2025-01-0" + i + " 10:00:00");
        }
        return created;
    }

    private PostSnapshot post(SiteId on, String type, String status, String localDate) throws Exception {
        return Identities.onSite(
                on,
                Identities.system(),
                () -> posts.create(PostChanges.builder()
                        .type(type)
                        .title("At " + localDate)
                        .content("x")
                        .status(status)
                        .date(LocalDateTime.parse(localDate.replace(' ', 'T')))
                        .build()));
    }

    private <T> T on(SiteId on, Callable<T> work) throws Exception {
        return Identities.onSite(on, Identities.anonymous(), work);
    }

    private List<ArchiveGroup> groups(ArchiveKind kind, OptionalInt limit, boolean ascending) throws Exception {
        return on(site, () -> archives.groups(kind, "post", limit, ascending));
    }

    private static ArchiveGroup month(int year, int month, long posts) {
        return new ArchiveGroup(year, month, 0, 0, posts);
    }

    private static ArchiveGroup year(int year, long posts) {
        return new ArchiveGroup(year, 0, 0, 0, posts);
    }

    private static ArchiveGroup day(int year, int month, int day) {
        return new ArchiveGroup(year, month, 0, day, 1);
    }

    private static ArchiveGroup week(int year, int week, int month, int day, long posts) {
        return new ArchiveGroup(year, month, week, day, posts);
    }

    @Test
    void monthlyGroupsCountPublishedPostsNewestFirst() throws Exception {
        assertThat(groups(ArchiveKind.MONTHLY, OptionalInt.empty(), false))
                .containsExactly(
                        month(2026, 12, 1),
                        month(2025, 7, 2),
                        month(2025, 6, 1),
                        month(2025, 5, 2),
                        month(2025, 3, 2),
                        month(2025, 2, 1),
                        month(2025, 1, 2));
        assertThat(groups(ArchiveKind.MONTHLY, OptionalInt.of(3), false))
                .containsExactly(month(2026, 12, 1), month(2025, 7, 2), month(2025, 6, 1));
        assertThat(groups(ArchiveKind.MONTHLY, OptionalInt.empty(), true))
                .containsExactly(
                        month(2025, 1, 2),
                        month(2025, 2, 1),
                        month(2025, 3, 2),
                        month(2025, 5, 2),
                        month(2025, 6, 1),
                        month(2025, 7, 2),
                        month(2026, 12, 1));
    }

    @Test
    void aLimitIsMadePositiveAndZeroListsNothing() throws Exception {
        assertThat(groups(ArchiveKind.MONTHLY, OptionalInt.of(-2), false))
                .containsExactly(month(2026, 12, 1), month(2025, 7, 2));
        assertThat(groups(ArchiveKind.MONTHLY, OptionalInt.of(0), false)).isEmpty();
        assertThat(groups(ArchiveKind.MONTHLY, OptionalInt.of(Integer.MIN_VALUE), false))
                .hasSize(7);
    }

    @Test
    void yearlyAndDailyGroups() throws Exception {
        assertThat(groups(ArchiveKind.YEARLY, OptionalInt.empty(), false))
                .containsExactly(year(2026, 1), year(2025, 10));
        assertThat(groups(ArchiveKind.YEARLY, OptionalInt.of(1), true)).containsExactly(year(2025, 10));
        assertThat(groups(ArchiveKind.DAILY, OptionalInt.empty(), false))
                .containsExactly(
                        day(2026, 12, 3),
                        day(2025, 7, 8),
                        day(2025, 7, 7),
                        day(2025, 6, 6),
                        day(2025, 5, 20),
                        day(2025, 5, 5),
                        day(2025, 3, 15),
                        day(2025, 3, 3),
                        day(2025, 2, 10),
                        day(2025, 1, 20),
                        day(2025, 1, 5));
    }

    @Test
    void weeksAreNumberedUnderTheStartOfTheWeek() throws Exception {
        assertThat(groups(ArchiveKind.WEEKLY, OptionalInt.empty(), false))
                .containsExactly(
                        week(2026, 49, 12, 3, 1),
                        week(2025, 28, 7, 7, 2),
                        week(2025, 23, 6, 6, 1),
                        week(2025, 21, 5, 20, 1),
                        week(2025, 19, 5, 5, 1),
                        week(2025, 11, 3, 15, 1),
                        week(2025, 10, 3, 3, 1),
                        week(2025, 7, 2, 10, 1),
                        week(2025, 4, 1, 20, 1),
                        week(2025, 1, 1, 5, 1));
        TestData.siteOption(dataSource, site, "start_of_week", "0");
        assertThat(groups(ArchiveKind.WEEKLY, OptionalInt.empty(), false))
                .extracting(ArchiveGroup::week)
                .containsExactly(48, 27, 22, 20, 18, 10, 9, 6, 3, 1);
    }

    @Test
    void groupsCountOnlyTheTypeAsked() throws Exception {
        assertThat(on(site, () -> archives.groups(ArchiveKind.MONTHLY, "page", OptionalInt.empty(), false)))
                .containsExactly(month(2025, 1, 4));
        assertThat(on(site, () -> archives.groups(ArchiveKind.MONTHLY, "book", OptionalInt.empty(), false)))
                .isEmpty();
    }

    @Test
    void theCalendarsDaysAndNeighbourMonths() throws Exception {
        calendar(site, YearMonth.of(2025, 7), List.of(7, 8), YearMonth.of(2025, 6), YearMonth.of(2026, 12));
        calendar(site, YearMonth.of(2025, 1), List.of(5, 20), null, YearMonth.of(2025, 2));
        // the private post of April counts for nothing
        calendar(site, YearMonth.of(2025, 4), List.of(), YearMonth.of(2025, 3), YearMonth.of(2025, 5));
        // the post scheduled for January 2027 is no next month
        calendar(site, YearMonth.of(2026, 12), List.of(3), YearMonth.of(2025, 7), null);
    }

    private void calendar(SiteId on, YearMonth month, List<Integer> days, YearMonth previous, YearMonth next)
            throws Exception {
        assertThat(on(on, () -> archives.daysWithPosts("post", month)))
                .as("days of %s", month)
                .containsExactlyElementsOf(days);
        assertThat(on(on, () -> archives.previousMonthWithPosts("post", month)))
                .as("before %s", month)
                .isEqualTo(Optional.ofNullable(previous));
        assertThat(on(on, () -> archives.nextMonthWithPosts("post", month)))
                .as("after %s", month)
                .isEqualTo(Optional.ofNullable(next));
    }

    @Test
    void theCalendarsDaysInMonthsThatChangeTheirOffset() throws Exception {
        // Paris moves its clocks on 30 March and 26 October 2025: the posts at the first and the last second of each
        // local month, and around each change, count for their local days, in one grouped statement a month
        SiteId paris = fixtureSite("Europe/Paris");
        for (String local : List.of(
                "2025-02-28 23:59:59",
                "2025-03-01 00:00:00",
                "2025-03-30 01:59:59",
                "2025-03-30 03:00:00",
                "2025-03-31 23:59:59",
                "2025-04-01 00:00:00",
                "2025-09-30 23:59:59",
                "2025-10-01 00:00:00",
                "2025-10-26 01:30:00",
                "2025-10-26 03:30:00",
                "2025-10-31 23:59:59",
                "2025-11-01 00:00:00")) {
            post(paris, "post", "publish", local);
        }
        calendar(paris, YearMonth.of(2025, 2), List.of(10, 28), YearMonth.of(2025, 1), YearMonth.of(2025, 3));
        calendar(paris, YearMonth.of(2025, 3), List.of(1, 3, 15, 30, 31), YearMonth.of(2025, 2), YearMonth.of(2025, 4));
        calendar(paris, YearMonth.of(2025, 9), List.of(30), YearMonth.of(2025, 7), YearMonth.of(2025, 10));
        calendar(paris, YearMonth.of(2025, 10), List.of(1, 26, 31), YearMonth.of(2025, 9), YearMonth.of(2025, 11));
        calendar(paris, YearMonth.of(2025, 11), List.of(1), YearMonth.of(2025, 10), YearMonth.of(2026, 12));
    }

    @Test
    void onlyAPublishedPostMakesTheCalendarShow() throws Exception {
        assertThat(on(site, () -> archives.hasPublishedPosts("post"))).isTrue();
        SiteId privateOnly = TestData.site(dataSource);
        post(privateOnly, "post", "private", "2025-01-05 10:00:00");
        post(privateOnly, "post", "draft", "2025-01-06 10:00:00");
        assertThat(on(privateOnly, () -> archives.hasPublishedPosts("post"))).isFalse();
        assertThat(on(privateOnly, () -> archives.groups(ArchiveKind.YEARLY, "post", OptionalInt.empty(), false)))
                .isEmpty();
    }

    @Test
    void postsAroundTheTurnOfTheYear() throws Exception {
        post(site, "post", "publish", "2024-12-31 23:59:59");
        post(site, "post", "publish", "2025-01-01 00:00:00");
        post(site, "post", "publish", "2024-12-29 12:00:00");
        List<ArchiveGroup> mondays = groups(ArchiveKind.WEEKLY, OptionalInt.empty(), false);
        assertThat(mondays.subList(mondays.size() - 3, mondays.size()))
                .containsExactly(week(2025, 1, 1, 1, 2), week(2024, 53, 12, 31, 1), week(2024, 52, 12, 29, 1));
        TestData.siteOption(dataSource, site, "start_of_week", "0");
        List<ArchiveGroup> sundays = groups(ArchiveKind.WEEKLY, OptionalInt.empty(), false);
        assertThat(sundays.subList(sundays.size() - 3, sundays.size()))
                .containsExactly(week(2025, 1, 1, 5, 1), week(2025, 0, 1, 1, 1), week(2024, 52, 12, 29, 2));
        // a week starting on Wednesday: 1 January 2025 counts in the last week of the year before, 5 January in week
        // 0; WordPress lists both as "January 1, 2025–January 7, 2025 (1)"
        TestData.siteOption(dataSource, site, "start_of_week", "3");
        List<ArchiveGroup> wednesdays = groups(ArchiveKind.WEEKLY, OptionalInt.empty(), false);
        assertThat(wednesdays.subList(wednesdays.size() - 3, wednesdays.size() - 1))
                .containsExactlyInAnyOrder(week(2025, 52, 1, 1, 1), week(2025, 0, 1, 5, 1));
        assertThat(wednesdays.getLast()).isEqualTo(week(2024, 51, 12, 29, 2));
        assertThat(groups(ArchiveKind.DAILY, OptionalInt.of(5), true))
                .containsExactly(
                        day(2024, 12, 29), day(2024, 12, 31), day(2025, 1, 1), day(2025, 1, 5), day(2025, 1, 20));
        assertThat(groups(ArchiveKind.MONTHLY, OptionalInt.of(3), true))
                .containsExactly(month(2024, 12, 2), month(2025, 1, 3), month(2025, 2, 1));
        calendar(site, YearMonth.of(2024, 12), List.of(29, 31), null, YearMonth.of(2025, 1));
    }

    @Test
    void postsAtTheEdgesOfTheStorableDates() throws Exception {
        post(site, "post", "publish", "1000-01-01 00:00:00");
        // scheduled, as in WordPress: it never counts
        post(site, "post", "publish", "9999-12-31 23:59:59");
        assertThat(groups(ArchiveKind.YEARLY, OptionalInt.empty(), false))
                .containsExactly(year(2026, 1), year(2025, 10), year(1000, 1));
        assertThat(groups(ArchiveKind.DAILY, OptionalInt.of(1), true)).containsExactly(day(1000, 1, 1));
        calendar(site, YearMonth.of(9999, 12), List.of(), YearMonth.of(2026, 12), null);
        calendar(site, YearMonth.of(1000, 1), List.of(1), null, YearMonth.of(2025, 1));
        // months no database can hold a post of answer without a query
        calendar(site, YearMonth.of(999_999_999, 12), List.of(), YearMonth.of(2026, 12), null);
        calendar(site, YearMonth.of(-999_999_999, 1), List.of(), null, YearMonth.of(1000, 1));
        calendar(site, YearMonth.of(999, 12), List.of(), null, YearMonth.of(1000, 1));
    }

    @Test
    void localDatesDecide() throws Exception {
        SiteId paris = fixtureSite("Europe/Paris");
        // 23:30 in Paris on 31 March is 21:30 UTC: still March
        post(paris, "post", "publish", "2025-03-31 23:30:00");
        assertThat(on(paris, () -> archives.groups(ArchiveKind.MONTHLY, "post", OptionalInt.of(4), true)))
                .containsExactly(month(2025, 1, 2), month(2025, 2, 1), month(2025, 3, 3), month(2025, 5, 2));
        calendar(paris, YearMonth.of(2025, 3), List.of(3, 15, 31), YearMonth.of(2025, 2), YearMonth.of(2025, 5));
    }

    @Test
    void aWeekCountedInTheYearsLastWeekStartsAtItsOldestPost() throws Exception {
        // weeks start on Wednesday: 1 and 2 January 2025 count in the week numbered as the year's last, with 31
        // December 2025; WordPress names and orders that group by its oldest post
        SiteId wednesdays = TestData.siteIn(dataSource, "UTC");
        TestData.siteOption(dataSource, wednesdays, "start_of_week", "3");
        for (String date : List.of("2025-12-31", "2025-11-15", "2025-01-01", "2025-01-02")) {
            post(wednesdays, "post", "publish", date + " 08:00:00");
        }
        assertThat(on(wednesdays, () -> archives.groups(ArchiveKind.WEEKLY, "post", OptionalInt.empty(), false)))
                .containsExactly(week(2025, 45, 11, 15, 1), week(2025, 52, 1, 1, 3));
        assertThat(on(wednesdays, () -> archives.groups(ArchiveKind.WEEKLY, "post", OptionalInt.empty(), true)))
                .containsExactly(week(2025, 52, 1, 1, 3), week(2025, 45, 11, 15, 1));
    }

    @Test
    void aDayOfTensOfThousandsOfPostsIsCountedByTheDatabase() throws Exception {
        PostSnapshot first = post(site, "post", "publish", "2025-07-15 00:00:00");
        int posts = spreadOverTheDay(first, 17);
        // a first call reads the statements' plans
        on(site, () -> archives.groups(ArchiveKind.MONTHLY, "post", OptionalInt.of(3), false));
        // one unit per group the database hands back: reading a row per post would pass the bound many times over
        for (ArchiveKind kind : ArchiveKind.values()) {
            List<ArchiveGroup> counted = bounded(
                    kind + " groups of " + posts + " posts",
                    20,
                    () -> call(() -> on(site, () -> archives.groups(kind, "post", OptionalInt.of(3), false))));
            assertThat(counted).as("%s", kind).hasSize(kind == ArchiveKind.YEARLY ? 2 : 3);
        }
        assertThat(groups(ArchiveKind.MONTHLY, OptionalInt.of(3), false))
                .containsExactly(month(2026, 12, 1), month(2025, 7, 2 + posts), month(2025, 6, 1));
        assertThat(groups(ArchiveKind.DAILY, OptionalInt.of(3), false))
                .containsExactly(day(2026, 12, 3), new ArchiveGroup(2025, 7, 0, 15, posts), day(2025, 7, 8));
        SortedSet<Integer> days = bounded(
                "calendar days of " + posts + " posts",
                40,
                () -> call(() -> on(site, () -> archives.daysWithPosts("post", YearMonth.of(2025, 7)))));
        assertThat(days).containsExactly(7, 8, 15);
    }

    /**
     * Doubles {@code post} {@code rounds} times, then spreads the copies over its day, one second apart by id (at
     * most 80,000 seconds after its midnight); returns how many posts there are.
     */
    private int spreadOverTheDay(PostSnapshot post, int rounds) throws SQLException {
        String copy =
                "insert into qw_post (site_id, type, status, slug, title, content, excerpt, author_id, menu_order,"
                        + " published_at, created_at, modified_at, comment_status, ping_status, password, sticky, guid, meta)"
                        + " select site_id, type, status, concat('bulk-', id, '-', ?), title, content, excerpt, author_id,"
                        + " menu_order, published_at, created_at, modified_at, comment_status, ping_status, password, sticky,"
                        + " concat('bulk-', id, '-', ?), meta from qw_post where site_id = ? and title = ?";
        String spread = TestDb.kind().equals("postgresql")
                ? "update qw_post set published_at = published_at + (mod(id, 80000) * interval '1 second')"
                        + " where site_id = ? and title = ?"
                : "update qw_post set published_at = date_add(published_at, interval mod(id, 80000) second)"
                        + " where site_id = ? and title = ?";
        try (Connection connection = dataSource.getConnection()) {
            for (int round = 1; round <= rounds; round++) {
                try (PreparedStatement statement = connection.prepareStatement(copy)) {
                    statement.setString(1, "r" + round);
                    statement.setString(2, "r" + round);
                    statement.setLong(3, site.value());
                    statement.setString(4, post.title());
                    statement.executeUpdate();
                }
            }
            try (PreparedStatement statement = connection.prepareStatement(spread)) {
                statement.setLong(1, site.value());
                statement.setString(2, post.title());
                statement.executeUpdate();
            }
        }
        return 1 << rounds;
    }

    private static <T> T call(Callable<T> work) {
        try {
            return work.call();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
