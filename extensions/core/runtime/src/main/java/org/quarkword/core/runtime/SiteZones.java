package org.quarkword.core.runtime;

import java.time.ZoneId;
import org.quarkword.lib.phpdate.WpTimezone;

/**
 * A site's time zone from its options, as WordPress's {@code wp_timezone()} derives it (lib-php-date's
 * {@link WpTimezone}): the {@code timezone_string} when PHP reads it as a zone (a region id matched ignoring case, a
 * zone abbreviation such as {@code EST} or {@code CET}, a fixed offset such as {@code +05:00}), otherwise the
 * {@code gmt_offset} in hours, read as PHP's {@code (float)} cast reads it and cut to whole hours and whole minutes the
 * way WordPress formats it, otherwise UTC. lib-php-date's README lists where it differs from WordPress: a name PHP
 * cannot read, which makes WordPress fail, counts as absent, and so does an offset beyond 18 hours.
 */
public final class SiteZones {

    private SiteZones() {}

    public static ZoneId zoneOf(String timezoneString, String gmtOffset) {
        return WpTimezone.of(timezoneString, gmtOffset);
    }
}
