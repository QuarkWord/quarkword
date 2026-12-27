package org.quarkword.coreblocks.runtime.blocks;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.quarkword.blocks.BlockInstance;
import org.quarkword.blocks.BlockRenderContext;
import org.quarkword.blocks.BlockRenderer;
import org.quarkword.blocksrender.BlockRenders;
import org.quarkword.blocksrender.RenderChains;
import org.quarkword.blocksrender.RenderScope;
import org.quarkword.blocksrender.TemplatePartFiles;
import org.quarkword.blocksrender.ThemeSupports;
import org.quarkword.blocksrender.supports.BlockWrapper;
import org.quarkword.core.PostId;
import org.quarkword.core.theme.ThemeTermNames;
import org.quarkword.core.theme.Themes;
import org.quarkword.lib.wpblocks.Block;
import org.quarkword.lib.wphtml.HtmlTagProcessor;
import org.quarkword.posts.NavigationFallbacks;
import org.quarkword.posts.PostLookups;
import org.quarkword.posts.PostSnapshot;
import org.quarkword.posts.Posts;
import org.quarkword.taxonomy.Terms;
import org.quarkword.taxonomy.ThemeTermPosts;

/**
 * {@code core/navigation}, as WordPress's render callback writes it: {@code <nav wrapper>inner</nav>}, with the
 * responsive container around the inner markup when the navigation is responsive.
 *
 * <ul>
 *   <li>The blocks come from {@link NavigationSources}: a menu its {@code ref} names, its own inner blocks, or the
 *       fallback, which writes nothing to the database. A {@code ref} naming a published post of another type writes
 *       nothing at all (its name is still counted, unless the post's blocks hold a navigation, which WordPress's
 *       guard stops); one naming no post writes the navigation with no blocks. Past the request's render budget
 *       ({@link BlockRenders#withinRenderBudget}, blocks-render D11) a navigation whose blocks come from a post (a menu
 *       or the fallback) writes nothing.
 *   <li>A navigation whose blocks hold a {@code core/navigation} at any depth writes nothing and counts no name
 *       (WordPress's only nesting guard), so a menu naming itself and an inline navigation inside another stop there.
 *       For its own inner blocks, a navigation inside a synced pattern among them counts too
 *       ({@link NavigationSources#holdsNavigationOnceRendered}).
 *   <li>The posts the menu's post-type links and submenus name are read in one go before the blocks render, as
 *       WordPress primes them.
 *   <li>The name ({@link NavigationNames}) is counted before the blocks render, and is written as the {@code <nav>}'s
 *       {@code aria-label} when it is not empty. A navigation inside an overlay template part takes its name
 *       uncounted and is written as a {@code <div>}.
 *   <li>Its own inner blocks render once, as the block's own instances (WordPress renders them twice and keeps the
 *       second output, core-blocks D78; {@link SubmenuColors#noteDiscardedRender} keeps the trace of the discarded
 *       render it reads). Blocks read from a menu or made by the fallback render with the navigation's attributes as
 *       their only available context ({@link NavigationSources#context}), as WordPress gives them: no {@code postId}.
 *   <li>Each block's output that is not empty as PHP reads it is wrapped in
 *       {@code <li class="wp-block-navigation-item">} for {@code core/site-title}, {@code core/site-logo} and
 *       {@code core/social-links}. Outputs holding an {@code <li>} tag anywhere are grouped in
 *       {@code <ul wrapper>} lists, the wrapper with the class {@code wp-block-navigation__container} and the
 *       navigation's own classes and style ({@link NavigationMarkup}) first: a list opens before such an output,
 *       closes before one without (an empty one included) and at the end.
 *   <li>A responsive navigation ({@link NavigationMarkup#responsive}) writes the navigation's directives on the
 *       {@code <nav>} and writes the responsive container, whose
 *       {@code modal-N} id is taken after the blocks have rendered. Its {@code overlay} attribute ({@code slug} or
 *       {@code theme//slug}, the active theme only, or the stylesheet the active theme declares itself compatible
 *       with, which counts as the active stylesheet) names a template part ({@link TemplateParts#find}) whose content,
 *       after {@code shortcode_unautop} and {@code do_shortcode}, is parsed: its blocks with a name render with the
 *       navigation's attributes as their context, every navigation among them at any depth as a non-responsive one
 *       inside the overlay. When that output is not empty as PHP reads it, it is written in the container instead of
 *       the overlay colours.
 *   <li>An interactive navigation ({@link NavigationInteractivity}: responsive, or with submenus that open on click or
 *       show their icon) queues the navigation's script module; with submenus, its list markup gets the submenu
 *       directives ({@link SubmenuDirectives}). A menu's or the fallback's submenus are read before its blocks render,
 *       the block's own blocks' both before and after they render (WordPress reads them between its two renders),
 *       so a navigation among them sees the flag their submenus set, and one that has submenus counts.
 * </ul>
 */
