package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.test.QuarkusExtensionTest;
import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.vertx.http.runtime.CurrentVertxRequest;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocksrender.BlockOutputFilter;
import org.quarkword.blocksrender.ForBlock;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.StyleSource;
import org.quarkword.core.UserId;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.media.Media;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.media.Upload;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.posts.PreviewSessions;
import org.quarkword.security.QuarkWordPrincipal;
import org.quarkword.security.SystemIdentity;
import org.quarkword.theme.PageContext;
import org.quarkword.theme.runtime.footer.DuotoneFilters;
import org.quarkword.theme.runtime.footer.SpeculationRules;
import org.quarkword.theme.runtime.styles.BlockCanvasStyles;

/**
 * What a page prints at the end of its body ({@code wp_footer}), on both databases, in WordPress's order: the playlist
 * templates (priority 0), a classic theme's bare support style tags of priority 1, the speculation rules (10), the
 * duotone SVG filters (10), the items the blocks added at priority 10 in the order they were added (the image
 * lightbox's overlay, a classic theme's support style tags), then a block theme's late styles (20). A logged-in
 * viewer's page and a site without pretty permalinks print no speculation rules.
 *
 * <p>Each expected footer is the one WordPress printed for the same theme files, rows and request: the bytes after the
 * theme's footer markup (on the Qute theme, after a marker its test template prints right after the content) up to
 * {@code </body>}. WordPress's script tags, script modules, import map and module data are not printed yet, so the
 * expected footers are WordPress's without them: each {@code <script>} element other than the speculation rules and
 * the playlist templates, and each {@code <link rel="modulepreload">}, with the one line feed after it, is removed;
 * every other byte stays. The long items of WordPress markup (the SVG filters, the playlist templates and the overlay)
 * are compared by their SHA-256. The host and the ids are this test's own.
 */
class FooterDbTest {

    static final String SINGLE = "/2026/01/05/first-post/";
    static final String PROBE = QuteProbe.SLOT;
    static final String MARK = "<!--qw-footer-->";
    static final String CANVAS_FOOTER = "</footer>\n</div>\n";

    static final String SPEC_CANVAS = "<script type=\"speculationrules\">\n{\"prefetch\":[{\"source\":\"document\","
            + "\"where\":{\"and\":[{\"href_matches\":\"/*\"},{\"not\":{\"href_matches\":[\"/wp-*.php\",\"/wp-admin/*\","
            + "\"/wp-content/uploads/*\",\"/wp-content/*\",\"/wp-content/plugins/*\",\"/wp-content/themes/qwcanvas/*\","
            + "\"/*\\\\?(.+)\"]}},{\"not\":{\"selector_matches\":\"a[rel~=\\\"nofollow\\\"]\"}},{\"not\":"
            + "{\"selector_matches\":\".no-prefetch, .no-prefetch a\"}}]},\"eagerness\":\"conservative\"}]}\n</script>\n";

    static final String SPEC_SHELLQ = "<script type=\"speculationrules\">\n{\"prefetch\":[{\"source\":\"document\","
            + "\"where\":{\"and\":[{\"href_matches\":\"/*\"},{\"not\":{\"href_matches\":[\"/wp-*.php\",\"/wp-admin/*\","
            + "\"/wp-content/uploads/*\",\"/wp-content/*\",\"/wp-content/plugins/*\",\"/wp-content/themes/qwshellq/*\","
            + "\"/*\\\\?(.+)\"]}},{\"not\":{\"selector_matches\":\"a[rel~=\\\"nofollow\\\"]\"}},{\"not\":"
            + "{\"selector_matches\":\".no-prefetch, .no-prefetch a\"}}]},\"eagerness\":\"conservative\"}]}\n</script>\n";

