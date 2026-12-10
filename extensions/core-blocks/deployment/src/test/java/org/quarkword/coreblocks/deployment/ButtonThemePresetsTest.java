package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.blocksrender.runtime.ClassicGlobalSettings;

/**
 * The button's width presets when the theme gives the button presets of its own, next to WordPress's defaults: the
 * settings are the classic theme's plus the button's {@code theme} origin that WordPress 7.1.3 reports for the
 * comparison's {@code lbtop} theme ({@code 50} = {@code 12rem}, {@code semi} = {@code 40%}, {@code bad} =
 * {@code 1px;color:red}). The values are WordPress's on that theme.
 */
class ButtonThemePresetsTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            ButtonThemePresetsTest.class, ThemePresetSettings.class, ButtonTest.class, CoreRenders.class);

    @Inject
    BlockRendering rendering;

    private String html(String widthJson) {
        return CoreRenders.doBlocks(
                        rendering, ButtonTest.button(ButtonTest.width(widthJson), "<a>Go</a>", ""), Optional.empty())
                .html();
    }

    @Test
    void theThemeOriginComesBeforeTheDefaultOne() {
        // the theme's 50 is found first; its size is not a percentage, so the preset's variable is written
        assertThat(html("\"var:preset|dimension|50\""))
                .isEqualTo("<div style=\"width: var(--wp--preset--dimension--50);\" class=\"wp-block-button"
                        + " has-custom-width\"><a>Go</a></div>");
        // a percentage size takes the percentage path, without a sized class
        assertThat(html("\"var:preset|dimension|semi\""))
                .isEqualTo("<div style=\"--wp--block-button--width: 40;\" class=\"wp-block-button has-custom-width"
                        + " wp-block-button__width\"><a>Go</a></div>");
        // a size that is not a percentage is never written: the variable stands for it
        assertThat(html("\"var:preset|dimension|bad\""))
                .isEqualTo("<div style=\"width: var(--wp--preset--dimension--bad);\" class=\"wp-block-button"
                        + " has-custom-width\"><a>Go</a></div>");
        // the default origin still answers for a slug the theme does not have
        assertThat(html("\"var:preset|dimension|25\""))
                .isEqualTo("<div style=\"--wp--block-button--width: 25;\" class=\"wp-block-button has-custom-width"
                        + " wp-block-button__width wp-block-button__width-25\"><a>Go</a></div>");
        // slugs are compared exactly
        assertThat(html("\"var:preset|dimension|Semi\""))
                .isEqualTo("<div style=\"width: var(--wp--preset--dimension--semi);\" class=\"wp-block-button"
                        + " has-custom-width\"><a>Go</a></div>");
    }

    /**
     * The first preset with the slug answers, whatever its size: a size that is not text never lets a later preset of
     * a lower origin answer instead. A number, a missing, a null and a boolean size do not end in {@code %}, so the
     * variable is written; a list size is a fatal error in WordPress (its {@code str_ends_with} needs a string), and
     * the button renders as if no width were saved. Values from WordPress with the same presets given to its theme
     * origin.
     */
    @Test
    void theFirstPresetWithTheSlugAnswers() {
        for (String slug : new String[] {"75", "100", "nul", "yes"}) {
            assertThat(html("\"var:preset|dimension|" + slug + "\""))
                    .as(slug)
                    .isEqualTo("<div style=\"width: var(--wp--preset--dimension--" + slug
                            + ");\" class=\"wp-block-button" + " has-custom-width\"><a>Go</a></div>");
        }
        assertThat(html("\"var:preset|dimension|list\"")).isEqualTo("<div class=\"wp-block-button\"><a>Go</a></div>");
        assertThat(html("\"var:preset|dimension|semi\"")).contains("--wp--block-button--width: 40;");
    }

    /** The classic theme's settings with the button presets of the comparison's {@code lbtop} theme. */
    @ApplicationScoped
    public static class ThemePresetSettings implements GlobalSettings {

        private final ClassicGlobalSettings classic = new ClassicGlobalSettings();

        private final JsonNode settings;

        public ThemePresetSettings() {
            ObjectNode tree = (ObjectNode) classic.settings();
            ObjectNode sizes = (ObjectNode)
                    tree.get("blocks").get("core/button").get("dimensions").get("dimensionSizes");
            ArrayNode theme = sizes.putArray("theme");
            theme.addObject().put("slug", "50").put("size", "12rem").put("name", "Fifty");
            theme.addObject().put("slug", "semi").put("size", "40%").put("name", "Semi");
            theme.addObject().put("slug", "bad").put("size", "1px;color:red").put("name", "Bad");
            // sizes that are not text, each on a slug the default origin also has (or a slug of its own), and a
            // second preset with a slug already given
            theme.addObject().put("slug", "75").put("size", 75).put("name", "Number");
            theme.addObject().put("slug", "100").put("name", "No size");
            theme.addObject().put("slug", "nul").putNull("size").put("name", "Null");
            theme.addObject().put("slug", "yes").put("size", true).put("name", "True");
            ObjectNode list = theme.addObject().put("slug", "list").put("name", "List");
            list.putArray("size").add("x");
            theme.addObject().put("slug", "semi").put("size", "30%").put("name", "Semi again");
            this.settings = tree;
        }

        @Override
        public JsonNode settings() {
            return settings.deepCopy();
        }

        @Override
        public JsonNode styles() {
            return classic.styles();
        }

        @Override
        public boolean themeHasThemeJson() {
            return true;
        }
    }
}
