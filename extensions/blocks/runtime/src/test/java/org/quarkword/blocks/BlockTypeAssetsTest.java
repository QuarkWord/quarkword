package org.quarkword.blocks;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The asset keys of a {@code block.json} become the type's handles as WordPress's
 * {@code register_block_type_from_metadata} names them. Every expected value was recorded from WordPress 7.1.3 in php
 * 8.4, registering the same {@code block.json} on the twentytwentyfive theme: the third-party types with their files
 * present, the {@code core/} types from a folder among WordPress's own blocks, where WordPress treats them as core.
 * The {@code d}-tests pin the differences the README lists, with WordPress's answer in a comment.
 */
class BlockTypeAssetsTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static BlockType type(String json) {
        try {
            return BlockType.fromBlockJson(JSON.readTree(json));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private record Handles(
            List<String> style,
            List<String> editorStyle,
            List<String> viewStyle,
            List<String> script,
            List<String> editorScript,
            List<String> viewScript,
            List<String> viewScriptModule) {

        static Handles of(BlockType type) {
            return new Handles(
                    type.styleHandles(),
                    type.editorStyleHandles(),
                    type.viewStyleHandles(),
                    type.scriptHandles(),
                    type.editorScriptHandles(),
                    type.viewScriptHandles(),
                    type.viewScriptModuleIds());
        }
    }

    @Test
    void filePathsOfAThirdPartyTypeGetGeneratedHandles() {
        BlockType type = type("{\"name\":\"acme/hero-box\",\"style\":\"file:./style.css\","
                + "\"editorStyle\":[\"file:./editor.css\",\"acme-shared\",\"file:./editor2.css\"],"
                + "\"viewStyle\":\"file:./view.css\",\"script\":\"file:./index.js\","
                + "\"editorScript\":[\"file:./index.js\",\"file:./index2.js\"],\"viewScript\":\"file:./view.js\","
                + "\"viewScriptModule\":\"file:./view.js\"}");
        assertThat(Handles.of(type))
                .isEqualTo(new Handles(
                        List.of("acme-hero-box-style"),
                        List.of("acme-hero-box-editor-style", "acme-shared", "acme-hero-box-editor-style-3"),
                        List.of("acme-hero-box-view-style"),
                        List.of("acme-hero-box-script"),
                        List.of("acme-hero-box-editor-script", "acme-hero-box-editor-script-2"),
                        List.of("acme-hero-box-view-script"),
                        List.of("acme-hero-box-view-script-module")));
    }

    @Test
    void handlesAndModuleIdsAreKeptAsWrittenAndCountTheirPlace() {
        BlockType type = type("{\"name\":\"acme/plain\","
                + "\"style\":[\"a-handle\",\"file:./style.css\",\"file:./style2.css\"],"
                + "\"viewScriptModule\":[\"@acme/mod\",\"file:./view.js\"]}");
        assertThat(Handles.of(type))
                .isEqualTo(new Handles(
                        List.of("a-handle", "acme-plain-style-2", "acme-plain-style-3"),
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of("@acme/mod", "acme-plain-view-script-module-2")));
    }

    @Test
    void emptyNullAndOtherValuesGiveNoHandleButKeepTheirPlace() {
        BlockType type = type("{\"name\":\"acme/three\",\"style\":null,"
                + "\"editorStyle\":[\"\",\"file:./editor.css\"],\"viewStyle\":{\"a\":\"file:./view.css\"},"
                + "\"script\":\"x-handle\",\"viewScriptModule\":[null,\"@m/x\"]}");
        assertThat(Handles.of(type))
                .isEqualTo(new Handles(
                        List.of(),
                        List.of("acme-three-editor-style-2"),
                        List.of(),
                        List.of("x-handle"),
                        List.of(),
                        List.of(),
                        List.of("@m/x")));
    }

    @Test
    void aCoreTypesFirstStylesheetIsAlwaysItsOwn() {
        BlockType type =
                type("{\"name\":\"core/xa\",\"style\":[\"custom-a\",\"custom-b\"],\"editorStyle\":\"custom-e\"}");
        assertThat(type.styleHandles()).containsExactly("wp-block-xa", "custom-b");
        assertThat(type.editorStyleHandles()).containsExactly("wp-block-xa-editor");
        BlockType scalars = type("{\"name\":\"core/xe\",\"style\":7,\"editorStyle\":true,\"viewStyle\":2.5,"
                + "\"viewScriptModule\":[3,\"0\",\"\"]}");
        assertThat(Handles.of(scalars))
                .isEqualTo(new Handles(
                        List.of("wp-block-xe"),
                        List.of("wp-block-xe-editor"),
                        List.of("wp-block-xe-view"),
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of("3")));
    }

    @Test
    void scriptsOfACoreTypeKeepTheirNamesAndPathsGetTheBlocksHandles() {
        BlockType type = type("{\"name\":\"core/xh\",\"script\":[\"h0\",\"h1\"],\"editorScript\":\"eh\","
                + "\"viewScript\":[\"v0\",\"file:./index.js\"],\"viewScriptModule\":[\"file:./index.js\",\"m\"]}");
        assertThat(type.scriptHandles()).containsExactly("h0", "h1");
        assertThat(type.editorScriptHandles()).containsExactly("eh");
        assertThat(type.viewScriptHandles()).containsExactly("v0", "wp-block-xh-view-2");
        assertThat(type.viewScriptModuleIds()).containsExactly("wp-block-xh-view-script-module", "m");
        BlockType paths = type("{\"name\":\"core/xg\",\"script\":[\"file:./index.js\",\"h\"],"
                + "\"viewScript\":\"file:./index.js\"}");
        assertThat(paths.scriptHandles()).containsExactly("wp-block-xg", "h");
        assertThat(paths.viewScriptHandles()).containsExactly("wp-block-xg-view");
        assertThat(paths.styleHandles()).containsExactly("wp-block-xg");
        assertThat(paths.editorStyleHandles()).containsExactly("wp-block-xg-editor");
    }

    @Test
    void numbersAndTrueAreHandlesInPhpsStringFormAndEmptyValuesGiveNone() {
        BlockType type = type("{\"name\":\"core/xk\","
                + "\"style\":[5,true,1.5,null,0,false,\"0\",-1,1e20,0.1,-0.0,\"-0\"],"
                + "\"viewStyle\":[5,true,1.5,1e15,100000000000000.0,0.30000000000000004],"
                + "\"script\":[\"h0\",0,\"file:./index.js\"],\"editorScript\":[true,12345678901234567890]}");
        assertThat(type.styleHandles()).containsExactly("wp-block-xk", "1", "1.5", "-1", "1.0E+20", "0.1", "-0");
        assertThat(type.editorStyleHandles()).containsExactly("wp-block-xk-editor");
        assertThat(type.viewStyleHandles())
                .containsExactly("wp-block-xk-view", "1", "1.5", "1.0E+15", "1.0E+14", "0.3");
        assertThat(type.scriptHandles()).containsExactly("h0", "wp-block-xk-3");
        assertThat(type.editorScriptHandles()).containsExactly("1", "1.2345678901235E+19");
        BlockType other = type("{\"name\":\"acme/x\",\"style\":[\"acme-a\",5,\"\",\"file:./x.css\",true,1.5,null,"
                + "\"file:./y.css\",0,\"0\",-1,false,\"file:./x.css\"],\"editorStyle\":7,\"viewStyle\":\"0\"}");
        assertThat(other.styleHandles())
                .containsExactly(
                        "acme-a", "5", "acme-x-style-4", "1", "1.5", "acme-x-style-8", "-1", "acme-x-style-13");
        assertThat(other.editorStyleHandles()).containsExactly("7");
        assertThat(other.viewStyleHandles()).isEmpty();
    }

    @Test
    void aCoreTypeWithoutStylesGetsItsBlockAndEditorHandles() {
        assertThat(Handles.of(type("{\"name\":\"core/xbare\"}")))
                .isEqualTo(new Handles(
                        List.of("wp-block-xbare"),
                        List.of("wp-block-xbare-editor"),
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of()));
        assertThat(type("{\"name\":\"core/xnull\",\"style\":null}").styleHandles())
                .containsExactly("wp-block-xnull");
    }

    @Test
    void anEmptyStyleValueGivesACoreTypeNoHandle() {
        BlockType type = type("{\"name\":\"core/xc\",\"style\":\"0\",\"editorStyle\":0}");
        assertThat(type.styleHandles()).isEmpty();
        assertThat(type.editorStyleHandles()).isEmpty();
        BlockType lists = type("{\"name\":\"core/xb\",\"style\":[\"\",\"x\"],\"editorStyle\":[\"0\",\"y\"]}");
        assertThat(lists.styleHandles()).containsExactly("x");
        assertThat(lists.editorStyleHandles()).containsExactly("y");
        assertThat(type("{\"name\":\"core/xmix\",\"style\":[],\"editorStyle\":\"\"}")
                        .styleHandles())
                .isEmpty();
    }

    // Differences from WordPress (README D1-D3)

    @Test
    void d1NumbersAreTextWhereWordPressKeepsThePhpValue() {
        // WordPress's handle list holds the integer 5 and true; here they are "5" and "1"
        assertThat(type("{\"name\":\"acme/n\",\"script\":[5,true]}").scriptHandles())
                .containsExactly("5", "1");
    }

    @Test
    void d2ListAndObjectItemsAreSkippedWhereWordPressFailsToRegister() {
        // WordPress stops with a TypeError while registering these types
        assertThat(type("{\"name\":\"acme/a\",\"style\":[\"a\",[\"k\"],\"file:./x.css\"]}")
                        .styleHandles())
                .containsExactly("a", "acme-a-style-3");
        assertThat(type("{\"name\":\"acme/o\",\"editorScript\":[{\"k\":\"v\"},\"e\"]}")
                        .editorScriptHandles())
                .containsExactly("e");
    }

    @Test
    void d3PathsAreNamedWithoutReadingTheFiles() {
        // WordPress registers no script handle when the script's .asset.php is missing, and none for a stylesheet path
        // in a core type's file (core block files name no paths); no file is read here
        assertThat(type("{\"name\":\"acme/s\",\"editorScript\":\"file:./missing.js\"}")
                        .editorScriptHandles())
                .containsExactly("acme-s-editor-script");
        BlockType core = type("{\"name\":\"core/xh\",\"style\":[\"file:./style.css\",\"file:./s.css\",\"k\"],"
                + "\"viewStyle\":[\"vs\",\"file:./s.css\"]}");
        assertThat(core.styleHandles()).containsExactly("wp-block-xh", "wp-block-xh-2", "k");
        assertThat(core.viewStyleHandles()).containsExactly("wp-block-xh-view", "wp-block-xh-view-2");
    }

    @Test
    void theBuilderSetsNoHandles() {
        BlockType type = BlockType.builder("core/xbuilt").build();
        assertThat(type.styleHandles()).isEmpty();
        assertThat(type.editorStyleHandles()).isEmpty();
    }
}
