package org.quarkword.testing.wpcoreblocks.build;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;

/** The fail-closed PHP literal reader: its grammar, and huge and hostile sources within bounds. */
class PhpLiteralReaderTest {

    private static final Duration LIMIT = Duration.ofSeconds(10);
    private static final String GUARD = "<?php\nif ( ! defined( 'ABSPATH' ) ) { die( 'x' ); }\n";

    /** Runs {@code work} under the time limit and bounds what it allocates on its own thread. */
    private static <T> T bounded(String label, long size, Callable<T> work) {
        return assertTimeoutPreemptively(LIMIT, () -> {
            var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
            long before = threads.getCurrentThreadAllocatedBytes();
            T result = work.call();
            long allocated = threads.getCurrentThreadAllocatedBytes() - before;
            assertThat(allocated)
                    .as("bytes allocated for %s (%d chars)", label, size)
                    .isLessThan(200L * size + 10_000_000L);
            return result;
        });
    }

    private static Object manifest(String body) throws IOException {
        return CoreAssetExtraction.Php.iconManifest("m.php", GUARD + "return " + body + ";\n");
    }

    @Test
    void readsStringsArraysAndTranslations() throws IOException {
        assertThat(manifest("array( 'a' => 'b', 'c' => array( 'x', 'y', ), 'd' => _x( 'T', 'ctx' ), 'e' => array() )"))
                .isEqualTo(Map.of("a", "b", "c", List.of("x", "y"), "d", "T", "e", List.of()));
        assertThat(manifest("array( 'q' => 'it\\'s \\\\ \\n \\x' )")).isEqualTo(Map.of("q", "it's \\ \\n \\x"));
        assertThat(manifest("array /* c */ ( // c\n 'a' /** doc */ => 'b' )")).isEqualTo(Map.of("a", "b"));
    }

    @Test
    void refusesEverythingElse() {
        for (String body : new String[] {
            "array( 'a' => \"b\" )",
            "array( 'a' => 'b' . 'c' )",
            "array( 'a' => __( 'b' ) )",
            "array( 'a' => 1 )",
            "array( 'a' => true )",
            "array( '1' => 'b' )",
            "array( 'a' => 'b', 'a' => 'c' )",
            "array( 'a', 'b' => 'c' )",
            "array( 'b' => 'c', 'a' )",
            "array( _x( 'k', 'c' ) => 'v' )",
            "[ 'a' ]",
            "array( 'a' # comment\n )",
            "array( 'a' 'b' )",
            "array( 'a' => 'b'",
            "array( 'a' => 'b ",
            "array( /* open "
        }) {
            assertThatThrownBy(() -> manifest(body))
                    .as(body)
                    .isInstanceOf(IOException.class)
                    .hasMessageStartingWith("m.php: ")
                    .hasMessageContaining(" at offset ");
        }
        assertThatThrownBy(() -> CoreAssetExtraction.Php.iconManifest("m.php", "<?php return array();"))
                .isInstanceOf(IOException.class);
        assertThatThrownBy(() -> CoreAssetExtraction.Php.iconManifest("m.php", GUARD + "return array(); echo 1;"))
                .isInstanceOf(IOException.class);
    }

    @Test
    void anchorsMustBeThereOnce() {
        String services = "function block_core_social_link_services( $a ) { $services_data = array(); }";
        assertThatThrownBy(() -> CoreAssetExtraction.Php.socialServices("s.php", services + services))
                .hasMessageContaining("more than once");
        assertThatThrownBy(() -> CoreAssetExtraction.Php.socialServices("s.php", "<?php"))
                .hasMessageContaining("is missing");
        assertThatThrownBy(() -> CoreAssetExtraction.Php.socialServices(
                        "s.php", "function block_core_social_link_services() { $other = array(); }"))
                .hasMessageContaining("no $services_data");
    }

    @Test
    void playlistTextDropsOneNewlineAfterEachClosingTag() throws IOException {
        String head = "function wp_underscore_playlist_templates() {\n\t?>";
        assertThat(CoreAssetExtraction.Php.playlistTemplates("p.php", head + "\nA\n\n<?php }"))
                .isEqualTo("A\n\n");
        assertThat(CoreAssetExtraction.Php.playlistTemplates("p.php", head + "\r\nA\r\n<?php\n}"))
                .isEqualTo("A\r\n");
        assertThat(CoreAssetExtraction.Php.playlistTemplates("p.php", head + "\rA<?php }"))
                .isEqualTo("A");
        assertThat(CoreAssetExtraction.Php.playlistTemplates(
                        "p.php", head + "[<?php printf( _x( '%s%%', 'c' ), 'v' ) ?>\n\n]<?php }"))
                .isEqualTo("[v%\n]");
    }

