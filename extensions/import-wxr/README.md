# QuarkWord Import WXR

Imports a WordPress export (a WXR file) into a site: authors, terms, posts of every registered type, attachments and
meta, then the fix-ups and recounts. An import is a persisted background job that runs as the user who started it,
commits after every batch, and resumes after a restart from its last batch. It works on a single site and in a network.

## Coordinates

```xml
<dependency>
  <groupId>org.quarkword</groupId>
  <artifactId>quarkword-import-wxr</artifactId>
</dependency>
```

The extension brings the posts, taxonomy, outbound and security modules and the libraries lib-wxr, lib-php-serialize,
lib-wp-blocks, lib-wp-html, lib-wp-shortcode and lib-wp-kses. The media, rest-wp-v2 and front modules are optional:
without media, attachments are skipped and counted; without rest-wp-v2, there are no import routes; without front, the
site URL comes from the site option. Public API lives in `org.quarkword.importwxr`; `org.quarkword.importwxr.runtime`
is implementation and may change, except `ImportStep`, `ImportAbortHook`, `ImportContext`, `AbortContext` and the types they use, which
the module's own phases build on.

## Usage

Inject `WxrImports`. Every call needs the `import` capability on the site concerned (a site administrator has it, also
in a network).

```java
ImportId id = imports.start(site, new ImportSource.Upload(uploadedFile, "export.xml"), ImportOptions.defaults());
Optional<ImportStatus> status = imports.status(id);
List<ImportStatus> recent = imports.list(site, 10);
ImportStatus stopping = imports.cancel(id);
```

- `start` copies the file into the spool and queues the job; the caller may delete its file afterwards. An
  `ImportSource.ServerPath` names a file on the server instead, which must lie under one of
  `quarkword.import.allowed-directories` once symbolic links are resolved: use it for exports larger than an upload may
  be. A site has at most one queued or running import; another `start` is refused with `quarkword_import_running`.
- `status` answers the job as it stands, or empty when the caller lacks `import` on its site; `list` answers the site's
  jobs, newest first.
- `cancel` ends a job no worker took yet at once, and asks a running job to stop before its next batch
  (`cancelRequested`).
- `ImportException` carries a REST code and status: `quarkword_import_forbidden` (403), `quarkword_import_too_large`
  (413), `quarkword_import_running` (409), `quarkword_import_path_not_allowed` (400), `quarkword_import_invalid_option`
  (400), `quarkword_import_not_found` (404).

Each problem of a job carries a QuarkWord code and, where WordPress's importer reports the same problem, WordPress's
message text.

### The job

One worker per node, a virtual thread started with the application, takes one job at a time: the oldest queued job,
or a running job whose heartbeat is older than `resume-after` (its node stopped). The job reads the spooled file once
for its authors and terms, then runs the phases authors, terms, items, fix-ups, recount and report. Each phase writes
in batches of `batch-size` entries; a batch is one transaction, bound to the site, run as the job's user with term
counting deferred, and ends with the checkpoint (phase, position, counts, problems, heartbeat). Before every batch, in
its transaction, the job must not be cancelled and its user must still exist and hold `import` on the site; otherwise
the batch writes nothing and the job ends, cancelled or failed with `quarkword_import_forbidden`. A job's worker writes
the job only while it still holds the claim it took, so a worker that lost the job to another node changes nothing
more. When the application stops, the running job stops before its next batch and goes back to the queue.

Before a run reaches its first step, an empty batch checks the claim, a cancel and the user's capability, so a user who
lost `import` while the job was queued stops it before anything is done. A job that fails or is cancelled runs the
module's abort hooks (such as the term recount), which alone may write as the system. A row that cannot be read ends
the job failed.

A job that ends removes its spooled files; the users CSV is removed as soon as the authors are done. No password hash
is ever written to the job's row, its problems or the log. When the worker starts, it deletes spool files no job holds: only
names the spool gives (32 hex digits, `.wxr` or `.csv`), older than `resume-after` and at least an hour, and held by
no job of any node. A warning is logged when an existing spool directory grants access to others than its owner.

`ImportSource.Upload` and `ImportOptions.usersCsv` take files the server received (upload parts), read as they are:
never pass a path a client named there; that is what `ImportSource.ServerPath` and its allowed directories are for.

### Authors

The authors phase decides, for each author block of the export, who gets that author's content, and records it in the
map under the author's login. In file order, per author:

1. the user an earlier import of the same export mapped the author to, while that user exists. Nobody is asked then,
   and an `authorMapping` entry for that author is not looked at: once the map holds an author, it decides;
2. the user the `authorMapping` option names for the login (`Existing`);
3. the user who has the login in the identity provider;
4. the user who has the author's e-mail address (a profile's address, or an address the identity provider holds as
   confirmed; an address several users share finds nobody); `Create` skips this step;
5. a new user, created through the identity provider (`UserImports.importUser`) with the author's login, address and
   names, who gets the site's `default_role` (the subscriber role when the site has no such role).

Only the first `max-authors` authors of the export are handled this way. The content of any further author goes to
the default author; nobody is asked about them, and they get a problem (`author_over_limit`, one each for the first
twenty and one line for the rest) but no row and no entry in `ImportStatus.authors`.

