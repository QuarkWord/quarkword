package org.quarkword.coreblocks.runtime.blocks;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.quarkword.lib.wpformatting.ReadingTime;
import org.quarkword.lib.wpformatting.WordCountType;

/** The time-to-read block's arithmetic and texts, with the values WordPress 7.1.3's block gives. */
class PostTimeToReadRendererTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    /** A text WordPress counts as 9 words, 40 characters without spaces and 49 with them. */
    private static final String SAMPLE = "Héllo wörld — it's 3 o'clock&nbsp;now; 日本語のテキスト" + " 😀 a--b";

    private static JsonNode json(String text) throws Exception {
        return JSON.readTree(text);
    }

    @Test
    void onlyTheTwoExactCharacterTypeNamesCountCharacters() {
        assertThat(ReadingTime.count(SAMPLE, PostTimeToReadRenderer.countType("words")))
                .isEqualTo(9);
        assertThat(ReadingTime.count(SAMPLE, PostTimeToReadRenderer.countType("characters_excluding_spaces")))
                .isEqualTo(40);
        assertThat(ReadingTime.count(SAMPLE, PostTimeToReadRenderer.countType("characters_including_spaces")))
                .isEqualTo(49);
        // wp_trim_words would count characters for these; the block counts words
        for (String name : new String[] {
            "characters", "characters_foo", "Characters_excluding_spaces", "characters_excluding_spaces ", "", "x"
        }) {
            assertThat(ReadingTime.count(SAMPLE, PostTimeToReadRenderer.countType(name)))
                    .as(name)
                    .isEqualTo(9);
        }
        assertThat(PostTimeToReadRenderer.countType(PostTimeToReadRenderer.WORD_COUNT_TYPE))
                .isEqualTo(WordCountType.WORDS);
    }

    @Test
    void countTexts() {
        assertThat(PostTimeToReadRenderer.countText(1, WordCountType.WORDS)).isEqualTo("1 word");
        assertThat(PostTimeToReadRenderer.countText(0, WordCountType.WORDS)).isEqualTo("0 words");
        assertThat(PostTimeToReadRenderer.countText(1234, WordCountType.WORDS)).isEqualTo("1,234 words");
        assertThat(PostTimeToReadRenderer.countText(100_000, WordCountType.WORDS))
                .isEqualTo("100,000 words");
        assertThat(PostTimeToReadRenderer.countText(1, WordCountType.CHARACTERS_EXCLUDING_SPACES))
                .isEqualTo("1 character");
        assertThat(PostTimeToReadRenderer.countText(55, WordCountType.CHARACTERS_EXCLUDING_SPACES))
                .isEqualTo("55 characters");
        assertThat(PostTimeToReadRenderer.countText(3, WordCountType.CHARACTERS_INCLUDING_SPACES))
                .isEqualTo("3 characters");
        assertThat(PostTimeToReadRenderer.thousands(999)).isEqualTo("999");
        assertThat(PostTimeToReadRenderer.thousands(1000)).isEqualTo("1,000");
        assertThat(PostTimeToReadRenderer.thousands(Integer.MAX_VALUE)).isEqualTo("2,147,483,647");
    }

    @Test
    void timeTexts() {
        assertThat(PostTimeToReadRenderer.timeText(500, 189, true)).isEqualTo("2–3 minutes");
        assertThat(PostTimeToReadRenderer.timeText(500, 189, false)).isEqualTo("3 minutes");
        assertThat(PostTimeToReadRenderer.timeText(9, 189, true)).isEqualTo("1–2 minutes");
        assertThat(PostTimeToReadRenderer.timeText(9, 189, false)).isEqualTo("1 minute");
        assertThat(PostTimeToReadRenderer.timeText(0, 189, true)).isEqualTo("1–2 minutes");
        // no thousands separator in the minutes
        assertThat(PostTimeToReadRenderer.timeText(500, 0.1, false)).isEqualTo("5000 minutes");
        assertThat(PostTimeToReadRenderer.timeText(500, 1e-10, true)).isEqualTo("4000000000000–6000000000000 minutes");
    }

    @Test
    void halvesRoundAwayFromZeroAfterTheFactor() {
        // 94, 283 and 284 words at 189
        assertThat(PostTimeToReadRenderer.timeText(94, 189, false)).isEqualTo("1 minute");
        assertThat(PostTimeToReadRenderer.timeText(283, 189, false)).isEqualTo("1 minute");
        assertThat(PostTimeToReadRenderer.timeText(284, 189, false)).isEqualTo("2 minutes");
        assertThat(PostTimeToReadRenderer.timeText(472, 189, false)).isEqualTo("2 minutes");
        assertThat(PostTimeToReadRenderer.timeText(473, 189, false)).isEqualTo("3 minutes");
        // the words are divided by the speed first, then multiplied by the factor
        assertThat(PostTimeToReadRenderer.timeText(500, 400, true)).isEqualTo("1–2 minutes");
        assertThat(PostTimeToReadRenderer.timeText(500, 48, true)).isEqualTo("8–12 minutes");
        assertThat(PostTimeToReadRenderer.timeText(500, 133.33333333333334, true))
                .isEqualTo("3–4 minutes");
        assertThat(PostTimeToReadRenderer.timeText(500, 72.72727272727273, true))
                .isEqualTo("6–8 minutes");
        assertThat(PostTimeToReadRenderer.timeText(500, 109.0909090909091, true))
                .isEqualTo("4–5 minutes");
        assertThat(PostTimeToReadRenderer.timeText(500, 53.333333333333336, true))
                .isEqualTo("8–11 minutes");
        assertThat(PostTimeToReadRenderer.timeText(500, 38.70967741935484, true))
                .isEqualTo("10–15 minutes");
    }

    @Test
    void minutesBeyondTheIntegerRangeWrapAsPhpCastsThem() {
        assertThat(PostTimeToReadRenderer.timeText(500, 2.5e-17, false)).isEqualTo("1553255926290448384 minutes");
        assertThat(PostTimeToReadRenderer.timeText(500, 2.5e-17, true)).isEqualTo("1–5553255926290448384 minutes");
        assertThat(PostTimeToReadRenderer.timeText(500, 6e-17, false)).isEqualTo("8333333333333332992 minutes");
        assertThat(PostTimeToReadRenderer.timeText(500, 6e-17, true)).isEqualTo("6666666666666667008–1 minutes");
        assertThat(PostTimeToReadRenderer.timeText(500, 5.4e-17, true)).isEqualTo("7407407407407407104–1 minutes");
        assertThat(PostTimeToReadRenderer.timeText(500, 4e-17, true)).isEqualTo("1–2 minutes");
        assertThat(PostTimeToReadRenderer.timeText(500, 1e-16, true))
                .isEqualTo("4000000000000000000–6000000000000000000 minutes");
        // far beyond the range, or infinite: 0, so one minute
        assertThat(PostTimeToReadRenderer.timeText(500, 1e-300, false)).isEqualTo("1 minute");
        assertThat(PostTimeToReadRenderer.timeText(500, Double.MIN_VALUE, true)).isEqualTo("1–2 minutes");
        // negative minutes and minutes that round to 0
        assertThat(PostTimeToReadRenderer.timeText(500, -189, true)).isEqualTo("1–2 minutes");
        assertThat(PostTimeToReadRenderer.timeText(500, 1e300, false)).isEqualTo("1 minute");
    }

    @Test
    void speedsAsPhpReadsThem() throws Exception {
        assertThat(PostTimeToReadRenderer.speed(json("100"))).isEqualTo(100);
        assertThat(PostTimeToReadRenderer.speed(json("2.5"))).isEqualTo(2.5);
        assertThat(PostTimeToReadRenderer.speed(json("\" 100\""))).isEqualTo(100);
        assertThat(PostTimeToReadRenderer.speed(json("\"100 \""))).isEqualTo(100);
        assertThat(PostTimeToReadRenderer.speed(json("\"+50\""))).isEqualTo(50);
        assertThat(PostTimeToReadRenderer.speed(json("\".5\""))).isEqualTo(0.5);
        assertThat(PostTimeToReadRenderer.speed(json("\"1e400\""))).isEqualTo(Double.POSITIVE_INFINITY);
        assertThat(PostTimeToReadRenderer.speed(json("20000000000000000000"))).isEqualTo(2e19);
        // zero as PHP reads it is the default
        for (String zero : new String[] {"0", "0.0", "-0.0", "\"0\"", "\"0.0\"", "\" 0\"", "\"-0\"", "\"1e-400\""}) {
            assertThat(PostTimeToReadRenderer.speed(json(zero))).as(zero).isEqualTo(189);
        }
        // values the schema refuses never get here; if one did, it is the default
        for (String junk : new String[] {"true", "\"abc\"", "\"\"", "null", "[]", "{}"}) {
            assertThat(PostTimeToReadRenderer.speed(json(junk))).as(junk).isEqualTo(189);
        }
        assertThat(PostTimeToReadRenderer.speed(null)).isEqualTo(189);
    }

    @Test
    void displayAsRangeAsPhpReadsIt() throws Exception {
        assertThat(PostTimeToReadRenderer.isRange(null)).isTrue();
        for (String yes : new String[] {"true", "1", "\"1\"", "\"false\"", "null"}) {
            assertThat(PostTimeToReadRenderer.isRange(json(yes))).as(yes).isTrue();
        }
        for (String no : new String[] {"false", "0", "\"0\""}) {
            assertThat(PostTimeToReadRenderer.isRange(json(no))).as(no).isFalse();
        }
    }
}
