package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.coreblocks.CoreAssetData;
import org.quarkword.coreblocks.CoreIcons;
import org.quarkword.coreblocks.PlaylistTemplates;
import org.quarkword.coreblocks.SocialServices;
import org.quarkword.testing.wpcoreblocks.CoreAssets;

/**
 * The data beans give the WordPress core data as WordPress holds it: each icon as its icon registry keeps it (the
 * SHA-256 of the registry's content, recorded with php), the social services and the playlist templates with the
 * pinned SHA-256 sums of the extracted files, and the names and values WordPress gives. Hashes stand in for the
 * WordPress content itself.
 */
class CoreAssetDataTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with();

    @Inject
    CoreAssetData data;

    @Inject
    CoreIcons icons;

    @Inject
    SocialServices social;

    @Inject
    PlaylistTemplates playlist;

    @Test
    void everyIconIsWhatWordPresssRegistryHolds() throws IOException {
        Map<String, String> registry = registrySums();
        JsonNode manifest = CoreAssets.json("data/icons.json");
        List<String> names = new ArrayList<>();
        for (Map.Entry<String, JsonNode> entry : manifest.properties()) {
            String name = "core/" + entry.getKey();
            names.add(name);
            assertThat(sha256(icons.svg(name).orElseThrow())).as(name).isEqualTo(registry.get(name));
            assertThat(icons.label(name))
                    .as(name)
                    .contains(entry.getValue().path("label").asText());
        }
        // php: WP_Icons_Registry holds 88 icons, core/arrow-down-left first and core/verse last
        assertThat(icons.names()).hasSize(88).containsExactlyElementsOf(names);
        assertThat(icons.names().get(0)).isEqualTo("core/arrow-down-left");
        assertThat(icons.names().get(87)).isEqualTo("core/verse");
        assertThat(icons.names()).containsExactlyElementsOf(registry.keySet());
    }

    /** The SHA-256 of each icon's content in WordPress's icon registry (php), by name, in registry order. */
    private Map<String, String> registrySums() throws IOException {
        Map<String, String> sums = new LinkedHashMap<>();
        try (InputStream in = getClass().getResourceAsStream("icon-registry-7.1.3.sha256")) {
            assertThat(in).isNotNull();
            new String(in.readAllBytes(), StandardCharsets.UTF_8)
                    .lines()
                    .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                    .forEach(line -> sums.put(line.substring(66), line.substring(0, 64)));
        }
        assertThat(sums).hasSize(88);
        return sums;
    }

    @Test
    void anIconIsNamedWithTheCorePrefix() {
        // php: the registered icon's label, and its content (wp_kses of the file, whose sum differs)
        assertThat(icons.label("core/arrow-left")).contains("Arrow Left");
        String svg = icons.svg("core/arrow-left").orElseThrow();
        assertThat(sha256(svg)).isEqualTo("c269b6ba11d454c161dfa3bb56e66ba02a8a43257071a817831e22148e1e584f");
        assertThat(svg).startsWith("<svg xmlns=\"http://www.w3.org/2000/svg\" viewbox=\"0 0 24 24\">\n\t<path d=\"");
        assertThat(sha256(CoreAssets.read("wp-includes/images/icon-library/arrow-left.svg")))
                .isEqualTo("36acb66f643526cad62af4aee82a98b55f43acaf02d8ee2280a8d517b3cb5d07");
        // php: wp_get_icon('arrow-left') is '' and the registry does not know the unprefixed name
        assertThat(icons.svg("arrow-left")).isEmpty();
        assertThat(icons.label("arrow-left")).isEmpty();
        assertThat(icons.svg("core/no-such-icon")).isEmpty();
        assertThat(icons.svg("core/../data/icons")).isEmpty();
    }

    @Test
    void theSocialServicesAreTheDataFile() {
        assertThat(sha256(CoreAssets.read("data/social-services.json")))
                .isEqualTo(CoreAssets.expectedSums().get("data/social-services.json"));
        JsonNode table = CoreAssets.json("data/social-services.json");
        List<String> keys = new ArrayList<>();
        for (Map.Entry<String, JsonNode> entry : table.properties()) {
            keys.add(entry.getKey());
            assertThat(social.name(entry.getKey()))
                    .contains(entry.getValue().path("name").asText());
            assertThat(social.icon(entry.getKey()))
                    .contains(entry.getValue().path("icon").asText());
        }
        assertThat(social.services()).containsExactlyElementsOf(keys);
        // php: block_core_social_link_services() lists 49 services, fivehundredpx first; mail's name and icon
        assertThat(social.services()).hasSize(49).first().isEqualTo("fivehundredpx");
        assertThat(social.name("mail")).contains("Mail");
        assertThat(sha256(social.icon("mail").orElseThrow()))
                .isEqualTo("06edf9dbbdbd13b41e44ee7284de4ea64eb6bdf2c4c3e147760486fb9bf17b51");
        assertThat(social.name("no-such-service")).isEmpty();
        assertThat(social.icon("no-such-service")).isEmpty();
    }

    @Test
    void thePlaylistTemplatesAreTheDataFile() {
        String html = playlist.html().orElseThrow();
        assertThat(sha256(html)).isEqualTo(CoreAssets.expectedSums().get("data/playlist-templates.html"));
        // php: the SHA-256 of what wp_underscore_playlist_templates() prints
        assertThat(sha256(html)).isEqualTo("01f527686c9df6a8ceca215f79a81a8ac973279b0897510036d2ad99767003e6");
    }

    @Test
    void everyBlockJsonIsTheShippedFile() {
        Map<String, String> sums = CoreAssets.expectedSums();
        for (String name : CoreAssets.blockNames()) {
            String file = "wp-includes/blocks/" + name.substring("core/".length()) + "/block.json";
            assertThat(sha256(CoreAssets.read(file))).as(name).isEqualTo(sums.get(file));
            assertThat(data.blockJson(name)).as(name).contains(CoreAssets.blockJson(name));
        }
        assertThat(data.blockJson("paragraph")).isEmpty();
        assertThat(data.blockJson("core/no-such-block")).isEmpty();
    }

    private static String sha256(String text) {
        return sha256(text.getBytes(StandardCharsets.UTF_8));
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
