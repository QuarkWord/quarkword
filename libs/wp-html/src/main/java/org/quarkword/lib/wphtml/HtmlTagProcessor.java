package org.quarkword.lib.wphtml;

import java.util.Objects;
import org.quarkword.lib.wpkses.Kses;

/**
 * WordPress's HTML tag processor ({@code WP_HTML_Tag_Processor}): a cursor that walks the tags and other tokens of an
 * HTML text, reads and changes their attributes and classes, and gives back the text with every change applied,
 * byte for byte as WordPress writes it.
 *
 * <p>A processor is mutable and not thread-safe: one caller owns it. The input string is never changed; edits are
 * queued and applied to a new document. URI attributes and their escaping come from the {@link Kses} instance the
 * processor was made with.
 */
public final class HtmlTagProcessor {

    private final String document;
    private final Kses kses;

    /** A processor over {@code html} that treats URI attributes as {@link Kses#wordPress()} does. */
    public HtmlTagProcessor(String html) {
        this(html, Kses.wordPress());
    }

    /** A processor over {@code html} whose URI attributes and URL escaping come from {@code kses}. */
    public HtmlTagProcessor(String html, Kses kses) {
        this.document = Objects.requireNonNull(html, "html");
        this.kses = Objects.requireNonNull(kses, "kses");
    }

    /** The document with every queued change applied. */
    public String getUpdatedHtml() {
        return document;
    }

    /** The same as {@link #getUpdatedHtml()}. */
    @Override
    public String toString() {
        return getUpdatedHtml();
    }

    /** The current document, which offsets and spans refer to. */
    String document() {
        return document;
    }

    /** The Kses instance that decides URI attributes and escapes their values. */
    Kses kses() {
        return kses;
    }
}
