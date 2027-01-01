package org.quarkword.restwp.deployment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.ContextNotActiveException;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteContext;
import org.quarkword.core.theme.ActiveTheme;
import org.quarkword.core.theme.GlobalStylesData;
import org.quarkword.core.theme.ThemeInfo;
import org.quarkword.core.theme.ThemeSupportSet;
import org.quarkword.core.theme.Themes;

/**
 * Global styles data for the global styles routes' tests, as the global styles module answers it for QuarkWord's own
 * test themes: each theme's own settings and styles (its theme.json values; the core data WordPress merges in is left
 * out), its style variations as WordPress lists them (php run of the routes), the theme file links WordPress resolves
 * for them (the child's own background from its own folder, the others from the parent's), and a post's content read
 * as user data when it is flagged as such; for the editor settings' tests, each theme's merged settings (own lists
 * standing for the default origin's, the theme's and a user's palette over them, the flags as WordPress merges them),
 * its editor entries and the duotone entries, of own CSS; the user post is the one a site option names. The active
 * theme is the site's {@code stylesheet} option, through {@link Installed}.
 */
@Alternative
@Priority(1)
@ApplicationScoped
public class FakeGlobalStylesData implements GlobalStylesData {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    /**
     * The installed test themes: block themes, a child, two classic themes (one declaring the classic preset supports
     * and editor styles), a hostile theme and one of 500 variations.
     */
    static final List<String> THEMES =
            List.of("qwrest", "qwrestkid", "quarkword", "qwedclassic", "qwgshostile", "qwmany");

    /** The site option that gives the active theme's merged settings a user palette, as a user post's would. */
    static final String USER_PALETTE = "qw_test_user_palette";

    /** The site option naming the site's user global styles post, as the global styles module seeds one. */
    static final String USER_POST = "qw_test_user_post";

    /** The own lists standing for the default origin's presets (no core data). */
    static final String DEFAULT_PALETTE = "[{\"name\":\"Own Grey\",\"slug\":\"own-grey\",\"color\":\"#888888\"}]";

    static final String DEFAULT_GRADIENTS =
            "[{\"name\":\"Own Fade\",\"gradient\":\"linear-gradient(#000,#fff)\",\"slug\":\"own-fade\"}]";

    static final String DEFAULT_FONT_SIZES = "[{\"name\":\"Own Small\",\"slug\":\"own-small\",\"size\":\"10px\"}]";

    static final String DEFAULT_SPACING = "[{\"name\":\"Own Step\",\"slug\":\"own-step\",\"size\":\"1rem\"}]";

    /** The user palette {@link #USER_PALETTE} adds, the custom origin's. */
    static final String USER_COLORS = "[{\"slug\":\"mine\",\"color\":\"#00ff00\",\"name\":\"Mine\"}]";

    /** {@code qwedclassic}'s classic palette and font sizes, as the theme origin holds them. */
    static final String CLASSIC_COLORS = "[{\"name\":\"Ink\",\"slug\":\"qwgs-ink\",\"color\":\"#101010\"},"
            + "{\"name\":\"Paper\",\"slug\":\"qwgs-paper\",\"color\":\"#fafafa\"}]";

    /** {@code qwedclassic}'s declared font sizes, the support's argument. */
    static final String CLASSIC_SIZES_DECLARED =
            "[{\"name\":\"Tiny\",\"slug\":\"tiny\",\"size\":9}," + "{\"name\":\"Huge\",\"slug\":\"huge\",\"size\":40}]";

    static final String CLASSIC_FONT_SIZES = "[{\"name\":\"Tiny\",\"slug\":\"tiny\",\"size\":\"9px\"},"
            + "{\"name\":\"Huge\",\"slug\":\"huge\",\"size\":\"40px\"}]";

