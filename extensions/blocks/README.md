# QuarkWord Blocks

The block types, block renderers, block patterns and pattern categories a QuarkWord application registers, as
WordPress's block type and pattern registries hold them: plain Java and CDI, no database, no REST. The REST API
module serves what is registered here on `/wp/v2/block-types`, `/wp/v2/block-renderer/<name>`,
`/wp/v2/block-patterns/{patterns,categories}` and in the block editor's settings; later modules (block rendering,
themes) read the same registries.

## Installation

```xml
<dependency>
  <groupId>org.quarkword</groupId>
  <artifactId>quarkword-blocks</artifactId>
</dependency>
```

The extension brings `quarkword-core` (for its configuration keys only), `quarkus-arc`, Jackson and the libraries
`quarkword-lib-wp-blocks` (the block parser and serializer) and `quarkword-lib-wp-kses` (WordPress's text-field
sanitizing). It needs no database and reads no site: a renderer is told the post it renders for as an id, if any.
Public API lives in `org.quarkword.blocks`; `org.quarkword.blocks.runtime` is implementation and may change.

## Using it

### Registering block types

A CDI bean implementing `BlockTypeProvider` registers block types. Each is a `BlockType`, built with
`BlockType.builder(name)` or read from a `block.json` file with `BlockType.fromBlockJson(JsonNode)`:

```java
@ApplicationScoped
public class ShopBlocks implements BlockTypeProvider {

    @Override
    public List<BlockType> blockTypes() {
        ObjectNode attributes = JsonNodeFactory.instance.objectNode();
        attributes.putObject("amount").put("type", "number");
        return List.of(
                BlockType.builder("shop/price").title("Price").category("widgets").attributes(attributes).build(),
                BlockType.fromBlockJson(readJson("/blocks/cart/block.json")));
    }
}
```

- A name is `<namespace>/<name>`, each part starting with a lower-case ASCII letter and holding only lower-case ASCII
  letters, digits and dashes (`acme/notice`); anything else is refused with `IllegalArgumentException`
  ("QuarkWord: a block type name is <namespace>/<name> in lower-case letters, digits and dashes: ...").
- `fromBlockJson` reads WordPress's `block.json` keys `apiVersion`, `name`, `title`, `category`, `parent`,
  `ancestor`, `allowedBlocks`, `icon`, `description`, `keywords`, `textdomain`, `attributes`, `providesContext`,
  `usesContext`, `selectors`, `supports`, `styles`, `example`, `variations` and `blockHooks`; other keys are
  ignored, as is a key whose value has another JSON type than the key takes.
- `supports()` is the type's supports tree itself, read only: the same node on every call, which refuses any change
  with `UnsupportedOperationException` (take `deepCopy()` for a tree to change). Renders read it once per block.
- **Asset handles.** `fromBlockJson` also turns the asset keys `editorScript`, `script`, `viewScript`,
  `viewScriptModule`, `editorStyle`, `style` and `viewStyle` (text or a list of text) into the type's handles
  (`editorScriptHandles`, `scriptHandles`, `viewScriptHandles`, `viewScriptModuleIds`, `editorStyleHandles`,
  `styleHandles`, `viewStyleHandles`), named as WordPress's `register_block_type_from_metadata` names them:
  - a handle or module id is kept as written (`"style": "acme-shared"`, `"viewScriptModule": "@acme/view"`);
  - a `file:` path gets a generated name: for a `core/` type `wp-block-<name>`, plus `-editor` for the editor keys,
    `-view` for `viewScript` and `viewStyle` and `-view-script-module` for `viewScriptModule`; for any other type
    the name with its slash as a dash, then the key in dashed form (`acme/box` → `acme-box-style`,
    `acme-box-editor-script`, `acme-box-view-script-module`); after the first place of a list, `-2`, `-3` ... by
    place (`acme-box-style-2`);
  - a number or `true` is a handle in PHP's string form (`5` is `"5"`, `true` is `"1"`, `1.5` is `"1.5"`; D1);
  - what PHP calls empty (`""`, `"0"`, `0`, `false`, `null`) gives no handle, nor does a list or object item (D2);
    each keeps its place in the numbering;
  - for a `core/` type, the item at the first place of `style`, `editorStyle` and `viewStyle`, when it gives a
    handle, is the block's own `wp-block-<name>`, `-editor` or `-view`, whatever it names; later items are kept
    (`"style": ["wp-block-page-list", "x"]` on `core/page-list-item` gives `wp-block-page-list-item` and `x`);
  - a `core/` type whose file sets no `style` or no `editorStyle` (missing or `null`) gets `wp-block-<name>` or
    `wp-block-<name>-editor`, as WordPress registers them for every core block.

  Nothing is read from the files (D3); WordPress registers the stylesheets and scripts themselves, which this module
  does not. A theme-dependent `wp-block-<name>-theme` handle is not added to the types. The builder sets handles with
  its setters; they are empty by default.
