# QuarkWord Blocks Render

WordPress's content rendering for QuarkWord: the block pipeline (`do_blocks`, `render_block`), the `the_content`,
`the_title`, `the_excerpt` and `get_the_excerpt` chains, the core shortcodes, `wp_filter_content_tags`, and the
per-request render scope with its counters, style stores and collected assets. Callers (the REST API's `rendered`
fields, the front page) reach it only through the core filter SPIs and the blocks SPIs: an application gets WordPress's
rendering by adding this module, and behaves as before without it.

## Coordinates

```xml
<dependencyManagement>
  <dependencies>
    <dependency>
      <groupId>org.quarkword</groupId>
      <artifactId>quarkword-bom</artifactId>
      <version>${quarkword.version}</version>
      <type>pom</type>
      <scope>import</scope>
    </dependency>
  </dependencies>
</dependencyManagement>

<dependency>
  <groupId>org.quarkword</groupId>
  <artifactId>quarkword-blocks-render</artifactId>
</dependency>
```

The extension (capability `org.quarkword.blocks-render`) brings `quarkword-core`, `quarkword-blocks`,
`quarkword-posts`, `quarkword-oembed`, `quarkword-outbound` and the libraries lib-wp-blocks, lib-wp-formatting,
lib-wp-shortcode, lib-wp-style-engine, lib-wp-html, lib-wp-kses and lib-php-serialize. `quarkword-media` is optional:
with it, attachments render (galleries, players, srcsets); without it, the renderer sees no attachment. The API lives
in `org.quarkword.blocksrender`, the implementation in `org.quarkword.blocksrender.runtime`.

## Usage

Add the dependency above to an application that has the REST API (`quarkword-rest-wp-v2`) or the front page
(`quarkword-front`): their `rendered` fields and pages then run WordPress's chains, with nothing else to configure.
Without the module they keep their unrendered behaviour. The chains are beans, so an application extends them as a
WordPress plugin would hook them: a `ShortcodeProvider` is `add_shortcode`, a `BlockOutputFilter` is a `render_block`
callback (with `@ForBlock`, `render_block_{name}`), and `@Priority` places a bean at a WordPress priority:

```java
@ApplicationScoped
public class YearShortcode implements ShortcodeProvider {

    @Override
    public Map<String, ShortcodeHandler> shortcodes() {
        return Map.of("year", (shortcode, context) -> shortcode.attributes().get("of").orElse("2026"));
    }
}

@ApplicationScoped
@ForBlock("core/paragraph")
@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 10 - 50)
public class LeadParagraph implements BlockOutputFilter {

    @Override
    public String filter(String content, Block parsed, BlockInstance block, RenderScope scope) {
        if (!block.attributes().path("lead").asBoolean(false)) {
            return content;
        }
        var tags = new HtmlTagProcessor(content);
        if (tags.nextTag("p")) {
            tags.addClass("is-lead");
        }
        return tags.getUpdatedHtml();
    }
}
```

`Since [year] -- or [year of="1999"]` then renders as `<p>Since 2026 &#8212; or 1999</p>`, and a paragraph block
with `"lead":true` gets `class="is-lead"` (`ReadmeExampleTest`). `WordPressPriority.BASE - SUB_ORDERS * p - sub` is
WordPress's priority `p` (higher `@Priority` runs first; `sub` orders the callbacks of one priority, WordPress's
registration order, and `WordPressPriority.of(p, sub)` computes it in code). The module's own beans take the
positions WordPress's callbacks have (see "WordPress mapping"), so a bean at `(10, 50)` runs after every core
callback of priority 10. The other filter SPIs are `BlockPreRender` (`pre_render_block`), `BlockDataFilter`
(`render_block_data`) and `BlockContextFilter` (`render_block_context`), described in "The block pipeline". A caller
of the chains (rest-wp-v2, front, or an application's own page) runs them inside a request, or inside
`ScopeAccess.run(work)`, as `Filters.apply(Filters.ordered(beans), html, (filter, value) -> filter.apply(value, ctx))`
with a core `RenderContext` that names the site, the post, whether the page is secure and the visitor's post password.

Inject the scope and the theme views where a renderer or a block support needs them:

```java
@Inject
RenderScope scope;         // one per request: wp_unique_id counters, style stores, collected assets, the current post

@Inject
GlobalSettings settings;   // wp_get_global_settings() / wp_get_global_styles(): settings.setting("spacing", "blockGap")

@Inject
ThemeSupports theme;       // current_theme_supports: theme.has("html5", "caption")
```

- `RenderScope` (`@RequestScoped`) holds what WordPress keeps per PHP request: `uniqueId(prefix)` is `wp_unique_id`
  (one counter for every prefix, from 1), `uniquePrefixedId(prefix)` is `wp_unique_prefixed_id` (one counter per
  prefix), `nextGalleryInstance()`, `styleStores()`, `assets()`, `contentMedia()`, `currentPost()` and
  `withPost(post, work)` (the global `$post`, restored afterwards), `blockToRender()` and `scriptDebug()`, and the
  request state the core renderers keep in WordPress's statics (see "Request state and the shared chains"). Outside a
  request context, `ScopeAccess.run(work)` gives the outermost call a fresh scope that nested calls share, and
  `ScopeAccess.current()` finds it.
- `GlobalSettings` answers the merged theme.json data the block supports read. With the global styles module
  (`quarkword-global-styles`) it is that module's bean: each site's settings and styles resolved from WordPress's
  defaults, the block types, the active theme and the site's user global styles. Without it the default bean
  (`ClassicGlobalSettings`) holds WordPress 7.1.3's values for a classic theme without theme.json
  (`themeHasThemeJson()` false): the twelve-colour palette, the gradients, duotone presets, font and spacing sizes,
  root `styles.spacing.blockGap` of `24px`, and no `settings.spacing.blockGap`, `position`, `layout` or `viewport`.
- `ThemeSupports` answers `current_theme_supports` and `get_theme_support` (`support(feature, key)`) for the current
  site's active theme, read from core's `Themes` on every call, with its content width, stylesheet and kind. Without
  a theme module that is core's synthetic theme (`quarkword.theme.synthetic.*`, core's README), which by default
  declares nothing, as a WordPress theme without `add_theme_support` calls: no `html5`, `responsive-embeds`,
  `align-wide` or `post-thumbnails`, no content width, the stylesheet `quarkword`, a classic theme.
  `appearance-tools` is not configurable and answers false: the global settings bean would not follow it, so it waits
  for a theme-backed bean.
- `StyleRegistry` answers which style handles are registered (`wp_styles()->registered`): `RenderScope.assets()`
  queues a style handle only when the registry knows it, as `wp_enqueue_style` drops a handle nobody registered. The
  default bean (`AllHandlesStyleRegistry`) knows every handle; the core blocks module replaces it with the handles
  WordPress registers for its core blocks. A handle registered without a stylesheet (`wp-block-query`,
  `wp-block-shortcode`) is queued and prints nothing, as in WordPress; a handle enqueued before an `addInlineStyle`
  registers it joins the queue then, at its end, as WordPress queues it at registration. `dequeueStyle` takes a handle
  out of the queue (`wp_dequeue_style`): a block that keeps its own type's handle out, as the Query block does when
  it is not interactive, calls it from an output filter of its block, after the pipeline queued the type's handles. A
  render outside a request (`ScopeAccess.run`) queues against the application's `StyleRegistry` too, as every
  WordPress process registers the same handles at `init`. Without the theme module nothing prints `<link>` or
  `<script>` tags (D6).
- `StyleSource` answers where a registered style's stylesheet is, as `wp_register_style` holds it: its `src` (an
  absolute URL or a path from the site's root; none for a handle registered without one), its dependencies, its
  `ver`, its `media` and the file the head may print inline (its size and, read on demand, its text). The core blocks
  module answers WordPress's own handles and the theme module the styles a theme declares; the theme module prints
  the style queue through them. Nothing in this module asks a source.
- The configuration is described under "Configuration".

A renderer renders blocks of its own through `BlockRenders` (`@ApplicationScoped`), as WordPress's core renderers do,
and its block instance renders itself again with `BlockInstance.render()`:

```java
@ApplicationScoped
public class PostListRenderer implements BlockRenderer {

    @Inject
    BlockRenders renders;

    List<RenderPost> posts = List.of(); // the posts to list, from a query

    @Override
    public String blockName() {
        return "acme/post-list";
    }

    @Override
    public boolean skipInnerBlocks() {
        return true;
    }

    @Override
    public String render(BlockRenderContext context) {
        BlockInstance block = context.block().orElseThrow();
        StringBuilder items = new StringBuilder();
        for (RenderPost post : posts) {
            ObjectNode item = JsonNodeFactory.instance.objectNode()
                    .put("postId", post.id().value())
                    .put("postType", post.type());
            items.append("<li>")
                    .append(renders.withLoopPost(post, () -> renders.renderInner(block, item)))
                    .append("</li>");
        }
        return "<ul>" + items + "</ul>";
    }
}
```

Each item renders the block's inner blocks again with the post's `postId` and `postType` in their context and the
post as the current post, as post-template does with `the_post()`: blocks that read the context and blocks that read
the global post (post-title, post-content) see the same post (`ReadmeExampleTest`). A real post loop also passes the
`LoopItem` of its query and calls `resetPostData()` after its last item (see "Loop items and the post data"). As in
WordPress, the item's blocks get only that: the context the list block and its ancestors provide (`queryId`, `query`) is
not passed on.

- `instance(parsed, availableContext)` is `new WP_Block(parsed, availableContext)`: the parsed block as given, with
  exactly that context available. Its render runs no `pre_render_block`, `render_block_data` or
  `render_block_context` bean for the block itself; its inner blocks get them, and the output filters run as for any
  block. `render(parsed, availableContext, dynamic)` renders such an instance at once.
- `renderInner(block, overrides)` renders the inner blocks of a block again, in its saved markup, as post-template
  renders one item: a `core/null` copy of the block, not dynamic, with an empty available context, while `overrides`
  go into the context of every block rendered meanwhile before the `BlockContextFilter` beans run (WordPress's
  `render_block_context` callback at priority 1), whether a block's type uses the keys or not. A loop nested in an
  item puts its overrides over the outer ones, and a top-level block of a `doBlocks` run inside the item keeps only
  the keys it uses. With an outer block providing `qw/outer` and the loop providing `qw/q`, a probe using `qw/q`,
  `qw/outer` and `postId` sees `{"postId":10,"postType":"post"}` in the item for post 10, as a php run of
  WordPress 7.1.3 shows (`BlockRendersTest`).
- `parseBlocks(content)` is `parse_blocks` as the pipeline parses: the parser's limits, the render depth left as the
  nesting cap inside a render (a refusal there gives no blocks), and the `0` chunks WordPress's parser drops dropped.
  Parse with it, not with lib-wp-blocks directly, before rendering a list of blocks through `instance`.
- `doBlocks(content)` is `do_blocks` as a renderer calls it on content it read (a synced pattern, a pattern, a
  template part): parsed as `parseBlocks` parses, each top-level block rendered for the scope's current post, the
  outputs joined. It runs no content filter and changes neither the current post nor the post data. Inside a render
  it is a re-entry (32 levels of the request's render depth); content the parser refuses renders as `""`, inside a
  render or not.
- `applyBlockHooks(content, post)` is the block-hooks pass WordPress runs over a post's content before rendering it
  (`apply_block_hooks_to_content_from_post_object`), as `BlockHooksFilter` runs it: wrapped as `core/block` for a
  `wp_block`, `core/navigation` for a `wp_navigation`, else `core/post-content` (a `wp_template_part` included).
  `applyBlockHooksToTemplatePart(content, part)` is the pass WordPress runs when it reads a template part: a database
  part (`get_block_template`, `part` its post) or a theme's file part (`get_block_file_template`, no post, over the
  file's stored markup): wrapped as `core/template-part`, with the hooked types written onto their anchors (see "The
  block-hooks pass"). `applyBlockHooksToTemplate(content, template)` is the pass `get_block_templates` runs over a
  block template, a database row (`template` its post) or a theme's template file (no post): no wrapper, the types
  written onto their anchors, so a type hooked around `core/post-content` lands there as around any block. No wrapper
  stands for the template, so the row's `_wp_ignored_hooked_blocks` meta is not read: it changes nothing in WordPress
  either. `applyBlockHooksToPattern(content)` is the pass the pattern registry runs over a registered pattern: no
  post, no wrapper, the types written onto their anchors, and the blocks written back as WordPress writes a pattern
  it decoded itself (an empty attribute object as `[]`). They read only the post's type and meta; content the parser
  refuses comes back as given.
- `withLoopPost(post, item, work)` is one loop item, `the_post()`: the post is `RenderScope.currentPost()` and
  `RenderScope.loopItem()` is `item` for the duration, both restored afterwards. `LoopItem` names the query that set
  the item up: `LoopItem.mainLoop()` for the main query (the main loop, and an inherit post-template outside it, which
  loops over the main query itself), `LoopItem.mainQueryClone()` for an inherit post-template inside the main loop
  (`scope.inTheLoop()`), which loops over a clone of the main query, and `LoopItem.secondary(scope.inTheLoop())` for
  a custom post-template's or latest-posts' query.
  `withLoopPost(post, work)` is `withLoopPost(post, LoopItem.mainLoop(), work)`. The item also sets the post data
  (see "Loop items and the post data"), which is not restored when the item ends.
- `resetPostData()` is `wp_reset_postdata()`, which a post loop calls when it ends, and `setupPostData(previous)` is
  the global `setup_postdata(previous)` latest-posts calls after its list. Both change only the post data.
- `scope()` is the request's `RenderScope`, the one every render of the request shares: renderers, block filters and
  shortcode handlers reach the request's counters, slots, assets and posts through it. Outside a request context it
  is the scope of the outermost render (or `ScopeAccess.run`) the call is nested in; with neither it throws.
- `BlockInstance.render()` and `render(dynamic)` (`WP_Block::render`) render the instance again as it is prepared;
  every call renders anew, so ids and counters advance.

Every block render of a request counts against one depth, `quarkword.blocks-render.max-depth` levels (default 512),
whoever starts it: a nested block takes one level, held from before its block filters run until its render ends, and
a render started from inside a render (a renderer's or a block filter's own `Pipeline.doBlocks`,
`BlockInstance.render`, a `BlockRenders` call) takes 32, so sixteen re-entries fit the default; real content re-enters
six to eight times (template, template part, query, post template, post content, synced pattern, a nested loop). A
render past the limit gives `""` and logs one warning per request,
`QuarkWord: block rendering stopped at the depth limit of N levels`; a renderer's `doBlocks` parses with the levels left
as its nesting cap and renders content the parser refuses there as `""`. So a post that reaches itself through
renderers (a synced pattern holding a post-content block for its own post, a template part including itself, inside
loops) renders with the recursive part empty, within a 1 MB worker stack (D11).

Why 32: a re-entry puts the renderer's frames, the API's, the content chain's and its data reads on the stack, and
code that has not been compiled yet (the first requests after start-up) uses interpreted frames several times larger
than compiled ones. Measured on a fresh JVM that only interprets (`-Xint`), sixteen re-entries of the test renderers
need between 128 KB and 192 KB of stack; with a modest content chain (40 more frames per re-entry), 64 re-entries
already needed 512 to 768 KB, and with 120 more frames they overflowed 1 MB. `DepthBudgetTest` runs the self-rendering
case cold on 512 KB and 1 MB threads, so the default keeps at least half of a 1 MB worker stack spare.

The block supports have SPIs of their own in `org.quarkword.blocksrender.supports`; the module ships a default bean
for each, and an application or a theme module replaces one by declaring its own bean:

- `BlockWrapper` is `get_block_wrapper_attributes`: a dynamic block's renderer injects it and writes its wrapper
  tag's attributes with it (see "Block supports: the wrapper path").
- `WrapperSupport` is one support of WordPress's `WP_Block_Supports` registry with an `apply` callback: every bean is
  asked by `BlockWrapper`, in `@Priority` order (the module's take 1100 down to 100, so a bean of priority 450 runs
  between spacing and dimensions).
- `FluidTypography` is `wp_get_typography_font_size_value`, `wp_get_typography_value_and_unit` and
  `wp_get_computed_fluid_typography_value` on the request's global settings; the typography supports and the
  block-level presets call it for every font size they print. The default bean hands the request's settings to the
  theme.json library's `FluidTypography` (`libs/wp-theme-json`), which computes the sizes, and logs WordPress's
  notices at debug level with the preset's slug. A list or an object as a preset's `size` gives no value. A preset
  WordPress answers before reading the settings (no `size`, an empty one, or `fluid` set to `false`) is answered
  outside a render scope too; any other needs the request's scope.
- `ViewportMediaQueries` is `WP_Theme_JSON::get_viewport_media_queries`: the theme's `settings.viewport` breakpoints
  (or 480px and 782px) as the media queries the responsive layouts, block visibility and block states use.
- `RegisteredBlockStyles` is `WP_Block_Styles_Registry`: the layout support asks it whether a block's `is-style-*`
  variation is registered before taking that variation's `blockGap` as the gap fallback, and the pipeline asks it once
  per request for the inline CSS of each block type that renders (`inlineStyles`, none by default). WordPress's
  registry holds what theme code, plugins and style partials register, never a type's `block.json` styles, so the
  default registers nothing; the theme module replaces it with the active theme's declared block styles and the
  styles its style partials register.
- `BlockStyleVariationCss` renders one block style variation instance's stylesheet; the shipped `NoVariationCss`
  answers `""`; the global styles module (`quarkword-global-styles`) replaces it with the theme.json library's
  instance stylesheets (D33 without it).

The supports that run while a block renders are `BlockOutputFilter`, `BlockDataFilter` and `BlockPreRender` beans at
WordPress's priority 10, each at the sub-order of its WordPress callback, named by the constants of `SupportOrder`
(`org.quarkword.blocksrender.runtime.supports`, see "WordPress mapping"). Each constant is the constant expression
`WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * 10 - sub`, so it can stand in an annotation
(`@Priority(SupportOrder.LAYOUT)`), and equals `WordPressPriority.of(10, sub)` in code. The sub-orders of one hook are
consecutive, as WordPress's callbacks are: a bean that should run after every support, as a plugin's
`render_block` callback added at priority 10 does, takes `@Priority(SupportOrder.STATES - 1)` or a later sub-order; a
bean that should run before them takes a priority below 10 (a higher `@Priority`); two beans of the same value run in
the order of their fully qualified class names.

### Request state and the shared chains

Everything WordPress keeps in a static or a global for one PHP request is held by the request's `RenderScope`, never
in a static field or an application-scoped bean, so two requests rendering at the same moment, on one site or two,
never see each other's ids, guards, caches or interactivity state (`RenderScopeStateDbTest`):

- `renderContext()` is the render context of the request's outer render: the first context a render or a chain step
  of the request is given (the page's `the_content`, a REST field, a `Pipeline.doBlocks` call); the contexts
  `RenderChains` derives for loop items never replace it. Only its site, scheme, host and post-password verdicts are
  the request's (the verdicts come from the visitor's post-password cookie, and in a REST request also from its
  `password` parameter); its post and main-loop flag are the first render's, so a renderer takes its post from its
  own block context and `currentPost()`. Before any render it is a context for the request's current site with
  nothing else known. `noteRenderContext(ctx)` notes a context as a render does, so a page notes its own before its
  blocks render.
- `startHeader()` is `do_action('get_header')` for the request and `headerStarted()` tells whether it ran;
  `mainLoopStarted()` tells whether a loop item that moves the main query has run (WordPress's
  `$wp_query->before_loop` turned false). The theme module starts the header before a Qute template renders.
  `startFooter()` is `do_action('get_footer')` and `footerStarted()` tells whether it ran; the theme module marks it
  once a Qute page's body is done.
- `inTheLoop()` is `in_the_loop()`: the `inTheLoop` of the innermost running loop item (`loopItem()`), false outside
  any. It answers for the main query: true in its items and in an inherit loop's items, and in a secondary query's
  item what it was around the item.
- `postDataPost()` is the post WordPress's post data globals hold (`setup_postdata`'s post, which also sets
  `$authordata`): the last loop item's post, which stays set up after the item ends, or the post `resetPostData()` or
  `setupPostData(previous)` set up; empty until one of them runs in the request. It is read-only and, unlike
  `currentPost()`, not restored when a block ends.
