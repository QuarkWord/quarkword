package org.quarkword.restwp.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.test.QuarkusExtensionTest;
import io.restassured.response.Response;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.restwp.Arg;
import org.quarkword.restwp.Endpoint;
import org.quarkword.restwp.Permission;
import org.quarkword.restwp.RestResponse;
import org.quarkword.restwp.RestRouteProvider;
import org.quarkword.restwp.RouteRegistry;
import org.quarkword.restwp.runtime.RestJson;

/**
 * A route registered as {@code register_rest_route} registers plain arguments, whose schemas use {@code anyOf} and an
 * untitled {@code oneOf}: the application starts, and each request is checked and sanitized while the arguments are
 * sanitized (WordPress's {@code rest_parse_request_arg}), the matching sub-schema converting the value. The expected
 * answers are WordPress 7.1.3's: its {@code WP_REST_Request::has_valid_params} and {@code sanitize_params} run with php
 * against the same arguments and bodies, the error as {@code rest_convert_error_to_response} gives it.
 */
class CombiningSchemaDbTest {

    static final String ARGS = "{\"color\": {\"type\": [\"string\", \"integer\"], \"anyOf\": [{\"type\": \"string\","
            + " \"format\": \"hex-color\"}, {\"type\": \"integer\", \"minimum\": 0}]},"
            + " \"shape\": {\"type\": [\"string\", \"integer\"], \"oneOf\": [{\"type\": \"string\", \"enum\": [\"a\","
            + " \"b\"]}, {\"type\": \"integer\"}]},"
            + " \"pair\": {\"type\": \"object\", \"properties\": {\"v\": {\"oneOf\": [{\"type\": \"number\"},"
            + " {\"type\": \"integer\"}]}}},"
            + " \"ids\": {\"type\": \"array\", \"items\": {\"anyOf\": [{\"type\": \"integer\"}, {\"type\": \"string\","
            + " \"format\": \"uuid\"}]}, \"uniqueItems\": true}}";

    static final List<String> NAMES = List.of("color", "shape", "pair", "ids");

    private static final ObjectMapper JSON = new ObjectMapper();

    @ApplicationScoped
    public static class CombiningRoutes implements RestRouteProvider {

        @Override
        public void register(RouteRegistry routes) {
            ObjectNode args = (ObjectNode) parse(ARGS);
            Endpoint.Builder endpoint = Endpoint.of("POST").permission(Permission.PUBLIC);
            for (String name : NAMES) {
                endpoint.arg(new Arg(
                        name,
                        (ObjectNode) args.get(name),
                        false,
                        Optional.empty(),
                        Arg.Phase.SANITIZE,
                        Optional.empty()));
            }
            routes.route("qw-test/v1", "/combining")
                    .endpoint(endpoint.handler(request -> {
                                ObjectNode params = RestJson.NODES.objectNode();
                                for (String name : NAMES) {
                                    request.param(name).ifPresent(value -> params.set(name, value));
                                }
                                return RestResponse.ok(params);
                            })
                            .build())
                    .register();
        }
    }

    @RegisterExtension
    static final QuarkusExtensionTest app = RestApp.network(CombiningSchemaDbTest.class, CombiningRoutes.class);

