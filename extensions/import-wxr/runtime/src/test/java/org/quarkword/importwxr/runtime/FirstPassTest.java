package org.quarkword.importwxr.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.io.BufferedWriter;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.quarkword.lib.wxr.WxrProblem;
import org.quarkword.lib.wxr.WxrReadOptions;

/**
 * The first read of an export: what it refuses before anything is written (as WordPress's importer refuses it, with
 * the line and column the reader found), the entry a cut-off file broke in two, the memory it takes over a file of
 * a million items, and the limit on authors and term definitions. The refusals each end within ten seconds.
 */
class FirstPassTest {

    private static final Duration LIMIT = Duration.ofSeconds(10);

    /** The options a job reads with (see {@code ImportContext.readOptions}), at the default value limit. */
    private static final WxrReadOptions OPTIONS = WxrReadOptions.LENIENT
            .withMaxCharsPerValue(33_554_432)
            .withGzipAutoDetect(false)
            .withByteEscapes(true)
            .withDoctypeInDocumentEnds(true);

    private static final String HEAD = "<?xml version=\"1.0\" encoding=\"UTF-8\" ?>\n";

    private static final String RSS = "<rss version=\"2.0\" xmlns:excerpt=\"http://wordpress.org/export/1.2/excerpt/\""
            + " xmlns:content=\"http://purl.org/rss/1.0/modules/content/\""
            + " xmlns:dc=\"http://purl.org/dc/elements/1.1/\" xmlns:wp=\"http://wordpress.org/export/1.2/\">\n"
            + "<channel>\n<title>Hostile</title>\n";

    private static final String VERSION = "<wp:wxr_version>1.2</wp:wxr_version>\n";

    private static final String TAIL = "</channel></rss>\n";

    private final Path folder =
            Path.of("target", "first-pass-test", UUID.randomUUID().toString());

    @AfterEach
    void removeFiles() throws IOException {
        if (Files.isDirectory(folder)) {
            try (var files = Files.list(folder)) {
                for (Path file : files.toList()) {
                    Files.delete(file);
                }
            }
            Files.delete(folder);
        }
    }

    private static String item(long id, String title) {
        return "<item><title>" + title + "</title><wp:post_id>" + id + "</wp:post_id>"
                + "<wp:post_type>post</wp:post_type></item>\n";
    }

    private Path file(byte[] bytes) throws IOException {
        Files.createDirectories(folder);
        return Files.write(folder.resolve(UUID.randomUUID() + ".wxr"), bytes);
    }

    private Path file(String text) throws IOException {
        return file(text.getBytes(StandardCharsets.UTF_8));
    }

    /** The repair the first pass refused {@code file} with, within the limit. */
    private static WxrProblem refused(Path file) {
        return assertTimeoutPreemptively(LIMIT, () -> {
            Throwable thrown = null;
            try {
                FirstPass.read(file, OPTIONS);
            } catch (FirstPass.NotWxr notWxr) {
                thrown = notWxr;
            }
            assertThat(thrown).as("the first pass refuses the file").isInstanceOf(FirstPass.NotWxr.class);
            assertThat(thrown.getMessage()).startsWith(FirstPass.NotWxr.MESSAGE);
            return ((FirstPass.NotWxr) thrown).problem();
        });
    }

    @Test
    void aFeedThatIsNoExportIsRefused() throws IOException {
        // a plain RSS feed: a channel, and no version
        WxrProblem problem = refused(file(HEAD + "<rss version=\"2.0\"><channel><title>Feed</title>"
                + "<item><title>Feed item</title><description>Hello</description></item></channel></rss>\n"));
        assertThat(problem.kind()).isEqualTo(WxrProblem.Kind.VERSION_MISSING);
        assertThat(problem.line()).isEqualTo(2);
        assertThat(problem.column()).isPositive();
    }

    @Test
    void anExportWithoutAVersionIsRefused() throws IOException {
        WxrProblem problem = refused(file(HEAD + RSS + item(1, "No version") + TAIL));
        assertThat(problem.kind()).isEqualTo(WxrProblem.Kind.VERSION_MISSING);
        // the first entry, where the version had to be written before
        assertThat(problem.line()).isEqualTo(5);
        // a version that is no number, a root that is no rss, nothing at all
        assertThat(refused(file(HEAD + RSS + "<wp:wxr_version>1.x</wp:wxr_version>\n" + item(1, "x") + TAIL))
                        .kind())
                .isEqualTo(WxrProblem.Kind.VERSION_INVALID);
        assertThat(refused(file(HEAD + "<feed><entry/></feed>\n")).kind()).isEqualTo(WxrProblem.Kind.NOT_WXR);
        assertThat(refused(file("")).kind()).isEqualTo(WxrProblem.Kind.NOT_WXR);
        assertThat(refused(file(HEAD + RSS + TAIL)).kind()).isEqualTo(WxrProblem.Kind.VERSION_MISSING);
    }

