package org.quarkword.testing.wpcoreblocks;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.testing.wpcoreblocks.build.ExtractCoreAssets;
import org.quarkword.testing.wporacle.PinnedDownload;
import org.quarkword.testing.wporacle.WordPressSources;

/**
 * Compares the extracted data with WordPress 7.1.3 itself: the pinned release archive is unpacked under
 * {@code target/wp-release/} and booted without a database by {@code src/test/php/core-assets-driver.php}, once on a
 * classic theme and once on Twenty Twenty-Five. The icon manifest, the social link services, the playlist templates
 * (byte for byte), the registered {@code wp-block-*} style handles with their stylesheets and the registration order of
 * the core block types must equal the extracted files, and so must the core patterns and pattern categories
 * WordPress's registries hold. The core {@code theme.json} and {@code theme-i18n.json} must be the release's files,
 * byte for byte. Active only with {@code -Pwp-parity}.
 */
@EnabledIfSystemProperty(named = "wp.version", matches = ".+")
class CoreAssetPhpParityTest {

    static final Path DRIVER = Path.of("src/test/php/core-assets-driver.php");
    static final String SITE = "http://example.org";
    static final int MAX_ENTRIES = 20_000;
    static final long MAX_BYTES = 512L * 1024 * 1024;

    private static final ObjectMapper JSON = new ObjectMapper();

    /** The driver's answer per theme: one php run each, shared by this class and the theme pattern test. */
    private static final Map<String, JsonNode> RUNS = new HashMap<>();

    @Test
    void classicThemeMatchesTheExtractedData() throws Exception {
        compare("classic", false);
    }

    @Test
    void blockThemeMatchesTheExtractedData() throws Exception {
        compare("twentytwentyfive", true);
    }

    /**
     * The core patterns as WordPress's registry lists them on a classic theme: each name in order, title, categories,
     * block types and the {@code core} source; the content as WordPress's pattern file gives it, which the registry
     * holds re-serialized the way it re-serializes a pattern it reads; and the categories with their labels and
     * descriptions.
     */
    @Test
    void corePatternsAsRegistered() throws Exception {
        JsonNode php = run("classic");
        JsonNode data = CoreAssets.json("data/core-patterns.json");
        JsonNode registered = php.path("patterns");
        assertThat(names(data)).as("pattern names").containsExactlyElementsOf(names(registered));
        assertThat(data).hasSize(11);
        for (int i = 0; i < data.size(); i++) {
            JsonNode pattern = data.get(i);
            JsonNode wordPress = registered.get(i);
            String name = pattern.path("name").asText();
            assertThat(pattern.path("title")).as(name).isEqualTo(wordPress.path("title"));
            assertThat(pattern.path("categories")).as(name).isEqualTo(wordPress.path("categories"));
            assertThat(pattern.path("blockTypes")).as(name).isEqualTo(wordPress.path("blockTypes"));
            assertThat(wordPress.path("source").asText()).as(name).isEqualTo("core");
            List<String> fields = new ArrayList<>(keys(wordPress));
            fields.remove("source");
            assertThat(keys(pattern)).as(name).containsExactlyInAnyOrderElementsOf(fields);
            String content = pattern.path("content").textValue();
            assertThat(content)
                    .as(name + " content as the file gives it")
                    .isEqualTo(php.path("corePatternFiles")
                            .path(name)
                            .path("content")
                            .textValue());
            assertThat(WpBlocks.serializeCanonicalAsPhpArrays(WpBlocks.parse(content)))
                    .as(name + " content as the registry holds it")
                    .isEqualTo(wordPress.path("content").textValue());
        }
        JsonNode categories = CoreAssets.json("data/core-pattern-categories.json");
        assertThat(categories).as("categories").isEqualTo(php.path("categories"));
    }

    /** The core theme.json and its translatable paths are the release's own files, unchanged. */
    @Test
    void coreThemeJsonIsTheReleaseFile() throws Exception {
        Path tree = releaseTree();
        for (String file : List.of("wp-includes/theme.json", "wp-includes/theme-i18n.json")) {
            byte[] release = Files.readAllBytes(tree.resolve(file));
            assertThat(release.length).as(file).isPositive();
            assertThat(CoreAssetExtractionTest.sha256(CoreAssets.read(file)))
                    .as(file)
                    .isEqualTo(CoreAssetExtractionTest.sha256(release));
        }
    }

    private static List<String> names(JsonNode list) {
        List<String> names = new ArrayList<>();
        list.forEach(item -> names.add(item.path("name").asText()));
        return names;
    }

