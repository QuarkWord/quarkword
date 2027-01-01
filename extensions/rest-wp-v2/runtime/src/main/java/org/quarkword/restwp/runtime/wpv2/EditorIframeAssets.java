package org.quarkword.restwp.runtime.wpv2;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.quarkword.core.theme.EditorThemeAssets;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.restwp.runtime.RestJson;

/**
 * What the block editor's canvas and block style registry get from the active theme: the settings'
 * {@code __unstableResolvedAssets} and the editor route's {@code blockStyles}, from the theme module's
 * {@link EditorThemeAssets} (core's default: none).
 *
 * <p>{@code __unstableResolvedAssets} is {@code {"styles": <the theme's elements>, "scripts": ""}}: the canvas elements
 * that depend on the theme, in WordPress's relative order ({@link EditorThemeAssets#iframeStyles}); WordPress's core
 * style sheets and its canvas script are not served here (the admin shell adds its own). {@code blockStyles} is the
 * list of WordPress's {@code wp.blocks.registerBlockStyle} calls, each {@code {"block": <name>, "style": <object>}},
 * in the registry's order, as data: the admin shell makes the calls itself.
 */
@ApplicationScoped
public class EditorIframeAssets {

    @Inject
    EditorThemeAssets themeAssets;

    @Inject
    LinkBuilder permalinks;

    /** The settings' {@code __unstableResolvedAssets} for the current site. */
    public ObjectNode resolvedAssets() {
        ObjectNode assets = RestJson.NODES.objectNode();
        assets.put("styles", themeAssets.iframeStyles(permalinks.siteUrl()));
        assets.put("scripts", "");
        return assets;
    }

    /** The route's {@code blockStyles}: one {@code {block, style}} object per registration, in the registry's order. */
    public ArrayNode blockStyles() {
        ArrayNode registrations = RestJson.NODES.arrayNode();
        for (EditorThemeAssets.BlockStyleRegistration registration : themeAssets.declaredBlockStyles()) {
            ObjectNode call = registrations.addObject();
            call.put("block", registration.block());
            call.set("style", registration.style().deepCopy());
        }
        return registrations;
    }
}
