package org.quarkword.posts.runtime;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.TypedQuery;
import jakarta.transaction.Transactional;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.zone.ZoneOffsetTransition;
import java.time.zone.ZoneRules;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.SortedSet;
import java.util.TreeSet;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteId;
import org.quarkword.persistence.SiteScopedNativeSql;
import org.quarkword.persistence.runtime.Dialects;
import org.quarkword.persistence.runtime.TenantIds;
import org.quarkword.posts.ArchiveGroup;
import org.quarkword.posts.ArchiveKind;
import org.quarkword.posts.PostArchives;

/**
 * The archive and calendar counts over the site's published posts. Local dates are the GMT dates in the site's zone,
 * computed here rather than in the database, so both databases agree whatever time zone tables they hold. The groups
 * read one row per distinct post date; the calendar's days are one grouped statement over the month (a row per day
 * with a post), and the neighbour months one statement each, so a month holding many posts costs no more than one
 * holding a few.
 */
@ApplicationScoped
@SiteScopedNativeSql
public class JpaPostArchives implements PostArchives {

    /** The only status the archives count. */
    static final String PUBLISH = "publish";

    /** The years a local post date can fall in: the storable years, widened by a day of zone offset either way. */
    private static final int FIRST_YEAR = 999;

    private static final int LAST_YEAR = 10_000;

    /** The most zone offsets one statement's {@code case} holds. */
    static final int MAX_PIECES = 100;

    private static final DateTimeFormatter LITERAL = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss.SSSSSS");

    private static final String PUBLISHED =
            "p.siteId = :site and p.type = :type and p.status = :status and p.publishedAt is not null";

    @Inject
    PostRepository posts;

    @Inject
    SiteContext site;

    @Override
    @Transactional
    public List<ArchiveGroup> groups(ArchiveKind kind, String postType, OptionalInt limit, boolean ascending) {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(postType, "postType");
        Objects.requireNonNull(limit, "limit");
        // wp_get_archives makes the limit positive (absint); a limit of 0 reaches the database as a broken statement
        // and lists nothing
        long most = limit.isPresent() ? Math.abs((long) limit.getAsInt()) : Long.MAX_VALUE;
        if (most == 0) {
            return List.of();
        }
        long startOfWeek = PhpInts.of(site.options().get("start_of_week").orElse(null));
        Map<GroupKey, Tally> groups = new HashMap<>();
        for (Object[] row : localCounts(kind, postType)) {
            int year = ((Number) row[0]).intValue();
            int month = row.length > 2 ? ((Number) row[1]).intValue() : 1;
            int day = row.length > 3 ? ((Number) row[2]).intValue() : 1;
            LocalDate date = LocalDate.of(year, month, day);
            groups.computeIfAbsent(GroupKey.of(kind, date, startOfWeek), ignored -> new Tally())
                    .add(date, ((Number) row[row.length - 1]).longValue());
        }
        // a group is ordered by its oldest post's date, as WordPress's databases scan the posts in date order
        Comparator<Map.Entry<GroupKey, Tally>> byOldest = Comparator.comparing(entry -> entry.getValue().oldest);
        List<Map.Entry<GroupKey, Tally>> ordered = new ArrayList<>(groups.entrySet());
        ordered.sort(ascending ? byOldest : byOldest.reversed());
        List<ArchiveGroup> answer = new ArrayList<>();
        for (Map.Entry<GroupKey, Tally> entry : ordered) {
            if (answer.size() >= most) {
                break;
            }
            answer.add(entry.getKey().group(kind, entry.getValue()));
        }
        return List.copyOf(answer);
    }

    /**
     * The published posts counted by local year, month or day (days for daily and weekly groups), grouped by the
     * database: rows {@code [year, count]}, {@code [year, month, count]} or {@code [year, month, day, count]}. The
     * local date is the stored UTC date moved by the zone's offset, which is constant between two of the zone's
     * transitions; the transitions between the first and the last post are written into the statement as a {@code
     * case}, at most {@value #MAX_PIECES} per statement (a longer history takes one statement per run of them). All
     * literals are computed here; the site and the type are parameters.
     */
    private List<Object[]> localCounts(ArchiveKind kind, String postType) {
        Optional<Instant> first = bound(false, postType, PostDates.STORABLE_FROM, PostDates.STORABLE_UNTIL);
        Optional<Instant> last = bound(true, postType, PostDates.STORABLE_FROM, PostDates.STORABLE_UNTIL);
        if (first.isEmpty() || last.isEmpty()) {
            return List.of();
        }
        List<Piece> pieces = pieces(site.zone(), first.get(), last.get());
        boolean postgresql = Dialects.postgresql(posts.getSession());
        int units = kind == ArchiveKind.YEARLY ? 1 : kind == ArchiveKind.MONTHLY ? 2 : 3;
        List<Object[]> rows = new ArrayList<>();
        for (int from = 0; from < pieces.size(); from += MAX_PIECES) {
            List<Piece> run = pieces.subList(from, Math.min(from + MAX_PIECES, pieces.size()));
            Instant runFrom = from == 0 ? first.get() : run.getFirst().from();
            Optional<Instant> runUntil = from + MAX_PIECES < pieces.size()
                    ? Optional.of(pieces.get(from + MAX_PIECES).from())
                    : Optional.empty();
            rows.addAll(countRun(run, runFrom, runUntil, units, postType, postgresql));
        }
        return rows;
    }

