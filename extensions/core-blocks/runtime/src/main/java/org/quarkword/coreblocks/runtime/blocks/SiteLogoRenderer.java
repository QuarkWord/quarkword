package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.UnaryOperator;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.CustomLogo;
import org.quarkword.blocksrender.supports.BlockWrapper;

/**
 * {@code core/site-logo}, as WordPress's render callback writes it around {@code get_custom_logo()}:
 * {@code <div wrapper><a href="HOME/" class="custom-logo-link" rel="home"><img ... /></a></div>}. The logo, its image,
 * its link and its span on the home page are blocks-render's {@link CustomLogo}; the block adds:
 *
 * <ul>
 *   <li>Nothing is written, and no style is queued, when there is no logo.
 *   <li>A {@code width} that is not empty as PHP reads it rescales the shown file: the width is the value and the
 *       height PHP's {@code (int)} of the value divided by the file's width-to-height ratio, both in floating point;
 *       each is written as WordPress's {@code absint} leaves it ({@code -120} writes 120; a width whose {@code (int)}
 *       is the least 64-bit integer stays negative). A file without stored dimensions is not rescaled.
 *   <li>A falsy {@code isLink} writes the image without the link, except when the image holds a line feed (in its
 *       alternative text), where WordPress's removal pattern fails and the link stays, {@code aria-current} included
 *       and the new-tab attributes left out (a span on the home page stays); a {@code linkTarget} of exactly
 *       {@code _blank} gives the link {@code aria-label="(Home link, opens in a new tab)" target="_blank"} before its
 *       {@code href}.
 *   <li>The wrapper has the class {@code is-default-size} when {@code width} is empty as PHP reads it.
 * </ul>
 */
@ApplicationScoped
public class SiteLogoRenderer implements BlockRenderer {

    static final String NAME = "core/site-logo";

    private final BlockWrapper wrapper;
    private final CustomLogo logo;

    @Inject
    public SiteLogoRenderer(BlockWrapper wrapper, CustomLogo logo) {
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
        this.logo = Objects.requireNonNull(logo, "logo");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        ObjectNode attributes = context.attributes();
        JsonNode width = attributes.get("width");
        boolean rescaled = PhpValues.truthy(width);
        Optional<CustomLogo.Logo> found = logo.logo(rescaled ? size -> rescale(size, width) : UnaryOperator.identity());
        if (found.isEmpty()) {
            return "";
        }
        CustomLogo.Logo shown = found.get();
        String html;
        if (shown.unlinked()) {
            html = shown.html();
        } else if (!PhpValues.truthy(attributes.get("isLink"))) {
            // WordPress removes the link with a pattern whose "." stops at a line feed, so an image holding one (in its
            // alternative text) keeps the link
            html = shown.image().indexOf('\n') < 0 ? shown.image() : shown.link("");
        } else {
            JsonNode target = attributes.get("linkTarget");
            boolean blank =
                    target != null && target.isTextual() && target.textValue().equals("_blank");
            html = shown.link(blank ? "aria-label=\"(Home link, opens in a new tab)\" target=\"_blank\" " : "");
        }
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("class", rescaled ? "" : "is-default-size");
        return "<div " + wrapper.attributes(extra) + ">" + html + "</div>";
    }

    /**
     * The block's width filter: the shown file rescaled to {@code width}, the height PHP's {@code (int)} of the width
     * divided by the file's width-to-height ratio; a file without stored dimensions keeps its own.
     */
    private static CustomLogo.Size rescale(CustomLogo.Size shown, JsonNode width) {
        long w = shown.width();
        long h = shown.height();
        if (w == 0 || h == 0) {
            return shown;
        }
        double value = width.isTextual() ? PhpValues.toDouble(width.textValue()) : width.doubleValue();
        return new CustomLogo.Size(
                PhpValues.toLong(width),
                org.quarkword.core.runtime.PhpValues.doubleToLong(value / ((double) w / (double) h)));
    }
}
