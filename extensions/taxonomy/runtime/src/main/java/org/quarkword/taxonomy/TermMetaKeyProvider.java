package org.quarkword.taxonomy;

import java.util.List;

/**
 * Registers term meta keys (WordPress's {@code register_term_meta}): CDI beans asked once, when term meta is first
 * used, in bean-class-name order. A key registered twice for one taxonomy, or both for every taxonomy and for one
 * taxonomy, fails with {@link IllegalStateException}. WordPress 7.1.3 registers no term meta key of its own.
 */
public interface TermMetaKeyProvider {

    List<TermMetaKey> termMetaKeys();
}
