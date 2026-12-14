package org.quarkword.security.runtime;

import java.text.Normalizer;

/**
 * Replaces accented Latin letters with base letters the way WordPress does for its default locale ({@code en_US}),
 * which is how it builds user logins. The text is first composed (NFC). A letter in the ranges WordPress's table
 * covers (Latin-1 Supplement and Latin Extended-A letters, the Vietnamese and pinyin vowels, and the comma-below
 * letters) becomes its base letter by dropping the marks of its decomposition; the few letters that do not decompose
 * that way (ligatures, the sharp s, stroked letters, the Latin alpha, the euro and pound signs) use an explicit
 * list. Everything else is kept. A text that is not UTF-8 (holding bytes kept as the lone surrogates {@code U+DC80} to {@code U+DCFF},
 * as a request's query values keep them) is read byte by byte as WordPress reads it then, each byte above 0x7F mapped
 * by its ISO-8859-1 table ({@code 0xE9} is {@code e}, {@code 0xFF} is {@code y}, {@code 0xC6} is {@code AE}) or kept.
 * Other locales (German, Danish, Catalan, Serbian, Bosnian) change a few letters in
 * WordPress; QuarkWord always uses the default locale's rules.
 */
public final class RemoveAccents {

    private RemoveAccents() {}

    public static String enUs(String text) {
        if (isAscii(text)) {
            return text;
        }
        if (hasInvalidBytes(text)) {
            return notUtf8(text);
        }
        String composed = Normalizer.normalize(text, Normalizer.Form.NFC);
        StringBuilder out = new StringBuilder(composed.length());
        int i = 0;
        while (i < composed.length()) {
            int c = composed.codePointAt(i);
            i += Character.charCount(c);
            String replacement = explicit(c);
            if (replacement != null) {
                out.append(replacement);
            } else if (hasBaseLetter(c)) {
                appendBaseLetters(c, out);
            } else {
                out.appendCodePoint(c);
            }
        }
        return out.toString();
    }

