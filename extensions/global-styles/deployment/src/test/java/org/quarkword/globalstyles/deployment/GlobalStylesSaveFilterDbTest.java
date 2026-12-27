package org.quarkword.globalstyles.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.arc.Arc;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.SiteId;
import org.quarkword.core.UserId;
import org.quarkword.globalstyles.runtime.GlobalStylesPostFilter;
import org.quarkword.posts.GlobalStylesSaveFilter;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostImports;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.posts.SaveFilters;

/**
 * Saves by a user without {@code unfiltered_html} pass every content, whatever the post type, through WordPress's
 * global styles filter before kses: flagged user global styles keep only what WordPress keeps, re-encoded as WordPress
 * encodes them; any other content only gets kses. An administrator of a single site saves unfiltered. The core block
 * types are registered, as on any site, so a registered block's styles are kept.
 */
class GlobalStylesSaveFilterDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = GlobalStylesApp.withThemes(GlobalStylesSaveFilterDbTest.class);

    /** Hostile user global styles: unsafe values, unknown keys and blocks, custom CSS, markup. */
    static final String HOSTILE = "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"settings\":{\"color\":{\"pale"
            + "tte\":{\"custom\":[{\"slug\":\"bad\",\"color\":\"red;}body{background:red\",\"name\":\"Bad\"},{\"slug\""
            + ":\"ok\",\"color\":\"#00ff00\",\"name\":\"Ok <b>\"}]}},\"custom\":{\"x\":\"</style><script>alert(1)</scr"
            + "ipt>\"},\"bogus\":true},\"styles\":{\"color\":{\"background\":\"url(javascript:alert(1))\",\"text\":\"r"
            + "ed;}body{x:1\"},\"css\":\"body{color:red}</style><script>alert(1)</script>\",\"typography\":{\"fontFami"
            + "ly\":\"Arial, \\\"Comic <Sans>\\\"\"},\"background\":{\"backgroundImage\":{\"url\":\"javascript:alert(1"
            + ")\"}},\"elements\":{\"link\":{\"color\":{\"text\":\"expression(alert(1))\"},\":hover\":{\"color\":{\"te"
            + "xt\":\"#ff0000\"}}}},\"blocks\":{\"core/paragraph\":{\"css\":\"& b{color:red}\",\"color\":{\"text\":\"#"
            + "010101\"}},\"not/ablock\":{\"color\":{\"text\":\"#020202\"}}},\"spacing\":{\"padding\":{\"top\":\"var(-"
            + "-wp--preset--spacing--50)\"}},\"foo\":\"bar\"}}";

    /**
     * What WordPress stores for {@link #HOSTILE} saved by a user with neither {@code unfiltered_html} nor
     * {@code edit_css}.
     */
    static final String FILTERED = "{\"version\":3,\"settings\":{\"color\":{\"palette\":{\"custom\":[{\"slug\":\"bad\""
            + ",\"color\":\"red;}body{background:red\",\"name\":\"Bad\"}]}}},\"styles\":{\"color\":{\"text\":\"red;}bo"
            + "dy{x:1\"},\"typography\":{\"fontFamily\":\"Arial, \\\"Comic \\u003CSans\\u003E\\\"\"},\"spacing\":{\"pa"
            + "dding\":{\"top\":\"var(--wp--preset--spacing--50)\"}},\"elements\":{\"link\":{\":hover\":{\"color\":{\""
            + "text\":\"#ff0000\"}}}},\"blocks\":{\"core/paragraph\":{\"color\":{\"text\":\"#010101\"}}}},\"isGlobalSt"
            + "ylesUserThemeJSON\":true}";

    /** What WordPress's filter makes of {@link #HOSTILE} for a user with {@code edit_css}. */
    static final String FILTERED_WITH_CSS = "{\"version\":3,\"settings\":{\"color\":{\"palette\":{\"custom\":[{\"slug"
            + "\":\"bad\",\"color\":\"red;}body{background:red\",\"name\":\"Bad\"}]}}},\"styles\":{\"color\":{\"backgr"
            + "ound\":\"url(javascript:alert(1))\",\"text\":\"red;}body{x:1\"},\"css\":\"body{color:red}\\u003C/style"
            + "\\u003E\\u003Cscript\\u003Ealert(1)\\u003C/script\\u003E\",\"typography\":{\"fontFamily\":\"Arial, \\\""
            + "Comic \\u003CSans\\u003E\\\"\"},\"background\":{\"backgroundImage\":{\"url\":\"javascript:alert(1)\"}},"
            + "\"elements\":{\"link\":{\":hover\":{\"color\":{\"text\":\"#ff0000\"}}}},\"blocks\":{\"core/paragraph\":"
            + "{\"css\":\"\\u0026 b{color:red}\",\"color\":{\"text\":\"#010101\"}}},\"spacing\":{\"padding\":{\"top\":"
            + "\"var(--wp--preset--spacing--50)\"}}},\"isGlobalStylesUserThemeJSON\":true}";

    /** A number PHP decodes as infinity, which WordPress's re-encoding refuses. */
    static final String INFINITE =
            "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"styles\":{\"typography\":{\"lineHeight\":1e999}}}";

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    /** Injected so that the application keeps it: the saves an import forces filtered. */
    @Inject
    PostImports postImports;

    SiteId site;

    UserId author;

    UserId admin;

    private static <T> T bean(Class<T> type) {
        return Arc.container().instance(type).get();
    }

    /** The single site (whose memberships grant capabilities), with a new author and a new administrator. */
    @BeforeEach
    void anAuthorAndAnAdministrator() {
        site = TestData.MAIN;
        author = TestData.profile(dataSource, "author");
        TestData.member(dataSource, site, author, "[\"author\"]");
        admin = TestData.profile(dataSource, "admin");
        TestData.member(dataSource, site, admin, "[\"administrator\"]");
    }

    private String saved(UserId user, String type, String content) throws Exception {
        return Identities.onSite(site, Identities.user(user), () -> create(type, content))
                .content();
    }

    /** As {@link #saved}, with every save filtered, as in a network or with unfiltered HTML disallowed. */
    private String savedFiltered(UserId user, String type, String content) throws Exception {
        return Identities.onSite(site, Identities.user(user), () -> postImports.filtered(() -> create(type, content)))
                .content();
    }

    private static PostSnapshot create(String type, String content) {
        return bean(Posts.class)
                .create(PostChanges.builder()
                        .type(type)
                        .status(type.equals("post") ? "draft" : "publish")
                        .title("T")
                        .content(content)
                        .build());
    }

    @Test
    void theFilterIsTheGlobalStylesModules() {
        assertThat(bean(GlobalStylesSaveFilter.class)).isInstanceOf(GlobalStylesPostFilter.class);
        assertThat(bean(GlobalStylesSaveFilter.class).present()).isTrue();
        // content PHP decodes to no array holding the flag is kept as it is: a byte order mark, a list
        for (String content : new String[] {"\uFEFF" + INFINITE, "[" + INFINITE + "]"}) {
            assertThat(bean(GlobalStylesSaveFilter.class).filter(content, new SaveFilters(true, true)))
                    .as(content)
                    .contains(content);
        }
    }

    @Test
    void hc46AuthorSaveStoresWordPressBytes() throws Exception {
        // an author cannot write global styles posts; the filter does not look at the type
        assertThat(saved(author, "post", HOSTILE)).isEqualTo(FILTERED);
        // an administrator whose saves are filtered writes the global styles post
        assertThat(savedFiltered(admin, "wp_global_styles", HOSTILE)).isEqualTo(FILTERED);
        // versioned data keeps its top-level title, encoded as the rest
        assertThat(saved(
                        author,
                        "post",
                        "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"styles\":{\"color\":{\"text\":\"a&b\"}},"
                                + "\"title\":\"<b>t</b>\"}"))
                .isEqualTo("{\"version\":3,\"title\":\"\\u003Cb\\u003Et\\u003C/b\\u003E\","
                        + "\"isGlobalStylesUserThemeJSON\":true}");
    }

    @Test
    void hc46CustomCssIsKeptForACallerWithEditCss() throws Exception {
        // no posts API caller lacks unfiltered_html but holds edit_css: the filter is asked directly
        Optional<String> filtered = Identities.onSite(
                site,
                Identities.user(admin),
                () -> bean(GlobalStylesSaveFilter.class).filter(HOSTILE, new SaveFilters(true, false)));

        assertThat(filtered).contains(FILTERED_WITH_CSS);
    }

    @Test
    void hc47FilterAppliesToEveryPostType() throws Exception {
        assertThat(saved(
                        author,
                        "post",
                        "{\"isGlobalStylesUserThemeJSON\":true,\"styles\":{\"color\":{\"text\":\"red;}body{x:1\"}},"
                                + "\"z\":1}"))
                .isEqualTo("{\"version\":3,\"isGlobalStylesUserThemeJSON\":true}");
    }

    @Test
    void hc45AdminSaveIsUnfiltered() throws Exception {
        assertThat(saved(admin, "wp_global_styles", HOSTILE)).isEqualTo(HOSTILE);
        assertThat(saved(admin, "post", INFINITE)).isEqualTo(INFINITE);
    }

    @Test
    void hc46UnflaggedContentOnlyGetsKses() throws Exception {
        assertThat(saved(
                        author,
                        "post",
                        "{\"isGlobalStylesUserThemeJSON\":false,\"styles\":{\"color\":{\"text\":"
                                + "\"<script>x</script>\"}}}"))
                .isEqualTo("{\"isGlobalStylesUserThemeJSON\":false,\"styles\":{\"color\":{\"text\":\"x\"}}}");
        assertThat(saved(author, "post", "{\"isGlobalStylesUserThemeJSON\":false}<script>x</script>"))
                .isEqualTo("{\"isGlobalStylesUserThemeJSON\":false}x");
        assertThat(saved(
                        author,
                        "post",
                        "hello <b>x</b> &#128; <!-- wp:paragraph {\"style\":{\"css\":\"a{b:c}\"}} --><p>p</p>"
                                + "<!-- /wp:paragraph -->"))
                .isEqualTo("hello <b>x</b> &#8364; <!-- wp:paragraph --><p>p</p><!-- /wp:paragraph -->");
    }

    @Test
    void hc46InfinityStoresEmptyContent() throws Exception {
        assertThat(saved(author, "post", INFINITE)).isEmpty();
        assertThat(savedFiltered(admin, "wp_global_styles", INFINITE)).isEmpty();
    }
}
