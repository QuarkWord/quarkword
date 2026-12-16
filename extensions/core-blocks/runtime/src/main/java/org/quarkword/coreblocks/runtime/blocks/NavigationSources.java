package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.core.PostId;
import org.quarkword.core.RenderPost;
import org.quarkword.core.SiteId;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.posts.OrderKey;
import org.quarkword.posts.PostLookups;
import org.quarkword.posts.PostQuery;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;

/**
 * Where a navigation's blocks come from, as WordPress decides it before it writes the navigation.
 *
 * <ul>
 *   <li>The attributes are read as WordPress reads them first: a legacy {@code rgbTextColor} that is set (even to
 *       {@code ""}) replaces {@code customTextColor} unless a named {@code textColor} is set (even to {@code ""}),
 *       and the same for the background; a legacy
 *       {@code navigationMenuId} that is present (even as null) takes the place of {@code ref}. These attributes are the
 *       context a menu's blocks render with ({@link #context}).
 *   <li>A present {@code ref} names a post as WordPress's {@code get_post} reads a saved value: one PHP calls empty
 *       ({@code 0}, {@code "0"}, {@code ""}, false, null) names the global post, a numeric one the post of PHP's
 *       {@code (int)} of it (nothing for 0 or less), anything else nothing. Its type and status are read as stored,
 *       whoever views. A missing post gives {@link EmptyList}: the navigation is written with no blocks and no fallback.
 *       A post that is not published (a draft, pending, scheduled, private or trashed menu, even for an administrator
 *       who may read it) gives the fallback. A published post of another type gives {@link Nothing}: no content of a
 *       page, a post or a synced pattern is written inside a navigation, where WordPress writes it. A published
 *       {@code wp_navigation} gives its blocks: the block-hooks pass for the post over its content, then the parsed
 *       blocks without the free text between them (a protected menu is read as WordPress reads it, password or not).
 *   <li>Without a {@code ref}, the block's own inner blocks, when it has any; else the fallback.
 *   <li>The fallback is the newest published {@code wp_navigation} (by date, then by id), with its blocks read as a
 *       menu's are; when it has none but free text or white space, or when there is no such menu, a lone
 *       {@code core/page-list}, after the block-hooks pass for that menu (for the menu WordPress would create when
 *       there is none). Nothing is written: WordPress creates its "Navigation" menu in this place during the page
 *       view; QuarkWord renders the page list that menu holds.
 * </ul>
 */
final class NavigationSources {

    static final String NAVIGATION = "core/navigation";

    static final String MENU_TYPE = "wp_navigation";

    private static final String LINK = "core/navigation-link";

    private static final String PAGE_LIST = "<!-- wp:page-list /-->";

    private NavigationSources() {}

    /** Where the blocks come from. */
    sealed interface Sources permits Blocks, EmptyList, Nothing {}

    /**
     * Blocks to render: the block's own inner blocks ({@code inline}, rendered as its own instances) or blocks read
     * from a menu or made by the fallback, rendered with {@link #context} as their available context.
     * {@code refPost} is the published menu {@code ref} named, when it did.
     */
    record Blocks(List<Block> blocks, boolean inline, Optional<PostSnapshot> refPost) implements Sources {

        Blocks {
            blocks = List.copyOf(blocks);
            Objects.requireNonNull(refPost, "refPost");
        }
    }

    /** {@code ref} names no post: the navigation is written with no blocks. */
    record EmptyList() implements Sources {}

    /** {@code ref} names a published post of another type: nothing is written. */
    record Nothing(Optional<PostSnapshot> refPost) implements Sources {

        Nothing {
            Objects.requireNonNull(refPost, "refPost");
        }
    }

    /**
     * The navigation's attributes as WordPress reads them before it looks for its blocks: the legacy colours and
     * {@code navigationMenuId} applied (see the class). A new node.
     */
    static ObjectNode context(ObjectNode attributes) {
        ObjectNode read = attributes.deepCopy();
        legacyColour(read, "textColor", "rgbTextColor", "customTextColor");
        legacyColour(read, "backgroundColor", "rgbBackgroundColor", "customBackgroundColor");
        if (read.has("navigationMenuId")) {
            read.set("ref", read.get("navigationMenuId"));
        }
        return read;
    }

