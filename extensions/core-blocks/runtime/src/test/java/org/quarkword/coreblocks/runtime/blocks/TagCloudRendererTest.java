package org.quarkword.coreblocks.runtime.blocks;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

/** The tag cloud's readings of its attributes and its name order, with the values PHP gives for each. */
class TagCloudRendererTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    /** Pairs of names and the sign of PHP's {@code strnatcasecmp} for them. */
    private static final Object[][] NAMES = {
        {"t2", "t10", -1},
        {"T1", "t2", -1},
        {"t10", "T1", 1},
        {"b", "B", 0},
        {"B2", "b", 1},
        {"a9", "a10", -1},
        {"a01", "a1", -1},
        {"a 1", "a1", 0},
        {"a1", "a01", 1},
        {"007", "7a", -1},
        {"07b", "7a", 1},
        {"9", "10", -1},
        {"010", "9", 1},
        {"x1.10", "x1.9", 1},
        {"v1.10", "v1.9", 1},
        {"z", "_x", -1},
        {"Z", "_", -1},
        {"É", "z", 1},
        {"é", "É", 1},
        {"", "a", -1},
        {"", "", 0},
        {" a", "a", 0},
        {"a ", "a", 1},
        {"a\tb", "ab", 0},
        {"a  b", "a b", 0},
        {"a\u0000b", "a", 1},
        {"abc", "ABC", 0},
        {"a10b", "a10B", 0},
        {"a10b2", "a10b10", -1},
        {"00", "0", 0},
        {"0", "00a", -1},
        {"1.5", "1.10", -1},
        {"0.5", "0.10", -1},
        {"x0.05", "x0.5", -1},
        {"12345678901234567890", "12345678901234567891", -1},
        {"99999999999999999999", "100000000000000000000", -1},
        {"a-1", "a-2", -1},
        {"[", "a", 1},
        {"`", "A", 1},
        {"{", "z", 1},
        {"~", "Z", 1},
        {"@", "A", -1},
        {"Cars", "cars", 0},
        {"Paint", "Food", 1},
        {"ß", "ss", 1},
        {"日本", "中国", 1},
        {"a2", "a 10", -1},
        {" 10", "9", 1},
        {"0 1", "01", -1},
        {"x 2", "x1", 1}
    };

    @Test
    void namesCompareAsPhpsNaturalCaseInsensitiveOrder() {
        for (Object[] pair : NAMES) {
            String left = (String) pair[0];
            String right = (String) pair[1];
            int sign = (int) pair[2];
            assertThat(Integer.signum(TagCloudRenderer.naturalCaseInsensitive(left, right)))
                    .as(left + " / " + right)
                    .isEqualTo(sign);
            assertThat(Integer.signum(TagCloudRenderer.naturalCaseInsensitive(right, left)))
                    .as(right + " / " + left)
                    .isEqualTo(-sign);
        }
    }

    @Test
    void theUnitIsWhatWordPressesPatternFinds() {
        // php: the unit each smallestFontSize wrote into the links, none where they used pt
        String[][] units = {
            {"10px", "px"},
            {"1EM", "EM"},
            {"1.5rem", "rem"},
            {"50%", "%"},
            {"12pt", "pt"},
            {"1.5.2em", "em"},
            {".5em", "em"},
            {"5.em", "em"},
            {"-1em", null},
            {"+1em", null},
            {"1e1em", null},
            {"10 px", null},
            {" 10px", null},
            {"10px ", null},
            {"10px\n", "px"},
            {"10px\n\n", null},
            {"10px;color:red", null},
            {"10", null},
            {"", null},
            {"px", null},
            {"10p-x", null},
            {"10vw", "vw"},
            {"10ä", null},
            {"１０px", null},
            {"10Px", "Px"},
            {"10_px", null},
            {"0px", "px"},
            {"0", null},
            {"1e400px", null},
            {"9.99999999999999999px", "px"},
            {"10\u0000px", null},
            {"10px\u0000", null},
            {"\u000010px", null},
            {"7abc", "abc"}
        };
        for (String[] unit : units) {
            assertThat(TagCloudRenderer.unit(unit[0])).as(unit[0]).isEqualTo(unit[1]);
        }
    }

    @Test
    void theNumberOfTagsIsPhpsIntegerCast() throws Exception {
        // php: how many of fifteen tags each prepared value showed
        String[][] numbers = {
            {"\"1e1\"", "10"}, {"\" 7\"", "7"}, {"\"7 \"", "7"}, {"\"012\"", "12"}, {"1", "1"}, {"2", "2"},
            {"1.0", "1"}, {"\"5\"", "5"}, {"100", "100"}, {"\"100\"", "100"}, {"\"3.7\"", "3"}, {"2.5", "2"},
            {"99.9", "99"}, {"null", "45"}
        };
        for (String[] number : numbers) {
            JsonNode value = JSON.readTree(number[0]);
            assertThat(TagCloudRenderer.number(value)).as(number[0]).isEqualTo(Integer.parseInt(number[1]));
        }
        assertThat(TagCloudRenderer.number(null)).isEqualTo(45);
    }

    @Test
    void ariaCountsAreWordPressesPlurals() {
        assertThat(TagCloudRenderer.items(0)).isEqualTo("0 items");
        assertThat(TagCloudRenderer.items(1)).isEqualTo("1 item");
        assertThat(TagCloudRenderer.items(2)).isEqualTo("2 items");
        assertThat(TagCloudRenderer.items(1234)).isEqualTo("1,234 items");
        assertThat(TagCloudRenderer.items(1234567)).isEqualTo("1,234,567 items");
    }
}
