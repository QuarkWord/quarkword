package org.quarkword.theme.qute;

/**
 * The {@code posts} root of the Qute API: the main query of the page, as WordPress's main {@code WP_Query} counts it.
 * It is not a list a file can iterate: the main query's posts print through the {@code {#loop}} section, each as the
 * loop's {@code post}, as WordPress's {@code while ( have_posts() ) : the_post();} prints them.
 */
public interface PostsApi {

    /** {@code ! have_posts()} before the loop: whether the page shows no post. */
    boolean empty();

    /** {@code $wp_query->post_count}: the number of posts the page shows. */
    int size();

    /** {@code $wp_query->found_posts}: the number of posts the query found on all its pages. */
    long found();

    /** {@code $wp_query->max_num_pages}: the number of list pages. */
    long maxPages();
}
