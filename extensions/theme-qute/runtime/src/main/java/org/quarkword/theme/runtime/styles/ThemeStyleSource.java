package org.quarkword.theme.runtime.styles;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.quarkword.blocksrender.StyleSource;
import org.quarkword.core.theme.ThemeUrls;
import org.quarkword.theme.ActiveThemeView;
import org.quarkword.theme.InstalledTheme;
import org.quarkword.theme.ThemeDeclaration;
import org.quarkword.theme.ThemeFile;
import org.quarkword.theme.ThemeRegistry;

/**
 * The styles the current site's active theme declares ({@code quarkword-theme.json} {@code styles}), registered as a
 * theme's {@code functions.php} registers them: a child theme's first, then its parent's, as WordPress loads the
 * child's {@code functions.php} first. A handle declared twice keeps the first declaration's address, version,
 * dependencies and media and its place in the queue, as {@code wp_enqueue_style} keeps the first registration; its
 * file to inline is the last declaration's that has one, as each {@code wp_style_add_data} replaces the path.
 *
 * <ul>
 *   <li>{@code src}: the file's URL in the declaring theme's directory, under the page's site URL;
 *   <li>{@code ver}: the declared version, else the active theme's {@code Version}; a value PHP reads as false
 *       ({@code ""} or {@code "0"}) is WordPress's version, as WordPress's default version stands in for it;
 *   <li>the file the head may inline when the style declares {@code path}: its size from when the application was
 *       built, its text read when it is inlined.
 * </ul>
 *
 * The theme is asked on every call ({@link ThemeRegistry#active()}): nothing here depends on a site.
 */
@ApplicationScoped
public class ThemeStyleSource implements StyleSource {

    /** The WordPress version QuarkWord follows, WordPress's default style version. */
    static final String WORDPRESS_VERSION = "7.1.3";

    @Inject
    ThemeRegistry themes;

    /** The handles the active theme declares, in the order WordPress enqueues them, each once. */
    public List<String> handles() {
        Set<String> handles = new LinkedHashSet<>();
        for (InstalledTheme theme : themes.active().chain()) {
            for (ThemeDeclaration.Style style : theme.declaration().styles()) {
                handles.add(style.handle());
            }
        }
        return List.copyOf(handles);
    }

    @Override
    public Optional<RegisteredStyle> style(String handle, String siteUrl) {
        if (handle == null) {
            return Optional.empty();
        }
        ActiveThemeView view = themes.active();
        List<InstalledTheme> chain = view.chain();
        RegisteredStyle first = null;
        Optional<StyleFile> file = Optional.empty();
        for (int i = 0; i < chain.size(); i++) {
            InstalledTheme theme = chain.get(i);
            for (ThemeDeclaration.Style style : theme.declaration().styles()) {
                if (!style.handle().equals(handle)) {
                    continue;
                }
                if (first == null) {
                    first = registration(view, i == 0, style, siteUrl);
                }
                if (style.path()) {
                    // each later wp_style_add_data replaces the path
                    file = theme.file(style.src()).map(ThemeStyleFile::new);
                }
            }
        }
        if (first == null) {
            return Optional.empty();
        }
        return Optional.of(new RegisteredStyle(
                first.handle(),
                first.src(),
                first.deps(),
                first.ver(),
                first.media(),
                file.map(StyleFile.class::cast)));
    }

    /** The registration of {@code style} without its file: {@code own} when the active theme itself declares it. */
    private static RegisteredStyle registration(
            ActiveThemeView view, boolean own, ThemeDeclaration.Style style, String siteUrl) {
        String directory = own
                ? view.active().stylesheetDirectoryUri(siteUrl)
                : view.active().templateDirectoryUri(siteUrl);
        String ver = style.ver().orElseGet(() -> view.theme().info().version());
        if (ver == null || ver.isEmpty() || ver.equals("0")) {
            ver = WORDPRESS_VERSION;
        }
        return new RegisteredStyle(
                style.handle(),
                Optional.of(ThemeUrls.file(directory, style.src())),
                new ArrayList<>(style.deps()),
                Optional.of(ver),
                style.media(),
                Optional.empty());
    }

    /**
     * A theme file as a stylesheet: its size from the build, its text read now; empty when it can no longer be read or
     * no longer has the size the budget counted (a file of a theme directory changed since the build).
     */
    private record ThemeStyleFile(ThemeFile file) implements StyleFile {

        @Override
        public long size() {
            return file.size();
        }

        @Override
        public Optional<String> text() {
            return sized(file.read(), file.size());
        }
    }

    /** The bytes as UTF-8 text when there are exactly {@code size} of them; empty otherwise. */
    static Optional<String> sized(Optional<byte[]> bytes, long size) {
        return bytes.filter(b -> b.length == size).map(b -> new String(b, StandardCharsets.UTF_8));
    }
}
