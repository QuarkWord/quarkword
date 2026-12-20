package org.quarkword.it.coreblocks;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.enterprise.inject.Any;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocksrender.BindingCall;
import org.quarkword.blocksrender.BindingValue;
import org.quarkword.blocksrender.BlockBindingSource;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.posts.MetaKeyDefinition;
import org.quarkword.posts.RegisteredMeta;

/**
 * The QuarkWord side of the render comparison registers what the WordPress side's must-use plugin registers on every
 * request: the {@code base} fixtures' post meta keys (after the built-in {@code footnotes}), and the probe binding
 * source {@code qw-test/echo}. Runs in the shared test application, where the comparison runs; the packaged
 * application does not hold these test beans.
 */
@QuarkusTest
class ItParityMetaKeysDbTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Inject
    RegisteredMeta meta;

    @Inject
    @Any
    Instance<BlockBindingSource> sources;

    @Test
    void parityMetaKeysAreRegistered() {
        // keys for every type first, then the post type's in registration order; the application's own
        // qw_it_every (read by its bound paragraph) comes before the fixture keys
        assertThat(meta.restKeys("post"))
                .extracting(MetaKeyDefinition::key)
                .containsExactly(
                        "qw_it_every", "qw_every", "footnotes", "qw_pub", "_qw_prot", "qw_url", "qw_multi", "qw_dflt");
        assertThat(meta.keys("post"))
                .extracting(MetaKeyDefinition::key)
                .contains("qw_hidden")
                .doesNotContain("qw_pageonly");
        assertThat(meta.keys("page"))
                .extracting(MetaKeyDefinition::key)
                .contains("qw_every", "qw_pageonly")
                .doesNotContain("qw_pub");
        MetaKeyDefinition dflt = meta.keys("post").stream()
                .filter(k -> k.key().equals("qw_dflt"))
                .findFirst()
                .orElseThrow();
        assertThat(dflt.type()).isEqualTo("string");
        assertThat(dflt.single()).isTrue();
        assertThat(dflt.emptyValue().textValue()).isEqualTo("Def");
        MetaKeyDefinition multi = meta.keys("post").stream()
                .filter(k -> k.key().equals("qw_multi"))
                .findFirst()
                .orElseThrow();
        assertThat(multi.single()).isFalse();
        assertThat(multi.emptyValue().textValue()).isEmpty();
    }

    @Test
    void theEchoSourceIsRegistered() throws Exception {
        List<BlockBindingSource> echo =
                sources.stream().filter(s -> s.name().equals("qw-test/echo")).toList();
        assertThat(echo).hasSize(1);
        BlockBindingSource source = echo.get(0);
        assertThat(source.label()).isEqualTo("Echo");
        assertThat(source.usesContext()).isEmpty();
        assertThat(source.value(call("{\"v\":\"New\"}"))).isEqualTo(BindingValue.text("New"));
        assertThat(source.value(call("{\"v\":5}"))).isEqualTo(BindingValue.integer(5));
        assertThat(source.value(call("{\"v\":true}"))).isEqualTo(BindingValue.bool(true));
        assertThat(source.value(call("{\"v\":\"\"}"))).isEqualTo(BindingValue.text(""));
        assertThat(source.value(call("{\"w\":\"New\"}"))).isEqualTo(BindingValue.NONE);
        assertThat(source.value(call("{}"))).isEqualTo(BindingValue.NONE);
        assertThat(source.value(call("{\"v\":null}"))).isEqualTo(BindingValue.NONE);
    }

    private static BindingCall call(String args) throws Exception {
        return new BindingCall((ObjectNode) JSON.readTree(args), new NoBlock(), "content");
    }

    /** A block the echo source never reads. */
    private static final class NoBlock implements BlockInstance {
        @Override
        public Optional<String> name() {
            return Optional.of("core/paragraph");
        }

        @Override
        public Optional<BlockType> type() {
            return Optional.empty();
        }

        @Override
        public ObjectNode attributes() {
            return JSON.createObjectNode();
        }

        @Override
        public ObjectNode context() {
            return JSON.createObjectNode();
        }

        @Override
        public ObjectNode availableContext() {
            return JSON.createObjectNode();
        }

        @Override
        public Block parsedBlock() {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<BlockInstance> innerBlocks() {
            return List.of();
        }

        @Override
        public String innerHtml() {
            return "";
        }

        @Override
        public List<String> innerContent() {
            return List.of();
        }
    }
}
