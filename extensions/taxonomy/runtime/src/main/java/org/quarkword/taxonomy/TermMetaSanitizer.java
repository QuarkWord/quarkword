package org.quarkword.taxonomy;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * A registered term meta key's sanitize callback ({@code sanitize_term_meta_{key}}): runs on every value written, with
 * the caller in the context, and returns the value to store. Never null nor JSON null: return the value as it is to
 * leave it alone.
 */
@FunctionalInterface
public interface TermMetaSanitizer {

    JsonNode sanitize(JsonNode value, TermMetaContext context);
}
