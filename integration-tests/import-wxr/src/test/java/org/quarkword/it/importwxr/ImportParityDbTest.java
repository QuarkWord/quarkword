package org.quarkword.it.importwxr;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.keycloak.client.KeycloakTestClient;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.quarkword.persistence.SiteScopedNativeSql;
import org.quarkword.testing.wporacle.OracleJson;
import org.quarkword.testing.wporacle.ParityRun;
import org.quarkword.testing.wporacle.ParitySkipList;
import org.quarkword.testing.wprestparity.Exchange;
import org.quarkword.testing.wprestparity.Normalizer;
import org.quarkword.testing.wprestparity.RestCall;
import org.quarkword.testing.wprestparity.RestClient;
import org.quarkword.testing.wprestparity.WordPressRestSite;
import org.quarkword.testing.wpscenario.ScenarioDatabase;
import org.quarkword.testing.wpscenario.WordPressScenarioOracle;
import org.quarkword.testing.wpscenario.WordPressTree;

/**
 * Imports compared with WordPress 7.1.3 and its WordPress Importer 0.9.6, through REST. Each export of
 * {@code src/test/resources/wxr/} is imported with each set of {@link #OPTIONS} into a new subdirectory site on both
 * sides of a network: WordPress's (served by {@code php -S} on its own MySQL container, the pinned importer run as
 * {@code wp-admin/admin.php} runs it, every author created from the export) and this test application's (the network
 * turned on by the test profile, the import started through {@code POST /quarkword/v1/imports} as alice with every
 * author created). Attachments are fetched from the {@link FixtureServer} on both sides. Before the comparisons, each
 * export is imported once into a site of QuarkWord's network that is not compared, so the ids the exports name are
 * taken there whatever ran before and every compared import gives new ids, as a second site of a network gets them
 * (WordPress's new sites keep them). So QuarkWord's keeping of free ids is never compared through REST here: the import
 * extension's DbTests cover it. On the main export's sites, filler posts are created first until WordPress's site gives
 * one the id 10, which the export's attachment 10 names, so the id collision is compared. Both sites are then
 * read through WordPress's REST API in the edit context, as alice: the posts, pages, media, synced patterns and
 * navigation menus of the import (each item, and the listing of each route but the menus', which QuarkWord does not
 * serve yet: its menus are read through the test application and cut to the fields both sides answer), the
 * categories, tags and {@code genre} terms, and the users.
 *
 * <p>Items are paired by their id in the export (WordPress's {@code processed_posts}, QuarkWord's import map), an item
 * without one by its type and title; terms by taxonomy and slug; users by login. Ids then become those refs
 * ({@link Normalizer}, plus the ids inside content: {@code wp-image-N}, {@code data-id}, block attributes and
 * {@code [gallery]} ids), the old site's host becomes {@value #OLD_HOST}, and dates the imports set to the time of the
 * run become {@code {now}}. Raw content and excerpts are compared line by line. Links ({@code _links}) and rendered fields are left out: the REST parity run compares them,
 * and this application renders without the blocks-render module. An object one side lacks is compared by its presence
 * alone. Every differing JSON leaf is one difference; the deliberate ones are listed in
 * {@code wp-import-parity-known-differences.txt} by the labels of the import extension's README
 * ({@code <export>/<options> <aspect> <label> <reason>}). A listed difference that no longer differs fails the run, and
 * so do fewer comparisons than {@link #MIN_COMPARISONS}, an import that did not end, an object neither side answers, and
 * an importer file the run
 * loaded that the pin does not list. The import map is read with plain SQL, naming the site. Runs with
 * {@code -Pwp-parity} only, and then fails without a container runtime instead of skipping.
 */
@QuarkusTest
@TestProfile(ImportParityDbTest.Network.class)
@SiteScopedNativeSql
@EnabledIfSystemProperty(named = "wp.version", matches = ".+")
class ImportParityDbTest {

    /**
     * 98% of the comparisons of the run that compared raw texts line by line and added the id-10 fillers (8304, known
     * differences not counted), rounded down to a multiple of 50.
     */
    static final int MIN_COMPARISONS = 8100;

    static final Path KNOWN = Path.of("src", "test", "resources", "wp-import-parity-known-differences.txt");

    static final Path DUMPS = Path.of("target", "import-parity");

    static final String IMPORTS = "wp-json/quarkword/v1/imports";

    /** The exports, in the order they run. */
    static final List<String> EXPORTS = List.of("main", "f2", "blocks");

    /**
     * The option sets: attachments fetched and links rewritten, fetched only, neither; and the first again, with the
     * export imported a second time into the same site before the sites are compared.
     */
    record Options(String name, boolean fetch, boolean rewrite, boolean twice) {}

    static final List<Options> OPTIONS = List.of(
            new Options("fetch-rewrite", true, true, false),
            new Options("fetch", true, false, false),
            new Options("nofetch", false, false, false),
            new Options("again", true, true, true));

    /**
     * WordPress's route of navigation menus, which QuarkWord's REST API does not serve yet: QuarkWord's
     * menus are read through the test application's {@code /<site>/it/posts/<id>}, which answers the fields of
     * {@link #NAVIGATION_FIELDS}, and WordPress's answers are cut to the same fields; no listing is compared.
     */
    static final String NAVIGATION = "navigation";

