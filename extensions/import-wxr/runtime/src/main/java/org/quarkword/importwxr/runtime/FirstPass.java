package org.quarkword.importwxr.runtime;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.quarkword.lib.wxr.WxrAuthor;
import org.quarkword.lib.wxr.WxrBytes;
import org.quarkword.lib.wxr.WxrCategory;
import org.quarkword.lib.wxr.WxrDoctype;
import org.quarkword.lib.wxr.WxrEntry;
import org.quarkword.lib.wxr.WxrItem;
import org.quarkword.lib.wxr.WxrProblem;
import org.quarkword.lib.wxr.WxrReadOptions;
import org.quarkword.lib.wxr.WxrReader;
import org.quarkword.lib.wxr.WxrSite;
import org.quarkword.lib.wxr.WxrTag;
import org.quarkword.lib.wxr.WxrTerm;

/**
 * What the first pass over an export finds: the channel fields, the authors and the three term groups in file order,
 * how many items follow, and what the reader had to repair on the way. Terms are few, so they are kept; items are only
 * counted, and the item pass reads them again from the file. A job computes it again from its spooled file whenever it
 * starts or resumes.
 *
 * <p>A file WordPress's importer refuses is refused here, before anything is written ({@link NotWxr}): one that is not
 * an RSS channel; one without a WXR version, or with one that is not {@code <digits>.<digits>} (a version written after
 * the first entry counts, as there); and one with a DOCTYPE that has an internal subset, is not written in upper case
 * or follows a byte-order mark. A plain DOCTYPE before the root is read past; one inside the document ends the reading
 * there (see {@link ImportContext#readOptions()}). An entry that the end of a cut-off file broke in two is left out, as
 * that importer leaves it out, except an item whose first meta row or comment had begun, which it imports. The
 * authors and the base site URL get U+FFFD for bytes that are not UTF-8; items and terms are sorted out where they
 * are imported. A file that lists more authors and term definitions than the job allows is refused too, before
 * anything is written ({@link TooManyDefinitions}), as they are all kept.
 *
 * @param repairs what the reader repaired or noticed in the whole file, in file order: at most the thousand it keeps,
 *     then its marker for the rest
 */
