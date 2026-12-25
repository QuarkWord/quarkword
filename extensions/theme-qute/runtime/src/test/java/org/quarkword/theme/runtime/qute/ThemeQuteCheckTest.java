package org.quarkword.theme.runtime.qute;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.quarkword.theme.runtime.qute.ThemeQuteCheck.Kind;

/**
 * The check every theme Qute file passes when the application is built: what the theme engine refuses at parse, and
 * each root or member a file's kind does not have, with the line it stands on.
 */
class ThemeQuteCheckTest {

    /** A first line every input below follows, so each problem is on line 2. */
    private static final String FIRST = "<p>ok</p>\n";

    @Test
    void eachWayOutOfTheApiIsOneProblemWithItsLine() {
        Map<String, String> inputs = new LinkedHashMap<>();
        inputs.put(
                "{config:quarkus.datasource.password}",
                "the namespace config: is not available to a theme file, in {config:quarkus.datasource.password}");
        inputs.put(
                "{inject:themeRegistry}",
                "the namespace inject: is not available to a theme file, in {inject:themeRegistry}");
        inputs.put("{cdi:x}", "the namespace cdi: is not available to a theme file, in {cdi:x}");
        inputs.put("{data:x}", "the namespace data: is not available to a theme file, in {data:x}");
        inputs.put("{#if config:x}{/if}", "the namespace config: is not available to a theme file, in {config:x}");
        inputs.put("{site.name.or(config:y)}", "the namespace config: is not available to a theme file, in {config:y}");
        inputs.put("{site.name ?: config:y}", "the namespace config: is not available to a theme file, in {config:y}");
        inputs.put("{post.getClass()}", "post has no member getClass with 0 parameters");
        inputs.put("{post.class.classLoader}", "post has no member class");
        inputs.put("{site.name.raw}", "site.name has no member raw");
        inputs.put("{#include /etc/passwd /}", "no section helper found for {#include /etc/passwd /}");
        inputs.put("{#eval post.content /}", "no section helper found for {#eval post.content /}");
        inputs.put("{#insert x}{/insert}", "no section helper found for {#insert x}");
        inputs.put("{#with site}{name}{/with}", "no section helper found for {#with site}");
        inputs.put("{#set x=1}{x}{/set}", "the section {#set} is not available to a theme file");
        inputs.put(
                "{#switch site.name}{#case 'a'}a{/switch}", "the section {#switch} is not available to a theme file");
        inputs.forEach((input, message) -> assertThat(ThemeQuteCheck.problems(FIRST + input, Kind.TEMPLATE))
                .as(input)
                .containsExactly("line 2: " + message));
    }

