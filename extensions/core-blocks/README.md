# QuarkWord Core Blocks

WordPress's core block types for QuarkWord. The module registers every core block type (`core/paragraph`,
`core/latest-posts`, ...) from the WordPress core data on the application's class path, gives the core block
renderers the data they print (the icon library, the social link services, the playlist templates), and tells the
render pipeline which style handles WordPress registers. It renders the content blocks as WordPress renders them:
heading, list, details, shortcode, button, file, video, icon, image with its lightbox, gallery, cover, media-text,
accordion, tabs and footnotes, the `[playlist]` shortcode and the playlist block. It also renders the post, query,
site, structure and navigation blocks, and the comment blocks, latest comments and rss as a site without comments or
feeds.

## Installation

```xml
<dependency>
  <groupId>org.quarkword</groupId>
  <artifactId>quarkword-core-blocks</artifactId>
</dependency>
<!-- WordPress's core block data (GPL-2.0-or-later): without it no core type is registered -->
<dependency>
  <groupId>org.quarkword</groupId>
  <artifactId>quarkword-wp-core-assets</artifactId>
  <version>0.1.0-SNAPSHOT</version>
</dependency>
```

The extension brings the blocks, blocks-render, posts, taxonomy, security and oembed modules and the libraries
`quarkword-lib-php-date` and `quarkword-lib-php-url`. The media module is optional: attachments reach the core
blocks only through it. Public API lives in `org.quarkword.coreblocks`; `org.quarkword.coreblocks.runtime` is
implementation and may change.

### The WordPress core data

The core data is WordPress's own: every core `block.json`, the icon library's SVG files, the social link services,
the playlist templates, the list of core style handles, the core blocks' registration order, and the core block
patterns and pattern categories, from the SHA-256 pinned WordPress 7.1.3 release. It is licensed under the GPL, so
this Apache-licensed module neither contains nor depends on it. The data jar `org.quarkword:quarkword-wp-core-assets`
carries it (built by the `quarkword-themes` repository; not yet published to a Maven repository), and the module
reads it from the class path under
`org/quarkword/wpcoreassets/7.1.3/`: `index.txt` lists every file, `wp-includes/` mirrors the files of the release,
and `data/` holds the data WordPress keeps in PHP source, converted to JSON and HTML.

The jar is built at build time from the release archive, never from committed copies: one extractor, a single
JDK-only source file, checks the archive's SHA-256, reads only the files it needs (the PHP data through a fail-closed
reader of their literal grammar, without running php) and fails unless every file it writes has its expected sum.
Both repositories commit the extractor and the expected sums only; the themes repository's copy of the extractor is
byte-identical to the one in `testing/wp-core-blocks`, which gives this repository's tests the same data. To build the
jar, check out `quarkword-themes` and run `mvn install` there (it downloads the pinned release once), then add the
dependency above to the application.

An application decides whether it ships the data jar. Without it:
- the application starts, and one start-up line says that the core data is not on the class path;
- no core block type is registered, so `/wp/v2/block-types` lists none;
- every core block renderer is inactive, and one start-up line from the blocks module names them;
- a saved core block renders as WordPress renders a block of an unregistered type: its saved HTML, which is empty
  for a dynamic block such as `<!-- wp:latest-posts /-->`;
- the style registry counts every handle as registered, as blocks-render's default does;
- no core pattern is registered, and the core pattern categories keep the blocks module's descriptions;
- the data beans are empty.

In a native image, every file the index lists is held as a resource when the data jar is on the class path at build
time.

## Using it

### The core block types

`CoreBlockTypes` is a `BlockTypeProvider` (order 100, before the default 1000 of other providers). It builds each type
with `BlockType.fromBlockJson` from its `block.json` in its constructor, so the types are ready when the registry reads
its providers at start-up and every core renderer is active from then on. The types register in WordPress's order
(`data/block-order.json`): its two widget blocks, then the blocks rendered on the server, then the others, each group
by name, which is the order `/wp/v2/block-types` and the editor's block definitions list them in. An application that
registers its own type under a core name, such as its own `core/paragraph`, stops at start-up with "the block type
core/paragraph is registered more than once", as for any type registered twice.

### The data

Inject these beans:
- `CoreAssetData`: `present()`, `wordPressVersion()` (`7.1.3`), `blockNames()` and `blockJson(name)` (a copy of the
  parsed file).
- `CoreIcons`: WordPress's icon registry. Every icon is named `core/<name>` (`core/arrow-left`); a name without the
  prefix is not an icon, as in WordPress. `svg(name)` gives the icon as WordPress's icon registry holds it: the
  release's file after `wp_kses` with the registry's SVG allow-list (`svg`, `path` and `polygon` with their presentation attributes),
  sanitised on first use and kept, or nothing when the pass leaves nothing. The attributes `wp_get_icon` adds when it
  prints an icon are the icon renderer's. `label(name)` gives its label and `names()` every name in the manifest's
  order.
- `SocialServices`: the social link block's services, `name(service)` and `icon(service)` (an SVG) for each key, and
  `services()` in WordPress's order.
- `PlaylistTemplates`: `html()`, the Underscore templates of the playlist.

The core renderers read featured images through blocks-render's `PostThumbnails`, WordPress's post thumbnail template
functions in the request's render scope (`get_post_thumbnail_id`, `get_the_post_thumbnail`,
`get_the_post_thumbnail_url`, the thumbnail's alternative text, `update_post_thumbnail_cache`), and the site logo
block writes blocks-render's `CustomLogo` (`get_custom_logo`) inside its wrapper. Both live in blocks-render, so the
theme module can print the same bytes; see its README ("Template tags").

The data is trusted: it comes from the pinned, hash-checked release, and the icons are still sanitised as
WordPress sanitises them before anything prints them. Lookups only look names up, so no name reaches a file path.

### Core patterns and pattern categories

With the core data, the module registers WordPress's eleven core block patterns (`core/query-standard-posts`,
`core/query-medium-posts`, `core/query-small-posts`, `core/query-grid-posts`, `core/query-large-title-posts`,
`core/query-offset-posts`, `core/navigation-overlay`, `core/navigation-overlay-black-bg`,
`core/navigation-overlay-accent-bg`, `core/navigation-overlay-centered`,
`core/navigation-overlay-centered-with-extras`) through `CorePatternSource`, a `SitePatternSource` of order 0 (blocks
module): they come first in the pattern registry, before the active theme's patterns and the application's, each with
its title, categories and block types and the source `core`, for every site whose active theme supports
`core-block-patterns`. Every theme does, unless its declaration removes the support (`removeSupports`, theme module);
then the site has none, as WordPress registers none when a theme removes the support. The support is read on every
call, so each site sees its own. A pattern's markup is the pattern file's, in English, given the block-hooks pass of
WordPress's pattern registry each time it is read (blocks-render), as WordPress gives it when it reads a pattern: the
REST API and the pattern block both see it.

`CorePatternCategories` (a `BlockPatternCategoryProvider` of order 1) gives the 21 core pattern categories WordPress's
labels and descriptions, replacing in place those the blocks module registers first with descriptions of its own.
WordPress registers its categories whatever the theme supports, and so does the module. Neither registers anything
without the data. WordPress also loads patterns from wordpress.org; QuarkWord never does (rest-wp-v2 D52).

### Registered style handles

`CoreStyleRegistry` is the application's `StyleRegistry` (blocks-render). It asks the theme's kind (`ThemeSupports`) on
every call and registers:
- each core block's `wp-block-<name>` and `wp-block-<name>-editor` handle, with its stylesheet, or none where
  WordPress registers the handle without one (`wp-block-query`, for example);
- each core block's `wp-block-<name>-theme` handle, under a block theme only
  (`quarkword.theme.synthetic.block-theme` without a theme module). WordPress registers these when core block assets
  load separately from `init` on, which a block theme does and a classic theme does not. A block theme that declares
  the `wp-block-styles` support gets each rendered core block's `-theme` handle queued right after its style
  (blocks-render);
- the six shared handles (`wp-block-library`, `wp-block-library-theme`, `wp-block-editor`,
  `wp-block-editor-content`, `wp-block-directory`, `wp-block-template-skip-link`);
- WordPress's own styles that QuarkWord's pages enqueue: `mediaelement` and `wp-mediaelement` (which depends on it),
  the audio and video players' styles; `classic-theme-styles`; `wp-empty-template-alert`, the empty-template alert's
  style. WordPress registers these on both theme kinds.

A handle it does not register is dropped when enqueued, as `wp_enqueue_style` drops it.

It is also the `StyleSource` (blocks-render) of these handles, which the theme module prints them through. Each is
registered as WordPress registers it: a core block's stylesheet under the page's site URL
(`{site}/wp-includes/blocks/<name>/style.min.css`), every other stylesheet from the site's root
(`/wp-includes/css/dist/block-library/common.min.css`, `/wp-includes/css/classic-themes.min.css`,
`/wp-includes/css/wp-block-template-skip-link.min.css`, `/wp-includes/css/wp-empty-template-alert.min.css`), no
stylesheet for a handle registered without one; `ver` WordPress's version (`4.2.17` for `mediaelement`); the
dependencies WordPress gives `wp-mediaelement`, `wp-block-editor` and `wp-block-editor-content`, none for the others.
No core stylesheet is ever printed inline. WordPress's CSS files are not part of QuarkWord yet: their addresses answer
404 until the assets module serves them (an open gap).

### The content block renderers

The renderers and block filters live in `org.quarkword.coreblocks.runtime.blocks`. Each is a bean the render pipeline
finds by itself; nothing needs configuring.

Block bindings (`metadata.bindings`) are processed by blocks-render before a block's renderer runs (see its README,
"Block bindings"). The attributes a binding may set are WordPress's fixed list: paragraph, heading and list-item
`content`; image `id`, `url`, `title`, `alt` and `caption`; button `url`, `text`, `linkTarget` and `rel`; post-date
`datetime`; navigation-link and navigation-submenu `url`. A bound value of a rich-text attribute (paragraph, heading
and list-item `content`, image `caption`, button `text`) replaces, after `wp_kses_post`, what the block's element (the
first `p`, `h1`–`h6`, `li`, `figcaption`, or `a` or `button`) holds in the saved markup, up to the first inner block
it holds; a bound image `url`, `alt` or `title` is set on the first `img`, and a bound button `url`, `linkTarget` or
`rel` on the first `a` (`href`, `target`, `rel`), URLs through `esc_url` (a value it empties, such as a `javascript:`
URL, keeps the saved one) and other values entity-escaped, `true` as a bare attribute and `false` removing it. Image
`id`, post-date `datetime` and the navigation `url` change no markup: they reach the renderer only, which sees every
bound value, as each block's entry below says. Any other binding changes nothing. The module registers the four core
sources `core/post-meta`, `core/post-data`, `core/term-data` and `core/pattern-overrides` ("Block binding sources"
below).
- `core/heading` (`HeadingRenderer`) and `core/list` (`ListRenderer`): the class `wp-block-heading` goes on the
  content's first `h1` to `h6` tag, and `wp-block-list` on its first `ol` or `ul` tag, wherever the tag is. Empty
  content and content without such a tag come back as they are. They read nothing but the content. A heading's bound
  `content` is already in the content they get.
- `core/shortcode` (`ShortcodeBlockRenderer`): `wpautop` over the saved text, nothing else; its shortcodes expand when
  `the_content` runs `do_shortcode`, as in WordPress.
- `core/button` (`ButtonRenderer`): a button whose content has tags but no link or button element, or whose first
  link or button holds nothing but comments, renders nothing; content without any tag comes back as saved. A saved
  `style.dimensions.width` goes on the first tag with the class `wp-block-button`: `has-custom-width`, and for a
  percentage `wp-block-button__width` (with `wp-block-button__width-25`, `-50`, `-75` or `-100` for those exact
  values) and `--wp--block-button--width: <n>`; otherwise `width: <value>`, or
  `width: var(--wp--preset--dimension--<slug>)` for a dimension preset. Presets are looked up in the button's own
  `dimensionSizes` setting only (custom, then theme, then default; the first preset with the slug answers), as
  WordPress does. A width that is not one declaration safecss keeps as it is is left out (D7). A bound `text`, `url`,
  `linkTarget` or `rel` is already in the content it gets, so a button whose `url` is bound to `""` writes
  `href=""`.
- `core/file` (`FileRenderer`): with a truthy `displayPreview` it queues the script module
  `@wordpress/block-library/file/view`, puts `data-wp-interactive="core/file"` on the content's first tag, and gives
  the first `object` after it `data-wp-bind--hidden="!state.hasPdfPreview"`, `hidden` and the label
  `Embed of <saved label>.` (or `PDF embed` when the saved label is missing, empty, `0` or `PDF embed`). Content
  without such an `object` comes back as saved, with the module still queued. It reads nothing but the block.
- `core/video` (`VideoRenderer`): when the content holds the text `<video`, the `id` is an integer above 0 that names
  an attachment of the site, and that attachment's metadata stores a width and a height above 0, the first `video`
  tag gets them and `style="aspect-ratio: <w> / <h>;<saved style>"`. It reads the attachment through `RenderMedia`,
  whoever views the page, as WordPress reads it.
- `core/icon` (`IconRenderer`): the icon `icon` names (`core/<name>`) from WordPress's icon library (`CoreIcons`), in
  `<div <wrapper attributes>>`; an empty name or one the library does not hold renders nothing. The `svg` gets the
  style engine's CSS and class names for the text, background and border colours (a saved `textColor`,
  `backgroundColor` or `borderColor` wins over the custom colour), the border, `style.spacing.padding` and
  `style.dimensions.width`; `is-flip-horizontal`/`is-flip-vertical`; `rotate: <n>deg;` for a rotation whose PHP
  integer is not 0; and `role="img"` with the `ariaLabel`, or `aria-hidden="true" focusable="false"` without one. The
  wrapper takes the class name, alignment, anchor and margin. It reads nothing but the block and the icon library.
- `core/image` (`ImageRenderer`): content without `<img` (in any case), or whose first `img` has no `src` or an
  empty or `0` one, renders nothing. With a binding of `id` (`metadata.bindings.id`) and an `id`, a class not already
  holding `wp-image-<id>` has each `wp-image-<digits>` rewritten to it; a gallery image's `data-id` goes on the `img`
  (the bound id when there is one), escaped as given. When the `caption` attribute is empty, the first `figcaption`
  after the `img` is cut if it holds nothing but comments (D9). A bound `url`, `alt`, `title` or `caption` is already in
  the content it gets and in its attributes: an image whose `url` is bound to `""` has an empty `src` and renders
  nothing, and one whose `caption` is bound to `""` loses its emptied `figcaption`. The renderer records per image
  whether the lightbox applies (a saved `lightbox` wins, else the theme's `core/image` lightbox setting; `enabled` must
  be the boolean `true` and the image unlinked) and, when it does, queues the script module
  `@wordpress/block-library/image/view`.
  It reads nothing but the block and the global settings; the classic theme's outer container and duotone are
  blocks-render's `render_block_core/image` filters.
- The image lightbox (`ImageLightboxFilter`, WordPress's `render_block_core/image` filter at priority 15): for an image
  whose render turned it on, and that has a `figure` with an `img` after it, the `core/image` interactivity config
  gets the lightbox's labels and its state an entry per image (under a uniqid: the image's source, srcset and
  dimensions, the saved `alt`, classes, styles and `scale`, and the gallery context); the figure gets
  `wp-lightbox-container` and the `core/image` directives, the `img` the lightbox's directives, and WordPress's trigger
  button goes right after that `img` (D10). The overlay (`LightboxOverlay`) is added to the page's footer once per
  request at `wp_footer` priority 10 (after the duotone SVG filters, which WordPress hooks at that priority first),
  with the theme.json's text and background colours when the theme has one. The source, dimensions and srcset come
  from the attachment the saved `id` names (a positive integer or a text of digits, D19), read through
  `RenderMedia` on the current site whoever views the page, as WordPress reads it; without an id the source is the
  `img`'s `src`.
