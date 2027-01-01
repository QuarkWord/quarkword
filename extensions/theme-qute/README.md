# QuarkWord Theme Qute

Installed themes for QuarkWord sites, read as WordPress reads them, the template WordPress would choose for each
front-end request, and the page WordPress prints from it: the document, its head, the body and the footer. A theme is
a directory with a `style.css` whose header comment names it, packaged in a jar or kept in a directory on disk. Its
Qute files print the page through the Qute API, and its patterns, pattern categories and block styles are registered
for each site it is active on.

## Installation

```xml
<dependency>
  <groupId>org.quarkword</groupId>
  <artifactId>quarkword-theme-qute</artifactId>
</dependency>
```

The extension brings `quarkword-core`, `quarkword-persistence`, `quarkword-front` (the front-end request a template
is chosen for), `quarkword-blocks-render` (the block-hooks pass over templates and patterns, the template-part files
it reads through this module, the template tags the Qute API prints, and the blocks module's pattern registry),
`quarkword-posts` and `quarkword-taxonomy` (the stored templates and template parts), `quarkword-global-styles` (each
site's theme.json data, which this module feeds with the installed themes' files) and `quarkword-lib-wp-theme-json`,
`quarkword-lib-wp-kses` (the header sanitising and the escaping of printed values), `quarkword-lib-wp-formatting` (the
texturized description and title), `quarkword-lib-wp-html` (the skip link), `quarkword-lib-php-url`, the Quarkus HTTP
layer and Qute (`quarkus-qute`), which renders a theme's Qute files. The core blocks module (`quarkword-core-blocks`)
renders the template-part block; with this module beside it, the block also finds the active theme's part files.

## Using it

Add the dependency and put a theme under `src/main/resources/META-INF/quarkword/themes/`:

```
src/main/resources/META-INF/quarkword/themes/
  my-theme/
    style.css                 the header comment: Theme Name, Version, Template (for a child theme), ...
    quarkword-theme.json      optional: what WordPress's functions.php would declare (below)
    theme.json                optional: WordPress's theme.json, kept as written
    qute/index.html           Qute templates, each standing for the PHP template of its name (qute/single.html
                              for single.php), page templates with a header among them
    qute/document.html        optional: the document around a Qute template (its head, body and footer)
    patterns/hero.html        block patterns, the header in a leading comment (hero.qute.html: written in Qute)
    templates/index.html      a block theme's templates (or block-templates/)
    parts/header.html         a block theme's template parts (or block-template-parts/)
    assets/...                style sheets, scripts, fonts and images, served as they are
    screenshot.png            optional
```

With one theme installed it is every site's theme. With more, name the default in `application.properties`:

```properties
quarkword.theme.default=my-theme
```

Each site then uses the theme its `stylesheet` option names (below). The build checks every theme, so a theme that
is not valid never reaches a running application. QuarkWord never runs a theme's PHP: an `index.php` only counts as
present (see below), and what a theme's `functions.php` would declare goes into `quarkword-theme.json`.

### Installing themes

Themes are found when the application is built, in two kinds of theme root:
- the folder `META-INF/quarkword/themes/` of the application (its `src/main/resources`) and of each dependency. A jar
  holding that folder is read whether or not it has a Jandex index, so a theme can ship as a plain jar. Its files are
  read from the class path, also in a native executable;
- each directory listed in `quarkword.theme.directories`. Its files are read from disk when the application runs, at
  the place the build found them. In development mode (`quarkus dev`), a file or a folder added to, removed from or
  renamed in the directory or any folder under it (a new theme folder included) restarts the application, as an edit
  of a file the build found does; the restart indexes and checks the themes again. In any other mode the directory's
  themes and files are those the build found: a file or a theme added later is never used, and each Qute file is read
  once, when a page first uses it.

Each root is read as WordPress reads `wp-content/themes`:
- A sub-directory with a `style.css` is a theme, named by its directory (the stylesheet). One without is a group: its
  sub-directories with a `style.css` are themes named `group/theme`. Directories whose name starts with a dot, and
  `CVS`, are skipped, at the top of the root as in WordPress and inside a group too (D7).
- Themes are listed in the byte order of `<stylesheet>/style.css`, so a non-ASCII name comes after every ASCII one
  that shares its start.
- The `Template` header names the parent theme, matched with its case: the directory of that name in the same root
  when it holds `index.php` or `qute/index.html`, then the one of that name beside the theme in its group under the
  same rule, then any installed theme of exactly that name.
- A theme without a parent needs `templates/index.html`, `block-templates/index.html`, `index.php` or
  `qute/index.html`. Only the presence of `index.php` counts; QuarkWord never reads a PHP file.
- A theme is a block theme when it or its parent has a `templates/index.html` or `block-templates/index.html` file.
  Its templates and parts are in `block-templates` and `block-template-parts` when its own directory has either,
  else in `templates` and `parts`.
- The screenshot is the first of `screenshot.png`, `.gif`, `.jpg`, `.jpeg`, `.webp` and `.avif` in the theme's own
  directory; a child theme does not show its parent's.
- A theme's files are its regular files, except those with a path segment starting with a dot (`.git/config`,
  `assets/.env`). A symbolic link is followed only when its target is inside the theme (for a theme directory, inside
  the root); any other link is left out, with a warning in the build log (D7).

The build fails on a broken theme with WordPress's message and the place of the theme's `style.css` (D2):
- "The parent theme is missing. Please install the "x" parent theme.";
- "The theme defines itself as its parent theme. Please check the Template header.";
- "The "x" theme is not a valid parent theme." (the parent has a parent of its own);
- "Template is missing. Standalone themes need to have a templates/index.html or index.php template file. Child
  themes need to have a Template header in the style.css stylesheet.";
- "Stylesheet is missing." (a directory holding neither a `style.css` nor a theme).

It also fails on a `theme.json` that is not a JSON object, on a stylesheet installed in two places, on a theme past
the build's bounds (more than 20,000 files and directories, more than 32 directory levels, or a `theme.json` or
`quarkword-theme.json` over 4 MiB), and when the default theme is not clear (below); all of these are D2. Only the
first 8,192 bytes of a `style.css` are read, whatever its size.

The build warns, and goes on, about a `theme.json` or a style file under `styles/` (a name ending in `.json`) that
decodes to an object without a `version` (or with a `null` one): "`<theme>/theme.json`: no "version"; WordPress reads
it as empty, so its settings and styles are not used." WordPress reads such a file silently as holding nothing. It
also warns about two installed themes whose stylesheets give one `wp_theme` term slug (`my-theme` and `My-Theme`):
WordPress looks a theme's term up by that slug, so the saved templates, template parts and global styles of both are
filed under one term and one of them never finds its own.

