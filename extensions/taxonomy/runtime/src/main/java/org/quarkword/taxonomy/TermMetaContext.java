package org.quarkword.taxonomy;

import io.quarkus.security.identity.SecurityIdentity;
import java.util.Objects;
import org.quarkword.core.TermId;

/**
 * What a {@link TermMetaSanitizer} is told: the term, its taxonomy, the key and the caller's identity (null when nobody
 * is authenticated, as outside a request).
 */
public record TermMetaContext(TermId term, String taxonomy, String key, SecurityIdentity identity) {

    public TermMetaContext {
        Objects.requireNonNull(term, "term");
        Objects.requireNonNull(taxonomy, "taxonomy");
        Objects.requireNonNull(key, "key");
    }
}
