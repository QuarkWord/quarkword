package org.quarkword.importwxr.runtime;

import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.OutputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import org.jboss.logging.Logger;
import org.quarkword.importwxr.ImportConfig;
import org.quarkword.media.MimeTypes;
import org.quarkword.outbound.FetchException;
import org.quarkword.outbound.FetchLimits;
import org.quarkword.outbound.FetchResponse;
import org.quarkword.outbound.SafeFetcher;

/**
 * Downloads an attachment's file as WordPress's importer does, through the outbound module's safe fetcher with the
 * import's own bounds: {@code quarkword.import.fetch.timeout} for the whole exchange, five redirects, each checked
 * again, at most one byte more than the largest file taken, and {@code quarkword.import.fetch.allowed-hosts} as the
 * hosts that may resolve to a private or loopback address. The bounds are built when the application starts: a host
 * entry that is no host fails the start.
 *
 * <p>A URL is asked for as WordPress's HTTP library asks for it: what a URL may not hold as it is (a space, {@code [ ]
 * { } ^ " | < >}, a backtick, a {@code %} that starts no escape, and every character outside ASCII, as UTF-8) is
 * percent-encoded first ({@link #encoded}). The URL as the export writes it stays the attachment's URL everywhere else.
 *
 * <p>A download fails, with the reason WordPress's importer gives where it has one, when the URL is refused or the
 * exchange fails ({@code Request failed due to an error: … (http_request_failed)}), when the answer is not a 200
 * ({@code Remote server returned the following unexpected result: Not Found (404)}), when it is empty ({@code Zero
 * size file downloaded}), when it holds another size than its {@code Content-Length} says ({@code Downloaded file has
 * incorrect size}), and when it is larger than allowed ({@code Remote file is too large, limit is 10 MB}).
 *
 * <p>The file's name is found as the importer finds it ({@link #fileName}).
 */
@ApplicationScoped
public class AttachmentFetcher {

    private static final Logger LOG = Logger.getLogger(AttachmentFetcher.class);

    /** How many redirects a download follows, as WordPress's safe request does. */
    static final int MAX_REDIRECTS = 5;

    /** The longest URL fetched, and kept for the fix-ups, in characters. */
    static final int MAX_URL = Attachments.MAX_URL;

    static final String ZERO_SIZE = "Zero size file downloaded";

    static final String INCORRECT_SIZE = "Downloaded file has incorrect size";

    private static final String HOSTS_KEY = "quarkword.import.fetch.allowed-hosts";

    private static final String TIMEOUT_KEY = "quarkword.import.fetch.timeout";

    /** The reason phrases of the statuses a file server answers with, as WordPress names them. */
    private static final Map<Integer, String> STATUS = Map.ofEntries(
            Map.entry(201, "Created"),
            Map.entry(202, "Accepted"),
            Map.entry(204, "No Content"),
            Map.entry(206, "Partial Content"),
            Map.entry(300, "Multiple Choices"),
            Map.entry(301, "Moved Permanently"),
            Map.entry(302, "Found"),
            Map.entry(303, "See Other"),
            Map.entry(304, "Not Modified"),
            Map.entry(307, "Temporary Redirect"),
            Map.entry(308, "Permanent Redirect"),
            Map.entry(400, "Bad Request"),
            Map.entry(401, "Unauthorized"),
            Map.entry(403, "Forbidden"),
            Map.entry(404, "Not Found"),
            Map.entry(405, "Method Not Allowed"),
            Map.entry(406, "Not Acceptable"),
            Map.entry(408, "Request Timeout"),
            Map.entry(410, "Gone"),
            Map.entry(429, "Too Many Requests"),
            Map.entry(451, "Unavailable For Legal Reasons"),
            Map.entry(500, "Internal Server Error"),
            Map.entry(501, "Not Implemented"),
            Map.entry(502, "Bad Gateway"),
            Map.entry(503, "Service Unavailable"),
            Map.entry(504, "Gateway Timeout"));

    @Inject
    SafeFetcher fetcher;

    @Inject
    ImportConfig config;

    @Inject
    MimeTypes mimeTypes;

    private volatile FetchLimits limits;

