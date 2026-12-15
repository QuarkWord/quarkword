package org.quarkword.blocksrender.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.quarkword.blocksrender.MainQueryView;
import org.quarkword.core.PostId;

/**
 * The main-query view of a request no module answers (a REST render): no main query, {@code get_pagenum_link} built
 * from the request's own address (slashed as {@code wp_magic_quotes} leaves it), {@code wp_login_url()} in the
 * admin's scheme. Expected values are php runs of WordPress 7.1.3: a dynamic block rendered through the REST block
 * renderer with the request URI a browser sends, {@code get_pagenum_link} with no request URI at all, and with raw
 * quotes and a backslash in the request URI.
 */
class DefaultMainQueryViewTest {

    static final String HOME = "http://example.org";

    @Test
    void restRenderHasNoMainQuery() {
        DefaultMainQueryView view = new DefaultMainQueryView();
        assertThat(view.mainQuery()).isEmpty();
        assertThat(view.passwordFormInvalid(PostId.of(5))).isFalse();
    }

    @Test
    void pagenumLinkOfAPlainRestRouteKeepsTheRouteInTheQuery() {
        String uri = "/?rest_route=/wp/v2/block-renderer/qwt/p4&context=edit";
        assertThat(DefaultMainQueryView.pagenumLink(HOME, uri, "", 2))
                .isEqualTo("http://example.org/?rest_route=%2Fwp%2Fv2%2Fblock-renderer%2Fqwt%2Fp4&#038;context=edit"
                        + "&#038;paged=2");
        assertThat(DefaultMainQueryView.pagenumLink(HOME, uri, "", 1))
                .isEqualTo("http://example.org/?rest_route=%2Fwp%2Fv2%2Fblock-renderer%2Fqwt%2Fp4&#038;context=edit");
    }

    @Test
    void pagenumLinkOfAPrettyRestRouteAddsThePageToItsPath() {
        String uri = "/wp-json/wp/v2/block-renderer/qwt/p4?context=edit";
        assertThat(DefaultMainQueryView.pagenumLink(HOME, uri, "/%postname%/", 2))
                .isEqualTo("http://example.org/wp-json/wp/v2/block-renderer/qwt/p4/page/2/?context=edit");
        assertThat(DefaultMainQueryView.pagenumLink(HOME, uri, "/%postname%/", 1))
                .isEqualTo("http://example.org/wp-json/wp/v2/block-renderer/qwt/p4/?context=edit");
        String withAttributes = "/wp-json/wp/v2/block-renderer/qwt/p4?context=edit&attributes%5Ba%5D=1&post_id=5";
        assertThat(DefaultMainQueryView.pagenumLink(HOME, withAttributes, "/%postname%/", 2))
                .isEqualTo("http://example.org/wp-json/wp/v2/block-renderer/qwt/p4/page/2/?context=edit"
                        + "&#038;attributes%5Ba%5D=1&#038;post_id=5");
        assertThat(DefaultMainQueryView.pagenumLink(HOME, withAttributes, "/%postname%/", 1))
                .isEqualTo("http://example.org/wp-json/wp/v2/block-renderer/qwt/p4/?context=edit"
                        + "&#038;attributes%5Ba%5D=1&#038;post_id=5");
    }

    @Test
    void pagenumLinkOutsideAnHttpRequestStartsFromTheHome() {
        assertThat(DefaultMainQueryView.pagenumLink("http://wp.test", "", "", 1))
                .isEqualTo("http://wp.test/");
        assertThat(DefaultMainQueryView.pagenumLink("http://wp.test", "", "", 2))
                .isEqualTo("http://wp.test/?paged=2");
        assertThat(DefaultMainQueryView.pagenumLink("http://wp.test", "", "/%postname%/", 1))
                .isEqualTo("http://wp.test/");
        assertThat(DefaultMainQueryView.pagenumLink("http://wp.test", "", "/%postname%/", 2))
                .isEqualTo("http://wp.test/page/2/");
    }

    @Test
    void pagenumLinkReadsTheRequestUriSlashedAsWordPressDoes() {
        // raw quotes in the address: WordPress's REQUEST_URI holds them slashed, and the links carry %5C
        String plain = "/?y='z&w=\"v";
        assertThat(DefaultMainQueryView.pagenumLink("http://wp.test", plain, "", 1))
                .isEqualTo("http://wp.test/?y=%5C%27z&#038;w=%5C%22v");
        assertThat(DefaultMainQueryView.pagenumLink("http://wp.test", plain, "", 2))
                .isEqualTo("http://wp.test/?y=%5C%27z&#038;w=%5C%22v&#038;paged=2");
        String pretty = "/category/news/?y='z&w=\"v";
        assertThat(DefaultMainQueryView.pagenumLink("http://wp.test", pretty, "/%postname%/", 1))
                .isEqualTo("http://wp.test/category/news/?y=%5C%27z&#038;w=%5C%22v");
        assertThat(DefaultMainQueryView.pagenumLink("http://wp.test", pretty, "/%postname%/", 2))
                .isEqualTo("http://wp.test/category/news/page/2/?y=%5C%27z&#038;w=%5C%22v");
        String backslash = "/category/news/a\\b/?y=1";
        assertThat(DefaultMainQueryView.pagenumLink("http://wp.test", backslash, "/%postname%/", 2))
                .isEqualTo("http://wp.test/category/news/ab/page/2/?y=1");
        assertThat(DefaultMainQueryView.addslashes("a'b\"c\\d\u0000e")).isEqualTo("a\\'b\\\"c\\\\d\\0e");
    }

    @Test
    void loginUrlIsBesideTheAdminInItsScheme() {
        assertThat(DefaultMainQueryView.loginUrl("http://example.org/wp-admin/"))
                .isEqualTo("http://example.org/wp-login.php");
        assertThat(DefaultMainQueryView.loginUrl("https://example.org/sub/wp-admin/"))
                .isEqualTo("https://example.org/sub/wp-login.php");
    }

    @Test
    void logoutUrlIsWordPressAddressWithoutItsNonce() {
        // wp_logout_url(redirect) on WordPress 7.1.3, its _wpnonce argument and esc_html's &amp; left out
        String login = "http://example.org/wp-login.php";
        assertThat(MainQueryView.logoutUrlOn(login, "http://example.org/?p=5&x=%3Ca%3E"))
                .isEqualTo(login + "?action=logout&redirect_to=http%3A%2F%2Fexample.org%2F%3Fp%3D5%26x%3D%253Ca%253E");
        assertThat(MainQueryView.logoutUrlOn(login, "")).isEqualTo(login + "?action=logout");
        assertThat(MainQueryView.logoutUrlOn(login, "0")).isEqualTo(login + "?action=logout");
        assertThat(MainQueryView.logoutUrlOn(login, "http://example.org/a b?c=d e&f=~*"))
                .isEqualTo(login + "?action=logout&redirect_to=http%3A%2F%2Fexample.org%2Fa+b%3Fc%3Dd+e%26f%3D%7E%2A");
        assertThat(MainQueryView.logoutUrlOn(login, "http://example.org/\u00e9?a=1#f"))
                .isEqualTo(login + "?action=logout&redirect_to=http%3A%2F%2Fexample.org%2F%C3%A9%3Fa%3D1%23f");
    }
}
