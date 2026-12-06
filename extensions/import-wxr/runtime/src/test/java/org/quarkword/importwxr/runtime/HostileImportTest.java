package org.quarkword.importwxr.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.quarkword.importwxr.runtime.AttachmentUrlRemap.Entry;

/**
 * Hostile content for the content rewriters: every case finishes within 10 seconds and allocates at most {@code 200 *
 * size + 10 MB}, where {@code size} is the input's size in characters.
 */
class HostileImportTest {

    private static final Duration LIMIT = Duration.ofSeconds(10);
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
        String out = bounded("prefix stems", in.length() + keyChars, () -> AttachmentUrlRemap.remap(in, entries));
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

    private static <T> T bounded(String label, long size, Supplier<T> work) {
        return assertTimeoutPreemptively(LIMIT, () -> {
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