@ApplicationScoped
public class NavigationRenderer implements BlockRenderer {

    static final String NAME = NavigationSources.NAVIGATION;

    private static final Set<String> LISTABLE = Set.of("core/site-title", "core/site-logo", "core/social-links");

    /** The attribute WordPress gives the navigations of an overlay template part. */
    private static final String WITHIN_OVERLAY = "_isWithinOverlayTemplatePart";

    private final BlockRenders renders;
    private final BlockWrapper wrapper;
    private final Posts posts;
    private final NavigationFallbacks fallbacks;
    private final PostLookups lookups;
    private final RenderChains chains;
    private final ThemeSupports theme;
    private final Themes themes;
    private final TemplateParts.Sources parts;

    @Inject
    public NavigationRenderer(
            BlockRenders renders,
            BlockWrapper wrapper,
            Posts posts,
            NavigationFallbacks fallbacks,
            PostLookups lookups,
            RenderChains chains,
            ThemeSupports theme,
            Themes themes,
            Terms terms,
            ThemeTermPosts themePosts,
            TemplatePartFiles files) {
        this.renders = Objects.requireNonNull(renders, "renders");
        this.wrapper = Objects.requireNonNull(wrapper, "wrapper");
        this.posts = Objects.requireNonNull(posts, "posts");
        this.fallbacks = Objects.requireNonNull(fallbacks, "fallbacks");
        this.lookups = Objects.requireNonNull(lookups, "lookups");
        this.chains = Objects.requireNonNull(chains, "chains");
        this.theme = Objects.requireNonNull(theme, "theme");
        this.themes = Objects.requireNonNull(themes, "themes");
        this.parts = new TemplateParts.Sources(posts, terms, themePosts, files, renders, List.of());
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
        RenderScope scope = renders.scope();
        List<Block> own = context.block()
                .map(BlockInstance::parsedBlock)
                .map(Block::innerBlocks)
                .orElse(List.of());
        SubmenuColors.noteDiscardedRender(own, scope);
        ObjectNode saved = context.attributes();
        ObjectNode attributes = NavigationSources.context(saved);
        NavigationSources.Sources sources =
                NavigationSources.of(context, attributes, scope, renders, fallbacks, lookups);
        boolean withinOverlay = PhpValues.truthy(attributes.get(WITHIN_OVERLAY));
        boolean responsive = NavigationMarkup.responsive(attributes);
        if (sources instanceof NavigationSources.Nothing nothing) {
            // WordPress writes the post in the navigation, after its nesting guard: a post whose blocks hold a
            // navigation writes nothing there either; otherwise its submenus (the request's flag), its script module,
            // its name and its modal id are taken all the same
            List<Block> postBlocks = nothing.refPost()
                    .map(post -> renders.parseBlocks(renders.applyBlockHooks(post.content(), post)))
                    .orElse(List.of());
            if (NavigationSources.holdsNavigation(postBlocks)) {
                return "";
            }
            interactive(
                    attributes, NavigationInteractivity.of(scope).hasSubmenus(postBlocks, posts), responsive, scope);
            String name = name(saved, nothing.refPost(), scope);
            if (!withinOverlay) {
                NavigationNames.of(scope).unique(name);
            }
            if (responsive) {
                scope.uniqueId("modal-");
            }
            return "";
        }
        List<Block> blocks = List.of();
        boolean inline = false;
        Optional<PostSnapshot> refPost = Optional.empty();
        if (sources instanceof NavigationSources.Blocks found) {
            blocks = found.blocks();
            inline = found.inline();
            refPost = found.refPost();
        }
        if (!inline && !renders.withinRenderBudget()) {
            // a menu read from a post, past the request's render budget (blocks-render D11)
            return "";
        }
        boolean nested = inline
                ? NavigationSources.holdsNavigationOnceRendered(blocks, scope, renders)
                : NavigationSources.holdsNavigation(blocks);
        if (nested) {
            return "";
        }
        Set<PostId> linked = NavigationSources.linkedPosts(blocks);
        if (!linked.isEmpty()) {
            scope.primePosts(linked);
        }
        String name = name(saved, refPost, scope);
        if (!withinOverlay) {
            name = NavigationNames.of(scope).unique(name);
        }
        String classes = NavigationMarkup.classes(attributes, responsive);
        String styles = NavigationMarkup.styles(attributes);
        Map<String, String> list = new LinkedHashMap<>();
        list.put("class", "wp-block-navigation__container " + classes);
        list.put("style", styles);
        String container = wrapper.attributes(list);
        // a menu's or the fallback's submenus are read before its blocks render; WordPress has rendered the block's
        // own blocks once already when it reads them (core-blocks D78), so their own submenus set the flag before the
        // render here, and the flag a navigation among them sets counts too: they are read again after it
        NavigationInteractivity interactivity = NavigationInteractivity.of(scope);
        boolean hasSubmenus = false;
        boolean interactive = false;
        if (!inline) {
            hasSubmenus = interactivity.hasSubmenus(blocks, posts);
            interactive = interactive(attributes, hasSubmenus, responsive, scope);
        } else {
            // WordPress reads the own blocks' submenus between its two renders of them, so the render it keeps (the
            // one here) already sees the flag they set: a navigation nested among them is interactive by it
            interactivity.hasSubmenus(blocks, posts);
        }
        String inner = inner(context, blocks, inline, attributes, container);
        if (inline) {
            hasSubmenus = interactivity.hasSubmenus(blocks, posts);
            interactive = interactive(attributes, hasSubmenus, responsive, scope);
        }
        if (hasSubmenus && interactive) {
            inner = SubmenuDirectives.add(inner, NavigationInteractivity.hover(attributes));
        }
        Map<String, String> nav = new LinkedHashMap<>();
        nav.put("class", classes);
        nav.put("style", styles);
        if (!name.isEmpty()) {
            nav.put("aria-label", name);
        }
        String tag = withinOverlay ? "div" : "nav";
        StringBuilder out = new StringBuilder("<").append(tag).append(' ').append(wrapper.attributes(nav));
        if (responsive) {
            String modalId = scope.uniqueId("modal-");
            Optional<NavigationMarkup.Overlay> overlay = overlay(attributes);
            out.append(NavigationMarkup.NAV_DIRECTIVES)
                    .append('>')
                    .append(NavigationMarkup.responsiveContainer(attributes, inner, modalId, overlay));
        } else {
            out.append('>').append(inner);
        }
        return out.append("</").append(tag).append('>').toString();
    }

