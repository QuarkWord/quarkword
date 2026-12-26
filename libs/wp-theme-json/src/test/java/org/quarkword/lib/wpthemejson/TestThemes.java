package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.quarkword.testing.wporacle.OracleJson;

/**
 * The library's own test themes under {@code src/test/php/wp-content/themes}: QuarkWord's files, written for the
 * parity sessions; none holds WordPress or default theme text.
 */
final class TestThemes {

    static final Path DIR = Path.of("src/test/php/wp-content/themes");

    /** Every committed test theme. */
    static final List<String> OWN = List.of(
            "qwtj-full",
            "qwtj-gap-true",
            "qwtj-gap-false",
            "qwtj-gap-null",
            "qwtj-defaults",
            "qwtj-defaults-on",
            "qwtj-v1",
            "qwtj-v2",
            "qwtj-v2-scale",
            "qwtj-v3-scale",
            "qwtj-scale-odd",
            "qwtj-noversion",
            "qwtj-parent",
            "qwtj-child",
            "qwtj-child-nojson",
            "qwtj-child-v2",
            "qwtj-badjson",
            "qwtj-notobject",
            "qwtj-viewport",
            "qwtj-viewport-bad",
            "qwtj-empty",
            "qwtj-rootpad-off",
            "qwtj-rootpad-str",
            "qwtj-refs",
            "qwtj-classic",
            "qwtj-classic-json",
            "qwtj-child-fonts");

    /** The child themes; their parent is {@code qwtj-parent}. */
    static final Set<String> CHILDREN = Set.of("qwtj-child", "qwtj-child-nojson", "qwtj-child-v2", "qwtj-child-fonts");

    /** The classic themes: an {@code index.php} presence file instead of block templates. */
    static final Set<String> CLASSIC = Set.of("qwtj-classic", "qwtj-classic-json");

    private TestThemes() {}

    /** The hostile theme, written at test time by {@link #writeHostile}. */
    static final String HOSTILE = "qwtj-hostile";

    /**
     * Writes {@code qwtj-hostile} into the release tree's theme folder: a block theme whose theme.json holds values
     * that close rules and style elements, script URLs, unknown keys, a slugless preset, a 3,000-colour palette on one
     * block and a 40-level custom tree. Returns the theme's folder.
     */
    static synchronized Path writeHostile() throws IOException, InterruptedException {
        Path dir = GeneratedThemes.root().resolve(HOSTILE);
        Files.createDirectories(dir.resolve("templates"));
        Files.writeString(
                dir.resolve("style.css"),
                "/*\nTheme Name: QWTJ Hostile\nText Domain: " + HOSTILE + "\nVersion: 1.0\n*/\n",
                StandardCharsets.UTF_8);
        Files.writeString(
                dir.resolve("templates/index.html"),
                "<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->\n",
                StandardCharsets.UTF_8);
        Files.writeString(
                dir.resolve("theme.json"),
                OracleJson.MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(hostile()),
                StandardCharsets.UTF_8);
        return dir;
    }

    /** The hostile theme.json document. */
    static ObjectNode hostile() {
        ObjectNode doc = PhpArrays.NODES.objectNode();
        doc.put("version", 3);
        doc.putObject("unknownTop").put("x", 1);
        ObjectNode settings = doc.putObject("settings");
        settings.put("unknownSetting", true);
        ObjectNode color = settings.putObject("color");
        ArrayNode palette = color.putArray("palette");
        palette.addObject()
                .put("slug", "evil")
                .put("color", "red;}body{display:none")
                .put("name", "Evil");
        palette.addObject()
                .put("slug", "Evil Two")
                .put("color", "</style><script>alert(1)</script>")
                .put("name", "<b>x</b>");
        palette.addObject()
                .put("slug", "url")
                .put("color", "url(javascript:alert(1))")
                .put("name", "Url");
        palette.addObject().put("color", "#000").put("name", "noslug");
        color.put("custom", "yes");
        ObjectNode custom = settings.putObject("custom");
        custom.put("evil", "1px}</style><script>alert(2)</script>");
        ObjectNode deep = custom.putObject("deep");
        for (int i = 39; i > 0; i--) {
            deep = deep.putObject("k" + i);
        }
        deep.put("k0", "leaf");
        settings.putObject("layout").put("contentSize", "calc(100% - 1px)}x{").put("wideSize", "expression(alert(1))");
        settings.putObject("typography")
                .putArray("fontFamilies")
                .addObject()
                .put("slug", "q")
                .put("fontFamily", "\"A}B\", serif</style>")
                .put("name", "Q");
        ObjectNode blocks = settings.putObject("blocks");
        blocks.putObject("core/not-a-block")
                .putObject("color")
                .putArray("palette")
                .addObject()
                .put("slug", "z")
                .put("color", "#zzz")
                .put("name", "Z");
        ArrayNode huge = blocks.putObject("core/paragraph").putObject("color").putArray("palette");
        for (int i = 0; i < 3000; i++) {
            huge.addObject()
                    .put("slug", "c" + i)
                    .put("color", String.format(Locale.ROOT, "#%06x", i))
                    .put("name", "C" + i);
        }
        ObjectNode styles = doc.putObject("styles");
        styles.put("unknownStyle", "x");
        styles.putObject("color").put("text", "red;}body{color:blue").put("background", "url(javascript:alert(1))");
        styles.putObject("spacing").put("blockGap", "1rem;}x{y:z");
        styles.putObject("background").putObject("backgroundImage").put("url", "javascript:alert(1)");
        styles.put("css", "</style><script>alert(3)</script>body{}");
        ObjectNode elements = styles.putObject("elements");
        ObjectNode link = elements.putObject("link");
        link.putObject("color").put("text", "</style>");
        link.putObject(":hover").putObject("color").put("text", "x}y{");
        link.putObject(":bogus").putObject("color").put("text", "z");
        elements.putObject("bogus").putObject("color").put("text", "q");
        ObjectNode styleBlocks = styles.putObject("blocks");
        styleBlocks.putObject("core/not-a-block").putObject("color").put("text", "red");
        ObjectNode group = styleBlocks.putObject("core/group");
        group.put("css", "}</style>&{color:red}");
        group.putObject("color").put("text", "1px}");
        return doc;
    }
}
