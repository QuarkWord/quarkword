package org.quarkword.core.deployment.theme;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.arc.Arc;
import io.quarkus.arc.InstanceHandle;
import io.quarkus.test.QuarkusExtensionTest;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.runtime.EmptyBlockTemplatesView;
import org.quarkword.core.runtime.EmptyEditorThemeAssets;
import org.quarkword.core.runtime.EmptyGlobalStylesData;
import org.quarkword.core.theme.BlockTemplatesView;
import org.quarkword.core.theme.BlockTemplatesView.TemplateQuery;
import org.quarkword.core.theme.BlockTemplatesView.TemplateRevision;
import org.quarkword.core.theme.EditorThemeAssets;
import org.quarkword.core.theme.GlobalStylesData;

/**
 * An application with core alone answers the global styles, block templates and editor theme assets read interfaces
 * with core's empty defaults: a site without theme data, without block templates and without editor styles. They are
 * looked up through the container, so the build keeps them although nothing injects them.
 */
class EmptyThemeReadsTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = new QuarkusExtensionTest().withEmptyApplication();

    private static final TemplateRevision REVISION =
            new TemplateRevision(2, Optional.empty(), "Title", "", "<!-- wp:paragraph /-->", Instant.EPOCH);

    @Test
    void globalStylesDataIsCoresEmptyDefault() {
        InstanceHandle<GlobalStylesData> handle = Arc.container().instance(GlobalStylesData.class);
        assertThat(handle.isAvailable()).isTrue();
        assertThat(handle.getBean().getBeanClass()).isEqualTo(EmptyGlobalStylesData.class);
        GlobalStylesData data = handle.get();
        assertThat(data.themeStyles().settings().toString()).isEqualTo("{}");
        assertThat(data.themeStyles().styles().toString()).isEqualTo("{}");
        assertThat(data.styleVariations()).isEmpty();
        assertThat(data.userPostId()).isEmpty();
        assertThat(data.userStyles("{\"version\":3,\"isGlobalStylesUserThemeJSON\":true}")
                        .settings()
                        .toString())
                .isEqualTo("{}");
        assertThat(data.globalSettings().toString()).isEqualTo("{}");
        assertThat(data.resolved()).isFalse();
        ObjectNode file = JsonNodeFactory.instance.objectNode();
        file.putObject("styles")
                .putObject("background")
                .putObject("backgroundImage")
                .put("url", "file:./a.png");
        assertThat(data.themeFileLinks(file, "http://example.org")).isEmpty();
        assertThat(data.editorGlobalStyles("http://example.org")).isEmpty();
        assertThat(data.editorDuotone()).isEqualTo(new GlobalStylesData.EditorDuotone("", ""));
        assertThat(data.iframeFontElements("http://example.org")).isEqualTo(new GlobalStylesData.FontElements("", ""));
        assertThatNullPointerException().isThrownBy(() -> data.themeFileLinks(null, "http://example.org"));
        assertThatNullPointerException().isThrownBy(() -> data.themeFileLinks(file, null));
        assertThatNullPointerException().isThrownBy(() -> data.editorGlobalStyles(null));
        assertThatNullPointerException().isThrownBy(() -> data.iframeFontElements(null));
    }

    @Test
    void editorThemeAssetsAreCoresEmptyDefault() {
        InstanceHandle<EditorThemeAssets> handle = Arc.container().instance(EditorThemeAssets.class);
        assertThat(handle.isAvailable()).isTrue();
        assertThat(handle.getBean().getBeanClass()).isEqualTo(EmptyEditorThemeAssets.class);
        EditorThemeAssets assets = handle.get();
        assertThat(assets.editorStyles("http://example.org")).isEmpty();
        assertThatNullPointerException().isThrownBy(() -> assets.editorStyles(null));
        assertThat(assets.iframeStyles("http://example.org")).isEmpty();
        assertThatNullPointerException().isThrownBy(() -> assets.iframeStyles(null));
        assertThat(assets.declaredBlockStyles()).isEmpty();
    }

    @Test
    void blockTemplatesViewIsCoresEmptyDefault() {
        InstanceHandle<BlockTemplatesView> handle = Arc.container().instance(BlockTemplatesView.class);
        assertThat(handle.isAvailable()).isTrue();
        assertThat(handle.getBean().getBeanClass()).isEqualTo(EmptyBlockTemplatesView.class);
        BlockTemplatesView view = handle.get();
        for (String type : List.of(BlockTemplatesView.TEMPLATE, BlockTemplatesView.PART)) {
            assertThat(view.templates(type, TemplateQuery.none())).isEmpty();
            assertThat(view.templates(type, new TemplateQuery(Optional.of(PostId.of(1)), Optional.of("header"), null)))
                    .isEmpty();
            assertThat(view.templates(type, new TemplateQuery(null, null, null, true)))
                    .isEmpty();
            assertThat(view.template("qw//index", type, false)).isEmpty();
            assertThat(view.template("qw//index", type, true)).isEmpty();
            assertThat(view.fromPost(PostId.of(1), type)).isEmpty();
            assertThat(view.fromRevision(PostId.of(1), type, REVISION)).isEmpty();
        }
        assertThat(view.lookup("single-post-hello-world", false, Optional.empty()))
                .isEmpty();
        assertThat(view.lookup("x", true, Optional.of("taxonomy"))).isEmpty();
        assertThatNullPointerException().isThrownBy(() -> view.templates(null, TemplateQuery.none()));
        assertThatNullPointerException().isThrownBy(() -> view.template(null, BlockTemplatesView.TEMPLATE, false));
        assertThatNullPointerException().isThrownBy(() -> view.lookup(null, false, Optional.empty()));
        assertThatNullPointerException().isThrownBy(() -> view.fromPost(PostId.of(1), null));
        assertThatNullPointerException()
                .isThrownBy(() -> view.fromRevision(null, BlockTemplatesView.TEMPLATE, REVISION));
        assertThatNullPointerException().isThrownBy(() -> view.fromRevision(PostId.of(1), null, REVISION));
        assertThatNullPointerException()
                .isThrownBy(() -> view.fromRevision(PostId.of(1), BlockTemplatesView.TEMPLATE, null));
        assertThatNullPointerException().isThrownBy(() -> new TemplateRevision(2, null, "t", "e", "c", Instant.EPOCH));
    }
}
