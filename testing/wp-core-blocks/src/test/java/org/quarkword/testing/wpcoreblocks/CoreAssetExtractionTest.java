package org.quarkword.testing.wpcoreblocks;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.quarkword.testing.wpcoreblocks.build.CoreAssetExtraction;

class CoreAssetExtractionTest {

    private static final String SOCIAL = "wordpress/wp-includes/blocks/social-link.php";

    /** The bound of the 5,000-pattern conversion: at least 8 times what it takes on the development host. */
    static final long MANY_PATTERNS_BOUND_SECONDS = 10;

    /** The bound of each 4 MiB pattern conversion: at least 8 times what it takes on the development host. */
    static final long LARGE_PATTERN_BOUND_SECONDS = 10;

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
                        "data/block-order.json",
                        "data/core-patterns.json",
                        "data/core-pattern-categories.json",
                        "wp-includes/theme.json",
                        "wp-includes/theme-i18n.json")
                .isSorted()
                .doesNotContain(CoreAssetExtraction.INDEX)
                .hasSize(115 + 88 + 7 + 2);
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
                        "data/core-pattern-categories.json",
                        "data/core-patterns.json",
                        "data/icons.json",
                        "data/playlist-templates.html",
                        "data/social-services.json",
                        "data/style-handles.json",
                        "wp-includes/blocks/alpha/block.json",
                        "wp-includes/blocks/legacy-widget/block.json",
                        "wp-includes/blocks/omega/block.json",
                        "wp-includes/blocks/widget-group/block.json",
                        "wp-includes/images/icon-library/alpha.svg",
                        "wp-includes/theme-i18n.json",
                        "wp-includes/theme.json");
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
        // the listed patterns in the list's order, evaluated in English with WordPress's escaping; the unlisted file
        // is never read
        assertThat(json.readTree(root.resolve("data/core-patterns.json").toFile()))
                .isEqualTo(json.readTree("[{\"name\":\"core/alpha-posts\",\"title\":\"Alpha posts\",\"blockTypes\":"
                        + "[\"core/query\"],\"categories\":[\"one\"],\"content\":\"<!-- wp:paragraph --><p>It&#039;s "
                        + "&lt;b&gt; &amp; &amp; &quot;q&quot;</p><!-- /wp:paragraph -->x\"},{\"name\":\"core/beta\","
                        + "\"title\":\"Beta\",\"categories\":[\"two\"],\"content\":\"<p>b</p>\"}]"));
        assertThat(json.readTree(
                        root.resolve("data/core-pattern-categories.json").toFile()))
                .isEqualTo(json.readTree("[{\"name\":\"one\",\"label\":\"One\",\"description\":\"The first.\"},"
                        + "{\"name\":\"two\",\"label\":\"Two\",\"description\":\"It's <b>\"}]"));
        JsonNode handles = json.readTree(root.resolve("data/style-handles.json").toFile());
        List<JsonNode> alpha = new ArrayList<>();
        handles.path("blocks").forEach(handle -> {
            if (handle.path("block").asText().equals("core/alpha")) {
                alpha.add(handle);
            }
        });
        assertThat(json.createArrayNode().addAll(alpha).toString())
                .isEqualTo("[{\"handle\":\"wp-block-alpha\",\"block\":\"core/alpha\",\"kind\":\"style\","
                        + "\"path\":\"wp-includes/blocks/alpha/style.min.css\"},"
                        + "{\"handle\":\"wp-block-alpha-editor\",\"block\":\"core/alpha\","
                        + "\"kind\":\"editor\",\"path\":null},"
                        + "{\"handle\":\"wp-block-alpha-theme\",\"block\":\"core/alpha\","
                        + "\"kind\":\"theme\",\"path\":null}]");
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
    void coreThemeJsonAndItsTranslatablePathsAreCopiedByteForByte() throws Exception {
        Path zip = CraftedArchive.write(dir.resolve("a.zip"), CraftedArchive.entries());
        Path sums = dir.resolve("sums");
        Path out = dir.resolve("out");
        CoreAssetExtraction.writeSums(zip, sha256(Files.readAllBytes(zip)), sums, out);
        Path root = out.resolve(CoreAssetExtraction.ROOT);
        byte[] themeJson = CraftedArchive.CORE_THEME_JSON.getBytes(StandardCharsets.UTF_8);
        byte[] themeI18n = CraftedArchive.CORE_THEME_I18N.getBytes(StandardCharsets.UTF_8);
        assertThat(Files.readAllBytes(root.resolve("wp-includes/theme.json"))).isEqualTo(themeJson);
        assertThat(Files.readAllBytes(root.resolve("wp-includes/theme-i18n.json")))
                .isEqualTo(themeI18n);
        assertThat(Files.readAllLines(sums))
                .contains(
                        sha256(themeI18n) + "  wp-includes/theme-i18n.json",
                        sha256(themeJson) + "  wp-includes/theme.json");
        assertThat(Files.readAllLines(root.resolve(CoreAssetExtraction.INDEX)))
                .contains("wp-includes/theme-i18n.json", "wp-includes/theme.json");
    }

    @Test
    void refusesAnArchiveWithoutCoreThemeJsonOrItsTranslatablePaths() throws Exception {
        for (String file : List.of("theme.json", "theme-i18n.json")) {
            Map<String, String> entries = CraftedArchive.entries();
            entries.remove("wordpress/wp-includes/" + file);
            // a file of the same name elsewhere is not the core one
            entries.put("wordpress/wp-includes/blocks/alpha/" + file, "{}");
            entries.put("wordpress/wp-content/themes/other/" + file, "{}");
            Path zip = CraftedArchive.write(Files.createTempFile(dir, "core", ".zip"), entries);
            Path out = dir.resolve("out");
            assertThatThrownBy(() ->
                            CoreAssetExtraction.writeSums(zip, sha256(Files.readAllBytes(zip)), dir.resolve("s"), out))
                    .as(file)
                    .isInstanceOf(IOException.class)
                    .hasMessageContaining("the archive holds no wordpress/wp-includes/" + file);
            assertThat(out).as(file).doesNotExist();
            assertThat(dir.resolve("s")).as(file).doesNotExist();
        }
    }

    @Test
    void corePatternsAreExtracted() {
        JsonNode patterns = CoreAssets.json("data/core-patterns.json");
        List<String> rows = new ArrayList<>();
        patterns.forEach(pattern -> rows.add(
                pattern.path("name").asText() + " | " + pattern.path("title").asText()
                        + " | " + pattern.path("categories") + " | " + pattern.path("blockTypes") + " | "
                        + keys(pattern)));
        String query = " | [\"query\"] | [\"core/query\"] | [name, title, blockTypes, categories, content]";
        String overlay = " | [\"navigation\"] | [\"core/template-part/navigation-overlay\"]"
                + " | [name, title, blockTypes, categories, content]";
        assertThat(rows)
                .containsExactly(
                        "core/query-standard-posts | Standard" + query,
                        "core/query-medium-posts | Image at left" + query,
                        "core/query-small-posts | Small image and title" + query,
                        "core/query-grid-posts | Grid" + query,
                        "core/query-large-title-posts | Large title" + query,
                        "core/query-offset-posts | Offset" + query,
                        "core/navigation-overlay | Navigation Overlay" + overlay,
                        "core/navigation-overlay-black-bg | Overlay with black background" + overlay,
                        "core/navigation-overlay-accent-bg | Overlay with orange background" + overlay,
                        "core/navigation-overlay-centered | Overlay with centered navigation" + overlay,
                        "core/navigation-overlay-centered-with-extras | Overlay with site info and CTA" + overlay);
        patterns.forEach(pattern -> assertThat(pattern.path("content").asText())
                .as(pattern.path("name").asText())
                .startsWith("<!-- wp:")
                .doesNotContain(CoreAssetExtraction.TEMPLATE_URI));
        List<String> categories = new ArrayList<>();
        CoreAssets.json("data/core-pattern-categories.json")
                .forEach(category -> categories.add(category.path("name").asText() + " "
                        + category.path("label").asText() + " " + keys(category)
                        + (category.path("description").asText().isEmpty() ? " empty" : "")));
        String fields = " [name, label, description]";
        assertThat(categories)
                .containsExactly(
                        "banner Banners" + fields,
                        "buttons Buttons" + fields,
                        "columns Columns" + fields,
                        "text Text" + fields,
                        "query Posts" + fields,
                        "featured Featured" + fields,
                        "call-to-action Call to action" + fields,
                        "team Team" + fields,
                        "testimonials Testimonials" + fields,
                        "services Services" + fields,
                        "contact Contact" + fields,
                        "about About" + fields,
                        "portfolio Portfolio" + fields,
                        "gallery Gallery" + fields,
                        "media Media" + fields,
                        "videos Videos" + fields,
                        "audio Audio" + fields,
                        "posts Posts" + fields,
                        "footer Footers" + fields,
                        "header Headers" + fields,
                        "navigation Navigation" + fields);
    }

    /**
     * The extraction fails closed: anything in a listed pattern file outside the closed call set, or a registration
     * function of another shape, stops it with the file and the token named, and nothing is written.
     */
    @Test
    void patternsOutsideTheCallSetStop() throws Exception {
        String alpha = "wordpress/wp-includes/block-patterns/alpha-posts.php";
        String registration = "wordpress/wp-includes/block-patterns.php";
        String content = "'content'    => '<!-- wp:paragraph -->";
        Map<String, String[]> refusals = new LinkedHashMap<>();
        refusals.put("a variable", new String[] {alpha, content, "'content' => $content, 'x' => '", "'$content'"});
        refusals.put("a condition", new String[] {alpha, content, "'content' => true ? 'a' : '", "'true'"});
        refusals.put(
                "another call", new String[] {alpha, content, "'content' => sprintf( '%s', 'x' ) . '", "'sprintf'"});
        refusals.put(
                "a site value",
                new String[] {alpha, content, "'content' => get_bloginfo( 'name' ) . '", "'get_bloginfo'"});
        refusals.put("a number", new String[] {alpha, content, "'content' => 5 . '", "'5'"});
        refusals.put(
                "esc_url over a call",
                new String[] {alpha, content, "'content' => esc_url( home_url() ) . '", "'home_url'"});
        refusals.put("esc_url over another scheme", new String[] {
            alpha, content, "'content' => esc_url( 'javascript:alert(1)' ) . '", "esc_url over something other than"
        });
        refusals.put("esc_url over an unsafe tail", new String[] {
            alpha,
            content,
            "'content' => esc_url( get_template_directory_uri() . '/\"><script>' ) . '",
            "template URL tail"
        });
        refusals.put("the theme URL outside esc_url", new String[] {
            alpha, content, "'content' => get_template_directory_uri() . '", "'get_template_directory_uri'"
        });
        refusals.put(
                "a field the extractor does not know",
                new String[] {alpha, content, "'viewportWidth' => array(), " + content, "viewportWidth"});
        refusals.put("a missing pattern file", new String[] {
            registration,
            "'beta',",
            "'beta', 'gamma',",
            "the archive holds no wordpress/wp-includes/block-patterns/gamma.php"
        });
        refusals.put(
                "a name that is a path", new String[] {registration, "'beta',", "'../beta',", "unexpected file name"});
        refusals.put("an extra statement in the function", new String[] {
            registration,
            "\tregister_block_pattern_category(\n",
            "\tadd_filter( 'x', 'y' );\n\tregister_block_pattern_category(\n",
            "expected register_block_pattern_category"
        });
        refusals.put("a statement added to the loop", new String[] {
            registration,
            "$pattern['source'] = 'core';",
            "$pattern['source'] = 'core'; $pattern['inserter'] = false;",
            "expected register_block_pattern"
        });
        refusals.put("another source", new String[] {registration, "= 'core';", "= 'theme';", "expected 'core'"});
        refusals.put(
                "another pattern registered",
                new String[] {registration, "$name, $pattern )", "$name, $other )", "expected $pattern"});
        refusals.put(
                "no support check",
                new String[] {registration, "if ( $should_register )", "if ( true )", "expected $should_register"});
        refusals.put(
                "a list that is not literal", new String[] {registration, "'beta',\n", "'beta' . 'x',\n", "offset"});
        refusals.put(
                "a label not given by _x",
                new String[] {registration, "_x( 'One', 'Block pattern category' )", "__( 'One' )", "expected _x"});
        refusals.put("a second registration function", new String[] {
            registration,
            "/** Never read",
            CraftedArchive.PATTERNS.substring(CraftedArchive.PATTERNS.indexOf("function _register")) + "/** Never read",
            "occurs more than once"
        });
        for (Map.Entry<String, String[]> refusal : refusals.entrySet()) {
            String[] change = refusal.getValue();
            Map<String, String> entries = CraftedArchive.entries();
            String original = entries.get(change[0]);
            assertThat(original).as(refusal.getKey()).contains(change[1]);
            entries.put(change[0], original.replace(change[1], change[2]));
            Path zip = CraftedArchive.write(Files.createTempFile(dir, "p", ".zip"), entries);
            Path out = dir.resolve("refused");
            assertThatThrownBy(() -> CoreAssetExtraction.writeSums(
                            zip, sha256(Files.readAllBytes(zip)), dir.resolve("refused-sums"), out))
                    .as(refusal.getKey())
                    .isInstanceOf(IOException.class)
                    .hasMessageContaining(
                            refusal.getKey().contains("missing")
                                            || refusal.getKey().contains("path")
                                    ? "wordpress/wp-includes/block-patterns/"
                                    : change[0])
                    .hasMessageContaining(change[3]);
            assertThat(out).as(refusal.getKey()).doesNotExist();
            assertThat(dir.resolve("refused-sums")).as(refusal.getKey()).doesNotExist();
        }
    }

    /** A theme's pattern file that prints its markup: the inline text and the closed calls' output. */
    @Test
    void textPatternsEvaluate() throws Exception {
        String file = """
                <?php
                /**
                 * Title: Made up
                 * Slug: x/made-up
                 */
                ?>
                <!-- wp:image -->
                <img src="<?php echo esc_url( get_template_directory_uri() ); ?>/a.png" \
                alt="<?php esc_attr_e( 'A "b"', 'x' ); ?>"/>
                <img src="<?php echo esc_url( get_template_directory_uri() . '/b.webp' ); ?>"/>
                <p><?php esc_html_e( 'We\\'re &amp; <here>', 'x' ); ?></p>
                <p><?php echo esc_html_x( 'Text', 'ctx', 'x' ); ?> <?php echo esc_attr__( 'T', 'x' ); ?></p>
                <p><?php printf( esc_html__( 'Made with %1$s and %2$s', 'x' ), \
                '<a href="' . esc_url( 'https://example.org/a?b=1' ) . '">x</a>', esc_html__( 'y', 'x' ) ); ?></p>
                <p><?php echo wp_kses_post( _x( 'A<br /><sub>b</sub> <a href="#" rel="nofollow">c</a> \
                <span lang="es">d</span>', 'c', 'x' ) ); ?></p>
                <!-- /wp:image -->
                """;
        assertThat(CoreAssetExtraction.evaluatePattern("made-up.php", file))
                .isEqualTo("<!-- wp:image -->\n<img src=\"{theme:templateUri}/a.png\" alt=\"A &quot;b&quot;\"/>\n"
                        + "<img src=\"{theme:templateUri}/b.webp\"/>\n<p>We&#039;re &amp; &lt;here&gt;</p>\n"
                        + "<p>Text T</p>\n<p>Made with <a href=\"https://example.org/a?b=1\">x</a> and y</p>\n"
                        + "<p>A<br /><sub>b</sub> <a href=\"#\" rel=\"nofollow\">c</a> <span lang=\"es\">d</span></p>\n"
                        + "<!-- /wp:image -->\n");
        for (String[] refused : new String[][] {
            {"<?php if ( is_user_logged_in() ) : ?>x<?php endif; ?>", "'if'"},
            {"<?php echo $title; ?>", "'$title'"},
            {"<?php esc_html_e( 'a', 'x' ); $count = 1; ?>", "'$count'"},
            {"<?php printf( esc_html__( 'By %s', 'x' ), $name ); ?>", "'$name'"},
            {"<?php printf( esc_html__( 'By %s', 'x' ), get_bloginfo( 'name' ) ); ?>", "'get_bloginfo'"},
            {"<?php printf( esc_html__( 'By %d', 'x' ), 'a' ); ?>", "printf format"},
            {"<?php printf( esc_html__( 'By %s', 'x' ), 'a', 'b' ); ?>", "printf argument"},
            {"<?php echo wp_kses_post( __( '<script>x</script>', 'x' ) ); ?>", "'<script>'"},
            {"<?php echo wp_kses_post( __( '<a href=\"javascript:x\">x</a>', 'x' ) ); ?>", "wp_kses_post"},
            {"<?= 'x' ?>", "an open tag other than <?php"},
            {"<?php esc_html_e( 'a' . 'b', 'x' ); ?>", "offset"},
            {"<?php echo esc_html( 'a &foo; b' ); ?>", "&foo;"},
            {"<?php echo esc_html( 'a &#1; b' ); ?>", "&#1;"},
            {"<?php echo esc_attr( 'a &#55296; b' ); ?>", "&#55296;"},
            {"<?php echo esc_html( 'a &#65534; b' ); ?>", "&#65534;"},
            {"<?php echo wp_kses_post( __( 'A<br/>B', 'x' ) ); ?>", "'<br/>'"},
            {"<?php echo esc_url( 'http://example.org/a%0ab' ); ?>", "esc_url over something other than"},
            {"<?php echo esc_url( 'http://example.org/a%0Db' ); ?>", "esc_url over something other than"},
            {"<?php echo esc_url( get_template_directory_uri() . '/a%0A.png' ); ?>", "template URL tail"},
            {"<?php echo esc_url( get_template_directory_uri() . $tail ); ?>", "offset"},
            {"<?php # comment\n ?>", "'#"}
        }) {
            assertThatThrownBy(() -> CoreAssetExtraction.evaluatePattern("refused.php", "<?php\n?>\n" + refused[0]))
                    .as(refused[0])
                    .isInstanceOf(IOException.class)
                    .hasMessageContaining("refused.php")
                    .hasMessageContaining(refused[1]);
        }
    }

    // ---- the default theme's conversion on crafted archives ----

    /**
     * The theme's files are copied byte for byte, its pattern files become a header comment, a line feed and the
     * evaluated markup ({@code .qute.html} with the theme URL token when the markup holds the theme's URL), its
     * {@code functions.php} becomes the theme declaration, and the notices and build files are left out.
     */
    @Test
    void defaultThemeFilesConverted() throws Exception {
        Map<String, String> entries = CraftedArchive.themeEntries();
        Path zip = CraftedArchive.write(dir.resolve("t.zip"), entries);
        String sum = sha256(Files.readAllBytes(zip));
        Path sums = dir.resolve("theme.sha256");
        CoreAssetExtraction.writeDefaultThemeSums(zip, sum, sums, dir.resolve("first"));
        Path out = dir.resolve("out");
        CoreAssetExtraction.convertDefaultTheme(zip, sum, sums, out);
        Path root = out.resolve(CoreAssetExtraction.DEFAULT_THEME_ROOT);
        List<String> copied = List.of(
                "assets/a.png",
                "assets/css/editor.css",
                "assets/fonts/f/f.woff2",
                "parts/header.html",
                "screenshot.png",
                "style.css",
                "style.min.css",
                "styles/a.json",
                "styles/blocks/b.json",
                "templates/index.html",
                "theme.json");
        List<String> expectedFiles = new ArrayList<>(copied);
        expectedFiles.add("patterns/a.html");
        expectedFiles.add("patterns/b.qute.html");
        expectedFiles.add("quarkword-theme.json");
        assertThat(relativeFiles(root)).containsExactlyInAnyOrderElementsOf(expectedFiles);
        for (String file : copied) {
            assertThat(Files.readString(root.resolve(file)))
                    .as(file)
                    .isEqualTo(entries.get(CraftedArchive.THEME + file));
        }
        assertThat(Files.readString(root.resolve("patterns/a.html")))
                .isEqualTo("<!--\n * Title: A\n * Slug: twentytwentyfive/a\n * Categories: text\n -->\n"
                        + "<!-- wp:paragraph -->\n<p>Plain text</p>\n<!-- /wp:paragraph -->\n");
        assertThat(Files.readString(root.resolve("patterns/b.qute.html")))
                .isEqualTo("{!\n * Title: B\n * Slug: twentytwentyfive/b\n !}\n<!-- wp:image -->\n"
                        + "<figure class=\"wp-block-image\"><img src=\"{theme:templateUri}/assets/a.png\" alt=\"\"/>"
                        + "</figure>\n<!-- /wp:image -->\n<!-- wp:image {\"id\":1} -->\n"
                        + "<figure class=\"wp-block-image\"><img src=\"{theme:templateUri}/assets/b.png\" alt=\"\"/>"
                        + "</figure>\n<!-- /wp:image -->\n");
        // the sums file lists every output once; the run leaves only the theme's folder behind
        assertThat(sumLines(sums)).hasSize(expectedFiles.size());
        try (Stream<Path> themes = Files.list(root.getParent())) {
            assertThat(themes.map(path -> path.getFileName().toString()))
                    .containsExactly(CoreAssetExtraction.DEFAULT_THEME);
        }
        assertThat(CoreAssetExtraction.convertPattern("patterns/a.php", CraftedArchive.THEME_A))
                .isEqualTo(new CoreAssetExtraction.ConvertedPattern(
                        "a.html", Files.readString(root.resolve("patterns/a.html"))));
    }

    /** The declaration a made-up {@code functions.php} of the recorded shape gives, as the conversion writes it. */
    static final String DECLARATION = """
            {
              "version": 1,
              "supports": [
                [
                  "post-formats",
                  [
                    "aside",
                    "video"
                  ]
                ]
              ],
              "editorStyles": [
                "assets/css/editor.css"
              ],
              "styles": [
                {
                  "handle": "madeup-style",
                  "src": "style.min.css",
                  "path": true
                }
              ],
              "blockStyles": [
                {
                  "block": "core/list",
                  "name": "dashes",
                  "label": "Dashes",
                  "inlineStyle": "ul.is-style-dashes { list-style-type: \\"-\\"; }"
                }
              ],
              "patternCategories": [
                {
                  "name": "madeup_page",
                  "label": "Made-up pages",
                  "description": "Pages for a test."
                },
                {
                  "name": "madeup_other",
                  "label": "Others",
                  "description": "Other things."
                }
              ],
              "bindingSources": [
                "twentytwentyfive/format"
              ]
            }
            """;

    /**
     * A {@code functions.php} of the recorded shape gives the declaration of what it registers: the support call, the
     * editor style, the style with the file to inline and no version (the active theme's), the block style, the
     * categories in call order and the binding source, whose callback is not read.
     */
    @Test
    void defaultThemeDeclarationWritten() throws Exception {
        assertThat(CoreAssetExtraction.defaultThemeDeclaration(CraftedArchive.THEME_FUNCTIONS))
                .isEqualTo(DECLARATION);
        Path zip = CraftedArchive.write(dir.resolve("t.zip"), CraftedArchive.themeEntries());
        Path out = dir.resolve("out");
        CoreAssetExtraction.writeDefaultThemeSums(zip, sha256(Files.readAllBytes(zip)), dir.resolve("s"), out);
        assertThat(Files.readString(out.resolve(CoreAssetExtraction.DEFAULT_THEME_ROOT + "/quarkword-theme.json")))
                .isEqualTo(DECLARATION);
        // a category without a description, a block style without CSS, and no file to inline
        String lean = CraftedArchive.THEME_FUNCTIONS
                .replace("\t\t\t\t'description' => __( 'Other things.', 'madeup' ),\n", "")
                .replace("\t\t\t\t'inline_style' => 'ul.is-style-dashes { list-style-type: \"-\"; }',\n", "")
                .replace(
                        "\t\twp_style_add_data(\n\t\t\t'madeup-style',\n\t\t\t'path',\n"
                                + "\t\t\tget_parent_theme_file_path( $src )\n\t\t);\n",
                        "");
        assertThat(lean).isNotEqualTo(CraftedArchive.THEME_FUNCTIONS);
        assertThat(CoreAssetExtraction.defaultThemeDeclaration(lean))
                .isEqualTo(DECLARATION
                        .replace(",\n      \"path\": true", "")
                        .replace(",\n      \"inlineStyle\": \"ul.is-style-dashes { list-style-type: \\\"-\\\"; }\"", "")
                        .replace(",\n      \"description\": \"Other things.\"", ""));
    }

    /**
     * A {@code functions.php} outside the recorded shape stops the conversion, naming the file and the token, with
     * nothing written; so does a theme without one.
     */
    @Test
    void defaultThemeFunctionsOutsideTheShapeStop() throws Exception {
        String formats = "add_action( 'after_setup_theme', 'madeup_formats' );";
        String styles = "\t\twp_style_add_data(";
        String src = "$src    = 'style' . $suffix . '.css';";
        String end = "endif;\n";
        String last = "\t\t\treturn get_post_format_string( $slug ) . '}';\n\t\t}\n\t}\nendif;\n";
        String guarded = "if ( ! function_exists( 'madeup_formats' ) ) :";
        String category = "\t\tregister_block_pattern_category(\n\t\t\t'madeup_other',";
        Map<String, String[]> refusals = new LinkedHashMap<>();
        refusals.put(
                "an unguarded function", new String[] {guarded, "function madeup_x() {\n}\n" + guarded, "'function"});
        refusals.put(
                "a guarded function with no add_action",
                new String[] {"add_action( 'init', 'madeup_block_styles' );", "", "madeup_block_styles"});
        refusals.put(
                "a hook WordPress registers no such call on",
                new String[] {formats, "add_action( 'init', 'madeup_formats' );", "'add_theme_support'"});
        refusals.put(
                "a hook outside the shape",
                new String[] {formats, "add_action( 'wp_head', 'madeup_formats' );", "'wp_head'"});
        refusals.put(
                "an add_action with a priority",
                new String[] {formats, "add_action( 'after_setup_theme', 'madeup_formats', 5 );", "expected )"});
        refusals.put(
                "an add_action of another function",
                new String[] {formats, "add_action( 'after_setup_theme', 'madeup_other' );", "'madeup_other'"});
        refusals.put(
                "wp_enqueue_script",
                new String[] {styles, "\t\twp_enqueue_script( 'x', 'y' );\n" + styles, "'wp_enqueue_script"});
        refusals.put("add_filter", new String[] {last, last + "add_filter( 'x', 'y' );\n", "'add_filter"});
        refusals.put("include", new String[] {last, last + "include 'x.php';\n", "'include"});
        refusals.put("a closing tag", new String[] {last, last + "?>\n", "'?>"});
        refusals.put(
                "a variable other than the two", new String[] {src, "$file   = 'style' . $suffix . '.css';", "'$file"});
        refusals.put(
                "a variable outside the style function",
                new String[] {"\t\tadd_editor_style(", "\t\t$suffix = '';\n\t\tadd_editor_style(", "'$suffix"});
        refusals.put(
                "a debug switch other than SCRIPT_DEBUG", new String[] {"SCRIPT_DEBUG ?", "WP_DEBUG ?", "'WP_DEBUG"});
        refusals.put("a guarded function never hooked and no callback", new String[] {
            last,
            last + "if ( ! function_exists( 'madeup_extra' ) ) :\n\tfunction madeup_extra() {\n\t}\nendif;\n",
            "madeup_extra"
        });
        refusals.put("a function guarded twice", new String[] {
            last,
            last + "if ( ! function_exists( 'madeup_formats' ) ) :\n\tfunction madeup_formats() {\n\t}\nendif;\n",
            "'madeup_formats' is guarded twice"
        });
        refusals.put(
                "a guard naming another function",
                new String[] {guarded, "if ( ! function_exists( 'madeup_other' ) ) :", "madeup_formats"});
        refusals.put(
                "a binding source QuarkWord does not provide",
                new String[] {"'twentytwentyfive/format',", "'acme/x',", "'acme/x'"});
        refusals.put("a source callback that is no function of the file", new String[] {
            "'get_value_callback' => 'madeup_format_value',",
            "'get_value_callback' => 'madeup_missing',",
            "madeup_missing"
        });
        refusals.put("a source option outside the shape", new String[] {
            "'get_value_callback' => 'madeup_format_value',",
            "'get_value_callback' => 'madeup_format_value',\n\t\t\t\t'uses_context' => array( 'postId' ),",
            "'uses_context'"
        });
        refusals.put(
                "a style file outside the theme",
                new String[] {src, "$src    = '../x' . $suffix . '.css';", "'../x.min.css'"});
        refusals.put(
                "a style file the theme lacks",
                new String[] {src, "$src    = 'other' . $suffix . '.css';", "'other.min.css'"});
        refusals.put(
                "a style that is a PHP file", new String[] {src, "$src    = 'functions' . '.php';", "'functions.php'"});
        refusals.put(
                "an editor style the theme lacks",
                new String[] {"'assets/css/editor.css'", "'assets/css/none.css'", "'assets/css/none.css'"});
        refusals.put(
                "a style version other than the theme's",
                new String[] {"wp_get_theme()->get( 'Version' )", "'1.0'", "'1.0'"});
        refusals.put("style dependencies", new String[] {"\t\t\tarray(),", "\t\t\tarray( 'x' ),", "'x'"});
        refusals.put("a style data key other than path", new String[] {"\t\t\t'path',", "\t\t\t'rtl',", "'rtl'"});
        refusals.put("a file to inline other than the style's", new String[] {
            "get_parent_theme_file_path( $src )", "get_parent_theme_file_path( 'style.css' )", "'style.css'"
        });
        refusals.put("style data of a handle never enqueued", new String[] {
            "\t\t\t'madeup-style',\n\t\t\t'path',", "\t\t\t'other-style',\n\t\t\t'path',", "'other-style'"
        });
        refusals.put("a third pattern category with a non-literal label", new String[] {
            category,
            "\t\tregister_block_pattern_category(\n\t\t\t'madeup_third',\n\t\t\tarray( 'label' => $label )\n\t\t);\n"
                    + category,
            "'$label"
        });
        refusals.put("a block style option outside the shape", new String[] {
            "'name'         => 'dashes',", "'name' => 'dashes', 'style_handle' => 'x',", "'style_handle'"
        });
        refusals.put(
                "a guard with braces", new String[] {guarded + "\n", guarded.replace(" :", " {") + "\n", "expected :"});
        refusals.put(
                "a support argument that is not a literal",
                new String[] {"array( 'aside', 'video' )", "get_formats()", "'get_formats"});
        refusals.put("a second end of the guard", new String[] {end + formats, end + end + formats, "'endif"});
        refusals.put(
                "a block style without a label",
                new String[] {"\t\t\t\t'label'        => __( 'Dashes', 'madeup' ),\n", "", "'label'"});
        refusals.put(
                "an option given twice",
                new String[] {"'name'         => 'dashes',", "'name' => 'dashes', 'name' => 'dots',", "'name'"});
        refusals.put("a variable assigned twice", new String[] {src, src + "\n\t\t" + src, "'$src"});
        refusals.put(
                "a hooked function that registers nothing",
                new String[] {"\t\tadd_editor_style( 'assets/css/editor.css' );\n", "", "registers nothing"});
        refusals.put("a style enqueued twice", new String[] {
            styles,
            "\t\twp_enqueue_style( 'madeup-style', get_parent_theme_file_uri( $src ), array(),"
                    + " wp_get_theme()->get( 'Version' ) );\n" + styles,
            "'madeup-style' is enqueued twice"
        });
        refusals.put("a binding source registered twice", new String[] {
            "\t\tregister_block_bindings_source(",
            "\t\tregister_block_bindings_source( 'twentytwentyfive/format', array( 'label' => 'x',"
                    + " 'get_value_callback' => 'madeup_format_value' ) );\n\t\tregister_block_bindings_source(",
            "registered twice"
        });
        refusals.put(
                "a heredoc in a callback body",
                new String[] {"\t\t$slug = get_post_format();", "\t\t$slug = <<<EOT\nx\nEOT;", "'<<<EOT"});
        String slug = "\t\t$slug = get_post_format();";
        refusals.put("a backtick in a callback body", new String[] {slug, "\t\t$slug = `x`;", "'`x`"});
        refusals.put("an attribute in a callback body", new String[] {slug, "\t\t#[Attr]\n" + slug, "'#[Attr]"});
        refusals.put("a closing tag in a callback body", new String[] {slug, "\t\t?>x<?php\n" + slug, "'?>x<?php"});
        refusals.put(
                "a closing tag in a line comment of a callback body",
                new String[] {slug, "\t\t// a ?> b\n" + slug, "a closing tag inside a line comment"});
        refusals.put("no open tag", new String[] {"<?php\n/**", "<?hh\n/**", "does not open with <?php"});
        refusals.put("another theme support", new String[] {
            "add_theme_support( 'post-formats', array( 'aside', 'video' ) )",
            "add_theme_support( 'html5', array( 'script' ) )",
            "'html5'"
        });
        refusals.put(
                "keyed post formats",
                new String[] {"array( 'aside', 'video' )", "array( 'a' => 'aside' )", "not a list of texts"});
        refusals.put(
                "a second support argument",
                new String[] {"array( 'aside', 'video' ) )", "array( 'aside', 'video' ), 'x' )", "expected )"});
        // the theme's files are not needed to refuse these, so the declaration alone refuses them as well
        Set<String> needFiles = Set.of("a style file the theme lacks", "an editor style the theme lacks");
        for (Map.Entry<String, String[]> refusal : refusals.entrySet()) {
            String[] change = refusal.getValue();
            assertThat(CraftedArchive.THEME_FUNCTIONS).as(refusal.getKey()).contains(change[0]);
            Map<String, String> entries = CraftedArchive.themeEntries();
            String key = CraftedArchive.THEME + "functions.php";
            entries.put(key, CraftedArchive.THEME_FUNCTIONS.replace(change[0], change[1]));
            Path zip = CraftedArchive.write(Files.createTempFile(dir, "f", ".zip"), entries);
            Path out = dir.resolve("refused");
            Path sums = dir.resolve("refused-sums");
            assertThatThrownBy(() ->
                            CoreAssetExtraction.writeDefaultThemeSums(zip, sha256(Files.readAllBytes(zip)), sums, out))
                    .as(refusal.getKey())
                    .isInstanceOf(IOException.class)
                    .hasMessageContaining(key)
                    .hasMessageContaining(change[2]);
            assertThat(out).as(refusal.getKey()).doesNotExist();
            assertThat(sums).as(refusal.getKey()).doesNotExist();
            if (!needFiles.contains(refusal.getKey())) {
                assertThatThrownBy(() -> CoreAssetExtraction.defaultThemeDeclaration(entries.get(key)))
                        .as(refusal.getKey())
                        .isInstanceOf(IOException.class)
                        .hasMessageContaining(key)
                        .hasMessageContaining(change[2]);
            }
        }
        Map<String, String> none = CraftedArchive.themeEntries();
        none.remove(CraftedArchive.THEME + "functions.php");
        Path zip = CraftedArchive.write(dir.resolve("none.zip"), none);
        assertThatThrownBy(() -> CoreAssetExtraction.writeDefaultThemeSums(
                        zip, sha256(Files.readAllBytes(zip)), dir.resolve("s"), dir.resolve("none")))
                .isInstanceOf(IOException.class)
                .hasMessageContaining(CraftedArchive.THEME + "functions.php");
        assertThat(dir.resolve("none")).doesNotExist();
    }

    /**
     * A crafted default theme outside the shape the conversion knows stops it, naming the file and the token, with
     * nothing written.
     */
    @Test
    void defaultThemeOutsideTheShapeStops() throws Exception {
        String a = "patterns/a.php";
        String b = "patterns/b.php";
        String print = "esc_html_e( 'Plain text', 'twentytwentyfive' );";
        String between = "<!-- /wp:image -->\n<!-- wp:image {\"id\":1} -->";
        Map<String, String[]> refusals = new LinkedHashMap<>();
        refusals.put("a variable", new String[] {a, print, "echo $x;", "'$x'"});
        refusals.put("a condition", new String[] {a, print, "if ( true ) { echo 'x'; }", "'if'"});
        refusals.put(
                "a call outside the set", new String[] {a, print, "echo do_shortcode( '[x]' );", "'do_shortcode'"});
        refusals.put(
                "a header holding -->", new String[] {a, " * Categories: text", " * Categories: a --> b", "'-->'"});
        refusals.put("a header holding --!>", new String[] {a, " * Categories: text", " * Categories: --!>", "'--!>'"});
        refusals.put("a header holding !}", new String[] {b, " * Title: B", " * Title: B !} x", "'!}'"});
        refusals.put("a header holding {!", new String[] {b, " * Title: B", " * Title: B {! x", "'{!'"});
        refusals.put("a header opening with >", new String[] {a, "/**\n", "/**>\n", "opens with '>'"});
        refusals.put("a header opening with ->", new String[] {a, "/**\n", "/**->\n", "opens with '->'"});
        refusals.put("no white space after the open tag", new String[] {a, "<?php\n/**", "<?php/**", "/** header"});
        refusals.put(
                "a header ending past 8 KiB",
                new String[] {a, " * Categories: text", " * Description: " + "x".repeat(8200), "8192 bytes"});
        refusals.put("no header first", new String[] {a, "<?php\n/**", "<?php\necho 'x';\n/**", "/** header"});
        refusals.put("{site.name} in a token file", new String[] {
            b, between, "<!-- /wp:image -->\n<p>{site.name}</p>\n<!-- wp:image {\"id\":1} -->", "'{site.name}'"
        });
        refusals.put("{config:x} in a token file", new String[] {
            b, between, "<!-- /wp:image -->\n<p>{config:x}</p>\n<!-- wp:image {\"id\":1} -->", "'{config:x}'"
        });
        refusals.put("an include in a token file", new String[] {
            b, between, "<!-- /wp:image -->\n{#include x /}\n<!-- wp:image {\"id\":1} -->", "'{#include x /}'"
        });
        refusals.put("a pattern returning an array", new String[] {
            "patterns/c.php", null, "<?php\n/**\n * Title: C\n */\nreturn array( 'title' => 'C' );\n", "returns a value"
        });
        refusals.put("a root file", new String[] {"extra.php", null, "<?php\n", "which is not a file or folder"});
        refusals.put("a root folder", new String[] {"inc/x.php", null, "<?php\n", "which is not a file or folder"});
        refusals.put("a root folder entry", new String[] {"inc/", null, "", "which is not a file or folder"});
        refusals.put(
                "a patterns sub-folder",
                new String[] {"patterns/sub/x.php", null, CraftedArchive.THEME_A, "not a file"});
        refusals.put(
                "a pattern name that is not plain",
                new String[] {"patterns/X.php", null, CraftedArchive.THEME_A, "not a file"});
        refusals.put("a pattern that is not PHP", new String[] {"patterns/a.html", null, "<p>x</p>", "not a file"});
        for (Map.Entry<String, String[]> refusal : refusals.entrySet()) {
            String[] change = refusal.getValue();
            Map<String, String> entries = CraftedArchive.themeEntries();
            String key = CraftedArchive.THEME + change[0];
            if (change[1] == null) {
                assertThat(entries).as(refusal.getKey()).doesNotContainKey(key);
                entries.put(key, change[2]);
            } else {
                String original = entries.get(key);
                assertThat(original).as(refusal.getKey()).contains(change[1]);
                entries.put(key, original.replace(change[1], change[2]));
            }
            Path zip = CraftedArchive.write(Files.createTempFile(dir, "t", ".zip"), entries);
            Path out = dir.resolve("refused");
            Path sums = dir.resolve("refused-sums");
            assertThatThrownBy(() ->
                            CoreAssetExtraction.writeDefaultThemeSums(zip, sha256(Files.readAllBytes(zip)), sums, out))
                    .as(refusal.getKey())
                    .isInstanceOf(IOException.class)
                    .hasMessageContaining(key)
                    .hasMessageContaining(change[3]);
            assertThat(out).as(refusal.getKey()).doesNotExist();
            assertThat(sums).as(refusal.getKey()).doesNotExist();
        }

        Path zip = CraftedArchive.write(dir.resolve("t.zip"), CraftedArchive.themeEntries());
        String sum = sha256(Files.readAllBytes(zip));
        Path sums = dir.resolve("theme.sha256");
        CoreAssetExtraction.writeDefaultThemeSums(zip, sum, sums, dir.resolve("first"));
        Path out = dir.resolve("out");
        assertThatThrownBy(() -> CoreAssetExtraction.convertDefaultTheme(zip, "0".repeat(64), sums, out))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("SHA-256 mismatch");
        Map<String, String> changed = CraftedArchive.themeEntries();
        changed.put(CraftedArchive.THEME + "patterns/a.php", CraftedArchive.THEME_A.replace("Plain", "Other"));
        Path other = CraftedArchive.write(dir.resolve("other.zip"), changed);
        assertThatThrownBy(() ->
                        CoreAssetExtraction.convertDefaultTheme(other, sha256(Files.readAllBytes(other)), sums, out))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("changed patterns/a.html");
        // an entry name twice: the second of two same-length names is renamed to the first in the archive's bytes
        Map<String, String> twice = CraftedArchive.themeEntries();
        twice.put(CraftedArchive.THEME + "styles/z.json", "{}\n");
        Path twiceZip = CraftedArchive.write(dir.resolve("twice.zip"), twice);
        byte[] raw = Files.readAllBytes(twiceZip);
        byte[] from = (CraftedArchive.THEME + "styles/z.json").getBytes(StandardCharsets.UTF_8);
        byte[] to = (CraftedArchive.THEME + "styles/a.json").getBytes(StandardCharsets.UTF_8);
        int renamed = 0;
        for (int i = 0; i + from.length <= raw.length; i++) {
            if (Arrays.equals(raw, i, i + from.length, from, 0, from.length)) {
                System.arraycopy(to, 0, raw, i, to.length);
                renamed++;
            }
        }
        assertThat(renamed).as("local and central names").isEqualTo(2);
        Files.write(twiceZip, raw);
        assertThatThrownBy(
                        () -> CoreAssetExtraction.writeDefaultThemeSums(twiceZip, sha256(raw), dir.resolve("s"), out))
                .isInstanceOf(IOException.class)
                .hasMessageContaining(CraftedArchive.THEME + "styles/a.json twice");
        Map<String, String> noStyle = CraftedArchive.themeEntries();
        noStyle.remove(CraftedArchive.THEME + "style.css");
        Path unstyled = CraftedArchive.write(dir.resolve("unstyled.zip"), noStyle);
        assertThatThrownBy(() -> CoreAssetExtraction.writeDefaultThemeSums(
                        unstyled, sha256(Files.readAllBytes(unstyled)), dir.resolve("s"), out))
                .isInstanceOf(IOException.class)
                .hasMessageContaining(CraftedArchive.THEME + "style.css");
        assertThat(out).doesNotExist();
    }

    /**
     * A crafted default theme of 5,000 pattern files converts within its bound, and so does one with a pattern of
     * 4 MiB; one whose 4 MiB pattern never ends its header comment stops within it.
     */
    @Test
    void defaultThemeConversionIsBounded() throws Exception {
        Map<String, String> many = CraftedArchive.themeEntries();
        for (int i = 0; i < 5000; i++) {
            many.put(
                    CraftedArchive.THEME + "patterns/p-" + i + ".php", CraftedArchive.THEME_A.replace("/a", "/p-" + i));
        }
        Path manyZip = CraftedArchive.write(dir.resolve("many.zip"), many);
        Path manyOut = dir.resolve("many");
        assertTimeoutPreemptively(
                Duration.ofSeconds(MANY_PATTERNS_BOUND_SECONDS),
                () -> CoreAssetExtraction.writeDefaultThemeSums(
                        manyZip, sha256(Files.readAllBytes(manyZip)), dir.resolve("many.sha256"), manyOut));
        try (Stream<Path> files = Files.list(manyOut.resolve(CoreAssetExtraction.DEFAULT_THEME_ROOT + "/patterns"))) {
            assertThat(files).hasSize(5002);
        }

        String unit = "<!-- wp:paragraph -->\n<p>x</p>\n<!-- /wp:paragraph -->\n";
        String body = unit.repeat((4 << 20) / unit.length() + 1);
        Map<String, String> large = CraftedArchive.themeEntries();
        large.put(CraftedArchive.THEME + "patterns/a.php", CraftedArchive.THEME_A + body);
        Path largeZip = CraftedArchive.write(dir.resolve("large.zip"), large);
        Path largeOut = dir.resolve("large");
        assertTimeoutPreemptively(
                Duration.ofSeconds(LARGE_PATTERN_BOUND_SECONDS),
                () -> CoreAssetExtraction.writeDefaultThemeSums(
                        largeZip, sha256(Files.readAllBytes(largeZip)), dir.resolve("large.sha256"), largeOut));
        assertThat(Files.size(largeOut.resolve(CoreAssetExtraction.DEFAULT_THEME_ROOT + "/patterns/a.html")))
                .isGreaterThan(4L << 20);

        Map<String, String> open = CraftedArchive.themeEntries();
        open.put(CraftedArchive.THEME + "patterns/a.php", "<?php\n/**\n * Title: A\n" + body);
        Path openZip = CraftedArchive.write(dir.resolve("open.zip"), open);
        assertTimeoutPreemptively(
                Duration.ofSeconds(LARGE_PATTERN_BOUND_SECONDS),
                () -> assertThatThrownBy(() -> CoreAssetExtraction.writeDefaultThemeSums(
                                openZip, sha256(Files.readAllBytes(openZip)), dir.resolve("open.sha256"), dir))
                        .isInstanceOf(IOException.class)
                        .hasMessageContaining("8192 bytes"));
    }

    private static List<String> sumLines(Path sums) throws IOException {
        return Files.readAllLines(sums).stream()
                .filter(line -> !line.startsWith("#"))
                .toList();
    }

    private static List<String> relativeFiles(Path root) throws IOException {
        try (Stream<Path> walk = Files.walk(root)) {
            return walk.filter(Files::isRegularFile)
                    .map(path -> root.relativize(path).toString())
                    .sorted()
                    .toList();
        }
    }

    private static List<String> keys(JsonNode object) {
        List<String> keys = new ArrayList<>();
        object.fieldNames().forEachRemaining(keys::add);
        return keys;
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
