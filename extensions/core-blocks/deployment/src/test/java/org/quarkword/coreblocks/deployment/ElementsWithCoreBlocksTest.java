package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.coreblocks.deployment.CoreRenders.Rendered;

/**
 * The site title and the navigation link with the block supports that blocks-render compares without them (its
 * README D1): the element colours of a group around them, the wrapper attributes of a site title, a navigation link's
 * {@code :hover} state, and a site title's own element colours. Each render is a request of its own on the module's
 * default global settings (a classic theme), on a site whose address is {@code http://example.org} (home and site
 * URL) and whose name is {@code Test}. The values are WordPress 7.1.3's for the same markup with {@code do_blocks} on
 * the markup comparison's classic theme.
 */
class ElementsWithCoreBlocksTest {

    @RegisterExtension
    static final QuarkusExtensionTest app =
            CoreBlocksApp.with(ElementsWithCoreBlocksTest.class, CoreRenders.class, Jdbc.class);

    /** The main site's options as WordPress's run had them, as JSON texts. */
    private static final Map<String, String> SITE =
            Map.of("home", "\"http://example.org\"", "siteurl", "\"http://example.org\"", "blogname", "\"Test\"");

    private static final String GREEN_LINKS = ".wp-elements-1 a:where(:not(.wp-element-button)){color:#00ff00;}";

    private static final String GROUP_OPEN = "<div class=\"wp-block-group wp-elements-1\"><div"
            + " class=\"wp-block-group__inner-container is-layout-flow wp-block-group-is-layout-flow\">";

    private static final String TITLE_LINK = "<a href=\"http://example.org\" target=\"_self\" rel=\"home\">Test</a>";

    private static final String HOME_LINK =
            "<a class=\"wp-block-navigation-item__content\"  href=\"https://example.org/\">"
                    + "<span class=\"wp-block-navigation-item__label\">Home</span></a>";

    @Inject
    BlockRendering rendering;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    private final Map<String, String> before = new LinkedHashMap<>();

    @BeforeEach
    void site() {
        for (Map.Entry<String, String> option : SITE.entrySet()) {
            List<String> row = Jdbc.firstRow(
                    dataSource, "select value from qw_option where site_id = 1 and name = ?", option.getKey());
            assertThat(row).as("the main site's %s", option.getKey()).hasSize(1);
            before.put(option.getKey(), row.get(0));
        }
        SITE.forEach(this::option);
    }

    @AfterEach
    void putBack() {
        before.forEach(this::option);
    }

    private void option(String name, String json) {
        String value = TestDb.kind().equals("postgresql") ? "cast(? as json)" : "?";
        Jdbc.update(
                dataSource, "update qw_option set value = " + value + " where site_id = 1 and name = ?", json, name);
    }

    private Rendered render(String markup) {
        return CoreRenders.doBlocks(rendering, markup, Optional.empty());
    }

    @Test
    void dynamicBlocksInsideAnElementsGroupAreUnaffected() {
        // the group takes the class and stores the link rule; the site title and the navigation link inside it keep
        // their own markup, without the class
        Rendered title = render("<!-- wp:group {\"style\":{\"elements\":{\"link\":{\"color\":{\"text\":\"#00ff00\"}}}}}"
                + " --><div class=\"wp-block-group\"><!-- wp:site-title {\"level\":0} /--></div><!-- /wp:group -->");
        assertThat(title.html())
                .isEqualTo(GROUP_OPEN + "<p class=\"wp-block-site-title\">" + TITLE_LINK + "</p></div></div>");
        assertThat(title.supportCss()).isEqualTo(GREEN_LINKS);
        assertThat(title.styles()).containsExactly("wp-block-site-title", "wp-block-group");

        Rendered heading =
                render("<!-- wp:group {\"style\":{\"elements\":{\"link\":{\"color\":{\"text\":\"#00ff00\"}}}}}"
                        + " --><div class=\"wp-block-group\"><!-- wp:site-title /--></div><!-- /wp:group -->");
        assertThat(heading.html())
                .isEqualTo(GROUP_OPEN + "<h1 class=\"wp-block-site-title\">" + TITLE_LINK + "</h1></div></div>");
        assertThat(heading.supportCss()).isEqualTo(GREEN_LINKS);
        assertThat(heading.styles()).containsExactly("wp-block-site-title", "wp-block-group");

        Rendered link = render("<!-- wp:group {\"style\":{\"elements\":{\"link\":{\"color\":{\"text\":\"#00ff00\"}}}}}"
                + " --><div class=\"wp-block-group\"><!-- wp:navigation-link {\"label\":\"Home\","
                + "\"url\":\"https://example.org/\",\"kind\":\"custom\"} /--></div><!-- /wp:group -->");
        assertThat(link.html())
                .isEqualTo(GROUP_OPEN + "<li class=\"wp-block-navigation-item wp-block-navigation-link\">" + HOME_LINK
                        + "</li></div></div>");
        assertThat(link.supportCss()).isEqualTo(GREEN_LINKS);
        assertThat(link.styles()).containsExactly("wp-block-navigation-link", "wp-block-group");
    }

    @Test
    void aSiteTitleWithItsOwnElementColoursTakesTheClass() {
        Rendered title = render(
                "<!-- wp:site-title {\"style\":{\"elements\":{\"link\":{\"color\":{\"text\":\"#00ff00\"}}}}} /-->");
        assertThat(title.html())
                .isEqualTo("<h1 class=\"has-link-color wp-elements-1 wp-block-site-title\">" + TITLE_LINK + "</h1>");
        assertThat(title.supportCss()).isEqualTo(GREEN_LINKS);
        assertThat(title.styles()).containsExactly("wp-block-site-title");
    }

    @Test
    void aSiteTitleUsesTheWrapperAttributes() {
        Rendered title = render(
                "<!-- wp:site-title {\"align\":\"wide\",\"className\":\"brand\",\"anchor\":\"site\",\"level\":0} /-->");
        assertThat(title.html())
                .isEqualTo("<p class=\"alignwide brand wp-block-site-title\" id=\"site\">" + TITLE_LINK + "</p>");
        assertThat(title.supportCss()).isEmpty();
        assertThat(title.styles()).containsExactly("wp-block-site-title");
    }

    @Test
    void aNavigationLinkStoresItsHoverRuleOnItsInstanceClass() {
        Rendered link = render("<!-- wp:navigation-link {\"label\":\"Home\",\"url\":\"https://example.org/\","
                + "\"kind\":\"custom\",\"style\":{\":hover\":{\"color\":{\"text\":\"#ff0000\"}}}} /-->");
        assertThat(link.html())
                .isEqualTo("<li class=\"wp-block-navigation-item wp-block-navigation-link wp-states-14fdbfcd\">"
                        + HOME_LINK + "</li>");
        assertThat(link.supportCss()).isEqualTo(".wp-states-14fdbfcd:hover{color:#ff0000 !important;}");
        assertThat(link.styles()).containsExactly("wp-block-navigation-link");
    }
}
