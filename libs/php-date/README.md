# quarkword-lib-php-date

PHP's `date()` format language and WordPress's date functions for plain Java: `wp_date`, `date_i18n`,
`mysql2date`, `human_time_diff` and the site time zone (`wp_timezone_string`, `wp_timezone`), with the output of
PHP 8.4 and WordPress 7.1.3. Month, weekday and meridiem names come from a `DateLocale`; 1.0 ships en_US, the names
WordPress uses without a translation. Immutable, thread-safe, no regular expressions, no dependencies beyond the JDK.

## Coordinates

```xml
<dependencyManagement>
  <dependencies>
    <dependency>
      <groupId>org.quarkword</groupId>
      <artifactId>quarkword-bom</artifactId>
      <version>${quarkword.version}</version>
      <type>pom</type>
      <scope>import</scope>
    </dependency>
  </dependencies>
</dependencyManagement>

<dependency>
  <groupId>org.quarkword.lib</groupId>
  <artifactId>quarkword-lib-php-date</artifactId>
</dependency>
```

## Usage

```java
import java.time.Instant;
import org.quarkword.lib.phpdate.*;

SiteZone site = WpTimezone.resolve("Europe/Paris", "0");    // the options timezone_string and gmt_offset
String zoneText = WpTimezone.timezoneString("", "5.5");     // "+05:30", as wp_timezone_string() writes it
DateLocale names = DateLocale.enUs();

long posted = Instant.parse("2026-03-04T04:06:07Z").getEpochSecond();
WpDates.wpDate("F j, Y", posted, site, names);              // "March 4, 2026"
WpDates.wpDate("c", posted, site, names);                   // "2026-03-04T05:06:07+01:00"
PhpDate.format("D, d M Y H:i:s O", posted, site);           // PHP's date(), English names

WpDates.mysql2date("F j, Y", "2026-03-04 05:06:07", true, site, names);   // Optional["March 4, 2026"]
WpDates.mysql2date("F j, Y", "", true, site, names);                      // Optional.empty(): WordPress's false
WpDates.dateI18n("Y-m-d H:i", 1_772_600_767L, false, site, names);       // "2026-03-04 05:06"

HumanTimeDiff.between(0, 5_400);                            // "2 hours"

StrToTime.parse("2020-05-06T07:08:09+02:00");               // OptionalLong[1588741689], PHP's strtotime in UTC
StrToTime.parse("tomorrow");                                // OptionalLong.empty(): relative forms are not read
```

`WpTimezone.of` gives the same zone as a plain `ZoneId`, and every function also takes a `ZoneId`. A `SiteZone` also
carries what PHP prints for the zone: the name as it was given, an abbreviation (`EST`) or a fixed offset
(`+05:30:15`). `HumanTimeDiff.between` takes both times; WordPress's `human_time_diff($from)` uses the current time
when `to` is omitted or 0, so pass the current time.

`StrToTime.parse` is PHP's `strtotime` for the date-time texts WordPress's blocks write and read, in WordPress's
default zone UTC: ISO 8601 date-times (`T`, `t` or spaces between date and time, seconds and a fraction optional), the
basic form `20260304T050607`, a date alone, each with an optional `Z` or offset, and `@<seconds>`. Months 0–12,
days 0–31, hours 0–24, minutes 0–59 and seconds 0–60 are accepted and roll over as PHP rolls them (`2026-02-30` is
March 2, month 0 is December of the year before, hour 24 the next midnight, second 60 the next minute); a field beyond
these gives no time. Every other text, and text longer than 64 characters, gives `OptionalLong.empty()`, PHP's `false`.

## Format letters

`PhpDate.format` knows every letter of PHP 8.4: `d D j l N S w z W F m M n t L o X x Y y a A B g G h H i s u v e I O
P p T Z c r U`. A backslash prints the next character as it is; other characters are copied. Every 64-bit Unix time is
formatted as PHP formats it: years before 1 and after 9999 (`Y` "-0002", `c` "-002-12-31T…", `X` "+10000"), up to
the years about 292 billion away at both ends, where the local time wraps around as PHP's 64-bit arithmetic does.
Times beyond the years Java holds are computed in whole 400-year Gregorian cycles. Far in the future a zone follows
its last rules as PHP evaluates them: PHP picks the day of a rule such as "last Sunday of March" by the weekdays of the
year cut to 32 bits, so beyond year 2,147,483,647 its changes fall on other weekdays, and the library places them
there too. `L` likewise tests the year cut to 32 bits, as PHP does.