    static final List<String> NAVIGATION_FIELDS =
            List.of("id", "date_gmt", "slug", "status", "type", "title/raw", "content/raw");

    /** The options of the uncompared first import of each export: no downloads. */
    static final Options WARM_UP = new Options("first", false, false, false);

    /** The post routes compared, by the post type of the export's items. */
    static final Map<String, String> ROUTES = Map.of(
            "post", "posts",
            "page", "pages",
            "attachment", "media",
            "wp_block", "blocks",
            "wp_navigation", NAVIGATION);

    /** The statuses a listing asks for, besides a route's default. */
    static final String STATUSES = "publish,future,draft,pending,private";

    /** The term routes compared, by taxonomy. */
    static final Map<String, String> TAXONOMIES =
            Map.of("category", "categories", "post_tag", "tags", "genre", "genre");

    /** The network's own users, whose fields an import never changes; they are compared by login only. */
    static final Set<String> NETWORK_USERS = Set.of("alice", "bob", "carol", "dave", "erin");

    /** Their roles on every site, as on WordPress's side. */
    static final Map<String, String> ROLES = Map.of(
            "alice", "administrator", "bob", "editor", "carol", "author", "dave", "contributor", "erin", "subscriber");

    static final java.time.Duration WAIT = java.time.Duration.ofMinutes(5);

