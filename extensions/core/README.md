# QuarkWord Core

`org.quarkword:quarkword-core` is the API every QuarkWord module builds on: the current site, typed ids, site
options as read by WordPress code, per-site features, events, rendering filters and the clock. It has no persistence
and no HTTP; the persistence module (`quarkword-persistence`) stores sites, options and feature switches.

```xml
<dependency>
  <groupId>org.quarkword</groupId>
  <artifactId>quarkword-core</artifactId>
</dependency>
```

Public API lives in `org.quarkword.core`; `org.quarkword.core.runtime` is implementation and may change.

## Configuration namespace

The `quarkword.*` configuration keys are reserved for QuarkWord. At startup QuarkWord fails on any key under that prefix
that no installed module declares (each module declares its keys; indexed lists such as `resolvers[0]` are accepted,
a map takes exactly one further segment, plain or quoted, such as `quarkword.media.allowed-types."jpg|jpeg"`,
sub-keys of plain settings are not), so a typo cannot silently leave a setting at its default. Every config source is
checked except environment variables and `.env` entries, whose names are ambiguous (`QUARKWORD_A_B` could be `a.b` or `a-b`). Application settings use their own prefix. For the
same reason the repository's own build passes the test database as `-DtestDb`, not as a `quarkword.*` property.

## The current site

Inject `SiteContext` anywhere. It answers for the site the current request is bound to:

