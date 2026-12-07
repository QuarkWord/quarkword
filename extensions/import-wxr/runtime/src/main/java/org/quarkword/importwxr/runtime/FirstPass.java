package org.quarkword.importwxr.runtime;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.quarkword.lib.wxr.WxrAuthor;
import org.quarkword.lib.wxr.WxrCategory;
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
     * @throws org.quarkword.lib.wxr.WxrException when a limit of {@code options} is exceeded
     * @throws UncheckedIOException when the file cannot be read
     */
    public static FirstPass read(Path file, WxrReadOptions options) {
        List<WxrAuthor> authors = new ArrayList<>();
        List<WxrCategory> categories = new ArrayList<>();
        List<WxrTag> tags = new ArrayList<>();
        List<WxrTerm> terms = new ArrayList<>();
        long items = 0;
        try (WxrReader reader = WxrReader.open(new BufferedInputStream(Files.newInputStream(file)), options)) {
            while (reader.hasNext()) {
                WxrEntry entry = reader.next();
                switch (entry) {
                    case WxrAuthor author -> authors.add(author);
                    case WxrCategory category -> categories.add(category);
                    case WxrTag tag -> tags.add(tag);
                    case WxrTerm term -> terms.add(term);
                    case WxrItem item -> items++;
                }
            }
            return new FirstPass(reader.site(), authors, categories, tags, terms, items, reader.problems());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
