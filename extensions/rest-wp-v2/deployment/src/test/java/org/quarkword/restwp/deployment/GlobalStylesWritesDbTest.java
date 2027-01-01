package org.quarkword.restwp.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.restwp.deployment.TestData.MAIN;

import io.agroal.api.AgroalDataSource;
import io.quarkus.test.QuarkusExtensionTest;
import io.restassured.response.Response;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;

/**
 * Writes on a global styles post: WordPress's argument checks (for every caller, anonymous included), then the post's
 * lookup and {@code edit_post}, as WordPress answers them (php run of the writes on the same posts); then, for the
 * administrator alone, QuarkWord's refusal, 501 {@code rest_not_implemented}, where WordPress would write, also where
 * WordPress's own write would refuse the custom CSS. Nothing is ever written.
 */
class GlobalStylesWritesDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = RestApp.singleSite(
            GlobalStylesWritesDbTest.class,
            GlobalStylesRoutesDbTest.class,
            FakeGlobalStylesData.class,
            FakeGlobalStylesData.Installed.class,
            PostFixtures.class);

    static final String READ_ONLY =
            "{\"code\":\"rest_not_implemented\",\"message\":\"Global styles are read-only.\",\"data\":"
                    + "{\"status\":501}}";

    static final String CANNOT_EDIT = "{\"code\":\"rest_cannot_edit\",\"message\":\"Sorry, you are not allowed to edit"
            + " this global style.\",\"data\":{\"status\":%d}}";

    static final String NOT_OBJECT = "{\"code\":\"rest_invalid_param\",\"message\":\"Invalid parameter(s): %1$s\","
            + "\"data\":{\"status\":400,\"params\":{\"%1$s\":\"%1$s is not of type object.\"},\"details\":{\"%1$s\":"
            + "{\"code\":\"rest_invalid_type\",\"message\":\"%1$s is not of type object.\",\"data\":{\"param\":"
            + "\"%1$s\"}}}}}";

    static final String TITLE_NOT_TEXT = "{\"code\":\"rest_invalid_param\",\"message\":\"Invalid parameter(s): title\","
            + "\"data\":{\"status\":400,\"params\":{\"title\":\"title[raw] is not of type string.\"},\"details\":"
            + "{\"title\":{\"code\":\"rest_invalid_type\",\"message\":\"title[raw] is not of type string.\",\"data\":"
            + "{\"param\":\"title[raw]\"}}}}}";

    static AgroalDataSource data;
    static long alice;
    static long bob;
    static long dave;
    static long erin;

    @BeforeAll
    static void members() {
        GlobalStylesRoutesDbTest.members();
        data = GlobalStylesRoutesDbTest.data;
        alice = GlobalStylesRoutesDbTest.alice;
        bob = GlobalStylesRoutesDbTest.bob;
        dave = GlobalStylesRoutesDbTest.dave;
        erin = GlobalStylesRoutesDbTest.erin;
        GlobalStylesRoutesDbTest.activate("qwrest");
    }

    @Test
    void hc3ValidationBeforePermission() {
        PostId post = GlobalStylesRoutesDbTest.stylesPost("publish", "Custom Styles", GlobalStylesRoutesDbTest.OWN);
        for (long caller : List.of(0L, erin, bob, alice)) {
            String allow = caller == alice ? "GET, POST, PUT, PATCH" : caller == bob ? "GET" : null;
            GlobalStylesRoutesDbTest.assertAnswer(
                    write(caller, "PUT", post, "{\"styles\":\"x\"}"), 400, String.format(NOT_OBJECT, "styles"), allow);
            GlobalStylesRoutesDbTest.assertAnswer(
                    write(caller, "POST", post, "{\"settings\":5}"), 400, String.format(NOT_OBJECT, "settings"), allow);
            GlobalStylesRoutesDbTest.assertAnswer(
                    write(caller, "PATCH", post, "{\"title\":{\"raw\":5}}"), 400, TITLE_NOT_TEXT, allow);
        }
    }

    @Test
    void hc21PermissionThenRefusal() {
        PostId post = GlobalStylesRoutesDbTest.stylesPost("publish", "Custom Styles", GlobalStylesRoutesDbTest.OWN);
        PostId other = TestData.post(data, MAIN, "post", "publish", "p-" + System.nanoTime(), "P");
        for (long caller : List.of(0L, erin, bob, alice)) {
            for (PostId missing : List.of(PostId.of(99_999_999), other)) {
                GlobalStylesRoutesDbTest.assertAnswer(
                        write(caller, "PUT", missing, "{\"styles\":{}}"),
                        404,
                        GlobalStylesRoutesDbTest.NOT_FOUND,
                        null);
            }
            GlobalStylesRoutesDbTest.assertAnswer(
                    write(caller, "POST", "0", "{}"), 404, GlobalStylesRoutesDbTest.NOT_FOUND, null);
        }
        String body = "{\"styles\":{\"color\":{\"text\":\"#333333\"}}}";
        for (String method : List.of("PUT", "POST", "PATCH")) {
            GlobalStylesRoutesDbTest.assertAnswer(
                    write(0, method, post, body), 401, String.format(CANNOT_EDIT, 401), null);
            GlobalStylesRoutesDbTest.assertAnswer(
                    write(erin, method, post, body), 403, String.format(CANNOT_EDIT, 403), null);
            GlobalStylesRoutesDbTest.assertAnswer(
                    write(dave, method, post, body), 403, String.format(CANNOT_EDIT, 403), "GET");
            GlobalStylesRoutesDbTest.assertAnswer(
                    write(bob, method, post, body), 403, String.format(CANNOT_EDIT, 403), "GET");
            GlobalStylesRoutesDbTest.assertAnswer(
                    write(alice, method, post, body), 501, READ_ONLY, "GET, POST, PUT, PATCH");
        }
    }

    @Test
    void customCssErrorsAreRefusedToo() {
        PostId post = GlobalStylesRoutesDbTest.stylesPost("publish", "Custom Styles", GlobalStylesRoutesDbTest.OWN);
        for (String styles : List.of(
                "{\"css\":\"a{}</style><script>\"}", "{\"css\":\"a{}</styl\"}", "{\"css\":5}", "{\"css\":\"p{}\"}")) {
            GlobalStylesRoutesDbTest.assertAnswer(
                    write(alice, "PUT", post, "{\"styles\":" + styles + "}"), 501, READ_ONLY, "GET, POST, PUT, PATCH");
            // the editor never gets past the capability
            GlobalStylesRoutesDbTest.assertAnswer(
                    write(bob, "PUT", post, "{\"styles\":" + styles + "}"),
                    403,
                    String.format(CANNOT_EDIT, 403),
                    "GET");
        }
    }

    @Test
    void writesToAnIdThatIsNotPlainDigitsAreRefusedToo() {
        // php run: the write route takes any digits and slashes and reads the id as an integer, so the checks pass on
        // the post and WordPress's handler then fails the write with 400 invalid_post; QuarkWord refuses it
        PostId post = GlobalStylesRoutesDbTest.stylesPost("publish", "Custom Styles", GlobalStylesRoutesDbTest.OWN);
        String content = content(post);
        String counts = GlobalStylesRoutesDbTest.counts();
        for (String id : List.of(post.value() + "/0", post.value() + "//0")) {
            GlobalStylesRoutesDbTest.assertAnswer(
                    write(0, "PUT", id, "{\"styles\":{}}"), 401, String.format(CANNOT_EDIT, 401), null);
            GlobalStylesRoutesDbTest.assertAnswer(
                    write(erin, "PUT", id, "{\"styles\":{}}"), 403, String.format(CANNOT_EDIT, 403), null);
            GlobalStylesRoutesDbTest.assertAnswer(
                    write(alice, "PUT", id, "{\"styles\":{}}"), 501, READ_ONLY, "GET, POST, PUT, PATCH");
        }
        assertThat(content(post)).isEqualTo(content);
        assertThat(GlobalStylesRoutesDbTest.counts()).isEqualTo(counts);
    }

    @Test
    void checksComeBeforeTheRefusal() {
        PostId post = GlobalStylesRoutesDbTest.stylesPost("publish", "Custom Styles", GlobalStylesRoutesDbTest.OWN);
        String content = content(post);
        String counts = GlobalStylesRoutesDbTest.counts();
        for (String method : List.of("POST", "PUT", "PATCH")) {
            for (long caller : List.of(0L, erin, dave, bob, alice)) {
                for (String body : List.of(
                        "{\"styles\":{\"color\":{\"text\":\"#333333\"}}}",
                        "{\"title\":\"T2\"}",
                        "{\"settings\":{}}",
                        "{\"styles\":\"x\"}",
                        "{}")) {
                    int status = write(caller, method, post, body).statusCode();
                    int expected = body.contains("\"x\"") ? 400 : caller == 0 ? 401 : caller == alice ? 501 : 403;
                    assertThat(status).as(method + " " + body + " as " + caller).isEqualTo(expected);
                }
            }
        }
        assertThat(content(post)).isEqualTo(content);
        assertThat(GlobalStylesRoutesDbTest.counts()).isEqualTo(counts);
        assertThat(Jdbc.strings(data, "select title from qw_post where id = ?", post.value()))
                .containsExactly("Custom Styles");
    }

    private static String content(PostId post) {
        return Jdbc.strings(data, "select content from qw_post where id = ?", post.value())
                .get(0);
    }

    private static Response write(long caller, String method, PostId post, String body) {
        return write(caller, method, Long.toString(post.value()), body);
    }

    private static Response write(long caller, String method, String id, String body) {
        return Http.as(GlobalStylesRoutesDbTest.bearer(caller))
                .contentType("application/json")
                .body(body)
                .request(method, "/wp-json/wp/v2/global-styles/" + id);
    }
}
