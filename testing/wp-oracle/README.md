# WordPress oracle for tests

Runs pinned WordPress code as a test oracle and compares QuarkWord with it. Test scope only: never published, never
in the BOM. The libraries and extensions depend on it at test scope; it depends only on Jackson and
`quarkword-test-gen`.

## What it gives tests

- `WordPressRelease`, `PinnedDownload`, `PinnedRepository`, `WordPressSources`: the pinned WordPress release and the
  files the oracle may download, each checked against its SHA-256 and kept in the project's `.cache/wp-source/`.
- `PhpOracle`, `PhpTree`, `OracleJson`: one PHP driver run over a batch of cases in a single `php` process, with the
  typed value codec the drivers share.
- `ParityRun`, `ParitySkipList`, `GeneratedCases`, `DeltaShrinker`: the comparisons of a parity test, its skip list of
  deliberate differences (each naming a README difference label, an audit item or, for an open gap, the later slice
  that closes it: `M3j` or `M3l`), seeded generated inputs, and the shrinking of an input that differs.
- `StyleElementDigest`: compares a page with WordPress's without holding WordPress's CSS (below).

## Style element digests

A test that compares a whole page with the page WordPress printed for the same theme files keeps WordPress's page as a
test resource. Some of its style elements hold WordPress's CSS (the `global-styles` element holds the core
`theme.json` styles), which is not kept in the tree. Such an element is written as one line instead:

```
<!-- {id} {length} {sha256} -->
```

- `{id}` is the element's `id` (`global-styles-inline-css`);
- `{length}` is the element's length in UTF-8 bytes, from `<style id="{id}"` through its end tag `</style>`;
- `{sha256}` is the SHA-256 of those bytes in lower-case hex.

The line takes the element's place; the line feed after the element and every other byte stay. The page under test
goes through `StyleElementDigest.digest(page, id)` before the byte comparison, so a difference anywhere in the element
still fails the test.

`digest` replaces the first element whose start tag begins `<style id="{id}"` followed by `>` or a space (the `id`
attribute first, as WordPress prints it). The element ends at its first end tag (`</style` in any letter case followed
by a space, tab, line feed, form feed, carriage return, `/` or `>`, through the next `>`), as an HTML parser ends raw
text, so a `</style>` inside a CSS comment ends it too. A page without such an element, or without its end tag, is
returned unchanged. `line(id, element)` gives the line of one element.

A digest compares bytes, so the element must not hold anything a test writes as a token (the test site's address,
an upload's address): the page tests that tokenise their expected pages check that the element holds none of those
values.
