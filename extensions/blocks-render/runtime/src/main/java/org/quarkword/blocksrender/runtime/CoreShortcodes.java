package org.quarkword.blocksrender.runtime;

import io.quarkus.arc.All;
import io.quarkus.arc.ClientProxy;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jboss.logging.Logger;
import org.quarkword.blocksrender.ShortcodeProvider;
import org.quarkword.lib.wpshortcode.Shortcode;
import org.quarkword.lib.wpshortcode.ShortcodeContext;
import org.quarkword.lib.wpshortcode.ShortcodeHandler;
import org.quarkword.lib.wpshortcode.ShortcodeRegistry;
import org.quarkword.lib.wpshortcode.Shortcodes;

/**
 * The shortcode registry of the content chain, WordPress's {@code $shortcode_tags}: the names WordPress registers
 * itself, in its order, then every {@link ShortcodeProvider}'s shortcodes in bean order. The registry decides which
 * bracketed names {@code wptexturize} leaves alone, which lone shortcodes {@code shortcode_unautop} unwraps and what
 * {@code do_shortcode} expands. {@code embed} renders as nothing here, as WordPress's priority-11 callback does; the
 * media shortcodes ({@code caption}, {@code wp_caption}, {@code gallery}, {@code playlist}, {@code audio},
 * {@code video}) are registered names that keep their text until their renderers land.
 */
@ApplicationScoped
public class CoreShortcodes {

    private static final Logger LOG = Logger.getLogger(CoreShortcodes.class);

    /** The names WordPress 7.1.3 registers, in registration order. */
    static final List<String> CORE_NAMES =
            List.of("wp_caption", "caption", "gallery", "playlist", "audio", "video", "embed");

    private final ShortcodeRegistry registry;
    private final Shortcodes shortcodes;

    /** The registry over the given providers (every {@link ShortcodeProvider} bean in the container). */
    @Inject
    public CoreShortcodes(@All List<ShortcodeProvider> providers) {
        Objects.requireNonNull(providers, "providers");
        Map<String, ShortcodeHandler> handlers = new LinkedHashMap<>();
        for (String name : CORE_NAMES) {
            handlers.put(name, "embed".equals(name) ? CoreShortcodes::nothing : CoreShortcodes::asWritten);
        }
        for (ShortcodeProvider provider : providers) {
            provider.shortcodes().forEach((name, handler) -> {
                Objects.requireNonNull(name, "shortcode name");
                Objects.requireNonNull(handler, "shortcode handler");
                if (handlers.containsKey(name)) {
                    LOG.warnf(
                            "the shortcode [%s] of %s is already registered; the earlier registration stands",
                            name, ClientProxy.unwrap(provider).getClass().getName());
                } else {
                    handlers.put(name, handler);
                }
            });
        }
        ShortcodeRegistry.Builder builder = ShortcodeRegistry.builder();
        handlers.forEach(builder::add);
        this.registry = builder.build();
        this.shortcodes = Shortcodes.builder(registry).build();
    }

    /** The registered names, WordPress's first. */
    public List<String> names() {
        return registry.names();
    }

    public ShortcodeRegistry registry() {
        return registry;
    }

    /** The processor over this registry: {@code do_shortcode}, {@code shortcode_unautop}, {@code strip_shortcodes}. */
    public Shortcodes shortcodes() {
        return shortcodes;
    }

    private static String nothing(Shortcode shortcode, ShortcodeContext context) {
        return "";
    }

    private static String asWritten(Shortcode shortcode, ShortcodeContext context) {
        return shortcode.match().whole();
    }
}
