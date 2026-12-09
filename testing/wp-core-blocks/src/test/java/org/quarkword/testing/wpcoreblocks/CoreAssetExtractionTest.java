package org.quarkword.testing.wpcoreblocks;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.quarkword.testing.wpcoreblocks.build.CoreAssetExtraction;

class CoreAssetExtractionTest {

    private static final String SOCIAL = "wordpress/wp-includes/blocks/social-link.php";

    @TempDir
    Path dir;

    // ---- the data this module's build extracted from the pinned release ----

    @Test
    void indexListsEveryBlockJson() {
        List<String> index = CoreAssets.index();
        assertThat(index.stream().filter(path -> path.endsWith("/block.json")))
                .hasSize(115)
                .allMatch(path -> path.startsWith("wp-includes/blocks/"));
        assertThat(index.stream().filter(path -> path.startsWith("wp-includes/images/icon-library/")))
                .hasSize(88)
                .allMatch(path -> path.endsWith(".svg"));
        assertThat(index)
                .contains(
                        "data/icons.json",
                        "data/social-services.json",
                        "data/playlist-templates.html",
                        "data/style-handles.json",
                        "data/block-order.json")
                .isSorted()
                .doesNotContain(CoreAssetExtraction.INDEX)
                .hasSize(115 + 88 + 5);
        assertThat(CoreAssets.blockNames()).hasSize(115).contains("core/paragraph", "core/social-link");
    }

    @Test
    void everyExtractedFileHasItsExpectedSum() throws Exception {
        Map<String, String> expected = CoreAssets.expectedSums();
        assertThat(expected.keySet()).containsExactlyElementsOf(CoreAssets.index());
        for (Map.Entry<String, String> sum : expected.entrySet()) {
            assertThat(sha256(CoreAssets.read(sum.getKey()))).as(sum.getKey()).isEqualTo(sum.getValue());
        }
        assertThat(CoreAssets.root().resolve("data/icons.json")).exists();
    }

    @Test
    void styleHandlesCoverEveryBlockInThreeKindsAndTheSixSharedHandles() {
        JsonNode handles = CoreAssets.json("data/style-handles.json");
        assertThat(handles.path("blocks")).hasSize(115 * 3);
        assertThat(handles.path("shared"))
                .extracting(handle -> handle.path("handle").asText())
                .containsExactly(
                        "wp-block-library",
                        "wp-block-library-theme",
                        "wp-block-editor",
                        "wp-block-editor-content",
                        "wp-block-directory",
                        "wp-block-template-skip-link");
        assertThat(handles.path("blocks"))
                .filteredOn(handle -> handle.path("handle").asText().equals("wp-block-query"))
                .singleElement()
                .satisfies(query -> {
                    assertThat(query.path("block").asText()).isEqualTo("core/query");
                    assertThat(query.path("kind").asText()).isEqualTo("style");
                    assertThat(query.path("path").isNull()).isTrue();
                });
        assertThat(handles.path("blocks"))
                .filteredOn(handle -> handle.path("handle").asText().equals("wp-block-paragraph"))
                .singleElement()
                .satisfies(paragraph -> assertThat(paragraph.path("path").asText())
                        .isEqualTo("wp-includes/blocks/paragraph/style.min.css"));
    }

    // ---- the extractor on crafted archives ----

