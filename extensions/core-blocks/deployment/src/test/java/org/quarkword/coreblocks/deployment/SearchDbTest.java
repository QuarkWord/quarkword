package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;
import org.quarkword.blocksrender.BlocksRenderConfig;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.blocksrender.runtime.ConfiguredThemeSupports;
import org.quarkword.coreblocks.deployment.CoreRenders.Rendered;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wpblocks.WpBlocks;
import org.quarkword.posts.LinkBuilder;

/**
 * {@code core/search} on both databases, with the markup WordPress 7.1.3 writes for the same attributes, search and
 * theme supports (its php runs, directive processing off, {@link SearchExpected}): the form, the label, the input with
 * the search, the hidden query entries, the button in each position, the search element, and the colours, typography,
 * borders and width on the elements they go on.
 */
class SearchDbTest {

    @RegisterExtension
    static final QuarkusExtensionTest app = CoreBlocksApp.with(
            SearchDbTest.class,
            SearchDbTest.SearchElementTheme.class,
            CoreRenders.class,
            TestMainQueries.class,
            SearchExpected.class);

    /**
     * The theme's {@code html5} kind {@code search-element}, as a test sets it; every other answer is the configured
     * theme's.
     */
    @Alternative
    @Priority(1)
    @ApplicationScoped
    public static class SearchElementTheme implements ThemeSupports {

        private volatile boolean searchElement;

        private final ThemeSupports configured;

        @Inject
        public SearchElementTheme(BlocksRenderConfig config) {
            this.configured = new ConfiguredThemeSupports(config);
        }

        /** Declares the kind or not (through a method: the bean is reached through a proxy). */
        public void searchElement(boolean value) {
            searchElement = value;
        }

        @Override
        public boolean has(String feature) {
            return configured.has(feature);
        }

        @Override
        public boolean has(String feature, String argument) {
            if (feature.equals("html5") && argument.equals("search-element")) {
                return searchElement;
            }
            return configured.has(feature, argument);
        }

        @Override
        public OptionalInt contentWidth() {
            return configured.contentWidth();
        }

        @Override
        public String stylesheet() {
            return configured.stylesheet();
        }

        @Override
        public boolean blockTheme() {
            return configured.blockTheme();
        }
    }

    @Inject
    BlockRendering rendering;

    @Inject
    TestMainQueries queries;

    @Inject
    LinkBuilder links;

    @Inject
    SearchElementTheme theme;

    @AfterEach
    void cleanUp() {
        theme.searchElement(false);
    }

    @Test
    void defaults() {
        // a form to the home address with the default label and button text, the button outside, the input's id from
        // the request's counter; the block's style is queued, no module
        Rendered rendered = render(SearchExpected.T_DEFAULTS_IN, Optional.empty());
        assertThat(rendered.html()).isEqualTo(expected(SearchExpected.T_DEFAULTS_HTML));
        assertThat(rendered.styles()).containsExactly("wp-block-search");
        assertThat(rendered.scriptModules()).isEmpty();
    }

    @Test
    void queryValueEscaped() {
        // the input's value is the main query's search, unslashed, escaped as the tag processor escapes ('&apos;')
        assertThat(render(SearchExpected.T_QUERY_SR2_IN, Optional.of(search("a \"b\" <c>")))
                        .html())
                .isEqualTo(expected(SearchExpected.T_QUERY_SR2_HTML));
        assertThat(render(SearchExpected.T_QUERY_SLASH_IN, Optional.of(search("a\"b\\c'd")))
                        .html())
                .isEqualTo(expected(SearchExpected.T_QUERY_SLASH_HTML));
        assertThat(render(SearchExpected.T_QUERY_HOSTILE_IN, Optional.of(search("\"><script>alert(1)</script>")))
                        .html())
                .isEqualTo(expected(SearchExpected.T_QUERY_HOSTILE_HTML));
    }

    @Test
    void buttonOnly() {
        // button-only: the form's directives and context, the input hidden from the accessibility tree, the button's
        // type, label, expanded state and WordPress's aria-controls that repeats the id's prefix, all unprocessed;
        // the view module queued once
        Rendered rendered = render(SearchExpected.T_ONLY_IN, Optional.empty());
        assertThat(rendered.html()).isEqualTo(expected(SearchExpected.T_ONLY_HTML));
        assertThat(rendered.scriptModules()).containsExactly(SearchExpected.T_ONLY_MODULES);
        assertThat(rendered.interactivityState()).isEmpty();
    }

