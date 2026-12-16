package org.quarkword.coreblocks.runtime.blocks;

import java.util.SplittableRandom;
import org.quarkword.blocksrender.RenderScope;

/**
 * WordPress's {@code antispambot} with its defaults, for one request: each character of an e-mail address written as
 * it is or as a decimal character reference ({@code &#97;}), drawn at random as WordPress draws it, and every
 * {@code @} as {@code &#64;}. The draws come from a random generator of the request's own, kept in its render scope,
 * so two links to one address differ in their encoding only. The address is one {@code is_email} accepted, so each
 * character is one byte; the output is at most six times as long as the address.
 */
final class AntiSpamBot {

    private final SplittableRandom random = new SplittableRandom();

    private AntiSpamBot() {}

    /** The request's encoder. */
    static AntiSpamBot of(RenderScope scope) {
        return scope.slot(AntiSpamBot.class, AntiSpamBot::new);
    }

    /** {@code address} encoded. */
    synchronized String encode(String address) {
        StringBuilder out = new StringBuilder(address.length() * 6);
        for (int i = 0; i < address.length(); i++) {
            char c = address.charAt(i);
            if (c == '@' || random.nextBoolean()) {
                out.append("&#").append((int) c).append(';');
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }
}
