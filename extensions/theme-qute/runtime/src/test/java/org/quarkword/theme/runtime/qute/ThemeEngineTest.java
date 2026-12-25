package org.quarkword.theme.runtime.qute;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import io.quarkus.qute.Engine;
import io.quarkus.qute.IfSectionHelper;
import io.quarkus.qute.RawString;
import io.quarkus.qute.SetSectionHelper;
import io.quarkus.qute.Template;
import io.quarkus.qute.TemplateException;
import io.quarkus.qute.Variant;
import io.quarkus.qute.WhenSectionHelper;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.theme.runtime.Bounded;

/**
 * The engine theme Qute files are parsed with: HTML escaping, the closed section list, only the {@code blocks:} and
 * {@code theme:} namespaces (any other refused when the file is parsed), no reflection and no raw output, and block
 * markup read as text.
 */
class ThemeEngineTest {

    /** What the stand-in {@code do_blocks} was asked to render. */
    private final List<String> rendered = new CopyOnWriteArrayList<>();

    private final ThemeEngine engine = new ThemeEngine(new BlocksNamespace(renders()), new ThemeNamespace(null, null));

    @Test
    void engineReachesOnlyTheApi() {
        // a namespace outside the API fails the parse, wherever the expression stands
        Map<String, String> namespaces = new LinkedHashMap<>();
        namespaces.put("{config:quarkus.http.port}", "config");
        namespaces.put("{inject:themeRegistry}", "inject");
        namespaces.put("{cdi:x}", "cdi");
        namespaces.put("{data:x}", "data");
        namespaces.put("{#if config:x}{/if}", "config");
        namespaces.put("{x.or(config:y)}", "config");
        namespaces.put("{x ?: config:y}", "config");
        namespaces.put("{#let y=inject:z}{/let}", "inject");
        namespaces.put("{#for i in cdi:list}{/for}", "cdi");
        namespaces.put("{#if x}a{#else if config:x}b{/if}", "config");
        namespaces.put("{#when x}{#is config:y}a{/when}", "config");
        namespaces.put("{@java.lang.String v=config:y}{v}", "config");
        namespaces.put("{#if true}\n{#if true}\n{x.or(y.or(inject:z))}\n{/if}\n{/if}", "inject");
        namespaces.forEach((text, namespace) -> assertThatThrownBy(() -> engine.parse(text, "qwt/qute/index.html"))
                .as(text)
                .isInstanceOf(TemplateException.class)
                .hasMessageContaining("the namespace " + namespace + ": is not available"));
        assertThatThrownBy(() -> engine.parse("a\nb {cdi:x}", "qwt/qute/index.html"))
                .hasMessageContaining("qwt/qute/index.html")
                .hasMessageContaining("line 2: ");
        // a section outside the list fails the parse
        for (String text : List.of(
                "{#include other /}",
                "{#insert x}{/insert}",
                "{#eval \"a\" /}",
                "{#fragment id=f}x{/fragment}",
                "{#capture c}x{/capture}",
                "{#with x}{/with}",
                "{#cache}x{/cache}")) {
            assertThatThrownBy(() -> engine.parse(text, "qwt/qute/index.html"))
                    .as(text)
                    .isInstanceOf(TemplateException.class)
                    .hasMessageContaining("no section helper found for");
        }
        // the aliases Qute registers with let and when fail the parse too, naming the section
        assertThatThrownBy(() -> engine.parse("{#set x=1}{/set}", "qwt/qute/index.html"))
                .isInstanceOf(TemplateException.class)
                .hasMessageContaining("the section {#set} is not available");
        assertThatThrownBy(() -> engine.parse("{#switch x}{/switch}", "qwt/qute/index.html"))
                .isInstanceOf(TemplateException.class)
                .hasMessageContaining("the section {#switch} is not available");
        assertThatThrownBy(() -> engine.parse("{#if true}{#let a=1}{#set x=1}{/set}{/let}{/if}", "qwt/qute/x.html"))
                .hasMessageContaining("the section {#set} is not available");
        // no raw output and no reflection: each fails the render
        Map<String, Object> data = Map.of("x", "<b>");
        assertThatThrownBy(() -> render("{x.raw}", data))
                .isInstanceOf(TemplateException.class)
                .hasMessageContaining("Property \"raw\" not found on the base object \"java.lang.String\"");
        assertThatThrownBy(() -> render("{x.safe}", data))
                .isInstanceOf(TemplateException.class)
                .hasMessageContaining("Property \"safe\" not found on the base object \"java.lang.String\"");
        assertThatThrownBy(() -> render("{x.class}", data))
                .isInstanceOf(TemplateException.class)
                .hasMessageContaining("Property \"class\" not found");
        assertThatThrownBy(() -> render("{x.getClass()}", data))
                .isInstanceOf(TemplateException.class)
                .hasMessageContaining("Property \"getClass\" not found");
        assertThatThrownBy(() -> render("{x.class.classLoader}", data)).isInstanceOf(TemplateException.class);
        // a value is escaped as HTML; a raw string prints as given
        assertThat(render("{x}", Map.of("x", "'<>&\""))).isEqualTo("&#39;&lt;&gt;&amp;&quot;");
        assertThat(render("{x}{y}", Map.of("x", "<b>", "y", new RawString("<i>raw</i>"))))
                .isEqualTo("&lt;b&gt;<i>raw</i>");
    }

