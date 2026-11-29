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
  `withPost(post, work)` (the global `$post`, restored afterwards), `blockToRender()` and `scriptDebug()`. Outside a
  request context, `ScopeAccess.run(work)` gives the outermost call a fresh scope that nested calls share, and
  `ScopeAccess.current()` finds it.
- `GlobalSettings` answers the merged theme.json data the block supports read. The default bean holds WordPress
  7.1.3's values for a classic theme without theme.json (`themeHasThemeJson()` false): the twelve-colour palette, the
  gradients, duotone presets, font and spacing sizes, root `styles.spacing.blockGap` of `24px`, and no
  `settings.spacing.blockGap`, `position`, `layout` or `viewport`. A theme module replaces the bean.
- `ThemeSupports` answers `current_theme_supports` for QuarkWord's synthetic theme, from
  `quarkword.blocks-render.theme.*`: `html5` (default `comment-form,comment-list,search-form,gallery,caption,style,script`),
  `responsive-embeds` and `align-wide` (true), `disable-layout-styles` (false),
  `content-width` (unset), `stylesheet` (`quarkword`), `block-theme` (false). `appearance-tools` is not configurable
  and answers false: the global settings bean would not follow it, so it waits for a theme-backed bean.
- `quarkword.blocks-render.script-debug` (default false) is WordPress's `SCRIPT_DEBUG`.

### The block pipeline

`Pipeline` (`org.quarkword.blocksrender.runtime`, `@ApplicationScoped`) is WordPress's `do_blocks` and `render_block`:
`doBlocks(content, renderContext)` parses the content and renders every top-level block, free text between blocks
included, joined without trimming; `renderBlock(parsedBlock)` renders one block. The blocks module's `BlockRendering`
SPI is served by `PipelineBlockRendering`, so `/wp/v2/block-renderer` renders through the pipeline once rest-wp-v2
calls it. For each block, in WordPress's order: the pre-render chain (each bean sees the previous bean's answer and
passes on, replaces or clears it; a present final answer, `""` included, is the block's whole output and nothing else
runs), the data filters (they may replace the parsed block), the block instance with its
context (the top level starts from the current post's `postId` and `postType`; a block keeps the keys its type uses,
its children receive everything it provides from its prepared attributes), the context filters, the inner content with
the inner blocks rendered in place (unless the renderer skips them), the `BlockRenderer` for a dynamic block (the
current post and `RenderScope.blockToRender()` are restored afterwards, whatever happens), the type's script, module
and style handles enqueued on `RenderScope.assets()`, then the output filters; a block whose output is white space only
gives its handles back.

Attributes follow `prepare_attributes_for_render`: each saved attribute is kept when valid for its schema and dropped
otherwise, never converted (`"7"` stays a string for an `integer`, `"false"` a string for a `boolean`), unknown keys
are kept, and the non-null defaults of the missing attributes follow in schema order (`BlockAttributes.prepare`).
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

### The `the_content` chain

The module's `ContentFilter` beans (`org.quarkword.blocksrender.runtime.chain`) are WordPress 7.1.3's `the_content`
callbacks, one bean each, at WordPress's priority and position (`WordPressPriority.of(p, sub)`); a caller runs them
with `Filters.ordered` and `Filters.apply`, inside a request or a `ScopeAccess.run`, and a third-party bean slots
between two steps by taking a pair WordPress leaves free. In order: `ContentPassStart` (−999: clears the pass
flags), `BlockHooksFilter` (8.0), `RunShortcodeFilter` and `AutoEmbedFilter` (8.1, 8.2; pass-throughs until the
embed shortcode lands), `DoBlocksFilter` (9.0, `do_blocks` and the wpautop guard), `TexturizeFilter` (10.0),
`AutopFilter` (10.1), `ShortcodeUnautopFilter` (10.2), `RestoredAutopFilter` (10.5, see below), `CapitalPDangitFilter`
(11.0, judicious), `DoShortcodeFilter` (11.1) and `SmiliesFilter` (20.0). `prepend_attachment` (10.3),
`wp_replace_insecure_home_url` (10.4) and `wp_filter_content_tags` (12.0) take their places as they land. The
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
`audio`, `video`, `embed`; `embed` renders as nothing at priority 11, as in WordPress, and the media shortcodes are
registered names that keep their text until their renderers land), then every `ShortcodeProvider` bean's map in bean
order (a clash with an earlier name is logged and dropped). The registry drives `wptexturize` (registered tags are
not texturized), `shortcode_unautop` and `do_shortcode`. `SmiliesFilter` reads the site's `use_smilies` (missing:
on) and `siteurl` through `OptionStore`; the image base is `siteurl` without trailing slashes plus
`/wp-includes/images/smilies/`.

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