- `uniqid(prefix)` is PHP's `uniqid` in shape: the prefix and 13 lower-case hex digits (eight of seconds, five of
  microseconds). The first call reads the clock and each later call takes the next microsecond, so a request's ids
  never repeat and rise in order. The value depends on the clock in both, so parity compares the shape.
- `guarded(kind, key, work)` is WordPress's static seen-id guards (post-content ids, synced-pattern refs, pattern
  slugs, template-part ids, navigation names, a latest-posts list's posts): `work` runs with the key marked and its
  result is returned, or nothing runs and the answer is empty while a render this one is nested in holds the key. The
  mark is removed afterwards, so siblings render again; a renderer prints `""` for the empty answer.
- `post(id)` reads a post once per request and viewer (a visitor, a user, or the system identity, kept apart) as
  `Posts.find` gives it, shared by every block of the request, as WordPress's per-request object cache does. Rendering
  can write (the embed cache stores `_oembed_*` meta), and so can a request that renders after a save: as WordPress's
  `clean_post_cache` does, a save, trash, restore, deletion or new parent of the post in the request and the embed
  cache's own meta write forget the read, and the next call reads the database again. `primePosts(ids)` is
  `_prime_post_caches`: a loop reads its posts together (`Posts.find` of many ids, one statement per thousand, with the
  same read rule), so the post blocks of its items read none of them again. A meta value written in the request
  (`PostMetaChanged`: a featured image set or removed, a `PostMeta` write, the embed cache's) forgets the post's read
  too, so a later render sees it, as WordPress does; an attachment's alternative text and metadata are media fields,
  whose edits fire `AttachmentEdited`, which forgets it as well.
- `interactivity()` collects `wp_interactivity_state` and `wp_interactivity_config` per store namespace, merged as
  PHP's `array_replace_recursive` merges (`{"l":[1,2]}` then `{"l":[3]}` gives `{"l":[3,2]}`, as a php run shows).
  Nothing prints them until the interactivity module does.

`RenderChains` (`@ApplicationScoped`) runs WordPress's post template functions for a post of a loop or a context, on
the application's chain beans:

- `termDescription(description)` is `term_description()`'s filters: the `TermDescriptionFilter` chain, whose beans
  here are WordPress's `wptexturize` (the content's, which leaves the registered shortcodes' tags alone),
  `convert_chars`, `wpautop` and `shortcode_unautop`. `termTitle(name, taxonomy)` is what `single_cat_title` and
  `single_tag_title` run over a category's or a tag's name (the same `wptexturize`, then `strip_tags`); another
  taxonomy's name is returned as given, as `single_term_title` has no filters.
- `title(post)` is `get_the_title` on the front end, then `the_title`: `Protected: ` before the title of a post with a
  password (whatever the cookie), else `Private: ` before that of a private post, then the `TitleFilter` chain.
- `passwordRequired(post)` is `post_password_required`: the post has a password and the request's outer render context
  does not say the visitor gave it, so each post of a loop gets its own verdict from the request (posts sharing a
  password unlock together, as in WordPress), and a REST render without the cookie or the `password` parameter shows
  every protected post's form. `passwordForm(post)` is `get_the_password_form`, with the login URL and the
  invalid-password notice the [main-query view](#the-main-query) gives; under a block theme
  (`ThemeSupports.blockTheme()`) its submit button is wrapped in `<span class="wp-block-button">` with the button
  block's classes, and the `wp-block-button` stylesheet is queued when it is registered, as WordPress does.
- `content(post)` is `the_content()` for the post as one loop item: the post is the current post, the scope is in the
  loop, and the `ContentFilter` chain runs over its content (the form while the password is required) for a render
  context of the post with the outer request's scheme, host and verdicts; then `]]>` is written `]]&gt;`. The whole
  stored content is used: the more tag and the page splits are decided with the main query.
- `excerpt(post)` is `the_excerpt()` for the post as one loop item: WordPress's literal
  `There is no excerpt because this is a protected post.` while the password is required, else the `GetExcerptFilter`
  chain over the stored excerpt, then the `ExcerptFilter` chain (`<p>…</p>` and a line break, as php gives).
- `getExcerpt(post, overrides)` is `get_the_excerpt` as post-excerpt and latest-posts call it: the protected literal,
  or the `GetExcerptFilter` chain, not wrapped. `ExcerptOverrides` carries the `excerpt_length` and `excerpt_more` the
  block sets for the call (post-excerpt: 101 words and, when it prints its own more link, an empty more; latest-posts:
  its length). QuarkWord has no `excerpt_length` or `excerpt_more` filter beans, so a given value is the one used.
- `contentState(post)` is `generate_postdata`'s page state for the request's main query, as `get_the_content` given a
  post uses it wherever it is called: the page is the main query's
  `page` (at least 1) for a post the main loop sets up (its global post or one of its posts), else 1; the post is
  shown in full when it is the queried object of an `is_page` or `is_single` request, or when it has several pages
  and the page is above 1. `getTheContent(post)` is `get_the_content()` in that state: the password form while the
  password is required, else the shown content page (the posts module's `ContentPages`) with WordPress's default more
  link, labelled `Continue reading` and the post's front-end title (prefixed, tags stripped, attribute-escaped); no
  filter runs. `linkPages(post)` is `wp_link_pages(['echo' => 0])` with WordPress's defaults: `""` for a one-page
  post, else `<p class="post-nav-links">Pages: …</p>` with the shown page as a `current` span and the others as
  links, each a page link (`LinkBuilder.postPage`) that keeps a preview's `preview_id`, `preview_nonce` and
  `preview=true`, as WordPress's page links do. `getTheContent()`, `linkPages()` and `contentState()` without a post
  read the post data instead (see "Loop items and the post data"). `contentFilters(text)` is
  `apply_filters('the_content', text)` for the scope's current post in its loop state (no post pushed, nothing replaced
  afterwards), and `filterTitle(text, post)` the `TitleFilter` chain without a prefix, as adjacent post links filter a
  title.
- `blockContentFilters(content, context)` is `_wp_apply_block_content_filters`, which template parts and latest-posts
  apply to raw content: `shortcode_unautop`, `do_shortcode`, `do_blocks`, `wptexturize`, `convert_smilies`,
  `wp_filter_content_tags` in the given context and `autoembed`, as the content chain's own steps do them, for the
  scope's current post and with no `wpautop`. latest-posts wraps the whole call in `guarded` to keep a post from
  rendering itself. `blockContentFilters(content, context, kind, key)` is the form with WordPress's seen-ids argument,
  as template-part passes it: empty with nothing run while the key is held, otherwise the key is held around the
  `do_blocks` step only.
- `runEmbedShortcode(content)` is `$wp_embed->run_shortcode`, which core/block runs over a synced pattern's content:
  only `[embed]` is expanded (an embed the oEmbed service does not answer becomes a link to its URL), every other
  shortcode is kept as written. `autoembed(content)` is the content chain's autoembed step on its own. Both run for
  the scope's current post and write the oEmbed cache changes when they end.
- `expandShortcodes(content)` is `do_shortcode(shortcode_unautop(content))` for the scope's current post, the two
  content chain steps and nothing else, which navigation runs over its overlay template part before parsing it: a
  shortcode alone in a paragraph loses the paragraph, shortcodes inside block delimiters are left alone and those in
  attribute values run, as `do_shortcode` runs them.
- `templateText(html)` is the text pass `get_the_block_template_html` runs over a block template once its blocks are
  rendered: `wptexturize`, `convert_smilies` (nothing while the site's `use_smilies` option is off) and
  `wp_filter_content_tags` in the `template` context, for the scope's current post. That context gives images their
  `srcset` and `sizes` only, never `loading`, `decoding` or `fetchpriority`; the theme module runs the rest of the pass.
- `texturize(text)` is `wptexturize` as the content chain's own step runs it, for text a page prints through it (the
  document title's parts); it reads no render context and answers the same inside and outside a request.
- `contentFilters(text)` counts its media in the main query's loop when the request's outer context says so or a loop
  item of the main query runs (`inTheLoop()`), as an inherit query loop on a list page runs the main query's loop.

### Loop items and the post data

WordPress keeps two things apart while it loops, and QuarkWord does the same (`LoopItemsDbTest`, with values from php
runs of WordPress 7.1.3):

- The global post (`$post`, `RenderScope.currentPost()`), which post-title, post-time-to-read's gate and
  post-navigation-link read. WordPress restores it around every block it renders, so it is always the enclosing
  item's post; QuarkWord restores it per frame.
- The post data (`$pages`, `$page`, `$more`), which `get_the_content()` and `wp_link_pages()` read when they are given
  no post (`RenderChains.getTheContent()`, `linkPages()` and `contentState()`; post-content and post-time-to-read use
  them). Each loop item sets it to its post with its query's flags, and nothing restores it when the item ends:
  - a main-query or inherit item shows the main query's page, in full on the queried post's own page or past page 1;
  - a secondary item shows page 1, in full only past page 1, so the main query's own multipage post listed by a
    custom Query on its second page shows its teaser and more link;
  - `resetPostData()` gives it to the main query's current post with the main query's flags: the post of the
    innermost item that moves the main query (a main-loop item, or an inherit item outside the main loop; never an
    item of the clone an inherit loop runs inside the main loop, so a reset there comes back to the main loop's post),
    else the main query's first post; with neither (a REST render, a search that found nothing), it stays as the
    last item left it;
  - a render of a post's content outside any render and any loop item (a REST answer's posts, one by one) sets the
    post data up for that post first, as WordPress's `setup_postdata` does, so a loop in one post never leaves its
    post data to the next;
  - `setupPostData(previous)` gives it to `previous` with the main query's flags.

So, as in WordPress, an outer custom item that holds a post loop shows, after that loop, the content of the main
query's current post in its post-content block (on the home page, the first post's; on a single post's second page,
that post's second page), while its post-title still shows the item's own post. The more anchor, the more link and
every page link take the global post's id and address; the page count and the shown page are the post data's. The
post shown is one the viewer may read, but WordPress shows it even when its password is required and not given;
QuarkWord shows that post's password form instead (D51).

### The main query

WordPress's blocks read the request's global main query (`inherit` queries, pagination, titles and descriptions of
archives, the global post). blocks-render defines what they read and never depends on the module that resolves the
request: `org.quarkword.blocksrender.MainQueryView` is the SPI, and `RenderScope.mainQuery()` gives its answer to
renderers, read once the view has one and then kept for the request.

- `MainQuery` (a record): the posts, `found` (`found_posts`; a one-post query counts its post even when the viewer may
  not see it, and has no pages, as in WordPress), `maxPages` (`max_num_pages`), `paged` and `page` (`get_query_var`, 0
  when not set; `paged` up to PHP's largest integer, which a page of 20 digits reads as), `conditionals` (the conditional tags that hold, by WordPress name: `is_home`, `is_front_page`,
  `is_singular`, `is_single`, `is_page`, `is_attachment`, `is_archive`, `is_category`, `is_tag`, `is_tax`,
  `is_author`, `is_date`, `is_year`, `is_month`, `is_day`, `is_time`, `is_search`, `is_404`, `is_paged`,
  `is_post_type_archive`, `is_preview`; `is(name)` asks one), `queried` (`get_queried_object` as a `Queried`: a post,
  a term by id and taxonomy, an author, a post type; on a 404 only a page path's page or the posts page), `queryVars`
  (the scalar query variables after the query ran, with WordPress's write-backs: `cat` and `category_name` of a
  category, `tag_id` of a tag, `taxonomy` and `term` of a custom taxonomy, `author` of an `author_name`,
  `post_type=any` of a search), `globalPost` (the `$post` `wp()` leaves: the first post found, also on a 404 that found
  one), `requestUri` (`$_SERVER['REQUEST_URI']` as received, slashed as `wp_magic_quotes` leaves it) and `get` (`$_GET`
  as PHP parses the query string, every value slashed as `wp_magic_quotes` slashes it, otherwise raw: a renderer that
  reads `query-1-page` validates it itself).
- `pagenumLink(page)` is `get_pagenum_link(page)` (escaped for HTML) from the request's own address, read slashed as
  WordPress reads `REQUEST_URI` (a raw `'` in the address gives `%5C%27` in the link, as in WordPress); `loginUrl()` is
  `wp_login_url()` in the admin's scheme (https when the admin is forced to it); `passwordFormInvalid(post)` is whether
  the password form shows WordPress's invalid-password notice. The shared chains' `passwordForm` uses these two.
  `logoutUrl(redirect)` is `wp_logout_url(redirect)` without WordPress's `_wpnonce` argument: `loginUrl()`, then
  `?action=logout`, then `&redirect_to=` and the url-encoded address unless it is `""` or `"0"`; it is not escaped
  for HTML. Every implementation answers it, the default one (REST renders) included.
- Before a render or a loop sets a post, the scope's current post is the main query's global post, so a block at the
  top of a front-end page gets `postId` and `postType` in its context, as `render_block`'s default context gives them.

The front module answers the view for its pages. Without it, and in every REST request, the default bean answers as
WordPress's REST requests do (php runs through the REST block renderer): no main query, so a block that inherits it
renders nothing; `get_pagenum_link` built from the REST request's own URI (with a permalink structure
`…/wp-json/wp/v2/block-renderer/x/y/page/2/?context=edit`; in plain mode the `rest_route` query kept and `paged=2`
added; outside an HTTP request an empty URI, so the home with `page/2/` or `?paged=2`); no invalid-password notice
(D49).

### The block pipeline

`Pipeline` (`org.quarkword.blocksrender.runtime`, `@ApplicationScoped`) is WordPress's `do_blocks` and `render_block`:
`doBlocks(content, renderContext)` parses the content and renders every top-level block, free text between blocks
included, joined without trimming; `renderBlock(parsedBlock)` renders one block. The blocks module's `BlockRendering`
SPI is served by `PipelineBlockRendering`, so `/wp/v2/block-renderer` renders through the pipeline once rest-wp-v2
calls it; its `renderServingRest`, which the endpoint calls, makes a request in which nothing has rendered yet a REST
request's (`renderScope.renderContext().servingRest()`, WordPress's `wp_is_serving_rest_request()`), whose
`queryParameter(name)` gives the endpoint's query string as `$_GET` holds it; loop items keep both. For each block, in WordPress's order: the pre-render chain (each bean sees the previous bean's answer and
passes on, replaces or clears it; a present final answer, `""` included, is the block's whole output and nothing else
runs), the data filters (they may replace the parsed block), the block instance with its
context (the top level starts from the current post's `postId` and `postType`; a block keeps the keys its type uses,
its children receive everything it provides from its prepared attributes), the context filters, the inner content with
the inner blocks rendered in place (unless the renderer skips them), the `BlockRenderer` for a dynamic block (the
current post and `RenderScope.blockToRender()` are restored afterwards, whatever happens), the type's script, module
and style handles enqueued on `RenderScope.assets()` (a core block's `wp-block-{name}-theme` stylesheet right after its
style handles when the active theme is a block theme declaring `wp-block-styles`, as WordPress queues it only there),
then the output filters; a block whose output is white space only gives its handles back. The first time a type renders
in the request, the inline CSS of its registered block styles (`RegisteredBlockStyles.inlineStyles`) is added to the
block type's generated style handle (`BlockAssetHandles.style`: `core/x` gives `wp-block-x`, any other `ns/name` gives
`ns-name-style`) when that handle is queued, as WordPress adds it to that handle once for the page: it prints with the
handle, so exactly when a block of the type renders, whatever its `is-style-*` class, on a block theme's and a classic
theme's pages alike. WordPress adds the CSS to `wp-block-library` otherwise, which the theme module prints on every
page; without the theme module that CSS prints nowhere (no block style is registered then).

Attributes follow `prepare_attributes_for_render`: each saved attribute is kept when valid for its schema and dropped
otherwise, never converted (`"7"` stays a string for an `integer`, `"false"` a string for a `boolean`), unknown keys
are kept, and the non-null defaults of the missing attributes follow in schema order (`BlockAttributes.prepare`).
The parsed attributes are prepared without copying them again (`BlockAttributes.prepareTaking` takes a fresh node
over), and the block's wrapper supports read the node the render prepared for the same parsed block and type, where
WordPress's `get_block_wrapper_attributes` prepares them once more, with the same result; a 2 MB attribute of 150,000
small objects is parsed, checked and handed to its renderer within 200 times its size.
They are prepared once per block instance and never recomputed: a data filter that changes the attributes of a nested
block that has inner blocks and provides context changes nothing for that block, as in WordPress. The context filter
is asymmetric as in WordPress: at the top level it filters the available context and only the used keys reach the
block; on an inner block it filters the reduced context and added keys stay.

Filter beans implement `BlockPreRender`, `BlockDataFilter`, `BlockContextFilter` or `BlockOutputFilter`, ordered by
`@Priority` (higher first; `WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * p - sub` for WordPress's priority
`p`). Each is a chain in which a bean receives the previous bean's result: a `BlockPreRender` gets the answer so far
(empty at the start) and returns `previous` for a block it leaves alone, as WordPress's `pre_render_block` callbacks
return `$pre_render`. A `BlockContextFilter` gets a map of its own whose value nodes are shared with the block tree,
so it replaces a key rather than changing a value in place. A `BlockOutputFilter` with `@ForBlock("core/paragraph")` is `render_block_core/paragraph` and runs after every
plain output filter; `@ForBlock("")` names the free text. The module ships WordPress's own callbacks:
`ParagraphClassFilter` (`wp-block-paragraph` on a paragraph's first `<p>`) and `TemplateContextFilter` (no post
context for a `wp_template` post).

### Block bindings

A block's `metadata.bindings` binds its attributes to sources, as WordPress's block bindings do. When a block of a
supported type renders, the pipeline asks each bound attribute's source for its value before the inner blocks and the
renderer run, in the order of the bindings, and merges the values over the prepared attributes: the renderer and the
output filters see them in `BlockInstance.attributes()` (and `BlockRenderContext.attributes()`), while the parsed
block keeps the saved values. The supported attributes are WordPress 7.1.3's fixed table: `core/paragraph`,
`core/heading` and `core/list-item` `content`; `core/image` `id`, `url`, `title`, `alt` and `caption`; `core/button`
`url`, `text`, `linkTarget` and `rel`; `core/post-date` `datetime`; `core/navigation-link` and
`core/navigation-submenu` `url`. A binding on any other attribute, of an unknown source (names are exact), or of a
block of any other type does nothing. A `__default` binding of `core/pattern-overrides` stands for every supported
attribute of its block that has no binding of its own.

Once the block's inner blocks have rendered, the bound values are written into its saved markup, which the renderer
then receives, as WordPress's `WP_Block::replace_html` writes them. An attribute whose type definition has the
`rich-text` or the `html` source has its value, filtered as `wp_kses_post` filters it, replace the content of the first element its
`selector` names (split on commas, the names tried in order), up to the first inner block inside that element, so a
bound list item keeps its nested list. An attribute with the `attribute` source sets that HTML attribute on the first
tag named by its `selector`: a URL attribute is escaped as `esc_url` escapes it and refused when nothing is left (the
saved one stays), `true` writes a bare attribute, `false` removes it, and numbers are written in PHP's text. Any other
attribute (an image's `id`, a post date's `datetime`, a navigation link's `url`) reaches the renderer only. Broken
saved markup gives WordPress's output: an element that closes implicitly gets the value and then the saved markup
again from its opening tag, and markup WordPress's HTML processor stops on is left unchanged (lib-wp-html's
`RichTextReplacement`). An empty saved markup (`""` or `"0"`) is not replaced.

A source is a `BlockBindingSource` bean, WordPress's `register_block_bindings_source`:

```java
@ApplicationScoped
public class GreetingSource implements BlockBindingSource {

    @Override
    public String name() {
        return "acme/greeting";
    }

    @Override
    public String label() {
        return "Greeting";
    }

    @Override
    public List<String> usesContext() {
        return List.of("postId");
    }

    @Override
    public BindingValue value(BindingCall call) {
        return BindingValue.text("Hello");
    }
}
```

A block bound with `{"metadata":{"bindings":{"datetime":{"source":"acme/greeting"}}}}` then renders with
`datetime` `"Hello"` (`ReadmeExampleTest`). `BindingCall` holds the binding's `args` (a non-empty map, or a non-empty
list as a map keyed `"0"`, `"1"`, ... as PHP passes it; otherwise empty), the block instance (its saved attributes,
and its context with the source's `usesContext` keys copied from the available context: they stay on the block, so its
renderer and output filters see them too) and the attribute's name. `BindingValue` is the PHP-typed answer: `NONE` (or
`null`) keeps the saved value; a text, integer, float or boolean replaces it, `""` and `false` included; a list or a
map (`BindingValue.of` of a JSON container), and a source that throws (a checked exception included), keep it too,
with one warning per request whose stack trace goes to the server log only (D52). Each value a source gives counts
against the request's `max-output` budget at its length before escaping, at the top level too; past the budget no source
is called and every binding keeps its saved value (D11). A source bean answers every request at once, so it must be
thread-safe, and it is `@ApplicationScoped`, `@Singleton` or `@Dependent`: the names, labels and context keys are read
once, when the application starts, and checked then (D53). The core sources `core/post-meta`, `core/post-data`,
`core/term-data` and `core/pattern-overrides` come with the core blocks module (`quarkword-core-blocks`). Without that
module a binding to a core source keeps its saved value (D50). Sources of an application's own bind as in WordPress.

