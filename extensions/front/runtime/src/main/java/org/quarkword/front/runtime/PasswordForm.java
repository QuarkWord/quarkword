package org.quarkword.front.runtime;

import org.quarkword.posts.PasswordForms;
import org.quarkword.posts.PostSnapshot;

/**
 * WordPress's password form for a protected post, as the posts module writes it ({@link PasswordForms}): front pages
 * show it in place of the content until the visitor's post-password cookie holds the post's password.
 */
public final class PasswordForm {

    /** The excerpt WordPress gives a post whose password the visitor has not entered. */
    public static final String PROTECTED_EXCERPT = PasswordForms.PROTECTED_EXCERPT;

    private PasswordForm() {}

    /**
     * The form for {@code post}: {@code loginUrl} is the site's {@code wp-login.php} address in the login scheme,
     * {@code permalink} the post's; {@code invalid} adds the invalid-password notice.
     */
    public static String html(PostSnapshot post, String loginUrl, String permalink, boolean invalid) {
        return PasswordForms.html(post, loginUrl, permalink, invalid);
    }

    /**
     * The form for {@code post} as {@link #html(PostSnapshot, String, String, boolean)} writes it; with {@code
     * blockTheme}, its submit button is wrapped as WordPress wraps it under a block theme.
     */
    public static String html(
            PostSnapshot post, String loginUrl, String permalink, boolean invalid, boolean blockTheme) {
        return PasswordForms.html(post, loginUrl, permalink, invalid, blockTheme);
    }
}