    /** The blocks the navigation renders (see the class). */
    static Sources of(
            BlockRenderContext context,
            ObjectNode attributes,
            RenderScope scope,
            BlockRenders renders,
            Posts posts,
            PostLookups lookups) {
        if (attributes.has("ref")) {
            Optional<PostId> id = named(attributes.get("ref"), scope);
            Optional<PostLookups.TypeAndStatus> stored = id.flatMap(lookups::typeAndStatus);
            if (stored.isEmpty()) {
                return new EmptyList();
            }
            if (stored.get().status().equals("publish")) {
                Optional<PostSnapshot> post = scope.post(id.get());
                if (!stored.get().type().equals(MENU_TYPE)) {
                    return new Nothing(post);
                }
                if (post.isEmpty()) {
                    return new EmptyList();
                }
                return new Blocks(menuBlocks(post.get(), post.get().content(), renders), false, post);
            }
        } else {
            List<Block> inline = context.block()
                    .map(BlockInstance::parsedBlock)
                    .map(Block::innerBlocks)
                    .orElse(List.of());
            if (!inline.isEmpty()) {
                return new Blocks(inline, true, Optional.empty());
            }
        }
        return new Blocks(fallback(renders, posts), false, Optional.empty());
    }

    /**
     * {@code block_core_navigation_block_tree_has_block_type(blocks, "core/navigation")}: whether a
     * {@code core/navigation} is among {@code blocks} or their inner blocks at any depth. Iterative.
     */
    static boolean holdsNavigation(List<Block> blocks) {
        Deque<Block> pending = new ArrayDeque<>(blocks);
        while (!pending.isEmpty()) {
            Block block = pending.pop();
            if (NAVIGATION.equals(block.name())) {
                return true;
            }
            pending.addAll(block.innerBlocks());
        }
        return false;
    }

    /**
     * {@link #holdsNavigation} over a navigation's own inner blocks as WordPress sees them once it has rendered them
     * the first time (the render it discards). That render puts each synced pattern's blocks into the
     * {@code core/block} it renders, in place of the block's saved inner blocks, when the block expands
     * ({@link SyncedPatternRenderer#expands}: a published synced pattern without a password, not rendering already).
     * So a navigation inside a synced pattern counts, at any depth and through nested synced patterns, and a
     * navigation among the saved inner blocks of an expanding {@code core/block} does not. A {@code core/block} under
     * a block WordPress renders from copies of its inner blocks ({@code core/post-template},
     * {@code core/comment-template}, {@code core/comments}) is not expanded, since the render never reaches the
     * navigation's own block there; its saved blocks are still looked into. A {@code core/block} naming a synced
     * pattern that is being expanded on its own path (a pattern holding itself, or a ring) is stopped by the synced
     * pattern's guard, so it keeps its saved inner blocks. Each synced pattern is read and parsed at most once.
     * Iterative.
     */
    static boolean holdsNavigationOnceRendered(List<Block> inline, RenderScope scope, BlockRenders renders) {
        record Pending(Block block, boolean reached, Set<PostId> path) {}
        Deque<Pending> pending = new ArrayDeque<>();
        for (Block block : inline) {
            pending.add(new Pending(block, true, Set.of()));
        }
        Set<PostId> expanded = new HashSet<>();
        while (!pending.isEmpty()) {
            Pending next = pending.pop();
            Block block = next.block();
            if (NAVIGATION.equals(block.name())) {
                return true;
            }
            boolean reached = next.reached() && (block.name() == null || !COPIED.contains(block.name()));
            if (next.reached() && SyncedPatternRenderer.NAME.equals(block.name())) {
                Optional<PostSnapshot> pattern = SyncedPatternRenderer.expands(block.attribute("ref"), scope);
                if (pattern.isPresent() && !next.path().contains(pattern.get().id())) {
                    if (expanded.add(pattern.get().id())) {
                        Set<PostId> path = new HashSet<>(next.path());
                        path.add(pattern.get().id());
                        for (Block inner : renders.parseBlocks(
                                renders.applyBlockHooks(pattern.get().content(), pattern.get()))) {
                            pending.add(new Pending(inner, true, path));
                        }
                    }
                    continue;
                }
            }
            for (Block inner : block.innerBlocks()) {
                pending.add(new Pending(inner, reached, next.path()));
            }
        }
        return false;
    }

