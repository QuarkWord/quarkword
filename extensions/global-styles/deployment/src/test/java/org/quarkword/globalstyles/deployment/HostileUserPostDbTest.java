package org.quarkword.globalstyles.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.quarkword.globalstyles.deployment.Styles.bean;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.LogRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.blocksrender.runtime.supports.SettingsSnapshot;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.globalstyles.runtime.GlobalStylesResolver;
import org.quarkword.globalstyles.runtime.ResolutionLog;
import org.quarkword.persistence.runtime.OptionWrites;

/**
 * A hostile user global styles post cannot hang a site or inject CSS: each read answers within its bound, the caps
 * reject what passes them, the guard leaves out the values that could inject CSS (by default), each post version's
 * warnings are logged once however often it is read, and the cache never holds more sites than its size.
 */
class HostileUserPostDbTest {

    /** The cache size of this application, below the number of sites the test reads. */
    static final int MAX_SITES = 4;

    @RegisterExtension
    static final QuarkusExtensionTest app = GlobalStylesApp.withThemes(HostileUserPostDbTest.class)
            .overrideConfigKey("quarkword.global-styles.cache.max-sites", String.valueOf(MAX_SITES))
            .setLogRecordPredicate(record -> record.getLoggerName().equals(ResolutionLog.class.getName()))
            .assertLogRecords(HostileUserPostDbTest::eachVersionIsLoggedOnce);

    static final String A = "qwgs-db-a";

    /**
     * Eight times the slowest read measured on the machine the bound was set on (the 100,000-colour palette, 176 ms
     * through a site scope of its own, the post read from the database included; the CI runners are about two and a
     * half times slower), rounded up to whole seconds.
     */
    static final Duration BOUND = Duration.ofSeconds(2);

    private static final String FLAGGED = "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,";

    /** A user palette holding a colour that would close its rule and add one of its own. */
    static final String INJECTING = FLAGGED + "\"settings\":{\"color\":{\"palette\":["
            + "{\"slug\":\"qwdb-safe\",\"color\":\"#121212\",\"name\":\"Safe\"},"
            + "{\"slug\":\"qwdb-bad\",\"color\":\"red;}body{display:none\",\"name\":\"Bad\"}]}}}";

    static Map<String, String> contents() {
        Map<String, String> contents = new LinkedHashMap<>();
        contents.put(
                "four mebibytes of custom CSS",
                FLAGGED + "\"styles\":{\"css\":\"" + "b{color:red}".repeat(4 * 1024 * 1024 / 12) + "\"}}");
        StringBuilder palette = new StringBuilder(FLAGGED + "\"settings\":{\"color\":{\"palette\":[");
        for (int i = 0; i < 100_000; i++) {
            palette.append(i == 0 ? "" : ",")
                    .append("{\"slug\":\"c")
                    .append(i)
                    .append("\",\"color\":\"#000\",\"name\":\"C\"}");
        }
        contents.put("a palette of 100,000 colours", palette + "]}}}");
        contents.put("custom settings 100 deep", deep(100));
        contents.put("custom settings 600 deep", deep(600));
        contents.put(
                "infinite numbers",
                FLAGGED + "\"settings\":{\"color\":{\"palette\":[{\"slug\":\"a\",\"color\":1e999,\"name\":\"A\"}]}},"
                        + "\"styles\":{\"typography\":{\"lineHeight\":1e999}}}");
        contents.put("invalid JSON", FLAGGED + "\"styles\":{\"color\":");
        return contents;
    }

    static String deep(int depth) {
        return FLAGGED + "\"settings\":{\"custom\":" + "{\"a\":".repeat(depth) + "1" + "}".repeat(depth) + "}}";
    }

    /** The texts the log holds for the posts read, each once. */
    static final List<String> LOGGED = List.of(
            "is read as holding no data: settings.color.palette holds 100000 presets, more than 1000",
            "is read as holding no data: the user's styles nest more than 64 arrays at settings.custom",
            "Error when decoding a theme.json schema for user data. Maximum stack depth exceeded",
            "Error when decoding a theme.json schema for user data. Syntax error");

