package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import io.quarkus.test.common.http.TestHTTPResource;
import jakarta.inject.Inject;
import java.net.URL;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.jboss.logmanager.ExtLogRecord;
import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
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
 * {@code qwbadparse}'s index does not parse; {@code qwbadrender}'s index names a value it is not given;
 * {@code qwbadns}'s index and {@code qwbadshell}'s shell name a namespace outside the theme API where no render would
 * reach it, which fails when the file is parsed.
 */
class BrokenQuteLogDbTest {

    static final String THEMES = "META-INF/quarkword/themes/";

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    BrokenQuteLogDbTest::themes, BrokenQuteLogDbTest.class, PageSites.class, Jdbc.class, RawHttp.class)
            .overrideConfigKey("quarkword.theme.default", "qwbadparse");

    static void themes(JavaArchive jar) {
        add(jar, "qwbadparse/style.css", "/*\nTheme Name: QW Bad Parse\nVersion: 1.0\n*/\n");
        add(jar, "qwbadparse/qute/index.html", "{#if x}open\n");
        add(jar, "qwbadrender/style.css", "/*\nTheme Name: QW Bad Render\nVersion: 1.0\n*/\n");
        add(jar, "qwbadrender/qute/index.html", "<p>{nosuch}</p>\n");
        add(jar, "qwbadns/style.css", "/*\nTheme Name: QW Bad Namespace\nVersion: 1.0\n*/\n");
        add(jar, "qwbadns/qute/index.html", "{#if false}{inject:themeRegistry}{/if}ok\n");
        add(jar, "qwbadshell/style.css", "/*\nTheme Name: QW Bad Shell\nVersion: 1.0\n*/\n");
        add(jar, "qwbadshell/qute/index.html", "ok\n");
        add(jar, "qwbadshell/qute/document.html", "<html>{#if false}{config:quarkus.http.port}{/if}{body}</html>\n");
    }

    private static void add(JavaArchive jar, String path, String text) {
        jar.addAsResource(new StringAsset(text), THEMES + path);
    }

    @Test
    void oneErrorPerFile() throws Exception {
        Map<String, String> files = new LinkedHashMap<>();
        files.put("qwbadparse", "qute/index.html cannot be used: ");
        files.put("qwbadrender", "qute/index.html failed to render: ");
        files.put(
                "qwbadns",
                "qute/index.html cannot be used: Theme file qwbadns/qute/index.html: line 1: the namespace inject: is"
                        + " not available to a theme file, in {inject:themeRegistry}");
        files.put(
                "qwbadshell",
                "qute/document.html cannot be used: Theme file qwbadshell/qute/document.html: line 1: the namespace"
                        + " config: is not available to a theme file, in {config:quarkus.http.port}");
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
