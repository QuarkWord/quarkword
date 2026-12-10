package org.quarkword.coreblocks.runtime.blocks;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.GlobalSettings;

/**
 * Which images get the lightbox, as WordPress 7.1.3 decides it: whether it queues the image view module for an image
 * with the saved {@code lightbox} and {@code linkDestination} below, rendered with {@code do_blocks} in a fresh process
 * on three themes. The settings are the parts of those themes' global settings the decision reads: core's block-level
 * default alone (a classic theme), the block-level setting turned on, and a top-level setting turned on beside core's
 * block-level default.
 */
class ImageLightboxDecisionTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static final GlobalSettings CLASSIC =
            settings("{\"blocks\":{\"core/image\":{\"lightbox\":{\"allowEditing\":true}}}}");

    private static final GlobalSettings BLOCK_LEVEL =
            settings("{\"blocks\":{\"core/image\":{\"lightbox\":{\"allowEditing\":true,\"enabled\":true}}}}");

    private static final GlobalSettings TOP_LEVEL = settings("{\"lightbox\":{\"enabled\":true},"
            + "\"blocks\":{\"core/image\":{\"lightbox\":{\"allowEditing\":true}}}}");

    private static GlobalSettings settings(String tree) {
        JsonNode settings = json(tree);
        return new GlobalSettings() {
            @Override
            public JsonNode settings() {
                return settings.deepCopy();
            }

            @Override
            public JsonNode styles() {
                return JSON.createObjectNode();
            }

            @Override
            public boolean themeHasThemeJson() {
                return true;
            }
        };
    }

    private static JsonNode json(String text) {
        try {
            return JSON.readTree(text);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException(text, e);
        }
    }

    private static boolean on(String lightbox, JsonNode linkDestination, GlobalSettings settings) {
        return ImageRenderer.lightboxOn(lightbox == null ? null : json(lightbox), linkDestination, settings);
    }

    @Test
    void theBlockLevelSettingTurnsItOnForImagesWithoutALink() {
        assertThat(on(null, null, BLOCK_LEVEL)).isTrue();
        assertThat(on(null, TextNode.valueOf("none"), BLOCK_LEVEL)).isTrue();
        // a saved null lightbox counts as none saved
        assertThat(on("null", null, BLOCK_LEVEL)).isTrue();
        assertThat(on(null, TextNode.valueOf("media"), BLOCK_LEVEL)).isFalse();
        assertThat(on(null, TextNode.valueOf("NONE"), BLOCK_LEVEL)).isFalse();
        assertThat(on(null, null, CLASSIC)).isFalse();
        // core's block-level default hides a top-level setting
        assertThat(on(null, null, TOP_LEVEL)).isFalse();
    }

    @Test
    void aNullLightboxKeyInTheAnswerIsNotSet() {
        // php: a theme setting {"enabled":true,"lightbox":null} at core/image's block level turns the lightbox on
        assertThat(on(
                        null,
                        null,
                        settings("{\"lightbox\":{\"enabled\":false},\"blocks\":{\"core/image\":"
                                + "{\"lightbox\":{\"enabled\":true,\"lightbox\":null}}}}")))
                .isTrue();
    }

    @Test
    void aSavedLightboxWinsWhateverItHolds() {
        for (GlobalSettings theme : List.of(CLASSIC, BLOCK_LEVEL, TOP_LEVEL)) {
            assertThat(on("{\"enabled\":true}", null, theme)).isTrue();
            assertThat(on("{\"enabled\":true}", TextNode.valueOf("media"), theme))
                    .isFalse();
            for (String off : List.of(
                    "{}",
                    "{\"enabled\":false}",
                    "{\"enabled\":1}",
                    "{\"enabled\":\"true\"}",
                    "true",
                    "\"x\"",
                    "0",
                    "[]",
                    "[true]")) {
                assertThat(on(off, null, theme)).as(off).isFalse();
            }
        }
    }
}
