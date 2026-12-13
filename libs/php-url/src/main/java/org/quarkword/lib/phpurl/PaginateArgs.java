package org.quarkword.lib.phpurl;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * The arguments of WordPress's {@code paginate_links}, every one explicit, as Java text.
 *
 * @param base the URL pattern; {@code %_%} stands for {@code format} (nothing on page 1) and {@code %#%} for the page
 *     number
 * @param format the page part, such as {@code ?paged=%#%} or {@code page/%#%/}
 * @param total the number of pages; below 2 there is nothing to print
 * @param current the current page
 * @param showAll every page linked, without dots
 * @param endSize pages linked at each end (below 1 counts as 1)
 * @param midSize pages linked on each side of the current one (below 0 counts as 2)
 * @param prevNext whether the previous and next links are printed
 * @param prevText the previous link's HTML
 * @param nextText the next link's HTML
 * @param type {@code plain} (items joined by line feeds), {@code list} (a {@code ul}) or {@code array}; any other
 *     value prints as {@code plain}
 * @param addArgs query arguments added to every link, written as they are (not encoded); values are text, nested
 *     maps, or null
 * @param addFragment text added to the end of every link
 * @param beforePageNumber HTML printed before each page number
 * @param afterPageNumber HTML printed after each page number
 * @param ariaCurrent the current item's {@code aria-current} value
 * @param pagenumLink what {@code get_pagenum_link()} gives for the current request ({@link PagenumLinks#link} with
 *     page 1 and escaping): WordPress adds the query arguments it holds, except those {@code format} sets, to
 *     {@code addArgs}. Empty when there is no request.
 */
public record PaginateArgs(
        String base,
        String format,
        int total,
        int current,
        boolean showAll,
        int endSize,
        int midSize,
        boolean prevNext,
        String prevText,
        String nextText,
        String type,
        Map<String, Object> addArgs,
        String addFragment,
        String beforePageNumber,
        String afterPageNumber,
        String ariaCurrent,
        String pagenumLink) {

    public PaginateArgs {
        Objects.requireNonNull(base, "base");
        Objects.requireNonNull(format, "format");
        Objects.requireNonNull(prevText, "prevText");
        Objects.requireNonNull(nextText, "nextText");
        Objects.requireNonNull(type, "type");
        addArgs = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(addArgs, "addArgs")));
        Objects.requireNonNull(addFragment, "addFragment");
        Objects.requireNonNull(beforePageNumber, "beforePageNumber");
        Objects.requireNonNull(afterPageNumber, "afterPageNumber");
        Objects.requireNonNull(ariaCurrent, "ariaCurrent");
        Objects.requireNonNull(pagenumLink, "pagenumLink");
    }

    /** {@code base}, {@code format}, {@code total} and {@code current} given, WordPress's defaults for the rest, no request. */
    public static PaginateArgs defaults(String base, String format, int total, int current) {
        return new PaginateArgs(
                base,
                format,
                total,
                current,
                false,
                1,
                2,
                true,
                "&laquo; Previous",
                "Next &raquo;",
                "plain",
                Map.of(),
                "",
                "",
                "",
                "page",
                "");
    }

    /**
     * WordPress's defaults for the current request: {@code base} and {@code format} built from {@code pagenumLink} (what
     * {@code get_pagenum_link()} gives) and the permalink structure, as {@code paginate_links} builds them when the
     * caller gives none.
     */
    public static PaginateArgs forRequest(String pagenumLink, String permalinkStructure, int total, int current) {
        Objects.requireNonNull(permalinkStructure, "permalinkStructure");
        String decoded = PhpUrls.text(HtmlEntities.decode(PhpUrls.bytes(pagenumLink)));
        int question = decoded.indexOf('?');
        String path = question < 0 ? decoded : decoded.substring(0, question);
        String structure = PhpUrls.bytes(permalinkStructure);
        boolean pretty = PagenumLinks.usingPermalinks(structure);
        // without trailing slashes, the base has none and the page part starts with one
        boolean slashless = pretty && !structure.endsWith("/");
        String base = (slashless ? PhpUrls.untrailingslashit(path) : PhpUrls.trailingslashit(path)) + "%_%";
        // PHP's strpos() as a condition: "index.php" at position 0 counts as absent
        String format =
                PagenumLinks.usingIndexPermalinks(structure) && base.indexOf("index.php") <= 0 ? "index.php/" : "";
        format += pretty ? PhpUrls.text(PagenumLinks.userTrailingslashit("page/%#%", structure)) : "?paged=%#%";
        if (slashless) {
            format = "/" + format;
        }
        return defaults(base, format, total, current).withPagenumLink(pagenumLink);
    }

    /** A copy with {@code base}, the URL pattern ({@code %_%} for the page part, {@code %#%} for the number). */
    public PaginateArgs withBase(String value) {
        return new PaginateArgs(
                value,
                format,
                total,
                current,
                showAll,
                endSize,
                midSize,
                prevNext,
                prevText,
                nextText,
                type,
                addArgs,
                addFragment,
                beforePageNumber,
                afterPageNumber,
                ariaCurrent,
                pagenumLink);
    }

    /** A copy with {@code format}, the page part ({@code ?paged=%#%}, {@code page/%#%/}, …). */
    public PaginateArgs withFormat(String value) {
        return new PaginateArgs(
                base,
                value,
                total,
                current,
                showAll,
                endSize,
                midSize,
                prevNext,
                prevText,
                nextText,
                type,
                addArgs,
                addFragment,
                beforePageNumber,
                afterPageNumber,
                ariaCurrent,
                pagenumLink);
    }

    /** A copy with {@code showAll}: every page linked, without dots (output then grows with {@code total}). */
    public PaginateArgs withShowAll(boolean value) {
        return new PaginateArgs(
                base,
                format,
                total,
                current,
                value,
                endSize,
                midSize,
                prevNext,
                prevText,
                nextText,
                type,
                addArgs,
                addFragment,
                beforePageNumber,
                afterPageNumber,
                ariaCurrent,
                pagenumLink);
    }

    /**
     * A copy with {@code endSize}, the pages linked at each end (below 1 counts as 1; a size past {@code total} prints
     * as {@code total} does).
     */
    public PaginateArgs withEndSize(int value) {
        return new PaginateArgs(
                base,
                format,
                total,
                current,
                showAll,
                value,
                midSize,
                prevNext,
                prevText,
                nextText,
                type,
                addArgs,
                addFragment,
                beforePageNumber,
                afterPageNumber,
                ariaCurrent,
                pagenumLink);
    }

    /**
     * A copy with {@code midSize}, the pages linked on each side of the current one (below 0 counts as 2; a size past
     * {@code total} prints as {@code total} does).
     */
    public PaginateArgs withMidSize(int value) {
        return new PaginateArgs(
                base,
                format,
                total,
                current,
                showAll,
                endSize,
                value,
                prevNext,
                prevText,
                nextText,
                type,
                addArgs,
                addFragment,
                beforePageNumber,
                afterPageNumber,
                ariaCurrent,
                pagenumLink);
    }

    /** A copy with {@code prevNext}: whether the previous and next links are printed. */
    public PaginateArgs withPrevNext(boolean value) {
        return new PaginateArgs(
                base,
                format,
                total,
                current,
                showAll,
                endSize,
                midSize,
                value,
                prevText,
                nextText,
                type,
                addArgs,
                addFragment,
                beforePageNumber,
                afterPageNumber,
                ariaCurrent,
                pagenumLink);
    }

    /** A copy with {@code prevText}, the previous link's HTML, written as it is. */
    public PaginateArgs withPrevText(String value) {
        return new PaginateArgs(
                base,
                format,
                total,
                current,
                showAll,
                endSize,
                midSize,
                prevNext,
                value,
                nextText,
                type,
                addArgs,
                addFragment,
                beforePageNumber,
                afterPageNumber,
                ariaCurrent,
                pagenumLink);
    }

    /** A copy with {@code nextText}, the next link's HTML, written as it is. */
    public PaginateArgs withNextText(String value) {
        return new PaginateArgs(
                base,
                format,
                total,
                current,
                showAll,
                endSize,
                midSize,
                prevNext,
                prevText,
                value,
                type,
                addArgs,
                addFragment,
                beforePageNumber,
                afterPageNumber,
                ariaCurrent,
                pagenumLink);
    }

    /**
     * A copy with {@code type}: {@code plain}, {@code list} or {@code array} (any other value prints as {@code plain}).
     */
    public PaginateArgs withType(String value) {
        return new PaginateArgs(
                base,
                format,
                total,
                current,
                showAll,
                endSize,
                midSize,
                prevNext,
                prevText,
                nextText,
                value,
                addArgs,
                addFragment,
                beforePageNumber,
                afterPageNumber,
                ariaCurrent,
                pagenumLink);
    }

    /**
     * A copy with {@code addArgs}, the query arguments added to every link before the request's own (values text,
     * nested maps or null, written as they are).
     */
    public PaginateArgs withAddArgs(Map<String, Object> value) {
        return new PaginateArgs(
                base,
                format,
                total,
                current,
                showAll,
                endSize,
                midSize,
                prevNext,
                prevText,
                nextText,
                type,
                value,
                addFragment,
                beforePageNumber,
                afterPageNumber,
                ariaCurrent,
                pagenumLink);
    }

    /** A copy with {@code addFragment}, the text added to the end of every link. */
    public PaginateArgs withAddFragment(String value) {
        return new PaginateArgs(
                base,
                format,
                total,
                current,
                showAll,
                endSize,
                midSize,
                prevNext,
                prevText,
                nextText,
                type,
                addArgs,
                value,
                beforePageNumber,
                afterPageNumber,
                ariaCurrent,
                pagenumLink);
    }

    /** A copy with {@code beforePageNumber}, the HTML printed before each page number. */
    public PaginateArgs withBeforePageNumber(String value) {
        return new PaginateArgs(
                base,
                format,
                total,
                current,
                showAll,
                endSize,
                midSize,
                prevNext,
                prevText,
                nextText,
                type,
                addArgs,
                addFragment,
                value,
                afterPageNumber,
                ariaCurrent,
                pagenumLink);
    }

    /** A copy with {@code afterPageNumber}, the HTML printed after each page number. */
    public PaginateArgs withAfterPageNumber(String value) {
        return new PaginateArgs(
                base,
                format,
                total,
                current,
                showAll,
                endSize,
                midSize,
                prevNext,
                prevText,
                nextText,
                type,
                addArgs,
                addFragment,
                beforePageNumber,
                value,
                ariaCurrent,
                pagenumLink);
    }

    /**
     * A copy with {@code ariaCurrent}, the current item's {@code aria-current} value (attribute-escaped when printed).
     */
    public PaginateArgs withAriaCurrent(String value) {
        return new PaginateArgs(
                base,
                format,
                total,
                current,
                showAll,
                endSize,
                midSize,
                prevNext,
                prevText,
                nextText,
                type,
                addArgs,
                addFragment,
                beforePageNumber,
                afterPageNumber,
                value,
                pagenumLink);
    }

    /**
     * A copy with {@code pagenumLink}, what {@code get_pagenum_link()} gives for the request (escaped, page 1), whose
     * query arguments, less those {@code format} sets, are added to every link; empty without a request.
     */
    public PaginateArgs withPagenumLink(String value) {
        return new PaginateArgs(
                base,
                format,
                total,
                current,
                showAll,
                endSize,
                midSize,
                prevNext,
                prevText,
                nextText,
                type,
                addArgs,
                addFragment,
                beforePageNumber,
                afterPageNumber,
                ariaCurrent,
                value);
    }
}
