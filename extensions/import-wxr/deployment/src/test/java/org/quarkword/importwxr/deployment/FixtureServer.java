package org.quarkword.importwxr.deployment;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import javax.imageio.ImageIO;

/**
 * The server the fixture export's attachments are fetched from, on {@code 127.0.0.1}: the paths of the media server
 * WordPress's recorded imports ran against, with or without the old site's {@code /old} in front, and paths of
 * hostile answers. It starts once per JVM; only its ports are shared, as a system property, because a test class is
 * loaded a second time in the application's class loader.
 *
 * <ul>
 *   <li>{@code /wp-content/uploads/….png}: the fixture image, a 40×30 PNG; with {@code missing} in the path a 404,
 *       with {@code empty} an empty file;
 *   <li>{@code /noext/blob}: the image, typed by its header alone; {@code /disp/x}: the image, named
 *       {@code named file.png} by a {@code Content-Disposition} header; {@code /redirect.png}: a 302 to an image;
 *       {@code /evil.php}: PHP source as {@code text/plain}; {@code /wrongext.jpg}: the PNG declared as a JPEG;
 *   <li>{@code /big/<name>.png}: a 400×300 PNG, large enough for generated sizes;
 *   <li>{@code /kind/png/<any name>}: the fixture image, whatever the name;
 *   <li>{@code /hold/<name>.png}: the fixture image after 0.7 s; {@code /most-held}: the most such requests that
 *       were open at once since it was last asked;
 *   <li>{@code /exif/<name>.jpg}: a 200×150 JPEG that embeds a title, a caption and a description;
 *   <li>{@code /cd?name=<encoded>}: the image with that name in its {@code Content-Disposition} header;
 *       {@code /cdraw?v=<encoded>}: the image with that whole header; {@code /cd2}: the image with two such headers;
 *       {@code /?img=1}: the image at a URL without a name; {@code /notype}: the image without a type;
 *   <li>{@code /typed?type=<encoded>&body=html|png}: a body under that {@code Content-Type};
 *   <li>{@code /page.html}, {@code /script.js}: markup and script under their own names; {@code /doc.pdf}: a PDF;
 *       {@code /fake.pdf}: markup under a PDF's name and type;
 *   <li>{@code /endless.png}: a PNG that never ends; {@code /slow.png}: one byte every half second;
 *   <li>{@code /loop}: a redirect to itself; {@code /to-metadata}: a redirect to {@code 169.254.169.254};
 *       {@code /to-raw}: a redirect to the raw port;
 *   <li>{@code /log}: every request so far, as {@code GET <path and query>}, one per line.
 * </ul>
 *
 * <p>A second port answers by hand, where the body and its declared length may disagree: {@code /lie/more.png}
 * declares 1000 bytes and sends 100, {@code /lie/less.png} declares 50 and sends 100, {@code /stall.png} never
 * answers.
 */
public final class FixtureServer {

    private static final String KEY = FixtureServer.class.getName() + ".ports";

    /** The requests under {@code /hold/} open right now, and the most that were open at once. */
    private static final AtomicInteger HELD = new AtomicInteger();

    private static final AtomicInteger MOST_HELD = new AtomicInteger();

    /** The address the recorded imports fetched from, as the fixture export writes it. */
    public static final String RECORDED_HOST = "127.0.0.1:8099";

    private final int port;

    private final int rawPort;

    private FixtureServer(int port, int rawPort) {
        this.port = port;
        this.rawPort = rawPort;
    }

    public static synchronized FixtureServer get() {
        String ports = System.getProperty(KEY);
        if (ports == null) {
            Queue<String> log = new ConcurrentLinkedQueue<>();
            int raw = startRaw(log);
            ports = start(log, raw) + "," + raw;
            System.setProperty(KEY, ports);
        }
        int comma = ports.indexOf(',');
        return new FixtureServer(
                Integer.parseInt(ports.substring(0, comma)), Integer.parseInt(ports.substring(comma + 1)));
    }

    public int port() {
        return port;
    }

    public int rawPort() {
        return rawPort;
    }

    /** {@code 127.0.0.1:<port>}. */
    public String host() {
        return "127.0.0.1:" + port;
    }

    public String url(String pathAndQuery) {
        return "http://" + host() + pathAndQuery;
    }

    /** A URL on the port that answers by hand. */
    public String rawUrl(String path) {
        return "http://127.0.0.1:" + rawPort + path;
    }

    /** The hosts an application must be allowed to reach for this server, as the configuration lists them. */
    public String allowedHosts() {
        return host() + ",127.0.0.1:" + rawPort;
    }

    /** {@code text} with the recorded imports' address replaced by this server's. */
    public String here(String text) {
        return text.replace(RECORDED_HOST, host());
    }