    @Test
    void aVersionAfterTheFirstEntryCounts() throws IOException {
        // as in WordPress, which collects the version wherever the channel has it; no repair is left to report
        FirstPass late = FirstPass.read(file(HEAD + RSS + item(1, "x") + VERSION + item(2, "y") + TAIL), OPTIONS);
        assertThat(late.items()).isEqualTo(2);
        assertThat(late.site().wxrVersion()).isEqualTo("1.2");
        assertThat(late.repairs()).isEmpty();
    }

    @Test
    void aPlainDoctypeIsReadPastAndOneInTheDocumentEndsTheReading() throws IOException {
        for (String doctype : List.of(
                "<!DOCTYPE rss>\n",
                "<!DOCTYPE html>\n",
                "<!DOCTYPE rss SYSTEM \"http://127.0.0.1:9/evil.dtd\">\n",
                "<!DOCTYPE rss PUBLIC \"-//x//EN\" \"http://127.0.0.1:9/x.dtd\">\n",
                "<!-- before --><!DOCTYPE rss>\n",
                "<?pi before?><!DOCTYPE rss>\n")) {
            FirstPass read = FirstPass.read(file(HEAD + doctype + RSS + VERSION + item(1, "a") + TAIL), OPTIONS);
            assertThat(read.items()).as(doctype).isEqualTo(1);
            assertThat(read.repairs()).extracting(WxrProblem::kind).containsExactly(WxrProblem.Kind.DOCTYPE);
        }
        // inside the document: the entries before it count, the reading ends there
        FirstPass ended = FirstPass.read(
                file(HEAD + RSS + VERSION + item(1, "a") + "<!DOCTYPE x>\n" + item(2, "b") + TAIL), OPTIONS);
        assertThat(ended.items()).isEqualTo(1);
        assertThat(ended.repairs())
                .extracting(WxrProblem::kind)
                .containsExactly(WxrProblem.Kind.DOCTYPE, WxrProblem.Kind.MALFORMED);
    }

    @Test
    void doctypesWordPressRefusesAreRefused() throws IOException {
        for (String doctype : List.of("<!DOCTYPE rss []>\n", "<!doctype rss>\n", "<!DocType rss>\n")) {
            WxrProblem problem = refused(file(HEAD + doctype + RSS + VERSION + item(1, "a") + TAIL));
            assertThat(problem.kind()).as(doctype).isEqualTo(WxrProblem.Kind.DOCTYPE);
            assertThat(problem.line()).isEqualTo(2);
        }
        ByteArrayOutputStream bom = new ByteArrayOutputStream();
        bom.write(new byte[] {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF});
        bom.write((HEAD + "<!DOCTYPE rss>\n" + RSS + VERSION + item(1, "a") + TAIL).getBytes(StandardCharsets.UTF_8));
        assertThat(refused(file(bom.toByteArray())).kind()).isEqualTo(WxrProblem.Kind.DOCTYPE);
        // a byte-order mark alone is read
        ByteArrayOutputStream alone = new ByteArrayOutputStream();
        alone.write(new byte[] {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF});
        alone.write((HEAD + RSS + VERSION + item(1, "a") + TAIL).getBytes(StandardCharsets.UTF_8));
        assertThat(FirstPass.read(file(alone.toByteArray()), OPTIONS).items()).isEqualTo(1);
    }

    @Test
    void anEntityBombIsRefusedAndNeverExpanded() throws IOException {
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
        WxrProblem problem = refused(file(HEAD + bomb + RSS + VERSION + item(1, "Bomb &lol9;") + TAIL));
        assertThat(problem.kind()).isEqualTo(WxrProblem.Kind.DOCTYPE);
        assertThat(problem.line()).isEqualTo(2);
        assertThat(problem.column()).isEqualTo(1);
    }

    @Test
    void anExternalEntityOrDtdIsRefusedAndNeverFetched() throws IOException {
        // the addresses are never asked: an entity is never defined, a DTD never read
        String external = "<!DOCTYPE rss SYSTEM \"http://127.0.0.1:9/evil.dtd\" [\n"
                + "<!ENTITY xxe SYSTEM \"file:///etc/hostname\">\n<!ENTITY % ext SYSTEM \"http://127.0.0.1:9/x\">\n"
                + "%ext;\n]>\n";
        assertThat(refused(file(HEAD + external + RSS + VERSION + item(1, "Ext &xxe;") + TAIL))
                        .kind())
                .isEqualTo(WxrProblem.Kind.DOCTYPE);
    }

