package org.quarkword.it.importwxr;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import javax.imageio.ImageIO;

/**
 * The server the tests' exports download their attachments from, on the loopback address of the test JVM, and the
 * setting that lets the application under test reach it ({@code quarkword.import.fetch.allowed-hosts}). One server
 * per test JVM; its port is also in the system property {@value #PORT}. It answers:
 *
 * <ul>
 *   <li>{@code /files/<name>.png}: a 64 by 64 PNG, too small for any generated size;
 *   <li>{@code /held/<name>.png}: the first request of each path gets its headers and ten bytes, then nothing until
 *       its client goes away (a download in progress); any later request gets the whole image;
 *   <li>{@code /requests?path=<path>}: how many requests the path has had.
 * </ul>
 */
public class ExportServer implements QuarkusTestResourceLifecycleManager {

    /** The system property that holds the server's port. */
    static final String PORT = "it.export-server.port";

    private static HttpServer server;

    private static final Map<String, AtomicLong> REQUESTS = new ConcurrentHashMap<>();

    private static final Set<String> HELD = ConcurrentHashMap.newKeySet();

    private static byte[] image;

    @Override
    public synchronized Map<String, String> start() {
        if (server == null) {
            try {
                image = png();
                server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
                server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
                server.createContext("/", ExportServer::answer);
                server.start();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            System.setProperty(PORT, Integer.toString(server.getAddress().getPort()));
        }
        return Map.of(
                "quarkword.import.fetch.allowed-hosts",
                "127.0.0.1:" + server.getAddress().getPort());
    }

    @Override
    public void stop() {
        // one server for the whole test JVM: several test classes start the application with it
    }

    /** The URL of {@code path} on the server, as the tests' exports name it. */
    static String url(String path) {
        return "http://127.0.0.1:" + System.getProperty(PORT) + path;
    }

    /** How many requests {@code path} has had, asked over HTTP (the server may live in another class loader). */
    static long requests(String path) {
        try {
            HttpURLConnection connection = (HttpURLConnection)
                    URI.create(url("/requests?path=" + java.net.URLEncoder.encode(path, StandardCharsets.UTF_8)))
                            .toURL()
                            .openConnection();
            try (InputStream in = connection.getInputStream()) {
                return Long.parseLong(new String(in.readAllBytes(), StandardCharsets.US_ASCII).trim());
            } finally {
                connection.disconnect();
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The image every file route answers with. */
    static byte[] image() {
        return png();
    }

    private static void answer(HttpExchange exchange) throws IOException {
        try (exchange) {
            String path = exchange.getRequestURI().getPath();
            if (path.equals("/requests")) {
                String query = exchange.getRequestURI().getRawQuery();
                String asked = URLDecoder.decode(query.substring("path=".length()), StandardCharsets.UTF_8);
                AtomicLong count = REQUESTS.get(asked);
                send(
                        exchange,
                        "text/plain",
                        Long.toString(count == null ? 0 : count.get()).getBytes());
                return;
            }
            REQUESTS.computeIfAbsent(path, any -> new AtomicLong()).incrementAndGet();
            if (path.startsWith("/files/") && path.endsWith(".png")) {
                send(exchange, "image/png", image);
            } else if (path.startsWith("/held/") && path.endsWith(".png")) {
                if (HELD.add(path)) {
                    hold(exchange);
                } else {
                    send(exchange, "image/png", image);
                }
            } else {
                exchange.sendResponseHeaders(404, -1);
            }
        }
    }

    /** Sends the headers and ten bytes of the image, then waits up to two minutes, writing nothing more. */
    private static void hold(HttpExchange exchange) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", "image/png");
        exchange.sendResponseHeaders(200, image.length);
        OutputStream body = exchange.getResponseBody();
        body.write(image, 0, 10);
        body.flush();
        try {
            Thread.sleep(120_000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void send(HttpExchange exchange, String type, byte[] bytes) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", type);
        exchange.sendResponseHeaders(200, bytes.length);
        try (OutputStream body = exchange.getResponseBody()) {
            body.write(bytes);
        }
    }

    private static byte[] png() {
        BufferedImage picture = new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 64; y++) {
            for (int x = 0; x < 64; x++) {
                picture.setRGB(x, y, (x * 4) << 16 | (y * 4) << 8 | 0x80);
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            ImageIO.write(picture, "png", out);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }
}