`RenderScope.assets()` collects, besides the style, script and module handles blocks enqueue, the inline CSS of style
handles (`addInlineStyle(handle, css)`, `wp_add_inline_style` on a handle registered without a source: CSS holding
`</style>` loses a wrapping `<style>` tag and is trimmed, and `""` and `"0"` are ignored, as there), the bare `<style>` tags of `wp_enqueue_block_support_styles` (`addSupportStyle(css, priority)`) and
markup for the end of the body (`addFooterMarkup(html)`, `footerMarkup()`). `printStoredStyles()` is what
`wp_enqueue_stored_styles` and the inline style printer produce for a classic theme's footer, hoisted into `<head>`
by WordPress 7.1.3's template buffer: the style queue in enqueue order, with the stored-style handles enqueued at the
end, as WordPress enqueues them after every block has enqueued: `core-block-supports` with the `block-supports`
store's rules (merged by selector in first-added order, never optimized; prettified with the
`/** Core styles: block-supports */` banner first when `quarkword.blocks-render.script-debug` is on, which also prints
the banner alone for an empty store, as WordPress does), then `wp-style-engine-{store}` for every other store with CSS
in store creation order; a handle a block enqueued earlier keeps its place. Every queued handle with inline CSS prints as `<style id="{handle}-inline-css">`, a newline, the CSS
strings joined with newlines, a newline, `/*# sourceURL={rawurlencode(handle)}-inline-css */`, a newline, `</style>`
and a newline; the id is attribute-escaped and a `</style` inside the CSS (any ASCII case) becomes `\3c\2fstyle`.
`printSupportStyles()` prints the bare tags (`<style>` + CSS + `</style>` and a newline, the same escape) by priority
and then in insertion order. Printing changes nothing, so the front page can print once and REST never prints.

## Source policy

`src/main/resources/org/quarkword/blocksrender/classic-global-settings.json` is WordPress 7.1.3's
`wp_get_global_settings()` and `wp_get_global_styles()` for a classic theme without theme.json, dumped from a WordPress
boot by `runtime/src/test/php/dump-settings.php`. Its values originate in WordPress's `wp-includes/theme.json` and the
core blocks' `block.json` files (GPL-2.0-or-later); they are configuration data copied for fidelity, and the file's
`about` member names the source. No WordPress code is in this module.

## Differences from WordPress