    private void compare(String theme, boolean blockTheme) throws Exception {
        JsonNode php = run(theme);

        JsonNode icons = CoreAssets.json("data/icons.json");
        assertThat(icons).as("icons").isEqualTo(php.path("icons"));
        assertThat(keys(icons)).as("icon order").containsExactlyElementsOf(keys(php.path("icons")));

        JsonNode social = CoreAssets.json("data/social-services.json");
        assertThat(social).as("social services").isEqualTo(php.path("social"));
        assertThat(keys(social)).as("service order").containsExactlyElementsOf(keys(php.path("social")));

        assertThat(CoreAssets.read("data/playlist-templates.html"))
                .as("playlist templates")
                .isEqualTo(php.path("playlist").textValue().getBytes(StandardCharsets.UTF_8));

        Map<String, String> expected = new LinkedHashMap<>();
        JsonNode handles = CoreAssets.json("data/style-handles.json");
        for (JsonNode handle : handles.path("blocks")) {
            if (blockTheme || !handle.path("kind").asText().equals("theme")) {
                expected.put(handle.path("handle").asText(), handle.path("path").textValue());
            }
        }
        for (JsonNode handle : handles.path("shared")) {
            expected.put(handle.path("handle").asText(), handle.path("path").textValue());
        }
        Map<String, String> registered = new LinkedHashMap<>();
        php.path("styles").properties().forEach(entry -> {
            JsonNode src = entry.getValue();
            registered.put(entry.getKey(), src.isBoolean() && !src.booleanValue() ? null : path(src.asText()));
        });
        assertThat(registered.keySet()).as("registered handles").containsExactlyInAnyOrderElementsOf(expected.keySet());
        for (Map.Entry<String, String> handle : expected.entrySet()) {
            assertThat(registered.get(handle.getKey())).as(handle.getKey()).isEqualTo(handle.getValue());
        }
        assertThat(expected).hasSize(blockTheme ? 6 + 115 * 3 : 6 + 115 * 2);

        // WordPress's registration order; core/post-comments has no block.json and registers last
        List<String> order = new ArrayList<>();
        CoreAssets.json("data/block-order.json").forEach(name -> order.add(name.asText()));
        List<String> phpOrder = new ArrayList<>();
        php.path("order").forEach(name -> phpOrder.add(name.asText()));
        assertThat(phpOrder).as("registration order").last().isEqualTo("core/post-comments");
        assertThat(order).as("registration order").containsExactlyElementsOf(phpOrder.subList(0, phpOrder.size() - 1));
    }

    /** A registered src, a full URL of the site or a root-relative path, as a path relative to the site root. */
    private static String path(String src) {
        String path = src.startsWith(SITE + "/") ? src.substring(SITE.length()) : src;
        assertThat(path).as(src).startsWith("/");
        return path.substring(1);
    }

    private static List<String> keys(JsonNode object) {
        List<String> keys = new ArrayList<>();
        object.fieldNames().forEachRemaining(keys::add);
        return keys;
    }

    /** The driver's answer on {@code theme}, from one php run per theme. */
    static synchronized JsonNode run(String theme) throws Exception {
        JsonNode known = RUNS.get(theme);
        if (known == null) {
            known = runPhp(theme);
            RUNS.put(theme, known);
        }
        return known;
    }

    private static JsonNode runPhp(String theme) throws Exception {
        Path tree = releaseTree();
        Path log = Path.of("target/core-assets-php-" + theme + ".log").toAbsolutePath();
        Process process = new ProcessBuilder(
                        System.getProperty("wp.php", "php"),
                        "-d",
                        "memory_limit=1G",
                        DRIVER.toAbsolutePath().toString(),
                        tree.toString(),
                        theme)
                .redirectError(log.toFile())
                .start();
        byte[] out;
        try (InputStream in = process.getInputStream()) {
            out = in.readAllBytes();
        }
        if (!process.waitFor(2, TimeUnit.MINUTES)) {
            process.destroyForcibly();
            throw new IOException("php timed out; see " + log);
        }
        if (process.exitValue() != 0) {
            throw new IOException("php exited with " + process.exitValue() + "; see " + log);
        }
        return JSON.readTree(out);
    }

    /** The release's {@code wordpress/} directory, unpacked once from the pinned archive under {@code target/}. */
    static synchronized Path releaseTree() throws Exception {
        PinnedDownload pin = PinnedDownload.load(ExtractCoreAssets.PIN);
        Path archive = WordPressSources.ensure(pin);
        Path dir = Path.of("target/wp-release").toAbsolutePath();
        Path marker = dir.resolve(".unpacked");
        Path tree = dir.resolve("wordpress");
        if (Files.isRegularFile(marker) && Files.readString(marker).strip().equals(pin.sha256())) {
            return tree;
        }
        deleteTree(dir);
        Files.createDirectories(dir);
        int entries = 0;
        long bytes = 0;
        byte[] buffer = new byte[64 * 1024];
        try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(archive))) {
            for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                if (++entries > MAX_ENTRIES) {
                    throw new IOException("the archive holds more than " + MAX_ENTRIES + " entries");
                }
                Path target = dir.resolve(entry.getName()).normalize();
                if (!target.startsWith(dir) || target.equals(dir)) {
                    throw new IOException("the archive entry " + entry.getName() + " lies outside " + dir);
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(target);
                    continue;
                }
                Files.createDirectories(target.getParent());
                try (OutputStream out = Files.newOutputStream(target)) {
                    for (int n = zip.read(buffer); n >= 0; n = zip.read(buffer)) {
                        bytes += n;
                        if (bytes > MAX_BYTES) {
                            throw new IOException("the archive unpacks to more than " + MAX_BYTES + " bytes");
                        }
                        out.write(buffer, 0, n);
                    }
                }
            }
        }
        Files.writeString(marker, pin.sha256() + "\n");
        return tree;
    }

    private static void deleteTree(Path tree) throws IOException {
        if (!Files.exists(tree)) {
            return;
        }
        List<Path> paths;
        try (Stream<Path> walk = Files.walk(tree)) {
            paths = walk.sorted(Comparator.reverseOrder()).toList();
        }
        for (Path path : paths) {
            Files.delete(path);
        }
    }
}
