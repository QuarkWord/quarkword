package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.blocksrender.RenderMedia.AttachmentView;
import org.quarkword.blocksrender.RenderMedia.ImageSource;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.blocksrender.runtime.LoadingOptimization;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteOptions;
import org.quarkword.core.theme.ThemeMods;
import org.quarkword.lib.wpformatting.Formatting;
import org.quarkword.lib.wpformatting.Texturize;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.posts.LinkBuilder;

/**
 * {@code core/site-logo}, as WordPress's render callback writes it around {@code get_custom_logo()}:
 * {@code <div wrapper><a href="HOME/" class="custom-logo-link" rel="home"><img ... /></a></div>}.
 *
 * <ul>
 *   <li>The logo is the attachment the {@code custom_logo} theme mod names ({@link ThemeMods#get(String)}): the
 *       {@code site_logo} option whenever that option exists, whatever it holds ({@code ""} included), else the mod
 *       stored for the active theme. The value names one when PHP reads it as true and it is an integer, a float or a
 *       numeric text ({@code is_numeric}: white space around it, a sign, a fraction or an exponent allowed), whose PHP
 *       {@code (int)} is above 0: {@code " 7"}, {@code "7.9"} and {@code "7e0"} name attachment 7; {@code "7abc"},
 *       {@code "-7"}, {@code "0x7"}, {@code true}, a list and an object name none. The logo is a site setting, not a
 *       post, so no viewer check applies: an attachment of the current site shows whoever asks, as in WordPress.
 *   <li>Nothing is written, and no style is queued, when the mod names nothing, or names an attachment that does not
 *       exist on the site, is not an image (its type is not {@code image/...}: a PDF, even with a preview) or has no
 *       image file.
 *   <li>The image is {@code wp_get_attachment_image(id, 'full')} with the attributes {@code get_custom_logo} gives:
 *       {@code width} and {@code height} (each left out when 0), {@code src}, {@code class="custom-logo"},
 *       {@code alt}, the loading attributes of the {@code wp_get_attachment_image} context with {@code loading} set
 *       to false (so the image counts as in the viewport, takes the request's one high-priority slot when it is large
 *       enough, and is never lazy or counted; decided on the dimensions before {@code absint}, as WordPress passes
 *       them), and the srcset and sizes of the shown dimensions.
 *   <li>The {@code alt} is {@code ""} when the logo is unlinked on the home page; else the site name as
 *       {@code get_bloginfo('name', 'display')} writes it (texturized, characters converted, escaped) when the
 *       attachment's alternative text is empty as PHP reads it ({@code ""} or {@code "0"}); else that text with its
 *       tags stripped and trimmed.
 *   <li>A {@code width} that is not empty as PHP reads it rescales the shown file: the width is the value and the
 *       height PHP's {@code (int)} of the value divided by the file's width-to-height ratio, both in floating point;
 *       each is written as WordPress's {@code absint} leaves it ({@code -120} writes 120; a width whose {@code (int)} is
 *       the least 64-bit integer stays negative). A file without stored dimensions is not rescaled.
 *   <li>The link is {@code <a href="home_url('/')" class="custom-logo-link" rel="home">}, with
 *       {@code aria-current="page"} when {@link HomeLinks#current} holds. When the theme's {@code custom-logo}
 *       setting {@code unlink-homepage-logo} is true as PHP reads it ({@code ThemeSupports.support("custom-logo",
 *       "unlink-homepage-logo")}), the unpaged front page writes {@code <span class="custom-logo-link">} instead.
 *       A falsy {@code isLink} writes the image without the link, except when the image holds a line feed (in its
 *       alternative text), where WordPress's removal pattern fails and the link stays, {@code aria-current} included
 *       and the new-tab attributes left out (a span stays); a {@code linkTarget} of exactly
 *       {@code _blank} gives the link {@code aria-label="(Home link, opens in a new tab)" target="_blank"} before its
 *       {@code href}.
 *   <li>The wrapper has the class {@code is-default-size} when {@code width} is empty as PHP reads it.
 * </ul>
 */
@ApplicationScoped
public class SiteLogoRenderer implements BlockRenderer {

    static final String NAME = "core/site-logo";

    /** WordPress's loading context for {@code wp_get_attachment_image}. */
    static final String LOADING_CONTEXT = "wp_get_attachment_image";

    private static final RenderMedia.Named FULL = new RenderMedia.Named("full");

    private static final Texturize TEXTURIZE = Texturize.wordPress();

    private final BlockRenders renders;
    private final BlockWrapper wrapper;
    private final RenderMedia media;
    private final LoadingOptimization loading;
    private final ThemeSupports theme;
    private final LinkBuilder links;
    private final SiteContext site;
    private final ThemeMods mods;
    private final Kses kses = Kses.wordPress();