| # | Difference |
|---|---|
| D1 | Block supports are not applied yet: no layout, colour, typography, border, spacing or other support classes and styles, no `wp-container-*` ids, no block-supports CSS, and no classic-theme `wp-block-group__inner-container`. E3 adds them on this module's filter SPIs; until then a block that WordPress decorates renders as its saved HTML plus the pipeline's own filters. The only core types the parity harness registers are `core/paragraph` and `core/group` until M3f ships the core blocks, so the other core types' style handles (`core/columns`, `core/column`, `core/buttons`, `core/button`) are not queued where WordPress queues them. |
| D2 | The attribute validator does not evaluate the regular-expression keywords of a block attribute schema: a `pattern` is not checked (the value is accepted) and `patternProperties` match no key (such a key is accepted without validation). No core block declares either; the module's main code uses no regular expressions. |
| D3 | A `metadata.ignoredHookedBlocks` attribute, or a decoded `_wp_ignored_hooked_blocks` post meta, that is a scalar (a decoded JSON string such as `"x"`, a number, `true`) stops WordPress with a type error (`in_array()` on a non-array) and the page fails; QuarkWord treats it as an empty list and inserts the hooked blocks. A stored container value (a PHP-serialised array in WordPress, which `json_decode()` refuses with a type error) also fails the page there; QuarkWord uses it as the list. A list or a map of names behaves as in WordPress (exact text matches); a textual meta that is not JSON (`abc`, blank text) decodes to nothing in both and ignores nothing. |
| D4 | No `hooked_block_types`, `hooked_block` and `hooked_block_{type}` filters: WordPress plugins change the hooked blocks through them, and QuarkWord offers no SPI for that yet. The hooked blocks are the registered types' `blockHooks`, and a hooked block is always inserted as its void delimiter with no attributes. |
| D5 | The block-hooks pass writes attributes through lib-wp-blocks, so that library's documented serialisation differences carry over to the re-serialised content: an integer beyond 64 bits stays exact (WordPress writes a float such as `1.2345678901234567e+19`), a number that overflows is written as `null` (WordPress drops all attributes; the same holds for the post's `_wp_ignored_hooked_blocks` meta on the wrapper, which only shows when a stray closer leaks the wrapper's opener into the output), `{"0":"x","1":"y"}` stays an object (WordPress writes a list) and `{}` stays `{}` (WordPress writes `[]`). The `0` chunk rule (lib-wp-blocks D5) does not carry over: the pass drops the chunks WordPress drops. |
| D6 | There is no style registry yet (M3f ships the core handles): `AssetCollector.enqueueStyle`/`enqueueScript` queue every handle, where WordPress's `wp_enqueue_style`/`wp_enqueue_script` drop a handle nobody registered, and a `handle?args` is split on its first `?` and the handle queued, where WordPress also keeps `args` as the handle's query string. `addInlineStyle` on an unknown handle registers it as inline-only, where `wp_add_inline_style` on an unregistered handle does nothing. The counters, hashes and printed markup match WordPress. |
| D7 | A format check (`hex-color`, `date-time`, `email`, `ip`, `uuid`) on an attribute value that is not a string, which only happens when the schema has no type or a type that is not built in: WordPress's string functions stop with a PHP type error on a list or a map (and `ip` on any value that is not a string), so the page fails; QuarkWord refuses the value, as it refuses every other non-string there (WordPress does too where its functions take the value). The same holds for the enum comparison's format sanitising (`sanitize_hex_color`, `sanitize_url`) of a list or a map. |
| D8 | `wp_add_inline_style` cuts a wrapping `<style>` tag out of CSS that holds `</style>` with a backtracking regular expression; on about 1.6 MB of `</style>` followed by `<style>x` repeats PCRE gives up (backtrack limit) and WordPress silently drops the whole inline CSS. QuarkWord's linear scan keeps the CSS, cut as the expression would have cut it. A size artefact of PCRE, not a rule; 160 KB of the same shape is kept by both. |
| D9 | The style handles of the WordPress core block types are registered in M3f: until then the test fixtures of `testing/wp-core-blocks` carry the shipped `block.json` data without asset handles (`BlockType.fromBlockJson` drops them), so where WordPress queues `wp-block-columns`, `wp-block-column`, `wp-block-buttons` and `wp-block-button` the parity harness queues nothing for those types. The handles of `core/paragraph` and `core/group` are the harness test types' own. |
| D10 | `wpautop` whose output would exceed the configured limit (lib-wp-formatting's `AutopOptions`, 16 MB or 64 × the input by default): WordPress keeps going until PHP runs out of memory and the page fails; QuarkWord's `AutopFilter` passes the step's input on without paragraphs, logs a warning, and the rest of the chain runs. |
| D11 | A post whose blocks nest more than 1,024 deep, or that holds more than a million blocks (lib-wp-blocks's parse limits; the block-hooks wrapper takes one level, so a post exactly 1,023 deep renders through `do_blocks` but not through the hooks pass): WordPress's parser has no limit; QuarkWord's `BlockHooksFilter` and `DoBlocksFilter` each leave the content as stored, with a warning, and the wpautop guard still applies to it. |
| D12 | Shortcode handlers that expand their content more than 64 levels deep (lib-wp-shortcode's `ShortcodeOptions.maxDepth`): WordPress has no limit; QuarkWord's `DoShortcodeFilter` leaves the content as it arrived at that step, with a warning. |
