package org.quarkword.testing.wprenderparity;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import java.util.zip.CRC32;
import org.quarkword.testing.wpscenario.ScenarioDatabase;
import org.quarkword.testing.wpscenario.WordPressTree;

/**
 * WordPress 7.1.3 as a render oracle on a real database: the release tree of testing/wp-scenario, a site in its own
 * database on the scenario MySQL server, and the php CLI.
 *
 * <p>{@link #start} installs the site, writes the fixtures through WordPress's own APIs (render-install.php,
 * render-setup.php), runs one warm-up request, and then dumps the database: a copy of every table in a second
 * database, with each table's checksum and id counter. {@link #render} runs each case in a fresh php process
 * (render-case.php) whose whole request, boot included, runs inside one transaction that is rolled back when the
 * process ends. Before each case the tables' id counters are set back to the dump's, because MySQL never rolls them
 * back; after it the checksums are compared with the dump's, and a case that changed a table fails (the dump is
 * restored first, so the next case starts from it again).
 *
 * <p>Nothing is written into the release tree: the site's {@code wp-content} is the run's own folder under the
 * module's {@code target/wp-render-parity/}, with the tree's themes linked into it, the harness's must-use plugin,
 * its database drop-in, its two classic themes ({@value #CLASSIC_THEME} and {@value #CLASSIC_HEAD_THEME}) and the
 * uploads. Keys and salts are constants.
 * The site's address is {@value #HOME}.
 *
 * <p>Bounds: a php process gets {@link #CASE_TIMEOUT} (the install, set-up and warm-up steps of {@link #start} share
 * {@link #START_TIMEOUT}) and is killed with its children when it runs over. {@link #renderAll} runs at most
 * {@value #MAX_BATCH} units within {@link #BATCH_TIMEOUT} in total (a case of a mode that renders markup is one unit, a
 * page case {@value #PAGE_UNITS}), so a caller that splits its cases into batches keeps every call well inside a CI
 * step's limits.
 */
public final class WordPressRenderSite implements AutoCloseable {

    /** The WordPress release the site runs. */
    public static final String VERSION = "7.1.3";
    /** The site's home and site address. */
    public static final String HOME = "http://example.org";
    /** The site title the install writes. */
    public static final String SITE_TITLE = "Render Parity";
    /** The harness's own classic theme: a {@code style.css} and an empty {@code index.php}. */
    public static final String CLASSIC_THEME = "qwclassic";

    /**
     * The harness's classic theme that prints a whole document: its {@code index.php} prints the head
     * ({@code wp_head()}), one fixed block markup through {@code do_blocks()} and the footer ({@code wp_footer()}) for
     * every request; a {@code theme.json} with a font family and a style partial for paragraphs; no
     * {@code functions.php}.
     */
    public static final String CLASSIC_HEAD_THEME = "qwclassichead";

    /** The files of {@value #CLASSIC_HEAD_THEME} the site is given, as paths in the theme's folder. */
    static final List<String> CLASSIC_HEAD_FILES =
            List.of("style.css", "index.php", "theme.json", "styles/blocks/note.json", "assets/fonts/qwch-sans.woff2");

    /** The most one php case process may take. */
    public static final Duration CASE_TIMEOUT = Duration.ofSeconds(60);
    /** The most {@link #start} may take for its php steps together: install, set-up, warm-up and dump. */
    public static final Duration START_TIMEOUT = Duration.ofMinutes(6);
    /** The most units one {@link #renderAll} call takes: cases of the modes that render markup, one unit each. */
    public static final int MAX_BATCH = 200;
    /** The units a page case counts in a batch (a whole page takes about four markup renders). */
    public static final int PAGE_UNITS = 4;
    /** The most one {@link #renderAll} call may take in total. */
    public static final Duration BATCH_TIMEOUT = Duration.ofMinutes(4);

    static final String RESOURCES = "php/";
    static final String MU_PLUGIN = "qw-render-mu.php";
    static final List<String> SCRIPTS =
            List.of("render-config.php", "render-install.php", "render-setup.php", "render-case.php");
    static final List<String> THEMES = List.of("twentytwentythree", "twentytwentyfour", "twentytwentyfive");

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;
    private static final AtomicInteger RUNS = new AtomicInteger();

    private final RenderFixtures fixtures;
    private final ScenarioDatabase database;
    private final boolean ownsDatabase;
    private final String databaseName;
    private final Path wordpress;
    private final String php;
    private final Path runDir;
    private final Map<String, Long> ids = new LinkedHashMap<>();
    private Connection connection;
    private long adminId;
    private boolean imageEditor;
    private Map<String, Long> dumpChecksums = Map.of();
    private Map<String, Long> dumpCounters = Map.of();
    private int cases;
    private boolean closed;
    /** What the warm-up request recorded of the active theme's settings. */
    private GlobalSettingsDump globalSettings;
    /** Why the dump could not be restored after a case; the site refuses every later case then. */
    private String broken;
    /** The {@link System#nanoTime()} by which {@link #start} must be done. */
    private long startDeadline;

    private WordPressRenderSite(
            RenderFixtures fixtures,
            ScenarioDatabase database,
            boolean ownsDatabase,
            String databaseName,
            Path wordpress,
            String php,
            Path runDir) {
        this.fixtures = fixtures;
        this.database = database;
        this.ownsDatabase = ownsDatabase;
        this.databaseName = databaseName;
        this.wordpress = wordpress;
        this.php = php;
        this.runDir = runDir;
    }

