# WordPress default theme for tests

WordPress 7.1.3's default block theme, converted at build time from the pinned release archive into a jar theme, for
the tests and test applications that compare QuarkWord's pages with WordPress's on that theme. Test scope only:
never published, never in the BOM.

## What the jar holds

`ExtractDefaultTheme` runs at `process-classes`. It takes the release archive through testing/wp-oracle's pinned
download (fetched once into `.cache/wp-source/` of the project root and SHA-256 checked there) and runs
`CoreAssetExtraction.convertDefaultTheme` (testing/wp-core-blocks), which writes under
`target/classes/META-INF/quarkword/themes/twentytwentyfive/`:

- `style.css`, `style.min.css`, `theme.json`, `screenshot.png` and every file under `templates/`, `parts/`, `styles/`
  and `assets/`, unchanged;
- `patterns/<name>.html` for each `patterns/<name>.php` of the theme: the file's header comment, unchanged, as an HTML
  comment, a line feed, then the markup the file prints in English, evaluated by the extractor's closed pattern
  evaluator;
- `patterns/<name>.qute.html` in place of `.html` for a pattern whose markup holds the theme's URL: the header comment
  as a Qute comment and the URL as `{theme:templateUri}`, resolved per site when the pattern is read;
- `quarkword-theme.json`, the theme declaration, from the theme's `functions.php` read as data and never run: its post
  formats, its editor style sheet, its style sheet (with the file to inline and the active theme's version), its
  block style, its two pattern categories and the post format binding source QuarkWord provides.

The theme's `readme.txt`, `contributing.txt`, `package.json` and `package-lock.json` are not converted; no PHP file
is in the jar. Any other file or folder at the theme's root, any other file in `patterns/`, a pattern file outside the
evaluator's grammar, a header comment that would end the wrapping comment early or end past the first 8 KiB, a Qute
pattern whose markup would print another Qute expression, a pattern file that returns a value, or a `functions.php`
outside the shape the extractor reads stops the build, naming the file and the token. Nothing is written unless every
converted file has the sum `src/main/resources/org/quarkword/testing/wpdefaulttheme/wp-default-theme-7.1.3.sha256`
expects; the tree is built beside its final place and moved there whole.

A test application that has the jar on its class path installs the theme as a jar theme: the theme module makes any
jar holding `META-INF/quarkword/themes` an application archive, so the jar needs no Jandex index.

## Licence

The theme's files are WordPress's, licensed GPL-2.0-or-later (see `NOTICE`): they exist only as build output under
`target/`. The sources hold the build step and the expected sums, nothing else from WordPress. The conversion lives
in the extractor of testing/wp-core-blocks, which the `quarkword-themes` repository runs with a byte-identical copy
(and its own copy of the sums file) to check the same conversion.

## Tests

- `DefaultThemeJarTest` checks the converted theme on the class path: 231 files (five root files with the
  declaration, 8 templates, 7 parts, 32 styles, 81 assets, 68 `.html` and 30 `.qute.html` patterns) and no PHP file,
  the declaration's seven keys, every pattern's header comment, the Qute patterns' only expression
  (`{theme:templateUri}`, as Qute itself parses and renders them) and every file's sum.
- testing/wp-core-blocks' `CoreAssetExtractionTest` runs the conversion on crafted archives, and its
  `DefaultThemePhpParityTest` (`-Pwp-parity`) compares the conversion of the release with WordPress booted on the
  theme.

## A new WordPress release

Run the extractor with `--write-default-theme-sums` on the new archive to write the sums file, review the changed
files, and copy the sums file to the themes repository, whose extractor must stay byte-identical.
