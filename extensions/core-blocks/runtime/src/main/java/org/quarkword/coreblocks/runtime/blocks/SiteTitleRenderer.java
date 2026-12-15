package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteOptions;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.LinkBuilder;

/**
 * {@code core/site-title}, as WordPress's render callback writes it: {@code <tag wrapper>name</tag>}.
 *
 * <ul>
 *   <li>The name is the {@code blogname} option as stored. A name that is empty once PHP's {@code trim} has run (white
 *       space and NULs only) writes nothing; otherwise the name is printed whole, white space included, through
 *       {@code esc_html}, which leaves the character references the option's save filter wrote as they are.
 *   <li>The tag is {@code p} for the JSON integer {@code level} 0, {@code h1} to {@code h6} for a level PHP's
 *       {@code (int)} reads as 1 to 6 ({@code "3.7"}, {@code 2.9}, {@code "+4"}), and the default {@code h1} for
 *       anything else, where WordPress writes the tag it gets ({@code h7}, {@code h-1}, {@code h10} for {@code "1e1"},
 *       {@code h0} for {@code "0"}, {@code 0.0} and {@code 1e400}).
 *   <li>With a truthy {@code isLink} the name is wrapped as
 *       {@code <a href="H" target="T" rel="home" aria-current="page">}: {@code H} the escaped home address,
 *       {@code T} the attribute-escaped {@code linkTarget}, or {@code _self} when it is empty as PHP reads it, and
 *       {@code aria-current} only when {@link HomeLinks#current} holds.
 *   <li>The wrapper's extra classes are {@code has-text-align-<textAlign>} for a legacy {@code textAlign} that is not
 *       empty as PHP reads it ({@code Array} for a list, as PHP's conversion writes it), and {@code has-link-color}
 *       when {@code style.elements.link.color.text} is set.
 * </ul>
 */
@ApplicationScoped
public class SiteTitleRenderer implements BlockRenderer {

    static final String NAME = "core/site-title";

    private final BlockRenders renders;
    private final BlockWrapper wrapper;
    private final LinkBuilder links;
    private final SiteContext site;
    private final Kses kses = Kses.wordPress();

    @Inject
    public SiteTitleRenderer(BlockRenders renders, BlockWrapper wrapper, LinkBuilder links, SiteContext site) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
        this.links = Objects.requireNonNull(links, "links");
        this.site = Objects.requireNonNull(site, "site");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        SiteOptions options = site.options();
        String name = options.get("blogname").map(PhpValues::phpString).orElse("");
        if (PhpValues.trim(name).isEmpty()) {
            return "";
        }
        ObjectNode attributes = context.attributes();
        String text = Kses.escAttr(name);
        if (PhpValues.truthy(attributes.get("isLink"))) {
            JsonNode target = attributes.get("linkTarget");
            text = "<a href=\"" + kses.escUrl(links.home()) + "\" target=\""
                    + Kses.escAttr(PhpValues.truthy(target) ? PhpValues.phpString(target) : "_self")
                    + "\" rel=\"home\""
                    + (HomeLinks.current(renders.scope(), options) ? " aria-current=\"page\"" : "")
                    + ">" + text + "</a>";
        }
        StringBuilder classes = new StringBuilder(textAlignClass(attributes));
        if (PostTitleRenderer.linkColour(attributes.get("style"))) {
            if (!classes.isEmpty()) {
                classes.append(' ');
            }
            classes.append("has-link-color");
        }
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("class", classes.toString());
        String tag = tag(attributes.get("level"), "h1");
        return "<" + tag + " " + wrapper.attributes(extra) + ">" + text + "</" + tag + ">";
    }

    /**
     * The tag of a site title or tagline for a prepared {@code level}: {@code p} for the JSON integer 0, {@code h<n>}
     * when PHP's {@code (int)} of the level is 1 to 6, else {@code fallback}, where WordPress writes the tag it gets.
     */
    static String tag(JsonNode level, String fallback) {
        if (PhpValues.isInt(level) && level.longValue() == 0) {
            return "p";
        }
        if (level == null || level.isNull()) {
            return fallback;
        }
        long n = PhpValues.toLong(level);
        return n >= 1 && n <= 6 ? "h" + n : fallback;
    }

    /** {@code has-text-align-<textAlign>} for a legacy {@code textAlign} not empty as PHP reads it, else {@code ""}. */
    static String textAlignClass(ObjectNode attributes) {
        JsonNode textAlign = attributes.get("textAlign");
        return PhpValues.truthy(textAlign) ? "has-text-align-" + PhpValues.phpString(textAlign) : "";
    }
}