    /**
     * Starts a MySQL server of its own ({@link ScenarioDatabase}, stopped by {@link #close()}), installs WordPress
     * with {@code theme} active ({@code twentytwentyfive}, another theme of the tree, {@value #CLASSIC_THEME} or
     * {@value #CLASSIC_HEAD_THEME}),
     * writes {@code fixtures}, warms the site up and dumps it.
     */
    public static WordPressRenderSite start(RenderFixtures fixtures, String theme) {
        ScenarioDatabase database = ScenarioDatabase.start();
        try {
            return start(fixtures, theme, database, true);
        } catch (RuntimeException | Error e) {
            try {
                database.close();
            } catch (RuntimeException cleanup) {
                e.addSuppressed(cleanup);
            }
            throw e;
        }
    }

    /**
     * {@link #start(RenderFixtures, String)} on a server the caller owns; the site's databases are dropped on close.
     */
    public static WordPressRenderSite start(RenderFixtures fixtures, String theme, ScenarioDatabase database) {
        return start(fixtures, theme, database, false);
    }

    private static WordPressRenderSite start(
            RenderFixtures fixtures, String theme, ScenarioDatabase database, boolean ownsDatabase) {
        Objects.requireNonNull(fixtures, "fixtures");
        Objects.requireNonNull(database, "database");
        if (!THEMES.contains(theme) && !CLASSIC_THEME.equals(theme) && !CLASSIC_HEAD_THEME.equals(theme)) {
            throw new IllegalArgumentException("theme must be one of " + THEMES + ", " + CLASSIC_THEME + " or "
                    + CLASSIC_HEAD_THEME + ": " + theme);
        }
        int run = RUNS.incrementAndGet();
        String name = "wp_render_" + run;
        Path runDir = Path.of(
                        "target",
                        "wp-render-parity",
                        "render-" + ProcessHandle.current().pid() + "-" + run)
                .toAbsolutePath();
        Path tree;
        try {
            tree = WordPressTree.ensure(VERSION).toAbsolutePath().normalize();
        } catch (IOException e) {
            throw new UncheckedIOException("cannot prepare the WordPress " + VERSION + " tree", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted while preparing the WordPress tree", e);
        }
        WordPressRenderSite site = new WordPressRenderSite(
                fixtures, database, ownsDatabase, name, tree, System.getProperty("wp.php", "php"), runDir);
        site.startDeadline = System.nanoTime() + START_TIMEOUT.toNanos();
        try {
            site.install(theme);
            site.writeFixtures();
            site.warmUpAndDump();
        } catch (RuntimeException | Error e) {
            try {
                site.close();
            } catch (RuntimeException cleanup) {
                e.addSuppressed(cleanup);
            }
            throw e;
        }
        return site;
    }

    /**
     * What the warm-up request ({@code warmUpAndDump}: a normal process, the theme active, the fixtures written)
     * recorded for the active theme: {@code wp_get_global_settings()}, {@code wp_get_global_styles()} and
     * {@code wp_theme_has_theme_json()}, as WordPress returns them (also written to the run folder as
     * {@code global-settings.json}).
     */
    public record GlobalSettingsDump(JsonNode settings, JsonNode styles, boolean themeHasThemeJson) {}

    /** The active theme's resolved settings and styles, as the warm-up request recorded them. */
    public GlobalSettingsDump globalSettings() {
        return globalSettings;
    }

    /** Every fixture ref with its WordPress id, plus the post format terms ({@code post-format-<slug>}) it made. */
    public Map<String, Long> ids() {
        return Collections.unmodifiableMap(ids);
    }

    /** Whether WordPress's PHP has an image editor (GD); without one no image sizes are generated. */
    public boolean imageEditor() {
        return imageEditor;
    }

    /** The run's folder: the site's wp-content, the harness scripts and each case's input, output and log. */
    public Path runDir() {
        return runDir;
    }

    /** The checksum of every table of the site taken with the dump. */
    public Map<String, Long> dumpChecksums() {
        return dumpChecksums;
    }

    /** The checksum of every table of the site now. */
    public Map<String, Long> checksums() {
        return sql(this::checksumsNow);
    }

    /** The next id of every table with an id counter, as the dump holds it. */
    public Map<String, Long> dumpCounters() {
        return dumpCounters;
    }

    /** The next id of every table with an id counter now. */
    public Map<String, Long> counters() {
        return sql(this::countersNow);
    }

    /** Renders one case within {@link #CASE_TIMEOUT}. */
    public RenderResult render(RenderCase c) {
        return render(c, CASE_TIMEOUT);
    }

    /**
     * Renders up to {@value #MAX_BATCH} units of cases (a page case counts {@value #PAGE_UNITS}), each case in its own
     * process, within {@link #BATCH_TIMEOUT} in all; the results by case id, in order.
     */
    public Map<String, RenderResult> renderAll(List<RenderCase> batch) {
        int units = 0;
        for (RenderCase c : batch) {
            units += units(c);
        }
        if (units > MAX_BATCH) {
            throw new IllegalArgumentException("a batch holds at most " + MAX_BATCH + " units (a page case counts "
                    + PAGE_UNITS + "), not " + units + "; split it");
        }
        long deadline = System.nanoTime() + BATCH_TIMEOUT.toNanos();
        Map<String, RenderResult> results = new LinkedHashMap<>();
        for (RenderCase c : batch) {
            long left = deadline - System.nanoTime();
            if (left <= 0) {
                throw new IllegalStateException("the batch ran over " + BATCH_TIMEOUT + " before case " + c.id() + "; "
                        + results.size() + " of " + batch.size() + " cases ran");
            }
            Duration limit = Duration.ofNanos(Math.min(left, CASE_TIMEOUT.toNanos()));
            if (results.put(c.id(), render(c, limit)) != null) {
                throw new IllegalArgumentException("case " + c.id() + " is in the batch twice");
            }
        }
        return results;
    }

    /** The units {@code c} counts in a batch. */
    public static int units(RenderCase c) {
        return RenderCase.PAGE.equals(c.mode()) ? PAGE_UNITS : 1;
    }

    private RenderResult render(RenderCase c, Duration limit) {
        if (closed) {
            throw new IllegalStateException("the site is closed");
        }
        if (broken != null) {
            throw new IllegalStateException("the site could not be brought back to its dump: " + broken);
        }
        c.check(fixtures, "case " + c.id());
        Map<String, Long> caseIds = new LinkedHashMap<>(ids);
        c.writes().posts().forEach(p -> caseIds.put(p.ref(), p.id()));
        RenderCase resolved = c.resolveIds(caseIds);

        ObjectNode in = NODES.objectNode();
        in.put("adminId", adminId);
        in.put("transaction", true);
        in.put("url", resolved.url());
        in.put("get", resolved.get().orElseGet(() -> query(resolved.url())));
        ObjectNode cookies = in.putObject("cookies");
        resolved.cookies().forEach(cookies::put);
        in.put("postPassword", resolved.postPassword().orElse(null));
        if (resolved.asUser().isPresent()) {
            in.put("userId", caseIds.get(resolved.asUser().get()));
        } else {
            in.putNull("userId");
        }
        in.put("permalinkStructure", resolved.permalinkStructure().orElse(null));
        ObjectNode options = in.putObject("options");
        resolved.options().forEach(options::set);
        ObjectNode writes = in.putObject("writes");
        ArrayNode posts = writes.putArray("posts");
        for (RenderFixtures.Post p : c.writes().posts()) {
            posts.add(post(resolvePost(p, caseIds), caseIds, fixtures.fixedIds().containsKey(p.ref())));
        }
        ObjectNode writtenOptions = writes.putObject("options");
        resolved.writes().options().forEach(writtenOptions::set);
        in.put("markup", resolved.markup());
        in.put("mode", resolved.mode());

        int n = ++cases;
        String stem = String.format("case-%04d-%s", n, fileSafe(c.id()));
        sql(() -> {
            resetCounters();
            return null;
        });
        JsonNode out;
        try {
            out = php("render-case.php", List.of(), in, runDir.resolve("cases").resolve(stem), limit);
        } catch (RuntimeException | Error phpFailure) {
            // the php failure, with its log, stays the error; a table it changed is reported beside it
            try {
                sql(() -> {
                    checkAgainstDump(c.id());
                    return null;
                });
            } catch (RuntimeException dumpFailure) {
                phpFailure.addSuppressed(dumpFailure);
            }
            throw phpFailure;
        }
        sql(() -> {
            checkAgainstDump(c.id());
            return null;
        });
        return new RenderResult(
                out.path("html").asText(),
                texts(out.path("styles")),
                texts(out.path("scripts")),
                texts(out.path("scriptModules")),
                out.path("interactivityState"),
                out.path("interactivityConfig"),
                out.path("supportCss").asText(),
                texts(out.path("footer")),
                out.path("renderedAtEpochSecond").asLong(),
                out.path("mainQuery").asText(),
                texts(out.path("notices")),
                caseIds,
                out.path("status").asInt());
    }

    /** Stops nothing it does not own: drops the site's databases, and stops the server when it started it. */
    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        RuntimeException failure = null;
        try {
            if (connection != null) {
                connection.close();
            }
            if (!ownsDatabase) {
                try (Connection server = database.connect("");
                        Statement statement = server.createStatement()) {
                    statement.execute("DROP DATABASE IF EXISTS `" + databaseName + "`");
                    statement.execute("DROP DATABASE IF EXISTS `" + dumpName() + "`");
                }
            }
        } catch (SQLException e) {
            failure = new IllegalStateException("cannot drop the render site's databases", e);
        } finally {
            if (ownsDatabase) {
                try {
                    database.close();
                } catch (RuntimeException e) {
                    if (failure != null) {
                        failure.addSuppressed(e);
                    } else {
                        failure = e;
                    }
                }
            }
        }
        if (failure != null) {
            throw failure;
        }
    }

