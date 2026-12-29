package org.quarkword.theme.runtime.styles;

import io.quarkus.arc.All;
import io.quarkus.runtime.StartupEvent;
import io.quarkus.runtime.configuration.ConfigurationException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import org.jboss.logging.Logger;
import org.quarkword.blocksrender.AssetCollector;
import org.quarkword.blocksrender.BlockAssetHandles;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.StyleRegistry;
import org.quarkword.blocksrender.StyleSource;
import org.quarkword.blocksrender.StyleSource.RegisteredStyle;
import org.quarkword.blocksrender.StyleTags;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.theme.runtime.ThemeBlockStyles;
import org.quarkword.theme.runtime.ThemeConfig;

/**
 * Prints a style queue as WordPress's {@code wp_print_styles} prints it, and picks the stylesheets printed inline
 * ({@code wp_maybe_inline_styles}).
 *
 * <p>A handle's registration comes from the {@link StyleSource}s (WordPress's own handles first, then the active
 * theme's declared styles, as WordPress registers its own styles before a theme's {@code functions.php} runs); a handle
 * no source answers is registered without a file when the style registry knows it or the request gave it inline CSS.
 * Each handle prints once, after its dependencies:
 *
 * <ul>
 *   <li>an inlined stylesheet: {@code <style id="{handle}-inline-css">}, its text, the handle's inline CSS, and a
 *       {@code sourceURL} comment naming its {@code src} (or {@code {handle}-inline-css} when the handle has inline
 *       CSS of its own);
 *   <li>a stylesheet that stays a file: {@code <link rel='stylesheet' id='{handle}-css' href='{src}?ver={ver}'
 *       media='{media}' />}, its inline CSS after it;
 *   <li>a handle without a file: its inline CSS only.
 * </ul>
 *
 * A handle that is not registered prints nothing, and neither does a handle depending on one. A dependency cycle, which
 * stops WordPress (PHP runs out of memory), is cut where it closes: each handle of it prints once.
 */
@ApplicationScoped
public class StylePrinter {

    /** The configuration key of the inline budget. */
    public static final String LIMIT_KEY = "quarkword.theme.inline-styles-limit";

    private static final Logger LOG = Logger.getLogger(StylePrinter.class);

    private static final Kses KSES = Kses.wordPress();

    private static final char[] HEX = "0123456789ABCDEF".toCharArray();

    private final List<StyleSource> sources;

    /** The sources other than the active theme's declared styles, which register later in a request. */
    private final List<StyleSource> earlySources;

    private final StyleRegistry registry;
    private final Supplier<AssetCollector> assets;
    private final int limit;

    /** The declared block styles' inline CSS by block type, in WordPress's registry order. */
    private final Supplier<Map<String, List<String>>> blockStyles;

    @Inject
    StylePrinter(
            @All List<StyleSource> sources,
            StyleRegistry registry,
            BlockRenders renders,
            ThemeConfig config,
            ThemeBlockStyles styles) {
        this(
                sources,
                registry,
                () -> renders.scope().assets(),
                config.inlineStylesLimit(),
                styles::inlineStylesByBlock);
    }

    /**
     * A printer over {@code sources} (asked in order, a {@link ThemeStyleSource} after every other), the registry of
     * handles registered without a file, the request's collected assets and the inline budget in bytes.
     */
    public StylePrinter(List<StyleSource> sources, StyleRegistry registry, Supplier<AssetCollector> assets, int limit) {
        this(sources, registry, assets, limit, Map::of);
    }

    /**
     * As {@link #StylePrinter(List, StyleRegistry, Supplier, int)}, with the declared block styles' inline CSS by block
     * type, which WordPress adds to a block type's generated style handle when it places the block styles.
     */
    public StylePrinter(
            List<StyleSource> sources,
            StyleRegistry registry,
            Supplier<AssetCollector> assets,
            int limit,
            Supplier<Map<String, List<String>>> blockStyles) {
        List<StyleSource> ordered = new ArrayList<>();
        List<StyleSource> theme = new ArrayList<>();
        for (StyleSource source : sources) {
            (source instanceof ThemeStyleSource ? theme : ordered).add(source);
        }
        this.earlySources = List.copyOf(ordered);
        ordered.addAll(theme);
        this.sources = List.copyOf(ordered);
        this.registry = Objects.requireNonNull(registry, "registry");
        this.assets = Objects.requireNonNull(assets, "assets");
        this.limit = limit;
        this.blockStyles = Objects.requireNonNull(blockStyles, "blockStyles");
    }

