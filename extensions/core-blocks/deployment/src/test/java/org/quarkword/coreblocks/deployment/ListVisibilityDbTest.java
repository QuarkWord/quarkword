package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.arc.Arc;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.runtime.Pipeline;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderContext;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.QuarkWordPrincipal;

/**
 * What the list blocks show to a visitor, an author, an editor and an administrator on one page of the list blocks'
 * site, on both databases, as WordPress 7.1.3 shows it (its php runs): only the posts each may read, never a draft, a
 * scheduled post or another site's post, and a protected post's title, classes and excerpt as its password decides.
 */
class ListVisibilityDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            ListVisibilityDbTest.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class);

    /** Every post of the site, twenty a page, without the sticky rule; each item's title and excerpt. */
    private static final String LIST = "<!-- wp:query {\"queryId\":1,\"query\":{\"perPage\":20,\"pages\":0,"
            + "\"offset\":0,\"postType\":\"post\",\"order\":\"desc\",\"orderBy\":\"date\",\"author\":\"\","
            + "\"search\":\"\",\"exclude\":[],\"sticky\":\"ignore\",\"inherit\":false}} -->"
            + "<div class=\"wp-block-query\">"
            + "<!-- wp:post-template --><!-- wp:post-title /--><!-- wp:post-excerpt /--><!-- /wp:post-template -->"
            + "</div><!-- /wp:query -->";

    private static final String PUBLIC_TITLES =
            "Kilo|Classic|Mike||India|Hotel|Protected: Echo|Delta|Charlie|Bravo|Alpha";

    private static final String READER_TITLES =
            "Kilo|Classic|Mike||India|Hotel|Private: Foxtrot|Protected: Echo|Delta|Charlie|Bravo|Alpha";

    @Inject
    PostFixtures fixtures;

    @Inject
    TestMainQueries queries;

    @Inject
    Pipeline pipeline;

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
    void listsShowWhatTheViewerMayRead() throws Exception {
        SiteId other = fixtures.site("Other site");
        fixtures.create(other, PostFixtures.post("Elsewhere", "<p>Content of Elsewhere.</p>"));
        String locked =
                "<li class=\"wp-block-post post-" + site.post("echo").id().value() + " post type-post"
                        + " status-publish format-standard post-password-required hentry category-uncategorized\">"
                        + "<h2 class=\"wp-block-post-title\">Protected: Echo</h2><div class=\"wp-block-post-excerpt\">"
                        + "<p class=\"wp-block-post-excerpt__excerpt\">"
                        + "There is no excerpt because this is a protected post. "
                        + "</p></div></li>";
        String privatePost =
                "<li class=\"wp-block-post post-" + site.post("foxtrot").id().value() + " post"
                        + " type-post status-private format-standard hentry category-uncategorized\">"
                        + "<h2 class=\"wp-block-post-title\">Private: Foxtrot</h2><div class=\"wp-block-post-excerpt\">"
                        + "<p class=\"wp-block-post-excerpt__excerpt\">Content of Foxtrot. </p></div></li>";

        // a visitor and an author (who may not read another author's private post)
        for (Optional<UserId> viewer :
                List.of(Optional.<UserId>empty(), Optional.of(site.carol().id()))) {
            String html = render(viewer, 0);
            assertThat(titles(html)).as("%s", viewer).isEqualTo(PUBLIC_TITLES);
            assertThat(html).as("%s", viewer).contains(locked).doesNotContain("Foxtrot", "Golf", "Lima", "Elsewhere");
        }
        // an editor and an administrator also read the private post
        for (UserId reader : List.of(site.bob().id(), site.alice().id())) {
            String html = render(Optional.of(reader), 0);
            assertThat(titles(html)).isEqualTo(READER_TITLES);
            assertThat(html).contains(locked, privatePost).doesNotContain("Golf", "Lima", "Elsewhere");
        }
        // with its password the protected post shows its excerpt and its protected class
        String unlocked = render(Optional.empty(), site.post("echo").id().value());
        assertThat(titles(unlocked)).isEqualTo(PUBLIC_TITLES);
        assertThat(unlocked)
                .contains("<li class=\"wp-block-post post-"
                        + site.post("echo").id().value() + " post type-post"
                        + " status-publish format-standard post-password-protected hentry category-uncategorized\">"
                        + "<h2 class=\"wp-block-post-title\">Protected: Echo</h2><div class=\"wp-block-post-excerpt\">"
                        + "<p class=\"wp-block-post-excerpt__excerpt\">Content of Echo. </p></div></li>");
    }

    /** The identity a logged-in user's request has. */
    private static QuarkusSecurityIdentity identity(UserId user) {
        String subject = "user-" + user.value();
        return QuarkusSecurityIdentity.builder()
                .setPrincipal(new QuarkusPrincipal(subject))
                .addAttribute(QuarkWordPrincipal.ATTRIBUTE, new QuarkWordPrincipal(user, subject))
                .build();
    }

    /** The item titles in order, joined by {@code |} (an untitled item gives an empty title). */
    private static String titles(String html) {
        List<String> found = new ArrayList<>();
        for (String item : html.split("<li ")) {
            if (!item.startsWith("class=\"wp-block-post ")) {
                continue;
            }
            String open = "<h2 class=\"wp-block-post-title\">";
            int at = item.indexOf(open);
            found.add(at < 0 ? "" : item.substring(at + open.length(), item.indexOf("</h2>", at)));
        }
        return String.join("|", found);
    }

    /** {@link #LIST} on the home page for {@code viewer}, whose cookie gives the password of {@code given}. */
    private String render(Optional<UserId> viewer, long given) {
        List<PostSnapshot> home = List.of(site.post("charlie"), site.post("kilo"));
        MainQuery main = new MainQuery(
                home,
                11,
                2,
                0,
                0,
                Set.of("is_home", "is_front_page"),
                Optional.empty(),
                Map.of(),
                Optional.of(home.get(0)),
                "/",
                Map.of());
        return CoreRenders.inRequest(scope -> {
                    viewer.ifPresent(user -> Arc.container()
                            .instance(CurrentIdentityAssociation.class)
                            .get()
                            .setIdentity(identity(user)));
                    queries.set(main);
                    Optional<RenderPost> global = Optional.of(home.get(0).renderPost());
                    return pipeline.doBlocks(LIST, new RenderContext() {
                        @Override
                        public SiteId site() {
                            return PostFixtures.MAIN;
                        }

                        @Override
                        public Optional<RenderPost> post() {
                            return global;
                        }

                        @Override
                        public boolean passwordGiven(PostId post) {
                            return post.value() == given;
                        }
                    });
                })
                .html();
    }
}