    // ---------------------------------------------------------------------------------------------------- set-up

    /** What is left of {@link #START_TIMEOUT} for the next php step of {@link #start}. */
    private Duration startLimit() {
        long left = startDeadline - System.nanoTime();
        if (left <= 0) {
            throw new IllegalStateException("starting the render site ran over " + START_TIMEOUT);
        }
        return Duration.ofNanos(left);
    }

    /**
     * Deletes the run folders of earlier JVMs beside this run's ({@code render-<pid>-<n>} of a process that no longer
     * runs); the folders of this JVM and of a JVM still running are kept.
     */
    private void deleteStaleRuns() throws IOException {
        Path parent = runDir.getParent();
        if (!Files.isDirectory(parent)) {
            return;
        }
        List<Path> stale;
        try (Stream<Path> siblings = Files.list(parent)) {
            stale = siblings.filter(p -> {
                        String name = p.getFileName().toString();
                        if (!name.startsWith("render-")) {
                            return false;
                        }
                        int dash = name.indexOf('-', "render-".length());
                        if (dash < 0) {
                            return false;
                        }
                        long pid;
                        try {
                            pid = Long.parseLong(name.substring("render-".length(), dash));
                        } catch (NumberFormatException e) {
                            return false;
                        }
                        return pid != ProcessHandle.current().pid()
                                && ProcessHandle.of(pid).map(h -> !h.isAlive()).orElse(true);
                    })
                    .toList();
        }
        for (Path p : stale) {
            deleteTree(p);
        }
    }

