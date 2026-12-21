package org.quarkword.restwp.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.test.QuarkusExtensionTest;
import io.restassured.response.Response;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.restwp.runtime.RestJson;

/**
 * The block editor's settings follow the site's active theme: the wide alignment (the stored support itself), the four
 * disable flags, the post formats flag, the layout support, the template mode and the block theme flag are each what
 * WordPress's edit screen gives for a post with the same theme active. The themes are {@link FixedThemes}; each theme
 * is active on a site of
 * its own, so the answers also show that every site reads its own theme. The administrator alice edits a draft.
 */
class EditorSettingsThemeDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = RestApp.network(
            EditorSettingsThemeDbTest.class, FixedThemes.class, PostFixtures.class, PostFixtures.Builder.class);

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** The nine keys, in the order the settings print them. */
    private static final List<String> KEYS = List.of(
            "alignWide",
            "disableCustomColors",
            "disableCustomFontSizes",
            "disableCustomGradients",
            "disableLayoutStyles",
            "disablePostFormats",
            "supportsLayout",
            "supportsTemplateMode",
            "__unstableIsBlockBasedTheme");

    static AgroalDataSource data;
    static long alice;

    @BeforeAll
    static void users() {
        data = Jdbc.dataSource();
        alice = TestData.profile(data, "administrator").value();
    }

    @Test
    void followsTheActiveTheme() {
        Map<String, String> expected = new LinkedHashMap<>();
        // a classic theme declaring nothing
        expected.put(
                "qwa-classic",
                "{\"alignWide\":false,\"disableCustomColors\":false,\"disableCustomFontSizes\":false,"
                        + "\"disableCustomGradients\":false,\"disableLayoutStyles\":false,\"disablePostFormats\":true,"
                        + "\"supportsLayout\":false,\"supportsTemplateMode\":false,"
                        + "\"__unstableIsBlockBasedTheme\":false}");
        // a classic theme declaring align-wide, post formats and disable-custom-colors
        expected.put(
                "qwa-sup",
                "{\"alignWide\":true,\"disableCustomColors\":true,\"disableCustomFontSizes\":false,"
                        + "\"disableCustomGradients\":false,\"disableLayoutStyles\":false,\"disablePostFormats\":false,"
                        + "\"supportsLayout\":false,\"supportsTemplateMode\":false,"
                        + "\"__unstableIsBlockBasedTheme\":false}");
        // a block theme with a theme.json
        expected.put(
                "qwa-block",
                "{\"alignWide\":false,\"disableCustomColors\":false,\"disableCustomFontSizes\":false,"
                        + "\"disableCustomGradients\":false,\"disableLayoutStyles\":false,\"disablePostFormats\":true,"
                        + "\"supportsLayout\":true,\"supportsTemplateMode\":true,"
                        + "\"__unstableIsBlockBasedTheme\":true}");
        // a child of that block theme, a block theme by its parent
        expected.put(
                "qwa-child2",
                "{\"alignWide\":false,\"disableCustomColors\":false,\"disableCustomFontSizes\":false,"
                        + "\"disableCustomGradients\":false,\"disableLayoutStyles\":false,\"disablePostFormats\":true,"
                        + "\"supportsLayout\":true,\"supportsTemplateMode\":true,"
                        + "\"__unstableIsBlockBasedTheme\":true}");
        // a block theme without a theme.json: template mode, but no layout support
        expected.put(
                "qwa-hybrid",
                "{\"alignWide\":false,\"disableCustomColors\":false,\"disableCustomFontSizes\":false,"
                        + "\"disableCustomGradients\":false,\"disableLayoutStyles\":false,\"disablePostFormats\":true,"
                        + "\"supportsLayout\":false,\"supportsTemplateMode\":true,"
                        + "\"__unstableIsBlockBasedTheme\":true}");
        // a classic theme passing arguments to align-wide: the stored arguments, not true
        expected.put(
                "qwa-wide",
                "{\"alignWide\":[1,2],\"disableCustomColors\":false,\"disableCustomFontSizes\":false,"
                        + "\"disableCustomGradients\":false,\"disableLayoutStyles\":false,\"disablePostFormats\":true,"
                        + "\"supportsLayout\":false,\"supportsTemplateMode\":false,"
                        + "\"__unstableIsBlockBasedTheme\":false}");
        Map<String, String> answered = new LinkedHashMap<>();
        expected.keySet().forEach(stylesheet -> answered.put(stylesheet, nineKeys(stylesheet)));
        assertThat(answered).containsExactlyEntriesOf(expected);
    }

    /** The nine keys of the settings for a new draft on a new site whose active theme is {@code stylesheet}. */
    private static String nineKeys(String stylesheet) {
        SiteId site = TestData.siteIn(data, "UTC");
        TestData.siteOption(
                data, site, "stylesheet", RestJson.NODES.textNode(stylesheet).toString());
        TestData.member(data, site, UserId.of(alice), "[\"administrator\"]");
        String host = Jdbc.strings(data, "select domain from qw_site where id = ?", site.value())
                .get(0);
        PostId draft = PostFixtures.builder(site)
                .status("draft")
                .author(alice)
                .title("Drafted " + UUID.randomUUID())
                .publishedAt(null)
                .insert(data);
        Response answer = Http.at(host, "test-" + alice).get("/wp-json/quarkword/v1/editor/post/" + draft.value());
        answer.then().statusCode(200);
        JsonNode settings = json(answer.asString()).get("settings");
        ObjectNode picked = MAPPER.createObjectNode();
        KEYS.forEach(key -> picked.set(key, settings.get(key)));
        return picked.toString();
    }

    private static JsonNode json(String text) {
        try {
            return MAPPER.readTree(text);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
