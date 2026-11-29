package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderPost;
import org.quarkword.lib.wpstyleengine.StyleStores;

/** The render scope outside a container: the counters of RP18, the post stack and the standalone scope of DC7. */
class RenderScopeTest {

    static RenderPost post(long id) {
        return new RenderPost(new PostId(id), "post", "publish", Optional.empty(), "c", "", "", Map.of());
    }

    @Test
    void withPostRestoresOnThrow() {
        RequestRenderScope scope = new RequestRenderScope();
        RenderPost outer = post(7);
        RenderPost inner = post(8);
        assertThat(scope.currentPost()).isEmpty();
        scope.withPost(Optional.of(outer), () -> {
            assertThat(scope.currentPost()).contains(outer);
            assertThatThrownBy(() -> scope.withPost(Optional.of(inner), () -> {
                        assertThat(scope.currentPost()).contains(inner);
                        throw new IllegalStateException("boom");
                    }))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("boom");
            assertThat(scope.currentPost()).contains(outer);
            // a callback that sets the global post to null is restored too (RP-G23)
            assertThat(scope.withPost(Optional.empty(), () -> scope.currentPost()))
                    .isEmpty();
            assertThat(scope.currentPost()).contains(outer);
            return null;
        });
        assertThat(scope.currentPost()).isEmpty();
    }

    @Test
    void freshScopeOutsideARequest() {
        StyleStores first = ScopeAccess.run(() -> ScopeAccess.current().styleStores());
        StyleStores second = ScopeAccess.run(() -> ScopeAccess.current().styleStores());
        assertThat(first).isNotSameAs(second);
        // nested calls share the outermost call's scope
        List<StyleStores> nested = ScopeAccess.run(() -> List.of(
                ScopeAccess.current().styleStores(),
                ScopeAccess.run(() -> ScopeAccess.current().styleStores())));
        assertThat(nested.get(0)).isSameAs(nested.get(1));
        assertThatThrownBy(ScopeAccess::current).isInstanceOf(IllegalStateException.class);
    }

    /** RP-G81: one shared counter for every prefix, and a separate counter per prefix for the prefixed ids. */
    @Test
    void countersFollowWordPress() {
        RequestRenderScope scope = new RequestRenderScope();
        assertThat(scope.uniqueId("x-")).isEqualTo("x-1");
        assertThat(scope.uniqueId("y-")).isEqualTo("y-2");
        assertThat(scope.uniqueId("a-")).isEqualTo("a-3");
        assertThat(scope.uniqueId("b-")).isEqualTo("b-4");
        assertThat(scope.uniqueId("")).isEqualTo("5");
        assertThat(scope.uniquePrefixedId("a-")).isEqualTo("a-1");
        assertThat(scope.uniquePrefixedId("a-")).isEqualTo("a-2");
        assertThat(scope.uniquePrefixedId("b-")).isEqualTo("b-1");
        assertThat(scope.uniquePrefixedId("wp-elements-")).isEqualTo("wp-elements-1");
        assertThat(scope.uniqueId("")).isEqualTo("6");
        assertThat(scope.nextGalleryInstance()).isEqualTo(1);
        assertThat(scope.nextGalleryInstance()).isEqualTo(2);
        assertThat(scope.blockToRender()).isEmpty();
        assertThat(scope.scriptDebug()).isFalse();
        assertThat(scope.styleStores()).isSameAs(scope.styleStores());
    }

    /** One instance per scope and type: the same type twice is one instance, another type another, a fresh scope starts empty. */
    @Test
    void slotsHoldOneInstancePerTypeAndScope() {
        RequestRenderScope scope = new RequestRenderScope();
        List<Integer> created = new java.util.ArrayList<>();
        StringBuilder first = scope.slot(StringBuilder.class, () -> {
            created.add(1);
            return new StringBuilder("a");
        });
        StringBuilder again = scope.slot(StringBuilder.class, () -> {
            created.add(2);
            return new StringBuilder("b");
        });
        assertThat(again).isSameAs(first);
        assertThat(first.toString()).isEqualTo("a");
        assertThat(created).containsExactly(1);
        java.util.ArrayDeque<?> other = scope.slot(java.util.ArrayDeque.class, java.util.ArrayDeque::new);
        assertThat(other).isNotSameAs(first);
        assertThat(scope.slot(java.util.ArrayDeque.class, java.util.ArrayDeque::new))
                .isSameAs(other);
        // the standalone scope of each ScopeAccess.run is its own
        StringBuilder one = ScopeAccess.run(() -> ScopeAccess.current().slot(StringBuilder.class, StringBuilder::new));
        StringBuilder two = ScopeAccess.run(() -> ScopeAccess.current().slot(StringBuilder.class, StringBuilder::new));
        assertThat(one).isNotSameAs(two);
        assertThat(ScopeAccess.run(() -> List.of(
                        ScopeAccess.current().slot(StringBuilder.class, StringBuilder::new),
                        ScopeAccess.run(() -> ScopeAccess.current().slot(StringBuilder.class, StringBuilder::new)))))
                .satisfies(nested -> assertThat(nested.get(0)).isSameAs(nested.get(1)));
        assertThatThrownBy(() -> scope.slot(Object.class, () -> null)).isInstanceOf(NullPointerException.class);
    }
}
