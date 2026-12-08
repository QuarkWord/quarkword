package org.quarkword.lib.phpdate;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.zone.ZoneRules;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalDouble;

/**
 * A site's time zone from its options {@code timezone_string} and {@code gmt_offset}, as WordPress's
 * {@code wp_timezone_string()} and {@code wp_timezone()} derive it.
 *
 * <p>A {@code timezone_string} that PHP reads as a zone wins. PHP skips leading spaces, tabs and opening parentheses
 * (and then one closing parenthesis at the end), and reads:
 *
 * <ul>
 *   <li>a time zone abbreviation it knows ({@code EST}, {@code edt}, {@code CET}, {@code utc}, {@code z}), as a fixed
 *       offset printed under the abbreviation;
 *   <li>an IANA region id, matched ignoring case and printed as given ({@code Europe/Paris}, {@code europe/paris});
 *   <li>a fixed offset ({@code +05:30}, {@code -5}, {@code +0530}, {@code +05:30:15}, {@code +053015}).
 * </ul>
 *
 * <p>Otherwise the {@code gmt_offset} in hours is used, read as PHP's {@code (float)} cast reads it and cut to whole
 * hours and whole minutes as WordPress formats it ("+05:30", "-02:00", "+00:00").
 *
 * <p>Deliberate differences, each a row of the README: a {@code timezone_string} PHP cannot read makes WordPress fail,
 * and here counts as absent, so the offset is used; an offset beyond 18 hours, or a name only PHP knows, counts as
 * absent too.
 */
public final class WpTimezone {

    private static final int MAX_ZONE_NAME = 64;
    private static final int MAX_SECONDS = 18 * 3600;
    private static final Map<String, String> REGIONS_BY_LOWER_CASE = regionsByLowerCase();

    private WpTimezone() {}

    /** {@code wp_timezone()}: the Java zone the two options give; {@code resolve(...).zone()}. */
    public static ZoneId of(String timezoneString, String gmtOffset) {
        return resolve(timezoneString, gmtOffset).zone();
    }

    /** {@code wp_timezone()}: the zone the two options give, with what PHP prints for it. */
    public static SiteZone resolve(String timezoneString, String gmtOffset) {
        if (isTruthy(timezoneString)) {
            SiteZone named = named(timezoneString);
            if (named != null) {
                return named;
            }
        }
        if (gmtOffset == null) {
            return SiteZone.of(ZoneOffset.UTC);
        }
        OptionalDouble hours = PhpNumbers.leadingFloat(gmtOffset);
        return SiteZone.of(hours.isPresent() ? offsetOf(hours.getAsDouble()) : ZoneOffset.UTC);
    }

    /**
     * {@code wp_timezone_string()}: the {@code timezone_string} when it is set (not empty and not "0"), as it is;
     * otherwise the {@code gmt_offset} written as "+05:30".
     */
    public static String timezoneString(String timezoneString, String gmtOffset) {
        if (isTruthy(timezoneString)) {
            return timezoneString;
        }
        double offset =
                gmtOffset == null ? 0 : PhpNumbers.leadingFloat(gmtOffset).orElse(0);
        long hours = PhpNumbers.intCast(offset);
        double minutes = offset - hours;
        StringBuilder out = new StringBuilder(8);
        out.append(offset < 0 ? '-' : '+');
        long absHours = Math.abs(hours);
        long absMinutes = PhpNumbers.intCast(Math.abs(minutes * 60));
        if (absHours < 10) {
            out.append('0');
        }
        out.append(absHours).append(':');
        if (absMinutes < 10) {
            out.append('0');
        }
        return out.append(absMinutes).toString();
    }

    /** PHP's truthiness of a string: neither null, nor empty, nor "0". */
    private static boolean isTruthy(String text) {
        return text != null && !text.isEmpty() && !text.equals("0");
    }

