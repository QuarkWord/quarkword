package org.quarkword.theme.runtime;

import io.quarkus.qute.Template;
import io.quarkus.qute.TemplateException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.jboss.logging.Logger;
import org.quarkword.theme.InstalledTheme;
import org.quarkword.theme.ThemeFile;
import org.quarkword.theme.runtime.qute.ThemeEngine;
import org.quarkword.theme.runtime.qute.ThemeQuteCheck;

/**
 * The Qute files of the installed themes, each parsed once per theme and path with the theme engine
 * ({@link ThemeEngine}) as HTML (a {@code String} value is escaped, a {@code RawString} printed as given) and rendered
 * with the data a caller gives. Rendering is strict: a value or method the data does not have fails the render. A file
 * that cannot be read, does not parse (sections nested too deeply for the parser included) or fails to render gives no
 * text; a parse failure is kept, so the file is not parsed again, but a file that cannot be read is not: it is read
 * again on the next call. Each failure is logged as an error once per theme, file and message while the application
 * runs (at most {@value Failures#LIMIT} distinct ones, then no more), and at debug level when it comes again. What is
 * kept depends only on the theme and the file, never on a site.
 */
@ApplicationScoped
public class QuteFiles {

    private static final Logger LOG = Logger.getLogger(QuteFiles.class);

    /** A parsed file, or why it could not be parsed. */
    private record Parsed(Template template, String failure) {}

    private record Key(String stylesheet, String path) {}

    private final ConcurrentMap<Key, Parsed> parsed = new ConcurrentHashMap<>();

    private final Failures failures = new Failures();

    @Inject
    ThemeEngine engine;

    /**
     * The text of {@code file} of {@code theme} rendered with {@code data} (a page of the Qute API, {@code QutePage},
     * or a map); empty, with the failure logged, when the file cannot be read, does not parse or fails to render.
     */
    public Optional<String> render(InstalledTheme theme, ThemeFile file, Object data) {
        Key key = new Key(theme.stylesheet(), file.path());
        Parsed template = parsed.get(key);
        if (template == null) {
            Optional<byte[]> bytes = file.read();
            if (bytes.isEmpty()) {
                // a read failure may pass (a file being replaced): it is not kept
                log(theme, file, "cannot be read", "");
                return Optional.empty();
            }
            template = parsed.computeIfAbsent(key, ignored -> parse(bytes.get(), key));
        }
        if (template.template() == null) {
            log(theme, file, "cannot be used", template.failure());
            return Optional.empty();
        }
        Rendered rendered = render(template.template(), data);
        if (rendered.failure() != null) {
            log(theme, file, "failed to render", rendered.failure());
            return Optional.empty();
        }
        return Optional.of(rendered.text());
    }

    /** A rendered file's text, or why it failed to render. */
    record Rendered(String text, String failure) {}

    /**
     * Renders a parsed file. Whatever Qute throws while it renders is a failure, never an exception: a
     * {@code TemplateException} with its message, another exception (or one Qute wraps without a message) with its
     * type and message, and a render that runs out of stack (sections nested deeper than the thread's stack allows)
     * with one message of its own. A message is cut as the build cuts a problem's ({@link ThemeQuteCheck#oneLine}),
     * since Qute's may quote a whole expression; the line it names is Qute's, not mapped to the file's.
     */
    static Rendered render(Template template, Object data) {
        try {
            return new Rendered(template.data(data).render(), null);
        } catch (RuntimeException | StackOverflowError e) {
            if (overflow(e)) {
                return new Rendered(null, "the sections are nested too deeply to be rendered");
            }
            if (e instanceof TemplateException
                    && e.getMessage() != null
                    && !e.getMessage().isEmpty()) {
                return new Rendered(null, ThemeQuteCheck.oneLine(e.getMessage()));
            }
            // an exception out of the data, which Qute may wrap without a message of its own
            Throwable cause = e instanceof TemplateException && e.getCause() != null ? e.getCause() : e;
            return new Rendered(null, ThemeQuteCheck.oneLine(cause.getClass().getName() + ": " + cause.getMessage()));
        }
    }

    /** Whether {@code failure} is, or was caused by, a stack overflow. */
    private static boolean overflow(Throwable failure) {
        Throwable cause = failure;
        for (int i = 0; cause != null && i < 20; i++, cause = cause.getCause()) {
            if (cause instanceof StackOverflowError) {
                return true;
            }
        }
        return false;
    }

    private void log(InstalledTheme theme, ThemeFile file, String what, String message) {
        String line = message.isEmpty()
                ? String.format("Theme %s: the Qute file %s %s", theme.stylesheet(), file.path(), what)
                : String.format("Theme %s: the Qute file %s %s: %s", theme.stylesheet(), file.path(), what, message);
        if (failures.first(theme.stylesheet(), file.path(), line)) {
            LOG.error(line);
        } else {
            LOG.debug(line);
        }
    }

    private Parsed parse(byte[] bytes, Key key) {
        String text = new String(bytes, StandardCharsets.UTF_8);
        try {
            return new Parsed(engine.parse(text, key.stylesheet() + "/" + key.path()), null);
        } catch (TemplateException e) {
            return new Parsed(null, e.getMessage());
        } catch (StackOverflowError e) {
            // Qute parses sections recursively: past a few thousand nested levels its parser runs out of stack
            return new Parsed(
                    null,
                    "Theme file " + key.stylesheet() + "/" + key.path()
                            + ": line 1: the sections are nested too deeply to be parsed");
        }
    }

    /**
     * The failures already logged as errors: each theme, file and message once, at most {@link #LIMIT} of them, so a
     * file failing on every request logs one error and a file whose messages vary cannot fill the memory.
     */
    static final class Failures {

        /** The most distinct failures logged as errors while the application runs. */
        static final int LIMIT = 1_000;

        private record Entry(String stylesheet, String path, String message) {}

        private final Set<Entry> logged = ConcurrentHashMap.newKeySet();

        /**
         * Whether this failure is to be logged as an error: the first time it comes, while the limit is not
         * reached.
         */
        boolean first(String stylesheet, String path, String message) {
            if (logged.size() >= LIMIT) {
                return false;
            }
            return logged.add(new Entry(stylesheet, path, message));
        }
    }
}
