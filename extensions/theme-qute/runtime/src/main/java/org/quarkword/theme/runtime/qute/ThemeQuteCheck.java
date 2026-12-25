package org.quarkword.theme.runtime.qute;

import io.quarkus.qute.Engine;
import io.quarkus.qute.Expression;
import io.quarkus.qute.SectionBlock;
import io.quarkus.qute.SectionNode;
import io.quarkus.qute.Template;
import io.quarkus.qute.TemplateException;
import io.quarkus.qute.TemplateNode;
import io.quarkus.qute.Variant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import org.quarkword.theme.qute.ThemeQuteApi;
import org.quarkword.theme.runtime.patterns.PatternFiles;

/**
 * The check every Qute file of every theme passes when the application is built: what the theme engine refuses when
 * it parses the file ({@link ThemeEngine#parse}), and every name the file prints that the Qute API does not give a
 * file of its kind, so a file that would fail its render on some page fails the build instead, wherever it stands
 * (under an {@code {#if false}} too). It keeps nothing.
 *
 * <p>The names a file may print: the roots of its kind ({@link ThemeQuteApi}); inside a {@code {#let}}, the names it
 * binds; inside a {@code {#loop}}, {@code post}; inside a {@code {#for}} or {@code {#each}}, its variable
 * ({@code it} for {@code {#each}}) and the variable's iteration values, the variable's name followed by {@code _} and
 * one of {@link #ITERATION} (as in {@code {item_index}}). After a root, each member must be one its value has: the
 * members {@link ThemeQuteApi#MEMBERS} lists for the root, those of a post's author and of each of its terms, the
 * members Qute gives a list (as {@code post.terms(...)} is), and those Qute gives every value ({@code or}, {@code ?:},
 * {@code ifTruthy}, {@code &&}, {@code ||}, {@code this}). A text or number value has no other member, so
 * {@code {site.name.raw}} is refused. The namespace members are {@code {theme:asset(path)}},
 * {@code {theme:parentAsset(path)}}, {@code {theme:templateUri}} and {@code {blocks:render(text)}}.
 */
public final class ThemeQuteCheck {

    /** What a theme Qute file is. */
    public enum Kind {
        /** The document shell, {@code qute/document.html}. */
        SHELL("the document shell", ThemeQuteApi.SHELL_ROOTS),
        /** A template, any other {@code qute/**}{@code /*.html} file. */
        TEMPLATE("a template", ThemeQuteApi.TEMPLATE_ROOTS),
        /** A pattern written in Qute. */
        PATTERN("a pattern", ThemeQuteApi.PATTERN_ROOTS);

        private final String label;
        private final Set<String> roots;

        Kind(String label, Set<String> roots) {
            this.label = label;
            this.roots = roots;
        }
    }

    /** Where a theme's document shell is. */
    static final String SHELL_FILE = "qute/document.html";

    /** The iteration values of a {@code {#for}} or {@code {#each}} variable, as Qute names them. */
    public static final List<String> ITERATION =
            List.of("count", "index", "indexParity", "hasNext", "isFirst", "isLast", "odd", "even", "isOdd", "isEven");

    /** The most problems given for one file; past it, one more line says how many were left out. */
    public static final int MOST_PROBLEMS = 20;

    private static final String LINE = "line ";

    /** Qute parses sections recursively: past a few thousand levels its parser runs out of stack. */
    private static final String TOO_DEEP = LINE + "1: the sections are nested too deeply to be parsed";

    private ThemeQuteCheck() {}

    /**
     * The kind of the theme file at {@code path} (relative to its theme, with {@code /}): {@link Kind#SHELL} for
     * {@code qute/document.html}, {@link Kind#TEMPLATE} for any other {@code .html} file under {@code qute/},
     * {@link Kind#PATTERN} for a {@code .qute.html} pattern file ({@link PatternFiles#isQute}); nothing for any
     * other file.
     */
    public static Optional<Kind> kindOf(String path) {
        if (path.equals(SHELL_FILE)) {
            return Optional.of(Kind.SHELL);
        }
        if (path.startsWith("qute/") && path.endsWith(".html")) {
            return Optional.of(Kind.TEMPLATE);
        }
        if (PatternFiles.isQute(path)) {
            return Optional.of(Kind.PATTERN);
        }
        return Optional.empty();
    }

