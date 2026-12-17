package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.Arc;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.Queried;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostMeta;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.PostType;
import org.quarkword.posts.Posts;
import org.quarkword.security.QuarkWordPrincipal;
import org.quarkword.security.SystemIdentity;
import org.quarkword.security.UserMeta;
import org.quarkword.security.UserProfile;
import org.quarkword.taxonomy.TermChanges;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;

/**
 * {@code core/navigation-link} on both databases, with the values WordPress 7.1.3 gives for the same attributes and
 * request (its php runs, on links whose output holds no id): the link's escaping and decoding, which links a post's
 * status hides, the current item on posts, pages, terms, authors and post type archives, an empty label, and the
 * submenu a link's inner blocks make.
 */
class NavigationLinkDbTest {

    /** A post type with an archive. */
    @PostType(
            key = "book",
            name = "Books",
            publicly = true,
            hasArchive = true,
            archiveSlug = "books",
            restBase = "book")
    static class Book {}

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            NavigationLinkDbTest.class,
            Book.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class);

    private static final String LI = "<li class=\"wp-block-navigation-item wp-block-navigation-link\">";
    private static final String CURRENT_LI =
            "<li class=\"wp-block-navigation-item current-menu-item wp-block-navigation-link\">";
    private static final String CHILD_LI = "<li class=\"wp-block-navigation-item has-child wp-block-navigation-link\">";
    private static final String A = "<a class=\"wp-block-navigation-item__content\" ";
    private static final String LABEL = "<span class=\"wp-block-navigation-item__label\">";
    private static final String END = "</span></a></li>";
    private static final String SUBMENU = "<ul class=\"wp-block-navigation__submenu-container\">";
    private static final String ICON = "<span class=\"wp-block-navigation__submenu-icon\"><svg"
            + " xmlns=\"http://www.w3.org/2000/svg\" width=\"12\" height=\"12\" viewBox=\"0 0 12 12\" fill=\"none\""
            + " aria-hidden=\"true\" focusable=\"false\"><path d=\"M1.50002 4L6.00002 8L10.5 4\""
            + " stroke-width=\"1.5\"></path></svg></span>";

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    BlockRendering rendering;

    @Inject
    BlockRenders renders;

    @Inject
    LinkBuilder links;

    @Inject
    Posts posts;

    @Inject
    PostMeta meta;

    @Inject
    Terms terms;

    @Inject
    SiteScope sites;

    @Inject
    SystemIdentity system;

    @Inject
    UserMeta userMeta;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @AfterEach
    void cleanUp() throws Exception {
        fixtures.cleanUp();
    }

    @Test
    void escaping() {
        // javascript:, data: and vbscript: in any spelling give href=""; mailto:, tel: and relative URLs are kept
        // with their spaces encoded; & becomes &#038;; quotes and angle brackets are dropped
        assertCases(URL_ESCAPES);
        // a URL of another JSON type is dropped by the schema: no href
        assertCases(URL_TYPES);
        // labels and descriptions through wp_kses_post; "0" and dropped labels render nothing; title and rel are
        // printed when set, even empty; legacy nofollow; opensInNewTab only when it is exactly true
        assertCases(LABELS);
        assertCases(SPACES);
        // the inputs of the hostile URL and label list
        assertCases(REVIEW);
    }

    @Test
    void decoding() {
        // a still-encoded query value decodes the whole URL once, before esc_url
        assertCases(URL_DECODES);
    }

    @Test
    void hiddenItems() throws Exception {
        // a post-type link (kind post-type, or type post or page) with a numeric id renders only for a published post,
        // whoever views; other kinds and types render whatever the id names; ids the schema drops are no ids
        PostSnapshot about = fixtures.create(PostFixtures.page("About", ""));
        PostSnapshot draft = fixtures.create(PostFixtures.page("Draft", "").status("draft"));
        PostSnapshot secret = fixtures.create(PostFixtures.page("Secret", "").status("private"));
        PostSnapshot pending = fixtures.create(PostFixtures.page("Pending", "").status("pending"));
        PostSnapshot future = fixtures.create(
                PostFixtures.page("Future", "").status("future").dateGmt(Instant.parse("2030-01-01T00:00:00Z")));
        PostSnapshot locked = fixtures.create(PostFixtures.page("Locked", "").password("pw"));
        PostSnapshot trash = fixtures.create(PostFixtures.page("Trash", ""));
        fixtures.trash(trash);
        PostSnapshot post = fixtures.create(PostFixtures.post("A post", ""));
        PostSnapshot draftPost = fixtures.create(PostFixtures.post("D post", "").status("draft"));
        PostSnapshot menu = fixtures.create(PostChanges.builder()
                .type("wp_navigation")
                .status("publish")
                .title("Menu")
                .content(""));
        PostSnapshot block = fixtures.create(PostChanges.builder()
                .type("wp_block")
                .status("publish")
                .title("Blk")
                .content(""));
        long d = id(draft);
        String markup = link("about", "\"kind\":\"post-type\",\"type\":\"page\",\"id\":" + id(about), "/1")
                + link("draft", "\"kind\":\"post-type\",\"id\":" + d, "/2")
                + link("private", "\"type\":\"page\",\"id\":" + id(secret), "/3")
                + link("pending", "\"type\":\"page\",\"id\":" + id(pending), "/4")
                + link("future", "\"type\":\"page\",\"id\":" + id(future), "/5")
                + link("locked", "\"type\":\"page\",\"id\":" + id(locked), "/6")
                + link("trash", "\"type\":\"page\",\"id\":" + id(trash), "/7")
                + link("missing", "\"kind\":\"post-type\",\"id\":2147483000", "/8")
                + link("post", "\"type\":\"post\",\"id\":" + id(post), "/9")
                + link("dpost", "\"type\":\"post\",\"id\":" + id(draftPost), "/10")
                + link("menu", "\"kind\":\"post-type\",\"id\":" + id(menu), "/11")
                + link("block", "\"kind\":\"post-type\",\"id\":" + id(block), "/12")
                + link("custom", "\"kind\":\"custom\",\"id\":" + d, "/13")
                + link("tax", "\"kind\":\"taxonomy\",\"type\":\"category\",\"id\":" + d, "/14")
                + link("pt_", "\"kind\":\"post_type\",\"id\":" + d, "/15")
                + link("PT", "\"kind\":\"Post-Type\",\"id\":" + d, "/16")
                + link("Page", "\"type\":\"Page\",\"id\":" + d, "/17")
                + link("tag", "\"type\":\"tag\",\"id\":" + d, "/18")
                + link("noid", "\"kind\":\"post-type\"", "/19")
                + link("sid", "\"kind\":\"post-type\",\"id\":\"" + d + "\"", "/20")
                + link("neg", "\"kind\":\"post-type\",\"id\":-1", "/21")
                + link("zero", "\"kind\":\"post-type\",\"id\":0", "/22")
                + link("dfloat", "\"kind\":\"post-type\",\"id\":" + d + ".0", "/23")
                + link("true", "\"kind\":\"post-type\",\"id\":true", "/24")
                + link("list", "\"kind\":\"post-type\",\"id\":[" + d + "]", "/25");
        String shown = plain("about", "/1")
                + plain("locked", "/6")
                + plain("post", "/9")
                + plain("menu", "/11")
                + plain("block", "/12")
                + plain("custom", "/13")
                + plain("tax", "/14")
                + plain("pt_", "/15")
                + plain("PT", "/16")
                + plain("Page", "/17")
                + plain("tag", "/18")
                + plain("noid", "/19")
                + plain("true", "/24")
                + plain("list", "/25");
        assertThat(render(Optional.empty(), Optional.empty(), markup).html()).isEqualTo(shown);
        assertThat(render(Optional.of(administrator()), Optional.empty(), markup)
                        .html())
                .isEqualTo(shown);
    }

    /**
     * {@code render_block_core_navigation_link_allowed_post_status} has no hook point here, so a link to a
     * post renders only when the post is published, even for an administrator, as WordPress writes it without a
     * filter (php).
     */
    @Test
    void onlyPublishedPostsAreLinked() throws Exception {
        PostSnapshot pub = fixtures.create(PostFixtures.page("Pub", ""));
        PostSnapshot dra = fixtures.create(PostFixtures.page("Dra", "").status("draft"));
        PostSnapshot pri = fixtures.create(PostFixtures.page("Pri", "").status("private"));
        String markup = link("pub", "\"kind\":\"post-type\",\"type\":\"page\",\"id\":" + id(pub), "/1")
                + link("dra", "\"kind\":\"post-type\",\"type\":\"page\",\"id\":" + id(dra), "/2")
                + link("pri", "\"kind\":\"post-type\",\"type\":\"page\",\"id\":" + id(pri), "/3");
        assertThat(render(Optional.of(administrator()), Optional.empty(), markup)
                        .html())
                .isEqualTo(plain("pub", "/1"));
    }

    @Test
    void anEmptyIdIsTheGlobalPost() throws Exception {
        // get_post of 0 is the global post: on a published page 0 and -0 render, -1 does not; with no global post 0
        // names nothing; in a loop the loop's post is the global post
        PostSnapshot about = fixtures.create(PostFixtures.page("About", ""));
        String zero = link("zero", "\"kind\":\"post-type\",\"id\":0", "/z");
        String markup = zero
                + link("negzero", "\"kind\":\"post-type\",\"id\":-0.0", "/nz")
                + link("neg", "\"kind\":\"post-type\",\"id\":-1", "/n")
                + link("zerocustom", "\"kind\":\"custom\",\"id\":0", "/zc");
        assertThat(render(Optional.empty(), Optional.of(TestMainQueries.singular(about)), markup)
                        .html())
                .isEqualTo(plain("zero", "/z") + plain("negzero", "/nz") + plain("zerocustom", "/zc"));
        assertThat(render(Optional.empty(), Optional.empty(), zero).html()).isEmpty();
        PostSnapshot looped = fixtures.create(PostFixtures.post("Looped", ""));
        assertThat(CoreRenders.doBlocks(rendering, zero, Optional.of(looped.renderPost()))
                        .html())
                .isEqualTo(plain("zero", "/z"));
    }

    @Test
    void idCasts() throws Exception {
        // ids as PHP reads them: an integer out of the posts' range, a float of a published page's id, a numeric text
        // with a space (the schema keeps it, PHP reads it), infinite and too-large floats; an object and a text that
        // is not a number are dropped by the schema
        PostSnapshot about = fixtures.create(PostFixtures.page("About", ""));
        PostSnapshot draft = fixtures.create(PostFixtures.page("Draft", "").status("draft"));
        String markup = link("big", "\"kind\":\"post-type\",\"id\":9223372036854775807", "/b")
                + link("exp", "\"kind\":\"post-type\",\"id\":" + id(about) + ".0", "/e")
                + link("obj", "\"kind\":\"post-type\",\"id\":{\"a\":1}", "/o")
                + link("str", "\"kind\":\"post-type\",\"id\":\"7abc\"", "/s")
                + link("sp", "\"kind\":\"post-type\",\"id\":\" " + id(draft) + "\"", "/sp")
                + link("inf", "\"kind\":\"post-type\",\"id\":1e400", "/i")
                + link("big2", "\"kind\":\"post-type\",\"id\":9223372036854775808", "/b2")
                + link("f", "\"kind\":\"custom\",\"id\":1e400", "/f");
        assertThat(render(Optional.empty(), Optional.empty(), markup).html())
                .isEqualTo(plain("exp", "/e") + plain("obj", "/o") + plain("str", "/s") + plain("f", "/f"));
    }

    @Test
    void currentOnAPage() throws Exception {
        // the kind names a property of the queried WP_Post (with - as _), which must not be empty; an empty kind is
        // post_type; other names read the post's meta
        UserProfile author = fixtures.user("Page Author", Optional.empty());
        PostSnapshot contact = fixtures.create(PostFixtures.page("Contact", ""));
        PostSnapshot team = fixtures.create(
                PostFixtures.page("Team", "").parent(contact.id()).author(author.id()));
        setMeta(team, "color", "red");
        setMeta(team, "empty-meta", "");
        setMeta(team, "zero-meta", "0");
        team = reread(team);
        List<String> current = List.of(
                "post-type",
                "post_type",
                "post-title",
                "ID",
                "filter",
                "post-name",
                "post-author",
                "post-date",
                "post-date-gmt",
                "post-status",
                "comment-status",
                "ping-status",
                "post-modified",
                "post-modified-gmt",
                "post-parent",
                "guid",
                "ancestors",
                "color",
                "");
        List<String> not = List.of(
                "id",
                "name",
                "post-content",
                "post-excerpt",
                "post-password",
                "to-ping",
                "pinged",
                "post-content-filtered",
                "menu-order",
                "post-mime-type",
                "comment-count",
                "page-template",
                "post-category",
                "tags-input",
                "empty-meta",
                "zero-meta",
                "_edit_lock",
                "custom",
                "taxonomy",
                "Post-Type",
                "-",
                "term-id",
                "data",
                "ID ",
                "post--type");
        assertKinds(team.id().value(), Optional.of(TestMainQueries.singular(team)), current, not);
    }

    @Test
    void pageTemplate() throws Exception {
        // WP_Post's page_template is the _wp_page_template meta as stored: "default" is not empty, "" is
        PostSnapshot byDefault = fixtures.create(PostFixtures.page("Default template", ""));
        setMeta(byDefault, "_wp_page_template", "default");
        byDefault = reread(byDefault);
        assertKinds(
                byDefault.id().value(),
                Optional.of(TestMainQueries.singular(byDefault)),
                List.of("page-template", "_wp_page_template"),
                List.of());
        PostSnapshot empty = fixtures.create(PostFixtures.page("Empty template", ""));
        setMeta(empty, "_wp_page_template", "");
        empty = reread(empty);
        assertKinds(
                empty.id().value(), Optional.of(TestMainQueries.singular(empty)), List.of(), List.of("page-template"));
    }

    @Test
    void currentOnAPost() throws Exception {
        // a post with a category and a tag: post_category and tags_input are not empty; no parent, template or excerpt
        PostSnapshot post = fixtures.create(PostFixtures.post("A post", ""));
        TermSnapshot category = fixtures.category("Filed", 0);
        TermSnapshot tag = fixtures.term("post_tag", "tagx", 0);
        fixtures.terms(post, "category", category.id());
        fixtures.terms(post, "post_tag", tag.id());
        post = reread(post);
        assertKinds(
                post.id().value(),
                Optional.of(TestMainQueries.singular(post)),
                List.of("post-category", "tags-input"),
                List.of("ancestors", "page-template", "post-excerpt"));
    }

    @Test
    void currentByIdAsPhpCastsIt() throws Exception {
        // (int) of the id is compared: N.0 and N.5 match page N; another id, no id and 0 do not; a taxonomy link with
        // the page's number does not, as a WP_Post has no taxonomy
        PostSnapshot about = fixtures.create(PostFixtures.page("About", ""));
        PostSnapshot contact = fixtures.create(PostFixtures.page("Contact", ""));
        long n = id(about);
        String markup = link("int", "\"kind\":\"ID\",\"id\":" + n, "/i")
                + link("f0", "\"kind\":\"ID\",\"id\":" + n + ".0", "/f0")
                + link("f5", "\"kind\":\"ID\",\"id\":" + n + ".5", "/f5")
                + link("other", "\"kind\":\"ID\",\"id\":" + id(contact), "/o")
                + link("noid", "\"kind\":\"ID\"", "/n")
                + link("zero", "\"kind\":\"ID\",\"id\":0", "/z")
                + link("tax", "\"kind\":\"taxonomy\",\"type\":\"category\",\"id\":" + n, "/t");
        assertThat(render(Optional.empty(), Optional.of(TestMainQueries.singular(about)), markup)
                        .html())
                .isEqualTo(current("int", "/i")
                        + current("f0", "/f0")
                        + current("f5", "/f5")
                        + plain("other", "/o")
                        + plain("noid", "/n")
                        + plain("zero", "/z")
                        + plain("tax", "/t"));
    }

    @Test
    void currentOnACategory() throws Exception {
        // a WP_Term's properties: its ids, taxonomy, name, slug and filter always; description, parent and count by
        // value; never its group, its meta or anything else
        TermSnapshot news = fixtures.category("News", 0);
        TermSnapshot child = fixtures.category("Child", news.id().value());
        sites.call(
                PostFixtures.MAIN,
                () -> system.call(() -> terms.update(
                        child.id(),
                        "category",
                        TermChanges.builder().description("Desc").build())));
        PostSnapshot post = fixtures.create(PostFixtures.post("In child", ""));
        fixtures.terms(post, "category", child.id());
        assertKinds(
                child.id().value(),
                termQuery(child),
                List.of(
                        "taxonomy",
                        "term-id",
                        "name",
                        "slug",
                        "term-taxonomy-id",
                        "description",
                        "parent",
                        "count",
                        "filter"),
                List.of("term-group", "data", "ID", "custom", "object-id", "color"));
        // an empty top-level category with no description
        TermSnapshot lonely = fixtures.category("Lonely", 0);
        assertKinds(
                lonely.id().value(),
                termQuery(lonely),
                List.of("taxonomy", "term-id", "name"),
                List.of("count", "parent"));
    }

    @Test
    void currentOnAnAuthorArchive() throws Exception {
        // a WP_User's properties and back-compat names, its role and level on the site under WordPress's per-site
        // keys, and the user meta WordPress gives every user; QuarkWord stores no names or website
        UserProfile user = fixtures.user("Ada Author", Optional.of("ada@example.test"), "Bio");
        fixtures.member(PostFixtures.MAIN, user.id(), "administrator");
        fixtures.create(PostFixtures.post("By Ada", "").author(user.id()));
        Optional<MainQuery> query =
                listing(Set.of("is_archive", "is_author"), Optional.of(new Queried.Author(user.id())));
        assertKinds(
                user.id().value(),
                query,
                List.of(
                        "ID",
                        "data",
                        "caps",
                        "roles",
                        "allcaps",
                        "cap-key",
                        "user-login",
                        "user_login",
                        "display-name",
                        "user-email",
                        "user-nicename",
                        "user-registered",
                        "user-pass",
                        "nickname",
                        "id",
                        "rich_editing",
                        "description",
                        "user_description",
                        "user_level",
                        "wp_user_level",
                        "wp_capabilities"),
                List.of(
                        "filter",
                        "user-status",
                        "user-activation-key",
                        "first-name",
                        "user_firstname",
                        "user_lastname",
                        "user-url",
                        "custom",
                        "locale"));
    }

    @Test
    void levelsAndCapabilitiesOfOtherRoles() throws Exception {
        // a subscriber has capabilities but level 0; a user without a role on the site has neither
        UserProfile subscriber = fixtures.user("Sam Subscriber", Optional.empty());
        fixtures.member(PostFixtures.MAIN, subscriber.id(), "subscriber");
        fixtures.create(PostFixtures.post("By Sam", "").author(subscriber.id()));
        assertKinds(
                subscriber.id().value(),
                listing(Set.of("is_archive", "is_author"), Optional.of(new Queried.Author(subscriber.id()))),
                List.of("wp_capabilities", "roles"),
                List.of("user_level", "wp_user_level", "user-url"));
        UserProfile roleless = fixtures.user("Nora Noone", Optional.empty());
        fixtures.create(PostFixtures.post("By Nora", "").author(roleless.id()));
        assertKinds(
                roleless.id().value(),
                listing(Set.of("is_archive", "is_author"), Optional.of(new Queried.Author(roleless.id()))),
                List.of(),
                List.of("wp_capabilities", "roles", "caps", "allcaps", "user_level"));
    }

    /**
     * The known difference D79: another site's per-site capability and level keys are never current, where WordPress
     * reads the membership they hold. Pins QuarkWord's output.
     */
    @Test
    void anotherSitesCapabilitiesAreNotRead() throws Exception {
        // the per-site keys of the site that renders follow its membership; another site's are never current, even
        // when the network's user meta holds them, as WordPress stores them (where it makes them current); another
        // site's other keys, such as its persisted preferences, are read as meta
        UserProfile user = fixtures.user("Multi Member", Optional.empty());
        fixtures.member(PostFixtures.MAIN, user.id(), "administrator");
        SiteId other = fixtures.site("Other link levels");
        fixtures.member(other, user.id(), "author");
        String otherCaps = "wp_" + other.value() + "_capabilities";
        String otherLevel = "wp_" + other.value() + "_user_level";
        String otherPreferences = "wp_" + other.value() + "_persisted_preferences";
        // the keys as WordPress's user meta holds them, written into the user's stored meta (QuarkWord itself writes
        // none of them); the reads must still answer from the rendering site's membership only
        ObjectNode stored = JsonNodeFactory.instance.objectNode();
        stored.putObject(otherCaps).put("author", true);
        stored.put(otherLevel, "2");
        stored.putObject(otherPreferences).put("x", 1);
        stored.putObject("wp_capabilities").put("administrator", true);
        stored.put("wp_user_level", "10");
        String json = TestDb.kind().equals("postgresql") ? "cast(? as json)" : "?";
        assertThat(Jdbc.update(
                        dataSource,
                        "update qw_user_profile set meta = " + json + " where id = ?",
                        stored.toString(),
                        user.id().value()))
                .isEqualTo(1);
        assertThat(userMeta.get(user.id(), otherCaps)).isPresent();
        Optional<MainQuery> query =
                listing(Set.of("is_archive", "is_author"), Optional.of(new Queried.Author(user.id())));
        assertKinds(
                user.id().value(),
                query,
                List.of("wp_capabilities", "wp_user_level", otherPreferences),
                List.of(otherCaps, otherLevel));
        assertKinds(
                Optional.of(other),
                user.id().value(),
                query,
                List.of(otherCaps, otherLevel, "user_level", "roles"),
                List.of("wp_capabilities", "wp_user_level"));
    }

    @Test
    void currentOnAPostTypeArchive() throws Exception {
        // only the exact archive link is current there, whatever the kind; the archive's queried id is 0, so no id
        // matches; on the front page the archive links are not current
        fixtures.create(
                PostChanges.builder().type("book").status("publish").title("B1").content(""));
        String home = home();
        String archive = home + "/?post_type=book";
        assertThat(CoreRenders.inRequest(scope -> links.postTypeArchive("book").orElse(""))
                        .html())
                .isEqualTo(archive);
        String markup = link("exact", "", archive)
                + link("exactc", "\"kind\":\"custom\"", archive)
                + link("slash", "", archive + "/")
                + link("case", "", home + "/?post_type=Book")
                + link("rel", "", "/?post_type=book")
                + link("enc", "", home + "/?post_type=b%6Fok")
                + link("name0", "\"kind\":\"name\",\"id\":0", "/n0")
                + link("name", "\"kind\":\"name\"", "/n")
                + link("label0", "\"kind\":\"label\",\"id\":0", "/l0")
                + link("pt0", "\"kind\":\"post-type\",\"id\":0", "/p0")
                + link("public0", "\"kind\":\"public\",\"id\":0", "/pu")
                + link("hier0", "\"kind\":\"hierarchical\",\"id\":0", "/h0")
                + link("custom0", "\"kind\":\"custom\",\"id\":0", "/c0")
                + link("exact-id", "\"kind\":\"name\",\"id\":5", archive);
        Optional<MainQuery> query =
                listing(Set.of("is_archive", "is_post_type_archive"), Optional.of(new Queried.PostType("book")));
        assertThat(render(Optional.empty(), query, markup).html())
                .isEqualTo(current("exact", archive)
                        + current("exactc", archive)
                        + plain("slash", archive + "/")
                        + plain("case", home + "/?post_type=Book")
                        + plain("rel", "/?post_type=book")
                        + plain("enc", home + "/?post_type=b%6Fok")
                        + plain("name0", "/n0")
                        + plain("name", "/n")
                        + plain("label0", "/l0")
                        + plain("public0", "/pu")
                        + plain("hier0", "/h0")
                        + plain("custom0", "/c0")
                        + current("exact-id", archive));
        String front = link("book", "", archive) + link("post", "", home);
        assertThat(render(Optional.empty(), listing(Set.of("is_home", "is_front_page"), Optional.empty()), front)
                        .html())
                .isEqualTo(plain("book", archive) + plain("post", home));
    }

    @Test
    void emptyLabelAndSubmenus() throws Exception {
        // inner links make a submenu with has-child; an empty label renders nothing, children included; a child that
        // renders nothing, and saved HTML that is no block, make none; no chevron outside a navigation
        PostSnapshot draft = fixtures.create(PostFixtures.page("Draft", "").status("draft"));
        String markup = parent(
                        "{\"label\":\"Top\",\"url\":\"https://example.com/t\"}",
                        link("Sub", "", "https://example.com/s"))
                + parent("{\"label\":\"\",\"url\":\"https://example.com/e\"}", link("x", "", "/x"))
                + parent(
                        "{\"label\":\"H\",\"url\":\"/h\"}",
                        link("D", "\"kind\":\"post-type\",\"id\":" + id(draft), "/d"))
                + parent("{\"label\":\"P\",\"url\":\"/p\"}", "<p> </p>\n")
                + parent("{\"label\":\"Cur\",\"url\":\"/c\"}", link("about current-menu-item", "", "/a"));
        assertThat(render(Optional.empty(), Optional.empty(), markup).html())
                .isEqualTo(CHILD_LI + A + " href=\"https://example.com/t\">" + LABEL + "Top</span></a>" + SUBMENU
                        + plain("Sub", "https://example.com/s") + "</ul></li>" + plain("H", "/h") + plain("P", "/p")
                        + CHILD_LI + A + " href=\"/c\">" + LABEL + "Cur</span></a>" + SUBMENU
                        + plain("about current-menu-item", "/a") + "</ul></li>");
    }

    @Test
    void submenuIconFromTheContext() {
        // the chevron follows the link when the context's showSubmenuIcon is not empty as PHP reads it
        Block parsed = WpBlocks.parse(parent("{\"label\":\"Top\",\"url\":\"/t\"}", link("Sub", "", "/s")))
                .get(0);
        String withIcon = CHILD_LI + A + " href=\"/t\">" + LABEL + "Top</span></a>" + ICON + SUBMENU
                + plain("Sub", "/s") + "</ul></li>";
        String without =
                CHILD_LI + A + " href=\"/t\">" + LABEL + "Top</span></a>" + SUBMENU + plain("Sub", "/s") + "</ul></li>";
        JsonNodeFactory json = JsonNodeFactory.instance;
        assertThat(inContext(parsed, json.objectNode().put("showSubmenuIcon", true)))
                .isEqualTo(withIcon);
        assertThat(inContext(parsed, json.objectNode().put("showSubmenuIcon", "0")))
                .isEqualTo(without);
        assertThat(inContext(parsed, json.objectNode().put("showSubmenuIcon", 1)))
                .isEqualTo(withIcon);
        assertThat(inContext(parsed, json.objectNode())).isEqualTo(without);
    }

    // ---- helpers

    private void assertCases(String[][] cases) {
        for (String[] c : cases) {
            assertThat(render(Optional.empty(), Optional.empty(), c[0]).html())
                    .as(c[0])
                    .isEqualTo(c[1]);
        }
    }

    /** Each kind on a link with {@code id}, under {@code query}: current for {@code current}, plain for {@code not}. */
    private void assertKinds(long id, Optional<MainQuery> query, List<String> current, List<String> not) {
        assertKinds(Optional.empty(), id, query, current, not);
    }

    /** {@link #assertKinds(long, Optional, List, List)} rendered on {@code site} (the main site when empty). */
    private void assertKinds(
            Optional<SiteId> site, long id, Optional<MainQuery> query, List<String> current, List<String> not) {
        for (String kind : current) {
            String markup = link("k" + kind, "\"kind\":\"" + kind + "\",\"id\":" + id, "/" + kind.strip());
            assertThat(renderOn(site, query, markup).html())
                    .as("kind %s", kind)
                    .isEqualTo(current("k" + kind, "/" + kind.strip()));
        }
        for (String kind : not) {
            String markup = link("k" + kind, "\"kind\":\"" + kind + "\",\"id\":" + id, "/" + kind.strip());
            assertThat(renderOn(site, query, markup).html())
                    .as("kind %s", kind)
                    .isEqualTo(plain("k" + kind, "/" + kind.strip()));
        }
    }

    private static String link(String label, String extra, String url) {
        return "<!-- wp:navigation-link {\"label\":\"" + label + "\"" + (extra.isEmpty() ? "" : "," + extra)
                + ",\"url\":\"" + url + "\"} /-->";
    }

    private static String parent(String attributes, String inner) {
        return "<!-- wp:navigation-link " + attributes + " -->" + inner + "<!-- /wp:navigation-link -->";
    }

    private static String plain(String label, String url) {
        return LI + A + " href=\"" + url + "\">" + LABEL + label + END;
    }

    private static String current(String label, String url) {
        return CURRENT_LI + A + " href=\"" + url + "\" aria-current=\"page\">" + LABEL + label + END;
    }

    private static long id(PostSnapshot post) {
        return post.id().value();
    }

    private String home() {
        return CoreRenders.inRequest(scope -> links.home()).html();
    }

    private static Optional<MainQuery> termQuery(TermSnapshot term) {
        return listing(Set.of("is_archive", "is_category"), Optional.of(new Queried.Term(term.id(), "category")));
    }

    private static Optional<MainQuery> listing(Set<String> conditionals, Optional<Queried> queried) {
        return Optional.of(
                new MainQuery(List.of(), 0, 0, 0, 0, conditionals, queried, Map.of(), Optional.empty(), "/", Map.of()));
    }

    private void setMeta(PostSnapshot post, String key, String value) throws Exception {
        sites.call(
                PostFixtures.MAIN,
                () -> system.call(() -> {
                    meta.update(post.id(), key, TextNode.valueOf(value));
                    return null;
                }));
    }

    private PostSnapshot reread(PostSnapshot post) throws Exception {
        return sites.call(
                PostFixtures.MAIN, () -> system.call(() -> posts.find(post.id()).orElseThrow()));
    }

    /** An administrator of the main site. */
    private UserId administrator() throws Exception {
        UserProfile admin = fixtures.user("Link Admin", Optional.empty());
        fixtures.member(PostFixtures.MAIN, admin.id(), "administrator");
        return admin.id();
    }

    /** {@code parsed} rendered with {@code context} as its available context, as a navigation passes it. */
    private String inContext(Block parsed, ObjectNode context) {
        return CoreRenders.inRequest(scope -> renders.render(parsed, context, true))
                .html();
    }

    /** WordPress's {@code do_blocks(markup)} as {@code viewer} (a visitor when empty) under {@code query}. */
    private CoreRenders.Rendered render(Optional<UserId> viewer, Optional<MainQuery> query, String markup) {
        return CoreRenders.inRequest(scope -> {
            viewer.ifPresent(user -> Arc.container()
                    .instance(CurrentIdentityAssociation.class)
                    .get()
                    .setIdentity(identity(user)));
            query.ifPresent(queries::set);
            StringBuilder out = new StringBuilder();
            for (Block block : WpBlocks.parse(markup)) {
                out.append(rendering.render(block, OptionalLong.empty()));
            }
            return out.toString();
        });
    }

    /** {@code markup} for a visitor under {@code query}, on {@code site} (the main site when empty). */
    private CoreRenders.Rendered renderOn(Optional<SiteId> site, Optional<MainQuery> query, String markup) {
        if (site.isEmpty()) {
            return render(Optional.<UserId>empty(), query, markup);
        }
        return CoreRenders.inRequest(scope -> {
            try {
                return sites.call(site.get(), () -> {
                    query.ifPresent(queries::set);
                    StringBuilder out = new StringBuilder();
                    for (Block block : WpBlocks.parse(markup)) {
                        out.append(rendering.render(block, OptionalLong.empty()));
                    }
                    return out.toString();
                });
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
    }

    /** The identity a logged-in user's request has. */
    private static QuarkusSecurityIdentity identity(UserId user) {
        String subject = "user-" + user.value();
        return QuarkusSecurityIdentity.builder()
                .setPrincipal(new QuarkusPrincipal(subject))
                .addAttribute(QuarkWordPrincipal.ATTRIBUTE, new QuarkWordPrincipal(user, subject))
                .build();
    }

    // ---- WordPress's outputs for the same markup (generated from its php runs)

    /** URLs of each scheme and shape through esc_url. */
    private static final String[][] URL_ESCAPES = {
        {
            "<!-- wp:navigation-link {\"label\":\"u0\",\"url\":\"javascript:alert(1)\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"\"><span class=\"wp-block-navigation-item__label\">u0</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u1\",\"url\":\"JaVaScRiPt:alert(1)\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"\"><span class=\"wp-block-navigation-item__label\">u1</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u2\",\"url\":\" javascript:x\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"\"><span class=\"wp-block-navigation-item__label\">u2</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u3\",\"url\":\"java\\nscript:x\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"\"><span class=\"wp-block-navigation-item__label\">u3</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u4\",\"url\":\"&#106;avascript:x\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"\"><span class=\"wp-block-navigation-item__label\">u4</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u5\",\"url\":\"data:text/html,<b>x</b>\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"\"><span class=\"wp-block-navigation-item__label\">u5</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u6\",\"url\":\"vbscript:x\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"\"><span class=\"wp-block-navigation-item__label\">u6</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u7\",\"url\":\"javascript:alert(1)?q=%2520\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"\"><span class=\"wp-block-navigation-item__label\">u7</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u8\",\"url\":\"mailto:a@example.com\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"mailto:a@example.com\"><span class=\"wp-block-navigation-item__label\">u8</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u9\",\"url\":\"tel:+1 555\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"tel:+1%20555\"><span class=\"wp-block-navigation-item__label\">u9</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u10\",\"url\":\"#top\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"#top\"><span class=\"wp-block-navigation-item__label\">u10</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u11\",\"url\":\"//cdn.example.com/x\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"//cdn.example.com/x\"><span class=\"wp-block-navigation-item__label\">u11</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u12\",\"url\":\"/relative path\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/relative%20path\"><span class=\"wp-block-navigation-item__label\">u12</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u13\",\"url\":\"https://exa mple.com/ x\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://exa%20mple.com/%20x\"><span class=\"wp-block-navigation-item__label\">u13</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u14\",\"url\":\"https://example.com/?a=1&b=2\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/?a=1&#038;b=2\"><span class=\"wp-block-navigation-item__label\">u14</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u15\",\"url\":\"https://example.com/?a=1&amp;b=2\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/?a=1&#038;b=2\"><span class=\"wp-block-navigation-item__label\">u15</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u16\",\"url\":\"https://example.com/'\\\"<>\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/&#039;\"><span class=\"wp-block-navigation-item__label\">u16</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u17\",\"url\":\"https://example.com/?q=a%20b%26c&r=%3Cx%3E\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/?q=a%20b%26c&#038;r=%3Cx%3E\"><span class=\"wp-block-navigation-item__label\">u17</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u18\",\"url\":\"\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"\"><span class=\"wp-block-navigation-item__label\">u18</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u19\",\"url\":\"0\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"http://0\"><span class=\"wp-block-navigation-item__label\">u19</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u20\",\"url\":\" \"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"\"><span class=\"wp-block-navigation-item__label\">u20</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u21\",\"url\":\"ftp://f.example/x\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"ftp://f.example/x\"><span class=\"wp-block-navigation-item__label\">u21</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u22\",\"url\":\"irc://i/x\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"irc://i/x\"><span class=\"wp-block-navigation-item__label\">u22</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u23\",\"url\":\"x:y\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"\"><span class=\"wp-block-navigation-item__label\">u23</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u24\",\"url\":\"https://example.com/\u00e9?\u00fc=1\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/\u00e9?\u00fc=1\"><span class=\"wp-block-navigation-item__label\">u24</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u25\",\"url\":\"https://example.com/\\u0000x\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/x\"><span class=\"wp-block-navigation-item__label\">u25</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u26\",\"url\":\"HTTPS://EXAMPLE.COM/A\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://EXAMPLE.COM/A\"><span class=\"wp-block-navigation-item__label\">u26</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u27\",\"url\":\"https://example.com/%0A\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/\"><span class=\"wp-block-navigation-item__label\">u27</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u28\",\"url\":\"https://example.com/?q=a%250Ab\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/?q=ab\"><span class=\"wp-block-navigation-item__label\">u28</span></a></li>"
        },
    };

    /** URLs whose query values are encoded once, twice or not at all. */
    private static final String[][] URL_DECODES = {
        {
            "<!-- wp:navigation-link {\"label\":\"u0\",\"url\":\"https://example.com/a%2Fb?q=a%2520b\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/a/b?q=a%20b\"><span class=\"wp-block-navigation-item__label\">u0</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u1\",\"url\":\"https://example.com/a%2Fb?q=a%20b\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/a%2Fb?q=a%20b\"><span class=\"wp-block-navigation-item__label\">u1</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u2\",\"url\":\"https://example.com/p%2520x\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/p%2520x\"><span class=\"wp-block-navigation-item__label\">u2</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u3\",\"url\":\"https://example.com/?q=0&r=%2520\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/?q=0&#038;r=%20\"><span class=\"wp-block-navigation-item__label\">u3</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u4\",\"url\":\"https://example.com/?q=%2522%253E%253Cscript%253E\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/?q=%22%3E%3Cscript%3E\"><span class=\"wp-block-navigation-item__label\">u4</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u5\",\"url\":\"https://example.com/?q=%2522&x=%22%3E%3Cb%3E\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/?q=%22&#038;x=b\"><span class=\"wp-block-navigation-item__label\">u5</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u6\",\"url\":\"https://example.com/?a[]=%2520\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/?a%5B%5D=%2520\"><span class=\"wp-block-navigation-item__label\">u6</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u7\",\"url\":\"https://example.com/?a[k]=%2520\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/?a%5Bk%5D=%2520\"><span class=\"wp-block-navigation-item__label\">u7</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u8\",\"url\":\"https://example.com/?%2520=x\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/?%2520=x\"><span class=\"wp-block-navigation-item__label\">u8</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u9\",\"url\":\"https://example.com/?q=%25\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/?q=%25\"><span class=\"wp-block-navigation-item__label\">u9</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u10\",\"url\":\"https://example.com/?q=%2541\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/?q=%41\"><span class=\"wp-block-navigation-item__label\">u10</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u11\",\"url\":\"https://example.com/?q=%25zz\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/?q=%25zz\"><span class=\"wp-block-navigation-item__label\">u11</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u12\",\"url\":\"https://example.com/?q=a%2Bb\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/?q=a%2Bb\"><span class=\"wp-block-navigation-item__label\">u12</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u13\",\"url\":\"https://example.com/?q=a+b%2520\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/?q=a+b%20\"><span class=\"wp-block-navigation-item__label\">u13</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u14\",\"url\":\"https://example.com/?q=%252B\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/?q=%2B\"><span class=\"wp-block-navigation-item__label\">u14</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u15\",\"url\":\"https://example.com/#f%2520\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/#f%2520\"><span class=\"wp-block-navigation-item__label\">u15</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u16\",\"url\":\"https://example.com/?#q=%2520\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/?#q=%2520\"><span class=\"wp-block-navigation-item__label\">u16</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u17\",\"url\":\"/rel?q=%2520&b=a b\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/rel?q=%20&#038;b=a%20b\"><span class=\"wp-block-navigation-item__label\">u17</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u18\",\"url\":\"?q=%2520\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"?q=%20\"><span class=\"wp-block-navigation-item__label\">u18</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u19\",\"url\":\"http:///x?q=%2520\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"http:///x?q=%2520\"><span class=\"wp-block-navigation-item__label\">u19</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u20\",\"url\":\"//h?q=%2520\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"//h?q=%20\"><span class=\"wp-block-navigation-item__label\">u20</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u21\",\"url\":\"mailto:a@b.c?subject=%2520x\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"mailto:a@b.c?subject=%20x\"><span class=\"wp-block-navigation-item__label\">u21</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u22\",\"url\":\"https://example.com/?q=%252520\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/?q=%2520\"><span class=\"wp-block-navigation-item__label\">u22</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u23\",\"url\":\"https://example.com/?q=%2520&r=%E2%80%99\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/?q=%20&#038;r=\u2019\"><span class=\"wp-block-navigation-item__label\">u23</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u24\",\"url\":\"https://example.com/?q=%2500\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/?q=%00\"><span class=\"wp-block-navigation-item__label\">u24</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u25\",\"url\":\"https://example.com/?q=\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/?q=\"><span class=\"wp-block-navigation-item__label\">u25</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u26\",\"url\":\"https://example.com/?q\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/?q\"><span class=\"wp-block-navigation-item__label\">u26</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u27\",\"url\":\"https://example.com/?=%2520\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/?=%2520\"><span class=\"wp-block-navigation-item__label\">u27</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u28\",\"url\":\"https://example.com/?q=%2520#x%2Fy\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/?q=%20#x/y\"><span class=\"wp-block-navigation-item__label\">u28</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u29\",\"url\":\"https://example.com/?q=%2526amp%253B\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/?q=%26amp%3B\"><span class=\"wp-block-navigation-item__label\">u29</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u30\",\"url\":\"https://example.com/?q=%u0041%2520\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/?q=%u0041%20\"><span class=\"wp-block-navigation-item__label\">u30</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u31\",\"url\":\"https://example.com/?q=%2520&q=a\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/?q=%2520&#038;q=a\"><span class=\"wp-block-navigation-item__label\">u31</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u32\",\"url\":\"https://example.com/?q=a&q=%2520\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/?q=a&#038;q=%20\"><span class=\"wp-block-navigation-item__label\">u32</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u33\",\"url\":\"https://example.com/?q.x=%2520\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/?q.x=%20\"><span class=\"wp-block-navigation-item__label\">u33</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u34\",\"url\":\"https://example.com/?q%20x=%2520\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/?q%20x=%20\"><span class=\"wp-block-navigation-item__label\">u34</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u35\",\"url\":\"https://example.com:8080/?q=%2520\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com:8080/?q=%20\"><span class=\"wp-block-navigation-item__label\">u35</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u36\",\"url\":\"https://u:p@example.com/?q=%2520\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://u:p@example.com/?q=%20\"><span class=\"wp-block-navigation-item__label\">u36</span></a></li>"
        },
    };

    /** URLs of other JSON types. */
    private static final String[][] URL_TYPES = {
        {
            "<!-- wp:navigation-link {\"label\":\"n\",\"url\":5} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\" ><span class=\"wp-block-navigation-item__label\">n</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"t\",\"url\":true} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\" ><span class=\"wp-block-navigation-item__label\">t</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"l\",\"url\":[\"x\"]} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\" ><span class=\"wp-block-navigation-item__label\">l</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"o\",\"url\":{\"a\":\"b\"}} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\" ><span class=\"wp-block-navigation-item__label\">o</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"z\",\"url\":null} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\" ><span class=\"wp-block-navigation-item__label\">z</span></a></li>"
        },
    };

    /** Labels, descriptions, titles, rels, nofollow and opensInNewTab values. */
    private static final String[][] LABELS = {
        {
            "<!-- wp:navigation-link {\"label\":\"<strong>Bold</strong> <script>x</script><img src=x onerror=y>\",\"url\":\"javascript:alert(1)\",\"title\":\"T \\\"q\\\" <b>\",\"rel\":\"nofollow \\\"x\\\"\",\"opensInNewTab\":true,\"description\":\"<em>D</em><script>z</script>\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"\" target=\"_blank\"   rel=\"nofollow &quot;x&quot;\" title=\"T &quot;q&quot; &lt;b&gt;\"><span class=\"wp-block-navigation-item__label\"><strong>Bold</strong> x<img src=\"x\"></span><span class=\"wp-block-navigation-item__description\"><em>D</em>z</span></a></li>"
        },
        {"<!-- wp:navigation-link {\"label\":\"0\",\"url\":\"/z\"} /-->", ""},
        {
            "<!-- wp:navigation-link {\"label\":\" \",\"url\":\"/s\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/s\"><span class=\"wp-block-navigation-item__label\"> </span></a></li>"
        },
        {"<!-- wp:navigation-link {\"label\":5,\"url\":\"/n\"} /-->", ""},
        {"<!-- wp:navigation-link {\"label\":true,\"url\":\"/t\"} /-->", ""},
        {
            "<!-- wp:navigation-link {\"label\":\"A &amp; B &lt; <a href=\\\"/in\\\">in</a> \u201cq\u201d -- 's\",\"url\":\"/e\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/e\"><span class=\"wp-block-navigation-item__label\">A &amp; B &lt; <a href=\"/in\">in</a> \u201cq\u201d -- 's</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"nul\\u0000l\",\"url\":\"/nul\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/nul\"><span class=\"wp-block-navigation-item__label\">null</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"d0\",\"description\":\"0\",\"url\":\"/d0\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/d0\"><span class=\"wp-block-navigation-item__label\">d0</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"d5\",\"description\":5,\"url\":\"/d5\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/d5\"><span class=\"wp-block-navigation-item__label\">d5</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"de\",\"description\":\"\",\"url\":\"/de\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/de\"><span class=\"wp-block-navigation-item__label\">de</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"t0\",\"title\":\"0\",\"url\":\"/t0\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/t0\" title=\"0\"><span class=\"wp-block-navigation-item__label\">t0</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"te\",\"title\":\"\",\"url\":\"/te\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/te\" title=\"\"><span class=\"wp-block-navigation-item__label\">te</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"tn\",\"title\":7,\"url\":\"/tn\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/tn\"><span class=\"wp-block-navigation-item__label\">tn</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"r0\",\"rel\":\"0\",\"url\":\"/r0\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/r0\" rel=\"0\"><span class=\"wp-block-navigation-item__label\">r0</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"re\",\"rel\":\"\",\"url\":\"/re\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/re\" rel=\"\"><span class=\"wp-block-navigation-item__label\">re</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"rn\",\"rel\":\"noopener\",\"nofollow\":true,\"url\":\"/rn\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/rn\" rel=\"noopener\"><span class=\"wp-block-navigation-item__label\">rn</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"nf\",\"nofollow\":true,\"url\":\"/nf\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/nf\" rel=\"nofollow\"><span class=\"wp-block-navigation-item__label\">nf</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"nf1\",\"nofollow\":1,\"url\":\"/nf1\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/nf1\" rel=\"nofollow\"><span class=\"wp-block-navigation-item__label\">nf1</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"nff\",\"nofollow\":false,\"url\":\"/nff\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/nff\"><span class=\"wp-block-navigation-item__label\">nff</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"ot1\",\"opensInNewTab\":1,\"url\":\"/o1\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/o1\"><span class=\"wp-block-navigation-item__label\">ot1</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"ots\",\"opensInNewTab\":\"true\",\"url\":\"/os\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/os\"><span class=\"wp-block-navigation-item__label\">ots</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"otf\",\"opensInNewTab\":false,\"url\":\"/of\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/of\"><span class=\"wp-block-navigation-item__label\">otf</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"all\",\"opensInNewTab\":true,\"nofollow\":true,\"title\":\"T\",\"description\":\"D\",\"url\":\"/all\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/all\" target=\"_blank\"   rel=\"nofollow\" title=\"T\"><span class=\"wp-block-navigation-item__label\">all</span><span class=\"wp-block-navigation-item__description\">D</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"nourl\",\"opensInNewTab\":true,\"rel\":\"r\",\"title\":\"T\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  target=\"_blank\"   rel=\"r\" title=\"T\"><span class=\"wp-block-navigation-item__label\">nourl</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"kind\",\"kind\":[\"x\"],\"type\":7,\"url\":\"/k\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/k\"><span class=\"wp-block-navigation-item__label\">kind</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"cls\",\"className\":\"c1 c2\",\"url\":\"/c\"} /-->",
            "<li class=\"wp-block-navigation-item c1 c2 wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/c\"><span class=\"wp-block-navigation-item__label\">cls</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"sty\",\"style\":{\"typography\":{\"fontSize\":\"20px\"}},\"fontSize\":\"large\",\"url\":\"/f\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link has-large-font-size\"><a class=\"wp-block-navigation-item__content\"  href=\"/f\"><span class=\"wp-block-navigation-item__label\">sty</span></a></li>"
        },
    };

    /** The spaces around a new tab's target, alone and with other attributes. */
    private static final String[][] SPACES = {
        {
            "<!-- wp:navigation-link {\"label\":\"tg\",\"opensInNewTab\":true,\"url\":\"/tg\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/tg\" target=\"_blank\"  ><span class=\"wp-block-navigation-item__label\">tg</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"tgt\",\"opensInNewTab\":true,\"title\":\"T\",\"url\":\"/tgt\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/tgt\" target=\"_blank\"   title=\"T\"><span class=\"wp-block-navigation-item__label\">tgt</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"rel\",\"rel\":\"r\",\"url\":\"/r\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/r\" rel=\"r\"><span class=\"wp-block-navigation-item__label\">rel</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"nft\",\"nofollow\":true,\"title\":\"T\",\"url\":\"/nft\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/nft\" rel=\"nofollow\" title=\"T\"><span class=\"wp-block-navigation-item__label\">nft</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"nf0\",\"nofollow\":\"0\",\"url\":\"/nf0\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/nf0\"><span class=\"wp-block-navigation-item__label\">nf0</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"nfs\",\"nofollow\":\"true\",\"url\":\"/nfs\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/nfs\" rel=\"nofollow\"><span class=\"wp-block-navigation-item__label\">nfs</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"ot0\",\"opensInNewTab\":0,\"url\":\"/ot0\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/ot0\"><span class=\"wp-block-navigation-item__label\">ot0</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"tgnourl\",\"opensInNewTab\":true} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  target=\"_blank\"  ><span class=\"wp-block-navigation-item__label\">tgnourl</span></a></li>"
        },
    };

    /** Hostile URLs and labels. */
    private static final String[][] REVIEW = {
        {
            "<!-- wp:navigation-link {\"label\":\"u0\",\"url\":\"javascript:alert(1)\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"\"><span class=\"wp-block-navigation-item__label\">u0</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u1\",\"url\":\"JaVaScRiPt:alert(1)\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"\"><span class=\"wp-block-navigation-item__label\">u1</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u2\",\"url\":\"data:text/html,<script>alert(1)</script>\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"\"><span class=\"wp-block-navigation-item__label\">u2</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u3\",\"url\":\"vbscript:msgbox(1)\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"\"><span class=\"wp-block-navigation-item__label\">u3</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u4\",\"url\":\"https://example.com/?q=%2522%253E%253Cscript%253E\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/?q=%22%3E%3Cscript%3E\"><span class=\"wp-block-navigation-item__label\">u4</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u5\",\"url\":\"https://example.com/?q=%2522%253E%253Cscript%253Ealert(1)%253C/script%253E\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/?q=%22%3E%3Cscript%3Ealert(1)%3C/script%3E\"><span class=\"wp-block-navigation-item__label\">u5</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u6\",\"url\":\"\\\"><script>alert(1)</script>\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"http://scriptalert(1)/script\"><span class=\"wp-block-navigation-item__label\">u6</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"u7\",\"url\":\"https://example.com/\\u0000\\\"onmouseover=x\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"https://example.com/onmouseover=x\"><span class=\"wp-block-navigation-item__label\">u7</span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"<img src=x onerror=y>\",\"url\":\"/i\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/i\"><span class=\"wp-block-navigation-item__label\"><img src=\"x\"></span></a></li>"
        },
        {
            "<!-- wp:navigation-link {\"label\":\"\\\"><script>alert(1)</script>\",\"title\":\"\\\"><x\",\"rel\":\"\\\"><y\",\"description\":\"<svg onload=z>\",\"url\":\"/h\"} /-->",
            "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/h\" rel=\"&quot;&gt;&lt;y\" title=\"&quot;&gt;&lt;x\"><span class=\"wp-block-navigation-item__label\">\"&gt;alert(1)</span><span class=\"wp-block-navigation-item__description\"></span></a></li>"
        },
    };
}