    /** The zone PHP reads from a zone name, or null when PHP or Java cannot read it. */
    static SiteZone named(String raw) {
        int start = 0;
        boolean parenthesis = false;
        while (start < raw.length() && start <= MAX_ZONE_NAME) {
            char c = raw.charAt(start);
            if (c == '(') {
                parenthesis = true;
            } else if (c != ' ' && c != '\t') {
                break;
            }
            start++;
        }
        int end = raw.length();
        if (parenthesis && end > start && raw.charAt(end - 1) == ')') {
            end--;
        }
        if (end - start > MAX_ZONE_NAME || end == start) {
            return null;
        }
        String name = raw.substring(start, end);
        PhpZoneAbbreviations.Abbreviation abbreviation = PhpZoneAbbreviations.find(name);
        if (abbreviation != null) {
            String upper = name.toUpperCase(Locale.ROOT);
            ZoneId zone = ZoneOffset.ofTotalSeconds(abbreviation.offsetSeconds());
            String region = REGIONS_BY_LOWER_CASE.get(name.toLowerCase(Locale.ROOT));
            if (region != null && abbreviation.offsetSeconds() == 0 && region.equals(upper)) {
                ZoneRules rules = ZoneId.of(region).getRules();
                if (rules.isFixedOffset() && rules.getOffset(Instant.EPOCH).getTotalSeconds() == 0) {
                    zone = ZoneId.of(region); // UTC, GMT and UCT keep their region
                }
            }
            return new SiteZone(zone, upper, SiteZone.Kind.ABBREVIATION, upper, abbreviation.daylight());
        }
        String region = REGIONS_BY_LOWER_CASE.get(name.toLowerCase(Locale.ROOT));
        if (region != null) {
            return new SiteZone(ZoneId.of(region), name, SiteZone.Kind.REGION, null, false);
        }
        ZoneOffset offset = fixedOffset(name);
        return offset == null ? null : SiteZone.offset(offset);
    }

    /**
     * An offset name as PHP reads one: a sign, then hours, minutes and seconds as {@code H}, {@code HH}, {@code HMM},
     * {@code HHMM}, {@code HHMMSS}, {@code H:M}, {@code HH:MM} (one or two digits on each side) or {@code HH:MM:SS}.
     * Null for anything else, for minutes or seconds above 59, and beyond 18 hours.
     */
    private static ZoneOffset fixedOffset(String name) {
        int length = name.length();
        if (length < 2 || (name.charAt(0) != '+' && name.charAt(0) != '-')) {
            return null;
        }
        String body = name.substring(1);
        int hours;
        int minutes = 0;
        int seconds = 0;
        int colon = body.indexOf(':');
        if (colon < 0) {
            if (!allDigits(body)) {
                return null;
            }
            switch (body.length()) {
                case 1, 2 -> hours = Integer.parseInt(body);
                case 3, 4 -> {
                    hours = Integer.parseInt(body.substring(0, body.length() - 2));
                    minutes = Integer.parseInt(body.substring(body.length() - 2));
                }
                case 6 -> {
                    hours = Integer.parseInt(body.substring(0, 2));
                    minutes = Integer.parseInt(body.substring(2, 4));
                    seconds = Integer.parseInt(body.substring(4));
                }
                default -> {
                    return null;
                }
            }
        } else {
            String h = body.substring(0, colon);
            String rest = body.substring(colon + 1);
            int second = rest.indexOf(':');
            String m = second < 0 ? rest : rest.substring(0, second);
            if (h.isEmpty() || h.length() > 2 || m.isEmpty() || m.length() > 2 || !allDigits(h) || !allDigits(m)) {
                return null;
            }
            hours = Integer.parseInt(h);
            minutes = Integer.parseInt(m);
            if (second >= 0) {
                String sec = rest.substring(second + 1);
                if (h.length() != 2 || m.length() != 2 || sec.length() != 2 || !allDigits(sec)) {
                    return null;
                }
                seconds = Integer.parseInt(sec);
            }
        }
        int total = hours * 3600 + minutes * 60 + seconds;
        if (minutes > 59 || seconds > 59 || total > MAX_SECONDS) {
            return null;
        }
        return ZoneOffset.ofTotalSeconds(name.charAt(0) == '-' ? -total : total);
    }

    private static boolean allDigits(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (!PhpNumbers.isDigit(text.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private static ZoneOffset offsetOf(double offset) {
        if (!(Math.abs(offset) < 19)) {
            return ZoneOffset.UTC;
        }
        // as WordPress: whole hours toward zero, then the fraction times 60, truncated by its %02d format
        long hours = (long) offset;
        int minutes = (int) Math.abs((offset - hours) * 60);
        long seconds = Math.abs(hours) * 3600 + minutes * 60L;
        if (seconds > MAX_SECONDS) {
            return ZoneOffset.UTC;
        }
        return ZoneOffset.ofTotalSeconds((int) (offset < 0 ? -seconds : seconds));
    }

    /** IANA region ids (with a slash, such as {@code Europe/Paris}, plus the tzdb names such as {@code UTC}). */
    private static Map<String, String> regionsByLowerCase() {
        Map<String, String> regions = new HashMap<>();
        for (String zone : ZoneId.getAvailableZoneIds()) {
            if (!zone.startsWith("SystemV/")) {
                regions.put(zone.toLowerCase(Locale.ROOT), zone);
            }
        }
        return Map.copyOf(regions);
    }
}
