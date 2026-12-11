package org.quarkword.it.importwxr;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.common.WithTestResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.keycloak.client.KeycloakTestClient;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import jakarta.inject.Inject;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteId;
import org.quarkword.core.SiteInfo;
import org.quarkword.multisite.NewSite;
import org.quarkword.multisite.SiteChanges;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.Options;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.SiteScopedNativeSql;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.security.ImportedUser;
import org.quarkword.security.NewUser;
import org.quarkword.security.ProfileClaims;
import org.quarkword.security.SystemIdentity;
import org.quarkword.security.UserImports;
import org.quarkword.security.UserProfile;
import org.quarkword.security.UserProfileProvisioner;
import org.quarkword.security.UserProfiles;
import org.quarkword.security.runtime.ProfileProvisioning;
import org.quarkword.taxonomy.TermRef;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;

/**
 * Every path that writes options, users, terms or posts stores what WordPress's save filters store, because the blocks
 * print those values raw. Each test writes the same hostile text through one path and compares the stored value with
 * the value WordPress 7.1.3 stores, recorded with PHP 8.4 on a full WordPress load: {@code sanitize_option} for
 * options, {@code wp_insert_user} for display names and biographies, {@code sanitize_term_field} for terms and the post
 * save filters with and without {@code unfiltered_html}. Runs on a network (multisite on), with real Keycloak tokens:
 * alice is a network administrator, so she may write unfiltered HTML; bob is an author of the test's site and may not.
 */
@QuarkusTest
@TestProfile(SaveFiltersDbTest.Network.class)
@WithTestResource(ImportProvisionerClient.class)
@SiteScopedNativeSql
class SaveFiltersDbTest {

    /** The text every path is handed. */
    static final String HOSTILE = "<script>x</script>A & \"B\"";

    /** {@code sanitize_option('blogname' | 'blogdescription', HOSTILE)}; the same again for its own result. */
    static final String ESCAPED = "&lt;script&gt;x&lt;/script&gt;A &amp; &quot;B&quot;";

    /** {@code sanitize_option('date_format', HOSTILE)}. */
    static final String FORMAT = "xA &amp; \"B\"";

    /**
     * WordPress's save filters of names: {@code sanitize_user_field('display_name', ...)} and
     * {@code sanitize_term_field('name', ...)} of HOSTILE, correctly slashed.
     */
    static final String NAME = "A &amp; \"B\"";

    /** {@code sanitize_term_field('description', HOSTILE)}, and the biography {@code pre_user_description} stores. */
    static final String DESCRIPTION = "xA &amp; \"B\"";

    /** {@code title_save_pre} of HOSTILE for a user without {@code unfiltered_html} (kses), and its excerpt. */
    static final String FILTERED_TITLE = "xA &amp; \"B\"";

    /** {@code sanitize_text_field(HOSTILE)}: the alternative text an upload stores. */
    static final String ALT = "A & \"B\"";

    /**
     * The display name {@code wp_insert_user} gives the first name {@code <script>x</script>Ann} and the last name
     * "Lee & Co".
     */
    static final String CLAIMS_DISPLAY = "Ann Lee &amp; Co";

    static final Duration WAIT = Duration.ofSeconds(60);

