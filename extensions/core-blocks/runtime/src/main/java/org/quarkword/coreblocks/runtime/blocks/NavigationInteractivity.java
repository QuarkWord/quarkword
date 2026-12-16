package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.Objects;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.posts.OrderKey;
import org.quarkword.posts.PostQuery;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;

/**
 * Whether a navigation is interactive, as WordPress decides it, with the request's sticky "has submenus" flag kept in
 * its render scope.
 *
 * <ul>
 *   <li>A navigation has submenus when one of its top-level blocks is a {@code core/navigation-submenu} (with or
 *       without children), or a {@code core/page-list} while a published page sits under a published parent, as the
 *       page list arranges them ({@link PageTree}: a page under an unpublished or missing parent does not count). A
 *       submenu deeper down (in a group, a synced pattern) does not count.
 *   <li>Once a navigation of the request has had submenus, every later one counts as having them: the flag stays set
 *       for the rest of the request. Its pages are read only while the flag is not set.
 *   <li>A navigation is interactive when it is responsive, or when it has submenus and opens them on click
 *       ({@link SubmenuVisibility}) or shows the submenu icon ({@code showSubmenuIcon} not empty as PHP reads it).
 * </ul>
 */
final class NavigationInteractivity {

    private boolean hasSubmenus;

    private NavigationInteractivity() {}

    /** The request's flag. */
    static NavigationInteractivity of(RenderScope scope) {
        return scope.slot(NavigationInteractivity.class, NavigationInteractivity::new);
    }

    /**
     * Whether a navigation of top-level {@code blocks} has submenus, the request's earlier navigations included; sets
     * the flag for the rest of the request when it does.
     */
    boolean hasSubmenus(List<Block> blocks, Posts posts) {
        Objects.requireNonNull(blocks, "blocks");
        Objects.requireNonNull(posts, "posts");
        if (hasSubmenus) {
            return true;
        }
        for (Block block : blocks) {
            String name = block.name();
            if (NavigationSubmenuRenderer.NAME.equals(name)
                    || (PageListRenderer.NAME.equals(name) && nestedPages(posts))) {
                hasSubmenus = true;
                return true;
            }
        }
        return false;
    }

    /** Whether a navigation with these {@code attributes} is interactive (see the class). */
    static boolean interactive(ObjectNode attributes, boolean hasSubmenus, boolean responsive) {
        return responsive
                || (hasSubmenus
                        && ("click".equals(SubmenuVisibility.of(attributes))
                                || PhpValues.truthy(attributes.get("showSubmenuIcon"))));
    }

    /** Whether the navigation's submenus open on hover, which gives each item the pointer directives. */
    static boolean hover(ObjectNode attributes) {
        return "hover".equals(SubmenuVisibility.of(attributes));
    }

    /** Whether a published page sits under a published parent, in the page list's tree. */
    private static boolean nestedPages(Posts posts) {
        List<PostSnapshot> pages = posts.listed(PostQuery.builder()
                .types("page")
                .statuses("publish")
                .orderBy(OrderKey.MENU_ORDER, true)
                .orderBy(OrderKey.TITLE, true)
                .perPage(-1)
                .build());
        return PageTree.of(pages).nested();
    }
}
