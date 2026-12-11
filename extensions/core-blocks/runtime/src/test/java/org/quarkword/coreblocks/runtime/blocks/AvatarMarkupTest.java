package org.quarkword.coreblocks.runtime.blocks;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** The integer rules of WordPress's {@code get_avatar}, with the values PHP 8.4 gave for the same inputs. */
class AvatarMarkupTest {

    @Test
    void twiceTheSizeAsPhpMultipliesAndAbsintReadsBack() {
        assertThat(AvatarMarkup.twice(-5)).isEqualTo(-10);
        assertThat(AvatarMarkup.twice(4611686018427387903L)).isEqualTo(9223372036854775806L);
        // beyond the range the product is a float, read back modulo 2^64
        assertThat(AvatarMarkup.twice(5076964154930102272L)).isEqualTo(-8292815763849347072L);
        assertThat(AvatarMarkup.twice(Long.MAX_VALUE)).isZero();
        assertThat(AvatarMarkup.twice(4611686018427387904L)).isEqualTo(Long.MIN_VALUE);
        assertThat(AvatarMarkup.twice(-4611686018427387905L)).isEqualTo(Long.MIN_VALUE);
        assertThat(AvatarMarkup.twice(Long.MIN_VALUE)).isZero();
        // the product that is exactly the smallest integer stays one
        assertThat(AvatarMarkup.twice(-4611686018427387904L)).isEqualTo(Long.MIN_VALUE);
    }

    @Test
    void dimensionIsTheAbsoluteValueAndTheSmallestIntegerStays() {
        assertThat(AvatarMarkup.dimension(0)).isEqualTo(96);
        assertThat(AvatarMarkup.dimension(-5)).isEqualTo(5);
        assertThat(AvatarMarkup.dimension(Long.MAX_VALUE)).isEqualTo(Long.MAX_VALUE);
        assertThat(AvatarMarkup.dimension(Long.MIN_VALUE)).isEqualTo(Long.MIN_VALUE);
    }

    @Test
    void extraAttributesSetALoadingAttributeAsWordPressLooksForIt() {
        // the forms get_avatar took as already set, and those it did not
        assertThat(AvatarMarkup.sets("loading='eager'", "loading")).isTrue();
        assertThat(AvatarMarkup.sets("loading =1", "loading")).isTrue();
        assertThat(AvatarMarkup.sets("decoding=\"sync\"", "decoding")).isTrue();
        assertThat(AvatarMarkup.sets("fetchpriority=x", "fetchpriority")).isTrue();
        assertThat(AvatarMarkup.sets("data-x loading\t=y", "loading")).isTrue();
        // a hyphen is no word character, so this names the attribute too
        assertThat(AvatarMarkup.sets("data-loading=1", "loading")).isTrue();
        assertThat(AvatarMarkup.sets("xloading=1", "loading")).isFalse();
        assertThat(AvatarMarkup.sets("LOADING=1", "loading")).isFalse();
        assertThat(AvatarMarkup.sets("data-loading", "loading")).isFalse();
        assertThat(AvatarMarkup.sets("decoding", "decoding")).isFalse();
        assertThat(AvatarMarkup.sets(" style=\"border-color:loading;\"", "loading"))
                .isFalse();
        assertThat(AvatarMarkup.sets("", "loading")).isFalse();
    }
}
