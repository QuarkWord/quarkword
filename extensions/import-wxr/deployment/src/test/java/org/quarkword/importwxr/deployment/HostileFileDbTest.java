package org.quarkword.importwxr.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import io.restassured.RestAssured;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import jakarta.inject.Inject;
import java.io.BufferedWriter;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.io.UncheckedIOException;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;
import java.util.zip.GZIPOutputStream;
import org.jboss.logging.Logger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.UserId;
import org.quarkword.importwxr.runtime.ImportWorker;

/**
 * Hostile files through the whole import, over the REST routes, on a single site: an entity bomb, an external entity
 * and DTD, a body that declares two gigabytes and a file of two gigabytes, nesting a hundred thousand deep, a value
 * of 40 Mi characters, bytes that are not UTF-8, a file cut off in an item, a feed that is no export and an export
 * without its version, a compressed bomb named as an export, and a hundred thousand items read without the heap
 * building up.
 * Each ends within the limit it gives itself, about five times what it takes on the slower database; the files that
 * WordPress's importer refuses fail before anything is written, with the line and column where the reader found
 * them. WordPress's own answers to the same files were recorded with the pinned importer: it refuses the bomb and the
 * DTD (both have an internal subset), the feed, the export without version and a compressed export with
 * {@value #NOT_WXR}, reads past a DOCTYPE without one, imports the two whole items of the cut file and leaves the
 * third out, fails the item whose title and content hold bytes that are not UTF-8, and imports an item with nested
 * unknown elements (two thousand deep; at a hundred thousand it did not end within five minutes). More shapes of
 * these are compared with WordPress's runs in {@code RecordedShapesDbTest}.
 */
class HostileFileDbTest {

    private static final Logger LOG = Logger.getLogger(HostileFileDbTest.class);

    private static final String IMPORTS = "/wp-json/quarkword/v1/imports";

    /** WordPress's importer's words for a file it refuses. */
    private static final String NOT_WXR = "This does not appear to be a WXR file, missing/invalid WXR version number";

    /** Fixed, not random: the test class is initialized again inside the application, which must see the same. */
    private static final Path FILES = Path.of("target", "hostile-files").toAbsolutePath();

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final String HEAD = "<?xml version=\"1.0\" encoding=\"UTF-8\" ?>\n";

    private static final String RSS = "<rss version=\"2.0\" xmlns:excerpt=\"http://wordpress.org/export/1.2/excerpt/\""
            + " xmlns:content=\"http://purl.org/rss/1.0/modules/content/\""
            + " xmlns:dc=\"http://purl.org/dc/elements/1.1/\" xmlns:wp=\"http://wordpress.org/export/1.2/\">\n"
            + "<channel>\n<title>Hostile</title>\n";

    private static final String VERSION =
            "<wp:wxr_version>1.2</wp:wxr_version>\n<wp:base_site_url>http://old.example.test</wp:base_site_url>\n";

    private static final String TAIL = "</channel></rss>\n";

    @RegisterExtension
    static final QuarkusExtensionTest app = ImportWxrApp.with(
                    HostileFileDbTest.class,
                    TestBearer.class,
                    TestBearer.Request.class,
                    ItemWorld.class,
                    TermWorld.class,
                    AuthorWorld.class,
                    AuthorWorld.Log.class)
            .overrideConfigKey("quarkword.import.allowed-directories", FILES.toString())
            .overrideConfigKey("quarkword.import.max-size", "512M");

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    ImportWorker worker;

    static UserId admin;

    @BeforeEach
    void anAdministrator() throws Exception {
        worker.startForTest();
        AuthorWorld.clean(dataSource);
        ItemWorld.clean(dataSource);
        admin = TestData.profile(dataSource, "admin");
        TestData.member(dataSource, TestData.MAIN, admin, "[\"administrator\"]");
        Files.createDirectories(FILES);
    }

    @AfterEach
    void noJobStaysActive() throws InterruptedException {
        worker.startForTest();
        AuthorWorld.awaitNoActiveJob(dataSource);
    }

    @AfterAll
    static void removeFiles() throws IOException {
        if (Files.isDirectory(FILES)) {
            try (Stream<Path> files = Files.list(FILES)) {
                for (Path file : files.toList()) {
                    Files.delete(file);
                }
            }
        }
    }

    // ---- refused before anything is written

