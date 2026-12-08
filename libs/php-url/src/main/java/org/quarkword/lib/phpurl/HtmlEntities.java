package org.quarkword.lib.phpurl;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * PHP 8.4's {@code html_entity_decode} with its defaults ({@code ENT_QUOTES | ENT_SUBSTITUTE | ENT_HTML401}, UTF-8)
 * over a byte string: the 252 named references of HTML 4.01 and decimal and hexadecimal references, each ending in
 * {@code ;}, are written as UTF-8 bytes; anything else is copied.
 */
final class HtmlEntities {

    /** HTML 4.01's named references and their code points (hexadecimal), as PHP's translation table lists them. */
    private static final String TABLE = """
            quot 22 amp 26 lt 3C gt 3E nbsp A0 iexcl A1 cent A2 pound A3 curren A4 yen A5 brvbar A6 sect A7 uml A8
            copy A9 ordf AA laquo AB not AC shy AD reg AE macr AF deg B0 plusmn B1 sup2 B2 sup3 B3 acute B4 micro B5
            para B6 middot B7 cedil B8 sup1 B9 ordm BA raquo BB frac14 BC frac12 BD frac34 BE iquest BF Agrave C0
            Aacute C1 Acirc C2 Atilde C3 Auml C4 Aring C5 AElig C6 Ccedil C7 Egrave C8 Eacute C9 Ecirc CA Euml CB
            Igrave CC Iacute CD Icirc CE Iuml CF ETH D0 Ntilde D1 Ograve D2 Oacute D3 Ocirc D4 Otilde D5 Ouml D6
            times D7 Oslash D8 Ugrave D9 Uacute DA Ucirc DB Uuml DC Yacute DD THORN DE szlig DF agrave E0 aacute E1
            acirc E2 atilde E3 auml E4 aring E5 aelig E6 ccedil E7 egrave E8 eacute E9 ecirc EA euml EB igrave EC
            iacute ED icirc EE iuml EF eth F0 ntilde F1 ograve F2 oacute F3 ocirc F4 otilde F5 ouml F6 divide F7
            oslash F8 ugrave F9 uacute FA ucirc FB uuml FC yacute FD thorn FE yuml FF OElig 152 oelig 153 Scaron 160
            scaron 161 Yuml 178 fnof 192 circ 2C6 tilde 2DC Alpha 391 Beta 392 Gamma 393 Delta 394 Epsilon 395
            Zeta 396 Eta 397 Theta 398 Iota 399 Kappa 39A Lambda 39B Mu 39C Nu 39D Xi 39E Omicron 39F Pi 3A0
            Rho 3A1 Sigma 3A3 Tau 3A4 Upsilon 3A5 Phi 3A6 Chi 3A7 Psi 3A8 Omega 3A9 alpha 3B1 beta 3B2 gamma 3B3
            delta 3B4 epsilon 3B5 zeta 3B6 eta 3B7 theta 3B8 iota 3B9 kappa 3BA lambda 3BB mu 3BC nu 3BD xi 3BE
            omicron 3BF pi 3C0 rho 3C1 sigmaf 3C2 sigma 3C3 tau 3C4 upsilon 3C5 phi 3C6 chi 3C7 psi 3C8 omega 3C9
            thetasym 3D1 upsih 3D2 piv 3D6 ensp 2002 emsp 2003 thinsp 2009 zwnj 200C zwj 200D lrm 200E rlm 200F
            ndash 2013 mdash 2014 lsquo 2018 rsquo 2019 sbquo 201A ldquo 201C rdquo 201D bdquo 201E dagger 2020
            Dagger 2021 bull 2022 hellip 2026 permil 2030 prime 2032 Prime 2033 lsaquo 2039 rsaquo 203A oline 203E
            frasl 2044 euro 20AC image 2111 weierp 2118 real 211C trade 2122 alefsym 2135 larr 2190 uarr 2191
            rarr 2192 darr 2193 harr 2194 crarr 21B5 lArr 21D0 uArr 21D1 rArr 21D2 dArr 21D3 hArr 21D4 forall 2200
            part 2202 exist 2203 empty 2205 nabla 2207 isin 2208 notin 2209 ni 220B prod 220F sum 2211 minus 2212
            lowast 2217 radic 221A prop 221D infin 221E ang 2220 and 2227 or 2228 cap 2229 cup 222A int 222B
            there4 2234 sim 223C cong 2245 asymp 2248 ne 2260 equiv 2261 le 2264 ge 2265 sub 2282 sup 2283
            nsub 2284 sube 2286 supe 2287 oplus 2295 otimes 2297 perp 22A5 sdot 22C5 lceil 2308 rceil 2309
            lfloor 230A rfloor 230B lang 2329 rang 232A loz 25CA spades 2660 clubs 2663 hearts 2665 diams 2666
            """;

