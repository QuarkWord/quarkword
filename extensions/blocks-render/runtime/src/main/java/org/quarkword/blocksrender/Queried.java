package org.quarkword.blocksrender;

import java.util.Objects;
import org.quarkword.core.TermId;
import org.quarkword.core.UserId;
import org.quarkword.posts.PostSnapshot;

/**
 * WordPress's queried object ({@code get_queried_object}) as the blocks read it: the post or page of a singular
 * request (or the page set as the posts page), the term of a category, tag or taxonomy archive (its id and taxonomy
 * only), the user of an author archive, or the post type of a post type archive.
 */
public sealed interface Queried {

    /** The post, page or attachment of a singular request, or the page configured as the posts page. */
    record Post(PostSnapshot post) implements Queried {
        public Post {
            Objects.requireNonNull(post, "post");
        }
    }

    /** The term of a category, tag or custom taxonomy archive. */
    record Term(TermId term, String taxonomy) implements Queried {
        public Term {
            Objects.requireNonNull(term, "term");
            Objects.requireNonNull(taxonomy, "taxonomy");
        }
    }

    /** The user of an author archive. */
    record Author(UserId user) implements Queried {
        public Author {
            Objects.requireNonNull(user, "user");
        }
    }

    /** The post type of a post type archive. */
    record PostType(String postType) implements Queried {
        public PostType {
            Objects.requireNonNull(postType, "postType");
        }
    }
}
