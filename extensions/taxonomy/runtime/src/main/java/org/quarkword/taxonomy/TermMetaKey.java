package org.quarkword.taxonomy;

import java.util.Objects;

/**
 * A registered term meta key (WordPress's {@code register_term_meta}, for its sanitize callback): {@code taxonomy} is
 * the taxonomy the key belongs to, or "" for every taxonomy. Its sanitizer runs on every value written through
 * {@link TermMeta} and {@link TermImports}.
 */
public record TermMetaKey(String key, String taxonomy, TermMetaSanitizer sanitizer) {

    public TermMetaKey {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(taxonomy, "taxonomy");
        Objects.requireNonNull(sanitizer, "sanitizer");
        if (key.isEmpty() || key.equals("0")) {
            throw new IllegalArgumentException("a meta key cannot be empty or \"0\"");
        }
    }
}
