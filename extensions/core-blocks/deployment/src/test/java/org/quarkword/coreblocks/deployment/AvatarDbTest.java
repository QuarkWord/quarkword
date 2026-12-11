package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.core.UserId;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.persistence.Options;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.SystemIdentity;
import org.quarkword.security.UserProfile;

/**
 * {@code core/avatar} and WordPress's {@code get_avatar} markup on both databases, with the values WordPress 7.1.3 gives
 * for the same users and attributes (ids and links are this test's own). Outside a loop of the main query every
 * avatar is lazy; inside it the first three media of the request are not.
 */
class AvatarDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            AvatarDbTest.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class,
            FootnotesDbTest.LoopType.class,
            FootnotesDbTest.Loop.class,
            FootnotesDbTest.LoopRenderer.class);

    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;

    /** The Gravatar address of {@code " Bob.Writer@Example.COM "}, as WordPress hashed it. */
    static final String BOB =
            "https://secure.gravatar.com/avatar/" + "a76c76ed8af8f08d093fa95f70b7f350a18cb919d4c4b3d486840aa374008f3a";

    /** The Gravatar address of {@code alice@wp.test}. */
    static final String ALICE =
            "https://secure.gravatar.com/avatar/" + "4aa5bad14de68c891061cb6100ccda46ae3702f0e478523adc58d88638158317";

    /** The address of a user without a hashed address. */
    static final String NONE = "https://secure.gravatar.com/avatar/";

    static final String BOB_ALT = "Bob Writer &amp; &quot;Co&quot; Avatar";

    static final String LAZY = " loading='lazy' decoding='async'/>";

    /** WordPress's avatar block for the main post outside a loop (the defaults, size 96). */
    static final String DEFAULT = "<div class=\"wp-block-avatar\"><img alt='" + BOB_ALT + "' src='" + BOB
            + "?s=96&#038;d=mm&#038;r=g' srcset='" + BOB + "?s=192&#038;d=mm&#038;r=g 2x' class='avatar avatar-96 photo"
            + " wp-block-avatar__image' height='96' width='96' loading='lazy' decoding='async'/></div>";

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    BlockRendering rendering;

    @Inject
    LinkBuilder links;

    @Inject
    Options options;

    @Inject
    SiteScope sites;

    @Inject
    SystemIdentity system;

    @Inject
    FootnotesDbTest.Loop loop;

    UserProfile bob;

    UserProfile alice;

    UserProfile noemail;

    PostSnapshot main;

    @BeforeEach
    void users() throws Exception {
        bob = fixtures.user("Bob <b>Writer</b> & \"Co\"", Optional.of(" Bob.Writer@Example.COM "));
        alice = fixtures.user("Alice Admin", Optional.of("alice@wp.test"));
        noemail = fixtures.user("noemail", Optional.empty());
        fixtures.member(PostFixtures.MAIN, bob.id(), "author");
        main = fixtures.create(PostFixtures.post("Main", "<p>Body.</p>").author(bob.id()));
    }

    @AfterEach
    void cleanUp() throws Exception {
        loop.items = List.of();
        fixtures.cleanUp();
        option("show_avatars", TextNode.valueOf("1"));
        option("avatar_default", TextNode.valueOf("mystery"));
        option("avatar_rating", TextNode.valueOf("G"));
    }

    @Test
    void defaultInPostContext() throws Exception {
        assertThat(bob.displayName()).isEqualTo("Bob Writer &amp; \"Co\"");
        assertThat(on(main, "<!-- wp:avatar /-->")).isEqualTo(DEFAULT);
    }

    @Test
    void borderAndBlankLink() throws Exception {
        assertThat(
                        on(
                                main,
                                "<!-- wp:avatar {\"size\":40,\"isLink\":true,\"linkTarget\":\"_blank\",\"borderColor\":\"contrast\","
                                        + "\"style\":{\"border\":{\"radius\":\"50%\",\"width\":\"2px\",\"color\":\"#f00\"}}} /-->"))
                .isEqualTo("<div class=\"wp-block-avatar\"><a href=\"" + authorLink(bob) + "\" target=\"_blank\""
                        + " aria-label=\"(Bob Writer &amp; &quot;Co&quot; author archive, opens in a new tab)\""
                        + " class=\"wp-block-avatar__link\"><img alt='" + BOB_ALT + "' src='" + BOB
                        + "?s=40&#038;d=mm&#038;r=g' srcset='" + BOB + "?s=80&#038;d=mm&#038;r=g 2x' class='avatar"
                        + " avatar-40 photo wp-block-avatar__image has-border-color has-contrast-border-color'"
                        + " height='40' width='40'  style=\"border-radius:50%;border-width:2px;\" loading='lazy'"
                        + " decoding='async'/></a></div>");
    }

    @Test
    void borderStylesFollowTheStyleEngine() throws Exception {
        // a custom colour and style; the preset wins over a custom colour but keeps the sides
        assertThat(on(main, "<!-- wp:avatar {\"style\":{\"border\":{\"color\":\"#f00\",\"style\":\"dashed\"}}} /-->"))
                .contains("class='avatar avatar-96 photo wp-block-avatar__image has-border-color' height='96'"
                        + " width='96'  style=\"border-color:#f00;border-style:dashed;\"" + LAZY);
        assertThat(on(
                        main,
                        "<!-- wp:avatar {\"borderColor\":\"contrast\",\"style\":{\"border\":{\"top\":{\"color\":"
                                + "\"red\",\"width\":\"1px\"},\"color\":\"#00f\"}}} /-->"))
                .contains("has-border-color has-contrast-border-color' height='96' width='96'"
                        + "  style=\"border-top-color:red;border-top-width:1px;\"" + LAZY);
        // each side as WordPress rebuilds it: colour, style, width, whatever the saved order
        assertThat(on(
                        main,
                        "<!-- wp:avatar {\"style\":{\"border\":{\"left\":{\"width\":\"1px\",\"style\":\"dashed\","
                                + "\"color\":\"var:preset|color|z\"}}}} /-->"))
                .contains("  style=\"border-left-color:var(--wp--preset--color--z);border-left-style:dashed;"
                        + "border-left-width:1px;\"" + LAZY);
        assertThat(on(
                        main,
                        "<!-- wp:avatar {\"style\":{\"border\":{\"bottom\":{\"width\":\"2px\",\"style\":\"solid\","
                                + "\"color\":\"#0f0\"},\"width\":\"3px\",\"radius\":\"4px\"}}} /-->"))
                .contains("  style=\"border-radius:4px;border-width:3px;border-bottom-color:#0f0;border-bottom-style:"
                        + "solid;border-bottom-width:2px;\"" + LAZY);
        // an empty preset still replaces the custom colour
        assertThat(on(main, "<!-- wp:avatar {\"borderColor\":\"\",\"style\":{\"border\":{\"color\":\"#00f\"}}} /-->"))
                .contains("wp-block-avatar__image has-border-color' height='96' width='96'" + LAZY);
        // a quote is escaped in the style attribute; a value safecss refuses leaves no declaration
        assertThat(on(main, "<!-- wp:avatar {\"style\":{\"border\":{\"color\":\"red\\\"x\"}}} /-->"))
                .contains(" style=\"border-color:red&quot;x;\"" + LAZY);
        assertThat(on(main, "<!-- wp:avatar {\"style\":{\"border\":{\"radius\":\"1px\\\" onload=\\\"x\"}}} /-->"))
                .contains("wp-block-avatar__image' height='96' width='96'" + LAZY);
        // a border that is not an object, and a NUL inside a colour, which safecss drops
        assertThat(on(main, "<!-- wp:avatar {\"style\":{\"border\":\"x\"}} /-->"))
                .isEqualTo(DEFAULT);
        assertThat(on(main, "<!-- wp:avatar {\"style\":{\"border\":{\"color\":\"r\\u0000ed\"}}} /-->"))
                .contains(" style=\"border-color:red;\"" + LAZY);
    }

    @Test
    void selfLinkHasTwoSpacesBeforeClass() throws Exception {
        String link = authorLink(bob);
        assertThat(on(main, "<!-- wp:avatar {\"isLink\":true} /-->"))
                .startsWith("<div class=\"wp-block-avatar\"><a href=\"" + link + "\" target=\"_self\"  class=\""
                        + "wp-block-avatar__link\"><img alt='" + BOB_ALT + "'")
                .endsWith(LAZY + "</a></div>");
        // only _blank exactly gets the label; a target breaking out of the attribute is escaped
        assertThat(on(main, "<!-- wp:avatar {\"isLink\":true,\"linkTarget\":\"_BLANK\"} /-->"))
                .contains("target=\"_BLANK\"  class=");
        assertThat(on(main, "<!-- wp:avatar {\"isLink\":true,\"linkTarget\":\"_top\\\"x\"} /-->"))
                .contains("target=\"_top&quot;x\"  class=");
        assertThat(on(main, "<!-- wp:avatar {\"isLink\":true,\"linkTarget\":\"\"} /-->"))
                .contains("target=\"\"  class=");
        // PHP's truth of isLink: "false" links, "0" does not
        assertThat(on(main, "<!-- wp:avatar {\"isLink\":\"false\"} /-->")).contains("<a href=");
        assertThat(on(main, "<!-- wp:avatar {\"isLink\":\"0\"} /-->")).isEqualTo(DEFAULT);
    }

    @Test
    void userIdAttribute() throws Exception {
        assertThat(on(main, "<!-- wp:avatar {\"userId\":" + alice.id().value() + "} /-->"))
                .isEqualTo("<div class=\"wp-block-avatar\"><img alt='Alice Admin Avatar' src='" + ALICE
                        + "?s=96&#038;d=mm&#038;r=g' srcset='" + ALICE + "?s=192&#038;d=mm&#038;r=g 2x' class='avatar"
                        + " avatar-96 photo wp-block-avatar__image' height='96' width='96'" + LAZY + "</div>");
        // as digit text too
        assertThat(on(main, "<!-- wp:avatar {\"userId\":\"" + alice.id().value() + "\"} /-->"))
                .contains("alt='Alice Admin Avatar'");
        // an id no user has: the default image, an empty name, and a link to that id's posts
        String missing = "<img alt=' Avatar' src='" + NONE + "?s=96&#038;d=mm&#038;r=g' srcset='" + NONE
                + "?s=192&#038;d=mm&#038;r=g 2x' class='avatar avatar-96 photo avatar-default wp-block-avatar__image'"
                + " height='96' width='96'" + LAZY;
        assertThat(on(main, "<!-- wp:avatar {\"userId\":999999999} /-->"))
                .isEqualTo("<div class=\"wp-block-avatar\">" + missing + "</div>");
        assertThat(on(main, "<!-- wp:avatar {\"userId\":999999999,\"isLink\":true,\"linkTarget\":\"_blank\"} /-->"))
                .isEqualTo("<div class=\"wp-block-avatar\"><a href=\"" + authorLink(UserId.of(999999999))
                        + "\" target=\"_blank\" aria-label=\"( author archive, opens in a new tab)\" class=\""
                        + "wp-block-avatar__link\">" + missing + "</a></div>");
        assertThat(on(main, "<!-- wp:avatar {\"userId\":9223372036854775807} /-->"))
                .contains("alt=' Avatar'");
        // an id PHP reads as empty writes nothing
        for (String empty : List.of("0", "\"0\"", "0.0")) {
            assertThat(on(main, "<!-- wp:avatar {\"userId\":" + empty + "} /-->"))
                    .as("userId %s", empty)
                    .isEmpty();
        }
    }

    @Test
    void junkUserIdCountsAsAbsent() throws Exception {
        // WordPress shows user 5, user 1 or no user for these; here they count as absent, so the author shows
        for (String junk : List.of("-5", "1.5", "1.0", "\"00\"", "\" 1\"", "\"1e0\"", "\"-0\"", "1e30")) {
            assertThat(on(main, "<!-- wp:avatar {\"userId\":" + junk + "} /-->"))
                    .as("userId %s", junk)
                    .isEqualTo(DEFAULT);
        }
        // a value the type's schema refuses is dropped, as in WordPress
        for (String refused : List.of("\"2abc\"", "\"\"", "true", "null", "[1]", "{}")) {
            assertThat(on(main, "<!-- wp:avatar {\"userId\":" + refused + "} /-->"))
                    .as("userId %s", refused)
                    .isEqualTo(DEFAULT);
        }
    }

    @Test
    void showAvatarsOff() throws Exception {
        option("show_avatars", TextNode.valueOf("0"));
        assertThat(on(main, "<!-- wp:avatar /-->")).isEqualTo("<div class=\"wp-block-avatar\"></div>");
        option("show_avatars", TextNode.valueOf(""));
        assertThat(on(main, "<!-- wp:avatar {\"isLink\":true,\"linkTarget\":\"_blank\"} /-->"))
                .isEqualTo("<div class=\"wp-block-avatar\"><a href=\"" + authorLink(bob) + "\" target=\"_blank\""
                        + " aria-label=\"(Bob Writer &amp; &quot;Co&quot; author archive, opens in a new tab)\""
                        + " class=\"wp-block-avatar__link\"></a></div>");
    }

    @Test
    void defaultsAndRatings() throws Exception {
        option("avatar_default", TextNode.valueOf("identicon"));
        option("avatar_rating", TextNode.valueOf("PG"));
        assertThat(on(main, "<!-- wp:avatar {\"size\":32} /-->"))
                .contains("src='" + BOB + "?s=32&#038;d=identicon&#038;r=pg' srcset='" + BOB
                        + "?s=64&#038;d=identicon&#038;r=pg 2x'");
        option("avatar_rating", TextNode.valueOf("G"));
        option("avatar_default", TextNode.valueOf("initials"));
        assertThat(on(main, "<!-- wp:avatar {\"size\":32} /-->"))
                .contains("src='" + BOB + "?s=32&#038;d=initials&#038;r=g&#038;initials=B%22' srcset='" + BOB
                        + "?s=64&#038;d=initials&#038;r=g&#038;initials=B%22 2x'");
        option("avatar_default", TextNode.valueOf("gravatar_default"));
        assertThat(on(main, "<!-- wp:avatar {\"size\":32} /-->"))
                .contains("src='" + BOB + "?s=32&#038;r=g' srcset='" + BOB + "?s=64&#038;r=g 2x'");
        option("avatar_default", TextNode.valueOf("http://wp.test/def.png?a=1&b=2"));
        assertThat(on(main, "<!-- wp:avatar {\"size\":32} /-->"))
                .contains("src='" + BOB + "?s=32&#038;d=http%3A%2F%2Fwp.test%2Fdef.png%3Fa%3D1%26b%3D2&#038;r=g'");
        option("avatar_default", TextNode.valueOf("mystery"));
        option("avatar_rating", TextNode.valueOf(""));
        assertThat(on(main, "<!-- wp:avatar {\"size\":32} /-->"))
                .contains("src='" + BOB + "?s=32&#038;d=mm' srcset='" + BOB + "?s=64&#038;d=mm 2x'");
    }

    @Test
    void noEmailIsDefault() throws Exception {
        assertThat(on(main, "<!-- wp:avatar {\"userId\":" + noemail.id().value() + ",\"size\":24} /-->"))
                .isEqualTo("<div class=\"wp-block-avatar\"><img alt='noemail Avatar' src='" + NONE
                        + "?s=24&#038;d=mm&#038;r=g' srcset='" + NONE + "?s=48&#038;d=mm&#038;r=g 2x' class='avatar"
                        + " avatar-24 photo avatar-default wp-block-avatar__image' height='24' width='24'" + LAZY
                        + "</div>");
        // the initials come from the display name, never from an address
        option("avatar_default", TextNode.valueOf("initials"));
        assertThat(on(main, "<!-- wp:avatar {\"userId\":" + noemail.id().value() + "} /-->"))
                .contains("src='" + NONE + "?s=96&#038;d=initials&#038;r=g&#038;initials=no'");
    }

    @Test
    void sizes() throws Exception {
        // PHP's (int) of the size, then absint for the address; the 2x address at twice the integer
        assertThat(sized("1.7")).isEqualTo(sizes("1", "2", "1"));
        assertThat(sized("-5")).isEqualTo(sizes("5", "10", "5"));
        assertThat(sized("\"20\"")).isEqualTo(sizes("20", "40", "20"));
        assertThat(sized("\" 20\"")).isEqualTo(sizes("20", "40", "20"));
        assertThat(sized("\"1e3\"")).isEqualTo(sizes("1000", "2000", "1000"));
        assertThat(sized("0")).isEqualTo(sizes("96", "96", "96"));
        assertThat(sized("-0.9")).isEqualTo(sizes("96", "96", "96"));
        assertThat(sized("1e400")).isEqualTo(sizes("96", "96", "96"));
        // text the schema refuses: the default 96
        assertThat(sized("\"abc\"")).isEqualTo(sizes("96", "192", "96"));
        assertThat(sized("\"0x1A\"")).isEqualTo(sizes("96", "192", "96"));
        // floats beyond the integer range wrap modulo 2^64; numeric text saturates
        assertThat(sized("1e30")).isEqualTo(sizes("5076964154930102272", "8292815763849347072", "5076964154930102272"));
        assertThat(sized("9223372036854775807")).isEqualTo(sizes("9223372036854775807", "96", "9223372036854775807"));
        assertThat(sized("\"9999999999999999999\""))
                .isEqualTo(sizes("9223372036854775807", "96", "9223372036854775807"));
        assertThat(sized("4611686018427387904"))
                .isEqualTo(sizes("4611686018427387904", "9.2233720368548E%2B18", "4611686018427387904"));
        assertThat(sized("-9223372036854775808"))
                .isEqualTo(sizes("9.2233720368548E%2B18", "96", "-9223372036854775808"));
    }

    @Test
    void commentIdContextRendersNothing() throws Exception {
        PostSnapshot noAuthor = fixtures.create(PostFixtures.post("No author", "<p>Body.</p>"));
        loop.items = List.of(
                item(main.id().value()).put("commentId", 5),
                item(main.id().value()).put("commentId", 0),
                item(main.id().value()).putNull("commentId"),
                item(noAuthor.id().value()));
        assertThat(inLoop(main, "<!-- wp:avatar /-->"))
                .isEqualTo("<li></li><li></li><li>" + DEFAULT.replace(" loading='lazy'", "") + "</li><li></li>");
        // no context and no author variable
        assertThat(onQuery(query(Map.of()), "<!-- wp:avatar /-->")).isEmpty();
    }

    @Test
    void authorQueryVariable() throws Exception {
        String own = Long.toString(alice.id().value());
        assertThat(onQuery(query(Map.of("author", own)), "<!-- wp:avatar /-->"))
                .isEqualTo("<div class=\"wp-block-avatar\"><img alt='Alice Admin Avatar' src='" + ALICE
                        + "?s=96&#038;d=mm&#038;r=g' srcset='" + ALICE + "?s=192&#038;d=mm&#038;r=g 2x' class='avatar"
                        + " avatar-96 photo wp-block-avatar__image' height='96' width='96'" + LAZY + "</div>");
        // empty as PHP reads it, and text that is not an id
        for (String value : List.of("", "0", "-" + own, own + "abc", "1,2")) {
            assertThat(onQuery(query(Map.of("author", value)), "<!-- wp:avatar /-->"))
                    .as("author %s", value)
                    .isEmpty();
        }
        // a context postId is read first, even when it names no post
        loop.items = List.of(item(999999999));
        assertThat(CoreRenders.inRequest(scope -> {
                            queries.set(query(Map.of("author", own)));
                            return render(
                                    "<!-- wp:qw-test/notes-loop --><!-- wp:avatar /--><!-- /wp:qw-test/notes-loop -->",
                                    OptionalLong.empty());
                        })
                        .html())
                .isEqualTo("<li></li>");
    }

    @Test
    void loopCountShared() throws Exception {
        loop.items = List.of(item(main.id().value()));
        String eager = DEFAULT.replace(" loading='lazy'", "");
        assertThat(inLoop(main, "<!-- wp:avatar /-->".repeat(4)))
                .isEqualTo("<li>" + eager.repeat(3) + DEFAULT + "</li>");
        // a large first avatar takes the request's high priority, which an avatar of size 0 (no pixels) leaves free
        assertThat(inLoop(main, "<!-- wp:avatar {\"size\":0} /--><!-- wp:avatar {\"size\":300} /-->"))
                .contains("height='96' width='96' decoding='async'/>")
                .contains("height='300' width='300' fetchpriority='high' decoding='async'/>");
        // an avatar of size 0 is counted all the same
        assertThat(inLoop(main, "<!-- wp:avatar {\"size\":0} /-->".repeat(3) + "<!-- wp:avatar /-->"))
                .endsWith("height='96' width='96'" + LAZY + "</div></li>");
        // avatars count even while the site does not show them
        option("show_avatars", TextNode.valueOf("0"));
        assertThat(CoreRenders.inRequest(scope -> {
                            queries.set(TestMainQueries.singular(main));
                            String html = scope.withPost(
                                    Optional.of(main.renderPost()),
                                    () -> render(
                                            "<!-- wp:qw-test/notes-loop -->" + "<!-- wp:avatar /-->".repeat(3)
                                                    + "<!-- /wp:qw-test/notes-loop -->",
                                            OptionalLong.of(main.id().value())));
                            return html + "|" + scope.contentMedia().count();
                        })
                        .html())
                .isEqualTo("<li>" + "<div class=\"wp-block-avatar\"></div>".repeat(3) + "</li>|3");
    }

    /** The avatar of the main post's author with the {@code size} attribute (JSON) on its own page. */
    private String sized(String size) {
        return on(main, "<!-- wp:avatar {\"size\":" + size + "} /-->");
    }

    /** WordPress's avatar block for the main post with these size parameters and dimension. */
    private static String sizes(String one, String two, String dimension) {
        return "<div class=\"wp-block-avatar\"><img alt='" + BOB_ALT + "' src='" + BOB + "?s=" + one
                + "&#038;d=mm&#038;r=g' srcset='" + BOB + "?s=" + two + "&#038;d=mm&#038;r=g 2x' class='avatar avatar-"
                + dimension + " photo wp-block-avatar__image' height='" + dimension + "' width='" + dimension + "'"
                + LAZY + "</div>";
    }

    /** A main query with no posts and the query variables {@code vars}, as an author archive without posts. */
    private static MainQuery query(Map<String, String> vars) {
        return new MainQuery(
                List.of(),
                0,
                0,
                0,
                0,
                Set.of("is_archive", "is_author"),
                Optional.empty(),
                vars,
                Optional.empty(),
                "/",
                Map.of());
    }

    private static ObjectNode item(long postId) {
        ObjectNode item = JSON.objectNode();
        item.put("postId", postId);
        item.put("postType", "post");
        return item;
    }

    private void option(String name, JsonNode value) throws Exception {
        sites.call(PostFixtures.MAIN, () -> system.call(() -> options.set(name, value)));
    }

    /** {@code markup} on {@code post}'s own page, for a visitor, with {@code post} as the context's {@code postId}. */
    private String on(PostSnapshot post, String markup) {
        return CoreRenders.inRequest(scope -> {
                    queries.set(TestMainQueries.singular(post));
                    return scope.withPost(
                            Optional.of(post.renderPost()),
                            () -> render(markup, OptionalLong.of(post.id().value())));
                })
                .html();
    }

    /** {@code markup} with no global post and no context, on a request whose main query is {@code query}. */
    private String onQuery(MainQuery query, String markup) {
        return CoreRenders.inRequest(scope -> {
                    queries.set(query);
                    return render(markup, OptionalLong.empty());
                })
                .html();
    }

    /** {@code markup} inside the test loop over {@link FootnotesDbTest.Loop#items}, on {@code post}'s own page. */
    private String inLoop(PostSnapshot post, String markup) {
        return on(post, "<!-- wp:qw-test/notes-loop -->" + markup + "<!-- /wp:qw-test/notes-loop -->");
    }

    private String render(String markup, OptionalLong postId) {
        StringBuilder out = new StringBuilder();
        for (Block block : WpBlocks.parse(markup)) {
            out.append(rendering.render(block, postId));
        }
        return out.toString();
    }

    private String authorLink(UserProfile user) {
        return authorLink(user.id());
    }

    private String authorLink(UserId user) {
        return CoreRenders.inRequest(scope -> links.author(user)).html();
    }
}
