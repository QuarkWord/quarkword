package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeProvider;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.posts.PostSnapshot;

/**
 * {@code core/query}, the Query block's wrapper, and its enhanced pagination on both databases, on the list blocks'
 * site, with what WordPress 7.1.3 writes for the same blocks and request (its php runs with the interactivity
 * directives left unprocessed, as here; they name the posts by title, the ids here are this site's).
 */
class QueryDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            QueryDbTest.class,
            QueryDbTest.Types.class,
            QueryDbTest.Steps.class,
            QueryDbTest.StepRenderer.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class,
            Bounded.class);

    /** How long a request waits for the other at a step before the test fails. */
    private static final long STEP_SECONDS = 60;

    /** A block that supports client navigation, waits for the other request, and writes nothing. */
    static final String STEP = "<!-- wp:qw-test/query-step /-->";

    /** The saved query of one post a page, without sticky posts. */
    static final String ONE = "{\"perPage\":1,\"pages\":0,\"offset\":0,\"postType\":\"post\",\"order\":\"desc\","
            + "\"orderBy\":\"date\",\"author\":\"\",\"search\":\"\",\"exclude\":[],\"sticky\":\"ignore\","
            + "\"inherit\":false}";

    /** The saved query of three posts a page, with {@code sticky} as given. */
    static String three(String sticky) {
        return "{\"perPage\":3,\"pages\":0,\"offset\":0,\"postType\":\"post\",\"order\":\"desc\",\"orderBy\":\"date\","
                + "\"author\":\"\",\"search\":\"\",\"exclude\":[],\"sticky\":\"" + sticky + "\",\"inherit\":false}";
    }

    static final String TITLES = "<!-- wp:post-template --><!-- wp:post-title /--><!-- /wp:post-template -->";

    static final String SHORTCODE = "<!-- wp:shortcode -->[x]<!-- /wp:shortcode -->";

    static final String SHORTCODE_HTML = "<p>[x]</p>\n";

    static final String VIEW = "@wordpress/block-library/query/view";

    static final String LAYOUT = "class=\"wp-block-query is-layout-flow wp-block-query-is-layout-flow\"";

    static final String STATIC_DIV = "<div " + LAYOUT + ">";

    static final String UL =
            "<ul class=\"wp-block-post-template is-layout-flow wp-block-post-template-is-layout-flow\">";

    static final Map<String, ObjectNode> DISABLED =
            Map.of("core/router", JsonNodeFactory.instance.objectNode().put("clientNavigationDisabled", true));

    /** The directives of an interactive Query's first tag, for {@code id} as PHP prints it. */
    static String directives(String id) {
        return "data-wp-context=\"{}\" data-wp-interactive=\"core/query\" data-wp-key=\"" + id
                + "\" data-wp-router-region=\"query-" + id + "\"";
    }

    static String interactiveDiv(String id) {
        return "<div " + directives(id) + " " + LAYOUT + ">";
    }

    /** The step block's type, which supports client navigation. */
    @ApplicationScoped
    public static class Types implements BlockTypeProvider {
        @Override
        public List<BlockType> blockTypes() {
            ObjectNode supports = JsonNodeFactory.instance.objectNode();
            supports.putObject("interactivity").put("clientNavigation", true);
            return List.of(
                    BlockType.builder("qw-test/query-step").supports(supports).build());
        }
    }

    /** The barrier both requests meet at. */
    @ApplicationScoped
    public static class Steps {
        volatile CyclicBarrier barrier;
    }

    @ApplicationScoped
    public static class StepRenderer implements BlockRenderer {

        @Inject
        Steps steps;

        @Override
        public String blockName() {
            return "qw-test/query-step";
        }

        @Override
        public String render(BlockRenderContext context) {
            try {
                steps.barrier.await(STEP_SECONDS, TimeUnit.SECONDS);
            } catch (Exception e) {
                throw new IllegalStateException("the other request did not reach the step", e);
            }
            return "";
        }
    }

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    Pipeline pipeline;

    @Inject
    Steps steps;

    @Inject
    BlockRenders renders;

    PostFixtures.ListSite site;

    @BeforeEach
    void site() throws Exception {
        site = fixtures.listSite();
    }

    @AfterEach
    void cleanUp() throws Exception {
        fixtures.cleanUp();
    }

    @Test
    void staticUnlessInteractive() {
        // a Query that is not interactive: its saved markup with the layout classes, nothing queued for it
        CoreRenders.Rendered plain = home(query(",\"queryId\":1", three(""), TITLES));
        assertThat(plain.html())
                .isEqualTo(STATIC_DIV + UL
                        + li("charlie", "sticky hentry category-uncategorized tag-cars", "Charlie", false)
                        + li("kilo", "hentry category-uncategorized", "Kilo", false)
                        + li("classic", "hentry category-uncategorized", "Classic", false)
                        + li("mike", "hentry category-uncategorized", "Mike", false)
                        + "</ul></div>");
        assertThat(plain.scriptModules()).isEmpty();
        assertThat(plain.styles()).containsExactly("wp-block-post-title", "wp-block-post-template");
        assertThat(plain.interactivityState()).isEmpty();
        assertThat(plain.interactivityConfig()).isEmpty();
        // enhanced pagination without a query id: the items are keyed, the wrapper is not interactive
        CoreRenders.Rendered noId = home(query(",\"enhancedPagination\":true", ONE, TITLES + SHORTCODE));
        assertThat(noId.html())
                .isEqualTo(STATIC_DIV + UL + li("kilo", "hentry category-uncategorized", "Kilo", true) + "</ul>"
                        + SHORTCODE_HTML + "</div>");
        assertThat(noId.scriptModules()).isEmpty();
        assertThat(noId.interactivityConfig()).isEmpty();
        // only the boolean true is enhanced pagination
        for (String flag : List.of("\"true\"", "1")) {
            CoreRenders.Rendered other =
                    home(query(",\"queryId\":7,\"enhancedPagination\":" + flag, ONE, TITLES + SHORTCODE));
            assertThat(other.html()).as(flag).startsWith(STATIC_DIV);
            assertThat(other.scriptModules()).as(flag).isEmpty();
            assertThat(other.interactivityConfig()).as(flag).isEmpty();
        }
    }

    @Test
    void interactiveFirstTag() {
        // the second page of an interactive Query: the four directives on its first tag, the view module queued, and
        // neither router state nor the router animation style, as the directives are not processed
        CoreRenders.Rendered second = render(
                query(",\"queryId\":7,\"enhancedPagination\":true", three("ignore"), TITLES),
                home(List.of("kilo"), "/?query-7-page=2", Map.of("query-7-page", "2")));
        assertThat(second.html())
                .isEqualTo(interactiveDiv("7") + UL
                        + "<li data-wp-key=\"post-template-item-" + id("juliet") + "\" class=\""
                        + classes("juliet", "hentry category-uncategorized") + "\"></li>"
                        + li("india", "hentry category-uncategorized", "India", true)
                        + li("hotel", "hentry category-uncategorized", "Hotel", true)
                        + "</ul></div>");
        assertThat(second.scriptModules()).containsExactly(VIEW);
        assertThat(second.styles()).containsExactly("wp-block-post-title", "wp-block-post-template", "wp-block-query");
        assertThat(second.interactivityState()).isEmpty();
        assertThat(second.interactivityConfig()).isEmpty();

        // the first tag, whatever it is; a tag's own directives keep their places and take the new values
        String kilo = UL + li("kilo", "hentry category-uncategorized", "Kilo", true) + "</ul>";
        Map<String, String> shapes = new LinkedHashMap<>();
        shapes.put(
                "lead <p class=\"x\">%s</p>",
                "lead <p " + directives("7") + " class=\"x is-layout-flow wp-block-query-is-layout-flow\">" + kilo
                        + "</p>");
        shapes.put(
                "<!-- c --><div class=\"wp-block-query\">%s</div>",
                "<!-- c -->" + interactiveDiv("7") + kilo + "</div>");
        shapes.put(
                "</span><section class=\"wp-block-query\">%s</section>",
                "</span><section " + directives("7") + " " + LAYOUT + ">" + kilo + "</section>");
        shapes.put(
                "<DIV CLASS=\"wp-block-query\">%s</DIV>",
                "<DIV " + directives("7") + " " + LAYOUT + ">" + kilo + "</DIV>");
        shapes.put(
                "<div data-wp-key=\"old\" data-wp-interactive=\"x\" class=\"wp-block-query\""
                        + " data-wp-context='{\"a\":1}'>%s</div>",
                "<div data-wp-router-region=\"query-7\" data-wp-key=\"7\" data-wp-interactive=\"core/query\" " + LAYOUT
                        + " data-wp-context=\"{}\">" + kilo + "</div>");
        for (Map.Entry<String, String> shape : shapes.entrySet()) {
            CoreRenders.Rendered rendered = home("<!-- wp:query {\"query\":" + ONE
                    + ",\"queryId\":7,\"enhancedPagination\":true} -->"
                    + shape.getKey().formatted(TITLES)
                    + "<!-- /wp:query -->");
            assertThat(rendered.html()).as(shape.getKey()).isEqualTo(shape.getValue());
            assertThat(rendered.scriptModules()).as(shape.getKey()).containsExactly(VIEW);
        }
        // content without a tag comes back as it is, the module and the style queued; empty content queues nothing
        CoreRenders.Rendered text = home("<!-- wp:query {\"query\":" + ONE
                + ",\"queryId\":7,\"enhancedPagination\":true} -->just text" + "<!-- /wp:query -->");
        assertThat(text.html()).isEqualTo("just text");
        assertThat(text.scriptModules()).containsExactly(VIEW);
        assertThat(text.styles()).containsExactly("wp-block-query");
        CoreRenders.Rendered empty = home("<!-- wp:query {\"query\":" + ONE
                + ",\"queryId\":7,\"enhancedPagination\":true} --><!-- /wp:query -->");
        assertThat(empty.html()).isEmpty();
        assertThat(empty.scriptModules()).isEmpty();
        assertThat(empty.styles()).isEmpty();
    }

    @Test
    void queryIdAsPhpPrintsIt() {
        // each with a block inside that has no client navigation: the saved id, kept or not by the block's type,
        // still counts for the configuration (a float id makes WordPress write deprecation notices, nothing else)
        Map<String, String> ids = new LinkedHashMap<>();
        ids.put("7.5", "7.5");
        ids.put("-0.0", "-0");
        ids.put("-0", "0");
        ids.put("0", "0");
        ids.put("-2", "-2");
        ids.put("\"7\"", "7");
        ids.put("\" 7\"", " 7");
        ids.put("\"7 \"", "7 ");
        ids.put("\"1e1\"", "1e1");
        ids.put("\"3.7\"", "3.7");
        ids.put("9223372036854775807", "9223372036854775807");
        ids.put("9223372036854775808", "9.2233720368548E+18");
        ids.put("1e400", "INF");
        ids.put("1.0E+25", "1.0E+25");
        ids.put("7.0", "7");
        ids.put("9".repeat(400), "INF");
        for (String text : List.of("\"7abc\"", "true", "false", "\"a\\u0000b\"", "\"<b>\"")) {
            ids.put(text, null);
        }
        for (Map.Entry<String, String> id : ids.entrySet()) {
            CoreRenders.Rendered rendered = home(
                    query(",\"queryId\":" + id.getKey() + ",\"enhancedPagination\":true", ONE, TITLES + SHORTCODE));
            String label = "queryId " + id.getKey();
            if (id.getValue() == null) {
                assertThat(rendered.html()).as(label).startsWith(STATIC_DIV + UL);
                assertThat(rendered.scriptModules()).as(label).isEmpty();
            } else {
                assertThat(rendered.html()).as(label).startsWith(interactiveDiv(id.getValue()) + UL);
                assertThat(rendered.scriptModules()).as(label).containsExactly(VIEW);
            }
            assertThat(rendered.html()).as(label).endsWith("</ul>" + SHORTCODE_HTML + "</div>");
            assertThat(rendered.interactivityConfig()).as(label).isEqualTo(DISABLED);
        }
        // null is not set
        CoreRenders.Rendered none =
                home(query(",\"queryId\":null,\"enhancedPagination\":true", ONE, TITLES + SHORTCODE));
        assertThat(none.html()).startsWith(STATIC_DIV);
        assertThat(none.interactivityConfig()).isEmpty();
        // a list or an object is not set either; WordPress stops the page with a TypeError
        for (String id : List.of("[1]", "{\"a\":1}", "[]")) {
            for (String inner : List.of(TITLES, TITLES + SHORTCODE)) {
                CoreRenders.Rendered rendered =
                        home(query(",\"queryId\":" + id + ",\"enhancedPagination\":true", ONE, inner));
                assertThat(rendered.html()).as(id).startsWith(STATIC_DIV + UL);
                assertThat(rendered.scriptModules()).as(id).isEmpty();
                assertThat(rendered.interactivityConfig()).as(id).isEmpty();
            }
        }
    }

    @Test
    void aMegabyteQueryIdStaysLinear() {
        // a numeric text of a megabyte is a valid id: written twice on the first tag, in time and memory linear in it
        String digits = "1".repeat(1 << 20);
        String markup = query(",\"queryId\":\"" + digits + "\",\"enhancedPagination\":true", ONE, TITLES + SHORTCODE);
        CoreRenders.Rendered big = Bounded.bounded(
                "a megabyte query id",
                markup.length(),
                () -> CoreRenders.inRequestOnThisThread(scope -> {
                    queries.set(homeMain());
                    return pipeline.doBlocks(markup, context(Optional.empty()));
                }));
        assertThat(big.html()).startsWith(interactiveDiv(digits) + UL);
        assertThat(big.interactivityConfig()).isEqualTo(DISABLED);
        // a megabyte with a NUL is no number: no directives, but it counts for the configuration
        String nul = "a".repeat(1 << 19) + "\\u0000" + "b".repeat(1 << 19);
        String nulMarkup = query(",\"queryId\":\"" + nul + "\",\"enhancedPagination\":true", ONE, TITLES + SHORTCODE);
        CoreRenders.Rendered nulRendered = Bounded.bounded(
                "a megabyte query id with a NUL",
                nulMarkup.length(),
                () -> CoreRenders.inRequestOnThisThread(scope -> {
                    queries.set(homeMain());
                    return pipeline.doBlocks(nulMarkup, context(Optional.empty()));
                }));
        assertThat(nulRendered.html()).startsWith(STATIC_DIV + UL).doesNotContain("\u0000");
        assertThat(nulRendered.interactivityConfig()).isEqualTo(DISABLED);
    }

    @Test
    void longEqualIdsMarkInLinearTime() {
        // six enhanced Queries one inside the other, each saved with the same half-megabyte text id (no number, so no
        // directives, but each counts), and fifty thousand blocks of no registered type innermost: each of those marks
        // the open Queries, in time linear in the markup
        String id = "x".repeat(1 << 19);
        String more = ",\"queryId\":\"" + id + "\",\"enhancedPagination\":true";
        String markup = "<!-- wp:qw/nope /-->".repeat(50_000);
        for (int i = 0; i < 6; i++) {
            markup = query(more, ONE, markup);
        }
        String page = markup;
        CoreRenders.Rendered rendered = Bounded.bounded(
                "six equal half-megabyte query ids around fifty thousand blocks",
                page.length(),
                () -> CoreRenders.inRequestOnThisThread(scope -> {
                    queries.set(homeMain());
                    return pipeline.doBlocks(page, context(Optional.empty()));
                }));
        assertThat(rendered.html()).isEqualTo(STATIC_DIV.repeat(6) + "</div>".repeat(6));
        assertThat(rendered.interactivityConfig()).isEqualTo(DISABLED);
    }

    @Test
    void aQueryRenderedOnItsOwnClosesNothing() {
        // a Query rendered as a block instance of its own runs no data filter, so it opens nothing: it renders with its
        // directives, and closing it writes no configuration (WordPress hooks its callback only while a Query is open)
        CoreRenders.Rendered rendered = CoreRenders.inRequest(scope -> {
            queries.set(homeMain());
            Block parsed = WpBlocks.parse(query(",\"queryId\":7,\"enhancedPagination\":true", ONE, SHORTCODE))
                    .get(0);
            return renders.render(parsed, JsonNodeFactory.instance.objectNode(), true);
        });
        assertThat(rendered.html()).startsWith("<div " + directives("7") + " class=\"wp-block-query");
        assertThat(rendered.html()).endsWith(SHORTCODE_HTML + "</div>");
        assertThat(rendered.interactivityConfig()).isEmpty();
    }

    @Test
    void stringQueryIdIsNotInteractive() {
        // a text id the type drops: no directives, the items keyed through the context, and the page key query-page
        String id = ",\"queryId\":\"1\\\"><x\",\"enhancedPagination\":true";
        CoreRenders.Rendered rendered = render(
                query(id, three("ignore"), TITLES), home(List.of("kilo"), "/?query-page=2", Map.of("query-page", "2")));
        assertThat(rendered.html())
                .isEqualTo(STATIC_DIV + UL
                        + "<li data-wp-key=\"post-template-item-" + id("juliet") + "\" class=\""
                        + classes("juliet", "hentry category-uncategorized") + "\"></li>"
                        + li("india", "hentry category-uncategorized", "India", true)
                        + li("hotel", "hentry category-uncategorized", "Hotel", true)
                        + "</ul></div>");
        assertThat(rendered.scriptModules()).isEmpty();
        assertThat(rendered.styles()).containsExactly("wp-block-post-title", "wp-block-post-template");
        assertThat(rendered.interactivityConfig()).isEmpty();
        // the saved id still counts: a block inside without client navigation turns it off
        CoreRenders.Rendered withShortcode = home(query(id, ONE, TITLES + SHORTCODE));
        assertThat(withShortcode.html())
                .isEqualTo(STATIC_DIV + UL + li("kilo", "hentry category-uncategorized", "Kilo", true) + "</ul>"
                        + SHORTCODE_HTML + "</div>");
        assertThat(withShortcode.scriptModules()).isEmpty();
        assertThat(withShortcode.styles())
                .containsExactly("wp-block-post-title", "wp-block-post-template", "wp-block-shortcode");
        assertThat(withShortcode.interactivityConfig()).isEqualTo(DISABLED);
    }

    @Test
    void blockWithoutClientNavigationDisablesIt() {
        String e7 = ",\"queryId\":7,\"enhancedPagination\":true";
        String e8 = ",\"queryId\":8,\"enhancedPagination\":true";
        String kilo = UL + li("kilo", "hentry category-uncategorized", "Kilo", true) + "</ul>";
        String plainKilo = UL + li("kilo", "hentry category-uncategorized", "Kilo", false) + "</ul>";

        // a shortcode inside: the configuration, and the directives kept
        CoreRenders.Rendered shortcode = home(query(e7, three("ignore"), TITLES + SHORTCODE));
        assertThat(shortcode.html())
                .isEqualTo(interactiveDiv("7") + UL
                        + li("kilo", "hentry category-uncategorized", "Kilo", true)
                        + li("classic", "hentry category-uncategorized", "Classic", true)
                        + li("mike", "hentry category-uncategorized", "Mike", true)
                        + "</ul>" + SHORTCODE_HTML + "</div>");
        assertThat(shortcode.scriptModules()).containsExactly(VIEW);
        assertThat(shortcode.styles())
                .containsExactly(
                        "wp-block-post-title", "wp-block-post-template", "wp-block-shortcode", "wp-block-query");
        assertThat(shortcode.interactivityConfig()).isEqualTo(DISABLED);

        // loose HTML inside is no block
        CoreRenders.Rendered loose = home(query(e7, three("ignore"), TITLES + "<p>loose html</p>"));
        assertThat(loose.html())
                .isEqualTo(interactiveDiv("7") + UL
                        + li("kilo", "hentry category-uncategorized", "Kilo", true)
                        + li("classic", "hentry category-uncategorized", "Classic", true)
                        + li("mike", "hentry category-uncategorized", "Mike", true)
                        + "</ul><p>loose html</p></div>");
        assertThat(loose.interactivityConfig()).isEmpty();

        Map<String, String> off = new LinkedHashMap<>();
        Map<String, String> on = new LinkedHashMap<>();
        // the configuration
        off.put("an unregistered block inside", query(e7, ONE, TITLES + "<!-- wp:qw/nope /-->"));
        off.put(
                "a named freeform block inside",
                query(e7, ONE, TITLES + "<!-- wp:freeform --><p>f</p><!-- /wp:freeform -->"));
        off.put(
                "a shortcode inside the post template",
                query(
                        e7,
                        ONE,
                        "<!-- wp:post-template --><!-- wp:post-title /-->" + SHORTCODE + "<!-- /wp:post-template -->"));
        off.put(
                "an enhanced Query around a plain one holding a shortcode",
                query(e7, ONE, TITLES + query(",\"queryId\":8", ONE, SHORTCODE)));
        off.put(
                "a plain Query around an enhanced one holding a shortcode",
                query(",\"queryId\":7", ONE, TITLES + query(e8, ONE, SHORTCODE)));
        off.put(
                "two enhanced Queries, the shortcode in the outer after the inner",
                query(e7, ONE, query(e8, ONE, TITLES) + SHORTCODE));
        off.put(
                "two Queries one after the other, the shortcode in the first",
                query(e7, ONE, TITLES + SHORTCODE) + query(e8, ONE, TITLES));
        off.put(
                "math inside",
                query(
                        e7,
                        ONE,
                        TITLES + "<!-- wp:math {\"latex\":\"x\"} --><div class=\"wp-block-math\"></div>"
                                + "<!-- /wp:math -->"));
        off.put(
                "a shortcode inside a group inside",
                query(
                        e7,
                        ONE,
                        TITLES + "<!-- wp:group --><div class=\"wp-block-group\">" + SHORTCODE
                                + "</div><!-- /wp:group -->"));
        off.put("the same query id twice, the shortcode inner", query(e7, ONE, query(e7, ONE, SHORTCODE)));
        // no configuration
        on.put("a shortcode after the Query", query(e7, ONE, TITLES) + SHORTCODE);
        on.put("a shortcode before the Query", SHORTCODE + query(e7, ONE, TITLES));
        on.put(
                "a shortcode between two Queries of the same id",
                query(e7, ONE, TITLES) + SHORTCODE + query(e7, ONE, TITLES));
        on.put(
                "a plain Query around an enhanced one, the shortcode after the inner",
                query(",\"queryId\":7", ONE, query(e8, ONE, TITLES) + SHORTCODE));
        on.put(
                "a paragraph and a group inside",
                query(
                        e7,
                        ONE,
                        TITLES + "<!-- wp:group --><div class=\"wp-block-group\"><!-- wp:paragraph --><p>p</p>"
                                + "<!-- /wp:paragraph --></div><!-- /wp:group -->"));
        for (Map.Entry<String, String> c : off.entrySet()) {
            assertThat(home(c.getValue()).interactivityConfig()).as(c.getKey()).isEqualTo(DISABLED);
        }
        for (Map.Entry<String, String> c : on.entrySet()) {
            assertThat(home(c.getValue()).interactivityConfig()).as(c.getKey()).isEmpty();
        }

        // the markup of the nested ones as WordPress writes it
        assertThat(home(off.get("a plain Query around an enhanced one holding a shortcode"))
                        .html())
                .isEqualTo(STATIC_DIV + plainKilo + interactiveDiv("8") + SHORTCODE_HTML + "</div></div>");
        assertThat(home(on.get("a plain Query around an enhanced one, the shortcode after the inner"))
                        .html())
                .isEqualTo(STATIC_DIV + interactiveDiv("8") + kilo + "</div>" + SHORTCODE_HTML + "</div>");
        CoreRenders.Rendered unregistered = home(off.get("an unregistered block inside"));
        assertThat(unregistered.html()).isEqualTo(interactiveDiv("7") + kilo + "</div>");
        assertThat(unregistered.styles())
                .containsExactly("wp-block-post-title", "wp-block-post-template", "wp-block-query");
        CoreRenders.Rendered freeform = home(off.get("a named freeform block inside"));
        assertThat(freeform.html()).isEqualTo(interactiveDiv("7") + kilo + "<p>f</p></div>");
        assertThat(freeform.styles())
                .containsExactly(
                        "wp-block-post-title", "wp-block-post-template", "wp-block-freeform", "wp-block-query");
    }

    @Test
    void aQueryClearsTheMarkOfItsKey() {
        // the outer Query is marked by a shortcode before an inner Query; an inner Query filed under the same key
        // (PHP's
        // array key of the saved id) clears the mark and writes the router configuration as it closes, before the
        // lightbox image after it writes its own; any other inner Query leaves it to the outer one, after the image's
        String image = "<!-- wp:image {\"lightbox\":{\"enabled\":true}} --><figure class=\"wp-block-image\">"
                + "<img src=\"http://e.test/x.png\" alt=\"\"/></figure><!-- /wp:image -->";
        Map<String, String> sameKey = new LinkedHashMap<>();
        sameKey.put("7", "7");
        sameKey.put("\"7\"", "7");
        sameKey.put("7.0", "7");
        sameKey.put("7.9", "7");
        sameKey.put("-0.0", "0");
        sameKey.put("true", "1");
        sameKey.put("9223372036854775808", "\"-9223372036854775808\"");
        sameKey.put("1e19", "-8446744073709551616");
        sameKey.put("\"9223372036854775807\"", "9223372036854775807");
        sameKey.put("1e400", "0");
        Map<String, String> otherKey = new LinkedHashMap<>();
        otherKey.put("\" 7\"", "7");
        otherKey.put("\"07\"", "7");
        otherKey.put("8", "7");
        otherKey.put("\"-0\"", "0");
        for (Map<String, String> cases : List.of(sameKey, otherKey)) {
            for (Map.Entry<String, String> c : cases.entrySet()) {
                String markup = query(
                        ",\"queryId\":" + c.getValue() + ",\"enhancedPagination\":true",
                        ONE,
                        SHORTCODE
                                + query(",\"queryId\":" + c.getKey() + ",\"enhancedPagination\":true", ONE, "")
                                + image);
                List<String> order =
                        List.copyOf(home(markup).interactivityConfig().keySet());
                assertThat(order)
                        .as("outer " + c.getValue() + ", inner " + c.getKey())
                        .isEqualTo(
                                cases == sameKey
                                        ? List.of("core/router", "core/image")
                                        : List.of("core/image", "core/router"));
            }
        }
    }

    @Test
    void twoRequestsKeepTheirOwnStack() throws Exception {
        // two requests meet twice inside their own enhanced Query; between the meetings the first renders a shortcode
        // inside its Query. Only the first turns its client navigation off: the second's Query, open at that moment
        // in its own request, is not marked
        String first = query(",\"queryId\":7,\"enhancedPagination\":true", ONE, STEP + SHORTCODE + STEP);
        String second = query(",\"queryId\":8,\"enhancedPagination\":true", ONE, STEP + STEP);
        steps.barrier = new CyclicBarrier(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService workers = Executors.newFixedThreadPool(2);
        CoreRenders.Rendered a;
        CoreRenders.Rendered b;
        try {
            Future<CoreRenders.Rendered> fa = workers.submit(() -> {
                start.await();
                return CoreRenders.inRequestOnThisThread(scope -> {
                    queries.set(homeMain());
                    return pipeline.doBlocks(first, context(Optional.empty()));
                });
            });
            Future<CoreRenders.Rendered> fb = workers.submit(() -> {
                start.await();
                return CoreRenders.inRequestOnThisThread(scope -> {
                    queries.set(homeMain());
                    return pipeline.doBlocks(second, context(Optional.empty()));
                });
            });
            start.countDown();
            a = fa.get(5, TimeUnit.MINUTES);
            b = fb.get(5, TimeUnit.MINUTES);
        } finally {
            workers.shutdownNow();
        }
        assertThat(a.html()).isEqualTo(interactiveDiv("7") + SHORTCODE_HTML + "</div>");
        assertThat(a.interactivityConfig()).isEqualTo(DISABLED);
        assertThat(b.html()).isEqualTo(interactiveDiv("8") + "</div>");
        assertThat(b.interactivityConfig()).isEmpty();
    }

    // ---- helpers

    /** A Query block with {@code query}, the attributes {@code more} (each led by a comma) and {@code inner}. */
    static String query(String more, String query, String inner) {
        return "<!-- wp:query {\"query\":" + query + more + "} --><div class=\"wp-block-query\">" + inner
                + "</div><!-- /wp:query -->";
    }

    private long id(String key) {
        return site.post(key).id().value();
    }

    /** {@code get_post_class('wp-block-post')} of a post of the standard format: then {@code rest}. */
    private String classes(String key, String rest) {
        return "wp-block-post post-" + id(key) + " post type-post status-publish format-standard " + rest;
    }

    /** An item holding only a post-title of {@code title}, keyed when {@code keyed}. */
    private String li(String key, String rest, String title, boolean keyed) {
        return "<li " + (keyed ? "data-wp-key=\"post-template-item-" + id(key) + "\" " : "") + "class=\""
                + classes(key, rest) + "\"><h2 class=\"wp-block-post-title\">" + title + "</h2></li>";
    }

    private MainQuery homeMain() {
        return home(List.of("kilo", "classic", "mike"), "/", Map.of());
    }

    private MainQuery home(List<String> keys, String uri, Map<String, Object> get) {
        List<PostSnapshot> found = keys.stream().map(site::post).toList();
        return new MainQuery(
                found,
                11,
                2,
                0,
                0,
                Set.of("is_home", "is_front_page"),
                Optional.empty(),
                Map.of(),
                found.stream().findFirst(),
                uri,
                get);
    }

    /** {@code markup} on the home page's first page, for a visitor. */
    private CoreRenders.Rendered home(String markup) {
        return render(markup, homeMain());
    }

    private CoreRenders.Rendered render(String markup, MainQuery main) {
        return CoreRenders.inRequest(scope -> {
            queries.set(main);
            Optional<RenderPost> global = main.globalPost().map(PostSnapshot::renderPost);
            return pipeline.doBlocks(markup, context(global));
        });
    }

    /** A visitor's front-end render context on the main site, with {@code post} as its global post. */
    private static RenderContext context(Optional<RenderPost> post) {
        return new RenderContext() {
            @Override
            public SiteId site() {
                return PostFixtures.MAIN;
            }

            @Override
            public Optional<RenderPost> post() {
                return post;
            }

            @Override
            public boolean passwordGiven(PostId id) {
                return false;
            }
        };
    }
}