    /**
     * A download: the file it filled and the name it gives it, or why there is none.
     *
     * @param url the URL asked for
     * @param finalUrl the URL that answered, after redirects; null when none answered
     * @param file the downloaded file; null when the download failed
     * @param name the file's name, as sent or as the URL has it; null when the download failed
     * @param failure the reason of a failed download; null otherwise
     * @param size the file's size in bytes; 0 when the download failed
     * @param sha256 the SHA-256 of the file's content, in hex; null when the download failed
     * @param unreachable whether the download failed because the host could not be connected to, or did not answer
     *     in time
     */
    record Download(
            String url,
            String finalUrl,
            Path file,
            String name,
            String failure,
            long size,
            String sha256,
            boolean unreachable) {

        static Download failed(String url, String finalUrl, String failure) {
            return new Download(url, finalUrl, null, null, failure, 0, null, false);
        }

        /** A download that was not tried, or that got no answer. */
        static Download unreachable(String url, String failure) {
            return new Download(url, null, null, null, failure, 0, null, true);
        }

        /** Whether a server answered, with a file or without: the host is there. */
        boolean answered() {
            return finalUrl != null;
        }
    }

    void onStart(@Observes StartupEvent event) {
        limits();
    }

    /** The bounds of a download, less its size. */
    private FetchLimits limits() {
        FetchLimits built = limits;
        if (built == null) {
            built = bounds(
                    config.fetch().timeout(), config.fetch().allowedHosts().orElse(List.of()));
            limits = built;
        }
        return built;
    }

    /**
     * The bounds of a download, less its size, from the configured time and hosts.
     *
     * @throws IllegalStateException naming the configuration key, for a time that is not more than zero and for a
     *     host entry that is no host
     */
    static FetchLimits bounds(Duration timeout, List<String> allowedHosts) {
        FetchLimits built;
        try {
            built = new FetchLimits(timeout, MAX_REDIRECTS, 0);
        } catch (IllegalArgumentException invalid) {
            throw new IllegalStateException(TIMEOUT_KEY + ": " + invalid.getMessage(), invalid);
        }
        try {
            return built.withPrivateHosts(new HashSet<>(allowedHosts));
        } catch (IllegalArgumentException invalid) {
            throw new IllegalStateException(HOSTS_KEY + ": " + invalid.getMessage(), invalid);
        }
    }

    /**
     * Downloads {@code url} into {@code target}, an existing file, which is the download's file when it succeeds. A
     * file of more than {@code cap} bytes fails.
     */
    Download fetch(String url, Path target, long cap) {
        if (url.isEmpty() || url.length() > MAX_URL) {
            return Download.failed(url, null, requestFailed(FetchException.REFUSED_MESSAGE));
        }
        URI uri;
        try {
            uri = new URI(encoded(url));
        } catch (URISyntaxException noUrl) {
            return Download.failed(url, null, requestFailed(FetchException.REFUSED_MESSAGE));
        }
        if (cap <= 0) {
            return Download.failed(url, null, tooLarge(Math.max(0, cap)));
        }
        FetchLimits bounds = limits();
        // one byte more than a file may have: a body cut there is a file too large
        long maxBytes = cap == Long.MAX_VALUE ? cap : cap + 1;
        String finalUrl = null;
        try (FetchResponse response = fetcher.get(
                uri, new FetchLimits(bounds.timeout(), bounds.maxRedirects(), maxBytes, bounds.privateHosts()))) {
            // the URL that answered: the export's own text for the URL asked for, the server's for a redirect's target
            finalUrl = response.url().equals(uri) ? url : response.url().toString();
            if (response.status() != 200) {
                return Download.failed(
                        url,
                        finalUrl,
                        "Remote server returned the following unexpected result: "
                                + STATUS.getOrDefault(response.status(), "") + " (" + response.status() + ")");
            }
            long size;
            MessageDigest digest = sha256();
            try (OutputStream out = new DigestOutputStream(Files.newOutputStream(target), digest)) {
                size = response.body().transferTo(out);
            }
            if (size == 0) {
                return Download.failed(url, finalUrl, ZERO_SIZE);
            }
            if (response.header("Content-Encoding").isEmpty()
                    && declaredLength(response.header("Content-Length"))
                            .filter(length -> length != size)
                            .isPresent()) {
                return Download.failed(url, finalUrl, INCORRECT_SIZE);
            }
            if (size > cap) {
                return Download.failed(url, finalUrl, tooLarge(cap));
            }
            List<String> types = response.header("Content-Type");
            String name = fileName(
                    url,
                    response.header("Content-Disposition"),
                    types.isEmpty() ? null : types.get(0),
                    this::extensionOf);
            return new Download(
                    url, finalUrl, target, name, null, size, HexFormat.of().formatHex(digest.digest()), false);
        } catch (FetchException failure) {
            LOG.debugf(failure, "an attachment could not be fetched (%s)", failure.kind());
            if (failure.kind() == FetchException.Kind.CONNECT || failure.kind() == FetchException.Kind.TIMEOUT) {
                return Download.unreachable(url, reason(failure, cap));
            }
            return Download.failed(url, finalUrl, reason(failure, cap));
        } catch (IOException | RuntimeException failure) {
            LOG.debugf(failure, "an attachment could not be fetched");
            return Download.failed(url, finalUrl, requestFailed("The download failed."));
        }
    }

