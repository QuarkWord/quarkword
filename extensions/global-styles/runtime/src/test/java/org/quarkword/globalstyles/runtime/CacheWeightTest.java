package org.quarkword.globalstyles.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.quarkword.core.PostId;
import org.quarkword.lib.wpthemejson.UserContent;

/** How the per-site cache weighs its entries and bounds them by size and by number. */
class CacheWeightTest {

    private static final ThemeBundle BLOCK = ThemeBundleTest.bundle(ThemeBundleTest.own("qwgs-block"));

    private static Optional<SiteResolution.UserPost> post(String content) {
        return Optional.of(new SiteResolution.UserPost(PostId.of(7), content, Instant.parse("2026-01-01T00:00:00Z")));
    }

    @Test
    void theByteBoundAlsoKeepsTheNumberOfEntries() {
        int least = GlobalStylesResolver.leastWeight(64L * 1024 * 1024, 1000);
        assertThat(least).isEqualTo(67_109);
        long bound = GlobalStylesResolver.weightBound(64L * 1024 * 1024, 1000, least);
        // exactly max-sites entries of the least weight fit, and the byte bound is kept within max-sites characters
        assertThat(bound / least).isEqualTo(1000);
        assertThat(bound).isBetween(64L * 1024 * 1024, 64L * 1024 * 1024 + 1000);
        assertThat(GlobalStylesResolver.weightBound(1000, 4, GlobalStylesResolver.leastWeight(1000, 4)))
                .isEqualTo(1000);
        // nothing is kept when either bound is 0
        assertThat(GlobalStylesResolver.weightBound(0, 1000, GlobalStylesResolver.leastWeight(0, 1000)))
                .isZero();
        assertThat(GlobalStylesResolver.weightBound(1000, 0, GlobalStylesResolver.leastWeight(1000, 0)))
                .isZero();
    }

    @Test
    void anEntryWeighsWhatItHoldsOfItsOwn() {
        SiteResolution withoutUser = SiteResolution.of(BLOCK, Optional.empty(), true);
        SiteResolution seeded = SiteResolution.sharing(withoutUser, post(UserContent.SEEDED_CONTENT), true);
        int perCharacter = GlobalStylesResolver.HEAP_BYTES_PER_CHARACTER;
        assertThat(GlobalStylesResolver.weight(seeded, withoutUser, 1))
                .isEqualTo(perCharacter * UserContent.SEEDED_CONTENT.length());
        assertThat(GlobalStylesResolver.weight(seeded, withoutUser, 5000)).isEqualTo(5000);
        assertThat(GlobalStylesResolver.weight(withoutUser, withoutUser, 1)).isEqualTo(1);
        String content = "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"styles\":{\"color\":"
                + "{\"text\":\"#0d0d0d\"}}}";
        SiteResolution own = SiteResolution.sharing(withoutUser, post(content), true);
        assertThat(GlobalStylesResolver.weight(own, withoutUser, 1))
                .isEqualTo(perCharacter
                        * (content.length() + own.merged().rawData().toString().length()));
    }

    @Test
    void keptFrontStylesCountTowardTheWeight() {
        SiteResolution withoutUser = SiteResolution.of(BLOCK, Optional.empty(), true);
        String content = "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"styles\":{\"color\":"
                + "{\"text\":\"#0d0d0d\"}}}";
        SiteResolution own = SiteResolution.sharing(withoutUser, post(content), true);
        int base = GlobalStylesResolver.weight(own, withoutUser, 1);
        assertThat(GlobalStylesResolver.weight(own, withoutUser, 27_000, 1))
                .isEqualTo(base + 27_000 * GlobalStylesResolver.FRONT_HEAP_BYTES_PER_CHARACTER);
        // an entry sharing its theme's resolution counts its own front styles, past its least weight
        SiteResolution seeded = SiteResolution.sharing(withoutUser, post(UserContent.SEEDED_CONTENT), true);
        int least = GlobalStylesResolver.leastWeight(64L * 1024 * 1024, 1000);
        assertThat(GlobalStylesResolver.weight(seeded, withoutUser, 4 * 27_000, least))
                .isEqualTo(GlobalStylesResolver.HEAP_BYTES_PER_CHARACTER * UserContent.SEEDED_CONTENT.length()
                        + 4 * 27_000 * GlobalStylesResolver.FRONT_HEAP_BYTES_PER_CHARACTER);
        assertThat(GlobalStylesResolver.weight(seeded, withoutUser, 27_000, least))
                .isEqualTo(least);
        assertThat(GlobalStylesResolver.weight(0, Long.MAX_VALUE, 1)).isEqualTo(Integer.MAX_VALUE);
    }

    @Test
    void theWeightEstimatesTheHeapAnEntryKeeps() {
        // measured: a site of WordPress's current default theme with styles of its own kept about 551 KB of heap for
        // a merged document of 38,870 characters
        int least = GlobalStylesResolver.leastWeight(64L * 1024 * 1024, 1000);
        int weight = GlobalStylesResolver.weight(38_870, least);
        assertThat(weight).isBetween(530 * 1024, 570 * 1024);
        // so the default bounds keep about 120 such sites, and a pristine entry (its seeded post) under 1 KB
        long bound = GlobalStylesResolver.weightBound(64L * 1024 * 1024, 1000, least);
        assertThat(bound / weight).isBetween(115L, 125L);
        assertThat(GlobalStylesResolver.weight(UserContent.SEEDED_CONTENT.length(), 1))
                .isLessThan(1024);
    }
}
