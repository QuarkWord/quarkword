# QuarkWord Taxonomy

WordPress taxonomies for QuarkWord: categories, tags and custom taxonomies, terms saved with WordPress's rules
(sanitizing, duplicate names, unique slugs, hierarchy), terms assigned to posts with their counts, every site's
default category, and term queries. It requires the posts module and works on a single site and in a network.

## Installation

```xml
<dependency>
  <groupId>org.quarkword</groupId>
  <artifactId>quarkword-taxonomy</artifactId>
</dependency>
```

The extension brings `quarkword-posts` (and through it persistence, security, lib-wp-kses and lib-wp-blocks). Public
API lives in `org.quarkword.taxonomy`; `org.quarkword.taxonomy.runtime` is implementation and may change.

## Using it

Inject `Terms`. It works on the site the request is bound to; another site is reached through the persistence module's
`SiteScope`, whose work runs without the caller's identity.

```java
TermSnapshot news = terms.create("category", TermChanges.builder().name("News").build());
terms.setPostTerms(post.id(), "post_tag", List.of(TermRef.name("launch"), TermRef.id(tagId)), false);
List<TermSnapshot> popular = terms.query(TermQuery.builder().taxonomies("post_tag").orderBy(TermOrder.COUNT).order("DESC").number(10).build());
```

- `Terms`: `create`, `update`, `delete`, `setPostTerms`, `removePostTerms`, `postTerms` (of one post, or of many at
  once), `publicPostTerms`, `templateTerms`, `find` (with or without a taxonomy), `findForBinding`, `findBy` (`TermField.ID`, `SLUG`, `NAME`), `exists`,
  `ancestors`, `children`, `query` and `count`.
