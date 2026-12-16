package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.core.PostId;
import org.quarkword.posts.PostLookups;
import org.quarkword.posts.PostSnapshot;

/**
 * The names navigations take, as WordPress gives them: the request's count of each name, kept in its render scope.
 *
 * <p>A navigation's name is its {@code ariaLabel} when that is text PHP does not call empty (so not {@code ""} or
 * {@code "0"}); else the stored title of the post its saved {@code ref} names, read as {@code get_post} reads it (an
 * empty value names the post being viewed), when that post is published, whatever its type; else {@code ""}. The name
 * reads the saved {@code ref} only, never a legacy {@code navigationMenuId}. A top-level navigation counts its name:
 * from the second use of a name in the request on, {@code " <n>"} is appended, the empty name included, so two unnamed
 * navigations are named {@code ""} and {@code " 2"}.
 */
final class NavigationNames {

    private final Map<String, Integer> seen = new HashMap<>();

    private NavigationNames() {}

    /** The request's counter. */
    static NavigationNames of(RenderScope scope) {
        return scope.slot(NavigationNames.class, NavigationNames::new);
    }

    /**
     * {@code get_unique_navigation_name}: {@code name}, with {@code " <n>"} appended when this is its n-th use in the
     * request (n from 2).
     */
    String unique(String name) {
        Objects.requireNonNull(name, "name");
        int count = seen.merge(name, 1, Integer::sum);
        return count > 1 ? name + " " + count : name;
    }

    /** The {@code ariaLabel} that names a navigation: text PHP does not call empty. */
    static Optional<String> label(JsonNode saved) {
        JsonNode label = saved.get("ariaLabel");
        return label != null && label.isTextual() && PhpValues.truthy(label)
                ? Optional.of(label.textValue())
                : Optional.empty();
    }

    /**
     * The published post a saved {@code ref} names, read as {@code get_post} reads it, whatever its type and whoever
     * views; empty when it names none or one that is not published.
     */
    static Optional<PostSnapshot> publishedRef(JsonNode ref, RenderScope scope, PostLookups lookups) {
        Optional<PostId> id = NavigationSources.named(ref, scope);
        if (id.isEmpty()
                || !lookups.typeAndStatus(id.get())
                        .map(stored -> stored.status().equals("publish"))
                        .orElse(false)) {
            return Optional.empty();
        }
        return scope.post(id.get());
    }
}
