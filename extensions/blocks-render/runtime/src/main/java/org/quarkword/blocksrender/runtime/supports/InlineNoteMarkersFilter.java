package org.quarkword.blocksrender.runtime.supports;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wphtml.HtmlSpan;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.lib.wphtml.TagQuery;

/**
 * WordPress's {@code wp_strip_inline_note_markers}, the second {@code render_block} callback: the
 * {@code <mark class="wp-note" …>} markers inline notes leave in the saved content are unwrapped when a block
 * renders, their text kept. Content without the bytes {@code wp-note} is returned as given. Otherwise every
 * {@code mark} opener and closer is visited with a stack: an opener pushes whether its first {@code class} attribute
 * holds the exact token {@code wp-note}, a closer pops, and a {@code true} removes that tag's bytes and nothing else.
 * Overlapping markup pairs by position, a stray closer stays, an unclosed opener goes, a self-closing flag is ignored,
 * text inside comments, attributes, {@code script}, {@code style}, {@code textarea} and {@code title} is not a tag, and
 * an incomplete tag at the end stops the walk with the earlier markers still removed. Every marker is removed however
 * many there are (README: WordPress leaves one behind above about a thousand in one block).
 */
@ApplicationScoped
@Priority(SupportOrder.INLINE_NOTES)
public class InlineNoteMarkersFilter implements BlockOutputFilter {

    static final String NOTE_CLASS = "wp-note";
    private static final String BOOKMARK = "here";
    private static final TagQuery MARKS = TagQuery.tag("mark").visitingClosers();

    @Override
    public String filter(String content, Block parsed, BlockInstance block, RenderScope scope) {
        return strip(content);
    }

    /** The content with its note markers unwrapped. */
    static String strip(String content) {
        Objects.requireNonNull(content, "content");
        if (!content.contains(NOTE_CLASS)) {
            return content;
        }
        // the processor queues no changes, so the bookmark spans are in the input's coordinates; the input is
        // spliced once at the end (never log or print the processor while the spans are held)
        HtmlTagProcessor processor = new HtmlTagProcessor(content);
        Deque<Boolean> open = new ArrayDeque<>();
        List<HtmlSpan> removals = new ArrayList<>();
        while (processor.nextTag(MARKS)) {
            boolean remove;
            if (processor.isTagCloser()) {
                Boolean note = open.pollFirst();
                remove = note != null && note;
            } else {
                boolean note = processor.hasClass(NOTE_CLASS);
                open.push(note);
                remove = note;
            }
            if (remove && processor.setBookmark(BOOKMARK)) {
                processor.bookmarkSpan(BOOKMARK).ifPresent(removals::add);
            }
        }
        if (removals.isEmpty()) {
            return content;
        }
        StringBuilder out = new StringBuilder(content.length());
        int at = 0;
        for (HtmlSpan span : removals) {
            out.append(content, at, span.start());
            at = span.end();
        }
        out.append(content, at, content.length());
        return out.toString();
    }
}
