package org.quarkword.outbound.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.outbound.FetchException;
import org.quarkword.outbound.FetchLimits;
import org.quarkword.outbound.FetchResponse;
import org.quarkword.outbound.SafeFetcher;

/**
 * A caller's list of private hosts: a listed host may resolve to a private or loopback address, a listed
 * {@code host:port} may also use a port outside the allowed ones, and nothing lifts link-local, unspecified,
 * multicast or broadcast addresses. The global address rule stays on, so everything unlisted is refused as before.
 */
class PrivateHostsTest {

    static final LocalServers SERVERS = LocalServers.get();

    static final Duration LIMIT = Duration.ofSeconds(10);

    // only the HTTPS server's port is allowed: the plain server's port is reachable through a host:port entry alone
    @RegisterExtension
    static final QuarkusExtensionTest app = new QuarkusExtensionTest()
            .withApplicationRoot(jar -> jar.addClasses(MappedResolver.class, LocalServers.class))
            .overrideRuntimeConfigKey("quarkword.outbound.allowed-ports", Integer.toString(SERVERS.pinnedPort()));

    @Inject
    SafeFetcher fetcher;

    @Inject
    MappedResolver resolver;

    static int http() {
        return SERVERS.httpPort();
    }

    static FetchLimits listing(String... hosts) {
        return new FetchLimits(Duration.ofSeconds(5), 5, 1024 * 1024).withPrivateHosts(Set.of(hosts));
    }

    private void assertRefused(String url, FetchLimits limits, FetchException.Kind kind) {
        assertThat(fetcher.allowed(url, limits)).as(url).isFalse();
        assertThatThrownBy(() -> fetcher.get(URI.create(url), limits))
                .as(url)
                .isInstanceOfSatisfying(FetchException.class, e -> {
                    assertThat(e.kind()).isEqualTo(kind);
                    assertThat(e.getMessage()).isEqualTo(FetchException.REFUSED_MESSAGE);
                });
    }