### Block supports: the wrapper path

A dynamic block's renderer writes WordPress's `get_block_wrapper_attributes` through the `BlockWrapper` bean
(`org.quarkword.blocksrender.supports`):

```java
@ApplicationScoped
public class NoticeRenderer implements BlockRenderer {

    @Inject
    BlockWrapper wrapper;

    @Override
    public String blockName() {
        return "acme/notice";
    }

    @Override
    public String render(BlockRenderContext context) {
        return "<div " + wrapper.attributes(Map.of("class", "x")) + ">" + context.content() + "</div>";
    }
}
```

With `acme/notice` registered with `supports` `{"align":true,"color":{"text":true,"background":true}}`, the block
`<!-- wp:acme/notice {"align":"wide","className":"mine","textColor":"vivid-red"} /-->` renders as
`<div class="x alignwide mine wp-block-acme-notice has-text-color has-vivid-red-color"></div>`, as in WordPress
(`ReadmeExampleTest`): the caller's classes first, then the supports' in registry order.

`attributes()` and `attributes(extra)` read the block the pipeline is rendering (`RenderScope.blockToRender()`), look
its type up in the registry, prepare its attributes against the registry's schema (the supports' attributes
included, so an `align` outside the enum or a numeric `anchor` is dropped before any support sees it) and ask every
`WrapperSupport` bean in `@Priority` order, higher first, which is WordPress's registry order: align (1100),
custom-classname (1000), generated-classname (900), colors (800), typography (700), border (600), spacing (500),
dimensions (400), shadow (300), aria-label (200), anchor (100). `applyBlockSupports()` is the raw result, the
values of one name joined by single spaces. The merge with the caller's extras follows WordPress: `style`, `class`,
`id` and `aria-label` first (a non-scalar or boolean value counts as `""`, numbers print as PHP casts them; styles
are trimmed, lose trailing semicolons, join on `;` with the support CSS first and pass through
`safecss_filter_attr`, so `style=""` is printed when nothing survives; classes split on runs of ASCII white space
with the extra classes first and duplicates dropped; `id` and `aria-label` take the extra value unless it is `""`),
then every other extra in the caller's order, skipping non-scalar and boolean values. Values are attribute-escaped,
names are printed as given. Outside a dynamic block's render callback, or for an unregistered type, only the extras
print, and no extras give `""`. A static block's saved markup never takes this path. A third-party `WrapperSupport`
bean slots between two of the module's by choosing a priority in between; the module's six wrapper-only supports are
align, anchor, aria-label, custom class name, generated class name and shadow (`supports.shadow` through the style
engine, so a `box-shadow` the sanitiser rejects gives nothing).

The colour, typography, border, spacing and dimensions supports add the classes and inline CSS of WordPress's
`wp_apply_*_support` callbacks through the style engine (presets as `has-*` classes for colours and typography, as
`var(--wp--preset--*)` custom properties for the others; nothing is stored). Their quirks are WordPress's: only the
`__experimentalSkipSerialization` keys count (border's feature skips under `__experimentalBorder`, its whole-support
skip under `border`); a present `textColor`, `backgroundColor`, `gradient`, `fontSize`, `fontFamily` or `borderColor`
attribute wins over the custom value even with an empty slug; a custom font size goes through `FluidTypography`;
`textAlign` gives only `has-text-align-*`; a numeric border radius or width gets `px`; side lists in
`supports.spacing` are not enforced; the style engine's `;` and `url(` behaviour carries over (style engine README,
Security notes). They read the prepared attributes, so a mistyped preset attribute is gone before they run.

Two calls give a renderer WordPress's colour support whatever its type declares, as navigation-submenu needs it.
`colorsSupport(attributes)` is `wp_apply_colors_support` for a type whose `supports.color` is `true`: the `class` and
`style` of the given attributes, each only when it has something. `attributesWithColors(extra)` is
`attributes(extra)` with the colour support asked as if the block's type had `supports.color` set to `true`, in its
usual place among the supports. The registered type is never changed: WordPress switches the support on for the rest
of the request, and a renderer that follows it keeps that switch in the request's render scope.

### Template part files

`org.quarkword.blocksrender.TemplatePartFiles` is the SPI the template-part block reads a theme's part files through
(`get_block_file_template(theme + "//" + slug, "wp_template_part")`): `find(theme, slug)` gives the file's markup as
stored, before any block-hooks pass (the template-part block runs `applyBlockHooksToTemplatePart(content,
Optional.empty())` over it), and its area, or nothing when the theme is not the active one or has no such file. It
is the file half of that function: the slug is resolved inside the theme's parts folder as the file system resolves
it (`sub/../header` can name `header`); the template-part block applies WordPress's `validate_file` before it asks.
The theme module provides it. Without that module the default bean, `NoTemplatePartFiles`, answers empty for every
part, so only database parts render.

### Block supports: layout and the classic fix-ups

`LayoutFilter` is WordPress's `wp_render_layout_support_flag` for every block whose type supports `layout` (or the
legacy `__experimentalLayout`): the used layout is the block's `layout` attribute when it is set, else the type's
default, and a truthy `inherit` or `contentSize` makes it `constrained`. The block gets `has-global-padding` (root
padding aware alignments on a constrained layout), `is-<orientation>`, `is-content-justification-<value>` and
`is-nowrap` from the attribute (never from the type's default), the layout type's class, the container class
`wp-container-<block>-is-layout-<hash>` when its rules gave any CSS, and `wp-block-<name>-<layout class>`, after the
classes it has. The hash is `WpIds.fromValues` over the used layout, the theme's gap support, the sanitised gap, the
gap skip, the gap fallback and the spacing style, so equal layouts share one class and the store holds their rules
once, across every post of the request. `LayoutStyle.of` is `wp_get_layout_style` (flow and constrained margins,
flex and grid properties, the gap with its fallback from the block style variation, the block or the root styles);
the rules go to the `block-supports` store, children before parents, and layout values reach the CSS as PHP
interpolates them, the style engine's sanitiser being the guard. The classes land on the inner wrapper (the last open
element with a class in the saved markup before the first inner block, matched as a substring of a later class
attribute), else on the first tag. A theme declaring `disable-layout-styles` keeps the classes but gets no container
class or rules. For a theme without a theme.json, `GroupInnerContainerFilter` (`render_block_core/group`) wraps a
group's content in `wp-block-group__inner-container` and moves its `is-layout-*` classes there (not for flex and grid
layouts or markup that is already wrapped), following WordPress's two regular expressions as a linear scan, and
`ImageOuterContainerFilter` (`render_block_core/image`) wraps a left, centre or right aligned image figure in
`<div class="wp-block-image ...">`.

A block inside a layout container gets its child layout first: `ParentLayoutDataFilter` (`render_block_data`) copies
the parent's raw `layout` attribute (never the type's default) into the parsed block's `parentLayout`, and
`LayoutFilter` turns the child keys of `style.layout` (`selfStretch`, `flexSize`, `columnStart`, `columnSpan`,
`rowStart`, `rowSpan`) into the rules of `ChildLayout.rules` (`wp_get_child_layout_style_rules`: flex basis, shrink and
grow, grid column and row, and a container query that drops a span on a grid too narrow for it) and the class
`wp-container-content-<hash>` on the first tag, whose hash covers the parent's `minimumColumnWidth` and
`columnCount`; any block gets it, with or without layout support, and its rules are stored even when the content has no
tag. The responsive passes read the theme's viewport breakpoints (`ViewportMediaQueries`,
`WP_Theme_JSON::get_viewport_media_queries`: `settings.viewport` or the default 480px and 782px, on every theme):
`style["@mobile"]` and `style["@tablet"]` child keys add their rules in the breakpoint's media query, and their
container keys and `spacing.blockGap` join the container hash and write only what they override, each rule in its own
`@media` block.

### Block supports: position, aspect ratio and background

Three more `render_block` filters patch the first tag of a block's output, static and dynamic blocks alike, from its
saved attributes. `PositionFilter` is `wp_render_position_support`: a block whose type supports `position` and whose
`style.position` is not PHP-empty takes the next `RenderScope.uniqueId("wp-container-")` whatever its type, so a type
the theme does not allow still uses up a number; `sticky` and `fixed` are allowed only when the theme's
`settings.position.sticky` or `fixed` is exactly `true`. An allowed type adds `wp-container-N` and
`is-position-<type>` and stores one `block-supports` rule: the set sides (the top as
`calc(<value> + var(--wp-admin--admin-bar--position-offset, 0px))`, `"0"` and `0` as `0px`, the value as PHP prints
it; the other sides when they are text), then `position` and `z-index:10`; a top offset of about 8 KB or more is
kept, where WordPress's `safecss_filter_attr` drops that declaration (lib-wp-kses difference 3). `AspectRatioFilter` is the aspect-ratio
part of `wp_render_dimensions_support`: an explicit ratio (text or a number that PHP's `trim` and lower-casing leave
neither empty nor `auto`) also unsets `min-height` and `height` and adds `has-aspect-ratio`; otherwise a set
`style.dimensions.minHeight` or top-level `minHeight` unsets the ratio. `BackgroundFilter` is
`wp_render_background_support`: the image part (with the `cover` size default and the `50% 50%` position of a
`contain` size) and the gradient part, each unless unsupported or skipped, then `has-background`. Both append their
inline CSS to the existing `style` after a `;` as WordPress does (the aspect ratio reads a bare `style` attribute as
`1` and replaces a `"0"`; the background keeps any non-empty text). An image URL reaches `url('...')` as the style
engine copies it (style engine README, Security notes), encoded only by the tag processor.

### Block supports: elements, block style variations and custom CSS

Three supports change the parsed block in `render_block_data` and copy the class they add to the first tag in
`render_block`. `ElementsDataFilter` is `wp_render_elements_support_styles`: a registered block whose
`style.elements` holds a link, heading or button colour other than `null` (in a group whose colour serialization the
type does not skip) takes the next `RenderScope.uniquePrefixedId("wp-elements-")`, appended to its `className`, and
stores each of its non-empty button, link, link `:hover`, heading and `h1`–`h6` styles whole in the `block-supports`
store under WordPress's selectors; other element styles alone give nothing. `VariationDataFilter` is
`wp_render_block_style_variation_support_styles`: the first `is-style-<name>` of the class string (never one starting
with `default`) whose `styles.blocks.<block>.variations.<name>` the merged styles hold takes the next
`RenderScope.uniqueId("<name>--")`, its `ref` values resolved against the merged settings and styles, and the
`BlockStyleVariationCss` bean renders the instance's stylesheet; non-empty CSS becomes inline CSS of the enqueued
handle `block-style-variation-styles` and the class `is-style-<name>--<n>`. The shipped `NoVariationCss` answers `""`
(D33); the global styles module replaces it with the theme.json library's instance stylesheets.
`CustomCssDataFilter` is `wp_render_custom_css_support_styles`: a block whose type supports `customCSS` (an
unregistered one does) and whose `style.css` is text that is not blank and holds nothing tag-like gets
`wp-custom-css-` and 8 hex digits of the MD5 of the parsed block as this filter receives it (`WpIds.fromValues`), and
`CustomCssProcessor` (`WP_Theme_JSON::process_blocks_custom_css`) scopes the CSS to that class; the result becomes
inline CSS of the enqueued handle `wp-block-custom-css`, once per request for each distinct text. The class filters
(`ElementsClassFilter`, `VariationClassFilter`, `CustomCssClassFilter`) copy a hand-written `wp-elements-…`,
`is-style-…--N` or `wp-custom-css-…` class as well, as WordPress does. WordPress declares both inline handles with
the dependencies `wp-block-library` and `global-styles`, and the theme module registers them so: on every kind of page
they print after `wp-block-library` and the `global-styles` element (on a classic theme's page too, where the
`global-styles` element takes the place of WordPress's global styles placeholder), and nothing when the page's global
styles have no item, as WordPress prints nothing for a handle whose dependency is not registered (the theme module's
README, "Where styles print"). Without the theme module the handles print in the order they were queued, before the
stored block-supports CSS, and their dependencies are neither printed nor checked (D6). Custom CSS is stripped from
the content an author without `edit_css` saves by the posts module (`SaveFilters.stripCustomCss`,
`wp_strip_custom_css_from_blocks`).

### Block supports: duotone

`DuotoneFilter` is `WP_Duotone::render_duotone_support` for every registered block whose type supports
`filter.duotone` (block.json types get it from the legacy `color.__experimentalDuotone` flag, see the blocks README).
Its selector is the legacy flag's (text scoped under the root selector, any other truthy value the root selector), else
`BlockSelectors.of(type, ["filter", "duotone"], true)` (`wp_get_block_css_selector`); a PHP-empty selector leaves the
block alone. The saved `style.color.duotone` wins over the duotone the theme's styles give the type
(`styles.blocks.<name>.filter.duotone`, for a type with a legacy flag or a `selectors.filter.duotone` entry): a text that
names a preset of `settings.color.duotone` (the leftmost `var:preset|duotone|<slug>` or
`var(--wp--preset--duotone--<slug>)`, ids `wp-duotone-` plus the kebab case of each preset's slug, later origins and
presets replacing earlier ones in place) gives `wp-duotone-<slug>` and `filter:var(--wp--preset--duotone--<slug>)`; any
other text gives `wp-duotone-` plus the request's next `RenderScope.uniqueId` of the sanitised text and a dash
(`wp-duotone-unset-1`) with the text as the filter; an array of colours gives the same of the colours joined by dashes
(their values as PHP writes them) with `filter:url(#<id>)` and an SVG filter; a number or a boolean adds the empty class
(a trailing space after the existing classes) and records nothing. The class goes on the first tag; the rule is recorded
even when there is no tag. Only a preset reference marks a preset used (its custom property and SVG filter printed): a
text that names no preset (`unset`) reads as the slug `""`, so when the presets hold one with an empty slug it gives
`wp-duotone-` and marks that preset, whose custom property is `--wp--preset--duotone--`; a list of colours marks no
preset, even then; a block whose type has no duotone support marks nothing. The presets are marked in first-use order.
`DuotoneState` (one per scope, so the ids and collections of a second post of the request
continue the first one's) holds the rules, the used presets and the SVG filters in first-use order; `DuotoneSvg` writes
WordPress's filter markup (minified unless `quarkword.blocks-render.script-debug`) with the tables of `DuotoneColors`
(hex, `rgb()` and `hsl()` as WordPress parses them; anything else is left out of the tables and logged at debug).
`DuotonePresets.editorSettings` is WordPress's duotone editor settings. For a theme without a theme.json,
`DuotoneImageFilter` (`render_block_core/image`, after `ImageOuterContainerFilter`) moves the first `wp-duotone*` class of
the tag after the first `div.wp-block-image` to that div.

Nothing is printed while rendering: the page's `RenderedAssets` bean (`CollectedRenderedAssets`, see "Ids and the
stored styles") calls `DuotoneState.storeBlockRules` (WordPress's `wp_enqueue_scripts` 9: the rules into the
`block-supports` store, which a block theme prints in its head after the rules stored while rendering) and
`footerAssets` (`wp_footer` 10: the SVG filters as footer markup and, for a theme without a theme.json, the inline-only
style `core-block-supports-duotone` with the used presets' `:root` custom properties and the rules' stylesheet), once
per request after every post. WordPress's classic page renders its content after `wp_head`, so its store never gets the
rules: only a block theme's page stores them, and a classic page prints `core-block-supports-duotone`, which
WordPress's template buffer moves into the head right after `core-block-supports`, while the SVG filters stay at the end
of the body. With the theme module, a page places the used presets' custom properties (`presetsCss()`,
`:root{--wp--preset--duotone--<slug>:url(#wp-duotone-<slug>);}`) as WordPress does: a block theme's canvas appends them
to its `global-styles` inline style (with or without a `theme.json`) and prints no `core-block-supports-duotone`, while
every classic theme's page, with or without a `theme.json`, prints them in `core-block-supports-duotone` and never in
`global-styles` (the theme module's README, "Where styles print").

### Block supports: block-level presets and visibility

`PresetsPreRender` is `_wp_add_block_level_preset_styles` (`pre_render_block`): a block whose type supports
`__experimentalSettings` (core/group) and whose `settings` attribute is not PHP-empty adds the stylesheet of its own
presets with `AssetCollector.addSupportStyle(css, 10)` (a bare `<style>` tag, one per block, which a block theme prints
in its head and a classic theme in its footer); it passes the answer of the beans before it on unchanged. The scope is
`.wp-settings-` and the MD5 of PHP's `serialize()` of the block before the data filters (`ParsedBlocks.presetsClass`),
and `PresetsClassFilter` (`_wp_add_block_level_presets_class`) adds the class of the block after them to the first tag
of non-empty content, so the two differ when a data filter changed the block (an elements colour, a parent layout,
custom CSS, a block style variation instance), as in WordPress. `PresetStylesheet` writes what WordPress 7.1.3 prints:
the variables part (`.wp-settings-H :root{--wp--preset--<kind>--<slug>: <value>;…}`) and the presets part
(`:where(.wp-settings-H :root).has-<slug>-<suffix>{<property>: var(…) !important;}`), both scoped as a descendant
`:root`, so they match no element; the presets of a registered block under `settings.blocks` follow, scoped to
`.wp-settings-H <block selector>`, except the variables of a kind whose feature has a selector on that block type
(`selectors.<feature>`, text or a map's `root`, such as core/image's shadow and border or core/button's dimensions):
those print in a rule of their own with that selector, unscoped, one rule per distinct selector after the block's
scoped rule (the class rules stay scoped). The kinds print in WordPress's order (aspect ratios, palette, gradients, font sizes,
font families, spacing sizes, shadows, border radius sizes, dimension sizes; duotone presets print nothing); each
kind's origins `default`, `blocks`, `theme` and `custom` merge by the kebab-case slug, a later entry replacing an
earlier one in place (a font-family origin given as a map keeps all its entries only when every key is a PHP integer
key, and otherwise only its entry at key `0`, as WordPress's schema does). An entry is kept, as `WP_Theme_JSON::remove_insecure_properties` keeps it, when its `name` is
text HTML escaping leaves unchanged, its `slug` is text of ASCII letters, digits, `_` and `-`, and its value passes
`safecss_filter_attr` for each property the kind styles; a font size is computed by `FluidTypography` with only the
preset's own `fluid` (the theme's fluid switch does not reach block-level presets). Security note: WordPress keeps a
value such as `red;}body{display:none`, whose `}` ends the variables rule and adds a page-wide rule (any
visitor-facing post an author can save is enough); a bare `;` only adds declarations inside the rule and a lone `{`
leaves it unbalanced. QuarkWord drops every entry whose value or slug holds `{`, `}` or `;` (D43); it drops a CSS escape
of one too, as defence in depth: such escapes pass WordPress's sanitiser only inside `var()`, `calc()` or a
gradient's `url()`, where they are inert, so WordPress does not inject CSS through them.

`VisibilityFilter` is `wp_render_block_visibility_support`: an unregistered block is never touched; a parsed
`metadata.blockVisibility` of exactly `false` empties the block's output whatever its `visibility` support says (its
data filters have already run, so custom CSS and variation CSS stay registered); for a type whose `visibility` support
is not off, the `viewport` sizes set to exactly `false` that the theme's `ViewportMediaQueries` know (`mobile`,
`tablet`, `desktop`) store `.wp-block-hidden-<size>{display:none !important;}` inside their media query in the
`block-supports` store (in key order, each rule once per request), and non-empty content gets the classes on its first
tag and `fetchpriority="auto"` on every `IMG` from that tag on. A hidden block inside a block a generated excerpt keeps
whole is hidden there too.