    @Test
    void craftedArchiveRoundTrips() throws Exception {
        Path zip = CraftedArchive.write(dir.resolve("a.zip"), CraftedArchive.entries());
        Path sums = dir.resolve("sums");
        CoreAssetExtraction.writeSums(zip, sha256(Files.readAllBytes(zip)), sums, dir.resolve("first"));
        Path out = dir.resolve("out");
        CoreAssetExtraction.extract(zip, sha256(Files.readAllBytes(zip)), sums, out);
        Path root = out.resolve(CoreAssetExtraction.ROOT);
        ObjectMapper json = new ObjectMapper();
        assertThat(Files.readAllLines(root.resolve("index.txt")))
                .containsExactly(
                        "data/block-order.json",
                        "data/icons.json",
                        "data/playlist-templates.html",
                        "data/social-services.json",
                        "data/style-handles.json",
                        "wp-includes/blocks/alpha/block.json",
                        "wp-includes/blocks/legacy-widget/block.json",
                        "wp-includes/blocks/omega/block.json",
                        "wp-includes/blocks/widget-group/block.json",
                        "wp-includes/images/icon-library/alpha.svg");
        assertThat(json.readTree(root.resolve("data/block-order.json").toFile()).toString())
                .isEqualTo("[\"core/legacy-widget\",\"core/widget-group\",\"core/omega\",\"core/alpha\"]");
        assertThat(json.readTree(root.resolve("data/icons.json").toFile()))
                .isEqualTo(json.readTree("{\"alpha\":{\"label\":\"Alpha\",\"filePath\":\"alpha.svg\"}}"));
        assertThat(json.readTree(root.resolve("data/social-services.json").toFile())
                        .path("one")
                        .path("icon")
                        .asText())
                .isEqualTo("<svg>it's a \\ path</svg>");
        assertThat(Files.readString(root.resolve("data/playlist-templates.html")))
                .isEqualTo(CraftedArchive.PLAYLIST);
        JsonNode handles = json.readTree(root.resolve("data/style-handles.json").toFile());
        List<JsonNode> alpha = new ArrayList<>();
        handles.path("blocks").forEach(handle -> {
            if (handle.path("block").asText().equals("core/alpha")) {
                alpha.add(handle);
            }
        });
        assertThat(json.createArrayNode().addAll(alpha).toString())
                .isEqualTo(
                        "[{\"handle\":\"wp-block-alpha\",\"block\":\"core/alpha\",\"kind\":\"style\","
                                + "\"path\":\"wp-includes/blocks/alpha/style.min.css\"},"
                                + "{\"handle\":\"wp-block-alpha-editor\",\"block\":\"core/alpha\",\"kind\":\"editor\",\"path\":null},"
                                + "{\"handle\":\"wp-block-alpha-theme\",\"block\":\"core/alpha\",\"kind\":\"theme\",\"path\":null}]");
        assertThat(Files.readAllLines(sums)).noneMatch(line -> line.endsWith("  " + CoreAssetExtraction.INDEX));
        assertThat(files(dir.resolve("first"))).isEqualTo(files(out));
    }

    @Test
    void refusesAWrongDigest() throws Exception {
        Path zip = CraftedArchive.write(dir.resolve("a.zip"), CraftedArchive.entries());
        Path sums = sumsOf(zip);
        Path out = dir.resolve("out");
        String other = "0".repeat(64);
        assertThatThrownBy(() -> CoreAssetExtraction.extract(zip, other, sums, out))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("SHA-256 mismatch");
        assertThat(out).doesNotExist();
    }

    @Test
    void refusesUnknownPhp() throws Exception {
        String sprintf = CraftedArchive.SOCIAL.replace(
                "'icon' => '<svg>", "'icon' => sprintf( '%s', 'x' ),\n\t\t\t'more' => '<svg>");
        assertThatThrownBy(() -> extractWithSocial(sprintf))
                .isInstanceOf(IOException.class)
                .hasMessageContaining(SOCIAL)
                .hasMessageContaining("offset");
        String concatenation = CraftedArchive.SOCIAL.replace("'<svg>it", "'<svg>' . 'it");
        assertThatThrownBy(() -> extractWithSocial(concatenation))
                .isInstanceOf(IOException.class)
                .hasMessageContaining(SOCIAL);
        String changedAfter = CraftedArchive.SOCIAL.replace(
                "\t/** A filter. */", "\t$services_data['one']['name'] = 'Changed';\n\t/** A filter. */");
        assertThatThrownBy(() -> extractWithSocial(changedAfter))
                .isInstanceOf(IOException.class)
                .hasMessageContaining(SOCIAL)
                .hasMessageContaining("expected =");
        String otherFilter = CraftedArchive.SOCIAL.replace("block_core_social_link_get_services", "other_filter");
        assertThatThrownBy(() -> extractWithSocial(otherFilter))
                .isInstanceOf(IOException.class)
                .hasMessageContaining(SOCIAL);
        String comment = CraftedArchive.SOCIAL.replace(
                "\t\t'one' => array(", "\t\t// a comment\n\t\t'one' /* and another */ => array(");
        assertThat(extractWithSocial(comment).path("one").path("name").asText()).isEqualTo("One");
    }

    @Test
    void refusesTraversal() throws Exception {
        Map<String, String> entries = CraftedArchive.entries();
        entries.put("wordpress/wp-includes/../../x", "x");
        Path zip = CraftedArchive.write(dir.resolve("a.zip"), entries);
        Path out = dir.resolve("out");
        assertThatThrownBy(() -> CoreAssetExtraction.extract(zip, sha256(Files.readAllBytes(zip)), sumsOf(zip), out))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("unsafe entry name");
        assertThat(out).doesNotExist();
        Map<String, String> absolute = CraftedArchive.entries();
        absolute.put("/etc/x", "x");
        Path second = CraftedArchive.write(dir.resolve("b.zip"), absolute);
        assertThatThrownBy(() -> CoreAssetExtraction.writeSums(
                        second, sha256(Files.readAllBytes(second)), dir.resolve("s"), out))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("unsafe entry name");
    }

