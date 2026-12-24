package org.quarkword.theme.runtime;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocksrender.BindingCall;
import org.quarkword.blocksrender.BindingValue;
import org.quarkword.blocksrender.BlockBindingSource;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.core.RenderPost;
import org.quarkword.posts.PostTypes;
import org.quarkword.taxonomy.PostFormats;
import org.quarkword.theme.InstalledTheme;
import org.quarkword.theme.ThemeRegistry;

/**
 * The post format block bindings source a theme declares by name in its {@code quarkword-theme.json}
 * ({@code "bindingSources": ["twentytwentyfive/format"]}), the source the default theme of WordPress 7.1.3 registers in
 * its {@code functions.php}: the label of the format of WordPress's global post ({@code get_post_format_string} of
 * {@code get_post_format}), each post template item's own post, else the main query's post at the top level of a page.
 *
 * <ul>
 *   <li>No value (the saved text stays) while neither the site's active theme nor its parent declares the source, as
 *       WordPress registers it only with the theme that does; without a global post; for a post whose type does not
 *       support post formats; and for the standard format ({@code standard}, none, or one PHP reads as false, such as
 *       {@code 0}).
 *   <li>Any other format gives its English label ({@code Link}, {@code Quote}), and a format WordPress does not know
 *       gives {@code ""}, which replaces the saved text.
 * </ul>
 *
 * It takes no arguments and reads no block context.
 */
@ApplicationScoped
public class FormatBindingSource implements BlockBindingSource {

    /** The source's name. */
    public static final String NAME = "twentytwentyfive/format";

    private final ThemeRegistry themes;
    private final BlockRenders renders;
    private final PostTypes types;
    private final PostFormats formats;

    @Inject
    public FormatBindingSource(ThemeRegistry themes, BlockRenders renders, PostTypes types, PostFormats formats) {
        this.themes = Objects.requireNonNull(themes, "themes");
        this.renders = Objects.requireNonNull(renders, "renders");
        this.types = Objects.requireNonNull(types, "types");
        this.formats = Objects.requireNonNull(formats, "formats");
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    public String label() {
        return "Post format name";
    }

    @Override
    public BindingValue value(BindingCall call) {
        if (!declared()) {
            return BindingValue.NONE;
        }
        Optional<RenderPost> post = renders.scope().currentPost();
        if (post.isEmpty() || !types.supports(post.get().type(), "post-formats")) {
            return BindingValue.NONE;
        }
        String format = formats.of(post.get().id());
        if (format.isEmpty() || format.equals("0") || format.equals(PostFormats.SLUGS.get(0))) {
            return BindingValue.NONE;
        }
        return BindingValue.text(PostFormats.LABELS.getOrDefault(format, ""));
    }

    /** Whether the current site's active theme or its parent declares the source. */
    private boolean declared() {
        for (InstalledTheme theme : themes.active().chain()) {
            if (theme.declaration().bindingSources().contains(NAME)) {
                return true;
            }
        }
        return false;
    }
}
