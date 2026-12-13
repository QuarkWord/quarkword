package org.quarkword.coreblocks.runtime.blocks;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.quarkword.core.TermId;
import org.quarkword.lib.wpformatting.Texturize;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.taxonomy.TermSnapshot;

/**
 * WordPress's {@code wp_list_categories} and {@code wp_dropdown_categories} items, as the categories block asks for
 * them: the terms' walk ({@code Walker::walk}) and the lines of its two walkers ({@code Walker_Category} and
 * {@code Walker_CategoryDropdown}).
 *
 * <p>The walk: flat, every term in order at depth 0; hierarchical, the terms without parent in order (or, when every
 * term has one, those sharing the first term's parent), each followed by its children in order, depth first; then
 * every term no walk reached (its parent missing from the terms, or a stored loop) at depth 0, without children, in
 * the order WordPress groups them by parent. The walk keeps its own stack, so a hierarchy of any depth needs no thread
 * stack.
 *
 * <p>Indentation is WordPress's (a tab per level before a nested list, three {@code &nbsp;} per level before an
 * option's name) up to {@link #MAX_INDENT} levels; a deeper level is indented as that one (D64), so that what a list
 * writes grows with its terms, not with the square of its depth.
 */
final class CategoryLists {

    /** The deepest level whose indentation grows. */
    static final int MAX_INDENT = 100;

    private static final Texturize TEXTURIZE = Texturize.wordPress();

    private static final Kses KSES = Kses.wordPress();

    private CategoryLists() {}

    /** What the walk writes at each step. */
    private interface Walker {
        void startLevel(StringBuilder out, int depth);

        void endLevel(StringBuilder out, int depth);

        void startElement(StringBuilder out, TermSnapshot term, int depth);

        void endElement(StringBuilder out, TermSnapshot term, int depth);
    }

    /**
     * The term a request queries on a term archive of the listed taxonomy, with its parent and ancestors, for the
     * {@code current-cat}, {@code current-cat-parent} and {@code current-cat-ancestor} classes.
     */
    record Current(TermId term, Optional<TermId> parent, Set<TermId> ancestors) {
        Current {
            Objects.requireNonNull(term, "term");
            Objects.requireNonNull(parent, "parent");
            ancestors = Set.copyOf(ancestors);
        }
    }

    /**
     * The list items: {@code \t<li class="cat-item cat-item-<id>[ current classes]"><a href="<link>">name</a>[
     * (count)]\n}, a nested {@code <ul class='children'>} per level, {@code </li>\n} after each. The name is
     * {@code esc_attr}'d, then texturized; a name that is empty then writes no opening, as WordPress skips it (its
     * closing {@code </li>} and its children stay). The current term's link gets {@code aria-current="page"}.
     */
    static String list(
            List<TermSnapshot> terms,
            boolean hierarchical,
            boolean counts,
            Optional<Current> current,
            Function<TermSnapshot, String> link) {
        Walker walker = new Walker() {
            @Override
            public void startLevel(StringBuilder out, int depth) {
                out.append(tabs(depth)).append("<ul class='children'>\n");
            }

            @Override
            public void endLevel(StringBuilder out, int depth) {
                out.append(tabs(depth)).append("</ul>\n");
            }

            @Override
            public void startElement(StringBuilder out, TermSnapshot term, int depth) {
                String name = filter(Kses.escAttr(term.name()));
                if (name.isEmpty()) {
                    return;
                }
                out.append("\t<li class=\"cat-item cat-item-").append(term.id().value());
                boolean isCurrent = false;
                if (current.isPresent()) {
                    Current at = current.get();
                    if (term.id().equals(at.term())) {
                        out.append(" current-cat");
                        isCurrent = true;
                    } else if (at.parent().filter(term.id()::equals).isPresent()) {
                        out.append(" current-cat-parent");
                    }
                    if (at.ancestors().contains(term.id())) {
                        out.append(" current-cat-ancestor");
                    }
                }
                out.append("\"><a ")
                        .append(isCurrent ? "aria-current=\"page\" " : "")
                        .append("href=\"")
                        .append(KSES.escUrl(link.apply(term)))
                        .append("\">")
                        .append(name)
                        .append("</a>");
                if (counts) {
                    out.append(" (")
                            .append(PostTimeToReadRenderer.thousands(term.count()))
                            .append(')');
                }
                out.append('\n');
            }

            @Override
            public void endElement(StringBuilder out, TermSnapshot term, int depth) {
                out.append("</li>\n");
            }
        };
        return walk(terms, hierarchical, walker);
    }

