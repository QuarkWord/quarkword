package org.quarkword.blocksrender;

import java.util.Map;
import org.quarkword.lib.wpshortcode.ShortcodeHandler;

/**
 * A bean whose shortcodes join the content chain's registry, WordPress's {@code add_shortcode}: the map's keys are
 * the tag names, its values the handlers. The registry is built once when the application starts; a name WordPress
 * registers itself ({@code caption}, {@code wp_caption}, {@code gallery}, {@code playlist}, {@code audio},
 * {@code video}, {@code embed}) keeps WordPress's handler and the provider's is logged and dropped. Two providers
 * naming the same tag: the first in bean order wins, logged.
 */
public interface ShortcodeProvider {

    Map<String, ShortcodeHandler> shortcodes();
}
