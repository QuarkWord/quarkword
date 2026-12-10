package org.quarkword.posts;

import java.util.Objects;

/**
 * WordPress's password form for a protected post ({@code get_the_password_form}, in its classic markup or in the
 * markup WordPress writes under a block theme), shown in place of the content until the visitor's post-password cookie
 * holds the post's password. It posts the password to
 * {@code wp-login.php?action=postpass} with the post's permalink as {@code redirect_to}; after a wrong password it
 * shows WordPress's invalid-password notice. The addresses are attribute-escaped; nothing of the post but its id is
 * written.
 */
public final class PasswordForms {

    /** The excerpt WordPress gives a post whose password the visitor has not entered. */
    public static final String PROTECTED_EXCERPT = "There is no excerpt because this is a protected post.";

    private PasswordForms() {}

    /**
     * The form for {@code post}: {@code loginUrl} is the site's {@code wp-login.php} address in the login scheme,
     * {@code permalink} the post's; {@code invalid} adds the invalid-password notice.
     */
    public static String html(PostSnapshot post, String loginUrl, String permalink, boolean invalid) {
        return html(post, loginUrl, permalink, invalid, false);
    }

    /**
     * The form for {@code post} as {@link #html(PostSnapshot, String, String, boolean)} writes it; with {@code
     * blockTheme}, the submit input gets the class {@code wp-block-button__link wp-element-button} and is wrapped in
     * {@code <span class="wp-block-button">…</span>}, as WordPress writes it for a block theme. WordPress also queues the
     * {@code wp-block-button} stylesheet then; that is the caller's to do.
     */
    public static String html(
            PostSnapshot post, String loginUrl, String permalink, boolean invalid, boolean blockTheme) {
        Objects.requireNonNull(post, "post");
        Objects.requireNonNull(loginUrl, "loginUrl");
        Objects.requireNonNull(permalink, "permalink");
        String field = "pwbox-" + post.id().value();
        StringBuilder html = new StringBuilder(640);
        html.append("<form action=\"")
                .append(escape(loginUrl + "?action=postpass"))
                .append("\" class=\"post-password-form")
                .append(invalid ? " password-form-error" : "")
                .append("\" method=\"post\">")
                .append("<input type=\"hidden\" name=\"redirect_to\" value=\"")
                .append(escape(permalink))
                .append("\" />");
        if (invalid) {
            html.append("<div class=\"post-password-form-invalid-password\" role=\"alert\"><p id=\"error-")
                    .append(field)
                    .append("\">Invalid password.</p></div>");
        }
        html.append("\n\t<p>This content is password-protected. To view it, please enter the password below.</p>")
                .append("\n\t<p><label for=\"")
                .append(field)
                .append("\">Password: <input name=\"post_password\" id=\"")
                .append(field)
                .append("\" type=\"password\" spellcheck=\"false\" required size=\"20\"");
        if (invalid) {
            html.append(" aria-describedby=\"error-").append(field).append('"');
        }
        html.append(" /></label> ");
        if (blockTheme) {
            html.append("<span class=\"wp-block-button\"><input type=\"submit\" name=\"Submit\"")
                    .append(" class=\"wp-block-button__link wp-element-button\" value=\"Enter\" /></span>");
        } else {
            html.append("<input type=\"submit\" name=\"Submit\" value=\"Enter\" />");
        }
        html.append("</p></form>\n\t");
        return html.toString();
    }

    /**
     * The text with {@code <}, {@code >}, {@code "} and {@code '} written as entities, and every {@code &} that does
     * not already start an entity ({@code &name;}, {@code &#123;}, {@code &#x1f;}) as {@code &amp;}.
     */
    static String escape(String text) {
        StringBuilder out = new StringBuilder(text.length() + 16);
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                case '\'' -> out.append("&#039;");
                case '&' -> out.append(entityAt(text, i) ? "&" : "&amp;");
                default -> out.append(c);
            }
        }
        return out.toString();
    }

    /** Whether an entity starts at {@code at} (an {@code &}): a name, a decimal or a hexadecimal number, then {@code ;}. */
    private static boolean entityAt(String text, int at) {
        int i = at + 1;
        int start;
        if (i < text.length() && text.charAt(i) == '#') {
            i++;
            boolean hex = i < text.length() && (text.charAt(i) == 'x' || text.charAt(i) == 'X');
            if (hex) {
                i++;
            }
            start = i;
            while (i < text.length() && i - start < 10 && (hex ? hexDigit(text.charAt(i)) : digit(text.charAt(i)))) {
                i++;
            }
        } else {
            start = i;
            while (i < text.length() && i - start < 32 && (letter(text.charAt(i)) || digit(text.charAt(i)))) {
                i++;
            }
            if (i > start && !letter(text.charAt(start))) {
                return false;
            }
        }
        return i > start && i < text.length() && text.charAt(i) == ';';
    }

    private static boolean letter(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }

    private static boolean digit(char c) {
        return c >= '0' && c <= '9';
    }

    private static boolean hexDigit(char c) {
        return digit(c) || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
    }
}