    @Inject
    public SiteLogoRenderer(
            BlockRenders renders,
            BlockWrapper wrapper,
            RenderMedia media,
            LoadingOptimization loading,
            ThemeSupports theme,
            LinkBuilder links,
            SiteContext site,
            ThemeMods mods) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
        this.media = Objects.requireNonNull(media, "media");
        this.loading = Objects.requireNonNull(loading, "loading");
        this.theme = Objects.requireNonNull(theme, "theme");
        this.links = Objects.requireNonNull(links, "links");
        this.site = Objects.requireNonNull(site, "site");
        this.mods = Objects.requireNonNull(mods, "mods");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        SiteOptions options = site.options();
        long id = logoId(mods.get("custom_logo").orElse(null));
        if (id <= 0) {
            return "";
        }
        Optional<AttachmentView> view = media.attachment(id);
        if (view.isEmpty() || !view.get().mimeType().startsWith("image/")) {
            return "";
        }
        Optional<ImageSource> shown = media.imageSrc(id, FULL);
        if (shown.isEmpty()) {
            return "";
        }
        RenderScope scope = renders.scope();
        ObjectNode attributes = context.attributes();
        JsonNode width = attributes.get("width");
        boolean rescaled = PhpValues.truthy(width);
        boolean unlinked = PhpValues.truthy(
                        theme.support("custom-logo", "unlink-homepage-logo").orElse(null))
                && unpagedFrontPage(scope);
        String img = image(view.get(), shown.get(), rescaled ? width : null, alt(view.get(), unlinked, options), scope);
        String html;
        if (unlinked) {
            html = "<span class=\"custom-logo-link\">" + img + "</span>";
        } else if (!PhpValues.truthy(attributes.get("isLink"))) {
            // WordPress removes the link with a pattern whose "." stops at a line feed, so an image holding one (in its
            // alternative text) keeps the link
            html = img.indexOf('\n') < 0 ? img : link(img, false, scope, options);
        } else {
            JsonNode target = attributes.get("linkTarget");
            boolean blank =
                    target != null && target.isTextual() && target.textValue().equals("_blank");
            html = link(img, blank, scope, options);
        }
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("class", rescaled ? "" : "is-default-size");
        return "<div " + wrapper.attributes(extra) + ">" + html + "</div>";
    }

    /** The home link around {@code img}, with the new-tab label and target before the address when {@code blank}. */
    private String link(String img, boolean blank, RenderScope scope, SiteOptions options) {
        return "<a "
                + (blank ? "aria-label=\"(Home link, opens in a new tab)\" target=\"_blank\" " : "")
                + "href=\"" + kses.escUrl(links.home() + "/") + "\" class=\"custom-logo-link\" rel=\"home\""
                + (HomeLinks.current(scope, options) ? " aria-current=\"page\"" : "")
                + ">" + img + "</a>";
    }

    /**
     * The attachment id the {@code custom_logo} theme mod names, as WordPress reads it: a value PHP reads as true that
     * is a number or a numeric text, by its PHP {@code (int)}; 0 for anything else.
     */
    static long logoId(JsonNode value) {
        if (!PhpValues.truthy(value)) {
            return 0;
        }
        if (value.isNumber()
                || (value.isTextual() && org.quarkword.core.runtime.PhpValues.isNumeric(value.textValue()))) {
            return PhpValues.toLong(value);
        }
        return 0;
    }

    /** Whether the request shows the front page and is not paged; false without a main query. */
    private static boolean unpagedFrontPage(RenderScope scope) {
        Optional<MainQuery> query = scope.mainQuery();
        return query.isPresent()
                && query.get().is("is_front_page")
                && !query.get().is("is_paged");
    }

    /** The logo's alternative text, before the attribute escaping. */
    private static String alt(AttachmentView view, boolean unlinked, SiteOptions options) {
        if (unlinked) {
            return "";
        }
        String stored = view.alt();
        if (stored.isEmpty() || stored.equals("0")) {
            String name = options.get("blogname").map(PhpValues::phpString).orElse("");
            return Kses.escAttr(Formatting.convertChars(TEXTURIZE.apply(name)));
        }
        return Formatting.phpTrim(Kses.stripTags(stored));
    }

    /**
     * The {@code <img>} tag: the shown file at its own dimensions, or rescaled to {@code width} when given, with the
     * loading attributes, and the srcset and sizes of the written dimensions.
     */
    private String image(AttachmentView view, ImageSource shown, JsonNode width, String alt, RenderScope scope) {
        long w = shown.width();
        long h = shown.height();
        if (width != null && w != 0 && h != 0) {
            double value = width.isTextual() ? PhpValues.toDouble(width.textValue()) : width.doubleValue();
            h = org.quarkword.core.runtime.PhpValues.doubleToLong(value / ((double) w / (double) h));
            w = PhpValues.toLong(width);
        }
        // the loading attributes are decided on the dimensions before absint, as WordPress passes them
        Map<String, String> input = new LinkedHashMap<>();
        input.put("width", Long.toString(w));
        input.put("height", Long.toString(h));
        input.put("loading", "");
        w = absint(w);
        h = absint(h);
        Map<String, String> loadingAttributes = loading.attributes("img", input, LOADING_CONTEXT, scope.inTheLoop());
        StringBuilder out = new StringBuilder("<img");
        if (w != 0) {
            out.append(" width=\"").append(w).append('"');
        }
        if (h != 0) {
            out.append(" height=\"").append(h).append('"');
        }
        attribute(out, "src", shown.url());
        attribute(out, "class", "custom-logo");
        attribute(out, "alt", alt);
        loadingAttributes.forEach((name, value) -> attribute(out, name, value));
        Optional<String> srcset = view.srcset(shown.url(), w, h);
        Optional<String> sizes = view.sizesFor(w);
        if (srcset.isPresent() && sizes.isPresent()) {
            attribute(out, "srcset", srcset.get());
            attribute(out, "sizes", sizes.get());
        }
        return out.append(" />").toString();
    }

    /**
     * WordPress's {@code absint} as an image dimension is then written: the absolute value, except that the least
     * 64-bit integer, whose absolute value PHP holds as a float, is written back as itself.
     */
    private static long absint(long value) {
        return value == Long.MIN_VALUE ? value : Math.abs(value);
    }

    private static void attribute(StringBuilder out, String name, String value) {
        out.append(' ').append(name).append("=\"").append(Kses.escAttr(value)).append('"');
    }
}
