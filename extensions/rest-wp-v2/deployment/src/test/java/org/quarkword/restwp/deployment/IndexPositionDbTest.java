package org.quarkword.restwp.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.test.QuarkusExtensionTest;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * Where the routes of the post types WordPress serves with controllers of their own sit in the {@code /wp/v2} index:
 * at their post type's place among the post types' routes, after the synced patterns' and before the navigation
 * menus', each base's revisions routes first (php run of the index).
 */
class IndexPositionDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = RestApp.network(IndexPositionDbTest.class);

    /** WordPress's global styles routes, in its index order. */
    static final List<String> GLOBAL_STYLES = List.of(
            "/wp/v2/global-styles/(?P<parent>[\\d]+)/revisions",
            "/wp/v2/global-styles/(?P<parent>[\\d]+)/revisions/(?P<id>[\\d]+)",
            "/wp/v2/global-styles/themes/(?P<stylesheet>[\\/\\s%\\w\\.\\(\\)\\[\\]\\@_\\-]+)/variations",
            "/wp/v2/global-styles/themes/(?P<stylesheet>[^\\/:<>\\*\\?\"\\|]+(?:\\/[^\\/:<>\\*\\?\"\\|]+)?)",
            "/wp/v2/global-styles/(?P<id>[\\/\\d+]+)");

    /** WordPress's template id, as a route group named {@code name}. */
    static String id(String name) {
        return "(?P<" + name + ">([^\\/:<>\\*\\?\"\\|]+(?:\\/[^\\/:<>\\*\\?\"\\|]+)?)[\\/\\w%-]+)";
    }

    /** WordPress's template and template part routes, in its index order. */
    static final List<String> TEMPLATES = templateRoutes();

    private static List<String> templateRoutes() {
        List<String> routes = new ArrayList<>();
        for (String base : List.of("/wp/v2/templates/", "/wp/v2/template-parts/")) {
            routes.add(base + id("parent") + "/revisions");
            routes.add(base + id("parent") + "/revisions/(?P<id>[\\d]+)");
            routes.add(base + id("id") + "/autosaves");
            routes.add(base + id("parent") + "/autosaves/(?P<id>[\\d]+)");
            routes.add(base.substring(0, base.length() - 1));
            routes.add(base + "lookup");
            routes.add(base + id("id"));
        }
        return List.copyOf(routes);
    }

    /**
     * The template and template part bases sit together between the synced patterns' routes and the global styles
     * routes, each with its revisions routes, then its autosaves routes, then its collection, lookup and item, and the
     * methods each route serves (php run of the index).
     */
    @Test
    void hc2IndexOrderOfTheLateRoutes() throws Exception {
        JsonNode index =
                new ObjectMapper().readTree(Http.as(null).get("/wp-json/wp/v2").asString());
        List<String> routes = new ArrayList<>();
        index.get("routes").fieldNames().forEachRemaining(routes::add);
        int first = routes.indexOf(TEMPLATES.get(0));
        assertThat(first).isPositive();
        assertThat(routes.subList(first, first + TEMPLATES.size())).isEqualTo(TEMPLATES);
        assertThat(routes.get(first - 1)).startsWith("/wp/v2/blocks/");
        assertThat(routes.subList(first + TEMPLATES.size(), first + TEMPLATES.size() + GLOBAL_STYLES.size()))
                .isEqualTo(GLOBAL_STYLES);
        List<String> methods = new ArrayList<>();
        for (String route : TEMPLATES) {
            methods.add(index.get("routes").get(route).get("methods").toString());
        }
        String revisionsAndAutosaves = "[\"GET\"]|[\"GET\",\"DELETE\"]|[\"GET\",\"POST\"]|[\"GET\"]";
        String main = "[\"GET\",\"POST\"]|[\"GET\"]|[\"GET\",\"POST\",\"PUT\",\"PATCH\",\"DELETE\"]";
        assertThat(String.join("|", methods))
                .isEqualTo(String.join("|", revisionsAndAutosaves, main, revisionsAndAutosaves, main));
    }

    @Test
    void hc2GlobalStylesSitAtTheirType() throws Exception {
        JsonNode index =
                new ObjectMapper().readTree(Http.as(null).get("/wp-json/wp/v2").asString());
        List<String> routes = new ArrayList<>();
        index.get("routes").fieldNames().forEachRemaining(routes::add);
        int first = routes.indexOf(GLOBAL_STYLES.get(0));
        assertThat(first).isPositive();
        assertThat(routes.subList(first, first + GLOBAL_STYLES.size())).isEqualTo(GLOBAL_STYLES);
        // the template bases come just before (see below), then the synced patterns' routes
        assertThat(routes.subList(first - TEMPLATES.size(), first)).isEqualTo(TEMPLATES);
        assertThat(routes.get(first - TEMPLATES.size() - 1)).startsWith("/wp/v2/blocks/");
        assertThat(routes.subList(0, first).stream().filter(route -> route.startsWith("/wp/v2/navigation")))
                .isEmpty();
        // the navigation menus' routes come right after
        assertThat(routes.get(first + GLOBAL_STYLES.size())).isEqualTo("/wp/v2/navigation");
        assertThat(routes.subList(first + GLOBAL_STYLES.size(), routes.size()).stream()
                        .filter(route -> route.startsWith("/wp/v2/blocks")))
                .isEmpty();
    }
}
