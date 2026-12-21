package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.TextNode;
import jakarta.enterprise.context.ContextNotActiveException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.jboss.logmanager.ExtLogRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.quarkword.theme.ActiveThemeView;
import org.quarkword.theme.InstalledTheme;
import org.quarkword.theme.ThemeRegistry;
import org.quarkword.theme.runtime.RecordedThemes;

/**
 * A stored {@code stylesheet} option that names no installed theme gives the default theme, and a {@code template}
 * option that is not the active theme's own is ignored; each is logged once per site and stored value, for a bounded
 * number of pairs. Read without the application, on a site context a test sets.
 */
class ActiveThemeFallbackTest {

    final List<String> warnings = new ArrayList<>();

    final Handler recorder = new Handler() {
        @Override
        public void publish(LogRecord record) {
            if (record.getLevel().intValue() >= Level.WARNING.intValue()) {
                synchronized (warnings) {
                    warnings.add(record instanceof ExtLogRecord ext ? ext.getFormattedMessage() : record.getMessage());
                }
            }
        }

        @Override
        public void flush() {}

        @Override
        public void close() {}
    };

    final Logger logger = Logger.getLogger(ThemeRegistry.class.getName());

    /** Records the registry's warnings, and keeps them (thousands in one test) out of the console. */
    @BeforeEach
    void listen() {
        logger.addHandler(recorder);
        logger.setUseParentHandlers(false);
    }

    @AfterEach
    void stop() {
        logger.removeHandler(recorder);
        logger.setUseParentHandlers(true);
    }

    @Test
    void storedValuesNamingNoThemeGiveTheDefaultWithOneWarningEach() {
        StubSite site = StubSite.none().on(7);
        ThemeRegistry registry = ThemeFilesTest.registry(site);
        site.option("template", TextNode.valueOf("qwa-block"));

        for (Map.Entry<String, JsonNode> value : HostileThemeOptions.values().entrySet()) {
            site.option("stylesheet", value.getValue());
            for (int request = 0; request < 50; request++) {
                ActiveThemeView view = Bounded.bounded(value.getKey(), 1 << 20, registry::active);
                assertThat(view.theme().stylesheet()).as(value.getKey()).isEqualTo("qwa-classic");
                assertThat(view.parent()).as(value.getKey()).isEmpty();
                assertThat(view.active().supports().features())
                        .as(value.getKey())
                        .containsExactly("core-block-patterns", "widgets-block-editor");
            }
        }
        site.option("stylesheet", null);
        for (int request = 0; request < 50; request++) {
            assertThat(registry.active().theme().stylesheet()).isEqualTo("qwa-classic");
        }

        assertThat(warnings).hasSize(HostileThemeOptions.values().size() + 1);
        assertThat(warnings).allSatisfy(warning -> assertThat(warning).hasSizeLessThan(300));
        assertThat(warnings.get(0))
                .isEqualTo("site 7: the stylesheet option 5 names no installed theme; the default theme qwa-classic"
                        + " is used");
        assertThat(warnings.get(13))
                .isEqualTo("site 7: the stylesheet option \"qwa-block\\u0000\" names no installed theme; the default"
                        + " theme qwa-classic is used");
        assertThat(warnings.get(14))
                .startsWith("site 7: the stylesheet option \"" + "q".repeat(80) + "\u2026\" (1048576 characters)");
        assertThat(warnings.get(15))
                .isEqualTo("site 7: the stylesheet option (missing) names no installed theme; the default theme"
                        + " qwa-classic is used");

        // the same values on another site are warned about again, once
        site.on(8).option("template", TextNode.valueOf("qwa-classic"));
        site.option("stylesheet", TextNode.valueOf("qwa-gone"));
        registry.active();
        registry.active();
        assertThat(warnings).hasSize(HostileThemeOptions.values().size() + 2);
        assertThat(warnings.get(warnings.size() - 1)).startsWith("site 8: ");
    }

