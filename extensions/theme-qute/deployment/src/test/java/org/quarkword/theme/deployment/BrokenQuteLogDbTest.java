package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import io.quarkus.test.common.http.TestHTTPResource;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.jboss.logmanager.ExtLogRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.media.Media;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.security.SystemIdentity;

/**
 * A broken Qute file of a theme, on both databases: every request for a page it prints answers 500 with an empty body,
 * and the failure is logged as an error once per file and message while the application runs, not once per request.
 * The build refuses such a file, so each is a file of a directory theme edited after the build: {@code qwbadparse}'s
 * index does not parse; {@code qwbadrender}'s index names a value it is not given; {@code qwbadslot}'s index prints a
 * part of the shell, which a template is not given; {@code qwbadns}'s index and {@code qwbadshell}'s shell name a
 * namespace outside the theme API where no render would reach it, which fails when the file is parsed;
 * {@code qwbadnested}'s index nests more sections than a theme file may (a render would run out of stack);
 * {@code qwbaddeep}'s index nests more sections than the parser has stack for. The message stays short and names the
 * file's own line: {@code qwbadmany}'s index (5 MB) has a problem on every line, {@code qwbadopen}'s (1 MB) opens a
 * comment it never closes, {@code qwbadlines}'s has a problem after a comment spanning lines and {@code qwbadtag}'s a
 * tag it never closes; {@code qwbadmember}'s index prints a member with a 1 MiB name, which fails the render (Qute
 * quotes the name). {@code qwfine} stays usable.
 */
class BrokenQuteLogDbTest {

    /** A directory root made for this test; its Qute files are broken once the application runs. */
    static final Path ROOT = Path.of("target/broken-qute-log").toAbsolutePath();

    /**
     * More nested sections than a theme file may have, fewer than the parser's stack holds: rendered, they would run
     * the render out of stack.
     */
    static final int NESTED = 1_000;

    /** More nested sections than Qute's parser has stack for (it runs out between 200 and 5,000 levels). */
    static final int DEEP = 50_000;

    /** The lines of {@code qwbadmany}'s index, each with a problem: about 5 MB. */
    static final int MANY = 50_000;

    /** A line of {@code qwbadmany}'s index. */
    static final String MANY_LINE = "<p>" + "a".repeat(90) + "{config:x}</p>\n";

    /** The longest error a broken file logs. */
    static final int MOST_LOGGED = 4_096;

    /** Each broken file, by theme and path, and the text it is given after the build. */
    static final Map<String, String> BROKEN = broken();