    /**
     * Every problem of one theme file, each as {@code "line N: message"}, in the order of the file: a parse error (an
     * unregistered section included), each namespace outside {@code blocks} and {@code theme} ({@code data:}
     * included), each {@code {#set}} or {@code {#switch}} section, each root outside the kind's roots and each member
     * the value before it does not have; sections nested more than {@link QuteWalk#MOST_NESTED} deep. At most
     * {@link #MOST_PROBLEMS}, the first in the file, then a last line saying how many more were found; each message
     * is cut at its first line end and to {@link #MESSAGE_LIMIT} characters. Empty when the file is usable. The lines
     * are the file's own: Qute does not count the line ends inside a comment (<code>{! ... !}</code>, such as a
     * pattern's header), so its line numbers are mapped back to the file's.
     */
    public static List<String> problems(String text, Kind kind) {
        Engine engine = ThemeEngine.sections(Engine.builder()).build();
        Template template;
        try {
            template = engine.parse(text, Variant.forContentType(Variant.TEXT_HTML), "check");
        } catch (TemplateException e) {
            return List.of(parseLine(text, e));
        } catch (StackOverflowError e) {
            return List.of(TOO_DEEP);
        }
        List<String> walk;
        try {
            walk = QuteWalk.problems(template);
        } catch (StackOverflowError e) {
            return List.of(TOO_DEEP);
        }
        Found found = found(walk);
        new Names(kind, found).walk(template.getNodes());
        return found.lines(text);
    }

    /**
     * The problems {@link QuteWalk#problems} found in {@code text}, given as {@link #problems} gives them: at most
     * {@link #MOST_PROBLEMS}, the first in the file, then a last line saying how many more were found, each with the
     * file's own line. The theme engine's message for a file it refuses once the application runs.
     */
    static List<String> walkLines(String text, List<String> walk) {
        return found(walk).lines(text);
    }

    /**
     * Qute's parse error {@code e} for {@code text} as {@code "line N: message"}: the line is the file's own (as
     * {@link #problems} gives it), the message is cut at its first line end and to {@link #MESSAGE_LIMIT} characters.
     */
    static String parseLine(String text, TemplateException e) {
        int line = e.getOrigin() == null ? 1 : e.getOrigin().getLine();
        return LINE + fileLines(text, new int[] {line})[0] + ": " + parseMessage(e.getMessage());
    }

    /** The walk's problems ({@code "line N: message"}, Qute's lines) in a {@link Found}. */
    private static Found found(List<String> walk) {
        Found found = new Found();
        for (String walked : walk) {
            int colon = walked.indexOf(':');
            found.add(new Problem(
                    Integer.parseInt(walked.substring(LINE.length(), colon)), -1, walked.substring(colon + 2)));
        }
        return found;
    }

    /**
     * The file's lines of Qute's {@code lines} (ascending). Qute counts only the line ends of the text between its
     * tags: none inside a comment (<code>{! ... !}</code>, such as a pattern's header), a text block
     * (<code>{| ... |}</code>), a section tag or an expression spanning lines. A line Qute names maps to the last line
     * of the file that Qute counts as it (the text after such a comment's end, for one).
     */
    static int[] fileLines(String text, int[] lines) {
        int[] mapped = lines.clone();
        int quteLine = 1;
        int fileLine = 1;
        int next = 0;
        int i = 0;
        int n = text.length();
        while (next < lines.length && i < n) {
            char c = text.charAt(i);
            if (c == '\\' && i + 1 < n && text.charAt(i + 1) == '{') {
                i += 2;
                continue;
            }
            if (c == '{' && i + 1 < n) {
                int stop = tagEnd(text, i);
                if (stop > i) {
                    for (int j = i; j < stop; j++) {
                        if (text.charAt(j) == '\n') {
                            fileLine++;
                        }
                    }
                    i = stop;
                    continue;
                }
            }
            if (c == '\n') {
                while (next < lines.length && lines[next] == quteLine) {
                    mapped[next++] = fileLine;
                }
                quteLine++;
                fileLine++;
            }
            i++;
        }
        while (next < lines.length) {
            mapped[next] = lines[next] - quteLine + fileLine;
            next++;
        }
        return mapped;
    }