    private String body(String url, FetchLimits limits) throws IOException {
        try (FetchResponse response = fetcher.get(URI.create(url), limits)) {
            assertThat(response.status()).as(url).isEqualTo(200);
            return new String(response.body().readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void aListedHostAndPortReachesLoopback() throws IOException {
        FetchLimits limits = listing("127.0.0.1:" + http());
        assertThat(body("http://127.0.0.1:" + http() + "/ok", limits)).isEqualTo("hello local");
        // without the list, the same URL is refused as before
        assertRefused(
                "http://127.0.0.1:" + http() + "/ok",
                new FetchLimits(Duration.ofSeconds(5), 5, 1024),
                FetchException.Kind.REFUSED_URL);
        assertThat(fetcher.allowed("http://127.0.0.1:" + http() + "/ok")).isFalse();
    }

    @Test
    void hostsAreComparedIgnoringCase() throws IOException {
        // the test resolver's table is exact, where DNS ignores case
        resolver.map("lan.TEST", "127.0.0.1");
        assertThat(listing("LAN.Test:" + http()).privateHosts()).containsExactly("lan.test:" + http());
        assertThat(body("http://lan.TEST:" + http() + "/ok", listing("LAN.Test:" + http())))
                .isEqualTo("hello local");
    }

    @Test
    void anotherPortOfAListedHostIsRefused() {
        int before = SERVERS.sentinelConnections();
        assertRefused(
                "http://127.0.0.1:" + SERVERS.sentinelPort() + "/",
                listing("127.0.0.1:" + http()),
                FetchException.Kind.REFUSED_URL);
        assertThat(SERVERS.sentinelConnections()).isEqualTo(before);
    }

    @Test
    void aHostEntryKeepsThePortRule() {
        resolver.map("lan.test", "127.0.0.1");
        FetchLimits limits = listing("lan.test");
        // the plain server's port is not allowed, and a host entry does not allow it
        assertRefused("http://lan.test:" + http() + "/ok", limits, FetchException.Kind.REFUSED_URL);
        // the HTTPS server's port is allowed: the URL passes, and the fetch fails later, at the certificate
        String https = "https://lan.test:" + SERVERS.pinnedPort() + "/";
        assertThat(fetcher.allowed(https, limits)).isTrue();
        assertThatThrownBy(() -> fetcher.get(URI.create(https), limits))
                .isInstanceOfSatisfying(
                        FetchException.class, e -> assertThat(e.kind()).isEqualTo(FetchException.Kind.TLS));
    }

    @Test
    void theLiftedRangesArePrivateAndLoopbackOnly() {
        String[] lifted = {
            "10.0.0.5",
            "10.255.255.255",
            "172.16.0.1",
            "172.31.255.254",
            "192.168.1.1",
            "127.0.0.1",
            "127.255.255.254",
            "::1",
            "fc00::1",
            "fdff:ffff::1",
        };
        for (String address : lifted) {
            resolver.map("lan.test", address);
            assertThat(fetcher.allowed("https://lan.test:" + SERVERS.pinnedPort() + "/", listing("lan.test")))
                    .as(address)
                    .isTrue();
        }
        resolver.map("lan.test", mappedIpv6(10, 0, 0, 5));
        assertThat(fetcher.allowed("https://lan.test:" + SERVERS.pinnedPort() + "/", listing("lan.test")))
                .as("::ffff:10.0.0.5")
                .isTrue();
    }

    @Test
    void linkLocalUnspecifiedMulticastAndBroadcastAreNeverLifted() {
        String[] never = {
            "169.254.169.254",
            "169.254.0.1",
            "0.0.0.0",
            "0.1.2.3",
            "224.0.0.1",
            "239.255.255.250",
            "255.255.255.255",
            "240.0.0.1",
            "100.64.0.1",
            "198.18.0.1",
            "fe80::1",
            "febf::1",
            "fd00:ec2::254",
            "fd20:ce::254",
            "::",
            "ff02::1",
            "fec0::1",
            "::7f00:1",
            "64:ff9b::a00:5",
            "64:ff9b:1::a00:5",
            "2002:a00:5::1",
        };
        for (String address : never) {
            resolver.map("meta.test", address);
            for (String entry : List.of("meta.test", "meta.test:" + SERVERS.pinnedPort())) {
                assertRefused(
                        "https://meta.test:" + SERVERS.pinnedPort() + "/latest/meta-data/",
                        listing(entry),
                        FetchException.Kind.REFUSED_URL);
            }
        }
        for (InetAddress mapped : List.of(mappedIpv6(169, 254, 169, 254), mappedIpv6(0, 0, 0, 0))) {
            resolver.map("meta.test", mapped);
            assertRefused(
                    "https://meta.test:" + SERVERS.pinnedPort() + "/",
                    listing("meta.test"),
                    FetchException.Kind.REFUSED_URL);
        }
        // the address itself listed is not lifted either
        assertRefused(
                "http://169.254.169.254:" + SERVERS.pinnedPort() + "/",
                listing("169.254.169.254", "169.254.169.254:" + SERVERS.pinnedPort()),
                FetchException.Kind.REFUSED_URL);
    }

    @Test
    void oneAddressThatIsNeverLiftedRefusesTheHost() {
        resolver.map("mix.test", "10.0.0.5", "169.254.169.254");
        assertRefused(
                "https://mix.test:" + SERVERS.pinnedPort() + "/", listing("mix.test"), FetchException.Kind.REFUSED_URL);
    }

    @Test
    void anUnlistedHostStaysRefused() {
        resolver.map("other.test", "10.0.0.5");
        resolver.map("lan.test.", "10.0.0.5");
        resolver.map("sub.lan.test", "10.0.0.5");
        for (String host : List.of("other.test", "lan.test.", "sub.lan.test")) {
            assertRefused(
                    "https://" + host + ":" + SERVERS.pinnedPort() + "/",
                    listing("lan.test"),
                    FetchException.Kind.REFUSED_URL);
        }
    }

    @Test
    void otherSpellingsOfAListedAddressAreOtherHosts() {
        // a resolver that reads every spelling as 127.0.0.1, as inet_aton does
        List<String> spellings =
                List.of("2130706433", "0177.0.0.1", "0x7f.0.0.1", "0x7f000001", "127.1", "127.0.0.01", "017700000001");
        for (String spelling : spellings) {
            resolver.map(spelling, "127.0.0.1");
            assertRefused(
                    "https://" + spelling + ":" + SERVERS.pinnedPort() + "/",
                    listing("127.0.0.1:" + SERVERS.pinnedPort(), "127.0.0.1"),
                    FetchException.Kind.REFUSED_URL);
        }
    }

    @Test
    void ipv6LiteralsSchemesAndUserInfoStayRefused() {
        resolver.map("lan.test", "127.0.0.1");
        FetchLimits limits = listing("lan.test:" + http(), "lan.test");
        for (String url : List.of(
                "http://[::1]:" + http() + "/",
                "http://[::ffff:127.0.0.1]:" + http() + "/",
                "ftp://lan.test:" + http() + "/",
                "file://lan.test/etc/passwd",
                "http://user@lan.test:" + http() + "/ok",
                "http://user:pw@lan.test:" + http() + "/ok")) {
            assertRefused(url, limits, FetchException.Kind.REFUSED_URL);
        }
    }

    @Test
    void redirectsAreCheckedAgainstTheSameList() throws IOException {
        resolver.map("lan.test", "127.0.0.1");
        FetchLimits limits = listing("lan.test:" + http());
        String from = "http://lan.test:" + http() + "/redirect?";
        // to the listed host: followed
        assertThat(body(from + "http://lan.test:" + http() + "/ok", limits)).isEqualTo("hello local");
        // to an unlisted private address, to the listed host's address under another name, to the metadata address
        for (String target : List.of(
                "https://10.0.0.6:" + SERVERS.pinnedPort() + "/",
                "https://127.0.0.1:" + SERVERS.pinnedPort() + "/",
                "https://169.254.169.254:" + SERVERS.pinnedPort() + "/latest/meta-data/",
                "http://lan.test:" + SERVERS.sentinelPort() + "/",
                "ftp://lan.test:" + http() + "/",
                "http://user@lan.test:" + http() + "/ok")) {
            assertThatThrownBy(() -> fetcher.get(URI.create(from + target), limits))
                    .as(target)
                    .isInstanceOfSatisfying(
                            FetchException.class,
                            e -> assertThat(e.kind()).isEqualTo(FetchException.Kind.REFUSED_REDIRECT));
        }
    }

    @Test
    void aListedHostThatRebindsToTheMetadataAddressIsRefusedAtTheNextHop() {
        resolver.rebind("lan.test", "127.0.0.1", "169.254.169.254");
        String url = "http://lan.test:" + http() + "/redirect?http://lan.test:" + http() + "/ok";
        assertThatThrownBy(() -> fetcher.get(URI.create(url), listing("lan.test:" + http())))
                .isInstanceOfSatisfying(
                        FetchException.class,
                        e -> assertThat(e.kind()).isEqualTo(FetchException.Kind.REFUSED_REDIRECT));
        assertThat(resolver.calls("lan.test")).isEqualTo(2);

        // and a check that rebinds between two lifted addresses passes both times
        resolver.rebind("lan.test", "10.0.0.5", "192.168.0.9");
        FetchLimits limits = listing("lan.test");
        String https = "https://lan.test:" + SERVERS.pinnedPort() + "/";
        assertThat(fetcher.allowed(https, limits)).isTrue();
        assertThat(fetcher.allowed(https, limits)).isTrue();
        // and one that rebinds from a lifted address to link-local fails the second time
        resolver.rebind("lan.test", "10.0.0.5", "fe80::1");
        assertThat(fetcher.allowed(https, limits)).isTrue();
        assertThat(fetcher.allowed(https, limits)).isFalse();
    }

    @Test
    void entriesAreHostsOrHostsWithAPort() {
        FetchLimits plain = new FetchLimits(Duration.ofSeconds(1), 0, 0);
        assertThat(plain.privateHosts()).isEmpty();
        assertThat(plain.withPrivateHosts(Set.of("a.test", "B.test:8099")).privateHosts())
                .containsExactlyInAnyOrder("a.test", "b.test:8099");
        assertThat(plain.withPrivateHosts(Set.of("a.test")).timeout()).isEqualTo(Duration.ofSeconds(1));
        assertThat(plain.withPrivateHosts(Set.of("a-b.c-d.test", "a", "10.0.0.5:080", "x1.Y2"))
                        .privateHosts())
                .containsExactlyInAnyOrder("a-b.c-d.test", "a", "10.0.0.5:80", "x1.y2");
        for (String entry : List.of(
                "",
                " ",
                ":80",
                "a.test:",
                "a.test:0",
                "a.test:65536",
                "a.test:8o",
                "a.test:+80",
                "a:b:80",
                "::1",
                "[::1]",
                "[::1]:80",
                "user@a.test",
                "a.test/x",
                "a test",
                "lan_test",
                "lan_test:8099",
                ".",
                "-",
                "..",
                "a..b",
                ".a.test",
                "a.test.",
                "-a.test",
                "a-.test",
                "a.-b.test",
                "a.b-.test:80",
                ".:80")) {
            assertThatThrownBy(() -> plain.withPrivateHosts(Set.of(entry)))
                    .as(entry)
                    .isInstanceOf(IllegalArgumentException.class);
        }
        Set<String> withNull = new HashSet<>();
        withNull.add(null);
        assertThatThrownBy(() -> plain.withPrivateHosts(withNull)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> plain.withPrivateHosts(null)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void aHugeListAndAHugeHostAreBounded() {
        Set<String> many = new HashSet<>();
        for (int i = 0; i < 100_000; i++) {
            many.add("h" + i + ".test:" + (1 + i % 65_535));
        }
        FetchLimits limits =
                bounded("100000 entries", 4_000_000, () -> listing().withPrivateHosts(many));
        resolver.map("h99999.test", "10.0.0.5");
        String listed = "https://h99999.test:" + (1 + 99_999 % 65_535) + "/";
        assertThat(bounded("listed", listed.length(), () -> fetcher.allowed(listed, limits)))
                .isTrue();
        String huge = "https://" + "a".repeat(63) + ".test".repeat(10_000) + ":" + SERVERS.pinnedPort() + "/";
        assertThat(bounded("huge host", huge.length(), () -> fetcher.allowed(huge, limits)))
                .isFalse();
    }

    private static <T> T bounded(String label, long size, Supplier<T> work) {
        return assertTimeoutPreemptively(LIMIT, () -> {
            var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
            long before = threads.getCurrentThreadAllocatedBytes();
            T result = work.get();
            long allocated = threads.getCurrentThreadAllocatedBytes() - before;
            assertThat(allocated).as("bytes allocated for %s", label).isLessThan(200L * size + 10_000_000L);
            return result;
        });
    }

    private static InetAddress mappedIpv6(int a, int b, int c, int d) {
        byte[] bytes = new byte[16];
        bytes[10] = (byte) 0xff;
        bytes[11] = (byte) 0xff;
        bytes[12] = (byte) a;
        bytes[13] = (byte) b;
        bytes[14] = (byte) c;
        bytes[15] = (byte) d;
        try {
            InetAddress address = Inet6Address.getByAddress(null, bytes, -1);
            assertThat(address).isInstanceOf(Inet6Address.class);
            return address;
        } catch (UnknownHostException e) {
            throw new IllegalStateException(e);
        }
    }
}
