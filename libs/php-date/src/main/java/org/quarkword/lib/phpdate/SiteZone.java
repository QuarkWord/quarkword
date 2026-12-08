package org.quarkword.lib.phpdate;

import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Objects;

/**
 * A site's time zone as PHP holds it: the Java zone for the instants, plus what PHP prints for it. PHP knows three
 * kinds of zone, and each prints {@code e}, {@code T}, {@code I} and {@code p} its own way:
 *
 * <ul>
 *   <li>{@link Kind#REGION} ({@code Europe/Paris}): {@code e} is the name as it was given, {@code T} and {@code I}
 *       follow the instant;
 *   <li>{@link Kind#ABBREVIATION} ({@code EST}, {@code edt}): a fixed offset; {@code e} and {@code T} are the
 *       abbreviation in upper case, {@code I} is its daylight-saving flag;
 *   <li>{@link Kind#OFFSET} ({@code +05:30}): {@code e} is the offset ("+05:30", "+05:30:15"), {@code T} is "GMT+0530",
 *       {@code I} is 0.
 * </ul>
 *
 * @param zone the Java zone that gives the instants' offsets
 * @param phpName what {@code e} prints
 * @param kind the kind of zone
 * @param abbreviation what {@code T} prints for an abbreviation or an offset; null for a region, where it depends on
 *     the instant
 * @param daylight what {@code I} prints for an abbreviation or an offset
 */
public record SiteZone(ZoneId zone, String phpName, Kind kind, String abbreviation, boolean daylight) {

    /** PHP's kinds of time zone. */
    public enum Kind {
        /** An IANA region id. */
        REGION,
        /** A time zone abbreviation with a fixed offset. */
        ABBREVIATION,
        /** A fixed offset. */
        OFFSET
    }

    public SiteZone {
        Objects.requireNonNull(zone, "zone");
        Objects.requireNonNull(phpName, "phpName");
        Objects.requireNonNull(kind, "kind");
        if (kind != Kind.REGION) {
            Objects.requireNonNull(abbreviation, "abbreviation");
        }
    }

    /** A Java zone as PHP would hold it: a {@link ZoneOffset} as a fixed offset, anything else as a region by its id. */
    public static SiteZone of(ZoneId zone) {
        if (zone instanceof ZoneOffset offset) {
            return offset(offset);
        }
        return new SiteZone(zone, zone.getId(), Kind.REGION, null, false);
    }

    static SiteZone offset(ZoneOffset offset) {
        int seconds = offset.getTotalSeconds();
        StringBuilder name = new StringBuilder(9);
        PhpZones.offset(name, seconds, true);
        if (seconds % 60 != 0) {
            name.append(':');
            PhpDate.pad2(name, Math.abs(seconds) % 60);
        }
        StringBuilder abbreviation = new StringBuilder("GMT");
        PhpZones.offset(abbreviation, seconds, false);
        return new SiteZone(offset, name.toString(), Kind.OFFSET, abbreviation.toString(), false);
    }
}
