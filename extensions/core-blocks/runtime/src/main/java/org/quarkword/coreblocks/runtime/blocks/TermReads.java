package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import io.quarkus.security.ForbiddenException;
import io.quarkus.security.UnauthorizedException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.Queried;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.core.TermId;
import org.quarkword.taxonomy.TermException;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;

/**
 * The term the term blocks (term-name, term-count, term-description) show, as WordPress finds it: the context's term
 * inside a term template, else the queried term of a category, tag or taxonomy archive. Every term comes as the viewer
 * may read it ({@link Terms#find}); a term the viewer may not read, or of a taxonomy that is not registered, is none.
 *
 * <p>A term-template item holds its term while its blocks render ({@link #withItem}), so a block of the item reads
 * that term without asking the database again, as WordPress's term query primes its term cache: the statements of a
 * term template grow with its query, never with its terms.
 */
final class TermReads {

    private TermReads() {}

    /** The term-template items being rendered, innermost first: one request's, a slot of its render scope. */
    private static final class Items {
        private final Deque<TermSnapshot> terms = new ArrayDeque<>();
    }

    /**
     * The term the term blocks show: {@code get_term(termId, taxonomy)} when the context sets both {@code termId} and
     * {@code taxonomy} (not null; the id read as {@link PhpValues#positiveId} reads it, and an empty taxonomy reading
     * the term by id alone), else the queried term on a term archive; empty otherwise, or when the viewer may not read
     * it.
     */
    static Optional<TermSnapshot> term(BlockRenderContext context, RenderScope scope, Terms terms) {
        Objects.requireNonNull(context, "context");
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(terms, "terms");
        if (hasContextTerm(context)) {
            return contextTerm(context, scope, terms);
        }
        return queried(scope, terms);
    }

    /** Whether the context sets both {@code termId} and {@code taxonomy} (PHP's {@code isset}: not null). */
    static boolean hasContextTerm(BlockRenderContext context) {
        JsonNode id = context.blockContext().get("termId");
        JsonNode taxonomy = context.blockContext().get("taxonomy");
        return id != null && !id.isNull() && taxonomy != null && !taxonomy.isNull();
    }

    /** The context's term, from the running items when one of them holds it, else read. */
    static Optional<TermSnapshot> contextTerm(BlockRenderContext context, RenderScope scope, Terms terms) {
        long id = PhpValues.positiveId(context.blockContext().get("termId"));
        JsonNode taxonomyNode = context.blockContext().get("taxonomy");
        if (id <= 0 || taxonomyNode == null || !taxonomyNode.isTextual()) {
            return Optional.empty();
        }
        String taxonomy = taxonomyNode.textValue();
        Optional<TermSnapshot> held = held(scope, id, taxonomy);
        if (held.isPresent()) {
            return held;
        }
        try {
            return taxonomy.isEmpty() ? terms.find(TermId.of(id)) : terms.find(TermId.of(id), taxonomy);
        } catch (UnauthorizedException | ForbiddenException | TermException refused) {
            return Optional.empty();
        }
    }

    /**
     * The term {@code id} of {@code taxonomy} (of any taxonomy when empty) when a running term-template item holds it,
     * the innermost first; empty otherwise. The held term was read for this request's viewer.
     */
    static Optional<TermSnapshot> held(RenderScope scope, long id, String taxonomy) {
        for (TermSnapshot held : scope.slot(Items.class, Items::new).terms) {
            if (held.id().value() == id
                    && (taxonomy.isEmpty() || held.taxonomy().equals(taxonomy))) {
                return Optional.of(held);
            }
        }
        return Optional.empty();
    }

    /** The queried term of a category, tag or taxonomy archive, as the viewer may read it. */
    static Optional<TermSnapshot> queried(RenderScope scope, Terms terms) {
        Optional<Queried> queried = scope.mainQuery().flatMap(MainQuery::queried);
        if (!(queried.orElse(null) instanceof Queried.Term term)) {
            return Optional.empty();
        }
        try {
            return terms.find(term.term(), term.taxonomy());
        } catch (UnauthorizedException | ForbiddenException | TermException refused) {
            return Optional.empty();
        }
    }

    /** Runs {@code work}, a term-template item's render, with {@code term} held for the blocks of the item. */
    static <T> T withItem(RenderScope scope, TermSnapshot term, Supplier<T> work) {
        Deque<TermSnapshot> items = scope.slot(Items.class, Items::new).terms;
        items.push(Objects.requireNonNull(term, "term"));
        try {
            return work.get();
        } finally {
            items.pop();
        }
    }
}
