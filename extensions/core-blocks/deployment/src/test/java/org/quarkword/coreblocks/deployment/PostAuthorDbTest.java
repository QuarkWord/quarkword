package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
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
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.UserProfile;

/**
 * {@code core/post-author}, {@code core/post-author-name} and {@code core/post-author-biography} on both databases,
 * with the values WordPress 7.1.3 gives for the same users and attributes (ids and links are this test's own). The
 * display name and the biography are written as stored; every QuarkWord write path stores them through WordPress's
 * save filters. Outside a loop of the main query the author's avatar is lazy.
 */
class PostAuthorDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            PostAuthorDbTest.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class,
            FootnotesDbTest.LoopType.class,
            FootnotesDbTest.Loop.class,
            FootnotesDbTest.LoopRenderer.class);

    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;

    /** bob's biography as saved, and as WordPress's save filter stores it. */
    static final String BIO_SAVED = "Bio <em>line</em> one\n\nPara <script>x()</script> two";

    static final String BIO = "Bio <em>line</em> one\n\nPara x() two";

    static final String NAME = "Bob Writer &amp; \"Co\"";

    /** bob's Gravatar image in the post author block at 48 pixels, outside a loop. */
    static final String AVATAR_48 = "<img alt='' src='" + AvatarDbTest.BOB + "?s=48&#038;d=mm&#038;r=g' srcset='"
            + AvatarDbTest.BOB + "?s=96&#038;d=mm&#038;r=g 2x' class='avatar avatar-48 photo' height='48'"
            + " width='48' loading='lazy' decoding='async'/>";

    /** The post author block with its defaults for bob. */
    static final String DEFAULT = "<div class=\"wp-block-post-author\"><div class=\"wp-block-post-author__avatar\">"
            + AVATAR_48 + "</div><div class=\"wp-block-post-author__content\"><p class=\"wp-block-post-author__name\">"
            + NAME + "</p></div></div>";

    /** The post author block without its avatar, for bob. */
    static final String PLAIN = "<div class=\"wp-block-post-author\"><div class=\"wp-block-post-author__content\">"
            + "<p class=\"wp-block-post-author__name\">" + NAME + "</p></div></div>";

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    BlockRendering rendering;

    @Inject
    LinkBuilder links;

    @Inject
    FootnotesDbTest.Loop loop;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    UserProfile bob;

    PostSnapshot main;

    @BeforeEach
    void users() throws Exception {
        bob = fixtures.user("Bob <b>Writer</b> & \"Co\"", Optional.of(" Bob.Writer@Example.COM "), BIO_SAVED);
        fixtures.member(PostFixtures.MAIN, bob.id(), "author");
        main = fixtures.create(PostFixtures.post("Main", "<p>Body.</p>").author(bob.id()));
    }

    @AfterEach
    void cleanUp() throws Exception {
        loop.items = List.of();
        fixtures.cleanUp();
    }

    @Test
    void defaultsWithTheAvatar() throws Exception {
        assertThat(bob.displayName()).isEqualTo(NAME);
        assertThat(bob.bio()).contains(BIO);
        assertThat(on(main, "<!-- wp:post-author /-->")).isEqualTo(DEFAULT);
    }

    @Test
    void bioBylineLinkAlignJustify() throws Exception {
        assertThat(on(
                        main,
                        "<!-- wp:post-author {\"showBio\":true,\"byline\":\"By <em>x</em><script>y</script>\","
                                + "\"isLink\":true,\"linkTarget\":\"_blank\",\"textAlign\":\"center\","
                                + "\"itemsJustification\":\"right\"} /-->"))
                .isEqualTo("<div class=\"items-justified-right has-text-align-center wp-block-post-author\"><div"
                        + " class=\"wp-block-post-author__avatar\">" + AVATAR_48 + "</div><div"
                        + " class=\"wp-block-post-author__content\"><p class=\"wp-block-post-author__byline\">By"
                        + " <em>x</em>y</p><p class=\"wp-block-post-author__name\"><a href=\"" + authorLink(bob.id())
                        + "\" target=\"_blank\">" + NAME + "</a></p><p class=\"wp-block-post-author__bio\">" + BIO
                        + "</p></div></div>");
    }

    @Test
    void bylineGoesThroughKses() throws Exception {
        assertThat(on(
                        main,
                        "<!-- wp:post-author {\"showAvatar\":false,\"byline\":\"a\\u0000b <a href=\\\"javascript:alert(1)"
                                + "\\\" onclick=\\\"x\\\">l</a> <img src=x onerror=y> & \\\"q\\\"\"} /-->"))
                .isEqualTo(PLAIN.replace(
                        "<p class=\"wp-block-post-author__name\">",
                        "<p class=\"wp-block-post-author__byline\">ab <a href=\"alert(1)\">l</a> <img src=\"x\"> &amp;"
                                + " \"q\"</p><p class=\"wp-block-post-author__name\">"));
        // a byline PHP reads as empty is not written; a space is
        assertThat(on(main, "<!-- wp:post-author {\"showAvatar\":false,\"byline\":\"0\"} /-->"))
                .isEqualTo(PLAIN);
        assertThat(on(main, "<!-- wp:post-author {\"showAvatar\":false,\"byline\":\"\"} /-->"))
                .isEqualTo(PLAIN);
        assertThat(on(main, "<!-- wp:post-author {\"showAvatar\":false,\"byline\":\" \"} /-->"))
                .contains("<p class=\"wp-block-post-author__byline\"> </p><p class=\"wp-block-post-author__name\">");
        // a byline the schema refuses is dropped
        assertThat(on(main, "<!-- wp:post-author {\"showAvatar\":false,\"byline\":5} /-->"))
                .isEqualTo(PLAIN);
    }

    @Test
    void linkNeedsATarget() throws Exception {
        assertThat(on(main, "<!-- wp:post-author {\"isLink\":true,\"linkTarget\":\"\",\"showAvatar\":false} /-->"))
                .isEqualTo(PLAIN);
        assertThat(on(main, "<!-- wp:post-author {\"isLink\":true,\"linkTarget\":\"0\",\"showAvatar\":false} /-->"))
                .isEqualTo(PLAIN);
        assertThat(on(main, "<!-- wp:post-author {\"isLink\":true,\"showAvatar\":false} /-->"))
                .isEqualTo(PLAIN.replace(
                        NAME, "<a href=\"" + authorLink(bob.id()) + "\" target=\"_self\">" + NAME + "</a>"));
        // the author name block links whatever the target
        String link = authorLink(bob.id());
        assertThat(on(
                        main,
                        "<!-- wp:post-author-name {\"isLink\":true,\"linkTarget\":\"\"} /--><!-- wp:post-author-name"
                                + " {\"isLink\":true,\"linkTarget\":\"0\"} /-->"))
                .isEqualTo("<div class=\"wp-block-post-author-name\"><a href=\"" + link + "\" target=\"\""
                        + " class=\"wp-block-post-author-name__link\">" + NAME + "</a></div><div"
                        + " class=\"wp-block-post-author-name\"><a href=\"" + link + "\" target=\"0\""
                        + " class=\"wp-block-post-author-name__link\">" + NAME + "</a></div>");
    }

    @Test
    void avatarSizeZeroKeepsTheDiv() throws Exception {
        String empty = "<div class=\"wp-block-post-author\"><div class=\"wp-block-post-author__avatar\"></div><div"
                + " class=\"wp-block-post-author__content\"><p class=\"wp-block-post-author__name\">" + NAME
                + "</p></div></div>";
        assertThat(on(main, "<!-- wp:post-author {\"avatarSize\":0} /-->")).isEqualTo(empty);
        assertThat(on(main, "<!-- wp:post-author {\"avatarSize\":\"0\"} /-->")).isEqualTo(empty);
        // "0.0" is not empty to PHP, and casts to 0: the default 96 pixels
        assertThat(on(main, "<!-- wp:post-author {\"avatarSize\":\"0.0\"} /-->"))
                .contains("<img alt='' src='" + AvatarDbTest.BOB + "?s=96&#038;d=mm&#038;r=g' srcset='"
                        + AvatarDbTest.BOB + "?s=96&#038;d=mm&#038;r=g 2x' class='avatar avatar-96 photo' height='96'"
                        + " width='96' loading='lazy' decoding='async'/>");
        // sizes as PHP casts them; one the schema refuses is the default 48
        assertThat(on(main, "<!-- wp:post-author {\"avatarSize\":1.7} /-->"))
                .contains("?s=1&#038;d=mm&#038;r=g' srcset='" + AvatarDbTest.BOB + "?s=2&#038;d=mm&#038;r=g 2x'"
                        + " class='avatar avatar-1 photo' height='1' width='1'");
        assertThat(on(main, "<!-- wp:post-author {\"avatarSize\":-5} /-->"))
                .contains("class='avatar avatar-5 photo' height='5' width='5'");
        assertThat(on(main, "<!-- wp:post-author {\"avatarSize\":\"1e3\"} /-->"))
                .contains("?s=2000&#038;d=mm&#038;r=g 2x' class='avatar avatar-1000 photo'");
        assertThat(on(main, "<!-- wp:post-author {\"avatarSize\":\"abc\"} /-->"))
                .isEqualTo(DEFAULT);
        // showAvatar off writes no avatar div, whatever the size; a value the schema refuses keeps the default
        assertThat(on(main, "<!-- wp:post-author {\"showAvatar\":false,\"avatarSize\":0} /-->"))
                .isEqualTo(PLAIN);
        assertThat(on(main, "<!-- wp:post-author {\"showAvatar\":\"x\"} /-->")).isEqualTo(DEFAULT);
    }

    @Test
    void hiddenAvatarsCountAmongTheContentMedia() throws Exception {
        loop.items = List.of(item(main.id().value(), "post"));
        // the hidden avatars are made all the same, so the fourth image of the loop is lazy
        String hidden = "<!-- wp:post-author {\"showAvatar\":false} /-->".repeat(3);
        assertThat(inLoop(main, hidden + "<!-- wp:avatar /-->")).endsWith(AvatarDbTest.LAZY + "</div></li>");
        // a size PHP reads as empty makes none
        String sizeless = "<!-- wp:post-author {\"avatarSize\":0} /-->".repeat(3);
        assertThat(inLoop(main, sizeless + "<!-- wp:avatar /-->"))
                .endsWith("height='96' width='96' decoding='async'/></div></li>");
        // the first three avatars of the loop are eager, and a large first one takes the high priority
        assertThat(inLoop(main, "<!-- wp:post-author {\"avatarSize\":300} /-->"))
                .contains("height='300' width='300' fetchpriority='high' decoding='async'/>");
    }

    @Test
    void pagesSupportAuthor() throws Exception {
        PostSnapshot page =
                fixtures.create(PostFixtures.page("Child", "<p>c</p>").author(bob.id()));
        assertThat(on(page, "<!-- wp:post-author {\"showAvatar\":false} /-->")).isEqualTo(PLAIN);
        String three = "<!-- wp:post-author {\"showAvatar\":false} /--><!-- wp:post-author-name /-->"
                + "<!-- wp:post-author-biography /-->";
        String biography = "<div class=\"wp-block-post-author-biography\">" + BIO + "</div>";
        String name = "<div class=\"wp-block-post-author-name\">" + NAME + "</div>";
        // a type without author support: only the biography, which checks no type
        loop.items = List.of(
                item(main.id().value(), "wp_block"),
                item(main.id().value(), "attachment"),
                item(main.id().value(), "nope"),
                item(main.id().value(), ""),
                item(main.id().value(), "post").putNull("postType"),
                item(main.id().value(), "post").put("postType", 5));
        assertThat(inLoop(main, three))
                .isEqualTo("<li>" + biography + "</li><li>" + PLAIN + name + biography + "</li><li>" + biography
                        + "</li><li>" + biography + "</li><li>" + PLAIN + name + biography + "</li><li>" + biography
                        + "</li>");
        // a list or an object as the type, where PHP stops the page, counts as a type without author support
        ObjectNode listed = item(main.id().value(), "post");
        listed.putArray("postType").add("post");
        ObjectNode object = item(main.id().value(), "post");
        object.putObject("postType").put("a", "post");
        loop.items = List.of(listed, object);
        assertThat(inLoop(main, three)).isEqualTo("<li>" + biography + "</li><li>" + biography + "</li>");
    }

    @Test
    void authorArchiveWithoutContext() throws Exception {
        String id = Long.toString(bob.id().value());
        assertThat(onQuery(
                        query(Map.of("author", id)),
                        "<!-- wp:post-author {\"showAvatar\":false} /--><!-- wp:post-author-name /-->"
                                + "<!-- wp:post-author-biography /--><!-- wp:avatar /-->"))
                .isEqualTo(PLAIN + "<div class=\"wp-block-post-author-name\">" + NAME + "</div><div"
                        + " class=\"wp-block-post-author-biography\">" + BIO + "</div><div class=\"wp-block-avatar\">"
                        + "<img alt='" + AvatarDbTest.BOB_ALT + "' src='" + AvatarDbTest.BOB
                        + "?s=96&#038;d=mm&#038;r=g'"
                        + " srcset='" + AvatarDbTest.BOB + "?s=192&#038;d=mm&#038;r=g 2x' class='avatar avatar-96 photo"
                        + " wp-block-avatar__image' height='96' width='96'" + AvatarDbTest.LAZY + "</div>");
        // no context and no author variable
        assertThat(onQuery(query(Map.of()), "<!-- wp:post-author /-->")).isEmpty();
        // empty as PHP reads it, and text that is not an id (WordPress reads some of it; see the differences)
        String three = "<!-- wp:post-author /--><!-- wp:post-author-name /--><!-- wp:post-author-biography /-->";
        for (String value : List.of("", "0", "-" + id, id + "abc", " " + id)) {
            assertThat(onQuery(query(Map.of("author", value)), three))
                    .as("author %s", value)
                    .isEmpty();
        }
        // a set context postId is read first, even when it names no post
        loop.items = List.of(item(999999999, "post"));
        assertThat(CoreRenders.inRequest(scope -> {
                            queries.set(query(Map.of("author", id)));
                            return render(
                                    "<!-- wp:qw-test/notes-loop -->" + three + "<!-- /wp:qw-test/notes-loop -->",
                                    OptionalLong.empty());
                        })
                        .html())
                .isEqualTo("<li></li>");
    }

    @Test
    void anAuthorIdNoUserHasShowsAnEmptyName() throws Exception {
        UserId nobody = UserId.of(999999999L);
        String link = authorLink(nobody);
        assertThat(onQuery(
                        query(Map.of("author", "999999999")),
                        "<!-- wp:post-author {\"showBio\":true,\"isLink\":true} /--><!-- wp:post-author-name"
                                + " {\"isLink\":true} /--><!-- wp:post-author-biography /--><!-- wp:avatar"
                                + " {\"isLink\":true} /-->"))
                .isEqualTo("<div class=\"wp-block-post-author\"><div class=\"wp-block-post-author__avatar\"><img"
                        + " alt='' src='" + AvatarDbTest.NONE + "?s=48&#038;d=mm&#038;r=g' srcset='" + AvatarDbTest.NONE
                        + "?s=96&#038;d=mm&#038;r=g 2x' class='avatar avatar-48 photo avatar-default' height='48'"
                        + " width='48' loading='lazy' decoding='async'/></div><div class=\"wp-block-post-author__content\">"
                        + "<p class=\"wp-block-post-author__name\"><a href=\"" + link + "\" target=\"_self\"></a></p>"
                        + "<p class=\"wp-block-post-author__bio\"></p></div></div><div class=\"wp-block-post-author-name\">"
                        + "<a href=\"" + link
                        + "\" target=\"_self\" class=\"wp-block-post-author-name__link\"></a></div>"
                        + "<div class=\"wp-block-avatar\"><a href=\"" + link + "\" target=\"_self\" "
                        + " class=\"wp-block-avatar__link\"><img alt=' Avatar' src='" + AvatarDbTest.NONE
                        + "?s=96&#038;d=mm&#038;r=g' srcset='" + AvatarDbTest.NONE + "?s=192&#038;d=mm&#038;r=g 2x'"
                        + " class='avatar avatar-96 photo avatar-default wp-block-avatar__image' height='96' width='96'"
                        + AvatarDbTest.LAZY + "</a></div>");
    }

    @Test
    void noAuthorRendersNothing() throws Exception {
        PostSnapshot orphan = fixtures.create(PostFixtures.post("Orphan", "<p>No author.</p>"));
        assertThat(on(
                        orphan,
                        "<!-- wp:post-author /--><!-- wp:post-author-name /--><!-- wp:post-author-biography /-->"
                                + "<!-- wp:avatar /-->"))
                .isEmpty();
    }

    @Test
    void nameLinkHostileTarget() throws Exception {
        String link = authorLink(bob.id());
        assertThat(on(
                        main,
                        "<!-- wp:post-author-name /--><!-- wp:post-author-name {\"isLink\":true,\"linkTarget\":"
                                + "\"_top\\\"x\"} /-->"))
                .isEqualTo("<div class=\"wp-block-post-author-name\">" + NAME + "</div><div"
                        + " class=\"wp-block-post-author-name\"><a href=\"" + link + "\" target=\"_top&quot;x\""
                        + " class=\"wp-block-post-author-name__link\">" + NAME + "</a></div>");
        // a NUL stays in the attribute, as WordPress writes it
        assertThat(on(
                        main,
                        "<!-- wp:post-author {\"showAvatar\":false,\"isLink\":true,\"linkTarget\":\"_blank\\u0000\\\""
                                + " onclick=\\\"x\"} /--><!-- wp:post-author-name {\"isLink\":true,\"linkTarget\":"
                                + "\"_blank\\u0000\\\" onclick=\\\"x\"} /-->"))
                .isEqualTo(PLAIN.replace(
                                NAME,
                                "<a href=\"" + link + "\" target=\"_blank\u0000&quot; onclick=&quot;x\">" + NAME
                                        + "</a>")
                        + "<div class=\"wp-block-post-author-name\"><a href=\"" + link + "\" target=\"_blank\u0000"
                        + "&quot; onclick=&quot;x\" class=\"wp-block-post-author-name__link\">" + NAME + "</a></div>");
    }

    @Test
    void wrapperClasses() throws Exception {
        // the post author block: set values, empty ones included, escaped by the wrapper
        assertThat(
                        on(
                                main,
                                "<!-- wp:post-author {\"showAvatar\":false,\"textAlign\":\"\",\"itemsJustification\":\"\"} /-->"))
                .startsWith("<div class=\"items-justified- has-text-align- wp-block-post-author\">");
        assertThat(on(
                        main,
                        "<!-- wp:post-author {\"showAvatar\":false,\"textAlign\":\"a\\\" b\",\"itemsJustification\":"
                                + "\"x\\\"<y\"} /-->"))
                .startsWith(
                        "<div class=\"items-justified-x&quot;&lt;y has-text-align-a&quot; b wp-block-post-author\">");
        assertThat(on(main, "<!-- wp:post-author {\"showAvatar\":false,\"itemsJustification\":[\"x\"]} /-->"))
                .startsWith("<div class=\"items-justified-Array wp-block-post-author\">");
        assertThat(on(
                        main,
                        "<!-- wp:post-author {\"showAvatar\":false,\"style\":{\"elements\":{\"link\":{\"color\":"
                                + "{\"text\":\"red\"}}}}} /-->"))
                .startsWith("<div class=\"has-link-color wp-elements-")
                .contains(" wp-block-post-author\">");
        // the author name block: the legacy alignment when set, then the link colour
        assertThat(on(
                        main,
                        "<!-- wp:post-author-name {\"style\":{\"elements\":{\"link\":{\"color\":{\"text\":\"red\"}}}},"
                                + "\"textAlign\":\"left\"} /-->"))
                .startsWith("<div class=\"has-text-align-left has-link-color wp-elements-")
                .contains(" wp-block-post-author-name\">");
        assertThat(
                        on(
                                main,
                                "<!-- wp:post-author-name {\"textAlign\":\"\"} /--><!-- wp:post-author-name {\"textAlign\":5} /-->"
                                        + "<!-- wp:post-author-name {\"style\":{\"typography\":{\"textAlign\":\"right\"}}} /-->"))
                .isEqualTo("<div class=\"has-text-align- wp-block-post-author-name\">" + NAME + "</div><div"
                        + " class=\"has-text-align-5 wp-block-post-author-name\">" + NAME + "</div><div"
                        + " class=\"wp-block-post-author-name has-text-align-right\">" + NAME + "</div>");
    }

    @Test
    void biography() throws Exception {
        String bio = "<div class=\"wp-block-post-author-biography\">" + BIO + "</div>";
        assertThat(
                        on(
                                main,
                                "<!-- wp:post-author-biography /--><!-- wp:post-author-biography {\"textAlign\":\"right\"} /-->"))
                .isEqualTo(
                        bio + "<div class=\"has-text-align-right wp-block-post-author-biography\">" + BIO + "</div>");
        // a legacy alignment PHP reads as empty adds no class; markup in it is escaped
        assertThat(
                        on(
                                main,
                                "<!-- wp:post-author-biography {\"textAlign\":\"\"} /--><!-- wp:post-author-biography"
                                        + " {\"textAlign\":\"0\"} /--><!-- wp:post-author-biography {\"textAlign\":\"a\\\"<b\"} /-->"))
                .isEqualTo(bio + bio + "<div class=\"has-text-align-a&quot;&lt;b wp-block-post-author-biography\">"
                        + BIO + "</div>");
        // an author without a biography: nothing, while the post author block writes an empty one
        UserProfile quiet = fixtures.user("Quiet", Optional.of("quiet@example.test"));
        fixtures.member(PostFixtures.MAIN, quiet.id(), "author");
        PostSnapshot page =
                fixtures.create(PostFixtures.page("Quiet page", "<p>q</p>").author(quiet.id()));
        assertThat(on(page, "<!-- wp:post-author-biography /-->")).isEmpty();
        assertThat(on(page, "<!-- wp:post-author {\"showAvatar\":false,\"showBio\":true} /-->"))
                .isEqualTo("<div class=\"wp-block-post-author\"><div class=\"wp-block-post-author__content\"><p"
                        + " class=\"wp-block-post-author__name\">Quiet</p><p class=\"wp-block-post-author__bio\"></p>"
                        + "</div></div>");
        // a biography PHP reads as empty (the save filter stores none for "0", so it is written to the database)
        UserProfile zero = fixtures.user("Zero", Optional.of("zero@example.test"), "0");
        assertThat(zero.bio()).isEmpty();
        Jdbc.update(
                dataSource,
                "update qw_user_profile set bio = '0' where id = ?",
                zero.id().value());
        fixtures.member(PostFixtures.MAIN, zero.id(), "author");
        PostSnapshot zeroPost =
                fixtures.create(PostFixtures.post("Zero post", "<p>z</p>").author(zero.id()));
        assertThat(on(
                        zeroPost,
                        "<!-- wp:post-author-biography /--><!-- wp:post-author {\"showAvatar\":false,"
                                + "\"showBio\":true} /-->"))
                .isEqualTo("<div class=\"wp-block-post-author\"><div class=\"wp-block-post-author__content\"><p"
                        + " class=\"wp-block-post-author__name\">Zero</p><p class=\"wp-block-post-author__bio\">0</p>"
                        + "</div></div>");
    }

    /**
     * A display name and a biography holding markup are written as they are stored, as WordPress writes them. Every
     * QuarkWord write path stores both through WordPress's save filters, so such values can only be written to the
     * database from outside QuarkWord, as this test does.
     */
    @Test
    void rawNameAndBioAreWrittenAsStored() throws Exception {
        UserProfile raw = fixtures.user("Raw", Optional.of("raw@example.test"), "plain");
        fixtures.member(PostFixtures.MAIN, raw.id(), "author");
        PostSnapshot post =
                fixtures.create(PostFixtures.post("Raw post", "<p>r</p>").author(raw.id()));
        String name = "<img src=x onerror=alert(1)>Raw";
        String bio = "<script>bio()</script>\n\nline -- \"q\" :) http://e.test";
        Jdbc.update(
                dataSource,
                "update qw_user_profile set display_name = ?, bio = ? where id = ?",
                name,
                bio,
                raw.id().value());
        assertThat(on(
                        post,
                        "<!-- wp:post-author {\"showBio\":true,\"showAvatar\":false} /--><!-- wp:post-author-name /-->"
                                + "<!-- wp:post-author-biography /--><!-- wp:avatar /-->"))
                .startsWith("<div class=\"wp-block-post-author\"><div class=\"wp-block-post-author__content\"><p"
                        + " class=\"wp-block-post-author__name\">" + name
                        + "</p><p class=\"wp-block-post-author__bio\">"
                        + bio + "</p></div></div><div class=\"wp-block-post-author-name\">" + name + "</div><div"
                        + " class=\"wp-block-post-author-biography\">" + bio + "</div><div class=\"wp-block-avatar\">"
                        + "<img alt='&lt;img src=x onerror=alert(1)&gt;Raw Avatar' src='");
    }

    /**
     * A deleted author's post keeps no author (the database clears it), so the three blocks and the avatar write
     * nothing; WordPress keeps the id and writes an empty name and the default avatar.
     */
    @Test
    void deletedAuthor() throws Exception {
        UserProfile gone = fixtures.user("Gone", Optional.of("gone@example.test"), "Was here.");
        fixtures.member(PostFixtures.MAIN, gone.id(), "author");
        PostSnapshot ghostly = fixtures.create(
                PostFixtures.post("Ghostly", "<p>Left behind.</p>").author(gone.id()));
        String blocks = "<!-- wp:post-author {\"showBio\":true} /--><!-- wp:post-author-name {\"isLink\":true} /-->"
                + "<!-- wp:post-author-biography /--><!-- wp:avatar {\"isLink\":true} /-->";
        assertThat(on(ghostly, blocks)).contains("Gone").contains("Was here.");
        Jdbc.update(
                dataSource,
                "delete from qw_user_profile where id = ?",
                gone.id().value());
        assertThat(on(ghostly, blocks)).isEmpty();
    }

    @Test
    void noEmailAddressIsWritten() throws Exception {
        String html = on(
                main,
                "<!-- wp:post-author {\"showBio\":true,\"isLink\":true,\"byline\":\"By\"} /-->"
                        + "<!-- wp:post-author-name {\"isLink\":true} /--><!-- wp:post-author-biography /-->");
        assertThat(html.toLowerCase(java.util.Locale.ROOT))
                .doesNotContain("bob.writer")
                .doesNotContain("example.com");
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

    private static ObjectNode item(long postId, String type) {
        ObjectNode item = JSON.objectNode();
        item.put("postId", postId);
        item.put("postType", type);
        return item;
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

    private String authorLink(UserId user) {
        return CoreRenders.inRequest(scope -> links.author(user)).html();
    }
}
