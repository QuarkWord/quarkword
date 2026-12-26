package org.quarkword.globalstyles.runtime;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.TransactionPhase;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.jboss.logging.Logger;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.core.TermId;
import org.quarkword.globalstyles.ThemeSourceFiles;
import org.quarkword.persistence.SiteScope;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.posts.runtime.PostLocks;
import org.quarkword.security.SystemIdentity;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;
import org.quarkword.taxonomy.TermsAssigned;
import org.quarkword.taxonomy.ThemeTermPosts;
import org.quarkword.taxonomy.ThemeTermPosts.ThemeTermPost;

/**
 * Lets an arriving user global styles post (an import) apply: when a published global styles post that is not itself
 * a pristine seeded post gains the {@code wp_theme} term of an installed theme, or of the name an installed theme
 * declares itself compatible with, and that theme's own published posts other than the arriving one are exactly one
 * pristine seeded post, the seeded post is deleted for good. Each deletion runs as the system in a transaction of its
 * own, on a thread of its own, and checks everything again under the site's post lock first. A seeded post that was
 * edited, an arriving post that is itself pristine (a seeding) and a theme with more posts are left alone.
 */
@ApplicationScoped
public class SeededPostReplacement {

    private static final Logger LOG = Logger.getLogger(SeededPostReplacement.class);

    @Inject
    ThemeSourceFiles sources;

    @Inject
    UserStylesPosts userPosts;

    @Inject
    ThemeTermPosts themePosts;

    @Inject
    Posts posts;

    @Inject
    Terms terms;

    @Inject
    PostLocks locks;

    @Inject
    SiteScope scope;

    @Inject
    SystemIdentity system;

    /** A post's {@code wp_theme} terms were written: once committed, the terms it gained may replace a seeded post. */
    void termsAssigned(@Observes(during = TransactionPhase.AFTER_SUCCESS) TermsAssigned event) {
        if (!event.taxonomy().equals(UserStylesPosts.TAXONOMY)) {
            return;
        }
        List<TermId> gained = new ArrayList<>(event.after());
        gained.removeAll(event.before());
        if (gained.isEmpty()) {
            return;
        }
        SiteId site = event.site();
        PostId post = event.post();
        Detached.start(
                "quarkword-global-styles-replace",
                () -> replace(site, post, gained),
                () -> "the seeded global styles posts on site " + site.value() + " were not checked against post "
                        + post.value());
    }

    /**
     * Deletes the pristine seeded posts that {@code post}, having gained the {@code wp_theme} terms {@code gained},
     * replaces on {@code site}; returns the deleted posts. Run from code not bound to the site; a failure is logged and
     * never thrown.
     */
    public List<PostId> replace(SiteId site, PostId post, List<TermId> gained) {
        Objects.requireNonNull(site, "site");
        Objects.requireNonNull(post, "post");
        Objects.requireNonNull(gained, "gained");
        List<String> themes;
        try {
            themes = scope.call(site, () -> system.call(() -> replaced(post, gained)));
        } catch (Exception e) {
            LOG.warnf(
                    e,
                    "the seeded global styles posts on site %d were not checked against post %d",
                    site.value(),
                    post.value());
            return List.of();
        }
        List<PostId> deleted = new ArrayList<>();
        for (String stylesheet : themes) {
            try {
                scope.call(site, () -> system.call(() -> deleteSeeded(site, post, stylesheet)))
                        .ifPresent(deleted::add);
            } catch (Exception e) {
                LOG.warnf(
                        e,
                        "the seeded global styles post of %s on site %d was not replaced by post %d",
                        stylesheet,
                        site.value(),
                        post.value());
            }
        }
        return List.copyOf(deleted);
    }

    /**
     * The stylesheets whose seeded post {@code post} may replace: none unless it is a published global styles post
     * that is not pristine; else every installed theme whose stylesheet or declared compatible name is one of the
     * gained terms' names.
     */
    private List<String> replaced(PostId post, List<TermId> gained) {
        if (posts.find(post).filter(this::arriving).isEmpty()) {
            return List.of();
        }
        Set<String> names = new LinkedHashSet<>();
        for (TermId term : gained) {
            terms.find(term, UserStylesPosts.TAXONOMY).map(TermSnapshot::name).ifPresent(names::add);
        }
        List<String> themes = new ArrayList<>();
        for (Map.Entry<String, Optional<String>> theme : sources.installed().entrySet()) {
            if (names.contains(theme.getKey())
                    || theme.getValue().filter(names::contains).isPresent()) {
                themes.add(theme.getKey());
            }
        }
        return themes;
    }

    /**
     * Under the site's post lock: when {@code post} still arrives and the theme's published posts other than it are
     * exactly one pristine seeded post, that post is deleted for good.
     */
    private Optional<PostId> deleteSeeded(SiteId site, PostId post, String stylesheet) {
        locks.lock(site);
        if (posts.find(post).filter(this::arriving).isEmpty()) {
            return Optional.empty();
        }
        List<PostId> others = themePosts.templates(UserStylesPosts.TYPE, List.of(stylesheet)).stream()
                .map(ThemeTermPost::id)
                .filter(id -> !id.equals(post))
                .toList();
        if (others.size() != 1) {
            return Optional.empty();
        }
        PostId seeded = others.get(0);
        if (posts.find(seeded).filter(userPosts::pristine).isEmpty()) {
            return Optional.empty();
        }
        posts.delete(seeded, true);
        LOG.debugf(
                "site %d: the seeded global styles post %d of %s gave way to post %d",
                site.value(), seeded.value(), stylesheet, post.value());
        return Optional.of(seeded);
    }

    /** A published global styles post that is not itself a pristine seeded post. */
    private boolean arriving(PostSnapshot post) {
        return post.type().equals(UserStylesPosts.TYPE) && post.status().equals("publish") && !userPosts.pristine(post);
    }
}
