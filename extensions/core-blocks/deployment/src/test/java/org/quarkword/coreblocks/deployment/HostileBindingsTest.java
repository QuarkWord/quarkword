package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.coreblocks.deployment.BoundRenderersTest.BUTTON;
import static org.quarkword.coreblocks.deployment.BoundRenderersTest.CAPTION;
import static org.quarkword.coreblocks.deployment.BoundRenderersTest.FIGURE;
import static org.quarkword.coreblocks.deployment.BoundRenderersTest.button;
import static org.quarkword.coreblocks.deployment.BoundRenderersTest.echo;
import static org.quarkword.coreblocks.deployment.BoundRenderersTest.image;

import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.core.PostId;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostLookups;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.SystemIdentity;
import org.quarkword.taxonomy.TermSnapshot;

/**
 * Bound values written to break out of the markup a core block renders reach the page exactly as WordPress 7.1.3
 * writes them: rich text through {@code wp_kses_post} (scripts, event handlers, {@code javascript:} and {@code data:}
 * links and frames removed), attributes escaped ({@code javascript:} URLs refused, so the saved value stays), NUL bytes
 * as WordPress keeps or drops them, a value of a megabyte written whole, and 250 nested bound list items whose values
 * are as long as their saved text. The values come from the test source {@code qw-test/echo}; every expected output is
 * WordPress's for the same markup and value. Each render stays within {@link Bounded}'s bound. The post and term
 * sources read hostile arguments, context ids, taxonomies and navigation link ids as WordPress reads them.
 */
class HostileBindingsTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            HostileBindingsTest.class,
            BoundRenderersTest.class,
            CoreRenders.class,
            Bounded.class,
            EchoBindingSource.class,
            BindingRequests.class,
            BindingRequests.MetaKeys.class,
            BindingRequests.PidFilter.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class);

    /** The repeated unit of the megabyte values: 12 characters, 87,382 times. */
    private static final String UNIT = "abcd<b>e</b>";

    private static final int UNITS = 87_382;

    @Inject
    BlockRendering rendering;

    @Inject
    PostFixtures fixtures;

    @Inject
    BindingRequests requests;

    @Inject
    PostLookups lookups;

    @Inject
    SiteScope sites;

    @Inject
    SystemIdentity system;

    @Inject
    LinkBuilder links;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @AfterEach
    void cleanUp() throws Exception {
        fixtures.cleanUp();
    }

    private String render(String label, String markup) {
        return Bounded.bounded(label, markup.length(), () -> CoreRenders.doBlocksOnThisThread(rendering, markup));
    }

    private static String paragraph(String bindings, String saved) {
        return "<!-- wp:paragraph {\"metadata\":{\"bindings\":{" + bindings + "}}} -->" + saved
                + "<!-- /wp:paragraph -->";
    }

    @Test
    void boundValuesReachThePageAsWordPressWritesThem() {
        SoftAssertions soft = new SoftAssertions();
        // rich text: kses keeps the allowed markup and drops scripts, handlers and bad protocols; the saved p keeps
        // its class and id
        soft.assertThat(render(
                        "script and handlers in a paragraph",
                        paragraph(
                                "\"content\":"
                                        + echo("\"New <b>bold</b> <script>alert(1)</script><a href=\\\"javascript:x\\\""
                                                + " onclick=\\\"y\\\">l</a> <img src=x onerror=z>\""),
                                "<p class=\"has-x\" id=\"keep\">Saved <em>old</em></p>")))
                .as("script and handlers in a paragraph")
                .isEqualTo(
                        "<p class=\"has-x wp-block-paragraph\" id=\"keep\">New <b>bold</b> alert(1)<a href=\"x\">l</a>"
                                + " <img src=\"x\"></p>");
        soft.assertThat(render(
                        "style, frame and data: link in a paragraph",
                        paragraph(
                                "\"content\":"
                                        + echo("\"<span style=\\\"color:red;background:url(x)\\\">s</span><iframe"
                                                + " src=\\\"https://e.com\\\"></iframe><a href=\\\"data:text/html,x\\\""
                                                + " target=\\\"_blank\\\" rel=\\\"nofollow\\\" class=\\\"c\\\">d</a><a"
                                                + " href=\\\"https://e.com\\\" title=\\\"t\\\">ok</a>\""),
                                "<p>Saved</p>")))
                .as("style, frame and data: link in a paragraph")
                .isEqualTo("<p class=\"wp-block-paragraph\"><span style=\"color:red;background:url(x)\">s</span><a"
                        + " href=\"text/html,x\" target=\"_blank\" rel=\"nofollow\" class=\"c\">d</a><a"
                        + " href=\"https://e.com\" title=\"t\">ok</a></p>");
        // the button: a javascript: url is refused, rel is entity-escaped, the text goes through kses, and an
        // unsupported title binding changes nothing
        soft.assertThat(render(
                        "button",
                        button("\"text\":" + echo("\"Go <b>now</b><script>x</script>\"") + ",\"url\":"
                                + echo("\"javascript:alert(1)\"") + ",\"linkTarget\":" + echo("\"_blank\"")
                                + ",\"rel\":" + echo("\"noopener \\\"x\\\"<y>\"") + ",\"title\":" + echo("\"T\""))))
                .as("button")
                .isEqualTo("<div class=\"wp-block-button\"><a class=\"wp-block-button__link wp-element-button\""
                        + " href=\"http://example.org/old\" target=\"_blank\" rel=\"noopener &quot;x&quot;&lt;y&gt;\">Go"
                        + " <b>now</b>x</a></div>");
        // the image: an attribute break-out is escaped, the url is esc_url'd, the caption goes through kses
        soft.assertThat(render(
                        "image",
                        image("\"url\":" + echo("\"https://e.com/a b.png?x=1&y=2\\\"onerror=\"") + ",\"alt\":"
                                + echo("\"\\\"><script>x</script>\"") + ",\"title\":" + echo("\"T 'q'\"")
                                + ",\"caption\":" + echo("\"Cap <b>b</b><script>x</script>\"") + ",\"id\":"
                                + echo("42"))))
                .as("image")
                .isEqualTo("<figure class=\"wp-block-image size-full\"><img src=\"https://e.com/a%20b.png?x=1&#038;y=2"
                        + "onerror=\" alt=\"&quot;&gt;&lt;script&gt;x&lt;/script&gt;\" class=\"wp-image-42\""
                        + " title=\"T &apos;q&apos;\"/><figcaption class=\"wp-element-caption\">Cap <b>b</b>x"
                        + "</figcaption></figure>");
        soft.assertThat(render(
                        "single quotes into alt",
                        image("\"alt\":" + echo("\"' onmouseover='alert(1)' x='\"") + ",\"title\":"
                                + echo("\"\\\"><script>x</script>\""))))
                .as("single quotes into alt")
                .isEqualTo("<figure class=\"wp-block-image size-full\"><img src=\"http://example.org/old.png\""
                        + " alt=\"&apos; onmouseover=&apos;alert(1)&apos; x=&apos;\" class=\"wp-image-7\""
                        + " title=\"&quot;&gt;&lt;script&gt;x&lt;/script&gt;\"/>" + CAPTION + "</figure>");
        // NUL bytes: dropped from rich text and URLs, written as they are in other attributes; a NUL inside
        // javascript: does not get it past esc_url
        soft.assertThat(render(
                        "NUL through the image",
                        image("\"caption\":" + echo("\"a\\u0000b<b\\u0000>c</b>\"") + ",\"alt\":"
                                + echo("\"x\\u0000y\"") + ",\"title\":" + echo("\"t\\u0000u\"") + ",\"url\":"
                                + echo("\"https://e.com/a\\u0000b.png\""))))
                .as("NUL through the image")
                .isEqualTo("<figure class=\"wp-block-image size-full\"><img src=\"https://e.com/ab.png\""
                        + " alt=\"x\u0000y\" class=\"wp-image-7\" title=\"t\u0000u\"/><figcaption"
                        + " class=\"wp-element-caption\">ab<b>c</b></figcaption></figure>");
        soft.assertThat(render(
                        "NUL in a javascript: image url", image("\"url\":" + echo("\"java\\u0000script:alert(1)\""))))
                .as("NUL in a javascript: image url")
                .isEqualTo(FIGURE + CAPTION + "</figure>");
        soft.assertThat(render(
                        "NUL through the button text", button("\"text\":" + echo("\"a\\u0000b<b\\u0000>c</b>\""))))
                .as("NUL through the button text")
                .isEqualTo(BUTTON.replace(">Old<", ">ab<b>c</b><"));
        soft.assertThat(render(
                        "NUL through the button url and rel",
                        button("\"url\":" + echo("\"java\\u0000script:alert(1)\"") + ",\"rel\":"
                                + echo("\"x\\u0000y\""))))
                .as("NUL through the button url and rel")
                .isEqualTo(BUTTON.replace("rel=\"old\"", "rel=\"x\u0000y\""));
        // navigation-link: the bound url is escaped as a saved one, javascript: gives href=""
        soft.assertThat(render(
                        "navigation-link urls",
                        navigationLink("A", "http://old/a", "\"https://e.com/a b?x=1&y=\\\"2\\\"\"")
                                + navigationLink("B", "http://old/b", "\"javascript:alert(1)\"")))
                .as("navigation-link urls")
                .isEqualTo(link("https://e.com/a%20b?x=1&#038;y=2", "A") + link("", "B"));
        soft.assertAll();
    }

    @Test
    void megabyteValuesAreWrittenWhole() {
        String big = "\"" + UNIT.repeat(UNITS) + "\"";
        // WordPress's outputs, by length and MD5 (php)
        assertThat(summary(render("a megabyte caption", image("\"caption\":" + echo(big)))))
                .isEqualTo("1048776 e740d4e5421b1d647b05b3b98eea3ed9");
        assertThat(summary(render("a megabyte alt", image("\"alt\":" + echo(big)))))
                .isEqualTo("2097360 b6e33d418490f38166fa6927e8133b9b");
        assertThat(summary(render("a megabyte button text", button("\"text\":" + echo(big)))))
                .isEqualTo("1048729 6b9655784ccccc794b26e0bd1091e0ee");
    }

    @Test
    void nestedBoundListItemsStayBounded() {
        // 250 list items, each in a list in the one before (500 block levels, inside max-depth), each with 2,000
        // characters of saved text and a bound value as long, so no level makes the markup smaller: every replacement
        // walks the item's whole rendered subtree
        String inner = "";
        for (int i = 250; i >= 1; i--) {
            String list = inner.isEmpty()
                    ? ""
                    : "<!-- wp:list --><ul class=\"wp-block-list\">" + inner + "</ul><!-- /wp:list -->";
            inner = "<!-- wp:list-item {\"metadata\":{\"bindings\":{\"content\":"
                    + echo("\"" + padded("v" + i + " ", 'y') + "\"") + "}}} --><li>" + padded("s" + i + " ", 'x')
                    + list + "</li><!-- /wp:list-item -->";
        }
        String markup = "<!-- wp:list --><ul class=\"wp-block-list\">" + inner + "</ul><!-- /wp:list -->";
        // every level's render, and its replacement, writes the item's whole subtree again, as WordPress's render
        // does, so the work is the markup once per level it sits under: about half the markup for each of the 250
        // levels (bounded by max-depth, which caps the levels)
        String html = Bounded.bounded(
                "250 nested bound list items",
                (long) markup.length() * 250 / 2,
                () -> CoreRenders.doBlocksOnThisThread(rendering, markup));
        // WordPress's output, by length and MD5 (php): every item holds its value and its nested list
        assertThat(summary(html)).isEqualTo("510000 3b7a745ecd30d8594ba3a0bc88a75fcf");
    }

    /** {@code head} padded with {@code fill} to 2,000 characters, as PHP's {@code str_pad} pads it. */
    private static String padded(String head, char fill) {
        return head + String.valueOf(fill).repeat(2_000 - head.length());
    }

    @Test
    void postSourceArgumentsAndIdsAreReadAsWordPressReadsThem() throws Exception {
        PostSnapshot m = fixtures.create(PostFixtures.post("Meta post", ""));
        fixtures.meta(m, "pub", TextNode.valueOf(BindingRequests.PUB));
        fixtures.meta(m, " pub", TextNode.valueOf("SpacePub"));
        fixtures.meta(m, "every", TextNode.valueOf("Every"));
        PostSnapshot o = fixtures.create(PostFixtures.post("Other", ""));
        fixtures.meta(o, "every", TextNode.valueOf("Other every"));

        // keys and arguments that name no registered key keep the saved text
        StringBuilder keys = new StringBuilder();
        StringBuilder savedKeys = new StringBuilder();
        for (String key : List.of("5", "{}", "\"\"", "\" pub\"", "\"pub \"", "\"PUB\"", "\"0\"")) {
            keys.append(BindingRequests.paragraph(BindingRequests.meta(key), "Saved " + key));
            savedKeys.append(p("Saved " + key));
        }
        for (String args : List.of("\"pub\"", "[\"pub\"]", "5")) {
            keys.append(BindingRequests.paragraph(
                    "{\"source\":\"core/post-meta\",\"args\":" + args + "}", "Saved " + args));
            savedKeys.append(p("Saved " + args));
        }
        assertThat(requests.render(keys.toString(), Optional.of(m))).isEqualTo(savedKeys.toString());
        // a list or map key fails WordPress's page (blocks-render D52): the saved value stays, with one warning
        List<String> warnings = new CopyOnWriteArrayList<>();
        Handler recorder = new Handler() {
            @Override
            public void publish(LogRecord record) {
                if (record.getLevel().intValue() >= Level.WARNING.intValue()) {
                    warnings.add(String.valueOf(record.getMessage()));
                }
            }

            @Override
            public void flush() {}

            @Override
            public void close() {}
        };
        Logger bindings = Logger.getLogger("org.quarkword.blocksrender.runtime.BlockBindings");
        bindings.addHandler(recorder);
        try {
            assertThat(requests.render(
                            BindingRequests.paragraph(BindingRequests.meta("[\"a\"]"), "Saved list")
                                    + BindingRequests.paragraph(BindingRequests.meta("{\"a\":1}"), "Saved map"),
                            Optional.of(m)))
                    .isEqualTo(p("Saved list") + p("Saved map"));
        } finally {
            bindings.removeHandler(recorder);
        }
        assertThat(warnings).hasSize(1);

        // context ids: numeric texts name the post PHP's (int) gives; anything else names no post
        long id = m.id().value();
        // "<id>e1" names the post of ten times this id, as PHP reads the exponent: newer than every post here, so no
        // post, where the digits before the exponent alone would name this post
        assertThat(sites.call(PostFixtures.MAIN, () -> system.call(() -> lookups.typeAndStatus(PostId.of(id * 10)))))
                .isEmpty();
        List<String> casts = List.of(
                "\"" + id + "abc\"",
                Long.toString(-id),
                "\" " + id + "\"",
                "\"" + id + ".0\"",
                id + ".0",
                "\"" + id + ".5\"",
                "\"" + id + "e1\"",
                "9223372036854775808",
                "true",
                "[" + id + "]",
                "\"0x1\"",
                "\"\"");
        StringBuilder byCast = new StringBuilder();
        for (String cast : casts) {
            byCast.append(BindingRequests.paragraph(BindingRequests.metaKey("every"), ",\"qwPid\":" + cast, "Saved"))
                    .append(BindingRequests.paragraph(
                            BindingRequests.postData("link"), ",\"qwPid\":" + cast, "Saved link"));
        }
        String link = CoreRenders.inRequest(scope -> links.post(m)).html();
        String read = p("Every") + p(link);
        String kept = p("Saved") + p("Saved link");
        // without a global post only the post a cast names is read
        assertThat(requests.render(byCast.toString(), Optional.empty()))
                .isEqualTo(kept + kept + read.repeat(4) + kept.repeat(6));
        // with a public global post the others read a missing post, but post meta reads a negative id's published
        // post by its positive id, as WordPress does
        String missing = p("") + p("Saved link");
        assertThat(requests.render(byCast.toString(), Optional.of(o)))
                .isEqualTo(missing + p("Every") + p("Saved link") + read.repeat(4) + missing.repeat(5) + kept);

        // a navigation link's own id, as its type's schema lets it through
        PostSnapshot about = fixtures.create(PostFixtures.page("About", ""));
        long a = about.id().value();
        String page = CoreRenders.inRequest(scope -> links.post(about)).html();
        assertThat(sites.call(PostFixtures.MAIN, () -> system.call(() -> lookups.typeAndStatus(PostId.of(a * 10)))))
                .isEmpty();
        List<String> ids = List.of(
                "\"" + a + "abc\"",
                Long.toString(-a),
                "\" " + a + "\"",
                "\"" + a + ".0\"",
                "\"" + a + "e1\"",
                "9223372036854775808",
                "true",
                "[" + a + "]",
                "\"" + a + "\"");
        StringBuilder navigation = new StringBuilder();
        StringBuilder expected = new StringBuilder();
        for (int i = 0; i < ids.size(); i++) {
            navigation.append(BindingRequests.navigationLink(
                    "L",
                    ids.get(i),
                    "http://old/" + i,
                    "\"metadata\":{\"bindings\":{\"url\":" + BindingRequests.postData("link") + "}}"));
            boolean links = i == 2 || i == 3 || i == 8;
            expected.append(BindingRequests.item(links ? page : "http://old/" + i, "L"));
        }
        assertThat(requests.render(navigation.toString(), Optional.empty())).isEqualTo(expected.toString());
    }

    @Test
    void termIdsAreReadAsWordPressReadsThem() throws Exception {
        TermSnapshot news = fixtures.term("category", "News", 0);
        long id = news.id().value();
        // true and a list are term 1 to PHP's (int): WordPress's Uncategorized; whatever category 1 is here
        List<String> first = Jdbc.firstRow(
                dataSource, "select name from qw_term where site_id = 1 and id = 1 and taxonomy = 'category'");
        String one = first == null || first.isEmpty() ? null : p(first.get(0));
        // context ids: PHP's (int), above 0
        List<String> casts = List.of(
                "0",
                "\"0\"",
                "\"\"",
                "null",
                "false",
                "\"" + id + "\"",
                id + ".0",
                "\"" + id + ".9\"",
                "\" " + id + "\"",
                "\"\\n" + id + "\"",
                "\"" + id + "abc\"",
                "\"0x" + id + "\"",
                Long.toString(-id),
                "9223372036854775808",
                "true",
                "[" + id + "]",
                "{}");
        StringBuilder markup = new StringBuilder();
        StringBuilder expected = new StringBuilder();
        for (int i = 0; i < casts.size(); i++) {
            markup.append(BindingRequests.paragraph(
                    BindingRequests.termData("name"),
                    ",\"qwTid\":" + casts.get(i) + ",\"qwTax\":\"category\"",
                    "Saved " + i));
            String cast = casts.get(i);
            boolean reads = i >= 5 && i <= 10;
            boolean first1 = cast.equals("true") || cast.startsWith("[");
            expected.append(reads ? p("News") : first1 && one != null ? one : p("Saved " + i));
        }
        // taxonomies: a non-empty text naming a registered taxonomy, exactly
        List<String> taxonomies = List.of(
                "\"\"",
                "\"0\"",
                "\"Category\"",
                "\"nope\"",
                "\"post_tag\"",
                "\" category\"",
                "5",
                "true",
                "[\"category\"]",
                "{\"a\":\"category\"}");
        for (int i = 0; i < taxonomies.size(); i++) {
            markup.append(BindingRequests.paragraph(
                    BindingRequests.termData("name"),
                    ",\"qwTid\":" + id + ",\"qwTax\":" + taxonomies.get(i),
                    "Saved tax " + i));
            expected.append(p("Saved tax " + i));
        }
        // a term id without a taxonomy, and a taxonomy without a term id
        markup.append(BindingRequests.paragraph(BindingRequests.termData("name"), ",\"qwTid\":" + id, "Saved id"))
                .append(BindingRequests.paragraph(
                        BindingRequests.termData("name"), ",\"qwTax\":\"category\"", "Saved taxonomy"));
        expected.append(p("Saved id")).append(p("Saved taxonomy"));
        assertThat(requests.render(markup.toString(), Optional.empty())).isEqualTo(expected.toString());

        // a navigation link's own id, as its type's schema lets it through
        String link = CoreRenders.inRequest(scope -> links.home()).html() + "/?cat=" + id;
        List<String> ids = List.of(
                Long.toString(id),
                Long.toString(-id),
                "\"" + id + ".0\"",
                "\"" + id + "\"",
                "\" " + id + "\"",
                "\"" + id + "abc\"",
                "true",
                "[" + id + "]",
                "9223372036854775808",
                "0",
                "\"\"");
        StringBuilder navigation = new StringBuilder();
        StringBuilder items = new StringBuilder();
        for (int i = 0; i < ids.size(); i++) {
            navigation
                    .append("<!-- wp:navigation-link {\"label\":\"L\",\"type\":\"category\",\"id\":")
                    .append(ids.get(i))
                    .append(",\"url\":\"http://old/")
                    .append(i)
                    .append("\",\"kind\":\"taxonomy\",\"metadata\":{\"bindings\":{\"url\":")
                    .append(BindingRequests.termData("link"))
                    .append("}}} --><!-- /wp:navigation-link -->");
            boolean links = i == 0 || i == 2 || i == 3 || i == 4;
            items.append(BindingRequests.item(links ? link : "http://old/" + i, "L"));
        }
        assertThat(requests.render(navigation.toString(), Optional.empty())).isEqualTo(items.toString());

        // the id field is the id as the link gave it, then the link's own esc_url
        List<String> given =
                List.of("\"" + id + ".0\"", "\"" + id + " \"", "\"0" + id + "\"", "\" " + id + "\"", Long.toString(id));
        List<String> hrefs =
                List.of("http://" + id + ".0", "http://" + id + "%20", "http://0" + id, "http://" + id, "http://" + id);
        StringBuilder byId = new StringBuilder();
        StringBuilder written = new StringBuilder();
        for (int i = 0; i < given.size(); i++) {
            byId.append("<!-- wp:navigation-link {\"label\":\"L\",\"type\":\"category\",\"id\":")
                    .append(given.get(i))
                    .append(",\"url\":\"http://old/")
                    .append(i)
                    .append("\",\"kind\":\"taxonomy\",\"metadata\":{\"bindings\":{\"url\":")
                    .append(BindingRequests.termData("id"))
                    .append("}}} --><!-- /wp:navigation-link -->");
            written.append(BindingRequests.item(hrefs.get(i), "L"));
        }
        assertThat(requests.render(byId.toString(), Optional.empty())).isEqualTo(written.toString());
    }

    private static String p(String text) {
        return BindingRequests.p(text);
    }

    private static String navigationLink(String label, String url, String bound) {
        return "<!-- wp:navigation-link {\"label\":\"" + label + "\",\"url\":\"" + url + "\",\"kind\":\"custom\","
                + "\"metadata\":{\"bindings\":{\"url\":" + echo(bound) + "}}} --><!-- /wp:navigation-link -->";
    }

    private static String link(String href, String label) {
        return "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a"
                + " class=\"wp-block-navigation-item__content\"  href=\"" + href + "\"><span"
                + " class=\"wp-block-navigation-item__label\">" + label + "</span></a></li>";
    }

    /** The UTF-8 length and MD5 of {@code html}. */
    private static String summary(String html) {
        byte[] bytes = html.getBytes(StandardCharsets.UTF_8);
        try {
            return bytes.length + " "
                    + HexFormat.of().formatHex(MessageDigest.getInstance("MD5").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
