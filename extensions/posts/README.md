# QuarkWord Posts

WordPress posts for QuarkWord: post types and statuses, saving with WordPress's rules (slugs, dates, sanitizing,
hierarchy, trash, sticky posts), post meta and queries. It requires the persistence and security modules and works on
a single site and in a network.

## Installation

```xml
<dependency>
  <groupId>org.quarkword</groupId>
  <artifactId>quarkword-posts</artifactId>
</dependency>
```

The extension brings `quarkword-persistence`, `quarkword-security`, `quarkword-lib-wp-kses` and
`quarkword-lib-wp-blocks`. Public API lives in `org.quarkword.posts`; `org.quarkword.posts.runtime` is
implementation and may change.

## Using it

Inject `Posts` and `PostMeta`. They work on the site the request is bound to. Another site is reached through the
persistence module's `SiteScope`, whose work runs without the caller's identity: check the caller first, then run the
work as `SystemIdentity` inside the scope.

```java
PostSnapshot post = posts.create(PostChanges.builder().title("Hello").status("publish").build());
posts.update(post.id(), PostChanges.builder().title("Hello again").expectedVersion(post.version()).build());
PostPage page = posts.query(PostQuery.builder().search("hello").perPage(5).build());
postMeta.add(post.id(), "rating", IntNode.valueOf(5), true);
```

- `Posts`: `create`, `update`, `publish`, `trash`, `untrash`, `delete`, `stick`, `unstick`, `stickyPosts`, `find`
  (one post, or many at once as WordPress primes its post cache for a list: one statement per thousand ids, the posts
  the caller may not read left out), `ancestors`, `uri`, `query`, `listed` and `uniqueSlug` (the slug a post would get, as a save would make it unique and filter
  it, read without locks and without writing; it tells whether any post of the site holds a slug, drafts, private
  and trashed ones included, and checks no capability, so it is for callers who may already edit the post, as
  WordPress's sample permalink is). `PostMeta`: `get`, `all`, `add`, `update` and `delete` (a key, or the values of a
  key equal to a value).
- `InternalPostMeta`: post meta for QuarkWord's own services that keep data on a post (the content renderer's oEmbed
  cache, `_oembed_*`): `get`, `withPrefix`, `addUnique`, `update` and `apply` (several changes as one write), with no
  capability and no protected-key check, never exposed to REST; a post of another site has no values and takes no
  write. Each write runs in a transaction of its own under the site's post lock and the row lock; a failed write is
  logged (a lock refused inside a post write at DEBUG) and answers as if nothing changed, so it never fails the caller
  (a render).
- `RegisteredMeta`: the registered meta keys (WordPress's `register_post_meta`) and the writes WordPress makes through
  them below its REST layer. `keys(type)`, `restKeys(type)` and `revisionedKeys(type)` list the definitions
  (`MetaKeyDefinition`: key, subtype, JSON schema, single, REST name, sanitizer, revisions, auth); `updateSingle`,
  `delete` and `replace` sanitize the value with the caller's identity (once), answer `UNCHANGED` for a single key
  whose one stored row already equals the value (no permission needed, as in WordPress), `DENIED` unless the caller
  holds `edit_post` and the key is allowed (not protected, or its auth says so), and otherwise change the rows under
  the site's post lock; `sanitize(post, key, value)` answers the value such a write would store (the sanitizer
  for the caller, the storable check) without writing, for autosaves. Built in: `wp_pattern_sync_status` for `wp_block` and `footnotes` for every type shown in REST
  that supports `editor`, `custom-fields` and `revisions`, decided once at startup after every type is registered
  (WordPress decides at `init` priority 20 and misses types registered later; QuarkWord has no late types, so there
  is no difference to record). Extensions register keys with `MetaKeyProvider` beans.
