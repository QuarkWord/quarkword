package org.quarkword.blocksrender.runtime.supports;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.jboss.logging.Logger;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.blocksrender.ForBlock;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.lib.wphtml.TagQuery;

/**
 * WordPress's {@code wp_restore_group_inner_container} ({@code render_block_core/group}): for a theme without a
 * theme.json, a group that is not a flex or grid layout and whose markup is not already wrapped gets its content
 * wrapped in {@code <div class="wp-block-group__inner-container">}, and its layout classes move there.
 *
 * <p>The steps are WordPress's, on the markup as text. Already wrapped: at the very start, after white space, an
 * opening {@code <tag} (the {@code tagName} attribute, {@code div} by default) whose text up to the first {@code >}
 * holds {@code wp-block-group} followed by white space or {@code "}, then, after white space, an opening {@code <div}
 * holding {@code wp-block-group__inner-container} the same way. Otherwise: every class containing {@code is-layout-}
 * is taken off the first tag with the class {@code wp-block-group}; then, from the start of a line, an opening
 * {@code <tag} whose text up to the first {@code >} holds {@code wp-block-group} and the last {@code </tag>} that only
 * white space separates from the end of a line enclose the wrapped part; then the classes taken off go on the first
 * tag with the class {@code wp-block-group__inner-container}. Tag names and class texts compare case-sensitively,
 * white space is ASCII ({@code \s}). Without such an opener and closer nothing is wrapped and the moved classes are
 * lost, as in WordPress. The scan is linear in the markup, so a size WordPress's regular expressions give up on is
 * still wrapped.
 */
@ApplicationScoped
@ForBlock("core/group")
@Priority(SupportOrder.GROUP_RESTORE)
public class GroupInnerContainerFilter implements BlockOutputFilter {

    private static final Logger LOG = Logger.getLogger(GroupInnerContainerFilter.class);

    static final String INNER_CONTAINER = "wp-block-group__inner-container";
    private static final String GROUP = "wp-block-group";
    private static final String LAYOUT_MARK = "is-layout-";

    private final GlobalSettings settings;

    @Inject
    public GroupInnerContainerFilter(GlobalSettings settings) {
        this.settings = Objects.requireNonNull(settings, "settings");
    }

    @Override
    public String filter(String content, Block parsed, BlockInstance block, RenderScope scope) {
        if (SettingsSnapshot.of(scope, settings).themeHasThemeJson()) {
            return content;
        }
        JsonNode tagName = parsed.attributes().get("tagName");
        String tag;
        if (!Supports.isSet(tagName)) {
            tag = "div";
        } else if (tagName.isContainerNode()) {
            // WordPress's preg_quote stops with a type error on an array
            LOG.debugf("wp_restore_group_inner_container: the tagName of %s is not a string", parsed.name());
            return content;
        } else {
            tag = PhpText.scalar(tagName);
        }
        JsonNode layoutType = LayoutStyle.at(parsed.attributes().get("layout"), "type");
        if (layoutType != null
                && layoutType.isTextual()
                && ("flex".equals(layoutType.textValue()) || "grid".equals(layoutType.textValue()))) {
            return content;
        }
        if (alreadyWrapped(content, tag)) {
            return content;
        }
        List<String> moved = new ArrayList<>();
        String current = content;
        HtmlTagProcessor processor = new HtmlTagProcessor(content);
        if (processor.nextTag(TagQuery.ofClass(GROUP))) {
            for (String name : processor.classList()) {
                if (name.contains(LAYOUT_MARK)) {
                    moved.add(name);
                }
            }
            if (!moved.isEmpty()) {
                moved.forEach(processor::removeClass);
                current = processor.getUpdatedHtml();
            }
        }
        String wrapped = wrap(current, tag);
        if (moved.isEmpty()) {
            return wrapped;
        }
        HtmlTagProcessor inner = new HtmlTagProcessor(wrapped);
        if (!inner.nextTag(TagQuery.ofClass(INNER_CONTAINER))) {
            return wrapped;
        }
        moved.forEach(inner::addClass);
        return inner.getUpdatedHtml();
    }

    /**
     * Whether the markup starts, after white space, with the group opener holding {@code wp-block-group} and then,
     * after white space, a {@code div} opener holding {@code wp-block-group__inner-container}, each followed by white
     * space or {@code "}.
     */
    static boolean alreadyWrapped(String content, String tag) {
        int at = skipSpace(content, 0);
        int end = opener(content, at, tag, GROUP, true);
        if (end < 0) {
            return false;
        }
        at = skipSpace(content, end);
        return opener(content, at, "div", INNER_CONTAINER, true) >= 0;
    }

