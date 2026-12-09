package org.quarkword.it.coreblocks;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.path.json.JsonPath;
import org.junit.jupiter.api.Test;

/**
 * The application with WordPress's core block data on its class path: it starts with every core block type
 * registered and the icon library readable, renders a core block, and stops a block that renders itself at the
 * request's render depth instead of overflowing the stack. The expected values are those of the core data (115 core
 * types in WordPress 7.1.3), of the render parity run (a paragraph renders with its class and queues its style handle, as in WordPress) and
 * of the render depth rule (each re-entry costs 32 of the 512 levels, so the block renders 16 times).
 */
@QuarkusTest
class CoreBlocksAppDbTest {

    @Test
    void startsWithTheCoreData() {
        JsonPath data = ok("/it/core-blocks/data");
        assertThat(data.getBoolean("present")).isTrue();
        assertThat(data.getString("version")).isEqualTo("7.1.3");
        assertThat(data.getInt("blocks")).isEqualTo(115);
        assertThat(data.getInt("registered")).isEqualTo(115);
        assertThat(data.getBoolean("paragraph")).isTrue();
        assertThat(data.getString("icon")).startsWith("<svg").contains("<path");
    }

    @Test
    void rendersACoreBlock() {
        JsonPath render = ok("/it/core-blocks/render/paragraph");
        assertThat(render.getString("html")).isEqualTo("<p class=\"wp-block-paragraph\">a</p>");
        assertThat(render.getList("styles", String.class)).containsExactly("wp-block-paragraph");
    }

    @Test
    void aBlockRenderingItselfStopsAtTheRequestDepth() {
        JsonPath render = ok("/it/core-blocks/render/self");
        assertThat(render.getString("html")).isEqualTo("<div>".repeat(16) + "</div>".repeat(16));
    }

    private static JsonPath ok(String path) {
        return given().get(path).then().statusCode(200).extract().jsonPath();
    }
}
