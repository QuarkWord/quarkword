package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.coreblocks.deployment.BindingRequests.item;
import static org.quarkword.coreblocks.deployment.BindingRequests.termData;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.taxonomy.TermSnapshot;

/**
 * Navigation links and submenus bound to {@code core/term-data} on both databases, against WordPress 7.1.3's output for
 * the same markup and terms: the term is the block's own {@code id} in the taxonomy its {@code type} names
 * ({@code tag} for tags), never the context's; a link without an id, with a type naming no taxonomy or another
 * taxonomy than the term's keeps its saved address; only {@code url} is bound, through the renderer's own
 * {@code esc_url}.
 */
class NavigationBindingsDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            NavigationBindingsDbTest.class,
            BindingRequests.class,
            BindingRequests.MetaKeys.class,
            BindingRequests.PidFilter.class,
            CoreRenders.class,
            TestMainQueries.class,
            PostFixtures.class,
            PostFixtures.Provisioner.class,
            Jdbc.class);

    @Inject
    PostFixtures fixtures;

    @Inject
    BindingRequests requests;

    @Inject
    LinkBuilder links;

    TermSnapshot news;
    TermSnapshot tag;
    String home;

    @BeforeEach
    void terms() throws Exception {
        news = fixtures.term("category", "News & \"q\" <i>x</i>", 0, "news", "");
        tag = fixtures.term("post_tag", "Taggy", 0);
        home = CoreRenders.inRequest(scope -> links.home()).html();
    }

    @AfterEach
    void cleanUp() throws Exception {
        fixtures.cleanUp();
    }

    /** A taxonomy navigation link with {@code more} attributes (JSON, each with its comma) and {@code url} bound. */
    private static String link(String label, String url, String more, String binding) {
        return "<!-- wp:navigation-link {\"label\":\"" + label + "\",\"url\":\"" + url + "\",\"kind\":\"taxonomy\""
                + more + ",\"metadata\":{\"bindings\":{\"url\":" + binding + "}}} --><!-- /wp:navigation-link -->";
    }

    private static String link(String label, String url, String more) {
        return link(label, url, more, termData("link"));
    }

    @Test
    void aLinkReadsItsOwnTermInTheTaxonomyItsTypeNames() {
        long id = news.id().value();
        long t = tag.id().value();
        String newsLink = home + "/?cat=" + id;
        String tagLink = home + "/?tag=taggy";
        String markup = link("Cat", "http://old/cat", ",\"type\":\"category\",\"id\":" + id)
                + link("Tag", "http://old/tag", ",\"type\":\"tag\",\"id\":" + t)
                + link("Tag2", "http://old/tag2", ",\"type\":\"post_tag\",\"id\":" + t)
                + link("None", "http://old/none", ",\"type\":\"category\"")
                // a type that names no taxonomy, or another taxonomy than the term's
                + link("Upper", "http://old/upper", ",\"type\":\"Category\",\"id\":" + id)
                + link("Nope", "http://old/nope", ",\"type\":\"nope\",\"id\":" + id)
                + link("Empty", "http://old/empty", ",\"type\":\"\",\"id\":" + id)
                + link("Number", "http://old/number", ",\"type\":5,\"id\":" + id)
                + link("Untyped", "http://old/untyped", ",\"id\":" + id)
                + link("Wrong", "http://old/wrong", ",\"type\":\"post_tag\",\"id\":" + id)
                // the kind does not matter
                + "<!-- wp:navigation-link {\"label\":\"Custom\",\"url\":\"http://old/custom\",\"kind\":\"custom\","
                + "\"type\":\"category\",\"id\":" + id + ",\"metadata\":{\"bindings\":{\"url\":" + termData("link")
                + "}}} --><!-- /wp:navigation-link -->"
                // a context term is not the link's
                + link("Ctx", "http://old/ctx", ",\"qwTid\":" + id + ",\"qwTax\":\"category\"");
        assertThat(requests.render(markup, Optional.empty()))
                .isEqualTo(item(newsLink, "Cat")
                        + item(tagLink, "Tag")
                        + item(tagLink, "Tag2")
                        + item("http://old/none", "None")
                        + item("http://old/upper", "Upper")
                        + item("http://old/nope", "Nope")
                        + item("http://old/empty", "Empty")
                        + item("http://old/number", "Number")
                        + item("http://old/untyped", "Untyped")
                        + item("http://old/wrong", "Wrong")
                        + item(newsLink, "Custom")
                        + item("http://old/ctx", "Ctx"));
    }

    @Test
    void onlyTheUrlIsBoundThroughTheRenderersEscaping() {
        long id = news.id().value();
        // the name as a URL goes through esc_url; the label binding is ignored
        String markup = "<!-- wp:navigation-link {\"label\":\"N\",\"type\":\"category\",\"id\":" + id
                + ",\"url\":\"http://old/name\",\"kind\":\"taxonomy\",\"metadata\":{\"bindings\":{\"url\":"
                + termData("name") + ",\"label\":" + termData("name") + "}}} --><!-- /wp:navigation-link -->";
        assertThat(requests.render(markup, Optional.empty()))
                .isEqualTo(item("http://News%20&#038;%20&quot;q&quot;%20x", "N"));
    }

    @Test
    void aSubmenuReadsItsOwnTerm() {
        long id = news.id().value();
        String markup = "<!-- wp:navigation {\"overlayMenu\":\"never\"} --><!-- wp:navigation-submenu {\"label\":\"S\","
                + "\"type\":\"category\",\"id\":" + id + ",\"url\":\"http://old/sub\",\"kind\":\"taxonomy\","
                + "\"metadata\":{\"bindings\":{\"url\":" + termData("link") + "}}} -->"
                + "<!-- wp:navigation-link {\"label\":\"In\",\"url\":\"http://in\",\"kind\":\"custom\"} /-->"
                + "<!-- /wp:navigation-submenu --><!-- /wp:navigation -->";
        assertThat(requests.render(markup, Optional.empty()))
                .contains("<a class=\"wp-block-navigation-item__content\" href=\"" + home + "/?cat=" + id
                        + "\"><span class=\"wp-block-navigation-item__label\">S</span></a>")
                .doesNotContain("http://old/sub");
    }
}
