package org.quarkword.restwp.deployment;

import io.restassured.RestAssured;
import io.restassured.config.HttpClientConfig;
import io.restassured.specification.RequestSpecification;
import java.time.Duration;

/** REST Assured requests to the test application, as the main site's host sees them. */
public final class Http {

    private Http() {}

    /**
     * A request with {@code Host: localhost} and, unless {@code bearer} is null, {@code Authorization: Bearer
     * <bearer>}; redirects are not followed.
     */
    public static RequestSpecification as(String bearer) {
        return at("localhost", bearer);
    }

    /**
     * A request as {@link #as} makes it whose client waits up to {@code timeout} to connect and for the answer, in
     * place of the test application's default ({@code quarkus.http.test-timeout}, 30 seconds), for a request whose own
     * bound is longer.
     */
    public static RequestSpecification asPatient(String bearer, Duration timeout) {
        int millis = (int) Math.min(Integer.MAX_VALUE, timeout.toMillis());
        HttpClientConfig client = RestAssured.config()
                .getHttpClientConfig()
                .setParam("http.connection.timeout", millis)
                .setParam("http.socket.timeout", millis)
                .setParam("http.conn-manager.timeout", (long) millis);
        return as(bearer).config(RestAssured.config().httpClient(client));
    }

    /** A request as {@link #as} makes it, with {@code Host: <host>}. */
    public static RequestSpecification at(String host, String bearer) {
        RequestSpecification spec =
                RestAssured.given().header("Host", host).redirects().follow(false);
        if (bearer != null) {
            spec.header("Authorization", "Bearer " + bearer);
        }
        return spec;
    }
}
