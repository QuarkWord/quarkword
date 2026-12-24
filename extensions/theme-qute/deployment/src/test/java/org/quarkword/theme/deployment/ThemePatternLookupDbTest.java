package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.TextNode;
import io.quarkus.arc.Arc;
import io.quarkus.arc.ManagedContext;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockPattern;
import org.quarkword.core.SiteId;
import org.quarkword.multisite.NewSite;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.security.SystemIdentity;
import org.quarkword.theme.runtime.patterns.ThemePatternSource;

/**
 * The theme pattern source's lookup by name answers what its list holds, for the current site's active theme: the
 * child's file over its parent's file of the same slug, the first file of a slug in a theme, nothing for a name the
 * theme does not have. The titles are those WordPress 7.1.3 registered for PHP twins of the test themes.
 */
class ThemePatternLookupDbTest {

    static final String JAR_THEMES = "src/test/resources/jar-themes/";
    static final String THEMES = "META-INF/quarkword/themes/";

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    ThemePatternLookupDbTest::themes, ThemePatternLookupDbTest.class)
            .overrideConfigKey("quarkword.theme.default", "qwpatterns");

    static void themes(JavaArchive jar) {
        for (String theme : List.of("qwpatterns", "qwpatternskid")) {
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
    ThemePatternSource source;

    @Test
    void lookupAgreesWithTheList() throws Exception {
        SiteId parent = site("qwpatterns", "qwpatterns");
        SiteId kid = site("qwpatternskid", "qwpatterns");
        for (SiteId site : List.of(parent, kid)) {
            List<String> mismatches = inRequest(
                    site,
                    () -> source.patterns().stream()
                            .filter(pattern -> source.find(pattern.name()).orElse(null) != pattern)
                            .map(BlockPattern::name)
                            .toList());
            assertThat(mismatches).isEmpty();
            assertThat(inRequest(site, () -> source.find("qwpatterns/dup").map(BlockPattern::title)))
                    .contains("Dup First");
            assertThat(inRequest(site, () -> source.find("qwpatterns/none"))).isEmpty();
            assertThat(inRequest(site, () -> source.find(null))).isEmpty();
        }
        assertThat(inRequest(kid, () -> source.find("qwpatterns/full").map(BlockPattern::title)))
                .contains("Child Full");
        assertThat(inRequest(kid, () -> source.find("qwpatternskid/only").map(BlockPattern::title)))
                .contains("Child Only");
        assertThat(inRequest(parent, () -> source.find("qwpatterns/full").map(BlockPattern::title)))
                .contains("Full Fields");
        assertThat(inRequest(parent, () -> source.find("qwpatternskid/only"))).isEmpty();
    }

    /** A new site whose active theme is {@code stylesheet} with the template {@code template}. */
    private SiteId site(String stylesheet, String template) throws Exception {
        String domain = "lookup-" + UUID.randomUUID().toString().substring(0, 8) + ".test";
        SiteId site = system.call(
                () -> sites.create(NewSite.of(domain, "/", "Lookup")).id());
        scope.run(site, () -> {
            options.set(site, "stylesheet", TextNode.valueOf(stylesheet), true);
            options.set(site, "template", TextNode.valueOf(template), true);
        });
        return site;
    }

    /** Runs {@code work} for {@code site} on a new thread inside a new request context, as one request would. */
    private <T> T inRequest(SiteId site, Callable<T> work) throws Exception {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread thread = new Thread(() -> {
            ManagedContext requestContext = Arc.container().requestContext();
            requestContext.activate();
            try {
                result.set(scope.call(site, work));
            } catch (Throwable t) {
                failure.set(t);
            } finally {
                requestContext.terminate();
            }
        });
        thread.start();
        thread.join();
        if (failure.get() instanceof Exception e) {
            throw e;
        }
        if (failure.get() != null) {
            throw new AssertionError(failure.get());
        }
        return result.get();
    }
}
