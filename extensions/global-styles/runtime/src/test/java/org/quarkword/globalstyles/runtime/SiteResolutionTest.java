package org.quarkword.globalstyles.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.quarkword.core.PostId;
import org.quarkword.lib.wpthemejson.Origin;
import org.quarkword.lib.wpthemejson.PhpArrays;
import org.quarkword.lib.wpthemejson.UserContent;
import org.quarkword.lib.wpthemejson.UserDataLimits;
import org.quarkword.posts.SanitizeTitle;

/** A site's user origin read from its global styles post, over QuarkWord's own block theme. */
class SiteResolutionTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final ThemeBundle BLOCK = ThemeBundleTest.bundle(ThemeBundleTest.own("qwgs-block"));

    static Optional<SiteResolution.UserPost> post(String content) {
        return Optional.of(new SiteResolution.UserPost(PostId.of(7), content, Instant.parse("2026-01-01T00:00:00Z")));
    }

    private static SiteResolution resolve(String content) {
        return SiteResolution.of(BLOCK, post(content), false);
    }

    @Test
    void withoutAPostTheUserOriginIsEmpty() {
        SiteResolution site = SiteResolution.of(BLOCK, Optional.empty(), true);
        assertThat(site.user().origin()).isEqualTo(Origin.CUSTOM);
        assertThat(site.user().rawData().toString()).isEqualTo("{\"version\":3}");
        assertThat(site.userPostId()).isEmpty();
        assertThat(site.settings()).isEqualTo(BLOCK.mergedUpToTheme().settings());
        assertThat(site.merged(Origin.THEME)).isSameAs(BLOCK.mergedUpToTheme());
        assertThat(site.warnings()).isEmpty();
    }

    @Test
    void hc16Version2PostMigrates() {
        SiteResolution site =
                resolve("{\"version\":2,\"isGlobalStylesUserThemeJSON\":true,\"settings\":{\"typography\":"
                        + "{\"fontSizes\":[{\"slug\":\"x\",\"size\":\"9px\",\"name\":\"X\"}]}}}");
        assertThat(site.user().rawData().at("/settings/typography/fontSizes").toString())
                .isEqualTo("{\"custom\":[{\"slug\":\"x\",\"size\":\"9px\",\"name\":\"X\"}]}");
        assertThat(site.userPostId()).contains(PostId.of(7));
    }

    @Test
    void ha7UnflaggedPostIsIgnored() {
        SiteResolution site = resolve("{\"version\":3,\"styles\":{\"color\":{\"text\":\"#111111\"}}}");
        assertThat(site.user().rawData().toString()).isEqualTo("{\"version\":3}");
        assertThat(site.styles())
                .isEqualTo(SiteResolution.of(BLOCK, Optional.empty(), false).styles());
        assertThat(site.warnings()).isEmpty();
    }

    @Test
    void ha7InvalidJsonWarns() {
        SiteResolution site = resolve("{\"version\":3,");
        assertThat(site.user().rawData().toString()).isEqualTo("{\"version\":3}");
        assertThat(site.warnings())
                .containsExactly("Error when decoding a theme.json schema for user data. Syntax error");
    }

    @Test
    void seededPostReadsEmpty() {
        SiteResolution site = resolve(UserContent.SEEDED_CONTENT);
        assertThat(site.user().rawData().toString()).isEqualTo("{\"version\":3}");
        assertThat(site.settings())
                .isEqualTo(SiteResolution.of(BLOCK, Optional.empty(), false).settings());
        assertThat(site.warnings()).isEmpty();
    }

    @Test
    void flaggedPostWithoutVersionWarns() {
        SiteResolution site =
                resolve("{\"isGlobalStylesUserThemeJSON\":true,\"styles\":{\"color\":{\"text\":\"#111\"}}}");
        assertThat(site.user().rawData().toString()).isEqualTo("{\"version\":3}");
        assertThat(site.warnings())
                .containsExactly("The user global styles post 7 has no \"version\" and is read as holding no data");
    }

    @Test
    void hb6VariationIsTheUserPostContent() throws IOException {
        JsonNode dark = JSON.readTree(DirectoryThemeSourceFiles.OWN_THEMES
                .resolve("qwgs-block/styles/01-dark.json")
                .toFile());
        ObjectNode content = JSON.createObjectNode().put("version", 3).put("isGlobalStylesUserThemeJSON", true);
        content.set("settings", dark.get("settings"));
        content.set("styles", dark.get("styles"));
        SiteResolution site = resolve(JSON.writeValueAsString(content));
        JsonNode user = site.user().rawData();
        assertThat(user.at("/settings/color/palette").toString())
                .isEqualTo("{\"custom\":[{\"slug\":\"qw-ink\",\"color\":\"#f4f4f0\",\"name\":\"QW Ink\"},"
                        + "{\"slug\":\"qw-paper\",\"color\":\"#141416\",\"name\":\"QW Paper\"}]}");
        assertThat(user.at("/styles/blocks/core~1group/variations/qwgs-card/color/background")
                        .asText())
                .isEqualTo("#262629");
        assertThat(site.settings().at("/color/palette/custom")).isEqualTo(user.at("/settings/color/palette/custom"));
        assertThat(site.styles().at("/color/background").asText()).isEqualTo("var(--wp--preset--color--qw-paper)");
    }

    @Test
    void guardDropsInjectingUserValues() {
        String content = "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"settings\":{\"color\":{\"palette\":["
                + "{\"slug\":\"qw-safe\",\"color\":\"#123123\",\"name\":\"QW Safe\"},"
                + "{\"slug\":\"qw-bad\",\"color\":\"red;}body{display:none\",\"name\":\"QW Bad\"}]},"
                + "\"typography\":{\"fontFamilies\":[{\"slug\":\"qw-face\",\"name\":\"QW Face\",\"fontFamily\":"
                + "\"QW Face, serif\",\"fontFace\":[{\"fontFamily\":\"QW Face\",\"fontWeight\":\"400\",\"src\":"
                + "\"https://example.org/qw.woff2)\"}]}]}},"
                + "\"styles\":{\"css\":\"body{color:#010101}\",\"blocks\":{\"core/group\":{\"css\":\"x{}</style>\","
                + "\"color\":{\"text\":\"#020202\"}}}}}";

        JsonNode unguarded =
                SiteResolution.of(BLOCK, post(content), false).user().rawData();
        assertThat(unguarded.at("/settings/color/palette/custom")).hasSize(2);
        assertThat(unguarded.at("/styles/blocks/core~1group/css").asText()).isEqualTo("x{}</style>");

        SiteResolution site = SiteResolution.of(BLOCK, post(content), true);
        JsonNode user = site.user().rawData();
        assertThat(user.at("/settings/color/palette/custom").toString())
                .isEqualTo("[{\"slug\":\"qw-safe\",\"color\":\"#123123\",\"name\":\"QW Safe\"}]");
        assertThat(user.at("/styles/css").asText()).isEqualTo("body{color:#010101}");
        assertThat(user.at("/styles/blocks/core~1group/css").isMissingNode()).isTrue();
        assertThat(user.at("/styles/blocks/core~1group/color/text").asText()).isEqualTo("#020202");
        JsonNode face = user.at("/settings/typography/fontFamilies/custom/0/fontFace/0");
        assertThat(face.path("src").isMissingNode()).isTrue();
        assertThat(face.path("fontWeight").asText()).isEqualTo("400");
        // the theme's values are untouched
        assertThat(site.settings().at("/color/palette/theme"))
                .isEqualTo(BLOCK.mergedUpToTheme().settings().at("/color/palette/theme"));
        // what the guard left out is said once, without the values
        assertThat(site.warnings())
                .containsExactly("The user global styles post 7 holds values that could inject CSS; they are left out");
        assertThat(SiteResolution.of(BLOCK, post(content), false).warnings()).isEmpty();
        assertThat(SiteResolution.of(
                                BLOCK,
                                post("{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"styles\":"
                                        + "{\"css\":\"body{color:#010101}\"}}"),
                                true)
                        .warnings())
                .isEmpty();
    }

    @Test
    void capsRejectWithAReason() {
        ThemeBundle capped = ThemeBundle.build(
                ThemeBundleTest.own("qwgs-block"),
                CoreData.blockTypeData(),
                Optional.of(CoreData.themeJson()),
                SanitizeTitle::of,
                new UserDataLimits(64, 64));
        StringBuilder palette = new StringBuilder();
        for (int i = 0; i < 65; i++) {
            palette.append(i == 0 ? "" : ",").append("{\"slug\":\"c").append(i).append("\",\"color\":\"#000\"}");
        }
        SiteResolution site = SiteResolution.of(
                capped,
                post("{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"settings\":{\"color\":{\"palette\":["
                        + palette + "]}}}"),
                true);
        assertThat(site.user().rawData().toString()).isEqualTo("{\"version\":3}");
        assertThat(site.warnings())
                .containsExactly(
                        "The user global styles post 7 is read as holding no data: settings.color.palette holds"
                                + " 65 presets, more than 64");
        assertThat(site.userPostId()).contains(PostId.of(7));
    }

    @Test
    void mergedUpToEachOrigin() {
        SiteResolution site = resolve("{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"styles\":{\"color\":"
                + "{\"text\":\"#0b0b0b\"}}}");
        assertThat(site.merged(Origin.CUSTOM).rawData().at("/styles/color/text").asText())
                .isEqualTo("#0b0b0b");
        assertThat(site.merged(Origin.THEME).rawData().at("/styles/color/text").asText())
                .isEqualTo("var(--wp--preset--color--qw-ink)");
        assertThat(site.merged(Origin.DEFAULT)
                        .rawData()
                        .at("/styles/color/text")
                        .isMissingNode())
                .isTrue();
        assertThat(site.merged(Origin.BLOCKS).rawData().at("/styles/color/text").isMissingNode())
                .isTrue();
        // every read is a copy
        ((ObjectNode) site.settings()).removeAll();
        ((ObjectNode) site.styles()).removeAll();
        assertThat(site.settings().isEmpty()).isFalse();
        assertThat(site.styles().isEmpty()).isFalse();
    }

    /** User posts whose user origin reads as empty, each a site could hold. */
    static Map<String, Optional<SiteResolution.UserPost>> emptyUserOrigins() {
        Map<String, Optional<SiteResolution.UserPost>> posts = new LinkedHashMap<>();
        posts.put("no post", Optional.empty());
        posts.put("the seeded post", post(UserContent.SEEDED_CONTENT));
        posts.put("an unflagged post", post("{\"version\":3,\"styles\":{\"color\":{\"text\":\"#111111\"}}}"));
        posts.put("invalid JSON", post("{\"version\":3,"));
        posts.put("a flagged post without version", post("{\"isGlobalStylesUserThemeJSON\":true}"));
        posts.put(
                "a post the caps reject",
                post("{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"settings\":{\"custom\":"
                        + "{\"a\":".repeat(70) + "1" + "}".repeat(70) + "}}"));
        return posts;
    }

    @Test
    void aSiteWithoutStylesOfItsOwnSharesItsThemesResolution() {
        SiteResolution withoutUser = SiteResolution.of(BLOCK, Optional.empty(), true);
        for (Map.Entry<String, Optional<SiteResolution.UserPost>> post :
                emptyUserOrigins().entrySet()) {
            SiteResolution shared = SiteResolution.sharing(withoutUser, post.getValue(), true);
            SiteResolution own = SiteResolution.of(BLOCK, post.getValue(), true);
            assertThat(shared.merged()).as(post.getKey()).isSameAs(withoutUser.merged());
            assertThat(shared.settingsTree()).as(post.getKey()).isSameAs(withoutUser.settingsTree());
            assertThat(shared.stylesTree()).as(post.getKey()).isSameAs(withoutUser.stylesTree());
            // the same answers as a resolution of its own
            assertThat(shared.merged().rawData().toString())
                    .as(post.getKey())
                    .isEqualTo(own.merged().rawData().toString());
            assertThat(PhpArrays.canonical(shared.merged().rawData()))
                    .as(post.getKey())
                    .isEqualTo(PhpArrays.canonical(own.merged().rawData()));
            assertThat(shared.settings()).as(post.getKey()).isEqualTo(own.settings());
            assertThat(shared.styles()).as(post.getKey()).isEqualTo(own.styles());
            assertThat(shared.user().rawData())
                    .as(post.getKey())
                    .isEqualTo(own.user().rawData());
            assertThat(shared.warnings()).as(post.getKey()).isEqualTo(own.warnings());
            assertThat(shared.userPostId()).as(post.getKey()).isEqualTo(own.userPostId());
        }
        // the warnings stay each site's own
        assertThat(SiteResolution.sharing(withoutUser, post("{\"version\":3,"), true)
                        .warnings())
                .containsExactly("Error when decoding a theme.json schema for user data. Syntax error");
    }

    @Test
    void aSiteWithStylesOfItsOwnKeepsItsOwnResolution() {
        SiteResolution withoutUser = SiteResolution.of(BLOCK, Optional.empty(), true);
        String content = "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"styles\":{\"color\":"
                + "{\"text\":\"#0c0c0c\"}}}";
        SiteResolution site = SiteResolution.sharing(withoutUser, post(content), true);
        assertThat(site.merged()).isNotSameAs(withoutUser.merged());
        assertThat(site.merged().rawData())
                .isEqualTo(
                        SiteResolution.of(BLOCK, post(content), true).merged().rawData());
        assertThat(site.styles().at("/color/text").asText()).isEqualTo("#0c0c0c");
        assertThatThrownBy(() -> SiteResolution.sharing(site, Optional.empty(), true))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
