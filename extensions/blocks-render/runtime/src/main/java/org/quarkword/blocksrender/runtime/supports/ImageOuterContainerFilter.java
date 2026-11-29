package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Objects;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.blocksrender.ForBlock;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wphtml.HtmlTagProcessor;

/**
 * WordPress's {@code wp_restore_image_outer_container} ({@code render_block_core/image}): for a theme without a
 * theme.json, an image whose first {@code figure} has the class {@code wp-block-image} and one of {@code alignleft},
 * {@code aligncenter} and {@code alignright} is wrapped in {@code <div class="wp-block-image <className>">} (the
 * {@code className} attribute when it is text). The wrapper's classes, split as HTML splits a class attribute, are
 * taken off the figure; the rest of the markup moves into the wrapper with it.
 */
@ApplicationScoped
@ForBlock("core/image")
@Priority(SupportOrder.IMAGE_RESTORE_LAYOUT)
public class ImageOuterContainerFilter implements BlockOutputFilter {

    private static final String IMAGE = "wp-block-image";
    private static final List<String> ALIGNMENTS = List.of("alignleft", "aligncenter", "alignright");

    private final GlobalSettings settings;

    @Inject
    public ImageOuterContainerFilter(GlobalSettings settings) {
        this.settings = Objects.requireNonNull(settings, "settings");
    }

    @Override
    public String filter(String content, Block parsed, BlockInstance block, RenderScope scope) {
        if (SettingsSnapshot.of(scope, settings).themeHasThemeJson()) {
            return content;
        }
        HtmlTagProcessor figure = new HtmlTagProcessor(content);
        if (!figure.nextTag("figure") || !figure.hasClass(IMAGE)) {
            return content;
        }
        boolean aligned = false;
        for (String alignment : ALIGNMENTS) {
            aligned |= figure.hasClass(alignment);
        }
        if (!aligned) {
            return content;
        }
        JsonNode className = parsed.attributes().get("className");
        HtmlTagProcessor wrapper = new HtmlTagProcessor("<div>");
        wrapper.nextTag();
        wrapper.setAttribute(
                "class", className != null && className.isTextual() ? IMAGE + " " + className.textValue() : IMAGE);
        figure.removeClass(IMAGE);
        for (String name : wrapper.classList()) {
            figure.removeClass(name);
        }
        return wrapper.getUpdatedHtml() + figure.getUpdatedHtml() + "</div>";
    }
}
