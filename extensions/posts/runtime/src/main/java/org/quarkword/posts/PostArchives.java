package org.quarkword.posts;

import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.SortedSet;

/**
 * The post counts behind WordPress's archive and calendar lists ({@code wp_get_archives}, {@code get_calendar}):
 * published posts of one type, grouped by their local post date (the GMT date in the site's zone). Only status
 * {@code publish} counts, whoever asks: private, future and draft posts never do, password-protected ones do.
 */
public interface PostArchives {

    /**
     * {@code wp_get_archives}' groups of {@code kind}: newest first, or oldest first when {@code ascending}, ordered by
     * each group's oldest post; at most {@code limit} groups when it is present and positive. Weeks are numbered under the
     * site's {@code start_of_week} option.
     */
    List<ArchiveGroup> groups(ArchiveKind kind, String postType, OptionalInt limit, boolean ascending);

    /** {@code get_calendar}'s days of {@code month} that have a published post of {@code postType}. */
    SortedSet<Integer> daysWithPosts(String postType, YearMonth month);

    /** The latest month before {@code month} with a published post of {@code postType}. */
    Optional<YearMonth> previousMonthWithPosts(String postType, YearMonth month);

    /** The earliest month after {@code month} with a published post of {@code postType}. */
    Optional<YearMonth> nextMonthWithPosts(String postType, YearMonth month);

    /** Whether any post of {@code postType} is published (the calendar block's guard). */
    boolean hasPublishedPosts(String postType);
}
