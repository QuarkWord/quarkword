package org.quarkword.front.runtime;

import org.quarkword.posts.PostSnapshot;

/**
 * WordPress's password form as the fallback page writes it in place of a protected post's content. With the
 * blocks-render module it is that module's {@code get_the_password_form}, which follows the theme (under a block theme
 * the button is wrapped as a button block and its stylesheet is queued); without it, the classic markup.
 */
public interface FallbackPasswordForm {

    /** The form for {@code post}; {@code invalid} when the request came back from a wrong password for it. */
    String html(PostSnapshot post, boolean invalid);
}