    private static boolean isAscii(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) > 0x7F) {
                return false;
            }
        }
        return true;
    }

    /** Letters and signs that do not decompose into a base letter and marks, with their replacement. */
    private static String explicit(int c) {
        return switch (c) {
            case 0x00A3 -> "";
            case 0x00AA -> "a";
            case 0x00BA -> "o";
            case 0x00C6 -> "AE";
            case 0x00D0 -> "D";
            case 0x00D8 -> "O";
            case 0x00DE -> "TH";
            case 0x00DF -> "s";
            case 0x00E6 -> "ae";
            case 0x00F0 -> "d";
            case 0x00F8 -> "o";
            case 0x00FE -> "th";
            case 0x0110 -> "D";
            case 0x0111 -> "d";
            case 0x0126 -> "H";
            case 0x0127 -> "h";
            case 0x0131 -> "i";
            case 0x0132 -> "IJ";
            case 0x0133 -> "ij";
            case 0x0138 -> "k";
            case 0x013F -> "L";
            case 0x0140 -> "l";
            case 0x0141 -> "L";
            case 0x0142 -> "l";
            case 0x0149 -> "n";
            case 0x014A -> "N";
            case 0x014B -> "n";
            case 0x0152 -> "OE";
            case 0x0153 -> "oe";
            case 0x0166 -> "T";
            case 0x0167 -> "t";
            case 0x017F -> "s";
            case 0x018F -> "E";
            case 0x01DD -> "e";
            case 0x0251 -> "a";
            case 0x20AC -> "E";
            default -> null;
        };
    }

    /** The code points WordPress replaces with the base letter of their decomposition. */
    private static boolean hasBaseLetter(int c) {
        return (c >= 0x00C0 && c <= 0x017F && c != 0x00D7 && c != 0x00F7)
                || c == 0x01A0
                || c == 0x01A1
                || c == 0x01AF
                || c == 0x01B0
                || (c >= 0x01CD && c <= 0x01DC)
                || (c >= 0x0218 && c <= 0x021B)
                || (c >= 0x1EA0 && c <= 0x1EF9);
    }

    private static void appendBaseLetters(int c, StringBuilder out) {
        String decomposed = Normalizer.normalize(new String(Character.toChars(c)), Normalizer.Form.NFD);
        for (int i = 0; i < decomposed.length(); i++) {
            char d = decomposed.charAt(i);
            if (Character.getType(d) != Character.NON_SPACING_MARK) {
                out.append(d);
            }
        }
    }

    /** Whether the text holds a byte that was not UTF-8: a lone surrogate {@code U+DC80} to {@code U+DCFF}. */
    private static boolean hasInvalidBytes(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isHighSurrogate(c) && i + 1 < text.length() && Character.isLowSurrogate(text.charAt(i + 1))) {
                i++;
            } else if (c >= 0xDC80 && c <= 0xDCFF) {
                return true;
            }
        }
        return false;
    }

    /**
     * The text read as bytes (a lone surrogate {@code U+DC00 + b} the byte {@code b}, any other character its UTF-8
     * bytes), each byte above 0x7F replaced from WordPress's ISO-8859-1 table or kept as a lone surrogate.
     */
    private static String notUtf8(String text) {
        StringBuilder out = new StringBuilder(text.length());
        int i = 0;
        while (i < text.length()) {
            int c = text.codePointAt(i);
            i += Character.charCount(c);
            if (c >= 0xDC80 && c <= 0xDCFF) {
                appendByte(c & 0xFF, out);
            } else if (c < 0x80) {
                out.append((char) c);
            } else {
                for (byte b : new String(Character.toChars(c)).getBytes(java.nio.charset.StandardCharsets.UTF_8)) {
                    appendByte(b & 0xFF, out);
                }
            }
        }
        return out.toString();
    }

    private static void appendByte(int b, StringBuilder out) {
        String latin = latin1(b);
        if (latin != null) {
            out.append(latin);
        } else {
            out.append((char) (0xDC00 | b));
        }
    }

    /** WordPress's replacement of an ISO-8859-1 byte, or null when it keeps the byte. */
    private static String latin1(int b) {
        if (b >= 0xC0 && b <= 0xC5) {
            return "A";
        }
        if (b >= 0xC8 && b <= 0xCB) {
            return "E";
        }
        if (b >= 0xCC && b <= 0xCF) {
            return "I";
        }
        if ((b >= 0xD2 && b <= 0xD6) || b == 0xD8) {
            return "O";
        }
        if (b >= 0xD9 && b <= 0xDC) {
            return "U";
        }
        if (b >= 0xE0 && b <= 0xE5) {
            return "a";
        }
        if (b >= 0xE8 && b <= 0xEB) {
            return "e";
        }
        if (b >= 0xEC && b <= 0xEF) {
            return "i";
        }
        if ((b >= 0xF2 && b <= 0xF6) || b == 0xF8) {
            return "o";
        }
        if (b >= 0xF9 && b <= 0xFC) {
            return "u";
        }
        return switch (b) {
            case 0x80 -> "E";
            case 0x83 -> "f";
            case 0x8A -> "S";
            case 0x8C -> "OE";
            case 0x8E -> "Z";
            case 0x9A -> "s";
            case 0x9C -> "oe";
            case 0x9E -> "z";
            case 0x9F, 0xA5, 0xDD -> "Y";
            case 0xA2, 0xE7 -> "c";
            case 0xB5 -> "u";
            case 0xC6 -> "AE";
            case 0xC7 -> "C";
            case 0xD0 -> "DH";
            case 0xD1 -> "N";
            case 0xDE -> "TH";
            case 0xDF -> "ss";
            case 0xE6 -> "ae";
            case 0xF0 -> "dh";
            case 0xF1 -> "n";
            case 0xFD, 0xFF -> "y";
            case 0xFE -> "th";
            default -> null;
        };
    }
}
