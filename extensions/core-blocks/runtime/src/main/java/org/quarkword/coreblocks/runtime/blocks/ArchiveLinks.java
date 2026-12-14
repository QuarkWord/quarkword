package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.core.PostId;
import org.quarkword.lib.phpdate.DateLocale;
import org.quarkword.lib.phpdate.SiteZone;
import org.quarkword.lib.phpdate.WpDates;
import org.quarkword.lib.wpformatting.Texturize;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.ArchiveGroup;
import org.quarkword.posts.ArchiveKind;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.OrderKey;
import org.quarkword.posts.PostArchives;
import org.quarkword.posts.PostQuery;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;

/**
 * WordPress's {@code wp_get_archives} lines for the archives block, each written as {@code get_archives_link} writes
 * it, over the site's published posts of type {@code post} (never a private, draft or scheduled one, whoever views;
 * password-protected ones count):
 *
 * <ul>
 *   <li>{@code monthly} (also for an empty type): one line per month, newest first, the month's English name and the
 *       year, linked to the month archive;
 *   <li>{@code yearly}: the year, linked to the year archive;
 *   <li>{@code daily}: the day as the {@code date_format} option writes it, linked to the day archive;
 *   <li>{@code weekly}: the week's first and last day as {@code date_format} writes them, joined by
 *       {@code &#8211;}, linked to {@code <home>/?m=<year>&w=<week>}; the week runs from the {@code start_of_week}
 *       day on or before its oldest post's date; a group whose week number is that of the line just written is left
 *       out;
 *   <li>{@code postbypost} (newest first, then the highest id) and {@code alpha} (by title, then the lowest id): every
 *       post, its title through the {@code the_title} filters with its tags stripped, or its id when the stored title
 *       is empty as PHP reads it ({@code ""} or {@code "0"}), linked to its permalink;
 *   <li>any other type: no line.
 * </ul>
 *
 * A line's text is texturized and its address escaped; with {@code counts}, a group's line ends with
 * {@code &nbsp;(<posts>)}. A line is the current one ({@code aria-current="page"}, or {@code selected='selected'} for
 * an option) when the main query is an archive whose {@code year} (and {@code monthnum}, {@code day} or {@code w} as
 * the type groups) query variables name the group, or, for a post, when the post is the global post.
 */
final class ArchiveLinks {

    /** How the lines are written: list items, or the options of a select. */
    enum Format {
        HTML,
        OPTION
    }

    /** What the lines read: the site's archives, posts and links, its zone, date format and week start. */
    record Reads(
            PostArchives archives,
            Posts posts,
            LinkBuilder links,
            RenderChains chains,
            SiteZone zone,
            String dateFormat,
            Optional<JsonNode> startOfWeek) {}

    /** The seconds of a day and of a week less one, as WordPress counts them. */
    static final long DAY = 86_400;

    static final long WEEK_LESS_ONE = 7 * DAY - 1;

    private static final Texturize TEXTURIZE = Texturize.wordPress();

    private static final Kses KSES = Kses.wordPress();

    private ArchiveLinks() {}

