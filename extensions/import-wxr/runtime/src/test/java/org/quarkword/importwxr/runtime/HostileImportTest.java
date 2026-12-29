package org.quarkword.importwxr.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.TextNode;
import com.sun.management.ThreadMXBean;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.quarkword.core.UserId;
import org.quarkword.importwxr.ImportProblem;
import org.quarkword.importwxr.runtime.AttachmentUrlRemap.Entry;
import org.quarkword.lib.wxr.WxrItem;
import org.quarkword.lib.wxr.WxrMeta;
import org.quarkword.lib.wxr.WxrReadOptions;
import org.quarkword.lib.wxr.WxrReader;

/**
 * Hostile content for the content rewriters and hostile term definitions and meta values: every case finishes within
 * 10 seconds (the prefix stems case within its own bound) and allocates at most {@code 200 * size + 10 MB}, where
 * {@code size} is the input's size in characters.
 */
class HostileImportTest {

    private static final Duration LIMIT = Duration.ofSeconds(10);

    /**
     * The time bound of the prefix stems case: it guards against a remap that does not finish (keys checked against
     * each other without end), not a performance target. Ten thousand keys of up to 10,000 characters take about 2
     * seconds on a development machine (a tenth of the test class) and once passed the common 10 seconds on a shared
     * CI runner, where the case takes about 6 seconds; 30 seconds is more than three times that, with room for the
     * slower runners.
     */
    private static final Duration QUADRATIC_KEYS_LIMIT = Duration.ofSeconds(30);

    private static final String OLD = "http://127.0.0.1:8099/old";
    private static final String SITE = "http://example.test";

    private static final IdMapping PLUS_ONE = new IdMapping() {
        @Override
        public OptionalLong post(long oldId) {
            return OptionalLong.of(oldId + 1);
        }

        @Override
        public OptionalLong term(long oldId) {
            return OptionalLong.of(oldId + 1);
        }
    };

    @Test
    void deeplyNestedBlocks() {
        for (int depth : new int[] {1_000, 10_000}) {
            String open = "<!-- wp:group {\"url\":\"/old/g\"} -->";
            String close = "<!-- /wp:group -->";
            StringBuilder html = new StringBuilder();
            html.append(open.repeat(depth))
                    .append("<!-- wp:image {\"id\":10,\"url\":\"http://127.0.0.1:8099/old/a.png\"} /-->")
                    .append("<a href=\"http://127.0.0.1:8099/old/x\">x</a>")
                    .append(close.repeat(depth));
            String in = html.toString();

            String rewritten =
                    bounded("rewrite nested " + depth, in.length(), () -> BaseUrlRewriter.rewrite(in, OLD, SITE));
            assertThat(rewritten).contains("<a href=\"http://example.test/x\">x</a>");
            String remapped = bounded("remap nested " + depth, in.length(), () -> BlockIdRemap.remap(in, PLUS_ONE));
            if (depth <= 1_000) {
                assertThat(rewritten).contains("\"url\":\"http://example.test/a.png\"");
                assertThat(remapped).contains("{\"id\":11,");
            } else {
                // past the block parser's nesting limit the block attributes are left as they are
                assertThat(rewritten).contains("\"url\":\"http://127.0.0.1:8099/old/a.png\"");
                assertThat(remapped).isEqualTo(in);
            }
        }
    }

    @Test
    void hugeContent() {
        int size = 20_000_000;
        List<Entry> entries = new ArrayList<>();
        for (int i = 0; i < 1_000; i++) {
            entries.add(new Entry(
                    OLD + "/wp-content/uploads/2019/03/f" + i + ".png",
                    SITE + "/wp-content/uploads/2019/03/f" + i + "-1.png"));
        }
        StringBuilder html = new StringBuilder(size + 200);
        int n = 0;
        while (html.length() < size) {
            int i = n++ % 1_500;
            String url = OLD + "/wp-content/uploads/2019/03/f" + i + "-300x200.png";
            html.append("<p><img class=\"wp-image-")
                    .append(i)
                    .append("\">")
                    .append(url)
                    .append(" &amp; ")
                    .append("x".repeat(Math.max(0, 100 - url.length() - 40)))
                    .append("</p>\n");
        }
        String in = html.toString();

        String rewritten = bounded("rewrite 20 MB", in.length(), () -> BaseUrlRewriter.rewrite(in, OLD, SITE));
        assertThat(rewritten)
                .startsWith("<p><img class=\"wp-image-0\">" + SITE + "/wp-content/uploads/2019/03/f0-300x200.png");
        String remapped = bounded("remap 20 MB", in.length(), () -> AttachmentUrlRemap.remap(in, entries));
        assertThat(remapped)
                .startsWith("<p><img class=\"wp-image-0\">" + SITE + "/wp-content/uploads/2019/03/f0-1-300x200.png");
        assertThat(remapped).contains(OLD + "/wp-content/uploads/2019/03/f1499-300x200.png");
        String ids = bounded("ids 20 MB", in.length(), () -> BlockIdRemap.remap(in, PLUS_ONE));
        assertThat(ids).startsWith("<p><img class=\"wp-image-1\">");
    }

    @Test
    void manyGalleryIds() {
        StringBuilder list = new StringBuilder();
        StringBuilder json = new StringBuilder();
        for (int i = 1; i <= 100_000; i++) {
            list.append(i == 1 ? "" : ",").append(i);
            json.append(i == 1 ? "" : ",").append(i);
        }
        String in = "[gallery ids=\"" + list + "\"]\n<!-- wp:gallery {\"ids\":[" + json + "]} /-->\n";
        String out = bounded("gallery ids", in.length(), () -> BlockIdRemap.remap(in, PLUS_ONE));
        assertThat(out).startsWith("[gallery ids=\"2,3,4,");
        assertThat(out).contains(",100001\"]\n<!-- wp:gallery {\"ids\":[2,3,");
        assertThat(out).endsWith(",100001]} /-->\n");
    }

