package org.quarkword.coreblocks.runtime.blocks;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.security.ForbiddenException;
import io.quarkus.security.UnauthorizedException;
import java.lang.reflect.Proxy;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.TemplatePartFiles;
import org.quarkword.core.PostId;
import org.quarkword.posts.Posts;
import org.quarkword.taxonomy.Terms;
import org.quarkword.taxonomy.ThemeTermPosts;

/** The template part helpers against WordPress 7.1.3's {@code validate_file}, {@code tag_escape} and area tags. */
class TemplatePartsTest {

    @Test
    void validateFileAndTagEscapeAsWordPress() {
        // the values of WordPress's validate_file and tag_escape from its php run
        Object[][] validate = {
            {"", 0},
            {"header", 0},
            {"../header", 1},
            {"../", 1},
            {"a/../b", 1},
            {"header/..", 0},
            {"header/../", 0},
            {"..header", 0},
            {"header..", 0},
            {"c:header", 2},
            {"C:x", 2},
            {"a\\..\\b", 1},
            {"..\\x", 1},
            {"x/..", 0},
            {"../a/../b", 1},
            {"./x", 0},
            {"/abs", 0},
            {"a:b", 2},
            {"a..//", 0},
            {"x//../", 0},
            {"php://x", 0},
            {"../..", 1},
            {"..../", 0},
            {"....//", 0},
            {"a/..\\\\", 0},
            {"\\\\\\\\..\\\\", 0},
            {":x", 0},
            {"x:", 2},
            {".../", 0},
            {"a/.../b", 1},
            {"a\u0000../b", 1},
            {"a..\\\\", 0},
            // wp_normalize_path keeps a leading pair of slashes, and a pair after a line feed
            {"//:x", 0},
            {"///:x", 0},
            {"\\\\:x", 0},
            {"a//:x", 0},
            {"\n//../x", 1},
            {"x\n//..//", 0},
            {"//../x", 1},
            {"/:x", 2},
            {"\\\\\\\\..", 0},
            {"a///..//", 0}
        };
        for (Object[] row : validate) {
            assertThat(TemplateParts.validateFile((String) row[0]))
                    .as("validate_file %s", row[0])
                    .isEqualTo(row[1]);
        }
        String[][] escape = {
            {"H2", "h2"},
            {"script", "script"},
            {"h<1", "h1"},
            {"img src=x", "imgsrcx"},
            {"my-tag:x_1", "my-tag:x_1"},
            {"div\u0000", "div"},
            {"\u00e9", ""},
            {"\u00dc-x", "-x"},
            {"", ""}
        };
        for (String[] row : escape) {
            assertThat(TemplateParts.tagEscape(row[0]))
                    .as("tag_escape %s", row[0])
                    .isEqualTo(row[1]);
        }
    }

    @Test
    void areasAndTheirTags() {
        assertThat(TemplateParts.knownArea("header")).isEqualTo("header");
        assertThat(TemplateParts.knownArea("footer")).isEqualTo("footer");
        assertThat(TemplateParts.knownArea("navigation-overlay")).isEqualTo("navigation-overlay");
        assertThat(TemplateParts.knownArea("uncategorized")).isEqualTo("uncategorized");
        assertThat(TemplateParts.knownArea("sidebar")).isEqualTo("uncategorized");
        assertThat(TemplateParts.knownArea("Header")).isEqualTo("uncategorized");
        assertThat(TemplateParts.areaTag("header")).isEqualTo("header");
        assertThat(TemplateParts.areaTag("footer")).isEqualTo("footer");
        assertThat(TemplateParts.areaTag("navigation-overlay")).isEqualTo("div");
        assertThat(TemplateParts.areaTag("uncategorized")).isEqualTo("div");
    }

    @Test
    void theActiveThemesNames() {
        // the stylesheet, then the stylesheet it is compatible with; an empty or repeated declaration adds nothing
        assertThat(TemplateParts.themeNames("qwhybrid", Optional.empty())).containsExactly("qwhybrid");
        assertThat(TemplateParts.themeNames("qwhybrid", Optional.of("qwlegacy")))
                .containsExactly("qwhybrid", "qwlegacy");
        assertThat(TemplateParts.themeNames("qwhybrid", Optional.of(""))).containsExactly("qwhybrid");
        assertThat(TemplateParts.themeNames("qwhybrid", Optional.of("qwhybrid")))
                .containsExactly("qwhybrid");
        // a block's theme names the active theme exactly
        assertThat(TemplateParts.namesActiveTheme("qwlegacy", "qwhybrid", Optional.of("qwlegacy")))
                .isTrue();
        assertThat(TemplateParts.namesActiveTheme("qwhybrid", "qwhybrid", Optional.of("qwlegacy")))
                .isTrue();
        assertThat(TemplateParts.namesActiveTheme("QWLegacy", "qwhybrid", Optional.of("qwlegacy")))
                .isFalse();
        assertThat(TemplateParts.namesActiveTheme("qwlegacy", "qwhybrid", Optional.empty()))
                .isFalse();
        assertThat(TemplateParts.namesActiveTheme("", "qwhybrid", Optional.of("")))
                .isFalse();
    }

    @Test
    void aReadTheViewerMayNotMakeIsNoPart() {
        // the published part's read refused (as Posts refuses a viewer who may not read it): no database part, and the
        // file lookup decides, as RenderScope.post reads a post it may not read
        for (RuntimeException refusal :
                new RuntimeException[] {new ForbiddenException(), new UnauthorizedException()}) {
            ThemeTermPosts themePosts = proxy(ThemeTermPosts.class, method -> {
                if (method.equals("templates")) {
                    return List.of(new ThemeTermPosts.ThemeTermPost(
                            PostId.of(7), "header", "quarkword", Instant.parse("2026-01-01T00:00:00Z")));
                }
                throw new UnsupportedOperationException(method);
            });
            Posts posts = proxy(Posts.class, method -> {
                if (method.equals("find")) {
                    throw refusal;
                }
                throw new UnsupportedOperationException(method);
            });
            TemplatePartFiles files = proxy(TemplatePartFiles.class, method -> {
                if (method.equals("find")) {
                    return Optional.empty();
                }
                throw new UnsupportedOperationException(method);
            });
            Terms terms = proxy(Terms.class, method -> {
                throw new UnsupportedOperationException(method);
            });
            BlockRenders renders = proxy(BlockRenders.class, method -> {
                throw new UnsupportedOperationException(method);
            });
            assertThat(TemplateParts.find(
                            "quarkword",
                            "header",
                            new TemplateParts.Sources(posts, terms, themePosts, files, renders, List.of("quarkword"))))
                    .as(refusal.getClass().getSimpleName())
                    .isEmpty();
        }
    }

    private static <T> T proxy(Class<T> type, Function<String, Object> answer) {
        return type.cast(Proxy.newProxyInstance(
                type.getClassLoader(), new Class<?>[] {type}, (self, method, args) -> answer.apply(method.getName())));
    }
}
