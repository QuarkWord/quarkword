package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.core.PostId;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.media.Media;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.media.Upload;
import org.quarkword.persistence.Options;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.SystemIdentity;

/**
 * {@code core/site-logo} reading the logo through the {@code custom_logo} theme mod, on both databases, with the markup
 * WordPress 7.1.3 writes for the same options, theme and request. The logo is an image whose dimensions are not
 * stored, as WordPress's was. In an expected value {@code {H}} is the test site's home address (WordPress's
 * {@code http://example.org}) and {@code {F}} the logo file's address without its extension.
 */
class SiteLogoModDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            SiteLogoModDbTest.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class,
            TestThemes.class);

    private static final ObjectMapper JSON = new ObjectMapper();

    /** The classic theme's stylesheet, whose mods option is {@code theme_mods_qwa-classic}. */
    private static final String MODS = "theme_mods_qwa-classic";

    /** The logo, linked to the home page, without {@code aria-current}. */
    private static final String LINKED = "<div class=\"is-default-size wp-block-site-logo\"><a href=\"{H}/\""
            + " class=\"custom-logo-link\" rel=\"home\"><img src=\"{F}.jpg\" class=\"custom-logo\" alt=\"Test\""
            + " decoding=\"async\" /></a></div>";

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    BlockRendering rendering;

    @Inject
    LinkBuilder links;

    @Inject
    Options options;

    @Inject
    SiteScope sites;

    @Inject
    SystemIdentity system;

    @Inject
    Media media;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    private final Set<String> remembered = new HashSet<>();

    private final List<Runnable> undo = new ArrayList<>();

    private final List<PostId> uploads = new ArrayList<>();

    /** The logo's file address without its extension. */
    private String file = "";

    @BeforeEach
    void classicTheme() throws Exception {
        TestThemes.set(TestThemes.harness().build(), "qwa-classic", false);
        option("blogname", TextNode.valueOf("Test"));
        noOption("stylesheet");
        noOption("current_theme");
        noOption("site_logo");
        noOption(MODS);
    }

    @AfterEach
    void cleanUp() throws Exception {
        TestThemes.reset();
        for (int i = undo.size() - 1; i >= 0; i--) {
            undo.get(i).run();
        }
        undo.clear();
        remembered.clear();
        for (int i = uploads.size() - 1; i >= 0; i--) {
            PostId id = uploads.get(i);
            system.call(() -> media.delete(id));
        }
        uploads.clear();
        fixtures.cleanUp();
    }

    @Test
    void aModOnlyLogoRendersAsTheOption() throws Exception {
        long id = logo();
        // the mod of the active theme, without the option
        option(MODS, json("{\"custom_logo\":" + id + "}"));
        String fromTheMod = logo(none());
        // the option, without the mod
        noOption(MODS);
        option("site_logo", IntNode.valueOf((int) id));
        String fromTheOption = logo(none());
        assertThat(fromTheMod).isEqualTo(LINKED);
        assertThat(fromTheOption).isEqualTo(fromTheMod);
    }

    @Test
    void unlinkHomepageLogoFromTheThemeSupport() throws Exception {
        long id = logo();
        option("site_logo", IntNode.valueOf((int) id));
        PostSnapshot post = fixtures.create(PostFixtures.post("A post", "<p>x</p>"));
        // a theme whose custom-logo support sets unlink-homepage-logo
        TestThemes.set(
                TestThemes.harness()
                        .add(
                                "custom-logo",
                                List.of(json("{\"height\":100,\"unlink-homepage-logo\":true,"
                                        + "\"header-text\":[\"site-title\",\"bad class!\"],\"extra\":1}")))
                        .build(),
                "qwa-sup",
                false);
        // the unpaged front page: a span and no alternative text
        assertThat(logo(home()))
                .isEqualTo("<div class=\"is-default-size wp-block-site-logo\"><span class=\"custom-logo-link\"><img"
                        + " src=\"{F}.jpg\" class=\"custom-logo\" alt=\"\" decoding=\"async\" /></span></div>");
        // a single post: the link
        assertThat(logo(Optional.of(TestMainQueries.singular(post)))).isEqualTo(LINKED);
        // the same front page with a theme without the support: the link, current
        TestThemes.set(TestThemes.harness().build(), "qwa-classic", false);
        assertThat(logo(home()))
                .isEqualTo("<div class=\"is-default-size wp-block-site-logo\"><a href=\"{H}/\""
                        + " class=\"custom-logo-link\" rel=\"home\" aria-current=\"page\"><img src=\"{F}.jpg\""
                        + " class=\"custom-logo\" alt=\"Test\" decoding=\"async\" /></a></div>");
    }

    @Test
    void hostileLogoValues() throws Exception {
        long id = logo();
        // an option that names nothing
        option("site_logo", TextNode.valueOf("abc"));
        assertThat(logo(none())).isEmpty();
        // an option holding the id as a text
        option("site_logo", TextNode.valueOf(Long.toString(id)));
        assertThat(logo(none())).isEqualTo(LINKED);
        // an empty option wins over the mod
        option("site_logo", TextNode.valueOf(""));
        option(MODS, json("{\"custom_logo\":" + id + "}"));
        assertThat(logo(none())).isEmpty();
        noOption("site_logo");
        // mods of the wrong shape
        option(MODS, json("{\"custom_logo\":[" + id + "]}"));
        assertThat(logo(none())).isEmpty();
        option(MODS, json("{\"custom_logo\":\"" + id + "\"}"));
        assertThat(logo(none())).isEqualTo(LINKED);
        option(MODS, json("{\"custom_logo\":\"" + id + "abc\"}"));
        assertThat(logo(none())).isEmpty();
        option(MODS, json("{\"custom_logo\":" + id + "}"));
        assertThat(logo(none())).isEqualTo(LINKED);
        option(MODS, TextNode.valueOf("junk"));
        assertThat(logo(none())).isEmpty();
    }

    // ---- rendering

    /** The block's html under {@code query}, with the home and logo addresses written {@code {H}} and {@code {F}}. */
    private String logo(Optional<MainQuery> query) {
        String html = CoreRenders.inRequest(scope -> {
                    query.ifPresent(queries::set);
                    StringBuilder out = new StringBuilder();
                    for (Block block : WpBlocks.parse("<!-- wp:site-logo /-->")) {
                        out.append(rendering.render(block, OptionalLong.empty()));
                    }
                    return out.toString();
                })
                .html();
        String home = CoreRenders.inRequest(scope -> links.home()).html();
        return html.replace(file, "{F}").replace(home, "{H}");
    }

    private static Optional<MainQuery> none() {
        return Optional.empty();
    }

    /** The latest posts' front page, not paged. */
    private static Optional<MainQuery> home() {
        return Optional.of(new MainQuery(
                List.of(),
                0,
                0,
                0,
                0,
                Set.of("is_home", "is_front_page"),
                Optional.empty(),
                Map.of(),
                Optional.empty(),
                "/",
                Map.of()));
    }

    // ---- media

    /**
     * A JPEG uploaded on the main site whose dimensions are then removed, as WordPress's logo had none; its address is
     * the {@code {F}} of the expected values.
     */
    private long logo() throws Exception {
        Path source = Files.createTempFile(Path.of("target"), "site-logo-mod", ".jpg");
        MediaSnapshot image;
        try {
            ImageIO.write(new BufferedImage(40, 20, BufferedImage.TYPE_INT_RGB), "jpg", source.toFile());
            Upload upload = Upload.builder("logo.jpg", source)
                    .declaredType("image/jpeg")
                    .generateSubSizes(false)
                    .build();
            image = system.call(() -> media.upload(upload));
            uploads.add(image.post().id());
        } finally {
            Files.deleteIfExists(source);
        }
        long id = image.post().id().value();
        assertThat(Jdbc.update(dataSource, "update qw_media set width = null, height = null where post_id = ?", id))
                .isEqualTo(1);
        String url = image.url();
        file = url.substring(0, url.lastIndexOf('.'));
        return id;
    }

    // ---- options

    private void option(String name, JsonNode value) throws Exception {
        remember(name);
        sites.call(PostFixtures.MAIN, () -> system.call(() -> options.set(name, value)));
    }

    /** Removes the main site's option {@code name}. */
    private void noOption(String name) {
        remember(name);
        Jdbc.update(dataSource, "delete from qw_option where site_id = 1 and name = ?", name);
    }

    /** Puts the main site's option {@code name} back as it was before the test, once the test ends. */
    private void remember(String name) {
        if (!remembered.add(name)) {
            return;
        }
        List<String> row =
                Jdbc.firstRow(dataSource, "select value from qw_option where site_id = 1 and name = ?", name);
        undo.add(() -> {
            Jdbc.update(dataSource, "delete from qw_option where site_id = 1 and name = ?", name);
            if (row != null && !row.isEmpty()) {
                String value = TestDb.kind().equals("postgresql") ? "cast(? as json)" : "?";
                Jdbc.update(
                        dataSource,
                        "insert into qw_option (site_id, name, value, autoload) values (1, ?, " + value + ", true)",
                        name,
                        row.get(0));
            }
        });
    }

    private static JsonNode json(String text) {
        try {
            return JSON.readTree(text);
        } catch (Exception e) {
            throw new IllegalArgumentException(text, e);
        }
    }
}
