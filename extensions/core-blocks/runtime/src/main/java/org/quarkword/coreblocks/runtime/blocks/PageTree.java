package org.quarkword.coreblocks.runtime.blocks;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.quarkword.posts.PostSnapshot;

/**
 * A site's published pages as the page list arranges them: grouped by parent, each group in the order of the list it
 * was built from. Only the pages reached from the top level (parent 0) through published parents are kept: a page
 * whose parent is unpublished, missing, not a page, itself, or part of a loop of parents is dropped with its whole
 * subtree. Built and walked without recursion, in time and memory linear in the pages.
 */
final class PageTree {

    private static final List<PostSnapshot> NONE = List.of();

    /** The kept pages by parent id; the top level under 0. */
    private final Map<Long, List<PostSnapshot>> children;

    /** The parent id of each kept page (0 for the top level). */
    private final Map<Long, Long> parents;

    private PageTree(Map<Long, List<PostSnapshot>> children, Map<Long, Long> parents) {
        this.children = children;
        this.parents = parents;
    }

    /** The tree of {@code pages}, a list of published pages in the order each group keeps. */
    static PageTree of(List<PostSnapshot> pages) {
        Map<Long, List<PostSnapshot>> grouped = new HashMap<>();
        for (PostSnapshot page : pages) {
            long parent = page.parent().map(id -> id.value()).orElse(0L);
            grouped.computeIfAbsent(parent, key -> new ArrayList<>()).add(page);
        }
        Map<Long, List<PostSnapshot>> kept = new HashMap<>();
        Map<Long, Long> parents = new HashMap<>();
        Deque<Long> pending = new ArrayDeque<>();
        pending.push(0L);
        while (!pending.isEmpty()) {
            long parent = pending.pop();
            List<PostSnapshot> group = grouped.remove(parent);
            if (group == null) {
                continue;
            }
            kept.put(parent, group);
            for (PostSnapshot page : group) {
                long id = page.id().value();
                if (parents.putIfAbsent(id, parent) == null) {
                    pending.push(id);
                }
            }
        }
        return new PageTree(kept, parents);
    }

    /** The kept children of {@code parent} (0 for the top level), in order; empty when it has none. */
    List<PostSnapshot> children(long parent) {
        return children.getOrDefault(parent, NONE);
    }

    /** Whether {@code page} is one of the kept pages. */
    boolean contains(long page) {
        return parents.containsKey(page);
    }

    /** Whether a kept page has a parent: the tree is more than its top level. */
    boolean nested() {
        for (Long parent : children.keySet()) {
            if (parent != 0L) {
                return true;
            }
        }
        return false;
    }

    /** WordPress's {@code get_post_ancestors} of a kept page, within the tree: its parents up to the top level. */
    Set<Long> ancestorsOf(long page) {
        Set<Long> ancestors = new LinkedHashSet<>();
        Long parent = parents.get(page);
        while (parent != null && parent != 0 && ancestors.add(parent)) {
            parent = parents.get(parent);
        }
        return ancestors;
    }
}
