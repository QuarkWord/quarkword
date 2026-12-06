package org.quarkword.outbound;

import java.time.Duration;
import java.util.HashSet;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * The bounds of one fetch.
 *
 * @param timeout the whole exchange, redirects and body included; more than zero
 * @param maxRedirects how many redirects are followed; the 3xx answer after them is returned as is
 * @param maxBytes the most body bytes (after decompression) the response may have
 * @param privateHosts the hosts this fetch may reach on a private or loopback address, each {@code host} or
 *     {@code host:port}, lower case; see {@link #withPrivateHosts}
 */
public record FetchLimits(Duration timeout, int maxRedirects, long maxBytes, Set<String> privateHosts) {

    public FetchLimits {
        Objects.requireNonNull(timeout, "timeout");
        if (timeout.isNegative() || timeout.isZero()) {
            throw new IllegalArgumentException("the timeout must be more than zero: " + timeout);
        }
        if (maxRedirects < 0) {
            throw new IllegalArgumentException("maxRedirects must not be negative: " + maxRedirects);
        }
        if (maxBytes < 0) {
            throw new IllegalArgumentException("maxBytes must not be negative: " + maxBytes);
        }
        privateHosts = normalized(privateHosts);
    }

    /** Limits that let no host reach a private address. */
    public FetchLimits(Duration timeout, int maxRedirects, long maxBytes) {
        this(timeout, maxRedirects, maxBytes, Set.of());
    }

    /**
     * These limits with {@code hosts} as the hosts that may resolve to a private or loopback address.
     *
     * <p>An entry is a host name or IPv4 literal ({@code lan.example}, {@code 192.168.1.20}), or one with a port
     * ({@code 127.0.0.1:8099}), compared ignoring case with the URL's host exactly as written (so {@code 2130706433}
     * is not {@code 127.0.0.1}, nor {@code www.lan.example} {@code lan.example}). For a URL whose host is listed, the
     * address rule lets through private (10/8, 172.16/12, 192.168/16, {@code fc00::/7}) and loopback (127/8,
     * {@code ::1}) addresses, and an IPv4-mapped IPv6 address of those; a {@code host:port} entry, matched with the
     * URL's port, also lets that port through when it is not among the allowed ports. Link-local addresses (the cloud
     * metadata address 169.254.169.254 among them), unspecified, multicast, broadcast and every other non-public
     * address stay refused whatever the list says, and so do user information, IPv6 literals and schemes other than
     * {@code http} and {@code https}. Each redirect target is checked against the same list.
     *
     * @throws IllegalArgumentException for an entry that is not a host of dot-separated labels, each of letters,
     *     digits and hyphens neither first nor last in the label, optionally followed by {@code :} and a port from 1
     *     to 65535 (at most five digits)
     */
    public FetchLimits withPrivateHosts(Set<String> hosts) {
        return new FetchLimits(timeout, maxRedirects, maxBytes, hosts);
    }

    /** Whether {@code host} (a URL's host) on {@code port} is listed, by its host alone or with that port. */
    boolean lists(String host, int port) {
        if (privateHosts.isEmpty()) {
            return false;
        }
        String lower = host.toLowerCase(Locale.ROOT);
        return privateHosts.contains(lower) || listsPort(lower, port);
    }

    /** Whether {@code host} (a URL's host) is listed with {@code port}. */
    boolean listsPort(String host, int port) {
        return !privateHosts.isEmpty() && privateHosts.contains(host.toLowerCase(Locale.ROOT) + ":" + port);
    }

    private static Set<String> normalized(Set<String> hosts) {
        Objects.requireNonNull(hosts, "privateHosts");
        if (hosts.isEmpty()) {
            return Set.of();
        }
        Set<String> lower = new HashSet<>(hosts.size() * 2);
        for (String entry : hosts) {
            Objects.requireNonNull(entry, "a private host");
            lower.add(validated(entry).toLowerCase(Locale.ROOT));
        }
        return Set.copyOf(lower);
    }

    private static String validated(String entry) {
        int colon = entry.indexOf(':');
        String host = colon < 0 ? entry : entry.substring(0, colon);
        // labels of letters, digits and inner hyphens, as host names are; any other host never reaches the list,
        // since a URL holding it has no host to compare
        int labelStart = 0;
        for (int i = 0; i <= host.length(); i++) {
            char c = i == host.length() ? '.' : host.charAt(i);
            if (c == '.') {
                if (i == labelStart || host.charAt(labelStart) == '-' || host.charAt(i - 1) == '-') {
                    throw invalid(entry);
                }
                labelStart = i + 1;
            } else if (!((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '-')) {
                throw invalid(entry);
            }
        }
        if (colon >= 0) {
            String port = entry.substring(colon + 1);
            if (port.isEmpty() || port.length() > 5) {
                throw invalid(entry);
            }
            int value = 0;
            for (int i = 0; i < port.length(); i++) {
                char c = port.charAt(i);
                if (c < '0' || c > '9') {
                    throw invalid(entry);
                }
                value = value * 10 + (c - '0');
            }
            if (value < 1 || value > 65_535) {
                throw invalid(entry);
            }
            // a port written with leading zeros names the port a URL gives without them
            return host + ":" + value;
        }
        return entry;
    }

    private static IllegalArgumentException invalid(String entry) {
        return new IllegalArgumentException("a private host is a host or host:port, not \"" + entry + "\"");
    }
}
