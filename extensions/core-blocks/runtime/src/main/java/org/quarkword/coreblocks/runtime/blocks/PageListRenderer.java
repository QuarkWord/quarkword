package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.core.SiteContext;
import org.quarkword.lib.wpkses.Kses;
import org.quarkword.lib.wpstyleengine.StyleEngine;
import org.quarkword.posts.LinkBuilder;
import org.quarkword.posts.OrderKey;
import org.quarkword.posts.PostQuery;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;

/**
 * {@code core/page-list}, as WordPress's render callback writes it: the site's published pages as nested lists,
 * {@code <ul wrapper>items</ul>}, or the items alone inside a navigation submenu. Its inner {@code core/page-list-item}
 * blocks are never rendered; the list always comes from the database.
 *
 * <ul>
 *   <li>The pages are every published page, by {@code menu_order} then title, read without their bodies, arranged by
 *       {@link PageTree} (a page under an unpublished or missing parent is dropped with its subtree). No pages write
 *       nothing, the wrapper included. There is no cap on the pages or the depth: the tree is built and written
 *       without recursion.
 *   <li>A {@code parentPageID} other than the integer 0 lists only that page's children and their subtrees, looked up
 *       as a PHP array key ({@code 7}, {@code 7.0} and {@code "7"} name page 7; {@code "07"}, {@code " 7"},
 *       {@code "0"} and {@code 0.0} name none); a page with no children, or none, writes nothing.
 *   <li>Each item is {@code <li class="wp-block-pages-list__item…">} with, in order: {@code current-menu-item} for the
 *       queried object's id ({@code get_queried_object_id}, whatever its kind), {@code current-menu-ancestor} for the
 *       listed parents of that page when it is listed, {@code has-child}, then inside a navigation (the context has
 *       {@code showSubmenuIcon}, even as null) {@code wp-block-navigation-item} and the mode's class, then for a
 *       nested item (below the first level, or anywhere inside a submenu) a space and the overlay colour classes, then
 *       {@code menu-item-home} for the {@code page_on_front} page. A nested item with overlay custom colours carries
 *       them as an attribute-escaped {@code style}.
 *   <li>The title is the stored title, or {@code (no title)} when it is empty as PHP reads it, through
 *       {@code wp_kses_post}, never texturized. In a navigation's click mode a page with children is a toggle button
 *       followed by the chevron; otherwise it is a link (with {@code aria-current="page"} when current), followed in a
 *       navigation, for a page with children, by the toggle with the chevron when {@code showSubmenuIcon} is not empty
 *       as PHP reads it and the mode is not click. Toggles are labelled {@code "<title> submenu"}, the raw title after
 *       {@code wp_strip_all_tags}.
 *   <li>The wrapper's extra classes and style are the context's colours: {@code textColor}, else
 *       {@code customTextColor}, else {@code style.color.text}; the same for the background. Named colours are
 *       written in kebab case.
 * </ul>
 */
@ApplicationScoped
public class PageListRenderer implements BlockRenderer {

    static final String NAME = "core/page-list";

    private final BlockRenders renders;
    private final BlockWrapper wrapper;
    private final Posts posts;
    private final LinkBuilder links;
    private final SiteContext site;
    private final Kses kses = Kses.wordPress();