The zone letters print as PHP prints the zone's kind:
- a region (`Europe/Paris`): `e` is the name as given, `T` is `LMT` before the zone's first change and otherwise the
  abbreviation Java knows;
- an abbreviation (`EST`, `edt`): `e` and `T` are the abbreviation in upper case, and `I` is its daylight-saving flag;
- a fixed offset: `e` is "+05:30" (with seconds when it has them), and `T` is "GMT+0530".

`p` prints `Z` for a zero fixed offset and for the abbreviations `UTC` and `Z`, and the offset otherwise (`WET` prints
"+00:00").

`WpDates.wpDate` is `wp_date`: the letters `D l F M a A` take their names from the locale, and every `r` that does not
directly follow a backslash is first written as `D, d M Y H:i:s O`, as WordPress does.

`dateI18n` keeps WordPress's "timestamp plus offset" contract:
- the format `U` returns the timestamp as given;
- anything else is written as a UTC date-time text and read back as a local date-time of the site zone, as
  WordPress does.

For a year of five or more digits PHP's parser reads that text as other forms:
- for the largest timestamp, `292277026596-12-04 15:30:07` becomes 6596-12-04 15:30:07;
- some of these texts carry a zone offset of their own;
- some fail.

The library reads them the same way (`LongYearText` describes the rule).

`mysql2date` reads WordPress's stored `Y-m-d H:i:s` local dates with PHP's overflow: `0000-00-00 00:00:00` is
November 30, -0001 (and `T` is `LMT` there). It returns `Optional.empty()` where WordPress returns false. The formats
`G` and `U` give WordPress's Unix time plus the zone offset.

A local time in the hour repeated at a daylight-saving change takes the offset PHP picks: the earlier one in zones
west of UTC, the later one east of it. A skipped local time moves forward by the gap.

Month genitives (`DateLocale.monthGenitive`) are for locales that decline month names; en_US does not, and the
declension rules come with the first locale that needs them.

## Performance and safety

Every function reads its input once, in time linear in its length, and allocates in proportion to its output. Zone
names, offset numbers and `strtotime` texts longer than 64 characters are not read. `HostileDateTest` bounds
time and allocation for:
- megabyte formats, including zone letters in a long region id;
- runs of backslashes;
- the extreme timestamps;
- hostile stored dates and zone options.

## Differences from WordPress

`src/test/resources/wp-parity-skip.txt` lists each row, and `KnownDifferenceLabelsTest` checks that the two list the
same rows. The `wp-parity` profile checks each row in one of three ways:
- by an entry that covers the cases showing it;
- by comparing with WordPress's own value for the input it fails on, taken as absent (rows D1, D4 and D5);
- from the zone data at run time (rows D7, D8 and D9).

