package org.quarkword.theme.runtime.patterns;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.quarkword.blocks.BlockPattern;
import org.quarkword.blocks.HeaderList;

/**
 * The five list headers of a pattern file as WordPress 7.1.3's block patterns route prints them for PHP pattern files
 * holding the same header lines: split on runs of commas and white space, each piece keyed by its place among the
 * non-empty pieces, a {@code 0} piece dropped with its key, so a list with gaps prints as an object keyed by the kept
 * places; a header PHP calls empty leaves the field out, any other header whose pieces are all dropped prints
 * {@code []}.
 */
class PatternListHeadersTest {

    private static final Map<String, Function<BlockPattern, Optional<HeaderList>>> FIELDS = fields();

    private static Map<String, Function<BlockPattern, Optional<HeaderList>>> fields() {
        Map<String, Function<BlockPattern, Optional<HeaderList>>> fields = new LinkedHashMap<>();
        fields.put("Categories", BlockPattern::categories);
        fields.put("Keywords", BlockPattern::keywords);
        fields.put("Block Types", BlockPattern::blockTypes);
        fields.put("Post Types", BlockPattern::postTypes);
        fields.put("Template Types", BlockPattern::templateTypes);
        return fields;
    }

    /** The JSON the route prints for the header line {@code "<name>: <value>"}, or {@code (absent)}. */
    private static String printed(String name, String value) {
        return printed(
                pattern("<!--\n * Title: T\n * Slug: s/t\n * " + name + ": " + value + "\n-->\n<p>x</p>\n"), name);
    }

    private static String printed(BlockPattern pattern, String name) {
        return FIELDS.get(name)
                .apply(pattern)
                .map(list -> list.toJson().toString())
                .orElse("(absent)");
    }

    private static BlockPattern pattern(String text) {
        PatternFiles.Parsed parsed = PatternFiles.parse("patterns/p.html", text.getBytes(StandardCharsets.UTF_8));
        return parsed.pattern().orElseThrow().blockPattern(() -> "");
    }

    @Test
    void headerKeysKeepTheGapOfADroppedPiece() {
        assertThat(printed("Categories", "a, 0, b")).isEqualTo("{\"0\":\"a\",\"2\":\"b\"}");
        assertThat(printed("Keywords", "0, x")).isEqualTo("{\"1\":\"x\"}");
        assertThat(printed("Block Types", "core/group, , core/quote")).isEqualTo("[\"core/group\",\"core/quote\"]");
        assertThat(printed("Post Types", ",page")).isEqualTo("[\"page\"]");
        assertThat(printed("Template Types", "x 0 y")).isEqualTo("{\"0\":\"x\",\"2\":\"y\"}");
        assertThat(printed("Categories", "a,,b")).isEqualTo("[\"a\",\"b\"]");
        assertThat(printed("Keywords", "big hero, x")).isEqualTo("[\"big\",\"hero\",\"x\"]");
        assertThat(printed("Block Types", "core/group,,,core/quote")).isEqualTo("[\"core/group\",\"core/quote\"]");
        assertThat(printed("Post Types", "0,page,0")).isEqualTo("{\"1\":\"page\"}");
        assertThat(printed("Template Types", "0")).isEqualTo("(absent)");
        assertThat(printed("Keywords", "a 0 0 b")).isEqualTo("{\"0\":\"a\",\"3\":\"b\"}");
    }

    @Test
    void aHeaderWhosePiecesAreAllDroppedPrintsAnEmptyList() {
        assertThat(printed("Categories", ", ,")).isEqualTo("[]");
        assertThat(printed("Keywords", "0, 0")).isEqualTo("[]");
        assertThat(printed("Block Types", "0 ,0")).isEqualTo("[]");
        assertThat(printed("Post Types", ",")).isEqualTo("[]");
        assertThat(printed("Template Types", "00")).isEqualTo("[\"00\"]");
        assertThat(printed("Categories", "")).isEqualTo("(absent)");
    }

    @Test
    void hostileHeadersSplitAsWordPressSplitsThem() {
        // NUL separates nothing; PHP's trim takes it off the header's ends
        assertThat(printed("Categories", "\0a")).isEqualTo("[\"a\"]");
        assertThat(printed("Keywords", "a\0b, \0, 0\0")).isEqualTo("[\"a\\u0000b\",\"\\u0000\"]");
        assertThat(printed("Block Types", "0 \0")).isEqualTo("(absent)");
        assertThat(printed("Template Types", "0,\0")).isEqualTo("[]");
        // only a piece that is exactly 0 is dropped
        assertThat(printed("Post Types", "-0 0.0 0x0 false null"))
                .isEqualTo("[\"-0\",\"0.0\",\"0x0\",\"false\",\"null\"]");
        // spaces outside ASCII stay inside a piece; vertical tab and form feed separate
        assertThat(printed("Categories", "a\u00a0b, c\u3000d")).isEqualTo("[\"a\u00a0b\",\"c\u3000d\"]");
        assertThat(printed("Keywords", "e\u0085f g\u2028h")).isEqualTo("[\"e\u0085f\",\"g\u2028h\"]");
        assertThat(printed("Post Types", "x\013y\fz")).isEqualTo("[\"x\",\"y\",\"z\"]");
        assertThat(printed("Template Types", "0\t0\ta")).isEqualTo("{\"2\":\"a\"}");
        assertThat(printed("Template Types", "\r0\r")).isEqualTo("(absent)");
    }

    @Test
    void longHeadersAreReadUpToTheEightKilobyteLimit() {
        // 1,500 kept pieces between dropped ones: an object keyed 0, 2, ... 2998
        StringBuilder gaps = new StringBuilder("{");
        for (int key = 0; key <= 2998; key += 2) {
            gaps.append(key == 0 ? "" : ",").append('"').append(key).append("\":\"a\"");
        }
        assertThat(printed("Categories", "a,0,".repeat(1500)))
                .isEqualTo(gaps.append('}').toString());
        // the value starts at byte 58, as in the file WordPress read, and the header is read up to byte 8192: 4,067
        // pieces are kept and a header after the limit is not read
        BlockPattern cut = pattern("<!--\n * Title: Long h4\n * Slug: qwlistpat/h4\n * Keywords: " + "k,".repeat(5000)
                + "end\n * Categories: late\n-->\n<p>x</p>\n");
        assertThat(printed(cut, "Keywords"))
                .isEqualTo("[" + String.join(",", Collections.nCopies(4067, "\"k\"")) + "]");
        assertThat(printed(cut, "Categories")).isEqualTo("(absent)");
    }
}
