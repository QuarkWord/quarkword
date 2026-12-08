package org.quarkword.lib.phpdate;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The time zone abbreviations PHP 8.4 accepts as a zone name ({@code new DateTimeZone('EST')}), each with the fixed
 * offset in seconds PHP gives it and whether PHP flags it as daylight-saving time (a trailing {@code d}). Recorded
 * from PHP 8.4's {@code DateTimeZone::listAbbreviations()} keys, each constructed as a zone. Matched ignoring case,
 * as PHP matches them; PHP prints them in upper case.
 */
final class PhpZoneAbbreviations {

    /** The offset of an abbreviation, and its daylight-saving flag. */
    record Abbreviation(int offsetSeconds, boolean daylight) {}

    private static final String TABLE = ""
            + "a 3600 acdt 37800d acst 34200 addt -7200d adt -10800d aedt 39600d aest 36000 ahdt -32400d "
            + "ahst -36000 akdt -28800d akst -32400 amt -13840 apt -10800d ast -14400 awdt 32400d awst 28800 "
            + "awt -10800d b 7200 bdst 7200d bdt -36000d bmt -14309 bst 3600d c 10800 cast 34200 cat 7200 "
            + "cddt -14400d cdt -18000d cemt 10800d cest 7200d cet 3600 chst 36000 cmt -15408 cpt -18000d "
            + "cst -21600 cwt -18000d d 14400 dmt -1521 e 18000 eat 10800 eddt -10800d edt -14400d eest 10800d "
            + "eet 7200 emt -26248 ept -14400d est -18000 ewt -14400d f 21600 ffmt -14660 fmt -4056 g 25200 "
            + "gdt 39600d gmt 0 gst 36000 h 28800 hdt -34200d hkst 32400d hkt 28800 hmt -19776 hpt -34200d "
            + "hst -36000 hwt -34200d i 32400 iddt 14400d idt 10800d imt 25025 ist 7200 jdt 36000d jmt 8440 "
            + "jst 32400 k 36000 kdt 36000d kmt 5736 kst 30600 l 39600 lst 9394d m 43200 mddt -18000d mdst 16279d "
            + "mdt -21600d mest 7200d met 3600 mmt 9017 mpt -21600d msd 14400d msk 10800 mst -25200 mwt -21600d "
            + "n -3600 nddt -5400d ndt -9052d npt -9000d nst -12600 nwt -9000d nzdt 46800d nzmt 41400 nzst 43200 "
            + "o -7200 p -10800 pddt -21600d pdt -25200d pkst 21600d pkt 18000 plmt 25590 pmt -13236 ppmt -17340 "
            + "ppt -25200d pst -28800 pwt -25200d q -14400 qmt -18840 r -18000 rmt 5794 s -21600 sast 7200 "
            + "sdmt -16800 sjmt -20173 smt -13884 sst -39600 t -25200 tbmt 10751 tmt 12344 u -28800 uct 0 utc 0 "
            + "v -32400 w -36000 wast 7200d wat 3600 wemt 7200d west 3600d wet 0 wib 25200 wit 32400 wita 28800 "
            + "wmt 5040 x -39600 y -43200 yddt -25200d ydt -28800d ypt -28800d yst -32400 ywt -28800d z 0";

    private static final Map<String, Abbreviation> BY_NAME = parse(TABLE);

    private PhpZoneAbbreviations() {}

    /** The abbreviation {@code name} as PHP reads it, or null when PHP knows no such abbreviation. */
    static Abbreviation find(String name) {
        return name.length() > 6 ? null : BY_NAME.get(name.toLowerCase(Locale.ROOT));
    }

    private static Map<String, Abbreviation> parse(String table) {
        Map<String, Abbreviation> byName = new HashMap<>();
        int i = 0;
        int length = table.length();
        while (i < length) {
            int nameEnd = table.indexOf(' ', i);
            int valueEnd = table.indexOf(' ', nameEnd + 1);
            if (valueEnd < 0) {
                valueEnd = length;
            }
            String value = table.substring(nameEnd + 1, valueEnd);
            boolean daylight = value.endsWith("d");
            int offset = Integer.parseInt(daylight ? value.substring(0, value.length() - 1) : value);
            byName.put(table.substring(i, nameEnd), new Abbreviation(offset, daylight));
            i = valueEnd + 1;
        }
        return Map.copyOf(byName);
    }
}
