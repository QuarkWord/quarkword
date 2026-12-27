package org.quarkword.globalstyles.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.quarkword.lib.wpthemejson.GlobalStylesFilter;
import org.quarkword.lib.wpthemejson.ThemeJsonEnvironment;
import org.quarkword.posts.SanitizeTitle;
import org.quarkword.posts.SaveFilters;

/**
 * The save filter reads the active theme only for a content that can decode to user global styles: one whose first
 * character after JSON white space opens an object. Any other content (markup, a byte order mark, a list, a number,
 * white space JSON does not skip) comes back as it is, as the content filter itself gives it back.
 */
class GlobalStylesPostFilterTest {

    static final ThemeJsonEnvironment ENVIRONMENT = ThemeJsonEnvironment.of(List.of(), SanitizeTitle::of);

    static final SaveFilters FILTERED = new SaveFilters(true, true);

    static final String FLAGGED = "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"styles\":{\"color\":"
            + "{\"text\":\"#010101\"}},\"bogus\":1}";

    @Test
    void contentThatOpensNoObjectIsKeptWithoutReadingTheTheme() {
        AtomicInteger reads = new AtomicInteger();
        GlobalStylesPostFilter filter = new GlobalStylesPostFilter(() -> {
            reads.incrementAndGet();
            return ENVIRONMENT;
        });
        for (String content : new String[] {
            "",
            " \t\r\n",
            "<p>hello</p>",
            "\uFEFF" + FLAGGED,
            "[" + FLAGGED + "]",
            "[{\"isGlobalStylesUserThemeJSON\":true}]",
            "1e999",
            "\"" + FLAGGED.replace("\"", "\\\"") + "\"",
            "\f" + FLAGGED,
            "\u00A0" + FLAGGED,
            "\u000b" + FLAGGED
        }) {
            assertThat(filter.filter(content, FILTERED)).as(content).contains(content);
            // the content filter itself gives each back unchanged
            assertThat(GlobalStylesFilter.filter(ENVIRONMENT, content, false))
                    .as(content)
                    .contains(content);
        }
        assertThat(reads).hasValue(0);
    }

    @Test
    void contentThatOpensAnObjectIsFiltered() {
        AtomicInteger reads = new AtomicInteger();
        GlobalStylesPostFilter filter = new GlobalStylesPostFilter(() -> {
            reads.incrementAndGet();
            return ENVIRONMENT;
        });
        String filtered = "{\"version\":3,\"styles\":{\"color\":{\"text\":\"#010101\"}},"
                + "\"isGlobalStylesUserThemeJSON\":true}";
        assertThat(filter.filter(FLAGGED, FILTERED)).contains(filtered);
        assertThat(filter.filter(" \t\r\n" + FLAGGED, FILTERED)).contains(filtered);
        // an object without the flag is read too, and kept
        assertThat(filter.filter("{\"a\":1}", FILTERED)).isEqualTo(Optional.of("{\"a\":1}"));
        assertThat(reads).hasValue(3);
    }
}
