package org.quarkword.it.coreblocks;

import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import org.quarkword.posts.MetaKeyDefinition;
import org.quarkword.posts.MetaKeyProvider;
import org.quarkword.posts.PostTypes;
import org.quarkword.testing.wprenderparity.RenderFixtures;

/**
 * Test scaffolding, not part of any API: registers the render comparison's {@code base} fixture post meta keys, each
 * with only its subtype, type, single flag, REST flag and default, as the WordPress side's must-use plugin registers
 * them with {@code register_meta}. The meta registry reads its providers once, when the application starts, so the
 * keys are those of the {@code base} fixtures for every test of the application. The singular comparison has them
 * too, on this side only (its fixtures register none on WordPress's side), so its cases must not bind them; cases that
 * bind post meta belong to the {@code base} comparison.
 */
@ApplicationScoped
public class ItParityMetaKeys implements MetaKeyProvider {

    @Override
    public List<MetaKeyDefinition> metaKeys(PostTypes types) {
        return RenderFixtures.load(ItParityPatterns.FIXTURES).metaKeys().stream()
                .map(ItParityMetaKeys::definition)
                .toList();
    }

    private static MetaKeyDefinition definition(RenderFixtures.MetaKey key) {
        MetaKeyDefinition.Builder builder =
                MetaKeyDefinition.builder(key.key()).subtype(key.subtype()).type(key.type());
        if (key.single()) {
            builder.single();
        }
        if (key.showInRest()) {
            builder.showInRest();
        }
        key.defaultValue().ifPresent(builder::defaultValue);
        return builder.build();
    }
}
