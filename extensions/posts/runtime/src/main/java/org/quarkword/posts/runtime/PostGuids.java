package org.quarkword.posts.runtime;

import org.quarkword.lib.wpkses.Kses;
import org.quarkword.lib.wpkses.KsesContext;

/**
 * A guid given for a new post, as WordPress's save stores it for every caller: its tags are stripped, it is
 * sanitized as a URL to store (blanks around it go, a blank inside becomes {@code %20}, characters a URL cannot hold
 * are dropped, a URL without scheme that is not relative gets {@code http://}, and a protocol that is not allowed
 * leaves nothing), and it goes through kses, which writes a bare {@code &} as {@code &amp;}. WordPress filters the
 * slashed text, so a backslash is dropped and a NUL leaves a {@code 0}.
 */
final class PostGuids {

    /** The context WordPress's filter runs in: no tag is allowed in it by name, so the data tag set applies. */
    private static final KsesContext GUID = KsesContext.named("pre_post_guid");

    private static final Kses KSES = Kses.wordPress();

    private PostGuids() {}

    /** The stored form of {@code guid}; empty when nothing of it is left, and the post then gets its own link. */
    static String sanitize(String guid) {
        String stripped = Kses.stripAllTags(slashed(guid), false);
        String url = KSES.escUrlRaw(stripped);
        // the kses step sees the text without its slashes and gives it them back; the save then takes them off
        return KSES.sanitize(unslashed(url), GUID);
    }

    /** PHP's {@code addslashes}: a backslash before a quote, a double quote and a backslash; a NUL as {@code \0}. */
    private static String slashed(String text) {
        StringBuilder out = null;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\'' || c == '"' || c == '\\' || c == 0) {
                if (out == null) {
                    out = new StringBuilder(text.length() + 16).append(text, 0, i);
                }
                out.append('\\').append(c == 0 ? '0' : c);
            } else if (out != null) {
                out.append(c);
            }
        }
        return out == null ? text : out.toString();
    }

    /** PHP's {@code stripslashes}: a backslash goes and what follows it stays; {@code \0} is a NUL. */
    private static String unslashed(String text) {
        if (text.indexOf('\\') < 0) {
            return text;
        }
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c != '\\') {
                out.append(c);
            } else if (i + 1 < text.length()) {
                char next = text.charAt(++i);
                out.append(next == '0' ? '\u0000' : next);
            }
        }
        return out.toString();
    }
}