The build also warns, once per font face source of a `theme.json` or a style file under `styles/`, about a source
WordPress leaves out of the font faces it prints (not a `data:` URL, and an extension other than woff2, woff, ttf, eot
or otf, read as PHP's `pathinfo` reads the whole text, so a query string defeats it): "`<theme>/theme.json`: font face
source "<src>" has no extension WordPress reads (woff2, woff, ttf, eot, otf); WordPress leaves it out". The source is
quoted with line feeds, carriage returns and tabs written `\n`, `\r`, `\t` and every other control character (below
U+0020, DEL, U+0080 to U+009F, the line and paragraph separators) as `\uXXXX`, so a theme file cannot forge log lines.

### File headers

`org.quarkword.theme.FileHeaders.read(bytes, headers)` is WordPress's `get_file_data`, the reader of the header comment
in a theme's `style.css` and in a pattern file. `headers` maps each key to the header name to look for
(`"Name" -> "Theme Name"`); the answer holds every key, in the same order, with `""` for a header that is missing.

- Only the first 8,192 bytes are read. A header after them is missing, and a header line that crosses the limit is cut.
- CR and CRLF line ends read as LF.
- A header starts a line, after an optional `<?php` or `<?` (with spaces or tabs before it) and any run of spaces,
  tabs, `/`, `*`, `#` and `@`. Its name matches ignoring ASCII case and is followed directly by `:`.
- The value is the rest of the line, cut at the first `*/` or `?>` together with the whitespace before it, then
  trimmed. A value of exactly `0` right after the colon (`Version:0`) reads as empty, as in WordPress.
- Only the first matching line counts, also when its value is empty.
- A UTF-8 byte order mark before the header name at the start of a line hides that header.
- Values are read as UTF-8. A byte sequence that is not UTF-8 (a Latin-1 byte, or a character cut at the 8,192-byte
  limit) reads as `?`, which is how WordPress's JSON output prints it (D6).

Any input is read without an exception, a 1 MB file in the same time as an 8 KB one.

### Theme style sheet headers

`org.quarkword.theme.runtime.ThemeHeaderValues.of(stylesheet, raw)` takes the headers that `FileHeaders` read for
`ThemeHeaderValues.STYLE_HEADERS` (Theme Name, Theme URI, Description, Author, Author URI, Version, Template, Status,
Tags, Text Domain, Domain Path, Requires at least, Requires PHP, Update URI, in WordPress's order) and gives them as
WordPress's `WP_Theme` does.

- `get()` is the sanitised value of each header:
  - Name and Status keep only `abbr` and `acronym` (with `title`), `code`, `em` and `strong`; other tags are removed and
    their text kept. A Status header that is empty or `0` as written is `publish`; one that held only
    removed tags stays empty.
  - Author and Description keep links (`a` with `href` and `title`) as well; other attributes are dropped.
  - Theme URI and Author URI are sanitised as URLs: `javascript:` and `data:` URLs become empty, a space becomes
    `%20`.
  - Version, Requires at least, Requires PHP and Update URI lose their tags.
  - Template, Text Domain and Domain Path are as written.
- `tags()` is the Tags header split on commas, each tag trimmed and empty ones (and `0`) dropped. The positions of
  the tags are kept, so it is a JSON list when nothing was dropped and an object keyed by position otherwise
  (`{"0":"blog","2":"one-column"}`), as WordPress's REST answer shows it.
- `display()` adds markup: an empty Name shows the theme's directory, the Description is texturized (curly quotes,
  `--` as an em dash), the Author is linked to the Author URI whenever there is one (or reads `Anonymous` when both are
  empty), the Tags are joined with `, ` and the URIs are escaped for HTML.
- A theme whose Name is one of WordPress's bundled default themes' names but that lives in another directory gets
  `/<directory>` appended to its Name.

### The theme declaration: `quarkword-theme.json`

QuarkWord never runs a theme's PHP. What a WordPress theme does in its `functions.php` (theme supports, editor style
sheets, the theme's own style sheets, block styles, pattern categories and block binding sources) a QuarkWord theme
declares in a `quarkword-theme.json` file next to its `style.css`. The file is optional: a theme without it declares
nothing. The build reads and checks it.

```json
{
  "version": 1,
  "compatibleWith": "other-theme",
  "contentWidth": 640,
  "supports": [["post-formats", ["aside", "video"]], ["align-wide"], ["custom-logo", {"height": 100}]],
  "removeSupports": ["core-block-patterns"],
  "editorStyles": ["assets/css/editor-style.css"],
  "styles": [{"handle": "x-style", "src": "style.min.css", "deps": [], "ver": "1.5", "media": "all", "path": true}],
  "blockStyles": [{"block": "core/list", "name": "checkmark-list", "label": "Checkmark", "inlineStyle": "ul{}"}],
  "patternCategories": [{"name": "x_page", "label": "Pages", "description": "Whole pages"}],
  "bindingSources": ["twentytwentyfive/format"]
}
```

| Key | Value | Meaning |
|---|---|---|
| `version` | `1` | The format version. Required. |
| `compatibleWith` | a theme directory name | Another theme whose saved templates, parts and styles apply to this theme. One or two non-empty parts separated by `/`, without `: < > * ? " \|`, and not the theme itself. |
| `contentWidth` | 1 to 100,000 | The content width in pixels. |
| `supports` | list of calls | Each call is `add_theme_support`: a list whose first entry is the feature name and whose other entries are its arguments, in WordPress's shapes (a PHP array is a JSON list or object). |
| `removeSupports` | list of feature names | Each is `remove_theme_support`. |
| `editorStyles` | list of files | Editor style sheets; each adds the `editor-style` support, as `add_editor_style` does. |
| `styles` | list of objects | The theme's style sheets: `handle` and `src` (a file of this theme) are required; `deps` defaults to `[]`, `ver` to the active theme's `Version`, `media` to `all`, and `path` (whether the head may inline the file) to false. |
| `blockStyles` | list of objects | Block styles: `block`, `name` and `label`, and an optional `inlineStyle`; registered while the theme, or a child of it, is active (below). |
| `patternCategories` | list of objects | Pattern categories: `name` and `label`, and an optional `description`; registered while the theme, or a child of it, is active ("Patterns"). |
| `bindingSources` | list of names | Block binding sources QuarkWord provides, by name: only `twentytwentyfive/format` (below). |

A theme's supports are made in WordPress's order, with WordPress's rules for each feature:
1. `core-block-patterns` and `widgets-block-editor`, which every theme has.
2. For a block theme (its own or its parent's `templates/index.html` or `block-templates/index.html`), WordPress's
   block-theme defaults: `post-thumbnails`, `responsive-embeds`, `editor-styles`, `html5` (comment-form,
   comment-list, search-form, gallery, caption, style, script) and `automatic-feed-links`, then `block-templates`.
   Any other theme with a `theme.json` (its own or its parent's) gets `block-templates` alone.
3. The theme's `supports` calls in order, then one `editor-style` for its `editorStyles`; then the same for its
   parent. WordPress loads both themes' `functions.php`, the child's first.
4. The `removeSupports` of the theme, then of its parent, after every call. `editor-style`, `widgets` and `menus`
   are never removed, as in WordPress.

The rules for each call are WordPress's: `post-thumbnails` without arguments is for every post type and wins over any
list, and lists merge without duplicates; `html5` lists are appended, duplicates kept; `post-formats` keeps only
WordPress's formats (not `standard`) at their positions, and a later call replaces an earlier one; `custom-logo` keeps
`width`, `height`, `flex-width`, `flex-height`, `header-text` and `unlink-homepage-logo`, and a later call replaces an
earlier one; for `custom-header` and `custom-background` the first value of each setting wins, and WordPress's defaults
are filled in; `custom-header-uploads` is `custom-header` with `uploads` true. Any other feature stores its arguments
as given, or `true` without arguments.

The block editor gets the editor style sheets of the active theme's `editorStyles`, then of its parent's, when the
theme supports `editor-styles` (a block theme always does; a classic theme declares it besides `editorStyles`, which
adds only `editor-style`): each sheet is looked up as WordPress's `get_theme_file_path` looks it up, the theme's own
file first, then its parent's, so a parent's declared sheet that the child also has is the child's file, at the
child's URL, and one whose name is a directory of the child is left out; a sheet declared twice is given twice
(`ThemeEditorAssets`). A declared sheet must be a file of the declaring theme (the build refuses it otherwise, where
WordPress skips a missing sheet silently). In the editor's canvas the declared block styles' inline CSS goes into the
block library's inline element (`wp-block-library-inline-css`), in the registry's order, whatever block types have
their own style handles, as WordPress's editor does (it loads the block library as one sheet). A theme supporting
`wp-block-styles` gets the link to WordPress's block library theme sheet there (the core file, not served by QuarkWord
yet). The editor registers the declared styles, then the styles of the theme's style partials, each with its label.

The build fails on a declaration it cannot read, naming the file and the JSON pointer of the value at fault
(`<root>/my-theme/quarkword-theme.json: /supports/3/1: ...`):
- text that is not one JSON object, a key that appears twice, or a NUL character in any key or text;
- an unknown key, at any level outside a support's arguments, and a value of the wrong JSON type;
- a `version` other than 1, or none, a `compatibleWith` or `contentWidth` outside the rules of the table, and a binding
  source name that is not `namespace/name` in lower-case letters, digits and hyphens or not one QuarkWord provides;
- a `supports` entry that is not a list starting with a non-empty feature name;
- an argument WordPress stores and then fails on (D5);
- a style `src` or editor style that is not a file of the declaring theme, or that is under `qute/` or a PHP file
  (neither is ever served), and two styles with one handle;
- more than 4 MiB of text, more than 20,000 JSON values, more than 1,000 entries in one list, or lists and objects
  nested more than 64 levels deep.

The calls WordPress answers with a notice store what WordPress stores, and the build log names each with its file and
pointer: `html5` without a list (a text stores nothing; no argument or an empty list stores comment-list,
comment-form and search-form), `post-formats` without a list (stores nothing), and a removal that does nothing.

Block styles are `register_block_style` calls: the theme's, then its parent's; a style declared again for the same
block replaces the earlier one in its place. The styles the theme's style partials register (the files under
`styles/` with `blockTypes`, read by the global styles module) come after them: `ThemeBlockStyles` answers from the
site's block style registry (`ResolvedStyles.blockStyleRegistry()`), the declared styles, then the partials'. A block
type's own `block.json` styles are never registered, as in WordPress. A style partial named as a declared block style
adds its variation instance, and the declared inline CSS still prints. They are the current site's: another site's
theme does not register them, so there a block keeps its saved `is-style-*` class and no CSS comes with it.

A style's `inlineStyle` goes to its block type's generated style handle (`wp-block-list` for `core/list`,
`ns-name-style` for another `ns/name`) only when WordPress's own styles register that handle: it is printed with that
handle, so it prints, once, exactly when a block of that type renders on the page, whatever its style class, on a
block theme's canvas and a classic theme's page alike (in a classic theme's head among the content's styles after
`wp-block-library`). Otherwise it goes to `wp-block-library`, which prints it on every page ("Where styles print"). A
style the theme itself declares under the generated handle is queued after the block styles' CSS is placed, so the CSS
goes to `wp-block-library`, as in WordPress. When the theme itself queues a block type's generated handle that
WordPress's own styles register (such as `wp-block-paragraph`), that handle prints with the type's declared block
styles' CSS on every page, a block of the type rendered or not, as WordPress attaches the CSS when it places the block
styles. The text is printed as written, as `wp_add_inline_style` prints it. A declaration holds inline CSS only:
WordPress's `style_handle` and `style_data` arguments of a block style have no counterpart.

In WordPress a child's `functions.php` may define a function its parent guards with `function_exists`, and so
replace what the parent registers there. QuarkWord runs no theme PHP, so both declarations register what they list,
the child's first: a block style or pattern category the parent declares under a name the child declared takes the
parent's value, as when both themes' `functions.php` register it. A child takes a parent's support away only with
`removeSupports`.

QuarkWord runs no theme PHP, so a theme cannot register a binding source of its own; it declares, by name, one that
QuarkWord implements for it. `twentytwentyfive/format` (label `Post format name`), what WordPress's default theme
registers, gives the format name of WordPress's global post (each post template item's own post; at the top level of a
page the main query's post, the first one on a list page): `Link`, `Quote` and the other formats' English names, and
`""` for a format WordPress does not know. It gives nothing, so the saved text stays, for a standard post (no format,
`standard`, `0`), a post type without formats, no global post, and while neither the active theme nor its parent
declares the source. In a Qute theme's `{#loop}` each post is the global post while `{post.content}` prints, as in
WordPress's loop around `the_content()`.

### The active theme

Each site's active theme is the installed theme its `stylesheet` option names, with that theme's parent, as WordPress
reads the `stylesheet` and `template` options:
- The option must be a text naming an installed theme exactly (with its case, and `group/theme` for a theme in a
  group). Anything else (no option, a number, a list, an empty text, a name no installed theme has) gives the default
  theme (`quarkword.theme.default`), and the option is left as stored (D1).
- The parent is always the theme's own (its `Template` header). A `template` option that names another theme is
  ignored (D1).
- Each of these is logged once per site and stored value while the application runs, at WARN, for at most 10,000
  pairs; past that they are not logged.
- Without a site (at start-up, or work bound to the network), the default theme is active and no option is read.

Every site has the options from the start, as WordPress's installer leaves them: a site without a `stylesheet` option
gets `stylesheet` and `template` (the default theme and its template, autoloaded) when it is created, inside the
transaction that creates it, and at each start-up for the sites that exist (archived and deleted ones included). A
site that has a `stylesheet` option keeps it. Nothing else is written: no `current_theme` and no theme mods. Themes
are not switched at run time (D3), and every installed theme is available to every site of a network (D4).

`org.quarkword.theme.ThemeRegistry` answers the active theme, and replaces core's synthetic theme for every module that
asks for the active theme (`org.quarkword.core.theme.Themes`): rendering (the theme supports, the theme stamped on
template parts) and REST alike. Every theme, its supports (its declaration and its parent's) and its files are made
once when the application starts; a request only looks its theme up.

- `all()` lists the installed themes in discovery order, `find(stylesheet)` finds one by its exact name, and
  `defaultTheme()` is the default theme.
- `active()` is the current site's theme as an `ActiveThemeView`: the theme, its parent, core's `ActiveTheme`, and
  the merged `theme.json` lists (below).
  - `file(path)` is the theme's indexed file, else its parent's, as WordPress's `get_file_path` finds an existing
    file. Every leading `/` is dropped; only indexed files are found, so `..` and `.` segments find nothing.
  - `fileUri(siteUrl, path)` is `get_theme_file_uri`: the theme's URL when the theme has that file or directory, else
    the parent's URL, whether the parent has it or not. The name is not normalised: `parts/../style.css` is the
    theme's when its `parts` directory exists, and `style2.css/` is not (a file is not a directory), as in
    WordPress. Only the theme's indexed files and their directories count, so a name leaving the theme, an empty
    directory and a dot-named file give the parent's URL (D7). A name that is empty or `0` once its leading `/` are
    dropped gives the theme's directory URL.
  - `parentFileUri(siteUrl, path)` is `get_parent_theme_file_uri`: always the parent's URL (the theme's own without
    a parent).
  - The URIs are built on the site URL the caller passes (its `LinkBuilder.siteUrl()`), so they follow the request's
    scheme, as WordPress's `content_url()` does. The theme's name is URL-encoded except for its `/`: the
    theme `café` is at `http://example.org/wp-content/themes/caf%C3%A9`, and `group/theme` keeps its `/`.
- `InstalledTheme` gives a theme's `info()` (its `style.css` values as `WP_Theme` answers them), `declaration()`,
  `supports()` (as WordPress has them while the theme is active, its parent's declaration included),
  `contentWidth()` (the theme's, else its parent's), its own `themeJson()` (not merged), `templatesFolder()` and
  `partsFolder()`, `file(path)` (its own indexed files only) and `files(folder)` (every indexed file under a folder,
  at any depth, in index order).
- A `ThemeFile` of a packaged theme is read from the class path. One of a theme directory is read from disk each
  time, and only while it is still a regular file inside its theme: a file removed, or replaced by a link pointing
  out of the theme, a directory or a named pipe, after the build reads as missing (`open()` and `read()` are empty,
  `bytes()` and `text()` are empty). The file's real path (every link resolved) must lie inside the theme and be a
  regular file before it is opened, so a named pipe is never opened; it is opened without following a link, and its
  path is checked again once open (still a regular file with the same file key, at the same real path).
  - `open()` gives the opened file and its size at that moment, to be streamed and closed by the caller; it has no
    size limit.
  - `read()` holds the whole file in memory, so a file over 64 MiB (`ThemeFile.READ_LIMIT`) reads as missing. That is
    far over any template, part or style sheet, and bounds what one read can take. `text()` reads the bytes as UTF-8,
    each byte sequence that is not UTF-8 as U+FFFD.

### Template parts and custom templates in `theme.json`

`ActiveThemeView.themeJsonLists()` gives what WordPress reads from the active theme's `theme.json` merged over its
parent's, made once per installed theme when the application starts (`ThemeJsonLists`). The files are read and merged
by the theme.json library (`quarkword-lib-wp-theme-json`) as WordPress builds a theme's data, and these lists are read
from the result; a theme's settings and styles are resolved by the global styles module (`quarkword-global-styles`).
- `templateParts()` is `wp_get_theme_data_template_parts()`: each entry by its `name`, with its `title` and its `area`
  as written (`""` when absent; the area is checked against the known areas where a part is built).
- `customTemplates()` is `wp_get_theme_data_custom_templates()`: each entry by its `name`, with its `title` and its
  `postTypes`, `["page"]` when it names none.
- `patterns()` is the `patterns` list's texts, and `hasLayoutSettings()` says whether `settings.layout` is kept in
  the theme's data (a list, an empty object, or an object with `contentSize`, `wideSize`, `allowEditing` or
  `allowCustomContentAndWideSize`).

The merge is WordPress's: each value is merged key by key and each list index by index, recursively, the child's value
winning. So a child's `templateParts` of `[header, kidpart]` over a parent's `[header, noarea, side]` gives `kidpart`
the title of the parent's `noarea` entry, drops `noarea`, and keeps `side`; nested lists such as `postTypes` merge by
index too. A value that is not a list replaces the parent's (`null` included), and an empty list changes nothing. A
child without `theme.json` uses its parent's lists. Each file is decoded as PHP decodes it: a file without a `version`
(or with a `null` one) adds nothing, versions 1 and 2 are migrated first (which leaves these lists as written), and a
file nested deeper than PHP decodes (511 levels) adds nothing.

Odd values read as WordPress reads them: an entry that is not an object or has no `name` is skipped; a name given
twice keeps its first place and its last entry; a name, title or area that is not a text takes PHP's text form of it
(`5` as `"5"`, `true` as `"1"`, a non-empty list as `"Array"`); only the texts of a `postTypes` list can match a post
type, since WordPress compares them exactly. The lists are read whole, however long: WordPress reads a list of
100,000 entries in about 50 ms. Two shapes on which WordPress stops with a type error are read instead (D10): an
entry whose `name` is a list or an object is skipped, and a `postTypes` that is neither a list nor an object (a text, a
number, `true`, `false`) reads as absent (`["page"]`; an object reads as the list of its values).

### Template parts

`ThemeTemplateParts.file(view, slug)` gives a template part the active theme ships as a file: the file half of
WordPress's `get_block_file_template(stylesheet//slug, 'wp_template_part')`. The core blocks' template-part block reads
file parts through the module's `TemplatePartFiles` bean, which answers only when the block's theme is exactly the
active stylesheet, and only after the site's database parts.
- The part `slug` is the file `<parts folder>/<slug>.html` of the active theme, else of its parent. Each theme has its
  own parts folder: `parts`, or `block-template-parts` in a theme with a `block-templates` or `block-template-parts`
  folder, so a child may use the older names while its parent uses the new ones (and then its own `parts` folder is
  not read).
- The name is resolved as the file system resolves it, over the theme's indexed files: `.` and empty segments stay
  where they are and `..` goes up, each only after a folder the theme has, and the result must lie inside that
  theme's parts folder. So `sub/../header`, `./header`, `sub//deep` and `/header` are found (the first only because
  `parts/sub` exists; in a child without that folder it is the parent's), while `nosuch/../header`,
  `../templates/index`, `sub/../../x`, `header/` and `../parts-old/foo` are not. The template-part block itself
  refuses names that WordPress's `validate_file` refuses (`sub/../header`, `../parts/header`), as WordPress does.
- A name is matched with its case (`HEADER` is not `header.html`), and the file must end in `.html` exactly
  (`header.HTML` is no part).
- The part is the active stylesheet's, also when read from the parent. Its content is the file's bytes read as UTF-8,
  an empty file giving an empty part. A file that can no longer be read is treated as absent, so the parent's is used.
- The area and the title come from the merged `templateParts` entry named exactly `slug`: the area when it is
  `header`, `footer`, `uncategorized` or `navigation-overlay` (exactly), else `uncategorized` (`sidebar`, `HEADER`,
  `null` and a missing area included); the title when it is neither empty nor `0` (PHP's false texts), else the slug.
  Without an entry the area is `uncategorized` and the title the slug. A name given twice uses its last entry.
- Dot-named files and folders are never parts (`.hidden`, `.git/x`; D7). A slug holding a NUL is no part, where
  WordPress stops the page with an error (D9), and so is a slug naming a path longer than the file system takes.

### The template hierarchy

`TemplateHierarchy.ladder(request)` gives WordPress's template ladder for a front-end request: the getters its
template loader consults, in order, each a `TemplateRung` with its type and the template names it looks for. It reads
the request and the current site's options only; which theme answers is resolution's concern.
- One rung per true conditional, in WordPress's order: `404`, `search`, `frontpage`, `home`, `privacypolicy`, the post
  type archive (`archive`, only for a type registered with an archive), `taxonomy`, `attachment`, `single`, `page`,
  `singular`, `category`, `tag`, `author`, `date`, `archive`, and then always `index`. A post type archive therefore
  lists `archive` twice, and a static front page lists `frontpage`, then `page`. Embeds have no rung: the front module
  answers them before any template.
- `home` is `home.php, index.php`, also on the posts page, whose page template is never read. `frontpage`,
  `privacypolicy`, `search`, `404`, `singular`, `date` and `index` list `front-page.php`, `privacy-policy.php`,
  `search.php`, `404.php`, `singular.php`, `date.php` and `index.php` alone.
- A page lists its page template, then `page-<decoded name>.php` when URL-decoding the name changes it and the decoded
  form passes `validate_file`, `page-<name>.php`, `page-<id>.php` and `page.php`. The name is the main query's
  `pagename` (a child page's last segment), else the page's slug. A name of `""` or `0` adds no name entry.
- A single post of any type lists its page template, then `single-<type>-<decoded slug>.php` when decoding changes the
  slug (with no file check, so `a%2fb` gives `single-post-a/b.php`), `single-<type>-<slug>.php` (an empty slug
  included), `single-<type>.php` and `single.php`.
- An attachment splits its MIME type at each `/`: `image/jpeg` lists `image-jpeg.php, jpeg.php, image.php,
  attachment.php`, `text` lists `text.php, attachment.php`, `a/b/c` lists `a-b.php, b.php, a.php, attachment.php`, and
  an empty second part (`image/`, `image/0`) adds no subtype entries. The type comes from the media module; without it
  the type is empty (`.php, attachment.php`).
- A category, tag or taxonomy term lists `<prefix>-<decoded slug>.php` when decoding changes the slug,
  `<prefix>-<slug>.php` and `<prefix>-<term id>.php` (none of the three for a slug of `""` or `0`), then
  `category.php` or `tag.php`. A taxonomy term then lists `taxonomy-<taxonomy>.php` (also not for a slug of `""` or
  `0`) and `taxonomy.php`. An author lists
  `author-<nicename>.php, author-<id>.php, author.php`. An archive lists `archive-<post type>.php` when the main query
  names a post type (`post` on a post format archive), then `archive.php`.
- The page template is the post's `_wp_page_template` as WordPress reads it: none when absent, `""`, `default` or `0`,
  or when `validate_file` refuses it (`../x.php`, `x/../y.php`, `C:x`); any other value is listed as stored (`" "`
  included), even when it repeats a later entry.
- Decoding is PHP's `urldecode`: `+` is a space and a broken escape stays as it is. A decoded byte that is not UTF-8
  is kept as an unpaired surrogate (U+DC80 to U+DCFF), so the entry names no file; for stored templates the byte is
  stripped, as WordPress strips it (see "Block templates").

### Block templates

`BlockTemplates` gives the block templates of the current site's active theme, as WordPress's `get_block_templates`
gives them to its template loader. `find(slugs)` answers `get_block_templates(['slug__in' => slugs])` and sorts the
result by the last position of each template's slug in the list (a repeated slug sorts where it last appears),
stably; `all()` is the listing without a slug list. Both are empty when the active theme does not support block
templates (no block templates and no `theme.json`, in the theme or its parent), so a classic theme's stored templates
are never used.
- The sources, in order:
  - the database: the site's published `wp_template` posts whose `wp_theme` term is named exactly the active
    stylesheet or the name the active theme's declaration gives as `compatibleWith` (its own declaration only: a
    child never sees the rows of its parent's compatible name, nor its parent's own rows); one query over both names,
    newest first, the lower id first among equal dates. The core blocks module's template-part block reads stored
    parts under the same two names; the rule is written in each module and kept in step;
  - the theme's template files (its own templates folder, `templates` or `block-templates`, read recursively; every
    `.html` file, the extension in any case) for slugs that have no row;
  - its parent's template files, for slugs neither has;
  - WordPress's registry of plugin templates, empty in QuarkWord.
- A row's slug is its stored slug. The asked slugs are sanitised for the database as WordPress sanitises a
  `post_name__in` query (`SINGLE` and `single` plus a line feed ask for `single`), then the stored slug must equal one
  of them exactly; a file's slug is its path below the templates folder without the extension (`sub/page-about`,
  `Single` for `Single.HTML`), and must equal an asked slug exactly. A row whose stored slug was not asked as such
  sorts at position 0, as WordPress's priority map has it. A byte that is not UTF-8 in an asked slug (kept as an
  unpaired surrogate by the hierarchy) is stripped for the rows, as WordPress strips it: `page-` and such a byte finds
  the stored `page` row, and no file.