    @Test
    void rootsAndMembersOutsideTheApi() {
        assertThat(ThemeQuteCheck.problems("{site.nosuch}", Kind.TEMPLATE))
                .containsExactly("line 1: site has no member nosuch");
        assertThat(ThemeQuteCheck.problems("<p>\n{post.title}</p>", Kind.PATTERN))
                .containsExactly("line 2: a pattern has no root post");
        assertThat(ThemeQuteCheck.problems("{bodyClass}", Kind.TEMPLATE))
                .containsExactly("line 1: a template has no root bodyClass");
        assertThat(ThemeQuteCheck.problems("{bodyClass}", Kind.SHELL)).isEmpty();
        assertThat(ThemeQuteCheck.problems("{nosuch}", Kind.SHELL))
                .containsExactly("line 1: the document shell has no root nosuch");
        // the members of a post's author and of its terms, and of the list of terms
        assertThat(ThemeQuteCheck.problems("{post.author.email}", Kind.TEMPLATE))
                .containsExactly("line 1: post.author has no member email");
        assertThat(ThemeQuteCheck.problems("{#for t in post.terms('category')}{t.id}{/for}", Kind.TEMPLATE))
                .containsExactly("line 1: t has no member id");
        assertThat(ThemeQuteCheck.problems("{post.terms('category').0.count}", Kind.TEMPLATE))
                .containsExactly("line 1: post.terms(...).0 has no member count");
        assertThat(ThemeQuteCheck.problems("{post.terms}", Kind.TEMPLATE))
                .containsExactly("line 1: post has no member terms");
        assertThat(ThemeQuteCheck.problems("{post.title('x')}", Kind.TEMPLATE))
                .containsExactly("line 1: post has no member title with 1 parameter");
        // a section's names hold only inside it
        assertThat(ThemeQuteCheck.problems("{#let x=site.name}{/let}{x}", Kind.TEMPLATE))
                .containsExactly("line 1: a template has no root x");
        assertThat(ThemeQuteCheck.problems("{#let a=1 b=a}{b}{/let}", Kind.TEMPLATE))
                .containsExactly("line 1: a template has no root a");
        assertThat(ThemeQuteCheck.problems("{#for t in post.terms('tag')}{#else}{t}{/for}", Kind.TEMPLATE))
                .containsExactly("line 1: a template has no root t");
        assertThat(ThemeQuteCheck.problems("{#each post.terms('tag')}{t_count}{/each}", Kind.TEMPLATE))
                .containsExactly("line 1: a template has no root t_count");
        // posts is not a list: {#loop} prints the posts
        assertThat(ThemeQuteCheck.problems("{#for p in posts}{p}{/for}", Kind.TEMPLATE))
                .containsExactly("line 1: posts is not a list");
        // the namespaces' members
        assertThat(ThemeQuteCheck.problems("{theme:nosuch}\n{blocks:render}\n{theme:asset('a').raw}", Kind.TEMPLATE))
                .containsExactly(
                        "line 1: theme: has no member nosuch",
                        "line 2: blocks: has no member render",
                        "line 3: theme:asset(...) has no member raw");
        // the loop of a pattern prints nothing a pattern has
        assertThat(ThemeQuteCheck.problems("{#loop}{post.title}{/loop}", Kind.PATTERN))
                .containsExactly("line 1: the section {#loop} is not available to a pattern");
        // a parameter is checked where the call stands
        assertThat(ThemeQuteCheck.problems("{blocks:render(site.nosuch)}", Kind.TEMPLATE))
                .containsExactly("line 1: site has no member nosuch");
    }

    @Test
    void usableFilesHaveNoProblem() {
        List<String> shells =
                List.of("<!DOCTYPE html>\n<html {lang}>\n<head>\n<meta charset=\"{charset}\">\n{head}\n</head>\n"
                        + "<body class=\"{bodyClass}\">\n{bodyOpen}\n<p class=\"site-title\"><a href=\"{site.url}\">"
                        + "{site.name}</a></p>\n{site.customLogo}{site.headerImage}\n<main id=\"main\">\n{body}\n"
                        + "</main>\n<footer><img src=\"{theme:asset('assets/header.png')}\" alt=\"\"></footer>\n"
                        + "{footer}\n</body>\n</html>\n");
        for (String shell : shells) {
            assertThat(ThemeQuteCheck.problems(shell, Kind.SHELL)).isEmpty();
        }
        List<String> templates = List.of(
                "{#if request.search}<h1>{request.searchQuery}</h1>{/if}\n{#loop}<article id=\"post-{post.id}\""
                        + " class=\"{post.classes}\">{#if request.singular}<h1>{post.title}</h1>{#else}<h2><a"
                        + " href=\"{post.permalink}\">{post.title}</a></h2>{/if}{post.thumbnail}{#if request.singular}"
                        + "{post.content}{#else}{post.excerpt}{/if}</article>{#else}<p>Nothing found.</p>{/loop}\n",
                "{#let x=site.name}{x}{/let}",
                "{#loop}{#for t in post.terms('category')}{t.name}{t_count}{/for}{/loop}",
                "{#loop}{#for t in post.terms('category')}{t.name}{t.slug}{t.link}{t_index}{t_indexParity}"
                        + "{t_hasNext}{t_isFirst}{t_isLast}{t_odd}{t_even}{t_isOdd}{t_isEven}{/for}{/loop}",
                "{#each post.terms('post_tag')}{it.name}{it_count}{#if it_hasNext}, {/if}{/each}",
                "{#for t in post.terms('category')}{#for u in post.terms('post_tag')}{t_index}{u.name}{/for}{/for}",
                "{post.author.name} {post.author.link} {post.terms('category').size} {post.terms('x').0.name}"
                        + " {post.terms('x').first.slug} {post.terms('x').get(1).link} {post.terms('x').isEmpty}",
                "{#loop}{#loop}{post.id}{/loop}{/loop}",
                "{#for i in 3}{i}{i_count}{/for}{#for n in posts.maxPages}{n}{/for}",
                "{site.name ?: 'x'} {site.name or 'x'} {request.search && request.paged} {request.home || request.tag}"
                        + " {request.search ? 'a' : 'b'} {site.name.ifTruthy('y')} {site.this.name}",
                "{#if !request.search && posts.size gt 1}a{#else if request.notFound}b{/if}",
                "{#when request.pageNumber}{#is 1}one{#is in 2 3}few{#else}more{/when}",
                "{@java.lang.String v='a'}{v}",
                "<!-- wp:group {\"layout\":{\"type\":\"constrained\"}} -->{}{\"a\":1}{|.a{color:red}|}{! note !}",
                "{blocks:render('<!-- wp:site-title /-->')}{theme:templateUri}{theme:parentAsset('a.png')}");
        for (String template : templates) {
            assertThat(ThemeQuteCheck.problems(template, Kind.TEMPLATE))
                    .as(template)
                    .isEmpty();
        }
        assertThat(ThemeQuteCheck.problems("<p>{site.name} {theme:asset('assets/a.png')}</p>", Kind.PATTERN))
                .isEmpty();
    }

