package org.quarkword.blocks;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;

class PatternResolverTest {

    private final Map<String, BlockPattern> registered = new HashMap<>();
    private final List<String> warnings = new ArrayList<>();

    private BlockPattern register(BlockPattern pattern) {
        registered.put(pattern.name(), pattern);
        return pattern;
    }

    private BlockPattern register(String name, String title, String content) {
        return register(BlockPattern.builder(name, title, content).build());
    }

    private PatternResolver resolver(int limit) {
        return new PatternResolver(name -> Optional.ofNullable(registered.get(name)), limit, warnings::add);
    }

    private static String ref(String slug) {
        return "<!-- wp:pattern {\"slug\":\"" + slug + "\"} /-->";
    }

    /** The blocks of the whole tree, in document order. */
    private static List<Block> everyBlock(String content) {
        List<Block> all = new ArrayList<>();
        List<Block> pending = new ArrayList<>(WpBlocks.parse(content));
        while (!pending.isEmpty()) {
            Block block = pending.remove(pending.size() - 1);
            all.add(block);
            pending.addAll(block.innerBlocks());
        }
        return all;
    }

    private static long count(String content, String name) {
        return everyBlock(content).stream()
                .filter(block -> name.equals(block.name()))
                .count();
    }

    @Test
    void resolvesLikeWordPress() {
        // the harness's patterns of b11, registered as WordPress's must-use plugin registers them
        BlockPattern inner = register(
                BlockPattern.builder("qp/inner", "Inner", "<!-- wp:paragraph --><p>Inner</p><!-- /wp:paragraph -->")
                        .categories(List.of("buttons", "columns", "query", "x"))
                        .build());
        BlockPattern outer = register(
                "qp/outer",
                "Outer",
                "<!-- wp:group --><div class=\"wp-block-group\">" + ref("qp/inner") + ref("qp/missing")
                        + ref("qp/outer") + "</div><!-- /wp:group -->");
        PatternResolver resolver = resolver(10000);

        assertThat(resolver.content(inner)).isEqualTo("<!-- wp:paragraph --><p>Inner</p><!-- /wp:paragraph -->");
        // WordPress's answer, recorded: the pattern listed is not on the chain, so its self reference is expanded
        // once; inside that copy the self reference is removed; unknown slugs stay; a single inserted block gets the
        // metadata of its pattern, categories as registered
        assertThat(resolver.content(outer))
                .isEqualTo("<!-- wp:group --><div class=\"wp-block-group\"><!-- wp:paragraph {\"metadata\":"
                        + "{\"patternName\":\"qp/inner\",\"name\":\"Inner\",\"categories\":[\"buttons\",\"columns\","
                        + "\"query\",\"x\"]}} --><p>Inner</p><!-- /wp:paragraph --><!-- wp:pattern"
                        + " {\"slug\":\"qp/missing\"} /--><!-- wp:group {\"metadata\":{\"patternName\":\"qp/outer\","
                        + "\"name\":\"Outer\"}} --><div class=\"wp-block-group\"><!-- wp:paragraph {\"metadata\":"
                        + "{\"patternName\":\"qp/inner\",\"name\":\"Inner\",\"categories\":[\"buttons\",\"columns\","
                        + "\"query\",\"x\"]}} --><p>Inner</p><!-- /wp:paragraph --><!-- wp:pattern"
                        + " {\"slug\":\"qp/missing\"} /--></div><!-- /wp:group --></div><!-- /wp:group -->");
        assertThat(warnings).isEmpty();
    }