    private String reason(FetchException failure, long cap) {
        return switch (failure.kind()) {
            case REFUSED_URL, REFUSED_REDIRECT -> requestFailed(FetchException.REFUSED_MESSAGE);
            case TOO_LARGE -> tooLarge(cap);
            case TIMEOUT ->
                requestFailed("Operation timed out after " + limits().timeout().toMillis() + " milliseconds.");
            case DNS -> requestFailed("Could not resolve host.");
            case CONNECT -> requestFailed("Could not connect to the server.");
            case TLS -> requestFailed("The secure connection failed.");
            case IO -> requestFailed("The download failed.");
        };
    }

    /**
     * The URL as it is asked for, percent-encoded as WordPress's HTTP library encodes what a URL may not hold as it
     * is: a space, {@code [ ] { } ^ " | < >}, a backtick, a {@code %} that two hex digits do not follow, and every
     * character outside ASCII, as its UTF-8 bytes. Everything else stays: escapes the URL already has, {@code &amp;}
     * in a query, the letter case of its scheme. A control character and a backslash stay too, and make it no URL.
     */
    static String encoded(String url) {
        StringBuilder out = null;
        int length = url.length();
        for (int i = 0; i < length; ) {
            int c = url.codePointAt(i);
            int next = i + Character.charCount(c);
            boolean encode;
            if (c == '%') {
                encode = !(i + 2 < length && hex(url.charAt(i + 1)) && hex(url.charAt(i + 2)));
            } else {
                encode = c >= 0x80 || ENCODED.indexOf(c) >= 0;
            }
            if (encode) {
                if (out == null) {
                    out = new StringBuilder(length + 16).append(url, 0, i);
                }
                // an unpaired surrogate has no UTF-8 form: it is written as the replacement character's
                String text = Character.isSurrogate((char) c) && next == i + 1 ? "\uFFFD" : url.substring(i, next);
                for (byte b : text.getBytes(StandardCharsets.UTF_8)) {
                    out.append('%')
                            .append(Character.toUpperCase(Character.forDigit((b >> 4) & 0xF, 16)))
                            .append(Character.toUpperCase(Character.forDigit(b & 0xF, 16)));
                }
            } else if (out != null) {
                out.appendCodePoint(c);
            }
            i = next;
        }
        return out == null ? url : out.toString();
    }

    /** The ASCII characters {@link #encoded} encodes, besides a stray {@code %}. */
    private static final String ENCODED = " \"<>[]^`{|}";

