package org.quarkword.taxonomy.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The order of {@code wp_theme} names WordPress's term table gives: MariaDB 12.3's {@code utf8mb4_unicode_520_ci},
 * the collation of WordPress 7.1.3's {@code wp_terms.name}. Each expected order is MariaDB's for the same names.
 */
class ThemeNameOrderTest {

    /**
     * Every ASCII character from 1 to 127 followed by {@code z}, as MariaDB sorts them (ties in code order): white
     * space, punctuation and symbols, digits, letters with case ignored; the control characters weigh nothing, so
     * they sort as {@code z} alone, before {@code Zz} and {@code zz}.
     */
    static final String ASCII_ORDER = "09 0a 0b 0c 0d 20 60 5e 5f 2d 2c 3b 3a 21 3f 2e 27 22 28 29 5b 5d 7b 7d 40 2a 2f"
            + " 5c 26 23 25 2b 3c 3d 3e 7c 7e 24 30 31 32 33 34 35 36 37 38 39 41 61 42 62 43 63 44 64 45 65 46 66 47"
            + " 67 48 68 49 69 4a 6a 4b 6b 4c 6c 4d 6d 4e 6e 4f 6f 50 70 51 71 52 72 53 73 54 74 55 75 56 76 57 77 58"
            + " 78 59 79 01 02 03 04 05 06 07 08 0e 0f 10 11 12 13 14 15 16 17 18 19 1a 1b 1c 1d 1e 1f 7f 5a 7a";

    @Test
    void asciiCharactersWeighAsMariaDbWeighsThem() {
        List<Integer> codes = new ArrayList<>();
        for (int code = 1; code < 128; code++) {
            codes.add(code);
        }
        codes.sort(Comparator.comparing((Integer code) -> (char) code.intValue() + "z", ThemeNameOrder.NAMES)
                .thenComparing(code -> code));
        List<String> hex =
                codes.stream().map(code -> String.format("%02x", code)).toList();
        assertThat(String.join(" ", hex)).isEqualTo(ASCII_ORDER);
    }

    @Test
    void hc27TheFirstOfTwoNamesIsMariaDbs() {
        assertThat(first("Zeta", "alpha")).isEqualTo("alpha");
        assertThat(first("alpha", "Zeta")).isEqualTo("alpha");
        assertThat(first("b_x", "b-x")).isEqualTo("b_x");
        assertThat(first("bx", "b_x")).isEqualTo("b_x");
        assertThat(first("qwrest", "QWother")).isEqualTo("QWother");
        assertThat(first("a10", "a9")).isEqualTo("a10");
        assertThat(first("qwrest", "aaa-theme")).isEqualTo("aaa-theme");
    }

    @Test
    void comparisonsAsMariaDbAnswersThem() {
        assertThat(ThemeNameOrder.compare("a", "a ")).isZero();
        assertThat(ThemeNameOrder.compare("a", "A")).isZero();
        assertThat(ThemeNameOrder.compare("ab", "a")).isPositive();
        assertThat(ThemeNameOrder.compare("a\u0001b", "ab")).isZero();
        assertThat(ThemeNameOrder.compare("a-b", "ab")).isNegative();
        assertThat(ThemeNameOrder.compare("a_b", "a-b")).isNegative();
        assertThat(ThemeNameOrder.compare("a10", "a9")).isNegative();
        assertThat(ThemeNameOrder.compare("a", "a\t")).isPositive();
        assertThat(ThemeNameOrder.compare("a\u007f", "a")).isZero();
    }

    @Test
    void namesBeyondAsciiComeAfterAsciiByCodePoint() {
        assertThat(ThemeNameOrder.compare("z", "\u00e9")).isNegative();
        assertThat(ThemeNameOrder.compare("\u00e9", "\u00ea")).isNegative();
        assertThat(ThemeNameOrder.compare("\ud83d\ude00", "\uffff")).isPositive();
        assertThat(ThemeNameOrder.compare("", "")).isZero();
        assertThat(ThemeNameOrder.compare("", " ")).isZero();
        assertThat(ThemeNameOrder.compare("", "\t")).isPositive();
    }

    private static String first(String a, String b) {
        List<String> names = new ArrayList<>(List.of(a, b));
        names.sort(ThemeNameOrder.NAMES);
        return names.get(0);
    }
}
