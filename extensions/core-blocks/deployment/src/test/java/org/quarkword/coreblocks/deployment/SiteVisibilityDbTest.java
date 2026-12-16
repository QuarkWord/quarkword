package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.arc.Arc;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import io.quarkus.security.runtime.QuarkusPrincipal;
import io.quarkus.security.runtime.QuarkusSecurityIdentity;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.QuarkWordPrincipal;
import org.quarkword.security.UserProfile;

/**
 * What the site and structure blocks show to a visitor, an author and an administrator on one page, on both
 * databases, as WordPress 7.1.3 shows it (its php runs): only what is published and readable, never a draft, private,
 * protected or trashed structure (even to an administrator who may read it), never a post of another type in its
 * place, and nothing of another site. The structure block tasks add their blocks here.
 */
class SiteVisibilityDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            SiteVisibilityDbTest.class,
            CoreRenders.class,
            SitePatterns.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class);

    @Inject
    PostFixtures fixtures;

    @Inject
    BlockRendering rendering;

    @Inject
    ThemeSupports theme;

    @Inject
    LinkBuilder links;

    @AfterEach
    void cleanUp() throws Exception {
        fixtures.cleanUp();
    }

    @Test
    void structureShowsWhatWordPressShows() throws Exception {
        UserProfile author = fixtures.user("Structure Author", Optional.empty());
        fixtures.member(PostFixtures.MAIN, author.id(), "author");
        UserProfile admin = fixtures.user("Structure Admin", Optional.empty());
        fixtures.member(PostFixtures.MAIN, admin.id(), "administrator");
        String content = SitePatterns.paragraph("x");

        // synced patterns: a published one, and the author's own private, draft, protected and trashed ones; the
        // author's published post; and another site's published synced pattern
        PostSnapshot published = fixtures.syncedPattern(content, "publish", "");
        PostSnapshot privateOne = fixtures.create(owned("private", author.id(), content));
        PostSnapshot draft = fixtures.create(owned("draft", author.id(), content));
        PostSnapshot password =
                fixtures.create(owned("publish", author.id(), content).password("pw"));
        PostSnapshot trashed = fixtures.create(owned("publish", author.id(), content));
        fixtures.trash(trashed);
        PostSnapshot post = fixtures.create(PostFixtures.post("Post", content).author(author.id()));
        SiteId other = fixtures.site("Other structure site");
        PostSnapshot elsewhere = fixtures.create(
                other,
                PostChanges.builder()
                        .type("wp_block")
                        .status("publish")
                        .title("Elsewhere")
                        .content(SitePatterns.paragraph("elsewhere")));
        String markup = "[pub]" + block(published) + "[private]" + block(privateOne) + "[draft]" + block(draft)
                + "[password]" + block(password) + "[trash]" + block(trashed) + "[post]" + block(post)
                + "[other]" + block(elsewhere) + "[end]";

        String expected =
                "[pub]<p class=\"wp-block-paragraph\">x</p>[private][draft][password][trash][post][other][end]";
        for (Optional<UserId> viewer :
                List.of(Optional.<UserId>empty(), Optional.of(author.id()), Optional.of(admin.id()))) {
            CoreRenders.Rendered html = render(viewer, markup);
            assertThat(html.html()).as("%s", viewer).isEqualTo(expected);
            assertThat(html.styles()).as("%s", viewer).containsExactly("wp-block-paragraph", "wp-block-block");
        }

        // template parts of the active theme: a published one, a draft and a private one, and another site's
        // published part of the same theme and slug
        String stylesheet = theme.stylesheet();
        fixtures.templatePart(stylesheet, "shown", "header", SitePatterns.paragraph("part"), "publish");
        fixtures.templatePart(stylesheet, "drafted", "header", SitePatterns.paragraph("draft"), "draft");
        fixtures.templatePart(stylesheet, "hidden", "header", SitePatterns.paragraph("private"), "private");
        fixtures.templatePart(other, stylesheet, "remote", "header", SitePatterns.paragraph("remote"), "publish");
        String parts = "[pub]" + part("shown") + "[draft]" + part("drafted") + "[private]" + part("hidden") + "[other]"
                + part("remote") + "[end]";
        String shown = "[pub]<header class=\"wp-block-template-part\"><p class=\"wp-block-paragraph\">part</p>"
                + "</header>[draft][private][other][end]";
        for (Optional<UserId> viewer :
                List.of(Optional.<UserId>empty(), Optional.of(author.id()), Optional.of(admin.id()))) {
            CoreRenders.Rendered html = render(viewer, parts);
            assertThat(html.html()).as("%s", viewer).isEqualTo(shown);
            // the content tags queue their wp-img-auto-sizes-contain style here, in the page's head in WordPress (D6)
            assertThat(html.styles())
                    .as("%s", viewer)
                    .containsExactly("wp-block-paragraph", "wp-img-auto-sizes-contain", "wp-block-template-part");
        }
    }

    @Test
    void navigationLinksShowPublishedPostsOnly() throws Exception {
        // links to the author's published, protected, private and draft pages and to another site's published page:
        // only the published pages of this site show, to a visitor, the author who may read the others, and an
        // administrator
        UserProfile author = fixtures.user("Link Author", Optional.empty());
        fixtures.member(PostFixtures.MAIN, author.id(), "author");
        UserProfile admin = fixtures.user("Link Admin", Optional.empty());
        fixtures.member(PostFixtures.MAIN, admin.id(), "administrator");
        PostSnapshot published =
                fixtures.create(PostFixtures.page("Published", "").author(author.id()));
        PostSnapshot locked =
                fixtures.create(PostFixtures.page("Locked", "").password("pw").author(author.id()));
        PostSnapshot privateOne = fixtures.create(
                PostFixtures.page("Private", "").status("private").author(author.id()));
        PostSnapshot draft =
                fixtures.create(PostFixtures.page("Draft", "").status("draft").author(author.id()));
        SiteId other = fixtures.site("Other link site");
        PostSnapshot elsewhere = fixtures.create(other, PostFixtures.page("Elsewhere", ""));
        String markup = navigationLink("pub", published)
                + navigationLink("locked", locked)
                + navigationLink("private", privateOne)
                + navigationLink("draft", draft)
                + navigationLink("other", elsewhere);
        String shown = "<li class=\"wp-block-navigation-item wp-block-navigation-link\"><a"
                + " class=\"wp-block-navigation-item__content\"  href=\"/pub\"><span"
                + " class=\"wp-block-navigation-item__label\">pub</span></a></li><li class=\"wp-block-navigation-item"
                + " wp-block-navigation-link\"><a class=\"wp-block-navigation-item__content\"  href=\"/locked\"><span"
                + " class=\"wp-block-navigation-item__label\">locked</span></a></li>";
        for (Optional<UserId> viewer :
                List.of(Optional.<UserId>empty(), Optional.of(author.id()), Optional.of(admin.id()))) {
            CoreRenders.Rendered html = render(viewer, markup);
            assertThat(html.html()).as("%s", viewer).isEqualTo(shown);
            assertThat(html.styles()).as("%s", viewer).containsExactly("wp-block-navigation-link");
        }
    }

    @Test
    void pageListShowsPublishedPagesOnly() throws Exception {
        // the author's published, protected, private and draft pages, a published page under the private one, and
        // another site's published page: the list holds this site's published pages reached from the top level,
        // the protected one with its title, the same for a visitor, the author who may read the others and an
        // administrator
        UserProfile author = fixtures.user("List Author", Optional.empty());
        fixtures.member(PostFixtures.MAIN, author.id(), "author");
        UserProfile admin = fixtures.user("List Admin", Optional.empty());
        fixtures.member(PostFixtures.MAIN, admin.id(), "administrator");
        PostSnapshot published =
                fixtures.create(PostFixtures.page("Published", "").author(author.id()));
        PostSnapshot locked =
                fixtures.create(PostFixtures.page("Locked", "").password("pw").author(author.id()));
        PostSnapshot privateOne = fixtures.create(
                PostFixtures.page("Private", "").status("private").author(author.id()));
        fixtures.create(
                PostFixtures.page("Under private", "").parent(privateOne.id()).author(author.id()));
        fixtures.create(PostFixtures.page("Draft", "").status("draft").author(author.id()));
        SiteId other = fixtures.site("Other list site");
        fixtures.create(other, PostFixtures.page("Elsewhere", ""));
        String home = CoreRenders.inRequest(scope -> links.home()).html();
        String shown = "<ul class=\"wp-block-page-list\"><li class=\"wp-block-pages-list__item\"><a"
                + " class=\"wp-block-pages-list__item__link\" href=\"" + home + "/?page_id="
                + locked.id().value()
                + "\">Locked</a></li><li class=\"wp-block-pages-list__item\"><a class=\"wp-block-pages-list__item__link\""
                + " href=\"" + home + "/?page_id=" + published.id().value() + "\">Published</a></li></ul>";
        for (Optional<UserId> viewer :
                List.of(Optional.<UserId>empty(), Optional.of(author.id()), Optional.of(admin.id()))) {
            CoreRenders.Rendered html = render(viewer, "<!-- wp:page-list /-->");
            assertThat(html.html()).as("%s", viewer).isEqualTo(shown);
            assertThat(html.styles()).as("%s", viewer).containsExactly("wp-block-page-list");
        }
    }

    private static String navigationLink(String label, PostSnapshot page) {
        return "<!-- wp:navigation-link {\"label\":\"" + label + "\",\"type\":\"page\",\"kind\":\"post-type\",\"id\":"
                + page.id().value() + ",\"url\":\"/" + label + "\"} /-->";
    }

    private static String part(String slug) {
        return "<!-- wp:template-part {\"slug\":\"" + slug + "\"} /-->";
    }

    private static PostChanges.Builder owned(String status, UserId author, String content) {
        return PostChanges.builder()
                .type("wp_block")
                .status(status)
                .title("Synced")
                .content(content)
                .author(author);
    }

    /** The identity a logged-in user's request has. */
    private static QuarkusSecurityIdentity identity(UserId user) {
        String subject = "user-" + user.value();
        return QuarkusSecurityIdentity.builder()
                .setPrincipal(new QuarkusPrincipal(subject))
                .addAttribute(QuarkWordPrincipal.ATTRIBUTE, new QuarkWordPrincipal(user, subject))
                .build();
    }

    private static String block(PostSnapshot post) {
        return "<!-- wp:block {\"ref\":" + post.id().value() + "} /-->";
    }

    /** WordPress's {@code do_blocks(markup)} as {@code viewer} (a visitor when empty) on the main site. */
    private CoreRenders.Rendered render(Optional<UserId> viewer, String markup) {
        return CoreRenders.inRequest(scope -> {
            viewer.ifPresent(user -> Arc.container()
                    .instance(CurrentIdentityAssociation.class)
                    .get()
                    .setIdentity(identity(user)));
            StringBuilder out = new StringBuilder();
            for (Block block : WpBlocks.parse(markup)) {
                out.append(rendering.render(block, OptionalLong.empty()));
            }
            return out.toString();
        });
    }
}
