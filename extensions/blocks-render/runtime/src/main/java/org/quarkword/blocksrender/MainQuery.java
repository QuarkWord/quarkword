package org.quarkword.blocksrender;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.quarkword.posts.PostSnapshot;

/**
 * WordPress's global main query as the blocks read it, once {@code wp()} has run for the request.
 *
 * @param posts the main query's posts, in order
 * @param found its {@code found_posts}
 * @param maxPages its {@code max_num_pages}
 * @param paged {@code get_query_var('paged')}: 0 when not set; up to PHP's largest integer (a page of 20 digits reads
 *     as {@code 9223372036854775807})
 * @param page {@code get_query_var('page')}: 0 when not set
 * @param conditionals the conditional tags that are true, by WordPress name ({@code is_home}, {@code is_front_page},
 *     {@code is_singular}, {@code is_single}, {@code is_page}, {@code is_attachment}, {@code is_archive},
 *     {@code is_category}, {@code is_tag}, {@code is_tax}, {@code is_author}, {@code is_date}, {@code is_year},
 *     {@code is_month}, {@code is_day}, {@code is_time}, {@code is_search}, {@code is_404}, {@code is_paged},
 *     {@code is_post_type_archive}, {@code is_preview})
 * @param queried {@code get_queried_object}; empty when the request queries none (the home, a search, a date, and
 *     a 404 other than a page path's or the posts page's)
 * @param queryVars the scalar query variables as {@code get_query_var} returns them after the query ran ({@code m},
 *     {@code year}, {@code monthnum}, {@code s}, {@code post_type}, {@code cpage}, …), with WordPress's write-backs
 *     ({@code category_name}, {@code tag_id}, {@code taxonomy} and {@code term}, {@code author} of an
 *     {@code author_name}, {@code post_type} {@code any} of a search)
 * @param globalPost the {@code $post} {@code wp()} leaves: the main query's first post (also on a 404 that found
 *     one), with a preview's changes
 * @param requestUri {@code $_SERVER['REQUEST_URI']}: the request's path and query as received, slashed as
 *     {@code wp_magic_quotes} leaves it
 * @param get {@code $_GET}: the query string's parameters, a value a {@code String} or, for {@code a[]=1} and
 *     {@code a[k]=1}, a {@code Map<String, Object>} of the same kind; every value slashed as {@code wp_magic_quotes}
 *     slashes it ({@code a'b} is {@code a\'b})
 */
public record MainQuery(
        List<PostSnapshot> posts,
        long found,
        int maxPages,
        long paged,
        int page,
        Set<String> conditionals,
        Optional<Queried> queried,
        Map<String, String> queryVars,
        Optional<PostSnapshot> globalPost,
        String requestUri,
        Map<String, Object> get) {

    public MainQuery {
        posts = List.copyOf(posts);
        conditionals = Set.copyOf(conditionals);
        Objects.requireNonNull(queried, "queried");
        queryVars = Collections.unmodifiableMap(new LinkedHashMap<>(queryVars));
        Objects.requireNonNull(globalPost, "globalPost");
        Objects.requireNonNull(requestUri, "requestUri");
        get = Collections.unmodifiableMap(new LinkedHashMap<>(get));
    }

    /** Whether the conditional tag {@code conditional} (a WordPress name such as {@code is_home}) is true. */
    public boolean is(String conditional) {
        return conditionals.contains(conditional);
    }

    /** {@code get_query_var(name)} for a scalar variable: empty when it is not set. */
    public Optional<String> queryVar(String name) {
        return Optional.ofNullable(queryVars.get(name));
    }
}
