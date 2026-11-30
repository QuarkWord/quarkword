package org.quarkword.oembed;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Optional;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.lib.wpkses.Allowlist;
import org.quarkword.lib.wpkses.Kses;

/**
 * A provider answer's {@code html} as WordPress builds and post-processes it: built by type (a photo as a linked
 * image, a video or rich embed as the provider's string, a link as a titled link), the title put into every iframe,
 * the untrusted filter that keeps only one iframe (the last one closed right after its tag) and a blockquote only
 * when it opens the sanitized HTML (with a secret, hidden and sandboxed), and the stripping of newlines outside
 * {@code pre} elements.
 */
public final class OEmbedHtml {

    /** What an untrusted provider's HTML may keep before only its blockquote and iframe are picked out. */
    private static final Allowlist UNTRUSTED = Allowlist.builder()
            .attribute("a", "href")
            .element("blockquote")
            .attribute("iframe", "src")
            .attribute("iframe", "width")
            .attribute("iframe", "height")
            .attribute("iframe", "frameborder")
            .attribute("iframe", "marginwidth")
            .attribute("iframe", "marginheight")
            .attribute("iframe", "scrolling")
            .attribute("iframe", "title")
            .build();

    private static final String HIDDEN = "style=\"position: absolute; visibility: hidden;\"";

    private static final String SANDBOX =
            "class=\"wp-embedded-content\" sandbox=\"allow-scripts\" security=\"restricted\"";

    private static final Kses KSES = Kses.wordPress();

    private OEmbedHtml() {}

    /**
     * The HTML for the provider's data: a {@code photo} (a string {@code url} and numeric {@code width} and
     * {@code height}) as a link to {@code url} around the image, a {@code video} or {@code rich} answer's string
     * {@code html}, a {@code link} as a link to {@code url} with the title as text (only with a title); empty for
     * anything else or missing pieces (WordPress's {@code false}).
     */
    public static Optional<String> build(ObjectNode data, String url) {
        String type = text(data.get("type"));
        JsonNode titleNode = data.get("title");
        String title = PhpJson.isEmpty(titleNode) ? "" : text(titleNode);
        switch (type) {
            case "photo" -> {
                JsonNode photo = data.get("url");
                JsonNode width = data.get("width");
                JsonNode height = data.get("height");
                if (photo == null
                        || !photo.isTextual()
                        || PhpJson.isEmpty(photo)
                        || PhpJson.isEmpty(width)
                        || !PhpJson.isNumeric(width)
                        || PhpJson.isEmpty(height)
                        || !PhpJson.isNumeric(height)) {
                    return Optional.empty();
                }
                return Optional.of("<a href=\"" + escapeUrl(url) + "\"><img src=\"" + escapeUrl(photo.textValue())
                        + "\" alt=\"" + escapeHtml(title) + "\" width=\"" + escapeHtml(PhpJson.toPhpString(width))
                        + "\" height=\"" + escapeHtml(PhpJson.toPhpString(height)) + "\" /></a>");
            }
            case "video", "rich" -> {
                JsonNode html = data.get("html");
                return html != null && html.isTextual() ? Optional.of(html.textValue()) : Optional.empty();
            }
            case "link" -> {
                return title.isEmpty()
                        ? Optional.empty()
                        : Optional.of("<a href=\"" + escapeUrl(url) + "\">" + escapeHtml(title) + "</a>");
            }
            default -> {
                return Optional.empty();
            }
        }
    }

