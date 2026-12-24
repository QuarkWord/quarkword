package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.deployment.builditem.FeatureBuildItem;
import io.quarkus.deployment.builditem.HotDeploymentWatchedFileBuildItem;
import io.quarkus.test.QuarkusExtensionTest;
import io.quarkus.test.common.http.TestHTTPResource;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.media.Media;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.security.SystemIdentity;
import org.quarkword.theme.runtime.RecordedTheme;
import org.quarkword.theme.runtime.RecordedThemes;

/**
 * Outside development mode, the themes of a directory are those the build found: a Qute file or a theme folder added
 * to the directory while the application runs is never used, and no directory is watched for a restart. On both
 * databases.
 */
class DirectoryThemeProdIgnoresNewFilesDbTest {

    static final String SINGLE = "/2026/01/05/first-post/";

    static final String WATCHED = "theme-test.prod-watched-files";

    /** A directory root made for this test; files are added to it after the build. */
    static final Path ROOT = Path.of("target/theme-prod-ignores-new-files").toAbsolutePath();

    static final String PREPARED = prepare();

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    DirectoryThemeProdIgnoresNewFilesDbTest.class, PageSites.class, Jdbc.class, RawHttp.class)
            .addBuildChainCustomizer(chain -> chain.addBuildStep(context -> {
                        List<String> watched = new ArrayList<>();
                        context.consumeMulti(HotDeploymentWatchedFileBuildItem.class).stream()
                                .filter(HotDeploymentWatchedFileBuildItem::hasLocation)
                                .forEach(item -> watched.add(item.getLocation()));
                        System.setProperty(WATCHED, String.join("\n", watched));
                        context.produce(new FeatureBuildItem("qw-prod-watch-probe"));
                    })
                    .consumes(HotDeploymentWatchedFileBuildItem.class)
                    .produces(FeatureBuildItem.class)
                    .build())
            .overrideConfigKey("quarkword.theme.directories", PREPARED)
            .overrideConfigKey("quarkword.theme.default", "qwprod");

    /** The classic theme {@code qwprod} on disk, with an index and no single template. */
    static String prepare() {
        try {
            ThemeApp.deleteTree(ROOT);
            Path theme = ROOT.resolve("qwprod");
            Files.createDirectories(theme.resolve("qute"));
            Files.writeString(theme.resolve("style.css"), "/*\nTheme Name: QW Prod\nVersion: 1.0\n*/\n");
            Files.writeString(theme.resolve("qute/index.html"), "prod index{#loop} {post.title}{/loop}\n");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return ROOT.toString();
    }

    @Inject
    RecordedThemes themes;

    @Test
    void addedFilesAndThemesAreNeverUsed() throws Exception {
        PageSites.Site site = sites().site("qwprod");
        RawHttp.Answer before = site.get(SINGLE, "");
        assertThat(before.status()).isEqualTo(200);
        assertThat(before.text()).contains("prod index First post\n").doesNotContain("prod single");

        Path theme = ROOT.resolve("qwprod");
        Files.writeString(theme.resolve("qute/single.html"), "prod single\n");
        Files.createDirectories(ROOT.resolve("qwprodnew/qute"));
        Files.writeString(ROOT.resolve("qwprodnew/style.css"), "/*\nTheme Name: QW Prod New\nVersion: 1.0\n*/\n");
        Files.writeString(ROOT.resolve("qwprodnew/qute/index.html"), "new index\n");

        RawHttp.Answer after = site.get(SINGLE, "");
        assertThat(after.status()).isEqualTo(200);
        assertThat(after.text()).isEqualTo(before.text());
        assertThat(themes.all()).extracting(RecordedTheme::stylesheet).containsExactly("qwprod");
        assertThat(themes.all().get(0).files()).containsExactly("qute/index.html", "style.css");
    }

    @Test
    void noDirectoryIsWatched() {
        List<String> watched = List.of(System.getProperty(WATCHED, "").split("\n"));
        // each file the build found is watched for its content, as in every launch mode; no directory is
        assertThat(watched)
                .contains(ROOT + "/qwprod/qute/index.html", ROOT + "/qwprod/style.css")
                .doesNotContain(ROOT.toString(), ROOT + "/qwprod", ROOT + "/qwprod/qute");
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

    private PageSites sites() {
        return new PageSites(server, dataSource, sites, scope, options, system, media);
    }
}
