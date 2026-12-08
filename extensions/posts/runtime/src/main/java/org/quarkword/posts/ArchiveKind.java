package org.quarkword.posts;

/** How {@link PostArchives#groups} groups posts: WordPress's {@code wp_get_archives} types that count posts. */
public enum ArchiveKind {
    /** One group per year of the local post date. */
    YEARLY,
    /** One group per month. */
    MONTHLY,
    /** One group per week, numbered as WordPress numbers weeks under the site's {@code start_of_week}. */
    WEEKLY,
    /** One group per day. */
    DAILY
}