    private void install(String theme) {
        try {
            deleteStaleRuns();
            deleteTree(runDir);
            Path content = runDir.resolve("wp-content");
            Files.createDirectories(content.resolve("themes"));
            Files.createDirectories(content.resolve("mu-plugins"));
            Files.createDirectories(content.resolve("uploads"));
            Files.createDirectories(runDir.resolve("cases"));
            Files.createDirectories(runDir.resolve("media"));
            for (String t : THEMES) {
                Files.createSymbolicLink(
                        content.resolve("themes").resolve(t),
                        wordpress.resolve("wp-content").resolve("themes").resolve(t));
            }
            Path classic = content.resolve("themes").resolve(CLASSIC_THEME);
            Files.createDirectories(classic);
            copy(CLASSIC_THEME + "/style.css", classic.resolve("style.css"));
            copy(CLASSIC_THEME + "/index.php", classic.resolve("index.php"));
            Path classicHead = content.resolve("themes").resolve(CLASSIC_HEAD_THEME);
            for (String file : CLASSIC_HEAD_FILES) {
                Path target = classicHead.resolve(file);
                Files.createDirectories(target.getParent());
                copy(CLASSIC_HEAD_THEME + "/" + file, target);
            }
            copy(MU_PLUGIN, content.resolve("mu-plugins").resolve(MU_PLUGIN));
            copy("render-db.php", content.resolve("db.php"));
            for (String script : SCRIPTS) {
                copy(script, runDir.resolve(script));
            }
            ObjectNode types = NODES.objectNode();
            ArrayNode postTypes = types.putArray("postTypes");
            for (RenderFixtures.PostType t : fixtures.postTypes()) {
                ObjectNode o = postTypes.addObject();
                o.put("name", t.name());
                o.put("label", t.label());
                o.put("hierarchical", t.hierarchical());
                o.put("public", t.isPublic());
                o.put("showInRest", t.showInRest());
                o.put("rewrite", t.rewrite().orElse(null));
                o.put("hasArchive", t.hasArchive().orElse(null));
            }
            ArrayNode taxonomies = types.putArray("taxonomies");
            for (RenderFixtures.Taxonomy t : fixtures.taxonomies()) {
                ObjectNode o = taxonomies.addObject();
                o.put("name", t.name());
                o.put("label", t.label());
                t.objectTypes().forEach(o.putArray("objectTypes")::add);
                o.put("hierarchical", t.hierarchical());
                o.put("public", t.isPublic());
                o.put("showInRest", t.showInRest());
                o.put("rewrite", t.rewrite().orElse(null));
            }
            ArrayNode patterns = types.putArray("patterns");
            for (RenderFixtures.Pattern p : fixtures.patterns()) {
                ObjectNode o = patterns.addObject();
                o.put("name", p.name());
                o.put("title", p.title());
                o.put("content", p.content());
            }
            ArrayNode metaKeys = types.putArray("metaKeys");
            for (RenderFixtures.MetaKey k : fixtures.metaKeys()) {
                ObjectNode o = metaKeys.addObject();
                o.put("key", k.key());
                o.put("subtype", k.subtype());
                o.put("type", k.type());
                o.put("single", k.single());
                o.put("showInRest", k.showInRest());
                k.defaultValue().ifPresent(v -> o.set("default", v));
            }
            Files.writeString(content.resolve("qw-render-types.json"), JSON.writeValueAsString(types));
        } catch (IOException e) {
            throw new UncheckedIOException("cannot prepare the run folder " + runDir, e);
        }
        sql(() -> {
            try (Connection server = database.connect("");
                    Statement statement = server.createStatement()) {
                statement.execute("DROP DATABASE IF EXISTS `" + databaseName + "`");
                statement.execute("DROP DATABASE IF EXISTS `" + dumpName() + "`");
                statement.execute("CREATE DATABASE `" + databaseName + "` CHARACTER SET utf8mb4");
            }
            connection = database.connect(databaseName);
            try (Statement statement = connection.createStatement()) {
                // WordPress's tables default dates to zero dates, which MySQL's default mode refuses in DDL
                statement.execute("SET SESSION sql_mode = ''");
                statement.execute("SET SESSION information_schema_stats_expiry = 0");
            }
            return null;
        });
        RenderFixtures.User admin = fixtures.users().get(0);
        ObjectNode in = NODES.objectNode();
        in.put("title", SITE_TITLE);
        in.put("login", admin.login());
        in.put("email", admin.email());
        in.put("theme", theme);
        JsonNode out = php("render-install.php", List.of(), in, runDir.resolve("install"), startLimit());
        adminId = out.path("userId").asLong();
        imageEditor = out.path("imageEditor").asBoolean();
        if (!theme.equals(out.path("theme").asText())) {
            throw new IllegalStateException("WordPress did not activate the theme " + theme + ": " + out);
        }
        if (!imageEditor && Boolean.getBoolean("wp.media.require-editor")) {
            throw new IllegalStateException(
                    "php8.4-gd is required (-Dwp.media.require-editor=true) but WordPress's PHP has no GD");
        }
    }

