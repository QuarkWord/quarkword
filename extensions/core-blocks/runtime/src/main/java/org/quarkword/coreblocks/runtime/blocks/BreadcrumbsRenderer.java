package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.lib.wpkses.Kses;

/**
 * {@code core/breadcrumbs}, as WordPress's render callback writes it: {@code <nav wrapper><ol>…</ol></nav>} over the
 * items {@link BreadcrumbItems} lists, without the last one when {@code showCurrentItem} is off; nothing when no item
 * is left.
 *
 * <ul>
 *   <li>Each item is {@code <li><a href="…">label</a></li>} when it has an address (escaped as {@code esc_url} escapes
 *       it), else {@code <li><span aria-current="page">label</span></li>}. A post's title goes through
 *       {@code wp_kses_post}; every other label is escaped.
 *   <li>The wrapper's extra attributes are {@code style="--separator: "…";"}, the {@code separator} (a slash by
 *       default) with each backslash and double quote escaped by a backslash, which the wrapper merges with the support
 *       styles and passes through {@code safecss_filter_attr} (a separator holding a backslash, a quote or another
 *       character safecss refuses loses its declaration), and {@code aria-label="Breadcrumbs"}. A separator the
 *       filter would split into a declaration of its own adds no style at all, where WordPress writes that
 *       declaration.
 * </ul>
 */
@ApplicationScoped
public class BreadcrumbsRenderer implements BlockRenderer {

    static final String NAME = "core/breadcrumbs";

    /** The start of the separator's declaration, up to the opening quote of its string. */
    private static final String SEPARATOR_START = "--separator: \"";

    private final BlockWrapper wrapper;
    private final BreadcrumbItems trail;
    private final Kses kses = Kses.wordPress();

    @Inject
    public BreadcrumbsRenderer(BlockWrapper wrapper, BreadcrumbItems trail) {
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
        this.trail = Objects.requireNonNull(trail, "trail");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        List<BreadcrumbItems.Item> items = new ArrayList<>(trail.items(context));
        JsonNode current = context.attributes().get("showCurrentItem");
        if (current != null && !current.isNull() && !PhpValues.truthy(current) && !items.isEmpty()) {
            items.remove(items.size() - 1);
        }
        if (items.isEmpty()) {
            return "";
        }
        JsonNode separatorValue = context.attributes().get("separator");
        String separator =
                separatorValue == null || separatorValue.isNull() ? "/" : PhpValues.phpString(separatorValue);
        String declaration = SEPARATOR_START + slashed(separator) + "\";";
        Map<String, Object> extra = new LinkedHashMap<>();
        // a separator safecss would turn into a declaration of its own adds no style, as one it drops adds none
        extra.put("style", confined(declaration) ? declaration : ";");
        extra.put("aria-label", "Breadcrumbs");
        StringBuilder html =
                new StringBuilder("<nav ").append(wrapper.attributes(extra)).append("><ol>");
        for (BreadcrumbItems.Item item : items) {
            String label = item.html() ? kses.post(item.label()) : Kses.escAttr(item.label());
            if (item.url().isPresent() && !item.url().get().isEmpty()) {
                html.append("<li><a href=\"")
                        .append(kses.escUrl(item.url().get()))
                        .append("\">")
                        .append(label)
                        .append("</a></li>");
            } else {
                html.append("<li><span aria-current=\"page\">").append(label).append("</span></li>");
            }
        }
        return html.append("</ol></nav>").toString();
    }

    /**
     * Whether all {@code safecss_filter_attr} keeps of {@code declaration} is the {@code --separator} declaration with
     * its text inside the separator's string (which may be cut short at a {@code ;}), or nothing. It is not when the
     * filter splits the escaped text at a {@code ;} and keeps a later piece on its own: {@code x";color:red;"} leaves
     * {@code color:red}, a declaration outside the string.
     */
    boolean confined(String declaration) {
        String kept = kses.safeCss(declaration);
        if (kept.isEmpty()) {
            return true;
        }
        if (!kept.startsWith(SEPARATOR_START)) {
            return false;
        }
        for (int i = SEPARATOR_START.length(); i < kept.length(); i++) {
            char c = kept.charAt(i);
            if (c == '\\') {
                i++;
            } else if (c == '"') {
                // the string's end, which must be the end of all that is kept
                return i == kept.length() - 1;
            }
        }
        return true;
    }

    /** PHP's {@code addcslashes(text, '\\"')}: a backslash before each backslash and double quote. */
    static String slashed(String text) {
        StringBuilder out = new StringBuilder(text.length() + 8);
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\\' || c == '"') {
                out.append('\\');
            }
            out.append(c);
        }
        return out.toString();
    }
}