public record FirstPass(
        WxrSite site,
        List<WxrAuthor> authors,
        List<WxrCategory> categories,
        List<WxrTag> tags,
        List<WxrTerm> terms,
        long items,
        List<WxrProblem> repairs) {

    public FirstPass {
        authors = List.copyOf(authors);
        categories = List.copyOf(categories);
        tags = List.copyOf(tags);
        terms = List.copyOf(terms);
        repairs = List.copyOf(repairs);
    }

    /** The export's base site URL, or an empty string when it names none: the source of the job's map rows. */
    public String baseSiteUrl() {
        return site.baseSiteUrl() == null ? "" : site.baseSiteUrl();
    }

    /**
     * Reads {@code file} once.
     *
     * @throws NotWxr when the file is not an export WordPress's importer reads
     * @throws org.quarkword.lib.wxr.WxrException when a limit of {@code options} is exceeded
     * @throws UncheckedIOException when the file cannot be read
     */
    public static FirstPass read(Path file, WxrReadOptions options) {
        return read(file, options, Integer.MAX_VALUE);
    }

    /**
     * Reads {@code file} once, keeping at most {@code maxDefinitions} authors and term definitions.
     *
     * @throws NotWxr when the file is not an export WordPress's importer reads
     * @throws TooManyDefinitions when the file lists more than {@code maxDefinitions} authors and term definitions
     * @throws org.quarkword.lib.wxr.WxrException when a limit of {@code options} is exceeded
     * @throws UncheckedIOException when the file cannot be read
     */
    public static FirstPass read(Path file, WxrReadOptions options, int maxDefinitions) {
        long definitions = 0;
        List<WxrAuthor> authors = new ArrayList<>();
        List<WxrCategory> categories = new ArrayList<>();
        List<WxrTag> tags = new ArrayList<>();
        List<WxrTerm> terms = new ArrayList<>();
        long items = 0;
        try (WxrReader reader = WxrReader.open(new BufferedInputStream(Files.newInputStream(file)), options)) {
            // what the start of the file shows is refused before the file is read further
            boolean more = reader.hasNext();
            refuseUnlessWxr(reader);
            while (more) {
                WxrEntry entry = reader.next();
                if (!reader.cutOff() || (entry instanceof WxrItem && reader.cutAfterRows())) {
                    if (!(entry instanceof WxrItem) && ++definitions > maxDefinitions) {
                        throw new TooManyDefinitions(maxDefinitions);
                    }
                    switch (entry) {
                        case WxrAuthor author -> authors.add(replaced(author));
                        case WxrCategory category -> categories.add(category);
                        case WxrTag tag -> tags.add(tag);
                        case WxrTerm term -> terms.add(term);
                        case WxrItem item -> items++;
                    }
                }
                more = reader.hasNext();
            }
            refuseUnlessWxr(reader);
            WxrSite site = reader.site();
            List<WxrProblem> repairs = reader.problems();
            String version = site.wxrVersion();
            if (version == null) {
                throw new NotWxr(first(repairs, WxrProblem.Kind.VERSION_MISSING, "no wp:wxr_version"));
            }
            if (!validVersion(version)) {
                throw new NotWxr(first(repairs, WxrProblem.Kind.VERSION_INVALID, "wp:wxr_version is invalid"));
            }
            // a version after the first entry is WordPress's version all the same: no repair to report
            repairs = repairs.stream()
                    .filter(repair -> repair.kind() != WxrProblem.Kind.VERSION_MISSING)
                    .toList();
            WxrSite cleaned = new WxrSite(
                    WxrBytes.replaced(site.title()),
                    WxrBytes.replaced(site.link()),
                    WxrBytes.replaced(site.description()),
                    WxrBytes.replaced(site.pubDate()),
                    WxrBytes.replaced(site.language()),
                    version,
                    WxrBytes.replaced(site.baseSiteUrl()),
                    WxrBytes.replaced(site.baseBlogUrl()),
                    WxrBytes.replaced(site.generator()));
            return new FirstPass(cleaned, authors, categories, tags, terms, items, repairs);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** {@code author} with U+FFFD for every byte that is not UTF-8. */
    private static WxrAuthor replaced(WxrAuthor author) {
        return new WxrAuthor(
                author.id(),
                WxrBytes.replaced(author.login()),
                WxrBytes.replaced(author.email()),
                WxrBytes.replaced(author.displayName()),
                WxrBytes.replaced(author.firstName()),
                WxrBytes.replaced(author.lastName()),
                author.rawFields());
    }

    /** The first repair of {@code kind}, or one without a place when the reader stored none. */
    private static WxrProblem first(List<WxrProblem> repairs, WxrProblem.Kind kind, String detail) {
        for (WxrProblem repair : repairs) {
            if (repair.kind() == kind) {
                return repair;
            }
        }
        return new WxrProblem(kind, -1, -1, detail);
    }

    /**
     * Throws {@link NotWxr} when what {@code reader} read so far makes the file one WordPress's importer refuses: no RSS
     * channel, or a DOCTYPE before the root with an internal subset, not in upper case, or after a byte-order mark.
     */
    private static void refuseUnlessWxr(WxrReader reader) {
        for (WxrProblem problem : reader.problems()) {
            if (problem.kind() == WxrProblem.Kind.NOT_WXR) {
                throw new NotWxr(problem);
            }
        }
        for (WxrDoctype doctype : reader.doctypes()) {
            if (!doctype.inDocument()
                    && (doctype.internalSubset() || !doctype.upperCase() || doctype.afterByteOrderMark())) {
                throw new NotWxr(new WxrProblem(
                        WxrProblem.Kind.DOCTYPE,
                        doctype.line(),
                        doctype.column(),
                        "a DOCTYPE with an internal subset, not in upper case or after a byte-order mark"));
            }
        }
    }

    /** Whether {@code version}, trimmed as PHP trims, is digits, a dot and digits. */
    static boolean validVersion(String version) {
        int from = 0;
        int to = version.length();
        while (from < to && isPhpSpace(version.charAt(from))) {
            from++;
        }
        while (to > from && isPhpSpace(version.charAt(to - 1))) {
            to--;
        }
        int dot = version.indexOf('.', from);
        if (dot < 0 || dot >= to) {
            return false;
        }
        return digits(version, from, dot) && digits(version, dot + 1, to);
    }

    private static boolean isPhpSpace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\0' || c == '\u000B';
    }

    private static boolean digits(String text, int from, int to) {
        if (from >= to) {
            return false;
        }
        for (int i = from; i < to; i++) {
            char c = text.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    /**
     * A file that lists more authors and term definitions than {@code quarkword.import.max-definitions}: refused by the
     * first pass, before any phase writes. WordPress's importer has no such limit.
     */
    public static final class TooManyDefinitions extends RuntimeException {

        private final int limit;

        TooManyDefinitions(int limit) {
            super("more than " + limit + " authors and term definitions", null, false, false);
            this.limit = limit;
        }

        /** The most authors and term definitions the job allowed. */
        public int limit() {
            return limit;
        }
    }

    /**
     * A file WordPress's importer refuses (it says {@value #MESSAGE}): not an RSS channel, without a WXR version, or
     * with a DOCTYPE it does not read past. Thrown by the first pass, before any phase writes.
     */
    public static final class NotWxr extends RuntimeException {

        /** What WordPress's importer says of such a file. */
        public static final String MESSAGE =
                "This does not appear to be a WXR file, missing/invalid WXR version number";

        private final transient WxrProblem problem;

        NotWxr(WxrProblem problem) {
            super(MESSAGE + " (" + problem.kind() + ")", null, false, false);
            this.problem = problem;
        }

        /** The repair that refused the file, with its line and column (-1 when unknown). */
        public WxrProblem problem() {
            return problem;
        }
    }
}