- The row limit is a WordPress quirk kept as it is: at most as many rows as there are distinct asked slugs, counted
  before sanitising, newest first. Newer rows of a general slug can fill the limit and hide an older row of a more
  specific one, whose file (if any) then stands in.
- Ids are `{stylesheet}//{slug}` and `theme` is the active stylesheet, for the parent's files and for rows stored
  under the compatible name alike. A row under two `wp_theme` terms gets the same id here; WordPress builds its id from
  the first of its terms, so a row also stored under another theme can carry that theme's name there; the block
  templates view the REST routes read (below) builds them from the first term, as WordPress does.
- Titles, flags and post types follow WordPress: a file's title is the default template type's title for the default
  types (`Pages`, `Page: 404`, `Post Format: Aside`), else its `customTemplates` title when PHP takes it as true
  (neither empty nor `0`, `0.0` or `-0.0`), else the slug; a row's title is the post's title. `isCustom` is false for
  the default types and for a row the Site Editor made from one of its suggestions: its first `is_wp_suggestion`
  value is not empty in PHP's sense (`1`, `false`, `0.0` and a space are not empty; no value, `""`, `0` and an empty
  list are); an import keeps that meta with the other post meta. `postTypes` comes from the slug's `customTemplates`
  entry, for a file and for a row that has a file of its slug. `hasThemeFile` is true for a file and for a row with
  a file of its slug in the theme or its parent.
- A row whose title is empty as PHP reads it (`""` or `0`) or is its slug, and whose excerpt is empty as PHP reads it,
  gets the title WordPress derives for its slug, once, when the template is built; it shows in the listings, the page
  templates and the empty-template alert alike:
  - `single-{type}-{slug}`: the registered types whose name and a hyphen start the rest are tried in registration
    order; the first whose published post of that slug exists gives `{singular name}: {post title}` (`Post: Hello
    world!`, `Page: About`, `Navigation Menu: Main`; the stored title as it is, `Post: ` for an empty one); with none
    found, the last one gives `Not found: {singular name} ({slug})` (`Not found: Media (sunset)`: an attachment is not
    published);
  - `page-{slug}`: the page of that slug, as above (`Page: Team` by its own slug, `Not found: Page (about-team)` for a
    path);
  - `author-{nicename}`: `Author: {display name}` for a user of the site who can edit posts (a contributor counts),
    else `Deleted author: {nicename}` (a subscriber, a user without a role on the site, a user of another site);
  - `category-{slug}`, `tag-{slug}` and `taxonomy-{taxonomy}-{slug}` (the taxonomies tried as the types are):
    `{singular name}: {stored term name}` (`Category: News`, `Genre: Sci-Fi &amp; more`), else
    `Not found: {singular name} ({slug})`;
  - any other slug (`single`, `page`, `custom-x`), an unknown type or taxonomy and a row with an excerpt keep the
    stored title. Nothing in a derived title is escaped: it is escaped where it is printed.

  Posts count only when published, by their exact slug; ids are never looked up (`page-20` is `Not found: Page
  (20)`). WordPress's registration order of the types puts its own internal types between `attachment` and its other
  built-in types; only types whose names start with another type's name and a hyphen can tell the two orders apart.
- Every content goes through WordPress's block-hooks pass for templates (`BlockRenders.applyBlockHooksToTemplate`):
  hooked blocks inserted, every anchor's `metadata.ignoredHookedBlocks` written, and the active stylesheet given to
  each template part without a `theme`, also in a parent's file.
- `all()` lists the rows first, then the theme's files, then its parent's, each theme's files in path order (by the
  UTF-8 bytes of their paths, ascending), an order that stays the same. WordPress lists them in the order its
  directory walk meets them, which is not sorted and depends on the file system (`tpl-unlisted`, `category-news`,
  `tpl-default` in one run).
- Dot-named files are never templates (D7): WordPress lists `templates/.x.html` as `.x`.
- Names compare exactly. WordPress's database collation also matches case, accent and trailing-space variants of the
  term name and the stored slug (`QWHybrid`, `SINGLE`); that collation gap is open.
- Each installed theme's file index is made once when the application starts; rows are read per call, on the current
  site only.

The block templates view (`ThemeBlockTemplatesView`, core's `BlockTemplatesView`) gives the REST routes WordPress's
lists, items and lookups:
- A list holds the site's published rows of the type under the active stylesheet's term (or the name it declares
  itself compatible with), the newest first, then the theme's files and its parent's for slugs it has not, without the
  slugs of the listed rows. Theme files are listed in the theme's index order (D25).
- `wp_id` lists that one row whatever its theme (and whatever `area`); a `wp_id` of zero or less lists the active
  theme's rows in `publish`, `draft` and `auto-draft`, and no file, the other filters applied as usual. `area` filters
  parts by any of their area terms. `post_type` keeps a file its `customTemplates` entry offers for the type (or,
  without an entry, one of no default type) and a stored custom template its entry does not exclude; a `post_type`
  PHP reads as false (`""`, `"0"`) filters no stored template and still filters the theme files, as WordPress's lists
  do.
- An item `theme//slug` is the newest row of that theme term and slug in any of the statuses `auto-draft`, `draft`,
  `publish`, `trash`, else the file of that name when `theme` is the active stylesheet (resolved inside the theme's
  templates or parts folder). A row takes its id and `theme` from its first `wp_theme` term in WordPress's order (the
  taxonomy module's term order). Rows of a classic theme are listed too, as WordPress lists them.
- The lookup resolves `get_template_hierarchy` of the slug (`TemplateHierarchy.forSlug`), each entry without a final
  `.php` or `.html`, as the front's resolution does, dropping the first entry while the template found is empty.
- A revision or autosave is shown as its stored template with the revision's status `inherit`, author, dates, title,
  excerpt and content (through the same block-hooks pass) and the revision's id as `wp_id`; its id and theme follow
  the template's first `wp_theme` term by name, so a revision of a row under `qwrest` and `aaa` is `aaa//<slug>`.
- Rows stored under the name the theme declares compatible are listed and served with their term's name (rest-wp-v2
  D67).

### Choosing the template

`TemplateResolver.resolve(request, viewer)` gives the template WordPress's template loader settles on for a front-end
request on the current site's active theme, as a `ResolvedTemplate`: a block template, a Qute template, the block
canvas with no template, or nothing. It tries the getters of the template hierarchy in order.
- A Qute template stands where WordPress has a PHP file: the candidate `<name>.php` is `qute/<name>.html` of the
  active theme, else of its parent (`page-templates/full.php` is `qute/page-templates/full.html`). The first candidate
  in list order that has one gives the getter's Qute template. A candidate ending in `.html` or without an extension
  names none, nor does a name with an empty, `.` or `..` segment, a backslash or a colon (D9), a NUL byte (WordPress
  finds no file either) or more than 4,096 characters, nor does `document.php`: `qute/document.html` is the document
  shell ("Rendering a page"). A `.php` file is never read, dot-named files are never templates (D7), and there is no
  core compatibility file.
- Without block-templates support (no block templates and no `theme.json`, in the theme or its parent) the Qute
  template wins, and a getter without one passes to the next: stored templates are never used.
- With it, the block templates of the candidates up to and including the Qute template's (all of them without one),
  each without its trailing `.php` or `.html`, are found as "Block templates" describes, and the first one wins over
  the Qute template. So `page-about.php` beats `page.html`, `category-news.html` beats `category.php`, and the home
  page, whose Qute template `index.php` comes second in its list, gets the `index` block template.
- One exception keeps a child theme's own Qute template: when the Qute template is the child's, and the first block
  template has its name and is a file of the parent, that block template is passed over once and the next one wins,
  however general; with none left, the Qute template does. A stored template and the child's own block template file
  are never passed over, and a more specific block template of the parent still wins.
- With nothing found the next getter is tried. When the `index` getter finds nothing, a theme with block-templates
  support gets the block canvas with no template, and a theme without it gets nothing.
- A `_wp_page_template` value is a candidate like the others: it finds a Qute template or a block template of its
  name, else the next candidate answers. A file path (`templates/index.html`) and a core compatibility file
  (`header.php` without a Qute template) name nothing (D9). The value's post type is not checked, so a template the
  theme offers to pages also serves a post.
- A block template whose content PHP reads as empty (`""` or `0`, not a space) gives, for a logged-in viewer,
  WordPress's empty-template alert (`emptyAlert`); for a visitor, the text of the template's theme file as stored (no
  block-hooks pass, so no theme on its template parts) when it has one, else the empty content. That text is read as
  UTF-8, each byte sequence that is not UTF-8 as U+FFFD, where WordPress prints the file's bytes as they are (D6).
- The winning getter's type is kept with the answer (`attachment` tells the renderer to leave the attachment out of
  the content, as WordPress does).
- Embeds have no getter: the front module answers them before any template.
- Nothing is kept between calls; each call reads the site's active theme.

### Rendering a block template