| Label | QuarkWord | WordPress | Reason |
|---|---|---|---|
| D1 | a `timezone_string` PHP cannot read (trailing white space, `UTC+3`, `Europe/Paris)`, a line feed before the name, `+5:30:15`) counts as absent: `gmt_offset` is used | fails with `DateInvalidTimeZoneException` | a fatal error renders as an absent value |
| D2 | (no longer a difference: abbreviations print `e`, `T`, `I` and `p` as PHP prints them) | | |
| D3 | offsets beyond 18 hours (from `gmt_offset` or a name such as `+19:00`), offsets whose minutes or seconds overflow (`+05:60`), and the names only PHP reads (`GMT+5`, `GMT+0`, `GMT-0`, `ROC`, `Factory`) fall back: to UTC for `gmt_offset`, to `gmt_offset` for a name | prints offsets up to 99:59, misreads 100 hours and more, reads those names | `java.time` holds offsets up to 18 hours and has no such names |
| D4 | a format that ends in a single backslash prints nothing for it (`wpDate`, `dateI18n`, `mysql2date` with translation) | warns and prints a NUL character | a warning renders as an absent value; `PhpDate.format` prints the NUL as PHP's `date()` does |
| D5 | `dateI18n` returns `""` where PHP's parser cannot read back the text of a five-or-more-digit year (`10000-01-01 00:00:00` reads as two times) | fails with an `Error` | a fatal error renders as an absent value |
| D6 | (no longer a difference: a zone name prints `e` as it was given) | | |
| D7 | where PHP's zone data and the JDK's disagree, the JDK's offsets are used. Today this means the years before 1970 of zones the IANA data merged into another (`Africa/Libreville`, `Asia/Aden`, `America/Nassau`, …), including their local-mean-time eras, the zero date and the years before the JDK's range (where the JDK has the zone's first offset). It also means any zone whose rules changed in one copy of the data but not the other | the host's zone data | a Java library reads the JDK's zone data. The parity run finds these zones at run time and reports their count, only where the JDK has data for the instant; after the JDK's range every offset is compared exactly |
| D8 | `T` for a region is `LMT` before the zone's first change in the JDK's data, otherwise the JDK's short English name, or the offset (`+03`, `+0530`) when the JDK has none. This differs from the IANA abbreviation in many zones' historical periods (`PMT`, `WET` in 1911 Paris, `MSD` in Moscow 1981–2010, `BST` in London 1971, …) and in a few zones today (`America/Adak` HAST, `Asia/Colombo` IST, `Europe/Minsk` MSK, …). `p` follows `T` for the UTC zones | prints the IANA abbreviation | the JDK's zone data carries no abbreviations. The parity run computes the JDK's name itself and accepts PHP's only where the library prints exactly that name |
| D9 | `I` follows the JDK's data for the zones whose IANA rules count daylight saving as negative (`Europe/Dublin`, `Eire`, `Africa/Casablanca`, `Africa/Windhoek`) | prints the IANA flag, the reverse | the JDK's data reverses those rules |
| D10 | `mysql2date` reads only the stored shape `[sign]YYYY-M-D[( \|T)H:I[:S[.fraction]]]` with white space around; other text gives `Optional.empty()` | reads everything PHP's date parser reads (`2026/01/01`, time zone suffixes, five-digit years, relative dates) | WordPress stores only that shape; a full PHP date parser is out of scope |
| D11 | `HumanTimeDiff.between` takes both times explicitly | reads a `to` of 0 as the current time | no clock inside the library |
| D12 | a `gmt_offset` whose number is longer than 64 characters counts as no number | reads it | bounded parsing of option text |
| D13 | `StrToTime.parse` reads only the ISO 8601, basic and `@` forms its Javadoc lists, with two-digit fields (four-digit years), offsets with hours 0–24 and minutes 0–59, and ASCII white space around the text; other text gives `OptionalLong.empty()`: relative forms (`tomorrow`, `+1 day`, `now`), zone abbreviations (`CET`, `EST`, `GMT+2`), one-digit fields (`2026-3-4`, `5:06:07`), a basic date alone (`20260304`), a basic date whose month is beyond 12 (`19479224T2440`, which PHP reads as other fields), an hour alone (`2026-03-04T05`), five-digit years, other white space (a no-break space), short or signed years (`26-03-04`, `-2026-03-04`, `+2026-03-04`), offsets beyond ±24:59, with three digits or with seconds (`+25`, `+123`, `+1:5`, `+01:00:00`), NUL or line breaks inside or after the text, the 14-digit form `20260304050607`, a fraction after the minutes, a zone after an `@` time, an `@` time with more than 24 digits (PHP reads only 24), a fractional `@` time below the 64-bit range, and text longer than 64 characters | reads all of these (`tomorrow` is the next midnight by the clock) | WordPress's blocks write ISO 8601 date-times; a full PHP date parser is out of scope, and the length bound keeps parsing cheap |

## Parity testing

`mvn verify -Pwp-parity` needs `php` 8.4 and network. It downloads the pinned WordPress 7.1.3 files into
`.cache/wp-source/` and compares:
- `PhpDate.format` with PHP's `DateTime::format`;
- `wpDate`, `dateI18n`, `mysql2date`, `HumanTimeDiff.between` and `WpTimezone` with WordPress's functions;
- `StrToTime.parse` with PHP's `strtotime` in UTC.

The cases are at least 2,000 generated per function, plus the cases behind the differences above:
- formats from every letter, `T` and `I` included, with escapes and multibyte text;
- instants mostly from 1901 to 2100, some anywhere in the 64-bit range and at its ends;
- every IANA region, fixed offsets, and abbreviations;
- zone names in mixed case and with the leading characters PHP skips;
- odd stored dates;
- local times around daylight-saving changes in every region;
- `date_i18n` timestamps whose years have five to twelve digits;
- date-time texts in every form `StrToTime` reads, with fields that roll over, and junk PHP refuses.

Each case id names its zone. Where PHP's zone data and the JDK's disagree at a case's instant, the run decides from
the data, prints the counts and zones, and never hides a passing comparison:
- if the offsets disagree, the case is not compared (D7);
- if only the abbreviation or the daylight flag disagrees, the data's value is used for those letters and the rest
  is compared (D8, D9).

See `testing/wp-oracle`.

## Source policy

WordPress PHP is run as a test oracle and was never copied into this library; the behaviour comes from documented
behaviour and recorded runs.

## Licence

Apache License 2.0.
