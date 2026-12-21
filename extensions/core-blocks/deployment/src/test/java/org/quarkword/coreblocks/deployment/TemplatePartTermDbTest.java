package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocksrender.TemplatePartFiles;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.SystemIdentity;
import org.quarkword.taxonomy.TermChanges;
import org.quarkword.taxonomy.TermRef;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;

/**
 * Database template parts of the active theme {@code qwhybrid}, on both databases, as WordPress 7.1.3 renders them for
 * that theme (its php runs): a published part wins over the theme's file part, in its own area term's tag; the newest
 * published part of a slug wins, the one stored first among equal dates. The {@code wp_theme} term's name and the
 * stored slug are compared exactly (WordPress's database collation also folds case and accents there; see the module
 * README). A theme declaring itself compatible with another stylesheet takes that stylesheet's parts as its own.
 */
class TemplatePartTermDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            TemplatePartTermDbTest.class,
            CoreRenders.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class,
            TestThemes.class,
            Files.class);

    private static final String P_OPEN = "<p class=\"wp-block-paragraph\">";
    private static final String DIV = "<div class=\"wp-block-template-part\">";
    private static final String HEADER = "<header class=\"wp-block-template-part\">";
    private static final String FOOTER = "<footer class=\"wp-block-template-part\">";

    /** The theme's file part {@code header}, as WordPress renders it. */
    private static final String FILE_HEADER = HEADER + P_OPEN + "qwhybrid part header</p>\n</header>";

    @Inject
    PostFixtures fixtures;

    @Inject
    BlockRendering rendering;

    @Inject
    Terms terms;

    @Inject
    SiteScope sites;

    @Inject
    SystemIdentity system;

    @Inject
    Files files;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    private final List<TermSnapshot> madeTerms = new ArrayList<>();

    @BeforeEach
    void hybrid() {
        TestThemes.set(TestThemes.harness().build(), "qwhybrid", true);
    }

    @AfterEach
    void cleanUp() throws Exception {
        TestThemes.reset();
        files.forget();
        fixtures.cleanUp();
        for (TermSnapshot term : madeTerms) {
            sites.call(PostFixtures.MAIN, () -> system.call(() -> terms.delete(term.id(), "wp_theme")));
        }
        madeTerms.clear();
    }

    /**
     * The theme's file parts: the part {@code header} of {@code qwhybrid}, of the header area, as the theme's
     * {@code parts/header.html} holds it; every {@code theme//slug} asked is recorded.
     */
    @Alternative
    @Priority(1)
    @ApplicationScoped
    public static class Files implements TemplatePartFiles {

        private final List<String> asked = new CopyOnWriteArrayList<>();

        /** The {@code theme//slug} of every part asked since the last {@link #forget}. */
        public List<String> asked() {
            return List.copyOf(asked);
        }

        /** Forgets what was asked. */
        public void forget() {
            asked.clear();
        }

        @Override
        public Optional<FilePart> find(String theme, String slug) {
            asked.add(theme + "//" + slug);
            if (!theme.equals("qwhybrid") || !slug.equals("header")) {
                return Optional.empty();
            }
            return Optional.of(new FilePart(paragraph("qwhybrid part header") + "\n", "header"));
        }
    }

    @Test
    void databasePartWinsWithItsAreaTerm() throws Exception {
        // a draft part does not hide the file part
        part("header", "qwhybrid", null, "db draft header", "draft", "2026-01-01T00:00:00Z");
        assertThat(render("{\"slug\":\"header\"}")).isEqualTo(FILE_HEADER);
        // a published one does, in its own area's tag
        part("header", "qwhybrid", "footer", "db header", "publish", "2026-01-02T00:00:00Z");
        assertThat(render("{\"slug\":\"header\"}")).isEqualTo(FOOTER + P_OPEN + "db header</p></footer>");
        // a part without an area term, whose slug no file has
        part("dbonly", "qwhybrid", null, "db only", "publish", "2026-01-01T00:00:00Z");
        assertThat(render("{\"slug\":\"dbonly\"}")).isEqualTo(DIV + P_OPEN + "db only</p></div>");
    }

    @Test
    void newestPartWins() throws Exception {
        // the newer part was stored first
        part("header", "qwhybrid", "footer", "new header", "publish", "2025-01-01T00:00:00Z");
        part("header", "qwhybrid", "header", "old header", "publish", "2020-01-01T00:00:00Z");
        assertThat(render("{\"slug\":\"header\"}")).isEqualTo(FOOTER + P_OPEN + "new header</p></footer>");
        fixtures.cleanUp();
        // equal dates: the part stored first
        part("header", "qwhybrid", null, "A header", "publish", "2025-01-01T00:00:00Z");
        part("header", "qwhybrid", null, "B header", "publish", "2025-01-01T00:00:00Z");
        assertThat(render("{\"slug\":\"header\"}")).isEqualTo(DIV + P_OPEN + "A header</p></div>");
    }

    @Test
    void termAndSlugCompareExactly() throws Exception {
        // parts under terms that differ from the stylesheet by case, by a longer name and by an accent, and a part of
        // the theme whose stored slug is HEADER: none is the theme's header part, so the file part renders
        part("header", "QWHybrid", "header", "case-term header", "publish", "2026-01-01T00:00:00Z");
        part("header", "qwhybrid\u00e9", "header", "accent-term header", "publish", "2026-01-01T00:00:00Z");
        part("header", "qwh\u00fdbrid", "header", "accent2-term header", "publish", "2026-01-01T00:00:00Z");
        part("HEADER", "qwhybrid", "header", "upper header", "publish", "2026-01-01T00:00:00Z");
        assertThat(render("{\"slug\":\"header\"}")).isEqualTo(FILE_HEADER);
        // the theme has no file part HEADER
        assertThat(render("{\"slug\":\"HEADER\"}")).isEmpty();
        // a block asking for HEADER finds the stored header part
        part("header", "qwhybrid", "header", "db header", "publish", "2026-01-01T00:00:00Z");
        assertThat(render("{\"slug\":\"HEADER\"}")).isEqualTo(HEADER + P_OPEN + "db header</p></header>");
    }

    @Test
    void compatibleWithPartsApply() throws Exception {
        TestThemes.set(TestThemes.harness().build(), "qwhybrid", true, "qwlegacy");
        // a block naming the compatible theme is the active theme's: its file part, looked up for the stylesheet
        assertThat(render("{\"slug\":\"header\",\"theme\":\"qwlegacy\"}")).isEqualTo(FILE_HEADER);
        assertThat(files.asked()).containsExactly("qwhybrid//header");
        // a part stored under the compatible theme is the active theme's
        part("header", "qwlegacy", "footer", "legacy header", "publish", "2025-01-01T00:00:00Z");
        String legacy = FOOTER + P_OPEN + "legacy header</p></footer>";
        assertThat(render("{\"slug\":\"header\"}")).isEqualTo(legacy);
        assertThat(render("{\"slug\":\"header\",\"theme\":\"qwlegacy\"}")).isEqualTo(legacy);
        assertThat(render("{\"slug\":\"header\",\"theme\":\"qwhybrid\"}")).isEqualTo(legacy);
        // any other theme names nothing
        assertThat(render("{\"slug\":\"header\",\"theme\":\"qwother\"}")).isEmpty();
        assertThat(render("{\"slug\":\"header\",\"theme\":\"QWLegacy\"}")).isEmpty();
        // the newest of the two themes' parts wins
        part("header", "qwhybrid", "header", "own header", "publish", "2026-01-01T00:00:00Z");
        assertThat(render("{\"slug\":\"header\",\"theme\":\"qwlegacy\"}"))
                .isEqualTo(HEADER + P_OPEN + "own header</p></header>");
        // the request's guard keeps the block's own theme: a part holding itself under the compatible theme's name
        // renders once more inside, as a part holding itself under another spelling of its slug does
        part(
                "loop",
                "qwhybrid",
                null,
                "loop</p><!-- /wp:paragraph --><!-- wp:template-part {\"slug\":\"loop\",\"theme\":\"qwlegacy\"} /-->"
                        + "<!-- wp:paragraph --><p>end",
                "publish",
                "2025-01-01T00:00:00Z");
        assertThat(render("{\"slug\":\"loop\"}"))
                .isEqualTo(DIV + P_OPEN + "loop</p>" + DIV + P_OPEN + "loop</p>" + P_OPEN + "end</p></div>" + P_OPEN
                        + "end</p></div>");
        // a navigation overlay naming the compatible theme is the active theme's part
        part("ov", "qwlegacy", "navigation-overlay", "overlay text", "publish", "2025-01-01T00:00:00Z");
        String own = navigation("qwhybrid//ov");
        assertThat(own).contains("overlay text");
        assertThat(navigation("qwlegacy//ov")).isEqualTo(own);
        assertThat(navigation("qwother//ov")).doesNotContain("overlay text");
        // without the declaration, the other theme's parts and names are not the active theme's
        TestThemes.set(TestThemes.harness().build(), "qwhybrid", true);
        part("side", "qwlegacy", null, "legacy side", "publish", "2025-01-01T00:00:00Z");
        assertThat(render("{\"slug\":\"side\"}")).isEmpty();
        assertThat(render("{\"slug\":\"header\",\"theme\":\"qwlegacy\"}")).isEmpty();
        assertThat(navigation("qwlegacy//ov")).doesNotContain("overlay text");
    }

    /** WordPress's {@code do_blocks} of one template-part block with {@code attributes}, without a post. */
    private String render(String attributes) {
        return CoreRenders.doBlocks(rendering, "<!-- wp:template-part " + attributes + " /-->", Optional.empty())
                .html();
    }

    /** A responsive navigation with one link whose overlay is {@code overlay}, rendered without a post. */
    private String navigation(String overlay) {
        return CoreRenders.doBlocks(
                        rendering,
                        "<!-- wp:navigation {\"overlay\":\"" + overlay + "\"} --><!-- wp:navigation-link"
                                + " {\"label\":\"a\",\"url\":\"https://example.com/a\"} /--><!-- /wp:navigation -->",
                        Optional.empty())
                .html();
    }

    private static String paragraph(String text) {
        return "<!-- wp:paragraph --><p>" + text + "</p><!-- /wp:paragraph -->";
    }

    /**
     * A part whose stored slug is {@code slug} exactly, holding a paragraph of {@code text}, in {@code status}, dated
     * {@code date}, under a {@code wp_theme} term named {@code theme} exactly and the area term {@code area} (none when
     * null).
     */
    private void part(String slug, String theme, String area, String text, String status, String date)
            throws Exception {
        // made under a term this test owns, then moved to a term named exactly as asked
        PostSnapshot part = fixtures.templatePart("qwhybrid", "part", area, paragraph(text), status);
        TermSnapshot term = themeTerm(theme);
        sites.call(
                PostFixtures.MAIN,
                () -> system.call(
                        () -> terms.setPostTerms(part.id(), "wp_theme", List.of(TermRef.id(term.id())), false)));
        assertThat(Jdbc.update(
                        dataSource,
                        "update qw_post set slug = ?, published_at = ? where id = ?",
                        slug,
                        Timestamp.from(Instant.parse(date)),
                        part.id().value()))
                .isEqualTo(1);
    }

    /** The {@code wp_theme} term named {@code name} exactly, made the first time a test asks for it. */
    private TermSnapshot themeTerm(String name) throws Exception {
        for (TermSnapshot made : madeTerms) {
            if (made.name().equals(name)) {
                return made;
            }
        }
        String slug = "zz-term-" + madeTerms.size() + "-" + System.nanoTime();
        TermSnapshot made = sites.call(
                PostFixtures.MAIN,
                () -> system.call(() -> terms.create(
                        "wp_theme", TermChanges.builder().name(name).slug(slug).build())));
        madeTerms.add(made);
        return made;
    }
}
