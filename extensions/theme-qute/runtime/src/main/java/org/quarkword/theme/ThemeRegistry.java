package org.quarkword.theme;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.ContextNotActiveException;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.jboss.logging.Logger;
import org.quarkword.core.SiteContext;
import org.quarkword.core.SiteId;
import org.quarkword.core.SiteOptions;
import org.quarkword.core.theme.ActiveTheme;
import org.quarkword.core.theme.ThemeInfo;
import org.quarkword.core.theme.ThemeSupportSet;
import org.quarkword.theme.runtime.DeclarationException;
import org.quarkword.theme.runtime.DeclarationReader;
import org.quarkword.theme.runtime.DeclaredSupports;
import org.quarkword.theme.runtime.RecordedTheme;
import org.quarkword.theme.runtime.RecordedThemes;
import org.quarkword.theme.runtime.ThemeHeaderValues;

/**
 * The installed themes and each site's active theme. Every theme, its supports, its files and its merged
 * {@code theme.json} lists are made once when the application starts; a site's active theme is then a lookup by its
 * {@code stylesheet} option, read on every call, so each site and each request sees its own.
 *
 * <p>The {@code stylesheet} option must be a text naming an installed theme exactly. Anything else (no option, a
 * value that is not a text, a name no theme has) gives the default theme, and the option is left as stored. A
 * {@code template} option that is not the active theme's own template is ignored: the theme's own parent is used. Each
 * of these is logged once per site and stored value while the application runs, for at most
 * {@value #WARNED_LIMIT} pairs; past that they are not logged.
 */
@ApplicationScoped
public class ThemeRegistry {

    /** The most (site, stored value) pairs warned about; past it no warning is logged. */
    public static final int WARNED_LIMIT = 10_000;

    private static final Logger LOG = Logger.getLogger(ThemeRegistry.class);

    private static final ObjectMapper JSON = new ObjectMapper();

    private static final String STYLESHEET = "stylesheet";
    private static final String TEMPLATE = "template";

    /** The longest stored text a warning key keeps as it is; a longer one is keyed by its length, hash and ends. */
    private static final int KEPT_TEXT = 256;

    /** The most characters of a stored value a warning shows. */
    private static final int SHOWN = 80;

    private final SiteContext site;
    private final List<InstalledTheme> all;
    private final Map<String, ActiveThemeView> views;
    private final ActiveThemeView defaultView;
    private final Set<String> warned = ConcurrentHashMap.newKeySet();
    private final AtomicInteger warnings = new AtomicInteger();

    /** Makes every installed theme from the build's index. */
    @Inject
    public ThemeRegistry(RecordedThemes recorded, SiteContext site) {
        this.site = site;
        ClassLoader loader = Thread.currentThread().getContextClassLoader();
        if (loader == null) {
            loader = ThemeRegistry.class.getClassLoader();
        }
        Map<String, RecordedTheme> byStylesheet = new HashMap<>();
        Map<String, ThemeDeclaration> declarations = new HashMap<>();
        for (RecordedTheme theme : recorded.all()) {
            byStylesheet.put(theme.stylesheet(), theme);
            declarations.put(theme.stylesheet(), declaration(theme));
        }
        List<InstalledTheme> themes = new ArrayList<>();
        Map<String, InstalledTheme> installed = new LinkedHashMap<>();
        for (RecordedTheme theme : recorded.all()) {
            InstalledTheme made = make(theme, byStylesheet, declarations, loader);
            themes.add(made);
            installed.put(made.stylesheet(), made);
        }
        this.all = List.copyOf(themes);
        Map<String, ActiveThemeView> made = new HashMap<>();
        for (InstalledTheme theme : themes) {
            Optional<InstalledTheme> parent =
                    theme.info().child() ? Optional.ofNullable(installed.get(theme.template())) : Optional.empty();
            ActiveTheme active = new ActiveTheme(
                    theme.info(), parent.map(InstalledTheme::info), theme.supports(), theme.contentWidth());
            ThemeJsonLists lists =
                    ThemeJsonLists.of(themeJsonText(theme), parent.flatMap(ThemeRegistry::themeJsonText));
            made.put(theme.stylesheet(), new ActiveThemeView(theme, parent, active, lists));
        }
        this.views = Collections.unmodifiableMap(made);
        ActiveThemeView fallback = views.get(recorded.defaultStylesheet());
        if (fallback == null) {
            throw new IllegalStateException("the default theme " + recorded.defaultStylesheet() + " is not installed");
        }
        this.defaultView = fallback;
    }

