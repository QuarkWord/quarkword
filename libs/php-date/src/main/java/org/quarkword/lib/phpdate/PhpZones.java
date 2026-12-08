package org.quarkword.lib.phpdate;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.zone.ZoneOffsetTransition;
import java.time.zone.ZoneOffsetTransitionRule;
import java.time.zone.ZoneRules;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A zone's offset, abbreviation and daylight-saving flag at a Unix time anywhere in PHP's 64-bit range, and the
 * conversion of a local date-time back to a Unix time as PHP's {@code date_create} does it.
 *
 * <p>Times beyond the years Java holds are moved by whole 400-year Gregorian cycles (146,097 days, a whole number of
 * weeks) to a time Java holds; far from the present a zone follows either its first offset or its last rules, both of
 * which repeat with that cycle.
 */
final class PhpZones {

    /** One 400-year Gregorian cycle, in seconds. */
    static final long CYCLE = 146_097L * 86_400L;

    /** Unix times Java's zone rules are asked about directly. */
    private static final long SAFE = 30_000_000_000_000_000L;

    /** Short names by region id and daylight flag; bounded by the number of region ids. */
    private static final Map<String, String> NAMES = new ConcurrentHashMap<>();

    private PhpZones() {}

    /** A zone's state at an instant: its offset in seconds, the {@code T} text and the {@code I} flag. */
    record State(int offset, String abbreviation, boolean daylight) {}

    /** The state of {@code zone} at the Unix time {@code epoch}. */
    static State at(SiteZone zone, long epoch) {
        if (zone.kind() != SiteZone.Kind.REGION) {
            int offset = zone.zone().getRules().getOffset(Instant.EPOCH).getTotalSeconds();
            return new State(offset, zone.abbreviation(), zone.daylight());
        }
        ZoneRules rules = zone.zone().getRules();
        if (epoch > SAFE) {
            Far far = far(rules, epoch);
            if (far.beyond()) {
                // the zone's next change falls beyond PHP's 64-bit times: PHP then reports offset 0 under the zone's
                // first abbreviation
                return new State(0, "LMT", false);
            }
            return new State(far.offset(), name(zone.zone().getId(), far.daylight(), far.offset()), far.daylight());
        }
        Instant shifted = Instant.ofEpochSecond(epoch - shift(epoch));
        int offset = rules.getOffset(shifted).getTotalSeconds();
        boolean daylight = rules.isDaylightSavings(shifted);
        List<ZoneOffsetTransition> transitions = rules.getTransitions();
        if (!transitions.isEmpty() && shifted.isBefore(transitions.get(0).getInstant())) {
            return new State(offset, "LMT", false);
        }
        return new State(offset, name(zone.zone().getId(), daylight, offset), daylight);
    }

    /** The offset of {@code zone} at {@code epoch}. */
    static int offsetAt(SiteZone zone, long epoch) {
        ZoneRules rules = zone.zone().getRules();
        if (zone.kind() != SiteZone.Kind.REGION) {
            return rules.getOffset(Instant.EPOCH).getTotalSeconds();
        }
        if (epoch > SAFE) {
            Far far = far(rules, epoch);
            return far.beyond() ? 0 : far.offset();
        }
        return rules.getOffset(Instant.ofEpochSecond(epoch - shift(epoch))).getTotalSeconds();
    }

    /**
     * The Unix time of a local date-time {@code local} (seconds as if the local time were UTC) in {@code zone}, as
     * PHP resolves it: the offset at the local time read as UTC, then the offset at the time that gives, which wins
     * unless that time falls inside the change itself. In a repeated hour this picks the earlier offset for zones
     * west of UTC and the later one for zones east of it; a skipped local time moves forward by the gap. The
     * arithmetic wraps at the ends of PHP's 64-bit range, as PHP's does.
     */
    static long epochOf(long local, SiteZone zone) {
        if (zone.kind() != SiteZone.Kind.REGION) {
            return local - offsetAt(zone, 0);
        }
        int current = offsetAt(zone, local);
        long at = local - current;
        int after = offsetAt(zone, at);
        if (current == after) {
            return local - current;
        }
        Long previous = previousTransition(zone.zone().getRules(), at + 1);
        boolean inTransition =
                previous != null && local - after >= previous + (current - after) && local - after < previous;
        return inTransition ? local - current : local - after;
    }

    /** The Unix time of the last change strictly before {@code epoch}, or null. */
    private static Long previousTransition(ZoneRules rules, long epoch) {
        if (epoch > SAFE) {
            return far(rules, epoch).previous();
        }
        long shift = shift(epoch);
        ZoneOffsetTransition previous = rules.previousTransition(Instant.ofEpochSecond(epoch - shift));
        if (previous == null) {
            return null;
        }
        return previous.getInstant().getEpochSecond() + shift;
    }

    /**
     * A zone far in the future (beyond the years Java's rules are asked about): its offset and daylight flag at
     * {@code epoch} from its last rules, as PHP evaluates them; the last change before {@code epoch}; and whether the
     * next change lies beyond the largest 64-bit Unix time.
     */
    record Far(int offset, boolean daylight, Long previous, boolean beyond) {}

