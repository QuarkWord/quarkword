package org.quarkword.lib.wpthemejson;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.quarkword.testing.wporacle.OracleJson;

/**
 * The global stylesheet as WordPress's callers compose it: {@code wp_get_global_stylesheet}, the front end's {@code
 * global-styles} items and the block editor's global styles entries. Unit tests run on own documents; the parity
 * methods ({@code -Pwp-parity}) compare whole theme chains with WordPress.
 */
class GlobalStylesheetTest {

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private static final CallerFacts BLOCK_THEME = new CallerFacts(true, true, false);

    private static final CallerFacts CLASSIC_WITH_THEME_JSON = new CallerFacts(false, true, false);

    /** Own block types: two on own selectors and one in the core namespace (whose chunks follow the style queue). */
    private static final ThemeJsonEnvironment ENVIRONMENT = ThemeJsonEnvironment.of(
                    List.of(
                            type("qwtj/g", ".g"),
                            type("qwtj/h", ".h"),
                            type("qwtj/e", ".e"),
                            type("core/qwtj-q", ".q")),
                    PhpSanitizeTitle.ascii())
            .withLimits(UserDataLimits.none());

    private static BlockTypeData type(String name, String root) {
        return new BlockTypeData(name, SheetFixtures.json("{\"root\":\"" + root + "\"}"), null, List.of());
    }

    private static ThemeJson document(String text) {
        return ENVIRONMENT.create(SheetFixtures.json(text), Origin.THEME);
    }

    /** Styles for the own blocks: a block with a link element, a block, an unstyled block, the root custom CSS. */
    private static final String BLOCKS = "{\"version\":3,\"styles\":{\"css\":\"p{margin:0}\",\"blocks\":{"
            + "\"qwtj/g\":{\"color\":{\"text\":\"red\"},\"elements\":{\"link\":{\"color\":{\"text\":\"blue\"}}}},"
            + "\"qwtj/h\":{\"color\":{\"text\":\"green\"}},\"qwtj/e\":{}}}}";

    @Test
    void ha59CustomizerTrimmedThenCustomCss() {
        ThemeJson merged = document(BLOCKS);
        String first = GlobalStylesheet.frontParts(merged, BLOCK_THEME, " \n h1{a:b} \t", true, h -> false)
                .parts()
                .get(0);
        assertThat(first).endsWith("}\nh1{a:b}p{margin:0}");
        // a trimmed "0" is appended without the line feed, whitespace alone adds nothing
        assertThat(GlobalStylesheet.frontParts(merged, BLOCK_THEME, "\n0\n", true, h -> false)
                        .parts()
                        .get(0))
                .endsWith("}0p{margin:0}");
        assertThat(GlobalStylesheet.frontParts(merged, BLOCK_THEME, "  \t", true, h -> false)
                        .parts()
                        .get(0))
                .endsWith("}p{margin:0}");
        assertThat(GlobalStylesheet.frontParts(merged, BLOCK_THEME, "\u00a0x", true, h -> false)
                        .parts()
                        .get(0))
                .endsWith("}\n\u00a0xp{margin:0}");
    }

    @Test
    void ha59ClassicThemesLeaveCustomizerAndCustomCssOut() {
        ThemeJson merged = document(BLOCKS);
        String first = GlobalStylesheet.frontParts(merged, CLASSIC_WITH_THEME_JSON, "h1{a:b}", true, h -> false)
                .parts()
                .get(0);
        assertThat(first)
                .doesNotContain("h1{a:b}")
                .doesNotContain("p{margin:0}")
                .endsWith("}");
    }

    @Test
    void ha57NonCoreChunksAlwaysFollowTheFirstItem() {
        List<String> parts = GlobalStylesheet.frontParts(document(BLOCKS), BLOCK_THEME, "", true, h -> false)
                .parts();
        assertThat(parts.subList(1, parts.size()))
                .containsExactly(
                        ":root :where(.g){color: red;}",
                        ":root :where(.g a:where(:not(.wp-element-button))){color: blue;}",
                        ":root :where(.h){color: green;}");
        // the block nodes are not in the first item
        assertThat(parts.get(0)).doesNotContain(".g").doesNotContain(".h");
    }

