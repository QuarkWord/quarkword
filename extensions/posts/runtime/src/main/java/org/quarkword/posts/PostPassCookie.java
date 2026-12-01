package org.quarkword.posts;

import java.util.List;

/**
 * WordPress's post-password cookie as a request carries it: whether the {@code wp-postpass_} cookie of the current
 * site in a request's {@code Cookie} headers holds the hash of a post's password, as WordPress's
 * {@code post_password_required} reads it. The module that sets the cookie (the front module) serves this; without a
 * bean no cookie unlocks a post. Cookie values never reach a log or an exception.
 */
public interface PostPassCookie {

    /** Whether {@code post} needs no password, or the cookie in {@code cookieHeaders} holds the hash of its password. */
    boolean unlocks(PostSnapshot post, List<String> cookieHeaders);
}