    @Test
    void manyProblemsAreCut() {
        String text = "{config:x}\n".repeat(30);
        List<String> problems = ThemeQuteCheck.problems(text, Kind.TEMPLATE);
        assertThat(problems).hasSize(ThemeQuteCheck.MOST_PROBLEMS + 1);
        assertThat(problems.get(0))
                .isEqualTo("line 1: the namespace config: is not available to a theme file, in" + " {config:x}");
        assertThat(problems.get(ThemeQuteCheck.MOST_PROBLEMS)).isEqualTo("and 10 more problems");
    }

    @Test
    void sectionsNestedPastTheLimit() {
        String tooDeep = "{#if request.search}\n".repeat(257) + "{site.name}\n" + "{/if}\n".repeat(257);
        assertThat(ThemeQuteCheck.problems(tooDeep, Kind.TEMPLATE))
                .containsExactly("line 257: the sections are nested more than 256 levels deep");
        String deepest = "{#for i in 1}\n".repeat(256) + "{site.name}\n" + "{/for}\n".repeat(256);
        assertThat(ThemeQuteCheck.problems(deepest, Kind.TEMPLATE)).isEmpty();
    }

    @Test
    void kinds() {
        assertThat(ThemeQuteCheck.kindOf("qute/document.html")).contains(Kind.SHELL);
        assertThat(ThemeQuteCheck.kindOf("qute/index.html")).contains(Kind.TEMPLATE);
        assertThat(ThemeQuteCheck.kindOf("qute/sub/document.html")).contains(Kind.TEMPLATE);
        assertThat(ThemeQuteCheck.kindOf("qute/notes.txt")).isEmpty();
        assertThat(ThemeQuteCheck.kindOf("templates/index.html")).isEmpty();
        assertThat(ThemeQuteCheck.kindOf("patterns/hero.qute.html")).contains(Kind.PATTERN);
        assertThat(ThemeQuteCheck.kindOf("patterns/sub/hero.qute.html")).contains(Kind.PATTERN);
        assertThat(ThemeQuteCheck.kindOf("patterns/hero.html")).isEmpty();
        assertThat(ThemeQuteCheck.kindOf("parts/hero.qute.html")).isEmpty();
    }

