package org.quarkword.front.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.Arc;
import io.quarkus.test.QuarkusExtensionTest;
import io.restassured.RestAssured;
import jakarta.enterprise.inject.Any;
import jakarta.enterprise.inject.spi.Bean;
import jakarta.inject.Inject;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;

/**
 * A front application without the blocks-render module: it starts, serves its pages, and holds no main-query view
 * bean, as no block renderer reads one, and no theme kind of that module: a protected post's form is the classic one.
 */
@EnabledIfSystemProperty(named = "without.optional.modules", matches = "blocks-render")
class FrontWithoutBlocksRenderTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = FrontApp.with(FrontWithoutBlocksRenderTest.class);

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Test
    void startsWithoutTheMainQueryView() {
        assertThat(Arc.container().beanManager().getBeans(Object.class, Any.Literal.INSTANCE).stream()
                        .map(Bean::getBeanClass)
                        .map(Class::getName))
                .doesNotContain(
                        "org.quarkword.front.runtime.FrontMainQueryView",
                        "org.quarkword.front.runtime.BlocksRenderPasswordForm")
                .contains(
                        "org.quarkword.front.runtime.CurrentPage",
                        "org.quarkword.front.runtime.ClassicFallbackPasswordForm");
        String home = "http://localhost:" + RestAssured.port;
        TestData.textOption(dataSource, TestData.MAIN, "home", home);
        TestData.textOption(dataSource, TestData.MAIN, "siteurl", home);
        TestData.textOption(dataSource, TestData.MAIN, "permalink_structure", "");
        PostId post = TestData.post(
                dataSource, TestData.MAIN, "post", "publish", "plain", null, null, "2025-01-05T10:00:00Z", false);
        Http.at("localhost:" + RestAssured.port, null)
                .get("/?p=" + post.value())
                .then()
                .statusCode(200);
        PostId locked = TestData.post(
                dataSource, TestData.MAIN, "post", "publish", "locked", null, null, "2025-01-06T10:00:00Z", false);
        Jdbc.update(dataSource, "update qw_post set password = 's3' where id = ?", locked.value());
        assertThat(Http.at("localhost:" + RestAssured.port, null)
                        .get("/?p=" + locked.value())
                        .then()
                        .statusCode(200)
                        .extract()
                        .asString())
                .contains("</label> <input type=\"submit\" name=\"Submit\" value=\"Enter\" /></p>")
                .doesNotContain("wp-block-button");
    }

    /** The classes of the modules this application leaves out, which the test class path must not hold either. */
    private static final List<String> LEFT_OUT_CLASSES =
            List.of("org.quarkword.blocksrender.MainQueryView", "org.quarkword.blocks.BlockTypeRegistry");

    @Test
    void theLeftOutModulesAreNotOnTheClassPath() {
        for (String type : LEFT_OUT_CLASSES) {
            assertThatThrownBy(() ->
                            Class.forName(type, false, Thread.currentThread().getContextClassLoader()))
                    .as(type)
                    .isInstanceOf(ClassNotFoundException.class);
        }
    }
}
