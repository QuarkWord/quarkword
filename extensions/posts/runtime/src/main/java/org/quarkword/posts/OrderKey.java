package org.quarkword.posts;

/**
 * What a query orders by: WordPress's orderby keys. Keys are applied in the order given, then the id breaks ties in the
 * first key's direction. {@code DATE} is the post date (the modification date while a draft's date floats), {@code
 * TITLE} ignores case, and {@code AUTHOR} and {@code PARENT} count a missing one as 0. {@code POST_IN} orders by
 * position in the post-in list and {@code NAME_IN} by position in the name-in list (their direction is ignored); each
 * is skipped without its list. {@code PARENT_IN} orders by the position of the post's parent (0 for a top-level post)
 * in {@link PostQuery#parentInOrder()}, in its direction, and is skipped without that list. {@code RAND} orders at
 * random and ignores its direction (WordPress's {@code RAND()}). {@code COMMENT_COUNT} orders by the comment count,
 * which is 0 for every post in this version, so it orders nothing: the next key decides, or the id in its direction
 * when it comes first. {@code RELEVANCE} ranks
 * search results when it comes first, and the keys given after it are then dropped; anywhere else, or without a
 * search, it is skipped. Its direction applies to the date and id that follow the rank, never to the rank itself. A
 * search with no key orders as a descending {@code RELEVANCE}. A search of excluded terms alone has no rank, so a
 * leading {@code RELEVANCE} then orders by date and id; WordPress fails to build that query and finds nothing.
 * {@code NONE} anywhere in the list orders nothing.
 *
 * <p>When every key is skipped the query orders newest first, as with no key at all. WordPress orders nothing then
 * when the keys come as a list, and newest first when they come as one string; QuarkWord picks newest first so that
 * paging stays stable.
 */
public enum OrderKey {
    DATE,
    MODIFIED,
    TITLE,
    NAME,
    AUTHOR,
    PARENT,
    TYPE,
    ID,
    MENU_ORDER,
    POST_IN,
    NAME_IN,
    RELEVANCE,
    NONE,
    RAND,
    COMMENT_COUNT,
    PARENT_IN
}
