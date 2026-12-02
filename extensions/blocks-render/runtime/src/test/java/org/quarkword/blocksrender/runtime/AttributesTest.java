package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocksrender.BlockAttributes;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;

/**
 * Attribute preparation against the reader's recorded outputs (RP-G37–RP-G61, {@code g-attrs.out}). Values are
 * validated (lib-wp-rest-schema, whose tests hold WordPress's {@code rest_validate_value_from_schema} answers), never
 * changed; defaults follow the surviving keys in schema order.
 */
class AttributesTest {

    private static final String TAIL =
            "\"e\":\"a\",\"o\":{\"k\":\"v\"},\"arr\":[],\"src\":\"D\",\"notype\":\"NT\",\"strlen\":\"xx\"}";

    static String prepared(String attributes) {
        BlockType type = TestBlocks.type("test/attrs");
        ObjectNode result =
                BlockAttributes.prepare(type, TestBlocks.object(attributes), TestBlocks.schema("test/attrs"));
        return TestBlocks.j(result);
    }

    @Test
    void noAttributesGiveTheNonNullDefaultsInSchemaOrder() {
        assertThat(prepared("{}")).isEqualTo("{\"s\":\"S\",\"b\":false,\"i\":3,\"n\":1.5," + TAIL);
    }

    @Test
    void validValuesAndUnknownKeysAreKeptInInputOrder() {
        String in = "{\"s\":\"hi\",\"b\":true,\"i\":9,\"n\":2,\"unknown\":[1,2]}";
        assertThat(prepared(in)).isEqualTo("{\"s\":\"hi\",\"b\":true,\"i\":9,\"n\":2,\"unknown\":[1,2]," + TAIL);
        // the parsed block is unchanged
        Block parsed = WpBlocks.parse("<!-- wp:test/attrs " + in + " /-->").get(0);
        ScopeAccess.run(() -> {
            RenderedBlock block = new RenderedBlock(
                    parsed, TestBlocks.JSON.createObjectNode(), TestBlocks.types(), TestBlocks.pipeline());
            block.attributes();
            assertThat(TestBlocks.j(block.parsedBlock().attributes())).isEqualTo(in);
            return null;
        });
    }

    @Test
    void wrongTypesFallBackToDefaultsOrDisappear() {
        assertThat(prepared("{\"s\":5,\"s_nodef\":false,\"b\":\"true\",\"i\":1.5,\"n\":\"abc\"}"))
                .isEqualTo("{\"b\":\"true\",\"s\":\"S\",\"i\":3,\"n\":1.5," + TAIL);
    }

    @Test
    void numericStringsStayStrings() {
        assertThat(prepared("{\"i\":\"7\",\"n\":\"2.5\"}"))
                .isEqualTo("{\"i\":\"7\",\"n\":\"2.5\",\"s\":\"S\",\"b\":false," + TAIL);
    }

    @Test
    void integerAcceptsAZeroFractionFloat() {
        assertThat(prepared("{\"i\":2.0}")).isEqualTo("{\"i\":2.0,\"s\":\"S\",\"b\":false,\"n\":1.5," + TAIL);
    }

    @Test
    void booleanAcceptsOneAndTheStringFalse() {
        assertThat(prepared("{\"b\":1}")).isEqualTo("{\"b\":1,\"s\":\"S\",\"i\":3,\"n\":1.5," + TAIL);
        assertThat(prepared("{\"b\":\"false\"}")).isEqualTo("{\"b\":\"false\",\"s\":\"S\",\"i\":3,\"n\":1.5," + TAIL);
    }

    @Test
    void enumMismatchFallsBackToTheDefault() {
        assertThat(prepared("{\"e\":\"A\"}")).isEqualTo("{\"s\":\"S\",\"b\":false,\"i\":3,\"n\":1.5," + TAIL);
    }

    @Test
    void enumWithoutTypeComparesStrictly() {
        assertThat(prepared("{\"e_nodef\":\"1\"}")).isEqualTo("{\"s\":\"S\",\"b\":false,\"i\":3,\"n\":1.5," + TAIL);
        assertThat(prepared("{\"e_nodef\":1}"))
                .isEqualTo("{\"e_nodef\":1,\"s\":\"S\",\"b\":false,\"i\":3,\"n\":1.5," + TAIL);
    }

