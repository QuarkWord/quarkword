package org.quarkword.testing.wprenderparity;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What one side's render of one {@link RenderCase} produced, before normalisation.
 *
 * @param html the rendered markup; in the page mode, the whole page
 * @param styles the style handles queued during the render, in queue order
 * @param scripts the script handles queued during the render, in queue order
 * @param scriptModules the script module ids queued during the render, in queue order
 * @param interactivityState the interactivity state by store namespace ({@code {}} when none)
 * @param interactivityConfig the interactivity config by store namespace ({@code {}} when none)
 * @param supportCss the {@code block-supports} styles the render stored (layout, gallery gaps and the like), as the
 *     style engine prints them without prettifying ({@code ""} when none)
 * @param footer the markup the render added to the page's footer, each piece as printed (white space included): on
 *     WordPress's side the output of each {@code wp_footer} callback added during the render that printed something,
 *     in priority order; empty when none
 * @param renderedAtEpochSecond the second the render started on the WordPress side; the other side renders with its
 *     clock pinned to it
 * @param mainQuery the request's main query as {@code "<found_posts> <max_num_pages> <paged>"}, {@code paged} as an
 *     integer (0 when the request has none)
 * @param notices PHP warnings and notices and {@code _doing_it_wrong} messages of the request, in order
 * @param ids the id of every ref on this side: the fixtures', the post format terms the side made
 *     ({@code post-format-<slug>}) and the posts the case wrote
 * @param status the response status the side gave: in the page mode the status the request ended with, 200 for the
 *     modes that render markup
 */
public record RenderResult(
        String html,
        List<String> styles,
        List<String> scripts,
        List<String> scriptModules,
        JsonNode interactivityState,
        JsonNode interactivityConfig,
        String supportCss,
        List<String> footer,
        long renderedAtEpochSecond,
        String mainQuery,
        List<String> notices,
        Map<String, Long> ids,
        int status) {

    /** A result of a mode that renders markup: status 200. */
    public RenderResult(
            String html,
            List<String> styles,
            List<String> scripts,
            List<String> scriptModules,
            JsonNode interactivityState,
            JsonNode interactivityConfig,
            String supportCss,
            List<String> footer,
            long renderedAtEpochSecond,
            String mainQuery,
            List<String> notices,
            Map<String, Long> ids) {
        this(
                html,
                styles,
                scripts,
                scriptModules,
                interactivityState,
                interactivityConfig,
                supportCss,
                footer,
                renderedAtEpochSecond,
                mainQuery,
                notices,
                ids,
                200);
    }

    public RenderResult {
        styles = List.copyOf(styles);
        scripts = List.copyOf(scripts);
        scriptModules = List.copyOf(scriptModules);
        footer = List.copyOf(footer);
        notices = List.copyOf(notices);
        ids = Collections.unmodifiableMap(new LinkedHashMap<>(ids));
    }
}