- `PostLocks` is the editor's post lock, WordPress's `_edit_lock` (`"<epoch seconds>:<user id>"`): `holder(post,
  acting)` answers the user whose fresh lock keeps `acting` out (a lock is fresh while its time is strictly later than
  now minus `quarkword.posts.lock-window`; the acting user's own lock never counts, the holder must be an existing
  user, and a value without user part names the post's `_edit_last`); `take` and `refresh` set the lock to the caller
  unless another user holds a fresh one, which they report as `Held` without writing (an absent or expired lock is
  taken again even if it was another user's, as the heartbeat does); `takeOver` sets it whatever is stored; `release`
  is a compare-and-set by the holder that does not delete the lock but backdates it to expire five seconds later
  (`"<now - window + 5>:<caller>"`), answering whether it changed; `current` reads the stored value. The system
  identity cannot hold a lock. Besides the REST API's lock routes, which serve the lock itself, only the revisions
  module's autosave branch reads locks; every other read and write ignores them, as WordPress's REST API does.
- `PreviewTokens` is QuarkWord's counterpart of the nonce in a WordPress preview link, computed and never stored:
  `issue(post, user)` (the caller must be `user` and hold `edit_post`) answers the base64url text (27 characters) of the
  first 20 bytes of HMAC-SHA256 over `preview|<site>|<post>|<user>|<tick>` with the site's secret, where the tick is the
  current time divided by half of `quarkword.posts.preview-lifetime`; the same token is answered for a whole tick.
  `verify(post, token, viewer)` recomputes it for the current and the previous tick (so a link is valid for at least
  the lifetime and at most twice as long, 12–24 h by default, as WordPress's nonces are), compares in constant time and
  requires that `viewer` holds `edit_post` on the post now. The secret is 32 random bytes kept in the site's option
  `quarkword_preview_secret` (base64, not autoloaded, not a registered setting, never exposed through REST), created
  with the site, in the transaction of `SiteCreated`; on a site without one (created before this module, or whose
  option was deleted) the first issued token creates it under the site's write lock; `verify` creates none. The secret
  per site is QuarkWord's own: WordPress's nonces use network-wide salts, constants its installer writes into
  `wp-config.php`, with a network option that `wp_salt` creates when one is missing; creating a WordPress site writes
  none. Deleting the option revokes every
  preview link of the site, and a malformed value refuses every preview with `IllegalStateException` until it is deleted.
- `PreviewSessions` names the user of the front module's preview pages as WordPress's login cookie does: `open(user)` (the caller must be
  `user` and a member of the site, or a super admin) answers a random token (43 characters) and its lifetime,
  `user(token)` the user of an unexpired session of this site, `close(token)` revokes it and `closeAll(user)` (the
  caller must be `user`) revokes every session of the user on the site. `LockReleaseTokens` are the one-time tokens
  behind WordPress's unlock nonce: `issue(post, user, lockValue)` (caller = `user`, `edit_post`) binds a token to the
  post, the user and the stored lock value, and `consume(post, user, token, lockValue)` (caller = `user`)
  answers true once for a matching, unexpired token and deletes it either way, so a token presented with another lock
  value is gone too. Both kinds live for `quarkword.posts.preview-lifetime` and are stored as SHA-256 hashes only; every
  lookup names the site and the kind (and, for release tokens, the post and the user), so a token of one kind is never
  found as another.
- `FeaturedImages` (`_thumbnail_id`) and `PageTemplates` (`_wp_page_template`) read and write the two internal meta
  keys the REST `featured_media` and `template` fields map to: `of(snapshot)` reads (0 and `""` when absent); `set`
  follows WordPress's write (featured image: 0 removes, an attachment of the site that can be a thumbnail is set by
  its absolute id, any other post of the site, an attachment that cannot be one included, removes it, an unknown id
  changes nothing; template: stored as given, `""` included). `FeaturedImages.set` answers whether the stored value
  changed: setting the value already stored, removing an absent one or naming an unknown id answers false.
- `PostChanges` holds the fields of a write; a field not given takes WordPress's default on `create` and keeps the
  stored value on `update`. `author` and `parent` use 0 for none. `date` is the local date in the site's zone,
  `dateGmt` the GMT date; `editDate` lets an update date a draft whose date floats (WordPress's `edit_date`);
  `clearDates` clears both dates as WordPress's empty `post_date` and `post_date_gmt` do: given dates are ignored and
  the post is dated now, its date floating when the status it gets is draft, pending or auto-draft. `guid` is the
  guid of a new post (the media module gives an attachment its file's URL), sanitized as WordPress sanitizes one;
  without it the guid is generated, and an update ignores it, as WordPress never changes a guid.
- With `expectedVersion`, an update of a post that changed since that version throws
  `jakarta.persistence.OptimisticLockException`. A post's version changes with every write of its row, meta writes
  included, except sticking and unsticking, the parent change a deleted parent hands down, and the internal meta
  `PostLocks`, `FeaturedImages`, `PageTemplates` and the revisions module's `_edit_last` write (those change neither
  the version nor the modification date, so an editor's heartbeat never makes another caller's update stale).
- Invalid input throws `PostException` (an `IllegalArgumentException`) whose `code()` is WordPress's error code:
  `invalid_post` (no such post on this site), `invalid_author`, `invalid_parent`, `empty_content`, `invalid_date`,
  `invalid_post_type` (the type `revision`),
  `db_insert_error` or `db_update_error` (a value too long for its column), and `rest_invalid_field` (sticking a post
  that is not of type `post` or has a password, or giving a password to a sticky post). The messages are not
  guaranteed to be WordPress's.
- A refused capability check throws Quarkus's `UnauthorizedException` when nobody is authenticated and
  `ForbiddenException` otherwise.
- **Transactions.** `Posts` and `PostMeta` check capabilities and input before they write. A capability refusal, an
  input refusal raised before the first write and a stale version leave the caller's transaction usable. Once a call
  has written, any failure marks the transaction for rollback before it propagates, so a failed call changes nothing.
  A refused lock (see [Locks](#locks)) also marks it.

### Capabilities

Checks follow WordPress's REST API (wp-admin's for restoring from the trash):

| Call | Needs |
|---|---|
| `create` | the type's `create_posts`; a status of `publish`, `future` or `private` also needs `publish_posts`; an author other than the caller (none included) needs `edit_others_posts` |
| `update` | `edit_post` on the stored post, then the status and author rules of `create` with the capabilities of the type the post will have; changing the type also needs the new type's `create_posts`, and its `publish_posts` and `edit_others_posts` rules apply to the status and author the post will have, given or stored |
| `publish` | `publish_post` |
| `trash`, `untrash`, `delete` | `delete_post` |
| `find`, `ancestors`, `uri`, meta reads | nothing for a post whose effective status is public; `read_post` otherwise |
| meta writes | `edit_post`; a key WordPress's `is_protected_meta` holds protected (the first of its UTF-8 bytes that is printable ASCII or a Latin-1 letter is `_`) is written by `PostMeta` only for the system identity, by `RegisteredMeta` for a caller the key's auth allows |
| `stick`, `unstick` | `edit_post` on the post, then the `post` type's `edit_others_posts` and `publish_posts` |
| `PostPermissions.restReadable` (both forms) | nothing: it answers the REST read decision for the caller it is given |
| `PostLocks.take`, `refresh`, `takeOver`, `release`; `FeaturedImages.set`; `PageTemplates.set` | `edit_post`; `PostLocks.holder` and `current` check nothing (the REST layer checks `edit_post` before it shows lock state) |
| `RegisteredMeta.stored`, `RegisteredMeta.sanitize` | nothing: the caller has read the post first (the REST layer's read checks come before its meta field) |
| `query`, `listed` | statuses other than `publish` need every queried type's `edit_posts`; what each caller then sees is described on `PostQuery` |

A type that is not registered is checked with the `post` type's capability names. Every save sanitizes the title,
content and excerpt with kses unless the caller holds `unfiltered_html`, and strips custom CSS from blocks unless it
holds `edit_css`; the system identity does not hold `unfiltered_html`.

Other modules (the REST API first) ask the same questions without calling a service, through two beans whose checks
read the database and answer false instead of throwing; each check exists for the current identity and with an
explicit `SecurityIdentity`:

- `PostPermissions`: `can(metaCapability, post)` for a post id or a post already read (a missing post, or a post of
  another site, is checked as a missing object, which every meta capability refuses; a public post is not
  `read_post`-readable by a logged-out caller, since WordPress's REST read rule for public posts is a status rule);
  `canType(genericCapability, type)` for a type capability by its generic name (`edit_posts`, `create_posts`,
  `publish_posts`, `edit_others_posts`, ...) mapped through the type's names, false for an unregistered type;
  `canCreate`, `canPublish`, `canEditOthers`; `canEditSomeRestType()` (`edit_posts` of at least one type shown in
  REST) and `canEditSomeRestTypeSupporting(feature)`; `statusVisible(status)`, WordPress's REST status visibility (a
  public status always, a status that is not internal, or `trash`, for a caller who may edit some REST type, any
  other never); `restStatuses()`, the registered statuses that are not internal, in registration order, then
  `trash`; and `restReadable(caller, post)`, WordPress's REST read decision: a published post, one the caller has
  `read_post` on (an attachment checked with the status it inherits), one of a public status, or one in `inherit`
  whose parent is readable by the same rule (no parent, or one not found, reads; a parent of a type not shown in REST
  does not; parents are followed until one repeats, and a chain deeper than 100 does not read); a post of another
  site never reads. `restReadable(caller, post, parents)` decides the same reading each parent through `parents`, so a
  caller deciding for many posts reads each parent once. `PostPermissions.typeViewable` and `statusViewable` are
  WordPress's viewable type and status.
- `PostAuthors.hasPostsVisibleToCaller(author, types)`: whether the author has a post of those types the caller may
  count, as WordPress's `count_user_posts` counts them for the REST user read rule: a published post, or a private one
  the caller may read (its own, or of a type whose `read_private_posts` it holds); unregistered types are left out.

### Saving

A save follows `wp_insert_post` and `wp_update_post`:

- **Fields.** Type and status are sanitized as keys (an empty type is `post`, an empty status `draft`; an attachment
  keeps only `inherit`, `private`, `trash` and `auto-draft`). A save whose title, content and excerpt are all empty is
  refused for a type that supports the three. A private post keeps no password. Comment and ping status default to
  the site's `default_comment_status` and `default_ping_status` options, and to `closed` for pages and types without
  comments or trackbacks.
- **Slugs.** A given slug, else the title, goes through the `SlugSanitizer`; draft, pending and auto-draft posts get
  no generated slug and no uniqueness check. Other slugs are made unique as WordPress does (per type, per parent for
  hierarchical types, against every post for attachments, never a feed name or `embed`, never an all-digit or
  `page<digits>` slug for a hierarchical type, never a number the site's permalink structure reads as a date for a
  `post`), with `-2`, `-3`, … within 200 bytes. Templates and template parts (`wp_template`, `wp_template_part`)
  are unique per theme instead, as in WordPress: a published template of the same type under the same `wp_theme`
  term takes the name (a private one too, for a caller who may read it), and feed names are no exception. On insert
  the theme is the active stylesheet, or the one the caller names with `templateTheme` (D47); on update it is the
  post's first `wp_theme` term by name, else the active stylesheet. The `TemplateSlugScope` bean decides; the
  taxonomy module provides it, and without it a template is checked against every post of its type. A post saved
  outside the trash takes its slug from trashed posts of the searchable types that hold it: they get the `__trashed`
  suffix and keep their slug in `_wp_desired_post_slug`.
  A published post of a flat type records its previous slug and day in `_wp_old_slug` and `_wp_old_date`.
- **Dates.** A post date is stored once, as the GMT instant, to the second; while a draft, pending or auto-draft post
  has no GMT date its date floats and its local date is its modification time. Local dates convert with the site's
  zone: a time in a daylight-saving gap moves forward by the gap, and an ambiguous time takes the offset in force at
  the UTC instant with the same digits (its first occurrence west of UTC, its second east of it), as PHP does. A
  published post dated 60 seconds or more ahead becomes `future`; a scheduled post dated less than that becomes
  `publish` (attachments never switch). A floating post is dated now on update unless `editDate` is set.
- **Hierarchy.** A parent must be a post of the same site. On every save of every type the parent goes through
  WordPress's loop check: a post that is its own parent, or whose parent's chain leads back to it, gets none; a loop
  further up the chain is cut by giving each of its posts no parent, in WordPress's order.
- **Guid.** Set once on insert: the `guid` given, else the post's permalink at that moment as the installed
  `LinkBuilder` builds it (the plain form, `home/?p=<id>`, without the front module). A given guid is stored as
  WordPress's save stores it, for every caller, filtered or not: its tags are stripped, it is sanitized as a URL to
  store (blanks around it go, a blank inside is `%20`, a backslash and other characters a URL cannot hold are
  dropped, a URL without scheme that is not relative gets `http://`), and a bare `&` is written `&amp;`. A guid
  nothing is left of (a `javascript:` or `data:` URL, only markup) counts as not given. What is left is refused as
  `db_insert_error` when it is longer than its column.

`publish` changes only the status, as WordPress's scheduled publishing (`wp_publish_post`) does; it returns false for a
published post. `publishIfDue` is the scheduled-publishing handler itself (`check_and_publish_future_post`): under the
site's post lock it publishes a `future` post whose GMT date is now or past, to the second, and does nothing for any
other post; the scheduling module calls it as the system identity. `trash` records the previous status and time in
`_wp_trash_meta_status` and `_wp_trash_meta_time`, stops a page being the front page or posts page, unsticks the post,
and saves it as `trash` with the `__trashed` suffix (its slug kept in `_wp_desired_post_slug`); its children keep it as
parent. `untrash` restores a post as a draft (an attachment as `inherit`) with its slug back. `delete` without `force`
trashes a post or page that is not in the trash yet; everything else is deleted for good. Deleting hands the post's
parent down to its same-type children (hierarchical types) and its attachments (a deleted attachment hands nothing
down), clears the parent of its other children, stops a page being the front page, posts page or privacy policy page,
and removes the row with its meta. `trash`, `untrash` and `delete` return the post as it was before; `trash` and
`untrash` return empty when there was nothing to do or the save was refused before it wrote.

### Save-time filters

Every path that writes a post's title, content or excerpt goes through `Posts.create` or `Posts.update`, which apply
WordPress's `title_save_pre`, `content_save_pre` and `excerpt_save_pre` filters once, for the saving user: kses
(`wp_filter_kses` on the title, `wp_filter_post_kses` on content and excerpt) and the custom CSS stripping only for a
user without `unfiltered_html` (or with filtered saves forced, as an import in a network), `trim`, invalid entities
and tag balancing for everyone. Content goes through them in WordPress's order: custom CSS stripped, then, when
filtered, the global styles filter (`GlobalStylesSaveFilter`, below), then the invalid entities converted, then kses:

| Path | Through |
|---|---|
| REST posts, pages and custom types (create, update), new auto-drafts | `Posts.create` / `Posts.update` |
| media upload (the title from the request, the file's embedded title or its name) and media update | `Posts.create` / `Posts.update` (the media module) |
| revision restore and an autosave of the user's own draft | `Posts.update`, as the restoring user (the revisions module); autosave revision rows go through the same sanitizer |
| WXR import items and attachments | `Posts.create` / `Posts.update`, filtered when forced |
| WXR import backfills (`PostImports.replaceText`) | none: WordPress's importer writes that text with plain SQL; only text the import already saved through the filters is rewritten (attachment URLs, the base URL) |
| posts QuarkWord seeds itself (`SeededPosts`, the user global styles post) | none: stored as WordPress stores a save made with kses removed |

### Kept ids

A create given `importId` (WordPress's `import_id`, which the WordPress importer passes) keeps that id when no post of
the network has it, and takes a new id otherwise; it needs the `import` capability, and an update ignores it. Post ids
are unique across sites, so an id another site holds is taken. Ids above `quarkword.posts.max-kept-id` (2147483647 by
default) are never kept. The insert runs in the caller's transaction, under the site's post lock:

1. On PostgreSQL the identity of `qw_post.id` moves forward to at least the id first, so no ordinary insert can draw
   it any more. A step of up to 1,000 values draws them one at a time; a longer step sets the identity at once. It
   never moves back. MySQL moves its auto-increment counter past an explicit id by itself.
2. The id is checked against every site's rows. On MySQL an id that looks free is also read with
   `for share nowait`: an id another transaction has inserted and not committed counts as taken at once.
3. Free: the row is inserted with that id, and the save goes on as any other (slug, guid, events). Taken: the row gets
   a new id.

On PostgreSQL an ordinary insert that drew the id before step 1 and has not committed is invisible to step 2: the
kept-id insert waits for it, inserts nothing once it commits (`on conflict do nothing`), and takes a new id in the same
transaction. Ordinary inserts are written to tolerate the reverse race too: a large post draws its id and spends
milliseconds storing its content before the id reaches the primary key, and a kept-id insert can take the id in that
window. The ordinary insert then draws a new id (`on conflict do nothing` on PostgreSQL, up to three draws; a caught
duplicate-key error on MySQL, one more draw), so an editor's save never fails on a duplicate key. A kept-id insert
locks another site's post only when that post was committed in the one statement between the check and the insert;
in the reverse race the ordinary save waits for the import's batch to commit, and on MySQL a wait longer than
`innodb_lock_wait_timeout` fails with error 1205, which is not retried.

`PostLookups.typeAndStatus(post)` gives the stored type and status of a post of the current site, whoever asks, as
WordPress's `get_post` gives them to a block that names a post by id and checks the status itself, so that such a
block tells a missing post from a draft, private or trashed one for a visitor as for an administrator (WordPress's
navigation block shows an empty menu for the first and its fallback for the others). Nothing else of the post is read; a missing post and another site's post
give nothing. The leak is WordPress's own: its output already tells a missing menu from one that is not published.

`PostLookups.exists(site, title, date, type)` is WordPress's `post_exists(title, '', date, type)`, as the importer
calls it: a post of the current site, of any status, equal on each argument that is given (an empty text or `"0"` is
not given, as PHP's `empty()` says; all three missing find nothing), the lowest id of several (D41). The title is
compared as a save by the caller stores it (trimmed, filtered when the caller's saves are), ignoring case; the date is
the post's local date in the site's zone, to the second.

### The fallback navigation menu

`NavigationFallbacks` is the menu WordPress falls back to when a navigation names none.
`mostRecentPublished()` is the newest published `wp_navigation` of the current site, by date and then by the highest
id (WordPress orders by date alone and leaves a tie to its database), read as anyone may read a published menu; a
draft, pending, scheduled, private or trashed menu is never answered, whoever asks. The navigation block of the
core-blocks module renders it, and its page list when there is none.

`ensure(author)` is WordPress's fallback for a writer: the newest published menu, else a new published
`wp_navigation` titled "Navigation", slug `navigation` (made unique as any slug is: `navigation-2` past a draft that
holds it), content `<!-- wp:page-list /-->`, authored by `author` (an empty author is no author, as WordPress's
page-view creation writes). It is saved through `Posts.create` with every rule of a save. The caller needs the menus'
`create_posts` and `publish_posts` (both `edit_theme_options`), and their `edit_others_posts` for an author other than
the caller; a refusal comes before any lock or write and leaves the caller's transaction usable. Concurrent calls
on one site create one menu: after the unlocked read finds none, the call takes the author's profile lock and the
site's post lock, reads again, and creates only when it still finds none, so every caller answers the same menu.
WordPress creates this menu during the first page view of a navigation without a menu, for any visitor; QuarkWord
never writes during a page view (core-blocks D69), so the menu is created only by the REST fallback route
(rest-wp-v2) and at the end of an import (import-wxr).

### The oEmbed cache posts

`OEmbedCachePosts` holds WordPress's `oembed_cache` posts of the current site: where the content renderer
(blocks-render) keeps the oEmbed answer of an embed rendered without a post. Each post is named (its slug) by the
cache key, published, untitled, with comments and pings closed, and holds the HTML or `{{unknown}}` as its content.
`find(key)` answers the content of the published post of that name. `store(key, html)` updates the post's content and
modification time (its date and author are kept), or creates it; `storeUnknown(key)` creates it with `{{unknown}}`
only when there is none. A new post's author is the current user, none for a visitor, as WordPress writes it. No
capability is checked and the content is stored without the caller's save filters (WordPress stores it with kses
removed). Each write is a transaction of its own: it takes the current user's profile lock and the site's post lock,
then reads the post again, so concurrent writers of one key leave one post. A write that fails (a refused lock, a
database error) is logged and changes nothing, and never fails the caller; a read that fails is logged and answers
nothing. While a cache post of another status (draft, private, pending, trash) holds the key's name nothing is written
(WordPress would add a post named `<key>-2`, `-3`, … on every render; blocks-render D54). A key other than 1 to 200
lower-case ASCII letters, digits, `-` or `_` names no post. Deleting a user keeps the cache posts it caused, as
WordPress keeps them; WordPress keeps the deleted user's id as their author, QuarkWord leaves them without one.

### Seeded posts

`SeededPosts.insertUnless(exists, changes)` inserts a post QuarkWord seeds itself (the global styles module's user
global styles post of a theme), stored as WordPress stores a save made with kses removed: no save filter runs, so the
content is kept byte for byte whoever the caller is; no capability is checked; the author is the one given, or none;
and the save events fire as for any insert. It joins the caller's transaction and takes the site's post lock first,
then asks `exists`: when it answers true nothing is inserted. The lock is held until the caller's transaction ends, so
the caller adds what belongs to the post (its terms) in that transaction, and callers seeding the same post one after
the other, or at once, leave one post.

### Import writes

`PostImports` makes the writes WordPress's importer makes below `wp_insert_post`. Each needs the `import` capability on
the current site; a write also needs a post of that site, joins the caller's transaction, and takes the site's post
lock and the post's row lock. None changes the modification date, fires a save event or makes a revision. Meta, parent
and text writes move the version, so an editor's save based on an older read is refused.

- `addMeta(post, entries, skipIdentical)`: `add_post_meta` for each entry in order, protected keys and duplicates
  included; an empty or `"0"` key is skipped. With `skipIdentical`, an entry is skipped when its key held an equal value
  before the call, so a post the importer finds again does not get its rows twice. Returns how many rows were added.
- `replaceMeta(post, key, values)`: the key's values become `values` (none removes the key), any key.
- `stick(post)`: sticky for any type and password, as the importer's `stick_post` does.
- `setParent(post, parent)` and `replaceText(post, content, excerpt)`: the parent and text backfills the importer writes
  with plain SQL. The parent must be a post of the same site, with no loop check; the text is stored as given, with no
  kses. Setting a parent fires `PostParentChanged`, and a text that changes fires `PostTextReplaced` (no save event,
  so no revision).
- `filtered(work)`: runs the work with every save of the calling thread filtered, whatever the caller may save
  unfiltered. This is WordPress's `force_filtered_html_on_import`, which a network turns on for every import: kses on
  title, content and excerpt, custom CSS stripped from blocks (also for a caller with `edit_css`), the `footnotes`
  meta sanitized as for a caller without `unfiltered_html`, and `PostLookups.exists` compares the title filtered the
  same way. A password, any other meta value and the guid are stored as for any caller. The filters end with the
  work, also when it throws. It needs the `import` capability and is a call in code only: no request field, REST
  argument or setting turns it on.
- `saveFilters()`: the filters that apply to the caller's saves now, forced or the caller's own.

A new post's modification date is its post date already (as `wp_insert_post` sets it for a new post with a date), so
there is no write for it.

### Post types and statuses

The built-in types are `post`, `page`, `attachment`, `wp_block`, the four types that store what the site editor
writes: `wp_template`, `wp_template_part`, `wp_global_styles` and `wp_navigation`, and `oembed_cache`, with
WordPress's labels, flags, supports and capabilities (all but `wp_global_styles`'s reading need `edit_theme_options`).
`wp_navigation` is shown in REST at `navigation`, as in WordPress; the other three are not yet (D43). `oembed_cache`
holds the oEmbed answers of embeds rendered without a post (`OEmbedCachePosts`, below); it is not public, has no UI and
is never shown in REST, front queries or searches, as in WordPress. The built-in statuses are WordPress's twelve
(`publish`, `future`, `draft`, `pending`, `private`, `trash`, `auto-draft`, `inherit` and the four `request-*`
statuses). Register a type with `@PostType` on any application class, or from an extension with core's
`PostTypeBuildItem`, which takes every argument; register a status with `PostStatusBuildItem`. Arguments not given take
WordPress's defaults. A key registered twice, the built-in ones included, fails the build.

```java
@PostType(key = "book", publicly = true, capabilityType = "book", mapMetaCap = true)
public class Books {}
```

`PostTypes` and `PostStatuses` answer what is registered. For every registered type that maps meta capabilities, the
module tells the security module its meta capability names, so `edit_book`, `read_book` and `delete_book` map as
`edit_post`, `read_post` and `delete_post` do, and so do the templates' `edit_template`, `read_template` and
`delete_template`.

### Queries

`PostQuery` reads its arguments as `WP_Query` does: types (`any` alone means the searchable types), statuses (`any`
included), authors, parents, ids, slug, exact title, menu order, search, date conditions (`DateCondition` with
`DateBound`s on `DateColumn`s), a week of the year (`week(week, startOfWeek)`: WordPress's `w`, the local post
date's week number as MySQL's `WEEK` counts it under the site's `start_of_week` — mode 1 for 1, mode 0 for 0 and any
value outside 1 to 6, the date n days earlier in mode 0 for 2 to 6 — in any year, computed in Java into one span of
dates per year the posts the query can find are dated in, so both databases give MySQL's numbers), units of the local
post date compared one by one (`units(DateUnits)`: WordPress's `MONTH(post_date) = 5`, `DAYOFMONTH`, `HOUR`, `MINUTE`,
`SECOND` and `YEAR`, whatever the units not given; days are enumerated over the years the posts the query can find
are dated in, times around those posts' dates that have every unit, all as spans of instants in the site's zone; a
draft or another type's post the query cannot return never widens the years; above
`quarkword.posts.query-date-spans` spans, the database computes the local date and compares its units or week number,
D38), ordering
(`OrderKey`, then the id in the first key's direction), paging with the
site's `posts_per_page` option as default (read as PHP's `(int)` reads it, as WordPress does: `12abc` is 12, `abc` 0 and
so 1), and sticky posts first (`stickyFirst`, off by default as in `get_posts`). `noFoundRows` (WordPress's
`no_found_rows`) reads the page without the statement that counts the matches: it reports 0 found and 0 pages, as
`WP_Query` does. `query(query, cache)` runs the query filters first and then asks a caller's `PostPageCache` for the
page of the query as requested and as filtered (WordPress's query cache keys on the query after `pre_get_posts`); the
cache answers a page it keeps or reads it, so a filter that answers differently gets its own page.
It also takes a slug list (`nameIn`, ordered by `OrderKey.NAME_IN`), the columns a search looks in (`searchColumns`),
an exact search (`exactSearch`, whole columns) and term filters (`taxQuery`, whose conditions come from the taxonomy
module's `TermConditionProvider`; a positive clause makes the query an archive without sticky posts first, or, with
`topLevelTermArchive`, a top-level clause that does not exclude, a not-exists clause included and a group never, as
WordPress decides for a query built from a Query block's settings: `TaxQuery.archive()`).
`searchAlso(key)` adds another module's searchable column to the search, answered by the `PostSearchProvider` bean of
that key (the media module's attached file path is one): a post matches a term found in a searched post column or in
that column, and an excluded term in neither. `condition(key, argument)` adds another module's condition, answered by
the `PostConditionProvider` bean of that key (the media module's MIME-type filter is one): conditions hold next to every
other one, in the order given, one that matches nothing empties the query, a key no bean provides is refused with
`IllegalArgumentException` when the query runs, and two beans providing one key stop the application at start.
Without statuses a query shows published posts and, to a logged-in user, the private posts it may read; the system
identity counts as logged out. A query by id or slug is never paged and checks each post it finds as WordPress checks a
single post. `PostPage` holds the posts, the number of matching posts and the number of pages. The Javadoc of
`PostQuery`, `OrderKey`, `DateCondition` and `DateBound` gives the full rules.

`Posts.listed(query)` gives the posts `query` gives for the same query, in the same order and under the same rules,
read without their bodies: one statement selects every column but the content, the excerpt and the meta, and each
snapshot holds an empty content and excerpt and no meta (the sticky posts a page adds are read whole, then emptied
too). It is for lists of every post that show only titles and links, such as the archives block's lists of posts,
whose memory then grows with the list and not with the posts' bodies. Whatever a caller hands such a snapshot to sees
it without its body: the title filters the archives block runs for each post receive it so, and a filter that reads the
content or the meta finds them empty. The interface's default reads whole posts and empties them.

`PostOrders.parse(orderby, order)` reads a text `orderby` and its `order` into `PostOrder`s as `WP_Query` reads them,
and `PostOrders.parse(Map)` reads the array form, each key with its own direction. The front end's main query and the
Query block share it. Exactly `rand` orders at random (`OrderKey.RAND`, the database's random function) and exactly
`none` orders nothing; otherwise the text is URL-decoded once more and split on single spaces, each piece is mapped
(post fields with or without `post_`, `ID`, `menu_order`, `comment_count`, `rand`, a seeded `RAND(n)`, and the list keys
`post__in`, `post_name__in` and `post_parent__in`), and unknown pieces are dropped; when nothing is left the date
orders in `order`'s direction. An array whose keys are all unknown orders nothing. `OrderKey.COMMENT_COUNT` orders
nothing in this version, since every post counts 0 comments, and `OrderKey.PARENT_IN` orders by the position of the
post's parent in the query's parent list (`parentInOrder`, 0 for the top level). The search's relevance is left to
the caller.

### Adjacent posts, archives, titles and the password form

These serve the front end and the dynamic blocks, so every module that prints posts uses one implementation.

- `AdjacentPosts.adjacent` is WordPress's `get_adjacent_post`: the nearest post of the same type before or after a
  post by post date, a post with the same date counting as before when its id is lower. Visitors who are not logged in
  see published posts; logged-in users also see private posts, all of them with the type's `read_private_posts`, else
  their own. Password-protected posts are adjacent, as in WordPress. Excluded terms skip every post that has one, in any
  taxonomy; "in the same term" asks for a post sharing one of the post's terms of the taxonomy that is not excluded. An
  unregistered taxonomy finds nothing. Term facts come from the taxonomy module's `TermConditionProvider`; without that
  module no taxonomy is checked, no post has terms and exclusions exclude nothing.
- `PostArchives` holds the counts behind `wp_get_archives` and `get_calendar`. It counts published posts of one type
  by their local post date. `groups` gives yearly, monthly, weekly or daily groups, newest first or oldest first, with
  an optional limit; weeks are numbered under the site's `start_of_week` as WordPress's archives number them, and a
  weekly group names its oldest post's date, as WordPress does, from which the week's first and last days follow.
  Calendars use `daysWithPosts`, `previousMonthWithPosts` and `nextMonthWithPosts`. The calendar block's guard is
  `hasPublishedPosts`. The database counts the groups (by local day for days and weeks), moving each stored date by
  the zone's offset, which the statement holds for every zone transition between the first and the last post. The
  calendar's days take at most one query per day of the month, so a month of many posts costs no more than one of a
  few.
- `PostTitles.prefixed` adds `get_the_title`'s front-end prefixes: `Protected: ` for a post with a password (neither
  empty nor `0`), else `Private: ` for a private post. The `the_title` filters run on the result.
- `PasswordForms.html` writes `get_the_password_form`'s markup, with the invalid-password notice on request: the
  classic markup, or with `blockTheme` the block-theme markup, whose submit button WordPress wraps in
  `<span class="wp-block-button">` (queuing the `wp-block-button` stylesheet is the caller's).
  `PasswordForms.PROTECTED_EXCERPT` is the excerpt of a protected post. `PostPasswords.required` and the front module's
  `PostPassCookie` decide when the form replaces the content.
- `ContentPages` splits a post's content into its `<!--nextpage-->` pages as `generate_postdata` does (`pages`,
  `count`, and `markers`, the raw marker count of the 404 rule). `ContentPages.shown` is `get_the_content` for one page:
  on the full view the first more tag becomes `<span id="more-{id}"></span>` and `<!--noteaser-->` drops the teaser on
  a one-page post or page 1; otherwise the teaser is followed by the `more-link` link (the tag's own text, trimmed,
  stripped of NUL bytes and tags, or the caller's default) and tag-balanced, and a text that is empty or `0` writes no
  link.
- `LinkBuilder.postPage` is `_wp_link_page`'s address of a content page: the permalink for page 1, the `page` query
  argument on a plain link or for a draft or pending post, `page/<n>` after the static front page's permalink, `<n>`
  after any other, with the structure's trailing slash.

### Events

Events are `SiteEvent`s, fired synchronously inside the transaction that caused them (an observer that throws marks
it for rollback, whatever the exception type) and again to `@ObservesAsync` observers once it has committed:

| Event | WordPress | When |
|---|---|---|
| `PostStatusChanged` | `transition_post_status` | every save, also when the status stays the same (`from` is `new` for a created post) |
| `PostPublished` | `publish_{type}` | every save of a registered type whose resulting status is `publish` |
| `PostScheduled` | `future_{type}` | every save of a registered type whose resulting status is `future` |
| `PostUpdated` | `post_updated` | an update, with the post before and after |
| `PostSaved` | `save_post` | every save |
| `PostCreated` | (none) | a created post, after `PostSaved` |
| `StickyChanged` | `post_stuck`, `post_unstuck` | a change of stickiness, also when trashing or deleting a sticky post |
| `PostTrashed` | `trashed_post` | a post moved to the trash, attachments included |
| `PostRestored` | `untrashed_post` | a post left the trash, with the status recorded when it was trashed |
| `PostDeleting` | `before_delete_post`, `delete_attachment` | before a delete changes anything; observers clean up what they keep about the post |
| `PostDeleted` | `deleted_post`, `deleted_post_{type}` | after the delete, with the post's id and type |
| `AttachmentAdded` | `add_attachment` | an attachment created by `create`, in place of the save events |
| `AttachmentEdited` | `edit_attachment`, `attachment_updated` | an attachment updated by `update`, with the attachment before and after, in place of the save events |
| `PostParentChanged` | (none) | `PostImports.setParent`, with the post and its new parent |
| `PostTextReplaced` | (none) | `PostImports.replaceText` when it changes the content or the excerpt, with the post and its type; the importer's other writes fire nothing |
| `PostMetaChanged` | `added_post_meta`, `updated_post_meta`, `deleted_post_meta` | a meta value added, updated or deleted through `PostMeta`, a featured image set or removed, or one of the module's own keys written (edit locks, page templates, internal keys such as the embed cache's), with the post and the key; not a save |

Saves of attachments by `create` and `update` fire `AttachmentAdded` and `AttachmentEdited` instead of the save events
(`PostStatusChanged`, `PostPublished`, `PostScheduled`, `PostUpdated`, `PostSaved`, `PostCreated`), as WordPress
announces attachments with events of their own. Trashing or restoring an attachment fires only `PostTrashed` or
`PostRestored`, not `AttachmentEdited` (what WordPress fires there has not been recorded); deleting one fires
`PostDeleting` and `PostDeleted`. `publish` fires `PostStatusChanged`, `PostPublished` and `PostSaved` for every type,
attachments included, and never `PostUpdated`.

The taxonomy module observes `PostStatusChanged`, `AttachmentAdded`, `AttachmentEdited` and `PostDeleting` inside the
saving transaction: it gives saved posts and attachments their default terms, keeps term counts, and removes a deleted
post's assignments.

The revisions module observes `PostSaved` (except for a new post) and `PostDeleting` inside the saving transaction: it
saves a revision after every update-like save, and removes a deleted post's revisions one by one.

The front module's permalinks observe the save, trash, restore and delete events, `PostParentChanged`,
`AttachmentAdded` and `AttachmentEdited`: each forgets the parents and slugs read for link paths earlier in the request.

The scheduling module calls `publishIfDue` as the system identity for due posts, which fires the publish events as
`publish` does.

### Filters and replaceable beans

Filters are beans; a higher `@Priority` runs first, the opposite of WordPress. A filter returns a value (changed or
not), never null; one that throws stops the call.

- `PostWriteFilter` (`wp_insert_post_data`): the `PostDraft` just before it is written. A parent or author it changes
  is checked again, and values too long for their column are refused after the filters.
- `PostSlugFilter` (the `wp_unique_post_slug` filter): the unique slug; not called for draft, pending and auto-draft
  posts.
- `TemplateSlugScope`: the per-theme slug check of templates and template parts (the taxonomy module's replaces the
  default, which checks the type alone).
- `PostQueryFilter` (`pre_get_posts`): a query before it runs.
- `MetaKeyProvider` (`register_post_meta`): beans asked once at startup, after every post type is registered, in
  bean-class-name order; a key registered twice for one subtype, both for every type and for a subtype, shown in
  REST as an array without schema `items`, or keeping revisions for a type without `revisions` support fails the
  start. A `MetaSanitizer` runs on every value written through `RegisteredMeta`; a `MetaAuth` decides, with
  `edit_post`, whether a caller may write the key.
- `SanitizeTitle.of(title)` is that `sanitize_title` (save context, `en_US` accent rules) as a plain function, for callers
  that need the same text without a bean (the block renderer's supports, for one).
- `SlugSanitizer` (WordPress's `sanitize_title` in its save context, with the `en_US` accent rules) and
  `ContentSanitizer` (the title, content and excerpt save filters with lib-wp-kses) are replaceable beans.
- `GlobalStylesSaveFilter` (WordPress's `wp_filter_global_styles_post`) runs on the content of every filtered save,
  whatever the post type, before the entity conversion and kses: content that decodes as flagged user global styles
  keeps only what WordPress keeps of it, re-encoded as WordPress encodes it, and content the filter refuses (WordPress's
  `false`) is saved empty. The default bean is absent (`present()` false) and leaves every content unchanged; the
  global styles module supplies the filter.
- `AttachmentThumbnails` answers whether an attachment can be a featured image (an image of size `thumbnail` can be
  made for it), which `FeaturedImages.set` asks. The default bean answers true for every attachment; the media module
  replaces it with one that answers from the file it stores.
- `PostSearchProvider` adds a searchable column of another module to post searches (see [Queries](#queries)): its
  `key()` names it and `term(...)` answers, as a term condition, the posts whose column holds a search term (a part of
  it, or the whole of it for an exact search). Each key is provided by one bean only; two beans providing one key stop
  the application at start.
- `LinkBuilder` is the front-end link SPI (WordPress's link template): `home()` and `siteUrl()` (the `home` and
  `siteurl` options without trailing slash, else the site record's `http` address, with the request's scheme as
  WordPress's `home_url` and `site_url` take it: on an https request both are https; otherwise `home()` keeps its
  stored scheme and `siteUrl()` is http), `admin(path)` (https also when `siteurl` is stored with https), `rest(route)`,
  `post(post)`, `postSample(post)` (the editor's template with `%postname%`/`%pagename%` literal), `term`, `author`,
  `postTypeArchive`, `postFormat`, `date` and `search`. The default bean, `PlainLinkBuilder`, writes the links of an
  empty permalink structure (`home/?p=7`, `home/?page_id=21`, `home/` for the static front page,
  `home/?post_format=aside` for the `post-format-aside` term, `home/?book=dune` for a custom type with a query
  variable and a slug outside the draft, pending, scheduled and auto-draft statuses, else `home/?post_type=book&p=40`,
  `home/?cat=4`, `home/?tag=java`, `home/?taxonomy=genre&term=scifi` for a taxonomy whose query variable this module
  does not know, `home/?author=1`, `home/?m=202511` (a year, month or day of 0 is today's in the site's time, as WordPress fills it), `home/?s=java+21`, `home/index.php?rest_route=/wp/v2/posts`,
  `siteurl/wp-admin/`); the request's scheme is the one after the proxy headers the server trusts, and outside a
  request nothing is made https. The front module replaces it with one that follows the site's permalink structure.
  The guid of a new post comes from it.

### Configuration

| Key | Default | Meaning |
|---|---|---|
| `quarkword.posts.empty-trash-days` | `30` | WordPress's `EMPTY_TRASH_DAYS`. `0` turns the trash off: `trash` deletes at once, and `delete` no longer trashes first. A negative value keeps the trash on here, as WordPress's constant does, while the REST API, which trashes only with a positive value, answers a delete without `force` with 501 before anything is trashed. |
| `quarkword.posts.lock-window` | `150s` | WordPress's `wp_check_post_lock_window`: how long an editor's post lock stays fresh after it was taken or refreshed. |
| `quarkword.posts.preview-lifetime` | `12h` | How long a preview session and a lock release token live, and the span of a preview token: the token changes every half of this duration and stays valid for the half it was issued in and the one after (at least the lifetime, at most twice as long), as WordPress's nonce lifetime does. |
| `quarkword.posts.query-date-spans` | `512` | The most ranges of dates a week or date unit condition of a query is written as (one per year, month or matching post date, each turned into instants in the site's zone); an hour, minute or second unit also reads at most sixteen times as many distinct post dates. Above, the condition compares the local post date the database computes (D38). `0` always does. |
| `quarkword.posts.preview-sessions` | `10` | How many preview sessions a user keeps open on a site: opening one more closes the user's oldest ones there (a value below 1 counts as 1). |

The module also reads the site options WordPress's post code reads: `default_comment_status`, `default_ping_status`,
`posts_per_page`, `permalink_structure`, `show_on_front`, `page_on_front`, `page_for_posts` and
`wp_page_for_privacy_policy`, as well as the site's time zone (from `timezone_string` and `gmt_offset`, see the core
README) and the site's address (`home` and `siteurl`, else the site record), which links and guids are built on.

## Storage

`qw_post` holds every post of every site (ids are unique across the network), with its meta as a JSON object of key
to list of values, and its stickiness as a column. The parent reference is the composite key `(site_id, parent_id)`,
so a post can only have a parent of its own site. `qw_post_lock` holds one row per site, which post writes lock (see
[Locks](#locks)). `qw_post_token` holds the preview sessions and the one-time lock release tokens of every site as
SHA-256 hashes (unique per site), with the release tokens following their post through the composite key
`(site_id, post_id)`; expired rows are deleted, at most 500 at a time, when a session is opened or a release token is
issued, and opening a session closes the user's sessions on the site beyond `quarkword.posts.preview-sessions`. A
token row's user has no foreign key: the sessions of a deleted profile stay until they expire, naming nobody (the
front module's preview page then has an anonymous viewer, and every token check reads the user's rights again). Preview tokens are
computed from the site's `quarkword_preview_secret` option and have no row. The module's migrations are the `V4_*`
band.

### Locks

Every write of a site's posts or post meta takes the site's post lock, after its capability checks, and holds it until
its transaction ends, so post writes of one site apply one after the other. A write to a stored post reads and checks
it without locks, then takes the locks, reads it again under its row lock and checks it again. Locks are taken in this
order: the network, a user's profile, a membership, the site's post lock, post rows, and option rows last. A create,
and an update that gives an author, share-locks the author's profile before the site's post lock, so the profile
cannot be deleted meanwhile. A write inside a `SiteScope` that needs a lock already held by the transaction that
opened the scope, and is waiting for it, is refused at once with `IllegalStateException` instead of waiting forever.

The editor's post lock (`PostLocks`, the `_edit_lock` meta) and the other internal meta keys (`_edit_last`,
`_thumbnail_id`, `_wp_page_template`) are written through the same locks, the site's post lock then the row lock, by
the runtime's `ProtectedMeta`, which accepts only those four keys and writes the meta column alone with an update
statement on the locked row that names no version, then reads the row again: the post's version and modification
date stay as they are. `PostLocks.holder` and `current` read without any lock, so a second editor's check never waits
for a save. A lock refresh therefore takes the site's post lock for a moment every heartbeat (see
[Decisions](#decisions) for why that is kept).

## Limits

- Slugs are at most 200 bytes, type, status, comment status and ping status names at most 20 characters, passwords
  255 characters and guids 255 characters (a longer generated guid is cut, a longer given one refused). A search
  string longer than 1,600 bytes is ignored, as WordPress ignores it.
- Write a new site's posts only after the transaction that creates the site has committed: the post lock's row checks
  the site's row through its foreign key, so a site scope spawned before then fails on PostgreSQL and waits on MySQL
  until the lock-wait timeout.
- On MySQL, InnoDB stops cascading deletes at 15 levels, so a site whose post hierarchy (a chain of parents) is
  about that deep cannot be deleted in one statement. Delete its deepest posts first.
- Slugs compare exactly, byte for byte. WordPress compares them with its MySQL collation, case-insensitively, which
  can matter only for a slug with capitals that a `PostSlugFilter` or `PostWriteFilter` writes.
- What an attachment inherits from its parent for capability checks is followed through at most 32 parents.
- Date bounds whose fields name no real time (month 13, hour 24, 31 February) split dates where their
  `Y-m-d H:i:s` text sorts, by design; how WordPress's MySQL compares such text was not checked.
- WordPress hooks with no counterpart here: the filters `pre_trash_post`, `pre_untrash_post`,
  `wp_untrash_post_status`, `add_trashed_suffix_to_trashed_posts`, `pre_delete_post` and `pre_delete_attachment`, and
  the actions `delete_post`, `delete_post_{type}` and `after_delete_post`. Only WordPress's default behaviour is
  implemented: a restored post is a draft, and a post saved outside the trash always takes its slug from trashed posts.

## Decisions

- Writes of one site are serialized by the site's post lock, so two concurrent saves of one title get distinct slugs.
  The lock order is network, user profile, membership, site post lock, post rows, then option rows last: the reading
  settings a trash or delete resets are written after the post rows. Capability checks run before any lock, so a
  caller who may not write never makes others wait.
- Dates are kept to the second as one instant: the GMT post date (absent while a draft's date floats) and the
  modification date. Local dates are derived with the site's zone, resolving gaps and overlaps as PHP does.
- A parent must be a post of the same site, enforced by a composite foreign key. Deleting a post hands its parent down
  to its same-type children of a hierarchical type and to its attachments, as WordPress does (a deleted attachment
  hands nothing down), and clears the parent of its other children; only the parent changes, not their version or
  modification date.
- Every save sanitizes every text field again with the caller's settings, as WordPress does.
- Stickiness is a column outside the optimistic version, so sticking never makes another caller's update stale.
- A failed write changes nothing: every write runs in one transaction, which a failure after the first write marks
  for rollback.
- Queries break ties by id, so equal values come back in a stable order.
- The editor's lock writes (taking, refreshing, taking over and releasing, which the REST layer's lock routes call on
  every heartbeat) take the site's post lock and then the row lock, like every other post write, and change neither
  the post's version nor its modification date; `PostLocks.holder` reads without any lock. That costs the site's
  post lock for a moment every heartbeat, which nothing has shown to matter. If contention between lock refreshes and
  saves is ever measured, the first thing to try is the row-only variant: `PostRepository.lockPost` alone for the
  lock writes, which is safe because a lock write changes no slug and no other row, and creates no lock-order cycle
  with writers taking the site's lock and then the row.

## Differences from WordPress

| Label | Difference |
|---|---|
| D1 | Capabilities are checked as WordPress's REST API checks them (wp-admin's `delete_post` for restoring from the trash); WordPress's `wp_insert_post` and friends check nothing. Changing a post's type, which REST cannot do, also needs the new type's `create_posts`, with its publish and edit-others rules applied to the status and author the post will have. |
| D2 | A parent must be a post of the same site, and deleting a post clears the parent of children it does not hand its parent down to; WordPress accepts any id and leaves those children pointing at the deleted post. The type `revision` is refused with `invalid_post_type` (revisions live in the revisions module's own table, which cascades a post's delete), where WordPress deletes a post's revision rows with it. |
| D3 | A post date is stored once: given both, the GMT date wins and the local date is derived from it; given only a local date, it is converted with the site's zone when saved. WordPress stores both texts as given. A consequence: updating a published post with only a later local date recomputes its GMT date and can make it `future`, where WordPress keeps the old GMT date and the post stays published. A second consequence: after the site's time zone changes, local dates are shown in the new zone, where WordPress keeps the local text it wrote under the old one. |
| D4 | A floating draft given only a local date with `editDate` stays floating; its local date shows its modification time. WordPress stores that local date with a zero GMT date. |
| D5 | A new post whose date floats (a draft, pending or auto-draft without a GMT date) has a real GMT modification date (its save time, or the local date it was given, in GMT); WordPress copies the zero GMT post date into the GMT modification date until the post is next updated. |
| D6 | Dates are typed (`LocalDateTime`/`Instant`), so a time such as `24:00:00`, `25:00:00` or a minute of 60 cannot be given, and years outside 1000–9999 are refused with `invalid_date`; WordPress checks only the calendar part and stores any text MySQL accepts. |
| D7 | Search, the exact-title condition and ordering by title ignore case and not accents, on both databases, and ordering by title, name or type follows code points on both (PostgreSQL compares those under `ucs_basic`, MySQL's columns are `utf8mb4_bin`); WordPress follows the database collation (on MySQL's defaults it ignores accents too). On PostgreSQL, case is ignored through `lower()`, which follows the database's locale: under the `C` locale only ASCII capitals are lowered. |
| D8 | `stick` makes only a post of type `post` without a password sticky; `PostImports.stick` (which needs the `import` capability) makes any post sticky, pages and password-protected posts included, as WordPress's importer does, and `unstick` unsticks any sticky post whatever its type. `stickyPosts` lists ids in id order. WordPress's `stick_post` accepts any id and keeps insertion order, so whatever follows that order follows id order here: a Query block with `sticky` `only` lists its posts by `post__in` in id order (for an `orderBy` of `post__in`, or `post__in` among other keys). |
| D9 | A post type or status registered twice fails the build; WordPress replaces the earlier registration. Status names longer than 20 characters are refused when registered, as type keys are; WordPress fails only when a post is saved with one. |
| D10 | The built-in types are `post`, `page`, `attachment`, `wp_block`, `wp_template`, `wp_template_part`, `wp_global_styles`, `wp_navigation` and `oembed_cache`; WordPress's other built-in types come with the modules that use them. |
| D11 | The guid is the permalink at insert time as WordPress writes it; it follows the link builder installed (plain without the front module), so without the front module a post published under a pretty permalink structure still gets the plain `home/?p=<id>` form. |
| D12 | Post ids are unique across the network; WordPress numbers posts per site. |
| D13 | No pingback or enclosure markers (`_pingme`, `_encloseme`) are written, and nothing about comments happens yet (deleting a post deletes no comments). |
| D14 | `post_content_filtered`, `to_ping`, `pinged`, `post_mime_type`, `page_template`, `tax_input` (the taxonomy module assigns terms after the save) and `meta_input` are not stored; without the global styles module (`quarkword-global-styles`), which supplies the global styles filter, user global styles are not filtered on save beyond kses. |
| D15 | `PostMeta` checks `edit_post` for meta writes, as WordPress's REST API maps the post meta capabilities; protected keys (leading `_`) are written only by the system identity through `PostMeta`, and through `RegisteredMeta` only when the key's auth allows the caller (WordPress's `auth_post_meta_{key}` filter, which `RegisteredMeta` applies together with `edit_post`); meta values are JSON values, so numbers and booleans keep their types. The meta capability names themselves (`edit_post_meta`, `add_post_meta`, `delete_post_meta`) are not mapped for direct checks. |
| D16 | The trash purge, the auto-draft purge and scheduled publishing are the scheduling module's jobs (`quarkword-scheduling`: a poll every `quarkword.scheduling.interval`, housekeeping every `quarkword.scheduling.housekeeping-interval`, both gated per site by its `scheduling` feature); without that module nothing publishes a due post (`publishIfDue` and `publish` do it when called) and nothing empties the trash after `empty-trash-days`. WordPress runs the three from its page-load cron. |
| D17 | Queries leave out calendar arguments other than date conditions, meta and taxonomy queries; ties are broken by id (WordPress leaves them in database order); when every ordering key is skipped when the query runs (a list key without its list, such as `post_parent__in` without parents) the query orders newest first (WordPress orders nothing when such keys come as a list; an array of only unknown keys orders nothing on both, see `PostOrders`); statuses other than `publish` need `edit_posts`, and such a query by a caller other than the system identity leaves out the posts the caller may not read, with `found` counting only what it returns (`WP_Query` returns and counts them; the REST API drops them item by item but still counts them in `X-WP-Total`); without statuses the system identity counts as logged out. |
| D18 | Post writes of one site are serialized; WordPress lets concurrent saves race (two saves of one title can get the same slug). |
| D19 | An operation on a missing post, or a post of another site, throws `invalid_post` (as the REST API answers): `trash`, `untrash`, `delete`, `publish`, `publishIfDue`, `stick`, `unstick`, `ancestors`, `uri` and the `PostMeta` calls. WordPress's functions return null (`wp_trash_post`, `wp_untrash_post`, `wp_delete_post`), false (`get_page_uri`) or an empty list (`get_post_ancestors`), do nothing (`wp_publish_post`, `check_and_publish_future_post`, `unstick_post`) or add the id to the sticky list (`stick_post`); its meta functions read and write meta rows for the missing id. `find` returns empty. |
| D20 | Save-time sanitizing inherits the kses and blocks libraries' differences: block attributes that lib-wp-blocks re-serializes differently (its D10–D13, reaching kses through lib-wp-kses #7) and a block attribute holding `<` (lib-wp-kses #11). Tier A's save parity labels those inputs with the library differences. |
| D21 | (no longer a difference: protected meta keys are judged byte by byte as WordPress's `is_protected_meta` judges them, so `é_x` and a zero-width space before `_secret` are not protected, and a Hebrew letter before `_x` does not hide the underscore) |
| D22 | Post meta values are matched exactly (stored JSON values) when updating or deleting by value; WordPress compares text with the database collation, case-insensitively on its default MySQL collation. `PostMeta` has no `prev_value` on update, and an empty key does not read every key (`all` does). |
| D23 | An author of `0` (no author) is accepted from a caller holding the type's `edit_others_posts`; WordPress's REST layer refuses it as an invalid author. |
| D24 | When breaking a parent loop re-parents another post and that change is refused (possible only with a loop made outside QuarkWord), the whole save fails and changes nothing; WordPress ignores the refused change and saves the post. |
| D25 | A trash that fails or is refused changes nothing; WordPress, which has no transaction, keeps the trash meta, the unstick and the reset reading settings it wrote before the failure. |
| D26 | Without the media module, deleting an attachment leaves other posts' `_thumbnail_id`; with it they are removed. A sticky attachment (possible only after a type change) is unstuck with a `StickyChanged` event, which WordPress's attachment path does not send. |
| D27 | A single-post query whose post the caller may not see reports `found` 0; WordPress counts it (1) and returns no post. |
| D28 | In a list query that names statuses, an attachment whose parent is trashed is judged against the parent's `trash` status; WordPress's REST layer judges it by the status the parent had before it was trashed, so an author may miss other users' attachments under a trashed published post. |
| D29 | Ordering by relevance a search made only of excluded terms orders by date; WordPress builds an invalid SQL statement for it. |
| D30 | `PostDeleting` observers run before the delete resets the reading settings, the privacy policy page setting and the stickiness, and those options change after the row is gone (option rows come last in the lock order); in WordPress, `before_delete_post` observers registered after its own defaults run after those resets. |
| D31 | The fields of a date bound are typed: a year outside 0–9999 or another field outside 0–99 is refused with `IllegalArgumentException`; WordPress accepts such values (it makes a negative one positive). |
| D32 | `PostQueryFilter`s (`pre_get_posts`) do not run on the fetch of the sticky posts that `stickyFirst` adds; WordPress runs them on that inner query. |
| D33 | `stickyFirst` stays on for a query with only paging arguments while the site shows a static front page; WordPress answers that query with the static front page itself (and so with no sticky posts). `types` has no one-element list form: one type with an archive always counts as that type's archive (no sticky posts first), as WordPress's `post_type => 'book'` does, where `post_type => ['book']` keeps them. |
| D34 | The system identity holds every capability but `unfiltered_html`, the type's publish capability included, so a pending post it saves keeps its typed slug; WordPress's user 0 can publish nothing, so its pending posts lose the typed slug. |
| D35 | With the media module, only attachments of an image type can be featured images; any other attachment removes the featured image, as WordPress does. Without it, any attachment counts as an image. `PostLocks.release` answers `false` when the stored value no longer equals the expected one, where WordPress's `wp-remove-post-lock` answers `1`; and the release value is `"<now - window + 5>:<user>"` as WordPress writes it, with QuarkWord's window. |
| D36 | Preview links carry a computed token: HMAC-SHA256 over the site, the post, the user and a tick of half `quarkword.posts.preview-lifetime` with a per-site secret (`quarkword_preview_secret`), valid for the current and the previous tick and only for the user it was issued to, who must hold `edit_post` now. WordPress's `preview_nonce` (10 hexadecimal characters) is derived from the action `post_preview_{id}`, the user id, the user's login session token and a tick of half the nonce life (one day by default), and is likewise valid for the current and the previous tick, 12 to 24 hours; QuarkWord's token has no session token in its message, so logging out does not revoke a token by itself (the preview session's user still has to be the token's user and hold `edit_post` now), while deleting the option revokes every link of the site at once, which WordPress has no counterpart for. |
| D37 | The viewer of the front module's preview pages comes from a QuarkWord preview session (`PreviewSessions`, a random token stored as a hash and bound to the site) rather than WordPress's login cookie, and the editor's unlock nonce is a one-time `LockReleaseTokens` token bound to the post, the user and the lock value, consumed on first use whatever the outcome; WordPress's unlock nonce (`update-post_{id}`) is an ordinary nonce, reusable any number of times within its 12 to 24 hours and not bound to a lock value (the release itself compares the stored lock with the value sent). |
| D38 | A week or date unit condition that would need more than `quarkword.posts.query-date-spans` ranges of dates compares the local post date the database computes, as WordPress compares `post_date`: PostgreSQL's `timezone` with the site's zone; MySQL's `CONVERT_TZ`, which needs MySQL's time-zone tables for a named zone (without them, the zone's standard offset applies, so the summer hour is off) and converts only dates from 1970 to 3000 (outside them, the zone's standard offset of 1970 or 3001 applies). Within the limit, the ranges are computed in Java and give the same rows on both databases. |
| D39 | A kept id (`importId`, WordPress's `import_id`) is kept only when no post of the network has it, since post ids are unique across sites; WordPress checks its site's own table. Ids above `quarkword.posts.max-kept-id` (2147483647 by default) are never kept, where WordPress keeps any free id: the identity is shared by the network, so keeping an id moves every later post of every site above it, and one imported item with a huge id would push all new ids past 2^53, which JavaScript clients (the admin among them) no longer read exactly. Keeping an id needs the `import` capability; `wp_insert_post` checks nothing. |
| D40 | `PostLookups.exists` (`post_exists`) compares the title as given, so a title with a backslash is found; WordPress strips the backslash from the title it compares and never finds such a post, so its importer inserts it again on every run. The title comparison ignores case but not accents or other collation equivalences (`ß` and `ss`, full-width letters), and the type is compared exactly; WordPress's default MySQL collation ignores all of these. |
| D41 | Of several posts `PostLookups.exists` matches, the lowest id is returned. WordPress's query has no order: it returns the first row of MySQL's plan, often by status, then date, then id, so which post it names can change with the table's size and statistics. |
| D42 | `PostImports` writes need the `import` capability; WordPress's `add_post_meta`, `stick_post` and its importer's SQL backfills check nothing. With `skipIdentical`, `addMeta` leaves out a row whose key already holds an equal value, so importing a file again into a post it finds does not double the post's meta; WordPress's importer adds every row again. |
| D43 | `wp_template`, `wp_template_part` and `wp_global_styles` are registered with `show_in_rest` off until QuarkWord serves their routes: `/wp/v2/types` does not list them and there is no `/wp/v2/templates`, `/wp/v2/template-parts` or `/wp/v2/global-styles`, which WordPress serves. (`wp_navigation`, once in this row, is shown in REST at `/wp/v2/navigation`, as in WordPress.) |
| D44 | Adjacent posts compare the stored GMT dates, so two posts dated within the hour a daylight-saving change repeats can be ordered differently from WordPress, which compares local date texts. Archive and calendar counts group by the local date the site's current zone gives (see D3), with the zone's offsets written into the statement, so MySQL needs no time-zone tables. A limit of 0 lists no group, as WordPress lists none, but without WordPress's database error. |
| D45 | A seeded random order (`orderby` holding `RAND(n)`) is random in QuarkWord: the same seed gives a different order on each query, where WordPress's MySQL `RAND(n)` gives the same order every time. A seed would need a per-database form (PostgreSQL seeds its generator per session, not per expression), and a repeatable random order serves no reader. |
| D46 | (no longer a difference: reserved and never used) |
| D47 | A new template or template part whose caller names its theme (`PostChanges.templateTheme`; the importer names the theme of the item's `wp_theme` term) is made unique among that theme's templates. WordPress's insert checks it against the active theme, since the new post has no term yet: a part imported for another theme is renamed when the active theme has one of that name (`header` becomes `header-2`, which no `header` block then finds), and one whose name its own theme already holds keeps it until the next save renames it. |
| D48 | (no longer a difference: reserved and never used) |

The parity tests (`-Pwp-parity`) compare slugs, slug truncation, keys, post type and status registration, local and
GMT date conversions, the save filters of titles, content and excerpts, and the search tokenizer with WordPress
7.1.3's functions (Tier A, `testing/wp-oracle`), and run post scenarios against a full WordPress 7.1.3 multisite in a
MySQL container (Tier B, `testing/wp-scenario`). Their skip lists name the items above.
