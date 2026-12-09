package org.quarkword.multisite.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * Site names as stored: the title as WordPress's {@code blogname} filter stores it (values recorded with PHP 8.4 on
 * WordPress 7.1.3: {@code sanitize_option('blogname', ...)}), cut to the 255 characters of the column.
 */
class SiteNamesTest {

    @Test
    void theNameIsTheEscapedTitle() {
        assertThat(SiteNames.stored("<script>x</script>A & \"B\""))
                .isEqualTo("&lt;script&gt;x&lt;/script&gt;A &amp; &quot;B&quot;");
        assertThat(SiteNames.stored("Tom &amp; Jerry")).isEqualTo("Tom &amp; Jerry");
    }

    @Test
    void theCutNeverSplitsACharacterReference() {
        // WordPress stores 252 x and "&amp;" (257 characters); the column keeps 255, so the reference goes whole
        String title = "x".repeat(252) + "&";
        assertThat(SiteNames.stored(title)).isEqualTo("x".repeat(252));
        // a reference that fits is kept
        assertThat(SiteNames.stored("x".repeat(250) + "&")).isEqualTo("x".repeat(250) + "&amp;");
        // a cut that falls after a complete reference keeps it
        assertThat(SiteNames.stored("&" + "x".repeat(300))).isEqualTo("&amp;" + "x".repeat(250));
        // storing the name again changes nothing
        String name = SiteNames.stored(title);
        assertThat(SiteNames.stored(name)).isEqualTo(name);
    }
}
