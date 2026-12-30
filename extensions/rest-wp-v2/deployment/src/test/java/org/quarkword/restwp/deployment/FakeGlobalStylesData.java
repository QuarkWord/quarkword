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
 * as user data when it is flagged as such. The active theme is the site's {@code stylesheet} option, through
 * {@link Installed}.
 */
@Alternative
@Priority(1)
@ApplicationScoped
public class FakeGlobalStylesData implements GlobalStylesData {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    /** The installed test themes: block themes, a child, a classic theme, a hostile theme and one of 500 variations. */
    static final List<String> THEMES = List.of("qwrest", "qwrestkid", "quarkword", "qwgshostile", "qwmany");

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

    @Override
    public Optional<PostId> userPostId() {
        return Optional.empty();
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

    @Override
    public JsonNode globalSettings() {
        return NODES.objectNode();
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

    @Override
    public List<EditorStyleEntry> editorGlobalStyles(String siteUrl) {
        return List.of();
    }

    @Override
    public EditorDuotone editorDuotone() {
        return new EditorDuotone("", "");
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
                boolean block = !stylesheet.equals("quarkword");
                ThemeInfo theme = stylesheet.equals("qwrest")
                        ? parent
                        : theme(stylesheet, stylesheet.equals("qwrestkid") ? "qwrest" : stylesheet, block);
                ThemeSupportSet.Builder supports = ThemeSupportSet.builder().base();
                if (block) {
                    supports.blockThemeDefaults(true);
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