    static final String REST_SETTINGS = "{\"color\":{\"palette\":{\"theme\":[{\"slug\":\"base\",\"color\":\"#ffffff\","
            + "\"name\":\"Base\"},{\"slug\":\"contrast\",\"color\":\"#111111\",\"name\":\"Contrast\"}]}},"
            + "\"layout\":{\"contentSize\":\"640px\",\"wideSize\":\"1100px\"}}";

    static final String REST_STYLES = "{\"blocks\":{\"core/group\":{\"background\":{\"backgroundImage\":{\"url\":"
            + "\"file:./assets/group.png\"}}}}}";

    static final String KID_SETTINGS =
            "{\"color\":{\"palette\":{\"theme\":[{\"slug\":\"kid\",\"color\":\"#00aa00\",\"name\":\"Kid\"}]}}}";

    static final String KID_STYLES = "{\"blocks\":{\"core/group\":{\"background\":{\"backgroundImage\":{\"url\":"
            + "\"file:./assets/group.png\"}}}},\"color\":{\"background\":\"#fafafa\"},\"background\":"
            + "{\"backgroundImage\":{\"url\":\"file:./assets/bg.png\"}}}";

    static final String CLASSIC_SETTINGS = "{\"color\":{\"defaultPalette\":true}}";

    /** The parent's four variations, in WordPress's order (php run of the variations route on the parent). */
    static final String REST_VARIATIONS = "[{\"version\":3,\"title\":\"Night\",\"settings\":{\"color\":{\"palette\":"
            + "{\"theme\":[{\"slug\":\"base\",\"color\":\"#000000\",\"name\":\"Base\"},{\"slug\":\"contrast\","
            + "\"color\":\"#eeeeee\",\"name\":\"Contrast\"}]}}},\"styles\":{\"color\":{\"background\":\"#000000\","
            + "\"text\":\"#eeeeee\"}}},{\"version\":3,\"title\":\"Day\",\"settings\":{\"color\":{\"palette\":"
            + "{\"theme\":[{\"slug\":\"base\",\"color\":\"#fffff0\",\"name\":\"Base\"},{\"slug\":\"contrast\","
            + "\"color\":\"#222222\",\"name\":\"Contrast\"}]}}},\"styles\":{\"color\":{\"background\":\"#fffff0\"},"
            + "\"background\":{\"backgroundImage\":{\"url\":\"file:./assets/day.png\"}}}},{\"version\":3,\"title\":"
            + "\"Warm\",\"settings\":{\"color\":{\"palette\":{\"theme\":[{\"slug\":\"base\",\"color\":\"#fff4e6\","
            + "\"name\":\"Base\"},{\"slug\":\"contrast\",\"color\":\"#4a2000\",\"name\":\"Contrast\"}]}}}},"
            + "{\"version\":3,\"title\":\"Serif\",\"slug\":\"serif\",\"settings\":{\"typography\":{\"fontFamilies\":"
            + "{\"theme\":[{\"name\":\"QW Serif\",\"slug\":\"qw-serif\",\"fontFamily\":\"Georgia, serif\"}]}}}}]";

    /** The child's own variation, listed after the parent's. */
    static final String KID_VARIATION =
            "{\"version\":3,\"title\":\"Kid Dark\",\"styles\":{\"color\":{\"background\":\"#003300\",\"text\":"
                    + "\"#ccffcc\"}}}";

    /** The hostile theme's styles: values closing a script or style element, a rule break. */
    static final String HOSTILE_STYLES = "{\"color\":{\"text\":\"</script><script>alert(1)</script>\",\"background\":"
            + "\"red;}body{x:1\"},\"css\":\"a{}</style><script>alert(2)</script>\",\"typography\":{\"fontFamily\":"
            + "\"x</style><style>y\"},\"blocks\":{\"core/group\":{\"color\":{\"background\":\"</style>\"}}}}";

    @Inject
    Themes themes;

    @Inject
    SiteContext site;