    @Test
    void objectAcceptsLists() {
        assertThat(prepared("{\"o\":[1,2]}"))
                .isEqualTo(
                        "{\"o\":[1,2],\"s\":\"S\",\"b\":false,\"i\":3,\"n\":1.5,\"e\":\"a\",\"arr\":[],\"src\":\"D\",\"notype\":\"NT\",\"strlen\":\"xx\"}");
        assertThat(prepared("{\"o\":[]}"))
                .isEqualTo(
                        "{\"o\":[],\"s\":\"S\",\"b\":false,\"i\":3,\"n\":1.5,\"e\":\"a\",\"arr\":[],\"src\":\"D\",\"notype\":\"NT\",\"strlen\":\"xx\"}");
    }

    @Test
    void arrayRefusesAMap() {
        assertThat(prepared("{\"arr\":{\"a\":1}}")).isEqualTo("{\"s\":\"S\",\"b\":false,\"i\":3,\"n\":1.5," + TAIL);
    }

    @Test
    void nullTypeAndTypeLists() {
        assertThat(prepared("{\"nul\":null,\"multi\":null}"))
                .isEqualTo("{\"nul\":null,\"multi\":null,\"s\":\"S\",\"b\":false,\"i\":3,\"n\":1.5," + TAIL);
        assertThat(prepared("{\"multi\":5}")).isEqualTo("{\"s\":\"S\",\"b\":false,\"i\":3,\"n\":1.5," + TAIL);
    }

    @Test
    void unknownTypesAcceptAnything() {
        assertThat(prepared("{\"rt\":5}")).isEqualTo("{\"rt\":5,\"s\":\"S\",\"b\":false,\"i\":3,\"n\":1.5," + TAIL);
        assertThat(prepared("{\"rt\":\"<b>x</b>\"}"))
                .isEqualTo("{\"rt\":\"<b>x</b>\",\"s\":\"S\",\"b\":false,\"i\":3,\"n\":1.5," + TAIL);
        assertThat(prepared("{\"notype\":[1]}"))
                .isEqualTo(
                        "{\"notype\":[1],\"s\":\"S\",\"b\":false,\"i\":3,\"n\":1.5,\"e\":\"a\",\"o\":{\"k\":\"v\"},\"arr\":[],\"src\":\"D\",\"strlen\":\"xx\"}");
    }

    @Test
    void additionalPropertiesFalseAndMinLength() {
        assertThat(prepared("{\"objstrict\":{\"a\":1,\"z\":2}}"))
                .isEqualTo("{\"s\":\"S\",\"b\":false,\"i\":3,\"n\":1.5," + TAIL);
        assertThat(prepared("{\"strlen\":\"x\"}")).isEqualTo("{\"s\":\"S\",\"b\":false,\"i\":3,\"n\":1.5," + TAIL);
    }

    /** RP-G57: sourced attributes are not read from the saved HTML. */
    @Test
    void sourcedAttributesAreNotReadFromHtml() {
        assertThat(PipelineTest.doBlocks(
                        "<!-- wp:test/attrs --><p><a href=\"http://h\">rich</a></p><!-- /wp:test/attrs -->"))
                .isEqualTo("{\"s\":\"S\",\"b\":false,\"i\":3,\"n\":1.5," + TAIL);
    }

