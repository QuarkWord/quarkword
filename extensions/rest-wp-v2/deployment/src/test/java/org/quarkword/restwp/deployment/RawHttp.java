package org.quarkword.restwp.deployment;

import io.restassured.RestAssured;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * HTTP/1.1 requests sent byte for byte, for request targets an HTTP client would normalize (dot segments, double
 * slashes, encoded slashes).
 */
public final class RawHttp {

    /** The status line's code and the rest of the response as text. */
    public record Reply(int status, String text) {}

    private RawHttp() {}

    public static Reply get(String target) {
        return send("GET " + target + " HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n");
    }

    /** A GET of {@code target} as sent, with {@code Authorization: Bearer <bearer>} unless it is null. */
    public static Reply get(String target, String bearer) {
        return send("GET " + target + " HTTP/1.1\r\nHost: localhost\r\n"
                + (bearer == null ? "" : "Authorization: Bearer " + bearer + "\r\n") + "Connection: close\r\n\r\n");
    }

    /** The reply's body, its chunks joined when it came chunked, read as UTF-8. */
    public static String body(Reply reply) {
        String text = reply.text();
        int end = text.indexOf("\r\n\r\n");
        String head = text.substring(0, end).toLowerCase(Locale.ROOT);
        String rest = text.substring(end + 4);
        if (head.contains("transfer-encoding: chunked")) {
            StringBuilder joined = new StringBuilder();
            int at = 0;
            while (true) {
                int line = rest.indexOf("\r\n", at);
                int size = Integer.parseInt(rest.substring(at, line).trim(), 16);
                if (size == 0) {
                    break;
                }
                joined.append(rest, line + 2, line + 2 + size);
                at = line + 2 + size + 2;
            }
            rest = joined.toString();
        }
        return new String(rest.getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8);
    }

    /** The value of the reply's header {@code name} (compared ignoring case), or null. */
    public static String header(Reply reply, String name) {
        String text = reply.text();
        String head = text.substring(0, text.indexOf("\r\n\r\n"));
        for (String line : head.split("\r\n")) {
            int colon = line.indexOf(':');
            if (colon > 0 && line.substring(0, colon).trim().equalsIgnoreCase(name)) {
                return line.substring(colon + 1).trim();
            }
        }
        return null;
    }

    public static Reply send(String request) {
        try (Socket socket = new Socket("localhost", RestAssured.port)) {
            socket.setSoTimeout(10_000);
            OutputStream out = socket.getOutputStream();
            out.write(request.getBytes(StandardCharsets.ISO_8859_1));
            out.flush();
            InputStream in = socket.getInputStream();
            ByteArrayOutputStream reply = new ByteArrayOutputStream();
            in.transferTo(reply);
            String text = reply.toString(StandardCharsets.ISO_8859_1);
            int space = text.indexOf(' ');
            return new Reply(Integer.parseInt(text.substring(space + 1, space + 4)), text);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
