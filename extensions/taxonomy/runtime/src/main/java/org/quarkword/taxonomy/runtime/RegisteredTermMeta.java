package org.quarkword.taxonomy.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import io.quarkus.arc.All;
import io.quarkus.arc.InstanceHandle;
import io.quarkus.runtime.Startup;
import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.persistence.runtime.JsonValues;
import org.quarkword.posts.runtime.Acting;
import org.quarkword.taxonomy.TermMetaContext;
import org.quarkword.taxonomy.TermMetaKey;
import org.quarkword.taxonomy.TermMetaKeyProvider;
import org.quarkword.taxonomy.TermSnapshot;

/**
 * The registered term meta keys, built at startup from every {@link TermMetaKeyProvider}, and the sanitizing that
 * WordPress's {@code sanitize_meta} applies to them: a key registered for the term's taxonomy, else one registered for
 * every taxonomy, runs its sanitizer with the caller's identity; any other key is stored as given.
 */
@Startup
@ApplicationScoped
public class RegisteredTermMeta {

    @Inject
    Acting acting;

    @Inject
    @All
    List<InstanceHandle<TermMetaKeyProvider>> providers;

    private Map<String, TermMetaKey> keys = Map.of();

    @PostConstruct
    void register() {
        List<InstanceHandle<TermMetaKeyProvider>> ordered = new ArrayList<>(providers);
        ordered.sort(
                Comparator.comparing(handle -> handle.getBean().getBeanClass().getName()));
        Map<String, TermMetaKey> registered = new HashMap<>();
        Map<String, String> scopes = new HashMap<>();
        for (InstanceHandle<TermMetaKeyProvider> provider : ordered) {
            for (TermMetaKey key : provider.get().termMetaKeys()) {
                Objects.requireNonNull(key, "term meta key");
                if (registered.putIfAbsent(id(key.taxonomy(), key.key()), key) != null) {
                    throw new IllegalStateException("QuarkWord: the term meta key " + key.key()
                            + " is registered more than once for "
                            + (key.taxonomy().isEmpty() ? "every taxonomy" : key.taxonomy()));
                }
                String other = scopes.putIfAbsent(key.key(), key.taxonomy());
                if (other != null && (other.isEmpty() || key.taxonomy().isEmpty())) {
                    throw new IllegalStateException("QuarkWord: the term meta key " + key.key()
                            + " is registered for every taxonomy and for "
                            + (other.isEmpty() ? key.taxonomy() : other));
                }
            }
        }
        keys = Map.copyOf(registered);
    }

    /** The key registered for the taxonomy, else for every taxonomy. */
    public Optional<TermMetaKey> find(String taxonomy, String key) {
        TermMetaKey own = keys.get(id(taxonomy, key));
        return Optional.ofNullable(own != null ? own : keys.get(id("", key)));
    }

    /**
     * The value a write of {@code key} on {@code term} stores: a registered key's sanitizer run once with the caller's
     * identity, then checked as storable; a JSON null from a sanitizer is refused with
     * {@link IllegalArgumentException}. An unregistered key's value is checked as storable only.
     */
    public JsonNode sanitize(TermSnapshot term, String key, JsonNode value) {
        Optional<TermMetaKey> registered = find(term.taxonomy(), key);
        if (registered.isEmpty()) {
            return JsonValues.requireStorable(value);
        }
        TermMetaContext context = new TermMetaContext(term.id(), term.taxonomy(), key, acting.identity());
        JsonNode sanitized =
                Objects.requireNonNull(registered.get().sanitizer().sanitize(value, context), "sanitized value");
        if (sanitized.isNull()) {
            throw new IllegalArgumentException("the sanitizer of the term meta key " + key + " returned JSON null");
        }
        return JsonValues.requireStorable(sanitized);
    }

    private static String id(String taxonomy, String key) {
        return taxonomy + "\u0000" + key;
    }
}