- `isResolved()`; `siteId()` and `site()` (both throw `SiteNotResolvedException` without a site; `site()` also when
  the site's row does not exist);
- `options()`: the site's options, read through a per-request cache (see below);
- `zone()`: the site's time zone (see below);
- `features()`: the site's per-site features; without a site every feature is off.

### Binding

Every request context holds one binding: a site, the whole network, or nothing (unresolved). The binding is
**written once**. The first read asks the resolvers with `SiteRequest.none()` and publishes their answer; binding the
same value again is a no-op, and binding a different value throws `IllegalStateException`. A binding never changes
while other threads can see it: work for another site runs in a fresh request context through the persistence
module's `SiteScope` or `NetworkScope`, never by rebinding.

Without the multisite module every request, HTTP or not, belongs to the main site: the persistence module's
single-site resolver answers `quarkword.main-site-id` without touching the database. The multisite module (`quarkword-multisite`)
binds HTTP requests from their host and path before any QuarkWord persistence use.

### Resolvers

A `SiteResolver` bean answers which site a `SiteRequest` (scheme, host, port, path) belongs to. All resolvers are
asked in order of `@Priority`, **higher values first** (the order ArC uses for `@All` lists; WordPress runs lower hook
priorities first, QuarkWord does not), and resolvers with equal priority in order of their fully qualified class name,
so the order never depends on discovery order. The first non-empty answer wins. A resolver that throws stops the
resolution (no lower resolver answers in its place), and a resolver that returns `null` fails with a message naming
it. A resolver must not read the current site while it is asked (that throws `SiteNotResolvedException`), and for
`SiteRequest.none()` it must answer without the QuarkWord persistence unit, whose session depends on the answer.

### HTTP layers

The multisite extension's HTTP layer decides a request's site before any QuarkWord code runs (before authentication)
and hands the decision to the request's binding through the internal `PresetSite` bean. The binding adopts it the
first time it is read, and the resolvers are not asked for that request. `SiteContext.redirect()` returns the redirect
decided with it. A preset is a site or "no site", never the network; a `PresetSite` bean outside the multisite
extension fails the build.

## Site options

`SiteContext.options()` reads the current site's options. All autoloaded options of the site are read together the
first time one is needed; other names are read one by one, once per request. Values are copies. Writers (the
persistence module's `Options`) drop what they change from the writing request's cache, also when their transaction
rolls back; other requests read the new value from their next read of the database.

Option names follow WordPress's rules: surrounding space, tab, line feed, carriage return, NUL and vertical tab are
trimmed (PHP's `trim`), and an empty name or `"0"` is refused with `IllegalArgumentException` (WordPress treats both
as empty). A name holds at most 191 characters (code points), no NUL and no unpaired surrogate.

The typed readers convert values the way WordPress code sees them:

| Method | Answer |
|---|---|
| `get(name)` | the JSON value, or empty |
| `string(name, fallback)` | text as is; numbers and booleans as PHP converts them to strings (`true` is `"1"`, `false` is `""`, `5.0` is `"5"`, floats with PHP's precision of 14 digits); otherwise `fallback` |
| `number(name, fallback)` | an integer within 64 bits, or a text holding exactly a decimal integer (optional `-`, digits only); otherwise `fallback`. Stricter than PHP's `(int)`, which reads a leading number and truncates floats |
| `integer(name, fallback)` | the value as PHP's `(int)` casts it: a text by its leading number (`"12abc"` is 12, `"abc"` and `""` are 0, `" 5"` is 5, `"1e2"` is 100), a float truncated (modulo 2^64 beyond the range), `true` 1; `fallback` when the option does not exist. WordPress reads `posts_per_page` this way |
| `flag(name, fallback)` | false for `false`, `0`, `0.0`, `""`, `"0"`, empty arrays and objects and JSON `null`; true for everything else (also `"0.0"` and `"false"`, as in PHP); `fallback` when the option does not exist |

### Time zone

`zone()` follows WordPress's `wp_timezone()`, through `WpTimezone` of `quarkword-lib-php-date`:

1. `timezone_string`, when PHP reads it as a zone: a region id such as `Europe/Paris` (matched ignoring case, leading
   spaces and tabs skipped), a zone abbreviation PHP knows such as `EST` or `CET` (a fixed offset), or a fixed offset
   such as `+05:00`;
2. otherwise `gmt_offset` in hours, read as PHP's `(float)` cast reads it (a leading number, the rest ignored; `true`
   counts as 1) and cut to whole hours and whole minutes the way WordPress formats the offset (`5.75` is `+05:45`,
   `-2.5` is `-02:30`);
3. otherwise UTC.

Where WordPress itself fails or Java cannot follow, the library differs on purpose (its README lists each case): a
`timezone_string` PHP cannot read, which makes WordPress fail (trailing white space, `UTC+3`), falls back to
`gmt_offset`, and offsets beyond 18 hours, which `java.time` cannot represent, give UTC.

## Per-site features

A module declares a feature at build time with `SiteFeatureBuildItem` (artifact `quarkword-core-deployment-spi`): a
key of 1 to 64 characters `a-z`, `0-9`, `-`, `_` starting with a letter, the declaring module, its default and a
one-line description. Two modules declaring the same key fail the build.

A feature is on or off for a site by, in this order: the site's own switch, the network default, the declaring
module's default (`FeatureValue.source()` says which). With no resolved site, in the network scope, or on a thread
without a request context every feature counts as off.

### `@SiteFeature`

`@SiteFeature("key")` on a bean method or bean class runs that code only when the feature is on for the current site.
The site is read on every call. What happens when it is off is decided at build time, in this order:

| Annotated method | When the feature is off |
|---|---|
| Event observer (a parameter annotated `@Observes` or `@ObservesAsync`) | does nothing |
| Filter method (implements a method of an interface annotated `@FilterSpi`, such as `ContentFilter`, `TitleFilter`, `ExcerptFilter`, with the same parameter types) | returns its first argument unchanged |
| REST resource method (carries a JAX-RS path or HTTP method annotation, or its class, a superclass or an interface is a `@Path` resource) | answers **404 with an empty body** |
| Any other method | throws `SiteFeatureDisabledException` |

The 404 comes from a dedicated exception with its own `ExceptionMapper`, registered when Quarkus REST is present.
JAX-RS picks the most specific mapper, so an application's catch-all `ExceptionMapper<Throwable>` does not turn it
into another status. `SiteFeatureDisabledException` has no mapper: when a REST method calls a disabled service and does
not catch it, the application's mappers decide the answer (unmapped, Quarkus answers 500).

On a class, the annotation covers the non-private, non-static methods the class declares, the public methods and
observer methods it inherits from superclasses, and the default methods it inherits from interfaces other than JDK
(`java.*`) interfaces, whose default methods are not gated; `equals`, `hashCode` and `toString` are never gated, and a
method's own annotation wins. It is not inherited: a subclass of a gated class must carry its own.

The build fails, instead of leaving code ungated, when `@SiteFeature`:

- names a key that no installed module declares;
- sits on an interface, an annotation type (stereotype), or an abstract interface method (default methods are
  allowed);
- sits on, or a class-level annotation covers, a private or static method (private observers included), a producer
  or disposer method, a producer field, or a `@PostConstruct` / `@PreDestroy` method;
- is missing on an override of a gated method (also an override through a generic bridge) or on a subclass of a
  gated class;
- covers a filter method that does not return the type of its first parameter, or a generic filter method;
- covers methods inherited from a class or interface that is not in the bean archive index.

Default methods inherited from JDK interfaces (for example `Iterable.forEach`) are not indexed and stay ungated under
a class-level annotation; annotate an override if one must be gated.

An observer whose event is a `SiteEvent` checks the feature for the event's site, whatever the request is bound to and
also without a request context; this is what `@ObservesAsync` observers of QuarkWord events need, since they run
after the change committed, outside the request that made it.

**Interceptor order.** The gate's interceptor has priority `PLATFORM_BEFORE + 175`: after the security interceptors
(`PLATFORM_BEFORE + 150`), so a caller without access is refused before the feature is checked, and before the
transaction interceptors (`PLATFORM_BEFORE + 200`), so a disabled feature never opens a transaction.

**Reactive endpoints.** Reading a site's feature switches may query the database, which is not allowed on a Vert.x
event-loop thread. A gated REST method that would run on the event loop (one returning `Uni` or `Multi`, or marked
`@NonBlocking`) must be annotated `@Blocking` (or `@RunOnVirtualThread`).

**Caching.** Inside a request the features of each site are computed once and kept until a switch changes. A switch
change through the persistence module (`FeatureToggles`, or a write of the option that stores the switches) drops the
cached values of the writing request, and drops them again when its transaction commits or rolls back. Other requests,
and a request that changed switches inside a scope for another site (which has its own request context), see the
change from their next request. Outside a request context nothing is cached.

## Events and filters

Events (`OptionChanged`, `NetworkOptionChanged`, `SiteFeatureToggled`, `SiteCreated`, `SiteUpdated`,
`SiteFlagsChanged` and `SiteDeleted`) are immutable records fired synchronously
inside the transaction that caused them. A `MissingNode` stands for "no value": the `before` of a new option and the
`after` of a deleted one. Observers that need committed data use
`@Observes(during = TransactionPhase.AFTER_SUCCESS)`; `@ObservesAsync` is fire-and-forget.

QuarkWord services fire every event synchronously inside the transaction that caused it, and again to
`@ObservesAsync` observers once that transaction commits; asynchronous observers never hear of a change that was
rolled back.

`RemovedFilters` is WordPress's `remove_filter` for the rest of one request: `remove(name)` takes the callback of that
WordPress name off (the theme module takes `prepend_attachment` off when an attachment template wins), and a filter
bean asks `removed(name)` and leaves its value alone while it is removed. A removal never reaches another request.
Outside an active request context (a job, a start-up observer) nothing is removed and neither method throws.

### Network capabilities

Network services ask the `CapabilityCheck` bean before every write (`create_sites`, `delete_sites`, `manage_sites`;
see `NetworkCapabilities`). Without the security module the default check allows every caller; with it, the caller's
identity must hold the capability (network administrators in a network, and the system identity). A refused call
throws `CapabilityDeniedException`, which a host application maps to 401 for an anonymous caller and 403 otherwise (see
the security README). Do not provide a second `CapabilityCheck` bean next to the security module: the dependency is
ambiguous.

Filters are beans implementing a filter interface. `Filters.ordered` sorts an `@All List<InstanceHandle<F>>` by
`@Priority`, higher first (none counts as 0), then by the fully qualified bean class name, the same rule as for
resolvers. `Filters.apply` passes a value through the chain: the value must not be null, a filter that returns null
fails with a `NullPointerException` naming its class, and a filter that throws stops the chain with its exception.

The rendering filter interfaces are `ContentFilter` (`the_content`), `TitleFilter` (`the_title`), `ExcerptFilter`
(`the_excerpt`), `GetExcerptFilter` (`get_the_excerpt`: the raw excerpt becomes the one shown, generated from the
content when empty; it runs before `ExcerptFilter`) and `TermDescriptionFilter` (`term_description`: a term's stored
description as an archive shows it). Each takes the value and a `RenderContext`, which knows the site
and, with defaults for callers that have none, the post being rendered (`post()`, a `RenderPost`: WordPress's global
`$post` with its id, type, status, parent, content, excerpt, password and meta), whether the rendering is in the loop
of the main query (`mainLoop()`, a front singular view; REST fields and generated excerpts are not) and an excerpt
length override (`excerptLength()`, REST's parameter), and whether the visitor has given a post's password
(`passwordGiven(PostId)`, WordPress's password cookie or REST's `password` parameter; false unless the caller knows,
which hides another post's protected gallery), and whether the answer is served over HTTPS (`secure()`, WordPress's
`is_ssl()`: attachment URLs are then written with `https`; false unless the caller knows), and whether a REST request
is being answered (`servingRest()`, WordPress's `wp_is_serving_rest_request()`: rest-wp-v2's post and revision fields and
search results say so; false unless the caller knows), and a parameter of the request's query string as PHP's `$_GET`
holds it (`queryParameter(name)`: a text slashed as `wp_magic_quotes` slashes it, or a map for `a[]=1`; the block
renderer endpoint and rest-wp-v2's post and revision fields give their request's, empty unless the caller knows). `RenderedAssets` is what a page prints for the assets its
rendering collected: `lateHeadMarkup()` before `</head>` and `footerMarkup()` at the end of the body; a page renders
its content first, then asks, and prints nothing without a bean.

`WordPressPriority.of(p, sub)` is how a bean sits at, or between, WordPress's steps: WordPress runs the lower priority
number first and `Filters.ordered` the higher `@Priority` first, so a bean standing for WordPress's callback number
`sub` (0 first) at priority `p` carries the value of `WordPressPriority.of(p, sub)`, which is `100_000 - 100 * p - sub`
for `-999 <= p <= 999` and `0 <= sub < 100`; an annotation needs a constant, so the bean class writes it as
`@Priority(WordPressPriority.BASE - WordPressPriority.SUB_ORDERS * p - sub)`. A third party slots between WordPress's steps by taking a pair WordPress
leaves unused: `of(9, 0)` runs after every callback of priority 8 and before those of priority 10, `of(10, 50)` after
WordPress's few callbacks of priority 10 and before priority 11 (consecutive pairs are consecutive integers, so nothing
fits between two callbacks of one priority); an unannotated bean (priority 0) runs after every WordPress step.

`QuarkWordClock` is the time source of QuarkWord decisions; an application bean implementing it replaces the system
clock.

### Roles and capabilities from extensions

`RoleDefinition` describes a role (key, English display name, capabilities in order). An extension registers a role
with `RoleBuildItem` and grants a capability to roles with `CapabilityBuildItem` (both in
`quarkword-core-deployment-spi`); the security module builds the default role table from them and fails the build
on a role key registered twice, the reserved key `super_admin`, or a capability granted to an unknown role.

### Post types and statuses

`PostTypeDefinition` and `PostStatusDefinition` describe what WordPress's `register_post_type` and
`register_post_status` register. Their builders apply WordPress's defaults: a type's flags not given follow `public`,
its meta-capability mapping is on by default only for the `post` and `page` capability types, its supported features
default to title, editor and autosave, and its labels are derived from its names and its hierarchical flag; a status
given none of public, protected, private and internal is internal, and its other flags follow from those four. A type
key and a status name each hold 1 to 20 characters of `a-z`, `0-9`, `_` and `-` (the builders sanitize them as keys
first). A type also carries what WordPress's `query_var`, `rewrite` and `has_archive` arguments give: `queryVar` (the
key when the type is publicly queryable and nothing else is given; `queryVar(name)` is kept as given and the posts module
slugifies it as WordPress's `sanitize_title_with_dashes` when it registers the type, `noQueryVar()` gives none),
`rewrite` (slug, `withFront`, `pages`, `feeds`; a public type defaults to its key with front and pages on and feeds
following `hasArchive`; `rewrite(false)` gives none; `feeds` is off for a type without an archive) and
`archiveSlug` (`hasArchive("library")` puts the archive under that slug; "" means the rewrite slug). An extension
registers them with `PostTypeBuildItem` and `PostStatusBuildItem` (both in `quarkword-core-deployment-spi`); the posts
module collects them and fails the build on a key registered twice. `WordPressKeys.sanitize` is WordPress's
`sanitize_key`.

### Taxonomies

`TaxonomyDefinition` describes what WordPress's `register_taxonomy` registers. Its builder applies WordPress's
defaults: a taxonomy is public unless told otherwise, its interface flags follow `public` and each other, its four
capability names default to `manage_categories` (managing, editing, deleting terms) and `edit_posts` (assigning them),
and its labels are derived from its names and its hierarchical flag. A key is used as given and holds 1 to 32 bytes.
As for post types, a taxonomy carries its `queryVar` (the key when publicly queryable; `queryVar(name)` is kept as given
and slugified by the taxonomy module at registration, `noQueryVar()` gives none) and its `rewrite` (slug, `withFront`,
`hierarchical`; a public taxonomy defaults to its key with front on and hierarchical off; `rewrite(false)` gives none). Meta boxes are not kept.
An extension registers taxonomies with `TaxonomyBuildItem` (in `quarkword-core-deployment-spi`); the taxonomy module
collects them and fails the build on a key registered twice.

## The active theme

`org.quarkword.core.theme` holds the active-theme interface every module reads the theme through:

- `Themes` lists the installed themes (`installed()`, `find(stylesheet)`) and answers the current site's `active()`
  theme: its `ThemeInfo`, its parent, its `ThemeSupportSet` and its content width. Its URI methods
  (`stylesheetDirectoryUri(siteUrl)`, `templateDirectoryUri(siteUrl)`) take the caller's site URL, so the request's
  scheme is followed, as WordPress's `content_url()` does.
- `ThemeSupportSet` holds the theme's supports as WordPress's `$_wp_theme_features` does once WordPress has loaded:
  `has(feature)` and `has(feature, argument)` answer as `current_theme_supports`, `get(feature)` and
  `get(feature, key)` as `get_theme_support`, and its builder makes `add_theme_support` and `remove_theme_support`
  calls with WordPress's argument shapes and merge rules.
- `TemplateNames` holds WordPress's rules for template names: `validateFile(path)` is `validate_file` without an
  allowed list, and `slugOf(entry)` is the block template slug of a template list entry: one trailing `.php` or `.html`
  removed (also before one final line feed), nothing else, so `page-templates/full.php` gives `page-templates/full`
  and `single.PHP` stays as it is.
  `defaultTypes()` gives WordPress's default template types (`get_default_block_template_types`: the sixteen types,
  then one `taxonomy-post_format-post-format-{format}` type per post format) by slug, each with its title and
  description, and `defaultPartAreas()` WordPress's template part areas with their label, description, icon and tag.
  Both are read once from the data file `org/quarkword/core/theme/template-defaults.json`, WordPress 7.1.3's values,
  which is kept in a native image; the REST theme record and the theme module's block templates read them.
- `PageTemplateCatalog.pageTemplates(postType)` lists the page templates the current site's active theme offers to a
  post type, as WordPress's `get_page_templates`: each key (the value of a post's `_wp_page_template`) with its title,
  in WordPress's order. Without a theme module none is offered; the theme module lists its theme's.
