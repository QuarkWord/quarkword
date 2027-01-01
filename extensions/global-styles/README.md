# QuarkWord Global Styles

Each site's theme.json data, resolved as WordPress 7.1.3's `WP_Theme_JSON_Resolver` resolves it: WordPress's own
`theme.json` (the default origin), the registered block types' styles (the blocks origin), the active theme's data with
its parent's and its style files (the theme origin), and the site's user global styles post (the user origin), merged
into `wp_get_global_settings()`, `wp_get_global_styles()` and `get_merged_data()`, with `wp_theme_has_theme_json()`.
Each site's result is kept in memory until something it was read from changes. The module also finds the user global
styles post of a theme, seeds it as WordPress creates it, and filters global styles on filtered saves and imports as
WordPress does. The theme.json work itself (migration, construction, merging, the content filter) is the theme.json
library's (`libs/wp-theme-json`); this module reads the inputs, wires the library's guard and caps, and keeps the
results per site. It also writes the items of the `global-styles` inline style a front-end page prints, once per site
and page address; the theme module prints them where WordPress does.

## Coordinates

```xml
<dependency>
  <groupId>org.quarkword</groupId>
  <artifactId>quarkword-global-styles</artifactId>
</dependency>
```

The extension brings `quarkword-core`, `quarkword-posts`, `quarkword-taxonomy` (the user post and its `wp_theme`
term), `quarkword-blocks` (the registered block types), `quarkword-blocks-render` (whose `GlobalSettings` it answers),
`quarkword-lib-wp-theme-json` and `quarkus-caffeine` (the per-site cache). Public API lives in
`org.quarkword.globalstyles`; `org.quarkword.globalstyles.runtime` is implementation and may change.

Themes are read through `ThemeSourceFiles`. Without a theme module the default bean answers from core's `Themes`: the
synthetic theme with its supports and no file. The theme module (`quarkword-theme-qute`) depends on this module and
gives it the installed themes' files, so every application with themes resolves its themes' data. The REST module
never depends on this one: it reads core's `GlobalStylesData` (below).

