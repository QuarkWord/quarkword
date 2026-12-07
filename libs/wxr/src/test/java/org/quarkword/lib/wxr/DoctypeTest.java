package org.quarkword.lib.wxr;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/**
 * What the reader says of each DOCTYPE ({@link WxrReader#doctypes()}), and the option that ends the reading at one
 * inside the document. Whatever a DOCTYPE names is never fetched, read or expanded.
 */
class DoctypeTest {

    private static final String DECLARATION = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n";

    private static String doc(String doctype, String channelBody) {
        String doc = TestWxr.doc(channelBody);
        return doc.substring(0, DECLARATION.length()) + doctype + doc.substring(DECLARATION.length());
    }

    private static String item(long id) {
        return "<item><title>T" + id + "</title><wp:post_id>" + id + "</wp:post_id></item>";
    }

    private static List<WxrDoctype> doctypes(byte[] xml, WxrReadOptions options, List<String> titles) {
        try (WxrReader reader = WxrReader.open(new java.io.ByteArrayInputStream(xml), options)) {
            while (reader.hasNext()) {
                if (reader.next() instanceof WxrItem item) {
                    titles.add(item.title());
                }
            }
            return reader.doctypes();
        }
    }

    private static List<WxrDoctype> doctypes(String xml) {
        return doctypes(xml.getBytes(StandardCharsets.UTF_8), WxrReadOptions.LENIENT, new java.util.ArrayList<>());
    }

    @Test
    void eachDoctypeIsDescribed() {
        assertThat(doctypes(doc("<!DOCTYPE rss>\n", item(1))))
                .containsExactly(new WxrDoctype(2, 1, false, true, false, false));
        assertThat(doctypes(doc("<!DOCTYPE rss PUBLIC \"-//x//EN\" \"http://example.test/x.dtd\">\n", item(1))))
                .containsExactly(new WxrDoctype(2, 1, false, true, false, false));
        assertThat(doctypes(doc("<!DOCTYPE html SYSTEM \"x.dtd\">\n", item(1)))
                        .get(0)
                        .internalSubset())
                .isFalse();
        assertThat(doctypes(doc("<!-- c --><?pi x?><!DOCTYPE rss>\n", item(1))))
                .containsExactly(new WxrDoctype(2, 19, false, true, false, false));
        // a subset, even an empty one; a bracket inside a quoted identifier is none
        assertThat(doctypes(doc("<!DOCTYPE rss []>\n", item(1))).get(0).internalSubset())
                .isTrue();
        assertThat(doctypes(doc("<!DOCTYPE rss [<!ENTITY a \"b\">]>\n", item(1)))
                        .get(0)
                        .internalSubset())
                .isTrue();
        assertThat(doctypes(doc("<!DOCTYPE rss SYSTEM \"a[b\">\n", item(1)))
                        .get(0)
                        .internalSubset())
                .isFalse();
        assertThat(doctypes(doc("<!doctype rss>\n", item(1))).get(0).upperCase())
                .isFalse();
        assertThat(doctypes(doc("<!DocType rss>\n", item(1))).get(0).upperCase())
                .isFalse();
        // inside the document
        assertThat(doctypes(doc("", item(1) + "<!DOCTYPE x>" + item(2))))
                .singleElement()
                .satisfies(d -> assertThat(d.inDocument()).isTrue());
        assertThat(doctypes(doc("", item(1)))).isEmpty();
    }

    @Test
    void aByteOrderMarkIsNoted() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        bytes.writeBytes(new byte[] {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF});
        bytes.writeBytes(doc("<!DOCTYPE rss>\n", item(1)).getBytes(StandardCharsets.UTF_8));
        assertThat(doctypes(bytes.toByteArray(), WxrReadOptions.LENIENT, new java.util.ArrayList<>()))
                .singleElement()
                .satisfies(d -> assertThat(d.afterByteOrderMark()).isTrue());
    }

    @Test
    void aDoctypeInTheDocumentEndsTheReadingWhenAsked() {
        String xml = doc("", item(1) + "\n<!DOCTYPE x>\n" + item(2));
        List<String> skipped = new java.util.ArrayList<>();
        doctypes(xml.getBytes(StandardCharsets.UTF_8), WxrReadOptions.LENIENT, skipped);
        assertThat(skipped).containsExactly("T1", "T2");
        List<String> ended = new java.util.ArrayList<>();
        TestWxr.Result r = TestWxr.read(xml, WxrReadOptions.LENIENT.withDoctypeInDocumentEnds(true));
        doctypes(xml.getBytes(StandardCharsets.UTF_8), WxrReadOptions.LENIENT.withDoctypeInDocumentEnds(true), ended);
        assertThat(ended).containsExactly("T1");
        assertThat(r.kinds()).containsExactly(WxrProblem.Kind.DOCTYPE, WxrProblem.Kind.MALFORMED);
        // one before the root is skipped either way
        List<String> before = new java.util.ArrayList<>();
        doctypes(
                doc("<!DOCTYPE rss>\n", item(1)).getBytes(StandardCharsets.UTF_8),
                WxrReadOptions.LENIENT.withDoctypeInDocumentEnds(true),
                before);
        assertThat(before).containsExactly("T1");
    }

    @Test
    void whatADoctypeNamesIsNeverFetchedOrExpanded() throws Exception {
        AtomicInteger asked = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            asked.incrementAndGet();
            byte[] dtd = "<!ENTITY e \"expanded\">".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, dtd.length);
            exchange.getResponseBody().write(dtd);
            exchange.close();
        });
        server.start();
        try {
            String at = "http://127.0.0.1:" + server.getAddress().getPort();
            for (String doctype : List.of(
                    "<!DOCTYPE rss SYSTEM \"" + at + "/a.dtd\">\n",
                    "<!DOCTYPE rss PUBLIC \"-//x//EN\" \"" + at + "/b.dtd\">\n",
                    "<!DOCTYPE rss [<!ENTITY e SYSTEM \"" + at + "/c\"><!ENTITY % p SYSTEM \"" + at + "/d\">%p;]>\n",
                    "<!DOCTYPE rss [<!ENTITY e \"expanded\">]>\n")) {
                for (WxrReadOptions options :
                        List.of(WxrReadOptions.LENIENT, WxrReadOptions.LENIENT.withDoctypeInDocumentEnds(true))) {
                    TestWxr.Result r = TestWxr.read(doc(doctype, item(1).replace("T1", "T&e;")), options);
                    assertThat(r.items().get(0).title()).as(doctype).isEqualTo("T&e;");
                }
            }
            assertThat(asked.get()).isZero();
        } finally {
            server.stop(0);
        }
    }
}
