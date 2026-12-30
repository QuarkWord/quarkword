package org.quarkword.lib.wpthemejson;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;

/**
 * The theme file links of a resolution ({@code get_resolved_theme_uris}): one per {@code file:./} background image of
 * the root, then of each block in the data's order, each with the reference as written, the path it was found at and
 * the URL it resolves to. Expected values are WordPress's for the same own data.
 */
class ThemeFileUrisTest {

    private static final String THEME_DIR = "http://example.org/wp-content/themes/qwrest/";

    /** A user's styles: a root image, two block images, an image with odd characters, ignored values. */
    private static final String USER = "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"styles\":{\"background\":"
            + "{\"backgroundImage\":{\"url\":\"file:./assets/user.png\"}},\"blocks\":{\"core/group\":{\"background\":"
            + "{\"backgroundImage\":{\"url\":\"file:./assets/group.png\"}}},\"core/paragraph\":{\"background\":"
            + "{\"backgroundImage\":{\"url\":\"https://example.com/x.png\"}}},\"core/cover\":{\"background\":"
            + "{\"backgroundImage\":{\"url\":\"file:./a b<i>'q.png\"}}},\"core/columns\":{\"background\":"
            + "{\"backgroundImage\":{\"url\":\"file:./file:./twice.png\"}}},\"core/quote\":{\"background\":"
            + "{\"backgroundImage\":{\"url\":7}}}}}}";

    private static final List<ThemeFileUris.Link> USER_LINKS = List.of(
            new ThemeFileUris.Link(
                    "file:./assets/user.png", "styles.background.backgroundImage.url", THEME_DIR + "assets/user.png"),
            new ThemeFileUris.Link(
                    "file:./assets/group.png",
                    "styles.blocks.core/group.background.backgroundImage.url",
                    THEME_DIR + "assets/group.png"),
            new ThemeFileUris.Link(
                    "file:./a b<i>'q.png",
                    "styles.blocks.core/cover.background.backgroundImage.url",
                    THEME_DIR + "a%20bi'q.png"),
            new ThemeFileUris.Link(
                    "file:./file:./twice.png",
                    "styles.blocks.core/columns.background.backgroundImage.url",
                    THEME_DIR + "twice.png"));

    @Test
    void linksNameTargetAndHref() {
        List<String> asked = new ArrayList<>();
        UnaryOperator<String> uri = rest -> {
            asked.add(rest);
            return THEME_DIR + rest;
        };
        assertThat(ThemeFileUris.links(SanitizerTest.json(USER), uri)).isEqualTo(USER_LINKS);
        // every file:./ is removed before the theme file is asked for
        assertThat(asked).containsExactly("assets/user.png", "assets/group.png", "a b<i>'q.png", "twice.png");
    }

    @Test
    void linksOfADocumentAreThoseOfItsData() {
        ThemeJsonEnvironment environment = ThemeJsonEnvironment.of(
                        List.of(
                                new BlockTypeData("core/group", null, null, List.of()),
                                new BlockTypeData("core/paragraph", null, null, List.of()),
                                new BlockTypeData("core/cover", null, null, List.of()),
                                new BlockTypeData("core/columns", null, null, List.of()),
                                new BlockTypeData("core/quote", null, null, List.of())),
                        PhpSanitizeTitle.ascii())
                .withLimits(UserDataLimits.none());
        ThemeJson user = environment.create(SanitizerTest.json(USER), Origin.CUSTOM);
        assertThat(ThemeFileUris.links(user, rest -> THEME_DIR + rest)).isEqualTo(USER_LINKS);
        // the same targets and URLs as the resolution writes
        ThemeJson resolved = ThemeFileUris.resolve(user, rest -> THEME_DIR + rest);
        assertThat(resolved.rawData()
                        .at("/styles/background/backgroundImage/url")
                        .asText())
                .isEqualTo(USER_LINKS.get(0).href());
        assertThat(resolved.rawData()
                        .at("/styles/blocks/core~1group/background/backgroundImage/url")
                        .asText())
                .isEqualTo(USER_LINKS.get(1).href());
        assertThat(resolved.rawData()
                        .at("/styles/blocks/core~1cover/background/backgroundImage/url")
                        .asText())
                .isEqualTo(USER_LINKS.get(2).href());
        assertThat(resolved.rawData()
                        .at("/styles/blocks/core~1columns/background/backgroundImage/url")
                        .asText())
                .isEqualTo(USER_LINKS.get(3).href());
    }

