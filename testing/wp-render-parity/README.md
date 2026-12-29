# WordPress render parity harness

Compares block renders with WordPress 7.1.3 on a real database. Both sides build the same site from one fixture file:
WordPress through its own APIs, QuarkWord through its own. Each side then renders the same cases, one fresh request
per case, and the outputs are compared after normalisation. Test scope only: never published, never in the BOM.

This module holds the format both sides read and the normaliser:

- `RenderFixtures`: one site's content (fixture files under `src/main/resources/org/quarkword/testing/wprenderparity/fixtures/`).
- `RenderCases` and `RenderCase`: a file of render cases against one fixture file, each with its request.
- `RenderNormalizer`: makes one side's output comparable with the other's.
- `WordPressRenderSite` and `RenderResult`: WordPress's side, a php CLI over the scenario MySQL container.

The QuarkWord side and the comparison live with the application that renders (`integration-tests/core-blocks`).

## Fixture files

A fixture file is a JSON object. Unknown keys, wrong types, unknown refs and broken structure are refused when the
file is loaded, with the path of the value.

| Key | Content |
| --- | --- |
| `timezone` | The site's `timezone_string`, e.g. `UTC` or `Europe/Paris`. |
| `permalinkStructure` | Empty for plain links, or a structure starting with `/`. |
| `options` | Options written with `update_option`, after the content exists (save filters apply on both sides). |
| `postTypes` | Custom post types: `name`; optional `label`, `hierarchical` (false), `public` (true), `showInRest` (true), `rewrite` (slug), `hasArchive` (slug). |
| `taxonomies` | Custom taxonomies: `name`, `objectTypes`; optional `label`, `hierarchical` (false), `public` (true), `showInRest` (true), `rewrite` (slug). |
| `users` | `ref`, `login`, `role`, `displayName`; optional `email`, `description`, `firstName`, `lastName`, `deleted`. |
| `terms` | `ref`, `taxonomy` (`category`, `post_tag` or a custom taxonomy), `name`, `slug`; optional `description`, `parentRef` (hierarchical taxonomies). |
| `posts` | See below. |
| `attachments` | `ref`, `id`, `fixture`, `fileName`, `dateLocal`; optional `title`, `alt`, `caption`, `description`, `authorRef`, `parentRef`, `tags` (ID3 frames of an mp3). |
| `navMenus` | Classic menus: `ref`, `name`, optional `locations` and `items` (`ref`, `id`, `url` or `objectRef`, optional `title`, `parentRef`). |
| `patterns` | Block patterns registered on every request: `name` (`<namespace>/<name>`, each part of a-z, 0-9, `_` and `-`; unique), `title`, `content` (block markup, without `{id:<ref>}` placeholders). |
| `metaKeys` | Post meta keys registered on every request, after the post types: `key` (not empty, not `0`); optional `subtype` (a post type, or `""` for every type, the default), `type` (`string`, the default, `boolean`, `integer` or `number`), `single` (false), `showInRest` (false), `default` (a value of the key's type). A key registered twice for one type, or both for every type and for one type, is refused, as QuarkWord refuses it. The keys hold no values: those are a post's `meta`. |

A post has `ref`, `id` and `dateLocal` (`yyyy-MM-dd HH:mm:ss`, local time), and optionally:

- `type`: `post` (default), `page`, `wp_block`, `wp_navigation`, `wp_template`, `wp_template_part` or a custom
  post type;
- `status`: `publish` (default), `future`, `draft`, `pending` or `private`;
- `title`, `content`, `excerpt`, `slug`, `password`, `menuOrder`;
- `authorRef` (default: the first user; `null` for no author), `parentRef`;
- `termRefs` (terms of taxonomies registered for the post's type: categories and tags for posts),
  `sticky` and `format` (posts only), `thumbnailRef` (an attachment);
- `theme` and `slug` (required for templates and template parts), `area` (template parts): the theme and the area
  are written as the post's `wp_theme` and `wp_template_part_area` terms, by name (`wp_set_object_terms`); a case's
  written post without them keeps the ones it has;
- `modifiedLocal` (a modification date written after saving), `meta` (post meta as given).

Rules both sides follow:

- Every `ref` is unique across the file.
- Posts, attachments and menu items carry an explicit `id` from 1001 to 1999, so these ids are equal on both sides.
  Users and terms get ids each side assigns, each kind in a range of its own and apart from the other side's, so
  that an id printed where another kind belongs names no ref and stays visible:

  | Side | Users | Terms | Term taxonomy ids |
  | --- | --- | --- | --- |
  | WordPress | from 501 (the install's administrator included) | `wp_terms` from 2001 | `wp_term_taxonomy` from 3001 |
  | QuarkWord | from 601 | from 4001 | from 5001, where kept apart from the term id |

- The custom post types and taxonomies are registered before anything is written, and on every request.
- The first user installs the site and must be an administrator. A `deleted` user is not created: each side gives
  it an id in its user range that no user has, and writes that id as the author of the user's posts, as a user
  deleted without reassigning its posts leaves them.
- A category with the slug `uncategorized` is the install's default category: it is updated, not created.
- Every post and attachment is created with `comment_status` and `ping_status` closed
  (`RenderFixtures.COMMENT_STATUS`). On WordPress, `default_comment_status` and `default_ping_status` are set to
  closed before any content is written, because fixture options are written only after the content.
- Content is stored as an administrator stores it (unfiltered HTML).
- An attachment's `fixture` names a `MediaFixtures` file of the REST parity harness: `jpeg:<w>x<h>`, `png:<w>x<h>`,
  `gif:<w>x<h>`, `pdf`, `mp3` (one second, with the ID3 frames of `tags`), `wav` (one second) or `mp4:<w>x<h>` (one
  second). It is uploaded as `fileName` into the upload folder of its `dateLocal`.

Text that must hold an id writes `{id:<ref>}`: post titles, content, excerpts and meta; option values; menu item
URLs; and a case's URL, query, cookies, options, markup and writes. Each side replaces placeholders with its own ids
(`RenderFixtures.resolveIds`) before it writes or requests anything. A JSON string that is exactly one placeholder
becomes a number.

The fixture sets:

- `base`: four users (the fourth a subscriber, `reader`), five categories (one empty, one child), three tags,
  fourteen posts (sticky, aside, password, private, draft, future, untitled, classic and block content), four pages
  in a tree, and one JPEG (`photo`). For the content blocks it also holds, from id 1101, attachments and the pages
  that host them. The hosts are pages, so the home, category and search results of the other cases do not change:
  - attachments: `img-a` (JPEG 1200×800, alt and a caption holding markup, child of `gallery-host`), `img-b` (JPEG
    800×1200, title `B`, child of `gallery-host`, dated after `img-a`), `img-c` (PNG 600×400, no parent), `doc-pdf`
    (PDF), `clip-mp4` (MP4 640×360) and `tone-wav` (WAV), both children of `playlist-host`, `song-mp3` (MP3 with
    artist and album tags, no parent) and `clip-mp4b` (MP4 320×240, child of `playlist-draft`);
  - pages: `gallery-host`, `featured-host` (featured image `img-a`), `plain-host` (no featured image), `notes-host`
    and `notes-locked` (password `pw`), both with a `footnotes` meta holding two notes as JSON text (one with a
    script and a `javascript:` link), `playlist-host`, and `playlist-draft` (a draft).

  It registers three patterns: `qw-test/greeting` (a paragraph `"Hi" -- :)`), and `qw-test/ring-a` and
  `qw-test/ring-b`, each a paragraph (`a`, `b`) followed by a pattern block of the other.

  It registers eight string meta keys, none with a stored value: `qw_pub`, `qw_hidden` (not in REST), `_qw_prot`
  (protected), `qw_url`, `qw_multi` (not single) and `qw_dflt` (default `Def`) for posts, `qw_pageonly` for pages
  and `qw_every` for every type. All but `qw_hidden` are shown in REST, and all but `qw_multi` are single.
- `singular`: a site in `Europe/Paris` with dated permalinks, users and terms whose names hold markup, posts around
  one main post (featured image, adjacent posts, more and next-page markers, a protected and a private post, a post
  with no author, a dangling featured image), a page tree and two attachments. The author `bob` has a description
  holding markup and a script. For the post blocks it also holds, from id 1030, posts dated in 2025, before every
  other post, so they never sit between the posts the adjacent-post cases walk:
  - a custom post type `book` (label `Book <i>Archives</i>`, archive `books`) with a hierarchical taxonomy `genre`
    (`fiction`, and its child `scifi` named `Sci & Fi`), and two books: `dune` (genre `scifi`) and `nogenre`;
  - posts: `emptybody` (no content), `cdata` (a paragraph holding `]]>`), `secretimg` (password `secret`, an image),
    `inpass` (a paragraph, a `core/post-excerpt` of four words and an image of `photo`), `mutual_a` and `mutual_b`
    (each a paragraph and a `core/post-content`, on the same day), and `ghostly`, written by `gone`, a deleted user;
  - pages: `pg_locked_root` (private, titled as `pg_grand`) and its child `pg_under_locked`.
- `pages`: whole pages on WordPress's default theme. A site in `UTC` with dated permalinks
  (`/%year%/%monthnum%/%day%/%postname%/`; plain permalinks print no speculation rules), titled `Test` with the
  tagline `Just another test site`, ten posts per page. Users `admin`, `jane` (author, `Jane Doe`) and `mallory`
  (author, a display name holding a closing `title` tag, a script and quotes); categories `uncategorized`, `news` and
  `hostile-cat` (a name holding markup, an ampersand and quotes), the tag `featured`; the attachment `sunset` (JPEG
  1200×800, alt `A sunset`). Posts: `filler-01` to `filler-11` (one paragraph each, on one day), `hello-world`,
  `a-link` and `a-quote` (formats `link` and `quote`), `first-post` (by `jane`, in `news` and `featured`, featured
  image `sunset`, a paragraph and an image of `sunset`), `secret` (password `pw1`), `hostile` (by `mallory`, in
  `hostile-cat`, a title holding markup and a Qute expression) and `draft-idea` (a draft). Pages `about`, its child
  `team`, and `contact` (template `page-no-title`); the navigation menu `main`, linking `about` and `contact`. It
  registers no pattern and no meta key.

## Case files

A case file is a JSON object with `fixtures` (a fixture set's name, or a class path resource), an optional `theme`
(`twentytwentyfive` by default) and `cases`. A case has:

| Key | Content |
| --- | --- |
| `id`, `title` | A unique id, and a description. |
| `url` | The path and query the request is resolved from (no host, no fragment). |
| `get` | Optional: the query string `$_GET` is parsed from, when it is not the URL's own (no fragment). |
| `cookies` | Optional: cookies sent as given. |
| `postPassword` | Optional: a password the visitor entered; each side sends its own post-password cookie for it. |
| `asUser` | Optional: the logged-in user's ref; anonymous without it. |
| `permalinkStructure` | Optional: the structure for this case. |
| `options` | Optional: option values read during the case, as stored values (WordPress's `pre_option_<name>`). QuarkWord keeps `blog_public` as the site record's public flag, not as an option, so its side sets that flag for the case. |
| `writes` | Optional: `posts` (a post with a fixture post's ref replaces it and keeps its id; a new ref adds a post with a free id) and `options` (written with `update_option`), written before the main query runs and undone after the case. |
| `markup` | The block markup rendered after the main query has run; empty (`""`) in `page` mode. |
| `mode` | `do_blocks` (default), `the_content` (the filter chain, the main query's first post) or `page`. |

## The normaliser

`RenderNormalizer.Session` normalises one side of one case: its html first, then its interactivity state and config
(`json`, object keys and string values), with one uniqid numbering across all of them, so a state keyed by an id the
html does not hold shows as a difference. `RenderNormalizer.session(fixtures, case, ids, renderedAt)` builds one
from that side's id of every ref, and refuses an id given to two refs (of one kind or two), a ref the fixtures and
the case's writes do not know (other than `post-format-<slug>`, the term of a post format), and a malformed ref.
Three steps run in order, each linear in the length of the text:

1. **Term and user ids** in a fixed list of places become `{T:<ref>}` and `{U:<ref>}`: the classes `cat-item-N`,
   `term-N`, `tag-link-N`, `category-N`, `tag-N` (a term archive's body classes) and `author-N`; the query
   parameters `cat`, `tag_id` and `author` (after `?`, `&`, `&amp;` or `&#038;`); `data-term-id="N"`; and the REST
   paths `/wp/v2/categories/N`, `/wp/v2/tags/N` and `/wp/v2/users/N` of a page's alternate links. An id that names
   no ref, or a ref of the other kind, is kept. Post ids are never replaced.
2. **uniqid values**: a word of 13 lower-case hex digits becomes `{uniqid:n}`, numbered by first appearance, when it
   has the shape of PHP's `uniqid()` at the case's render time: its first 8 digits a second within 600 seconds of
   it, its last 5 a microsecond (at most `f423f`). Other 13-digit words, an ISBN or a timestamp in milliseconds, are
   compared as they are. The check also holds QuarkWord to the same shape.
3. **E-mail links**: WordPress encodes an e-mail address at random, character by character, as plain characters or
   numeric references. In the `href` of a `mailto:` link and in that link's text, numeric character references are
   decoded. A decoded `" & ' < >` comes out as `&quot; &amp; &#039; &lt; &gt;`, and so does a plain `"`, `'` or `>`;
   a plain `&` or `<` is kept. `%XX` escapes are kept as written: a `%` can be part of the address, and the block
   output never percent-encodes it (WordPress's hex encoding of addresses, which no core block uses, is not
   supported). Because the link text is decoded, a typographic character and its reference (`’` and `&#8217;`)
   compare equal there. Because plain and encoded addresses compare equal, the session counts the mailto links and
   the `@` signs written as references in their hrefs (`mailtoLinks()`, `encodedAtSigns()`); the comparison asserts
   both counts equal on the two sides.

A start tag or attribute value that never ends is skipped, and the scan goes on after it. Everything else is
compared as emitted, including interactivity directives (directive processing is off on both sides) and white space.

## The WordPress side

`WordPressRenderSite.start(fixtures, theme)` runs WordPress 7.1.3 (the release tree testing/wp-scenario pins) as the
php CLI against a database on the scenario MySQL server (`mysql:9.5` through Testcontainers; a server of its own, or
one the caller passes). The theme is `twentytwentyfive`, another theme of the release, or one of the harness's two
classic themes: `qwclassic` (a `style.css` and an empty `index.php`) or `qwclassichead`, whose `index.php` prints the
whole document around `wp_head()`, one fixed block markup rendered with `do_blocks()` and `wp_footer()` (a
`theme.json` with one font family, a style partial `styles/blocks/note.json` for paragraphs and a placeholder font
file; no `functions.php`). Nothing is written into the release tree: the site's
`wp-content` is the run's folder under `target/wp-render-parity/`, with the release's themes linked into it. The
site's address is `http://example.org`; keys and salts are constants.

Set-up, each step a php process (`src/main/resources/org/quarkword/testing/wprenderparity/php/`):

1. `render-install.php` creates the tables, moves the id counters apart (users from 501, terms from 2001, term
   taxonomy ids from 3001), installs WordPress with the fixtures' first user, sets `default_comment_status` and
   `default_ping_status` to closed, deletes the install's posts, moves the post id counter to 100001 (so posts
   WordPress makes on its own, such as revisions or the navigation fallback, never take a fixed id) and activates the
   theme.
2. `render-setup.php identities` writes the time zone, the permalink structure, the users (`wp_insert_user`), the
   terms (`wp_insert_term`; the install's default category is replaced by an `uncategorized` category in the term
   range) and the classic menus (`wp_create_nav_menu`).
3. `render-setup.php content` writes the posts (`wp_insert_post` with `import_id`, terms, `stick_post`,
   `set_post_format`, meta), the attachments (`media_handle_sideload` of the `MediaFixtures` files, into the upload
   folder of their date), the featured images (`set_post_thumbnail`), the menu items (`wp_update_nav_menu_item`) and
   locations, the options (`update_option`), and builds the rewrite rules. Text goes in slashed, as WordPress's
   writers take it. A post's modification date is its `modifiedLocal`, else its date, never the time of the set-up.
4. One warm-up request outside any transaction, so that WordPress's first-request writes (cron, widgets, transients,
   theme mods) are stored, then the dump: a copy of every table in a second database, each table's checksum and its
   id counter. The warm-up request also records the active theme's resolved settings and styles
   (`wp_get_global_settings()`, `wp_get_global_styles()`, `wp_theme_has_theme_json()`), served by
   `globalSettings()` and written to the run folder as `global-settings.json`; the core-blocks parity runs compare the
   resolver's settings with these recorded ones before the run. The install step cannot record them: it runs in
   install mode, which loads no theme code, and activates the theme last.

The custom post types and taxonomies are registered on every request by the harness's must-use plugin
(`qw-render-mu.php`), from a file the site writes beside it, with WordPress's defaults plus the fixture's arguments.
The fixtures' patterns are registered the same way, with `register_block_pattern` and only their title and content,
and so are the fixtures' meta keys, with `register_meta('post', key, args)` and only their subtype, type, single,
REST flag and default.

`render(case)` runs `render-case.php` in a fresh php process, so every per-request static (`wp_unique_id`, the
recursion guards) starts fresh. The request (`REQUEST_URI`, `$_GET`, `$_COOKIE`) is set before WordPress boots; the
case's option overrides (`pre_option_<name>`), permalink structure (its rewrite rules built in the request) and user
(`determine_current_user`) reach WordPress through the must-use plugin. The harness's database drop-in opens
WordPress's connection and starts a transaction on it before the first query, so everything the request writes, its
boot included, is rolled back when the process ends. A post password is sent as the cookie WordPress's password form
sets. The case's writes are made as the administrator, then `wp()` runs the main query, and the markup is rendered
with `do_blocks`, or in `the_content` mode through the `the_content` filters with the main query's first post set
up. Interactivity directive processing is off (`interactivity_process_directives`), and the harness never sends mail.

Each case is checked against the dump: before it, every id counter is set back to the dump's (MySQL never rolls a
counter back); after it, every table's checksum (its rows, its columns and its indexes) must equal the dump's, or the
case fails after the dump is restored: a table the case created is dropped, and a table it changed, dropped or
altered is made again from the dump's copy. If the checksums still differ, the site refuses every later case. When the php process itself failed, its error
and log stay the case's error, with a changed table reported beside it.

`RenderResult` holds the html; the style, script and script module handles queued during the render, in queue
order; the interactivity state and config by namespace; the `block-supports` styles the render stored (the style
engine's stylesheet of that store, not prettified); the footer markup the render added (the output of each
`wp_footer` callback added during the render that printed something, run with output buffering, in priority order,
white space kept); the second the render started (the other side pins its clock to it); the main query as
`<found_posts> <max_num_pages> <paged>`; PHP warnings, notices and `_doing_it_wrong` messages; the id of every ref
(the fixtures', the post format terms `post-format-<slug>` and the posts the case wrote); and the status (the one
the request ended with in `page` mode, 200 in the modes that render markup).

Bounds: a case process gets 60 seconds, and the install, set-up and warm-up processes of `start` share 6 minutes;
a process that runs over is killed with its children. `renderAll` takes at most 200 units and 4 minutes in all: a
case of a mode that renders markup is one unit, a page case four (50 page cases take 10 to 18 seconds here); callers
split their cases into batches of that size. Each case's input, output and log stay in the run's `cases/`
folder. `start` deletes the run folders that earlier, finished test JVMs left beside its own.

Without GD, WordPress generates no image sizes; `-Dwp.media.require-editor=true` makes a missing GD fail the start.

### The page mode

A `page` case renders the whole page for its request, as a visitor's request gets it: on WordPress's side
`render-case.php` defines `WP_USE_THEMES` before WordPress boots, starts output buffering before `wp()`, and after it
runs `wp-includes/template-loader.php`; the page is the buffer and the status is `http_response_code()` (the php
CLI sends no headers, so headers are not compared). The page is the harness's buffer, taken once every buffer
WordPress opened above it is flushed into it, so their callbacks run as at the end of a visitor's request (the
classic hoist replaces its placeholders with the late styles there). The main query is recorded as in the other modes;
the footer markup is empty (the page holds it). A request that WordPress answers with a redirect exits before its page:
it writes no output, so the case fails, and the log names the status it exited with. Page cases ask for canonical URLs
only.

For page cases only, the must-use plugin removes on WordPress's side what QuarkWord does not print by design (the
emoji script and styles, the generator tag, the RSD link, the oEmbed discovery links and host script, the admin bar)
and the feed links (an open gap of M3l), and sets the style budget to 0 (`styles_inline_size_limit`), so every file
style prints as a link and the comparison never depends on the text of an inlined file.

The comparison takes each side's page through `PageNormalizer.withoutOpenGaps`, which removes on both sides the
elements a later slice prints, each with the one line feed after it, and nothing else. Each element is matched by its
tag name and its identifying attributes, whatever their order:

| Element | Identified by | Slice |
| --- | --- | --- |
| `script` | `id="wp-importmap"` and `type="importmap"` | M3j |
| `link` | `rel="modulepreload"` (the start tag only) | M3j |
| `script` | `type="module"` and an `id` ending `-js-module` | M3j |
| `script` | an `id` starting `wp-script-module-data-` | M3j |
| `script` | an `id` ending `-js` and a `src` (the comment reply script among them) | M3j |
| `script` | an `id` ending `-js-before`, `-js-after` or `-js-extra` | M3j |

The speculation rules (`<script type="speculationrules">`) are compared, and so is every other style and link,
the skip-link styles' link among them (at budget 0 WordPress prints it as a link). The theme.json global styles
element (`<style id="global-styles-inline-css">`), the block style variation styles
(`<style id="block-style-variation-styles-inline-css">`) and the font faces (`<style class="wp-fonts-local">`) are
compared too, byte for byte, on every page case. The base run's two classic page cases print an empty page on both
sides (`qwclassic` never prints a head); `ClassicPageParityDbTest` (`integration-tests/core-blocks`) compares a
classic theme's whole pages live on `qwclassichead`: the classic hoist's `global-styles`, `wp-fonts-local`, the late
`block-style-variation-styles` and the blocks' custom CSS. `PageNormalizer.head` and
`body` split a page at the first `</head>` and the line feed after it. Ids in a page go through `RenderNormalizer` as
in the other modes; its term archive classes and REST paths are the places only pages print.

### The probe blocks

The must-use plugin registers four blocks of the harness's own when a case's options set `qw_render_probes` to `"1"`;
the QuarkWord side has their twins.

- `qw-test/probe` (context `postId`, `postType`) prints `<p class="qw-probe">`, then, pipe-separated and escaped with
  `esc_html`: the global post's id (`0` without one) and `get_the_title()` of it; the context's `postId`; the main
  query's `found_posts`, `max_num_pages` and `paged` query variable; the true conditionals among `is_home`,
  `is_singular`, `is_archive`, `is_category`, `is_search` and `is_paged`, space-separated in that order;
  `$_GET['query-1-page']` as WordPress holds it (`(unset)` when absent, `(array)` for an array);
  `wp_date('F j, Y g:i a')` and `human_time_diff()` up to now of the global post's timestamp (empty without a global
  post); `uniqid()`; and `post_password_required()` as `1` or `0`.
- `qw-test/loop` walks the main query with `the_post()` and renders its inner blocks once per post: a copy of itself
  named `core/null`, given the context `postId` and `postType` of that post, rendered with `dynamic` false. Each item
  is an `<li>` inside `<ul class="qw-loop">`. It then rewinds the main query and restores its post.
- `qw-test/chains` (context `postId`, `postType`) prints, inside `<div class="qw-chains">`, one line each and not
  escaped, for the post of the context's `postId` (else the global post; an empty `div` without one):
  `get_the_title()`, `post_password_required()` as `1` or `0`, `get_the_password_form()` and `get_the_excerpt()`;
  then for the main query `get_pagenum_link(2)` and `paginate_links()` with its defaults (empty when it gives nothing).
- `qw-test/patterns` prints the block pattern registry: inside `<pre class="qw-probe-patterns">`, one line per
  registered pattern in registry order, its `name`, `title`, `description`, `categories`, `keywords`, `blockTypes`,
  `postTypes`, `templateTypes`, `inserter`, `viewportWidth` and `source` joined by `|`; then inside
  `<pre class="qw-probe-categories">`, one line per registered pattern category, its `name`, `label` and `description`
  joined by `|`. A list is joined by `,`, a boolean is `1` or `0`, an absent key is `-`, and each field is escaped
  with `esc_html`.

### The echo binding source

Both sides register a block bindings source of the harness's own on every request, whatever the case's options:
`qw-test/echo`, labelled `Echo`. It gives its arguments' `v` (`{"source":"qw-test/echo","args":{"v":"New"}}`), as
JSON decodes it: a string, a number or a boolean is written into the bound attribute; `null`, or no `v`, keeps the
saved value. A case binds it to compare how a bound value reaches the saved markup with values JSON can carry. On the
QuarkWord side it is a test bean of the comparison's application; the core blocks' markup comparison registers the
same source on both of its sides.

## Running the tests

```bash
mvn -pl testing/wp-render-parity -am test -Dtest='RenderNormalizerTest,RenderFixturesTest,RenderCasesTest' -Dsurefire.failIfNoSpecifiedTests=false
```

They need no database and no php. The WordPress side's tests need php 8.4 with mysqli and a container runtime
(Podman through `DOCKER_HOST` locally):

```bash
mvn -pl testing/wp-render-parity -am verify -Pwp-parity -Dtest='WordPressRenderSiteDbTest,RenderFixturesInstallDbTest' -Dsurefire.failIfNoSpecifiedTests=false
```

The comparison runs in `integration-tests/core-blocks`, with `-Pwp-parity`, as two runs of the application: one per
fixture set, each on a database of its own. `RenderParityDbTest` runs the case files of `render-cases/` (the `base`
fixtures) and `SingularRenderParityDbTest` those of `render-cases-singular/` (the `singular` fixtures). Each runs once
on each database:

```bash
mvn -pl integration-tests/core-blocks -am verify -Pwp-parity -Dtest=RenderParityDbTest -Dsurefire.failIfNoSpecifiedTests=false -DtestDb=postgresql
mvn -pl integration-tests/core-blocks -am verify -Pwp-parity -Dtest=RenderParityDbTest -Dsurefire.failIfNoSpecifiedTests=false -DtestDb=mysql
mvn -pl integration-tests/core-blocks -am verify -Pwp-parity -Dtest=SingularRenderParityDbTest -Dsurefire.failIfNoSpecifiedTests=false -DtestDb=postgresql
mvn -pl integration-tests/core-blocks -am verify -Pwp-parity -Dtest=SingularRenderParityDbTest -Dsurefire.failIfNoSpecifiedTests=false -DtestDb=mysql
```

WordPress's side always runs on its own MySQL container; `testDb` chooses QuarkWord's database. The comparison
covers the html, the queued style, script and script module handles, the interactivity state and config (without
the namespaces whose store is empty, which WordPress never prints), the `block-supports` styles, the footer markup,
the main query and the mailto counts. `-Drender.parity.families=<glob>[,...]` runs only the case files whose name
matches (`f2-image`, `f2-*.json`): it asserts only the known differences of the cases it runs, and skips the minimum
number of comparisons, so a family can be checked on its own while it is written. Both sides' outputs,
normalised, go to `integration-tests/core-blocks/target/render-parity/` (`render-parity-singular/` for the second
run), and each WordPress case's input, output and
log to this module's `target/wp-render-parity/`. CI runs them in its WordPress parity cells, with GD and
`-Dwp.media.require-editor=true`, so the image sizes are compared there: the base run on both databases, the singular
run on PostgreSQL for now and on MySQL once that cell names it too.

## Adding a family of cases

A family is one case file, named after it, in the case folder of the run whose fixtures it uses:
`integration-tests/core-blocks/src/test/resources/render-cases/` for the `base` fixtures (`RenderParityDbTest`), or
`render-cases-singular/` beside it for the `singular` fixtures (`SingularRenderParityDbTest`). Each run reads every
file of its folder.

1. Write the cases against the fixture set and theme the other files of the folder use: the application builds one
   site per run. A family that needs another fixture set or theme needs its own application run, with a test profile
   that gives it its own database. Every case id of the singular run starts with `singular-`, so an entry of the
   known differences matches the cases of one run only.
2. Add what the cases need to the fixture file first: posts, terms, users, attachments, options, custom post types
   and taxonomies. A custom post type or taxonomy must also be registered in the test application.
3. Add to the normaliser only what differs by construction: a new kind of id in a new place gets its own pattern in
   `RenderNormalizer`, with a test of its own. Never normalise markup that WordPress writes differently.
4. Raise the run's `MIN_COMPARISONS` (`RenderParityDbTest` or `SingularRenderParityDbTest`) by the family's cases
   times the aspects, so a family that silently runs fewer cases fails.
5. Run it on both databases. A difference QuarkWord keeps on purpose gets a row of the core blocks module's README
   "Differences from WordPress" and a line of `render-parity-known-differences.txt`; anything else is a bug to fix.

Every case runs in its own php process; `renderAll` takes the cases in batches of at most 200 units (a page case
counts four), each within 4 minutes, so no oracle call of a CI run comes near its 10-minute limit however many
families there are.