- As WordPress's
  `block_type_metadata_settings` filter does, a set (not null) legacy `supports.color.__experimentalDuotone` gives
  `supports.filter.duotone` its PHP truthiness when that is not set yet (a `filter` that is not an object becomes one);
  a type built with the builder is not migrated.
- The getters give WordPress's defaults for what is not set (`title` and `description` `""`, `apiVersion` 1, empty
  lists and objects; `icon`, `category`, `parent`, `ancestor`, `allowedBlocks`, `textdomain` and `example` as
  `Optional`). Every JSON node handed out is a copy.
- **Order.** Providers are read by `order()` (lower first; the default is 1000), then by bean class name, so the
  registration order is stable although CDI hands beans out in no order; a provider's types keep their list order.
  The registries read the providers once, when the application starts; a `@Dependent` provider is destroyed right
  after.
- **Start-up refusals** (`IllegalStateException`, the application does not start): a type registered twice
  ("QuarkWord: the block type <name> is registered more than once"), as WordPress's `register_block_type` refuses
  it.

### Renderers

A CDI bean implementing `BlockRenderer` makes the type it names dynamic (rendered on the server):

```java
@ApplicationScoped
public class PriceRenderer implements BlockRenderer {

    @Override
    public String blockName() {
        return "shop/price";
    }

    @Override
    public String render(BlockRenderContext context) {
        return "<p class=\"price\">" + escape(context.attributes().path("amount").asText()) + "</p>";
    }
}
```