### Block supports: states

`StatesFilter` is `wp_render_block_states_support`, the last block support of `render_block`: a registered block with
content and a `style` attribute gets the rules of its pseudo states (`:hover`, `:focus`, `:focus-visible` and
`:active`, for `core/button` and `core/navigation-link` only) and of the theme's `@mobile` and `@tablet` breakpoints
(`ViewportMediaQueries` without the desktop one; `@desktop` is not a state): a breakpoint's own styles, then its
`elements` (theme.json's element selectors scoped by the block's root selector), then the pseudo states nested under
it, each in the breakpoint's media query. `StateRules` splits each state object by the type's `selectors` (a feature
selector as text, an object's sub-feature selectors and its `root`, else the block's `selectors.root`), turns
`var:preset|…` texts into custom properties, drops `layout`, and takes the style engine's raw declarations plus a
`typography.textAlign`. The class is `wp-states-` and 8 hex digits of the MD5 of the JSON of the block name and its
rules (`WpIds.fromValues`), so equal states share a class and their rules across the posts of a request; the rules go
to the `block-supports` store with every declaration `!important` (a value holding `;` keeps no flag, as in
WordPress), `background-image: unset` next to a solid background, and the fallback `border-style: solid` (overall and
per side) as plain declarations of the same rule. `StateSelector.build` is `wp_build_state_selector`: the leading
simple token of each top-level part (a class, an id, a tag or an attribute selector) becomes the class, and a part
that starts otherwise (`:is(...) p`, `> a`, `*`) becomes the class alone, as in WordPress.

### The `the_content` chain

The module's `ContentFilter` beans (`org.quarkword.blocksrender.runtime.chain`) are WordPress 7.1.3's `the_content`
callbacks, one bean each, at WordPress's priority and position (`WordPressPriority.of(p, sub)`); a caller runs them
with `Filters.ordered` and `Filters.apply`, inside a request or a `ScopeAccess.run`, and a third-party bean slots
between two steps by taking a pair WordPress leaves free. In order: `ContentPassStart` (−999: clears the pass
flags), `BlockHooksFilter` (8.0), `RunShortcodeFilter` and `AutoEmbedFilter` (8.1, 8.2; `[embed]` and
autoembed, see below), `DoBlocksFilter` (9.0, `do_blocks` and the wpautop guard), `TexturizeFilter` (10.0),
`AutopFilter` (10.1), `ShortcodeUnautopFilter` (10.2), `RestoredAutopFilter` (10.5, see below), `CapitalPDangitFilter`
(11.0, judicious), `DoShortcodeFilter` (11.1), `ContentTagsFilter` (12.0, `wp_filter_content_tags`, see below) and
`SmiliesFilter` (20.0). `prepend_attachment` (10.3) is the media module's `PrependAttachmentFilter` (media README),
present when that module is; `InsecureHomeUrlFilter` (10.4) is `wp_replace_insecure_home_url` (see "Insecure home
URLs" below). The
`]]>` → `]]&gt;` replacement of the `the_content()` template tag is the front page's, not the chain's.

The wpautop guard follows WordPress: when the input of `do_blocks` holds `<!-- wp:` (a substring test on the text as
the block-hooks pass left it, so a delimiter with odd spacing is re-serialised first and counts), `wpautop` is skipped
for the rest of that pass; the next pass gets it again. The decision is taken after the blocks have rendered, so a
renderer that runs the chain on other content keeps its own decision. WordPress restores `wpautop` through a hook
that appends it to the end of priority 10, after `shortcode_unautop`, and that order then holds for the rest of the
PHP request: QuarkWord copies this per `RenderScope` (`RestoredAutopFilter` runs wpautop there once a block post has
passed in the request, and `AutopFilter` stands down), so in a request that rendered a block post, a lone shortcode in
a later classic post keeps its `<p>`, as on WordPress. The flags are `ContentPass`, held by the request's scope; a
chain run without any scope uses a per-thread stand-in that forgets both at every pass start.

Shortcodes come from `CoreShortcodes`: WordPress's own names first (`wp_caption`, `caption`, `gallery`, `playlist`,
`audio`, `video`, `embed`; `caption`, `wp_caption`, `gallery`, `audio` and `video` render as described below,
`embed` renders as nothing at priority 11, as in WordPress, and `playlist` is a registered name that keeps its
text unless the core blocks module's provider renders it), then every `ShortcodeProvider` bean's map in registration
order, the order `Filters.ordered` gives the beans (higher `@Priority` first, none counting as 0, equal priorities by
fully qualified class name). As WordPress's
`add_shortcode` does, a later registration of a name replaces the earlier handler and the name keeps its place: a
provider naming a core tag (`gallery`, `caption`, …) replaces WordPress's handler, and of two providers naming the
same tag the one with the lower `@Priority` (registered later) wins. The registry drives `wptexturize` (registered tags are
not texturized), `shortcode_unautop` and `do_shortcode`. `SmiliesFilter` reads the site's `use_smilies` (missing:
on) and `siteurl` once per request, as `get_option` keeps what it read (in a request through the request's option
cache, which keeps a missing option missing and forgets what the request writes; outside one through `OptionStore`); the image base is `siteurl` plus `/wp-includes/images/smilies/`, as
`includes_url` builds it: the stored `siteurl` without its trailing slashes and backslashes, as `get_option` gives it
(a trailing space protects them, and the slash then doubles), with the scheme `set_url_scheme` gives it: the text
trimmed, `http:` before a leading `//`, and a leading `<letters, digits, _>://` replaced by `https` when the render
context says the page or answer is served over HTTPS (`RenderContext.secure()`), else by `http`, whatever was stored.
Each smiley image's whole URL is escaped as WordPress's `esc_url` escapes it, so a site URL whose protocol it refuses
(`ftp+x://…`, `javascript:…`) gives `src=""`.

### The caption and gallery shortcodes

`CaptionShortcode` is WordPress's `img_caption_shortcode`. Without a `caption` attribute the caption is the text after
the content's first image part (the leftmost `<img ` tag, with an `<a ` start tag and white space before it and
white space and `</a>` after it when they are there, matched without regard to case by a linear scan); whatever came
before that part is dropped. A `caption` attribute holding `<` keeps the post's allowed HTML (KSES `post`). A width
(PHP's integer cast) below 1 or an empty caption gives the image part alone, its shortcodes unexpanded. The figure id
is `sanitize_html_class(id)` made unique per request and prefix (`RenderScope.uniquePrefixedId(id + "-")`, the first
written without its `-1`), the caption id the same for `caption_id`, else `caption-` and the figure id with `_` as
`-`. With `ThemeSupports.has("html5", "caption")` the markup is a `<figure>` and `<figcaption>` at the given width;
otherwise a `<div>` 10 pixels wider whose images (after the nested shortcodes ran) point at the caption paragraph.

`GalleryShortcode` is WordPress's `gallery_shortcode`. `RenderScope.nextGalleryInstance()` counts every call, even
one that shows nothing. The attachments come from `RenderMedia.galleryAttachments(GalleryQuery)`: an `ids` or
`include` list (`wp_parse_id_list`; a list that names no id at all reads every image of the site, one page of
`posts_per_page`, as WordPress's query does), else the images attached to `id` (the current post by default, `0` for
the unattached ones) minus `exclude`, always images of status `inherit`, read whoever asks. A `GalleryQuery` may
carry a limit (the gallery block's attached media shows at most 100), applied after `exclude`. A parent other than the
post being rendered must be readable by the viewer (the posts module's read rules) and have no password, else the
gallery is empty, unless the render context says the visitor gave that password (`RenderContext.passwordGiven`: the
REST API and the front page answer it from the request's `wp-postpass_` cookie, as WordPress reads it; a password of
`0` is none). The
order follows WordPress's query, read as every query reads it (`PostOrders.parse`): the orderby value URL-decoded and
split on spaces into the keys it knows, case-sensitive, unknown ones skipped, by date when none is known, every key
(`post__in` too) in the one direction, `rand` at random, `none` nothing; ties by id (D31). An id list is read 1,000 ids at a time and ordered in memory, so any length stays below the databases'
bind limits; `DoShortcodeFilter` hands the step's render context to the handlers (`ShortcodeRendering`). The tags go through
`tag_escape` and must be elements of the KSES `post` list (else `dl`, `dt`, `dd`); without HTML5 galleries the
markup carries WordPress's inline style block and row breaks. Each image is `wp_get_attachment_image` without loading
attributes (the content tags add them at priority 12), linked to the attachment's page (`attachmentPageLink`, the
site's permalinks), to its file (`link="file"`) or not at all (`link="none"`); a link without an image shows the
title, else the file's name. Captions go through `wptexturize` with the chain's registry. Without the media module
`NoRenderMedia` has no attachments, so every gallery renders as nothing, as WordPress renders a gallery without
images. `DoShortcodeFilter` makes the rendered post the scope's current post while the shortcodes run.

### The audio and video shortcodes

`AudioShortcode` and `VideoShortcode` are WordPress's `wp_audio_shortcode` and `wp_video_shortcode` with the
mediaelement library, through the media module's `MediaPlayers` (`org.quarkword.media.markup`), which the REST API's
attachment descriptions share. They exist only with the media module: without it there are no player beans and
`[audio]`/`[video]` keep their text, as an application without media has no attachments to play (a configuration
fact, not a difference). Each call takes the next number of its kind for the request (`audio-POST-N`, `video-POST-N`
and the `?_=N` source argument), whatever it renders; inside a request the numbers are the media module's
request-scoped `PlayerCounters`, outside one the render scope holds them. The post is the scope's current post (0
without one). A `src` whose file type (WordPress's MIME list, end-anchored, a final line feed allowed) is not one of
the player's extensions gives the `wp-embedded-audio`/`wp-embedded-video` link, except YouTube and Vimeo links for
the video; without a `src` or an extension attribute naming its own type, the post's first attached file of the kind
(`RenderMedia.firstChildOfType`, by menu order) plays, and with none the shortcode renders as nothing. Booleans follow
`wp_validate_boolean`, `preload` must be exactly `none`, `metadata` or `auto`, sources are written for `src` then the
extensions in WordPress's order with their URL's MIME type and `?_=N` added through `add_query_arg` (PHP's
`parse_str` limits included), and the fallback link is the first source. A video wider than the theme's
`content-width` is scaled with PHP's arithmetic and rounding, its attributes are written through `absint`, the
wrapper's width through PHP's integer cast; a YouTube source gets `https` without `feature`, a Vimeo source is
rebuilt from its host and path with `loop=1` or `loop=0`. A player that renders queues the style `wp-mediaelement`
and the scripts `wp-mediaelement` (and, for a video, `mediaelement-vimeo`, first when the source is Vimeo).

Attachment URLs written while rendering (galleries, the players' attached files, srcsets and attachment images)
use `https` in place of `http` once a chain step's render context says the request is secure
(`RenderContext.secure()`, WordPress's `is_ssl()` for `wp_get_attachment_url`); URLs written in the content are left as
they are.

### Embeds

`RunShortcodeFilter` (8.1) is WordPress's `run_shortcode`: `do_shortcode` with only `[embed]` registered and shortcodes
inside HTML tags left alone. `AutoEmbedFilter` (8.2) is `autoembed`: line feeds inside markup are hidden behind
`<!-- wp-line-break -->` (`Formatting.replaceInHtmlTags`), then, when `http://` or `https://` (any case) starts the
text or follows white space or `>`, a URL alone on its line (white space around it kept, `\r\n` lines too) and then a
URL alone in a `<p>` or `<p ...>` (any case) is embedded; a URL with other text on its line, after `<br />`, or inside
`<a>` or `<li>` is not. Every placeholder becomes a line feed again, wherever it came from. Both run with the rendered
post as the current post, and both go through `EmbedShortcode`, WordPress's `WP_Embed::shortcode`:

- The URL is the shortcode's content, else a non-empty `src`; `&amp;` in it becomes `&`; it is not trimmed. The
  attributes are the shortcode's (strings) merged over the defaults (integers): the theme's content width, 500 when it
  has none or 0, and `min(ceil(width × 1.5), 1000)`; autoembed passes none.
- The embed handlers come first (`EmbedHandlers.matchInContent` of the oembed module): an audio or video file URL
  gives the `[audio]`/`[video]` shortcode text that `DoShortcodeFilter` renders at 11 (the video's `width` and
  `height` when the shortcode gave both, through PHP's integer cast); a YouTube `/v/` or `/embed/` URL gives
  autoembed's answer for its watch URL. Nothing of it is cached.
- A URL whose host is the host of the site's `home` is not embedded (D39).
- With a current post the cache is the post's meta (`EmbedCache` over the posts module's `InternalPostMeta`): the key
  is `md5(URL + PHP serialize(attributes))`, so rows WordPress wrote are found; `_oembed_<key>` holds the HTML and
  `_oembed_time_<key>` the Unix time of the fetch. Without a post (a template part, a widget, any render with no
  current post) the cache is the site's `oembed_cache` post named by the key (the posts module's `OEmbedCachePosts`):
  published, the HTML or `{{unknown}}` as its content, modified at the last fetch that gave HTML. A cached value is
  used whatever its age (nothing refreshes it on render, and an update of the post keeps it); `{{unknown}}` gives the
  fallback; a value PHP counts as empty (`""`, `"0"`) is no cache. The values a request has read or written are
  remembered in its render scope (the cache posts by site and key); a write that wrote nothing (a failure, a draft
  holding the key's name) is forgotten, so the key's next use reads the post again, as WordPress looks it up on each
  use.
- Otherwise `OEmbed.html(url, width, height)` asks the allow-listed provider (width and height through PHP's integer
  cast), at most `quarkword.blocks-render.embed.max-fetches` exchanges per request (a URL no provider matches costs
  none); beyond them the URL gets the fallback and nothing is cached (D41). With a post, HTML is stored with its time
  and a failure stores `{{unknown}}` without one: added only when the key has no value, so a concurrent render's HTML
  is kept. The post's `_oembed_*` meta is read once per render scope, and a render's writes (of both steps) are
  collected and stored after autoembed in one transaction of their own under the post lock, so content with thousands
  of URLs costs one read and one write; a failed write is logged, never failing the render. Without a post, HTML
  updates the cache post or creates it, and a failure creates it with `{{unknown}}` only when there is none; nothing is
  written while a post of another status (a draft, a private, pending or trashed one) holds the key's name (D54). Each
  write is a transaction of its own under the site's post lock that reads the post again first, so two renders of one
  URL at once leave one post; the content is stored without kses, as WordPress stores it; a failed write is logged,
  never failing the render.
- Cached or fetched HTML with a `<blockquote` followed by white space whose tag holds `wp-embedded-content` queues the
  `wp-embed` script.
- The fallback: for `[embed]` a link (`esc_url`, `esc_html`), for autoembed the URL as it was.

### The `the_title`, `get_the_excerpt` and `the_excerpt` chains

The same package holds WordPress's callbacks of the other three hooks, one `TitleFilter`, `GetExcerptFilter` or
`ExcerptFilter` bean each, at WordPress's priority and position. `the_title`: `TitleTexturizeFilter` (10.0),
`TitleConvertCharsFilter` (10.1), `TitleTrimFilter` (10.2, PHP's `trim`) and `TitleCapitalPFilter` (11.0, every
`Wordpress`, inside words too). `the_excerpt`: `ExcerptTexturizeFilter` (10.0), `ExcerptSmiliesFilter` (10.1),
`ExcerptConvertCharsFilter` (10.2), `ExcerptAutopFilter` (10.3, never removed: the `do_blocks` guard is
`the_content`'s), `ExcerptUnautopFilter` (10.4) and `ExcerptContentTagsFilter` (12.0, `wp_filter_content_tags` in the
`the_excerpt` context), with `ExcerptInsecureHomeUrlFilter` (10.5, `wp_replace_insecure_home_url`) between the last
two. `the_excerpt` has no `do_shortcode`, so a shortcode in
an excerpt prints as text. The texturize and smilies beans delegate to the content chain's, so the registered
shortcodes and the site's options are read once. A caller such as the REST API renders an excerpt as WordPress does:
`get_the_excerpt` on the stored excerpt, then `the_excerpt` on the result; the caller adds the `Protected:` and
`Private:` title prefixes and decides what a password-protected post shows, as WordPress's `get_the_excerpt()` and
REST controller do before the filters run.

`get_the_excerpt` is `TrimExcerptFilter` (10.0), WordPress's `wp_trim_excerpt`: an excerpt that is not blank after a
PHP trim is manual and passes unchanged; a blank one is generated from the context's post, else the scope's current
post (without either it is generated from no content, as in WordPress: empty, or the "more" text alone for a negative
length). The text is what `get_the_content('')` gives with the request's main query setting the post up, whatever
loop the post comes from, as WordPress's `generate_postdata` does: the main query's content page (at least 1), shown
in full (the more tag written as its `<span>`) when the post is the queried object of a single post or page view, or
when it has several pages and the page is above 1, with no more link (`ContentPages.shown`); a post neither shown in
full nor past its first page, and any post without a main query, gives `PostTeaser.of(content)`: page one of a
`<!--nextpage-->` post (a line feed right before or after a break dropped, the `core/nextpage` delimiters dropped,
a leading break dropped once), cut at the first `<!--more-->` (`<!--more`, any text without a line feed, `-->`)
with the cut text's tags balanced; when that page names the `core/more` block (`<!-- wp:more ` or
`<!-- wp:core/more `), each `<!-- wp:more` or `<!-- /wp:more` up to the first ` -->` on its line is removed before the
cut, as WordPress does; a page without a more tag is left as stored. Then, as WordPress:
the registered shortcodes are stripped, `ExcerptBlocks.remove` (`excerpt_remove_blocks`) keeps the allowed leaf
blocks and the flattened children of the wrapper blocks, hidden blocks and the rest dropped, each kept block
rendered through the pipeline (so ids and assets are consumed), the footnote markers go, and the `the_content` beans
run as a fresh pass without `DoBlocksFilter` and `wp_filter_content_tags`, so block content keeps `wpautop` here and
the request's hook state is untouched. Every `]]>` becomes `]]&gt;`, and `wp_trim_words` cuts the text to
`RenderContext.excerptLength()` words (55 when the caller gives none) with ` [&hellip;]`.

### Insecure home URLs

`InsecureHomeUrl` is WordPress's `wp_replace_insecure_home_url`, run by `InsecureHomeUrlFilter` on `the_content` and
`ExcerptInsecureHomeUrlFilter` on `the_excerpt`, with its gate `wp_should_replace_insecure_home_url`, read from the
site's options once per request, as `SmiliesFilter` reads them (`home` and `siteurl` without their trailing slashes and backslashes, as
`get_option` gives them): the option `https_migration_required` is truthy, `home` (with the scheme it
states) and `siteurl` both read with the scheme `https` (exactly: `HTTPS://` does not count, nor does a value with
white space before it), and both have the same host (case-sensitive). Then every occurrence of the `http://` form of
the home URL (`home` trimmed, with `https://` as its scheme, a path kept) becomes the
`https://` form, and in a second pass over that result every occurrence of the same pair with each `/` written `\/`
(JSON-escaped). The replacement is a plain, case-sensitive substring replacement: there is no boundary check (see
Security notes). The site is read as on a plain-HTTP request (D46).

`HttpsMigration` observes `OptionChanged` and sets the flag as WordPress's `update_option_home` callback does: when an
existing `home` changes (adding or deleting it does nothing), both values lose their trailing `/` and `\`, and the new
one with every `https://` written `http://` equals the old one, the flag is set to `true` (in the transaction that
changed `home`); any other change of `home` deletes it. A truthy `fresh_site` option writes `false` instead, over an
existing flag only; QuarkWord keeps no `fresh_site` (D45).

### Content tags and loading optimisation

`ContentTags.filter(html, context, renderContext)` is WordPress's `wp_filter_content_tags`, behind `ContentTagsFilter`
and `ExcerptContentTagsFilter`. It finds every `<img` and `<iframe` tag as WordPress's pattern does (lower case, one
ASCII white-space character, then anything up to the next `>`) and reads each tag with WordPress's substring probes,
not with an HTML parser: ` width="` needs a space before it and double quotes, so a line feed before an attribute,
single quotes or an upper-case name defeat a probe, and an attribute value holding ` src="` or `<img` counts as part
of the tag. An image naming an attachment (`wp-image-N` anywhere in the tag, any ASCII case) gets its width and height
from the file name when it has neither (an inline `style="width: Npx;"` rescales them) and a srcset and sizes when it
has no srcset (its end becomes ` />`); then every image gets `decoding`, `loading` or `fetchpriority` as
`LoadingOptimization` decides, inserted after every `<img` of the tag text, and `auto, ` in front of the sizes of a
lazy image (read with the HTML tag processor); an iframe without a `loading` attribute gets `loading="lazy"` when it
is not in the viewport. Each distinct tag text is processed once, at its first occurrence, and its result replaces
every occurrence in WordPress's order, so a later tag whose text ends an earlier one (a tag inside an attribute value)
is replaced inside it too; the content is rebuilt in one pass. The first call of a request queues the inline style
`wp-img-auto-sizes-contain`.

`LoadingOptimization` is `wp_get_loading_optimization_attributes`. In the loop of the main query
(`RenderContext.mainLoop()`, which REST answers false), the first media of the request, up to
`quarkword.blocks-render.omit-loading-threshold` (default 3), are in the viewport and the rest lazy; the first
in-viewport image of at least 50,000 pixels gets `fetchpriority="high"`, once per request; an existing `loading` or
`fetchpriority` decides instead and is not counted. Outside the loop everything is lazy. A header template part's
content (the `template_part_header` context, which the template-part block passes) is in the viewport wherever it
renders, before, in or after the loop; there only a medium of at least 50,000 pixels counts, and the content tags
hand an iframe over as 100 by 100 pixels, as WordPress does, so an iframe they filter is never counted.
A header image (the `get_header_image_tag` context, `HeaderImage`) follows the same rule: in the viewport wherever it
renders, before the header, in or after the loop, after the footer, and counted only at 50,000 pixels or more.
Once the page's header has started (`RenderScope.startHeader()`, a Qute template's page) and until the main query's
loop or the page's footer starts (`RenderScope.startFooter()`), media outside the loop are in the viewport too: an
image of at least 50,000 pixels counts and may take the high-priority slot, a smaller one does not count, by the same
pixel rule for an iframe (never counted through the content tags); after the loop, and after the footer has started
on a page that runs no loop (a missing page), they are lazy again and not counted. A given `decoding` is answered as
given, an empty one included (the caller then leaves the attribute out).
The other areas' contexts (`template_part_footer`, `template_part_uncategorized`, ...) follow the loop. Media a renderer makes itself
(a featured image), and the content tags of content filtered in another context (a template part's
`template_part_<area>`, `the_excerpt`), get nothing while `the_content`'s `do_blocks` step renders them, as WordPress gives
media made inside `the_content` in another context nothing and leaves them to its content tags
(`ContentPass.inTheContent()`). Only that
step is marked: a shortcode or an embed of `the_content` that makes media through the four-argument
`LoadingOptimization.attributes` must run itself inside `ContentPass.inTheContent` to get the same answer. The count and
the slot live in `RenderScope.contentMedia()`, so every post of one request shares them.
`quarkword.blocks-render.lazy-loading` (default true) is `wp_lazy_loading_enabled`. The `template` context gets no
loading attributes, only srcset, sizes and dimensions.

