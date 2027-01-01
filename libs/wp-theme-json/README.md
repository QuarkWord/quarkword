# quarkword-lib-wp-theme-json

WordPress's theme.json for plain Java: documents of the four origins (default, blocks, theme, custom) are migrated to
the latest schema, sanitised as WordPress constructs them, merged as its resolver merges them, and written into the
global stylesheet, the front end's `global-styles` items, the block editor's global styles entries and the
`@font-face` rules of `wp-fonts-local`, with the output of WordPress 7.1.3, odd cases included. It covers
`WP_Theme_JSON` (construction, `merge`, `get_data`, `get_stylesheet`, `remove_insecure_properties`), the resolver's
origin builders (`WP_Theme_JSON_Resolver`), `wp_get_global_stylesheet`, the global styles content filter, fluid
font sizes and the font face resolver and printer. The library reads nothing: the caller passes JSON text or Jackson
`JsonNode`s and plain values (the registered block types, `sanitize_title`, the theme's file URIs), and gets text,
`JsonNode` copies and small records back. Documents and values are immutable and thread-safe, with no global state;
the notices WordPress raises (`_doing_it_wrong`, `wp_trigger_error`) come back as data, never logged. Every entry
point runs without regular expressions, and trees of any depth are read without recursion on their depth (details
under [Performance and safety](#performance-and-safety)). Dependencies: `quarkword-lib-wp-style-engine` (background
images, kebab case), `quarkword-lib-wp-kses` (`safecss_filter_attr`, `esc_attr`, `esc_url_raw`, `wp_strip_all_tags`),
`quarkword-lib-wp-formatting` (`sanitize_html_class`) and `jackson-databind`.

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
  <groupId>org.quarkword.lib</groupId>
  <artifactId>quarkword-lib-wp-theme-json</artifactId>
</dependency>
```

Package `org.quarkword.lib.wpthemejson`, automatic module name `org.quarkword.lib.wpthemejson`.

## Usage

### A resolver's chain

How a global styles resolver uses it. Everything the library would read in WordPress is the caller's: the registered
block types, `sanitize_title` (`sanitizeTitle`),
the text of `wp-includes/theme.json` as an `Optional` (`coreThemeJson`), the theme's
files, the user's global styles post, the theme's file URIs (`themeFileUri`, WordPress's `get_theme_file_uri`), the
customizer CSS (`customizerCss`) and the style queue (`queued`).

```java
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.quarkword.lib.wpthemejson.*;

ObjectMapper json = new ObjectMapper();

// Once per set of registered block types; sanitizeTitle is WordPress's sanitize_title.
ThemeJsonEnvironment environment = ThemeJsonEnvironment.of(
        List.of(new BlockTypeData("qw/card", json.readTree("{\"root\": \".qw-card\"}"), null, List.of())),
        sanitizeTitle);

// What the caller read: the theme's theme.json and the user's styles as a user saved them.
String themeJson = """
        {"version": 3,
         "settings": {
           "color": {"palette": [{"slug": "ink", "color": "#1a1a2e", "name": "Ink"}]},
           "typography": {"fontFamilies": [{"slug": "body", "name": "Body",
             "fontFamily": "Qw Sans, sans-serif",
             "fontFace": [{"fontFamily": "Qw Sans", "src": ["file:./assets/fonts/qw-sans.woff2"]}]}]}},
         "styles": {"blocks": {"qw/card": {"color": {"text": "var:preset|color|ink"}}}}}""";
String saved = """
        {"version": 3, "isGlobalStylesUserThemeJSON": true,
         "styles": {"color": {"background": "#fffdf5"}}}""";

// On a save or import by a user without unfiltered_html: WordPress's content filter (empty where it fails).
String postContent =
        GlobalStylesFilter.filter(environment, saved, false).orElse("");

// The origins (coreThemeJson: the text of wp-includes/theme.json), merged in WordPress's order.
ThemeJson core = ThemeJsonOrigins.core(environment, coreThemeJson);
ThemeJson blocks = ThemeJsonOrigins.blocks(environment);
ThemeJson supports = ThemeSupportsData.toThemeJson(environment, Map.of(), true);
ThemeJson theme = ThemeJsonOrigins.theme(
        environment, ThemeSources.of(Optional.of(themeJson), Optional.empty(), Optional.of(supports)));
Optional<String> overCap = PhpArrays.decode(postContent).value().flatMap(environment.limits()::check);
ThemeJson user = overCap.isPresent()
        ? environment.create(json.readTree("{\"version\": 3}"), Origin.CUSTOM) // rejected: log overCap
        : UserOriginGuard.apply(
                UserContent.read(environment, postContent).data());
ThemeJson merged =
        ThemeFileUris.resolve(ThemeJsonOrigins.merged(core, blocks, theme, user, Origin.CUSTOM), themeFileUri);

// A page: the items of the global-styles element, then the font faces element.
CallerFacts facts = new CallerFacts(true, true, false); // a block theme with a theme.json
List<String> items = GlobalStylesheet.frontParts(merged, facts, customizerCss, true, queued::contains)
        .parts();
String fonts = FontFaces.element(FontFamilies.fromSettings(merged.settings(), themeFileUri));

// wp_get_global_stylesheet(): the variables, the styles and the preset classes.
String stylesheet = GlobalStylesheet.of(merged, Set.of(), facts).css();
```

With WordPress 7.1.3 the content filter stores
`{"version":3,"styles":{"color":{"background":"#fffdf5"}},"isGlobalStylesUserThemeJSON":true}`; `items` holds the
global stylesheet without the block rules, then one item per styled block node, here
`:root :where(.qw-card){color: var(--wp--preset--color--ink);}`; `fonts` is `<style class="wp-fonts-local">`, a
line feed, the rule `@font-face{font-family:"Qw Sans";font-style:normal;font-weight:400;font-display:fallback;`
`src:url('<theme URI>/assets/fonts/qw-sans.woff2') format('woff2');}` (one line), a line feed, `</style>` and a line
feed; and `stylesheet` holds `--wp--preset--color--ink: #1a1a2e;`,
`body{background-color: #fffdf5;` and `.has-ink-color{color: var(--wp--preset--color--ink) !important;}` among
the core data's rules.

- **Block types.** `BlockTypeData` holds what `WP_Block_Type` holds for theme.json: the name, `selectors`,
  `supports` and the style names of `block.json`. The environment derives each block's selectors from them, in
  registration order; `withRegisteredStyles` adds the block style registry's names, which the style partials extend
  (`Partials.registrations(...).registry(...)`). Build the environment after the theme's partials are registered, as
  WordPress fills its block metadata once.
- **The theme origin.** `ThemeSources` takes the active theme's `theme.json` text, its parent's when the active theme
  is a child, the supports document (`ThemeSupportsData.toThemeJson`, with `hasThemeJson` false for a theme without
  one, which adds the `default*` switches and the supports' tools), the style variation files
  (`StyleVariations.list`, child then parent, both scopes) for their block style partials, and the registry's style
  data. Decode a file yourself with `ThemeJsonFiles.decode` to report WordPress's JSON warning with its path.
- **The user origin.** `GlobalStylesFilter.filter` is what WordPress runs on every save of a user without
  `unfiltered_html`; `UserContent.read` reads the stored post as WordPress reads it (`UserContent.SEEDED_CONTENT` is
  the content WordPress writes into the post it creates); `UserDataLimits.check` and `UserOriginGuard.apply` are
  QuarkWord's (D1, D2) and belong where the user origin is read, so imported and unfiltered saves are covered too.
- **Documents.** `ThemeJsonEnvironment.create(data, origin)` is WordPress's constructor; `ThemeJson.merge` returns a
  new document and changes neither side, so one core origin can be shared by every site; `rawData()`, `settings()`
  and `data()` return copies.
- **Stylesheets.** `ThemeJson.stylesheet(types, origins, options)` is `get_stylesheet`; `GlobalStylesheet` composes
  it as WordPress's callers do: `of` (`wp_get_global_stylesheet`), `frontParts` (the inline items of the front end's
  `global-styles`, with the block chunks of `core/` blocks only when their style handle is queued under on-demand
  loading), `blockChunks` and `editorEntries` (the editor's `isGlobalStyles` entries: variables, preset classes and
  styles when not empty, then the custom CSS). `DuotoneRoot.css` gives the `:root` rule for the duotone presets the
  rendered blocks used, and `Variables.resolveStyles` the `resolve-variables` view of the styles. `merged` is always
  the merged data of every origin with `ThemeFileUris.resolve` applied (`Variables.resolveStyles` reads it
  unresolved, as WordPress does).
- **Theme file links and the editor's duotone entries.** `ThemeFileUris.links(data, themeFileUri)` is
  `get_resolved_theme_uris`: the `name`, `target` and `href` of each theme file reference `resolve` resolves, in its
  order (the root's, then each block's in the data's order); every `file:./` is removed before the theme file is
  asked for and the URL is escaped as `esc_url_raw` escapes it. `DuotoneRoot.allPresetsCss(merged)` and
  `allPresetFilters(merged)` give the block editor's duotone entries, which cover every preset of every origin, in
  table order (a later preset of the same filter id in the earlier one's place); the variable keeps the slug as
  written, the filter id is its kebab case, and colours that are not a list give no colour.
- **Block style variation instances.** `VariationInstanceCss.css` writes the stylesheet of one instance
  (`is-style-<name>--<n>`) that WordPress adds to `block-style-variation-styles`: the variation rebuilt as a document
  of the `blocks` origin, the instance registered for the block type for that call only, written for the `styles`
  type with the `custom` origin as the stylesheet's origins, variations included, root layout rules skipped, every
  rule scoped to `.is-style-<instance>`. Variations of the variation's inner blocks never print (WordPress's origin
  constructor removes them before the merged data is read), so the block style registry affects an instance only
  through its own name. Fluid font sizes read the site's settings given as `siteSettings`; `Result` carries the
  notices of the instance's document and of its rules.
- **Fonts.** `FontFamilies.fromSettings` reads the merged settings' families of every origin (WordPress's font face
  resolver) and `FontFamilies.fromVariations` the theme's style variations' families (the Site Editor's second
  element); `FontFaces.element` prints the `wp-fonts-local` element, and `FontFaces.write` also returns the notices
  for the faces WordPress drops. `themeFileUri` is called once for each `src` text starting with `file:./`, with that
  prefix removed, and for nothing else.
- **Warnings.** `ThemeJson.warnings()`, `UserContent.Read.warnings()`, `GlobalStylesheet.Css`, `Parts` and
  `EditorEntries`, `FontFaces.Result` and `FluidTypography.Result` carry WordPress's notices and QuarkWord's cap
  warnings for the caller to log.

`null` arguments throw `NullPointerException`, except parameters documented as optional (the node and site settings
of `FluidTypography.fontSizeValue`, `StylesheetOptions`' scope, root selector and site settings, the selectors and
supports of a `BlockTypeData`). No JSON shape throws: a value of any type in any place gives WordPress's answer, or,
where WordPress stops with a PHP error, the reading of D4. A caller's function (`sanitizeTitle`, `themeFileUri`) is
called as WordPress calls its own and may throw.

## WordPress mapping

| QuarkWord | WordPress |
|---|---|
| `ThemeJsonEnvironment.of(blocks, sanitizeTitle)` | the registered block types and `sanitize_title`, which `WP_Theme_JSON` reads from globals |
| `ThemeJsonEnvironment.withRegisteredStyles(stylesByBlock)` | `WP_Block_Styles_Registry`'s style names per block type |
| `ThemeJsonEnvironment.withLimits(limits)`, `limits()` | none: QuarkWord's caps on user data (D2) |
| `ThemeJsonEnvironment.metadata(name)`, `metadata()`; `BlockMetadata` | `WP_Theme_JSON::get_blocks_metadata()` and one of its entries |
| `ThemeJsonEnvironment.create(data, origin)` | `new WP_Theme_JSON($data, $origin)` |
| `ThemeJsonEnvironment.empty()` | `new WP_Theme_JSON()` |
| `BlockTypeData(name, selectors, supports, styleNames)` | a `WP_Block_Type`'s `name`, `selectors`, `supports` and `styles` names |
| `Origin`, `Origin.key()`, `Origin.of(name)` | the origins `default`, `blocks`, `theme`, `custom`; an unknown name is `theme` |
| `ThemeJson.rawData()` | `get_raw_data()` |
| `ThemeJson.origin()` | the `$origin` the document was constructed with |
| `ThemeJson.merge(incoming)` | `merge($incoming)`, on a new document |
| `ThemeJson.settings()` | `get_settings()` |
| `ThemeJson.data()` | `get_data()` |
| `ThemeJson.styleNodes(includeBlockStyleVariations, excludeBlockNodes)`, `StyleNode` | `get_style_nodes()` (with core's block-node filter when `excludeBlockNodes`) and one node |
| `ThemeJson.settingNodes()` | `get_setting_nodes()` |
| `ThemeJson.stylesheet(types, origins, options)` | `get_stylesheet($types, $origins, $options)` |
| `ThemeJson.stylesForBlock(node)` | `get_styles_for_block($block_metadata)` |
| `VariationInstanceCss.css(environment, blockName, instance, ...)`, `Result` | the stylesheet of one instance |
| `ThemeJson.warnings()` | none: what QuarkWord's caps read as absent |
| `StylesheetType` | the `$types` names `variables`, `styles`, `presets`, `base-layout-styles`, `custom-css` |
| `StylesheetOptions` | the `$options` `scope`, `root_selector`, `include_block_style_variations`, `skip_root_layout_styles`, `base_layout_styles`, plus core's block-node filter, the `disable-layout-styles` support and `wp_get_global_settings()` |
| `ThemeJsonSchema.migrate(data, origin)`, `LATEST` | `WP_Theme_JSON_Schema::migrate()`, the latest schema version 3 |
| `ThemeJsonFiles.decode(text)` | a theme file read as the resolver reads it (`wp_json_file_decode`) |
| `PhpArrays.decode(text)` | `json_decode($text, true)` and `json_last_error_msg()` |
| `PhpArrays.isList`, `hasIndexZero`, `isEmpty`, `isSet`, `toPhpString` | `array_is_list`, `isset($v[0]) \|\| empty($v)`, `empty`, `isset`, `(string)` |
| `PhpArrays.canonical(value)` | none: the shape `json_encode` gives, for comparisons |
| `PhpJson.encode(value, flags)`, `Flag` | `json_encode($value, $flags)` as WordPress calls it, with any of `JSON_UNESCAPED_SLASHES`, `JSON_HEX_TAG` and `JSON_HEX_AMP` (`false` as empty) |
| `ThemeJsonOrigins.core(environment, coreThemeJson)` | `WP_Theme_JSON_Resolver::get_core_data()` |
| `ThemeJsonOrigins.blocks(environment)` | `WP_Theme_JSON_Resolver::get_block_data()` |
| `ThemeJsonOrigins.theme(environment, sources)`, `ThemeSources` | `WP_Theme_JSON_Resolver::get_theme_data()` and what it reads |
| `ThemeJsonOrigins.merged(core, blocks, theme, user, upTo)` | `WP_Theme_JSON_Resolver::get_merged_data($origin)` |
| `ThemeSupportsData.editorSettings(supports)` | `get_classic_theme_supports_block_editor_settings()` |
| `ThemeSupportsData.toThemeJson(environment, supports, hasThemeJson)` | the theme supports part of `get_theme_data()` (`WP_Theme_JSON::get_from_editor_settings()` and the classic theme defaults) |
| `UserContent.read(environment, postContent)`, `Read` | `WP_Theme_JSON_Resolver::get_user_data()` for a post with that content |
| `UserContent.SEEDED_CONTENT` | the content of the user's global styles post WordPress creates |
| `ThemeFileUris.resolve(merged, themeFileUri)` | `WP_Theme_JSON_Resolver::resolve_theme_file_uris()` |
| `ThemeFileUris.links(data, themeFileUri)`, `Link` | `WP_Theme_JSON_Resolver::get_resolved_theme_uris()` |
| `StyleVariations.list(environment, child, parent, childPrefix, parentPrefix)`, `StyleVariation`, `VariationFile` | `WP_Theme_JSON_Resolver::get_style_variations()` for both scopes |
| `Partials.registrations(variations, alreadyRegistered)`, `Registrations`, `PartialStyle` | `wp_register_block_style_variations_from_theme_json_partials()` |
| `GlobalStylesheet.of(merged, types, facts)`, `Css` | `wp_get_global_stylesheet($types)` |
| `GlobalStylesheet.frontParts(merged, facts, customizerCss, onDemand, queued)`, `Parts` | the `global-styles` inline items `wp_enqueue_global_styles()` leaves |
| `GlobalStylesheet.blockChunks(merged, facts)`, `BlockChunk` | the per-block items of `wp_add_global_styles_for_blocks()` |
| `GlobalStylesheet.editorEntries(merged, facts)`, `EditorEntries`, `EditorStyle` | the `isGlobalStyles` entries of the block editor settings' `styles` |
| `CallerFacts(blockTheme, hasThemeJson, disableLayoutStyles)` | `wp_is_block_theme()`, `wp_theme_has_theme_json()`, `current_theme_supports('disable-layout-styles')` |
| `DuotoneRoot.css(merged, usedSlugsInOrder)` | `WP_Duotone::output_global_styles()` |
| `DuotoneRoot.allPresetsCss(merged)`, `allPresetFilters(merged)`, `PresetFilter` | the duotone entries of the block editor settings' `styles` |
| `Variables.resolveStyles(merged)` | the `styles` of `wp_get_global_styles()` with the `resolve-variables` transform |
| `FluidTypography.fontSizeValue(preset, nodeSettings, siteSettings)`, `Result` | `wp_get_typography_font_size_value()` |
| `FluidTypography.valueAndUnit(raw, coerceTo, rootSize, units)` | `wp_get_typography_value_and_unit()` |
| `FluidTypography.computedFluidValue(args)`, `FluidArgs` | `wp_get_computed_fluid_typography_value()` |
| `CustomCss.process(css, selector)` | `WP_Theme_JSON::process_blocks_custom_css()` |
| `InsecureProperties.remove(environment, data, origin, canEditCss)` | `WP_Theme_JSON::remove_insecure_properties()` |
| `InsecureProperties.isSafeDeclaration(property, value)` | `WP_Theme_JSON::is_safe_css_declaration()` |
| `GlobalStylesFilter.filter(environment, content, canEditCss)` | `wp_filter_global_styles_post()` on unslashed content (`false` as empty) |
| `UserOriginGuard.apply(userOrigin)` | none: QuarkWord's guard (D1) |
| `UserDataLimits`, `defaults()`, `none()`, `check(userData)` | none: QuarkWord's caps (D2) |
| `FontFamilies.fromSettings(mergedSettings, fileUri)` | `WP_Font_Face_Resolver::get_fonts_from_theme_json()` |
| `FontFamilies.fromVariations(themeScope, fileUri)` | `WP_Font_Face_Resolver::get_fonts_from_style_variations()` |
| `FontFaces.write(families)`, `css(families)`, `element(families)`, `element(result)`, `Result` | `wp_print_font_faces($fonts)` (`WP_Font_Face`) |

### Options and defaults

| Setting | Default |
|---|---|
| `StylesheetOptions.defaults()` | no scope, the root styles on `body`, every rule, no block style variations, the document's own settings |
| `ThemeJsonEnvironment.of(...)` limits | `UserDataLimits.defaults()` |
| `UserDataLimits.maxSpacingScaleSteps` | 2,000,000 steps (`DEFAULT_MAX_SPACING_SCALE_STEPS`) |
| `UserDataLimits.maxPresetsPerList` | 1,000 items in one preset list of the user's styles (`DEFAULT_MAX_PRESETS_PER_LIST`) |
| `UserDataLimits.maxDepth` | 64 nested arrays in the user's styles, the document counting as one (`DEFAULT_MAX_DEPTH`) |
| `UserDataLimits.none()` | every cap off (0), as WordPress reads; a negative cap is refused |
| `FluidTypography.DEFAULT_ROOT_SIZE`, `DEFAULT_UNITS` | 16, `rem`, `px`, `em` |

## Behavior worth knowing

All of it is WordPress's behavior, reproduced on purpose:

- **Merging.** Objects merge key by key and lists index by index, so a child's list item inherits the keys of the
  parent's item at the same position (`postTypes` included). Preset lists per origin, `spacing.units` and background
  images are replaced whole (block elements' too, while root elements and variations merge key by key); spacing
  sizes are recomputed from every origin's scale.
- **The `default*` gates.** A theme preset whose slug is a default preset's is dropped while the node's (or else the
  root's) `defaultPalette`, `defaultGradients`, `defaultFontSizes`, `defaultSpacingSizes`, `defaultDuotone`,
  `defaultAspectRatios` or `shadow.defaultPresets` is truthy (`"false"` and `[1]` count; a node's `null` is read as it
  is, without falling back to the root). Only incoming `theme` presets are filtered, whatever the document's origin;
  slugs compare strictly, and a theme preset without a slug is dropped only when default slugs exist. A theme font or
  spacing size without a name takes the default's name.
- **`get_data`.** `appearanceTools` replaces the 22 tools when all of them are set to any value; the true ones go and
  the others stay. Keys are sorted as PHP sorts array keys, except for the key sets of D6.
- **Construction.** Ten top-level keys survive the schema filter, `templateParts` among them. A viewport breakpoint
  the document drops also drops every style of that viewport.
- **`blockGap: false` is support.** The gap rules read `settings.spacing.blockGap` with `isset`, so `false` writes the
  same rules as `true`; only `null` (core's value) or no value gives the fixed fallbacks.
- **Gaps.** An object gap with different `top` and `left` prints its two-value form in `margin-block-start` too.
- **Selectors.** A block whose root selector has two parts gives element selectors with two spaces after the commas
  of the second part. A block that declares `selectors` loses the feature selectors of `__experimentalSelector`. A
  scalar `selectors.root` is the selector as its PHP text (`5`, `1`).
- **Custom CSS.** A part of a block's `css` without `&` is glued to the selector (`a{b:c}` on `.wp-block-x` gives
  `.wp-block-xa`); an element's `css` prints once per node, so `&:hover{...}` on a link that also has a `:hover` style
  prints a second time with `:hover:hover`. Nothing in custom CSS is checked or escaped.
- **Presets.** The preset origins print in the order given (`Origin.values()` is WordPress's default, `blocks`
  included); an item without a value takes no position. A background gradient alone prints `background-image`, and
  joins an image.
- **Root selector.** `root_selector` moves only the root style node and a setting node on `body`; it drops the root
  padding variables, `html{min-height}` and the base layout rules, and glues the root `css` to it.
- **Theme origin.** A style partial's styles are overridden by the theme's shared and block variation of the same
  name, and what a block type's own override added is kept for the block types listed after it. A theme without a
  `theme.json` keeps its partials; one whose `theme.json` does not decode or has no `version` loses them, as the
  document without `version` is emptied. A variation's title is its file name when the title is PHP-empty (`""`, `0`,
  `"0"`, `false`, `[]`).
- **Front-end items.** For a block theme the customizer CSS is appended trimmed, after a line feed only when it is
  not `""` or `"0"`. A first item that is empty or `"0"` registers no `global-styles` at all. An item holding
  `</style>` raises a notice and loses the tags from its first `<style` to its last `</style>`, then is trimmed.
- **`resolve-variables`.** `var(a)var(b)` is one reference named `a` (a fallback reaches the last `)` of its run of
  non-space characters), names are not trimmed, and the theme's `file:./` URIs stay unresolved.
- **Fonts.** Every origin's families print, the user's after the theme's, duplicates included; a face's own family
  name is replaced by the family's. A source with a query string or an extension other than woff2, woff, ttf, eot or
  otf is left out without a notice, so a face can print without `src`; `data:` sources come first, then the last URL
  per extension. An object `fontVariationSettings` is written with no separator between pairs; `font-display` is
  matched case-sensitively. No face, no element.
- **Undecodable text.** Text is decoded as `json_decode($text, true)`: 511 nested containers decode and 512 do not, a
  lone surrogate escape and a byte order mark are undecodable, `1e999` is infinity (which makes the content filter's
  encoding fail, so it stores empty content), and the warnings carry PHP's messages.

## Differences from WordPress

`src/test/resources/wp-parity-skip.txt` lists each row, and `KnownDifferenceLabelsTest` checks that the two list the
same rows. D1, D2, D3, D6 and D7 have no oracle case, so each is a `none` line.

| Label | WordPress | QuarkWord | Why |
|---|---|---|---|
| D1 | prints the user's values as stored: its content filter keeps a value whose first `;`-separated part is safe (`red;}body{display:none` adds a page-wide rule), saves by users with `unfiltered_html` keep everything, and font family names and sources print unescaped inside the `@font-face` rule and `url('...')` | `UserOriginGuard.apply`, where a caller applies it to the user origin, drops a preset item holding `;`, `{`, `}` or `</` anywhere, and removes every other settings value or key and every style value holding one (a single `;` ending a value, after trailing whitespace, only ends its own declaration: it is tolerated and the value kept as stored, as WordPress prints it); custom CSS (`css`) is removed only when it holds `</`; a user face `src`, or a `fontFamily` whose name printed in `@font-face` (its first comma-separated part, quotes trimmed) holds `'`, `)`, `"` or `\`, is removed too, and so is a `fontFamily` or other face descriptor with an unclosed quote or a `\` (quoted names such as `"Qw Sans", serif` and settings such as `"liga" 1` are kept). Theme, default and blocks documents are returned unchanged | security |
| D2 | accepts any size of user data, or runs out of memory | caps on by default and off with `UserDataLimits.none()` (parity runs): a spacing scale of more than 2,000,000 steps is read as absent with a warning (any origin), and `check` rejects user styles with a preset list of more than 1,000 items or more than 64 nested arrays, naming the path | resource limits |
| D3 | works on UTF-8 bytes | strings are UTF-16: invalid UTF-8 cannot reach the library; a lone surrogate in a `JsonNode` or in text that is not JSON becomes U+FFFD where lib-wp-kses works on the text (the font face text, the content filter's checks) and stays as it is elsewhere; a lone surrogate escape in JSON text is undecodable, as in PHP | Java strings |
| D4 | stops with a PHP fatal or type error on some shapes (listed below) | reads the shape as absent and goes on: the rest of the document is read and printed as WordPress would without it | PHP fatal errors are not copied |
| D5 | (no longer a difference: reserved and never used) | | |
| D6 | orders `get_data` keys with PHP's sort, which compares some key sets inconsistently (`"01"`, `"0x1A"` and `"1 "` among free `custom` keys), so the order depends on the sort's steps | a stable sort with PHP's key comparison; every consistently ordered key set matches | not reproducible without PHP's sort |
| D7 | `resolve-variables` on some large hostile style values (about half a megabyte holding many unclosed `var(`) stops at PCRE's backtrack limit and leaves the value unchanged; on others its scan is only slow | resolves the references it finds; the scan is linear, and so are the replacements unless many distinct references name a defined variable | PCRE limits |
| D8 | (no longer a difference: reserved and never used) | | |

The shapes of D4, each read as absent (a list or object where WordPress reads text, a scalar where it indexes):
- block types: a `selectors.root` that is a list or object or an `__experimentalDuotone` list (WordPress cannot list
  the block metadata at all), a feature, sub-feature or `filter.duotone` selector that is a list or object;
- construction: a spacing scale that is not an array (left as it is, no sizes), an array unit, a string size, an
  array slug, an increment of 0 for `*` with steps above, shared or block variation data that is not an array;
- merge: a preset list or settings group that is not an array, a text, number or `true` preset in a theme font or
  spacing size list (no name taken), a text default preset (skipped in the name lookup), a spacing scale of an origin
  that is not an array (adds nothing);
- `get_data`: text, number and `true` presets, array or object slugs, a `null` or `false` preset left last for its
  slug (dropped);
- origins: an `__experimentalStyle` that is a text, number or boolean, a spacing style that is not an array beside a
  block gap default, a list or object as a partial's slug, as its title without a slug or among its block types,
  non-empty theme variation overrides or style data that are not arrays; a text item in `editor-font-sizes` is kept
  as it is;
- styles: a text preset item and a list slug (skipped), a list or object `css` on a node whose custom CSS prints, an
  array where a selector, a value or a CSS text is read, a text where the stylesheet reads keys, a text item in a
  `color.duotone` preset list;
- user data: a scalar style node, a preset item that is a string, an array where `remove_insecure_properties` or the
  filter reads a text;
- fonts: a text `typography` settings group, a face that is not an object or list, a family whose `fontFamily` is a
  list or object or whose `fontFace` is a text, number or `true` (the family is skipped), a list `src` entry (kept;
  the face is then dropped with WordPress's notice), a variation's `theme` families that are not a list or object.

## Security notes

- **Theme files are trusted, as in WordPress.** Theme, default and blocks documents print byte for byte, whatever
  they hold: a value such as `red;}body{display:none`, a selector or custom CSS ending the style element.
- **WordPress's content filter is weak, and copied.** `GlobalStylesFilter` keeps what WordPress keeps: a value whose
  first `;`-separated part is safe passes whole, a style node holding `css` is kept whole for a user who may edit CSS
  (`edit_css`; its pseudo classes and viewports are still checked), and saves by users with `unfiltered_html` skip
  the filter entirely. Run `UserOriginGuard.apply` on the user origin when it is read (D1), after
  `UserDataLimits.check` (D2). A user style value with an unclosed quote (`red'`) passes WordPress's filter and the
  guard alike and, as in WordPress, swallows the later rules of the one-line stylesheet.
- **Font texts print unescaped.** WordPress prints font family names and font file URLs unescaped inside the
  `@font-face` rule and `url('...')`, so a `'`, `)`, `"` or `\` in them can end or open a string and break the rule;
  theme files print as they are, as in WordPress, while the user-origin guard (D1) also drops a user's font source
  or family whose face name holds one of these characters, and a face descriptor with an unclosed quote or a `\`.
  Only `wp_strip_all_tags` is applied to the faces' text.
- **`</style` must be escaped by the printer.** The stylesheets come back as WordPress stores them; WordPress's HTML
  API rewrites `</style` when it prints the element, so the caller that inlines a stylesheet must escape it too.
- **Theme file URIs.** `themeFileUri` sees only `file:./` references (with every `file:./` removed); background image
  URLs pass through `esc_url_raw`, font sources do not.

## Performance and safety

- No `java.util.regex` anywhere in the main code (a test enforces this): JSON decoding, selector splitting, custom
  CSS, `var()` references and fluid sizes use hand-written scanners. Trees of any depth (100,000 levels in the tests)
  are decoded, copied, migrated, constructed, merged, viewed with `data()`, written as custom variables, filtered,
  checked against the caps and encoded without recursion on their depth.
- Every entry point is linear in its input, or `n log n` where WordPress sorts; output that is larger than the input
  by nature (a selector list repeated in every rule, a large spacing scale) is linear in the output. The one
  exception is `Variables.resolveStyles`: like WordPress, it replaces each reference over the whole value, so a value
  holding many distinct references to defined variables costs one pass per reference; references that change
  nothing, unknown ones included, and repeats of one reference cost nothing more. A self-referencing custom value
  grows with each repeat, as in WordPress, where it ends at PHP's memory limit: a caller bounds the input. WordPress
  7.1.3's REST routes never ask for this view (its global styles routes take no `resolve` argument), so no QuarkWord
  route calls it.
- Hostile-input tests run within 10 seconds each, at least eight times the time measured on a development machine,
  and allocate less than 200 bytes per input character plus 10 MB (per input and output character where the output
  dwarfs the input): a 4 MiB theme.json with 3,000-entry palettes for 20 blocks, a `settings.custom` path of 511
  nested containers (512 are undecodable), a tree built in code 100,000 levels deep, a selector list of 100,000
  parts, a megabyte of block custom CSS with over 50,000 `&`, a spacing scale of 1,000,000 steps (constructed and
  written; WordPress never finishes that stylesheet), a font family with 10,000 faces, a 4 MiB user post, the
  content filter on hostile styles and style values of 60,000 `var()` references (unknown, distinct or repeated).
- Documents, environments and values are immutable and thread-safe: one core origin merged into 100 theme chains on
  8 threads gives each chain the bytes a fresh core gives and stays unchanged; every tree returned is a copy.
- The environment caches the schemas of documents without block style variations (at most three), keyed by their
  viewport keys; nothing else is cached.

## Parity testing

`mvn verify -Pwp-parity` (needs `php` 8.4 and network) downloads the pinned WordPress 7.1.3 release into
`.cache/wp-source/`, unpacks it under `target/wp-release/`, and boots it without a database in one `php` process per
session, the theme and the user's global styles post given in memory. It compares migration, construction, the
merge, the origin builders, style nodes and selectors, fluid sizes, the stylesheet writer with its options, the
callers' compositions, block style variation instance stylesheets, the content filter, `remove_insecure_properties`
and the font faces with WordPress on
QuarkWord's own test themes (`src/test/php/wp-content/themes/qwtj-*`), WordPress's default themes read from the
release, the cases in `src/test/resources`, and generated input: schema-shaped documents, "type chaos" documents
giving each position a value of another type, hostile user styles, style variation file sets, font families and
faces, custom CSS, selector lists, the stylesheet's options and block style variation data on core blocks (sessions
with and without fluid typography and viewport breakpoints). Differences are shrunk to a small input and written to
`target/wp-parity-failures.json`; the run also fails below a pinned minimum of 7,900 comparisons. A run ends with
lines such as `lib-wp-theme-json generated: 4463 cases in 57 runs` and
`lib-wp-theme-json parity: 7995 cases, 7916 comparisons, 0 differences`; the variation instances end with
`lib-wp-theme-json variation instances: 480 cases (478 printing, 176 with inner variations), 1440 comparisons,
0 differences` (the stylesheet, the notices and the merged variation WordPress holds) and fail below their own
minimum of 1,400 comparisons. No WordPress output, core data or default
theme file is committed: every expected stylesheet, settings tree and font face text is WordPress's answer at test
time. See `testing/wp-oracle`.

## Source policy

Written from a prose description of WordPress's observable behavior and from WordPress's output. WordPress runs as a
test oracle; no WordPress code, data, regular expression or comment is copied (QUARKWORD-SPEC.md §13).
