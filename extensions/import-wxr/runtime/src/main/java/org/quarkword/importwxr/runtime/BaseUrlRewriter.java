package org.quarkword.importwxr.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wphtml.HtmlTagProcessor;

/**
 * The import's "rewrite URLs" option: links to the exported site's base URL in a post's content or excerpt move to this
 * site's URL, as WordPress's importer moves them.
 *
 * <p>A URL counts when it is under the old base: same scheme, host and port, and a path that is the base path or below
 * it ({@code /old/x} is under {@code /old}, {@code /old-2/x} is not). It becomes the site URL followed by the rest of its
 * path, its query and its fragment, in WHATWG form (a space as {@code %20}, {@code é} as {@code %C3%A9}). Rewritten are:
 *
 * <ul>
 *   <li>the URL attributes of HTML tags ({@code a href}, {@code img src}, {@code video poster}, … as WordPress lists
 *       them), relative values resolved against the old base and written back relative;
 *   <li>{@code url(…)} in {@code style} attributes, written back as {@code url("…")}; the {@code html}, {@code head}
 *       and {@code body} tags are never read;
 *   <li>URLs in the text of the post (not in comments, scripts, styles, text areas or titles); only the URL itself is
 *       replaced;
 *   <li>top-level string attributes of every block: the known URL attributes (an image's {@code url}, a button's
 *       {@code url}, a cover's {@code url}, …) also when relative, any other one only when it is an absolute URL.
 * </ul>
 *
 * <p>Not rewritten: {@code srcset}, attributes not on the list, nested block attributes, values that are empty or begin
 * with {@code #} or {@code ?}, and URLs with credentials in text. A block whose attributes change is written again as
 * lib-wp-blocks writes it; every other byte is kept. Linear in the content.
 */
public final class BaseUrlRewriter {

    /** Tag (upper case) → its URL attributes (lower case), as WordPress's importer lists them. */
    private static final Map<String, Set<String>> TAG_ATTRIBUTES = Map.ofEntries(
            Map.entry("A", Set.of("href")),
            Map.entry("APPLET", Set.of("codebase", "archive")),
            Map.entry("AREA", Set.of("href")),
            Map.entry("AUDIO", Set.of("src")),
            Map.entry("BASE", Set.of("href")),
            Map.entry("BLOCKQUOTE", Set.of("cite")),
            Map.entry("BUTTON", Set.of("formaction")),
            Map.entry("COMMAND", Set.of("icon")),
            Map.entry("DEL", Set.of("cite")),
            Map.entry("EMBED", Set.of("src")),
            Map.entry("FORM", Set.of("action")),
            Map.entry("FRAME", Set.of("longdesc", "src")),
            Map.entry("IFRAME", Set.of("longdesc", "src")),
            Map.entry("IMAGE", Set.of("href")),
            Map.entry("IMG", Set.of("longdesc", "src", "usemap", "lowsrc", "highsrc")),
            Map.entry("INPUT", Set.of("src", "usemap", "formaction")),
            Map.entry("INS", Set.of("cite")),
            Map.entry("LINK", Set.of("href")),
            Map.entry("OBJECT", Set.of("classid", "codebase", "data", "usemap")),
            Map.entry("Q", Set.of("cite")),
            Map.entry("SCRIPT", Set.of("src")),
            Map.entry("SOURCE", Set.of("src")),
            Map.entry("TRACK", Set.of("src")),
            Map.entry("VIDEO", Set.of("poster", "src")));

    /** Tags WordPress's importer never visits: neither their URL attributes nor their {@code style} are read. */
    private static final Set<String> UNVISITED_TAGS = Set.of("HTML", "HEAD", "BODY");

