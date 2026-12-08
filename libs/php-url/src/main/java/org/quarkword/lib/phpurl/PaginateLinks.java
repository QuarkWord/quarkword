package org.quarkword.lib.phpurl;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.quarkword.lib.wpkses.Kses;

/**
 * WordPress's {@code paginate_links} with every argument explicit ({@link PaginateArgs}); the caller resolves what
 * WordPress takes from the main query and {@code get_pagenum_link}. Text in, HTML out.
 *
 * <p>Each item is a link {@code <a class="page-numbers" href="…">N</a>}, the current page
 * {@code <span aria-current="page" class="page-numbers current">N</span>}, or dots
 * {@code <span class="page-numbers dots">&hellip;</span>} where pages are left out; the previous and next links come
 * first and last. Page 1's link has no {@code format}; every link gets {@code addArgs} (plus the request's query
 * arguments from {@code pagenumLink}) through {@code add_query_arg}, then {@code addFragment}, then {@code esc_url}.
 * Page numbers are written with en_US digit grouping ({@code 1,000}).
 *
 * <p>The time and the output are linear in the number of items printed: without {@code showAll} at most
 * {@code 2 × endSize + 2 × midSize + 5} items, whatever {@code total} is.
 */
public final class PaginateLinks {

    private static final String DOTS = "<span class=\"page-numbers dots\">&hellip;</span>";

    private PaginateLinks() {}

    /** The items {@code paginate_links} gives with {@code type} {@code array}; empty when {@code total} is below 2. */
    public static List<String> pages(PaginateArgs args) {
        Objects.requireNonNull(args, "args");
        long total = args.total();
        if (total < 2) {
            return List.of();
        }
        long current = args.current();
        long endSize = Math.max(1, args.endSize());
        long midSize = args.midSize() < 0 ? 2 : args.midSize();
        String base = PhpUrls.bytes(args.base());
        String format = PhpUrls.bytes(args.format());
        String fragment = PhpUrls.bytes(args.addFragment());
        Map<String, Object> addArgs = addArgs(args, base, format);
        String before = args.beforePageNumber();
        String after = args.afterPageNumber();

        List<String> items = new ArrayList<>();
        if (args.prevNext() && current != 0 && 1 < current) {
            String href = href(base, current == 2 ? "" : format, current - 1, addArgs, fragment);
            items.add("<a class=\"prev page-numbers\" href=\"" + href + "\">" + args.prevText() + "</a>");
        }
        String ariaCurrent = Kses.escAttr(args.ariaCurrent());
        if (args.showAll()) {
            for (long n = 1; n <= total; n++) {
                items.add(item(n, current, base, format, addArgs, fragment, before, after, ariaCurrent));
            }
        } else {
            // the pages WordPress links: the ends, the window around the current page, and the current page
            long[][] ranges = {
                {1, endSize},
                current != 0 ? new long[] {current - midSize, current + midSize} : new long[] {1, 0},
                {total - endSize + 1, total},
                {current, current}
            };
            long last = 0;
            while (true) {
                long n = Long.MAX_VALUE;
                for (long[] range : ranges) {
                    long from = Math.max(Math.max(range[0], 1), last + 1);
                    long to = Math.min(range[1], total);
                    if (from <= to && from < n) {
                        n = from;
                    }
                }
                if (n == Long.MAX_VALUE) {
                    break;
                }
                if (n > last + 1 && last > 0) {
                    items.add(DOTS);
                }
                items.add(item(n, current, base, format, addArgs, fragment, before, after, ariaCurrent));
                last = n;
            }
        }
        if (args.prevNext() && current != 0 && current < total) {
            String href = href(base, format, current + 1, addArgs, fragment);
            items.add("<a class=\"next page-numbers\" href=\"" + href + "\">" + args.nextText() + "</a>");
        }
        return List.copyOf(items);
    }

    /**
     * What {@code paginate_links} prints: the items joined by line feeds, or for {@code type} {@code list} a
     * {@code <ul class='page-numbers'>} with one {@code li} per item; {@code ""} when {@code total} is below 2. For
     * {@code type} {@code array} use {@link #pages}; this method joins them as {@code plain}.
     */
    public static String render(PaginateArgs args) {
        List<String> items = pages(args);
        if (items.isEmpty()) {
            return "";
        }
        if (args.type().equals("list")) {
            return "<ul class='page-numbers'>\n\t<li>" + String.join("</li>\n\t<li>", items) + "</li>\n</ul>\n";
        }
        return String.join("\n", items);
    }

