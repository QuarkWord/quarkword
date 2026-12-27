package org.quarkword.globalstyles.deployment;

import com.fasterxml.jackson.databind.JsonNode;
import io.quarkus.arc.Arc;
import java.util.Optional;
import java.util.concurrent.Callable;
import org.quarkword.blocksrender.GlobalSettings;
import org.quarkword.core.PostId;
import org.quarkword.core.SiteId;
import org.quarkword.globalstyles.FrontStyles;
import org.quarkword.globalstyles.GlobalStyles;
import org.quarkword.globalstyles.PageGlobalStyles;
import org.quarkword.globalstyles.ResolvedStyles;
import org.quarkword.globalstyles.ThemeSourceFiles;
import org.quarkword.globalstyles.runtime.GlobalStylesResolver;
import org.quarkword.globalstyles.runtime.SiteResolution;
import org.quarkword.globalstyles.runtime.UserStylesPosts;
import org.quarkword.posts.PostChanges;
import org.quarkword.posts.Posts;

/**
 * Reads of a site's resolved global styles and page global styles as a visitor, and the same resolution made past the
 * cache.
 */
public final class Styles {

    private Styles() {}

    public static <T> T bean(Class<T> type) {
        return Arc.container().instance(type).get();
    }

    /** A flagged user content setting the text colour. */
    public static String content(String color) {
        return "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"styles\":{\"color\":{\"text\":\"" + color
                + "\"}}}";
    }

    /**
     * A flagged user content adding one palette colour of the user's, keyed by its origin as the editor writes it (a
     * save by a user without {@code unfiltered_html}, the system included, keeps it; a flat list it would drop).
     */
    public static String palette(String slug, String color) {
        return "{\"version\":3,\"isGlobalStylesUserThemeJSON\":true,\"settings\":{\"color\":{\"palette\":"
                + "{\"custom\":[{\"slug\":\"" + slug + "\",\"color\":\"" + color + "\",\"name\":\"" + slug
                + "\"}]}}}}";
    }

    /** The site's resolved styles, as a visitor's request reads them. */
    public static ResolvedStyles current(SiteId site) throws Exception {
        return Identities.onSite(
                site, Identities.anonymous(), () -> bean(GlobalStyles.class).current());
    }

    /** The site's front styles for pages of {@code siteUrl}, as a visitor's page reads them. */
    public static FrontStyles front(SiteId site, String siteUrl) throws Exception {
        return Identities.onSite(
                site, Identities.anonymous(), () -> bean(PageGlobalStyles.class).front(siteUrl));
    }

    /** The site's global settings as the block supports read them. */
    public static JsonNode settings(SiteId site) throws Exception {
        return Identities.onSite(
                site, Identities.anonymous(), () -> bean(GlobalSettings.class).settings());
    }

    /** The user styles' text colour of the site's resolved styles; empty text when it sets none. */
    public static String color(SiteId site) throws Exception {
        return current(site).merged().rawData().at("/styles/color/text").asText();
    }

    /** The site's resolution made now, past the cache, with the guard as given. */
    public static SiteResolution fresh(SiteId site, boolean guard) throws Exception {
        return Identities.onSite(site, Identities.anonymous(), () -> {
            ThemeSourceFiles sources = bean(ThemeSourceFiles.class);
            String stylesheet = sources.activeStylesheet();
            Optional<String> compatible = sources.installed().getOrDefault(stylesheet, Optional.empty());
            return SiteResolution.of(
                    bean(GlobalStylesResolver.class).bundle(stylesheet),
                    bean(UserStylesPosts.class).find(stylesheet, compatible),
                    guard);
        });
    }

    /** Runs {@code work} as the system, bound to {@code site}. */
    public static <T> T asSystem(SiteId site, Callable<T> work) throws Exception {
        return Identities.onSite(site, Identities.system(), work);
    }

    /** Updates the post through the posts service, as the system. */
    public static void update(SiteId site, PostId post, PostChanges changes) throws Exception {
        asSystem(site, () -> bean(Posts.class).update(post, changes));
    }
}
