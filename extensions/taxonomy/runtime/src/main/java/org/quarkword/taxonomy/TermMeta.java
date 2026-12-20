package org.quarkword.taxonomy;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import org.quarkword.core.TermId;

/**
 * Term meta of the current site, as WordPress's term meta functions behave: each key holds a list of values, in order.
 * A key that is empty or "0" is refused with false, as WordPress refuses it. A key registered with a
 * {@link TermMetaKeyProvider} is sanitized first, as {@code add_term_meta} sanitizes it. Reads follow the read rule of
 * {@link Terms#find(TermId)}: anyone for a taxonomy that is publicly queryable or shown in REST, otherwise the
 * taxonomy's {@code assign_terms}. Writes need {@code edit_term} on the term; keys WordPress's
 * {@code is_protected_meta} holds protected (see the posts module's {@code MetaRows.protectedKey}) are written only by
 * the system identity. A term that is
 * missing, of another site or of a taxonomy that is not registered is {@code invalid_term}. Refusals come before any
 * write and leave the caller's transaction usable.
 *
 * <p>Values are matched exactly, as the JSON values they are stored as (see the posts module's {@code PostMeta}).
 */
public interface TermMeta {

    /** Every key with its values, in order. */
    Map<String, List<JsonNode>> all(TermId term);

    /** The values of {@code key}, in order; an empty key has none (use {@link #all}). */
    List<JsonNode> get(TermId term, String key);

    /** {@code add_term_meta}: appends a value; with {@code unique}, false when the key has a value already. */
    boolean add(TermId term, String key, JsonNode value, boolean unique);

    /** {@code delete_term_meta}: removes every value of the key; false when it had none. */
    boolean delete(TermId term, String key);
}
