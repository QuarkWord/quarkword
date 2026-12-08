package org.quarkword.posts;

/**
 * One group of {@link PostArchives#groups}: the published posts of one year, month, week or day of the local post
 * date, and how many there are. A yearly group has {@code month}, {@code week} and {@code day} 0, a monthly one
 * {@code week} and {@code day} 0, a daily one {@code week} 0. A weekly group has the year of its posts' dates and the
 * week number WordPress gives them (MySQL's {@code WEEK} under the site's {@code start_of_week}, from 0 to 53), and
 * {@code month} and {@code day} name the oldest of its posts' dates, as WordPress reads it, from which WordPress's week
 * start and end ({@code get_weekstartend}) follow.
 */
public record ArchiveGroup(int year, int month, int week, int day, long posts) {}
