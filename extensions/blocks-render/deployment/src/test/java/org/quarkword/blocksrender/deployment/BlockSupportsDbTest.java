package org.quarkword.blocksrender.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.All;
import io.quarkus.arc.Arc;
import io.quarkus.arc.InstanceHandle;
import io.quarkus.arc.ManagedContext;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.identity.SecurityIdentity;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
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
import org.quarkword.blocksrender.runtime.supports.DuotoneState;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.blocksrender.supports.RegisteredBlockStyles;
import org.quarkword.blocksrender.supports.WrapperSupport;
import org.quarkword.core.ContentFilter;
import org.quarkword.core.Filters;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.RenderedAssets;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.lib.wpstyleengine.StyleEngine;
import org.quarkword.lib.wpstyleengine.StylesheetOptions;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.SiteScopedNativeSql;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.security.QuarkWordPrincipal;
import org.quarkword.security.SystemIdentity;
import org.quarkword.testing.wpcoreblocks.CoreBlockFixtures;
import org.quarkword.testing.wpcoreblocks.TestHeadingRenderer;

/**
 * The block supports wired by CDI on a database, with the posts module and WordPress's core block types (the
 * {@code testing/wp-core-blocks} fixtures): the application boots, the default beans answer, and the request scope's
 * slots are one per request. Each block support has its own section: a post stored through the posts API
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
            AllRenderer.class,
            Members.class);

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

    // the skeleton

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
        // the default RegisteredBlockStyles registers nothing: WordPress's registry never holds a type's block.json
        // styles, and without a theme module no theme registers any
        assertThat(blockStyles.has("core/quote", "plain")).isFalse();
        assertThat(blockStyles.has("core/image", "rounded")).isFalse();
        assertThat(blockStyles.has("core/button", "outline")).isFalse();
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

    // the wrapper path of a stored dynamic block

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
     * the renderer's extras, as WordPress 7.1.3 gives them for the same attributes on the {@code qw/dyn} probe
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

    // fluid typography and the inline note markers on stored posts

    /**
     * The application's global settings for this test class: WordPress's classic stub, or, while {@link #theme}
     * holds one, the {@code wp_get_global_settings()}/{@code wp_get_global_styles()} dump of a recorded theme (the test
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
     * classic stub the size stays, on theme {@code block} (fluid on, wide size 1200px) the first matching
     * declaration becomes WordPress's clamp(); a note marker in the same post is unwrapped. Two
     * posts in one request share the request's settings snapshot. The expected HTML is WordPress's for the same block
     * markup (recorded on themes classic and block and on Twenty Twenty-Five); the content chain adds nothing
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

    // the colour, typography, border, spacing and dimensions supports of a stored dynamic block

    /**
     * {@code it/all}: the {@code qw/all} probe's supports (every colour, typography, border, spacing and dimension
     * feature) without the aspect ratio and position, which belong to their render filters.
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

    /** {@code '<div ' . get_block_wrapper_attributes() . '>' . $content . '</div>'}, as the probes' callbacks. */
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
     * colour) in two more. The expected HTML is WordPress 7.1.3's for the same attributes on the {@code qw/all}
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

    // layout classes and stored rules across posts of one request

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

    // position counters, aspect ratio and background on stored posts

    /**
     * Two stored posts of sticky and fixed groups, a background image and a cover with an aspect ratio, on theme
     * {@code block} (sticky allowed, fixed not): one post per request starts the {@code wp-container-N} counter at 1;
     * two posts in one request continue it (the fixed group of the first post takes a number and prints nothing) and
     * the store keeps both rules. The classic stub allows no sticky position but applies the background and the aspect
     * ratio. Expected HTML and stored CSS are WordPress 7.1.3's (the parity driver's supports_render on themes block
     * and classic, the two posts' markup rendered one after the other).
     */
    @Test
    void positionCountersAcrossTwoPosts() throws Exception {
        PostSnapshot first = asSystem(() -> posts.create(PostChanges.builder()
                .type("post")
                .status("publish")
                .title("Sticky")
                .content(
                        "<!-- wp:group {\"style\":{\"position\":{\"type\":\"sticky\",\"top\":\"0px\"}}} --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>One</p><!-- /wp:paragraph --></div><!-- /wp:group --><!-- wp:group {\"style\":{\"position\":{\"type\":\"fixed\",\"top\":\"0\"}}} --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>One</p><!-- /wp:paragraph --></div><!-- /wp:group -->")
                .build()));
        PostSnapshot second = asSystem(() -> posts.create(PostChanges.builder()
                .type("post")
                .status("publish")
                .title("Backgrounds")
                .content(
                        "<!-- wp:group {\"style\":{\"position\":{\"type\":\"sticky\",\"top\":\"2rem\"},\"background\":{\"backgroundImage\":{\"url\":\"https://example.org/bg.jpg\"}}}} --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>One</p><!-- /wp:paragraph --></div><!-- /wp:group --><!-- wp:cover {\"style\":{\"dimensions\":{\"aspectRatio\":\"16/9\"}}} --><div class=\"wp-block-cover\"><div class=\"wp-block-cover__inner-container\"><!-- wp:paragraph --><p>One</p><!-- /wp:paragraph --></div></div><!-- /wp:cover -->")
                .build()));
        List<ContentFilter> chain = Filters.ordered(contentFilters);
        String blockFirst =
                "<div class=\"wp-block-group is-layout-flow wp-block-group-is-layout-flow wp-container-1 is-position-sticky\"><p class=\"wp-block-paragraph\">One</p></div><div class=\"wp-block-group is-layout-flow wp-block-group-is-layout-flow\"><p class=\"wp-block-paragraph\">One</p></div>";
        String blockFirstCss =
                ".wp-container-1{top:calc(0px + var(--wp-admin--admin-bar--position-offset, 0px));position:sticky;z-index:10;}";
        String blockSecondAlone =
                "<div style=\"background-image:url(&apos;https://example.org/bg.jpg&apos;);background-size:cover;\" class=\"wp-block-group is-layout-flow wp-block-group-is-layout-flow wp-container-1 is-position-sticky has-background\"><p class=\"wp-block-paragraph\">One</p></div><div style=\"aspect-ratio:16/9;height:unset;min-height:unset;\" class=\"wp-block-cover has-aspect-ratio\"><div class=\"wp-block-cover__inner-container is-layout-flow wp-block-cover-is-layout-flow\"><p class=\"wp-block-paragraph\">One</p></div></div>";
        String blockSecondAloneCss =
                ".wp-container-1{top:calc(2rem + var(--wp-admin--admin-bar--position-offset, 0px));position:sticky;z-index:10;}";
        String blockBoth =
                "<div class=\"wp-block-group is-layout-flow wp-block-group-is-layout-flow wp-container-1 is-position-sticky\"><p class=\"wp-block-paragraph\">One</p></div><div class=\"wp-block-group is-layout-flow wp-block-group-is-layout-flow\"><p class=\"wp-block-paragraph\">One</p></div><div style=\"background-image:url(&apos;https://example.org/bg.jpg&apos;);background-size:cover;\" class=\"wp-block-group is-layout-flow wp-block-group-is-layout-flow wp-container-3 is-position-sticky has-background\"><p class=\"wp-block-paragraph\">One</p></div><div style=\"aspect-ratio:16/9;height:unset;min-height:unset;\" class=\"wp-block-cover has-aspect-ratio\"><div class=\"wp-block-cover__inner-container is-layout-flow wp-block-cover-is-layout-flow\"><p class=\"wp-block-paragraph\">One</p></div></div>";
        String blockBothCss =
                ".wp-container-1{top:calc(0px + var(--wp-admin--admin-bar--position-offset, 0px));position:sticky;z-index:10;}.wp-container-3{top:calc(2rem + var(--wp-admin--admin-bar--position-offset, 0px));position:sticky;z-index:10;}";
        String classicSecond =
                "<div style=\"background-image:url(&apos;https://example.org/bg.jpg&apos;);background-size:cover;\" class=\"wp-block-group has-background\"><div class=\"wp-block-group__inner-container is-layout-flow wp-block-group-is-layout-flow\"><p class=\"wp-block-paragraph\">One</p></div></div><div style=\"aspect-ratio:16/9;height:unset;min-height:unset;\" class=\"wp-block-cover has-aspect-ratio\"><div class=\"wp-block-cover__inner-container is-layout-flow wp-block-cover-is-layout-flow\"><p class=\"wp-block-paragraph\">One</p></div></div>";
        SwitchedSettings.theme = SwitchedSettings.load("block");
        try {
            // one post per request: each starts at wp-container-1
            assertThat(inRequest(() -> new String[] {renderPost(chain, first), storedCss()}))
                    .containsExactly(blockFirst, blockFirstCss);
            assertThat(inRequest(() -> new String[] {renderPost(chain, second), storedCss()}))
                    .containsExactly(blockSecondAlone, blockSecondAloneCss);
            // two posts in one request: the counter and the store continue
            assertThat(inRequest(() -> renderPost(chain, first) + renderPost(chain, second)))
                    .isEqualTo(blockBoth);
            assertThat(inRequest(() -> {
                        renderPost(chain, first);
                        renderPost(chain, second);
                        return storedCss();
                    }))
                    .isEqualTo(blockBothCss);
        } finally {
            SwitchedSettings.theme = null;
        }
        assertThat(inRequest(() -> new String[] {renderPost(chain, second), storedCss()}))
                .containsExactly(classicSecond, "");
    }

    // child layouts in a stored grid

    /**
     * Two stored posts whose grid and flex children carry child layouts, one with a {@code @mobile} span: equal child
     * layouts in the same parent layout share one {@code wp-container-content-*} class across the posts of a request,
     * the store holds each rule once (children before their parents, the container query and the breakpoint rule after
     * the child's rule), and a request of its own starts with an empty store. Expected HTML and stored CSS are WordPress
     * 7.1.3's (the parity driver's supports_render on themes classic and block, the posts rendered one after the other).
     */
    @Test
    void childLayoutInAStoredGrid() throws Exception {
        PostSnapshot first = asSystem(() -> posts.create(PostChanges.builder()
                .type("post")
                .status("publish")
                .title("Grid")
                .content(
                        "<!-- wp:group {\"layout\":{\"type\":\"grid\",\"minimumColumnWidth\":\"10rem\"}} --><div class=\"wp-block-group\"><!-- wp:paragraph {\"style\":{\"layout\":{\"columnSpan\":2}}} --><p>One</p><!-- /wp:paragraph --><!-- wp:paragraph {\"style\":{\"layout\":{\"columnSpan\":2,\"rowSpan\":2},\"@mobile\":{\"layout\":{\"columnSpan\":1}}}} --><p>Two</p><!-- /wp:paragraph --></div><!-- /wp:group -->")
                .build()));
        PostSnapshot second = asSystem(() -> posts.create(PostChanges.builder()
                .type("post")
                .status("publish")
                .title("Row and grid")
                .content(
                        "<!-- wp:group {\"layout\":{\"type\":\"flex\"}} --><div class=\"wp-block-group\"><!-- wp:paragraph {\"style\":{\"layout\":{\"selfStretch\":\"fill\"}}} --><p>Three</p><!-- /wp:paragraph --></div><!-- /wp:group --><!-- wp:group {\"layout\":{\"type\":\"grid\",\"minimumColumnWidth\":\"10rem\"}} --><div class=\"wp-block-group\"><!-- wp:paragraph {\"style\":{\"layout\":{\"columnSpan\":2}}} --><p>Four</p><!-- /wp:paragraph --></div><!-- /wp:group -->")
                .build()));
        List<ContentFilter> chain = Filters.ordered(contentFilters);
        String classicFirst =
                "<div class=\"wp-block-group is-layout-grid wp-container-core-group-is-layout-282bf56d wp-block-group-is-layout-grid\"><p class=\"wp-container-content-7250665b wp-block-paragraph\">One</p><p class=\"wp-container-content-e3d74ab5 wp-block-paragraph\">Two</p></div>";
        String classicFirstCss =
                ".wp-container-content-7250665b{grid-column:span 2;}@container (max-width: 21.5rem ){.wp-container-content-7250665b{grid-column:1/-1;grid-row:auto;}}.wp-container-content-e3d74ab5{grid-column:span 2;grid-row:span 2;}@container (max-width: 21.5rem ){.wp-container-content-e3d74ab5{grid-column:1/-1;grid-row:auto;}}@media (width <= 480px){.wp-container-content-e3d74ab5{grid-column:span 1;}}.wp-container-core-group-is-layout-282bf56d{grid-template-columns:repeat(auto-fill, minmax(min(10rem, 100%), 1fr));container-type:inline-size;}";
        String classicSecond =
                "<div class=\"wp-block-group is-layout-flex wp-block-group-is-layout-flex\"><p class=\"wp-container-content-ceb7f5b3 wp-block-paragraph\">Three</p></div><div class=\"wp-block-group is-layout-grid wp-container-core-group-is-layout-282bf56d wp-block-group-is-layout-grid\"><p class=\"wp-container-content-7250665b wp-block-paragraph\">Four</p></div>";
        String classicBothCss =
                ".wp-container-content-7250665b{grid-column:span 2;}@container (max-width: 21.5rem ){.wp-container-content-7250665b{grid-column:1/-1;grid-row:auto;}}.wp-container-content-e3d74ab5{grid-column:span 2;grid-row:span 2;}@container (max-width: 21.5rem ){.wp-container-content-e3d74ab5{grid-column:1/-1;grid-row:auto;}}@media (width <= 480px){.wp-container-content-e3d74ab5{grid-column:span 1;}}.wp-container-core-group-is-layout-282bf56d{grid-template-columns:repeat(auto-fill, minmax(min(10rem, 100%), 1fr));container-type:inline-size;}.wp-container-content-ceb7f5b3{flex-grow:1;}";
        String blockFirst =
                "<div class=\"wp-block-group is-layout-grid wp-container-core-group-is-layout-997574d8 wp-block-group-is-layout-grid\"><p class=\"wp-container-content-7250665b wp-block-paragraph\">One</p><p class=\"wp-container-content-e3d74ab5 wp-block-paragraph\">Two</p></div>";
        String blockSecond =
                "<div class=\"wp-block-group is-layout-flex wp-block-group-is-layout-flex\"><p class=\"wp-container-content-ceb7f5b3 wp-block-paragraph\">Three</p></div><div class=\"wp-block-group is-layout-grid wp-container-core-group-is-layout-997574d8 wp-block-group-is-layout-grid\"><p class=\"wp-container-content-7250665b wp-block-paragraph\">Four</p></div>";
        String blockBothCss =
                ".wp-container-content-7250665b{grid-column:span 2;}@container (max-width: 21.5rem ){.wp-container-content-7250665b{grid-column:1/-1;grid-row:auto;}}.wp-container-content-e3d74ab5{grid-column:span 2;grid-row:span 2;}@container (max-width: 21.5rem ){.wp-container-content-e3d74ab5{grid-column:1/-1;grid-row:auto;}}@media (width <= 480px){.wp-container-content-e3d74ab5{grid-column:span 1;}}.wp-container-core-group-is-layout-997574d8{grid-template-columns:repeat(auto-fill, minmax(min(10rem, 100%), 1fr));container-type:inline-size;}.wp-container-content-ceb7f5b3{flex-grow:1;}";
        // one post per request
        assertThat(inRequest(() -> new String[] {renderPost(chain, first), storedCss()}))
                .containsExactly(classicFirst, classicFirstCss);
        // two posts in one request: the grid child's class and rules are shared, the store holds each rule once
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

    // custom CSS stripped on save, elements and custom CSS across posts

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    /** Main-site members written with plain JDBC, and their identities. */
    @SiteScopedNativeSql
    static final class Members {

        private Members() {}

        /** A new profile that is a member of the main site with {@code role}. */
        static UserId create(AgroalDataSource dataSource, String role) throws SQLException {
            String subject = role + "-" + UUID.randomUUID();
            String json = TestDb.kind().equals("postgresql") ? "cast(? as json)" : "?";
            try (Connection connection = dataSource.getConnection()) {
                try (PreparedStatement insert = connection.prepareStatement(
                        "insert into qw_user_profile (subject, display_name, nicename) values (?, ?, ?)")) {
                    insert.setString(1, subject);
                    insert.setString(2, role);
                    insert.setString(
                            3,
                            "n-" + UUID.randomUUID().toString().replace("-", "").substring(0, 30));
                    insert.executeUpdate();
                }
                long id;
                try (PreparedStatement select =
                        connection.prepareStatement("select id from qw_user_profile where subject = ?")) {
                    select.setString(1, subject);
                    try (ResultSet rows = select.executeQuery()) {
                        rows.next();
                        id = rows.getLong(1);
                    }
                }
                try (PreparedStatement member = connection.prepareStatement(
                        "insert into qw_site_membership (site_id, user_id, roles, capabilities) values (1, ?, " + json
                                + ", '{}')")) {
                    member.setLong(1, id);
                    member.setString(2, "[\"" + role + "\"]");
                    member.executeUpdate();
                }
                return UserId.of(id);
            }
        }

        /** The user's identity as the augmentor leaves it. */
        static SecurityIdentity identity(UserId user) {
            String subject = "user-" + user.value();
            return QuarkusSecurityIdentity.builder()
                    .setPrincipal(new QuarkusPrincipal(subject))
                    .addAttribute(QuarkWordPrincipal.ATTRIBUTE, new QuarkWordPrincipal(user, subject))
                    .build();
        }
    }

    /**
     * The printed stored styles without the {@code wp-img-auto-sizes-contain} tag the content chain's content tags queue
     * (README D21; WordPress prints it at the start of every head, content or not).
     */
    private static String withoutImageSizes(String printed) {
        int start = printed.indexOf("<style id=\"wp-img-auto-sizes-contain-inline-css\">");
        if (start < 0) {
            return printed;
        }
        int end = printed.indexOf("</style>\n", start) + "</style>\n".length();
        return printed.substring(0, start) + printed.substring(end);
    }

    /** Runs {@code work} on the main site as {@code user}, inside a site scope of its own. */
    private static <T> T asUser(UserId user, Callable<T> work) throws Exception {
        SiteScope siteScope = Arc.container().instance(SiteScope.class).get();
        return siteScope.call(SiteId.of(1), () -> {
            Arc.container().instance(CurrentIdentityAssociation.class).get().setIdentity(Members.identity(user));
            return work.call();
        });
    }

    /**
     * An author without {@code edit_css} saves a paragraph and a group with {@code style.css}: the CSS is gone from the
     * stored content (and the group's emptied part of {@code style} with it), as WordPress's
     * {@code wp_strip_custom_css_from_blocks} leaves it. An administrator keeps it, and the front render gets the
     * elements and custom CSS classes, the stored rule and the inline style; a second post in the same request takes
     * the next {@code wp-elements-N}, so its custom CSS class (a hash of the block after the elements filter) and rule
     * differ and are added too. Expected content, HTML, stored CSS and printed styles are WordPress 7.1.3's
     * ({@code wp_strip_custom_css_from_blocks} on the slashed content, the parity driver's supports_render and
     * stored_styles on theme qwclassic).
     */
    @Test
    void customCssStrippedOnSaveWithoutEditCss() throws Exception {
        String paragraph = "<!-- wp:paragraph {\"style\":{\"css\":\"color:red\",\"elements\":{\"link\":{\"color\":"
                + "{\"text\":\"#f00\"}}}}} --><p>a <a href=\"#\">b</a></p><!-- /wp:paragraph -->";
        String group =
                "<!-- wp:group {\"style\":{\"color\":{\"text\":\"#000\"},\"css\":\"x\"},\"tagName\":\"main\"} -->"
                        + "<main class=\"wp-block-group\"></main><!-- /wp:group -->";
        UserId author = Members.create(dataSource, "author");
        UserId administrator = Members.create(dataSource, "administrator");
        PostSnapshot byAuthor = asUser(
                author,
                () -> posts.create(PostChanges.builder()
                        .type("post")
                        .status("publish")
                        .title("Author")
                        .content(paragraph + group)
                        .build()));
        PostSnapshot byAdministrator = asUser(
                administrator,
                () -> posts.create(PostChanges.builder()
                        .type("post")
                        .status("publish")
                        .title("Administrator")
                        .content(paragraph)
                        .build()));
        assertThat(byAuthor.content())
                .isEqualTo(
                        "<!-- wp:paragraph {\"style\":{\"elements\":{\"link\":{\"color\":{\"text\":\"#f00\"}}}}} -->"
                                + "<p>a <a href=\"#\">b</a></p><!-- /wp:paragraph --><!-- wp:group {\"style\":{\"color\":"
                                + "{\"text\":\"#000\"}},\"tagName\":\"main\"} --><main class=\"wp-block-group\"></main><!-- /wp:group -->");
        assertThat(byAdministrator.content()).isEqualTo(paragraph);

        List<ContentFilter> chain = Filters.ordered(contentFilters);
        String first =
                "<p class=\"wp-elements-1 has-custom-css wp-custom-css-44ba44ea wp-block-paragraph\">a <a href=\"#\">b</a></p>";
        String rule1 = ".wp-elements-1 a:where(:not(.wp-element-button)){color:#f00;}";
        String rule2 = ".wp-elements-2 a:where(:not(.wp-element-button)){color:#f00;}";
        String css1 = ":root :where(.wp-custom-css-44ba44ea){color:red}";
        String css2 = ":root :where(.wp-custom-css-c461bfd8){color:red}";
        String main = "<main class=\"wp-block-group\"><div class=\"wp-block-group__inner-container is-layout-flow"
                + " wp-block-group-is-layout-flow\"></div></main>";
        // one post per request: the counter starts at 1
        assertThat(inRequest(() -> new String[] {
                    renderPost(chain, byAdministrator),
                    storedCss(),
                    withoutImageSizes(scope.assets().printStoredStyles())
                }))
                .containsExactly(
                        first,
                        rule1,
                        "<style id=\"wp-block-custom-css-inline-css\">\n" + css1
                                + "\n/*# sourceURL=wp-block-custom-css-inline-css */\n</style>\n"
                                + "<style id=\"core-block-supports-inline-css\">\n" + rule1
                                + "\n/*# sourceURL=core-block-supports-inline-css */\n</style>\n");
        assertThat(inRequest(() -> new String[] {renderPost(chain, byAuthor), storedCss()}))
                .containsExactly(
                        "<p class=\"wp-elements-1 wp-block-paragraph\">a <a href=\"#\">b</a></p>" + main, rule1);
        // two posts in one request: the elements counter and the store continue, the custom CSS of the second
        // administrator post differs and is added too; the author's post adds none
        assertThat(inRequest(() -> new String[] {
                    renderPost(chain, byAdministrator),
                    renderPost(chain, byAdministrator),
                    storedCss(),
                    withoutImageSizes(scope.assets().printStoredStyles())
                }))
                .containsExactly(
                        first,
                        "<p class=\"wp-elements-2 has-custom-css wp-custom-css-c461bfd8 wp-block-paragraph\">a <a href=\"#\">b</a></p>",
                        rule1 + rule2,
                        "<style id=\"wp-block-custom-css-inline-css\">\n" + css1 + "\n" + css2
                                + "\n/*# sourceURL=wp-block-custom-css-inline-css */\n</style>\n"
                                + "<style id=\"core-block-supports-inline-css\">\n" + rule1 + rule2
                                + "\n/*# sourceURL=core-block-supports-inline-css */\n</style>\n");
        assertThat(inRequest(() ->
                        new String[] {renderPost(chain, byAdministrator), renderPost(chain, byAuthor), storedCss()}))
                .containsExactly(
                        first,
                        "<p class=\"wp-elements-2 wp-block-paragraph\">a <a href=\"#\">b</a></p>" + main,
                        rule1 + rule2);
    }

    // duotone ids and collections across posts of one request

    /**
     * Two stored posts of images with a custom colour pair, a preset and a CSS value: one post per request starts the
     * unique ids at 1; two posts in one request continue them ({@code -2}, {@code -3}), and the collections grow over
     * both, so the classic page footer's {@code core-block-supports-duotone} holds every rule and the used preset, and
     * three SVG filters print. Expected classes and printed CSS are WordPress 7.1.3's (the parity driver's
     * supports_render on theme qwclassic with {@code page_styles}, the two posts' markup rendered one after the other).
     */
    @Test
    void duotoneIdsContinueAcrossPosts() throws Exception {
        String image = "<figure class=\"wp-block-image\"><img src=\"https://example.org/a.jpg\" alt=\"\"/></figure>";
        PostSnapshot first = asSystem(() -> posts.create(PostChanges.builder()
                .type("post")
                .status("publish")
                .title("Duotone")
                .content("<!-- wp:image {\"style\":{\"color\":{\"duotone\":[\"#000\",\"#fff\"]}}} -->" + image
                        + "<!-- /wp:image --><!-- wp:image {\"style\":{\"color\":{\"duotone\":"
                        + "\"var:preset|duotone|grayscale\"}}} -->" + image + "<!-- /wp:image -->")
                .build()));
        PostSnapshot second = asSystem(() -> posts.create(PostChanges.builder()
                .type("post")
                .status("publish")
                .title("More duotone")
                .content("<!-- wp:image {\"style\":{\"color\":{\"duotone\":[\"#000\",\"#fff\"]}}} -->" + image
                        + "<!-- /wp:image --><!-- wp:image {\"style\":{\"color\":{\"duotone\":\"unset\"}}} -->"
                        + image + "<!-- /wp:image -->")
                .build()));
        List<ContentFilter> chain = Filters.ordered(contentFilters);
        String custom1 = ".wp-duotone-000-fff-1.wp-block-image img, .wp-duotone-000-fff-1.wp-block-image"
                + " .components-placeholder{filter:url(#wp-duotone-000-fff-1);}";
        String grayscale = ".wp-duotone-grayscale.wp-block-image img, .wp-duotone-grayscale.wp-block-image"
                + " .components-placeholder{filter:var(--wp--preset--duotone--grayscale);}";
        String custom2 = ".wp-duotone-000-fff-2.wp-block-image img, .wp-duotone-000-fff-2.wp-block-image"
                + " .components-placeholder{filter:url(#wp-duotone-000-fff-2);}";
        String unset3 = ".wp-duotone-unset-3.wp-block-image img, .wp-duotone-unset-3.wp-block-image"
                + " .components-placeholder{filter:unset;}";
        String root = ":root{--wp--preset--duotone--grayscale:url(#wp-duotone-grayscale);}";
        // one post per request
        String[] one = inRequest(() -> duotonePage(chain, List.of(first)));
        assertThat(one[0])
                .contains("<figure class=\"wp-block-image wp-duotone-000-fff-1\">")
                .contains("<figure class=\"wp-block-image wp-duotone-grayscale\">");
        assertThat(one[1]).isEqualTo(duotoneHandle(root + "\n" + custom1 + grayscale));
        assertThat(one[2]).isEqualTo("wp-duotone-000-fff-1 wp-duotone-grayscale");
        String[] alone = inRequest(() -> duotonePage(chain, List.of(second)));
        assertThat(alone[0])
                .contains("<figure class=\"wp-block-image wp-duotone-000-fff-1\">")
                .contains("<figure class=\"wp-block-image wp-duotone-unset-2\">");
        // two posts in one request: the ids continue and the collections hold both posts'
        String[] two = inRequest(() -> duotonePage(chain, List.of(first, second)));
        assertThat(two[0])
                .contains("<figure class=\"wp-block-image wp-duotone-000-fff-2\">")
                .contains("<figure class=\"wp-block-image wp-duotone-unset-3\">");
        assertThat(two[1]).isEqualTo(duotoneHandle(root + "\n" + custom1 + grayscale + custom2 + unset3));
        assertThat(two[2]).isEqualTo("wp-duotone-000-fff-1 wp-duotone-grayscale wp-duotone-000-fff-2");
    }

    /**
     * The posts rendered in the current request, then WordPress's end-of-page duotone step on the request's assets:
     * the last post's HTML, the printed {@code core-block-supports-duotone} tag, and the ids of the footer SVG filters.
     */
    private String[] duotonePage(List<ContentFilter> chain, List<PostSnapshot> posts) {
        String html = "";
        for (PostSnapshot post : posts) {
            html = renderPost(chain, post);
        }
        DuotoneState.of(scope).footerAssets(scope.assets(), settings.themeHasThemeJson(), false);
        String printed = scope.assets().printStoredStyles();
        int start = printed.indexOf("<style id=\"core-block-supports-duotone-inline-css\">");
        String handle = start < 0 ? "" : printed.substring(start, printed.indexOf("</style>\n", start) + 9);
        List<String> ids = new ArrayList<>();
        for (String svg : scope.assets().footerMarkup()) {
            int at = svg.indexOf("<filter id=\"") + 12;
            ids.add(svg.substring(at, svg.indexOf('"', at)));
        }
        return new String[] {html, handle, String.join(" ", ids)};
    }

    private static String duotoneHandle(String css) {
        return "<style id=\"core-block-supports-duotone-inline-css\">\n" + css
                + "\n/*# sourceURL=core-block-supports-duotone-inline-css */\n</style>\n";
    }

    // block visibility and block-level presets on stored posts

    /**
     * Two stored posts with hidden blocks: a block hidden everywhere disappears (inside a group too), viewport sizes
     * add their classes, and their rules are stored once per request, the store keeping first-added order across the
     * posts. Expected HTML and stored CSS are WordPress 7.1.3's (the parity driver's the_content and supports_render on
     * theme classic, the two posts' markup rendered one after the other).
     */
    @Test
    void hiddenBlockOnAStoredPost() throws Exception {
        PostSnapshot first = asSystem(() -> posts.create(PostChanges.builder()
                .type("post")
                .status("publish")
                .title("Hidden")
                .content("<!-- wp:paragraph {\"metadata\":{\"blockVisibility\":false}} --><p>Gone</p><!-- /wp:paragraph"
                        + " --><!-- wp:paragraph {\"metadata\":{\"blockVisibility\":{\"viewport\":{\"mobile\":false}}}}"
                        + " --><p>Wide only</p><!-- /wp:paragraph --><!-- wp:group {\"metadata\":{\"blockVisibility\":"
                        + "{\"viewport\":{\"tablet\":false,\"desktop\":false}}}} --><div class=\"wp-block-group\"><!--"
                        + " wp:paragraph {\"metadata\":{\"blockVisibility\":false}} --><p>Gone too</p><!--"
                        + " /wp:paragraph --><!-- wp:paragraph --><p>Phones</p><!-- /wp:paragraph --></div><!--"
                        + " /wp:group -->")
                .build()));
        PostSnapshot second = asSystem(() -> posts.create(PostChanges.builder()
                .type("post")
                .status("publish")
                .title("Tablets")
                .content("<!-- wp:paragraph {\"metadata\":{\"blockVisibility\":{\"viewport\":{\"mobile\":false,"
                        + "\"desktop\":false}}}} --><p>Tablets</p><!-- /wp:paragraph -->")
                .build()));
        List<ContentFilter> chain = Filters.ordered(contentFilters);
        String firstHtml = "<p class=\"wp-block-hidden-mobile wp-block-paragraph\">Wide only</p><div"
                + " class=\"wp-block-group wp-block-hidden-desktop wp-block-hidden-tablet\"><div"
                + " class=\"wp-block-group__inner-container is-layout-flow wp-block-group-is-layout-flow\"><p"
                + " class=\"wp-block-paragraph\">Phones</p></div></div>";
        String secondHtml =
                "<p class=\"wp-block-hidden-desktop wp-block-hidden-mobile wp-block-paragraph\">Tablets</p>";
        String mobile = "@media (width <= 480px){.wp-block-hidden-mobile{display:none !important;}}";
        String desktop = "@media (width > 782px){.wp-block-hidden-desktop{display:none !important;}}";
        String tablet = "@media (480px < width <= 782px){.wp-block-hidden-tablet{display:none !important;}}";
        // one post per request
        assertThat(inRequest(() -> new String[] {renderPost(chain, first), storedCss()}))
                .containsExactly(firstHtml, mobile + desktop + tablet);
        assertThat(inRequest(() -> new String[] {renderPost(chain, second), storedCss()}))
                .containsExactly(secondHtml, desktop + mobile);
        // two posts in one request: each rule is stored once, in first-added order
        assertThat(inRequest(() -> new String[] {renderPost(chain, first), renderPost(chain, second), storedCss()}))
                .containsExactly(firstHtml, secondHtml, mobile + desktop + tablet);
    }

    /**
     * A stored post of a group with its own palette: the group gets WordPress's {@code wp-settings-*} class, and the
     * page's support styles ({@code printSupportStyles}, a classic theme's footer) hold the presets stylesheet, one tag
     * per rendered block, so two renders in one request print two. The palette's injecting entry is dropped (README
     * D43): WordPress prints the stylesheet below with {@code --wp--preset--color--bad: red;}body{display:none;} and the
     * {@code bad} classes as well. Expected HTML and CSS are WordPress 7.1.3's (the parity driver's the_content and the
     * support_styles probe on theme classic).
     */
    @Test
    void presetsStyleOnTheFrontPage() throws Exception {
        PostSnapshot post = asSystem(() -> posts.create(PostChanges.builder()
                .type("post")
                .status("publish")
                .title("Brand")
                .content("<!-- wp:group {\"settings\":{\"color\":{\"palette\":{\"custom\":[{\"slug\":\"brand\","
                        + "\"color\":\"#123456\",\"name\":\"Brand\"},{\"slug\":\"bad\",\"color\":"
                        + "\"red;}body{display:none\",\"name\":\"Bad\"}]}}}} --><div class=\"wp-block-group\"><!--"
                        + " wp:paragraph --><p>Brand</p><!-- /wp:paragraph --></div><!-- /wp:group -->")
                .build()));
        List<ContentFilter> chain = Filters.ordered(contentFilters);
        String h = ".wp-settings-86875496c5670690268cc8e541998329";
        String html = "<div class=\"wp-block-group wp-settings-86875496c5670690268cc8e541998329\"><div"
                + " class=\"wp-block-group__inner-container is-layout-flow wp-block-group-is-layout-flow\"><p"
                + " class=\"wp-block-paragraph\">Brand</p></div></div>";
        String tag = "<style>" + h + " :root{--wp--preset--color--brand: #123456;}:where(" + h
                + " :root).has-brand-color{color: var(--wp--preset--color--brand) !important;}:where(" + h
                + " :root).has-brand-background-color{background-color: var(--wp--preset--color--brand)"
                + " !important;}:where(" + h + " :root).has-brand-border-color{border-color:"
                + " var(--wp--preset--color--brand) !important;}</style>\n";
        assertThat(inRequest(() ->
                        new String[] {renderPost(chain, post), scope.assets().printSupportStyles()}))
                .containsExactly(html, tag);
        assertThat(inRequest(() -> {
                    renderPost(chain, post);
                    renderPost(chain, post);
                    return scope.assets().printSupportStyles();
                }))
                .isEqualTo(tag + tag);
    }

    // block states on stored posts

    /**
     * Two stored posts with block states: equal states share their {@code wp-states-*} class and rule across the posts
     * of a request, the store keeping first-added order; a breakpoint's padding on a flex group gets its class and
     * media-query rule next to the responsive layout. Expected HTML and stored CSS are WordPress 7.1.3's (the parity
     * driver's the_content on theme classic, the two posts rendered one after the other in one request).
     */
    @Test
    void statesOnAStoredButton() throws Exception {
        String button = "<!-- wp:button {\"style\":{\":hover\":{\"color\":{\"text\":\"#ffffff\",\"background\":"
                + "\"#000000\"}}}} --><div class=\"wp-block-button\"><a class=\"wp-block-button__link"
                + " wp-element-button\">%s</a></div><!-- /wp:button -->";
        PostSnapshot first = asSystem(() -> posts.create(PostChanges.builder()
                .type("post")
                .status("publish")
                .title("States")
                .content(button.formatted("Go")
                        + "<!-- wp:group {\"style\":{\"@mobile\":{\"spacing\":{\"padding\":{\"top\":\"1em\"},"
                        + "\"blockGap\":\"2px\"}}},\"layout\":{\"type\":\"flex\"}} --><div class=\"wp-block-group\"><!--"
                        + " wp:paragraph {\"style\":{\"@tablet\":{\"typography\":{\"textAlign\":\"center\"}}}} --><p>Phones"
                        + "</p><!-- /wp:paragraph --></div><!-- /wp:group -->")
                .build()));
        PostSnapshot second = asSystem(() -> posts.create(PostChanges.builder()
                .type("post")
                .status("publish")
                .title("More states")
                .content(button.formatted("Again")
                        + "<!-- wp:button {\"style\":{\":focus\":{\"border\":{\"color\":\"#ff0000\"}}}} --><div"
                        + " class=\"wp-block-button\"><a class=\"wp-block-button__link wp-element-button\">Focus</a></div>"
                        + "<!-- /wp:button -->")
                .build()));
        List<ContentFilter> chain = Filters.ordered(contentFilters);
        String firstHtml = "<div class=\"wp-block-button wp-states-7c144459\"><a class=\"wp-block-button__link"
                + " wp-element-button\">Go</a></div><div class=\"wp-block-group is-layout-flex"
                + " wp-block-group-is-layout-flex wp-states-2c34406b\"><p class=\"wp-states-3131b124"
                + " wp-block-paragraph\">Phones</p></div>";
        String secondHtml = "<div class=\"wp-block-button wp-states-7c144459\"><a class=\"wp-block-button__link"
                + " wp-element-button\">Again</a></div><div class=\"wp-block-button wp-states-edf09036\"><a"
                + " class=\"wp-block-button__link wp-element-button\">Focus</a></div>";
        String hover = ".wp-states-7c144459 .wp-block-button__link:hover{color:#ffffff !important;background-color:"
                + "#000000 !important;background-image:unset !important;}";
        String tablet = "@media (480px < width <= 782px){.wp-states-3131b124{text-align:center !important;}}";
        String mobile = "@media (width <= 480px){.wp-states-2c34406b{padding-top:1em !important;}}";
        String focus = ".wp-states-edf09036 .wp-block-button__link:focus{border-color:#ff0000 !important;"
                + "border-style:solid;}";
        // one post per request
        assertThat(inRequest(() -> new String[] {renderPost(chain, first), storedCss()}))
                .containsExactly(firstHtml, hover + tablet + mobile);
        assertThat(inRequest(() -> new String[] {renderPost(chain, second), storedCss()}))
                .containsExactly(secondHtml, hover + focus);
        // two posts in one request: the shared rule is stored once, in first-added order
        assertThat(inRequest(() -> new String[] {renderPost(chain, first), renderPost(chain, second), storedCss()}))
                .containsExactly(firstHtml, secondHtml, hover + tablet + mobile + focus);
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

    // every support composed on the front page

    @Inject
    RenderedAssets renderedAssets;

    /**
     * Two stored posts with mixed supports (elements, a flex and a classic flow layout, duotone presets and custom
     * colours on images, custom CSS, viewport visibility, a state, block-level presets), rendered through the content
     * chain inside a request, and the page's head and footer from the {@link RenderedAssets} bean, as the front page
     * prints them. One post per request: counters start at 1; two posts in one request: the elements, duotone and
     * preset classes continue, the head and footer hold both posts' output once. The expected text is WordPress
     * 7.1.3's single-post page on the classic harness theme (the parity driver's {@code page} function; the two posts'
     * contents concatenated give the request with both), {@code /supports-cases/front-page-mixed.json}.
     */
    @Test
    void mixedSupportsPostOnTheFrontPage() throws Exception {
        JsonNode recorded = FrontPage.load();
        // an administrator keeps the custom CSS on save
        UserId administrator = Members.create(dataSource, "administrator");
        PostSnapshot first = asUser(
                administrator,
                () -> posts.create(PostChanges.builder()
                        .type("post")
                        .status("publish")
                        .title("Mixed")
                        .content(recorded.path("first").asText())
                        .build()));
        PostSnapshot second = asUser(
                administrator,
                () -> posts.create(PostChanges.builder()
                        .type("post")
                        .status("publish")
                        .title("More mixed")
                        .content(recorded.path("second").asText())
                        .build()));
        assertThat(List.of(first.content(), second.content()))
                .containsExactly(
                        recorded.path("first").asText(), recorded.path("second").asText());
        List<ContentFilter> chain = Filters.ordered(contentFilters);
        JsonNode pages = recorded.path("pages");
        // one post per request
        assertThat(inRequest(() -> page(renderPost(chain, first)))).containsExactly(page(pages.path("A")));
        assertThat(inRequest(() -> page(renderPost(chain, second)))).containsExactly(page(pages.path("B")));
        // two posts in one request, the page asking once after both
        assertThat(inRequest(() -> page(renderPost(chain, first) + renderPost(chain, second))))
                .containsExactly(page(pages.path("AB")));
    }

    /** The rendered HTML with the page's head and footer markup. */
    private String[] page(String html) {
        return new String[] {html, renderedAssets.lateHeadMarkup(), renderedAssets.footerMarkup()};
    }

    private static String[] page(JsonNode recorded) {
        return new String[] {
            recorded.path("html").asText(),
            recorded.path("head").asText(),
            recorded.path("footer").asText()
        };
    }

    /** WordPress's pages of {@code /supports-cases/front-page-mixed.json}. */
    static final class FrontPage {

        private FrontPage() {}

        static JsonNode load() {
            String resource = "supports-cases/front-page-mixed.json";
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
}
