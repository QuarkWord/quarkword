package org.quarkword.theme.runtime.qute;

import io.quarkus.qute.RawString;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Objects;

/**
 * The stand-ins a page's shell prints for its head and its footer while the page renders in one pass: each a random
 * 128-bit value of the page, written in hexadecimal between two NUL characters, so no text of the page can hold it by
 * chance or on purpose. Once the pass is done and the head and the footer are assembled, {@link #fill} puts them where
 * the shell printed their stand-ins, every time it printed them.
 */
public final class PageTokens {

    private static final char MARK = '\u0000';
    private static final String HEAD = "head-";
    private static final String FOOTER = "footer-";

    private final String nonce;

    private PageTokens(String nonce) {
        this.nonce = nonce;
    }

    /** New stand-ins for one page, drawn from {@code random}. */
    public static PageTokens create(SecureRandom random) {
        byte[] bytes = new byte[16];
        Objects.requireNonNull(random, "random").nextBytes(bytes);
        return new PageTokens(HexFormat.of().formatHex(bytes));
    }

    /** What the shell prints for {@code {head}}. */
    public RawString head() {
        return new RawString(token(HEAD));
    }

    /** What the shell prints for {@code {footer}}. */
    public RawString footer() {
        return new RawString(token(FOOTER));
    }

    /**
     * {@code page} with each stand-in replaced: the head's by {@code head}, the footer's by {@code footer}. The page is
     * read once, so text put in is never read again for a stand-in.
     */
    public String fill(String page, String head, String footer) {
        String headToken = token(HEAD);
        String footerToken = token(FOOTER);
        StringBuilder out = new StringBuilder(page.length() + head.length() + footer.length());
        int from = 0;
        int at = page.indexOf(MARK);
        while (at >= 0) {
            if (page.startsWith(headToken, at)) {
                out.append(page, from, at).append(head);
                from = at + headToken.length();
            } else if (page.startsWith(footerToken, at)) {
                out.append(page, from, at).append(footer);
                from = at + footerToken.length();
            } else {
                // a NUL of the page's own text: kept as it is
                out.append(page, from, at + 1);
                from = at + 1;
            }
            at = page.indexOf(MARK, from);
        }
        return out.append(page, from, page.length()).toString();
    }

    private String token(String kind) {
        return MARK + kind + nonce + MARK;
    }
}