    private static String item(
            long n,
            long current,
            String base,
            String format,
            Map<String, Object> addArgs,
            String fragment,
            String before,
            String after,
            String ariaCurrent) {
        String number = before + numberFormat(n) + after;
        if (n == current) {
            return "<span aria-current=\"" + ariaCurrent + "\" class=\"page-numbers current\">" + number + "</span>";
        }
        String href = href(base, n == 1 ? "" : format, n, addArgs, fragment);
        return "<a class=\"page-numbers\" href=\"" + href + "\">" + number + "</a>";
    }

    private static String href(String base, String format, long n, Map<String, Object> addArgs, String fragment) {
        String link = base.replace("%_%", format).replace("%#%", Long.toString(n));
        if (!addArgs.isEmpty()) {
            link = PhpUrls.addQueryArg(addArgs, link);
        }
        return PagenumLinks.KSES.escUrl(PhpUrls.text(link + fragment));
    }

    /**
     * {@code addArgs} as byte strings, merged as WordPress merges them with the request's query arguments (from
     * {@code pagenumLink}, those {@code format} sets left out, url-encoded): PHP's {@code array_merge}, which
     * renumbers integer keys.
     */
    private static Map<String, Object> addArgs(PaginateArgs args, String base, String format) {
        Map<String, Object> own = bytesDeep(args.addArgs());
        String link = HtmlEntities.decode(PhpUrls.bytes(args.pagenumLink()));
        String requestQuery = segment(link, 1);
        if (requestQuery == null) {
            return own;
        }
        String formatQuery = segment(base.replace("%_%", format), 1);
        Map<String, Object> formatArgs = PhpUrls.parseStr(formatQuery == null ? "" : formatQuery);
        Map<String, Object> requestArgs = PhpUrls.parseStr(requestQuery);
        formatArgs.keySet().forEach(requestArgs::remove);
        Map<String, Object> merged = new LinkedHashMap<>();
        long next = 0;
        for (Map<String, ?> part : List.of(own, PhpUrls.urlencodeDeep(requestArgs))) {
            for (Map.Entry<String, ?> entry : part.entrySet()) {
                if (QueryArgs.integerKey(entry.getKey()) != null) {
                    merged.put(Long.toString(next++), entry.getValue());
                } else {
                    merged.put(entry.getKey(), entry.getValue());
                }
            }
        }
        return merged;
    }

    /** PHP's {@code explode('?', text)[index]}, or null when there is no such piece. */
    private static String segment(String text, int index) {
        int start = 0;
        for (int i = 0; i < index; i++) {
            int question = text.indexOf('?', start);
            if (question < 0) {
                return null;
            }
            start = question + 1;
        }
        int end = text.indexOf('?', start);
        return text.substring(start, end < 0 ? text.length() : end);
    }

    private static Map<String, Object> bytesDeep(Map<String, ?> map) {
        Map<String, Object> out = new LinkedHashMap<>();
        map.forEach((key, value) -> {
            Object converted = value;
            if (value instanceof Map<?, ?> nested) {
                @SuppressWarnings("unchecked")
                Map<String, ?> typed = (Map<String, ?>) nested;
                converted = bytesDeep(typed);
            } else if (value instanceof String text) {
                converted = PhpUrls.bytes(text);
            }
            out.put(PhpUrls.bytes(key), converted);
        });
        return out;
    }

    /** PHP's {@code number_format($n)} as en_US writes it: digits grouped by threes with commas. */
    static String numberFormat(long n) {
        String digits = Long.toString(Math.abs(n));
        StringBuilder out = new StringBuilder(digits.length() + digits.length() / 3 + 1);
        if (n < 0) {
            out.append('-');
        }
        int lead = digits.length() % 3 == 0 ? 3 : digits.length() % 3;
        out.append(digits, 0, lead);
        for (int i = lead; i < digits.length(); i += 3) {
            out.append(',').append(digits, i, i + 3);
        }
        return out.toString();
    }
}
