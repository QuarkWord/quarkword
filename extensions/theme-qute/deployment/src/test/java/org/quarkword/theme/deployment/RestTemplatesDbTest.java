package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import io.restassured.RestAssured;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.SiteId;
import org.quarkword.multisite.NewSite;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.security.SystemIdentity;

/**
 * The REST {@code template} field and the block editor's {@code availableTemplates} with the theme module, on both
 * databases: each answer is the one WordPress 7.1.3 gave for the same request with the same theme active, as an
 * administrator. A create or an update of a page or a post sends one template value; the answer is the template it
 * stored, or WordPress's refusal listing the active theme's page templates for the type. The themes are the hybrid
 * {@code qwhybrid} (Qute page templates and block custom templates), the classic {@code qwclassicb} and
 * {@code qwclassicjson}, which offers none; each test runs on sites of its own.
 */
class RestTemplatesDbTest {

    static final String JAR_THEMES = "src/test/resources/jar-themes/";
    static final String THEMES = "META-INF/quarkword/themes/";

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    RestTemplatesDbTest::themes,
                    RestTemplatesDbTest.class,
                    TestBearer.class,
                    TestBearer.Request.class,
                    Jdbc.class)
            .overrideConfigKey("quarkword.theme.default", "qwhybrid");

    private static final ObjectMapper MAPPER = new ObjectMapper();

    static void themes(JavaArchive jar) {
        for (String theme : List.of("qwhybrid", "qwclassicb", "qwclassicjson")) {
            Path root = Path.of(JAR_THEMES + theme);
            try (Stream<Path> files = Files.walk(root)) {
                files.filter(Files::isRegularFile)
                        .forEach(file -> jar.addAsResource(
                                file.toFile(),
                                THEMES + theme + "/" + root.relativize(file).toString()));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    @Inject
    Sites sites;

    @Inject
    SiteScope scope;

    @Inject
    OptionWrites options;

    @Inject
    SystemIdentity system;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Test
    void hybridThemeChecksTemplatesAgainstItsOffer() throws Exception {
        Map<String, String> expected = new LinkedHashMap<>();
        expected.put(
                "page create \"tpl-posts\"",
                "400 template is not one of page-templates/classic-tpl.php, tpl-unlisted, category-news, tpl-default.");
        expected.put(
                "page update \"tpl-posts\"",
                "400 template is not one of page-templates/classic-tpl.php, tpl-unlisted, category-news, tpl-default.");
        expected.put("page create \"tpl-default\"", "201 tpl-default / tpl-default");
        expected.put("page update \"tpl-default\"", "200 tpl-default / tpl-default");
        expected.put(
                "page create \"single\"",
                "400 template is not one of page-templates/classic-tpl.php, tpl-unlisted, category-news, tpl-default.");
        expected.put(
                "page update \"single\"",
                "400 template is not one of page-templates/classic-tpl.php, tpl-unlisted, category-news, tpl-default.");
        expected.put(
                "page create \"nope\"",
                "400 template is not one of page-templates/classic-tpl.php, tpl-unlisted, category-news, tpl-default.");
        expected.put(
                "page update \"nope\"",
                "400 template is not one of page-templates/classic-tpl.php, tpl-unlisted, category-news, tpl-default.");
        expected.put(
                "page create \"page-templates/classic-tpl.php\"",
                "201 page-templates/classic-tpl.php / page-templates/classic-tpl.php");
        expected.put(
                "page update \"page-templates/classic-tpl.php\"",
                "200 page-templates/classic-tpl.php / page-templates/classic-tpl.php");
        expected.put(
                "page create \"default\"",
                "400 template is not one of page-templates/classic-tpl.php, tpl-unlisted, category-news, tpl-default.");
        expected.put(
                "page update \"default\"",
                "400 template is not one of page-templates/classic-tpl.php, tpl-unlisted, category-news, tpl-default.");
        expected.put("page create \"\"", "201  / ");
        expected.put("page update \"\"", "200  / ");
        expected.put("page create \"0\"", "201  / ");
        expected.put("page update \"0\"", "200  / 0");
        expected.put("page create \"category-news\"", "201 category-news / category-news");
        expected.put("page update \"category-news\"", "200 category-news / category-news");
        expected.put("page create \"tpl-unlisted\"", "201 tpl-unlisted / tpl-unlisted");
        expected.put("page update \"tpl-unlisted\"", "200 tpl-unlisted / tpl-unlisted");
        expected.put("post create \"tpl-posts\"", "201 tpl-posts / tpl-posts");
        expected.put("post update \"tpl-posts\"", "200 tpl-posts / tpl-posts");
        expected.put(
                "post create \"tpl-default\"",
                "400 template is not one of page-templates/classic-tpl.php, tpl-posts, tpl-unlisted, category-news.");
        expected.put(
                "post update \"tpl-default\"",
                "400 template is not one of page-templates/classic-tpl.php, tpl-posts, tpl-unlisted, category-news.");
        expected.put(
                "post create \"single\"",
                "400 template is not one of page-templates/classic-tpl.php, tpl-posts, tpl-unlisted, category-news.");
        expected.put(
                "post update \"single\"",
                "400 template is not one of page-templates/classic-tpl.php, tpl-posts, tpl-unlisted, category-news.");
        expected.put(
                "post create \"nope\"",
                "400 template is not one of page-templates/classic-tpl.php, tpl-posts, tpl-unlisted, category-news.");
        expected.put(
                "post update \"nope\"",
                "400 template is not one of page-templates/classic-tpl.php, tpl-posts, tpl-unlisted, category-news.");
        expected.put(
                "post create \"page-templates/classic-tpl.php\"",
                "201 page-templates/classic-tpl.php / page-templates/classic-tpl.php");
        expected.put(
                "post update \"page-templates/classic-tpl.php\"",
                "200 page-templates/classic-tpl.php / page-templates/classic-tpl.php");
        expected.put(
                "post create \"default\"",
                "400 template is not one of page-templates/classic-tpl.php, tpl-posts, tpl-unlisted, category-news.");
        expected.put(
                "post update \"default\"",
                "400 template is not one of page-templates/classic-tpl.php, tpl-posts, tpl-unlisted, category-news.");
        expected.put("post create \"\"", "201  / ");
        expected.put("post update \"\"", "200  / ");
        expected.put("post create \"0\"", "201  / ");
        expected.put("post update \"0\"", "200  / 0");
        expected.put("post create \"category-news\"", "201 category-news / category-news");
        expected.put("post update \"category-news\"", "200 category-news / category-news");
        expected.put("post create \"tpl-unlisted\"", "201 tpl-unlisted / tpl-unlisted");
        expected.put("post update \"tpl-unlisted\"", "200 tpl-unlisted / tpl-unlisted");
        assertThat(answers(
                        site("qwhybrid"),
                        List.of(
                                "\"tpl-posts\"",
                                "\"tpl-default\"",
                                "\"single\"",
                                "\"nope\"",
                                "\"page-templates/classic-tpl.php\"",
                                "\"default\"",
                                "\"\"",
                                "\"0\"",
                                "\"category-news\"",
                                "\"tpl-unlisted\""),
                        List.of("page", "post"),
                        null))
                .containsExactlyEntriesOf(fileOrderFree(expected));
    }

    @Test
    void storedTemplateStaysValid() throws Exception {
        Map<String, String> expected = new LinkedHashMap<>();
        expected.put(
                "page create \"nope\"",
                "400 template is not one of page-templates/classic-tpl.php, tpl-unlisted, category-news, tpl-default.");
        expected.put("page update \"nope\" (stored nope)", "200 nope / nope");
        expected.put(
                "page create \"Nope\"",
                "400 template is not one of page-templates/classic-tpl.php, tpl-unlisted, category-news, tpl-default.");
        expected.put(
                "page update \"Nope\" (stored nope)",
                "400 template is not one of page-templates/classic-tpl.php, tpl-unlisted, category-news, tpl-default.");
        expected.put("page create \"tpl-default\"", "201 tpl-default / tpl-default");
        expected.put("page update \"tpl-default\" (stored nope)", "200 tpl-default / tpl-default");
        expected.put("page create \"\"", "201  / ");
        expected.put("page update \"\" (stored nope)", "200  / ");
        expected.put(
                "page create \"other\"",
                "400 template is not one of page-templates/classic-tpl.php, tpl-unlisted, category-news, tpl-default.");
        expected.put(
                "page update \"other\" (stored nope)",
                "400 template is not one of page-templates/classic-tpl.php, tpl-unlisted, category-news, tpl-default.");
        expected.put(
                "post create \"nope\"",
                "400 template is not one of page-templates/classic-tpl.php, tpl-posts, tpl-unlisted, category-news.");
        expected.put("post update \"nope\" (stored nope)", "200 nope / nope");
        expected.put(
                "post create \"Nope\"",
                "400 template is not one of page-templates/classic-tpl.php, tpl-posts, tpl-unlisted, category-news.");
        expected.put(
                "post update \"Nope\" (stored nope)",
                "400 template is not one of page-templates/classic-tpl.php, tpl-posts, tpl-unlisted, category-news.");
        expected.put(
                "post create \"tpl-default\"",
                "400 template is not one of page-templates/classic-tpl.php, tpl-posts, tpl-unlisted, category-news.");
        expected.put(
                "post update \"tpl-default\" (stored nope)",
                "400 template is not one of page-templates/classic-tpl.php, tpl-posts, tpl-unlisted, category-news.");
        expected.put("post create \"\"", "201  / ");
        expected.put("post update \"\" (stored nope)", "200  / ");
        expected.put(
                "post create \"other\"",
                "400 template is not one of page-templates/classic-tpl.php, tpl-posts, tpl-unlisted, category-news.");
        expected.put(
                "post update \"other\" (stored nope)",
                "400 template is not one of page-templates/classic-tpl.php, tpl-posts, tpl-unlisted, category-news.");
        assertThat(answers(
                        site("qwhybrid"),
                        List.of("\"nope\"", "\"Nope\"", "\"tpl-default\"", "\"\"", "\"other\""),
                        List.of("page", "post"),
                        "nope"))
                .containsExactlyEntriesOf(fileOrderFree(expected));
        Map<String, String> fromDefault = new LinkedHashMap<>();
        fromDefault.put(
                "page create \"default\"",
                "400 template is not one of page-templates/classic-tpl.php, tpl-unlisted, category-news, tpl-default.");
        fromDefault.put(
                "page update \"default\" (stored default)",
                "400 template is not one of page-templates/classic-tpl.php, tpl-unlisted, category-news, tpl-default.");
        fromDefault.put(
                "page create \"nope\"",
                "400 template is not one of page-templates/classic-tpl.php, tpl-unlisted, category-news, tpl-default.");
        fromDefault.put(
                "page update \"nope\" (stored default)",
                "400 template is not one of page-templates/classic-tpl.php, tpl-unlisted, category-news, tpl-default.");
        assertThat(answers(site("qwhybrid"), List.of("\"default\"", "\"nope\""), List.of("page"), "default"))
                .containsExactlyEntriesOf(fileOrderFree(fromDefault));
    }

    @Test
    void numericDatabaseTemplateSlug() throws Exception {
        SiteId site = site("qwhybrid");
        template(site, "123", "Numeric", "qwhybrid");
        Map<String, String> expected = new LinkedHashMap<>();
        expected.put("page create \"123\"", "201 123 / 123");
        expected.put("page update \"123\"", "200 123 / 123");
        expected.put("page create 123", "201 123 / 123");
        expected.put("page update 123", "200 123 / 123");
        expected.put(
                "page create 124",
                "400 template is not one of page-templates/classic-tpl.php, 123, tpl-unlisted, category-news, "
                        + "tpl-default.");
        expected.put(
                "page update 124",
                "400 template is not one of page-templates/classic-tpl.php, 123, tpl-unlisted, category-news, "
                        + "tpl-default.");
        expected.put("page create \"tpl-default\"", "201 tpl-default / tpl-default");
        expected.put("page update \"tpl-default\"", "200 tpl-default / tpl-default");
        assertThat(answers(site, List.of("\"123\"", "123", "124", "\"tpl-default\""), List.of("page"), null))
                .containsExactlyEntriesOf(fileOrderFree(expected));
        assertThat(availableTemplates(site, "page"))
                .isEqualTo(
                        fileOrderFree("{\"\":\"Default template\",\"page-templates/classic-tpl.php\":\"Classic Tpl\","
                                + "\"123\":\"Numeric\",\"tpl-unlisted\":\"tpl-unlisted\","
                                + "\"category-news\":\"category-news\","
                                + "\"tpl-default\":\"Default Types\"}"));
    }

    @Test
    void siteEditorSuggestionsAreRefused() throws Exception {
        SiteId site = site("qwhybrid");
        // each row's is_wp_suggestion values, in order; WordPress reads the first one and takes it as PHP's empty()
        Map<String, String> rows = new LinkedHashMap<>();
        rows.put("tpl-sugg", "[\"1\"]");
        rows.put("tpl-plain", null);
        rows.put("tpl-zero", "[\"0\"]");
        rows.put("tpl-empty", "[\"\"]");
        rows.put("tpl-false", "[\"false\"]");
        rows.put("tpl-zerof", "[\"0.0\"]");
        rows.put("tpl-space", "[\" \"]");
        rows.put("tpl-arr", "[[]]");
        rows.put("tpl-multi01", "[\"0\", \"1\"]");
        rows.put("tpl-multi10", "[\"1\", \"0\"]");
        rows.put("tpl-unlisted", "[\"1\"]");
        rows.put("single-post-hello-world", "[\"1\"]");
        rows.forEach((slug, values) -> template(
                site,
                slug,
                "Row " + slug,
                "qwhybrid",
                values == null ? "{}" : "{\"is_wp_suggestion\": " + values + "}"));
        String postRefusal =
                "400 template is not one of page-templates/classic-tpl.php, tpl-plain, tpl-zero, tpl-empty,"
                        + " tpl-arr, tpl-multi01, tpl-posts, category-news.";
        Map<String, String> expected = new LinkedHashMap<>();
        expected.put("post create \"tpl-sugg\"", postRefusal);
        expected.put("post create \"tpl-zero\"", "201 tpl-zero / tpl-zero");
        expected.put("post create \"tpl-empty\"", "201 tpl-empty / tpl-empty");
        expected.put("post create \"tpl-false\"", postRefusal);
        expected.put("post create \"tpl-arr\"", "201 tpl-arr / tpl-arr");
        expected.put("post create \"tpl-multi01\"", "201 tpl-multi01 / tpl-multi01");
        expected.put("post create \"tpl-multi10\"", postRefusal);
        expected.put("post create \"tpl-plain\"", "201 tpl-plain / tpl-plain");
        expected.put(
                "page create \"tpl-sugg\"",
                "400 template is not one of page-templates/classic-tpl.php, tpl-plain, tpl-zero, tpl-empty, tpl-arr,"
                        + " tpl-multi01, category-news, tpl-default.");
        expected.put("page create \"tpl-zero\"", "201 tpl-zero / tpl-zero");
        long admin = administrator(site);
        Map<String, String> answers = new LinkedHashMap<>();
        for (String value : List.of(
                "tpl-sugg",
                "tpl-zero",
                "tpl-empty",
                "tpl-false",
                "tpl-arr",
                "tpl-multi01",
                "tpl-multi10",
                "tpl-plain")) {
            answers.put("post create \"" + value + "\"", create(site, admin, "posts", value));
        }
        for (String value : List.of("tpl-sugg", "tpl-zero")) {
            answers.put("page create \"" + value + "\"", create(site, admin, "pages", value));
        }
        assertThat(fileOrderFree(answers)).containsExactlyEntriesOf(fileOrderFree(expected));
        // the editor offers what the page templates list offers
        assertThat(availableTemplates(site, "page"))
                .isEqualTo(fileOrderFree("{\"\":\"Default template\",\"page-templates/classic-tpl.php\":"
                        + "\"Classic Tpl\",\"tpl-plain\":\"Row tpl-plain\",\"tpl-zero\":\"Row tpl-zero\","
                        + "\"tpl-empty\":\"Row tpl-empty\",\"tpl-arr\":\"Row tpl-arr\","
                        + "\"tpl-multi01\":\"Row tpl-multi01\",\"category-news\":\"category-news\","
                        + "\"tpl-default\":\"Default Types\"}"));
        assertThat(availableTemplates(site, "post"))
                .isEqualTo(fileOrderFree("{\"\":\"Default template\",\"page-templates/classic-tpl.php\":"
                        + "\"Classic Tpl\",\"tpl-plain\":\"Row tpl-plain\",\"tpl-zero\":\"Row tpl-zero\","
                        + "\"tpl-empty\":\"Row tpl-empty\",\"tpl-arr\":\"Row tpl-arr\","
                        + "\"tpl-multi01\":\"Row tpl-multi01\",\"tpl-posts\":\"For Posts\","
                        + "\"category-news\":\"category-news\"}"));
    }

    @Test
    void classicThemesCheckTheirQuteTemplates() throws Exception {
        Map<String, String> classic = new LinkedHashMap<>();
        classic.put("page create \"page-templates/full.php\"", "201 page-templates/full.php / page-templates/full.php");
        classic.put("page update \"page-templates/full.php\"", "200 page-templates/full.php / page-templates/full.php");
        classic.put("page create \"nope\"", "400 template is not one of page-templates/full.php.");
        classic.put("page update \"nope\"", "400 template is not one of page-templates/full.php.");
        classic.put("page create \"default\"", "400 template is not one of page-templates/full.php.");
        classic.put("page update \"default\"", "400 template is not one of page-templates/full.php.");
        classic.put("page create \"\"", "201  / ");
        classic.put("page update \"\"", "200  / ");
        classic.put("post create \"page-templates/full.php\"", "201 page-templates/full.php / page-templates/full.php");
        classic.put("post update \"page-templates/full.php\"", "200 page-templates/full.php / page-templates/full.php");
        classic.put("post create \"nope\"", "400 template is not one of page-templates/full.php.");
        classic.put("post update \"nope\"", "400 template is not one of page-templates/full.php.");
        classic.put("post create \"default\"", "400 template is not one of page-templates/full.php.");
        classic.put("post update \"default\"", "400 template is not one of page-templates/full.php.");
        classic.put("post create \"\"", "201  / ");
        classic.put("post update \"\"", "200  / ");
        assertThat(answers(
                        site("qwclassicb"),
                        List.of("\"page-templates/full.php\"", "\"nope\"", "\"default\"", "\"\""),
                        List.of("page", "post"),
                        null))
                .containsExactlyEntriesOf(fileOrderFree(classic));
        Map<String, String> none = new LinkedHashMap<>();
        none.put("page create \"nope\"", "400 template is not one of .");
        none.put("page update \"nope\"", "400 template is not one of .");
        none.put("page create \"\"", "201  / ");
        none.put("page update \"\"", "200  / ");
        none.put("page create \"default\"", "400 template is not one of .");
        none.put("page update \"default\"", "400 template is not one of .");
        none.put("post create \"nope\"", "400 template is not one of .");
        none.put("post update \"nope\"", "400 template is not one of .");
        none.put("post create \"\"", "201  / ");
        none.put("post update \"\"", "200  / ");
        none.put("post create \"default\"", "400 template is not one of .");
        none.put("post update \"default\"", "400 template is not one of .");
        assertThat(answers(
                        site("qwclassicjson"),
                        List.of("\"nope\"", "\"\"", "\"default\""),
                        List.of("page", "post"),
                        null))
                .containsExactlyEntriesOf(fileOrderFree(none));
    }

    @Test
    @Timeout(10)
    void hostileValuesAreRefusedWithTheList() throws Exception {
        List<String> values = List.of(
                "\"../../index\"",
                "\"a\\u0000b\"",
                "\"" + "x".repeat(2048) + "\"",
                "\"page-templates/classic-tpl.php/../x\"",
                "\"PAGE-TEMPLATES/CLASSIC-TPL.PHP\"",
                "\" tpl-default\"",
                "\"tpl-default \"",
                "\"qute/page-templates/classic-tpl.html\"",
                "\"page-templates/classic-tpl.html\"");
        String refused =
                "400 template is not one of page-templates/classic-tpl.php, tpl-unlisted, category-news, tpl-default.";
        Map<String, String> expected = new LinkedHashMap<>();
        for (String value : values) {
            expected.put("page create " + value, refused);
            expected.put("page update " + value, refused);
        }
        assertThat(answers(site("qwhybrid"), values, List.of("page"), null))
                .containsExactlyEntriesOf(fileOrderFree(expected));
    }

    @Test
    void editorOffersTheThemesTemplates() throws Exception {
        SiteId hybrid = site("qwhybrid");
        assertThat(availableTemplates(hybrid, "page"))
                .isEqualTo(
                        fileOrderFree("{\"\":\"Default template\",\"page-templates/classic-tpl.php\":\"Classic Tpl\","
                                + "\"tpl-unlisted\":\"tpl-unlisted\",\"category-news\":\"category-news\","
                                + "\"tpl-default\":\"Default Types\"}"));
        assertThat(availableTemplates(hybrid, "post"))
                .isEqualTo(
                        fileOrderFree("{\"\":\"Default template\",\"page-templates/classic-tpl.php\":\"Classic Tpl\","
                                + "\"tpl-posts\":\"For Posts\",\"tpl-unlisted\":\"tpl-unlisted\","
                                + "\"category-news\":\"category-news\"}"));
        // a stored template the theme does not offer changes nothing
        assertThat(availableTemplates(hybrid, "page", "nope"))
                .isEqualTo(
                        fileOrderFree("{\"\":\"Default template\",\"page-templates/classic-tpl.php\":\"Classic Tpl\","
                                + "\"tpl-unlisted\":\"tpl-unlisted\",\"category-news\":\"category-news\","
                                + "\"tpl-default\":\"Default Types\"}"));
        SiteId classic = site("qwclassicb");
        for (String type : List.of("page", "post")) {
            assertThat(availableTemplates(classic, type))
                    .as(type)
                    .isEqualTo(fileOrderFree("{\"\":\"Default template\",\"page-templates/full.php\":\"Full Width\"}"));
        }
        SiteId none = site("qwclassicjson");
        for (String type : List.of("page", "post")) {
            assertThat(availableTemplates(none, type)).as(type).isEqualTo("[]");
        }
    }

    // ---- helpers

    /**
     * The theme's block template files. WordPress lists them in the order its directory listing gives, which is not
     * sorted and depends on the file system; QuarkWord lists them sorted. They always end a list, so comparisons sort
     * that end.
     */
    static final Set<String> FILES = Set.of("tpl-posts", "tpl-default", "tpl-unlisted", "category-news");

    /** {@code keys} with the files' keys that end it sorted. */
    static List<String> fileOrderFree(List<String> keys) {
        int first = keys.size();
        while (first > 0 && FILES.contains(keys.get(first - 1))) {
            first--;
        }
        List<String> sorted = new ArrayList<>(keys.subList(0, first));
        sorted.addAll(keys.subList(first, keys.size()).stream().sorted().toList());
        return sorted;
    }

    /** The answers with each refusal's list of keys made free of the files' order. */
    static Map<String, String> fileOrderFree(Map<String, String> answers) {
        String prefix = "400 template is not one of ";
        Map<String, String> free = new LinkedHashMap<>();
        answers.forEach((request, answer) -> {
            if (answer.startsWith(prefix) && answer.endsWith(".") && answer.length() > prefix.length()) {
                List<String> keys = List.of(
                        answer.substring(prefix.length(), answer.length() - 1).split(", "));
                answer = prefix + String.join(", ", fileOrderFree(keys)) + ".";
            }
            free.put(request, answer);
        });
        return free;
    }

    /** An {@code availableTemplates} value as JSON text, its object's entries made free of the files' order. */
    static String fileOrderFree(String available) {
        JsonNode list = json(available);
        if (!list.isObject()) {
            return list.toString();
        }
        List<String> keys = new ArrayList<>();
        list.fieldNames().forEachRemaining(keys::add);
        ObjectNode free = MAPPER.createObjectNode();
        fileOrderFree(keys).forEach(key -> free.set(key, list.get(key)));
        return free.toString();
    }

    /** A site whose active theme is {@code stylesheet} (its own template), with an administrator. */
    private SiteId site(String stylesheet) throws Exception {
        String domain = "rest-templates-" + UUID.randomUUID().toString().substring(0, 8) + ".test";
        SiteId site = system.call(
                () -> sites.create(NewSite.of(domain, "/", "Rest templates")).id());
        scope.run(site, () -> {
            options.set(site, "stylesheet", TextNode.valueOf(stylesheet), true);
            options.set(site, "template", TextNode.valueOf(stylesheet), true);
        });
        ThemeApp.settleSeeding(site);
        return site;
    }

    /**
     * For each type and each template value (a JSON literal): a create of a published post sending the value, then an
     * update of a published post of the type (with {@code stored} as its page template unless it is null) sending it;
     * each answer as its status and either the refusal's message or the answered and stored templates.
     */
    private Map<String, String> answers(SiteId site, List<String> values, List<String> types, String stored) {
        long admin = administrator(site);
        Map<String, String> answers = new LinkedHashMap<>();
        for (String type : types) {
            String base = type.equals("page") ? "pages" : "posts";
            for (String value : values) {
                Response created = as(site, admin)
                        .body("{\"title\":\"x\",\"status\":\"publish\",\"template\":" + value + "}")
                        .post("/wp-json/wp/v2/" + base);
                answers.put(type + " create " + value, answer(created));
                long post = post(site, type, admin, stored);
                Response updated =
                        as(site, admin).body("{\"template\":" + value + "}").put("/wp-json/wp/v2/" + base + "/" + post);
                answers.put(
                        type + " update " + value + (stored == null ? "" : " (stored " + stored + ")"),
                        answer(updated));
            }
        }
        return fileOrderFree(answers);
    }

    /** A create of a published post through {@code base} sending {@code template}, answered as {@link #answer}. */
    private String create(SiteId site, long admin, String base, String template) {
        Response created = as(site, admin)
                .body("{\"title\":\"x\",\"status\":\"publish\",\"template\":" + TextNode.valueOf(template) + "}")
                .post("/wp-json/wp/v2/" + base);
        return answer(created);
    }

    private String answer(Response response) {
        JsonNode body = json(response.asString());
        int status = response.statusCode();
        if (status >= 400) {
            assertThat(body.get("code").asText()).isEqualTo("rest_invalid_param");
            assertThat(body.get("message").asText()).isEqualTo("Invalid parameter(s): template");
            String message = body.at("/data/params/template").asText();
            assertThat(body.at("/data/details/template").toString())
                    .isEqualTo("{\"code\":\"rest_invalid_param\",\"message\":" + TextNode.valueOf(message)
                            + ",\"data\":null}");
            return status + " " + message;
        }
        return status + " " + body.get("template").asText() + " / "
                + storedTemplate(body.get("id").asLong());
    }

    /** The editor's {@code availableTemplates} for a new draft of {@code type}, as the site's administrator. */
    private String availableTemplates(SiteId site, String type) {
        return availableTemplates(site, type, null);
    }

    private String availableTemplates(SiteId site, String type, String stored) {
        long admin = administrator(site);
        long draft = post(site, type, admin, stored);
        Response answer = as(site, admin).get("/wp-json/quarkword/v1/editor/" + type + "/" + draft);
        assertThat(answer.statusCode()).isEqualTo(200);
        return fileOrderFree(json(answer.asString())
                .get("settings")
                .get("availableTemplates")
                .toString());
    }

    private RequestSpecification as(SiteId site, long user) {
        String host = (String) Jdbc.rows(dataSource, "select domain from qw_site where id = ?", site.value())
                .get(0)
                .get(0);
        return RestAssured.given()
                .header("Host", host)
                .header("Authorization", "Bearer test-" + user)
                .contentType("application/json")
                .redirects()
                .follow(false);
    }

    /** A new administrator of {@code site}. */
    private long administrator(SiteId site) {
        String subject = "admin-" + UUID.randomUUID();
        Jdbc.update(
                dataSource,
                "insert into qw_user_profile (subject, display_name, nicename) values (?, ?, ?)",
                subject,
                "admin",
                "n-" + UUID.randomUUID().toString().replace("-", "").substring(0, 30));
        long user = firstId("select id from qw_user_profile where subject = ?", subject);
        Jdbc.update(
                dataSource,
                "insert into qw_site_membership (site_id, user_id, roles, capabilities) values (?, ?, " + json() + ", "
                        + json() + ")",
                site.value(),
                user,
                "[\"administrator\"]",
                "{}");
        return user;
    }

    /** A published post of {@code type} by {@code author}, with {@code stored} as its page template unless null. */
    private long post(SiteId site, String type, long author, String stored) {
        String guid = "guid-" + UUID.randomUUID();
        Jdbc.update(
                dataSource,
                "insert into qw_post (site_id, type, status, slug, title, content, excerpt, author_id, published_at,"
                        + " created_at, modified_at, comment_status, ping_status, guid, meta) values (?, ?, 'publish',"
                        + " ?, 'T', 'c', '', ?, " + instant() + ", " + instant() + ", " + instant() + ", 'open',"
                        + " 'open', ?, " + json() + ")",
                site.value(),
                type,
                "t-" + UUID.randomUUID(),
                author,
                instantText("2026-01-01T00:00:00Z"),
                instantText("2026-01-01T00:00:00Z"),
                instantText("2026-01-01T00:00:00Z"),
                guid,
                stored == null ? "{}" : "{\"_wp_page_template\":[" + TextNode.valueOf(stored) + "]}");
        return firstId("select id from qw_post where guid = ?", guid);
    }

    /** A published {@code wp_template} row under the {@code wp_theme} term {@code theme}. */
    private void template(SiteId site, String slug, String title, String theme) {
        template(site, slug, title, theme, "{}");
    }

    /** A published {@code wp_template} row with the meta object {@code meta}, under the term {@code theme}. */
    private void template(SiteId site, String slug, String title, String theme, String meta) {
        String guid = "guid-" + UUID.randomUUID();
        Jdbc.update(
                dataSource,
                "insert into qw_post (site_id, type, status, slug, title, content, excerpt, published_at, created_at,"
                        + " modified_at, comment_status, ping_status, guid, meta) values (?, 'wp_template', 'publish',"
                        + " ?, ?, ?, '', " + instant() + ", " + instant() + ", " + instant() + ", 'closed', 'closed',"
                        + " ?, " + json() + ")",
                site.value(),
                slug,
                title,
                "<!-- wp:paragraph --><p>db " + slug + "</p><!-- /wp:paragraph -->",
                instantText("2026-01-01T00:00:00Z"),
                instantText("2026-01-01T00:00:00Z"),
                instantText("2026-01-01T00:00:00Z"),
                guid,
                meta);
        long post = firstId("select id from qw_post where guid = ?", guid);
        String termQuery = "select id from qw_term where site_id = ? and taxonomy = 'wp_theme' and slug = ?";
        if (Jdbc.rows(dataSource, termQuery, site.value(), theme).isEmpty()) {
            Jdbc.update(
                    dataSource,
                    "insert into qw_term (site_id, taxonomy, name, slug, parent_id, description) values (?,"
                            + " 'wp_theme', ?, ?, null, '')",
                    site.value(),
                    theme,
                    theme);
        }
        long term = firstId(termQuery, site.value(), theme);
        Jdbc.update(
                dataSource,
                "insert into qw_term_assignment (site_id, post_id, term_id) values (?, ?, ?)",
                site.value(),
                post,
                term);
    }

    /** The stored page template of {@code post}: the meta's first value, or "(no meta)" without one. */
    private String storedTemplate(long post) {
        Object meta = Jdbc.rows(dataSource, "select meta from qw_post where id = ?", post)
                .get(0)
                .get(0);
        JsonNode values = meta == null ? null : json(meta.toString()).get("_wp_page_template");
        return values == null ? "(no meta)" : values.get(0).asText();
    }

    private long firstId(String sql, Object... params) {
        return ((Number) Jdbc.rows(dataSource, sql, params).get(0).get(0)).longValue();
    }

    private static String json() {
        return TestDb.kind().equals("postgresql") ? "cast(? as json)" : "?";
    }

    private static String instant() {
        return TestDb.kind().equals("postgresql") ? "cast(? as timestamp with time zone)" : "cast(? as datetime(6))";
    }

    private static String instantText(String iso) {
        return TestDb.kind().equals("postgresql") ? iso : iso.replace("T", " ").replace("Z", "");
    }

    private static JsonNode json(String text) {
        try {
            return MAPPER.readTree(text);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