    /** The text of the theme's own {@code theme.json}, when it has one. */
    private static Optional<String> themeJsonText(InstalledTheme theme) {
        return theme.file("theme.json").map(ThemeFile::text);
    }

    /** Observing the start makes the registry, so every theme is made before the first request. */
    void start(@Observes StartupEvent started) {
        // nothing more: the constructor has made every theme
    }

    /** Every installed theme, in discovery order. */
    public List<InstalledTheme> all() {
        return all;
    }

    /** The installed theme whose stylesheet is exactly {@code stylesheet} (case-sensitive). */
    public Optional<InstalledTheme> find(String stylesheet) {
        if (stylesheet == null) {
            return Optional.empty();
        }
        ActiveThemeView view = views.get(stylesheet);
        return view == null ? Optional.empty() : Optional.of(view.theme());
    }

    /**
     * The installed theme whose stylesheet is exactly {@code stylesheet}, with its parent and lists, as
     * {@link #active()} gives it while the theme is a site's active theme.
     */
    public Optional<ActiveThemeView> view(String stylesheet) {
        return stylesheet == null ? Optional.empty() : Optional.ofNullable(views.get(stylesheet));
    }

    /** The default theme ({@code quarkword.theme.default}, or the only installed theme). */
    public InstalledTheme defaultTheme() {
        return defaultView.theme();
    }

    /**
     * The current site's active theme, from its {@code stylesheet} option; the default theme without a resolved site
     * (at start-up, or in a network scope), when no option is read.
     */
    public ActiveThemeView active() {
        SiteId id;
        SiteOptions options;
        try {
            if (!site.isResolved()) {
                return defaultView;
            }
            id = site.siteId();
            options = site.options();
        } catch (ContextNotActiveException e) {
            return defaultView;
        }
        Optional<JsonNode> stylesheet = options.get(STYLESHEET);
        ActiveThemeView view = stylesheet.isPresent() && stylesheet.get().isTextual()
                ? views.get(stylesheet.get().textValue())
                : null;
        if (view == null) {
            if (firstWarning(id, STYLESHEET, stylesheet)) {
                LOG.warnf(
                        "site %d: the stylesheet option %s names no installed theme; the default theme %s is used",
                        id.value(), shown(stylesheet), defaultView.theme().stylesheet());
            }
            return defaultView;
        }
        Optional<JsonNode> template = options.get(TEMPLATE);
        String own = view.theme().template();
        boolean matches = template.isPresent()
                && template.get().isTextual()
                && template.get().textValue().equals(own);
        if (!matches && firstWarning(id, TEMPLATE + ":" + view.theme().stylesheet(), template)) {
            LOG.warnf(
                    "site %d: the template option %s is not the template of the active theme %s; its own %s is used",
                    id.value(), shown(template), view.theme().stylesheet(), own);
        }
        return view;
    }

    /**
     * Whether this (site, kind, stored value) has not been warned about yet, within the bound; records it. Takes no
     * lock: once the bound is reached, or the pair was warned about, it only reads.
     */
    private boolean firstWarning(SiteId id, String kind, Optional<JsonNode> stored) {
        if (warnings.get() >= WARNED_LIMIT) {
            return false;
        }
        String key = id.value() + "|" + kind + "|" + key(stored);
        if (warned.contains(key)) {
            return false;
        }
        if (warnings.incrementAndGet() > WARNED_LIMIT) {
            warnings.decrementAndGet();
            return false;
        }
        if (!warned.add(key)) {
            warnings.decrementAndGet();
            return false;
        }
        return true;
    }

    /**
     * A short key for a stored value: a text as it is up to {@value #KEPT_TEXT} characters, a longer one by its
     * length, hash and ends; a list or object by its kind, size and hash; a scalar as its JSON.
     */
    private static String key(Optional<JsonNode> stored) {
        if (stored.isEmpty()) {
            return "missing";
        }
        JsonNode value = stored.get();
        if (value.isTextual()) {
            String text = value.textValue();
            if (text.length() <= KEPT_TEXT) {
                return "t:" + text;
            }
            return "t:" + text.length() + ":" + text.hashCode() + ":" + text.substring(0, 64)
                    + text.substring(text.length() - 64);
        }
        if (value.isContainerNode()) {
            return "c:" + value.getNodeType() + ":" + value.size() + ":" + value.hashCode();
        }
        return "v:" + value;
    }

