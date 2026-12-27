package org.quarkword.core.deployment.theme;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.arc.Arc;
import io.quarkus.arc.InstanceHandle;
import io.quarkus.test.QuarkusExtensionTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.runtime.EmptyBlockTemplatesView;
import org.quarkword.core.runtime.EmptyGlobalStylesData;
import org.quarkword.core.theme.BlockTemplatesView;
import org.quarkword.core.theme.GlobalStylesData;

/**
 * An application with core alone answers the global styles and block templates read interfaces with core's empty
 * defaults: a site without theme data and without block templates. They are looked up through the container, so the
 * build keeps them although nothing injects them.
 */
class EmptyThemeReadsTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = new QuarkusExtensionTest().withEmptyApplication();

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
    }

    @Test
    void blockTemplatesViewIsCoresEmptyDefault() {
        InstanceHandle<BlockTemplatesView> handle = Arc.container().instance(BlockTemplatesView.class);
        assertThat(handle.isAvailable()).isTrue();
        assertThat(handle.getBean().getBeanClass()).isEqualTo(EmptyBlockTemplatesView.class);
        assertThat(handle.get().templates("wp_template")).isEmpty();
        assertThat(handle.get().template("qw//index", "wp_template")).isEmpty();
    }
}