`BlockTemplateHtml.html(block, request, viewer)` is WordPress's `get_the_block_template_html`: the markup the block
canvas prints for a resolved block template.
- The content (for `emptyAlert`, WordPress's alert in its place) goes through WordPress's steps, in order:
  `$wp_embed->run_shortcode` and `autoembed`; `shortcode_unautop` and `do_shortcode`, so a `[caption]` written in the
  template's own text becomes its figure before the blocks render; `do_blocks`; `wptexturize`, `convert_smilies`
  (nothing while the site's `use_smilies` option is off) and `wp_filter_content_tags` in the `template` context, which
  gives images their `srcset` and `sizes` only, never `loading`, `decoding` or `fetchpriority`
  (`RenderChains.templateText`); `]]>` written `]]&gt;`; the result wrapped in `<div class="wp-site-blocks">`, even
  when it is only white space; then the skip link.
- `do_blocks` runs inside the main loop of the shown post (WordPress's `the_post()`: the post is the current post and
  the post data, and the loop runs) when the request is singular, its main query holds exactly one post and the
  template's id is the active theme's (`{stylesheet}//…`). On a list page no loop is set up: a block that reads the
  global post reads the list's first post.
- The skip link is built on the server, as WordPress 7.1.3 builds it, with the HTML tag processor: in the first `div`
  with the class `wp-site-blocks`, the next `main` element (its name in any case) is the target. A `main` without an
  `id`, with an empty one or with a bare `id` attribute gets `id="wp--skip-link--target"` (written in place of a bare
  attribute, else right after the tag name); any other id is kept, `"0"` and a space included, and only the first `id`
  attribute counts. `<a class="skip-link screen-reader-text" id="wp-skip-link" href="#{id}">Skip to content</a>` goes
  right before the wrapper, its address escaped as `esc_url` escapes it (`#a b"c` gives `#a%20bc`,
  `javascript:alert(1)` an empty address). Without a `main` there is no link. The link's style
  (`wp-block-template-skip-link`) is not queued here: WordPress queues it for any block template with content,
  link or not, and the page's style queue places it.
- A content PHP reads as empty (`""` or `0`) prints nothing for a visitor and `<h1>No matching template found</h1>` for
  a logged-in viewer, with no wrapper and no link; `noTemplate(viewer)` gives the same for the canvas with no template.
- The empty-template alert (a logged-in viewer and an empty template) is WordPress's box: `<div
  id="wp-empty-template-alert">` with the template's title escaped as `esc_html` escapes it in an `<h2>`, WordPress's
  two sentences and an `Edit template` button, and the `wp-empty-template-alert` style queued before anything the page
  renders. The button's address is WordPress's `get_edit_post_link`: for a stored template, the Site Editor
  (`/wp-admin/site-editor.php?p=/wp_template/{id}&canvas=edit`, the id `urlencode`d) when the viewer may edit the
  template; for a template file, the edit screen of the page's global post (`/wp-admin/post.php?post={id}&action=edit`)
  when there is one the viewer may edit; otherwise an empty address. QuarkWord has neither screen yet: the Site Editor
  address answers nothing until a site editor exists, an open gap.

### Rendering a page

With the theme module the front end's pages come from the active theme: `ThemePageRenderer` is the front module's
renderer (its own minimal page steps aside), and it prints a page as WordPress does, the body first.
- A `HEAD` request gets its status and headers and no body; nothing is rendered, as WordPress stops before the
  template.
- The template is resolved ("Choosing the template"). When the attachment getter's template wins, WordPress's
  `prepend_attachment` filter is taken off `the_content` for the rest of the request (core's `RemovedFilters`), so an
  attachment template shows the attachment's content without the media module's markup; a page whose `single`
  template wins keeps it.
- The body: a block template through `BlockTemplateHtml` ("Rendering a block template"); the block canvas with no
  template, `""` for a visitor and `<h1>No matching template found</h1>` for a logged-in viewer; a Qute template
  rendered with the Qute API ("The Qute API"), so a file that names anything else fails (see below). A classic theme
  with no template for the request, whose only index is an `index.php` presence file, answers an empty page, with no
  document, head or footer (D14).
- Before the body renders, the request's render scope notes the page's render context: the site, the request's scheme
  and host, the posts the visitor's post-password cookie unlocks, and the main loop when the template's blocks render
  in it, so the first large image of a singular page's content gets `fetchpriority="high"` as in WordPress. A block
  template (and the canvas with no template) renders before anything else, as on WordPress's block canvas.
- Then the document: the theme's `qute/document.html`, else its parent's, else QuarkWord's own shell, which prints the
  bytes of WordPress's block canvas (`template-canvas.php`):
  `<!DOCTYPE html>`, `<html lang="en-US">`, `<head>`, a tab and `<meta charset="UTF-8" />`, a tab and the head, then
  `</head>`, an empty line, `<body class="…">`, the body-open markup, the body and the footer, each on its own line.
  The shell renders once per page, in one pass, with the roots of the Qute API ("The Qute API"): what it prints
  before `{body}` renders first, then the body, then the rest, as a classic theme's `header.php`, template and
  `footer.php` run in WordPress. No locale reads right to left, so `dir="rtl"` never prints.
- On a page whose template is a Qute file, the page's header is marked started (`RenderScope.startHeader()`,
  WordPress's `get_header`) before the pass, so a large image the shell prints before the main loop starts (a logo, a
  header image) is in the viewport and may take the high-priority slot, as on a classic theme's page in WordPress.
  The template renders where the shell first prints `{body}`, and the page's footer is marked started once it is done
  (`RenderScope.startFooter()`, WordPress's `get_footer`), so an image the shell prints after the body is lazy and
  not counted, as WordPress treats the images after `get_footer`. A shell that never prints `{body}` renders no
  template, and the footer is marked started when the pass ends; WordPress has no page without its template.
- Then the head and the footer: every `HeadContributor` bean (WordPress's `wp_head` callbacks) and every
  `FooterContributor` bean (`wp_footer`), each asked once, in the order of its `PagePosition` (the hook priority, then
  the rank within it: WordPress's registration order), its markup printed as it is given. Where the shell printed
  `{head}` and `{footer}` the pass left a stand-in of the page (a random value between two NUL characters, which no
  text of the page can hold), each replaced now by the assembled head or footer. Assembling them after the pass
  means every style a block queued, every id it took and every count it made is there when the head prints, as on
  WordPress's block canvas. On a classic theme the footer is assembled before the head, so the head holds the styles
  the footer queued too, where WordPress's hoist moves them ("Where styles print"). A block the shell prints after
  `{footer}` has its style printed in the head as well; WordPress prints no style queued after `wp_footer()`.
- A theme's Qute files (its templates and its shell) are parsed and rendered by an engine of their own, never by the
  application's Qute engine: they reach the Qute API's roots and the `blocks:` and `theme:` namespaces, and nothing of
  the application (no configuration value, no bean, no class), as "Qute in themes" describes.
- `qute/document.html` is the shell's name, never a template: a candidate `document.php` (a stored
  `_wp_page_template`, an attachment whose type names it) passes to the next candidate, as if the file were absent.
  WordPress has no shell file, so a classic theme there could use `document.php` as a template.
- The global settings and styles the blocks read (`GlobalSettings`) are the global styles module's: each site's
  theme.json data merged as WordPress merges it (WordPress's defaults, the blocks', the active theme's with its
  parent's and its style files, and the site's user global styles), for which this module gives that module the
  installed themes' files (`RegistryThemeSourceFiles`). Whether the theme has a `theme.json`
  (`wp_theme_has_theme_json()`) follows the site's active theme: true when the theme or its parent has one, so a
  group block prints no inner container under such a theme, as in WordPress.
- The build refuses a Qute file that reaches past the Qute API ("Qute in themes"). A Qute file (a template or a
  shell) that does not parse or fails to render once the application runs (a directory theme's file edited after the
  build) answers 500 with an empty body, and an error naming the theme and the file is logged (D15): once per file
  and message while the application runs, not on every request (later ones are logged at debug level, and after
  1,000 distinct failures no more errors are logged). A file is parsed once per theme and path; nothing else is kept
  between pages.

A page varies by its viewer, as in WordPress: a logged-in viewer gets the `logged-in` body class, the empty-template
alert and no speculation rules, and a visitor's post-password cookie decides which protected posts show their
content. The front module sends WordPress's no-cache headers to logged-in viewers, previews and posts with a password;
a cache in front of the application (a proxy or a CDN) must still vary its entries on the session cookies
(`quarkword_preview` and `wp-postpass_*`), or bypass them, so that no viewer is served a page made for another.

### Qute in themes

A theme's Qute files (`qute/*.html`, its shell `qute/document.html`) are Qute templates read as HTML: a value they
print is escaped (`<`, `>`, `&`, `"` and `'` as `&#39;`) unless it is markup the Qute API gives as such, which
prints as it is. They are parsed by the theme engine, which gives a theme file only this:
- the sections `{#if}`, `{#for}`, `{#each}`, `{#let}` and `{#when}` (with `{#else}`, `{#is}` and `{#case}` in them),
  and `{#loop}` with its `{#else}`, the main query's loop ("The Qute API");
  a loop's variables use the `<alias>_` prefix (`{item_index}`, `{it_hasNext}`). Any other section fails the parse:
  `{#include}`, `{#insert}`, `{#eval}`, `{#fragment}`, `{#capture}`, `{#with}`, `{#cache}`, and also `{#set}` and
  `{#switch}`, which Qute knows as other names of `{#let}` and `{#when}`.
- the Qute API's roots and their members ("The Qute API"), the operators `?:`, `&&`, `||` and `!`, and `or`; the
  `{#if}` comparison operators and `ifTruthy`; the members Qute gives maps, lists and collections (`size`, `keys`,
  `get`, an index such as `0`, `entrySet`); and integer ranges in `{#for}`. Nothing is reached by reflection: a
  value or member the data does not have fails the render (rendering is strict), `raw`, `safe`, `class` and
  `getClass()` included, so a theme file cannot print a value unescaped.
- the namespaces `blocks:` and `theme:`. Any other namespace (`config:`, `inject:`, `cdi:`, Qute's own `data:`, any
  name) fails the parse, wherever it stands: in a section tag (`{#if config:x}`), a method's parameter
  (`{x.or(config:y)}`, `{x ?: config:y}`) or a part no render would reach (`{#if false}{inject:x}{/if}`).
- `{blocks:render(text)}` prints `text` (a literal or a value of the data) rendered as WordPress's
  `do_blocks(text)` renders it, unescaped, as WordPress prints it: `{blocks:render('<!-- wp:site-title /-->')}`.
  `{theme:asset('path')}`, `{theme:parentAsset('path')}` and `{theme:templateUri}` print the addresses of the
  theme's files ("The Qute API").

A line holding only a section tag or a `{! … !}` comment is dropped with its line end. Block markup is text:
`<!-- wp:group {"layout":{"type":"constrained"}} -->`, `{"a":1}` and `{}` print as written. A `{` followed by a name
and `:` or `(` is an expression, so CSS or a script written as `.a{color:red}` or `{a:1}` fails the parse (the name
reads as a namespace); write `{ ` with a space (`.a{ color:red }`) or wrap the text in `{|…|}`, which prints what is
between the delimiters as it is: `{|.a{color:red}|}` prints `.a{color:red}`.

The build checks every `qute/**/*.html` file and every Qute pattern (`patterns/**/*.qute.html`, "Patterns") of every
installed theme, packaged or in a directory, with the theme engine's own parser, what no page would reach included
(inside `{#if false}`). A file stops the build (D15) when it does not parse, uses a section or a namespace outside the
lists above, prints a root its kind does not have (a template has `site`, `request`, `posts` and `post`; the page's
parts, such as `{bodyClass}`, are the shell's; a pattern has `site` only, and no `{#loop}`), or a member the value
before it does not have (`{site.nosuch}`, `{site.name.raw}`, `{post.getClass()}`). Each problem is one build error
naming the file, the line and the expression, such as
`QuarkWord theme: /srv/themes/mine/qute/index.html: line 3: site has no member nosuch`; at most 20 are listed per
file. The lines are the file's own, also after a comment, a `{|…|}` block or a tag spanning lines (Qute itself counts
only the line ends of the text between its tags). Besides a kind's roots, a file prints the names a `{#let}` binds
(inside it), `post` inside `{#loop}`, and inside a `{#for}` or `{#each}` its variable (`it` for `{#each}`) and that
variable's iteration values: its name followed by `_count`, `_index`, `_indexParity`, `_hasNext`, `_isFirst`, `_isLast`,
`_odd`, `_even`, `_isOdd` or `_isEven`. A value's members are those "The Qute API" lists, those Qute gives a list
(`size`, `isEmpty`, `first`, `last`, `get`, an index such as `0`, `take`, `takeLast`, `contains`) and those Qute gives
every value (`or`, `?:`, `ifTruthy`, `&&`, `||`, `this`); a text or a number has no other. Sections nested more than 256
levels deep (rendered, a few hundred more would run out of stack), and a file over 64 MiB, which the application never
reads, stop the build too.

A file that fails the parse or the render once the application runs (a directory theme's file edited after the build)
answers 500 with an empty body (D15, "Rendering a page"); its error, naming the theme, the file and the line, is logged
once per file and message. The error is bounded as the build's: at most 20 problems, then how many more, each message
one line of at most 200 characters (Qute's message may quote the rest of the file or a whole expression). A parse
error or a refused section or namespace names the file's own line; a render failure is cut the same way but keeps the
line Qute names.

### The Qute API

A theme's Qute files print the page through roots that QuarkWord makes for each page from the current site and
request, and through the `blocks:` and `theme:` namespaces; nothing else of the application is reachable. Which roots
a file may print depends on its kind:

| File | Roots |
|---|---|
| The shell, `qute/document.html` | `site`, `request`, `posts`, `post`, `head`, `footer`, `bodyClass`, `bodyOpen`, `lang`, `charset`, `body` |
| A template, `qute/*.html` | `site`, `request`, `posts`, `post` |
| A pattern written in Qute | `site` |

A root or member a file may not print fails the render, as does a name the API does not have. Each value is computed
the first time the page prints it and kept for that page only; a value printed twice is computed once. Every value
that stands for a WordPress template tag is that tag's output, escaped as WordPress escapes it there, and prints as
it is; WordPress's unescaped tags (the logo, the header image, `do_blocks`) print their markup as WordPress prints it.
Every other value is plain text that Qute escapes where it is printed (`'` as `&#39;`), except the names of terms and
authors, which print as `esc_html` writes them (see `post` below), and text stored by an author or a visitor (a site
name holding `{site.name}`) is never read as Qute.

The page's parts, for the shell:

| Root | WordPress | Value |
|---|---|---|
| `head` | `wp_head()` | the head's markup (see "Rendering a page") |
| `footer` | `wp_footer()` | the footer's markup |
| `body` | the template | the page's template, rendered once where the shell first prints it |
| `bodyClass` | `body_class()` | the body classes joined by one space, each attribute-escaped ("Body and post classes") |
| `bodyOpen` | `wp_body_open()` | empty |
| `lang` | `language_attributes()` | the whole `lang="…"` attribute |
| `charset` | `bloginfo('charset')` | the `blog_charset` option, `UTF-8` when empty, attribute-escaped |

`site`, the current site:

| Member | WordPress | Value |
|---|---|---|
| `site.name` | `bloginfo('name')` | the site name through `wptexturize`, `convert_chars` and `esc_html` |
| `site.description` | `bloginfo('description')` | the tagline through the same filters |
| `site.url` | `esc_url(home_url('/'))` | the home page's address |
| `site.customLogo` | `get_custom_logo()` | the logo's link and image, unescaped; empty without a logo |
| `site.headerImage` | `get_header_image_tag()` | the header image, unescaped; empty without one |
| `site.charset` | `get_bloginfo('charset')` | plain text: `UTF-8` when no character set is stored |
| `site.language` | `get_bloginfo('language')` | plain text: the `WPLANG` option with `_` written `-`, `en-US` when empty |

`request`, the kind of page the request asks for:

| Member | WordPress | Value |
|---|---|---|
| `request.singular`, `single`, `page`, `attachment` | `is_singular()`, `is_single()`, `is_page()`, `is_attachment()` | true or false |
| `request.home`, `frontPage` | `is_home()`, `is_front_page()` | true or false |
| `request.archive`, `category`, `tag`, `tax`, `author`, `date` | `is_archive()`, `is_category()`, ... `is_date()` | true or false |
| `request.search`, `notFound`, `paged` | `is_search()`, `is_404()`, `is_paged()` | true or false |
| `request.pageNumber` | `max(1, get_query_var('paged'))` | the list page shown, a number |
| `request.searchQuery` | `get_search_query()` | the search text attribute-escaped, printed as it is |
| `request.searchText` | `get_search_query(false)` | the search text as given, plain text that Qute escapes |

`posts`, the page's main query, and `{#loop}`, its loop:

| Member | WordPress | Value |
|---|---|---|
| `posts.empty` | `! have_posts()` | true when the page shows no post |
| `posts.size` | `$wp_query->post_count` | the number of posts the page shows |
| `posts.found` | `$wp_query->found_posts` | the number of posts found on all the list pages |
| `posts.maxPages` | `$wp_query->max_num_pages` | the number of list pages, 0 without posts |

`posts` is not a list: the posts print through `{#loop}…{#else}…{/loop}`, WordPress's
`if ( have_posts() ) : while ( have_posts() ) : the_post(); … endwhile; else : … endif;`. Its block renders once per
post, in the main query's order (on a singular page, the post it shows), each as one item of the main loop: the post
is the global post and the post data, the page is in the loop and the main loop has started, so the post's images get
the loading attributes of WordPress's main loop. Inside the block `post` is the item's post. `{#else}` renders when
the page shows no post. The section takes no parameter, and a file whose kind has no `posts` (a pattern) fails the
render. A `{#loop}` inside a running `{#loop}` prints nothing, neither its block nor its `{#else}`: in WordPress a
`while ( have_posts() )` loop inside the loop rewinds the main query, so the outer loop never ends.

`post`, the loop's post; outside a loop, WordPress's global post at the moment the file prints it: before any loop
the post a singular page shows, else the first post of the list page; after a loop the last post of that loop, as
WordPress leaves it when the loop ends. On a page without posts each member prints what its tag prints with no global
post: nothing (`post.terms(…)` is an empty list), except `post.author.link`, the author base address (`/author/`):

| Member | WordPress | Value |
|---|---|---|
| `post.title` | `the_title()` | the title through the title filters, `Protected: ` or `Private: ` first, unescaped |
| `post.titleAttribute` | `the_title_attribute()` | the same title, tags stripped, attribute-escaped |
| `post.permalink` | `the_permalink()` | the post's address, as `esc_url` writes it |
| `post.content` | `the_content()` | the content page the request shows through the content filters, unescaped |
| `post.excerpt` | `the_excerpt()` | the excerpt through the excerpt filters, unescaped |
| `post.classes` | `post_class()` | the post classes joined by one space, attribute-escaped ("Body and post classes") |
| `post.thumbnail` | `the_post_thumbnail()` | the featured image at `post-thumbnail`, unescaped; empty without one |
| `post.id`, `type`, `slug` | `get_the_ID()`, `get_post_type()`, `post_name` | plain values |
| `post.author.name` | `esc_html(get_the_author())` | the display name through `ent2ncr`, as `esc_html` writes it |
| `post.author.link` | `get_author_posts_url()` | the author's archive address, as `esc_url` writes it |
| `post.terms('category')` | `get_the_terms()` | the post's terms of a public taxonomy, by name (see below) |

Each term of `post.terms(…)` has `name` (as `esc_html` writes it), `slug` (plain) and `link` (`get_term_link()`, as
`esc_url` writes it).

`post.content` and `post.thumbnail` printed inside `{#loop}` are the loop's item; printed outside a loop the global
post is set up as the main query sets it up but not in the loop, so its images get the loading attributes WordPress
gives the images printed before or after the loop (none lazy before the loop starts, lazy after it).
`post.content` follows the main query as `the_content()` does: on a list page the text stops at the more tag with
WordPress's `(more…)` link, on the post's own page it shows the page the request asks for; while the post's password
is required (the visitor's post-password cookie unlocks each post on its own) it is WordPress's password form, and
`post.excerpt` is WordPress's text "There is no excerpt because this is a protected post." A term name and a display
name are stored with `&`, `<` and `>` already written as references, as WordPress stores them, so they print as
`esc_html` prints them (a reference is not encoded again) rather than as plain text Qute would escape a second time.
A display name first goes through `ent2ncr`, as WordPress's `the_author` filter runs it (lib-wp-formatting's
`Formatting.ent2ncr`), so a stored `Tom &amp; Jerry` prints `Tom &#038; Jerry`; WordPress's `the_author()` prints the
name unescaped, QuarkWord never does. A taxonomy that is not public,
or a name that is no taxonomy, gives no terms. Text stored by an author (a title holding `{site.name}`) is never read
as Qute.

The `theme:` namespace gives the addresses of the active theme's files, each as `esc_url` writes it and printed as it
is: `{theme:asset('assets/header.png')}` is `get_theme_file_uri()` (the theme's file, else its parent's),
`{theme:parentAsset('a.png')}` is `get_parent_theme_file_uri()` (always the parent's, the theme's own without a
parent) and `{theme:templateUri}` is `get_template_directory_uri()`. A path is used as given (`../x` stays, a space is
written `%20`); only its leading slashes are dropped. The addresses are built on the site's address and follow the
request's scheme. The theme's files are served by the theme file route ("Theme files").

The page renders in one pass of its shell ("Rendering a page"): the header is marked started before the pass, the
template renders where the shell first prints `{body}` (a repeated `{body}` prints the same text again), and the
footer is marked started once the template is done, or when the pass ends if the shell never prints `{body}`. A
shell that prints `{head}` or `{footer}` twice prints the same markup twice (D18).

WordPress's other classic template tags have no counterpart in the API yet: `the_posts_pagination()`,
`get_search_form()`, `the_archive_title()`, `get_template_part()`, the comments templates and `the_date()`. A theme
file cannot include another either (`{#include}` fails the parse, "Qute in themes"); its shell is the one shared part.

### Patterns

A theme's patterns are the `.html` files under its `patterns` folder, at any depth, except in a folder named `CVS`,
`node_modules`, `vendor` or `bower_components`, which WordPress does not look into. WordPress reads a theme's
`patterns/**/*.php` files and runs them; QuarkWord never runs PHP, so a pattern file is block markup with its header in
a leading HTML comment (D17), and a `.php` file there is not a pattern:

```html
<!--
Title: Hero
Slug: my-theme/hero
Categories: banner, my-theme_page
Viewport Width: 1200
-->
<!-- wp:paragraph --><p>Hello</p><!-- /wp:paragraph -->
```

A `.qute.html` file is a pattern written in Qute, its header in a leading Qute comment:

```html
{!
Title: Welcome
Slug: my-theme/welcome
!}
<!-- wp:paragraph --><p><a href="{site.url}">{site.name}</a> <img src="{theme:asset('assets/hero.png')}" alt=""></p>
<!-- /wp:paragraph -->
```

The header is read as WordPress reads a pattern file's ("File headers": the first 8,192 bytes, a `Name: value` line,
the name in any case, the first such line only), with WordPress's rules:
- A value on the comment's closing line ends before the closer (`Slug: my/hero -->` is `my/hero`; `!}` in a Qute
  pattern), as WordPress cuts `*/` in a PHP pattern file.
- `Slug` and `Title` are required: a file without a `Slug`, or whose `Title` is missing, empty or `0` (also when a
  later `Title:` line has a value), stops the build, naming the file (D16).
- A slug with characters other than ASCII letters, digits, `/`, `_`, `-` and those between `Z` and `a` (`[`, `\`, `]`,
  `^`, the backtick) is logged as a build warning naming the file and registered as it is.
- `Description` is always set, `""` without one. `Keywords`, `Categories`, `Block Types`, `Post Types` and
  `Template Types` are lists, split on commas and white space, the empty pieces and the pieces `0` dropped and
  duplicates kept (`call to-action, text` is `call`, `to-action`, `text`; a value of separators only is an empty list).
  Each piece keeps its place among the non-empty pieces as its key, as WordPress keeps it, so a dropped `0` piece
  leaves a gap and the REST answer prints such a list as an object (`a, 0, b` is `{"0":"a","2":"b"}`, `0, x` is
  `{"1":"x"}`). A header whose pieces are all dropped (`, ,`, `0, 0`) is an empty list (`[]`); only a header that is
  empty or `0` is left out.
- `Viewport Width` is the integer PHP reads at the start of the text: `1200px` is 1200, `abc` 0, `12.7` 12, `1e3` 1000,
  beyond 64-bit integers the largest or smallest one (an overflowing exponent such as `1e999` is 0). `Inserter` is
  true only for `yes` or `true` in any case. These and the lists are left out when empty or `0` (`00` is a width
  of 0).

A plain file's markup is its text after the leading comment's `-->` and one line end (`\n` or `\r\n`); a file that does
not start with `<!--` is markup through and through. A Qute pattern is rendered by the theme engine each time its
markup is read, for the current site, with the `site` root and the `blocks:` and `theme:` namespaces ("The Qute API"):
`{#loop}`, `request`, `post` and the page's parts are not a pattern's, and the build checks it as it checks every Qute
file ("Qute in themes"). Its comment prints nothing, and when nothing else follows `!}` on its line that line end goes
too. Block markup is text in a Qute pattern as in a template; CSS or a script with braces such as `.a{color:red}`
fails the parse: write `{ ` with a space or wrap it in `{|…|}`.

The registry (`BlockPatternRegistry`, so the REST routes `/wp/v2/block-patterns/patterns` and the pattern block) holds,
for the current site's active theme, as WordPress registers them:
1. the core patterns, with the core blocks module and its core data, while the theme supports `core-block-patterns`;
2. the active theme's pattern files, then its parent's, each theme's in WordPress's order: by name within each folder,
   byte by byte, a folder's files where the folder's name sorts (`sub/a.html` before `sub-a.html`); a slug already
   registered is skipped, so the first file of a slug in a theme wins, a child's file hides its parent's file
   of that slug, and a theme pattern named like a core pattern is not registered;
3. the patterns of the application's `BlockPatternProvider` beans, as a plugin's registered on `init`: one named like a
   theme pattern replaces it where it stood, a new one comes last.

A theme pattern has no `source`. Its markup is made when it is read: the file's markup, or the Qute pattern rendered
for the site, then the block-hooks pass WordPress's pattern registry runs, which gives every template part block
without a `theme` the active stylesheet (a child's, when a child theme is active) and writes the attribute JSON anew,
as WordPress writes the attributes it decoded itself: `--` as `\u002d\u002d`, an empty object (`{}`) as `[]`.

The pattern categories are the core categories and the application's (`BlockPatternCategoryProvider`), then the active
theme's `patternCategories` ("The theme declaration"), then its parent's, as WordPress runs a child's `functions.php`
before its parent's; a category declared again under a name replaces the earlier one where it stood.

Each site sees its own active theme's patterns and categories. A theme's pattern files are read once, when its
patterns are first asked for, and kept for the theme, never for a site; WordPress caches the headers in a site
transient, which has no counterpart. A directory theme's pattern file edited after the build is read as it stands
then; one whose `Title` or `Slug` went missing is skipped with a warning, as WordPress skips it.

### Body and post classes

`BodyClasses.classes(request, viewer, extra)` is WordPress's `get_body_class(extra)` for a front-end request, its
viewer and the site's active theme, read afresh on every call:
- In WordPress's order: `home`, `blog`, `privacy-policy`; `archive`, `date`, `search` with `search-results` or
  `search-no-results`, `paged`, `attachment`, `error404`; for a singular request `wp-singular`, the page-template
  classes, then `single single-{type} postid-{id}` (and `single-format-{format}` for a type with post formats),
  `attachmentid-{id} attachment-{type}` or `page page-id-{id}` with `page-parent` (a published child page) and
  `page-child parent-pageid-{parent}`; for an archive the post type, author, category, tag or taxonomy classes;
  `logged-in`, `custom-background`, `wp-custom-logo`, `wp-embed-responsive`; `paged-{n}` and the kind's
  `*-paged-{n}` (never on a 404); `wp-theme-{template}` and `wp-child-theme-{stylesheet}`; the extra classes.
- The page-template classes come from the stored `_wp_page_template`, whatever the theme offers (`page-template
  page-template-templates page-template-wide page-template-templateswide-php` for `templates/wide.php`), or
  `{type}-template-default` when none is stored.
- A term slug that `sanitize_html_class` leaves empty, numeric or made of dashes (and a zero) gives the term id
  (`category-13`); an author's nicename gives the user id only when it is left empty (`author-77` stays).
- An attachment's type loses `application/`, `image/`, `text/`, `audio/`, `video/` and `music/` wherever they appear,
  in that order (`attachment-pdf`, `attachment-svg+xml`, `attachment-font/woff2`).
- `wp-custom-logo` follows `has_custom_logo()`: the `custom_logo` mod (the `site_logo` option whenever it exists)
  names an image attachment of the site, whatever the theme supports. `custom-background` needs the theme's support
  and a background colour other than its default colour (compared as PHP's `!==` compares) or a background image (mod
  or default). `wp-embed-responsive` follows `responsive-embeds`.
- Theme names go through `sanitize_html_class` (`wp-theme-qwgroupqwinner` for `qwgroup/qwinner`).
- Extra classes are escaped, never sanitised. A text is split as WordPress splits it (`' a '` gives an empty class and
  `a`); `""` and `0` add nothing. Every class is attribute-escaped and a repeated class is kept at its first place.
- The admin bar's `admin-bar no-customize-support` never prints: the admin bar is not part of QuarkWord's front end.
  `rtl` never prints: no locale reads right to left yet.

A post's classes (`get_post_class`) are taxonomy's `PostClasses`, shared with the blocks that print post items and
printed by `post.classes` ("The Qute API").

### The head

The head's first items are the theme module's own `HeadContributor` beans, printed as WordPress's `wp_head` prints
them.
- The viewport meta, `<meta name="viewport" content="width=device-width, initial-scale=1" />`, comes first on the block
  canvas (a block template, or no template at all). A Qute page gets none: a theme that wants one writes it in its
  `qute/document.html`.
- The robots meta, `<meta name='robots' content='…' />`, lists WordPress's directives in WordPress's order:
  `noindex, nofollow` for a site whose record asks search engines not to index it (the network's per-site public
  flag), `noindex` with `follow` (or `nofollow` on such a site) for a search and for a request whose query has
  `replytocom`, or both `unapproved` and `moderation-hash`, and `max-image-preview:large` on a site open to search
  engines. A directive given twice keeps its first place, so a reply link on an open site prints
  `max-image-preview:large, noindex, follow`. A draft preview has no directive of its own.
- The `<title>` always prints on the block canvas, after the robots meta. On a Qute page it prints only when the theme
  declares the `title-tag` support, and then first, before the robots meta.
- The title is `DocumentTitle.title(request)`, WordPress's `wp_get_document_title()`, which other code may call too:
  - the title part, from the first kind of request that matches: `Page not found` on a 404; `Search Results for
    &#8220;…&#8221;` around the search query, attribute-escaped (so its quotes are not curled); the site name on the
    front page; the name label of the main query's post type on its archive (also when a taxonomy filters it); a
    custom taxonomy term's name, tags kept and escaped; the title of the posts page or of the shown post (for a
    preview, its latest autosave's), texturized and then stripped of tags, never with a `Protected:` or `Private:`
    prefix; a category or tag name (texturized, tags stripped); an author's display name; the date of the main
    query's first post as `Y`, `F Y` or the site's `date_format` for a year, month or day archive;
  - `Page n` for a list page or content page of 2 or more, never on a 404;
  - the tagline on the front page, else the site name, each texturized, with WordPress's character fixes and
    escaped;
  - the parts that are empty or `0` left out, the rest joined with ` - `, and the whole texturized, fixed, escaped
    and with `WordPress` spelled right: `First post &#8211; Test`, `Test &#8211; Page 2 &#8211; Just another test site`.
- At priority 8, the page's styles ("Where styles print"), on every page.
- At priority 10, the link run, on every kind of theme:
  - `<link rel="https://api.w.org/" href="…" />` with the REST API's root, on every page, then `<link rel="alternate"
    title="JSON" type="application/json" href="…" />` with the route of what the request is about, from front's
    `FrontLinks.restRoute`. Neither ends with a line feed: as in WordPress without its RSD link, the next item follows
    on the same line (`…/wp/v2/posts/6" /><link rel="canonical" …`, or the site icon on an archive);
  - `<link rel="canonical" href="…" />` and a line feed on a singular page of a published post (`FrontLinks.canonical`):
    none on a draft preview, a private post, an archive, a search or a 404;
  - `<link rel='shortlink' href='…' />` and a line feed on a singular page (`FrontLinks.shortlink`), with single
    quotes as WordPress writes it;
  - the custom logo styles: when the theme's `custom-logo` support names `header-text` classes, the theme has no
    `custom-header` support with `header-text`, and the `header_text` theme mod reads as false, a tab-indented
    `<!-- Custom Logo: hide header text -->` comment and `<style id="custom-logo-css">` that hides those classes (each
    through `sanitize_html_class`), whether a logo is set or not;
  - the custom background styles of a theme supporting `custom-background`: `<style id="custom-background-css">` with
    `body.custom-background { … }` when the `background_color` mod differs from the theme's default colour or a
    background image is set: the colour (a `#` put before three or six hexadecimal digits), the image's URL with the
    request's scheme, sanitised as `esc_url_raw` does, and its position, size, repeat and attachment mods, each
    WordPress's default when it is not one of the values WordPress accepts. A `</style` inside is written with the CSS
    escapes `\3c\2f`. The theme supports' default colour and image (`%s` formatted as WordPress formats it) apply.
    QuarkWord runs no theme code, so a theme naming another `wp-head-callback` gets nothing.

  The two theme-support style elements print for block themes too, as WordPress prints them for any theme with the
  support. Every URL is escaped as WordPress's `esc_url` escapes it.
- At priority 99, the site icon: when the `site_icon` option (read as PHP's `(int)` reads it) names an attachment of
  the site with an image, four lines: `<link rel="icon" href="…" sizes="32x32" />`, the same for `192x192`,
  `<link rel="apple-touch-icon" href="…" />` (180) and `<meta name="msapplication-TileImage" content="…" />` (270),
  each the attachment's image for that square box as WordPress picks it (the full file when no smaller one fits).
  Nothing prints without an icon, for an id that names no attachment of the site (a deleted one, a page, another
  site's) or for an attachment without an image (a PDF without a preview).
- Last, just before `</head>`, a classic theme's late styles ("Where styles print").
- The RSD link, the generator meta, the oEmbed discovery link and host script, and the emoji styles and detection
  script are not printed (D13). The feed links are not printed yet: feeds are not served (an open gap).
- On a preview WordPress also prints its preview script after the robots meta; no script prints yet ("The footer"),
  so a preview's head has none (an open gap).
- There are no `document_title_*`, `wp_robots` or `wp_head` hooks yet; the separator is always `-`.

### Styles

A page's style queue prints through `StylePrinter`, as WordPress's `wp_print_styles` prints it, after
`wp_maybe_inline_styles` picked the stylesheets printed inline. Where each handle's stylesheet is comes from the
`StyleSource` beans (blocks-render): the core blocks module answers WordPress's own handles, and `ThemeStyleSource`
the styles the active theme declares (`styles` of `quarkword-theme.json`). WordPress's own registration of a handle
stands when a theme declares it again, as WordPress registers its styles before a theme's `functions.php` runs.
A block type's generated style handle that only another extension's `StyleSource` registers counts as registered
here, but a request never queues it when the block renders, so the type's declared block styles' CSS prints nowhere
until the request's registry counts the sources' handles (an open gap, M3j).

A declared style is registered as a theme's `functions.php` registers it with `wp_enqueue_style`:
- the declarations of a child theme come first, then its parent's (WordPress loads the child's `functions.php`
  first); `ThemeStyleSource.handles()` lists the handles in that order. A handle declared twice keeps the first
  declaration's `src`, `ver`, `deps`, `media` and queue place (the first `wp_enqueue_style` registers it), and its file
  to inline is that of the last declaration with `path` (each `wp_style_add_data` replaces it), so a child redeclaring
  its parent's handle can have the parent's file inlined under the child's address;
- `src` is the file's URL in the declaring theme's directory, under the page's site URL, so a parent's style is in
  the parent's directory;
- `ver` is the declared one, else the active theme's `Version` (a child's version for its parent's styles too); an
  empty one or `0` prints WordPress's version, `7.1.3`, as WordPress's default version stands in for it;
- `media` is the declared one (`all` by default), `deps` the declared handles;
- with `path`, the theme file is the one the head may print inline.

`StylePrinter.print(queue, siteUrl, inlined, printed)` prints each handle once, after its dependencies; a handle
already in `printed` is skipped, and each printed one is added to it:
- a stylesheet kept as a file: `<link rel='stylesheet' id='{handle}-css' href='{src}?ver={ver}' media='{media}' />`
  and a line feed, the handle and the media escaped as `esc_attr` escapes them, the address as `esc_url` escapes it
  (a path from the site's root gets the site's URL in front; `ver` is rawurlencoded, after `&` when the address has a
  query), then the handle's inline CSS (`<style id="{handle}-inline-css">`);
- an inlined stylesheet: `<style id="{handle}-inline-css">`, the file's text, the handle's inline CSS after it, and
  `/*# sourceURL={src} */` (the address sanitised as `esc_url_raw` sanitises it; `{handle}-inline-css` when the handle
  has inline CSS of its own); a `</style` in the text is written `\3c\2f`;
- a handle without a file: its inline CSS only.

A handle that is not registered prints nothing, and neither does a handle that depends on one. A dependency cycle or a
handle depending on itself, which makes WordPress run out of memory, is cut where it closes: each handle prints once.

`StylePrinter.inline(queue, siteUrl, limit, printed)` is `wp_maybe_inline_styles`: of the queued handles not printed
yet, the ones registered with a `src` and a file are taken by file size, smallest first (equal sizes in queue order),
and inlined while their total stays within `limit` bytes, stopping at the first that would pass it. A file that can no
longer be read, or whose size is no longer the one the build recorded (a theme directory changed since), is linked
instead and counts for nothing; only the files the budget admits are read, each when the page prints. The file's
text is read as UTF-8: bytes that are not UTF-8 print as U+FFFD, where WordPress prints the bytes. The relative `url()`
references of an inlined file are rewritten as WordPress rewrites them: one after a lower-case `url(` (white space and
a quote allowed) that does not start with `/`, `#`, `data:`, `http:` or `https:` becomes the stylesheet's directory
from the site's root and the reference (`url(img/a.png)` in the theme `x`'s `css/a.css` becomes
`url(/wp-content/themes/x/css/img/a.png)`), `/./` folded, `..` kept. `StylePrinter.limit()` is
`quarkword.theme.inline-styles-limit` (40,000 by default, WordPress's `styles_inline_size_limit`).

WordPress's own stylesheets are never printed inline: their files are not part of QuarkWord, so they print as links
whose addresses answer 404 until the assets module serves them (an open gap), `wp-block-library`, the skip link's
style and the empty-template alert's style included. Scripts, script modules, the import map and module data print
nothing yet ("The footer").

#### Where styles print

On the block canvas of a block theme (a block template, or no template at all) the blocks render before the head, and
the head prints the page's style queue at `wp_head` priority 8, as WordPress's `wp_print_styles` does:
- first `wp-img-auto-sizes-contain` (its inline CSS once), on every page, content or not;
- then the handles the page's rendering queued, in the order they were first queued: the empty-template alert's style,
  then each block's styles as the block finished rendering (inner blocks before the block around them), a handle of
  another block library among them where it was queued;
- then what WordPress's `wp_enqueue_scripts` callbacks queue, in their order: at priority 1 the block style variation
  styles (`block-style-variation-styles`) and the blocks' custom CSS (`wp-block-custom-css`), each when a block
  queued it; at priority 10 `wp-block-library`; `classic-theme-styles` when neither the theme nor its parent has a
  `theme.json` (as on a classic theme's page); `global-styles`; the stored styles with CSS (`core-block-supports`,
  with the duotone support's block rules after the other stored rules, then `wp-style-engine-{store}`);
  `wp-block-template-skip-link` when the page's block template has content, whether a skip link printed or not (no
  `main` element), the empty-template alert included; then the theme's declared styles.

A handle already queued keeps its first place. The two handles of priority 1 depend on `wp-block-library` and
`global-styles`, so those two print just before the first of them: `wp-block-library`, `global-styles`, then the
blocks' custom CSS, before the stored block-support styles. The queue prints through `StylePrinter` with the
configured inline budget; the printed handles are kept in the request's render scope, so a later print of the same
page skips them.

`global-styles` is an inline style without a file, `<style id="global-styles-inline-css">`, whose items the global
styles module writes for the site and the page's address (`PageGlobalStyles`, see its README): the theme.json
stylesheet without block nodes, with a block theme's root custom CSS from its global styles at its end; then the
block items of the blocks outside `core/` and of each core block whose style the page queued, in the stylesheet's
order; then, on a block theme's canvas, the custom properties of the duotone presets the page's blocks used
(`:root{--wp--preset--duotone--<slug>:url(#wp-duotone-<slug>);}`), with or without a `theme.json`. The items are
joined by line feeds, and a `</style` in them is written `\3c\2fstyle`, as every inline style. The handle is
registered only when there are items: with none (WordPress reaches that only through its theme.json data filters),
neither `global-styles` nor the handles that depend on it print. `block-style-variation-styles` is an inline style
without a file, `<style id="block-style-variation-styles-inline-css">`: one stylesheet per block style variation
instance the page's blocks rendered (`is-style-<name>--<n>`, written by the global styles module), in the order the
instances were taken. There is no Additional CSS (D3).

The font faces print at `wp_head` 50 on every kind of page (`FontFacesStyle`), the `wp-fonts-local` element the global
styles module keeps for the page's address: after the block-level settings' rules on a block theme's canvas, after the
shortlink on a single page, on the REST API link's line when no canonical or shortlink line comes between them (that
link ends without a line feed), and before the site icon; on a classic theme's page before the late styles printed
before `</head>`. Nothing prints when no face survives, when the site's global styles cannot be written (the first
failure per site address and exception class is a warning) and outside a request. The bare support
style tags blocks add while they render (`AssetCollector.addSupportStyle`) print in the head at their own priority,
after every `HeadContributor` of that priority, in the order they were added: priority 1 after the title, 10 after
the link run. Nothing of one request's queue, inline CSS or printed handles reaches another request.

A block theme's page that a Qute template prints gets the head WordPress prints before a PHP template's content renders.
Its styles are taken when the shell prints `{head}`: `wp-img-auto-sizes-contain`; the styles the blocks the shell
rendered above `{head}` queued, in the canvas's order (with the block style variation styles and the blocks' custom CSS
after them); `wp-block-library`; `classic-theme-styles` when neither the theme nor its parent has a `theme.json`;
`global-styles`, holding the stylesheet with the root custom CSS of the merged global styles and, only for blocks
rendered above `{head}`, their block items and the custom properties of the duotone presets they used; the support
styles those blocks stored; the theme's declared styles. With the built-in shell nothing renders above `{head}`, so the
element holds the stylesheet only, as WordPress's (no item of a core block, no duotone custom properties): a theme that
wants the block items of its content in the head renders that content on the block canvas (a block template). The block
styles the content queued print in the footer as late styles (`wp_footer` priority 20, `print_late_styles`): each handle
the head did not print, in queue order, the blocks' custom CSS among them (after the `global-styles` element it depends
on, which the head printed). The handles the content queued may print inline, as WordPress's `wp_maybe_inline_styles`
runs again at `wp_footer` priority 1 with a fresh budget over every queued stylesheet that still has its file: the ones
the head linked count again, smallest first, and the pass stops at the first that would pass the budget, so a head link
can keep a late style a file. A handle queued while the footer prints stays a file. A block rendered after the head with
a block style variation instance queues `block-style-variation-styles` when the first instance registers it, before that
block's custom CSS, so the variation styles print among the late styles in that place. The block-support styles the
content stored after the head are not printed, as WordPress prints none it stores after its head. A shell that never
prints `{head}` prints no head styles and marks none printed, as a PHP template that never calls `wp_head()`: no
`wp-block-library`, `global-styles` or theme style; the blocks' custom CSS prints nothing (the `global-styles` it
depends on is never registered), and the block styles print in the footer as late styles.

When a site's global styles cannot be written (the resolver throws), the page is served without them: no
`global-styles` is registered, so the blocks' custom CSS prints nothing either, and every other style prints in its
place. The failure is logged as a warning once per site address and exception class (at most 1,000 of them while the
application runs), later ones at debug level.

The page's footer starts when the shell prints `{footer}` (WordPress's `wp_footer`): the handles queued by then are the
body's. On a classic theme's page and on a block theme's Qute page alike, a block the shell renders after `{footer}`
adds no item to the global styles, and its style, its stored block-support CSS, its duotone presets and its SVG
filter print nowhere, as WordPress renders it after its footer ran. A shell that never prints `{footer}` is a template
that never calls `wp_footer()`: none of the body's styles prints (no block style, no `global-styles` on a classic
page, no custom CSS, no duotone styles or filters); the head keeps only its own styles and, on a classic page, the
blank lines where the placeholders stood. A classic theme's block canvas is the exception: it reads the live style
queue whether its `qute/document.html` prints `{footer}` or not, as WordPress's canvas template always runs its footer.

