package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.Optional;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.core.RenderPost;

/**
 * Hostile inputs (R14): each piece of the module stays linear in time and allocation. Each task adds its own
 * methods; the bound is 10 seconds and {@code 200 * size + 10 MB} of allocation.
 */
class HostileRenderTest {

    private static final Duration LIMIT = Duration.ofSeconds(10);

    static <T> T bounded(String label, long size, Supplier<T> work) {
        return assertTimeoutPreemptively(LIMIT, () -> {
            var threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
            long before = threads.getCurrentThreadAllocatedBytes();
            T result = work.get();
            long allocated = threads.getCurrentThreadAllocatedBytes() - before;
            assertThat(allocated)
                    .as("bytes allocated for %s (%d units)", label, size)
                    .isLessThan(200L * size + 10_000_000L);
            return result;
        });
    }

    // Task 3: the scope's counters and post stack, and the settings lookups
    @Test
    void countersAndPostStackAreLinear() {
        RequestRenderScope scope = new RequestRenderScope();
        int calls = 200_000;
        String last = bounded("unique ids", calls, () -> {
            String id = "";
            for (int i = 0; i < calls; i++) {
                id = scope.uniqueId("wp-container-");
                scope.uniquePrefixedId("wp-elements-");
            }
            return id;
        });
        assertThat(last).isEqualTo("wp-container-" + calls);
        assertThat(scope.uniquePrefixedId("wp-elements-")).isEqualTo("wp-elements-" + (calls + 1));
        // many distinct prefixes: one counter each
        bounded("prefixed ids", calls, () -> {
            for (int i = 0; i < calls; i++) {
                scope.uniquePrefixedId("p" + i + "-");
            }
            return null;
        });
        RenderPost post = RenderScopeTest.post(1);
        int depth = 300;
        int seen = bounded("nested posts", depth, () -> nest(scope, post, depth));
        assertThat(seen).isEqualTo(depth);
        assertThat(scope.currentPost()).isEmpty();
    }

    private static int nest(RequestRenderScope scope, RenderPost post, int left) {
        if (left == 0) {
            return 0;
        }
        return scope.withPost(Optional.of(post), () -> 1 + nest(scope, post, left - 1));
    }

    @Test
    void settingLookupsCopyOnlyWhatTheyFind() {
        GlobalSettings settings = new ClassicGlobalSettings();
        int calls = 100_000;
        long found = bounded("setting lookups", calls, () -> {
            long n = 0;
            for (int i = 0; i < calls; i++) {
                if (settings.style("spacing", "blockGap").isPresent()) {
                    n++;
                }
                if (settings.setting("color", "palette", "default", "nope").isPresent()) {
                    n++;
                }
            }
            return n;
        });
        assertThat(found).isEqualTo(calls);
    }
}