    /** A network: site creation and renames need it (a build-time setting, so this application is built again). */
    public static class Network implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("quarkword.multisite.enabled", "true", "quarkus.scheduler.enabled", "false");
        }
    }

    KeycloakTestClient keycloak = new KeycloakTestClient();

    @Inject
    Sites sites;

    @Inject
    SystemIdentity system;

    @Inject
    SiteScope scope;

    @Inject
    SiteContext context;

    @Inject
    Options options;

    @Inject
    UserProfileProvisioner provisioner;

    @Inject
    ProfileProvisioning provisioning;

    @Inject
    UserImports imports;

    @Inject
    UserProfiles profiles;

    @Inject
    Terms terms;

    @Inject
    Posts posts;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    RequestSpecification as(String user) {
        return given().header("Host", "localhost").auth().oauth2(keycloak.getAccessToken(user));
    }

    @Test
    void restSettingsBlogname() throws Exception {
        SiteInfo site = newSite("Plain");
        JsonPath written = ok(as("alice")
                .contentType(ContentType.JSON)
                .body(Map.of("title", HOSTILE, "description", HOSTILE, "date_format", HOSTILE))
                .post(path(site) + "wp-json/wp/v2/settings"));
        assertThat(written.getString("title")).isEqualTo(ESCAPED);
        assertThat(written.getString("description")).isEqualTo(ESCAPED);
        assertThat(written.getString("date_format")).isEqualTo(FORMAT);
        assertThat(option(site, "blogname")).isEqualTo(ESCAPED);
        assertThat(option(site, "blogdescription")).isEqualTo(ESCAPED);
        assertThat(option(site, "date_format")).isEqualTo(FORMAT);
        JsonPath read = ok(as("alice").get(path(site) + "wp-json/wp/v2/settings"));
        assertThat(read.getString("title")).isEqualTo(ESCAPED);
    }

    @Test
    void javaApiOptionWrite() throws Exception {
        SiteInfo site = newSite("Plain");
        assertThat(scope.call(site.id(), () -> options.set("blogdescription", TextNode.valueOf(HOSTILE))))
                .isTrue();
        assertThat(option(site, "blogdescription")).isEqualTo(ESCAPED);
        assertThat(scope.call(site.id(), () -> options.delete("time_format"))).isTrue();
        assertThat(scope.call(site.id(), () -> options.add("time_format", TextNode.valueOf(HOSTILE), true)))
                .isTrue();
        assertThat(option(site, "time_format")).isEqualTo(FORMAT);
        // a zone WordPress does not know leaves the stored one
        assertThat(scope.call(site.id(), () -> options.set("timezone_string", TextNode.valueOf("Mars/Base"))))
                .isFalse();
        assertThat(option(site, "timezone_string")).isEmpty();
        // the test application's own endpoint writes through the same API
        ok(as("alice")
                .contentType(ContentType.JSON)
                .body("\"" + HOSTILE.replace("\"", "\\\"") + "\"")
                .put(path(site) + "it/options/blogname"));
        assertThat(option(site, "blogname")).isEqualTo(ESCAPED);
    }

    @Test
    void siteCreatedWithAHostileTitle() throws Exception {
        SiteInfo site = newSite(HOSTILE);
        assertThat(site.name()).isEqualTo(ESCAPED);
        assertThat(option(site, "blogname")).isEqualTo(ESCAPED);
        // the test application's endpoint creates sites through the same API
        String path = "/sf-made-" + Exports.token() + "/";
        long id = ok(as("alice")
                        .contentType(ContentType.JSON)
                        .body(Map.of("path", path, "title", HOSTILE))
                        .post("/it/sites"))
                .getLong("id");
        SiteInfo made = sites.find(SiteId.of(id)).orElseThrow();
        assertThat(made.name()).isEqualTo(ESCAPED);
        assertThat(option(made, "blogname")).isEqualTo(ESCAPED);
    }

    @Test
    void siteRenamed() throws Exception {
        SiteInfo site = newSite("Plain");
        SiteInfo renamed =
                system.call(() -> sites.update(site.id(), SiteChanges.none().withName(HOSTILE)));
        assertThat(renamed.name()).isEqualTo(ESCAPED);
        assertThat(option(site, "blogname")).isEqualTo(ESCAPED);
        // the rename that follows the option write finds the name equal and changes nothing
        Thread.sleep(500);
        assertThat(sites.find(site.id()).orElseThrow().name()).isEqualTo(ESCAPED);
    }

    @Test
    void sanitisingTwiceChangesNothing() throws Exception {
        SiteInfo site = newSite("Plain");
        // REST, then the option write: one application of the filter
        ok(as("alice")
                .contentType(ContentType.JSON)
                .body(Map.of("title", HOSTILE))
                .post(path(site) + "wp-json/wp/v2/settings"));
        assertThat(option(site, "blogname")).isEqualTo(ESCAPED);
        // the rename that follows the blogname write takes the stored value as it is
        awaitName(site, ESCAPED);
        assertThat(option(site, "blogname")).isEqualTo(ESCAPED);
        // WordPress's filter leaves its own result as it is: writing it again changes nothing
        assertThat(scope.call(site.id(), () -> options.set("blogname", TextNode.valueOf(ESCAPED))))
                .isFalse();
        ok(as("alice")
                .contentType(ContentType.JSON)
                .body(Map.of("title", ESCAPED))
                .post(path(site) + "wp-json/wp/v2/settings"));
        assertThat(option(site, "blogname")).isEqualTo(ESCAPED);
        // renamed twice with the same title: stored once, then unchanged
        system.call(() -> sites.update(site.id(), SiteChanges.none().withName(HOSTILE)));
        SiteInfo again =
                system.call(() -> sites.update(site.id(), SiteChanges.none().withName(HOSTILE)));
        assertThat(again.name()).isEqualTo(ESCAPED);
        assertThat(option(site, "blogname")).isEqualTo(ESCAPED);
    }

    @Test
    void importWritesNoOptions() throws Exception {
        SiteInfo site = newSite("Plain");
        List<String> before = optionRows(site);
        String token = Exports.token();
        long post = Exports.freeId();
        JsonPath job = importInto(
                site,
                Exports.export(
                        Exports.author(7, "sf-" + token),
                        Exports.post(post, "sf-" + token, "Imported " + token, "<p>x</p>", "")));
        assertThat(job.getString("status")).as(job.prettify()).isEqualTo("done");
        assertThat(optionRows(site)).isEqualTo(before);
    }

    @Test
    void keycloakClaimsAreSanitisedOnFirstLoginAndBootstrapNaming() throws Exception {
        String token = Exports.token();
        ProfileClaims claims = new ProfileClaims(
                "sf-subject-" + token,
                Optional.of("ann-" + token),
                Optional.of("<script>x</script>Ann"),
                Optional.of("Lee & Co"),
                Optional.empty());
        UserProfile first = provisioner.provision(claims);
        assertThat(first.displayName()).isEqualTo(CLAIMS_DISPLAY);

        // a profile made at start for an initial super admin is named at its first login, through the same filters
        String bootstrapSubject = "sf-bootstrap-" + token;
        UserProfile bootstrap = provisioning.provisionBootstrap(new ProfileClaims(
                bootstrapSubject, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty()));
        assertThat(bootstrap.displayName()).isEqualTo(bootstrapSubject);
        UserProfile named = provisioner.provision(new ProfileClaims(
                bootstrapSubject,
                Optional.of("boot-" + token),
                Optional.of("<script>x</script>Ann"),
                Optional.of("Lee & Co"),
                Optional.empty()));
        assertThat(named.id()).isEqualTo(bootstrap.id());
        assertThat(named.displayName()).isEqualTo(CLAIMS_DISPLAY);

        // a display name without names comes from the username, through the display-name filter
        UserProfile plain = provisioner.provision(new ProfileClaims(
                "sf-plain-" + token, Optional.of(HOSTILE), Optional.empty(), Optional.empty(), Optional.empty()));
        assertThat(plain.displayName()).isEqualTo(NAME);
    }

    @Test
    void importedAuthor() throws Exception {
        SiteInfo site = newSite("Plain");
        String token = Exports.token();
        String login = "sf-author-" + token;
        long post = Exports.freeId();
        String author = "<wp:author><wp:author_id>7</wp:author_id><wp:author_login>" + Exports.cdata(login)
                + "</wp:author_login><wp:author_email>" + Exports.cdata(login + "@example.test")
                + "</wp:author_email><wp:author_display_name>" + Exports.cdata(HOSTILE)
                + "</wp:author_display_name><wp:author_first_name><![CDATA[]]></wp:author_first_name>"
                + "<wp:author_last_name><![CDATA[]]></wp:author_last_name></wp:author>\n";
        JsonPath job =
                importInto(site, Exports.export(author, Exports.post(post, login, "By " + token, "<p>x</p>", "")));
        assertThat(job.getString("status")).as(job.prettify()).isEqualTo("done");
        long user = ok(as("alice").queryParam("context", "edit").get(path(site) + "wp-json/wp/v2/posts/" + post))
                .getLong("author");
        JsonPath stored = ok(as("alice").queryParam("context", "edit").get(path(site) + "wp-json/wp/v2/users/" + user));
        assertThat(stored.getString("username")).isEqualTo(login);
        assertThat(stored.getString("name")).isEqualTo(NAME);
    }

    @Test
    void importedBiography() throws Exception {
        // an import that creates the profile stores the description through pre_user_description: kses with the
        // basic tags, and rel and target on links
        assertThat(importedBio(HOSTILE)).contains(DESCRIPTION);
        assertThat(importedBio("Bio <em>line</em> <a href=\"x\" rel=\"me\" target=\"_blank\" onclick=\"y\">me</a>"))
                .contains("Bio <em>line</em> <a href=\"x\" rel=\"me\" target=\"_blank\">me</a>");
        // an empty description, or 0, stores none; a login writes none
        assertThat(importedBio("0")).isEmpty();
        UserProfile login = provisioner.provision(new ProfileClaims(
                "sf-bio-" + Exports.token(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty()));
        assertThat(login.bio()).isEmpty();
    }

    private Optional<String> importedBio(String description) throws Exception {
        String login = "sf-bio-" + Exports.token();
        NewUser user = new NewUser(
                login,
                Optional.of(login + "@example.test"),
                "Bio",
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Set.of(),
                description);
        ImportedUser done = system.call(() -> imports.importUser(user));
        assertThat(done.profileCreated()).isTrue();
        // read back from the database, not from what the import returned
        return profiles.findBySubject(done.profile().subject()).orElseThrow().bio();
    }

    @Test
    void termCreateAndUpdate() throws Exception {
        SiteInfo site = newSite("Plain");
        JsonPath created = created(as("alice")
                .contentType(ContentType.JSON)
                .body(Map.of("name", HOSTILE, "description", HOSTILE))
                .post(path(site) + "wp-json/wp/v2/categories"));
        assertThat(created.getString("name")).isEqualTo(NAME);
        assertThat(created.getString("description")).isEqualTo(DESCRIPTION);
        long plain = created(as("alice")
                        .contentType(ContentType.JSON)
                        .body(Map.of("name", "Plain " + Exports.token()))
                        .post(path(site) + "wp-json/wp/v2/tags"))
                .getLong("id");
        JsonPath updated = ok(as("alice")
                .contentType(ContentType.JSON)
                .body(Map.of("name", HOSTILE, "description", HOSTILE))
                .post(path(site) + "wp-json/wp/v2/tags/" + plain));
        assertThat(updated.getString("name")).isEqualTo(NAME);
        assertThat(updated.getString("description")).isEqualTo(DESCRIPTION);
        // the Java API stores the same
        TermSnapshot java = scope.call(
                site.id(),
                () -> system.call(() -> terms.create(
                        "category",
                        org.quarkword.taxonomy.TermChanges.builder()
                                .name(HOSTILE + " 2")
                                .description(HOSTILE)
                                .build())));
        assertThat(java.name()).isEqualTo(NAME + " 2");
        assertThat(java.description()).isEqualTo(DESCRIPTION);
    }

    @Test
    void termByNameOnAssignment() throws Exception {
        SiteInfo site = newSite("Plain");
        List<TermSnapshot> assigned = scope.call(
                site.id(),
                () -> system.call(() -> {
                    PostSnapshot post = posts.create(PostChanges.builder()
                            .title("Tagged")
                            .status("draft")
                            .build());
                    terms.setPostTerms(post.id(), "post_tag", List.of(TermRef.name(HOSTILE)), false);
                    return terms.postTerms(post.id(), "post_tag");
                }));
        assertThat(assigned).extracting(TermSnapshot::name).containsExactly(NAME);
    }

    @Test
    void importedTerm() throws Exception {
        SiteInfo site = newSite("Plain");
        String token = Exports.token();
        long post = Exports.freeId();
        String category = "<wp:category><wp:term_id>3</wp:term_id><wp:category_nicename>"
                + Exports.cdata("sf-cat-" + token) + "</wp:category_nicename>"
                + "<wp:category_parent><![CDATA[]]></wp:category_parent><wp:cat_name>" + Exports.cdata(HOSTILE)
                + "</wp:cat_name><wp:category_description>" + Exports.cdata(HOSTILE)
                + "</wp:category_description></wp:category>\n";
        String tag = "<category domain=\"post_tag\" nicename=\"sf-tag-" + token + "\">" + Exports.cdata(HOSTILE)
                + "</category>";
        JsonPath job =
                importInto(site, Exports.export(category, Exports.post(post, "admin", HOSTILE, "<p>x</p>", tag)));
        assertThat(job.getString("status")).as(job.prettify()).isEqualTo("done");
        JsonPath categories =
                ok(as("alice").queryParam("slug", "sf-cat-" + token).get(path(site) + "wp-json/wp/v2/categories"));
        assertThat(categories.getString("[0].name")).isEqualTo(NAME);
        assertThat(categories.getString("[0].description")).isEqualTo(DESCRIPTION);
        JsonPath tags = ok(as("alice").queryParam("slug", "sf-tag-" + token).get(path(site) + "wp-json/wp/v2/tags"));
        assertThat(tags.getString("[0].name")).isEqualTo(NAME);
        // a network filters an import's saves, whoever imports
        JsonPath stored = ok(as("alice").queryParam("context", "edit").get(path(site) + "wp-json/wp/v2/posts/" + post));
        assertThat(stored.getString("title.raw")).isEqualTo(FILTERED_TITLE);
    }

    @Test
    void postTitleWithoutUnfilteredHtml() throws Exception {
        SiteInfo site = newSite("Plain");
        author(site, "bob");
        JsonPath post = created(as("bob")
                .contentType(ContentType.JSON)
                .body(Map.of("title", HOSTILE, "excerpt", HOSTILE, "status", "draft"))
                .post(path(site) + "wp-json/wp/v2/posts"));
        JsonPath stored = ok(
                as("bob").queryParam("context", "edit").get(path(site) + "wp-json/wp/v2/posts/" + post.getLong("id")));
        assertThat(stored.getString("title.raw")).isEqualTo(FILTERED_TITLE);
        assertThat(stored.getString("excerpt.raw")).isEqualTo(FILTERED_TITLE);

        // an upload's title goes through the same filters; its alternative text through sanitize_text_field
        JsonPath media = created(as("bob")
                .header("Content-Type", "image/png")
                .header("Content-Disposition", "attachment; filename=\"sf-" + Exports.token() + ".png\"")
                .queryParam("title", HOSTILE)
                .queryParam("alt_text", HOSTILE)
                .body(ExportServer.image())
                .post(path(site) + "wp-json/wp/v2/media"));
        JsonPath attachment = ok(
                as("bob").queryParam("context", "edit").get(path(site) + "wp-json/wp/v2/media/" + media.getLong("id")));
        assertThat(attachment.getString("title.raw")).isEqualTo(FILTERED_TITLE);
        assertThat(attachment.getString("alt_text")).isEqualTo(ALT);
    }

    @Test
    void postTitleWithUnfilteredHtml() throws Exception {
        SiteInfo site = newSite("Plain");
        JsonPath post = created(as("alice")
                .contentType(ContentType.JSON)
                .body(Map.of("title", HOSTILE, "status", "draft"))
                .post(path(site) + "wp-json/wp/v2/posts"));
        JsonPath stored = ok(as("alice")
                .queryParam("context", "edit")
                .get(path(site) + "wp-json/wp/v2/posts/" + post.getLong("id")));
        assertThat(stored.getString("title.raw")).isEqualTo(HOSTILE);
    }

    /** A new site at a path of its own on the main site's domain, created as the system. */
    private SiteInfo newSite(String title) throws Exception {
        String path = "/sf-" + Exports.token() + "/";
        return system.call(() -> sites.create(NewSite.of("localhost", path, title)));
    }

    private static String path(SiteInfo site) {
        return site.path();
    }

    /** The option's stored text on the site; empty text for a value that is not text. */
    private String option(SiteInfo site, String name) throws Exception {
        return scope.call(
                site.id(),
                () -> context.options()
                        .get(name)
                        .map(value -> value.isTextual() ? value.textValue() : value.toString())
                        .orElseThrow(() -> new AssertionError("no option " + name)));
    }

    /** The site's options as stored, name and value, in name order. */
    private List<String> optionRows(SiteInfo site) throws Exception {
        List<String> rows = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(
                        "select name, value from qw_option where site_id = ? order by name")) {
            statement.setLong(1, site.id().value());
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    rows.add(result.getString(1) + "=" + result.getString(2));
                }
            }
        }
        return rows;
    }

    /** Gives the user the author role on the site. */
    private void author(SiteInfo site, String user) {
        long id = ok(as(user).get("/it/me")).getLong("user");
        ok(as("alice")
                .contentType(ContentType.JSON)
                .body(Map.of("user", id, "role", "author"))
                .post(path(site) + "it/memberships"));
    }

    private void awaitName(SiteInfo site, String name) throws InterruptedException {
        long deadline = System.nanoTime() + WAIT.toNanos();
        while (System.nanoTime() < deadline
                && !sites.find(site.id()).orElseThrow().name().equals(name)) {
            Thread.sleep(100);
        }
        assertThat(sites.find(site.id()).orElseThrow().name()).isEqualTo(name);
    }

    /** Imports the export into the site as alice and waits for the job to end. */
    private JsonPath importInto(SiteInfo site, String export) throws InterruptedException {
        String imports = path(site) + "wp-json/quarkword/v1/imports";
        Response started = as("alice")
                .multiPart("file", "export.xml", export.getBytes(StandardCharsets.UTF_8), "application/xml")
                .post(imports);
        assertThat(started.statusCode()).as(started.asString()).isEqualTo(202);
        long id = started.jsonPath().getLong("id");
        long deadline = System.nanoTime() + Duration.ofSeconds(120).toNanos();
        JsonPath job = ok(as("alice").get(imports + "/" + id));
        while (System.nanoTime() < deadline && job.get("finished") == null) {
            Thread.sleep(250);
            job = ok(as("alice").get(imports + "/" + id));
        }
        assertThat((Object) job.get("finished")).as("import %d ended", id).isNotNull();
        return job;
    }

    static JsonPath ok(Response response) {
        assertThat(response.statusCode()).as(response.asString()).isEqualTo(200);
        return response.jsonPath();
    }

    static JsonPath created(Response response) {
        assertThat(response.statusCode()).as(response.asString()).isEqualTo(201);
        return response.jsonPath();
    }
}