    private void writeFixtures() {
        ObjectNode identities = NODES.objectNode();
        identities.put("adminId", adminId);
        identities.put("timezone", fixtures.timezone());
        identities.put("permalinkStructure", fixtures.permalinkStructure());
        ArrayNode users = identities.putArray("users");
        for (RenderFixtures.User u : fixtures.users()) {
            ObjectNode o = users.addObject();
            o.put("ref", u.ref());
            o.put("login", u.login());
            o.put("role", u.role());
            o.put("displayName", u.displayName());
            o.put("email", u.email());
            o.put("description", u.description());
            o.put("firstName", u.firstName());
            o.put("lastName", u.lastName());
            o.put("deleted", u.deleted());
        }
        ArrayNode terms = identities.putArray("terms");
        for (RenderFixtures.Term t : fixtures.terms()) {
            ObjectNode o = terms.addObject();
            o.put("ref", t.ref());
            o.put("taxonomy", t.taxonomy());
            o.put("name", t.name());
            o.put("slug", t.slug());
            o.put("description", t.description());
            o.put("parentRef", t.parentRef().orElse(null));
        }
        ArrayNode menus = identities.putArray("menus");
        for (RenderFixtures.NavMenu m : fixtures.navMenus()) {
            menus.addObject().put("ref", m.ref()).put("name", m.name());
        }
        JsonNode made =
                php("render-setup.php", List.of("identities"), identities, runDir.resolve("identities"), startLimit());
        made.path("ids")
                .fields()
                .forEachRemaining(e -> ids.put(e.getKey(), e.getValue().asLong()));
        Set<String> expected = new LinkedHashSet<>(fixtures.userRefs());
        expected.addAll(fixtures.termRefs());
        if (!ids.keySet().equals(expected)) {
            throw new IllegalStateException(
                    "render-setup.php identities answered " + ids.keySet() + ", not " + expected);
        }
        ids.putAll(fixtures.fixedIds());

        ObjectNode content = NODES.objectNode();
        content.put("adminId", adminId);
        ArrayNode posts = content.putArray("posts");
        for (RenderFixtures.Post p : fixtures.posts()) {
            posts.add(post(resolvePost(p, ids), ids, false));
        }
        ArrayNode attachments = content.putArray("attachments");
        for (RenderFixtures.Attachment a : fixtures.attachments()) {
            Path file = runDir.resolve("media").resolve(a.id() + a.extension());
            try {
                Files.write(file, a.bytes());
            } catch (IOException e) {
                throw new UncheckedIOException("cannot write " + file, e);
            }
            ObjectNode o = attachments.addObject();
            o.put("id", a.id());
            o.put("file", file.toString());
            o.put("fileName", a.fileName());
            o.put("title", a.title());
            o.put("alt", a.alt());
            o.put("caption", a.caption());
            o.put("description", a.description());
            o.put("author", a.authorRef().map(ids::get).orElse(0L));
            o.put("parent", a.parentRef().map(ids::get).orElse(0L));
            o.put("date", a.dateLocal());
        }
        ArrayNode menuItems = content.putArray("menus");
        for (RenderFixtures.NavMenu m : fixtures.navMenus()) {
            ObjectNode o = menuItems.addObject();
            o.put("id", ids.get(m.ref()));
            m.locations().forEach(o.putArray("locations")::add);
            ArrayNode items = o.putArray("items");
            for (RenderFixtures.MenuItem i : m.items()) {
                ObjectNode item = items.addObject();
                item.put("id", i.id());
                item.put("title", i.title());
                item.put("parent", i.parentRef().map(ids::get).orElse(0L));
                item.put(
                        "url",
                        i.url().map(u -> RenderFixtures.resolveIds(u, ids)).orElse(null));
                if (i.objectRef().isPresent()) {
                    String ref = i.objectRef().get();
                    boolean term = fixtures.termRefs().contains(ref);
                    item.put("type", term ? "taxonomy" : "post_type");
                    item.put(
                            "object",
                            term
                                    ? fixtures.term(ref).taxonomy()
                                    : fixtures.post(ref).type());
                    item.put("objectId", ids.get(ref));
                } else {
                    item.putNull("type").putNull("object").putNull("objectId");
                }
            }
        }
        ObjectNode options = content.putObject("options");
        RenderFixtures.resolveAllIds(fixtures.options(), ids).forEach(options::set);
        JsonNode formats =
                php("render-setup.php", List.of("content"), content, runDir.resolve("content"), startLimit());
        formats.path("ids")
                .fields()
                .forEachRemaining(e -> ids.put(e.getKey(), e.getValue().asLong()));
    }