    /**
     * The markup with the part between the first group opener at the start of a line and the last qualifying
     * {@code </tag>} wrapped in the inner container; the markup as it is when there is none.
     */
    static String wrap(String content, String tag) {
        String closer = "</" + tag + ">";
        int close = lastCloser(content, closer);
        if (close < 0) {
            return content;
        }
        Finder finder = new Finder(content);
        int lineStart = 0;
        int lastOpener = -1;
        while (lineStart >= 0) {
            int at = skipSpace(content, lineStart);
            if (at > lastOpener) {
                lastOpener = at;
                int end = opener(content, at, tag, GROUP, false, finder);
                if (end == NO_TAG_END) {
                    return content;
                }
                if (end >= 0) {
                    if (end > close) {
                        return content;
                    }
                    return content.substring(0, end)
                            + "<div class=\"" + INNER_CONTAINER + "\">"
                            + content.substring(end, close)
                            + "</div>"
                            + content.substring(close);
                }
            }
            int newline = content.indexOf('\n', Math.max(lineStart, at));
            lineStart = newline < 0 ? -1 : newline + 1;
        }
        return content;
    }

    /** No {@code >} after the opener's name: no later opener can end either. */
    private static final int NO_TAG_END = -2;

    /**
     * Forward searches whose start only grows, each answered from the last one while it still lies ahead, so that
     * the line-by-line opener scan stays linear.
     */
    private static final class Finder {
        private final String content;
        private int gtFrom = Integer.MAX_VALUE;
        private int gt = -1;
        private String mark;
        private int markFrom = Integer.MAX_VALUE;
        private int markAt = -1;

        Finder(String content) {
            this.content = content;
        }

        /** The first {@code >} at or after {@code from}, -1 when there is none. */
        int gt(int from) {
            if (from < gtFrom || (gt >= 0 && from > gt)) {
                gtFrom = from;
                gt = content.indexOf('>', from);
            }
            return gt;
        }

        /** The first {@code text} at or after {@code from}, -1 when there is none. */
        int mark(String text, int from) {
            if (!text.equals(mark) || from < markFrom || (markAt >= 0 && from > markAt)) {
                mark = text;
                markFrom = from;
                markAt = content.indexOf(text, from);
            }
            return markAt;
        }
    }

    /**
     * The position after the {@code >} of an opener {@code <tag} at {@code at} (a word boundary after the name) whose
     * text up to that first {@code >} holds {@code mark} (followed by white space or {@code "} when {@code strict});
     * -1 when there is none there.
     */
    private static int opener(String content, int at, String tag, String mark, boolean strict) {
        return opener(content, at, tag, mark, strict, new Finder(content));
    }

    private static int opener(String content, int at, String tag, String mark, boolean strict, Finder finder) {
        String open = "<" + tag;
        if (!content.startsWith(open, at)) {
            return -1;
        }
        int nameEnd = at + open.length();
        boolean before = word(open.charAt(open.length() - 1));
        boolean after = nameEnd < content.length() && word(content.charAt(nameEnd));
        if (before == after) {
            return -1;
        }
        int gt = finder.gt(nameEnd);
        if (gt < 0) {
            return NO_TAG_END;
        }
        int from = nameEnd;
        while (true) {
            int found = finder.mark(mark, from);
            if (found < 0 || found + mark.length() > gt) {
                return -1;
            }
            if (!strict) {
                return gt + 1;
            }
            int next = found + mark.length();
            if (next < gt && (space(content.charAt(next)) || content.charAt(next) == '"')) {
                return gt + 1;
            }
            from = found + 1;
        }
    }

    /**
     * The start of the last {@code closer} after which only white space comes before the end of the markup or a line
     * feed; -1 when there is none.
     */
    private static int lastCloser(String content, String closer) {
        int from = content.length();
        while (from >= 0) {
            int found = content.lastIndexOf(closer, from);
            if (found < 0) {
                return -1;
            }
            int i = found + closer.length();
            while (true) {
                if (i >= content.length() || content.charAt(i) == '\n') {
                    return found;
                }
                if (!space(content.charAt(i))) {
                    break;
                }
                i++;
            }
            from = found - 1;
        }
        return -1;
    }

    private static int skipSpace(String content, int at) {
        int i = at;
        while (i < content.length() && space(content.charAt(i))) {
            i++;
        }
        return i;
    }

    /** PCRE's {@code \s} without Unicode: space, TAB, LF, VT, FF and CR. */
    private static boolean space(char ch) {
        return ch == ' ' || ch == '\t' || ch == '\n' || ch == '\u000B' || ch == '\f' || ch == '\r';
    }

    /** PCRE's word character without Unicode. */
    private static boolean word(char ch) {
        return (ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z') || (ch >= '0' && ch <= '9') || ch == '_';
    }
}
