package org.quarkword.blocksrender.runtime;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.quarkword.blocksrender.AssetCollector;
import org.quarkword.blocksrender.RenderMedia;
import org.quarkword.blocksrender.RenderMedia.AttachmentView;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.core.RenderContext;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.lib.wpkses.Kses;

/**
 * WordPress's {@code wp_filter_content_tags}: every {@code <img} and {@code <iframe} tag of the content (lower case,
 * then one ASCII white-space character, then anything up to the next {@code >}) gets what WordPress adds. An image
 * that names an attachment ({@code wp-image-N} anywhere in the tag, any ASCII case) gets its width and height from
 * the file name when it has neither, and a srcset and sizes when it has no srcset; then every image gets its loading
 * attributes ({@link LoadingOptimization}) and {@code auto} in front of its sizes when it is lazy, and every iframe
 * without a {@code loading} attribute its loading attribute; content filtered in another context while
 * {@code the_content}'s {@code do_blocks} step renders ({@link ContentPass#inTheContent()}) gets no loading attributes,
 * as in WordPress, and is decided by {@code the_content}'s own pass. The tag is read as WordPress reads it, with substring
 * probes: {@code " width=\""} needs a space before it and double quotes, so a line feed before an attribute or single
 * quotes defeat a probe, and the attributes added go right after every {@code <img} of the tag text.
 *
 * <p>A tag text that occurs several times is processed once, at its first occurrence (it counts once towards the
 * lazy-loading threshold), and its result replaces every occurrence. As WordPress replaces each processed tag in the
 * whole content in turn, a later tag whose text ends an earlier one's (an {@code <img } inside an attribute value)
 * is replaced inside it too; the result is built in one pass that copies that order.
 */
@ApplicationScoped
public class ContentTags {

    /** The inline style WordPress prints for images whose sizes start with {@code auto}. */
    static final String AUTO_SIZES_HANDLE = "wp-img-auto-sizes-contain";

    static final String AUTO_SIZES_CSS =
            "img:is([sizes=auto i],[sizes^=\"auto,\" i]){contain-intrinsic-size:3000px 1500px}";

    private static final Set<String> DECODING = Set.of("async", "sync", "auto");

    private final RenderMedia media;
    private final LoadingOptimization loading;

    @Inject
    public ContentTags(RenderMedia media, LoadingOptimization loading) {
        this.media = Objects.requireNonNull(media, "media");
        this.loading = Objects.requireNonNull(loading, "loading");
    }

    /** The marker of a scope whose auto-sizes style is queued. */
    private static final class AutoSizesQueued {}

    /** One {@code <img} or {@code <iframe} tag of the content: {@code text} spans {@code start} to {@code end}. */
    record Match(int start, int end, String text) {}

    /**
     * The content with its media tags filtered in {@code context} ({@code the_content}, {@code the_excerpt},
     * {@code template}, ...), in the loop of the main query when {@code ctx.mainLoop()}. The first call of a scope
     * queues the {@code wp-img-auto-sizes-contain} inline style.
     */
    public String filter(String html, String context, RenderContext ctx) {
        Objects.requireNonNull(html, "html");
        Objects.requireNonNull(context, "context");
        Objects.requireNonNull(ctx, "ctx");
        return ScopeAccess.run(() -> {
            RenderScope scope = ScopeAccess.current();
            queueAutoSizesStyle(scope);
            return filter(scope, html, context, ctx.mainLoop());
        });
    }

    private static void queueAutoSizesStyle(RenderScope scope) {
        boolean[] first = {false};
        scope.slot(AutoSizesQueued.class, () -> {
            first[0] = true;
            return new AutoSizesQueued();
        });
        if (first[0]) {
            AssetCollector assets = scope.assets();
            assets.addInlineStyle(AUTO_SIZES_HANDLE, AUTO_SIZES_CSS);
            assets.enqueueStyle(AUTO_SIZES_HANDLE);
        }
    }