    @Test
    void playlistRefusesOtherPhp() {
        String head = "function wp_underscore_playlist_templates() {\n\t?>\n";
        for (String rest : new String[] {
            "A<?= 'x' ?>B<?php }",
            "A<? echo 1; ?>B<?php }",
            "A<?php echo 'x'; ?>B<?php }",
            "A<?php printf( _x( '%d', 'c' ), 'v' ); ?>B<?php }",
            "A<?php printf( _x( '%s %s', 'c' ), 'v' ); ?>B<?php }",
            "A<?php printf( _x( 'x', 'c' ), 'v' ); ?>B<?php }",
            "A<?php // ?> \n }",
            "A no end"
        }) {
            assertThatThrownBy(() -> CoreAssetExtraction.Php.playlistTemplates("p.php", head + rest))
                    .as(rest)
                    .isInstanceOf(IOException.class)
                    .hasMessageStartingWith("p.php: ");
        }
        assertThatThrownBy(() -> CoreAssetExtraction.Php.playlistTemplates(
                        "p.php", "function wp_underscore_playlist_templates() { echo 1; ?>A<?php }"))
                .isInstanceOf(IOException.class);
    }

    @Test
    void deepNestingFailsWithoutOverflowingTheStack() {
        String deep = "array(".repeat(200_000);
        assertThatThrownBy(() -> bounded("deep", deep.length(), () -> manifest(deep)))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("nested deeper than " + CoreAssetExtraction.MAX_DEPTH);
        String allowed = "array(".repeat(CoreAssetExtraction.MAX_DEPTH) + ")".repeat(CoreAssetExtraction.MAX_DEPTH);
        assertThat(bounded("allowed", allowed.length(), () -> manifest(allowed)))
                .isInstanceOf(List.class);
    }

    @Test
    void hugeStringsCommentsAndArrays() {
        String text = "x".repeat(4_000_000);
        Object big = bounded("string", text.length(), () -> manifest("array( 'k' => '" + text + "' )"));
        assertThat(((Map<?, ?>) big).get("k")).isEqualTo(text);
        String comments = "/* c */ // d\n".repeat(200_000);
        String withComments = "array(" + comments + "'k' => 'v'" + comments + ")";
        assertThat(bounded("comments", withComments.length(), () -> manifest(withComments)))
                .isEqualTo(Map.of("k", "v"));
        String many = "array(" + "'v',".repeat(500_000) + ")";
        assertThat((List<?>) bounded("many", many.length(), () -> manifest(many)))
                .hasSize(500_000);
        String backslashes = "\\\\".repeat(1_000_000);
        assertThat(bounded(
                        "backslashes", backslashes.length(), () -> manifest("array( 'k' => '" + backslashes + "' )")))
                .isEqualTo(Map.of("k", "\\".repeat(1_000_000)));
        String open = "/*" + " ".repeat(2_000_000);
        assertThatThrownBy(() -> bounded("open comment", open.length(), () -> manifest(open)))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("unterminated comment");
        String inline = "function wp_underscore_playlist_templates() {?>"
                + "<b>{{ x }}</b>\n".repeat(200_000)
                + "<?php printf( _x( '%s', 'c' ), 'v' ) ?>".repeat(10_000) + "<?php }";
        assertThat(bounded("inline", inline.length(), () -> CoreAssetExtraction.Php.playlistTemplates("p.php", inline)))
                .hasSize(200_000 * 15 + 10_000);
    }

    @Test
    void mutatedSourcesOnlyEverFailWithTheFileAndOffset() {
        String source = GUARD
                + "return array( 'a' => array( 'label' => _x( 'A\\'s', 'c' ), 'filePath' => 'a.svg' ), // x\n"
                + " 'b' => array( 'label' => 'B', /* y */ 'filePath' => 'b.svg', ), );\n";
        String alphabet = "'\\()=>,;/*_x\n arrayreturn?<";
        SplittableRandom random = new SplittableRandom(20261207L);
        int parsed = 0;
        for (int i = 0; i < 20_000; i++) {
            StringBuilder mutated = new StringBuilder(source);
            int edits = 1 + random.nextInt(3);
            for (int e = 0; e < edits; e++) {
                int at = random.nextInt(mutated.length());
                switch (random.nextInt(3)) {
                    case 0 -> mutated.deleteCharAt(at);
                    case 1 -> mutated.insert(at, alphabet.charAt(random.nextInt(alphabet.length())));
                    default -> mutated.setCharAt(at, alphabet.charAt(random.nextInt(alphabet.length())));
                }
            }
            try {
                CoreAssetExtraction.Php.iconManifest("m.php", mutated.toString());
                parsed++;
            } catch (IOException e) {
                assertThat(e.getMessage()).startsWith("m.php: ").contains(" at offset ");
            }
        }
        for (int cut = 0; cut <= source.lastIndexOf(';'); cut++) {
            String truncated = source.substring(0, cut);
            assertThatThrownBy(() -> CoreAssetExtraction.Php.iconManifest("m.php", truncated))
                    .isInstanceOf(IOException.class);
        }
        assertThat(parsed).isPositive();
    }
}
