package org.quarkword.theme.runtime;

import io.quarkus.qute.Template;
import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import org.quarkword.theme.ActiveThemeView;
import org.quarkword.theme.InstalledTheme;
import org.quarkword.theme.ThemeFile;
import org.quarkword.theme.runtime.qute.ThemeEngine;

/**
 * The document around a page: the active theme's {@code qute/document.html}, else its parent's, else QuarkWord's own
 * shell, which prints the bytes of WordPress's block canvas ({@code template-canvas.php}), each parsed with the theme
 * engine ({@link ThemeEngine}). Each is rendered once per page with the page's roots of the Qute API (a
 * {@code QutePage} of the shell's kind): {@code lang} (the {@code html} element's language attribute),
 * {@code charset}, {@code head}, {@code bodyClass}, {@code bodyOpen}, {@code body}, {@code footer}, {@code site} and
 * {@code request}, every value that stands for markup already escaped as WordPress escapes it there.
 */
@ApplicationScoped
public class DocumentShell {

    /** QuarkWord's own shell, on the class path. */
    public static final String BUILT_IN = "org/quarkword/theme/document.html";

    /** The theme file of a shell. */
    static final String FILE = "qute/document.html";

    @Inject
    ThemeEngine engine;

    @Inject
    QuteFiles files;

    private Template builtIn;

    @PostConstruct
    void parseBuiltIn() {
        try (InputStream in = DocumentShell.class.getClassLoader().getResourceAsStream(BUILT_IN)) {
            if (in == null) {
                throw new IllegalStateException("missing resource " + BUILT_IN);
            }
            builtIn = engine.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8), BUILT_IN);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * The page: the shell of {@code theme} (its own, its parent's, else the built-in) rendered with {@code data} (the
     * page's roots); empty, with an error logged, when the theme's shell does not parse or fails to render.
     */
    public Optional<String> render(ActiveThemeView theme, Object data) {
        for (InstalledTheme installed : theme.chain()) {
            Optional<ThemeFile> file = installed.file(FILE);
            if (file.isPresent()) {
                return files.render(installed, file.get(), data);
            }
        }
        return Optional.of(builtIn.data(data).render());
    }
}