    private String filter(RenderScope scope, String html, String context, boolean mainLoop) {
        List<Match> matches = matches(html);
        if (matches.isEmpty()) {
            return html;
        }
        Map<String, Integer> index = new LinkedHashMap<>();
        for (Match match : matches) {
            index.putIfAbsent(match.text(), index.size());
        }
        List<String> texts = new ArrayList<>(index.keySet());
        Set<Long> ids = new LinkedHashSet<>();
        long[] attachmentIds = new long[texts.size()];
        for (int i = 0; i < texts.size(); i++) {
            String text = texts.get(i);
            if (text.startsWith("<img")) {
                attachmentIds[i] = attachmentId(text);
                if (attachmentIds[i] > 0) {
                    ids.add(attachmentIds[i]);
                }
            }
        }
        Map<Long, AttachmentView> views = ids.isEmpty() ? Map.of() : media.attachments(ids);
        String[] results = new String[texts.size()];
        for (int i = 0; i < texts.size(); i++) {
            String text = texts.get(i);
            if (text.startsWith("<img")) {
                Optional<AttachmentView> view =
                        attachmentIds[i] > 0 ? Optional.ofNullable(views.get(attachmentIds[i])) : Optional.empty();
                results[i] = image(scope, text, attachmentIds[i], view, context, mainLoop);
            } else {
                results[i] = iframe(scope, text, context, mainLoop);
            }
        }
        return rebuild(html, matches, index, results);
    }

    // --- finding the tags -------------------------------------------------------------------------------------

    /** Every tag, leftmost first and never overlapping, as WordPress's tag pattern finds them. */
    static List<Match> matches(String html) {
        List<Match> out = new ArrayList<>();
        int from = 0;
        while (true) {
            int at = html.indexOf('<', from);
            if (at < 0) {
                return out;
            }
            int name = tagStartLength(html, at);
            if (name == 0) {
                from = at + 1;
                continue;
            }
            int body = at + name + 1;
            int close = html.indexOf('>', body);
            if (close < 0) {
                return out;
            }
            if (close == body) {
                from = at + 1;
                continue;
            }
            out.add(new Match(at, close, html.substring(at, close + 1)));
            from = close + 1;
        }
    }

    /** The length of {@code <img} or {@code <iframe} at {@code at} when one ASCII white-space character follows. */
    private static int tagStartLength(String text, int at) {
        int length;
        if (text.startsWith("<img", at)) {
            length = 4;
        } else if (text.startsWith("<iframe", at)) {
            length = 7;
        } else {
            return 0;
        }
        return at + length < text.length() && space(text.charAt(at + length)) ? length : 0;
    }

    /** ASCII white space as PCRE's {@code \s} reads it without the Unicode flag. */
    private static boolean space(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\u000B' || c == '\f' || c == '\r';
    }

    /** The first {@code wp-image-} (any ASCII case) followed by digits; 0 when there is none. */
    static long attachmentId(String tag) {
        int from = 0;
        while (true) {
            int at = indexOfAsciiIgnoreCase(tag, "wp-image-", from);
            if (at < 0) {
                return 0;
            }
            int digits = at + "wp-image-".length();
            int end = digits;
            while (end < tag.length() && digit(tag.charAt(end))) {
                end++;
            }
            if (end > digits) {
                return saturated(tag, digits, end);
            }
            from = at + 1;
        }
    }

    private static int indexOfAsciiIgnoreCase(String text, String needle, int from) {
        int last = text.length() - needle.length();
        for (int i = Math.max(0, from); i <= last; i++) {
            if (asciiMatch(text, i, needle)) {
                return i;
            }
        }
        return -1;
    }

