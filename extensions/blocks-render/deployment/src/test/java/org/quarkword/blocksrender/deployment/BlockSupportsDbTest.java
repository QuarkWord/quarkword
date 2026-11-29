package org.quarkword.blocksrender.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.arc.All;
import io.quarkus.arc.Arc;
import io.quarkus.arc.InstanceHandle;
import io.quarkus.arc.ManagedContext;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeProvider;
import org.quarkword.blocks.BlockTypeRegistry;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.runtime.ClassicGlobalSettings;
import org.quarkword.blocksrender.runtime.ScopeAccess;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.blocksrender.supports.RegisteredBlockStyles;
import org.quarkword.blocksrender.supports.WrapperSupport;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.Filters;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
import org.quarkword.lib.wpstyleengine.StyleEngine;
import org.quarkword.lib.wpstyleengine.StylesheetOptions;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.security.SystemIdentity;
import org.quarkword.testing.wpcoreblocks.CoreBlockFixtures;
import org.quarkword.testing.wpcoreblocks.TestHeadingRenderer;

/**
 * The block supports wired by CDI on a database, with the posts module and WordPress's core block types (the
 * {@code testing/wp-core-blocks} fixtures): the application boots, the default beans answer, and the request scope's
 * slots are one per request. Each block-supports task appends its own section: a post stored through the posts API
 * and rendered through the content chain inside a request, one post per request and two posts in one request.
 */
class BlockSupportsDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = BlocksRenderApp.with(
            BlockSupportsDbTest.class,
            CoreTypes.class,
            HeadingRenderer.class,
            WrapperTypes.class,
            WrapperRenderer.class,
            SlotRenderer.class,
            SlotSupport.class,
            SwitchedSettings.class,
            AllTypes.class,
            AllRenderer.class);

    /** WordPress's core block types of {@code testing/wp-core-blocks}, as a bean of this application. */
    @ApplicationScoped
    public static class CoreTypes extends CoreBlockFixtures {}

    /** The test renderer of {@code core/heading}, as a bean of this application. */
    @ApplicationScoped
    public static class HeadingRenderer extends TestHeadingRenderer {}

    @Inject
    BlockTypeRegistry registry;

    @Inject
    RegisteredBlockStyles blockStyles;

    @Inject
    GlobalSettings settings;

    @Inject
    RenderScope scope;

    @Inject
    Posts posts;

    // Task 1: the skeleton

    @Test
    void skeleton() throws Exception {
        assertThat(posts).isNotNull();
        for (String name : CoreBlockFixtures.NAMES) {
            assertThat(registry.find(name)).as(name).isPresent();
        }
        assertThat(registry.find("core/group")
                        .orElseThrow()
                        .supports()
                        .path("layout")
                        .isObject())
                .isTrue();
        // the default RegisteredBlockStyles answers from the registered types' block.json styles
        assertThat(blockStyles.has("core/quote", "plain")).isTrue();
        assertThat(blockStyles.has("core/image", "rounded")).isTrue();
        assertThat(blockStyles.has("core/button", "outline")).isTrue();
        assertThat(blockStyles.has("core/button", "plain")).isFalse();
        assertThat(blockStyles.has("core/paragraph", "default")).isFalse();
        assertThat(blockStyles.has("core/nope", "default")).isFalse();
        assertThat(settings.themeHasThemeJson()).isFalse();

        // one slot instance per request, found through the injected proxy and the scope access alike
        List<StringBuilder> slots = new ArrayList<>();
        inRequest(() -> {
            StringBuilder held = scope.slot(StringBuilder.class, () -> new StringBuilder("first"));
            assertThat(scope.slot(StringBuilder.class, StringBuilder::new)).isSameAs(held);
            assertThat(ScopeAccess.current().slot(StringBuilder.class, StringBuilder::new))
                    .isSameAs(held);
            slots.add(held);
            return null;
        });
        inRequest(() -> {
            StringBuilder held = scope.slot(StringBuilder.class, () -> new StringBuilder("second"));
            assertThat(held.toString()).isEqualTo("second");
            slots.add(held);
            return null;
        });
        assertThat(slots.get(0)).isNotSameAs(slots.get(1));
    }

    // Task 2: the wrapper path of a stored dynamic block

    /**
     * Two dynamic types with the wrapper-only supports, rendered through the injected {@link BlockWrapper}: {@code it/wrap}
     * and {@code it/slot}, which only the third-party {@link SlotSupport} decorates.
     */
    @ApplicationScoped
    public static class WrapperTypes implements BlockTypeProvider {
        @Override
        public List<BlockType> blockTypes() {
            String supports =
                    "{\"align\":true,\"anchor\":true,\"ariaLabel\":true,\"shadow\":true,\"color\":{\"text\":true,\"background\":true},\"spacing\":{\"padding\":true}}";
            return List.of(
                    BlockType.builder("it/wrap")
                            .apiVersion(3)
                            .supports(json(supports))
                            .build(),
                    BlockType.builder("it/slot")
                            .apiVersion(3)
                            .supports(json(supports))
                            .build());
        }
    }

    /**
     * A third-party wrapper support between custom-classname (1000) and generated-classname (900): its class lands
     * between the {@code className} attribute and the generated class. It decorates only {@code it/slot}.
     */
    @ApplicationScoped
    @Priority(950)
    public static class SlotSupport implements WrapperSupport {
        @Override
        public String name() {
            return "third-party";
        }

        @Override
        public Map<String, String> apply(BlockType type, ObjectNode preparedAttributes) {
            return "it/slot".equals(type.name()) ? Map.of("class", "third-party") : Map.of();
        }
    }

    @ApplicationScoped
    public static class SlotRenderer extends WrapperRenderer {
        @Override
        public String blockName() {
            return "it/slot";
        }
    }

    @ApplicationScoped
    public static class WrapperRenderer implements BlockRenderer {
        @Inject
        BlockWrapper wrapper;

        @Override
        public String blockName() {
            return "it/wrap";
        }

        @Override
        public String render(BlockRenderContext context) {
            return "<div " + wrapper.attributes(Map.of("data-x", "1")) + ">" + context.content() + "</div>";
        }
    }

    @Inject
    @All
    List<InstanceHandle<ContentFilter>> contentFilters;

    @Inject
    @All
    List<InstanceHandle<WrapperSupport>> wrapperSupports;

    @Inject
    BlockWrapper blockWrapper;

    /**
     * A post holding a dynamic block is stored through the posts API and rendered through the content chain inside a
     * request: the wrapper carries the align, class, generated class, id, aria-label and shadow of its own block and
     * the renderer's extras, as WordPress 7.1.3 gives them for the same attributes on reader D's {@code qw/dyn} probe
     * (recorded through the parity driver's supports_render, with the generated class of this type). A second post in
     * the same request renders on its own; outside a block render the wrapper is empty. A third-party wrapper support
     * at priority 950 is ordered between custom-classname and generated-classname.
     */
    @Test
    void wrapperOfAStoredDynamicBlock() throws Exception {
        assertThat(Filters.ordered(wrapperSupports).stream().map(WrapperSupport::name))
                .containsExactly(
                        "align",
                        "custom-classname",
                        "third-party",
                        "generated-classname",
                        "colors",
                        "typography",
                        "border",
                        "spacing",
                        "dimensions",
                        "shadow",
                        "aria-label",
                        "anchor");
        PostSnapshot first = asSystem(() -> posts.create(PostChanges.builder()
                .type("post")
                .status("publish")
                .title("Wrapped")
                .content(
                        "<!-- wp:it/wrap {\"align\":\"wide\",\"anchor\":\"a\",\"className\":\"c\",\"ariaLabel\":\"L\",\"style\":{\"shadow\":\"var:preset|shadow|natural\"}} /-->")
                .build()));
        PostSnapshot second = asSystem(() -> posts.create(PostChanges.builder()
                .type("post")
                .status("publish")
                .title("Wrapped twice")
                .content(
                        "<!-- wp:it/wrap {\"anchor\":\"b\"} /--><!-- wp:it/wrap {\"align\":\"\",\"style\":{\"shadow\":\"2px 2px red\"}} /-->")
                .build()));
        // the stored content is the markup as given, and the type and its renderer are registered
        assertThat(first.content()).startsWith("<!-- wp:it/wrap ");
        assertThat(registry.find("it/wrap")).isPresent();
        assertThat(registry.isDynamic("it/wrap")).isTrue();
        List<ContentFilter> chain = Filters.ordered(contentFilters);
        String expectedFirst =
                "<div style=\"box-shadow:var(--wp--preset--shadow--natural)\" class=\"alignwide c wp-block-it-wrap\" id=\"a\" aria-label=\"L\" data-x=\"1\"></div>";
        String expectedSecond = "<div class=\"wp-block-it-wrap\" id=\"b\" data-x=\"1\"></div>"
                + "<div style=\"box-shadow:2px 2px red\" class=\"align wp-block-it-wrap\" data-x=\"1\"></div>";
        // one post per request
        assertThat(inRequest(() -> renderPost(chain, first))).isEqualTo(expectedFirst);
        // two posts in one request, then the wrapper outside any block render
        String[] both = inRequest(() -> new String[] {
            renderPost(chain, first),
            renderPost(chain, second),
            blockWrapper.attributes(),
            blockWrapper.attributes(Map.of("id", "i"))
        });
        assertThat(both).containsExactly(expectedFirst, expectedSecond, "", "id=\"i\"");
        // the third-party class sits between the className attribute and the generated class
        PostSnapshot slotted = asSystem(() -> posts.create(PostChanges.builder()
                .type("post")
                .status("publish")
                .title("Slotted")
                .content("<!-- wp:it/slot {\"align\":\"wide\",\"className\":\"c\"} /-->")
                .build()));
        assertThat(inRequest(() -> renderPost(chain, slotted)))
                .isEqualTo("<div class=\"alignwide c third-party wp-block-it-slot\" data-x=\"1\"></div>");
    }

    private static String renderPost(List<ContentFilter> chain, PostSnapshot post) {
        RenderPost rendered = post.renderPost();
        RenderContext context = new RenderContext() {
            @Override
            public SiteId site() {
                return SiteId.of(1);
            }

            @Override
            public Optional<RenderPost> post() {
                return Optional.of(rendered);
            }
        };
        return Filters.apply(chain, post.content(), (filter, value) -> filter.apply(value, context));
    }

    /** Runs {@code work} on the main site as the system identity, inside a site scope of its own. */
    private static <T> T asSystem(Callable<T> work) throws Exception {
        SiteScope siteScope = Arc.container().instance(SiteScope.class).get();
        return siteScope.call(SiteId.of(1), () -> {
            Arc.container()
                    .instance(CurrentIdentityAssociation.class)
                    .get()
                    .setIdentity(
                            Arc.container().instance(SystemIdentity.class).get().identity());
            return work.call();
        });
    }

    private static ObjectNode json(String text) {
        try {
            return (ObjectNode) new ObjectMapper().readTree(text);
        } catch (Exception e) {
            throw new IllegalArgumentException(e);
        }
    }

    // Task 3: fluid typography and the inline note markers on stored posts

    /**
     * The application's global settings for this test class: WordPress's classic stub, or, while {@link #theme}
     * holds one, the {@code wp_get_global_settings()}/{@code wp_get_global_styles()} dump of a reader theme (the test
     * resource {@code /supports-themes/<theme>.json}, a copy of the runtime module's fixture of the same name, refreshed
     * together with it). It replaces the module's default bean.
     */
    @ApplicationScoped
    public static class SwitchedSettings implements GlobalSettings {
        static volatile JsonNode theme;
        private final ClassicGlobalSettings classic = new ClassicGlobalSettings();

        @Override
        public JsonNode settings() {
            JsonNode t = theme;
            return t == null ? classic.settings() : t.path("settings").deepCopy();
        }

        @Override
        public JsonNode styles() {
            JsonNode t = theme;
            return t == null ? classic.styles() : t.path("styles").deepCopy();
        }

        @Override
        public boolean themeHasThemeJson() {
            JsonNode t = theme;
            return t == null
                    ? classic.themeHasThemeJson()
                    : t.path("hasThemeJson").asBoolean();
        }

        static JsonNode load(String name) {
            String resource = "supports-themes/" + name + ".json";
            // the application archive holds classes only; the module's test resources are on the test class path
            InputStream found = BlockSupportsDbTest.class.getClassLoader().getResourceAsStream(resource);
            if (found == null) {
                found = ClassLoader.getSystemClassLoader().getResourceAsStream(resource);
            }
            try (InputStream in = found) {
                if (in == null) {
                    throw new IllegalStateException("missing test resource " + resource);
                }
                return new ObjectMapper().readTree(in);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    /**
     * A paragraph with a custom font size stored through the posts API and rendered through the content chain: on the
     * classic stub the size stays (BS-G13), on theme {@code block} (fluid on, wide size 1200px) the first matching
     * declaration becomes WordPress's clamp() (BS-G137); a note marker in the same post is unwrapped (BT-G200). Two
     * posts in one request share the request's settings snapshot. The expected HTML is WordPress's for the same block
     * markup (reader C on themes classic and block, the E3 pre-flight notes harness); the content chain adds nothing
     * to this markup.
     */
    @Test
    void fluidFontSizeOnAStoredPost() throws Exception {
        PostSnapshot big = asSystem(() -> posts.create(PostChanges.builder()
                .type("post")
                .status("publish")
                .title("Big")
                .content(
                        "<!-- wp:paragraph {\"style\":{\"typography\":{\"fontSize\":\"48px\"}}} --><p style=\"font-size:48px\">Big</p><!-- /wp:paragraph -->")
                .build()));
        PostSnapshot noted = asSystem(() -> posts.create(PostChanges.builder()
                .type("post")
                .status("publish")
                .title("Noted")
                .content(
                        "<!-- wp:paragraph --><p>a <mark class=\"wp-note\" data-id=\"3\">b</mark> c</p><!-- /wp:paragraph -->")
                .build()));
        List<ContentFilter> chain = Filters.ordered(contentFilters);
        String classicBig = "<p class=\"wp-block-paragraph\" style=\"font-size:48px\">Big</p>";
        String fluidBig =
                "<p class=\"wp-block-paragraph\" style=\"font-size:clamp(27.894px, 1.743rem + ((1vw - 3.2px) * 2.285), 48px);\">Big</p>";
        String note = "<p class=\"wp-block-paragraph\">a b c</p>";
        // one post per request, classic stub
        assertThat(inRequest(() -> renderPost(chain, big))).isEqualTo(classicBig);
        SwitchedSettings.theme = SwitchedSettings.load("block");
        try {
            assertThat(inRequest(() -> renderPost(chain, big))).isEqualTo(fluidBig);
            // two posts in one request: the second sees the snapshot the first read
            String[] both = inRequest(() -> new String[] {renderPost(chain, big), renderPost(chain, noted)});
            assertThat(both).containsExactly(fluidBig, note);
        } finally {
            SwitchedSettings.theme = null;
        }
        assertThat(inRequest(() -> renderPost(chain, noted))).isEqualTo(note);
    }

    // Task 4: the colour, typography, border, spacing and dimensions supports of a stored dynamic block

    /**
     * {@code it/all}: reader C's {@code qw/all} supports (every colour, typography, border, spacing and dimension
     * feature) without the aspect ratio and position, which belong to the render filters of a later task.
     */
    @ApplicationScoped
    public static class AllTypes implements BlockTypeProvider {
        @Override
        public List<BlockType> blockTypes() {
            return List.of(BlockType.builder("it/all")
                    .apiVersion(3)
                    .supports(json("{\"color\":{\"gradients\":true,\"link\":true},"
                            + "\"spacing\":{\"padding\":true,\"margin\":true,\"blockGap\":true},"
                            + "\"typography\":{\"fontSize\":true,\"lineHeight\":true,\"textAlign\":true,\"textColumns\":true,"
                            + "\"textIndent\":true,\"__experimentalFontFamily\":true,\"__experimentalFontStyle\":true,"
                            + "\"__experimentalFontWeight\":true,\"__experimentalLetterSpacing\":true,"
                            + "\"__experimentalTextDecoration\":true,\"__experimentalTextTransform\":true,"
                            + "\"__experimentalWritingMode\":true},"
                            + "\"__experimentalBorder\":{\"color\":true,\"radius\":true,\"style\":true,\"width\":true},"
                            + "\"dimensions\":{\"minHeight\":true,\"minWidth\":true,\"height\":true,\"width\":true}}"))
                    .build());
        }
    }

    /** {@code '<div ' . get_block_wrapper_attributes() . '>' . $content . '</div>'}, as reader C's callbacks. */
    @ApplicationScoped
    public static class AllRenderer implements BlockRenderer {
        @Inject
        BlockWrapper wrapper;

        @Override
        public String blockName() {
            return "it/all";
        }

        @Override
        public String render(BlockRenderContext context) {
            return "<div " + wrapper.attributes() + ">" + context.content() + "</div>";
        }
    }

    /**
     * Posts holding {@code it/all} blocks, stored through the posts API and rendered through the content chain inside
     * a request: custom colours, a custom font size (fluid on theme {@code block}), text alignment, border, spacing and
     * dimension values in one block; every preset key (and an empty text colour slug, which wins over the custom
     * colour) in two more. The expected HTML is WordPress 7.1.3's for the same attributes on reader C's {@code qw/all}
     * (recorded through the parity driver's supports_render on themes classic and block), with this type's generated
     * class. One post per request on the classic stub and on {@code block}, then two posts in one request.
     */
    @Test
    void applySupportsOnAStoredDynamicBlock() throws Exception {
        PostSnapshot custom = asSystem(() -> posts.create(PostChanges.builder()
                .type("post")
                .status("publish")
                .title("Custom")
                .content(
                        "<!-- wp:it/all {\"style\":{\"color\":{\"text\":\"#111111\",\"background\":\"#eeeeee\"},\"typography\":{\"fontSize\":\"48px\",\"lineHeight\":\"1.6\",\"textAlign\":\"center\"},\"border\":{\"radius\":8,\"width\":\"1px\",\"style\":\"solid\",\"top\":{\"color\":\"var:preset|color|primary\"}},\"spacing\":{\"padding\":{\"top\":\"1rem\",\"left\":\"var:preset|spacing|40\"},\"margin\":\"0\"},\"dimensions\":{\"width\":\"50%\",\"height\":\"var:preset|dimension|half\"}}} /-->")
                .build()));
        PostSnapshot presets = asSystem(() -> posts.create(PostChanges.builder()
                .type("post")
                .status("publish")
                .title("Presets")
                .content(
                        "<!-- wp:it/all {\"textColor\":\"vivid-red\",\"backgroundColor\":\"white\",\"gradient\":\"cool-to-warm\",\"fontSize\":\"huge\",\"fontFamily\":\"system-sans\",\"borderColor\":\"black\",\"style\":{\"typography\":{\"fontSize\":\"48px\",\"textDecoration\":\"var:preset|text-decoration|underline\"}}} /--><!-- wp:it/all {\"textColor\":\"\",\"style\":{\"color\":{\"text\":\"#ff0000\"}}} /-->")
                .build()));
        List<ContentFilter> chain = Filters.ordered(contentFilters);
        String customStyle = "color:#111111;background-color:#eeeeee;font-size:%s;line-height:1.6;border-radius:8px;"
                + "border-style:solid;border-width:1px;border-top-color:var(--wp--preset--color--primary);"
                + "padding-top:1rem;padding-left:var(--wp--preset--spacing--40);margin:0;"
                + "height:var(--wp--preset--dimension--half);width:50%%";
        String customClass = "wp-block-it-all has-text-color has-background has-text-align-center";
        String classicCustom =
                "<div style=\"" + customStyle.formatted("48px") + "\" class=\"" + customClass + "\"></div>";
        String fluidCustom = "<div style=\""
                + customStyle.formatted("clamp(27.894px, 1.743rem + ((1vw - 3.2px) * 2.285), 48px)") + "\" class=\""
                + customClass + "\"></div>";
        String presetHtml = "<div style=\"text-decoration:var(--wp--preset--text-decoration--underline)\" "
                + "class=\"wp-block-it-all has-text-color has-vivid-red-color has-background has-white-background-color "
                + "has-cool-to-warm-gradient-background has-huge-font-size has-system-sans-font-family has-border-color "
                + "has-black-border-color\"></div><div class=\"wp-block-it-all has-text-color\"></div>";
        // one post per request, classic stub
        assertThat(inRequest(() -> renderPost(chain, custom))).isEqualTo(classicCustom);
        assertThat(inRequest(() -> renderPost(chain, presets))).isEqualTo(presetHtml);
        SwitchedSettings.theme = SwitchedSettings.load("block");
        try {
            assertThat(inRequest(() -> renderPost(chain, custom))).isEqualTo(fluidCustom);
            // two posts in one request
            String[] both = inRequest(() -> new String[] {renderPost(chain, presets), renderPost(chain, custom)});
            assertThat(both).containsExactly(presetHtml, fluidCustom);
        } finally {
            SwitchedSettings.theme = null;
        }
    }

    // Task 5: layout classes and stored rules across posts of one request (Review Focus 1)

    /**
     * Two stored posts of {@code core/group} blocks, one flex layout in both and a constrained and a grid layout:
     * equal layouts share one {@code wp-container-*} class and their rule is stored once, the store keeping first-added
     * order across the posts of a request; a request of its own starts with an empty store. The classic stub wraps the
     * flow and constrained groups in the inner container; theme {@code block} does not and adds
     * {@code has-global-padding}. Expected HTML and stored CSS are WordPress 7.1.3's (the parity driver's
     * supports_render on themes classic and block, the two posts' markup rendered one after the other).
     */
    @Test
    void layoutCountersAndRulesAcrossTwoPosts() throws Exception {
        PostSnapshot first = asSystem(() -> posts.create(PostChanges.builder()
                .type("post")
                .status("publish")
                .title("Layouts")
                .content(
                        "<!-- wp:group {\"layout\":{\"type\":\"flex\",\"flexWrap\":\"nowrap\",\"justifyContent\":\"center\"}} --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>One</p><!-- /wp:paragraph --></div><!-- /wp:group --><!-- wp:group {\"layout\":{\"type\":\"constrained\",\"contentSize\":\"700px\"}} --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>One</p><!-- /wp:paragraph --></div><!-- /wp:group -->")
                .build()));
        PostSnapshot second = asSystem(() -> posts.create(PostChanges.builder()
                .type("post")
                .status("publish")
                .title("More layouts")
                .content(
                        "<!-- wp:group {\"layout\":{\"type\":\"flex\",\"flexWrap\":\"nowrap\",\"justifyContent\":\"center\"}} --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>One</p><!-- /wp:paragraph --></div><!-- /wp:group --><!-- wp:group {\"layout\":{\"type\":\"grid\",\"columnCount\":3}} --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>One</p><!-- /wp:paragraph --></div><!-- /wp:group -->")
                .build()));
        List<ContentFilter> chain = Filters.ordered(contentFilters);
        String classicFirst =
                "<div class=\"wp-block-group is-content-justification-center is-nowrap is-layout-flex wp-container-core-group-is-layout-d05cb3ef wp-block-group-is-layout-flex\"><p class=\"wp-block-paragraph\">One</p></div><div class=\"wp-block-group\"><div class=\"wp-block-group__inner-container is-layout-constrained wp-container-core-group-is-layout-a959e881 wp-block-group-is-layout-constrained\"><p class=\"wp-block-paragraph\">One</p></div></div>";
        String classicSecond =
                "<div class=\"wp-block-group is-content-justification-center is-nowrap is-layout-flex wp-container-core-group-is-layout-d05cb3ef wp-block-group-is-layout-flex\"><p class=\"wp-block-paragraph\">One</p></div><div class=\"wp-block-group is-layout-grid wp-container-core-group-is-layout-0fed8f92 wp-block-group-is-layout-grid\"><p class=\"wp-block-paragraph\">One</p></div>";
        String classicFirstCss =
                ".wp-container-core-group-is-layout-d05cb3ef{flex-wrap:nowrap;justify-content:center;}.wp-container-core-group-is-layout-a959e881 > :where(:not(.alignleft):not(.alignright):not(.alignfull)){max-width:700px;margin-left:auto !important;margin-right:auto !important;}.wp-container-core-group-is-layout-a959e881 > .alignwide{max-width:700px;}.wp-container-core-group-is-layout-a959e881 .alignfull{max-width:none;}";
        String classicBothCss =
                ".wp-container-core-group-is-layout-d05cb3ef{flex-wrap:nowrap;justify-content:center;}.wp-container-core-group-is-layout-a959e881 > :where(:not(.alignleft):not(.alignright):not(.alignfull)){max-width:700px;margin-left:auto !important;margin-right:auto !important;}.wp-container-core-group-is-layout-a959e881 > .alignwide{max-width:700px;}.wp-container-core-group-is-layout-a959e881 .alignfull{max-width:none;}.wp-container-core-group-is-layout-0fed8f92{grid-template-columns:repeat(3, minmax(0, 1fr));}";
        String blockFirst =
                "<div class=\"wp-block-group is-content-justification-center is-nowrap is-layout-flex wp-container-core-group-is-layout-f56f9fcf wp-block-group-is-layout-flex\"><p class=\"wp-block-paragraph\">One</p></div><div class=\"wp-block-group has-global-padding is-layout-constrained wp-container-core-group-is-layout-ec3fe059 wp-block-group-is-layout-constrained\"><p class=\"wp-block-paragraph\">One</p></div>";
        String blockSecond =
                "<div class=\"wp-block-group is-content-justification-center is-nowrap is-layout-flex wp-container-core-group-is-layout-f56f9fcf wp-block-group-is-layout-flex\"><p class=\"wp-block-paragraph\">One</p></div><div class=\"wp-block-group is-layout-grid wp-container-core-group-is-layout-cda6dc4f wp-block-group-is-layout-grid\"><p class=\"wp-block-paragraph\">One</p></div>";
        String blockBothCss =
                ".wp-container-core-group-is-layout-f56f9fcf{flex-wrap:nowrap;justify-content:center;}.wp-container-core-group-is-layout-ec3fe059 > :where(:not(.alignleft):not(.alignright):not(.alignfull)){max-width:700px;margin-left:auto !important;margin-right:auto !important;}.wp-container-core-group-is-layout-ec3fe059 > .alignwide{max-width:700px;}.wp-container-core-group-is-layout-ec3fe059 .alignfull{max-width:none;}.wp-container-core-group-is-layout-cda6dc4f{grid-template-columns:repeat(3, minmax(0, 1fr));}";
        // one post per request
        assertThat(inRequest(() -> new String[] {renderPost(chain, first), storedCss()}))
                .containsExactly(classicFirst, classicFirstCss);
        // two posts in one request: the flex layout's class and rule are shared, the store holds each rule once
        assertThat(inRequest(() -> new String[] {renderPost(chain, first), renderPost(chain, second), storedCss()}))
                .containsExactly(classicFirst, classicSecond, classicBothCss);
        SwitchedSettings.theme = SwitchedSettings.load("block");
        try {
            assertThat(inRequest(() -> new String[] {renderPost(chain, first), renderPost(chain, second), storedCss()}))
                    .containsExactly(blockFirst, blockSecond, blockBothCss);
        } finally {
            SwitchedSettings.theme = null;
        }
    }

    /** The CSS of the request's {@code block-supports} store. */
    private String storedCss() {
        return StyleEngine.stylesheetFromContext(
                scope.styleStores(),
                "block-supports",
                StylesheetOptions.defaults().withPrettify(false));
    }

    /** Runs {@code work} on a new thread inside a new request context, as one HTTP request would. */
    static <T> T inRequest(Supplier<T> work) throws Exception {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread thread = new Thread(() -> {
            ManagedContext requestContext = Arc.container().requestContext();
            requestContext.activate();
            try {
                result.set(work.get());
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
}
