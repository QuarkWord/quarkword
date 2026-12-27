package org.quarkword.globalstyles.runtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.quarkword.core.PostId;
import org.quarkword.lib.wpthemejson.Origin;
import org.quarkword.lib.wpthemejson.PhpArrays;
import org.quarkword.lib.wpthemejson.ThemeJson;
import org.quarkword.lib.wpthemejson.ThemeJsonEnvironment;
import org.quarkword.lib.wpthemejson.ThemeJsonOrigins;
import org.quarkword.lib.wpthemejson.UserContent;
import org.quarkword.lib.wpthemejson.UserDataLimits;
import org.quarkword.lib.wpthemejson.UserOriginGuard;

/**
 * One site's global styles: its theme's bundle and the user origin read from the site's global styles post. The
 * post's content is checked against the caps, read as WordPress reads it and, with the guard on, cleared of the values
 * that could inject CSS. Immutable; every tree it returns is a copy.
 */
public final class SiteResolution {

    /** The key whose truthy value marks a post's content as the user's global styles. */
    private static final String FLAG = "isGlobalStylesUserThemeJSON";

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    /**
     * The site's global styles post as the resolver reads it.
     *
     * @param id the post id
     * @param content the stored content, unfiltered
     * @param modified when the post last changed
     */
    public record UserPost(PostId id, String content, Instant modified) {

        public UserPost {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(content, "content");
            Objects.requireNonNull(modified, "modified");
        }
    }

    private final ThemeBundle bundle;
    private final Optional<UserPost> post;
    private final ThemeJson user;
    private final ThemeJson merged;
    private final JsonNode settings;
    private final JsonNode styles;
    private final List<String> warnings;

    private SiteResolution(
            ThemeBundle bundle, Optional<UserPost> post, ThemeJson user, ThemeJson merged, List<String> warnings) {
        this.bundle = bundle;
        this.post = post;
        this.user = user;
        this.merged = merged;
        this.settings = merged.settings();
        JsonNode raw = merged.rawData().get("styles");
        this.styles = raw == null ? NODES.objectNode() : raw;
        this.warnings = List.copyOf(warnings);
    }

    /** A resolution holding {@code shared}'s merged data, with its own post, user origin and warnings. */
    private SiteResolution(SiteResolution shared, Optional<UserPost> post, ThemeJson user, List<String> warnings) {
        this.bundle = shared.bundle;
        this.post = post;
        this.user = user;
        this.merged = shared.merged;
        this.settings = shared.settings;
        this.styles = shared.styles;
        this.warnings = List.copyOf(warnings);
    }

    /**
     * Resolves a site's global styles. Without a post the user origin is empty. With one, the caps of the bundle's
     * environment come first: a content past them is read as holding no data, and the reason joins the warnings;
     * else the content is read as WordPress's resolver reads it ({@link UserContent#read}), then, when {@code guard}
     * is set, the values that could inject CSS are dropped ({@link UserOriginGuard#apply}).
     */
    public static SiteResolution of(ThemeBundle bundle, Optional<UserPost> post, boolean guard) {
        Objects.requireNonNull(bundle, "bundle");
        return of(bundle, post, guard, null);
    }

    /**
     * Resolves a site's global styles on {@code withoutUser}'s bundle as {@link #of(ThemeBundle, Optional, boolean)}
     * does, and shares {@code withoutUser}'s merged data when the post's user origin reads as empty (no post, the
     * seeded post, an unflagged or rejected content, or one the guard empties): the result is the same, and sites
     * holding no styles of their own keep no copy of their theme's data. The post, the user origin and the warnings
     * stay the site's own. The user data are compared as PHP sees them ({@link PhpArrays#canonical}), so a number
     * decoded as another Java type (the seeded post's {@code version}) still counts as the same.
     *
     * @param withoutUser the resolution of the same bundle without a user post
     */
    public static SiteResolution sharing(SiteResolution withoutUser, Optional<UserPost> post, boolean guard) {
        Objects.requireNonNull(withoutUser, "withoutUser");
        if (withoutUser.post.isPresent()) {
            throw new IllegalArgumentException("a resolution without a user post is shared, not one with post "
                    + withoutUser.post.get().id().value());
        }
        return of(withoutUser.bundle, post, guard, withoutUser);
    }