    /** The types WordPress renders from copies of their inner blocks, so the render never changes those blocks. */
    private static final Set<String> COPIED = Set.of("core/post-template", "core/comment-template", "core/comments");

    /**
     * The posts WordPress primes before it renders a navigation's blocks: the {@code id} of every navigation link and
     * submenu of {@code kind} {@code post-type}, at any depth, read as PHP's {@code (int)} when it is numeric and
     * above 0. Iterative; each id once, in the order found.
     */
    static Set<PostId> linkedPosts(List<Block> blocks) {
        Set<PostId> ids = new LinkedHashSet<>();
        Deque<Block> pending = new ArrayDeque<>(blocks);
        while (!pending.isEmpty()) {
            Block block = pending.pop();
            pending.addAll(block.innerBlocks());
            if (!LINK.equals(block.name()) && !SubmenuColors.SUBMENU.equals(block.name())) {
                continue;
            }
            JsonNode kind = block.attribute("kind");
            JsonNode id = block.attribute("id");
            if (kind != null && kind.isTextual() && kind.textValue().equals("post-type") && SavedPosts.isNumeric(id)) {
                long value = PhpValues.toLong(id);
                if (value > 0) {
                    ids.add(PostId.of(value));
                }
            }
        }
        return ids;
    }

    /** The post a {@code ref} names, as {@code get_post} reads a saved value; empty when it names none. */
    private static Optional<PostId> named(JsonNode ref, RenderScope scope) {
        if (!PhpValues.truthy(ref)) {
            return scope.currentPost().map(RenderPost::id);
        }
        if (!SavedPosts.isNumeric(ref)) {
            return Optional.empty();
        }
        long id = PhpValues.toLong(ref);
        return id > 0 ? Optional.of(PostId.of(id)) : Optional.empty();
    }

    /** The newest published menu's blocks, else the page list (see the class). */
    private static List<Block> fallback(BlockRenders renders, Posts posts) {
        List<PostSnapshot> newest = posts.query(PostQuery.builder()
                        .types(MENU_TYPE)
                        .statuses("publish")
                        .orderBy(OrderKey.DATE, false)
                        .orderBy(OrderKey.ID, false)
                        .perPage(1)
                        .noFoundRows(true)
                        .build())
                .posts();
        if (newest.isEmpty()) {
            return menuBlocks(WOULD_BE_CREATED, PAGE_LIST, renders);
        }
        PostSnapshot menu = newest.get(0);
        String content = named(renders.parseBlocks(menu.content())).isEmpty() ? PAGE_LIST : menu.content();
        return menuBlocks(menu, content, renders);
    }

    /** {@code content} of {@code menu} after the block-hooks pass for it, parsed, without the free text. */
    private static List<Block> menuBlocks(PostSnapshot menu, String content, BlockRenders renders) {
        return named(renders.parseBlocks(renders.applyBlockHooks(content, menu)));
    }

    /** The blocks of {@code blocks} that have a name. */
    private static List<Block> named(List<Block> blocks) {
        List<Block> named = new ArrayList<>(blocks.size());
        for (Block block : blocks) {
            if (block.name() != null) {
                named.add(block);
            }
        }
        return named;
    }

    /**
     * A legacy colour: {@code legacy} written to {@code custom} when it is set (even to {@code ""}) and no
     * {@code named} colour is set (an empty one counts as set).
     */
    private static void legacyColour(ObjectNode attributes, String named, String legacy, String custom) {
        JsonNode value = attributes.get(legacy);
        JsonNode namedValue = attributes.get(named);
        if (value != null && !value.isNull() && (namedValue == null || namedValue.isNull())) {
            attributes.set(custom, value);
        }
    }

    /**
     * The menu WordPress creates when it finds none, as the block-hooks pass reads it: a published
     * {@code wp_navigation} with no meta (the pass reads only the type and the meta). It is never stored.
     */
    private static final PostSnapshot WOULD_BE_CREATED = new PostSnapshot(
            PostId.of(Long.MAX_VALUE),
            SiteId.of(1),
            MENU_TYPE,
            "publish",
            "navigation",
            "Navigation",
            PAGE_LIST,
            "",
            Optional.empty(),
            Optional.empty(),
            0,
            Optional.empty(),
            Instant.EPOCH,
            Instant.EPOCH,
            "closed",
            "closed",
            "",
            false,
            "",
            Map.of(),
            0);
}