    /** Whether the navigation is interactive; an interactive one queues the navigation's script module. */
    private static boolean interactive(
            ObjectNode attributes, boolean hasSubmenus, boolean responsive, RenderScope scope) {
        boolean interactive = NavigationInteractivity.interactive(attributes, hasSubmenus, responsive);
        if (interactive) {
            scope.assets().enqueueScriptModule(NavigationMarkup.VIEW_MODULE);
        }
        return interactive;
    }

    /**
     * The navigation's name before counting: from the published post {@code ref} names, which the sources read already
     * ({@code refPost}) unless a legacy {@code navigationMenuId} took the place of {@code ref} for the blocks.
     */
    private String name(ObjectNode saved, Optional<PostSnapshot> refPost, RenderScope scope) {
        Optional<String> label = NavigationNames.label(saved);
        if (label.isPresent()) {
            return label.get();
        }
        if (!saved.has("ref")) {
            return "";
        }
        Optional<PostSnapshot> post = saved.has("navigationMenuId")
                ? NavigationNames.publishedRef(saved.get("ref"), scope, lookups)
                : refPost;
        return post.map(PostSnapshot::title).orElse("");
    }

    /**
     * The overlay template part as navigation writes it in its container, when its {@code overlay} attribute names a
     * part of the active theme whose rendered blocks are not empty as PHP reads them (see the class).
     */
    private Optional<NavigationMarkup.Overlay> overlay(ObjectNode attributes) {
        JsonNode value = attributes.get("overlay");
        if (value == null || !value.isTextual() || !PhpValues.truthy(value)) {
            return Optional.empty();
        }
        String stylesheet = theme.stylesheet();
        String partTheme = stylesheet;
        String slug = value.textValue();
        int split = slug.indexOf("//");
        if (split >= 0) {
            partTheme = slug.substring(0, split);
            slug = slug.substring(split + 2);
        }
        Optional<String> compatibleWith = themes.active().theme().compatibleWith();
        if (!TemplateParts.namesActiveTheme(partTheme, stylesheet, compatibleWith)) {
            return Optional.empty();
        }
        Optional<TemplateParts.Part> part =
                TemplateParts.find(stylesheet, slug, parts.withThemes(ThemeTermNames.of(stylesheet, compatibleWith)));
        if (part.isEmpty()) {
            return Optional.empty();
        }
        StringBuilder html = new StringBuilder();
        for (Block block :
                renders.parseBlocks(chains.expandShortcodes(part.get().content()))) {
            if (block.name() != null) {
                html.append(renders.render(withinOverlay(block), attributes, true));
            }
        }
        if (html.isEmpty() || html.toString().equals("0")) {
            return Optional.empty();
        }
        return Optional.of(NavigationMarkup.overlay(html.toString()));
    }