`BlockRenderContext` carries the type's name, the block's attributes (the prepared ones with their declared defaults,
copied in and out, so a renderer cannot change the caller's node), the post the block is rendered for as an
`OptionalLong`, the rendered inner content (`content()`, the saved HTML with the inner blocks rendered in place, or
`""` when the renderer's `skipInnerBlocks()` is true, WordPress's `skip_inner_blocks`), the block context the block
receives from its ancestors (`blockContext()`) and the block instance (`block()`, WordPress's `WP_Block`, present when a
render pipeline renders the block). `BlockInstance` is how renderers and block filters read one block while it renders:
its name and type, the prepared attributes, its context and the available context, the parsed block, its inner blocks
and content. Its `render()` and `render(dynamic)` are `WP_Block::render`: an instance a render pipeline handed out
renders itself again through that pipeline (the `quarkword-blocks-render` module), and any other instance throws
`UnsupportedOperationException`. A renderer answering `null` counts as the empty string. Without a render pipeline the
renderer's HTML is served as it is: the registered type's supports add no classes or styles to it (the `quarkword-blocks-render` module applies
them).

`BlockRendering` renders one parsed block (`render(parsedBlock, postId)`) as WordPress's `render_block` does;
`renderServingRest(parsedBlock, postId)` renders it as the answer of a REST request (the block renderer endpoint's),
which a render pipeline tells the renderers through `RenderContext.servingRest()`;
`renderServingRest(parsedBlock, postId, query)` also gives the REST request's query string, which the renderers read
through `RenderContext.queryParameter(name)` (the default bean ignores it). The
default bean renders directly: a dynamic block through its renderer with the declared non-null defaults it lacks, the
inner blocks rendered in place as its content, and any other block as its saved HTML with the inner blocks rendered in
place; no filters, no context, no asset bookkeeping. It keeps one WordPress answer every application gives: a block of
a registered type whose `metadata.blockVisibility` is exactly `false` renders as `""` (its renderer still runs),
whatever its supports say, and an unregistered block is never hidden. The `quarkword-blocks-render` module replaces the bean with
WordPress's full pipeline. Two renderers for one name stop the application at start-up ("QuarkWord: two block
renderers for <name>").

A renderer whose type no provider registers is **inactive**: it is never called, `isDynamic(name)` is false and
`renderer(name)` is empty, so its block renders as WordPress renders a block of an unregistered type (its saved
HTML). The application starts and logs one INFO line naming every such renderer, sorted: "QuarkWord: <n> block
renderers are inactive because their block types are not registered: <name>, <name>". This is how renderers whose
types come from an optional data artifact stay harmless when the artifact is absent.

### The attributes supports add

`BlockTypeRegistry.attributes(type)` (and `BlockSupports.attributes(type)` without the registry) answers a type's
attributes as WordPress's block type registry does: the declared attributes in their order, then `lock` and
`metadata` (objects) unless declared, then the attributes the type's supports add, in the order WordPress's block
supports add them and each only when the attribute is not there yet: `align` (`align`); `className`
(`customClassName`, on unless false); `backgroundColor`, `textColor` and `gradient` (`color`); `fontSize` and
`fontFamily` (`typography.fontSize`, `typography.__experimentalFontFamily`); `borderColor` (`__experimentalBorder`
or its `color`); `layout` (`layout` or `__experimentalLayout`); `ariaLabel`; `anchor`. `style` is added at the slot
of the first support that wants it (colour, typography, the experimental border, then position, spacing, dimensions,
duotone and background, after `layout`) and last by `customCSS` (on unless false), so `customCSS: false` drops it only
when no other support wants it. `border`, `shadow`, `background`'s other keys and the rest of `filter` add none. A type
whose supports turn `autoRegister` on marks each declared attribute of a simple type (string, number, integer,
boolean) without `source` and whose `role` is not `local` with `autoGenerateControl: true`. A support is on when it is
`true`, an object or a list (WordPress's test for most supports). The colour keys (`color.text`, `color.background`,
`color.gradients`, `color.link`, `color.button`, `color.heading`) and the typography keys are read with PHP's
truthiness instead, as WordPress reads them: `false`, `0`, `0.0`, `""`, `"0"`, an empty list or object and `null` are
off, anything else (`1`, `"x"`, `[1]`) is on. A key above them that is a list holds none of them, so `"color": []`
turns the text and background colours on, as `"color": {}` does. WordPress's shadow support replaces a declared `style` or
`shadow` attribute's schema with its bare one; QuarkWord keeps the declared schema.

What each support adds is data, `block-support-attributes.json` beside `BlockSupports`, recorded from WordPress 7.1.3
and registered as a native-image resource. Every QuarkWord type is registered at start-up, so every type gets the
attributes of its supports (WordPress gives them to the types registered before its block supports are set up and
only `lock` and `metadata` to a later one; rest-wp-v2 D50).

### Patterns and pattern categories

A `BlockPatternProvider` bean registers `BlockPattern`s (`BlockPattern.builder(name, title, content)` with
`description`, `viewportWidth`, `inserter`, `categories`, `keywords`, `blockTypes`, `postTypes`, `templateTypes`
and `source`; an absent optional is a property the pattern does not set) and a `BlockPatternCategoryProvider` bean
registers `BlockPatternCategory`s (`name`, optional `label` and `description`). Both are read by `order()` then class
name like the type providers, once, at start-up. A pattern or category registered again under the same name
**replaces** the earlier one where it stood, as WordPress's pattern and category registries do (types refuse
duplicates instead). A pattern's markup may be given as a supplier (`BlockPattern.builder(name, title, supplier)`),
asked each time the markup is read, as WordPress produces a theme pattern's markup when it is read; its viewport width
is any 64-bit integer, as PHP's are. The list properties (`categories`, `keywords`, `blockTypes`, `postTypes`,
`templateTypes`) are `HeaderList`s, the values with the keys of WordPress's PHP arrays, so a list with a gap prints
as an object keyed by the kept places (`{"0":"a","2":"b"}`); the builder takes a list (keys 0 to n-1) or a
`HeaderList`.