A classic theme's page, Qute or block canvas alike, is printed in the shape WordPress 7.1's hoist leaves it.
WordPress prints a classic head before the content, captures the styles queued later and moves them into the head when
the page ends; QuarkWord renders the body (and assembles the footer) first and builds that head directly, never
rewriting printed markup. WordPress's filters that turn the hoist off have no counterpart (there are no hooks yet), so
this shape is always printed:
- `wp-img-auto-sizes-contain`, then on a block canvas the handles its blocks queued, in their order (a canvas renders
  before the head in WordPress too);
- `wp-block-library`: its `<link>`, or its inlined stylesheet followed by a blank line and its `sourceURL`; right after
  it a line feed, the late core block styles in block registry order (`BlockTypeRegistry.all()`: the core types in the
  core data's order, then the application's) and the library's own inline CSS in a `wp-block-library-inline-css-extra`
  element (the theme's declared block styles' CSS that goes to `wp-block-library` among it), when there are any; then
  a line feed;
- `classic-theme-styles` when the theme has no `theme.json`;
- the late styles of other block libraries in registry order, after a line feed, when there are any; then a line feed
  where WordPress's block styles placeholder stood, and where its global styles placeholder stood the `global-styles`
  element followed by a line feed (only the line feed when it has no items);
- the skip link's style on a block canvas whose template has content, then the theme's declared styles;
- the head's own lines up to priority 50 (the shortlink line among them), then `wp-fonts-local`, then the head's later
  lines (the site icon at priority 99);
