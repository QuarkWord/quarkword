package org.quarkword.it.coreblocks;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Callable;
import org.junit.jupiter.api.Test;
import org.quarkword.blocks.BlockPattern;
import org.quarkword.blocks.BlockPatternRegistry;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.Posts;
import org.quarkword.security.Memberships;
import org.quarkword.security.NewUser;
import org.quarkword.security.RunAs;
import org.quarkword.security.SystemIdentity;
import org.quarkword.security.UserProfile;
import org.quarkword.security.runtime.ProfileProvisioning;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;
import org.quarkword.testing.wprenderparity.RenderFixtures;

/**
 * The structure the QuarkWord side of the render comparison writes and registers as the WordPress side does: a template
 * or template part's theme and a template part's area are terms of {@code wp_theme} and {@code wp_template_part_area}
 * named as the fixture names them (WordPress's {@code wp_set_object_terms} of the name), written as the site's
 * administrator as the side writes them: a new area replaces the old one, a replacement without an area keeps the one
 * stored, and a theme named again stays the one term; and the application registers exactly the patterns of the
 * {@code base} fixtures, as the WordPress side's must-use plugin registers them. The application has a database of its
 * own, so the terms and the user written here never reach the comparison's site.
 */
@QuarkusTest
@TestProfile(QuarkWordSideStructureDbTest.Profile.class)
class QuarkWordSideStructureDbTest {

    private static final SiteId MAIN = SiteId.of(1);

    private static final String FIXTURES = """
            {"timezone":"UTC","permalinkStructure":"",
             "users":[{"ref":"a","login":"a","role":"administrator","displayName":"A"}],
             "posts":[{"ref":"header","id":1001,"type":"wp_template_part","slug":"header","theme":"qwclassic",
                       "area":"header","dateLocal":"2026-01-01 00:00:00"},
                      {"ref":"footer","id":1002,"type":"wp_template_part","slug":"header","theme":"qwclassic",
                       "area":"footer","dateLocal":"2026-01-01 00:00:00"},
                      {"ref":"plain","id":1004,"type":"wp_template_part","slug":"header","theme":"qwclassic",
                       "dateLocal":"2026-01-01 00:00:00"},
                      {"ref":"home","id":1003,"type":"wp_template","slug":"home","theme":"qwclassic",
                       "dateLocal":"2026-01-01 00:00:00"}]}
            """;

    /** A database of the class's own: a Dev Services database is started for each distinct configuration. */
    public static class Profile implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of("quarkus.datasource.\"quarkword\".devservices.db-name", "side");
        }
    }

    @Inject
    QuarkWordRenderSide side;

    @Inject
    SiteScope siteScope;

    @Inject
    SystemIdentity system;

    @Inject
    RunAs runAs;

    @Inject
    ProfileProvisioning profiles;

    @Inject
    Memberships memberships;

    @Inject
    Posts posts;

    @Inject
    Terms terms;

    @Inject
    BlockPatternRegistry patterns;

    @Test
    void templatePartKeepsThemeAndArea() throws Exception {
        RenderFixtures fixtures = RenderFixtures.parse(FIXTURES, "structure");
        PostId part = make("wp_template_part", "header");
        PostId template = make("wp_template", "home");
        UserProfile admin = administrator();
        try {
            as(admin, () -> {
                side.templateTerms(part, fixtures.post("header"));
                side.templateTerms(template, fixtures.post("home"));
                return null;
            });
            assertThat(names(part, "wp_theme")).containsExactly("qwclassic=qwclassic");
            assertThat(names(part, "wp_template_part_area")).containsExactly("header=header");
            assertThat(names(template, "wp_theme")).containsExactly("qwclassic=qwclassic");
            assertThat(names(template, "wp_template_part_area")).isEmpty();

            // a replacement names its own area; the theme it repeats stays the one term
            as(admin, () -> {
                side.templateTerms(part, fixtures.post("footer"));
                return null;
            });
            assertThat(names(part, "wp_theme")).containsExactly("qwclassic=qwclassic");
            assertThat(names(part, "wp_template_part_area")).containsExactly("footer=footer");

            // a replacement without an area keeps the one stored
            as(admin, () -> {
                side.templateTerms(part, fixtures.post("plain"));
                return null;
            });
            assertThat(names(part, "wp_theme")).containsExactly("qwclassic=qwclassic");
            assertThat(names(part, "wp_template_part_area")).containsExactly("footer=footer");
        } finally {
            asSystem(() -> posts.delete(part, true));
            asSystem(() -> posts.delete(template, true));
        }
    }

    @Test
    void registersTheBaseFixturesPatterns() {
        assertThat(patterns.all().stream()
                        .filter(p -> p.name().startsWith("qw-test/"))
                        .map(QuarkWordSideStructureDbTest::fields))
                .containsExactly(
                        List.of(
                                "qw-test/greeting",
                                "Greeting",
                                "<!-- wp:paragraph -->\n<p>\"Hi\" -- :)</p>\n<!-- /wp:paragraph -->"),
                        List.of(
                                "qw-test/ring-a",
                                "Ring A",
                                "<!-- wp:paragraph -->\n<p>a</p>\n<!-- /wp:paragraph -->\n\n"
                                        + "<!-- wp:pattern {\"slug\":\"qw-test/ring-b\"} /-->"),
                        List.of(
                                "qw-test/ring-b",
                                "Ring B",
                                "<!-- wp:paragraph -->\n<p>b</p>\n<!-- /wp:paragraph -->\n\n"
                                        + "<!-- wp:pattern {\"slug\":\"qw-test/ring-a\"} /-->"));
    }

    private static List<String> fields(BlockPattern pattern) {
        return List.of(pattern.name(), pattern.title(), pattern.content());
    }

    private PostId make(String type, String slug) throws Exception {
        return asSystem(() -> posts.create(PostChanges.builder()
                        .type(type)
                        .status("publish")
                        .title(slug)
                        .slug(slug)
                        .build())
                .id());
    }

    /** The post's terms of {@code taxonomy}, each as {@code name=slug}. */
    private List<String> names(PostId post, String taxonomy) throws Exception {
        return asSystem(() -> terms.postTerms(post, taxonomy).stream()
                .map((TermSnapshot t) -> t.name() + "=" + t.slug())
                .toList());
    }

    /** A new user with the administrator role on the main site, as the fixtures' first user is made. */
    private UserProfile administrator() throws Exception {
        String login = "side-admin";
        UserProfile admin = asSystem(() -> profiles.provisionImported(
                login,
                new NewUser(
                        login,
                        Optional.empty(),
                        login,
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty(),
                        Set.of(),
                        "")));
        asSystem(() -> memberships.add(MAIN, admin.id(), "administrator"));
        return admin;
    }

    private <T> T as(UserProfile user, Callable<T> work) throws Exception {
        return siteScope.call(MAIN, () -> runAs.call(user.id(), work));
    }

    private <T> T asSystem(Callable<T> work) throws Exception {
        return siteScope.call(MAIN, () -> system.call(work));
    }
}