    /**
     * The HTML with a title in every {@code <iframe } (any case), as WordPress's iframe title filter puts it. The
     * first {@code <iframe} (any case) up to the next {@code >} is read for its attributes the way WordPress reads
     * them (the text after {@code <iframe}, decoded, names lower-cased, the first of a name kept): its own
     * {@code title} when non-empty (PHP's test, so {@code "0"} does not count) is the title, else {@code title}; an
     * empty title leaves the HTML as it is. When that iframe has a {@code title} attribute at all, every copy of its
     * tag is rebuilt without it: {@code <iframe }, the other attributes in order separated by single spaces
     * (each as wp_kses_hair writes it back: a URL attribute without disallowed protocols, {@code & < > ' "} always
     * encoded; a boolean one as its name; the own title taken in that form), {@code >}. Then every {@code <iframe } becomes
     * {@code <iframe title="..." } in lower case.
     */
    public static String titled(String html, String title) {
        String text = title == null ? "" : title;
        int open = indexOfIgnoreCase(html, "<iframe", 0);
        int close = open < 0 ? -1 : html.indexOf('>', open);
        String rebuilt = null;
        String original = null;
        if (close >= 0) {
            // the attributes after "<iframe" up to the first '>', read as WordPress reads them (wp_kses_hair)
            // (closed, as the processor reads an iframe's raw text up to its closer)
            HtmlTagProcessor tag = new HtmlTagProcessor("<iframe " + html.substring(open + 7, close) + "></iframe>");
            if (tag.nextTag()) {
                String own = tag.getAttribute("title");
                if (own != null && !own.isEmpty() && !own.equals("0")) {
                    text = recoded("title", own);
                }
                if (tag.hasAttribute("title")) {
                    StringBuilder out = new StringBuilder("<iframe ");
                    boolean first = true;
                    for (String name : tag.getAttributeNamesWithPrefix("")) {
                        if (name.equals("title")) {
                            continue;
                        }
                        if (!first) {
                            out.append(' ');
                        }
                        first = false;
                        String value = tag.getAttribute(name);
                        out.append(name);
                        if (value != null) {
                            out.append("=\"").append(recoded(name, value)).append('"');
                        }
                    }
                    rebuilt = out.append('>').toString();
                    original = html.substring(open, close + 1);
                }
            }
        }
        if (text.isEmpty()) {
            return html;
        }
        String result = rebuilt == null ? html : html.replace(original, rebuilt);
        return replaceTag(result, "<iframe ", "<iframe title=\"" + escapeHtml(text) + "\" ");
    }

