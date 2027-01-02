package org.quarkword.lib.phpjson;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.EnumSet;
import org.junit.jupiter.api.Test;

/** PHP 8.4's float texts; every expected text is php's {@code json_encode} or {@code (string)} of the same float. */
class PhpNumbersTest {

    @Test
    void jsonFloatsAsPhpWritesThem() {
        assertThat(PhpNumbers.jsonFloat(9.223372036854776e18)).isEqualTo("9.223372036854776e+18");
        assertThat(PhpNumbers.jsonFloat(1e15)).isEqualTo("1000000000000000");
        assertThat(PhpNumbers.jsonFloat(1.0)).isEqualTo("1");
        assertThat(PhpNumbers.jsonFloat(Double.MIN_VALUE)).isEqualTo("5.0e-324");
        assertThat(PhpNumbers.jsonFloat(1e-5)).isEqualTo("1.0e-5");
        assertThat(PhpNumbers.jsonFloat(0.1 + 0.2)).isEqualTo("0.30000000000000004");
        assertThat(PhpNumbers.jsonFloat(-0.0)).isEqualTo("-0");
        assertThat(PhpNumbers.jsonFloat(1e25)).isEqualTo("1.0e+25");
    }

    @Test
    void jsonFloatRefusesWhatJsonEncodeCannotWrite() {
        for (double d : new double[] {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            assertThatThrownBy(() -> PhpNumbers.jsonFloat(d)).isInstanceOf(IllegalArgumentException.class);
            StringBuilder out = new StringBuilder("x");
            assertThat(PhpJsonText.appendFloat(out, d)).as("%s", d).isFalse();
            assertThat(out).hasToString("x");
        }
        StringBuilder out = new StringBuilder();
        assertThat(PhpJsonText.appendFloat(out, 1e25)).isTrue();
        assertThat(out).hasToString("1.0e+25");
    }

    @Test
    void stringCastAsPhpPrintsIt() {
        double[] values = {
            1.5, 1.0, 0.1, 1e25, -0.0, 1.0 / 3, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY
        };
        String[] texts = {"1.5", "1", "0.1", "1.0E+25", "-0", "0.33333333333333", "NAN", "INF", "-INF"};
        for (int i = 0; i < values.length; i++) {
            assertThat(PhpNumbers.stringCast(values[i])).as("%s", values[i]).isEqualTo(texts[i]);
        }
    }

    @Test
    void theStringAppenderIsTheWritersOwn() {
        StringBuilder out = new StringBuilder();
        PhpJsonText.appendString(out, "a/<&>\u00e9\ud83d\ude00\u0001", EnumSet.noneOf(PhpJson.Flag.class));
        assertThat(out).hasToString("\"a\\/<&>\\u00e9\\ud83d\\ude00\\u0001\"");
        out.setLength(0);
        PhpJsonText.appendString(out, "a/<&>", EnumSet.allOf(PhpJson.Flag.class));
        assertThat(out).hasToString("\"a/\\u003C\\u0026\\u003E\"");
    }

    @Test
    void nullArgumentsThrow() {
        assertThatThrownBy(() -> PhpJsonText.appendString(null, "", EnumSet.noneOf(PhpJson.Flag.class)))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("out");
        assertThatThrownBy(
                        () -> PhpJsonText.appendString(new StringBuilder(), null, EnumSet.noneOf(PhpJson.Flag.class)))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("s");
        assertThatThrownBy(() -> PhpJsonText.appendString(new StringBuilder(), "", null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("flags");
        assertThatThrownBy(() -> PhpJsonText.appendFloat(null, 1.0))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("out");
    }
}
