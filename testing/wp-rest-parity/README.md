# WordPress REST parity harness

Serves WordPress 7.1.3 over HTTP so REST API requests can be compared with QuarkWord's: the scenario harness's
subdirectory network (testing/wp-scenario) is copied into its own database of the `mysql:9.5` container, given pretty
permalinks (`/%postname%/`), `WP_ENVIRONMENT_TYPE` `local` and the dev realm's five users (alice, bob, carol, dave,
erin, with the dev realm's roles, e-mails and display names, each with one application password), and served by
`php -S` on the loopback address through a router script that does what Apache's rewrite rules do and presents every
request as one to `localhost` on port 80. The PHP scripts (`php/rest-config.php`, `php/rest-router.php`,
`php/rest-setup.php`) call WordPress functions and mark every rule they apply themselves. Test scope only: never
published, never in the BOM.

## Running it

```bash
mvn -pl testing/wp-rest-parity -am verify -Pwp-parity
mvn -pl integration-tests/rest-wp-v2 -am verify -Pwp-parity
```

The first runs this module's own tests: the site starts and answers, and two recorders of WordPress's answers write
them to `target/wp-rest-parity/verification-facts.json` (one entry per request: status, headers by lower-case name,
parsed body and exact text; an HTML page is summarised there and kept whole under `target/wp-rest-parity/pages/`)
and the OPTIONS answers to `target/wp-rest-parity/options/`: `VerificationFactsDbTest` for the REST verification list,
and `ContentFactsDbTest`, the content facts run, for the content routes (every item of the posts reference's Part G
and the revisions reference's Part F, the `post_format` registration, the `book` type and the OPTIONS bodies of the
content routes). Each content item creates its own fixtures and removes them, and restores any site state it changes;
the lock, preview and new-post items run on the main site, whose `wp-admin` is served, through login cookie sessions
(the `cookie_session`, `nonce` and `logout` operations). The recorded answers stay under `target/` and are never
committed. The second command runs the comparison itself, `RestParityDbTest` in `integration-tests/rest-wp-v2`,
against that module's test application with the dev realm's Keycloak tokens. Both need a container runtime (Docker
or Podman) and `php` 8.4 (`-Dwp.php=/path/to/php` to choose another); without `-Pwp-parity` they are skipped. CI runs
the REST parity run, `RestParityDbTest`, with QuarkWord on PostgreSQL and on MySQL (WordPress always runs on its own
MySQL container); this module's own tests and the Tier B post, term and revision scenarios (`testing/wp-scenario`)
run on PostgreSQL only.

## The media facts run

