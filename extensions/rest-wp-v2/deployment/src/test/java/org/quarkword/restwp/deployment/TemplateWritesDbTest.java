package org.quarkword.restwp.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.restwp.deployment.TemplateRevisionsDbTest.FILE_PARENT;
import static org.quarkword.restwp.deployment.TemplateRevisionsDbTest.INVALID_ID;
import static org.quarkword.restwp.deployment.TemplateRevisionsDbTest.INVALID_PARENT;
import static org.quarkword.restwp.deployment.TemplateRevisionsDbTest.assertAnswer;
import static org.quarkword.restwp.deployment.TemplateRevisionsDbTest.bearer;
import static org.quarkword.restwp.deployment.TestData.MAIN;

import io.quarkus.test.QuarkusExtensionTest;
import io.restassured.response.Response;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.UserId;

/**
 * The writes of the template revisions and autosaves routes, refused after WordPress's own checks: an autosave's
 * POST checks its arguments, then the caller's right to edit templates (before any lookup), then answers 501; a
 * revision's DELETE checks its arguments, the parent (before any capability), the right to delete it, the revision,
 * then answers 501. Nothing is stored or removed (php run of the routes on the own theme {@code qwrest}).
 */
class TemplateWritesDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = RestApp.singleSite(
            TemplateWritesDbTest.class,
            TemplateRevisionsDbTest.class,
            FakeBlockTemplatesView.class,
            FakeBlockTemplatesView.Installed.class,
            PostFixtures.class);

    static final String READ_ONLY = "{\"code\":\"rest_not_implemented\",\"message\":\"Template revisions and autosaves"
            + " are read-only.\",\"data\":{\"status\":501}}";

    static final String CANNOT_MANAGE = "{\"code\":\"rest_cannot_manage_templates\",\"message\":\"Sorry, you are not"
            + " allowed to access the templates on this site.\",\"data\":{\"status\":%d}}";

    static final String CANNOT_DELETE = "{\"code\":\"rest_cannot_delete\",\"message\":\"Sorry, you are not allowed to"
            + " delete revisions of this post.\",\"data\":{\"status\":%d}}";

    static final String BAD_STATUS = "{\"code\":\"rest_invalid_param\",\"message\":\"Invalid parameter(s): status\","
            + "\"data\":{\"status\":400,\"params\":{\"status\":\"status is not one of publish, future, draft, pending,"
            + " and private.\"},\"details\":{\"status\":{\"code\":\"rest_not_in_enum\",\"message\":\"status is not one"
            + " of publish, future, draft, pending, and private.\",\"data\":null}}}}";

    static final String BAD_TITLE = "{\"code\":\"rest_invalid_param\",\"message\":\"Invalid parameter(s): title\","
            + "\"data\":{\"status\":400,\"params\":{\"title\":\"title is not of type object,string.\"},\"details\":"
            + "{\"title\":{\"code\":\"rest_invalid_type\",\"message\":\"title is not of type object,string.\","
            + "\"data\":{\"param\":\"title\"}}}}}";

    static final String BAD_FORCE = "{\"code\":\"rest_invalid_param\",\"message\":\"Invalid parameter(s): force\","
            + "\"data\":{\"status\":400,\"params\":{\"force\":\"force is not of type boolean.\"},\"details\":"
            + "{\"force\":{\"code\":\"rest_invalid_type\",\"message\":\"force is not of type boolean.\","
            + "\"data\":{\"param\":\"force\"}}}}}";

    static final String SHORT_SLUG = "{\"code\":\"rest_invalid_param\",\"message\":\"Invalid parameter(s): slug\","
            + "\"data\":{\"status\":400,\"params\":{\"slug\":\"slug must be at least 1 character long.\"},\"details\":"
            + "{\"slug\":{\"code\":\"rest_too_short\",\"message\":\"slug must be at least 1 character long.\",\"data\":"
            + "null}}}}";

    static long alice;
    static long bob;
    static long dave;
    static long erin;
    static long jane;
    static PostId single;
    static PostId two;
    static long r1;
    static long t1;

    @BeforeAll
    static void fixture() {
        TemplateRevisionsDbTest.data = Jdbc.dataSource();
        alice = TemplateRevisionsDbTest.member("Site Admin", "administrator");
        bob = TestData.memberOfMain(TemplateRevisionsDbTest.data, "editor").value();
        jane = TemplateRevisionsDbTest.member("Jane Doe", "author");
        dave = TestData.memberOfMain(TemplateRevisionsDbTest.data, "contributor")
                .value();
        erin = TestData.memberOfMain(TemplateRevisionsDbTest.data, "subscriber").value();
        single = TestData.post(TemplateRevisionsDbTest.data, MAIN, "wp_template", "publish", "single", "Single Posts");
        r1 = TemplateRevisionsDbTest.revision(
                single, null, "Single Posts", "Single row", "single v3", "2026-02-01T10:00:00Z", false);
        two = TestData.post(TemplateRevisionsDbTest.data, MAIN, "wp_template", "publish", "two", "Two themes");
        t1 = TemplateRevisionsDbTest.revision(two, null, "Two themes", "", "two v3", "2026-02-01T10:00:00Z", false);
    }

    @BeforeEach
    void register() {
        Jdbc.option(MAIN, "stylesheet", "\"qwrest\"");
        FakeBlockTemplatesView.reset();
        FakeBlockTemplatesView.item(FakeBlockTemplatesView.row(
                "wp_template",
                "qwrest",
                "single",
                TemplateRevisionsDbTest.paragraph("DB single v3"),
                Optional.of("theme"),
                "Single Posts",
                "Single row",
                "publish",
                single,
                true,
                false,
                Optional.of(UserId.of(alice)),
                Optional.empty(),
                "2026-01-11T09:00:00",
                "2026-01-10T09:00:00"));
        FakeBlockTemplatesView.item(FakeBlockTemplatesView.file(
                "wp_template",
                "qwrest",
                "page",
                TemplateRevisionsDbTest.paragraph("qwrest page") + "\n",
                "Pages",
                "",
                false,
                Optional.empty()));
    }

    /**
     * Review focus: the refusal comes only after WordPress's checks, for every role, also where WordPress's own
     * handler would answer 404 or 400 for the administrator, and nothing is written.
     */
    @Test
    void checksComeBeforeTheRefusal() {
        String before = TemplateRevisionsDbTest.counts();
        String autosaves = "/templates/qwrest//single/autosaves";
        String revision = "/templates/qwrest//single/revisions/" + r1;
        for (long caller : List.of(0L, erin, dave, jane, bob, alice)) {
            int status = caller == 0 ? 401 : 403;
            // the arguments first, for everyone
            assertThat(answerBody(post(caller, autosaves, "{\"status\":\"bogus\"}"), 400))
                    .isEqualTo(BAD_STATUS);
            assertThat(answerBody(post(caller, autosaves, "{\"title\":5}"), 400))
                    .isEqualTo(BAD_TITLE);
            assertThat(answerBody(delete(caller, revision + "?force=maybe"), 400))
                    .isEqualTo(BAD_FORCE);
            // a revision's parent before any capability
            assertThat(answerBody(delete(caller, "/templates/qwrest//nosuch/revisions/" + r1 + "?force=true"), 404))
                    .isEqualTo(INVALID_PARENT);
            assertThat(answerBody(delete(caller, "/templates/qwrest//page/revisions/" + r1 + "?force=true"), 400))
                    .isEqualTo(FILE_PARENT);
            if (caller == alice) {
                continue;
            }
            // an autosave asks for the right to edit templates before any lookup
            for (String route :
                    List.of(autosaves, "/templates/qwrest//nosuch/autosaves", "/templates/qwrest//page/autosaves")) {
                assertAnswer(
                        post(caller, route, "{\"content\":\"auto\"}"),
                        status,
                        String.format(CANNOT_MANAGE, status),
                        null);
            }
            assertAnswer(delete(caller, revision + "?force=true"), status, String.format(CANNOT_DELETE, status), null);
        }
        assertAnswer(post(alice, autosaves, "{\"content\":\"auto\"}"), 501, READ_ONLY, "GET, POST");
        // arguments that fail leave the id unsanitized, as WordPress leaves it; the client sends the id with one slash,
        // which only the sanitizer doubles, so the list's read finds no template for the Allow header
        assertAnswer(post(alice, autosaves, "{\"slug\":\"\"}"), 400, SHORT_SLUG, "POST");
        // where WordPress's handler would refuse an unknown or file template, or save an autosave with any values
        assertAnswer(post(alice, "/templates/qwrest//nosuch/autosaves", "{}"), 501, READ_ONLY, "POST");
        assertAnswer(post(alice, "/templates/qwrest//page/autosaves", "{}"), 501, READ_ONLY, "POST");
        assertAnswer(post(alice, autosaves, "{\"slug\":\"a b\",\"author\":999}"), 501, READ_ONLY, "GET, POST");
        assertAnswer(delete(alice, revision + "?force=true"), 501, READ_ONLY, "GET, DELETE");
        // without force WordPress's handler refuses to trash; a revision of another template it removes
        assertAnswer(delete(alice, revision), 501, READ_ONLY, "GET, DELETE");
        assertAnswer(
                delete(alice, "/templates/qwrest//single/revisions/" + t1 + "?force=true"),
                501,
                READ_ONLY,
                "GET, DELETE");
        // the revision is looked up while the permission is checked
        assertAnswer(delete(alice, "/templates/qwrest//single/revisions/999999999?force=true"), 404, INVALID_ID, "GET");
        assertThat(TemplateRevisionsDbTest.counts()).isEqualTo(before);
    }

    static String answerBody(Response answer, int status) {
        assertThat(answer.statusCode()).isEqualTo(status);
        return TemplateRevisionsDbTest.compact(answer);
    }

    static Response post(long user, String route, String body) {
        return Http.as(bearer(user))
                .urlEncodingEnabled(false)
                .contentType("application/json")
                .body(body)
                .post("/wp-json/wp/v2" + route);
    }

    static Response delete(long user, String route) {
        return Http.as(bearer(user)).urlEncodingEnabled(false).delete("/wp-json/wp/v2" + route);
    }
}