    /**
     * The options: {@code \t<option class="level-<depth>" value="<slug>"[ selected="selected"]>} the indentation, the
     * texturized name as stored, {@code &nbsp;&nbsp;(count)} with counts, {@code </option>\n}. {@code selected} is the
     * slug compared with each term's.
     */
    static String options(List<TermSnapshot> terms, boolean hierarchical, boolean counts, String selected) {
        Walker walker = new Walker() {
            @Override
            public void startLevel(StringBuilder out, int depth) {}

            @Override
            public void endLevel(StringBuilder out, int depth) {}

            @Override
            public void startElement(StringBuilder out, TermSnapshot term, int depth) {
                out.append("\t<option class=\"level-")
                        .append(depth)
                        .append("\" value=\"")
                        .append(Kses.escAttr(term.slug()))
                        .append('"');
                if (term.slug().equals(selected)) {
                    out.append(" selected=\"selected\"");
                }
                out.append('>');
                for (int i = Math.min(depth, MAX_INDENT) * 3; i > 0; i--) {
                    out.append("&nbsp;");
                }
                out.append(filter(term.name()));
                if (counts) {
                    out.append("&nbsp;&nbsp;(")
                            .append(PostTimeToReadRenderer.thousands(term.count()))
                            .append(')');
                }
                out.append("</option>\n");
            }

            @Override
            public void endElement(StringBuilder out, TermSnapshot term, int depth) {}
        };
        return walk(terms, hierarchical, walker);
    }

    /** WordPress's {@code list_cats} display filter: texturize (names, and the dropdown's first option). */
    static String filter(String name) {
        return TEXTURIZE.apply(name);
    }

    private static String tabs(int depth) {
        return "\t".repeat(Math.min(depth, MAX_INDENT));
    }

    /** {@code Walker::walk} over {@code terms}, flat or hierarchical (no depth limit). */
    private static String walk(List<TermSnapshot> terms, boolean hierarchical, Walker walker) {
        StringBuilder out = new StringBuilder();
        if (terms.isEmpty()) {
            return "";
        }
        if (!hierarchical) {
            for (TermSnapshot term : terms) {
                walker.startElement(out, term, 0);
                walker.endElement(out, term, 0);
            }
            return out.toString();
        }
        List<TermSnapshot> top = new ArrayList<>();
        Map<TermId, List<TermSnapshot>> children = new LinkedHashMap<>();
        for (TermSnapshot term : terms) {
            if (term.parent().isEmpty()) {
                top.add(term);
            } else {
                children.computeIfAbsent(term.parent().get(), id -> new ArrayList<>())
                        .add(term);
            }
        }
        if (top.isEmpty()) {
            // every term has a parent: those sharing the first term's are the top
            Optional<TermId> root = terms.get(0).parent();
            children.clear();
            for (TermSnapshot term : terms) {
                if (term.parent().equals(root)) {
                    top.add(term);
                } else {
                    term.parent()
                            .ifPresent(parent -> children.computeIfAbsent(parent, id -> new ArrayList<>())
                                    .add(term));
                }
            }
        }
        for (TermSnapshot term : top) {
            display(term, children, out, walker);
        }
        // what no walk reached, each on its own, in the order of the groups left
        for (List<TermSnapshot> orphans : children.values()) {
            for (TermSnapshot orphan : orphans) {
                walker.startElement(out, orphan, 0);
                walker.endElement(out, orphan, 0);
            }
        }
        return out.toString();
    }

    /** One step of the walk's stack: a term at its depth, its children left and whether its level was opened. */
    private static final class Frame {
        final TermSnapshot term;
        final int depth;
        final Iterator<TermSnapshot> children;
        boolean levelOpen;

        Frame(TermSnapshot term, int depth, Iterator<TermSnapshot> children) {
            this.term = term;
            this.depth = depth;
            this.children = children;
        }
    }

    /**
     * {@code Walker::display_element} without recursion: {@code term} and its descendants; each term's children leave
     * {@code children} once walked.
     */
    private static void display(
            TermSnapshot term, Map<TermId, List<TermSnapshot>> children, StringBuilder out, Walker walker) {
        Deque<Frame> stack = new ArrayDeque<>();
        stack.push(open(term, 0, children, out, walker));
        while (!stack.isEmpty()) {
            Frame frame = stack.peek();
            if (frame.children != null && frame.children.hasNext()) {
                TermSnapshot child = frame.children.next();
                if (!frame.levelOpen) {
                    frame.levelOpen = true;
                    walker.startLevel(out, frame.depth);
                }
                stack.push(open(child, frame.depth + 1, children, out, walker));
                continue;
            }
            stack.pop();
            if (frame.children != null) {
                children.remove(frame.term.id());
            }
            if (frame.levelOpen) {
                walker.endLevel(out, frame.depth);
            }
            walker.endElement(out, frame.term, frame.depth);
        }
    }

    private static Frame open(
            TermSnapshot term, int depth, Map<TermId, List<TermSnapshot>> children, StringBuilder out, Walker walker) {
        walker.startElement(out, term, depth);
        List<TermSnapshot> below = children.get(term.id());
        return new Frame(term, depth, below == null ? null : below.iterator());
    }
}