- `GlobalStylesData` is the global styles data of the current site's active theme as the block editor's REST routes
  read it: the theme's merged settings and raw styles without the user's (`get_merged_data('theme')`), its style
  variations, the id of the site's user global styles post, a global styles post's content read as user data, and
  the site's `wp_get_global_settings()`. It also answers whether a module resolves the data (`resolved()`), the theme
  file links of any theme.json-shaped data, the editor's global styles entries, the duotone filter's two editor
  entries and the iframe's two font elements. Core's default answers as a site without theme data: empty objects, no
  variation, no user post, false, no link, no entry, two empty texts and two empty elements. The global styles module
  (`quarkword-global-styles`) answers it with each site's resolved data.
- `BlockTemplatesView` is WordPress's block templates as the REST routes read them: `templates(type, query)` is
  `get_block_templates` with its `wp_id`, `area` and `post_type` filters (a `wp_id` of zero or less lists the active
  theme's stored templates of every status a `wp_id` shows, and no file), `template(id, type, fileOnly)` is
  `get_block_template` (or `get_block_file_template`), `lookup(slug, isCustom, prefix)` the template the REST lookup
  resolves to, `fromPost(post, type)` the template object of a stored template or one of its revisions, and
  `fromRevision(parent, type, revision)` a revision or autosave of a stored template (the revisions module's row handed
  in as a `TemplateRevision`: id, author, title, excerpt, content, time) as WordPress's template object of the
  revision. Each `TemplateView` holds the fields of WordPress's `WP_Block_Template` (`origin`, `status`,
  `description`, `author`, `is_custom`, `area`, the stored dates in the site's time zone and the post types included);
  the REST module computes `author_text` and `original_source`. Core's default answers no template, as a theme without
  templates on a site without stored ones; the theme module (`quarkword-theme-qute`) answers with the site's rows and
  the active theme's files.
- `EditorThemeAssets` gives the block editor the active theme's editor style files (WordPress's
  `get_block_editor_theme_styles`): each existing file with its text and its URL, in declaration order (the theme's,
  then its parent's), none unless the theme supports `editor-styles`. It also gives the editor canvas's theme elements
  (`iframeStyles`: the block library's inline CSS of the declared block styles, the block library's theme sheet for a
  theme supporting `wp-block-styles`, the font elements) and the `wp.blocks.registerBlockStyle` registrations
  (`declaredBlockStyles`, each `{block, style}`). Core's default (`EmptyEditorThemeAssets`) answers none of them; the
  theme module replaces it.
- The three are looked up through the container, so the build keeps their defaults although nothing injects them.

Without a theme module, the default `Themes` bean is a synthetic classic theme named QuarkWord, active on every site.
By default it declares nothing, so it has exactly what WordPress gives a classic theme without `add_theme_support`
calls: `core-block-patterns` and `widgets-block-editor`. Each key below declares one feature, as the theme's
`add_theme_support` call would; a block theme first gets the features WordPress adds to every block theme
(`post-thumbnails`, `responsive-embeds`, `editor-styles`, the seven `html5` kinds, `automatic-feed-links` and
`block-templates`). These keys apply only when no theme module is installed.

| Key | Default | Meaning |
|---|---|---|
| `quarkword.theme.synthetic.stylesheet` | `quarkword` | The theme's directory name, its `stylesheet` and `template`. |
| `quarkword.theme.synthetic.block-theme` | `false` | Whether it is a block theme. |
| `quarkword.theme.synthetic.content-width` | unset | Its `$content_width` in pixels. |
| `quarkword.theme.synthetic.html5` | unset | `html5`: any of `search-form`, `comment-form`, `comment-list`, `gallery`, `caption`, `script`, `style`, in the order given. |
| `quarkword.theme.synthetic.post-formats` | unset | `post-formats`: any of `aside`, `chat`, `gallery`, `link`, `image`, `quote`, `status`, `video`, `audio`, in the order given. |
| `quarkword.theme.synthetic.align-wide` | `false` | `align-wide`. |
| `quarkword.theme.synthetic.automatic-feed-links` | `false` | `automatic-feed-links`. |
| `quarkword.theme.synthetic.customize-selective-refresh-widgets` | `false` | `customize-selective-refresh-widgets`. |
| `quarkword.theme.synthetic.dark-editor-style` | `false` | `dark-editor-style`. |
| `quarkword.theme.synthetic.disable-custom-colors` | `false` | `disable-custom-colors`. |
| `quarkword.theme.synthetic.disable-custom-font-sizes` | `false` | `disable-custom-font-sizes`. |
| `quarkword.theme.synthetic.disable-custom-gradients` | `false` | `disable-custom-gradients`. |
| `quarkword.theme.synthetic.disable-layout-styles` | `false` | `disable-layout-styles`. |
| `quarkword.theme.synthetic.editor-styles` | `false` | `editor-styles`. |
| `quarkword.theme.synthetic.post-thumbnails` | `false` | `post-thumbnails`, for every post type. |
| `quarkword.theme.synthetic.responsive-embeds` | `false` | `responsive-embeds`. |
| `quarkword.theme.synthetic.title-tag` | `false` | `title-tag`. |
| `quarkword.theme.synthetic.wp-block-styles` | `false` | `wp-block-styles`. |

A value of `html5` or `post-formats` WordPress does not know (`none` and `standard` included) fails the start, naming
the key and the value. The theme reads no option and no request: every site, and the start-up, see the same theme.

## Theme mods

`ThemeMods` reads the current site's theme mods as WordPress's `get_theme_mods()` and `get_theme_mod()` do. It reads the
site's options on every call and never writes them.

- `all()` is the option `theme_mods_{stylesheet}`, where stylesheet is the site's `stylesheet` option as stored (even
  when it names no installed theme), else the active theme's stylesheet. When that option does not exist, the older
  option `mods_{name}` is read, where name is the site's `current_theme` option, else the active theme's `Name`. A value
  that is not an array reads as no mods; a list is an array whose items are the mods `0`, `1`, ... An option stored as
  `false` counts as absent, one stored as `null` reads as `""`.
