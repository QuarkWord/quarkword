# Core blocks integration test

A single-site application with the core blocks module, block rendering, the front end, posts, taxonomy, security and
media on the filesystem, with WordPress's core block data on its class path. It compares its block renders with
WordPress 7.1.3 on a real database, and tests its start-up and renders as a native executable in CI. Never published
or deployed.

The core data comes from `testing/wp-core-blocks` at compile scope, so the packaged and native applications hold it;
a real application takes the `quarkword-wp-core-assets` jar instead (see the core-blocks module's README).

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
  `target/render-parity-singular/`. Both runs are `RenderParityRun`; each asserts the known differences whose case-glob
  matches its own cases, and an entry matching the cases of both folders, or of neither, fails both.
- `RenderParityFamiliesTest`: which case files and known differences each run, filtered or not, takes.
- `KnownDifferenceLabelsTest`: `render-parity-known-differences.txt` and the core-blocks README's "Differences from
  WordPress" name the same labels, each used label a current row and each current row used, and every entry names a
  compared aspect.

The comparison runs on the harness's classic theme `qwclassic`, which declares no theme supports; the application's
synthetic theme (`quarkword.theme.synthetic.*`) declares none either and takes its name. Image sizes are made on this
side exactly when WordPress's php has GD, so a local run without GD and a CI run with it each compare like with like.

## Running it

```bash
mvn -pl integration-tests/core-blocks -am verify -Dtest='CoreBlocksAppDbTest,KnownDifferenceLabelsTest' -Dsurefire.failIfNoSpecifiedTests=false -DtestDb=postgresql
mvn -pl integration-tests/core-blocks -am verify -Pwp-parity -Dtest=RenderParityDbTest -Dsurefire.failIfNoSpecifiedTests=false -DtestDb=postgresql
mvn -pl integration-tests/core-blocks -am verify -Pwp-parity -Dtest=SingularRenderParityDbTest -Dsurefire.failIfNoSpecifiedTests=false -DtestDb=postgresql
```

Then the same with `-DtestDb=mysql`. The parity runs need php 8.4 with mysqli and a container runtime (Podman through
`DOCKER_HOST` locally), and fail rather than skip without them. Adding a family of cases is described in
`testing/wp-render-parity/README.md`.

## The QuarkWord side

`QuarkWordRenderSide` builds the fixtures through QuarkWord's APIs (options, imported profiles with their descriptions
and memberships, terms, posts with kept ids, template themes and areas as their terms, uploads, featured images), as the
fixtures' administrator, and renders each case through the front module's own route with the case's cookies, preview
session and option overrides, its writes made before and undone after, and the clock pinned to the second WordPress
rendered at. `ProbeBlocks` are the Java twins of the harness's probe blocks. `ItParityPatterns` registers the `base`
fixtures' block patterns when the application starts (the pattern registry is read once), and the side refuses fixtures
with a pattern the application did not register as given. Classic menus, a case whose `$_GET` differs from its URL and a case that both writes and sets its
own permalink structure are refused with a message until a family needs them.
