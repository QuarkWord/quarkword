package org.quarkword.blocksrender.runtime;

import io.quarkus.arc.All;
import io.quarkus.arc.ClientProxy;
import io.quarkus.arc.InstanceHandle;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jboss.logging.Logger;
import org.quarkword.blocksrender.ShortcodeProvider;
import org.quarkword.core.Filters;
import org.quarkword.lib.wpformatting.Texturize;
import org.quarkword.lib.wpshortcode.Shortcode;
import org.quarkword.lib.wpshortcode.ShortcodeContext;
import org.quarkword.lib.wpshortcode.ShortcodeHandler;
import org.quarkword.lib.wpshortcode.ShortcodeRegistry;
import org.quarkword.lib.wpshortcode.Shortcodes;

/**
 * The shortcode registry of the content chain, WordPress's {@code $shortcode_tags}: the names WordPress registers
 * itself, in its order, then every {@link ShortcodeProvider}'s shortcodes in registration order ({@link
 * Filters#ordered}: higher {@code @Priority} first, equal priorities by class name). As with {@code add_shortcode}, a
 * later registration of a name replaces the earlier handler, a core one included, and the name keeps its place in
 * the registry; a new name is added at the end. The registry decides which
 * bracketed names {@code wptexturize} leaves alone, which lone shortcodes {@code shortcode_unautop} unwraps and what
 * {@code do_shortcode} expands. {@code caption} and {@code wp_caption} render through {@link CaptionShortcode},
 * {@code gallery} through {@link GalleryShortcode} (with this registry's {@code wptexturize} for its captions);
 * {@code audio} and {@code video} through their {@link PlayerShortcode} beans, which exist only with the media
 * module (without it the names keep their text); {@code embed} renders as nothing here, as WordPress's priority-11
 * callback does; {@code playlist} is a registered name that keeps its text.
 */
@ApplicationScoped
public class CoreShortcodes {

    private static final Logger LOG = Logger.getLogger(CoreShortcodes.class);

    /** The names WordPress 7.1.3 registers, in registration order. */
    static final List<String> CORE_NAMES =
            List.of("wp_caption", "caption", "gallery", "playlist", "audio", "video", "embed");

    private final ShortcodeRegistry registry;
    private final Shortcodes shortcodes;
    private final Texturize texturize;

    /**
     * The registry over the given providers, in registration order (a later provider's handler replaces an earlier
     * one of the same name), and WordPress's caption and gallery shortcodes, without the media players.
     */
    public CoreShortcodes(List<ShortcodeProvider> providers, CaptionShortcode caption, GalleryShortcode gallery) {
        this(providers, caption, gallery, List.of());
    }

    /**
     * The registry over every {@link ShortcodeProvider} bean in the container, registered in {@link Filters#ordered}
     * order, WordPress's caption and gallery shortcodes and the player shortcodes present (none without the media
     * module).
     */
    @Inject
    public CoreShortcodes(
            CaptionShortcode caption,
            GalleryShortcode gallery,
            @All List<PlayerShortcode> players,
            @All List<InstanceHandle<ShortcodeProvider>> providers) {
        this(Filters.ordered(Objects.requireNonNull(providers, "providers")), caption, gallery, players);
    }

    /**
     * The registry over the given providers, in registration order (a later provider's handler replaces an earlier
     * one of the same name, a core one included), WordPress's caption and gallery shortcodes and the given player
     * shortcodes.
     */
    public CoreShortcodes(
            List<ShortcodeProvider> providers,
            CaptionShortcode caption,
            GalleryShortcode gallery,
            List<PlayerShortcode> players) {
        Objects.requireNonNull(providers, "providers");
        Objects.requireNonNull(caption, "caption");
        Objects.requireNonNull(gallery, "gallery");
        Objects.requireNonNull(players, "players");
        Map<String, PlayerShortcode> byName = new LinkedHashMap<>();
        players.forEach(player -> byName.put(player.name(), player));
        Map<String, ShortcodeHandler> handlers = new LinkedHashMap<>();
        for (String name : CORE_NAMES) {
            PlayerShortcode player = byName.get(name);
            ShortcodeHandler handler = switch (name) {
                case "wp_caption", "caption" -> caption::render;
                case "gallery" -> (shortcode, context) -> gallery.render(shortcode, texturize());
                case "embed" -> CoreShortcodes::nothing;
                default ->
                    player != null ? (shortcode, context) -> player.render(shortcode) : CoreShortcodes::asWritten;
            };
            handlers.put(name, handler);
        }
        for (ShortcodeProvider provider : providers) {
            provider.shortcodes().forEach((name, handler) -> {
                Objects.requireNonNull(name, "shortcode name");
                Objects.requireNonNull(handler, "shortcode handler");
                if (handlers.containsKey(name)) {
                    LOG.debugf(
                            "the shortcode [%s] of %s replaces the earlier registration",
                            name, ClientProxy.unwrap(provider).getClass().getName());
                }
                handlers.put(name, handler);
            });
        }
        ShortcodeRegistry.Builder builder = ShortcodeRegistry.builder();
        handlers.forEach(builder::add);
        this.registry = builder.build();
        this.shortcodes = Shortcodes.builder(registry).build();
        this.texturize =
                Texturize.builder().registeredShortcodes(registry.names()).build();
    }

    /** The chain's {@code wptexturize} over this registry, for the gallery's captions. */
    private Texturize texturize() {
        return texturize;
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
