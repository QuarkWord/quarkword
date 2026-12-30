package org.quarkword.globalstyles.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.lib.wpthemejson.UserDataLimits;
import org.quarkword.posts.SanitizeTitle;

/** What the resolution log writes, and how often. */
class ResolutionLogTest {

    private static final ThemeBundle BLOCK = ThemeBundleTest.bundle(ThemeBundleTest.own("qwgs-block"));
    private static final String CONTENT_MARK = "qw-secret-content-mark";

    private static SiteResolution invalid(long id, String modified) {
        return SiteResolution.of(
                BLOCK,
                Optional.of(new SiteResolution.UserPost(
                        PostId.of(id), "{\"" + CONTENT_MARK + "\":", Instant.parse(modified))),
                true);
    }

    @Test
    void aThemeIsLoggedOnceAndASiteOncePerPostVersion() {
        List<String> lines = new ArrayList<>();
        ResolutionLog log = new ResolutionLog(lines::add);

        log.bundle(BLOCK);
        log.bundle(BLOCK);
        assertThat(lines)
                .containsExactly(
                        "Theme qwgs-block: Error when decoding a JSON file at path themes/qwgs-block/styles/bad.json:"
                                + " Syntax error",
                        "Theme qwgs-block: The file themes/qwgs-block/styles/sections/noversion.json has no"
                                + " \"version\" and is read as holding no data");

        lines.clear();
        SiteId site = new SiteId(3);
        log.site(site, invalid(9, "2026-01-01T00:00:00Z"));
        log.site(site, invalid(9, "2026-01-01T00:00:00Z"));
        assertThat(lines)
                .containsExactly("Site 3, theme qwgs-block: Error when decoding a theme.json schema for user data."
                        + " Syntax error");
        log.site(site, invalid(9, "2026-01-02T00:00:00Z"));
        log.site(new SiteId(4), invalid(9, "2026-01-01T00:00:00Z"));
        assertThat(lines).hasSize(3).noneMatch(line -> line.contains(CONTENT_MARK));

        // a site with nothing of its own to say logs nothing: its theme's warnings were logged with the theme
        lines.clear();
        log.site(new SiteId(5), SiteResolution.of(BLOCK, Optional.empty(), true));
        assertThat(lines).isEmpty();
    }

    @Test
    void aSiteLeavesOutTheLinesItsThemeLogged() {
        // a spacing scale cap of one step reads core's scale as absent: a theme warning every merged document repeats
        ThemeBundle capped = ThemeBundle.build(
                ThemeBundleTest.own("qwgs-child"),
                CoreData.blockTypeData(),
                Optional.of(CoreData.themeJson()),
                SanitizeTitle::of,
                new UserDataLimits(1L));
        assertThat(capped.warnings()).isNotEmpty();
        SiteResolution site = SiteResolution.of(
                capped,
                Optional.of(new SiteResolution.UserPost(
                        PostId.of(9), "{\"" + CONTENT_MARK + "\":", Instant.parse("2026-01-01T00:00:00Z"))),
                true);
        assertThat(site.warnings()).containsAll(capped.warnings());
        List<String> lines = new ArrayList<>();
        new ResolutionLog(lines::add).site(new SiteId(3), site);
        assertThat(lines)
                .containsExactly("Site 3, theme qwgs-child: Error when decoding a theme.json schema for user data."
                        + " Syntax error");
    }

    @Test
    void pastTheBoundNothingMoreIsLogged() {
        List<String> lines = new ArrayList<>();
        ResolutionLog log = new ResolutionLog(lines::add);
        SiteResolution resolution = invalid(9, "2026-01-01T00:00:00Z");
        for (int i = 1; i <= ResolutionLog.WARNED_LIMIT + 5; i++) {
            log.site(new SiteId(i), resolution);
        }
        assertThat(lines).hasSize(10_000);
    }

    @Test
    void failuresAreLoggedOnceWithoutContent() {
        List<String> lines = new ArrayList<>();
        ResolutionLog log = new ResolutionLog(lines::add);

        log.themeFailed("qwgs-broken", new IllegalStateException("unreadable"));
        log.themeFailed("qwgs-broken", new IllegalStateException("unreadable again"));
        assertThat(lines)
                .containsExactly("Theme qwgs-broken: its data could not be read and it is read as holding no files:"
                        + " java.lang.IllegalStateException: unreadable");

        lines.clear();
        SiteId site = new SiteId(6);
        log.siteFailed(site, "qwgs-block", new IllegalStateException("no database"));
        log.siteFailed(site, "qwgs-block", new IllegalStateException("still no database"));
        log.siteFailed(site, "qwgs-block", new IllegalArgumentException("another failure"));
        log.siteFailed(new SiteId(7), "qwgs-block", new IllegalStateException("no database"));
        assertThat(lines)
                .containsExactly(
                        "Site 6, theme qwgs-block: the user global styles could not be read; the theme's styles are"
                                + " served alone and the next read tries again: java.lang.IllegalStateException: no"
                                + " database",
                        "Site 6, theme qwgs-block: the user global styles could not be read; the theme's styles are"
                                + " served alone and the next read tries again: java.lang.IllegalArgumentException:"
                                + " another failure",
                        "Site 7, theme qwgs-block: the user global styles could not be read; the theme's styles are"
                                + " served alone and the next read tries again: java.lang.IllegalStateException: no"
                                + " database");
    }