- just before `</head>`, followed by a line feed: the other handles the body queued (the block style variation styles
  and the blocks' custom CSS among them, in the order they were first queued, after the `global-styles` element they
  depend on: the variation styles join the queue when the first instance registers them, before that block's custom
  CSS), the stored block-support styles (on a canvas with the duotone block rules), the handles queued while the
  footer was assembled, then `core-block-supports-duotone` with the duotone presets used and the duotone block rules.

The classic `global-styles` element holds the items WordPress writes when the footer starts (`wp_footer` priority 1):
the stylesheet, with no root custom CSS (neither the theme's `theme.json` nor the user's global styles), then the block
items of the blocks outside `core/` and of the core blocks whose style the head or the body had queued by then. It never
holds the duotone presets: the custom properties of the duotone presets the blocks used print in
`core-block-supports-duotone`, before `</head>`, on every classic theme's page, with or without a `theme.json` (the
presets of the user's global styles included). A block theme appends them to its `global-styles` element instead, on its
canvas (with or without a `theme.json`), and prints no `core-block-supports-duotone`.

The inline CSS of a theme's declared block styles whose generated handle WordPress's own styles do not register (a
style the theme itself declares under that handle does not count: WordPress enqueues it later) goes to
`wp-block-library` on every page: after the library's own inline CSS in its `wp-block-library-inline-css` element on a
block canvas and in a block theme's Qute page head, in the `wp-block-library-inline-css-extra` element on a classic
theme's page (with or without a `theme.json`).