    static final String SPEC_HYBRID = "<script type=\"speculationrules\">\n{\"prefetch\":[{\"source\":\"document\","
            + "\"where\":{\"and\":[{\"href_matches\":\"/*\"},{\"not\":{\"href_matches\":[\"/wp-*.php\",\"/wp-admin/*\","
            + "\"/wp-content/uploads/*\",\"/wp-content/*\",\"/wp-content/plugins/*\",\"/wp-content/themes/qwhybrid/*\","
            + "\"/*\\\\?(.+)\"]}},{\"not\":{\"selector_matches\":\"a[rel~=\\\"nofollow\\\"]\"}},{\"not\":"
            + "{\"selector_matches\":\".no-prefetch, .no-prefetch a\"}}]},\"eagerness\":\"conservative\"}]}\n</script>\n";

    /** The SVG filter of the {@code dark-grayscale} preset. */
    static final String SVG_DARK = "sha256:6538d0a3fd5b7f7bef733ef2bc49dccf15135df823e1a8e238fe7359bea526f1";

    /** The SVG filter of the custom colours {@code #000000} and {@code #ff0000}. */
    static final String SVG_CUSTOM = "sha256:666200ebb932fda74a6d42b4b7c72c3f2695cf95b06d812736f5628f0c959d33";

    /** The image lightbox's overlay, with the default colours. */
    static final String OVERLAY = "sha256:7f8f485754c62ccc983a7c1828d69a3dbbf96a4d355ee57d37051025d4aea54a";

    /** The playlist's current-item template. */
    static final String TEMPLATE_CURRENT = "sha256:f4687dbba62219ff1b4ba628db8e1fdcbe2c4d14d000cc03ee00425e5ec44199";

    /** The playlist's item template, with the line feed and tab that follow it. */
    static final String TEMPLATE_ITEM = "sha256:80c094e670168ff787191ac860033eed40cd979748788317a1938147da25fea1";

    static final String EARLY = "<style>.direct-early{color:teal}</style>\n";
    static final String DIRECT = "<style>.direct{color:green}</style>\n";

    /** A lightbox image with a preset duotone filter. */
    static final String LIGHTBOX_IMAGE = "<!-- wp:image {\"id\":%1$d,\"sizeSlug\":\"large\",\"lightbox\":{\"enabled\":"
            + "true},\"style\":{\"color\":{\"duotone\":\"var:preset|duotone|dark-grayscale\"}}} --><figure"
            + " class=\"wp-block-image size-large\"><img src=\"%2$s\" alt=\"\" class=\"wp-image-%1$d\"/></figure>"
            + "<!-- /wp:image -->";

