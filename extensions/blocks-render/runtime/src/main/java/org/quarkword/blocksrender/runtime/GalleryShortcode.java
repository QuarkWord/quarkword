package org.quarkword.blocksrender.runtime;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.blocksrender.RenderMedia.GalleryAttachment;
import org.quarkword.blocksrender.RenderMedia.GalleryQuery;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderPost;
import org.quarkword.lib.wpformatting.Formatting;
import org.quarkword.lib.wpformatting.Texturize;
import org.quarkword.lib.wpkses.Allowlist;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.lib.wpkses.KsesContext;
import org.quarkword.lib.wpshortcode.Shortcode;
import org.quarkword.lib.wpshortcode.ShortcodeAttributes;
import org.quarkword.posts.OrderKey;
import org.quarkword.posts.PostOrder;
import org.quarkword.posts.PostOrders;

/**
 * WordPress's {@code [gallery]} shortcode, {@code gallery_shortcode}: the image attachments of a post (by default the
 * current one), or those an {@code ids} or {@code include} list names, as linked thumbnails in rows of
 * {@code columns}. The request counts every gallery, even one that shows nothing, so each has its own
 * {@code gallery-N} id. Without HTML5 galleries in the theme the markup is WordPress's old definition-list form with
 * its inline style block and row breaks. A gallery of another post shows nothing unless that post is readable and,
 * when it has a password, the render context says the visitor gave it. Each image is written as inside
 * {@code the_content}, without loading attributes, which the content tags add afterwards. There are no
 * {@code post_gallery}, {@code use_default_gallery_style} and {@code gallery_style} filters, no feed form and no
 * right-to-left float.
 */
@ApplicationScoped
public class GalleryShortcode {

    private static final Kses KSES = Kses.wordPress();
    private static final Allowlist POST = KSES.allowedHtml(KsesContext.POST);

    /**
     * The orderby keys WordPress's query knows, with the key each sorts by; {@code null} for a key with no order here.
     */
    private final RenderMedia media;

    private final ThemeSupports theme;

    @Inject
    public GalleryShortcode(RenderMedia media, ThemeSupports theme) {
        this.media = Objects.requireNonNull(media, "media");
        this.theme = Objects.requireNonNull(theme, "theme");
    }