    /**
     * An attribute value as wp_kses_hair writes it back: the decoded value, without disallowed protocols for a URL
     * attribute, with {@code & < > ' "} always encoded ({@code &amp; &lt; &gt; &apos; &quot;}, a reference already
     * there encoded again).
     */
    private static String recoded(String name, String value) {
        String clean = KSES.uriAttributes().contains(name) ? KSES.badProtocol(value) : value;
        StringBuilder out = new StringBuilder(clean.length() + 16);
        for (int i = 0; i < clean.length(); i++) {
            char c = clean.charAt(i);
            switch (c) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '\'' -> out.append("&apos;");
                case '"' -> out.append("&quot;");
                default -> out.append(c);
            }
        }
        return out.toString();
    }

    /**
     * WordPress's filter for a provider it does not trust: the HTML reduced to {@code a[href]}, {@code blockquote}
     * and {@code iframe} with its sizes, borders, scrolling and title; then only one iframe (the last {@code <iframe}
     * followed by {@code ></iframe>}, nothing inside it, as WordPress's extraction requires) and, when the sanitized
     * HTML opens with {@code <blockquote>} closed before that iframe, that blockquote are kept; with a {@code src},
     * {@code #?secret=} with {@code secret} goes on it and {@code data-secret} right after it and on the blockquote;
     * with a blockquote the iframe is hidden and the blockquote gets the {@code wp-embedded-content} class; and the
     * iframe is sandboxed. Empty when no iframe closes right after its tag (WordPress's {@code false}).
     */
    public static Optional<String> untrusted(String html, String secret) {
        String clean = KSES.sanitize(html, UNTRUSTED);
        // the last <iframe whose tag is followed by ></iframe> at once (an iframe with content is no match)
        int iframe = -1;
        int iframeEnd = -1;
        for (int at = lastIndexOfIgnoreCase(clean, "<iframe");
                at >= 0;
                at = lastIndexOfIgnoreCase(clean.substring(0, at), "<iframe")) {
            int end = indexOfIgnoreCase(clean, "></iframe>", at);
            if (end >= 0) {
                iframe = at;
                iframeEnd = end + 1;
                break;
            }
        }
        if (iframe < 0) {
            return Optional.empty();
        }
        String frame = clean.substring(iframe, iframeEnd + "</iframe>".length());
        String quote = "";
        if (regionMatchesIgnoreCase(clean, 0, "<blockquote>")) {
            int blockquoteEnd = indexOfIgnoreCase(clean, "</blockquote>", 0);
            if (blockquoteEnd >= 0 && blockquoteEnd + "</blockquote>".length() <= iframe) {
                quote = clean.substring(0, blockquoteEnd + "</blockquote>".length());
            }
        }
        int src = indexOfIgnoreCase(frame, " src=\"", 0);
        if (src >= 0) {
            int valueEnd = frame.indexOf('"', src + 6);
            if (valueEnd >= 0) {
                String value = frame.substring(src + 6, valueEnd);
                frame = frame.substring(0, src + 6)
                        + escapeUrl(value + "#?secret=" + secret)
                        + "\" data-secret=\"" + secret
                        + frame.substring(valueEnd);
                quote = replaceTag(quote, "<blockquote", "<blockquote data-secret=\"" + secret + "\"");
            }
        }
        if (!quote.isEmpty()) {
            frame = replaceTag(frame, "<iframe", "<iframe " + HIDDEN);
            quote = replaceTag(quote, "<blockquote", "<blockquote class=\"wp-embedded-content\"");
        }
        frame = replaceTag(frame, "<iframe", "<iframe " + SANDBOX);
        return Optional.of(quote + frame);
    }

    /**
     * The HTML without line feeds (and the carriage returns before them), except inside closed {@code pre} elements;
     * an HTML without a line feed is left as it is, a lone carriage return included.
     */
    public static String stripNewlines(String html) {
        if (html.indexOf('\n') < 0) {
            return html;
        }
        StringBuilder out = new StringBuilder(html.length());
        int i = 0;
        while (i < html.length()) {
            if (startsPre(html, i)) {
                int end = indexOfIgnoreCase(html, "</pre>", i);
                if (end >= 0) {
                    int stop = end + "</pre>".length();
                    out.append(html, i, stop);
                    i = stop;
                    continue;
                }
            }
            char c = html.charAt(i);
            if (c == '\r' && i + 1 < html.length() && html.charAt(i + 1) == '\n') {
                i += 2;
                continue;
            }
            if (c != '\n') {
                out.append(c);
            }
            i++;
        }
        return out.toString();
    }

    /** Whether a {@code <pre} tag starts at {@code at}: {@code <pre} followed by {@code >} or white space. */
    private static boolean startsPre(String html, int at) {
        if (!regionMatchesIgnoreCase(html, at, "<pre")) {
            return false;
        }
        int next = at + 4;
        return next >= html.length() || html.charAt(next) == '>' || space(html.charAt(next));
    }

    /** Every occurrence of {@code tag} (any case) replaced by {@code replacement}. */
    private static String replaceTag(String html, String tag, String replacement) {
        StringBuilder out = new StringBuilder(html.length() + 64);
        int at = 0;
        int found;
        while ((found = indexOfIgnoreCase(html, tag, at)) >= 0) {
            out.append(html, at, found).append(replacement);
            at = found + tag.length();
        }
        out.append(html, at, html.length());
        return out.toString();
    }

    /** esc_attr and esc_html: the entities for {@code & < > " '}, an existing reference not encoded again. */
    static String escapeHtml(String text) {
        return Kses.escAttr(text);
    }

    /** esc_url for display, with WordPress's protocols. */
    static String escapeUrl(String url) {
        return KSES.escUrl(url);
    }

    private static String text(JsonNode node) {
        return node != null && node.isTextual() ? node.textValue() : "";
    }

    static int indexOfIgnoreCase(String text, String part, int from) {
        int last = text.length() - part.length();
        for (int i = Math.max(from, 0); i <= last; i++) {
            if (regionMatchesIgnoreCase(text, i, part)) {
                return i;
            }
        }
        return -1;
    }

    private static int lastIndexOfIgnoreCase(String text, String part) {
        for (int i = text.length() - part.length(); i >= 0; i--) {
            if (regionMatchesIgnoreCase(text, i, part)) {
                return i;
            }
        }
        return -1;
    }

    /** Whether {@code part} occurs at {@code at}, ASCII letters compared ignoring case and nothing else folded. */
    static boolean regionMatchesIgnoreCase(String text, int at, String part) {
        if (at < 0 || at > text.length() - part.length()) {
            return false;
        }
        for (int i = 0; i < part.length(); i++) {
            if (asciiLower(text.charAt(at + i)) != asciiLower(part.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private static char asciiLower(char c) {
        return c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c;
    }

    /** HTML's and PHP's ASCII white space: space, tab, line feed, vertical tab, form feed and carriage return. */
    private static boolean space(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\u000B' || c == '\f' || c == '\r';
    }
}
