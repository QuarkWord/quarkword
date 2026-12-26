package org.quarkword.testing.wporacle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Transient server errors (5xx, broken connections) are retried with a doubling wait; 4xx answers are not. */
class DownloadRetryTest {

    private static final byte[] BODY = "release bytes".getBytes(StandardCharsets.UTF_8);

    @TempDir
    Path tmp;

    private HttpServer server;
    private String savedDelay;

    /** Status codes to answer in turn; once it is empty, every request gets 200 and the body. */
    private final Queue<Integer> statuses = new ConcurrentLinkedQueue<>();

    private final List<Long> requestNanos = new CopyOnWriteArrayList<>();

    @BeforeEach
    void start() throws IOException {
        savedDelay = System.setProperty(WordPressSources.RETRY_DELAY_PROPERTY, "10");
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/release.zip", exchange -> {
            requestNanos.add(System.nanoTime());
            Integer status = statuses.poll();
            if (status == null) {
                exchange.sendResponseHeaders(200, BODY.length);
                exchange.getResponseBody().write(BODY);
            } else {
                exchange.sendResponseHeaders(status, -1);
            }
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
        if (savedDelay == null) {
            System.clearProperty(WordPressSources.RETRY_DELAY_PROPERTY);
        } else {
            System.setProperty(WordPressSources.RETRY_DELAY_PROPERTY, savedDelay);
        }
    }

    private URI uri() {
        return URI.create("http://" + server.getAddress().getHostString() + ":"
                + server.getAddress().getPort() + "/release.zip");
    }

    private PinnedDownload pin(URI uri) throws Exception {
        String sha =
                HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(BODY));
        return new PinnedDownload("demo", uri, "demo.zip", sha);
    }

    @Test
    void aServerErrorIsRetriedUntilTheDownloadSucceeds() throws Exception {
        statuses.add(503);
        Path file = WordPressSources.ensure(pin(uri()), tmp.resolve("demo"));
        assertThat(file).hasBinaryContent(BODY);
        assertThat(requestNanos).hasSize(2);
        assertThat(Files.exists(tmp.resolve("demo").resolve("demo.zip.part"))).isFalse();
    }

    @Test
    void fiveServerErrorsFailWithTheAttemptCount() throws Exception {
        for (int i = 0; i < 5; i++) {
            statuses.add(i % 2 == 0 ? 503 : 500);
        }
        assertThatThrownBy(() -> WordPressSources.ensure(pin(uri()), tmp.resolve("demo")))
                .isInstanceOf(IOException.class)
                .hasMessage("HTTP 503 for " + uri() + " (gave up after 5 attempts)");
        assertThat(requestNanos).hasSize(WordPressSources.ATTEMPTS);
        assertThat(Files.exists(tmp.resolve("demo").resolve("demo.zip"))).isFalse();
    }

    @Test
    void aClientErrorFailsAtOnce() throws Exception {
        statuses.add(404);
        assertThatThrownBy(() -> WordPressSources.ensure(pin(uri()), tmp.resolve("demo")))
                .isInstanceOf(IOException.class)
                .hasMessage("HTTP 404 for " + uri());
        assertThat(requestNanos).hasSize(1);
    }

    @Test
    void theWaitDoublesFromThePropertyValue() throws Exception {
        System.setProperty(WordPressSources.RETRY_DELAY_PROPERTY, "100");
        for (int i = 0; i < 4; i++) {
            statuses.add(502);
        }
        assertThat(WordPressSources.ensure(pin(uri()), tmp.resolve("demo"))).hasBinaryContent(BODY);
        assertThat(requestNanos).hasSize(5);
        long[] expected = {100, 200, 400, 800};
        for (int i = 0; i < expected.length; i++) {
            long gapMillis = (requestNanos.get(i + 1) - requestNanos.get(i)) / 1_000_000;
            assertThat(gapMillis).as("wait before attempt %d", i + 2).isGreaterThanOrEqualTo(expected[i]);
        }
    }

    @Test
    void aRefusedConnectionIsRetriedToo() throws Exception {
        int port;
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            port = socket.getLocalPort();
        }
        URI closed = URI.create("http://" + InetAddress.getLoopbackAddress().getHostAddress() + ":" + port + "/x.zip");
        assertThatThrownBy(() -> WordPressSources.ensure(pin(closed), tmp.resolve("demo")))
                .isInstanceOf(IOException.class)
                .hasMessageStartingWith("cannot download " + closed + ": ")
                .hasMessageEndingWith(" (gave up after 5 attempts)")
                .hasCauseInstanceOf(IOException.class);
    }

    @Test
    void theDefaultWaitIsOneSecondAndABadValueIsRefused() {
        System.clearProperty(WordPressSources.RETRY_DELAY_PROPERTY);
        assertThat(WordPressSources.retryDelayMillis()).isEqualTo(1000);
        System.setProperty(WordPressSources.RETRY_DELAY_PROPERTY, "-1");
        assertThatThrownBy(WordPressSources::retryDelayMillis)
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("wpSourceRetryDelayMillis must be a whole number of milliseconds >= 0: -1");
        System.setProperty(WordPressSources.RETRY_DELAY_PROPERTY, "soon");
        assertThatThrownBy(WordPressSources::retryDelayMillis).isInstanceOf(IllegalArgumentException.class);
    }
}
