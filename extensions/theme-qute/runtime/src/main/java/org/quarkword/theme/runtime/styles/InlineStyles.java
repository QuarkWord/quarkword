package org.quarkword.theme.runtime.styles;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.quarkword.blocksrender.StyleSource.RegisteredStyle;
import org.quarkword.blocksrender.StyleSource.StyleFile;

/**
 * WordPress's {@code wp_maybe_inline_styles}: which queued stylesheets print inline instead of as a link. The
 * candidates are the queued handles, each once, that are registered with a file and a {@code src} and not printed
 * yet; they are taken by file size, smallest first (equal sizes in queue order), and inlined while the running total
 * stays within the limit, stopping at the first that would pass it. A file that can no longer be read is left out
 * and counts for nothing; only the admitted files are read.
 */
final class InlineStyles {

    private InlineStyles() {}

    private record Candidate(String handle, String src, StyleFile file, long size) {}

    /**
     * The inlined handles of {@code queue}, each with its file's text, its relative {@code url()} references rewritten
     * against its {@code src}; in the order they were taken.
     */
    static Map<String, String> inline(
            List<String> queue,
            Function<String, Optional<RegisteredStyle>> registered,
            long limit,
            Set<String> printed) {
        List<Candidate> candidates = new ArrayList<>();
        for (String handle : new LinkedHashSet<>(queue)) {
            if (handle == null || printed.contains(handle)) {
                continue;
            }
            Optional<RegisteredStyle> style = registered.apply(handle);
            if (style.isEmpty()
                    || style.get().src().isEmpty()
                    || style.get().path().isEmpty()) {
                continue;
            }
            StyleFile file = style.get().path().get();
            candidates.add(new Candidate(handle, style.get().src().get(), file, Math.max(0, file.size())));
        }
        // a stable sort: equal sizes keep the queue's order
        candidates.sort(Comparator.comparingLong(Candidate::size));
        Map<String, String> inlined = new LinkedHashMap<>();
        long total = 0;
        for (Candidate candidate : candidates) {
            if (total + candidate.size() > limit) {
                break;
            }
            Optional<String> text;
            try {
                text = candidate.file().text();
            } catch (RuntimeException e) {
                text = Optional.empty();
            }
            if (text == null || text.isEmpty()) {
                continue;
            }
            total += candidate.size();
            inlined.put(candidate.handle(), RelativeCssLinks.normalize(text.get(), candidate.src()));
        }
        return inlined;
    }
}
