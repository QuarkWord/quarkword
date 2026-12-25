package org.quarkword.theme.runtime.qute;

import io.quarkus.qute.Engine;
import io.quarkus.qute.EngineBuilder;
import io.quarkus.qute.HtmlEscaper;
import io.quarkus.qute.IfSectionHelper;
import io.quarkus.qute.LoopSectionHelper;
import io.quarkus.qute.SetSectionHelper;
import io.quarkus.qute.Template;
import io.quarkus.qute.TemplateException;
import io.quarkus.qute.ValueResolvers;
import io.quarkus.qute.Variant;
import io.quarkus.qute.WhenSectionHelper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;

/**
 * The Qute engine of theme files; the application's own Qute engine never parses them. A file is parsed as HTML,
 * so every value it prints is escaped unless it is a {@code RawString}. It reaches only what this engine gives it:
 * <ul>
 *   <li>the sections of {@link #SECTIONS}, {@code loop} the main query's loop ({@link LoopSectionFactory}); any
 *       other section ({@code include}, {@code insert}, {@code eval}, {@code fragment}, {@code capture},
 *       {@code with}, ...) fails the parse, as do {@code set} and {@code switch},
 *       the names Qute gives {@code let} and {@code when} as well;
 *   <li>the namespaces of {@link #NAMESPACES}; any other ({@code config:}, {@code inject:}, {@code cdi:}, Qute's own
 *       {@code data:}) fails the parse, wherever the expression stands ({@link QuteWalk});
 *   <li>the Qute API's roots and members ({@link ApiResolvers}), maps, lists, collections, the variables its sections
 *       open, {@code or}, {@code ?:}, {@code &&} and {@code ||} on the data it is given, and nothing by
 *       reflection: a member the data does not have, {@code raw}, {@code safe} and {@code class} included, fails the
 *       render (rendering is strict).
 * </ul>
 * A line holding only a section tag or a comment is dropped with its line end, as in the application's engine. The
 * engine is built once; it keeps no state of a site or a request.
 */
@ApplicationScoped
public class ThemeEngine {

    /** The section names a theme file may use, in the order the README lists them. */
    public static final List<String> SECTIONS = List.of("if", "for", "each", "let", "when", "loop");

    /** The namespaces a theme file may use. */
    public static final List<String> NAMESPACES = List.of("blocks", "theme");

    private final Engine engine;

    @Inject
    public ThemeEngine(BlocksNamespace blocks, ThemeNamespace theme) {
        EngineBuilder builder = sections(Engine.builder())
                .addValueResolver(ValueResolvers.mapResolver())
                // the variables {#for}, {#each} and {#let} open are Qute's own mappers
                .addValueResolver(ValueResolvers.mapperResolver())
                .addValueResolver(ValueResolvers.listResolver())
                .addValueResolver(ValueResolvers.collectionResolver())
                .addValueResolver(ValueResolvers.thisResolver())
                .addValueResolver(ValueResolvers.orResolver())
                .addValueResolver(ValueResolvers.trueResolver())
                .addValueResolver(ValueResolvers.logicalAndResolver())
                .addValueResolver(ValueResolvers.logicalOrResolver())
                .addNamespaceResolver(blocks)
                .addNamespaceResolver(theme)
                .addResultMapper(new HtmlEscaper(List.of(Variant.TEXT_HTML)))
                .strictRendering(true);
        // the Qute API's types, answered by name
        ApiResolvers.all().forEach(builder::addValueResolver);
        this.engine = builder.build();
    }

    /**
     * The sections of {@link #SECTIONS} and the parser's settings, the same for the engine and for the build's check
     * ({@link ThemeQuteCheck}), so both parse a file alike.
     */
    static EngineBuilder sections(EngineBuilder builder) {
        return builder.addSectionHelper(new IfSectionHelper.Factory())
                .addSectionHelper(new LoopSectionHelper.Factory(
                        LoopSectionHelper.Factory.ITERATION_METADATA_PREFIX_ALIAS_UNDERSCORE))
                .addSectionHelper(new SetSectionHelper.Factory())
                .addSectionHelper(new WhenSectionHelper.Factory())
                .addSectionHelper(new LoopSectionFactory())
                .removeStandaloneLines(true);
    }

    /**
     * Parses a theme file as HTML with the theme engine and runs {@link QuteWalk} over it.
     *
     * @throws TemplateException on a parse error, an unregistered section, a {@code set} or {@code switch} section, or
     *     a namespace outside {@link #NAMESPACES} ({@code data:} included); the message names the file, the file's
     *     line and the section or namespace, as the build's check gives them ({@link ThemeQuteCheck#walkLines},
     *     {@link ThemeQuteCheck#parseLine}): at most {@link ThemeQuteCheck#MOST_PROBLEMS} problems and how many more,
     *     each message one line of at most {@link ThemeQuteCheck#MESSAGE_LIMIT} characters
     */
    public Template parse(String text, String id) {
        Template template;
        try {
            template = engine.parse(text, Variant.forContentType(Variant.TEXT_HTML), id);
        } catch (TemplateException e) {
            // Qute's message may quote the rest of the file: only its first line is kept, cut short
            throw new TemplateException("Theme file " + id + ": " + ThemeQuteCheck.parseLine(text, e));
        }
        List<String> problems = QuteWalk.problems(template);
        if (!problems.isEmpty()) {
            throw new TemplateException(
                    "Theme file " + id + ": " + String.join("; ", ThemeQuteCheck.walkLines(text, problems)));
        }
        return template;
    }
}
