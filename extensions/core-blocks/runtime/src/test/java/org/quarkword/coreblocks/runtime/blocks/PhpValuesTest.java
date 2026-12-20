package org.quarkword.coreblocks.runtime.blocks;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PhpValuesTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void positiveIdTakesIntegersAndDigitTexts() throws Exception {
        Map<String, Long> cases = new LinkedHashMap<>();
        cases.put("5", 5L);
        cases.put("\"5\"", 5L);
        cases.put("\"05\"", 5L);
        cases.put("\"999999999999999999\"", 999_999_999_999_999_999L);
        cases.put("9223372036854775807", Long.MAX_VALUE);
        cases.put("\"9999999999999999999\"", 0L);
        cases.put("0", 0L);
        cases.put("\"0\"", 0L);
        cases.put("-5", 0L);
        cases.put("\"-5\"", 0L);
        cases.put("\" 5\"", 0L);
        cases.put("\"5abc\"", 0L);
        cases.put("\"\"", 0L);
        cases.put("5.7", 0L);
        cases.put("5.0", 0L);
        cases.put("true", 0L);
        cases.put("null", 0L);
        cases.put("[5]", 0L);
        cases.put("{}", 0L);
        for (Map.Entry<String, Long> c : cases.entrySet()) {
            JsonNode value = JSON.readTree(c.getKey());
            assertThat(PhpValues.positiveId(value)).as(c.getKey()).isEqualTo(c.getValue());
        }
        assertThat(PhpValues.positiveId(null)).isZero();
    }

    @Test
    void integerKeyIsThePhpArrayKeyOfAText() {
        // php: the type of array_keys([$text => 1])[0]
        Map<String, Long> cases = new LinkedHashMap<>();
        cases.put("1", 1L);
        cases.put("0", 0L);
        cases.put("-1", -1L);
        cases.put("9223372036854775807", Long.MAX_VALUE);
        cases.put("-9223372036854775808", Long.MIN_VALUE);
        cases.put("-0", null);
        cases.put("01", null);
        cases.put(" 1", null);
        cases.put("1 ", null);
        cases.put("+1", null);
        cases.put("9223372036854775808", null);
        cases.put("-9223372036854775809", null);
        cases.put("1.0", null);
        cases.put("", null);
        cases.put("-", null);
        cases.put("\uff11", null);
        cases.put("abc", null);
        for (Map.Entry<String, Long> c : cases.entrySet()) {
            assertThat(PhpValues.integerKey(c.getKey())).as(c.getKey()).isEqualTo(c.getValue());
        }
    }
}