    @Test
    void sectionsAThemeFileMayUse() {
        Map<String, Object> data = Map.of("items", List.of("a", "<b>"), "x", "two", "on", true);
        assertThat(render("{#if on}yes{#else}no{/if}", data)).isEqualTo("yes");
        assertThat(render("{#for i in items}{i_index}:{i};{/for}", data)).isEqualTo("0:a;1:&lt;b&gt;;");
        assertThat(render("{#each items}{it}{#if it_hasNext},{/if}{/each}", data))
                .isEqualTo("a,&lt;b&gt;");
        assertThat(render("{#let n='<n>'}{n}{/let}", data)).isEqualTo("&lt;n&gt;");
        assertThat(render("{#when x}{#is 'one'}1{#is 'two'}2{/when}", data)).isEqualTo("2");
        assertThat(render("{#when x}{#case 'one'}1{#else}3{/when}", data)).isEqualTo("3");
        assertThat(render("{missing ?: 'dflt'}|{x.or('z')}|{#if on && x}t{/if}{#if !on || x}u{/if}", data))
                .isEqualTo("dflt|two|tu");
        assertThat(ThemeEngine.SECTIONS).containsExactly("if", "for", "each", "let", "when", "loop");
        assertThat(ThemeEngine.NAMESPACES).containsExactly("blocks", "theme");
        // a line holding only a section tag is dropped with its line end, as in the application's engine
        assertThat(render("a\n{#if on}\nb\n{/if}\nc\n", data)).isEqualTo("a\nb\nc\n");
        // a value or a method the data does not have fails the render
        assertThatThrownBy(() -> render("{nosuch}", data)).isInstanceOf(TemplateException.class);
        assertThatThrownBy(() -> render("{x.nosuch()}", data)).isInstanceOf(TemplateException.class);
    }