    @Test
    void aTemplateThatIsNotTheThemesOwnIsIgnoredWithOneWarning() {
        StubSite site = StubSite.none().on(3);
        ThemeRegistry registry = ThemeFilesTest.registry(site);
        site.option("stylesheet", TextNode.valueOf("qwa-child2"));

        for (JsonNode template : new JsonNode[] {
            TextNode.valueOf("qwa-classic"), TextNode.valueOf("qwa-child2"), IntNode.valueOf(1), null
        }) {
            site.option("template", template);
            for (int request = 0; request < 20; request++) {
                ActiveThemeView view = registry.active();
                assertThat(view.theme().stylesheet()).isEqualTo("qwa-child2");
                assertThat(view.parent().map(InstalledTheme::stylesheet)).contains("qwa-block");
                assertThat(view.active().template()).isEqualTo("qwa-block");
                assertThat(view.active().templateDirectoryUri("http://example.org"))
                        .isEqualTo("http://example.org/wp-content/themes/qwa-block");
            }
        }
        assertThat(warnings)
                .containsExactly(
                        "site 3: the template option \"qwa-classic\" is not the template of the active theme"
                                + " qwa-child2; its own qwa-block is used",
                        "site 3: the template option \"qwa-child2\" is not the template of the active theme"
                                + " qwa-child2; its own qwa-block is used",
                        "site 3: the template option 1 is not the template of the active theme qwa-child2; its own"
                                + " qwa-block is used",
                        "site 3: the template option (missing) is not the template of the active theme qwa-child2;"
                                + " its own qwa-block is used");

        warnings.clear();
        site.option("template", TextNode.valueOf("qwa-block"));
        assertThat(registry.active().theme().stylesheet()).isEqualTo("qwa-child2");
        site.option("stylesheet", TextNode.valueOf("qwa-classic")).option("template", TextNode.valueOf("qwa-classic"));
        assertThat(registry.active().theme().stylesheet()).isEqualTo("qwa-classic");
        assertThat(warnings).isEmpty();
    }

    @Test
    void concurrentCallsWarnOncePerValue() throws InterruptedException {
        StubSite site = StubSite.none().on(4);
        ThemeRegistry registry = ThemeFilesTest.registry(site);
        site.option("stylesheet", TextNode.valueOf("qwa-gone")).option("template", TextNode.valueOf("qwa-classic"));
        List<Thread> threads = new ArrayList<>();
        List<String> wrong = new CopyOnWriteArrayList<>();
        for (int t = 0; t < 8; t++) {
            threads.add(new Thread(() -> {
                for (int i = 0; i < 2_000; i++) {
                    String stylesheet = registry.active().theme().stylesheet();
                    if (!stylesheet.equals("qwa-classic")) {
                        wrong.add(stylesheet);
                    }
                }
            }));
        }
        threads.forEach(Thread::start);
        for (Thread thread : threads) {
            thread.join();
        }
        assertThat(wrong).isEmpty();
        assertThat(warnings)
                .containsExactly(
                        "site 4: the stylesheet option \"qwa-gone\" names no installed theme; the default theme"
                                + " qwa-classic is used");
    }

    @Test
    void warningsStopAtTheBound() {
        StubSite site = StubSite.none().on(1);
        ThemeRegistry registry = ThemeFilesTest.registry(site);
        site.option("template", TextNode.valueOf("qwa-classic"));

        for (int i = 0; i < ThemeRegistry.WARNED_LIMIT; i++) {
            site.option("stylesheet", TextNode.valueOf("qwa-gone-" + i));
            assertThat(registry.active().theme().stylesheet()).isEqualTo("qwa-classic");
        }
        assertThat(warnings).hasSize(10_000);

        site.option("stylesheet", TextNode.valueOf("qwa-gone-past-the-bound"));
        assertThat(registry.active().theme().stylesheet()).isEqualTo("qwa-classic");
        site.on(2).option("stylesheet", TextNode.valueOf("qwa-gone-0"));
        assertThat(registry.active().theme().stylesheet()).isEqualTo("qwa-classic");
        site.option("stylesheet", TextNode.valueOf("qwa-block")).option("template", TextNode.valueOf("x"));
        assertThat(registry.active().theme().stylesheet()).isEqualTo("qwa-block");
        assertThat(warnings).hasSize(10_000);
    }

    @Test
    void withoutASiteTheDefaultThemeIsActiveAndNoOptionIsRead() {
        StubSite site = StubSite.none();
        ThemeRegistry registry = ThemeFilesTest.registry(site);

        assertThat(registry.active().theme().stylesheet()).isEqualTo("qwa-classic");
        assertThat(registry.defaultTheme().stylesheet()).isEqualTo("qwa-classic");
        assertThat(site.reads()).isZero();

        ThemeRegistry inactive = new ThemeRegistry(registryThemes(), new StubSite() {
            @Override
            public boolean isResolved() {
                throw new ContextNotActiveException("no request");
            }
        });
        assertThat(inactive.active().theme().stylesheet()).isEqualTo("qwa-classic");
        assertThat(warnings).isEmpty();
    }

    private static RecordedThemes registryThemes() {
        ThemeIndexer.Result result = ThemeIndexer.index(List.of(ThemeFilesTest.valid()), Optional.of("qwa-classic"));
        return new RecordedThemes(
                result.themes().stream().map(IndexedTheme::theme).toList(), result.defaultStylesheet());
    }
}
