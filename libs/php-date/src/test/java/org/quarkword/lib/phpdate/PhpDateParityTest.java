package org.quarkword.lib.phpdate;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.zone.ZoneOffsetTransition;
import java.time.zone.ZoneRules;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.TreeMap;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.quarkword.testing.gen.Gen;
import org.quarkword.testing.gen.Gens;
import org.quarkword.testing.gen.Properties;
import org.quarkword.testing.wporacle.GeneratedCases;
import org.quarkword.testing.wporacle.ParityRun;
import org.quarkword.testing.wporacle.ParitySkipList;
import org.quarkword.testing.wporacle.PhpOracle;
import org.quarkword.testing.wporacle.WordPressRelease;
import org.quarkword.testing.wporacle.WordPressSources;

/**
 * Compares this library with PHP 8.4's {@code DateTime::format} and WordPress 7.1.3's {@code wp_date},
 * {@code date_i18n}, {@code mysql2date}, {@code human_time_diff} and {@code wp_timezone_string} (testing/wp-oracle),
 * on generated formats with every letter, instants over PHP's whole 64-bit range (mostly 1901 to 2100), every IANA
 * region, fixed offsets, abbreviations, odd stored dates, the local times around daylight-saving changes and the
 * five-to-twelve-digit years {@code date_i18n} reads back. Active only with {@code -Pwp-parity}.
 *
 * <p>Every case id names its zone. Where PHP's zone data and the JDK's disagree at a case's instant, the case is
 * decided at run time from the data, never by a list: when their offsets around the instant differ the case is not
 * compared (README D7); when only the abbreviation or the daylight-saving flag differs, the zone data's value is put
 * in place of the {@code T}, {@code p} or {@code I} letters and the rest is compared (D8, D9). Both are counted per
 * zone and printed. Where WordPress fails or warns, its value with the failing input absent is the expected one (D1,
 * D4, D5).
 */
@EnabledIfSystemProperty(named = "wp.version", matches = ".+")
class PhpDateParityTest {

    static final Path DRIVER = Path.of("src/test/php/date-driver.php");
    static final Path SKIPS = Path.of("src/test/resources/wp-parity-skip.txt");
    static final Path FAILURES = Path.of("target/wp-parity-failures.json");
    static final Path MISMATCHES = Path.of("target/wp-parity-differences.txt");
    static final String[] WORDPRESS_FILES = {
        "wp-includes/functions.php", "wp-includes/formatting.php", "wp-includes/class-wp-locale.php"
    };
    static final int PER_FAMILY = 2_000;
    static final int MIN_COMPARISONS = 17_000;
    static final long FIRST = -2_177_452_800L; // 1901-01-01
    static final long LAST = 4_133_980_799L; // 2100-12-31
    static final long YEAR_10000 = 253_402_300_800L;
    static final String LETTERS = "dDjlNSwzWFmMntLoXxYyaABgGhHisuveIOPpTZcrU";
    static final String OTHERS = " ,.:-/()|_0123456789bfkqEJKQRV";
    static final List<String> WIDE = List.of("é", "☃", "😀", "日");
    /** Java region ids PHP reads as abbreviations. */
    static final Set<String> PHP_ABBREVIATIONS = Set.of("CET", "EET", "MET", "WET", "GMT", "UCT");

    static final List<String> REGIONS = ZoneId.getAvailableZoneIds().stream()
            .filter(z -> !z.startsWith("SystemV/"))
            .sorted()
            .toList();
    static final List<String> PHP_REGIONS =
            REGIONS.stream().filter(z -> !PHP_ABBREVIATIONS.contains(z)).toList();
    static final List<String> ABBREVIATIONS = List.of(
            "EST", "edt", "Cet", "z", "A", "pst", "ist", "msk", "nzdt", "UTC", "utc", "gmt", "WET", "wet", "EET", "MET",
            "UCT", "akdt", "Bst", "hst", "cest", "y", "sast");
    static final DateLocale EN = DateLocale.enUs();
    static final String FALSE = "<false>";
    static final String FATAL = "<fatal>";
    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    /** QuarkWord's answer for a case; {@code format} with T, I or p replaced by the zone data's text when given. */
    interface Answer {
        String apply(String format);
    }

    /**
     * One oracle case: its input, the function's name (the aspect), the format, the zone and the Unix time whose zone
     * data decides the case (null when none), and QuarkWord's answer.
     */
    record DateCase(
            String id, ObjectNode input, String aspect, Format format, SiteZone zone, Long probe, Answer answer) {}

    /** A generated format, as tokens. */
    record Format(List<String> tokens) {

        String text() {
            return String.join("", tokens);
        }

        /** The format with the letters T, I and p printed as {@code names} gives them (escaped literals). */
        String with(Map<String, String> names) {
            StringBuilder out = new StringBuilder();
            for (String token : tokens) {
                String name = names.get(token);
                if (name == null) {
                    out.append(token);
                } else {
                    for (int i = 0; i < name.length(); i++) {
                        out.append('\\').append(name.charAt(i));
                    }
                }
            }
            return out.toString();
        }

