package org.quarkword.blocksrender.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.arc.Arc;
import io.quarkus.arc.ManagedContext;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockTypeRegistry;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.blocksrender.supports.RegisteredBlockStyles;
import org.quarkword.posts.Posts;
import org.quarkword.testing.wpcoreblocks.CoreBlockFixtures;

/**
 * The block supports wired by CDI on a database, with the posts module and WordPress's core block types (the
 * {@code testing/wp-core-blocks} fixtures): the application boots, the default beans answer, and the request scope's
 * slots are one per request. Each block-supports task appends its own section: a post stored through the posts API
 * and rendered through the content chain inside a request, one post per request and two posts in one request.
 */
class BlockSupportsDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = BlocksRenderApp.with(BlockSupportsDbTest.class, CoreBlockFixtures.class)
            .overrideConfigKey(
                    "quarkus.arc.selected-alternatives",
                    "org.quarkword.testing.wpcoreblocks.CoreBlockFixtures,org.quarkword.testing.wpcoreblocks.TestHeadingRenderer");

    @Inject
    BlockTypeRegistry registry;

    @Inject
    RegisteredBlockStyles blockStyles;

    @Inject
    GlobalSettings settings;

    @Inject
    RenderScope scope;

    @Inject
    Posts posts;

    // Task 1: the skeleton

    @Test
    void skeleton() throws Exception {
        assertThat(posts).isNotNull();
        for (String name : CoreBlockFixtures.NAMES) {
            assertThat(registry.find(name)).as(name).isPresent();
        }
        assertThat(registry.find("core/group")
                        .orElseThrow()
                        .supports()
                        .path("layout")
                        .isObject())
                .isTrue();
        // the default RegisteredBlockStyles answers from the registered types' block.json styles
        assertThat(blockStyles.has("core/quote", "plain")).isTrue();
        assertThat(blockStyles.has("core/image", "rounded")).isTrue();
        assertThat(blockStyles.has("core/button", "outline")).isTrue();
        assertThat(blockStyles.has("core/button", "plain")).isFalse();
        assertThat(blockStyles.has("core/paragraph", "default")).isFalse();
        assertThat(blockStyles.has("core/nope", "default")).isFalse();
        assertThat(settings.themeHasThemeJson()).isFalse();

        // one slot instance per request, found through the injected proxy and the scope access alike
        List<StringBuilder> slots = new ArrayList<>();
        inRequest(() -> {
            StringBuilder held = scope.slot(StringBuilder.class, () -> new StringBuilder("first"));
            assertThat(scope.slot(StringBuilder.class, StringBuilder::new)).isSameAs(held);
            assertThat(ScopeAccess.current().slot(StringBuilder.class, StringBuilder::new))
                    .isSameAs(held);
            slots.add(held);
            return null;
        });
        inRequest(() -> {
            StringBuilder held = scope.slot(StringBuilder.class, () -> new StringBuilder("second"));
            assertThat(held.toString()).isEqualTo("second");
            slots.add(held);
            return null;
        });
        assertThat(slots.get(0)).isNotSameAs(slots.get(1));
    }

    /** Runs {@code work} on a new thread inside a new request context, as one HTTP request would. */
    static <T> T inRequest(Supplier<T> work) throws Exception {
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
