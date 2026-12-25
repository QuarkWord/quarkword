# WordPress core block data for tests

WordPress 7.1.3's core block data, extracted at build time from the pinned release archive, for the tests of the
modules that work with core blocks (blocks-render, core-blocks, theme-qute, the core blocks integration test). Test
scope only: never published, never in the BOM.

## What the build extracts

`ExtractCoreAssets` runs at `process-classes`. It takes the release archive through testing/wp-oracle's pinned
download (fetched once into `.cache/wp-source/` of the project root and SHA-256 checked there) and runs
`CoreAssetExtraction`, which writes under `target/classes/org/quarkword/wpcoreassets/7.1.3/`:

- `wp-includes/blocks/<name>/block.json`: every core `block.json`, unchanged;
- `wp-includes/images/icon-library/<file>.svg`: every icon of the icon library, unchanged;
- `data/icons.json`, `data/social-services.json` and `data/playlist-templates.html`: the icon manifest, the social link
  services and the playlist templates, which WordPress keeps in PHP source, as JSON and HTML;
- `data/style-handles.json`: the style handles WordPress registers for the core blocks, with their stylesheets;
- `data/block-order.json`: the order in which WordPress registers the core blocks;
- `data/core-patterns.json`: the core block patterns WordPress registers while the theme supports
  `core-block-patterns`, in its order: the name (`core/<file>`) and the fields of each pattern file, in English;
- `data/core-pattern-categories.json`: the core pattern categories in registration order, with their labels and
  descriptions, in English;
- `wp-includes/theme.json` and `wp-includes/theme-i18n.json`: WordPress's core theme.json defaults and their
  translatable paths, unchanged (the extraction stops when either is missing);
- `index.txt`: every file above, sorted.

The extractor checks the archive's SHA-256 first, reads only `wordpress/wp-includes/`, and reads the PHP sources
with a fail-closed reader of their literal grammar, never with php. It writes nothing unless every file has the
sum `src/main/resources/org/quarkword/testing/wpcoreblocks/wp-core-assets-7.1.3.sha256` expects, and then moves the
whole tree into place.

