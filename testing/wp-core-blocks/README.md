# WordPress core block data for tests

WordPress 7.1.3's core block data, extracted at build time from the pinned release archive, for the tests of the
modules that work with core blocks (blocks-render, core-blocks, the core blocks integration test). Test scope only:
never published, never in the BOM.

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
- `index.txt`: every file above, sorted.

The extractor checks the archive's SHA-256 first, reads only `wordpress/wp-includes/`, and reads the PHP sources
with a fail-closed reader of their literal grammar, never with php. It writes nothing unless every file has the
sum `src/main/resources/org/quarkword/testing/wpcoreblocks/wp-core-assets-7.1.3.sha256` expects, and then moves the
whole tree into place.

The data is WordPress's, licensed GPL-2.0-or-later (see `NOTICE`): it exists only as build output. The sources hold
the extractor and the expected sums, nothing else from WordPress. The extractor is one JDK-only source file, and the
`quarkword-themes` repository builds the production data jar `quarkword-wp-core-assets` with a byte-identical copy,
so tests and applications read the same tree.

A build without the archive in the cache downloads it once (about 37 MB). `-DwpSourceDir=<dir>` points the cache
elsewhere.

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
  missing source and an archive without a widget block each stop it, with nothing written.
- `PhpLiteralReaderTest` covers the reader of the PHP literals.
- `CoreBlockHandlesTest` checks every core type's handles against the table recorded from WordPress's block type
  registry (`core-block-handles.json`).
- `CoreAssetPhpParityTest` (`-Pwp-parity`, php 8.4) boots WordPress 7.1.3 without a database, on a classic theme and
  on Twenty Twenty-Five, and compares the icon manifest, the social link services, the playlist templates (byte for
  byte), the registered style handles with their stylesheets and the registration order with the extracted files.

```bash
mvn -pl testing/wp-core-blocks -am verify -Pwp-parity -Dtest='CoreAssetPhpParityTest' -Dsurefire.failIfNoSpecifiedTests=false
```

## A new WordPress release

Run the extractor with `--write-sums` on the new archive to write the sums file, review the changed files, and pin the
same sums in the themes repository, whose extractor must stay byte-identical to this one.

## Source policy

No WordPress file is committed here. The PHP the parity test runs is WordPress itself, booted as an oracle; the
driver `src/test/php/core-assets-driver.php` is QuarkWord's.
