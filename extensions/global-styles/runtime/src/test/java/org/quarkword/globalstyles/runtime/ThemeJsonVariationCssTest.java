package org.quarkword.globalstyles.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.NullNode;
import java.net.URI;
import java.time.ZoneId;
import java.util.Optional;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteFeatures;
import org.quarkword.core.SiteId;
import org.quarkword.core.SiteInfo;
import org.quarkword.core.SiteOptions;

/**
 * The failure path of the block style variation stylesheets: a site whose global styles cannot be read gets no
 * stylesheet, and the site is named for the log without looking the site up; a site that cannot be read at all still
 * gets {@code ""}, never an exception.
 */
class ThemeJsonVariationCssTest {

    /** A resolved site 7 whose {@code siteurl} is {@code siteUrl}; its options throw when {@code siteUrl} is null. */
    private static SiteContext site(Supplier<String> siteUrl) {
        return new SiteContext() {
            @Override
            public boolean isResolved() {
                return true;
            }

            @Override
            public SiteId siteId() {
                return SiteId.of(7);
            }

            @Override
            public SiteInfo site() {
                throw new AssertionError("the site is looked up in the database");
            }

            @Override
            public SiteFeatures features() {
                throw new AssertionError("not read");
            }

            @Override
            public SiteOptions options() {
                String url = siteUrl.get();
                return new SiteOptions() {
                    @Override
                    public Optional<JsonNode> get(String name) {
                        return Optional.empty();
                    }

                    @Override
                    public String string(String name, String fallback) {
                        return name.equals("siteurl") ? url : fallback;
                    }

                    @Override
                    public long number(String name, long fallback) {
                        return fallback;
                    }

                    @Override
                    public boolean flag(String name, boolean fallback) {
                        return fallback;
                    }
                };
            }

            @Override
            public ZoneId zone() {
                throw new AssertionError("not read");
            }

            @Override
            public Optional<URI> redirect() {
                return Optional.empty();
            }
        };
    }

    private static String css(ThemeJsonVariationCss bean) {
        return bean.css(
                "core/quote",
                "plain--1",
                JsonNodeFactory.instance.objectNode(),
                JsonNodeFactory.instance.objectNode(),
                JsonNodeFactory.instance.objectNode(),
                NullNode.getInstance());
    }

    @Test
    void failureKeyNamesTheSiteWithoutLookingItUp() {
        assertThat(ThemeJsonVariationCss.address(site(() -> "http://example.org")))
                .isEqualTo("7 http://example.org");
    }

    @Test
    void failingSiteLookupStillServesThePage() {
        SiteContext unreadable = site(() -> {
            throw new IllegalStateException("the options cannot be read");
        });
        assertThat(ThemeJsonVariationCss.address(unreadable)).isEmpty();
        ThemeJsonVariationCss bean = new ThemeJsonVariationCss(
                () -> {
                    throw new IllegalStateException("the global styles cannot be read");
                },
                (styles, block, variation, notices) -> {},
                () -> ThemeJsonVariationCss.address(unreadable));
        assertThat(css(bean)).isEmpty();
        assertThat(css(bean)).isEmpty();
        // a site name that itself throws
        ThemeJsonVariationCss throwing = new ThemeJsonVariationCss(
                () -> {
                    throw new IllegalStateException("the global styles cannot be read");
                },
                (styles, block, variation, notices) -> {},
                () -> {
                    throw new IllegalStateException("the site cannot be read");
                });
        assertThat(css(throwing)).isEmpty();
    }
}
