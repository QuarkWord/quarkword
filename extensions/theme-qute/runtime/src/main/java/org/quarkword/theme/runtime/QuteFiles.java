package org.quarkword.theme.runtime;

import io.quarkus.qute.Engine;
import io.quarkus.qute.Template;
import io.quarkus.qute.TemplateException;
import io.quarkus.qute.Variant;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.jboss.logging.Logger;
import org.quarkword.theme.InstalledTheme;
import org.quarkword.theme.ThemeFile;

/**
 * The Qute files of the installed themes, each parsed once per theme and path with the application's Qute engine as
 * HTML (a {@code String} value is escaped, a {@code RawString} printed as given) and rendered with the data a caller
 * gives. Rendering is strict: a value or method the data does not have fails the render. A file that cannot be read,
 * does not parse or fails to render gives no text, with one error logged naming the theme and the file; a parse
 * failure is kept, so the file is not parsed again, but a file that cannot be read is not: it is read again on the next
 * call. What is kept depends only on the theme and the file, never on a site.
 */
@ApplicationScoped
public class QuteFiles {

    private static final Logger LOG = Logger.getLogger(QuteFiles.class);

    /** A parsed file, or why it could not be parsed. */
    private record Parsed(Template template, String failure) {}

    private record Key(String stylesheet, String path) {}

    private final ConcurrentMap<Key, Parsed> parsed = new ConcurrentHashMap<>();

    @Inject
    Engine engine;

    /**
     * The text of {@code file} of {@code theme} rendered with {@code data}; empty, with an error logged, when the file
     * cannot be read, does not parse or fails to render.
     */
    public Optional<String> render(InstalledTheme theme, ThemeFile file, Map<String, Object> data) {
        Key key = new Key(theme.stylesheet(), file.path());
        Parsed template = parsed.get(key);
        if (template == null) {
            Optional<byte[]> bytes = file.read();
            if (bytes.isEmpty()) {
                // a read failure may pass (a file being replaced): it is not kept
                LOG.errorf("Theme %s: the Qute file %s cannot be read", theme.stylesheet(), file.path());
                return Optional.empty();
            }
            template = parsed.computeIfAbsent(key, ignored -> parse(bytes.get(), key));
        }
        if (template.template() == null) {
            LOG.errorf(
                    "Theme %s: the Qute file %s cannot be used: %s",
                    theme.stylesheet(), file.path(), template.failure());
            return Optional.empty();
        }
        try {
            return Optional.of(template.template().data(data).render());
        } catch (TemplateException e) {
            LOG.errorf(
                    "Theme %s: the Qute file %s failed to render: %s", theme.stylesheet(), file.path(), e.getMessage());
            return Optional.empty();
        }
    }

    private Parsed parse(byte[] bytes, Key key) {
        String text = new String(bytes, StandardCharsets.UTF_8);
        try {
            return new Parsed(
                    engine.parse(text, Variant.forContentType(Variant.TEXT_HTML), key.stylesheet() + "/" + key.path()),
                    null);
        } catch (TemplateException e) {
            return new Parsed(null, e.getMessage());
        }
    }
}
