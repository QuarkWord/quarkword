package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.Arc;
import io.quarkus.arc.ManagedContext;
import io.quarkus.test.QuarkusExtensionTest;
import io.quarkus.test.common.http.TestHTTPResource;
import jakarta.inject.Inject;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.media.Media;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.security.SystemIdentity;
import org.quarkword.theme.runtime.FormatBindingSource;

/**
 * The post format binding source a theme declares, on both databases: a paragraph bound to it shows the format's name
 * of WordPress's global post (each item's own post inside a post template, the main query's post at the top level of
 * a page) when the post has a format other than the standard one, and keeps its saved text otherwise, and everywhere
 * on a site whose theme does not declare the source. WordPress 7.1.3 answered with the theme that registers the
 * source active, and with a theme that does not ({@code qwpatterns}' PHP twin, which registers none); the host, ids and
 * dates are this test's own.
 */
class FormatBindingDbTest {

    static final String BOUND = "<!-- wp:paragraph {\"metadata\":{\"bindings\":{\"content\":{\"source\":"
            + "\"twentytwentyfive/format\"}}}} --><p>Saved</p><!-- /wp:paragraph -->";

    static final String LOOP = "<!-- wp:query {\"queryId\":1,\"query\":{\"perPage\":4,\"postType\":\"post\","
            + "\"order\":\"asc\",\"orderBy\":\"title\",\"inherit\":false}} --><div class=\"wp-block-query\">"
            + "<!-- wp:post-template -->" + BOUND + "<!-- /wp:post-template --></div><!-- /wp:query -->";

