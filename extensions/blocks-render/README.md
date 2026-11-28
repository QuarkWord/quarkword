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
  `responsive-embeds` and `align-wide` (true), `appearance-tools` and `disable-layout-styles` (false),
  `content-width` (unset), `stylesheet` (`quarkword`), `block-theme` (false).
- `quarkword.blocks-render.script-debug` (default false) is WordPress's `SCRIPT_DEBUG`.

## Source policy

`src/main/resources/org/quarkword/blocksrender/classic-global-settings.json` is WordPress 7.1.3's
`wp_get_global_settings()` and `wp_get_global_styles()` for a classic theme without theme.json, dumped from a WordPress
boot by `runtime/src/test/php/dump-settings.php`. Its values originate in WordPress's `wp-includes/theme.json` and the
core blocks' `block.json` files (GPL-2.0-or-later); they are configuration data copied for fidelity, and the file's
`about` member names the source. No WordPress code is in this module.

## Differences from WordPress

None yet; each rendering task adds its rows here as `D1`, `D2`, ... in landing order.