    static final String PREPARED = prepare();

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    BrokenQuteLogDbTest.class, PageSites.class, Jdbc.class, RawHttp.class)
            .overrideConfigKey("quarkword.theme.directories", PREPARED)
            .overrideConfigKey("quarkword.theme.default", "qwbadparse");

    private static Map<String, String> broken() {
        Map<String, String> broken = new LinkedHashMap<>();
        broken.put("qwbadparse/qute/index.html", "{#if x}open\n");
        broken.put("qwbadrender/qute/index.html", "<p>{nosuch}</p>\n");
        broken.put("qwbadslot/qute/index.html", "{bodyClass}\n");
        broken.put("qwbadns/qute/index.html", "{#if false}{inject:themeRegistry}{/if}ok\n");
        broken.put("qwbadshell/qute/document.html", "<html>{#if false}{config:quarkus.http.port}{/if}{body}</html>\n");
        broken.put(
                "qwbadnested/qute/index.html",
                "{#for i in 1}".repeat(NESTED) + "nested" + "{/for}".repeat(NESTED) + "\n");
        broken.put("qwbaddeep/qute/index.html", "{#if true}".repeat(DEEP) + "deep" + "{/if}".repeat(DEEP) + "\n");
        broken.put("qwbadmany/qute/index.html", MANY_LINE.repeat(MANY));
        broken.put("qwbadopen/qute/index.html", "<p>a</p>\n{!" + "c".repeat(1 << 20) + "\n");
        broken.put("qwbadlines/qute/index.html", "{! one\ntwo\nthree !}\n<p>{config:x}</p>\n");
        broken.put("qwbadmember/qute/index.html", "<p>{site." + "m".repeat(1 << 20) + "}</p>\n");
        broken.put("qwbadtag/qute/index.html", "<p>a</p>\n{site.name\n" + "<p>b</p>\n".repeat(1_000));
        return Collections.unmodifiableMap(broken);
    }

    /** The themes on disk, each file the build checks still usable. */
    static String prepare() {
        try {
            ThemeApp.deleteTree(ROOT);
            for (String theme : List.of(
                    "qwbadparse",
                    "qwbadrender",
                    "qwbadslot",
                    "qwbadns",
                    "qwbadshell",
                    "qwbadnested",
                    "qwbaddeep",
                    "qwbadmany",
                    "qwbadopen",
                    "qwbadlines",
                    "qwbadtag",
                    "qwbadmember",
                    "qwfine")) {
                Path dir = ROOT.resolve(theme);
                Files.createDirectories(dir.resolve("qute"));
                Files.writeString(dir.resolve("style.css"), "/*\nTheme Name: QW " + theme + "\nVersion: 1.0\n*/\n");
                Files.writeString(dir.resolve("qute/index.html"), "ok\n");
            }
            Files.writeString(ROOT.resolve("qwbadshell/qute/document.html"), "<html>{body}</html>\n");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return ROOT.toString();
    }

    /** Gives each file of {@link #BROKEN} its broken text, before any page reads it. */
    static void breakFiles() throws IOException {
        for (Map.Entry<String, String> file : BROKEN.entrySet()) {
            Files.writeString(ROOT.resolve(file.getKey()), file.getValue());
        }
    }

    @Test
    void oneErrorPerFile() throws Exception {
        breakFiles();
        Map<String, String> files = new LinkedHashMap<>();
        files.put("qwbadparse", "qute/index.html cannot be used: ");
        files.put("qwbadrender", "qute/index.html failed to render: ");
        files.put("qwbadslot", "qute/index.html failed to render: ");
        files.put(
                "qwbadns",
                "qute/index.html cannot be used: Theme file qwbadns/qute/index.html: line 1: the namespace inject: is"
                        + " not available to a theme file, in {inject:themeRegistry}");
        files.put(
                "qwbadshell",
                "qute/document.html cannot be used: Theme file qwbadshell/qute/document.html: line 1: the namespace"
                        + " config: is not available to a theme file, in {config:quarkus.http.port}");
        files.put(
                "qwbadnested",
                "qute/index.html cannot be used: Theme file qwbadnested/qute/index.html: line 1: the sections are"
                        + " nested more than 256 levels deep");
        files.put(
                "qwbaddeep",
                "qute/index.html cannot be used: Theme file qwbaddeep/qute/index.html: line 1: the sections are nested"
                        + " too deeply to be parsed");
        StringBuilder many =
                new StringBuilder("qute/index.html cannot be used: Theme file qwbadmany/qute/index.html: ");
        for (int line = 1; line <= 20; line++) {
            many.append("line ")
                    .append(line)
                    .append(": the namespace config: is not available to a theme file, in {config:x}; ");
        }
        files.put(
                "qwbadmany",
                many.append("and ").append(MANY - 20).append(" more problems").toString());
        files.put("qwbadopen", "qute/index.html cannot be used: Theme file qwbadopen/qute/index.html: line 3: ");
        files.put(
                "qwbadlines",
                "qute/index.html cannot be used: Theme file qwbadlines/qute/index.html: line 4: the namespace config:"
                        + " is not available to a theme file, in {config:x}");
        files.put(
                "qwbadtag",
                "qute/index.html cannot be used: Theme file qwbadtag/qute/index.html: line 2: unexpected non-text"
                        + " buffer at the end of the template - unterminated expression: site.name");
        files.put("qwbadmember", "qute/index.html failed to render: ");
        for (String theme : files.keySet()) {
            PageSites.Site site = sites().site(theme);
            for (int i = 0; i < 10; i++) {
                RawHttp.Answer page = site.get("/", "");
                assertThat(page.status()).as(theme + " request " + i).isEqualTo(500);
                assertThat(page.body()).as(theme + " request " + i).isEmpty();
            }
            assertThat(errors.stream().filter(line -> line.contains(theme)).toList())
                    .as(theme)
                    .singleElement()
                    .asString()
                    .contains("Theme " + theme + ": the Qute file " + files.get(theme));
        }
        // each error is one short line, also for a file of many problems or an unclosed comment Qute quotes whole
        for (String error : errors) {
            assertThat(error).doesNotContain("\n");
            assertThat(error.length()).as(error).isLessThan(MOST_LOGGED);
        }
        // a failed render's message is cut as a parse message is: one line of at most 200 characters
        String member = "Theme qwbadmember: the Qute file qute/index.html failed to render: ";
        assertThat(errors.stream().filter(line -> line.contains(member)).toList())
                .singleElement()
                .satisfies(line -> assertThat(line.substring(line.indexOf(member) + member.length()))
                        .hasSizeLessThanOrEqualTo(200)
                        .doesNotContain("\n"));
        // the application still renders a usable theme's page after those failures
        RawHttp.Answer fine = sites().site("qwfine").get("/", "");
        assertThat(fine.status()).isEqualTo(200);
        assertThat(fine.text()).contains("ok\n");
        // a second site on the same theme: the file's failure was already logged
        errors.clear();
        PageSites.Site again = sites().site("qwbadrender");
        assertThat(again.get("/", "").status()).isEqualTo(500);
        assertThat(errors).isEmpty();
    }

    // ---- the fixture

    final List<String> errors = new CopyOnWriteArrayList<>();

    final Handler recorder = new Handler() {
        @Override
        public void publish(LogRecord record) {
            if (record.getLevel().intValue() >= Level.SEVERE.intValue()) {
                errors.add(record instanceof ExtLogRecord ext ? ext.getFormattedMessage() : record.getMessage());
            }
        }

        @Override
        public void flush() {}

        @Override
        public void close() {}
    };

    final Logger logger = Logger.getLogger("org.quarkword");

    @BeforeEach
    void listen() {
        logger.addHandler(recorder);
    }

    @AfterEach
    void stop() {
        logger.removeHandler(recorder);
    }

    @TestHTTPResource("/")
    URL server;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    Sites sites;

    @Inject
    SiteScope scope;

    @Inject
    OptionWrites options;

    @Inject
    SystemIdentity system;

    @Inject
    Media media;

    private PageSites sites() {
        return new PageSites(server, dataSource, sites, scope, options, system, media);
    }
}
