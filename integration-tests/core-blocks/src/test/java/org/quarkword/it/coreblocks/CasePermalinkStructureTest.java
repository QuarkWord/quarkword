package org.quarkword.it.coreblocks;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.quarkword.testing.wprenderparity.RenderCase;

/**
 * A render case's own permalink structure on the QuarkWord side: the request reads it as the {@code
 * permalink_structure} option, after the case's own option values, as the WordPress side's filter returns it. The
 * render parity run's pretty-permalink cases show that the front end then resolves and links with it. A case that also
 * writes is refused, since the writes would be made before the structure is read.
 */
class CasePermalinkStructureTest {

    @Test
    void aCaseStructureIsReadAsTheOption() {
        Map<String, JsonNode> options = new LinkedHashMap<>();
        options.put("posts_per_page", IntNode.valueOf(3));
        options.put("permalink_structure", TextNode.valueOf("/%postname%/"));

        RenderCase pretty = renderCase(Optional.of("/%year%/%monthnum%/%postname%"), options);
        assertThat(QuarkWordRenderSide.caseOptions(pretty))
                .containsExactly(
                        Map.entry("posts_per_page", IntNode.valueOf(3)),
                        Map.entry("permalink_structure", TextNode.valueOf("/%year%/%monthnum%/%postname%")));

        RenderCase plain = renderCase(Optional.of(""), Map.of());
        assertThat(QuarkWordRenderSide.caseOptions(plain))
                .containsExactly(Map.entry("permalink_structure", TextNode.valueOf("")));

        RenderCase fixtures = renderCase(Optional.empty(), options);
        assertThat(QuarkWordRenderSide.caseOptions(fixtures)).isEqualTo(options);
    }

    @Test
    void aCaseThatWritesCannotSetItsStructure() {
        RenderCase.Writes writes = new RenderCase.Writes(List.of(), Map.of("blogname", TextNode.valueOf("x")));
        assertThatThrownBy(() -> QuarkWordRenderSide.refuseWritesWithStructure(
                        renderCase(Optional.of("/%postname%/"), Map.of(), writes)))
                .isInstanceOf(UnsupportedOperationException.class)
                .hasMessageContaining("case pretty: a case that writes and sets its own permalink structure");
        // writes without a structure, and a structure without writes, are run
        QuarkWordRenderSide.refuseWritesWithStructure(renderCase(Optional.empty(), Map.of(), writes));
        QuarkWordRenderSide.refuseWritesWithStructure(
                renderCase(Optional.of("/%postname%/"), Map.of(), RenderCase.Writes.NONE));
    }

    private static RenderCase renderCase(Optional<String> structure, Map<String, JsonNode> options) {
        return renderCase(structure, options, RenderCase.Writes.NONE);
    }

    private static RenderCase renderCase(
            Optional<String> structure, Map<String, JsonNode> options, RenderCase.Writes writes) {
        return new RenderCase(
                "pretty",
                "a case with its own structure",
                "/page/2",
                Optional.empty(),
                Map.of(),
                Optional.empty(),
                Optional.empty(),
                structure,
                options,
                "",
                RenderCase.DO_BLOCKS,
                writes);
    }
}
