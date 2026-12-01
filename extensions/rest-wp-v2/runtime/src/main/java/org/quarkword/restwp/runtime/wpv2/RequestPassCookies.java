package org.quarkword.restwp.runtime.wpv2;

import jakarta.enterprise.context.RequestScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteContext;
import org.quarkword.posts.PostPassCookie;
import org.quarkword.posts.PostPasswords;
import org.quarkword.posts.runtime.PostEntity;
import org.quarkword.posts.runtime.PostRepository;
import org.quarkword.restwp.RestRequest;

/**
 * Whether the request's {@code wp-postpass_} cookie holds a post's password, as WordPress's
 * {@code post_password_required} reads it: each post of the current site is looked up and checked once per request
 * (a post without a password needs none and is not unlocked here), whoever asks. Without the front module, which sets
 * the cookie, no cookie unlocks a post.
 */
@RequestScoped
class RequestPassCookies {

    @Inject
    SiteContext site;

    @Inject
    PostRepository rows;

    @Inject
    Instance<PostPassCookie> cookies;

    private final Map<String, Boolean> answers = new HashMap<>();

    /** Whether the request's cookie holds the password of the post {@code id} (false for a post without one). */
    boolean unlocks(PostId id, RestRequest request) {
        // keyed by site too: an embedded request may address another site
        String key = site.siteId().value() + ":" + id.value();
        Boolean known = answers.get(key);
        if (known != null) {
            return known;
        }
        boolean unlocked = check(id, request.headerValues("Cookie"));
        answers.put(key, unlocked);
        return unlocked;
    }

    private boolean check(PostId id, List<String> headers) {
        if (headers.isEmpty() || !cookies.isResolvable()) {
            return false;
        }
        return rows.findPost(site.siteId(), id)
                .map(PostEntity::toSnapshot)
                .filter(PostPasswords::required)
                .map(found -> cookies.get().unlocks(found, headers))
                .orElse(false);
    }
}