    @SuppressWarnings("unchecked")
    private List<Object[]> countRun(
            List<Piece> run, Instant from, Optional<Instant> until, int units, String postType, boolean postgresql) {
        StringBuilder local = new StringBuilder("case");
        for (int i = 0; i < run.size(); i++) {
            String moved = postgresql
                    ? "(p.published_at at time zone 'UTC') + interval '"
                            + run.get(i).offsetSeconds() + " seconds'"
                    : "date_add(p.published_at, interval " + run.get(i).offsetSeconds() + " second)";
            if (i + 1 < run.size()) {
                local.append(" when p.published_at < ")
                        .append(literal(run.get(i + 1).from(), postgresql))
                        .append(" then ")
                        .append(moved);
            } else if (run.size() == 1) {
                // one offset throughout: no case to write
                local.setLength(0);
                local.append(moved);
            } else {
                local.append(" else ").append(moved).append(" end");
            }
        }
        List<String> fields = List.of("year", "month", "day").subList(0, units);
        String selected = String.join(
                ", ",
                fields.stream().map(unit -> "extract(" + unit + " from l)").toList());
        String sql = "select " + selected + ", count(*) from (select " + local + " as l from qw_post p"
                + " where p.site_id = ?1 and p.type = ?2 and p.status = 'publish' and p.published_at is not null"
                + " and p.published_at >= " + literal(from, postgresql)
                + until.map(end -> " and p.published_at < " + literal(end, postgresql))
                        .orElse("")
                + ") t group by " + selected;
        return posts.getEntityManager()
                .createNativeQuery(sql, Object[].class)
                .setParameter(1, site.siteId().value())
                .setParameter(2, postType)
                .getResultList();
    }

    /** A UTC timestamp literal; every one is computed here, never taken from input. */
    private static String literal(Instant instant, boolean postgresql) {
        String text = LITERAL.format(LocalDateTime.ofInstant(instant, ZoneOffset.UTC));
        return postgresql ? "timestamptz '" + text + "+00'" : "'" + text + "'";
    }

    /** A run of instants from {@code from} with one offset from UTC. */
    private record Piece(Instant from, int offsetSeconds) {}

    /** The zone's offsets from {@code first} to {@code last}: one piece per transition between them. */
    private static List<Piece> pieces(ZoneId zone, Instant first, Instant last) {
        ZoneRules rules = zone.getRules();
        List<Piece> pieces = new ArrayList<>();
        pieces.add(new Piece(first, rules.getOffset(first).getTotalSeconds()));
        ZoneOffsetTransition next = rules.nextTransition(first);
        while (next != null && !next.getInstant().isAfter(last)) {
            pieces.add(new Piece(next.getInstant(), next.getOffsetAfter().getTotalSeconds()));
            next = rules.nextTransition(next.getInstant());
        }
        return pieces;
    }

    @Override
    @Transactional
    public SortedSet<Integer> daysWithPosts(String postType, YearMonth month) {
        Objects.requireNonNull(postType, "postType");
        Objects.requireNonNull(month, "month");
        SortedSet<Integer> days = new TreeSet<>();
        if (month.getYear() < FIRST_YEAR || month.getYear() > LAST_YEAR) {
            return days;
        }
        ZoneId zone = site.zone();
        Instant from = startOf(month.atDay(1), zone);
        Instant until = startOf(month.plusMonths(1).atDay(1), zone);
        if (!from.isBefore(until)) {
            return days;
        }
        // one statement: the local days of the month's posts, grouped by the database, the zone's transitions within
        // the month written into it as for the archives
        List<Piece> pieces = pieces(zone, from, until);
        boolean postgresql = Dialects.postgresql(posts.getSession());
        for (int start = 0; start < pieces.size(); start += MAX_PIECES) {
            List<Piece> run = pieces.subList(start, Math.min(start + MAX_PIECES, pieces.size()));
            Instant runFrom = start == 0 ? from : run.getFirst().from();
            Optional<Instant> runUntil = start + MAX_PIECES < pieces.size()
                    ? Optional.of(pieces.get(start + MAX_PIECES).from())
                    // an end at the last storable date is left open, as MySQL refuses the year 10000
                    : Optional.of(until).filter(end -> end.isBefore(PostDates.STORABLE_UNTIL));
            for (Object[] row : countRun(run, runFrom, runUntil, 3, postType, postgresql)) {
                LocalDate local = LocalDate.of(
                        ((Number) row[0]).intValue(), ((Number) row[1]).intValue(), ((Number) row[2]).intValue());
                if (YearMonth.from(local).equals(month)) {
                    days.add(local.getDayOfMonth());
                }
            }
        }
        return days;
    }

