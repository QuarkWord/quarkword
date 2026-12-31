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

    @Test
    void hc2GlobalStylesSitAtTheirType() throws Exception {
        JsonNode index =
                new ObjectMapper().readTree(Http.as(null).get("/wp-json/wp/v2").asString());
        List<String> routes = new ArrayList<>();
        index.get("routes").fieldNames().forEachRemaining(routes::add);
        int first = routes.indexOf(GLOBAL_STYLES.get(0));
        assertThat(first).isPositive();
        assertThat(routes.subList(first, first + GLOBAL_STYLES.size())).isEqualTo(GLOBAL_STYLES);
        // the template bases come just before (each its collection, lookup and item), then the synced patterns' routes
        String id = "(?P<id>([^\\/:<>\\*\\?\"\\|]+(?:\\/[^\\/:<>\\*\\?\"\\|]+)?)[\\/\\w%-]+)";
        assertThat(routes.subList(first - 6, first))
                .containsExactly(
                        "/wp/v2/templates",
                        "/wp/v2/templates/lookup",
                        "/wp/v2/templates/" + id,
                        "/wp/v2/template-parts",
                        "/wp/v2/template-parts/lookup",
                        "/wp/v2/template-parts/" + id);
        assertThat(routes.get(first - 7)).startsWith("/wp/v2/blocks/");
        assertThat(routes.subList(0, first).stream().filter(route -> route.startsWith("/wp/v2/navigation")))
                .isEmpty();
        // the navigation menus' routes come right after
        assertThat(routes.get(first + GLOBAL_STYLES.size())).isEqualTo("/wp/v2/navigation");
        assertThat(routes.subList(first + GLOBAL_STYLES.size(), routes.size()).stream()
                        .filter(route -> route.startsWith("/wp/v2/blocks")))
                .isEmpty();
    }
}