    /** Observing the start creates the bean, so a negative limit fails the start, not the first page. */
    void start(@Observes StartupEvent started) {
        if (limit < 0) {
            throw new ConfigurationException(LIMIT_KEY + " must be at least 0, not " + limit);
        }
    }

    /** The inline budget in bytes, {@code quarkword.theme.inline-styles-limit}. */
    public int limit() {
        return limit;
    }

    /**
     * {@code wp_maybe_inline_styles} over {@code queue}: the queued handles with a file and a {@code src}, not yet in
     * {@code printed}, by file size, inlined while the running total stays within {@code limit} and stopping at the
     * first that would pass it; a file that cannot be read is left out. Answers the inlined handles with their text,
     * relative {@code url()} references rewritten.
     */
    public Map<String, String> inline(List<String> queue, String siteUrl, int limit, Set<String> printed) {
        return InlineStyles.inline(
                queue == null ? List.of() : queue,
                handle -> registered(handle, siteUrl),
                Math.max(0, limit),
                printed == null ? Set.of() : printed);
    }

    /**
     * {@code wp_print_styles} for {@code queue}: each handle once, its dependencies first; handles in {@code printed}
     * are skipped, and each handle printed (or registered without anything to print) is added to it. The handles of
     * {@code inlined} print inline with their text.
     */
    public String print(List<String> queue, String siteUrl, Map<String, String> inlined, Set<String> printed) {
        return print(queue, siteUrl, inlined, printed, Map.of());
    }

    /**
     * As {@link #print(List, String, Map, Set)}, with {@code added}: the inline CSS the page adds to handles as it
     * prints (WordPress's {@code wp_add_inline_style} calls of the head's own hooks, such as the stored styles), after
     * the CSS the request's rendering added to each. A handle with added CSS and no registration is registered without
     * a file, as those hooks register it.
     */
    public String print(
            List<String> queue,
            String siteUrl,
            Map<String, String> inlined,
            Set<String> printed,
            Map<String, List<String>> added) {
        Set<String> done = printed == null ? new HashSet<>() : printed;
        Map<String, String> inline = inlined == null ? Map.of() : inlined;
        Function<String, List<String>> extra = inlineCss(added == null ? Map.of() : added);
        Map<String, Optional<RegisteredStyle>> known = new HashMap<>();
        Function<String, Optional<RegisteredStyle>> lookup =
                handle -> known.computeIfAbsent(handle, h -> registered(h, siteUrl, extra));
        Set<String> failed = new HashSet<>();
        StringBuilder out = new StringBuilder();
        for (String handle : queue == null ? List.<String>of() : queue) {
            if (handle != null) {
                visit(handle, lookup, done, failed, step -> out.append(markup(step, inline, extra, siteUrl)));
            }
        }
        return out.toString();
    }

    /** The registration of {@code handle} for a page of {@code siteUrl}, from the first source that answers it. */
    Optional<RegisteredStyle> registered(String handle, String siteUrl) {
        return registered(handle, siteUrl, inlineCss(Map.of()));
    }

    /**
     * Whether {@code handle} is registered as WordPress's {@code wp_style_is( handle, 'registered' )} answers it when
     * the block styles' inline CSS is placed, before the theme's styles are enqueued: a source other than the active
     * theme's declared styles answers it (WordPress's own handles) or the style registry knows it. A handle only the
     * theme declares is not registered yet then. Whether a handle is registered does not depend on the page's address.
     */
    boolean registeredHandle(String handle) {
        return handle != null
                && registered(earlySources, handle, "", h -> List.of()).isPresent();
    }

    private Optional<RegisteredStyle> registered(
            String handle, String siteUrl, Function<String, List<String>> inlineCss) {
        return registered(sources, handle, siteUrl, inlineCss);
    }

