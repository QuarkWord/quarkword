package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import io.quarkus.test.common.http.TestHTTPResource;
import java.net.URL;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * A theme file served with {@code quarkword.theme.asset-cache-control} set empty carries no {@code Cache-Control}; with
 * the HTTP server's own limits, a request line longer than 4,096 bytes never reaches the route.
 */
class ThemeAssetNoCacheControlTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(ThemeAssetNoCacheControlTest.class, RawHttp.class)
            .overrideConfigKey("quarkword.theme.directories", ThemeApp.root("valid"))
            .overrideConfigKey("quarkword.theme.default", "qwa-classic")
            .overrideConfigKey("quarkword.theme.asset-cache-control", "");

    @TestHTTPResource("/")
    URL server;

    @Test
    void anEmptySettingSendsNoCacheControl() throws Exception {
        RawHttp.Answer answer = RawHttp.send(server, "localhost", "GET", "/wp-content/themes/qwa-block/assets/a.css");
        assertThat(answer.status()).isEqualTo(200);
        assertThat(answer.text()).isEqualTo("body{}\n");
        assertThat(answer.header("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(answer.headers()).doesNotContainKey("cache-control");
    }

    @Test
    void aRequestLineOverTheServersLimitIsRefusedBeforeAnyRoute() throws Exception {
        String path = "/wp-content/themes/qwa-block/" + "a/".repeat(4_096) + "x.css";
        RawHttp.Answer answer = RawHttp.send(server, "localhost", "GET", path);
        assertThat(answer.status()).isEqualTo(414);
        assertThat(answer.text()).doesNotContain("body{}");
    }
}
