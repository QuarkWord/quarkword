# Core blocks integration test

A single-site application with the core blocks module, block rendering, the front end, the theme engine, posts,
taxonomy, security and media on the filesystem, with WordPress's core block data on its class path. It compares its
block renders and pages with WordPress 7.1.3 on a real database, and tests its start-up and renders as a native
executable in CI. Never published or deployed.

The core data comes from `testing/wp-core-blocks` at compile scope, so the packaged and native applications hold it;
a real application takes the `quarkword-wp-core-assets` jar instead (see the core-blocks module's README). WordPress's
default theme, converted from the pinned release by `testing/wp-default-theme`, is on the test class path only.

## Tests

- `CoreBlocksAppDbTest` (JVM) and `CoreBlocksAppIT` (the packaged application; native in CI): the application starts
  with the 115 core types registered and the icons present, a paragraph, a heading, an icon and a static gallery render
  as WordPress renders them, a post title, a literal post date and a time to read render for a draft post the test
  resource creates (and reads, then deletes) as the system, a search title, a tag cloud and a terms query render on a
  search that found nothing, a site title, a navigation without a menu (falling back to the page list of one page the
  resource creates) and a search render on that search, and a block that renders itself stops at the request's render
  depth, on a worker thread's stack.
- `RenderParityDbTest` (`-Pwp-parity`): every case file under `src/test/resources/render-cases/` is rendered by
  WordPress 7.1.3 (php over its own MySQL container, `testing/wp-render-parity`) and by this application, each side
  building the same fixture site through its own APIs and answering one fresh front-end request per case. The
  outputs are normalised and compared on ten aspects: the html, the queued styles, scripts and script modules, the
  interactivity state and config (without empty stores, which WordPress never prints), the `block-supports` styles,
  the footer markup, the main query, and the mailto counts. A notice WordPress raises fails the run. Outputs of both
  sides go to `target/render-parity/`. `-Drender.parity.families=<glob>[,...]` runs only the matching case files,
  asserts only their known differences and skips the minimum count.
- `SingularRenderParityDbTest` (`-Pwp-parity`): the same comparison over the case files of
  `src/test/resources/render-cases-singular/`, on the `singular` fixtures (a site in `Europe/Paris` with dated
  permalinks, built for the post blocks), as a second application run with a database of its own (its test profile
  names another Dev Services database). Every case id starts with `singular-`. Outputs go to
  `target/render-parity-singular/`.
- `PageParityDbTest` (`-Pwp-parity`): the same comparison on WordPress's default theme (`twentytwentyfive`), over the
  case files of `src/test/resources/render-cases-pages/` plus one generated case per pattern file of the converted
  theme (`DefaultThemePatternCases`: the pattern block of the file's slug, on the front page), on the `pages` fixtures,
  as a third application run. Its profile makes the default theme the site's theme and sets the style budget to 0;
  the blocks read the settings the global styles module resolves from the theme's `theme.json`. The probe
  `qw-test/patterns` compares the pattern and category registries. Its page cases request the theme's whole pages:
  the front page, a post, pages and a child page, a page with a custom template, the archives, searches, a path that
  names nothing, the second page of posts, a protected post, a static front page with its posts page, a site that
  asks search engines not to index it, and pages whose site name, search query, author or post title hold markup.
  Each page's head holds the theme.json global styles element (`global-styles`), the block style variation styles
  (`block-style-variation-styles`) and the font faces (`wp-fonts-local`), compared byte for byte with WordPress's like
  the rest of the head; the blocks styled with the theme's section and text variations carry WordPress's instance
  classes. Every case id starts with `pages-`. Outputs go to `target/render-parity-pages/`.
- `ClassicPageParityDbTest` (`-Pwp-parity`): the same comparison on a classic theme that prints its head and footer,
  over the case file `src/test/resources/render-cases-classic/classic-head.json` (the front page, a post and a path
  that names nothing; every case id starts with `classic-`), on the `base` fixtures, as a fourth application run with
  a database of its own (`classicpages`) and the style budget 0. Its theme is the harness's `qwclassichead`, whose
  `index.php` prints the whole document around `wp_head()`, one fixed block markup and `wp_footer()`; this application
  installs its Qute twin (`src/main/resources/META-INF/quarkword/themes/qwclassichead/`). The classic hoist's
  `global-styles`, `wp-fonts-local`, the late `block-style-variation-styles` and the blocks' custom CSS are compared
  live: 12 comparisons (3 page cases, 4 aspects each), at least 11. Outputs go to `target/render-parity-classic/`.
- All four runs are `RenderParityRun`; each asserts the known differences whose case-glob matches its own cases, and
  an entry matching the cases of two folders, or of none, fails every run. A case that renders markup is compared on
  the ten aspects above, with its known differences in `render-parity-known-differences.txt` (labels of the
  core-blocks README); a page case (mode `page`, the whole page through the active theme) on its status, head, body
  and main query, with its known differences in `page-parity-known-differences.txt` (labels of the theme engine's
  README; a page entry of the classic run would take a theme engine label too). An open gap a later slice closes is
  tagged with that slice (`M3j`, `M3l`) in place of a label.
  Before the run, the resolver's settings are compared with WordPress's recorded ones: the settings, styles and
  `theme.json` flag the global styles module resolves for the run's theme must equal what the harness's warm-up request
  recorded (`wp_get_global_settings()`, `wp_get_global_styles()`, `wp_theme_has_theme_json()`, each in the shape
  `json_encode` gives it, key order included); a difference fails the run naming its first path.
  `RenderParityDbTest` and `PageParityDbTest` also check it in a test of their own (`resolverMatchesWordPressSettings`)
  and that the blocks read the global styles module's settings (`theResolverServesEveryRun`).
- `RenderParityFamiliesTest`: which case files and known differences each run, filtered or not, takes.
- `KnownDifferenceLabelsTest`: `render-parity-known-differences.txt` and the core-blocks README's "Differences from
  WordPress" name the same labels, each used label a current row and each current row used, every entry names a
  markup aspect, and no entry names a page case of the default theme's run. `PageKnownDifferenceLabelsTest` does the
  same for `page-parity-known-differences.txt` and the theme engine's README.

The base and singular runs use the harness's classic theme `qwclassic`, which declares no theme supports: this
application installs its own copy of the theme's two files (`src/main/resources/META-INF/quarkword/themes/qwclassic/`)
and makes it the default theme. Its index is an `index.php` file the theme engine never runs, so its pages are empty,
as the harness's empty `index.php` prints them; the base run's two classic page cases compare that. The test beans that
mirror a fixture set's registrations (`ItParityPatterns`, `ItParityMetaKeys`) read the run's fixture set from
`it.render-parity.fixtures` (`base` unless a profile names another). Image sizes are made on this side
exactly when WordPress's php has GD, so a local run without GD and a CI run with it each compare like with like.

## Running it

```bash
mvn -pl integration-tests/core-blocks -am verify -Dtest='CoreBlocksAppDbTest,KnownDifferenceLabelsTest' -Dsurefire.failIfNoSpecifiedTests=false -DtestDb=postgresql
mvn -pl integration-tests/core-blocks -am verify -Pwp-parity -Dtest=RenderParityDbTest -Dsurefire.failIfNoSpecifiedTests=false -DtestDb=postgresql
mvn -pl integration-tests/core-blocks -am verify -Pwp-parity -Dtest=SingularRenderParityDbTest -Dsurefire.failIfNoSpecifiedTests=false -DtestDb=postgresql
mvn -pl integration-tests/core-blocks -am verify -Pwp-parity -Dtest=PageParityDbTest -Dsurefire.failIfNoSpecifiedTests=false -DtestDb=postgresql
mvn -pl integration-tests/core-blocks -am verify -Pwp-parity -Dtest=ClassicPageParityDbTest -Dsurefire.failIfNoSpecifiedTests=false -DtestDb=postgresql
```

Then the same with `-DtestDb=mysql`. The parity runs need php 8.4 with mysqli and a container runtime (Podman through
`DOCKER_HOST` locally), and fail rather than skip without them. Adding a family of cases is described in
`testing/wp-render-parity/README.md`.

## The QuarkWord side

`QuarkWordRenderSide` builds the fixtures through QuarkWord's APIs (options, imported profiles with their descriptions
and memberships, terms, posts with kept ids, template themes and areas as their terms, uploads, featured images), as the
fixtures' administrator, and renders each case through the front module's own route with the case's cookies, preview
session and option overrides, its writes made before and undone after, and the clock pinned to the second WordPress
rendered at. WordPress's `blog_public` option is the site record's public flag in QuarkWord, so a case that reads its
own value sets that flag for the case. `ProbeBlocks` are the Java twins of the harness's probe blocks.
`ItParityPatterns` registers the run's fixtures' block patterns when the application starts (the pattern registry is
read once), and the side refuses fixtures with a pattern the application did not register as given.
`ParityFrontRenderer` replaces the theme engine's renderer: it renders a case's markup, or hands a page case to the
theme engine's `ThemePageRenderer`. Classic menus, a case whose `$_GET` differs from its URL and a case that both writes
and sets its own permalink structure are refused with a message until a family needs them.