    @Test
    void quadraticKeysDoNotExplode() {
        List<Entry> entries = new ArrayList<>();
        StringBuilder stem = new StringBuilder("p");
        StringBuilder text = new StringBuilder();
        long keyChars = 0;
        for (int i = 0; i < 10_000; i++) {
            String url = "http://h.test/u/" + stem + ".png";
            entries.add(new Entry(url, "http://n.test/u/" + stem + "-1.png"));
            keyChars += url.length();
            if (i % 10 == 0) {
                text.append(url, 0, url.length() - 4).append("-300x200.png\n");
            }
            stem.append(i % 10);
        }
        String in = text.toString();
        String out = bounded(
                "prefix stems",
                in.length() + keyChars,
                QUADRATIC_KEYS_LIMIT,
                () -> AttachmentUrlRemap.remap(in, entries));
        assertThat(out).startsWith("http://n.test/u/p-1-300x200.png\nhttp://n.test/u/p0123456789-1-300x200.png\n");
    }

    @Test
    void pathologicalUrls() {
        int n = 2_000_000;
        Map<String, String> inputs = Map.of(
                "one long URL",
                        "<p>" + OLD + "/" + "a".repeat(n) + "</p><a href=\"" + OLD + "/" + "b".repeat(n) + "\">x</a>",
                "slashes", "<p>" + "//".repeat(n) + "</p>",
                "scheme letters", "<p>" + "a".repeat(n) + "://x</p>" + "a".repeat(n) + ":\\/\\/",
                "ampersands", "<p>" + "&".repeat(n) + "//127.0.0.1:8099/old/x" + "&amp;".repeat(n / 5) + "</p>",
                "numeric references",
                        "<p>&#" + "0".repeat(n) + "47;//127.0.0.1:8099/old/x &#x" + "0".repeat(n) + "</p>",
                "named references", "<p>" + ("&" + "a".repeat(38)).repeat(n / 40) + " //127.0.0.1:8099/old/x</p>",
                "url functions", "<div style=\"" + "url(\"url(".repeat(n / 10) + "\"></div>",
                "host anchors", "<p>" + "example.org".repeat(n / 11) + "/old/x</p>",
                "ports and dots",
                        "<a href=\"http://127.0.0.1:" + "9".repeat(n) + "/old/x\">x</a><a href=\"" + OLD + "/"
                                + "../".repeat(n / 3) + "x\">y</a>",
                "ipv6",
                        "<a href=\"http://[" + "0:".repeat(n / 2) + "1]/old/x\">x</a><p>http://[" + ":".repeat(n)
                                + "]/old</p>");
        for (Map.Entry<String, String> input : inputs.entrySet()) {
            String in = input.getValue();
            bounded("rewrite " + input.getKey(), in.length(), () -> BaseUrlRewriter.rewrite(in, OLD, SITE));
            bounded(
                    "rewrite domain " + input.getKey(),
                    in.length(),
                    () -> BaseUrlRewriter.rewrite(in, "http://example.org/old", SITE));
            bounded(
                    "remap " + input.getKey(),
                    in.length(),
                    () -> AttachmentUrlRemap.remap(in, List.of(new Entry(OLD + "/x", SITE + "/y"))));
            bounded("ids " + input.getKey(), in.length(), () -> BlockIdRemap.remap(in, PLUS_ONE));
        }
    }

    @Test
    void manyMatches() {
        String url = OLD + "/wp-content/uploads/2019/03/photo-300x200.png";
        String text = ("(" + url + ") ").repeat(100_000);
        String attributes = ("<img src=\"" + url + "\" class=\"wp-image-10\" style=\"background:url(" + url + ")\">")
                .repeat(50_000);
        String in = "<p>" + text + "</p>" + attributes + "[gallery ids=\"10\"]".repeat(50_000);

        String rewritten = bounded("rewrite many", in.length(), () -> BaseUrlRewriter.rewrite(in, OLD, SITE));
        assertThat(rewritten).doesNotContain(OLD);
        List<Entry> entries = List.of(new Entry(OLD + "/wp-content/uploads/2019/03/photo.png", SITE + "/p-1.png"));
        String remapped = bounded("remap many", in.length(), () -> AttachmentUrlRemap.remap(in, entries));
        assertThat(remapped).doesNotContain(OLD);
        String ids = bounded("ids many", in.length(), () -> BlockIdRemap.remap(in, PLUS_ONE));
        assertThat(ids).doesNotContain("wp-image-10\"").doesNotContain("ids=\"10\"");
    }

    /** A host name the IDN rules cannot take, in every place a URL is read: left as it is, never an exception. */
    @Test
    void overlongNonAsciiHosts() {
        String label = "日".repeat(1_024);
        String host = label + ".example";
        String url = "http://" + host + "/old/x";
        List<String> inputs = List.of(
                "<a href=\"" + url + "\">x</a>",
                "<p>see " + url + " now</p>",
                "<!-- wp:image {\"url\":\"" + url + "\"} /-->",
                "<div style=\"background:url(" + url + ")\"></div>",
                "<p>//" + host + "/old/x</p>",
                "<p>见http://example.com，" + "好".repeat(1_000) + "</p>",
                "<p>http://example.org" + "é".repeat(100_000) + "/old/x</p>",
                "<a href=\"http://" + "a".repeat(254) + "/old/x\">long</a>",
                "<a href=\"http://" + ("x".repeat(63) + ".").repeat(1_000) + "example/old/x\">labels</a>",
                "<a href=\"http://" + "%E6%97%A5".repeat(2_000) + "/old/x\">escaped</a>");
        for (String in : inputs) {
            for (String base :
                    List.of(OLD, "http://example.org/old", "http://example.com/old", "http://bücher.example")) {
                assertThat(bounded("host " + in.length(), in.length(), () -> BaseUrlRewriter.rewrite(in, base, SITE)))
                        .isEqualTo(in);
            }
        }
        // as the old base itself, and as a single URL
        String in = "<a href=\"" + url + "\">x</a>";
        assertThat(BaseUrlRewriter.rewrite(in, "http://" + host + "/old", SITE)).isEqualTo(in);
        assertThat(BaseUrlRewriter.rewrite(in, OLD, "http://" + host)).isEqualTo(in);
        assertThat(BaseUrlRewriter.rewriteUrl(url, OLD, SITE)).isEqualTo(url);
        assertThat(BaseUrlRewriter.rewriteUrl(url, "http://" + host + "/old", SITE))
                .isEqualTo(url);
        // 253 characters is still a host name, 254 is not
        String longest = ("a".repeat(49) + ".").repeat(5) + "abc";
        assertThat(longest).hasSize(253);
        assertThat(BaseUrlRewriter.rewriteUrl("http://" + longest + "/old/x", "http://" + longest + "/old", SITE))
                .isEqualTo(SITE + "/x");
        assertThat(BaseUrlRewriter.rewriteUrl("http://a" + longest + "/old/x", "http://a" + longest + "/old", SITE))
                .isEqualTo("http://a" + longest + "/old/x");
    }

