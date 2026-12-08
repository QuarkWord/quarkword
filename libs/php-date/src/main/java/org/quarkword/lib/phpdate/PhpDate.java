package org.quarkword.lib.phpdate;

import java.time.ZonedDateTime;
import java.util.Objects;

/**
 * PHP's {@code date()} and {@code DateTimeInterface::format()} format language, as PHP 8.4 prints it.
 *
 * <p>Every format letter of PHP 8.4 is known: {@code d D j l N S w z W F m M n t L o X x Y y a A B g G h H i s u v e
 * I O P p T Z c r U}. A backslash prints the next character as it is (a backslash at the very end prints a NUL
 * character, as PHP does), and every other character is copied. Names are PHP's English names; {@link WpDates}
 * gives WordPress's localised variant. The format is read in one pass, in time linear in its length, and the whole
 * 64-bit range of Unix times is formatted as PHP formats it.
 *
 * <p>The zone letters print as PHP prints the zone's kind (see {@link SiteZone}). For a region, {@code T} is "LMT"
 * before the zone's first change and otherwise the abbreviation Java knows; see the README for where Java's names and
 * flags differ from the IANA data PHP reads.
 */
public final class PhpDate {

    private PhpDate() {}

    /** {@code when} formatted with the PHP format {@code format}; a {@link java.time.ZoneOffset} is a fixed offset. */
    public static String format(String format, ZonedDateTime when) {
        Objects.requireNonNull(when, "when");
        return format(format, PhpMoment.of(when.toEpochSecond(), when.getNano(), SiteZone.of(when.getZone())));
    }

    /** The Unix time {@code timestamp} in {@code zone}, formatted with the PHP format {@code format}. */
    public static String format(String format, long timestamp, SiteZone zone) {
        Objects.requireNonNull(zone, "zone");
        return format(format, PhpMoment.of(timestamp, 0, zone));
    }

    static String format(String format, PhpMoment when) {
        Objects.requireNonNull(format, "format");
        StringBuilder out = new StringBuilder(format.length() + 16);
        int length = format.length();
        for (int i = 0; i < length; i++) {
            char c = format.charAt(i);
            if (c == '\\') {
                i++;
                out.append(i < length ? format.charAt(i) : '\u0000');
                continue;
            }
            letter(out, c, when);
        }
        return out.toString();
    }

    /** Appends the value of one format character. */
    static void letter(StringBuilder out, char c, PhpMoment when) {
        switch (c) {
            // day
            case 'd' -> pad2(out, when.day);
            case 'D' -> out.append(EnUsLocale.WEEKDAY_ABBREVS.get(when.isoWeekday() - 1));
            case 'j' -> out.append(when.day);
            case 'l' -> out.append(EnUsLocale.WEEKDAYS.get(when.isoWeekday() - 1));
            case 'N' -> out.append(when.isoWeekday());
            case 'S' -> out.append(englishSuffix(when.day));
            case 'w' -> out.append(when.weekday);
            case 'z' -> out.append(when.dayOfYear);
            // week
            case 'W' -> pad2(out, when.isoWeek());
            // month
            case 'F' -> out.append(EnUsLocale.MONTHS.get(when.month - 1));
            case 'm' -> pad2(out, when.month);
            case 'M' -> out.append(EnUsLocale.MONTH_ABBREVS.get(when.month - 1));
            case 'n' -> out.append(when.month);
            case 't' -> out.append(when.daysInMonth());
            // year
            case 'L' -> out.append(PhpMoment.isLeap((int) when.year) ? '1' : '0'); // PHP tests the year cut to 32 bits
            case 'o' -> out.append(when.isoYear());
            case 'X' -> signedYear(out, when.year, true);
            case 'x' -> signedYear(out, when.year, when.year >= 10_000 || when.year < 0);
            case 'Y' -> year(out, when.year);
            case 'y' -> {
                long y = when.year % 100;
                if (y >= 0) {
                    pad2(out, (int) y);
                } else {
                    out.append(y);
                }
            }
            // time
            case 'a' -> out.append(when.hour < 12 ? "am" : "pm");
            case 'A' -> out.append(when.hour < 12 ? "AM" : "PM");
            case 'B' -> swatch(out, when.epoch);
            case 'g' -> out.append(hour12(when.hour));
            case 'G' -> out.append(when.hour);
            case 'h' -> pad2(out, hour12(when.hour));
            case 'H' -> pad2(out, when.hour);
            case 'i' -> pad2(out, when.minute);
            case 's' -> pad2(out, when.second);
            case 'u' -> padded(out, when.nanos / 1_000, 6);
            case 'v' -> padded(out, when.nanos / 1_000_000, 3);
            // zone
            case 'e' -> out.append(when.zone.phpName());
            case 'I' -> out.append(when.state.daylight() ? '1' : '0');
            case 'O' -> PhpZones.offset(out, when.state.offset(), false);
            case 'P' -> PhpZones.offset(out, when.state.offset(), true);
            case 'p' -> {
                if (isZulu(when)) {
                    out.append('Z');
                } else {
                    PhpZones.offset(out, when.state.offset(), true);
                }
            }
            case 'T' -> out.append(when.state.abbreviation());
            case 'Z' -> out.append(when.state.offset());
            // full date and time
            case 'c' -> {
                fourCharacterYear(out, when.year);
                out.append('-');
                pad2(out, when.month);
                out.append('-');
                pad2(out, when.day);
                out.append('T');
                pad2(out, when.hour);
                out.append(':');
                pad2(out, when.minute);
                out.append(':');
                pad2(out, when.second);
                PhpZones.offset(out, when.state.offset(), true);
            }
            case 'r' -> {
                letter(out, 'D', when);
                out.append(", ");
                letter(out, 'd', when);
                out.append(' ');
                letter(out, 'M', when);
                out.append(' ');
                fourCharacterYear(out, when.year);
                out.append(' ');
                letter(out, 'H', when);
                out.append(':');
                letter(out, 'i', when);
                out.append(':');
                letter(out, 's', when);
                out.append(' ');
                letter(out, 'O', when);
            }
            case 'U' -> out.append(when.epoch);
            default -> out.append(c);
        }
    }