    /** The network: a build-time setting, so this test's application is built with it. */
    public static class Network implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of(
                    "quarkword.multisite.enabled",
                    "true",
                    "quarkword.import.fetch.allowed-hosts",
                    FixtureServer.get().allowedHosts(),
                    "quarkus.scheduler.enabled",
                    "false");
        }
    }

    @TestHTTPResource("/")
    URL root;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @ConfigProperty(name = "quarkword.media.fs.directory")
    String storageDirectory;

    KeycloakTestClient keycloak = new KeycloakTestClient();

    final Normalizer normalizer = new Normalizer();

    /**
     * The old site's host as the exports name it, the file server's: replaced by {@value #OLD_HOST} before the
     * normaliser runs, which would otherwise take it for a local host and the old site's ids in its links for the new
     * site's.
     */
    final List<String> oldHosts = List.of(
            FixtureServer.get().host(), "127.0.0.1:" + FixtureServer.get().rawPort());

    static final String OLD_HOST = "old.invalid";

    @Test
    void importsMatchWordPress() throws Exception {
        assertThat(ScenarioDatabase.runtimeAvailable())
                .as("the import parity run (-Pwp-parity) needs a container runtime")
                .isTrue();
        Files.createDirectories(DUMPS);
        removeTree(insideTarget(Path.of(storageDirectory, "sites")));
        FixtureServer server = FixtureServer.get();
        audit = ParitySkipList.load(KNOWN);
        MASKED.clear();
        ParityRun run = new ParityRun(
                "import-parity", ParitySkipList.load(KNOWN), Path.of("target", "import-parity-failures.json"));
        Set<String> pinned;
        List<String> notPinned = new ArrayList<>();
        try (ScenarioDatabase database = ScenarioDatabase.start();
                WordPressRestSite site = start(database)) {
            pinned = site.installImporter();
            RestClient wordpress = new RestClient(site.root(), RestClient.applicationPasswords(site));
            RestClient quarkword = new RestClient(root.toURI(), this::token);
            Map<String, Long> users = quarkwordUsers(quarkword);
            // Each export is first imported once into a site of QuarkWord's network that is not compared, so the ids
            // the exports name are taken in the network whatever ran before, and every compared import gives new ids
            // (a second site of a network does not keep them), where WordPress's new sites keep them. Its authors all
            // go to alice, so it creates no user.
            for (String export : EXPORTS) {
                String text = server.here(resource("wxr/fixture-" + export + ".xml"));
                importIntoQuarkWord(quarkword, users, "/imp-" + export + "-first/", "", text, authors(text), WARM_UP);
            }
            for (String export : EXPORTS) {
                String text = server.here(resource("wxr/fixture-" + export + ".xml"));
                Path file = DUMPS.resolve("fixture-" + export + ".xml").toAbsolutePath();
                Files.writeString(file, text, StandardCharsets.UTF_8);
                List<String> authors = authors(text);
                Map<Long, String> types = itemTypes(text);
                for (Options options : OPTIONS) {
                    String caseId = export + "/" + options.name();
                    String path = "/imp-" + export + "-" + options.name() + "/";
                    Instant started = Instant.now();
                    JsonNode imported =
                            importIntoWordPress(site, wordpress, server, path, export, file, authors, options);
                    imported.path("included").forEach(loaded -> {
                        if (!pinned.contains(loaded.asText())) {
                            notPinned.add(loaded.asText());
                        }
                    });
                    long siteId = importIntoQuarkWord(quarkword, users, path, export, text, authors, options);
                    Map<String, Long> wpRefs = refs(wordpress, path, imported.path("processed_posts"));
                    Map<String, Long> qwRefs = refs(quarkword, path, quarkwordPosts(siteId));
                    pairUnmapped(wordpress, quarkword, path, wpRefs, qwRefs);
                    compare(run, caseId, path, wordpress, quarkword, wpRefs, qwRefs, types, started);
                    dumpRefs(caseId, imported, wpRefs, qwRefs);
                }
            }
        }
        assertThat(notPinned)
                .as("importer files the run loaded that the pin does not list")
                .isEmpty();
        System.out.println("import-parity: " + run.comparisons() + " comparisons, "
                + run.mismatches().size() + " differences");
        StringBuilder all = new StringBuilder();
        for (ParityRun.Mismatch m : run.mismatches()) {
            all.append(m.caseId())
                    .append('\t')
                    .append(m.aspect())
                    .append('\t')
                    .append(m.wordpress())
                    .append('\t')
                    .append(m.quarkword())
                    .append('\n');
        }
        Files.writeString(DUMPS.resolve("differences.tsv"), all);
        assertThat(MASKED)
                .as("comparisons that match WordPress but a known difference covers (narrow the entry)")
                .isEmpty();
        run.assertParity(MIN_COMPARISONS);
    }

    // ---- WordPress's side

    /** WordPress with the installing super admin as the current user while its template network is created. */
    private static WordPressRestSite start(ScenarioDatabase database) throws Exception {
        System.setProperty(WordPressScenarioOracle.INSTALLER_CURRENT_USER, "true");
        try {
            return WordPressRestSite.start(
                    WordPressTree.ensure(System.getProperty("wp.version")),
                    database,
                    System.getProperty("wp.php", "php"));
        } finally {
            System.clearProperty(WordPressScenarioOracle.INSTALLER_CURRENT_USER);
        }
    }

    /** How many filler posts WordPress's side of the current case needed (see {@link #setUpContent}). */
    private static int fillers;

    private static JsonNode importIntoWordPress(
            WordPressRestSite site,
            RestClient wordpress,
            FixtureServer server,
            String path,
            String export,
            Path file,
            List<String> authors,
            Options options)
            throws Exception {
        site.operation("create_site", object().put("path", path).put("title", "Import " + path));
        site.operation("clear_uploads", object().put("site", path));
        site.operation(
                "option",
                object().put("site", path).put("name", "qw_parity_genre").put("value", "1"));
        site.operation(
                "option",
                object().put("site", path)
                        .put("name", "qw_parity_import_hosts")
                        .put("value", server.host() + " 127.0.0.1:" + server.rawPort()));
        if (export.equals("f2")) {
            site.operation(
                    "option",
                    object().put("site", path).put("name", "timezone_string").put("value", "Europe/Paris"));
        }
        fillers = setUpContent(wordpress, path, export, -1);
        ObjectNode input = object().put("site", path)
                .put("as", "alice")
                .put("file", file.toString())
                .put("fetch", options.fetch())
                .put("rewrite", options.rewrite());
        ArrayNode list = input.putArray("authors");
        ObjectNode map = input.putObject("author_map");
        for (String author : authors) {
            list.add(author);
            map.put(author, "create");
        }
        JsonNode answer = site.operation("import_wxr", input);
        if (options.twice()) {
            // the second import's map is the second run's own: the first one's ids for what it found again
            JsonNode again = site.operation("import_wxr", input);
            ObjectNode merged = answer.deepCopy();
            ObjectNode posts = (ObjectNode) merged.get("processed_posts");
            again.path("processed_posts").fields().forEachRemaining(e -> posts.set(e.getKey(), e.getValue()));
            ((ArrayNode) merged.withArray("included")).addAll((ArrayNode) again.path("included"));
            merged.set("again", again.path("output"));
            return merged;
        }
        return answer;
    }

    // ---- QuarkWord's side

    private Optional<String> token(String as) {
        if (as.equals("anonymous")) {
            return Optional.empty();
        }
        return Optional.of("Bearer " + keycloak.getAccessToken(as));
    }

    /** The five users' ids; each user's profile is made by a first call. */
    private static Map<String, Long> quarkwordUsers(RestClient quarkword) throws Exception {
        Map<String, Long> ids = new LinkedHashMap<>();
        for (String user : List.of("alice", "bob", "carol", "dave", "erin")) {
            Exchange me = expect(quarkword.send(local(RestCall.get(user, "/it/me"))), 200, "me as " + user);
            ids.put(user, me.json().get("user").longValue());
        }
        return ids;
    }

    private long importIntoQuarkWord(
            RestClient quarkword,
            Map<String, Long> users,
            String path,
            String export,
            String text,
            List<String> authors,
            Options options)
            throws Exception {
        String body = object().put("path", path).put("title", "Import " + path).toString();
        Exchange created =
                expect(quarkword.send(local(RestCall.json("alice", "POST", "/it/sites", body))), 200, "site " + path);
        long siteId = created.json().get("id").longValue();
        // the harness rule WordPress's side follows: the site has /%postname%/ permalinks, where a network's new site
        // defaults to a dated structure
        expect(
                quarkword.send(local(
                        RestCall.json("alice", "PUT", path + "it/options/permalink_structure", "\"/%postname%/\""))),
                200,
                "permalinks of " + path);
        for (Map.Entry<String, Long> user : users.entrySet()) {
            String membership = object().put("user", user.getValue())
                    .put("role", ROLES.get(user.getKey()))
                    .toString();
            expect(
                    quarkword.send(local(RestCall.json("alice", "POST", path + "it/memberships", membership))),
                    200,
                    "role of " + user.getKey());
        }
        if (export.equals("f2")) {
            expect(
                    quarkword.send(local(
                            RestCall.json("alice", "PUT", path + "it/options/timezone_string", "\"Europe/Paris\""))),
                    200,
                    "time zone");
        }
        setUpContent(quarkword, path, export, fillers);
        ObjectNode mapping = object();
        for (String author : authors) {
            // a mapping names logins of 1 to 60 characters; a longer one is left out, and an author without an entry
            // is created as one mapped to "create" is (when no user has the login or the address)
            if (author.length() <= 60) {
                if (options == WARM_UP) {
                    mapping.put(author, users.get("alice"));
                } else {
                    mapping.put(author, "create");
                }
            }
        }
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("fetch_attachments", Boolean.toString(options.fetch()));
        fields.put("rewrite_urls", Boolean.toString(options.rewrite()));
        fields.put("author_mapping", mapping.toString());
        for (int run = options.twice() ? 2 : 1; run > 0; run--) {
            awaitImport(quarkword, path, export, text, fields, run);
        }
        return siteId;
    }

    /** Starts an import of {@code text} into the site and waits until it is done. */
    private static void awaitImport(
            RestClient quarkword, String path, String export, String text, Map<String, String> fields, int run)
            throws Exception {
        Exchange started = quarkword.send(local(RestCall.multipart(
                "alice",
                path + IMPORTS,
                "fixture-" + export + ".xml",
                "application/xml",
                text.getBytes(StandardCharsets.UTF_8),
                fields)));
        expect(started, 202, "import " + path);
        long id = started.json().get("id").longValue();
        long deadline = System.nanoTime() + WAIT.toNanos();
        JsonNode job = started.json();
        while (job.path("finished").isNull() || job.path("finished").isMissingNode()) {
            assertThat(System.nanoTime())
                    .as("import %s ended within %s", path, WAIT)
                    .isLessThan(deadline);
            Thread.sleep(250);
            job = expect(quarkword.send(local(RestCall.get("alice", path + IMPORTS + "/" + id))), 200, "job")
                    .json();
        }
        Files.writeString(
                DUMPS.resolve("job-" + path.replace("/", "") + "-" + run + ".json"),
                OracleJson.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(job));
        assertThat(job.path("status").asText()).as("import %s: %s", path, job).isEqualTo("done");
    }

    /** The import map's posts of the site: old id to new id. */
    private JsonNode quarkwordPosts(long siteId) throws Exception {
        ObjectNode posts = object();
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(
                        "select old_key, new_id from qw_import_map where site_id = ? and kind = 'post'")) {
            statement.setLong(1, siteId);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    posts.put(rows.getString(1), rows.getLong(2));
                }
            }
        }
        return posts;
    }

    // ---- both sides

    /**
     * What each side's site holds before the import, as WordPress's recorded imports had it: for the main export a
     * published post titled Dup of 2015-05-05 10:00 and the tag t1 named T1 original; for the second export a post
     * that holds the slug {@code same}.
     */
    private static int setUpContent(RestClient client, String path, String export, int fillers) throws Exception {
        List<RestCall> calls = new ArrayList<>();
        int made = 0;
        if (export.equals("main")) {
            // the recorded imports' site had a post holding the id 10, which the export's attachment 10 names: filler
            // posts are created until WordPress's new site gives one the id 10 (QuarkWord's side creates as many,
            // with the same titles, so they pair; its ids are the network's)
            while (fillers < 0 || made < fillers) {
                made++;
                Exchange filler = expect(
                        client.send(local(RestCall.json(
                                "alice",
                                "POST",
                                path + "wp-json/wp/v2/posts",
                                object().put("title", "Filler " + made)
                                        .put("status", "publish")
                                        .put("content", "pre-existing filler " + made)
                                        .toString()))),
                        201,
                        "filler " + made);
                long id = filler.json().path("id").asLong();
                if (fillers < 0 && id >= 10) {
                    if (id != 10) {
                        throw new IllegalStateException("WordPress's new site gave the filler the id " + id
                                + ", past 10: the export's attachment 10 no longer collides");
                    }
                    break;
                }
            }
            calls.add(RestCall.json(
                    "alice",
                    "POST",
                    path + "wp-json/wp/v2/posts",
                    object().put("title", "Dup")
                            .put("date", "2015-05-05T10:00:00")
                            .put("status", "publish")
                            .put("content", "pre-existing dup")
                            .toString()));
            calls.add(RestCall.json(
                    "alice",
                    "POST",
                    path + "wp-json/wp/v2/tags",
                    object().put("name", "T1 original").put("slug", "t1").toString()));
        } else if (export.equals("f2")) {
            calls.add(RestCall.json(
                    "alice",
                    "POST",
                    path + "wp-json/wp/v2/posts",
                    object().put("title", "Occupies same")
                            .put("slug", "same")
                            .put("status", "publish")
                            .put("content", "x")
                            .toString()));
        }
        for (RestCall call : calls) {
            expect(client.send(local(call)), 201, call.target());
        }
        return made;
    }

    /**
     * The refs of a side: {@code p:<export id>} for each item the import mapped (WordPress's processed posts, or
     * QuarkWord's map), {@code t:<taxonomy>/<slug>} for every term of the compared taxonomies and {@code u:<login>}
     * for every user of the site.
     */
    private static Map<String, Long> refs(RestClient client, String path, JsonNode posts) throws Exception {
        Map<String, Long> refs = new TreeMap<>();
        posts.fields().forEachRemaining(entry -> {
            // an item without an id has a key of its own in the import map, and 0 in WordPress's processed posts
            if (isPositiveNumber(entry.getKey())) {
                refs.put("p:" + Long.parseLong(entry.getKey()), entry.getValue().asLong());
            }
        });
        for (Map.Entry<String, String> taxonomy : TAXONOMIES.entrySet()) {
            for (JsonNode term : list(client, path, taxonomy.getValue(), "")) {
                refs.put(
                        "t:" + taxonomy.getKey() + "/" + term.path("slug").asText(),
                        term.path("id").asLong());
            }
        }
        for (JsonNode user : list(client, path, "users", "")) {
            refs.put("u:" + user.path("username").asText(), user.path("id").asLong());
        }
        return refs;
    }

    /**
     * Items of the compared routes that neither map names (an item the export gave no id): paired by type, title and
     * date as {@code p:new-<type>-<n>} in the order of their titles and dates.
     */
    private static void pairUnmapped(
            RestClient wordpress, RestClient quarkword, String path, Map<String, Long> wpRefs, Map<String, Long> qwRefs)
            throws Exception {
        for (Map.Entry<String, String> route : ROUTES.entrySet()) {
            if (route.getValue().equals(NAVIGATION)) {
                continue;
            }
            Map<String, Long> wp = unmapped(wordpress, path, route.getValue(), wpRefs);
            Map<String, Long> qw = unmapped(quarkword, path, route.getValue(), qwRefs);
            int n = 0;
            for (String key : new TreeSet<>(wp.keySet())) {
                if (qw.containsKey(key)) {
                    n++;
                    wpRefs.put("p:new-" + route.getKey() + "-" + n, wp.get(key));
                    qwRefs.put("p:new-" + route.getKey() + "-" + n, qw.get(key));
                }
            }
        }
    }

    private static Map<String, Long> unmapped(RestClient client, String path, String route, Map<String, Long> refs)
            throws Exception {
        Set<Long> known = new LinkedHashSet<>();
        refs.forEach((ref, id) -> {
            if (ref.startsWith("p:")) {
                known.add(id);
            }
        });
        Map<String, Long> out = new TreeMap<>();
        for (JsonNode item : list(client, path, route, statusParameter(route))) {
            long id = item.path("id").asLong();
            if (!known.contains(id)) {
                // the date is left out of the key: an import may store another local date than WordPress's
                String key = item.path("type").asText() + "|"
                        + item.path("title").path("raw").asText();
                for (int n = 2; out.containsKey(key); n++) {
                    key = item.path("type").asText() + "|"
                            + item.path("title").path("raw").asText() + "|" + n;
                }
                out.put(key, id);
            }
        }
        return out;
    }

    /** Every item of a listing, in the edit context, 100 per page. */
    private static List<JsonNode> list(RestClient client, String path, String route, String parameters)
            throws Exception {
        List<JsonNode> items = new ArrayList<>();
        for (int page = 1; page < 50; page++) {
            Exchange answer = client.send(local(RestCall.get(
                    "alice",
                    path + "wp-json/wp/v2/" + route + "?context=edit&per_page=100&page=" + page + parameters)));
            if (answer.status() == 400 && page > 1) {
                break;
            }
            expect(answer, 200, route + " page " + page);
            answer.json().forEach(items::add);
            if (answer.json().size() < 100) {
                break;
            }
        }
        return items;
    }

    private static String statusParameter(String route) {
        return switch (route) {
            case "media" -> "&status=inherit,private,trash";
            case "blocks", "posts", "pages" -> "&status=" + STATUSES;
            default -> "";
        };
    }

    // ---- the comparison

    private void compare(
            ParityRun run,
            String caseId,
            String path,
            RestClient wordpress,
            RestClient quarkword,
            Map<String, Long> wpRefs,
            Map<String, Long> qwRefs,
            Map<Long, String> types,
            Instant started)
            throws Exception {
        ObjectNode dump = object();
        // the listings: which items and terms each route holds, by ref, in the route's order
        for (String route : ROUTES.values()) {
            if (route.equals(NAVIGATION)) {
                continue;
            }
            listing(
                    run,
                    caseId,
                    path,
                    route,
                    statusParameter(route),
                    wordpress,
                    quarkword,
                    ids(wpRefs, "p:"),
                    ids(qwRefs, "p:"),
                    dump);
        }
        for (String route : TAXONOMIES.values()) {
            listing(run, caseId, path, route, "", wordpress, quarkword, ids(wpRefs, "t:"), ids(qwRefs, "t:"), dump);
        }
        listing(run, caseId, path, "users", "", wordpress, quarkword, ids(wpRefs, "u:"), ids(qwRefs, "u:"), dump);
        // each item, term and user the export brought, field by field
        Set<String> refs = new TreeSet<>(wpRefs.keySet());
        refs.addAll(qwRefs.keySet());
        for (String ref : refs) {
            String route = routeOf(ref, types);
            if (route == null) {
                continue;
            }
            JsonNode wp = read(wordpress, false, path, route, wpRefs.get(ref), wpRefs, started, Kind.of(ref));
            JsonNode qw = read(quarkword, true, path, route, qwRefs.get(ref), qwRefs, started, Kind.of(ref));
            dump.set(ref, object().<ObjectNode>set("wordpress", wp).set("quarkword", qw));
            if (wp.isTextual() && qw.isTextual()) {
                throw new IllegalStateException(caseId + ": neither side answers " + route + "/" + ref + " (WordPress "
                        + wp.asText() + ", QuarkWord " + qw.asText() + ")");
            }
            if (wp.isTextual() || qw.isTextual()) {
                // one side has no such object: its presence is compared, not each field of the other side
                compare(run, caseId, route + "/" + ref, presence(wp), presence(qw));
            } else {
                compareTrees(run, caseId, route + "/" + ref, wp, qw);
            }
        }
        OracleJson.MAPPER
                .writerWithDefaultPrettyPrinter()
                .writeValue(DUMPS.resolve(caseId.replace('/', '-') + ".json").toFile(), dump);
    }

    /** The kind of an object by its ref. */
    enum Kind {
        POST(Normalizer.Kind.POST),
        TERM(Normalizer.Kind.TERM),
        USER(Normalizer.Kind.USER);

        final Normalizer.Kind normalizer;

        Kind(Normalizer.Kind normalizer) {
            this.normalizer = normalizer;
        }

        static Kind of(String ref) {
            return ref.startsWith("t:") ? TERM : ref.startsWith("u:") ? USER : POST;
        }
    }

    /**
     * The route that reads a ref: a post's by the type of its item in the export (or named in the ref of an item
     * without an id), a term's by its taxonomy, a user's {@code users}; null for what is not compared field by field (a
     * network user, an item of a type the REST API does not show).
     */
    static String routeOf(String ref, Map<Long, String> types) {
        if (ref.startsWith("t:")) {
            return TAXONOMIES.get(ref.substring(2, ref.indexOf('/')));
        }
        if (ref.startsWith("u:")) {
            return NETWORK_USERS.contains(ref.substring(2)) ? null : "users";
        }
        if (ref.startsWith("p:new-")) {
            String type = ref.substring("p:new-".length(), ref.lastIndexOf('-'));
            return ROUTES.get(type);
        }
        String type = types.get(Long.parseLong(ref.substring(2)));
        return type == null ? null : ROUTES.get(type);
    }

    /** One object read in the edit context and normalised; an absent ref is the status it answers. */
    private JsonNode read(
            RestClient client,
            boolean quarkword,
            String path,
            String route,
            Long id,
            Map<String, Long> refs,
            Instant started,
            Kind kind)
            throws Exception {
        if (id == null) {
            return TextNode.valueOf("<absent>");
        }
        String target = route.equals(NAVIGATION) && quarkword
                ? path + "it/posts/" + id
                : path + "wp-json/wp/v2/" + route + "/" + id + "?context=edit";
        Exchange answer = client.send(local(RestCall.get("alice", target)));
        if (answer.status() != 200) {
            return TextNode.valueOf("<status " + answer.status() + ">");
        }
        JsonNode body = answer.json();
        if (route.equals(NAVIGATION)) {
            ObjectNode cut = object();
            for (String field : NAVIGATION_FIELDS) {
                JsonNode value = body.at("/" + field);
                if (!value.isMissingNode()) {
                    cut.set(field.replace('/', '_'), value);
                }
            }
            if (cut.has("title_raw")) {
                cut.putObject("title").set("raw", cut.remove("title_raw"));
            }
            if (cut.has("content_raw")) {
                cut.putObject("content").set("raw", cut.remove("content_raw"));
            }
            body = cut;
        }
        return normalise(body, refs, path, started, kind.normalizer);
    }

    private void listing(
            ParityRun run,
            String caseId,
            String path,
            String route,
            String parameters,
            RestClient wordpress,
            RestClient quarkword,
            Map<Long, String> wpIds,
            Map<Long, String> qwIds,
            ObjectNode dump)
            throws Exception {
        List<String> wp = new ArrayList<>();
        for (JsonNode item : list(wordpress, path, route, parameters)) {
            wp.add(wpIds.getOrDefault(
                    item.path("id").asLong(), "#?" + item.path("id").asLong()));
        }
        List<String> qw = new ArrayList<>();
        for (JsonNode item : list(quarkword, path, route, parameters)) {
            qw.add(qwIds.getOrDefault(
                    item.path("id").asLong(), "#?" + item.path("id").asLong()));
        }
        // which objects a route lists, not their order: the order of posts with the same date is the REST API's
        wp.sort(Comparator.naturalOrder());
        qw.sort(Comparator.naturalOrder());
        dump.set("list " + route, object().<ObjectNode>putPOJO("wordpress", wp).putPOJO("quarkword", qw));
        compare(run, caseId, route + "/list", String.join(" ", wp), String.join(" ", qw));
    }

    /**
     * The known differences again, to find the comparisons an entry covers that match WordPress: every entry must name
     * only comparisons that differ (ParitySkipList itself fails an entry only when none of its comparisons differs).
     */
    static ParitySkipList audit = ParitySkipList.empty();

    /** Comparisons a known difference covers although both sides agree. */
    static final List<String> MASKED = new ArrayList<>();

    /** {@link ParityRun#compare}, recording a known difference that covers an equal comparison. */
    static void compare(ParityRun run, String caseId, String aspect, String wp, String qw) {
        if (audit.find(caseId, aspect).isPresent() && wp.equals(qw)) {
            MASKED.add(caseId + " " + aspect);
        }
        run.compare(caseId, aspect, wp, qw);
    }

    static String presence(JsonNode object) {
        return object.isTextual() ? object.asText() : "<present>";
    }

    /**
     * Compares every leaf of the two trees; a leaf one side lacks is {@code <absent>} there. Rendered fields
     * ({@code …/rendered}) are left out: they are the REST and rendering modules' output, which their own parity runs
     * compare, and this application renders without the blocks-render module.
     */
    static void compareTrees(ParityRun run, String caseId, String aspect, JsonNode wp, JsonNode qw) {
        Map<String, String> left = new TreeMap<>();
        Map<String, String> right = new TreeMap<>();
        flatten("", wp, left);
        flatten("", qw, right);
        Set<String> paths = new TreeSet<>(left.keySet());
        paths.addAll(right.keySet());
        for (String leaf : paths) {
            if (leaf.endsWith("/rendered")) {
                continue;
            }
            compare(
                    run,
                    caseId,
                    aspect + leaf,
                    left.getOrDefault(leaf, "<absent>"),
                    right.getOrDefault(leaf, "<absent>"));
        }
    }

    static void flatten(String prefix, JsonNode node, Map<String, String> out) {
        if (node.isObject() && !node.isEmpty()) {
            node.fields().forEachRemaining(field -> flatten(prefix + "/" + field.getKey(), field.getValue(), out));
        } else if (node.isArray() && !node.isEmpty()) {
            for (int i = 0; i < node.size(); i++) {
                flatten(prefix + "/" + i, node.get(i), out);
            }
        } else if (node.isTextual() && LINE_FIELDS.stream().anyMatch(prefix::endsWith)) {
            // a raw content or excerpt is compared line by line, so a known difference names only its lines
            String[] lines = node.asText().split("\n", -1);
            for (int i = 0; i < lines.length; i++) {
                out.put(prefix + "/" + (i + 1), TextNode.valueOf(lines[i]).toString());
            }
        } else {
            out.put(prefix.isEmpty() ? "/" : prefix, node.toString());
        }
    }

    /** The raw texts compared line by line ({@code …/content/raw/<n>}, counted from 1). */
    static final List<String> LINE_FIELDS = List.of("/content/raw", "/excerpt/raw");

    // ---- normalisation

    /** Block attributes that hold a post id, and those that hold a list of post ids. */
    static final Pattern ID_ATTRIBUTE = Pattern.compile("\"(id|ref|mediaId)\":(\\d+)");

    static final Pattern ID_LIST_ATTRIBUTE = Pattern.compile("\"(ids|include|exclude)\":\\[([\\d,]*)\\]");

    /** {@code wp-image-N} classes and {@code data-id} attributes. */
    static final Pattern ID_CLASS = Pattern.compile("(wp-image-|data-id=\\\\?\")(\\d+)");

    /** {@code [gallery]} id lists. */
    static final Pattern SHORTCODE_IDS =
            Pattern.compile("\\b(ids|include|exclude|id)=(\"|&quot;|&#8221;|&#8243;)?([\\d,]+)");

    /** Dates of the run itself (the import's own writes) and their GMT twins. */
    static final List<String> DATE_KEYS = List.of("date", "modified");

    JsonNode normalise(JsonNode body, Map<String, Long> refs, String path, Instant started, Normalizer.Kind kind) {
        ObjectNode copy = (ObjectNode) body.deepCopy();
        copy.remove("_links");
        Map<Long, String> posts = ids(refs, "p:");
        Map<Long, String> terms = ids(refs, "t:");
        Function<Long, String> post = id -> posts.getOrDefault(id, "#?" + id);
        for (String field : List.of("content", "excerpt", "title", "description", "caption")) {
            JsonNode value = copy.path(field);
            if (value.isObject()) {
                ObjectNode text = (ObjectNode) value;
                for (String part : List.of("raw", "rendered")) {
                    if (text.path(part).isTextual()) {
                        text.put(part, contentIds(text.get(part).asText(), post));
                    }
                }
            }
        }
        if (copy.path("genre").isArray()) {
            ArrayNode list = (ArrayNode) copy.get("genre");
            for (int i = 0; i < list.size(); i++) {
                long id = list.get(i).asLong();
                list.set(i, TextNode.valueOf(terms.getOrDefault(id, "#?" + id)));
            }
        }
        for (String key : DATE_KEYS) {
            JsonNode gmt = copy.path(key + "_gmt");
            if (gmt.isTextual() && recent(gmt.asText(), started)) {
                copy.put(key + "_gmt", "{now}");
                copy.put(key, "{now}");
            }
        }
        String text = copy.toString();
        for (String host : oldHosts) {
            text = text.replace(host, OLD_HOST);
        }
        try {
            return normalizer.body(OracleJson.MAPPER.readTree(text), Normalizer.Refs.of(refs), path, kind);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Whether a GMT date of an answer lies within the run of this case. */
    static boolean recent(String gmt, Instant started) {
        try {
            Instant at = LocalDateTime.parse(gmt).toInstant(ZoneOffset.UTC);
            return !at.isBefore(started.minusSeconds(60))
                    && !at.isAfter(Instant.now().plusSeconds(60));
        } catch (DateTimeParseException e) {
            return false;
        }
    }

    /** The ids a text holds as post ids, each made its ref. */
    static String contentIds(String text, Function<Long, String> post) {
        text = replace(
                ID_ATTRIBUTE, text, m -> "\"" + m.group(1) + "\":\"" + post.apply(Long.parseLong(m.group(2))) + "\"");
        text = replace(ID_LIST_ATTRIBUTE, text, m -> "\"" + m.group(1) + "\":[" + list(m.group(2), post) + "]");
        text = replace(ID_CLASS, text, m -> m.group(1) + post.apply(Long.parseLong(m.group(2))));
        text = replace(
                SHORTCODE_IDS,
                text,
                m -> m.group(1) + "=" + (m.group(2) == null ? "" : m.group(2)) + list(m.group(3), post));
        return text;
    }

    private static String list(String ids, Function<Long, String> post) {
        List<String> out = new ArrayList<>();
        for (String id : ids.split(",", -1)) {
            out.add(id.isEmpty() ? "" : post.apply(Long.parseLong(id)));
        }
        return String.join(",", out);
    }

    private static String replace(Pattern pattern, String text, Function<Matcher, String> with) {
        Matcher m = pattern.matcher(text);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            m.appendReplacement(out, Matcher.quoteReplacement(with.apply(m)));
        }
        m.appendTail(out);
        return out.toString();
    }

    // ---- helpers

    /** The export's author logins, in file order. */
    static List<String> authors(String export) {
        List<String> logins = new ArrayList<>();
        Matcher m = Pattern.compile("<wp:author_login><!\\[CDATA\\[(.*?)]]></wp:author_login>")
                .matcher(export);
        while (m.find()) {
            logins.add(m.group(1));
        }
        return logins;
    }

    /** The export's items: id to post type. */
    static Map<Long, String> itemTypes(String export) {
        Map<Long, String> types = new LinkedHashMap<>();
        Matcher m = Pattern.compile(
                        "<wp:post_id>(\\d+)</wp:post_id>.*?<wp:post_type><!\\[CDATA\\[(.*?)]]></wp:post_type>",
                        Pattern.DOTALL)
                .matcher(export);
        while (m.find()) {
            types.put(Long.parseLong(m.group(1)), m.group(2));
        }
        return types;
    }

    /** The ids of one kind of refs ({@code p:}, {@code t:}, {@code u:}), each to its ref. */
    static Map<Long, String> ids(Map<String, Long> refs, String prefix) {
        Map<Long, String> ids = new HashMap<>();
        refs.forEach((ref, id) -> {
            if (ref.startsWith(prefix)) {
                ids.merge(id, ref, (a, b) -> a.compareTo(b) <= 0 ? a + "|" + b : b + "|" + a);
            }
        });
        return ids;
    }

    static boolean isPositiveNumber(String text) {
        if (text.isEmpty() || text.length() > 18) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) < '0' || text.charAt(i) > '9') {
                return false;
            }
        }
        return Long.parseLong(text) > 0;
    }

    private void dumpRefs(String caseId, JsonNode imported, Map<String, Long> wpRefs, Map<String, Long> qwRefs)
            throws IOException {
        ObjectNode out = object();
        out.set("wordpressImport", imported);
        out.putPOJO("wordpressRefs", wpRefs);
        out.putPOJO("quarkwordRefs", qwRefs);
        OracleJson.MAPPER
                .writerWithDefaultPrettyPrinter()
                .writeValue(
                        DUMPS.resolve(caseId.replace('/', '-') + "-refs.json").toFile(), out);
    }

    /**
     * A call that names the network's host: this application serves the network on {@code localhost} (without the
     * test port), and WordPress's router presents every request as one to {@code localhost} anyway.
     */
    private static RestCall local(RestCall call) {
        return call.withHeader("Host", "localhost");
    }

    private static Exchange expect(Exchange exchange, int status, String what) {
        if (exchange.status() != status) {
            throw new IllegalStateException(what + ": " + exchange.status() + " " + exchange.text());
        }
        return exchange;
    }

    private static ObjectNode object() {
        return OracleJson.MAPPER.createObjectNode();
    }

    private static String resource(String name) throws IOException {
        try (InputStream in = ImportParityDbTest.class.getClassLoader().getResourceAsStream(name)) {
            assertThat(in).as("resource %s", name).isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /**
     * {@code path} made absolute and normalised, when it lies inside this module's {@code target/} directory; otherwise
     * the run fails, so a storage directory configured elsewhere is never emptied.
     */
    static Path insideTarget(Path path) {
        Path target = Path.of("target").toAbsolutePath().normalize();
        Path resolved = path.toAbsolutePath().normalize();
        if (!resolved.startsWith(target) || resolved.equals(target)) {
            throw new IllegalStateException("refusing to remove " + resolved + ": the parity run only removes stored"
                    + " files inside " + target);
        }
        return resolved;
    }

    static void removeTree(Path directory) throws IOException {
        if (!Files.exists(directory)) {
            return;
        }
        try (Stream<Path> files = Files.walk(directory)) {
            for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(file);
            }
        }
    }
}
