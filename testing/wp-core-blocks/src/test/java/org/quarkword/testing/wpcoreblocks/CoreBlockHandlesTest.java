package org.quarkword.testing.wpcoreblocks;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.quarkword.blocks.BlockType;

/**
 * The core block types read from the release's {@code block.json} files carry the handles WordPress 7.1.3 registers
 * for them: the ones the file names, and the block's own style and editor style handles when the file names none.
 * Expected values were recorded from {@code WP_Block_Type_Registry} in php 8.4 on the twentytwentyfive and a classic
 * theme, which answer alike (neither declares the block styles support, so no type gets a {@code -theme} handle); the
 * whole table is {@code core-block-handles.json} beside this class.
 */
class CoreBlockHandlesTest {

    private static BlockType type(String name) {
        return BlockType.fromBlockJson(CoreAssets.blockJson(name));
    }

    @Test
    void paragraph() {
        BlockType type = type("core/paragraph");
        assertThat(type.styleHandles()).containsExactly("wp-block-paragraph");
        assertThat(type.editorStyleHandles()).containsExactly("wp-block-paragraph-editor");
        assertNoScripts(type);
    }

    @Test
    void accordionGetsItsBlockHandlesAndItsViewModule() {
        BlockType type = type("core/accordion");
        assertThat(type.styleHandles()).containsExactly("wp-block-accordion");
        assertThat(type.editorStyleHandles()).containsExactly("wp-block-accordion-editor");
        assertThat(type.viewScriptModuleIds()).containsExactly("@wordpress/block-library/accordion/view");
        assertThat(type.viewStyleHandles()).isEmpty();
        assertThat(type.scriptHandles()).isEmpty();
        assertThat(type.editorScriptHandles()).isEmpty();
        assertThat(type.viewScriptHandles()).isEmpty();
    }

    @Test
    void pageList() {
        BlockType type = type("core/page-list");
        assertThat(type.styleHandles()).containsExactly("wp-block-page-list");
        assertThat(type.editorStyleHandles()).containsExactly("wp-block-page-list-editor");
        assertNoScripts(type);
    }

    @Test
    void queryGetsItsBlockHandles() {
        BlockType type = type("core/query");
        assertThat(type.styleHandles()).containsExactly("wp-block-query");
        assertThat(type.editorStyleHandles()).containsExactly("wp-block-query-editor");
        assertNoScripts(type);
    }

    @Test
    void pageListItemGetsItsOwnHandlesWhereItsFileNamesThePageLists() {
        BlockType type = type("core/page-list-item");
        assertThat(type.styleHandles()).containsExactly("wp-block-page-list-item");
        assertThat(type.editorStyleHandles()).containsExactly("wp-block-page-list-item-editor");
        assertNoScripts(type);
    }

    @Test
    void everyCoreTypeHasWordPresssHandles() throws IOException {
        JsonNode table;
        try (InputStream in = CoreBlockHandlesTest.class.getResourceAsStream("core-block-handles.json")) {
            assertThat(in).as("core-block-handles.json").isNotNull();
            table = new ObjectMapper().readTree(in).get("types");
        }
        List<String> recorded = new ArrayList<>();
        table.fieldNames().forEachRemaining(recorded::add);
        assertThat(recorded).containsExactlyInAnyOrderElementsOf(CoreAssets.blockNames());
        List<String> differences = new ArrayList<>();
        for (String name : CoreAssets.blockNames()) {
            BlockType type = type(name);
            Map<String, List<String>> actual = new LinkedHashMap<>();
            actual.put("editorScript", type.editorScriptHandles());
            actual.put("script", type.scriptHandles());
            actual.put("viewScript", type.viewScriptHandles());
            actual.put("viewScriptModule", type.viewScriptModuleIds());
            actual.put("editorStyle", type.editorStyleHandles());
            actual.put("style", type.styleHandles());
            actual.put("viewStyle", type.viewStyleHandles());
            for (Map.Entry<String, List<String>> key : actual.entrySet()) {
                List<String> expected = new ArrayList<>();
                table.get(name).get(key.getKey()).forEach(handle -> expected.add(handle.textValue()));
                if (!expected.equals(key.getValue())) {
                    differences.add(
                            name + " " + key.getKey() + ": WordPress " + expected + ", QuarkWord " + key.getValue());
                }
            }
        }
        assertThat(differences).as("handles that differ").isEmpty();
    }

    private static void assertNoScripts(BlockType type) {
        assertThat(List.of(
                        type.viewStyleHandles(),
                        type.scriptHandles(),
                        type.editorScriptHandles(),
                        type.viewScriptHandles(),
                        type.viewScriptModuleIds()))
                .allSatisfy(list -> assertThat(list).isEmpty());
    }
}