    /** RP-G58 on the paragraph schema, which mirrors core block.json with the supports' attributes. */
    @Test
    void paragraphSchemaDropsInvalidSavedAttributes() {
        ObjectNode schema = TestBlocks.schema("core/paragraph");
        List<String> keys = new ArrayList<>();
        schema.fieldNames().forEachRemaining(keys::add);
        assertThat(keys)
                .containsExactly(
                        "content",
                        "dropCap",
                        "placeholder",
                        "direction",
                        "lock",
                        "metadata",
                        "align",
                        "className",
                        "style",
                        "backgroundColor",
                        "textColor",
                        "gradient",
                        "fontSize",
                        "fontFamily",
                        "borderColor",
                        "anchor");
        assertThat(TestBlocks.j(schema.get("align").get("enum")))
                .isEqualTo("[\"left\",\"center\",\"right\",\"wide\",\"full\",\"\"]");
        ObjectNode prepared = BlockAttributes.prepare(
                TestBlocks.type("core/paragraph"),
                TestBlocks.object("{\"dropCap\":true,\"direction\":\"sideways\",\"className\":\"x\",\"fontSize\":3}"),
                schema);
        assertThat(TestBlocks.j(prepared)).isEqualTo("{\"dropCap\":true,\"className\":\"x\"}");
        // the group's templateLock takes false and "all" and refuses "false"
        ObjectNode group = TestBlocks.schema("core/group");
        assertThat(TestBlocks.j(BlockAttributes.prepare(
                        TestBlocks.type("core/group"), TestBlocks.object("{\"templateLock\":false}"), group)))
                .isEqualTo("{\"templateLock\":false,\"tagName\":\"div\"}");
        assertThat(TestBlocks.j(BlockAttributes.prepare(
                        TestBlocks.type("core/group"), TestBlocks.object("{\"templateLock\":\"false\"}"), group)))
                .isEqualTo("{\"tagName\":\"div\"}");
    }

    /** RP-G59: attributes are computed once and kept, whatever happens to the parsed block afterwards. */
    @Test
    void attributesAreComputedOnce() {
        Block parsed = WpBlocks.parse("<!-- wp:test/attrs {\"s\":\"one\"} /-->").get(0);
        ScopeAccess.run(() -> {
            RenderedBlock block = new RenderedBlock(
                    parsed, TestBlocks.JSON.createObjectNode(), TestBlocks.types(), TestBlocks.pipeline());
            String first = block.attributes().get("s").asText();
            block.parsedBlock(parsed.withAttributes(parsed.attributes().put("s", "two")));
            block.refreshParsedBlockDependents();
            assertThat(List.of(first, block.attributes().get("s").asText())).containsExactly("one", "one");
            return null;
        });
    }

    /** RP-G61: an output filter gets the raw parsed attributes and the instance's prepared ones. */
    @Test
    void outputFilterSeesRawAndPreparedAttributes() {
        assertThat(PipelineTest.doBlocks(List.of("named"), "<!-- wp:test/dyn /-->"))
                .isEqualTo(
                        "<div class=\"dyn\" data-attrs=\"{&quot;label&quot;:&quot;L&quot;}\"></div> | pb.attrs=[] inst.attributes.label=L");
    }

    /** The reader's attributes through the pipeline: the whole table of g-attrs.out as the renderer prints it. */
    @Test
    void attributesThroughThePipeline() {
        assertThat(PipelineTest.doBlocks(
                        "<!-- wp:test/attrs {\"s\":5,\"s_nodef\":false,\"b\":\"true\",\"i\":1.5,\"n\":\"abc\"} /-->"))
                .isEqualTo("{\"b\":\"true\",\"s\":\"S\",\"i\":3,\"n\":1.5," + TAIL);
        // invalid attribute JSON: no attributes at all, so only the defaults
        assertThat(PipelineTest.doBlocks("<!-- wp:test/attrs {\"s\": broken} /-->"))
                .isEqualTo("{\"s\":\"S\",\"b\":false,\"i\":3,\"n\":1.5," + TAIL);
    }

    /** A null default is never applied (RP-G37's nulldef), also when it is the only default. */
    @Test
    void nullDefaultIsNeverApplied() {
        BlockType type = BlockType.builder("test/nd")
                .attributes(TestBlocks.object("{\"onull\":{\"type\":\"object\",\"default\":null}}"))
                .build();
        assertThat(TestBlocks.j(BlockAttributes.prepare(
                        type, TestBlocks.object("{\"onull\":null}"), type.declaredAttributes())))
                .isEqualTo("[]");
        assertThat(TestBlocks.j(BlockAttributes.prepare(type, TestBlocks.object("{}"), type.declaredAttributes())))
                .isEqualTo("[]");
    }
}