The inline budget applies twice there, as in WordPress: to the head's queue, then to the late handles the body queued;
handles queued in the footer stay files. The bare support style tags blocks add on a classic theme's page belong to
its footer, where WordPress prints them ("The footer"). A theme declaring `wp-block-styles` gets
each rendered core block's `wp-block-{name}-theme` stylesheet after its style on a block theme's canvas; a classic
theme's pages get none, as in WordPress.

### The footer

The footer is every `FooterContributor` bean and every item the page's blocks added to `wp_footer` while rendering,
printed as WordPress's `wp_footer` prints them: by priority, the beans of one priority in their order, then the added
items of that priority in the order they were added.
- At priority 0, the playlist templates the first playlist of the page adds.
- On a classic theme's page, the bare support style tags blocks add, at their own priority (1 before the speculation
  rules, 10 after the items below); a block theme prints them in its head.
- At priority 10, first the speculation rules (`SpeculationRules`): for a visitor (no logged-in viewer) of a site
  with a `permalink_structure`, `<script type="speculationrules">`, a line feed, the rule, a line feed and
  `</script>`. The one `document` rule matches every link under the home path except the site's `wp-*.php` files and
  `wp-admin`, the uploads, content and plugins folders, the active theme's and its parent's folders (the active
  theme's first), links with a query string, `rel="nofollow"` links and links marked `.no-prefetch` or
  `.no-prerender`. Each path is its URL's path (PHP's `parse_url`), the characters `\ + * ? : { } ( )` escaped with a
  backslash and, with a colon in it, wrapped in braces; a path listed twice is listed once. The mode and eagerness
  are `quarkword.theme.speculation.mode` and `.eagerness` ("Configuration"). The JSON is written as WordPress writes
  it: `<` and `>` as `\u003C` and `\u003E`, `&` and `'` as they are, slashes unescaped and every character outside
  ASCII as a `\uXXXX` escape. The uploads path is the site's `wp-content/uploads`, an open gap in two cases: on a
  network site other than the main one WordPress excludes `…/wp-content/uploads/sites/<id>/*` where QuarkWord excludes
  `…/wp-content/uploads/*`, and a storage serving uploads under another address is not reflected.
- Then the duotone SVG filters the page's blocks used (`DuotoneFilters`), each once, first use first.
- Then the items the blocks added at priority 10, in the order they were added: the image lightbox's overlay, a
  classic theme's support style tags.
- At priority 20, a block theme's late styles ("Where styles print"); a classic theme's are in its head.

Script tags, script modules, the import map, module preloads and module data print nothing yet: their files come
with the assets module (an open gap), so the footer has none of WordPress's footer scripts, the interactivity
module's script and data, or the playlist's scripts. The emoji settings and loader scripts and the admin bar's markup
are not printed (D13). There are no `wp_footer` or `wp_speculation_rules_*` hooks yet.

### Page templates

The module implements core's `PageTemplateCatalog`: `pageTemplates(postType)` is WordPress's
`get_page_templates(null, postType)` for the current site's active theme, each template's key (the value a post's
`_wp_page_template` takes) mapped to its title, in WordPress's order.

A Qute template is a page template when its header names it. The header is a Qute comment of exactly this form:
`{!` alone on the first line, one header per line, and `!}` alone on the line after the last header.

```
{!
Template Name: Full Width
Template Post Type: post, page, book
!}
```

The headers are read as "File headers" describes, from the first 8,192 bytes of the file. So a header written on
the `{!` line is not read, and a `!}` at the end of a header line stays in its value (`End Mark !}`), as WordPress's
reader gives them for the same text.
- A Qute file stands for the PHP file of its path and is keyed so: `qute/page-templates/full.html` is
  `page-templates/full.php`, the value WordPress stores for that template.
- The files read are those directly in `qute/` and one folder down. Deeper files and the files of a folder named
  `CVS`, `node_modules`, `vendor` or `bower_components` (exactly; `Vendor` is read) are not, as in WordPress.
- `qute/document.html` is the document shell ("Rendering a page"), never a page template, even with a `Template
  Name` header, in the theme or its parent. WordPress has no shell file: it lists a classic theme's `document.php`
  with such a header like any other file. A `document.html` one folder down is an ordinary file.
- A file is offered when its `Template Name` is neither empty nor `0`; `0.0` and `-0.0` are titles. A missing name,
  an empty one and `0` all leave the file out.
- `Template Post Type` is a comma list, each entry sanitised as a key (ASCII letters lower-cased, then everything
  but `a-z`, `0-9`, `_` and `-` removed): `Post, page ,BOOK!,,` offers the template to `post`, `page`, `book` and the
  empty type name, and `post` with a NUL byte inside to `postx`. Without it, or when it is `0`, the template is for
  `page` only (`0` inside a list is a type). The types named get it whether they are public, registered or not.
- A title keeps a NUL byte or a `!}` inside it as written, and a byte sequence that is not UTF-8 reads as `?` (D6).
- The theme's files come first, then its parent's for paths the theme has no Qute file at: a theme's own file hides
  its parent's file of the same path, with or without a header. Within a theme the files are in WordPress's order,
  which is sorted: WordPress lists a theme's files with PHP's `scandir`, which sorts each folder's names. So the
  files go by name within each folder, byte by byte (ascending), each file by the name of its PHP file, and a
  folder's files where the folder's name sorts (`o/B.php`, `o/a-b.php`, `o/a.i.php`, `o/a.php`, then `o.php`), and
  QuarkWord's ascending byte order is WordPress's. Only the block template files that follow are unsorted in
  WordPress, as "Block templates" says.
- Then, for a public post type (`attachment` included) on a theme with block-templates support, every block template
  of `BlockTemplates.all()` that `isCustom` marks, keyed by its slug and titled as "Block templates" says: neither one
  of WordPress's default template types nor a stored template the Site Editor made from one of its suggestions. Such
  a suggestion is not offered and a REST `template` naming it is refused, yet a post that names it still renders
  with it ("Choosing the template"); a suggestion stored under a file's slug takes the file's place, so neither is
  offered. For a template with a theme file, the slug's `customTemplates` entry decides the types: its `postTypes`
  (an empty list offers it to none), `page` when it names none; a template without an entry, and a stored template
  without a file, is offered to every public type. A block template with the key of a Qute template takes its place,
  with its own title.
- Titles are given as written: a `<script>` in a `Template Name` stays in the title, to be escaped where it is
  printed, as WordPress leaves it.
- A stored template is listed with its title as "Block templates" gives it, a derived title included (`Post: Hello
  world!`, `Not found: Page (about)`), as in WordPress's list.
- Each installed theme's Qute headers are read once, when the catalog is first used; the stored templates are read
  on every call, for the current site only.

### Theme files

Every installed theme's files are served under `/wp-content/themes/<stylesheet>/<path>`, the URLs `fileUri` gives,
as a web server serves WordPress's themes folder. Every site uses the same files, so any site's address may come
first: up to four leading path segments are allowed (`/site2/wp-content/themes/...`), and they are not checked against
the network's sites. A subdirectory network's rewrite rules map every site's prefix to the same files in WordPress
too, so `/not-a-site/wp-content/themes/...` serves the file as well; only up to four segments are accepted.

- `GET` and `HEAD` only; other methods are left to the other routes of the application.
- The path is taken as the request sent it, each segment percent-decoded once as UTF-8 (an encoded `%2e` stays `.`
  and is refused below, a double-encoded `%252e` names a file called `%2e`). Anything after `?` is ignored, so the
  `?ver=` of a theme file URL serves the same file.
- The stylesheet is the first segment, or the first two for a theme in a group (`qwa-group/qwa-nested`), matched
  exactly, with its case.
- Only a file the build indexed for that theme is served; a file added to a theme directory after the build is not.
  A file of a theme directory is opened as `ThemeFile.open()` opens it: it must still be a regular file whose real
  path lies inside its theme.
- The answer is the whole file, streamed in 64 KiB chunks whatever its size, with:
  - `Content-Type` from the extension, in any case: `css` `text/css`, `js` `text/javascript`, `json`
    `application/json`, `html` `text/html`, `txt` `text/plain`, `svg` `image/svg+xml`, `png` `image/png`, `gif`
    `image/gif`, `jpg` and `jpeg` `image/jpeg`, `webp` `image/webp`, `avif` `image/avif`, `ico`
    `image/vnd.microsoft.icon`, `woff2` `font/woff2`, `woff` `font/woff`, `ttf` `font/ttf`, `otf` `font/otf`, and
    `application/octet-stream` for anything else;
  - `Content-Length`, the size of the file as it was opened;
  - `X-Content-Type-Options: nosniff`;
  - `Cache-Control` from `quarkword.theme.asset-cache-control` (`public, max-age=31536000, immutable` by default;
    none when it is set empty).
- There are no byte ranges and no conditional requests: a `Range` header is ignored and the whole file is sent
  with 200, and no `ETag` or `Last-Modified` is sent, so `If-None-Match` and `If-Modified-Since` are ignored. The long
  cache lifetime and the version in each URL stand in for revalidation.

Hardening (security). These requests answer 404 with an empty body, logged at DEBUG at most, so a flood of them
leaves the log as it was:
- a path with an empty, `.` or `..` segment, or a segment starting with a dot (`/.git/config`, `/assets/.env`): such
  files are never indexed (D7), and the path is refused before any theme is looked up;
- a segment holding a backslash, a NUL or an encoded `/` (`%2f`), an escape that is malformed or not UTF-8 (an
  overlong form included), and a path too long for any file (over 4,096 characters inside the theme);