Inject `GlobalStyles` and call `current()` for the current site's `ResolvedStyles`, or read the narrower interfaces
other modules already use: blocks-render's `GlobalSettings` (what the block supports read) and core's
`GlobalStylesData` (what the block editor's routes read).

```java
ResolvedStyles styles = globalStyles.current();
JsonNode palette = styles.settings().at("/color/palette");   // wp_get_global_settings()
boolean themeJson = styles.themeHasThemeJson();               // wp_theme_has_theme_json()
ThemeJson upToTheme = styles.merged(Origin.THEME);            // get_merged_data('theme')
```

`PageGlobalStyles.front(siteUrl)` gives the current site's `FrontStyles` for pages of `siteUrl`; a page calls
`items(queued)` with its style queue to get the items of its `global-styles` inline style ("Global styles on pages").

`ResolvedStyles` also gives the block editor what it reads: `editorEntries(siteUrl)` (the editor settings' global
styles entries, kept per editor address beside the front styles, in a bound of four addresses of their own),
`variationFontFaces(siteUrl)` (the iframe's second `wp-fonts-local` element, the theme style variations' faces),
`blockStylePartials()` (the block styles the theme's style partials register, with their labels) and
`hasBlockStyle(block, name)` (the registry, read without a copy). `ResolvedStyles` is an interface; the resolver's
implementation and its factories live in `org.quarkword.globalstyles.runtime` (`ResolvedSiteStyles`).

## REST and the editor

Core's `GlobalStylesData` is answered from the resolver (`ResolvedGlobalStylesData`): the theme's merged data and its
style variations, the user post and the merged settings for the global styles routes; the theme file links of
theme, variation or user data against the active theme's files (`get_resolved_theme_uris`: the root's background
image, then each block's, the child's file when it has one, else the parent's folder); the editor's global styles
entries (the user origin guarded, D1); the duotone filter's two editor entries over every duotone preset of the
merged settings, used or not (the front keeps printing the used presets only); and the iframe's two font elements.
`styleVariations()` lists the theme scope only (the style files whose `blockTypes` WordPress does not see as set,
decided on the file as read: a `null` one is a variation, a versionless partial is not), as WordPress's variations
route lists them; the block style partials are registered as block styles instead. No read writes: the user post
the routes and the editor name is the seeded one.

## Configuration

Every key is checked with the other `quarkword.*` keys and read when the application starts.

| Key | Default | Meaning |
|---|---|---|
| `quarkword.global-styles.user-data.guard` | `true` | The user origin is guarded when it is read (D1): a whole preset item or a style value holding `;`, `{`, `}` or `</`, a `css` value holding `</`, a font family's name or a font face's `src` holding `'`, `)`, `"` or `\`, and a font family text or any other face descriptor with an unclosed quote or a `\` are left out (quoted names such as `"Qw Sans", serif` and settings such as `"liga" 1` are kept). A single `;` ending a value is tolerated and the value kept as stored. Theme files are never guarded. `false` serves the user's values as WordPress prints them. |
| `quarkword.global-styles.user-data.max-spacing-scale-steps` | the library's 2,000,000 | The most steps a spacing scale may generate, in any origin (theme files and core too): a scale past it is read as absent with a warning, and the rest of the document is kept (D2). `0` turns the cap off. |
| `quarkword.global-styles.user-data.max-presets-per-list` | the library's 1,000 | The most items a preset list of the user post may hold: a post past it is read as no user data, with one log line (D2). `0` turns the cap off. |
| `quarkword.global-styles.user-data.max-depth` | the library's 64 | The deepest nesting the user post may hold: a post past it is read as no user data, with one log line (D2). `0` turns the cap off. |
| `quarkword.global-styles.cache.max-sites` | `1000` | How many site and theme entries of resolved styles stay in memory. A site without styles of its own (no user post, the seeded post, or a post that reads as no user data) shares its theme's resolution, and its entry keeps less than 1 KB; a site with styles of its own keeps its own merged document, about 550 KB of heap with WordPress's default theme. Past this bound or `cache.max-bytes`, entries are dropped to make room; a dropped entry is resolved again on the site's next read, so nothing is lost. A negative value fails the start. |
| `quarkword.global-styles.cache.max-bytes` | `64M` | How much heap the entries may keep together, estimated from what each holds of its own: its user post content and, for a site with styles of its own, its merged document's JSON text, at 14 bytes per character as measured (a merged document of about 39,000 characters with WordPress's default theme kept about 551 KB). Each entry counts at least this bound divided by `cache.max-sites` (67,109 bytes by default), which keeps the number of entries within `cache.max-sites`. At the defaults about 120 sites with styles of their own on that theme fit before entries are dropped, while a site without styles of its own costs under 1 KB. The front styles a site keeps per page address count too, at 2 bytes per character of their text: about 52 KB per address with WordPress's default theme (25,963 characters), up to four addresses, so a site without styles of its own weighs the 67,109-byte floor with one address and about 208 KB with four; an entry is weighed again when an address is added. An entry heavier than the whole bound (a post holding about 2.3 MB of `css` at the defaults) is never kept and is resolved again on each read, and its pages write their front styles again each time (3 to 15 ms with that theme). `0` keeps nothing, with the same cost on every page; a negative value fails the start. |

## How a site's styles are resolved

- **The origins, in WordPress's order.** The default origin is WordPress's `theme.json` from the core data jar (see
  [Core data](#core-data)). The blocks origin comes from the block types registered in the application, in their
  registration order. The theme origin is, for every theme, the theme supports object (the editor supports, such as
  a palette or font sizes declared in `quarkword-theme.json`, become theme.json data, as WordPress builds them for a
  classic theme and for a block theme alike) with the parent's `theme.json` and then the theme's own merged over it,
  and the theme's block style partials registered. The user origin is the site's user global styles post. The
  origins are merged as WordPress merges them, and the result answers `wp_get_global_settings()`,
  `wp_get_global_styles()` and `get_merged_data($origin)` for each origin.
- **Per theme, once.** What depends only on an installed theme (its origins, the merge up to the theme origin, its
  style variations, its registered partials, whether it has a `theme.json`, its warnings) is built once per
  stylesheet, on first use, and never holds site data. A stylesheet no installed theme has reads the default theme's
  data.
- **Per site, cached.** The user origin and the full merge are kept per site and theme, within `cache.max-sites`
  entries and `cache.max-bytes`; a site without styles of its own shares its theme's merge instead of keeping a copy.
  A site's entries are dropped once a change commits: any write of a `wp_global_styles`
  post (created, saved, its status changed, trashed, restored, deleted, its text rewritten by an import's
  backfill), a change of a post's `wp_theme` terms or of a `wp_theme` term, a change of the `stylesheet` or
  `template` option, and the site's deletion. Other writes (posts of other types, other taxonomies, other options)
  leave the entry alone, and so does a change made past every service (plain SQL) until one of those changes.
- **Committed data only.** The user post is read in a transaction of its own, so what is kept is committed data: a
  request that saves the post and reads the styles before its own commit still sees the styles from before its save.
  A read racing a save never keeps the styles from before the save, and concurrent reads of one missing entry resolve
  it once.
- **Nothing written on a read.** Reading styles never creates a post, a term or a transient; the user post is seeded
  ahead of time (below).
- **Style variations.** A theme's style variations are its `styles/**/*.json` files and its parent's (a child's file
  hides the parent's of the same name), each titled by its file name when it has no title. A selected variation is
  the user post's content: there is no variation layer between the theme and the user origin, as in WordPress.
- **The block style registry.** `ResolvedStyles.blockStyleRegistry()` is WordPress's block style registry once the
  theme has loaded: per block type, the styles the theme declares (`quarkword-theme.json`), then those its style
  partials (`styles/**/*.json` files with `blockTypes`) register, named by slug or the kebab case of the title, in
  registration order. The partials are listed with the declared styles already known, as WordPress's first listing
  sees them. A block type's own `block.json` styles are never registered, as in WordPress, so a layout gap of a
  `block.json` style is never read.
- **Warnings.** WordPress's notices (a theme file that does not decode, with its path) and QuarkWord's own lines (a
  `theme.json`, style file or flagged user post without `version` is read as holding no data; a user post the caps
  reject; with the guard on, a post whose values were left out) are logged at WARN, once per theme and once per site,
  user post and post version, at most 10,000 keys; never the post's content. A site whose post cannot be read is
  served its theme's styles alone, logged once, and read again on its next request. The notices raised while the
  front styles are written (a custom CSS holding a closing style tag) are logged at WARN too, once per version of a
  site's styles and page address, and once per theme and address for the theme's own styles outside a site. They
  share the one bound of 10,000 keys with the other warnings: a site whose styles are written again and again (a busy
  network whose entries are dropped and resolved again, each time a new version) takes a key for each, and once the
  bound is reached later warnings of every kind are no longer logged.

## The user global styles post

- **Lookup.** The user post of a theme is the newest published `wp_global_styles` post under the theme's `wp_theme`
  term, the lower id among equal dates. A theme without one reads the post of the theme its `quarkword-theme.json`
  declares it compatible with (`compatibleWith`, D3). A child theme reads only its own stylesheet's post (and its own
  compatible theme's), never its parent's.
- **Seeding.** Every theme of every site gets a seeded post as WordPress creates it on the first editor visit:
  WordPress's content (`{"version": 3, "isGlobalStylesUserThemeJSON": true }`), title `Custom Styles`, slug
  `wp-global-styles-<urlencoded stylesheet>`, comments and pings closed, no author, the theme's `wp_theme` term. It is
  seeded at start-up for every existing site's active theme (after the theme options), when a site is created (its
  active theme, also in an application without a theme module, where nothing writes the new site's `stylesheet`
  option), and when a site's `stylesheet` option changes to an installed theme; the last two a moment after the change
  commits, on a thread of their own. It is never seeded twice (a new site that both paths reach gets one post), nor
  when the theme or its compatible theme already has a published post. A seeding that fails is logged with the site
  and the stylesheet and tried again at the next start or theme switch.
- **Term slug collisions.** A stylesheet whose `wp_theme` term slug another installed theme's term already holds
  (such as `a/b` and `A B`) gets no seeded post, logged at each start: the term assignment would file it under the
  other theme's term, where its post is never found. WordPress files its post there too, never finds it, and adds
  another on every editor visit. The theme module warns about such themes when the application is built.
- **The `wp_theme` term.** The seeding and every other assignment of a theme's term to a post by name (the REST API
  among them) look the term up again under the site's post lock before they create it, so when they give one theme's
  term at once one of them creates it and the others find it: one term, and every write succeeds. The WXR importer's
  own term creation does not take that lock yet, so it can still refuse a term the seeding creates at the same moment.
- **Import replacement.** A published global styles post that arrives under a theme's `wp_theme` term (an import)
  deletes that theme's untouched seeded post (its seeded content and title, never modified), so the imported styles
  apply (D4). An edited seeded post stays, nothing is deleted while the theme has another published global styles post
  besides the seeded one, and an arriving post that is itself an untouched seeded post deletes nothing. The replacement
  follows the term assignment: a post that arrives as a draft and is published later replaces nothing (WordPress's
  importer inserts a post with its final status, so imports are covered).

## Global styles on pages

- **What a page prints.** `FrontStyles` holds, for one site's resolved styles and one page address, the items of the
  `global-styles` inline style as WordPress's `wp_enqueue_global_styles()` leaves them, with every block item kept:
  the first item (the stylesheet without block nodes, then, on a block theme, the root custom CSS of the merged
  styles), then one item per block node of the stylesheet. `items(queued)` picks a page's items from its style queue,
  as WordPress loads block assets on demand: the first item, every item of a block outside `core/`, and the item of a
  `core/` block only when its style handle (`wp-block-<name>`) is queued. The theme's file URIs (`file:./…`) are
  resolved for the page address. A classic theme's first item holds no root custom CSS, as in WordPress.
  `allItems()` is the list WordPress prints with block assets not on demand, which no page of QuarkWord prints (there
  is no switch for it); the parity tests compare it.
- **What is kept and what drops it.** The front styles are written once per version of a site's styles and page
  address, and kept inside the site's own `ResolvedStyles` (at most four addresses, the least recently used dropped
  first). They go with the site's cache entry: saving the user post, switching the theme, an import replacing the
  seeded post, or any other change listed above drops them, and the next page writes them again. Sites never share
  front styles, nor the `ResolvedStyles` that keeps them. The theme's own styles, served outside a resolved site and
  to a site whose post cannot be read, keep none: they write the front styles on each call. Nothing is written to the
  database (no `wp_styles_for_blocks` transient).
- **Block style variation instances.** A block whose class names a block style variation the site's merged styles
  hold gets an instance class (`is-style-<name>--<n>`) and its instance stylesheet in `block-style-variation-styles`:
  this module's `ThemeJsonVariationCss` replaces the blocks-render default that writes none, and writes WordPress's
  stylesheet through the theme.json library (`VariationInstanceCss`) from the current site's resolved styles, read on
  every call (their environment: block types, registered block styles and caps; their merged settings, which fluid
  font sizes read). It lives here because the site's environment and settings (fluid typography, viewport) are this
  module's; the instance's own name is the only registry entry its stylesheet depends on. Nothing is kept per site.
  The notices of writing an instance are logged at debug level; a stylesheet holding `</style>` (which WordPress
  reports as style tags passed to `wp_add_inline_style()` and adds all the same) is logged at WARN once per version
  of the site's styles, block type and variation, within the budget the front styles' notices share. When writing
  the stylesheet fails for any reason (the site's styles cannot be read, or an error while the stylesheet is
  written), the instance gets none: the block keeps its instance number (later ids stay WordPress's) but gets no
  instance class; the first failure per site and exception class is a warning (at most 1,000), later ones are logged
  at debug level.
- **Font faces.** `FrontStyles.fontFaces()` is the `wp-fonts-local` element WordPress's `wp_print_font_faces()`
  prints at `wp_head` 50, kept with the items: the faces of the font families of the merged settings
  (`ResolvedStyles.fontFaces(siteUrl)`), every origin in order (the theme's, then the user's, so a selected style
  variation's families come after the theme's), duplicates kept; a family without `fontFace` prints nothing. A
  `file:./` source becomes the theme's file URL for the page address, the child theme's file when it holds one, else
  the parent's, without a version; other URLs, Font Library fonts among them, are kept as stored. Each face's
  declarations, its `src` order (`data:` URLs first, then one file per format woff2, woff, ttf, eot, otf) and the
  dropped values are WordPress's. A source whose extension is none of those five (a query string defeats it) is left
  out, so a face whose only source has one prints without `src:`. WordPress strips tags from the faces before
  printing them, so no theme or user value can end the element: `x</style><script>…</script>.woff2` prints as
  `x.woff2`, and an unclosed `</style` cuts the rest of the element, as in WordPress. A face WordPress refuses (no
  family, no or an empty `src`, a `font-weight` neither text nor integer) is left out with WordPress's notice, logged
  with the front styles' other notices. The element counts toward the front styles' weight in the cache.
- **The stylesheet.** `ResolvedStyles.stylesheet(siteUrl)` is `wp_get_global_stylesheet()` for pages of that
  address; it is written on each call and never kept. No page prints it: the parity tests and the block editor read
  it.
- **No Customizer CSS.** There is no Customizer, so no Additional CSS joins the first item (the theme module's D3).
- **An empty first item.** When the first item is empty or `"0"`, `items` answers no item at all, and the theme
  module then registers no `global-styles` (so the blocks' custom CSS, which depends on it, prints nothing either).
  WordPress reaches that state only through its theme.json data filters, which QuarkWord does not offer; with
  WordPress's core data the root's rules are always written, so no theme reaches it there. In that state QuarkWord
  prints what WordPress prints: no `global-styles`, no blocks' custom CSS, and every other style in its place.

## Saving and importing

- **The filter.** Saves by a user without `unfiltered_html` (and every save of an import in a network) pass every
  post's content, whatever its type, through WordPress's global styles filter (`wp_filter_global_styles_post`)
  before the entity conversion and kses, through the posts module's `GlobalStylesSaveFilter`. Flagged user global
  styles keep only what WordPress keeps (values whose first declaration is safe, registered blocks, presets keyed by
  origin, a versioned document's top-level `title`; custom CSS only with `edit_css`), re-encoded as WordPress encodes
  them, flag last. Content WordPress refuses (an infinite number) is saved empty. A content whose first character
  after JSON white space is not `{` cannot decode to user global styles and is passed on as it is, without reading
  the theme.
- **Forced filters.** When the filters are forced (every import in a network), the saving caller is treated as lacking
  `edit_css`, so custom CSS is dropped; WordPress checks the real user's `edit_css`, so a super administrator's
  network import keeps it there.
- **The guard and the caps.** What the filter keeps can still inject CSS: the guard (D1) leaves it out when the styles
  are read, and the caps (D2) refuse a post too large to read. Both run at read time on the user origin only, so the
  stored post stays as WordPress would store it.
- **Imports.** With this module the WXR importer stores `wp_global_styles` items through the filter while its saves
  are filtered, as WordPress does, and stores them as written otherwise.

## Core data

WordPress's `theme.json` is read once at start-up from the WordPress core data jar (`quarkword-wp-core-assets`, the GPL
data built by the quarkword-themes repository) when the application ships it; `theme-i18n.json` ships with it and is not
used (English only). Without the jar the default origin is empty and one start-up line says so; every read still
answers. A file over 4 MiB is refused with an error line and read as absent. The file is registered as a native-image
resource when it is on the build class path.

## WordPress mapping

| QuarkWord | WordPress |
|---|---|
| `GlobalStyles.current()` | `WP_Theme_JSON_Resolver` for the current site |
| `ResolvedStyles.merged()`, `merged(origin)` | `WP_Theme_JSON_Resolver::get_merged_data()`, `get_merged_data($origin)` |
| `ResolvedStyles.settings()`, `styles()` | `wp_get_global_settings()`, `wp_get_global_styles()` |
| `ResolvedStyles.themeHasThemeJson()`, `blockTheme()` | `wp_theme_has_theme_json()`, `wp_is_block_theme()` |
| `ResolvedStyles.styleVariations()` | `WP_Theme_JSON_Resolver::get_style_variations('theme')` |
| `ResolvedStyles.blockStyleRegistry()` | `WP_Block_Styles_Registry`'s names per block type once the theme has loaded |
| `ResolvedStyles.fontFaces(siteUrl)`, `FrontStyles.fontFaces()` | `wp_print_font_faces()` at `wp_head` 50 |
| `ThemeJsonVariationCss` (`BlockStyleVariationCss`) | `wp_render_block_style_variation_support_styles()` |
| `ResolvedStyles.userPostId()` | `WP_Theme_JSON_Resolver::get_user_global_styles_post_id()`, never creating the post |
| `ResolvedStyles.mergedWithThemeFileUris(siteUrl)` | `WP_Theme_JSON_Resolver::resolve_theme_file_uris()` on the merged data |
| `ResolvedStyles.stylesheet(siteUrl)` | `wp_get_global_stylesheet()`, written on each call, never cached |
| `ResolvedStyles.callerFacts()` | `wp_is_block_theme()`, `wp_theme_has_theme_json()` and the `disable-layout-styles` support, as the stylesheet reads them |
| `ResolvedStyles.front(siteUrl)`, `FrontStyles.of(styles, siteUrl)` | the items `wp_enqueue_global_styles()` adds to `global-styles`, every block item kept |
| `FrontStyles.items(queued)` | the same items with block assets loaded on demand (`wp_should_load_block_assets_on_demand()`) |
| `FrontStyles.allItems()` | the same items with block assets not loaded on demand |
| `PageGlobalStyles.front(siteUrl)` (`ResolvedPageGlobalStyles`) | the current site's `wp_enqueue_global_styles()` at `wp_enqueue_scripts` |
| `ResolvedGlobalSettings` (blocks-render's `GlobalSettings`) | `wp_get_global_settings()`, `wp_get_global_styles()`, `wp_theme_has_theme_json()` |
| `ResolvedGlobalStylesData` (core's `GlobalStylesData`) | `get_merged_data('theme')`, `get_style_variations('theme')`, the user post id, a post's content read as user data, `wp_get_global_settings()`, `get_resolved_theme_uris()`, the editor settings' global styles and duotone entries, the iframe's font elements |
| `UserStylesPosts.find` | `WP_Theme_JSON_Resolver::get_user_data_from_wp_global_styles($theme)` without creating |
| `UserStylesPosts.seed`, `UserPostSeed` | the post `get_user_data_from_wp_global_styles($theme, true)` creates |
| `GlobalStylesPostFilter` (posts' `GlobalStylesSaveFilter`) | `wp_filter_global_styles_post` on `content_save_pre` |
| `StylesCacheObserver` | the resolver's static caches and `wp_clean_theme_json_cache()` |
| `ThemeSourceFiles` | the theme files and supports the resolver reads, `get_theme_file_uri()` |

## Behavior worth knowing

All of it is WordPress's behavior, reproduced on purpose:

- A theme whose `theme.json` has no `version` (or does not decode) gets nothing from it, but still counts as having a
  `theme.json`. A style file without `version` adds no data, yet still lists as a variation, titled by its file name.
- A block theme without the `custom-units` support gets `spacing.units` `false` in its theme origin; a classic
  theme's supports (its editor palette, gradients and font sizes among them) become theme.json data.
- A child theme's `styles/` file hides its parent's file of the same name; style files are read whatever the case of
  their `.json` extension.
- A user post is read only when it is flagged (`isGlobalStylesUserThemeJSON`); an unflagged post reads as no user
  data, invalid JSON reads as none with WordPress's warning, a version 2 post is migrated, and the seeded post reads
  as empty user data.
- A stored value ending in `;` (`"letterSpacing": "-0.96px;"`, as a default theme's style variation ships it) is kept
  as stored, guard on or off, and prints with a doubled `;;`, as in WordPress.
- The save filter keeps a versioned document's top-level `title`; a document without `version` loses everything but
  the flag and the version it is given.
- WordPress 7.1.3 registers 116 block types: the 115 with a `block.json` in the core data, then `core/post-comments`,
  which has none and registers last.

## Differences from WordPress

`runtime/src/test/resources/wp-parity-skip.txt` lists each row, and `KnownDifferenceLabelsTest` checks that the two
list the same rows. No parity session can show any of them, so each is a `none` line.

| Label | Difference |
|---|---|
| D1 | The user-origin guard of the theme.json library is on by default: when the user origin is read, a whole preset item or a style value holding `;`, `{`, `}` or `</`, a `css` value holding `</`, a font family's name or a font face's `src` holding `'`, `)`, `"` or `\`, and a font family text or any other face descriptor with an unclosed quote or a `\` are left out (quoted names such as `"Qw Sans", serif` and settings such as `"liga" 1` are kept; a single `;` ending a value, after trailing white space, is tolerated and the value kept as stored, as WordPress prints it). WordPress prints them, so a user's value can add page-wide rules or end the style element. Theme files print as WordPress prints them. `quarkword.global-styles.user-data.guard=false` turns the guard off. Security. |
| D2 | Caps are on by default: a user post past the presets-per-list or depth cap is read as no user data, with one log line, and a spacing scale past its cap, in any origin (theme files and core too), is read as absent with a warning and the rest of the document kept. WordPress reads both, or runs out of memory. Resource limits. |
| D3 | A theme without a user post of its own reads the post of the theme it declares itself compatible with (`compatibleWith`); WordPress reads only the stylesheet's. |
| D4 | A published global styles post arriving for a theme (an import) deletes that theme's untouched seeded post, so the arriving styles apply. In WordPress a post created on an earlier read stays and hides imported styles dated before it. |
| D5 | Java strings: a post content or theme file that is not valid UTF-8 cannot reach the resolver as PHP sees it, and a lone surrogate is read as the theme.json library reads it. |
| D6 | (no longer a difference: reserved and never used) |
| D7 | (no longer a difference: reserved and never used) |
| D8 | (no longer a difference: reserved and never used) |
| D9 | (no longer a difference: reserved and never used) |
| D10 | (no longer a difference: reserved and never used) |

## Notes

- No `wp_styles_for_blocks` transient is written: the per-site cache replaces WordPress's caches of block styles.
- The user post exists from its seeding on (a site's start-up, creation or theme switch), not from the first visit of
  the site editor; for a moment after a site's creation or a theme switch the active theme has none, and reads see no
  user data, as they would anyway.
- English only: `theme-i18n.json` ships with the core data and is not used, so theme.json titles and names are not
  translated.
- A theme's block style partials are registered when its data is first built, not lazily on the first request that
  needs them.
- Duplicate font faces print as WordPress prints them, and a font source with a query string is left out as WordPress
  leaves it out (the theme module warns about it when the application is built). The theme declarations hold inline
  CSS only (no style handle or style data per block style), so those registrations are not offered.
- Seeding needs the theme's `wp_theme` term to name the stylesheet exactly; a name no term can hold (empty, longer
  than 200 characters, with a NUL or a lone surrogate) seeds nothing.
- The user post is read in a transaction of its own. No route of this module's data saves global styles (every REST
  write answers 501), so no request saves the post and then reads its styles before committing; a cache miss briefly
  uses a second pooled connection.
- Nothing QuarkWord serves saves global styles as the system identity: every REST write answers 501. Code that saves
  them as the system later must write presets keyed by origin, as the editor does: the save filter drops flat lists.
- The user-origin guard (D1) leaves out a value but keeps the group it emptied (`"typography":[]`). The global styles
  item reads the post as stored, without the guard, so it shows WordPress's bytes; the editor's entries are CSS, where
  an empty group writes nothing; the merged settings show an emptied group only where WordPress shows the guarded
  value, a difference D1 already names.

## Security notes

- **Theme files are trusted, as in WordPress.** Core, block and theme data print as WordPress prints them.
- **User data is guarded when it is read** (D1), and capped (D2), after WordPress's save filter, which is weak and
  copied as it is: a value whose first declaration is safe passes whole, and saves by users with `unfiltered_html`
  skip it. Turning the guard off serves the user's values as WordPress prints them.
- **Custom CSS** in a user post is kept by the guard unless it holds `</`; it is written only by users with
  `unfiltered_html` or `edit_css`.
- **Logs never hold a post's content**, only its id and the reason it was refused or trimmed.
- **Every site reads only its own data**: entries are keyed by site and theme, theme data holds no site data, and no
  static or thread-bound state is kept.
- **`</style` is the printer's to escape**: this module returns data, and whatever inlines a stylesheet made from it
  must escape `</style` as WordPress's HTML API does when it prints the element.

## Performance

- Theme data is built once per installed theme. A site's first read (a cache miss: the user post read, the user
  origin built and merged) took 12 to 30 ms on a development machine, a cached read 1 to 6 ms; the tests bound both
  at 1 s. Two sites read in turns on 8 threads answered 2,000 reads in about half a second.
- Hostile user posts (4 MiB, a 100,000-colour palette, 100 and 600 levels deep, `1e999`, invalid JSON) are read
  within 176 ms through a site's scope (bound 2 s); at the library level a 4 MiB `css` took 22 ms, the palette 72 ms.
- The cache is bounded by size as well as by count. Measured over 300 entries with WordPress's default theme, a site
  without styles of its own keeps less than 1 KB in its entry (about 550 KB before such sites shared their theme's
  merge), and a site with styles of its own about 551 KB of heap for a merged document of 38,870 characters. The
  size bound estimates heap at 14 bytes per character of what an entry holds of its own, so at the defaults about
  120 sites with styles of their own on that theme fit (about 64 MB) before entries are dropped, while sites
  without styles of their own count their share of the bound (67,109 bytes each, so up to `cache.max-sites` of
  them). A dropped entry is only resolved again on the site's next read. The guard keeps a large `css` that holds no
  `</`; a post holding megabytes of custom CSS counts them twice (the post and the merged document), so a few such
  posts displace many other entries.
- Each cache miss reads the user post in a transaction of its own, so it briefly takes a second pooled connection;
  concurrent misses of one entry wait for one read.
- The editor entries a site's styles keep count toward its cache entry's weight as the front styles do, and the notices
  of each build are logged once per site, theme, version and editor address.
- A page address's front styles are written once per version of a site's styles (about 26,000 characters with
  WordPress's default theme: the first item 16,633, the block items the rest) and then read from memory: the first
  build took 15 ms in a fresh JVM on a development machine (3 ms warm), a kept read 0.3 to 16 microseconds; through a
  site's scope a new site's first page read took 6 to 14 ms and a kept one about 1 ms. Picking a page's items by its
  queue does not write the stylesheet again: 500 generated queues compared with the library's own pick took 0.8 s in
  all, each library call writing the stylesheet. The theme's own styles, served outside a site or to a site whose
  post cannot be read, keep no front styles and write them on each call (3 to 15 ms with that theme), so they cost
  no memory outside `cache.max-bytes`.

## Parity testing

`mvn -pl extensions/global-styles/deployment -am verify -Pwp-parity -Dtest='GlobalStylesParityTest,BlockTypesParityTest'
-Dsurefire.failIfNoSpecifiedTests=false` (needs `php` 8.4 and network) boots the pinned WordPress 7.1.3 release without
a database, one `php` process per session, the theme and the user post given in memory, and compares the resolved
settings, styles, `wp_theme_has_theme_json()`, the merged data up to each origin, the style variations, the registered
partials and the user post as read with this module's for WordPress's default themes (read from the release, each
theme-scope style file also as the user post), a classic theme with and without supports, and QuarkWord's own test
themes (`src/test/php/wp-content/themes/qwgs-*`). The default themes' variations are also compared with the guard on
(settings, styles, merged custom data and the global stylesheet's hash). Every session also compares WordPress's
global stylesheet (`wp_get_global_stylesheet()`, by its sha256 and size) and the front end's `global-styles` items for
an empty queue, for every core block's style handle, for the session's own queue and with block assets not on demand.
QuarkWord's own `qwgs-front` (root and block custom CSS, also with the `disable-layout-styles` support) and
`qwgs-classic-css` (a classic theme whose `theme.json` holds root custom CSS) are among the own themes. Every session
also compares the stylesheet of every block style variation instance its merged styles can print (each block type and
variation pair; an instance whose variation holds a `ref` is left out here and compared through the page runs), the
block style registry once the partials are registered (the sessions `partials` and `partials-declared`, on the own
theme `qwgs-partials`, without and with declared styles), and the `wp-fonts-local`
element with the notices of the faces WordPress leaves out (the sessions `fonts`, `fonts-child` and `fonts-user`, on
`qwgs-fonts` and `qwgs-fonts-child`, cover the declaration order, the source order and formats, the child theme's
files and the stripping). A run ends with `global-styles parity: 59 sessions, 1847 comparisons, 0 differences` and
fails below a pinned minimum of 1,800 comparisons. `BlockTypesParityTest`
compares the registered core block types (115 equal, `core/post-comments` last). The page runs of
`integration-tests/core-blocks` compare this module's settings with WordPress's before every run. No WordPress output,
core data or default theme file is committed: every expected value is WordPress's answer at test time. See
`testing/wp-oracle`.

## Source policy

Written from a prose description of WordPress's observable behavior and from WordPress's output. WordPress runs as a
test oracle; no WordPress code, data, regular expression or comment is copied (QUARKWORD-SPEC.md §13).
