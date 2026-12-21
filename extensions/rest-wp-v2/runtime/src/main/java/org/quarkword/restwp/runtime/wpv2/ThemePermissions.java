package org.quarkword.restwp.runtime.wpv2;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.Optional;
import org.quarkword.posts.PostPermissions;
import org.quarkword.posts.PostTypes;
import org.quarkword.restwp.RestRequest;
import org.quarkword.security.Capabilities;

/**
 * Who may view the themes, as WordPress decides it: a caller who switches themes (or manages the network's) sees
 * every theme, and a caller who may edit posts of some type sees the current site's active theme.
 */
@ApplicationScoped
public class ThemePermissions {

    @Inject
    Capabilities capabilities;

    @Inject
    PostTypes types;

    @Inject
    PostPermissions permissions;

    /** Whether the caller may see every theme: {@code switch_themes} or {@code manage_network_themes}. */
    public boolean managesThemes(RestRequest request) {
        return capabilities.can(request.identity(), "switch_themes", Optional.empty())
                || capabilities.can(request.identity(), "manage_network_themes", Optional.empty());
    }

    /** Whether the caller may see the active theme: a theme manager, or anyone who may edit posts of some type. */
    public boolean mayViewActive(RestRequest request) {
        return managesThemes(request) || EditorAccess.canEditAnyType(request, types, permissions);
    }

    /** Whether the caller may export the active block theme: {@code export}. */
    public boolean mayExport(RestRequest request) {
        return capabilities.can(request.identity(), "export", Optional.empty());
    }
}