    @Override
    @Transactional
    public Optional<YearMonth> previousMonthWithPosts(String postType, YearMonth month) {
        Objects.requireNonNull(postType, "postType");
        Objects.requireNonNull(month, "month");
        if (month.getYear() < FIRST_YEAR) {
            return Optional.empty();
        }
        Instant before = month.getYear() > LAST_YEAR ? PostDates.STORABLE_UNTIL : startOf(month.atDay(1), site.zone());
        return bound(true, postType, PostDates.STORABLE_FROM, before)
                .map(date -> YearMonth.from(PostDates.toLocal(date, site.zone())));
    }

    @Override
    @Transactional
    public Optional<YearMonth> nextMonthWithPosts(String postType, YearMonth month) {
        Objects.requireNonNull(postType, "postType");
        Objects.requireNonNull(month, "month");
        if (month.getYear() > LAST_YEAR) {
            return Optional.empty();
        }
        Instant from = month.getYear() < FIRST_YEAR
                ? PostDates.STORABLE_FROM
                : startOf(month.plusMonths(1).atDay(1), site.zone());
        return bound(false, postType, from, PostDates.STORABLE_UNTIL)
                .map(date -> YearMonth.from(PostDates.toLocal(date, site.zone())));
    }

    @Override
    @Transactional
    public boolean hasPublishedPosts(String postType) {
        Objects.requireNonNull(postType, "postType");
        return !posts.getEntityManager()
                .createQuery("select p.id from PostEntity p where " + PUBLISHED, Long.class)
                .setParameter("site", TenantIds.param(site.siteId()))
                .setParameter("type", postType)
                .setParameter("status", PUBLISH)
                .setMaxResults(1)
                .getResultList()
                .isEmpty();
    }

    /**
     * The first published date, or the {@code last}, from {@code from} (kept) until {@code until} (left out), read as
     * the post rows read it. An end at or past the last storable date is left open: MySQL refuses the year 10000 as a
     * parameter.
     */
    private Optional<Instant> bound(boolean last, String postType, Instant from, Instant until) {
        if (!from.isBefore(until)) {
            return Optional.empty();
        }
        boolean open = !until.isBefore(PostDates.STORABLE_UNTIL);
        SiteId siteId = site.siteId();
        TypedQuery<Instant> query = posts.getEntityManager()
                .createQuery(
                        "select p.publishedAt from PostEntity p where " + PUBLISHED + " and p.publishedAt >= :from"
                                + (open ? "" : " and p.publishedAt < :until") + " order by p.publishedAt"
                                + (last ? " desc" : ""),
                        Instant.class)
                .setParameter("site", TenantIds.param(siteId))
                .setParameter("type", postType)
                .setParameter("status", PUBLISH)
                .setParameter("from", from);
        if (!open) {
            query.setParameter("until", until);
        }
        return query.setMaxResults(1).getResultList().stream().findFirst();
    }

    /** The first instant of the local {@code day}, kept within the storable dates. */
    private static Instant startOf(LocalDate day, ZoneId zone) {
        Instant start = PostDates.toInstant(day.atStartOfDay(), zone);
        if (start.isBefore(PostDates.STORABLE_FROM)) {
            return PostDates.STORABLE_FROM;
        }
        return start.isAfter(PostDates.STORABLE_UNTIL) ? PostDates.STORABLE_UNTIL : start;
    }

    /** What a group counts: its posts and the oldest local date among them. */
    private static final class Tally {
        long posts;
        LocalDate oldest;

        void add(LocalDate date, long count) {
            posts += count;
            if (oldest == null || date.isBefore(oldest)) {
                oldest = date;
            }
        }
    }

    /** The fields that tell one group from another: the year, and the month, week or day the kind adds. */
    private record GroupKey(int year, int month, int week, int day) {

        static GroupKey of(ArchiveKind kind, LocalDate date, long startOfWeek) {
            return switch (kind) {
                case YEARLY -> new GroupKey(date.getYear(), 0, 0, 0);
                case MONTHLY -> new GroupKey(date.getYear(), date.getMonthValue(), 0, 0);
                case WEEKLY -> new GroupKey(date.getYear(), 0, Weeks.number(date, startOfWeek), 0);
                case DAILY -> new GroupKey(date.getYear(), date.getMonthValue(), 0, date.getDayOfMonth());
            };
        }

        ArchiveGroup group(ArchiveKind kind, Tally tally) {
            if (kind == ArchiveKind.WEEKLY) {
                return new ArchiveGroup(
                        year, tally.oldest.getMonthValue(), week, tally.oldest.getDayOfMonth(), tally.posts);
            }
            return new ArchiveGroup(year, month, week, day, tally.posts);
        }
    }
}
