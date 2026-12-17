package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.blocksrender.TemplatePartFiles;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.posts.Posts;
import org.quarkword.taxonomy.Terms;

/**
 * {@code core/template-part}, as WordPress's render callback writes it: {@code <tag wrapper>content</tag>}.
 *
 * <ul>
 *   <li>The block needs a {@code slug} text (any other value writes nothing; {@code ""} names no part). Its
 *       {@code theme} must be the active stylesheet, exactly: an absent theme, and one that is no text, is the active
 *       stylesheet; any other text, {@code ""} included, writes nothing. The {@code area} attribute is not read.
 *   <li>The part is the newest published {@code wp_template_part} whose {@code wp_theme} term is named as that theme
 *       (ignoring case, whatever the term's slug) and whose slug is the {@code slug} once sanitized as a slug from a URL ({@code ../header}, {@code HEADER} and {@code " header "} name
 *       {@code header}), else the theme's file part ({@link TemplatePartFiles}, empty until a theme engine reads
 *       theme files); a draft, pending, private or trashed part is never used, whoever views. No part writes
 *       nothing.
 *   <li>The block is guarded for the request by {@code theme//slug}, with the slug as written, held only while the
 *       part's blocks render: while a part renders, a template-part block nested in it with the same key writes
 *       nothing, so a part holding itself, or a ring of parts, shows each once. The guarded copy writes {@code ""};
 *       WordPress prints a message there only on a debug install that displays errors. Past the request's render
 *       budget ({@link BlockRenders#withinRenderBudget}, blocks-render D11) the block writes nothing, wrapper and all.
 *   <li>The content goes through WordPress's block content filters ({@code shortcode_unautop}, {@code do_shortcode},
 *       {@code do_blocks}, {@code wptexturize}, {@code convert_smilies}, the content tags in the
 *       {@code template_part_<area>} context, {@code autoembed}; no {@code wpautop}), and every {@code ]]>} becomes
 *       {@code ]]&gt;}.
 *   <li>The area is the part's: {@code header}, {@code footer} or {@code navigation-overlay}, anything else
 *       {@code uncategorized}. The tag is the {@code tagName} when it is not empty as PHP reads it and WordPress's
 *       {@code tag_escape} leaves it unchanged ({@code section}, {@code script}, {@code my-tag:x_1}; not {@code H2}
 *       or {@code h<1}), else the area's: {@code header}, {@code footer}, or {@code div}. The tag name comes from the
 *       saved block, which only an editor of the theme's templates writes, and is mirrored as WordPress mirrors it:
 *       {@code script} gives a {@code <script>} element.
 * </ul>
 */
@ApplicationScoped
public class TemplatePartRenderer implements BlockRenderer {

    static final String NAME = "core/template-part";

    /** The guard kind of the request's seen template parts. */
    static final String GUARD = "template-part";

    private final BlockWrapper wrapper;
    private final RenderChains chains;
    private final ThemeSupports theme;
    private final TemplateParts.Sources sources;
    private final BlockRenders renders;

    @Inject
    public TemplatePartRenderer(
            BlockWrapper wrapper,
            RenderChains chains,
            ThemeSupports theme,
            BlockRenders renders,
            Posts posts,
            Terms terms,
            TemplatePartFiles files) {
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
        this.chains = Objects.requireNonNull(chains, "chains");
        this.theme = Objects.requireNonNull(theme, "theme");
        this.sources = new TemplateParts.Sources(posts, terms, files, renders);
        this.renders = renders;
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        JsonNode slug = context.attributes().get("slug");
        if (slug == null || !slug.isTextual()) {
            return "";
        }
        String stylesheet = theme.stylesheet();
        JsonNode given = context.attributes().get("theme");
        String partTheme = given != null && given.isTextual() ? given.textValue() : stylesheet;
        if (!partTheme.equals(stylesheet) || !renders.withinRenderBudget()) {
            return "";
        }
        Optional<TemplateParts.Part> part = TemplateParts.find(partTheme, slug.textValue(), sources);
        if (part.isEmpty()) {
            return "";
        }
        String area = TemplateParts.knownArea(part.get().area());
        Optional<String> content = chains.blockContentFilters(
                part.get().content(), "template_part_" + area, GUARD, partTheme + "//" + slug.textValue());
        if (content.isEmpty()) {
            return "";
        }
        String tag = tag(context.attributes().get("tagName"), area);
        return "<" + tag + " " + wrapper.attributes() + ">" + content.get().replace("]]>", "]]&gt;") + "</" + tag + ">";
    }

    /** The {@code tagName} when PHP reads it as not empty and {@code tag_escape} keeps it, else the area's tag. */
    private static String tag(JsonNode tagName, String area) {
        if (tagName != null && tagName.isTextual() && PhpValues.truthy(tagName)) {
            String name = tagName.textValue();
            if (TemplateParts.tagEscape(name).equals(name)) {
                return name;
            }
        }
        return TemplateParts.areaTag(area);
    }
}
