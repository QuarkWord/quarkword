package org.quarkword.theme.runtime.styles;

import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.quarkword.blocksrender.StyleSource;

/**
 * The two style handles WordPress registers at {@code wp_enqueue_scripts} priority 1 for what the blocks rendered,
 * each without a file and depending on the block library and the global styles: {@code block-style-variation-styles}
 * (the block style variations' CSS) and {@code wp-block-custom-css} (the blocks' custom CSS). Their dependencies print
 * them after {@code wp-block-library} and {@code global-styles} wherever the rendering queued them; when the page
 * registers no {@code global-styles} (its global styles have no item), neither prints.
 */
@ApplicationScoped
public class GlobalStylesSource implements StyleSource {

    /** The global styles' handle. */
    public static final String GLOBAL_STYLES = "global-styles";

    /** The block style variations' handle. */
    public static final String VARIATION_STYLES = "block-style-variation-styles";

    /** The blocks' custom CSS handle. */
    public static final String CUSTOM_CSS = "wp-block-custom-css";

    private static final Set<String> HANDLES = Set.of(VARIATION_STYLES, CUSTOM_CSS);

    private static final List<String> DEPENDENCIES = List.of(PageStyleQueue.BLOCK_LIBRARY, GLOBAL_STYLES);

    @Override
    public Optional<RegisteredStyle> style(String handle, String siteUrl) {
        if (handle == null || !HANDLES.contains(handle)) {
            return Optional.empty();
        }
        return Optional.of(
                new RegisteredStyle(handle, Optional.empty(), DEPENDENCIES, Optional.empty(), "all", Optional.empty()));
    }
}