    private static final Map<String, Integer> NAMED = named();

    /** The longest name in the table. */
    private static final int LONGEST = 8;

    private HtmlEntities() {}

    private static Map<String, Integer> named() {
        Map<String, Integer> map = new HashMap<>();
        String name = null;
        int start = -1;
        for (int i = 0; i <= TABLE.length(); i++) {
            boolean space = i == TABLE.length() || TABLE.charAt(i) == ' ' || TABLE.charAt(i) == '\n';
            if (space) {
                if (start >= 0) {
                    String word = TABLE.substring(start, i);
                    if (name == null) {
                        name = word;
                    } else {
                        map.put(name, Integer.parseInt(word, 16));
                        name = null;
                    }
                    start = -1;
                }
            } else if (start < 0) {
                start = i;
            }
        }
        return Map.copyOf(map);
    }

    static String decode(String bytes) {
        if (bytes.indexOf('&') < 0) {
            return bytes;
        }
        StringBuilder out = new StringBuilder(bytes.length());
        int length = bytes.length();
        int p = 0;
        while (p < length) {
            char c = bytes.charAt(p);
            // a reference needs at least four bytes: "&", a name or number, and ";"
            if (c != '&' || p + 3 >= length) {
                out.append(c);
                p++;
                continue;
            }
            int next;
            int code = -1;
            if (bytes.charAt(p + 1) == '#') {
                next = p + 2;
                boolean hexadecimal = bytes.charAt(next) == 'x' || bytes.charAt(next) == 'X';
                if (hexadecimal) {
                    next++;
                }
                if (next < length && (hexadecimal ? PhpUrls.hex(bytes.charAt(next)) >= 0 : digit(bytes.charAt(next)))) {
                    // C's strtol: base 16 also takes a "0x" before the digits
                    if (hexadecimal
                            && bytes.charAt(next) == '0'
                            && next + 2 < length
                            && (bytes.charAt(next + 1) == 'x' || bytes.charAt(next + 1) == 'X')
                            && PhpUrls.hex(bytes.charAt(next + 2)) >= 0) {
                        next += 2;
                    }
                    long value = 0;
                    boolean overflow = false;
                    while (next < length
                            && (hexadecimal ? PhpUrls.hex(bytes.charAt(next)) >= 0 : digit(bytes.charAt(next)))) {
                        int d = hexadecimal ? PhpUrls.hex(bytes.charAt(next)) : bytes.charAt(next) - '0';
                        if (!overflow) {
                            value = value * (hexadecimal ? 16 : 10) + d;
                            overflow = value > 0x10FFFF;
                        }
                        next++;
                    }
                    if (next < length && bytes.charAt(next) == ';' && !overflow && allowed((int) value)) {
                        code = (int) value;
                    }
                }
            } else {
                next = p + 1;
                while (next < length && alnum(bytes.charAt(next))) {
                    next++;
                }
                if (next < length && bytes.charAt(next) == ';' && next > p + 1 && next - p - 1 <= LONGEST) {
                    Integer named = NAMED.get(bytes.substring(p + 1, next));
                    if (named != null) {
                        code = named;
                    }
                }
            }
            if (code < 0) {
                // copy what was read and go on after it
                out.append(bytes, p, next);
                p = next;
                continue;
            }
            byte[] utf8 = new String(Character.toChars(code)).getBytes(StandardCharsets.UTF_8);
            for (byte b : utf8) {
                out.append((char) (b & 0xFF));
            }
            p = next + 1;
        }
        return out.toString();
    }

    /**
     * The code points PHP decodes from a numeric reference in HTML 4.01: tab, line feed, carriage return, printable
     * ASCII, and everything from U+00A0 up but the surrogates.
     */
    private static boolean allowed(int cp) {
        return (cp >= 0x20 && cp <= 0x7E)
                || cp == 0x0A
                || cp == 0x09
                || cp == 0x0D
                || (cp >= 0xA0 && cp <= 0xD7FF)
                || (cp >= 0xE000 && cp <= 0x10FFFF);
    }

    private static boolean digit(char c) {
        return c >= '0' && c <= '9';
    }

    private static boolean alnum(char c) {
        return digit(c) || (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }
}
