package org.quarkword.front;

import org.quarkword.posts.PostSnapshot;

/**
 * Whether the current request may see a password-protected post: WordPress's {@code post_password_required(post)},
 * negated. The request's post-password cookie (named for the current site's network, as the {@code postpass} action
 * sets it) holds the hash of one password, so it unlocks every post whose password that is.
 */
public interface PostUnlocks {

    /**
     * True for a post without a password, and for a protected post whose password the current request's cookie
     * hashes. False for any other protected post, and for every protected post outside an active request (a job, a
     * start-up observer): there is no cookie there. Never throws for a missing request.
     */
    boolean unlocked(PostSnapshot post);
}
