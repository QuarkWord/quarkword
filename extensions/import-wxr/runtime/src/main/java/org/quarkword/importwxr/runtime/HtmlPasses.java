package org.quarkword.importwxr.runtime;

import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import org.quarkword.lib.wphtml.HtmlSpan;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.lib.wphtml.TokenType;

/**
 * Walks the HTML of a post with lib-wp-html's tag processor. Block delimiters, other comments and the content of
 * SCRIPT, STYLE, TEXTAREA, TITLE and the other special elements are never visited as text. A token that runs past the end
 * of the input, and everything after it, is left as it is.
 */
final class HtmlPasses {

    private static final String BOOKMARK = "text";

    private HtmlPasses() {}

    /**
     * Each text node's raw text through {@code edit}, which answers the replacement or null to keep it; every other byte
     * is kept.
     */
    static String texts(String html, UnaryOperator<String> edit) {
        HtmlTagProcessor processor = new HtmlTagProcessor(html);
        StringBuilder out = null;
        int copied = 0;
        while (processor.nextToken()) {
            if (processor.tokenType() != TokenType.TEXT || !processor.setBookmark(BOOKMARK)) {
                continue;
            }
            HtmlSpan span = processor.bookmarkSpan(BOOKMARK).orElseThrow();
            String raw = html.substring(span.start(), span.end());
            String replaced = edit.apply(raw);
            if (replaced == null || replaced.equals(raw)) {
                continue;
            }
            if (out == null) {
                out = new StringBuilder(html.length() + 64);
            }
            out.append(html, copied, span.start()).append(replaced);
            copied = span.end();
        }
        return out == null ? html : out.append(html, copied, html.length()).toString();
    }

    /**
     * Each opening tag passed to {@code visit}, which may change its attributes through the processor; the document with
     * those changes, written as the processor writes them.
     */
    static String openers(String html, Consumer<HtmlTagProcessor> visit) {
        HtmlTagProcessor processor = new HtmlTagProcessor(html);
        while (processor.nextToken()) {
            if (processor.tokenType() == TokenType.TAG && !processor.isTagCloser()) {
                visit.accept(processor);
            }
        }
        return processor.getUpdatedHtml();
    }
}