    @Test
    void blockMarkupIsText() {
        Map<String, Object> data = Map.of();
        for (String text : List.of(
                "<!-- wp:group {\"layout\":{\"type\":\"constrained\"}} -->",
                "<!-- wp:group {\"layout\":{\"type\":\"constrained\",\n\"contentSize\":\"500px\"}} -->\n<div></div>",
                "{\"a\":1}",
                "{}",
                "<!-- wp:columns {\"style\":{\"spacing\":{\"blockGap\":\"var:preset|spacing|50\"}}} -->",
                ".a{ color:red }")) {
            assertThat(render(text, data)).as(text).isEqualTo(text);
        }
        // {|...|} prints its content without the delimiters
        assertThat(render("{|.a{color:red}|}", data)).isEqualTo(".a{color:red}");
        assertThat(render("{|<!-- wp:group {\"a\":{\"b\":1}} -->|}", data))
                .isEqualTo("<!-- wp:group {\"a\":{\"b\":1}} -->");
        // CSS written without a space reads as an expression of the namespace color: refused
        assertThatThrownBy(() -> engine.parse(".a{color:red}", "qwt/qute/index.html"))
                .isInstanceOf(TemplateException.class)
                .hasMessageContaining("the namespace color: is not available");
    }

    @Test
    void blocksRenderPrintsDoBlocks() {
        assertThat(render("<main>{blocks:render('<!-- wp:qwprobe/content /-->')}</main>", Map.of()))
                .isEqualTo("<main><p class=\"probe\">a &amp; b</p></main>");
        assertThat(rendered).containsExactly("<!-- wp:qwprobe/content /-->");
        // a value of the data, escaped text or raw markup, is rendered as its text
        rendered.clear();
        render("{blocks:render(x)}{blocks:render(y)}", Map.of("x", "<!-- wp:a /-->", "y", new RawString("<b>")));
        assertThat(rendered).containsExactly("<!-- wp:a /-->", "<b>");
        // anything else of the namespace fails the render
        assertThatThrownBy(() -> render("{blocks:nosuch}", Map.of())).isInstanceOf(TemplateException.class);
        assertThatThrownBy(() -> render("{blocks:render('a', 'b')}", Map.of())).isInstanceOf(TemplateException.class);
        assertThatThrownBy(() -> render("{blocks:render}", Map.of())).isInstanceOf(TemplateException.class);
        // theme: is allowed when the file is parsed
        Template themed = engine.parse("{theme:asset('a.png')}", "qwt/qute/index.html");
        assertThat(themed).isNotNull();
    }

    @Test
    void walkListsEveryProblem() {
        Template parsed = plain("{config:a}\n{#set x=1}{/set}\n{x.or(cdi:b)}{blocks:render('')}");
        assertThat(QuteWalk.problems(parsed))
                .containsExactly(
                        "line 1: the namespace config: is not available to a theme file, in {config:a}",
                        "line 2: the section {#set} is not available to a theme file",
                        "line 3: the namespace cdi: is not available to a theme file, in {cdi:b}");
        assertThat(QuteWalk.problems(plain("{#let a=1}{x}{blocks:render(y)}{theme:a}{/let}")))
                .isEmpty();
    }

    @Test
    void manyProblemsAreCutAsTheBuildCutsThem() {
        String text = "<p>{config:x}</p>\n".repeat(25);
        assertThatThrownBy(() -> engine.parse(text, "qwt/qute/index.html"))
                .isInstanceOf(TemplateException.class)
                .hasMessage("Theme file qwt/qute/index.html: "
                        + String.join("; ", ThemeQuteCheck.problems(text, ThemeQuteCheck.Kind.TEMPLATE)))
                .hasMessageContaining("line 20: the namespace config:")
                .hasMessageNotContaining("line 21: ")
                .hasMessageEndingWith("in {config:x}; and 5 more problems");
    }

    @Test
    void aParseErrorIsOneShortLine() {
        // an unclosed comment: Qute quotes the rest of the file in its message
        String open = "<p>a</p>\n{!" + "c".repeat(1 << 20) + "\nmore\n";
        assertThatThrownBy(() -> engine.parse(open, "qwt/qute/index.html"))
                .isInstanceOf(TemplateException.class)
                .satisfies(e -> {
                    String prefix = "Theme file qwt/qute/index.html: line ";
                    assertThat(e.getMessage()).startsWith(prefix).doesNotContain("\n");
                    assertThat(e.getMessage().length())
                            .isLessThanOrEqualTo(prefix.length() + "2: ".length() + ThemeQuteCheck.MESSAGE_LIMIT);
                });
    }