    @Test
    void ha57CoreChunksFollowTheQueueWhenOnDemand() {
        ThemeJson merged = document("{\"version\":3,\"styles\":{\"blocks\":{"
                + "\"core/qwtj-q\":{\"color\":{\"text\":\"red\"},"
                + "\"elements\":{\"link\":{\"color\":{\"text\":\"blue\"}}}},"
                + "\"qwtj/h\":{\"color\":{\"text\":\"green\"}}}}}");
        List<String> asked = new ArrayList<>();
        List<String> parts = GlobalStylesheet.frontParts(merged, BLOCK_THEME, "", true, h -> {
                    asked.add(h);
                    return false;
                })
                .parts();
        assertThat(asked).containsExactly("wp-block-qwtj-q", "wp-block-qwtj-q");
        assertThat(parts.subList(1, parts.size())).containsExactly(":root :where(.h){color: green;}");
        List<String> queued = GlobalStylesheet.frontParts(merged, BLOCK_THEME, "", true, "wp-block-qwtj-q"::equals)
                .parts();
        assertThat(queued.subList(1, queued.size()))
                .containsExactly(
                        ":root :where(.q){color: red;}",
                        ":root :where(.q a:where(:not(.wp-element-button))){color: blue;}",
                        ":root :where(.h){color: green;}");
        List<String> all = GlobalStylesheet.frontParts(merged, BLOCK_THEME, "", false, h -> {
                    throw new AssertionError("the queue is read only on demand");
                })
                .parts();
        assertThat(all).isEqualTo(queued);
        assertThat(GlobalStylesheet.blockChunks(merged, BLOCK_THEME))
                .extracting(BlockChunk::blockName)
                .containsExactly("core/qwtj-q", "core/qwtj-q", "qwtj/h");
    }

    @Test
    void ha57EmptyFirstItemMeansNoItems() {
        ThemeJson empty = document("{\"version\":3}");
        assertThat(GlobalStylesheet.frontParts(empty, BLOCK_THEME, "", true, h -> true)
                        .parts())
                .isEmpty();
        assertThat(GlobalStylesheet.frontParts(empty, BLOCK_THEME, "h1{a:b}", true, h -> true)
                        .parts())
                .containsExactly("\nh1{a:b}");
        // a first item of "0" is empty to PHP: nothing is registered
        assertThat(GlobalStylesheet.frontParts(empty, BLOCK_THEME, " 0 ", true, h -> true)
                        .parts())
                .isEmpty();
        assertThat(GlobalStylesheet.frontParts(empty, BLOCK_THEME, "0", true, h -> true)
                        .parts())
                .isEmpty();
    }

    @Test
    void ha63StyleTagsStoredAsWordPressStoresThem() {
        List<String> warnings = new ArrayList<>();
        Map<String, String> cases = new LinkedHashMap<>();
        cases.put(":root :where(.g){color:red;x<style>b</style>y}", ":root :where(.g){color:red;xby}");
        cases.put(
                ":root :where(.g){color:red;<STYLE a=1>b</Style >c</sTyle>d}",
                ":root :where(.g){color:red;b</Style >cd}");
        cases.put(
                ":root :where(.g){color:red;a<style>b</style>c<style>d</style>e}",
                ":root :where(.g){color:red;ab</style>c<style>de}");
        cases.put(":root :where(.g){color:red;a<style\n>b\n</style>c }", ":root :where(.g){color:red;ab\nc }");
        cases.put("x\nq</style>  a{}</style>  \n", "x\nq</style>  a{}</style>");
        cases.put(":root :where(.g){color:red;</style}", ":root :where(.g){color:red;</style}");
        cases.forEach((in, out) ->
                assertThat(GlobalStylesheet.inlineItem(in, warnings)).as(in).isEqualTo(out));
        assertThat(warnings).hasSize(5).containsOnly(GlobalStylesheet.STYLE_TAG_NOTICE);
    }