    @Test
    void pathologicalStyles() {
        int n = 1_000_000;
        String url = OLD + "/a.png";
        List<String> styles = List.of(
                "url('".repeat(n / 5),
                "url(".repeat(n / 4) + url,
                "'" + "\\'".repeat(n / 2),
                "\\".repeat(n),
                "/*".repeat(n / 2),
                "/* " + "*".repeat(n) + " url(" + url + ")",
                "u\\72 l(".repeat(n / 7) + url + ")",
                ("url(" + url + "\\29 ").repeat(n / 40),
                "a:'" + "x\n'".repeat(n / 3) + " url(" + url + ")",
                ("-".repeat(50) + "url(" + url + ") 1e").repeat(n / 100),
                "url(" + " ".repeat(n) + url + " ".repeat(n),
                "url(" + "\\0 ".repeat(n / 3));
        for (String style : styles) {
            String in = "<div style=\"" + style.replace("\"", "&quot;") + "\">x</div>";
            bounded("style " + style.substring(0, 6), in.length(), () -> BaseUrlRewriter.rewrite(in, OLD, SITE));
        }
    }

    @Test
    void pathologicalTextHosts() {
        int n = 1_000_000;
        List<String> texts = List.of(
                "http://" + "@".repeat(n) + "example.org/old/x",
                ("http://example.org" + "@").repeat(n / 20),
                "http://example.org" + ":".repeat(n),
                "http://example.org:" + "8".repeat(n) + "/old/x",
                "http://example.org" + "%41".repeat(n / 3) + "/old/x",
                "http://example.org" + ".".repeat(n) + "/old/x",
                "http://example.org" + "-".repeat(n) + " x",
                ("http://example.org。").repeat(n / 20),
                "example.org".repeat(n / 11) + "@",
                "//".repeat(n / 2) + "example.org/old/x",
                ("example.org/old/" + "\u0000").repeat(n / 20));
        for (String text : texts) {
            String in = "<p>" + text + "</p>";
            bounded(
                    "text " + text.substring(0, 20),
                    in.length(),
                    () -> BaseUrlRewriter.rewrite(in, "http://example.org/old", SITE));
            bounded(
                    "text at root " + text.substring(0, 20),
                    in.length(),
                    () -> BaseUrlRewriter.rewrite(in, "http://example.org", SITE));
        }
    }

    /** The base host again and again in one run without a space: the run is read once, not once per host. */
    @Test
    void baseHostRepeatedInOneRun() {
        int size = 2_000_000;
        for (String separator : List.of("!", ",", "。", "!x,", ":80!", "…")) {
            String unit = "example.org" + separator;
            String run = unit.repeat(size / unit.length());
            for (String text : List.of(run, "http://" + run, "//" + run, "see " + run + " end")) {
                String in = "<p>" + text + "</p>";
                String left = bounded(
                        "host run " + separator,
                        in.length(),
                        () -> BaseUrlRewriter.rewrite(in, "http://example.org/old", SITE));
                assertThat(left).isEqualTo(in);
                String rewritten = bounded(
                        "host run at root " + separator,
                        in.length(),
                        () -> BaseUrlRewriter.rewrite(in, "http://example.org", SITE));
                // a port belongs to the URL, the rest of the separator stays
                String kept = separator.startsWith(":80") ? separator.substring(3) : separator;
                assertThat(rewritten).contains("example.test/" + kept + "example.test/");
            }
        }
    }

