# QuarkWord Theme Qute

Installed themes for QuarkWord sites, read as WordPress reads them. A theme is a directory with a `style.css` whose
header comment names it, packaged in a jar or kept in a directory on disk.

## Installation

```xml
<dependency>
  <groupId>org.quarkword</groupId>
  <artifactId>quarkword-theme-qute</artifactId>
</dependency>
```

The extension brings `quarkword-core`, `quarkword-persistence`, `quarkword-lib-wp-kses` (the header sanitising),
`quarkword-lib-wp-formatting` (the texturized description) and the Quarkus HTTP layer.

## Using it

### Installing themes

Themes are found when the application is built, in two kinds of theme root:
- the folder `META-INF/quarkword/themes/` of the application (its `src/main/resources`) and of each dependency. A jar
  holding that folder is read whether or not it has a Jandex index, so a theme can ship as a plain jar. Its files are
  read from the class path, also in a native executable;
- each directory listed in `quarkword.theme.directories`. Its files are read from disk when the application runs, at
  the place the build found them.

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

## Configuration

Fixed when the application is built; every key is checked with the other `quarkword.*` keys.

| Key | Default | Meaning |
|---|---|---|
| `quarkword.theme.directories` | none | Directories of themes on disk, each read as a theme root. A relative path is taken from the directory the build runs in; the application reads the files at the absolute place the build found them. |
| `quarkword.theme.default` | the only installed theme | The stylesheet of the default theme. It must name an installed theme, and it is needed when more than one theme is installed. With no theme installed, the build fails. |

## Differences from WordPress

Labels D1 and D3 to D5 are reserved for the rows of the theme declaration and the active theme; D8 is held in reserve.

| Label | Difference |
|---|---|
| D2 | A theme WordPress would keep but that breaks later stops the build instead, so it is never installed: a broken theme (missing or invalid parent, a theme naming itself, a third generation, no index template, no `style.css`), with WordPress's message; a `theme.json` that is not a JSON object (an empty one included); one stylesheet installed in two places; a theme over the build's bounds (20,000 files and directories, 32 directory levels, a `theme.json` or `quarkword-theme.json` over 4 MiB); and a default theme that is not clear. WordPress keeps such a theme, hides a broken one from theme lists and still answers a single REST lookup of it, and fails or renders broken output when it is used. |
| D6 | A byte sequence in a `style.css` header that is not UTF-8 (a Latin-1 byte, or a character cut at the 8,192-byte limit) reads as one `?` per invalid sequence (each maximal invalid part: two Latin-1 bytes give `??`), as WordPress's REST JSON prints it. WordPress keeps the raw bytes, so its HTML pages carry them as they are; QuarkWord never writes bytes that are not UTF-8 into a page. |
| D7 | Symbolic links that point outside a theme (or, for a theme directory, outside its theme root) are not followed, and a directory inside a group whose name starts with a dot or is `CVS` is not a theme. WordPress follows such links, and skips dot-named and `CVS` directories only at the top of a theme root: inside a group it installs them as themes (`group/.hid`, `group/CVS`). QuarkWord's theme file route never serves such paths, so it does not install them; a group holding only such a directory fails the build as a directory without a `style.css`. |
