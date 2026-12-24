package org.quarkword.theme.qute;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The names the Qute API gives a theme file: the roots each kind of file may print and the members of each root.
 *
 * <ul>
 *   <li>The document shell ({@code qute/document.html}) prints the page: {@code site}, {@code request}, {@code posts},
 *       {@code post}, and the page's parts {@code head} ({@code wp_head()}), {@code footer} ({@code wp_footer()}),
 *       {@code bodyClass} (the body classes), {@code bodyOpen} ({@code wp_body_open()}), {@code lang}
 *       ({@code language_attributes()}), {@code charset} ({@code bloginfo('charset')}) and {@code body} (the page's
 *       template).
 *   <li>A template ({@code qute/*.html}) prints {@code site}, {@code request}, {@code posts} and {@code post}.
 *   <li>A pattern ({@code *.qute.html}) prints {@code site}.
 * </ul>
 *
 * The section {@code {#loop}...{#else}...{/loop}} prints the main query's posts, each as {@code post}, or its
 * {@code {#else}} block when there is none; a {@code {#loop}} inside a {@code {#loop}} prints nothing.
 *
 * Nothing else is reachable from a theme file but the {@code blocks:} and {@code theme:} namespaces.
 */
public final class ThemeQuteApi {

    private ThemeQuteApi() {}

    /** The roots a document shell may print. */
    public static final Set<String> SHELL_ROOTS = Set.of(
            "site", "request", "posts", "post", "head", "footer", "bodyClass", "bodyOpen", "lang", "charset", "body");

    /** The roots a template may print. */
    public static final Set<String> TEMPLATE_ROOTS = Set.of("site", "request", "posts", "post");

    /** The roots a pattern may print. */
    public static final Set<String> PATTERN_ROOTS = Set.of("site");

    /** The members of {@link SiteApi}, in the order the README lists them. */
    public static final List<String> SITE_MEMBERS =
            List.of("name", "description", "url", "customLogo", "headerImage", "charset", "language");

    /** The members of {@link RequestApi}, in the order the README lists them. */
    public static final List<String> REQUEST_MEMBERS = List.of(
            "singular",
            "single",
            "page",
            "attachment",
            "home",
            "frontPage",
            "archive",
            "category",
            "tag",
            "tax",
            "author",
            "date",
            "search",
            "notFound",
            "paged",
            "pageNumber",
            "searchQuery",
            "searchText");

    /** The members of {@link PostsApi}, in the order the README lists them. */
    public static final List<String> POSTS_MEMBERS = List.of("empty", "size", "found", "maxPages");

    /**
     * The members of {@link PostApi}, in the order the README lists them; {@code terms} takes one parameter, the
     * taxonomy, and gives a list of {@link TermApi}.
     */
    public static final List<String> POST_MEMBERS = List.of(
            "title",
            "titleAttribute",
            "permalink",
            "content",
            "excerpt",
            "classes",
            "thumbnail",
            "id",
            "type",
            "slug",
            "author",
            "terms");

    /** The members of {@link TermApi}. */
    public static final List<String> TERM_MEMBERS = List.of("name", "slug", "link");

    /** The members of {@link AuthorApi}. */
    public static final List<String> AUTHOR_MEMBERS = List.of("name", "link");

    /** The section that prints the main query's posts, each as the root {@code post}: {@code {#loop}...{/loop}}. */
    public static final String LOOP = "loop";

    /**
     * Each root's members, by root name: what a file may print after the root and a dot. A root whose value is
     * printed whole ({@code head}, {@code body}, ...) has none. {@code post.author} has {@link #AUTHOR_MEMBERS} and
     * each term of {@code post.terms(taxonomy)} has {@link #TERM_MEMBERS}.
     */
    public static final Map<String, List<String>> MEMBERS = members();

    private static Map<String, List<String>> members() {
        Map<String, List<String>> members = new LinkedHashMap<>();
        members.put("site", SITE_MEMBERS);
        members.put("request", REQUEST_MEMBERS);
        members.put("posts", POSTS_MEMBERS);
        members.put("post", POST_MEMBERS);
        for (String whole : List.of("head", "footer", "bodyClass", "bodyOpen", "lang", "charset", "body")) {
            members.put(whole, List.of());
        }
        return Collections.unmodifiableMap(members);
    }
}