    @Test
    void linesAreTheFilesAfterCommentsSpanningLines() {
        // a pattern's header comment: Qute counts none of its line ends
        assertThat(ThemeQuteCheck.problems("{!\nTitle: T\nSlug: s/t\n!}\n<p>{request.search}</p>\n", Kind.PATTERN))
                .containsExactly("line 5: a pattern has no root request");
        assertThat(ThemeQuteCheck.problems("{!\nTitle: T\n!} {request.search}\n{post.title}", Kind.PATTERN))
                .containsExactly("line 3: a pattern has no root request", "line 4: a pattern has no root post");
        // comments further down, a text block and a parse error after them
        assertThat(ThemeQuteCheck.problems(
                        "<p>{site.nosuch}</p>\n{! a\nb !}\n{|\n{x}\n|}\n{! c\n\nd !}{config:x}\n", Kind.TEMPLATE))
                .containsExactly(
                        "line 1: site has no member nosuch",
                        "line 9: the namespace config: is not available to a theme file, in {config:x}");
        // a section tag and an expression spanning lines, a quoted brace, JSON and an escaped brace as text
        assertThat(ThemeQuteCheck.problems(
                        "{#if\nsite.name}\n{site.or('}\n')}{/if}\n<!-- wp:group {\"a\":\n"
                                + "{}} -->\n\\{x\n}\n{request.search}",
                        Kind.PATTERN))
                .containsExactly("line 9: a pattern has no root request");
        assertThat(ThemeQuteCheck.problems("{!\na\n!}\n{#if site.name}\n", Kind.PATTERN))
                .singleElement()
                .asString()
                .startsWith("line ");
        // an unclosed comment runs to the end of the file, where the error is; the message stops at its first line end
        assertThat(ThemeQuteCheck.problems("{!\nTitle: T\nSlug: s/t\n<p>a</p>\n", Kind.PATTERN))
                .containsExactly("line 5: unexpected non-text buffer at the end of the template - unexpected state"
                        + " [COMMENT]: !");
    }

    @Test
    void anUnterminatedTagIsReportedAtItsOwnLine() {
        String after = "<p>b</p>\n".repeat(500);
        assertThat(ThemeQuteCheck.problems("<p>a</p>\n{a\n" + after, Kind.TEMPLATE))
                .singleElement()
                .asString()
                .startsWith("line 2: ");
        // after a comment and a tag spanning lines, whose line ends Qute does not count
        assertThat(ThemeQuteCheck.problems("{! a\nb !}\n{#if\nsite.name}{/if}\n{site.name\n" + after, Kind.TEMPLATE))
                .singleElement()
                .asString()
                .startsWith("line 5: ");
    }

    @Test
    void longMessagesAreCut() {
        // an expression quoted in a problem is cut, as a parse message is
        String expression = "{config:" + "x".repeat(1_000) + "}";
        List<String> problems = ThemeQuteCheck.problems("<p>a</p>\n" + expression, Kind.TEMPLATE);
        assertThat(problems).hasSize(1);
        assertThat(problems.get(0))
                .startsWith("line 2: the namespace config: is not available to a theme file, in {config:xxx")
                .hasSize("line 2: ".length() + ThemeQuteCheck.MESSAGE_LIMIT);
        // an unclosed comment of one long line: Qute quotes it, the message keeps its first 200 characters
        List<String> open = ThemeQuteCheck.problems("<p>a</p>\n{!" + "c".repeat(1 << 20), Kind.TEMPLATE);
        assertThat(open).hasSize(1);
        assertThat(open.get(0)).startsWith("line 2: ").doesNotContain("\n");
        assertThat(open.get(0).length()).isLessThanOrEqualTo("line 2: ".length() + ThemeQuteCheck.MESSAGE_LIMIT);
        // a character written as two (U+1F600) across the limit is left out whole, never cut in half
        String across = "a".repeat(ThemeQuteCheck.MESSAGE_LIMIT - 1) + "\uD83D\uDE00b";
        assertThat(ThemeQuteCheck.oneLine(across)).isEqualTo("a".repeat(ThemeQuteCheck.MESSAGE_LIMIT - 1));
        assertThat(ThemeQuteCheck.oneLine("a".repeat(ThemeQuteCheck.MESSAGE_LIMIT - 2) + "\uD83D\uDE00b"))
                .hasSize(ThemeQuteCheck.MESSAGE_LIMIT)
                .endsWith("\uD83D\uDE00");
        // through a parse message and a problem's expression, the pair at every offset around the limit
        for (int pad = 0; pad < 40; pad++) {
            for (String text : List.of(
                    "{!" + "c".repeat(90 + pad) + "\uD83D\uDE00".repeat(40),
                    "{config:x('" + "c".repeat(110 + pad) + "\uD83D\uDE00".repeat(40) + "')}")) {
                String problem = ThemeQuteCheck.problems(text, Kind.TEMPLATE).get(0);
                assertThat(Character.isHighSurrogate(problem.charAt(problem.length() - 1)))
                        .as(problem)
                        .isFalse();
            }
        }
    }
}