Patterns and categories that depend on the current site, such as its active theme's, come from `SitePatternSource`
beans (`patterns()`, `categories()`, `order()`: the core patterns 0, a theme's 100), which the registries ask on every
call, by order then class name, so each site sees its own. A source answers immutable lists computed per installed
theme and keeps nothing of a site. The registries merge them as WordPress's registries hold them after `init`:
1. the sources' patterns in order, a name an earlier source registered skipped (WordPress skips a theme pattern whose
   name is taken: the core's comes first);
2. then the providers' patterns, as a plugin's registered on `init`: a name already there replaced where it stood, a
   new one at the end;
3. the categories: the providers' (the core categories first), then the sources', a name registered again replaced
   where it stood.

`BlockPatternRegistry.all()`/`find(name)` and `BlockPatternCategoryRegistry.all()` answer what is registered for the
caller's site, in registration order; outside a site they answer for the default theme. A lookup by name asks each
source's `find` in turn (a source answers from its own index; the default scans its list).

This module registers no pattern itself: WordPress's core patterns come from the core-blocks module with the core
data (a `SitePatternSource` of order 0), a theme's from the theme module, and no pattern is ever loaded from
wordpress.org (rest-wp-v2 D52). The module registers WordPress's 21 core pattern categories
(`CoreBlockPatternCategories`, order 0, so they come first), by name and label in WordPress's order, with
descriptions written by QuarkWord; with the core data, the core-blocks module replaces them in place with WordPress's
labels and descriptions (rest-wp-v2 D53):

| Name | Label | Description |
|---|---|---|
| `banner` | Banners | Large sections that open a page or carry one message. |
| `buttons` | Buttons | Buttons and calls to action. |
| `columns` | Columns | Layouts in several columns. |
| `text` | Text | Mostly text. |
| `query` | Posts | Lists and grids of posts. |
| `featured` | Featured | Patterns chosen to stand out. |
| `call-to-action` | Call to action | Sections that ask the reader to act. |
| `team` | Team | People and their roles. |
| `testimonials` | Testimonials | Quotes from customers and readers. |
| `services` | Services | What a business offers. |
| `contact` | Contact | Ways to get in touch. |
| `about` | About | An introduction to the site or its people. |
| `portfolio` | Portfolio | Work to show. |
| `gallery` | Gallery | Images in groups. |
| `media` | Media | Audio and video layouts. |
| `videos` | Videos | Video layouts. |
| `audio` | Audio | Audio layouts. |
| `posts` | Posts | Lists and grids of posts. |
| `footer` | Footers | The bottom of a page: links and site details. |
| `header` | Headers | The top of a page: site title and navigation. |
| `navigation` | Navigation | Menus and site navigation. |

### Resolving nested patterns

`PatternResolver.content(pattern)` (an `@ApplicationScoped` bean over the pattern registry; `new
PatternResolver(lookup, maxResolvedBlocks)` for a resolver over any lookup) answers a pattern's content as WordPress
lists it: the registered markup parsed as it is (its surrounding whitespace kept), the nested `core/pattern`
references resolved, and the whole written again in WordPress's canonical block form (attribute JSON re-encoded,
empty blocks in the void form, the text between a parent's blocks kept).

Resolution walks the blocks depth first. A `core/pattern` block whose `slug` is text PHP does not call empty (`""`
and `"0"` are) is replaced by the blocks of the pattern registered under that name (its markup trimmed), themselves
resolved; one naming no registered pattern, or without a slug, stays where it is, as does one whose attribute JSON
does not parse. A reference to a pattern already being expanded further up is removed. The pattern whose content is
resolved is not itself on that chain, so a pattern that refers to itself has that reference expanded once, and only
the reference inside the inserted copy is removed; A → B → A likewise inserts A's blocks once inside B's. When the
inserted pattern has exactly one top-level block, that block's `metadata` gains `patternName` (the slug), `name` (the
title) and, when the pattern has them, `description` and `categories` (as registered), each sanitized as a text field
(a falsy `"0"` title or description skipped); the block's own metadata keeps its place and what the pattern does not
set. Without categories of the pattern's, the block's own `metadata.categories` is sanitized the same way, value by
value with its keys kept (a list or an object), a number or `true` as one text; a number reads as WordPress reads it
back from the markup it wrote: a whole number below 1e17 as an integer of its shortest digits (`1.0` is `"1"`, `1e15`
is `"1000000000000000"`), any other as PHP casts a float, with 14 significant digits (`1e17` is `"1.0E+17"`,
`0.30000000000000004` is `"0.3"`). For the same reason a negative zero in an inserted block's attributes is written
`0`.

