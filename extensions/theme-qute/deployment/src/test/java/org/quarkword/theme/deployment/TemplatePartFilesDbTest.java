package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.stream.Stream;
import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocksrender.TemplatePartFiles;
import org.quarkword.blocksrender.TemplatePartFiles.FilePart;
import org.quarkword.core.SiteId;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.multisite.NewSite;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.security.SystemIdentity;
import org.quarkword.theme.ThemeRegistry;
import org.quarkword.theme.ThemeTemplateParts;
import org.quarkword.theme.ThemeTemplateParts.PartFile;
import org.quarkword.theme.deployment.TemplatePartFilesTest.Seen;

/**
 * The active theme's template part files, on both databases, as WordPress 7.1.3 reads them for the same themes: the
 * file half of {@code get_block_file_template(theme//slug, 'wp_template_part')} through the module's
 * {@link TemplatePartFiles} and through {@link ThemeTemplateParts#file}, and the {@code core/template-part} block
 * rendering them. The themes are packaged in the application: {@code qwhybrid} with a few more files than its copy
 * holds, {@code qwhybridkid} (its child, with two parts of its own) and {@code qwoldkid} (a child of {@code qwhybrid}
 * using the older folder names).
 */
class TemplatePartFilesDbTest {

    static final String HYBRID_HEADER = TemplatePartFilesTest.HYBRID_HEADER;
    static final String HYBRID_DEEP = TemplatePartFilesTest.HYBRID_DEEP;
    static final String HYBRID_OVERLAY = TemplatePartFilesTest.HYBRID_OVERLAY;

