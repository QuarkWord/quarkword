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

/**
 * WordPress's {@code [gallery]} shortcode, {@code gallery_shortcode}: the image attachments of a post (by default the
 * current one), or those an {@code ids} or {@code include} list names, as linked thumbnails in rows of
 * {@code columns}. The request counts every gallery, even one that shows nothing, so each has its own
 * {@code gallery-N} id. Without HTML5 galleries in the theme the markup is WordPress's old definition-list form with
 * its inline style block and row breaks. A gallery of another post shows nothing unless that post is readable and,
 * when it has a password, the render context says the visitor gave it. Each image is written as inside {@code the_content}, without loading attributes, which the content tags
 * add afterwards. There are no {@code post_gallery}, {@code use_default_gallery_style} and {@code gallery_style}
 * filters, no feed form and no right-to-left float.
 */
@ApplicationScoped
public class GalleryShortcode {

    private static final Kses KSES = Kses.wordPress();
    private static final Allowlist POST = KSES.allowedHtml(KsesContext.POST);

    /** The orderby keys WordPress's query knows, with the key each sorts by; {@code null} for a key with no order here. */
    private static final Map<String, OrderKey> KEYS = keys();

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
                    Optional.of(found),
                    0,
                    List.of(),
                    order(atts.get("orderby"), atts.get("order"), !found.isEmpty()),
                    false,
                    false);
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
                    Optional.empty(), id, excluded, order(atts.get("orderby"), atts.get("order"), false), check, given);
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
                    .append(
                            " .gallery-item {\n\t\t\t\tfloat: left;\n\t\t\t\tmargin-top: 10px;\n\t\t\t\ttext-align: center;\n"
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
     * The order of WordPress's attachment query for {@code orderby} and {@code order}: {@code none} alone orders
     * nothing; {@code post__in} alone orders by the id list ({@code list}); {@code post__in} without one,
     * {@code post_parent__in} or {@code post_name__in} alone order by date ascending; otherwise the value is
     * URL-decoded ({@code +} and {@code %20} are spaces) and split on spaces into the keys WordPress knows
     * (case-sensitive, with their {@code post_} forms), each in the direction ({@code ASC} in any case, anything else
     * descending; {@code post__in} too, so descending reverses the list), unknown ones skipped, and by date when none
     * is known. Rows that tie come by id, as WordPress's database gives them.
     */
    static List<PostOrder> order(String orderby, String order, boolean list) {
        boolean ascending = asciiUpper(order).equals("ASC");
        List<PostOrder> keys = new ArrayList<>();
        if ("post__in".equals(orderby) && list) {
            keys.add(new PostOrder(OrderKey.POST_IN, true));
        } else if ("post__in".equals(orderby) || "post_parent__in".equals(orderby) || "post_name__in".equals(orderby)) {
            // a list key alone without its list: by date, ascending whatever the direction
            keys.add(new PostOrder(OrderKey.DATE, true));
        } else if (!"none".equals(orderby)) {
            boolean known = false;
            String decoded = urldecode(orderby);
            int n = decoded.length();
            int i = 0;
            while (i < n) {
                while (i < n && decoded.charAt(i) == ' ') {
                    i++;
                }
                int start = i;
                while (i < n && decoded.charAt(i) != ' ') {
                    i++;
                }
                if (i == start) {
                    continue;
                }
                String token = decoded.substring(start, i);
                if ("post__in".equals(token)) {
                    if (list) {
                        keys.add(new PostOrder(OrderKey.POST_IN, ascending));
                        known = true;
                    }
                } else if (KEYS.containsKey(token)) {
                    known = true;
                    OrderKey key = KEYS.get(token);
                    if (key != null) {
                        keys.add(new PostOrder(key, ascending));
                    }
                }
            }
            if (!known) {
                keys.add(new PostOrder(OrderKey.DATE, ascending));
            }
        }
        keys.add(new PostOrder(OrderKey.ID, true));
        return keys;
    }

    /**
     * PHP's {@code urldecode}: {@code +} is a space and {@code %} with two hex digits the byte they name (kept as the
     * character of that value, which no key holds); any other {@code %} stays.
     */
    static String urldecode(String text) {
        StringBuilder out = new StringBuilder(text.length());
        int n = text.length();
        for (int i = 0; i < n; i++) {
            char c = text.charAt(i);
            if (c == '+') {
                out.append(' ');
            } else if (c == '%' && i + 2 < n && hex(text.charAt(i + 1)) >= 0 && hex(text.charAt(i + 2)) >= 0) {
                out.append((char) (hex(text.charAt(i + 1)) * 16 + hex(text.charAt(i + 2))));
                i += 2;
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    private static int hex(char c) {
        if (c >= '0' && c <= '9') {
            return c - '0';
        }
        if (c >= 'a' && c <= 'f') {
            return c - 'a' + 10;
        }
        return c >= 'A' && c <= 'F' ? c - 'A' + 10 : -1;
    }

    private static String asciiUpper(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            out.append(c >= 'a' && c <= 'z' ? (char) (c - ('a' - 'A')) : c);
        }
        return out.toString();
    }

    private static Map<String, OrderKey> keys() {
        Map<String, OrderKey> keys = new LinkedHashMap<>();
        keys.put("ID", OrderKey.ID);
        keys.put("menu_order", OrderKey.MENU_ORDER);
        keys.put("comment_count", null);
        keys.put("rand", null);
        Map<String, OrderKey> named = new LinkedHashMap<>();
        named.put("author", OrderKey.AUTHOR);
        named.put("title", OrderKey.TITLE);
        named.put("name", OrderKey.NAME);
        named.put("type", OrderKey.TYPE);
        named.put("date", OrderKey.DATE);
        named.put("modified", OrderKey.MODIFIED);
        named.put("parent", OrderKey.PARENT);
        named.forEach((name, key) -> {
            keys.put(name, key);
            keys.put("post_" + name, key);
        });
        return keys;
    }
}