    @Test
    void insertedPatternKeepsTheKeysOfItsCategories() {
        // theme patterns whose headers ("Categories: a, 0, b", "Categories: buttons, 0, query, columns") left gaps:
        // WordPress's metadata holds the categories as registered (not renamed), keys kept, as an object
        register(BlockPattern.builder(
                        "qwlistpat/gaps",
                        "Gaps",
                        "<!-- wp:group {\"layout\":{\"type\":\"constrained\"}} --><div class=\"wp-block-group\">"
                                + "<!-- wp:paragraph --><p>gaps</p><!-- /wp:paragraph --></div><!-- /wp:group -->")
                .categories(new HeaderList(List.of("a", "b"), List.of(0, 2)))
                .build());
        register(BlockPattern.builder(
                        "qwlistpat/renamed",
                        "Renamed",
                        "<!-- wp:group {\"layout\":{\"type\":\"constrained\"}} --><div class=\"wp-block-group\">"
                                + "<!-- wp:paragraph --><p>renamed</p><!-- /wp:paragraph --></div><!-- /wp:group -->")
                .categories(new HeaderList(List.of("buttons", "query", "columns"), List.of(0, 2, 3)))
                .build());
        BlockPattern outer = register("qwlistpat/outer", "Outer", ref("qwlistpat/gaps") + ref("qwlistpat/renamed"));
        assertThat(resolver(10000).content(outer))
                .isEqualTo("<!-- wp:group {\"layout\":{\"type\":\"constrained\"},\"metadata\":{\"patternName\":"
                        + "\"qwlistpat/gaps\",\"name\":\"Gaps\",\"categories\":{\"0\":\"a\",\"2\":\"b\"}}} -->"
                        + "<div class=\"wp-block-group\"><!-- wp:paragraph --><p>gaps</p><!-- /wp:paragraph --></div>"
                        + "<!-- /wp:group --><!-- wp:group {\"layout\":{\"type\":\"constrained\"},\"metadata\":"
                        + "{\"patternName\":\"qwlistpat/renamed\",\"name\":\"Renamed\",\"categories\":{\"0\":"
                        + "\"buttons\",\"2\":\"query\",\"3\":\"columns\"}}} --><div class=\"wp-block-group\">"
                        + "<!-- wp:paragraph --><p>renamed</p><!-- /wp:paragraph --></div><!-- /wp:group -->");
    }

    @Test
    void blocksOwnCategoriesKeepTheirKeysWhenSanitized() {
        // a pattern without categories whose single block holds its own: WordPress sanitizes each value as a text
        // field and keeps the keys, an object staying an object and a list a list
        register(
                "qwlistpat/own",
                "own",
                "<!-- wp:paragraph {\"metadata\":{\"categories\":{\"1\":\"<b>x</b>  y\","
                        + "\"3\":\"z\"}}} --><p>o</p><!-- /wp:paragraph -->");
        register(
                "qwlistpat/ownlist",
                "ownlist",
                "<!-- wp:paragraph {\"metadata\":{\"categories\":[\"<b>x</b>  y\","
                        + "\"z\"]}} --><p>o</p><!-- /wp:paragraph -->");
        BlockPattern outer =
                register("qwlistpat/ownouter", "ownouter", ref("qwlistpat/own") + ref("qwlistpat/ownlist") + "\n");
        assertThat(resolver(10000).content(outer))
                .isEqualTo("<!-- wp:paragraph {\"metadata\":{\"categories\":{\"1\":\"x y\",\"3\":\"z\"},"
                        + "\"patternName\":\"qwlistpat/own\",\"name\":\"own\"}} --><p>o</p><!-- /wp:paragraph -->"
                        + "<!-- wp:paragraph {\"metadata\":{\"categories\":[\"x y\",\"z\"],\"patternName\":"
                        + "\"qwlistpat/ownlist\",\"name\":\"ownlist\"}} --><p>o</p><!-- /wp:paragraph -->\n");
    }

    @Test
    void blocksOwnScalarCategoriesAreSanitizedWhenTrue() {
        // a number or boolean PHP calls true becomes text; 0 and false stay as they are
        for (String[] pair : new String[][] {{"5", "\"5\""}, {"true", "\"1\""}, {"0", "0"}, {"false", "false"}}) {
            String name = "qwlistpat/scalar-" + pair[0];
            register(
                    name,
                    "scalar",
                    "<!-- wp:paragraph {\"metadata\":{\"categories\":" + pair[0]
                            + "}} --><p>o</p><!-- /wp:paragraph -->");
            BlockPattern outer = register("qwlistpat/outer-" + pair[0], "outer", ref(name));
            assertThat(resolver(10000).content(outer))
                    .as(pair[0])
                    .isEqualTo("<!-- wp:paragraph {\"metadata\":{\"categories\":" + pair[1]
                            + ",\"patternName\":\"" + name + "\",\"name\":\"scalar\"}} --><p>o</p>"
                            + "<!-- /wp:paragraph -->");
        }
    }

