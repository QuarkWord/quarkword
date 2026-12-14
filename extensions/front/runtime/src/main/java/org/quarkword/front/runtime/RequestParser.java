package org.quarkword.front.runtime;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.quarkword.core.PostTypeDefinition;
import org.quarkword.core.TaxonomyDefinition;
import org.quarkword.front.QueryVars;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.taxonomy.PostFormats;

/**
 * WordPress's request parser: the request path below the site's home path is matched against the rewrite table (in
 * plain mode the path is ignored), the query string's public variables win over the rule's, a post type's query
 * variable also sets the type and the name, taxonomy values keep their pluses, a post format named by its slug alone
 * ({@code aside}) becomes its term's slug ({@code post-format-aside}), a non-queryable taxonomy (WordPress's menus
 * and link categories included, registered or not) or post type is dropped, numeric slugs are told apart from date archives, and a path no rule took is marked not found; a given
 * {@code error} counts only in plain mode. Only the query string is read: front-end requests are GET or HEAD.
 */
public final class RequestParser {

    private static final List<String> PAGE_TYPES = List.of("page", "attachment");
    private static final List<String> POST_TYPES = List.of("post", "attachment");
    private static final String INDEX = "index.php";
    private static final String ADMIN = "wp-admin";
    private static final String POST_FORMAT = "post_format";
    private static final String POST_FORMAT_PREFIX = "post-format-";

    /**
     * WordPress's built-in taxonomies that are not publicly queryable and that QuarkWord leaves to the modules that
     * use them (menus and link categories): WordPress always registers them, so a {@code taxonomy} naming one is
     * dropped as for any registered taxonomy that is not publicly queryable.
     */
    static final Set<String> WORDPRESS_PRIVATE_TAXONOMIES = Set.of("nav_menu", "link_category");

    /** The registered post types and taxonomies the public variables are read from. */
    public record Registries(List<PostTypeDefinition> postTypes, List<TaxonomyDefinition> taxonomies) {
        public Registries {
            postTypes = List.copyOf(postTypes);
            taxonomies = List.copyOf(taxonomies);
        }
    }

    private RequestParser() {}

    /**
     * The query variables of a request for {@code rawPath} (the request URI's path, percent-encoded as sent) with the
     * decoded {@code query} parameters (the last value of a repeated name counts), on a site whose {@code home} URL
     * has the path {@code homePath} (empty at the host root).
     */
    public static QueryVars parse(
            String rawPath,
            Map<String, List<String>> query,
            Structure structure,
            RewriteRules rules,
            Registries registries,
            PagePaths pages,
            String homePath) {
        Objects.requireNonNull(rawPath, "rawPath");
        Objects.requireNonNull(query, "query");
        Objects.requireNonNull(structure, "structure");
        Objects.requireNonNull(rules, "rules");
        Objects.requireNonNull(registries, "registries");
        Objects.requireNonNull(pages, "pages");
        Objects.requireNonNull(homePath, "homePath");
        PublicQueryVars publicVars = PublicQueryVars.of(registries.postTypes(), registries.taxonomies());

        Map<String, String> rewrite = Map.of();
        boolean notFound = false;
        if (!rules.isEmpty()) {
            String request = requestPath(rawPath, homePath);
            if (!request.isEmpty()) {
                Optional<RewriteRules.Match> match = rules.match(
                        request,
                        candidate -> !candidate.rule().pagenameCapture()
                                || !structure.verbosePageRules()
                                || pageAccepts(pages, candidate.vars().get("pagename")));
                if (match.isPresent()) {
                    rewrite = match.get().vars();
                } else if (!request.equals(ADMIN) && !request.startsWith(ADMIN + "/")) {
                    notFound = true;
                }
            }
        }

        Map<String, String> vars = new LinkedHashMap<>();
        Set<String> fromQuery = new LinkedHashSet<>();
        Set<String> fromRules = new LinkedHashSet<>();
        // with a rewrite table, WordPress reserves "error" for its own not-found mark and ignores a given one
        boolean errorReadable = rules.isEmpty();
        for (String name : publicVars.names()) {
            Optional<String> given = name.equals("error") && !errorReadable ? Optional.empty() : last(query.get(name));
            if (given.isPresent()) {
                vars.put(name, given.get());
                fromQuery.add(name);
            } else if (rewrite.containsKey(name)) {
                vars.put(name, rewrite.get(name));
                fromRules.add(name);
            }
        }

        // a type's variable expands only when its value is not empty as PHP counts it ("" and "0" are empty)
        for (String name : new ArrayList<>(vars.keySet())) {
            Optional<PostTypeDefinition> type = publicVars.postType(name);
            if (type.isPresent() && !phpEmpty(vars.get(name))) {
                vars.put("post_type", type.get().key());
                vars.put("name", vars.get(name));
                Set<String> source = fromQuery.contains(name) ? fromQuery : fromRules;
                source.add("post_type");
                source.add("name");
            }
        }

        for (String name : publicVars.taxonomyVars()) {
            if (vars.containsKey(name)) {
                vars.put(name, vars.get(name).replace(' ', '+'));
            }
        }
        String format = vars.get(POST_FORMAT);
        if (format != null && PostFormats.SLUGS.contains(format)) {
            // WordPress's request filter names a format by its slug alone: aside is the term post-format-aside
            vars.put(POST_FORMAT, POST_FORMAT_PREFIX + format);
        }
        String taxonomy = vars.get("taxonomy");
        if (taxonomy != null
                && ((publicVars.registeredTaxonomy(taxonomy) && !publicVars.publiclyQueryableTaxonomy(taxonomy))
                        || (!publicVars.registeredTaxonomy(taxonomy)
                                && WORDPRESS_PRIVATE_TAXONOMIES.contains(taxonomy)))) {
            vars.remove("taxonomy");
            vars.remove("term");
        }
        String postType = vars.get("post_type");
        if (postType != null && !publicVars.publiclyQueryableType(postType)) {
            vars.remove("post_type");
        }
        if (vars.containsKey(POST_FORMAT)) {
            // WordPress's request filter: a post_format variable, even empty, makes the types the format taxonomy's
            // object types, whatever post_type said
            formatType(registries).ifPresent(type -> vars.put("post_type", type));
        }

        QueryVars result = QueryVars.of(vars);
        result = NumericSlugConflicts.resolve(
                result,
                structure,
                path -> pages.find(path, POST_TYPES),
                post -> NumericSlugConflicts.pages(post.content()),
                pages.zone());
        if (notFound) {
            result = result.with("error", "404");
        }
        fromQuery.retainAll(result.asMap().keySet());
        fromRules.retainAll(result.asMap().keySet());
        return result.fromQueryString(fromQuery).fromRewrite(fromRules);
    }

