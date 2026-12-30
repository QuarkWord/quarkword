package org.quarkword.restwp.runtime.wpv2;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.quarkword.posts.PostPermissions;
import org.quarkword.posts.PostTypes;
import org.quarkword.restwp.PermissionResult;
import org.quarkword.restwp.RestError;
import org.quarkword.restwp.RestRequest;

/**
 * The read check WordPress's template, template part and global styles routes share: a caller who may edit posts
 * ({@code edit_posts}), or who has the {@code edit_posts} capability of some post type shown in REST, may read them;
 * anyone else is refused with the route's own code and message, 401 when nobody is logged in and 403 otherwise.
 */
@ApplicationScoped
class TemplatePermissions {

    @Inject
    PostTypes types;

    @Inject
    PostPermissions permissions;

    /** Whether the caller may read: allowed, or refused with {@code code} and {@code message}. */
    PermissionResult mayRead(RestRequest request, String code, String message) {
        return EditorAccess.canEditAnyType(request, types, permissions)
                ? PermissionResult.allowed()
                : PermissionResult.denied(RestError.of(code, message, request.authCode()));
    }
}