    /**
     * The lines of {@code type} ({@code ""} for none), each ending with a line feed; {@code ""} when there is none.
     * {@code main} is the request's main query and {@code current} the global post's id, when there are.
     */
    static String lines(
            String type,
            boolean counts,
            Format format,
            Reads reads,
            Optional<MainQuery> main,
            Optional<PostId> current) {
        String kind = type.isEmpty() ? "monthly" : type;
        boolean archive = main.map(query -> query.is("is_archive")).orElse(false);
        StringBuilder out = new StringBuilder();
        switch (kind) {
            case "monthly" -> {
                for (ArchiveGroup group : groups(reads, ArchiveKind.MONTHLY)) {
                    String text = DateLocale.enUs().month(group.month()) + " " + group.year();
                    String url = reads.links().date(group.year(), OptionalInt.of(group.month()), OptionalInt.empty());
                    boolean selected =
                            archive && named(main, "year", group.year()) && named(main, "monthnum", group.month());
                    out.append(link(url, text, format, after(counts, group), selected));
                }
            }
            case "yearly" -> {
                for (ArchiveGroup group : groups(reads, ArchiveKind.YEARLY)) {
                    String url = reads.links().date(group.year(), OptionalInt.empty(), OptionalInt.empty());
                    boolean selected = archive && named(main, "year", group.year());
                    out.append(link(url, Integer.toString(group.year()), format, after(counts, group), selected));
                }
            }
            case "daily" -> {
                for (ArchiveGroup group : groups(reads, ArchiveKind.DAILY)) {
                    String date =
                            group.year() + "-" + twoDigits(group.month()) + "-" + twoDigits(group.day()) + " 00:00:00";
                    String text = WpDates.mysql2date(reads.dateFormat(), date, true, reads.zone(), DateLocale.enUs())
                            .orElse("");
                    String url = reads.links()
                            .date(group.year(), OptionalInt.of(group.month()), OptionalInt.of(group.day()));
                    boolean selected = archive
                            && named(main, "year", group.year())
                            && named(main, "monthnum", group.month())
                            && named(main, "day", group.day());
                    out.append(link(url, text, format, after(counts, group), selected));
                }
            }
            case "weekly" -> {
                int last = -1;
                for (ArchiveGroup group : groups(reads, ArchiveKind.WEEKLY)) {
                    if (group.week() == last) {
                        // WordPress leaves out a group whose week number is that of the line it just wrote
                        continue;
                    }
                    last = group.week();
                    long[] week = week(group.year(), group.month(), group.day(), reads.startOfWeek());
                    String start = dateText(reads, week[0]);
                    String end = dateText(reads, week[1]);
                    if (start.isEmpty() || end.isEmpty()) {
                        // a date PHP cannot read back stops WordPress's page: the week counts as starting on Sunday
                        week = sundayWeek(group.year(), group.month(), group.day());
                        start = dateText(reads, week[0]);
                        end = dateText(reads, week[1]);
                    }
                    String text = start + "&#8211;" + end;
                    String url = reads.links().home() + "/?m=" + group.year() + "&w=" + group.week();
                    boolean selected = archive && named(main, "year", group.year()) && named(main, "w", group.week());
                    out.append(link(url, text, format, after(counts, group), selected));
                }
            }
            case "postbypost", "alpha" -> {
                for (PostSnapshot post : posts(reads, kind.equals("alpha"))) {
                    String title = post.title();
                    String text = title.isEmpty() || title.equals("0")
                            ? Long.toString(post.id().value())
                            : Kses.stripTags(reads.chains().filterTitle(title, post));
                    boolean selected = current.filter(post.id()::equals).isPresent();
                    out.append(link(reads.links().post(post), text, format, "", selected));
                }
            }
            default -> {
                // WordPress lists nothing for a type it does not know
            }
        }
        return out.toString();
    }

    /** {@code get_archives_link}: one line, its text texturized and its address escaped. */
    static String link(String url, String text, Format format, String after, boolean selected) {
        String shown = TEXTURIZE.apply(text);
        String escaped = KSES.escUrl(url);
        if (format == Format.OPTION) {
            return "\t<option value='" + escaped + "'" + (selected ? " selected='selected'" : "") + "> " + shown + " "
                    + after + "</option>\n";
        }
        return "\t<li><a href='" + escaped + "'" + (selected ? " aria-current=\"page\"" : "") + ">" + shown + "</a>"
                + after + "</li>\n";
    }

    /**
     * WordPress's {@code get_weekstartend} for the local day {@code year-month-day} under the {@code start_of_week}
     * option: the Unix times of the week's first second and of its last, the week starting on the option's day on or
     * before that day. The option is read as PHP reads it: a numeric text as its number (a fraction moves the week by
     * part of a day, a value above 6 into the days after), anything else by PHP's {@code (int)}. Where the first or
     * last second does not fit in PHP's integer, which stops WordPress's page, the week starts on Sunday, as an absent
     * option has it (as it does where PHP cannot read a date of the week back; see {@link #lines}).
     */
    static long[] week(int year, int month, int day, Optional<JsonNode> startOfWeek) {
        long epochDay = LocalDate.of(year, month, day).toEpochDay();
        long midnight = epochDay * DAY;
        // the epoch's first day was a Thursday; 0 is Sunday, as PHP's date('w') counts
        int weekday = (int) Math.floorMod(epochDay + 4, 7);
        String option = startOfWeek.map(PhpValues::phpString).orElse("");
        if (org.quarkword.core.runtime.PhpValues.isNumeric(option) && !integral(option)) {
            double start = startOfWeek(midnight, weekday, PhpValues.toDouble(option));
            double end = start + WEEK_LESS_ONE;
            if (fits(start) && fits(end)) {
                return new long[] {(long) start, (long) end};
            }
        } else {
            long first = PhpValues.toLong(TextNode.valueOf(option));
            try {
                long shifted = weekday < first ? weekday + 7L : weekday;
                long start = Math.subtractExact(midnight, Math.multiplyExact(DAY, Math.subtractExact(shifted, first)));
                return new long[] {start, Math.addExact(start, WEEK_LESS_ONE)};
            } catch (ArithmeticException beyond) {
                // WordPress's page stops here: the week counts as starting on Sunday
            }
        }
        return sundayWeek(year, month, day);
    }