    /** {@code p} prints "Z" for a zero fixed offset and for the zones whose abbreviation is UTC or Z. */
    private static boolean isZulu(PhpMoment when) {
        if (when.zone.kind() == SiteZone.Kind.OFFSET) {
            return when.state.offset() == 0;
        }
        String name = when.state.abbreviation();
        return name.equals("UTC") || name.equals("Z");
    }

    /** {@code Y}: at least four digits, with a minus sign for years before year 0. */
    static void year(StringBuilder out, long year) {
        if (year < 0) {
            out.append('-');
        }
        padded(out, Math.abs(year), 4);
    }

    /** The year of {@code c} and {@code r}: padded to four characters, a minus sign included ("-002"). */
    private static void fourCharacterYear(StringBuilder out, long year) {
        if (year < 0) {
            out.append('-');
            padded(out, -year, 3);
        } else {
            padded(out, year, 4);
        }
    }

    /** {@code X} (always signed) and {@code x} (signed when {@code signed}). */
    private static void signedYear(StringBuilder out, long year, boolean signed) {
        if (signed) {
            out.append(year < 0 ? '-' : '+');
            padded(out, Math.abs(year), 4);
        } else {
            year(out, year);
        }
    }

    /** Swatch Internet time, computed from the Unix time as PHP computes it. */
    private static void swatch(StringBuilder out, long epochSecond) {
        long beats = ((epochSecond % 86_400) + 3_600) * 10;
        if (beats < 0) {
            beats += 864_000;
        }
        padded(out, (beats / 864) % 1_000, 3);
    }

    private static String englishSuffix(int day) {
        if (day >= 10 && day <= 19) {
            return "th";
        }
        return switch (day % 10) {
            case 1 -> "st";
            case 2 -> "nd";
            case 3 -> "rd";
            default -> "th";
        };
    }

    private static int hour12(int hour) {
        int h = hour % 12;
        return h == 0 ? 12 : h;
    }

    static void pad2(StringBuilder out, int value) {
        if (value < 10) {
            out.append('0');
        }
        out.append(value);
    }

    /** {@code value} (not negative) with leading zeros to {@code width} digits. */
    static void padded(StringBuilder out, long value, int width) {
        String digits = Long.toString(value);
        for (int i = digits.length(); i < width; i++) {
            out.append('0');
        }
        out.append(digits);
    }
}