    /** The shortcode's markup in the current render scope, its captions through {@code texturize}. */
    public String render(Shortcode shortcode, Texturize texturize) {
        Objects.requireNonNull(shortcode, "shortcode");
        Objects.requireNonNull(texturize, "texturize");
        RenderScope scope = ScopeAccess.current();
        int instance = scope.nextGalleryInstance();
        Optional<RenderPost> post = scope.currentPost();
        boolean html5 = theme.has("html5", "gallery");
        ShortcodeAttributes attributes = shortcode.attributes();

        Map<String, String> defaults = new LinkedHashMap<>();
        defaults.put("order", "ASC");
        defaults.put("orderby", "menu_order ID");
        defaults.put("id", post.map(p -> Long.toString(p.id().value())).orElse("0"));
        defaults.put("itemtag", html5 ? "figure" : "dl");
        defaults.put("icontag", html5 ? "div" : "dt");
        defaults.put("captiontag", html5 ? "figcaption" : "dd");
        defaults.put("columns", "3");
        defaults.put("size", "thumbnail");
        defaults.put("include", "");
        defaults.put("exclude", "");
        defaults.put("link", "");
        Map<String, String> atts = new LinkedHashMap<>(attributes.withDefaults(defaults));
        String ids = attributes.get("ids").orElse(null);
        if (!ShortcodeValues.phpEmpty(ids)) {
            if (ShortcodeValues.phpEmpty(attributes.get("orderby").orElse(null))) {
                atts.put("orderby", "post__in");
            }
            atts.put("include", ids);
        }
        long id = ShortcodeValues.intval(atts.get("id"));

        GalleryQuery query;
        String include = atts.get("include");
        if (!ShortcodeValues.phpEmpty(include)) {
            List<Long> named = ShortcodeValues.idList(include);
            List<Long> found = new ArrayList<>();
            for (long value : named) {
                if (value > 0) {
                    found.add(value);
                }
            }
            if (!named.isEmpty() && found.isEmpty()) {
                return "";
            }
            query = new GalleryQuery(
                    Optional.of(found), 0, List.of(), order(atts.get("orderby"), atts.get("order")), false, false);
        } else {
            if (id < 0) {
                return "";
            }
            List<Long> excluded = new ArrayList<>();
            String exclude = atts.get("exclude");
            if (!ShortcodeValues.phpEmpty(exclude)) {
                for (long value : ShortcodeValues.idList(exclude)) {
                    if (value > 0) {
                        excluded.add(value);
                    }
                }
            }
            boolean current = post.isPresent() && post.get().id().value() == id;
            if (current && Players.REVISION.equals(post.get().type())) {
                // a revision has no attachments; its id is no post's (revisions are numbered apart)
                return "";
            }
            boolean check = id != 0 && !current;
            long parent = id;
            boolean given = check
                    && ShortcodeRendering.current()
                            .map(ctx -> ctx.passwordGiven(PostId.of(parent)))
                            .orElse(false);
            query = new GalleryQuery(
                    Optional.empty(), id, excluded, order(atts.get("orderby"), atts.get("order")), check, given);
        }
        List<GalleryAttachment> attachments = media.galleryAttachments(query);
        if (attachments.isEmpty()) {
            return "";
        }

        String itemtag = tag(atts.get("itemtag"), "dl");
        String captiontag = tag(atts.get("captiontag"), "dd");
        String icontag = tag(atts.get("icontag"), "dt");
        long columns = ShortcodeValues.intval(atts.get("columns"));
        long itemwidth = columns > 0 ? 100 / columns : 100;
        String selector = "gallery-" + instance;
        String size = atts.get("size");
        StringBuilder out = new StringBuilder();
        if (!html5) {
            out.append("\n\t\t<style>\n\t\t\t#")
                    .append(selector)
                    .append(" {\n\t\t\t\tmargin: auto;\n\t\t\t}\n\t\t\t#")
                    .append(selector)
                    .append(" .gallery-item {\n\t\t\t\tfloat: left;\n\t\t\t\tmargin-top: 10px;\n"
                            + "\t\t\t\ttext-align: center;\n"
                            + "\t\t\t\twidth: ")
                    .append(itemwidth)
                    .append("%;\n\t\t\t}\n\t\t\t#")
                    .append(selector)
                    .append(" img {\n\t\t\t\tborder: 2px solid #cfcfcf;\n\t\t\t}\n\t\t\t#")
                    .append(selector)
                    .append(" .gallery-caption {\n\t\t\t\tmargin-left: 0;\n\t\t\t}\n"
                            + "\t\t\t/* see gallery_shortcode() in wp-includes/media.php */\n\t\t</style>\n\t\t");
        }
        out.append("<div id='")
                .append(selector)
                .append("' class='gallery galleryid-")
                .append(id)
                .append(" gallery-columns-")
                .append(columns)
                .append(" gallery-size-")
                .append(ShortcodeValues.sanitizeHtmlClass(size))
                .append("'>");
        RenderMedia.ImageSize imageSize = new RenderMedia.Named(size);
        long i = 0;
        for (GalleryAttachment attachment : attachments) {
            String captionText = attachment.caption();
            boolean captioned = !ShortcodeValues.phpEmpty(Formatting.phpTrim(captionText));
            Map<String, String> attr =
                    captioned ? Map.of("aria-describedby", selector + "-" + attachment.id()) : Map.of();
            String image;
            String link = atts.get("link");
            if ("file".equals(link)) {
                image = link(attachment.fileUrl(), attachment, size, imageSize, attr);
            } else if ("none".equals(link)) {
                image = attachment.image(imageSize, attr);
            } else {
                image = link(attachment.pageLink(), attachment, size, imageSize, attr);
            }
            String orientation = attachment.width().isPresent()
                            && attachment.height().isPresent()
                    ? attachment.height().getAsInt() > attachment.width().getAsInt() ? "portrait" : "landscape"
                    : "";
            out.append('<').append(itemtag).append(" class='gallery-item'>");
            out.append("\n\t\t\t<")
                    .append(icontag)
                    .append(" class='gallery-icon ")
                    .append(orientation)
                    .append("'>\n\t\t\t\t")
                    .append(image)
                    .append("\n\t\t\t</")
                    .append(icontag)
                    .append('>');
            if (captioned) {
                out.append("\n\t\t\t\t<")
                        .append(captiontag)
                        .append(" class='wp-caption-text gallery-caption' id='")
                        .append(selector)
                        .append('-')
                        .append(attachment.id())
                        .append("'>\n\t\t\t\t")
                        .append(texturize.apply(captionText))
                        .append("\n\t\t\t\t</")
                        .append(captiontag)
                        .append('>');
            }
            out.append("</").append(itemtag).append('>');
            if (!html5 && columns > 0 && ++i % columns == 0) {
                out.append("<br style=\"clear: both\" />");
            }
        }
        if (!html5 && columns > 0 && i % columns != 0) {
            out.append("\n\t\t\t<br style='clear: both' />");
        }
        out.append("\n\t\t</div>\n");
        return out.toString();
    }

    /**
     * {@code wp_get_attachment_link}: a link to {@code url} around the image at {@code size} (none for an empty size
     * or {@code none}), the title when that is blank, the file's name when the title is blank too.
     */
    private static String link(
            String url,
            GalleryAttachment attachment,
            String size,
            RenderMedia.ImageSize imageSize,
            Map<String, String> attr) {
        String text = !ShortcodeValues.phpEmpty(size) && !"none".equals(size) ? attachment.image(imageSize, attr) : "";
        if (Formatting.phpTrim(text).isEmpty()) {
            text = attachment.title();
        }
        if (Formatting.phpTrim(text).isEmpty()) {
            text = Kses.escAttr(attachment.fileName());
        }
        return "<a href='" + KSES.escUrl(url) + "'>" + text + "</a>";
    }

    /** {@code tag_escape} of {@code value}, or {@code fallback} when that is no element of the post's allowed HTML. */
    private static String tag(String value, String fallback) {
        String escaped = ShortcodeValues.tagEscape(value);
        return !escaped.isEmpty() && POST.allows(escaped) ? escaped : fallback;
    }

    /**
     * The order of WordPress's attachment query for {@code orderby} and {@code order}, as {@link PostOrders#parse}
     * reads them for every query ({@code rand} at random, a list key ordering only with its list, {@code none}
     * nothing); rows that tie come by id, as WordPress's database gives them.
     */
    static List<PostOrder> order(String orderby, String order) {
        List<PostOrder> keys = new ArrayList<>();
        for (PostOrder key : PostOrders.parse(orderby, order)) {
            if (key.key() != OrderKey.NONE) {
                keys.add(key);
            }
        }
        keys.add(new PostOrder(OrderKey.ID, true));
        return keys;
    }
}
