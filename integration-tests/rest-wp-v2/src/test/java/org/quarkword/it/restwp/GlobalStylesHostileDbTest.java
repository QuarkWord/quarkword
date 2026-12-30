package org.quarkword.it.restwp;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.keycloak.client.KeycloakTestClient;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * A user global styles post holding hostile values, read through the global styles item with the global styles
 * module's real data on the main site (the synthetic classic theme): the item answers the stored data after
 * WordPress's theme.json reading, byte for byte as WordPress serves it (php run of the same content on the harness's
 * classic theme), within its bound; a post past the module's caps reads as no user data.
 */
@QuarkusTest
class GlobalStylesHostileDbTest {

    static final ObjectMapper MAPPER = new ObjectMapper();

    /** The bound of the hostile item: eight times this host's time, in whole seconds. */
    static final long BOUND_SECONDS = 11;

    KeycloakTestClient keycloak = new KeycloakTestClient();

    private RequestSpecification as(String user) {
        RequestSpecification request = given().header("Host", "localhost");
        return user == null ? request : request.auth().oauth2(keycloak.getAccessToken(user));
    }

    @Test
    void hostileUserPostIsServedAsWordPressReadsIt() throws Exception {
        long hostile = stylesPost(content(1000));
        Response item = assertTimeoutPreemptively(
                Duration.ofSeconds(BOUND_SECONDS), () -> as("alice").get("/wp-json/wp/v2/global-styles/" + hostile));
        assertThat(item.statusCode()).isEqualTo(200);
        String raw = item.asString();
        // WordPress's served bytes: the stored values as they are, slashes escaped (php run, same content)
        assertThat(raw)
                .contains("\"styles\":{\"css\":\"<\\/style><script>alert(1)<\\/script>\",\"color\":{\"text\":"
                        + "\"red;}body{x:1\"},\"background\":{\"backgroundImage\":{\"url\":\"javascript:alert(1)\"}}}");
        String settings = object(raw, "\"settings\":");
        assertThat(settings.length()).isEqualTo(71835);
        assertThat(sha256(settings)).isEqualTo("6446367aa984fb97ff153f5d5055ed15551cbfab1a0f6caf7fdd9488f7851bef");
        String custom = objectAt(settings, settings.indexOf("\"custom\":{\"loop\"") + "\"custom\":".length());
        assertThat(custom.length()).isEqualTo(24011);
        assertThat(sha256(custom)).isEqualTo("c1ff5a388011a195c0a96eeb717ea5a3b87c223e18739282995e6e1b9a59c962");
        // a javascript: background is no theme file
        assertThat(raw).doesNotContain("theme-file");
        // one colour more than the module's cap: no user data
        long past = stylesPost(content(1001));
        String big = as("alice").get("/wp-json/wp/v2/global-styles/" + past).asString();
        assertThat(big).contains("\"settings\":{},\"styles\":{}");
    }

    /** A flagged user content with a palette of {@code colours} own colours and hostile style values. */
    private static String content(int colours) throws Exception {
        ObjectNode content = MAPPER.createObjectNode();
        content.put("version", 3);
        content.put("isGlobalStylesUserThemeJSON", true);
        ObjectNode settings = content.putObject("settings");
        ArrayNode palette = settings.putObject("color").putObject("palette").putArray("custom");
        for (int i = 0; i < colours; i++) {
            palette.addObject()
                    .put("slug", "c" + i)
                    .put("color", String.format("#%06x", i == 1000 ? 0xffffff : i))
                    .put("name", "C" + i);
        }
        settings.putObject("custom").put("loop", "var(--wp--custom--loop) ".repeat(1000));
        ObjectNode styles = content.putObject("styles");
        styles.put("css", "</style><script>alert(1)</script>");
        styles.putObject("color").put("text", "red;}body{x:1");
        styles.putObject("background").putObject("backgroundImage").put("url", "javascript:alert(1)");
        return MAPPER.writeValueAsString(content);
    }

    /** A published global styles post of the main site's active theme, stored as given; its id. */
    private long stylesPost(String content) {
        long alice = as("alice")
                .get("/it/me")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath()
                .getLong("user");
        return as("alice")
                .contentType(ContentType.JSON)
                .body(Map.of(
                        "theme", "quarkword",
                        "status", "publish",
                        "content", content,
                        "author", alice,
                        "date_gmt", "2026-01-01T09:00:00"))
                .post("/it/global-styles")
                .then()
                .statusCode(200)
                .extract()
                .jsonPath()
                .getLong("id");
    }

    /** The JSON object that follows the first {@code key} in {@code raw}. */
    private static String object(String raw, String key) {
        return objectAt(raw, raw.indexOf(key) + key.length());
    }

    /** The JSON object that starts at {@code start} in {@code raw}, braces counted outside strings. */
    private static String objectAt(String raw, int start) {
        int depth = 0;
        boolean inString = false;
        for (int i = start; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (inString) {
                if (c == '\\') {
                    i++;
                } else if (c == '"') {
                    inString = false;
                }
            } else if (c == '"') {
                inString = true;
            } else if (c == '{') {
                depth++;
            } else if (c == '}' && --depth == 0) {
                return raw.substring(start, i + 1);
            }
        }
        throw new IllegalArgumentException("no object at " + start);
    }

    private static String sha256(String text) throws NoSuchAlgorithmException {
        return HexFormat.of()
                .formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
    }
}