    @Test
    void blocksOwnNumberCategoriesAreTheTextWordPressReadsBack() {
        // WordPress reads the inserted pattern's markup back before the cast: a whole number below 1e17 is then an
        // integer, any other number a float cast as PHP casts one (14 significant digits)
        String[][] pairs = {
            {"1.0", "\"1\""},
            {"5.0", "\"5\""},
            {"1e20", "\"1.0E+20\""},
            {"1E-7", "\"1.0E-7\""},
            {"0.1", "\"0.1\""},
            {"-2.50", "\"-2.5\""},
            {"100000000000000000000", "\"1.0E+20\""},
            {"123456789012345.0", "\"123456789012345\""},
            {"1234567890123456.0", "\"1234567890123456\""},
            {"1e15", "\"1000000000000000\""},
            {"0.30000000000000004", "\"0.3\""},
            {"12345678901234.5", "\"12345678901234\""},
            {"1.23456789012345678", "\"1.2345678901235\""},
            {"99999999999999.9", "\"1.0E+14\""},
            {"123456789012345678.0", "\"1.2345678901235E+17\""},
            {"0.00001234", "\"1.234E-5\""},
            {"0.0001234", "\"0.0001234\""},
            {"1e17", "\"1.0E+17\""},
            {"99999999999999984.0", "\"99999999999999980\""},
            {"{\"1\":1.0,\"3\":2.50}", "{\"1\":\"1\",\"3\":\"2.5\"}"},
            {
                "[1e15,-0.0,1234567890123456.0,9007199254740993.0,-5.0]",
                "[\"1000000000000000\",\"0\",\"1234567890123456\",\"9007199254740992\",\"-5\"]"
            }
        };
        for (int i = 0; i < pairs.length; i++) {
            String name = "qwfl/inner-" + i;
            register(
                    name,
                    "Inner",
                    "<!-- wp:paragraph {\"metadata\":{\"categories\":" + pairs[i][0]
                            + "}} --><p>o</p><!-- /wp:paragraph -->");
            BlockPattern outer = register("qwfl/outer-" + i, "Outer", ref(name));
            assertThat(resolver(10000).content(outer))
                    .as(pairs[i][0])
                    .isEqualTo("<!-- wp:paragraph {\"metadata\":{\"categories\":" + pairs[i][1]
                            + ",\"patternName\":\"" + name + "\",\"name\":\"Inner\"}} --><p>o</p>"
                            + "<!-- /wp:paragraph -->");
        }
    }

    @Test
    void anInsertedBlocksNegativeZeroIsReadBackAsZero() {
        // php run: WordPress reads the inserted markup back, so -0.0 is the integer 0 there; other numbers print as
        // its JSON encoder prints them
        register(
                "qwfl/inner-attrs",
                "Inner",
                "<!-- wp:paragraph {\"k\":1.0,\"z\":1e15,\"n\":-0.0,\"big\":1e20,\"f\":0.5,"
                        + "\"i\":1234567890123456.0,\"j\":123456789012345678.0,\"metadata\":{\"categories\":"
                        + "[1e15,-0.0,1234567890123456.0,9007199254740993.0,-5.0]}} --><p>o</p><!-- /wp:paragraph -->");
        BlockPattern outer = register("qwfl/outer-attrs", "Outer", ref("qwfl/inner-attrs"));
        assertThat(resolver(10000).content(outer))
                .isEqualTo("<!-- wp:paragraph {\"k\":1,\"z\":1000000000000000,\"n\":0,\"big\":1.0e+20,\"f\":0.5,"
                        + "\"i\":1234567890123456,\"j\":1.2345678901234568e+17,\"metadata\":{\"categories\":"
                        + "[\"1000000000000000\",\"0\",\"1234567890123456\",\"9007199254740992\",\"-5\"],"
                        + "\"patternName\":\"qwfl/inner-attrs\",\"name\":\"Inner\"}} --><p>o</p>"
                        + "<!-- /wp:paragraph -->");
    }

    @Test
    void nestedContentIsTrimmedAndTheTopLevelIsNot() {
        register("p/two", "Two", "\n<!-- wp:a /-->\n<!-- wp:b /-->\n");
        BlockPattern top = register("p/top", "Top", " \n" + ref("p/two") + "\n" + ref("p/two") + "\t\n");
        // the listed pattern's own whitespace stays, as the recorded theme patterns keep their newlines (b08); the
        // inserted pattern is trimmed and has three top-level blocks (text between them is one), so no metadata
        assertThat(resolver(10000).content(top))
                .isEqualTo(" \n<!-- wp:a /-->\n<!-- wp:b /-->\n<!-- wp:a /-->\n<!-- wp:b /-->\t\n");
        BlockPattern spaced = register("p/spaced", "Spaced", "<!-- wp:a {\"k\" : 1} --><p>x</p><!-- /wp:a -->");
        assertThat(resolver(10000).content(spaced)).isEqualTo("<!-- wp:a {\"k\":1} --><p>x</p><!-- /wp:a -->");
    }