WordPress stores names HTML-escaped and exports them as stored, so the login and the display, first and last name are
decoded once (`&amp; &lt; &gt; &quot; &#039;`) before the user is made; the names are then plain text (security D8
and D27), a backslash stays, and the login goes to the identity provider as it is (security D26). An address that is
not a valid one is left out. A matched user gets the content and nothing else: no role on the site, and never a
password.

Creating a user by import needs, of the job's user and outside any site, `create_users` on a single site (an
administrator has it) and `manage_network_users` in a network (a network administrator has it). That is WordPress's
rule: in a network its importer creates users only for `manage_network_users`, also when the network option
`add_new_users` gives site administrators `create_users`.

An author no user can be made for goes to the default author (the `defaultAuthor` option, else the importing user),
with the problem `author_create_failed`: the user may not create users, the identity provider refuses the login or
takes no users at all (also when it says so on being asked whether a login exists), or the login cannot be a user's
(empty, padded, longer than 60 characters). The problem's text is the line WordPress's importer prints for a user it
failed to create; where creating users is not allowed, WordPress itself prints nothing. Such an author is not
settled: the next import of the export tries again, and when a user can be found or made then, the map follows.
Posts already imported keep the author they got.

When the identity provider refuses the address as another user's, the author goes to that user; when QuarkWord can
name no such user (the address is unconfirmed there, or shared), the author is created without it. An identity
provider that cannot be reached, or that refuses QuarkWord's credentials, fails the import instead
(`author_identity_provider_failed`): start it again once it answers, and the map carries on where it stopped.

