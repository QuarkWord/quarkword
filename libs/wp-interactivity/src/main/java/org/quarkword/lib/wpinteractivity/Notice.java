package org.quarkword.lib.wpinteractivity;

import java.util.Objects;

/**
 * A notice WordPress raises with {@code _doing_it_wrong}: the function it names (such as
 * {@code WP_Interactivity_API::state}) and its message. The library returns notices as data and never logs them; the
 * caller decides what to do with them.
 */
public record Notice(String function, String message) {

    public Notice {
        Objects.requireNonNull(function, "function");
        Objects.requireNonNull(message, "message");
    }
}
