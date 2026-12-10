package org.quarkword.front.runtime;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.posts.PostSnapshot;

/**
 * The password form as the blocks-render module writes it for the request (left out of an application without that
 * module): the markup of the active theme, with the stylesheet a block theme's form queues. The invalid-password notice
 * follows the front end's main-query view, whose rule is the one the front end decides {@code invalid} by.
 */
@ApplicationScoped
public class BlocksRenderPasswordForm implements FallbackPasswordForm {

    @Inject
    RenderChains chains;

    @Override
    public String html(PostSnapshot post, boolean invalid) {
        return chains.passwordForm(post);
    }
}
