package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.coreblocks.deployment.LoginoutRequests.Request;

/**
 * {@code core/loginout} on both databases, with the values WordPress 7.1.3 gives for the same request after
 * {@code wp()}: the address is the request's as WordPress reads it (slashed by {@code wp_magic_quotes}), and the host
 * is the one the request named. The log-out link carries no {@code _wpnonce}, where WordPress adds one, and the
 * log-in form is the log-in link. The test site's {@code wp-login.php} is written as WordPress's
 * {@code http://example.org/wp-login.php}.
 */
class LoginoutDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            LoginoutDbTest.class,
            CoreRenders.class,
            TestMainQueries.class,
            LoginoutRequests.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class);

    private static final String LOGIN = "http://example.org/wp-login.php";

    @Inject
    TestMainQueries queries;

    @Inject
    Pipeline pipeline;

    @Test
    void loggedOut() {
        // the address as a page reads it: WordPress slashes the quote, so it is %5C%22 in the link
        assertThat(render(Request.visitor("/?p=5&x=%3Ca%3E\\\""), "<!-- wp:loginout /-->"))
                .isEqualTo(
                        "<div class=\"logged-out wp-block-loginout\"><a href=\"http://example.org/wp-login.php"
                                + "?redirect_to=http%3A%2F%2Fexample.org%2F%3Fp%3D5%26x%3D%253Ca%253E%5C%22\">Log in</a></div>");
        assertThat(render(Request.visitor("/?a=\\'b&c=d\\\\e"), "<!-- wp:loginout /-->"))
                .isEqualTo("<div class=\"logged-out wp-block-loginout\"><a href=\"http://example.org/wp-login.php"
                        + "?redirect_to=http%3A%2F%2Fexample.org%2F%3Fa%3D%5C%27b%26c%3Dd%5C%5Ce\">Log in</a></div>");
        // the bare log-in address without the current one
        assertThat(render(Request.visitor("/?p=5"), "<!-- wp:loginout {\"redirectToCurrent\":false} /-->"))
                .isEqualTo("<div class=\"logged-out wp-block-loginout\"><a href=\"http://example.org/wp-login.php\">"
                        + "Log in</a></div>");
        // an empty address is the host alone
        assertThat(render(Request.visitor(""), "<!-- wp:loginout /-->"))
                .isEqualTo("<div class=\"logged-out wp-block-loginout\"><a href=\"http://example.org/wp-login.php"
                        + "?redirect_to=http%3A%2F%2Fexample.org\">Log in</a></div>");
        // UTF-8, an encoded byte, a raw angle bracket, a plus and a fragment, each url-encoded once
        assertThat(render(Request.visitor("/caf%C3%A9/é?<b>&q=a+b%20c#f"), "<!-- wp:loginout /-->"))
                .isEqualTo("<div class=\"logged-out wp-block-loginout\"><a href=\"http://example.org/wp-login.php"
                        + "?redirect_to=http%3A%2F%2Fexample.org%2Fcaf%25C3%25A9%2F%C3%A9%3F%3Cb%3E%26q%3Da%2Bb%2520c"
                        + "%23f\">Log in</a></div>");
    }

    /**
     * {@code loginout}, {@code login_url} and {@code logout_url} have no hook point here, so the block
     * writes WordPress's own addresses, as WordPress writes them without a filter (php); the log-out link's shape is
     * {@link #loggedIn}'s.
     */
    @Test
    void onlyTheBlocksOwnAddressesApply() {
        assertThat(render(
                        Request.visitor("/?p=5"),
                        "<!-- wp:loginout /--><!-- wp:loginout {\"redirectToCurrent\":false} /-->"))
                .isEqualTo("<div class=\"logged-out wp-block-loginout\"><a href=\"http://example.org/wp-login.php"
                        + "?redirect_to=http%3A%2F%2Fexample.org%2F%3Fp%3D5\">Log in</a></div><div class=\"logged-out"
                        + " wp-block-loginout\"><a href=\"http://example.org/wp-login.php\">Log in</a></div>");
    }

    @Test
    void loggedIn() {
        assertThat(render(Request.user("/hello/"), "<!-- wp:loginout /-->"))
                .isEqualTo("<div class=\"logged-in wp-block-loginout\"><a href=\"http://example.org/wp-login.php"
                        + "?action=logout&#038;redirect_to=http%3A%2F%2Fexample.org%2Fhello%2F\">Log out</a></div>");
        assertThat(render(Request.user("/hello/"), "<!-- wp:loginout {\"redirectToCurrent\":false} /-->"))
                .isEqualTo("<div class=\"logged-in wp-block-loginout\"><a href=\"http://example.org/wp-login.php"
                        + "?action=logout\">Log out</a></div>");
    }

    @Test
    void formRendersTheLink() {
        // a visitor gets the log-in link where WordPress prints its form; the form's class stays
        assertThat(render(Request.visitor("/page/"), "<!-- wp:loginout {\"displayLoginAsForm\":true} /-->"))
                .isEqualTo("<div class=\"logged-out has-login-form wp-block-loginout\"><a href=\""
                        + "http://example.org/wp-login.php?redirect_to=http%3A%2F%2Fexample.org%2Fpage%2F\">Log in</a>"
                        + "</div>");
        // a logged-in user gets the log-out link, without the class
        assertThat(render(Request.user("/"), "<!-- wp:loginout {\"displayLoginAsForm\":true} /-->"))
                .isEqualTo("<div class=\"logged-in wp-block-loginout\"><a href=\"http://example.org/wp-login.php"
                        + "?action=logout&#038;redirect_to=http%3A%2F%2Fexample.org%2F\">Log out</a></div>");
        // the form's class before the block's own classes and anchor
        assertThat(render(
                        Request.visitor("/page/"),
                        "<!-- wp:loginout {\"displayLoginAsForm\":true,\"className\":\"x\",\"anchor\":\"a\"} /-->"))
                .startsWith("<div class=\"logged-out has-login-form x wp-block-loginout\" id=\"a\"><a href=\"");
    }

    @Test
    void wrapperClasses() {
        assertThat(render(
                        Request.visitor("/"),
                        "<!-- wp:loginout {\"className\":\"x y\",\"anchor\":\"a\",\"fontSize\":\"small\"} /-->"))
                .isEqualTo("<div class=\"logged-out x y wp-block-loginout has-small-font-size\" id=\"a\"><a href=\""
                        + "http://example.org/wp-login.php?redirect_to=http%3A%2F%2Fexample.org%2F\">Log in</a></div>");
    }

    @Test
    void schemeAndHost() {
        // https from the request's scheme (the log-in address's own scheme is the front end's)
        assertThat(render(Request.visitor("/?p=5").overHttps(), "<!-- wp:loginout /-->"))
                .contains("?redirect_to=https%3A%2F%2Fexample.org%2F%3Fp%3D5\">Log in</a></div>");
        assertThat(render(Request.user("/a/").overHttps(), "<!-- wp:loginout /-->"))
                .contains("?action=logout&#038;redirect_to=https%3A%2F%2Fexample.org%2Fa%2F\">Log out</a></div>");
        // the host as the request named it, not the site's address; slashed as WordPress slashes the server values
        assertThat(render(Request.visitor("/x/").withHost("Example.ORG:8080"), "<!-- wp:loginout /-->"))
                .isEqualTo("<div class=\"logged-out wp-block-loginout\"><a href=\"http://example.org/wp-login.php"
                        + "?redirect_to=http%3A%2F%2FExample.ORG%3A8080%2Fx%2F\">Log in</a></div>");
        assertThat(render(Request.visitor("/x/").withHost("ex\"a\\b"), "<!-- wp:loginout /-->"))
                .isEqualTo("<div class=\"logged-out wp-block-loginout\"><a href=\"http://example.org/wp-login.php"
                        + "?redirect_to=http%3A%2F%2Fex%5C%22a%5C%5Cb%2Fx%2F\">Log in</a></div>");
        assertThat(render(Request.visitor("/x/").withHost("a'b"), "<!-- wp:loginout /-->"))
                .isEqualTo("<div class=\"logged-out wp-block-loginout\"><a href=\"http://example.org/wp-login.php"
                        + "?redirect_to=http%3A%2F%2Fa%5C%27b%2Fx%2F\">Log in</a></div>");
        // a render that names no host: WordPress writes the scheme and the address alone
        assertThat(render(Request.visitor("/x/").withoutHost(), "<!-- wp:loginout /-->"))
                .isEqualTo("<div class=\"logged-out wp-block-loginout\"><a href=\"http://example.org/wp-login.php"
                        + "?redirect_to=http%3A%2F%2F%2Fx%2F\">Log in</a></div>");
    }

    /** {@code markup} rendered as {@code request}, the test site's log-in address written as WordPress's. */
    private String render(Request request, String markup) {
        String login = CoreRenders.inRequest(scope -> queries.loginUrl()).html();
        return LoginoutRequests.renderHere(pipeline, queries, request, markup).replace(login, LOGIN);
    }
}
