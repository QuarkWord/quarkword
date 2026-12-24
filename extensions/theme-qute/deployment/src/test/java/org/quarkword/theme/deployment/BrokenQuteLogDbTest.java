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
 * {@code qwbaddeep}'s index nests more sections than the parser has stack for. {@code qwfine} stays usable.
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