    /** The week from the Sunday on or before the local day {@code year-month-day}, as an absent option has it. */
    static long[] sundayWeek(int year, int month, int day) {
        long epochDay = LocalDate.of(year, month, day).toEpochDay();
        long start = (epochDay - Math.floorMod(epochDay + 4, 7)) * DAY;
        return new long[] {start, start + WEEK_LESS_ONE};
    }

    /** {@code date_i18n(date_format, time)}; empty where PHP cannot read the date back. */
    private static String dateText(Reads reads, long time) {
        return WpDates.dateI18n(reads.dateFormat(), time, false, reads.zone(), DateLocale.enUs());
    }

    /** The week's first second for a start day that is not a whole number, as PHP computes it in floats. */
    private static double startOfWeek(long midnight, int weekday, double first) {
        double shifted = weekday < first ? weekday + 7 : weekday;
        return midnight - DAY * (shifted - first);
    }

    /** Whether a float is within PHP's integers, so WordPress can format it. */
    private static boolean fits(double value) {
        return value >= -9.223372036854775808E18 && value < 9.223372036854775808E18;
    }

    /**
     * Whether a numeric text is one PHP reads as an integer: digits after optional white space and a sign, with no
     * point or exponent, within PHP's integers.
     */
    private static boolean integral(String numeric) {
        if (numeric.indexOf('.') >= 0 || numeric.indexOf('e') >= 0 || numeric.indexOf('E') >= 0) {
            return false;
        }
        String trimmed = numeric.strip();
        boolean negative = trimmed.startsWith("-");
        int first = trimmed.startsWith("-") || trimmed.startsWith("+") ? 1 : 0;
        while (first < trimmed.length() - 1 && trimmed.charAt(first) == '0') {
            first++;
        }
        String digits = trimmed.substring(first);
        String limit = negative ? "9223372036854775808" : "9223372036854775807";
        return digits.length() < limit.length() || (digits.length() == limit.length() && digits.compareTo(limit) <= 0);
    }

    /** {@code &nbsp;(<posts>)} after a group's link when counts are shown. */
    private static String after(boolean counts, ArchiveGroup group) {
        return counts ? "&nbsp;(" + group.posts() + ")" : "";
    }

    /** Whether the main query's variable {@code name} is the text of {@code value}. */
    private static boolean named(Optional<MainQuery> main, String name, int value) {
        return main.flatMap(query -> query.queryVar(name))
                .filter(Integer.toString(value)::equals)
                .isPresent();
    }

    private static List<ArchiveGroup> groups(Reads reads, ArchiveKind kind) {
        return reads.archives().groups(kind, "post", OptionalInt.empty(), false);
    }

    /**
     * Every published post, newest first or by title, read without its body; marked for the link builder, so a pretty
     * structure's categories or authors are read once for the list.
     */
    private static List<PostSnapshot> posts(Reads reads, boolean alpha) {
        PostQuery.Builder query =
                PostQuery.builder().types("post").statuses("publish").perPage(-1);
        if (alpha) {
            query.orderBy(OrderKey.TITLE, true);
        } else {
            query.orderBy(OrderKey.DATE, false).orderBy(OrderKey.ID, false);
        }
        List<PostSnapshot> listed = reads.posts().listed(query.build());
        reads.links().primePosts(listed);
        return listed;
    }

    private static String twoDigits(int value) {
        return value < 10 ? "0" + value : Integer.toString(value);
    }
}
