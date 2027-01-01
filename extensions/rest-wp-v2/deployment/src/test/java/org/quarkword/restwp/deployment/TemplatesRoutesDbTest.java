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
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.UserId;
import org.quarkword.core.theme.BlockTemplatesView.TemplateQuery;
import org.quarkword.core.theme.BlockTemplatesView.TemplateView;

/**
 * The template and template part routes on a single site, as WordPress answers them for QuarkWord's own test theme
 * {@code qwrest} and stored rows (php run of the routes on the same theme, rows and users): who may read, the lists,
 * items and lookups with their fields per context, where a template comes from, the links per role, the OPTIONS
 * answers, the ids the routes read and the writes refused after WordPress's checks. The templates come from
 * {@link FakeBlockTemplatesView}, registered per test with WordPress's objects, so these tests pin what the routes
 * print of a template; the REST parity runs compare the templates themselves. Members of the site: the administrator
 * alice ("Site Admin"), the editor bob, the author jane ("Jane Doe"), the contributor dave and the subscriber erin.
 */
class TemplatesRoutesDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = RestApp.singleSite(
            TemplatesRoutesDbTest.class,
            FakeBlockTemplatesView.class,
            FakeBlockTemplatesView.Installed.class,
            PostFixtures.class,
            RawHttp.class,
            RawHttp.Reply.class);

    static final ObjectMapper MAPPER = new ObjectMapper();

    static final String TEMPLATE = "wp_template";

    static final String PART = "wp_template_part";

    static final String CANNOT_MANAGE = "{\"code\":\"rest_cannot_manage_templates\",\"message\":\"Sorry, you are not"
            + " allowed to access the templates on this site.\",\"data\":{\"status\":%d}}";

    static final String NOT_FOUND = "{\"code\":\"rest_template_not_found\",\"message\":\"No templates exist with that"
            + " id.\",\"data\":{\"status\":404}}";

    static final String NO_ROUTE = "{\"code\":\"rest_no_route\",\"message\":\"No route was found matching the URL and"
            + " request method.\",\"data\":{\"status\":404}}";

    static final String READ_ONLY =
            "{\"code\":\"rest_not_implemented\",\"message\":\"Templates are read-only.\",\"data\":{\"status\":501}}";

    static final String BAD_CONTEXT = "{\"code\":\"rest_invalid_param\",\"message\":\"Invalid parameter(s): context\","
            + "\"data\":{\"status\":400,\"params\":{\"context\":\"context is not one of view, embed, and edit.\"},"
            + "\"details\":{\"context\":{\"code\":\"rest_not_in_enum\",\"message\":\"context is not one of view, embed,"
            + " and edit.\",\"data\":null}}}}";

    static final String BAD_WP_ID = "{\"code\":\"rest_invalid_param\",\"message\":\"Invalid parameter(s): wp_id\","
            + "\"data\":{\"status\":400,\"params\":{\"wp_id\":\"wp_id is not of type integer.\"},\"details\":"
            + "{\"wp_id\":{\"code\":\"rest_invalid_type\",\"message\":\"wp_id is not of type integer.\","
            + "\"data\":{\"param\":\"wp_id\"}}}}}";

    static final String MISSING_SLUG = "{\"code\":\"rest_missing_callback_param\",\"message\":\"Missing parameter(s):"
            + " slug\",\"data\":{\"status\":400,\"params\":[\"slug\"]}}";

    static final String BAD_IS_CUSTOM = "{\"code\":\"rest_invalid_param\",\"message\":\"Invalid parameter(s):"
            + " is_custom\",\"data\":{\"status\":400,\"params\":{\"is_custom\":\"is_custom is not of type boolean.\"},"
            + "\"details\":{\"is_custom\":{\"code\":\"rest_invalid_type\",\"message\":\"is_custom is not of type"
            + " boolean.\",\"data\":{\"param\":\"is_custom\"}}}}}";

    static final String BAD_STATUS = "{\"code\":\"rest_invalid_param\",\"message\":\"Invalid parameter(s): status\","
            + "\"data\":{\"status\":400,\"params\":{\"status\":\"status is not one of publish, future, draft, pending,"
            + " and private.\"},\"details\":{\"status\":{\"code\":\"rest_not_in_enum\",\"message\":\"status is not one"
            + " of publish, future, draft, pending, and private.\",\"data\":null}}}}";

    static final String SHORT_SLUG = "{\"code\":\"rest_invalid_param\",\"message\":\"Invalid parameter(s): slug\","
            + "\"data\":{\"status\":400,\"params\":{\"slug\":\"slug must be at least 1 character long.\"},\"details\":"
            + "{\"slug\":{\"code\":\"rest_too_short\",\"message\":\"slug must be at least 1 character long.\",\"data\":"
            + "null}}}}";

    static final String BAD_FORCE = "{\"code\":\"rest_invalid_param\",\"message\":\"Invalid parameter(s): force\","
            + "\"data\":{\"status\":400,\"params\":{\"force\":\"force is not of type boolean.\"},\"details\":"
            + "{\"force\":{\"code\":\"rest_invalid_type\",\"message\":\"force is not of type boolean.\","
            + "\"data\":{\"param\":\"force\"}}}}}";

    static final String SLUG_PATTERN = "{\"code\":\"rest_invalid_param\",\"message\":\"Invalid parameter(s): slug,"
            + " status\",\"data\":{\"status\":400,\"params\":{\"slug\":\"slug does not match pattern"
            + " [a-zA-Z0-9_\\\\%-]+.\",\"status\":\"status is not one of publish, future, draft, pending, and"
            + " private.\"},\"details\":{\"slug\":{\"code\":\"rest_invalid_pattern\",\"message\":\"slug does not match"
            + " pattern [a-zA-Z0-9_\\\\%-]+.\",\"data\":null},\"status\":{\"code\":\"rest_not_in_enum\",\"message\":"
            + "\"status is not one of publish, future, draft, pending, and private.\",\"data\":null}}}}";

    static final String DEFAULT_404 =
            "Displays when a visitor views a non-existent page, such as a dead link or a mistyped URL.";

    // ---- WordPress's objects (php run of the routes; {site}, the ids and the authors are this site's)

    static final String SINGLE = "{\"id\":\"qwrest//single\",\"theme\":\"qwrest\",\"content\":{\"raw\":\"<!-- wp:tem"
            + "plate-part {\\\"slug\\\":\\\"header\\\",\\\"theme\\\":\\\"qwrest\\\"} /-->\\n\\n<!-- wp:paragrap"
            + "h -->\\n<p>DB single v3</p>\\n<!-- /wp:paragraph -->\"},\"slug\":\"single\",\"source\":\"custom\""
            + ",\"origin\":\"theme\",\"type\":\"wp_template\",\"description\":\"Single row\",\"title\":{\"raw\""
            + ":\"Single Posts\",\"rendered\":\"Single Posts\"},\"status\":\"publish\",\"wp_id\":{single},\"has"
            + "_theme_file\":true,\"is_custom\":false,\"author\":{admin},\"modified\":\"2026-01-11T09:00:00\",\""
            + "date\":\"2026-01-10T09:00:00\",\"author_text\":\"QW Rest\",\"original_source\":\"theme\",\"_link"
            + "s\":{\"self\":[{\"href\":\"{site}/wp-json/wp/v2/templates/qwrest//single\",\"targetHints\":{\"al"
            + "low\":[\"GET\",\"POST\",\"PUT\",\"PATCH\",\"DELETE\"]}}],\"collection\":[{\"href\":\"{site}/wp-j"
            + "son/wp/v2/templates\"}],\"about\":[{\"href\":\"{site}/wp-json/wp/v2/types/wp_template\"}],\"vers"
            + "ion-history\":[{\"count\":2,\"href\":\"{site}/wp-json/wp/v2/templates/qwrest//single/revisions\""
            + "}],\"predecessor-version\":[{\"id\":{rev},\"href\":\"{site}/wp-json/wp/v2/templates/qwrest//sing"
            + "le/revisions/{rev}\"}],\"wp:action-publish\":[{\"href\":\"{site}/wp-json/wp/v2/templates/qwrest/"
            + "/single\"}],\"wp:action-unfiltered-html\":[{\"href\":\"{site}/wp-json/wp/v2/templates/qwrest//si"
            + "ngle\"}],\"curies\":[{\"name\":\"wp\",\"href\":\"https://api.w.org/{rel}\",\"templated\":true}]}"
            + "}";
    static final String SINGLE_EMBED = "{\"id\":\"qwrest//single\",\"theme\":\"qwrest\",\"content\":[],\"slug\":\"si"
            + "ngle\",\"source\":\"custom\",\"origin\":\"theme\",\"type\":\"wp_template\",\"description\":\"Sin"
            + "gle row\",\"title\":{\"raw\":\"Single Posts\",\"rendered\":\"Single Posts\"},\"status\":\"publis"
            + "h\",\"wp_id\":{single},\"has_theme_file\":true,\"is_custom\":false,\"author\":{admin},\"author_t"
            + "ext\":\"QW Rest\",\"original_source\":\"theme\",\"_links\":{\"self\":[{\"href\":\"{site}/wp-json"
            + "/wp/v2/templates/qwrest//single\",\"targetHints\":{\"allow\":[\"GET\",\"POST\",\"PUT\",\"PATCH\""
            + ",\"DELETE\"]}}],\"collection\":[{\"href\":\"{site}/wp-json/wp/v2/templates\"}],\"about\":[{\"hre"
            + "f\":\"{site}/wp-json/wp/v2/types/wp_template\"}],\"version-history\":[{\"count\":2,\"href\":\"{s"
            + "ite}/wp-json/wp/v2/templates/qwrest//single/revisions\"}],\"predecessor-version\":[{\"id\":{rev}"
            + ",\"href\":\"{site}/wp-json/wp/v2/templates/qwrest//single/revisions/{rev}\"}],\"wp:action-publis"
            + "h\":[{\"href\":\"{site}/wp-json/wp/v2/templates/qwrest//single\"}],\"wp:action-unfiltered-html\""
            + ":[{\"href\":\"{site}/wp-json/wp/v2/templates/qwrest//single\"}],\"curies\":[{\"name\":\"wp\",\"h"
            + "ref\":\"https://api.w.org/{rel}\",\"templated\":true}]}}";
    static final String LANDING = "{\"id\":\"qwrest//my-landing\",\"theme\":\"qwrest\",\"content\":{\"raw\":\"<!-- w"
            + "p:paragraph -->\\n<p>DB my-landing</p>\\n<!-- /wp:paragraph -->\"},\"slug\":\"my-landing\",\"sou"
            + "rce\":\"custom\",\"origin\":null,\"type\":\"wp_template\",\"description\":\"Landing page\",\"tit"
            + "le\":{\"raw\":\"My Landing\",\"rendered\":\"My Landing\"},\"status\":\"publish\",\"wp_id\":{land"
            + "ing},\"has_theme_file\":false,\"is_custom\":true,\"author\":{jane},\"modified\":\"2026-01-12T09:"
            + "00:00\",\"date\":\"2026-01-12T09:00:00\",\"author_text\":\"Jane Doe\",\"original_source\":\"user"
            + "\",\"_links\":{\"self\":[{\"href\":\"{site}/wp-json/wp/v2/templates/qwrest//my-landing\",\"targe"
            + "tHints\":{\"allow\":[\"GET\",\"POST\",\"PUT\",\"PATCH\",\"DELETE\"]}}],\"collection\":[{\"href\""
            + ":\"{site}/wp-json/wp/v2/templates\"}],\"about\":[{\"href\":\"{site}/wp-json/wp/v2/types/wp_templ"
            + "ate\"}],\"version-history\":[{\"count\":0,\"href\":\"{site}/wp-json/wp/v2/templates/qwrest//my-l"
            + "anding/revisions\"}],\"wp:action-publish\":[{\"href\":\"{site}/wp-json/wp/v2/templates/qwrest//m"
            + "y-landing\"}],\"wp:action-unfiltered-html\":[{\"href\":\"{site}/wp-json/wp/v2/templates/qwrest//"
            + "my-landing\"}],\"curies\":[{\"name\":\"wp\",\"href\":\"https://api.w.org/{rel}\",\"templated\":t"
            + "rue}]}}";
    static final String SAMPLE = "{\"id\":\"qwrest//page-sample-page\",\"theme\":\"qwrest\",\"content\":{\"raw\":\"<"
            + "!-- wp:paragraph -->\\n<p>DB page-sample-page</p>\\n<!-- /wp:paragraph -->\"},\"slug\":\"page-sa"
            + "mple-page\",\"source\":\"custom\",\"origin\":null,\"type\":\"wp_template\",\"description\":\"Tem"
            + "plate for Sample Page\",\"title\":{\"raw\":\"Page: Sample Page\",\"rendered\":\"Page: Sample Pag"
            + "e\"},\"status\":\"publish\",\"wp_id\":{sample},\"has_theme_file\":false,\"is_custom\":false,\"au"
            + "thor\":{admin},\"modified\":\"2026-01-13T09:00:00\",\"date\":\"2026-01-13T09:00:00\",\"author_te"
            + "xt\":\"Site Admin\",\"original_source\":\"user\",\"_links\":{\"self\":[{\"href\":\"{site}/wp-jso"
            + "n/wp/v2/templates/qwrest//page-sample-page\",\"targetHints\":{\"allow\":[\"GET\",\"POST\",\"PUT\""
            + ",\"PATCH\",\"DELETE\"]}}],\"collection\":[{\"href\":\"{site}/wp-json/wp/v2/templates\"}],\"about"
            + "\":[{\"href\":\"{site}/wp-json/wp/v2/types/wp_template\"}],\"version-history\":[{\"count\":0,\"h"
            + "ref\":\"{site}/wp-json/wp/v2/templates/qwrest//page-sample-page/revisions\"}],\"wp:action-publis"
            + "h\":[{\"href\":\"{site}/wp-json/wp/v2/templates/qwrest//page-sample-page\"}],\"wp:action-unfilte"
            + "red-html\":[{\"href\":\"{site}/wp-json/wp/v2/templates/qwrest//page-sample-page\"}],\"curies\":["
            + "{\"name\":\"wp\",\"href\":\"https://api.w.org/{rel}\",\"templated\":true}]}}";
    static final String INDEX = "{\"id\":\"aaa-theme//index\",\"theme\":\"aaa-theme\",\"content\":{\"raw\":\"<!-- wp"
            + ":paragraph -->\\n<p>DB index</p>\\n<!-- /wp:paragraph -->\"},\"slug\":\"index\",\"source\":\"cus"
            + "tom\",\"origin\":null,\"type\":\"wp_template\",\"description\":\"\",\"title\":{\"raw\":\"Index t"
            + "wo themes\",\"rendered\":\"Index two themes\"},\"status\":\"publish\",\"wp_id\":{index},\"has_th"
            + "eme_file\":false,\"is_custom\":false,\"author\":{admin},\"modified\":\"2026-01-17T09:00:00\",\"d"
            + "ate\":\"2026-01-17T09:00:00\",\"author_text\":\"Site Admin\",\"original_source\":\"user\",\"_lin"
            + "ks\":{\"self\":[{\"href\":\"{site}/wp-json/wp/v2/templates/aaa-theme//index\",\"targetHints\":{\""
            + "allow\":[\"GET\",\"POST\",\"PUT\",\"PATCH\",\"DELETE\"]}}],\"collection\":[{\"href\":\"{site}/wp"
            + "-json/wp/v2/templates\"}],\"about\":[{\"href\":\"{site}/wp-json/wp/v2/types/wp_template\"}],\"ve"
            + "rsion-history\":[{\"count\":0,\"href\":\"{site}/wp-json/wp/v2/templates/aaa-theme//index/revisio"
            + "ns\"}],\"wp:action-publish\":[{\"href\":\"{site}/wp-json/wp/v2/templates/aaa-theme//index\"}],\""
            + "wp:action-unfiltered-html\":[{\"href\":\"{site}/wp-json/wp/v2/templates/aaa-theme//index\"}],\"c"
            + "uries\":[{\"name\":\"wp\",\"href\":\"https://api.w.org/{rel}\",\"templated\":true}]}}";
    static final String PAGE_WIDE = "{\"id\":\"qwrest//page-wide\",\"theme\":\"qwrest\",\"content\":{\"raw\":\"<!-- "
            + "wp:paragraph -->\\n<p>qwrest page-wide</p>\\n<!-- /wp:paragraph -->\\n\"},\"slug\":\"page-wide\""
            + ",\"source\":\"theme\",\"origin\":null,\"type\":\"wp_template\",\"description\":\"\",\"title\":{\""
            + "raw\":\"Page Wide\",\"rendered\":\"Page Wide\"},\"status\":\"publish\",\"wp_id\":0,\"has_theme_f"
            + "ile\":true,\"is_custom\":true,\"author\":0,\"modified\":null,\"date\":null,\"author_text\":\"QW "
            + "Rest\",\"original_source\":\"theme\",\"_links\":{\"self\":[{\"href\":\"{site}/wp-json/wp/v2/temp"
            + "lates/qwrest//page-wide\",\"targetHints\":{\"allow\":[\"GET\",\"POST\",\"PUT\",\"PATCH\",\"DELET"
            + "E\"]}}],\"collection\":[{\"href\":\"{site}/wp-json/wp/v2/templates\"}],\"about\":[{\"href\":\"{s"
            + "ite}/wp-json/wp/v2/types/wp_template\"}],\"wp:action-publish\":[{\"href\":\"{site}/wp-json/wp/v2"
            + "/templates/qwrest//page-wide\"}],\"wp:action-unfiltered-html\":[{\"href\":\"{site}/wp-json/wp/v2"
            + "/templates/qwrest//page-wide\"}],\"curies\":[{\"name\":\"wp\",\"href\":\"https://api.w.org/{rel}"
            + "\",\"templated\":true}]}}";
    static final String POST_PLAIN = "{\"id\":\"qwrest//post-plain\",\"theme\":\"qwrest\",\"content\":{\"raw\":\"<!-"
            + "- wp:paragraph -->\\n<p>qwrest post-plain</p>\\n<!-- /wp:paragraph -->\\n\"},\"slug\":\"post-pla"
            + "in\",\"source\":\"theme\",\"origin\":null,\"type\":\"wp_template\",\"description\":\"\",\"title\""
            + ":{\"raw\":\"Post Plain\",\"rendered\":\"Post Plain\"},\"status\":\"publish\",\"wp_id\":0,\"has_t"
            + "heme_file\":true,\"is_custom\":true,\"author\":0,\"modified\":null,\"date\":null,\"author_text\""
            + ":\"QW Rest\",\"original_source\":\"theme\",\"_links\":{\"self\":[{\"href\":\"{site}/wp-json/wp/v"
            + "2/templates/qwrest//post-plain\",\"targetHints\":{\"allow\":[\"GET\",\"POST\",\"PUT\",\"PATCH\","
            + "\"DELETE\"]}}],\"collection\":[{\"href\":\"{site}/wp-json/wp/v2/templates\"}],\"about\":[{\"href"
            + "\":\"{site}/wp-json/wp/v2/types/wp_template\"}],\"wp:action-publish\":[{\"href\":\"{site}/wp-jso"
            + "n/wp/v2/templates/qwrest//post-plain\"}],\"wp:action-unfiltered-html\":[{\"href\":\"{site}/wp-js"
            + "on/wp/v2/templates/qwrest//post-plain\"}],\"curies\":[{\"name\":\"wp\",\"href\":\"https://api.w."
            + "org/{rel}\",\"templated\":true}]}}";
    static final String NOT_FOUND_PAGE = "{\"id\":\"qwrest//404\",\"theme\":\"qwrest\",\"content\":{\"raw\":\"<!-- w"
            + "p:paragraph -->\\n<p>qwrest 404</p>\\n<!-- /wp:paragraph -->\\n\"},\"slug\":\"404\",\"source\":\""
            + "theme\",\"origin\":null,\"type\":\"wp_template\",\"description\":\"Displays when a visitor views"
            + " a non-existent page, such as a dead link or a mistyped URL.\",\"title\":{\"raw\":\"Page: 404\","
            + "\"rendered\":\"Page: 404\"},\"status\":\"publish\",\"wp_id\":0,\"has_theme_file\":true,\"is_cust"
            + "om\":false,\"author\":0,\"modified\":null,\"date\":null,\"author_text\":\"QW Rest\",\"original_s"
            + "ource\":\"theme\",\"_links\":{\"self\":[{\"href\":\"{site}/wp-json/wp/v2/templates/qwrest//404\""
            + ",\"targetHints\":{\"allow\":[\"GET\",\"POST\",\"PUT\",\"PATCH\",\"DELETE\"]}}],\"collection\":[{"
            + "\"href\":\"{site}/wp-json/wp/v2/templates\"}],\"about\":[{\"href\":\"{site}/wp-json/wp/v2/types/"
            + "wp_template\"}],\"wp:action-publish\":[{\"href\":\"{site}/wp-json/wp/v2/templates/qwrest//404\"}"
            + "],\"wp:action-unfiltered-html\":[{\"href\":\"{site}/wp-json/wp/v2/templates/qwrest//404\"}],\"cu"
            + "ries\":[{\"name\":\"wp\",\"href\":\"https://api.w.org/{rel}\",\"templated\":true}]}}";
    static final String HEADER = "{\"id\":\"qwrest//header\",\"theme\":\"qwrest\",\"content\":{\"raw\":\"<!-- wp:par"
            + "agraph -->\\n<p>DB part header</p>\\n<!-- /wp:paragraph -->\"},\"slug\":\"header\",\"source\":\""
            + "custom\",\"origin\":\"theme\",\"type\":\"wp_template_part\",\"description\":\"\",\"title\":{\"ra"
            + "w\":\"Header\",\"rendered\":\"Header\"},\"status\":\"publish\",\"wp_id\":{header},\"has_theme_fi"
            + "le\":true,\"author\":{admin},\"area\":\"header\",\"modified\":\"2026-01-20T09:00:00\",\"date\":\""
            + "2026-01-20T09:00:00\",\"author_text\":\"QW Rest\",\"original_source\":\"theme\",\"_links\":{\"se"
            + "lf\":[{\"href\":\"{site}/wp-json/wp/v2/template-parts/qwrest//header\",\"targetHints\":{\"allow\""
            + ":[\"GET\",\"POST\",\"PUT\",\"PATCH\",\"DELETE\"]}}],\"collection\":[{\"href\":\"{site}/wp-json/w"
            + "p/v2/template-parts\"}],\"about\":[{\"href\":\"{site}/wp-json/wp/v2/types/wp_template_part\"}],\""
            + "version-history\":[{\"count\":0,\"href\":\"{site}/wp-json/wp/v2/template-parts/qwrest//header/re"
            + "visions\"}],\"wp:action-publish\":[{\"href\":\"{site}/wp-json/wp/v2/template-parts/qwrest//heade"
            + "r\"}],\"wp:action-unfiltered-html\":[{\"href\":\"{site}/wp-json/wp/v2/template-parts/qwrest//hea"
            + "der\"}],\"curies\":[{\"name\":\"wp\",\"href\":\"https://api.w.org/{rel}\",\"templated\":true}]}}";
    static final String FOOTER = "{\"id\":\"qwrest//footer\",\"theme\":\"qwrest\",\"content\":{\"raw\":\"<!-- wp:par"
            + "agraph -->\\n<p>qwrest part footer</p>\\n<!-- /wp:paragraph -->\\n\"},\"slug\":\"footer\",\"sour"
            + "ce\":\"theme\",\"origin\":null,\"type\":\"wp_template_part\",\"description\":\"\",\"title\":{\"r"
            + "aw\":\"Footer\",\"rendered\":\"Footer\"},\"status\":\"publish\",\"wp_id\":0,\"has_theme_file\":t"
            + "rue,\"author\":0,\"area\":\"footer\",\"modified\":null,\"date\":null,\"author_text\":\"QW Rest\""
            + ",\"original_source\":\"theme\",\"_links\":{\"self\":[{\"href\":\"{site}/wp-json/wp/v2/template-p"
            + "arts/qwrest//footer\",\"targetHints\":{\"allow\":[\"GET\",\"POST\",\"PUT\",\"PATCH\",\"DELETE\"]"
            + "}}],\"collection\":[{\"href\":\"{site}/wp-json/wp/v2/template-parts\"}],\"about\":[{\"href\":\"{"
            + "site}/wp-json/wp/v2/types/wp_template_part\"}],\"wp:action-publish\":[{\"href\":\"{site}/wp-json"
            + "/wp/v2/template-parts/qwrest//footer\"}],\"wp:action-unfiltered-html\":[{\"href\":\"{site}/wp-js"
            + "on/wp/v2/template-parts/qwrest//footer\"}],\"curies\":[{\"name\":\"wp\",\"href\":\"https://api.w"
            + ".org/{rel}\",\"templated\":true}]}}";
    static final String EXTRA = "{\"id\":\"qwrest//extra\",\"theme\":\"qwrest\",\"content\":{\"raw\":\"<!-- wp:parag"
            + "raph -->\\n<p>qwrest part extra</p>\\n<!-- /wp:paragraph -->\\n\"},\"slug\":\"extra\",\"source\""
            + ":\"theme\",\"origin\":null,\"type\":\"wp_template_part\",\"description\":\"\",\"title\":{\"raw\""
            + ":\"extra\",\"rendered\":\"extra\"},\"status\":\"publish\",\"wp_id\":0,\"has_theme_file\":true,\""
            + "author\":0,\"area\":\"uncategorized\",\"modified\":null,\"date\":null,\"author_text\":\"QW Rest\""
            + ",\"original_source\":\"theme\",\"_links\":{\"self\":[{\"href\":\"{site}/wp-json/wp/v2/template-p"
            + "arts/qwrest//extra\",\"targetHints\":{\"allow\":[\"GET\",\"POST\",\"PUT\",\"PATCH\",\"DELETE\"]}"
            + "}],\"collection\":[{\"href\":\"{site}/wp-json/wp/v2/template-parts\"}],\"about\":[{\"href\":\"{s"
            + "ite}/wp-json/wp/v2/types/wp_template_part\"}],\"wp:action-publish\":[{\"href\":\"{site}/wp-json/"
            + "wp/v2/template-parts/qwrest//extra\"}],\"wp:action-unfiltered-html\":[{\"href\":\"{site}/wp-json"
            + "/wp/v2/template-parts/qwrest//extra\"}],\"curies\":[{\"name\":\"wp\",\"href\":\"https://api.w.or"
            + "g/{rel}\",\"templated\":true}]}}";
    static final String NO_AREA = "{\"id\":\"qwrest//no-area\",\"theme\":\"qwrest\",\"content\":{\"raw\":\"<!-- wp:p"
            + "aragraph -->\\n<p>DB part no-area</p>\\n<!-- /wp:paragraph -->\"},\"slug\":\"no-area\",\"source\""
            + ":\"custom\",\"origin\":null,\"type\":\"wp_template_part\",\"description\":\"\",\"title\":{\"raw\""
            + ":\"No area\",\"rendered\":\"No area\"},\"status\":\"publish\",\"wp_id\":{noarea},\"has_theme_fil"
            + "e\":false,\"author\":{admin},\"area\":null,\"modified\":\"2026-01-22T09:00:00\",\"date\":\"2026-"
            + "01-22T09:00:00\",\"author_text\":\"Site Admin\",\"original_source\":\"user\",\"_links\":{\"self\""
            + ":[{\"href\":\"{site}/wp-json/wp/v2/template-parts/qwrest//no-area\",\"targetHints\":{\"allow\":["
            + "\"GET\",\"POST\",\"PUT\",\"PATCH\",\"DELETE\"]}}],\"collection\":[{\"href\":\"{site}/wp-json/wp/"
            + "v2/template-parts\"}],\"about\":[{\"href\":\"{site}/wp-json/wp/v2/types/wp_template_part\"}],\"v"
            + "ersion-history\":[{\"count\":0,\"href\":\"{site}/wp-json/wp/v2/template-parts/qwrest//no-area/re"
            + "visions\"}],\"wp:action-publish\":[{\"href\":\"{site}/wp-json/wp/v2/template-parts/qwrest//no-ar"
            + "ea\"}],\"wp:action-unfiltered-html\":[{\"href\":\"{site}/wp-json/wp/v2/template-parts/qwrest//no"
            + "-area\"}],\"curies\":[{\"name\":\"wp\",\"href\":\"https://api.w.org/{rel}\",\"templated\":true}]"
            + "}}";
    static final String MY_PART = "{\"id\":\"qwrest//my-part\",\"theme\":\"qwrest\",\"content\":{\"raw\":\"<!-- wp:p"
            + "aragraph -->\\n<p>DB part my-part</p>\\n<!-- /wp:paragraph -->\"},\"slug\":\"my-part\",\"source\""
            + ":\"custom\",\"origin\":null,\"type\":\"wp_template_part\",\"description\":\"\",\"title\":{\"raw\""
            + ":\"My part\",\"rendered\":\"My part\"},\"status\":\"publish\",\"wp_id\":{mypart},\"has_theme_fil"
            + "e\":false,\"author\":{admin},\"area\":\"uncategorized\",\"modified\":\"2026-01-21T09:00:00\",\"d"
            + "ate\":\"2026-01-21T09:00:00\",\"author_text\":\"Site Admin\",\"original_source\":\"user\",\"_lin"
            + "ks\":{\"self\":[{\"href\":\"{site}/wp-json/wp/v2/template-parts/qwrest//my-part\",\"targetHints\""
            + ":{\"allow\":[\"GET\",\"POST\",\"PUT\",\"PATCH\",\"DELETE\"]}}],\"collection\":[{\"href\":\"{site"
            + "}/wp-json/wp/v2/template-parts\"}],\"about\":[{\"href\":\"{site}/wp-json/wp/v2/types/wp_template"
            + "_part\"}],\"version-history\":[{\"count\":0,\"href\":\"{site}/wp-json/wp/v2/template-parts/qwres"
            + "t//my-part/revisions\"}],\"wp:action-publish\":[{\"href\":\"{site}/wp-json/wp/v2/template-parts/"
            + "qwrest//my-part\"}],\"wp:action-unfiltered-html\":[{\"href\":\"{site}/wp-json/wp/v2/template-par"
            + "ts/qwrest//my-part\"}],\"curies\":[{\"name\":\"wp\",\"href\":\"https://api.w.org/{rel}\",\"templ"
            + "ated\":true}]}}";
    static final String HEADER_EMBED = "{\"id\":\"qwrest//header\",\"theme\":\"qwrest\",\"content\":[],\"slug\":\"he"
            + "ader\",\"source\":\"custom\",\"origin\":\"theme\",\"type\":\"wp_template_part\",\"description\":"
            + "\"\",\"title\":{\"raw\":\"Header\",\"rendered\":\"Header\"},\"status\":\"publish\",\"wp_id\":{he"
            + "ader},\"has_theme_file\":true,\"author\":{admin},\"area\":\"header\",\"author_text\":\"QW Rest\""
            + ",\"original_source\":\"theme\",\"_links\":{\"self\":[{\"href\":\"{site}/wp-json/wp/v2/template-p"
            + "arts/qwrest//header\",\"targetHints\":{\"allow\":[\"GET\",\"POST\",\"PUT\",\"PATCH\",\"DELETE\"]"
            + "}}],\"collection\":[{\"href\":\"{site}/wp-json/wp/v2/template-parts\"}],\"about\":[{\"href\":\"{"
            + "site}/wp-json/wp/v2/types/wp_template_part\"}],\"version-history\":[{\"count\":0,\"href\":\"{sit"
            + "e}/wp-json/wp/v2/template-parts/qwrest//header/revisions\"}],\"wp:action-publish\":[{\"href\":\""
            + "{site}/wp-json/wp/v2/template-parts/qwrest//header\"}],\"wp:action-unfiltered-html\":[{\"href\":"
            + "\"{site}/wp-json/wp/v2/template-parts/qwrest//header\"}],\"curies\":[{\"name\":\"wp\",\"href\":\""
            + "https://api.w.org/{rel}\",\"templated\":true}]}}";
    static final String SINGLE_LINKS_CONTRIBUTOR = "{\"self\":[{\"href\":\"{site}/wp-json/wp/v2/templates/qwrest//si"
            + "ngle\",\"targetHints\":{\"allow\":[\"GET\"]}}],\"collection\":[{\"href\":\"{site}/wp-json/wp/v2/"
            + "templates\"}],\"about\":[{\"href\":\"{site}/wp-json/wp/v2/types/wp_template\"}],\"version-histor"
            + "y\":[{\"count\":2,\"href\":\"{site}/wp-json/wp/v2/templates/qwrest//single/revisions\"}],\"prede"
            + "cessor-version\":[{\"id\":{rev},\"href\":\"{site}/wp-json/wp/v2/templates/qwrest//single/revisio"
            + "ns/{rev}\"}]}";
    static final String SINGLE_LINKS_EDITOR = "{\"self\":[{\"href\":\"{site}/wp-json/wp/v2/templates/qwrest//single\""
            + ",\"targetHints\":{\"allow\":[\"GET\"]}}],\"collection\":[{\"href\":\"{site}/wp-json/wp/v2/templa"
            + "tes\"}],\"about\":[{\"href\":\"{site}/wp-json/wp/v2/types/wp_template\"}],\"version-history\":[{"
            + "\"count\":2,\"href\":\"{site}/wp-json/wp/v2/templates/qwrest//single/revisions\"}],\"predecessor"
            + "-version\":[{\"id\":{rev},\"href\":\"{site}/wp-json/wp/v2/templates/qwrest//single/revisions/{re"
            + "v}\"}],\"wp:action-unfiltered-html\":[{\"href\":\"{site}/wp-json/wp/v2/templates/qwrest//single\""
            + "}],\"curies\":[{\"name\":\"wp\",\"href\":\"https://api.w.org/{rel}\",\"templated\":true}]}";
    static final String PARTS_LOOKUP = "{\"id\":\"aaa-theme//index\",\"theme\":\"aaa-theme\",\"content\":{\"raw\":\""
            + "<!-- wp:paragraph -->\\n<p>DB index</p>\\n<!-- /wp:paragraph -->\"},\"slug\":\"index\",\"source\""
            + ":\"custom\",\"origin\":null,\"type\":\"wp_template\",\"description\":\"\",\"title\":{\"raw\":\"I"
            + "ndex two themes\",\"rendered\":\"Index two themes\"},\"status\":\"publish\",\"wp_id\":{index},\""
            + "has_theme_file\":false,\"author\":{admin},\"modified\":\"2026-01-17T09:00:00\",\"date\":\"2026-0"
            + "1-17T09:00:00\",\"author_text\":\"Site Admin\",\"original_source\":\"user\",\"_links\":{\"self\""
            + ":[{\"href\":\"{site}/wp-json/wp/v2/template-parts/aaa-theme//index\",\"targetHints\":{\"allow\":"
            + "[\"GET\",\"POST\",\"PUT\",\"PATCH\",\"DELETE\"]}}],\"collection\":[{\"href\":\"{site}/wp-json/wp"
            + "/v2/template-parts\"}],\"about\":[{\"href\":\"{site}/wp-json/wp/v2/types/wp_template_part\"}],\""
            + "wp:action-publish\":[{\"href\":\"{site}/wp-json/wp/v2/template-parts/aaa-theme//index\"}],\"wp:a"
            + "ction-unfiltered-html\":[{\"href\":\"{site}/wp-json/wp/v2/template-parts/aaa-theme//index\"}],\""
            + "curies\":[{\"name\":\"wp\",\"href\":\"https://api.w.org/{rel}\",\"templated\":true}]}}";

    /**
     * The bound of one list of 5,000 files and 1,000 rows (at least eight times the time measured on a developer host,
     * in whole seconds).
     */
    static final long LIST_BOUND_SECONDS = 8;

    /**
     * The bound of the same list with every field (each content parsed and written again, each item's links and
     * permissions worked out), at least eight times the time measured on a developer host, in whole seconds.
     */
    static final long WHOLE_LIST_BOUND_SECONDS = 240;

    static AgroalDataSource data;
    static long alice;
    static long bob;
    static long jane;
    static long dave;
    static long erin;
    static PostId single;
    static PostId landing;
    static PostId sample;
    static PostId index;
    static PostId header;
    static PostId noArea;
    static PostId myPart;
    static long rev;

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
        revision(single, "2026-01-10T10:00:00Z");
        rev = revision(single, "2026-01-11T09:00:00Z");
        landing = TestData.post(data, MAIN, TEMPLATE, "publish", "my-landing", "My Landing");
        sample = TestData.post(data, MAIN, TEMPLATE, "publish", "page-sample-page", "");
        index = TestData.post(data, MAIN, TEMPLATE, "publish", "index", "Index two themes");
        header = TestData.post(data, MAIN, PART, "publish", "header", "Header");
        noArea = TestData.post(data, MAIN, PART, "publish", "no-area", "No area");
        myPart = TestData.post(data, MAIN, PART, "publish", "my-part", "My part");
        Jdbc.option(MAIN, "blogname", "\"Test\"");
    }

    @BeforeEach
    void register() {
        Jdbc.option(MAIN, "stylesheet", "\"qwrest\"");
        FakeBlockTemplatesView.reset();
        for (TemplateView template : List.of(
                singleView(),
                landingView(),
                sampleView(),
                indexView(),
                pageWideView(),
                postPlainView(),
                notFoundPageView(),
                headerView(),
                noAreaView(),
                myPartView(),
                footerView(),
                extraView())) {
            FakeBlockTemplatesView.item(template);
        }
        FakeBlockTemplatesView.LISTS.put(
                FakeBlockTemplatesView.key(TEMPLATE, TemplateQuery.none()),
                List.of(
                        indexView(),
                        sampleView(),
                        landingView(),
                        singleView(),
                        pageWideView(),
                        notFoundPageView(),
                        postPlainView()));
        FakeBlockTemplatesView.LISTS.put(
                FakeBlockTemplatesView.key(PART, TemplateQuery.none()),
                List.of(noAreaView(), myPartView(), headerView(), footerView(), extraView()));
    }

    @Test
    void hc23ReadPermissionPerRole() {
        Map<String, String> adminAllow = Map.of(
                "/templates",
                "GET, POST",
                "/templates/qwrest//single",
                "GET, POST, PUT, PATCH, DELETE",
                "/templates/lookup?slug=single-post-first-post",
                "GET",
                "/template-parts",
                "GET, POST",
                "/template-parts/qwrest//header",
                "GET, POST, PUT, PATCH, DELETE",
                "/template-parts/lookup?slug=header",
                "GET");
        for (Map.Entry<String, String> route : adminAllow.entrySet()) {
            assertAnswer(get(0, route.getKey()), 401, String.format(CANNOT_MANAGE, 401), null);
            assertAnswer(get(erin, route.getKey()), 403, String.format(CANNOT_MANAGE, 403), null);
            for (long reader : List.of(dave, jane, bob, alice)) {
                Response answer = get(reader, route.getKey());
                assertThat(answer.statusCode()).as(route.getKey()).isEqualTo(200);
                String allow = reader == alice ? route.getValue() : "GET";
                assertThat(answer.header("Allow")).as(route.getKey()).isEqualTo(allow);
            }
        }
        // no extra check for the edit context: a contributor reads the raw content and its block version
        JsonNode edit = json(get(dave, "/templates/qwrest//single?context=edit").asString());
        assertThat(edit.at("/content/block_version").asInt()).isEqualTo(1);
        // nothing is looked up before the permission: an unknown id is refused to anonymous callers first
        assertAnswer(get(0, "/templates/qwrest//nosuch"), 401, String.format(CANNOT_MANAGE, 401), null);
        assertAnswer(get(dave, "/templates/qwrest//nosuch"), 404, NOT_FOUND, "GET");
    }

    @Test
    void hc24ListBody() {
        Response templates = get(alice, "/templates");
        assertThat(compact(templates))
                .isEqualTo(expected("[" + INDEX + "," + SAMPLE + "," + LANDING + "," + SINGLE + "," + PAGE_WIDE + ","
                        + NOT_FOUND_PAGE + "," + POST_PLAIN + "]"));
        assertThat(templates.header("X-WP-Total")).isNull();
        assertThat(compact(get(alice, "/template-parts")))
                .isEqualTo(expected("[" + NO_AREA + "," + MY_PART + "," + HEADER + "," + FOOTER + "," + EXTRA + "]"));
        assertThat(FakeBlockTemplatesView.CALLS)
                .contains("templates wp_template wp_id=- area=- post_type=-")
                .contains("templates wp_template_part wp_id=- area=- post_type=-");
    }

    @Test
    void hc26FieldOrderPerContext() {
        assertThat(compact(get(alice, "/templates/qwrest//single"))).isEqualTo(expected(SINGLE));
        assertThat(compact(get(alice, "/templates/qwrest//single?context=embed")))
                .isEqualTo(expected(SINGLE_EMBED));
        assertThat(compact(get(alice, "/template-parts/qwrest//header?context=embed")))
                .isEqualTo(expected(HEADER_EMBED));
        JsonNode view = json(get(alice, "/templates/qwrest//single").asString());
        JsonNode edit =
                json(get(alice, "/templates/qwrest//single?context=edit").asString());
        assertThat(fieldNames(edit)).isEqualTo(fieldNames(view));
        assertThat(fieldNames(edit.get("content"))).containsExactly("raw", "block_version");
        assertThat(fieldNames(json(get(alice, "/templates/qwrest//page-wide?context=edit")
                                .asString())
                        .get("content")))
                .containsExactly("raw", "block_version");
        assertThat(compact(get(alice, "/templates/qwrest//single?_fields=id,wp_id")))
                .isEqualTo(expected("{\"id\":\"qwrest//single\",\"wp_id\":{single}}"));
        assertThat(compact(get(alice, "/templates/qwrest//single?_fields=title,content.block_version&context=edit")))
                .isEqualTo("{\"content\":{\"block_version\":1},\"title\":{\"raw\":\"Single Posts\",\"rendered\":"
                        + "\"Single Posts\"}}");
        assertThat(compact(get(alice, "/templates/qwrest//single?_fields=content&context=embed")))
                .isEqualTo("{\"content\":[]}");
        assertAnswer(
                get(alice, "/templates/qwrest//single?context=bogus"),
                400,
                BAD_CONTEXT,
                "GET, POST, PUT, PATCH, DELETE");
        assertAnswer(get(0, "/templates?context=bogus"), 400, BAD_CONTEXT, null);
    }

    @Test
    void hc26OriginalSourceAndAuthorText() {
        long missing = 999_999_999L;
        // slug, author, theme file, origin -> original source, author text (php run over the same combinations)
        Object[][] cases = {
            {"404", Optional.of(bob), true, Optional.empty(), "theme", "QW Rest"},
            {"mine-d", Optional.of(bob), false, Optional.of("plugin"), "plugin", "qwrest"},
            {"mine-c", Optional.of(missing), false, Optional.empty(), "user", "Unknown author"},
            {"mine-b", Optional.empty(), false, Optional.of("theme"), "site", "Test"},
            {"mine-a", Optional.empty(), false, Optional.empty(), "site", "Test"},
            {"archive", Optional.of(missing), true, Optional.empty(), "theme", "QW Rest"},
            {"search", Optional.empty(), true, Optional.empty(), "theme", "QW Rest"},
            {"page", Optional.of(alice), true, Optional.of("other"), "user", "Site Admin"},
            {"home", Optional.of(alice), true, Optional.of("plugin"), "plugin", "qwrest"},
            {"single", Optional.of(alice), true, Optional.of("theme"), "theme", "QW Rest"}
        };
        for (Object[] row : cases) {
            @SuppressWarnings("unchecked")
            Optional<Long> author = (Optional<Long>) row[1];
            @SuppressWarnings("unchecked")
            Optional<String> origin = (Optional<String>) row[3];
            FakeBlockTemplatesView.item(row(
                    TEMPLATE,
                    "qwrest",
                    (String) row[0],
                    "c",
                    origin,
                    "T " + row[0],
                    "",
                    "publish",
                    landing,
                    (Boolean) row[2],
                    true,
                    author.map(UserId::of),
                    Optional.empty(),
                    "2026-01-10T09:00:00",
                    "2026-01-10T09:00:00"));
            JsonNode body = json(get(alice, "/templates/qwrest//" + row[0]).asString());
            assertThat(body.get("original_source").asText()).as((String) row[0]).isEqualTo(row[4]);
            assertThat(body.get("author_text").asText()).as((String) row[0]).isEqualTo(row[5]);
        }
        JsonNode file = json(get(alice, "/templates/qwrest//page-wide").asString());
        assertThat(file.get("original_source").asText()).isEqualTo("theme");
        assertThat(file.get("author_text").asText()).isEqualTo("QW Rest");
    }

    @Test
    void hc26ContentIsWrittenAgainCanonically() {
        // php run: the routes parse the content, resolve its pattern blocks and write it again in the canonical form
        FakeBlockTemplatesView.item(row(
                TEMPLATE,
                "qwrest",
                "odd",
                "<!-- wp:paragraph {\"b\" : 1,  \"a\":2} -->\n<p>x</p>\n<!-- /wp:paragraph -->\n\n"
                        + "<!-- wp:separator {} /-->"
                        + "  tail\n<!-- wp:pattern {\"slug\":\"qwp/none\"} /-->",
                Optional.empty(),
                "odd",
                "",
                "publish",
                landing,
                false,
                true,
                Optional.empty(),
                Optional.empty(),
                "2026-03-01T09:00:00",
                "2026-03-01T09:00:00"));
        assertThat(compact(get(alice, "/templates/qwrest//odd?context=edit&_fields=content")))
                .isEqualTo("{\"content\":{\"raw\":\"<!-- wp:paragraph {\\\"b\\\":1,\\\"a\\\":2} -->\\n<p>x</p>\\n"
                        + "<!-- /wp:paragraph -->\\n\\n<!-- wp:separator /-->  tail\\n<!-- wp:pattern"
                        + " {\\\"slug\\\":\\\"qwp/none\\\"} /-->\",\"block_version\":1}}");
    }

    @Test
    void hc28ItemIdForms() {
        // one slash reads as two: the same object
        assertThat(compact(get(alice, "/templates/qwrest/single"))).isEqualTo(expected(SINGLE));
        assertThat(FakeBlockTemplatesView.CALLS).contains("template wp_template qwrest//single");
        assertAnswer(get(alice, "/templates/single"), 404, NOT_FOUND, "GET, POST, PUT, PATCH, DELETE");
        assertThat(FakeBlockTemplatesView.CALLS).contains("template wp_template single");
        // a part's id is no template
        assertAnswer(get(alice, "/templates/qwrest//header"), 404, NOT_FOUND, "GET, POST, PUT, PATCH, DELETE");
        // the theme's file alone with source theme or plugin
        TemplateView singleFile = file(
                TEMPLATE,
                "qwrest",
                "single",
                "<!-- wp:paragraph -->\n<p>qwrest single</p>\n<!-- /wp:paragraph -->\n",
                "Single Posts",
                "",
                false,
                Optional.empty());
        FakeBlockTemplatesView.ITEMS.put(FakeBlockTemplatesView.itemKey(TEMPLATE, "qwrest//single", true), singleFile);
        for (String source : List.of("theme", "plugin")) {
            JsonNode body = json(
                    get(alice, "/templates/qwrest//single?source=" + source).asString());
            assertThat(body.get("source").asText()).isEqualTo("theme");
            assertThat(body.get("wp_id").asLong()).isZero();
        }
        assertThat(FakeBlockTemplatesView.CALLS).contains("template wp_template file qwrest//single");
        assertThat(json(get(alice, "/templates/qwrest//single?source=custom").asString())
                        .get("source")
                        .asText())
                .isEqualTo("custom");
        // the id the item route hands on: the path decoded once (as WordPress decodes the id it matched in the path
        // as sent), + as a space, a single last slash doubled, a trailing slash dropped, the letters as they came
        FakeBlockTemplatesView.CALLS.clear();
        for (String id : List.of(
                "qwrest//sing%256ce",
                "qwrest/a+b", "qwrest/single/", "QWREST//single", "qwrest//%252e%252e/templates/index")) {
            // sent as it is: an HTTP client would merge the double slashes
            RawHttp.get("/wp-json/wp/v2/templates/" + id, bearer(alice));
        }
        assertThat(FakeBlockTemplatesView.CALLS)
                .containsSubsequence(
                        "template wp_template qwrest//sing%6ce",
                        "template wp_template qwrest//a b",
                        "template wp_template qwrest//single",
                        "template wp_template QWREST//single",
                        "template wp_template qwrest//%2e%2e/templates//index");
    }

    @Test
    void hc29ListFilters() {
        List<String> asked = new ArrayList<>();
        for (String query : List.of(
                "?wp_id=12",
                "?wp_id=0",
                "?wp_id=-1",
                "?area=header",
                "?post_type=page",
                "?post_type=",
                "?area=uncategorized&post_type=post")) {
            FakeBlockTemplatesView.CALLS.clear();
            assertThat(get(alice, "/templates" + query).statusCode()).isEqualTo(200);
            assertThat(get(alice, "/template-parts" + query).statusCode()).isEqualTo(200);
            asked.addAll(FakeBlockTemplatesView.CALLS.stream()
                    .filter(call -> call.startsWith("templates "))
                    .toList());
        }
        assertThat(asked)
                .containsExactly(
                        "templates wp_template wp_id=12 area=- post_type=-",
                        "templates wp_template_part wp_id=12 area=- post_type=-",
                        "templates wp_template wp_id=stored area=- post_type=-",
                        "templates wp_template_part wp_id=stored area=- post_type=-",
                        "templates wp_template wp_id=stored area=- post_type=-",
                        "templates wp_template_part wp_id=stored area=- post_type=-",
                        "templates wp_template wp_id=- area=header post_type=-",
                        "templates wp_template_part wp_id=- area=header post_type=-",
                        "templates wp_template wp_id=- area=- post_type=page",
                        "templates wp_template_part wp_id=- area=- post_type=page",
                        "templates wp_template wp_id=- area=- post_type=",
                        "templates wp_template_part wp_id=- area=- post_type=",
                        "templates wp_template wp_id=- area=uncategorized post_type=post",
                        "templates wp_template_part wp_id=- area=uncategorized post_type=post");
        // the view's answer for the filter is the list
        FakeBlockTemplatesView.LISTS.put(
                "wp_template_part wp_id=- area=header post_type=-", List.of(headerView(), footerView()));
        assertThat(compact(get(alice, "/template-parts?area=header")))
                .isEqualTo(expected("[" + HEADER + "," + FOOTER + "]"));
        // the arguments are checked before the permission
        assertAnswer(get(0, "/templates?wp_id=abc"), 400, BAD_WP_ID, null);
        assertThat(get(alice, "/templates?area[]=x").statusCode()).isEqualTo(400);
        assertThat(get(alice, "/templates?post_type[]=x").statusCode()).isEqualTo(400);
    }

    @Test
    void hc31ClassicTheme() {
        Jdbc.option(MAIN, "stylesheet", "\"quarkword\"");
        FakeBlockTemplatesView.reset();
        for (String route : List.of("/templates", "/template-parts")) {
            Response list = get(dave, route);
            assertThat(list.statusCode()).isEqualTo(200);
            assertThat(list.asString()).isEqualTo("[]");
        }
        for (String route : List.of("/templates/lookup?slug=front-page", "/template-parts/lookup?slug=header")) {
            Response lookup = get(alice, route);
            assertThat(lookup.statusCode()).isEqualTo(200);
            assertThat(lookup.asString()).isEqualTo("{}");
        }
        assertAnswer(get(alice, "/templates/quarkword//index"), 404, NOT_FOUND, "GET, POST, PUT, PATCH, DELETE");
    }

    @Test
    void hc32LinksPerRole() {
        for (long reader : List.of(dave, jane)) {
            assertThat(json(get(reader, "/templates/qwrest//single").asString())
                            .get("_links")
                            .toString())
                    .isEqualTo(expected(SINGLE_LINKS_CONTRIBUTOR));
        }
        assertThat(json(get(bob, "/templates/qwrest//single").asString())
                        .get("_links")
                        .toString())
                .isEqualTo(expected(SINGLE_LINKS_EDITOR));
        assertThat(json(get(alice, "/templates/qwrest//single").asString())
                        .get("_links")
                        .toString())
                .isEqualTo(json(expected(SINGLE)).get("_links").toString());
        // a file has no revision history; the history follows what the route's own lookup of the id finds
        assertThat(fieldNames(json(get(dave, "/templates/qwrest//page-wide").asString())
                        .get("_links")))
                .containsExactly("self", "collection", "about");
    }

    @Test
    void hc33OptionsPerBase() {
        Map<String, String> digests = Map.of(
                "/templates", "d6bb576de594a7ddfafb3529c373ee04651e71f6649418e9c8a749578a56cb42",
                "/template-parts", "6bc640611459d30cebb21fc6876d884b1ca87fa5c28b71e8ab910d127510c07a",
                "/templates/qwrest//single", "da391452e25fa37bf97ea35f2dd280b616f4c0c14296b8dc050d3066ae090d0a",
                "/template-parts/qwrest//header", "f5123b1e855d34454984619af801aedaeca95b3fec171431e5e293db2fce5390",
                "/templates/lookup", "d88e155f9796b6a2c9a2ef07cae7d66766bb8e2652b84df3642b18089e46fce4",
                "/template-parts/lookup", "aef046717003a8ae5915fa7aa12f5baca1c6733848b085fffa260fc4f97f2e6c");
        for (Map.Entry<String, String> route : digests.entrySet()) {
            String body = null;
            for (long caller : List.of(0L, erin, dave, bob, alice)) {
                Response options =
                        Http.as(bearer(caller)).urlEncodingEnabled(false).options("/wp-json/wp/v2" + route.getKey());
                assertThat(options.statusCode()).isEqualTo(200);
                String allow = caller == 0 || caller == erin
                        ? null
                        : caller != alice || route.getKey().endsWith("lookup")
                                ? "GET"
                                : route.getKey().contains("//") ? "GET, POST, PUT, PATCH, DELETE" : "GET, POST";
                assertThat(options.header("Allow"))
                        .as(route.getKey() + " as " + caller)
                        .isEqualTo(allow);
                body = body == null ? options.asString() : body;
                assertThat(options.asString()).isEqualTo(body);
            }
            String wordpress = compact(body).replace(expected("{site}"), "http://example.org");
            assertThat(sha256(wordpress)).as(route.getKey() + " " + wordpress).isEqualTo(route.getValue());
        }
    }

    @Test
    void hc34Lookup() {
        assertAnswer(get(0, "/templates/lookup"), 400, MISSING_SLUG, null);
        assertAnswer(get(alice, "/template-parts/lookup"), 400, MISSING_SLUG, "GET");
        assertAnswer(get(alice, "/templates/lookup?slug=x&is_custom=maybe"), 400, BAD_IS_CUSTOM, "GET");
        FakeBlockTemplatesView.LOOKUPS.put("single-post-first-post is_custom=false prefix=-", singleView());
        FakeBlockTemplatesView.LOOKUPS.put("taxonomy-books is_custom=false prefix=taxonomy", pageWideView());
        assertThat(compact(get(alice, "/templates/lookup?slug=single-post-first-post")))
                .isEqualTo(expected(SINGLE));
        assertThat(compact(get(alice, "/templates/lookup?slug=taxonomy-books&template_prefix=taxonomy")))
                .isEqualTo(expected(PAGE_WIDE));
        FakeBlockTemplatesView.CALLS.clear();
        for (String query : List.of(
                "slug=nosuch-slug",
                "slug=page-wide&is_custom=true",
                "slug=x&is_custom=1",
                "slug=",
                "slug=0",
                "slug=front-page&_fields=id")) {
            Response nothing = get(alice, "/templates/lookup?" + query);
            assertThat(nothing.statusCode()).isEqualTo(200);
            assertThat(nothing.asString()).as(query).isEqualTo("{}");
        }
        assertThat(FakeBlockTemplatesView.CALLS)
                .containsExactly(
                        "lookup nosuch-slug is_custom=false prefix=-",
                        "lookup page-wide is_custom=true prefix=-",
                        "lookup x is_custom=true prefix=-",
                        "lookup  is_custom=false prefix=-",
                        "lookup 0 is_custom=false prefix=-",
                        "lookup front-page is_custom=false prefix=-");
        // the lookup declares no context: an unknown one leaves the links alone
        FakeBlockTemplatesView.LOOKUPS.put("front-page is_custom=false prefix=-", pageWideView());
        assertThat(fieldNames(json(get(alice, "/templates/lookup?slug=front-page&context=bogus")
                        .asString())))
                .containsExactly("_links");
    }

    @Test
    void hc34PartsLookupAnswersATemplate() {
        FakeBlockTemplatesView.LOOKUPS.put("header is_custom=false prefix=-", indexView());
        assertThat(compact(get(alice, "/template-parts/lookup?slug=header"))).isEqualTo(expected(PARTS_LOOKUP));
    }

    @Test
    void hc35WritesAfterTheChecks() {
        String before = counts();
        // the arguments first, for anyone
        for (long caller : List.of(0L, alice)) {
            assertAnswer(
                    post(caller, "/templates", "{\"title\":\"no slug\"}"),
                    400,
                    MISSING_SLUG,
                    caller == 0 ? null : "GET, POST");
            assertThat(compact(post(caller, "/templates", "{\"slug\":\"x\",\"status\":\"bogus\"}")))
                    .isEqualTo(BAD_STATUS);
            assertThat(compact(post(caller, "/templates", "{\"slug\":\"!\",\"status\":\"bogus\"}")))
                    .isEqualTo(SLUG_PATTERN);
            assertThat(compact(post(caller, "/templates", "{\"slug\":\"\"}"))).isEqualTo(SHORT_SLUG);
            assertThat(compact(Http.as(bearer(caller))
                            .urlEncodingEnabled(false)
                            .delete("/wp-json/wp/v2/templates/qwrest//my-landing?force=maybe")))
                    .isEqualTo(BAD_FORCE);
        }
        // then edit_theme_options
        assertAnswer(post(0, "/templates", "{\"slug\":\"new-one\"}"), 401, String.format(CANNOT_MANAGE, 401), null);
        for (long refused : List.of(erin, dave, jane, bob)) {
            assertThat(compact(post(refused, "/templates", "{\"slug\":\"new-one\"}")))
                    .isEqualTo(String.format(CANNOT_MANAGE, 403));
        }
        // then the refusal, also where WordPress's handler answers 404, 400 or 410
        List<Response> refusals = List.of(
                post(alice, "/templates", "{\"slug\":\"new-one\",\"title\":\"New one\"}"),
                post(alice, "/template-parts", "{\"slug\":\"new-part\",\"area\":\"footer\"}"),
                post(alice, "/templates", "{\"slug\":\"x\",\"author\":999}"),
                post(alice, "/templates", "{\"slug\":\"a b\"}"),
                post(alice, "/templates/qwrest//single", "{\"title\":\"S3\"}"),
                Http.as(bearer(alice))
                        .urlEncodingEnabled(false)
                        .contentType("application/json")
                        .body("{\"content\":\"x\"}")
                        .put("/wp-json/wp/v2/templates/qwrest//page"),
                Http.as(bearer(alice))
                        .urlEncodingEnabled(false)
                        .contentType("application/json")
                        .body("{\"title\":\"x\"}")
                        .put("/wp-json/wp/v2/templates/qwrest//nosuch"),
                Http.as(bearer(alice))
                        .urlEncodingEnabled(false)
                        .contentType("application/json")
                        .body("{\"title\":\"S2\"}")
                        .patch("/wp-json/wp/v2/templates/qwrest//single"),
                Http.as(bearer(alice)).urlEncodingEnabled(false).delete("/wp-json/wp/v2/templates/qwrest//page"),
                Http.as(bearer(alice))
                        .urlEncodingEnabled(false)
                        .delete("/wp-json/wp/v2/templates/qwrest//my-landing?force=true"));
        for (Response refusal : refusals) {
            assertThat(refusal.statusCode()).isEqualTo(501);
            assertThat(compact(refusal)).isEqualTo(READ_ONLY);
        }
        assertThat(counts()).isEqualTo(before);
    }

    @Test
    void fiveThousandFilesWithinBound() {
        List<TemplateView> many = new ArrayList<>();
        for (int i = 0; i < 1_000; i++) {
            many.add(row(
                    TEMPLATE,
                    "qwrest",
                    "row-" + i,
                    "<!-- wp:paragraph --><p>" + i + "</p><!-- /wp:paragraph -->",
                    Optional.empty(),
                    "Row " + i,
                    "",
                    "publish",
                    PostId.of(1_000_000L + i),
                    false,
                    true,
                    Optional.empty(),
                    Optional.empty(),
                    "2026-01-10T09:00:00",
                    "2026-01-10T09:00:00"));
        }
        for (int i = 0; i < 5_000; i++) {
            many.add(file(
                    TEMPLATE,
                    "qwrest",
                    "file-" + i,
                    "<!-- wp:paragraph --><p>f" + i + "</p><!-- /wp:paragraph -->",
                    "file-" + i,
                    "",
                    true,
                    Optional.empty()));
        }
        FakeBlockTemplatesView.LISTS.put(FakeBlockTemplatesView.key(TEMPLATE, TemplateQuery.none()), many);
        Response list = assertTimeoutPreemptively(
                Duration.ofSeconds(LIST_BOUND_SECONDS), () -> get(alice, "/templates?_fields=id,wp_id"));
        assertThat(list.statusCode()).isEqualTo(200);
        JsonNode items = json(list.asString());
        assertThat(items.size()).isEqualTo(6_000);
        assertThat(items.get(5_999).toString()).isEqualTo("{\"id\":\"qwrest//file-4999\",\"wp_id\":0}");
        // the whole objects: each content parsed and written again, each item's links looked up again
        Response whole = assertTimeoutPreemptively(
                Duration.ofSeconds(WHOLE_LIST_BOUND_SECONDS),
                // the client waits as long as the bound, past the test application's 30 seconds
                () -> Http.asPatient(bearer(alice), Duration.ofSeconds(WHOLE_LIST_BOUND_SECONDS))
                        .urlEncodingEnabled(false)
                        .get("/wp-json/wp/v2/templates"));
        assertThat(whole.statusCode()).isEqualTo(200);
        JsonNode objects = json(whole.asString());
        assertThat(objects.size()).isEqualTo(6_000);
        assertThat(objects.get(5_999).at("/content/raw").asText())
                .isEqualTo("<!-- wp:paragraph --><p>f4999</p><!-- /wp:paragraph -->");
        assertThat(objects.get(5_999).at("/_links/self/0/href").asText()).endsWith("/templates/qwrest//file-4999");
    }

    @Test
    void readsWriteNothing() {
        List<String> routes = List.of(
                "/templates",
                "/templates?context=edit",
                "/templates/qwrest//single",
                "/templates/qwrest//single?context=edit",
                "/templates/lookup?slug=single-post-first-post",
                "/template-parts",
                "/template-parts/qwrest//header",
                "/template-parts/lookup?slug=header");
        FakeBlockTemplatesView.LOOKUPS.put("single-post-first-post is_custom=false prefix=-", singleView());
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
                "<!-- wp:template-part {\"slug\":\"header\",\"theme\":\"qwrest\"} /-->\n\n<!-- wp:paragraph -->\n"
                        + "<p>DB single v3</p>\n<!-- /wp:paragraph -->",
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

    static TemplateView landingView() {
        return row(
                TEMPLATE,
                "qwrest",
                "my-landing",
                "<!-- wp:paragraph -->\n<p>DB my-landing</p>\n<!-- /wp:paragraph -->",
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

    static TemplateView sampleView() {
        return row(
                TEMPLATE,
                "qwrest",
                "page-sample-page",
                "<!-- wp:paragraph -->\n<p>DB page-sample-page</p>\n<!-- /wp:paragraph -->",
                Optional.empty(),
                "Page: Sample Page",
                "Template for Sample Page",
                "publish",
                sample,
                false,
                false,
                Optional.of(UserId.of(alice)),
                Optional.empty(),
                "2026-01-13T09:00:00",
                "2026-01-13T09:00:00");
    }

    static TemplateView indexView() {
        return row(
                TEMPLATE,
                "aaa-theme",
                "index",
                "<!-- wp:paragraph -->\n<p>DB index</p>\n<!-- /wp:paragraph -->",
                Optional.empty(),
                "Index two themes",
                "",
                "publish",
                index,
                false,
                false,
                Optional.of(UserId.of(alice)),
                Optional.empty(),
                "2026-01-17T09:00:00",
                "2026-01-17T09:00:00");
    }

    static TemplateView pageWideView() {
        return file(
                TEMPLATE,
                "qwrest",
                "page-wide",
                "<!-- wp:paragraph -->\n<p>qwrest page-wide</p>\n<!-- /wp:paragraph -->\n",
                "Page Wide",
                "",
                true,
                Optional.empty());
    }

    static TemplateView postPlainView() {
        return file(
                TEMPLATE,
                "qwrest",
                "post-plain",
                "<!-- wp:paragraph -->\n<p>qwrest post-plain</p>\n<!-- /wp:paragraph -->\n",
                "Post Plain",
                "",
                true,
                Optional.empty());
    }

    static TemplateView notFoundPageView() {
        return file(
                TEMPLATE,
                "qwrest",
                "404",
                "<!-- wp:paragraph -->\n<p>qwrest 404</p>\n<!-- /wp:paragraph -->\n",
                "Page: 404",
                DEFAULT_404,
                false,
                Optional.empty());
    }

    static TemplateView headerView() {
        return row(
                PART,
                "qwrest",
                "header",
                "<!-- wp:paragraph -->\n<p>DB part header</p>\n<!-- /wp:paragraph -->",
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

    static TemplateView noAreaView() {
        return row(
                PART,
                "qwrest",
                "no-area",
                "<!-- wp:paragraph -->\n<p>DB part no-area</p>\n<!-- /wp:paragraph -->",
                Optional.empty(),
                "No area",
                "",
                "publish",
                noArea,
                false,
                true,
                Optional.of(UserId.of(alice)),
                Optional.empty(),
                "2026-01-22T09:00:00",
                "2026-01-22T09:00:00");
    }

    static TemplateView myPartView() {
        return row(
                PART,
                "qwrest",
                "my-part",
                "<!-- wp:paragraph -->\n<p>DB part my-part</p>\n<!-- /wp:paragraph -->",
                Optional.empty(),
                "My part",
                "",
                "publish",
                myPart,
                false,
                true,
                Optional.of(UserId.of(alice)),
                Optional.of("uncategorized"),
                "2026-01-21T09:00:00",
                "2026-01-21T09:00:00");
    }

    static TemplateView footerView() {
        return file(
                PART,
                "qwrest",
                "footer",
                "<!-- wp:paragraph -->\n<p>qwrest part footer</p>\n<!-- /wp:paragraph -->\n",
                "Footer",
                "",
                true,
                Optional.of("footer"));
    }

    static TemplateView extraView() {
        return file(
                PART,
                "qwrest",
                "extra",
                "<!-- wp:paragraph -->\n<p>qwrest part extra</p>\n<!-- /wp:paragraph -->\n",
                "extra",
                "",
                true,
                Optional.of("uncategorized"));
    }

    // ---- helpers

    static long member(String displayName, String role) {
        UserId user =
                TestData.profile(data, "n" + System.nanoTime(), displayName, "u" + System.nanoTime() + "@example.org");
        TestData.member(data, MAIN, user, "[\"" + role + "\"]");
        return user.value();
    }

    static long revision(PostId post, String createdAt) {
        String marker = "tpl-" + System.nanoTime();
        Jdbc.update(
                data,
                "insert into qw_revision (site_id, post_id, author_id, title, content, excerpt, meta, autosave,"
                        + " autosave_owner, created_at) values (?, ?, null, 'Single Posts', 'c', ?, " + TestDb.json()
                        + ", false, null, " + PostFixtures.instant() + ")",
                MAIN.value(),
                post.value(),
                marker,
                "{}",
                PostFixtures.instantText(createdAt));
        long id = Jdbc.count(data, "select id from qw_revision where excerpt = ?", marker);
        Jdbc.update(data, "update qw_revision set excerpt = '' where id = ?", id);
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

    static Response post(long user, String route, String body) {
        return Http.as(bearer(user))
                .urlEncodingEnabled(false)
                .contentType("application/json")
                .body(body)
                .post("/wp-json/wp/v2" + route);
    }

    static void assertAnswer(Response answer, int status, String body, String allow) {
        assertThat(answer.statusCode()).isEqualTo(status);
        assertThat(compact(answer)).isEqualTo(body);
        assertThat(answer.header("Allow")).isEqualTo(allow);
    }

    /** {@code template} with this site's URL and ids in place of the php run's. */
    static String expected(String template) {
        if (site == null) {
            site = json(Http.as(null).get("/wp-json/").asString()).get("url").textValue();
        }
        return template.replace("{site}", site)
                .replace("{single}", Long.toString(single.value()))
                .replace("{rev}", Long.toString(rev))
                .replace("{landing}", Long.toString(landing.value()))
                .replace("{sample}", Long.toString(sample.value()))
                .replace("{index}", Long.toString(index.value()))
                .replace("{header}", Long.toString(header.value()))
                .replace("{noarea}", Long.toString(noArea.value()))
                .replace("{mypart}", Long.toString(myPart.value()))
                .replace("{admin}", Long.toString(alice))
                .replace("{jane}", Long.toString(jane));
    }

    static String compact(Response answer) {
        return compact(answer.asString());
    }

    static String compact(String body) {
        return json(body).toString();
    }

    static JsonNode json(String text) {
        try {
            return MAPPER.readTree(text);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static List<String> fieldNames(JsonNode node) {
        List<String> names = new ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }

    static String sha256(String text) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
