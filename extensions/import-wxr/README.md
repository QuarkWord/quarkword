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
without media, attachments are left out and counted; without rest-wp-v2, there are no import routes; without front, the
site URL comes from the site option. Users are looked up and created through the security module's `UserProvisioner`,
such as `quarkword-keycloak-provisioner`; without one, lookups find nobody, no user is created, and authors no profile
of the application matches go to the default author (see Authors).

Public API lives in `org.quarkword.importwxr`; `org.quarkword.importwxr.runtime` is implementation and may change,
except `ImportStep`, `ImportAbortHook`, `ImportContext`, `AbortContext` and the types they use, which the module's own
phases build on.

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
  be. In a network, only a network administrator may start one (see Security notes). A site has at most one queued or running import; another `start` is refused with `quarkword_import_running`.
- `status` answers the job as it stands, or empty when the caller lacks `import` on its site; `list` answers the site's
  jobs, newest first.
- `cancel` ends a job no worker took yet at once, and asks a running job to stop before its next batch
  (`cancelRequested`).
- `ImportException` carries a REST code and status: `quarkword_import_forbidden` (403), `quarkword_import_too_large`
  (413), `quarkword_import_running` (409), `quarkword_import_path_not_allowed` (400), `quarkword_import_invalid_option`
  (400), `quarkword_import_not_found` (404).

Each problem of a job carries a QuarkWord code and, where WordPress's importer reports the same problem, WordPress's
message text.

Options other than the defaults, such as an author mapped by hand, one created whatever matches, and the users CSV:

```java
ImportOptions options = new ImportOptions(
        true, // fetchAttachments
        true, // rewriteUrls
        true, // preserveIds
        Map.of("alice", new AuthorChoice.Existing(alice), "bob", new AuthorChoice.Create()),
        Optional.of(uploadedCsv), // usersCsv
        Optional.of(editor)); // defaultAuthor
ImportId id = imports.start(site, new ImportSource.ServerPath(Path.of("/srv/exports/site.xml")), options);
```

Besides the Java API, an import is started and followed:
- over REST, with the routes under `quarkword/v1/imports` (see [REST routes](#rest-routes));
- in dev mode, on the Dev UI's Import page (the dev-ui module): a site's imports with their reports, a form that
  starts an import of a file under `allowed-directories` as a user of the site, and a cancel button;
- in the admin (`quarkword-admin-gutenberg`), on Tools → Import, WordPress's importer screen: an upload with an optional
  users CSV and the three options, then the job's progress and its report, through the REST routes.

### What is imported

Authors become users (see Authors); categories, tags and the terms of every taxonomy the site has, with their term meta;
and items of every post type the site has, in file order: posts, pages, custom types, attachments with their files,
synced patterns (`wp_block`), navigation menus (`wp_navigation`), templates and template parts, and global styles (see
Items for when those are left out), each with its meta, terms, format and sticky flag. Then the fix-ups set what had to
wait (parents, featured images, term parents) and rewrite the texts (attachment URLs and the ids in blocks), and the
terms are counted again.

At the end of the recount, in a batch of its own, the site gets its fallback navigation menu when it then has no
published one (the posts module's `NavigationFallbacks.ensure`, as the job's user and authored by that user): the
published `wp_navigation` "Navigation", slug `navigation` made unique, holding a page list. WordPress's importer
creates no menu (D70); WordPress creates this one the first time a navigation without a menu is viewed, which a
QuarkWord page view never does (core-blocks D69), so an imported site gets it here, and the block editor's fallback
route answers it. A site with a published menu, the export's or its own, gets none, nor does a job that fails or is
cancelled. An importing user without `edit_theme_options` (a custom role given `import`) gets no fallback menu: the job
ends as usual and the site has no menu until an administrator's editor asks the fallback route for one.

Left out and counted as skipped: comments, the items and terms of classic menus (`nav_menu_item`, `nav_menu`),
`revision` items, auto-drafts, and items and terms of types and taxonomies the site does not have (those with a
problem). The report lists them by kind.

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
is ever written to the job's row, its problems or the log. When the worker starts, it deletes spool files no job
holds: only names the spool gives (32 hex digits, `.wxr` or `.csv`), older than `resume-after` and at least an hour,
and held by no job of any node. A warning is logged when an existing spool directory grants access to others than its
owner.

**Files that are no export.** The first read of the file refuses, before anything is written, what WordPress's importer
refuses: a file that is not an RSS channel; one without a `wp:wxr_version`, or with a version that is not digits, a
dot and digits (a plain RSS feed); and one whose DOCTYPE has an internal subset (even an empty `[]`), is not written
`<!DOCTYPE` in upper case, or follows a byte-order mark. The job fails with WordPress's words, `This does not appear
to be a WXR file, missing/invalid WXR version number`, under the code `wxr:not_wxr`, `wxr:version_missing`,
`wxr:version_invalid` or `wxr:doctype`, with the line and column where the reader found it. As in WordPress, a version
written after the first entry counts, and a plain DOCTYPE before the root (`<!DOCTYPE rss>`, with any root name, with
`SYSTEM` or `PUBLIC` identifiers, after a comment or an instruction) is read past and reported (`wxr:doctype`). A
DOCTYPE inside the document ends the reading there, as WordPress's importer stops at it: what came before is imported
(`wxr:doctype`, then `wxr:malformed`). No DOCTYPE is ever processed: no entity is defined, nothing it names is
fetched or read. A compressed file is not inflated (WordPress does not read gzip either), so a compressed bomb is
refused as not WXR. A value longer than `max-value-chars` fails the job in that first read too
(`quarkword_import_unreadable`). Elements nested deeper than the reader takes, or with a name longer than 1,000
characters, stop the reading there, as a break in the file does (`wxr:malformed`, see Report). The reader holds one
entry at a time, so the memory a job takes follows its largest item and the export's terms, not the file's size.

**Bytes that are not UTF-8** are sorted out per object, as WordPress's importer (and its database) sorts them; each
place is also reported as `wxr:invalid_encoding` with its line and column:
- in an item's title, content, excerpt or guid (overlong forms and encoded surrogates included), the post is left
  out, with its meta, terms and comments, with WordPress's line `Failed to import Post “<title>”` (`post_failed`;
  the quotes are empty when the title holds them);
- in a meta row or a comment, only that row is left out (a meta row with a `post_meta_failed` problem, where
  WordPress says nothing);
- in a term an item names, or in the name or description of a category, tag or term definition, that term is not
  created, with WordPress's line (`Failed to import post_tag `, `Failed to import category <nicename>`), the name
  shown empty when it holds them;
- in a slug, the bytes are read as Latin-1 characters, which the slug rule turns into letters (`s\xFF` is `sy`);
- anywhere else (the channel's title, an author's names) they become U+FFFD.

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

WordPress stores names HTML-escaped and exports them as stored. The display name is handed on as the export has it,
and the new user's profile stores it as WordPress's save filters store a display name, as WordPress's importer does
(`Alice &amp; Co <b>bold</b>` is stored as `Alice &amp; Co bold`; security, "Save-time filters"). The login and the
first and last name, which go to the identity provider, are decoded once (`&amp; &lt; &gt; &quot; &#039;`) and the
names made plain text (security D27); a backslash stays, and the login goes to the identity provider as it is
(security D26). An address that is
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
`authors_unmapped` and `authors_over_limit`. Later phases read the result with `AuthorMap.load` inside a batch:
`userOf(creator)` answers an item's `dc:creator` (the login as written; a creator no author block has under that login
is compared in the strict form of logins on both sides; anyone else goes to the default author), and `byOldId` answers
the author ids that meta names.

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
64 levels, more than 16,777,216 characters in all, or back-references whose copies would hold more than that. A key
that is empty, `0` or longer than 255 characters gets no row, as in WordPress. A value longer than 16,777,216
characters, which the database could not give back, is left out and reported (`term_meta_failed`), as is a value a
registered key's sanitizer refuses; the term is imported all the same.

A batch that fails for another reason (the database refuses a row, an observer of the application throws) is done
again entry by entry, and an entry that fails on its own, twice, is reported (`term_failed`) and left out: one term
never stops an import. Five entries in a row failing that way is the server's failure, not theirs: the import then
stops, failed, instead of leaving out term after term.

Names, slugs and taxonomies are cut to 80 characters in problems and counts.

### Items

The items phase goes through the export's items in file order, as WordPress's importer does, in batches of
`batch-size` items. A batch has fewer when its items are large or name many terms: it holds no more text than one
value of the export may, and closes once its items name half of `max-item-terms` terms. A batch also begins anew at
each attachment whose file it stores (see Attachments). A batch is one transaction, so it has the time a transaction
may take (`quarkus.transaction-manager.default-transaction-timeout`, 60 seconds unless set). Per item:

1. a `nav_menu_item` (the item of a classic menu) and a `revision` are left out and counted as skipped, under their
   type. Global styles (`wp_global_styles`) are saved like any item; while the import's saves are filtered they go
   through WordPress's global styles filter (unknown keys, values it finds unsafe and, without `edit_css`, the custom
   CSS dropped). An application without the global styles module has no such filter: there they are left out while the
   import's saves are filtered, counted under their type, with a problem (`post_global_styles_filtered`). With the
   module, an imported global styles post that lands under a theme's `wp_theme` term deletes that theme's untouched
   seeded styles post, so the imported styles apply (WordPress keeps both and reads the newer, its own empty one);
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
5. an attachment is left out and counted (`attachments`) in an application without the media module, and on a site
   whose media library is turned off; anywhere else it goes on as any item, and step 8 stores its file (see
   Attachments);
