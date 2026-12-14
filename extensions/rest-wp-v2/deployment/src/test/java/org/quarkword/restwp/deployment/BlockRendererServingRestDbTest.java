package org.quarkword.restwp.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import io.restassured.response.Response;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.Map;
import java.util.OptionalLong;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.lib.wpblocks.Block;

/**
 * The block renderer route renders as the answer of a REST request, as WordPress's route does: through the rendering
 * bean's REST render, which tells a renderer that reads the render context.
 */
class BlockRendererServingRestDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = RestApp.network(
            BlockRendererServingRestDbTest.class, TestBlocks.class, TestBlocks.Renderer.class, MarkingRendering.class);

    static long dave;

    @BeforeAll
    static void members() {
        dave = TestData.memberOfMain(Jdbc.dataSource(), "contributor").value();
    }

    @Test
    void theRouteRendersAsARestRequest() {
        Response response = Http.as("test-" + dave).get("/wp-json/wp/v2/block-renderer/acme/dyn?context=edit");
        response.then().statusCode(200);
        assertThat(response.asString()).isEqualTo("{\"rendered\":\"rest acme\\/dyn none {context=edit}\"}");
    }

    @Test
    void theRouteGivesItsQueryStringToTheRender() {
        // the query string as $_GET holds it, which WordPress's blocks read during the render: w a text, a[] a list
        Response response =
                Http.as("test-" + dave).get("/wp-json/wp/v2/block-renderer/acme/dyn?context=edit&w=12&a[]=1&a[]=2");
        response.then().statusCode(200);
        assertThat(response.asString())
                .isEqualTo("{\"rendered\":\"rest acme\\/dyn none {context=edit, w=12, a={0=1, 1=2}}\"}");
    }

    /** Says which of its renders the route asked for. */
    @ApplicationScoped
    public static class MarkingRendering implements BlockRendering {

        @Override
        public String render(Block parsed, OptionalLong postId) {
            return "plain " + parsed.name() + " " + (postId.isPresent() ? postId.getAsLong() : "none");
        }

        @Override
        public String renderServingRest(Block parsed, OptionalLong postId) {
            return "rest " + parsed.name() + " " + (postId.isPresent() ? postId.getAsLong() : "none");
        }

        @Override
        public String renderServingRest(Block parsed, OptionalLong postId, Map<String, Object> query) {
            return renderServingRest(parsed, postId) + " " + query;
        }
    }
}