    private static boolean hex(char c) {
        return (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
    }

    /**
     * The host a URL names, with its port ({@code files.example.test:80}), in lower case; empty for a text that
     * names none.
     */
    static Optional<String> hostOf(String url) {
        if (url.isEmpty() || url.length() > MAX_URL) {
            return Optional.empty();
        }
        try {
            URI uri = new URI(encoded(url));
            String host = uri.getHost();
            String scheme = uri.getScheme();
            if (host == null || scheme == null) {
                return Optional.empty();
            }
            int port = uri.getPort() >= 0 ? uri.getPort() : scheme.equalsIgnoreCase("https") ? 443 : 80;
            return Optional.of(host.toLowerCase(Locale.ROOT) + ":" + port);
        } catch (URISyntaxException noUrl) {
            return Optional.empty();
        }
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static String requestFailed(String message) {
        return "Request failed due to an error: " + message + " (http_request_failed)";
    }

    private static String tooLarge(long cap) {
        return "Remote file is too large, limit is " + sizeFormat(cap);
    }

    private static Optional<Long> declaredLength(List<String> values) {
        if (values.size() != 1) {
            return Optional.empty();
        }
        String value = values.get(0).trim();
        if (value.isEmpty() || value.length() > 18) {
            return Optional.empty();
        }
        for (int i = 0; i < value.length(); i++) {
            if (value.charAt(i) < '0' || value.charAt(i) > '9') {
                return Optional.empty();
            }
        }
        return Optional.of(Long.parseLong(value));
    }

    /** The first extension of the type {@code mimeType}, compared as written, among the types the site knows. */
    private Optional<String> extensionOf(String mimeType) {
        for (Map.Entry<String, String> pattern : mimeTypes.patterns()) {
            if (pattern.getValue().equals(mimeType)) {
                String extensions = pattern.getKey();
                int bar = extensions.indexOf('|');
                return Optional.of(bar < 0 ? extensions : extensions.substring(0, bar));
            }
        }
        return Optional.empty();
    }

    /**
     * The name of a downloaded file, as WordPress's importer names it:
     *
     * <ol>
     *   <li>the last segment of the URL's path as it stands (escapes kept, slashes at the end dropped, the query and
     *       the fragment ignored); for a URL without one, the MD5 of the URL in hex;
     *   <li>replaced by the {@code filename} of a {@code Content-Disposition} header, read as the importer reads it:
     *       the header is cut at each {@code ;}, a part named exactly {@code filename} gives its value without
     *       surrounding blanks and without any {@code "}, an empty value gives nothing, and the last one of the last
     *       header counts; {@code filename*} is not read. A name sent as UTF-8 bytes is read as UTF-8, as PHP holds
     *       it, although HTTP hands header bytes over one character each;
     *   <li>a name without extension gets the first extension of the {@code Content-Type}, compared as the header
     *       writes it: {@code image/png} gives {@code png}, {@code image/png; charset=binary} gives none.
     * </ol>
     *
     * <p>The name is not cleaned here: the media library does that when it stores the file.
     *
     * @param dispositions the {@code Content-Disposition} header values, in order
     * @param contentType the {@code Content-Type} header value, or null
     * @param extensionOf the first extension of a MIME type, when the site knows the type
     */
    static String fileName(
            String url, List<String> dispositions, String contentType, Function<String, Optional<String>> extensionOf) {
        String name = urlName(url);
        if (name.isEmpty()) {
            name = md5(url);
        }
        for (String received : dispositions) {
            String header = asSent(received);
            int start = 0;
            while (start <= header.length()) {
                int end = header.indexOf(';', start);
                if (end < 0) {
                    end = header.length();
                }
                int equals = header.indexOf('=', start, end);
                if (equals >= 0 && header.substring(start, equals).trim().equals("filename")) {
                    String value = header.substring(equals + 1, end).trim().replace("\"", "");
                    if (!value.isEmpty()) {
                        name = value;
                    }
                }
                start = end + 1;
            }
        }
        int dot = name.lastIndexOf('.');
        if ((dot < 0 || dot == name.length() - 1) && contentType != null) {
            Optional<String> extension = extensionOf.apply(contentType);
            if (extension.isPresent()) {
                name = name + "." + extension.get();
            }
        }
        return name;
    }

    /**
     * A header value as its sender wrote it: a value whose characters are all single bytes, and whose bytes are
     * UTF-8 text, is that text; any other value is itself.
     */
    private static String asSent(String header) {
        boolean ascii = true;
        for (int i = 0; i < header.length(); i++) {
            char c = header.charAt(i);
            if (c > 0xFF) {
                return header;
            }
            ascii &= c < 0x80;
        }
        if (ascii) {
            return header;
        }
        try {
            return StandardCharsets.UTF_8
                    .newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(header.getBytes(StandardCharsets.ISO_8859_1)))
                    .toString();
        } catch (CharacterCodingException notUtf8) {
            return header;
        }
    }

    /** The last segment of the URL's path, read without parsing more of the URL than its parts' ends. */
    private static String urlName(String url) {
        int end = url.length();
        int fragment = url.indexOf('#');
        if (fragment >= 0) {
            end = fragment;
        }
        int query = url.indexOf('?');
        if (query >= 0 && query < end) {
            end = query;
        }
        int scheme = url.indexOf("://");
        int pathStart = 0;
        if (scheme >= 0 && scheme < end) {
            pathStart = url.indexOf('/', scheme + 3);
            if (pathStart < 0 || pathStart >= end) {
                return "";
            }
        }
        while (end > pathStart && url.charAt(end - 1) == '/') {
            end--;
        }
        int slash = url.lastIndexOf('/', end - 1);
        return url.substring(Math.max(pathStart, slash + 1), end);
    }

    private static String md5(String text) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("MD5").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /**
     * A number of bytes as WordPress's {@code size_format} writes it without decimals: the largest unit the number
     * reaches, rounded, with a comma between thousands ({@code 1,023 B}, {@code 2 KB}, {@code 10 MB}).
     */
    static String sizeFormat(long bytes) {
        String[] units = {"B", "KB", "MB", "GB", "TB", "PB", "EB"};
        int unit = 0;
        long size = 1;
        while (unit < units.length - 1 && bytes / size >= 1024) {
            size *= 1024;
            unit++;
        }
        long whole = bytes / size;
        if (2 * (bytes % size) >= size) {
            whole++;
        }
        return String.format(Locale.ROOT, "%,d", whole) + " " + units[unit];
    }
}
