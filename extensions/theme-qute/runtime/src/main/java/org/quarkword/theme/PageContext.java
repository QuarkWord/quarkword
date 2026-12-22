package org.quarkword.theme;

import org.quarkword.front.FrontRenderer;
import org.quarkword.front.FrontRequest;
import org.quarkword.front.Viewer;

/**
 * One front-end page being printed: the request as the front end resolved it, its viewer, the shown post's password
 * state, the template the theme settled on, the site's active theme and the site's URL for the request.
 *
 * @param request the resolved request
 * @param viewer who looks at the page
 * @param password the shown post's password state
 * @param template the template WordPress's template loader settled on
 * @param theme the site's active theme
 * @param siteUrl the site's URL for the request ({@code LinkBuilder.siteUrl()})
 */
public record PageContext(
        FrontRequest request,
        Viewer viewer,
        FrontRenderer.PasswordState password,
        ResolvedTemplate template,
        ActiveThemeView theme,
        String siteUrl) {

    /** Whether the block canvas prints the page: a block template, or the canvas with no template. */
    public boolean canvas() {
        return template instanceof ResolvedTemplate.Block || template instanceof ResolvedTemplate.Canvas;
    }

    /** Whether the active theme is a block theme, WordPress's {@code wp_is_block_theme()}. */
    public boolean blockTheme() {
        return theme.active().blockTheme();
    }
}
