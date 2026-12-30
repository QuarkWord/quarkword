package org.quarkword.theme.runtime.patterns;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.qute.RawString;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.quarkword.blocks.BlockPattern;
import org.quarkword.blocks.HeaderList;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.theme.qute.SiteApi;
import org.quarkword.theme.runtime.qute.BlocksNamespace;
import org.quarkword.theme.runtime.qute.QutePage;
import org.quarkword.theme.runtime.qute.ThemeEngine;
import org.quarkword.theme.runtime.qute.ThemeNamespace;

/**
 * Pattern file headers and bodies. The header values are those WordPress 7.1.3 read from PHP pattern files holding the
 * same header lines; the bodies follow the header comment of each kind of file.
 */
class PatternFilesTest {

    /** A plain pattern file with these header lines, each after {@code " * "}, and the body {@code <p>x</p>}. */
    private static PatternFiles.Parsed html(String... header) {
        StringBuilder text = new StringBuilder("<!--\n");
        for (String line : header) {
            text.append(" * ").append(line).append('\n');
        }
        text.append("-->\n<p>x</p>\n");
        return PatternFiles.parse("patterns/p.html", text.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static PatternFiles.Pattern pattern(String... header) {
        PatternFiles.Parsed parsed = html(header);
        assertThat(parsed.problem()).as(String.join(" / ", header)).isEmpty();
        return parsed.pattern().orElseThrow();
    }

    private static Optional<Long> width(String value) {
        return pattern("Title: T", "Slug: s/t", "Viewport Width: " + value).viewportWidth();
    }

    private static Optional<Boolean> inserter(String value) {
        return pattern("Title: T", "Slug: s/t", "Inserter: " + value).inserter();
    }

    private static Optional<HeaderList> categories(String value) {
        return pattern("Title: T", "Slug: s/t", "Categories: " + value).categories();
    }

    @Test
    void headersAsWordPressReadsThem() {
        PatternFiles.Pattern full = pattern(
                "Title: Full Fields",
                "Slug: qwpatterns/full",
                "Description: All the fields",
                "Viewport Width: 1200px",
                "Inserter: no",
                "Categories: text, featured,  ,banner, qwp-unknown, query, buttons, qwp_page",
                "Keywords: one, two ,, three",
                "Block Types: core/group, core/template-part/header",
                "Post Types: page, post",
                "Template Types: front-page,404");
        assertThat(full.slug()).isEqualTo("qwpatterns/full");
        assertThat(full.title()).isEqualTo("Full Fields");
        assertThat(full.description()).isEqualTo("All the fields");
        assertThat(full.viewportWidth()).contains(1200L);
        assertThat(full.inserter()).contains(false);
        assertThat(full.categories())
                .contains(HeaderList.of(
                        List.of("text", "featured", "banner", "qwp-unknown", "query", "buttons", "qwp_page")));
        assertThat(full.keywords()).contains(HeaderList.of(List.of("one", "two", "three")));
        assertThat(full.blockTypes()).contains(HeaderList.of(List.of("core/group", "core/template-part/header")));
        assertThat(full.postTypes()).contains(HeaderList.of(List.of("page", "post")));
        assertThat(full.templateTypes()).contains(HeaderList.of(List.of("front-page", "404")));

        // lists: commas and white space, empty pieces dropped, duplicates kept
        assertThat(categories("call to-action, text")).contains(HeaderList.of(List.of("call", "to-action", "text")));
        assertThat(pattern("Title: T", "Slug: s/t", "Keywords: two words, x").keywords())
                .contains(HeaderList.of(List.of("two", "words", "x")));
        assertThat(categories("text,,text")).contains(HeaderList.of(List.of("text", "text")));
        assertThat(categories("a\tb,c")).contains(HeaderList.of(List.of("a", "b", "c")));
        assertThat(categories(", a")).contains(HeaderList.of(List.of("a")));
        assertThat(pattern("Title: T", "Slug: s/t", "Keywords: a, b,").keywords())
                .contains(HeaderList.of(List.of("a", "b")));
        // separators only: an empty list, not an absent one
        assertThat(pattern("Title: T", "Slug: s/t", "Keywords: , ,").keywords()).contains(HeaderList.of(List.of()));
        // a piece 0 is dropped, the other pieces keeping their positions: a list with a gap
        assertThat(categories("a, 0, b")).contains(new HeaderList(List.of("a", "b"), List.of(0, 2)));
        assertThat(pattern("Title: T", "Slug: s/t", "Keywords: 0").keywords()).isEmpty();
        assertThat(pattern("Title: T", "Slug: s/t", "Categories: Text").categories())
                .contains(HeaderList.of(List.of("Text")));

        // Viewport Width: PHP's integer cast; 0 and empty leave it out, 00 is 0
        assertThat(width("abc")).contains(0L);
        assertThat(width("0")).isEmpty();
        assertThat(width("")).isEmpty();
        assertThat(width("00")).contains(0L);
        assertThat(width("99999999999")).contains(99_999_999_999L);
        assertThat(width("-5")).contains(-5L);
        assertThat(width("1e3")).contains(1000L);
        assertThat(width("12.7px")).contains(12L);
        assertThat(width("+7")).contains(7L);
        assertThat(width("0x1A")).contains(0L);
        assertThat(width(".5e1")).contains(5L);
        assertThat(width("5.")).contains(5L);
        assertThat(width("99999999999999999999")).contains(Long.MAX_VALUE);
        assertThat(width("-3000000000")).contains(-3_000_000_000L);
        assertThat(width("1e30")).contains(Long.MAX_VALUE);
        assertThat(width("-1e30")).contains(Long.MIN_VALUE);
        // a float past its own range is infinite, which PHP casts to 0
        assertThat(width("1e999")).contains(0L);
        assertThat(width("-1e999")).contains(0L);

        // Inserter: yes or true in any case
        assertThat(inserter("Yes")).contains(true);
        assertThat(inserter("TRUE")).contains(true);
        assertThat(inserter("YES")).contains(true);
        assertThat(inserter("1")).contains(false);
        assertThat(inserter("no")).contains(false);
        assertThat(inserter("false")).contains(false);
        assertThat(inserter("on")).contains(false);
        assertThat(inserter("yess")).contains(false);
        assertThat(inserter("0")).isEmpty();
        assertThat(inserter("")).isEmpty();

        // keys in any case, the first line of a key only; description always set
        PatternFiles.Pattern upper = pattern("TITLE: Upper Case Keys", "SLUG: qwpatterns/case", "categories: Text");
        assertThat(upper.title()).isEqualTo("Upper Case Keys");
        assertThat(upper.slug()).isEqualTo("qwpatterns/case");
        assertThat(upper.description()).isEmpty();
        assertThat(upper.viewportWidth()).isEmpty();
        assertThat(upper.inserter()).isEmpty();
        assertThat(upper.keywords()).isEmpty();
        assertThat(pattern("Title: Desc zero", "Slug: qwpp/desc-zero", "Description: 0")
                        .description())
                .isEqualTo("0");
        PatternFiles.Pattern hostile =
                pattern("Title: <b>T</b> & \"q\" 's", "Slug: qwpp/h\u00e9", "Description: <script>x</script>");
        assertThat(hostile.title()).isEqualTo("<b>T</b> & \"q\" 's");
        assertThat(hostile.description()).isEqualTo("<script>x</script>");

        // the header lines of PHP's own comment marks
        PatternFiles.Parsed sameLine = PatternFiles.parse(
                "patterns/t-sameline.html",
                "<!--\n// Title: Same Line\n# Slug: qwpatterns/sameline\n-->\n<p>s</p>\n"
                        .getBytes(StandardCharsets.UTF_8));
        assertThat(sameLine.pattern().orElseThrow().title()).isEqualTo("Same Line");
        assertThat(sameLine.pattern().orElseThrow().slug()).isEqualTo("qwpatterns/sameline");
    }

    @Test
    void requiredHeadersAndSlugWarnings() {
        assertThat(html("Title: No Slug").problem()).contains("the pattern has no Slug");
        assertThat(html("Slug: qwpp/notitle").problem()).contains("the pattern has no Title");
        assertThat(html("Title: ", "Title: Later", "Slug: qwpp/emptytitle").problem())
                .contains("the pattern has no Title");
        assertThat(html("Title: 0", "Slug: qwpp/title-zero").problem()).contains("the pattern has no Title");
        assertThat(html("Title: Slug zero", "Slug: 0").problem()).contains("the pattern has no Slug");
        assertThat(html("Title: No Slug").pattern()).isEmpty();
        // a header past the first 8,192 bytes is not read
        String late = "<!--\n" + "y".repeat(8_200) + "\n * Title: Late\n * Slug: qwa-block/late\n-->\n<p>l</p>\n";
        assertThat(PatternFiles.parse("patterns/v-late.html", late.getBytes(StandardCharsets.UTF_8))
                        .problem())
                .contains("the pattern has no Slug");

        // a slug outside WordPress's characters is warned about and registered as it is
        PatternFiles.Parsed bad = html("Title: Bad Slug", "Slug: qwpatterns/bad slug!");
        assertThat(bad.pattern().orElseThrow().slug()).isEqualTo("qwpatterns/bad slug!");
        assertThat(bad.warning())
                .contains("the pattern slug \"qwpatterns/bad slug!\" holds characters WordPress warns about;"
                        + " it is registered as it is");
        assertThat(html("Title: H", "Slug: qwpp/h\u00e9").warning()).isPresent();
        PatternFiles.Parsed bracket = html("Title: Bracket Slug", "Slug: qwpatterns/a[b]^c`d\\e");
        assertThat(bracket.pattern().orElseThrow().slug()).isEqualTo("qwpatterns/a[b]^c`d\\e");
        assertThat(bracket.warning()).isEmpty();
        assertThat(html("Title: Ok", "Slug: core/query-standard-posts").warning())
                .isEmpty();
    }

    @Test
    void aHeaderOnTheClosingLineEndsBeforeTheCloser() {
        PatternFiles.Parsed plain = PatternFiles.parse(
                "patterns/hero.html", "<!--\nTitle: Hero\nSlug: my/hero -->\n".getBytes(StandardCharsets.UTF_8));
        assertThat(plain.pattern().orElseThrow().slug()).isEqualTo("my/hero");
        assertThat(plain.warning()).isEmpty();
        assertThat(plain.pattern().orElseThrow().body()).isEqualTo("");
        PatternFiles.Pattern listed = PatternFiles.parse(
                        "patterns/hero.html",
                        "<!--\nTitle: Hero\nSlug: my/hero\nCategories: a\t-->\n<p>h</p>\n"
                                .getBytes(StandardCharsets.UTF_8))
                .pattern()
                .orElseThrow();
        assertThat(listed.categories()).contains(HeaderList.of(List.of("a")));
        assertThat(listed.body()).isEqualTo("<p>h</p>\n");
        PatternFiles.Pattern qute = PatternFiles.parse(
                        "patterns/hero.qute.html",
                        "{!\nTitle: Hero\nSlug: my/hero !}\n<p>{site.name}</p>\n".getBytes(StandardCharsets.UTF_8))
                .pattern()
                .orElseThrow();
        assertThat(qute.slug()).isEqualTo("my/hero");
        // the other file kind's closer is text
        assertThat(PatternFiles.parse(
                                "patterns/hero.qute.html",
                                "{!\nTitle: Hero\nSlug: my/hero -->\n!}\n".getBytes(StandardCharsets.UTF_8))
                        .pattern()
                        .orElseThrow()
                        .slug())
                .isEqualTo("my/hero -->");
        assertThat(PatternFiles.parse(
                                "patterns/z.html", "<!--\nTitle: Zero\nSlug: 0 -->\n".getBytes(StandardCharsets.UTF_8))
                        .problem())
                .contains("the pattern has no Slug");
    }

    @Test
    void filesInWordPressOrder() {
        // a folder's files where the folder's name sorts, as WordPress lists sub/a.php, sub-a.php, sub-b.php, sub.php
        List<String> paths = new ArrayList<>(
                List.of("patterns/sub.html", "patterns/sub-b.html", "patterns/sub/a.html", "patterns/sub-a.html"));
        paths.sort(PatternFiles.ORDER);
        assertThat(paths)
                .containsExactly(
                        "patterns/sub/a.html", "patterns/sub-a.html", "patterns/sub-b.html", "patterns/sub.html");
        for (String folder : List.of("vendor", "node_modules", "CVS", "bower_components")) {
            assertThat(PatternFiles.isPatternFile("patterns/" + folder + "/v.html"))
                    .as(folder)
                    .isFalse();
            assertThat(PatternFiles.isPatternFile("patterns/sub/" + folder + "/v.qute.html"))
                    .as(folder)
                    .isFalse();
            assertThat(PatternFiles.isQute("patterns/" + folder + "/v.qute.html"))
                    .as(folder)
                    .isFalse();
        }
        assertThat(PatternFiles.isPatternFile("patterns/vendors/v.html")).isTrue();
        assertThat(PatternFiles.isPatternFile("patterns/vendor.html")).isTrue();
    }

    @Test
    void bodyStart() {
        // a plain file: after "-->" and one line end
        assertThat(body("<!--\nTitle: T\nSlug: s/t\n-->\n<p>a</p>\n")).isEqualTo("<p>a</p>\n");
        assertThat(body("<!--\r\nTitle: T\r\nSlug: s/t\r\n-->\r\n<p>a</p>\r\n")).isEqualTo("<p>a</p>\r\n");
        assertThat(body("<!--\nTitle: T\nSlug: s/t\n-->\n\n<p>a</p>")).isEqualTo("\n<p>a</p>");
        assertThat(body("<!--\nTitle: T\nSlug: s/t\n--><p>a</p>")).isEqualTo("<p>a</p>");
        // without a leading comment the whole text is the body
        assertThat(body("<p>a</p>\n<!--\nTitle: T\nSlug: s/t\n-->\n"))
                .isEqualTo("<p>a</p>\n<!--\nTitle: T\nSlug: s/t\n-->\n");
        assertThat(body("\n<!--\nTitle: T\nSlug: s/t\n-->\n<p>a</p>")).startsWith("\n<!--");

        // a Qute file is rendered whole: the header comment and, when "!}" ends its line, that line end are dropped
        assertThat(qute("{!\nTitle: T\nSlug: s/t\n!}\n<p>{site.name}</p>\n")).isEqualTo("<p>A &amp; B</p>\n");
        assertThat(qute("{!\r\nTitle: T\r\nSlug: s/t\r\n!}\r\n<p>a</p>\r\n")).isEqualTo("<p>a</p>\r\n");
        assertThat(qute("{!\nTitle: T\nSlug: s/t\n!} tail\n<p>a</p>\n")).isEqualTo(" tail\n<p>a</p>\n");
        assertThat(qute("{!\nTitle: T\nSlug: s/t {site.name} }\n!}\n<p>a</p>")).isEqualTo("<p>a</p>");
        PatternFiles.Pattern qute = PatternFiles.parse(
                        "patterns/q.qute.html",
                        "{!\nTitle: Q\nSlug: s/q\n!}\n<p>q</p>\n".getBytes(StandardCharsets.UTF_8))
                .pattern()
                .orElseThrow();
        assertThat(qute.qute()).isTrue();
        assertThat(qute.title()).isEqualTo("Q");
        assertThat(qute.slug()).isEqualTo("s/q");
        assertThat(qute.body()).isEmpty();
    }

    @Test
    void patternFilesAndTheirPatterns() {
        assertThat(PatternFiles.isPatternFile("patterns/a.html")).isTrue();
        assertThat(PatternFiles.isPatternFile("patterns/sub/a.qute.html")).isTrue();
        assertThat(PatternFiles.isPatternFile("patterns/a.php")).isFalse();
        assertThat(PatternFiles.isPatternFile("parts/a.html")).isFalse();
        assertThat(PatternFiles.isQute("patterns/a.qute.html")).isTrue();
        assertThat(PatternFiles.isQute("patterns/a.html")).isFalse();
        assertThat(PatternFiles.parse("patterns/a.html", null).problem()).contains("the pattern has no Slug");

        BlockPattern registered =
                pattern("Title: Bad Slug", "Slug: qwpatterns/bad slug!").blockPattern(() -> "<p>made</p>");
        assertThat(registered.name()).isEqualTo("qwpatterns/bad slug!");
        assertThat(registered.title()).isEqualTo("Bad Slug");
        assertThat(registered.content()).isEqualTo("<p>made</p>");
        assertThat(registered.description()).contains("");
        assertThat(registered.viewportWidth()).isEmpty();
        assertThat(registered.inserter()).isEmpty();
        assertThat(registered.categories()).isEmpty();
        assertThat(registered.source()).isEmpty();
    }

    private static String body(String text) {
        return PatternFiles.parse("patterns/b.html", text.getBytes(StandardCharsets.UTF_8))
                .pattern()
                .map(PatternFiles.Pattern::body)
                .orElseGet(() -> PatternFiles.body(text));
    }

    private static String qute(String text) {
        ThemeEngine engine = new ThemeEngine(new BlocksNamespace(noBlocks()), new ThemeNamespace(null, null));
        QutePage page = QutePage.builder().root("site", () -> site()).build(QutePage.Kind.PATTERN);
        return engine.parse(text, "t/patterns/q.qute.html").data(page).render();
    }

    private static SiteApi site() {
        return (SiteApi) Proxy.newProxyInstance(
                SiteApi.class.getClassLoader(),
                new Class<?>[] {SiteApi.class},
                (proxy, method, args) -> method.getName().equals("toString") ? "" : new RawString("A &amp; B"));
    }

    private static BlockRenders noBlocks() {
        return (BlockRenders) Proxy.newProxyInstance(
                BlockRenders.class.getClassLoader(), new Class<?>[] {BlockRenders.class}, (proxy, method, args) -> {
                    throw new UnsupportedOperationException(method.getName());
                });
    }
}