    private static SiteResolution of(
            ThemeBundle bundle, Optional<UserPost> post, boolean guard, SiteResolution withoutUser) {
        Objects.requireNonNull(post, "post");
        ThemeJsonEnvironment environment = bundle.environment();
        Set<String> warnings = new LinkedHashSet<>();
        ThemeJson user;
        if (post.isEmpty()) {
            user = environment.create(NODES.objectNode(), Origin.CUSTOM);
        } else {
            user = read(environment, post.get(), warnings);
            if (guard) {
                ThemeJson guarded = UserOriginGuard.apply(user);
                if (!guarded.rawData().equals(user.rawData())) {
                    warnings.add("The user global styles post "
                            + post.get().id().value() + " holds values that could inject CSS; they are left out");
                }
                user = guarded;
            }
        }
        if (withoutUser != null
                && user.warnings().equals(withoutUser.user.warnings())
                && PhpArrays.canonical(user.rawData()).equals(PhpArrays.canonical(withoutUser.user.rawData()))) {
            // the same user data, as PHP sees it, merges into the same document
            warnings.addAll(withoutUser.merged.warnings());
            return new SiteResolution(withoutUser, post, user, new ArrayList<>(warnings));
        }
        ThemeJson merged = ThemeJsonOrigins.merged(bundle.core(), bundle.blocks(), bundle.theme(), user, Origin.CUSTOM);
        warnings.addAll(merged.warnings());
        return new SiteResolution(bundle, post, user, merged, new ArrayList<>(warnings));
    }

    private static ThemeJson read(ThemeJsonEnvironment environment, UserPost post, Set<String> warnings) {
        String content = post.content();
        PhpArrays.Decoded decoded = PhpArrays.decode(content);
        UserDataLimits limits = environment.limits();
        Optional<String> rejected = decoded.value().flatMap(limits::check);
        if (rejected.isPresent()) {
            warnings.add("The user global styles post " + post.id().value() + " is read as holding no data: "
                    + rejected.get());
            return environment.create(NODES.objectNode().put("version", 3), Origin.CUSTOM);
        }
        decoded.value()
                .filter(value -> value.isObject()
                        && !PhpArrays.isEmpty(value.path(FLAG))
                        && !PhpArrays.isSet(value.path("version")))
                .ifPresent(value -> warnings.add(ThemeBundle.noVersion(
                        "The user global styles post " + post.id().value())));
        UserContent.Read read = UserContent.read(environment, content);
        warnings.addAll(read.warnings());
        return read.data();
    }

    /** The theme's bundle this resolution is built on. */
    public ThemeBundle bundle() {
        return bundle;
    }

    /** The user post read, if the site has one. */
    public Optional<UserPost> userPost() {
        return post;
    }

    /** The custom origin, after the caps and the guard. */
    public ThemeJson user() {
        return user;
    }

    /** {@code get_merged_data()}: every origin merged. */
    public ThemeJson merged() {
        return merged;
    }

    /** {@code get_merged_data(upTo)}: the origins up to {@code upTo} merged. */
    public ThemeJson merged(Origin upTo) {
        Objects.requireNonNull(upTo, "upTo");
        return switch (upTo) {
            case CUSTOM -> merged;
            case THEME -> bundle.mergedUpToTheme();
            default -> ThemeJsonOrigins.merged(bundle.core(), bundle.blocks(), bundle.theme(), user, upTo);
        };
    }

    /** {@code wp_get_global_settings()}: the merged settings, a copy. */
    public JsonNode settings() {
        return settings.deepCopy();
    }

    /** {@code wp_get_global_styles()}: the merged raw styles (an empty object without any), a copy. */
    public JsonNode styles() {
        return styles.deepCopy();
    }

    /** The merged settings, not copied: for walking only, never to be changed or handed out. */
    JsonNode settingsTree() {
        return settings;
    }

    /** The merged raw styles, not copied: for walking only, never to be changed or handed out. */
    JsonNode stylesTree() {
        return styles;
    }

    /** The id of the user post read, if the site has one. */
    public Optional<PostId> userPostId() {
        return post.map(UserPost::id);
    }

    /**
     * What resolving raised: the user content's decode warning, the caps' reason, a line for flagged content without
     * {@code version}, a line when the guard left values out, and every warning of the merged data (the theme's among
     * them). Never the post's content.
     */
    public List<String> warnings() {
        return warnings;
    }
}