    @Test
    void anEntityBombIsRefusedAndNeverExpanded() throws Exception {
        StringBuilder bomb = new StringBuilder("<!DOCTYPE rss [\n<!ENTITY lol \"lol\">\n");
        for (int level = 1; level < 10; level++) {
            String inner = level == 1 ? "&lol;" : "&lol" + (level - 1) + ";";
            bomb.append("<!ENTITY lol")
                    .append(level)
                    .append(" \"")
                    .append(inner.repeat(10))
                    .append("\">\n");
        }
        bomb.append("]>\n");
        String export = HEAD
                + bomb
                + RSS
                + VERSION
                + item(501, "Bomb &lol9;", "before]]>&lol9;<![CDATA[after")
                + item(502, "Plain", "plain")
                + TAIL;
        JsonNode job = upload(export, Duration.ofSeconds(30));
        refused(job, "wxr:doctype", 2, 1);
    }

    @Test
    void anExternalEntityOrDtdIsRefusedAndNeverFetched() throws Exception {
        // a server the entity and the DTD name: nobody asks it for anything
        AtomicInteger asked = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            asked.incrementAndGet();
            exchange.sendResponseHeaders(404, -1);
            exchange.close();
        });
        server.start();
        try {
            String at = "http://127.0.0.1:" + server.getAddress().getPort();
            String external = "<!DOCTYPE rss SYSTEM \"" + at + "/evil.dtd\" [\n"
                    + "<!ENTITY xxe SYSTEM \"file:///etc/hostname\">\n"
                    + "<!ENTITY remote SYSTEM \"" + at + "/entity\">\n"
                    + "<!ENTITY % ext SYSTEM \"" + at + "/ext.dtd\">\n%ext;\n]>\n";
            String export =
                    HEAD + external + RSS + VERSION + item(511, "Ext &xxe;", "x]]>&xxe;&remote;<![CDATA[") + TAIL;
            JsonNode job = upload(export, Duration.ofSeconds(30));
            refused(job, "wxr:doctype", 2, 1);
            // a DOCTYPE without an internal subset is read past, as WordPress reads it; what it names is not asked
            ItemWorld.clean(dataSource);
            String plain = "<!DOCTYPE rss SYSTEM \"" + at + "/evil.dtd\">\n";
            JsonNode read = upload(
                    HEAD + plain + RSS + VERSION + item(512, "Plain doctype", "p") + TAIL, Duration.ofSeconds(30));
            assertThat(read.get("status").asText()).isEqualTo("done");
            assertThat(titles()).containsExactly("Plain doctype");
            assertThat(asked.get()).isZero();
        } finally {
            server.stop(0);
        }
    }

    @Test
    void aFeedThatIsNoExportIsRefused() throws Exception {
        String feed = HEAD + "<rss version=\"2.0\"><channel><title>Feed</title><link>http://example.test</link>"
                + "<item><title>Feed item</title><link>http://example.test/1</link>"
                + "<description>Hello</description></item></channel></rss>\n";
        refused(upload(feed, Duration.ofSeconds(30)), "wxr:version_missing", 2, -2);
        // an export of WordPress's shape without its version: refused where its first entry begins
        String export = HEAD + RSS + "<wp:base_site_url>http://old.example.test</wp:base_site_url>\n"
                + item(521, "No version", "nv") + TAIL;
        refused(upload(export, Duration.ofSeconds(30)), "wxr:version_missing", 6, -2);
    }

    @Test
    void aCompressedBombNamedAsAnExportIsNeverInflated() throws Exception {
        // gzip members of ten megabytes of zeros, one after another: about 10 MB that would inflate to 10 GB
        ByteArrayOutputStream member = new ByteArrayOutputStream();
        try (OutputStream gzip = new GZIPOutputStream(member)) {
            gzip.write(new byte[10 * 1024 * 1024]);
        }
        byte[] one = member.toByteArray();
        Path bomb = FILES.resolve("bomb.xml");
        try (OutputStream out = Files.newOutputStream(bomb)) {
            for (int i = 0; i < 1_000; i++) {
                out.write(one);
            }
        }
        JsonNode job = serverPath(bomb, Duration.ofSeconds(30));
        assertThat(job.get("status").asText()).isEqualTo("failed");
        JsonNode problem = job.get("problems").get(0);
        assertThat(problem.get("code").asText()).isIn("wxr:not_wxr", "wxr:version_missing");
        assertThat(problem.get("message").asText()).isEqualTo(NOT_WXR);
        nothingWritten(job);
        // a valid export, gzipped, is refused as WordPress's importer refuses it
        ByteArrayOutputStream gzipped = new ByteArrayOutputStream();
        try (OutputStream gzip = new GZIPOutputStream(gzipped)) {
            gzip.write((HEAD + RSS + VERSION + item(551, "Gzipped", "gz") + TAIL).getBytes(StandardCharsets.UTF_8));
        }
        JsonNode compressed = upload(gzipped.toByteArray(), Duration.ofSeconds(30));
        assertThat(compressed.get("status").asText()).isEqualTo("failed");
        assertThat(compressed.at("/problems/0/message").asText()).isEqualTo(NOT_WXR);
        nothingWritten(compressed);
    }

    @Test
    void aValueOfFortyMebicharactersFailsTheFirstRead() throws Exception {
        // over the 32 Mi characters a value may hold unless set
        Path huge = FILES.resolve("huge.xml");
        try (BufferedWriter out = Files.newBufferedWriter(huge, StandardCharsets.UTF_8)) {
            out.write(HEAD + RSS + VERSION + item(600, "Before", "small"));
            out.write("<item><title>Huge</title><wp:post_id>601</wp:post_id><content:encoded><![CDATA[");
            char[] chunk = "x".repeat(1024 * 1024).toCharArray();
            for (int i = 0; i < 40; i++) {
                out.write(chunk);
            }
            out.write("]]></content:encoded></item>\n" + TAIL);
        }
        JsonNode job = serverPath(huge, Duration.ofSeconds(60));
        assertThat(job.get("status").asText()).isEqualTo("failed");
        JsonNode problem = job.get("problems").get(0);
        assertThat(problem.get("code").asText()).isEqualTo("quarkword_import_unreadable");
        assertThat(problem.get("line").asLong()).isEqualTo(8);
        assertThat(problem.get("column").asLong()).isPositive();
        // the item before it is not imported either: the first read fails before any phase writes
        nothingWritten(job);
    }

    // ---- refused before reading

    @Test
    void aBodyThatDeclaresTwoGigabytesIsRefusedBeforeItIsRead() throws Exception {
        long jobs = jobCount();
        long started = System.nanoTime();
        String answer;
        try (Socket socket = new Socket("localhost", RestAssured.port)) {
            socket.setSoTimeout(10_000);
            String boundary = "hostile";
            String head = "POST " + IMPORTS + " HTTP/1.1\r\nHost: localhost\r\n"
                    + "Authorization: Bearer test-" + admin.value() + "\r\n"
                    + "Content-Type: multipart/form-data; boundary=" + boundary + "\r\n"
                    + "Content-Length: 2147483648\r\n\r\n"
                    + "--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"a.xml\"\r\n\r\n";
            OutputStream out = socket.getOutputStream();
            out.write(head.getBytes(StandardCharsets.US_ASCII));
            out.flush();
            InputStream in = socket.getInputStream();
            byte[] status = new byte[12];
            int read = 0;
            while (read < status.length) {
                int n = in.read(status, read, status.length - read);
                if (n < 0) {
                    break;
                }
                read += n;
            }
            answer = new String(status, 0, read, StandardCharsets.US_ASCII);
        }
        assertThat(answer).isEqualTo("HTTP/1.1 413");
        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(10));
        assertThat(jobCount()).isEqualTo(jobs);
    }

    @Test
    void aFileOfTwoGigabytesIsRefusedAtTheLimit() throws Exception {
        // a sparse file: two gigabytes on paper, nothing on the disk
        Path big = FILES.resolve("two-gigabytes.xml");
        try (RandomAccessFile file = new RandomAccessFile(big.toFile(), "rw")) {
            file.setLength(2L * 1024 * 1024 * 1024);
        }
        long jobs = jobCount();
        List<String> spooled = spoolFiles();
        long started = System.nanoTime();
        Response answer = as(admin)
                .contentType("application/json")
                .body("{\"path\":" + MAPPER.writeValueAsString(big.toString()) + ",\"fetch_attachments\":false}")
                .post(IMPORTS);
        Duration took = Duration.ofNanos(System.nanoTime() - started);
        assertThat(answer.statusCode()).as(answer.asString()).isEqualTo(413);
        assertThat(json(answer).get("code").asText()).isEqualTo("quarkword_import_too_large");
        // the copy stops at the limit, and what it wrote is gone
        LOG.infof("a two-gigabyte file was refused in %d ms", took.toMillis());
        assertThat(took).isLessThan(Duration.ofSeconds(30));
        assertThat(spoolFiles()).isEqualTo(spooled);
        assertThat(jobCount()).isEqualTo(jobs);
    }

    // ---- read as far as it goes

    @Test
    void nestingIsReadAsWordPressReadsItAndStopsTenThousandDeep() throws Exception {
        // two thousand deep, as WordPress imported it: both items, the unknown elements ignored
        String twoThousand = "<x>".repeat(2_000) + "</x>".repeat(2_000);
        JsonNode job = upload(
                HEAD + RSS + VERSION + item(561, "Deep", "d", twoThousand) + item(562, "After deep", "a") + TAIL,
                Duration.ofSeconds(60));
        assertThat(job.get("status").asText()).isEqualTo("done");
        assertThat(titles()).containsExactly("Deep", "After deep");
        ItemWorld.clean(dataSource);
        AuthorWorld.clean(dataSource);
        admin = TestData.profile(dataSource, "admin");
        TestData.member(dataSource, TestData.MAIN, admin, "[\"administrator\"]");
        // a hundred thousand deep: reading stops where elements pass ten thousand levels, as for a file that breaks
        // there, and the item it stopped in is left out (WordPress did not end within five minutes)
        String hundredThousand = "<x>".repeat(100_000) + "</x>".repeat(100_000);
        JsonNode deep = upload(
                HEAD
                        + RSS
                        + VERSION
                        + item(563, "Deeper", "d", hundredThousand)
                        + item(564, "After deeper", "a")
                        + TAIL,
                Duration.ofSeconds(60));
        assertThat(deep.get("status").asText()).isEqualTo("done");
        assertThat(deep.get("problems")).hasSize(1);
        assertThat(deep.at("/problems/0/code").asText()).isEqualTo("wxr:malformed");
        assertThat(deep.at("/problems/0/line").asLong()).isEqualTo(7);
        assertThat(deep.at("/problems/0/column").asLong()).isPositive();
        nothingWritten(deep);
    }

    @Test
    void aFileCutOffInAnItemImportsTheWholeItems() throws Exception {
        String cut = HEAD + RSS + VERSION + item(531, "Trunc one", "one") + item(532, "Trunc two", "two")
                + "<item><title>Trunc three</title><dc:creator><![CDATA[admin]]></dc:creator>"
                + "<wp:post_id>533</wp:post_id><content:encoded><![CDATA[three is cut here and";
        JsonNode job = upload(cut, Duration.ofSeconds(30));
        assertThat(job.get("status").asText()).isEqualTo("done");
        // as WordPress: the two whole items, not the one the end cut in two
        assertThat(titles()).containsExactly("Trunc one", "Trunc two");
        assertThat(job.at("/progress/total").asLong()).isEqualTo(2);
        List<String> wxr = new ArrayList<>();
        for (JsonNode problem : job.get("problems")) {
            if (problem.get("code").asText().startsWith("wxr:")) {
                wxr.add(problem.get("code").asText() + " " + problem.get("line").asLong() + ":"
                        + problem.get("column").asLong());
            }
        }
        assertThat(wxr).hasSize(1);
        assertThat(wxr.get(0)).startsWith("wxr:truncated 9:");
    }

    @Test
    void bytesThatAreNotUtf8LeaveTheirPostOut() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        bytes.write((HEAD + RSS + VERSION + "<item><title>Bad ").getBytes(StandardCharsets.UTF_8));
        bytes.write(0xFF);
        bytes.write(
                "</title><wp:post_id>541</wp:post_id><content:encoded><![CDATA[x ".getBytes(StandardCharsets.UTF_8));
        bytes.write(0xC3);
        bytes.write(("( y]]></content:encoded>" + fields(541) + "</item>\n" + item(542, "Good after", "ok") + TAIL)
                .getBytes(StandardCharsets.UTF_8));
        JsonNode job = upload(bytes.toByteArray(), Duration.ofSeconds(30));
        assertThat(job.get("status").asText()).isEqualTo("done");
        // as WordPress: the post that holds them is left out, with its line and the title it cannot show
        assertThat(titles()).containsExactly("Good after");
        List<String> messages = new ArrayList<>();
        List<String> encoding = new ArrayList<>();
        for (JsonNode problem : job.get("problems")) {
            messages.add(problem.get("message").asText());
            if (problem.get("code").asText().equals("wxr:invalid_encoding")) {
                encoding.add(problem.get("line").asLong() + ":"
                        + problem.get("column").asLong());
            }
        }
        assertThat(messages).contains("Failed to import Post \u201C\u201D");
        assertThat(encoding).hasSize(2).allMatch(at -> at.startsWith("7:"));
    }

    @Test
    void aHundredThousandItemsReadWithoutBuildingUp() throws Exception {
        // 100,000 items of about two kilobytes, and one of four megabytes, of a type the site does not have: each is
        // read whole, reported (up to the job's problems) and counted, and none is kept. The heap after a collection,
        // sampled through the run, shows that reading builds nothing up; the items are left out before any insert,
        // so the insert path is not measured here, and the large item lives too briefly for a sample to see it
        Path many = FILES.resolve("many.xml");
        String body = "lorem ipsum dolor sit amet ".repeat(75);
        try (BufferedWriter out = Files.newBufferedWriter(many, StandardCharsets.UTF_8)) {
            out.write(HEAD + RSS + VERSION);
            for (int i = 1; i <= 100_000; i++) {
                out.write(typed(10_000L + i, "product", "Item " + i, i == 50_000 ? "y".repeat(4 << 20) : body));
            }
            out.write(TAIL);
        }
        long size = Files.size(many);
        assertThat(size).isGreaterThan(200L * 1024 * 1024);
        MemoryMXBean memory = ManagementFactory.getMemoryMXBean();
        System.gc();
        long before = memory.getHeapMemoryUsage().getUsed();
        AtomicLong highest = new AtomicLong(before);
        AtomicBoolean done = new AtomicBoolean();
        Thread sampler = Thread.ofPlatform().daemon().start(() -> {
            while (!done.get()) {
                System.gc();
                highest.accumulateAndGet(memory.getHeapMemoryUsage().getUsed(), Math::max);
                try {
                    Thread.sleep(250);
                } catch (InterruptedException e) {
                    return;
                }
            }
        });
        JsonNode job;
        try {
            job = serverPath(many, Duration.ofMinutes(10));
        } finally {
            done.set(true);
            sampler.join();
        }
        assertThat(job.get("status").asText()).isEqualTo("done");
        assertThat(job.at("/progress/total").asLong()).isEqualTo(100_000);
        assertThat(job.at("/skipped/unknown_type:product").asLong()).isEqualTo(100_000);
        assertThat(job.get("problems").size()).isEqualTo(1_001);
        LOG.infof(
                "a file of %d MB took %d MB of heap above where it began", size >> 20, (highest.get() - before) >> 20);
        assertThat(highest.get() - before)
                .as("the heap the import took above where it began, after a collection")
                .isLessThan(64L * 1024 * 1024);
        nothingWritten(job);
    }

    // ---- helpers

    private static String fields(long id) {
        return "<dc:creator><![CDATA[admin]]></dc:creator><wp:post_date><![CDATA[2020-01-01 00:00:00]]></wp:post_date>"
                + "<wp:post_date_gmt><![CDATA[2020-01-01 00:00:00]]></wp:post_date_gmt>"
                + "<wp:post_name>h-" + id + "</wp:post_name><wp:status>publish</wp:status>"
                + "<wp:post_parent>0</wp:post_parent><wp:menu_order>0</wp:menu_order><wp:post_type>post</wp:post_type>";
    }

    private static String item(long id, String title, String content) {
        return item(id, title, content, "");
    }

    /** A published post; {@code more} goes into the item as it is. */
    private static String item(long id, String title, String content, String more) {
        return "<item><title>" + title + "</title><wp:post_id>" + id + "</wp:post_id><content:encoded><![CDATA["
                + content + "]]></content:encoded>" + fields(id) + more + "</item>\n";
    }

    private static String typed(long id, String type, String title, String content) {
        return "<item><title>" + title + "</title><wp:post_id>" + id + "</wp:post_id><content:encoded><![CDATA["
                + content + "]]></content:encoded><wp:post_date><![CDATA[2020-01-01 00:00:00]]></wp:post_date>"
                + "<wp:status>publish</wp:status><wp:post_type>" + type + "</wp:post_type></item>\n";
    }

    /** The job of a failed import refused as WordPress refuses the file, at {@code line}; nothing written. */
    private void refused(JsonNode job, String code, long line, long column) {
        assertThat(job.get("status").asText()).as(job.toString()).isEqualTo("failed");
        assertThat(job.get("problems")).hasSize(1);
        JsonNode problem = job.get("problems").get(0);
        assertThat(problem.get("code").asText()).isEqualTo(code);
        assertThat(problem.get("message").asText()).isEqualTo(NOT_WXR);
        assertThat(problem.get("line").asLong()).isEqualTo(line);
        if (column == -2) {
            assertThat(problem.get("column").asLong()).isPositive();
        } else {
            assertThat(problem.get("column").asLong()).isEqualTo(column);
        }
        assertThat(job.at("/progress/total").asLong()).isZero();
        nothingWritten(job);
    }

    /** No post, map row, term or user the job made, and no spooled file left for it. */
    private void nothingWritten(JsonNode job) {
        // nothing of the file: the only post is the site's fallback navigation menu, made when the import ends
        assertThat(Jdbc.count(
                        dataSource,
                        "select count(*) from qw_post where not (type = 'wp_navigation' and title = 'Navigation')"))
                .isZero();
        assertThat(Jdbc.count(dataSource, "select count(*) from qw_import_map")).isZero();
        assertThat(Jdbc.count(
                        dataSource,
                        "select count(*) from qw_import_job where id = ? and spool_file is not null"
                                + " and finished_at is null",
                        job.get("id").longValue()))
                .isZero();
        assertThat(job.get("counts").has("posts_created")).isFalse();
    }

    private List<String> titles() {
        return ItemWorld.posts(dataSource, TestData.MAIN).values().stream()
                .map(ItemWorld.Post::title)
                .toList();
    }

    private long jobCount() {
        return Jdbc.count(dataSource, "select count(*) from qw_import_job");
    }

    private static List<String> spoolFiles() throws IOException {
        Path spool = Path.of(ImportWxrApp.SPOOL);
        if (!Files.isDirectory(spool)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(spool)) {
            return files.map(file -> file.getFileName().toString()).sorted().toList();
        }
    }

    private JsonNode upload(String export, Duration limit) throws Exception {
        return upload(export.getBytes(StandardCharsets.UTF_8), limit);
    }

    /** Uploads {@code export} as alice's administrator would, and answers the job once it ended within the limit. */
    private JsonNode upload(byte[] export, Duration limit) throws Exception {
        long started = System.nanoTime();
        Response answer = as(admin)
                .multiPart("file", "export.xml", export, "application/xml")
                .multiPart("fetch_attachments", "false")
                .post(IMPORTS);
        return ended(answer, started, limit);
    }

    /** Imports the server file {@code file}, and answers the job once it ended within the limit. */
    private JsonNode serverPath(Path file, Duration limit) throws Exception {
        long started = System.nanoTime();
        Response answer = as(admin)
                .contentType("application/json")
                .body(MAPPER.writeValueAsString(Map.of("path", file.toString(), "fetch_attachments", false)))
                .post(IMPORTS);
        return ended(answer, started, limit);
    }

    private JsonNode ended(Response answer, long started, Duration limit) throws Exception {
        assertThat(answer.statusCode()).as(answer.asString()).isEqualTo(202);
        long id = json(answer).get("id").longValue();
        long deadline = started + limit.toNanos();
        JsonNode job = json(as(admin).get(IMPORTS + "/" + id));
        while (System.nanoTime() < deadline && job.get("finished").isNull()) {
            Thread.sleep(100);
            job = json(as(admin).get(IMPORTS + "/" + id));
        }
        Duration took = Duration.ofNanos(System.nanoTime() - started);
        LOG.infof(
                "import %d ended %s in %d ms of the %d ms it may take",
                id, job.get("status"), took.toMillis(), limit.toMillis());
        assertThat(job.get("finished").isNull())
                .as("import %d ended within %s", id, limit)
                .isFalse();
        return job;
    }

    private static RequestSpecification as(UserId user) {
        return RestAssured.given().header("Host", "localhost").header("Authorization", "Bearer test-" + user.value());
    }

    private static JsonNode json(Response response) {
        try {
            return MAPPER.readTree(response.asString());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
