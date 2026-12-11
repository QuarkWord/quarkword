package org.quarkword.coreblocks.deployment;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.QuarkusExtensionTest;
import jakarta.inject.Inject;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.quarkword.blocks.BlockRendering;

/**
 * {@code core/post-date} with a literal {@code datetime} and no post, on the main site's default options (no zone
 * name, offset 0, {@code date_format} {@code F j, Y}), with the values WordPress 7.1.3 gives for the same markup on
 * those options. The clock is pinned for {@code human-diff}.
 */
class PostDateTest {

    @RegisterExtension
    static final QuarkusExtensionTest app =
            CoreBlocksApp.with(PostDateTest.class, CoreRenders.class, PinnedClock.class);

    @Inject
    BlockRendering rendering;

    @Inject
    PinnedClock clock;

    @AfterEach
    void unpin() {
        clock.set(PinnedClock.START);
    }

    private String html(String markup) {
        return CoreRenders.doBlocks(rendering, markup, Optional.empty()).html();
    }

    private static String date(String datetime, String text) {
        return "<div class=\"wp-block-post-date\"><time datetime=\"" + datetime + "\">" + text + "</time></div>";
    }

    @Test
    void literalDatetimeWithoutContext() {
        // without a post the block has no date of its own; a literal one needs none
        assertThat(html("<!-- wp:post-date /--><!-- wp:post-date {\"datetime\":\"2020-01-01T00:00:00Z\"} /-->"))
                .isEqualTo(date("2020-01-01T00:00:00Z", "January 1, 2020"));
        // formatted in the site's zone, not in the offset the text carries
        assertThat(html("<!-- wp:post-date {\"datetime\":\"2020-05-06T07:08:09+02:00\",\"format\":\"Y-m-d H:i\"} /-->"))
                .isEqualTo(date("2020-05-06T07:08:09+02:00", "2020-05-06 05:08"));
    }

    @Test
    void emptyFormatsUseTheDateFormatOption() {
        String d = "{\"datetime\":\"2020-01-01T00:00:00Z\"";
        // "" and "0" are empty as PHP reads them; a number fails the schema and is dropped
        for (String format : new String[] {"\"\"", "\"0\"", "5"}) {
            assertThat(html("<!-- wp:post-date " + d + ",\"format\":" + format + "} /-->"))
                    .as("format %s", format)
                    .isEqualTo(date("2020-01-01T00:00:00Z", "January 1, 2020"));
        }
        // only the exact name asks for the distance; this is a plain format
        assertThat(html("<!-- wp:post-date " + d + ",\"format\":\"Human-diff\"} /-->"))
                .isEqualTo(date("2020-01-01T00:00:00Z", "0000000001am1-0100ff"));
    }

    @Test
    void emptyDatetimesWriteNothing() {
        for (String datetime : new String[] {"\"\"", "\"0\"", "5", "null"}) {
            assertThat(html("<!-- wp:post-date {\"datetime\":" + datetime + "} /-->"))
                    .as("datetime %s", datetime)
                    .isEmpty();
        }
    }

    @Test
    void hostileDatetimeIsEscapedWithNoText() {
        assertThat(html("<!-- wp:post-date {\"datetime\":\"\\\"><script>x</script>\"} /-->"))
                .isEqualTo(date("&quot;&gt;&lt;script&gt;x&lt;/script&gt;", ""));
        // under human-diff, PHP reads strtotime's false as 0: the time since the epoch
        assertThat(html("<!-- wp:post-date {\"datetime\":\"\\\"><script>x</script>\",\"format\":\"human-diff\"} /-->"))
                .isEqualTo(date("&quot;&gt;&lt;script&gt;x&lt;/script&gt;", "57 years ago"));
    }

    @Test
    void relativeTextHasNoText() {
        // WordPress writes the next day's date, and "10 hours from now" under human-diff
        assertThat(html("<!-- wp:post-date {\"datetime\":\"tomorrow\"} /-->")).isEqualTo(date("tomorrow", ""));
        assertThat(html("<!-- wp:post-date {\"datetime\":\"tomorrow\",\"format\":\"human-diff\"} /-->"))
                .isEqualTo(date("tomorrow", "57 years ago"));
        // a zone abbreviation, one-digit fields and a NUL inside the text, which PHP reads too
        assertThat(html("<!-- wp:post-date {\"datetime\":\"2020-01-01 10:00 CET\"} /-->"))
                .isEqualTo(date("2020-01-01 10:00 CET", ""));
        assertThat(html("<!-- wp:post-date {\"datetime\":\"2026-3-4\"} /-->")).isEqualTo(date("2026-3-4", ""));
        assertThat(html("<!-- wp:post-date {\"datetime\":\"2020-01-01\\u0000T00:00:00Z\"} /-->"))
                .isEqualTo(date("2020-01-01\u0000T00:00:00Z", ""));
    }

    @Test
    void humanDiffBothWays() {
        clock.set(Instant.parse("2026-12-08T00:00:00Z"));
        assertThat(
                        html(
                                "<!-- wp:post-date {\"datetime\":\"2026-03-04T05:06:07+01:00\",\"format\":\"human-diff\"} /-->"))
                .isEqualTo(date("2026-03-04T05:06:07+01:00", "9 months ago"));
        assertThat(html("<!-- wp:post-date {\"datetime\":\"2027-01-01T00:00:00Z\",\"format\":\"human-diff\"} /-->"))
                .isEqualTo(date("2027-01-01T00:00:00Z", "3 weeks from now"));
        // now itself is "ago"; one second later "from now"
        assertThat(html("<!-- wp:post-date {\"datetime\":\"2026-12-08T00:00:00Z\",\"format\":\"human-diff\"} /-->"))
                .isEqualTo(date("2026-12-08T00:00:00Z", "1 second ago"));
        assertThat(html("<!-- wp:post-date {\"datetime\":\"2026-12-08T00:00:01Z\",\"format\":\"human-diff\"} /-->"))
                .isEqualTo(date("2026-12-08T00:00:01Z", "1 second from now"));
        // the pinned clock moves the text
        clock.set(Instant.parse("2026-03-04T04:07:07Z"));
        assertThat(
                        html(
                                "<!-- wp:post-date {\"datetime\":\"2026-03-04T05:06:07+01:00\",\"format\":\"human-diff\"} /-->"))
                .isEqualTo(date("2026-03-04T05:06:07+01:00", "1 minute ago"));
    }

    @Test
    void linkBindingAndClassesWithoutContext() {
        // isLink needs a context postId, and a post data binding has no value without one, so the literal stays
        assertThat(html("<!-- wp:post-date {\"datetime\":\"2020-01-01T00:00:00Z\",\"isLink\":true,"
                        + "\"textAlign\":\"right\",\"displayType\":\"modified\",\"style\":{\"elements\":{\"link\":"
                        + "{\"color\":{\"text\":\"red\"}}}},\"metadata\":{\"bindings\":{\"datetime\":{\"source\":"
                        + "\"core/post-data\",\"args\":{\"field\":\"date\"}}}}} /-->"))
                .isEqualTo("<div class=\"has-text-align-right has-link-color wp-elements-1 wp-block-post-date\">"
                        + "<time datetime=\"2020-01-01T00:00:00Z\">January 1, 2020</time></div>");
    }
}
