package org.quarkword.lib.phpserialize;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** {@link PhpFloat#castToString}, PHP's {@code (string)} cast of a float, published for callers outside the library. */
class PhpFloatCastTest {

    @Test
    void castIsPhpFloatFormatCastToString() {
        assertThat(PhpFloat.castToString(1.0)).isEqualTo("1");
        assertThat(PhpFloat.castToString(0.1)).isEqualTo("0.1");
        assertThat(PhpFloat.castToString(1e15)).isEqualTo("1.0E+15");
        assertThat(PhpFloat.castToString(-0.0)).isEqualTo("-0");
        assertThat(PhpFloat.castToString(1.0 / 3)).isEqualTo("0.33333333333333");
        for (double value : new double[] {1.0, 0.1, 1e15, -0.0, 1.0 / 3, 0.30000000000000004, Double.NaN}) {
            assertThat(PhpFloat.castToString(value)).isEqualTo(PhpFloatFormat.castToString(value));
        }
    }
}