    /** One request outside any transaction, so WordPress's first-request writes are in the dump; then the dump. */
    private void warmUpAndDump() {
        ObjectNode in = NODES.objectNode();
        in.put("adminId", adminId);
        in.put("transaction", false);
        in.put("url", "/");
        in.put("get", "");
        in.putObject("cookies");
        in.putNull("postPassword");
        in.putNull("userId");
        in.putNull("permalinkStructure");
        in.putObject("options");
        ObjectNode writes = in.putObject("writes");
        writes.putArray("posts");
        writes.putObject("options");
        in.put("markup", "");
        in.put("mode", RenderCase.DO_BLOCKS);
        in.put("globalSettings", true);
        JsonNode out = php("render-case.php", List.of(), in, runDir.resolve("warm-up"), startLimit());
        JsonNode settings = out.path("globalSettings");
        JsonNode styles = out.path("globalStyles");
        JsonNode hasThemeJson = out.path("themeHasThemeJson");
        if (!settings.isObject() || !styles.isObject() || !hasThemeJson.isBoolean()) {
            throw new IllegalStateException(
                    "the warm-up request recorded no global settings: " + runDir.resolve("warm-up"));
        }
        globalSettings = new GlobalSettingsDump(settings, styles, hasThemeJson.booleanValue());
        ObjectNode dump = NODES.objectNode();
        dump.set("settings", settings);
        dump.set("styles", styles);
        dump.put("themeHasThemeJson", hasThemeJson.booleanValue());
        try {
            Files.writeString(runDir.resolve("global-settings.json"), JSON.writeValueAsString(dump));
        } catch (IOException e) {
            throw new UncheckedIOException("cannot write the global settings of " + runDir, e);
        }
        sql(() -> {
            try (Statement statement = connection.createStatement()) {
                statement.execute("CREATE DATABASE `" + dumpName() + "` CHARACTER SET utf8mb4");
                for (String table : tables()) {
                    statement.execute("CREATE TABLE `" + dumpName() + "`.`" + table + "` LIKE `" + table + "`");
                    statement.execute("INSERT INTO `" + dumpName() + "`.`" + table + "` SELECT * FROM `" + table + "`");
                }
            }
            dumpChecksums = Collections.unmodifiableMap(checksumsNow());
            dumpCounters = Collections.unmodifiableMap(countersNow());
            return null;
        });
    }

    // ------------------------------------------------------------------------------------------------- per case

    /** Sets every id counter that moved back to the dump's (DDL, so outside the case's transaction). */
    private void resetCounters() throws SQLException {
        Map<String, Long> now = countersNow();
        try (Statement statement = connection.createStatement()) {
            for (Map.Entry<String, Long> e : dumpCounters.entrySet()) {
                if (!e.getValue().equals(now.get(e.getKey()))) {
                    statement.execute("ALTER TABLE `" + e.getKey() + "` AUTO_INCREMENT = " + e.getValue());
                }
            }
        }
        Map<String, Long> after = countersNow();
        if (!after.equals(dumpCounters)) {
            throw new IllegalStateException("the id counters are " + after + ", not the dump's " + dumpCounters);
        }
    }

    /** Fails when the case left a table other than the dump holds it, after restoring the dump. */
    private void checkAgainstDump(String id) throws SQLException {
        Map<String, Long> now = checksumsNow();
        if (now.equals(dumpChecksums)) {
            return;
        }
        Set<String> changed = new TreeSet<>();
        now.forEach((table, sum) -> {
            if (!sum.equals(dumpChecksums.get(table))) {
                changed.add(table);
            }
        });
        dumpChecksums.keySet().stream().filter(t -> !now.containsKey(t)).forEach(changed::add);
        restoreDump(changed);
        throw new IllegalStateException(
                "case " + id + " changed " + changed + " outside its transaction; the dump is restored");
    }