    /** Whether {@code needle} (lower case) is at {@code at}, ASCII letters in any case, as WordPress's pattern folds. */
    private static boolean asciiMatch(String text, int at, String needle) {
        for (int i = 0; i < needle.length(); i++) {
            char c = text.charAt(at + i);
            char lower = c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c;
            if (lower != needle.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    private static boolean digit(char c) {
        return c >= '0' && c <= '9';
    }

    /** The digits from {@code from} to {@code to} as a number, PHP's integer maximum when they overflow it. */
    private static long saturated(String text, int from, int to) {
        long value = 0;
        for (int i = from; i < to; i++) {
            int d = text.charAt(i) - '0';
            if (value > (Long.MAX_VALUE - d) / 10) {
                return Long.MAX_VALUE;
            }
            value = value * 10 + d;
        }
        return value;
    }

    // --- one image ---------------------------------------------------------------------------------------------

    private String image(
            RenderScope scope,
            String tag,
            long attachmentId,
            Optional<AttachmentView> view,
            String context,
            boolean mainLoop) {
        String out = tag;
        if (attachmentId > 0) {
            if (!out.contains(" width=") && !out.contains(" height=")) {
                out = widthAndHeight(out, view);
            }
            if (!out.contains(" srcset=")) {
                out = srcsetAndSizes(out, view);
            }
        }
        out = loadingAttributes(scope, out, context, mainLoop);
        return autoSizes(out);
    }

    /** The file name's width and height, inserted after {@code <img}; an inline {@code width: Npx;} rescales them. */
    private static String widthAndHeight(String tag, Optional<AttachmentView> view) {
        String src = doubleQuotedSrc(tag);
        if (src == null || view.isEmpty()) {
            return tag;
        }
        Optional<int[]> dimensions = view.get().dimensionsForSrc(withoutQuery(src));
        if (dimensions.isEmpty()) {
            return tag;
        }
        long width = dimensions.get()[0];
        long height = dimensions.get()[1];
        if (width == 0 || height == 0) {
            return tag;
        }
        long styleWidth = styleWidth(tag);
        if (styleWidth > 0) {
            height = (long) Math.floor(height * (double) styleWidth / width + 0.5);
            width = styleWidth;
        }
        // WordPress's image_hwstring: a dimension that came out 0 is left out
        StringBuilder dims = new StringBuilder("<img");
        if (width != 0) {
            dims.append(" width=\"").append(width).append('"');
        }
        if (height != 0) {
            dims.append(" height=\"").append(height).append('"');
        }
        return tag.replace("<img", dims.toString());
    }

    /** The srcset and, unless the tag has sizes, the sizes; the tag's end becomes {@code " />"}. */
    private static String srcsetAndSizes(String tag, Optional<AttachmentView> view) {
        if (view.isEmpty() || !view.get().hasSizes()) {
            return tag;
        }
        AttachmentView attachment = view.get();
        String quoted = doubleQuotedSrc(tag);
        if (quoted == null) {
            return tag;
        }
        String src = withoutQuery(quoted);
        if (attachment.editMismatch(src)) {
            return tag;
        }
        String width = digitsAttribute(tag, " width=\"");
        String height = digitsAttribute(tag, " height=\"");
        long[] size = {
            width == null ? 0 : saturated(width, 0, width.length()),
            height == null ? 0 : saturated(height, 0, height.length())
        };
        if (size[0] == 0 || size[1] == 0) {
            // a missing or 0 dimension: the file name's
            Optional<int[]> fromName = attachment.dimensionsForSrc(src);
            if (fromName.isEmpty()) {
                return tag;
            }
            size = new long[] {fromName.get()[0], fromName.get()[1]};
        }
        Optional<String> srcset = attachment.srcset(src, size[0], size[1]);
        if (srcset.isEmpty()) {
            return tag;
        }
        Optional<String> sizes = tag.contains(" sizes=") ? Optional.empty() : attachment.sizesFor(size[0]);
        if (sizes.isEmpty() && !tag.contains(" sizes=")) {
            return tag;
        }
        String attributes = " srcset=\"" + Kses.escAttr(srcset.get()) + "\""
                + sizes.map(value -> " sizes=\"" + Kses.escAttr(value) + "\"").orElse("");
        int open = tag.indexOf("<img ");
        if (open < 0) {
            return tag;
        }
        int body = open + "<img ".length();
        int close = tag.indexOf('>', body);
        if (close <= body) {
            return tag;
        }
        int end = close;
        while (end > body + 1 && (tag.charAt(end - 1) == '/' || tag.charAt(end - 1) == ' ')) {
            end--;
        }
        return tag.substring(0, open) + "<img " + tag.substring(body, end) + attributes + " />"
                + tag.substring(close + 1);
    }

    /**
     * Whether media filtered in {@code context} are filtered in another context while {@code the_content}'s
     * {@code do_blocks} step renders (a template part's content, an excerpt a block filters): WordPress gives them no
     * loading attributes and leaves them to {@code the_content}'s own content tags, which run after that step.
     */
    private static boolean anotherContext(String context) {
        return !"the_content".equals(context) && ContentPass.inTheContent();
    }

    /** {@code decoding}, then (with both double-quoted dimensions) {@code loading} or {@code fetchpriority}. */
    private String loadingAttributes(RenderScope scope, String tag, String context, boolean mainLoop) {
        String width = quotedAttribute(tag, " width=", true);
        String height = quotedAttribute(tag, " height=", true);
        String loadingValue = quotedAttribute(tag, " loading=", false);
        String fetchpriority = quotedAttribute(tag, " fetchpriority=", false);
        String decoding = quotedAttribute(tag, " decoding=", false);
        Map<String, String> attr = new HashMap<>();
        putPresent(attr, "width", width);
        putPresent(attr, "height", height);
        putPresent(attr, "loading", loadingValue);
        putPresent(attr, "fetchpriority", fetchpriority);
        putPresent(attr, "decoding", decoding);
        Map<String, String> computed =
                loading.attributes(scope.contentMedia(), "img", attr, context, anotherContext(context), mainLoop);
        if (!tag.contains(" src=\"")) {
            return tag;
        }
        String out = tag;
        if (decoding == null) {
            String value = computed.get("decoding");
            if (value != null && DECODING.contains(value)) {
                out = out.replace("<img", "<img decoding=\"" + value + "\"");
            }
        }
        if (!out.contains(" width=\"") || !out.contains(" height=\"")) {
            return out;
        }
        if (loadingValue == null && loading.lazyLoadingEnabled("img", context)) {
            String value = computed.get("loading");
            if ("lazy".equals(value) || "eager".equals(value)) {
                out = out.replace("<img", "<img loading=\"" + value + "\"");
            }
        }
        if (fetchpriority == null && computed.containsKey("fetchpriority")) {
            out = out.replace("<img", "<img fetchpriority=\"" + computed.get("fetchpriority") + "\"");
        }
        return out;
    }

    /**
     * {@code auto, } in front of the sizes of a lazy image, read with the HTML tag processor: its {@code loading} is
     * {@code lazy} (HTML white space trimmed, any ASCII case), its {@code width} a non-empty value and its
     * {@code sizes} a value whose first comma-separated item is not {@code auto}.
     */
    static String autoSizes(String tag) {
        HtmlTagProcessor processor = new HtmlTagProcessor(tag);
        if (!processor.nextTag("IMG")) {
            return tag;
        }
        String loadingValue = processor.getAttribute("loading");
        if (loadingValue == null || !asciiLazy(loadingValue)) {
            return tag;
        }
        String width = processor.getAttribute("width");
        if (width == null || width.isEmpty()) {
            return tag;
        }
        String sizes = processor.getAttribute("sizes");
        if (sizes == null || startsWithAuto(sizes)) {
            return tag;
        }
        processor.setAttribute("sizes", "auto, " + sizes);
        return processor.getUpdatedHtml();
    }

    /** Whether the trimmed value is {@code lazy} in ASCII letters only (no Unicode case folding). */
    private static boolean asciiLazy(String value) {
        String trimmed = htmlTrim(value);
        return trimmed.length() == 4 && asciiMatch(trimmed, 0, "lazy");
    }

    /** Whether a sizes value's first comma-separated item, HTML white space trimmed, is {@code auto} in any case. */
    static boolean startsWithAuto(String sizes) {
        int comma = sizes.indexOf(',');
        String first = htmlTrim(comma < 0 ? sizes : sizes.substring(0, comma));
        return first.length() == 4 && asciiMatch(first, 0, "auto");
    }

    private static String htmlTrim(String text) {
        int from = 0;
        int to = text.length();
        while (from < to && htmlSpace(text.charAt(from))) {
            from++;
        }
        while (to > from && htmlSpace(text.charAt(to - 1))) {
            to--;
        }
        return text.substring(from, to);
    }

    private static boolean htmlSpace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\f' || c == '\r';
    }

    // --- one iframe --------------------------------------------------------------------------------------------

    private String iframe(RenderScope scope, String tag, String context, boolean mainLoop) {
        if (!loading.lazyLoadingEnabled("iframe", context) || tag.contains(" loading=")) {
            return tag;
        }
        boolean width = tag.contains(" width=\"");
        boolean height = tag.contains(" height=\"");
        Map<String, String> attr = new HashMap<>();
        if (width) {
            attr.put("width", "100");
        }
        if (height) {
            attr.put("height", "100");
        }
        Map<String, String> computed =
                loading.attributes(scope.contentMedia(), "iframe", attr, context, anotherContext(context), mainLoop);
        if (!tag.contains(" src=\"") || !width || !height) {
            return tag;
        }
        String value = computed.get("loading");
        if (value == null) {
            return tag;
        }
        if (!"lazy".equals(value) && !"eager".equals(value)) {
            value = "lazy";
        }
        return tag.replace("<iframe", "<iframe loading=\"" + value + "\"");
    }

    // --- attribute probes --------------------------------------------------------------------------------------

    /** The value of the first {@code src="…"} (double quotes, at least one character) anywhere in the tag. */
    private static String doubleQuotedSrc(String tag) {
        int from = 0;
        while (true) {
            int at = tag.indexOf("src=\"", from);
            if (at < 0) {
                return null;
            }
            int value = at + "src=\"".length();
            int close = tag.indexOf('"', value);
            if (close < 0) {
                return null;
            }
            if (close > value) {
                return tag.substring(value, close);
            }
            from = at + 1;
        }
    }

    private static String withoutQuery(String src) {
        int query = src.indexOf('?');
        return query < 0 ? src : src.substring(0, query);
    }

    /** {@code prefix} followed by digits and a double quote, at its first such place: the digits. */
    private static String digitsAttribute(String tag, String prefix) {
        int from = 0;
        while (true) {
            int at = tag.indexOf(prefix, from);
            if (at < 0) {
                return null;
            }
            int value = at + prefix.length();
            int end = value;
            while (end < tag.length() && digit(tag.charAt(end))) {
                end++;
            }
            if (end > value && end < tag.length() && tag.charAt(end) == '"') {
                return tag.substring(value, end);
            }
            from = at + 1;
        }
    }

    /**
     * {@code prefix} followed by a single or double quote, digits (or ASCII letters), and a quote, at its first such
     * place: the digits or letters.
     */
    private static String quotedAttribute(String tag, String prefix, boolean digits) {
        int from = 0;
        while (true) {
            int at = tag.indexOf(prefix, from);
            if (at < 0) {
                return null;
            }
            int quote = at + prefix.length();
            if (quote < tag.length() && (tag.charAt(quote) == '"' || tag.charAt(quote) == '\'')) {
                int value = quote + 1;
                int end = value;
                while (end < tag.length() && (digits ? digit(tag.charAt(end)) : letter(tag.charAt(end)))) {
                    end++;
                }
                if (end > value && end < tag.length() && (tag.charAt(end) == '"' || tag.charAt(end) == '\'')) {
                    return tag.substring(value, end);
                }
            }
            from = at + 1;
        }
    }

    private static boolean letter(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }

    /** An inline {@code style="width: Npx;"} at the start of a style attribute, N above 0. */
    private static long styleWidth(String tag) {
        String prefix = "style=\"width:";
        int from = 0;
        while (true) {
            int at = tag.indexOf(prefix, from);
            if (at < 0) {
                return 0;
            }
            int i = at + prefix.length();
            while (i < tag.length() && space(tag.charAt(i))) {
                i++;
            }
            int digits = i;
            while (i < tag.length() && digit(tag.charAt(i))) {
                i++;
            }
            if (i > digits && tag.startsWith("px;\"", i)) {
                return saturated(tag, digits, i);
            }
            from = at + 1;
        }
    }

    private static void putPresent(Map<String, String> attr, String name, String value) {
        if (value != null) {
            attr.put(name, value);
        }
    }

    // --- putting the content back together ---------------------------------------------------------------------

    /**
     * The content with every tag replaced as WordPress's replacements in turn leave it: tag {@code i}'s result
     * replaces every occurrence of tag {@code i}'s text, for each {@code i} in order, skipping a tag whose result is
     * its own text, as WordPress skips it. Every occurrence of a tag text ends at the {@code >} of one found tag, so
     * each found tag is replaced on its own: a tag holding no other {@code <img} or {@code <iframe} becomes its own
     * result, then the result of any later tag whose text equals it; any other is replaced suffix by suffix in that
     * order, the suffixes found by their hashes in one pass per replacement.
     */
    private static String rebuild(String html, List<Match> matches, Map<String, Integer> index, String[] results) {
        List<String> texts = new ArrayList<>(index.keySet());
        Map<String, Integer> changed = new HashMap<>();
        Map<Long, List<Integer>> changedByKey = new HashMap<>();
        for (int i = 0; i < texts.size(); i++) {
            String text = texts.get(i);
            if (!results[i].equals(text)) {
                changed.put(text, i);
                changedByKey.computeIfAbsent(key(text), k -> new ArrayList<>()).add(i);
            }
        }
        if (changed.isEmpty()) {
            return html;
        }
        Map<String, String> finals = new HashMap<>();
        StringBuilder out = new StringBuilder(html.length() + html.length() / 4);
        int previous = 0;
        for (Match match : matches) {
            out.append(html, previous, match.start());
            String result = finals.get(match.text());
            if (result == null) {
                result = finalText(match.text(), texts, results, changed, changedByKey);
                finals.put(match.text(), result);
            }
            out.append(result);
            previous = match.end() + 1;
        }
        out.append(html, previous, html.length());
        return out.toString();
    }

    private static final long HASH_BASE = 1_000_003L;

    /** A polynomial hash of {@code text} mixed with its length, as {@link #suffixKeys} computes it for a suffix. */
    private static long key(String text) {
        long hash = 0;
        for (int i = 0; i < text.length(); i++) {
            hash = hash * HASH_BASE + text.charAt(i);
        }
        return hash * 31 + text.length();
    }

    /** {@link #key} of every suffix of {@code text}, in one pass from its end. */
    private static long[] suffixKeys(String text) {
        int length = text.length();
        long[] keys = new long[length];
        long hash = 0;
        long power = 1;
        for (int at = length - 1; at >= 0; at--) {
            hash += text.charAt(at) * power;
            power *= HASH_BASE;
            keys[at] = hash * 31 + (length - at);
        }
        return keys;
    }

    private static String finalText(
            String text,
            List<String> texts,
            String[] results,
            Map<String, Integer> changed,
            Map<Long, List<Integer>> changedByKey) {
        if (!holdsInnerOpener(text)) {
            Integer own = changed.get(text);
            if (own == null) {
                return text;
            }
            int step = own;
            String current = results[step];
            while (true) {
                Integer next = changed.get(current);
                if (next == null || next <= step) {
                    return current;
                }
                step = next;
                current = results[step];
            }
        }
        String current = text;
        int step = -1;
        while (true) {
            long[] keys = suffixKeys(current);
            Set<Long> refused = new HashSet<>();
            int best;
            int bestAt;
            while (true) {
                best = Integer.MAX_VALUE;
                bestAt = -1;
                for (int at = 0; at >= 0; at = current.indexOf('<', at + 1)) {
                    if (tagStartLength(current, at) == 0) {
                        continue;
                    }
                    List<Integer> candidates = changedByKey.get(keys[at]);
                    if (candidates == null) {
                        continue;
                    }
                    for (int candidate : candidates) {
                        if (candidate > step && candidate < best && !refused.contains(pair(candidate, at))) {
                            best = candidate;
                            bestAt = at;
                        }
                    }
                }
                if (bestAt < 0) {
                    return current;
                }
                // only the chosen suffix is compared in full: a hash collision is refused and the search repeated
                String found = texts.get(best);
                if (found.length() == current.length() - bestAt
                        && current.regionMatches(bestAt, found, 0, found.length())) {
                    break;
                }
                refused.add(pair(best, bestAt));
            }
            current = current.substring(0, bestAt) + results[best];
            step = best;
        }
    }

    private static long pair(int candidate, int at) {
        return ((long) candidate << 32) | (at & 0xffffffffL);
    }

    /** Whether {@code <img} or {@code <iframe} occurs in the tag text after its start. */
    private static boolean holdsInnerOpener(String text) {
        return text.indexOf("<img", 1) >= 0 || text.indexOf("<iframe", 1) >= 0;
    }
}