**Passwords.** WXR holds no passwords. Without more, every new user must choose a password at the first sign-in (the
identity provider's *Update Password* action). `ImportOptions.usersCsv` adds the hashes: a CSV with a header row and
the columns `user_login` and `user_pass` (WordPress's `ID,user_login,user_email,user_pass`; other columns and any
column order are fine), such as `wp user list --fields=ID,user_login,user_email,user_pass --format=csv` writes. Only
rows whose login the export lists are looked at, a login is compared exactly, and only a user the import creates
gets the hash, with no action asked: a user who existed keeps their own credentials, and the report names them
(`author_password_not_imported`). A hash WordPress's login could not check, and a login listed with two different
hashes, give that login no hash (`users_csv_row`, with the row's number and the login). A file larger than
`users-csv.max-size`, with more than `users-csv.max-rows` rows, without a header naming both columns once, or that is
not well-formed CSV gives no hash at all (`users_csv_unreadable`), and the import goes on without it. No problem, log
line or exception carries a cell of the file or its name.

The identity provider is asked outside any batch, and what it did cannot be rolled back. So the job's claim, a cancel
and the user's `import` capability are checked right before every question, and before a user is created the job
notes that it is about to. A job that stops between the creation and the batch that records it shows that author as
created, without a user; when the job is taken up again it completes that author instead of asking twice. A user it
finds under the login then counts as created by the job only when the profile is not older than the job; anyone
older was there before, and is a matched user. A job that ends there (cancelled, or its user lost `import`) leaves the
user in the identity provider without a role, and a later import of the export finds that user by login.

`ImportStatus.authors` lists what became of each author: the user, whether the import created it, and whether it got
its password from the CSV; an author without a user went to the default author. Counts: `authors_created`,
`authors_matched`, `authors_mapped` (settled by an earlier import of the same export, which asks nobody again),
`authors_unmapped` and `authors_over_limit`. Later phases read the result with `AuthorMap.load` inside a batch: `userOf(creator)` answers an
item's `dc:creator` (the login as written; a creator no author block has under that login is compared in the strict
form of logins on both sides; anyone else goes to the default author), and `byOldId` answers the author ids that meta
names.

### Terms

The terms phase goes through the export's term definitions as WordPress's importer does: every category, then every
tag, then every other term (`wp:term`), each group in file order. Per definition:

1. a term an earlier import of the same export mapped, and that still exists, is left alone (`terms_mapped`); a
   mapped term that was deleted since is imported again;
2. otherwise the definition's slug is looked up as WordPress's `term_exists` looks up text: as a slug, then as a
   name. A term found is used as it is (`terms_reused`): its name, description, parent and meta stay what they were.
   The name is compared as the taxonomy module compares names, ignoring case but not accents (its D3): `creme
   brulee` finds `Crème Brûlée` in WordPress and not here;
3. otherwise the term is created (`terms_created`) with the definition's name, slug and description, stored as a
   term saved by hand is stored (the name with `&`, `<` and `>` as entities and never encoded twice, the description
   through kses), and gets the definition's meta, every key, protected ones included.

A new term's parent is looked up the same way, at that moment, by the text the export gives: the parent's slug, or
its name in WXR 1.0 files. A parent that is not there yet leaves the term at the top level and marks its map row
(`pending.termParent`, the text) for the fix-ups, which set the parent once every term exists. An empty parent and
`0` mean none; a term that names its own slug is not marked, and neither is a parent text longer than 1,000
characters. A parent text that the slug rule reduces to nothing (`!!!`, `---`) and that no term has as its name can
never name a term: it is not marked but reported (`term_parent_failed`). Tags have no parent.

Not imported, each with the line WordPress's importer prints as the problem's text (`term_failed`):

- a term of a taxonomy the site does not have (`Failed to import <taxonomy> <name>`), counted as skipped under
  `unknown_taxonomy:<taxonomy>`. Fifty taxonomies get a kind of their own; terms of any further one are counted
  together, under `unknown_taxonomy:(others)`;
- a term that cannot be created (`terms_failed`): it has no name, or its name or slug does not fit its column, or it
  gives no slug and a sibling has its name, or the importing user may not create terms of its taxonomy. A category is
  named by its slug in that line (`Failed to import category <slug>`), a tag by its name (`Failed to import post tag
  <name>`).

`nav_menu` terms are left out and counted as skipped (`nav_menu`), without a problem.

Meta values are read as WordPress's importer reads them: plain text stays text, and serialized PHP becomes the JSON
of what it holds (an object as a JSON object whatever its class, a back-reference as a copy of what it points at). The
text stays what it was when it only looks serialized, and when it holds what a stored value cannot keep: PHP's null
as the whole value, an enum or a custom-serialized object, a number that is not finite or beyond a double, more than
64 levels, more than 16,777,216 characters in all, or back-references whose copies would hold more than that. A key that is empty, `0` or longer
than 255 characters gets no row, as in WordPress. A value longer than 16,777,216 characters, which the database
could not give back, is left out and reported (`term_meta_failed`), as is a value a registered key's sanitizer
refuses; the term is imported all the same.

A batch that fails for another reason (the database refuses a row, an observer of the application throws) is done
again entry by entry, and an entry that fails on its own, twice, is reported (`term_failed`) and left out: one term
never stops an import. Five entries in a row failing that way is the server's failure, not theirs: the import then
stops, failed, instead of leaving out term after term.

Names, slugs and taxonomies are cut to 80 characters in problems and counts.

### Items

The items phase goes through the export's items in file order, as WordPress's importer does, in batches of
`batch-size` items. A batch has fewer when its items are large or name many terms: it holds no more text than one
value of the export may, and closes once its items name half of `max-item-terms` terms. A batch is one transaction,
so it has the time a transaction may take (`quarkus.transaction-manager.default-transaction-timeout`, 60 seconds
unless set). Per item:

1. a `nav_menu_item` (the item of a classic menu) and a `revision` are left out and counted as skipped, under their
   type; so are global styles (`wp_global_styles`) while the import's saves are filtered, with a problem
   (`post_global_styles_filtered`), because the filter WordPress has for them is not here yet;
2. an item of a type the site does not have is reported with the line WordPress's importer prints (`Failed to import
   “<title>”: Invalid post type <type>`, `post_invalid_type`) and counted under `unknown_type:<type>`. The type is
   compared as written: `Post` is not `post`. Fifty types get a kind of their own; further ones are counted together,
   under `unknown_type:(others)`;
3. an item whose id this import already handled (an export that writes an id twice) is left out and counted
   (`duplicate_id`): the first counts, as in WordPress. An item without an id counts as handled when an earlier
   item was the same in type, title, date, slug, guid, content and excerpt. An item an earlier import of the same
   export mapped, and whose post still exists, is left alone (`posts_mapped`): no line, no terms, no meta; on such
   a second import every item of a repeated id is counted there. A mapped post that was deleted since is imported
   again;
4. an `auto-draft` is left out and counted (`auto_draft`);
5. an attachment is left out and counted (`attachments`);
6. an item whose date is no date is reported and left out (`Failed to import Post “<title>”: Invalid date.`);
7. a post the site already has with the item's title, date and type is used (`posts_existing`), with the line
   WordPress prints as a problem (`post_exists`: `Post “Dup” already exists.`). This is WordPress's `post_exists`: a
   post of any status counts, and a title or date the item does not give is not compared, so an item without a title
   is taken for the first post of its type with its date. The date is compared as the export writes it, and as a
   post imported from the item is dated here (by its GMT date, and by its local date as the site's zone has it).
   An item with the zero date, and one with neither title nor date, is no post the site has. The post gets a map row, the item's terms, and those of the item's meta rows it does not
   hold yet; nothing else of it changes, and it is not made sticky;
8. otherwise the post is created (`posts_created`), then gets its terms and its meta, and is made sticky when the
   item says so, whatever its type, status or password.

**The post.** It is created as the importing user would save it through the posts module. On a single site the
save filters are that user's: an administrator keeps scripts and event handlers, a user without `unfiltered_html`
does not (kses). In a network every save of an import is filtered, whoever imports, as WordPress forces its filters
on every import there: kses on title, content and excerpt, custom CSS stripped from blocks (also for a user with
`edit_css`), the `footnotes` meta sanitized, and the duplicate check's title filtered the same way. Term names and
descriptions, every other meta value and the password are stored as for any save of that user. With `rewriteUrls`,
content and excerpt go through the base URL rewrite first, so what it wrote is filtered too; the address written is
the site's URL in the scheme its admin has (a job has no request to take the scheme from). The guid is the
export's, never rewritten, and stored as WordPress stores a guid for every user: without tags, sanitized as a URL,
a bare `&` as `&amp;`. An item without a guid, or with one nothing is left of (`javascript:alert(1)`), gets the
post's own link. The status is stored as WordPress stores it: any text, as a key (`Pub lish!` is `publish`), a
published post dated ahead is `future`, a private post loses its password. An empty slug is made from the title for
a published post, and a taken slug gets a number. The author is the user the item's creator was mapped to (see
Authors); the menu order is cut to what the column holds.

**Ids.** With `preserveIds` (the default) a post keeps the item's id when no post of the network has it and it is at
most `quarkword.posts.max-kept-id`; otherwise, and without the option, it gets a new id. An id that is taken costs
no second try: the posts module gives the new id inside the same save. Every post created or used has a row in the
map under the item's id. An item without an id that is a whole positive number has no id: its row's key is made of
its type, title, date, slug, guid, content and excerpt, so the same item of the same export is known again, and
two such items are one only when they repeat all of that. Items that differ in content alone are two items: the
second then meets the first's post in the duplicate check, as in WordPress.

**Dates.** The local date is `wp:post_date`, the GMT date `wp:post_date_gmt`, each as `2020-01-02 03:04:05`; the
day alone, a `T` between day and time and a fraction of a second are read too, as WordPress's database reads them.
An empty date, `0` and the zero date `0000-00-00 00:00:00` are no date: without a GMT date it comes from the local
date in the site's time zone; without a local date from the GMT date; without both the post is dated when it is
imported. A draft or pending post without a GMT date keeps a floating date. A local date that is no date fails the
item; a GMT date that is no date counts as not given.

**Parents and featured images.** A parent the import already has is set at once, under its new id. One that comes
later in the export leaves the post without parent and noted in its map row (`pending.parent`, the export's id) for
the fix-ups. The featured image (`_thumbnail_id`) is handled the same way: stored under the new id when the import
has that post, else noted (`pending.thumbnail`) and not stored yet.

**Terms.** Each `category` element of an item that carries a slug names a term: `domain` is the taxonomy (`tag`
means `post_tag`), looked up by the slug as WordPress's `term_exists` looks up text (as a slug, then as a name). A
term that is not there is created from the element's name and slug (`terms_created`) and gets a map row
(`<taxonomy>:slug:<slug>`); one that cannot be created is reported with WordPress's line (`Failed to import
<taxonomy> <name>`, `term_failed`). Per taxonomy the item's terms replace the post's, also in a taxonomy the post's
type is not registered for. A `nav_menu` term is left out and counted, and a term of a taxonomy the site does not have
is reported and counted, as their definitions are. An item's first `max-item-terms` terms are read; the others are
left out, counted (`terms_over_limit`) and reported in one line (`post_terms_over_limit`).

**Meta.** Rows are added in the export's order, duplicates included. As in WordPress's importer, the rows of
`_edit_lock`, `_wp_attached_file`, `_wp_attachment_metadata` and `_wp_font_face_file` are left out, and `_edit_last`
names the user its author was mapped to (the value is read as a number; a row that names no author of the export is
left out). Values are read as term meta values are (see Terms). A key registered for the post's type is sanitized by
its sanitizer, with the importing user's identity; a value it refuses, and a value longer than 16,777,216
characters, is left out and reported (`post_meta_failed`), and the post is imported all the same.

**Comments** are not imported; they are counted as skipped (`comments`) for every post created or used.

**Failures.** An item the posts module refuses before it writes (no title, content and excerpt; a status, password,
ping status or guid longer than its column; a type, status or author the importing user may not use) is reported
with WordPress's line and the reason (`Failed to import Post “<title>”: <reason>`, `post_failed`, counted as
`posts_failed`), and the batch goes on. A batch that fails for another reason (the database refuses a row, such as a post
larger than a MySQL statement may be; an observer of the application throws) is done again item by item, and an item that fails on its own, twice, is
reported and left out whole: its post, its terms' assignments, its meta and its row. Five items in a row failing
that way is the server's failure, not theirs: the import then stops, failed.

The phase's position is the number of items done, so `ImportStatus.done` compares with `total` while it runs. Titles,
types and keys are cut to 80 characters in problems and counts.

## Configuration

| Key | Default | Meaning |
|---|---|---|
| `quarkword.import.max-size` | unset (no limit) | The largest export accepted, uploaded or read from a server path. |
| `quarkword.import.batch-size` | `50` | Entries per batch (one transaction and one checkpoint). |
| `quarkword.import.spool-directory` | `quarkword-import-spool` | Where exports wait while their job runs, relative to the working directory unless absolute. **Set a durable path** that survives a restart and that every node running jobs shares: a resumed job reads its file from here. |
| `quarkword.import.allowed-directories` | none | Directories server paths may name; none listed, server paths are refused. |
| `quarkword.import.max-value-chars` | `33554432` | The longest single value read from an export, in characters. |
| `quarkword.import.max-problems` | `1000` | Problems kept per job; further ones are counted in one final marker. |
| `quarkword.import.resume-after` | `5m` | Heartbeat age after which another worker takes a running job over. |
| `quarkword.import.poll-interval` | `2s` | How often an idle worker looks for jobs. |
| `quarkword.import.max-item-terms` | `500` | How many terms one item may name; further ones are left out and reported. An item's terms are set inside its batch's transaction, and the time that takes grows faster than their number. |
| `quarkword.import.max-authors` | `1000` | How many authors of an export users are looked up and created for, in file order; the content of any further author goes to the default author. |
| `quarkword.import.users-csv.max-size` | `10M` | The largest users CSV read; a larger one brings no password. |
| `quarkword.import.users-csv.max-rows` | `100000` | The most rows read from a users CSV, its header included; a longer one brings no password. |
| `quarkword.import.fetch.timeout` | `30s` | How long one attachment download may take. |
| `quarkword.import.fetch.max-size` | the media upload limit | The largest attachment downloaded. |
| `quarkword.import.fetch.parallelism` | `4` | Downloads at once. |
| `quarkword.import.fetch.allowed-hosts` | none | Hosts downloads may reach although they resolve to a private or loopback address (`host` or `host:port`). |

An upload is also limited by `quarkus.http.limits.max-body-size` (10240K unless set). The module does not raise it:
import a larger file from a server path. When `max-size` is above the body limit, a warning is logged at start.

```properties
quarkword.import.spool-directory=/var/lib/quarkword/import-spool
quarkword.import.allowed-directories=/srv/exports
quarkword.import.max-size=2G
quarkus.http.limits.max-body-size=64M
```

## Storage

Two tables, migration band 8, both deleted with their site:

- `qw_import_job`: one row per job (site, user, state, phase, position, counts, authors, problems, options, the spooled
  file names, the heartbeat and the claim version). A deleted profile leaves its jobs without user.
- `qw_import_map`: one row per object an import created or matched, keyed by site, source (the export's base site
  URL, through its SHA-256), kind (`author`, `term`, `post`) and old key. It is written in the same transaction as its
  object, so a re-run of the same export skips what is mapped, and a resumed job never finds half a batch. An author's
  key is the login as the export writes it (the SHA-256 of a login the column cannot hold or tell apart: longer than
  255 characters, or ending in a space); an author no user could be made for has a row too, marked `unmapped`, which
  stands for "the default author" of whichever import reads it, until a later import finds or makes a user. A term's
  key is `<taxonomy>:<old term id>`, or `<taxonomy>:slug:<slug>` for a definition without an id; an id or slug the
  export writes again gets `<taxonomy>:again:<n>:<id>` (or `…:again:<n>:slug:<slug>`), `n` counting from 2, so every
  definition has a row of its own; a key the column cannot hold or tell apart is `sha256:` and the SHA-256 of that
  key. A term an item names and the import creates has the key `<taxonomy>:slug:<slug>` too. A term's row carries
  `pending.termParent` while its parent is still to be set. A post's key is the item's id in the export, or, for an
  item without a positive id, `noid:` and the SHA-256 of its type, title, date, slug, guid, content and excerpt. A post's row carries
  `pending.parent` and `pending.thumbnail`, the export's ids, while its parent and its featured image are still to be
  set.

## Content rewriting

Three rewriters work on a post's text, in this order, and keep every byte they do not change:

1. **Base URL rewrite** (the `rewriteUrls` option): links to the export's base site URL in content and excerpts move
   to this site's URL, as WordPress's importer moves them. It reads the URL attributes of HTML tags (relative ones
   too), `url(…)` in `style` attributes, URLs in the text, and the top-level string attributes of every block (the
   known URL attributes also when relative, others only when absolute). It does not read `srcset`, scripts, styles,
   comments, nested block attributes, or the `html`, `head` and `body` tags. A URL is under the base when its scheme,
   host and port are the base's and its path is the base path or below it; it is written in WHATWG form (`a b` as
   `a%20b`, `é` as `%C3%A9`). A host name longer than 253 characters is never a URL under the base.
2. **Attachment URL map**: each imported attachment's original URL, and the sub-size names of that file
   (`photo-300x200.png` for `photo.png`), point at its new file, in plain and in escaped-slash (`http:\/\/…`) form.
   A URL is matched whole: it must end where the file name ends, which sentence punctuation (`…/photo.png.`) and CJK
   text right after the name do not prevent. After the base URL rewrite the map holds each attachment twice: under
   its original URL (which `srcset` keeps) and under that URL as the rewrite wrote it. A new URL that is not an http
   or https URL of file-path characters is not written and is reported; it never fails the remap. Such an
   attachment, and one that has no new file at all, still owns its names: no other attachment's entry takes them.
3. **Id remap**: post and term ids written into blocks, `wp-image-N` classes of images, `data-id` of gallery images
   and the id attributes of `[gallery]` point at the ids this import gave those objects.

A block whose attributes change is written again as lib-wp-blocks writes it; other blocks keep their bytes. Content
nested deeper than the block parser's limit (1024 levels) keeps its block attributes; its HTML is still rewritten.

## Differences from WordPress

| Label | Difference |
|---|---|
| D1 | An import is a background job that commits after every batch and resumes after a restart, and a site runs one import at a time (a second start answers 409). WordPress imports inside the admin request, records no progress, and lets two imports of one site run at once. |
| D2 | The importing user's `import` capability is checked before every batch: a user who loses it, or is deleted, stops the job at its next batch (failed, `quarkword_import_forbidden`). WordPress checks it once, when the request starts. |
| D3 | Post and term ids in imported content follow the ids the import gave: the `id` of image, cover, file, video and audio blocks, media-text `mediaId`, gallery `ids`, block and navigation `ref`, query `include`/`exclude`, navigation-link and navigation-submenu `id` (a post id for `kind` `post-type`, a term id for `kind` `taxonomy`; a link with another kind or with none is left, because its id could be either), `wp-image-N` classes on `img` tags, `data-id` on the `img` tags of a gallery block and of the image blocks directly inside it, and `ids`, `include`, `exclude` and `id` of `[gallery]`. WordPress never remaps them, so an id that was taken on the new site points at another post. |
| D4 | Attachment URLs are remapped exactly: only an attachment's own URL and the `-WxH` sub-sizes of that file, in plain and escaped-slash form, and only in what the import created. WordPress replaces each old URL and its name stem as plain text in every post of the site and in `enclosure` meta, so `photo2.png` becomes `photo-12.png`, and escaped-slash URLs in blocks are missed. |
| D5 | The base URL rewrite runs before the attachment map, and the map also holds the rewritten URLs, so sub-size URLs are remapped with the default "rewrite URLs" setting. WordPress's map keeps the old base, so the rewritten sub-size URLs keep pointing at the old names. |
| D6 | A block the import changes is written as lib-wp-blocks writes it: slashes and non-ASCII as they are, `<`, `>`, `&`, `"` and `--` as `\u` escapes, canonical spacing, the `core/` prefix dropped (`wp:core/image` becomes `wp:image`), and a block without content in the self-closing form. WordPress's importer writes the comment with escaped slashes (`http:\/\/…`), non-ASCII as `\u00e9` and `<` as `\u003C`, and keeps the name and the closer as they were. Other blocks keep their bytes in both. |
| D7 | The base URL rewrite compares the port: `http://host:9000/old/x` is not under `http://host:8099/old`. WordPress ignores the port and rewrites it. |
| D8 | A `)` that closes the parentheses around a URL in text is kept: `(see http://old/x)` becomes `(see http://new/x)`. WordPress drops the `)`. |
| D9 | In text, a URL ends at `"`, `'` and `]`, so `[audio src="http://old/a.mp3"]` keeps its quotes and `?a='1'` its query text. WordPress takes them into the URL and writes `[audio src=&quot;http://new/a.mp3%22]`, which breaks the shortcode. |
| D10 | In text, only the URL is replaced. WordPress writes the whole text node again: `&nbsp;` becomes a raw no-break space and `"` becomes `&quot;`. |
| D11 | Values that are empty or begin with `#` or `?` are left as they are, in HTML attributes, in `url()` and in block attributes. WordPress resolves them against the old base and moves them to the site root: `#top` becomes `/#top`, `?p=5` becomes `/?p=5`, an empty `href` or `url()` becomes `/`. |
| D12 | Blocks are read as the block parser reads them. So URL attributes are rewritten in the explicit `core/` namespace (`wp:core/image`) and in third-party blocks (`wp:acme/thing`), which WordPress's importer does not see as blocks; and they are left in what only the importer's own comment scanner takes for a block: a delimiter without its spaces (`<!--wp:image{…}-->`), a name with upper-case letters (`wp:Image`), and blocks inside two blocks left open at the end of the post. A block delimiter written inside an HTML tag (`<a title="<!-- wp:image {…} /-->">`) is a block to the block parser and part of the tag to WordPress's importer, so its attributes are rewritten here and not there. |
| D13 | A closer that does not match the open block does not stop the base URL rewrite: HTML, text and blocks after it are still rewritten. That is a closer with another name (`<!-- wp:group -->…<!-- /wp:columns -->`), or the closer of a block whose attributes are not valid JSON, which WordPress's importer does not take for a block. In WordPress it ends the rewrite for the rest of the post. After a closer with no open block at all, the rest of the post is text to the block parser, so block attributes there are left while HTML and text are rewritten. |
| D14 | A button's `linkTarget` is not read as a URL. WordPress reads it as a relative URL, so `"linkTarget":"_blank"` becomes `"/_blank"`. |
| D15 | In a CSS string inside `style`, a backslash before a line break continues the string and adds nothing, as CSS defines: `url('…/a.png\⏎')` is `…/a.png`. WordPress keeps the backslash, which the URL then reads as a slash (`…/a.png/`). |
| D16 | URL detection in plain text differs in edge shapes, and never corrupts the text. Glued to a word with `.` or `@` (`here.http://old/x`), the URL is rewritten cleanly (WordPress writes `here.http:http://new/x`); after `+` or a digit it is rewritten too (WordPress leaves it). The base host written without a scheme is left alone right after `-`, `.`, `/`, `:`, `@`, `\` or `_` (WordPress rewrites it and, after `/`, drops the slash), and when `-`, a dot with more of a name (`.x`), `@` or a variation selector follows it (WordPress rewrites the host and keeps what follows, or drops the selector). It is rewritten as a punycode name and when its last label is no public suffix such as `.local` (WordPress leaves those). A `\` right after a URL is not part of it, `http://@host/…` is read as the host's URL, and `http:host/…` without slashes is not a URL in text. In one run without spaces that holds two URL-like parts (`xold.example/old/?#a}éhttp://old.example/old/a`), each part is read on its own, so the second is rewritten; WordPress reads the run as one URL of another host and leaves it. |
| D17 | When the old base path holds percent-encoded bytes (`http://old/caf%C3%A9`), the rest of the path is kept: `…/café/x` becomes `http://new/x`. WordPress loses it and writes `http://new`. |
| D18 | A relative value whose rewritten form would begin with `//` is written in full, with the site's scheme and host: `/old//evil.example/x` becomes `http://new//evil.example/x`. WordPress writes `//evil.example/x`, which a browser reads as another host. |
| D19 | For an attachment whose name ends in `-scaled` or `-rotated` (WordPress's name for a large or turned upload), the sub-sizes WordPress named after the original (`photo-1024x683.jpg` for `photo-scaled.jpg`) are remapped to the new attachment's sub-sizes, unless another attachment is `photo.jpg` itself. WordPress's importer misses them. |
| D20 | Authors are mapped without asking: to the user the author mapping names, else to the user who has the login, else to the user who has the e-mail address, else to a new user; an address the identity provider refuses as another user's maps the author to that user, or creates the author without the address when QuarkWord can name no such user. A second import of the same export finds its authors in the map. WordPress matches nobody: each author is mapped by hand in a form or created, creating a login that exists fails and gives the content to the importing user (so a second import loses the authors), and an address another user has is accepted a second time. |
| D21 | An imported author's names keep their backslashes, and an author whose login holds a quote or a backslash keeps address and names. WordPress stores `Al\ice` as `Alice`, and creates `o'neil` as `oneil` without address or names. An address that is not a valid one is left out; WordPress changes or empties it. (The names are stored decoded, as plain text: security D8 and D27.) |
| D22 | A new user must choose a password at the first sign-in (*Update Password*), or keeps the WordPress password whose hash a users CSV gives; a user who existed never gets a hash. WordPress gives every new user a random password and reminds the administrator to update them. |
| D23 | An author's login goes to the identity provider as it is (security D26), and an author whose login it refuses, or whose login cannot be a user's, goes to the default author: the user the `defaultAuthor` option names, else the importing user. WordPress sanitizes the login first and creates that user (`José Ñ` as `Jose N`, `a&amp;b <i>` as `ab`), and knows no default author but the importing user. |
| D24 | An identity provider that cannot be reached, or that refuses QuarkWord's credentials, fails the import. WordPress has no identity provider: whatever keeps it from creating a user gives that author's content to the importing user. |
| D25 | Users are made for the export's author blocks only, and an item's creator is looked up as written before the strict form of logins is compared. An export without author blocks (WXR 1.0) gives all its content to the default author. WordPress lists one author per creator of such a file and creates a user for each, and compares only strict forms, so two logins that differ only in characters the strict form drops are one author there. |
| D26 | Users are looked up and created for the first `quarkword.import.max-authors` authors of an export (1000 unless set); the content of any further author goes to the default author, with a problem. WordPress has no limit: it creates a user for every author block. |
| D27 | A term whose parent comes later in the export gets that parent in the fix-ups, once every term is there; a parent that would close a loop is not set. WordPress looks a parent up only when it creates the term, so such a term stays at the top level. |
| D28 | `nav_menu` terms (classic menus) are left out and counted, and a term of `link_category`, a taxonomy QuarkWord does not have, is reported like a term of any unknown taxonomy. WordPress has both taxonomies and creates the terms. |
| D29 | A term definition without a slug whose name a sibling already has is refused and reported, every time. WordPress refuses it only when that sibling was there before the import or term meta was written since the sibling was created; otherwise its term cache is stale and it creates a second term with a numbered slug (`alpha-2`). |
| D30 | A term of a flat taxonomy gets no parent. WordPress's importer stores the parent it finds for one (a tag written as a `wp:term` with a parent), although a flat taxonomy shows no hierarchy. |
| D31 | Term meta that looks like serialized PHP and cannot be read stays the text it was; WordPress stores an empty text. The text also stays for a value that reads as PHP's null (WordPress stores no value), for an enum (WordPress stores an empty text unless the site has the class), for a number beyond a double (WordPress stores `INF`), for a custom-serialized object inside an array (WordPress's import stops there with a fatal error), and for a value nested deeper than 64 levels, longer than 16,777,216 characters once written out, or whose back-references would copy more than that (WordPress stores the array). A value longer than 16,777,216 characters is left out and reported; WordPress stores it. |
| D32 | A term of a taxonomy whose terms the importing user may not create is reported and left out. WordPress's importer creates terms without asking for a capability. |
| D33 | A second import of the same export leaves every term the first one mapped alone, while that term exists. WordPress looks each definition up by slug and name again, so a term whose slug was changed in between is created a second time. |
| D34 | A slug or a parent text that the slug rule reduces to nothing (`!!!`, `---`, `?`) names no term here: such a definition's term is created from its name, such a parent is left out and reported, and an item's term with such a slug is created from its name and set on the post. WordPress's lookup then takes the oldest term of the taxonomy: as the definition's term, so it creates none; as the parent; or as the item's term, so the post gets a term it never had (`uncategorized`, the site's first tag). A `wp:term` without a taxonomy is reported even when some term of the site has its slug; WordPress then finds that term, in whatever taxonomy, and says nothing. |
| D35 | Comments are not imported: the comments of every post created or used are counted as skipped. WordPress imports them. |
| D36 | `nav_menu_item` items (the items of classic menus) are left out and counted, as is a `nav_menu` term an item names. WordPress imports the items into their menus. |
| D37 | `revision` items are left out and counted: QuarkWord keeps revisions in a store of their own, not as posts. WordPress imports a revision as a post of the type `revision`; a post whose parent is a revision keeps that parent there and has none here. |
| D38 | A post keeps its id when no post of the network has it and it is at most `quarkword.posts.max-kept-id` (posts D39); WordPress keeps it when its own site has no such post, whatever the id. So the second site of a network that imports an export gets new ids, and ids such as 2147483648 are not kept. An id that is not a whole positive number is no id, and the item gets a new one; WordPress reads the leading digits (`12abc` is 12). Without `preserveIds` every post gets a new id; WordPress has no such option. |
| D39 | A second import of the same export skips every item the first one mapped, while its post exists: no "already exists" line, no terms, no meta. A post found only by title, date and type gets the item's terms and those meta rows it does not hold yet (posts D42). WordPress finds every post again by title, date and type, sets its terms again and adds every meta row again, so each import doubles a post's meta; and it does not find a post whose title holds a backslash, which it then makes again (posts D40). |
| D40 | Post meta is read as term meta is (D31): a value that looks like serialized PHP and cannot be read stays the text it was, where WordPress stores an empty text; PHP's null as a whole value stays its text `N;`, where WordPress stores no value; a value longer than 16,777,216 characters is left out and reported. A number or a truth value read from serialized PHP is stored as that (`i:5;` as 5, `b:0;` as false); WordPress stores their text (`5`, an empty text). |
| D41 | A batch of items is one transaction, and an item that fails is left out whole: its post, its terms, its meta and its row. WordPress has no transaction: an item that fails half-way leaves what was written before. Five items in a row that fail for no reason of their own stop the import; WordPress goes on. |
| D42 | `fetchAttachments` is on unless it is turned off. In WordPress's import screen the box "Download and import file attachments" is not ticked. |
| D43 | An item the importing user may not save is reported and left out: the type's capability to create posts, to publish them or to edit others' posts is checked as for any save, as are the capabilities to create and assign terms. WordPress's importer checks no capability. |
| D44 | A featured image (`_thumbnail_id`) that names a post the import does not have is not stored until the import has that post, and stays unset when it never has; WordPress stores the export's id, which names another post of the new site, or none. Of several `_thumbnail_id` rows the last counts; WordPress stores each. A value that names no post (`abc`) is stored as it is; WordPress stores the id of whichever post it imported without an id, when there is one. |
| D45 | An item that names itself as its parent gets no parent. WordPress stores the post as its own parent. |
| D46 | A post's date is stored once (posts D3): when an item gives both dates and they disagree in the site's time zone, the GMT date counts and the local date follows it; WordPress stores both texts. A GMT date that is no date (`garbage`, `2020-02-31 00:00:00`) counts as not given and is computed from the local date; WordPress stores the zero GMT date for such a post, published or not. A local date with an hour beyond 23, a minute or a second beyond 59, fails the item (WordPress stores the zero date), as does a date before the year 1000 (posts D6; WordPress stores it). A fraction of a second is cut off; WordPress's database rounds the local date. |
| D47 | The duplicate check compares an item's date as the export writes it and also as a post imported from that item is dated here (posts D3): its GMT date in the site's time zone, and its local date as the zone has it, a time the zone skips being the time after the gap. So a post an import made is found again. WordPress compares the date as written with the local date it stored. An item with neither a title nor a date (a title of `0` counts as none) is never a duplicate; WordPress takes whichever post of the type its database answers first and gives that post the item's terms and meta. |
| D48 | `wp_global_styles` items are left out, counted and reported while the import's saves are filtered: in a network, and for an importing user without `unfiltered_html`. WordPress stores them through its global-styles filter, which drops unknown keys and, without `edit_css`, the custom CSS; QuarkWord has no such filter yet, and the skip goes when it arrives with global styles. An unfiltered import on a single site stores them as written, as WordPress does. |
| D49 | An item's terms beyond `quarkword.import.max-item-terms` (500 unless set) are left out and reported. WordPress has no limit. |
| D50 | An item without a positive id is known by its type, title, date, slug, guid, content and excerpt. A second item that repeats all of them is the first again: it is left out and counted (`duplicate_id`), also on a later import of the export. WordPress has no such key: it finds the first item's post by title, date and type and gives it the repeat's terms and meta once more, or, for an item with the zero date, makes a second post. |

## Source policy

Written from a prose description of WordPress's importer and from the output of WordPress 7.1.3 with the WordPress
Importer 0.9.6. WordPress PHP was read to understand that behaviour and runs as a test oracle; no WordPress code,
regular expression or comment is copied (QUARKWORD-SPEC.md §13).