    @Test
    void requestsAreAnsweredAsWordPressAnswersThem() {
        Map<String, String> wordPress = Map.ofEntries(
                Map.entry("{\"color\":\"#fff\",\"shape\":\"a\"}", "{\"color\":\"#fff\",\"shape\":\"a\"}"),
                Map.entry("{\"color\":\"7\",\"shape\":\"3\"}", "{\"color\":7,\"shape\":3}"),
                Map.entry(
                        "{\"color\":\"red\"}",
                        invalid(
                                "color",
                                "{\"color\":\"color does not match the expected format. Reason: Invalid hex color.\"}",
                                "{\"color\":{\"code\":\"rest_no_matching_schema\",\"message\":\"color does not match the"
                                        + " expected format. Reason: Invalid hex color.\",\"data\":{\"position\":0}}}")),
                Map.entry(
                        "{\"color\":-1}",
                        invalid(
                                "color",
                                "{\"color\":\"color does not match the expected format. Reason: color must be greater"
                                        + " than or equal to 0\"}",
                                "{\"color\":{\"code\":\"rest_no_matching_schema\",\"message\":\"color does not match the"
                                        + " expected format. Reason: color must be greater than or equal to 0\","
                                        + "\"data\":{\"position\":1}}}")),
                Map.entry(
                        "{\"shape\":\"c\"}",
                        invalid(
                                "shape",
                                "{\"shape\":\"shape does not match the expected format. Reason: shape is not one of a"
                                        + " and b.\"}",
                                "{\"shape\":{\"code\":\"rest_no_matching_schema\",\"message\":\"shape does not match the"
                                        + " expected format. Reason: shape is not one of a and b.\","
                                        + "\"data\":{\"position\":0}}}")),
                Map.entry(
                        "{\"pair\":{\"v\":5}}",
                        invalid(
                                "pair",
                                "{\"pair\":\"pair[v] matches more than one of the expected formats.\"}",
                                "{\"pair\":{\"code\":\"rest_one_of_multiple_matches\",\"message\":\"pair[v] matches more"
                                        + " than one of the expected formats.\",\"data\":{\"positions\":[0,1]}}}")),
                Map.entry("{\"pair\":{\"v\":2.5}}", "{\"pair\":{\"v\":2.5}}"),
                Map.entry(
                        "{\"ids\":[\"1\",\"01\"]}",
                        invalid(
                                "ids",
                                "{\"ids\":\"ids has duplicate items.\"}",
                                "{\"ids\":{\"code\":\"rest_duplicate_items\",\"message\":\"ids has duplicate items.\","
                                        + "\"data\":null}}")),
                Map.entry(
                        "{\"ids\":[1,\"12345678-1234-1234-1234-123456789abc\"]}",
                        "{\"ids\":[1,\"12345678-1234-1234-1234-123456789abc\"]}"),
                Map.entry(
                        "{\"ids\":[1,\"x\"]}",
                        invalid(
                                "ids",
                                "{\"ids\":\"ids[1] does not match the expected format. Reason: ids[1] is not a valid"
                                        + " UUID.\"}",
                                "{\"ids\":{\"code\":\"rest_no_matching_schema\",\"message\":\"ids[1] does not match the"
                                        + " expected format. Reason: ids[1] is not a valid UUID.\","
                                        + "\"data\":{\"position\":1}}}")),
                Map.entry(
                        "{\"color\":\"red\",\"shape\":\"c\",\"ids\":[\"1\",\"01\"]}",
                        "{\"code\":\"rest_invalid_param\",\"message\":\"Invalid parameter(s): color, shape, ids\","
                                + "\"data\":{\"status\":400,\"params\":{\"color\":\"color does not match the expected"
                                + " format. Reason: Invalid hex color.\",\"shape\":\"shape does not match the expected"
                                + " format. Reason: shape is not one of a and b.\",\"ids\":\"ids has duplicate"
                                + " items.\"},\"details\":{\"color\":{\"code\":\"rest_no_matching_schema\",\"message\":"
                                + "\"color does not match the expected format. Reason: Invalid hex color.\",\"data\":"
                                + "{\"position\":0}},\"shape\":{\"code\":\"rest_no_matching_schema\",\"message\":\"shape"
                                + " does not match the expected format. Reason: shape is not one of a and b.\",\"data\":"
                                + "{\"position\":0}},\"ids\":{\"code\":\"rest_duplicate_items\",\"message\":\"ids has"
                                + " duplicate items.\",\"data\":null}}}}"));
        wordPress.forEach((body, expected) -> {
            Response response =
                    Http.as(null).contentType("application/json").body(body).post("/wp-json/qw-test/v1/combining");
            JsonNode answer = parse(response.asString());
            assertThat(response.statusCode()).as(body).isEqualTo(parse(expected).has("code") ? 400 : 200);
            assertThat(answer).as(body).isEqualTo(parse(expected));
        });
    }

    private static String invalid(String name, String params, String details) {
        return "{\"code\":\"rest_invalid_param\",\"message\":\"Invalid parameter(s): " + name + "\",\"data\":"
                + "{\"status\":400,\"params\":" + params + ",\"details\":" + details + "}}";
    }

    static JsonNode parse(String json) {
        try {
            return JSON.readTree(json);
        } catch (Exception e) {
            throw new IllegalArgumentException(json, e);
        }
    }
}