    /**
     * Block → its attributes that hold a URL, relative ones included. A button's {@code linkTarget} is not one: it
     * holds a link target such as {@code _blank}.
     */
    private static final Map<String, Set<String>> BLOCK_ATTRIBUTES = Map.of(
            "core/button", Set.of("url"),
            "core/cover", Set.of("url"),
            "core/embed", Set.of("url"),
            "core/gallery", Set.of("url", "fullUrl"),
            "core/image", Set.of("url", "src", "href"),
            "core/media-text", Set.of("mediaUrl", "href"),
            "core/navigation-link", Set.of("url"),
            "core/navigation-submenu", Set.of("url"),
            "core/rss", Set.of("feedURL"));

    private BaseUrlRewriter() {}

    /**
     * {@code html} with the URLs under {@code oldBase} moved to {@code siteUrl}; unchanged when {@code oldBase} is empty
     * or either URL is not an absolute http or https URL.
     */
    public static String rewrite(String html, String oldBase, String siteUrl) {
        Objects.requireNonNull(html, "html");
        Objects.requireNonNull(siteUrl, "siteUrl");
        if (html.isEmpty() || oldBase == null || oldBase.isBlank()) {
            return html;
        }
        UrlMapping mapping = UrlMapping.of(oldBase, siteUrl);
        if (mapping == null) {
            return html;
        }
        String blocks = BlockPass.map(html, block -> rewriteBlock(block, mapping));
        String tags = HtmlPasses.openers(blocks, processor -> rewriteTag(processor, mapping));
        return HtmlPasses.texts(tags, raw -> TextUrls.rewrite(raw, mapping));
    }

    /**
     * One absolute URL as the rewrite writes it in an attribute: moved to {@code siteUrl} when it is under {@code
     * oldBase}, else unchanged. For moving the keys of the attachment URL map to where the rewrite put the URLs.
     */
    public static String rewriteUrl(String url, String oldBase, String siteUrl) {
        Objects.requireNonNull(url, "url");
        Objects.requireNonNull(siteUrl, "siteUrl");
        if (oldBase == null || oldBase.isBlank()) {
            return url;
        }
        UrlMapping mapping = UrlMapping.of(oldBase, siteUrl);
        String rewritten = mapping == null ? null : mapping.attribute(url, false);
        return rewritten == null ? url : rewritten;
    }

    private static Block rewriteBlock(Block block, UrlMapping mapping) {
        if (block.isFreeform() || !block.attributesValid()) {
            return block;
        }
        Set<String> known = BLOCK_ATTRIBUTES.getOrDefault(block.name(), Set.of());
        ObjectNode attributes = null;
        for (Iterator<Map.Entry<String, JsonNode>> it =
                        block.attributes().properties().iterator();
                it.hasNext(); ) {
            Map.Entry<String, JsonNode> attribute = it.next();
            if (!attribute.getValue().isTextual()) {
                continue;
            }
            String value = attribute.getValue().textValue();
            String rewritten = mapping.attribute(value, known.contains(attribute.getKey()));
            if (rewritten == null || rewritten.equals(value)) {
                continue;
            }
            if (attributes == null) {
                attributes = block.attributes();
            }
            attributes.put(attribute.getKey(), rewritten);
        }
        return attributes == null ? block : block.withAttributes(attributes);
    }

    private static void rewriteTag(HtmlTagProcessor processor, UrlMapping mapping) {
        String tag = processor.getTag();
        if (UNVISITED_TAGS.contains(tag)) {
            return;
        }
        Set<String> names = TAG_ATTRIBUTES.get(tag);
        if (names != null) {
            for (String name : names) {
                String value = processor.getAttribute(name);
                if (value == null) {
                    continue;
                }
                String rewritten = mapping.attribute(value, true);
                if (rewritten != null && !rewritten.equals(value)) {
                    processor.setAttribute(name, rewritten);
                }
            }
        }
        String style = processor.getAttribute("style");
        if (style != null) {
            String rewritten = CssUrls.rewrite(style, url -> mapping.attribute(url, true));
            if (rewritten != null) {
                processor.setAttribute("style", rewritten);
            }
        }
    }
}
