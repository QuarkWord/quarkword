package org.quarkword.blocksrender.runtime.supports;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.quarkword.blocksrender.runtime.SupportsPipelines;

/**
 * The background support's render filter (BT18–BT20) on {@code core/group}, {@code core/quote} and
 * {@code core/paragraph} of {@code testing/wp-core-blocks} and reader D's {@code qw/bg*} probes: the verification
 * items as WordPress 7.1.3 recorded them (reader D, Twenty Twenty-Five), then inputs settled with php through the
 * parity driver ({@code supports_render}, theme {@code block}): the size and position defaults, the image values PHP
 * reads as empty, and how the existing {@code style} attribute is extended.
 */
class BackgroundTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String THEME = "twentytwentyfive";
    private static final String FLOW = "wp-block-group is-layout-flow wp-block-group-is-layout-flow";

    static Stream<Integer> items() {
        return IntStream.rangeClosed(47, 67).boxed();
    }

    @ParameterizedTest(name = "BT-G{0}")
    @MethodSource("items")
    void itemsRenderAsWordPressRecordedThem(int g) {
        JsonNode item = readerD().get(g);
        assertThat(item.path("theme").asText()).isEqualTo(THEME);
        SupportsPipelines.Rendered out =
                SupportsPipelines.render(THEME, item.path("markup").asText());
        assertThat(out.html())
                .as("BT-G" + g + ": " + item.path("title").asText())
                .isEqualTo(item.path("html").asText());
        assertThat(out.css())
                .as("BT-G" + g + " stored CSS")
                .isEqualTo(item.path("css").asText());
    }

    private static String group(String background, String html) {
        return SupportsPipelines.doBlocks(
                "block",
                "<!-- wp:group {\"style\":{\"background\":" + background + "}} -->" + html + "<!-- /wp:group -->");
    }

    private static String group(String background) {
        return group(background, "<div class=\"wp-block-group\">x</div>");
    }

    private static String styled(String css) {
        return "<div style=\"" + css + "\" class=\"" + FLOW + " has-background\">x</div>";
    }

    @Test
    void sizeAndPositionDefaults() {
        String image = "\"backgroundImage\":{\"url\":\"u\"}";
        String url = "background-image:url(&apos;u&apos;);";
        // php: a missing or null size becomes cover; any set size stays, and only text renders
        assertThat(group("{" + image + "}")).isEqualTo(styled(url + "background-size:cover;"));
        assertThat(group("{" + image + ",\"backgroundSize\":null,\"backgroundPosition\":null}"))
                .isEqualTo(styled(url + "background-size:cover;"));
        assertThat(group("{" + image + ",\"backgroundSize\":\"\"}")).isEqualTo(styled(url));
        assertThat(group("{" + image + ",\"backgroundSize\":0}")).isEqualTo(styled(url));
        assertThat(group("{" + image + ",\"backgroundSize\":[]}")).isEqualTo(styled(url));
        assertThat(group("{" + image + ",\"backgroundSize\":\"0\"}")).isEqualTo(styled(url + "background-size:0;"));
        // php: exactly "contain" with a PHP-empty position centres it; "Contain" does not
        for (String position : new String[] {
            "",
            ",\"backgroundPosition\":\"\"",
            ",\"backgroundPosition\":\"0\"",
            ",\"backgroundPosition\":0",
            ",\"backgroundPosition\":false",
            ",\"backgroundPosition\":null"
        }) {
            assertThat(group("{" + image + ",\"backgroundSize\":\"contain\"" + position + "}"))
                    .as(position)
                    .isEqualTo(styled(url + "background-position:50% 50%;background-size:contain;"));
        }
        assertThat(group("{" + image + ",\"backgroundSize\":\"contain\",\"backgroundPosition\":\"top\"}"))
                .isEqualTo(styled(url + "background-position:top;background-size:contain;"));
        assertThat(group("{" + image + ",\"backgroundSize\":\"Contain\"}"))
                .isEqualTo(styled(url + "background-size:Contain;"));
        assertThat(group("{" + image + ",\"backgroundPosition\":\"0\"}"))
                .isEqualTo(styled(url + "background-position:0;background-size:cover;"));
    }

    @Test
    void imageValuesPhpReadsAsEmpty() {
        String none = "<div class=\"" + FLOW + "\">x</div>";
        // php: "", "0", 0, [] and {} are empty: no defaults, no CSS, nothing changes
        for (String image : new String[] {"\"\"", "\"0\"", "0", "[]", "{}"}) {
            assertThat(group("{\"backgroundImage\":" + image + "}")).as(image).isEqualTo(none);
        }
        // php: any other value gets the cover default and the class, even when the engine drops the image
        for (String image : new String[] {"{\"url\":\"\"}", "1", "true", "[\"a\"]"}) {
            assertThat(group("{\"backgroundImage\":" + image + "}"))
                    .as(image)
                    .isEqualTo(styled("background-size:cover;"));
        }
        assertThat(group("{\"backgroundImage\":\"x\"}")).isEqualTo(styled("background-image:x;background-size:cover;"));
        // php: a style.background that is not an object, or an empty one, changes nothing
        for (String background : new String[] {"\"x\"", "[]", "[\"a\"]", "null", "0", "{}"}) {
            assertThat(group(background)).as(background).isEqualTo(none);
        }
    }

    @Test
    void urlTextReachesTheAttributeEncoded() {
        // php: the engine puts the URL in url('...') as it is; quotes, ")" and ";" are encoded by the tag processor
        // only, and a line separator stays
        assertThat(group("{\"backgroundImage\":{\"url\":\"a'b)c;d:e\"}}"))
                .isEqualTo(styled("background-image:url(&apos;a&apos;b)c;d:e&apos;);background-size:cover;"));
        assertThat(group("{\"backgroundImage\":{\"url\":\"\\u00e9\\u2028\"}}"))
                .isEqualTo(styled("background-image:url(&apos;é\u2028&apos;);background-size:cover;"));
    }

    @Test
    void existingStyleIsExtended() {
        String css = "background-image:url(x);background-size:cover;";
        String image = "{\"backgroundImage\":\"url(x)\"}";
        String open = "<div class=\"is-layout-flow wp-block-group-is-layout-flow has-background\" style=\"";
        // php: any non-empty text gets a ";" unless it ends with one ("0" included); "" and a bare attribute are
        // replaced
        assertThat(group(image, "<div style>x</div>")).isEqualTo(open + css + "\">x</div>");
        assertThat(group(image, "<div style=\"\">x</div>")).isEqualTo(open + css + "\">x</div>");
        assertThat(group(image, "<div style=\"0\">x</div>")).isEqualTo(open + "0;" + css + "\">x</div>");
        assertThat(group(image, "<div style=\" \">x</div>")).isEqualTo(open + " ;" + css + "\">x</div>");
        assertThat(group(image, "<div style=\"a;  \">x</div>")).isEqualTo(open + "a;  ;" + css + "\">x</div>");
        assertThat(group(image, "<div STYLE=\"a\">x</div>")).isEqualTo(open + "a;" + css + "\">x</div>");
        assertThat(group(image, "<div style=\"a\" style=\"b\">x</div>"))
                .isEqualTo(open + "a;" + css + "\" style=\"b\">x</div>");
        assertThat(group(image, "<div class=\"has-background  x \">x</div>"))
                .isEqualTo("<div style=\"" + css
                        + "\" class=\"has-background  x is-layout-flow wp-block-group-is-layout-flow\">x</div>");
        assertThat(group(image, "plain")).isEqualTo("plain");
    }

    @Test
    void supportsDecideTheParts() {
        // php: a gradient alone on a type that skips it, and any background of an unregistered type, change nothing;
        // a type without gradient support keeps the image and drops the gradient
        assertThat(
                        SupportsPipelines.doBlocks(
                                "block",
                                "<!-- wp:qw/bg-skipgrad {\"style\":{\"background\":{\"gradient\":\"linear-gradient(red,blue)\"}}} --><section></section><!-- /wp:qw/bg-skipgrad -->"))
                .isEqualTo("<section></section>");
        assertThat(
                        SupportsPipelines.doBlocks(
                                "block",
                                "<!-- wp:qw/nope {\"style\":{\"background\":{\"backgroundImage\":\"url(a)\"}}} --><section></section><!-- /wp:qw/nope -->"))
                .isEqualTo("<section></section>");
        assertThat(
                        SupportsPipelines.doBlocks(
                                "block",
                                "<!-- wp:qw/bg-img {\"style\":{\"background\":{\"backgroundImage\":\"url(a)\",\"gradient\":\"linear-gradient(red,blue)\"}}} --><section></section><!-- /wp:qw/bg-img -->"))
                .isEqualTo(
                        "<section class=\"has-background\" style=\"background-image:url(a);background-size:cover;\"></section>");
    }

    private static Map<Integer, JsonNode> readerD() {
        Map<Integer, JsonNode> out = new HashMap<>();
        try (InputStream in = BackgroundTest.class.getResourceAsStream("/supports-cases/bt.jsonl")) {
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.isBlank()) {
                    JsonNode rec = JSON.readTree(line);
                    out.put(rec.path("g").asInt(), rec);
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out;
    }
}
