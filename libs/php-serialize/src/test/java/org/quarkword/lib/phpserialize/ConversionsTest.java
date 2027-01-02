package org.quarkword.lib.phpserialize;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ConversionsTest {

    @Test
    void listArrayBecomesList() {
        assertThat(PhpSerialize.parse("a:2:{i:0;i:1;i:1;s:1:\"x\";}").toJavaObject())
                .isEqualTo(List.of(1L, "x"));
    }

    @Test
    void emptyArrayBecomesEmptyList() {
        assertThat(PhpArray.empty().toJavaObject()).isEqualTo(List.of());
    }

    @Test
    void listMayContainNulls() {
        assertThat(PhpSerialize.parse("a:1:{i:0;N;}").toJavaObject()).isEqualTo(java.util.Arrays.asList((Object) null));
    }

    @Test
    void assocArrayBecomesOrderedMapWithStringKeys() {
        Object o = PhpSerialize.parse("a:2:{s:1:\"b\";i:1;i:7;N;}").toJavaObject();
        assertThat(o).isInstanceOf(LinkedHashMap.class);
        @SuppressWarnings("unchecked")
        Map<String, Object> m = (Map<String, Object>) o;
        assertThat(m).containsExactly(entry("b", (Object) 1L), entry("7", null));
    }

    @Test
    void objectBecomesMapWithUnmangledPropertyNames() {
        Object o = PhpSerialize.parse("O:3:\"Foo\":3:{s:3:\"pub\";i:1;s:8:\"\0Foo\0prv\";i:2;s:6:\"\0*\0pro\";i:3;}")
                .toJavaObject();
        @SuppressWarnings("unchecked")
        Map<String, Object> m = (Map<String, Object>) o;
        assertThat(m).containsExactly(entry("pub", (Object) 1L), entry("prv", (Object) 2L), entry("pro", (Object) 3L));
    }

    @Test
    void scalarsAndOthers() {
        assertThat(PhpNull.INSTANCE.toJavaObject()).isNull();
        assertThat(PhpBool.TRUE.toJavaObject()).isEqualTo(true);
        assertThat(new PhpInt(3).toJavaObject()).isEqualTo(3L);
        assertThat(new PhpFloat(1.5).toJavaObject()).isEqualTo(1.5);
        assertThat(PhpString.of("hi").toJavaObject()).isEqualTo("hi");
        assertThat(new PhpEnum("Suit", "Hearts").toJavaObject()).isEqualTo("Suit:Hearts");
        assertThat(new PhpCustomObject("Foo", "x".getBytes(UTF_8)).toJavaObject())
                .isEqualTo("x");
        assertThat(new PhpReference(1, PhpReference.Kind.OBJECT).toJavaObject()).isNull();
    }

    @Test
    void toJsonOfMixedDocument() {
        String json = PhpSerialize.parse(
                        "a:3:{s:1:\"a\";a:2:{i:0;i:1;i:1;d:0.5;}s:1:\"b\";s:5:\"q\"\\\n\u0001\";s:1:\"c\";b:1;}")
                .toJson();
        assertThat(json).isEqualTo("{\"a\":[1,0.5],\"b\":\"q\\\"\\\\\\n\\u0001\",\"c\":true}");
    }

    @Test
    void toJsonEdgeCases() {
        assertThat(PhpArray.empty().toJson()).isEqualTo("[]");
        assertThat(PhpNull.INSTANCE.toJson()).isEqualTo("null");
        assertThat(new PhpFloat(Double.NaN).toJson()).isEqualTo("null");
        assertThat(new PhpFloat(2.0).toJson()).isEqualTo("2");
        assertThat(new PhpFloat(1e25).toJson()).isEqualTo("1.0e+25");
        assertThat(new PhpInt(-5).toJson()).isEqualTo("-5");
        assertThat(PhpString.of("\u00e9\t").toJson()).isEqualTo("\"\u00e9\\t\"");
        assertThat(new PhpObject(
                                "Foo",
                                PhpArray.builder().put("x", PhpNull.INSTANCE).build())
                        .toJson())
                .isEqualTo("{\"x\":null}");
        assertThat(new PhpObject("Foo", PhpArray.empty()).toJson()).isEqualTo("{}");
        assertThat(new PhpEnum("Suit", "Hearts").toJson()).isEqualTo("\"Suit:Hearts\"");
        assertThat(new PhpReference(1, PhpReference.Kind.OBJECT).toJson()).isEqualTo("null");
        assertThat(PhpArray.builder().put(3, PhpBool.FALSE).build().toJson()).isEqualTo("{\"3\":false}");
    }

    /**
     * Every escape and float text {@code toJson()} writes, pinned byte for byte: {@code /}, every character outside
     * ASCII, U+2028 and U+007F as they are, controls as PHP's {@code json_encode} escapes them, NaN and the infinities
     * as {@code null}.
     */
    @Test
    void toJsonPinsEveryEscape() {
        StringBuilder controls = new StringBuilder();
        for (char c = 0; c < 0x20; c++) {
            controls.append(c);
        }
        controls.append('\u007f');
        PhpArray array = PhpArray.of(
                PhpString.of("a/b"),
                PhpString.of("\u00e9"),
                PhpString.of("\u2028"),
                PhpString.of("\ud83d\ude00"),
                PhpString.of("<&>'\""),
                PhpString.of(controls.toString()),
                new PhpFloat(1.5),
                new PhpFloat(1e25),
                new PhpFloat(-0.0),
                new PhpFloat(Double.NaN),
                new PhpFloat(Double.POSITIVE_INFINITY),
                new PhpInt(9223372036854775807L));
        assertThat(array.toJson())
                .isEqualTo("[\"a/b\",\"\u00e9\",\"\u2028\",\"\ud83d\ude00\",\"<&>'\\\"\",\"\\u0000\\u0001\\u0002"
                        + "\\u0003\\u0004\\u0005\\u0006\\u0007\\b\\t\\n\\u000b\\f\\r\\u000e\\u000f\\u0010\\u0011"
                        + "\\u0012\\u0013\\u0014\\u0015\\u0016\\u0017\\u0018\\u0019\\u001a\\u001b\\u001c\\u001d"
                        + "\\u001e\\u001f\u007f\",1.5,1.0e+25,-0,null,null,9223372036854775807]");
    }

    @Test
    void referencesResolveToCopiesOfTheirTarget() { // #14
        assertThat(PhpSerialize.parse("a:2:{i:0;a:1:{i:0;i:1;}i:1;R:2;}").toJavaObject())
                .isEqualTo(List.of(List.of(1L), List.of(1L)));
        assertThat(PhpSerialize.parse("a:2:{i:0;a:1:{i:0;i:1;}i:1;R:2;}").toJson())
                .isEqualTo("[[1],[1]]");
        assertThat(PhpSerialize.parse("a:2:{i:0;O:8:\"stdClass\":1:{s:1:\"p\";i:7;}i:1;r:2;}")
                        .toJson())
                .isEqualTo("[{\"p\":7},{\"p\":7}]");
        assertThat(PhpSerialize.parse("a:3:{i:0;O:8:\"stdClass\":0:{}i:1;r:2;i:2;r:3;}")
                        .toJson())
                .isEqualTo("[{},{},{}]");
        assertThat(PhpSerialize.parse("a:3:{i:0;O:8:\"stdClass\":0:{}i:1;r:2;i:2;R:3;}")
                        .toJson())
                .isEqualTo("[{},{},{}]");
        assertThat(PhpSerialize.parse("a:2:{s:1:\"x\";i:1;s:1:\"y\";R:2;}").toJson())
                .isEqualTo("{\"x\":1,\"y\":1}");
    }

    @Test
    void resolvedCopiesAreIndependent() {
        @SuppressWarnings("unchecked")
        List<Object> list = (List<Object>)
                PhpSerialize.parse("a:2:{i:0;a:1:{i:0;i:1;}i:1;R:2;}").toJavaObject();
        assertThat(list.get(0)).isEqualTo(list.get(1)).isNotSameAs(list.get(1));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {"a:1:{i:0;R:1;}", "O:8:\"stdClass\":1:{s:1:\"a\";r:1;}", "a:1:{s:1:\"a\";a:1:{s:1:\"b\";R:1;}}"})
    void referenceCyclesThrow(String in) { // #14
        PhpValue value = PhpSerialize.parse(in);
        assertThatThrownBy(value::toJavaObject)
                .isInstanceOf(PhpSerializeException.class)
                .hasMessage("cyclic reference");
        assertThatThrownBy(value::toJson)
                .isInstanceOf(PhpSerializeException.class)
                .hasMessage("cyclic reference");
    }

    @Test
    void referenceExpansionIsBounded() {
        // element k holds two R: references to element k-1, so element 25 stands for 2^24 copies of element 1
        StringBuilder doc = new StringBuilder("a:26:{i:0;a:1:{i:0;i:1;}");
        int previous = 2; // slot of element 0; its i:1 takes slot 3
        for (int k = 1; k <= 25; k++) {
            doc.append("i:")
                    .append(k)
                    .append(";a:2:{i:0;R:")
                    .append(previous)
                    .append(";i:1;R:")
                    .append(previous)
                    .append(";}");
            previous = 3 + k; // element k takes the next slot; its R: entries take none
        }
        doc.append('}');
        PhpValue value = PhpSerialize.parse(doc.toString());
        assertThatThrownBy(value::toJavaObject)
                .isInstanceOf(PhpSerializeException.class)
                .hasMessageContaining("expand");
    }

    @Test
    void chainedReferencesThatNestTooDeepThrowInsteadOfOverflowingTheStack() {
        // element k is a 200-deep nest whose leaf refers to element k-1's root; PHP 8.4 accepts the document
        int n = 20;
        int depth = 200;
        StringBuilder doc = new StringBuilder("a:").append(n).append(":{");
        int nextSlot = 2; // slot 1 is the outer list
        int previousRoot = 0;
        for (int k = 0; k < n; k++) {
            doc.append("i:").append(k).append(';');
            int root = nextSlot;
            doc.append("a:1:{i:0;".repeat(depth));
            nextSlot += depth;
            if (k == 0) {
                doc.append("i:0;");
                nextSlot++;
            } else {
                doc.append("R:").append(previousRoot).append(';'); // an R: takes no slot
            }
            doc.append("}".repeat(depth));
            previousRoot = root;
        }
        doc.append('}');
        PhpValue value = PhpSerialize.parse(doc.toString());
        assertThatThrownBy(value::toJavaObject)
                .isInstanceOf(PhpSerializeException.class)
                .hasMessageContaining("too deep");
        assertThatThrownBy(value::toJson)
                .isInstanceOf(PhpSerializeException.class)
                .hasMessageContaining("too deep");
    }

    @Test
    void referencesMayNestUpToTheDepthLimit() {
        // an R: to a 1000-deep nest, placed one level down, resolves to depth 1001 (under the 1024 limit)
        String nest = "a:1:{i:0;".repeat(1000) + "i:7;" + "}".repeat(1000);
        PhpValue value = PhpSerialize.parse("a:2:{i:0;" + nest + "i:1;R:2;}", ParseOptions.DEFAULTS.withMaxDepth(1024));
        assertThat(value.toJson()).endsWith("[7" + "]".repeat(1000) + "]");
    }

    @Test
    void aMegabyteBehindAThousandReferencesFailsFastAndAllocatesLittle() {
        // one text of 1,000,000 bytes that 1,000 back-references repeat: a gigabyte if written out
        int size = 1_000_000;
        StringBuilder doc = new StringBuilder("a:1001:{i:0;s:" + size + ":\"")
                .append("x".repeat(size))
                .append("\";");
        for (int k = 1; k <= 1_000; k++) {
            doc.append("i:").append(k).append(";R:2;");
        }
        doc.append('}');
        PhpValue value = PhpSerialize.parse(doc.toString());
        var threads = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();

        for (Runnable conversion : List.<Runnable>of(value::toJavaObject, value::toJson)) {
            long before = threads.getCurrentThreadAllocatedBytes();
            long started = System.nanoTime();
            assertThatThrownBy(conversion::run)
                    .isInstanceOf(PhpSerializeException.class)
                    .hasMessage("back-references expand to more than 67108864 bytes (maxExpandedBytes)");
            // nothing was copied: far less than the megabyte of the text itself, in far less than a second
            assertThat(threads.getCurrentThreadAllocatedBytes() - before).isLessThan(500_000L);
            assertThat(System.nanoTime() - started).isLessThan(1_000_000_000L);
        }
    }

    @Test
    void theExpansionBudgetCountsTheBytesOfEveryCopy() {
        // a 10-byte text, its 3-byte key inside a referenced array, and nine references to that array
        StringBuilder doc = new StringBuilder("a:10:{i:0;a:1:{s:3:\"key\";s:10:\"0123456789\";}");
        for (int k = 1; k <= 9; k++) {
            doc.append("i:").append(k).append(";R:2;");
        }
        doc.append('}');
        PhpValue value = PhpSerialize.parse(doc.toString());
        // each copy holds 13 bytes: nine copies are 117
        ParseOptions enough = ParseOptions.DEFAULTS.withMaxExpandedBytes(117);
        ParseOptions oneShort = ParseOptions.DEFAULTS.withMaxExpandedBytes(116);

        List<Object> copies = new java.util.ArrayList<>((List<?>) value.toJavaObject(enough));
        assertThat(copies).hasSize(10).containsOnly(Map.of("key", "0123456789"));
        assertThat(value.toJson(enough)).startsWith("[{\"key\":\"0123456789\"},{\"key\":\"0123456789\"},");
        assertThatThrownBy(() -> value.toJavaObject(oneShort))
                .isInstanceOf(PhpSerializeException.class)
                .hasMessage("back-references expand to more than 116 bytes (maxExpandedBytes)");
        assertThatThrownBy(() -> value.toJson(oneShort))
                .isInstanceOf(PhpSerializeException.class)
                .hasMessage("back-references expand to more than 116 bytes (maxExpandedBytes)");
        // a budget of nothing still converts what is not a copy
        assertThat(PhpSerialize.parse("a:2:{i:0;s:3:\"abc\";i:1;i:5;}")
                        .toJavaObject(ParseOptions.DEFAULTS.withMaxExpandedBytes(0)))
                .isEqualTo(List.of("abc", 5L));
    }

    @Test
    void theExpansionBudgetCountsClassNamesAndCustomPayloads() {
        // an object and a custom-serialized object, each named a second time
        PhpValue object = PhpSerialize.parse("a:2:{i:0;O:5:\"Thing\":1:{s:1:\"p\";s:2:\"ab\";}i:1;r:2;}");
        PhpValue custom = PhpSerialize.parse("a:2:{i:0;C:3:\"Foo\":4:{abcd}i:1;r:2;}");

        // the class name 5, the key 1, the text 2
        assertThat(object.toJson(ParseOptions.DEFAULTS.withMaxExpandedBytes(8)))
                .isEqualTo("[{\"p\":\"ab\"},{\"p\":\"ab\"}]");
        assertThatThrownBy(() -> object.toJson(ParseOptions.DEFAULTS.withMaxExpandedBytes(7)))
                .isInstanceOf(PhpSerializeException.class);
        // the class name 3 and the payload 4
        assertThat(custom.toJson(ParseOptions.DEFAULTS.withMaxExpandedBytes(7))).isEqualTo("[\"abcd\",\"abcd\"]");
        assertThatThrownBy(() -> custom.toJson(ParseOptions.DEFAULTS.withMaxExpandedBytes(6)))
                .isInstanceOf(PhpSerializeException.class);
    }

    @Test
    void textThatNoReferenceRepeatsDoesNotCountTowardsTheExpansionBudget() {
        // 68 MiB of text in two strings, more than the budget, and one reference to a small value
        PhpString big = PhpString.of("y".repeat(34 * 1024 * 1024));
        PhpValue value = PhpArray.of(big, big, new PhpInt(7), new PhpReference(4, PhpReference.Kind.REFERENCE));

        List<?> list = (List<?>) value.toJavaObject();

        assertThat(list).hasSize(4);
        assertThat(list.get(3)).isEqualTo(7L);
    }

    @Test
    void referencesThatMultiplyTextStopAtTheBudget() {
        // each level repeats the level below a hundred times: 5,000 bytes become 5 GB in three levels
        StringBuilder doc = new StringBuilder("a:4:{i:0;s:5000:\"" + "y".repeat(5_000) + "\";");
        int slot = 2;
        for (int level = 1; level <= 3; level++) {
            doc.append("i:").append(level).append(";a:100:{");
            int target = slot;
            slot++;
            for (int i = 0; i < 100; i++) {
                doc.append("i:").append(i).append(";R:").append(target).append(';');
            }
            doc.append('}');
        }
        doc.append('}');
        PhpValue value = PhpSerialize.parse(doc.toString());

        assertThatThrownBy(value::toJson)
                .isInstanceOf(PhpSerializeException.class)
                .hasMessageContaining("maxExpandedBytes");
    }

    @Test
    void onlyValuesCopiedForReferencesCountTowardsTheExpansionLimit() {
        // a document of a million values with one reference is not an expansion
        int n = 1_000_000;
        StringBuilder doc = new StringBuilder("a:").append(n).append(":{");
        for (int k = 0; k < n - 1; k++) {
            doc.append("i:").append(k).append(";i:").append(k).append(';');
        }
        doc.append("i:").append(n - 1).append(";R:2;}");
        PhpValue value = PhpSerialize.parse(doc.toString());
        List<?> list = (List<?>) value.toJavaObject();
        assertThat(list).hasSize(n);
        assertThat(list.get(n - 1)).isEqualTo(0L);
    }

    @Test
    void toJsonWritesFloatsAsPhpJsonEncodeDoes() {
        // PHP 8.4: json_encode() of each double
        assertThat(new PhpFloat(1e7).toJson()).isEqualTo("10000000");
        assertThat(new PhpFloat(1e-7).toJson()).isEqualTo("1.0e-7");
        assertThat(new PhpFloat(1.5e300).toJson()).isEqualTo("1.5e+300");
        assertThat(new PhpFloat(1e17).toJson()).isEqualTo("1.0e+17");
        assertThat(new PhpFloat(123456789012345678.0).toJson()).isEqualTo("1.2345678901234568e+17");
        assertThat(new PhpFloat(1e15).toJson()).isEqualTo("1000000000000000");
        assertThat(new PhpFloat(-0.0).toJson()).isEqualTo("-0");
        assertThat(new PhpFloat(0.1 + 0.2).toJson()).isEqualTo("0.30000000000000004");
        assertThat(new PhpFloat(Double.NEGATIVE_INFINITY).toJson()).isEqualTo("null");
    }

    @Test
    void danglingReferenceInAHandBuiltTreeReadsAsNull() {
        PhpArray handBuilt = PhpArray.of(new PhpInt(1), new PhpReference(9, PhpReference.Kind.REFERENCE));
        assertThat(handBuilt.toJavaObject()).isEqualTo(java.util.Arrays.asList(1L, null));
        assertThat(handBuilt.toJson()).isEqualTo("[1,null]");
    }

    @Test
    void toJsonUsesVisiblePropertyNames() { // #27
        assertThat(PhpSerialize.parse("O:3:\"Foo\":3:{s:3:\"pub\";i:1;s:8:\"\0Foo\0prv\";i:2;s:6:\"\0*\0pro\";i:3;}")
                        .toJson())
                .isEqualTo("{\"pub\":1,\"prv\":2,\"pro\":3}");
        PhpValue publicLast = PhpSerialize.parse("O:3:\"Foo\":2:{s:6:\"\0Foo\0a\";i:1;s:1:\"a\";i:2;}");
        assertThat(publicLast.toJson()).isEqualTo("{\"a\":2}");
        assertThat(publicLast.toJavaObject()).isEqualTo(Map.of("a", 2L));
        PhpValue publicFirst = PhpSerialize.parse("O:3:\"Foo\":2:{s:1:\"a\";i:2;s:4:\"\0*\0a\";i:1;}");
        assertThat(publicFirst.toJson()).isEqualTo("{\"a\":2}");
        PhpValue twoHidden = PhpSerialize.parse("O:3:\"Foo\":2:{s:6:\"\0Foo\0a\";i:1;s:4:\"\0*\0a\";i:2;}");
        assertThat(twoHidden.toJson()).isEqualTo("{\"a\":1}");
    }

    @Test
    void longChainsOfObjectHandlesResolveWithoutRecursion() {
        // PHP: every r: in the chain is the same object; json_encode gives [{},{},{},{}] for three handles
        assertThat(PhpSerialize.parse("a:4:{i:0;O:8:\"stdClass\":0:{}i:1;r:2;i:2;r:3;i:3;r:4;}")
                        .toJson())
                .isEqualTo("[{},{},{},{}]");
        int n = 20_000;
        StringBuilder doc = new StringBuilder("a:").append(n).append(":{i:0;O:8:\"stdClass\":0:{}");
        for (int k = 1; k < n; k++) {
            doc.append("i:").append(k).append(";r:").append(k + 1).append(';');
        }
        doc.append('}');
        PhpValue value = PhpSerialize.parse(doc.toString());
        assertThat((List<?>) value.toJavaObject()).hasSize(n);
        assertThat(value.toJson()).startsWith("[{},{},{}").hasSize(2 * n + (n - 1) + 2);
    }

    @Test
    void integerTextAndIntegerKeysNoLongerCollide() { // #28
        assertThat(PhpSerialize.parse("a:2:{s:1:\"1\";i:1;i:1;i:2;}").toJavaObject())
                .isEqualTo(Map.of("1", 2L));
    }
}
