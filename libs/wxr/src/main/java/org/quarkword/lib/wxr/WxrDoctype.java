package org.quarkword.lib.wxr;

/**
 * A DOCTYPE the reader met (and never processed: no DTD is read, no entity defined, nothing fetched), with what the
 * WordPress Importer's parsers make of it. They read past a DOCTYPE without an internal subset before the root; they
 * refuse an internal subset, even an empty one, a DOCTYPE not written in upper case, and one after a byte-order mark;
 * and they stop at a DOCTYPE inside the document.
 *
 * @param line where it begins, 1-based
 * @param column where it begins, 1-based
 * @param internalSubset whether it has an internal subset ({@code [ … ]})
 * @param upperCase whether it is written {@code <!DOCTYPE}
 * @param afterByteOrderMark whether the file began with a byte-order mark
 * @param inDocument whether it comes after the root element's start tag
 */
public record WxrDoctype(
        long line,
        long column,
        boolean internalSubset,
        boolean upperCase,
        boolean afterByteOrderMark,
        boolean inDocument) {}
