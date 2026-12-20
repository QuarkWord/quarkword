package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.coreblocks.deployment.BindingRequests.DATE;
import static org.quarkword.coreblocks.deployment.BindingRequests.ISO;
import static org.quarkword.coreblocks.deployment.BindingRequests.PUB_OUT;
import static org.quarkword.coreblocks.deployment.BindingRequests.metaKey;
import static org.quarkword.coreblocks.deployment.BindingRequests.p;
import static org.quarkword.coreblocks.deployment.BindingRequests.paragraph;
import static org.quarkword.coreblocks.deployment.BindingRequests.postData;

import com.fasterxml.jackson.databind.node.TextNode;
import io.quarkus.builder.BuildContext;
import io.quarkus.builder.BuildStep;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostTypeDefinition;
import org.quarkword.core.SiteId;
import org.quarkword.core.TaxonomyDefinition;
import org.quarkword.core.UserId;
import org.quarkword.core.deployment.spi.PostTypeBuildItem;
import org.quarkword.core.deployment.spi.TaxonomyBuildItem;
import org.quarkword.media.MediaSnapshot;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.MetaKeyDefinition;
import org.quarkword.posts.MetaKeyProvider;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.PostTypes;
import org.quarkword.taxonomy.TermSnapshot;

/**
 * The binding sources never print what WordPress 7.1.3 keeps from a viewer, on both databases: drafts, private,
 * scheduled and password-protected posts (an administrator without the cookie included), published posts of types
 * that are not publicly viewable, attachments of such posts, trashed posts, internal and unregistered meta keys (keys
 * protected as WordPress judges them byte by byte included), another site's post, and the terms of a taxonomy that is
 * not publicly queryable for a visitor or a user who is not a member. Each expected output is WordPress's for the same
 * posts, terms, viewer and markup.
 */
class BindingsVisibilityDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
                    BindingsVisibilityDbTest.class,
                    BindingRequests.class,
                    BindingRequests.MetaKeys.class,
                    BindingRequests.PidFilter.class,
                    BindingsVisibilityDbTest.ProtectedKeys.class,
                    CoreRenders.class,
                    TestMainQueries.class,
                    PostFixtures.class,
                    PostFixtures.Provisioner.class,
                    PinnedClock.class,
                    TermBlocksDbTest.class,
                    Bounded.class,
                    Jdbc.class)
            .addBuildChainCustomizer(chain -> chain.addBuildStep(new BuildStep() {
                        @Override
                        public void execute(BuildContext context) {
                            context.produce(new PostTypeBuildItem(PostTypeDefinition.builder("qwhidden")
                                    .publicly(false)
                                    .publiclyQueryable(false)
                                    .showInRest(true)
                                    .build()));
                            context.produce(new PostTypeBuildItem(PostTypeDefinition.builder("qwnq")
                                    .publicly(true)
                                    .publiclyQueryable(false)
                                    .showInRest(true)
                                    .build()));
                            // taxonomies: public, publicly queryable, shown in REST
                            taxonomy(context, "qwpriv", false, false, false);
                            taxonomy(context, "qwrest", false, false, true);
                            taxonomy(context, "qwpq", false, true, false);
                            taxonomy(context, "qwpub", true, false, false);
                        }
                    })
                    .produces(PostTypeBuildItem.class)
                    .produces(TaxonomyBuildItem.class)
                    .build());

    private static void taxonomy(
            BuildContext context, String key, boolean publicly, boolean queryable, boolean inRest) {
        context.produce(new TaxonomyBuildItem(TaxonomyDefinition.builder(key, List.of("post"))
                .publicly(publicly)
                .publiclyQueryable(queryable)
                .showInRest(inRest)
                .build()));
    }

    @Inject
    PostFixtures fixtures;

    @Inject
    BindingRequests requests;

    @Inject
    LinkBuilder links;

    @Inject
    PinnedClock clock;

    UserId admin;
    UserId author;
    UserId contributor;
    UserId subscriber;

    @BeforeEach
    void users() throws Exception {
        admin = user("Admin", "administrator");
        author = user("Author", "author");
        contributor = user("Contributor", "contributor");
        subscriber = user("Subscriber", "subscriber");
        clock.set(DATE);
    }

    @AfterEach
    void cleanUp() throws Exception {
        fixtures.cleanUp();
        clock.set(PinnedClock.START);
    }

    private UserId user(String name, String role) throws Exception {
        UserId id = fixtures.user(name, Optional.empty()).id();
        fixtures.member(PostFixtures.MAIN, id, role);
        return id;
    }

    /** A post of the admin with the meta of the php runs, of {@code type} and {@code status}, dated {@link #DATE}. */
    private PostSnapshot post(String type, String status, String password) throws Exception {
        PostChanges.Builder changes = PostFixtures.post("Meta " + status, "")
                .type(type)
                .status(status)
                .author(admin)
                .dateGmt(status.equals("future") ? Instant.parse("2030-01-01T00:00:00Z") : DATE);
        if (!password.isEmpty()) {
            changes.password(password);
        }
        PostSnapshot post = fixtures.create(changes);
        fixtures.meta(post, "pub", TextNode.valueOf(BindingRequests.PUB));
        fixtures.meta(post, "every", TextNode.valueOf("Every " + type));
        return post;
    }

    private String link(PostSnapshot post) {
        return CoreRenders.inRequest(scope -> links.post(post)).html();
    }

    /** The meta, date and link paragraphs, on the context post. */
    private static final String THREE = paragraph(metaKey("pub"), "Saved")
            + paragraph(postData("date"), "Saved")
            + paragraph(postData("link"), "Saved");

    private String as(Optional<UserId> viewer, PostSnapshot post, long given) {
        return requests.render(THREE, Optional.of(post), viewer, given);
    }

    @Test
    void neverPrintsWhatWordPressHides() throws Exception {
        SoftAssertions soft = new SoftAssertions();
        String saved = p("Saved").repeat(3);

        // a draft: its author and an administrator only, never a contributor or a visitor
        PostSnapshot draft = post("post", "draft", "");
        String draftValues = p(PUB_OUT) + p(ISO) + p(link(draft));
        soft.assertThat(as(Optional.empty(), draft, 0)).as("draft, visitor").isEqualTo(saved);
        soft.assertThat(as(Optional.of(contributor), draft, 0))
                .as("draft, contributor")
                .isEqualTo(saved);
        soft.assertThat(as(Optional.of(admin), draft, 0))
                .as("draft, administrator")
                .isEqualTo(draftValues);
        PostSnapshot own =
                fixtures.create(PostFixtures.post("Own", "").status("draft").author(contributor));
        fixtures.meta(own, "pub", TextNode.valueOf(BindingRequests.PUB));
        soft.assertThat(requests.render(
                        paragraph(metaKey("pub"), "Saved"), Optional.of(own), Optional.of(contributor), 0))
                .as("own draft, contributor")
                .isEqualTo(p(PUB_OUT));

        // a private post: an administrator, never a subscriber
        PostSnapshot hidden = post("post", "private", "");
        soft.assertThat(as(Optional.of(subscriber), hidden, 0))
                .as("private, subscriber")
                .isEqualTo(saved);
        soft.assertThat(as(Optional.of(admin), hidden, 0))
                .as("private, administrator")
                .isEqualTo(p(PUB_OUT) + p(ISO) + p(link(hidden)));

        // a scheduled post: an administrator, never an author who did not write it
        PostSnapshot future = post("post", "future", "");
        for (Optional<UserId> viewer :
                List.of(Optional.<UserId>empty(), Optional.of(subscriber), Optional.of(author))) {
            soft.assertThat(as(viewer, future, 0)).as("future, " + viewer).isEqualTo(saved);
        }

        // a password: only with the cookie, an administrator without it included
        PostSnapshot locked = post("post", "publish", "pw");
        String lockedValues = p(PUB_OUT) + p(ISO) + p(link(locked));
        soft.assertThat(as(Optional.empty(), locked, 0)).as("locked, no cookie").isEqualTo(saved);
        soft.assertThat(as(Optional.of(admin), locked, 0))
                .as("locked, administrator")
                .isEqualTo(saved);
        soft.assertThat(as(Optional.empty(), locked, locked.id().value()))
                .as("locked, cookie")
                .isEqualTo(lockedValues);

        // internal and unregistered keys, for every viewer
        PostSnapshot published = post("post", "publish", "");
        fixtures.meta(published, "_edit_lock", TextNode.valueOf("1700000000:1"));
        fixtures.meta(published, "_wp_attached_file", TextNode.valueOf("2026/01/secret.jpg"));
        fixtures.meta(published, " _x", TextNode.valueOf("Spaced"));
        fixtures.meta(published, "\u0009_y", TextNode.valueOf("Tabbed"));
        fixtures.meta(published, "unreg", TextNode.valueOf("Unregistered"));
        fixtures.meta(published, "hidden", TextNode.valueOf("Hidden"));
        fixtures.meta(published, "pageonly", TextNode.valueOf("Page only"));
        StringBuilder internal = new StringBuilder();
        List<String> keys = List.of("_edit_lock", "_wp_attached_file", "\u0009_y", "unreg", "hidden", "pageonly");
        for (String key : keys) {
            internal.append(paragraph(metaKey(key), "Saved"));
        }
        for (Optional<UserId> viewer :
                List.of(Optional.<UserId>empty(), Optional.of(subscriber), Optional.of(author), Optional.of(admin))) {
            soft.assertThat(requests.render(internal.toString(), Optional.of(published), viewer, 0))
                    .as("internal keys, " + viewer)
                    .isEqualTo(p("Saved").repeat(keys.size()));
        }

        // a space before the underscore is printable, so that key is not protected and prints, as in WordPress
        soft.assertThat(requests.render(paragraph(metaKey(" _x"), "Saved"), Optional.of(published)))
                .as("a key behind a space")
                .isEqualTo(p("Spaced"));

        // published posts of types that are not publicly viewable
        List<PostSnapshot> types = List.of(
                post("wp_block", "publish", ""),
                post("qwhidden", "publish", ""),
                post("qwnq", "publish", ""),
                post("wp_navigation", "publish", ""));
        List<String> forSubscriber = new ArrayList<>();
        StringBuilder typed = new StringBuilder();
        for (PostSnapshot post : types) {
            String target = ",\"qwPid\":" + post.id().value() + ",\"qwType\":\"" + post.type() + "\"";
            typed.append(paragraph(metaKey("every"), target, "Saved meta"))
                    .append(paragraph(postData("date"), target, "Saved date"));
            forSubscriber.add(
                    post.type().equals("wp_block")
                            ? p("Saved meta") + p("Saved date")
                            : p("Every " + post.type()) + p(ISO));
        }
        soft.assertThat(requests.render(typed.toString(), Optional.empty()))
                .as("not viewable, visitor")
                .isEqualTo((p("Saved meta") + p("Saved date")).repeat(types.size()));
        soft.assertThat(requests.render(typed.toString(), Optional.empty(), Optional.of(subscriber), 0))
                .as("not viewable, subscriber")
                .isEqualTo(String.join("", forSubscriber));
        soft.assertThat(requests.render(
                        BindingRequests.navigationLink(
                                "B",
                                Long.toString(types.get(0).id().value()),
                                "http://old/b",
                                "\"metadata\":{\"bindings\":{\"url\":" + postData("link") + "}}"),
                        Optional.of(published)))
                .as("navigation link to a synced pattern, visitor")
                .isEqualTo(BindingRequests.item("http://old/b", "B"));

        // attachments take their parent's status; a trashed post only for an administrator
        PostSnapshot draftParent = post("post", "draft", "");
        MediaSnapshot ofDraft =
                fixtures.image(PostFixtures.MAIN, "of-draft.jpg", 4, 3, "", Optional.of(draftParent.id()));
        MediaSnapshot orphan = fixtures.image(PostFixtures.MAIN, "orphan.jpg", 4, 3, "", Optional.empty());
        MediaSnapshot ofPublished =
                fixtures.image(PostFixtures.MAIN, "of-published.jpg", 4, 3, "", Optional.of(published.id()));
        PostSnapshot trashed = post("post", "publish", "");
        String trashedLink = link(trashed);
        fixtures.trash(trashed);
        List<PostSnapshot> attached = new ArrayList<>();
        for (MediaSnapshot image : List.of(ofDraft, orphan, ofPublished)) {
            attached.add(image.post());
            fixtures.meta(image.post(), "every", TextNode.valueOf("Every attachment"));
        }
        StringBuilder ofThem = new StringBuilder();
        for (PostSnapshot post : List.of(attached.get(0), attached.get(1), attached.get(2), trashed)) {
            String target = ",\"qwPid\":" + post.id().value() + ",\"qwType\":null";
            ofThem.append(paragraph(metaKey("every"), target, "Saved"))
                    .append(paragraph(postData("date"), target, "Saved"))
                    .append(paragraph(postData("link"), target, "Saved"));
        }
        String shown = p("Every attachment")
                + p(ISO)
                + p(link(attached.get(1)))
                + p("Every attachment")
                + p(ISO)
                + p(link(attached.get(2)));
        for (Optional<UserId> viewer : List.of(Optional.<UserId>empty(), Optional.of(subscriber))) {
            soft.assertThat(requests.render(ofThem.toString(), Optional.empty(), viewer, 0))
                    .as("attachments and a trashed post, " + viewer)
                    .isEqualTo(saved + shown + saved);
        }
        soft.assertThat(requests.render(ofThem.toString(), Optional.empty(), Optional.of(admin), 0))
                .as("attachments and a trashed post, administrator")
                .isEqualTo(p("Every attachment")
                        + p(ISO)
                        + p(link(attached.get(0)))
                        + shown
                        + p("Every post")
                        + p(ISO)
                        + p(trashedLink));

        // another site's post names no post here: emptied with a public global post, the saved value without one
        SiteId elsewhere = fixtures.site("elsewhere");
        PostSnapshot foreign =
                fixtures.create(elsewhere, PostFixtures.post("Foreign", "").dateGmt(DATE));
        fixtures.meta(foreign, "pub", TextNode.valueOf("Foreign secret"));
        String atForeign = ",\"qwPid\":" + foreign.id().value();
        String foreignThree = paragraph(metaKey("pub"), atForeign, "Saved")
                + paragraph(postData("date"), atForeign, "Saved")
                + paragraph(postData("link"), atForeign, "Saved");
        soft.assertThat(requests.render(foreignThree, Optional.of(published)))
                .as("another site's post, public global post")
                .isEqualTo(p("") + p("") + p("Saved"));
        soft.assertThat(requests.render(foreignThree, Optional.empty()))
                .as("another site's post, no global post")
                .isEqualTo(saved);

        // an id naming no post with a global post that is protected, a draft, or a draft an administrator may read
        String missing = paragraph(metaKey("every"), ",\"qwPid\":999999", "Saved")
                + paragraph(postData("date"), ",\"qwPid\":999999", "Saved");
        soft.assertThat(requests.render(missing, Optional.of(locked)))
                .as("missing post, protected global post")
                .isEqualTo(p("Saved").repeat(2));
        soft.assertThat(requests.render(missing, Optional.of(draft), Optional.of(admin), 0))
                .as("missing post, draft global post, administrator")
                .isEqualTo(p("Saved").repeat(2));
        soft.assertAll();
    }

    @Test
    void aNegativePostIdReadsOnlyAPostTheViewerMayRead() throws Exception {
        PostSnapshot published = post("post", "publish", "");
        fixtures.meta(published, "every", TextNode.valueOf("Every"));
        PostSnapshot privately = post("post", "private", "");
        fixtures.meta(privately, "every", TextNode.valueOf("Private every"));
        PostSnapshot draft = post("post", "draft", "");
        fixtures.meta(draft, "every", TextNode.valueOf("Draft every"));
        PostSnapshot global = post("post", "publish", "");
        fixtures.meta(global, "every", TextNode.valueOf("Other every"));
        StringBuilder markup = new StringBuilder();
        for (PostSnapshot target : List.of(published, privately, draft)) {
            long id = target.id().value();
            markup.append(paragraph(metaKey("every"), ",\"qwPid\":" + -id, "Saved -"))
                    .append(paragraph(metaKey("every"), ",\"qwPid\":" + id, "Saved +"));
        }
        // WordPress, global post public, visitor: Every, Every, Private every, Saved +, Draft every, Saved +; the
        // private post and the draft read as a missing post here (core-blocks D85)
        assertThat(requests.render(markup.toString(), Optional.of(global)))
                .isEqualTo(p("Every") + p("Every") + p("") + p("Saved +") + p("") + p("Saved +"))
                .doesNotContain("Private every")
                .doesNotContain("Draft every");
        // an administrator may read the private post: WordPress prints it either way
        long q = privately.id().value();
        String both = paragraph(metaKey("every"), ",\"qwPid\":" + -q, "Saved -")
                + paragraph(metaKey("every"), ",\"qwPid\":" + q, "Saved +");
        assertThat(requests.render(both, Optional.of(global), Optional.of(admin), 0))
                .isEqualTo(p("Private every") + p("Private every"));
        // a protected post: WordPress prints its meta for a negative id without the password too (core-blocks D85)
        PostSnapshot protectedPost = post("post", "publish", "pw");
        fixtures.meta(protectedPost, "every", TextNode.valueOf("Protected every"));
        long w = protectedPost.id().value();
        String guarded = paragraph(metaKey("every"), ",\"qwPid\":" + -w, "Saved -")
                + paragraph(metaKey("every"), ",\"qwPid\":" + w, "Saved +");
        assertThat(requests.render(guarded, Optional.of(global))).isEqualTo(p("") + p("Saved +"));
        assertThat(requests.render(guarded, Optional.of(global), Optional.empty(), w))
                .isEqualTo(p("Protected every") + p("Protected every"));
        // a published synced pattern, a type that is not publicly viewable: WordPress prints its meta for a negative
        // id (core-blocks D85) and keeps the saved value for its own id
        PostSnapshot pattern = post("wp_block", "publish", "");
        fixtures.meta(pattern, "every", TextNode.valueOf("Block every"));
        long b = pattern.id().value();
        assertThat(requests.render(
                        paragraph(metaKey("every"), ",\"qwPid\":" + -b, "Saved -b")
                                + paragraph(metaKey("every"), ",\"qwPid\":" + b, "Saved +b"),
                        Optional.of(global)))
                .isEqualTo(p("") + p("Saved +b"));
        // other spellings of the draft's negative id, and post data, which reads no post for a negative id
        long id = draft.id().value();
        String spellings = paragraph(metaKey("every"), ",\"qwPid\":\"-" + id + "\"", "Saved")
                + paragraph(metaKey("every"), ",\"qwPid\":\"-" + id + ".0\"", "Saved")
                + paragraph(metaKey("every"), ",\"qwPid\":true", "Saved")
                + paragraph(postData("date"), ",\"qwPid\":" + -id, "Saved");
        assertThat(requests.render(spellings, Optional.of(global)))
                .isEqualTo(p("").repeat(4))
                .doesNotContain("Draft every");
    }

    /**
     * Keys registered for posts, shown in REST, whose first characters are not ASCII: which of them WordPress protects
     * depends on their UTF-8 bytes.
     */
    @ApplicationScoped
    public static class ProtectedKeys implements MetaKeyProvider {
        static final List<String> KEYS = List.of(
                "\u00E9_x",
                "\u00C9_x",
                "\u05D0_x",
                "\u200B_x",
                "\u00A0_x",
                "\u00AA_x",
                "\u00D7_x",
                "\u4E2D_x",
                "\uD83D\uDE00_x",
                "\uFEFF_x",
                "\u05D0\u00E9_x",
                "\u05D0\u200B_x",
                "\u05EA_x",
                "\u007F_x",
                "\u0080_x",
                "\u2028_x");

        @Override
        public List<MetaKeyDefinition> metaKeys(PostTypes types) {
            return KEYS.stream()
                    .map(key -> MetaKeyDefinition.builder(key)
                            .subtype("post")
                            .type("string")
                            .single()
                            .showInRest()
                            .build())
                    .toList();
        }
    }

    @Test
    void keysAreProtectedAsWordPressJudgesThem() throws Exception {
        PostSnapshot published = post("post", "publish", "");
        StringBuilder markup = new StringBuilder();
        StringBuilder expected = new StringBuilder();
        for (int i = 0; i < ProtectedKeys.KEYS.size(); i++) {
            String key = ProtectedKeys.KEYS.get(i);
            fixtures.meta(published, key, TextNode.valueOf("Value " + i));
            markup.append(paragraph(metaKey(key), "Saved " + i));
            // a Hebrew letter's two bytes, and DEL, are skipped before the underscore
            boolean hidden = key.startsWith("\u05D0_") || key.startsWith("\u007F");
            expected.append(p((hidden ? "Saved " : "Value ") + i));
        }
        assertThat(requests.render(markup.toString(), Optional.of(published))).isEqualTo(expected.toString());
    }

    @Test
    void termsOfTaxonomiesThatAreNotPubliclyQueryableNeedAMember() throws Exception {
        UserId outsider = fixtures.user("Outsider", Optional.empty()).id();
        String home = CoreRenders.inRequest(scope -> links.home()).html();
        SoftAssertions soft = new SoftAssertions();
        for (String taxonomy : List.of("qwpriv", "qwrest", "qwpq", "qwpub")) {
            TermSnapshot term = fixtures.term(taxonomy, "Vis term", 0);
            String at = ",\"qwTid\":" + term.id().value() + ",\"qwTax\":\"" + taxonomy + "\"";
            String markup = paragraph(BindingRequests.termData("name"), at, "Saved name")
                    + paragraph(BindingRequests.termData("link"), at, "Saved link");
            boolean queryable = taxonomy.equals("qwpq");
            String shown = p("Vis term")
                    + p(home + (queryable ? "/?qwpq=vis-term" : "/?taxonomy=" + taxonomy + "&#038;term=vis-term"));
            String kept = p("Saved name") + p("Saved link");
            soft.assertThat(requests.render(markup, Optional.empty()))
                    .as(taxonomy + ", visitor")
                    .isEqualTo(queryable ? shown : kept);
            soft.assertThat(requests.render(markup, Optional.empty(), Optional.of(subscriber), 0))
                    .as(taxonomy + ", subscriber")
                    .isEqualTo(shown);
            soft.assertThat(requests.render(markup, Optional.empty(), Optional.of(outsider), 0))
                    .as(taxonomy + ", a user who is not a member")
                    .isEqualTo(queryable ? shown : kept);
        }
        // a term template lists a taxonomy shown in REST to a visitor; its bound name is still kept from them
        TermSnapshot listed = fixtures.term("qwrest", "Listed", 0);
        String template = TermBlocksDbTest.tq(
                Map.of(
                        "taxonomy",
                        "\"qwrest\"",
                        "hideEmpty",
                        "false",
                        "include",
                        "[" + listed.id().value() + "]"),
                "<!-- wp:term-template -->" + paragraph(BindingRequests.termData("name"), "Saved")
                        + "<!-- wp:term-name /--><!-- /wp:term-template -->");
        String item = "<li class=\"wp-block-term term-" + listed.id().value() + " qwrest taxonomy-qwrest\">";
        soft.assertThat(requests.render(template, Optional.empty()))
                .as("term template, visitor")
                .isEqualTo(TermBlocksDbTest.OPEN + TermBlocksDbTest.UL + item + p("Saved")
                        + "<p class=\"wp-block-term-name\">Listed</p></li></ul></div>");
        soft.assertThat(requests.render(template, Optional.empty(), Optional.of(subscriber), 0))
                .as("term template, subscriber")
                .isEqualTo(TermBlocksDbTest.OPEN + TermBlocksDbTest.UL + item + p("Listed")
                        + "<p class=\"wp-block-term-name\">Listed</p></li></ul></div>");
        soft.assertAll();
    }
}