    @Inject
    public PageListRenderer(
            BlockRenders renders, BlockWrapper wrapper, Posts posts, LinkBuilder links, SiteContext site) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
        this.posts = Objects.requireNonNull(posts, "posts");
        this.links = Objects.requireNonNull(links, "links");
        this.site = Objects.requireNonNull(site, "site");
    }

    @Override
    public String blockName() {
        return NAME;
    }

    @Override
    public boolean skipInnerBlocks() {
        return true;
    }

    @Override
    public String render(BlockRenderContext context) {
        List<PostSnapshot> pages = posts.listed(PostQuery.builder()
                .types("page")
                .statuses("publish")
                .orderBy(OrderKey.MENU_ORDER, true)
                .orderBy(OrderKey.TITLE, true)
                .perPage(-1)
                .build());
        PageTree tree = PageTree.of(pages);
        ObjectNode attributes = context.attributes();
        List<PostSnapshot> top = top(tree, attributes.get("parentPageID"));
        if (top.isEmpty()) {
            return "";
        }
        links.primePosts(pages);
        ObjectNode values = context.blockContext();
        long active = renders.scope().mainQuery().map(HomeLinks::queriedId).orElse(0L);
        Items items = new Items(
                tree,
                active,
                tree.contains(active) ? tree.ancestorsOf(active) : Set.of(),
                site.options().integer("page_on_front", 0),
                values);
        String html = items.write(top);
        if (PhpValues.truthy(values.get("core/isInsideSubmenu"))) {
            return html;
        }
        Colours colours = wrapperColours(values);
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("class", colours.classes());
        if (!colours.style().isEmpty()) {
            extra.put("style", colours.style());
        }
        return "<ul " + wrapper.attributes(extra) + ">" + html + "</ul>";
    }

    /**
     * The first level of the list: the top level for a {@code parentPageID} that is the integer 0 (or missing), else
     * the children of the page it names as a PHP array key, none when it names no page with children (a key of 0
     * included).
     */
    private static List<PostSnapshot> top(PageTree tree, JsonNode parent) {
        if (parent == null || (PhpValues.isInt(parent) && parent.longValue() == 0)) {
            return tree.children(0);
        }
        Long key = arrayKey(parent);
        return key == null || key == 0 ? List.of() : tree.children(key);
    }

    /**
     * PHP's array key for a value: an integer as it is; a float, a larger integer and a boolean through PHP's
     * {@code (int)}; a text that is a canonical decimal integer within the 64-bit range ({@code "7"}, {@code "-7"},
     * {@code "0"}) as that integer; null for any other text, which names a text key no page has, and for anything
     * else.
     */
    static Long arrayKey(JsonNode value) {
        if (value.isNumber() || value.isBoolean()) {
            return PhpValues.toLong(value);
        }
        if (!value.isTextual()) {
            return null;
        }
        String text = value.textValue();
        int start = text.startsWith("-") ? 1 : 0;
        int length = text.length() - start;
        if (length < 1 || length > 19) {
            return null;
        }
        for (int i = start; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < '0' || c > '9') {
                return null;
            }
        }
        if (text.charAt(start) == '0' && (length > 1 || start == 1)) {
            return null;
        }
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException outOfRange) {
            return null;
        }
    }

    /** A class list and an inline style. */
    record Colours(String classes, String style) {}

    /**
     * The wrapper's colours from the context: {@code textColor} when the context has it (even as null), else
     * {@code customTextColor}, else a {@code style.color.text} that is not null; the same for the background.
     */
    private static Colours wrapperColours(ObjectNode values) {
        StringBuilder classes = new StringBuilder();
        StringBuilder style = new StringBuilder();
        colour(values, "textColor", "customTextColor", "text", "has-text-color", "color", "-color", classes, style);
        colour(
                values,
                "backgroundColor",
                "customBackgroundColor",
                "background",
                "has-background",
                "background-color",
                "-background-color",
                classes,
                style);
        return new Colours(classes.toString(), style.toString());
    }

    /**
     * The overlay colours of nested items: {@code overlayTextColor} when the context has it (even as null), else
     * {@code customOverlayTextColor} when it has that; the same for the background.
     */
    private static Colours overlayColours(ObjectNode values) {
        StringBuilder classes = new StringBuilder();
        StringBuilder style = new StringBuilder();
        colour(
                values,
                "overlayTextColor",
                "customOverlayTextColor",
                null,
                "has-text-color",
                "color",
                "-color",
                classes,
                style);
        colour(
                values,
                "overlayBackgroundColor",
                "customOverlayBackgroundColor",
                null,
                "has-background",
                "background-color",
                "-background-color",
                classes,
                style);
        return new Colours(classes.toString(), style.toString());
    }

    private static void colour(
            ObjectNode values,
            String named,
            String custom,
            String styleKey,
            String hasClass,
            String property,
            String suffix,
            StringBuilder classes,
            StringBuilder style) {
        JsonNode value;
        if (values.has(named)) {
            append(
                    classes,
                    hasClass + " has-" + StyleEngine.toKebabCase(PhpValues.phpString(values.get(named))) + suffix);
            return;
        }
        if (values.has(custom)) {
            value = values.get(custom);
        } else if (styleKey != null) {
            value = styleColour(values.get("style"), styleKey);
            if (value == null) {
                return;
            }
        } else {
            return;
        }
        append(classes, hasClass);
        style.append(property).append(": ").append(PhpValues.phpString(value)).append(';');
    }

    /** {@code style.color.<key>} when {@code style} and its colour are objects and the value is set and not null. */
    static JsonNode styleColour(JsonNode style, String key) {
        if (!(style instanceof ObjectNode styleObject) || !(styleObject.get("color") instanceof ObjectNode color)) {
            return null;
        }
        JsonNode value = color.get(key);
        return value == null || value.isNull() ? null : value;
    }

    private static void append(StringBuilder classes, String more) {
        if (!classes.isEmpty()) {
            classes.append(' ');
        }
        classes.append(more);
    }

    /** One render's items: the request's facts and the context, written level by level without recursion. */
    private final class Items {

        private final PageTree tree;
        private final long active;
        private final Set<Long> ancestors;
        private final long front;
        private final boolean navigation;
        private final boolean icon;
        private final String visibility;
        private final boolean insideSubmenu;
        private final Colours overlay;

        Items(PageTree tree, long active, Set<Long> ancestors, long front, ObjectNode values) {
            this.tree = tree;
            this.active = active;
            this.ancestors = ancestors;
            this.front = front;
            this.navigation = values.has("showSubmenuIcon");
            this.icon = PhpValues.truthy(values.get("showSubmenuIcon"));
            this.visibility = SubmenuVisibility.of(values);
            this.insideSubmenu = PhpValues.truthy(values.get("core/isInsideSubmenu"));
            this.overlay = overlayColours(values);
        }

        String write(List<PostSnapshot> first) {
            StringBuilder out = new StringBuilder();
            Deque<Iterator<PostSnapshot>> levels = new ArrayDeque<>();
            levels.push(first.iterator());
            while (!levels.isEmpty()) {
                Iterator<PostSnapshot> level = levels.peek();
                if (!level.hasNext()) {
                    levels.pop();
                    if (!levels.isEmpty()) {
                        out.append("</ul></li>");
                    }
                    continue;
                }
                PostSnapshot page = level.next();
                List<PostSnapshot> children = tree.children(page.id().value());
                item(out, page, !children.isEmpty(), levels.size() > 1 || insideSubmenu);
                if (children.isEmpty()) {
                    out.append("</li>");
                } else {
                    out.append("<ul class=\"wp-block-navigation__submenu-container\">");
                    levels.push(children.iterator());
                }
            }
            return out.toString();
        }

        /** A toggle's label: the raw title stripped of its tags, then {@code " submenu"}, attribute-escaped. */
        private static String toggleLabel(String title) {
            return Kses.escAttr(Kses.stripAllTags(title, false) + " submenu");
        }

        /** An item's {@code <li>} and its link or toggle, without its children and closing tag. */
        private void item(StringBuilder out, PostSnapshot page, boolean children, boolean nested) {
            long id = page.id().value();
            boolean current = active != 0 && id == active;
            boolean click = navigation && visibility.equals("click");
            StringBuilder classes = new StringBuilder();
            if (current) {
                classes.append(" current-menu-item");
            }
            if (ancestors.contains(id)) {
                classes.append(" current-menu-ancestor");
            }
            if (children) {
                classes.append(" has-child");
            }
            if (navigation) {
                classes.append(" wp-block-navigation-item");
                if (click) {
                    classes.append(" open-on-click");
                } else if (visibility.equals("hover") && icon) {
                    classes.append(" open-on-hover-click");
                } else if (visibility.equals("always")) {
                    classes.append(" open-always");
                }
            }
            if (nested) {
                classes.append(' ').append(overlay.classes());
            }
            if (front != 0 && id == front) {
                classes.append(" menu-item-home");
            }
            out.append("<li class=\"wp-block-pages-list__item")
                    .append(Kses.escAttr(classes.toString()))
                    .append('"');
            if (nested && !overlay.style().isEmpty()) {
                out.append(" style=\"").append(Kses.escAttr(overlay.style())).append('"');
            }
            out.append('>');
            String title = page.title().isEmpty() || page.title().equals("0") ? "(no title)" : page.title();
            if (click && children) {
                out.append("<button aria-label=\"")
                        .append(toggleLabel(title))
                        .append("\" class=\" wp-block-navigation-item__content wp-block-navigation-submenu__toggle\""
                                + " aria-expanded=\"false\">")
                        .append(kses.post(title))
                        .append("</button><span class=\"wp-block-page-list__submenu-icon"
                                + " wp-block-navigation__submenu-icon\">")
                        .append(NavigationItems.SUBMENU_ICON)
                        .append("</span>");
                return;
            }
            out.append("<a class=\"wp-block-pages-list__item__link")
                    .append(navigation ? " wp-block-navigation-item__content" : "")
                    .append("\" href=\"")
                    .append(kses.escUrl(links.post(page)))
                    .append('"')
                    .append(current ? " aria-current=\"page\"" : "")
                    .append('>')
                    .append(kses.post(title))
                    .append("</a>");
            if (children && icon) {
                out.append("<button aria-label=\"")
                        .append(toggleLabel(title))
                        .append("\" class=\"wp-block-navigation__submenu-icon wp-block-navigation-submenu__toggle\""
                                + " aria-expanded=\"false\">")
                        .append(NavigationItems.SUBMENU_ICON)
                        .append("</button>");
            }
        }
    }
}