    /**
     * Brings every table in {@code changed} back to the dump: a table the dump does not have is dropped; any other is
     * dropped and made again from the dump's copy (its structure, then its rows), which also covers a table the case
     * dropped or altered. Then the id counters are reset and the checksums checked again; a site that still differs
     * refuses every later case.
     */
    private void restoreDump(Set<String> changed) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            for (String table : changed) {
                statement.execute("DROP TABLE IF EXISTS `" + table + "`");
                if (dumpChecksums.containsKey(table)) {
                    String copy = "`" + dumpName() + "`.`" + table + "`";
                    statement.execute("CREATE TABLE `" + table + "` LIKE " + copy);
                    statement.execute("INSERT INTO `" + table + "` SELECT * FROM " + copy);
                }
            }
        }
        resetCounters();
        Map<String, Long> after = checksumsNow();
        if (!after.equals(dumpChecksums)) {
            broken = "after restoring " + changed + " the checksums are " + after + ", not the dump's " + dumpChecksums;
            throw new IllegalStateException(broken);
        }
    }

    private List<String> tables() throws SQLException {
        List<String> tables = new ArrayList<>();
        try (Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery("SHOW TABLES")) {
            while (rows.next()) {
                tables.add(rows.getString(1));
            }
        }
        Collections.sort(tables);
        return tables;
    }

    /**
     * Each table's checksum: its rows' {@code CHECKSUM TABLE}, combined with a CRC32 of its column and index
     * definitions, so that a change of structure shows even on an empty table.
     */
    private Map<String, Long> checksumsNow() throws SQLException {
        Map<String, Long> sums = new TreeMap<>();
        try (Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery("CHECKSUM TABLE "
                        + String.join(
                                ", ", tables().stream().map(t -> "`" + t + "`").toList()))) {
            while (rows.next()) {
                String table = rows.getString(1);
                sums.put(table.substring(table.indexOf('.') + 1), rows.getLong(2));
            }
        }
        Map<String, CRC32> structures = new HashMap<>();
        for (String query : List.of(
                "SELECT TABLE_NAME, CONCAT_WS(':', COLUMN_NAME, COLUMN_TYPE, IS_NULLABLE, IFNULL(COLUMN_DEFAULT, '~'),"
                        + " EXTRA) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = ?"
                        + " ORDER BY TABLE_NAME, ORDINAL_POSITION",
                "SELECT TABLE_NAME, CONCAT_WS(':', INDEX_NAME, SEQ_IN_INDEX, COLUMN_NAME, IFNULL(SUB_PART, '~'),"
                        + " NON_UNIQUE) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = ?"
                        + " ORDER BY TABLE_NAME, INDEX_NAME, SEQ_IN_INDEX")) {
            try (var statement = connection.prepareStatement(query)) {
                statement.setString(1, databaseName);
                try (ResultSet rows = statement.executeQuery()) {
                    while (rows.next()) {
                        CRC32 crc = structures.computeIfAbsent(rows.getString(1), k -> new CRC32());
                        crc.update((rows.getString(2) + "\n").getBytes(StandardCharsets.UTF_8));
                    }
                }
            }
        }
        sums.replaceAll((table, sum) -> {
            CRC32 crc = structures.get(table);
            return sum * 31 + (crc == null ? 0 : crc.getValue());
        });
        return sums;
    }

    private Map<String, Long> countersNow() throws SQLException {
        Map<String, Long> counters = new TreeMap<>();
        try (var statement =
                connection.prepareStatement("SELECT TABLE_NAME, AUTO_INCREMENT FROM information_schema.TABLES"
                        + " WHERE TABLE_SCHEMA = ? AND AUTO_INCREMENT IS NOT NULL")) {
            statement.setString(1, databaseName);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    counters.put(rows.getString(1), rows.getLong(2));
                }
            }
        }
        return counters;
    }

    // -------------------------------------------------------------------------------------------------- content

    /** {@code p} with the placeholders of its text and meta replaced by {@code ids}. */
    private static RenderFixtures.Post resolvePost(RenderFixtures.Post p, Map<String, Long> ids) {
        return new RenderFixtures.Post(
                p.ref(),
                p.id(),
                p.type(),
                p.status(),
                RenderFixtures.resolveIds(p.title(), ids),
                RenderFixtures.resolveIds(p.content(), ids),
                RenderFixtures.resolveIds(p.excerpt(), ids),
                p.authorRef(),
                p.dateLocal(),
                p.modifiedLocal(),
                p.slug(),
                p.password(),
                p.parentRef(),
                p.menuOrder(),
                p.termRefs(),
                p.sticky(),
                p.format(),
                p.thumbnailRef(),
                p.theme(),
                p.area(),
                RenderFixtures.resolveAllIds(p.meta(), ids));
    }

    /**
     * The post as render-setup.php's qw_render_save_post() takes it: every ref turned into its id. A post that
     * replaces a fixture post ({@code replace}) also clears what the fixture post had and it has not: its terms of
     * each taxonomy, its sticky flag, format, featured image and meta keys.
     */
    private ObjectNode post(RenderFixtures.Post p, Map<String, Long> ids, boolean replace) {
        ObjectNode o = NODES.objectNode();
        o.put("id", p.id());
        o.put("replace", replace);
        o.put("type", p.type());
        o.put("status", p.status());
        o.put("title", p.title());
        o.put("content", p.content());
        o.put("excerpt", p.excerpt());
        o.put("author", p.authorRef().map(ids::get).orElse(0L));
        o.put("date", p.dateLocal());
        o.put("modified", p.modifiedLocal().orElse(null));
        o.put("slug", p.slug().orElse(null));
        o.put("password", p.password().orElse(null));
        o.put("parent", p.parentRef().map(ids::get).orElse(0L));
        o.put("menuOrder", p.menuOrder());
        Map<String, List<Long>> byTaxonomy = new LinkedHashMap<>();
        for (String ref : p.termRefs()) {
            byTaxonomy
                    .computeIfAbsent(fixtures.term(ref).taxonomy(), k -> new ArrayList<>())
                    .add(ids.get(ref));
        }
        List<Long> categories = byTaxonomy.remove("category");
        if (categories != null) {
            categories.forEach(o.putArray("categories")::add);
        } else {
            o.putNull("categories");
        }
        if (replace) {
            for (String taxonomy : taxonomiesOf(p.type())) {
                byTaxonomy.putIfAbsent(taxonomy, List.of());
            }
        }
        ObjectNode terms = o.putObject("terms");
        byTaxonomy.forEach((taxonomy, termIds) -> termIds.forEach(terms.putArray(taxonomy)::add));
        o.put("sticky", p.sticky());
        o.put("format", p.format().orElse(null));
        o.put("thumbnail", p.thumbnailRef().map(ids::get).orElse(null));
        o.put("theme", p.theme().orElse(null));
        o.put("area", p.area().orElse(null));
        ObjectNode meta = o.putObject("meta");
        p.meta().forEach(meta::set);
        ArrayNode removeMeta = o.putArray("removeMeta");
        if (replace) {
            fixtures.post(p.ref()).meta().keySet().stream()
                    .filter(k -> !p.meta().containsKey(k))
                    .forEach(removeMeta::add);
        }
        return o;
    }

    /** The taxonomies, other than categories, whose terms a post of {@code type} may hold. */
    private List<String> taxonomiesOf(String type) {
        List<String> taxonomies = new ArrayList<>();
        if (type.equals("post")) {
            taxonomies.add("post_tag");
        }
        fixtures.taxonomies().stream()
                .filter(t -> t.objectTypes().contains(type))
                .forEach(t -> taxonomies.add(t.name()));
        return taxonomies;
    }

    // ------------------------------------------------------------------------------------------------------ php

    /**
     * Runs one harness script: {@code php <script> <args...> <stem>-in.json <stem>-out.json}, its output and errors
     * in {@code <stem>.log}, with the site's environment, killed with its children after {@code limit}.
     */
    private JsonNode php(String script, List<String> args, JsonNode input, Path stem, Duration limit) {
        Path in = Path.of(stem + "-in.json");
        Path out = Path.of(stem + "-out.json");
        Path log = Path.of(stem + ".log");
        try {
            Files.createDirectories(stem.getParent());
            Files.writeString(in, JSON.writeValueAsString(input), StandardCharsets.UTF_8);
            Files.deleteIfExists(out);
            List<String> command = new ArrayList<>(List.of(
                    php,
                    "-d",
                    "memory_limit=512M",
                    "-d",
                    "display_errors=stderr",
                    "-d",
                    "log_errors=0",
                    runDir.resolve(script).toString()));
            command.addAll(args);
            command.add(in.toString());
            command.add(out.toString());
            ProcessBuilder builder = new ProcessBuilder(command)
                    .directory(runDir.toFile())
                    .redirectErrorStream(true)
                    .redirectOutput(log.toFile());
            builder.environment().putAll(database.environment());
            builder.environment().put("QW_RENDER_ABSPATH", wordpress + "/");
            builder.environment()
                    .put("QW_RENDER_CONTENT_DIR", runDir.resolve("wp-content").toString());
            builder.environment().put("QW_RENDER_DB", databaseName);
            Process process = builder.start();
            if (!process.waitFor(limit.toMillis(), TimeUnit.MILLISECONDS)) {
                process.descendants().forEach(ProcessHandle::destroyForcibly);
                process.destroyForcibly().waitFor();
                throw failure(script + " ran over " + limit, log);
            }
            if (process.exitValue() != 0 || !Files.isRegularFile(out)) {
                throw failure(script + " exited with " + process.exitValue(), log);
            }
            return JSON.readTree(Files.readString(out, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException("cannot run " + script + " (" + php + ")", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted while " + script + " ran", e);
        }
    }

    private static IllegalStateException failure(String what, Path log) {
        String tail;
        try {
            List<String> lines = Files.readAllLines(log, StandardCharsets.UTF_8);
            // PHP's own error lines first (a fatal error is followed by WordPress's whole error page), then the tail
            List<String> errors = lines.stream()
                    .filter(l -> l.startsWith("PHP ") || l.startsWith("Fatal error:") || l.startsWith("Warning:"))
                    .limit(10)
                    .toList();
            tail = String.join("\n", errors)
                    + (errors.isEmpty() ? "" : "\n...\n")
                    + String.join("\n", lines.subList(Math.max(0, lines.size() - 30), lines.size()));
        } catch (IOException | UncheckedIOException e) {
            tail = "(no log: " + e.getMessage() + ")";
        }
        return new IllegalStateException("WordPress render harness: " + what + "; log " + log + ":\n" + tail);
    }

    // ---------------------------------------------------------------------------------------------------- helpers

    private interface SqlWork<T> {
        T run() throws SQLException;
    }

    private static <T> T sql(SqlWork<T> work) {
        try {
            return work.run();
        } catch (SQLException e) {
            throw new IllegalStateException("render site database: " + e.getMessage(), e);
        }
    }

    private String dumpName() {
        return databaseName + "_dump";
    }

    private static String query(String url) {
        int q = url.indexOf('?');
        return q < 0 ? "" : url.substring(q + 1);
    }

    private static List<String> texts(JsonNode array) {
        List<String> out = new ArrayList<>();
        array.forEach(v -> out.add(v.asText()));
        return out;
    }

    private static String fileSafe(String id) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < id.length() && out.length() < 60; i++) {
            char c = id.charAt(i);
            out.append(
                    (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '-' ? c : '_');
        }
        return out.toString();
    }

    private static void copy(String resource, Path target) throws IOException {
        try (InputStream in = WordPressRenderSite.class.getResourceAsStream(RESOURCES + resource)) {
            if (in == null) {
                throw new IOException("missing resource " + RESOURCES + resource);
            }
            Files.write(target, in.readAllBytes());
        }
    }

    private static void deleteTree(Path tree) throws IOException {
        if (!Files.exists(tree)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(tree)) {
            for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(p);
            }
        }
    }

    /** Whether {@code php} (or -Dwp.php) runs and has mysqli. */
    public static boolean phpAvailable() {
        try {
            Process process = new ProcessBuilder(
                            System.getProperty("wp.php", "php"), "-r", "exit(extension_loaded('mysqli') ? 0 : 1);")
                    .redirectErrorStream(true)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .start();
            if (!process.waitFor(30, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return false;
            }
            return process.exitValue() == 0;
        } catch (IOException e) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