    @Test
    void writesNothingWhenASumDiffers() throws Exception {
        Path zip = CraftedArchive.write(dir.resolve("a.zip"), CraftedArchive.entries());
        Path sums = sumsOf(zip);
        Map<String, String> changed = CraftedArchive.entries();
        changed.put("wordpress/wp-includes/images/icon-library/alpha.svg", "<svg></svg>");
        Path other = CraftedArchive.write(dir.resolve("b.zip"), changed);
        Path out = dir.resolve("out");
        assertThatThrownBy(() -> CoreAssetExtraction.extract(other, sha256(Files.readAllBytes(other)), sums, out))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("changed wp-includes/images/icon-library/alpha.svg");
        assertThat(out).doesNotExist();
    }

    @Test
    void refusesAMissingSourceOrSharedStylesheet() throws Exception {
        Map<String, String> noMedia = CraftedArchive.entries();
        noMedia.remove("wordpress/wp-includes/media.php");
        Path zip = CraftedArchive.write(dir.resolve("a.zip"), noMedia);
        assertThatThrownBy(() -> CoreAssetExtraction.writeSums(
                        zip, sha256(Files.readAllBytes(zip)), dir.resolve("s"), dir.resolve("out")))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("wordpress/wp-includes/media.php");
        Map<String, String> noLibrary = CraftedArchive.entries();
        noLibrary.remove("wordpress/wp-includes/css/dist/block-library/common.min.css");
        Path second = CraftedArchive.write(dir.resolve("b.zip"), noLibrary);
        assertThatThrownBy(() -> CoreAssetExtraction.writeSums(
                        second, sha256(Files.readAllBytes(second)), dir.resolve("s"), dir.resolve("out")))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("wp-block-library");
    }

    @Test
    void refusesAnArchiveWithoutAWidgetBlock() throws Exception {
        Map<String, String> noWidget = CraftedArchive.entries();
        noWidget.remove("wordpress/wp-includes/blocks/legacy-widget/block.json");
        Path zip = CraftedArchive.write(dir.resolve("a.zip"), noWidget);
        assertThatThrownBy(() -> CoreAssetExtraction.writeSums(
                        zip, sha256(Files.readAllBytes(zip)), dir.resolve("s"), dir.resolve("out")))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("blocks/legacy-widget/block.json");
    }

    @Test
    void theBlockOrderListsEveryBlockOnce() {
        List<String> order = new ArrayList<>();
        CoreAssets.json("data/block-order.json").forEach(name -> order.add(name.asText()));
        assertThat(order).doesNotHaveDuplicates().containsExactlyInAnyOrderElementsOf(CoreAssets.blockNames());
        assertThat(order.subList(0, 5))
                .containsExactly(
                        "core/legacy-widget",
                        "core/widget-group",
                        "core/accordion",
                        "core/accordion-item",
                        "core/archives");
    }

    @Test
    void aMissingSumsFileFailsAndIsNeverWritten() throws Exception {
        Path zip = CraftedArchive.write(dir.resolve("a.zip"), CraftedArchive.entries());
        Path missing = dir.resolve("no-sums");
        assertThatThrownBy(() ->
                        CoreAssetExtraction.extract(zip, sha256(Files.readAllBytes(zip)), missing, dir.resolve("out")))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("--write-sums");
        assertThat(missing).doesNotExist();
        assertThat(dir.resolve("out")).doesNotExist();
    }

    private JsonNode extractWithSocial(String social) throws Exception {
        Map<String, String> entries = CraftedArchive.entries();
        entries.put(SOCIAL, social);
        Path zip = CraftedArchive.write(Files.createTempFile(dir, "s", ".zip"), entries);
        Path out = Files.createTempDirectory(dir, "out");
        CoreAssetExtraction.writeSums(zip, sha256(Files.readAllBytes(zip)), dir.resolve("social-sums"), out);
        return new ObjectMapper()
                .readTree(out.resolve(CoreAssetExtraction.ROOT)
                        .resolve("data/social-services.json")
                        .toFile());
    }

    private Path sumsOf(Path zip) throws Exception {
        Path sums = Files.createTempFile(dir, "sums", ".sha256");
        CoreAssetExtraction.writeSums(
                zip, sha256(Files.readAllBytes(zip)), sums, Files.createTempDirectory(dir, "bootstrap"));
        return sums;
    }

    private static List<String> files(Path root) throws Exception {
        List<String> files = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(root)) {
            for (Path path : walk.filter(Files::isRegularFile).sorted().toList()) {
                files.add(root.relativize(path) + " " + sha256(Files.readAllBytes(path)));
            }
        }
        return files;
    }

    static String sha256(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }
}
