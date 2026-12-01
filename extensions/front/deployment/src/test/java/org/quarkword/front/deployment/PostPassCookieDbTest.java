package org.quarkword.front.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import io.restassured.RestAssured;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import jakarta.inject.Inject;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;

/**
 * The per-post unlock check the front page and the REST API read, the posts module's {@code PostPassCookie} as the
 * front module serves it, over HTTP on a single site: a post without a password (none, or {@code 0}) is always
 * unlocked; a post with one only by a request whose {@code wp-postpass_} cookie holds the hash of that password, and
 * then every post with the same password is. On both databases.
 */
class PostPassCookieDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = FrontApp.with(PostPassCookieDbTest.class, UnlocksProbe.class);

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    static String host;
    static PostId open;
    static PostId zero;
    static PostId locked;
    static PostId sameWord;
    static PostId otherWord;

    @BeforeEach
    void cast() {
        if (open != null) {
            return;
        }
        host = "localhost:" + RestAssured.port;
        String home = "http://" + host;
        TestData.textOption(dataSource, TestData.MAIN, "home", home);
        TestData.textOption(dataSource, TestData.MAIN, "siteurl", home);
        TestData.textOption(dataSource, TestData.MAIN, "permalink_structure", "");
        open = post("open-post", "");
        zero = post("zero-post", "0");
        locked = post("locked-post", "s3");
        sameWord = post("same-word", "s3");
        otherWord = post("other-word", "other");
    }

    private PostId post(String slug, String password) {
        PostId id = TestData.post(
                dataSource, TestData.MAIN, "post", "publish", slug, null, null, "2026-06-01T10:00:00Z", false);
        Jdbc.update(dataSource, "update qw_post set password = ? where id = ?", password, id.value());
        return id;
    }

    /** The {@code name=value} pair of the post-password cookie the postpass action sets for {@code password}. */
    private static String cookie(String password) {
        Response response = Http.at(host, null)
                .contentType("application/x-www-form-urlencoded")
                .body("post_password=" + password)
                .post("/wp-login.php?action=postpass");
        List<String> lines = response.headers().getValues("Set-Cookie");
        assertThat(lines).hasSize(1);
        return lines.get(0).substring(0, lines.get(0).indexOf(';'));
    }

    private static String probe(PostId post, String cookie) {
        RequestSpecification spec = Http.at(host, null);
        if (cookie != null) {
            spec = spec.header("Cookie", cookie);
        }
        return spec.get("/probe-unlocks/" + post.value())
                .then()
                .statusCode(200)
                .extract()
                .asString();
    }

    @Test
    void postsWithoutAPasswordAreAlwaysUnlocked() {
        assertThat(probe(open, null)).isEqualTo("true");
        assertThat(probe(zero, null)).isEqualTo("true");
        assertThat(probe(open, cookie("x"))).isEqualTo("true");
    }

    @Test
    void aPasswordedPostIsUnlockedOnlyByTheHashOfItsPassword() {
        assertThat(probe(locked, null)).isEqualTo("false");
        String right = cookie("s3");
        assertThat(probe(locked, right)).isEqualTo("true");
        assertThat(probe(sameWord, right)).isEqualTo("true");
        assertThat(probe(otherWord, right)).isEqualTo("false");
        assertThat(probe(locked, cookie("S3"))).isEqualTo("false");
    }
}
