package org.quarkword.blocksrender.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.arc.Arc;
import io.quarkus.arc.ManagedContext;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.lib.wpstyleengine.StyleStores;

/**
 * The module starts on a database with the posts module, its default beans answer, and the render scope is one per
 * request: two requests get distinct scopes, one request sees one scope wherever it looks.
 */
class SkeletonDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = BlocksRenderApp.with(SkeletonDbTest.class);

    @Inject
    GlobalSettings settings;

    @Inject
    ThemeSupports theme;

    @Inject
    RenderScope scope;

    @Inject
    RenderMedia media;

    @Test
    void startsWithTheDefaultBeans() {
        assertThat(settings.themeHasThemeJson()).isFalse();
        assertThat(settings.style("spacing", "blockGap").map(n -> n.asText())).contains("24px");
        // the synthetic theme declares nothing, as a classic theme without add_theme_support calls
        assertThat(theme.has("html5", "caption")).isFalse();
        assertThat(theme.has("html5", "gallery")).isFalse();
        assertThat(theme.has("html5", "widgets")).isFalse();
        assertThat(theme.has("html5")).isFalse();
        assertThat(theme.has("responsive-embeds")).isFalse();
        assertThat(theme.has("align-wide")).isFalse();
        assertThat(theme.has("post-thumbnails")).isFalse();
        assertThat(theme.has("appearance-tools")).isFalse();
        assertThat(theme.has("disable-layout-styles")).isFalse();
        assertThat(theme.has("post-formats")).isFalse();
        assertThat(theme.has("custom-logo", "unlink-homepage-logo")).isFalse();
        assertThat(theme.support("custom-logo", "unlink-homepage-logo")).isEmpty();
        assertThat(theme.has("core-block-patterns")).isTrue();
        assertThat(theme.has("widgets-block-editor")).isTrue();
        assertThat(theme.contentWidth()).isEqualTo(OptionalInt.empty());
        assertThat(theme.stylesheet()).isEqualTo("quarkword");
        assertThat(theme.blockTheme()).isFalse();
    }

    @Test
    void mediaIsPresentWhenTheModuleIs() throws Exception {
        // the media module is on this application's class path (WithoutMediaDbTest leaves it out)
        assertThat(inRequest(() -> media.present())).isTrue();
    }

    @Test
    void oneScopePerRequest() throws Exception {
        List<StyleStores> stores = new ArrayList<>();
        inRequest(() -> {
            StyleStores injected = scope.styleStores();
            // the same request: the injected proxy and the container lookup reach one scope
            assertThat(scope.styleStores()).isSameAs(injected);
            assertThat(ScopeAccess.current().styleStores()).isSameAs(injected);
            assertThat(ScopeAccess.run(() -> ScopeAccess.current().styleStores()))
                    .isSameAs(injected);
            assertThat(scope.uniqueId("a-")).isEqualTo("a-1");
            assertThat(ScopeAccess.current().uniqueId("b-")).isEqualTo("b-2");
            assertThat(scope.scriptDebug()).isFalse();
            stores.add(injected);
            return null;
        });
        inRequest(() -> {
            // a second request: a fresh scope with fresh counters
            assertThat(scope.uniqueId("a-")).isEqualTo("a-1");
            stores.add(scope.styleStores());
            return null;
        });
        assertThat(stores.get(0)).isNotSameAs(stores.get(1));
    }

    /** Runs {@code work} on a new thread inside a new request context, as one HTTP request would. */
    private static <T> T inRequest(Supplier<T> work) throws Exception {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread thread = new Thread(() -> {
            ManagedContext requestContext = Arc.container().requestContext();
            requestContext.activate();
            try {
                result.set(work.get());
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