    /**
     * Where the comment, text block or tag that the {@code {} at {@code at} opens ends (after its last character), or
     * {@code at} when that {@code {} is text: a tag starts with a letter, a digit, {@code _}, {@code #}, {@code /} or
     * {@code @}, and ends at the first {@code }} outside a quoted literal. A tag that never ends is text too: Qute
     * stops at it, so the lines after it are counted as the file's.
     */
    private static int tagEnd(String text, int at) {
        char first = text.charAt(at + 1);
        int n = text.length();
        if (first == '!' || first == '|') {
            int end = text.indexOf(first == '!' ? "!}" : "|}", at + 2);
            return end < 0 ? n : end + 2;
        }
        if (!(Character.isLetterOrDigit(first) || first == '_' || first == '#' || first == '/' || first == '@')) {
            return at;
        }
        char quote = 0;
        for (int j = at + 1; j < n; j++) {
            char c = text.charAt(j);
            if (quote != 0) {
                if (c == quote) {
                    quote = 0;
                }
            } else if (c == '\'' || c == '"') {
                quote = c;
            } else if (c == '}') {
                return j + 1;
            }
        }
        return at;
    }

    /**
     * The first {@link #MOST_PROBLEMS} problems of a file in the order of the file (one per line and message), and how
     * many more were found: a file full of problems costs no more memory than one with a few. "More" counts the
     * problems found past the first, not distinct ones: a line and message found again after it was left out of the
     * first is counted again, as an exact count would have to keep every one.
     */
    private static final class Found {

        private static final Comparator<Problem> ORDER =
                Comparator.comparingInt(Problem::line).thenComparingInt(Problem::column);

        private final TreeSet<Problem> first = new TreeSet<>(ORDER.thenComparing(Problem::message));
        private long more;

        void add(Problem problem) {
            for (Problem kept : first) {
                if (kept.line() == problem.line() && kept.message().equals(problem.message())) {
                    if (ORDER.compare(problem, kept) < 0) {
                        first.remove(kept);
                        first.add(problem);
                    }
                    return;
                }
            }
            first.add(problem);
            if (first.size() > MOST_PROBLEMS) {
                first.pollLast();
                more++;
            }
        }

        /** The problems with the lines of {@code text}, the file Qute counted them in. */
        List<String> lines(String text) {
            List<Problem> kept = new ArrayList<>(first);
            int[] fileLines =
                    fileLines(text, kept.stream().mapToInt(Problem::line).toArray());
            List<String> lines = new ArrayList<>();
            for (int i = 0; i < kept.size(); i++) {
                lines.add(LINE + fileLines[i] + ": " + oneLine(kept.get(i).message()));
            }
            if (more > 0) {
                lines.add("and " + more + " more problems");
            }
            return List.copyOf(lines);
        }
    }

    /**
     * The longest message given for a problem: Qute's parse message may quote the rest of the file, and a problem
     * quotes its expression.
     */
    static final int MESSAGE_LIMIT = 200;

