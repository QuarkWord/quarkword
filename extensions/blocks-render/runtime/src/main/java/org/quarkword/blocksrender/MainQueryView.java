package org.quarkword.blocksrender;

import java.util.Objects;
import java.util.Optional;
import org.quarkword.core.PostId;
import org.quarkword.lib.phpurl.PhpUrls;

/**
 * The request's main query and the request facts WordPress's blocks read beside it, as the module that answers the
 * request knows them. The front end answers it for its pages. Elsewhere (a REST render, a job) the default answer
 * holds: no main query, as WordPress's REST requests have none, so a block that inherits the main query renders
 * nothing there. Renderers read it through {@link RenderScope#mainQuery()} and the shared chains.
 */
public interface MainQueryView {

    /** The request's main query; empty in REST renders and outside a front-end page. */
    Optional<MainQuery> mainQuery();

    /**
     * {@code get_pagenum_link(page)}: page {@code page} of the listing at the request's own address (a REST request's
     * too), escaped for HTML as WordPress's default is.
     */
    String pagenumLink(long page);

    /**
     * {@code $_SERVER['REQUEST_URI']} as WordPress's blocks read it: the request's path and query as received, slashed
     * as {@code wp_magic_quotes} leaves it. By default the main query's ({@link MainQuery#requestUri()}), else
     * {@code ""}; the default bean answers a REST request's own (a custom query's pagination links are made on it, as
     * WordPress makes them on the REST request's address).
     */
    default String requestUri() {
        return mainQuery().map(MainQuery::requestUri).orElse("");
    }

    /**
     * {@code wp_login_url()} as the password form and the login/out block use it: https when the admin is forced to
     * it.
     */
    String loginUrl();

    /**
     * {@code wp_logout_url(redirect)} as the login/out block uses it, without WordPress's {@code _wpnonce} argument:
     * {@link #loginUrl()} followed by {@code ?action=logout}, then, unless {@code redirect} is {@code ""} or
     * {@code "0"}, {@code &redirect_to=} and {@code redirect} as PHP's {@code urlencode} writes its UTF-8 bytes. The
     * address is not escaped for HTML ({@code &}, not WordPress's {@code &amp;}); the caller escapes it.
     */
    String logoutUrl(String redirect);

    /**
     * The {@link #logoutUrl} every view builds on its own {@code wp_login_url()} {@code loginUrl}:
     * {@code ?action=logout}, then {@code &redirect_to=} and the url-encoded UTF-8 bytes of {@code redirect} unless it
     * is {@code ""} or {@code "0"}.
     */
    static String logoutUrlOn(String loginUrl, String redirect) {
        Objects.requireNonNull(loginUrl, "loginUrl");
        Objects.requireNonNull(redirect, "redirect");
        String logout = loginUrl + "?action=logout";
        if (redirect.isEmpty() || redirect.equals("0")) {
            return logout;
        }
        return logout + "&redirect_to=" + PhpUrls.urlencode(PhpUrls.bytes(redirect));
    }

    /**
     * Whether the request came back from a wrong password for {@code post}: the visitor's post-password cookie is set
     * and the request's referrer is the post's permalink, so the form shows WordPress's invalid-password notice.
     */
    boolean passwordFormInvalid(PostId post);
}