    @Test
    void hc38EditorEntriesInOrderWithCustomCssAlways() {
        GlobalStylesheet.EditorEntries none = GlobalStylesheet.editorEntries(document("{\"version\":3}"), BLOCK_THEME);
        assertThat(none.entries()).containsExactly(new EditorStyle("", "user", true));
        ThemeJson merged = document("{\"version\":3,\"settings\":{\"color\":{\"palette\":"
                + "[{\"slug\":\"a\",\"color\":\"#000\",\"name\":\"A\"}]}},\"styles\":{\"css\":\"p{margin:0}\"}}");
        List<EditorStyle> entries =
                GlobalStylesheet.editorEntries(merged, BLOCK_THEME).entries();
        assertThat(entries).extracting(EditorStyle::type).containsExactly("presets", "presets", "theme", "user");
        assertThat(entries).allMatch(EditorStyle::isGlobalStyles);
        assertThat(entries.get(0).css()).isEqualTo(":root{--wp--preset--color--a: #000;}");
        assertThat(entries.get(1).css()).startsWith(".has-a-color{color: var(--wp--preset--color--a) !important;}");
        assertThat(entries.get(3).css()).isEqualTo("p{margin:0}");
    }

    // parity

    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    void ha34ConcatenationOrder() throws Exception {
        Caller tt5 = caller("tt5");
        List<ParityCases.ParityCase> cases = new ArrayList<>();
        cases.add(tt5.parity("default", "global_stylesheet", tt5.in()));
        for (String type : List.of("variables", "styles", "presets")) {
            ObjectNode typed = tt5.in();
            typed.putArray("types").add(type);
            cases.add(tt5.parity(type, "global_stylesheet", typed));
        }
        Map<String, ParityCases.Answer> answers = ParityCases.run(cases);
        ThemeJson merged = tt5.merged();
        List<Integer> sizes = new ArrayList<>();
        for (String type : List.of("variables", "styles", "presets")) {
            String css = GlobalStylesheet.of(merged, EnumSet.of(type(type)), tt5.facts())
                    .css();
            assertThat(css).isEqualTo(answers.get(type).value().path("css").asText());
            sizes.add(css.length());
        }
        String sheet = GlobalStylesheet.of(merged, Set.of(), tt5.facts()).css();
        assertThat(sheet).isEqualTo(answers.get("default").value().path("css").asText());
        assertThat(sizes).containsExactly(3_951, 13_615, 7_622);
        assertThat(sheet).hasSize(25_188);
    }

    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    void ha34BaseLayoutForClassicWithoutThemeJson() throws Exception {
        Caller classic = caller("classic");
        ObjectNode in = classic.in();
        in.putArray("types").add("styles");
        String wordpress = ParityCases.run(List.of(classic.parity("styles", "global_stylesheet", in)))
                .get("styles")
                .value()
                .path("css")
                .asText();
        assertThat(classic.facts()).isEqualTo(new CallerFacts(false, false, false));
        String ours = GlobalStylesheet.of(classic.merged(), EnumSet.of(StylesheetType.STYLES), classic.facts())
                .css();
        assertThat(ours).isEqualTo(wordpress);
        // with theme.json the same data prints the whole layout rules, not only the base ones
        assertThat(GlobalStylesheet.of(classic.merged(), EnumSet.of(StylesheetType.STYLES), CLASSIC_WITH_THEME_JSON)
                        .css())
                .isNotEqualTo(ours)
                .hasSizeGreaterThan(ours.length());
    }

    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    void ha37BlockNodesFilteredOnTheFront() throws Exception {
        JsonNode page = caller("tt5").page(true);
        assertThat(page.path("ours").get(0).asText())
                .hasSize(16_633)
                .isEqualTo(page.path("wordpress").get(0).asText());
    }

    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    void ha57OnDemandChunksFollowQueue() throws Exception {
        for (Map.Entry<String, Integer> e :
                Map.of("full-queue", 7, "tt5-queue", 6).entrySet()) {
            JsonNode page = caller(e.getKey()).page(true);
            assertThat(page.path("ours")).as(e.getKey()).isEqualTo(page.path("wordpress"));
            assertThat(page.path("ours")).as(e.getKey()).hasSize(e.getValue());
        }
    }

    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    void ha57AllChunksWhenNotOnDemand() throws Exception {
        JsonNode page = caller("tt5").page(false);
        assertThat(page.path("ours")).isEqualTo(page.path("wordpress")).hasSize(46);
    }

    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    void ha59CustomizerThenCustomCss() throws Exception {
        JsonNode page = caller("u-customizer").page(true);
        assertThat(page.path("ours")).isEqualTo(page.path("wordpress")).hasSize(1);
        assertThat(page.path("ours").get(0).asText())
                .hasSize(16_670)
                .endsWith("!important;}\nh1{color:olive}body{background:pink}");
    }

    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    void hc38EditorEntries() throws Exception {
        Caller tt5 = caller("tt5");
        JsonNode wordpress = ParityCases.run(List.of(tt5.parity("editor", "editor_styles", tt5.in())))
                .get("editor")
                .value();
        GlobalStylesheet.EditorEntries ours = GlobalStylesheet.editorEntries(tt5.merged(), tt5.facts());
        assertThat(ours.entries()).extracting(e -> e.css().length()).containsExactly(3_951, 7_622, 13_615, 0);
        assertThat(ours.entries()).extracting(EditorStyle::type).containsExactly("presets", "presets", "theme", "user");
        List<EditorStyle> theirs = new ArrayList<>();
        wordpress
                .path("entries")
                .forEach(e -> theirs.add(new EditorStyle(
                        e.path("css").asText(),
                        e.path("__unstableType").asText(),
                        e.path("isGlobalStyles").asBoolean())));
        assertThat(ours.entries()).isEqualTo(theirs);
    }

