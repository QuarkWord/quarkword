package org.quarkword.it.coreblocks;

import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import org.quarkword.posts.MetaKeyDefinition;
import org.quarkword.posts.MetaKeyProvider;
import org.quarkword.posts.PostTypes;

/**
 * Test scaffolding, not part of any API: registers the post meta key {@value #KEY} for every post type, single, a
 * string and shown in REST, so that the application's bound paragraph can read it through {@code core/post-meta}. Its
 * name is none of the render comparison's fixture keys, which the test application registers too.
 */
@ApplicationScoped
public class ItBoundMetaKeys implements MetaKeyProvider {

    /** The key the bound paragraph reads. */
    static final String KEY = "qw_it_every";

    @Override
    public List<MetaKeyDefinition> metaKeys(PostTypes types) {
        return List.of(MetaKeyDefinition.builder(KEY)
                .subtype("")
                .type("string")
                .single()
                .showInRest()
                .build());
    }
}