The core patterns come from one function of `wp-includes/block-patterns.php`, the one that registers the core
patterns and categories, read in its exact shape: the `core-block-patterns` support check, the literal list of pattern
names, the loop that requires each `block-patterns/<name>.php`, marks it `core` and registers it as `core/<name>`, then
one category registration per category, each with an `_x` label and an `__` description. Any other statement in that
function stops the extraction; the rest of the file (the patterns WordPress loads from wordpress.org) is never read.
Each listed pattern file is evaluated by a closed evaluator (`CoreAssetExtraction.evaluatePattern`): string literals,
concatenation and arrays, the translation calls (`__`, `_x`, `esc_html__`, `esc_html_e`, `esc_html_x`, `esc_attr__`,
`esc_attr_e`, `esc_attr_x`, in English), `esc_html` and `esc_attr` (`'` as `&#039;`, an entity already there kept),
`esc_url` over an `http(s)` URL literal of URL-safe characters, `wp_kses_post` over text with a few plain inline tags,
`printf` with `%s` and `%n$s`, `echo`, and `get_template_directory_uri()` only inside `esc_url` with a URL-safe literal
tail, which becomes the token `{theme:templateUri}` (the parent theme's URL, resolved per site). A variable, a
condition, any other call or construct, an unknown entity or tag, an input WordPress would print otherwise (a numeric
entity of a code point it does not keep, `<br/>` in `wp_kses_post`, `%0a`/`%0d` in `esc_url`), a listed file that is
missing or a pattern field
the extractor does not know stops the extraction, naming the file and the token.

The data is WordPress's, licensed GPL-2.0-or-later (see `NOTICE`): it exists only as build output. The sources hold
the extractor and the expected sums, nothing else from WordPress. The extractor is one JDK-only source file, and the
`quarkword-themes` repository builds the production data jar `quarkword-wp-core-assets` with a byte-identical copy,
so tests and applications read the same tree.

A build without the archive in the cache downloads it once (about 37 MB). `-DwpSourceDir=<dir>` points the cache
elsewhere.

## The default theme conversion

The extractor also converts the release's default block theme (`CoreAssetExtraction.convertDefaultTheme`), which
testing/wp-default-theme runs at build time to package the theme for tests. It reads only
`wordpress/wp-content/themes/twentytwentyfive/` and writes under `META-INF/quarkword/themes/twentytwentyfive/` of the
output directory: `style.css`, `style.min.css`, `theme.json`, `screenshot.png` and every file under `templates/`,
`parts/`, `styles/` and `assets/`, unchanged, and each `patterns/<name>.php` converted (`convertPattern`) to
`patterns/<name>.html`: the file's header comment (the text between its leading `/**` and `*/`, unchanged) as an HTML
comment, a line feed, then the markup the file prints, from the closed evaluator above. A pattern whose markup holds
the theme's URL becomes `patterns/<name>.qute.html` instead, with the header as a Qute comment and the URL as
`{theme:templateUri}`. `readme.txt`, `contributing.txt`, `package.json` and `package-lock.json` are not converted.

The theme's `functions.php` becomes the theme declaration `quarkword-theme.json` (`defaultThemeDeclaration`). The file
is read as data, never run, and only in the shape it has: guarded functions (`if ( ! function_exists( ... ) ) :`), each
hooked with `add_action`, whose bodies make only the calls of their hook with literal arguments:
`add_theme_support` and `add_editor_style` on `after_setup_theme`; on `wp_enqueue_scripts` the two variables of the
style file name (`SCRIPT_DEBUG` read as false), `wp_enqueue_style` with the theme's version and `wp_style_add_data`
with the same file to inline; `register_block_style`, `register_block_pattern_category` and
`register_block_bindings_source` on `init`. A binding source must be one QuarkWord provides
(`twentytwentyfive/format`), and the guarded function it names as its callback, which has no hook, is not read. The
declaration lists, in this order, `version`, `supports`, `editorStyles`, `styles` (without `ver`, so the active
theme's version applies, and with `path`), `blockStyles`, `patternCategories` and `bindingSources`, each in call order.
A style or editor style file must be a file of the converted theme.

Any other file or folder at the theme's root or in `patterns/`, a pattern file that does not open with its header
comment, a header holding `-->`, `--!>`, `{!` or `!}` (or opening with `>` or `->`) or ending past the first 8 KiB,
a Qute pattern whose markup holds a `{` that is not followed by `"` or `}` and does not start the token, a pattern file
that returns a value, anything the evaluator refuses, a theme without `functions.php`, or any statement, call, hook,
variable or argument of `functions.php` outside its shape stops the conversion, naming the file and the token. It writes
nothing unless every file has the sum of testing/wp-default-theme's `wp-default-theme-7.1.3.sha256`. On the command
line, `--default-theme` converts and checks, and `--write-default-theme-sums` converts and writes that sums file.

## Using it in tests

- `CoreAssets` reads the extracted tree: `index()`, `blockNames()`, `blockJson(name)`, `json(path)`, `read(path)` and
  `expectedSums()`.
- `CoreBlockFixtures` is a block type provider of core types built with `BlockType.fromBlockJson` from the extracted
  files, with the handles WordPress gives them: twelve common types by default, `of(names)` or `all()` for others.
  `styleHandles(blockTheme)` lists the style handles WordPress registers for a block or a classic theme.
- `TestHeadingRenderer` renders `core/heading` as WordPress does (the `wp-block-heading` class on its first tag).

Neither class is a CDI bean, so an application that registers its own `core/paragraph` is not disturbed. A test
application declares bean subclasses in its own test sources:

```java
@ApplicationScoped
static class CoreTypes extends CoreBlockFixtures {}

@ApplicationScoped
static class HeadingRenderer extends TestHeadingRenderer {}
```

The core blocks integration test takes the module at compile scope, so its packaged and native applications hold the
data; that module is never published or deployed.

## Tests

- `CoreAssetExtractionTest` checks the extracted tree against its sums and runs the extractor on crafted archives: a
  wrong archive digest, an entry that leaves the tree, PHP the reader does not know, a file whose sum differs, a
  missing source, an archive without a widget block and one without the core `theme.json` or `theme-i18n.json` each
  stop it, with nothing written; those two files are copied byte for byte. It lists the eleven core
  patterns and the 21 categories, and stops the extraction on crafted pattern files and registration functions outside
  the evaluator's grammar.
- `PhpLiteralReaderTest` covers the reader of the PHP literals.
- `CoreBlockHandlesTest` checks every core type's handles against the table recorded from WordPress's block type
  registry (`core-block-handles.json`).
- `CoreAssetPhpParityTest` (`-Pwp-parity`, php 8.4) boots WordPress 7.1.3 without a database, on a classic theme and
  on Twenty Twenty-Five, and compares the icon manifest, the social link services, the playlist templates (byte for
  byte), the registered style handles with their stylesheets and the registration order with the extracted files, and
  the core patterns and categories with WordPress's pattern registries; the extracted core `theme.json` and
  `theme-i18n.json` must be the release's files, byte for byte.
- `ThemePatternEvaluationPhpParityTest` (`-Pwp-parity`) evaluates every pattern file of Twenty Twenty-Five from the
  pinned archive and compares each output, with the token replaced by WordPress's `get_template_directory_uri()`, with
  what including the file prints on WordPress. The evaluated files stay under `target/theme-patterns/`.
- `CoreAssetExtractionTest` also converts crafted default themes: the files copied, the patterns converted and the
  declaration written from a made-up `functions.php`, every input outside the conversion's shape (in the pattern files
  and in `functions.php`) stopping it with nothing written, and the bounds of a theme of 5,000 pattern files and of a
  4 MiB pattern.
- `DefaultThemePhpParityTest` (`-Pwp-parity`) converts the default theme of the pinned archive under
  `target/default-theme-check/`, checked against testing/wp-default-theme's sums, and compares it with WordPress booted
  on the theme: the converted folder holds WordPress's list of the theme's files without the five left out and with the
  declaration, each pattern WordPress registers for the theme has a converted file holding the pattern file's header
  comment and what including the file prints on WordPress, and the declaration registers what WordPress registers for
  the theme (its post formats, editor style sheet, style sheet with its source, dependencies, version, media and file
  to inline, block style, pattern categories and binding source).

```bash
mvn -pl testing/wp-core-blocks -am verify -Pwp-parity \
  -Dtest='CoreAssetPhpParityTest,ThemePatternEvaluationPhpParityTest,DefaultThemePhpParityTest' \
  -Dsurefire.failIfNoSpecifiedTests=false
```

## A new WordPress release

Run the extractor with `--write-sums` on the new archive to write the sums file, review the changed files, and pin the
same sums in the themes repository, whose extractor must stay byte-identical to this one. Do the same for the default
theme with `--write-default-theme-sums` and testing/wp-default-theme's sums file.

## Source policy

No WordPress file is committed here. The PHP the parity test runs is WordPress itself, booted as an oracle; the
driver `src/test/php/core-assets-driver.php` is QuarkWord's.