`MediaFactsDbTest` (run with `-Pwp-parity -Dtest=MediaFactsDbTest`) records what WordPress answers for the media
references' verification lists into the same `verification-facts.json`: items `u01`-`u15` (uploads) and `i01`-`i18`
(image processing), each on a subdirectory site of its own whose uploads folder is emptied before and after it. It
uploads `MediaFixtures` files (images, EXIF/IPTC/XMP/ICC segments and audio, video and document containers written by
hand, shared with media's tests) through `RestCall.multipart`, and calls WordPress's public functions as a black box
through the setup operations `probe`, `prepare_folder`, `attachment`, `uploads_listing`, `network_option`,
`query_attachments` and `remove_upload`. `php -S` runs with `upload_max_filesize` and `post_max_size` of 64M. The
must-use plugin's media switches are site options set to `"1"` by the item that needs them and switched off in its
`finally`: `qw_parity_allow_svg`, `qw_parity_no_unsupported_refusal`, `qw_parity_hook_log` (the log is the option
`qw_parity_hooks`), `qw_parity_no_big_image_threshold`, `qw_parity_fail_on_second_size` and `qw_parity_extra_sizes`.
Items that need an image editor run only when the server's PHP has GD (`php8.4-gd`, as in CI) and are skipped with a
message otherwise; `-Dwp.media.require-editor=true` makes them fail instead. Imagick items never run (GD is the
reference), and the XMP item needs PHP's DOM extension (`php8.4-xml`). The run installs its template network with the
installing administrator as the current user (the opt-in `wp.scenario.installer-current-user` of testing/wp-scenario,
as on WordPress's Network Setup screen), so the network's `upload_filetypes` is written for that administrator. `php -S`
runs with `display_errors=0`, `html_errors=0` and `log_errors=1`: PHP notices go to `php-errors.log` in the run's
directory, never into a body.

## The REST media facts run

`MediaRestFactsDbTest` (run with `-Pwp-parity -Dtest=MediaRestFactsDbTest`) records what WordPress answers for the REST
media references' verification lists into the same `verification-facts.json`: items `r01`-`r24` (the media routes:
uploads, reads, writes, delete and post-process), `r26` (the upload header on a plain 201) and `s01`-`s18` (the
attachment responses), each on a subdirectory site of its own (`/er01/`, `/es01/`, ...) whose uploads are emptied
before and after it, plus the OPTIONS bodies of `/wp/v2/media`, `/wp/v2/media/{id}` and
`/wp/v2/media/{id}/post-process` under `options/`. Raw-body uploads go through `RestCall.raw`, whose header lines are
sent one line per value (two `Content-Disposition` lines are two lines) and recorded under the request's
`headerLines`. Its setup operations are `role` (a role with exactly the given capabilities, held by the network user
`uploader` on the item's site, whose new application password `WordPressRestSite` registers so that calls can be made
as `uploader`), `trash_post`, `delete_post` and `batch` (which only builds the body of a `POST /batch/v1`; the test
sends it). Its must-use plugin switches, site options set to `"1"` by the item and switched off in its `finally`, are
`qw_parity_fatal_on_second_size` (a real PHP fatal error, memory exhausted, while the second sub-size is made, so
WordPress's fatal-error handler answers), `qw_parity_media_trashable` (`rest_attachment_trashable` answers true,
standing in for `MEDIA_TRASH`) and `qw_parity_hidden_type` (a public custom type `qw_hidden` outside REST). A request
carrying `X-QW-Parity-Https: 1` is presented to WordPress as one over HTTPS (`php -S` has no TLS). The setup operations
`attachment`, `query_attachments`, `remove_upload`, `clear_uploads`, `set_meta` and `delete_meta` of the media facts
run serve it too, and `extensions` tells which image editors the server's PHP has. Images are uploaded with
`generate_sub_sizes=false` except in the items that need GD, which are skipped with a message without it (or fail
under `-Dwp.media.require-editor=true`); the Imagick items, the editor's recovery loop (a browser) and the outbound
URL uploads never run here.

## The editor-extras facts run

`EditorExtrasFactsDbTest` (run with `-Pwp-parity -Dtest=EditorExtrasFactsDbTest`) records what WordPress answers for
the editor-extras references' verification lists into the same `verification-facts.json`: items `b01`-`b15` (synced
patterns, the `wp_pattern_category` taxonomy, block types, the block renderer, block patterns and their categories),
`v01`-`v16` (themes, the post editor page, oEmbed and URL-mode uploads), `v19` (the index's links), `v20` (the route
keys) and `c01` (the `key` of a refused REST-named meta field), each on a subdirectory site of its own (`/fb01/`,
`/fv01/`, ...) except the editor page items `v07`-`v10`, which open `wp-admin` on the main site through cookie
sessions; the values the page hands the editor (preload map, block categories, server block definitions, settings)
are read out of it by marker text and noted. It saves the OPTIONS bodies of the nine editor-extras routes QuarkWord
serves under `options/`. Every site serves the harness's classic theme `quarkword` (`php/qw-theme/`: `style.css` with only a name
and a description, an empty `index.php`, and a `functions.php` declaring the supports the REST test app declares
through `quarkword.theme.synthetic.*`), which `WordPressRestSite` writes into `wp-content/themes/quarkword/` beside the must-use
plugin and removes with it. The plugin's switches for this run, site options set to `"1"` by the item and switched off
in its `finally`, are `qw_parity_quarkword_theme` (the classic theme is the active one), `qw_parity_no_core_patterns`
(no theme support `core-block-patterns`), `qw_parity_patterns` (the patterns `qp/inner`, `qp/outer` and `qp/plain`),
`qw_parity_block_types` (the block types `acme/notice`, `acme/supports` and, at `init` priority 30, `acme/late`),
`qw_parity_notice_block` (`qw-it/notice`, a dynamic block printing its escaped `message`) and
`qw_parity_rest_name_meta` (the post meta `qw_secret`, in REST as `qw_public`, whose auth callback refuses everyone).
Its setup operations are `site_admin` (the network user `sadmin`, administrator of one site and not a super admin,
whose application password is registered as `uploader`'s is), `options_like` (the names of a site's options with a
prefix), `fileupload_maxk` (the network option) and `write_upload` (a file in a site's uploads folder, answered with
its URL). `WordPressRestSite.start` takes a number of `php -S` workers (`PHP_CLI_SERVER_WORKERS`, default 1); with two
or more the must-use plugin sends WordPress's requests to its own host (`http://localhost/...`) to the server's port
instead of port 80, so the items that need a self-request (the oEmbed proxy on a draft, the same-host URL uploads) run
on a second network served by four workers. Browser items and the outbound-network halves of the oEmbed and URL-mode
items never run here.

## The front facts run

