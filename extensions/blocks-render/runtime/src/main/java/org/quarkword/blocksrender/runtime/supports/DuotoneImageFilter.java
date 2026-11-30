package org.quarkword.blocksrender.runtime.supports;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.blocksrender.ForBlock;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.lib.wphtml.TagQuery;

/**
 * WordPress's {@code WP_Duotone::restore_image_outer_container} ({@code render_block_core/image}): for a theme
 * without a theme.json, the first {@code div} with the class {@code wp-block-image} takes the first class starting
 * with {@code wp-duotone} of the next tag after it (closers skipped), which loses it; the content is unchanged when
 * there is no such div or class, and on a theme with a theme.json. It runs after the image outer-container restore.
 */
@ApplicationScoped
@ForBlock("core/image")
@Priority(SupportOrder.IMAGE_RESTORE_DUOTONE)
public class DuotoneImageFilter implements BlockOutputFilter {

    private static final String WRAPPER = "wrapper";
    private static final String PREFIX = "wp-duotone";

    private final GlobalSettings settings;

    @Inject
    public DuotoneImageFilter(GlobalSettings settings) {
        this.settings = Objects.requireNonNull(settings, "settings");
    }

    @Override
    public String filter(String content, Block parsed, BlockInstance block, RenderScope scope) {
        if (SettingsSnapshot.of(scope, settings).themeHasThemeJson()) {
            return content;
        }
        HtmlTagProcessor processor = new HtmlTagProcessor(content);
        if (!processor.nextTag(TagQuery.tag("div").withClassName("wp-block-image"))) {
            return content;
        }
        processor.setBookmark(WRAPPER);
        if (!processor.nextTag()) {
            return content;
        }
        String moved = null;
        for (String name : processor.classList()) {
            if (name.startsWith(PREFIX)) {
                moved = name;
                break;
            }
        }
        if (moved == null) {
            return content;
        }
        processor.removeClass(moved);
        processor.seek(WRAPPER);
        processor.addClass(moved);
        processor.releaseBookmark(WRAPPER);
        return processor.getUpdatedHtml();
    }
}