    /**
     * {@code block} with every {@code core/navigation} in it, at any depth, made a non-responsive navigation inside an
     * overlay ({@code overlayMenu: never}, {@code _isWithinOverlayTemplatePart: true}); the text between inner blocks
     * kept. Iterative; a block without such a navigation below it is kept as it is.
     */
    static Block withinOverlay(Block block) {
        record Frame(Block block, List<Block> done) {}
        Deque<Frame> stack = new ArrayDeque<>();
        stack.push(new Frame(block, new ArrayList<>()));
        Block result = block;
        while (!stack.isEmpty()) {
            Frame top = stack.peek();
            List<Block> inner = top.block().innerBlocks();
            if (top.done().size() < inner.size()) {
                stack.push(new Frame(inner.get(top.done().size()), new ArrayList<>()));
                continue;
            }
            stack.pop();
            Block built = top.block();
            for (int i = 0; i < inner.size(); i++) {
                if (top.done().get(i) != inner.get(i)) {
                    built = built.withInnerContent(top.done(), built.innerContent());
                    break;
                }
            }
            if (NAME.equals(built.name())) {
                built = built.withAttribute("overlayMenu", TextNode.valueOf("never"))
                        .withAttribute(WITHIN_OVERLAY, BooleanNode.TRUE);
            }
            if (stack.isEmpty()) {
                result = built;
            } else {
                stack.peek().done().add(built);
            }
        }
        return result;
    }

    /** The blocks' outputs, the listable ones in items, grouped in container lists. */
    private String inner(
            BlockRenderContext context, List<Block> blocks, boolean inline, ObjectNode attributes, String container) {
        List<String> names = new ArrayList<>();
        List<String> outputs = new ArrayList<>();
        if (inline) {
            for (BlockInstance block :
                    context.block().map(BlockInstance::innerBlocks).orElse(List.of())) {
                names.add(block.parsedBlock().name());
                outputs.add(block.render());
            }
        } else {
            for (Block block : blocks) {
                names.add(block.name());
                outputs.add(renders.render(block, attributes, true));
            }
        }
        StringBuilder out = new StringBuilder();
        boolean open = false;
        for (int i = 0; i < outputs.size(); i++) {
            String output = outputs.get(i);
            String name = names.get(i);
            if (name != null && LISTABLE.contains(name) && !output.isEmpty() && !output.equals("0")) {
                output = "<li class=\"wp-block-navigation-item\">" + output + "</li>";
            }
            boolean item = new HtmlTagProcessor(output).nextTag("LI");
            if (item && !open) {
                out.append("<ul ").append(container).append('>');
                open = true;
            } else if (!item && open) {
                out.append("</ul>");
                open = false;
            }
            out.append(output);
        }
        if (open) {
            out.append("</ul>");
        }
        return out.toString();
    }
}
