package org.quarkword.blocksrender.runtime;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.lib.wpformatting.Formatting;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.lib.wpshortcode.Shortcode;
import org.quarkword.lib.wpshortcode.ShortcodeContext;

/**
 * WordPress's {@code [caption]} (and {@code [wp_caption]}) shortcode, {@code img_caption_shortcode}: an image with its
 * caption, in a {@code <figure>} with a {@code <figcaption>} when the theme declares HTML5 captions, else in a
 * {@code <div>} whose images point at the caption paragraph. Without a {@code caption} attribute the caption is the
 * text after the first image (and its link) in the content, and whatever came before that image is dropped; a
 * {@code caption} attribute holding {@code <} keeps only the post's allowed HTML. A width below 1 or an empty caption
 * gives the image part alone, its shortcodes unexpanded. Figure and caption ids are unique per request and prefix.
 * There are no {@code img_caption_shortcode} and {@code img_caption_shortcode_width} filters.
 */
@ApplicationScoped
public class CaptionShortcode {

    private static final Kses KSES = Kses.wordPress();

    private final ThemeSupports theme;

    @Inject
    public CaptionShortcode(ThemeSupports theme) {
        this.theme = Objects.requireNonNull(theme, "theme");
    }

    /** The shortcode's markup, rendered in the current render scope. */
    public String render(Shortcode shortcode, ShortcodeContext context) {
        Objects.requireNonNull(shortcode, "shortcode");
        Objects.requireNonNull(context, "context");
        String content = shortcode.content();
        Optional<String> given = shortcode.attributes().get("caption");
        String caption = null;
        if (given.isEmpty()) {
            int[] image = imagePart(content);
            if (image != null) {
                caption = Formatting.phpTrim(content.substring(image[1]));
                content = content.substring(image[0], image[1]);
            }
        } else {
            caption = given.get().indexOf('<') >= 0 ? KSES.post(given.get()) : given.get();
        }
        Map<String, String> defaults = new LinkedHashMap<>();
        defaults.put("id", "");
        defaults.put("caption_id", "");
        defaults.put("align", "alignnone");
        defaults.put("width", "");
        defaults.put("caption", "");
        defaults.put("class", "");
        Map<String, String> atts = new LinkedHashMap<>(shortcode.attributes().withDefaults(defaults));
        if (caption != null) {
            atts.put("caption", caption);
        }
        caption = atts.get("caption");
        long width = ShortcodeValues.intval(atts.get("width"));
        if (width < 1 || ShortcodeValues.phpEmpty(caption)) {
            return content;
        }
        RenderScope scope = ScopeAccess.current();
        String idAttr = "";
        String id = atts.get("id");
        if (!ShortcodeValues.phpEmpty(id)) {
            id = unique(scope, ShortcodeValues.sanitizeHtmlClass(id));
            idAttr = "id=\"" + Kses.escAttr(id) + "\" ";
        }
        String captionId = atts.get("caption_id");
        if (!ShortcodeValues.phpEmpty(captionId)) {
            captionId = unique(scope, ShortcodeValues.sanitizeHtmlClass(captionId));
        } else if (!ShortcodeValues.phpEmpty(id)) {
            captionId = "caption-" + id.replace('_', '-');
        } else {
            captionId = "";
        }
        String captionIdAttr = "";
        String describedBy = "";
        if (!ShortcodeValues.phpEmpty(captionId)) {
            String escaped = Kses.escAttr(captionId);
            captionIdAttr = "id=\"" + escaped + "\" ";
            describedBy = "aria-describedby=\"" + escaped + "\" ";
        }
        boolean html5 = theme.has("html5", "caption");
        long shown = html5 ? width : width > Long.MAX_VALUE - 10 ? Long.MIN_VALUE : width + 10;
        String style = "style=\"width: " + shown + "px\" ";
        String className =
                Kses.escAttr(Formatting.phpTrim("wp-caption " + atts.get("align") + " " + atts.get("class")));
        String inner = context.expand(content);
        if (html5) {
            return "<figure " + idAttr + describedBy + style + "class=\"" + className + "\">" + inner + "<figcaption "
                    + captionIdAttr + "class=\"wp-caption-text\">" + caption + "</figcaption></figure>";
        }
        if (!describedBy.isEmpty()) {
            inner = inner.replace("<img ", "<img " + describedBy);
        }
        return "<div " + idAttr + style + "class=\"" + className + "\">" + inner + "<p " + captionIdAttr
                + "class=\"wp-caption-text\">" + caption + "</p></div>";
    }

