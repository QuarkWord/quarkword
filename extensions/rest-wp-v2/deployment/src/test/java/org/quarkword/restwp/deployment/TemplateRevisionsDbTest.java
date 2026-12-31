package org.quarkword.restwp.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.quarkword.restwp.deployment.FakeBlockTemplatesView.file;
import static org.quarkword.restwp.deployment.FakeBlockTemplatesView.row;
import static org.quarkword.restwp.deployment.TestData.MAIN;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.QuarkusExtensionTest;
import io.restassured.response.Response;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.UserId;
import org.quarkword.core.theme.BlockTemplatesView.TemplateView;

/**
 * The revisions and autosaves routes of templates and template parts on a single site, as WordPress answers them for
 * QuarkWord's own test theme {@code qwrest} and stored rows (php run of the routes on the same theme, rows, revisions
 * and users): the parent looked up before any capability, the refusals per role, the revision objects with their
 * {@code parent} and links, the list's arguments and paging, the autosaves. The template objects come from
 * {@link FakeBlockTemplatesView}, registered with WordPress's objects; the revisions are this site's rows. Members of
 * the site: the administrator alice ("Site Admin"), the editor bob, the author jane ("Jane Doe"), the contributor dave
 * and the subscriber erin.
 */
class TemplateRevisionsDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = RestApp.singleSite(
            TemplateRevisionsDbTest.class,
            FakeBlockTemplatesView.class,
            FakeBlockTemplatesView.Installed.class,
            PostFixtures.class);

    static final ObjectMapper MAPPER = new ObjectMapper();

    static final String TEMPLATE = "wp_template";

    static final String PART = "wp_template_part";

    static final String CANNOT_READ = "{\"code\":\"rest_cannot_read\",\"message\":\"Sorry, you are not allowed to view"
            + " revisions of this post.\",\"data\":{\"status\":%d}}";

    static final String CANNOT_READ_AUTOSAVES = "{\"code\":\"rest_cannot_read\",\"message\":\"Sorry, you are not"
            + " allowed to view autosaves of this post.\",\"data\":{\"status\":%d}}";

    static final String INVALID_PARENT = "{\"code\":\"rest_post_invalid_parent\",\"message\":\"Invalid template parent"
            + " ID.\",\"data\":{\"status\":404}}";

    static final String FILE_PARENT = "{\"code\":\"rest_invalid_template\",\"message\":\"Templates based on theme files"
            + " can't have revisions.\",\"data\":{\"status\":400}}";

    static final String NO_AUTOSAVE = "{\"code\":\"rest_post_no_autosave\",\"message\":\"There is no autosave revision"
            + " for this template.\",\"data\":{\"status\":404}}";

    static final String BAD_PAGE = "{\"code\":\"rest_revision_invalid_page_number\",\"message\":\"The page number"
            + " requested is larger than the number of pages available.\",\"data\":{\"status\":400}}";

    static final String BAD_OFFSET = "{\"code\":\"rest_revision_invalid_offset_number\",\"message\":\"The offset number"
            + " requested is larger than or equal to the number of available revisions.\",\"data\":{\"status\":400}}";

    static final String MISMATCH = "{\"code\":\"rest_revision_parent_id_mismatch\",\"message\":\"The revision does not"
            + " belong to the specified parent with id of \\\"{single}\\\"\",\"data\":{\"status\":404}}";

    static final String INVALID_ID =
            "{\"code\":\"rest_post_invalid_id\",\"message\":\"Invalid revision ID.\",\"data\":{\"status\":404}}";

    static final String NOT_FOUND = "{\"code\":\"rest_template_not_found\",\"message\":\"No templates exist with that"
            + " id.\",\"data\":{\"status\":404}}";

    // ---- WordPress's answers (php run of the routes; {site}, the ids, the authors and the autosave's time are this
    // site's)

    static final String SINGLE_REVISIONS =
            "[{\"id\":\"qwrest//single\",\"theme\":\"qwrest\",\"content\":{\"raw\":\"<!-- wp:temp"
                    + "late-part {\\\"slug\\\":\\\"header\\\",\\\"theme\\\":\\\"qwrest\\\"} /-->\\n\\n<!-- "
                    + "wp:paragraph -->\\n<p>DB single v3</p>\\n<!-- /wp:paragraph -->\"},\"slug\":\"single"
                    + "\",\"source\":\"custom\",\"origin\":\"theme\",\"type\":\"wp_template\",\"description"
                    + "\":\"Single row\",\"title\":{\"raw\":\"Single Posts\",\"rendered\":\"Single Posts\"}"
                    + ",\"status\":\"inherit\",\"wp_id\":{r1},\"has_theme_file\":true,\"is_custom\":false,"
                    + "\"author\":0,\"modified\":\"2026-02-01T10:00:00\",\"date\":\"2026-02-01T10:00:00\",\""
                    + "author_text\":\"QW Rest\",\"original_source\":\"theme\",\"parent\":{single},\"_links"
                    + "\":{\"self\":[{\"href\":\"{site}/wp-json/wp/v2/templates/qwrest//single/revisions/{r"
                    + "1}\",\"targetHints\":{\"allow\":[\"GET\",\"DELETE\"]}}],\"parent\":[{\"href\":\"{sit"
                    + "e}/wp-json/wp/v2/templates/qwrest//single\"}]}},{\"id\":\"qwrest//single\",\"theme\""
                    + ":\"qwrest\",\"content\":{\"raw\":\"<!-- wp:template-part {\\\"slug\\\":\\\"header\\"
                    + "\",\\\"theme\\\":\\\"qwrest\\\"} /-->\\n\\n<!-- wp:paragraph -->\\n<p>DB single v2</p"
                    + ">\\n<!-- /wp:paragraph -->\"},\"slug\":\"single\",\"source\":\"custom\",\"origin\":"
                    + "\"theme\",\"type\":\"wp_template\",\"description\":\"Single row\",\"title\":{\"raw\":"
                    + "\"Single Posts\",\"rendered\":\"Single Posts\"},\"status\":\"inherit\",\"wp_id\":{r2"
                    + "},\"has_theme_file\":true,\"is_custom\":false,\"author\":0,\"modified\":\"2026-02-01"
                    + "T10:00:00\",\"date\":\"2026-02-01T10:00:00\",\"author_text\":\"QW Rest\",\"original_"
                    + "source\":\"theme\",\"parent\":{single},\"_links\":{\"self\":[{\"href\":\"{site}/wp-j"
                    + "son/wp/v2/templates/qwrest//single/revisions/{r2}\",\"targetHints\":{\"allow\":[\"GE"
                    + "T\",\"DELETE\"]}}],\"parent\":[{\"href\":\"{site}/wp-json/wp/v2/templates/qwrest//si"
                    + "ngle\"}]}}]";

    static final String SINGLE_R1_EDIT =
            "{\"id\":\"qwrest//single\",\"theme\":\"qwrest\",\"content\":{\"raw\":\"<!-- wp:templ"
                    + "ate-part {\\\"slug\\\":\\\"header\\\",\\\"theme\\\":\\\"qwrest\\\"} /-->\\n\\n<!-- w"
                    + "p:paragraph -->\\n<p>DB single v3</p>\\n<!-- /wp:paragraph -->\",\"block_version\":1"
                    + "},\"slug\":\"single\",\"source\":\"custom\",\"origin\":\"theme\",\"type\":\"wp_templ"
                    + "ate\",\"description\":\"Single row\",\"title\":{\"raw\":\"Single Posts\",\"rendered"
                    + "\":\"Single Posts\"},\"status\":\"inherit\",\"wp_id\":{r1},\"has_theme_file\":true,\""
                    + "is_custom\":false,\"author\":0,\"modified\":\"2026-02-01T10:00:00\",\"date\":\"2026-"
                    + "02-01T10:00:00\",\"author_text\":\"QW Rest\",\"original_source\":\"theme\",\"parent"
                    + "\":{single},\"_links\":{\"self\":[{\"href\":\"{site}/wp-json/wp/v2/templates/qwrest//"
                    + "single/revisions/{r1}\",\"targetHints\":{\"allow\":[\"GET\",\"DELETE\"]}}],\"parent"
                    + "\":[{\"href\":\"{site}/wp-json/wp/v2/templates/qwrest//single\"}]}}";

    static final String SINGLE_R1_EMBED =
            "{\"id\":\"qwrest//single\",\"theme\":\"qwrest\",\"content\":[],\"slug\":\"single\","
                    + "\"source\":\"custom\",\"origin\":\"theme\",\"type\":\"wp_template\",\"description\":"
                    + "\"Single row\",\"title\":{\"raw\":\"Single Posts\",\"rendered\":\"Single Posts\"},\"s"
                    + "tatus\":\"inherit\",\"wp_id\":{r1},\"has_theme_file\":true,\"is_custom\":false,\"aut"
                    + "hor\":0,\"author_text\":\"QW Rest\",\"original_source\":\"theme\",\"parent\":{single"
                    + "},\"_links\":{\"self\":[{\"href\":\"{site}/wp-json/wp/v2/templates/qwrest//single/re"
                    + "visions/{r1}\",\"targetHints\":{\"allow\":[\"GET\",\"DELETE\"]}}],\"parent\":[{\"hre"
                    + "f\":\"{site}/wp-json/wp/v2/templates/qwrest//single\"}]}}";

    static final String TWO_REVISIONS =
            "[{\"id\":\"aaa//two\",\"theme\":\"aaa\",\"content\":{\"raw\":\"<!-- wp:paragraph -->"
                    + "\\n<p>DB two v3</p>\\n<!-- /wp:paragraph -->\"},\"slug\":\"two\",\"source\":\"custom"
                    + "\",\"origin\":null,\"type\":\"wp_template\",\"description\":\"\",\"title\":{\"raw\":"
                    + "\"Two themes\",\"rendered\":\"Two themes\"},\"status\":\"inherit\",\"wp_id\":{t1},\""
                    + "has_theme_file\":false,\"is_custom\":true,\"author\":0,\"modified\":\"2026-02-01T10:"
                    + "00:00\",\"date\":\"2026-02-01T10:00:00\",\"author_text\":\"Test\",\"original_source"
                    + "\":\"site\",\"parent\":{two},\"_links\":{\"self\":[{\"href\":\"{site}/wp-json/wp/v2/t"
                    + "emplates/aaa//two/revisions/{t1}\",\"targetHints\":{\"allow\":[\"GET\",\"DELETE\"]}}"
                    + "],\"parent\":[{\"href\":\"{site}/wp-json/wp/v2/templates/aaa//two\"}]}},{\"id\":\"aa"
                    + "a//two\",\"theme\":\"aaa\",\"content\":{\"raw\":\"<!-- wp:paragraph -->\\n<p>DB two "
                    + "v2</p>\\n<!-- /wp:paragraph -->\"},\"slug\":\"two\",\"source\":\"custom\",\"origin\""
                    + ":null,\"type\":\"wp_template\",\"description\":\"\",\"title\":{\"raw\":\"Two themes"
                    + "\",\"rendered\":\"Two themes\"},\"status\":\"inherit\",\"wp_id\":{t2},\"has_theme_fil"
                    + "e\":false,\"is_custom\":true,\"author\":0,\"modified\":\"2026-02-01T10:00:00\",\"dat"
                    + "e\":\"2026-02-01T10:00:00\",\"author_text\":\"Test\",\"original_source\":\"site\",\""
                    + "parent\":{two},\"_links\":{\"self\":[{\"href\":\"{site}/wp-json/wp/v2/templates/aaa/"
                    + "/two/revisions/{t2}\",\"targetHints\":{\"allow\":[\"GET\",\"DELETE\"]}}],\"parent\":"
                    + "[{\"href\":\"{site}/wp-json/wp/v2/templates/aaa//two\"}]}}]";

    static final String HEADER_REVISION =
            "{\"id\":\"qwrest//header\",\"theme\":\"qwrest\",\"content\":{\"raw\":\"<!-- wp:parag"
                    + "raph -->\\n<p>DB part header v2</p>\\n<!-- /wp:paragraph -->\"},\"slug\":\"header\","
                    + "\"source\":\"custom\",\"origin\":\"theme\",\"type\":\"wp_template_part\",\"descripti"
                    + "on\":\"part excerpt\",\"title\":{\"raw\":\"Header v2\",\"rendered\":\"Header v2\"},"
                    + "\"status\":\"inherit\",\"wp_id\":{hr},\"has_theme_file\":true,\"author\":{jane},\"are"
                    + "a\":\"header\",\"modified\":\"2026-02-01T10:00:00\",\"date\":\"2026-02-01T10:00:00\""
                    + ",\"author_text\":\"QW Rest\",\"original_source\":\"theme\",\"parent\":{header},\"_li"
                    + "nks\":{\"self\":[{\"href\":\"{site}/wp-json/wp/v2/template-parts/qwrest//header/revi"
                    + "sions/{hr}\",\"targetHints\":{\"allow\":[\"GET\",\"DELETE\"]}}],\"parent\":[{\"href"
                    + "\":\"{site}/wp-json/wp/v2/template-parts/qwrest//header\"}]}}";

    static final String AUTOSAVES =
            "[{\"id\":\"qwrest//single\",\"theme\":\"qwrest\",\"content\":{\"raw\":\"<!-- wp:para"
                    + "graph -->\\n<p>auto</p>\\n<!-- /wp:paragraph -->\"},\"slug\":\"single\",\"source\":"
                    + "\"custom\",\"origin\":\"theme\",\"type\":\"wp_template\",\"description\":\"auto excer"
                    + "pt\",\"title\":{\"raw\":\"Single auto\",\"rendered\":\"Single auto\"},\"status\":\"i"
                    + "nherit\",\"wp_id\":{auto},\"has_theme_file\":true,\"is_custom\":false,\"author\":{ad"
                    + "min},\"modified\":\"{autotime}\",\"date\":\"{autotime}\",\"author_text\":\"QW Rest\""
                    + ",\"original_source\":\"theme\",\"parent\":{single},\"_links\":{\"self\":[{\"href\":"
                    + "\"{site}/wp-json/wp/v2/templates/qwrest//single/autosaves/{auto}\",\"targetHints\":{"
                    + "\"allow\":[\"GET\"]}}],\"parent\":[{\"href\":\"{site}/wp-json/wp/v2/templates/qwrest/"
                    + "/single\"}]}}]";

    static final String AUTOSAVE_EDIT =
            "[{\"id\":\"qwrest//single\",\"theme\":\"qwrest\",\"content\":{\"raw\":\"<!-- wp:para"
                    + "graph -->\\n<p>auto</p>\\n<!-- /wp:paragraph -->\",\"block_version\":1},\"slug\":\"s"
                    + "ingle\",\"source\":\"custom\",\"origin\":\"theme\",\"type\":\"wp_template\",\"descri"
                    + "ption\":\"auto excerpt\",\"title\":{\"raw\":\"Single auto\",\"rendered\":\"Single au"
                    + "to\"},\"status\":\"inherit\",\"wp_id\":{auto},\"has_theme_file\":true,\"is_custom\":"
                    + "false,\"author\":{admin},\"modified\":\"{autotime}\",\"date\":\"{autotime}\",\"autho"
                    + "r_text\":\"QW Rest\",\"original_source\":\"theme\",\"parent\":{single},\"_links\":{"
                    + "\"self\":[{\"href\":\"{site}/wp-json/wp/v2/templates/qwrest//single/autosaves/{auto}"
                    + "\",\"targetHints\":{\"allow\":[\"GET\"]}}],\"parent\":[{\"href\":\"{site}/wp-json/wp/"
                    + "v2/templates/qwrest//single\"}]}}]";

    /** The bound of one hostile request, at least eight times the time measured on a developer host. */
    static final long HOSTILE_BOUND_SECONDS = 6;

    static final String REVISION_TIME = "2026-02-01T10:00:00Z";

    static AgroalDataSource data;
    static long alice;
    static long bob;
    static long jane;
    static long dave;
    static long erin;
    static PostId single;
    static PostId header;
    static PostId two;
    static PostId landing;
    static long r1;
    static long r2;
    static long hr;
    static long t1;
    static long t2;

    /** The site's URL, standing for the php run's {@code http://example.org}. */
    static String site;

    @BeforeAll
    static void fixture() {
        data = Jdbc.dataSource();
        alice = member("Site Admin", "administrator");
        bob = TestData.memberOfMain(data, "editor").value();
        jane = member("Jane Doe", "author");
        dave = TestData.memberOfMain(data, "contributor").value();
        erin = TestData.memberOfMain(data, "subscriber").value();
        single = TestData.post(data, MAIN, TEMPLATE, "publish", "single", "Single Posts");
        r2 = revision(single, null, "Single Posts", "Single row", "single v2", REVISION_TIME, false);
        r1 = revision(single, null, "Single Posts", "Single row", "single v3", REVISION_TIME, false);
        header = TestData.post(data, MAIN, PART, "publish", "header", "Header");
        hr = revision(header, jane, "Header v2", "part excerpt", "part header v2", REVISION_TIME, false);
        two = TestData.post(data, MAIN, TEMPLATE, "publish", "two", "Two themes");
        t2 = revision(two, null, "Two themes", "", "two v2", REVISION_TIME, false);
        t1 = revision(two, null, "Two themes", "", "two v3", REVISION_TIME, false);
        landing = TestData.post(data, MAIN, TEMPLATE, "publish", "my-landing", "My Landing");
        Jdbc.option(MAIN, "blogname", "\"Test\"");
    }

    @BeforeEach
    void register() {
        Jdbc.option(MAIN, "stylesheet", "\"qwrest\"");
        FakeBlockTemplatesView.reset();
        FakeBlockTemplatesView.item(singleView());
        FakeBlockTemplatesView.item(headerView());
        FakeBlockTemplatesView.item(twoView());
        FakeBlockTemplatesView.item(landingView());
        FakeBlockTemplatesView.item(file(
                TEMPLATE,
                "qwrest",
                "page",
                "<!-- wp:paragraph -->\n<p>qwrest page</p>\n<!-- /wp:paragraph -->\n",
                "Pages",
                "",
                false,
                Optional.empty()));
        FakeBlockTemplatesView.item(file(
                PART,
                "qwrest",
                "footer",
                "<!-- wp:paragraph -->\n<p>qwrest part footer</p>\n" + "<!-- /wp:paragraph -->\n",
                "Footer",
                "",
                true,
                Optional.of("footer")));
        // the row under qwrest and aaa is found by either name, and is aaa's
        FakeBlockTemplatesView.ITEMS.put(FakeBlockTemplatesView.itemKey(TEMPLATE, "qwrest//two", false), twoView());
        revisionView(TEMPLATE, single, r1, singleRevision(r1, "DB single v3"));
        revisionView(TEMPLATE, single, r2, singleRevision(r2, "DB single v2"));
        revisionView(TEMPLATE, two, t1, twoRevision(t1, "DB two v3"));
        revisionView(TEMPLATE, two, t2, twoRevision(t2, "DB two v2"));
        revisionView(
                PART,
                header,
                hr,
                row(
                        PART,
                        "qwrest",
                        "header",
                        paragraph("DB part header v2"),
                        Optional.of("theme"),
                        "Header v2",
                        "part excerpt",
                        "inherit",
                        PostId.of(hr),
                        true,
                        true,
                        Optional.of(UserId.of(jane)),
                        Optional.of("header"),
                        "2026-02-01T10:00:00",
                        "2026-02-01T10:00:00"));
    }

    @Test
    void hc36ParentBeforeCapability() {
        List<String> missing = List.of(
                "/templates/qwrest//nosuch/revisions",
                "/templates/qwrest//nosuch/revisions/" + r1,
                "/templates/qwrest//nosuch/autosaves",
                "/templates/qwrest//nosuch/autosaves/" + r1,
                "/template-parts/qwrest//single/revisions",
                "/templates/qwrest//header/revisions");
        List<String> files = List.of(
                "/templates/qwrest//page/revisions",
                "/templates/qwrest//page/autosaves",
                "/templates/qwrest//page/autosaves/1",
                "/template-parts/qwrest//footer/revisions");
        for (long caller : List.of(0L, erin, dave, jane, bob, alice)) {
            for (String route : missing) {
                // the admin may still POST to the autosaves route, so its Allow names it
                String allow = caller == alice && route.endsWith("/autosaves") ? "POST" : null;
                assertAnswer(get(caller, route), 404, INVALID_PARENT, allow);
            }
            for (String route : files) {
                String allow = caller == alice && route.endsWith("/autosaves") ? "POST" : null;
                assertAnswer(get(caller, route), 400, FILE_PARENT, allow);
            }
        }
        // the arguments are checked first, for anonymous callers too
        assertThat(get(0, "/templates/qwrest//nosuch/revisions?context=bogus").statusCode())
                .isEqualTo(400);
    }

    @Test
    void hc36CapabilityTexts() {
        String single = "/templates/qwrest//single";
        for (long caller : List.of(0L, erin, dave, jane, bob)) {
            int status = caller == 0 ? 401 : 403;
            assertAnswer(get(caller, single + "/revisions"), status, String.format(CANNOT_READ, status), null);
            assertAnswer(get(caller, single + "/revisions/" + r1), status, String.format(CANNOT_READ, status), null);
            assertAnswer(
                    get(caller, single + "/autosaves"), status, String.format(CANNOT_READ_AUTOSAVES, status), null);
            // one autosave is read with the revisions' check and text
            assertAnswer(get(caller, single + "/autosaves/" + r1), status, String.format(CANNOT_READ, status), null);
        }
        assertThat(get(alice, single + "/revisions").header("Allow")).isEqualTo("GET");
        assertThat(get(alice, single + "/revisions/" + r1).header("Allow")).isEqualTo("GET, DELETE");
        assertThat(get(alice, single + "/autosaves").header("Allow")).isEqualTo("GET, POST");
    }

    @Test
    void hc36RevisionItemShape() {
        String route = "/templates/qwrest//single/revisions";
        Response list = get(alice, route);
        assertThat(compact(list)).isEqualTo(expected(SINGLE_REVISIONS));
        assertThat(list.header("X-WP-Total")).isEqualTo("2");
        assertThat(list.header("X-WP-TotalPages")).isEqualTo("1");
        assertThat(list.headers().getValues("Link")).noneMatch(link -> link.contains("rel=\"next\""));
        // one slash before the slug reads as two, as the template routes read an id
        assertThat(compact(get(alice, "/templates/qwrest/single/revisions"))).isEqualTo(expected(SINGLE_REVISIONS));
        JsonNode items = json(expected(SINGLE_REVISIONS));
        assertAnswer(get(alice, route + "/" + r1), 200, items.get(0).toString(), "GET, DELETE");
        assertThat(compact(get(alice, route + "/" + r1 + "?context=edit"))).isEqualTo(expected(SINGLE_R1_EDIT));
        assertThat(compact(get(alice, route + "/" + r1 + "?context=embed"))).isEqualTo(expected(SINGLE_R1_EMBED));
        assertThat(compact(get(alice, route + "?_fields=id,wp_id,parent")))
                .isEqualTo(expected("[{\"id\":\"qwrest//single\",\"wp_id\":{r1},\"parent\":{single}},"
                        + "{\"id\":\"qwrest//single\",\"wp_id\":{r2},\"parent\":{single}}]"));
        assertThat(compact(get(alice, route + "/" + r1 + "?_fields=id,wp_id,parent,status")))
                .isEqualTo(expected(
                        "{\"id\":\"qwrest//single\",\"status\":\"inherit\",\"wp_id\":{r1}," + "\"parent\":{single}}"));
        // the view is handed the revision's own fields
        assertThat(FakeBlockTemplatesView.CALLS)
                .contains("fromRevision wp_template " + single.value() + " " + r1
                        + " title=Single Posts excerpt=Single row content=" + paragraph("single v3")
                        + " author=- time=" + REVISION_TIME);
        // the part's revision, by its author
        assertAnswer(
                get(alice, "/template-parts/qwrest//header/revisions/" + hr),
                200,
                expected(HEADER_REVISION),
                "GET, DELETE");
        // a row under qwrest and aaa: its revisions take aaa's id, whichever name the route uses
        assertThat(compact(get(alice, "/templates/aaa//two/revisions"))).isEqualTo(expected(TWO_REVISIONS));
        assertThat(compact(get(alice, "/templates/qwrest//two/revisions"))).isEqualTo(expected(TWO_REVISIONS));
        assertAnswer(
                get(alice, "/templates/qwrest//two/revisions/" + t1),
                200,
                json(expected(TWO_REVISIONS)).get(0).toString(),
                "GET, DELETE");
        // a row without revisions
        assertAnswer(get(alice, "/templates/qwrest//my-landing/revisions"), 200, "[]", "GET");
    }

    @Test
    void hc36RevisionListArguments() {
        String route = "/templates/qwrest//single/revisions";
        JsonNode items = json(expected(SINGLE_REVISIONS));
        Response first = get(alice, route + "?per_page=1");
        assertThat(compact(first)).isEqualTo("[" + items.get(0) + "]");
        assertThat(first.header("X-WP-TotalPages")).isEqualTo("2");
        // WordPress names the list by its parent read as an integer
        assertThat(first.headers().getValues("Link"))
                .contains(expected("<{site}/wp-json/wp/v2/templates/0/revisions?per_page=1&page=2>; rel=\"next\""));
        Response second = get(alice, route + "?per_page=1&page=2");
        assertThat(compact(second)).isEqualTo("[" + items.get(1) + "]");
        assertThat(second.headers().getValues("Link"))
                .contains(expected("<{site}/wp-json/wp/v2/templates/0/revisions?per_page=1&page=1>; rel=\"prev\""));
        assertThat(compact(get(alice, route + "?offset=1&per_page=1"))).isEqualTo("[" + items.get(1) + "]");
        assertThat(compact(get(alice, route + "?orderby=id&order=asc")))
                .isEqualTo("[" + items.get(1) + "," + items.get(0) + "]");
        assertThat(compact(get(alice, route + "?include=" + r2))).isEqualTo("[" + items.get(1) + "]");
        assertAnswer(get(alice, route + "?page=5"), 400, BAD_PAGE, "GET");
        assertAnswer(get(alice, route + "?offset=5"), 400, BAD_OFFSET, "GET");
        assertThat(get(alice, route + "?per_page=0").statusCode()).isEqualTo(400);
        assertThat(get(alice, route + "?orderby=bogus").statusCode()).isEqualTo(400);
        // a revision of another template, an unknown one, and a template's own id
        assertAnswer(get(alice, route + "/" + t1), 404, expected(MISMATCH), "GET, DELETE");
        assertAnswer(get(alice, route + "/999999999"), 404, INVALID_ID, "GET");
        // past the id route: the item route reads the whole path as a template id
        assertAnswer(
                get(alice, "/templates/qwrest//single/autosaves/abc"), 404, NOT_FOUND, "GET, POST, PUT, PATCH, DELETE");
    }

    @Test
    void hc36AutosavesEmptyAndMissing() {
        String route = "/templates/qwrest//single/autosaves";
        assertAnswer(get(alice, route), 200, "[]", "GET, POST");
        assertAnswer(get(alice, route + "/" + r1), 404, NO_AUTOSAVE, "GET");
        assertAnswer(get(alice, "/template-parts/qwrest//header/autosaves"), 200, "[]", "GET, POST");
        String time = "2026-12-31T06:05:49Z";
        long auto = revision(single, alice, "Single auto", "auto excerpt", "auto", time, true);
        try {
            revisionView(
                    TEMPLATE,
                    single,
                    auto,
                    row(
                            TEMPLATE,
                            "qwrest",
                            "single",
                            paragraph("auto"),
                            Optional.of("theme"),
                            "Single auto",
                            "auto excerpt",
                            "inherit",
                            PostId.of(auto),
                            true,
                            false,
                            Optional.of(UserId.of(alice)),
                            Optional.empty(),
                            "2026-12-31T06:05:49",
                            "2026-12-31T06:05:49"));
            String autosaves = expected(AUTOSAVES).replace("{auto}", Long.toString(auto));
            assertAnswer(get(alice, route), 200, autosaves, "GET, POST");
            String item = json(autosaves).get(0).toString();
            // the latest autosave, whatever the id asked for
            assertAnswer(get(alice, route + "/" + auto), 200, item, "GET");
            assertAnswer(get(alice, route + "/1"), 200, item, "GET");
            assertThat(compact(get(alice, route + "?context=edit")))
                    .isEqualTo(expected(AUTOSAVE_EDIT).replace("{auto}", Long.toString(auto)));
            // the revisions list carries the autosave too, linked below revisions
            JsonNode revisions =
                    json(get(alice, "/templates/qwrest//single/revisions").asString());
            assertThat(revisions.size()).isEqualTo(3);
            assertThat(revisions.get(0).at("/_links/self/0/href").textValue())
                    .isEqualTo(expected("{site}/wp-json/wp/v2/templates/qwrest//single/revisions/") + auto);
        } finally {
            Jdbc.update(data, "delete from qw_revision where id = ?", auto);
        }
    }

    @Test
    void hostileParentsStayInsideTheirRoutes() {
        String longId = "qwrest//" + "a".repeat(2000);
        assertTimeoutPreemptively(Duration.ofSeconds(HOSTILE_BOUND_SECONDS), () -> {
            for (long caller : List.of(0L, alice)) {
                assertAnswer(get(caller, "/templates/a//b//c/revisions"), 404, INVALID_PARENT, null);
                assertAnswer(get(caller, "/templates/" + longId + "/revisions"), 404, INVALID_PARENT, null);
                assertAnswer(get(caller, "/templates/" + longId + "/revisions/1"), 404, INVALID_PARENT, null);
                assertThat(get(caller, "/templates/" + longId + "/autosaves").statusCode())
                        .isEqualTo(404);
            }
        });
    }

    @Test
    void readsWriteNothing() {
        List<String> routes = List.of(
                "/templates/qwrest//single/revisions",
                "/templates/qwrest//single/revisions?context=edit",
                "/templates/qwrest//single/revisions/" + r1,
                "/templates/qwrest//single/autosaves",
                "/templates/qwrest//single/autosaves/" + r1,
                "/templates/qwrest//nosuch/revisions",
                "/templates/qwrest//page/autosaves",
                "/template-parts/qwrest//header/revisions",
                "/template-parts/qwrest//header/autosaves");
        String before = counts();
        for (long caller : List.of(0L, erin, dave, jane, bob, alice)) {
            for (String route : routes) {
                get(caller, route);
                Http.as(bearer(caller)).urlEncodingEnabled(false).head("/wp-json/wp/v2" + route);
                Http.as(bearer(caller)).urlEncodingEnabled(false).options("/wp-json/wp/v2" + route);
            }
        }
        assertThat(counts()).isEqualTo(before);
    }

    // ---- the objects the view answers (the php run's, with this site's ids and users)

    static TemplateView singleView() {
        return row(
                TEMPLATE,
                "qwrest",
                "single",
                "<!-- wp:template-part {\"slug\":\"header\",\"theme\":\"qwrest\"} /-->\n\n" + paragraph("DB single v3"),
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
                "2026-01-10T09:00:00");
    }

    static TemplateView singleRevision(long id, String text) {
        return row(
                TEMPLATE,
                "qwrest",
                "single",
                "<!-- wp:template-part {\"slug\":\"header\",\"theme\":\"qwrest\"} /-->\n\n" + paragraph(text),
                Optional.of("theme"),
                "Single Posts",
                "Single row",
                "inherit",
                PostId.of(id),
                true,
                false,
                Optional.empty(),
                Optional.empty(),
                "2026-02-01T10:00:00",
                "2026-02-01T10:00:00");
    }

    static TemplateView headerView() {
        return row(
                PART,
                "qwrest",
                "header",
                paragraph("DB part header"),
                Optional.of("theme"),
                "Header",
                "",
                "publish",
                header,
                true,
                true,
                Optional.of(UserId.of(alice)),
                Optional.of("header"),
                "2026-01-20T09:00:00",
                "2026-01-20T09:00:00");
    }

    static TemplateView twoView() {
        return row(
                TEMPLATE,
                "aaa",
                "two",
                paragraph("DB two v3"),
                Optional.empty(),
                "Two themes",
                "",
                "publish",
                two,
                false,
                true,
                Optional.of(UserId.of(alice)),
                Optional.empty(),
                "2026-01-24T09:00:00",
                "2026-01-24T09:00:00");
    }

    static TemplateView twoRevision(long id, String text) {
        return row(
                TEMPLATE,
                "aaa",
                "two",
                paragraph(text),
                Optional.empty(),
                "Two themes",
                "",
                "inherit",
                PostId.of(id),
                false,
                true,
                Optional.empty(),
                Optional.empty(),
                "2026-02-01T10:00:00",
                "2026-02-01T10:00:00");
    }

    static TemplateView landingView() {
        return row(
                TEMPLATE,
                "qwrest",
                "my-landing",
                paragraph("DB my-landing"),
                Optional.empty(),
                "My Landing",
                "Landing page",
                "publish",
                landing,
                false,
                true,
                Optional.of(UserId.of(jane)),
                Optional.empty(),
                "2026-01-12T09:00:00",
                "2026-01-12T09:00:00");
    }

    static void revisionView(String type, PostId parent, long revision, TemplateView view) {
        FakeBlockTemplatesView.REVISIONS.put(FakeBlockTemplatesView.revisionKey(type, parent, revision), view);
    }

    static String paragraph(String text) {
        return "<!-- wp:paragraph -->\n<p>" + text + "</p>\n<!-- /wp:paragraph -->";
    }

    // ---- fixture and requests

    static long member(String displayName, String role) {
        UserId user =
                TestData.profile(data, "n" + System.nanoTime(), displayName, "u" + System.nanoTime() + "@example.org");
        TestData.member(data, MAIN, user, "[\"" + role + "\"]");
        return user.value();
    }

    /** A revision row of {@code post} (an autosave when {@code autosave}), holding the paragraph {@code text}. */
    static long revision(
            PostId post, Long author, String title, String excerpt, String text, String createdAt, boolean autosave) {
        String marker = "tplrev-" + System.nanoTime();
        Jdbc.update(
                data,
                "insert into qw_revision (site_id, post_id, author_id, title, content, excerpt, meta, autosave,"
                        + " autosave_owner, created_at) values (?, ?, ?, ?, ?, ?, " + TestDb.json() + ", ?, ?, "
                        + PostFixtures.instant() + ")",
                MAIN.value(),
                post.value(),
                author,
                title,
                marker,
                excerpt,
                "{}",
                autosave,
                autosave ? author : null,
                PostFixtures.instantText(createdAt));
        long id = Jdbc.count(data, "select id from qw_revision where content = ?", marker);
        Jdbc.update(data, "update qw_revision set content = ? where id = ?", paragraph(text), id);
        return id;
    }

    static String counts() {
        return Jdbc.count(data, "select count(*) from qw_post") + "/"
                + Jdbc.count(data, "select count(*) from qw_revision") + "/"
                + Jdbc.count(data, "select count(*) from qw_term_assignment") + "/"
                + Jdbc.count(data, "select count(*) from qw_option");
    }

    static String bearer(long user) {
        return user == 0 ? null : "test-" + user;
    }

    static Response get(long user, String route) {
        return Http.as(bearer(user)).urlEncodingEnabled(false).get("/wp-json/wp/v2" + route);
    }

    static void assertAnswer(Response answer, int status, String body, String allow) {
        assertThat(answer.statusCode()).isEqualTo(status);
        assertThat(compact(answer)).isEqualTo(body);
        assertThat(answer.header("Allow")).isEqualTo(allow);
    }

    /** {@code template} with this site's URL, ids and users in place of the php run's. */
    static String expected(String template) {
        if (site == null) {
            site = json(Http.as(null).get("/wp-json/").asString()).get("url").textValue();
        }
        return template.replace("{site}", site)
                .replace("{single}", Long.toString(single.value()))
                .replace("{header}", Long.toString(header.value()))
                .replace("{two}", Long.toString(two.value()))
                .replace("{r1}", Long.toString(r1))
                .replace("{r2}", Long.toString(r2))
                .replace("{hr}", Long.toString(hr))
                .replace("{t1}", Long.toString(t1))
                .replace("{t2}", Long.toString(t2))
                .replace("{autotime}", "2026-12-31T06:05:49")
                .replace("{admin}", Long.toString(alice))
                .replace("{jane}", Long.toString(jane));
    }

    static String compact(Response answer) {
        return json(answer.asString()).toString();
    }

    static JsonNode json(String text) {
        try {
            return MAPPER.readTree(text);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
