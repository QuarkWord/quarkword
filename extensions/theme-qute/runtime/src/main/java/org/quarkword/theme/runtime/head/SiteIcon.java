package org.quarkword.theme.runtime.head;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Optional;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.core.SiteContext;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.theme.HeadContributor;
import org.quarkword.theme.PageContext;
import org.quarkword.theme.PagePosition;

/**
 * WordPress's site icon tags ({@code wp_site_icon}) at priority 99. The {@code site_icon} option, read as PHP's
 * {@code (int)} reads it, names an attachment of the current site; when that attachment has an image at full size,
 * four lines print, each URL the attachment's image for a square box of that many pixels as
 * {@code wp_get_attachment_image_url} picks it (the full file when no smaller one fits), escaped as {@code esc_url}
 * escapes it:
 *
 * <pre>
 * &lt;link rel="icon" href="{32}" sizes="32x32" /&gt;
 * &lt;link rel="icon" href="{192}" sizes="192x192" /&gt;
 * &lt;link rel="apple-touch-icon" href="{180}" /&gt;
 * &lt;meta name="msapplication-TileImage" content="{270}" /&gt;
 * </pre>
 *
 * Nothing prints without an icon, for an id of no attachment of the site (a deleted one, a page, another site's), or
 * for an attachment without an image (a PDF without a preview).
 */
@ApplicationScoped
public class SiteIcon implements HeadContributor {

    static final PagePosition POSITION = new PagePosition(99, 0);

    @Inject
    SiteContext site;

    @Inject
    RenderMedia media;

    @Override
    public PagePosition position(PageContext page) {
        return POSITION;
    }

    @Override
    public String head(PageContext page) {
        long id = site.options().integer("site_icon", 0);
        if (id <= 0 || media.imageSrc(id, new RenderMedia.Named("full")).isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        url(id, 32)
                .ifPresent(url ->
                        out.append("<link rel=\"icon\" href=\"").append(url).append("\" sizes=\"32x32\" />\n"));
        url(id, 192)
                .ifPresent(url ->
                        out.append("<link rel=\"icon\" href=\"").append(url).append("\" sizes=\"192x192\" />\n"));
        url(id, 180)
                .ifPresent(url -> out.append("<link rel=\"apple-touch-icon\" href=\"")
                        .append(url)
                        .append("\" />\n"));
        url(id, 270)
                .ifPresent(url -> out.append("<meta name=\"msapplication-TileImage\" content=\"")
                        .append(url)
                        .append("\" />\n"));
        return out.toString();
    }

    /** {@code get_site_icon_url(size)}, escaped: the image for a box of {@code size} by {@code size} pixels. */
    private Optional<String> url(long id, int size) {
        return media.imageSrc(id, new RenderMedia.Box(size, size))
                .map(RenderMedia.ImageSource::url)
                .filter(url -> !url.isEmpty())
                .map(url -> Kses.wordPress().escUrl(url));
    }
}