Attachments come from `RenderMedia`: `attachment(id)` and `attachments(ids)` give the view the content tags read
(sizes, srcset, dimensions from a file name, the edit marker); `attachments(ids)` reads the list together, as
WordPress primes its post cache (one query for the posts and one for their media rows, in the order given, missing ids
left out); inside a render, each attachment read by id is read once per request and site, as WordPress's object cache
keeps it, and a write to it in the request (an edit, a save) forgets the read; `attachmentImage(id, size, attr, loading)` is
`wp_get_attachment_image` through the media module's `AttachmentImage`, with the loading attributes the caller computed
(empty inside another content filter, as WordPress gives nothing there). The view also gives the attachment's file URL
(`wp_get_attachment_url`), its stored alternative text, its type, and the width and height its metadata stores when
they are integers (a string width counts as none, as PHP's `is_int` reads it). `imageSrc(id, size)` is
`wp_get_attachment_image_src`, the main file when there is no file of that size. `mediaTracks(query, type)` lists the
audio or video attachments of a gallery-shaped query with what a playlist track writes: title, caption, description,
file URL, type, the display keys of `wp_get_attachment_id3_keys` that are not empty (an empty set is PHP's empty array,
`[]` in JSON), whether any metadata is stored, the stored width and height, the track's own featured image at `full`
and `thumbnail`, and `wp_get_attachment_link`. `MediaRenderMedia` serves them from the media module's stored
attachments, with the site's image sizes and the theme's content width; without the media module the
default bean answers no attachment and the content tags add only the loading attributes.

### Template tags: post thumbnails, the custom logo and the header image

Three of WordPress's template tags live here as public types, so that the core block renderers and the theme
module print the same bytes (each an `@ApplicationScoped` bean, reading the current site on every call and running in
the request's render scope):

- `PostThumbnails`: `thumbnailId(post)` (`get_post_thumbnail_id`, the post read as the viewer reads it, so a post the
  viewer may not read has none), `html(post, size, attr)` (`get_the_post_thumbnail`: the caller's `class` or
  `attachment-<size> size-<size>`, then `wp-post-image`; the loading attributes of the `the_post_thumbnail` context,
  none while `the_content` renders the caller; the full image for a size the theme does not register), `url(post,
  size)` (`get_the_post_thumbnail_url`), `alt(post)` (the thumbnail's raw alternative text) and `prime(posts)`
  (`update_post_thumbnail_cache`).
- `CustomLogo`: `html()` is `get_custom_logo()`: the attachment the `custom_logo` mod names (the `site_logo` option
  first) as `wp_get_attachment_image(id, 'full')` with `class="custom-logo"`, the site name as its alternative text
  when the attachment has none, in the viewport and never counted (it takes the high-priority slot when it is large
  enough), inside `<a href="HOME/" class="custom-logo-link" rel="home">` (`aria-current="page"` on the unpaged front
  page and the unpaged blog home that is not the posts page), or inside `<span class="custom-logo-link">` with an
  empty alternative text on the unpaged front page of a theme whose `custom-logo` support asks for
  `unlink-homepage-logo`. `logo(resize)` gives the parts, the image written at the dimensions `resize` gives (the site
  logo block's width).
- `HeaderImage`: `html(attr)` is `get_header_image_tag(attr)`: `""` without an image (the `remove-header` mod, an empty
  mod, a value that is not a text, a URL whose protocol is refused such as `javascript:`, the random-header values,
  and no mod without a `default-image`); else `<img src width height alt ... />`. The source is the `header_image`
  mod, else the `custom-header` support's `default-image` with `%s` the template directory URI (a child theme's
  parent) and `%2$s` the stylesheet directory URI; a stored mod is never formatted. It is trimmed, given `http` (or
  `https` on a secure request) in place of any `word://` scheme or before `//`, and sanitised as `esc_url_raw`. Width
  and height are the `absint` of `header_image_data`'s values when it holds them, else of the support's (`0` without
  one); `alt` is the raw alternative text of the attachment `header_image_data` names (else `""`, never the site
  name). The caller's attributes replace a value in place or follow; an attachment header without a caller `srcset`
  adds the srcset and sizes of the shown dimensions; the loading attributes of the `get_header_image_tag` context
  follow; an empty `loading`, `fetchpriority` or `decoding` is left out; every value is attribute-escaped.
  WordPress's random headers (`random-default-image`, `random-uploaded-image`) pick one of the registered default
  headers or of the uploaded ones; QuarkWord has neither registry, so those values print no image, as WordPress does
  when it has none to pick from (an open gap after 1.0).

### The block-hooks pass

`BlockHooksFilter` (`org.quarkword.blocksrender.runtime.chain`, a `ContentFilter` at WordPress's `the_content`
priority 8) is `apply_block_hooks_to_content_from_post_object`: `BlockHooks.apply(content, post, stylesheet)` parses the
content and writes it back through `WpBlocks.serializeCanonical`, so every post is normalised before `do_blocks` runs
even when nothing is hooked (`core/` prefixes stripped, attribute JSON re-encoded with `\u003c`-style escapes for
`<`, `>`, `&`, `--`, quotes and backslashes, `1.0` as `1`, invalid JSON as no attributes, canonical delimiter spacing,
empty content as the void form, a block whose whole content is `0` as void, `core/template-part` without a `theme`
given the active stylesheet). The parsed tree first loses the `0` chunks WordPress's parser drops (`ZeroChunks`).

With a post, the content is wrapped in `core/post-content` (`core/block` for a `wp_block`, `core/navigation` for a
`wp_navigation`) carrying the post's `_wp_ignored_hooked_blocks` meta as `metadata.ignoredHookedBlocks`; content
without a `<!-- wp:` delimiter is wrapped in `core/freeform` first and put back verbatim when that wrapper comes out
unchanged. The wrapper takes one of the parser's 1024 nesting levels, so a post nested 1,023 blocks deep, which
`do_blocks` accepts, is one level too deep for the pass (the parser's `BlockParseException`). The hooked blocks come from every registered type's `blockHooks` (anchor type to `before`, `after`,
`first_child` or `last_child`), in registry order: the parent's first children before its first inner block, a
block's `before` blocks, the block, its `after` blocks, the parent's last children after its last inner block; what
follows a block is decided before its inner blocks are visited, as in WordPress, which matters for single-instance types. A
block of the wrapper's type gets nothing before or after it. A type whose `supports.multiple` is set and is neither
`true` nor a list is inserted at most once per pass (not per request) and never when the content already names it;
an anchor whose `metadata.ignoredHookedBlocks` lists the type does not get it, after that type has used its one
insertion. Without a post, the content is re-serialised as it is, top-level blocks included, with no wrapper.

WordPress runs a second form of the pass when it reads a template part, from the database or from a theme file
(`BlockHooks.applyToTemplatePart`), a block template, from the database or from a theme file
(`BlockHooks.applyToTemplate`), or a registered pattern (`BlockHooks.applyToPattern`); renderers reach them through
`BlockRenders`. A part is wrapped in `core/template-part` with the part's `_wp_ignored_hooked_blocks` (none for a file
part), a template and a pattern are not wrapped, and content without a `<!-- wp:` delimiter is not wrapped in
`core/freeform` (so a part's first or last child is not inserted into plain text). Each anchor block also gets the hooked types it has written into its `metadata.ignoredHookedBlocks`, whether
they were inserted or the list already named them: before, after, then first child and last child, each once, after
the values the list held, as PHP's `array_unique(array_merge(…))` writes them (text keys keep their place, number keys
are counted again from 0); a list `metadata` becomes a map of its items under `0`, `1`, … with the ignored list after
them. Single-instance types are never written down. The post-object pass writes no list. This pass also holds nothing
back before or after a `core/template-part`, its own wrapper included, as WordPress's does: a type hooked before or
after a template part lands around every nested part, and around the wrapper too, so taking the wrapper off (the text
after the first delimiter's end and before the last delimiter's start) keeps the wrapper's own delimiters and drops
those hooked blocks; with only an `after` type the part's content ends in a stray `<!-- /wp:template-part -->`.

### Ids and the stored styles

`RenderScope.uniqueId(prefix)` and `uniquePrefixedId(prefix)` are WordPress's `wp_unique_id` (one counter for every
prefix) and `wp_unique_prefixed_id` (one counter per prefix), both from 1 and never reset while the request lives, so
the ids of a second post rendered in the same request continue where the first stopped. `WpIds.fromValues(data,
prefix)` is `wp_unique_id_from_values`: the prefix and the first 8 hex digits of the MD5 of `wp_json_encode(data)`,
where `data` is an array or an object (empty data is logged at debug and hashes `[]`). `PhpJsonEncode.encode(node)` is
that `wp_json_encode` with the default flags, as PHP writes a value decoded with `json_decode(..., true)`: `/` as `\/`,
every non-ASCII character as a lower-case `\uXXXX` escape (surrogate pairs for the astral plane), a double with the
shortest digits that read back the same and no fraction on an integral value (`2.0` is `2`, `-0.0` is `-0`,
`1e17` is `1.0e+17`), an integer beyond 64 bits as a float, a map keyed `"0"`, `"1"`, … in order as a list and `{}` as
`[]`, keys in their order. `tryEncode` is empty where PHP's `json_encode` gives `false`: a value 512 containers deep,
NaN or an infinity; `fromValues` then hashes the empty string, as WordPress hashes `false`.
`tryEncode(node, hexTag, unescapedSlashes)` adds PHP's `JSON_HEX_TAG` (`<` and `>` as `\u003C` and `\u003E`) and
`JSON_UNESCAPED_SLASHES` (`/` as it is), the flags of the core archives block's dropdown script. The writer is the
shared PHP JSON library's `PhpJson` (`libs/php-json`), which the theme.json library's global styles content filter
uses too.

`RenderScope.assets()` collects, besides the style, script and module handles blocks enqueue (a style handle only when
the `StyleRegistry` knows it or an `addInlineStyle` of the request registered it), the inline CSS of style
handles (`addInlineStyle(handle, css)`, `wp_add_inline_style` on a handle registered without a source, which it
registers when the registry does not know it, as WordPress's callers do with `wp_register_style(handle, false)`: CSS holding
`</style>` loses a wrapping `<style>` tag and is trimmed, and `""` and `"0"` are ignored, as there), the bare `<style>` tags of `wp_enqueue_block_support_styles` (`addSupportStyle(css, priority)`) and
markup for the end of the body (`addFooterMarkup(html)` at `wp_footer` priority 10, `addFooterMarkup(html, priority)`;
`footerMarkup()` in the order `wp_footer` prints it, by priority and then in the order added). `printStoredStyles()`
is what `wp_enqueue_stored_styles` and the inline style printer produce for a classic theme's footer, hoisted into
`<head>` by WordPress 7.1.3's template buffer: the style queue in enqueue order, with the stored-style handles enqueued
at the end, as WordPress enqueues them after every block has enqueued: `core-block-supports` with the `block-supports`
store's rules (merged by selector in first-added order, never optimized; prettified with the
`/** Core styles: block-supports */` banner first when `quarkword.blocks-render.script-debug` is on, which also prints
the banner alone for an empty store, as WordPress does), then `wp-style-engine-{store}` for every other store with CSS
in store creation order; a handle a block enqueued earlier keeps its place. Every queued handle with inline CSS prints as `<style id="{handle}-inline-css">`, a newline, the CSS
strings joined with newlines, a newline, `/*# sourceURL={rawurlencode(handle)}-inline-css */`, a newline, `</style>`
and a newline; the id is attribute-escaped and a `</style` inside the CSS (any ASCII case) becomes `\3c\2fstyle`.
`printSupportStyles()` prints the bare tags (`<style>` + CSS + `</style>` and a newline, the same escape) by priority
and then in insertion order. Printing changes nothing, so the front page can print once and REST never prints.
`inlineStyles(handle)` gives the inline CSS of one handle, in order. For a page that prints its styles itself (the
theme module), `storedStyleCss()` gives the stored-style handles' CSS, keyed by handle in the order
`printStoredStyles()` queues them and as `addInlineStyle` would keep it, and `supportStyleTags()` the bare tags in
insertion order, each with its priority (`Timed(priority, html)`); `footerItems()` the footer markup with its
priorities, and `footerItems(true)` the footer markup and the support tags together, in the one order they were added
in (a classic theme's support tags are `wp_footer` callbacks too). `AssetCollector.AUTO_SIZES_HANDLE` and
`AUTO_SIZES_CSS` are the auto-sizes style's handle and CSS. The public `StyleTags` prints the same forms
(`inline(handle, css)`; `inline(handle, css, sourceUrl)` for an inlined stylesheet named by its address; and
`support(css)`) for other modules, and `runtime.StyleText.escape(css)` is the `</style` escape alone.

`CollectedRenderedAssets` is the core `RenderedAssets` bean a page asks once it has rendered its content (the front
module's fallback page does): `lateHeadMarkup()` is what goes right before `</head>` and `footerMarkup()` what ends the
body, computed once per request from the request's scope. Every head starts with the `wp-img-auto-sizes-contain`
inline style, which WordPress prints on every page (README D21). For a classic theme (the active theme not a block
theme; `quarkword.theme.synthetic.block-theme` false without a theme module) they are where WordPress 7.1.3's template
buffer leaves them: the head gets `printStoredStyles()` and then the
duotone support's `core-block-supports-duotone` (enqueued at `wp_footer` 10, after the stored styles), and the body
ends with what `wp_footer` prints, by priority: the footer markup and the support tags of priorities below 10 (the
playlist templates at 0, a support tag of 1), the duotone SVG filters, then the footer markup and support tags of
priority 10 and above in the order they were added (WordPress hooks its duotone callback when it loads, before the
callbacks a render adds: the image lightbox's overlay, a block-level presets tag). For a block theme the duotone rules
join the `block-supports` store first and the head gets the stored styles and every support tag; the body ends with the
footer markup around the SVG filters in the same priority order. With the theme module its own head and footer place
them as WordPress does (support tags at their priority, those of priority 1 after the title), and this bean is not
asked. Outside a request and outside `ScopeAccess.run` both
are empty.

## Configuration

| Key | Default | Meaning |
|---|---|---|
| `quarkword.blocks-render.script-debug` | `false` | WordPress's `SCRIPT_DEBUG`: prettified stored styles, unminified duotone SVG. |
| `quarkword.blocks-render.omit-loading-threshold` | `3` | `wp_omit_loading_attr_threshold`: how many images and iframes of the main loop load eagerly. |
| `quarkword.blocks-render.lazy-loading` | `true` | `wp_lazy_loading_enabled`, for every context. |
| `quarkword.blocks-render.max-depth` | `512` | How deep blocks may nest in parsed content (1 to 1,024), and the render depth of one request: a nested block takes one level, a re-entry from a renderer or a block filter 32. Deeper content is left as stored, and a render past the request's depth gives `""` (D11). |
| `quarkword.blocks-render.max-blocks` | `100000` | How many block renders one request may run, however started (at least 1). Once they are used, a render started from inside a render (a synced pattern, a post content block, a template part, a navigation's menu, a post template's item) gives `""`, with one warning per request (D11). |
| `quarkword.blocks-render.max-output` | `67108864` | How many characters the renders started from inside a render may write in one request (at least 1), a nested one's counted again in each such render around it, and the block bindings values count too, at their length before escaping; past it, as for `max-blocks`, and no bindings source is called (D11). |
| `quarkword.blocks-render.embed.max-fetches` | `20` | oEmbed provider exchanges one request may start for the content's embeds (D41). With the core blocks module, the cover's embedded video backgrounds are counted apart against the same number, so a request starts at most twice this many exchanges, each within `quarkword.oembed.timeout`. |

The oEmbed providers and their HTTP limits are the oembed module's (`quarkword.oembed.*`, its README). Every key is
read at start-up. The theme's supports, content width, stylesheet and kind come from the active theme: without a theme
module, from core's `quarkword.theme.synthetic.*` keys (core's README).

## WordPress mapping

One bean or class per WordPress callback or function (WordPress 7.1.3). Chain beans are in
`org.quarkword.blocksrender.runtime.chain`, block supports in `org.quarkword.blocksrender.runtime.supports`; the
priority is WordPress's, the position the order of the callbacks registered at that priority.

| QuarkWord | WordPress | Hook, priority |
|---|---|---|
| `ContentPassStart` | (the pass flags of the hook table) | `the_content`, −999 |
| `BlockHooksFilter`, `BlockHooks` | `apply_block_hooks_to_content_from_post_object` | `the_content`, 8 |
| `RunShortcodeFilter` | `WP_Embed::run_shortcode` | `the_content`, 8 |
| `AutoEmbedFilter`, `AutoEmbed` | `WP_Embed::autoembed` | `the_content`, 8 |
| `DoBlocksFilter`, `Pipeline.doBlocks` | `do_blocks` (and the `_restore_wpautop_hook` guard) | `the_content`, 9 |
| `TexturizeFilter` | `wptexturize` | `the_content`, 10 |
| `AutopFilter` | `wpautop` | `the_content`, 10 |
| `ShortcodeUnautopFilter` | `shortcode_unautop` | `the_content`, 10 |
| media `PrependAttachmentFilter` | `prepend_attachment` | `the_content`, 10 |
| `InsecureHomeUrlFilter`, `InsecureHomeUrl` | `wp_replace_insecure_home_url` | `the_content`, 10 |
| `RestoredAutopFilter` | `wpautop` as `_restore_wpautop_hook` re-adds it | `the_content`, 10 (last) |
| `CapitalPDangitFilter` | `capital_P_dangit` | `the_content`, 11 |
| `DoShortcodeFilter`, `CoreShortcodes` | `do_shortcode`, `$shortcode_tags` | `the_content`, 11 |
| `ContentTagsFilter`, `ContentTags` | `wp_filter_content_tags` | `the_content`, 12 |
| `SmiliesFilter` | `convert_smilies` | `the_content`, 20 |
| `TitleTexturizeFilter`, `TitleConvertCharsFilter`, `TitleTrimFilter` | `wptexturize`, `convert_chars`, `trim` | `the_title`, 10 |
| `TitleCapitalPFilter` | `capital_P_dangit` | `the_title`, 11 |
| `TrimExcerptFilter`, `PostTeaser`, `ExcerptBlocks` | `wp_trim_excerpt`, `get_the_content('')`, `excerpt_remove_blocks` | `get_the_excerpt`, 10 |
| `ExcerptTexturizeFilter`, `ExcerptSmiliesFilter`, `ExcerptConvertCharsFilter`, `ExcerptAutopFilter`, `ExcerptUnautopFilter`, `ExcerptInsecureHomeUrlFilter` | `wptexturize`, `convert_smilies`, `convert_chars`, `wpautop`, `shortcode_unautop`, `wp_replace_insecure_home_url` | `the_excerpt`, 10 |
| `ExcerptContentTagsFilter` | `wp_filter_content_tags` | `the_excerpt`, 12 |
| `Pipeline.renderBlock`, `RenderedBlock` | `render_block`, `WP_Block` | |
| `PipelineBlockRendering` | `render_block` for `/wp/v2/block-renderer` | |
| `PipelineBlockRenders`, `BlockInstance.render` | `new WP_Block(...)`, `WP_Block::render`, post-template's `core/null` inner render, `the_post()` for one loop item, `do_blocks` for a renderer, `apply_block_hooks_to_content_from_post_object`, the hooks pass of `get_block_template`, `get_block_file_template` and the pattern registry | |
| `TemplatePartFiles` (`NoTemplatePartFiles` by default) | `get_block_file_template` for `wp_template_part` | |
| `BlockAttributes` (validating through `RestSchema` of `quarkword-lib-wp-rest-schema`) | `WP_Block::prepare_attributes_for_render`, `rest_validate_value_from_schema` | |
| `ZeroChunks` | the parser's `0` chunk rule | |
| `ParagraphClassFilter` | `block_core_paragraph_add_class` | `render_block_core/paragraph` |
| `TemplateContextFilter` | `_block_template_render_without_post_block_context` | `render_block_context` |
| `TypographyFilter`, `FontSizeRewrite` | `wp_render_typography_support` | `render_block`, 10.0 (`SupportOrder.TYPOGRAPHY`) |
| `InlineNoteMarkersFilter` | `wp_strip_inline_note_markers` | `render_block`, 10.1 (`INLINE_NOTES`) |
| `PresetsClassFilter` | `_wp_add_block_level_presets_class` | `render_block`, 10.2 (`PRESETS_CLASS`) |
| `ElementsClassFilter` | `wp_render_elements_class_name` | `render_block`, 10.3 (`ELEMENTS_CLASS`) |
| `LayoutFilter`, `LayoutStyle`, `ChildLayout`, `ResponsiveLayout`, `GapValues` | `wp_render_layout_support_flag`, `wp_get_layout_style`, `wp_get_child_layout_style_rules`, `wp_sanitize_block_gap_value` | `render_block`, 10.4 (`LAYOUT`) |
| `PositionFilter` | `wp_render_position_support` | `render_block`, 10.5 (`POSITION`) |
| `AspectRatioFilter` | `wp_render_dimensions_support` | `render_block`, 10.6 (`DIMENSIONS`) |
| `DuotoneFilter`, `DuotoneState`, `DuotoneSvg`, `DuotoneColors`, `DuotonePresets` | `WP_Duotone::render_duotone_support` and the `WP_Duotone` collections, filters and editor settings | `render_block`, 10.7 (`DUOTONE`) |
| `BackgroundFilter` | `wp_render_background_support` | `render_block`, 10.8 (`BACKGROUND`) |
| `VariationClassFilter` | `wp_render_block_style_variation_class_name` | `render_block`, 10.9 (`VARIATION_CLASS`) |
| `VisibilityFilter` | `wp_render_block_visibility_support` | `render_block`, 10.10 (`VISIBILITY`) |
| `CustomCssClassFilter` | `wp_render_custom_css_class_name` | `render_block`, 10.11 (`CUSTOM_CSS_CLASS`) |
| `StatesFilter`, `StateRules`, `StateSelector` | `wp_render_block_states_support`, `wp_build_state_selector` | `render_block`, 10.12 (`STATES`) |
| (the core blocks module's renderers) | `block_core_gallery_data_id_backcompatibility`, `block_core_latest_posts_migrate_categories`, `block_core_navigation_typographic_presets_backcompatibility`, `block_core_query_disable_enhanced_pagination` | `render_block_data`, 10.0–10.3 (left free) |
| `ElementsDataFilter` | `wp_render_elements_support_styles` | `render_block_data`, 10.4 (`DATA_ELEMENTS`) |
| `ParentLayoutDataFilter` | `wp_add_parent_layout_to_parsed_block` | `render_block_data`, 10.5 (`DATA_PARENT_LAYOUT`) |
| `VariationDataFilter`, `VariationNames` | `wp_render_block_style_variation_support_styles` | `render_block_data`, 10.6 (`DATA_VARIATION`) |
| `CustomCssDataFilter`, `CustomCssProcessor` | `wp_render_custom_css_support_styles`, `WP_Theme_JSON::process_blocks_custom_css` | `render_block_data`, 10.7 (`DATA_CUSTOM_CSS`) |
| `PresetsPreRender`, `PresetStylesheet` | `_wp_add_block_level_preset_styles` | `pre_render_block`, 10.0 (`PRE_PRESETS`) |
| `GroupInnerContainerFilter` | `wp_restore_group_inner_container` | `render_block_core/group`, 10.0 (`GROUP_RESTORE`) |
| `ImageOuterContainerFilter` | `wp_restore_image_outer_container` | `render_block_core/image`, 10.0 (`IMAGE_RESTORE_LAYOUT`) |
| `DuotoneImageFilter` | `WP_Duotone::restore_image_outer_container` | `render_block_core/image`, 10.1 (`IMAGE_RESTORE_DUOTONE`) |
| `BlockWrapper` (`DefaultBlockWrapper`) | `get_block_wrapper_attributes`, `WP_Block_Supports::apply_block_supports`, `wp_apply_colors_support` with `supports.color` on | |
| `AlignSupport` | `wp_apply_alignment_support` | wrapper registry, `@Priority(1100)` |
| `CustomClassNameSupport` | `wp_apply_custom_classname_support` | wrapper registry, 1000 |
| `GeneratedClassNameSupport` | `wp_apply_generated_classname_support` | wrapper registry, 900 |
| `ColorsSupport` | `wp_apply_colors_support` | wrapper registry, 800 |
| `TypographySupport` | `wp_apply_typography_support` | wrapper registry, 700 |
| `BorderSupport` | `wp_apply_border_support` | wrapper registry, 600 |
| `SpacingSupport` | `wp_apply_spacing_support` | wrapper registry, 500 |
| `DimensionsSupport` | `wp_apply_dimensions_support` | wrapper registry, 400 |
| `ShadowSupport` | `wp_apply_shadow_support` | wrapper registry, 300 |
| `AriaLabelSupport` | `wp_apply_aria_label_support` | wrapper registry, 200 |
| `AnchorSupport` | `wp_apply_anchor_support` | wrapper registry, 100 |
| `DefaultFluidTypography` (`FluidTypography`) | `wp_get_typography_font_size_value`, `wp_get_typography_value_and_unit`, `wp_get_computed_fluid_typography_value` | |
| `DefaultViewportMediaQueries` (`ViewportMediaQueries`) | `WP_Theme_JSON::get_viewport_media_queries` | |
| `DefaultRegisteredBlockStyles` (`RegisteredBlockStyles`) | `WP_Block_Styles_Registry::is_registered` with nothing registered; no inline CSS | |
| `NoVariationCss` (`BlockStyleVariationCss`) | the variation stylesheet of `wp_render_block_style_variation_support_styles` (empty without the global styles module, D33) | |
| `BlockAssetHandles.style` | `generate_block_asset_handle($name, 'style')` | |
| `BlockSelectors` | `wp_get_block_css_selector` | |
| `Supports`, `ParsedBlocks` | `block_has_support`, `wp_should_skip_block_supports_serialization`, the parsed block as `serialize()` and `wp_json_encode` see it | |
| `CaptionShortcode` | `img_caption_shortcode` | `[caption]`, `[wp_caption]` |
| `GalleryShortcode` | `gallery_shortcode` | `[gallery]` |
| `AudioShortcode`, `VideoShortcode` (media `MediaPlayers`) | `wp_audio_shortcode`, `wp_video_shortcode` | `[audio]`, `[video]` |
| `EmbedShortcode`, `EmbedCache` | `WP_Embed::shortcode`, the `_oembed_*` post meta | `[embed]` |
| `HttpsMigration` | `wp_update_https_migration_required` | `update_option_home` |
| `LoadingOptimization` | `wp_get_loading_optimization_attributes` | |
| `PostThumbnails` (`ScopePostThumbnails`) | `get_post_thumbnail_id`, `get_the_post_thumbnail`, `get_the_post_thumbnail_url`, `update_post_thumbnail_cache` | |
| `CustomLogo` (`SiteCustomLogo`) | `get_custom_logo` | |
| `HeaderImage` (`SiteHeaderImage`) | `get_header_image_tag`, `get_header_image`, `get_custom_header` | |
| `RequestRenderScope`, `Ids` | the request's globals and statics: `$post`, the post data (`$pages`, `$page`, `$more`), `wp_unique_id`, `wp_unique_prefixed_id`, `in_the_loop`, `uniqid`, the renderers' seen-id guards, the object cache of posts | |
| `ScopeInteractivityData` | `wp_interactivity_state`, `wp_interactivity_config` (collected, not printed) | |
| `ScopeRenderChains` | `get_the_title`, `post_password_required`, `get_the_password_form`, `the_content()`, `the_excerpt()`, `_wp_apply_block_content_filters`, `generate_postdata`'s page state, `get_the_content()`, `wp_link_pages`, `apply_filters('the_content')`, `apply_filters('the_title')`, `WP_Embed::run_shortcode`, `WP_Embed::autoembed`, the text pass of `get_the_block_template_html` | |
| `WpIds`, `PhpJsonEncode` | `wp_unique_id_from_values`, `wp_json_encode` | |
| `CollectedAssets`, `StoredStyles`, `CollectedRenderedAssets` | `wp_enqueue_style`/`_script`, `wp_add_inline_style`, `wp_enqueue_stored_styles`, `wp_enqueue_block_support_styles` and the inline style printer | `wp_head`, `wp_footer` |
| `ClassicGlobalSettings` | `wp_get_global_settings`, `wp_get_global_styles` (classic theme, without the global styles module) | |
| `ActiveThemeSupports` | `current_theme_supports`, `get_theme_support` | |

## Behavior worth knowing

- **One request is one WordPress request.** Ids (`wp-container-N`, `gallery-N`, `audio-POST-N`), the loading
  attributes' counters, the stored styles and the restored `wpautop` order are shared by every post rendered in one
  HTTP request, so a REST collection numbers its second post's ids after the first's, as WordPress does. Outside a
  request, `ScopeAccess.run` gives the outermost call a fresh scope.
- **The REST API renders outside the loop.** Its images are all lazy and none gets `fetchpriority`; the front
  page's main loop counts the first ones as in the viewport.
- **Block posts lose `wpautop` for their own pass**, then get it back at the end of priority 10 for the rest of the
  request; a classic post rendered after a block post in the same request therefore keeps a lone shortcode's `<p>`.
- **The renderer writes, it does not only read**: the first render of a post with an embed stores the `_oembed_*`
  cache rows WordPress would store, in one transaction of its own at the end of the render.
- **Without the media module** galleries render as nothing, `[audio]` and `[video]` keep their text and images keep
  their markup (only the loading attributes are added).
- **Content the parser refuses** (deeper than `quarkword.blocks-render.max-depth`, more than a million blocks) is
  left as stored by every block pass, with a warning: WordPress's parser has no limit (D11).
- **Renders past the request's depth are empty.** A block render beyond `quarkword.blocks-render.max-depth` levels of
  the whole request (re-entries from renderers and block filters included, 32 levels each) gives `""`, with one warning per request: a
  page that reaches itself through renderers keeps its other blocks (D11).
- **Renders past the request's render budget are empty.** Once a request has run `quarkword.blocks-render.max-blocks`
  block renders, or its renders started from inside a render have written `quarkword.blocks-render.max-output`
  characters, every further render started from inside a render gives `""`, with one warning per request (D11).
- **Embeds and HTTPS follow the render context**: a context that says the page is secure turns attachment URLs,
  attachment page links and the smilies' base to `https`, as `is_ssl()` does in WordPress.
- **Raw attributes for the render filters, prepared ones for the wrapper.** The `render_block` and `render_block_data`
  supports read the block's attributes as the parser gives them (a mistyped value reaches them, and each treats it as
  WordPress does); `BlockWrapper` and the `WrapperSupport` beans read the attributes prepared against the type's
  schema, so an invalid `align` or `textColor` is gone before they run.
- **The supports patch the first tag.** Every `render_block` support adds its classes and inline CSS to the first
  element opener of the block's output, skipping text, comments and closers, whatever the tag is (an `IMG`, an SVG
  element, an uppercase or unquoted tag). Output with no tag gets no class, while the rules of a child layout and of
  duotone are still stored, as in WordPress.
- **The request's counters are shared.** `wp-container-N` (position), the block style variation instances and the
  custom duotone ids take numbers from the request's one `wp_unique_id` counter, and the `wp-elements-` ids from the
  `wp_unique_prefixed_id` counter of their prefix, across every post of the request; so a number depends on what
  rendered before it, a position type the theme does not allow still uses one up, and a variation without a
  stylesheet still takes its number (D33).
- **Static blocks are trusted.** A static block's saved markup is the editor's: the colour, typography, border,
  spacing and dimensions classes and inline styles it carries render as saved, never recomputed from or checked
  against the attributes, as in WordPress; the wrapper path is for dynamic blocks only, and the render filters add
  only what WordPress adds on render.
- **The root gap is `24px`.** WordPress's own theme.json sets the root `styles.spacing.blockGap` to `24px`, classic
  themes keep it (the shipped `GlobalSettings` holds it), and it shadows a block type's `__experimentalDefault` gap
  (columns' `2em`), which counts only when a theme sets the root gap to null; a grid layout falls back to `24px` even
  on a classic theme.
- **Only `__experimentalSkipSerialization` counts.** A block.json `skipSerialization` key without the prefix is
  ignored on render, as in WordPress, so the styles it names are still serialised.

## Performance and safety

- Every scanner in `src/main` is hand-written and linear; the module uses no regular expressions (`NoRegexTest`).
  Where WordPress's regular expressions give up on large inputs (PCRE's backtrack limit), QuarkWord keeps going and the
  difference is a D-row (D8, D18, D26).
- Rendering recurses once per block nesting level. `quarkword.blocks-render.max-depth` (default 512) bounds it so a
  render fits a 1 MB worker thread (`HostileRenderTest.theDefaultRenderDepthFitsAOneMegabyteThread`); the parser's
  own cap is 1,024 levels and a million blocks. The same levels bound renderers that render blocks themselves, for the
  whole request: a re-entry takes 32, and a post that renders itself through renderers stops at the limit on a
  512 KB thread in a fresh interpreting JVM and on a 1 MB thread (`DepthBudgetTest`).
- `wpautop` output is bounded by lib-wp-formatting's limit (D10), shortcode expansion to 64 levels (D12), and embeds to
  `quarkword.blocks-render.embed.max-fetches` provider exchanges per request (D41); the oEmbed fetch itself has the
  oembed module's timeouts and size limits. A post's `_oembed_*` meta is read once per render scope and written once.
- Gallery id lists are read 1,000 ids at a time, so any length stays below the databases' bind limits.
- The hostile tests (`HostileRenderTest`, `HostileSupportsTest`) render 1 MB posts, 10,000 blocks, 1,023-deep trees,
  10,000 unmatched URLs and huge attributes within 10 seconds and `200 × size + 10 MB` of allocation.

## Parity testing

`BlocksRenderParityTest` (with `-Pwp-parity`, php 8.4 with `pcntl`) compares the module with WordPress 7.1.3, booted
without a database by `src/test/php/render-driver.php` over the release tree of `testing/wp-scenario`, with the fixture
posts and attachments of `render-fixtures.json` and the harness block types of `test-blocks.php`. The cases are grouped
by theme and then by request group, and one php process boots for each batch of at most 2,500 cases of one theme
(`ORACLE_BATCH`), split only between whole request groups (a larger group runs alone), so every php run stays far below
the oracle's 10-minute limit; each request group runs in a forked child, so the cases of a group share one WordPress
request. The run prints `blocks-render parity: N oracle calls, the slowest S s`.

- The hand cases of `render-parity-cases.json` and the recorded block-supports items; a recorded output must also equal WordPress's answer.
  The `do_blocks`, `render_block` and excerpt cases render with every block support on the case's theme, and each
  request's style queue takes the handles WordPress registers on that theme (the core blocks' from
  `testing/wp-core-blocks`, `wp-mediaelement` and the harness's own).
- Generated families, 2,000 cases each, seeded `blocks-render-<family>` (`RenderArbitraries`): `do_blocks`,
  `render_block`, `apply_block_hooks`, `the_content` (with canned oEmbed answers), `the_title`, `get_the_excerpt`,
  `the_excerpt`, `excerpt_remove_blocks`, `content_tags`, `do_shortcode` (captions, galleries, players over the
  fixtures), `insecure_home_url` (under the options of a site before and after its move to HTTPS), `page` (a single
  post's page with every block support, embeds, a password cookie and HTTPS), and `chains`, one text through
  `the_content`, `the_title` and the generated and the manual `the_excerpt` as WordPress's default filters run them.
  The block-supports families add realistic posts as the block editor saves them: `supports-content` (core group,
  columns, column, buttons, button, cover, paragraph, heading, image and quote nested up to six levels, every support
  mixed, with theme.json viewport overrides, on the classic, block, viewport, Twenty Twenty-Five and harness classic
  themes), `supports-layout` (layout trees with child layouts, gaps and responsive overrides, also on the gapfalse and
  nolayout themes), `supports-typography` (fluid font sizes on the fluid themes), `supports-colours` (colours, element
  styles and states), `supports-presets` (block-level presets, block visibility and duotone), `supports-wrapper` (the
  probe dynamic blocks' wrapper path with generated extras), `supports-functions` (the supports functions called
  directly) and `supports-page` (full classic pages). They compare the HTML, the block-supports store, the inline styles,
  the duotone collections and the support style tags; the run prints each family's case count.
  A generated case that differs is shrunk (`DeltaShrinker`, the first 3, 12 rounds each) and written to
  `target/wp-parity-failures.json`, whole values in `target/wp-parity-generated-differences.json`.
- `render-parity-skip.txt` lists every deliberate difference with its D label; an entry that no longer differs fails
  the run, and a QuarkWord exception fails it whatever the list says. `KnownDifferenceLabelsTest` (a plain unit test)
  checks that the list and the table below name the same labels: every row has an entry or a `none` line, and a row
  marked "no longer a difference" has none.
- The block-supports hand cases replay the two block-supports recordings (`supports-cases/bs-*.jsonl`, `bt.jsonl`,
  on the reader themes) and add WordPress's answers for the first tag every support patches and for full supports
  pages; button widths are left out of the generated families, since core/button's own renderer writes them (the
  core blocks module's; the `t13-button-width` line of D1).
- The run renders block style variation instances through the theme.json library (a test bean built on the harness's
  registered block types and each theme's recorded block styles and settings), so the instance classes, the
  `block-style-variation-styles` CSS and the `wp-settings-`/`wp-custom-css-` hashes of blocks with a variation are
  compared with WordPress.
- The run prints `blocks-render parity: N cases, M comparisons, 0 differences` (45502 cases, 133778 comparisons) and
  must reach `MIN_COMPARISONS` (133,700). CI runs it in the WordPress parity build and checks that its report shows
  it ran (`require-tests-ran.sh`) and that `supports-content` ran at least 2,000 cases;
  `supportsFamiliesMeetTheirMinimum` checks every supports family's 2,000 cases.

This run boots WordPress without a database, so it cannot show what a render reads from one: the main query, loop
items, adjacent posts, titles and password forms. `integration-tests/core-blocks` compares those on a real database:
WordPress 7.1.3 over MySQL and a QuarkWord application with the core blocks, the front module and this one, each
building the same site and rendering the same front-end requests (see `testing/wp-render-parity`).

## Security notes

- **The insecure-URL replacement has no boundary check** (WordPress's own behaviour, copied for fidelity). After a
  site's move to HTTPS, `http://example.org` is replaced wherever it occurs in rendered content, so
  `http://example.org.evil.com/` becomes `https://example.org.evil.com/` and, with a home of `https://example.org/blog`,
  `http://example.org/blogger` becomes `https://example.org/blogger`. The replacement only ever upgrades a scheme in
  front of the site's own home URL text: it adds no markup and cannot turn a safe URL into a script URL, but it can
  change a link to a look-alike host from `http` to `https`. Content authors who rely on such links keeping their
  scheme should not; the replacement is off unless `https_migration_required` is set.
- **Embeds are fetched while rendering, for anonymous visitors too.** The first render of a post with an embed
  URL asks the provider, whoever views it (WordPress does the same); only the allow-listed providers of the oembed
  module are asked, never the page a URL names (no discovery, D38), at most `embed.max-fetches` exchanges per request
  (D41), and the answer is cached in the post's meta, so later views ask nothing. HTML from a provider not named in
  `quarkword.oembed.trusted-providers` is filtered as WordPress filters a discovered provider's.
- **Block-level presets that inject CSS are dropped** (D43), a deliberate deviation from WordPress. WordPress prints a
  group's `settings` presets as they are saved, so any author who can publish a post can save a palette colour such as
  `red;}body{display:none`: its `}` closes the variables rule and `body{display:none` becomes a page-wide rule of the
  page's styles, which hides or restyles the whole page for every visitor. QuarkWord drops every entry whose value or
  slug holds `{`, `}` or `;`, or a CSS escape of one; the rest prints as in WordPress.
- **The style engine's injections are copied.** The colour, typography, border, spacing, dimensions, background,
  layout, position, elements and states supports build their CSS through the style engine and
  `safecss_filter_attr` as WordPress does, so the behaviour the style engine README's Security notes describe reaches
  rendered posts: a `;` inside a style value adds declarations to the block's inline style or stored rule (any
  property the sanitiser allows), a background image URL goes into `url('…')` unescaped, and layout values reach the
  stored CSS as PHP interpolates them, the sanitiser being the guard. An author can therefore add any declaration the
  sanitiser allows to the block they wrote, as in WordPress. Whether to harden these values (a deviation from WordPress's output) is decided in the security review of public pages (M3k).
- **No CSS closes its style tag.** Every inline style and support style tag the module prints writes a `</style`
  inside its CSS (any ASCII case) as `\3c\2fstyle`, as WordPress's printer does, and `wp_add_inline_style`'s cut of a
  wrapping `<style>` tag is kept; custom CSS holding anything tag-like is refused before it is scoped
  (`SupportsPageTest.noSupportOutputClosesAStyleTag` checks every support's output with `</style><script>` values).
  Custom CSS is author-controlled CSS by design: authors without `edit_css` have it stripped when they save.
- **Request state stays in its request.** Ids, recursion guards, the post cache and the interactivity state live in
  the request's `RenderScope`, never in a static field or an application-scoped bean, so two visitors rendering at the
  same moment, on one site or two, never see each other's state (`RenderScopeStateDbTest`). The post cache is kept per
  viewer, so a post one viewer may read never reaches another through it; posts primed for a loop are primed into it
  with the same read rule, and the request's attachment reads are kept per site.
- **Protected posts are decided per post.** `RenderChains.passwordRequired` asks the request's own cookie (or a REST
  request's `password` parameter) for every post of a loop, so a list shows the content of the posts whose password the
  visitor gave and the form for the others, and a REST render without either shows every protected post's form.
- **A post that reaches itself through renderers stops.** Every render of a request counts against one depth budget
  (D11), so a synced pattern or template part that includes itself renders its recursive part empty instead of
  exhausting the thread's stack. Content that holds the same stored blocks many times over (a synced pattern holding
  several references to another, on many levels) stops at the request's render budget (D11), so one public page
  cannot make a request render billions of blocks and exhaust the heap every site shares.
- **Bound values are user content.** A block bindings value is written as WordPress writes it, never trusted: rich text
  through `wp_kses_post`, an attribute as the HTML API escapes it, and a URL attribute through `esc_url`, refused (the
  saved value stays) when nothing is left of it, so a bound `javascript:` address never becomes a link, and a quote or a
  script tag in a value never becomes markup. The parsed block and the registered types are never changed, and a value a
  source gives counts against the request's render budget (D11). A value WordPress cannot print, or a source that
  throws, keeps the saved value with one warning per request (D52) instead of failing the page. Which posts, meta keys
  and terms a core source may read is decided as WordPress decides it (a meta key must be registered for REST and not
  protected, a post must be publicly viewable or readable by the viewer); those rules are the core blocks module's (its
  "Block binding sources" and security notes).

## Source policy

`src/main/resources/org/quarkword/blocksrender/classic-global-settings.json` is WordPress 7.1.3's
`wp_get_global_settings()` and `wp_get_global_styles()` for a classic theme without theme.json, dumped from a WordPress
boot by `runtime/src/test/php/dump-settings.php`. Its values originate in WordPress's `wp-includes/theme.json` and the
core blocks' `block.json` files (GPL-2.0-or-later); they are configuration data copied for fidelity, and the file's
`about` member names the source. No WordPress code is in this module.

## Differences from WordPress

| # | Difference |
|---|---|
| D1 | Without the core blocks module (`quarkword-core-blocks`), dynamic core blocks render without their own renderers: `core/site-title` and `core/navigation-link` render without the markup WordPress writes for them (the site title, the link), and `core/button` lacks what its own render callback writes for a `dimensions.width` (`has-custom-width wp-block-button__width wp-block-button__width-50` and `--wp--block-button--width: 50;`). With that module, each renders as WordPress renders it (its own differences are that module's): the button's renderer writes the width, compared by that module's markup comparison, and the site title and the navigation link write their markup (that module's `ElementsWithCoreBlocksTest` compares the same items, alone and inside a group with element colours). |
| D2 | The attribute validator (lib-wp-rest-schema, its D1) does not evaluate the regular-expression keywords of a block attribute schema: a `pattern` is not checked (the value is accepted) and `patternProperties` match no key (such a key is accepted without validation). No core block declares either; the module's main code uses no regular expressions. |
| D3 | A `metadata.ignoredHookedBlocks` attribute, or a decoded `_wp_ignored_hooked_blocks` post meta, that is a scalar (a decoded JSON string such as `"x"`, a number, `true`) stops WordPress with a type error (`in_array()` on a non-array) and the page fails; QuarkWord treats it as an empty list and inserts the hooked blocks. A stored container value (a PHP-serialised array in WordPress, which `json_decode()` refuses with a type error) also fails the page there; QuarkWord uses it as the list. A list or a map of names behaves as in WordPress (exact text matches); a textual meta that is not JSON (`abc`, blank text) decodes to nothing in both and ignores nothing. In the pass WordPress runs over a template part, a block template or a registered pattern, which writes the hooked types into each anchor's list, a `metadata` attribute that is text, a number or `true` also stops WordPress, because it cannot write the list into it; QuarkWord replaces it with an object that holds only the written list. A scalar list is replaced by the written list there. |
| D4 | No `hooked_block_types`, `hooked_block` and `hooked_block_{type}` filters: WordPress plugins change the hooked blocks through them, and QuarkWord offers no SPI for that yet. The hooked blocks are the registered types' `blockHooks`, and a hooked block is always inserted as its void delimiter with no attributes. |
| D5 | The block-hooks pass writes attributes through lib-wp-blocks, so that library's documented serialisation differences carry over to the re-serialised content: an integer beyond 64 bits that a caller put into a block stays exact (WordPress writes a float such as `1.2345678901234567e+19`; a parsed one is a float in both), a number that overflows is written as `null` (WordPress drops all attributes, so the block renders without its attributes on any post, as the pass re-serialises every post; the same holds for the post's `_wp_ignored_hooked_blocks` meta on the wrapper, which only shows when a stray closer leaks the wrapper's opener into the output), `{"0":"x","1":"y"}` stays an object (WordPress writes a list) and `{}` stays `{}` (WordPress writes `[]`). The `0` chunk rule (lib-wp-blocks D5) does not carry over: the pass drops the chunks WordPress drops. |
| D6 | Without the theme module (`quarkword-theme-qute`) no `<link>` or `<script>` tag is printed: a queued handle prints only its inline CSS, and its dependencies are neither printed nor checked. With the theme module, registered handles with a stylesheet print as WordPress prints them; script handles and modules still print nothing (an open gap until the assets module). Script handles and module ids are queued without a registry check, where WordPress drops a script nobody registered. A `handle?args` is split on its first `?` and the handle queued, where WordPress also keeps `args` as the handle's query string. `addInlineStyle` on a handle the registry does not know registers it as inline-only, where `wp_add_inline_style` on an unregistered handle does nothing (WordPress's own callers register such a handle without a source first, which gives the same result, including a handle enqueued before that registration, which joins the queue then). The counters, hashes and printed inline markup match WordPress. |
| D7 | A format check (`hex-color`, `date-time`, `email`, `ip`, `uuid`) on an attribute value that is not a string, which only happens when the schema has no type or a type that is not built in: WordPress's string functions stop with a PHP type error on a list or a map (and `ip` on any value that is not a string), so the page fails; QuarkWord refuses the value, as it refuses every other non-string there (WordPress does too where its functions take the value). The same holds for the enum comparison's format sanitising (`sanitize_hex_color`, `sanitize_url`) of a list or a map, and for the other values and schemas WordPress's validator stops on (lib-wp-rest-schema, its D2: the attribute is dropped). |
| D8 | `wp_add_inline_style` cuts a wrapping `<style>` tag out of CSS that holds `</style>` with a backtracking regular expression; on about 1.6 MB of `</style>` followed by `<style>x` repeats PCRE gives up (backtrack limit) and WordPress silently drops the whole inline CSS. QuarkWord's linear scan keeps the CSS, cut as the expression would have cut it. A size artefact of PCRE, not a rule; 160 KB of the same shape is kept by both. |
| D9 | (no longer a difference: the core block types carry WordPress's style handles and the style registry knows the handles WordPress registers, so the queued handles match WordPress) |
| D10 | `wpautop` whose output would exceed the configured limit (lib-wp-formatting's `AutopOptions`, 16 MB or 64 × the input by default): WordPress builds the paragraphs however long it takes (about 10 s for 85 KB of such text) and runs out of memory, failing the page, only on larger text; QuarkWord's `AutopFilter` (and `ExcerptAutopFilter` on `the_excerpt`) passes the step's input on without paragraphs, logs a warning, and the rest of the chain runs; the same holds for `TrimExcerptFilter` when the excerpt generation hits that limit, which passes the stored excerpt on. |
| D11 | A post whose blocks nest more than `quarkword.blocks-render.max-depth` levels deep (default 512, at most lib-wp-blocks's parse cap of 1,024), or that holds more than a million blocks (the parser's other limit); the block-hooks wrapper takes one level, so a post exactly that deep renders through `do_blocks` but not through the hooks pass: WordPress's parser has no limit; QuarkWord's `BlockHooksFilter`, `DoBlocksFilter` and `ExcerptBlocks` each leave the content as stored, with a warning, and the wpautop guard still applies to it. The bound is a deliberate safety bound, as WordPress has no limit: the default keeps a render within a 1 MB thread stack; the parity harness parses to 1,024 levels. Renderer re-entry: every block render of a request, however started (the pipeline, a renderer's `Pipeline.doBlocks`, `BlockInstance.render`, `BlockRenders`), counts against one request-wide depth of `max-depth` levels, one per nested block and 32 per re-entry from a renderer or a block filter; a render past it gives `""` with one warning per request, and a renderer's `doBlocks` renders content the parser refuses as `""`: WordPress has no such limit (its own guards against a post rendering itself come with the renderers that need them). Render budget: one request runs at most `quarkword.blocks-render.max-blocks` block renders (default 100,000), however started, and the renders started from inside a render write at most `quarkword.blocks-render.max-output` characters (default 67,108,864; a nested render's characters count again in each such render around it); once either is used up, every render started from inside a render gives `""`, and a synced pattern, a post content block, a template part, and a navigation whose blocks come from a post write `""` themselves, wrapper and all, with one warning per request. The top-level call's own blocks still render. Every block bindings value a source gives counts against `max-output` too, at its length before escaping (`wp_kses_post`, the attribute escaping and `esc_url` can lengthen it by a bounded factor, such as `&` becoming `&#038;`), wherever its block renders, the top level included (inside a render started from inside a render it counts again with that render's characters); once the budget is used up, no bindings source is called and each binding keeps its saved value, under the same one warning. WordPress has no such budget: content that holds the same stored blocks many times over (six synced patterns on each of twelve levels, each holding the next, would render about two billion blocks) runs until PHP's memory or time limit stops that one request, where in QuarkWord it would take the heap and the processors every site shares. With the core blocks module, the guards against content rendering itself key a synced pattern's `ref` and a post content block's context `postId` by the post id PHP's `(int)` reads (`7`, `"7"`, `" 7"`, `"07"`, `"7.0"` and `"+7"` are one key); WordPress keys them by the value as a PHP array key, so a synced pattern holding its own id spelled another way renders once more per spelling there (one holding four spellings nests sixteen copies) and once in QuarkWord. |
| D12 | Shortcode handlers that expand their content more than 64 levels deep (lib-wp-shortcode's `ShortcodeOptions.maxDepth`): WordPress has no limit; QuarkWord's `DoShortcodeFilter` leaves the content as it arrived at that step, with a warning. |
| D13 | There is no `block_default_classname` filter: the generated wrapper class of a dynamic block is always `wp-block-` plus the block name (`/` as `-`, a leading `core-` dropped), where a WordPress plugin can rename or remove it through that filter. QuarkWord offers no SPI for that; a type without `supports.className` gets no generated class in both. |
| D14 | The allowed blocks of a generated excerpt are WordPress's constants: there are no `excerpt_allowed_blocks` and `excerpt_allowed_wrapper_blocks` filters, so a plugin cannot add a block type to excerpts (QuarkWord offers no SPI for that yet). |
| D15 | A shortcode handler that runs the `the_content` chain while a block post's own pass is between `do_blocks` and the restored `wpautop`: WordPress runs the inner pass with no `wpautop` at all, then its restore hook fires twice and leaves `wpautop` at priority -1 for the rest of the request, which corrupts every later block post of that request. QuarkWord runs the inner pass with the restored `wpautop` and leaves the request's order as it is. No core shortcode does this. |
| D16 | Without the core blocks module (`quarkword-core-blocks`), the `playlist` shortcode is a registered name whose text is kept (so `wptexturize` and `shortcode_unautop` treat it as WordPress does), but it is not rendered: WordPress prints its player markup. With that module, its `[playlist]` renders as WordPress renders it (its own differences are that module's), and replaces the kept text. |
| D17 | More than about a thousand inline note markers (`<mark class="wp-note">`) in one block: WordPress's tag processor flushes its queued removals part-way and leaves one marker pair (from the 1,002nd sibling note on) or one bare `</mark>` or one whole marker (999, 1,000 and 1,500 nested notes) in the rendered output; `InlineNoteMarkersFilter` collects the spans and splices the content once, so every marker is unwrapped and the text kept, as WordPress does up to 1,001 siblings and at exactly 1,001 nested notes. The raw content keeps the markers in both. |
| D18 | WordPress removes the `core/more` delimiters of an excerpt's teaser with a backtracking regular expression; when an unclosed `<!-- wp:more` or `<!-- /wp:more` (a void `<!-- wp:more /-->` is one) is followed by about 1,000,000 bytes with no line feed and no ` -->` (PHP's `pcre.backtrack_limit`), PCRE gives up and WordPress's teaser, and so the generated excerpt, is empty. QuarkWord's linear scan keeps the text. A size artefact of PCRE, not a rule: 66,666 openers of 15 bytes on one line agree, 66,667 differ, and one opener followed by 999,900 bytes agrees. |
| D19 | `FluidTypography.fontSizeValue`'s settings argument is typed JSON: an object merged over the theme settings, or a boolean (the deprecated fluid switch). WordPress's `wp_get_typography_font_size_value` passes its settings argument through `wp_parse_args`, which also reads a text as a URL query string (`typography[fluid]=1` turns fluid typography on); QuarkWord treats a text, a number or a list as no override (debug log). No core caller passes text. |
| D20 | A non-empty array where the typography support expects a text value (`style.typography.fontFamily`, `fontStyle`, `fontWeight`, `letterSpacing`, `textDecoration` or `textTransform`): WordPress's legacy preset conversion stops with a PHP type error (`str_contains()` on an array) and the page fails; QuarkWord leaves that value out (debug log) and renders the block's other supports. |
| D21 | The inline style `wp-img-auto-sizes-contain` is queued when the content tags first run in a request, after the handles queued before them, so `AssetCollector.styles()` lists it there; WordPress enqueues it first in every page's head (`wp_head`, priority 0), content or not. A page prints it where WordPress does, once, first in the head: `CollectedRenderedAssets` without the theme module, the theme module's style queue with it. |
| D22 | (no longer a difference: the media of the `get_header_image_tag` context, and the media outside the loop once the page's footer has started (`RenderScope.startFooter()`), are decided as WordPress decides them) |
| D23 | There are no filters on the content tags: `wp_img_tag_add_width_and_height_attr`, `wp_img_tag_add_decoding_attr`, `wp_img_tag_add_loading_attr`, `wp_iframe_tag_add_loading_attr`, `wp_img_tag_add_auto_sizes`, `wp_content_img_tag`, `pre_wp_get_loading_optimization_attributes`, `wp_get_loading_optimization_attributes`, `wp_min_priority_img_pixels`, `max_srcset_image_width`, `wp_calculate_image_srcset(_meta)`, `wp_calculate_image_sizes`, `wp_get_attachment_image_attributes`; WordPress plugins change the result through them. Lazy loading is one switch for every context (`lazy-loading`), and the threshold is a configuration value where WordPress reads its filter at the first use of each request. |
| D24 | (no longer a difference: on a secure request a srcset in rendered content switches the uploads folder's URL to `https` when its host is the request's, as WordPress does; a storage on another host keeps its `http` URLs in both) |
| D25 | An array where the layout support expects text: a `layout.type`, `layout.orientation`, `layout.justifyContent` or `layout.verticalAlignment` attribute that is a list or a map stops WordPress with a PHP type error (the layout definition lookup, `sanitize_title`, the alignment map lookup) and the page fails, as do a list or map `contentSize` or `wideSize` of a constrained layout (`explode`) and a list or map `tagName` of a group on any theme (`preg_quote`); QuarkWord treats the type as unknown (no layout class, the dangling `wp-block-<name>-`), leaves that orientation, justification or alignment out, treats such a size as unset and leaves such a group's markup as it is (debug log), and renders the block's other classes. |
| D26 | The classic group inner container (`render_block_core/group` without a theme.json) is wrapped by WordPress with a backtracking regular expression; when the text after the group's opener runs to 999,997 bytes or more without a closing tag that only white space separates from a line end (a group without its closing tag, or one whose last closer is followed by text), PCRE gives up (`pcre.backtrack_limit`) and WordPress renders the block as an empty string. QuarkWord's linear scan leaves the group unwrapped, as WordPress does for the smaller sizes: 999,996 bytes after the opener agree, 999,997 differ (measured with a single-line unclosed group). A size artefact of PCRE, not a rule. |
| D27 | A child layout whose parent layout WordPress cannot read: any child with child-layout keys (flex or grid, at the base or a breakpoint) under a parent whose `layout` attribute is a text, a number or a boolean stops WordPress with a PHP type error (`array_intersect_key()`), and a child with a column start or span under a parent (of any layout type) whose `minimumColumnWidth` is a non-empty list or map stops it with another (`explode()`); the page fails. QuarkWord counts such a parent layout as empty, leaves the container query out for such a width (debug log), and renders the block's other classes and rules. |
| D28 | There are no `img_caption_shortcode`, `img_caption_shortcode_width` and `shortcode_atts_caption` filters and no `post_gallery`, `use_default_gallery_style`, `gallery_style` and `shortcode_atts_gallery` filters: a caption is always WordPress's default markup and width, and a gallery always WordPress's default markup, with the style block exactly when the theme does not declare HTML5 galleries. |
| D29 | A gallery in a feed: WordPress writes a line break and one linked image per line (with `link="none"` the raw shortcode attributes leak onto the `<img>`); QuarkWord has no feeds until M3l and writes the page form. |
| D30 | A right-to-left locale floats WordPress's old-markup gallery items right (`float: right;`); QuarkWord has no locales yet and always floats them left. |
| D31 | Gallery and playlist orders QuarkWord cannot reproduce: their `orderby` and `order` are read as every query reads them (`PostOrders`), so `rand` is random as in WordPress, but a seeded `RAND(n)` is random too, where WordPress's MySQL repeats the order for a seed (posts D45); `comment_count` ties every attachment, because QuarkWord stores no comments; `title` and `name` compare by the database's collation (WordPress's MySQL one), and for an `ids`/`include` list by their ASCII-lower-cased text in code-point order. |
| D32 | The post being rendered is not checked again as a gallery's parent: QuarkWord's callers render a post's content only once the viewer may see it (its password given, its status readable), where WordPress checks it again, so its own gallery shows wherever its content shows. |
| D33 | Without the global styles module (`quarkword-global-styles`) block style variations render no stylesheet: WordPress renders an instance's CSS from theme.json (the variation's styles, elements and inner blocks scoped to `.is-style-<name>--<n>`) and gives the block that class; the global styles module replaces the shipped `NoVariationCss` and does the same (this module's parity run renders the instances through the theme.json library, as that module does), and without it a block naming a styled variation (Twenty Twenty-Five's `is-style-section-1`, the core `is-style-outline` button of every theme) gets no instance class and adds no `block-style-variation-styles` CSS. It still takes its instance number, so the request's later `wp_unique_id` numbers (`wp-container-N`, duotone and variation ids) are WordPress's. Without that module a block with such a variation and custom CSS or block-level presets gets a different `wp-custom-css-` class (and rule) or `wp-settings-` class than WordPress, since those hashes cover the `className`, which carries the instance class in WordPress: they are the classes WordPress gives the same block where the variation is not registered. |
| D34 | A block style variation `ref` that is an array stops WordPress with a PHP type error (`explode()`) and the page fails; QuarkWord drops that key (debug log), as it drops a `ref` that names nothing. A `ref` path is read in the merged theme.json's `version`, `settings` and `styles`; WordPress's merged data also holds the theme's `templateParts` and `customTemplates`, which QuarkWord's settings do not carry. |
| D35 | A video WordPress must scale to the content width (or to 640 pixels in the admin) whose numbers PHP cannot divide: a width or height with no number (`width="abc"` while the content width is set, `height=""` or `height="abc"` with a wider width) stops WordPress with a PHP `TypeError`, and a zero width under a negative content width (`width="0"`, content width −5) with a `DivisionByZeroError`; the page fails. QuarkWord keeps the given dimensions (`MediaPlayersTest`). |
| D36 | There are no `wp_audio_shortcode_override`, `wp_video_shortcode_override`, `shortcode_atts_audio`, `shortcode_atts_video`, `wp_audio_shortcode_library`, `wp_video_shortcode_library`, `wp_audio_shortcode_class`, `wp_video_shortcode_class`, `wp_audio_shortcode`, `wp_video_shortcode` and `wp_mediaelement_fallback` filters, nor the filters of the functions they call (`wp_audio_extensions`, `wp_video_extensions`, `mime_types`, `get_attached_media_args`, `get_attached_media` and `wp_get_attachment_url`): the players are always WordPress's default mediaelement markup (QuarkWord offers no SPI for that yet). The admin's 640-pixel limit applies only to a caller that renders for the admin; the content chain never does. |
| D37 | Duotone values WordPress stops on with a PHP type error: a colour of `style.color.duotone` that is itself an array (WordPress writes it as `Array` in the class, as here, then fails while building the SVG filters at the end of the page: QuarkWord leaves the colour out of the filter), a duotone selector or a nested `__experimentalSelector` that is an array, and a theme duotone preset that is not an object or whose `slug` is an array (left out). Each is logged at debug. |
| D38 | Embeds ask only the oembed module's allow-listed providers and never discover (oembed D1 and rest-wp-v2 D55): WordPress asks its 55 built-in providers and, for any other URL, fetches the page and uses the oEmbed endpoint its `<link>` names; QuarkWord leaves such a URL as written (or links it, for `[embed]`) and caches `{{unknown}}`. Providers not named in `quarkword.oembed.trusted-providers` have their HTML filtered as WordPress filters a discovered one (WordPress trusts its 55). A provider's 501 is a failure, where WordPress asks again for XML. |
| D39 | A URL on this site's own host (`home`) is not embedded: WordPress answers a URL of one of its own posts with the post's embed HTML (the embed template, an iframe of `?embed=true` with two random secrets); QuarkWord has no embed template yet (post-1.0) and gives the fallback, asking and caching nothing, so a later version can embed them; an `_oembed_*` row WordPress already wrote for such a URL (imported content) is ignored. The embed handlers still play the site's own audio and video files. |
| D40 | (no longer a difference: an embed rendered without a post is cached in the site's `oembed_cache` post named by the cache key, as WordPress caches it) |
| D41 | At most `quarkword.blocks-render.embed.max-fetches` (default 20) oEmbed provider exchanges per request: an embed beyond them gets the fallback and nothing is cached for it, so the next request asks again; WordPress asks every provider in one request, however many URLs the content holds. |
| D42 | There are no embed filters or handler registration: `embed_defaults`, `embed_handler_html`, `embed_oembed_html` (the `wp-embed` script is queued as WordPress's own callback does), `embed_maybe_make_link`, `embed_oembed_discover`, `oembed_ttl`, `pre_oembed_result`, `oembed_result`, `oembed_dataparse`, `oembed_fetch_url`, `load_default_embeds`, `wp_audio_extensions`/`wp_video_extensions` for the handlers, and `wp_embed_register_handler`; the classic editor's cache refresh (`usecache` off) is the editor milestone's. |
| D43 | A block-level preset (the `settings` attribute of a block that supports `__experimentalSettings`) whose value or slug holds `{`, `}` or `;`, or a CSS escape of one (`\7b`, `\7d`, `\3b`, any case, any leading zeros), is dropped with its variable and classes: WordPress prints it as it is, so a palette colour such as `red;}body{display:none` adds a page-wide rule to the page's styles (a deliberate security deviation; every other entry is kept or dropped as WordPress keeps or drops it). Only `}` reaches the top level in WordPress (a `;` adds declarations inside the rule, a lone `{` unbalances it); the escapes are dropped as defence in depth, since WordPress's sanitiser passes them only inside `var()`, `calc()` or `url()`, where they are inert. The block keeps WordPress's `wp-settings-*` class; when every entry is dropped, no style tag is added. |
| D44 | A block-level preset entry that is text, or whose `slug` is a list or a map, stops WordPress with a PHP type error and the page fails; QuarkWord leaves that entry out (debug log) and prints the others. |
| D45 | QuarkWord keeps no `fresh_site` option, so a site's first move of `home` to HTTPS always sets `https_migration_required` and enables the insecure-URL replacement; WordPress leaves it off on a site still marked fresh (one with no content edits since installation). A `fresh_site` option written by an application is read as WordPress reads it. |
| D46 | The insecure-URL gate reads the home URL as on a plain-HTTP request, and there is no `wp_should_replace_insecure_home_url` filter: on an HTTPS request WordPress's `home_url()` always uses `https`, so a site whose stored `home` is `http://` but whose `siteurl` is `https://` with the flag set gets its `http://` home URLs upgraded on secure requests only; QuarkWord never upgrades them for such a site. |
| D47 | There is no late block type registration: WordPress adds the support attributes (`style`, `align`, `textColor`, `layout`, …) only to the types registered before its block supports are set up (`init` priority 22), so a type a plugin registers later keeps such a value unvalidated and its supports see it as saved; QuarkWord registers every type at start-up, so every type gets the support attributes and an invalid value is dropped before the wrapper supports read it (blocks README, rest-wp-v2 D50). |
| D48 | (no longer a difference: with the theme module the active theme's style partials register their block styles, named by slug or the kebab case of the title; without it no theme is installed) |
| D49 | A REST render never shows the password form's invalid-password notice: WordPress applies its rule (the `wp-postpass_` cookie set and the referrer equal to the post's permalink) in REST requests too, but QuarkWord's REST requests have no front-end page whose referrer and cookie the main-query view reads, so the default view (and the front module's view outside a front-end page) answers no notice. |
| D50 | Without the core blocks module (`quarkword-core-blocks`) no core binding source is registered, so a binding to `core/post-meta`, `core/post-data`, `core/term-data` or `core/pattern-overrides` keeps the saved attribute, as WordPress does for a source nobody registered. With that module, each binds as in WordPress, and its differences are that module's. Twenty Twenty-Five's `twentytwentyfive/format` comes with the theme module, for the sites whose theme declares it. Sources of an application's own (`BlockBindingSource` beans) bind as in WordPress. |
| D51 | A password-protected post's content never shows through another post's blocks: after a post loop nested in a loop item, WordPress's `get_the_content()` without a post (post-content, post-time-to-read) shows the content of the post data's post (the main query's current post, or, in a REST request with no main query, the last loop item's post), even when that post's password is required and the visitor has not given it, because it checks the password of the global post only. QuarkWord shows that post's own password form instead, as its own page shows it, and post-time-to-read counts the form's words (security). |
| D52 | A binding source value WordPress cannot print stops the page there with a PHP error: a list or a map (a meta value stored as an array, a pattern override that is a list, a plugin's array), an object, a source that throws, or arguments a core source cannot read (a `core/post-meta` `args.key` that is a non-empty list or map). QuarkWord keeps the saved attribute, as for a source that has no value, and logs one warning per request. |
| D53 | Binding sources are CDI beans registered at start-up: a name that breaks WordPress's rule (`namespace/name` in lower-case letters, digits and hyphens), a blank label, a context-key list (`usesContext`) that is null, holds a null key or cannot be read, or a name two beans share stops the start-up with a message naming the beans; the context keys are read once there. WordPress refuses such a registration with a notice and keeps the first source of the name. There is no run-time `unregister`. |
| D54 | The oEmbed cache posts never multiply: WordPress inserts a new post named `<key>-2` (then `-3`, and so on), which no lookup ever finds, on every render without a post that (a) fails to fetch while the post named by the key holds `""` or `"0"` (counted as no cache, so it asks again), or (b) fetches anything while an unpublished (any status but publish) `oembed_cache` post holds the key's name (it finds only published posts); QuarkWord writes nothing in both cases and shows what WordPress shows, so anonymous renders cannot grow the posts table without bound (security). |
| D55 | (no longer a difference: reserved and never used) |
| D56 | (no longer a difference: reserved and never used) |
| D57 | (no longer a difference: reserved and never used) |