    /**
     * WordPress's unique caption id for {@code base}: {@code base-N} with the request's counter for that prefix, the
     * first ({@code -1}) written as {@code base} alone.
     */
    private static String unique(RenderScope scope, String base) {
        String id = scope.uniquePrefixedId(base + "-");
        return id.endsWith("-1") ? id.substring(0, id.length() - 2) : id;
    }

    /**
     * The first image part of {@code content}: the leftmost place where an {@code <img } tag starts, optionally
     * preceded by an {@code <a } start tag and white space, and followed by optional white space and {@code </a>};
     * case-insensitive, any characters but {@code >} inside the tags (at least one). Returns its start and end, or
     * null when there is none. Linear: each kind of "next {@code >}" lookup only moves forward.
     */
    static int[] imagePart(String content) {
        int n = content.length();
        ForwardGt anchorGt = new ForwardGt(content);
        ForwardGt imageGt = new ForwardGt(content);
        ForwardGt linkedImageGt = new ForwardGt(content);
        int lastAnchorEnd = -1;
        int lastAnchorImage = -1;
        for (int p = content.indexOf('<'); p >= 0 && p < n; p = content.indexOf('<', p + 1)) {
            if (startsWithIgnoreCase(content, p, "<a ")) {
                int gt = anchorGt.next(p + 3);
                if (gt > p + 3 && gt < n) {
                    int image;
                    if (gt == lastAnchorEnd) {
                        image = lastAnchorImage;
                    } else {
                        image = skipSpace(content, gt + 1);
                        lastAnchorEnd = gt;
                        lastAnchorImage = image;
                    }
                    if (startsWithIgnoreCase(content, image, "<img ")) {
                        int end = linkedImageGt.next(image + 5);
                        if (end > image + 5 && end < n) {
                            return new int[] {p, closingAnchor(content, end + 1)};
                        }
                    }
                }
            } else if (startsWithIgnoreCase(content, p, "<img ")) {
                int end = imageGt.next(p + 5);
                if (end > p + 5 && end < n) {
                    return new int[] {p, closingAnchor(content, end + 1)};
                }
            }
        }
        return null;
    }

    /** After the image tag: optional white space and {@code </a>} belong to the image part when both are there. */
    private static int closingAnchor(String content, int from) {
        int at = skipSpace(content, from);
        return startsWithIgnoreCase(content, at, "</a>") ? at + 4 : from;
    }

    private static int skipSpace(String content, int from) {
        int i = from;
        while (i < content.length() && ShortcodeValues.isPcreSpace(content.charAt(i))) {
            i++;
        }
        return i;
    }

    /** ASCII case-insensitive {@code startsWith} at {@code at}; the pattern is lower case. */
    private static boolean startsWithIgnoreCase(String content, int at, String lower) {
        if (at < 0 || at + lower.length() > content.length()) {
            return false;
        }
        for (int i = 0; i < lower.length(); i++) {
            char c = content.charAt(at + i);
            if (c >= 'A' && c <= 'Z') {
                c = (char) (c + ('a' - 'A'));
            }
            if (c != lower.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    /** The next {@code >} at or after a position that never decreases between calls; {@code n} when there is none. */
    private static final class ForwardGt {
        private final String text;
        private int from = -1;
        private int found = -1;

        ForwardGt(String text) {
            this.text = text;
        }

        int next(int position) {
            if (position > found || found < 0) {
                int at = text.indexOf('>', Math.max(position, from));
                found = at < 0 ? text.length() : at;
            }
            from = position;
            return found;
        }
    }
}