    @Override
    public ThemeStyles themeStyles() {
        return switch (active()) {
            case "qwrest" -> styles(REST_SETTINGS, REST_STYLES);
            case "qwrestkid" -> styles(KID_SETTINGS, KID_STYLES);
            case "qwgshostile" -> new ThemeStyles(hostileSettings(), json(HOSTILE_STYLES));
            case "quarkword" -> styles(CLASSIC_SETTINGS, "{}");
            default -> styles("{}", "{}");
        };
    }

    @Override
    public List<JsonNode> styleVariations() {
        List<JsonNode> variations = new ArrayList<>();
        switch (active()) {
            case "qwrest" -> json(REST_VARIATIONS).forEach(variations::add);
            case "qwrestkid" -> {
                json(REST_VARIATIONS).forEach(variations::add);
                variations.add(json(KID_VARIATION));
            }
            case "qwmany" -> {
                for (int i = 0; i < 500; i++) {
                    variations.add(json(String.format(
                            "{\"version\":3,\"title\":\"V%d\",\"styles\":{\"color\":{\"text\":\"#%06x\"}}}", i, i)));
                }
            }
            default -> {}
        }
        return variations;
    }

    /** The site's user global styles post: the id the site option {@link #USER_POST} holds, else none. */
    @Override
    public Optional<PostId> userPostId() {
        try {
            if (!site.isResolved()) {
                return Optional.empty();
            }
            long id = site.options().get(USER_POST).map(JsonNode::asLong).orElse(0L);
            return id > 0 ? Optional.of(PostId.of(id)) : Optional.empty();
        } catch (ContextNotActiveException outside) {
            return Optional.empty();
        }
    }

    /** The content's settings and styles when it decodes to an object flagged as user data; two empty objects else. */
    @Override
    public ThemeStyles userStyles(String postContent) {
        JsonNode decoded;
        try {
            decoded = MAPPER.readTree(postContent);
        } catch (IOException | RuntimeException undecodable) {
            decoded = null;
        }
        if (decoded == null
                || !decoded.isObject()
                || !decoded.path("isGlobalStylesUserThemeJSON").asBoolean(false)) {
            return new ThemeStyles(NODES.objectNode(), NODES.objectNode());
        }
        return new ThemeStyles(object(decoded.get("settings")), object(decoded.get("styles")));
    }

    /**
     * The merged settings of the active theme: the own default lists, the theme's palette (its child's replacing the
     * parent's), the classic theme's palette and font sizes, the user palette when {@link #USER_PALETTE} is set, and
     * the flags as WordPress's merged settings hold them for the test themes; the hostile theme's flags turned the
     * other way, with its 5,000 colours.
     */
    @Override
    public JsonNode globalSettings() {
        String theme = active();
        ObjectNode settings = NODES.objectNode();
        settings.put("appearanceTools", false);
        ObjectNode color = settings.putObject("color");
        boolean hostile = theme.equals("qwgshostile");
        color.put("custom", !hostile);
        color.put("customDuotone", true);
        color.put("customGradient", !hostile);
        color.put("defaultPalette", true);
        color.putObject("gradients").set("default", json(DEFAULT_GRADIENTS));
        ObjectNode palette = color.putObject("palette");
        palette.set("default", json(DEFAULT_PALETTE));
        switch (theme) {
            case "qwrest" -> palette.set("theme", themeStyles().settings().at("/color/palette/theme"));
            case "qwrestkid" -> palette.set("theme", json(KID_SETTINGS).at("/color/palette/theme"));
            case "qwedclassic" -> palette.set("theme", json(CLASSIC_COLORS));
            case "qwgshostile" -> palette.set("theme", hostileSettings().at("/color/palette/theme"));
            default -> {}
        }
        if (userPalette()) {
            palette.set("custom", json(USER_COLORS));
        }
        ObjectNode spacing = settings.putObject("spacing");
        spacing.put("customSpacingSize", !hostile);
        spacing.set("padding", NODES.booleanNode(hostile));
        spacing.set("units", hostile ? json("[\"px\",\"em\"]") : NODES.booleanNode(false));
        spacing.putObject("spacingSizes").set("default", json(DEFAULT_SPACING));
        ObjectNode typography = settings.putObject("typography");
        typography.put("customFontSize", !hostile);
        typography.put("lineHeight", hostile);
        ObjectNode sizes = typography.putObject("fontSizes");
        sizes.set("default", json(DEFAULT_FONT_SIZES));
        if (theme.equals("qwedclassic")) {
            sizes.set("theme", json(CLASSIC_FONT_SIZES));
        }
        if (theme.equals("qwrest") || theme.equals("qwrestkid")) {
            settings.putObject("layout").put("contentSize", "640px").put("wideSize", "1100px");
        }
        return settings;
    }