    static final String PARAGRAPH = "<!-- wp:paragraph --><p>Hi</p><!-- /wp:paragraph -->";

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    jar -> {
                        PageSites.theme(jar, "qwcanvas", Map.of());
                        PageSites.theme(
                                jar, "qwshellq", Map.of("qute/index.html", "qwshellq qute index\n" + PROBE + MARK));
                        PageSites.theme(jar, "qwhybrid", Map.of("qute/single.html", PROBE + MARK));
                    },
                    FooterDbTest.class,
                    PageSites.class,
                    Jdbc.class,
                    RawHttp.class,
                    QuteProbe.class,
                    QuteProbe.ContentType.class,
                    QuteProbe.BoxType.class,
                    QuteProbe.BoxRenderer.class,
                    QuteProbe.FooterQueue.class,
                    FooterStyles.class,
                    SupportTags.class,
                    Fired.class)
            .overrideConfigKey("quarkword.theme.default", "qwcanvas");

    @Test
    void footerOrder() throws Exception {
        PageSites.Site canvas = sites().site("qwcanvas");
        assertThat(items(footer(canvas.get(SINGLE, ""), CANVAS_FOOTER))).containsExactly(SPEC_CANVAS);
        canvas.content(canvas.first, String.format(PageSites.DUOTONE_POST, canvas.image, canvas.large));
        assertThat(items(footer(canvas.get(SINGLE, ""), CANVAS_FOOTER)))
                .containsExactly(SPEC_CANVAS, SVG_DARK, SVG_CUSTOM, OVERLAY);

        PageSites.Site classic = sites().site("qwshellq");
        assertThat(items(footer(classic.get(SINGLE, ""), MARK))).containsExactly(SPEC_SHELLQ);
        classic.content(classic.first, String.format(PageSites.DUOTONE_POST, classic.image, classic.large));
        assertThat(items(footer(classic.get(SINGLE, ""), MARK)))
                .containsExactly(SPEC_SHELLQ, SVG_DARK, SVG_CUSTOM, OVERLAY);
    }

    @Test
    void lateStylesInTheFooter() throws Exception {
        // a block theme's canvas: the styles queued while the footer prints are late styles, after the rules
        PageSites.Site canvas = sites().site("qwcanvas");
        String h = canvas.home;
        assertThat(items(footer(canvas.get(SINGLE, QuteProbe.EXTRAS_HEADER), CANVAS_FOOTER)))
                .containsExactly(
                        SPEC_CANVAS,
                        "<link rel='stylesheet' id='qw-late-css' href='" + h + "/wp-content/qw-late.css?ver=4'"
                                + " media='all' />\n",
                        "<style id=\"qw-late-inline-css\">\n.qw-late{color:green}\n"
                                + "/*# sourceURL=qw-late-inline-css */\n</style>\n",
                        "<link rel='stylesheet' id='wp-block-quote-css' href='" + h
                                + "/wp-includes/blocks/quote/style.min.css?ver=7.1.3' media='all' />\n");

        // a block theme's Qute page: what its content queued is late too, and a file of it is inlined (the footer's
        // inline pass); the core stylesheets have no files yet and print as WordPress prints them with a budget of 0
        PageSites.Site hybrid = sites().site("qwhybrid");
        String y = hybrid.home;
        // the bytes after the marker start with the built-in shell's line feed after the body
        assertThat(items(footer(hybrid.get(SINGLE, QuteProbe.EXTRAS_HEADER), MARK + "\n")))
                .containsExactly(
                        SPEC_HYBRID,
                        "<style id=\"qw-box-style-inline-css\">\n.qw-box{color:blue}\n\n.qw-box{color:blue}\n"
                                + "/*# sourceURL=qw-box-style-inline-css */\n</style>\n",
                        "<link rel='stylesheet' id='wp-block-paragraph-css' href='" + y
                                + "/wp-includes/blocks/paragraph/style.min.css?ver=7.1.3' media='all' />\n",
                        "<link rel='stylesheet' id='wp-block-image-css' href='" + y
                                + "/wp-includes/blocks/image/style.min.css?ver=7.1.3' media='all' />\n",
                        "<link rel='stylesheet' id='wp-block-heading-css' href='" + y
                                + "/wp-includes/blocks/heading/style.min.css?ver=7.1.3' media='all' />\n",
                        "<link rel='stylesheet' id='wp-block-group-css' href='" + y
                                + "/wp-includes/blocks/group/style.min.css?ver=7.1.3' media='all' />\n",
                        "<link rel='stylesheet' id='qw-late-css' href='" + y + "/wp-content/qw-late.css?ver=4'"
                                + " media='all' />\n",
                        "<style id=\"qw-late-inline-css\">\n.qw-late{color:green}\n"
                                + "/*# sourceURL=qw-late-inline-css */\n</style>\n",
                        "<link rel='stylesheet' id='wp-block-quote-css' href='" + y
                                + "/wp-includes/blocks/quote/style.min.css?ver=7.1.3' media='all' />\n");
    }

    @Test
    void classicSupportTags() throws Exception {
        PageSites.Site classic = sites().site("qwshellq");
        assertThat(items(footer(classic.get(SINGLE, SupportTags.HEADER), MARK)))
                .containsExactly(EARLY, SPEC_SHELLQ, DIRECT);
        // a block theme prints them in its head
        PageSites.Site canvas = sites().site("qwcanvas");
        assertThat(items(footer(canvas.get(SINGLE, SupportTags.HEADER), CANVAS_FOOTER)))
                .containsExactly(SPEC_CANVAS);
    }

    @Test
    void playlistAndLightbox() throws Exception {
        PageSites.Site canvas = sites().site("qwcanvas");
        long tone = audio(canvas);
        canvas.content(
                canvas.first,
                String.format(LIGHTBOX_IMAGE, canvas.image, canvas.large) + "\n[playlist ids=\"" + tone + "\"]\n");
        assertThat(items(footer(canvas.get(SINGLE, ""), CANVAS_FOOTER)))
                .containsExactly(TEMPLATE_CURRENT, TEMPLATE_ITEM, SPEC_CANVAS, SVG_DARK, OVERLAY);

        // a classic theme: the overlay and a support style tag of priority 10 in the order they were added
        PageSites.Site classic = sites().site("qwshellq");
        long classicTone = audio(classic);
        String image = String.format(LIGHTBOX_IMAGE, classic.image, classic.large);
        classic.content(classic.first, image + PARAGRAPH + "\n[playlist ids=\"" + classicTone + "\"]\n");
        assertThat(items(footer(classic.get(SINGLE, SupportTags.HEADER), MARK)))
                .containsExactly(TEMPLATE_CURRENT, TEMPLATE_ITEM, EARLY, SPEC_SHELLQ, SVG_DARK, OVERLAY, DIRECT);
        classic.content(classic.first, PARAGRAPH + image);
        assertThat(items(footer(classic.get(SINGLE, SupportTags.HEADER), MARK)))
                .containsExactly(EARLY, SPEC_SHELLQ, SVG_DARK, DIRECT, OVERLAY);
    }

    @Test
    void loggedInAndVisitorPagesDiffer() throws Exception {
        PageSites.Site canvas = sites().site("qwcanvas");
        assertThat(footer(loggedIn(canvas, "/"), CANVAS_FOOTER)).isEmpty();
        assertThat(items(footer(canvas.get("/", ""), CANVAS_FOOTER))).containsExactly(SPEC_CANVAS);
        assertThat(footer(loggedIn(canvas, "/"), CANVAS_FOOTER)).isEmpty();

        PageSites.Site classic = sites().site("qwshellq");
        assertThat(footer(loggedIn(classic, SINGLE), MARK)).isEmpty();
        assertThat(items(footer(classic.get(SINGLE, ""), MARK))).containsExactly(SPEC_SHELLQ);
    }

    @Test
    void noRulesWithPlainPermalinks() throws Exception {
        PageSites.Site canvas = sites().site("qwcanvas");
        canvas.option("permalink_structure", TextNode.valueOf(""));
        RawHttp.Answer page = canvas.get("/?p=" + canvas.first.value(), "");
        assertThat(page.text()).contains("First post");
        assertThat(footer(page, CANVAS_FOOTER)).isEmpty();
    }

    @Test
    void jsonEscaping() throws Exception {
        PageSites.Site canvas = sites().site("qwcanvas");
        // stored as written past the options API, which would clean the address as WordPress's update_option does
        String address = canvas.home + "/a&b'c<\u00e9";
        rawOption(canvas, "home", address);
        rawOption(canvas, "siteurl", address);
        String prefix = "/a&b'c\\u003C\\u00e9";
        assertThat(items(footer(canvas.get("/a&b'c%3C%C3%A9/", ""), CANVAS_FOOTER)))
                .containsExactly("<script type=\"speculationrules\">\n{\"prefetch\":[{\"source\":\"document\","
                        + "\"where\":{\"and\":[{\"href_matches\":\"" + prefix + "/*\"},{\"not\":{\"href_matches\":[\""
                        + prefix + "/wp-*.php\",\"" + prefix + "/wp-admin/*\",\"" + prefix
                        + "/wp-content/uploads/*\",\"" + prefix + "/wp-content/*\",\"" + prefix
                        + "/wp-content/plugins/*\",\"" + prefix + "/wp-content/themes/qwcanvas/*\",\"" + prefix
                        + "/*\\\\?(.+)\"]}},{\"not\":{\"selector_matches\":\"a[rel~=\\\"nofollow\\\"]\"}},{\"not\":"
                        + "{\"selector_matches\":\".no-prefetch, .no-prefetch a\"}}]},\"eagerness\":\"conservative\"}]}\n"
                        + "</script>\n");
    }

    @Test
    void outsideARequestNothingPrints() throws Exception {
        // a thread with no request and no render: each footer item is empty, nothing is thrown
        PageSites.Site canvas = sites().site("qwcanvas");
        PageContext page = new PageContext(null, null, null, null, null, canvas.home);
        ExecutorService thread = Executors.newSingleThreadExecutor();
        try {
            assertThat(thread.submit(() ->
                                    List.of(speculation.footer(page), duotone.footer(page), canvasStyles.late(page)))
                            .get(10, TimeUnit.SECONDS))
                    .containsExactly("", "", "");
        } finally {
            thread.shutdownNow();
        }
    }

    // ---- the footer's items

    /** The bytes after the last {@code marker} up to {@code </body>}. */
    static String footer(RawHttp.Answer answer, String marker) {
        String page = answer.text();
        int start = page.lastIndexOf(marker);
        int end = page.lastIndexOf("</body>");
        if (start < 0 || end < start) {
            throw new AssertionError("no footer after " + marker + " in " + page);
        }
        return page.substring(start + marker.length(), end);
    }

    private static final List<String> STARTS = List.of(
            "<script type=\"speculationrules\">",
            "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 0 0\"",
            "<script type=\"text/html\" id=\"tmpl-",
            "\t\t<div\n\t\t\tclass=\"wp-lightbox-overlay",
            "<style",
            "<link rel='stylesheet'");

    /**
     * The footer split where each item starts; an SVG filter, a playlist template and the overlay as
     * {@code sha256:<hex>} of their UTF-8 bytes.
     */
    static List<String> items(String footer) throws Exception {
        TreeSet<Integer> starts = new TreeSet<>();
        starts.add(0);
        for (String start : STARTS) {
            for (int at = footer.indexOf(start); at >= 0; at = footer.indexOf(start, at + 1)) {
                starts.add(at);
            }
        }
        List<Integer> at = new ArrayList<>(starts);
        at.add(footer.length());
        List<String> items = new ArrayList<>();
        for (int i = 0; i + 1 < at.size(); i++) {
            String item = footer.substring(at.get(i), at.get(i + 1));
            if (item.isEmpty()) {
                continue;
            }
            boolean hashed = item.startsWith("<svg")
                    || item.startsWith("<script type=\"text/html\"")
                    || item.startsWith("\t\t<div");
            items.add(hashed ? "sha256:" + sha256(item) : item);
        }
        return items;
    }

    private static String sha256(String text) throws Exception {
        return HexFormat.of()
                .formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
    }

    // ---- the request's cases

    /** With the {@code x-case: support} header, the first paragraph adds two bare support style tags, at 1 and 10. */
    @ForBlock("core/paragraph")
    @ApplicationScoped
    public static class SupportTags implements BlockOutputFilter {

        static final String HEADER = "x-case: support\r\n";

        @Inject
        CurrentVertxRequest current;

        @Override
        public String filter(String content, Block parsed, BlockInstance block, RenderScope scope) {
            if ("support".equals(QuteProbe.wanted(current))
                    && scope.slot(Fired.class, Fired::new).first()) {
                scope.assets().addSupportStyle(".direct-early{color:teal}", 1);
                scope.assets().addSupportStyle(".direct{color:green}", 10);
            }
            return content;
        }
    }

    /** Whether a request's case has run. */
    public static final class Fired {

        private boolean done;

        /** Whether the case runs now for the first time. */
        boolean first() {
            boolean first = !done;
            done = true;
            return first;
        }
    }

    /**
     * The registrations of the box's style (a file of 20 bytes) and of the style the footer queues, asked before the
     * probe's own registrations.
     */
    @Priority(1)
    @ApplicationScoped
    public static class FooterStyles implements StyleSource {

        static final String BOX_CSS = ".qw-box{color:blue}\n";

        @Override
        public Optional<RegisteredStyle> style(String handle, String siteUrl) {
            return switch (handle) {
                case "qw-box-style" ->
                    Optional.of(new RegisteredStyle(
                            handle,
                            Optional.of(siteUrl + "/wp-content/qw-box.css"),
                            List.of(),
                            Optional.of("3"),
                            "all",
                            Optional.of(new StyleFile() {
                                @Override
                                public long size() {
                                    return BOX_CSS.length();
                                }

                                @Override
                                public Optional<String> text() {
                                    return Optional.of(BOX_CSS);
                                }
                            })));
                case "qw-late" ->
                    Optional.of(new RegisteredStyle(
                            handle,
                            Optional.of(siteUrl + "/wp-content/qw-late.css"),
                            List.of(),
                            Optional.of("4"),
                            "all",
                            Optional.empty()));
                default -> Optional.empty();
            };
        }
    }

    // ---- the fixture

    @TestHTTPResource("/")
    URL server;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    Sites sites;

    @Inject
    SiteScope scope;

    @Inject
    OptionWrites options;

    @Inject
    SystemIdentity system;

    @Inject
    Media media;

    @Inject
    PreviewSessions sessions;

    @Inject
    CurrentIdentityAssociation identities;

    @Inject
    SpeculationRules speculation;

    @Inject
    DuotoneFilters duotone;

    @Inject
    BlockCanvasStyles canvasStyles;

    private PageSites sites() {
        return new PageSites(server, dataSource, sites, scope, options, system, media);
    }

    /** The page at {@code path} for the site's administrator, through a preview session (the front end's credential). */
    private RawHttp.Answer loggedIn(PageSites.Site site, String path) throws Exception {
        String token = scope.call(site.id, () -> {
            String subject = "user-" + site.admin;
            identities.setIdentity(QuarkusSecurityIdentity.builder()
                    .setPrincipal(new QuarkusPrincipal(subject))
                    .addAttribute(QuarkWordPrincipal.ATTRIBUTE, new QuarkWordPrincipal(UserId.of(site.admin), subject))
                    .build());
            return sessions.open(UserId.of(site.admin)).token();
        });
        return RawHttp.send(
                server, site.domain, "GET", path, "Cookie: quarkword_preview=" + token + "\r\n", new byte[0]);
    }

    /** The option {@code name} of {@code site} holding the text {@code value}, written past the options API. */
    private void rawOption(PageSites.Site site, String name, String value) {
        Jdbc.update(dataSource, "delete from qw_option where site_id = ? and name = ?", site.id.value(), name);
        Jdbc.update(
                dataSource,
                "insert into qw_option (site_id, name, value, autoload) values (?, ?, "
                        + (TestDb.kind().equals("postgresql") ? "cast(? as json)" : "?") + ", true)",
                site.id.value(),
                name,
                TextNode.valueOf(value).toString());
    }

    /** An audio upload of one second ({@code tone.wav}); its attachment id. */
    private long audio(PageSites.Site site) throws Exception {
        Path file = Files.createTempFile(Path.of("target"), "tone", ".wav");
        try {
            Files.write(file, wav());
            MediaSnapshot tone = scope.call(
                    site.id,
                    () -> QuarkusTransaction.suspendingExisting()
                            .call(() -> system.call(() -> media.upload(Upload.builder("tone.wav", file)
                                    .declaredType("audio/wav")
                                    .title("Tone")
                                    .build()))));
            return tone.post().id().value();
        } finally {
            Files.deleteIfExists(file);
        }
    }

    /** One second of 8 kHz 8-bit mono silence as a WAV file. */
    private static byte[] wav() {
        int data = 8000;
        ByteBuffer out = ByteBuffer.allocate(44 + data).order(ByteOrder.LITTLE_ENDIAN);
        out.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(36 + data);
        out.put("WAVE".getBytes(StandardCharsets.US_ASCII));
        out.put("fmt ".getBytes(StandardCharsets.US_ASCII))
                .putInt(16)
                .putShort((short) 1)
                .putShort((short) 1);
        out.putInt(8000).putInt(8000).putShort((short) 1).putShort((short) 8);
        out.put("data".getBytes(StandardCharsets.US_ASCII)).putInt(data);
        for (int i = 0; i < data; i++) {
            out.put((byte) 0x80);
        }
        return out.array();
    }
}