    private Optional<RegisteredStyle> registered(
            List<StyleSource> asked, String handle, String siteUrl, Function<String, List<String>> inlineCss) {
        for (StyleSource source : asked) {
            Optional<RegisteredStyle> style;
            try {
                style = source.style(handle, siteUrl);
            } catch (RuntimeException e) {
                LOG.debugf(e, "style source %s failed on %s", source, handle);
                continue;
            }
            if (style != null && style.isPresent()) {
                return style;
            }
        }
        if (registry.registered(handle) || !inlineCss.apply(handle).isEmpty()) {
            return Optional.of(new RegisteredStyle(
                    handle,
                    Optional.empty(),
                    registry.dependencies(handle),
                    Optional.empty(),
                    "all",
                    Optional.empty()));
        }
        return Optional.empty();
    }

    /**
     * The block styles' inline CSS WordPress placed on {@code handle} when no block of its type rendered: when the
     * active theme enqueues a block type's generated style handle that WordPress's own styles register, WordPress has
     * already added the type's registered block styles' CSS to it, so the theme's style prints with that CSS whether
     * or not a block of the type renders. Empty for every other handle.
     */
    private List<String> placedBlockStyles(String handle) {
        if (handle == null || !declaredByTheme(handle) || !registeredHandle(handle)) {
            return List.of();
        }
        List<String> css = new ArrayList<>();
        try {
            for (Map.Entry<String, List<String>> block : blockStyles.get().entrySet()) {
                if (handle.equals(BlockAssetHandles.style(block.getKey()))) {
                    css.addAll(block.getValue());
                }
            }
        } catch (RuntimeException e) {
            LOG.debugf(e, "the block styles of %s could not be read", handle);
            return List.of();
        }
        return css;
    }

    /** Whether the active theme's declared styles name {@code handle}. */
    private boolean declaredByTheme(String handle) {
        for (StyleSource source : sources) {
            if (source instanceof ThemeStyleSource) {
                try {
                    Optional<RegisteredStyle> style = source.style(handle, "");
                    if (style != null && style.isPresent()) {
                        return true;
                    }
                } catch (RuntimeException e) {
                    LOG.debugf(e, "style source %s failed on %s", source, handle);
                }
            }
        }
        return false;
    }

    /**
     * The inline CSS of each handle: the request's (or, when the request added none, the block styles' CSS WordPress
     * placed on a theme-enqueued generated handle), then what {@code added} adds to it.
     */
    private Function<String, List<String>> inlineCss(Map<String, List<String>> added) {
        return handle -> {
            List<String> css;
            try {
                css = assets.get().inlineStyles(handle);
            } catch (RuntimeException e) {
                // no render scope outside a request: no inline CSS
                css = List.of();
            }
            if (css == null || css.isEmpty()) {
                css = placedBlockStyles(handle);
            }
            List<String> more = added.get(handle);
            if (more == null || more.isEmpty()) {
                return css == null ? List.of() : css;
            }
            List<String> all = new ArrayList<>(css == null ? List.of() : css);
            for (String each : more) {
                if (each != null) {
                    all.add(each);
                }
            }
            return all;
        };
    }