    /**
     * Qute's parse message without its "Parser error in template [id:line]: " start, cut at its first line end (Qute
     * quotes the text it could not finish, an unclosed comment's up to the end of the file) and to
     * {@link #MESSAGE_LIMIT} characters.
     */
    private static String parseMessage(String message) {
        if (message == null) {
            return "the file cannot be parsed";
        }
        int end = message.startsWith("Parser error") ? message.indexOf("]: ") : -1;
        return oneLine(end < 0 ? message : message.substring(end + 3));
    }

    /**
     * {@code message} cut at its first line end and to {@link #MESSAGE_LIMIT} characters, never inside a character
     * written as two (a surrogate pair): the line a theme file's problem or failure is logged as.
     */
    public static String oneLine(String message) {
        int lineEnd = message.indexOf('\n');
        String text = lineEnd < 0 ? message : message.substring(0, lineEnd);
        if (text.length() <= MESSAGE_LIMIT) {
            return text;
        }
        int end = Character.isHighSurrogate(text.charAt(MESSAGE_LIMIT - 1)) ? MESSAGE_LIMIT - 1 : MESSAGE_LIMIT;
        return text.substring(0, end);
    }

    private record Problem(int line, int column, String message) {}

    /** What a name or a member gives, as far as the check can tell. */
    private enum Type {
        SITE,
        REQUEST,
        POSTS,
        POST,
        TERM,
        AUTHOR,
        /** A list of terms. */
        TERMS,
        /** A text, a number or a flag: no member but those of every value. */
        VALUE,
        /** Anything: the check does not follow it further. */
        ANY
    }

    /** The names bound inside a section, over those of the sections around it. */
    private record Scope(Scope outer, Map<String, Type> names) {

        Optional<Type> find(String name) {
            for (Scope scope = this; scope != null; scope = scope.outer()) {
                Type type = scope.names().get(name);
                if (type != null) {
                    return Optional.of(type);
                }
            }
            return Optional.empty();
        }
    }

    /** The walk over the nodes of one file, without recursion, so the depth of the sections does not matter. */
    private static final class Names {

        private static final Map<String, Type> ROOTS = Map.of(
                "site", Type.SITE,
                "request", Type.REQUEST,
                "posts", Type.POSTS,
                "post", Type.POST);

        private static final Set<String> ANY_VALUE = Set.of("or", "?:", ":", "ifTruthy", "?");

        private static final Set<String> FLAGS = Set.of("&&", "||");

        private static final Set<String> LIST_VALUES = Set.of("size", "isEmpty", "empty");

        private static final Set<String> LIST_ITEMS = Set.of("first", "last");

        private record Pending(List<TemplateNode> nodes, Scope scope) {}

        private final Kind kind;
        private final Found found;

        Names(Kind kind, Found found) {
            this.kind = kind;
            this.found = found;
        }

        void walk(List<TemplateNode> top) {
            Deque<Pending> pending = new ArrayDeque<>();
            pending.push(new Pending(top, new Scope(null, Map.of())));
            while (!pending.isEmpty()) {
                Pending next = pending.pop();
                // pushed in reverse, so the nodes are visited in the order of the file
                List<TemplateNode> nodes = next.nodes();
                for (int i = nodes.size() - 1; i >= 0; i--) {
                    TemplateNode node = nodes.get(i);
                    if (node.isSection()) {
                        section(node.asSection(), next.scope(), pending);
                    } else if (node.isExpression()) {
                        node.getExpressions().forEach(expression -> type(expression, next.scope()));
                    }
                }
            }
        }

        private void section(SectionNode section, Scope scope, Deque<Pending> pending) {
            List<SectionBlock> blocks = section.getBlocks();
            for (int i = blocks.size() - 1; i >= 0; i--) {
                SectionBlock block = blocks.get(i);
                Map<String, Type> bound = new HashMap<>();
                for (Map.Entry<String, Expression> entry : block.expressions.entrySet()) {
                    Type type = type(entry.getValue(), scope);
                    if (i == 0) {
                        bind(section, block, entry.getKey(), entry.getValue(), type, bound);
                    }
                }
                if (i == 0 && ThemeQuteApi.LOOP.equals(section.getName())) {
                    if (kind == Kind.PATTERN) {
                        add(
                                section.getOrigin().getLine(),
                                section.getOrigin().getLineCharacterStart(),
                                "the section {#" + ThemeQuteApi.LOOP + "} is not available to " + kind.label);
                    }
                    bound.put("post", Type.POST);
                }
                pending.push(new Pending(block.nodes, bound.isEmpty() ? scope : new Scope(scope, Map.copyOf(bound))));
            }
        }