    private boolean userPalette() {
        try {
            return site.isResolved()
                    && site.options()
                            .get(USER_PALETTE)
                            .map(JsonNode::asText)
                            .orElse("")
                            .equals("1");
        } catch (ContextNotActiveException outside) {
            return false;
        }
    }

    @Override
    public boolean resolved() {
        return true;
    }

    /**
     * The {@code file:./} background images of the document's root, then of its blocks, each a file of the active
     * theme's folder: for the child its own {@code bg.png}, every other file its parent's, as WordPress resolves them.
     */
    @Override
    public List<ThemeFileLink> themeFileLinks(JsonNode data, String siteUrl) {
        List<ThemeFileLink> links = new ArrayList<>();
        JsonNode styles = data.path("styles");
        link(styles.path("background"), "styles.background.backgroundImage.url", siteUrl, links);
        styles.path("blocks")
                .properties()
                .forEach(block -> link(
                        block.getValue().path("background"),
                        "styles.blocks." + block.getKey() + ".background.backgroundImage.url",
                        siteUrl,
                        links));
        return links;
    }

    private void link(JsonNode background, String target, String siteUrl, List<ThemeFileLink> links) {
        JsonNode url = background.path("backgroundImage").path("url");
        if (!url.isTextual() || !url.textValue().startsWith("file:./")) {
            return;
        }
        String path = url.textValue().substring("file:./".length());
        String stylesheet = active();
        String folder = stylesheet.equals("qwrestkid") && !path.equals("assets/bg.png")
                ? "qwrest"
                : stylesheet.equals("qwrestkid") ? "qwrestkid" : stylesheet;
        links.add(new ThemeFileLink(url.textValue(), target, siteUrl + "/wp-content/themes/" + folder + "/" + path));
    }

    /**
     * The editor entries of the active theme: for the block themes three own entries then the custom CSS entry, for
     * the hostile theme a custom CSS closing its element, for the others the empty custom CSS entry alone.
     */
    @Override
    public List<EditorStyleEntry> editorGlobalStyles(String siteUrl) {
        return switch (active()) {
            case "qwrest", "qwrestkid" ->
                List.of(
                        new EditorStyleEntry(":root{--qw-test:1}", "presets", true),
                        new EditorStyleEntry(".has-base-color{color:#ffffff}", "presets", true),
                        new EditorStyleEntry("body{background:url('" + siteUrl + "/x.png')}", "theme", true),
                        new EditorStyleEntry(userPalette() ? "p{margin:0}" : "", "user", true));
            case "qwgshostile" -> List.of(new EditorStyleEntry("a{}</style><script>alert(2)</script>", "user", true));
            default -> List.of(new EditorStyleEntry("", "user", true));
        };
    }

    /** Own SVG filters and variables, the same for every theme. */
    @Override
    public EditorDuotone editorDuotone() {
        return new EditorDuotone(
                "<svg class=\"qw-test\"></svg>", ":root{--wp--preset--duotone--qw:url(#wp-duotone-qw);}");
    }

    @Override
    public FontElements iframeFontElements(String siteUrl) {
        return new FontElements("", "");
    }

