package org.quarkword.blocksrender.runtime;

import org.quarkword.lib.wpshortcode.Shortcode;

/**
 * A core shortcode that exists only with the media module ({@code audio}, {@code video}): {@link CoreShortcodes}
 * registers it under WordPress's name, and without the media module the name keeps its text. Public for the bean
 * lookup; no compatibility promise.
 */
public interface PlayerShortcode {

    /** The shortcode's name, one of WordPress's core names. */
    String name();

    /** The shortcode's markup in the current render scope. */
    String render(Shortcode shortcode);
}
