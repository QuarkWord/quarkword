package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.Arc;
import io.quarkus.arc.ManagedContext;
import io.quarkus.test.QuarkusExtensionTest;
import io.quarkus.test.common.http.TestHTTPResource;
import jakarta.inject.Inject;
import java.net.URL;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.SiteId;
import org.quarkword.core.theme.EditorThemeAssets;
import org.quarkword.core.theme.EditorThemeAssets.EditorStyleFile;
import org.quarkword.media.Media;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.security.SystemIdentity;
import org.quarkword.theme.runtime.ThemeEditorAssets;

/**
 * The editor style files the block editor gets from the site's active theme, on both databases: WordPress 7.1.3's
 * {@code get_block_editor_theme_styles} as its edit screen printed them for PHP twins of the test themes (the twins'
 * {@code functions.php} making the calls the declarations stand for): each declared file with its text and its theme
 * file URL, the theme's declarations before its parent's, each file looked up in the child first, and nothing without
 * the {@code editor-styles} support. The host is each test site's own.
 */
class EditorAssetsDbTest {

    /** {@code qwapiq}'s declaration with an editor style sheet, and still without the {@code editor-styles} support. */
    static final String APIQ_WITH_EDITOR_STYLE = "{\"version\":1,\"supports\":[[\"title-tag\"]],"
            + "\"editorStyles\":[\"style.css\"],\"styles\":[{\"handle\":\"qwapiq-style\",\"src\":\"style.css\"}]}\n";

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    EditorAssetsDbTest::themes, EditorAssetsDbTest.class, PageSites.class, Jdbc.class, RawHttp.class)
            .overrideConfigKey("quarkword.theme.default", "qwedclassic");

    static void themes(JavaArchive jar) {
        PageSites.theme(jar, "qwedclassic", Map.of());
        PageSites.theme(jar, "qwedkid", Map.of());
        PageSites.theme(jar, "qwedkiddir", Map.of());
        PageSites.theme(jar, "qwrest", Map.of());
        PageSites.theme(jar, "qwrestkid", Map.of());
        PageSites.theme(jar, "qwgsclassic", Map.of());
        PageSites.theme(jar, "qwapiq", Map.of("quarkword-theme.json", APIQ_WITH_EDITOR_STYLE));
    }

    static final String EDITOR_CSS = "body{color:#123456}\n";

    /** The classic theme's declared {@code editor.css}: its text and its URL. */
    @Test
    void hc38EditorStyleFileWithItsUrl() throws Exception {
        PageSites.Site site = sites().site("qwedclassic");
        assertThat(inRequest(site.id, () -> assets.editorStyles(site.home)))
                .containsExactly(
                        new EditorStyleFile(EDITOR_CSS, site.home + "/wp-content/themes/qwedclassic/editor.css"));
    }

    /**
     * Only a theme supporting {@code editor-styles} gives its files: a classic theme declaring an existing sheet
     * without the support gives none, nor does one declaring neither; a block theme has the support from WordPress.
     */
    @Test
    void hc38EditorStylesNeedTheSupport() throws Exception {
        PageSites.Site unsupported = sites().site("qwapiq");
        assertThat(inRequest(unsupported.id, () -> assets.editorStyles(unsupported.home)))
                .isEmpty();
        PageSites.Site plain = sites().site("qwgsclassic");
        assertThat(inRequest(plain.id, () -> assets.editorStyles(plain.home))).isEmpty();
        PageSites.Site block = sites().site("qwrest");
        assertThat(inRequest(block.id, () -> assets.editorStyles(block.home)))
                .containsExactly(new EditorStyleFile(
                        ".editor-styles-wrapper{color:#111111}\n",
                        block.home + "/wp-content/themes/qwrest/assets/editor.css"));
    }

    /**
     * A child's declarations come before its parent's, and each file is looked up in the child first: the parent's
     * {@code editor.css} is the child's own file, at the child's URL; a block child without the file gets the
     * parent's, at the parent's URL.
     */
    @Test
    void childAndParentFilesInOrder() throws Exception {
        PageSites.Site kid = sites().site("qwedclassic");
        kid.option("stylesheet", TextNode.valueOf("qwedkid"));
        assertThat(inRequest(kid.id, () -> assets.editorStyles(kid.home)))
                .containsExactly(
                        new EditorStyleFile(".kid{color:#00aa00}\n", kid.home + "/wp-content/themes/qwedkid/kid.css"),
                        new EditorStyleFile(
                                "body{color:#654321}\n", kid.home + "/wp-content/themes/qwedkid/editor.css"));
        PageSites.Site restKid = sites().site("qwrest");
        restKid.option("stylesheet", TextNode.valueOf("qwrestkid"));
        assertThat(inRequest(restKid.id, () -> assets.editorStyles(restKid.home)))
                .containsExactly(new EditorStyleFile(
                        ".editor-styles-wrapper{color:#111111}\n",
                        restKid.home + "/wp-content/themes/qwrest/assets/editor.css"));
    }

    /**
     * A parent's declared sheet whose name is a directory of the child: WordPress's path is the child's, which is no
     * file, so the sheet is left out rather than taken from the parent.
     */
    @Test
    void aChildDirectoryNamedLikeTheParentsSheetHidesIt() throws Exception {
        PageSites.Site kid = sites().site("qwedclassic");
        kid.option("stylesheet", TextNode.valueOf("qwedkiddir"));
        assertThat(inRequest(kid.id, () -> assets.editorStyles(kid.home))).isEmpty();
    }

    /** Each site reads its own active theme; outside a site the default theme answers; the bean is the module's. */
    @Test
    void eachSiteReadsItsOwnTheme() throws Exception {
        PageSites.Site classic = sites().site("qwedclassic");
        PageSites.Site plain = sites().site("qwgsclassic");
        assertThat(inRequest(plain.id, () -> assets.editorStyles(plain.home))).isEmpty();
        assertThat(inRequest(classic.id, () -> assets.editorStyles(classic.home)))
                .hasSize(1);
        assertThat(assets.editorStyles("http://example.org"))
                .containsExactly(
                        new EditorStyleFile(EDITOR_CSS, "http://example.org/wp-content/themes/qwedclassic/editor.css"));
        assertThat(Arc.container().instance(EditorThemeAssets.class).getBean().getBeanClass())
                .isEqualTo(ThemeEditorAssets.class);
    }

    // ---- helpers

    private <T> T inRequest(SiteId site, Callable<T> work) throws Exception {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread thread = new Thread(() -> {
            ManagedContext requestContext = Arc.container().requestContext();
            requestContext.activate();
            try {
                result.set(scope.call(site, work));
            } catch (Throwable t) {
                failure.set(t);
            } finally {
                requestContext.terminate();
            }
        });
        thread.start();
        thread.join();
        if (failure.get() instanceof Exception e) {
            throw e;
        }
        if (failure.get() != null) {
            throw new AssertionError(failure.get());
        }
        return result.get();
    }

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
    EditorThemeAssets assets;

    private PageSites sites() {
        return new PageSites(server, dataSource, sites, scope, options, system, media);
    }
}
