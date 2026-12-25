package org.quarkword.theme.runtime;

import io.vertx.core.buffer.Buffer;
import io.vertx.core.http.HttpHeaders;
import io.vertx.core.http.HttpMethod;
import io.vertx.core.http.HttpServerResponse;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.EOFException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.channels.ReadableByteChannel;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jboss.logging.Logger;
import org.quarkword.theme.InstalledTheme;
import org.quarkword.theme.ThemeFile;
import org.quarkword.theme.ThemeRegistry;

/**
 * Serves the files of the installed themes under {@code /wp-content/themes/<stylesheet>/<path>}, as a web server
 * serves WordPress's themes folder: {@code GET} and {@code HEAD} only, the whole file (no byte ranges, no conditional
 * requests), with the content type of the file's extension, {@code Content-Length},
 * {@code X-Content-Type-Options: nosniff} and the configured {@code Cache-Control}.
 *
 * <p>The path may follow up to {@value #SITE_SEGMENTS} leading segments ({@code /site2/wp-content/themes/...}), which
 * are not checked to be a site: theme files are the same for every site. The path is taken raw from the request,
 * each segment percent-decoded once as UTF-8; anything after {@code ?} is ignored. The stylesheet is the first segment,
 * or the first two for a theme in a group. Only an indexed file of an installed theme is served, and never one whose
 * path has an empty, {@code .} or {@code ..} segment or a segment starting with a dot, holds a backslash, a NUL or an
 * encoded {@code /}, starts with {@code qute/} or ends in {@code .php} in any case. Every other request under the
 * themes path gets a 404 with an empty body, logged at DEBUG at most; a request outside it is passed on.
 *
 * <p>Files are opened and read on worker threads and sent in chunks as the connection takes them, so a file of any
 * size is streamed. A file of a theme directory is opened by its indexed path and refused unless it is still a regular
 * file whose real path lies inside its theme ({@link ThemeFile#open()}).
 */
@Singleton
public class ThemeAssetRoute {

    /** The most leading segments in front of {@code /wp-content/themes/}. */
    static final int SITE_SEGMENTS = 4;

    /** The longest file path inside a theme the file system resolves; a longer one names no file. */
    static final int PATH_MAX = 4096;

    /** The longest raw path after the themes path looked at: a stylesheet and a file path, every byte escaped. */
    static final int RAW_MAX = 3 * 2 * PATH_MAX;

    static final String NOSNIFF = "nosniff";

    private static final List<String> PREFIX = List.of("wp-content", "themes");

    private static final String OCTET_STREAM = "application/octet-stream";

    /** The most bytes read from a file at a time while sending it. */
    private static final int CHUNK = 64 * 1024;

    private static final Map<String, String> TYPES = Map.ofEntries(
            Map.entry("css", "text/css"),
            Map.entry("js", "text/javascript"),
            Map.entry("json", "application/json"),
            Map.entry("html", "text/html"),
            Map.entry("txt", "text/plain"),
            Map.entry("svg", "image/svg+xml"),
            Map.entry("png", "image/png"),
            Map.entry("gif", "image/gif"),
            Map.entry("jpg", "image/jpeg"),
            Map.entry("jpeg", "image/jpeg"),
            Map.entry("webp", "image/webp"),
            Map.entry("avif", "image/avif"),
            Map.entry("ico", "image/vnd.microsoft.icon"),
            Map.entry("woff2", "font/woff2"),
            Map.entry("woff", "font/woff"),
            Map.entry("ttf", "font/ttf"),
            Map.entry("otf", "font/otf"));

    private static final Logger LOG = Logger.getLogger(ThemeAssetRoute.class);

    @Inject
    ThemeRegistry registry;

    @Inject
    ThemeConfig config;

    void register(@Observes Router router) {
        Optional<String> cacheControl = cacheControl(config.assetCacheControl());
        router.route().method(HttpMethod.GET).method(HttpMethod.HEAD).handler(context -> handle(context, cacheControl));
    }

