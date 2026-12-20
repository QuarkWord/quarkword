package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.coreblocks.deployment.BindingRequests.p;
import static org.quarkword.coreblocks.deployment.BindingRequests.paragraph;
import static org.quarkword.coreblocks.deployment.BindingRequests.termData;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.hibernate.orm.PersistenceUnit;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.taxonomy.TermSnapshot;

/**
 * The {@code core/term-data} binding source on both databases, against WordPress 7.1.3's output for the same markup
 * and terms: the seven fields of the context's term (WordPress's entity escaping, applied again where a value lands in
 * an attribute), the fields and arguments that name none, a post format's label, the terms of a term template's items
 * (read with the query, not again per item), and the saved value wherever there is no term.
 */
class TermDataBindingDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            TermDataBindingDbTest.class,
            TermBlocksDbTest.class,
            BindingRequests.class,
            BindingRequests.MetaKeys.class,
            BindingRequests.PidFilter.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Bounded.class,
            Jdbc.class);

    /** The name of the term the php runs created, as WordPress writes it in text. */
    static final String NAME = "News &amp; &quot;q&quot; x";

    /** That name in an attribute. */
    static final String NAME_ATTRIBUTE = "News &amp;amp; &amp;quot;q&amp;quot; x";

    @Inject
    PostFixtures fixtures;

    @Inject
    BindingRequests requests;

    @Inject
    LinkBuilder links;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    @PersistenceUnit("quarkword")
    SessionFactory sessions;

    TermSnapshot news;
    TermSnapshot sub;
    String home;

    @BeforeEach
    void terms() throws Exception {
        news = fixtures.term("category", "News & \"q\" <i>x</i>", 0, "news", "<b>d</b> & <script>s</script>");
        sub = fixtures.term("category", "Sub", news.id().value());
        PostSnapshot post = fixtures.create(PostFixtures.post("In news", ""));
        fixtures.terms(post, "category", news.id());
        home = CoreRenders.inRequest(scope -> links.home()).html();
    }

    @AfterEach
    void cleanUp() throws Exception {
        fixtures.cleanUp();
    }

    /** The attributes that make a block's context term {@code term} of {@code taxonomy} (JSON). */
    private static String at(Object term, String taxonomy) {
        return ",\"qwTid\":" + term + ",\"qwTax\":" + taxonomy;
    }

    private static String at(TermSnapshot term) {
        return at(term.id().value(), "\"category\"");
    }

    private String render(String markup) {
        return requests.render(markup, Optional.empty());
    }

    @Test
    void theSevenFieldsAndNoOther() {
        StringBuilder markup = new StringBuilder();
        StringBuilder expected = new StringBuilder();
        long id = news.id().value();
        List<String> values =
                List.of(Long.toString(id), NAME, home + "/?cat=" + id, "news", "<b>d</b> &amp; s", "0", "1");
        List<String> fields = List.of("id", "name", "link", "slug", "description", "parent", "count");
        for (int i = 0; i < fields.size(); i++) {
            markup.append(paragraph(termData(fields.get(i)), at(news), "Saved " + i));
            expected.append(p(values.get(i)));
        }
        // field names are compared exactly
        for (String field : List.of("ID", " name", "name ", "Name", "term_id", "taxonomy", "nosuch")) {
            markup.append(paragraph(termData(field), at(news), "Saved " + field));
            expected.append(p("Saved " + field));
        }
        // the child: its parent, its count, its empty description
        for (String field : List.of("parent", "count", "description")) {
            markup.append(paragraph(termData(field), at(sub), "Saved sub " + field));
        }
        expected.append(p(Long.toString(id))).append(p("0")).append(p(""));
        assertThat(render(markup.toString())).isEqualTo(expected.toString());
    }

    @Test
    void theIdIsPrintedAsItWasGiven() {
        long id = news.id().value();
        // true and a list are term 1 to PHP's (int): WordPress's Uncategorized; whatever category 1 is here
        List<String> first = Jdbc.firstRow(
                dataSource, "select id from qw_term where site_id = 1 and id = 1 and taxonomy = 'category'");
        boolean one = first != null && !first.isEmpty();
        List<String> casts = List.of(
                "\"" + id + ".9\"",
                "\" " + id + "\"",
                "\"\\n" + id + "\"",
                "\"" + id + "abc\"",
                "\"0" + id + "\"",
                "\"+" + id + "\"",
                id + ".0",
                "true",
                "[" + id + "]");
        List<String> printed = List.of(
                id + ".9",
                " " + id,
                "\n" + id,
                id + "abc",
                "0" + id,
                "+" + id,
                Long.toString(id),
                one ? "1" : "Saved 7",
                // WordPress warns that it converts an array to a string, and prints Array
                one ? "Array" : "Saved 8");
        StringBuilder markup = new StringBuilder();
        StringBuilder expected = new StringBuilder();
        for (int i = 0; i < casts.size(); i++) {
            markup.append(paragraph(termData("id"), at(casts.get(i), "\"category\""), "Saved " + i));
            expected.append(p(printed.get(i)));
        }
        assertThat(render(markup.toString())).isEqualTo(expected.toString());
    }

    @Test
    void fieldsAndArgumentsThatAreNotTextsNameNoField() {
        StringBuilder markup = new StringBuilder();
        StringBuilder expected = new StringBuilder();
        // true equals the first field under PHP's loose comparison: the id
        markup.append(paragraph("{\"source\":\"core/term-data\",\"args\":{\"field\":true}}", at(news), "Saved true"));
        expected.append(p(Long.toString(news.id().value())));
        List<String> others = List.of("5", "0", "\"0\"", "\"\"", "null", "false", "[\"a\"]", "{\"a\":1}", "[]");
        for (int i = 0; i < others.size(); i++) {
            markup.append(paragraph(
                    "{\"source\":\"core/term-data\",\"args\":{\"field\":" + others.get(i) + "}}",
                    at(news),
                    "Saved field " + i));
            expected.append(p("Saved field " + i));
        }
        // no legacy key, and arguments that are not a map name nothing
        List<String> args =
                List.of("{\"key\":\"name\"}", "{\"field\":\"\",\"key\":\"name\"}", "\"name\"", "[\"name\"]", "5");
        for (int i = 0; i < args.size(); i++) {
            markup.append(paragraph(
                    "{\"source\":\"core/term-data\",\"args\":" + args.get(i) + "}", at(news), "Saved args " + i));
            expected.append(p("Saved args " + i));
        }
        markup.append(paragraph("{\"source\":\"core/term-data\"}", at(news), "Saved no args"));
        expected.append(p("Saved no args"));
        assertThat(render(markup.toString())).isEqualTo(expected.toString());
    }

    @Test
    void attributesEscapeTheEscapedValuesAgain() {
        long id = news.id().value();
        String button = "<!-- wp:button {\"metadata\":{\"bindings\":{\"url\":" + termData("link") + ",\"rel\":"
                + termData("name") + ",\"linkTarget\":" + termData("slug") + "}}" + at(news) + "} -->"
                + "<div class=\"wp-block-button\"><a class=\"wp-block-button__link wp-element-button\""
                + " href=\"http://example.org/old\" target=\"_self\" rel=\"old\">Old</a></div><!-- /wp:button -->";
        String image = "<!-- wp:image {\"id\":7,\"sizeSlug\":\"full\",\"metadata\":{\"bindings\":{\"alt\":"
                + termData("name") + ",\"title\":" + termData("description") + ",\"caption\":" + termData("name")
                + "}}" + at(news) + "} --><figure class=\"wp-block-image size-full\"><img"
                + " src=\"http://example.org/old.png\" alt=\"Old alt\" class=\"wp-image-7\" title=\"Old title\"/>"
                + "<figcaption class=\"wp-element-caption\">Old cap</figcaption></figure><!-- /wp:image -->";
        assertThat(render(button + image))
                .isEqualTo("<div class=\"wp-block-button\"><a class=\"wp-block-button__link wp-element-button\" href=\""
                        + home + "/?cat=" + id + "\" target=\"news\" rel=\"" + NAME_ATTRIBUTE + "\">Old</a></div>"
                        + "<figure class=\"wp-block-image size-full\"><img src=\"http://example.org/old.png\" alt=\""
                        + NAME_ATTRIBUTE + "\" class=\"wp-image-7\" title=\"&lt;b&gt;d&lt;/b&gt; &amp;amp; s\"/>"
                        + "<figcaption class=\"wp-element-caption\">" + NAME + "</figcaption></figure>");
    }

    @Test
    void aDescriptionStoredPastTheSaveFiltersGoesThroughKses() {
        // as an administrator with unfiltered_html may store it
        Jdbc.update(
                dataSource,
                "update qw_term set description = ? where id = ?",
                "<b onclick=\"x\">d</b> & <script>s</script>",
                news.id().value());
        String image = "<!-- wp:image {\"id\":7,\"sizeSlug\":\"full\",\"metadata\":{\"bindings\":{\"title\":"
                + termData("description") + "}}" + at(news) + "} --><figure class=\"wp-block-image size-full\"><img"
                + " src=\"http://example.org/old.png\" alt=\"Old alt\" class=\"wp-image-7\" title=\"Old title\"/>"
                + "<figcaption class=\"wp-element-caption\">Old cap</figcaption></figure><!-- /wp:image -->";
        assertThat(render(paragraph(termData("description"), at(news), "Saved") + image))
                .isEqualTo(p("<b>d</b> &amp; s")
                        + "<figure class=\"wp-block-image size-full\"><img src=\"http://example.org/old.png\""
                        + " alt=\"Old alt\" class=\"wp-image-7\" title=\"&lt;b&gt;d&lt;/b&gt; &amp;amp; s\"/>"
                        + "<figcaption class=\"wp-element-caption\">Old cap</figcaption></figure>");
    }

    @Test
    void withoutATermTheSavedValueStays() {
        String name = paragraph(termData("name"), "Saved");
        // no term context
        assertThat(render(name)).isEqualTo(p("Saved"));
        // a term id that names no term, and a taxonomy that is not registered
        assertThat(render(paragraph(termData("name"), at(999_999_999L, "\"category\""), "Saved")
                        + paragraph(termData("name"), at(news.id().value(), "\"nope\""), "Saved")))
                .isEqualTo(p("Saved").repeat(2));
        // a post template item has no term
        String loop = "<!-- wp:query {\"queryId\":1,\"query\":{\"perPage\":1,\"postType\":\"post\",\"order\":\"asc\","
                + "\"orderBy\":\"title\",\"inherit\":false}} --><div class=\"wp-block-query\"><!-- wp:post-template -->"
                + name + "<!-- /wp:post-template --></div><!-- /wp:query -->";
        assertThat(BindingRequests.paragraphs(render(loop))).containsExactly(p("Saved"));
    }

    @Test
    void aPostFormatTermReadsItsLabel() throws Exception {
        PostSnapshot post = fixtures.create(PostFixtures.post("Asidey", ""));
        fixtures.format(post, "aside");
        long aside = Long.parseLong(Jdbc.firstRow(
                        dataSource,
                        "select id from qw_term where site_id = 1 and taxonomy = ? and slug = ?",
                        "post_format",
                        "post-format-aside")
                .get(0));
        StringBuilder markup = new StringBuilder();
        for (String field : List.of("id", "name", "link", "slug", "count")) {
            markup.append(paragraph(termData(field), at(aside, "\"post_format\""), "Saved " + field));
        }
        assertThat(render(markup.toString()))
                .isEqualTo(p(Long.toString(aside))
                        + p("Aside")
                        + p(home + "/?post_format=aside")
                        + p("post-format-aside")
                        + p("1"));
    }

    @Test
    void eachTermTemplateItemReadsItsOwnTerm() {
        // the image of WordPress's own run: a term's name and description in attributes
        String image = "<!-- wp:image {\"id\":7,\"sizeSlug\":\"full\",\"metadata\":{\"bindings\":{\"alt\":"
                + termData("name") + ",\"title\":" + termData("description") + "}}} --><figure"
                + " class=\"wp-block-image size-full\"><img src=\"http://example.org/old.png\" alt=\"Old alt\""
                + " class=\"wp-image-7\" title=\"Old title\"/><figcaption class=\"wp-element-caption\">Old cap"
                + "</figcaption></figure><!-- /wp:image -->";
        String inner = "<!-- wp:term-template -->" + paragraph(termData("name"), "Saved")
                + paragraph(termData("link"), "Saved") + image + "<!-- /wp:term-template -->";
        String markup = TermBlocksDbTest.tq(
                Map.of(
                        "include", "[" + news.id().value() + "," + sub.id().value() + "]",
                        "hideEmpty", "false",
                        "showNested", "true"),
                inner);
        long id = news.id().value();
        long child = sub.id().value();
        String figure = "<figure class=\"wp-block-image size-full\"><img src=\"http://example.org/old.png\" alt=\"%s\""
                + " class=\"wp-image-7\" title=\"%s\"/><figcaption class=\"wp-element-caption\">Old cap</figcaption>"
                + "</figure>";
        assertThat(render(markup))
                .isEqualTo(TermBlocksDbTest.OPEN + TermBlocksDbTest.UL
                        + "<li class=\"wp-block-term term-" + id + " category taxonomy-category\">" + p(NAME)
                        + p(home + "/?cat=" + id)
                        + String.format(figure, NAME_ATTRIBUTE, "&lt;b&gt;d&lt;/b&gt; &amp;amp; s") + "</li>"
                        + "<li class=\"wp-block-term term-" + child + " category taxonomy-category\">" + p("Sub")
                        + p(home + "/?cat=" + child) + String.format(figure, "Sub", "") + "</li></ul></div>");
    }

    @Test
    void aTermTemplatesStatementsStayFlat() throws Exception {
        String markup = TermBlocksDbTest.tq(
                Map.of("taxonomy", "\"post_tag\"", "hideEmpty", "false", "perPage", "0"),
                "<!-- wp:term-template -->" + paragraph(termData("name"), "Saved")
                        + paragraph(termData("link"), "Saved") + paragraph(termData("description"), "Saved")
                        + "<!-- /wp:term-template -->");
        for (int i = 0; i < 3; i++) {
            fixtures.term("post_tag", "Bound " + i, 0);
        }
        long few = statements(markup, 3);
        for (int i = 3; i < 40; i++) {
            fixtures.term("post_tag", "Bound " + i, 0);
        }
        long many = statements(markup, 40);
        assertThat(many).isEqualTo(few);
    }

    /** The statements {@code markup} runs, after checking it lists {@code terms} terms whose names are bound. */
    private long statements(String markup, int terms) {
        Statistics statistics = sessions.getStatistics();
        statistics.setStatisticsEnabled(true);
        try {
            long start = statistics.getPrepareStatementCount();
            String html = render(markup);
            long count = statistics.getPrepareStatementCount() - start;
            assertThat(BindingRequests.paragraphs(html))
                    .filteredOn(paragraph -> paragraph.startsWith("<p class=\"wp-block-paragraph\">Bound "))
                    .hasSize(terms);
            return count;
        } finally {
            statistics.setStatisticsEnabled(false);
        }
    }
}
