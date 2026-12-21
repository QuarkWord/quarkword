package org.quarkword.restwp.deployment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.ContextNotActiveException;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import org.quarkword.core.SiteContext;
import org.quarkword.core.theme.ActiveTheme;
import org.quarkword.core.theme.ThemeInfo;
import org.quarkword.core.theme.ThemeSupportSet;
import org.quarkword.core.theme.Themes;

/**
 * Installed themes for the themes routes' tests, as a theme module would answer them: ten of QuarkWord's own test
 * themes with the header values, display values and supports WordPress gives them, and each site's active theme read
 * from its {@code stylesheet} option ({@code qwa-classic} when the option names none of them).
 */
@Alternative
@Priority(1)
@ApplicationScoped
public class FixedThemes implements Themes {

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    static final ThemeInfo BLOCK = theme(
            "qwa-block",
            "qwa-block",
            headers("QWA Block", "", "", "", "", "0.7", "qwa-block", "", ""),
            display("QWA Block", "", "", "Anonymous", "", "full-site-editing"),
            texts("full-site-editing"),
            true,
            Optional.empty());

    static final ThemeInfo CHILD2 = theme(
            "qwa-child2",
            "qwa-block",
            headers("QWA Child Two", "", "", "", "", "5.0", "qwa-child2", "", ""),
            display("QWA Child Two", "", "", "Anonymous", "", ""),
            texts(),
            true,
            Optional.empty());

    static final ThemeInfo CLASSIC = theme(
            "qwa-classic",
            "qwa-classic",
            headers("QWA Classic", "", "", "", "", "2.0", "qwa-classic", "", ""),
            display("QWA Classic", "", "", "Anonymous", "", ""),
            texts(),
            false,
            Optional.empty());

    static final ThemeInfo NESTED = theme(
            "qwa-group/qwa-nested",
            "qwa-group/qwa-nested",
            headers("QWA Nested", "", "", "", "", "1.1", "", "", ""),
            display("QWA Nested", "", "", "Anonymous", "", ""),
            texts(),
            false,
            Optional.empty());

    static final ThemeInfo HEADERS = theme(
            "qwa-headers",
            "qwa-headers",
            headers(
                    "QWA <em>Headers</em> alert(1) link",
                    "",
                    "It's \"quoted\" -- with <strong>strong</strong>  and <a href=\"https://e.x\">a link</a>",
                    "Jo <a href=\"https://example.com\">Doe</a> bold",
                    "https://example.com/a%20b?x=y",
                    "1.0 beta",
                    "qwa-headers",
                    "6.5",
                    "7.4"),
            display(
                    "QWA <em>Headers</em> alert(1) link",
                    "",
                    "It&#8217;s &#8220;quoted&#8221; &#8212; with <strong>strong</strong>  and"
                            + " <a href=\"https://e.x\">a link</a>",
                    "<a href=\"https://example.com/a%20b?x=y\">Jo <a href=\"https://example.com\">Doe</a> bold</a>",
                    "https://example.com/a%20b?x=y",
                    "blog, one-column, wide-blocks, blog, custom-colors"),
            tagsWithGaps(),
            false,
            Optional.empty());

    /** A classic theme that also has {@code templates/index.html}: a block theme without a {@code theme.json}. */
    static final ThemeInfo HYBRID = new ThemeInfo(
            "qwa-hybrid",
            "qwa-hybrid",
            headers("QWA Hybrid", "", "", "", "", "", "", "", ""),
            display("QWA Hybrid", "", "", "Anonymous", "", ""),
            texts(),
            true,
            false,
            Optional.empty(),
            Optional.empty());

    static final ThemeInfo NONAME = theme(
            "qwa-noname",
            "qwa-noname",
            headers("", "", "", "Nobody", "", "1", "", "", ""),
            display("qwa-noname", "", "", "Nobody", "", ""),
            texts(),
            false,
            Optional.empty());

    static final ThemeInfo SUP = theme(
            "qwa-sup",
            "qwa-sup",
            headers("QWA Supports", "", "", "", "", "1.2", "", "", ""),
            display("QWA Supports", "", "", "Anonymous", "", ""),
            texts(),
            false,
            Optional.of("screenshot.png"));

    static final ThemeInfo ACCENT = theme(
            "qwa-\u00e9",
            "qwa-\u00e9",
            headers("QWA Accent", "", "", "", "", "", "", "", ""),
            display("QWA Accent", "", "", "Anonymous", "", ""),
            texts(),
            false,
            Optional.empty());

    /** A classic theme whose only call is {@code add_theme_support('align-wide', 1, 2)}. */
    static final ThemeInfo WIDE = theme(
            "qwa-wide",
            "qwa-wide",
            headers("QWA Wide", "", "", "", "", "", "", "", ""),
            display("QWA Wide", "", "", "Anonymous", "", ""),
            texts(),
            false,
            Optional.empty());

    /** The installed themes in WordPress's discovery order (by directory name). */
    static final List<ThemeInfo> INSTALLED =
            List.of(BLOCK, CHILD2, CLASSIC, NESTED, HEADERS, HYBRID, NONAME, SUP, WIDE, ACCENT);

    private static final Map<String, ActiveTheme> ACTIVE = actives();

    @Inject
    SiteContext site;

    @Override
    public List<ThemeInfo> installed() {
        return INSTALLED;
    }

    @Override
    public Optional<ThemeInfo> find(String stylesheet) {
        return INSTALLED.stream()
                .filter(theme -> theme.stylesheet().equals(stylesheet))
                .findFirst();
    }

