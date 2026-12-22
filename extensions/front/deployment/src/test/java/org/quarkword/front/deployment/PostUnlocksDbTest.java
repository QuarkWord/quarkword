package org.quarkword.front.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.Arc;
import io.quarkus.arc.ManagedContext;
import io.quarkus.test.QuarkusExtensionTest;
import io.restassured.RestAssured;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteId;
import org.quarkword.front.PostUnlocks;
import org.quarkword.persistence.runtime.SiteDefaults;
import org.quarkword.posts.PostSnapshot;

/**
 * Whether a request unlocks a post ({@code post_password_required} negated), on a multisite network, on both databases:
 * the request's post-password cookie holds the hash of one password and unlocks every post with that password, and
 * none with another; a post without a password is always unlocked. The cookie is the network's (named after the main
 * site's address), so it unlocks a post of another site of the network with the same password, as WordPress's network
 * cookie does; a cookie named after another address unlocks nothing. Outside a request nothing is unlocked but a post
 * without a password, and nothing throws.
 */
class PostUnlocksDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = FrontApp.multisite(PostUnlocksDbTest.class, Probe.class);

    /** {@code md5("http://wp.test/")}: the network's cookie, named after the main site's address and a slash. */
    static final String NETWORK_NAME = "wp-postpass_f247b58bb6fdc61f0d164edf55afad99";

    /**
     * Answers whether {@link PostUnlocks} unlocks a post of a site for the probing request; the post (of any site) is
     * read past the site filter, as the request's site never sees another site's rows. The answer ends with the id of the
     * request's site: {@code true@1}.
     */
    @Path("/probe-post-unlocks")
    @Produces(MediaType.TEXT_PLAIN)
    public static class Probe {

        @Inject
        PostUnlocks unlocks;

        @Inject
        @DataSource("quarkword")
        AgroalDataSource dataSource;

        @Inject
        SiteContext current;

        @GET
        @Path("/{site}/{id}")
        public String unlocked(@PathParam("site") long site, @PathParam("id") long id) {
            String password = Jdbc.strings(
                            dataSource, "select password from qw_post where site_id = ? and id = ?", site, id)
                    .get(0);
            return unlocks.unlocked(snapshot(SiteId.of(site), PostId.of(id), password)) + "@"
                    + current.siteId().value();
        }
    }

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    PostUnlocks unlocks;

    static String host;
    static String host2;
    static SiteId site2;
    static PostId a;
    static PostId b;
    static PostId c;
    static PostId d;
    static PostId elsewhere;

    @BeforeEach
    void cast() {
        if (a != null) {
            return;
        }
        host = "localhost:" + RestAssured.port;
        TestData.textOption(dataSource, TestData.MAIN, "siteurl", "http://wp.test");
        host2 = "site2.localhost:" + RestAssured.port;
        Jdbc.update(dataSource, "insert into qw_site (domain, path, name) values ('site2.localhost', '/', 'site2')");
        site2 = SiteId.of(
                Jdbc.count(dataSource, "select id from qw_site where domain = 'site2.localhost' and path = '/'"));
        String home2 = "http://" + host2;
        for (Map.Entry<String, com.fasterxml.jackson.databind.JsonNode> option :
                SiteDefaults.forNewSite("site2", home2).entrySet()) {
            TestData.siteOption(
                    dataSource, site2, option.getKey(), option.getValue().toString());
        }
        TestData.textOption(dataSource, site2, "home", home2);
        TestData.textOption(dataSource, site2, "siteurl", home2);
        a = post(TestData.MAIN, "post-a", "pw1");
        b = post(TestData.MAIN, "post-b", "pw2");
        c = post(TestData.MAIN, "post-c", "pw1");
        d = post(TestData.MAIN, "post-d", "");
        elsewhere = post(site2, "post-elsewhere", "pw1");
    }

    private PostId post(SiteId site, String slug, String password) {
        PostId id = TestData.post(dataSource, site, "post", "publish", slug, null, null, "2026-06-01T10:00:00Z", false);
        Jdbc.update(dataSource, "update qw_post set password = ? where id = ?", password, id.value());
        return id;
    }

    /** The {@code name=value} pair of the cookie the {@code postpass} action sets for {@code password}. */
    private static String cookieFor(String password) {
        Response response = Http.at(host, null)
                .contentType("application/x-www-form-urlencoded")
                .body("post_password=" + password + "&redirect_to="
                        + URLEncoder.encode("http://" + host + "/", StandardCharsets.UTF_8))
                .post("/wp-login.php?action=postpass");
        response.then().statusCode(302);
        String set = response.headers().getValues("Set-Cookie").get(0);
        assertThat(set).startsWith(NETWORK_NAME + "=");
        return set.substring(0, set.indexOf(';'));
    }

    /** Whether the main site's request unlocks {@code post} of {@code site}. */
    private static String unlocked(SiteId site, PostId post, String cookie) {
        return unlocked(host, TestData.MAIN, site, post, cookie);
    }

    /** Whether a request of the site at {@code requestHost} ({@code requestSite}) unlocks {@code post} of {@code site}. */
    private static String unlocked(String requestHost, SiteId requestSite, SiteId site, PostId post, String cookie) {
        var spec = Http.at(requestHost, null);
        if (cookie != null) {
            spec.header("Cookie", cookie);
        }
        String answer = spec.get("/probe-post-unlocks/" + site.value() + "/" + post.value())
                .then()
                .statusCode(200)
                .extract()
                .asString();
        assertThat(answer).endsWith("@" + requestSite.value());
        return answer.substring(0, answer.indexOf('@'));
    }

    @Test
    void aCookieUnlocksEveryPostWithItsPassword() {
        String pw1 = cookieFor("pw1");
        assertThat(unlocked(TestData.MAIN, a, pw1)).isEqualTo("true");
        assertThat(unlocked(TestData.MAIN, b, pw1)).isEqualTo("false");
        assertThat(unlocked(TestData.MAIN, c, pw1)).isEqualTo("true");
        assertThat(unlocked(TestData.MAIN, d, pw1)).isEqualTo("true");
        // among other cookies, in a second header
        assertThat(unlocked(TestData.MAIN, a, "x=1; " + pw1)).isEqualTo("true");
    }

    @Test
    void noCookieUnlocksOnlyPostsWithoutAPassword() {
        assertThat(unlocked(TestData.MAIN, a, null)).isEqualTo("false");
        assertThat(unlocked(TestData.MAIN, b, null)).isEqualTo("false");
        assertThat(unlocked(TestData.MAIN, d, null)).isEqualTo("true");
    }

    @Test
    void theNetworksCookieUnlocksAnotherSitesPostWithTheSamePassword() {
        String pw1 = cookieFor("pw1");
        // the main site's cookie, on the second site's own request
        assertThat(unlocked(host2, site2, site2, elsewhere, pw1)).isEqualTo("true");
        assertThat(unlocked(host2, site2, site2, elsewhere, cookieFor("pw2"))).isEqualTo("false");
        assertThat(unlocked(host2, site2, site2, elsewhere, null)).isEqualTo("false");
        // the same hash under the name a single site at the second site's address would use
        String value = pw1.substring(pw1.indexOf('=') + 1);
        String ownName = "wp-postpass_" + md5Hex("http://" + host2);
        assertThat(unlocked(host2, site2, site2, elsewhere, ownName + "=" + value))
                .isEqualTo("false");
        assertThat(unlocked(TestData.MAIN, a, ownName + "=" + value)).isEqualTo("false");
    }

    @Test
    void outsideARequestOnlyPostsWithoutAPasswordAreUnlocked() throws Exception {
        PostSnapshot locked = snapshot(a, "pw1");
        PostSnapshot open = snapshot(d, "");
        PostSnapshot zero = snapshot(d, "0");
        ExecutorService thread = Executors.newSingleThreadExecutor();
        try {
            List<Boolean> outside = CompletableFuture.supplyAsync(
                            () -> {
                                assertThat(Arc.container().requestContext().isActive())
                                        .isFalse();
                                return List.of(
                                        unlocks.unlocked(locked), unlocks.unlocked(open), unlocks.unlocked(zero));
                            },
                            thread)
                    .get(10, TimeUnit.SECONDS);
            assertThat(outside).containsExactly(false, true, true);
            // a request context without an HTTP request (a job's) has no cookie either
            List<Boolean> activated = CompletableFuture.supplyAsync(
                            () -> {
                                ManagedContext context = Arc.container().requestContext();
                                context.activate();
                                try {
                                    return List.of(unlocks.unlocked(locked), unlocks.unlocked(open));
                                } finally {
                                    context.terminate();
                                }
                            },
                            thread)
                    .get(10, TimeUnit.SECONDS);
            assertThat(activated).containsExactly(false, true);
        } finally {
            thread.shutdownNow();
        }
    }

    private static PostSnapshot snapshot(PostId id, String password) {
        return snapshot(TestData.MAIN, id, password);
    }

    /** A published post of {@code site} with {@code password}, as the posts module reads one. */
    static PostSnapshot snapshot(SiteId site, PostId id, String password) {
        Instant at = Instant.parse("2026-06-01T10:00:00Z");
        return new PostSnapshot(
                id,
                site,
                "post",
                "publish",
                "p" + id.value(),
                "P",
                "",
                "",
                Optional.empty(),
                Optional.empty(),
                0,
                Optional.of(at),
                at,
                at,
                "closed",
                "closed",
                password,
                false,
                "",
                Map.of(),
                1);
    }

    private static String md5Hex(String text) {
        try {
            byte[] digest =
                    java.security.MessageDigest.getInstance("MD5").digest(text.getBytes(StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(digest);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
