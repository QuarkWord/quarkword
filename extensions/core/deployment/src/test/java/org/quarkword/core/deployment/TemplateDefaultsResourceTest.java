package org.quarkword.core.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.deployment.builditem.nativeimage.NativeImageResourceBuildItem;
import org.junit.jupiter.api.Test;

/** The default template types file is kept in a native image, under the name core reads it by. */
class TemplateDefaultsResourceTest {

    @Test
    void theDefaultTemplateTypesFileIsANativeResource() {
        NativeImageResourceBuildItem item = new CoreProcessor().templateDefaults();
        assertThat(item.getResources()).containsExactly("org/quarkword/core/theme/template-defaults.json");
        for (String resource : item.getResources()) {
            assertThat(getClass().getClassLoader().getResource(resource)).isNotNull();
        }
    }
}