- `get(name)` is the mod, empty for WordPress's `false` (not stored, or stored as `null` or `false`). The `custom_logo`
  mod is the `site_logo` option whenever that option exists, whatever it holds (`0` and `""` included); only without it
  does the stored mod show.
- `get(name, fallback, siteUrl)` gives the stored value (which wins even when it is `false`, `0` or `""`, and is never
  formatted), else the fallback. A text fallback holding `%s`, `%1$s` or `%2$s` (a `%` not after another `%`, optional
  digits and `$`, then `s`) goes through PHP's `sprintf` with the template and the stylesheet directory URIs built on
  the caller's site URL, after one trailing `%` not after another is dropped: `%s/img.png` gives the parent theme's
  `…/img.png`, `%2$s/img.png` the child theme's, `%s/a 50%` gives `…/a 50`, and `%%s literal`, `%d only` and `100%`
  stay as they are. A fallback that is not a text (a number, a list) comes back as it is.

## Differences from WordPress

| Label | Difference |
|---|---|
| D1 | A theme-mod default whose positional argument is past the second (`%5$s`) comes back unformatted. In WordPress it is a fatal error. So does every other default PHP's `sprintf` fails on (an unknown conversion such as `%z`, argument number `0`, an argument past the second taken by a `%` after modifiers, a width taken from an argument, a padding character that is not ASCII, a lone `%` left at the end), and one whose output would be longer than a megabyte, which in WordPress runs out of memory. |
| D2 | (no longer a difference: reserved and never used) |

## Typed ids

`SiteId`, `UserId`, `PostId`, `TermId` and `RevisionId` wrap positive 64-bit ids, so one kind of id cannot be passed
where another is expected.
