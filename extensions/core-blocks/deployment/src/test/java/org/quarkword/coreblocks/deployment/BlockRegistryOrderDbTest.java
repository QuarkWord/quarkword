package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockTypeRegistry;

/**
 * The block type registry's order with each type's style handles, the order a classic theme's page prints the block
 * styles it queued late, on both databases: every registered type, as {@link BlockTypeRegistry#all()} holds them, with
 * its style handles, equals WordPress 7.1.3's registry after {@code init} (its types and their {@code style_handles},
 * in {@code block-registry-style-handles-7.1.3.txt}) without {@code core/post-comments}, the legacy block QuarkWord does
 * not register; so every style handle QuarkWord can queue keeps WordPress's relative order.
 */
class BlockRegistryOrderDbTest {

    static final String RESOURCE = "block-registry-style-handles-7.1.3.txt";

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            jar -> jar.addAsResource("org/quarkword/coreblocks/deployment/" + RESOURCE),
            BlockRegistryOrderDbTest.class);

    @Inject
    BlockTypeRegistry registry;

    @Test
    void typesAndStyleHandlesInWordPresssOrder() throws IOException {
        List<String> php;
        try (InputStream in = getClass().getResourceAsStream(RESOURCE)) {
            assertThat(in).isNotNull();
            php = new String(in.readAllBytes(), StandardCharsets.UTF_8)
                    .lines()
                    .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                    .toList();
        }
        assertThat(php).hasSize(115).doesNotContain("core/post-comments");
        List<String> registered = registry.all().stream()
                .map(type -> type.name() + " " + String.join(",", type.styleHandles()))
                .toList();
        assertThat(registered).containsExactlyElementsOf(php);
    }
}