        /** The names a section's main block binds: those of a {@code let}, the variable of a {@code for}. */
        private void bind(
                SectionNode section,
                SectionBlock block,
                String key,
                Expression expression,
                Type type,
                Map<String, Type> bound) {
            switch (section.getName()) {
                case "let", "set" -> bound.put(key, type);
                case "for", "each" -> {
                    if (!"iterable".equals(key)) {
                        return;
                    }
                    String alias = block.parameters.get("alias");
                    if (alias == null || alias.isEmpty() || alias.startsWith("$")) {
                        alias = "it";
                    }
                    bound.put(alias, item(expression, type));
                    for (String value : ITERATION) {
                        bound.put(alias + "_" + value, Type.VALUE);
                    }
                }
                default -> {
                    // the other sections bind nothing
                }
            }
        }

        /** The type of one item of what a {@code for} iterates over. */
        private Type item(Expression iterable, Type type) {
            return switch (type) {
                case TERMS -> Type.TERM;
                case VALUE -> Type.VALUE;
                case ANY -> Type.ANY;
                default -> {
                    problem(iterable, iterable.toOriginalString() + " is not a list");
                    yield Type.ANY;
                }
            };
        }

        /**
         * Checks one expression where {@code scope} holds, the parameters of its method calls included, and gives the
         * type of its value ({@link Type#ANY} once a problem is found).
         */
        private Type type(Expression expression, Scope scope) {
            List<Expression.Part> parts = expression.getParts();
            for (Expression.Part part : parts) {
                if (part.isVirtualMethod()) {
                    part.asVirtualMethod().getParameters().forEach(parameter -> type(parameter, scope));
                }
            }
            if (expression.isLiteral()) {
                return Type.VALUE;
            }
            if (parts.isEmpty()) {
                return Type.ANY;
            }
            Type type;
            String namespace = expression.getNamespace();
            Expression.Part first = parts.get(0);
            if (namespace != null) {
                if (!ThemeEngine.NAMESPACES.contains(namespace)) {
                    // the namespace itself is the problem, given by the walk of the engine
                    return Type.ANY;
                }
                if (!namespaceMember(namespace, first.getName(), parameters(first))) {
                    problem(expression, namespace + ": has no member " + first.getName() + with(first));
                    return Type.ANY;
                }
                type = Type.VALUE;
            } else {
                Optional<Type> root = parameters(first) < 0 ? scope.find(first.getName()) : Optional.empty();
                if (root.isEmpty() && parameters(first) < 0 && kind.roots.contains(first.getName())) {
                    root = Optional.of(ROOTS.getOrDefault(first.getName(), Type.VALUE));
                }
                if (root.isEmpty()) {
                    problem(expression, kind.label + " has no root " + first.getName() + with(first));
                    return Type.ANY;
                }
                type = root.get();
            }
            StringBuilder label = new StringBuilder(namespace == null ? "" : namespace + ":").append(name(first));
            for (int i = 1; i < parts.size() && type != Type.ANY; i++) {
                Expression.Part part = parts.get(i);
                Optional<Type> member = member(type, part.getName(), parameters(part));
                if (member.isEmpty()) {
                    problem(expression, label + " has no member " + part.getName() + with(part));
                    return Type.ANY;
                }
                type = member.get();
                label.append('.').append(name(part));
            }
            return type;
        }