    /** The stored value for a log line: missing, or its JSON cut to {@value #SHOWN} characters, controls escaped. */
    private static String shown(Optional<JsonNode> stored) {
        if (stored.isEmpty()) {
            return "(missing)";
        }
        JsonNode value = stored.get();
        String text;
        if (value.isTextual() && value.textValue().length() > SHOWN) {
            text = "\"" + value.textValue().substring(0, SHOWN) + "\u2026\" ("
                    + value.textValue().length() + " characters)";
        } else if (value.isContainerNode() && value.size() > SHOWN) {
            text = value.getNodeType().toString().toLowerCase(Locale.ROOT) + " of " + value.size() + " entries";
        } else {
            text = value.toString();
            if (text.length() > SHOWN) {
                text = text.substring(0, SHOWN) + "\u2026";
            }
        }
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < 0x20 || c == 0x7F || (c >= 0x80 && c < 0xA0) || Character.isSurrogate(c) && !paired(text, i)) {
                out.append(String.format("\\u%04X", (int) c));
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    private static boolean paired(String text, int i) {
        char c = text.charAt(i);
        if (Character.isHighSurrogate(c)) {
            return i + 1 < text.length() && Character.isLowSurrogate(text.charAt(i + 1));
        }
        return i > 0 && Character.isHighSurrogate(text.charAt(i - 1));
    }

    private static ThemeDeclaration declaration(RecordedTheme theme) {
        if (theme.declaration().isEmpty()) {
            return ThemeDeclaration.NONE;
        }
        try {
            return DeclarationReader.read(theme.declaration().get(), Set.copyOf(theme.files()), theme.stylesheet());
        } catch (DeclarationException e) {
            // the build checked every declaration; one that cannot be read now declares nothing
            LOG.errorf("theme %s: %s cannot be read: %s", theme.stylesheet(), DeclarationReader.FILE, e.getMessage());
            return ThemeDeclaration.NONE;
        }
    }

    private static InstalledTheme make(
            RecordedTheme theme,
            Map<String, RecordedTheme> byStylesheet,
            Map<String, ThemeDeclaration> declarations,
            ClassLoader loader) {
        boolean child = !theme.template().equals(theme.stylesheet());
        Optional<RecordedTheme> parent =
                child ? Optional.ofNullable(byStylesheet.get(theme.template())) : Optional.empty();
        ThemeDeclaration own = declarations.get(theme.stylesheet());
        ThemeDeclaration parentDeclaration =
                parent.map(p -> declarations.get(p.stylesheet())).orElse(ThemeDeclaration.NONE);
        boolean hasThemeJson = theme.themeJson().isPresent()
                || parent.flatMap(RecordedTheme::themeJson).isPresent();
        ThemeSupportSet supports = DeclaredSupports.of(theme, parent, own, parentDeclaration, hasThemeJson);
        OptionalInt contentWidth =
                own.contentWidth().isPresent() ? own.contentWidth() : parentDeclaration.contentWidth();
        ThemeHeaderValues headers = ThemeHeaderValues.of(theme.stylesheet(), theme.rawHeaders());
        ThemeInfo info = new ThemeInfo(
                theme.stylesheet(),
                theme.template(),
                headers.get(),
                headers.display(),
                headers.tags(),
                theme.blockTheme(),
                hasThemeJson,
                theme.screenshot(),
                own.compatibleWith());
        List<ThemeFile> files = new ArrayList<>(theme.files().size());
        for (int i = 0; i < theme.files().size(); i++) {
            String path = theme.files().get(i);
            long size = theme.sizes().get(i);
            files.add(
                    theme.jar()
                            ? ThemeFile.packaged(path, size, loader, theme.location() + "/" + path)
                            : ThemeFile.onDisk(path, size, Path.of(theme.location())));
        }
        return new InstalledTheme(
                info,
                own,
                supports,
                contentWidth,
                themeJson(theme),
                theme.templatesFolder(),
                theme.partsFolder(),
                files);
    }

    private static Optional<JsonNode> themeJson(RecordedTheme theme) {
        if (theme.themeJson().isEmpty()) {
            return Optional.empty();
        }
        try {
            return Optional.of(JSON.readTree(theme.themeJson().get()));
        } catch (JsonProcessingException e) {
            // the build checked every theme.json; one that cannot be read now is left out
            LOG.errorf("theme %s: theme.json cannot be read: %s", theme.stylesheet(), e.getOriginalMessage());
            return Optional.empty();
        }
    }
}