    @Test
    void hiddenInputs() {
        // each query entry a hidden input, its key and value escaped; a list's keys are its indexes; scalars as PHP
        // writes them; an empty query or one the schema drops writes none
        assertThat(render(SearchExpected.T_HIDDEN_IN, Optional.empty()).html())
                .isEqualTo(expected(SearchExpected.T_HIDDEN_HTML));
    }

    @Test
    void searchElement() {
        // tagName "search" writes the search element around a form without its role; an empty tagName does too when
        // the theme declares html5's search-element, and any other name keeps the form
        assertThat(render(SearchExpected.T_TAGS_IN, Optional.empty()).html())
                .isEqualTo(expected(SearchExpected.T_TAGS_HTML));
        theme.searchElement(true);
        assertThat(render(SearchExpected.T_TAGS_HTML5_IN, Optional.empty()).html())
                .isEqualTo(expected(SearchExpected.T_TAGS_HTML5_HTML));
    }

    @Test
    void emptyTexts() {
        // an empty label is "Search", read by screen readers only; an empty button text leaves the button empty with
        // an empty aria-label; "0" and " " as PHP reads them; markup in the button text through wp_kses_post and
        // stripped in its aria-label; the icon replaces the text
        assertThat(render(SearchExpected.T_TEXTS_IN, Optional.empty()).html())
                .isEqualTo(expected(SearchExpected.T_TEXTS_HTML));
        assertThat(render(SearchExpected.T_POSITIONS_IN, Optional.empty()).html())
                .isEqualTo(expected(SearchExpected.T_POSITIONS_HTML));
    }

    @Test
    void labelDecoration() {
        // the label shows its typography classes when showLabel is set as PHP reads it, but gets the text decoration
        // unless showLabel is exactly false: a 0 or "0" hides the label and still decorates it
        assertThat(render(SearchExpected.T_DECO_IN, Optional.empty()).html())
                .isEqualTo(expected(SearchExpected.T_DECO_HTML));
    }

    @Test
    void widthAndColours() {
        // the width on the inside wrapper (a whole number of the unit); the radius on the input and the button, and
        // with the button inside on the wrapper too, 4px more; borders on the wrapper with the button inside, else on
        // the input and the button; colours on the button, or on the input without one; typography on each element,
        // the text decoration on the label and the button only
        assertThat(render(SearchExpected.T_WIDTH_IN, Optional.empty()).html())
                .isEqualTo(expected(SearchExpected.T_WIDTH_HTML));
        assertThat(render(SearchExpected.T_RADIUS_IN, Optional.empty()).html())
                .isEqualTo(expected(SearchExpected.T_RADIUS_HTML));
        assertThat(render(SearchExpected.T_BORDER_IN, Optional.empty()).html())
                .isEqualTo(expected(SearchExpected.T_BORDER_HTML));
    }

    @Test
    void idsFollowTheRequestsCounter() {
        // two searches in one request: the second takes the counter's next id, in its label, its input and its
        // button's aria-controls
        assertThat(render(SearchExpected.T_TWO_IN, Optional.empty()).html())
                .isEqualTo(expected(SearchExpected.T_TWO_HTML));
    }

    // ---- helpers

    /** A search results main query for {@code s} (the search as the query left it). */
    private static MainQuery search(String s) {
        return new MainQuery(
                List.of(),
                0,
                0,
                0,
                0,
                Set.of("is_search"),
                Optional.empty(),
                Map.of("s", s, "post_type", "any"),
                Optional.empty(),
                "/?s=",
                Map.of());
    }

    private String expected(String html) {
        return html.replace(
                "{home}", CoreRenders.inRequest(scope -> links.home()).html());
    }

    /** WordPress's {@code do_blocks(markup)} under {@code query}, in one request. */
    private Rendered render(String markup, Optional<MainQuery> query) {
        return CoreRenders.inRequest(scope -> {
            query.ifPresent(queries::set);
            StringBuilder out = new StringBuilder();
            for (Block block : WpBlocks.parse(markup)) {
                out.append(rendering.render(block, OptionalLong.empty()));
            }
            return out.toString();
        });
    }
}