    private String active() {
        return themes.active().stylesheet();
    }

    /** The hostile theme's settings: a palette of 5,000 own colours. */
    private static JsonNode hostileSettings() {
        ObjectNode settings = NODES.objectNode();
        ArrayNode palette = settings.putObject("color").putObject("palette").putArray("theme");
        for (int i = 0; i < 5000; i++) {
            palette.addObject()
                    .put("slug", "h" + i)
                    .put("color", String.format("#%06x", i))
                    .put("name", "H" + i);
        }
        return settings;
    }

    private static ThemeStyles styles(String settings, String styles) {
        return new ThemeStyles(json(settings), json(styles));
    }

    private static JsonNode object(JsonNode value) {
        return value != null && value.isObject() ? value.deepCopy() : NODES.objectNode();
    }

    static JsonNode json(String text) {
        try {
            return MAPPER.readTree(text);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * The installed test themes, each site's active one read from its {@code stylesheet} option ({@code quarkword}
     * when the option names none of them); {@code qwrestkid} is a child of {@code qwrest}.
     */
    @Alternative
    @Priority(1)
    @ApplicationScoped
    public static class Installed implements Themes {

        private static final Map<String, ActiveTheme> ACTIVE = actives();

        @Inject
        SiteContext site;

        @Override
        public List<ThemeInfo> installed() {
            return ACTIVE.values().stream().map(ActiveTheme::theme).toList();
        }

        @Override
        public Optional<ThemeInfo> find(String stylesheet) {
            return Optional.ofNullable(ACTIVE.get(stylesheet)).map(ActiveTheme::theme);
        }

        @Override
        public ActiveTheme active() {
            try {
                if (!site.isResolved()) {
                    return ACTIVE.get("quarkword");
                }
                Optional<JsonNode> option = site.options().get("stylesheet");
                ActiveTheme named = option.isPresent() && option.get().isTextual()
                        ? ACTIVE.get(option.get().textValue())
                        : null;
                return named == null ? ACTIVE.get("quarkword") : named;
            } catch (ContextNotActiveException outside) {
                return ACTIVE.get("quarkword");
            }
        }

        private static Map<String, ActiveTheme> actives() {
            Map<String, ActiveTheme> actives = new LinkedHashMap<>();
            ThemeInfo parent = theme("qwrest", "qwrest", true);
            for (String stylesheet : THEMES) {
                boolean block = !stylesheet.equals("quarkword") && !stylesheet.equals("qwedclassic");
                ThemeInfo theme = stylesheet.equals("qwrest")
                        ? parent
                        : theme(stylesheet, stylesheet.equals("qwrestkid") ? "qwrest" : stylesheet, block);
                ThemeSupportSet.Builder supports = ThemeSupportSet.builder().base();
                if (block) {
                    supports.blockThemeDefaults(true);
                }
                if (stylesheet.equals("qwedclassic")) {
                    supports.add("wp-block-styles", List.of());
                    supports.add("editor-color-palette", List.of(json(CLASSIC_COLORS)));
                    supports.add("editor-font-sizes", List.of(json(CLASSIC_SIZES_DECLARED)));
                    supports.add("editor-styles", List.of());
                }
                Optional<ThemeInfo> parentOf = stylesheet.equals("qwrestkid") ? Optional.of(parent) : Optional.empty();
                actives.put(stylesheet, new ActiveTheme(theme, parentOf, supports.build(), OptionalInt.empty()));
            }
            return java.util.Collections.unmodifiableMap(actives);
        }

        private static ThemeInfo theme(String stylesheet, String template, boolean block) {
            return new ThemeInfo(
                    stylesheet,
                    template,
                    Map.of("Name", stylesheet),
                    Map.of("Name", stylesheet),
                    NODES.arrayNode(),
                    block,
                    block,
                    Optional.empty(),
                    Optional.empty());
        }
    }
}
