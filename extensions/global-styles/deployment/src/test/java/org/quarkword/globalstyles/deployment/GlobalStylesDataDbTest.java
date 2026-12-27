package org.quarkword.globalstyles.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.globalstyles.deployment.Styles.bean;

import com.fasterxml.jackson.databind.JsonNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.Optional;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.theme.GlobalStylesData;
import org.quarkword.globalstyles.runtime.GlobalStylesResolver;
import org.quarkword.globalstyles.runtime.ResolvedGlobalStylesData;
import org.quarkword.globalstyles.runtime.UserStylesPosts;
import org.quarkword.lib.wpthemejson.UserContent;

/**
 * The global styles read interface the REST routes use answers from the resolver: the active theme's data without the
 * user's styles, its style variations, the site's user post as the lookup finds it, a post content read as WordPress
 * shows it, and the site's settings with every origin merged.
 */
class GlobalStylesDataDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = GlobalStylesApp.withThemes(GlobalStylesDataDbTest.class);

    static final String A = "qwgs-db-a";
    static final String B = "qwgs-db-b";

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    private static <T> T onSite(SiteId site, Callable<T> work) throws Exception {
        return Identities.onSite(site, Identities.anonymous(), work);
    }

    @Test
    void theInterfaceIsTheResolvedData() {
        assertThat(bean(GlobalStylesData.class)).isInstanceOf(ResolvedGlobalStylesData.class);
    }

    @Test
    void hc6ThemeStylesLeaveOutTheUserOrigin() throws Exception {
        SiteId site = TestData.site(dataSource, A);
        TestData.stylesPost(
                dataSource,
                site,
                A,
                "publish",
                "2026-01-01T09:00:00Z",
                "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"settings\":{\"color\":{\"palette\":[{\"slug\":"
                        + "\"qwdb-user\",\"color\":\"#161616\",\"name\":\"User\"}]}},\"styles\":{\"color\":{\"text\":"
                        + "\"#171717\"}}}");

        GlobalStylesData.ThemeStyles theme =
                onSite(site, () -> bean(GlobalStylesData.class).themeStyles());
        var bundle = bean(GlobalStylesResolver.class).bundle(A).mergedUpToTheme();
        assertThat(theme.settings()).isEqualTo(bundle.settings());
        assertThat(theme.styles().isObject()).isTrue();
        assertThat(theme.settings().at("/color/palette/custom").isMissingNode()).isTrue();
        assertThat(theme.settings().at("/color/palette/theme/0/slug").asText()).isEqualTo("qwdb-sand");
        assertThat(theme.styles().at("/color/text").isMissingNode()).isTrue();
        // the site's settings hold the user's palette
        JsonNode all = onSite(site, () -> bean(GlobalStylesData.class).globalSettings());
        assertThat(all.at("/color/palette/custom/0/slug").asText()).isEqualTo("qwdb-user");
        assertThat(all).isEqualTo(Styles.settings(site));
        assertThat(onSite(site, () -> bean(GlobalStylesData.class).styleVariations()))
                .isEqualTo(bean(GlobalStylesResolver.class).bundle(A).styleVariations().stream()
                        .map(variation -> variation.data())
                        .toList());
    }

    @Test
    void hc18UserStylesAreTheContentReadAsUserData() throws Exception {
        SiteId site = TestData.site(dataSource, A);
        GlobalStylesData data = bean(GlobalStylesData.class);

        // not flagged: two empty objects
        GlobalStylesData.ThemeStyles unflagged =
                onSite(site, () -> data.userStyles("{\"version\":3,\"styles\":{\"color\":{\"text\":\"#181818\"}}}"));
        assertThat(unflagged.settings().toString()).isEqualTo("{}");
        assertThat(unflagged.styles().toString()).isEqualTo("{}");
        // not JSON: the same
        GlobalStylesData.ThemeStyles invalid = onSite(site, () -> data.userStyles("{\"version\":"));
        assertThat(invalid.settings().toString()).isEqualTo("{}");
        assertThat(invalid.styles().toString()).isEqualTo("{}");

        // flagged: the user data as read, without its title (the content WordPress was asked to show)
        String content = "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"title\":\"ignored\",\"settings\":"
                + "{\"color\":{\"palette\":{\"custom\":[{\"slug\":\"mine\",\"color\":\"#00ff00\","
                + "\"name\":\"Mine\"}]}}},"
                + "\"styles\":{\"color\":{\"text\":\"#111111\"},\"css\":\"p{margin:0}\",\"blocks\":{\"core/paragraph\":"
                + "{\"color\":{\"text\":\"#222222\"}}}}}";
        GlobalStylesData.ThemeStyles flagged = onSite(site, () -> data.userStyles(content));
        assertThat(flagged.settings().toString())
                .isEqualTo("{\"color\":{\"palette\":{\"custom\":[{\"slug\":\"mine\",\"color\":\"#00ff00\",\"name\":"
                        + "\"Mine\"}]}}}");
        assertThat(flagged.styles().get("color").toString()).isEqualTo("{\"text\":\"#111111\"}");
        assertThat(flagged.styles().get("css").asText()).isEqualTo("p{margin:0}");
        assertThat(flagged.styles().has("title")).isFalse();
        // this application registers no core block types, so the block's styles are read as WordPress reads styles
        // of an unregistered block
        JsonNode read = UserContent.read(
                        bean(GlobalStylesResolver.class).bundle(A).environment(), content)
                .data()
                .rawData();
        assertThat(flagged.settings()).isEqualTo(read.get("settings"));
        assertThat(flagged.styles()).isEqualTo(read.get("styles"));

        // past the caps: two empty objects
        StringBuilder palette = new StringBuilder();
        for (int i = 0; i < 1_001; i++) {
            palette.append(i == 0 ? "" : ",").append("{\"slug\":\"c").append(i).append("\",\"color\":\"#000\"}");
        }
        GlobalStylesData.ThemeStyles capped = onSite(
                site,
                () -> data.userStyles("{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"settings\":{\"color\":"
                        + "{\"palette\":[" + palette + "]}}}"));
        assertThat(capped.settings().toString()).isEqualTo("{}");
        assertThat(capped.styles().toString()).isEqualTo("{}");
    }

    @Test
    void theUserPostIsTheOneTheLookupFinds() throws Exception {
        SiteId site = TestData.site(dataSource, A);
        assertThat(onSite(site, () -> bean(GlobalStylesData.class).userPostId()))
                .isEmpty();

        SiteId withPost = TestData.site(dataSource, A);
        PostId post = TestData.stylesPost(
                dataSource, withPost, A, "publish", "2026-01-01T09:00:00Z", Styles.content("#191919"));
        assertThat(onSite(withPost, () -> bean(GlobalStylesData.class).userPostId()))
                .contains(post);
        assertThat(onSite(withPost, () -> bean(UserStylesPosts.class).find(A, Optional.empty())))
                .map(found -> found.id())
                .contains(post);

        // a theme declaring itself compatible reads that theme's post
        SiteId compatible = TestData.site(dataSource, B);
        PostId other = TestData.stylesPost(
                dataSource, compatible, A, "publish", "2026-01-01T09:00:00Z", Styles.content("#1a1a1a"));
        assertThat(onSite(compatible, () -> bean(GlobalStylesData.class).userPostId()))
                .contains(other);
    }
}
