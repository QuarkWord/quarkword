package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import io.quarkus.deployment.builditem.AdditionalApplicationArchiveMarkerBuildItem;
import io.quarkus.deployment.builditem.FeatureBuildItem;
import io.quarkus.deployment.builditem.HotDeploymentWatchedFileBuildItem;
import io.quarkus.deployment.builditem.nativeimage.NativeImageResourceBuildItem;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.theme.runtime.RecordedTheme;
import org.quarkword.theme.runtime.RecordedThemes;

/**
 * Themes packaged in the application, themes in a plain jar (no Jandex index, no {@code beans.xml}) and themes in a
 * directory on disk are installed together, in one discovery order. The test framework makes every added library an
 * application archive, so a build step of the test also checks that the module declares its archive marker, which is
 * what makes a plain theme jar an application archive in a real build. The same step reads the class path files
 * registered for a native executable and the files watched for a restart in development mode.
 */
class JarAndDirectoryThemesDbTest {

    static final String JARRED = "src/test/resources/jar-themes/qwa-jarred/";
    static final String THEMES = "META-INF/quarkword/themes/";
    static final String MARKERS = "theme-test.application-archive-markers";
    static final String NATIVE_RESOURCES = "theme-test.native-resources";
    static final String WATCHED = "theme-test.watched-files";

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    jar -> {
                        for (String file : new String[] {"style.css", "templates/index.html", "assets/jarred.css"}) {
                            jar.addAsResource(Path.of(JARRED + file).toFile(), THEMES + "qwa-jarred/" + file);
                        }
                    },
                    JarAndDirectoryThemesDbTest.class)
            .withAdditionalDependency(jar -> jar.addAsResource(
                            new StringAsset("/*\nTheme Name: QWA Plain Jar\n*/\n"), THEMES + "qwa-plainjar/style.css")
                    .addAsResource(new StringAsset("<p>plain</p>\n"), THEMES + "qwa-plainjar/templates/index.html"))
            .addBuildChainCustomizer(chain -> chain.addBuildStep(context -> {
                        List<String> markers = new ArrayList<>();
                        context.consumeMulti(AdditionalApplicationArchiveMarkerBuildItem.class)
                                .forEach(marker -> markers.add(marker.getFile()));
                        System.setProperty(MARKERS, String.join("\n", markers));
                        List<String> resources = new ArrayList<>();
                        context.consumeMulti(NativeImageResourceBuildItem.class)
                                .forEach(item -> resources.addAll(item.getResources()));
                        System.setProperty(NATIVE_RESOURCES, String.join("\n", resources));
                        List<String> watched = new ArrayList<>();
                        context.consumeMulti(HotDeploymentWatchedFileBuildItem.class).stream()
                                .filter(HotDeploymentWatchedFileBuildItem::hasLocation)
                                .forEach(item -> watched.add(item.getLocation()));
                        System.setProperty(WATCHED, String.join("\n", watched));
                        context.produce(new FeatureBuildItem("qwa-marker-probe"));
                    })
                    .consumes(AdditionalApplicationArchiveMarkerBuildItem.class)
                    .consumes(NativeImageResourceBuildItem.class)
                    .consumes(HotDeploymentWatchedFileBuildItem.class)
                    .produces(FeatureBuildItem.class)
                    .build())
            .overrideConfigKey("quarkword.theme.directories", ThemeApp.root("valid"))
            .overrideConfigKey("quarkword.theme.default", "qwa-classic");

    @Inject
    RecordedThemes themes;

    @Test
    void listsJarAndDirectoryThemesInDiscoveryOrder() throws IOException {
        assertThat(themes.all())
                .extracting(RecordedTheme::stylesheet, RecordedTheme::jar)
                .containsExactly(
                        tuple("qwa-block", false),
                        tuple("qwa-child2", false),
                        tuple("qwa-classic", false),
                        tuple("qwa-five", false),
                        tuple("qwa-group/qwa-nested", false),
                        tuple("qwa-group/qwa-nestedblock", false),
                        tuple("qwa-group/qwa-nestedchild", false),
                        tuple("qwa-headers", false),
                        tuple("qwa-hybrid", false),
                        tuple("qwa-jarred", true),
                        tuple("qwa-kid", false),
                        tuple("qwa-noname", false),
                        tuple("qwa-oldblock", false),
                        tuple("qwa-partsonly", false),
                        tuple("qwa-plainjar", true),
                        tuple("qwa-sup", false),
                        tuple("qwa-\u00e9", false));
        assertThat(themes.defaultStylesheet()).isEqualTo("qwa-classic");

        RecordedTheme jarred = find("qwa-jarred");
        assertThat(jarred.location()).isEqualTo("META-INF/quarkword/themes/qwa-jarred");
        assertThat(jarred.files()).containsExactly("assets/jarred.css", "style.css", "templates/index.html");
        assertThat(jarred.sizes()).containsExactly(17L, 66L, 57L);
        assertThat(jarred.rawHeaders()).containsEntry("Name", "QWA Jarred").containsEntry("Version", "1.2");
        assertThat(jarred.blockTheme()).isTrue();
        try (InputStream in = Thread.currentThread()
                .getContextClassLoader()
                .getResourceAsStream("META-INF/quarkword/themes/qwa-jarred/assets/jarred.css")) {
            assertThat(in).isNotNull();
            assertThat(new String(in.readAllBytes(), StandardCharsets.UTF_8)).isEqualTo("body{color:#123}\n");
        }

        RecordedTheme block = find("qwa-block");
        assertThat(block.location()).isEqualTo(ThemeApp.root("valid") + "/qwa-block");
        assertThat(block.screenshot()).contains("screenshot.png");
        assertThat(block.themeJson()).isPresent();
    }

    @Test
    void registersJarFilesForNativeAndWatchesEveryFile() {
        List<String> resources =
                List.of(System.getProperty(NATIVE_RESOURCES, "").split("\n"));
        assertThat(resources)
                .contains(
                        "META-INF/quarkword/themes/qwa-jarred/assets/jarred.css",
                        "META-INF/quarkword/themes/qwa-jarred/style.css",
                        "META-INF/quarkword/themes/qwa-jarred/templates/index.html",
                        "META-INF/quarkword/themes/qwa-plainjar/style.css")
                .noneMatch(path -> path.contains("qwa-block"));
        List<String> watched = List.of(System.getProperty(WATCHED, "").split("\n"));
        assertThat(watched)
                .contains(
                        "META-INF/quarkword/themes/qwa-jarred/style.css",
                        ThemeApp.root("valid") + "/qwa-block/style.css",
                        ThemeApp.root("valid") + "/qwa-block/theme.json");
    }

    @Test
    void aPlainJarIsATheme() {
        assertThat(System.getProperty(MARKERS, "").split("\n")).contains("META-INF/quarkword/themes");
        RecordedTheme plain = find("qwa-plainjar");
        assertThat(plain.files()).containsExactly("style.css", "templates/index.html");
        assertThat(plain.rawHeaders()).containsEntry("Name", "QWA Plain Jar");
        assertThat(plain.blockTheme()).isTrue();
        assertThat(Thread.currentThread()
                        .getContextClassLoader()
                        .getResource("META-INF/quarkword/themes/qwa-plainjar/style.css"))
                .isNotNull();
    }

    private RecordedTheme find(String stylesheet) {
        return themes.all().stream()
                .filter(theme -> theme.stylesheet().equals(stylesheet))
                .findFirst()
                .orElseThrow();
    }
}
