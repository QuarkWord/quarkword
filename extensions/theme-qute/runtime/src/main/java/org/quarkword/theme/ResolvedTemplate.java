package org.quarkword.theme;

/**
 * The template WordPress's template loader settles on for a request: a block template, a Qute template of the theme
 * or its parent, the block canvas with no template, or nothing at all. {@link #type()} is the winning getter's type
 * ({@code single}, {@code attachment}, {@code index}, ...), the last one consulted when nothing was found.
 */
public sealed interface ResolvedTemplate {

    /** The type of the getter that settled it ({@code attachment} included), else {@code index}. */
    String type();

    /**
     * A block template, rendered through the block canvas.
     *
     * @param type the winning getter's type
     * @param template the block template found
     * @param content what the canvas renders: the template's content; for a visitor who is not logged in and an empty
     *     template (its content {@code ""} or {@code "0"}) that has a theme file, that file's text as stored, without
     *     the block-hooks pass
     * @param emptyAlert whether the template is empty and the viewer is logged in, so WordPress's empty-template alert
     *     takes the place of the content
     */
    record Block(String type, BlockTemplate template, String content, boolean emptyAlert) implements ResolvedTemplate {}

    /**
     * A Qute template: {@code qute/<name>.html} of the active theme, or of its parent.
     *
     * @param type the winning getter's type
     * @param theme the theme the file belongs to
     * @param file the file
     * @param name the template's name: the candidate without {@code .php} ({@code single},
     *     {@code page-templates/full})
     */
    record Qute(String type, InstalledTheme theme, ThemeFile file, String name) implements ResolvedTemplate {}

    /**
     * The {@code index} getter found nothing on a theme that supports block templates: the block canvas renders with
     * no template.
     */
    record Canvas(String type) implements ResolvedTemplate {}

    /** Nothing was found on a theme without block-templates support: WordPress includes no file. */
    record None(String type) implements ResolvedTemplate {}
}