    @Test
    void linesAreTheFilesAsAtBuildTime() {
        // a comment and a tag spanning lines before the problem: Qute counts none of their line ends
        Map<String, String> texts = new LinkedHashMap<>();
        texts.put(
                "{! one\ntwo\nthree !}\n<p>{config:x}</p>\n",
                "line 4: the namespace config: is not available to a theme file, in {config:x}");
        texts.put(
                "{! one\ntwo !}\n{#if\nsite.name}\n<p>{config:x}</p>{/if}\n",
                "line 5: the namespace config: is not available to a theme file, in {config:x}");
        texts.forEach((text, line) -> {
            assertThat(ThemeQuteCheck.problems(text, ThemeQuteCheck.Kind.TEMPLATE))
                    .containsExactly(line);
            assertThatThrownBy(() -> engine.parse(text, "qwt/qute/index.html"))
                    .as(text)
                    .hasMessage("Theme file qwt/qute/index.html: " + line);
        });
        // a parse error: an unterminated tag, at its own line
        String unterminated = "{! one\ntwo !}\n<p>{site.name\n" + "<p>b</p>\n".repeat(100);
        String built = ThemeQuteCheck.problems(unterminated, ThemeQuteCheck.Kind.TEMPLATE)
                .get(0);
        assertThat(built).startsWith("line 3: ");
        assertThatThrownBy(() -> engine.parse(unterminated, "qwt/qute/index.html"))
                .hasMessage("Theme file qwt/qute/index.html: " + built);
    }

    /** {@code text} parsed by a plain engine with the if, let and when sections and nothing checked. */
    private static Template plain(String text) {
        return Engine.builder()
                .addSectionHelper(new IfSectionHelper.Factory())
                .addSectionHelper(new SetSectionHelper.Factory())
                .addSectionHelper(new WhenSectionHelper.Factory())
                .build()
                .parse(text, Variant.forContentType(Variant.TEXT_HTML), "qwt/qute/plain.html");
    }

    @Test
    void largeFilesAreCheckedInBoundedTime() {
        // deep nesting and many expressions: the walk visits each expression once (the size is in sections and
        // expressions), and the whole parse stays within the time bound
        String nested =
                "{#if x.or(y)}".repeat(QuteWalk.MOST_NESTED) + "{z ?: w}" + "{/if}".repeat(QuteWalk.MOST_NESTED);
        String wide = "<p>{a.or(b)} {#if c}{d}{/if}</p>\n".repeat(20_000);
        Template deep = plain(nested);
        assertThat(Bounded.bounded("nested sections", 2 * QuteWalk.MOST_NESTED + 1, () -> QuteWalk.problems(deep)))
                .isEmpty();
        Template many = plain(wide + "{#if q}{config:x}{/if}");
        assertThat(Bounded.bounded("expressions", 80_000, () -> QuteWalk.problems(many)))
                .containsExactly("line 20001: the namespace config: is not available to a theme file, in {config:x}");
        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
            assertThat(engine.parse(nested, "qwt/qute/index.html")).isNotNull();
            assertThat(engine.parse(wide, "qwt/qute/index.html")).isNotNull();
        });
    }

    private String render(String text, Map<String, Object> data) {
        return engine.parse(text, "qwt/qute/test.html").data(data).render();
    }

    /** A {@code do_blocks} stand-in that records its input and prints markup of its own. */
    private BlockRenders renders() {
        return (BlockRenders) Proxy.newProxyInstance(
                BlockRenders.class.getClassLoader(), new Class<?>[] {BlockRenders.class}, (proxy, method, args) -> {
                    if (method.getName().equals("doBlocks")) {
                        rendered.add((String) args[0]);
                        return "<p class=\"probe\">a &amp; b</p>";
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
    }
}
