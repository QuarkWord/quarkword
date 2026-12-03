package org.quarkword.blocksrender;

import java.util.Map;
import org.quarkword.lib.wpshortcode.ShortcodeHandler;

/**
 * A bean whose shortcodes join the content chain's registry, WordPress's {@code add_shortcode}: the map's keys are
 * the tag names, its values the handlers. The registry is built once when the application starts: WordPress's own
 * names first ({@code wp_caption}, {@code caption}, {@code gallery}, {@code playlist}, {@code audio}, {@code video},
 * {@code embed}), then the providers in registration order, the order {@code Filters.ordered} gives the beans (higher
 * {@code @Priority} first, none counting as 0, equal priorities by fully qualified class name). As
 * {@code add_shortcode} does, a later registration of a name replaces the earlier handler: a provider naming a core
 * tag replaces WordPress's handler (a plugin's own {@code [gallery]}, say), and of two providers naming the same tag
 * the later one, the one with the lower {@code @Priority}, wins. The name keeps its place in the registry.
 */
public interface ShortcodeProvider {

    Map<String, ShortcodeHandler> shortcodes();
}