    /**
     * Visits {@code root} and its dependencies depth first, without recursion: a handle prints once every dependency
     * printed; an unknown handle, or one with an unknown direct dependency, fails before any of its dependencies is
     * visited and prints nothing, and so does every handle waiting for it (dependencies printed before stay printed);
     * a dependency on a handle being visited (a cycle, or the handle itself) is skipped.
     */
    private static void visit(
            String root,
            Function<String, Optional<RegisteredStyle>> lookup,
            Set<String> done,
            Set<String> failed,
            Consumer<RegisteredStyle> emit) {
        record Frame(RegisteredStyle style, int next) {}
        if (done.contains(root) || failed.contains(root)) {
            return;
        }
        Optional<RegisteredStyle> first = lookup.apply(root);
        if (first.isEmpty()) {
            failed.add(root);
            return;
        }
        Deque<Frame> stack = new ArrayDeque<>();
        Set<String> visiting = new HashSet<>();
        stack.push(new Frame(first.get(), 0));
        visiting.add(root);
        while (!stack.isEmpty()) {
            Frame top = stack.pop();
            List<String> deps = top.style().deps();
            int next = top.next();
            boolean descended = false;
            boolean broken = false;
            if (next == 0) {
                // as WordPress, every direct dependency must be registered before any of them is visited
                for (String dep : deps) {
                    if (dep != null && !done.contains(dep) && lookup.apply(dep).isEmpty()) {
                        failed.add(dep);
                        broken = true;
                        next = deps.size();
                        break;
                    }
                }
            }
            while (next < deps.size()) {
                String dep = deps.get(next++);
                if (dep == null || done.contains(dep) || visiting.contains(dep)) {
                    continue;
                }
                Optional<RegisteredStyle> style = failed.contains(dep) ? Optional.empty() : lookup.apply(dep);
                if (style.isEmpty()) {
                    failed.add(dep);
                    broken = true;
                    break;
                }
                stack.push(new Frame(top.style(), next));
                stack.push(new Frame(style.get(), 0));
                visiting.add(dep);
                descended = true;
                break;
            }
            if (descended) {
                continue;
            }
            String handle = top.style().handle();
            visiting.remove(handle);
            if (broken) {
                // the handle and every handle waiting for it fail
                failed.add(handle);
                while (!stack.isEmpty()) {
                    Frame waiting = stack.pop();
                    visiting.remove(waiting.style().handle());
                    failed.add(waiting.style().handle());
                }
                return;
            }
            done.add(handle);
            emit.accept(top.style());
        }
    }

    /** The markup of one registered handle. */
    private static String markup(
            RegisteredStyle style, Map<String, String> inlined, Function<String, List<String>> extra, String siteUrl) {
        String handle = style.handle();
        List<String> css = extra.apply(handle);
        String text = inlined.get(handle);
        if (text != null) {
            List<String> all = new ArrayList<>(css.size() + 1);
            all.add(text);
            all.addAll(css);
            return css.isEmpty() ? StyleTags.inline(handle, all, sourceUrl(style)) : StyleTags.inline(handle, all);
        }
        if (style.src().isEmpty()) {
            return StyleTags.inline(handle, css);
        }
        return link(style, siteUrl) + StyleTags.inline(handle, css);
    }

    /** The {@code <link>} element of a registered stylesheet that stays a file, a newline after. */
    static String link(RegisteredStyle style, String siteUrl) {
        return "<link rel='stylesheet' id='" + Kses.escAttr(style.handle() + "-css") + "' href='"
                + KSES.escUrl(href(style, siteUrl)) + "' media='" + Kses.escAttr(style.media()) + "' />\n";
    }

    /** The {@code sourceURL} an inlined stylesheet names: its {@code src}, as {@code esc_url_raw} gives it. */
    static String sourceUrl(RegisteredStyle style) {
        return KSES.escUrlRaw(style.src().orElse(""));
    }

    /**
     * The stylesheet's address: a {@code src} that is not absolute put after the site's URL, then the {@code ver}
     * query argument (rawurlencoded) when there is one.
     */
    static String href(RegisteredStyle style, String siteUrl) {
        String src = style.src().orElse("");
        boolean absolute = src.startsWith("//")
                || src.regionMatches(true, 0, "http://", 0, 7)
                || src.regionMatches(true, 0, "https://", 0, 8);
        String url = absolute ? src : (siteUrl == null ? "" : siteUrl) + src;
        if (style.ver().isEmpty()) {
            return url;
        }
        return url + (url.indexOf('?') >= 0 ? "&" : "?") + "ver="
                + rawUrlEncode(style.ver().get());
    }

    /** PHP's {@code rawurlencode}. */
    static String rawUrlEncode(String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        StringBuilder out = new StringBuilder(bytes.length + 8);
        for (byte b : bytes) {
            int c = b & 0xFF;
            if ((c >= 'A' && c <= 'Z')
                    || (c >= 'a' && c <= 'z')
                    || (c >= '0' && c <= '9')
                    || c == '-'
                    || c == '_'
                    || c == '.'
                    || c == '~') {
                out.append((char) c);
            } else {
                out.append('%').append(HEX[c >> 4]).append(HEX[c & 0xF]);
            }
        }
        return out.toString();
    }
}
