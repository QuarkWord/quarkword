package org.quarkword.globalstyles.deployment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.quarkword.globalstyles.deployment.Styles.bean;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.agroal.api.AgroalDataSource;
import io.quarkus.agroal.DataSource;
import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.globalstyles.GlobalStyles;
import org.quarkword.globalstyles.ResolvedStyles;
import org.quarkword.persistence.runtime.OptionWrites;
import org.quarkword.posts.PostChanges;

/**
 * One site's global styles never reach another site: two sites of one network with different themes and user posts,
 * read in turns on eight threads, each read their own, and each site is resolved once however many reads miss at once;
 * a theme switch and a user post save on one site leave the other site's kept styles as they are.
 */
class SiteIsolationDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = GlobalStylesApp.withThemes(SiteIsolationDbTest.class);

    static final String A = "qwgs-db-a";
    static final String B = "qwgs-db-b";
    static final String CLASSIC = "qwgs-db-classic";

    static final int THREADS = 8;
    static final int REQUESTS = 2_000;

    @Inject
    @DataSource("quarkword")
    AgroalDataSource dataSource;

    @Test
    void userStylesStayOnTheirSite() throws Exception {
        SiteId first = TestData.site(dataSource, A);
        SiteId second = TestData.site(dataSource, B);
        PostId firstPost = TestData.stylesPost(
                dataSource, first, A, "publish", "2026-01-01T09:00:00Z", Styles.palette("qwdb-first", "#101010"));
        TestData.stylesPost(
                dataSource, second, B, "publish", "2026-01-01T09:00:00Z", Styles.palette("qwdb-second", "#202020"));
        JsonNode firstSettings = Styles.fresh(first, true).settings();
        JsonNode secondSettings = Styles.fresh(second, true).settings();
        assertThat(firstSettings.at("/color/palette/custom/0/slug").asText()).isEqualTo("qwdb-first");
        assertThat(secondSettings.at("/color/palette/custom/0/slug").asText()).isEqualTo("qwdb-second");
        assertThat(firstSettings.at("/color/palette/theme/0/slug").asText()).isEqualTo("qwdb-sand");
        assertThat(secondSettings.at("/color/palette/theme/0/slug").asText()).isEqualTo("qwdb-slate");

        // every resolved styles object a read was answered with, by site: one per site, as each miss resolves once
        Set<ResolvedStyles> firstSeen = Collections.synchronizedSet(Collections.newSetFromMap(new IdentityHashMap<>()));
        Set<ResolvedStyles> secondSeen =
                Collections.synchronizedSet(Collections.newSetFromMap(new IdentityHashMap<>()));
        List<Callable<Object>> readers = new ArrayList<>();
        for (int thread = 0; thread < THREADS; thread++) {
            int offset = thread;
            readers.add(() -> {
                int wrong = 0;
                for (int request = 0; request < REQUESTS / THREADS; request++) {
                    boolean odd = (request + offset) % 2 == 1;
                    SiteId site = odd ? second : first;
                    JsonNode expected = odd ? secondSettings : firstSettings;
                    String stylesheet = odd ? B : A;
                    Set<ResolvedStyles> seen = odd ? secondSeen : firstSeen;
                    boolean same = Identities.onSite(site, Identities.anonymous(), () -> {
                        GlobalSettings settings = bean(GlobalSettings.class);
                        ResolvedStyles current = bean(GlobalStyles.class).current();
                        seen.add(current);
                        return settings.settings().equals(expected)
                                && settings.setting("color", "palette")
                                        .orElseThrow()
                                        .equals(expected.at("/color/palette"))
                                && current.stylesheet().equals(stylesheet);
                    });
                    if (!same) {
                        wrong++;
                    }
                }
                return wrong;
            });
        }
        long started = System.nanoTime();
        List<Object> results = Races.run(readers);
        System.out.println("site isolation: " + REQUESTS + " reads on " + THREADS + " threads in "
                + (System.nanoTime() - started) / 1_000_000 + " ms");
        assertThat(results).containsOnly(0);
        assertThat(firstSeen).as("resolutions of the first site").hasSize(1);
        assertThat(secondSeen).as("resolutions of the second site").hasSize(1);

        // the second site's styles, as kept
        ResolvedStyles kept = Styles.current(second);
        assertThat(Styles.current(second)).isSameAs(kept);

        // the first site switches its theme and saves its user post: the second site's kept styles are untouched
        Styles.asSystem(
                first, () -> bean(OptionWrites.class).set(first, "stylesheet", TextNode.valueOf(CLASSIC), null));
        Styles.update(
                first,
                firstPost,
                PostChanges.builder()
                        .content(Styles.palette("qwdb-first-saved", "#303030"))
                        .build());
        assertThat(Styles.current(first).stylesheet()).isEqualTo(CLASSIC);
        assertThat(Styles.current(first).themeHasThemeJson()).isFalse();
        assertThat(Styles.current(second)).isSameAs(kept);
        assertThat(Styles.settings(second)).isEqualTo(secondSettings);

        // back on its theme, the first site reads its saved post; the second site's styles are still the kept ones
        Styles.asSystem(first, () -> bean(OptionWrites.class).set(first, "stylesheet", TextNode.valueOf(A), null));
        assertThat(Styles.settings(first).at("/color/palette/custom/0/slug").asText())
                .isEqualTo("qwdb-first-saved");
        assertThat(Styles.current(second)).isSameAs(kept);
    }
}