    /** Every request seen, as {@code GET <path and query>}, oldest first. */
    public List<String> log() {
        try {
            HttpURLConnection connection =
                    (HttpURLConnection) URI.create(url("/log")).toURL().openConnection();
            try (InputStream in = connection.getInputStream()) {
                String body = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                return body.isEmpty() ? List.of() : List.of(body.split("\n"));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The most {@code /hold/} requests that were open at once since this was last asked. */
    public int mostHeld() {
        try {
            HttpURLConnection connection =
                    (HttpURLConnection) URI.create(url("/most-held")).toURL().openConnection();
            try (InputStream in = connection.getInputStream()) {
                return Integer.parseInt(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** How many requests asked for exactly this path and query. */
    public long requests(String pathAndQuery) {
        String line = "GET " + pathAndQuery;
        return log().stream().filter(line::equals).count();
    }

    /** The fixture image: a 40×30 PNG of 100 bytes. */
    public static byte[] image() {
        try {
            return Files.readAllBytes(Path.of("src/test/resources/media/img.png"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** A 400×300 PNG. */
    public static byte[] bigImage() {
        BufferedImage image = new BufferedImage(400, 300, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(new Color(0x33, 0x66, 0x99));
        graphics.fillRect(0, 0, 400, 300);
        graphics.setColor(Color.WHITE);
        graphics.fillOval(100, 50, 200, 200);
        graphics.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            ImageIO.write(image, "png", out);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }

    private static int start(Queue<String> log, int rawPort) {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            byte[] image = image();
            byte[] big = bigImage();
            server.createContext("/", exchange -> {
                try {
                    handle(exchange, log, image, big, server.getAddress().getPort(), rawPort);
                } finally {
                    exchange.close();
                }
            });
            server.setExecutor(Executors.newCachedThreadPool(runnable -> {
                Thread thread = new Thread(runnable, "fixture-server");
                thread.setDaemon(true);
                return thread;
            }));
            server.start();
            return server.getAddress().getPort();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void handle(
            HttpExchange exchange, Queue<String> log, byte[] image, byte[] big, int port, int rawPort)
            throws IOException {
        URI uri = exchange.getRequestURI();
        String path = uri.getRawPath();
        if (path.equals("/log")) {
            send(exchange, 200, "text/plain", String.join("\n", log).getBytes(StandardCharsets.UTF_8));
            return;
        }
        log.add("GET " + path + (uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery()));
        if (path.startsWith("/old/")) {
            path = path.substring("/old".length());
        }
        if (path.startsWith("/wp-content/uploads/") && path.endsWith(".png")) {
            if (path.contains("missing")) {
                send(exchange, 404, "text/html", "nope".getBytes(StandardCharsets.UTF_8));
            } else if (path.contains("empty")) {
                send(exchange, 200, "image/png", new byte[0]);
            } else {
                send(exchange, 200, "image/png", image);
            }
            return;
        }
        if (path.startsWith("/big/") && path.endsWith(".png")) {
            send(exchange, 200, "image/png", big);
            return;
        }
        if (path.startsWith("/kind/png/")) {
            send(exchange, 200, "image/png", image);
            return;
        }
        if (path.startsWith("/hold/")) {
            // held open for a while: how many are open at once is what the server remembers
            int now = HELD.incrementAndGet();
            MOST_HELD.accumulateAndGet(now, Math::max);
            try {
                Thread.sleep(700);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                HELD.decrementAndGet();
            }
            send(exchange, 200, "image/png", image);
            return;
        }
        if (path.equals("/most-held")) {
            send(
                    exchange,
                    200,
                    "text/plain",
                    Integer.toString(MOST_HELD.getAndSet(0)).getBytes(StandardCharsets.UTF_8));
            return;
        }
        if (path.startsWith("/exif/") && path.endsWith(".jpg")) {
            send(exchange, 200, "image/jpeg", Files.readAllBytes(Path.of("src/test/resources/media/exif.jpg")));
            return;
        }
        switch (path) {
            case "/noext/blob" -> send(exchange, 200, "image/png", image);
            case "/disp/x" -> {
                exchange.getResponseHeaders().set("Content-Disposition", "attachment; filename=\"named file.png\"");
                send(exchange, 200, "image/png", image);
            }
            case "/redirect.png" ->
                redirect(exchange, "http://127.0.0.1:" + port + "/wp-content/uploads/2017/01/target.png");
            case "/evil.php" -> send(exchange, 200, "text/plain", "<?php echo 1;".getBytes(StandardCharsets.UTF_8));
            case "/wrongext.jpg" -> send(exchange, 200, "image/jpeg", image);
            case "/cd" -> {
                exchange.getResponseHeaders()
                        .set("Content-Disposition", bytes("attachment; filename=\"" + parameter(uri, "name") + "\""));
                send(exchange, 200, "image/png", image);
            }
            case "/cdraw" -> {
                exchange.getResponseHeaders().set("Content-Disposition", bytes(parameter(uri, "v")));
                send(exchange, 200, "image/png", image);
            }
            case "/cd2" -> {
                exchange.getResponseHeaders().add("Content-Disposition", "attachment; filename=\"first-header.png\"");
                exchange.getResponseHeaders().add("Content-Disposition", "attachment; filename=\"second-header.png\"");
                send(exchange, 200, "image/png", image);
            }
            case "/" -> {
                if (uri.getRawQuery() != null && uri.getRawQuery().startsWith("img=")) {
                    send(exchange, 200, "image/png", image);
                } else {
                    send(exchange, 404, "text/html", "nope".getBytes(StandardCharsets.UTF_8));
                }
            }
            case "/notype" -> send(exchange, 200, null, image);
            case "/doc.pdf" ->
                send(exchange, 200, "application/pdf", "%PDF-1.4\n%%EOF\n".getBytes(StandardCharsets.UTF_8));
            case "/fake.pdf" ->
                send(
                        exchange,
                        200,
                        "application/pdf",
                        "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8));
            case "/typed" ->
                send(
                        exchange,
                        200,
                        parameter(uri, "type"),
                        "html".equals(parameter(uri, "body"))
                                ? "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8)
                                : image);
            case "/page.html" ->
                send(
                        exchange,
                        200,
                        "text/html",
                        "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8));
            case "/script.js" ->
                send(exchange, 200, "application/javascript", "alert(1)".getBytes(StandardCharsets.UTF_8));
            case "/endless.png" -> endless(exchange, image);
            case "/slow.png" -> slow(exchange, image);
            case "/loop" -> redirect(exchange, "http://127.0.0.1:" + port + "/loop");
            case "/to-metadata" -> redirect(exchange, "http://169.254.169.254/latest/meta.png");
            case "/to-raw" -> redirect(exchange, "http://127.0.0.1:" + rawPort + "/lie/less.png");
            default -> send(exchange, 404, "text/html", "nope".getBytes(StandardCharsets.UTF_8));
        }
    }

    private static String parameter(URI uri, String name) {
        String query = uri.getRawQuery();
        if (query != null) {
            for (String pair : query.split("&")) {
                if (pair.startsWith(name + "=")) {
                    return URLDecoder.decode(pair.substring(name.length() + 1), StandardCharsets.UTF_8);
                }
            }
        }
        return "";
    }

    /** A header value that goes out as the UTF-8 bytes of {@code value}, as PHP sends a header. */
    private static String bytes(String value) {
        return new String(value.getBytes(StandardCharsets.UTF_8), StandardCharsets.ISO_8859_1);
    }

    private static void send(HttpExchange exchange, int status, String type, byte[] body) throws IOException {
        if (type != null && !type.isEmpty()) {
            exchange.getResponseHeaders().set("Content-Type", type);
        }
        exchange.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
        if (body.length > 0) {
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        }
    }

    private static void redirect(HttpExchange exchange, String location) throws IOException {
        exchange.getResponseHeaders().set("Location", location);
        exchange.sendResponseHeaders(302, -1);
    }

    /** The image, then zero bytes until the client goes away, or 64 MB were sent. */
    private static void endless(HttpExchange exchange, byte[] image) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", "image/png");
        exchange.sendResponseHeaders(200, 0);
        byte[] block = new byte[64 * 1024];
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(image);
            for (int i = 0; i < 1024; i++) {
                out.write(block);
            }
        } catch (IOException gone) {
            // the client closed the connection
        }
    }

    /** One byte of the image every half second, for at most a minute. */
    private static void slow(HttpExchange exchange, byte[] image) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", "image/png");
        exchange.sendResponseHeaders(200, 0);
        try (OutputStream out = exchange.getResponseBody()) {
            for (int i = 0; i < 120; i++) {
                out.write(image[i % image.length]);
                out.flush();
                Thread.sleep(500);
            }
        } catch (IOException gone) {
            // the client closed the connection
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static int startRaw(Queue<String> log) {
        try {
            ServerSocket server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
            byte[] image = image();
            Thread accept = new Thread(
                    () -> {
                        while (true) {
                            try {
                                Socket socket = server.accept();
                                Thread answer = new Thread(() -> answerRaw(socket, log, image), "fixture-raw");
                                answer.setDaemon(true);
                                answer.start();
                            } catch (IOException e) {
                                return;
                            }
                        }
                    },
                    "fixture-raw-accept");
            accept.setDaemon(true);
            accept.start();
            return server.getLocalPort();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void answerRaw(Socket socket, Queue<String> log, byte[] image) {
        try (socket) {
            InputStream in = socket.getInputStream();
            StringBuilder head = new StringBuilder();
            int c;
            while (head.length() < 16_384 && !head.toString().endsWith("\r\n\r\n") && (c = in.read()) >= 0) {
                head.append((char) c);
            }
            String[] request = head.toString().split(" ", 3);
            String path = request.length > 1 ? request[1] : "";
            log.add("GET " + path);
            OutputStream out = socket.getOutputStream();
            switch (path) {
                case "/lie/more.png" -> out.write(rawHead(1000));
                case "/lie/less.png" -> out.write(rawHead(50));
                case "/stall.png" -> {
                    Thread.sleep(30_000);
                    return;
                }
                default -> {
                    out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                            .getBytes(StandardCharsets.US_ASCII));
                    return;
                }
            }
            out.write(image);
            out.flush();
        } catch (IOException gone) {
            // the client closed the connection
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static byte[] rawHead(int declared) {
        return ("HTTP/1.1 200 OK\r\nContent-Type: image/png\r\nContent-Length: " + declared
                        + "\r\nConnection: close\r\n\r\n")
                .getBytes(StandardCharsets.US_ASCII);
    }
}