    /**
     * Hostile references stay data: the URL is the theme folder joined with the rest as {@code get_theme_file_uri}
     * joins it (an empty or {@code 0} rest gives the folder itself), then escaped; WordPress's answers for the same
     * user data.
     */
    @Test
    void hostileReferencesAreEscapedAsWordPressEscapesThem() {
        String folder = "http://example.org/wp-content/themes/qwrest";
        UnaryOperator<String> uri = rest -> {
            int start = 0;
            while (start < rest.length() && rest.charAt(start) == '/') {
                start++;
            }
            String name = rest.substring(start);
            return name.isEmpty() || name.equals("0") ? folder : folder + "/" + name;
        };
        String[][] blocks = {
            {"core/group", "file:./assets/%00x.png"},
            {"core/paragraph", "file:./assets/a\\u0000b.png"},
            {"core/cover", "file:./javascript:alert(1)"},
            {"core/columns", "file:./\\\\..\\\\x.png"},
            {"core/quote", "file:./"},
            {"core/image", "file:./0"},
            {"core/heading", "file:.//assets/bg.png"},
            {"core/list", "file:./assets/bg.png?x=<y>"}
        };
        StringBuilder json = new StringBuilder("{\"styles\":{\"background\":{\"backgroundImage\":{\"url\":"
                + "\"file:./../../../wp-config.php\"}},\"blocks\":{");
        for (int i = 0; i < blocks.length; i++) {
            json.append(i == 0 ? "" : ",")
                    .append('"')
                    .append(blocks[i][0])
                    .append("\":{\"background\":{\"backgroundImage\":{\"url\":\"")
                    .append(blocks[i][1])
                    .append("\"}}}");
        }
        json.append("}}}");
        List<ThemeFileUris.Link> links = ThemeFileUris.links(SanitizerTest.json(json.toString()), uri);
        assertThat(links)
                .extracting(ThemeFileUris.Link::href)
                .containsExactly(
                        folder + "/../../../wp-config.php",
                        folder + "/assets/%00x.png",
                        folder + "/assets/ab.png",
                        folder + "/javascript:alert(1)",
                        folder + "/..x.png",
                        folder,
                        folder,
                        folder + "/assets/bg.png",
                        folder + "/assets/bg.png?x=y");
        assertThat(links)
                .extracting(ThemeFileUris.Link::name)
                .containsExactly(
                        "file:./../../../wp-config.php",
                        "file:./assets/%00x.png",
                        "file:./assets/a\u0000b.png",
                        "file:./javascript:alert(1)",
                        "file:./\\..\\x.png",
                        "file:./",
                        "file:./0",
                        "file:.//assets/bg.png",
                        "file:./assets/bg.png?x=<y>");
        assertThat(links.get(8).target()).isEqualTo("styles.blocks.core/list.background.backgroundImage.url");
    }

    @Test
    void noStylesNoLinks() {
        UnaryOperator<String> uri = rest -> THEME_DIR + rest;
        assertThat(ThemeFileUris.links(SanitizerTest.json("{\"version\":3}"), uri))
                .isEmpty();
        assertThat(ThemeFileUris.links(SanitizerTest.json("[]"), uri)).isEmpty();
        assertThat(ThemeFileUris.links(SanitizerTest.json("{\"styles\":{\"blocks\":[1,2]}}"), uri))
                .isEmpty();
        assertThat(ThemeFileUris.links(
                        SanitizerTest.json(
                                "{\"styles\":{\"background\":{\"backgroundImage\":{\"url\":\"file:./x.png\"}}}}"),
                        rest -> null))
                .containsExactly(new ThemeFileUris.Link("file:./x.png", "styles.background.backgroundImage.url", ""));
        assertThatNullPointerException().isThrownBy(() -> ThemeFileUris.links((ThemeJson) null, uri));
    }
}