- `TermMeta`: `all`, `get`, `add` (with `unique`) and `delete`, WordPress's term meta functions (see
  [Term meta](#term-meta)).
- `TermImports` and `TermCounting`: the writes an importer makes below the service (see
  [Imports](#imports)).
- `TermChanges` holds the fields of a write; a field not given takes WordPress's default on `create` and keeps the
  stored value on `update` (an empty slug given on `update` is generated again from the name). `parent` 0 is none.
- With `expectedVersion`, an update of a term that changed since that version throws
  `jakarta.persistence.OptimisticLockException`. A term's count is outside its version: posts published by others
  never make an update stale.
- Invalid input throws `TermException` (an `IllegalArgumentException`) whose `code()` is WordPress's error code:
  `invalid_taxonomy`, `invalid_term`, `empty_term_name`, `invalid_term_name`, `term_exists` (`existing()` names the
  term), `duplicate_term_slug`, `missing_parent`, `rest_taxonomy_not_hierarchical`, `db_insert_error` or
  `db_update_error`. Assigning to a missing post throws the posts module's `PostException` `invalid_post`. `delete`
  returns the term as it was, and empty, without any check, when the taxonomy is unknown or the term is missing.
- A refused capability check throws Quarkus's `UnauthorizedException` when nobody is authenticated and
  `ForbiddenException` otherwise.
- **Transactions.** A capability refusal, an input refusal raised before the first write and a stale version leave the
  caller's transaction usable. Once a call has written, any failure marks the transaction for rollback, so a failed
  call changes nothing. A refused lock (the posts module's site lock, see its README) also marks it.

### Capabilities

Checks follow WordPress's REST API:

| Call | Needs |
|---|---|
| `create` | a hierarchical taxonomy's `edit_terms`; a flat taxonomy's `assign_terms` (so contributors create tags) |
| `update` | `edit_term` on the term |
| `delete` | `delete_term` on the term; nobody holds it for the taxonomy's default term (the default category, or a custom default term), the system identity included |
| `setPostTerms`, `removePostTerms` | `edit_post` on the post, `assign_term` on every existing term named, and the create capability for a name that creates a term |
| `PostFormats.of`, `PostFormats.exists` | nothing: `of` is for a caller that has read the post first (the REST layer's read checks come before its `format` field), and `exists` names a format only, which every site may have |
| `TermMeta.add`, `TermMeta.delete` | `edit_term` on the term; a protected key (see [Term meta](#term-meta)) only for the system identity |
| `TermMeta.all`, `TermMeta.get` | as reads of the term's taxonomy (next row) |
| `TermImports`, `TermCounting` | `import` on the site |
| reads and queries | nothing for a taxonomy that is publicly queryable or shown in REST (WordPress's REST routes serve its terms to anyone, logged out included); otherwise the taxonomy's `assign_terms`; `postTerms` of one post, and `query` and `count` with `posts`, also need each post to exist on the site (`invalid_post`) and be readable; `postTerms` of many posts leaves out each post that is not |

The meta capabilities `edit_term`, `delete_term` and `assign_term` map as WordPress maps them (security module); this
module describes stored terms to it (`TermCapabilityFacts`).

`TermPermissions` asks the REST API's questions without calling a service; its checks read the database, answer false
instead of throwing, refuse a taxonomy that is not registered, and exist for the current identity and with an
explicit `SecurityIdentity`: `canCreate(taxonomy)` (a hierarchical taxonomy's `edit_terms`, a flat one's
`assign_terms`), `canEdit(term)` (`edit_term`, false for a missing term), `canDelete(term)` (`delete_term`, never for
the taxonomy's default term), `canEditTerms(taxonomy)`, `canAssign(taxonomy)`, and `postTermsAccess(post, taxonomy)`,
whether the post's terms in the taxonomy may be listed: `MISSING_POST` for no such post on the site, `DENIED` when the
post's type does not use the taxonomy or the post is neither publicly viewable (a viewable type and a viewable
status) nor readable (`read_post`), else `ALLOWED`.

### Saving

- **Names** go through WordPress's save filters for every caller alike: `sanitize_text_field`, kses with the tag set of
  term names, then `&`, `<` and `>` as entities (so "Rock & Roll" is stored as `Rock &amp; Roll`). A blank name is
  `empty_term_name`; a name the filters empty is `invalid_term_name` on create and `empty_term_name` on update.
  Descriptions go through kses with the tag set of term descriptions. A backslash is kept (QuarkWord takes plain
  text, as a correctly slashed WordPress call).
- **Duplicate names.** On create, a name equal to a term's with the same parent, ignoring the case of A to Z only
  (accents and other letters count), is refused with `term_exists`, unless a slug that neither that term nor any other
  term of the taxonomy holds is given; in a hierarchical taxonomy the duplicate must also be a sibling with that exact
  name or with the slug. Updates check no names.
- **Slugs** go through the posts module's `SlugSanitizer` (WordPress's `sanitize_title`), the given one or else the
  name's. A slug needs a suffix only when a term of the same taxonomy holds it; then a hierarchical term takes its
  parent's slug, its grandparent's and so on while the result exists anywhere on the site as a slug or a name, and then
  `-2`, `-3`, … against the slugs of every taxonomy of the site. On update, a slug another term of the taxonomy holds
  is `duplicate_term_slug` unless it was generated or the parent changes. A name without sluggable characters gets the
  term's id as slug.
- **Parents** are given only in hierarchical taxonomies (`rest_taxonomy_not_hierarchical`) and must be terms of the
  same taxonomy and site (`missing_parent`). A parent that would make a term its own ancestor is dropped silently, as
  WordPress drops it; a loop further up is cut by leaving its terms without parent.
- **Deleting** a term moves its children of the same taxonomy to its parent, gives a post whose only term of the
  taxonomy it was the taxonomy's default term (other posts just lose it), then removes it.
- `TermWriteFilter`s see the sanitized term whose slug was made unique; what they return is checked again.

### Save-time filters

Every path that writes a term's name or description goes through `TermWrites` and the filters above
(`pre_term_name`, `pre_term_description`), for every caller alike:

| Path | Through |
|---|---|
| `Terms.create` and `Terms.update` (the REST term routes, the Java API) | `TermWrites` |
| terms created by name while a post's terms are set | `TermWrites.insert` |
| WXR import term definitions and an item's terms by name | `Terms.create` (the import-wxr module) |

### Posts and counts

- A post of a type registered for `category` saved with a status other than `auto-draft` and no category gets the
  site's default category (the `default_category` option), whoever saves it; a taxonomy with a default term gives it
  to posts of its types saved by a caller who may assign its terms. This happens inside the post's save, before
  application observers run, and also when `Posts.publish` publishes a post. A caller that assigns terms after the save
  (as WordPress's REST API does) can leave a post without category until its next save. Attachments, which the posts
  module announces as added or edited rather than saved, get them the same way when they are created or updated (see
  D21).
- Counts are stored: the number of published posts of the taxonomy's types in the term, plus, when attachments are
  among its types, attachments that are published or inherit from a published parent; a taxonomy attached to a type
  that is not a registered post type counts every assignment. They are recomputed when assignments change, when a
  post's status moves into or out of `publish`, and when a post is deleted. An attachment whose parent changes status
  is not recounted (as in WordPress).
- Every site has Uncategorized: sites that exist when the module is installed get it from its migration, new sites
  when the multisite module creates them. Default terms of custom taxonomies are ensured at every startup for every
  site, archived and deleted ones included (one transaction per site, each under that site's post lock, so startup
  time grows with the number of sites), and when a site is created. A default term whose insert is refused (a name the save
  filters empty, a value too long, a `TermWriteFilter`'s refusal) is logged as a warning and its option stays unset;
  startup and the site's creation go on, as WordPress ignores the failure.
- Deleting a post removes its assignments and recomputes their counts without announcing it (D22).
- While `TermCounting.deferred` runs, none of these recounts happens on its thread (see [Imports](#imports)).

### Taxonomies

The built-in taxonomies are `category` (hierarchical) and `post_tag`, both on `post`, `post_format` (see
[Post formats](#post-formats)), `wp_theme` and `wp_template_part_area` (the theme of a `wp_template`,
`wp_template_part` or `wp_global_styles` post, and a template part's area: flat, not public, without admin screens,
query variable or rewrite rules, outside REST, managed with `manage_categories` and assigned with `edit_posts`,
labelled "Themes"/"Theme" and "Template Part Areas"/"Template Part Area"; they store what an import brings until the
block-theme modules use them) and `wp_pattern_category` (the categories of synced patterns, on `wp_block` only: flat,
not public, shown in REST without a REST base of its own and in the admin column, not in menus or the tag cloud,
managed with `manage_categories` and assigned with `edit_posts`, labelled "Pattern Categories"/"Pattern Category"),
registered in that order as WordPress registers its own before any plugin's, with WordPress's arguments. The REST API
module serves `wp_pattern_category`'s terms at `/wp/v2/wp_pattern_category` and filters `/wp/v2/blocks` by them.
Register a taxonomy with `@Taxonomy` on any application class, or from an extension with core's `TaxonomyBuildItem`,
which takes every argument; arguments not given take WordPress's defaults (a taxonomy is public). A key registered
twice, the built-in ones included, fails the build. `Taxonomies` answers what is registered and which taxonomies a post
type has.

```java
@Taxonomy(key = "genre", objectTypes = "book", hierarchical = true, defaultTerm = "General")
public class Genres {}
```

### Queries

`TermQuery` reads its arguments as `WP_Term_Query` does, with the API's defaults: name order ascending, empty terms
hidden (an empty term with a counted descendant stays in a hierarchical query), hierarchical. It takes `include`,
`exclude`, `excludeTree`, `slugs`, `names`, `search` (name or slug), `nameLike`, `descriptionLike`, `parent`,
`childOf`, `childless`, `posts`, `all`, `padCounts`, `number` and `offset` (with WordPress's handling around hierarchy
and parents) and the orders of `TermOrder`; the Javadoc of `TermQuery`, `TermOrder` and `Terms.query` gives the rules.
Only "ASC" in any case is ascending; ties are broken by id. Names compare ignoring case and order by code point. A
query without taxonomies walks no hierarchy, as in WordPress: a positive `parent` or `childOf` finds nothing, and
`childless` and `padCounts` change nothing. Padded counts are computed for every result term with each queried
hierarchical taxonomy's post types in turn, as WordPress computes them. The hierarchy steps (`childOf`'s descendants,
hiding empty terms in a hierarchical query, padded counts) are loops with their own stacks and visit marks, not
recursion: a hierarchy of any depth needs no thread stack, a stored loop ends them, and their memory grows with the
terms and posts they meet. Hiding and `childOf` take time linear in the terms; a padded count walks each post up from
its terms to the first term it has already counted, so its time grows with the posts times the depth, as WordPress's.
`count` is `wp_count_terms`: it hides empty terms only when `hideEmpty` is turned on.

`postTerms` with a collection of posts reads their terms together, as WordPress fills its term cache for a whole query
before a loop shows it: a thousand posts cost one statement for the posts (only what the read check needs: id, type,
status, author and parent; a trashed post is read whole for its status before trashing) and one for their terms. Each post the caller
may read maps to its terms in `postTerms`' order (an empty list when it has none); a post it may not read, a missing
post and another site's post are left out rather than refused, so one hidden post never fails a list.

`publicPostTerms` reads a post's terms as WordPress's `get_post_class` reads them for the post classes of a list: the
post must be readable, and any public taxonomy is read, whether or not it is publicly queryable or shown in REST (a
public taxonomy's term slugs are printed in every list WordPress shows); a taxonomy that is not public gives none.

`templateTerms` reads a template part's `wp_theme` and `wp_template_part_area` terms as WordPress's `get_the_terms`
reads them when the template-part block renders the part: the post must be readable (a visitor reads a published
part), and nothing more is asked, where `postTerms` asks the taxonomy's `assign_terms` for these two storage
taxonomies, which are neither publicly queryable nor shown in REST. It reads only these two taxonomies
(`invalid_taxonomy` for any other), and only the current site's posts (`invalid_post` for another site's). A part's
theme and area are printed by WordPress in every page that shows the part, so reading them leaks nothing a visitor of
that page does not see.

`ThemeTermPosts` reads the posts a theme owns through its `wp_theme` term, on the current site, whoever asks: no
capability is checked and only ids, slugs, names and dates come back, as WordPress's template loader reads them.
`newestPublished` gives the newest published post of a type (the global styles of a theme), the lower id among equal
dates, as WordPress's query answers on MariaDB. `templates(type, themes, slugs, limit)` is the database half of
WordPress's `get_block_templates` for a list of slugs: the published posts of the type under one of the theme names
(the stylesheet and the slug it declares itself compatible with, in one query), whose stored slug is one of the
asked slugs once each is sanitized as a `post_name__in` query sanitizes it (`HEADER` asks for `header`, `page-日本`
for `page-%e6%97%a5%e6%9c%ac`). The newest come first, the lower id first among equal dates, and at most `limit`
rows come back. The caller passes the limit: WordPress uses the number of distinct asked slugs, counted before
sanitising (`HEADER` and `header` count 2), so three newer `single` rows hide an older `single-post-hello-world`.
`templates(type, themes)` lists every published post of the type under the names, with no limit. Drafts, private,
pending, scheduled and trashed rows never count, whoever asks.

Theme names and stored slugs are compared exactly on both databases: the database narrows the rows and each name and
slug is compared again in Java, so MySQL's binary collation, which ignores trailing spaces, never widens a match, and
the row limit counts only exact matches. WordPress compares under its MySQL collation, which ignores case and
accents, so a term named `QWHybrid` or `qwhýbrid`, or a stored slug `SINGLE`, `síngle` or `single `, finds the
template of `qwhybrid`'s `single` there and nothing here (a longer name such as `qwhybridé` finds nothing in either).
This is an open gap of the collation, not a chosen difference.

`templateRows(type, statuses, themes, slug)` and `templateRow(post)` read stored templates whole for the block
templates the REST routes show (the routes check their own capabilities first): the rows of a type in the asked
statuses under one of the theme names (exactly, as above), optionally of one stored slug, the newest first and the
lower id first among equal dates; or one post by id, of any type and status. Each comes with all its `wp_theme` and
`wp_template_part_area` term names in the order WordPress's term table gives them: MariaDB's
`utf8mb4_unicode_520_ci`, computed in Java whatever the database collates by (case ignored, `_` before `-` before
digits before letters, character by character, so `a10` before `a9`; a character past ASCII after every ASCII
character, by code point). WordPress builds a template with the first of its theme names: a row under `qwrest` and
`aaa-theme` is `aaa-theme//index`.

`ThemeTemplateSlugScope` is the posts module's `TemplateSlugScope`: the per-theme slug check of templates and template
parts. A slug is taken when another post of the type has exactly that slug under a `wp_theme` term named exactly as
the theme, and is published, or private and readable by the caller (with the type's `read_private_posts`, else the
caller's own), as WordPress's query sees them; drafts, pending, scheduled and trashed posts never count. On update the
theme is the post's first `wp_theme` term in name order, else the active stylesheet. Rows stored under the active
theme's `compatibleWith` slug are not part of the check, as WordPress has no such slug: a `header` there and one under
the stylesheet can both exist, and the newest wins when the part is resolved. A write looks up under share locks,
behind the site's post lock, so two writers of one theme's `header` get `header` and `header-2`, and the writers of
two themes both keep `header`. Names are compared exactly here too: a part under a term `QWHybrid` holds no name of
`qwhybrid`'s, where WordPress's collation makes it `header-2`, and the first term is taken in code point order, where
WordPress orders names by its collation. Both are open gaps of the collation. On an admin screen (which includes its
importer) WordPress's check also counts draft, pending and scheduled posts, so a scheduled `header` and a draft
`footer` give `header-2` and `footer-2` there, and `header` and `footer` from REST or the front; QuarkWord has no
admin screen, and its import follows the front's rule: an open gap.

`findForBinding` reads a term as WordPress's `core/term-data` block bindings source reads it (the core blocks module
is its only user): anyone reads a term of a publicly queryable taxonomy, and a caller who holds `read` on the site,
that is any member, a subscriber included, reads a term of any other registered taxonomy, where `find` asks a
taxonomy that is neither publicly queryable nor shown in REST for its `assign_terms`. It refuses nothing: an unknown
taxonomy, a caller without `read` on a taxonomy that is not publicly queryable, an id that names no term of the
taxonomy and another site's term are each empty. The source prints a term's name, slug, description, parent, count
and link, which a logged-in member of the site sees there in WordPress too.

`ancestors` and `children` walk the stored parents without a depth limit, as WordPress does: neither function caps
the walk there, and a cap would cut a deep but valid hierarchy short. Both are loops rather than recursion, so depth
costs no thread stack, and both remember the terms already met in a set, so a chain costs time linear in its length.
A loop in the stored parents ends `ancestors` as it ends WordPress's `get_ancestors`, and ends `children` too, where
WordPress's `get_term_children` runs out of memory (D28). The posts module's ancestor walk for pages follows the same
rules.

### Term meta

`TermMeta` reads and writes the meta of a term, stored on the term's row as `{key: [values]}`, as the posts module's
`PostMeta` stores post meta: each key holds a list of JSON values in order, keys keep their order, values are matched
exactly as the JSON values they are. A key that is empty or "0" is refused with false. Keys the posts module holds
protected, as WordPress's `is_protected_meta` does (an underscore first), are written through `TermMeta` only by the
system identity (D25). A missing term, one of another site and one of a taxonomy that is not registered are
`invalid_term`. Meta writes move the term's version. Term meta is not shown in REST.

Register a key's sanitize callback (WordPress's `register_term_meta` with a `sanitize_callback`) with a CDI bean
implementing `TermMetaKeyProvider`: each `TermMetaKey` names its key, its taxonomy ("" for every taxonomy) and a
`TermMetaSanitizer`, which gets the value and a `TermMetaContext` (term, taxonomy, key, the caller's identity) and
returns the value to store. It runs on every value `TermMeta.add` and `TermImports.addMeta` write; a key registered
for the term's taxonomy wins over one for every taxonomy. WordPress 7.1.3 registers no term meta key of its own.

```java
@ApplicationScoped
public class ColorKeys implements TermMetaKeyProvider {
    public List<TermMetaKey> termMetaKeys() {
        return List.of(new TermMetaKey("color", "genre", (value, context) -> TextNode.valueOf(value.asText().strip())));
    }
}
```

### Imports

`TermImports` and `TermCounting` make the writes WordPress's importer makes below the API. Each needs the `import`
capability on the site; refusals come before any write and leave the caller's transaction usable.

- `TermImports.addMeta(term, entries)` adds each entry in order, duplicates included, protected keys included, as the
  importer adds term meta (it drops no key); empty and "0" keys are skipped; registered keys are sanitized first.
  It returns how many rows it added. `TermImports.addAcceptedMeta(term, entries)` does the same but leaves out an
  entry whose value is refused (by its key's sanitizer, or as a value that cannot be stored) instead of failing, adds
  the others in one write, and returns the entries it left out.
- `TermImports.setParent(term, parent)` gives a term the parent an import met only after it. The parent follows the
  rules of [Saving](#saving) (`missing_parent`, `rest_taxonomy_not_hierarchical`); a parent that is the term or one
  of its descendants is refused with `term_parent_loop` (D26). The change is announced with `TermUpdated`.
- `TermCounting.deferred(work)` runs the work with counting deferred (WordPress's `wp_defer_term_counting`):
  assignments, removals, status changes and post deletes leave the stored counts as they were. The deferral belongs
  to the calling thread, so set it inside `SiteScope`, after the identity is in place; work on another thread counts
  as usual. It ends with the work, and recounts nothing (D27). `TermCounting.recount(site, terms)` then recounts the
  given terms of the current site. `TermCounting.assigned(site, posts)` gives the terms, of any taxonomy, that any
  of the given posts is in, read from the assignments as stored whoever's posts they are: what an import recounts
  for the posts it touched.

```java
scope.call(site, () -> runAs.call(user, () -> counting.deferred(() -> importBatch())));
scope.call(site, () -> runAs.call(user, () -> { counting.recount(site, touched); return null; }));
```

### Post formats

`PostFormats` is WordPress's `get_post_format`/`set_post_format`: a format is a term of the built-in `post_format`
taxonomy whose slug and name are `post-format-{slug}`, created on first use; `standard` is no term at all. `of` answers
the post's format slug and checks nothing (the caller has read the post first), `set` needs `edit_post` on the post only (WordPress assigns formats without the taxonomy's
`assign_terms`) and refuses a slug outside `PostFormats.SLUGS`; `exists` says whether the site has the term.
`post_format` is registered as WordPress registers it (public, flat, no admin screens, outside REST, labelled
`Formats`/`Format`, managed with `manage_categories` and assigned with `edit_posts`). The REST API module reads and
writes a post's `format` field through `PostFormats` (the auto-draft of `POST /quarkword/v1/drafts` gets the site's
`default_post_format`), and its search lists the formats whose term `exists` on the site.

### Post classes

`PostClasses.classes(post, extra, terms, facts)` is WordPress's `get_post_class(extra, post)`, shared by every module
that prints a post's classes (core-blocks' post template, the theme layer): the extra classes escaped, `post-{id}`,
the type, `type-{type}`, `status-{status}`, `format-{format}` for a type with formats, `post-password-required` or
`post-password-protected`, `has-post-thumbnail`, `sticky` (the home page's first page), `hentry`, and a class per
term of each public taxonomy (`tag-{slug}`, `{taxonomy}-{slug}`, the term id for a slug `sanitize_html_class` leaves
empty, numeric or made of dashes). `PostClasses.Facts` carries what depends on the site, the theme and the request
(format support, public taxonomies, the password check, thumbnails, sticky posts, the attachment page);
`PostClasses.namedBy` is WordPress's `is_attachment(post)` on an attachment's page.

### Post term filters

The posts module's `PostQuery.taxQuery` holds the term filters; this module answers them through the posts module's
`TermConditionProvider` SPI (`JpaTermConditions`) with WordPress's tax query semantics: ids are made positive, zeros
dropped and duplicates removed, then resolved within the taxonomy on the site; `IN` matches posts with any resolved
term (none → the clause matches nothing), `AND` posts with every one (any listed id unknown → nothing), `NOT IN` posts
with none (none resolved → no condition); slugs are an `IN` by slug; a not-exists clause matches posts with no term of
the taxonomy. `includeChildren` (on by default for a slugs clause, as WordPress's tax query defaults it, so a
`/category/news/` archive or a hierarchical custom taxonomy's query variable lists the posts of child terms too) on a
hierarchical taxonomy replaces each term by itself and all its descendants, read
level by level (one query per level, never a recursive call, a parent loop ends the walk). Every id list is bound in
chunks of at most 1000 ids, each its own parameter; an expansion that would exceed
`JpaTermConditions.MAX_EXPANDED_IDS` (10 000 ids per clause), and clauses of one query that bind more than
`JpaTermConditions.MAX_QUERY_IDS` ids together (30 000, listed and expanded ids alike, which keeps the statement below
either database's bind limit), are refused with `TermException` code `term_filter_too_large` (D23). Every condition names the site explicitly. The REST API module builds these clauses
from the posts collections' term filters (`<taxonomy base>`, `<taxonomy base>_exclude`, `tax_relation`, `format`)
and answers `term_filter_too_large` with 400 `rest_invalid_param`.

The same SPI gives the posts module's `AdjacentPosts` its term facts: whether a taxonomy is registered, a post's terms
of a taxonomy (none when the taxonomy is not registered for the post's type), and the posts that have none of a list
of term ids in any taxonomy (WordPress's excluded terms, whose ids name terms of any taxonomy; an id no term has
excludes nothing).

### Events

Events are `SiteEvent`s, fired synchronously inside the transaction that caused them and again to `@ObservesAsync`
observers once it has committed:

| Event | WordPress | When |
|---|---|---|
| `TermCreated` | `created_term` | a term was created (not the default category of a new site, which WordPress's installer writes silently) |
| `TermUpdated` | `edited_term` | a term was updated, also a loop member cut by another term's update and a parent an import backfilled |
| `TermDeleted` | `delete_term` | a term was deleted, after its posts and children were handed on |
| `TermsAssigned` | `set_object_terms` | a post's terms of a taxonomy were written: by an assignment, a removal that removed something, a default term given on save, or a term delete (not a post delete, D22); with the term ids before and after |

### Filters and replaceable beans

- `TermMetaKeyProvider` (`register_term_meta`, its `sanitize_callback` only): see [Term meta](#term-meta).
- `TermWriteFilter` (`wp_insert_term_data`, `wp_update_term_data`): the term just before it is written, after the
  duplicate-name check and with its slug made unique. A higher `@Priority` runs first, the opposite of WordPress.
- Slugs use the posts module's replaceable `SlugSanitizer`.

## Storage

`qw_term` holds every term of every site (ids are unique across the network; a term's id is also its term-taxonomy
id), with a unique key on site, taxonomy and slug, and its parent as the composite key `(site_id, parent_id)`.
`qw_term_assignment` holds the assignments (`term_order` for sorted taxonomies). The module's migrations are the `V5_*`
band. Lookups of a term by text are answered from
indexes: the unique `(site_id, taxonomy, slug)`, `(site_id, slug)` for a slug in any taxonomy, `(site_id, taxonomy,
name)` for an exact name, and `(site_id, lower(name), taxonomy)` for a name ignoring case (a functional key part on
MySQL). So finding or creating a term costs the same in a taxonomy of a hundred thousand terms as in an empty one.

### Locks

Term writes take the posts module's per-site lock after their capability checks, so term and post writes of one site
apply one after the other; term rows are locked in ascending id order when counts change. Lock order: the network, a
user's profile, a membership, the site's post lock, post rows, term rows, option rows last.

## Limits

- Names and slugs hold at most 200 characters; longer ones are refused with `db_insert_error` or `db_update_error`.
- A term filter with `includeChildren` expands to at most 10 000 ids per clause, and the clauses of one query bind at
  most 30 000 ids together (`term_filter_too_large` beyond either, D23).
- On MySQL, InnoDB stops cascading deletes at 15 levels, so a site with a chain of term parents (in any hierarchical
  taxonomy) about that deep cannot be deleted in one statement. Delete its deepest terms first.
- WordPress hooks without counterpart include `pre_insert_term`, `pre_delete_term`, `create_term`, `saved_term`,
  `edit_terms`/`edited_terms`, `edit_term_taxonomy`/`edited_term_taxonomy`,
  `edit_term_taxonomies`/`edited_term_taxonomies`, `delete_term_taxonomy`, `wp_update_term_parent`,
  `split_shared_term`, `wp_unique_term_slug` and its bad-slug filter, `added_term_relationship`, `get_terms_args`,
  `terms_clauses`, `get_terms_orderby`, `update_post_term_count_statuses` (only `publish` is counted) and
  `update_count_callback`. The relationship hooks `delete_term_relationships`/`deleted_term_relationships` have
  `TermsAssigned` in their place (D17), except on a post delete, which announces nothing (D22).

## Decisions

- Capabilities follow WordPress's REST layer; data rules follow its API, except where REST is stricter about parents.
- Duplicate names fold only A to Z, as WordPress's PHP step does; lookups by name and name order go through `lower()`
  and code points on both databases.
- Term and post writes of one site share the posts module's site lock.
- Counts are stored and recomputed inside the transaction that changes them, never on read.
- A failed write changes nothing: every write runs in one transaction, which a failure after the first write marks for
  rollback.

## Differences from WordPress

| Label | Difference |
|---|---|
| D1 | Capabilities are checked as WordPress's REST API checks them; its `wp_insert_term` and friends check nothing. Deleting a taxonomy's default term is refused for everyone, the system identity included (WordPress's API answers 0 and keeps it). Assignments need `edit_post`, `assign_term` on each term named (removals included) and the create capability for terms created by name. A query or count with `posts` needs each post to exist on the site (`invalid_post`) and be readable by the caller, as the REST API's `post` parameter does; WordPress's `get_terms` takes any object id. |
| D2 | A parent must be a term of the same taxonomy and site, and only hierarchical taxonomies take one; WordPress's API stores any existing term id as parent, in a flat taxonomy or across taxonomies. A missing parent is `missing_parent`, where WordPress's REST controller answers `rest_term_invalid`; a parent of 0 is accepted in a flat taxonomy, where the REST controller refuses any parent parameter there. Deleting a term leaves all children of a flat term, and children of other taxonomies, without parent (both possible only with rows written outside QuarkWord); WordPress hands a hierarchical term's parent down only to children of its taxonomy, and leaves every other child (all of a flat term's) naming the deleted term. |
| D3 | Lookups by name, `exists`, `search`, `nameLike`, `descriptionLike` and name order ignore case through `lower()` and do not ignore accents; names and slugs order by code point, so `Éclair` comes after `Zeta`. WordPress follows its MySQL collation, which also ignores accents and orders by Unicode rules, so it puts `Éclair` between `beta` and `Zeta`; names equal but for case come in id order here (reversed for a descending order) and in the database's order there. Duplicate names behave alike (both fold only A to Z). On PostgreSQL, `lower()` follows the database's locale: under the `C` locale only ASCII capitals are lowered. |
| D4 | Term ids are unique across the network, one row holds a term and its taxonomy (no shared terms), and a term's id is also its term-taxonomy id; WordPress numbers terms and term-taxonomy rows per site in two sequences, where every site's Uncategorized is term 1; here it is not. |
| D5 | A name or slug longer than 200 characters is refused on both databases alike: with `db_insert_error` on create, as WordPress's failed insert reports it, and with `db_update_error` on update, where WordPress ignores the failed write of its terms row, keeps the old name and slug, saves the rest (description, parent) and reports success. A NUL that a `TermWriteFilter` puts back in a name, slug or description is refused the same way, where WordPress's MySQL stores it (the save filters remove it otherwise, as in WordPress: kses for names and descriptions, the slug sanitizer for slugs). |
| D6 | Removing terms the post does not have, or names that do not exist, removes nothing and announces nothing; WordPress passes such a term's id (an empty id for an unknown name) to its removal hooks (`delete_term_relationships`, `deleted_term_relationships`) and requests a recount. Only events differ, so Tier B cannot observe it; the module's own tests cover it. |
| D7 | No `alias_of` or term groups: every term's group is 0, and ordering by `term_group` orders by id. |
| D8 | Assignments name terms as `TermRef.id` or `TermRef.name` (WordPress reads the text "5" as a name and the number 5 as an id); the post must exist on the site (`invalid_post`), where WordPress accepts any object id. |
| D9 | A failed call changes nothing: an assignment whose later name fails leaves no term created and nothing assigned, where WordPress keeps what it wrote before the failure. |
| D10 | The built-in taxonomies are `category`, `post_tag`, `post_format`, `wp_theme`, `wp_template_part_area` and `wp_pattern_category`; menus (`nav_menu`) and link categories come with their modules. A taxonomy registered twice fails the build; WordPress replaces the earlier registration. A default term named "" or "0" is no default term in either form; WordPress ignores such a text `default_term` too, but keeps an array one, creating a term "0" (and failing silently for ""). Meta boxes, `args` and `update_count_callback` are not kept. |
| D11 | Default terms of custom taxonomies are ensured at startup (on every site, at every startup) and when a site is created, not on every request; one renamed while the application runs is looked up again at the next startup. On save they go to posts whose caller may assign the taxonomy's terms, the system identity included, where WordPress's user 0 never gets them on save; the same rule holds on publish (`Posts.publish`), where WordPress's `wp_publish_post` gives them whoever the caller is. |
| D12 | `PostChanges` has no `post_category`, `tags_input` or `tax_input`: callers assign terms after the save, as WordPress's REST API does. |
| D13 | A term whose name gives no slug gets its id as slug, made unique when another term of the taxonomy holds that text; WordPress stores the duplicate. |
| D14 | Term writes of one site are serialized with its post writes; WordPress lets concurrent inserts race (its late duplicate check deletes one of two racing inserts). |
| D15 | Term meta is not shown in REST yet, and deleting a term deletes no menu items (menus come later). |
| D16 | Descriptions inherit the kses and blocks libraries' differences for block markup: block attributes that lib-wp-blocks re-serializes differently (its D10–D13, reaching kses through lib-wp-kses #7) and a block attribute holding `<` (lib-wp-kses #11). |
| D17 | `TermsAssigned` lists the post's terms before and after, by id; WordPress's `set_object_terms` passes the requested term-taxonomy ids in the order given and the previous ones in database order (none when appending). `TermsAssigned` also announces removals, and a term delete's change to a post in a taxonomy without default term, which WordPress announces only with `delete_term_relationships` and `deleted_term_relationships`. |
| D18 | Queries return term records only (no `fields` shapes, no meta queries, no caches); without taxonomies they cover the registered ones the caller may read, and `excludeTree` there excludes only the terms it names, where WordPress's lookup of their descendants fails and its failure object also excludes term id 1; ties are broken by id; `count` ignores `number` and `offset`, which WordPress puts into its count statement as a limit (so its count given both finds nothing). |
| D19 | A loop further up that an update cuts is cut only when the update succeeds: a refused update leaves it as it was, where WordPress has already cut it before the refusal. Each member of the loop only loses its parent (announced with `TermUpdated`); WordPress saves each member again with a full `wp_update_term`. |
| D20 | Posts of every type registered for `category` get the default category, on save and on publish; WordPress gives it on save only to `post` (and the types of its `default_category_post_types` filter), and on publish to any type with categories. |
| D21 | An attachment trashed or restored gets no default terms, and its terms are not recounted when that changes its status, because the posts module announces only the trash and the restore of an attachment; its creation and update are announced (as added and edited) and get both, as in WordPress, which also recounts an attachment's terms when its status moves into or out of `publish`. |
| D22 | Deleting a post removes its assignments in every taxonomy, recomputes their counts and announces nothing; WordPress's `wp_delete_post` removes only the terms of the taxonomies of the post's type (through `wp_remove_object_terms`, which fires `delete_term_relationships` and `deleted_term_relationships`). |
| D23 | A term filter whose `includeChildren` expansion exceeds 10 000 ids in one clause, or a query whose clauses bind more than 30 000 ids together (listed and expanded ids alike), is refused with `term_filter_too_large` (the REST layer answers 400); WordPress runs the query with every descendant. The per-clause cap counts only expanded ids, since term ids given directly are bounded by their callers. |
| D24 | Term meta is a list of JSON values per key on the term's row, matched exactly; WordPress stores strings (other values serialized) in its term meta table and compares under its MySQL collation. A registered key carries only its sanitize callback (no type, default, REST or auth arguments). A key registered twice for a taxonomy, or both for every taxonomy and for one, fails the start. In WordPress, `register_meta` keeps the later registration's arguments, but every registered sanitize callback stays hooked and runs in turn; a key registered for the term's taxonomy wins over one registered for every taxonomy, as here. |
| D25 | `TermMeta` checks capabilities as the REST layer would (`edit_term`; protected keys only for the system identity); WordPress's `add_term_meta` and `delete_term_meta` check nothing. |
| D26 | `TermImports.setParent` refuses a parent that would make a loop (`term_parent_loop`); WordPress's API drops such a parent without error. WordPress's importer never sets a parent after the term is created. |
| D27 | Deferred counting belongs to the calling thread, needs the `import` capability, and recounts nothing when it ends: the caller recounts the terms it touched with `TermCounting.recount`. WordPress's `wp_defer_term_counting` is global to the request and recounts the deferred terms when it is turned off. |
| D28 | A loop in the stored parents ends the walk of `children` (each term listed once); WordPress's `get_term_children` never returns on such a loop and runs out of memory. |
| D29 | (no longer a difference: reserved and never used) |
| D30 | (no longer a difference: reserved and never used) |

The parity tests (`-Pwp-parity`) compare taxonomy registration, the save filters of names, descriptions and slugs, ASCII
lower-casing, PHP's integer cast of ids and order normalization with WordPress 7.1.3's functions (Tier A,
`testing/wp-oracle`; 8645 comparisons, at least 3850 required), and run term scenarios against a full WordPress 7.1.3
multisite in a MySQL container (Tier B, `testing/wp-scenario`; 10 hand-written and 40 generated scenarios, 8399
comparisons, at least 4150 required). Their skip lists name the items above; the term scenarios' skip lines so far cite
only the posts README's D5, for the records of the scenarios' draft posts.
