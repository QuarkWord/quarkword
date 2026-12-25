package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.lib.wpkses.Kses;

/**
 * {@code core/navigation-overlay-close}, as WordPress's render callback writes it:
 * {@code <button wrapper type="button" aria-label="Close" >icon text</button>}.
 *
 * <ul>
 *   <li>The text is shown when {@code displayMode} is exactly {@code text} or {@code both}: {@code text} through
 *       {@code wp_kses_post} in its span, or {@code Close} when the text is empty as PHP reads it. The icon is shown
 *       unless the mode is exactly {@code text}, so any other mode is the icon alone.
 *   <li>Without the text the button is labelled {@code Close}, whatever {@code text} holds; with it the label's place
 *       stays empty, which leaves two spaces before the {@code >}.
 * </ul>
 */
@ApplicationScoped
public class NavigationOverlayCloseRenderer implements BlockRenderer {

    static final String NAME = "core/navigation-overlay-close";

    /** The close icon WordPress writes, as its run prints it. */
    static final String CLOSE_ICON = "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 24 24\" width=\"24\""
            + " height=\"24\" aria-hidden=\"true\" focusable=\"false\"><path d=\"M13 11.8l6.1-6.3-1.1-1-6.1"
            + " 6.2-6.1-6.2-1.1"
            + " 1 6.1 6.3-6.5 6.7 1.1 1 6.5-6.6 6.5 6.6 1.1-1z\" /></svg>";

    private final BlockWrapper wrapper;
    private final Kses kses = Kses.wordPress();

    @Inject
    public NavigationOverlayCloseRenderer(BlockWrapper wrapper) {
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        ObjectNode attributes = context.attributes();
        JsonNode mode = attributes.get("displayMode");
        String displayMode = mode != null && mode.isTextual() ? mode.textValue() : "";
        boolean showText = displayMode.equals("text") || displayMode.equals("both");
        boolean showIcon = !displayMode.equals("text");
        JsonNode text = attributes.get("text");
        StringBuilder out = new StringBuilder("<button ")
                .append(wrapper.attributes())
                .append(" type=\"button\" ")
                .append(showText ? "" : "aria-label=\"Close\"")
                .append(" >");
        if (showIcon) {
            out.append(CLOSE_ICON);
        }
        if (showText) {
            out.append("<span class=\"wp-block-navigation-overlay-close__text\">")
                    .append(PhpValues.truthy(text) ? kses.post(PhpValues.phpString(text)) : "Close")
                    .append("</span>");
        }
        return out.append("</button>").toString();
    }
}
