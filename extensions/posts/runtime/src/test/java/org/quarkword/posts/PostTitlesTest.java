package org.quarkword.posts;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;

/**
 * {@code get_the_title}'s front-end prefixes, as WordPress 7.1.3 prints them through the post-title block ({@code
 * Protected: Locked} for a post with a password, {@code Private: Mine} for a private post read by an administrator) and
 * through {@code get_the_title} for the other password and status pairs.
 */
class PostTitlesTest {

    static PostSnapshot post(String status, String password) {
        Instant at = Instant.parse("2026-03-05T09:00:00Z");
        return new PostSnapshot(
                PostId.of(10),
                SiteId.of(1),
                "post",
                status,
                "locked",
                "Locked",
                "",
                "",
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
    void aPasswordGivesProtectedAndAPrivatePostPrivate() {
        assertThat(PostTitles.prefixed(post("publish", "secret"), "Locked")).isEqualTo("Protected: Locked");
        assertThat(PostTitles.prefixed(post("private", ""), "Mine")).isEqualTo("Private: Mine");
        assertThat(PostTitles.prefixed(post("publish", ""), "Plain")).isEqualTo("Plain");
    }

    @Test
    void zeroIsNoPasswordAndAPasswordOutranksPrivate() {
        assertThat(PostTitles.prefixed(post("publish", "0"), "Secret recipe")).isEqualTo("Secret recipe");
        assertThat(PostTitles.prefixed(post("private", "0"), "Secret recipe")).isEqualTo("Private: Secret recipe");
        assertThat(PostTitles.prefixed(post("private", "s3"), "Secret recipe")).isEqualTo("Protected: Secret recipe");
        assertThat(PostTitles.prefixed(post("draft", "s3"), "Secret recipe")).isEqualTo("Protected: Secret recipe");
        assertThat(PostTitles.prefixed(post("publish", " "), "Secret recipe")).isEqualTo("Protected: Secret recipe");
        assertThat(PostTitles.prefixed(post("publish", "s3"), "")).isEqualTo("Protected: ");
    }

    @Test
    void theTitleGivenIsPrefixedNotTheStoredOne() {
        // the caller passes the title it prints; the stored one is not read
        assertThat(PostTitles.prefixed(post("publish", "secret"), "Other")).isEqualTo("Protected: Other");
        assertThat(PostTitles.prefixed("Other", "", "private")).isEqualTo("Private: Other");
    }
}
