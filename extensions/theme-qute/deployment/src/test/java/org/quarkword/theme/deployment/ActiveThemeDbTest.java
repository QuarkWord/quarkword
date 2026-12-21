package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.quarkus.arc.Arc;
import io.quarkus.arc.ManagedContext;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.jboss.logmanager.ExtLogRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.core.SiteId;
import org.quarkword.core.theme.ActiveTheme;
import org.quarkword.core.theme.Themes;
import org.quarkword.multisite.NewSite;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.security.SystemIdentity;
import org.quarkword.theme.ActiveThemeView;
import org.quarkword.theme.ThemeRegistry;

/**
 * Each site's active theme comes from its own {@code stylesheet} option, on both databases: its theme, parent,
 * supports, URIs and the theme stamped on template parts are its own, also while two sites render at once. Without a
 * site the default theme is active. A stored value naming no installed theme gives the default theme, logged once per
 * site and value. Expected URIs are WordPress 7.1.3's for the same themes, with each test site's own address.
 */
class ActiveThemeDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    ActiveThemeDbTest.class, Bounded.class, HostileThemeOptions.class)
            .overrideConfigKey("quarkword.theme.directories", ThemeApp.root("valid"))
            .overrideConfigKey("quarkword.theme.default", "qwa-classic");

    static final String PART = "<!-- wp:template-part {\"slug\":\"header\"} /-->";

    @Inject
    Sites sites;

    @Inject
    SiteScope scope;

    @Inject
    OptionWrites options;

    @Inject
    Themes themes;

    @Inject
    ThemeRegistry registry;

    @Inject
    ThemeSupports supports;

    @Inject
    BlockRenders renders;

    @Inject
    LinkBuilder links;

    @Inject
    SystemIdentity system;

    final List<String> warnings = new CopyOnWriteArrayList<>();

    final Handler recorder = new Handler() {
        @Override
        public void publish(LogRecord record) {
            if (record.getLevel().intValue() >= Level.WARNING.intValue()) {
                warnings.add(record instanceof ExtLogRecord ext ? ext.getFormattedMessage() : record.getMessage());
            }
        }

        @Override
        public void flush() {}

        @Override
        public void close() {}
    };

    /** The application keeps one test instance for every test: each test starts with no warning recorded. */
    @BeforeEach
    void listen() {
        warnings.clear();
        Logger.getLogger(ThemeRegistry.class.getName()).addHandler(recorder);
    }

    @AfterEach
    void stop() {
        Logger.getLogger(ThemeRegistry.class.getName()).removeHandler(recorder);
    }

    /** A new site on its own domain at {@code path}; its options name {@code stylesheet} and {@code template}. */
    private SiteId site(String domain, String path, JsonNode stylesheet, JsonNode template) throws Exception {
        SiteId site = system.call(
                () -> sites.create(NewSite.of(domain, path, "Themes")).id());
        set(site, stylesheet, template);
        return site;
    }

    private SiteId site(String stylesheet, String template) throws Exception {
        return site(domain(), "/", TextNode.valueOf(stylesheet), TextNode.valueOf(template));
    }

    private void set(SiteId site, JsonNode stylesheet, JsonNode template) {
        scope.run(site, () -> {
            setOrDelete(site, "stylesheet", stylesheet);
            setOrDelete(site, "template", template);
        });
    }

    private void setOrDelete(SiteId site, String name, JsonNode value) {
        if (value == null) {
            options.delete(site, name);
        } else {
            options.set(site, name, value, true);
        }
    }

    private static String domain() {
        return "themes-" + UUID.randomUUID().toString().substring(0, 8) + ".test";
    }

    /** What one site sees of its theme. */
    record Seen(
            String stylesheet,
            String template,
            String supportsStylesheet,
            boolean blockTheme,
            boolean postThumbnails,
            List<String> features,
            String directoryUri,
            String part) {}

    private Seen seen(SiteId site) throws Exception {
        return scope.call(site, () -> {
            ActiveTheme active = themes.active();
            return new Seen(
                    active.stylesheet(),
                    active.template(),
                    supports.stylesheet(),
                    supports.blockTheme(),
                    supports.has("post-thumbnails"),
                    active.supports().features(),
                    active.stylesheetDirectoryUri("http://site.test"),
                    renders.applyBlockHooksToTemplatePart(PART, Optional.empty()));
        });
    }

    @Test
    void eachSiteSeesItsOwnTheme() throws Exception {
        SiteId a = site("qwa-block", "qwa-block");
        SiteId b = site("qwa-classic", "qwa-classic");
        Seen block = new Seen(
                "qwa-block",
                "qwa-block",
                "qwa-block",
                true,
                true,
                List.of(
                        "core-block-patterns",
                        "post-thumbnails",
                        "responsive-embeds",
                        "editor-styles",
                        "html5",
                        "automatic-feed-links",
                        "widgets-block-editor",
                        "block-templates"),
                "http://site.test/wp-content/themes/qwa-block",
                "<!-- wp:template-part {\"slug\":\"header\",\"theme\":\"qwa-block\"} /-->");
        Seen classic = new Seen(
                "qwa-classic",
                "qwa-classic",
                "qwa-classic",
                false,
                false,
                List.of("core-block-patterns", "widgets-block-editor"),
                "http://site.test/wp-content/themes/qwa-classic",
                "<!-- wp:template-part {\"slug\":\"header\",\"theme\":\"qwa-classic\"} /-->");

        assertThat(seen(a)).isEqualTo(block);
        assertThat(seen(b)).isEqualTo(classic);

        List<String> mixes = new CopyOnWriteArrayList<>();
        List<Thread> threads = new ArrayList<>();
        for (int t = 0; t < 2; t++) {
            int offset = t;
            threads.add(new Thread(() -> {
                for (int i = 0; i < 200; i++) {
                    boolean first = (i + offset) % 2 == 0;
                    try {
                        Seen got = seen(first ? a : b);
                        if (!got.equals(first ? block : classic)) {
                            mixes.add(i + ": " + got);
                        }
                    } catch (Exception e) {
                        mixes.add(i + ": " + e);
                    }
                }
            }));
        }
        threads.forEach(Thread::start);
        for (Thread thread : threads) {
            thread.join();
        }
        assertThat(mixes).isEmpty();
        assertThat(warnings).isEmpty();
    }

    @Test
    void withoutASiteTheDefaultThemeIsActive() throws Exception {
        assertThat(themes.active().stylesheet()).isEqualTo("qwa-classic");
        assertThat(registry.active().theme().stylesheet()).isEqualTo("qwa-classic");
        String[] inRequest = inRequestWithoutSite(() ->
                new String[] {themes.active().stylesheet(), supports.stylesheet(), String.valueOf(supports.blockTheme())
                });
        assertThat(inRequest).containsExactly("qwa-classic", "qwa-classic", "false");
        assertThat(themes.installed().get(0).stylesheet()).isEqualTo("qwa-block");
        assertThat(themes.find("qwa-child2").map(info -> info.template())).contains("qwa-block");
        assertThat(themes.find("QWA-Block")).isEmpty();
        assertThat(warnings).isEmpty();
    }

    @Test
    void childThemeUris() throws Exception {
        String domain = domain();
        SiteId site = site(domain, "/sub/", TextNode.valueOf("qwa-child2"), TextNode.valueOf("qwa-block"));
        for (String scheme : new String[] {"http", "https"}) {
            String siteUrl =
                    scheme.equals("http") ? scope.call(site, () -> links.siteUrl()) : "https://" + domain + "/sub";
            assertThat(siteUrl).isEqualTo(scheme + "://" + domain + "/sub");
            String themesUrl = scheme + "://" + domain + "/sub/wp-content/themes/";
            ActiveThemeView view = scope.call(site, () -> registry.active());
            assertThat(view.active().stylesheetDirectoryUri(siteUrl)).isEqualTo(themesUrl + "qwa-child2");
            assertThat(view.active().templateDirectoryUri(siteUrl)).isEqualTo(themesUrl + "qwa-block");
            assertThat(view.fileUri(siteUrl, "style2.css")).isEqualTo(themesUrl + "qwa-child2/style2.css");
            assertThat(view.fileUri(siteUrl, "assets/a.css")).isEqualTo(themesUrl + "qwa-block/assets/a.css");
            assertThat(view.fileUri(siteUrl, "parts/header.html"))
                    .isEqualTo(themesUrl + "qwa-child2/parts/header.html");
            assertThat(view.fileUri(siteUrl, "missing.css")).isEqualTo(themesUrl + "qwa-block/missing.css");
            assertThat(view.fileUri(siteUrl, "../style.css")).isEqualTo(themesUrl + "qwa-block/../style.css");
            assertThat(view.fileUri(siteUrl, "0")).isEqualTo(themesUrl + "qwa-child2");
            assertThat(view.parentFileUri(siteUrl, "0")).isEqualTo(themesUrl + "qwa-block");
            assertThat(view.parentFileUri(siteUrl, "style2.css")).isEqualTo(themesUrl + "qwa-block/style2.css");
        }
        assertThat(scope.call(site, () -> themes.active().supports().features()))
                .containsExactly(
                        "core-block-patterns",
                        "post-thumbnails",
                        "responsive-embeds",
                        "editor-styles",
                        "html5",
                        "automatic-feed-links",
                        "widgets-block-editor",
                        "block-templates");
        assertThat(scope.call(site, () -> themes.active().parent().map(info -> info.stylesheet())))
                .contains("qwa-block");
        assertThat(warnings).isEmpty();
    }

    @Test
    void nestedAndNonAsciiUris() throws Exception {
        SiteId nested = site("qwa-group/qwa-nestedchild", "qwa-group/qwa-nested");
        ActiveThemeView view = scope.call(nested, () -> registry.active());
        assertThat(view.active().stylesheetDirectoryUri("http://example.org"))
                .isEqualTo("http://example.org/wp-content/themes/qwa-group/qwa-nestedchild");
        assertThat(view.active().templateDirectoryUri("http://example.org"))
                .isEqualTo("http://example.org/wp-content/themes/qwa-group/qwa-nested");
        assertThat(view.fileUri("http://example.org", "x.css"))
                .isEqualTo("http://example.org/wp-content/themes/qwa-group/qwa-nested/x.css");
        assertThat(view.active().theme().child()).isTrue();

        SiteId accent = site("qwa-\u00e9", "qwa-\u00e9");
        ActiveThemeView accented = scope.call(accent, () -> registry.active());
        assertThat(accented.active().stylesheetDirectoryUri("http://example.org"))
                .isEqualTo("http://example.org/wp-content/themes/qwa-%C3%A9");
        assertThat(accented.fileUri("http://example.org", "style.css"))
                .isEqualTo("http://example.org/wp-content/themes/qwa-%C3%A9/style.css");
        assertThat(warnings).isEmpty();
    }

    @Test
    void hostileOptionsFallBackOnce() throws Exception {
        SiteId site = site("qwa-block", "qwa-block");
        SiteId other = site("qwa-block", "qwa-block");
        Map<String, JsonNode> hostile = HostileThemeOptions.values();
        for (Map.Entry<String, JsonNode> value : hostile.entrySet()) {
            for (SiteId each : List.of(site, other)) {
                set(each, value.getValue(), TextNode.valueOf("qwa-block"));
                for (int request = 0; request < 50; request++) {
                    String stylesheet = Bounded.bounded(value.getKey(), 1 << 20, () -> {
                        try {
                            return scope.call(each, () -> supports.stylesheet());
                        } catch (Exception e) {
                            throw new AssertionError(e);
                        }
                    });
                    assertThat(stylesheet).as(value.getKey()).isEqualTo("qwa-classic");
                }
            }
        }
        assertThat(warnings).hasSize(2 * hostile.size());
        assertThat(warnings)
                .filteredOn(warning -> warning.startsWith("site " + site.value() + ": "))
                .hasSize(hostile.size());
        assertThat(warnings)
                .contains("site " + site.value()
                        + ": the stylesheet option \"qwa-gone\" names no installed theme; the default theme"
                        + " qwa-classic is used");
        assertThat(warnings).allSatisfy(warning -> assertThat(warning).hasSizeLessThan(300));

        warnings.clear();
        set(site, TextNode.valueOf("qwa-child2"), TextNode.valueOf("qwa-classic"));
        for (int request = 0; request < 50; request++) {
            assertThat(scope.call(
                            site, () -> registry.active().parent().orElseThrow().stylesheet()))
                    .isEqualTo("qwa-block");
        }
        assertThat(warnings)
                .containsExactly("site " + site.value() + ": the template option \"qwa-classic\" is not the template"
                        + " of the active theme qwa-child2; its own qwa-block is used");
        assertThat(scope.call(site, () -> themes.active().stylesheet())).isEqualTo("qwa-child2");
    }

    /** Runs work on a thread with an active request context bound to no site. */
    private static <T> T inRequestWithoutSite(Callable<T> work) throws Exception {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread thread = new Thread(() -> {
            ManagedContext context = Arc.container().requestContext();
            context.activate();
            try {
                result.set(work.call());
            } catch (Throwable t) {
                failure.set(t);
            } finally {
                context.terminate();
            }
        });
        thread.start();
        thread.join();
        if (failure.get() != null) {
            throw new AssertionError(failure.get());
        }
        return result.get();
    }
}
