package org.quarkword.core.theme;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;

/**
 * WordPress 7.1.3's {@code add_theme_support}, {@code remove_theme_support}, {@code current_theme_supports} and
 * {@code get_theme_support}. Every expected value is what WordPress stored or answered for the same calls, made where
 * a theme makes them (before {@code wp_loaded}) and read once WordPress finished loading.
 */
class ThemeSupportSetTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static final String HEADER_DEFAULTS =
            "\"default-image\":\"\",\"random-default\":false,\"width\":0,\"height\":0,"
                    + "\"flex-height\":true,\"flex-width\":true,\"default-text-color\":\"\",\"header-text\":true,\"uploads\":true,"
                    + "\"wp-head-callback\":\"\",\"admin-head-callback\":\"\",\"admin-preview-callback\":\"\",\"video\":false,"
                    + "\"video-active-callback\":\"is_front_page\"";

    private static final String BACKGROUND_DEFAULTS = "\"default-image\":\"\",\"default-preset\":\"default\","
            + "\"default-position-x\":\"left\",\"default-position-y\":\"top\",\"default-size\":\"auto\","
            + "\"default-repeat\":\"repeat\",\"default-attachment\":\"scroll\",\"default-color\":\"\","
            + "\"wp-head-callback\":\"_custom_background_cb\",\"admin-head-callback\":\"\",\"admin-preview-callback\":\"\"";

    @Test
    void nothingDeclaredHasTheTwoBaseFeatures() {
        ThemeSupportSet set = ThemeSupportSet.builder().base().build();

        assertThat(set.features()).containsExactly("core-block-patterns", "widgets-block-editor");
        assertThat(text(asObject(set))).isEqualTo("{\"core-block-patterns\":true,\"widgets-block-editor\":true}");
        assertThat(ThemeSupportSet.builder().build().features()).isEmpty();
    }

    @Test
    void blockDefaultsComeBeforeTheTheme() {
        ThemeSupportSet set =
                ThemeSupportSet.builder().base().blockThemeDefaults(true).build();

        assertThat(set.features())
                .containsExactly(
                        "core-block-patterns",
                        "post-thumbnails",
                        "responsive-embeds",
                        "editor-styles",
                        "html5",
                        "automatic-feed-links",
                        "widgets-block-editor",
                        "block-templates");
        assertThat(text(asObject(set)))
                .isEqualTo("{\"core-block-patterns\":true,\"post-thumbnails\":true,\"responsive-embeds\":true,"
                        + "\"editor-styles\":true,\"html5\":[[\"comment-form\",\"comment-list\",\"search-form\","
                        + "\"gallery\",\"caption\",\"style\",\"script\"]],\"automatic-feed-links\":true,"
                        + "\"widgets-block-editor\":true,\"block-templates\":true}");
        assertThat(ordered(set.get("html5")))
                .contains(text(
                        json("[[\"comment-form\",\"comment-list\",\"search-form\",\"gallery\",\"caption\",\"style\","
                                + "\"script\"]]")));
        assertThat(set.get("post-thumbnails")).contains(BooleanNode.TRUE);

        ThemeSupportSet withoutTemplates =
                ThemeSupportSet.builder().base().blockThemeDefaults(false).build();
        assertThat(withoutTemplates.features())
                .doesNotContain("block-templates")
                .contains("html5");
    }

    @Test
    void mergeRulesAsWordPress() {
        // html5: an empty argument stores the legacy list with a notice; a text is refused with a notice; lists append.
        ThemeSupportSet.Builder html5Bare = ThemeSupportSet.builder().add("html5", List.of());
        assertThat(ordered(html5Bare.build().get("html5")))
                .contains(text(json("[[\"comment-list\",\"comment-form\",\"search-form\"]]")));
        assertThat(html5Bare.notices()).hasSize(1);
        ThemeSupportSet.Builder html5Empty = ThemeSupportSet.builder().add("html5", args("[]"));
        assertThat(ordered(html5Empty.build().get("html5")))
                .contains(text(json("[[\"comment-list\",\"comment-form\",\"search-form\"]]")));
        assertThat(html5Empty.notices()).hasSize(1);
        ThemeSupportSet.Builder html5Text = ThemeSupportSet.builder().add("html5", args("\"search-form\""));
        assertThat(html5Text.build().get("html5")).isEmpty();
        assertThat(html5Text.build().features()).isEmpty();
        assertThat(html5Text.notices()).hasSize(1);
        ThemeSupportSet.Builder html5Merge =
                ThemeSupportSet.builder().add("html5", args("[\"a\",\"b\"]")).add("html5", args("[\"b\",\"c\"]"));
        assertThat(ordered(html5Merge.build().get("html5"))).contains(text(json("[[\"a\",\"b\",\"b\",\"c\"]]")));
        assertThat(html5Merge.notices()).isEmpty();

        // post-formats: a non-list is refused with a notice; known formats only, indexes kept; a second call replaces.
        ThemeSupportSet.Builder formatsBare = ThemeSupportSet.builder().add("post-formats", List.of());
        assertThat(formatsBare.build().get("post-formats")).isEmpty();
        assertThat(formatsBare.notices()).hasSize(1);
        assertThat(ordered(only("post-formats", args("[\"aside\",\"standard\",\"nope\",\"Video\"]"))))
                .contains(text(json("[[\"aside\"]]")));
        assertThat(ordered(ThemeSupportSet.builder()
                        .add("post-formats", args("[\"aside\"]"))
                        .add("post-formats", args("[\"quote\"]"))
                        .build()
                        .get("post-formats")))
                .contains(text(json("[[\"quote\"]]")));

        // post-thumbnails: true wins in either order; two lists merge without duplicates.
        assertThat(ThemeSupportSet.builder()
                        .add("post-thumbnails", List.of())
                        .add("post-thumbnails", args("[\"post\"]"))
                        .build()
                        .get("post-thumbnails"))
                .contains(BooleanNode.TRUE);
        assertThat(ThemeSupportSet.builder()
                        .add("post-thumbnails", args("[\"post\"]"))
                        .add("post-thumbnails", List.of())
                        .build()
                        .get("post-thumbnails"))
                .contains(BooleanNode.TRUE);
        assertThat(ordered(ThemeSupportSet.builder()
                        .add("post-thumbnails", args("[\"post\"]"))
                        .add("post-thumbnails", args("[\"page\",\"post\"]"))
                        .build()
                        .get("post-thumbnails")))
                .contains(text(json("[[\"post\",\"page\"]]")));

        // custom-logo: kept keys and defaults, flex when no size is given, a second call replaces.
        assertThat(ordered(only("custom-logo", List.of())))
                .contains(text(json("[{\"width\":null,\"height\":null,\"flex-width\":true,\"flex-height\":true,"
                        + "\"header-text\":\"\",\"unlink-homepage-logo\":false}]")));
        assertThat(ordered(only("custom-logo", args("{\"width\":200}"))))
                .contains(text(json("[{\"width\":200,\"height\":null,\"flex-width\":false,\"flex-height\":false,"
                        + "\"header-text\":\"\",\"unlink-homepage-logo\":false}]")));
        assertThat(ordered(ThemeSupportSet.builder()
                        .add("custom-logo", args("{\"width\":200}"))
                        .add("custom-logo", args("{\"height\":50}"))
                        .build()
                        .get("custom-logo")))
                .contains(text(json("[{\"width\":null,\"height\":50,\"flex-width\":false,\"flex-height\":false,"
                        + "\"header-text\":\"\",\"unlink-homepage-logo\":false}]")));
        assertThat(ordered(only("custom-logo", args("{\"width\":0}"))))
                .contains(text(json("[{\"width\":0,\"height\":null,\"flex-width\":false,\"flex-height\":false,"
                        + "\"header-text\":\"\",\"unlink-homepage-logo\":false}]")));
        assertThat(ordered(only("custom-logo", args("{\"width\":null,\"height\":null,\"flex-width\":false}"))))
                .contains(text(json("[{\"width\":null,\"height\":null,\"flex-width\":true,\"flex-height\":true,"
                        + "\"header-text\":\"\",\"unlink-homepage-logo\":false}]")));
        assertThat(ordered(only("custom-logo", args("[\"a\"]"))))
                .contains(text(json("[{\"width\":null,\"height\":null,\"flex-width\":true,\"flex-height\":true,"
                        + "\"header-text\":\"\",\"unlink-homepage-logo\":false}]")));
        assertThat(ordered(ThemeSupportSet.builder()
                        .add("custom-logo", args("{\"extra\":1,\"width\":3}"))
                        .add("custom-logo", List.of())
                        .build()
                        .get("custom-logo")))
                .contains(text(json("[{\"width\":null,\"height\":null,\"flex-width\":true,\"flex-height\":true,"
                        + "\"header-text\":\"\",\"unlink-homepage-logo\":false}]")));

        // Any other feature stores its arguments as given.
        assertThat(ordered(only("align-wide", args("1", "2")))).contains(text(json("[1,2]")));
        assertThat(ordered(ThemeSupportSet.builder()
                        .add("align-wide", List.of())
                        .add("align-wide", args("\"x\""))
                        .build()
                        .get("align-wide")))
                .contains(text(json("[\"x\"]")));
    }

    @Test
    void customHeaderAndBackgroundAsWordPress() {
        assertThat(ordered(only("custom-header", List.of()))).contains(text(json("[{" + HEADER_DEFAULTS + "}]")));
        assertThat(ordered(only("custom-background", List.of())))
                .contains(text(json("[{" + BACKGROUND_DEFAULTS + "}]")));
        ThemeSupportSet both = ThemeSupportSet.builder()
                .base()
                .add("custom-header", List.of())
                .add("custom-background", List.of())
                .build();
        assertThat(both.features())
                .containsExactly("core-block-patterns", "widgets-block-editor", "custom-header", "custom-background");
        assertThat(ordered(both.get("custom-header"))).contains(text(json("[{" + HEADER_DEFAULTS + "}]")));
        assertThat(ordered(both.get("custom-background"))).contains(text(json("[{" + BACKGROUND_DEFAULTS + "}]")));

        // The first value registered wins.
        assertThat(ordered(ThemeSupportSet.builder()
                        .add("custom-header", args("{\"uploads\":false}"))
                        .add("custom-header-uploads", List.of())
                        .build()
                        .get("custom-header")))
                .contains(text(json("[{" + HEADER_DEFAULTS.replace("\"uploads\":true", "\"uploads\":false") + "}]")));
        assertThat(ordered(ThemeSupportSet.builder()
                        .add("custom-background", args("{\"default-color\":\"aaaaaa\"}"))
                        .add("custom-background", args("{\"default-color\":\"bbbbbb\"}"))
                        .build()
                        .get("custom-background")))
                .contains(text(json("[{"
                        + BACKGROUND_DEFAULTS.replace("\"default-color\":\"\"", "\"default-color\":\"aaaaaa\"")
                        + "}]")));
        assertThat(ThemeSupportSet.builder()
                        .add("custom-header", args("{\"width\":1200,\"height\":300}"))
                        .add("custom-header", args("{\"width\":10,\"flex-height\":true}"))
                        .build()
                        .get("custom-header"))
                .contains(
                        json(
                                "[{\"default-image\":\"\",\"random-default\":false,\"width\":1200,\"height\":300,"
                                        + "\"flex-height\":true,\"flex-width\":false,\"default-text-color\":\"\",\"header-text\":true,"
                                        + "\"uploads\":true,\"wp-head-callback\":\"\",\"admin-head-callback\":\"\","
                                        + "\"admin-preview-callback\":\"\",\"video\":false,\"video-active-callback\":\"is_front_page\"}]"));
        assertThat(ThemeSupportSet.builder()
                        .add("custom-header-uploads", List.of())
                        .add("custom-header", args("{\"uploads\":false,\"width\":7}"))
                        .build()
                        .get("custom-header"))
                .contains(
                        json(
                                "[{\"default-image\":\"\",\"random-default\":false,\"width\":7,\"height\":0,"
                                        + "\"flex-height\":true,\"flex-width\":false,\"default-text-color\":\"\",\"header-text\":true,"
                                        + "\"uploads\":true,\"wp-head-callback\":\"\",\"admin-head-callback\":\"\","
                                        + "\"admin-preview-callback\":\"\",\"video\":false,\"video-active-callback\":\"is_front_page\"}]"));
        assertThat(ordered(ThemeSupportSet.builder()
                        .add("custom-background", args("{\"default-color\":\"ccc\"}"))
                        .add("custom-background", List.of())
                        .build()
                        .get("custom-background")))
                .contains(text(json("[{"
                        + BACKGROUND_DEFAULTS.replace("\"default-color\":\"\"", "\"default-color\":\"ccc\"") + "}]")));
        assertThat(ThemeSupportSet.builder()
                        .add("custom-header", args("{\"height\":2}"))
                        .add("custom-header", args("{\"width\":5,\"height\":9}"))
                        .build()
                        .get("custom-header"))
                .contains(
                        json(
                                "[{\"default-image\":\"\",\"random-default\":false,\"width\":5,\"height\":2,"
                                        + "\"flex-height\":false,\"flex-width\":false,\"default-text-color\":\"\",\"header-text\":true,"
                                        + "\"uploads\":true,\"wp-head-callback\":\"\",\"admin-head-callback\":\"\","
                                        + "\"admin-preview-callback\":\"\",\"video\":false,\"video-active-callback\":\"is_front_page\"}]"));
        assertThat(ThemeSupportSet.builder()
                        .add("custom-header", args("{\"width\":null}"))
                        .add("custom-header", args("{\"width\":4}"))
                        .build()
                        .get("custom-header"))
                .contains(
                        json(
                                "[{\"default-image\":\"\",\"random-default\":false,\"width\":null,\"height\":0,"
                                        + "\"flex-height\":true,\"flex-width\":true,\"default-text-color\":\"\",\"header-text\":true,"
                                        + "\"uploads\":true,\"wp-head-callback\":\"\",\"admin-head-callback\":\"\","
                                        + "\"admin-preview-callback\":\"\",\"video\":false,\"video-active-callback\":\"is_front_page\"}]"));

        // Defaults in their own order, sizes cast to integers, header text to a boolean, extra keys kept last.
        assertThat(ordered(only(
                        "custom-header", args("{\"width\":0,\"height\":\"200\",\"extra\":1,\"header-text\":false}"))))
                .contains(text(json("[{\"default-image\":\"\",\"random-default\":false,\"width\":0,\"height\":200,"
                        + "\"flex-height\":false,\"flex-width\":true,\"default-text-color\":\"\",\"header-text\":false,"
                        + "\"uploads\":true,\"wp-head-callback\":\"\",\"admin-head-callback\":\"\","
                        + "\"admin-preview-callback\":\"\",\"video\":false,\"video-active-callback\":\"is_front_page\","
                        + "\"extra\":1}]")));
        assertThat(ordered(only("custom-header", args("{\"flex-width\":true}"))))
                .contains(text(json("[{" + HEADER_DEFAULTS + "}]")));
        assertThat(only(
                        "custom-header",
                        args("{\"default-image\":\"%s/img.png\",\"random-default\":true,\"video\":true,"
                                + "\"default-text-color\":\"abc\"}")))
                .contains(
                        json(
                                "[{\"default-image\":\"%s/img.png\",\"random-default\":false,\"width\":0,\"height\":0,"
                                        + "\"flex-height\":true,\"flex-width\":true,\"default-text-color\":\"abc\",\"header-text\":true,"
                                        + "\"uploads\":true,\"wp-head-callback\":\"\",\"admin-head-callback\":\"\","
                                        + "\"admin-preview-callback\":\"\",\"video\":true,\"video-active-callback\":\"is_front_page\"}]"));
        assertThat(ordered(only(
                        "custom-background",
                        args("{\"default-image\":\"%s/x.png\",\"extra\":1,\"default-color\":\"\","
                                + "\"default-size\":\"cover\"}"))))
                .contains(text(json("[{\"default-image\":\"%s/x.png\",\"default-preset\":\"default\","
                        + "\"default-position-x\":\"left\",\"default-position-y\":\"top\",\"default-size\":\"cover\","
                        + "\"default-repeat\":\"repeat\",\"default-attachment\":\"scroll\",\"default-color\":\"\","
                        + "\"wp-head-callback\":\"_custom_background_cb\",\"admin-head-callback\":\"\","
                        + "\"admin-preview-callback\":\"\",\"extra\":1}]")));
        assertThat(only(
                        "custom-header",
                        args("{\"width\":\"abc\",\"height\":\"12.7\",\"header-text\":\"yes\",\"default-text-color\":5,"
                                + "\"default-image\":7,\"random-default\":1,\"video\":\"\",\"uploads\":\"yes\","
                                + "\"flex-width\":\"0\"}")))
                .contains(
                        json(
                                "[{\"default-image\":7,\"random-default\":false,\"width\":0,\"height\":12,"
                                        + "\"flex-height\":false,\"flex-width\":true,\"default-text-color\":5,\"header-text\":true,"
                                        + "\"uploads\":\"yes\",\"wp-head-callback\":\"\",\"admin-head-callback\":\"\","
                                        + "\"admin-preview-callback\":\"\",\"video\":\"\",\"video-active-callback\":\"is_front_page\"}]"));
        assertThat(only(
                        "custom-header",
                        args("{\"width\":12.7,\"height\":null,\"header-text\":\"\",\"flex-height\":0}")))
                .contains(
                        json(
                                "[{\"default-image\":\"\",\"random-default\":false,\"width\":12,\"height\":null,"
                                        + "\"flex-height\":true,\"flex-width\":false,\"default-text-color\":\"\",\"header-text\":false,"
                                        + "\"uploads\":true,\"wp-head-callback\":\"\",\"admin-head-callback\":\"\","
                                        + "\"admin-preview-callback\":\"\",\"video\":false,\"video-active-callback\":\"is_front_page\"}]"));
        assertThat(only("custom-header", args("{\"width\":true,\"height\":[1],\"header-text\":[\"site-title\"]}")))
                .contains(
                        json(
                                "[{\"default-image\":\"\",\"random-default\":false,\"width\":1,\"height\":1,"
                                        + "\"flex-height\":false,\"flex-width\":false,\"default-text-color\":\"\",\"header-text\":true,"
                                        + "\"uploads\":true,\"wp-head-callback\":\"\",\"admin-head-callback\":\"\","
                                        + "\"admin-preview-callback\":\"\",\"video\":false,\"video-active-callback\":\"is_front_page\"}]"));
        assertThat(only("custom-background", args("{\"default-color\":5,\"default-image\":true,\"default-size\":7}")))
                .contains(
                        json("[{\"default-image\":true,\"default-preset\":\"default\",\"default-position-x\":\"left\","
                                + "\"default-position-y\":\"top\",\"default-size\":7,\"default-repeat\":\"repeat\","
                                + "\"default-attachment\":\"scroll\",\"default-color\":5,"
                                + "\"wp-head-callback\":\"_custom_background_cb\",\"admin-head-callback\":\"\","
                                + "\"admin-preview-callback\":\"\"}]"));

        // WordPress's own loaded-time key never stays in a theme's settings.
        assertThat(ordered(only("custom-header", args("{\"__jit\":false,\"width\":\"5\",\"extra\":1}"))))
                .contains("[{\"default-image\":\"\",\"random-default\":false,\"width\":5,\"height\":0,"
                        + "\"flex-height\":true,\"flex-width\":false,\"default-text-color\":\"\",\"header-text\":true,"
                        + "\"uploads\":true,\"wp-head-callback\":\"\",\"admin-head-callback\":\"\","
                        + "\"admin-preview-callback\":\"\",\"video\":false,\"video-active-callback\":\"is_front_page\","
                        + "\"extra\":1}]");
        assertThat(ordered(only("custom-background", args("{\"__jit\":null,\"default-color\":\"abc\"}"))))
                .contains("[{\"default-image\":\"\",\"default-preset\":\"default\",\"default-position-x\":\"left\","
                        + "\"default-position-y\":\"top\",\"default-size\":\"auto\",\"default-repeat\":\"repeat\","
                        + "\"default-attachment\":\"scroll\",\"default-color\":\"abc\","
                        + "\"wp-head-callback\":\"_custom_background_cb\",\"admin-head-callback\":\"\","
                        + "\"admin-preview-callback\":\"\"}]");
        ThemeSupportSet jitKey = ThemeSupportSet.builder()
                .add("custom-header", args("{\"__jit\":false,\"width\":3}"))
                .build();
        assertThat(jitKey.has("custom-header", "__jit")).isFalse();
        assertThat(jitKey.get("custom-header", "__jit")).isEmpty();

        // A random default header only without a default image; flex sizes only for empty sizes.
        assertThat(ordered(only("custom-header", args("{\"random-default\":true}"))))
                .contains(text(json(
                        "[{" + HEADER_DEFAULTS.replace("\"random-default\":false", "\"random-default\":true") + "}]")));
        assertThat(ordered(only("custom-header", args("{\"random-default\":true,\"default-image\":\"0\"}"))))
                .contains(text(json("[{"
                        + HEADER_DEFAULTS
                                .replace("\"random-default\":false", "\"random-default\":true")
                                .replace("\"default-image\":\"\"", "\"default-image\":\"0\"")
                        + "}]")));
        assertThat(only("custom-header", args("{\"width\":5,\"flex-width\":\"0\",\"height\":3,\"flex-height\":\"x\"}")))
                .contains(
                        json(
                                "[{\"default-image\":\"\",\"random-default\":false,\"width\":5,\"height\":3,"
                                        + "\"flex-height\":\"x\",\"flex-width\":\"0\",\"default-text-color\":\"\",\"header-text\":true,"
                                        + "\"uploads\":true,\"wp-head-callback\":\"\",\"admin-head-callback\":\"\","
                                        + "\"admin-preview-callback\":\"\",\"video\":false,\"video-active-callback\":\"is_front_page\"}]"));
        assertThat(ordered(only("custom-header", args("{\"flex-width\":false,\"flex-height\":\"0\"}"))))
                .contains(text(json("[{" + HEADER_DEFAULTS + "}]")));

        // A list keeps its entries after the defaults; null and false read as no argument.
        assertThat(ordered(only("custom-header", args("[\"a\"]"))))
                .contains(text(json("[{" + HEADER_DEFAULTS + ",\"0\":\"a\"}]")));
        assertThat(ordered(only("custom-background", args("[\"a\"]"))))
                .contains(text(json("[{" + BACKGROUND_DEFAULTS + ",\"0\":\"a\"}]")));
        assertThat(ordered(only("custom-header", args("null")))).contains(text(json("[{" + HEADER_DEFAULTS + "}]")));
        assertThat(ordered(only("custom-header", args("false")))).contains(text(json("[{" + HEADER_DEFAULTS + "}]")));
        assertThat(ordered(only("custom-background", args("null"))))
                .contains(text(json("[{" + BACKGROUND_DEFAULTS + "}]")));
        assertThat(ordered(only("custom-background", args("false"))))
                .contains(text(json("[{" + BACKGROUND_DEFAULTS + "}]")));

        // After the defaults only the first argument is kept.
        assertThat(only("custom-header", args("{\"width\":3}", "{\"height\":4}")))
                .contains(
                        json(
                                "[{\"default-image\":\"\",\"random-default\":false,\"width\":3,\"height\":0,"
                                        + "\"flex-height\":true,\"flex-width\":false,\"default-text-color\":\"\",\"header-text\":true,"
                                        + "\"uploads\":true,\"wp-head-callback\":\"\",\"admin-head-callback\":\"\","
                                        + "\"admin-preview-callback\":\"\",\"video\":false,\"video-active-callback\":\"is_front_page\"}]"));
    }

    @Test
    void customHeaderAndBackgroundKeepTheirFirstValuesAfterRemoval() {
        ThemeSupportSet.Builder removed =
                ThemeSupportSet.builder().base().add("custom-header", List.of()).add("custom-background", List.of());
        assertThat(removed.remove("custom-header")).isTrue();
        assertThat(removed.remove("custom-background")).isTrue();
        assertThat(removed.build().features()).containsExactly("core-block-patterns", "widgets-block-editor");

        ThemeSupportSet.Builder readded = ThemeSupportSet.builder().add("custom-header", args("{\"width\":1}"));
        assertThat(readded.remove("custom-header")).isTrue();
        readded.add("custom-header", args("{\"width\":5}"));
        assertThat(readded.build().get("custom-header"))
                .contains(
                        json(
                                "[{\"default-image\":\"\",\"random-default\":false,\"width\":1,\"height\":0,"
                                        + "\"flex-height\":true,\"flex-width\":false,\"default-text-color\":\"\",\"header-text\":true,"
                                        + "\"uploads\":true,\"wp-head-callback\":\"\",\"admin-head-callback\":\"\","
                                        + "\"admin-preview-callback\":\"\",\"video\":false,\"video-active-callback\":\"is_front_page\"}]"));

        ThemeSupportSet.Builder header = ThemeSupportSet.builder()
                .add(
                        "custom-header",
                        args("{\"width\":1,\"height\":2,\"header-text\":false,\"default-text-color\":\"aaa\","
                                + "\"default-image\":\"a.png\",\"random-default\":true,\"video\":true,\"uploads\":false,"
                                + "\"flex-width\":true,\"flex-height\":true,\"wp-head-callback\":\"cb1\","
                                + "\"video-active-callback\":\"v1\"}"));
        assertThat(header.remove("custom-header")).isTrue();
        header.add(
                "custom-header",
                args("{\"width\":5,\"height\":6,\"header-text\":true,\"default-text-color\":\"bbb\","
                        + "\"default-image\":\"b.png\",\"random-default\":false,\"video\":false,\"uploads\":true,"
                        + "\"flex-width\":false,\"flex-height\":false,\"wp-head-callback\":\"cb2\","
                        + "\"video-active-callback\":\"v2\"}"));
        assertThat(ordered(header.build().get("custom-header")))
                .contains(text(json("[{\"default-image\":\"a.png\",\"random-default\":false,\"width\":1,\"height\":2,"
                        + "\"flex-height\":false,\"flex-width\":false,\"default-text-color\":\"aaa\",\"header-text\":false,"
                        + "\"uploads\":true,\"wp-head-callback\":\"cb2\",\"admin-head-callback\":\"\","
                        + "\"admin-preview-callback\":\"\",\"video\":false,\"video-active-callback\":\"v2\"}]")));

        ThemeSupportSet.Builder callbacks = ThemeSupportSet.builder()
                .add(
                        "custom-header",
                        args("{\"random-default\":true,\"admin-head-callback\":\"a1\","
                                + "\"admin-preview-callback\":\"p1\",\"flex-width\":true}"))
                .add("custom-background", args("{\"admin-head-callback\":\"a1\",\"admin-preview-callback\":\"p1\"}"));
        assertThat(callbacks.remove("custom-header")).isTrue();
        assertThat(callbacks.remove("custom-background")).isTrue();
        callbacks
                .add(
                        "custom-header",
                        args("{\"random-default\":false,\"admin-head-callback\":\"a2\","
                                + "\"admin-preview-callback\":\"p2\",\"flex-width\":false,\"width\":9}"))
                .add("custom-background", args("{\"admin-head-callback\":\"a2\",\"admin-preview-callback\":\"p2\"}"));
        assertThat(callbacks.build().get("custom-header"))
                .contains(
                        json(
                                "[{\"default-image\":\"\",\"random-default\":false,\"width\":9,\"height\":0,"
                                        + "\"flex-height\":true,\"flex-width\":false,\"default-text-color\":\"\",\"header-text\":true,"
                                        + "\"uploads\":true,\"wp-head-callback\":\"\",\"admin-head-callback\":\"a2\","
                                        + "\"admin-preview-callback\":\"p2\",\"video\":false,\"video-active-callback\":\"is_front_page\"}]"));
        assertThat(callbacks.build().get("custom-background"))
                .contains(
                        json("[{\"default-image\":\"\",\"default-preset\":\"default\",\"default-position-x\":\"left\","
                                + "\"default-position-y\":\"top\",\"default-size\":\"auto\",\"default-repeat\":\"repeat\","
                                + "\"default-attachment\":\"scroll\",\"default-color\":\"\","
                                + "\"wp-head-callback\":\"_custom_background_cb\",\"admin-head-callback\":\"a2\","
                                + "\"admin-preview-callback\":\"p2\"}]"));

        ThemeSupportSet.Builder background = ThemeSupportSet.builder()
                .add(
                        "custom-background",
                        args("{\"default-color\":\"aaa\",\"default-image\":\"a.png\",\"default-preset\":\"fill\","
                                + "\"default-position-x\":\"right\",\"default-position-y\":\"bottom\","
                                + "\"default-size\":\"cover\",\"default-repeat\":\"no-repeat\","
                                + "\"default-attachment\":\"fixed\",\"wp-head-callback\":\"cb1\"}"));
        assertThat(background.remove("custom-background")).isTrue();
        background.add(
                "custom-background",
                args("{\"default-color\":\"bbb\",\"default-image\":\"b.png\",\"default-preset\":\"fit\","
                        + "\"default-position-x\":\"center\",\"default-position-y\":\"center\","
                        + "\"default-size\":\"contain\",\"default-repeat\":\"repeat-x\","
                        + "\"default-attachment\":\"scroll\",\"wp-head-callback\":\"cb2\"}"));
        assertThat(ordered(background.build().get("custom-background")))
                .contains(text(json("[{\"default-image\":\"a.png\",\"default-preset\":\"fit\","
                        + "\"default-position-x\":\"center\",\"default-position-y\":\"center\","
                        + "\"default-size\":\"contain\",\"default-repeat\":\"repeat-x\","
                        + "\"default-attachment\":\"scroll\",\"default-color\":\"aaa\",\"wp-head-callback\":\"cb2\","
                        + "\"admin-head-callback\":\"\",\"admin-preview-callback\":\"\"}]")));
    }

    @Test
    void argumentShapesAsWordPress() {
        // Merged post-thumbnails lists keep the indexes PHP's de-duplication leaves.
        assertThat(ordered(ThemeSupportSet.builder()
                        .add("post-thumbnails", args("[\"a\",\"b\"]"))
                        .add("post-thumbnails", args("[\"b\",\"c\"]"))
                        .build()
                        .get("post-thumbnails")))
                .contains(text(json("[{\"0\":\"a\",\"1\":\"b\",\"3\":\"c\"}]")));
        assertThat(ordered(only("post-thumbnails", args("[1,\"1\",\"post\",\"post\",1]"))))
                .contains(text(json("[[1,\"1\",\"post\",\"post\",1]]")));
        assertThat(ordered(ThemeSupportSet.builder()
                        .add("post-thumbnails", args("[]"))
                        .add("post-thumbnails", args("[\"post\"]"))
                        .build()
                        .get("post-thumbnails")))
                .contains(text(json("[[\"post\"]]")));

        // html5 merges as PHP's array_merge: numbered entries appended, named ones replaced in place.
        assertThat(ordered(ThemeSupportSet.builder()
                        .add("html5", args("[\"x\"]"))
                        .add("html5", args("{\"k\":\"y\"}"))
                        .add("html5", args("[\"z\"]"))
                        .add("html5", args("{\"k\":\"w\"}"))
                        .build()
                        .get("html5")))
                .contains(text(json("[{\"0\":\"x\",\"k\":\"w\",\"1\":\"z\"}]")));
        assertThat(ordered(ThemeSupportSet.builder()
                        .add("html5", args("{\"5\":\"a\"}"))
                        .add("html5", args("[\"b\"]"))
                        .build()
                        .get("html5")))
                .contains(text(json("[[\"a\",\"b\"]]")));
        ThemeSupportSet.Builder legacyAppended =
                ThemeSupportSet.builder().add("html5", args("[\"a\"]")).add("html5", List.of());
        assertThat(ordered(legacyAppended.build().get("html5")))
                .contains(text(json("[[\"a\",\"comment-list\",\"comment-form\",\"search-form\"]]")));
        assertThat(legacyAppended.notices()).hasSize(1);
        ThemeSupportSet.Builder emptyArguments = ThemeSupportSet.builder()
                .add("html5", args("false"))
                .add("html5", args("\"0\""))
                .add("html5", args("null"));
        assertThat(ordered(emptyArguments.build().get("html5")))
                .contains(text(json("[[\"comment-list\",\"comment-form\",\"search-form\",\"comment-list\","
                        + "\"comment-form\",\"search-form\",\"comment-list\",\"comment-form\",\"search-form\"]]")));
        assertThat(emptyArguments.notices()).hasSize(3);

        // An empty first argument replaces every argument with the legacy list.
        ThemeSupportSet.Builder emptyWithMore = ThemeSupportSet.builder().add("html5", args("[]", "\"extra\""));
        assertThat(ordered(emptyWithMore.build().get("html5")))
                .contains("[[\"comment-list\",\"comment-form\",\"search-form\"]]");
        assertThat(emptyWithMore.notices()).hasSize(1);
        assertThat(ordered(ThemeSupportSet.builder()
                        .add("html5", args("false", "\"y\""))
                        .add("html5", args("[\"a\"]", "\"z\""))
                        .build()
                        .get("html5")))
                .contains("[[\"comment-list\",\"comment-form\",\"search-form\",\"a\"],\"z\"]");

        // post-formats keeps known formats by their text, with duplicates and keys.
        assertThat(ordered(only("post-formats", args("[\"aside\",\"aside\",\"video\"]"))))
                .contains(text(json("[[\"aside\",\"aside\",\"video\"]]")));
        assertThat(ordered(only("post-formats", args("{\"k\":\"aside\",\"x\":\"gallery\",\"5\":\"nope\"}"))))
                .contains(text(json("[{\"k\":\"aside\",\"x\":\"gallery\"}]")));
        assertThat(ordered(only("post-formats", args("[5,\"gallery\",[\"aside\"],true]"))))
                .contains(text(json("[{\"1\":\"gallery\"}]")));
        assertThat(ordered(only("post-formats", args("[]")))).contains(text(json("[[]]")));

        // Arguments after the first are kept as given.
        ThemeSupportSet two = ThemeSupportSet.builder()
                .add("custom-logo", args("{\"width\":1}", "{\"height\":2}"))
                .add("html5", args("[\"a\"]", "[\"b\"]"))
                .add("post-formats", args("[\"aside\"]", "[\"video\"]"))
                .add("post-thumbnails", args("[\"post\"]", "[\"page\"]"))
                .build();
        assertThat(ordered(two.get("custom-logo")))
                .contains(text(json("[{\"width\":1,\"height\":null,\"flex-width\":false,\"flex-height\":false,"
                        + "\"header-text\":\"\",\"unlink-homepage-logo\":false},{\"height\":2}]")));
        assertThat(ordered(two.get("html5"))).contains(text(json("[[\"a\"],[\"b\"]]")));
        assertThat(ordered(two.get("post-formats"))).contains(text(json("[[\"aside\"],[\"video\"]]")));
        assertThat(ordered(two.get("post-thumbnails"))).contains(text(json("[[\"post\"],[\"page\"]]")));

        // Removing and adding again moves a feature to the end.
        ThemeSupportSet.Builder moved = ThemeSupportSet.builder().base();
        assertThat(moved.remove("core-block-patterns")).isTrue();
        moved.add("core-block-patterns", List.of()).add("align-wide", List.of());
        assertThat(moved.build().features())
                .containsExactly("widgets-block-editor", "core-block-patterns", "align-wide");
    }

    @Test
    void noticesAsWordPress() {
        ThemeSupportSet.Builder builder = ThemeSupportSet.builder()
                .add("html5", List.of())
                .add("html5", args("\"string\""))
                .add("post-formats", args("\"x\""));

        assertThat(builder.notices())
                .containsExactly(
                        "add_theme_support( 'html5' ): You need to pass an array of types.",
                        "add_theme_support( 'html5' ): You need to pass an array of types.",
                        "add_theme_support( 'post-formats' ): You need to pass an array of post formats.");
        assertThat(builder.build().features()).containsExactly("html5");
        assertThat(ordered(builder.build().get("html5")))
                .contains(text(json("[[\"comment-list\",\"comment-form\",\"search-form\"]]")));
    }

    @Test
    void aClassicThemeWithManyCallsGivesWordPressMap() {
        ThemeSupportSet set = ThemeSupportSet.builder()
                .base()
                .add("post-thumbnails", args("[\"post\"]"))
                .add("post-thumbnails", args("[\"page\",\"post\"]"))
                .add("html5", args("[\"search-form\",\"gallery\"]"))
                .add("html5", args("[\"gallery\",\"caption\"]"))
                .add("post-formats", args("[\"aside\",\"bogus\",\"standard\",\"video\"]"))
                .add(
                        "custom-logo",
                        args("{\"height\":100,\"unlink-homepage-logo\":true,"
                                + "\"header-text\":[\"site-title\",\"bad class!\"],\"extra\":1}"))
                .add("title-tag", List.of())
                .add("align-wide", List.of())
                .add("editor-color-palette", args("[{\"name\":\"Red\",\"slug\":\"red\",\"color\":\"#f00\"}]"))
                .add("editor-font-sizes", args("[{\"name\":\"Big\",\"slug\":\"big\",\"size\":40}]"))
                .add("custom-background", args("{\"default-color\":\"ffffff\"}"))
                .add("custom-header", args("{\"width\":1200,\"height\":300}"))
                .add("responsive-embeds", List.of())
                .add("disable-custom-colors", List.of())
                .add("starter-content", args("{\"posts\":[]}"))
                .add("qwa-custom-feature", args("\"a\"", "\"b\""))
                .build();

        assertThat(set.features())
                .containsExactly(
                        "core-block-patterns",
                        "widgets-block-editor",
                        "post-thumbnails",
                        "html5",
                        "post-formats",
                        "custom-logo",
                        "title-tag",
                        "align-wide",
                        "editor-color-palette",
                        "editor-font-sizes",
                        "custom-background",
                        "custom-header",
                        "responsive-embeds",
                        "disable-custom-colors",
                        "starter-content",
                        "qwa-custom-feature");
        assertThat(text(asObject(set))).isEqualTo(SUP_FEATURES);
    }

    @Test
    void checksAsWordPress() {
        ThemeSupportSet set = supSet();

        assertThat(set.has("post-thumbnails")).isTrue();
        assertThat(set.has("post-thumbnails", "post")).isTrue();
        assertThat(set.has("post-thumbnails", "attachment")).isFalse();
        assertThat(set.has("html5", "gallery")).isTrue();
        assertThat(set.has("html5", "comment-list")).isFalse();
        assertThat(set.has("post-formats", "aside")).isTrue();
        assertThat(set.has("post-formats", "standard")).isFalse();
        assertThat(set.has("custom-logo", "unlink-homepage-logo")).isTrue();
        assertThat(set.has("custom-logo", "width")).isFalse();
        assertThat(set.has("custom-logo", "height")).isTrue();
        assertThat(set.has("custom-logo", "flex-width")).isFalse();
        assertThat(set.has("custom-logo", "extra")).isFalse();
        assertThat(set.get("custom-logo", "unlink-homepage-logo")).contains(BooleanNode.TRUE);
        assertThat(ordered(set.get("custom-logo", "header-text")))
                .contains(text(json("[\"site-title\",\"bad class!\"]")));
        assertThat(set.get("custom-logo", "nope")).isEmpty();
        assertThat(ordered(set.get("html5", "anything")))
                .contains(text(json("[[\"search-form\",\"gallery\",\"gallery\",\"caption\"]]")));
        assertThat(set.get("title-tag")).contains(BooleanNode.TRUE);
        assertThat(set.has("title-tag", "x")).isTrue();
        assertThat(set.has("custom-header", "uploads")).isTrue();
        assertThat(set.has("custom-header-uploads")).isTrue();
        assertThat(set.has("custom-header", "header-text")).isTrue();
        assertThat(set.has("custom-background", "default-color")).isTrue();
        assertThat(ordered(set.get("qwa-custom-feature"))).contains(text(json("[\"a\",\"b\"]")));
        assertThat(set.has("qwa-custom-feature", "zzz")).isTrue();
        assertThat(set.has("menus")).isFalse();
        assertThat(set.has("widgets")).isFalse();

        // Lists are searched by exact text; key checks use PHP's truthiness; a null value reads as false.
        ThemeSupportSet loose = ThemeSupportSet.builder()
                .base()
                .add("post-thumbnails", args("[\"01\",\"post\"]"))
                .add("html5", args("[\"1\"]"))
                .add("post-formats", args("[\"aside\"]"))
                .add("custom-logo", args("{\"header-text\":\"0\",\"width\":\"0.0\"}"))
                .build();
        assertThat(loose.has("post-thumbnails", "1")).isFalse();
        assertThat(loose.has("post-thumbnails", "1.0")).isFalse();
        assertThat(loose.has("post-thumbnails", "post")).isTrue();
        assertThat(loose.has("post-thumbnails", "Post")).isFalse();
        assertThat(loose.has("html5", "01")).isFalse();
        assertThat(loose.has("html5", "1")).isTrue();
        assertThat(loose.has("post-formats", "Aside")).isFalse();
        assertThat(loose.has("custom-logo", "header-text")).isFalse();
        assertThat(loose.has("custom-logo", "width")).isTrue();
        assertThat(loose.has("custom-logo", "height")).isFalse();
        assertThat(loose.has("custom-logo", "flex-height")).isFalse();
        assertThat(loose.get("custom-logo", "height")).isEmpty();
        assertThat(loose.get("custom-logo", "width")).contains(TextNode.valueOf("0.0"));
        assertThat(loose.get("custom-logo", "flex-width")).contains(BooleanNode.FALSE);
        assertThat(ordered(loose.get("post-thumbnails", "x"))).contains(text(json("[[\"01\",\"post\"]]")));
        assertThat(loose.get("nope")).isEmpty();
        assertThat(loose.get("nope", "x")).isEmpty();
        assertThat(loose.has("nope")).isFalse();
        assertThat(loose.has("nope", "x")).isFalse();
        assertThat(loose.has("custom-header-uploads")).isFalse();
        assertThat(loose.has("core-block-patterns", "x")).isTrue();
    }

    @Test
    void removeAsWordPress() {
        ThemeSupportSet.Builder builder = ThemeSupportSet.builder()
                .base()
                .add("editor-style", List.of())
                .add("widgets", List.of())
                .add("menus", List.of());

        assertThat(builder.remove("editor-style")).isFalse();
        assertThat(builder.remove("widgets")).isFalse();
        assertThat(builder.remove("menus")).isFalse();
        assertThat(builder.remove("not-there")).isFalse();
        assertThat(builder.remove("core-block-patterns")).isTrue();
        assertThat(builder.build().features())
                .containsExactly("widgets-block-editor", "editor-style", "widgets", "menus");
        assertThat(builder.build().has("core-block-patterns")).isFalse();

        ThemeSupportSet.Builder uploads = ThemeSupportSet.builder();
        assertThat(uploads.remove("custom-header-uploads")).isFalse();
        assertThat(uploads.build().features()).isEmpty();
        uploads.add("custom-header-uploads", List.of());
        assertThat(uploads.remove("custom-header-uploads")).isTrue();
        assertThat(ordered(uploads.build().get("custom-header"))).contains(text(json("[{" + HEADER_DEFAULTS + "}]")));
        assertThat(uploads.build().has("custom-header-uploads")).isTrue();
    }

    @Test
    void postThumbnailsTextIsRefused() {
        assertThatThrownBy(() -> ThemeSupportSet.builder().add("post-thumbnails", List.of(TextNode.valueOf("post"))))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ThemeSupportSet.builder()
                        .add("post-thumbnails", args("[\"post\"]"))
                        .add("post-thumbnails", args("5")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ThemeSupportSet.builder().add("post-thumbnails", args("null")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void scalarArgumentsWordPressCannotReadAreRefused() {
        for (String value : List.of("\"x\"", "\"\"", "5", "true")) {
            assertThatThrownBy(() -> ThemeSupportSet.builder().add("custom-header", args(value)))
                    .as("custom-header %s", value)
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> ThemeSupportSet.builder().add("custom-background", args(value)))
                    .as("custom-background %s", value)
                    .isInstanceOf(IllegalArgumentException.class);
        }
        for (String value : List.of("\"x\"", "5", "null", "false", "true")) {
            assertThatThrownBy(() -> ThemeSupportSet.builder().add("custom-logo", args(value)))
                    .as("custom-logo %s", value)
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void valuesAreCopiedInAndOut() {
        ArrayNode list = (ArrayNode) json("[\"post\"]");
        ThemeSupportSet.Builder builder = ThemeSupportSet.builder().add("post-thumbnails", List.of(list));
        list.add("page");
        ThemeSupportSet set = builder.build();
        ArrayNode read = (ArrayNode) set.get("post-thumbnails").orElseThrow();
        ((ArrayNode) read.get(0)).add("attachment");
        builder.add("align-wide", List.of());

        assertThat(ordered(set.get("post-thumbnails"))).contains(text(json("[[\"post\"]]")));
        assertThat(set.features()).containsExactly("post-thumbnails");
        assertThat(set.has("post-thumbnails", "page")).isFalse();
        assertThat(set)
                .isEqualTo(ThemeSupportSet.builder()
                        .add("post-thumbnails", args("[\"post\"]"))
                        .build());
        assertThat(set.hashCode())
                .isEqualTo(ThemeSupportSet.builder()
                        .add("post-thumbnails", args("[\"post\"]"))
                        .build()
                        .hashCode());
    }

    @Test
    void hostileInputNeverThrows() {
        List<JsonNode> withNull = new ArrayList<>();
        withNull.add(null);
        ThemeSupportSet.Builder builder = ThemeSupportSet.builder()
                .add(null, List.of())
                .add("x", null)
                .add("html5", withNull)
                .add("align-wide", List.of(NullNode.getInstance()));
        for (int i = 0; i < 10_000; i++) {
            builder.add("feature-" + i, args("[" + i + "]"));
        }
        assertThat(builder.remove(null)).isFalse();
        ThemeSupportSet set = builder.build();

        assertThat(set.features()).hasSize(10_003).doesNotContainNull();
        assertThat(set.get("x")).contains(BooleanNode.TRUE);
        assertThat(ordered(set.get("html5")))
                .contains(text(json("[[\"comment-list\",\"comment-form\",\"search-form\"]]")));
        assertThat(ordered(set.get("align-wide"))).contains(text(json("[null]")));
        assertThat(set.has(null)).isFalse();
        assertThat(set.has(null, null)).isFalse();
        assertThat(set.has("custom-logo", null)).isFalse();
        assertThat(set.get(null)).isEmpty();
        assertThat(set.get(null, null)).isEmpty();
        assertThat(ordered(set.get("feature-9999", null))).contains(text(json("[[9999]]")));
    }

    private static final String SUP_FEATURES = "{\"core-block-patterns\":true,\"widgets-block-editor\":true,"
            + "\"post-thumbnails\":[[\"post\",\"page\"]],"
            + "\"html5\":[[\"search-form\",\"gallery\",\"gallery\",\"caption\"]],"
            + "\"post-formats\":[{\"0\":\"aside\",\"3\":\"video\"}],"
            + "\"custom-logo\":[{\"width\":null,\"height\":100,\"flex-width\":false,\"flex-height\":false,"
            + "\"header-text\":[\"site-title\",\"bad class!\"],\"unlink-homepage-logo\":true}],"
            + "\"title-tag\":true,\"align-wide\":true,"
            + "\"editor-color-palette\":[[{\"name\":\"Red\",\"slug\":\"red\",\"color\":\"#f00\"}]],"
            + "\"editor-font-sizes\":[[{\"name\":\"Big\",\"slug\":\"big\",\"size\":40}]],"
            + "\"custom-background\":[{\"default-image\":\"\",\"default-preset\":\"default\","
            + "\"default-position-x\":\"left\",\"default-position-y\":\"top\",\"default-size\":\"auto\","
            + "\"default-repeat\":\"repeat\",\"default-attachment\":\"scroll\",\"default-color\":\"ffffff\","
            + "\"wp-head-callback\":\"_custom_background_cb\",\"admin-head-callback\":\"\","
            + "\"admin-preview-callback\":\"\"}],"
            + "\"custom-header\":[{\"default-image\":\"\",\"random-default\":false,\"width\":1200,\"height\":300,"
            + "\"flex-height\":false,\"flex-width\":false,\"default-text-color\":\"\",\"header-text\":true,"
            + "\"uploads\":true,\"wp-head-callback\":\"\",\"admin-head-callback\":\"\",\"admin-preview-callback\":\"\","
            + "\"video\":false,\"video-active-callback\":\"is_front_page\"}],"
            + "\"responsive-embeds\":true,\"disable-custom-colors\":true,\"starter-content\":[{\"posts\":[]}],"
            + "\"qwa-custom-feature\":[\"a\",\"b\"]}";

    private static ThemeSupportSet supSet() {
        ThemeSupportSet.Builder builder = ThemeSupportSet.builder().base();
        UnaryOperator<ThemeSupportSet.Builder> calls = b -> b.add("post-thumbnails", args("[\"post\"]"))
                .add("post-thumbnails", args("[\"page\",\"post\"]"))
                .add("html5", args("[\"search-form\",\"gallery\"]"))
                .add("html5", args("[\"gallery\",\"caption\"]"))
                .add("post-formats", args("[\"aside\",\"bogus\",\"standard\",\"video\"]"))
                .add(
                        "custom-logo",
                        args("{\"height\":100,\"unlink-homepage-logo\":true,"
                                + "\"header-text\":[\"site-title\",\"bad class!\"],\"extra\":1}"))
                .add("title-tag", List.of())
                .add("align-wide", List.of())
                .add("editor-color-palette", args("[{\"name\":\"Red\",\"slug\":\"red\",\"color\":\"#f00\"}]"))
                .add("editor-font-sizes", args("[{\"name\":\"Big\",\"slug\":\"big\",\"size\":40}]"))
                .add("custom-background", args("{\"default-color\":\"ffffff\"}"))
                .add("custom-header", args("{\"width\":1200,\"height\":300}"))
                .add("responsive-embeds", List.of())
                .add("disable-custom-colors", List.of())
                .add("starter-content", args("{\"posts\":[]}"))
                .add("qwa-custom-feature", args("\"a\"", "\"b\""));
        return calls.apply(builder).build();
    }

    private static Optional<JsonNode> only(String feature, List<JsonNode> args) {
        return ThemeSupportSet.builder().add(feature, args).build().get(feature);
    }

    private static ObjectNode asObject(ThemeSupportSet set) {
        ObjectNode object = JSON.createObjectNode();
        for (String feature : set.features()) {
            object.set(feature, set.get(feature).orElseThrow());
        }
        return object;
    }

    /** The stored value as JSON text, so the order of keys is compared too. */
    private static Optional<String> ordered(Optional<JsonNode> value) {
        return value.map(ThemeSupportSetTest::text);
    }

    private static String text(JsonNode value) {
        try {
            return JSON.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException(e);
        }
    }

    private static List<JsonNode> args(String... values) {
        List<JsonNode> args = new ArrayList<>();
        for (String value : values) {
            args.add(json(value));
        }
        return args;
    }

    private static JsonNode json(String text) {
        try {
            return JSON.readTree(text);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException(text, e);
        }
    }
}
