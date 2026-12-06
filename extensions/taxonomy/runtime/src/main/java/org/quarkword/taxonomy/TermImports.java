package org.quarkword.taxonomy;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Objects;
import org.quarkword.core.TermId;

/**
 * The term writes an importer makes below the terms service. Every method needs the {@code import} capability on the
 * current site (else Quarkus's {@code ForbiddenException}, or {@code UnauthorizedException} for nobody) and a term of
 * the current site in a registered taxonomy ({@code invalid_term} otherwise); refusals come before any write and leave
 * the caller's transaction usable. Each joins the caller's transaction and takes the site's post lock and the term's
 * row lock.
 */
public interface TermImports {

    /** One meta row to add: a key and its value. */
    record MetaEntry(String key, JsonNode value) {

        public MetaEntry {
            Objects.requireNonNull(key, "key");
            Objects.requireNonNull(value, "value");
        }
    }

    /**
     * {@code add_term_meta} for each entry, in order, duplicates included, as WordPress's importer adds a term's meta:
     * every key, protected ones included. An entry whose key is empty or {@code "0"} is skipped, as WordPress skips it.
     * A key registered with a {@link TermMetaKeyProvider} is sanitized first by its sanitizer with the caller's
     * identity; any other key is stored as given. Returns how many rows were added.
     */
    int addMeta(TermId term, List<MetaEntry> entries);

    /**
     * As {@link #addMeta}, except that an entry whose value is refused does not fail the call: a value its registered
     * key's sanitizer refuses with {@link IllegalArgumentException}, or one that cannot be stored (JSON null, nested
     * too deep, a number out of range), is left out, and the other entries are added in one write. Returns the
     * entries left out, in the order given; an entry skipped for its key is not among them.
     */
    List<MetaEntry> addAcceptedMeta(TermId term, List<MetaEntry> entries);

    /**
     * Sets the term's parent, for a parent that an import met only after the term. The parent must be a term of the
     * same taxonomy and site ({@code missing_parent}), the taxonomy must be hierarchical
     * ({@code rest_taxonomy_not_hierarchical}), and the parent must not be the term or one of its descendants
     * ({@code term_parent_loop}, QuarkWord's code: the change would make a loop). Announced with {@link TermUpdated}.
     */
    void setParent(TermId term, TermId parent);
}
