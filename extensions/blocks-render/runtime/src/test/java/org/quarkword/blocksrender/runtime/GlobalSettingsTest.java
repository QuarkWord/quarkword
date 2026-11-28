package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.GlobalSettings;

/**
 * WordPress 7.1.3's merged settings for a classic theme without theme.json (the BS "Theme.json settings dependence"
 * table and the dump of the harness theme qwclassic).
 */
class GlobalSettingsTest {

    static final List<String> PALETTE = List.of(
            "black",
            "cyan-bluish-gray",
            "white",
            "pale-pink",
            "vivid-red",
            "luminous-vivid-orange",
            "luminous-vivid-amber",
            "light-green-cyan",
            "vivid-green-cyan",
            "pale-cyan-blue",
            "vivid-cyan-blue",
            "vivid-purple");

    final GlobalSettings settings = new ClassicGlobalSettings();

    @Test
    void classicDefaults() {
        assertThat(settings.style("spacing", "blockGap")).map(JsonNode::asText).contains("24px");
        assertThat(settings.setting("spacing", "blockGap"))
                .hasValueSatisfying(node -> assertThat(node.isNull()).isTrue());
        assertThat(settings.setting("position", "sticky")).isEmpty();
        assertThat(settings.setting("position")).isEmpty();
        assertThat(settings.setting("useRootPaddingAwareAlignments"))
                .map(JsonNode::asBoolean)
                .contains(false);
        assertThat(settings.setting("appearanceTools")).map(JsonNode::asBoolean).contains(false);
        assertThat(settings.setting("viewport")).isEmpty();
        assertThat(settings.setting("layout")).isEmpty();
        assertThat(settings.setting("typography", "fluid")).isEmpty();
        assertThat(settings.themeHasThemeJson()).isFalse();
        List<String> slugs = new ArrayList<>();
        settings.settings()
                .get("color")
                .get("palette")
                .get("default")
                .forEach(c -> slugs.add(c.get("slug").asText()));
        assertThat(slugs).isEqualTo(PALETTE);
    }

    @Test
    void copiesAreIndependent() {
        ObjectNode copy = (ObjectNode) settings.settings();
        copy.put("appearanceTools", true);
        copy.remove("color");
        assertThat(settings.setting("appearanceTools")).map(JsonNode::asBoolean).contains(false);
        assertThat(settings.settings().get("color")).isNotNull();
        settings.style("spacing").ifPresent(node -> ((ObjectNode) node).put("blockGap", "0"));
        assertThat(settings.style("spacing", "blockGap")).map(JsonNode::asText).contains("24px");
        // a path through a non-object is missing, not an error
        assertThat(settings.style("spacing", "blockGap", "deeper")).isEmpty();
        assertThat(settings.setting()).isPresent();
    }
}