    /**
     * The {@code Cache-Control} value to send: the configured one, trimmed; none when it is empty. A value holding a
     * control character fails the start, as it could not be sent as a header.
     */
    static Optional<String> cacheControl(Optional<String> configured) {
        if (configured.isEmpty() || configured.get().isBlank()) {
            return Optional.empty();
        }
        String value = configured.get().strip();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < 0x20 || c == 0x7F) {
                throw new IllegalStateException(
                        "quarkword.theme.asset-cache-control must not hold a control character: it is sent as a"
                                + " header");
            }
        }
        return Optional.of(value);
    }

    private void handle(RoutingContext context, Optional<String> cacheControl) {
        Optional<String> raw = rawFile(context.request().path());
        if (raw.isEmpty()) {
            context.next();
            return;
        }
        Optional<ThemeFile> file = servedFile(raw.get());
        if (file.isEmpty()) {
            LOG.debugf("no theme file is served for %s", shown(raw.get()));
            notFound(context);
            return;
        }
        String name = file.get().path();
        context.vertx().executeBlocking(() -> file.get().open(), false).onComplete(opened -> {
            if (opened.failed() || opened.result().isEmpty()) {
                LOG.debugf("theme file %s cannot be opened", name);
                notFound(context);
                return;
            }
            ThemeFile.Opened content = opened.result().get();
            try {
                send(context, name, content, cacheControl);
            } catch (RuntimeException failure) {
                close(content);
                throw failure;
            }
        });
    }

    /** Answers with the opened file, read from its channel and closed once sent or once the answer needs none of it. */
    private static void send(
            RoutingContext context, String name, ThemeFile.Opened file, Optional<String> cacheControl) {
        HttpServerResponse response = context.response();
        response.putHeader(HttpHeaders.CONTENT_TYPE, contentType(name));
        response.putHeader(HttpHeaders.CONTENT_LENGTH, Long.toString(file.size()));
        response.putHeader("X-Content-Type-Options", NOSNIFF);
        cacheControl.ifPresent(value -> response.putHeader(HttpHeaders.CACHE_CONTROL, value));
        if (context.request().method() == HttpMethod.HEAD || file.size() == 0) {
            close(file);
            response.end();
            return;
        }
        new Transfer(context, file).next();
    }

    /**
     * Sends an opened file from its start: each chunk is read on a worker thread and written when the connection
     * takes more, and the file is closed at the end, on a failure or when the client goes away. Exactly one read is in
     * flight at a time and each chunk is written before the next read starts: the state below is touched on the
     * request's event loop only (the read's completion and the drain handler run there), and the drain handler
     * resumes only a transfer that is waiting for it.
     */
    private static final class Transfer {

        private final RoutingContext context;
        private final ThemeFile.Opened file;
        private long remaining;
        private boolean closed;
        private boolean reading;
        private boolean waitingForDrain;

        Transfer(RoutingContext context, ThemeFile.Opened file) {
            this.context = context;
            this.file = file;
            this.remaining = file.size();
            // a close handler set now misses a connection that closed while the file was being opened, so the
            // response is also asked whether it is closed before each chunk is read and once it has been read
            context.response().closeHandler(gone -> finish());
            context.response().exceptionHandler(failure -> finish());
            context.response().drainHandler(drained -> {
                if (waitingForDrain) {
                    waitingForDrain = false;
                    next();
                }
            });
        }

        void next() {
            if (stopped() || reading || waitingForDrain) {
                return;
            }
            reading = true;
            int count = (int) Math.min(CHUNK, remaining);
            context.vertx().executeBlocking(() -> read(count), true).onComplete(read -> {
                reading = false;
                if (stopped()) {
                    return;
                }
                if (read.failed()) {
                    fail();
                    return;
                }
                HttpServerResponse response = context.response();
                remaining -= count;
                if (remaining == 0) {
                    finish();
                    response.end(read.result());
                    return;
                }
                response.write(read.result());
                if (response.writeQueueFull()) {
                    waitingForDrain = true;
                } else {
                    next();
                }
            });
        }

        private Buffer read(int count) throws IOException {
            ByteBuffer chunk = ByteBuffer.allocate(count);
            ReadableByteChannel channel = file.channel();
            while (chunk.hasRemaining()) {
                if (channel.read(chunk) < 0) {
                    throw new EOFException("the theme file is shorter than when it was opened");
                }
            }
            return Buffer.buffer(chunk.array());
        }

        /** Whether the transfer is over: finished, or its response closed because the client went away. */
        private boolean stopped() {
            if (!closed && context.response().closed()) {
                finish();
            }
            return closed;
        }

        /**
         * A read failed: before any byte was sent, a 404 without the file's headers, like every other 404 of the route;
         * after, the connection is closed (the length is wrong).
         */
        private void fail() {
            finish();
            if (!context.response().headWritten()) {
                // the 404 carries none of the file's headers: no type, and no cache lifetime a CDN would keep
                context.response().headers().clear();
                notFound(context);
            } else {
                context.request().connection().close();
            }
        }

        private void finish() {
            if (!closed) {
                closed = true;
                close(file);
            }
        }
    }

    private static void close(ThemeFile.Opened file) {
        try {
            file.close();
        } catch (IOException ignored) {
            // nothing was written through it
        }
    }

    private static void notFound(RoutingContext context) {
        HttpServerResponse response = context.response();
        if (!response.ended()) {
            response.setStatusCode(404).end();
        }
    }

    /**
     * The raw path after {@code /wp-content/themes/} in a request path, which has it first or after up to
     * {@value #SITE_SEGMENTS} leading segments; empty when the path is not below the themes path. The path
     * {@code /wp-content/themes/} itself gives {@code ""}.
     */
    static Optional<String> rawFile(String requestPath) {
        if (requestPath == null || requestPath.isEmpty() || requestPath.charAt(0) != '/') {
            return Optional.empty();
        }
        List<Integer> starts = new ArrayList<>();
        List<String> segments = new ArrayList<>();
        int start = 1;
        while (start <= requestPath.length()) {
            int end = requestPath.indexOf('/', start);
            if (end < 0) {
                end = requestPath.length();
            }
            starts.add(start);
            segments.add(requestPath.substring(start, end));
            start = end + 1;
            if (segments.size() > SITE_SEGMENTS + PREFIX.size()) {
                break;
            }
        }
        for (int offset = 0; offset <= SITE_SEGMENTS; offset++) {
            if (offset + PREFIX.size() >= segments.size()) {
                return Optional.empty();
            }
            if (segments.subList(offset, offset + PREFIX.size()).equals(PREFIX)) {
                return Optional.of(requestPath.substring(starts.get(offset + PREFIX.size())));
            }
        }
        return Optional.empty();
    }

    /**
     * The indexed theme file a raw path after the themes path names, each segment decoded once; empty when the path is
     * refused or names no indexed file of an installed theme. The stylesheet is the first segment when a theme has
     * that name and the file; else the first two segments, for a theme in a group.
     */
    Optional<ThemeFile> servedFile(String raw) {
        Optional<List<String>> decoded = segments(raw);
        if (decoded.isEmpty() || decoded.get().size() < 2) {
            return Optional.empty();
        }
        List<String> names = decoded.get();
        Optional<ThemeFile> single = fileOf(names.get(0), names.subList(1, names.size()));
        if (single.isPresent() || names.size() < 3) {
            return single;
        }
        return fileOf(names.get(0) + "/" + names.get(1), names.subList(2, names.size()));
    }

    private Optional<ThemeFile> fileOf(String stylesheet, List<String> path) {
        Optional<InstalledTheme> theme = registry.find(stylesheet);
        if (theme.isEmpty()) {
            return Optional.empty();
        }
        String name = String.join("/", path);
        if (!servable(name)) {
            return Optional.empty();
        }
        return theme.get().file(name);
    }

    /** Whether a theme's file path may be served at all: not a Qute source, not a PHP file, not too long. */
    static boolean servable(String path) {
        if (path.length() > PATH_MAX || path.startsWith("qute/")) {
            return false;
        }
        return !(path.length() >= 4 && path.regionMatches(true, path.length() - 4, ".php", 0, 4));
    }

    /**
     * The segments of a raw path, each percent-decoded once as UTF-8; empty when the path is too long, an escape is
     * malformed or not UTF-8, or a segment is empty, {@code .} or {@code ..}, starts with a dot, or holds a
     * {@code /} (encoded), a backslash or a NUL.
     */
    static Optional<List<String>> segments(String raw) {
        if (raw.isEmpty() || raw.length() > RAW_MAX) {
            return Optional.empty();
        }
        List<String> segments = new ArrayList<>();
        int start = 0;
        while (start <= raw.length()) {
            int end = raw.indexOf('/', start);
            if (end < 0) {
                end = raw.length();
            }
            Optional<String> segment = percentDecoded(raw.substring(start, end));
            if (segment.isEmpty() || !allowed(segment.get())) {
                return Optional.empty();
            }
            segments.add(segment.get());
            start = end + 1;
        }
        return Optional.of(segments);
    }

    private static boolean allowed(String segment) {
        return !segment.isEmpty()
                && segment.charAt(0) != '.'
                && segment.indexOf('/') < 0
                && segment.indexOf('\\') < 0
                && segment.indexOf('\u0000') < 0;
    }

    /**
     * {@code text} with each {@code %XX} replaced by its byte, read as UTF-8; empty when an escape is malformed or the
     * bytes are not UTF-8 (an overlong form included).
     */
    static Optional<String> percentDecoded(String text) {
        ByteBuffer bytes = ByteBuffer.allocate(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '%') {
                if (i + 2 >= text.length()) {
                    return Optional.empty();
                }
                int high = Character.digit(text.charAt(i + 1), 16);
                int low = Character.digit(text.charAt(i + 2), 16);
                if (high < 0 || low < 0) {
                    return Optional.empty();
                }
                bytes.put((byte) (high * 16 + low));
                i += 2;
            } else if (c <= 0xFF) {
                // the request line's bytes arrive one character each: an unescaped byte is taken as it was sent
                bytes.put((byte) c);
            } else {
                return Optional.empty();
            }
        }
        bytes.flip();
        try {
            CharBuffer chars = StandardCharsets.UTF_8
                    .newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(bytes);
            return Optional.of(chars.toString());
        } catch (CharacterCodingException malformed) {
            return Optional.empty();
        }
    }

    /**
     * The content type of a file path: that of its extension (any case) in the theme file table, else a byte stream.
     */
    static String contentType(String path) {
        int slash = path.lastIndexOf('/');
        int dot = path.lastIndexOf('.');
        if (dot <= slash + 1 || dot == path.length() - 1) {
            return OCTET_STREAM;
        }
        String type = TYPES.get(lowerAscii(path.substring(dot + 1)));
        return type != null ? type : OCTET_STREAM;
    }

    private static String lowerAscii(String text) {
        StringBuilder lower = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            lower.append(c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c);
        }
        return lower.toString();
    }

    /** A raw path for a debug line: at most 200 characters. */
    private static String shown(String raw) {
        return raw.length() <= 200 ? raw : raw.substring(0, 200) + "... (" + raw.length() + " characters)";
    }
}
