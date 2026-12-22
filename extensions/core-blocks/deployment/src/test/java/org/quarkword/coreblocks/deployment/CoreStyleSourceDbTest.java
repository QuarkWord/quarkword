package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.arc.All;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.StyleSource;
import org.quarkword.blocksrender.StyleSource.RegisteredStyle;
import org.quarkword.coreblocks.runtime.ClasspathCoreAssetData;
import org.quarkword.coreblocks.runtime.CoreStyleRegistry;

/**
 * WordPress 7.1.3's registrations of the style handles QuarkWord knows, for a block theme and a classic theme: each
 * handle's {@code src} (a core block's stylesheet under the site's URL, the others from the site's root, none for a
 * handle registered without a file), its dependencies and its version ({@code ver} false prints WordPress's
 * version). The expected values are {@code wp_styles()->registered} as WordPress held it on a page of
 * {@code http://example.org}, in {@code core-style-registrations-7.1.3.json}. No core stylesheet is ever inlined.
 */
class CoreStyleSourceDbTest {

    static final String SITE = "http://example.org";
    static final String RESOURCE = "core-style-registrations-7.1.3.json";

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            jar -> jar.addAsResource("org/quarkword/coreblocks/deployment/" + RESOURCE), CoreStyleSourceDbTest.class);

    @Inject
    ClasspathCoreAssetData data;

    @Inject
    @All
    List<StyleSource> sources;

    @Test
    void eachRecordedRegistration() throws IOException {
        JsonNode recorded = recorded();
        String defaultVersion = recorded.get("default_version").asText();
        for (boolean blockTheme : new boolean[] {true, false}) {
            JsonNode kind = recorded.get(blockTheme ? "blockTheme" : "classicTheme");
            CoreStyleRegistry registry = new CoreStyleRegistry(data, () -> blockTheme);
            List<String> handles = new ArrayList<>();
            for (Iterator<Map.Entry<String, JsonNode>> it = kind.fields(); it.hasNext(); ) {
                Map.Entry<String, JsonNode> entry = it.next();
                String handle = entry.getKey();
                JsonNode wp = entry.getValue();
                handles.add(handle);
                List<String> deps = new ArrayList<>();
                wp.get("deps").forEach(dep -> deps.add(dep.asText()));
                RegisteredStyle expected = new RegisteredStyle(
                        handle,
                        wp.get("src").isTextual() ? Optional.of(wp.get("src").asText()) : Optional.empty(),
                        deps,
                        Optional.of(wp.get("ver").isTextual() ? wp.get("ver").asText() : defaultVersion),
                        "all",
                        Optional.empty());
                assertThat(registry.style(handle, SITE))
                        .as("%s (block theme %s)", handle, blockTheme)
                        .contains(expected);
                assertThat(registry.dependencies(handle)).as(handle).isEqualTo(deps);
            }
            assertThat(registry.handles().keySet()).containsExactlyInAnyOrderElementsOf(handles);
            assertThat(registry.style("qw-unknown", SITE)).isEmpty();
            assertThat(registry.style("wp-block-paragraph-theme", SITE).isPresent())
                    .isEqualTo(blockTheme);
        }
    }

    @Test
    void theRegistryIsTheApplicationsStyleSource() {
        assertThat(sources).hasAtLeastOneElementOfType(CoreStyleRegistry.class);
        StyleSource core = sources.stream()
                .filter(CoreStyleRegistry.class::isInstance)
                .findFirst()
                .orElseThrow();
        // the site URL the caller gives, its scheme included
        assertThat(core.style("wp-block-heading", "https://example.org").flatMap(RegisteredStyle::src))
                .contains("https://example.org/wp-includes/blocks/heading/style.min.css");
        assertThat(core.style("wp-block-library", "https://example.org").flatMap(RegisteredStyle::src))
                .contains("/wp-includes/css/dist/block-library/common.min.css");
    }

    private JsonNode recorded() throws IOException {
        try (InputStream in = getClass().getResourceAsStream(RESOURCE)) {
            assertThat(in).as(RESOURCE).isNotNull();
            return new ObjectMapper().readTree(in);
        }
    }
}