    private static StylesheetType type(String key) {
        return Functions.types(NODES.arrayNode().add(key)).iterator().next();
    }

    /** A sheet case's session, its arguments and its merged data as the callers read it. */
    record Caller(ParityCases.Session session, ObjectNode base, ThemeJsonEnvironment environment) {

        ObjectNode in() {
            return base.deepCopy();
        }

        ParityCases.ParityCase parity(String id, String fn, ObjectNode in) {
            return new ParityCases.ParityCase(id, fn, in, session);
        }

        ThemeJson merged() throws Exception {
            return Functions.callerMerged(in(), environment);
        }

        CallerFacts facts() throws Exception {
            return Functions.facts(in());
        }

        /** The page items of WordPress and of the library as {@code {wordpress, ours}}, in a php process of its own. */
        JsonNode page(boolean onDemand) throws Exception {
            ObjectNode in = in().put("onDemand", onDemand);
            in.set("queue", base.path("sessionQueue"));
            JsonNode wordpress = ParityCases.runEach(List.of(parity("page", "page", in)))
                    .get("page")
                    .value();
            in.set("queue", wordpress.path("queue"));
            in.put("onDemand", wordpress.path("onDemand").asBoolean());
            JsonNode ours = Functions.ours("page", in, environment);
            assertThat(ours.path("warnings")).isEqualTo(wordpress.path("warnings"));
            ObjectNode both = NODES.objectNode();
            both.set("wordpress", wordpress.path("parts"));
            both.set("ours", ours.path("parts"));
            return both;
        }
    }

    /** The caller of the sheet case {@code id} of the stylesheet parity cases. */
    static Caller caller(String id) throws Exception {
        Path tree = ReleaseTree.ensure();
        for (JsonNode c : OracleJson.MAPPER
                .readTree(StylesheetParityTest.SHEET_CASES.toFile())
                .path("sessions")) {
            if (!c.path("id").asText().equals(id)) {
                continue;
            }
            ParityCases.Session session = StylesheetParityTest.session(c, tree);
            ObjectNode in = NODES.objectNode();
            in.put("stylesheet", session.theme());
            in.put("template", session.template() == null ? session.theme() : session.template());
            in.put("userContent", session.userContent());
            in.put("customizerCss", session.customizerCss());
            in.set("sessionQueue", c.path("queue").isArray() ? c.get("queue") : NODES.arrayNode());
            JsonNode supports = ParityCases.run(List.of(
                            new ParityCases.ParityCase("supports", "supports_settings", in.deepCopy(), session)))
                    .get("supports")
                    .value();
            in.set("supportValues", supports.path("support"));
            ThemeJsonEnvironment environment =
                    ParityCases.environment(session, PhpSanitizeTitle.ascii()).withLimits(UserDataLimits.none());
            return new Caller(session, in, environment);
        }
        throw new IllegalArgumentException("no sheet case " + id);
    }
}
