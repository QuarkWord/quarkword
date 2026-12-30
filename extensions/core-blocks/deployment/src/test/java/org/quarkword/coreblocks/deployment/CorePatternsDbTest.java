package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockPattern;
import org.quarkword.blocks.BlockPatternCategory;
import org.quarkword.blocks.BlockPatternCategoryRegistry;
import org.quarkword.blocks.BlockPatternProvider;
import org.quarkword.blocks.BlockPatternRegistry;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeProvider;
import org.quarkword.blocks.HeaderList;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.core.theme.Themes;
import org.quarkword.testing.wpcoreblocks.CoreAssets;

/**
 * WordPress's core patterns and core pattern categories from the core data, on both databases: the eleven core
 * patterns first in the registry (a provider bean's pattern after them), each with the source {@code core}; none while
 * the theme does not support {@code core-block-patterns}, the categories staying; the categories with WordPress's labels
 * and descriptions; a pattern block naming a core pattern renders it; and the block-hooks pass runs once over a core
 * pattern's markup, as in WordPress (its php run, with the same two hooked types).
 */
class CorePatternsDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            CorePatternsDbTest.class,
            CoreRenders.class,
            Plugin.class,
            Supports.class,
            Hooked.class,
            RendererA.class,
            RendererB.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class);

    /** The core pattern names, in WordPress's order. */
    static final List<String> CORE = List.of(
            "core/query-standard-posts",
            "core/query-medium-posts",
            "core/query-small-posts",
            "core/query-grid-posts",
            "core/query-large-title-posts",
            "core/query-offset-posts",
            "core/navigation-overlay",
            "core/navigation-overlay-black-bg",
            "core/navigation-overlay-accent-bg",
            "core/navigation-overlay-centered",
            "core/navigation-overlay-centered-with-extras");

    /** A plugin's pattern, registered on {@code init}. */
    @ApplicationScoped
    public static class Plugin implements BlockPatternProvider {
        @Override
        public List<BlockPattern> patterns() {
            return List.of(BlockPattern.builder("qw-test/extra", "Extra", "<p>extra</p>")
                    .build());
        }
    }

    /**
     * The active theme's supports, with {@code core-block-patterns} removed while {@link #corePatterns(boolean)} says
     * so, as {@code remove_theme_support} at {@code after_setup_theme} removes it.
     */
    @ApplicationScoped
    public static class Supports implements ThemeSupports {

        private final AtomicBoolean corePatterns = new AtomicBoolean(true);

        @Inject
        Themes themes;

        /** Whether the active theme supports {@code core-block-patterns}. */
        public void corePatterns(boolean supported) {
            corePatterns.set(supported);
        }

        @Override
        public boolean has(String feature) {
            if (feature.equals("core-block-patterns") && !corePatterns.get()) {
                return false;
            }
            return themes.active().supports().has(feature);
        }

        @Override
        public boolean has(String feature, String argument) {
            return themes.active().supports().has(feature, argument);
        }

        @Override
        public Optional<JsonNode> support(String feature, String key) {
            return themes.active().supports().get(feature, key);
        }

        @Override
        public OptionalInt contentWidth() {
            return themes.active().contentWidth();
        }

        @Override
        public String stylesheet() {
            return themes.active().stylesheet();
        }

        @Override
        public boolean blockTheme() {
            return themes.active().blockTheme();
        }
    }

    /** {@code qw/a} hooked after {@code core/query}, and {@code qw/b} hooked after {@code qw/a}. */
    @ApplicationScoped
    public static class Hooked implements BlockTypeProvider {
        @Override
        public List<BlockType> blockTypes() {
            ObjectMapper json = new ObjectMapper();
            ObjectNode afterQuery = json.createObjectNode().put("core/query", "after");
            ObjectNode afterA = json.createObjectNode().put("qw/a", "after");
            return List.of(
                    BlockType.builder("qw/a").blockHooks(afterQuery).build(),
                    BlockType.builder("qw/b").blockHooks(afterA).build());
        }
    }

    /** Writes {@code <i>a</i>}. */
    @ApplicationScoped
    public static class RendererA implements BlockRenderer {
        @Override
        public String blockName() {
            return "qw/a";
        }

        @Override
        public String render(BlockRenderContext context) {
            return "<i>a</i>";
        }
    }

    /** Writes {@code <i>b</i>}. */
    @ApplicationScoped
    public static class RendererB implements BlockRenderer {
        @Override
        public String blockName() {
            return "qw/b";
        }

        @Override
        public String render(BlockRenderContext context) {
            return "<i>b</i>";
        }
    }

    @Inject
    BlockPatternRegistry patterns;

    @Inject
    BlockPatternCategoryRegistry categories;

    @Inject
    BlockRendering rendering;

    @Inject
    Supports supports;

    @Inject
    PostFixtures fixtures;

    @AfterEach
    void cleanUp() throws Exception {
        supports.corePatterns(true);
        fixtures.cleanUp();
    }

    @Test
    void theCorePatternsComeFirst() {
        List<String> names = new ArrayList<>(CORE);
        names.add("qw-test/extra");
        assertThat(patterns.all().stream().map(BlockPattern::name)).containsExactlyElementsOf(names);
        JsonNode data = CoreAssets.json("data/core-patterns.json");
        for (int i = 0; i < CORE.size(); i++) {
            BlockPattern pattern = patterns.all().get(i);
            assertThat(pattern.source()).as(pattern.name()).contains("core");
            assertThat(pattern.title())
                    .as(pattern.name())
                    .isEqualTo(data.get(i).path("title").asText());
            assertThat(pattern.categories())
                    .as(pattern.name())
                    .contains(HeaderList.of(List.of(i < 6 ? "query" : "navigation")));
            assertThat(pattern.blockTypes())
                    .as(pattern.name())
                    .contains(HeaderList.of(List.of(i < 6 ? "core/query" : "core/template-part/navigation-overlay")));
            assertThat(pattern.description()).isEmpty();
            assertThat(patterns.find(pattern.name())).containsSame(pattern);
        }
    }

    @Test
    void noCorePatternsWithoutTheSupport() {
        supports.corePatterns(false);
        assertThat(patterns.all().stream().map(BlockPattern::name)).containsExactly("qw-test/extra");
        assertThat(patterns.find("core/query-standard-posts")).isEmpty();
        assertThat(categories.all()).hasSize(21);
        assertThat(CoreRenders.doBlocks(
                                rendering,
                                "<!-- wp:pattern {\"slug\":\"core/query-standard-posts\"} /-->",
                                Optional.empty())
                        .html())
                .isEmpty();
    }

    @Test
    void theCategoriesCarryWordPresssLabelsAndDescriptions() {
        List<BlockPatternCategory> all = categories.all();
        JsonNode data = CoreAssets.json("data/core-pattern-categories.json");
        assertThat(all).hasSize(21);
        for (int i = 0; i < all.size(); i++) {
            BlockPatternCategory category = all.get(i);
            assertThat(category.name()).isEqualTo(data.get(i).path("name").asText());
            assertThat(category.label()).contains(data.get(i).path("label").asText());
            assertThat(category.description())
                    .contains(data.get(i).path("description").asText());
        }
        assertThat(all.get(4).name()).isEqualTo("query");
        assertThat(all.get(4).label()).contains("Posts");
        assertThat(all.get(17).name()).isEqualTo("posts");
        assertThat(all.get(17).label()).contains("Posts");
    }

    @Test
    void aPatternBlockRendersACorePattern() throws Exception {
        fixtures.create(PostFixtures.post("The latest post", "<!-- wp:paragraph --><p>Body</p><!-- /wp:paragraph -->"));
        CoreRenders.Rendered rendered = CoreRenders.doBlocks(
                rendering, "<!-- wp:pattern {\"slug\":\"core/query-standard-posts\"} /-->", Optional.empty());
        assertThat(rendered.html().strip())
                .startsWith("<div class=\"wp-block-query")
                .contains("The latest post");
        assertThat(rendered.styles()).contains("wp-block-pattern");
    }

    /** php: the hooked type after the query once, the type hooked after it never (one pass, as WordPress reads it). */
    @Test
    void theBlockHooksPassRunsOnce() {
        String content = CoreRenders.inRequest(scope -> patterns.find("core/query-standard-posts")
                        .map(BlockPattern::content)
                        .orElse(""))
                .html();
        assertThat(count(content, "<!-- wp:qw/a /-->")).isEqualTo(1);
        assertThat(count(content, "<!-- wp:qw/b /-->")).isZero();
        assertThat(count(content, "ignoredHookedBlocks")).isEqualTo(1);
        String html = CoreRenders.doBlocks(
                        rendering, "<!-- wp:pattern {\"slug\":\"core/query-standard-posts\"} /-->", Optional.empty())
                .html();
        assertThat(count(html, "<i>a</i>")).isEqualTo(1);
        assertThat(count(html, "<i>b</i>")).isZero();
    }

    private static int count(String text, String part) {
        int count = 0;
        for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + part.length())) {
            count++;
        }
        return count;
    }
}
