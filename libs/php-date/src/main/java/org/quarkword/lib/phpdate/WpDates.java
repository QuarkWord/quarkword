package org.quarkword.lib.phpdate;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;

/**
 * WordPress's date functions {@code wp_date}, {@code date_i18n} and {@code mysql2date}. Each takes the site zone as a
 * {@link SiteZone} (from {@link WpTimezone#resolve}), which prints the zone letters as PHP does; the {@link ZoneId}
 * variants hold the zone as {@link SiteZone#of} does.
 */
public final class WpDates {

    private static final SiteZone UTC = SiteZone.of(ZoneOffset.UTC);

    private WpDates() {}

    /**
     * {@code wp_date(format, timestamp, zone)}: the Unix time {@code timestamp} in {@code zone}, with PHP's format
     * letters, where the letters {@code D l F M a A} (and the ones inside {@code r}) take their names from
     * {@code locale}. A backslash keeps the next character literal; a single backslash at the very end prints nothing
     * (WordPress warns there and prints a NUL character). WordPress first writes {@code D, d M Y H:i:s O} in place of
     * every {@code r} that does not directly follow a backslash; an {@code r} after an escaped backslash stays PHP's
     * own, with English names. Every 64-bit timestamp is formatted as PHP formats it.
     */
    public static String wpDate(String format, long timestamp, SiteZone zone, DateLocale locale) {
        Objects.requireNonNull(zone, "zone");
        return wpDate(format, PhpMoment.of(timestamp, 0, zone), locale);
    }

    /** {@link #wpDate(String, long, SiteZone, DateLocale)} for an instant (its fraction is dropped) and a Java zone. */
    public static String wpDate(String format, Instant when, ZoneId zone, DateLocale locale) {
        return wpDate(format, when.getEpochSecond(), SiteZone.of(zone), locale);
    }

    private static String wpDate(String format, PhpMoment local, DateLocale locale) {
        Objects.requireNonNull(format, "format");
        Objects.requireNonNull(locale, "locale");
        StringBuilder out = new StringBuilder(format.length() + 16);
        int length = format.length();
        for (int i = 0; i < length; i++) {
            char c = format.charAt(i);
            if (c == '\\') {
                if (i + 1 < length) {
                    out.append(format.charAt(++i));
                }
            } else if (c == 'r' && i > 0 && format.charAt(i - 1) == '\\') {
                PhpDate.letter(out, c, local);
            } else if (c == 'r') {
                localised(out, 'D', local, locale);
                out.append(", ");
                PhpDate.letter(out, 'd', local);
                out.append(' ');
                localised(out, 'M', local, locale);
                out.append(' ');
                PhpDate.letter(out, 'Y', local);
                out.append(' ');
                PhpDate.letter(out, 'H', local);
                out.append(':');
                PhpDate.letter(out, 'i', local);
                out.append(':');
                PhpDate.letter(out, 's', local);
                out.append(' ');
                PhpDate.letter(out, 'O', local);
            } else {
                localised(out, c, local, locale);
            }
        }
        return out.toString();
    }

    /** One format letter, with the names {@code D F l M a A} from {@code locale}. */
    private static void localised(StringBuilder out, char c, PhpMoment local, DateLocale locale) {
        switch (c) {
            case 'D' -> out.append(locale.weekdayAbbrev(local.isoWeekday()));
            case 'F' -> out.append(locale.month(local.month));
            case 'l' -> out.append(locale.weekday(local.isoWeekday()));
            case 'M' -> out.append(locale.monthAbbrev(local.month));
            case 'a' -> out.append(locale.meridiem(local.hour < 12 ? "am" : "pm"));
            case 'A' -> out.append(locale.meridiem(local.hour < 12 ? "AM" : "PM"));
            default -> PhpDate.letter(out, c, local);
        }
    }