    static final String DROPPED = "holds values that could inject CSS; they are left out";

    private static void eachVersionIsLoggedOnce(List<LogRecord> records) {
        for (String text : LOGGED) {
            assertThat(records.stream().filter(record -> record.getMessage().contains(text)))
                    .as(text)
                    .hasSize(1);
        }
        // the injecting post is read in two versions
        assertThat(records.stream().filter(record -> record.getMessage().contains(DROPPED)))
                .hasSize(2);
        // never the content
        assertThat(records).noneMatch(record -> record.getMessage().contains("display:none"));
    }

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    /** Reads the site's settings as a page does, three times; the read's own duration. */
    private static long read(SiteId site, String name) {
        long started = System.nanoTime();
        assertTimeoutPreemptively(
                BOUND,
                () -> Identities.onSite(site, Identities.anonymous(), () -> {
                    SettingsSnapshot snapshot = SettingsSnapshot.of(ScopeAccess.current());
                    assertThat(snapshot.settings().isObject()).as(name).isTrue();
                    assertThat(snapshot.setting("color", "palette")).as(name).isPresent();
                    GlobalSettings settings = bean(GlobalSettings.class);
                    assertThat(settings.styles().isObject()).as(name).isTrue();
                    assertThat(settings.themeHasThemeJson()).as(name).isTrue();
                    return null;
                }),
                name);
        long took = System.nanoTime() - started;
        for (int again = 0; again < 2; again++) {
            assertTimeoutPreemptively(BOUND, () -> Styles.settings(site), name);
        }
        return took;
    }

    @Test
    void pagesStillRender() throws Exception {
        for (Map.Entry<String, String> content : contents().entrySet()) {
            SiteId site = TestData.site(dataSource, A);
            TestData.stylesPost(dataSource, site, A, "publish", "2026-01-01T09:00:00Z", content.getValue());
            long took = read(site, content.getKey());
            System.out.println("hostile user post: " + content.getKey() + ": " + took / 1_000_000 + " ms");
        }
    }

    @Test
    void theGuardLeavesOutInjectingValues() throws Exception {
        SiteId site = TestData.site(dataSource, A);
        PostId post = TestData.stylesPost(dataSource, site, A, "publish", "2026-01-01T09:00:00Z", INJECTING);
        // read in its first version, twice
        JsonNode custom = Styles.settings(site).at("/color/palette/custom");
        assertThat(custom.toString()).isEqualTo("[{\"slug\":\"qwdb-safe\",\"color\":\"#121212\",\"name\":\"Safe\"}]");
        Styles.settings(site);
        // a new version of the post: its drop is logged again
        Jdbc.update(
                dataSource,
                "update qw_post set modified_at = ? where id = ?",
                Timestamp.from(Instant.parse("2026-02-01T09:00:00Z")),
                post.value());
        Styles.asSystem(site, () -> bean(OptionWrites.class).set(site, "template", TextNode.valueOf(A), null));
        assertThat(Styles.settings(site).at("/color/palette/custom")).isEqualTo(custom);
        Styles.settings(site);
    }

    @Test
    void theCacheHoldsAtMostItsSize() throws Exception {
        GlobalStylesResolver resolver = bean(GlobalStylesResolver.class);
        for (int i = 0; i < 3 * MAX_SITES; i++) {
            SiteId site = TestData.site(dataSource, A);
            TestData.stylesPost(
                    dataSource, site, A, "publish", "2026-01-01T09:00:00Z", Styles.palette("qwdb-" + i, "#131313"));
            assertThat(Styles.settings(site).at("/color/palette/custom/0/slug").asText())
                    .isEqualTo("qwdb-" + i);
            assertThat(resolver.cachedEntries()).isLessThanOrEqualTo(MAX_SITES);
        }
    }
}
