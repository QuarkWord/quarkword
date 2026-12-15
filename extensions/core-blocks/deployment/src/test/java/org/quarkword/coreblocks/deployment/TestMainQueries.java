package org.quarkword.coreblocks.deployment;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.RequestScoped;
import jakarta.enterprise.inject.Alternative;
import jakarta.inject.Inject;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.quarkword.blocksrender.MainQuery;
import org.quarkword.blocksrender.MainQueryView;
import org.quarkword.blocksrender.Queried;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteContext;
import org.quarkword.lib.phpurl.PagenumLinks;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.PostSnapshot;

/**
 * The request's main query as a test sets it: one per request, so two requests rendering at the same moment each see
 * their own. A test sets it at the start of the request's render, before anything reads the scope's current post or
 * main query. Without a query set, the view answers as the default one does in a REST render: no main query. The other
 * answers follow the default view's rules: {@code get_pagenum_link} from {@link #requestUri} (empty unless set),
 * {@code wp_login_url()} and the logout address from the admin root, and the invalid-password notice for the posts a
 * test names.
 */
@Alternative
@Priority(1)
@RequestScoped
public class TestMainQueries implements MainQueryView {

    @Inject
    LinkBuilder links;

    @Inject
    SiteContext site;

    private Optional<MainQuery> query = Optional.empty();

    private String requestUri = "";

    private final Set<PostId> invalid = new HashSet<>();

    /** A singular main query for {@code post}, as its own page shows it: its only post, queried and global. */
    public static MainQuery singular(PostSnapshot post) {
        return new MainQuery(
                List.of(post),
                1,
                0,
                0,
                0,
                Set.of("is_single", "is_singular"),
                Optional.of(new Queried.Post(post)),
                Map.of(),
                Optional.of(post),
                "/",
                Map.of());
    }

    /** Sets this request's main query. */
    public void set(MainQuery value) {
        query = Optional.of(Objects.requireNonNull(value, "value"));
    }

    /** Sets this request's address (its path and query as received), which {@code get_pagenum_link} reads. */
    public void requestUri(String value) {
        requestUri = Objects.requireNonNull(value, "value");
    }

    /** Makes this request one that came back from a wrong password for {@code post}. */
    public void invalidPassword(PostId post) {
        invalid.add(Objects.requireNonNull(post, "post"));
    }

    @Override
    public Optional<MainQuery> mainQuery() {
        return query;
    }

    @Override
    public String pagenumLink(long page) {
        return PagenumLinks.link(
                links.home(), requestUri, site.options().string("permalink_structure", ""), page, true);
    }

    @Override
    public String loginUrl() {
        String admin = links.admin("");
        String root = admin.endsWith("/wp-admin/") ? admin.substring(0, admin.length() - "wp-admin/".length()) : admin;
        return (root.endsWith("/") ? root : root + "/") + "wp-login.php";
    }

    @Override
    public String logoutUrl(String redirect) {
        return MainQueryView.logoutUrlOn(loginUrl(), redirect);
    }

    @Override
    public boolean passwordFormInvalid(PostId post) {
        return invalid.contains(post);
    }
}
