package org.quarkword.theme.runtime.qute;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.quarkus.qute.RawString;
import io.quarkus.qute.TemplateException;
import java.lang.reflect.Proxy;
import java.security.SecureRandom;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.theme.qute.RequestApi;
import org.quarkword.theme.qute.SiteApi;
import org.quarkword.theme.qute.ThemeQuteApi;

/**
 * A page's roots as the theme engine reads them: each kind of file reaches only its roots, each root is computed once
 * per page, the API's members are answered by name and nothing else is, and the stand-ins of the head and the footer
 * are replaced after the pass wherever the shell printed them.
 */
class QutePageTest {

    private final ThemeEngine engine = new ThemeEngine(new BlocksNamespace(noBlocks()), new ThemeNamespace(null, null));

    @Test
    void eachKindReachesItsRoots() {
        AtomicInteger bodies = new AtomicInteger();
        QutePage shell = QutePage.builder()
                .root("head", () -> new RawString("<title>t</title>"))
                .root("body", () -> new RawString("<p>" + bodies.incrementAndGet() + "</p>"))
                .root("site", () -> site("A &amp; B"))
                .build(QutePage.Kind.SHELL);
        // the body is computed the first time it is printed, and printed again without computing it
        assertThat(render("{head}|{body}|{body}|{site.name}", shell))
                .isEqualTo("<title>t</title>|<p>1</p>|<p>1</p>|A &amp; B");
        assertThat(bodies).hasValue(1);
        // a template sees the page's data roots, not the shell's parts
        QutePage template = shell.as(QutePage.Kind.TEMPLATE);
        assertThat(render("{site.name}", template)).isEqualTo("A &amp; B");
        for (String text : new String[] {"{body}", "{head}", "{bodyClass}", "{nosuch}"}) {
            assertThatThrownBy(() -> render(text, template)).as(text).isInstanceOf(TemplateException.class);
        }
        // a pattern sees only the site
        QutePage pattern = shell.as(QutePage.Kind.PATTERN);
        assertThat(render("{site.name}", pattern)).isEqualTo("A &amp; B");
        assertThatThrownBy(() -> render("{request.search}", pattern)).isInstanceOf(TemplateException.class);
        assertThat(bodies).hasValue(1);
        assertThat(ThemeQuteApi.TEMPLATE_ROOTS).isSubsetOf(ThemeQuteApi.SHELL_ROOTS);
        assertThat(ThemeQuteApi.PATTERN_ROOTS).containsExactly("site");
    }

    @Test
    void membersAreAnsweredByName() {
        QutePage page = QutePage.builder()
                .root("site", () -> site("<b>"))
                .root("request", QutePageTest::request)
                .build(QutePage.Kind.SHELL);
        // tag members print as given, plain members are escaped by Qute
        assertThat(render("{site.name}|{site.charset}|{site.language}", page)).isEqualTo("<b>|U&amp;8|en-&#39;US");
        assertThat(render("{request.search}|{request.paged}|{request.pageNumber}", page))
                .isEqualTo("true|false|3");
        assertThat(render("{request.searchQuery}|{request.searchText}", page)).isEqualTo("&quot;x&#039;|&quot;x&#39;");
        assertThat(render("{#if request.notFound}404{#else}found{/if}", page)).isEqualTo("found");
        // a root printed whole prints nothing of the object behind it
        assertThat(render("[{site}][{request}]", page)).isEqualTo("[][]");
        // nothing but the members: no other name, no parameters, no reflection
        for (String text : new String[] {
            "{site.nosuch}",
            "{site.name(1)}",
            "{site.getClass()}",
            "{site.class}",
            "{request.flags}",
            "{request.toString()}",
            "{site.name.raw}",
            "{request.searchText.raw}"
        }) {
            assertThatThrownBy(() -> render(text, page)).as(text).isInstanceOf(TemplateException.class);
        }
        assertThat(ThemeQuteApi.MEMBERS.get("site")).containsExactlyElementsOf(ThemeQuteApi.SITE_MEMBERS);
        assertThat(ThemeQuteApi.MEMBERS.get("request")).containsExactlyElementsOf(ThemeQuteApi.REQUEST_MEMBERS);
        assertThat(ThemeQuteApi.MEMBERS.get("body")).isEmpty();
    }

    @Test
    void tokensAreReplacedAfterThePass() {
        PageTokens tokens = PageTokens.create(new SecureRandom());
        PageTokens other = PageTokens.create(new SecureRandom());
        String head = tokens.head().getValue();
        String footer = tokens.footer().getValue();
        assertThat(head).startsWith("\u0000").endsWith("\u0000").hasSize(1 + "head-".length() + 32 + 1);
        assertThat(head).isNotEqualTo(other.head().getValue());
        String page = "<head>" + head + "</head>a\u0000b" + footer + "|" + footer + "|" + head
                + other.head().getValue();
        // each stand-in replaced every time it was printed; text put in is not read again; other NULs stay
        assertThat(tokens.fill(page, "H" + footer, "F"))
                .isEqualTo("<head>H" + footer + "</head>a\u0000bF|F|H" + footer
                        + other.head().getValue());
        assertThat(tokens.fill("plain", "H", "F")).isEqualTo("plain");
        assertThat(tokens.fill("", "H", "F")).isEmpty();
    }

    private String render(String text, QutePage page) {
        return engine.parse(text, "qwt/qute/test.html").data(page).render();
    }

    private static SiteApi site(String name) {
        return (SiteApi) Proxy.newProxyInstance(
                SiteApi.class.getClassLoader(),
                new Class<?>[] {SiteApi.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "name" -> new RawString(name);
                    case "charset" -> "U&8";
                    case "language" -> "en-'US";
                    case "toString" -> "";
                    default -> new RawString(method.getName());
                });
    }

    private static RequestApi request() {
        return (RequestApi) Proxy.newProxyInstance(
                RequestApi.class.getClassLoader(),
                new Class<?>[] {RequestApi.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "search" -> true;
                    case "pageNumber" -> 3;
                    case "searchQuery" -> new RawString("&quot;x&#039;");
                    case "searchText" -> "\"x'";
                    case "toString" -> "";
                    default -> method.getReturnType() == boolean.class ? false : null;
                });
    }

    private static BlockRenders noBlocks() {
        return (BlockRenders) Proxy.newProxyInstance(
                BlockRenders.class.getClassLoader(), new Class<?>[] {BlockRenders.class}, (proxy, method, args) -> {
                    throw new UnsupportedOperationException(method.getName());
                });
    }
}
