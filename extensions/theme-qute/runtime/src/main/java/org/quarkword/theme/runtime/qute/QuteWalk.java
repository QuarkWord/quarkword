package org.quarkword.theme.runtime.qute;

import io.quarkus.qute.Expression;
import io.quarkus.qute.SectionNode;
import io.quarkus.qute.Template;
import io.quarkus.qute.TemplateNode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The check a theme Qute file passes once it is parsed: Qute itself finds an unknown namespace only when it renders an
 * expression, and registers the {@code set} and {@code switch} aliases with {@code let} and {@code when}. The walk
 * visits every section and every expression of the file, those of section tags and blocks, the parameters of method
 * calls ({@code {x.or(config:y)}}, {@code {x ?: config:y}}) and the default values of parameter declarations
 * included, so an expression a render would never reach is checked too.
 */
public final class QuteWalk {

    /** The section names Qute registers with an allowed section, refused in theme files. */
    private static final Set<String> ALIASES = Set.of("set", "switch");

    private QuteWalk() {}

    /**
     * Every walk problem of a parsed template: each namespace outside {@link ThemeEngine#NAMESPACES} in any expression
     * (section and method parameters included), each section named {@code set} or {@code switch}; as
     * {@code "line N: message"}, the message naming the namespace or the section, in the order of the file. Empty when
     * there is none.
     */
    public static List<String> problems(Template template) {
        Set<Problem> found = new LinkedHashSet<>();
        for (TemplateNode node : template.findNodes(TemplateNode::isSection)) {
            SectionNode section = node.asSection();
            if (ALIASES.contains(section.getName())) {
                found.add(new Problem(
                        section.getOrigin().getLine(),
                        section.getOrigin().getLineCharacterStart(),
                        "the section {#" + section.getName() + "} is not available to a theme file"));
            }
        }
        // the template's expressions are those of every node at any depth, the default values of parameter
        // declarations included
        for (Expression expression : template.getExpressions()) {
            walk(expression, found);
        }
        List<Problem> sorted = new ArrayList<>(found);
        sorted.sort(Comparator.comparingInt(Problem::line).thenComparingInt(Problem::column));
        return sorted.stream()
                .map(p -> "line " + p.line() + ": " + p.message())
                .distinct()
                .toList();
    }

    private static void walk(Expression expression, Set<Problem> found) {
        String namespace = expression.getNamespace();
        if (namespace != null && !ThemeEngine.NAMESPACES.contains(namespace)) {
            found.add(new Problem(
                    expression.getOrigin().getLine(),
                    expression.getOrigin().getLineCharacterStart(),
                    "the namespace " + namespace + ": is not available to a theme file, in {"
                            + expression.toOriginalString() + "}"));
        }
        for (Expression.Part part : expression.getParts()) {
            if (part.isVirtualMethod()) {
                for (Expression parameter : part.asVirtualMethod().getParameters()) {
                    walk(parameter, found);
                }
            }
        }
    }

    private record Problem(int line, int column, String message) {}
}
