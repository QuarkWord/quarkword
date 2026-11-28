package org.quarkword.lib.wphtml;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PhpKeysTest {

    // php: array_keys(["0" => 1, "1" => 1, "-5" => 1, "9223372036854775807" => 1, "-9223372036854775808" => 1])
    // gives ints; "-0", "007", "+1", "1e3", "0x1", " 1", "1 ", "", "00", "-01" and the values beyond the range stay
    // strings
    @Test
    void integerKeys() {
        assertThat(PhpKeys.isInteger("0")).isTrue();
        assertThat(PhpKeys.isInteger("1")).isTrue();
        assertThat(PhpKeys.isInteger("-5")).isTrue();
        assertThat(PhpKeys.isInteger("42")).isTrue();
        assertThat(PhpKeys.isInteger("9223372036854775807")).isTrue();
        assertThat(PhpKeys.isInteger("-9223372036854775808")).isTrue();
        assertThat(PhpKeys.isInteger("1234567890123456789")).isTrue();
    }

    @Test
    void stringKeys() {
        for (String key : new String[] {
            "",
            "-",
            "-0",
            "007",
            "00",
            "-01",
            "+1",
            "1e3",
            "0x1",
            " 1",
            "1 ",
            "1.0",
            "a",
            "1a",
            "9223372036854775808",
            "-9223372036854775809",
            "12345678901234567890",
            "99999999999999999999"
        }) {
            assertThat(PhpKeys.isInteger(key)).as("%s", key).isFalse();
        }
    }
}