    static final String SAVED = "<p class=\"wp-block-paragraph\">Saved</p>";

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    FormatBindingDbTest::themes, FormatBindingDbTest.class, PageSites.class, Jdbc.class, RawHttp.class)
            .overrideConfigKey("quarkword.theme.default", "qwcanvas");

    static void themes(JavaArchive jar) {
        PageSites.theme(jar, "qwpatterns", Map.of());
        PageSites.theme(jar, "qwpatternskid", Map.of());
        PageSites.theme(jar, "qwcanvas", Map.of());
        PageSites.theme(jar, "qwformatq", Map.of());
    }

    /** In a post template each item's format name, a standard post's saved text; at the top level the saved text. */
    @Test
    void formatNames() throws Exception {
        assertThat(source.name()).isEqualTo("twentytwentyfive/format");
        assertThat(source.label()).isEqualTo("Post format name");
        assertThat(source.usesContext()).isEmpty();
        for (String theme : List.of("qwpatterns", "qwpatternskid", "qwcanvas")) {
            PageSites.Site site = sites().site(theme);
            if (theme.equals("qwpatternskid")) {
                site.option("stylesheet", TextNode.valueOf("qwpatternskid"));
                site.option("template", TextNode.valueOf("qwpatterns"));
                ThemeApp.settleSeeding(site.id);
            }
            long a = post(site, "post", "a", "A", "2026-01-08T09:00:00Z");
            post(site, "post", "b", "B", "2026-01-08T09:00:00Z");
            long c = post(site, "post", "c", "C", "2026-01-08T09:00:00Z");
            post(site, "post", "d", "D", "2026-01-08T09:00:00Z");
            format(site, a, "post-format-link");
            format(site, c, "post-format-quote");
            boolean declared = !theme.equals("qwcanvas");
            assertThat(paragraphs(inRequest(site.id, () -> renders.doBlocks(LOOP))))
                    .as(theme)
                    .containsExactlyElementsOf(
                            declared
                                    ? List.of("Link", "Saved", "Quote", "Saved")
                                    : List.of("Saved", "Saved", "Saved", "Saved"));
            assertThat(inRequest(site.id, () -> renders.doBlocks(BOUND)))
                    .as(theme)
                    .isEqualTo(SAVED);
        }
    }

    /**
     * Inside a classic Qute theme's loop each post is the global post while its content prints: a list of a link
     * post, a quote post and a standard post shows the two format names and the saved text, newest first, as WordPress
     * printed them for the theme's PHP twin, whose loop prints {@code the_content()} in an article.
     */
    @Test
    void formatNamesInAQuteLoop() throws Exception {
        PageSites.Site site = sites().site("qwformatq");
        long link = post(site, "post", "f-link", "F link", "2026-01-08T09:00:00Z");
        long quote = post(site, "post", "f-quote", "F quote", "2026-01-08T10:00:00Z");
        long plain = post(site, "post", "f-plain", "F plain", "2026-01-08T11:00:00Z");
        for (long post : List.of(link, quote, plain)) {
            site.content(PostId.of(post), BOUND);
        }
        format(site, link, "post-format-link");
        format(site, quote, "post-format-quote");
        RawHttp.Answer answer = site.get("/2026/01/08/", "");
        String page = answer.text();
        assertThat(answer.status()).as(page).isEqualTo(200);
        int from = page.indexOf("<article>");
        int to = page.lastIndexOf("</article>");
        assertThat(from).as(page).isNotNegative();
        assertThat(page.substring(from, to + "</article>".length()))
                .isEqualTo("<article><p class=\"wp-block-paragraph\">Saved</p></article>"
                        + "<article><p class=\"wp-block-paragraph\">Quote</p></article>"
                        + "<article><p class=\"wp-block-paragraph\">Link</p></article>");
    }

    /**
     * At the top level of a page the global post is the main query's: the post shown, or a list's first post; none on
     * an empty search. A format nobody knows gives the empty text; {@code 0} and {@code standard} keep the saved text.
     */
    @Test
    void theGlobalPostsFormat() throws Exception {
        PageSites.Site site = sites().site("qwpatterns");
        site.template("qwpatterns", "index", BOUND);
        format(site, post(site, "post", "f-link", "F link", "2026-01-07T09:00:00Z"), "post-format-link");
        post(site, "post", "f-plain", "F plain", "2026-01-08T09:00:00Z");
        format(site, post(site, "post", "f-quote", "F quote", "2026-01-09T09:00:00Z"), "post-format-quote");
        format(site, post(site, "post", "f-odd", "F odd", "2026-01-10T09:00:00Z"), "post-format-foo");
        // a page, which has no formats, though a format term is assigned to it
        format(site, post(site, "page", "contact", "Contact", "2026-01-08T09:00:00Z"), "post-format-link");
        assertThat(blocks(site, "/2026/01/07/f-link/")).isEqualTo("<p class=\"wp-block-paragraph\">Link</p>");
        assertThat(blocks(site, "/2026/01/08/f-plain/")).isEqualTo(SAVED);
        assertThat(blocks(site, "/2026/01/10/f-odd/")).isEqualTo("<p class=\"wp-block-paragraph\"></p>");
        assertThat(blocks(site, "/")).isEqualTo("<p class=\"wp-block-paragraph\"></p>");
        assertThat(blocks(site, "/contact/")).isEqualTo(SAVED);
        assertThat(blocks(site, "/?s=zzzz")).isEqualTo(SAVED);
        for (String slug : List.of("post-format-0", "post-format-standard")) {
            PageSites.Site odd = sites().site("qwpatterns");
            odd.template("qwpatterns", "index", BOUND);
            format(odd, post(odd, "post", "f-x", "F x", "2026-01-07T09:00:00Z"), slug);
            assertThat(blocks(odd, "/2026/01/07/f-x/")).as(slug).isEqualTo(SAVED);
        }
        // a theme that does not declare the source (its single posts use its single template)
        PageSites.Site canvas = sites().site("qwcanvas");
        canvas.template("qwcanvas", "single", BOUND);
        format(canvas, post(canvas, "post", "f-link", "F link", "2026-01-07T09:00:00Z"), "post-format-link");
        assertThat(blocks(canvas, "/2026/01/07/f-link/")).isEqualTo(SAVED);
    }

    // ---- helpers

    /** The page's blocks: what its {@code wp-site-blocks} wrapper holds. */
    private static String blocks(PageSites.Site site, String path) throws Exception {
        RawHttp.Answer answer = site.get(path, "");
        String page = answer.text();
        String start = "<div class=\"wp-site-blocks\">";
        int from = page.indexOf(start);
        int to = page.indexOf("</div>", from);
        assertThat(from).as(path + ": " + page).isNotNegative();
        return page.substring(from + start.length(), to).strip();
    }

    private static List<String> paragraphs(String html) {
        List<String> texts = new ArrayList<>();
        Matcher m = Pattern.compile("<p[^>]*>(.*?)</p>").matcher(html);
        while (m.find()) {
            texts.add(m.group(1));
        }
        return texts;
    }

    /** A published post of {@code type} at {@code date}, by the site's administrator; its id. */
    private long post(PageSites.Site site, String type, String slug, String title, String date) {
        String guid = "guid-" + UUID.randomUUID();
        Jdbc.update(
                dataSource,
                "insert into qw_post (site_id, type, status, slug, title, content, excerpt, author_id, published_at,"
                        + " created_at, modified_at, comment_status, ping_status, guid) values (?, ?, 'publish', ?, ?,"
                        + " '', '', ?, " + instant() + ", " + instant() + ", " + instant() + ", 'open', 'open', ?)",
                site.id.value(),
                type,
                slug,
                title,
                site.admin,
                instantText(date),
                instantText(date),
                instantText(date),
                guid);
        return id("select id from qw_post where guid = ?", guid);
    }

    /** Gives the post the {@code post_format} term {@code slug}, made for it. */
    private void format(PageSites.Site site, long post, String slug) {
        String query = "select id from qw_term where site_id = ? and taxonomy = 'post_format' and slug = ?";
        if (Jdbc.rows(dataSource, query, site.id.value(), slug).isEmpty()) {
            Jdbc.update(
                    dataSource,
                    "insert into qw_term (site_id, taxonomy, name, slug, parent_id, description) values (?,"
                            + " 'post_format', ?, ?, null, '')",
                    site.id.value(),
                    slug,
                    slug);
        }
        Jdbc.update(
                dataSource,
                "insert into qw_term_assignment (site_id, post_id, term_id) values (?, ?, ?)",
                site.id.value(),
                post,
                id(query, site.id.value(), slug));
    }

    private long id(String sql, Object... params) {
        return ((Number) Jdbc.rows(dataSource, sql, params).get(0).get(0)).longValue();
    }

    private static String instant() {
        return TestDb.kind().equals("postgresql") ? "cast(? as timestamp with time zone)" : "cast(? as datetime(6))";
    }

    private static String instantText(String iso) {
        return TestDb.kind().equals("postgresql") ? iso : iso.replace("T", " ").replace("Z", "");
    }

    private <T> T inRequest(SiteId site, Callable<T> work) throws Exception {
        AtomicReference<T> result = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread thread = new Thread(() -> {
            ManagedContext requestContext = Arc.container().requestContext();
            requestContext.activate();
            try {
                result.set(scope.call(site, work));
            } catch (Throwable t) {
                failure.set(t);
            } finally {
                requestContext.terminate();
            }
        });
        thread.start();
        thread.join();
        if (failure.get() instanceof Exception e) {
            throw e;
        }
        if (failure.get() != null) {
            throw new AssertionError(failure.get());
        }
        return result.get();
    }

    @TestHTTPResource("/")
    URL server;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    Sites sites;

    @Inject
    SiteScope scope;

    @Inject
    OptionWrites options;

    @Inject
    SystemIdentity system;

    @Inject
    Media media;

    @Inject
    BlockRenders renders;

    @Inject
    FormatBindingSource source;

    private PageSites sites() {
        return new PageSites(server, dataSource, sites, scope, options, system, media);
    }
}
