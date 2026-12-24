package org.quarkword.theme.qute;

import io.quarkus.qute.RawString;

/**
 * The {@code request} root of the Qute API: what kind of page the request asks for, as WordPress's conditional tags
 * answer it ({@code is_singular()}, {@code is_404()}, ...), and its search text. Read from the request's main query.
 */
public interface RequestApi {

    /** {@code is_singular()}: a post, a page or an attachment. */
    boolean singular();

    /** {@code is_single()}: a post of any type but a page (an attachment included). */
    boolean single();

    /** {@code is_page()}: a page. */
    boolean page();

    /** {@code is_attachment()}: an attachment's page. */
    boolean attachment();

    /** {@code is_home()}: the list of the latest posts (the front page or the posts page). */
    boolean home();

    /** {@code is_front_page()}: the site's front page. */
    boolean frontPage();

    /** {@code is_archive()}: a term, author, date or post type archive. */
    boolean archive();

    /** {@code is_category()}: a category archive. */
    boolean category();

    /** {@code is_tag()}: a tag archive. */
    boolean tag();

    /** {@code is_tax()}: an archive of another taxonomy's term. */
    boolean tax();

    /** {@code is_author()}: an author archive. */
    boolean author();

    /** {@code is_date()}: a year, month or day archive. */
    boolean date();

    /** {@code is_search()}: a search. */
    boolean search();

    /** {@code is_404()}: nothing was found. */
    boolean notFound();

    /** {@code is_paged()}: a list page after the first. */
    boolean paged();

    /** The list page shown: {@code max(1, get_query_var('paged'))}. */
    int pageNumber();

    /** {@code get_search_query()}: the search text attribute-escaped, as markup Qute prints as it is. */
    RawString searchQuery();

    /** The search text as given, plain: Qute escapes it where it is printed. */
    String searchText();
}
