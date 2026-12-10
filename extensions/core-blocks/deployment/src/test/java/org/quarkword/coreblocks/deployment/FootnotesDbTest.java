package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocks.BlockType;
import org.quarkword.blocks.BlockTypeProvider;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.SiteId;
import org.quarkword.coreblocks.deployment.CoreRenders.Rendered;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostMeta;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.security.SystemIdentity;

/**
 * The footnotes block over posts and their {@code footnotes} meta stored on the database. The values are WordPress
 * 7.1.3's for the same meta text, with the post as the global post (the context's {@code postId}), each render in a
 * fresh process.
 */
class FootnotesDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            FootnotesDbTest.class, CoreRenders.class, Bounded.class, LoopType.class, Loop.class, LoopRenderer.class);

    private static final String BLOCK = "<!-- wp:footnotes /-->";

    private static final String ARROW = "\u21A9\uFE0E";

    /** Two footnotes: markup kses keeps, a script it drops (keeping its text) and a link it cleans. */
    private static final String NOTES = "[{\"id\":\"f1\",\"content\":\"Note <em>one</em>\"},{\"id\":\"f2\","
            + "\"content\":\"Two <script>alert(1)</script><a href=\\\"javascript:x\\\" onclick=\\\"y\\\">l</a>\"}]";

    private static final String NOTES_LIST = "<ol class=\"wp-block-footnotes\">" + item("f1", "Note <em>one</em>", 1)
            + item("f2", "Two alert(1)<a href=\"x\">l</a>", 2) + "</ol>";

    @Inject
    BlockRendering rendering;

    @Inject
    Pipeline pipeline;

    @Inject
    Posts posts;

    @Inject
    PostMeta meta;

    @Inject
    SystemIdentity system;

    @Inject
    Loop loop;

    /** A test loop: its inner blocks rendered once per item, each item's post the current one when it names one. */
    @ApplicationScoped
    public static class LoopType implements BlockTypeProvider {
        @Override
        public List<BlockType> blockTypes() {
            return List.of(BlockType.builder("qw-test/notes-loop").build());
        }
    }

    /** The context overrides of the loop's items, as a query would give them. */
    @ApplicationScoped
    public static class Loop {
        volatile List<ObjectNode> items = List.of();
    }

    @ApplicationScoped
    public static class LoopRenderer implements BlockRenderer {

        @Inject
        BlockRenders renders;

        @Inject
        Loop loop;

        @Override
        public String blockName() {
            return "qw-test/notes-loop";
        }

        @Override
        public boolean skipInnerBlocks() {
            return true;
        }

        @Override
        public String render(BlockRenderContext context) {
            BlockInstance block = context.block().orElseThrow();
            StringBuilder out = new StringBuilder();
            for (ObjectNode item : loop.items) {
                JsonNode id = item.get("postId");
                Optional<PostSnapshot> post = id != null && id.isIntegralNumber() && id.longValue() > 0
                        ? renders.scope().post(PostId.of(id.longValue()))
                        : Optional.empty();
                out.append("<li>")
                        .append(
                                post.isPresent()
                                        ? renders.withLoopPost(
                                                post.get().renderPost(), () -> renders.renderInner(block, item))
                                        : renders.renderInner(block, item))
                        .append("</li>");
            }
            return out.toString();
        }
    }

    /** A front-end request whose visitor's cookie gives the password of {@code given} only (0 for none). */
    record Visitor(SiteId site, long given) implements RenderContext {
        @Override
        public boolean passwordGiven(PostId post) {
            return post.value() == given;
        }
    }

    /** A REST render: no cookie, no password parameter, no verdicts. */
    record Rest(SiteId site) implements RenderContext {}

    static String item(String id, String content, int number) {
        return "<li id=\"" + id + "\">" + content + " <a href=\"#" + id + "-link\" aria-label=\"Jump to footnote"
                + " reference " + number + "\">" + ARROW + "</a></li>";
    }

    private PostSnapshot page(String title, String password, String status, JsonNode notes) throws Exception {
        PostChanges.Builder changes =
                PostChanges.builder().type("page").status(status).title(title).content(BLOCK);
        if (password != null) {
            changes.password(password);
        }
        PostSnapshot page = system.call(() -> posts.create(changes.build()));
        if (notes != null) {
            system.call(() -> meta.update(page.id(), "footnotes", notes));
        }
        return page;
    }

    private PostSnapshot page(String notes) throws Exception {
        return page("Notes Host", null, "publish", TextNode.valueOf(notes));
    }

    private Rendered render(String markup, PostSnapshot post) {
        return CoreRenders.doBlocks(rendering, markup, Optional.of(post.renderPost()));
    }

    private String html(String notes) throws Exception {
        return render(BLOCK, page(notes)).html();
    }

    @Test
    void basicWithKses() throws Exception {
        Rendered rendered = render(BLOCK, page(NOTES));
        assertThat(rendered.html()).isEqualTo(NOTES_LIST);
        assertThat(rendered.styles()).containsExactly("wp-block-footnotes");
        // after the paragraph that refers to them, as the editor saves them
        String paragraph =
                "<!-- wp:paragraph --><p>Text<sup data-fn=\"f1\" class=\"fn\"><a href=\"#f1\" id=\"f1-link\">"
                        + "1</a></sup></p><!-- /wp:paragraph -->";
        assertThat(render(paragraph + BLOCK, page(NOTES)).html())
                .isEqualTo("<p class=\"wp-block-paragraph\">Text<sup data-fn=\"f1\" class=\"fn\"><a href=\"#f1\""
                        + " id=\"f1-link\">1</a></sup></p>" + NOTES_LIST);
    }

    @Test
    void hostileIdAndWrapperSupports() throws Exception {
        Rendered rendered = render(
                "<!-- wp:footnotes {\"style\":{\"color\":{\"text\":\"#f00\"}},\"anchor\":\"fns\"} /-->",
                page("[{\"id\":\"\\\"><x\",\"content\":\"c\"}]"));
        assertThat(rendered.html())
                .isEqualTo("<ol style=\"color:#f00\" class=\"wp-block-footnotes has-text-color\" id=\"fns\">"
                        + item("&quot;&gt;&lt;x", "c", 1) + "</ol>");
        // an id is attribute-escaped, an entity it holds kept; the content passes post kses
        assertThat(html("[{\"id\":\"a&amp;b<\\\"'\",\"content\":\"A & B &amp; <b>b</b> <p>p</p> &copy; &nosuch;"
                        + " <img src=x onerror=y>\"}]"))
                .isEqualTo("<ol class=\"wp-block-footnotes\">"
                        + item(
                                "a&amp;b&lt;&quot;&#039;",
                                "A &amp; B &amp; <b>b</b> <p>p</p> &copy; &amp;nosuch; <img src=\"x\">",
                                1)
                        + "</ol>");
    }

    @Test
    void savedAttributesAndStoredFootnotesNeverAddMarkup() throws Exception {
        PostSnapshot page = page("[{\"id\":\"\\\" onclick=\\\"x\",\"content\":\"<script>alert(1)</script><img src=x"
                + " onerror=y><a href=\\\"javascript:alert(1)\\\">l</a>\"}]");
        String item = item("&quot; onclick=&quot;x", "alert(1)<img src=\"x\"><a href=\"alert(1)\">l</a>", 1);
        Map<String, String> cases = new LinkedHashMap<>();
        cases.put("{}", "<ol class=\"wp-block-footnotes\">");
        cases.put(
                "{\"anchor\":\"\\\"><script>\"}", "<ol class=\"wp-block-footnotes\" id=\"&quot;&gt;&lt;script&gt;\">");
        cases.put(
                "{\"className\":\"x\\\" onclick=\\\"y\"}", "<ol class=\"x&quot; onclick=&quot;y wp-block-footnotes\">");
        for (Map.Entry<String, String> c : cases.entrySet()) {
            assertThat(render("<!-- wp:footnotes " + c.getKey() + " /-->", page).html())
                    .as(c.getKey())
                    .isEqualTo(c.getValue() + item + "</ol>");
        }
    }

    @Test
    void nothingWithoutPostOrWithBadJsonOrEmpty() throws Exception {
        Rendered none = CoreRenders.doBlocks(rendering, BLOCK, Optional.empty());
        assertThat(none.html()).isEmpty();
        assertThat(none.styles()).isEmpty();
        // a page without the meta
        Rendered absent = render(BLOCK, page("Plain", null, "publish", null));
        assertThat(absent.html()).isEmpty();
        assertThat(absent.styles()).isEmpty();
        // a password post whose password was not given
        assertThat(render(
                                BLOCK,
                                page("Locked", "pw", "publish", TextNode.valueOf("[{\"id\":\"a\",\"content\":\"x\"}]")))
                        .html())
                .isEmpty();
        // not JSON, nothing after a document, a lone surrogate, nesting beyond PHP's, not a list or an object, empty
        for (String notes : List.of(
                "not json",
                "[{\"id\":\"a\",\"content\":\"x\"}] trailing",
                "[{\"id\":\"\\ud800\",\"content\":\"x\"}]",
                "[".repeat(512) + "]".repeat(512),
                "\"str\"",
                "5",
                "{}",
                "[]",
                "0",
                "",
                "null")) {
            Rendered rendered = render(BLOCK, page(notes));
            assertThat(rendered.html()).as(notes).isEmpty();
            assertThat(rendered.styles()).as(notes).isEmpty();
        }
    }

    @Test
    void objectIsIteratedByValue() throws Exception {
        assertThat(html("{\"a\":{\"id\":\"k\",\"content\":\"obj\"}}"))
                .isEqualTo("<ol class=\"wp-block-footnotes\">" + item("k", "obj", 1) + "</ol>");
        // a repeated key keeps its first place and takes the last value, as PHP decodes it
        assertThat(html("{\"x\":{\"id\":\"a\",\"content\":\"1\"},\"x\":{\"id\":\"b\",\"content\":\"2\"}}"))
                .isEqualTo("<ol class=\"wp-block-footnotes\">" + item("b", "2", 1) + "</ol>");
        assertThat(html("[{\"id\":\"a\",\"content\":\"x\",\"id\":\"b\"}]"))
                .isEqualTo("<ol class=\"wp-block-footnotes\">" + item("b", "x", 1) + "</ol>");
        // ids are not checked for repeats
        assertThat(html("[{\"id\":\"a\",\"content\":\"x\"},{\"id\":\"a\",\"content\":\"y\"}]"))
                .isEqualTo("<ol class=\"wp-block-footnotes\">" + item("a", "x", 1) + item("a", "y", 2) + "</ol>");
    }

    @Test
    void scalarIdsAndContentsAsPhpWritesThem() throws Exception {
        Map<String, String> cases = new LinkedHashMap<>();
        cases.put("{\"id\":5,\"content\":7}", item("5", "7", 1));
        cases.put("{\"id\":true,\"content\":false}", item("1", "", 1));
        cases.put("{\"id\":null,\"content\":null}", item("", "", 1));
        cases.put("{\"id\":1.5,\"content\":1.0}", item("1.5", "1", 1));
        cases.put("{\"id\":1e20,\"content\":-0.0}", item("1.0E+20", "-0", 1));
        cases.put("{\"id\":12345678901234567890,\"content\":\"big\"}", item("1.2345678901235E+19", "big", 1));
        cases.put("{\"id\":\"\",\"content\":\"\"}", item("", "", 1));
        for (Map.Entry<String, String> c : cases.entrySet()) {
            assertThat(html("[" + c.getKey() + "]"))
                    .as(c.getKey())
                    .isEqualTo("<ol class=\"wp-block-footnotes\">" + c.getValue() + "</ol>");
        }
    }

    @Test
    void entriesWordPressWarnsOnAreWrittenAsItWritesThem() throws Exception {
        // WordPress warns on each of these and reads the missing value as null; an id that is a list or an object is
        // "Array"
        assertThat(
                        html(
                                "[5, {\"id\":\"b\",\"content\":\"ok\"}, null, {\"content\":\"c\"}, {\"id\":\"d\"},"
                                        + " {\"id\":[\"x\"],\"content\":\"e\"}, {\"id\":{\"k\":1},\"content\":\"f\"}, [], [\"a\",\"b\"]]"))
                .isEqualTo("<ol class=\"wp-block-footnotes\">" + item("", "", 1) + item("b", "ok", 2) + item("", "", 3)
                        + item("", "c", 4) + item("d", "", 5) + item("Array", "e", 6) + item("Array", "f", 7)
                        + item("", "", 8) + item("", "", 9) + "</ol>");
        for (String entry : List.of("false", "1.5", "true", "{}")) {
            assertThat(html("[" + entry + "]"))
                    .as(entry)
                    .isEqualTo("<ol class=\"wp-block-footnotes\">" + item("", "", 1) + "</ol>");
        }
        assertThat(html("{\"a\":5,\"b\":{\"id\":\"k\",\"content\":\"v\"}}"))
                .isEqualTo("<ol class=\"wp-block-footnotes\">" + item("", "", 1) + item("k", "v", 2) + "</ol>");
    }

    @Test
    void entriesWordPressStopsOnAreSkipped() throws Exception {
        // WordPress stops the page with a TypeError on a text entry and on a content that is a list or an object
        assertThat(html("[\"x\", {\"id\":\"a\"}, {\"id\":\"b\",\"content\":\"ok\"}]"))
                .isEqualTo("<ol class=\"wp-block-footnotes\">" + item("a", "", 1) + item("b", "ok", 2) + "</ol>");
        assertThat(
                        html(
                                "[{\"id\":\"a\",\"content\":\"x\"},{\"id\":\"b\",\"content\":[\"x\"]},{\"id\":\"c\",\"content\":\"y\"}]"))
                .isEqualTo("<ol class=\"wp-block-footnotes\">" + item("a", "x", 1) + item("c", "y", 2) + "</ol>");
        // with no footnote left, nothing
        for (String entry : List.of(
                "\"str\"",
                "{\"id\":\"a\",\"content\":[\"x\"]}",
                "{\"id\":\"a\",\"content\":{}}",
                "{\"id\":\"a\",\"content\":[]}")) {
            Rendered rendered = render(BLOCK, page("[" + entry + "]"));
            assertThat(rendered.html()).as(entry).isEmpty();
            assertThat(rendered.styles()).as(entry).isEmpty();
        }
    }

    @Test
    void postTheViewerMayNotReadShowsNone() throws Exception {
        // WordPress reads any post's footnotes; a visitor here reads only what they may read
        PostSnapshot host = page(NOTES);
        PostSnapshot draft = page("Draft", null, "draft", TextNode.valueOf("[{\"id\":\"a\",\"content\":\"secret\"}]"));
        PostSnapshot privatePage =
                page("Private", null, "private", TextNode.valueOf("[{\"id\":\"a\",\"content\":\"secret\"}]"));
        loop.items = List.of(item(host), item(draft), item(privatePage));
        assertThat(loopRender(new Visitor(host.site(), 0))).isEqualTo("<li>" + NOTES_LIST + "</li><li></li><li></li>");
    }

    @Test
    void metaStoredAsAListIsNoText() throws Exception {
        // a footnotes meta stored as a list, not as JSON text, is no text and so no footnotes
        PostSnapshot stored = page("Stored", null, "publish", null);
        ObjectNode entry = JsonNodeFactory.instance.objectNode().put("id", "a").put("content", "x");
        system.call(() -> meta.update(
                stored.id(), "footnotes", JsonNodeFactory.instance.arrayNode().add(entry)));
        assertThat(render(BLOCK, stored).html()).isEmpty();
    }

    private static ObjectNode item(PostSnapshot post) {
        return JsonNodeFactory.instance
                .objectNode()
                .put("postId", post.id().value())
                .put("postType", post.type());
    }

    private String loopRender(RenderContext context) {
        return CoreRenders.inRequest(scope -> pipeline.doBlocks(
                        "<!-- wp:qw-test/notes-loop --><!-- wp:footnotes /--><!-- /wp:qw-test/notes-loop -->", context))
                .html();
    }

    @Test
    void protectedPostInALoopShowsItsFootnotesOnlyWithItsPassword() throws Exception {
        PostSnapshot host = page(NOTES);
        PostSnapshot locked = page("Notes Locked", "pw", "publish", TextNode.valueOf(NOTES));
        loop.items = List.of(item(host), item(locked));
        SiteId site = host.site();
        // the visitor gave neither password: the host's footnotes only
        assertThat(loopRender(new Visitor(site, 0))).isEqualTo("<li>" + NOTES_LIST + "</li><li></li>");
        // the visitor's cookie gives the locked page's password: both
        assertThat(loopRender(new Visitor(site, locked.id().value())))
                .isEqualTo("<li>" + NOTES_LIST + "</li><li>" + NOTES_LIST + "</li>");
        // the verdict is the post's own: another post's password does not unlock it
        assertThat(loopRender(new Visitor(site, host.id().value()))).isEqualTo("<li>" + NOTES_LIST + "</li><li></li>");
        // a REST render has no verdicts
        assertThat(loopRender(new Rest(site))).isEqualTo("<li>" + NOTES_LIST + "</li><li></li>");
    }

    @Test
    void contextPostIdMustBeAnIntegerOrDigitText() throws Exception {
        PostSnapshot host = page(NOTES);
        long id = host.id().value();
        // an integer above 0 or a text of digits names the post; WordPress also reads " <id>", <id>.7 and -<id> as it
        loop.items = List.of(
                JsonNodeFactory.instance.objectNode().put("postId", id),
                JsonNodeFactory.instance.objectNode().put("postId", Long.toString(id)),
                JsonNodeFactory.instance.objectNode().put("postId", "0" + id),
                JsonNodeFactory.instance.objectNode().put("postId", " " + id),
                JsonNodeFactory.instance.objectNode().put("postId", id + 0.7),
                JsonNodeFactory.instance.objectNode().put("postId", -id),
                JsonNodeFactory.instance.objectNode().put("postId", "-" + id),
                JsonNodeFactory.instance.objectNode().put("postId", id + "abc"),
                JsonNodeFactory.instance.objectNode().put("postId", 0),
                JsonNodeFactory.instance.objectNode().put("postId", true),
                JsonNodeFactory.instance.objectNode().putNull("postId"));
        assertThat(loopRender(new Visitor(host.site(), 0)))
                .isEqualTo(("<li>" + NOTES_LIST + "</li>").repeat(3) + "<li></li>".repeat(8));
    }

    @Test
    void negativeContextIdNeverBypassesThePassword() throws Exception {
        // WordPress checks the password of post -<id> (none) and reads the meta of <id>, so it shows a protected
        // post's footnotes without its password
        PostSnapshot locked = page("Notes Locked", "pw", "publish", TextNode.valueOf(NOTES));
        long id = locked.id().value();
        loop.items = List.of(
                JsonNodeFactory.instance.objectNode().put("postId", -id),
                JsonNodeFactory.instance.objectNode().put("postId", "-" + id),
                JsonNodeFactory.instance.objectNode().put("postId", Long.toString(id)));
        assertThat(loopRender(new Visitor(locked.site(), 0))).isEqualTo("<li></li>".repeat(3));
        assertThat(loopRender(new Visitor(locked.site(), id)))
                .isEqualTo("<li></li><li></li><li>" + NOTES_LIST + "</li>");
    }
}