    @Test
    void cyclesAreRemoved() {
        // derived from b11's self-reference result, not recorded (ruling R1): a is not on the chain while a itself is
        // resolved, so b's copy holds a's blocks once, whose reference to b is removed
        BlockPattern a =
                register("p/a", "A", "<!-- wp:group --><div class=\"a\">" + ref("p/b") + "</div><!-- /wp:group -->");
        register("p/b", "B", "<!-- wp:group --><div class=\"b\">" + ref("p/a") + "</div><!-- /wp:group -->");

        String content = resolver(10000).content(a);

        assertThat(content)
                .isEqualTo("<!-- wp:group --><div class=\"a\"><!-- wp:group {\"metadata\":{\"patternName\":\"p/b\","
                        + "\"name\":\"B\"}} --><div class=\"b\"><!-- wp:group {\"metadata\":{\"patternName\":\"p/a\","
                        + "\"name\":\"A\"}} --><div class=\"a\"></div><!-- /wp:group --></div><!-- /wp:group -->"
                        + "</div><!-- /wp:group -->");
        assertThat(count(content, "core/pattern")).isZero();
    }

    @Test
    void theTextAroundARemovedReferenceStays() {
        BlockPattern self = register(
                "p/self",
                "Self",
                "<!-- wp:group --><div>x" + ref("p/self") + "y<!-- wp:a /-->z</div><!-- /wp:group -->");
        assertThat(resolver(10000).content(self))
                .isEqualTo("<!-- wp:group --><div>x<!-- wp:group {\"metadata\":{\"patternName\":\"p/self\","
                        + "\"name\":\"Self\"}} --><div>xy<!-- wp:a /-->z</div><!-- /wp:group -->y<!-- wp:a /-->z"
                        + "</div><!-- /wp:group -->");
    }

    @Test
    void metadataKeepsWhatThePatternLacksAndIsSanitized() {
        register(BlockPattern.builder(
                        "p/meta",
                        "Ti<b>tle</b>\n x",
                        "<!-- wp:a {\"metadata\":{\"name\":\"Old\",\"bindings\":{\"k\":1},\"description\":\"Kept\"}}"
                                + " /-->")
                .categories(List.of(" spaced\tcategory ", "<i>x</i>"))
                .build());
        register(BlockPattern.builder("p/described", "D", "<!-- wp:a /-->")
                .description("One\n<b>two</b>  three")
                .build());
        BlockPattern top = register("p/top", "Top", ref("p/meta") + ref("p/described"));

        // the names WordPress's array assignment keeps in place, the new ones after them (PHP's rule, derived)
        assertThat(resolver(10000).content(top))
                .isEqualTo("<!-- wp:a {\"metadata\":{\"name\":\"Title x\",\"bindings\":{\"k\":1},"
                        + "\"description\":\"Kept\",\"patternName\":\"p/meta\",\"categories\":[\"spaced category\","
                        + "\"x\"]}} /--><!-- wp:a {\"metadata\":{\"patternName\":\"p/described\",\"name\":\"D\","
                        + "\"description\":\"One two three\"}} /-->");
    }

    @Test
    void fallbackMetadataIsSanitizedAndFalsyTitlesSkipped() {
        // a pattern without description or categories: the block's own values are taken, cast to text and sanitized,
        // as WordPress passes whichever value it takes through its text sanitizer; a "0" title or description is
        // skipped, and the block's own value then stays as it is
        register(
                "p/bare",
                "0",
                "<!-- wp:a {\"metadata\":{\"description\":7,\"categories\":[\" c \",true]," + "\"name\":5}} /-->");
        register(BlockPattern.builder("p/zero", "Z", "<!-- wp:a /-->")
                .description("0")
                .build());
        BlockPattern top = register("p/top", "Top", ref("p/bare") + ref("p/zero"));

        assertThat(resolver(10000).content(top))
                .isEqualTo("<!-- wp:a {\"metadata\":{\"description\":\"7\",\"categories\":[\"c\",\"1\"],\"name\":5,"
                        + "\"patternName\":\"p/bare\"}} /--><!-- wp:a {\"metadata\":{\"patternName\":\"p/zero\","
                        + "\"name\":\"Z\"}} /-->");
    }

