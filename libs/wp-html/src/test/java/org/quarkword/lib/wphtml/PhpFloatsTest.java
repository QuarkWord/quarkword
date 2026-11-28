package org.quarkword.lib.wphtml;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PhpFloatsTest {

    // G190, G384
    @Test
    void readerItems() {
        assertThat(PhpFloats.toPhpString(1.0)).isEqualTo("1");
        assertThat(PhpFloats.toPhpString(1.5)).isEqualTo("1.5");
        assertThat(PhpFloats.toPhpString(1e20)).isEqualTo("1.0E+20");
        assertThat(PhpFloats.toPhpString(0.1 + 0.2)).isEqualTo("0.3");
    }

    // t4-float-1 to t4-float-8: WordPress's answers from the parity run
    @Test
    void thresholdsFromParity() {
        assertThat(PhpFloats.toPhpString(-0.0)).isEqualTo("-0");
        assertThat(PhpFloats.toPhpString(1e14)).isEqualTo("1.0E+14");
        assertThat(PhpFloats.toPhpString(1e15)).isEqualTo("1.0E+15");
        assertThat(PhpFloats.toPhpString(0.0001)).isEqualTo("0.0001");
        assertThat(PhpFloats.toPhpString(0.00001)).isEqualTo("1.0E-5");
        // an exact tie at the 15th digit rounds half-even
        assertThat(PhpFloats.toPhpString(123456789012345.0)).isEqualTo("1.2345678901234E+14");
        assertThat(PhpFloats.toPhpString(Double.MAX_VALUE)).isEqualTo("1.7976931348623E+308");
        assertThat(PhpFloats.toPhpString(1 / 3.0)).isEqualTo("0.33333333333333");
        assertThat(PhpFloats.toPhpString(99999999999999.0)).isEqualTo("99999999999999");
    }

    // no JSON form: php -r 'echo (string) NAN, (string) INF, (string) -INF;' prints NANINF-INF
    @Test
    void nanAndInfinities() {
        assertThat(PhpFloats.toPhpString(Double.NaN)).isEqualTo("NAN");
        assertThat(PhpFloats.toPhpString(Double.POSITIVE_INFINITY)).isEqualTo("INF");
        assertThat(PhpFloats.toPhpString(Double.NEGATIVE_INFINITY)).isEqualTo("-INF");
    }
}