        static Format of(String text) {
            List<String> tokens = new ArrayList<>();
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                if (c == '\\' && i + 1 < text.length()) {
                    tokens.add(text.substring(i, i + 2));
                    i++;
                } else {
                    tokens.add(String.valueOf(c));
                }
            }
            return new Format(tokens);
        }
    }

    /** What a run decided from the zone data, per zone. */
    static final class Tally {
        final Map<String, Integer> historyDiffers = new TreeMap<>();
        final Map<String, Integer> namesDiffer = new TreeMap<>();
        final Map<String, Integer> flagsDiffer = new TreeMap<>();
        int absent;

        static void add(Map<String, Integer> counts, String zone) {
            counts.merge(zone, 1, Integer::sum);
        }

        @Override
        public String toString() {
            return "zone history differs (not compared, D7): " + sum(historyDiffers) + " cases in "
                    + historyDiffers.size() + " zones " + historyDiffers.keySet()
                    + "\nabbreviation differs (T/p from the zone data, D8): " + sum(namesDiffer) + " cases in "
                    + namesDiffer.size() + " zones"
                    + "\ndaylight flag differs (I from the zone data, D9): " + sum(flagsDiffer) + " cases in "
                    + flagsDiffer.size() + " zones " + flagsDiffer.keySet()
                    + "\ncompared with WordPress's value for the absent input (D1, D4, D5): " + absent;
        }

        private static int sum(Map<String, Integer> counts) {
            return counts.values().stream().mapToInt(Integer::intValue).sum();
        }
    }

    @Test
    void matchesPhpAndWordPress() throws Exception {
        Path wordpress = WordPressSources.ensure(WordPressRelease.fromSystemProperty(), WORDPRESS_FILES);
        PhpOracle oracle = PhpOracle.create(wordpress);

        List<DateCase> cases = new ArrayList<>();
        cases.addAll(phpDateCases());
        cases.addAll(wpDateCases());
        cases.addAll(dateI18nCases());
        cases.addAll(longYearCases());
        cases.addAll(mysql2dateCases());
        cases.addAll(daylightEdgeCases());
        cases.addAll(humanTimeDiffCases());
        cases.addAll(timezoneCases());
        cases.addAll(strtotimeCases());
        cases.addAll(handCases());

        List<PhpOracle.Case> batch = new ArrayList<>();
        for (DateCase c : cases) {
            ObjectNode in = c.input().deepCopy();
            if (c.probe() != null) {
                in.put("probe", c.probe());
            }
            batch.add(new PhpOracle.Case(c.id(), in));
        }
        Map<String, JsonNode> results = oracle.run(DRIVER, batch);
        JsonNode phpVersion = oracle.run(
                        DRIVER,
                        List.of(new PhpOracle.Case(
                                "versions", NODES.objectNode().put("fn", "versions"))))
                .get("versions");

        ParityRun run = new ParityRun("lib-php-date", ParitySkipList.load(SKIPS), FAILURES);
        Tally tally = new Tally();
        for (DateCase c : cases) {
            compare(run, tally, c, results.get(c.id()));
        }
        writeMismatches(run, cases);
        System.out.println("lib-php-date parity: " + cases.size() + " cases, " + run.comparisons() + " comparisons, "
                + run.mismatches().size() + " differences\nzone data: PHP "
                + phpVersion.path("php").asText()
                + " (tzdata " + phpVersion.path("tzdata").asText() + "), JDK "
                + java.time.zone.ZoneRulesProvider.getVersions("UTC").lastKey() + "\n" + tally);
        run.assertParity(MIN_COMPARISONS);
    }

    /** One case: decided by the zone data where PHP's and the JDK's disagree, else compared as it is. */
    static void compare(ParityRun run, Tally tally, DateCase c, JsonNode wp) {
        String aspect = c.aspect();
        String expected = value(wp);
        if (wp.has("absent")) {
            expected = text(wp.get("absent")) + (wp.has("string") ? " / " + text(wp.get("string")) : "");
            aspect = aspect + ":absent";
            tally.absent++;
        }
        String format = c.format() == null ? null : c.format().text();
        if (c.probe() != null && c.zone().kind() == SiteZone.Kind.REGION && wp.has("probe")) {
            JsonNode probe = wp.get("probe");
            String zone = c.zone().zone().getId();
            ZoneRules rules = c.zone().zone().getRules();
            long at = c.probe();
            if (historyDiffers(rules, at, probe.get("z"))) {
                Tally.add(tally.historyDiffers, zone);
                return;
            }
            PhpMoment moment = PhpMoment.of(at, 0, c.zone());
            // the JDK's own name and flag at the instant, computed here, not by the library
            boolean jdkDaylight = at > Instant.MAX.getEpochSecond()
                    ? moment.state.daylight()
                    : rules.isDaylightSavings(Instant.ofEpochSecond(Math.max(at, Instant.MIN.getEpochSecond())));
            int jdkOffset = at > Instant.MAX.getEpochSecond()
                    ? moment.state.offset()
                    : rules.getOffset(Instant.ofEpochSecond(Math.max(at, Instant.MIN.getEpochSecond())))
                            .getTotalSeconds();
            String jdkName = jdkName(zone, rules, at, jdkDaylight, jdkOffset);
            Map<String, String> names = new LinkedHashMap<>();
            String phpName = probe.get("t").asText();
            if (moment.state.abbreviation().equals(jdkName) && !phpName.equals(jdkName)) {
                names.put("T", phpName);
                names.put("p", probe.get("p").asText());
            }
            boolean phpDaylight = probe.get("i").asText().equals("1");
            if (moment.state.daylight() == jdkDaylight && phpDaylight != jdkDaylight) {
                names.put("I", probe.get("i").asText());
            }
            if (!names.isEmpty() && c.format() != null && usesAny(c.format(), names.keySet())) {
                if (names.containsKey("T")) {
                    Tally.add(tally.namesDiffer, zone);
                }
                if (names.containsKey("I")) {
                    Tally.add(tally.flagsDiffer, zone);
                }
                format = c.format().with(names);
            }
        }
        run.compare(c.id(), aspect, expected, c.answer().apply(format));
    }

    /**
     * Whether the zone data's offsets around {@code epoch} differ: PHP's {@code offsets} against the JDK's rules. Only
     * where the JDK has data: before its range it has the zone's first offset; after its range there is nothing to
     * compare with, and the case is compared exactly.
     */
    static boolean historyDiffers(ZoneRules rules, long epoch, JsonNode offsets) {
        long[] deltas = {-86_400, -7_200, -3_600, 0, 3_600, 7_200, 86_400};
        for (int k = 0; k < deltas.length; k++) {
            long at = epoch + deltas[k];
            if (offsets.get(k).isNull() || at > Instant.MAX.getEpochSecond() || (deltas[k] > 0 && at < epoch)) {
                continue;
            }
            Instant instant = Instant.ofEpochSecond(Math.max(at, Instant.MIN.getEpochSecond()));
            if (rules.getOffset(instant).getTotalSeconds() != offsets.get(k).asInt()) {
                return true;
            }
        }
        return false;
    }

    /**
     * The JDK's name for a region at {@code epoch}: "LMT" before its first change, else the JDK's short English name
     * for {@code daylight}, a "GMT+03:00" form written as the IANA data writes a nameless zone ("+03", "+0530").
     */
    static String jdkName(String id, ZoneRules rules, long epoch, boolean daylight, int offset) {
        List<ZoneOffsetTransition> transitions = rules.getTransitions();
        if (!transitions.isEmpty() && epoch < transitions.get(0).getInstant().getEpochSecond()) {
            return "LMT";
        }
        String name = java.util.TimeZone.getTimeZone(id).getDisplayName(daylight, java.util.TimeZone.SHORT, Locale.US);
        if (name.length() > 4 && name.startsWith("GMT") && (name.charAt(3) == '+' || name.charAt(3) == '-')) {
            int abs = Math.abs(offset);
            String numeric = (offset < 0 ? "-" : "+") + String.format(Locale.ROOT, "%02d", abs / 3600);
            return abs % 3600 / 60 == 0 ? numeric : numeric + String.format(Locale.ROOT, "%02d", abs % 3600 / 60);
        }
        return name;
    }

    static boolean usesAny(Format format, Set<String> letters) {
        return format.tokens().stream().anyMatch(letters::contains);
    }

    /** Every difference with its oracle input, one per line, for reading after a failed run. */
    static void writeMismatches(ParityRun run, List<DateCase> cases) throws IOException {
        Map<String, ObjectNode> inputs = new LinkedHashMap<>();
        cases.forEach(c -> inputs.put(c.id(), c.input()));
        StringBuilder out = new StringBuilder();
        for (ParityRun.Mismatch m : run.mismatches()) {
            out.append(m.caseId())
                    .append('\t')
                    .append(m.aspect())
                    .append("\twp=")
                    .append(m.wordpress())
                    .append("\tqw=")
                    .append(m.quarkword())
                    .append('\t')
                    .append(inputs.get(m.caseId()))
                    .append('\n');
        }
        Files.createDirectories(MISMATCHES.toAbsolutePath().getParent());
        Files.writeString(MISMATCHES, out, StandardCharsets.UTF_8);
    }

    // ---- families ----

    /** PHP's own format engine, in a region or at a fixed offset, mostly 1901 to 2100, sometimes anywhere. */
    static List<DateCase> phpDateCases() {
        Gen<DateCase> gen = random -> {
            Format format = formats().next(random);
            long ts = timestamp(random);
            boolean region = random.nextInt(3) > 0;
            SiteZone zone = region
                    ? SiteZone.of(ZoneId.of(pick(random, PHP_REGIONS)))
                    : SiteZone.of(offsets().next(random));
            ObjectNode in = NODES.objectNode()
                    .put("fn", "php_date")
                    .put("format", format.text())
                    .put("ts", ts)
                    .put("zone", zone.phpName());
            return new DateCase(zone.phpName(), in, "php_date", format, zone, ts, f -> PhpDate.format(f, ts, zone));
        };
        return numbered("php_date/", GeneratedCases.sample(gen, "20261207-php-date", PER_FAMILY));
    }

    static List<DateCase> wpDateCases() {
        Gen<DateCase> gen = random -> {
            Format format = formats().next(random);
            long ts = timestamp(random);
            String[] site = site(random);
            SiteZone zone = WpTimezone.resolve(site[0], site[1]);
            ObjectNode in = withSite(NODES.objectNode().put("fn", "wp_date"), site)
                    .put("format", format.text())
                    .put("ts", ts);
            return new DateCase(label(site), in, "wp_date", format, zone, ts, f -> WpDates.wpDate(f, ts, zone, EN));
        };
        return numbered("wp_date/", GeneratedCases.sample(gen, "20261207-wp-date", PER_FAMILY));
    }

    static List<DateCase> dateI18nCases() {
        Gen<DateCase> gen = random -> {
            String[] site = site(random);
            SiteZone zone = WpTimezone.resolve(site[0], site[1]);
            Format format = random.nextInt(20) == 0 ? Format.of("U") : formats().next(random);
            long ts = timestamp(random);
            boolean gmt = random.nextBoolean();
            return dateI18nCase(label(site), site, zone, format, ts, gmt);
        };
        return numbered("date_i18n/", GeneratedCases.sample(gen, "20261207-date-i18n", PER_FAMILY));
    }

    /** Timestamps whose UTC year has five to twelve digits: the texts PHP reads as other forms. */
    static List<DateCase> longYearCases() {
        Gen<DateCase> gen = random -> {
            String[] site = site(random);
            SiteZone zone = WpTimezone.resolve(site[0], site[1]);
            int digits = random.nextInt(5, 13);
            long low = digits == 5 ? YEAR_10000 : secondsOfYear((long) Math.pow(10, digits - 1));
            long high = digits == 12 ? Long.MAX_VALUE : secondsOfYear((long) Math.pow(10, digits)) - 1;
            long ts = random.nextLong(low, high) + (random.nextInt(50) == 0 ? high - low : 0);
            Format format =
                    random.nextBoolean() ? Format.of("c T I U") : formats().next(random);
            return dateI18nCase(label(site), site, zone, format, ts, random.nextBoolean());
        };
        return numbered("date_i18n-long-year/", GeneratedCases.sample(gen, "20261207-long-year", PER_FAMILY));
    }

    static long secondsOfYear(long year) {
        return PhpMoment.daysFromCivil(year, 1, 1) * 86_400L;
    }

    static DateCase dateI18nCase(String label, String[] site, SiteZone zone, Format format, long ts, boolean gmt) {
        ObjectNode in = withSite(NODES.objectNode().put("fn", "date_i18n"), site)
                .put("format", format.text())
                .put("ts", ts)
                .put("gmt", gmt);
        OptionalLong epoch = WpDates.dateI18nEpoch(ts, zone);
        Long probe = epoch.isPresent() ? epoch.getAsLong() : null;
        return new DateCase(label, in, "date_i18n", format, zone, probe, f -> WpDates.dateI18n(f, ts, gmt, zone, EN));
    }

    static List<DateCase> mysql2dateCases() {
        Gen<DateCase> gen = random -> {
            String[] site = site(random);
            SiteZone zone = WpTimezone.resolve(site[0], site[1]);
            int kind = random.nextInt(20);
            Format format = kind == 0
                    ? Format.of("G")
                    : kind == 1 ? Format.of("U") : formats().next(random);
            return mysql2dateCase(label(site), site, zone, format, storedDate(random), random.nextBoolean());
        };
        return numbered("mysql2date/", GeneratedCases.sample(gen, "20261207-mysql2date", PER_FAMILY));
    }

    static DateCase mysql2dateCase(
            String label, String[] site, SiteZone zone, Format format, String date, boolean translate) {
        ObjectNode in = withSite(NODES.objectNode().put("fn", "mysql2date"), site)
                .put("format", format.text())
                .put("date", date)
                .put("translate", translate);
        LocalDateText.Local local = date.isEmpty() || date.equals("0") ? null : LocalDateText.parse(date);
        Long probe = local == null ? null : WpDates.mysql2dateEpoch(local, zone);
        return new DateCase(
                label,
                in,
                "mysql2date",
                format,
                zone,
                probe,
                f -> WpDates.mysql2date(f, date, translate, zone, EN).orElse(FALSE));
    }

    /**
     * Local times around daylight-saving changes from 1971 to 2036 in every region, five per region: at the change, and 1 second, 30
     * minutes, 1 hour and 2 hours either side, read back by {@code mysql2date} and {@code date_i18n}.
     */
    static List<DateCase> daylightEdgeCases() {
        RandomGenerator random = Properties.random(Properties.seedOf("20261207-daylight-edges"));
        long[] deltas = {0, -1, 1, -1_800, 1_800, -3_600, 3_600, -7_200, 7_200};
        List<DateCase> cases = new ArrayList<>();
        Format mysqlFormat = Format.of("Y-m-d H:i:s T I c U");
        Format i18nFormat = Format.of("c T I");
        for (String region : PHP_REGIONS) {
            ZoneRules rules = ZoneId.of(region).getRules();
            List<ZoneOffsetTransition> changes = new ArrayList<>();
            Instant t = Instant.ofEpochSecond(31_536_000L);
            for (ZoneOffsetTransition next = rules.nextTransition(t);
                    next != null && next.getInstant().getEpochSecond() < 2_114_380_800L;
                    next = rules.nextTransition(next.getInstant())) {
                changes.add(next);
            }
            if (changes.isEmpty()) {
                continue;
            }
            String[] site = {region, "0"};
            SiteZone zone = WpTimezone.resolve(region, "0");
            for (int k = 0; k < 5; k++) {
                ZoneOffsetTransition change = changes.get(random.nextInt(changes.size()));
                LocalDateTime local = change.getDateTimeBefore().plusSeconds(deltas[random.nextInt(deltas.length)]);
                String date = local.toLocalDate() + " " + local.toLocalTime().withNano(0);
                if (date.length() == 16) {
                    date += ":00";
                }
                DateCase c = random.nextBoolean()
                        ? mysql2dateCase(region, site, zone, mysqlFormat, date, random.nextBoolean())
                        : dateI18nCase(region, site, zone, i18nFormat, local.toEpochSecond(ZoneOffset.UTC), false);
                cases.add(c);
            }
        }
        return numbered("daylight-edge/", cases);
    }

    static List<DateCase> humanTimeDiffCases() {
        long[] scales = {60, 3_600, 86_400, 604_800, 2_592_000, 31_536_000, 31_536_000L * 100, Long.MAX_VALUE / 2};
        Gen<DateCase> gen = random -> {
            long from = random.nextLong(-(1L << 40), 1L << 40);
            long scale = scales[random.nextInt(scales.length)];
            long delta = random.nextLong(0, scale * 2 + 1) * (random.nextBoolean() ? 1 : -1);
            long to = from + delta;
            if (to == 0) {
                to = 1; // WordPress reads 0 as the current time
            }
            long end = to;
            ObjectNode in = NODES.objectNode()
                    .put("fn", "human_time_diff")
                    .put("from", from)
                    .put("to", end);
            return new DateCase("-", in, "human_time_diff", null, null, null, f -> HumanTimeDiff.between(from, end));
        };
        return numbered("human_time_diff/", GeneratedCases.sample(gen, "20261207-human-time-diff", PER_FAMILY));
    }

    /** Every region at two instants of 2000 to 2100, then generated option pairs of every kind. */
    static List<DateCase> timezoneCases() {
        List<DateCase> cases = new ArrayList<>();
        RandomGenerator random = Properties.random(Properties.seedOf("20261207-regions"));
        for (String region : REGIONS) {
            for (int k = 0; k < 2; k++) {
                long ts = random.nextLong(946_684_800L, LAST + 1);
                cases.add(zoneCase("tz-region/" + region + "/" + k, region, "0", ts));
            }
        }
        Gen<DateCase> gen = random2 -> {
            String[] site = timezoneOptions(random2);
            return zoneCase(site[2], site[0], site[1], timestamp(random2));
        };
        List<DateCase> generated = GeneratedCases.sample(gen, "20261207-timezone", PER_FAMILY);
        for (int i = 0; i < generated.size(); i++) {
            DateCase c = generated.get(i);
            cases.add(
                    new DateCase(c.id() + "/" + i, c.input(), c.aspect(), c.format(), c.zone(), c.probe(), c.answer()));
        }
        return cases;
    }

    static final Format ZONE_FORMAT = Format.of("P Z|e|T|I|p");

    static DateCase zoneCase(String id, String timezoneString, String gmtOffset, long ts) {
        ObjectNode in = NODES.objectNode().put("fn", "zone_letters").put("ts", ts);
        in.put("timezone_string", timezoneString).put("gmt_offset", gmtOffset);
        SiteZone zone = WpTimezone.resolve(timezoneString, gmtOffset);
        String string = WpTimezone.timezoneString(timezoneString, gmtOffset);
        return new DateCase(id, in, "zone", ZONE_FORMAT, zone, ts, f -> PhpDate.format(f, ts, zone) + " / " + string);
    }

    /**
     * {@code strtotime} on generated date-time texts: ISO, MySQL-style and basic forms with random fields (out-of-range
     * days, months, hours and seconds that roll over among them), fractions, zones and white space; {@code @} times;
     * and junk: a field beyond what PHP rolls, or a character PHP never reads inserted anywhere. Relative words, zone
     * abbreviations and the other forms README D13 names are never generated.
     */
    static List<DateCase> strtotimeCases() {
        Gen<DateCase> gen = random -> {
            String text = switch (random.nextInt(10)) {
                case 0, 1 -> unixTimeText(random);
                case 2, 3 -> junkDateText(random);
                default -> dateTimeText(random, false);
            };
            return strtotimeCase("-", text);
        };
        return numbered("strtotime/", GeneratedCases.sample(gen, "20261210-strtotime", PER_FAMILY + 400));
    }

    static DateCase strtotimeCase(String id, String text) {
        ObjectNode in = NODES.objectNode().put("fn", "strtotime").put("text", text);
        return new DateCase(id, in, "strtotime", null, null, null, f -> {
            OptionalLong parsed = StrToTime.parse(text);
            return parsed.isPresent() ? Long.toString(parsed.getAsLong()) : FALSE;
        });
    }

    /** Characters PHP's date parser never reads, wherever they stand. */
    static final String UNREAD = "!\"#$%&'*;<=>?[\\]^_`{|}~";

    static final List<String> PADS = List.of("", "", "", " ", "  ", "\t", "\n", "\r", "\u000b", "\f", " \t");

    /** A text {@link StrToTime} reads, or with {@code outOfRange} one field beyond what PHP rolls over. */
    static String dateTimeText(RandomGenerator random, boolean outOfRange) {
        int year = random.nextInt(4) == 0 ? random.nextInt(0, 10_000) : random.nextInt(1900, 2101);
        int month = random.nextInt(8) == 0 ? random.nextInt(0, 13) : random.nextInt(1, 13);
        int day = random.nextInt(6) == 0 ? random.nextInt(0, 32) : random.nextInt(1, 29);
        int hour = random.nextInt(8) == 0 ? 24 : random.nextInt(0, 24);
        int minute = random.nextInt(0, 60);
        int second = random.nextInt(10) == 0 ? 60 : random.nextInt(0, 60);
        boolean basic = random.nextInt(5) == 0;
        // PHP reads a basic date whose month is beyond 12 as other forms, so the basic form never gets one
        int field = outOfRange ? (basic ? random.nextInt(1, 4) : random.nextInt(5)) : -1;
        switch (field) {
            case 0 -> month = random.nextInt(13, 100);
            case 1 -> day = random.nextInt(32, 100);
            case 2 -> hour = random.nextInt(25, 100);
            case 3 -> second = random.nextInt(61, 100);
            case 4 -> minute = random.nextInt(60, 100);
            default -> {}
        }
        StringBuilder text = new StringBuilder(pick(random, PADS));
        boolean withTime;
        if (basic) {
            text.append(String.format(Locale.ROOT, "%04d%02d%02d", year, month, day))
                    .append(random.nextBoolean() ? 'T' : 't')
                    .append(String.format(Locale.ROOT, "%02d%02d", hour, minute));
            if (field == 3 || random.nextInt(4) > 0) {
                text.append(String.format(Locale.ROOT, "%02d", second));
            }
            withTime = true;
        } else {
            text.append(String.format(Locale.ROOT, "%04d-%02d-%02d", year, month, day));
            withTime = field >= 2 || random.nextInt(5) > 0;
            if (withTime) {
                text.append(pick(random, List.of("T", "T", "t", " ", " ", "  ", "\t")))
                        .append(String.format(Locale.ROOT, "%02d:%02d", hour, minute));
                if (field == 3 || random.nextInt(4) > 0) {
                    text.append(String.format(Locale.ROOT, ":%02d", second));
                    if (random.nextInt(4) == 0) {
                        text.append('.').append(Gens.strings("0123456789", 0, 9).next(random));
                    }
                }
            }
        }
        if (random.nextInt(3) > 0) {
            text.append(pick(random, List.of("", "", " ", "  ", "\t"))).append(zoneText(random));
        }
        return text.append(pick(random, PADS)).toString();
    }

    /** {@code Z}, {@code z} or an offset of at most 24 hours in each form {@link StrToTime} reads. */
    static String zoneText(RandomGenerator random) {
        int kind = random.nextInt(7);
        if (kind == 0) {
            return random.nextBoolean() ? "Z" : "z";
        }
        String sign = random.nextBoolean() ? "+" : "-";
        int hours = random.nextInt(6) == 0 ? random.nextInt(13, 25) : random.nextInt(0, 15);
        int minutes = random.nextInt(3) == 0 ? random.nextInt(0, 60) : 15 * random.nextInt(4);
        return sign
                + switch (kind) {
                    case 1 -> Integer.toString(hours % 10);
                    case 2 -> String.format(Locale.ROOT, "%02d", hours);
                    case 3 -> String.format(Locale.ROOT, "%02d%02d", hours, minutes);
                    case 4 -> String.format(Locale.ROOT, "%d:%02d", hours % 10, minutes);
                    default -> String.format(Locale.ROOT, "%02d:%02d", hours, minutes);
                };
    }

    /** {@code @} and an integer, negative or not, sometimes with one to six fraction digits. */
    static String unixTimeText(RandomGenerator random) {
        long seconds = switch (random.nextInt(4)) {
            case 0 -> random.nextLong(-100, 100);
            case 1 -> random.nextLong(Long.MIN_VALUE + 1, Long.MAX_VALUE);
            default -> random.nextLong(-5_000_000_000L, 5_000_000_000L);
        };
        StringBuilder text = new StringBuilder(pick(random, PADS)).append('@').append(seconds);
        if (random.nextInt(3) == 0) {
            text.append('.').append(Gens.strings("0123456789", 1, 6).next(random));
        }
        return text.append(pick(random, PADS)).toString();
    }

    /** A text PHP refuses: a field beyond its roll-over, or a character it never reads inserted anywhere. */
    static String junkDateText(RandomGenerator random) {
        if (random.nextBoolean()) {
            return dateTimeText(random, true);
        }
        String text = random.nextInt(4) == 0 ? unixTimeText(random) : dateTimeText(random, false);
        int at = random.nextInt(0, text.length() + 1);
        char junk = UNREAD.charAt(random.nextInt(UNREAD.length()));
        return text.substring(0, at) + junk + text.substring(at);
    }

    /** The cases behind the README's differences that generated inputs avoid. */
    static List<DateCase> handCases() {
        List<DateCase> cases = new ArrayList<>();
        String[] parisSite = {"Europe/Paris", "0"};
        SiteZone paris = WpTimezone.resolve("Europe/Paris", "0");
        for (String format : List.of("Y\\", "F j, Y \\", "\\")) {
            Format f = Format.of(format);
            int n = format.length();
            cases.add(dateI18nCase("trailing-backslash/" + n, parisSite, paris, f, 1_772_600_767L, false));
            cases.add(mysql2dateCase("trailing-backslash/" + n, parisSite, paris, f, "2026-03-04 05:06:07", true));
            ObjectNode in = withSite(NODES.objectNode().put("fn", "wp_date"), parisSite)
                    .put("format", format)
                    .put("ts", 1_772_600_767L);
            cases.add(new DateCase(
                    "trailing-backslash/" + n,
                    in,
                    "wp_date",
                    f,
                    paris,
                    1_772_600_767L,
                    g -> WpDates.wpDate(g, 1_772_600_767L, paris, EN)));
        }
        long[] far = {YEAR_10000, 300_000_000_000L, Long.MAX_VALUE, -377_705_116_801L, Long.MIN_VALUE};
        for (long ts : far) {
            cases.add(dateI18nCase("far", parisSite, paris, Format.of("Y-m-d H:i:s c T"), ts, false));
        }
        List<String> otherForms = List.of(
                "2026/01/01 00:00:00",
                "2026-01-01 00:00:00 UTC",
                "2026-01-01 00:00:00+05:00",
                "-10000-01-01 00:00:00",
                "2026-001-01",
                "1 January 2026");
        for (String date : otherForms) {
            cases.add(mysql2dateCase("other-form", parisSite, paris, Format.of("Y-m-d H:i:s"), date, true));
        }
        for (String name : List.of("GMT+0", "GMT-0", "ROC", "Factory", "GMT+5", "+05:60", "+05:30:60")) {
            cases.add(zoneCase("tz-php-only/" + name, name, "2", 1_782_864_000L));
        }
        for (String offset : List.of("+19:00", "-18:30", "+99:59")) {
            cases.add(zoneCase("tz-far/" + offset, offset, "2", 1_782_864_000L));
        }
        List<String> junk = List.of("UTC+3", "Europe/Paris ", "\nEurope/Paris", "Not/AZone", "05:00", "Europe/Paris)");
        for (String name : junk) {
            cases.add(zoneCase("tz-junk/" + name.strip(), name, "-3", 1_782_864_000L));
        }
        List<String> leftToPhp = List.of(
                "tomorrow",
                "+1 day",
                "2026-03-04 05:06:07 CET",
                "2026-03-04 05:06:07EST",
                "2026-03-04 05:06:07 GMT+2",
                "2026-3-4",
                "2026-03-04 5:06:07",
                "20260304",
                "19479224T2440+08",
                "@" + "0".repeat(24) + "5",
                "@-" + "0".repeat(24) + "5.5",
                "2026-03-04T05",
                "99999-01-01",
                "2026-03-04\u00a0",
                "2026-03-04T05:06:07.000000000000000000000000000000000000000000000000");
        for (String text : leftToPhp) {
            cases.add(strtotimeCase("strtotime-left-to-php", text));
        }
        return numbered("hand/", cases);
    }

    // ---- generators ----

    /** Mostly 1901 to 2100; one in ten anywhere in PHP's 64-bit range, some at its very ends. */
    static long timestamp(RandomGenerator random) {
        int kind = random.nextInt(40);
        if (kind == 0) {
            return random.nextBoolean()
                    ? Long.MAX_VALUE - random.nextLong(0, 200_000)
                    : Long.MIN_VALUE + random.nextLong(0, 200_000);
        }
        if (kind < 4) {
            return random.nextLong();
        }
        if (kind < 6) {
            return random.nextLong(-62_200_000_000L, FIRST); // year 0 to 1900, the local-mean-time eras
        }
        return random.nextLong(FIRST, LAST + 1);
    }

    static Gen<Format> formats() {
        return random -> {
            int length = random.nextInt(13);
            List<String> tokens = new ArrayList<>(length);
            for (int i = 0; i < length; i++) {
                int kind = random.nextInt(20);
                if (kind < 12) {
                    tokens.add(String.valueOf(LETTERS.charAt(random.nextInt(LETTERS.length()))));
                } else if (kind < 16) {
                    tokens.add(String.valueOf(OTHERS.charAt(random.nextInt(OTHERS.length()))));
                } else if (kind < 19) {
                    String all = LETTERS + OTHERS + "\\";
                    tokens.add("\\" + all.charAt(random.nextInt(all.length())));
                } else {
                    tokens.add(pick(random, WIDE));
                }
            }
            return new Format(tokens);
        };
    }

    /** Fixed offsets PHP and Java both hold: whole minutes up to 18 hours, mostly quarter hours. */
    static Gen<ZoneOffset> offsets() {
        return random -> {
            int minutes = random.nextInt(4) == 0
                    ? random.nextInt(-18 * 60, 18 * 60 + 1)
                    : random.nextInt(-12 * 4, 14 * 4 + 1) * 15;
            return ZoneOffset.ofTotalSeconds(minutes * 60);
        };
    }

    /** The site options of a generated case: a region, an abbreviation, or an offset in hours. */
    static String[] site(RandomGenerator random) {
        int kind = random.nextInt(10);
        if (kind < 6) {
            return new String[] {pick(random, PHP_REGIONS), "0"};
        }
        if (kind == 6) {
            return new String[] {pick(random, ABBREVIATIONS), "0"};
        }
        String[] offsets = {"0", "1", "-5", "5.5", "5.75", "-3.5", "12.75", "14", "-12", "8", "-0.5", "9.5"};
        if (random.nextInt(4) == 0) {
            int quarter = random.nextInt(-12 * 4, 14 * 4 + 1);
            return new String[] {"", Double.toString(quarter / 4.0)};
        }
        return new String[] {random.nextBoolean() ? "" : "0", pick(random, List.of(offsets))};
    }

    /** The zone part of a case id. */
    static String label(String[] site) {
        return site[0].isEmpty() || site[0].equals("0") ? "gmt_offset " + site[1] : site[0];
    }

    /** {timezone_string, gmt_offset, case id prefix}: names of every kind, decorated as PHP allows, and offsets. */
    static String[] timezoneOptions(RandomGenerator random) {
        String offset = switch (random.nextInt(6)) {
            case 0 -> "";
            case 1 -> Integer.toString(random.nextInt(-12, 15));
            case 2 -> Double.toString(random.nextInt(-48, 57) / 4.0);
            case 3 -> String.format(Locale.ROOT, "%.3f", random.nextDouble(-18, 18));
            case 4 -> pick(random, List.of(" 5", "5abc", "+5", ".5", "-.5", "1e1", "abc", "5.", "-0"));
            default -> Integer.toString(random.nextInt(-99, 100));
        };
        String name = switch (random.nextInt(9)) {
            case 0, 1 -> "";
            case 2 -> "0";
            case 3, 4 -> pick(random, PHP_REGIONS);
            case 5 -> mixedCase(random, pick(random, PHP_REGIONS));
            case 6 -> mixedCase(random, pick(random, ABBREVIATIONS));
            case 7 -> offsetName(random);
            default -> pick(random, List.of("UTC+3", "Not/AZone", "Europe/Paris ", "EST)", "+5:30:15"));
        };
        if (!name.isEmpty() && !name.equals("0") && random.nextInt(4) == 0) {
            String prefix = pick(random, List.of(" ", "\t", "(", "( ", " (", "(("));
            name = prefix + name + (prefix.contains("(") && random.nextBoolean() ? ")" : "");
        }
        String id = "tz/" + (name.isEmpty() || name.equals("0") ? "gmt_offset " + offset : name);
        if (WpTimezone.named(name) == null && farOffset(offset)) {
            id = "tz-far/" + offset;
        }
        return new String[] {name, offset, id};
    }

    /** A gmt_offset beyond the 18 hours Java holds. */
    static boolean farOffset(String offset) {
        double hours = PhpNumbers.leadingFloat(offset).orElse(0);
        long whole = (long) hours;
        long seconds = Math.abs(whole) * 3600 + (long) Math.abs((hours - whole) * 60) * 60;
        return Math.abs(hours) < 1e6 && seconds > 18 * 3600;
    }

    static String mixedCase(RandomGenerator random, String name) {
        StringBuilder out = new StringBuilder(name.length());
        for (char c : name.toCharArray()) {
            out.append(random.nextBoolean() ? Character.toLowerCase(c) : Character.toUpperCase(c));
        }
        return out.toString();
    }

    /** An offset written in one of the forms PHP reads, within 18 hours. */
    static String offsetName(RandomGenerator random) {
        int seconds = random.nextInt(-18 * 3600, 18 * 3600 + 1);
        int abs = Math.abs(seconds);
        String sign = seconds < 0 ? "-" : "+";
        int h = abs / 3600;
        int m = abs % 3600 / 60;
        int s = abs % 60;
        return switch (random.nextInt(6)) {
            case 0 -> String.format(Locale.ROOT, "%s%02d:%02d", sign, h, m);
            case 1 -> String.format(Locale.ROOT, "%s%02d%02d", sign, h, m);
            case 2 -> String.format(Locale.ROOT, "%s%02d:%02d:%02d", sign, h, m, s);
            case 3 -> String.format(Locale.ROOT, "%s%02d%02d%02d", sign, h, m, s);
            case 4 -> String.format(Locale.ROOT, "%s%d:%d", sign, h, m);
            default -> sign + h;
        };
    }

    /** Stored dates: WordPress's shape with odd field values, and the empty and zero dates. */
    static String storedDate(RandomGenerator random) {
        int kind = random.nextInt(20);
        if (kind == 0) {
            return pick(random, List.of("", "0", "0000-00-00 00:00:00", "0000-00-00", "abc", "2026-13-01 00:00:00"));
        }
        int year = kind < 15 ? random.nextInt(1900, 2101) : random.nextInt(0, 10_000);
        int month = random.nextInt(8) == 0 ? random.nextInt(0, 14) : random.nextInt(1, 13);
        int day = random.nextInt(8) == 0 ? random.nextInt(0, 33) : random.nextInt(1, 29);
        int hour = random.nextInt(8) == 0 ? random.nextInt(0, 26) : random.nextInt(0, 24);
        int minute = random.nextInt(10) == 0 ? random.nextInt(0, 61) : random.nextInt(0, 60);
        int second = random.nextInt(10) == 0 ? random.nextInt(0, 62) : random.nextInt(0, 60);
        String date = String.format(Locale.ROOT, "%04d-%02d-%02d", year, month, day);
        return switch (random.nextInt(10)) {
            case 0 -> date;
            case 1 -> date + String.format(Locale.ROOT, " %02d:%02d", hour, minute);
            case 2 -> date + String.format(Locale.ROOT, "T%02d:%02d:%02d", hour, minute, second);
            case 3 -> String.format(Locale.ROOT, "%04d-%d-%d %d:%02d:%02d", year, month, day, hour, minute, second);
            case 4 -> " " + date + String.format(Locale.ROOT, " %02d:%02d:%02d ", hour, minute, second);
            case 5 ->
                date
                        + String.format(
                                Locale.ROOT,
                                " %02d:%02d:%02d.%06d",
                                hour,
                                minute,
                                second,
                                random.nextInt(0, 1_000_000));
            default -> date + String.format(Locale.ROOT, " %02d:%02d:%02d", hour, minute, second);
        };
    }

    // ---- values ----

    /** WordPress's value as text: a string as it is, an integer as digits, false as {@link #FALSE}. */
    static String value(JsonNode out) {
        if (out.has("letters")) {
            return value(out.get("letters")) + " / " + value(out.get("string"));
        }
        if (out.has("fatal")) {
            return FATAL;
        }
        return text(out.get("value"));
    }

    static String text(JsonNode v) {
        if (v.has("value")) {
            return text(v.get("value"));
        }
        return switch (v.get("t").asText()) {
            case "string" -> new String(Base64.getDecoder().decode(v.get("b64").asText()), StandardCharsets.UTF_8);
            case "int" -> v.get("v").asText();
            case "bool" -> v.get("v").booleanValue() ? "<true>" : FALSE;
            default -> "<" + v.get("t").asText() + ">";
        };
    }

    static ObjectNode withSite(ObjectNode in, String[] site) {
        return in.put("timezone_string", site[0]).put("gmt_offset", site[1]);
    }

    /** Ids: {@code prefix}, the case's zone, then its number. */
    static List<DateCase> numbered(String prefix, List<DateCase> cases) {
        List<DateCase> out = new ArrayList<>(cases.size());
        for (int i = 0; i < cases.size(); i++) {
            DateCase c = cases.get(i);
            out.add(new DateCase(
                    prefix + c.id() + "/" + i, c.input(), c.aspect(), c.format(), c.zone(), c.probe(), c.answer()));
        }
        return out;
    }

    static <T> T pick(RandomGenerator random, List<T> values) {
        return values.get(random.nextInt(values.size()));
    }
}
