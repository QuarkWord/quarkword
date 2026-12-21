package org.quarkword.restwp.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;

import io.agroal.api.AgroalDataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.UserId;
import org.quarkword.restwp.runtime.RestWpConfig;

/**
 * The module declares its keys to core, which refuses every {@code quarkword.*} key no module declared; core's
 * synthetic theme keys set what the theme declares, which the themes routes and the editor settings answer.
 */
class ConfigDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = RestApp.network(ConfigDbTest.class)
            .overrideRuntimeConfigKey("quarkword.rest-wp-v2.path", "/api")
            .overrideRuntimeConfigKey("quarkword.rest-wp-v2.cors.origins", "https://a.test,https://b.test")
            .overrideRuntimeConfigKey("quarkword.theme.synthetic.align-wide", "false")
            .overrideRuntimeConfigKey("quarkword.theme.synthetic.title-tag", "true")
            .overrideRuntimeConfigKey("quarkword.theme.synthetic.post-formats", "aside,video")
            .overrideRuntimeConfigKey("quarkword.theme.synthetic.disable-custom-colors", "true")
            .overrideRuntimeConfigKey("quarkword.theme.synthetic.editor-styles", "true")
            .overrideRuntimeConfigKey("quarkword.theme.synthetic.post-thumbnails", "true")
            .overrideRuntimeConfigKey("quarkword.theme.synthetic.responsive-embeds", "true")
            .overrideRuntimeConfigKey("quarkword.theme.synthetic.stylesheet", "qwclassic")
            .overrideRuntimeConfigKey("quarkword.rest-wp-v2.editor.autosave-interval", "90")
            .overrideRuntimeConfigKey("quarkword.rest-wp-v2.editor.local-autosave-interval", "20")
            .overrideRuntimeConfigKey(
                    "quarkword.rest-wp-v2.editor.dashboard-url", "https://admin.example.test/wp-admin");

    @Inject
    RestWpConfig config;

    @Test
    void theDeclaredKeysAreAcceptedAndRead() {
        assertThat(config.path()).isEqualTo("/api");
        assertThat(config.cors().origins()).contains(List.of("https://a.test", "https://b.test"));
    }

    @Test
    void configuredSupports() {
        // a feature left off, the ones turned on, the formats after standard, and html5 not declared (false)
        long editor = TestData.memberOfMain(Jdbc.dataSource(), "editor").value();
        Http.as("test-" + editor)
                .get("/api/wp/v2/themes?status=active&_fields=theme_supports")
                .then()
                .statusCode(200)
                .body(equalTo("[{\"theme_supports\":{\"align-wide\":false,\"automatic-feed-links\":false,"
                        + "\"block-templates\":false,\"block-template-parts\":false,\"custom-background\":false,"
                        + "\"custom-header\":false,\"custom-logo\":false,"
                        + "\"customize-selective-refresh-widgets\":false,\"dark-editor-style\":false,"
                        + "\"disable-custom-colors\":true,\"disable-custom-font-sizes\":false,"
                        + "\"disable-custom-gradients\":false,\"disable-layout-styles\":false,"
                        + "\"editor-color-palette\":false,\"editor-font-sizes\":false,"
                        + "\"editor-gradient-presets\":false,\"editor-spacing-sizes\":false,\"editor-styles\":true,"
                        + "\"html5\":false,\"formats\":[\"standard\",\"aside\",\"video\"],\"post-thumbnails\":true,"
                        + "\"responsive-embeds\":true,\"title-tag\":true,\"wp-block-styles\":false}}]"));
    }

    @Test
    void theRecordFollowsTheConfiguredStylesheet() {
        // another synthetic stylesheet names the record, its directories, its link and the index's active theme link
        long editor = TestData.memberOfMain(Jdbc.dataSource(), "editor").value();
        Http.as("test-" + editor)
                .get("/api/wp/v2/themes?status=active&_fields=stylesheet,template,stylesheet_uri,template_uri,_links")
                .then()
                .statusCode(200)
                .body("[0].stylesheet", equalTo("qwclassic"))
                .body("[0].template", equalTo("qwclassic"))
                .body("[0].stylesheet_uri", equalTo("http://localhost/wp-content/themes/qwclassic"))
                .body("[0].template_uri", equalTo("http://localhost/wp-content/themes/qwclassic"))
                .body("[0]._links.self[0].href", equalTo("http://localhost/api/wp/v2/themes/qwclassic"))
                .body("[0]._links.self[0].targetHints.allow", equalTo(List.of("GET")));
        Http.as("test-" + editor)
                .get("/api/wp/v2/themes/qwclassic")
                .then()
                .statusCode(200)
                .body("stylesheet", equalTo("qwclassic"))
                .body("status", equalTo("active"));
        // the default name is no theme here: for the editor an inactive one, refused
        Http.as("test-" + editor)
                .get("/api/wp/v2/themes/quarkword")
                .then()
                .statusCode(403)
                .body("code", equalTo("rest_cannot_view_themes"));
        Http.as("test-" + editor)
                .get("/api/")
                .then()
                .statusCode(200)
                .body("_links.'wp:active-theme'[0].href", equalTo("http://localhost/api/wp/v2/themes/qwclassic"));
    }

    @Test
    void configuredEditorSettings() {
        // the intervals and the dashboard URL (given without its trailing slash) reach the editor's settings
        AgroalDataSource data = Jdbc.dataSource();
        long editor = TestData.memberOfMain(data, "editor").value();
        PostId post = TestData.post(data, TestData.MAIN, UserId.of(editor), "post", "publish");
        Http.as("test-" + editor)
                .get("/api/quarkword/v1/editor/post/" + post.value())
                .then()
                .statusCode(200)
                .body("settings.autosaveInterval", equalTo(90))
                .body("settings.localAutosaveInterval", equalTo(20))
                .body("settings.__experimentalDashboardLink", equalTo("https://admin.example.test/wp-admin/"))
                // the configured theme: no wide alignment, formats beyond standard
                .body("settings.alignWide", equalTo(false))
                .body("settings.disablePostFormats", equalTo(false))
                // a declared disable feature turns the recorded false on; the undeclared ones stay recorded
                .body("settings.disableCustomColors", equalTo(true))
                .body("settings.disableCustomFontSizes", equalTo(false))
                .body("settings.disableCustomGradients", equalTo(false))
                .body("settings.disableLayoutStyles", equalTo(false));
    }
}
