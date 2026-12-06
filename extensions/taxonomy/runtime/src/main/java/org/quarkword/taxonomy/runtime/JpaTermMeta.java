package org.quarkword.taxonomy.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.security.ForbiddenException;
import io.quarkus.security.UnauthorizedException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteId;
import org.quarkword.core.TaxonomyDefinition;
import org.quarkword.core.TermId;
import org.quarkword.posts.runtime.Acting;
import org.quarkword.posts.runtime.MetaRows;
import org.quarkword.posts.runtime.PostLocks;
import org.quarkword.taxonomy.Taxonomies;
import org.quarkword.taxonomy.TermException;
import org.quarkword.taxonomy.TermMeta;

/**
 * Term meta on the term row's meta object, written under the site's post lock and the term's row lock. A write checks
 * the caller first, sanitizes the value, then takes the locks and checks again on the locked row; it changes the row
 * only after every check, so refusals throw without marking the caller's transaction for rollback.
 */
@ApplicationScoped
public class JpaTermMeta implements TermMeta {

    @Inject
    SiteContext site;

    @Inject
    Taxonomies taxonomies;

    @Inject
    TermRepository terms;

    @Inject
    PostLocks locks;

    @Inject
    Acting acting;

    @Inject
    TermCapabilityFacts facts;

    @Inject
    JpaTerms reads;

    @Inject
    TermWrites writes;

    @Inject
    RegisteredTermMeta registered;

    @Override
    @Transactional(
            dontRollbackOn = {IllegalArgumentException.class, ForbiddenException.class, UnauthorizedException.class})
    public Map<String, List<JsonNode>> all(TermId term) {
        return all(readable(term).meta);
    }

    @Override
    @Transactional(
            dontRollbackOn = {IllegalArgumentException.class, ForbiddenException.class, UnauthorizedException.class})
    public List<JsonNode> get(TermId term, String key) {
        Objects.requireNonNull(key, "key");
        return MetaRows.values(readable(term).meta, key);
    }

    @Override
    @Transactional(
            dontRollbackOn = {IllegalArgumentException.class, ForbiddenException.class, UnauthorizedException.class})
    public boolean add(TermId term, String key, JsonNode value, boolean unique) {
        Objects.requireNonNull(value, "value");
        return write(term, key, Optional.of(value), (meta, stored) -> MetaRows.add(meta, key, stored, unique));
    }

    @Override
    @Transactional(
            dontRollbackOn = {IllegalArgumentException.class, ForbiddenException.class, UnauthorizedException.class})
    public boolean delete(TermId term, String key) {
        return write(term, key, Optional.empty(), (meta, ignored) -> MetaRows.delete(meta, key));
    }

    /** A change of the meta object given the sanitized value (null when there is none); false when nothing changed. */
    @FunctionalInterface
    private interface Change {
        boolean apply(ObjectNode meta, JsonNode stored);
    }

    private boolean write(TermId term, String key, Optional<JsonNode> value, Change change) {
        Objects.requireNonNull(term, "term");
        Objects.requireNonNull(key, "key");
        SiteId siteId = site.siteId();
        TermEntity unlocked = stored(siteId, term);
        requireEdit(siteId, unlocked);
        acting.requireUnprotectedKey(key);
        if (!MetaRows.validKey(key)) {
            return false;
        }
        JsonNode stored = value.map(given -> registered.sanitize(unlocked.toSnapshot(), key, given))
                .orElse(null);
        TermEntity row = locked(siteId, term, unlocked.taxonomy);
        requireEdit(siteId, row);
        ObjectNode meta = MetaRows.copy(row.meta);
        if (!change.apply(meta, stored)) {
            return false;
        }
        return writes.written(() -> {
            row.meta = meta;
            terms.flush();
            return true;
        });
    }

    private void requireEdit(SiteId siteId, TermEntity row) {
        acting.require(siteId, "edit_term", Optional.of(facts.of(row.toSnapshot())));
    }

    /** The term of this site in a registered taxonomy, readable by the caller as {@code Terms.find} reads it. */
    private TermEntity readable(TermId term) {
        Objects.requireNonNull(term, "term");
        SiteId siteId = site.siteId();
        TermEntity row = stored(siteId, term);
        reads.requireReadable(siteId, taxonomies.find(row.taxonomy).orElseThrow(TermException::invalidTerm));
        return row;
    }

    /** The stored term of this site in a registered taxonomy, read without locks; else {@code invalid_term}. */
    TermEntity stored(SiteId siteId, TermId term) {
        TermEntity row = terms.findTerm(siteId, term).orElseThrow(TermException::invalidTerm);
        Optional<TaxonomyDefinition> taxonomy = taxonomies.find(row.taxonomy);
        if (taxonomy.isEmpty()) {
            throw TermException.invalidTerm();
        }
        return row;
    }

    /** The term under the site's post lock and its row lock, read again; it must still be of {@code taxonomy}. */
    TermEntity locked(SiteId siteId, TermId term, String taxonomy) {
        locks.lock(siteId);
        return terms.lockTerm(siteId, term)
                .filter(row -> row.taxonomy.equals(taxonomy))
                .orElseThrow(TermException::invalidTerm);
    }

    /** The meta object as a map of copies, keys in stored order. */
    static Map<String, List<JsonNode>> all(JsonNode meta) {
        Map<String, List<JsonNode>> all = new LinkedHashMap<>();
        if (meta != null && meta.isObject()) {
            meta.properties().forEach(entry -> all.put(entry.getKey(), MetaRows.values(meta, entry.getKey())));
        }
        return Collections.unmodifiableMap(all);
    }
}
