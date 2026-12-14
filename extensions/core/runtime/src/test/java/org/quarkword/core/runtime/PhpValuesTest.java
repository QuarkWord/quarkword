package org.quarkword.core.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.DoubleNode;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.LongNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.OptionalDouble;
import org.junit.jupiter.api.Test;

/** Expected values checked with PHP 8.4 ({@code (string)} and {@code (float)} casts). */
class PhpValuesTest {

    @Test
    void floatsAreWrittenWithFourteenSignificantDigits() {
        assertThat(PhpValues.floatString(5.0)).isEqualTo("5");
        assertThat(PhpValues.floatString(5.5)).isEqualTo("5.5");
        assertThat(PhpValues.floatString(-0.0)).isEqualTo("-0");
        assertThat(PhpValues.floatString(0.1 + 0.2)).isEqualTo("0.3");
        assertThat(PhpValues.floatString(1.0 / 3)).isEqualTo("0.33333333333333");
        assertThat(PhpValues.floatString(12345678901234.0)).isEqualTo("12345678901234");
        assertThat(PhpValues.floatString(1e14)).isEqualTo("1.0E+14");
        assertThat(PhpValues.floatString(99999999999999.5)).isEqualTo("1.0E+14");
        assertThat(PhpValues.floatString(-1e15)).isEqualTo("-1.0E+15");
        assertThat(PhpValues.floatString(123456789012345678.0)).isEqualTo("1.2345678901235E+17");
        assertThat(PhpValues.floatString(0.0001)).isEqualTo("0.0001");
        assertThat(PhpValues.floatString(0.00012345678901234567)).isEqualTo("0.00012345678901235");
        assertThat(PhpValues.floatString(1.5e-5)).isEqualTo("1.5E-5");
        assertThat(PhpValues.floatString(1e-7)).isEqualTo("1.0E-7");
        assertThat(PhpValues.floatString(1e300)).isEqualTo("1.0E+300");
        assertThat(PhpValues.floatString(Double.MIN_VALUE)).isEqualTo("4.9406564584125E-324");
        assertThat(PhpValues.floatString(Double.NaN)).isEqualTo("NAN");
        assertThat(PhpValues.floatString(Double.NEGATIVE_INFINITY)).isEqualTo("-INF");
    }

    @Test
    void valuesAreWrittenAsPhpStrings() {
        assertThat(PhpValues.stringOf(BooleanNode.TRUE)).isEqualTo("1");
        assertThat(PhpValues.stringOf(BooleanNode.FALSE)).isEmpty();
        assertThat(PhpValues.stringOf(IntNode.valueOf(-12))).isEqualTo("-12");
        assertThat(PhpValues.stringOf(LongNode.valueOf(Long.MAX_VALUE))).isEqualTo("9223372036854775807");
        assertThat(PhpValues.stringOf(DoubleNode.valueOf(5.0))).isEqualTo("5");
        assertThat(PhpValues.stringOf(TextNode.valueOf(" x "))).isEqualTo(" x ");
        assertThat(PhpValues.stringOf(NullNode.instance)).isNull();
        assertThat(PhpValues.stringOf(JsonNodeFactory.instance.arrayNode())).isNull();
    }

    @Test
    void leadingFloatsAreReadAsPhpCastsThem() {
        assertThat(PhpValues.leadingFloat("5" + " ".repeat(70))).isEqualTo(OptionalDouble.of(5));
        assertThat(PhpValues.leadingFloat("\u000B\f\t\r\n 5")).isEqualTo(OptionalDouble.of(5));
        assertThat(PhpValues.leadingFloat("1.e1")).isEqualTo(OptionalDouble.of(10));
        assertThat(PhpValues.leadingFloat("-.5")).isEqualTo(OptionalDouble.of(-0.5));
        assertThat(PhpValues.leadingFloat("1e")).isEqualTo(OptionalDouble.of(1));
        assertThat(PhpValues.leadingFloat("1e+")).isEqualTo(OptionalDouble.of(1));
        assertThat(PhpValues.leadingFloat("2E-1x")).isEqualTo(OptionalDouble.of(0.2));
        assertThat(PhpValues.leadingFloat(".e1")).isEmpty();
        assertThat(PhpValues.leadingFloat("+")).isEmpty();
        assertThat(PhpValues.leadingFloat("--1")).isEmpty();
        assertThat(PhpValues.leadingFloat("")).isEmpty();
    }