    @Test
    void fanOutStopsAtTheLimit() {
        register("p/b", "B", "<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->".repeat(500));
        BlockPattern a = register("p/a", "A", ref("p/b").repeat(500));

        String content = resolver(1000).content(a);

        List<Block> top = WpBlocks.parse(content);
        assertThat(top).hasSize(1498);
        assertThat(top.subList(0, 1000)).allMatch(block -> "core/paragraph".equals(block.name()));
        assertThat(top.subList(1000, 1498)).allMatch(block -> "core/pattern".equals(block.name()));
        assertThat(warnings).hasSize(1);
        assertThat(warnings.get(0)).contains("p/a").contains("1000");
    }

    @Test
    void exponentialFanOutIsBounded() {
        // each level doubles: 2^40 paragraphs if nothing stopped it
        for (int level = 0; level < 40; level++) {
            register("p/" + level, "L" + level, ref("p/" + (level + 1)) + ref("p/" + (level + 1)));
        }
        register("p/40", "L40", "<!-- wp:paragraph --><p>x</p><!-- /wp:paragraph -->");

        String content = resolver(10000).content(registered.get("p/0"));

        assertThat(count(content, "core/paragraph")).isPositive().isLessThanOrEqualTo(10000);
        assertThat(count(content, "core/pattern")).isPositive();
        assertThat(warnings).hasSize(1);
    }

    @Test
    void deepChainsDoNotOverflow() {
        for (int i = 1; i < 200; i++) {
            register("p/" + i, "P" + i, "<!-- wp:group --><div>" + ref("p/" + (i + 1)) + "</div><!-- /wp:group -->");
        }
        register("p/200", "P200", "<!-- wp:paragraph --><p>end</p><!-- /wp:paragraph -->");

        String content = resolver(10000).content(registered.get("p/1"));

        assertThat(count(content, "core/group")).isEqualTo(199);
        assertThat(count(content, "core/paragraph")).isEqualTo(1);
        assertThat(count(content, "core/pattern")).isZero();
        assertThat(warnings).isEmpty();
    }

    @Test
    void chainsDeeperThanTheParserAllowsStop() {
        for (int i = 1; i < 5000; i++) {
            register("p/" + i, "P" + i, "<!-- wp:group --><div>" + ref("p/" + (i + 1)) + "</div><!-- /wp:group -->");
        }
        register("p/5000", "P5000", "<!-- wp:paragraph --><p>end</p><!-- /wp:paragraph -->");

        String content = resolver(1_000_000).content(registered.get("p/1"));

        // the answer parses again (no deeper than the parser reads) and keeps the reference where it stopped
        assertThat(count(content, "core/pattern")).isEqualTo(1);
        assertThat(count(content, "core/paragraph")).isZero();
        assertThat(warnings).hasSize(1);
    }

    @Test
    void longChainsOfBareReferencesStop() {
        for (int i = 1; i < 5000; i++) {
            register("p/" + i, "P" + i, ref("p/" + (i + 1)));
        }
        register("p/5000", "P5000", "<!-- wp:paragraph --><p>end</p><!-- /wp:paragraph -->");

        String content = resolver(1_000_000).content(registered.get("p/1"));

        assertThat(WpBlocks.parse(content)).hasSize(1);
        assertThat(count(content, "core/pattern")).isEqualTo(1);
        assertThat(warnings).hasSize(1);
    }

    @Test
    void unparsableAttributesStay() {
        BlockPattern broken = register("p/broken", "Broken", "<!-- wp:pattern {\"slug\": -->");
        assertThat(resolver(10000).content(broken)).isEqualTo("<!-- wp:pattern {\"slug\": -->");
        // a slug PHP calls empty, one that is not text, and none at all stay where they are
        register("0", "Zero", "<!-- wp:a /-->");
        BlockPattern empty = register(
                "p/empty",
                "Empty",
                "<!-- wp:pattern /--><!-- wp:pattern {\"slug\":\"\"} /--><!-- wp:pattern {\"slug\":\"0\"} /-->"
                        + "<!-- wp:pattern {\"slug\":5} /--><!-- wp:pattern {\"slug\":} /-->");
        assertThat(resolver(10000).content(empty))
                .isEqualTo("<!-- wp:pattern /--><!-- wp:pattern {\"slug\":\"\"} /--><!-- wp:pattern"
                        + " {\"slug\":\"0\"} /--><!-- wp:pattern {\"slug\":5} /--><!-- wp:pattern /-->");
    }
}
