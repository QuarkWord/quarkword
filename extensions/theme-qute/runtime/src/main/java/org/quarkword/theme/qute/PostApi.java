package org.quarkword.theme.qute;

import io.quarkus.qute.RawString;
import java.util.List;

/**
 * The {@code post} root of the Qute API: inside {@code {#loop}} the loop's post; outside it WordPress's global post,
 * the post a singular page shows or the first post of a list page. On a page without posts every member prints what
 * its template tag prints with no global post: nothing, but the author's link.
 * A member that stands for a WordPress template tag gives that tag's output, escaped as WordPress escapes it there, as
 * markup Qute prints as it is; the other members are plain values, which Qute escapes. Each value is read when the
 * file prints it, for the viewer of the page, with the post set up as the loop's post.
 */
public interface PostApi {

    /** {@code the_title()}: the title through the title filters, with WordPress's protected or private prefix. */
    RawString title();

    /** {@code the_title_attribute()}: the same title with its tags stripped, attribute-escaped. */
    RawString titleAttribute();

    /** {@code the_permalink()}: the post's address, as {@code esc_url} writes it. */
    RawString permalink();

    /**
     * {@code the_content()}: the content page the main query shows through the content filters (a list page cuts it at
     * the more tag), or the password form while the post's password is required.
     */
    RawString content();

    /**
     * {@code the_excerpt()}: the excerpt through the excerpt filters, or WordPress's protected-post text while the
     * post's password is required.
     */
    RawString excerpt();

    /** The classes {@code post_class()} prints, joined by one space and attribute-escaped. */
    RawString classes();

    /** {@code the_post_thumbnail()}: the featured image at the {@code post-thumbnail} size; empty without one. */
    RawString thumbnail();

    /** {@code the_ID()}: the post's id; {@code null} (printed as nothing) without a post. */
    Long id();

    /** {@code get_post_type()}: the post's type, such as {@code post} or {@code page}. */
    String type();

    /** The post's slug ({@code post_name}). */
    String slug();

    /** The post's author. */
    AuthorApi author();

    /**
     * {@code get_the_terms(post, taxonomy)}: the post's terms of a public taxonomy, in WordPress's order (by name);
     * empty for a taxonomy that is not public or that the post has no term of.
     */
    List<TermApi> terms(String taxonomy);
}