    @Test
    void compressedFilesAreNeverInflated() throws IOException {
        // gzip members of ten megabytes of zeros each, one after another: a little over 10 MB that would inflate
        // to 10 GB
        ByteArrayOutputStream member = new ByteArrayOutputStream();
        try (OutputStream gzip = new GZIPOutputStream(member)) {
            gzip.write(new byte[10 * 1024 * 1024]);
        }
        byte[] one = member.toByteArray();
        Files.createDirectories(folder);
        Path bomb = folder.resolve("bomb.wxr");
        try (OutputStream out = Files.newOutputStream(bomb)) {
            for (int i = 0; i < 1_000; i++) {
                out.write(one);
            }
        }
        assertThat(Files.size(bomb)).isGreaterThan(10_000_000L);
        assertThat(refused(bomb).kind()).isIn(WxrProblem.Kind.NOT_WXR, WxrProblem.Kind.VERSION_MISSING);
        // a valid export, gzipped, is refused as well, as WordPress's importer refuses it
        ByteArrayOutputStream gzipped = new ByteArrayOutputStream();
        try (OutputStream gzip = new GZIPOutputStream(gzipped)) {
            gzip.write((HEAD + RSS + VERSION + item(1, "Gzipped") + TAIL).getBytes(StandardCharsets.UTF_8));
        }
        assertThat(refused(file(gzipped.toByteArray())).kind())
                .isIn(WxrProblem.Kind.NOT_WXR, WxrProblem.Kind.VERSION_MISSING);
        // and a zip archive named as an export
        ByteArrayOutputStream zipped = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(zipped)) {
            zip.putNextEntry(new ZipEntry("export.xml"));
            zip.write(new byte[10 * 1024 * 1024]);
            zip.closeEntry();
        }
        assertThat(refused(file(zipped.toByteArray())).kind())
                .isIn(WxrProblem.Kind.NOT_WXR, WxrProblem.Kind.VERSION_MISSING);
    }

    @Test
    void versionsAreDigitsADotAndDigits() {
        assertThat(FirstPass.validVersion("1.2")).isTrue();
        assertThat(FirstPass.validVersion(" 1.0\n")).isTrue();
        assertThat(FirstPass.validVersion("10.20")).isTrue();
        assertThat(FirstPass.validVersion("1")).isFalse();
        assertThat(FirstPass.validVersion("1.")).isFalse();
        assertThat(FirstPass.validVersion(".2")).isFalse();
        assertThat(FirstPass.validVersion("1.2.3")).isFalse();
        assertThat(FirstPass.validVersion("1.x")).isFalse();
        assertThat(FirstPass.validVersion("١.٢")).isFalse();
        assertThat(FirstPass.validVersion("")).isFalse();
    }

    @Test
    void theEntryACutBrokeInTwoIsLeftOutUnlessItsRowsBegan() throws IOException {
        // as WordPress's importer: the two whole items count, the third, cut in its content, does not
        String whole = HEAD + RSS + VERSION
                + "<wp:category><wp:term_id>1</wp:term_id><wp:category_nicename>news</wp:category_nicename>"
                + "<wp:cat_name>News</wp:cat_name></wp:category>\n"
                + item(1, "One") + item(2, "Two");
        FirstPass cut = FirstPass.read(
                file(whole + "<item><title>Three</title><wp:post_id>3</wp:post_id><content:encoded>cut here"), OPTIONS);
        assertThat(cut.items()).isEqualTo(2);
        assertThat(cut.categories()).hasSize(1);
        assertThat(cut.repairs()).extracting(WxrProblem::kind).containsExactly(WxrProblem.Kind.TRUNCATED);
        // a term cut in two is left out too
        FirstPass term = FirstPass.read(
                file(HEAD + RSS + VERSION + "<wp:category><wp:term_id>1</wp:term_id><wp:category_nicename>ne"),
                OPTIONS);
        assertThat(term.categories()).isEmpty();
        assertThat(term.items()).isZero();
        // a cut between two items leaves both whole ones
        assertThat(FirstPass.read(file(whole), OPTIONS).items()).isEqualTo(2);
        // an item cut after its first meta row began counts, as WordPress imports it
        FirstPass rows = FirstPass.read(
                file(whole + "<item><title>Three</title><wp:post_id>3</wp:post_id><wp:postmeta><wp:meta_key>k"),
                OPTIONS);
        assertThat(rows.items()).isEqualTo(3);
    }

    @Test
    void aMillionItemsKeepTheHeapFlat() throws Exception {
        // a million one-line items, written to the file as a stream: the first pass counts them and keeps none
        Files.createDirectories(folder);
        Path big = folder.resolve("million.wxr");
        try (BufferedWriter out = Files.newBufferedWriter(big, StandardCharsets.UTF_8)) {
            out.write(HEAD + RSS + VERSION);
            for (int i = 1; i <= 1_000_000; i++) {
                out.write(item(i, "Item " + i));
            }
            out.write(TAIL);
        }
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
                    Thread.sleep(100);
                } catch (InterruptedException e) {
                    return;
                }
            }
        });
        FirstPass first;
        try {
            first = assertTimeoutPreemptively(Duration.ofSeconds(120), () -> FirstPass.read(big, OPTIONS));
        } finally {
            done.set(true);
            sampler.join();
        }
        assertThat(first.items()).isEqualTo(1_000_000);
        assertThat(Files.size(big)).isGreaterThan(80L * 1024 * 1024);
        assertThat(highest.get() - before)
                .as("the heap the first pass took above where it began, after a collection")
                .isLessThan(64L * 1024 * 1024);
    }

    @Test
    void authorsAndTermDefinitionsOverTheLimitAreRefused() throws IOException {
        String definitions =
                "<wp:author><wp:author_id>1</wp:author_id><wp:author_login>a</wp:author_login></wp:author>\n"
                        + "<wp:category><wp:term_id>2</wp:term_id><wp:category_nicename>c</wp:category_nicename>"
                        + "<wp:cat_name>C</wp:cat_name></wp:category>\n"
                        + "<wp:tag><wp:term_id>3</wp:term_id><wp:tag_slug>t</wp:tag_slug><wp:tag_name>T</wp:tag_name></wp:tag>\n"
                        + "<wp:term><wp:term_id>4</wp:term_id><wp:term_taxonomy>genre</wp:term_taxonomy>"
                        + "<wp:term_slug>g</wp:term_slug><wp:term_name>G</wp:term_name></wp:term>\n";
        Path four = file(HEAD + RSS + VERSION + definitions + item(1, "a") + item(2, "b") + TAIL);
        // items do not count: four definitions pass a limit of four
        FirstPass read = FirstPass.read(four, OPTIONS, 4);
        assertThat(read.authors()).hasSize(1);
        assertThat(read.categories().size() + read.tags().size() + read.terms().size())
                .isEqualTo(3);
        assertThat(read.items()).isEqualTo(2);
        assertThatThrownBy(() -> FirstPass.read(four, OPTIONS, 3))
                .isInstanceOfSatisfying(
                        FirstPass.TooManyDefinitions.class,
                        refused -> assertThat(refused.limit()).isEqualTo(3));
        // a long list stops at the limit, without reading on
        StringBuilder many = new StringBuilder(HEAD + RSS + VERSION);
        for (int i = 0; i < 200_000; i++) {
            many.append("<wp:tag><wp:term_id>")
                    .append(i)
                    .append("</wp:term_id><wp:tag_slug>t")
                    .append(i)
                    .append("</wp:tag_slug></wp:tag>\n");
        }
        Path big = file(many.append(TAIL).toString());
        assertTimeoutPreemptively(
                LIMIT,
                () -> assertThatThrownBy(() -> FirstPass.read(big, OPTIONS, 100_000))
                        .isInstanceOf(FirstPass.TooManyDefinitions.class));
    }

    @Test
    void aValueOverTheLimitFailsTheRead() throws IOException {
        Files.createDirectories(folder);
        Path huge = folder.resolve("huge.wxr");
        try (BufferedWriter out = Files.newBufferedWriter(huge, StandardCharsets.UTF_8)) {
            out.write(HEAD + RSS + VERSION + "<item><title>Huge</title><content:encoded><![CDATA[");
            char[] chunk = "x".repeat(1024 * 1024).toCharArray();
            for (int i = 0; i < 40; i++) {
                out.write(chunk);
            }
            out.write("]]></content:encoded></item>\n" + TAIL);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        assertTimeoutPreemptively(
                LIMIT,
                () -> assertThatThrownBy(() -> FirstPass.read(huge, OPTIONS))
                        .isInstanceOfSatisfying(org.quarkword.lib.wxr.WxrException.class, e -> {
                            assertThat(e.kind()).isEqualTo(WxrProblem.Kind.VALUE_TOO_LARGE);
                            assertThat(e.line()).isEqualTo(6);
                        }));
    }
}
