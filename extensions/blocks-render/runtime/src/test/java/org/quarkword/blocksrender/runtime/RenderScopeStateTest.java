package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.quarkword.blocksrender.runtime.Bounded.bounded;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.InteractivityData;
import org.quarkword.blocksrender.PhpJsonEncode;
import org.quarkword.core.RenderContext;
import org.quarkword.core.SiteId;

/**
 * The request state a render scope keeps for the core renderers: PHP's {@code uniqid}, WordPress's static seen-id
 * guards, the loop flag, the outer render context and the interactivity collector. Expected merges are the values a
 * php run of WordPress 7.1.3 printed for {@code wp_interactivity_state} and {@code wp_interactivity_config}.
 */
class RenderScopeStateTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static ObjectNode object(String json) {
        try {
            return (ObjectNode) JSON.readTree(json);
        } catch (Exception e) {
            throw new IllegalArgumentException(json, e);
        }
    }

    private static String php(JsonNode value) {
        return PhpJsonEncode.encode(value);
    }

    @Test
    void uniqidNeverRepeats() {
        RequestRenderScope scope = new RequestRenderScope();
        Set<String> seen = new HashSet<>();
        String previous = "";
        for (int i = 0; i < 100_000; i++) {
            String id = scope.uniqid("p");
            assertThat(id).matches("p[0-9a-f]{13}");
            assertThat(seen.add(id)).as("a new id at call %d", i).isTrue();
            // PHP's shape: eight hex digits of seconds, then five of microseconds, so the text rises with time
            assertThat(id.substring(1)).isGreaterThan(previous);
            assertThat(Integer.parseInt(id.substring(9), 16)).isLessThan(1_000_000);
            previous = id.substring(1);
        }
        // the prefix is written as given, and an empty one gives the bare digits
        assertThat(scope.uniqid("")).matches("[0-9a-f]{13}");
        assertThat(scope.uniqid("wp-block-image-")).matches("wp-block-image-[0-9a-f]{13}");
        // another request starts from its own clock reading, not from this request's counter
        assertThat(new RequestRenderScope().uniqid("p")).matches("p[0-9a-f]{13}");
    }

    @Test
    void interactivityStateMergesAsWordPress() {
        InteractivityData data = new RequestRenderScope().interactivity();
        data.state("core/x", object("{\"a\":{\"b\":1}}"));
        assertThat(php(data.state("core/x", object("{\"a\":{\"c\":2}}")))).isEqualTo("{\"a\":{\"b\":1,\"c\":2}}");

        data = new RequestRenderScope().interactivity();
        data.state("core/x", object("{\"l\":[1,2]}"));
        assertThat(php(data.state("core/x", object("{\"l\":[3]}")))).isEqualTo("{\"l\":[3,2]}");

        // a scalar replaces a map, a map replaces a scalar, a list merges into a map by its indexes, null is a value
        data = new RequestRenderScope().interactivity();
        data.state("core/x", object("{\"s\":{\"k\":1},\"t\":\"v\",\"m\":{\"x\":1}}"));
        assertThat(php(data.state("core/x", object("{\"s\":\"flat\",\"t\":{\"n\":2},\"m\":[5],\"z\":null}"))))
                .isEqualTo("{\"s\":\"flat\",\"t\":{\"n\":2},\"m\":{\"x\":1,\"0\":5},\"z\":null}");

        // an empty state reads; an unknown namespace is empty; namespaces are apart
        data = new RequestRenderScope().interactivity();
        data.state("core/x", object("{\"a\":1}"));
        data.state("core/y", object("{\"b\":2}"));
        assertThat(php(data.state("core/x", object("{}")))).isEqualTo("{\"a\":1}");
        assertThat(php(data.state("core/none", object("{}")))).isEqualTo("[]");
        assertThat(php(data.state("core/y", object("{}")))).isEqualTo("{\"b\":2}");
        assertThat(data.allState().keySet()).containsExactly("core/x", "core/y");

        // the configuration merges the same way, apart from the state
        data = new RequestRenderScope().interactivity();
        data.config("core/x", object("{\"a\":{\"b\":1},\"l\":[1,2]}"));
        assertThat(php(data.config("core/x", object("{\"a\":{\"c\":2},\"l\":[3]}"))))
                .isEqualTo("{\"a\":{\"b\":1,\"c\":2},\"l\":[3,2]}");
        assertThat(data.allState()).isEmpty();
        assertThat(data.allConfig().keySet()).containsExactly("core/x");
    }

    @Test
    void interactivityValuesAreCopies() {
        InteractivityData data = new RequestRenderScope().interactivity();
        ObjectNode given = object("{\"a\":{\"b\":1}}");
        ObjectNode returned = data.state("core/x", given);
        given.with("a").put("b", 9);
        returned.with("a").put("b", 8);
        data.allState().get("core/x").put("c", 7);
        assertThat(php(data.state("core/x", object("{}")))).isEqualTo("{\"a\":{\"b\":1}}");
    }

    @Test
    void guardsRunOncePerKeyAndReleaseAfterwards() {
        RequestRenderScope scope = new RequestRenderScope();
        List<String> runs = new ArrayList<>();
        Optional<String> outer = scope.guarded("post-content", "5", () -> {
            runs.add("outer");
            // the same key nested: nothing runs; another kind or key runs
            assertThat(scope.guarded("post-content", "5", () -> runs.add("nested") ? "x" : "y"))
                    .isEmpty();
            assertThat(scope.guarded("block-ref", "5", () -> "ref")).contains("ref");
            assertThat(scope.guarded("post-content", "6", () -> "six")).contains("six");
            return "content";
        });
        assertThat(outer).contains("content");
        assertThat(runs).containsExactly("outer");
        // released: a sibling render of the same post runs again
        assertThat(scope.guarded("post-content", "5", () -> "again")).contains("again");
        // released when the work throws
        assertThatThrownBy(() -> scope.guarded("post-content", "5", () -> {
                    throw new IllegalStateException("boom");
                }))
                .hasMessage("boom");
        assertThat(scope.guarded("post-content", "5", () -> "after")).contains("after");
    }

    @Test
    void theLoopFlagFollowsTheLoopItem() {
        RequestRenderScope scope = new RequestRenderScope();
        assertThat(scope.inTheLoop()).isFalse();
        boolean inside = scope.withLoopPost(RenderScopeTest.post(3), scope::inTheLoop);
        assertThat(inside).isTrue();
        assertThat(scope.inTheLoop()).isFalse();
    }

    record Ctx(SiteId site, boolean secure, long given) implements RenderContext {
        Ctx(long site, boolean secure, long given) {
            this(SiteId.of(site), secure, given);
        }

        @Override
        public boolean secure() {
            return secure;
        }

        @Override
        public boolean passwordGiven(org.quarkword.core.PostId post) {
            return post.value() == given;
        }
    }

    @Test
    void theOuterRenderContextIsTheFirstTheRequestSees() {
        RequestRenderScope scope = new RequestRenderScope();
        // nothing rendered yet: a context without a site outside a container
        assertThatThrownBy(() -> scope.renderContext().site()).isInstanceOf(IllegalStateException.class);
        assertThat(scope.renderContext().passwordGiven(org.quarkword.core.PostId.of(4)))
                .isFalse();
        Ctx outer = new Ctx(2, true, 4);
        scope.noteRenderContext(outer);
        scope.noteRenderContext(new Ctx(3, false, 5));
        assertThat(scope.renderContext()).isSameAs(outer);
        // a running step's context is the step's own; the outer one stays
        Ctx step = new Ctx(2, false, 9);
        assertThat(scope.withStepContext(step, () -> scope.stepContext().orElseThrow()))
                .isSameAs(step);
        assertThat(scope.stepContext()).isEmpty();
        assertThat(scope.renderContext()).isSameAs(outer);
    }

    @Test
    void aLoopItemContextIsNeverTheOuterOne() {
        RequestRenderScope scope = new RequestRenderScope();
        DerivedRenderContext item = () -> SiteId.of(2);
        scope.noteRenderContext(item);
        assertThat(scope.renderContext()).isNotSameAs(item);
        Ctx outer = new Ctx(2, false, 4);
        scope.noteRenderContext(outer);
        assertThat(scope.renderContext()).isSameAs(outer);
    }

    @Test
    void deepInteractivityMergesAreBounded() {
        int depth = 900;
        ObjectNode first = JsonNodeFactory.instance.objectNode();
        ObjectNode second = JsonNodeFactory.instance.objectNode();
        ObjectNode a = first;
        ObjectNode b = second;
        for (int i = 0; i < depth; i++) {
            a = a.putObject("n");
            b = b.putObject("n");
        }
        a.put("x", 1);
        b.put("y", 2);
        InteractivityData data = new RequestRenderScope().interactivity();
        data.state("core/deep", first);
        ObjectNode merged =
                bounded("900-deep state merge", second.toString().length(), () -> data.state("core/deep", second));
        JsonNode leaf = merged;
        for (int i = 0; i < depth; i++) {
            leaf = leaf.get("n");
        }
        assertThat(leaf.toString()).isEqualTo("{\"x\":1,\"y\":2}");
        // a wide state: 100,000 keys merged into 100,000 others
        ObjectNode wide = JsonNodeFactory.instance.objectNode();
        ObjectNode other = JsonNodeFactory.instance.objectNode();
        for (int i = 0; i < 100_000; i++) {
            wide.put("k" + i, i);
            other.put("j" + i, i);
        }
        InteractivityData wideData = new RequestRenderScope().interactivity();
        wideData.state("core/wide", wide);
        long size = wide.toString().length() + other.toString().length();
        assertThat(bounded("100,000-key state merge", size, () -> wideData.state("core/wide", other))
                        .size())
                .isEqualTo(200_000);
    }
}
