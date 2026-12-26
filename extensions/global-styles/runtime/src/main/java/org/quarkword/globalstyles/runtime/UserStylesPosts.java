package org.quarkword.globalstyles.runtime;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.jboss.logging.Logger;
import org.quarkword.core.PostId;
import org.quarkword.core.theme.ThemeTermNames;
import org.quarkword.lib.phpurl.PhpUrls;
import org.quarkword.lib.wpthemejson.UserContent;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.posts.SeededPosts;
import org.quarkword.taxonomy.TermRef;
import org.quarkword.taxonomy.TermSnapshot;
import org.quarkword.taxonomy.Terms;
import org.quarkword.taxonomy.ThemeTermPosts;

/**
 * The user global styles post of a theme on the current site: found as WordPress's resolver finds it (by the
 * stylesheet's {@code wp_theme} term), then under the name the theme declares itself compatible with; and seeded as
 * WordPress creates it for a user who may save unfiltered HTML.
 */
@ApplicationScoped
public class UserStylesPosts {

    private static final Logger LOG = Logger.getLogger(UserStylesPosts.class);

    /** The post type of the user global styles. */
    public static final String TYPE = "wp_global_styles";

    /** The title WordPress gives the post it creates (never translated). */
    public static final String TITLE = "Custom Styles";

    /** The taxonomy whose term names the theme a post belongs to. */
    static final String TAXONOMY = "wp_theme";

    /** The longest term name the table holds: a longer stylesheet names no term, so its post could never be found. */
    private static final int NAME_LENGTH = 200;

    private final ThemeTermPosts themePosts;
    private final Posts posts;
    private final SeededPosts seeded;
    private final Terms terms;

    @Inject
    public UserStylesPosts(ThemeTermPosts themePosts, Posts posts, SeededPosts seeded, Terms terms) {
        this.themePosts = themePosts;
        this.posts = posts;
        this.seeded = seeded;
        this.terms = terms;
    }

    /**
     * The user post of {@code stylesheet}: the newest published global styles post under its own name, else under the
     * name it declares itself compatible with (in {@link ThemeTermNames} order), the lower id among equal dates; its
     * content as stored. Empty when there is none, without a resolved site, and when the post cannot be read.
     */
    @Transactional
    public Optional<SiteResolution.UserPost> find(String stylesheet, Optional<String> compatibleWith) {
        Objects.requireNonNull(stylesheet, "stylesheet");
        Objects.requireNonNull(compatibleWith, "compatibleWith");
        Optional<PostId> id = findId(stylesheet, compatibleWith);
        if (id.isEmpty()) {
            return Optional.empty();
        }
        try {
            return posts.find(id.get())
                    .filter(post -> post.type().equals(TYPE) && post.status().equals("publish"))
                    .map(post -> new SiteResolution.UserPost(post.id(), post.content(), post.modifiedAt()));
        } catch (RuntimeException e) {
            LOG.warnf(
                    "the user global styles post %d of %s could not be read: %s",
                    id.get().value(), stylesheet, e);
            return Optional.empty();
        }
    }

    /**
     * Seeds the user post of {@code stylesheet} on the current site unless its own name or the name it declares itself
     * compatible with has a published one: published, titled {@value #TITLE}, holding WordPress's seeded content byte
     * for byte, named as WordPress names it, without author, with comments and pings closed, and in the
     * {@code wp_theme} term named {@code stylesheet} (created when missing). The post and its term are written in the
     * caller's transaction under the site's post lock, so seeding twice, or on two threads at once, leaves one post.
     * Runs no capability check of its own: the term assignment needs the caller to be the system or a user who may
     * assign {@code wp_theme} terms. A name no term can hold (empty, longer than 200 characters, with a NUL or a lone
     * surrogate) seeds nothing; a name the term rules would store otherwise throws {@link IllegalStateException}, and
     * the caller's transaction rolls back. Returns the new post.
     */
    @Transactional
    public Optional<PostId> seed(String stylesheet, Optional<String> compatibleWith) {
        Objects.requireNonNull(stylesheet, "stylesheet");
        Objects.requireNonNull(compatibleWith, "compatibleWith");
        if (!nameable(stylesheet)) {
            LOG.debugf("no user global styles post seeded for the stylesheet %s: no term can name it", stylesheet);
            return Optional.empty();
        }
        PostChanges changes = PostChanges.builder()
                .type(TYPE)
                .status("publish")
                .title(TITLE)
                .content(UserContent.SEEDED_CONTENT)
                .slug("wp-global-styles-" + PhpUrls.urlencode(PhpUrls.bytes(stylesheet)))
                .author(0)
                .commentStatus("closed")
                .pingStatus("closed")
                .build();
        Optional<PostSnapshot> post =
                seeded.insertUnless(() -> findId(stylesheet, compatibleWith).isPresent(), changes);
        if (post.isEmpty()) {
            return Optional.empty();
        }
        terms.setPostTerms(post.get().id(), TAXONOMY, List.of(TermRef.name(stylesheet)), false);
        // a term stored under another name (one the term rules change) would leave a post no lookup finds, seeded
        // again on every start: the seeding is undone instead
        Optional<PostId> found = findId(stylesheet, compatibleWith);
        if (!found.equals(Optional.of(post.get().id()))) {
            List<String> names = terms.postTerms(post.get().id(), TAXONOMY).stream()
                    .map(TermSnapshot::name)
                    .toList();
            throw new IllegalStateException("the user global styles post seeded for the stylesheet " + stylesheet
                    + " is not found under its name (its terms: " + names + ", found: " + found
                    + "); nothing is seeded");
        }
        return Optional.of(post.get().id());
    }

    /**
     * Whether {@code post} is a pristine seeded post: a global styles post holding the seeded content, titled
     * {@value #TITLE}, whose modification date is its post date. Any update moves the modification date, so a post
     * edited since its seeding (or given a revision) is not pristine.
     */
    public boolean pristine(PostSnapshot post) {
        Objects.requireNonNull(post, "post");
        return post.type().equals(TYPE)
                && post.content().equals(UserContent.SEEDED_CONTENT)
                && post.title().equals(TITLE)
                && post.publishedAt()
                        .filter(date -> date.equals(post.modifiedAt()))
                        .isPresent();
    }

    /** The id of the user post of {@code stylesheet}, as {@link #find} finds it, without reading the post. */
    Optional<PostId> findId(String stylesheet, Optional<String> compatibleWith) {
        for (String name : ThemeTermNames.of(stylesheet, compatibleWith)) {
            Optional<PostId> found = themePosts.newestPublished(TYPE, name);
            if (found.isPresent()) {
                return found;
            }
        }
        return Optional.empty();
    }

    /** Whether a {@code wp_theme} term can be named {@code name} exactly, so a post under it can be found. */
    static boolean nameable(String name) {
        if (name.isEmpty() || name.length() > NAME_LENGTH || name.indexOf('\u0000') >= 0) {
            return false;
        }
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (Character.isLowSurrogate(c)) {
                return false;
            }
            if (Character.isHighSurrogate(c)) {
                if (i + 1 == name.length() || !Character.isLowSurrogate(name.charAt(i + 1))) {
                    return false;
                }
                i++;
            }
        }
        return true;
    }
}
