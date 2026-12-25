package org.quarkword.coreblocks.runtime.blocks;

import jakarta.enterprise.context.ApplicationScoped;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;

/**
 * The comment blocks that write nothing, as WordPress writes them for a post closed to comments that has none:
 * QuarkWord stores no comments, and every post counts as closed (README D71), so each of these renders {@code ""},
 * whatever its attributes and saved content, standalone or inside a {@code core/comments}, with or without a post.
 *
 * <ul>
 *   <li>{@code core/comments} (the full tree, and its {@code legacy} form) and {@code core/comment-template} never
 *       render their inner blocks, as WordPress's types say; the others render them first and then write nothing,
 *       so an inner block still takes its ids, as in WordPress. What the inner blocks queued is taken back with the
 *       empty output, as for any block that writes nothing.
 *   <li>The comment's own blocks ({@code comment-author-name}, {@code comment-content}, {@code comment-date},
 *       {@code comment-edit-link}, {@code comment-reply-link}) have no comment to show.
 *   <li>{@code comments-title} has a count of {@code 0}; {@code post-comments-form} and {@code post-comments-link}
 *       write nothing for a closed post.
 *   <li>{@code comments-pagination-numbers} and {@code comments-pagination-next} have no comment page to link to, and
 *       {@code comments-pagination-previous} links back only from a comment page after the first, which the front end
 *       does not serve (front README D3): such a request answers 404 before anything renders.
 * </ul>
 *
 * {@code core/comments-pagination} itself writes its content when it has some ({@link CommentsPaginationRenderer}), and
 * {@code core/post-comments-count} writes {@code 0} ({@link PostCommentsCountRenderer}).
 */
public abstract class CommentBlocksRenderer implements BlockRenderer {

    private final String name;

    CommentBlocksRenderer(String name) {
        this.name = name;
    }

    @Override
    public String blockName() {
        return name;
    }

    @Override
    public String render(BlockRenderContext context) {
        return "";
    }

    /** {@code core/comments}: its inner blocks are not rendered. */
    @ApplicationScoped
    public static class Comments extends CommentBlocksRenderer {

        static final String NAME = "core/comments";

        public Comments() {
            super(NAME);
        }

        @Override
        public boolean skipInnerBlocks() {
            return true;
        }
    }

    /** {@code core/comment-template}: its inner blocks are not rendered. */
    @ApplicationScoped
    public static class CommentTemplate extends CommentBlocksRenderer {

        static final String NAME = "core/comment-template";

        public CommentTemplate() {
            super(NAME);
        }

        @Override
        public boolean skipInnerBlocks() {
            return true;
        }
    }

    /** {@code core/comments-title}. */
    @ApplicationScoped
    public static class CommentsTitle extends CommentBlocksRenderer {

        static final String NAME = "core/comments-title";

        public CommentsTitle() {
            super(NAME);
        }
    }

    /** {@code core/comments-pagination-previous}. */
    @ApplicationScoped
    public static class CommentsPaginationPrevious extends CommentBlocksRenderer {

        static final String NAME = "core/comments-pagination-previous";

        public CommentsPaginationPrevious() {
            super(NAME);
        }
    }

    /** {@code core/comments-pagination-next}. */
    @ApplicationScoped
    public static class CommentsPaginationNext extends CommentBlocksRenderer {

        static final String NAME = "core/comments-pagination-next";

        public CommentsPaginationNext() {
            super(NAME);
        }
    }

    /** {@code core/comments-pagination-numbers}. */
    @ApplicationScoped
    public static class CommentsPaginationNumbers extends CommentBlocksRenderer {

        static final String NAME = "core/comments-pagination-numbers";

        public CommentsPaginationNumbers() {
            super(NAME);
        }
    }

    /** {@code core/comment-author-name}. */
    @ApplicationScoped
    public static class CommentAuthorName extends CommentBlocksRenderer {

        static final String NAME = "core/comment-author-name";

        public CommentAuthorName() {
            super(NAME);
        }
    }

    /** {@code core/comment-content}. */
    @ApplicationScoped
    public static class CommentContent extends CommentBlocksRenderer {

        static final String NAME = "core/comment-content";

        public CommentContent() {
            super(NAME);
        }
    }

    /** {@code core/comment-date}. */
    @ApplicationScoped
    public static class CommentDate extends CommentBlocksRenderer {

        static final String NAME = "core/comment-date";

        public CommentDate() {
            super(NAME);
        }
    }

    /** {@code core/comment-edit-link}. */
    @ApplicationScoped
    public static class CommentEditLink extends CommentBlocksRenderer {

        static final String NAME = "core/comment-edit-link";

        public CommentEditLink() {
            super(NAME);
        }
    }

    /** {@code core/comment-reply-link}. */
    @ApplicationScoped
    public static class CommentReplyLink extends CommentBlocksRenderer {

        static final String NAME = "core/comment-reply-link";

        public CommentReplyLink() {
            super(NAME);
        }
    }

    /** {@code core/post-comments-form}. */
    @ApplicationScoped
    public static class PostCommentsForm extends CommentBlocksRenderer {

        static final String NAME = "core/post-comments-form";

        public PostCommentsForm() {
            super(NAME);
        }
    }

    /** {@code core/post-comments-link}. */
    @ApplicationScoped
    public static class PostCommentsLink extends CommentBlocksRenderer {

        static final String NAME = "core/post-comments-link";

        public PostCommentsLink() {
            super(NAME);
        }
    }
}