6. an item whose date is no date is reported and left out (`Failed to import Post “<title>”: Invalid date.`);
7. a post the site already has with the item's title, date and type is used (`posts_existing`), with the line
   WordPress prints as a problem (`post_exists`: `Post “Dup” already exists.`). This is WordPress's `post_exists`: a
   post of any status counts, and a title or date the item does not give is not compared, so an item without a title
   is taken for the first post of its type with its date. The date is compared as the export writes it, and as a
   post imported from the item is dated here (by its GMT date, and by its local date as the site's zone has it).
   An item with the zero date, and one with neither title nor date, is no post the site has. The post gets a map
   row, the item's terms, and those of the item's meta rows it does not hold yet; nothing else of it changes, and it
   is not made sticky;
8. otherwise the post is created (`posts_created`; an attachment counts as `attachments_created` with its file, as
   `attachments_without_file` without), then gets its terms and its meta, and is made sticky when the item says so,
   whatever its type, status or password.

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
has that post, else noted (`pending.thumbnail`) and not stored yet. Every post the import creates is noted for the
rewrite of its texts (`pending.text`).

**Terms.** Each `category` element of an item that carries a slug names a term: `domain` is the taxonomy (`tag`
means `post_tag`), looked up by the slug as WordPress's `term_exists` looks up text (as a slug, then as a name). A
term that is not there is created from the element's name and slug (`terms_created`) and gets a map row
(`<taxonomy>:slug:<slug>`); one that cannot be created is reported with WordPress's line (`Failed to import
<taxonomy> <name>`, `term_failed`). Per taxonomy the item's terms replace the post's, also in a taxonomy the post's
type is not registered for. A `nav_menu` term is left out and counted, and a term of a taxonomy the site does not have
is reported and counted, as their definitions are. An item's first `max-item-terms` terms are read; the others are
left out, counted (`terms_over_limit`) and reported in one line (`post_terms_over_limit`).

**Templates.** A template or template part keeps its slug per theme: it is made unique among the templates of the
theme its item names (the item's first `wp_theme` term that carries a slug, among the terms read), so the `header`
parts of two themes both keep `header`, and each theme's `header` block finds its own (posts D47). WordPress's
importer checks every one against the active theme, and renames another theme's `header` to `header-2`.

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
`posts_failed`), and the batch goes on. A batch that fails for another reason (the database refuses a row, such as a
post larger than a MySQL statement may be; an observer of the application throws) is done again item by item, and an
item that fails on its own, twice, is reported and left out whole: its post, its terms' assignments, its meta and its
row. Five items in a row failing that way is the server's failure, not theirs: the import then stops, failed.

The phase's position is the number of items done, so `ImportStatus.done` compares with `total` while it runs. Titles,
types and keys are cut to 80 characters in problems and counts.

### Attachments

An attachment item is handled where it stands among the items, by the media module. Per attachment:

**The URL.** The file is fetched from the item's `wp:attachment_url`, else from its guid, as WordPress's importer
fetches it. A URL that is a path (`/wp-content/uploads/2018/07/rel.png`) is read under the export's base site URL. A
URL longer than 2,048 characters is not fetched. A URL is asked for as WordPress's HTTP library asks for it: a space,
`[ ] { } ^ " | < >`, a backtick, a `%` that starts no escape and every character outside ASCII (as UTF-8) are
percent-encoded first, so `…/фото.png` and `…/one two.png` are fetched. The map and the file's name keep the URL as
the export writes it. Blanks around a URL make it no URL, as in WordPress.

**The download.** Files are fetched before the batch that stores them, outside any transaction, up to
`fetch.parallelism` at once, and only for items that will become new posts: not for an item the import already has,
nor for one the site already has (step 7). A download goes through the outbound module's safe fetcher: `http` and
`https` only, no user information, five redirects, each checked like the first URL, `fetch.timeout` for the whole
exchange, and at most `fetch.max-size` bytes (the media library's upload limit for the site unless set). A host that
resolves to a private or loopback address is refused unless `fetch.allowed-hosts` lists it (`old.lan`, or
`127.0.0.1:8099` to let a port through as well); link-local addresses, the cloud metadata addresses among them, stay
refused whatever the list says (see the outbound module). An entry of the list that is no host fails the start of the
application.

**A host that does not answer.** When `fetch.host-failure-limit` downloads in a row (5 unless set) could not connect
to a host, or got no answer from it within `fetch.timeout`, no further download from that host (the same name and
port) is tried in this run of the job: each fails at once, with a problem that says so, and its attachment post is
created without a file. Any answer of the host, a 404 too, starts the count again; a refused URL and a refused file
do not count. A job that is taken up again after a restart starts the count anew. `0` tries every download.

**The name.** As WordPress's importer names the file: the last segment of the URL's path as it stands (the query
and the fragment are no part of it; a URL without one gives the MD5 of the URL); then the `filename` of a
`Content-Disposition` header, read as the importer reads it (the header is cut at every `;`, the part named exactly
`filename` counts, every `"` is dropped, an empty name counts for nothing, the last one wins, `filename*` is not
read; a name sent as UTF-8 bytes is read as UTF-8); then, for a name without extension, the first extension of the
`Content-Type`, compared as the header writes it (`image/png` gives `.png`, `image/png; charset=binary` nothing).
The media library then cleans the name as for any upload, so slashes and backslashes in a header's name are dropped
and never followed (`../../up.png` is `up.png`, `a/b/c.png` is `abc.png`), and makes it unique in its folder
(`photo-1.png`). An answer with a control character in a header is no answer the fetcher takes: the download fails.

**The type.** The file goes through the media library's upload checks: its type is read from the end of its name
and must be one the importing user may upload, an image's content must be an image (a PNG named `.jpg` becomes
`.png`; markup named `.png` is refused), and the library's size limits apply. So `evil.php` is refused whatever its
`Content-Type` says. An HTML or script file (`.htm`, `.html`, `.js`) is never stored by an import, whoever imports.

**The folder.** The file goes to the year and month folder of the item's `_wp_attached_file` meta when that starts
with four digits, a slash and a month from 01 to 12 (`2019/03/photo.png` stays in `2019/03` whatever the post's
date); else to the folder of the post's date, and to today's folder for a post without a date (the zero date, which
dates the post when it is imported). Nothing else of that value is read, so no path in it is followed.
A site without year and month folders stores the file at the root of its uploads.

**The post.** The media library creates the attachment post with its file and its media row, in the batch's
transaction: with the item's title, description (content), caption (excerpt), slug, status, comment and ping status,
dates and mapped author, the item's id when ids are kept and it is free, and the parent when the import has it and it
is no attachment itself (else noted for the fix-ups, as for any post). Its guid is the new file's URL, as in
WordPress. The `_wp_attachment_image_alt` row of its meta becomes the media row's alternative text, cleaned as the media
library cleans it (tags stripped, D69);
`_wp_attached_file` and `_wp_attachment_metadata` are left out, as in WordPress, and the image's sizes are made anew
after the batch has committed. Nothing embedded in the file becomes its title, its description or its alternative
text. What an upload does not take from the item is set right after it, in the same batch, by a save of the post: a
menu order, a password, and a title that is empty or `0` (the post is then named by its id, as in WordPress). That
save follows every rule of a save; what the posts module refuses of it is a problem (`attachment_fields_refused`),
and the attachment stays as the upload made it.

**Without a file.** When `fetchAttachments` is off, when the download fails and when the media library refuses the
file, the attachment post is created alone, by the posts module, with the export's guid: a post without a media row
(media D22), which the REST API answers without a file (rest-wp-v2 D48). So a featured image, a parent and a block
that name the attachment still find it, and content keeps the old URL. A failure is a problem
(`attachment_fetch_failed`) with the line WordPress's importer prints and its reason:

| Reason | When |
|---|---|
| `Request failed due to an error: A valid URL was not provided. (http_request_failed)` | no URL, a URL the fetcher refuses (scheme, private address, port), a redirect to one |
| `Request failed due to an error: <what failed> (http_request_failed)` | the host did not resolve, no connection, the time ran out, the exchange broke |
| `Request failed due to an error: The host did not answer the last 5 downloads; this one was not tried. (http_request_failed)` | the host was given up (see above) |
| `Remote server returned the following unexpected result: Not Found (404)` | any status but 200 |
| `Zero size file downloaded` | an empty answer |
| `Downloaded file has incorrect size` | another size than `Content-Length` says |
| `Remote file is too large, limit is 10 MB` | more than `fetch.max-size` |
| `Sorry, you are not allowed to upload this file type.` and the media library's other refusals | the file is refused |

A later import of the same export finds the post in the map and does not try the download again.

**The map.** An attachment's row keeps what the fix-ups need in `data`: `urls`, the old URLs content may name it by,
each once (the URL it was fetched from, its guid, and the URL that answered when the download was redirected, which
`redirect` names again); and `url`, the new file's URL, when a file was stored. An attachment the site already had
(step 7) has its `urls` too.

**After a crash.** A batch stores one file, and stores it before it writes anything else. Before the file is
written, its storage key is noted in the job (`pending_storage_key`) with the file's size and SHA-256, in a
transaction of its own; the batch's checkpoint clears the note. The upload keeps its file when its batch does not
commit, and the import removes it itself, through the media library's `removeUnreferenced`: after a batch that
failed, at the start of the run that finds a note (after the application died between the write and the commit),
and when a job is cancelled or fails. A file is removed only while the job is this worker's, only when no media row
names it, and only when it holds the noted bytes. So:

- the attachment is stored again under the same name, with no file left behind and no second post;
- a worker that lost its job to another (a node that froze longer than `resume-after` and woke) removes nothing,
  also when its batch rolls back: the file under the name is the new owner's by then;
- a file another upload wrote under the noted name is never touched; the import then stores its own beside it
  (`photo-1.png`).

The note covers the attachment's main file. Generated sizes are made after the batch has committed, so a store that
never committed has left none. When the application dies after the commit and before the sizes are made, the next
run of the job makes them (where `quarkword.media.processing` is `async`, the media module does). A job that is
cancelled or fails in that moment leaves those images without sizes; the media library's post-process makes them. A
size file left by a process that died while it made sizes is the media library's to deal with, as for any upload.

### Fix-ups

Once every term and every post of the export is there, the fix-ups phase does what the earlier phases had to leave
open. Its writes are the direct ones WordPress's importer makes: no save, no revision, and the post keeps its
modification date.

1. **Parents and featured images of posts.** A post whose row names a parent (`pending.parent`) gets the post the
   import has for that id. A parent the import does not have (it is not in the export, was left out or failed)
   leaves the post without parent, as in WordPress. A parent that would make the post its own ancestor, as with two
   items that name each other or a longer ring, is not set and is reported (`post_parent_loop`): the ring then lacks
   that one link. To see that, the import reads the posts above the parent, each once per run, and remembers the
   links it set itself. A check that would have to read more than 20,000 posts it has not read before is not made:
   that parent is not set and is reported (`post_parent_failed`). So the limit is on the posts one check reads, not
   on how deep a chain may be: a chain the import links itself is followed to any depth. A featured image
   (`pending.thumbnail`) is set the same way, to whatever post the import has for the id, an attachment or not, as
   in WordPress; one the import does not have stays unset.
2. **Parents of terms.** A term whose row names a parent (`pending.termParent`) gets the term that text names now,
   looked up in the term's own taxonomy as `term_exists` looks up text. A text that names no term leaves the term at
   the top level; a parent that would make the term its own ancestor is not set and is reported
   (`term_parent_loop`).
3. **Texts.** In every post an import of this export created whose texts are still to rewrite (`pending.text`, set
   on each post the items phase creates), and in no other post of the site, the attachment URL map and the id remap
   (see [Content rewriting](#content-rewriting)) run over the content, and the map also over the excerpt and the
   values of the `enclosure` meta. The map is built once per run from the map rows of the export's attachments,
   those of earlier imports of the same export included: an attachment that has a new file is listed under its
   original URL, its guid and the URL that answered after redirects, and, when URLs are rewritten, under each of
   those as the base URL rewrite writes it. Every other attachment URL of the export only owns its names (see
   Content rewriting): the URLs of a row without a new file, and of an attachment item that has no row at all, for
   which the export is read once more. A new URL the map cannot write is reported (`attachment_url_refused`), and so
   is, once per attachment, an old URL it does not look for (`attachment_url_unmatched`; see Content rewriting). The
   ids a text names are looked up in the map rows of the export: a post by its old id; a term by its old id in
   whichever taxonomy has it, and not at all when terms of two taxonomies share that id in the export.

The rewritten text is stored as it is, without the save filters: it is text a save filtered, in which only URLs made
of file-path characters and numbers were exchanged, so it holds no markup the filters would take out.

A mark is cleared in the batch that follows it, whether its fix-up was made or could not be. So each is tried once,
also when the job is resumed, and the marks of an import that failed or was cancelled before its fix-ups are
followed by the next import of the same export: the parents and featured images it had still to set, and the texts
of the posts it created. A row whose marks a job followed becomes that job's row. The texts are rewritten once per
post, in the batch that clears the post's `pending.text`. That matters where an attachment's new URL is another
attachment's old one, as when the old and the new site share a host: a second pass would move such a link on to the
other file.

The phase counts `post_parents_set`, `term_parents_set`, `featured_images_set` and `posts_rewritten` (posts whose
content, excerpt or `enclosure` changed). A batch that fails is done again row by row, and a row that fails on its
own, twice, is reported (`fixup_failed`) and left as it is; five such rows in a row stop the import, failed. A post
the importing user may not read is reported and left (`post_parent_failed`, `post_rewrite_failed`).

### Recount

Term counting is deferred while a batch runs, as WordPress defers it during an import. The recount phase then
computes the counts again, of:

- every term the export has a map row for on the site: the terms of its definitions, created or used, and the terms
  created for its items;
- every term, of any taxonomy, assigned to a post or an attachment the job has a map row for: created or found
  there by the job, or created by an earlier import of the export whose marks the job followed in its fix-ups. That
  is the default category a post without categories got, a taxonomy's default term, post formats, and the terms of
  an attachment that got its parent only now.

Both sets are read from what is stored, by the job's id, so a job that was resumed recounts what all its runs did. The
terms of the job's posts come from the taxonomy module (`TermCounting.assigned`), read once per run. The phase comes
after the fix-ups, so an attachment is counted under the parent it ended with. It counts `terms_recounted`; its
position is the id of the last term recounted.

A post the site already had (`posts_existing`) may lose terms when the item's terms replace them. No row of the
import leads to those, so their counts are computed again at once, in the item's batch.

A job that fails or is cancelled recounts the same terms as it ends, as the system, from its map rows alone: what its
committed batches did is counted although the job never reached this phase.

### Report

The counts, the skipped kinds and the problems of every phase are stored with each batch and are the job's report
(`ImportStatus.counts`, `skipped`, `problems`). The last phase adds what the reader had to repair or noticed in the
file, each with its line and column and the code `wxr:` and the kind in lower case: `wxr:bare_ampersand`,
`wxr:illegal_character`, `wxr:unknown_namespace`, and, for an export that was cut off or breaks before its end,
`wxr:truncated` or `wxr:malformed` at the place where reading stopped. What was read up to there is imported, as in
WordPress's importer: an item the break cut in two is imported when the break came after the start of its first meta row
or comment, with its complete meta rows and comments (the row the break split is left out); any other entry the break
cut in two is left out. The reader keeps its first thousand repairs and a marker for the rest. They come after the
problems of the other phases, but their places are kept free from the start: once the other phases' problems reach
`max-problems` less those places, further ones are only counted, and the repairs are still listed. When the repairs
alone are more than `max-problems`, those that say where reading stopped come first. A job that fails or is cancelled
never reaches this phase, and its problems may then use those places.

## Save-time filters

An import writes users, terms and posts only through their modules' APIs, which apply WordPress's save filters once
(see each module's README):

| Data | Path | Filters |
|---|---|---|
| author display name | a new user's profile (`UserImports`) | WordPress's display-name filter on the export's text |
| term names and descriptions | term definitions and an item's terms by name, through `Terms.create` | `pre_term_name`, `pre_term_description` |
| item titles, content and excerpts | `Posts.create` / `Posts.update` | the post save filters, forced in a network |
| attachment and base URL rewrites | `PostImports.replaceText` | none, as WordPress's importer writes that text with plain SQL |
| options | none: an import writes no option | — |

## REST routes

With the REST module (`quarkword-rest-wp-v2`) in the application, imports are driven over REST, in the namespace
`quarkword/v1`. Every route needs the `import` capability on the request's site (on a network, site administrators
have it); without it the answer is WordPress's `rest_forbidden` "Sorry, you are not allowed to do that.", 401 for an
anonymous caller and 403 otherwise. As every REST route, only a Bearer token names the caller: a request with a session
cookie alone is anonymous, so a cross-site form cannot start an import. Without the REST module there are no routes.

| Route | Method | What it does |
|---|---|---|
| `/quarkword/v1/imports` | POST | Starts an import into the site: 202 with the job and `Location: <API root>quarkword/v1/imports/<id>`. The export is either the multipart file part `file` (with the optional file part `users_csv`, a users CSV `ID,user_login,user_email,user_pass`), or `path`, a file on the server under `quarkword.import.allowed-directories` (symbolic links resolved; anything else is 400 `quarkword_import_path_not_allowed`; in a network, only for a network administrator, anyone else gets 403 `quarkword_import_forbidden` whatever the path). Options as parameters (form fields of a multipart body, or members of a JSON body): `fetch_attachments`, `rewrite_urls`, `preserve_ids` (booleans, true by default), `author_mapping` (an object, or its JSON text: login to a user id or `"create"`; at most 10,000 logins of 1 to 60 characters) and `default_author` (a user id). A parameter or file part of any other name, two `file` parts, both `file` and `path`, neither, a users CSV without an uploaded export, or a mapping that is no such object is 400 `quarkword_import_invalid_option`; a value of the wrong type is 400 `rest_invalid_param`. A site with a queued or running import answers 409 `quarkword_import_running`, a file over `max-size` 413 `quarkword_import_too_large`, and a body over `quarkus.http.limits.max-body-size` Quarkus's own 413. An uploaded file is copied into the spool, within `max-size`, while the request runs. |
| `/quarkword/v1/imports` | GET | The site's imports, newest first, at most `per_page` (1 to 100, default 10), so a page that was reloaded finds its running import again. |
| `/quarkword/v1/imports/<id>` | GET | One import of the site. An id of another site's import is 404 `quarkword_import_not_found`, as an id no import has. |
| `/quarkword/v1/imports/<id>` | DELETE | Cancels the import: a queued one ends `cancelled` at once, a running one is asked to stop at its next batch (`running` with `cancel_requested` true); an ended one is answered as it is. 200 with the job. |

A job is answered as `{"id", "status", "phase", "progress": {"done", "total"}, "counts", "skipped", "problems":
[{"code", "line", "column", "item", "message"}], "authors": [{"login", "user", "outcome", "password_imported"}],
"cancel_requested", "created", "finished"}`. `status` is `queued`, `running`, `done`, `failed` or `cancelled`;
`phase` is `authors`, `terms`, `items`, `fixups`, `recount` or `report`; `created` and `finished` (null until the job
ends) are REST dates, the site's local time as `Y-m-d\TH:i:s`. An author's `outcome` is `created` or `matched` (with
its `user`), `creating` while the job is creating its user, `unfinished` when the job ended while creating it, or
`default_author` when its content went to the default author (`user` null). No answer holds the users CSV, its file
name, its path or its password hashes, nor the spooled export's path.

## Configuration

| Key | Default | Meaning |
|---|---|---|
| `quarkword.import.max-size` | unset (no limit) | The largest export accepted, uploaded or read from a server path. |
| `quarkword.import.batch-size` | `50` | Entries per batch (one transaction and one checkpoint). |
| `quarkword.import.spool-directory` | `quarkword-import-spool` | Where exports wait while their job runs, relative to the working directory unless absolute. **Set a durable path** that survives a restart and that every node running jobs shares: a resumed job reads its file from here. |
| `quarkword.import.allowed-directories` | none | Directories server paths may name; none listed, server paths are refused. A path is checked with its symbolic links resolved, then opened without following a link at its end, and refused when the file opened is not the one checked. Only list directories that untrusted users cannot write to: a user who can write in one could still swap a directory of the path between the check and the opening. |
| `quarkword.import.max-value-chars` | `33554432` | The longest single value read from an export, in characters. |
| `quarkword.import.max-problems` | `1000` | Problems kept per job; further ones are counted in one final marker. |
| `quarkword.import.resume-after` | `5m` | Heartbeat age after which another worker takes a running job over. |
| `quarkword.import.poll-interval` | `2s` | How often an idle worker looks for jobs. |
| `quarkword.import.max-item-terms` | `500` | How many terms one item may name; further ones are left out and reported. An item's terms are set inside its batch's transaction, and the time that takes grows faster than their number. |
| `quarkword.import.max-authors` | `1000` | How many authors of an export users are looked up and created for, in file order; the content of any further author goes to the default author. |
| `quarkword.import.max-definitions` | `100000` | How many authors and term definitions (categories, tags and other terms) an export may list. They are all kept in memory while the job runs, so a file that lists more fails before anything is written (`quarkword_import_too_many_definitions`). |
| `quarkword.import.users-csv.max-size` | `10M` | The largest users CSV read; a larger one brings no password. |
| `quarkword.import.users-csv.max-rows` | `100000` | The most rows read from a users CSV, its header included; a longer one brings no password. |
| `quarkword.import.fetch.timeout` | `30s` | How long one attachment download may take, redirects and body included. |
| `quarkword.import.fetch.max-size` | the media upload limit | The largest attachment downloaded; the media library's own limits apply to the stored file as well. |
| `quarkword.import.fetch.parallelism` | `4` | Downloads at once. |
| `quarkword.import.fetch.host-failure-limit` | `5` | After how many downloads in a row without a connection or an answer in time a host is given up for the rest of a job's run; `0` tries every download. |
| `quarkword.import.fetch.allowed-hosts` | none | Hosts downloads may reach although they resolve to a private or loopback address (`host`, or `host:port` to let that port through too). An entry that is no host fails the start. Link-local addresses stay refused. |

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
  item without a positive id, `noid:` and the SHA-256 of its type, title, date, slug, guid, content and excerpt. A
  post's row carries `pending.parent` and `pending.thumbnail`, the export's ids, while its parent and its featured
  image are still to be set, and, for a post the import created, `pending.text` while its texts are still to be
  rewritten. An attachment's row carries `data.urls`, `data.redirect` and `data.url` (see Attachments).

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
   text right after the name do not prevent. An old URL with a query (`…/photo.png?ver=2`, or a guid
   `…/?attachment_id=207`) is matched exactly, with no sub-sizes, and must end where the query ends (`?ver=2` is not
   in `?ver=23` or `?ver=2&x=1`). An old URL with any other character a path or query cannot hold here (a bracket, a
   comma, a quote, a space) is not looked for and is reported once per attachment. In the escaped form, block
   attributes write `--` as `\u002d\u002d` and `&` as `\u0026`: those are read as the characters they stand for, and
   a `--` of a new URL is written back escaped, so a URL on a punycode host (`xn--…`) is found in a block's
   attributes as in its markup. After the base URL rewrite the map holds each attachment twice: under
   its original URL (which `srcset` keeps) and under that URL as the rewrite wrote it. A new URL that is not an http
   or https URL of file-path characters is not written and is reported; it never fails the remap. Such an
   attachment, and one that has no new file at all, still owns its names: no other attachment's entry takes them.
3. **Id remap**: post and term ids written into blocks, `wp-image-N` classes of images, `data-id` of gallery images
   and the id attributes of `[gallery]` point at the ids this import gave those objects.

A block whose attributes change is written again as lib-wp-blocks writes it; other blocks keep their bytes. Content
nested deeper than the block parser's limit (1024 levels) keeps its block attributes; its HTML is still rewritten.

## Security notes

- **Who imports.** Every call and route needs `import` on the site, and the job writes as its user, checked again
  before every batch and before every question to the identity provider (see The job). The saves are that user's: kses
  and `unfiltered_html` apply as when the user writes, and in a network every import save is filtered (see Items).
  Users are created only by a user who may create them (see Authors). An import never stores an HTML or script file.
- **Server paths.** Only files under `allowed-directories` are read, and only directories that untrusted users cannot
  write to belong in that list (see Configuration). In a network, only a network administrator (who holds
  `manage_network_options`) may name a server path, since its files may belong to any site: a site administrator is
  refused with 403 `quarkword_import_forbidden`, the same answer whatever the path names, so nothing tells whether a
  file exists. An uploaded file part is never a path a client names.
- **Downloads.** Attachments are fetched through the outbound module's safe fetcher: private and loopback addresses
  only for hosts `fetch.allowed-hosts` names, link-local and cloud metadata addresses never, every redirect checked,
  bounded in time and size (see Attachments).
- **The export.** The reader never processes a DOCTYPE, defines no entity and fetches nothing an export names; values,
  nesting depth and names are bounded (see The job).
- **The users CSV.** Its hashes reach only the identity provider, for users the import creates. The spooled copy is
  deleted when the authors are done, and when the job is cancelled or fails; no job row, problem, log line, REST
  answer or Dev UI view holds a cell of it, its name or its path (see Authors).
- **REST.** Only a Bearer token names the caller, so a cross-site form cannot start an import (see REST routes).

## Parity testing

`integration-tests/import-wxr` holds the comparison with WordPress: `ImportParityDbTest`, with `-Pwp-parity`, imports
each test export, with several option sets, into new sites of a WordPress 7.1.3 network running the WordPress Importer
0.9.6 (its files pinned by hash in `testing/wp-oracle`) and of QuarkWord's network, attachments fetched from the same
local server on both sides. It then reads both sites through the REST API (posts, pages, media, synced patterns,
navigation menus, terms and users) and compares them field by field. Every difference it finds must be listed in
`src/test/resources/wp-import-parity-known-differences.txt` under a label of the table below, and every listed
difference must still differ. `ImportKnownDifferenceLabelsTest` checks that the file and the table name the same
labels, both ways. A few differences no REST field shows are listed with the export `none` and the reason.

```bash
mvn -pl integration-tests/import-wxr -am verify -Pwp-parity -Dtest=ImportParityDbTest \
  -Dsurefire.failIfNoSpecifiedTests=false -DtestDb=postgresql
```

It needs PHP 8.4 with `mysqli` and a container runtime for WordPress's MySQL, as the REST parity run does (see
`testing/wp-rest-parity/README.md`), and runs on both databases in CI. The rules of the rewriters are compared with
WordPress's importer case by case in the module's own tests, from recorded runs.

The deployment module's test applications leave the global styles and core blocks modules out, so that no import
there seeds user global styles posts: the default surefire run excludes their four artifacts from the class path and
`ImportWxrApp` excludes them from each application. `ImportGlobalStylesDbTest` and `ImportFilteredGlobalStylesDbTest`
run in a surefire execution of their own, `with-global-styles`, which keeps them; a new test that needs global styles
builds its application with `ImportWxrApp.withGlobalStyles` and is added to that execution's list.

## Differences from WordPress

| Label | Difference |
|---|---|
| D1 | An import is a background job that commits after every batch and resumes after a restart, and a site runs one import at a time (a second start answers 409). WordPress imports inside the admin request, records no progress, and lets two imports of one site run at once. |
| D2 | The importing user's `import` capability is checked before every batch: a user who loses it, or is deleted, stops the job at its next batch (failed, `quarkword_import_forbidden`). WordPress checks it once, when the request starts. |
| D3 | Post and term ids in imported content follow the ids the import gave: the `id` of image, cover, file, video and audio blocks, media-text `mediaId`, gallery `ids`, block and navigation `ref`, query `include`/`exclude`, navigation-link and navigation-submenu `id` (a post id for `kind` `post-type`, a term id for `kind` `taxonomy`; a link with another kind or with none is left, because its id could be either), `wp-image-N` classes on `img` tags, `data-id` on the `img` tags of a gallery block and of the image blocks directly inside it, and `ids`, `include`, `exclude` and `id` of `[gallery]`. WordPress never remaps them, so an id that was taken on the new site points at another post. |
| D4 | Attachment URLs are remapped exactly: only an attachment's own URL and the `-WxH` sub-sizes of that file, in plain and escaped form, and only in what the import created. WordPress replaces each old URL and its name stem as plain text in every post of the site and in `enclosure` meta, so `photo2.png` becomes `photo-12.png`, and escaped-slash URLs in blocks are missed. The sub-sizes of an attachment's guid and of the URL that answered after redirects are remapped as those of its URL; WordPress replaces those two URLs alone. An old URL with a query (`photo.png?ver=2`, a guid `?attachment_id=207`) is replaced only where it stands whole, as WordPress replaces it. An old URL holding a bracket, a comma or another character a URL path or query cannot hold here is not looked for at all, and each such attachment is reported (`attachment_url_unmatched`); WordPress replaces it as text. |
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
| D20 | Authors are mapped without asking: to the user the author mapping names, else to the user who has the login, else to the user who has the e-mail address, else to a new user; an address the identity provider refuses as another user's maps the author to that user, or creates the author without the address when QuarkWord can name no such user. A second import of the same export finds its authors in the map. WordPress matches nobody: each author is mapped by hand in a form or created, creating a login that exists fails and gives the content to the importing user (so a second import loses the authors), and an address another user has is accepted a second time. A user the import matches is not made a member of the site: its content may belong to a user without a role there, as when an author is mapped to an existing user in WordPress's form. |
| D21 | An imported author's names keep their backslashes, and an author whose login holds a quote or a backslash keeps address and names. WordPress stores `Al\ice` as `Alice`, and creates `o'neil` as `oneil` without address or names. An address that is not a valid one is left out; WordPress changes or empties it. (The first and last name reach the identity provider decoded, as plain text: security D27.) |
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
| D48 | In an application without the global styles module, `wp_global_styles` items are left out, counted and reported while the import's saves are filtered: in a network, and for an importing user without `unfiltered_html`. WordPress stores them through its global-styles filter, which drops unknown keys and, without `edit_css`, the custom CSS; such an application has no such filter. With the global styles module they are stored through that filter, as WordPress stores them. An unfiltered import on a single site stores them as written, as WordPress does. |
| D49 | An item's terms beyond `quarkword.import.max-item-terms` (500 unless set) are left out and reported. WordPress has no limit. |
| D50 | An item without a positive id is known by its type, title, date, slug, guid, content and excerpt. A second item that repeats all of them is the first again: it is left out and counted (`duplicate_id`), also on a later import of the export. WordPress has no such key: it finds the first item's post by title, date and type and gives it the repeat's terms and meta once more, or, for an item with the zero date, makes a second post. |
| D51 | An attachment whose file cannot be fetched, or is refused, is still imported: as an attachment post without a file, with the export's guid, so a featured image or a parent that names it finds it; the failure is a problem with WordPress's line, and a later import does not try the download again. WordPress imports no post for it, and a featured image then keeps the export's id, which may be another post's. |
| D52 | With `fetchAttachments` off, every attachment is imported as a post without a file, and counted (`attachments_without_file`). WordPress imports none of them and prints `Failed to import Media “…”` for each. |
| D53 | A download from a host that resolves to a private or loopback address needs that host in `quarkword.import.fetch.allowed-hosts`, and a port outside the outbound module's allowed ports needs a `host:port` entry. WordPress fetches from the site's own host and port whatever they resolve to, and refuses other private addresses. |
| D54 | A download has `quarkword.import.fetch.timeout` (30 s unless set) and may hold `quarkword.import.fetch.max-size` (the media library's upload limit unless set); the stored file also passes the media library's size limit and a network's upload limits. WordPress's importer gives a download 300 seconds, has no size limit unless a filter sets one, and switches a network's upload quota off while it imports. |
| D55 | An attachment whose `_wp_attached_file` starts with a month that is none (`2019/13/x.png`, `2019/00/x.png`) is stored in the folder of its date. WordPress makes the folder as written (`2019/13`). |
| D56 | An HTML file (`.htm`, `.html`) is never stored by an import. WordPress stores it for an importing user who may write unfiltered HTML, such as the administrator of a single site. |
| D57 | A file the media library refuses is reported with the library's words (`Sorry, you are not allowed to upload this file type.`, `The uploaded file could not be moved to …`); WordPress's importer says `Sorry, this file type is not permitted for security reasons.` and `The uploaded file could not be moved`. The reason of a failed exchange (no connection, the time ran out) is QuarkWord's text inside WordPress's line, where WordPress gives its HTTP library's. |
| D58 | An attachment that has a menu order or a password, or a title that is empty or `0`, gets them by a second save right after its upload, in the same batch. So its modification date is the time of the import, and what the posts module refuses of that save is reported and left as the upload made it. WordPress writes everything in one insert, with the post's date as its modification date. |
| D59 | An attachment without a date (the zero date) and without a `_wp_attached_file` path is stored in today's folder: the folder of the date the post gets. WordPress writes the folder `0000/00`. |
| D60 | An attachment URL longer than 2,048 characters is not fetched (`A valid URL was not provided.`); its post is created without a file. WordPress fetches a URL of any length. |
| D61 | An answer that carries a control character in a header (a `Content-Disposition` name such as `ab\x01c.png`) fails the download (`The download failed.`). WordPress takes the answer and cleans the name (`ab-c.png`). |
| D62 | After `quarkword.import.fetch.host-failure-limit` downloads in a row (5 unless set) that could not connect to a host or got no answer in time, the host's remaining downloads of that run are not tried: each is a problem, and its attachment post is created without a file. WordPress tries every attachment, for up to 300 seconds each. |
| D63 | A parent that would make a post its own ancestor is not set, and is reported: of two items that name each other the first stays at the top level, and a longer ring lacks the one link that would close it. WordPress stores the ring. A parent whose check would have to read more than 20,000 posts above it that the run has not read before is not set either, and is reported; WordPress sets it. Posts the run read before and links it set itself are not read again, so a chain the import links is followed to any depth. |
| D64 | The attachment URL map also runs over the excerpts of the posts the import created. WordPress replaces the URLs in content and in `enclosure` meta only. |
| D65 | An import that ends early, failed or cancelled, recounts the terms its committed batches touched as it ends, and a job taken up after a crash goes on where it stood. The next import of the same export then sets the parents and featured images the first had still to set, rewrites the texts of the posts the first created, and recounts their terms. WordPress, when an import dies, leaves the term counts it had deferred stale (a category of three published posts counted as two, one of one counted as none) and the parents it had still to set unset; a second import of the same file does not set those parents, and a term whose posts it only finds there keeps its stale count. |
| D66 | Elements nest at most 10,000 deep, counted from `<rss>`, so an item holds at most 9,997 levels of markup; deeper nesting ends the reading there, as a break in the file does (`wxr:malformed`, see Report): nothing after it is imported. WordPress's importer reads such an item, ever more slowly (10,000 levels took it 6 s; 100,000 did not end within five minutes). |
| D67 | A name in the export (of an element, an attribute or a namespace) may be 1,000 characters long; a longer one ends the reading there, as a break in the file does (`wxr:malformed`, see Report): nothing after it is imported. WordPress's importer takes any length. |
| D68 | An export that lists more than `quarkword.import.max-definitions` authors and term definitions together (100,000 unless set) fails before anything is written (`quarkword_import_too_many_definitions`). WordPress has no limit: it reads any number into memory. |
| D69 | An attachment's alternative text (its `_wp_attachment_image_alt` meta) is stored as the media library stores alternative text, cleaned as a text field: tags are stripped (`Alt <b>&</b>` becomes `Alt &`). WordPress's importer stores the meta as the export has it. |
| D70 | An import that leaves the site without a published navigation menu ends by creating the fallback menu: a published `wp_navigation` "Navigation" holding a page list, authored by the importing user (when that user may create menus). WordPress's importer creates no menu; WordPress creates the same menu later, during the first page view of a navigation without one, which a QuarkWord page view never does (core-blocks D69). The site's pages show the same navigation either way; the difference is when the stored menu appears (`/wp/v2/navigation` lists it right after the import). |
| D71 | (no longer a difference: reserved and never used) |

## Source policy

Written from a prose description of WordPress's importer and from the output of WordPress 7.1.3 with the WordPress
Importer 0.9.6. WordPress PHP was read to understand that behaviour and runs as a test oracle; no WordPress code,
regular expression or comment is copied (QUARKWORD-SPEC.md §13).
