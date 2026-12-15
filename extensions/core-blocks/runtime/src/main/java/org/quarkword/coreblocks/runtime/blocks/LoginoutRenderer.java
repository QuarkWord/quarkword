package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.quarkus.security.identity.CurrentIdentityAssociation;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.MainQueryView;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.core.RenderContext;
import org.quarkword.lib.phpurl.PhpUrls;
import org.quarkword.lib.wpkses.Kses;

/**
 * {@code core/loginout}, as WordPress's render callback writes it:
 * {@code <div wrapper><a href="…">Log in</a></div>} for a visitor and {@code Log out} for a logged-in user.
 *
 * <ul>
 *   <li>The wrapper's extra class is {@code logged-in} or {@code logged-out}, then {@code has-login-form} for a
 *       visitor when {@code displayLoginAsForm} is not empty as PHP reads it ({@code "false"} is not).
 *   <li>The address the link returns to is the current URL, as WordPress builds it from the request: {@code https://}
 *       on a secure request, else {@code http://}, then the host the request named and its path and query as
 *       received, both slashed as {@code wp_magic_quotes} leaves them. It is left out when {@code redirectToCurrent}
 *       is empty as PHP reads it ({@code false}, {@code 0} and {@code "0"}; the schema keeps only those and
 *       {@code true}, {@code 1}, {@code "1"}, {@code "true"} and {@code "false"} in any case).
 *   <li>A visitor's link is {@code wp_login_url} with {@code ?redirect_to=} and the url-encoded address; a user's is
 *       {@link MainQueryView#logoutUrl}, which carries no {@code _wpnonce}. Both go through {@code esc_url}.
 *   <li>{@code displayLoginAsForm} never prints WordPress's password form: QuarkWord signs users in through its
 *       identity provider, so the visitor gets the log-in link (the class stays, as WordPress writes it).
 * </ul>
 *
 * The output depends on who is looking, so a page holding the block must not be cached across sessions.
 */
@ApplicationScoped
public class LoginoutRenderer implements BlockRenderer {

    static final String NAME = "core/loginout";

    private final BlockRenders renders;
    private final BlockWrapper wrapper;
    private final MainQueryView view;
    private final Instance<CurrentIdentityAssociation> identities;
    private final Kses kses = Kses.wordPress();

    @Inject
    public LoginoutRenderer(
            BlockRenders renders,
            BlockWrapper wrapper,
            MainQueryView view,
            Instance<CurrentIdentityAssociation> identities) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
        this.view = Objects.requireNonNull(view, "view");
        this.identities = Objects.requireNonNull(identities, "identities");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public String render(BlockRenderContext context) {
        ObjectNode attributes = context.attributes();
        boolean loggedIn = Viewers.loggedIn(identities);
        String redirect = PhpValues.truthy(attributes.get("redirectToCurrent")) ? currentUrl() : "";
        String classes;
        String link;
        if (loggedIn) {
            classes = "logged-in";
            link = "<a href=\"" + kses.escUrl(view.logoutUrl(redirect)) + "\">Log out</a>";
        } else {
            classes =
                    PhpValues.truthy(attributes.get("displayLoginAsForm")) ? "logged-out has-login-form" : "logged-out";
            link = "<a href=\"" + kses.escUrl(loginUrl(view.loginUrl(), redirect)) + "\">Log in</a>";
        }
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("class", classes);
        return "<div " + wrapper.attributes(extra) + ">" + link + "</div>";
    }

    /**
     * The current URL as WordPress's block builds it: the scheme of the request, its host ({@code HTTP_HOST}) and its
     * path and query ({@code REQUEST_URI}), the host and the path slashed as {@code wp_magic_quotes} leaves them.
     */
    private String currentUrl() {
        RenderContext request = renders.scope().renderContext();
        String host = request.requestHost().orElse("");
        return (request.secure() ? "https://" : "http://")
                + org.quarkword.core.runtime.PhpValues.addslashes(host)
                + view.requestUri();
    }

    /**
     * {@code wp_login_url(redirect)}: {@code login} with {@code redirect_to} and the url-encoded UTF-8 bytes of
     * {@code redirect} added, unless {@code redirect} is empty as PHP reads it. Not escaped for HTML.
     */
    static String loginUrl(String login, String redirect) {
        if (redirect.isEmpty() || redirect.equals("0")) {
            return login;
        }
        return login + (login.indexOf('?') < 0 ? "?" : "&") + "redirect_to="
                + PhpUrls.urlencode(PhpUrls.bytes(redirect));
    }
}
