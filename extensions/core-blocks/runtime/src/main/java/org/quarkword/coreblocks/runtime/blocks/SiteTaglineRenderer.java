package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.core.SiteContext;

/**
 * {@code core/site-tagline}, as WordPress's render callback writes it: {@code <tag wrapper>tagline</tag>}.
 *
 * <ul>
 *   <li>The tagline is the {@code blogdescription} option, printed as stored and not escaped: the option's save
 *       filter escapes what is written through it, and a value written around it (straight into the database) is
 *       printed as it is, markup included. An empty tagline or {@code "0"} writes nothing; white space alone is
 *       written.
 *   <li>The tag is {@code p} for the JSON integer {@code level} 0 (the default), {@code h1} to {@code h6} for a level
 *       PHP's {@code (int)} reads as 1 to 6, and {@code p} for anything else, where WordPress writes the tag it gets
 *       ({@code h7}, {@code h-1}, {@code h10} for {@code "1e1"}, {@code h0} for {@code "0"}, {@code 0.0} and
 *       {@code 1e400}).
 *   <li>The wrapper's extra class is {@code has-text-align-<textAlign>} for a legacy {@code textAlign} that is not
 *       empty as PHP reads it.
 * </ul>
 */
@ApplicationScoped
public class SiteTaglineRenderer implements BlockRenderer {

    static final String NAME = "core/site-tagline";

    private final BlockWrapper wrapper;
    private final SiteContext site;

    @Inject
    public SiteTaglineRenderer(BlockWrapper wrapper, SiteContext site) {
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
        this.site = Objects.requireNonNull(site, "site");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        String tagline =
                site.options().get("blogdescription").map(PhpValues::phpString).orElse("");
        if (tagline.isEmpty() || tagline.equals("0")) {
            return "";
        }
        ObjectNode attributes = context.attributes();
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("class", SiteTitleRenderer.textAlignClass(attributes));
        String tag = SiteTitleRenderer.tag(attributes.get("level"), "p");
        return "<" + tag + " " + wrapper.attributes(extra) + ">" + tagline + "</" + tag + ">";
    }
}