    /**
     * The request path WordPress matches: the raw path without its slashes, the home path removed from its start
     * (ignoring case), {@code index.php} alone meaning the home. An {@code index.php/} prefix stays: as WordPress
     * without {@code PATH_INFO}, the request is matched with it, which a PATHINFO structure's rules carry and any
     * other structure's rules do not.
     */
    static String requestPath(String rawPath, String homePath) {
        String path = rawPath;
        int queryStart = path.indexOf('?');
        if (queryStart >= 0) {
            path = path.substring(0, queryStart);
        }
        path = trimSlashes(path);
        String home = trimSlashes(homePath);
        if (!home.isEmpty() && path.regionMatches(true, 0, home, 0, home.length())) {
            path = trimSlashes(path.substring(home.length()));
        }
        return path.equals(INDEX) ? "" : path;
    }

    /**
     * The type the post format taxonomy is registered for: WordPress's {@code post}. With several object types the
     * first is taken (WordPress queries them all).
     */
    private static Optional<String> formatType(Registries registries) {
        return registries.taxonomies().stream()
                .filter(taxonomy -> taxonomy.key().equals(POST_FORMAT))
                .flatMap(taxonomy -> taxonomy.objectTypes().stream())
                .map(type -> type.indexOf(':') < 0 ? type : type.substring(0, type.indexOf(':')))
                .findFirst();
    }

    private static boolean pageAccepts(PagePaths pages, String path) {
        if (path == null) {
            return true;
        }
        Optional<PostSnapshot> page = pages.find(path, PAGE_TYPES);
        return page.isPresent()
                && !page.get().status().equals("trash")
                && !page.get().status().equals("auto-draft");
    }

    private static boolean phpEmpty(String value) {
        return value.isEmpty() || value.equals("0");
    }

    private static Optional<String> last(List<String> values) {
        if (values == null || values.isEmpty()) {
            return Optional.empty();
        }
        return Optional.ofNullable(values.get(values.size() - 1));
    }

    private static String trimSlashes(String path) {
        int start = 0;
        int end = path.length();
        while (start < end && path.charAt(start) == '/') {
            start++;
        }
        while (end > start && path.charAt(end - 1) == '/') {
            end--;
        }
        return path.substring(start, end);
    }
}