    @Test
    void frontNoticesAreLoggedOncePerStylesVersionAndAddress() {
        List<String> lines = new ArrayList<>();
        ResolutionLog log = new ResolutionLog(lines::add);
        List<String> notices = List.of("qwgs notice one", "qwgs notice two");
        SiteId site = new SiteId(3);

        log.front(site, "qwgs-block", 1, "http://a.example", notices);
        log.front(site, "qwgs-block", 1, "http://a.example", notices);
        assertThat(lines)
                .containsExactly(
                        "Site 3, theme qwgs-block, pages of http://a.example: qwgs notice one",
                        "Site 3, theme qwgs-block, pages of http://a.example: qwgs notice two");

        // another address, another version of the site's styles, another site: each logged once more
        lines.clear();
        log.front(site, "qwgs-block", 1, "https://a.example", notices);
        log.front(site, "qwgs-block", 2, "http://a.example", notices);
        log.front(new SiteId(4), "qwgs-block", 1, "http://a.example", notices);
        log.front(new SiteId(4), "qwgs-block", 1, "http://a.example", notices);
        assertThat(lines).hasSize(6);

        // the theme's own styles without a site, however often they are built
        lines.clear();
        log.themeFront("qwgs-block", "http://a.example", List.of("qwgs notice one"));
        log.themeFront("qwgs-block", "http://a.example", List.of("qwgs notice one"));
        assertThat(lines).containsExactly("Theme qwgs-block, pages of http://a.example: qwgs notice one");

        // nothing to say takes no key
        lines.clear();
        log.front(site, "qwgs-block", 7, "http://a.example", List.of());
        log.themeFront("qwgs-block", "http://b.example", List.of());
        assertThat(lines).isEmpty();
    }

    @Test
    void editorNoticesAreLoggedOncePerStylesVersionAndAddress() {
        List<String> lines = new ArrayList<>();
        ResolutionLog log = new ResolutionLog(lines::add);
        List<String> notices = List.of("qwgs notice one", "qwgs notice two");
        SiteId site = new SiteId(3);

        log.editor(site, "qwgs-block", 1, "http://a.example", notices);
        log.editor(site, "qwgs-block", 1, "http://a.example", notices);
        assertThat(lines)
                .containsExactly(
                        "Site 3, theme qwgs-block, editor of http://a.example: qwgs notice one",
                        "Site 3, theme qwgs-block, editor of http://a.example: qwgs notice two");

        // another address, another version of the site's styles, another site: each logged once more
        lines.clear();
        log.editor(site, "qwgs-block", 1, "https://a.example", notices);
        log.editor(site, "qwgs-block", 2, "http://a.example", notices);
        log.editor(new SiteId(4), "qwgs-block", 1, "http://a.example", notices);
        log.editor(new SiteId(4), "qwgs-block", 1, "http://a.example", notices);
        assertThat(lines).hasSize(6);

        // an editor key and a front key of the same site, theme, version and address never suppress each other
        lines.clear();
        log.front(site, "qwgs-block", 1, "http://a.example", notices);
        assertThat(lines).hasSize(2).allMatch(line -> line.contains("pages of http://a.example"));
        lines.clear();
        log.front(site, "qwgs-block", 5, "http://c.example", notices);
        log.editor(site, "qwgs-block", 5, "http://c.example", notices);
        assertThat(lines).hasSize(4);

        // the theme's own styles without a site, however often they are built
        lines.clear();
        log.themeEditor("qwgs-block", "http://a.example", List.of("qwgs notice one"));
        log.themeEditor("qwgs-block", "http://a.example", List.of("qwgs notice one"));
        log.themeFront("qwgs-block", "http://a.example", List.of("qwgs notice one"));
        assertThat(lines)
                .containsExactly(
                        "Theme qwgs-block, editor of http://a.example: qwgs notice one",
                        "Theme qwgs-block, pages of http://a.example: qwgs notice one");

        // nothing to say takes no key
        lines.clear();
        log.editor(site, "qwgs-block", 7, "http://a.example", List.of());
        log.themeEditor("qwgs-block", "http://b.example", List.of());
        assertThat(lines).isEmpty();
        log.editor(site, "qwgs-block", 7, "http://a.example", notices);
        log.themeEditor("qwgs-block", "http://b.example", notices);
        assertThat(lines).hasSize(4);
    }

    @Test
    void frontNoticesStayWithinTheBound() {
        List<String> lines = new ArrayList<>();
        ResolutionLog log = new ResolutionLog(lines::add);
        for (int i = 1; i <= ResolutionLog.WARNED_LIMIT + 5; i++) {
            log.front(new SiteId(i), "qwgs-block", 1, "http://a.example", List.of("qwgs notice"));
        }
        log.site(new SiteId(1), invalid(9, "2026-01-01T00:00:00Z"));
        assertThat(lines).hasSize(10_000);
    }
}
