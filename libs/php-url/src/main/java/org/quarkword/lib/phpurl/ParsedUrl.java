package org.quarkword.lib.phpurl;

import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * The parts of a URL as PHP's {@code parse_url} gives them. A part the URL does not have is empty; a part it has may
 * be the empty string (the query of {@code "/a?"} is {@code ""}). Every text part is a byte string (one {@code char}
 * per byte) with PHP's control-character replacement applied: each byte below 0x20 and 0x7F reads as {@code _}.
 */
public record ParsedUrl(
        Optional<String> scheme,
        Optional<String> host,
        OptionalInt port,
        Optional<String> user,
        Optional<String> pass,
        Optional<String> path,
        Optional<String> query,
        Optional<String> fragment) {

    public ParsedUrl {
        Objects.requireNonNull(scheme, "scheme");
        Objects.requireNonNull(host, "host");
        Objects.requireNonNull(port, "port");
        Objects.requireNonNull(user, "user");
        Objects.requireNonNull(pass, "pass");
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(query, "query");
        Objects.requireNonNull(fragment, "fragment");
    }
}
