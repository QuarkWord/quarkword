package org.quarkword.importwxr.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.quarkword.importwxr.runtime.ItemDates.Kind;

/**
 * The date texts of an item. Which texts are dates follows WordPress's recorded import of the same texts: it stored
 * the dates given here, dated the items without a date at the import's time, and failed the items whose text is no
 * date.
 */
class ItemDatesTest {

    @Test
    void theFormAnExportWrites() {
        assertThat(ItemDates.parse("2020-01-02 03:04:05"))
                .isEqualTo(new ItemDates.Parsed(Kind.GIVEN, LocalDateTime.of(2020, 1, 2, 3, 4, 5)));
        assertThat(ItemDates.parse("9999-12-31 23:59:59").at()).isEqualTo(LocalDateTime.of(9999, 12, 31, 23, 59, 59));
        assertThat(ItemDates.parse("2020-02-29 00:00:00").given()).isTrue();
        // WordPress stores these years; the posts module decides what a post may be dated
        assertThat(ItemDates.parse("1000-01-01 00:00:00").at()).isEqualTo(LocalDateTime.of(1000, 1, 1, 0, 0));
        assertThat(ItemDates.parse("0999-06-01 00:00:00").at()).isEqualTo(LocalDateTime.of(999, 6, 1, 0, 0));
    }

    @Test
    void theOtherFormsWordPressTakes() {
        // the day alone is its midnight
        assertThat(ItemDates.parse("2020-01-02").at()).isEqualTo(LocalDateTime.of(2020, 1, 2, 0, 0));
        assertThat(ItemDates.parse("2020-01-02T03:04:05").at()).isEqualTo(LocalDateTime.of(2020, 1, 2, 3, 4, 5));
        // a fraction is cut off
        assertThat(ItemDates.parse("2020-01-02 03:04:05.789").at()).isEqualTo(LocalDateTime.of(2020, 1, 2, 3, 4, 5));
    }

    @Test
    void noDate() {
        assertThat(ItemDates.parse(null).kind()).isEqualTo(Kind.NOT_GIVEN);
        assertThat(ItemDates.parse("").kind()).isEqualTo(Kind.NOT_GIVEN);
        assertThat(ItemDates.parse("0").kind()).isEqualTo(Kind.NOT_GIVEN);
        assertThat(ItemDates.parse("0000-00-00 00:00:00").kind()).isEqualTo(Kind.ZERO);
        assertThat(ItemDates.parse("0000-00-00 00:00:00").at()).isNull();
    }

    @Test
    void textThatIsNoDate() {
        for (String text : List.of(
                // the year 0 and a year of five digits
                "0000-01-01 00:00:00",
                "99999-01-01 00:00:00",
                "garbage",
                "2020-13-01 00:00:00",
                "2020-02-31 10:00:00",
                "2021-02-29 00:00:00",
                "2020-00-10 00:00:00",
                "2020-01-00 00:00:00",
                // text around the date
                " 2020-01-02 03:04:05 ",
                "2020-01-02 03:04:05 ",
                "2020-01-02 03:04:05Z",
                "2020-01-02 03:04:05.",
                "2020-01-02 03:04:05.7x",
                "2020-01-02 03:04",
                "2020-01-02 3:04:05",
                "2020-01-02_03:04:05",
                "2020/01/02 03:04:05",
                "2020-1-2 03:04:05",
                "-020-01-02 03:04:05",
                "+2020-01-02 03:04:05",
                "20٢٠-01-02 03:04:05",
                "00",
                " ",
                "0000-00-00",
                "0000-00-00 00:00:01",
                // a time the day does not have: WordPress stores the zero date for the first
                "2020-01-02 25:00:00",
                "2020-01-02 24:00:00",
                "2020-01-02 03:60:00",
                "2020-01-02 03:04:60",
                "2020-01-02 03:04:05." + "7".repeat(100))) {
            assertThat(ItemDates.parse(text).kind()).as(text).isEqualTo(Kind.INVALID);
            assertThat(ItemDates.gmt(text)).as(text).isEmpty();
        }
    }

    @Test
    void aGmtDateIsItsInstantOrNothing() {
        assertThat(ItemDates.gmt("2020-01-02 01:04:05")).contains(Instant.parse("2020-01-02T01:04:05Z"));
        assertThat(ItemDates.gmt("2020-01-02")).contains(Instant.parse("2020-01-02T00:00:00Z"));
        // WordPress computes the GMT date from the local one for each of these
        assertThat(ItemDates.gmt(null)).isEmpty();
        assertThat(ItemDates.gmt("")).isEmpty();
        assertThat(ItemDates.gmt("0")).isEmpty();
        assertThat(ItemDates.gmt("0000-00-00 00:00:00")).isEmpty();
    }
}
