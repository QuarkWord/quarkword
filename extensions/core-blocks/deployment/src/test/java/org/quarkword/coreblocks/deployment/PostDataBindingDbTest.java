package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.coreblocks.deployment.BindingRequests.DATE;
import static org.quarkword.coreblocks.deployment.BindingRequests.ISO;
import static org.quarkword.coreblocks.deployment.BindingRequests.item;
import static org.quarkword.coreblocks.deployment.BindingRequests.navigationLink;
import static org.quarkword.coreblocks.deployment.BindingRequests.p;
import static org.quarkword.coreblocks.deployment.BindingRequests.paragraph;
import static org.quarkword.coreblocks.deployment.BindingRequests.postData;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.security.UserProfile;

/**
 * The {@code core/post-data} binding source on both databases, against WordPress 7.1.3's output for the same markup and
 * posts: the three fields {@code date}, {@code modified} and {@code link} of the context's post, or of a navigation
 * link's own {@code id}; the saved value for any other field and for no post.
 */
class PostDataBindingDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            PostDataBindingDbTest.class,
            BindingRequests.class,
            BindingRequests.MetaKeys.class,
            BindingRequests.PidFilter.class,
            EchoBindingSource.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            PinnedClock.class,
            Jdbc.class);

    @Inject
    PostFixtures fixtures;

    @Inject
    BindingRequests requests;

    @Inject
    PinnedClock clock;

    @Inject
    LinkBuilder links;

    @AfterEach
    void cleanUp() throws Exception {
        fixtures.cleanUp();
        clock.set(PinnedClock.START);
    }

    /** A published post dated {@link #DATE} and never modified since. */
    private PostSnapshot dated(String title) throws Exception {
        clock.set(DATE);
        return fixtures.create(PostFixtures.post(title, "<p>Body.</p>").dateGmt(DATE));
    }

    private String link(PostSnapshot post) {
        return CoreRenders.inRequest(scope -> links.post(post)).html();
    }

    @Test
    void theThreeFieldsAndNoOther() throws Exception {
        PostSnapshot post = dated("Fields");
        StringBuilder markup = new StringBuilder();
        for (String field : new String[] {"date", "modified", "link", "title", "content", "excerpt", "nosuch"}) {
            markup.append(paragraph(postData(field), "Saved " + field));
        }
        markup.append(paragraph("{\"source\":\"core/post-data\",\"args\":{\"key\":\"date\"}}", "Saved key"));
        markup.append(paragraph(
                "{\"source\":\"core/post-data\",\"args\":{\"field\":\"link\",\"key\":\"date\"}}", "Saved both"));
        markup.append(paragraph(
                "{\"source\":\"core/post-data\",\"args\":{\"field\":\"\",\"key\":\"link\"}}", "Saved empty field"));
        String link = link(post);
        assertThat(requests.render(markup.toString(), Optional.of(post)))
                .isEqualTo(p(ISO)
                        + p("")
                        + p(link)
                        + p("Saved title")
                        + p("Saved content")
                        + p("Saved excerpt")
                        + p("Saved nosuch")
                        + p(ISO)
                        + p(link)
                        + p(link));
        // a field that is not a text names none; an empty map falls back to the key
        assertThat(requests.render(
                        paragraph("{\"source\":\"core/post-data\",\"args\":{\"field\":[\"a\"]}}", "Saved list")
                                + paragraph(
                                        "{\"source\":\"core/post-data\",\"args\":{\"field\":{},\"key\":\"date\"}}",
                                        "Saved map")
                                + paragraph("{\"source\":\"core/post-data\",\"args\":{\"field\":5}}", "Saved 5"),
                        Optional.of(post)))
                .isEqualTo(p("Saved list") + p(ISO) + p("Saved 5"));
        // no post, no value
        assertThat(requests.render(paragraph(postData("date"), "Saved"), Optional.empty()))
                .isEqualTo(p("Saved"));
    }

    @Test
    void modifiedOnlyWhenLater() throws Exception {
        PostSnapshot edited = dated("Edited");
        clock.set(Instant.parse("2025-01-02T03:04:05Z"));
        edited = fixtures.update(edited, "<p>Body, edited.</p>");
        assertThat(requests.render(
                        paragraph(postData("modified"), "Saved")
                                + "<!-- wp:post-date {\"metadata\":{\"bindings\":{\"datetime\":"
                                + postData("modified") + "}}} --><!-- /wp:post-date -->",
                        Optional.of(edited)))
                .isEqualTo(p("2025-01-02T03:04:05+00:00") + "<div class=\"wp-block-post-date\"><time"
                        + " datetime=\"2025-01-02T03:04:05+00:00\">January 2, 2025</time></div>");
        // never modified: the bound "" leaves the post date nothing to write; the unbound one shows the date
        PostSnapshot plain = dated("Plain");
        assertThat(requests.render(
                        "<!-- wp:post-date {\"metadata\":{\"bindings\":{\"datetime\":" + postData("modified")
                                + "}}} --><!-- /wp:post-date --><!-- wp:post-date /-->",
                        Optional.of(plain)))
                .isEqualTo("<div class=\"wp-block-post-date\"><time datetime=\"" + ISO + "\">May 6, 2024</time></div>");
    }

    @Test
    void thePostDatesOwnDateReadsThePostAsTheSourceDoes() throws Exception {
        PostSnapshot m = dated("M");
        clock.set(Instant.parse("2025-01-02T03:04:05Z"));
        m = fixtures.update(m, "<p>Body, edited.</p>");
        PostSnapshot global = dated("Global");
        long id = m.id().value();
        String date = "<div class=\"wp-block-post-date\"><time datetime=\"" + ISO + "\">May 6, 2024</time></div>";
        String modified = "<div class=\"wp-block-post-date__modified-date wp-block-post-date\"><time"
                + " datetime=\"2025-01-02T03:04:05+00:00\">January 2, 2025</time></div>";
        StringBuilder markup = new StringBuilder();
        for (String cast : new String[] {
            "\" " + id + "\"", "\"" + id + ".5\"", "\"" + id + "abc\"", Long.toString(-id), "999999", "true"
        }) {
            markup.append("<!-- wp:post-date {\"qwPid\":").append(cast).append("} /-->|");
            markup.append("<!-- wp:post-date {\"qwPid\":").append(cast).append(",\"displayType\":\"modified\"} /-->|");
        }
        // a numeric text names the post; anything else names none, and a missing post's date is ""
        String expected = date + "|" + modified + "|" + date + "|" + modified + "|" + "|".repeat(8);
        assertThat(requests.render(markup.toString(), Optional.empty())).isEqualTo(expected);
        assertThat(requests.render(markup.toString(), Optional.of(global))).isEqualTo(expected);
    }

    @Test
    void navigationLinksReadTheirOwnId() throws Exception {
        UserProfile admin = fixtures.user("Admin", Optional.empty());
        fixtures.member(PostFixtures.MAIN, admin.id(), "administrator");
        PostSnapshot global = dated("Global");
        PostSnapshot about = fixtures.create(PostFixtures.page("About", ""));
        PostSnapshot draft = fixtures.create(PostFixtures.page("Draft", "").status("draft"));
        PostSnapshot hidden = fixtures.create(PostFixtures.page("Private", "").status("private"));
        PostSnapshot dated = dated("Dated");
        String bound = "\"metadata\":{\"bindings\":{\"url\":" + postData("link") + "}}";
        // a page link bound to the page's own link; a label binding is not processed
        assertThat(requests.render(
                        "<!-- wp:navigation-link {\"label\":\"About\",\"type\":\"page\",\"id\":"
                                + about.id().value()
                                + ",\"url\":\"http://old/about\",\"kind\":\"post-type\",\"metadata\":{\"bindings\":"
                                + "{\"url\":" + postData("link") + ",\"label\":{\"source\":\"qw-test/echo\",\"args\":"
                                + "{\"v\":\"Bound label\"}}}}} --><!-- /wp:navigation-link -->",
                        Optional.of(global)))
                .isEqualTo(item(link(about), "About"));
        // no id, id 0, and an id no post has keep the saved url
        assertThat(requests.render(
                        navigationLink("X", "", "http://old/x", bound)
                                + navigationLink("Y", "0", "http://old/y", bound)
                                + navigationLink("N", "999999", "http://old/n", bound),
                        Optional.of(global)))
                .isEqualTo(item("http://old/x", "X") + item("http://old/y", "Y") + item("http://old/n", "N"));
        // a draft: a custom link keeps its url for a visitor; a page link to it is not rendered at all
        assertThat(requests.render(
                        navigationLink("D", Long.toString(draft.id().value()), "http://old/d", bound)
                                + "<!-- wp:navigation-link {\"label\":\"D2\",\"type\":\"page\",\"id\":"
                                + draft.id().value() + ",\"url\":\"http://old/d2\",\"kind\":\"post-type\"," + bound
                                + "} --><!-- /wp:navigation-link -->",
                        Optional.of(global)))
                .isEqualTo(item("http://old/d", "D"));
        // a private page's link for an administrator
        assertThat(requests.render(
                        navigationLink("P", Long.toString(hidden.id().value()), "http://old/p", bound),
                        Optional.of(global),
                        Optional.of(admin.id()),
                        0))
                .isEqualTo(item(link(hidden), "P"));
        // a date into the url is no URL
        assertThat(requests.render(
                        navigationLink(
                                "Dt",
                                Long.toString(dated.id().value()),
                                "http://old/dt",
                                "\"metadata\":{\"bindings\":{\"url\":" + postData("date") + "}}"),
                        Optional.of(global)))
                .isEqualTo(item("", "Dt"));
        // a submenu inside a navigation does the same
        assertThat(requests.render(
                        "<!-- wp:navigation {\"overlayMenu\":\"never\"} --><!-- wp:navigation-submenu {\"label\":"
                                + "\"Sub\",\"type\":\"page\",\"id\":"
                                + about.id().value() + ",\"url\":"
                                + "\"http://old/sub\",\"kind\":\"post-type\"," + bound + "} --><!-- wp:navigation-link"
                                + " {\"label\":\"Child\",\"url\":\"http://e.com/c\",\"kind\":\"custom\"} -->"
                                + "<!-- /wp:navigation-link --><!-- /wp:navigation-submenu --><!-- /wp:navigation -->",
                        Optional.of(global)))
                .contains("<a class=\"wp-block-navigation-item__content\" href=\"" + link(about) + "\"><span"
                        + " class=\"wp-block-navigation-item__label\">Sub</span></a>")
                .doesNotContain("http://old/sub");
    }
}