    static final String JAR_THEMES = "src/test/resources/jar-themes/";
    static final String THEMES = "META-INF/quarkword/themes/";

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    TemplatePartFilesDbTest::themes,
                    TemplatePartFilesDbTest.class,
                    TemplatePartFilesTest.class,
                    TemplatePartFilesTest.Seen.class,
                    Bounded.class)
            .overrideConfigKey("quarkword.theme.default", "qwhybrid");

    /** qwhybrid and qwoldkid as copied, qwhybrid's extra files and qwhybridkid's style sheet and two parts. */
    static void themes(JavaArchive jar) {
        for (String theme : List.of("qwhybrid", "qwoldkid")) {
            Path root = Path.of(JAR_THEMES + theme);
            try (Stream<Path> files = java.nio.file.Files.walk(root)) {
                files.filter(java.nio.file.Files::isRegularFile)
                        .forEach(file -> jar.addAsResource(
                                file.toFile(),
                                THEMES + theme + "/" + root.relativize(file).toString()));
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }
        Map<String, String> extra = new LinkedHashMap<>();
        extra.put("qwhybrid/parts/Upper.html", para("upper file"));
        extra.put("qwhybrid/parts/lowext.HTML", para("lowext"));
        extra.put("qwhybrid/x.html", para("theme root x"));
        extra.put("qwhybrid/parts-old/foo.html", para("parts-old foo"));
        extra.put("qwhybrid/parts/.hidden.html", para("hidden part"));
        extra.put("qwhybrid/parts/.git/x.html", para("git x"));
        extra.put("qwhybrid/parts/empty.html", "");
        extra.put("qwhybridkid/parts/kidonly.html", para("kid only"));
        extra.put("qwhybridkid/parts/header.html", para("kid header"));
        extra.forEach((path, text) -> jar.addAsResource(new StringAsset(text), THEMES + path));
        jar.addAsResource(Path.of(JAR_THEMES + "qwhybridkid/style.css").toFile(), THEMES + "qwhybridkid/style.css");
    }

    static final ObjectMapper JSON = new ObjectMapper();

    @Inject
    Sites sites;

    @Inject
    SiteScope scope;

    @Inject
    OptionWrites options;

    @Inject
    SystemIdentity system;

    @Inject
    ThemeRegistry registry;

    @Inject
    TemplatePartFiles files;

    @Inject
    BlockRendering rendering;

    /** The site made for each active theme, made once: the application keeps one test instance for every test. */
    final Map<String, SiteId> made = new HashMap<>();

    final List<String> logged = new CopyOnWriteArrayList<>();

    final Handler recorder = new Handler() {
        @Override
        public void publish(LogRecord record) {
            if (record.getLevel().intValue() > Level.FINE.intValue()) {
                logged.add(record.getLoggerName() + ": " + record.getMessage());
            }
        }

        @Override
        public void flush() {}

        @Override
        public void close() {}
    };

    @BeforeEach
    void listen() {
        logged.clear();
        Logger.getLogger("org.quarkword").addHandler(recorder);
    }

    @AfterEach
    void stop() {
        Logger.getLogger("org.quarkword").removeHandler(recorder);
    }

    @Test
    void filePartsAsWordPress() throws Exception {
        SiteId site = site("qwhybrid", "qwhybrid");
        Map<String, Seen> expected = new LinkedHashMap<>();
        // the parts of the theme and the area and title of their theme.json entries
        expected.put("header", part("header", "qwhybrid", "Hybrid Header", "header", HYBRID_HEADER, "qwhybrid"));
        expected.put(
                "noarea",
                part(
                        "noarea",
                        "qwhybrid",
                        "No Area",
                        "uncategorized",
                        para("qwhybrid part noarea") + "\n",
                        "qwhybrid"));
        expected.put(
                "side",
                part("side", "qwhybrid", "Side", "uncategorized", para("qwhybrid part side") + "\n", "qwhybrid"));
        expected.put(
                "bogus",
                part("bogus", "qwhybrid", "Bogus", "uncategorized", para("qwhybrid part bogus") + "\n", "qwhybrid"));
        expected.put(
                "overlay", part("overlay", "qwhybrid", "Overlay", "navigation-overlay", HYBRID_OVERLAY, "qwhybrid"));
        expected.put(
                "unlisted",
                part(
                        "unlisted",
                        "qwhybrid",
                        "unlisted",
                        "uncategorized",
                        para("qwhybrid part unlisted") + "\n",
                        "qwhybrid"));
        expected.put("sub/deep", part("sub/deep", "qwhybrid", "sub/deep", "uncategorized", HYBRID_DEEP, "qwhybrid"));
        // a file name is matched exactly
        expected.put("Upper", part("Upper", "qwhybrid", "Upper", "uncategorized", para("upper file"), "qwhybrid"));
        // a name the file system resolves inside the parts folder; no entry has it, so its title is the name
        expected.put(
                "sub/../header",
                part("sub/../header", "qwhybrid", "sub/../header", "uncategorized", HYBRID_HEADER, "qwhybrid"));
        expected.put("./header", part("./header", "qwhybrid", "./header", "uncategorized", HYBRID_HEADER, "qwhybrid"));
        expected.put(
                "../parts/header",
                part("../parts/header", "qwhybrid", "../parts/header", "uncategorized", HYBRID_HEADER, "qwhybrid"));
        expected.put("sub//deep", part("sub//deep", "qwhybrid", "sub//deep", "uncategorized", HYBRID_DEEP, "qwhybrid"));
        expected.put("/header", part("/header", "qwhybrid", "/header", "uncategorized", HYBRID_HEADER, "qwhybrid"));
        expected.put("//header", part("//header", "qwhybrid", "//header", "uncategorized", HYBRID_HEADER, "qwhybrid"));
        // an empty file is a part with no content
        expected.put("empty", part("empty", "qwhybrid", "empty", "uncategorized", "", "qwhybrid"));

        assertThat(found(site, expected.keySet())).isEqualTo(expected);
        assertThat(foundThroughTheSpi(site, "qwhybrid", expected.keySet())).isEqualTo(filePartsOf(expected));
    }

    @Test
    void childOverParentWithEachThemesFolders() throws Exception {
        SiteId kid = site("qwhybridkid", "qwhybrid");
        Map<String, Seen> fromKid = new LinkedHashMap<>();
        fromKid.put(
                "kidonly", part("kidonly", "qwhybridkid", "kidonly", "uncategorized", para("kid only"), "qwhybridkid"));
        fromKid.put(
                "overlay", part("overlay", "qwhybridkid", "Overlay", "navigation-overlay", HYBRID_OVERLAY, "qwhybrid"));
        fromKid.put(
                "header", part("header", "qwhybridkid", "Hybrid Header", "header", para("kid header"), "qwhybridkid"));
        fromKid.put("sub/deep", part("sub/deep", "qwhybridkid", "sub/deep", "uncategorized", HYBRID_DEEP, "qwhybrid"));
        // the child has no parts/sub folder, so the name resolves only in the parent
        fromKid.put(
                "sub/../header",
                part("sub/../header", "qwhybridkid", "sub/../header", "uncategorized", HYBRID_HEADER, "qwhybrid"));
        fromKid.put(
                "unlisted",
                part(
                        "unlisted",
                        "qwhybridkid",
                        "unlisted",
                        "uncategorized",
                        para("qwhybrid part unlisted") + "\n",
                        "qwhybrid"));
        Map<String, Seen> kidAnswers = found(
                kid,
                List.of("kidonly", "overlay", "header", "sub/deep", "sub/../header", "nosuch/../header", "unlisted"));
        Map<String, Seen> kidExpected = new LinkedHashMap<>(fromKid);
        kidExpected.put("nosuch/../header", null);
        assertThat(kidAnswers).isEqualTo(kidExpected);
        assertThat(foundThroughTheSpi(kid, "qwhybridkid", fromKid.keySet())).isEqualTo(filePartsOf(fromKid));

        // a child using block-template-parts reads only that folder; its parent still reads parts
        SiteId old = site("qwoldkid", "qwhybrid");
        Map<String, Seen> fromOld = new LinkedHashMap<>();
        fromOld.put(
                "oldpart", part("oldpart", "qwoldkid", "oldpart", "uncategorized", para("old kid part"), "qwoldkid"));
        fromOld.put(
                "header", part("header", "qwoldkid", "Hybrid Header", "header", para("old kid header"), "qwoldkid"));
        fromOld.put(
                "overlay", part("overlay", "qwoldkid", "Overlay", "navigation-overlay", HYBRID_OVERLAY, "qwhybrid"));
        fromOld.put("newpart", null);
        fromOld.put("sub/deep", part("sub/deep", "qwoldkid", "sub/deep", "uncategorized", HYBRID_DEEP, "qwhybrid"));
        assertThat(found(old, fromOld.keySet())).isEqualTo(fromOld);
        assertThat(registry.find("qwoldkid").map(theme -> theme.partsFolder())).contains("block-template-parts");
        assertThat(registry.find("qwhybrid").map(theme -> theme.partsFolder())).contains("parts");
    }

    @Test
    void mergedAreasApply() throws Exception {
        // a child without theme.json: its parent's entries give the areas and titles
        SiteId kid = site("qwhybridkid", "qwhybrid");
        Map<String, Seen> expected = new LinkedHashMap<>();
        expected.put(
                "noarea",
                part(
                        "noarea",
                        "qwhybridkid",
                        "No Area",
                        "uncategorized",
                        para("qwhybrid part noarea") + "\n",
                        "qwhybrid"));
        expected.put(
                "side",
                part("side", "qwhybridkid", "Side", "uncategorized", para("qwhybrid part side") + "\n", "qwhybrid"));
        expected.put(
                "bogus",
                part("bogus", "qwhybridkid", "Bogus", "uncategorized", para("qwhybrid part bogus") + "\n", "qwhybrid"));
        expected.put(
                "overlay", part("overlay", "qwhybridkid", "Overlay", "navigation-overlay", HYBRID_OVERLAY, "qwhybrid"));
        assertThat(found(kid, expected.keySet())).isEqualTo(expected);
    }

    @Test
    void renderedThroughTheBlock() throws Exception {
        SiteId site = site("qwhybrid", "qwhybrid");
        Map<String, String> expected = new LinkedHashMap<>();
        expected.put(
                "{\"slug\":\"header\"}",
                "<header class=\"wp-block-template-part\"><p class=\"wp-block-paragraph\">qwhybrid part header</p>\n"
                        + "</header>");
        expected.put(
                "{\"slug\":\"sub/deep\"}",
                "<div class=\"wp-block-template-part\"><p class=\"wp-block-paragraph\">qwhybrid part sub/deep</p>\n"
                        + "</div>");
        expected.put("{\"slug\":\"sub/../header\"}", "");
        expected.put("{\"slug\":\"../qwhybrid/parts/header\"}", "");
        expected.put("{\"slug\":\"../parts/header\"}", "");
        expected.put("{\"slug\":\"nope\"}", "");
        expected.put(
                "{\"slug\":\"side\"}",
                "<div class=\"wp-block-template-part\"><p class=\"wp-block-paragraph\">qwhybrid part side</p>\n</div>");
        expected.put(
                "{\"slug\":\"header\",\"tagName\":\"nav\"}",
                "<nav class=\"wp-block-template-part\"><p class=\"wp-block-paragraph\">qwhybrid part header</p>\n</nav>");
        expected.put(
                "{\"slug\":\"Upper\"}",
                "<div class=\"wp-block-template-part\"><p class=\"wp-block-paragraph\">upper file</p></div>");
        expected.put(
                "{\"slug\":\"./header\"}",
                "<div class=\"wp-block-template-part\"><p class=\"wp-block-paragraph\">qwhybrid part header</p>\n</div>");
        expected.put(
                "{\"slug\":\"sub//deep\"}",
                "<div class=\"wp-block-template-part\"><p class=\"wp-block-paragraph\">qwhybrid part sub/deep</p>\n"
                        + "</div>");
        expected.put(
                "{\"slug\":\"/header\"}",
                "<div class=\"wp-block-template-part\"><p class=\"wp-block-paragraph\">qwhybrid part header</p>\n</div>");
        expected.put(
                "{\"slug\":\"//header\"}",
                "<div class=\"wp-block-template-part\"><p class=\"wp-block-paragraph\">qwhybrid part header</p>\n</div>");
        expected.put("{\"slug\":\"empty\"}", "<div class=\"wp-block-template-part\"></div>");
        // a part of another theme renders nothing
        expected.put("{\"slug\":\"header\",\"theme\":\"qwhybridkid\"}", "");
        assertThat(rendered(site, expected.keySet())).isEqualTo(expected);

        SiteId kid = site("qwhybridkid", "qwhybrid");
        Map<String, String> kidExpected = new LinkedHashMap<>();
        // the parent's name is another theme while its child is active
        kidExpected.put("{\"slug\":\"header\",\"theme\":\"qwhybrid\"}", "");
        kidExpected.put(
                "{\"slug\":\"header\",\"theme\":\"qwhybridkid\"}",
                "<header class=\"wp-block-template-part\"><p class=\"wp-block-paragraph\">kid header</p></header>");
        kidExpected.put(
                "{\"slug\":\"overlay\"}",
                "<div class=\"wp-block-template-part\"><p class=\"wp-block-paragraph\">qwhybrid part overlay</p>\n"
                        + "</div>");
        kidExpected.put(
                "{\"slug\":\"kidonly\"}",
                "<div class=\"wp-block-template-part\"><p class=\"wp-block-paragraph\">kid only</p></div>");
        kidExpected.put("{\"slug\":\"sub/../header\"}", "");
        assertThat(rendered(kid, kidExpected.keySet())).isEqualTo(kidExpected);

        SiteId old = site("qwoldkid", "qwhybrid");
        Map<String, String> oldExpected = new LinkedHashMap<>();
        oldExpected.put(
                "{\"slug\":\"oldpart\"}",
                "<div class=\"wp-block-template-part\"><p class=\"wp-block-paragraph\">old kid part</p></div>");
        oldExpected.put(
                "{\"slug\":\"header\"}",
                "<header class=\"wp-block-template-part\"><p class=\"wp-block-paragraph\">old kid header</p></header>");
        oldExpected.put("{\"slug\":\"newpart\"}", "");
        assertThat(rendered(old, oldExpected.keySet())).isEqualTo(oldExpected);
    }

    @Test
    void hostileSlugsFindNothing() throws Exception {
        SiteId site = site("qwhybrid", "qwhybrid");
        List<String> hostile = List.of(
                "../templates/index",
                "nosuch/../header",
                "sub/../../x",
                ".hidden",
                ".git/x",
                "x\u0000",
                "header\u0000",
                "a".repeat(4097),
                "HEADER",
                "upper",
                "lowext",
                "header/",
                "%2e%2e/header",
                "../parts-old/foo",
                "../../qwhybridkid/parts/kidonly",
                "");
        for (String slug : hostile) {
            String label = slug.length() > 64 ? "a long slug" : slug.replace("\u0000", "\\0");
            Optional<PartFile> file = Bounded.bounded(
                    label, slug.length() + 1, () -> call(site, () -> ThemeTemplateParts.file(registry.active(), slug)));
            assertThat(file).as(label).isEmpty();
            Optional<FilePart> spi =
                    Bounded.bounded(label, slug.length() + 1, () -> call(site, () -> files.find("qwhybrid", slug)));
            assertThat(spi).as(label).isEmpty();
            String html =
                    Bounded.bounded(label, slug.length() + 1, () -> call(site, () -> render(attributes("slug", slug))));
            assertThat(html).as(label).isEmpty();
        }
        // another theme's name, in any case, and absent arguments
        assertThat(call(site, () -> files.find("qwhybridkid", "kidonly"))).isEmpty();
        assertThat(call(site, () -> files.find("QWHYBRID", "header"))).isEmpty();
        assertThat(call(site, () -> files.find(null, "header"))).isEmpty();
        assertThat(call(site, () -> files.find("qwhybrid", null))).isEmpty();
        assertThat(call(site, () -> ThemeTemplateParts.file(registry.active(), null)))
                .isEmpty();
        assertThat(ThemeTemplateParts.file(null, "header")).isEmpty();
        assertThat(logged).isEmpty();
    }

    // ---- helpers

    static String para(String text) {
        return TemplatePartFilesTest.para(text);
    }

    static Seen part(String slug, String theme, String title, String area, String content, String from) {
        return new Seen(slug, theme, title, area, content, from);
    }

    private Map<String, Seen> found(SiteId site, Iterable<String> slugs) throws Exception {
        return scope.call(site, () -> {
            Map<String, Seen> out = new LinkedHashMap<>();
            for (String slug : slugs) {
                out.put(
                        slug,
                        ThemeTemplateParts.file(registry.active(), slug)
                                .map(Seen::of)
                                .orElse(null));
            }
            return out;
        });
    }

    private Map<String, FilePart> foundThroughTheSpi(SiteId site, String theme, Iterable<String> slugs)
            throws Exception {
        return scope.call(site, () -> {
            Map<String, FilePart> out = new LinkedHashMap<>();
            for (String slug : slugs) {
                out.put(slug, files.find(theme, slug).orElse(null));
            }
            return out;
        });
    }

    private static Map<String, FilePart> filePartsOf(Map<String, Seen> parts) {
        Map<String, FilePart> out = new LinkedHashMap<>();
        parts.forEach((slug, part) -> out.put(slug, part == null ? null : new FilePart(part.content(), part.area())));
        return out;
    }

    private Map<String, String> rendered(SiteId site, Iterable<String> attributes) throws Exception {
        Map<String, String> out = new LinkedHashMap<>();
        for (String attrs : attributes) {
            out.put(attrs, scope.call(site, () -> render(attrs)));
        }
        return out;
    }

    /** WordPress's {@code do_blocks} of one template-part block with these attributes, as one request renders it. */
    private String render(String attributes) {
        StringBuilder out = new StringBuilder();
        for (Block block : WpBlocks.parse("<!-- wp:template-part " + attributes + " /-->")) {
            out.append(rendering.render(block, OptionalLong.empty()));
        }
        return out.toString();
    }

    private static String attributes(String name, String value) {
        ObjectNode node = JSON.createObjectNode().put(name, value);
        return node.toString();
    }

    private <T> T call(SiteId site, java.util.concurrent.Callable<T> work) {
        try {
            return scope.call(site, work);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** The site whose active theme is {@code stylesheet}, made once. */
    private SiteId site(String stylesheet, String template) throws Exception {
        SiteId known = made.get(stylesheet);
        if (known != null) {
            return known;
        }
        String domain = "parts-" + UUID.randomUUID().toString().substring(0, 8) + ".test";
        SiteId site =
                system.call(() -> sites.create(NewSite.of(domain, "/", "Parts")).id());
        scope.run(site, () -> {
            options.set(site, "stylesheet", TextNode.valueOf(stylesheet), true);
            options.set(site, "template", TextNode.valueOf(template), true);
        });
        made.put(stylesheet, site);
        return site;
    }
}
