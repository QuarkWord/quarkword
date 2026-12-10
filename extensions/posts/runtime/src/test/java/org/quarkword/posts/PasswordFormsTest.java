package org.quarkword.posts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.posts.Bounded.bounded;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;

/**
 * The password form of WordPress 7.1.3's {@code get_the_password_form}, classic and under a block theme, as WordPress
 * wrote it for post 9 with {@code siteurl} and {@code home} {@code http://wp.test} (plain permalinks).
 */
class PasswordFormsTest {

    private static final String LOGIN = "http://wp.test/wp-login.php";
    private static final String PERMALINK = "http://wp.test/?p=9";

    static PostSnapshot post(long id, String password) {
        Instant at = Instant.parse("2026-06-01T10:00:00Z");
        return new PostSnapshot(
                PostId.of(id),
                SiteId.of(1),
                "post",
                "publish",
                "secret-recipe",
                "Secret recipe",
                "SECRET CONTENT",
                "SECRET EXCERPT",
                Optional.empty(),
                Optional.empty(),
                0,
                Optional.of(at),
                at,
                at,
                "open",
                "open",
                password,
                false,
                "",
                Map.of(),
                1);
    }

    @Test
    void theFormAsWordPressWritesIt() {
        assertThat(PasswordForms.html(post(9, "s3"), LOGIN, PERMALINK, false))
                .isEqualTo("<form action=\"http://wp.test/wp-login.php?action=postpass\" class=\"post-password-form\""
                        + " method=\"post\"><input type=\"hidden\" name=\"redirect_to\" value=\"http://wp.test/?p=9\""
                        + " />\n\t<p>This content is password-protected. To view it, please enter the password"
                        + " below.</p>\n\t<p><label for=\"pwbox-9\">Password: <input name=\"post_password\""
                        + " id=\"pwbox-9\" type=\"password\" spellcheck=\"false\" required size=\"20\" /></label>"
                        + " <input type=\"submit\" name=\"Submit\" value=\"Enter\" /></p></form>\n\t");
    }

    @Test
    void blockThemeWrapsTheButton() {
        // WordPress's form under a block theme, recorded with the same post and addresses
        assertThat(PasswordForms.html(post(9, "s3"), LOGIN, PERMALINK, false, true))
                .isEqualTo(
                        "<form action=\"http://wp.test/wp-login.php?action=postpass\" class=\"post-password-form\""
                                + " method=\"post\"><input type=\"hidden\" name=\"redirect_to\" value=\"http://wp.test/?p=9\""
                                + " />\n\t<p>This content is password-protected. To view it, please enter the password"
                                + " below.</p>\n\t<p><label for=\"pwbox-9\">Password: <input name=\"post_password\""
                                + " id=\"pwbox-9\" type=\"password\" spellcheck=\"false\" required size=\"20\" /></label>"
                                + " <span class=\"wp-block-button\"><input type=\"submit\" name=\"Submit\""
                                + " class=\"wp-block-button__link wp-element-button\" value=\"Enter\" /></span></p></form>\n\t");
        assertThat(PasswordForms.html(post(9, "s3"), LOGIN, PERMALINK, true, true))
                .endsWith("<span class=\"wp-block-button\"><input type=\"submit\" name=\"Submit\""
                        + " class=\"wp-block-button__link wp-element-button\" value=\"Enter\" /></span></p></form>\n\t")
                .contains(" aria-describedby=\"error-pwbox-9\" /></label>");
        // the classic overload is the classic form
        assertThat(PasswordForms.html(post(9, "s3"), LOGIN, PERMALINK, true, false))
                .isEqualTo(PasswordForms.html(post(9, "s3"), LOGIN, PERMALINK, true));
    }

    @Test
    void theInvalidPasswordForm() {
        assertThat(PasswordForms.html(post(9, "s3"), LOGIN, PERMALINK, true))
                .isEqualTo("<form action=\"http://wp.test/wp-login.php?action=postpass\" class=\"post-password-form"
                        + " password-form-error\" method=\"post\"><input type=\"hidden\" name=\"redirect_to\""
                        + " value=\"http://wp.test/?p=9\" /><div class=\"post-password-form-invalid-password\""
                        + " role=\"alert\"><p id=\"error-pwbox-9\">Invalid password.</p></div>\n\t<p>This content is"
                        + " password-protected. To view it, please enter the password below.</p>\n\t<p><label"
                        + " for=\"pwbox-9\">Password: <input name=\"post_password\" id=\"pwbox-9\" type=\"password\""
                        + " spellcheck=\"false\" required size=\"20\" aria-describedby=\"error-pwbox-9\" /></label>"
                        + " <input type=\"submit\" name=\"Submit\" value=\"Enter\" /></p></form>\n\t");
    }

    @Test
    void theAddressesAreAttributeEscapedAndThePostsTextsNeverAppear() {
        String html = PasswordForms.html(
                post(9, "s3\"><script>"), "http://wp.test/a\"b<c>/wp-login.php", "http://wp.test/?p=9&x=\"'<>", false);
        assertThat(html)
                .startsWith("<form action=\"http://wp.test/a&quot;b&lt;c&gt;/wp-login.php?action=postpass\"")
                .contains("value=\"http://wp.test/?p=9&amp;x=&quot;&#039;&lt;&gt;\"")
                .doesNotContain("<script>")
                .doesNotContain("SECRET")
                .doesNotContain("s3");
    }

    @Test
    void entitiesAlreadyWrittenAreKept() {
        assertThat(PasswordForms.escape("It&#8217;s &amp; &hellip; &#x1F600; & &#; &1; \"q\" 'a'"))
                .isEqualTo("It&#8217;s &amp; &hellip; &#x1F600; &amp; &amp;#; &amp;1; &quot;q&quot; &#039;a&#039;");
    }

    @Test
    void theProtectedExcerpt() {
        assertThat(PasswordForms.PROTECTED_EXCERPT).isEqualTo("There is no excerpt because this is a protected post.");
    }

    @Test
    void aHugeHostileAddressIsEscapedWithinBounds() {
        int size = 1_000_000;
        String permalink = "&#".repeat(size / 4) + "\"<'>".repeat(size / 8) + "&a".repeat(size / 4);
        String html = bounded(
                "password form", permalink.length(), () -> PasswordForms.html(post(9, "s3"), LOGIN, permalink, true));
        assertThat(html).doesNotContain("\"<").contains("&amp;#&amp;#").contains("&quot;&lt;&#039;&gt;");
    }
}