Unlike WordPress, the work is bounded, in two ways, each logged once at WARN naming the pattern:

- once `quarkword.blocks.max-resolved-blocks` blocks have been inserted into one pattern's content (10 000 by
  default), the remaining references are left as they are ("Block pattern <name>: nested patterns are left
  unresolved after <n> inserted blocks (quarkword.blocks.max-resolved-blocks)"); nested references fan out, so a
  pattern holding 500 references to a pattern of 500 paragraphs stops at the bound instead of inserting 250 000
  blocks;
- wherever the patterns and blocks would nest deeper than the block parser reads (1024 levels, the chain of patterns
  being expanded counted with the blocks), the remaining references are left as they are too ("Block pattern <name>:
  nested patterns are left unresolved deeper than 1024 levels"); a chain 200 patterns deep resolves. Markup beyond the
  parser's own limits is answered as registered, with a warning.

Each pattern's markup is parsed once per resolution, so the work is linear in the blocks inserted; a cycle of any
length is removed without a stack overflow.

## Configuration

Run time; checked at start-up with the other `quarkword.*` keys (an unknown `quarkword.blocks.*` key fails the
start).

| Key | Default | Meaning |
|---|---|---|
| `quarkword.blocks.max-resolved-blocks` | `10000` | How many blocks the nested patterns of one pattern may insert when its content is resolved; the later references are left unresolved and one warning is logged. WordPress has no such bound. A negative value fails the start. |
| `quarkword.blocks.max-query-items` | `100` | The most items a block query may ask for (posts per page, posts to show, terms per page, numbers): larger, negative "all" and unbounded requests are cut to this. Between 1 and 10 000; another value fails the start ("quarkword.blocks.max-query-items must be between 1 and 10000, not <n>"). WordPress has no such limit. Nothing reads it yet: the block renderers that query will. |

## Differences from WordPress

Each current row is pinned by a test of `BlockTypeAssetsTest` and listed in
`runtime/src/test/resources/known-differences.txt`.

| Label | Difference |
|---|---|
| D1 | A number or `true` in an asset key of a `block.json` is a handle in PHP's string form (`5` → `"5"`, `true` → `"1"`); WordPress keeps the PHP value in the type's handle list, so its REST answer shows `5` and `true`. Handles are text here. |
| D2 | A list or object item in an asset key is skipped (it keeps its place in the numbering); WordPress stops with a fatal `TypeError` while registering the type. A malformed `block.json` should not stop the application. |
| D3 | A `file:` path is named without reading the file: a script whose `.asset.php` is missing still gets its handle, and so do the stylesheet paths of a `core/` type (WordPress's own core block files name none); WordPress registers no handle for either. |
| D4 | (no longer a difference: reserved and never used) |

## Limits

- The block types, renderers and the providers' patterns and categories are per application, not per site: every
  site of a network sees the same, as WordPress's plugins register them network-wide. Only the `SitePatternSource`
  patterns and categories differ by site: the core patterns, which follow the active theme's `core-block-patterns`
  support, and the active theme's.
- WordPress's core block types and their renderers are not registered here (rest-wp-v2 D50, D51); an application
  registers what its editor needs. Nor are its core patterns: the core blocks module registers them with the core data
  (rest-wp-v2 D52). The core pattern categories are (D53).
- A type's attributes under its supports follow WordPress 7.1.3's recorded block supports; a support WordPress adds
  later needs a new entry in `block-support-attributes.json`.
- `fromBlockJson` names the handles of a `block.json`'s assets but loads and registers none of their files.

## Decisions

- No core dependency beyond the configuration keys and no database: a renderer's post is an `OptionalLong`, so the
  module's tests need no database and the block rendering and theme modules can use it freely.
- Registration order is provider `order()` then class name, since CDI has no order; types refuse duplicates
  (WordPress's `register_block_type` does), patterns and categories replace in place (WordPress's registries do).
- The attributes supports add come from recorded data, not code, so every support is covered rather than
  `className` and `style` alone.
- Pattern resolution is bounded (`max-resolved-blocks`, the parser's depth) because the fan-out of nested references
  is exponential; WordPress has no bound.