- a file under `qute/` (the theme's Qute templates are its source, never served) and a file ending in `.php` in any
  case (QuarkWord never runs PHP, and a theme's PHP source is not served);
- a stylesheet that is not installed or differs in case, a directory, `style.css/`, and a file that was removed, or
  became a link pointing out of its theme, a directory or a named pipe after the build.

Before any route, the HTTP server refuses a malformed escape (`%zz`) and a raw backslash with 400, and a request
line longer than `quarkus.http.limits.max-initial-line-length` (4,096 bytes by default) with 414.

A web server in front of WordPress gives its own error for most of these (WordPress itself is never reached, or
answers its 404 page for a missing file); QuarkWord answers each with a plain 404. Requests outside
`/wp-content/themes/` are passed on.

Residual races, open only to someone who may already change the theme's files: a file of a theme directory swapped
for a named pipe in the instant between its check and its open would hold one worker thread until something writes
to the pipe; and since the check after opening looks at the path again, not at the opened file, a file (or one of
its directories) swapped for something else and swapped back between the open and that check is not noticed.

### Parity with WordPress's default theme

WordPress's default theme, Twenty Twenty-Five 1.5, is the measure of this module. `testing/wp-default-theme` converts
it at build time from the pinned release archive into a jar theme (its files copied, its PHP patterns converted to
`.html` and `.qute.html` pattern files, its `functions.php` read as data into a `quarkword-theme.json`; test scope
only, the converted files exist only under `target/`). Two applications install it:

- `integration-tests/core-blocks` compares it with WordPress 7.1.3 running the same theme on the same fixture site
  (`PageParityDbTest`, `-Pwp-parity`, PostgreSQL and MySQL). WordPress renders each page through `wp()` and its
  template loader; QuarkWord through `ThemePageRenderer`. Each page is compared whole: the status, the head, the body
  and the main query, at an inline style budget of 0, so every style prints as a link and the inlined text of
  WordPress's own style sheets is never compared. The pages are the front page, a post, pages and a child page, a page
  with a custom template, the category, tag, author and date archives, searches with and without results, a path that
  names nothing (404), the second page of posts, a protected post before and after its password, a static front page
  with its posts page, a site that asks search engines not to index it, and pages whose site name, tagline, search
  query, author name, category or post title hold markup. The same run renders the theme's template parts, its post
  format binding source, its pattern and category registries and each of its patterns (the core-blocks README).
- `integration-tests/theme` installs it beside its own test themes and checks fixed WordPress strings and counts on
  it: its patterns and categories in the REST API, its theme record and page templates, its front and 404 pages' body
  classes and skip link, its served files, a site on it beside a site on another theme, and fifty front pages within
  a time bound; `ThemeAppIT` repeats the page and file checks in the packaged application, as a native executable in
  CI.

What the comparison leaves out is listed, never hidden:

- WordPress's side drops the design non-goals (D13) and the feed links, which QuarkWord does not print yet (the feed
  slice). Logged-in pages, the admin bar and the preview page are not compared.
- Interactivity directives are compared as the blocks write them: directive processing is off on both sides (a
  harness rule, core-blocks D33), so neither page carries the processed directive attributes.
- A closed list of elements is removed from both pages, each one an open gap of the scripts slice, matched by its tag
  and identifying attributes: the import map, module preloads, script modules, module data and scripts
  (`comment-reply` included). The theme.json global styles element (`global-styles`), the block style variation styles
  and the font faces are compared byte for byte on every page.
- QuarkWord resolves the theme's settings through the global styles module, and every page run first compares the
  resolver's settings, styles and `wp_theme_has_theme_json()` with the ones WordPress resolved for the theme, recorded
  by the harness, naming the first path that differs before any page is compared.
- An open gap a page would still show is a line of `integration-tests/core-blocks`'
  `page-parity-known-differences.txt`, tagged with its slice in place of a label, and asserted both ways (it still
  differs, and it is used); none is left. Every byte of the compared pages, ids aside (each side's post, term and user
  ids are normalised), is WordPress's.
- `ClassicPageParityDbTest` (`integration-tests/core-blocks`) compares a classic theme's whole pages live: a harness
  classic theme whose `index.php` prints its head and footer around one block markup, and its Qute twin. The classic
  hoist's `global-styles`, `wp-fonts-local`, the late `block-style-variation-styles` and the blocks' custom CSS are
  compared byte for byte.
- The module's page tests and `integration-tests/theme` compare whole pages with the pages WordPress printed for the
  same own theme files, kept as test resources. WordPress's `global-styles` element holds WordPress's CSS, which is
  not kept in the tree: the expected pages and literals hold its digest line instead (its length and SHA-256, see
  `testing/wp-oracle`), and the page under test is digested the same way, so every byte of the element is still
  compared. The element must hold none of the values those tests write as tokens (the site's or an upload's address),
  which the tests check.
- Response headers are not compared here (the command-line harness records the status only, and the theme changes no
  header); the HTTP comparison with the theme belongs to the front parity harness of the scripts slice. The pages
  fixture has no site icon sizes, so the icon tags are pinned on own themes' pages, and every page case asks for a
  canonical URL (a page WordPress redirects fails the case).

## Configuration

Every key is checked with the other `quarkword.*` keys. These are fixed when the application is built:

| Key | Default | Meaning |
|---|---|---|
| `quarkword.theme.directories` | none | Directories of themes on disk, each read as a theme root. A relative path is taken from the directory the build runs in; the application reads the files at the absolute place the build found them. |
| `quarkword.theme.default` | the only installed theme | The stylesheet of the default theme. It must name an installed theme, and it is needed when more than one theme is installed. With no theme installed, the build fails. |

These are read when the application starts:

| Key | Default | Meaning |
|---|---|---|
| `quarkword.theme.asset-cache-control` | `public, max-age=31536000, immutable` | The `Cache-Control` header of every theme file served under `/wp-content/themes/`. An empty value sends none. A value with a control character fails the start. |
| `quarkword.theme.inline-styles-limit` | `40000` | The most bytes of stylesheets a page prints inline in place of links (WordPress's `styles_inline_size_limit`); `0` links every stylesheet. A negative value fails the start. |
| `quarkword.theme.speculation.mode` | `auto` | The speculation rules' mode: `prefetch`, `prerender`, or `auto` for WordPress's default, `prefetch`. Any other value fails the start. |
| `quarkword.theme.speculation.eagerness` | `auto` | The speculation rules' eagerness: `conservative`, `moderate`, `eager`, or `auto` for WordPress's default, `conservative`. Any other value fails the start, `immediate` included, which WordPress refuses for these rules (it prints its default instead). |

## Differences from WordPress

| Label | Difference |
|---|---|
| D1 | A `stylesheet` option that names no installed theme exactly (no option, a value that is not a text, an empty text, a name no installed theme has, also a name with a trailing `/`, another case, a group directory, or a theme of a group without its group) renders the default theme (`quarkword.theme.default`), and a `template` option that is not the active theme's own template is ignored (the theme's own parent is used). Each is logged once per site and stored value, and the options are left as stored. WordPress gives visitors a blank 200 page and users who may switch themes a 500 error page, takes everything it reads through the `template` option from the theme that option names (the templates, `get_template_directory_uri()` and so the REST `template_uri`, a theme-mod default's `%1$s`, and `get_theme_file_uri()`'s fallback) while only `wp_get_theme()->parent()` and the REST `template` field keep the theme's own parent, and switches the options only when an administrator opens the themes screen. WordPress also takes a name with a trailing `/` as the theme it names, and a group directory as an existing broken theme. |
| D2 | A theme WordPress would keep but that breaks later stops the build instead, so it is never installed: a broken theme (missing or invalid parent, a theme naming itself, a third generation, no index template, no `style.css`), with WordPress's message; a `theme.json` that is not a JSON object (an empty one included); one stylesheet installed in two places; a theme over the build's bounds (20,000 files and directories, 32 directory levels, a `theme.json` or `quarkword-theme.json` over 4 MiB); and a default theme that is not clear. WordPress keeps such a theme, hides a broken one from theme lists and still answers a single REST lookup of it, and fails or renders broken output when it is used. |
| D3 | No theme switching at run time beyond the site options, no theme previews (`?wp_theme_preview=`), no Customizer, and no `switch_theme` side effects (`current_theme`, `theme_switched`, the widget snapshot, `theme_switch_menu_locations`, the block theme's `wp_classic_sidebars` mod). These are design non-goals. There is no Additional CSS (`custom_css`), which only the Customizer writes, so the `wp-custom-css` style WordPress prints at the end of a classic theme's head never prints, and a block theme's `global-styles` element never holds it (WordPress adds it there, between the stylesheet and the root custom CSS of the global styles). |
| D4 | Every installed theme is available to every site of a network. There is no network enabling of themes (`allowedthemes`); this is a design non-goal. |
| D5 | A support argument that WordPress stores and then fails on with a fatal error stops the build: a `post-thumbnails` argument that is not a list (or object), a `custom-logo` argument that is not an object (or list), `null` and `false` included, and a `custom-header` or `custom-background` argument that is a text, a number or `true`. WordPress stores such a call, and its next use of the support is a fatal error. |
| D6 | A byte sequence in a `style.css` header that is not UTF-8 (a Latin-1 byte, or a character cut at the 8,192-byte limit) reads as one `?` per invalid sequence (each maximal invalid part: two Latin-1 bytes give `??`), as WordPress's REST JSON prints it. WordPress keeps the raw bytes, so its HTML pages carry them as they are; QuarkWord never writes bytes that are not UTF-8 into a page. The same holds for the raw text of a template file shown to a visitor in place of an empty template: each byte sequence that is not UTF-8 prints as U+FFFD, where WordPress prints the byte (`caf` and the Latin-1 `é` byte print as `caf` and U+FFFD). |
| D7 | Symbolic links that point outside a theme (or, for a theme directory, outside its theme root) are not followed, and a directory inside a group whose name starts with a dot or is `CVS` is not a theme. WordPress follows such links, and skips dot-named and `CVS` directories only at the top of a theme root: inside a group it installs them as themes (`group/.hid`, `group/CVS`). A dot-named directory is not installed because QuarkWord's theme file route never serves a path with a dot-named segment; a `CVS` directory inside a group is not installed because WordPress skips `CVS` at the top of a root, and QuarkWord reads a group as it reads the top (the file route serves a theme's own `CVS` folder like any other). A group holding only such a directory fails the build as a directory without a `style.css`. `fileUri` never looks at the file system: a name that leaves the theme (`..`, `../other/style.css`), an empty directory of the theme and a dot-named file of the theme give the parent's URL, where WordPress's `file_exists` finds them and gives the theme's URL. This concerns URLs only; no file is read. A dot-named file or folder, never indexed nor served, is also never a template part, block template or Qute slot: WordPress reads `parts/.hidden.html` as the part `.hidden` and `parts/.git/x.html` as the part `.git/x`, and the template-part block renders them; it lists `templates/.x.html` as the block template `.x`. Security: version-control data and editor backups are never theme content. |
| D8 | (no longer a difference: reserved and never used) |
| D9 | A template-part slug holding a NUL byte finds no theme file; WordPress stops the page with an error. A `_wp_page_template` value that names a file path (`templates/index.html`) or a core compatibility file (`header.php` without a Qute template), and a template candidate whose name has an empty, `.` or `..` segment (`./single.php`, `/single.php`, `page-templates//full.php`), a backslash or a colon (`ab:c.php`), name no template: the next candidate answers. WordPress includes such a file as the whole page (a block template's markup unrendered, or core's compatibility header), and finds a theme file whose name holds such segments or characters. Security and corrupt-markup grounds: QuarkWord renders only theme templates and never includes a file by a stored path. |
| D10 | An entry of a `templateParts` or `customTemplates` list in `theme.json` whose `name` is a list or an object is skipped, and a `customTemplates` entry whose `postTypes` is neither a list nor an object (a text, for one) applies to `page`. WordPress fails with a type error on each: on the name as soon as it reads the list, and on such a `postTypes` when it lists the page templates. |
| D11 | (no longer a difference: reserved and never used) |
| D12 | (no longer a difference: reserved and never used) |
| D13 | The design non-goals WordPress prints and QuarkWord does not. In the head: the RSD link (`<link rel="EditURI" type="application/rsd+xml" title="RSD" href="…/xmlrpc.php?rsd" />`, on the REST links' line), the generator meta (`<meta name="generator" content="WordPress 7.1.3" />`), the oEmbed discovery link of a singular page and the oEmbed host script, and the emoji styles (`wp-emoji-styles-inline-css`) and detection script. The admin bar: its `dashicons` and `admin-bar` styles, its markup at body open (or, for a theme that never opens the body, in the footer at `wp_footer` priority 1000) and the `admin-bar no-customize-support` body classes. At the end of the footer: the emoji settings (`<script id="wp-emoji-settings" type="application/json">`) and the emoji loader module script. Without the RSD link the canonical link, or the next item of the head, follows the REST links on the same line, as WordPress prints it once those items are removed. Design non-goals: emoji, the generator, RSD, oEmbed discovery and the admin bar. |
| D14 | A classic theme whose index is an `index.php` presence file and that has no Qute template for the request renders an empty page with the request's status (200, or 404 for a missing page). WordPress runs that PHP file. PHP themes are not run, a design non-goal. |
| D15 | A theme Qute file (a template or `qute/document.html`) that fails the build's check (a parse error, or a section, namespace, root or member outside the Qute API) stops the build with an error naming the file, the line and the expression. A directory theme's Qute file edited after the build that then does not parse or fails to render answers 500 with an empty body and an error log naming the theme and the file, logged once per file and message, not on every request. WordPress stops on a PHP error in a theme file when the page runs it, with its critical-error page. |
| D16 | A pattern file without a `Slug`, or whose `Title` is missing or empty, stops the build, naming the file; WordPress skips it with a notice. A broken theme never reaches a running application (as D2). |
| D17 | A theme's patterns are `patterns/**/*.html` files, the header in a leading HTML comment, and `patterns/**/*.qute.html` files, the header in a leading Qute comment and the markup rendered for each site; WordPress reads only `patterns/**/*.php` files, runs them, and ignores `.html` files. QuarkWord never runs PHP. |
| D18 | A shell that prints `{head}` twice prints the whole head twice; WordPress's second `wp_head()` prints only the callbacks that print on every call (the title, the robots meta, the REST, canonical and short links), not the styles it printed already. A shell that prints `{body}` twice prints the template's text twice, rendered once; WordPress runs a template it includes twice again. A page with two heads or two bodies is broken markup in both; QuarkWord keeps one assembled head and one rendered body. |
| D19 | (no longer a difference: reserved and never used) |
| D20 | (no longer a difference: reserved and never used) |
| D21 | (no longer a difference: reserved and never used) |
| D22 | (no longer a difference: reserved and never used) |
| D23 | (no longer a difference: reserved and never used) |
| D24 | (no longer a difference: reserved and never used) |
| D25 | The theme files in a list of block templates or template parts (the block templates view the REST routes read: `get_block_templates`) come in the order of the theme's file index, folder by folder by the bytes of each name, so `page-wide.html` comes before `page.html`; WordPress lists them in the order its directory iterator gives, which depends on the file system. The stored rows still come first and a theme's files before its parent's, as in WordPress. |
| D26 | (no longer a difference: reserved and never used) |
