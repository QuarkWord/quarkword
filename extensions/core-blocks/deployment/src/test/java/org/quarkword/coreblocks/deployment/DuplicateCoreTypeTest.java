package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeProvider;

/** An application that registers its own type under a core type's name stops at start-up, as for any type. */
class DuplicateCoreTypeTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(OwnParagraph.class)
            .assertException(failure -> assertThat(Failures.messages(failure))
                    .contains("QuarkWord: the block type core/paragraph is registered more than once"));

    @ApplicationScoped
    public static class OwnParagraph implements BlockTypeProvider {

        @Override
        public List<BlockType> blockTypes() {
            return List.of(BlockType.builder("core/paragraph").build());
        }
    }

    @Test
    void startUpFails() {
        // assertException above checks the failure
    }
}
