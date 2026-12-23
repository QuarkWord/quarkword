package org.quarkword.theme.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.IntNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import io.quarkus.test.common.http.TestHTTPResource;
import jakarta.inject.Inject;
import java.net.URL;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.media.Media;
import org.quarkword.multisite.Sites;
import org.quarkword.persistence.SiteScope;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.security.SystemIdentity;

/**
 * The images of the post contents an inherit query loop shows on a list page of a block theme, on both databases: the
 * loop is the main query's, so they count toward its budget of images in the viewport as WordPress counts them. Three
 * posts each hold the same image twice (one tag, filtered once): the first post's images take the high-priority slot,
 * every image of the three posts is in the viewport, none is lazy.
 */
class LoopImagesDbTest {

    static final String TWO_IMAGES = "<!-- wp:image {\"id\":%1$d,\"sizeSlug\":\"large\"} --><figure"
            + " class=\"wp-block-image size-large\"><img src=\"%2$s\" alt=\"\" class=\"wp-image-%1$d\"/></figure>"
            + "<!-- /wp:image -->";

    static final String INDEX = "<!-- wp:query {\"queryId\":1,\"query\":{\"inherit\":true}} --><!-- wp:post-template"
            + " --><!-- wp:post-content /--><!-- /wp:post-template --><!-- /wp:query -->";

    @RegisterExtension
    static final QuarkusExtensionTest app = ThemeApp.with(
                    jar -> PageSites.theme(jar, "qwcanvas", Map.of()),
                    LoopImagesDbTest.class,
                    PageSites.class,
                    Jdbc.class,
                    RawHttp.class)
            .overrideConfigKey("quarkword.theme.default", "qwcanvas")
            .overrideConfigKey("quarkword.theme.inline-styles-limit", "0");

    @Test
    void postContentsOfAnInheritLoopCountAsTheMainLoops() throws Exception {
        PageSites.Site site = sites().site("qwcanvas");
        String image = String.format(TWO_IMAGES, site.image, site.large);
        site.content(site.first, image + image);
        site.post("second-post", "Second post", image + image);
        site.post("third-post", "Third post", image + image);
        site.option("posts_per_page", IntNode.valueOf(3));
        site.template("qwcanvas", "index", INDEX);
        String page = site.get("/", "").text();
        // each image tag's attributes before its width
        StringBuilder found = new StringBuilder();
        for (int at = page.indexOf("<img "); at >= 0; at = page.indexOf("<img ", at + 1)) {
            found.append(page, at, page.indexOf(" width=", at)).append('\n');
        }
        assertThat(found.toString())
                .isEqualTo("<img fetchpriority=\"high\" decoding=\"async\"\n".repeat(2)
                        + "<img decoding=\"async\"\n".repeat(4));
    }

    // ---- the fixture

    @TestHTTPResource("/")
    URL server;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Inject
    Sites sites;

    @Inject
    SiteScope scope;

    @Inject
    OptionWrites options;

    @Inject
    SystemIdentity system;

    @Inject
    Media media;

    private PageSites sites() {
        return new PageSites(server, dataSource, sites, scope, options, system, media);
    }
}