    private static Far far(ZoneRules rules, long epoch) {
        List<ZoneOffsetTransitionRule> lastRules = rules.getTransitionRules();
        if (lastRules.isEmpty()) {
            Instant late = Instant.ofEpochSecond(SAFE);
            return new Far(rules.getOffset(late).getTotalSeconds(), rules.isDaylightSavings(late), null, false);
        }
        long year = PhpMoment.yearOf(epoch);
        Long previous = null;
        ZoneOffsetTransitionRule previousRule = null;
        Long next = null;
        boolean overflow = false;
        for (long y = year - 1; y <= year + 1; y++) {
            for (ZoneOffsetTransitionRule rule : lastRules) {
                Long time = transition(rule, y);
                if (time == null) {
                    overflow = true;
                } else if (time <= epoch) {
                    if (previous == null || time > previous) {
                        previous = time;
                        previousRule = rule;
                    }
                } else if (next == null || time < next) {
                    next = time;
                }
            }
        }
        if (previousRule == null) {
            ZoneOffsetTransitionRule first = lastRules.get(0);
            int offset = first.getOffsetBefore().getTotalSeconds();
            return new Far(offset, offset != first.getStandardOffset().getTotalSeconds(), null, false);
        }
        int offset = previousRule.getOffsetAfter().getTotalSeconds();
        boolean daylight = offset != previousRule.getStandardOffset().getTotalSeconds();
        return new Far(offset, daylight, previous, next == null && overflow);
    }

    /**
     * The Unix time of {@code rule}'s change in {@code year}, or null when it lies beyond the 64-bit range. PHP picks
     * the day of a weekday rule ("last Sunday of March") from the weekdays of the year cut to 32 bits, and places that
     * day in the real year; beyond year 2,147,483,647 its changes therefore fall on other weekdays.
     */
    private static Long transition(ZoneOffsetTransitionRule rule, long year) {
        int month = rule.getMonth().getValue();
        int indicator = rule.getDayOfMonthIndicator();
        int day;
        if (indicator < 0) {
            int length = month == 2
                    ? (PhpMoment.isLeap((int) year) ? 29 : 28)
                    : rule.getMonth().maxLength();
            day = length + 1 + indicator;
        } else {
            day = indicator;
        }
        DayOfWeek weekday = rule.getDayOfWeek();
        if (weekday != null) {
            int target = weekday.getValue() % 7;
            int actual = (int) Math.floorMod(PhpMoment.daysFromCivil((int) year, month, day) + 4, 7L);
            day += indicator < 0 ? -Math.floorMod(actual - target, 7) : Math.floorMod(target - actual, 7);
        }
        int offset = switch (rule.getTimeDefinition()) {
            case UTC -> 0;
            case STANDARD -> rule.getStandardOffset().getTotalSeconds();
            case WALL -> rule.getOffsetBefore().getTotalSeconds();
        };
        try {
            long days = PhpMoment.daysFromCivil(year, month, 1) + day - 1 + (rule.isMidnightEndOfDay() ? 1 : 0);
            long local = Math.addExact(
                    Math.multiplyExact(days, 86_400L), rule.getLocalTime().toSecondOfDay());
            return Math.subtractExact(local, offset);
        } catch (ArithmeticException e) {
            return null;
        }
    }

    /** A whole number of 400-year cycles that brings {@code epoch} into the range Java's rules are asked about. */
    static long shift(long epoch) {
        if (epoch > SAFE) {
            return ((epoch - SAFE) / CYCLE + 1) * CYCLE;
        }
        if (epoch < -SAFE) {
            return -(((-SAFE - epoch) / CYCLE + 1) * CYCLE);
        }
        return 0;
    }

    /** {@code O} ("+0530") or, with {@code colon}, {@code P} ("+05:30"); seconds are dropped. */
    static void offset(StringBuilder out, int totalSeconds, boolean colon) {
        int abs = Math.abs(totalSeconds);
        out.append(totalSeconds < 0 ? '-' : '+');
        PhpDate.pad2(out, abs / 3600);
        if (colon) {
            out.append(':');
        }
        PhpDate.pad2(out, abs % 3600 / 60);
    }

    /**
     * A region's {@code T}: Java's short English name when it has one, else the offset written as the IANA data writes
     * a nameless zone ("+03", "+0530").
     */
    private static String name(String id, boolean daylight, int offset) {
        String name = NAMES.computeIfAbsent(
                (daylight ? "1" : "0") + id,
                key -> TimeZone.getTimeZone(id).getDisplayName(daylight, TimeZone.SHORT, Locale.US));
        if (name.length() > 4 && name.startsWith("GMT") && (name.charAt(3) == '+' || name.charAt(3) == '-')) {
            return numeric(offset);
        }
        return name;
    }

    private static String numeric(int totalSeconds) {
        int abs = Math.abs(totalSeconds);
        StringBuilder out = new StringBuilder(5);
        out.append(totalSeconds < 0 ? '-' : '+');
        PhpDate.pad2(out, abs / 3600);
        int minutes = abs % 3600 / 60;
        if (minutes != 0) {
            PhpDate.pad2(out, minutes);
        }
        return out.toString();
    }

    /** A fixed offset's zone; used where a parsed text carries its own offset. */
    static SiteZone fixed(int seconds) {
        return SiteZone.offset(ZoneOffset.ofTotalSeconds(seconds));
    }
}