    /**
     * {@code date_i18n(format, timestampWithOffset, gmt)}: WordPress's legacy contract, where the timestamp is a Unix
     * time already shifted by the site's offset. The format "U" gives the timestamp back as it is. Otherwise WordPress
     * writes the timestamp as a UTC date-time text, reads that text back as a local date-time of the site zone, and
     * formats the result as {@link #wpDate} does; with a timestamp given, {@code gmt} changes nothing. For years of
     * five or more digits PHP reads that text as other forms (see the README); where it cannot read it at all,
     * WordPress fails and the result is empty.
     */
    public static String dateI18n(
            String format, long timestampWithOffset, boolean gmt, SiteZone siteZone, DateLocale locale) {
        Objects.requireNonNull(format, "format");
        Objects.requireNonNull(siteZone, "siteZone");
        if (format.equals("U")) {
            return Long.toString(timestampWithOffset);
        }
        OptionalLong epoch = dateI18nEpoch(timestampWithOffset, siteZone);
        if (epoch.isEmpty()) {
            return "";
        }
        return wpDate(format, PhpMoment.of(epoch.getAsLong(), 0, siteZone), locale);
    }

    /** The Unix time {@code date_i18n} formats for a timestamp with offset, or empty where WordPress fails. */
    static OptionalLong dateI18nEpoch(long timestampWithOffset, SiteZone siteZone) {
        PhpMoment utc = PhpMoment.of(timestampWithOffset, 0, UTC);
        if (utc.year < 10_000) {
            return OptionalLong.of(PhpZones.epochOf(timestampWithOffset, siteZone));
        }
        LongYearText.Read read = LongYearText.read(utc.year, utc.month, utc.day, utc.hour, utc.minute, utc.second);
        if (read == null) {
            return OptionalLong.empty();
        }
        return OptionalLong.of(
                read.offsetSeconds() == null
                        ? PhpZones.epochOf(read.localSeconds(), siteZone)
                        : read.localSeconds() - read.offsetSeconds());
    }

    /** {@link #dateI18n(String, long, boolean, SiteZone, DateLocale)} for a Java zone. */
    public static String dateI18n(
            String format, long timestampWithOffset, boolean gmt, ZoneId siteZone, DateLocale locale) {
        return dateI18n(format, timestampWithOffset, gmt, SiteZone.of(siteZone), locale);
    }

    /**
     * {@code mysql2date(format, date, translate)}: a local MySQL date-time ({@code 2026-03-04 05:06:07}) of the site
     * zone, formatted. A local time skipped by a daylight-saving change moves forward by the gap; a repeated one
     * takes the offset PHP picks (the earlier one west of UTC, the later one east of it). The formats "G" and "U" give WordPress's Unix time plus the
     * zone offset, as digits. With {@code translate} the names come from {@code locale} as {@link #wpDate} gives
     * them, otherwise PHP's English names. Empty where WordPress returns false: for an empty date, "0", or a date it
     * cannot read; the zero date {@code 0000-00-00 00:00:00} is read as PHP reads it, November 30 of year -1.
     */
    public static Optional<String> mysql2date(
            String format, String mysqlDate, boolean translate, SiteZone siteZone, DateLocale locale) {
        Objects.requireNonNull(format, "format");
        Objects.requireNonNull(siteZone, "siteZone");
        if (mysqlDate == null || mysqlDate.isEmpty() || mysqlDate.equals("0")) {
            return Optional.empty();
        }
        LocalDateText.Local local = LocalDateText.parse(mysqlDate);
        if (local == null) {
            return Optional.empty();
        }
        long epoch = mysql2dateEpoch(local, siteZone);
        if (format.equals("G") || format.equals("U")) {
            return Optional.of(Long.toString(epoch + PhpZones.offsetAt(siteZone, epoch)));
        }
        if (translate) {
            return Optional.of(wpDate(format, PhpMoment.of(epoch, 0, siteZone), locale));
        }
        return Optional.of(PhpDate.format(format, PhpMoment.of(epoch, local.nanos(), siteZone)));
    }

    /** The Unix time {@code mysql2date} reads from a local date-time. */
    static long mysql2dateEpoch(LocalDateText.Local local, SiteZone siteZone) {
        return PhpZones.epochOf(local.seconds(), siteZone);
    }

    /** {@link #mysql2date(String, String, boolean, SiteZone, DateLocale)} for a Java zone. */
    public static Optional<String> mysql2date(
            String format, String mysqlDate, boolean translate, ZoneId siteZone, DateLocale locale) {
        return mysql2date(format, mysqlDate, translate, SiteZone.of(siteZone), locale);
    }
}
