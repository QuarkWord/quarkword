package org.quarkword.taxonomy.runtime;

import java.util.Arrays;
import java.util.Comparator;

/**
 * The order WordPress's term table puts {@code wp_theme} names in when it reads a template's terms by name: MariaDB's
 * {@code utf8mb4_unicode_520_ci} collation, computed in Java whatever QuarkWord's database collates by. ASCII
 * characters weigh as that collation weighs them, character by character: the control characters weigh nothing, then
 * come the white space characters, then the punctuation and symbols in the collation's own order ({@code _} before
 * {@code -}), then the digits, then the letters with case ignored; so {@code alpha} comes before {@code Zeta},
 * {@code b_x} before {@code b-x} and {@code bx}, and {@code a10} before {@code a9}. A shorter name is compared as if
 * padded with spaces, so a trailing space changes nothing. Characters past ASCII come after every ASCII character, by
 * code point (the collation folds accents, which this order does not: stylesheet names are folder names).
 */
final class ThemeNameOrder {

    /** Names in the collation's order; names it holds equal compare as 0. */
    static final Comparator<String> NAMES = ThemeNameOrder::compare;

    /** The weight of a space, which pads the shorter name. */
    private static final int SPACE = 0x020A;

    /** Above every ASCII weight: a character past ASCII weighs this plus its code point. */
    private static final int BEYOND_ASCII = 0x10000;

    /** The white space characters but the space, in the collation's order, from {@code 0x0201} up by one. */
    private static final String WHITE_SPACE = "\t\n\u000b\f\r";

    /** The punctuation and symbols in the collation's order, each weighing its {@link #SYMBOL_WEIGHTS} entry. */
    private static final String SYMBOLS = "`^_-,;:!?.'\"()[]{}@*/\\&#%+<=>|~$";

    private static final int[] SYMBOL_WEIGHTS = {
        0x020E, 0x0211, 0x021D, 0x0223, 0x0234, 0x0243, 0x0247, 0x026E, 0x0273, 0x0281, 0x02EE, 0x02F5, 0x02FF,
        0x0300, 0x0301, 0x0302, 0x0303, 0x0304, 0x0356, 0x0357, 0x035C, 0x035E, 0x035F, 0x0362, 0x0363, 0x0550,
        0x0554, 0x0555, 0x0556, 0x0558, 0x055B, 0x11E1
    };

    /** The weights of {@code a} to {@code z}, each letter's capital alike. */
    private static final int[] LETTER_WEIGHTS = {
        0x120F, 0x1225, 0x123D, 0x1250, 0x126B, 0x12A3, 0x12B0, 0x12D3, 0x12EC, 0x1305, 0x131E, 0x1330, 0x135F,
        0x136D, 0x138E, 0x13B3, 0x13C8, 0x13DA, 0x1410, 0x1433, 0x1453, 0x147B, 0x148D, 0x1497, 0x149C, 0x14AD
    };

    /** The primary weight of each ASCII character as MariaDB 12.3 gives it; 0 for a character it ignores. */
    private static final int[] ASCII = new int[128];

    static {
        for (int i = 0; i < WHITE_SPACE.length(); i++) {
            ASCII[WHITE_SPACE.charAt(i)] = 0x0201 + i;
        }
        ASCII[' '] = SPACE;
        for (int i = 0; i < SYMBOLS.length(); i++) {
            ASCII[SYMBOLS.charAt(i)] = SYMBOL_WEIGHTS[i];
        }
        for (int digit = 0; digit < 10; digit++) {
            ASCII['0' + digit] = 0x1205 + digit;
        }
        for (int letter = 0; letter < LETTER_WEIGHTS.length; letter++) {
            ASCII['a' + letter] = LETTER_WEIGHTS[letter];
            ASCII['A' + letter] = LETTER_WEIGHTS[letter];
        }
    }

    private ThemeNameOrder() {}

    /** The collation's comparison of two names. */
    static int compare(String a, String b) {
        int[] left = weights(a);
        int[] right = weights(b);
        for (int i = 0; i < Math.max(left.length, right.length); i++) {
            int x = i < left.length ? left[i] : SPACE;
            int y = i < right.length ? right[i] : SPACE;
            if (x != y) {
                return Integer.compare(x, y);
            }
        }
        return 0;
    }

    /** The weights of the characters the collation does not ignore, in order. */
    private static int[] weights(String name) {
        int[] weights = new int[name.length()];
        int count = 0;
        for (int i = 0; i < name.length(); ) {
            int point = name.codePointAt(i);
            i += Character.charCount(point);
            int weight = point < ASCII.length ? ASCII[point] : BEYOND_ASCII + point;
            if (weight != 0) {
                weights[count++] = weight;
            }
        }
        return Arrays.copyOf(weights, count);
    }
}
