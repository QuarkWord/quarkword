package org.quarkword.blocksrender.runtime;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import org.quarkword.blocksrender.StyleRegistry;
import org.quarkword.testing.wpcoreblocks.CoreBlockFixtures;

/**
 * The style handles WordPress 7.1.3 registers for its core blocks ({@code testing/wp-core-blocks}), on a block theme
 * or a classic one, the default WordPress style handles this module enqueues, and the handles the parity driver's
 * test blocks register themselves.
 */
final class FixtureStyleRegistry implements StyleRegistry {

    /**
     * The handles of WordPress's default styles that this module enqueues: the audio and video players' style (php:
     * registered with {@code wp-includes/js/mediaelement/wp-mediaelement.min.css} on every theme).
     */
    static final Set<String> WORDPRESS = Set.of("wp-mediaelement");

    /** The handles the php harness's test blocks register ({@code test/enq}'s style). */
    static final Set<String> HARNESS = Set.of("qw-a");

    private static final FixtureStyleRegistry CLASSIC = new FixtureStyleRegistry(core(false));
    private static final FixtureStyleRegistry BLOCK_THEME = new FixtureStyleRegistry(core(true));

    private final Set<String> handles;

    private FixtureStyleRegistry(Collection<String> handles) {
        this.handles = Set.copyOf(handles);
    }

    /** The core handles of a block theme or a classic theme, with WordPress's other ones and the harness's own. */
    static FixtureStyleRegistry of(boolean blockTheme) {
        return blockTheme ? BLOCK_THEME : CLASSIC;
    }

    /** A registry that knows exactly {@code handles}. */
    static FixtureStyleRegistry knowing(Collection<String> handles) {
        return new FixtureStyleRegistry(handles);
    }

    private static Set<String> core(boolean blockTheme) {
        Set<String> all =
                new LinkedHashSet<>(CoreBlockFixtures.styleHandles(blockTheme).keySet());
        all.addAll(WORDPRESS);
        all.addAll(HARNESS);
        return all;
    }

    @Override
    public boolean registered(String handle) {
        return handles.contains(Objects.requireNonNull(handle, "handle"));
    }
}