    @Override
    public ActiveTheme active() {
        try {
            if (!site.isResolved()) {
                return ACTIVE.get(CLASSIC.stylesheet());
            }
            Optional<JsonNode> option = site.options().get("stylesheet");
            ActiveTheme named = option.isPresent() && option.get().isTextual()
                    ? ACTIVE.get(option.get().textValue())
                    : null;
            return named == null ? ACTIVE.get(CLASSIC.stylesheet()) : named;
        } catch (ContextNotActiveException e) {
            return ACTIVE.get(CLASSIC.stylesheet());
        }
    }

    private static Map<String, ActiveTheme> actives() {
        Map<String, ActiveTheme> actives = new LinkedHashMap<>();
        for (ThemeInfo theme : INSTALLED) {
            ThemeSupportSet.Builder supports = ThemeSupportSet.builder().base();
            if (theme.blockTheme()) {
                supports.blockThemeDefaults(true);
            }
            if (theme == SUP) {
                supportsOfSup(supports);
            }
            if (theme == WIDE) {
                supports.add("align-wide", List.of(NODES.numberNode(1), NODES.numberNode(2)));
            }
            Optional<ThemeInfo> parent = theme == CHILD2 ? Optional.of(BLOCK) : Optional.empty();
            actives.put(theme.stylesheet(), new ActiveTheme(theme, parent, supports.build(), OptionalInt.empty()));
        }
        return Map.copyOf(actives);
    }

    /** The sixteen calls of {@code qwa-sup}, in its order. */
    private static void supportsOfSup(ThemeSupportSet.Builder supports) {
        supports.add("post-thumbnails", List.of(texts("post")));
        supports.add("post-thumbnails", List.of(texts("page", "post")));
        supports.add("html5", List.of(texts("search-form", "gallery")));
        supports.add("html5", List.of(texts("gallery", "caption")));
        supports.add("post-formats", List.of(texts("aside", "bogus", "standard", "video")));
        ObjectNode logo = NODES.objectNode();
        logo.put("height", 100);
        logo.put("unlink-homepage-logo", true);
        logo.set("header-text", texts("site-title", "bad class!"));
        logo.put("extra", 1);
        supports.add("custom-logo", List.of(logo));
        supports.add("title-tag", List.of());
        supports.add("align-wide", List.of());
        ObjectNode red = NODES.objectNode();
        red.put("name", "Red");
        red.put("slug", "red");
        red.put("color", "#f00");
        supports.add("editor-color-palette", List.of(NODES.arrayNode().add(red)));
        ObjectNode big = NODES.objectNode();
        big.put("name", "Big");
        big.put("slug", "big");
        big.put("size", 40);
        supports.add("editor-font-sizes", List.of(NODES.arrayNode().add(big)));
        ObjectNode background = NODES.objectNode();
        background.put("default-color", "ffffff");
        supports.add("custom-background", List.of(background));
        ObjectNode header = NODES.objectNode();
        header.put("width", 1200);
        header.put("height", 300);
        supports.add("custom-header", List.of(header));
        supports.add("responsive-embeds", List.of());
        supports.add("disable-custom-colors", List.of());
        ObjectNode starter = NODES.objectNode();
        starter.putArray("posts");
        supports.add("starter-content", List.of(starter));
        supports.add("qwa-custom-feature", List.of(NODES.textNode("a"), NODES.textNode("b")));
    }

    private static ThemeInfo theme(
            String stylesheet,
            String template,
            Map<String, String> headers,
            Map<String, String> display,
            JsonNode tags,
            boolean blockTheme,
            Optional<String> screenshot) {
        return new ThemeInfo(
                stylesheet, template, headers, display, tags, blockTheme, blockTheme, screenshot, Optional.empty());
    }

    private static Map<String, String> headers(
            String name,
            String themeUri,
            String description,
            String author,
            String authorUri,
            String version,
            String textDomain,
            String requiresWp,
            String requiresPhp) {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Name", name);
        headers.put("ThemeURI", themeUri);
        headers.put("Description", description);
        headers.put("Author", author);
        headers.put("AuthorURI", authorUri);
        headers.put("Version", version);
        headers.put("Template", "");
        headers.put("Status", "publish");
        headers.put("TextDomain", textDomain);
        headers.put("DomainPath", "");
        headers.put("RequiresWP", requiresWp);
        headers.put("RequiresPHP", requiresPhp);
        headers.put("UpdateURI", "");
        return headers;
    }

    private static Map<String, String> display(
            String name, String themeUri, String description, String author, String authorUri, String tags) {
        Map<String, String> display = new LinkedHashMap<>();
        display.put("Name", name);
        display.put("ThemeURI", themeUri);
        display.put("Description", description);
        display.put("Author", author);
        display.put("AuthorURI", authorUri);
        display.put("Tags", tags);
        return display;
    }

    private static ArrayNode texts(String... values) {
        ArrayNode list = NODES.arrayNode();
        for (String value : values) {
            list.add(value);
        }
        return list;
    }

    /** {@code qwa-headers}' tags as WordPress keeps them: an array whose index 1 is gone. */
    private static ObjectNode tagsWithGaps() {
        ObjectNode tags = NODES.objectNode();
        tags.put("0", "blog");
        tags.put("2", "one-column");
        tags.put("3", "wide-blocks");
        tags.put("4", "blog");
        tags.put("5", "custom-colors");
        return tags;
    }
}
