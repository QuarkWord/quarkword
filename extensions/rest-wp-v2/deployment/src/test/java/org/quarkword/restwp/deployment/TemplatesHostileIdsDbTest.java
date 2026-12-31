package org.quarkword.restwp.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.quarkword.restwp.deployment.TestData.MAIN;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.QuarkusExtensionTest;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.restwp.deployment.RawHttp.Reply;

/**
 * Template ids and lookup slugs with hostile bytes, through the template routes as an anonymous caller and as the
 * administrator: each answers 404 ({@code rest_no_route} where the template id expression does not take the decoded
 * path's id, {@code rest_template_not_found} where it does), 401 before anything is looked up, or the lookup's
 * answer, never an error of the server, each within its bound; the view is asked only for the id WordPress's routes
 * read (the path decoded once, {@code +} as a space, a single last slash doubled), so what it finds stays its own
 * business (the theme module's view keeps every file inside the theme's folders). Expected answers: php run of the
 * routes on the same ids, decoded once as the route arrives.
 *
 * <p>Over HTTP WordPress matches its route against the path as sent and decodes the id afterwards, so an encoded
 * character the expression refuses ({@code %2e}, {@code %20}) still gives WordPress an id, and an encoded NUL
 * ({@code a%00b}) makes WordPress 7.1.3 fail with a PHP error (500); this server matches the decoded path, which no
 * route takes. A name that climbs out of a theme folder and back into it ({@code ../templates/index}) is that
 * theme file to WordPress and to the theme module's view alike; a name that climbs out of the theme finds nothing.
 */
class TemplatesHostileIdsDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = RestApp.singleSite(
            TemplatesHostileIdsDbTest.class,
            FakeBlockTemplatesView.class,
            FakeBlockTemplatesView.Installed.class,
            RawHttp.class,
            RawHttp.Reply.class);

    static final ObjectMapper MAPPER = new ObjectMapper();

    static final String NO_ROUTE = "{\"code\":\"rest_no_route\",\"message\":\"No route was found matching the URL and"
            + " request method.\",\"data\":{\"status\":404}}";

    static final String NOT_FOUND = "{\"code\":\"rest_template_not_found\",\"message\":\"No templates exist with that"
            + " id.\",\"data\":{\"status\":404}}";

    static final String CANNOT_MANAGE = "{\"code\":\"rest_cannot_manage_templates\",\"message\":\"Sorry, you are not"
            + " allowed to access the templates on this site.\",\"data\":{\"status\":401}}";

    /** The bound of one request (at least eight times the time measured on a developer host, in whole seconds). */
    static final long REQUEST_BOUND_SECONDS = 6;

    static AgroalDataSource data;
    static long alice;

    @BeforeAll
    static void members() {
        data = Jdbc.dataSource();
        alice = TestData.memberOfMain(data, "administrator").value();
        Jdbc.option(MAIN, "stylesheet", "\"qwrest\"");
    }

    @Test
    void idsStayInsideTheTheme() {
        // the id in the URL (decoded once by the server, as WordPress's route sees it), and the id the view is asked
        // for, or null where WordPress's route expression does not take it
        String[][] ids = {
            {"qwrest//%2e%2e/%2e%2e/etc/passwd", null},
            {"qwrest//%252e%252e/x", "qwrest//%2e%2e//x"},
            {"qwrest//%252e%252e/templates/index", "qwrest//%2e%2e/templates//index"},
            {"%2e%2e/templates//index", "../templates//index"},
            {"qwrest//a%2500b", "qwrest//a%00b"},
            {"qwrest//a%00b", null},
            {"qwrest//a%01b", null},
            {"qwrest//" + "a".repeat(2000), "qwrest//" + "a".repeat(2000)},
            // a route past 2048 bytes matches no route here (a documented bound); WordPress answers its 404
            {"qwrest//" + "a".repeat(3000), null},
            {"qwrest//header", "qwrest//header"},
            {"a//b//c", "a//b//c"},
            {"//single", null},
            {"q", null},
            {"qwrest//a%20b", null},
            {"qwrest:x//single", null},
            {"qwrest//caf%C3%A9", null},
            {"qwrest//sin.gle", null},
            {"x" + "/".repeat(2000) + "y", "x" + "/".repeat(2000) + "y"},
            {"qwrest//" + "a/".repeat(1000) + "b", "qwrest//" + "a/".repeat(999) + "a//b"},
            {"qwrest//%25", "qwrest//%"},
            {"qwrest//%25zz", "qwrest//%zz"},
            {"qwrest//%25e2%2582%25ac", "qwrest//%e2%82%ac"}
        };
        for (String[] id : ids) {
            Reply anonymous = bounded("/templates/" + id[0], 0);
            if (id[1] == null) {
                assertThat(compact(anonymous)).as(id[0]).isEqualTo(NO_ROUTE);
                assertThat(compact(bounded("/templates/" + id[0], alice)))
                        .as(id[0])
                        .isEqualTo(NO_ROUTE);
                continue;
            }
            assertThat(anonymous.status()).as(id[0]).isEqualTo(401);
            assertThat(compact(anonymous)).as(id[0]).isEqualTo(CANNOT_MANAGE);
            FakeBlockTemplatesView.CALLS.clear();
            Reply admin = bounded("/templates/" + id[0], alice);
            assertThat(admin.status()).as(id[0]).isEqualTo(404);
            assertThat(compact(admin)).as(id[0]).isEqualTo(NOT_FOUND);
            assertThat(new ArrayList<>(FakeBlockTemplatesView.CALLS))
                    .as(id[0])
                    .containsExactly("template wp_template " + id[1]);
        }
        // lookups of any bytes reach the view as their slug, and answer {} when it finds nothing (the longest slug
        // within the HTTP server's request line)
        List<String> slugs =
                List.of("single%01post", "a-".repeat(1900) + "b", "..%2F..%2Fetc", "x&template_prefix=..%2F%00");
        for (String slug : slugs) {
            Reply lookup = bounded("/templates/lookup?slug=" + slug, alice);
            assertThat(lookup.status()).isEqualTo(200);
            assertThat(RawHttp.body(lookup)).isEqualTo("{}");
        }
        assertThat(FakeBlockTemplatesView.CALLS)
                .contains("lookup single\u0001post is_custom=false prefix=-")
                .contains("lookup ../../etc is_custom=false prefix=-")
                .contains("lookup x is_custom=false prefix=../\u0000");
    }

    /** The route requested as it is (an HTTP client would merge its double slashes), within the bound. */
    static Reply bounded(String route, long user) {
        return assertTimeoutPreemptively(
                Duration.ofSeconds(REQUEST_BOUND_SECONDS),
                () -> RawHttp.get("/wp-json/wp/v2" + route, user == 0 ? null : "test-" + user));
    }

    static String compact(Reply answer) {
        try {
            return MAPPER.readTree(RawHttp.body(answer)).toString();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
