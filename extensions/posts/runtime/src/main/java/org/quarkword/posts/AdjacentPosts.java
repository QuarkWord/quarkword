package org.quarkword.posts;

import java.util.List;
import java.util.Optional;
import org.quarkword.core.TermId;

/**
 * WordPress's {@code get_adjacent_post}: the post before or after a post among the posts of its type, as the post
 * navigation links show them.
 */
public interface AdjacentPosts {

    /**
     * The post nearest to {@code post} among the posts of its type, before it when {@code previous}, after it
     * otherwise: by post date, a post with the same date counting as before when its id is lower. Candidates are
     * published, or of a private status when the viewer may read them (every private post with the type's {@code
     * read_private_posts}, else the viewer's own; none for a visitor who is not logged in); password-protected posts
     * count as WordPress shows them. A post that has any of {@code excludedTerms}, in any taxonomy, is skipped. With
     * {@code inSameTerm} a candidate must share one of {@code post}'s terms of {@code taxonomy} that is not excluded,
     * and there is none when {@code post} has no such term or its type is not in the taxonomy. There is none for an
     * unregistered {@code taxonomy}, even when {@code inSameTerm} is false.
     */
    Optional<PostSnapshot> adjacent(
            PostSnapshot post, boolean previous, boolean inSameTerm, List<TermId> excludedTerms, String taxonomy);
}