`FrontFactsDbTest` in `integration-tests/rest-wp-v2` (run with
`mvn -pl integration-tests/rest-wp-v2 -am verify -Pwp-parity -Dfront.facts=true -Dtest=FrontFactsDbTest -Dsurefire.failIfNoSpecifiedTests=false`)
records what WordPress answers on its front end for a fixed list of routing requests (keyed `G1` to `G20`), for
the rewrite table's example paths, for a fixed list of canonical, old slug and attachment redirects (`CANON`,
`PAGED`, `ATTACH`, `ATTACH-PAGES`, `FRONT-PAGE`, `G17-trash`), for a fixed list of query-variable requests on a
plain-permalink site (`FQ-G1` to `FQ-G9`, `FQ-G14`, `FQ-G15`, `FQ-G22`, `FQ-G23`), for the main query's items, some
as logged-in visitors through `cookie_session` cookies (`FQ-G10` to `FQ-G12`, `FQ-G16` to `FQ-G18`, `FQ-G24`, the content-page and
`error` answers of the 404 decision), for the password form and the `postpass` action (`FQ-G19`, `FQ-G20`: its cookie,
login headers and redirect for every kind of target, and the form after a wrong and a right password), for the admin
shorthands (`FR-G21`), and for
MySQL's `WEEK` numbers of the week archives, into `target/wp-rest-parity/front-facts.json`: per request the status,
`Location`, `Cache-Control`, `Expires`, `Content-Type`, `Link`, `X-Redirect-By`, `X-Robots-Tag`, `X-Pingback`,
`Last-Modified`, the first 300 bytes of the body, the document title, a password form, the post titles the page lists,
the `<time datetime>` values and a feed's titles, and who asked, redirects not followed. The cast (the requests'
posts, pages, attachments, terms and the `book` type, with old slugs and old dates recorded by `update_post`) lives on
subdirectory sites of the network, one per permalink structure (`/gdef/` and `/gcan/` dated, `/gplain/` plain,
`/site2/` and `/gpn/` with `/%postname%/`, `/gcat/` with `/%category%/%postname%/`, `/gq/` and `/gm/` plain with the
query-variable requests' cast, `/gm/` with its authors, drafts and attachments of drafts), created
with the `create_site`, `option`, `post`, `update_post` and `outsider` setup operations. It asserts nothing about
QuarkWord. It needs `-Dfront.facts=true` as well as the profile: without that property the class is skipped, which is
what CI's `-Pwp-parity` cell relies on, so the parity run never records the front facts by itself.

## The media parity run

`MediaParityDbTest` in `integration-tests/media` compares the media library below the REST layer with WordPress's
(`mvn -pl integration-tests/media -am verify -Pwp-parity`). The 19 scenarios of `scenarios/media/index.txt`
(`MediaScenarios`) not marked `vips` each run on a fresh subdirectory site on both sides: WordPress is uploaded to
through its REST media routes, QuarkWord through the test application's media resource, with the files of
`MediaFixtures`. After each step `MediaComparison` compares, under WordPress's names, the outcome (accepted, or the
refusal's code and message), the attachment's post columns, its meta, every pointer of its metadata, the files of its
upload folder, a query's attachments and the setup posts' featured images. Ids become the scenario's refs, the site
URL, a network site's `sites/<id>/` folder and the current `yyyy/MM` folder are normalised, and the byte size of every
file a side wrote itself becomes `{bytes}` (pixels are never compared). Scenarios marked `editor` need GD on
WordPress's side and are skipped with a message without it (QuarkWord still plays them);
`-Dwp.media.require-editor=true`, as in CI, fails instead. Each scenario's observations go to
`integration-tests/media/target/media-parity/<id>.json` and every difference to `differences.tsv` there;
`-Dmedia.parity.only=m01,m04` narrows the run for local debugging (such a run never passes). CI runs it with
QuarkWord on PostgreSQL and on MySQL.

Its known differences are `integration-tests/media/src/test/resources/wp-media-parity-known-differences.txt`, in the
form of the REST run's below, labelled with the rows of the "Differences from WordPress" table of
`extensions/media/README.md`; `MediaKnownDifferenceLabelsTest` checks that both name the same labels. Entries of a
skipped scenario are left out of the run, and so are those whose reason says `(needs gd_webp)` or `(needs gd_avif)`
when WordPress's GD does not write that format. The run needs at least 3,700 comparisons and one per scenario.

### The libvips media parity run

`MediaVipsParityDbTest` in `integration-tests/media-vips` (Java 25) plays all 20 scenarios against the application
with the libvips image processor, with its own known-differences file and `MediaVipsKnownDifferenceLabelsTest`; CI
runs it in the JDK 25 cells. m01–m19 are compared with WordPress with GD, as above. The scenario marked `vips` (m20:
WebP, AVIF, HEIC and HEIF, animated GIF and WebP, TIFF, a HEIC sequence, BMP) is compared with WordPress with Imagick,
whose answers `ImagickFactsSide` replays from `integration-tests/media-vips/src/test/resources/imagick-facts/m20.json`,
so the host needs neither GD nor Imagick for it. It is compared like the others: everything but the byte sizes of the
files each side wrote, which become `{bytes}`.

`m20.json` is recorded WordPress output, committed as an exception to the rule that recorded answers stay under
`target/`: it is small measured data (no WordPress code), and only a separate run with Imagick can make it again. It
was extracted from GitHub Actions run 44250089682 (commit fbe3706) of `MediaImagickFactsDbTest` (ubuntu-24.04, PHP
8.4, ImageMagick 6.9.12-98, php-imagick 3.8.1), items v01–v07: for each upload the declared type, byte count and
SHA-256 of the request, then the stored attachment (post row, raw meta without the serialized metadata, the metadata,
the folder listing's paths) or the refusal's body. To make it again, push a temporary branch with a workflow that, on
ubuntu-24.04, installs `libheif-plugin-libde265` and `libheif-plugin-aomenc`, sets up PHP 8.4 with `gd` and `imagick`
(setup-php), runs `mvn -pl testing/wp-rest-parity -am verify -Pwp-parity -Dtest=MediaImagickFactsDbTest
-Dsurefire.failIfNoSpecifiedTests=false -Dwp.media.require-imagick=true` and uploads
`testing/wp-rest-parity/target/wp-rest-parity/` as an artifact (the facts run's workflow lived on such a branch and
is not kept in the repository); then take the same fields from the artifact's `verification-facts.json`
(`items.vNN[].request.body` for the type and hash, `notes.vNN["upload <name>"]` for the rest) and delete the branch.
`ImagickFactsSide` refuses a step whose bytes or declared type differ from the recorded upload's, so a changed fixture
fails the run instead of comparing against another file.

## The import run

`ImportParityDbTest` in `integration-tests/import-wxr` compares QuarkWord's WXR import with WordPress's importer:

```bash
mvn -pl integration-tests/import-wxr -am test -Pwp-parity -Dtest=ImportParityDbTest \
  -Dsurefire.failIfNoSpecifiedTests=false -DtestDb=postgresql
```

`WordPressRestSite.installImporter()` copies every file of the WordPress Importer 0.9.6 pin
(testing/wp-oracle's `wordpress-importer-0.9.6.sha256`, downloaded and checked by `WordPressSources`) into the tree's
`wp-content/plugins/wordpress-importer/`, with a marker file, and removes the copy when the JVM's last site on the tree
closes (a directory without the marker is never replaced or removed). The pin lists every PHP file under the plugin's
`src/` that the importer may load (tests and build scripts left out) and the plugin's main file, so any export runs;
the files PHP loaded while the importer ran whole imports inside WordPress (testing/wp-oracle's
`wordpress-importer-0.9.6.run-files.txt`) are a part of it. The setup operation `import_wxr {site, as, file, fetch,
rewrite, authors, author_map}` runs the importer's second step as `wp-admin/admin.php` runs it: the request is one for
`<site>wp-admin/admin.php?import=wordpress&step=2` (`WP_ADMIN`, `WP_LOAD_IMPORTERS`), the author form is in `$_POST`
before WordPress loads (so WordPress slashes it), the current user is `as`, `WP_IMPORTING` is defined and kses is
turned on when `force_filtered_html_on_import` answers true (a network always does). Each author maps to `create` (the
form's empty choice: WordPress creates the user from the export's author block) or to a user's login. It answers the
importer's `processed_posts`, `processed_terms` and `processed_authors`, its printed lines and the importer files PHP
loaded. Unlike the other operations it lets HTTP requests out: `WP_ACCESSIBLE_HOSTS` names `127.0.0.1`, and the site
switch `qw_parity_import_hosts` (a site option of `host:port` entries) makes `http_request_host_is_external` and
`http_allowed_safe_ports` accept the test's file server, as downloads from a public host would be. The switch
`qw_parity_genre` registers the hierarchical taxonomy `genre` on posts, in REST, which the test application registers
too.

Each export of `integration-tests/import-wxr/src/test/resources/wxr/` (`fixture-main.xml` and `fixture-f2.xml`, the
exports the importer's behaviour was recorded with, and `fixture-blocks.xml`, every block whose ids an import
remaps) is imported with each option set (attachments fetched and links rewritten; fetched only; neither; and the
first imported twice into one site) into a new subdirectory site on both sides, as alice, every author created, the
attachments fetched from the test's file server. Before it, each site gets what the recorded imports' site had (a post
Dup, the tag t1 and filler posts until WordPress's site gives one the id 10, which the export's attachment 10 names, for
the main export; Europe/Paris and a post holding the slug `same` for the second). QuarkWord's
side is the test application with the network turned on by a test profile; each export is first imported once into a
site of it that is not compared, so every compared import gives new ids there (keeping free ids is covered by the
import extension's DbTests, not here). Both sites are then read through
REST in the edit context: the posts, pages, media, synced patterns and navigation menus of the export, the listings
of those routes, the categories, tags and `genre` terms, and the users. Items are paired by their export
id through each side's map (WordPress's `processed_posts`, QuarkWord's import map), items without one by type and
title, terms by taxonomy and slug, users by login; ids become refs (`Normalizer`, plus the ids inside content), the
old site's host becomes `old.invalid`, dates of the run `{now}`, and `_links` and rendered fields are left out; raw
content and excerpts are compared line by line. An object neither side answers fails the run.
Every difference is written to `integration-tests/import-wxr/target/import-parity/differences.tsv`, with each case's
answers beside it. The known differences are `src/test/resources/wp-import-parity-known-differences.txt` there,
labelled with the rows of `extensions/import-wxr/README.md`'s table, which `ImportKnownDifferenceLabelsTest` checks
both ways. An entry must name only comparisons that differ: one that also covers a comparison matching WordPress
fails the run. The run needs at least 8,100 comparisons (known differences are not counted).

## The WordPress side

`WordPressRestSite.start` clones the template network into a database of its own, prepares it and starts `php -S` on a
free port; `root()` is the real `http://127.0.0.1:<port>/`. Preparing it (rest-setup.php `prepare`) sets the options
above, gives alice the network administrator role, creates the five users with their roles on the main site and one
application password each, and then deletes the installer's `admin` user, so both sides have exactly the five users.
`RestClient` sends a `RestCall` (a caller: `anonymous`, a user name, or `invalid`, a credential the server must
refuse; a method, a target, headers and an optional body) with java.net.http, never following redirects, and answers
an `Exchange` (status, headers, body, and `sentAt`, the moment the request was sent, which the normalisation of
recent dates uses). A call may carry its own credential instead (a `Cookie` and `X-WP-Nonce` of a cookie session, or an
`Authorization` header): the client then adds no application password. Further setup runs as rest-setup.php
operations on the database, from the command line, never over HTTP.

A must-use plugin, `php/qw-parity-mu.php`, is written into the tree before `php -S` starts and removed when the site
closes. It applies per-site switches, site options that are `"1"` where a site wants them (harness rules, through
WordPress's public registration functions and filters only):

- `qw_parity_book_type` registers the custom type `book` (public, in REST under `books`, with title, editor, author,
  excerpt, thumbnail, revisions, custom fields and autosave), the type QuarkWord's test application registers too,
  and with it the post meta `book_rating` (integer, single, default 3) and `book_tags` (strings, several values), in
  QuarkWord's registration order, after WordPress's `footnotes`. Every scenario site has it; the content facts run
  sets it on the main site;
- `qw_parity_book_formats` attaches `post_format` (outside REST) to `book`;
- `qw_parity_no_revisions` keeps no revisions (`wp_revisions_to_keep` answers 0);
- `qw_parity_no_trash` makes every type non-trashable (`rest_{type}_trashable`), so the "trash not supported" answer
  can be recorded.

The last three serve the content facts run.

Block themes run on WordPress's side too. `WordPressRestSite.withThemes(themes)` copies theme folders (QuarkWord's own
test themes, byte for byte, data files only) into the tree's `wp-content/themes/`, removed with the site. A site option
`qw_parity_theme` holding a stylesheet (a copied folder, or one of the tree's own, such as the default theme) makes
that theme the site's active theme: the must-use plugin answers it for the option `stylesheet` and its parent (the
`Template` header of its `style.css`, or itself) for `template`. Two harness rules stand for the calls a theme's
`functions.php` makes, since QuarkWord's themes carry no PHP: the `editorStyles` of the active theme's
`quarkword-theme.json`, then of its parent's, are added with `add_editor_style` at `after_setup_theme`, and its
`blockStyles`, then its parent's, are registered with `register_block_style` at `init` (name, label, inline CSS).

The router serves WordPress's front controller and its PHP files. A PHP file of the root asked for under a
subdirectory site's path (`/fr11/wp-login.php`) runs that file with the request URI kept, as the subdirectory
network's `.htaccess` rule `^([_0-9a-zA-Z-]+/)?(.*\.php)$ $2` does, so WordPress serves it for that site; a
subdirectory site's `wp-admin` and static files are not served (the main site's are).

## Scenarios

A scenario (`scenarios/*.json` in the resources, listed in `scenarios/index.txt`, plus generated ones) runs on a fresh
subdirectory site `/<id>/` on each side, with the five users and their roles there:

```json
{"id": "d03", "rule": "what the scenario shows",
 "setup": [{"term": "t:news", "as": "alice", "taxonomy": "category", "name": "News"},
           {"post": "p:draft", "as": "dave", "type": "post", "status": "draft", "title": "Draft"},
           {"option": "posts_per_page", "value": 5}],
 "requests": [{"as": "bob", "method": "GET", "target": "/wp-json/wp/v2/categories/{t:news}",
               "headers": {"Accept": "application/json"}}]}
```

- Setup steps create posts (`post`: a post, page, book or attachment through each side's own services, with
  optional `fields`: content, excerpt, password, parent, `date_gmt`, slug, menu order, comment status, sticky,
  categories and tags, format, featured media, template and meta), regular revisions (`revision`: an update of title
  and content by a user) and autosaves (`autosave`), the auto-draft of a new post (`draft`, on QuarkWord through
  `POST /quarkword/v1/drafts` as that user), an editor lock of a given age (`lock`), terms (category or post_tag,
  through each side's REST API, with an optional parent ref) and options; `own_site` makes a user the administrator of
  a new site of its own and takes the user's role on the scenario's site away, `leave` only takes it away. Each step
  names a ref (`t:` terms, `p:` posts, `r:` revisions and autosaves) that later steps and requests use in braces; each
  side puts its own id there. Every site starts with the refs `t:uncategorized` (its default category) and `u:<user>`
  for the five users.
- Theme setup steps: `theme` (one plain folder name, 1 to 64 of `a-z`, `0-9`, `-`, `_`) makes a theme the site's
  active theme (WordPress's side through the `qw_parity_theme` option, QuarkWord's through its theme switch);
  `template` stores a template or template part row (`w:` refs, with its type, status, slug, title, excerpt, content,
  theme terms, area, origin and dates; a `w:` ref is also looked up as a post, and a `revision` step may name one);
  `global_styles` stores a global styles post and `user_global_styles` names the site's user global styles post (`g:`
  refs, used by the `global-styles` routes): WordPress's side creates it as its editor's first read would, QuarkWord's
  answers the post its global styles module seeded. On WordPress's side these are rest-setup.php's `template`,
  `global_styles` and `user_global_styles` operations.
- `media` setup steps upload an attachment (`{"media": "m:photo", "as": "carol", "fixture": {"fixture": "jpeg",
  "args": [64, 48]}, "name": "photo.jpg", "type": "image/jpeg", "fields": {"post": "p:draft", "alt_text": "…"}}`):
  `fixture` names a `MediaFixtures` file and its arguments; `fields` are text fields (`post`, a `p:` or `m:` ref,
  `title`, `caption`, `description`, `alt_text`, `status`, and `generate_sub_sizes`, `"false"` only). WordPress's side
  uploads it through its REST media route, QuarkWord's through the test application's `POST /it/media`
  (`Media.upload` as the caller); both make no sizes unless the scenario is an `editor` one. Setup uploads are not
  compared; their `m:` refs are used in braces like the others. A post step's `thumbnail_meta` (a `p:` or `m:` ref)
  writes the raw `_thumbnail_id` meta past WordPress's image check (harness rule), for a featured id no write would
  store.
- Requests name their caller (`as`), method, target relative to the site, headers, content type and body. Unknown keys
  are refused, so a typo never drops a step. An upload request has `"upload": {"fixture": …, "name": …, "type": …,
  "fields": {…}}` (a multipart body: the fixture as the `file` part, declared as `type`, and the text fields, refs
  resolved) or `"raw": {"fixture": …}` (the fixture's bytes as the body, with the request's `contentType` and its
  `headerLines`, such as `{"Content-Disposition": ["attachment; filename=a.jpg"]}`, one header line per value).
  `"https": true` sends the request as one over HTTPS: `X-QW-Parity-Https: 1` to WordPress and `X-Forwarded-Proto:
  https` to QuarkWord (whose test application trusts forwarded headers from the loopback address); neither header is
  compared.
- A scenario with `"editor": true` needs an image editor on WordPress's side: the run asks WordPress once
  (`extensions`) and, without GD, skips it with `SKIPPED (needs an image editor): php8.4-gd is not installed on this
  host; the CI parity cell installs it`, unless `-Dwp.media.require-editor=true` (as in CI), which fails the run
  instead.
- A request with `"preload": {"type": "post", "post": "{p:x}"}` (and no body) compares the editor route's preload map:
  QuarkWord's side sends `GET /wp-json/quarkword/v1/editor/<type>/<id>` and takes its `preload`; WordPress's side
  takes the list of requests its own edit screen builds for the post and the caller (the setup operation
  `editor_settings` answers it beside the settings: the `block_editor_rest_api_preload_paths` filter's list at its
  last priority, read by `EditorPreloadPaths.fromWordPress`), sends each to WordPress as the caller and keeps the
  200s, with the headers the screen prints (`X-WP-Total` and `X-WP-TotalPages` as numbers, an empty set as `[]`). The
  edit screen's run is rolled back, so a scenario names the user global styles post with a `user_global_styles` step,
  which both sides then preload.
  Both maps go through the normaliser (each entry's ids by its own kind) and the usual comparison, one aspect path
  `/<key>/body/…` per entry. The order of the map's keys and of each entry's headers is not compared here (bodies
  compare parsed); `EditorPreloadDbTest` pins them against the recorded page instead.
- A request `{"as": ..., "editorSettings": {"type", "post", "keys": [...]}}` is an editor settings comparison: the
  editor route's GET for that post, of whose `settings` both sides answer the named keys
  (`RestScenario.EditorSettings.pick`: a list `(keys)` of the named keys in the settings' order, then each with its
  value). WordPress's side takes the settings its edit screen builds (`rest-setup.php` operation `editor_settings`: the
  request for `<site>wp-admin/post.php?post=<id>&action=edit`, `edit-form-blocks.php` stopped at its first
  `admin_enqueue_scripts` callback, the settings taken at `block_editor_settings_all`'s last priority, every write
  rolled back); QuarkWord's side reduces the route's answer the same way. The call carries the keys in the header
  `X-QW-Parity-Editor-Settings`, which is not compared. On WordPress's side the canvas's assets
  (`__unstableResolvedAssets`) lose WordPress's core files: every `<link>` and `<script>` element whose address is in
  the site's `wp-includes/` or `wp-admin/` folder, with its line feed, except the block library's theme sheet
  (`wp-block-library-theme-css`), which QuarkWord names (harness rule,
  `RestScenario.EditorSettings.withoutCoreAssets`); the theme's elements are compared byte for byte.
- A setup `option` step may name a switch of the must-use plugin only when the test application has its counterpart
  built in; QuarkWord's side then sets nothing, and any other `qw_parity_*` switch fails the scenario there. The
  pairs (`QuarkWordSide.BUILT_IN_SWITCHES`) are: `qw_parity_hidden_type` ↔ `ItHiddenType` (the same public type
  `qw_hidden`, outside REST, so a scenario can name a parent or a featured image of a type REST does not show);
  `qw_parity_notice_block` ↔ `ItNoticeBlock` (the dynamic block `qw-it/notice`, whose renderer prints its escaped
  `message`); `qw_parity_block_types` ↔ `ItBlockTypes` (`acme/notice`, `acme/supports`, `acme/late` and the
  `qw-probe/*` types of the block-supports probes); `qw_parity_patterns` ↔ `ItPatterns` (the patterns `qp/inner`,
  `qp/outer` and `qp/plain`) with `qw_parity_no_core_patterns` (WordPress without its core patterns, as QuarkWord
  ships none); and `qw_parity_quarkword_theme` ↔ the built-in synthetic theme (WordPress's active theme is the
  harness's classic `quarkword` theme). The test application always registers its block types and patterns (they
  show only on routes no other scenario requests), so block types, rendering and pattern resolution are compared with
  WordPress's rather than only their errors.
- A front-end scenario (`"front": true`) sends page requests, `as` an anonymous visitor only, and is compared by
  status and a few headers (see below). Its first setup step sets `permalink_structure` (the harness gives every
  scenario site `/%postname%/`, so a front-end scenario always says which structure it means). Its setup may also
  update a post through each side's REST API as a user (`{"update": "p:hello", "type": "post", "as": "alice",
  "fields": {"slug": "hello-world"}}`: `POST /wp/v2/<base>/<id>` with the REST fields, refs resolved as in a post
  step), so WordPress records the old slug or date as an author's edit does; an `option` step whose value is one ref
  in braces (`{"option": "page_on_front", "value": "{p:home}"}`) sets that ref's id. A request may name `session`, a
  user whose login session it carries: WordPress's side opens one with rest-setup.php `cookie_session` and sends its
  two login cookies; QuarkWord's opens a preview session with `POST /wp-json/quarkword/v1/preview/session` as the user
  and sends the `quarkword_preview` cookie (the front end's logged-in visitor). Neither sends an application password
  or a token then. A session request's target may hold `{preview:p:<ref>}`: each side replaces it by the query part
  of that post's preview link as the session's user reads it from the autosaves route in the edit context (WordPress
  reading in the same login session, so the preview nonce is bound to it; QuarkWord with the user's token), so a
  valid preview pair is compared although its nonce differs between the sides; the post needs an autosave.
- The hand-written scenarios come first: one per item of the REST verification list (`d01` to `d28`), then `x01` to
  `x06` for rules found later (among them who writes terms, `x04`, and a member of another site only, `x05`: a
  `{"leave": "<user>"}` setup step takes the user's role on the scenario's site away). The content scenarios follow:
  `p01` the read permission matrix of the posts collection, `p02` its parameters, `p03` a single post and its password,
  `p04` the derived fields, `p05` links and embeds, `p06` the term and format filters, `p07` creating, `p08` updating,
  `p09` deleting, `p10` post meta on writes, `p11` the revisions routes, `p12` the autosaves routes, `p13` the
  auto-draft of a new post, `p14` the front-end preview answers to an anonymous visitor, `p15` search, `p16` generated
  slugs. The media scenarios follow: `e01` the media routes and their OPTIONS, `e02` an attachment item, `e03` its
  links, `e04` the media collection, `e05` upload refusals, `e06` uploads, `e07` updates, `e08` deletes and
  post-processes, `e09` posts' featured media; `e07e` and `e08e` are their `editor` halves. The editor-extras scenarios
  follow: `f01` synced patterns (`/wp/v2/blocks`), `f02` pattern categories (`/wp/v2/wp_pattern_category`), `f03`
  block types (with the block-supports probes), `f04` the block renderer, `f05` block patterns and their categories,
  `f06` the themes routes on the harness theme, `f07` the oEmbed proxy's offline answers (`*.invalid` hosts, embed
  handlers, the site's own URL), `f08` URL-mode upload refusals, `f09` the editor route's preload map, `f10`
  navigation menus (`/wp/v2/navigation`) and the navigation fallback (`/wp-block-editor/v1/navigation-fallback`) on a
  site with menus, `f10n` the fallback creating its "Navigation" menu on a site without a published one, `f11` the
  global styles routes, `f12` and `f12b` the template routes and their revisions on the harness's classic theme, `f13`
  the editor settings of the synthetic theme for alice, bob and carol, on posts and a page. The front-end
  scenarios follow: `fr01` plain mode, `fr02` the default structure's singles, pages and archives, `fr03` the plain to
  pretty canonical redirects, `fr04` date archives, `fr05` paging and nextpage with a static front page, `fr06` old
  slugs, old dates and the 404 guess, `fr07` and `fr07p` attachments with attachment pages off and on, `fr08` author
  archives, `fr09` the `%category%` structure, `fr10` previews in login sessions, `fr11` password-protected posts and
  `wp-login.php?action=postpass`, `fr12` the `/%postname%/` structure, `fr12p` the PATHINFO structure `/index.php/%postname%/`, `fr12n` a structure without a trailing slash,
  `fr13` the headers of front-end answers. Then 60
  generated scenarios for each of the seeds `rest-a` and `rest-b`, the same on every run: random callers, routes, methods and query
  parameters drawn from each route's declared arguments, keeping clear of requests whose answers differ as a whole (see
  `RestScenarios`).

The block themes' scenarios (`scenarios/themes/`, listed in their own `index.txt`, read by `RestScenarios.themes()`)
run in `integration-tests/theme` (`ThemeRestParityDbTest`), each site starting with a theme step: `t01` the themes
routes, `t02` the types, `t03` to `t03c` the global styles routes on `qwrest`, its child `qwrestkid` and the default
theme, `t04` to `t07` the templates and template parts (their lists, filters, items, lookups and refused writes) on
the three themes, `t08` the template revisions and autosaves, `t09` to `t09c` the editor settings with the canvas's
theme elements, `t10` to `t10c` the whole editor preload map for alice, bob and carol.

## Normalisation and comparison

Before comparing, `Normalizer` makes the two sides' answers comparable: hosts and ports of local URLs become `{host}`
(the scheme is kept) and the scenario's site path `{site}/`; ids of known refs become the ref, in id fields (`id`,
`parent`, `author`, `post`, `term_id` and the like, by the kind of object) and inside local URLs, while an unknown id
becomes `#?<id>` (in URLs too) so that it still differs; `registered_date` becomes its format; the index's own
`authentication` (a key of the body, or of an envelope's body) becomes `{auth}`; the editor preferences' `_modified`
stamp `{stamp}`. Users, terms, posts and revisions are numbered apart, so an id is looked up among the refs of its
kind (`u:`, `t:`, `p:`, `r:`), chosen by the field (`author` a user, `post`, `featured_media`, `p`, `page_id` and
`preview_id` posts, `parent` a term in a term and a post in a post or a revision) or by the object and route an `id`
belongs to. Values that differ by nature become a shape: a `preview_nonce=` value in any text `{nonce}`; a lock value
(`<time>:<user id>`) under a key naming a lock `{lock}:<user ref>`, so the holder still compares; and a `date`,
`date_gmt`, `modified` or `modified_gmt` within two minutes of the request's `sentAt` `{now}` (both sides run within
seconds of each other), older dates compared as they are. `targetHints` and `Allow` are left as they are: they are
compared per caller.

`RestComparison` then compares, per request, the status, the headers `Allow`, `X-WP-Total`, `X-WP-TotalPages`,
`Link`, `Content-Type`, `Location`, `X-Robots-Tag`, `X-Content-Type-Options`, `Cache-Control`, `Expires`, `Vary`,
`Access-Control-Expose-Headers`, `Access-Control-Allow-Headers` (and `Access-Control-Allow-Origin`, `-Credentials` and
`-Methods` when the request sent an `Origin`) and the normalised body: JSON parsed (`[]` and `{}` distinct, key order
ignored), anything else as text; one aspect per differing JSON leaf. For the scenarios about PHP's escapes and the
order of keys (`d14`, `d21`), a body equal once parsed is also compared byte for byte (`body:raw`), each value the
normalisation changed written as its normalised JSON and every other byte kept. The namespaces, routes and index links
QuarkWord does not serve yet are a fixed, named list: each one WordPress lists is recorded as a `wp-only` aspect.
A list of block templates or template parts compares its theme files as a set: WordPress lists them in its
directory iterator's order, QuarkWord in its file index's order, so both sides' file items (source `theme`, or a
`wp_id` of 0 without a source) are sorted by id after the stored rows before the comparison.
Front-end links (`link`, `permalink_template`, `preview_link`, a search item's `url`, the `rel="alternate"` entry
of a `Link` header) are compared as they are: QuarkWord's follow the site's permalink structure as WordPress's do. A
front-end scenario's answers are compared by status and the headers `Location`, `Cache-Control`, `Expires`,
`Content-Type`, `Link`, `X-Robots-Tag`, `X-Frame-Options`, `Content-Security-Policy`, `Referrer-Policy` and
`Set-Cookie` only, never by body (the page's markup is the theme's, and the body is not compared until it is QuarkWord's to match): `Set-Cookie` by
each cookie's name, `path` and the set of its attribute names, in order, never by values (the cookie's, `expires`,
`max-age`), which differ by nature; `X-Redirect-By` (`WordPress` against `QuarkWord`) and `X-Pingback` are not compared. Every difference is
written to `integration-tests/rest-wp-v2/target/rest-parity/differences.tsv`, and each scenario's answers to
`target/rest-parity/<id>.json` there.

## Known differences

`integration-tests/rest-wp-v2/src/test/resources/wp-rest-parity-known-differences.txt` lists the deliberate
differences, one per line: scenario, aspect, label and reason, with `*` and `?` globs. The label is a row of the
"Differences from WordPress" table in `extensions/rest-wp-v2/README.md`, and `KnownDifferenceLabelsTest` checks that
every label used there is a row of it and every row is used. The front-end scenarios' differences are in
`wp-front-parity-known-differences.txt` beside it, labelled by the rows of `extensions/front/README.md`'s table, which
`KnownDifferenceLabelsTest` checks the same way; the run reads both files. Entries name the aspects that differ, never a whole
request, so the rest of a request is still compared. Every entry is asserted: an entry whose comparisons all match WordPress now, or
that covers no comparison, fails the run. A scenario of `none` documents a difference no scenario can show. Entries
naming generated scenarios by id are fragile: a change to the generator renumbers them.

The run also needs at least `MIN_COMPARISONS` comparisons (29750, 98% of the 30367 comparisons of the run that added
the front-end framing headers and cookie attributes, over 206 scenarios without GD's three editor scenarios), every scenario of the corpus, and at least one comparison per scenario, so a
harness that silently stops comparing fails; with the `wp-parity` profile on, a missing container runtime fails the run
instead of skipping it. `-Drest.parity.only=d01,x0` narrows the run to scenarios whose ids start so, for local
debugging; such a run never passes, since the other scenarios' known differences then match nothing.

## Capturing the block editor's traffic

The `capture-har` profile records the block editor's network traffic against the live WordPress site as HAR files,
for the administrator (alice) and the author (carol), for each flow (new post, open post, autosave, save draft,
preview, schedule, publish, image upload, the inserter's media tab, the media modal, a reusable block, link search):

```bash
mvn -pl testing/wp-rest-parity -am verify -Pwp-parity,capture-har -Dtest=EditorHarCapture
```

It is manual only and never runs in CI; it downloads Playwright's browsers on first use, and without the profile
neither Playwright nor the capture source is on any path. The files go to `target/har` (`-Dhar.dir=` to choose
another directory) and are never committed: they hold WordPress's responses. The browser keeps WordPress's
`http://localhost/...` URLs and cookies, and Playwright forwards those requests to the server's real port. Only REST
and admin-ajax traffic is kept (one open-post HAR is kept whole). Everything runs on the main site, since a
subdirectory site's `wp-admin` and `wp-login.php` are not served under the router.

The same profile runs the block editor's browser-facts run, `EditorBrowserFactsDbTest`: one test per question the
admin-editor and editor-assets references left to a real browser (`a01`–`a14`, `s01`–`s12`, `x01`–`x04`), each noting
what it saw under its item in `target/wp-rest-parity/verification-facts.json`, with one HAR per browser context in
`target/har/facts-<item>-<label>.har` (every WordPress request, response bodies omitted except in a09's HAR) and the
pages it reads in `target/wp-rest-parity/pages/`. It turns behaviour on per item through site options of the main site that the
harness's must-use plugin reads (`qw_parity_no_concat`, `qw_parity_no_classic_editor`, `qw_parity_bare_canvas`,
`qw_parity_dataviews_media`, `qw_parity_stub_media`, `qw_parity_stub_all_media`, `qw_parity_no_chrome_css`,
`qw_parity_notes_404`, `qw_parity_notes_400`, `qw_parity_themes_500`, `qw_parity_no_bindings_key`,
`qw_parity_nonce_403_once`, `qw_parity_block_styles`; each described in `qw-parity-mu.php`) and resets each one when
its item ends. Item `s09` downloads the release zip with its `.sha1` and `.md5` from wordpress.org into
`target/wp-pin/`, checks both and records the SHA-256; `x02` downloads the `oidc-client-ts` tarball from npm only with
`-Dfacts.npm=true`. `-Dtest=EditorBrowserFactsDbTest` overrides the profile's surefire `<includes>`, which name only
`EditorHarCapture`:

```bash
mvn -pl testing/wp-rest-parity -am verify -Pwp-parity,capture-har -Dtest=EditorBrowserFactsDbTest \
  -Dsurefire.failIfNoSpecifiedTests=false
```
