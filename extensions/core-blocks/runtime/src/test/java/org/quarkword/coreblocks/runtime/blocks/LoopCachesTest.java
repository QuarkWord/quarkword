package org.quarkword.coreblocks.runtime.blocks;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.TaxonomyDefinition;
import org.quarkword.core.TermId;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.UserProfiles;
import org.quarkword.taxonomy.Taxonomies;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;

/**
 * A loop's primed terms serve only the viewer they were read for, and only while the request's post cache still holds
 * the read of the post that was primed: another viewer, or a post saved since, reads its terms itself.
 */
class LoopCachesTest {

    private static final PostId POST = PostId.of(7);

    private static final TermSnapshot NEWS =
            new TermSnapshot(TermId.of(3), SiteId.of(1), "category", "News", "news", "", Optional.empty(), 1, 0);

    /** The request's post cache as the scope keeps it: one read per viewer, and the viewer of the moment. */
    private static final class Cache {
        final Map<String, Optional<PostSnapshot>> reads = new HashMap<>();
        String viewer = "a";
    }

    @Test
    void primedTermsServeOnlyTheReadTheyWerePrimedFor() {
        Cache cache = new Cache();
        cache.reads.put("a", Optional.of(post()));
        cache.reads.put("b", Optional.of(post()));
        RenderScope scope = scope(cache);
        LoopCaches caches = LoopCaches.of(scope);
        caches.prime(scope, List.of(post()), users(), terms(), taxonomies());

        // the viewer it was primed for
        assertThat(caches.postTerms(scope, POST, "category")).contains(List.of(NEWS));
        // another viewer, whose own read of the post is another read: nothing primed
        cache.viewer = "b";
        assertThat(caches.postTerms(scope, POST, "category")).isEmpty();
        // a viewer who may not read the post: nothing primed
        cache.viewer = "c";
        assertThat(caches.postTerms(scope, POST, "category")).isEmpty();
        // the first viewer again, after a save in the request made the post cache read the post again
        cache.viewer = "a";
        assertThat(caches.postTerms(scope, POST, "category")).contains(List.of(NEWS));
        cache.reads.put("a", Optional.of(post()));
        assertThat(caches.postTerms(scope, POST, "category")).isEmpty();
    }

    private static PostSnapshot post() {
        return new PostSnapshot(
                POST,
                SiteId.of(1),
                "post",
                "publish",
                "seven",
                "Seven",
                "",
                "",
                Optional.empty(),
                Optional.empty(),
                0,
                Optional.empty(),
                Instant.EPOCH,
                Instant.EPOCH,
                "closed",
                "closed",
                "",
                false,
                "",
                Map.of(),
                0);
    }

    /** A scope whose post cache is {@code cache}, with one slot store. */
    private static RenderScope scope(Cache cache) {
        Map<Class<?>, Object> slots = new HashMap<>();
        return (RenderScope) Proxy.newProxyInstance(
                RenderScope.class.getClassLoader(), new Class<?>[] {RenderScope.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "slot":
                            return slots.computeIfAbsent((Class<?>) args[0], k -> ((Supplier<?>) args[1]).get());
                        case "post":
                            return cache.reads.getOrDefault(cache.viewer, Optional.empty());
                        case "primePosts":
                            return null;
                        default:
                            throw new UnsupportedOperationException(method.getName());
                    }
                });
    }

    private static UserProfiles users() {
        return (UserProfiles) Proxy.newProxyInstance(
                UserProfiles.class.getClassLoader(),
                new Class<?>[] {UserProfiles.class},
                (proxy, method, args) -> List.of());
    }

    private static Terms terms() {
        return (Terms) Proxy.newProxyInstance(
                Terms.class.getClassLoader(), new Class<?>[] {Terms.class}, (proxy, method, args) -> {
                    if (method.getName().equals("postTerms") && args[0] instanceof Collection<?>) {
                        return Map.of(POST, List.of(NEWS));
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
    }

    private static Taxonomies taxonomies() {
        return (Taxonomies) Proxy.newProxyInstance(
                Taxonomies.class.getClassLoader(), new Class<?>[] {Taxonomies.class}, (proxy, method, args) -> {
                    if (method.getName().equals("forType")) {
                        return List.of(TaxonomyDefinition.builder("category", List.of("post"))
                                .build());
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
    }
}
