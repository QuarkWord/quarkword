package org.quarkword.front.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.Arc;
import io.quarkus.test.QuarkusExtensionTest;
import io.restassured.RestAssured;
import jakarta.enterprise.inject.Any;
import jakarta.enterprise.inject.spi.Bean;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;

/**
 * A front application without the blocks-render module: it starts, serves its pages, and holds no main-query view
 * bean, as no block renderer reads one.
 */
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
                .doesNotContain("org.quarkword.front.runtime.FrontMainQueryView")
                .contains("org.quarkword.front.runtime.CurrentPage");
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
    }
}