    @Test
    void numbersLongerThanTheBoundAreNotRead() {
        assertThat(PhpValues.leadingFloat("1".repeat(64))).isPresent();
        assertThat(PhpValues.leadingFloat("1".repeat(65))).isEmpty();
        assertThat(PhpValues.leadingFloat("1".repeat(62) + "e1")).isPresent();
        assertThat(PhpValues.leadingFloat("1".repeat(63) + "e1")).isEmpty();
        assertThat(PhpValues.leadingFloat("1".repeat(64) + "e+1")).isEmpty();
        assertThat(PhpValues.leadingFloat(" ".repeat(1000) + "5")).isEqualTo(OptionalDouble.of(5));
    }

    /* Expected values recorded with PHP 8.4's (int) and (string) casts. */
    @Test
    void integersAreReadAsPhpCastsThem() {
        String[][] texts = {
            {"12abc", "12"},
            {" 5", "5"},
            {"5.9", "5"},
            {"-5.9", "-5"},
            {"1e3", "1000"},
            {"9223372036854775808", "9223372036854775807"},
            {"-9223372036854775809", "-9223372036854775808"},
            {"1e30", "9223372036854775807"},
            {"abc", "0"},
            {"", "0"},
            {"0x1A", "0"},
            {" \t\n42", "42"},
            {"9".repeat(308), "9223372036854775807"},
            {"-" + "9".repeat(308), "-9223372036854775808"},
            {"9".repeat(309), "0"},
            {"-" + "9".repeat(309), "0"},
            {"9".repeat(1 << 20), "0"},
            // the largest float, and the first text past it once rounded
            {"17976931348623158" + "0".repeat(292), "9223372036854775807"},
            {"-17976931348623158" + "0".repeat(292), "-9223372036854775808"},
            {"17976931348623159" + "0".repeat(292), "0"},
            {"-17976931348623159" + "0".repeat(292), "0"}
        };
        for (String[] text : texts) {
            assertThat(PhpValues.toLong(TextNode.valueOf(text[0]))).as(text[0]).isEqualTo(Long.parseLong(text[1]));
        }
        assertThat(PhpValues.toLong(DoubleNode.valueOf(1e19))).isEqualTo(-8446744073709551616L);
        assertThat(PhpValues.toLong(DoubleNode.valueOf(-1.5))).isEqualTo(-1);
        assertThat(PhpValues.toLong(BooleanNode.TRUE)).isEqualTo(1);
        assertThat(PhpValues.toLong(NullNode.getInstance())).isZero();
        assertThat(PhpValues.toLong(JsonNodeFactory.instance.arrayNode())).isZero();
        assertThat(PhpValues.toLong(JsonNodeFactory.instance.arrayNode().add(1)))
                .isEqualTo(1);
    }

    @Test
    void valuesAreWrittenAsPhpCastsThemToText() {
        assertThat(PhpValues.toPhpString(DoubleNode.valueOf(1.0E25))).isEqualTo("1.0E+25");
        assertThat(PhpValues.toPhpString(DoubleNode.valueOf(0.1))).isEqualTo("0.1");
        assertThat(PhpValues.toPhpString(BooleanNode.TRUE)).isEqualTo("1");
        assertThat(PhpValues.toPhpString(BooleanNode.FALSE)).isEmpty();
        assertThat(PhpValues.toPhpString(NullNode.getInstance())).isEmpty();
        assertThat(PhpValues.toPhpString(LongNode.valueOf(-7))).isEqualTo("-7");
        assertThat(PhpValues.toPhpString(JsonNodeFactory.instance.objectNode())).isEqualTo("Array");
    }

    @Test
    void stripslashesAndLineBreaksAsWordPressSearchesUseThem() {
        assertThat(PhpValues.stripslashes("al\\pha\\\\x\\0y\\")).isEqualTo("alpha\\x\u0000y");
        assertThat(PhpValues.stripslashes("plain")).isEqualTo("plain");
        assertThat(PhpValues.withoutLineBreaks("a\r\nb\n")).isEqualTo("ab");
        assertThat(PhpValues.withoutLineBreaks("a b")).isEqualTo("a b");
    }

    @Test
    void addslashesAsWordPressSlashesTheQueryString() {
        // php: addslashes("a'b\"c\\d\0e") is a\'b\"c\\d\0e
        assertThat(PhpValues.addslashes("a'b\"c\\d\u0000e")).isEqualTo("a\\'b\\\"c\\\\d\\0e");
        assertThat(PhpValues.addslashes("plain")).isSameAs("plain");
        assertThat(PhpValues.stripslashes(PhpValues.addslashes("a'b\"c\\d\u0000e")))
                .isEqualTo("a'b\"c\\d\u0000e");
    }
}