- `core/gallery` (`GalleryRenderer`, with `GalleryDataFilter` and `GalleryContextFilter`, WordPress's
  `render_block_data` and `render_block_context` filters of the gallery, first and second at priority 10): each image
  directly in a gallery whose saved `id` is set and whose `data-id` is not gets the id as its `data-id` (in PHP's
  string form, escaped as WordPress escapes it, never looked up), and each gallery gets a `galleryId` (a uniqid) in the
  context its images receive. The renderer adds the request's next `wp-block-gallery-<n>` to the first tag after the
  images rendered (a gallery that renders nothing takes one too) and stores the gap in the `block-supports` store:
  `--wp--style--unstable-gallery-gap` on `.wp-block-gallery.wp-block-gallery-<n>`, from the saved
  `style.spacing.blockGap` (its `left` for an object), else the theme's global gallery gap, with
  `var:preset|spacing|<slug>` written as the preset's variable, `0` as `0px` and anything empty, not text, or holding
  `\`, `(`, `&`, `=`, `}` or `/*` as the default gap; each viewport breakpoint (`@mobile`, `@tablet`) that sets a gap
  gets a rule in its media query. With `randomOrder` the image figures are shuffled in place. When the `core/image`
  state holds lightbox images of the gallery (entries with its `galleryId`), the first tag gets the
  `core/gallery` directives and each lightbox figure its number: `Enlarged image N of T` (with `: <alt>`), `Enlarge N of
  T` and its `order`. With a `dynamicContent` source `core/attached-media` the gallery shows the images attached to the
  context's post (an integer above 0 or a text of digits; the current post when the context has no `postId` or a
  null one, and no images for any other value, D27): at most 100 (WordPress's own number), or
  `quarkword.blocks.max-query-items` when that is lower (D21), by date or by title, each rendered as an image block at the gallery's size,
  linked as `linkTo` says, with its caption through kses and the aspect ratio through safecss, in a wrapper with the
  gallery's support attributes. Attachments are read through `RenderMedia` on the current site, whoever views the page,
  as WordPress reads them; another source, no post or no attached image renders nothing.
- `core/cover` (`CoverRenderer`, with `CoverEmbed`): with `backgroundType` `image` and a `useFeaturedImage` PHP reads
  as true, the current post's featured image (`PostThumbnails`) goes right before the first `<div` tag text that holds
  `wp-block-cover__inner-container` followed by a space, `|` or `"`, as WordPress's pattern finds it (D22): the
  thumbnail's `img` at `sizeSlug` (else `post-thumbnail`) with `wp-block-cover__image-background`,
  `data-object-fit="cover"` and, with a focal point, `data-object-position` and `object-position`; with `hasParallax`
  or `isRepeated`, a `div` with the thumbnail's URL at `sizeSlug` (else `full`) as its `background-image`, the focal
  point (else `50% 50%`) as its `background-position`, `has-parallax`/`is-repeated`, and `role="img"` with the
  alternative text (tags stripped, trimmed) when there is one. A focal point coordinate is PHP's `round(value * 100)`:
  a missing one counts 0, a text by its leading number; one that is a list, an object or a text starting with no number
  makes the whole focal point count as absent (D11). With `backgroundType` `embed-video` and a `url`, the URL's oEmbed
  HTML is asked for through the oembed module, once per URL and request (at most
  `quarkword.blocks-render.embed.max-fetches` URLs per request, D23), and the first `figure` whose tag text holds the
  word `wp-block-embed` becomes a `div` with an autoplaying `iframe`: the HTML's first `src`, with YouTube's, Vimeo's
  or VideoPress's background parameters, rebuilt from its scheme, host, path and query as WordPress rebuilds it (a
  protocol-relative source gives `src=""`, as in WordPress). No HTML, no `src` or no such figure leaves the content as
  saved. It reads the post as the viewer reads it and the attachment as WordPress reads it.
- `core/media-text` (`MediaTextRenderer`): with a `useFeaturedImage` PHP reads as true and a current post whose
  featured image (`PostThumbnails`) has a URL at the `post-thumbnail` size (the full image when the attachment has no
  file of that size), the block shows that image. With `imageFill`, every `div` with the class `wp-block-media-text`
  trades `is-image-fill` for `is-image-fill-element`. The first `figure` with the class `wp-block-media-text__media`
  (the last one with `mediaPosition` `right`) gets the id `wp-block-media-text__media-<n>` from the request's shared
  counter, and an empty `<img class="wp-block-media-text__featured_image">` is written after every opener text that is
  exactly that figure's (white space aside), as WordPress's pattern finds it (D25). The content's first `figure`,
  whatever its class, then loses its `id`, and the first such `img` after it gets the URL, `wp-image-<id>
  size-<mediaSizeSlug, else full>`, the alternative text (tags stripped, trimmed) and, with `imageFill`,
  `object-position` at the focal point (else `50% 50%`); without such an `img` the generated id stays. As in
  WordPress, the media figure on the left so ends without an id, and with the media on the right an anchored figure in
  the content column loses its id. A focal point coordinate is read as for the cover; one WordPress cannot multiply
  makes the whole focal point count as absent (D24). It reads the post as the viewer reads it and the attachment as
  WordPress reads it.
- `core/accordion` (`AccordionRenderer`) and `core/accordion-item` (`AccordionItemRenderer`): the accordion's first tag
  with the class `wp-block-accordion` gets `data-wp-interactive="core/accordion"` and its context (`autoclose`). An
  item draws the id `accordion-item-<n>` from the request's shared counter after its inner blocks rendered, adds
  `isOpen` to the `core/accordion` state (recorded as WordPress's JSON shows it, `{}`), and, only when it finds its
  item, toggle and panel tags in that order, gives them their directives, the toggle and panel ids, `aria-controls`
  and `aria-labelledby`. An item whose `openByDefault` is false gives every `img` of its output
  `fetchpriority="low"`, whatever was found. An accordion with empty or `0` content comes back as it is; an item
  draws no id only when its content is empty (an item saved as `0` renders nothing at the top level, as in WordPress,
  and is content like any other inside another block). The
  directives are not processed on the server yet, as nowhere in QuarkWord (D33): no toggle gets `aria-expanded` and
  no panel `hidden`, so without JavaScript every panel shows; WordPress processes them and writes both.
- `core/tabs` (`TabsRenderer`), `core/tab-list` (`TabListRenderer`) and `core/tab-panel` (`TabPanelRenderer`), with
  `TabsContextFilter` (WordPress's `render_block_context` filter of the tabs, at priority 10 after the gallery's; it
  runs whether the core data is on the class path or not). Before a tabs block's inner blocks render, the filter gives
  it the context `core/tabs-id` (the saved anchor as saved, an empty one included, else `tabs_<n>` from the request's
  shared id counter; an anchor saved as a list or an object counts as none, D26) and `core/tabs-list` (the ids of the
  panels of its first `core/tab-panels` block: a panel's anchor, else `<tabs-id>-tab-<i>`). The tabs block renders
  nothing when its tabs id is empty as PHP reads it; otherwise it adds the list to the `core/tabs` state under the
  tabs id and gives its first tag with the class `wp-block-tabs` its context (`tabsId`, `activeTabIndex`) and
  directives. The tab list labels its first `wp-block-tab-list` tag (`aria-label`: the `ariaLabel` without tags, else
  `Tabbed content`) and gives each following `button`, while the list lasts, its panel's id (`aria-controls`,
  `id="tab__<id>"`), its index and its directives. A panel keeps the id of its first `wp-block-tab-panel` tag, or gets
  `<tabs-id>-tab-<index>`, and gets `aria-labelledby` and its bound `hidden`. Ids are escaped once (D13) and each tabs
  block counts its own panels (D14). The directives are not processed on the server yet (D33): no panel gets
  `hidden`, so without JavaScript every panel shows; WordPress processes them, so every panel gets `hidden` on the
  server and the view module shows the active one.
- `core/footnotes` (`FootnotesRenderer`): the `footnotes` meta of the post the context's `postId` names (an integer
  above 0 or a text of ASCII digits, D15), read as the viewer may read the post (D15), as an `ol` in the block's wrapper with one `li` per
  footnote: its id attribute-escaped, its content through `wp_kses_post`, then a space and a link back to
  `#<id>-link` labelled `Jump to footnote reference <n>` around the arrow U+21A9 U+FE0E. Nothing is written when the
  post's password is required for the request (the visitor's cookie, or a REST request's `password` parameter, did
  not give it; in a loop each post is judged on its own), when the meta is empty or `0`, or when it is not JSON
  holding a non-empty list or object (an object's values are taken in order). The JSON is read as PHP's `json_decode`
  reads it, with the block parser's limits. Each entry is written as WordPress writes it, warnings
  included: ids and contents that are numbers, booleans or null as PHP writes them (`5`, `1`, nothing), an id that is
  a list or an object as `Array`, and a missing key, or an entry that is a number, a boolean, null or a list, as
  nothing. An entry that is a text, or whose content is a list or an object, is skipped (D12).
- `[playlist]` (`PlaylistShortcode`, a `ShortcodeProvider` that replaces blocks-render's kept text): WordPress's
  player markup for the audio attachments (or, for any `type` but `audio`, the video ones) an `ids` or `include` list
  names, in the list's order unless `orderby` says otherwise (read as every query reads it, `PostOrders.parse`, as the
  gallery shortcode reads it: `rand` at random, ties by id), or for the children of the post `id` names (by default
  the current post). The children are shown only to a viewer with `read_post` on that post, so never to a logged-out
  visitor, and only when its password is not required for the request; an `ids` list lists the attachments it names,
  whoever asks, as in WordPress. An `id` names a post only when it is an integer above 0 or a text of ASCII digits, and
  an id list with no piece lists nothing (D28). The markup is an empty `audio` or `video` element sized from the
  theme's `$content_width` (less 22 pixels; 640 by 360 without one, a video track's own dimensions resizing the
  height), a `<noscript>` list of links to the files and the tracks as JSON in a
  `<script type="application/json">`, written as `wp_json_encode` with `JSON_HEX_TAG | JSON_UNESCAPED_SLASHES` writes
  it. Each track has its file, type (D30), title, caption, description, the display keys of its stored metadata,
  a video's dimensions (D29), and, unless `images` is empty or `0`, its own featured image at `full` and `thumbnail`,
  or the type's icon without one. The first playlist of a request that shows tracks queues the style
  `wp-mediaelement` and the script `wp-playlist` and adds WordPress's playlist templates to the footer at `wp_footer`
  priority 0, before every footer item of a higher priority; the player itself is the scripts' work. There is no
  `post_playlist` filter and no feed form. The `core/playlist` block
  is described below.
- `core/details` (`DetailsFilter`, WordPress's `render_block_core/details` at priority 10): in a block that is closed
  when the page loads, every `img` gets `fetchpriority="low"`. It reads the saved `showContent` as saved, so a value
  the schema rejects still counts by PHP's truthiness.

A renderer is active only while its block type is registered. A block filter is not: like WordPress's hooks, which
run for a block of an unregistered type, the details filter, the image lightbox filter, the gallery's data and context
filters and the tabs context filter (and blocks-render's paragraph class filter) run whether the core data is on the
class path or not. Without the data the lightbox filter finds no image the image renderer turned it on for, so it
changes nothing.

### The post block renderers

The post blocks read one of two posts, as WordPress's do: the global post (the main query's global post when it is
the current post, with a preview's changes, else the current post as the viewer may read it), or the post the block
context's `postId` names (an integer above 0 or a text of ASCII digits), read as the viewer may read it (D37).
The post content, the post navigation link and the time to read show the global post, and the post title shows its
title; every other post block, and the post title's link, shows the context post. Every post read, the adjacent
posts, a post's author, terms and ancestors included, goes through the viewer's visibility; a link's path names its
stored parents' slugs, as WordPress's does, whoever may read those parents.

- `core/post-title` (`PostTitleRenderer`): the global post's title, with its `Protected: ` or `Private: ` prefix and
  the `the_title` filters, not escaped, in an `h2` (or `p` for the integer `level` 0, `h1` to `h6` for a `level` PHP
  reads as 1 to 6, the default `h2` for anything else, D36). Nothing is written without a context `postId`, when the
  context post is not one the viewer may read, or when the title is empty or `0`. With a truthy `isLink` the title
  links to the context post's permalink, with the attribute-escaped `linkTarget` and, when `rel` is not empty, the
  `rel`. The legacy `textAlign` attribute adds `has-text-align-<value>`, and a link colour
  (`style.elements.link.color.text`) `has-link-color`, before the support classes.
- `core/read-more` (`ReadMoreRenderer`): a link to the context post, the wrapper attributes first, then its
  permalink and the attribute-escaped `linkTarget`; the text is `content` through `wp_kses_post`, or `Read more`,
  followed by `<span class="screen-reader-text">: <title></span>` with the post's prefixed, filtered title (or
  `untitled post <postId>` for an empty one). A non-empty `justifyContent` adds `is-justified-<value>`. Nothing is
  written without a context `postId` or when the context post is not one the viewer may read.
- `core/post-content` (`PostContentRenderer`): the content `get_the_content()` gives without a post (the post data's
  page, the more tag as the query that set it up decides it, or the global post's password form, which under a block
  theme has the button block's markup and queues its stylesheet), followed by the page links when the global post
  holds a `core/nextpage` block, with `]]>` written `]]&gt;`, then through the `the_content` filters, in a `div` (or the
  `tagName` `main`, `section` or `article`, in any case) with the class `entry-content`. Nothing is written without a
  context `postId`, without a global post, or when the result is empty or `0`. The block is guarded per request by
  the post id PHP's `(int)` reads from its context `postId` (`5`, `"5"`, `" 5"`, `"05"` and `"5.0"` are one key,
  where WordPress's static guard keys the value as a PHP array key and tells the texts apart, blocks-render D11): a
  post-content block nested in one for the same id writes nothing, so a post holding the block shows its content once; siblings render in full, and a
  plain `the_content` pass over such a post is not guarded, so its content shows twice there, as in WordPress. A
  chain of posts showing one another stops at the first post seen again, or at the request's render depth (blocks-render's D11);
  past the request's render budget (D11 too) the block writes nothing. A
  `postId` that is a list or an object, which no core block provides and on which WordPress stops the page, writes
  nothing (D46).
- `core/post-excerpt` (`PostExcerptRenderer`): `get_the_excerpt` of the context post, asked for at 101 words (and
  with an empty excerpt more text when the block has a more text): WordPress's literal for a password-protected post
  whose password the visitor has not given, a stored excerpt as stored, else one generated from the content page the
  request shows, with the blocks an excerpt may not hold (post-content and post-excerpt among them) left out, so the
  generation never renders the block again. The excerpt is then cut with `wp_trim_words` to `excerptLength` words with
  `&hellip;`, which strips every tag, a stored excerpt's too. The length is cast as PHP's `(int)` casts it (`"3"` as
  3, a fraction as its whole part toward zero, `-0.9` as 0, a float beyond the integer range wrapped modulo 2^64 and
  an infinite one as 0, a numeric text saturating at the range's ends); `-1` and `-2` keep all words but the last and
  lower numbers none. A length cast to the largest integer (`9223372036854775807`, a larger integer text, `"1e300"`),
  on which WordPress stops the page, counts as absent, so the default 55 applies (D47). A non-empty `moreText` adds a
  link to the post, its text through `wp_kses_post`, in a paragraph of its own unless `showMoreOnNewLine` is set and
  false as PHP reads it; inline, the link follows a space, and the space is written even without a link. The legacy
  `textAlign` attribute and a link colour add their classes before the support classes. Nothing is written without a
  context `postId` or when the context post is not one the viewer may read (D37).
- `core/post-date` (`PostDateRenderer`, with `PostDataBinding`): `<time datetime="D">text</time>` in a `div`. `D` is the
  `datetime` attribute, with a bound value already in it (any source); without one, and without a
  `metadata.bindings.datetime` binding that has both a `source` and `args`, the block asks the `core/post-data` source
  itself ("Block binding sources"): the context post's `modified` date when `displayType` is exactly `modified` (adding
  the class `wp-block-post-date__modified-date`), else its `date`. A binding whose source has no value leaves the
  attribute as saved. A date is the post date in PHP's `c` form: QuarkWord stores the GMT time and shows it in the zone
  the site has now, so after a zone change it keeps the time where WordPress keeps the local wall time (posts D3); a
  modification date counts only when later than the date, else it is `""`. Nothing is written when `D` is empty or `0`.
  The text is `wp_date` of `D` in the site's zone with the `format`, or the `date_format` option when the format is
  empty as PHP reads it; for the format `human-diff` it is `human_time_diff` to now with ` ago`, or ` from now` for a
  later date. `D` is read as `strtotime` reads ISO 8601 and MySQL date-times; another text, such as `tomorrow`, has no
  text, and reads as the Unix epoch under `human-diff` (D38). A truthy `isLink` with a context `postId` wraps the time
  in a link to the context post (an empty `href` for a post the viewer may not read). The modified-date class, the
  legacy `textAlign` attribute and a link colour add their classes, in that order, before the support classes.
- `core/avatar` (`AvatarRenderer`, with `AvatarMarkup`, WordPress's `get_avatar`): a user's Gravatar in a `div`. The
  user is the `userId` attribute when it is set, else the author of the context post (read as the viewer may read
  it, D37) when the context sets `postId`, else the main query's `author` variable (an author archive without posts).
  Nothing is written for a `commentId` in the context (no comments exist), for a `userId` PHP reads as empty (`0`,
  `"0"`), or when no user is named; an id that names no user shows the site's default image. A `userId` or `author`
  variable that is not an integer above 0 or a text of ASCII digits counts as absent (D39). The image is
  `<img alt='…' src='…' srcset='… 2x' class='avatar avatar-N photo …' height='N' width='N' …/>` with single quotes:
  the alt is `<display name> Avatar` (the stored name, attribute-escaped), the addresses are the Gravatar of the
  user's e-mail hash at the size and at twice the size (PHP's `(int)` of `size`, its absolute value, 96 for 0, and
  PHP's integer overflow for the double), `avatar-default` marks a user without a hashed address, and the class ends
  with `wp-block-avatar__image` and the border classes. The border (`style.border`, its colour replaced by the
  `borderColor` preset when that is set) goes through the style engine into a `style` attribute after `width`, as the
  shared block supports write declarations. Then come `loading`, `fetchpriority` and `decoding` in the context
  `get_avatar`: avatars take part in the request's content-media count (even while the site does not show them), so
  in the loop of the main query the first three media are not lazy and a large first one gets the high priority;
  inside `the_content` they get none. With a truthy `isLink` the image is linked to the user's posts, with the
  attribute-escaped `linkTarget` and, for `_blank` exactly, an `aria-label`. When the site's `show_avatars` option is
  off the wrapper (and the link) hold nothing. No e-mail address is written: only its hash goes to Gravatar, and the
  `initials` default image takes the initials of the display name.
- `core/post-author`, `core/post-author-name` and `core/post-author-biography` (`PostAuthorRenderer`,
  `PostAuthorNameRenderer`, `PostAuthorBiographyRenderer`, with `PostAuthors`): the author is the author of the
  context post (read as the viewer may read it, D37) when the context sets `postId`, else the user the main query's
  `author` variable names (an author archive; a variable that is not an integer above 0 or a text of ASCII digits
  counts as absent, D39). Nothing is written without an author. An id that names no user is written with an empty
  name, an empty biography and the default avatar, as WordPress writes it. The post author and author name blocks
  also write nothing when the context's `postType` is a type that is not registered or does not support `author`
  (a list or an object as the type counts as such a type, D46); the biography checks no type. The display name and
  the biography are written as stored, unescaped and without paragraphs or other display filters: every QuarkWord
  write path stores them through WordPress's save filters. No e-mail address is written.
  - post-author: `<div wrapper>[<div class="wp-block-post-author__avatar">image</div>]<div
    class="wp-block-post-author__content">[<p class="wp-block-post-author__byline">byline</p>]<p
    class="wp-block-post-author__name">name</p>[<p class="wp-block-post-author__bio">bio</p>]</div></div>`. The
    avatar div is written for a truthy `showAvatar`, holding `get_avatar`'s image at PHP's `(int)` of `avatarSize`
    with an empty alt (see `core/avatar`), or nothing when `avatarSize` is empty as PHP reads it or the site does not
    show avatars; the image is made, and counts among the request's content media, whenever `avatarSize` is not
    empty, even when `showAvatar` is off, as in WordPress. The byline goes through `wp_kses_post` and is written when
    it is not empty as PHP reads it. The name is linked to the author's posts (`<a href="…" target="…">`) only when
    both `isLink` and `linkTarget` are truthy. The biography paragraph is written for a truthy `showBio`, empty when
    the author has none. Extra classes: `items-justified-<itemsJustification>` and `has-text-align-<textAlign>` when
    set, then `has-link-color`.
  - post-author-name: `<div wrapper>name</div>`, the name inside `<a href="…" target="…"
    class="wp-block-post-author-name__link">` for a truthy `isLink`, whatever the target. Extra classes: the legacy
    `has-text-align-<textAlign>` when set, then `has-link-color`.
  - post-author-biography: `<div wrapper>biography</div>`, nothing when the biography is empty as PHP reads it.
    Extra class: the legacy `has-text-align-<textAlign>` when it is not empty as PHP reads it.
- `core/post-featured-image` (`PostFeaturedImageRenderer`, with `FirstImage`): `<figure wrapper>image overlay</figure>`
  for the post the context's `postId` names (an integer above 0 or a text of ASCII digits, D16), read as the viewer
  may read it; a password-protected post's featured image is shown, as WordPress shows it, and the attachment's own
  status and parent are not checked. The image is the featured image at `sizeSlug` (`post-thumbnail` when not set)
  through `PostThumbnails`, with the loading attributes of the `the_post_thumbnail` context, so it counts among the
  request's media in the loop of the main query; the border classes replace its `attachment-<size> size-<size>`
  classes. With `isLink` the image and the overlay are linked to the post (`<a href="…" target="…" rel="…">`, no
  `rel` when it is empty as PHP reads it), and the image's alternative text is the post's title with its
  `Protected: ` or `Private: ` prefix, tags stripped, or `Untitled post <id>`. The image style is the border
  declarations, `aspect-ratio` (and `width:100%`), `height` (or `height:auto` with a width), `width`, `object-fit`
  (`scale`, `cover` by default) and the shadow; a value safecss would drop or change, or that holds a `;`, counts as
  not set (D41). Without a featured image and with `useFirstImageFromPost`, the first `img` of the post's raw content
  is copied with the block's style (not while the post's password is required, D42). The overlay
  (`<span class="wp-block-post-featured-image__overlay …" style="…" aria-hidden="true"></span>`) is written when
  `dimRatio` is truthy. Nothing is written without an image.
- `core/post-terms` (`PostTermsRenderer`): the terms of the `term` taxonomy on the post the context's `postId` names
  (an integer above 0 or a text of ASCII digits), read as the viewer may read it (D37). Nothing is written without a
  context `postId` or a `term`, for a taxonomy that is not registered or not publicly queryable, or when the post has
  no term of it (whatever the prefix). The terms come by name ignoring case, each as `<a href="…" rel="tag">name</a>`:
  the escaped address of the term's archive (a hierarchical taxonomy's under its ancestors' slugs when its rewrite
  asks for them) and the name as stored (every write path stores it through WordPress's save filters), or for a
  post format the format's label (`Aside`, empty for a slug that names no format), as WordPress reads format terms.
  Between two terms, `<span class="wp-block-post-terms__separator">…</span>` holds the escaped `separator`, a single space when
  it is empty as PHP reads it. `<div wrapper>` with the `prefix` span (`<span
  class="wp-block-post-terms__prefix">`, when the prefix is not empty as PHP reads it) goes through `wp_kses_post`
  before the terms, and the `suffix` span with `</div>` likewise after them, as in WordPress, so tags they leave open
  stay open. Extra classes: `taxonomy-<term>`, the legacy `has-text-align-<textAlign>` when set, then
  `has-link-color`.
- `core/post-navigation-link` (`PostNavigationLinkRenderer`): on a singular request only, the link to the post
  before (`type` `previous`) or after (`next`, the default) the global post; any other `type` writes nothing. The
  adjacent post is of the same type, by date and then id, published or of a private status the viewer may read (every
  private post with the type's `read_private_posts`, else the viewer's own), a password-protected one included; with a
  `taxonomy` that is not empty as PHP reads it, it shares one of the global post's terms of that taxonomy, and an
  unregistered taxonomy finds none. On an attachment's page the previous post is its parent (the attachment itself
  when it has none). The wrapper `<div>` (extra classes `post-navigation-link-<type>`, then the legacy
  `has-text-align-<textAlign>` when set) is written even without an adjacent post. The link is
  `<a href="permalink" rel="prev|next">…</a>`, the permalink unescaped as WordPress writes it. Its text is `Next` or
  `Previous`, or the `label` as saved (not escaped: saving it applied kses), or with `showTitle` the adjacent post's
  title (`Next Post` or `Previous Post` when empty as PHP reads it) through the `the_title` filters without the
  `Protected: ` or `Private: ` prefix. With `showTitle` and `linkLabel` the text is a label span (`Next:` or
  `Previous:` without a label) and a title span; with `showTitle` alone a label is written before the link through
  `wp_kses_post`. In the text `%title` is replaced, then `%date` (the adjacent post's date in `date_format`); in the
  whole, `%link` is the link. An `arrow` of `arrow` (→, ←) or `chevron` (», «) is written after a next link or before
  a previous one, in place of a label written before the link. A link its placeholders would grow past 16 times
  its input plus 65,536 characters is left out (D48). The order compares each post's stored date instant,
  where WordPress compares the local `post_date` text: they differ only for posts saved before a change of the site's
  zone (posts D3, the local date is derived from the stored instant) and for posts dated within the hour a DST
  fall-back repeats. On an attachment's page, a parent the viewer may not read is not named (D37).
- `core/post-time-to-read` (`PostTimeToReadRenderer`): `<div wrapper>text</div>`, the time it takes to read the
  global post, or its word count. Nothing is written without a context `postId` or without a global post; the
  context's post is only a gate, and the words are `get_the_content()`'s without a post (the post data's content
  page, the more tag as the query that set it up decides it, or the global post's password form while its password
  is required), counted by lib-wp-formatting's `ReadingTime` in the site's word count type (`words` for English; only
  the exact names `characters_excluding_spaces` and `characters_including_spaces` count characters; a text with an
  unclosed `<!--` followed by 999,999 or more bytes of UTF-8 (PHP's default PCRE JIT), which WordPress counts as 0,
  is counted, lib-wp-formatting D13). The `time` mode (the default) writes `min–max minutes` with a truthy `displayAsRange` (the default), the
  minutes at `averageReadingSpeed` (189 by default) times 0.8 and 1.2, the upper bound raised to one more than the
  lower when they are equal, or else `n minute(s)`. Each number is rounded half away from zero, cast as PHP's `(int)` casts a
  float (wrapped beyond the integer range, 0 when infinite) and raised to at least 1, and has no thousands separator;
  a negative speed gives one minute. A speed PHP reads as zero (`0`, `0.0`, `"0"`, `"0.0"`, `1e-400`) counts as
  absent, so 189 applies (D43). The `words` mode writes `n word(s)` (`n character(s)` for a character type) with a
  thousands separator; any other mode writes an empty `<div>`. The legacy `has-text-align-<textAlign>` class is
  added when `textAlign` is not empty as PHP reads it.
- `core/breadcrumbs` (`BreadcrumbsRenderer`, `BreadcrumbItems`): `<nav wrapper><ol>…</ol></nav>`, the trail to the
  request's page as the main query describes it. On the front page nothing is written unless `showOnHomePage` is set.
  With `showHomeItem` (the default) the trail starts with `Home`, linked to the home address off the front page and on
  a static front page's later content pages, and on the front page linked to the listing's first page past that page.
  Then, by the first that applies: the posts listing (the posts page's title, when one is set), a static front page's
  later content page, a search (`Search results for: "…"`, the attribute-escaped query cut to ten words), a request
  that found nothing (`Page not found`), an archive (a date's year, month and day from `year`, `monthnum` and `day` or
  from `m`, each linked to its archive when a deeper part follows; a term after its ancestors, each linked; a post
  type's `archives` label; an author's display name), or the post the context's `postId` names. A post's trail is its
  type's archive (the posts page, titled, for `post`, when it differs from the home address), then its ancestors for a
  type with a hierarchy and no taxonomy or no truthy `prefersTaxonomy`, else the first term by name of the first
  public, REST-visible taxonomy holding one, after that term's ancestors; a post of a type without hierarchy that has a
  parent (an attachment) takes its parent's trail. The post's title comes last, linked to its permalink and followed by
  `Page n` or `Comments Page n` on a later content or comments page. The deepest item of a paged listing links to the
  listing's first page (`get_pagenum_link(1)` of the request's address), followed by `Page n`. Titles carry their
  `Protected: ` or `Private: ` prefix and the `the_title` filters, `(no title)` when empty; a post's titles pass
  `wp_kses_post`, every other label is escaped; every unlinked item is `<span aria-current="page">`. Without
  `showCurrentItem` the last item is dropped, and an empty trail writes nothing. The wrapper takes
  `style="--separator: "…";"` (the `separator`, `/` by default, with backslashes and double quotes escaped by a
  backslash, merged with the support styles through `safecss_filter_attr`, which drops each `;`-separated part it
  refuses: a part holding an escaped quote or backslash, `&`, `=`, `}`, `/*`, or `(` outside a function it allows
  such as `var()` or `calc()`; a separator whose first part the filter refuses while it keeps a later one adds no
  style, D49) and
  `aria-label="Breadcrumbs"`. Nothing is written without a context `postId`
  and `postType` for a post's trail, or when the context post is not one the viewer may read (D37); an ancestor, the
  post an attachment belongs to and a posts page the viewer may not read are left out (D44). Ancestors are read once
  each and a loop in stored parents ends where it comes back. The ancestor walks have no depth limit, as WordPress's
  have none: a cap would cut a deep but valid hierarchy short, and each walk is a loop that remembers what it met, so
  depth costs no thread stack and a chain costs time linear in its length.

### Block binding sources

The module registers WordPress's four core block bindings sources as `BlockBindingSource` beans (blocks-render,
"Block bindings").

- `core/post-data` (`PostDataBinding`, label "Post Data", context `postId` and `postType`): the argument `field` when
  it is not empty as PHP reads it, else the legacy `key`. `date` is the post date in PHP's `c` form, `modified` the
  modification date in that form when it is later than the date (else `""`), and `link` the permalink through
  `esc_url`; any other field has no value. The post is the block's own `id` for `core/navigation-link` and
  `core/navigation-submenu` (as their type's schema lets it through), else the context's `postId`. `core/post-date`
  asks it for its own date too.
- `core/post-meta` (`PostMetaBinding`, label "Post Meta", context `postId` and `postType`): the argument `key` must
  name a meta key registered with `show_in_rest` for the context's `postType`, or for every type (only those when the
  context has no `postType`), that is not protected (as WordPress's `is_protected_meta` judges it), so internal meta
  (`_edit_lock`, `_wp_attached_file`, a plugin's own keys) never reaches a page. The value is the key's first stored
  value, raw (the replacement escapes it), as PHP's text of a scalar; with nothing stored, the key's registered default
  for the post's type, else `""`. A value stored as a list or a map, and a `key` given as a non-empty list or map, keep
  the saved value (blocks-render D52). WordPress finds the key's registration in the type's keys followed by every
  type's, merged by PHP's `array_merge`, which numbers the keys that are PHP integers (`"1"`, `"-2"`; not `"01"`) 0, 1,
  … in that order: an integer key finds the registration of whichever integer key took its number, and that one must
  be shown in REST too, so a registered integer key whose number holds no such registration gives no value, as in
  WordPress (without a `postType` the keys of every type are merged twice). Where WordPress finds one there, it prints
  an integer key that is not registered or not shown in REST; such a key gives no value here (D87).

The two post sources read the post as WordPress's sources read it:

- An id empty as PHP reads it gives no value: the saved value stays.
- A numeric id (a number, or a text PHP reads as one, such as `" 7"` or `"7.5"`) names the post PHP's `(int)` of it
  gives. That post is read when it is publicly viewable (a viewable type and status; an attachment takes its parent's
  status) or the viewer may `read_post` it, and only when its password, if it has one, was given in this request (an
  administrator without the cookie gets no value either). A published post of a type that is not publicly viewable (a
  synced pattern, a menu, a type registered with `public` or `publicly_queryable` false) needs `read_post`.
- Any other id, and one that names no post of the site (0 or less, a deleted post, another site's post), makes the
  checks run on the global post, as WordPress's `get_post` does: when it is publicly viewable and its password, if
  any, was given, `core/post-meta` gives the default of a key registered for every type, else `""` (`false`, which
  empties the element and removes an attribute, for an id that is no number or whose `(int)` is 0, such as `"abc"`,
  `true` or `"0.5"`), and `core/post-data` gives `""` for `date` and `modified` and no value for `link`; otherwise
  there is no value.
- A negative numeric id (`-7`, `"-7"`, `" -7"`, `"-7.5"`) is such an id, but once the global post passed those checks
  `core/post-meta` reads the post with the positive id, as WordPress does, when that post passes the checks of a
  numeric id above; a post the viewer may not read (for example a draft, a private post, a post of a type that is not
  publicly viewable, such as a synced pattern, or a protected post without its password) reads as a missing post
  (D85).

`core/term-data` (`TermDataBinding`, label "Term Data", context `termId` and `taxonomy`) gives one field of a term:

- The field is the argument `field` when it is not empty as PHP reads it: a text, or `true`, which PHP's loose
  comparison takes as `id`. There is no legacy `key`, and arguments that are not a map, or any other field, give no
  value.
- The term is the block's own `id` in the taxonomy its `type` names (`tag` for `post_tag`) for `core/navigation-link`
  and `core/navigation-submenu` (as their type's schema lets them through), else the context's `termId` in its
  `taxonomy`, which only a term template's items have. The id is read as PHP's `(int)` (`" 7"`, `"7abc"` and `"7.9"`
  are 7; `true` and a non-empty list are 1); an id that is empty or not above 0, a taxonomy that is not a non-empty
  text, a taxonomy that is not registered, and an id naming no term of the taxonomy give no value.
- Anyone reads a term of a publicly queryable taxonomy; a term of any other taxonomy, shown in REST or not, only a
  viewer who holds `read` on the site, that is a logged-in member (the taxonomy module's `findForBinding`). A term
  template's items hold their terms, so a bound block of an item does not read its term again when the term is of a
  publicly queryable taxonomy; a term of any other taxonomy is read again with the rule above.
- `id` is the id as the block gave it, as PHP's `(string)` writes it (`" 7"`, `"07"` and `"7abc"` print as given, a
  list as `Array`), not the stored id. `id`, `name` and `slug` are entity-escaped as `esc_html` escapes them, so the
  stored name's entities are escaped again where the value lands in an attribute (`News &amp;amp; x`), as in
  WordPress; a post format's name is its label. `link` is the term's archive link through `esc_url`, `description` the description through `wp_kses_post`,
  `parent` the parent's id (`0` for none) and `count` the stored count.

`core/pattern-overrides` (`PatternOverridesBinding`, label "Pattern Overrides", context `pattern/overrides`) gives a
synced pattern's block the value its `core/block` overrides, `content[name][attribute]`, where `name` is the block's
`metadata.name`; it takes no arguments. A `__default` binding of this source stands for every bindable attribute of
the block (blocks-render, "Block bindings").

- Every `core/block` provides its own `content` (`{}` when it has none), so the overrides never reach into a nested
  synced pattern, and a block outside a synced pattern has none.
- The name must be a text, or an integer, that PHP does not call empty (`""`, `"0"` and `0` name nothing). A text is
  the key as written (`" 5"`, `"05"` and `"5.0"` are keys of their own), an integer the key of its decimal form, so
  `5` and `"5"` name the same overrides. A float, a boolean, a list and a map name nothing. In a synced pattern's
  stored blocks an integral float below 1e17 in magnitude is already the integer (`1.0`, `1e3`, `-1e16`; not `1e17`),
  because the content pass the pattern goes through writes its attributes again, in plain digits up to that size, as
  in WordPress.
- `content` may be a map or a list (a list is keyed `0`, `1`, ..., so the name `1` finds its second entry). A name's
  overrides that are not a map, and an attribute they do not hold, give no value; so does a `content` that is not a
  map or a list.
- The value is written as any bound value is: `null` keeps the saved value, a number or a boolean as PHP prints it,
  `""` and `false` empty the element, rich text goes through `wp_kses_post` and attributes are escaped (an override is
  content the post's author wrote). A list or a map keeps the saved value (blocks-render D52).

### The Query block's query

The blocks inside a Query block that does not inherit the main query (post-template, the pagination links,
no-results and total) each build the query from the block context's `query` and the page, as WordPress's
`build_query_vars_from_query_block` builds it, and run it again for the viewer (`BlockQueries`):

- the page is the request's `query-<queryId>-page` parameter (`query-page` without a `queryId`; in a REST render,
  which has no main query, the REST request's own query parameter, as WordPress reads `$_GET` there) read as PHP's
  `(int)`, 1 when it is empty; the query pages with an offset, `perPage × (page − 1) + offset`, so it never leaves the
  first page and the sticky posts are added on every page, even beyond the last, where nothing else is found; a page
  whose offset leaves PHP's integer range (or Java's) is beyond the last;
- a `perPage` that is not numeric (the block's default `null`) never pages: the `posts_per_page` option's size, on
  every page; 0 takes the option as the size and keeps 0 for the offset, except that with the option at -1 (every
  post) WordPress pages nothing, so the offset and the page are not used; the size is capped (D51);
- `postType` is used when it names a viewable type; `sticky` `only`, `exclude` and `ignore` as WordPress reads them;
  `exclude`, `excludeCurrent` (the global post), `author` (one id is an author's archive, a list or a comma-separated
  text is not), `parents` (hierarchical types), `search`, `categoryIds`, `tagIds`, `taxQuery` (taxonomy to ids, or
  `include` and `exclude` of those, viewable taxonomies only, the terms themselves without children) and `format`;
- `order` is `ASC` or `DESC` in any ASCII case, else `DESC`; `orderBy` is read as `WP_Query` reads it (a search
  ordered by `relevance` or by nothing is ranked); a post list key among others takes the order's direction;
- whether the sticky posts come first follows WordPress's rule for such a query: an author's archive, a search, a
  type's archive, or a term clause at the top level that does not exclude (a posts-without-format clause counts, a
  group of clauses never does) puts none first;
- each id is read as WordPress reads it, PHP's `(int)` and then its absolute value (`"15abc"` is 15, `-3` is 3), 0
  dropped except as a parent (the top level, which `"x"` also gives); each id list keeps its first 10,000 distinct ids
  (D60), and a value of the wrong type counts as absent (D53).

### The query block renderers

- `core/query` (`QueryRenderer`, `QueryEnhancedPagination`): the saved wrapper, its inner blocks rendered. With a
  prepared `enhancedPagination` of `true` and a prepared `queryId` (a number, or a numeric text the type keeps) it is
  interactive: it queues the script module `@wordpress/block-library/query/view` and gives the first tag of its content
  `data-wp-interactive="core/query"`, `data-wp-router-region="query-<id>"`, `data-wp-context="{}"` and
  `data-wp-key="<id>"`, the id as PHP prints it (the directives are not processed, D33). Otherwise it keeps the
  `wp-block-query` handle out of the queue when no earlier block queued it. As WordPress's `render_block_data` filter
  does, a Query whose saved `enhancedPagination` is `true` and whose saved `queryId` is set (even a text the type then
  drops) watches the named blocks rendered inside it: one whose type supports no client navigation
  (`supports.interactivity` not `true` and no `supports.interactivity.clientNavigation` of `true`, or no registered
  type) sets the interactivity configuration `core/router` `{"clientNavigationDisabled":true}` when the Query closes;
  each open Query is filed under its saved id as PHP keys an array, so an inner Query under the same key writes it as
  it closes. A list or an object as that `queryId` counts as none (D53).
- `core/post-template` (`PostTemplateRenderer`): `<ul wrapper>` and one `<li class="…">` per post: the main query's
  posts when the context's `query.inherit` is truthy (none without a main query, as in a REST render), else the
  Query block's own query at its page. No post writes nothing. Each item renders the template's inner blocks again
  with the post as the global post and `postType` and `postId` in their context; the item is set up by the query that
  lists it (the main query outside the main loop, its clone inside it, the block's own query otherwise), so a post
  loop inside an item resets the post data as WordPress does, and the post data goes back to the main query's post
  after the last item. The wrapper's classes are the legacy `is-flex-container columns-<columns>` (the context's
  `displayLayout` of type `flex`, the value as PHP prints it), `has-link-color`, and for a grid layout with a column
  count `columns-<count>` through `sanitize_title` and, with a minimum column width, `has-native-responsive-grid`.
  The item's classes are WordPress's `get_post_class('wp-block-post')` (taxonomy's `PostClasses`, shared with the
  theme layer): the post's id, type and status, its format
  (types that support formats), `post-password-required` or `post-password-protected`, `has-post-thumbnail` (a theme
  with `post-thumbnails`, a thumbnail id, no password required, and not `is_attachment(post)`: on an attachment's page
  a post one of whose fields equals that attachment's id, title or slug has none, which for an untitled attachment is
  every post), `sticky` (a sticky post on the home page's first page), `hentry`, and a class per term of each public
  taxonomy (public is enough, as in WordPress: a taxonomy that is not publicly queryable or not in REST still writes its
  classes, and one that is not public writes none), the term's slug or, when the slug is empty, numeric, or empty or
  `0` once its dashes are trimmed after `sanitize_html_class`, its id; a term whose slug is empty or `0` writes none.
  With a truthy `enhancedPagination` the item gets
  `data-wp-key="post-template-item-<id>"` before its class. The posts are listed as the viewer may read them (D51 for
  the page size). As WordPress primes its caches for a query's posts, the list reads once, before its first item,
  what the post blocks of its items read: the posts, their authors' profiles and their terms of each public or publicly
  queryable taxonomy, and their featured images when the template holds a post featured image or a cover using the
  featured image, at any depth. The post author, author name, author biography, avatar and post terms blocks and the
  item classes read these first. So a loop's statements grow with its queries, never with its items: a 10-post loop
  of title, author with avatar and biography, author name, avatar, two term lists, featured image and date runs 32
  statements, and so does a 50-post one (WordPress runs 13). What is primed for a post serves only the viewer it was
  read for, while the request's post cache still holds that read; a new parent or new terms of the post, or a
  renamed or deleted term, in the request forget it. The list also marks its posts, authors and terms for the link
  builder, which reads what their links need (under the front module: the terms of the term links, the authors'
  profiles, the posts' categories under a `%category%` structure) once for the list when a link first needs it.
- Block queries in a request (`BlockQueries`): a custom query is built for each of post-template, the pagination
  links, no-results and total, as WordPress builds one, and an identical query of the same request for the same
  viewer is answered from the request's memo, as WordPress's query cache answers it without SQL. So a Query block's
  post-template and total read the posts and their count once (WordPress runs 14 statements for post-template alone,
  and as many for post-template with previous, numbers, next, total and no-results), two totals cost one, and two
  Query blocks or two latest-posts lists with the same settings cost one. The query filters (`PostQueryFilter`,
  `pre_get_posts`) run on every call, and a query is kept under the site, the viewer, the query as built (its
  arguments, page, page size and the sticky posts read for it) and the query as the filters left it, as WordPress keys
  its cache on the query after `pre_get_posts`: a filter that leaves out the loop's current post gives each item its
  own list. One ordered at random is never kept, as in WordPress. A post saved, trashed, restored, deleted or re-parented, an attachment added or edited, a post stuck or
  unstuck, terms assigned, a term created, updated or deleted, an option changed, or a change of a user's roles in
  the request forgets every kept query, and so does a post meta value written in the request (`PostMetaChanged`), as
  WordPress reads the query again after one (WordPress forgets fewer: an unrelated option, or new terms of a post when
  the query has no term filter, keep its cache). Latest-posts reads its list uncounted, as
  `get_posts` passes `no_found_rows`.
- `core/query-pagination` (`QueryPaginationRenderer`): `<nav wrapper>` around its rendered inner blocks, with
  `aria-label="Pagination"` and `has-link-color` when it has a link text colour; nothing when the inner blocks render
  only white space, or white space around a single `0`. Its `paginationArrow` and `showLabel` reach the links through the block context.
- `core/query-pagination-next` and `core/query-pagination-previous` (`QueryPaginationNextRenderer`,
  `QueryPaginationPreviousRenderer`, `PaginationArrows`): `<a href="…" wrapper>label</a>` or nothing. The label is the
  saved `label`, escaped once (`""` and `"0"` count as none), else `Next Page` or `Previous Page`; with a context
  `showLabel` PHP reads as false the link's text is empty and the label goes into `aria-label`. An arrow (`→`/`←` or
  `»`/`«`) goes after the next label and before the previous one. With a truthy `query.inherit` the links follow the
  main query (none on a single post or without a main query): `get_pagenum_link` of `paged` plus or minus 1, the next
  one within the main query's page count or the context's `query.pages` when that is smaller and not 0, the previous
  one from `paged` 2 on with no upper check; their labels are written as `get_next_posts_link` writes them (an `&` that
  starts no short named reference becomes `&#038;`). Otherwise the page is read from the Query's page key, the
  block's own query runs (the next link only while `pages` is 0 or above the page), and the link goes to the page plus
  or minus 1 (past the largest integer the next page is a float, as PHP prints it) on the request's own address as it
  was received, slashed as WordPress's magic quotes leave it (`%5C%22` for a raw `"`), through `esc_url`: the next
  link when the query has pages and the page is not its last, the previous one from page 2 up to the last page or
  `pages`. With a truthy context `enhancedPagination` the link gets `data-wp-key="query-pagination-<next|previous>"`
  and the navigate, prefetch and watch directives (not processed, D33). A link inside a post-template item sees only
  `postId` and `postType`, as in WordPress: it pages the default query under the key `query-page`.
- `core/query-pagination-numbers` (`QueryPaginationNumbersRenderer`): `<div wrapper>` around `paginate_links`
  without previous and next links (lib-php-url), or nothing for fewer than two pages. The window is the prepared
  `midSize` as PHP's `(int)` reads it (below 0 counts as 2), cut to `max-query-items` pages on each side only when it
  would hold more than twice that many pages (D52); the page count is the
  query's, or the context's `query.pages` when that is neither 0 nor above it. With a truthy `query.inherit` the links
  are `paginate_links`' own for the request (`get_pagenum_link` addresses, the request's other arguments kept), its
  current page `paged`; nothing without a main query. Otherwise the block's own query runs at the page read from the
  page key, and the links are path-less query strings `?<key>=<n>` with the request's other arguments: off page 1 the
  empty argument `cst` is added, replaced by the request's `paged` (a REST request's own, in a REST render) when PHP's
  `(int)` reads it as other than 0. As in WordPress, the post data then becomes the block query's first post (a post
  content block after the numbers in the same template item shows that post's content). With a truthy context
  `enhancedPagination` every item gets `data-wp-key="index-<n>"` and each link the navigate directive (not processed,
  D33).
- `core/query-no-results` (`QueryNoResultsRenderer`): its inner blocks, as rendered, in `<div wrapper>` (with
  `has-link-color` when it has a link text colour) when the Query lists no post; nothing when they render only white
  space, or white space around a single `0`. With a truthy `query.inherit` the posts are the main query's (none without
  a main query, as in a REST render, so the content shows); otherwise the block's own query runs at the page read from
  the page key, and a page beyond the last that still gets the sticky posts WordPress adds there lists those, so the
  content stays hidden. The post data is left as it was.
- `core/query-total` (`QueryTotalRenderer`): `<div wrapper>` around `<n> result found` or `<n> results found`, or, for
  a `displayType` of exactly `range-display`, `Displaying <first> of <n>` or `Displaying <first> – <last> of <n>`
  (U+2013), with no thousands separator. With a truthy `query.inherit` the count is the main query's, the page `paged`
  (at least 1) and the size the `posts_per_page` option as `WP_Query` reads it (-1 for every post); without a main
  query nothing is found and the size is 0, as WordPress's query that never ran reads (`Displaying 0 – -1 of 0`).
  Otherwise the page is read as query-total reads it (`(int) ($_GET[key] ?? 1)`: `abc` and an empty value are 0), the
  block's own query runs at that page, and the count is its `found_posts` (0 beyond the last page, the sticky posts
  added there not counted); the size is the one the query runs with (capped, D51), or -1 for the option's -1. The
  first post shown is 0 when nothing is found, else `(page − 1) × size + 1`, the last the smaller of `first + size − 1`
  and the count, both worked out with PHP's integer arithmetic, which turns into floats printed as PHP prints them
  (`9.2233720368548E+19`) once a step leaves the integer range; the query's offset is not counted. The post data is
  left as it was.
- `core/query-title` (`QueryTitleRenderer`): `<tag wrapper>title</tag>`, nothing without a `type`, for `archive` off
  an archive, `search` off a search, and `post-type` without a registered post type (the context's `query.postType`
  when set, else the global post's type). On an archive the title is WordPress's archive title: `Category:`, `Tag:`,
  `Author:`, `Year:`, `Month:`, `Day:`, `Archives:` (a post type archive, its `name` label) or a taxonomy's own
  `singular_name` and a colon, then the title in a `<span>`, or the bare title when `showPrefix` is empty; a post
  format archive's plural (`Asides`, `Galleries`, …) and `Archives` (an hour, a week without a year) have no prefix.
  Category and tag names are texturized and their tags stripped, other names are printed as stored, and a term name
  that ends up `""` or `0` gives an empty title. Dates are the global post's (`Y`, `F Y`, `F j, Y`), so a title in a
  loop item shows the item's date; the author is that of the post the post data last set up (a loop item's, also
  after the loop, or the first post of a numbers block's query), else the queried user. On a
  search, also inside an archive and whatever the `type`, the title is `Search results for: “q”` with the
  attribute-escaped search, or `Search results` when `showSearchTerm` is empty; `post-type` writes the type's
  `singular_name`, as `Post Type: “name”` unless `showPrefix` is empty. Any other `type` writes the archive or search
  title, or an empty heading. The tag is `p` for a `level` PHP reads as 0, `h1` to `h6` for 1 to 6, else the default
  `h1` (D59); a legacy `textAlign` that is not empty adds `has-text-align-<textAlign>`.
- `core/term-template` (`TermTemplateRenderer`), inside the static `core/terms-query` that provides its `termQuery`:
  `<ul wrapper>` and one `<li class="wp-block-term term-<id> <taxonomy> taxonomy-<taxonomy>">` per term, holding the
  template's inner blocks rendered with the term's `termId` and `taxonomy` in their context; nothing without a
  `termQuery` or a term. The values are read as WordPress reads them: `perPage` is PHP's `absint`, and 0 or any "all"
  is capped (D51); `order` is ascending only for `asc` in any letter case; `orderBy` is a term query's `orderby` (an
  unknown name is the name, an empty one the id); `hideEmpty`, `showNested` and `inherit` are PHP truthiness. With
  `inherit` on a category, tag or taxonomy archive the queried term's children are listed (all its descendants with
  `showNested`; every term of a flat taxonomy). Otherwise the `taxonomy` (a registered name, a list or object of
  names, or every taxonomy for none) with, for a non-empty `include`, those ids in their order (PHP's `intval` then
  `absint`, D60), else the top level of a hierarchical taxonomy unless `showNested`. A hierarchical query hiding empty
  terms keeps an empty term whose descendant has posts; a stored parent loop ends the walk and lists each term once
  (taxonomy D28: WordPress runs out of memory). Terms are read as the viewer may read them (D61); the inner
  blocks are first rendered once with the template's context and that output dropped, as in WordPress.
- `core/term-name` (`TermNameRenderer`): `<tag wrapper>name</tag>` for the term of the template item, else the queried
  term of a category, tag or taxonomy archive; nothing without one. The name is printed as stored (a post format's is
  its label), inside `<a href="…">` to the term's archive with `isLink` (`?post_format=aside` for a format). The tag
  is `p` for the integer 0 (the default), `h1` to `h6`, else `p` (D59); a set `textAlign` adds
  `has-text-align-<textAlign>`, a link colour `has-link-color`.
- `core/term-count` (`TermCountRenderer`): `<div wrapper>` and the term's stored count of published posts in the
  brackets of `bracketType` (`none`, `square`, `curly`, `angle` written as `<n>`, else round).
- `core/term-description` (`TermDescriptionRenderer`): `<div wrapper>description</div>`: inside a template the stored
  description; otherwise, on a term archive, the stored description through the `term_description` filters
  (`RenderChains.termDescription`: `wptexturize`, `convert_chars`, `wpautop`, `shortcode_unautop`, and any
  `TermDescriptionFilter` bean of the application); nothing when that is empty as PHP reads it. Neither
  path escapes it: the save filters run kses for users without `unfiltered_html`.
- `core/latest-posts` (`LatestPostsRenderer`, `LatestPostsCategoriesFilter`): `<ul wrapper>` with one `<li>…</li>` and a
  line feed per post, an empty list when none is found. The posts are the site's published posts of type `post` only
  (never a private, draft or scheduled post, whoever views), sticky posts in their place, read as `WP_Query` reads the
  attributes: `postsToShow` (0 takes the `posts_per_page` option, -1 every post, otherwise PHP's integer, its absolute
  value, 1 for 0; capped at `quarkword.blocks.max-query-items`, D51; a value whose query WordPress's database refuses,
  such as `-1.5`, lists nothing), `categories` (the `id` of each object, PHP's `absint`, the categories' own posts;
  a saved text becomes one category first, as WordPress's `render_block_data` filter turns it; the first 10,000
  distinct ids, D60), `selectedAuthor` (PHP's text of the number, its digits and hyphens: none when that is empty or 0,
  else that author, or every other for a leading hyphen), `order` and `orderBy`. Each item is a loop item of the block's own query with the post as the
  global post: the featured image (`<div class="wp-block-latest-posts__featured-image align<x>">`, the thumbnail at
  `featuredImageSizeSlug` with `style="max-width:…px;max-height:…px;"` as PHP prints the numbers, linked with the title
  as its `aria-label`), the title link (`(no title)` when empty as PHP reads it), `by` and the stored display name, the
  `c` and `date_format` dates, and the excerpt at `excerptLength` words (its ` [&hellip;]` replaced by a read-more
  link when PHP's integer of the length is not above it) or the full content through the block content filters, held
  once per post along a render so a post reaching itself shows an empty content the second time. A post whose password
  the visitor has not given shows `This content is password protected.` After the list the post data is the global
  post the block found, as WordPress's `setup_postdata` leaves it. Authors, terms and shown featured images are read
  once per list.
- `core/archives` (`ArchivesRenderer`, `ArchiveLinks`): WordPress's `wp_get_archives` over the site's published posts
  of type `post` (never a private, draft or scheduled post, whoever views; password-protected posts count, listed
  without a prefix). `type` `monthly` (also when empty), `yearly`, `daily` and `weekly` list one line per group of the
  local post date, newest first, from `PostArchives`, with `&nbsp;(<posts>)` after the link for `showPostCounts`;
  `postbypost` (newest first) and `alpha` (by title, as the posts module orders titles) list every post, its title
  through the `the_title` filters with its tags stripped, or its id when the stored title is empty or `0`; another
  type lists nothing. A month's text is its English name and year, a day's the `date_format` date, a week's its first
  and last days in that format joined by `&#8211;`, the week starting on the `start_of_week` day on or before its
  oldest post's date (the option read as PHP reads it, fractions and values above 6 included; D63), linked to
  `<home>/?m=<year>&w=<week>`, and a week whose number is that of the line just written (the same number in the year
  before, as a shifted week start can give) is left out, as WordPress leaves it out; month, year and day links follow the permalink structure. Each line's text is
  texturized, not escaped (titles and the date format are stored through the save filters), and its address escaped:
  `\t<li><a href='…'>…</a>…</li>\n`, or for a dropdown `\t<option value='…'> … </option>\n`. A group is current
  (`aria-current="page"`, or `selected='selected'`) on an archive request whose `year`, `monthnum`, `day` or `w`
  query variables name it; a post when it is the global post (the loop item's inside a loop). A list with no line is
  `<div wrapper>No archives to show.</div>`. `displayAsDropdown` writes the `Archives` label (screen-reader text
  without `showLabel`), a select whose first option names the saved type (`Select Month`, `Year`, `Day`, `Week`,
  else `Select Post`), the lines, and WordPress's inline script with its arguments encoded as `wp_json_encode` with
  `JSON_HEX_TAG | JSON_UNESCAPED_SLASHES` encodes them; its id is the request's next `wp-block-archives-<n>`.
  Archives are not capped: each type reads its groups or its posts in one go, whatever the site holds, the posts
  without their bodies (`Posts.listed`), so a list's memory grows with what it prints.
- `core/categories` (`CategoriesRenderer`, `CategoryLists`): WordPress's `wp_list_categories` and
  `wp_dropdown_categories` over the terms of the `taxonomy` attribute (`category` by default), by name: empty terms
  hidden unless `showEmpty` (an empty term stays in a nested list while a term below it has posts), the top level only
  with `showOnlyTopLevel`, nested with `showHierarchy`. Counts (`showPostCounts`) are the stored counts of published
  posts, or, nested, each term's published posts and those of the listed terms below it, each post once; a private,
  draft or scheduled post counts for nobody, a password-protected one for everybody. A format's name is its label.
  A list is `<ul wrapper>` (classes `wp-block-categories-list wp-block-categories-taxonomy-<taxonomy>`) holding
  `\t<li class="cat-item cat-item-<id>">` lines with the name escaped for an attribute then texturized (a name left
  empty writes no opening line, as WordPress writes it), ` (<count>)` with a thousands separator, nested lists in
  `<ul class='children'>`, and on a category, tag or taxonomy archive of the same taxonomy `current-cat` (with
  `aria-current="page"` on its link), `current-cat-parent` and `current-cat-ancestor`; with no term,
  `<li class="cat-item-none">` and the taxonomy's `no_terms` label. Terms whose stored parents are missing from the
  list or form a loop come last, each once, without children, as WordPress's walker leaves them. `displayAsDropdown`
  writes the `label` attribute through `wp_kses_post` (the taxonomy's name label when it is empty or `0`;
  screen-reader text without `showLabel`), a select named by the taxonomy's query variable whose first option is
  `Select <singular name>` (texturized as the names are; selected when nothing else is listed, or when the query variable is `-1`), the terms by slug
  with the texturized stored name, `&nbsp;` indentation and `&nbsp;&nbsp;(<count>)`, the query variable's slug
  selected, then WordPress's script, its arguments encoded as for archives. Each categories block takes the request's
  next number (`wp-block-categories-<n>`), list or dropdown alike. Inside a Query whose context has
  `enhancedPagination`, every link of a list gets `data-wp-on--click="core/query::actions.navigate"`. A taxonomy that
  is not registered writes what WordPress writes through its warnings: an empty list, or a dropdown without label or
  name whose one option is empty and selected. Terms are read as the viewer may read them (D61). Categories are not
  capped; the walks keep their own stacks, and indentation stops growing after 100 levels (D64), so a list's time,
  memory and output grow with its terms, whatever their depth.
- `core/tag-cloud` (`TagCloudRenderer`): WordPress's `wp_tag_cloud` over the terms of the `taxonomy` attribute
  (`post_tag` by default): the `numberOfTags` most used (45 by default; the block type allows 1 to 100, read with
  PHP's integer cast, so `"1e1"` is 10 and `2.5` is 2), empty terms hidden (an empty category stays while a category
  below it has posts), then sorted by name in PHP's natural order ignoring the case of A to Z (`t2` before `t10`);
  where counts tie at the cut, the newest terms are kept (WordPress leaves that order to the database). Counts are the
  stored counts of published posts, whoever views; a format's name is its label. Each term is
  `<a href class="tag-cloud-link tag-link-<id> tag-link-position-<n>" style="font-size: <size><unit>;"
  aria-label="<name> (<count> items)">` with the name escaped (not texturized), `showTagCounts` adding
  `<span class="tag-link-count"> (<count>)</span>`, joined by line feeds in `<p wrapper>`. Sizes go from PHP's float
  of `smallestFontSize` to that of `largestFontSize` (one unit up from the smallest when the largest is below it) by
  the rounded hundredfold logarithm of each count plus one, written as PHP writes floats (`16.4`, `14.513368983957`,
  `INF`, `NAN`, `1.0E+20`); the unit is what follows the digits and dots of `smallestFontSize` when only ASCII
  letters or `%` follow (`em`, `EM`, `%`), else `pt`, and a unit longer than 100 letters counts as no
  `smallestFontSize` (D65). Without terms (none, an unknown taxonomy, one the viewer may not read, D61) the block
  writes nothing, and in a REST request `<p wrapper>There&#8217;s no content to show here yet.</p>`: the block
  renderer endpoint and REST answers' rendered content tell the renderers so through `RenderContext.servingRest()`.
- `core/calendar` (`CalendarRenderer`, `CalendarTable`): WordPress's `get_calendar` table over the site's published
  posts of type `post` (never a private, draft, pending or scheduled post, a page or another type, whoever views;
  password-protected posts count), in `<div wrapper>`. The month is the request's `monthnum` and `year` when both are
  set, else the week `w` of the query string with the year of `m`, else `m` (`2025`, `202501`, `20250105`), else the
  current month in the site's time zone; the block's `month` and `year` replace the request's `monthnum` and `year`
  only when both are set and the permalink structure holds `%year%` and `%monthnum%`. Values out of range behave as
  WordPress's arithmetic and MySQL make them behave: PHP's `mktime` lays the month out (month 13 is January of the next
  year, a two-digit year one of 1970 to 2069, the year 100 is 2000), the caption names the month only for `01` to `12`
  and writes the year as `date('Y')` does (`0999`, `-0001`, `10000`), and a month whose dates MySQL cannot read (a
  month `00` or above 12, a negative year or one of five digits or more) has no linked day and no neighbour. A
  negative `month` attribute is followed too: `mktime` lays out the months before January (`-3` is September of the
  year before), MySQL reads the text `2025--3-01` as March, so March's days are linked, to `/2025/-3/03/`, each
  labelled with the Unix epoch's date as WordPress labels it. Far years are drawn through the 400-year Gregorian cycle
  up to the end of PHP's `mktime` range; past it the values are not used (D66). The table is `<table id="wp-calendar"
  class="wp-calendar-table">` with its caption, a header of weekday initials from the `start_of_week` day (PHP's
  `(int)` of the option; a negative start names no weekday, one past PHP's integers starts on Sunday, D63), the days
  with `<td id="today">` for the current local day, each day with a published post linked to its day archive with
  `aria-label="Posts published on <date>"` (a day of a two-digit year links to that year as written, `?m=250105`), then
  `<nav aria-label="Previous and next months" class="wp-calendar-nav">` linking the nearest earlier and later months
  with a published post (`&laquo; Jul`, `Feb &raquo;`), with WordPress's tabs and line feeds. The text and background
  colours go to the table, not the wrapper: a preset as its classes, else `style.color.text` or `.background` through
  the style engine, its declaration in a `style` attribute right after `<table`, and `has-link-color` for a link colour;
  a custom value that would add a declaration counts as absent (D58). Without a published post the block writes
  nothing, or for a logged-in user `<div>The calendar block is hidden because there are no published posts.</div>`;
  whether there is one is read once per request (D57). The table is kept for the rest of the request by the month
  values it was made for, as WordPress keeps it in its object cache: a post saved, trashed, restored or deleted in the
  request, and an updated `start_of_week` or `gmt_offset`, forget it, and nothing else does (a new time zone or
  permalink structure leaves the table as it was, as in WordPress). A calendar reads at most four statements (whether
  there is a published post, the month's days in one grouped statement, and each neighbour), whatever the site holds. The REST block renderer, which has no main query, reads only
  its query string's `w`, as WordPress reads `$_GET['w']` there.

### The site and structure block renderers

- `core/site-title` (`SiteTitleRenderer`): `<tag wrapper>name</tag>` with the stored `blogname` printed through
  `esc_html`, which leaves the references the option's save filter wrote as they are, so a name is escaped once
  whether it was saved through the option writes or straight into the database; white space around it is kept. A
  name that PHP's `trim` leaves empty writes nothing and queues no style. With `isLink` (the default) the name is
  wrapped in `<a href="<home>" target="<linkTarget>" rel="home">`, the target `_self` when `linkTarget` is empty as
  PHP reads it, and `aria-current="page"` added when the request is not paged and shows the front page, or the blog
  home while the queried object is not the posts page (the rule the site logo and home link share). The tag is `p`
  for the integer 0, `h1` to `h6` for a level PHP reads as 1 to 6, else the default `h1` (D77); a legacy
  `textAlign` that is not empty adds `has-text-align-<textAlign>`, a link colour `has-link-color`.
- `core/site-tagline` (`SiteTaglineRenderer`): `<tag wrapper>tagline</tag>` with the stored `blogdescription` printed
  as stored, not escaped, as WordPress prints it: the option's save filter escapes what is saved through the option
  writes, and a value written straight into the database (an import from another tool, direct SQL) is printed with
  its markup. An empty tagline or `0` writes nothing. The tag is `p` for the integer 0 (the default), `h1` to `h6`,
  else `p` (D77); a legacy `textAlign` that is not empty adds `has-text-align-<textAlign>`.
- `core/site-logo` (`SiteLogoRenderer`): `<div wrapper><a href="<home>/" class="custom-logo-link" rel="home"><img
  ... /></a></div>`, the image the `custom_logo` theme mod names (see below), written by blocks-render's `CustomLogo`
  (`get_custom_logo`). It names an attachment when PHP reads it
  as true and it is a number or a numeric text whose `(int)` is above 0 (`" 7"`, `"7.9"` and `"7e0"` name attachment 7;
  `"7abc"`, `"-7"`, `true` and a list name none). Nothing is written, and no style queued, when it names nothing or
  names an attachment of the site that is not an image with a file (a PDF, a page, a deleted attachment). The image
  is WordPress's `wp_get_attachment_image` at `full` with the class `custom-logo`, the loading attributes of an image
  that is not lazy-loaded (it takes the request's one high-priority slot when it is large enough, and is not counted
  among the content's media), and the srcset and sizes of the written dimensions. Its `alt` is the attachment's own
  text, or the site name as WordPress shows it (texturized and escaped) when that text is empty or `0`. A `width`
  that is not empty as PHP reads it rescales the image (the height is PHP's `(int)` of the width divided by the
  file's ratio) and drops the `is-default-size` class. The link carries `aria-current="page"` under the site title's
  rule; `isLink` false leaves the image alone (except when the image holds a line feed, from a site name or
  alternative text with one: WordPress's removal pattern stops at the line feed, so the link stays, without the new-tab
  attributes), and a `linkTarget` of `_blank` adds
  `aria-label="(Home link, opens in a new tab)" target="_blank"`. A theme whose `custom-logo` support declares
  `unlink-homepage-logo` true as PHP reads it gets `<span class="custom-logo-link">` and an empty `alt` on the unpaged
  front page. The logo is the `custom_logo` theme mod as WordPress reads it: the `site_logo` option whenever that option
  exists, whatever it holds, else the mod stored for the active theme; either is read as an attachment id.
- `core/loginout` (`LoginoutRenderer`): `<div wrapper><a href="...">Log in</a></div>` for a visitor and the same with
  `Log out` for a logged-in user, the wrapper's extra class `logged-out` or `logged-in`. The link returns to the
  current URL, which WordPress builds from the request: `https://` on a secure request, else `http://`, then the host
  the request named (not the site's address) and the request's path and query as received, both slashed as WordPress
  slashes the server values (`"` gives `%5C%22`). A visitor's link is `wp-login.php?redirect_to=<url-encoded URL>`
  and a user's `wp-login.php?action=logout&redirect_to=...` without WordPress's `_wpnonce` (D73); both go through
  `esc_url`, so `&` is written `&#038;`. `redirectToCurrent` that is empty as PHP reads it (`false`, `0`, `"0"`)
  leaves the current URL out. `displayLoginAsForm` that is not empty as PHP reads it (`"false"` is not) adds the class
  `has-login-form` for a visitor and renders the log-in link where WordPress prints its password form (D73). The
  attribute schema keeps only `true`, `false`, `0`, `1` and the texts `true`, `false`, `0` and `1` in any case;
  anything else gives the default. Who is logged in is the request's QuarkWord identity: on the front end, a preview
  session. `wp-login.php` itself is served by the public-page security slice; until then the links answer 404.
- `core/block` (`SyncedPatternRenderer`): the blocks of the synced pattern (a `wp_block` post) its `ref` names,
  in place of the block, with no wrapper (the comment's own attributes, such as `className`, write nothing). A `ref`
  PHP calls empty writes nothing; otherwise it is read as WordPress's `get_post` reads a saved id: a number or a
  numeric text by its integer part (`"7.9"`, `" 7"`, `7.9` and `"7e0"` name post 7), and nothing else. A missing
  post, one the viewer may not read, a post of another type, and a synced pattern that is not published or has a
  password write nothing, whoever views (an administrator who may read a private one included). The block is guarded
  for the request by the post id its `ref` names (`7`, `"7"`, `" 7"`, `"07"`, `"7.0"` and `7.9` are one key; WordPress
  keys the `ref` as a PHP array key, so there a synced pattern holding its own id spelled another way renders once
  more per spelling, blocks-render D11): a synced pattern holding itself, or a ring of them, shows each once, and the
  guarded copy writes nothing (WordPress prints a "block rendering halted" message there only on a debug install that
  displays errors). Past the request's render budget (blocks-render D11) the pattern's blocks render as nothing. The stored content gets its
  `[embed]` shortcodes (and no other shortcode), then `autoembed`, then the block-hooks pass for the post; its parsed
  blocks then replace the block's inner blocks and render, not dynamic, with the context available to the block
  (`pattern/overrides` from its `content`, which `core/pattern-overrides` reads, "Block binding sources"). No
  `wpautop`, texturize or other content filter runs: a post's content chain does that around the block.
- `core/pattern` (`PatternRenderer`): the blocks of the pattern of the `BlockPatternRegistry` its `slug` names
  (exactly), in place of the block, with no wrapper; a slug PHP calls empty, or one naming no registered pattern,
  writes nothing. The registry holds the core patterns (with the core data, "Core patterns and pattern categories"),
  the active theme's patterns (with the theme module) and the application's.
  The block is guarded by its slug for the request; the guarded copy writes nothing, where a debug install of
  WordPress that displays errors prints a "block rendering halted" message. The registered markup gets the
  block-hooks pass the pattern registry runs once (a core or theme pattern when its source makes its markup, an
  application bean's pattern here), is rendered with `do_blocks`, and the rendered markup then gets
  `autoembed`; no shortcode or other content filter runs.
- `core/template-part` (`TemplatePartRenderer`): `<tag wrapper>content</tag>` for the template part its `slug`
  names. The `slug` must be a text, and the `theme` the active stylesheet exactly, or the stylesheet the active theme
  declares itself compatible with (`compatibleWith`), which counts as the active stylesheet (an absent theme, or one
  that is no text, is the active stylesheet; `""` or any other text writes nothing). The part is the newest published
  `wp_template_part` (the one stored first among equal dates) whose `wp_theme` term is named exactly as the active
  stylesheet or the stylesheet it is compatible with (by name, whatever the term's slug), read through the taxonomy
  module's `ThemeTermPosts`, and whose stored slug is exactly the given one sanitized as a query slug (`../header`,
  `HEADER` and `" header "` find `header`), with its content after the block-hooks pass for the part and the name of
  its first area term; else the active theme's file part from `TemplatePartFiles` (asked for the stylesheet, only for
  a slug that is not empty and passes WordPress's `validate_file`), which the theme module provides (without it, no
  file part is found: D76). A draft, pending, private or trashed part is never used, whoever views; no part writes
  nothing. Theme names and stored slugs are compared exactly on both databases; WordPress compares them under its
  MySQL collation, which ignores case and accents, so a part under a term named `QWHybrid` or `qwhýbrid`, or one
  whose stored slug is `HEADER`, is `qwhybrid`'s `header` part there and no part here (a longer name such as
  `qwhybridé` is none in either). This is an open gap of the collation, not a chosen difference. The block is
  guarded for the request by `theme//slug` with the slug as written, only while the part's blocks render: a part
  holding itself, or a ring of parts, shows each once, and the guarded copy writes nothing (a debug install of
  WordPress that displays errors prints a message there); past the request's render budget (blocks-render D11) the
  block writes nothing. The content gets WordPress's block content filters (`shortcode_unautop`,
  `do_shortcode`, `do_blocks`, `wptexturize`, `convert_smilies`, the content tags in the `template_part_<area>`
  context, `autoembed`; no `wpautop`), and every `]]>` becomes `]]&gt;`. The area is the part's `header`, `footer` or
  `navigation-overlay`, anything else `uncategorized`; a header part's media are in the viewport wherever it renders.
  The tag is the `tagName` when PHP does not call it empty and WordPress's `tag_escape` leaves it unchanged
  (`section`, `my-tag:x_1`; not `H2` or `h<1`), else `header`, `footer` or `div` for the area. Security note: the tag
  name is mirrored as WordPress mirrors it, so a saved `tagName` of `script` writes a `<script>` element around the
  part. Only a user who may edit the site's templates (`edit_theme_options`) saves the block in a template or a
  part; a site that lets others save template-part blocks in posts should keep in mind that WordPress does the same.
- `core/navigation-link` (`NavigationLinkRenderer`): `<li wrapper><a class="wp-block-navigation-item__content"
  href="…">label</a></li>`, the wrapper's classes `wp-block-navigation-item`, then `has-child` and `current-menu-item`.
  A link to a post type (`kind` exactly `post-type`, or `type` exactly `post` or `page`) with a numeric `id` writes
  nothing unless that id names a published post, whoever views: a draft, pending, scheduled, private or trashed post,
  a missing one and another site's are hidden, even from an administrator who may read them. The id is read as
  WordPress's `get_post` reads it, so `0` names the page's global post (the link shows on any page whose global post
  is published). An empty `label` (`""`, `"0"`) writes nothing, its inner blocks included. The inner blocks are
  rendered once (D78); when their output is not empty once trimmed the link gets `has-child`, the chevron when the
  navigation's `showSubmenuIcon` is set, and the output in `<ul class="wp-block-navigation__submenu-container">`.
  The link is current (`current-menu-item`, `aria-current="page"`) when its `id`, read as PHP's `(int)`, is the
  queried post's, term's or author's id and the queried object has a property named by `kind` (with `-` as `_`,
  `post_type` when empty) that is not empty: a post's fields, meta and `ancestors`, `post_category` and
  `tags_input`; a term's fields (not its meta); a user's fields and their back-compat names (`user_description`,
  `user_level`), role, capabilities and level on the site (also under WordPress's per-site keys `wp_capabilities` and
  `wp_user_level`, computed from the membership) and meta, with WordPress's default user meta (`nickname`,
  `rich_editing`, …) as its defaults. Another site's `capabilities` and `user_level` keys are never current (D79), and
  `user_url`, `user_firstname` and `user_lastname` read as empty (see Limits). On a post type archive, a link whose `url` is exactly the type's
  archive link is current. The `href` is written when `url` is set, after WordPress's `maybe_urldecode` (the whole
  URL is `rawurldecode`d once when a query value is still encoded after parsing) and `esc_url`, so `javascript:`,
  `data:` and `vbscript:` give `href=""` (a bound `url` is the `url` here, so a bound value `esc_url` empties, such as
  a date text, gives `href=""` too); `target="_blank"` only for an `opensInNewTab` of exactly `true`, with no
  `rel` added; `rel` and `title` attribute-escaped when set, the legacy `nofollow` as `rel="nofollow"`; the label and
  a non-empty `description` through `wp_kses_post`. Security note: a link's URL is checked only by `esc_url`, as in
  WordPress, so an editor's link may lead anywhere a plain `<a href>` may.
- `core/navigation-submenu` (`NavigationSubmenuRenderer`): `<li wrapper>` holding the item, then the submenu in
  `<ul wrapper>`. It hides as a navigation link does (a post type's `id` naming no published post, read as `get_post`
  reads it; an empty `label`), renders its inner blocks once (D78) and is current by the same rule. When the
  submenu's HTML holds the text `current-menu-item` anywhere but at its very start, `current-menu-ancestor` is added
  last, once, to every element of the item before its list whose classes include `wp-block-navigation-item`: the
  `<li>`, and any such element a label or description keeps through `wp_kses_post`. The
  mode comes from the navigation's context: a set `openSubmenusOnClick` (click when PHP calls it not empty, else
  hover), else `submenuVisibility` compared exactly, else hover. In click mode the item is a toggle `<button>` with the
  label and description and no URL, and the chevron follows when there is a submenu. Otherwise it is a link (`href`
  only for a `url` PHP calls not empty, through `esc_url` without `maybe_urldecode`, then the link's `aria-current`,
  `target`, `rel` and `title`), followed by a toggle button with the chevron when there is a submenu and
  `showSubmenuIcon` is set. Both toggles are labelled `"<label> submenu"`, the label after `wp_kses_post` and
  `wp_strip_all_tags`. The item's extra classes are `wp-block-navigation-item`, then `has-child`, `open-on-click`,
  `open-on-hover-click` (hover with the icon), `open-always` and `current-menu-item`. The list has the block's support
  attributes and colours, plus the colours of its attributes with the navigation's overlay colours in place of the
  block's own (each overlay key the context has, even as null). Writing a submenu switches the colour support on for
  the rest of the request, as WordPress does to the block type: later submenus write their colours on the item too
  (D78 describes how the discarded render reaches the first one). Security note: a custom overlay colour or a saved
  custom colour holding `;` adds its declarations to the inline style when the style sanitiser keeps them, as in
  WordPress (see blocks-render).
- `core/page-list` (`PageListRenderer`): the site's published pages as nested lists, `<ul wrapper>` around
  `<li class="wp-block-pages-list__item…">` items, each holding its children in
  `<ul class="wp-block-navigation__submenu-container">`. The pages are read once per block, without their bodies, by
  `menu_order` then title; a page under an unpublished, missing or looping parent is dropped with its subtree, and
  only published pages show, to every viewer. There is no cap on the number of pages or the depth, as in WordPress:
  the list is built and written without recursion, in time and memory linear in the pages. The inner
  `core/page-list-item` blocks are never rendered. A `parentPageID` other than the integer 0 lists that page's
  children only, looked up as a PHP array key (`7`, `7.0` and `"7"` name page 7; `"07"`, `" 7"`, `"0"` and `0.0` name
  none). An item is `current-menu-item` (with `aria-current="page"` on its link) when its id is the queried object's
  id, whatever its kind, its listed parents are then `current-menu-ancestor`, and the `page_on_front` page is
  `menu-item-home`. Titles go through `wp_kses_post` (an empty or `"0"` title is `(no title)`). In a navigation
  (the context has `showSubmenuIcon`) the items get `wp-block-navigation-item` and the mode's class, a page with
  children gets the hover toggle when `showSubmenuIcon` is set, and in click mode it is a toggle button followed by
  the chevron; toggles are labelled with the raw title stripped of its tags. Nested items (below the first level, or
  anywhere inside a submenu, where the list has no wrapper) carry the navigation's overlay colours, a custom one in an
  attribute-escaped `style`; the wrapper carries its text and background colours (named ones in kebab case).
- `core/home-link` (`HomeLinkRenderer`): `<li wrapper><a class="wp-block-home-link__content
  wp-block-navigation-item__content" href="…" rel="home" …>label</a></li>` linking to the home address without a
  trailing slash; the label through `wp_kses_post` or `Home` when PHP calls it empty, a description PHP calls not
  empty in its span; `target="_blank"` for an `opensInNewTab` of exactly `true`. It is current (`current-menu-item`,
  `aria-current="page"`) on the front page and on the blog home that is not the posts page, on any of their pages.
  The wrapper takes the navigation's `textColor` and `backgroundColor` as given, else its `style.color` custom
  colours inline.
- `core/navigation-overlay-close` (`NavigationOverlayCloseRenderer`): `<button wrapper type="button">` with the close
  icon unless `displayMode` is exactly `text`, the `text` (through `wp_kses_post`, `Close` when PHP calls it empty)
  when the mode is `text` or `both`, and `aria-label="Close"` when no text shows.
- `core/navigation` (`NavigationRenderer`): `<nav wrapper>` around its blocks, with the responsive container around
  them when the navigation is responsive. The blocks come from:
  - a menu (a `wp_navigation` post) its `ref` names; a legacy `navigationMenuId`, when present (even as null), takes
    the place of `ref`. The value is read as WordPress's `get_post` reads it: a number or numeric text by its `(int)`,
    and one PHP calls empty (`0`, `"0"`, `""`, false, null) names the page's global post. The post's type and status
    are read as stored, whoever views. A value naming no post gives the navigation with no blocks (no fallback); a
    menu that is not published (draft, pending, scheduled, private or trashed, even for an administrator who may read
    it) gives the fallback; a published post of another type, the global post included, writes nothing (D70). A
    published menu's free text between blocks is dropped, after the block-hooks pass for the menu; a protected menu
    is read as any other, as in WordPress;
  - else the block's own inner blocks;
  - else the fallback: the newest published menu (by date, then by id), whose blocks are read as a menu's, or, when it
    holds no block or there is none, a page list (with the block hooks of the menu WordPress would create). A page
    view writes nothing (D69): the posts module's `NavigationFallbacks` creates that "Navigation" menu, for the REST
    route `/wp-block-editor/v1/navigation-fallback` (a user who may create menus, as the editor asks when it opens a
    navigation without one) and at the end of an import.

  A navigation whose blocks come from a post (its menu, or the fallback's menu or page list) writes nothing past the
  request's render budget (blocks-render D11).

  A navigation whose blocks hold a `core/navigation` at any depth writes nothing (WordPress's only nesting guard): a
  menu naming itself, or a navigation inside another's own blocks. For its own inner blocks a navigation held by a
  synced pattern among them counts too, as WordPress's first render of those blocks puts each published synced
  pattern's blocks in place of the `core/block`'s saved inner blocks: a navigation among the saved inner blocks of a
  block that expands no longer counts, and a synced pattern under a post template, a comment template or a comments
  block is not expanded (WordPress renders those from copies). Patterns and template parts are not expanded. A
  navigation in a synced pattern in a menu is stopped by the synced pattern's own guard. The posts a menu's
  post-type links and submenus name are read in one go before the blocks render, so a menu's reads do not grow with
  its links. Its own inner blocks render once (D78) with the context the pipeline gives them; a menu's blocks and the
  fallback's render with the navigation's attributes as their only context (legacy `rgbTextColor` and
  `rgbBackgroundColor`, when set, standing for the custom colours unless a named colour is set), so a post block in a
  menu sees no post, as in WordPress. Each output of a `core/site-title`, `core/site-logo` or `core/social-links` that
  is not empty is wrapped in `<li class="wp-block-navigation-item">`, and outputs holding an `<li>` tag anywhere are
  grouped in `<ul wrapper>` lists with the class `wp-block-navigation__container` first: an output without one (a
  paragraph, an item that writes nothing) closes the list.

  The `<nav>` and each list get the navigation's own classes and style, so an anchor gives two elements one `id`, as
  in WordPress. The classes are its colours (a named `textColor` or `backgroundColor` that is set, even as `""`,
  writes `has-text-color has-<name>-color` or `has-background has-<name>-background-color` and wins; else a custom one
  writes the plain class and an inline `color: <value>;` or `background-color: <value>;`), its named font size
  (`has-<fontSize>-font-size`, else a present `customFontSize` writes `font-size: <value>px;` as PHP writes the value
  as text, a list as `Array`), `is-responsive`, the layout's `items-justified-<left|right|center|space-between>`,
  `is-vertical` and `no-wrap`, and `has-text-decoration-<value>` (none for a list or an object, D81); the style is
  the saved `styles` value, then the colours, then the font size. Values are written as saved and
  attribute-escaped. The name is the `ariaLabel` when PHP does not call it empty, else the stored title of the
  published post the saved `ref` (never `navigationMenuId`) names, else empty; it is counted per request, the empty
  name included, so later uses of a name get ` 2`, ` 3`: two unnamed navigations are named `""` and `" 2"`. A
  navigation that writes nothing for a post of another type (D70) still counts its name, unless that post's blocks
  hold a navigation; one stopped by the nesting guard counts nothing. The name is the `<nav>`'s `aria-label`
  when not empty.

  A navigation is responsive when its `overlayMenu` is other than `never` (the default is `mobile`) or a legacy
  `isResponsive` is set to a value PHP calls true. It then writes WordPress's directives on the `<nav>` (unprocessed
  until server-side directive processing lands, D33) and writes
  the responsive container byte for byte as WordPress writes it, white space included: the open button (the menu icon
  for `icon: menu`, the default icon, or the text "Menu" without the labels when `hasIcon` is false;
  `always-shown` and the container's `hidden-by-default` for `overlayMenu: always`), the container `modal-N` (its id
  taken from the request's `wp_unique_id` counter after the blocks have rendered), its overlay colours (built as the
  navigation's own, the custom ones through `safecss_filter_attr`), the dialog, the close button and the content.
  Its `overlay` attribute (`slug`, or `theme//slug` of the active theme or of the stylesheet it declares itself
  compatible with, compared exactly; a value PHP calls empty, such
  as `"0"`, names none) names a template part
  found as template-part finds it (a published database part, else the theme's file part); its content goes through
  `shortcode_unautop` and `do_shortcode`, its blocks with a name render with the navigation's attributes as their
  context, every navigation among them, at any depth, as a non-responsive `<div>` whose name is not counted. When that
  output is not empty as PHP reads it, it is written in the container's content after the blocks, the container gets
  `disable-default-overlay` in place of the overlay colours, every `<img>` in it gets `fetchpriority="low"`, and every
  `button.wp-block-navigation-overlay-close` gets `data-wp-on--click`, which drops the default close button. An
  overlay part that reaches itself through a navigation its legacy `isResponsive` keeps responsive stops at the
  request's render depth (blocks-render D11), where WordPress runs out of memory. Security
  note: a custom colour or overlay colour holding `;` adds its declarations to the inline style when the style
  sanitiser keeps them, as in WordPress (see blocks-render); markup in a value is attribute-escaped.

  A navigation has submenus when one of its top-level blocks is a `core/navigation-submenu` (with or without
  children) or a `core/page-list` while a published page sits under a published parent (as the page list arranges
  them: a page under an unpublished or missing parent does not count); a submenu in a group or a synced pattern does
  not count. Once a navigation of the request has had submenus, every later one counts as having them (a flag kept
  per request; the pages are read only while it is unset). A menu's or the fallback's submenus are read before its
  blocks render, the block's own blocks' after they have rendered (WordPress has rendered them once by then, D78), so
  a navigation with submenus among them, in a template part for example, counts; a navigation that writes nothing
  for a post of another type (D70) reads that post's submenus too, and one stopped by the nesting guard reads none.
  A navigation is interactive when it is responsive, or when it has submenus and opens them on click (a set legacy
  `openSubmenusOnClick` decides, as for the submenus) or shows the submenu icon (`showSubmenuIcon` not empty as PHP
  reads it). An interactive navigation queues `@wordpress/block-library/navigation/view` (a menu's or the
  fallback's before its blocks render, the block's own blocks' after them); with submenus, its lists get
  WordPress's submenu directives (unprocessed, D33) in one forward walk with a single cursor, no recursion: each
  `<li>` whose class holds `has-child`, in document order, gets the item directives (the pointer pair when the
  submenus open on hover), then the next `button.wp-block-navigation-submenu__toggle` after it gets the toggle's and
  the next `ul.wp-block-navigation__submenu-container` after that the list's, wherever they are. So an item without a
  toggle sends the cursor past later items to a later toggle or to the end, and those items are left as they are, as
  in WordPress; custom HTML among the blocks is walked the same way. A page list's items with children are walked as
  submenus are.

  Two filters of WordPress's run around every navigation, its own blocks' included:
  - Before it renders (`NavigationTypographyFilter`, third of the block data filters at priority 10): in
    `style.typography`, a `fontStyle`, `fontWeight`, `textDecoration` or `textTransform` that is text starting with
    its own preset prefix (`var:preset|font-style|` and so on, compared exactly) loses the prefix, and a text decoration
    that is then `strikethrough` becomes `line-through`. Other values (numbers, booleans, other prefixes, other keys)
    are left as saved. A non-empty list or object in one of the four keys stops WordPress's page there; it is left as
    saved here and the supports leave it out (D81).
  - After every block support (`NavigationContainerFilter`, priority 11): for each viewport breakpoint (`@mobile`,
    then `@tablet`) whose saved style has a `layout` that is a non-empty object or list, the saved `layout` merged
    with that one (the breakpoint's keys win) gives `--navigation-layout-justification-setting`, `-direction`,
    `-wrap`, `-justify` and `-align`, stored in the `block-supports` styles under
    `.wp-block-navigation.C,.wp-block-navigation.wp-block-navigation__container.C` in the breakpoint's media query.
    Each value is compared exactly: `justifyContent` `left`, `right`, `center` or `space-between` (anything else as
    `left`), `orientation` `vertical` (anything else a row) and `flexWrap` `nowrap`. `C` is `wp-block-navigation-<n>`,
    taken from the request's `wp_unique_id` sequence (the one `modal-<n>` uses) at the first such breakpoint, and is
    added to the `<nav>`. Then every later element whose class holds `wp-block-navigation__container` gets `C` and the
    navigation's states class (the first `wp-states-<8 lowercase hex digits>` in the `<nav>`'s class, as a whole word;
    not added where the element holds one already), up to the first element of a navigation that is not a container,
    where the walk stops. A navigation that writes nothing takes no id; one with neither class is left as written.

- `core/search` (`SearchRenderer`, with `SearchStyles`): WordPress's search form,
  `<form role="search" method="get" action="<home>/" …>`, or `<search …><form method="get" action="<home>/">` when
  `tagName` is `search`, or is empty while the theme declares the `html5` kind `search-element` (no other name counts).
  - The input's id, `wp-block-search__input-<n>`, comes from the request's `wp_unique_id` sequence (the one
    navigation's `modal-<n>` uses), taken first. The label's `for` names it.
  - A missing `label` or `buttonText` is "Search". The label is `label` through `wp_kses_post`, or "Search" when PHP
    calls it empty. It is a screen-reader text unless `showLabel` is set and the label is not empty.
  - The input's value is the main query's search as the query left it (unslashed, without line breaks); its
    placeholder is `placeholder`. Both are attribute-escaped as the tag processor escapes them (`'` as `&apos;`).
  - Each `query` entry (an object's keys, or a list's indexes) adds a hidden input, key and value attribute-escaped,
    scalars as PHP writes them.
  - The button, left out for `no-button`, holds `buttonText` through `wp_kses_post` (nothing when PHP calls it
    empty), or WordPress's search icon for `buttonUseIcon`. Its `aria-label` is `buttonText` without its tags.
  - `button-only` queues `@wordpress/block-library/search/view` and writes WordPress's directives and context on the
    form, `aria-hidden` and `tabindex="-1"` on the input, and `type="button"`, "Expand search field",
    `aria-expanded="false"` and WordPress's `aria-controls` (`wp-block-search__input-wp-block-search__input-<n>`) on
    the button. They are not processed on the server (D33).
  - The form's classes name the position (`wp-block-search__button-inside`, `-outside`, `wp-block-search__no-button`,
    or `wp-block-search__button-only` with `wp-block-search__searchfield-hidden`; an unknown position none) and, for a
    position other than `no-button` that PHP does not call empty, `wp-block-search__icon-button` or `-text-button`.
    They come before the wrapper's own classes.
  - The colour, typography and border supports skip the wrapper, so the renderer writes them on the inner elements.
    - Colours (named colours as saved, custom ones inline) go on the button, or on the input without one.
    - Font size and family classes and the typography styles go on the label (classes only when it shows), the
      input and the button. The font size goes through fluid typography.
    - The text decoration goes on the button, and on the label unless `showLabel` is exactly `false`.
    - Borders (whole and per side, a side's colour preset as its variable) go on the input and the button, or on the
      inside wrapper with the button inside.
    - The radius (a number or a numeric text gets `px`, a preset its variable) goes on the input and the button; with
      the button inside, the wrapper also gets each radius 4px larger in a `calc()`, when PHP reads it as a non-zero
      integer (a corner holding a radius preset variable counts, whether saved so or converted from a preset).
      Corner names are attribute-escaped, as the values are.
    - The width (`width` cut to an integer, then `widthUnit`) goes on the inside wrapper.
    - Each element's declarations pass through `safecss_filter_attr`.
  - Security note: a saved colour, border, width unit or typography value holding `;` adds its declarations to the
    element's style where the style sanitiser keeps them, as in WordPress (see "Security notes"). Markup in any value
    is escaped.
  - A border side's colour saved as a non-empty list or object, and with the button inside a radius corner saved
    as an empty list or object, are left out (D82).

- `core/social-link` (`SocialLinkRenderer`, with `AntiSpamBot`): WordPress's social link,
  `<li …><a href="<url>" class="wp-block-social-link-anchor"><icon><span class="wp-block-social-link-label">…</span></a></li>`,
  or nothing for a `url` PHP calls empty (`""`, `"0"`, or a value the schema drops).
  - An address `is_email` accepts becomes a `mailto:` link, as WordPress's `antispambot` writes it: each character as
    it is or as a decimal character reference, drawn at random from a generator of the request's own, and the `@`
    always as a reference. A local part ending in one line feed counts, as in WordPress (lib-wp-kses's own check
    refuses it). Then the url gets `https://` in front when `parse_url` reads no scheme in it (so `localhost:80` and
    `/path` get one) and it does not start with `//` or `#`. As in WordPress, that check also runs on the `mailto:`
    link: an address starting with one to five digits and a `/`, both drawn as they are, is read as the host `mailto`
    with a port, so the link becomes `https://mailto:1/…`. The url then goes through `esc_url`, which drops a line
    feed, `{`, `}`, `` ` `` or `^` of the address that was drawn as it is, as in WordPress.
  - The icon and the name are the service's in the services table of the WordPress core data, keyed exactly; a service
    the table does not know gets the share icon and its name ("Share Icon"). A missing `service` is `Icon`. WordPress
    lets a plugin change the table through a filter; QuarkWord has no such extension point yet.
  - The text is `label` with PHP's `trim`, or the name when that leaves it empty or `0`, HTML-escaped. It is a
    screen-reader text unless the context's `showLabels` is set (as PHP reads it).
  - The wrapper's classes are `wp-social-link wp-social-link-<service>` (the service as saved, attribute-escaped),
    then `has-<iconColor>-color` and `has-<iconBackgroundColor>-background-color` for the context's names as given
    (an empty one too); its style is the context's `iconColorValue` and `iconBackgroundColorValue` as `color` and
    `background-color`, through the wrapper's style sanitiser.
  - With the context's `openInNewTab`, the link gets `rel` (the saved `rel` and `noopener nofollow`, trimmed) and
    `target="_blank"`, before its `href`; otherwise a saved `rel` that is not empty is set, trimmed.

- `core/playlist` (`PlaylistRenderer`) and `core/playlist-track` (`PlaylistTrackRenderer`): WordPress's playlist
  block, from its saved markup and its tracks' own attributes (no attachment is read, so it needs no media).
  - A track whose `id` PHP calls empty (missing, `0`, `"0"`, `0.0`, or a value the schema drops) writes nothing.
    Otherwise it writes `<li …><button …>` with the image (when `image` is set and the context's `showImages` is
    missing or true as PHP reads it), the title ("Unknown title" when empty), the artist and the length ("Duration:"
    for screen readers) when set, each escaped, and a screen-reader "Play". The context's `showArtists` changes
    nothing in the markup, as in WordPress.
  - The playlist first takes its id `playlist-N` from the request's `wp_unique_id` counter (shared with the navigation
    modals and the search inputs), even when it then writes nothing. Its tracks are its own `core/playlist-track`
    blocks with an id, numbered `track-0`, `track-1`, … in order. Without one it writes nothing and queues nothing.
  - Otherwise it queues `@wordpress/block-library/playlist/view` and adds each track to the interactivity state
    `core/playlist` under `playlists.<id>.tracks`: the source and the image through `esc_url`, the texts without tags,
    and an aria label that names the artist and the album only when both are set.
  - It puts WordPress's waveform player element right after the first `<figure` text of its markup up to the next `>`,
    wherever that text stands (as WordPress's regular expression finds it, so inside an attribute or a comment too),
    with the waveform colours and gradients that are set as `data-waveform-player-*` attributes. A back-reference in
    those values is read as `preg_replace` reads it: one to a group the pattern does not have writes nothing, and a
    backslash before a backslash or a dollar is dropped; one to the whole match writes the figure tag escaped, and a
    value whose references would pass the larger of 16 MiB and 64 × the markup is left out, with a warning (D83).
  - The first `figure` element gets `data-wp-interactive="core/playlist"` and a `data-wp-context` with the id, the
    tracks, `waveformStyle`, `showPlayButtonArtwork` and the labels. After it, the first elements of class
    `wp-block-playlist-track__button`, one per track, get the track's context in order. The directives are not
    processed on the server yet (D33).
- **The comment blocks, latest comments and rss.** QuarkWord stores no comments and fetches no feeds yet (the comments
  module comes after 1.0), so every post counts as closed to comments with none (D71), and these blocks write what
  WordPress writes for such a site:
  - `core/comments` (with or without `legacy`), `comments-title`, `comment-template`, the comment's own blocks
    (`comment-author-name`, `comment-content`, `comment-date`, `comment-edit-link`, `comment-reply-link`),
    `comments-pagination-previous`, `-next` and `-numbers`, `post-comments-form` and `post-comments-link` write
    nothing, whatever their attributes and saved markup. `core/comments` and `comment-template` never render their
    inner blocks, as WordPress's types say; the others render them first, so those take their ids, and what they
    queued is taken back with the empty output. The previous-page link would link back from a comment page after the
    first, which the front end answers with 404 (front D3), so no page it renders shows one.
  - `core/post-comments`, the hidden legacy block, is not registered (D2) and writes nothing either.
  - `comments-pagination` writes `<nav … aria-label="Comments pagination">` around its content when that content is
    not empty (after PHP's `trim`, nothing or `0`) and the global post's password is not required; its links write
    nothing, so only other saved content shows, as in WordPress.
  - `post-comments-count` writes `<div …>0</div>` when the block context sets `postId`, with
    `has-text-align-<textAlign>` (PHP's string of the saved value), and nothing without it.
  - `latest-comments` writes `<div …>No comments to show.</div>` with `has-avatars`, `has-dates`, `has-excerpts`
    (unless the comment text is `none`, from `displayContent` or the older `displayExcerpt`, which decides when set)
    and `no-comments`.
  - `rss` writes nothing (D72), except for a `feedURL` that is the site's own `home_url()` or `site_url()` once its
    trailing slashes and backslashes are dropped: there it writes WordPress's notice that a feed of the site's own
    homepage is not supported, as WordPress does without any fetch.

## Limits

- QuarkWord stores no user website or first and last names (rest-wp-v2 D9). A navigation link whose `kind` names
  `user_url`, `user_firstname`, `user_lastname`, `first_name` or `last_name` is therefore never current on an author
  archive, as in WordPress for a user without them; once profiles store a website, `user_url` must follow it.
- A `core/post-meta` key given as `true` or as a float is read by WordPress as the integer key PHP makes of it
  (`true` as 1, a float truncated: `2.5` as 2), both in its merged registrations and for the stored value; QuarkWord
  gives no value for it, so it prints less than WordPress, never more.

## Configuration

`quarkword.core-blocks.*` holds the core blocks' settings; there are none yet. The block queries' item limit is the
blocks module's, and the oEmbed limit blocks-render's:

| Key | Default | Meaning |
|---|---|---|
| `quarkword.blocks.max-query-items` | `100` | The most items a block query may ask for (posts per page, posts to show, terms per page, numbers); larger, negative "all" and unbounded requests are cut to this. Between 1 and 10,000. |
| `quarkword.blocks-render.embed.max-fetches` | `20` | The most oEmbed provider exchanges one request starts for the content's embeds (blocks-render) and, counted apart, for the cover's embedded video backgrounds (D23): a request starts at most twice this many, each within `quarkword.oembed.timeout`. |

## Security notes

- **No GPL data in this module.** The module's sources and jar hold no WordPress file; an application that adds the
  data jar ships GPL-2.0-or-later data and takes on its terms for that jar.
- **The data is checked, not trusted blindly.** The data jar is built from the release archive only after its SHA-256
  matches the pin, and every file it holds after its own sum matches; the reader looks up names in the index and
  never builds a file path from a block name, an icon name or a service key.
- **Icons pass kses.** WordPress's icon registry runs each SVG through `wp_kses` with an SVG allow-list when it loads
  it; `CoreIcons` does the same on first use, so an icon prints only `svg`, `path` and `polygon` with their
  presentation attributes. A file the pass empties gives no icon.
- **Without the data jar nothing renders that was not saved.** Every core renderer is inactive and a core block renders
  its saved HTML, as an unregistered block does in WordPress; the application starts and says so once.
- **The lightbox reads this site's attachments only.** An image's `id` is looked up on the current site, so an id of
  another site's attachment (or a deleted one) shows WordPress's missing-attachment state and nothing of that
  attachment; an id that is not a positive integer or a text of digits names nothing (D19). The overlay's colours come
  from the theme.json and are escaped as attribute values.
- **Saved CSS stays one declaration.** A button width is written into the `style` attribute only when it stays one
  declaration that safecss keeps whole and holds no `;`, quoted or not (D7), so a saved value never adds a
  declaration, a rule or markup.
- **Icon styles are the style engine's.** An icon's colours, border, padding and width are written by the style engine
  and `safecss_filter_attr`, as WordPress writes them and as blocks-render's colour, border, spacing and dimensions
  supports write the same values on any block: a value that breaks out of its rule (`1px;}x{`) keeps only its first
  declaration, while a second declaration inside a value (`1px;color:red`) is written, as on those supports
  (blocks-render leaves hardening them to the security review of public pages). Attribute values and the label are
  escaped, so no saved value adds markup.
- **Block queries will be capped.** `quarkword.blocks.max-query-items` is the bound the core renderers that query
  apply to what a block's saved attributes ask for (a `perPage` of a million, or `-1` for all). The gallery's attached
  media shows at most 100 images, WordPress's own number, whatever the block saves, and fewer when the key is set
  below 100 (D21). A Query block lists at most that many posts a page, plus the sticky posts WordPress adds (D51), and its
  pagination numbers link at most that many pages on each side of the current one (D52).
- **A saved Query cannot overload the database.** Ids are read as WordPress reads them; id lists keep their first
  10,000 distinct ids, so a list of a megabyte binds no more than the databases take (D60); a value of the wrong type
  counts as absent (D53); `orderBy` keeps only the keys WordPress allows, so SQL text in it is never run; and every
  post listed is one the viewer may read.
- **Request addresses in pagination links are escaped as WordPress escapes them.** The previous and next links of a
  Query that does not inherit are made on the request's own address as received (slashed as WordPress's magic quotes
  leave it), and the numbers keep the request's other arguments, as WordPress makes them; every link passes `esc_url`
  (the numbers through `paginate_links`), so a crafted address adds no attribute and no markup.
  `HostilePaginationUrlsDbTest` parses the links of hostile addresses into exactly WordPress's tags and attributes.
- **Term blocks show only what the viewer may read.** A term template lists at most `max-query-items` terms (D51),
  binds at most 10,000 ids (D60), and the term blocks, the categories block and the tag cloud list no term of a
  taxonomy the viewer may not read nor menu names (D61). Term names and descriptions are printed as stored, as
  WordPress prints them: every write path applies WordPress's save filters (kses on descriptions for every user,
  administrators included); a categories list escapes the name, and a dropdown prints it as stored, as WordPress does.
- **A tag cloud stays the size of its terms.** It shows at most 100 terms, read in one statement in count order, so
  its reads and memory do not grow with the site's tags, and a saved unit longer than 100 letters is not repeated
  into every link (D65): WordPress writes 45 links of a 1 MB unit as 45 MB, needing about 170 MB of memory.
- **A calendar's colour stays one declaration.** A custom text or background colour is written into the table's
  `style` attribute only when it holds no `;` and no brace outside a quoted string, so a saved value never adds a
  declaration (D58); WordPress writes `red;x:y` as two. It reads at most four statements whatever the request's `m`,
  `w`, `year` or `monthnum` say, and a month past PHP's `mktime` range is not used (D66).
- **Galleries read this site's attachments only.** A gallery of attached media reads the children of its post on the
  current site, so a post id of another site shows nothing, and a lightbox image naming another site's attachment shows
  the missing-attachment state. Captions pass `wp_kses_post` and the aspect ratio `safecss_filter_attr`, so a saved
  `1;}</style><script>` writes `aspect-ratio:1;object-fit:cover` and no markup.
- **The site tagline is printed as stored.** As in WordPress, the tagline is not escaped when printed: the option's
  save filter escapes it on every QuarkWord write path, so only a value written straight into the database (direct
  SQL, or a migration that bypasses the option writes) can carry markup or a script onto every page that shows it.
  The site title is escaped when printed, whatever is stored.
- **A template part's tag is the one saved.** A template part block's `tagName` is written as the element's name when
  WordPress's `tag_escape` leaves it unchanged, as WordPress writes it, so a saved `script` or `style` puts the part
  inside that element. Any author can save a template-part block with `tagName` `script` in a post, since the block
  attribute filter keeps a plain `script` as WordPress's does; the tag wraps only the site's own part, which a user who
  may edit the site's templates (`edit_theme_options`) writes. What lands inside the element is the part's rendered
  content, including what its dynamic blocks print (a post content, a post title or a query loop shows posts that
  authors wrote), so a part saved with such a tag can put author-written markup inside a `script`, `style`,
  `textarea` or similar element, as in WordPress.
- **Navigation links lead where their editors point.** A navigation link's or submenu's `url` passes `esc_url` (after
  `maybe_urldecode` for a link), so `javascript:`, `data:` and `vbscript:` give an empty `href` and a quote never ends
  the attribute, but any `http`, `https`, `mailto` or relative address is kept. Labels and descriptions pass
  `wp_kses_post`, and a submenu's label reaches its toggle's `aria-label` escaped. A navigation's menu (its `ref`) is
  read only when it is a published `wp_navigation`; a draft, private or trashed menu gives the fallback for every
  viewer, the administrator included, and a link to a post or page that is not published is left out for every
  viewer, as in WordPress.
- **A page view writes no menu, and structures stop where WordPress stops.** A navigation without a menu renders the
  page list without creating the "Navigation" menu WordPress creates during a page view (D69), so a visitor's request
  never writes. Synced patterns, patterns, template parts and navigations that reach themselves (a menu naming itself,
  a part including itself, a pattern ring) stop at WordPress's guards, and every chain stops at the request's render
  depth on a worker thread, interpreted too. Structures that hold the same stored blocks many times over (a synced
  pattern holding several references to another, on many levels) stop at the request's render budget (blocks-render
  D11), where WordPress renders every copy until PHP's memory or time limit stops the request.
- **Cover backgrounds fetch as WordPress does, through the outbound checks.** A cover's embedded video asks the oEmbed
  provider on every page view that renders it, as WordPress asks, but only an allow-listed provider of the oembed
  module, through the outbound module's address checks (no loopback, private, link-local or metadata address), time
  and size limits; each URL is asked once per request, at most `quarkword.blocks-render.embed.max-fetches` URLs per
  request (D23), and nothing is written to the post's meta on a page view. Content embeds are cached in post meta
  after their first view; cover backgrounds are not, so they are asked on every view that renders them. With the
  content embeds counted apart, a request starts at most twice `max-fetches` provider exchanges, each within
  `quarkword.oembed.timeout`. The `iframe` source passes `esc_url`. The featured image and the background never land
  inside another tag's attributes, a script or a textarea (D22), and a focal point is a number or nothing, so no saved
  block attribute adds a declaration or markup; the overlay colour and gradient are saved markup the render leaves as
  saved. The parallax or repeated background's URL passes `esc_url`, which keeps `)` and `;` as WordPress does, so a
  URL holding them would add declarations to the `style` attribute (never leave it). Uploads and imports clean these
  characters from file names, so only an operator-configured uploads base URL or site URL could hold them.
- **The media-text image stays an element of its own.** Its empty featured image never lands inside another tag's
  attribute, the text of a raw-text element or an unclosed comment (D25); the size name and the alternative text are
  written as escaped attribute values, the URL passes `esc_url`, and a focal point is a number or nothing (D24), so no
  saved block attribute adds an attribute, a declaration or markup.
- **Footnotes show only what the viewer may read.** The footnotes of a post the viewer may not read (a draft, another
  author's private post) and of a protected post whose password the request did not give are not written (D15). A
  negative `postId` names no post, where WordPress checks the password of the negative id (none) and then reads the
  footnotes of the positive one, showing a protected post's footnotes without its password; QuarkWord drops negative ids
  (D15). Each footnote's content passes `wp_kses_post` when it renders, whatever its author could save, and its id is
  attribute-escaped, so no stored footnote adds a script, an event handler or an attribute.
- **Playlists list only what the viewer may read.** The children of a post are listed only for a viewer with `read_post`
  on it whose request gave its password, if it has one; a post of another site, or a draft the viewer may not read,
  lists nothing. A garbled `id` (`0`, text, `" 5"`) or an id list with no piece lists nothing (D28), where WordPress
  lists attachments of the whole site or reads the id loosely. The tracks' JSON escapes `<` and `>`, so no title,
  caption or tag closes its script; the style is attribute-escaped. As in WordPress, the link list prints each title as
  stored (titles pass the save filters of their author), and an `ids` list shows the attachments it names whatever their
  parent.
- **Gallery gaps are WordPress's.** A gap holding a backslash, `(`, `&`, `=`, `}` or `/*` gives the default gap, so
  no saved gap ends the gallery's rule or opens a function, and the style engine keeps markup out of the stylesheet. A
  `;` inside a gap (`1px;color:red`) adds a declaration to the gallery's own rule, and a `{` passes too (`1px{`), so a
  browser reads the rest of the `block-supports` stylesheet as part of that custom property and drops the later rules
  (still inside the style element), both as WordPress writes them (blocks-render leaves hardening such values to the
  security review of public pages).
- **Tab ids are escaped once and cannot break the page.** A tabs anchor or a panel's anchor is written as an escaped
  attribute value, once, so a saved `"><script>` stays text and each button controls its panel (D13). A saved
  `activeTabIndex` or anchor that JSON cannot hold (a number beyond the double range, `1e400`) never makes the render
  fail: the context is left out, as WordPress leaves it out, and the ids read `INF` or `-INF`. An anchor saved as a list
  or an object counts as none (D26).
- **Interactivity state holds saved text.** The `core/image` state holds each lightbox image's saved alternative text
  and classes, and the `core/tabs` state the tab ids, as saved (a `</script>` included). The state is collected per
  request and this module does not print it; whoever prints it must escape `<`, `>` and `&` in the JSON.
- **Post blocks show only what the viewer may read.** Each post block reads its post through the viewer's
  visibility, so a draft, another author's private post or a post of another site shows nothing, not even its title
  or its author (D37). The post navigation link finds only published posts and the private ones the viewer may read,
  and names no parent the viewer may not read. The featured image's `useFirstImageFromPost` reads a protected post's
  content only when the request gave its password (D42), where WordPress copies the protected content's first image
  to anyone. Breadcrumbs leave out an ancestor, the post an attachment belongs to and a posts page the viewer may not
  read (D44), where WordPress lists a private ancestor with its title and address to anyone.
- **Names, biographies and labels are written as stored.** The post author, author name and author biography blocks
  write the display name and the biography raw, as WordPress does, and the post navigation link its saved `label`.
  Every QuarkWord write path stores display names and biographies through WordPress's save filters (a biography
  through `pre_user_description`'s kses), and saving a block runs its attributes through kses for an author without
  `unfiltered_html`, so none of them adds a script or an event handler. A value written straight to the database
  passes no filter. Titles pass the `the_title` filters, breadcrumb titles `wp_kses_post`, and every other label is
  escaped.
- **Saved CSS values add no declaration.** A featured image style value (aspect ratio, width, height, scale, overlay
  colour, gradient) that safecss would drop or change, or that holds a `;` anywhere (in quotes too, as safecss ends a
  declaration at every `;`), counts as not set (D41), and the button width follows the same rule (D7). A breadcrumbs
  separator whose first part safecss refuses adds no style (D49), so `x";color:red;"` never writes `color:red`. The
  avatar's border goes through the style engine, as the shared block supports write it.
- **Avatars ask Gravatar.** The avatar block (and the author block's avatar) points the visitor's browser at
  `gravatar.com` with the hash of the user's e-mail address, as WordPress does: Gravatar learns of the visit, and the
  hash names the same person on every site that shows it. Switching the site's `show_avatars` option off writes no
  avatar image. No post block writes an e-mail address.
- **The log-in and log-out block varies by viewer.** A page holding `core/loginout` shows a log-out link to a signed-in
  user and a log-in link to a visitor, and both links carry the address the request named (its host and its path,
  url-encoded). A cache in front of the site must vary such a page on the session, or serve it uncached; the theme
  engine's caching headers will say so. The address carries the `Host` header the request named, so whatever serves
  `wp-login.php` must check `redirect_to` against the site's own host, as the post-password action does, and a cache
  must key on `Host`. The log-out link carries no nonce: the sign-out it leads to must not act on a
  plain `GET` without its own check.
- **The search block writes what it is given, escaped.** The search term from the request is written back as the
  input's value, attribute-escaped, so `"><script>` stays text. Saved labels and button texts pass `wp_kses_post`, and
  every other value is escaped. Like the navigation's colours, the search block's saved colours, borders, width unit
  and typography values go through `safecss_filter_attr` as WordPress writes them, so a value holding `;` can add a
  declaration the sanitiser allows (`color: red;position:fixed`), where "Saved CSS values add no declaration" does
  not hold; the site-wide hardening of such values is still to come.
- **Social links write e-mail addresses as WordPress does.** A social link whose url is an e-mail address writes it
  in a `mailto:` link, each character encoded at random (which only slows naive harvesters). The address is not run
  through `sanitize_email`, as in WordPress, but the link passes `esc_url`, so a quote or an angle bracket in it never
  leaves the attribute. Every other saved value of the block is escaped.
- **Playlist waveform values stay inside their attribute.** WordPress inserts the waveform player with `preg_replace`,
  so a waveform colour or gradient holding `$1` (or `$0`, `\1`, `${1}`) writes the playlist's figure tag there raw:
  its quotes end the attribute and its own attributes land on the player element. QuarkWord writes that tag
  attribute-escaped (D83); every other saved value of the block is escaped as WordPress escapes it. Each such
  reference repeats the whole figure tag, so a long tag and many references grow quadratically: past the larger of
  16 MiB and 64 × the markup the value is left out, where WordPress runs out of memory.
- **Binding sources print only what WordPress prints.** `core/post-meta` reads a key only when it is registered with
  `show_in_rest` for the post's type and is not protected, so internal meta (`_edit_lock`, `_wp_attached_file`) never
  reaches a page; the post sources read a post only when it is publicly viewable or the viewer may `read_post` it, and
  a protected post only with its password given in the request; `core/term-data` reads a term of a taxonomy that is
  not publicly queryable for a logged-in member only. A negative `postId` reads the post with the positive id only
  when the viewer may read that post (D85), where WordPress's `core/post-meta` prints the meta of any post there, for
  example a draft, a private post, a post of a type that is not publicly viewable (a synced pattern) or a protected
  post; and an integer meta key prints only when it is itself registered and shown in
  REST (D87), where WordPress prints one that is not once another integer key takes its number. Each value is written
  as blocks-render writes any bound value (its security notes); a pattern override is the post author's content and is
  filtered the same way.
- **Hostile saved markup stays bounded.** Every renderer that reads saved markup or attributes is tested against
  megabyte content, 100,000 repeated elements, 500-deep nesting and hostile attribute values, within 10 seconds and a
  bounded allocation, and none recurses once per element.

## Testing

- `NoCoreDataTest` runs the module without the data jar on the class path: the application starts, no core type is
  registered, and a saved heading followed by `<!-- wp:latest-posts /-->` renders as WordPress renders unregistered
  blocks.
- The deployment tests take the data from `testing/wp-core-blocks` (the same extractor, run at build time) and check
  the 115 core types (each its `block.json` with its handles, in WordPress's registration order), every icon against
  WordPress's icon registry, the style registry of a classic theme, and that every data file is a native-image
  resource. `CorePatternsDbTest` checks the core patterns first in the registry, none without `core-block-patterns`,
  the categories' labels and descriptions, a pattern block rendering a core pattern, and one block-hooks pass over a
  core pattern's markup.
- Each content block has hand tests of its own (`<Block>Test`, and `<Block>DbTest` where it reads posts or
  attachments, on PostgreSQL and MySQL), with values taken from WordPress 7.1.3 runs. `HostileAttributesTest` checks
  that no saved attribute adds an element, an attribute or a CSS declaration WordPress would not write, and
  `HostileContentBlocksTest` bounds the time and memory of every renderer on hostile markup. `RequestIsolationDbTest`
  renders two pages on two sites at once and checks that their gallery, accordion and tab ids, uniqid values,
  lightbox overlay and interactivity state stay apart.
- The markup comparison (`ClassicMarkupParityTest`, `LbMarkupParityTest`, `LbtopMarkupParityTest`, `-Pwp-parity`)
  boots WordPress 7.1.3 without a database on three themes (a classic theme without theme.json, a theme.json theme
  with the image lightbox and a gallery gap, and one whose lightbox setting is top-level, which the image block does not
  read) and renders the same block markup in an application whose global
  settings are WordPress's own for that theme. It compares the html, the queued styles and script modules, the
  interactivity state and config, the `block-supports` styles and the footer of the module's hand cases on every theme
  and of nineteen generated families (2,000 cases each, seeded) on the classic theme;
  `markup-parity-known-differences.txt` lists its deliberate differences.
- `integration-tests/core-blocks` renders with the data and the front module and compares the renders with WordPress
  7.1.3 on a real database (`RenderParityDbTest`, `-Pwp-parity`, PostgreSQL and MySQL), for the groundwork cases and
  each content block's family of cases (attachments, featured images, footnotes meta, playlists, posts in a loop),
  the query, term and list blocks' families (the Query and its post template, pagination links, numbers, no-results
  and total, query titles, terms, latest posts, archives, categories, tag clouds and calendars, with plain and pretty
  links), and a full list page (`f4-page.json`): an enhanced Query whose template holds a title, date, author with
  avatar, terms, featured image and excerpt, with its pagination, no-results, title and total, then latest posts,
  archives, categories, a tag cloud, a terms query and a calendar, on the home page's second page, on a category in
  pretty and in plain links, and on a search that finds nothing;
  its `render-parity-known-differences.txt` lists its deliberate differences, and `KnownDifferenceLabelsTest` checks
  that the two files together use every current row below and no other. `SingularRenderParityDbTest` (`-Pwp-parity`,
  PostgreSQL and MySQL) runs a second application on its own fixtures (`singular`: Europe/Paris, dated permalinks,
  posts, pages, users with biographies, terms and attachments) for the post blocks' families of cases and the probes of
  each request's main query, and a full post page (`f3-page.json`) with its featured image, title, date, author with
  avatar, content and navigation, in `main` and in a loop. Its native test (on a database of its own) starts with the
  data in the image, renders a heading, an icon, a gallery, a post title, a literal post date, a time to read, the
  list blocks (a search title, a tag cloud and a terms query's names and counts) and paragraphs bound to a post's date
  and to a registered meta key (so the binding source beans are kept in the native image) as WordPress renders them,
  and stops a block that renders itself at the request's render depth.
- Bound attributes have hand tests with values taken from WordPress 7.1.3 runs, through a test binding source
  (`qw-test/echo`, registered on both sides, which gives its argument `v`): `BoundRenderersTest` checks what the image,
  button, post-date and navigation-link renderers make of bound values, and `HostileBindingsTest` that hostile bound
  values (scripts, event handlers, `javascript:` and `data:` links, attribute break-outs, NULs, a megabyte) reach the
  page as WordPress writes them, each render within its bound. The markup family `bindings` has hand cases on the three
  themes (the saved shapes of the rich-text replacement, broken ones included) and 2,000 generated blocks on
  `qwclassic`, and `f6-bindings.json` holds the render cases.
- The binding sources have hand tests on both databases, with values taken from WordPress 7.1.3 runs:
  `PostDataBindingDbTest`, `PostMetaBindingDbTest`, `NumericMetaKeysDbTest` and `TermDataBindingDbTest` (fields,
  keys, integer keys, defaults, navigation links, an id that names no post, a term template's items and its
  statements), `NavigationBindingsDbTest` (links and
  submenus bound to their own term), `BindingsVisibilityDbTest` (what WordPress keeps from a visitor, a subscriber, an
  author or an administrator: drafts, private, scheduled and protected posts, types that are not publicly viewable,
  attachments, trashed posts, internal meta, keys protected byte by byte, another site's post, a negative id, the terms
  of a taxonomy that is not publicly queryable), `BindingsIsolationDbTest` (each loop item and each of two concurrent
  requests reads its own post or term, and each synced pattern in a loop its item's post and its own overrides) and
  `BindingBudgetDbTest` (bound values, a synced pattern's overrides included, count against the render budget).
  `SyncedPatternDbTest` pins the pattern overrides: names, values and shapes, hostile overrides and a megabyte one.
  `HostileBindingsTest` pins how post and term ids are read. The `post-meta`, `post-data`, `term-data`, `navigation` and
  `pattern overrides` cases of `f6-bindings.json` compare them with WordPress, the post sources for three viewers.
- Each post block has hand tests (`<Block>DbTest`, on PostgreSQL and MySQL) with values taken from WordPress 7.1.3
  runs. `PostBlocksVisibilityDbTest` checks what each post block shows of a post the viewer may not read,
  `HostilePostAttributesTest` their hostile attributes, and `PostBlocksIsolationDbTest` that two requests' avatars and
  featured images stay apart. `PostContentDepthTest` renders posts that reach themselves through `core/post-content`
  cold: with `-Dcold.depth=true` it runs with `ListDepthTest` and `SiteDepthTest`, and no other class, in a JVM that
  only interprets (`-Xint`), on a 512 KB thread; CI runs the three on both databases and requires the three reports. The
  hostile-input classes run in the default run only: interpreted, several of their cases take longer than their bound.
- The query blocks have hand tests (`QueryDbTest`, `PostTemplateDbTest`, `BlockQueriesDbTest`, `QueryPaginationDbTest`, `QueryPaginationNumbersDbTest`, `QueryNoResultsTotalDbTest`, `QueryTitleDbTest`, `TermBlocksDbTest`, `LatestPostsDbTest`, `ArchivesDbTest`, `CategoriesDbTest`, `TagCloudDbTest`, `CalendarDbTest` with its clock pinned to each php run's second, on PostgreSQL and MySQL) with values
  taken from WordPress 7.1.3 runs. `ListVisibilityDbTest` checks what the lists show to a visitor, an author, an
  editor and an administrator, and `HostileQueryContextDbTest` the saved query contexts and requests built to hurt a
  site; `HostilePaginationUrlsDbTest` checks that hostile request addresses reflected into the pagination links
  parse into exactly WordPress's tags and attributes. `HostileListBlocksTest` renders term templates over 10,000 tags, archives over thirty years of daily posts, categories lists and dropdowns over a chain of 20,000 categories on a 256 KB thread, tag clouds over 10,000 tags, and calendars over thirty years of daily posts. `LoopPrimingDbTest` counts a loop's statements for 10 and 50 posts and checks that what is primed shows what
  the blocks show without it, and `ListBlocksIsolationDbTest` that two requests on two sites keep their loops apart. `ListDepthTest` renders Query blocks that reach themselves through `core/post-content` cold, beside
  `PostContentDepthTest` in the same run, and latest posts lists that show their own posts in full.
- The site blocks have hand tests (`SiteTitleTaglineDbTest`, `SiteLogoDbTest` and `LoginoutDbTest`, on PostgreSQL
  and MySQL) with values taken from WordPress 7.1.3 runs, and `HostileSiteBlocksTest` checks stored site values,
  saved attributes and requests built to hurt a page (a megabyte name, tagline or request address, NULs, PHP's casts
  of a level, a logo width or the log-in block's flags, the forms of the logo option) against WordPress's output, each
  render within its bound. `ElementsWithCoreBlocksTest` renders the site title and a navigation link with the block
  supports blocks-render compares without them (a group's element colours around them, the title's own element colours
  and wrapper attributes, a link's `:hover` state), with the values of WordPress 7.1.3 runs. They have the render
  cases of `f5-site-text.json`, `f5-site-logo.json` and `f5-loginout.json`.
- The structure blocks have hand tests (`SyncedPatternDbTest`, `PatternTest`, `TemplatePartDbTest` and
  `StructureHooksDbTest`) with values taken from WordPress 7.1.3 runs. `SiteVisibilityDbTest` checks what they show
  to a visitor, an author and an administrator, `SiteBlocksIsolationDbTest` that two requests rendering the same
  structures at once keep their guards and sites apart, and `HostileSiteBlocksTest` their saved refs, slugs, themes
  and tag names. `SiteDepthTest` renders synced patterns, patterns and template parts that reach themselves cold,
  beside `PostContentDepthTest` and `ListDepthTest` in the same run. They have the render cases of `f5-patterns.json`
  (with three patterns the fixtures register) and `f5-template-part.json` (database parts).
- Navigation links have hand tests (`NavigationLinkDbTest`, and `NavigationUrlsTest` for `maybe_urldecode`) with
  values taken from WordPress 7.1.3 runs, the markup family `navigation-link` (hand cases, and 2,000 generated custom
  links on `qwclassic`) and the render cases of `f5-navigation-link.json`. `SiteVisibilityDbTest` checks which post
  links each viewer sees, and `HostileSiteBlocksTest` their saved URLs, labels and ids, and links nested 40 deep.
- Navigation submenus have hand tests (`NavigationSubmenuDbTest`) with values taken from WordPress 7.1.3 runs: each
  mode, the overlay colours and the colour switch, standalone and with a navigation's context, and the render cases
  of `f5-submenu.json` (standalone submenus). `SiteBlocksIsolationDbTest` checks that each request keeps its own colour
  switch, and `HostileSiteBlocksTest` a megabyte label in each mode and submenus nested 40 deep.
- Page lists, home links and the overlay close button have hand tests (`PageListDbTest` and
  `HomeLinkOverlayCloseDbTest`) with values taken from WordPress 7.1.3 runs: the page tree, the current page and its
  ancestors, `parentPageID` and PHP's casts of it, titles, each navigation mode, the overlay and wrapper colours, and
  the home link's current rule. They have the markup families `home-link` and `navigation-overlay-close` (hand cases)
  and the render cases of `f5-page-list.json`. `SiteVisibilityDbTest` checks which pages each viewer sees, and
  `HostileSiteBlocksTest` long titles, labels and texts, NULs, PHP's casts, and 10,000 pages in chains 2,000 deep
  (written on a 256 KB thread, with the same statements as for 100 pages).
- Navigations have hand tests (`NavigationSourcesDbTest`) with values taken from WordPress 7.1.3 runs: `ref` and
  `navigationMenuId`, each status, posts of other types, a menu's free text, the block's own blocks and their lists,
  the context of a menu's blocks, legacy colours, the fallback and the nesting guard, synced patterns included; and the
  render cases of `f5-navigation.json`. `PageViewWritesDbTest` checks that a page view without a menu sends no write
  and that a menu of 5,000 post-type links sends the statements of a menu of 50. `StructureHooksDbTest` checks the
  block hooks of menus and of the fallback, `SiteVisibilityDbTest` which menus each viewer sees,
  `SiteBlocksIsolationDbTest` that two requests on two sites use their own menus, `HostileSiteBlocksTest` PHP's casts
  of `ref` and `navigationMenuId` and a megabyte menu, and `SiteDepthTest` menus that reach themselves, cold.
  `NavigationMarkupDbTest` holds the markup's hand tests, with values from WordPress 7.1.3 runs: colour, font size,
  layout and decoration classes and styles, names and their count, the grouping into lists, the responsive container
  and its overlay colours, and overlay template parts; `SiteBlocksIsolationDbTest` checks that each request counts its
  own names and modal ids, `HostileSiteBlocksTest` PHP's casts of `customFontSize` and `isResponsive` and a
  megabyte `ariaLabel`, and `SiteDepthTest` an overlay part that reaches itself, cold.
  `NavigationInteractivityDbTest` holds the interactivity's hand tests, with values from WordPress 7.1.3 runs: each
  mode and PHP's casts of `showSubmenuIcon`, `submenuVisibility` and `openSubmenusOnClick`, the forward cursor,
  custom HTML, the request's "has submenus" flag (top-level submenus only, page lists, menus, the block's own blocks,
  overlay parts, posts of other types and guarded navigations) and the order of the script modules;
  `SubmenuDirectivesTest` the walk itself and a bound over 20,000 items side by side and nested on a small stack,
  `SiteBlocksIsolationDbTest` that each request keeps its own flag, and `HostileSiteBlocksTest` 2,000 submenus.
  `NavigationFiltersDbTest` holds the two filters' hand tests, with values from WordPress 7.1.3 runs: the preset
  prefixes of each key and their shapes, which states class is read and where it is copied, the layout properties of
  each breakpoint and their shapes, the ids, and a navigation left as written; `CoreFilterOrderTest` checks their
  places, `SiteBlocksIsolationDbTest` that each request numbers its own layout classes, and `HostileSiteBlocksTest`
  PHP's casts in both, megabyte values and 20,000 containers. The render cases `navigation-filters-*` include every
  mobile layout of the four layout keys.
- The search block has hand tests (`SearchDbTest`) with values taken from WordPress 7.1.3 runs: the defaults, the
  search as the input's value, `button-only`, the hidden entries, the search element with and without the theme's
  support, empty texts, each position, the width, radius, borders, colours and typography, and the ids of two
  searches. It has the markup family `search` (hand cases on the three themes, and 2,000 generated blocks on
  `qwclassic`) and the render cases of `f5-search.json` (search results pages among them).
  `SiteBlocksIsolationDbTest` checks that each request numbers its own inputs with its navigations' modals, and
  `HostileSiteBlocksTest` PHP's casts of each attribute, NULs, breaking values and a megabyte of each text.
- The social link has hand tests (`SocialLinkTest`) with values taken from WordPress 7.1.3 runs: links inside
  social-links with each context value, service names and labels, urls with and without a scheme, e-mail addresses,
  `rel` with and without a new tab, the block supports, and two links to one address in one request. Markup holding
  an e-mail link is compared with its character references decoded, and the encoding's shape is checked on its own. It
  has the markup family `social-link` (hand cases on the three themes, and 2,000 generated blocks on `qwclassic`) and
  the render cases of `f5-social-link.json`. `HostileSiteBlocksTest` checks PHP's casts of each attribute and context
  value, breaking values, a megabyte of each text and an e-mail address of a megabyte.
- The playlist block has hand tests (`PlaylistBlockTest`) with the markup, state, script modules and styles of
  WordPress 7.1.3 runs: tracks with and without ids, texts, images, lengths and sources, the image flag, the waveform
  attributes and back-references, figures in each place the player's expression finds them, the button contexts,
  nested tracks and playlists, and the id counter shared with a search. It has the markup family `playlist` (hand
  cases on the three themes, and 2,000 generated blocks on `qwclassic`) and the render cases of `f5-playlist.json`.
  `HostileSiteBlocksTest` checks PHP's casts of each attribute and context value, breaking values, NULs, a megabyte of
  each text, 20,000 tracks, 100,000 unclosed figure openings, 100,000 button-class elements and 50,000 back-references
  to a figure tag of 100 KB;
  `SiteBlocksIsolationDbTest` checks that each request numbers its own playlists.
- The comment blocks, latest comments and rss have hand tests (`CommentBlocksDbTest`, both databases) with the html
  and styles of WordPress 7.1.3 runs on a site whose posts are closed to comments: the full tree, each block alone
  with attributes and saved markup, a protected post, no post, the count's `textAlign` casts and supports and its
  items in a post template, the comment pagination's content, layouts and password check, latest comments' flags,
  text setting and casts, the blocks each one renders inside it, rss on its own address (the home or the site
  address, on a site where the two differ too) and elsewhere, and posts open to comments (D71). They have the render
  cases of `f5-comments.json`. `HostileSiteBlocksTest` checks a megabyte of saved markup and class names on each block
  that writes nothing, the count, latest comments and the pagination, and megabyte and NUL rss addresses.
- A whole classic page is compared too (`f5-page.json`), on the front page and on a single post: a header part (site
  logo, title and tagline, a responsive navigation of a menu holding a home link, a submenu and the page list, and a
  search), a synced pattern and a registered pattern, latest comments and the comments tree, and a footer part (two
  unnamed navigations, social links with an e-mail address, and the log-in link), so the request's counters, names
  and queued modules are compared across the blocks of one page; and the site title, a navigation falling back to
  the page list and a search on a search results page, which the native application test renders too.
- WordPress's default theme (Twenty Twenty-Five, converted from the pinned release by `testing/wp-default-theme`) is
  compared by `integration-tests/core-blocks`' third run, `PageParityDbTest` (`-Pwp-parity`, PostgreSQL and MySQL),
  with the theme module installed and WordPress's resolved global settings for the theme standing in for the
  `theme.json` resolver QuarkWord does not have yet: its header and footer template parts rendered from the theme's
  files (D76), its post format binding source on posts of several formats and in a loop, the pattern and category
  registries (the core patterns, then the theme's, in WordPress's order), and one case per pattern file of the theme,
  the pattern block rendering it on the front page. The theme's whole pages are the theme module's (its README).
- An entry of a known-difference file may name, in place of a label, the later slice that closes an open gap
  (`M3h`, `M3j` or `M3l`). Such an entry is asserted like the others (it is used, and still differs), and it is never
  a row of the table below. The default theme's run has two causes left. A block styled with one of the theme's
  `styles/` section or text variations gets a block style variation instance class (`is-style-<variation>--<n>`) in
  WordPress, and only the variation's class here: 38 of the pattern cases are tagged `M3h` in
  `render-parity-known-differences.txt` (two of the theme's pages likewise in the page file), and the global styles
  slice closes them with theme.json variations (blocks-render D33, D48). A template part's content tags queue
  `wp-img-auto-sizes-contain` when they first run, so 26 cases list it among their queued styles where WordPress
  enqueues it in the head: D6, as for the base run's template parts.

## Differences from WordPress

| Label | Difference |
|---|---|
| D1 | Without the WordPress core data on the class path no core block type is registered: core blocks render as blocks of unregistered types, their renderers are inactive (the module's block filters still run, as WordPress's hooks run for an unregistered type), and `/wp/v2/block-types` lists no core type. WordPress always registers its core types. |
| D2 | `core/post-comments` is not registered. WordPress registers this hidden legacy block in PHP, without a `block.json` (php: style handles `wp-block-post-comments`, `wp-block-buttons` and `wp-block-button`, a render callback, API version 1). The core data holds only the types that have a `block.json`. The block still writes nothing, as WordPress writes it for a closed post (D71), but as an unregistered block it renders the blocks it holds first, so those take ids from the request's counters (a search inside it takes `wp-block-search__input-1`, and the next search `-2`) and leave other request state they set, such as an image lightbox's interactivity state, where WordPress never renders them. |
| D3 | (no longer a difference: `CoreIcons.svg` gives each icon after `wp_kses` with the icon registry's SVG allow-list, as WordPress's icon registry holds it) |
| D4 | (no longer a difference: the core types register in WordPress's order, which the core data records) |
| D5 | The style registry holds the core block handles, the shared block library handles and the few WordPress styles QuarkWord's pages enqueue (`mediaelement`, `wp-mediaelement`, `classic-theme-styles`, `wp-empty-template-alert`), not every default style WordPress registers (php: 305 after `init` on a classic theme), so another WordPress default handle that a third-party renderer enqueues is dropped. A site that forces separate core block asset loading on or off (`should_load_separate_core_block_assets`) is not modelled. |
| D6 | A render's queued styles list `wp-img-auto-sizes-contain` when the content filters first run in the request (blocks-render's D21); WordPress enqueues it first in the page's head (`wp_head`, priority 0). A page prints it where WordPress does. |
| D7 | A saved button width is written only when it is one CSS declaration that WordPress's `safecss_filter_attr` keeps as it is and that holds no `;`, even inside quotes (where safecss ends a declaration all the same); otherwise the whole width is left out (no `has-custom-width`, no declaration). WordPress writes the value raw, attribute-escaped only, so `1px;color:red` gives `style="width: 1px;color:red;"`: an author without `unfiltered_html` adds a declaration of their choosing. Percentages (written as a number) and dimension presets (written as a CSS variable) are unaffected. |
| D8 | A button width saved as a list or an object, or a button dimension preset whose size is a list or an object, renders as if no width were saved. WordPress stops the page with a `TypeError`. |
| D9 | An image's empty caption is cut on the real `figcaption` of the markup the earlier steps wrote. The same holds for a `figcaption` a bound `caption` of `""` empties. WordPress measures the `figcaption` before it writes the `data-id` or the rewritten class (a bound `id` included) and cuts at those offsets afterwards, so a gallery image of id 7 with an empty caption renders `<img data-id="7" src="…" alt="" class="w/figcaption></figure>` and a saved data-id `123456789` renders `… alt="" ption"></figcaption></figure>`. |
| D10 | The image lightbox puts its trigger button right after the figure's first `img` tag, once, and every `img` keeps its markup. WordPress writes it with a regular expression that replaces every `<img…>` text of the output by the first one's text followed by the trigger: an `alt` holding `>` ends the match early, `$1` and `\0` in the first `img` are expanded as back references, and an `<img` text in a comment, an `img` before the figure or a second `img` (in the caption) is replaced by the first `img` with the trigger. So `<img src="a$1\0.jpg" alt="a>b">` followed by a caption's `<img src="emoji.png">` renders, in WordPress, the first `img` cut at `a>`, the trigger inside its `alt`, and the caption's `img` replaced. When the output holds no lower-case `<img` text (an upper-case `IMG` tag alone), both write no trigger. |
| D11 | A cover focal point coordinate that is a list, an object or a text starting with no number (`"a"`, `""`, `" "`) makes the whole focal point count as absent: no `data-object-position` or `object-position`, and `background-position:50% 50%`. WordPress stops the page with a `TypeError`. A missing coordinate and a text that starts with a number (`"1abc"`) are read as WordPress reads them (0, and the leading number). |
| D12 | A footnote entry that is a text, or whose `content` is a list or an object, is skipped, and the footnotes after it are numbered without it; with none left the block writes nothing. A `footnotes` meta stored as a list or an object rather than as text counts as none. WordPress stops the page with a `TypeError` in each of these cases. Entries on which WordPress only warns (a number, `null`, a boolean or a list as an entry, a missing `id` or `content`, an `id` that is a list or an object) are written as WordPress writes them. |
| D13 | A tab panel's anchor, and the generated id built from the tabs block's anchor, is escaped once, where it is written: each button of the tab list controls its panel's id, and the `core/tabs` state lists the ids as they are. WordPress escapes the ids for its list and again when it writes the buttons, so an anchor holding `&`, `"`, `<`, `>` or `'` (`p&1"`) gives a button that controls `p&amp;1&quot;`, which no panel has, and a state that lists `p&amp;1&quot;`. Anchors without those characters render the same. |
| D14 | The tab panels of each tabs block count from 0, as its tab list's buttons do. WordPress counts the panels of every tabs block with one tabs id (compared as a PHP array key: `"1"`, `1`, `1.5` and `true` are one) on one counter for the request, so a second block with the same anchor, or a block nested in one with the same anchor, gets panel ids its buttons do not control (`same-tab-2` and `same-tab-3` for buttons that control `same-tab-0` and `same-tab-1`). Panels outside any tabs block, and those of a block whose tabs id is empty (which renders nothing), share one counter per tabs id for the request, as in WordPress. So do, in one corner, the panels of a tabs block nested in another whose tabs id and list of panel ids are the same as its own: the inner block's panels count on the outer block's counter, as in WordPress. |
| D15 | The footnotes block reads its post through the viewer's visibility: the footnotes of a post the viewer may not read (a draft, a private post of another author) are not written. WordPress reads the `footnotes` meta of any post the context names and checks only its password. Only a `postId` context that is an integer above 0 or a text of ASCII digits names a post; WordPress also reads `" 5"`, `5.7`, `-5` and `"-5"` as post 5. For a negative id WordPress checks the password of post -5 (none) and reads the meta of post 5, so it shows a protected post's footnotes without its password; dropping negative ids closes that bypass. A page never renders a post its viewer may not read and the render pipeline gives integer ids, so no front-end output shows the difference; it closes a leak through a block naming another post. |
| D16 | A featured image is read through the viewer's visibility: `PostThumbnails` reads the post as the request's viewer may read it, so a post the viewer may not read (a draft, a private post of another author) has no thumbnail, its URL and alternative text included. WordPress's `get_post_thumbnail_id` reads any post it is given. A page never renders a post its viewer may not read, so no front-end output shows the difference; it closes a leak through a block naming another post. The post featured image block names a post only by a context `postId` that is an integer above 0 or a text of ASCII digits; WordPress also reads `" 6"` and `6.7` as post 6 (`"6abc"` and `-6` name no post in either). |
| D17 | A shortcode block whose `wpautop` output would exceed lib-wp-formatting's default limit (the larger of 16 MiB and 64 × the text, in characters) renders its text as saved, with a warning. WordPress builds the paragraphs however long it takes (about 10 s for 85 KB of such text) and runs out of memory on larger text. |
| D18 | An image `data-id` saved as a list or an object counts as no `data-id` (with a binding of `id`, the bound id is written, as in WordPress). WordPress stops the page with a `TypeError`. |
| D19 | A lightbox image's saved `id` names an attachment only when it is a positive integer or a text of ASCII digits; any other value (`7.5`, `"7abc"`, `" 7"`, `true`, a list, `0`, `""`, `"abc"`, `false`) names none, and the image shows the missing-attachment state (`uploadedSrc: false`, `targetWidth: "none"`). WordPress reads the id with PHP's `(int)`, so `7.5`, `"7abc"` and `" 7"` name attachment 7 and `true` or a list attachment 1, and `0`, `""`, `"abc"` and `false` name the page's own attachment on an attachment's page; a negative id (`-7`) shows no source (`uploadedSrc: false`) but attachment 7's width and height. |
| D20 | A gallery of attached media whose `dynamicContent.args.order` is saved as a list or an object orders its images in descending order, as if no order were saved. WordPress stops the page with a `TypeError`. |
| D21 | With `quarkword.blocks.max-query-items` set below 100, a gallery of attached media shows at most that many images. WordPress always shows up to 100. With the default of 100 there is no difference. |
| D22 | The cover writes its featured image, or its embedded video background, only where the markup stays well-formed: WordPress's pattern match must start at a tag (or inside an HTML comment, where WordPress writes it too), and the replaced figure must end at a closing tag or inside the same comment; otherwise the next match is taken. WordPress uses the first match over the raw text, so a `<div class="wp-block-cover__inner-container">` text inside a script, a textarea, a bogus comment or another tag's attribute gets the image written into it (`<script>var a='<img …/><div class=…>';</script>`), and a figure whose `</figure>` text sits in a comment is replaced up to there, leaving ` -->` and a stray `</figure>`. |
| D23 | A request asks oEmbed providers for at most `quarkword.blocks-render.embed.max-fetches` cover backgrounds (each URL once); a cover beyond that keeps its saved figure. WordPress asks the provider for every cover, every time it renders one. A page with at most 20 distinct cover video URLs (the default) is not affected. |
| D24 | A media-text focal point coordinate that is a list, an object or a text starting with no number (`"a"`, `""`, `"\"><script>"`) makes the whole focal point count as absent: `object-position:50% 50%` with `imageFill`, nothing without it. WordPress stops the page with a `TypeError`, with or without `imageFill`. A missing coordinate and a text that starts with a number are read as WordPress reads them (0, and the leading number). |
| D25 | The media-text writes its empty featured image only where the markup stays well-formed: after an opener text whose `>` ends a token (a real tag, or a bogus comment the text closes, after which the image is a tag of its own) or inside a closed HTML comment, where WordPress writes it too. WordPress writes it after every match of its pattern over the raw text, so a `<figure id="wp-block-media-text__media-1" class="wp-block-media-text__media">` text inside the text of a raw-text element (script, style, textarea, title, xmp, iframe, noembed, noframes), an attribute value, an unclosed comment or an unclosed tag at the end of the content gets `<img class="wp-block-media-text__featured_image">` written into that text. |
| D26 | A tabs anchor saved as a list or an object counts as no anchor: the block draws a `tabs_<n>` id. WordPress stops the page with a `TypeError`. |
| D27 | A gallery of attached media whose context `postId` is a number not written as an integer or a text of ASCII digits (`" 5"`, `5.7`, `"1e1"`), or is not a number (`"5abc"`, `true`, a list), shows no images. WordPress reads the first as the post it rounds to (`" 5"` and `5.7` as post 5, `"1e1"` as post 10), and for the second queries with no parent at all, listing up to 100 image attachments of the whole site, those attached to posts the viewer may not read included. The render pipeline gives integer ids, so only a block providing its own `postId` context can show the difference. |
| D28 | A `[playlist]` whose `id` is `0`, `""` or text (`abc`), or is written otherwise than as an integer or ASCII digits (`" 5"`, `5abc`, `5.7`), lists nothing; so does one with no `id` and no current post, and one whose `ids` or `include` list parses to no piece (`" , "`, `","`). WordPress reads the `id` with PHP's `(int)`: `0`, `""`, text and no current post list the unattached audio or video of the whole site without any check, and `" 5"`, `5abc` and `5.7` name post 5; a list with no piece lists one attachment of the whole site. Other inputs (a negative or out-of-range `id`, a list naming only `0` or text) give nothing on both. |
| D29 | A video track whose stored width or height is not an integer (a text `"1000"`, a fraction) is sized as one without dimensions (640 by 360, the height of the track before it). WordPress uses any non-empty value. QuarkWord's media module stores integers, so only metadata written otherwise can show it. |
| D30 | A track's `type` is the attachment's stored type and its icon the stored type's kind (`audio.svg` or `video.svg`). WordPress takes the type from the file URL's extension through its default type list (`wp_get_mime_types`) and the icon from the stored file's extension first. The media module stores the type its allowed types give the file name's extension, so they differ for a file URL that does not end in the file's extension, and for an extension that `quarkword.media.allowed-types` maps to another type than WordPress's default list. |
| D31 | (no longer a difference: the playlist templates are added to the footer at `wp_footer` priority 0, so they print before the image lightbox's overlay whenever it was added, as in WordPress) |
| D32 | (no longer a difference: a page prints the duotone SVG filters before the image lightbox's overlay, as WordPress's `wp_footer` callbacks of priority 10 print them) |
| D33 | The interactivity directives are not processed on the server: tab panels carry no `hidden` and accordion toggles no `aria-expanded` (nor do closed accordion panels carry `hidden`), and a navigation's submenu toggles keep `aria-expanded="false"`, so without JavaScript every panel shows; the button-only search's button keeps its `aria-label`, `aria-controls` and `type="button"` and its input its `tabindex="-1"`; a playlist track's screen-reader text keeps "Play"; and an interactive Query's router region (`data-wp-router-region`) adds no `core/router` `url` state, queues no `wp-interactivity-router-animations` style and prints no router loading bar (`wp-interactivity-router-loading-bar`) in the footer. WordPress processes them while it renders the page (`wp_interactivity_process_directives`), so every tab panel is `hidden` until the view module shows the active one, each submenu toggle loses the `aria-expanded` its directive binds to a value the server does not know, the button-only search's button loses its `aria-label`, `aria-controls` and `type` and its input its `tabindex` the same way, a playlist track's screen-reader text is emptied (its `data-wp-text` binds a state value the server does not know), and a router region sets `core/router` `url` to the page's own address, queues the animation style and prints the loading bar's `<div>` at the end of the page (`wp_footer`). To be retired when the interactivity module processes the directives. |
| D34 | A gallery of attached media shows the images of a post only when the viewer may read that post (not a draft or a private post of another author) and, when the post has a password, the request gave it; otherwise it renders nothing. WordPress lists the attached images of any post the context names, so a protected post's images show in a loop without its password. QuarkWord reads them as the `[gallery]` and `[playlist]` shortcodes, the footnotes block (D15) and featured images (D16) read theirs. |
| D35 | Through `the_content`, a block attribute holding a number beyond the double range (`1e400`) is written `null` when the block-hooks pass re-serialises the post, and the block's other attributes are kept (blocks-render's D5, lib-wp-blocks's D11): a lightbox image keeps its lightbox, and a gallery of attached media its images. WordPress cannot encode the number, so that pass drops every attribute of the block: the image renders without its lightbox and the gallery as an empty static one. `do_blocks` alone gives the same output as WordPress. |
| D36 | A post title `level` that PHP does not read as the integer 0 or as an integer from 1 to 6 renders the default `h2`; WordPress writes the tag name it gets (`<h7>`, `<h-1>`, and `<h0>` for `"0"` or `0.0`). |
| D37 | The post blocks that show something of the post their context names (the post title, read more, the excerpt, the post date, the avatar of its author, the post author, author name and author biography blocks, the post terms, and the breadcrumbs of a post) read it through the viewer's visibility, so a post the viewer may not read (a draft, another author's private post, a post of another site), or an id that is not a positive integer or that names no post, shows nothing: the post date links a literal date to an empty `href` (its own date comes from the `core/post-data` source, which reads the post as WordPress's source does: "Block binding sources"). WordPress reads any post: the title of the global post linked to it, read more with its title and link, the excerpt of any post, a private post's or a draft's included, the post date's link, the avatar, name and biography of any post's author, the terms of any post (a private post's among them), and the breadcrumbs trail of any post; its post date source refuses a post the viewer may not read. For the post date's link, WordPress also links a literal date to the global post when the context id is `0`, `"0"`, `""` or `false`, and reads digits after white space (`" 7"`) as that post for the link; QuarkWord writes an empty `href` there. The post terms block of WordPress also reads `" 7"`, `"7 "`, `"+7"`, `"7.0"` and `7.5` as post 7. As a security deviation, the post navigation link on an attachment's page whose parent the viewer may not read writes an empty previous link; WordPress names that parent (its title and link). |
| D38 | A post date `datetime` that `strtotime` reads but that is not one of the ISO 8601 or MySQL date-time forms lib-php-date's `StrToTime` reads (a relative text such as `tomorrow`, a zone abbreviation, one-digit fields, a NUL inside the text) has no date text, and under the format `human-diff` reads as the Unix epoch (`57 years ago`); WordPress formats the date PHP reads (`tomorrow` is the next midnight). A text PHP cannot read either has no text, and reads as the epoch under `human-diff`, in both. |
| D39 | An avatar `userId` that is negative, written with a fraction or an exponent (`1.5`, `1.0`, `1e30`), or text other than 1 to 18 ASCII digits naming a number above 0 (`" 1"`, `"1e0"`, `"00"`, `"-0"`), counts as absent, so the context post's author is shown; an `author` query variable of that kind names no user, so nothing is written (the avatar and the three post author blocks). WordPress takes the absolute integer value of such a `userId` (`-5` shows user 5 with an empty name, `1.5` user 1, `"00"` or `1e30` no user, so the default image), and of a negative `author` variable, and reads any other `author` text as an e-mail address, whose hash it sends to Gravatar; its post author blocks write such a variable as an author with an empty name, except numeric text PHP reads as a user id (`" 2"`, `"2 "`, `"+2"`, `"2.0"`; `"1e0"` is user 1), which names that user; for a negative variable (`-2`) the post author block shows the absolute id's avatar (user 2's) beside the empty name. A value the type's schema refuses (`"2abc"`, `true`) is dropped in both. |
| D40 | A post whose author was deleted keeps no author (the database clears the post's author when the user is deleted), so the post author, author name and author biography blocks and the avatar write nothing for it. WordPress keeps the deleted user's id on the post and writes the post author block with the default avatar (`avatar-default`, no hash) and an empty name, the author name block with an empty name (linked to that id's archive, `/author/`, when `isLink` is set), and the avatar block with the default image and the alt ` Avatar`. |
| D41 | A post featured image style value (`aspectRatio`, `height`, `width`, `scale`, `customOverlayColor`, `customGradient`) that WordPress's `safecss_filter_attr` would drop or change, or that holds a `;` (where safecss ends a declaration), counts as not set: it writes no declaration, an aspect ratio no `width:100%;`, a width no `height:auto;` and a custom gradient no `has-background-gradient` class. WordPress writes each such value as safecss keeps it, with its `;`, so a saved aspect ratio `1";background:url(x)` gives `aspect-ratio:1&quot;;background:url(x);width:100%;`, a custom overlay colour `red;background-image:url(http://e/x.png)` adds an overlay background of the author's choosing, and a dropped value leaves its `;` (`height:1px;;;`). Values safecss keeps whole, quotes and empty declarations included, are written as WordPress writes them. |
| D42 | A post featured image with `useFirstImageFromPost` reads a password-protected post's content only when the request gave that post's password; otherwise it shows the post's featured image, or nothing. WordPress copies the first image of the protected content to any visitor. |
| D43 | A post time-to-read `averageReadingSpeed` that PHP reads as zero (`0`, `0.0`, `-0.0`, a numeric text such as `"0"`, `"0.0"`, `" 0"` or `"-0"`, or a number too small for a double such as `1e-400`) counts as absent, so the default 189 words a minute applies; WordPress stops the page with a division by zero. |
| D44 | Breadcrumbs leave out a post the viewer may not read: an ancestor (a private parent page, for a visitor or a user who may not read it), the post an attachment or another post without hierarchy belongs to, and a posts page named as the `post` type's archive item or as the posts listing's title; the rest of the trail is written. WordPress lists such a post with its prefixed title (`Private: Grand &#038; Co`) and its plain address (`?page_id=…`) to anyone. |
| D45 | (no longer a difference: reserved for the avatar initials name and never used) |
| D46 | A post content block whose context `postId` is a list or an object writes nothing; WordPress stops the page with a fatal error, since PHP refuses such a value as the key of its guard. Likewise the post author and author name blocks write nothing when the context's `postType` is a list or an object, where WordPress stops the page with a type error. No core block provides such a `postId` or `postType`. |
| D47 | A post excerpt `excerptLength` that PHP's `(int)` casts to the largest integer (`9223372036854775807`, a larger integer text such as `"9223372036854775808"`, or `"1e300"`) counts as absent, so the default 55 words apply; WordPress stops the page, since one more than that integer is a float, which its word split refuses with a type error. Floats beyond the range (`1e300`, `1e400`) wrap or become 0 in both. A latest posts list's `excerptLength` is read the same way, for its excerpt and its read-more link. |
| D48 | A post navigation link whose placeholders would grow it past 16 times the length of what it is made of (its label, the adjacent post's title, date and permalink) plus 65,536 characters is left out, so the block writes its wrapper `<div>` without a link. A label holding `%title` many times repeats the title, and one written beside the title holding `%link` repeats the whole link: a label of a megabyte and a long title make a page of gigabytes. WordPress writes such a link whatever its size and fails only when it reaches its memory limit, so a link between the bound and that limit (from about 160 KB up to a few megabytes) is written by WordPress and left out here. Links within the bound are written as WordPress writes them. |
| D49 | A breadcrumbs `separator` whose part before its first `;` `safecss_filter_attr` refuses (one holding an escaped quote or backslash, `&`, `=`, `}`, `/*`, or `(` outside a function it allows such as `var()` or `calc()`) while it keeps a later part adds no separator style, as a separator the filter drops whole adds none. WordPress writes the parts the filter keeps, outside the separator's string, so a saved separator adds a declaration of the author's choosing to the block's `style`: `x";color:red;"` gives `color:red`, `a&b;color:red;x` and `a}b;color:red;x` give `color:red;x"`, and `@(;` gives `"`. A separator whose kept text stays inside its string, cut short at a `;` included (`a;}x{color:red` gives `--separator: "a`), is written as WordPress writes it. |
| D50 | (no longer a difference: reserved and never used; block bindings are blocks-render's D50) |
| D51 | A Query block's `perPage` is capped at `quarkword.blocks.max-query-items` (100 by default), and so are a `perPage` of 0, which takes the site's `posts_per_page` option, and the option itself, whose `-1` lists every post; the query pages with the capped size, so page 2 starts after the first 100, and query-total counts its range by it (`Displaying 1 – 100 of 101`, then `Displaying 101 of 101` on page 2, for a `perPage` of 500). WordPress has no cap: a `perPage` of `100000000000` lists every post. The sticky posts WordPress adds to every page still come on top. A terms query's `perPage` is capped likewise, with a `perPage` of 0 or one PHP reads as 0 (every term) and one whose absolute value does not fit in an integer (`9223372036854775808`, where WordPress stops the page with a `TypeError`); WordPress lists every term, `99999999999` included. A latest posts list asks for that many posts at most too: a `postsToShow` above it, `-1` (every post), a numeric text PHP reads as above it (`"9223372036854775808"`), and a `postsToShow` of 0 whose `posts_per_page` option is above it or `-1`; WordPress lists every post. |
| D52 | A Query pagination numbers block whose window (`midSize` pages on each side of the current page, as WordPress reads it) would hold more than `2 × quarkword.blocks.max-query-items + 1` of the pages (201 by default) links only `max-query-items` pages on each side of the current page; WordPress links every page of its window, so a saved `midSize` of `1e9` over 5,000 pages writes 5,000 links. A window holding fewer pages, however large its `midSize` (a `pages` cap of 5 far below the current page, or 150 pages in all), prints what WordPress prints. |
| D53 | A Query context value of the wrong type counts as absent: an `order` that is a list or an object (posts come newest first), and an `exclude`, `parents`, `categoryIds`, `tagIds` or `taxQuery` term list that is neither a list nor an object (a text, a number or a boolean); and a Query's saved `queryId` that is a list or an object while its saved `enhancedPagination` is `true` (the Query then has no enhanced pagination: no directives, and no block inside turns its client navigation off). WordPress stops the page with a `TypeError` for each. An `order` that is a number or `true` is not one: it is read as WordPress reads it (newest first). A terms query's `include` that is a text, a number or `true` likewise counts as absent (a top-level list), and its `orderBy` that is a list or an object as absent (the terms by id); WordPress stops the page with a `TypeError` for each, while a terms `order` of any type is read as WordPress reads it. |
| D54 | (no longer a difference: reserved and never used; page numbers past PHP's integer are read as WordPress reads them) |
| D55 | (no longer a difference: reserved for Query ids WordPress reads differently and never used; ids are read as WordPress reads them) |
| D56 | (no longer a difference: reserved and never used; pagination links keep the magic-quote backslash as WordPress does) |
| D57 | Whether the site has a published post, which decides if a calendar is drawn, is read from the posts once per request. WordPress keeps it in the `wp_calendar_block_has_published_posts` option, which can be stale (a database changed behind WordPress's back): it then writes an empty `<div class="wp-block-calendar"></div>` with a PHP deprecation notice where QuarkWord writes nothing (or, for a logged-in user, the sentence). |
| D58 | A calendar's custom text or background colour that holds a `;`, or a brace outside a quoted string, counts as absent (no declaration, no `has-text-color` or `has-background` class); WordPress writes it into the table's `style` attribute as it is, so `red;x:y` adds the declaration `x:y`, and `red;` is written `color:red;`. |
| D59 | A query title `level` that PHP does not read as an integer from 0 to 6 renders the default `h1`, as post titles do (D36); WordPress writes the tag name it gets (`<h7>`, `<h-1>`, `<h10>` for `"1e1"`, `<h9223372036854775807>` for `"1e19"`). A term name `level` other than the integer 0 that PHP does not read as an integer from 1 to 6 renders the default `p` likewise, where WordPress writes `<h0>` for `"0"`, `"-0"` and `1e400`, and `<h7>`, `<h-1>`, `<h9>`, `<h100>`, `<h10>` for `"1e1"`. |
| D60 | Each id list of a Query context (`exclude`, `parents`, `author`) keeps its first 10,000 distinct ids, and its term lists (`categoryIds`, `tagIds`, `taxQuery`) keep their first 10,000 distinct ids between them, so that a saved list of a megabyte never asks the database for more parameters than one statement takes (about 65,000 on both databases; the taxonomy module also refuses more than 30,000 term ids in one query's clauses, which five full term lists would pass, hence one budget for all of them); an included term list the limit leaves with no id matches nothing, and an excluded one excludes nothing. A terms query's `include` and a latest posts list's `categories` keep their first 10,000 distinct ids too. WordPress writes every id into its SQL. |
| D61 | The term blocks, the categories block and the tag cloud show no term of a taxonomy the viewer may not read (a template part area, a theme, or a taxonomy that is neither publicly queryable nor shown in REST, for a visitor), nor of `nav_menu`, which QuarkWord does not register: a term template listing one, or naming it among others, lists nothing; a term name, count or description of such a term writes nothing; a categories block lists it as a taxonomy without terms (its `no_terms` label, or a dropdown with its first option selected), and `nav_menu` as a taxonomy that is not registered (an empty list, or a dropdown without label or name); a tag cloud writes nothing (in a REST request, its placeholder); an administrator sees template part areas. WordPress lists them to anyone, menu names included, and lists `nav_menu` as a flat taxonomy (`No tags`, `Navigation Menus`, `Select Navigation Menu`). |
| D62 | A terms query's `taxonomy` names a taxonomy only as registered: `CATEGORY`, `Category`, `category ` or `category` followed by a NUL lists nothing. WordPress's MySQL comparison ignores letter case, trailing blanks and NULs, so it lists that taxonomy's terms, flat, since it does not see the name as hierarchical. |
| D63 | An archives week whose first or last second does not fit in PHP's integer under the site's `start_of_week` (a value of `9223372036854775807`, which the option's save filter keeps, or a text such as `1e400` written straight into the database), or whose dates PHP cannot read back (a year of hundreds of billions, as `99999999999999` gives), starts on Sunday, as it does without the option. WordPress stops the page with a `TypeError` or a fatal error when it formats that week's dates. A calendar whose week arithmetic would leave PHP's integers (a `start_of_week` within 7 of either end of them) starts on Sunday too; WordPress warns and writes a header of one weekday. |
| D64 | A categories list or dropdown indents at most 100 levels: a term deeper than 100 levels is indented as one 100 deep (the tabs before a nested `<ul class='children'>` and its `</ul>`, the `&nbsp;` before an option's name), while its option keeps its `level-<depth>` class, so what a list writes grows with its terms. WordPress indents every level, so what it writes grows with the square of the depth: with 256 MB of memory a nested list showing empty categories runs out of memory between 7,000 and 10,000 levels and a dropdown between 2,500 and 3,000 (5,000 to 7,000 and 1,500 to 2,000 with 128 MB), and the block's default nested list, which hides empty categories, between 600 and 1,000 levels (taking about 8 s at 600). QuarkWord lists all of them. |
| D65 | A tag cloud's `smallestFontSize` whose unit (the ASCII letters or `%` after its digits and dots) is longer than 100 letters counts as absent, so the sizes go from 8pt; WordPress writes the unit into every link, so 45 links of a 1 MB unit make a 45 MB page and need about 170 MB of memory, which stops a site at WordPress's usual memory limits. |
| D66 | A calendar month (the block's `month` and `year` attributes under a permalink structure that holds `%year%` and `%monthnum%`, or the request's `year` and `monthnum`) which, after the month's overflow, lies past the whole months of PHP's `mktime` range (before February -292,277,022,657 or after November 292,277,026,596: `mktime` wraps from 5 December 292,277,026,596 and on all of January -292,277,022,657) is not used: the request's month, or the current one, is shown. There PHP's integer timestamp silently wraps and WordPress draws a month of the wrapped year (the year 9223372036854775807 draws March -0001). |
| D67 | (no longer a difference: date links write the year as given, as WordPress does) |
| D68 | (no longer a difference: the block renderer endpoint gives its query string to the renderers, so the calendar reads its `w` as WordPress reads `$_GET['w']`) |
| D69 | A navigation without a usable menu renders the page list on the page view and writes nothing. WordPress, finding no published `wp_navigation` post, creates one titled "Navigation" holding the page list during the page view, even for a visitor (its `post_author` 0), and later page views read it; a QuarkWord page view never writes it. The page shows the same blocks; the difference is the stored post. QuarkWord creates that menu in two places only: the REST route `/wp-block-editor/v1/navigation-fallback`, for a user who may create menus (as WordPress's route does), and the end of an import (import-wxr D70), where WordPress's importer creates none. |
| D70 | A navigation whose `ref` (or `navigationMenuId`) names a published post that is not a `wp_navigation` (a page, a post, a synced pattern, an attachment, or the page's global post when the value is one PHP calls empty: `0`, `"0"`, `""`, false or null) writes nothing. WordPress writes that post's blocks inside the `<nav>`, with its title as the name, so a menu block can show any published post's content where a menu belongs. Unless the post's blocks hold a navigation (WordPress's nesting guard then writes nothing there either), the navigation's own name is counted, the post's submenus set the request's "has submenus" flag (and an interactive navigation queues its script module) and, when it is responsive, its own modal id is taken, as in WordPress; the ids the post's own blocks would take in WordPress (a search block's, for example) are not. A missing post and a menu that is not published behave as in WordPress. |
| D71 | Every post counts as closed to comments, with no comments: QuarkWord stores no comments before the comments module. A post whose comments are open renders nothing for `core/comments` and its blocks, the comment form block, the comments link and the hidden legacy `core/post-comments`, where WordPress writes the comment form (posting to `wp-comments-post.php`), a "No comments" link and the legacy block's form. post-comments-count writes `0` and latest-comments "No comments to show." on both. |
| D72 | The rss block writes nothing, as QuarkWord fetches no outbound feed in this version; WordPress fetches the feed and lists its items, or writes an error notice visitors see when the fetch fails or the feed is empty. A `feedURL` that is the site's own address writes WordPress's notice on both, as no fetch is involved. |
| D73 | loginout's `displayLoginAsForm` for a visitor renders the log-in link, keeping WordPress's `has-login-form` class; the link follows `redirectToCurrent`, where WordPress's form always returns to the current address (its hidden `redirect_to`). QuarkWord signs users in through its identity provider, never through a front-end password form; WordPress prints `wp_login_form` (a form posting a user name and password to `wp-login.php`). The log-out link carries no `_wpnonce`, where WordPress adds a per-user nonce that its `wp-login.php` checks before it signs the user out. |
| D74 | (no longer a difference: reserved and never used; the log-in and log-out links keep WordPress's `wp-login.php` addresses, D73) |
| D75 | (no longer a difference: the core patterns come from the core data and the active theme's patterns from the theme module, and a pattern block renders them as WordPress does) |
| D76 | Without the theme module (`quarkword-theme-qute`), a template part found only as a theme file (`parts/<slug>.html`) renders nothing: the default `TemplatePartFiles` answers none. WordPress renders the file's blocks in the file's area. With the theme module, the active theme's part files render as in WordPress (that module's differences apply): the render parity application has the module, and its default theme run renders WordPress's default theme's header and footer parts from the theme's files as WordPress renders them. A part stored in the database renders as in WordPress, and wins over the file in both. |
| D77 | A site title or site tagline `level` other than the JSON integer 0 that PHP does not read as an integer from 1 to 6 renders the block's default tag (`h1` for the title, `p` for the tagline), as post titles do (D36); WordPress writes the tag it gets (`<h7>`, `<h-1>`, `<h10>` for `"1e1"`, `<h9223372036854775807>`, `<h-9223372036854775808>` for `9223372036854775808`, and `<h0>` for `"0"`, `0.0`, `-0.0` and `1e400`). |
| D78 | The blocks inside a navigation (its own inner blocks), a navigation link and a navigation submenu are rendered once. WordPress renders them twice and keeps the second output, so its work doubles with each level of nesting: a link inside 15 nested links or submenus is rendered 32,768 times. QuarkWord's output differs only where the discarded render leaves a trace: an id from `wp_unique_id` (a search inside a navigation, a link or a submenu, and every such id after it on the page), the first image's `fetchpriority` and the lazy-loading count, the name counter of a navigation nested in them, the order of the script modules when a navigation nested in a navigation's own blocks becomes interactive by them (it queues the navigation's module before the modules of the blocks after it, which WordPress's discarded render queued first), the request's "has submenus" flag that a navigation nested in a navigation stopped by its nesting guard sets (WordPress renders that navigation in the discarded render, so later navigations count as having submenus; QuarkWord renders nothing there), and the submenu colour switch. The discarded render also puts each published synced pattern's blocks into the `core/block`s of the navigation's own blocks, in place of their saved inner blocks, before its nesting guard looks at them; QuarkWord looks into those synced patterns the same way (not under a post template, a comment template or a comments block, which WordPress renders from copies, and not into patterns or template parts), so a navigation they hold stops the navigation as in WordPress. WordPress gives the submenu block colour support for the rest of the request once a submenu with a submenu has rendered, so every later submenu writes its own colours on its item as well as on its list; its discarded render switches that on before the kept one, so the first coloured submenu inside a link or a submenu gets them too. A navigation whose blocks come from a menu (its `ref`) but that also has saved inner blocks, which the editor never saves but an import or hand-edited content can, is a further case: WordPress still renders those inner blocks once and discards them, so their traces show (a nested navigation's "has submenus" flag and the module it queues for later navigations, their styles, names and ids), while QuarkWord never renders them. QuarkWord keeps the switch per request and, before a link or a submenu renders its inner blocks (or writes nothing), switches it on when a submenu among them would: one with a label, that renders, and with an inner block that is a link or submenu with a label that renders, or a block of another kind. It differs only for that other kind of block when it writes nothing (an empty HTML block): QuarkWord switches the support on there, WordPress does not. |
| D79 | On an author archive, a navigation link whose `kind` names another site's per-site capability or level key (`wp_2_capabilities`, `wp_2_user_level`, or `wp_capabilities` and `wp_user_level` on a site other than the first) is never current, so no site's render reads the user's membership of another site. WordPress reads those keys from the network's user meta, so the link is current when the author has a role there. The rendering site's own keys follow its membership as in WordPress. |
| D80 | A navigation submenu inside a navigation with a custom overlay colour (`customOverlayTextColor` or `customOverlayBackgroundColor`), whose saved `style.color` is a text, a number or `true`, writes the overlay colour on its list as if it had no `style.color`. WordPress cannot write the overlay colour into such a value and stops the page with a fatal error. A `style.color` of `false`, null or a list is written into, as in WordPress. |
| D81 | A navigation whose saved `style.typography.fontStyle`, `fontWeight`, `textTransform` or `textDecoration` is a non-empty list or object (nested values included) renders with that value left out: no `has-text-decoration-*` class for a text decoration, no declaration for the others, and the navigation's other supports kept. WordPress's typographic back-compat filter for the navigation stops the page with a fatal error (a type error in `strncmp`) on such a value, even for a navigation that writes nothing; an empty list passes. |
| D82 | A search block whose saved border colour for one side (`style.border.top.color`, `right`, `bottom` or `left`) is a non-empty list or object renders with that side's colour left out; with the button inside (`buttonPosition` `button-inside`), a radius corner (`style.border.radius.topLeft` and the like) saved as an empty list or object is left out of the input, the button and the wrapper. The block's other styles are kept. WordPress stops the page with a fatal error (a type error in `str_contains`) on such a value; an empty side colour writes nothing in both, and an empty corner outside the button writes `Array` in both. |
| D83 | A playlist whose saved waveform colour or gradient (`waveformColor`, `waveformGradient`, `waveformBackgroundColor` or `waveformBackgroundGradient`) holds a back-reference to the whole match of WordPress's pattern (`$0`, `$1`, `\0`, `\1`, `${0}`, `${1}`, or their two-digit forms (`$01`, `\01`, `${01}` and the like)) writes the playlist's first `<figure…>` tag there attribute-escaped. WordPress inserts the waveform player with `preg_replace`, so it writes that tag raw inside the attribute: its quotes end the attribute and the figure's own attributes land on the player element, so content saved by a user without `unfiltered_html` (kses keeps both values) can put an event handler such as `onclick` on that element. When the values' references would write more than the larger of 16 MiB and 64 × the playlist's markup, in characters, each value that would pass that budget is left out whole, with a warning: WordPress builds the expansion however large it is, so a long figure tag and many references run it out of memory (a fatal error). Other back-references and backslashes are read as WordPress reads them. |
| D84 | (no longer a difference: reserved and never used; a term of a taxonomy that is neither publicly queryable nor shown in REST is read for any logged-in member, as in WordPress) |
| D85 | A block context `postId` that is a negative number, or a numeric text of one, naming a post the viewer may not read (for example a draft, a private post, a post of a type that is not publicly viewable (a synced pattern), or a protected post without its password): with a public global post WordPress's `core/post-meta` source passes its checks on the global post and then prints the meta of the post with the positive id. QuarkWord reads a missing post there: `""`, or the default of a key registered for every type (security). A negative id naming a post the viewer may read prints its meta, as in WordPress. Only a context filter or a block that provides `postId` from its own attributes can set such an id; no core block does. |
| D86 | (no longer a difference: reserved and never used) |
| D87 | A `core/post-meta` key that is a PHP integer (`"1"`, or the number 1) and is not registered, or is registered but not shown in REST, for the context's `postType` or for every type: WordPress looks the key up in the type's registrations followed by every type's, merged by `array_merge`, which numbers the integer keys 0, 1, … in that order, so such a key prints its stored value once another integer key shown in REST takes its number (with `"2"` hidden and `"3"` and `"5"` shown, registered for every type in that order, on a post `"1"` and `"2"` print and `"3"` and `"5"` do not). QuarkWord prints an integer key only when that lookup and the key's own registration both allow it, so `"3"` and `"5"` keep the saved value as in WordPress and `"1"` and `"2"` keep it too (security). Only a plugin that registers integer meta keys can meet it. |
| D88 | (no longer a difference: reserved and never used) |
| D89 | (no longer a difference: reserved and never used) |
| D90 | (no longer a difference: reserved and never used) |
