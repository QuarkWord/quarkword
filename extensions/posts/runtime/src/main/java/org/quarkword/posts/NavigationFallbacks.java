package org.quarkword.posts;

import java.util.Optional;
import org.quarkword.core.UserId;

/**
 * The navigation menu WordPress falls back to when a navigation names none: the newest published {@code wp_navigation}
 * of the current site, which the navigation block renders, the block editor's fallback route answers and, when there is
 * none, creates.
 *
 * <p>WordPress creates its "Navigation" menu the first time a navigation without a menu renders, during the page view,
 * even for a visitor. QuarkWord never writes during a page view: the menu is created only by {@link #ensure}, which the
 * REST fallback route calls for a caller who may create menus and the import calls when it ends.
 */
public interface NavigationFallbacks {

    /** The post type of navigation menus. */
    String TYPE = "wp_navigation";

    /** The title of the menu {@link #ensure} creates, as WordPress titles it. */
    String TITLE = "Navigation";

    /** The slug the created menu asks for; it is made unique as any post's is. */
    String SLUG = "navigation";

    /** The content of the created menu: a page list. */
    String CONTENT = "<!-- wp:page-list /-->";

    /**
     * The newest published {@code wp_navigation} of the current site: the latest by its date, then by the highest id
     * (WordPress orders by date alone, leaving a tie to its database). Published menus are read as anyone may read
     * them; drafts, pending, scheduled, private and trashed menus are never answered, whoever asks.
     */
    Optional<PostSnapshot> mostRecentPublished();

    /**
     * WordPress's fallback for a writer: the newest published menu ({@link #mostRecentPublished}), else a new published
     * {@code wp_navigation} titled {@value #TITLE}, slug {@value #SLUG} (made unique), content {@value #CONTENT},
     * authored by {@code author} (empty: no author, 0, as WordPress's page-view creation writes). The caller needs the
     * type's capabilities to create and publish menus, and to give them another author when {@code author} is not the
     * caller: refused before any lock or write, with Quarkus's {@code UnauthorizedException} for nobody and
     * {@code ForbiddenException} otherwise, without marking the caller's transaction for rollback.
     *
     * <p>Concurrent calls on one site create one menu: after the unlocked read finds none, the call takes the site's post
     * lock, reads again and creates only when it still finds none, so every caller answers the same menu. The second read
     * relies on the datasource's read-committed isolation, QuarkWord's default; a raised level could let a second menu
     * be created on MySQL.
     */
    PostSnapshot ensure(Optional<UserId> author);
}