    /** 100,000 entries: the index is built within three times the size of the entries' strings. */
    @Test
    void attachmentIndexStaysNearTheSizeOfItsStrings() {
        List<Entry> entries = new ArrayList<>();
        long stringBytes = 0;
        for (int i = 0; i < 50_000; i++) {
            String name = "2019/" + (10 + i % 3) + "/photo-" + i + (i % 7 == 0 ? "-scaled" : "") + ".jpg";
            String original = "http://old.example.org/blog/wp-content/uploads/" + name;
            String rewritten = "https://new.example.com/wp-content/uploads/" + name;
            String moved = "https://new.example.com/wp-content/uploads/" + name.replace(".jpg", "-1.jpg");
            entries.add(new Entry(original, moved));
            entries.add(new Entry(rewritten, moved));
            // a string of n Latin characters takes about n + 40 bytes
            stringBytes += original.length() + rewritten.length() + moved.length() + 120;
        }
        var threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        long before = threads.getCurrentThreadAllocatedBytes();
        AttachmentUrlRemap remap = assertTimeoutPreemptively(LIMIT, () -> AttachmentUrlRemap.of(entries));
        long allocated = threads.getCurrentThreadAllocatedBytes() - before;
        assertThat(allocated)
                .as("bytes allocated to index %d entries holding %d bytes of strings", entries.size(), stringBytes)
                .isLessThan(3 * stringBytes);

        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 100_000; i++) {
            int k = i % 50_000;
            text.append("<img src=\"http://old.example.org/blog/wp-content/uploads/2019/")
                    .append(10 + k % 3)
                    .append("/photo-")
                    .append(k)
                    .append("-150x150.jpg\"> ");
        }
        String in = text.toString();
        String out = bounded("remap with 100,000 entries", in.length(), () -> remap.remap(in));
        assertThat(out)
                .startsWith(
                        "<img src=\"https://new.example.com/wp-content/uploads/2019/10/photo-0-scaled-1-150x150.jpg\"> "
                                + "<img src=\"https://new.example.com/wp-content/uploads/2019/11/photo-1-1-150x150.jpg\"> ")
                .doesNotContain("old.example.org");
    }

    @Test
    void attachmentKeysThatInviteRescanning() {
        // 2,000 names that are CJK prefixes of each other, in a long run of CJK text without a space
        List<Entry> chain = new ArrayList<>();
        StringBuilder name = new StringBuilder();
        long keyChars = 0;
        for (int i = 0; i < 2_000; i++) {
            name.append('照');
            String old = "http://h.test/u/" + name;
            chain.add(new Entry(old, "http://n.test/u/" + name + "-1"));
            chain.add(new Entry(old + ".png", "http://n.test/u/" + name + "-1.png"));
            keyChars += 2L * old.length() + 4;
        }
        String cjk = ("http://h.test/u/" + "照".repeat(5_000) + "好 ").repeat(100);
        String out = bounded("CJK prefix chain", cjk.length() + keyChars, () -> AttachmentUrlRemap.remap(cjk, chain));
        assertThat(out).isEqualTo(cjk);
        String hit = "http://h.test/u/" + "照".repeat(1_500) + ".png好";
        assertThat(AttachmentUrlRemap.remap(hit, chain)).isEqualTo("http://n.test/u/" + "照".repeat(1_500) + "-1.png好");

        // one long key, and a text that starts it again and again
        String longKey = "http://h.test/u/" + "ab/".repeat(20_000) + "x.png";
        List<Entry> one = List.of(new Entry(longKey, "http://n.test/x.png"));
        String restarts = ("http://h.test/u/" + "ab/".repeat(50)).repeat(5_000) + longKey;
        String restarted = bounded(
                "restarts", restarts.length() + longKey.length(), () -> AttachmentUrlRemap.remap(restarts, one));
        assertThat(restarted).endsWith("http://n.test/x.png").hasSize(restarts.length() - longKey.length() + 19);

        // 20,000 attachments that share a stem and differ in their extension
        List<Entry> extensions = new ArrayList<>();
        long extensionChars = 0;
        for (int i = 0; i < 20_000; i++) {
            String old = "http://h.test/u/p.e" + i;
            extensions.add(new Entry(old, "http://n.test/u/p-1.e" + i));
            extensionChars += old.length();
        }
        String sizes = "http://h.test/u/p-300x200.e19999 http://h.test/u/p-1x1.e0x ".repeat(20_000);
        String sized = bounded(
                "extensions", sizes.length() + extensionChars, () -> AttachmentUrlRemap.remap(sizes, extensions));
        assertThat(sized).startsWith("http://n.test/u/p-1-300x200.e19999 http://h.test/u/p-1x1.e0x ");

        // size suffixes that never end, sentence punctuation that never ends, schemes that never start
        String key = "http://h.test/u/p.png";
        List<Entry> plain = List.of(new Entry(key, "http://n.test/u/p-1.png"));
        for (String text : List.of(
                "http://h.test/u/p" + "-1x1".repeat(250_000) + ".png",
                key + ".".repeat(1_000_000) + "x",
                (key + "!*:.").repeat(40_000) + "x",
                "http:\\/\\/h.test\\/u\\/p.png\\".repeat(40_000),
                "a".repeat(1_000_000) + "://h.test/u/p.png",
                "://".repeat(300_000))) {
            bounded("remap " + text.substring(0, 24), text.length(), () -> AttachmentUrlRemap.remap(text, plain));
        }
    }

    @Test
    void aHundredThousandTermDefinitions() throws IOException {
        // 40,000 categories: a chain of 10,000 whose parents come first, a chain of 10,000 whose parents come
        // later, a ring of 10,000 in which every category names the next and the last names the first, and one
        // id and slug written 10,000 times; then 30,000 tags and 30,000 terms of two taxonomies
        StringBuilder export = new StringBuilder(16_000_000);
        export.append("<?xml version=\"1.0\" encoding=\"UTF-8\" ?>\n")
                .append("<rss version=\"2.0\" xmlns:wp=\"http://wordpress.org/export/1.2/\">\n<channel>\n")
                .append("<wp:wxr_version>1.2</wp:wxr_version>\n")
                .append("<wp:base_site_url>http://many.example.test</wp:base_site_url>\n");
        for (int i = 0; i < 10_000; i++) {
            category(export, i, "down-" + i, i == 0 ? "" : "down-" + (i - 1));
        }
        for (int i = 0; i < 10_000; i++) {
            category(export, 10_000 + i, "up-" + i, i == 9_999 ? "" : "up-" + (i + 1));
        }
        for (int i = 0; i < 10_000; i++) {
            category(export, 20_000 + i, "ring-" + i, "ring-" + (i + 1) % 10_000);
        }
        for (int i = 0; i < 10_000; i++) {
            category(export, 30_000, "same", "same");
        }
        for (int i = 0; i < 30_000; i++) {
            export.append("<wp:tag><wp:term_id>")
                    .append(40_000 + i)
                    .append("</wp:term_id><wp:tag_slug><![CDATA[tag-")
                    .append(i)
                    .append("]]></wp:tag_slug><wp:tag_name><![CDATA[Tag ")
                    .append(i)
                    .append(" &amp; more]]></wp:tag_name></wp:tag>\n");
        }
        for (int i = 0; i < 30_000; i++) {
            export.append("<wp:term><wp:term_id>")
                    .append(70_000 + i)
                    .append("</wp:term_id><wp:term_taxonomy><![CDATA[")
                    .append(i % 2 == 0 ? "genre" : "nav_menu")
                    .append("]]></wp:term_taxonomy><wp:term_slug><![CDATA[term-")
                    .append(i)
                    .append(
                            "]]></wp:term_slug><wp:term_parent><![CDATA[]]></wp:term_parent><wp:term_name><![CDATA[Term ")
                    .append(i)
                    .append("]]></wp:term_name><wp:termmeta><wp:meta_key><![CDATA[k]]></wp:meta_key>")
                    .append(
                            "<wp:meta_value><![CDATA[a:1:{i:0;s:1:\"x\";}]]></wp:meta_value></wp:termmeta></wp:term>\n");
        }
        export.append("</channel>\n</rss>\n");
        Path file = hostileFile(export);

        List<TermEntries.Entry> entries = bounded(
                "100,000 term definitions",
                export.length(),
                () -> TermEntries.of(FirstPass.read(file, WxrReadOptions.LENIENT)));

        assertThat(entries).hasSize(100_000);
        assertThat(entries.get(0).key()).isEqualTo("category:0");
        assertThat(entries.get(9_999).parent()).isEqualTo("down-9998");
        assertThat(entries.get(10_000).parent()).isEqualTo("up-1");
        assertThat(entries.get(29_999).parent()).isEqualTo("ring-0");
        assertThat(entries.get(30_000).key()).isEqualTo("category:30000");
        assertThat(entries.get(39_999).key()).isEqualTo("category:again:10000:30000");
        assertThat(entries.get(40_000).group()).isEqualTo(TermEntries.Group.TAG);
        assertThat(entries.get(40_000).name()).isEqualTo("Tag 0 &amp; more");
        assertThat(entries.get(99_999).taxonomy()).isEqualTo("nav_menu");
        // every entry has a key of its own that a map row holds
        Set<String> keys = new HashSet<>();
        for (TermEntries.Entry entry : entries) {
            keys.add(entry.key());
            assertThat(entry.key().length()).isLessThanOrEqualTo(TermEntries.MAX_KEY);
        }
        assertThat(keys).hasSize(100_000);
    }

    @Test
    void hugeTermFields() throws IOException {
        int size = 3_000_000;
        StringBuilder export = new StringBuilder(8 * size);
        export.append("<?xml version=\"1.0\" encoding=\"UTF-8\" ?>\n")
                .append("<rss version=\"2.0\" xmlns:wp=\"http://wordpress.org/export/1.2/\">\n<channel>\n")
                .append("<wp:wxr_version>1.2</wp:wxr_version>\n")
                .append("<wp:category><wp:category_nicename><![CDATA[")
                .append("s".repeat(size))
                .append("]]></wp:category_nicename><wp:category_parent><![CDATA[")
                .append("p".repeat(size))
                .append("]]></wp:category_parent><wp:cat_name><![CDATA[")
                .append("&amp;".repeat(size / 5))
                .append("]]></wp:cat_name><wp:category_description><![CDATA[")
                .append("<b>&lt;".repeat(size / 7))
                .append("]]></wp:category_description></wp:category>\n")
                .append("<wp:tag><wp:tag_slug><![CDATA[t]]></wp:tag_slug><wp:tag_name><![CDATA[")
                .append("\uD83D\uDE00".repeat(size / 2))
                .append("]]></wp:tag_name></wp:tag>\n")
                .append("<wp:term><wp:term_id>1</wp:term_id><wp:term_taxonomy><![CDATA[")
                .append("x".repeat(size))
                .append("]]></wp:term_taxonomy><wp:term_slug><![CDATA[y]]></wp:term_slug><wp:term_name><![CDATA[")
                .append("n".repeat(size))
                .append("]]></wp:term_name></wp:term>\n")
                .append("</channel>\n</rss>\n");
        Path file = hostileFile(export);

        List<ImportProblem> problems = bounded("huge term fields", export.length(), () -> {
            List<ImportProblem> lines = new ArrayList<>();
            Counts counts = Counts.empty();
            for (TermEntries.Entry entry : TermEntries.of(FirstPass.read(file, WxrReadOptions.LENIENT))) {
                assertThat(entry.key().length()).isLessThanOrEqualTo(TermEntries.MAX_KEY);
                if (entry.group() != TermEntries.Group.TAG) {
                    assertThat(entry.key()).hasSize(71).startsWith("sha256:");
                }
                lines.add(TermStep.problem(entry));
                TermStep.skipUnknownTaxonomy(counts, entry.taxonomy());
            }
            assertThat(counts.skipped().keySet())
                    .allSatisfy(kind -> assertThat(kind.length()).isLessThan(120));
            return lines;
        });

        // what a problem shows of a name is cut, and never in the middle of a character
        assertThat(problems).hasSize(3).allSatisfy(problem -> {
            assertThat(problem.message().length()).isLessThan(200);
            assertThat(problem.item().orElseThrow().length()).isLessThanOrEqualTo(81);
        });
        assertThat(problems.get(1).message())
                .isEqualTo("Failed to import post tag " + "\uD83D\uDE00".repeat(40) + "\u2026");
    }

    @Test
    void hostileMetaValues() {
        Map<String, String> values = new LinkedHashMap<>();
        // deeper than a stored value goes, and deeper than serialized data is read at all
        values.put("deep 1,000", "a:1:{i:0;".repeat(1_000) + "i:1;" + "}".repeat(1_000));
        values.put("deep 100,000", "a:1:{i:0;".repeat(100_000) + "i:1;" + "}".repeat(100_000));
        values.put("open 1,000,000", "a:1:{i:0;".repeat(1_000_000));
        values.put("objects 10,000", "O:1:\"A\":1:{s:1:\"p\";".repeat(10_000) + "i:1;" + "}".repeat(10_000));
        // one text of 1,000,000 characters that 1,000 back-references repeat: a gigabyte if written out
        StringBuilder repeated = new StringBuilder("a:1001:{i:0;s:1000000:\"" + "x".repeat(1_000_000) + "\";");
        for (int i = 1; i <= 1_000; i++) {
            repeated.append("i:").append(i).append(";R:2;");
        }
        values.put("repeated text", repeated.append('}').toString());
        // back-references that multiply: each level repeats the level below a hundred times
        StringBuilder fan = new StringBuilder("a:4:{i:0;s:5000:\"" + "y".repeat(5_000) + "\";");
        int slot = 2;
        for (int level = 1; level <= 3; level++) {
            fan.append("i:").append(level).append(";a:100:{");
            int target = slot;
            slot++;
            for (int i = 0; i < 100; i++) {
                fan.append("i:").append(i).append(";R:").append(target).append(';');
                slot++;
            }
            fan.append('}');
        }
        values.put("multiplying references", fan.append('}').toString());
        values.put("a reference to itself", "a:2:{i:0;a:1:{i:0;R:2;}i:1;R:2;}");
        StringBuilder wide = new StringBuilder("a:200000:{");
        for (int i = 0; i < 200_000; i++) {
            wide.append("i:").append(i).append(";i:").append(i).append(';');
        }
        values.put("wide", wide.append('}').toString());
        values.put("text 10,000,000", "s:10000000:\"" + "z".repeat(10_000_000) + "\";");
        values.put("text beyond the limit", "t".repeat(MetaRules.MAX_TEXT + 1));
        values.put("wrong length", "s:999999999:\"abc\";");
        values.put("huge count", "a:999999999:{i:0;i:1;}");

        Map<String, Optional<JsonNode>> stored = new LinkedHashMap<>();
        for (Map.Entry<String, String> value : values.entrySet()) {
            WxrMeta meta = new WxrMeta("key", value.getValue());
            stored.put(
                    value.getKey(),
                    bounded("meta " + value.getKey(), value.getValue().length(), () -> MetaRules.value(meta)));
        }

        // what is too deep, loops or multiplies stays the text it was
        for (String kept : List.of(
                "deep 1,000",
                "deep 100,000",
                "open 1,000,000",
                "objects 10,000",
                "repeated text",
                "multiplying references",
                "a reference to itself",
                "wrong length",
                "huge count")) {
            assertThat(stored.get(kept)).as(kept).contains(TextNode.valueOf(values.get(kept)));
        }
        assertThat(stored.get("wide")).hasValueSatisfying(value -> {
            assertThat(value.size()).isEqualTo(200_000);
            assertThat(value.get(199_999).asInt()).isEqualTo(199_999);
        });
        assertThat(stored.get("text 10,000,000"))
                .hasValueSatisfying(value -> assertThat(value.asText()).hasSize(10_000_000));
        assertThat(stored.get("text beyond the limit")).isEmpty();
    }

    @Test
    void anItemWithAHundredThousandMetaRows() throws IOException {
        // an item of 100,000 rows, read from a file as a job reads it and turned into the rows a post gets
        StringBuilder export = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\" ?>\n"
                + "<rss version=\"2.0\" xmlns:wp=\"http://wordpress.org/export/1.2/\">\n<channel>\n"
                + "<wp:wxr_version>1.2</wp:wxr_version>\n<item><title>Many rows</title><wp:post_id>7</wp:post_id>"
                + "<wp:post_type>post</wp:post_type>\n");
        for (int i = 0; i < 100_000; i++) {
            String key = switch (i % 5) {
                case 0 -> "_edit_lock";
                case 1 -> "_edit_last";
                case 2 -> "_thumbnail_id";
                case 3 -> "many";
                default -> "key-" + i;
            };
            String value = i % 10 == 3 ? "a:2:{i:0;i:" + i + ";i:1;s:1:\"x\";}" : Integer.toString(i % 1_000);
            export.append("<wp:postmeta><wp:meta_key><![CDATA[")
                    .append(key)
                    .append("]]></wp:meta_key><wp:meta_value><![CDATA[")
                    .append(value)
                    .append("]]></wp:meta_value></wp:postmeta>\n");
        }
        export.append("</item>\n</channel>\n</rss>\n");
        Path file = hostileFile(export);
        Map<Long, UserId> authors = new HashMap<>();
        for (long id = 0; id < 500; id++) {
            authors.put(id, UserId.of(1_000 + id));
        }

        MetaRules.PostRows rows = bounded("item of 100,000 meta rows", export.length(), () -> {
            try (WxrReader reader = WxrReader.open(new BufferedInputStream(Files.newInputStream(file)))) {
                WxrItem item = null;
                while (reader.hasNext()) {
                    if (reader.next() instanceof WxrItem read) {
                        item = read;
                    }
                }
                assertThat(ItemStep.weight(item)).isGreaterThan(1_000_000);
                return MetaRules.postMeta(item.postMeta(), authors);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });

        // a fifth is the lock; of the editors half are authors of the export; the featured image is one, the last
        assertThat(rows.entries()).hasSize(20_000 + 20_000 + 10_000);
        assertThat(rows.thumbnail()).isEqualTo(OptionalLong.of(997));
        assertThat(rows.leftOut()).isEmpty();
        assertThat(rows.entries().get(1).value().toString()).isEqualTo("[3,\"x\"]");
    }

    @Test
    void hostileDatesAndNumbers() {
        // a megabyte of text where a date or a number is expected
        String digits = "9".repeat(1_000_000);
        for (String text : List.of(
                digits,
                "2020-01-02 03:04:05." + digits,
                "2020-01-02 " + " ".repeat(1_000_000),
                "-".repeat(1_000_000),
                "0000-00-00 00:00:00" + "0".repeat(1_000_000))) {
            assertThat(bounded("date of " + text.length(), text.length(), () -> ItemDates.parse(text))
                            .kind())
                    .isEqualTo(ItemDates.Kind.INVALID);
            assertThat(bounded("gmt date of " + text.length(), text.length(), () -> ItemDates.gmt(text)))
                    .isEmpty();
        }
        assertThat(bounded("number", digits.length(), () -> MetaRules.phpInt(digits)))
                .isZero();
        assertThat(bounded("exponent", digits.length(), () -> MetaRules.phpInt("1e" + digits)))
                .isZero();
        assertThat(bounded("fraction", digits.length(), () -> MetaRules.phpInt("7." + "1".repeat(1_000_000))))
                .isEqualTo(7);
        assertThat(bounded("blanks", digits.length(), () -> MetaRules.phpInt(" ".repeat(1_000_000) + "12")))
                .isEqualTo(12);
        // a key of an item whose every field is a megabyte
        WxrItem item = WxrItem.builder()
                .title(digits)
                .postType(digits)
                .postDate(digits)
                .postName(digits)
                .guid(digits)
                .content(digits)
                .excerpt(digits)
                .build();
        assertThat(bounded("key", 7L * digits.length(), () -> ItemStep.key(item)))
                .hasSize(69);
    }

    private static void category(StringBuilder export, int id, String slug, String parent) {
        export.append("<wp:category><wp:term_id>")
                .append(id)
                .append("</wp:term_id><wp:category_nicename><![CDATA[")
                .append(slug)
                .append("]]></wp:category_nicename><wp:category_parent><![CDATA[")
                .append(parent)
                .append("]]></wp:category_parent><wp:cat_name><![CDATA[")
                .append(slug)
                .append("]]></wp:cat_name></wp:category>\n");
    }

    /** Writes an export under {@code target}, for the reader to read from a file as a job reads its spooled one. */
    private static Path hostileFile(CharSequence export) throws IOException {
        Path directory = Files.createDirectories(Path.of("target", "hostile-exports"));
        return Files.writeString(directory.resolve(UUID.randomUUID() + ".xml"), export, StandardCharsets.UTF_8);
    }

    @Test
    void hostileAttachmentNames() {
        java.util.function.Function<String, Optional<String>> png = type -> Optional.of("png");
        String url = OLD + "/wp-content/uploads/2019/03/photo.png";
        // a header of a hundred thousand parts
        String parts = "attachment; " + "filename=a.png; x=y; ".repeat(100_000);
        assertThat(bounded(
                        "header parts",
                        parts.length(),
                        () -> AttachmentFetcher.fileName(url, List.of(parts), "image/png", png)))
                .isEqualTo("a.png");
        // a million separators, with and without a name after them
        String separators = ";".repeat(1_000_000);
        assertThat(bounded(
                        "separators",
                        separators.length(),
                        () -> AttachmentFetcher.fileName(url, List.of(separators), "image/png", png)))
                .isEqualTo("photo.png");
        String late = separators + "filename=late.png";
        assertThat(bounded("late name", late.length(), () -> AttachmentFetcher.fileName(url, List.of(late), null, png)))
                .isEqualTo("late.png");
        String signs = "attachment; " + "=".repeat(1_000_000);
        assertThat(bounded("signs", signs.length(), () -> AttachmentFetcher.fileName(url, List.of(signs), null, png)))
                .isEqualTo("photo.png");
        // a thousand headers
        List<String> headers = new ArrayList<>();
        for (int i = 0; i < 1_000; i++) {
            headers.add("attachment; filename=\"h" + i + ".png\"");
        }
        assertThat(bounded("headers", 30_000, () -> AttachmentFetcher.fileName(url, headers, null, png)))
                .isEqualTo("h999.png");
        // a name of a million characters, with and without an extension
        String longName = "attachment; filename=\"" + "n".repeat(1_000_000) + "\"";
        assertThat(bounded(
                        "long name",
                        longName.length(),
                        () -> AttachmentFetcher.fileName(url, List.of(longName), "image/png", png)))
                .hasSize(1_000_004)
                .endsWith("n.png");
        // names that climb, and names with control characters: taken as they are, for the media library to clean
        for (String name : List.of(
                "../../../../etc/passwd",
                "..\\..\\windows\\win.ini",
                "/etc/shadow",
                "a\u0000b.png",
                "a\u0001\u001f\u007f.png",
                "\u202egnp.exe",
                "con.png",
                "a\tb.png")) {
            String header = "attachment; filename=\"" + name + "\"";
            assertThat(bounded(
                            "name", header.length(), () -> AttachmentFetcher.fileName(url, List.of(header), null, png)))
                    .isEqualTo(name);
        }
        // a URL of two million characters, as a path, a query and a run of slashes
        for (String tail : List.of("a".repeat(2_000_000), "x.png?" + "q".repeat(2_000_000), "/".repeat(2_000_000))) {
            String longUrl = OLD + "/" + tail;
            assertThat(bounded(
                            "url", longUrl.length(), () -> AttachmentFetcher.fileName(longUrl, List.of(), null, png)))
                    .isNotEmpty();
        }
    }

    @Test
    void hostileAttachmentFoldersAndUrls() {
        java.time.YearMonth now = java.time.YearMonth.of(2026, 12);
        Optional<java.time.LocalDateTime> date = Optional.of(java.time.LocalDateTime.of(2020, 1, 2, 3, 4, 5));
        // a folder is two numbers or nothing: no path of the value is followed
        for (String file : List.of(
                "../../../../etc/passwd",
                "2019/03/../../../../etc/passwd",
                "/2019/03/x.png",
                "2019\\03\\x.png",
                "2019/03\u0000/x.png",
                "9999/12/" + "x".repeat(2_000_000),
                "9".repeat(2_000_000))) {
            java.time.YearMonth folder = bounded(
                    "folder",
                    file.length(),
                    () -> AttachmentStep.folder(List.of(new WxrMeta("_wp_attached_file", file)), date, now));
            assertThat(folder.getYear()).isBetween(0, 9999);
        }
        // a hundred thousand rows before the one that counts
        List<WxrMeta> many = new ArrayList<>();
        for (int i = 0; i < 100_000; i++) {
            many.add(new WxrMeta("k" + i, "2001/01/x.png"));
        }
        many.add(new WxrMeta("_wp_attached_file", "2019/03/x.png"));
        assertThat(bounded("rows", 2_000_000, () -> AttachmentStep.folder(many, date, now)))
                .isEqualTo(java.time.YearMonth.of(2019, 3));
        // a post dated outside the years a folder can name
        assertThat(AttachmentStep.folder(List.of(), Optional.of(java.time.LocalDateTime.of(12_345, 1, 1, 0, 0)), now))
                .isEqualTo(now);
        assertThat(AttachmentStep.folder(List.of(), Optional.of(java.time.LocalDateTime.of(-5, 1, 1, 0, 0)), now))
                .isEqualTo(now);

        // URLs of two million characters are not kept for the fix-ups
        String huge = "http://files.example.test/" + "u".repeat(2_000_000);
        JsonNode data = bounded("data", 3L * huge.length(), () -> AttachmentStep.data(huge, huge + "g", huge + "f"));
        assertThat(data.path("urls")).isEmpty();
        // two million characters to encode, of every kind
        for (String run : List.of(" ", "%", "\u00e9", "\ud83d\ude00", "\ud83d", "a")) {
            String odd = "http://files.example.test/" + run.repeat(2_000_000 / run.length());
            String encoded = bounded("encode", 12L * odd.length(), () -> AttachmentFetcher.encoded(odd));
            assertThat(encoded).startsWith("http://files.example.test/");
            assertThat(AttachmentFetcher.hostOf(odd)).isEmpty();
        }
        WxrItem item = WxrItem.builder()
                .postType("attachment")
                .attachmentUrl("/" + "p".repeat(2_000_000))
                .build();
        assertThat(bounded("path", 2_000_000, () -> AttachmentStep.remoteUrl(item, OLD)))
                .startsWith(OLD + "/p");
    }

    @Test
    void aPostWithTenThousandImagesThroughTheThreeRewriters() {
        // ten thousand attachments, each named by its URL, a generated size, its id in a class, a data-id and twice
        // in a list of ids: the base URL rewrite, then the map with each attachment under both URLs, then the ids
        int images = 10_000;
        List<Entry> entries = new ArrayList<>(2 * images);
        StringBuilder in = new StringBuilder("<!-- wp:gallery {\"ids\":[");
        StringBuilder expected = new StringBuilder("<!-- wp:gallery {\"ids\":[");
        for (int i = 1; i <= images; i++) {
            in.append(i == 1 ? "" : ",").append(i);
            expected.append(i == 1 ? "" : ",").append(i + 1);
            String old = OLD + "/wp-content/uploads/2019/03/img-" + i + ".png";
            String now = SITE + "/wp-content/uploads/sites/2/2019/03/pic-" + i + ".png";
            entries.add(new Entry(old, now));
            entries.add(new Entry(BaseUrlRewriter.rewriteUrl(old, OLD, SITE), now));
        }
        in.append("]} -->\n<figure class=\"wp-block-gallery\">");
        expected.append("]} -->\n<figure class=\"wp-block-gallery\">");
        for (int i = 1; i <= images; i++) {
            in.append("<img src=\"" + OLD + "/wp-content/uploads/2019/03/img-" + i + "-150x150.png\" srcset=\"" + OLD
                    + "/wp-content/uploads/2019/03/img-" + i + ".png 40w\" data-id=\"" + i + "\" class=\"wp-image-" + i
                    + "\"/>");
            expected.append("<img src=\"" + SITE + "/wp-content/uploads/sites/2/2019/03/pic-" + i
                    + "-150x150.png\" srcset=\"" + SITE + "/wp-content/uploads/sites/2/2019/03/pic-" + i
                    + ".png 40w\" data-id=\"" + (i + 1) + "\" class=\"wp-image-" + (i + 1) + "\"/>");
        }
        in.append("</figure>\n<!-- /wp:gallery -->\n[gallery ids=\"1,2,3\"]");
        expected.append("</figure>\n<!-- /wp:gallery -->\n[gallery ids=\"2,3,4\"]");
        String content = in.toString();
        AttachmentUrlRemap remap = AttachmentUrlRemap.of(entries);

        String out = bounded(
                "ten thousand images",
                content.length(),
                () -> BlockIdRemap.remap(remap.remap(BaseUrlRewriter.rewrite(content, OLD, SITE)), PLUS_ONE));

        assertThat(out).isEqualTo(expected.toString());
        // a text that was rewritten holds nothing the three would change again, but the ids, which only count on
        assertThat(remap.remap(BaseUrlRewriter.rewrite(out, OLD, SITE))).isEqualTo(out);
    }

    @Test
    void aRepairWithAHugeDetail() {
        String detail = "x".repeat(2_000_000);
        ImportProblem problem = bounded(
                "repair",
                detail.length(),
                () -> ReportStep.problem(new org.quarkword.lib.wxr.WxrProblem(
                        org.quarkword.lib.wxr.WxrProblem.Kind.ILLEGAL_CHARACTER, 7, 9, detail)));
        assertThat(problem.code()).isEqualTo("wxr:illegal_character");
        assertThat(problem.line()).isEqualTo(7);
        assertThat(problem.column()).isEqualTo(9);
        assertThat(problem.message()).hasSize(ReportStep.MAX_DETAIL);
        assertThat(ReportStep.problem(new org.quarkword.lib.wxr.WxrProblem(
                                org.quarkword.lib.wxr.WxrProblem.Kind.TRUNCATED, -1, -1, null))
                        .message())
                .isEmpty();
    }

    private static <T> T bounded(String label, long size, Supplier<T> work) {
        return bounded(label, size, LIMIT, work);
    }

    private static <T> T bounded(String label, long size, Duration limit, Supplier<T> work) {
        return assertTimeoutPreemptively(limit, () -> {
            var threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
            long before = threads.getCurrentThreadAllocatedBytes();
            T result = work.get();
            long allocated = threads.getCurrentThreadAllocatedBytes() - before;
            assertThat(allocated)
                    .as("bytes allocated for %s (%d chars)", label, size)
                    .isLessThan(200L * size + 10_000_000L);
            return result;
        });
    }
}
