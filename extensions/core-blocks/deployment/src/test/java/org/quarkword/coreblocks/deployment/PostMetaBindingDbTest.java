package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.coreblocks.deployment.BindingRequests.PUB;
import static org.quarkword.coreblocks.deployment.BindingRequests.PUB_OUT;
import static org.quarkword.coreblocks.deployment.BindingRequests.metaKey;
import static org.quarkword.coreblocks.deployment.BindingRequests.p;
import static org.quarkword.coreblocks.deployment.BindingRequests.paragraph;
import static org.quarkword.coreblocks.deployment.BindingRequests.postData;

import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.DoubleNode;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.TextNode;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.MetaKeyDefinition;
import org.quarkword.posts.MetaKeyProvider;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.PostTypes;

/**
 * The {@code core/post-meta} binding source on both databases, against WordPress 7.1.3's output for the same markup
 * and meta: only keys registered for REST and not protected print, the first stored value raw (escaped by the
 * replacement), a registered default when nothing is stored, and the saved value for everything else.
 */
class PostMetaBindingDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            PostMetaBindingDbTest.class,
            BindingRequests.class,
            BindingRequests.MetaKeys.class,
            BindingRequests.PidFilter.class,
            PostMetaBindingDbTest.IntegerKey.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class);

    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;

    @Inject
    PostFixtures fixtures;

    @Inject
    BindingRequests requests;

    @Inject
    LinkBuilder links;

    /** The key {@code "1"}, a PHP integer, registered for every type and shown in REST, as the php runs register it. */
    @ApplicationScoped
    public static class IntegerKey implements MetaKeyProvider {
        @Override
        public List<MetaKeyDefinition> metaKeys(PostTypes types) {
            return List.of(MetaKeyDefinition.builder("1")
                    .type("string")
                    .single()
                    .showInRest()
                    .build());
        }
    }

    @AfterEach
    void cleanUp() throws Exception {
        fixtures.cleanUp();
    }

    /** A published post holding the php runs' meta: {@code pub}, {@code hidden}, {@code _prot}, and so on. */
    static PostSnapshot metaPost(PostFixtures fixtures, String status) throws Exception {
        PostSnapshot post = fixtures.create(PostFixtures.post("Meta post", "").status(status));
        fixtures.meta(post, "pub", TextNode.valueOf(PUB));
        fixtures.meta(post, "hidden", TextNode.valueOf("Hidden"));
        fixtures.meta(post, "_prot", TextNode.valueOf("Protected"));
        fixtures.meta(post, "pageonly", TextNode.valueOf("Page only"));
        fixtures.meta(post, "every", TextNode.valueOf("Every"));
        fixtures.meta(post, "unreg", TextNode.valueOf("Unregistered"));
        fixtures.meta(post, "url", TextNode.valueOf("javascript:alert(1)"));
        return post;
    }

    @Test
    void onlyRegisteredPublicKeysPrint() throws Exception {
        PostSnapshot post = metaPost(fixtures, "publish");
        StringBuilder markup = new StringBuilder();
        for (String key : new String[] {"pub", "hidden", "_prot", "pageonly", "every", "unreg", "nosuch", "url"}) {
            markup.append(paragraph(metaKey(key), "Saved " + key));
        }
        markup.append(paragraph("{\"source\":\"core/post-meta\",\"args\":[]}", "Saved noargs"));
        assertThat(requests.render(markup.toString(), Optional.of(post)))
                .isEqualTo(p(PUB_OUT)
                        + p("Saved hidden")
                        + p("Saved _prot")
                        + p("Saved pageonly")
                        + p("Every")
                        + p("Saved unreg")
                        + p("Saved nosuch")
                        + p("javascript:alert(1)")
                        + p("Saved noargs"));
    }

    @Test
    void nothingStoredGivesTheDefaultOrEmpty() throws Exception {
        PostSnapshot bare = fixtures.create(PostFixtures.post("Bare", ""));
        assertThat(requests.render(
                        paragraph(metaKey("pub"), "Saved")
                                + paragraph(metaKey("dflt"), "Saved")
                                + paragraph(metaKey("evdflt"), "Saved")
                                + paragraph(metaKey("intdflt"), "Saved")
                                + paragraph(metaKey("multidflt"), "Saved"),
                        Optional.of(bare)))
                .isEqualTo(p("") + p("Def") + p("EvDef") + p("7") + p("MD"));
    }

    @Test
    void theFirstOfSeveralValuesAndStoredScalarsAsText() throws Exception {
        PostSnapshot multi = fixtures.create(PostFixtures.post("Multi", ""));
        fixtures.meta(multi, "multi", TextNode.valueOf("first"), TextNode.valueOf("second"));
        assertThat(requests.render(paragraph(metaKey("multi"), "Saved"), Optional.of(multi)))
                .isEqualTo(p("first"));
        // an integer, a float, false and true as add_post_meta stores them: as their PHP text
        PostSnapshot shapes = fixtures.create(PostFixtures.post("Shapes", ""));
        fixtures.meta(shapes, "pub", IntNode.valueOf(5));
        fixtures.meta(shapes, "url", DoubleNode.valueOf(1.5));
        fixtures.meta(shapes, "every", BooleanNode.FALSE);
        fixtures.meta(shapes, "dflt", BooleanNode.TRUE);
        assertThat(requests.render(
                        paragraph(metaKey("pub"), "Saved") + paragraph(metaKey("url"), "Saved")
                                + paragraph(metaKey("every"), "Saved") + paragraph(metaKey("dflt"), "Saved")
                                + "<!-- wp:button {\"metadata\":{\"bindings\":{\"linkTarget\":" + metaKey("every")
                                + "}}} --><div class=\"wp-block-button\"><a class=\"wp-block-button__link"
                                + " wp-element-button\" href=\"http://example.org/old\" target=\"_self\" rel=\"old\">"
                                + "Old</a></div><!-- /wp:button -->",
                        Optional.of(shapes)))
                .isEqualTo(p("5") + p("1.5") + p("") + p("1") + "<div class=\"wp-block-button\"><a"
                        + " class=\"wp-block-button__link wp-element-button\" href=\"http://example.org/old\""
                        + " target=\"\" rel=\"old\">Old</a></div>");
    }

    @Test
    void aStoredListKeepsTheSavedValue() throws Exception {
        // WordPress fails the page on a list it cannot write (blocks-render D52): the saved value stays
        PostSnapshot post = fixtures.create(PostFixtures.post("Array", ""));
        fixtures.meta(post, "arr", JSON.arrayNode().add("a").add("b"));
        fixtures.meta(post, "every", TextNode.valueOf("Every"));
        assertThat(requests.render(
                        paragraph(metaKey("arr"), "Saved") + paragraph(metaKey("every"), "Saved"), Optional.of(post)))
                .isEqualTo(p("Saved") + p("Every"));
    }

    @Test
    void theKeyMustBeRegisteredForTheContextsType() throws Exception {
        PostSnapshot page = fixtures.create(PostFixtures.page("Page", ""));
        fixtures.meta(page, "pageonly", TextNode.valueOf("Page only"));
        fixtures.meta(page, "pub", TextNode.valueOf("Pub on a page"));
        assertThat(requests.render(
                        paragraph(metaKey("pageonly"), "Saved") + paragraph(metaKey("pub"), "Saved"),
                        Optional.of(page)))
                .isEqualTo(p("Page only") + p("Saved"));
        // without a postType in the context only the keys of every type count, with no warning
        PostSnapshot post = metaPost(fixtures, "publish");
        assertThat(requests.render(
                        paragraph(metaKey("pub"), ",\"qwType\":null", "Saved")
                                + paragraph(metaKey("every"), ",\"qwType\":null", "Saved"),
                        Optional.of(post)))
                .isEqualTo(p("Saved") + p("Every"));
    }

    @Test
    void urlsAndDatesFromMeta() throws Exception {
        PostSnapshot post = metaPost(fixtures, "publish");
        fixtures.meta(post, "every", TextNode.valueOf("https://e.com/i.png"));
        String image =
                "<!-- wp:image {\"id\":7,\"sizeSlug\":\"full\",\"metadata\":{\"bindings\":{\"url\":%s}}} --><figure"
                        + " class=\"wp-block-image size-full\"><img src=\"http://example.org/old.png\" alt=\"Old alt\""
                        + " class=\"wp-image-7\" title=\"Old title\"/><figcaption class=\"wp-element-caption\">Old cap"
                        + "</figcaption></figure><!-- /wp:image -->";
        String button = "<!-- wp:button {\"metadata\":{\"bindings\":{\"url\":" + metaKey("url") + "}}} --><div"
                + " class=\"wp-block-button\"><a class=\"wp-block-button__link wp-element-button\""
                + " href=\"http://example.org/old\" target=\"_self\" rel=\"old\">Old</a></div><!-- /wp:button -->";
        String figure =
                "<figure class=\"wp-block-image size-full\"><img src=\"%s\" alt=\"Old alt\" class=\"wp-image-7\""
                        + " title=\"Old title\"/><figcaption class=\"wp-element-caption\">Old cap</figcaption></figure>";
        // a stored javascript: URL is refused in src and href, and the saved one stays
        assertThat(requests.render(
                        image.formatted(metaKey("url")) + button + image.formatted(metaKey("every")),
                        Optional.of(post)))
                .isEqualTo(figure.formatted("http://example.org/old.png") + "<div class=\"wp-block-button\"><a"
                        + " class=\"wp-block-button__link wp-element-button\" href=\"http://example.org/old\""
                        + " target=\"_self\" rel=\"old\">Old</a></div>" + figure.formatted("https://e.com/i.png"));
        // a post date's datetime bound to meta
        fixtures.meta(post, "every", TextNode.valueOf("2001-02-03T04:05:06+00:00"));
        assertThat(requests.render(
                        "<!-- wp:post-date {\"metadata\":{\"bindings\":{\"datetime\":" + metaKey("every")
                                + "}}} --><!-- /wp:post-date -->",
                        Optional.of(post)))
                .isEqualTo("<div class=\"wp-block-post-date\"><time datetime=\"2001-02-03T04:05:06+00:00\">February 3,"
                        + " 2001</time></div>");
    }

    @Test
    void aNavigationLinkReadsTheGlobalPostsMeta() throws Exception {
        // post meta reads the context, not the link's id
        PostSnapshot global = metaPost(fixtures, "publish");
        fixtures.meta(global, "every", TextNode.valueOf("https://e.com/from-meta"));
        PostSnapshot other = fixtures.create(PostFixtures.page("Other", ""));
        fixtures.meta(other, "every", TextNode.valueOf("https://e.com/other"));
        assertThat(requests.render(
                        "<!-- wp:navigation-link {\"label\":\"M\",\"id\":"
                                + other.id().value()
                                + ",\"url\":\"http://old/m\",\"kind\":\"custom\",\"metadata\":{\"bindings\":{\"url\":"
                                + metaKey("every") + "}}} --><!-- /wp:navigation-link -->",
                        Optional.of(global)))
                .isEqualTo("<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a"
                        + " class=\"wp-block-navigation-item__content\"  href=\"https://e.com/from-meta\"><span"
                        + " class=\"wp-block-navigation-item__label\">M</span></a></li>");
    }

    @Test
    void aPostIdNamingNoPostReadsAMissingPost() throws Exception {
        PostSnapshot global = metaPost(fixtures, "publish");
        String three = paragraph(metaKey("pub"), ",\"qwPid\":999999", "Saved")
                + paragraph(postData("date"), ",\"qwPid\":999999", "Saved")
                + paragraph(postData("link"), ",\"qwPid\":999999", "Saved");
        // with a public global post the checks pass and the missing post's values are empty
        assertThat(requests.render(three, Optional.of(global))).isEqualTo(p("") + p("") + p("Saved"));
        // without a global post they fail
        assertThat(requests.render(three, Optional.empty()))
                .isEqualTo(p("Saved").repeat(3));
        // a draft the visitor may not read is refused as usual
        PostSnapshot draft = metaPost(fixtures, "draft");
        long id = draft.id().value();
        assertThat(requests.render(
                        paragraph(metaKey("pub"), ",\"qwPid\":" + id, "Saved")
                                + paragraph(postData("date"), ",\"qwPid\":" + id, "Saved"),
                        Optional.of(global)))
                .isEqualTo(p("Saved") + p("Saved"));
        // the key checks still apply; only a default registered for every type reaches the missing post
        StringBuilder keys = new StringBuilder();
        for (String key : new String[] {
            "pub", "dflt", "evdflt", "intdflt", "multidflt", "hidden", "_prot", "unreg", "pageonly", "every"
        }) {
            keys.append(paragraph(metaKey(key), ",\"qwPid\":999999", "Saved " + key));
        }
        for (String field : new String[] {"date", "modified", "link", "title"}) {
            keys.append(paragraph(postData(field), ",\"qwPid\":999999", "Saved pd " + field));
        }
        assertThat(requests.render(keys.toString(), Optional.of(global)))
                .isEqualTo(p("")
                        + p("")
                        + p("EvDef")
                        + p("")
                        + p("")
                        + p("Saved hidden")
                        + p("Saved _prot")
                        + p("Saved unreg")
                        + p("Saved pageonly")
                        + p("")
                        + p("")
                        + p("")
                        + p("Saved pd link")
                        + p("Saved pd title"));
    }

    @Test
    void anIntegerKeyIsLookedUpByItsNumberAsWordPressLooksItUp() throws Exception {
        PostSnapshot post = metaPost(fixtures, "publish");
        fixtures.meta(post, "1", TextNode.valueOf("One"));
        String link = CoreRenders.inRequest(scope -> links.post(post)).html();
        // WordPress merges the type's keys and every type's, numbering the integer keys: "1" alone takes 0, so "1",
        // 1 and true find no registration and keep the saved value; post data's field true and 1 keep it too
        assertThat(requests.render(
                        paragraph("{\"source\":\"core/post-data\",\"args\":{\"field\":true}}", "Saved field true")
                                + paragraph(
                                        "{\"source\":\"core/post-data\",\"args\":{\"field\":\"\",\"key\":true}}",
                                        "Saved key true")
                                + paragraph("{\"source\":\"core/post-data\",\"args\":{\"field\":1}}", "Saved field 1")
                                + paragraph(BindingRequests.meta("true"), "Saved meta true")
                                + paragraph(BindingRequests.meta("1"), "Saved meta 1")
                                + paragraph(metaKey("1"), "Saved meta \"1\"")
                                + paragraph(metaKey("every"), "Saved meta every")
                                + paragraph(postData("link"), "Saved link"),
                        Optional.of(post)))
                .isEqualTo(p("Saved field true")
                        + p("Saved key true")
                        + p("Saved field 1")
                        + p("Saved meta true")
                        + p("Saved meta 1")
                        + p("Saved meta \"1\"")
                        + p("Every")
                        + p(link));
        // without a postType WordPress merges every type's keys twice, so "1" takes 0 and 1 and finds itself
        assertThat(requests.render(
                        paragraph(metaKey("1"), ",\"qwType\":null", "Saved notype \"1\"")
                                + paragraph(BindingRequests.meta("1"), ",\"qwType\":null", "Saved notype 1")
                                + paragraph(metaKey("every"), ",\"qwType\":null", "Saved notype every")
                                + paragraph(metaKey("1"), "Saved typed \"1\""),
                        Optional.of(post)))
                .isEqualTo(p("One") + p("One") + p("Every") + p("Saved typed \"1\""));
    }

    @Test
    void aNegativeIdReadsThePostWithThePositiveId() throws Exception {
        PostSnapshot m = metaPost(fixtures, "publish");
        PostSnapshot other = fixtures.create(PostFixtures.post("Other", ""));
        fixtures.meta(other, "every", TextNode.valueOf("Other every"));
        long id = m.id().value();
        StringBuilder markup = new StringBuilder();
        for (String pid :
                List.of("\" -" + id + "\"", "\"-" + id + ".5\"", "\"-" + id + "e0\"", "\"-0.5\"", "\"0.5\"")) {
            markup.append(paragraph(metaKey("every"), ",\"qwPid\":" + pid, "Saved every"))
                    .append(paragraph(metaKey("evdflt"), ",\"qwPid\":" + pid, "Saved evdflt"));
        }
        // WordPress: absint of each text, then that post's meta; an absint of 0 reads as false
        assertThat(requests.render(markup.toString(), Optional.of(other)))
                .isEqualTo((p("Every") + p("EvDef")).repeat(3) + p("").repeat(4));
    }

    @Test
    void anIdThatIsNoNumberReadsAsFalse() throws Exception {
        PostSnapshot other = fixtures.create(PostFixtures.post("Other", ""));
        fixtures.meta(other, "every", TextNode.valueOf("Other every"));
        StringBuilder markup = new StringBuilder();
        StringBuilder expected = new StringBuilder();
        for (String pid : List.of("\"abc\"", "true", "\"0.5\"", "\"-0.5\"", "999999", "\"999999\"")) {
            markup.append(paragraph(metaKey("every"), ",\"qwPid\":" + pid, "Saved every"))
                    .append(paragraph(metaKey("evdflt"), ",\"qwPid\":" + pid, "Saved evdflt"))
                    .append("<!-- wp:button {\"metadata\":{\"bindings\":{\"linkTarget\":" + metaKey("every")
                            + "}},\"qwPid\":" + pid + "} --><div class=\"wp-block-button\"><a"
                            + " class=\"wp-block-button__link wp-element-button\" href=\"http://example.org/old\""
                            + " target=\"_self\" rel=\"old\">Old</a></div><!-- /wp:button -->");
            // WordPress: get_post_meta answers false for an id that is no number or whose absint is 0, which empties
            // the paragraph and removes the attribute; a missing post's id reads "", or the default
            boolean number = pid.contains("999999");
            expected.append(p(""))
                    .append(p(number ? "EvDef" : ""))
                    .append("<div class=\"wp-block-button\"><a class=\"wp-block-button__link wp-element-button\""
                            + " href=\"http://example.org/old\" " + (number ? "target=\"\" " : " ")
                            + "rel=\"old\">Old</a></div>");
        }
        assertThat(requests.render(markup.toString(), Optional.of(other))).isEqualTo(expected.toString());
    }

    @Test
    void extremeIdsReadAsWordPressReadsThem() throws Exception {
        PostSnapshot other = fixtures.create(PostFixtures.post("Other", ""));
        fixtures.meta(other, "every", TextNode.valueOf("Other every"));
        StringBuilder markup = new StringBuilder();
        StringBuilder expected = new StringBuilder();
        for (String pid : List.of(
                "\"-9223372036854775808\"", "\"-1e30\"", "-1e30", "\"0.0\"", "\"-0\"", "1.8446744073709552E19")) {
            markup.append(paragraph(metaKey("every"), ",\"qwPid\":" + pid, "Saved every"))
                    .append(paragraph(metaKey("evdflt"), ",\"qwPid\":" + pid, "Saved evdflt"))
                    .append("<!-- wp:button {\"metadata\":{\"bindings\":{\"linkTarget\":" + metaKey("every")
                            + "}},\"qwPid\":" + pid + "} --><div class=\"wp-block-button\"><a"
                            + " class=\"wp-block-button__link wp-element-button\" href=\"http://example.org/old\""
                            + " target=\"_self\" rel=\"old\">Old</a></div><!-- /wp:button -->");
            // WordPress: the lowest integer and -1e30 read as a missing post ("", the default, target=""); "0.0",
            // "-0" and 2^64 (whose (int) is 0) read as false
            boolean missing = pid.contains("-9223372036854775808") || pid.contains("1e30");
            expected.append(p(""))
                    .append(p(missing ? "EvDef" : ""))
                    .append("<div class=\"wp-block-button\"><a class=\"wp-block-button__link wp-element-button\""
                            + " href=\"http://example.org/old\" " + (missing ? "target=\"\" " : " ")
                            + "rel=\"old\">Old</a></div>");
        }
        assertThat(requests.render(markup.toString(), Optional.of(other))).isEqualTo(expected.toString());
    }
}
