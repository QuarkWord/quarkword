package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocksrender.BlockAttributes;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;

/**
 * Attribute preparation against the reader's recorded outputs (RP-G37–RP-G61, {@code g-attrs.out}) and the
 * validator against a table of WordPress's answers recorded with {@code rest_validate_value_from_schema} on the same
 * boot. Values are validated, never changed; defaults follow the surviving keys in schema order.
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

    /** WordPress's answers on the same boot: a value and its schema, accepted or refused. */
    @Test
    void validatorFollowsWordPress() {
        // strings
        valid("\"\"", "{\"type\":\"string\"}");
        invalid("null", "{\"type\":\"string\"}");
        invalid("1.0", "{\"type\":\"string\"}");
        invalid("\"\u00e9\"", "{\"type\":\"string\",\"minLength\":2}");
        valid("\"\u00e9\u00e9\"", "{\"type\":\"string\",\"minLength\":2}");
        invalid("\"\u00e9\u00e9\u00e9\"", "{\"type\":\"string\",\"maxLength\":2}");
        valid("\"a\\uD83D\\uDE00\"", "{\"type\":\"string\",\"maxLength\":2}");
        invalid("\"a\\uD83D\\uDE00\"", "{\"type\":\"string\",\"maxLength\":1}");
        // booleans
        for (String ok : List.of("\"TRUE\"", "\"True\"", "0", "\"0\"", "true", "\"false\"")) {
            valid(ok, "{\"type\":\"boolean\"}");
        }
        for (String bad : List.of("\"yes\"", "1.0", "2", "\"\"", "null")) {
            invalid(bad, "{\"type\":\"boolean\"}");
        }
        // integers
        for (String ok : List.of("\"7.0\"", "\" 7\"", "\"7 \"", "\"1e2\"", "-0.0", "\"-3\"", "\"+3\"", "1.0e20", "7")) {
            valid(ok, "{\"type\":\"integer\"}");
        }
        for (String bad : List.of("\"0x1A\"", "true", "\".5\"", "\"7.5\"", "\"\"", "null", "1.5")) {
            invalid(bad, "{\"type\":\"integer\"}");
        }
        // numbers
        for (String ok : List.of(
                "\"1e2\"",
                "\" 1\"",
                "\"1 \"",
                "\".5\"",
                "\"5.\"",
                "\"1\\n\"",
                "\"\\n1\"",
                "\"\\t1\"",
                "\"1\\t\"",
                "\"\\u000b1\"",
                "\"1\\f\"",
                "2.5")) {
            valid(ok, "{\"type\":\"number\"}");
        }
        for (String bad : List.of("\"abc\"", "true", "\"\"", "\"inf\"", "\"0x10\"", "\"1_000\"")) {
            invalid(bad, "{\"type\":\"number\"}");
        }
        invalid("1", "{\"type\":\"integer\",\"minimum\":2}");
        valid("2", "{\"type\":\"integer\",\"minimum\":2}");
        valid("\"3\"", "{\"type\":\"integer\",\"minimum\":2}");
        invalid("2", "{\"type\":\"integer\",\"maximum\":2,\"exclusiveMaximum\":true}");
        valid("1", "{\"type\":\"integer\",\"maximum\":2,\"exclusiveMaximum\":true}");
        invalid("5", "{\"type\":\"integer\",\"minimum\":5,\"exclusiveMinimum\":true}");
        valid("5", "{\"type\":\"number\",\"maximum\":5}");
        invalid("5.5", "{\"type\":\"number\",\"maximum\":5}");
        valid("1.5", "{\"type\":\"number\",\"multipleOf\":0.5}");
        invalid("1.2", "{\"type\":\"number\",\"multipleOf\":0.5}");
        valid("\"2\"", "{\"type\":\"number\",\"multipleOf\":0.5}");
        invalid("0.3", "{\"type\":\"number\",\"multipleOf\":0.1}");
        valid("0.2", "{\"type\":\"number\",\"multipleOf\":0.1}");
        invalid("1.0", "{\"type\":\"number\",\"multipleOf\":0.1}");
        valid("\"4.5\"", "{\"type\":\"number\",\"multipleOf\":1.5}");
        // enums compare the value converted to the type
        valid("\"1\"", "{\"type\":\"integer\",\"enum\":[1,2]}");
        valid("1.0", "{\"type\":\"integer\",\"enum\":[1,2]}");
        invalid("\"3\"", "{\"type\":\"integer\",\"enum\":[1,2]}");
        valid("\" 2\"", "{\"type\":\"integer\",\"enum\":[2]}");
        valid("\"2.0\"", "{\"type\":\"integer\",\"enum\":[2]}");
        valid("\"1e1\"", "{\"type\":\"integer\",\"enum\":[10]}");
        invalid("2", "{\"type\":\"integer\",\"enum\":[\"2\"]}");
        valid("2", "{\"type\":\"integer\",\"enum\":[2.0]}");
        valid("\"true\"", "{\"type\":\"boolean\",\"enum\":[true]}");
        valid("1", "{\"type\":\"boolean\",\"enum\":[true]}");
        invalid("false", "{\"type\":\"boolean\",\"enum\":[true]}");
        valid("\"0\"", "{\"type\":\"boolean\",\"enum\":[false]}");
        valid("\"FALSE\"", "{\"type\":\"boolean\",\"enum\":[false]}");
        valid("\"1\"", "{\"type\":\"string\",\"enum\":[\"a\",\"1\"]}");
        invalid("1", "{\"type\":\"string\",\"enum\":[\"a\",\"1\"]}");
        invalid("\"1\"", "{\"type\":\"number\",\"enum\":[\"1\"]}");
        invalid("\"x\"", "{\"type\":\"string\",\"enum\":[\"X\"]}");
        valid("\"a\"", "{\"enum\":[\"a\"]}");
        valid("{\"a\":1}", "{\"type\":\"object\",\"enum\":[{\"a\":1}]}");
        invalid("{\"a\":1}", "{\"type\":\"object\",\"enum\":[{\"a\":\"1\"}]}");
        valid("{\"a\":1}", "{\"type\":\"object\",\"enum\":[{\"a\":1.0}]}");
        valid("[1,2]", "{\"type\":\"array\",\"enum\":[[1,2]]}");
        invalid("[1,2]", "{\"type\":\"array\",\"enum\":[[2,1]]}");
        valid("\"1,2\"", "{\"type\":\"array\",\"enum\":[[\"1\",\"2\"]]}");
        valid("\"1,2\"", "{\"type\":\"array\",\"items\":{\"type\":\"integer\"},\"enum\":[[1,2]]}");
        valid("null", "{\"type\":\"null\",\"enum\":[null]}");
        // type lists: the first type the value fits decides
        String menum = "{\"type\":[\"string\",\"boolean\"],\"enum\":[\"all\",\"insert\",false]}";
        valid("false", menum);
        invalid("\"false\"", menum);
        valid("\"all\"", menum);
        invalid("\"nope\"", menum);
        invalid("true", menum);
        valid("0", menum);
        invalid("true", "{\"type\":[\"boolean\",\"string\"],\"enum\":[\"true\"]}");
        invalid("\"true\"", "{\"type\":[\"boolean\",\"string\"],\"enum\":[\"true\"]}");
        valid("\"true\"", "{\"type\":[\"boolean\",\"string\"],\"enum\":[true]}");
        valid("\"\"", "{\"type\":[\"object\",\"string\"],\"enum\":[\"\"]}");
        valid("[\"a\"]", "{\"type\":[\"array\",\"string\"]}");
        valid("\"x\"", "{\"type\":[\"string\",\"boolean\"]}");
        valid("1", "{\"type\":[\"string\",\"boolean\"]}");
        invalid("null", "{\"type\":[\"string\",\"boolean\"]}");
        valid("\"x\"", "{\"type\":\"bogus\"}");
        valid("\"x\"", "{\"type\":[\"bogus\",\"integer\"]}");
        invalid("\"x\"", "{\"type\":[]}");
        // objects
        valid("\"\"", "{\"type\":\"object\"}");
        invalid("\"x\"", "{\"type\":\"object\"}");
        invalid("1", "{\"type\":\"object\"}");
        invalid("null", "{\"type\":\"object\"}");
        valid("{\"a\":null}", "{\"type\":\"object\"}");
        String props = "{\"type\":\"object\",\"properties\":{\"a\":{\"type\":\"integer\"}}}";
        invalid("{\"a\":\"x\"}", props);
        valid("{\"a\":1,\"b\":\"z\"}", props);
        valid("{\"a\":\"1\"}", props);
        invalid("[]", "{\"type\":\"object\",\"properties\":{\"a\":{\"type\":\"integer\"}},\"required\":[\"a\"]}");
        valid("{\"a\":1}", "{\"type\":\"object\",\"properties\":{\"a\":{\"type\":\"integer\"}},\"required\":[\"a\"]}");
        invalid(
                "{\"a\":1}",
                "{\"type\":\"object\",\"properties\":{\"a\":{\"type\":\"integer\",\"required\":true},\"b\":{\"type\":\"integer\",\"required\":true}}}");
        invalid("{\"z\":\"q\"}", "{\"type\":\"object\",\"additionalProperties\":{\"type\":\"integer\"}}");
        valid("{\"z\":3}", "{\"type\":\"object\",\"additionalProperties\":{\"type\":\"integer\"}}");
        invalid(
                "{\"a\":1,\"b\":2}",
                "{\"type\":\"object\",\"properties\":{\"a\":{\"type\":\"integer\"}},\"additionalProperties\":false}");
        invalid("[]", "{\"type\":\"object\",\"minProperties\":1}");
        invalid("\"\"", "{\"type\":\"object\",\"minProperties\":1}");
        valid("{\"a\":1}", "{\"type\":\"object\",\"minProperties\":1}");
        invalid("{\"a\":1}", "{\"type\":\"object\",\"maxProperties\":0}");
        // arrays
        for (String ok : List.of(
                "\"a,b\"", "\"a\"", "\"\"", "1", "[1,[2]]", "{\"1\":\"a\",\"3\":\"b\"}", "{\"0\":\"a\",\"1\":\"b\"}")) {
            valid(ok, "{\"type\":\"array\"}");
        }
        invalid("null", "{\"type\":\"array\"}");
        invalid("{\"x\":\"a\"}", "{\"type\":\"array\"}");
        valid("[1,\"2\"]", "{\"type\":\"array\",\"items\":{\"type\":\"integer\"}}");
        invalid("[1,\"x\"]", "{\"type\":\"array\",\"items\":{\"type\":\"integer\"}}");
        valid("[]", "{\"type\":\"array\",\"items\":{\"type\":\"integer\"}}");
        invalid("\"1,x\"", "{\"type\":\"array\",\"items\":{\"type\":\"integer\"}}");
        valid("\"1\\t2\"", "{\"type\":\"array\",\"items\":{\"type\":\"integer\"}}");
        invalid("\"1;2\"", "{\"type\":\"array\",\"items\":{\"type\":\"integer\"}}");
        invalid("[]", "{\"type\":\"array\",\"minItems\":1}");
        valid("[0]", "{\"type\":\"array\",\"minItems\":1}");
        invalid("\"a, b  c\"", "{\"type\":\"array\",\"maxItems\":2}");
        valid("\"a, b  c\"", "{\"type\":\"array\",\"maxItems\":3}");
        invalid("[1,1]", "{\"type\":\"array\",\"uniqueItems\":true}");
        valid("[1,\"1\"]", "{\"type\":\"array\",\"uniqueItems\":true}");
        valid("[1,1.0]", "{\"type\":\"array\",\"uniqueItems\":true}");
        valid("[1,2]", "{\"type\":\"array\",\"uniqueItems\":true}");
        invalid("[[1],[1]]", "{\"type\":\"array\",\"uniqueItems\":true}");
        invalid("[{\"a\":1,\"b\":2},{\"b\":2,\"a\":1}]", "{\"type\":\"array\",\"uniqueItems\":true}");
        // null
        valid("null", "{\"type\":\"null\"}");
        for (String bad : List.of("\"\"", "0", "\"null\"")) {
            invalid(bad, "{\"type\":\"null\"}");
        }
        // formats
        for (String ok : List.of("\"#fff\"", "\"#FFF\"", "\"#ffffff\"")) {
            valid(ok, "{\"type\":\"string\",\"format\":\"hex-color\"}");
        }
        for (String bad : List.of("\"red\"", "\"\"", "\"#fffffff\"", "\"#ff\"", "\"fff\"", "\"#ggg\"", "\" #fff\"")) {
            invalid(bad, "{\"type\":\"string\",\"format\":\"hex-color\"}");
        }
        for (String ok : List.of(
                "\"2020-01-01T00:00:00Z\"",
                "\"2020-01-01 00:00:00\"",
                "\"2020-01-01T00:00:00\"",
                "\"2020-01-01T00:00:00+02:00\"",
                "\"2020-01-01T00:00:00.123Z\"")) {
            valid(ok, "{\"type\":\"string\",\"format\":\"date-time\"}");
        }
        for (String bad : List.of(
                "\"x\"",
                "\"2020-01-01t00:00:00z\"",
                "\"2020-13-01T00:00:00Z\"",
                "\"2020-01-01T25:00:00Z\"",
                "\"2020-1-1T00:00:00Z\"",
                "\"20200101T000000Z\"",
                "\"2020-01-01T00:00:00-0200\"",
                "\"2020-01-01T00:00Z\"")) {
            invalid(bad, "{\"type\":\"string\",\"format\":\"date-time\"}");
        }
        for (String ok : List.of(
                "\"123e4567-e89b-12d3-a456-426614174000\"",
                "\"123e4567-e89b-02d3-a456-426614174000\"",
                "\"00000000-0000-0000-0000-000000000000\"")) {
            valid(ok, "{\"type\":\"string\",\"format\":\"uuid\"}");
        }
        for (String bad : List.of(
                "\"x\"",
                "\"123E4567-E89B-12D3-A456-426614174000\"",
                "\"123e4567e89b12d3a456426614174000\"",
                "\"{123e4567-e89b-12d3-a456-426614174000}\"")) {
            invalid(bad, "{\"type\":\"string\",\"format\":\"uuid\"}");
        }
        for (String ok : List.of("\"1.2.3.4\"", "\"::1\"", "\"2001:db8::1\"", "\"01.2.3.4\"")) {
            valid(ok, "{\"type\":\"string\",\"format\":\"ip\"}");
        }
        for (String bad : List.of("\"x\"", "\"1.2.3\"", "\"256.1.1.1\"", "\"1.2.3.4 \"", "\"\"")) {
            invalid(bad, "{\"type\":\"string\",\"format\":\"ip\"}");
        }
        for (String ok : List.of(
                "\"a@b.co\"",
                "\"a.b@c.de\"",
                "\"a..b@c.de\"",
                "\".a@c.de\"",
                "\"a@c.d-e\"",
                "\"A@B.CO\"",
                "\"x@yz.ab\"",
                "\"a+b@c.de\"",
                "\"a@b.c.d\"")) {
            valid(ok, "{\"type\":\"string\",\"format\":\"email\"}");
        }
        for (String bad : List.of(
                "\"a\"",
                "\"a@b\"",
                "\"a@-c.de\"",
                "\"a@c-.de\"",
                "\"a b@c.de\"",
                "\"a@c..de\"",
                "\"a@c.de.\"",
                "\"a@localhost\"",
                "\"1@2.3\"",
                "\"a@b.c\"",
                "\"ab@cd\"")) {
            invalid(bad, "{\"type\":\"string\",\"format\":\"email\"}");
        }
        for (String ok :
                List.of("\"http://x\"", "\"not a url\"", "\"\"", "\"javascript:alert(1)\"", "\"http://x y\"")) {
            valid(ok, "{\"type\":\"string\",\"format\":\"uri\"}");
        }
        for (String ok : List.of("\"plain\"", "\"a<b>c\"", "\"<b>x</b>\"", "\"a\\nb\"")) {
            valid(ok, "{\"type\":\"string\",\"format\":\"text-field\"}");
            valid(ok, "{\"type\":\"string\",\"format\":\"textarea-field\"}");
        }
        // anyOf / oneOf
        valid("1", "{\"anyOf\":[{\"type\":\"integer\"},{\"type\":\"string\",\"enum\":[\"x\"]}]}");
        valid("\"x\"", "{\"anyOf\":[{\"type\":\"integer\"},{\"type\":\"string\",\"enum\":[\"x\"]}]}");
        invalid("\"y\"", "{\"anyOf\":[{\"type\":\"integer\"},{\"type\":\"string\",\"enum\":[\"x\"]}]}");
        invalid("1", "{\"type\":\"integer\",\"anyOf\":[{\"minimum\":5}]}");
        invalid("1", "{\"anyOf\":[{\"type\":\"integer\",\"minimum\":5},{\"type\":\"string\"}]}");
        valid("1", "{\"oneOf\":[{\"type\":\"integer\"},{\"type\":\"string\"}]}");
        invalid("\"1\"", "{\"oneOf\":[{\"type\":\"integer\"},{\"type\":\"string\"}]}");
        invalid("true", "{\"oneOf\":[{\"type\":\"integer\"},{\"type\":\"string\"}]}");
        invalid("7", "{\"oneOf\":[{\"type\":\"integer\",\"minimum\":5},{\"type\":\"integer\",\"maximum\":9}]}");
        valid("7", "{\"oneOf\":[{\"type\":\"integer\",\"minimum\":5},{\"type\":\"string\"}]}");
        // --- the review's hostile-schema shapes (a)-(k), each pair recorded with php on reader A's boot (fix round)
        // (a) a type list with a name that is not built in accepts what fits nothing listed; built-in names only refuse
        // it
        valid("\"x\"", "{\"type\":[\"integer\",\"bogus\"]}");
        valid("[1]", "{\"type\":[\"integer\",\"bogus\"]}");
        valid("\"x\"", "{\"type\":[\"bogus\"]}");
        invalid("true", "{\"type\":[\"integer\",\"string\"]}");
        valid("\"x\"", "{\"type\":[\"integer\",\"bogus\"],\"enum\":[\"x\"]}");
        invalid("\"x\"", "{\"type\":[\"integer\",\"bogus\"],\"enum\":[\"y\"]}");
        invalid("\"zzz\"", "{\"type\":[\"integer\",\"bogus\"],\"format\":\"hex-color\"}");
        valid("\"#fff\"", "{\"type\":[\"integer\",\"bogus\"],\"format\":\"hex-color\"}");
        valid("\"zzz\"", "{\"type\":[\"integer\",\"bogus\"],\"maxLength\":1}");
        valid("\"1\"", "{\"type\":[\"bogus\",\"integer\"],\"enum\":[1]}");
        invalid("\"1\"", "{\"type\":[\"bogus\",\"integer\"],\"enum\":[\"1\"]}");
        // (b) anyOf takes the first match and oneOf the only one; a sub-schema inherits only the type; the parent's
        // keywords follow
        invalid("\"123\"", "{\"anyOf\":[{\"type\":\"string\"},{\"type\":\"integer\"}],\"maxLength\":2}");
        valid("\"12\"", "{\"anyOf\":[{\"type\":\"string\"},{\"type\":\"integer\"}],\"maxLength\":2}");
        valid("123", "{\"anyOf\":[{\"type\":\"string\"},{\"type\":\"integer\"}],\"maxLength\":2}");
        invalid("1", "{\"type\":\"integer\",\"anyOf\":[{\"minimum\":5}]}");
        valid("7", "{\"type\":\"integer\",\"anyOf\":[{\"minimum\":5}]}");
        valid("1", "{\"anyOf\":[{\"minimum\":5}]}");
        invalid("7", "{\"oneOf\":[{\"type\":\"integer\"},{\"type\":\"number\"}]}");
        valid("7.5", "{\"oneOf\":[{\"type\":\"integer\"},{\"type\":\"number\"}]}");
        invalid("\"ab\"", "{\"oneOf\":[{\"type\":\"string\",\"maxLength\":2},{\"type\":\"string\",\"minLength\":2}]}");
        valid("\"a\"", "{\"oneOf\":[{\"type\":\"string\",\"maxLength\":2},{\"type\":\"string\",\"minLength\":2}]}");
        invalid("1", "{\"anyOf\":[{\"type\":\"string\"},{\"type\":\"integer\"}],\"enum\":[\"1\"]}");
        valid("\"1\"", "{\"anyOf\":[{\"type\":\"string\"},{\"type\":\"integer\"}],\"enum\":[\"1\"]}");
        valid("\"1\"", "{\"anyOf\":[{\"type\":\"integer\"},{\"type\":\"string\"}],\"enum\":[1]}");
        invalid("\"1\"", "{\"anyOf\":[{\"type\":\"integer\"},{\"type\":\"string\"}],\"enum\":[\"1\"]}");
        invalid("\"7\"", "{\"anyOf\":[{\"type\":\"integer\"},{\"type\":\"string\"}],\"minimum\":8}");
        valid("\"7\"", "{\"anyOf\":[{\"type\":\"string\",\"enum\":[\"7\"]},{\"type\":\"integer\"}],\"minimum\":8}");
        invalid("3", "{\"type\":\"integer\",\"oneOf\":[{\"minimum\":5},{\"maximum\":2}]}");
        invalid("7", "{\"type\":\"integer\",\"oneOf\":[{\"minimum\":5},{\"maximum\":9}]}");
        invalid("\"zzz\"", "{\"anyOf\":[{\"type\":\"string\"}],\"format\":\"hex-color\"}");
        valid(
                "[\"1\"]",
                "{\"type\":\"array\",\"items\":{\"anyOf\":[{\"type\":\"integer\"},{\"type\":\"string\"}]},\"enum\":[[1]]}");
        // (c) an empty enum is skipped (PHP empty: [], null, false, 0, "0"); a non-empty enum that is no list refuses;
        // a map's values count
        valid("\"x\"", "{\"type\":\"string\",\"enum\":[]}");
        invalid("\"x\"", "{\"type\":\"string\",\"enum\":\"abc\"}");
        invalid("\"abc\"", "{\"type\":\"string\",\"enum\":\"abc\"}");
        valid("\"x\"", "{\"enum\":\"0\"}");
        valid("\"x\"", "{\"enum\":0}");
        valid("\"x\"", "{\"enum\":false}");
        invalid("\"x\"", "{\"enum\":true}");
        invalid("\"x\"", "{\"enum\":1}");
        valid("\"x\"", "{\"enum\":{\"a\":\"x\"}}");
        invalid("\"abc\"", "{\"enum\":{\"a\":\"x\"}}");
        valid("null", "{\"enum\":[null]}");
        // (d) a format is checked without a type and with a type that is not built in, never with another built-in type
        valid("\"12345678-1234-1234-1234-123456789abc\"", "{\"format\":\"uuid\"}");
        invalid("\"1.2.3.4\"", "{\"format\":\"uuid\"}");
        invalid("\"x\"", "{\"type\":\"rich-text\",\"format\":\"ip\"}");
        valid("\"1.2.3.4\"", "{\"type\":\"rich-text\",\"format\":\"ip\"}");
        invalid("1", "{\"format\":\"hex-color\"}");
        invalid("null", "{\"format\":\"email\"}");
        invalid("1.5", "{\"format\":\"uuid\"}");
        invalid("[1]", "{\"format\":\"uuid\"}");
        valid("true", "{\"type\":\"boolean\",\"format\":\"email\"}");
        valid("1", "{\"type\":\"integer\",\"format\":\"hex-color\"}");
        valid("1", "{\"type\":[\"bogus\",\"integer\"],\"format\":\"uuid\"}");
        invalid("\"1.2.3.4\"", "{\"type\":[\"bogus\",\"integer\"],\"format\":\"uuid\"}");
        invalid("\"\"", "{\"format\":\"hex-color\"}");
        valid("\"12345678-1234-1234-1234-123456789abc\"", "{\"type\":null,\"format\":\"uuid\"}");
        // the type-error shapes: WordPress's format functions take only strings (ip: anything but a string), QuarkWord
        // refuses
        invalid("[1]", "{\"format\":\"hex-color\"}"); // a PHP type error in WordPress (D7)
        invalid("{\"a\":1}", "{\"type\":\"rich-text\",\"format\":\"date-time\"}"); // a PHP type error in WordPress (D7)
        invalid("[1]", "{\"format\":\"email\"}"); // a PHP type error in WordPress (D7)
        invalid("[1]", "{\"format\":\"ip\"}"); // a PHP type error in WordPress (D7)
        invalid("true", "{\"format\":\"ip\"}"); // a PHP type error in WordPress (D7)
        invalid("1", "{\"format\":\"ip\"}"); // a PHP type error in WordPress (D7)
        invalid("null", "{\"format\":\"ip\"}"); // a PHP type error in WordPress (D7)
        invalid("[1]", "{\"format\":\"hex-color\",\"enum\":[\"\"]}"); // a PHP type error in WordPress (D7)
        invalid("[1]", "{\"format\":\"uri\",\"enum\":[\"\"]}"); // a PHP type error in WordPress (D7)
        // (e) multipleOf 0 refuses every number (fmod gives NAN)
        invalid("2", "{\"type\":\"number\",\"multipleOf\":0}");
        invalid("0", "{\"type\":\"integer\",\"multipleOf\":0}");
        invalid("\"4\"", "{\"type\":\"number\",\"multipleOf\":0.0}");
        valid("4", "{\"type\":\"number\",\"multipleOf\":-2}");
        valid("4", "{\"type\":\"number\",\"multipleOf\":\"2\"}");
        valid("4", "{\"type\":\"number\",\"multipleOf\":null}");
        invalid("4", "{\"type\":\"number\",\"multipleOf\":false}");
        // (f) only PHP integer keys make a map an array: 0 or -?[1-9][0-9]* within 64 bits
        invalid("{\"01\":\"a\"}", "{\"type\":\"array\"}");
        invalid("{\"1.5\":\"a\"}", "{\"type\":\"array\"}");
        invalid("{\" 1\":\"a\"}", "{\"type\":\"array\"}");
        invalid("{\"-0\":\"a\"}", "{\"type\":\"array\"}");
        invalid("{\"00\":\"a\"}", "{\"type\":\"array\"}");
        valid("{\"-1\":\"a\"}", "{\"type\":\"array\"}");
        invalid("{\"9223372036854775808\":\"a\"}", "{\"type\":\"array\"}");
        valid("{\"9223372036854775807\":\"a\"}", "{\"type\":\"array\"}");
        valid("{\"1\":\"a\",\"3\":\"b\"}", "{\"type\":\"array\"}");
        valid("{\"1\":\"a\",\"3\":\"b\"}", "{\"type\":\"array\",\"enum\":[[\"a\",\"b\"]]}");
        invalid("{\"1\":\"a\"}", "{\"type\":\"object\",\"enum\":[[\"a\"]]}");
        valid("{\"0\":\"a\"}", "{\"type\":\"object\",\"enum\":[[\"a\"]]}");
        valid("{\"01\":\"a\"}", "{\"type\":\"object\",\"enum\":[{\"01\":\"a\"}]}");
        invalid("[[\"a\",\"b\"],{\"0\":\"a\",\"1\":\"b\"}]", "{\"type\":\"array\",\"uniqueItems\":true}");
        invalid("[{\"1\":\"a\",\"0\":\"b\"},{\"0\":\"b\",\"1\":\"a\"}]", "{\"type\":\"array\",\"uniqueItems\":true}");
        valid("[{\"0\":\"a\"},{\"1\":\"a\"}]", "{\"type\":\"array\",\"uniqueItems\":true}");
        valid("[-0.0,0.0]", "{\"type\":\"array\",\"uniqueItems\":true}");
        valid("[0,-0.0]", "{\"type\":\"array\",\"uniqueItems\":true}");
        valid("[1,1.0]", "{\"type\":\"array\",\"uniqueItems\":true}");
        // (g) a $ anchor matches before one final line feed: hex colours, UUIDs, IPv4 addresses, date-times and email
        // local parts
        valid("\"#fff\\n\"", "{\"type\":\"string\",\"format\":\"hex-color\"}");
        invalid("\"#fff\\n\\n\"", "{\"type\":\"string\",\"format\":\"hex-color\"}");
        invalid("\"#fff\\r\\n\"", "{\"type\":\"string\",\"format\":\"hex-color\"}");
        valid("\"12345678-1234-1234-1234-123456789abc\\n\"", "{\"type\":\"string\",\"format\":\"uuid\"}");
        valid("\"1.2.3.4\\n\"", "{\"type\":\"string\",\"format\":\"ip\"}");
        invalid("\"::1\\n\"", "{\"type\":\"string\",\"format\":\"ip\"}");
        valid("\"2020-01-01T00:00:00Z\\n\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        valid("\"a\\n@b.co\"", "{\"type\":\"string\",\"format\":\"email\"}");
        invalid("\"a@b.co\\n\"", "{\"type\":\"string\",\"format\":\"email\"}");
        invalid("\"a@b\\n.co\"", "{\"type\":\"string\",\"format\":\"email\"}");
        invalid("\"a\\t@b.co\"", "{\"type\":\"string\",\"format\":\"email\"}");
        // (h) date-time is what rest_parse_date's pattern and strtotime take
        valid("\"2020-01-01t00:00:00\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        invalid("\"2020-01-01T00:00:00z\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        valid("\"2020-01-01T00:00:00+99\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        invalid("\"2020-01-01T00:00:00+99:00\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        valid("\"2020-01-01T00:00:00+24:59\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        invalid("\"2020-01-01T00:00:00+25:00\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        invalid("\"2020-01-01T00:00:00+00:60\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        invalid("\"2020-01-01T00:00:00+0200\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        invalid("\"2020-01-01T00:00:00+2:00\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        valid("\"2020-00-00T00:00:00\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        valid("\"2021-02-31T00:00:00\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        invalid("\"2020-01-32T00:00:00\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        invalid("\"2020-13-01T00:00:00\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        valid("\"2020-01-01T24:59:59\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        invalid("\"2020-01-01T25:00:00\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        invalid("\"2020-01-01T23:60:00\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        valid("\"2020-01-01T23:59:60\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        invalid("\"2020-01-01T00:00:61\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        valid("\"2020-01-01T00:00:00.123456789123Z\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        invalid("\"2020-01-01T00:00:00.Z\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        valid("\"0000-00-00T00:00:00\"", "{\"type\":\"string\",\"format\":\"date-time\"}");
        // (i) the enum compares the value sanitised by its format (sanitize_text_field, sanitize_textarea_field,
        // sanitize_hex_color, sanitize_url)
        invalid("\" 7\"", "{\"type\":\"string\",\"format\":\"text-field\",\"enum\":[\" 7\"]}");
        valid("\" 7\"", "{\"type\":\"string\",\"format\":\"text-field\",\"enum\":[\"7\"]}");
        valid("\"a   b\"", "{\"type\":\"string\",\"format\":\"text-field\",\"enum\":[\"a b\"]}");
        valid("\"a\\nb\"", "{\"type\":\"string\",\"format\":\"text-field\",\"enum\":[\"a b\"]}");
        valid("\"a\\nb\"", "{\"type\":\"string\",\"format\":\"textarea-field\",\"enum\":[\"a\\nb\"]}");
        invalid("\"a\\nb\"", "{\"type\":\"string\",\"format\":\"textarea-field\",\"enum\":[\"a b\"]}");
        valid("\"<b>x</b>\"", "{\"type\":\"string\",\"format\":\"text-field\",\"enum\":[\"x\"]}");
        valid("\"a%20b\"", "{\"type\":\"string\",\"format\":\"text-field\",\"enum\":[\"ab\"]}");
        invalid("\" 7\"", "{\"type\":\"string\",\"format\":\"email\",\"enum\":[\"7\"]}");
        invalid("\" 7\"", "{\"type\":\"string\",\"format\":\"uuid\",\"enum\":[\"7\"]}");
        invalid("\" 7\"", "{\"type\":\"string\",\"format\":\"bogus\",\"enum\":[\"7\"]}");
        valid("\" 7\"", "{\"type\":\"string\",\"format\":\"uri\",\"enum\":[\"http://7\"]}");
        valid("\"x.y\"", "{\"type\":\"string\",\"format\":\"uri\",\"enum\":[\"http://x.y\"]}");
        valid("\"http://x.y/a b\"", "{\"type\":\"string\",\"format\":\"uri\",\"enum\":[\"http://x.y/a%20b\"]}");
        invalid("\"javascript:alert(1)\"", "{\"type\":\"string\",\"format\":\"uri\",\"enum\":[\"alert(1)\"]}");
        invalid("\"zzz\"", "{\"type\":\"string\",\"format\":\"hex-color\",\"enum\":[\"\"]}");
        invalid("\"\"", "{\"type\":\"string\",\"format\":\"hex-color\",\"enum\":[\"\"]}");
        valid("\"#fff\\n\"", "{\"type\":\"string\",\"format\":\"hex-color\",\"enum\":[\"#fff\\n\"]}");
        invalid("\" a@b.co \"", "{\"type\":\"string\",\"format\":\"email\",\"enum\":[\"a@b.co\"]}");
        invalid(
                "\" 2020-01-01T00:00:00Z\"",
                "{\"type\":\"string\",\"format\":\"date-time\",\"enum\":[\"2020-01-01T00:00:00Z\"]}");
        valid("[1]", "{\"format\":\"text-field\",\"enum\":[\"\"]}");
        valid("1", "{\"format\":\"text-field\",\"enum\":[\"1\"]}");
        valid("true", "{\"type\":\"rich-text\",\"format\":\"text-field\",\"enum\":[\"1\"]}");
        invalid("true", "{\"type\":\"rich-text\",\"format\":\"text-field\",\"enum\":[1]}");
        // (j) the required list wins over the per-property flag, which counts only without a list and only as true
        valid(
                "{\"a\":1}",
                "{\"type\":\"object\",\"required\":[\"a\"],\"properties\":{\"a\":{\"type\":\"integer\"},\"b\":{\"type\":\"integer\",\"required\":true}}}");
        valid(
                "{}",
                "{\"type\":\"object\",\"required\":[],\"properties\":{\"b\":{\"type\":\"integer\",\"required\":true}}}");
        invalid(
                "{}",
                "{\"type\":\"object\",\"required\":true,\"properties\":{\"b\":{\"type\":\"integer\",\"required\":true}}}");
        invalid("{}", "{\"type\":\"object\",\"properties\":{\"b\":{\"type\":\"integer\",\"required\":true}}}");
        valid("{}", "{\"type\":\"object\",\"properties\":{\"b\":{\"required\":1}}}");
        invalid("{}", "{\"type\":\"object\",\"required\":null,\"properties\":{\"b\":{\"required\":true}}}");
        invalid("{}", "{\"type\":\"object\",\"required\":{\"x\":\"a\"}}");
        valid("{\"a\":null}", "{\"type\":\"object\",\"required\":[\"a\"]}");
        // (k) an integer beyond 64 bits is a float in PHP: no boolean, an integer and a number; (int) wraps it for the
        // enum
        invalid("18446744073709551617", "{\"type\":\"boolean\"}");
        valid("18446744073709551617", "{\"type\":\"integer\"}");
        valid("18446744073709551617", "{\"type\":\"number\"}");
        invalid("9223372036854775808", "{\"type\":\"boolean\"}");
        invalid("9223372036854775807", "{\"type\":\"boolean\"}");
        valid("\"18446744073709551617\"", "{\"type\":\"integer\"}");
        valid("18446744073709551616", "{\"type\":\"integer\",\"enum\":[0]}");
        invalid("18446744073709551616", "{\"type\":\"integer\",\"enum\":[1]}");
        invalid("1e+20", "{\"type\":\"integer\",\"enum\":[-8446744073709551616]}");
        valid("9223372036854775808", "{\"type\":\"integer\",\"minimum\":1}");
        invalid("18446744073709551617", "{\"type\":\"string\"}");
        valid("18446744073709551617", "{\"type\":\"array\"}");
        valid("1e400", "{\"type\":\"integer\"}");
        invalid("1e400", "{\"type\":\"number\",\"maximum\":1}");
        valid("1e400", "{\"type\":\"integer\",\"enum\":[0]}");
        invalid("1e400", "{\"type\":\"boolean\"}");
        // bound keywords that are not numbers
        invalid("\"ab\"", "{\"type\":\"string\",\"minLength\":\"3\"}");
        invalid("\"ab\"", "{\"type\":\"string\",\"maxLength\":1.5}");
        valid("\"ab\"", "{\"type\":\"string\",\"maxLength\":true}");
        valid("7", "{\"type\":\"number\",\"minimum\":\"5\"}");
        valid("7", "{\"type\":\"number\",\"minimum\":null}");
        valid("5", "{\"type\":\"number\",\"minimum\":5,\"exclusiveMinimum\":\"0\"}");
        invalid("5", "{\"type\":\"number\",\"minimum\":5,\"exclusiveMinimum\":\"yes\"}");
        valid("[1]", "{\"type\":\"array\",\"items\":true}");
        valid("[1]", "{\"type\":\"array\",\"items\":[{\"type\":\"string\"}]}");
        invalid("{\"a\":1}", "{\"type\":\"object\",\"properties\":{\"a\":null},\"additionalProperties\":false}");
        valid("{\"a\":1}", "{\"type\":\"object\",\"properties\":{\"a\":true},\"additionalProperties\":false}");
        valid("[\"1\"]", "{\"type\":\"object\",\"properties\":{\"0\":{\"type\":\"integer\"}}}");
        invalid("\"\"", "{\"type\":\"object\",\"required\":[\"a\"]}");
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

    private static void valid(String value, String schema) {
        assertThat(AttributeValidator.valid(node(value), node(schema), "p"))
                .as("%s is valid for %s", value, schema)
                .isTrue();
    }

    private static void invalid(String value, String schema) {
        assertThat(AttributeValidator.valid(node(value), node(schema), "p"))
                .as("%s is invalid for %s", value, schema)
                .isFalse();
    }

    private static JsonNode node(String text) {
        return TestBlocks.json(text, JsonNode.class);
    }
}