        /** What member {@code name}, given {@code parameters} ({@code -1} for none), gives on {@code base}. */
        private static Optional<Type> member(Type base, String name, int parameters) {
            if (parameters == 1 && ANY_VALUE.contains(name)) {
                return Optional.of(Type.ANY);
            }
            if (parameters == 1 && FLAGS.contains(name)) {
                return Optional.of(Type.VALUE);
            }
            if (parameters < 0 && "this".equals(name)) {
                return Optional.of(base);
            }
            return switch (base) {
                case SITE -> plain(ThemeQuteApi.SITE_MEMBERS, name, parameters, Type.VALUE);
                case REQUEST -> plain(ThemeQuteApi.REQUEST_MEMBERS, name, parameters, Type.VALUE);
                case POSTS -> plain(ThemeQuteApi.POSTS_MEMBERS, name, parameters, Type.VALUE);
                case TERM -> plain(ThemeQuteApi.TERM_MEMBERS, name, parameters, Type.VALUE);
                case AUTHOR -> plain(ThemeQuteApi.AUTHOR_MEMBERS, name, parameters, Type.VALUE);
                case POST -> post(name, parameters);
                case TERMS -> listMember(name, parameters);
                case ANY -> Optional.of(Type.ANY);
                case VALUE -> Optional.empty();
            };
        }

        private static Optional<Type> plain(List<String> members, String name, int parameters, Type type) {
            return parameters < 0 && members.contains(name) ? Optional.of(type) : Optional.empty();
        }

        private static Optional<Type> post(String name, int parameters) {
            if ("terms".equals(name)) {
                return parameters == 1 ? Optional.of(Type.TERMS) : Optional.empty();
            }
            if ("author".equals(name)) {
                return parameters < 0 ? Optional.of(Type.AUTHOR) : Optional.empty();
            }
            return plain(ThemeQuteApi.POST_MEMBERS, name, parameters, Type.VALUE);
        }

        /** The members Qute gives a list. */
        private static Optional<Type> listMember(String name, int parameters) {
            if (parameters < 0) {
                if (LIST_VALUES.contains(name)) {
                    return Optional.of(Type.VALUE);
                }
                if (LIST_ITEMS.contains(name)
                        || (!name.isEmpty() && name.chars().allMatch(c -> c >= '0' && c <= '9'))) {
                    return Optional.of(Type.TERM);
                }
                return Optional.empty();
            }
            return switch (name) {
                case "get" -> parameters == 1 ? Optional.of(Type.TERM) : Optional.empty();
                case "take", "takeLast" -> parameters == 1 ? Optional.of(Type.TERMS) : Optional.empty();
                case "contains" -> parameters == 1 ? Optional.of(Type.VALUE) : Optional.empty();
                default -> Optional.empty();
            };
        }

        private static boolean namespaceMember(String namespace, String name, int parameters) {
            return switch (namespace) {
                case "blocks" -> "render".equals(name) && parameters == 1;
                case ThemeNamespace.NAMESPACE ->
                    ("templateUri".equals(name) && parameters < 0)
                            || (("asset".equals(name) || "parentAsset".equals(name)) && parameters == 1);
                default -> false;
            };
        }

        /** The number of parameters of a method call; {@code -1} for a name without parentheses. */
        private static int parameters(Expression.Part part) {
            return part.isVirtualMethod()
                    ? part.asVirtualMethod().getParameters().size()
                    : -1;
        }

        private static String with(Expression.Part part) {
            int parameters = parameters(part);
            return parameters < 0 ? "" : " with " + parameters + (parameters == 1 ? " parameter" : " parameters");
        }

        private static String name(Expression.Part part) {
            return part.isVirtualMethod() ? part.getName() + "(...)" : part.getName();
        }

        private void problem(Expression expression, String message) {
            add(expression.getOrigin().getLine(), expression.getOrigin().getLineCharacterStart(), message);
        }

        private void add(int line, int column, String message) {
            found.add(new Problem(line, column, message));
        }
    }
}
