package org.quarkword.lib.wpkses;

/**
 * WordPress's {@code wp_specialchars_decode} with {@code ENT_QUOTES}: only the references for {@code & < > " '}
 * are decoded, each once, left to right.
 *
 * <ul>
 *   <li>Named: {@code &amp; &lt; &gt; &quot;}, lowercase and with the semicolon only.
 *   <li>Decimal: {@code &#38; &#60; &#62; &#34; &#39;}, with any number of leading zeros.
 *   <li>Hexadecimal: {@code &#x26; &#x22; &#x27;}, with {@code x} or {@code X} and any number of leading zeros.
 *       The hexadecimal forms of {@code <} and {@code >} are left alone, as in WordPress.
 * </ul>
 *
 * Every other reference, {@code &apos;} and {@code &nbsp;} included, is kept as it is. Decoded text is not scanned
 * again, so {@code &amp;lt;} becomes {@code &lt;}. Linear in the text.
 */
final class SpecialCharsDecoder {

    private SpecialCharsDecoder() {}

    static String decode(String s) {
        int amp = s.indexOf('&');
        if (amp < 0) {
            return s;
        }
        StringBuilder out = null;
        int copied = 0;
        int n = s.length();
        while (amp >= 0) {
            int end = -1;
            char decoded = 0;
            if (s.startsWith("amp;", amp + 1)) {
                end = amp + 5;
                decoded = '&';
            } else if (s.startsWith("lt;", amp + 1)) {
                end = amp + 4;
                decoded = '<';
            } else if (s.startsWith("gt;", amp + 1)) {
                end = amp + 4;
                decoded = '>';
            } else if (s.startsWith("quot;", amp + 1)) {
                end = amp + 6;
                decoded = '"';
            } else if (amp + 1 < n && s.charAt(amp + 1) == '#') {
                int i = amp + 2;
                boolean hex = i < n && (s.charAt(i) == 'x' || s.charAt(i) == 'X');
                if (hex) {
                    i++;
                }
                while (i < n && s.charAt(i) == '0') {
                    i++;
                }
                decoded = hex ? hexValue(s, i) : decimalValue(s, i);
                if (decoded != 0) {
                    end = i + 3;
                }
            }
            if (end < 0) {
                amp = s.indexOf('&', amp + 1);
                continue;
            }
            if (out == null) {
                out = new StringBuilder(n);
            }
            out.append(s, copied, amp).append(decoded);
            copied = end;
            amp = s.indexOf('&', end);
        }
        return out == null ? s : out.append(s, copied, n).toString();
    }

    /** The character for the two digits and semicolon at {@code i} of a decimal reference, or 0. */
    private static char decimalValue(String s, int i) {
        if (i + 3 > s.length() || s.charAt(i + 2) != ';') {
            return 0;
        }
        return switch (s.substring(i, i + 2)) {
            case "38" -> '&';
            case "60" -> '<';
            case "62" -> '>';
            case "34" -> '"';
            case "39" -> '\'';
            default -> 0;
        };
    }

    /** The character for the two digits and semicolon at {@code i} of a hexadecimal reference, or 0. */
    private static char hexValue(String s, int i) {
        if (i + 3 > s.length() || s.charAt(i + 2) != ';') {
            return 0;
        }
        return switch (s.substring(i, i + 2)) {
            case "26" -> '&';
            case "22" -> '"';
            case "27" -> '\'';
            default -> 0;
        };
    }
}
