# QuarkWord Security

WordPress's users, roles and capabilities on top of OIDC: every authenticated subject gets a user profile named as
WordPress names a new user, users are members of sites with roles and individual capabilities, network
administrators (WordPress's super admins) administer every site of a network, and service methods are secured with
WordPress's capability checks, answered as WordPress 7.1.3 answers them.

## Installation

```xml
<dependency>
  <groupId>org.quarkword</groupId>
  <artifactId>quarkword-security</artifactId>
</dependency>
```

The extension brings `quarkword-persistence`, `quarkus-oidc` (and with it `quarkus-security`) and
`quarkword-lib-wp-kses`. Configure OIDC as Quarkus documents it (`quarkus.oidc.auth-server-url` and the client in
production); QuarkWord's users come from the default tenant only (see [Tenants](#tenants)). The REST API module
(`quarkword-rest-wp-v2`) trusts only identities from an `Authorization: Bearer` token: a request a `web-app` or
`hybrid` session cookie authenticates is anonymous there. In dev and test, Dev
Services for Keycloak starts Keycloak with QuarkWord's dev realm (see [Dev mode](#dev-mode)). With the security module
installed, the network services (`Sites`, `SiteDomains`) check capabilities for real; without it they allow every
caller. The installation is a network when the multisite module is installed (decided at build time) and a single site
otherwise.

## Configuration

| Key | Default | Meaning |
|---|---|---|
| `quarkword.security.initial-super-admins` | none | OIDC subjects (`sub`) made network administrators at every start (a profile is created if missing). Entries are trimmed and empty ones skipped. Without the multisite module they become administrators of the main site. |
| `quarkword.security.disallow-unfiltered-html` | `false` | Refuse `unfiltered_html` and `edit_css` to everyone, network administrators included (WordPress's `DISALLOW_UNFILTERED_HTML`). |
| `quarkword.dev.seed-memberships` | `true` | In dev mode only: give the dev realm's users their memberships on the main site at startup. |

## Users

- **Profiles.** The first time a subject authenticates with a token of the default OIDC tenant that carries `sub`, it
  gets a profile in `qw_user_profile`: a numeric `UserId`, the subject, a display name and a nicename. Concurrent first
  logins of one subject create one profile. `UserProfiles` reads them; `UserProfileProvisioner` can be replaced with an
  `@Alternative @Priority` bean (it does not shape the profiles that `initial-super-admins` and dev seeding create).
- **Subjects.** A subject with leading or trailing whitespace, or longer than 255 characters, is refused (the token
  fails authentication with 401): MySQL's collation would otherwise match `abc ` to the profile of `abc`. This is a
  QuarkWord rule, not WordPress behaviour.
- **Nicename** (WordPress's `user_nicename`, unique in the network): `preferred_username` sanitized as WordPress
  sanitizes a login (tags, accents with the `en_US` rules, percent octets and entities removed, then only ASCII
  letters, digits, space, `_ . - @` kept), its first 50 characters, then WordPress's slug rules; taken nicenames get
  `-2`, `-3`, … within 50 characters. A username that gives no nicename (missing, only non-Latin letters, only dots,
  or `0`) gives `user-<id>`.
- **Display name**: `given_name family_name`, else `given_name`, else `family_name`, else `preferred_username`, else the
  subject, stored as WordPress's save filters store a new user's display name (see "Save-time filters" below): given
  and family name each through the first- and last-name filters (one left empty or `0` counts as absent), the result
  through the display-name filter, at most 250 characters. It is set when the profile is created; later logins do not
  change it.
- **Profiles made at start** for `initial-super-admins` have only their subject to be named by, so they are created
  with the subject as display name and the nicename `user-<id>`, and marked with the meta key
  `quarkword_bootstrap_profile`. Their first login names them from the token's claims exactly as a new profile is
  named (a username that gives no nicename keeps the fallback one) and removes the mark; no other profile is ever
  renamed. A profile that already exists when the bootstrap runs is left as it is.
- **E-mail** (WordPress's `user_email`): the token's `email` claim, when it is text that is not blank, at most 100
  characters, and `email_verified` is absent, `true` or the text `true` (any other value counts as unverified). It is
  stored when the profile is created and written again at any login whose claim differs from the stored one; a token
  without a usable claim leaves the stored address. `UserProfile.email()` reads it. QuarkWord never uses the address
  to identify a user.
- **Login time**: written on creation and when the stored one is more than 15 minutes old. Profiles made at start
  (`initial-super-admins`, dev seeding) record no login.
- `UserProfileCreated` is fired when a profile is created, `UserProfileChanged` when a profile's display name or
  nicename changes (a profile the bootstrap made, named at its first login). `UserProfiles.findAll(users)` reads several profiles at
  once, in the given order, skipping unknown ids.
- **User meta.** `UserMeta` keeps JSON values per user under keys of 1 to 255 characters that are not blank, stored
  with the profile in the order they were first written. Keys starting with `quarkword_` (in any ASCII case, such as
  the bootstrap mark) are QuarkWord's own: `UserMeta` refuses to read, write or delete them, so no user or holder of
  `edit_user` can set, clear or see the mark. `get` needs no capability; `set` and `delete` need
  `edit_user` on the user (oneself always) and lock the profile row, so concurrent changes of one user's meta and a
  login that refreshes the profile apply one after the other. `siteKey(site, name)` gives WordPress's per-site key:
  `wp_<name>` for site 1 and `wp_<site id>_<name>` for any other site, whichever site is the network's main one (the
  REST API keeps the editor's `persisted_preferences` there).

## Provisioning users

`UserImports.importUser(NewUser)` imports a user, as WordPress's importers create one: it creates the user in the
identity provider through a `UserProvisioner`, then the user's profile. It is the API for importers and host
applications; nothing in QuarkWord calls it on its own, and the REST API's `POST /wp/v2/users` still answers 501.

- **Who may import.** The caller must hold `create_users` for the binding in effect, checked before the identity
  provider is called; otherwise `CapabilityDeniedException` (anonymous or not). As WordPress maps `create_users`: on a
  single site administrators hold it; in a network only network administrators do, unless the network option
  `add_new_users` is on, which gives it to site administrators too. The system identity holds it.
- **The user** (`NewUser`): username, e-mail, display name, first and last name, and optionally the stored password hash
  (`PasswordHash.wordpress(user_pass)`). The username has 1 to 60 characters (WordPress's limit), is not `0` and does
  not start or end with whitespace. Display, first and last name are plain text: tags (script and style elements with
  their content) are removed, runs of spaces, tabs and line breaks become one space and the ends are trimmed, as
  WordPress removes them on save; nothing is HTML-escaped or decoded, and an emptied first or last name is absent. The
  display name then has at most 250 characters. The e-mail is trimmed (blank is absent), has at most 100 characters
  and must pass WordPress's `is_email` (`Emails.isEmail` in lib-wp-kses); an address WordPress's `sanitize_email`
  would change or empty is refused with a fixed message that does not repeat it. `PasswordHash` accepts the forms
  WordPress's login checks (`$wp$` bcrypt, `$P$` phpass, `$2y$`/`$2a$`/`$2b$` bcrypt, 32-character MD5) when they are
  well formed and within the bounds QuarkWord verifies (`WpPasswords.verifiable`), and refuses anything else (more
  than 255 bytes, blank, `*`, phpBB's `$H$`, application passwords' `$generic$`, `$2x$` and other crypt forms, bcrypt
  cost above 16, phpass counts above `I`) with "not a WordPress password hash". Its `toString` and every message leave
  the hash out. Jackson skips it as a property (`@JsonIgnoreType`) and, where it writes one anyway (inside an
  `Optional` or a collection, as `NewUser.password`), writes the redacted text `PasswordHash[wordpress, redacted]`.
- **The identity provider.** An identity-provider module (`quarkword-keycloak-provisioner`, see its README for
  Keycloak's side) implements `UserProvisioner` with an `@ApplicationScoped` bean. It is called with any transaction
  of the caller suspended, and is idempotent by username: an existing user of that username is returned as it is,
  credentials untouched. Without such a module the default bean refuses with `UserProvisioningException`
  `NOT_CONFIGURED`. Its other reasons are `EMAIL_TAKEN`, `INVALID_USER` (the identity provider refused the username or
  another field), `UNAUTHORIZED` and `UNAVAILABLE`; messages are fixed texts. Not to be confused with
  `UserProfileProvisioner`, which shapes the profile at login.
- **The profile** is created in a transaction of its own for the subject the identity provider returned: nicename from
  the username as at login (above), display name and e-mail as given (above), no login time, and `UserProfileCreated`
  fired. When the identity provider already had the user, the profile gets no e-mail: the user's first login brings
  the address the identity provider vouches for.
  An empty display name (empty or `0`) is derived as WordPress derives it: "first last", else the first name,
  else the last name, else the username. A subject that already has a profile keeps it unchanged, and its later
  logins never rename it.
- **Result and retries.** `ImportedUser` carries the profile and whether the identity-provider user and the profile were
  created by this call. Nothing is retried automatically; a failure leaves no profile, and calling again finds the
  identity-provider user already made and creates the profile.
- **Password hashes.** Only callers that read WordPress's `wp_users.user_pass` have a hash to pass. A WXR file
  carries none (WordPress's exporter never writes hashes), so users imported from WXR have no password in the
  identity provider until they set one there.
- **Required actions.** `NewUser.withRequiredActions(Set.of(RequiredAction.UPDATE_PASSWORD))` asks the identity
  provider to make the user choose a password at their first sign-in, for a user imported without their hash. A
  `NewUser` asks for none by default. The identity provider applies them to a user it creates; a user it already had
  keeps its own, and a user with a password hash is never asked to update it (they keep their WordPress password).
  `withRequiredActions` and `withoutEmail` keep the names as they are: the plain-text rule above runs
  once, when the `NewUser` is first made (it is not idempotent: a first pass may leave `<`, which a second removes).

## Finding users

`UserLookups` finds the user an imported author names. QuarkWord's importer matches an author to an existing user by
login, then by e-mail. That is a QuarkWord rule: WordPress's importer matches nobody automatically (authors are mapped
by hand, and an existing login falls back to the importing user).

- `byLogin(login)`: the profile of the identity-provider user of that username, compared ignoring case. A profile keeps
  no login, so the identity provider is asked (`UserProvisioner.subjectByUsername`).
- `byEmail(email)`: the one profile with that e-mail address (trimmed as WordPress trims it), compared ignoring case;
  when no profile has it, the profile of the one identity-provider user who has it verified
  (`UserProvisioner.subjectByEmail`). An unverified address in the identity provider counts for nobody, since anyone
  may register one; profiles keep only verified addresses. An address several profiles share finds nobody, and so
  does one several identity-provider users share.
- Both find nobody for a blank value, and for an identity-provider user without a profile yet (importing that user
  creates the profile). Without an identity-provider module the identity provider finds nobody.
- They check no capability, as `UserProfiles` does not. They may run inside a transaction; the identity provider is
  asked within it. A failure to ask the identity provider throws `UserProvisioningException`.
- `UserLookups.sanitizeLoginStrict(raw)` is WordPress's strict `sanitize_user`, the rule the nicename starts from
  (`José Ñ` gives `Jose N`, `o'neil` gives `oneil`, `a&amp;b <i>` gives `ab`, as WordPress's importer names those
  authors).

An identity-provider module implements the two `UserProvisioner` lookups; their defaults find nobody.

## Avatars

`Avatars` builds a user's Gravatar URLs as WordPress's `get_avatar_url` does, from the site's options
`show_avatars`, `avatar_default` and `avatar_rating`. It is shared by the REST API (the `avatar_urls` of a user, the
editor's lock dialogs and discussion settings) and the block renderers.

- `urls(email, name, options)` gives the URLs at 24, 48 and 96 pixels, keyed by size; `url(email, name, size,
  options)` gives one URL at any positive size. The forms without a name add no initials. Both give nothing when the
  site's `show_avatars` option is off.
- `data(email, name, size, options)` is WordPress's `get_avatar_data`: the same URL, and whether an avatar was found,
  which is exactly whether the address was hashed. The `<img>` of an avatar not found carries WordPress's
  `avatar-default` class. A size of 0 is 96 and a negative size its absolute value, in every form. `data` takes the
  size as a PHP integer (a `long`); the absolute value of the smallest one, which PHP holds as a float, is written as
  PHP writes that float (`9.2233720368548E+18`, encoded).
- The address is trimmed as PHP trims, its ASCII letters lower-cased, and hashed with SHA-256. An empty address, or
  `0`, gives the URL without a hash.
- `avatar_default` (default `mystery`) is sent as `d`: `mystery` and `mysteryman` as `mm`, and nothing for
  `gravatar_default`, an empty value or `0`. `avatar_rating` (default `G`) is sent lower-cased as `r`, and nothing for
  an empty value or `0`.
- With the `initials` default, the initials of `initialsName(profile)` (the display name, else the nicename) are added
  last, by WordPress's rule: the first two characters of a name without a space or with a Han, Hiragana, Katakana or
  Hangul character (by script extension, as PHP's PCRE matches them, so `·`, `、` and `ー` count), else the first
  character and the one after the last space, found as WordPress finds it.
- `forcedDefault(size, options)` is the default image forced (`f=y`), whether or not the site shows avatars.
- Only the URLs are built here: the `<img>` markup of `get_avatar` belongs to its renderers.

## The identity

Every identity authenticated with a token of the default OIDC tenant that carries a usable `sub` gets:

- the attribute `QuarkWordPrincipal` (`QuarkWordPrincipal.of(identity)`): its `UserId` and subject;
- as roles, the user's role keys on the request's site (never a network role);
- a permission checker answering `StringPermission(capability)` (without actions) with the capability check below,
  for the binding in effect when the permission is checked.

What else happens to an identity:

- **Identity-provider roles are dropped.** Token groups and realm or client roles never become roles: WordPress
  roles are per site. A host application on the same server that relies on `@RolesAllowed` with IdP roles must read
  the token's claims itself. `quarkus.http.auth.roles-mapping` still applies, after augmentation, so it maps from the
  site roles.
- **Only the default tenant's tokens with `sub` are augmented.** Every other authenticated identity counts as logged out
  for QuarkWord: a token without `sub`, a token of another OIDC tenant or of another token mechanism (see
  [Tenants](#tenants)), a principal that is not a `JsonWebToken` (for example an opaque token checked by introspection
  or UserInfo) and any other mechanism's identity. It gets no principal and no capabilities: its own permissions (token
  scopes included) never answer a capability (fail closed), while it keeps its own roles and its permissions other than
  capabilities. A `sub` that is blank, padded with whitespace or too long fails authentication.
- **Roles are a snapshot** taken when the identity is built; capabilities are decided at every check, so a change is
  seen by the next check even on a token issued before it.
- **Order.** The augmentor runs with Quarkus's other augmentors, highest priority first, except that Quarkus's own
  permission augmentor (which turns `@PermissionChecker` methods into permissions) always runs last.
- **Permissions without actions are capabilities, decided by QuarkWord alone.** Every `StringPermission` without
  actions is treated as a WordPress capability, and network administrators pass all of them. Give your own
  permissions an action, or use your own `Permission` class. Quarkus OIDC turns each token scope into such a
  permission; on a token's identity those permissions never answer a capability (a scope named `manage_options` or
  `manage_network_options` grants nothing), while scopes in the `name:action` form and other permissions the
  mechanism gave keep answering. A `@PermissionChecker` method or an HTTP permission policy of your own still grants
  what it grants.

### Tenants

A subject (`sub`) is unique only for its issuer, and profiles are keyed by the subject alone. So only tokens verified
by the default OIDC tenant (the tenant Quarkus OIDC names in the identity's `tenant-id` attribute, `Default` unless
`quarkus.oidc.tenant-id` names it otherwise) are QuarkWord users. A token of a named tenant
(`quarkus.oidc.<tenant>.*`), or of another token mechanism (which sets no `tenant-id`), is logged out for QuarkWord,
even when its subject is a user's: it never signs in as that user and creates no profile. A `TenantConfigResolver`
fails the build: a dynamic tenant built without an id carries the default tenant's id, so its tokens could not be
told apart. Keying profiles by issuer and subject, so that several tenants can hold users, is planned for a later
release. `initial-super-admins` and the dev realm's users are subjects of the default tenant.

## Checking capabilities

`Capabilities` answers WordPress's `current_user_can`, `current_user_can_for_site` and `user_can_for_site`:

- `can(capability)` and `can(capability, object)`: the current identity, for the binding in effect: the site the
  request or `SiteScope` is bound to, the main site for a network-bound caller, no site when unresolved (only `exist`
  is held, and network administrators and the system pass);
- `can(identity, capability, object)`: for `@PermissionChecker` methods;
- `canForSite(identity, site, …)`, `userCan(user, site, …)`, `anonymousCan(site, …)`: an explicit site (on a single
  site the site id is ignored, as WordPress ignores it there, and the answer is for the only site);
- `isSuperAdmin(user)`: WordPress's `is_super_admin`: in a network, a network administrator; on a single site, a user
  who can delete users (which gives no bypass);
- `allCapabilities(user, site)`: WordPress's `allcaps` of a member: each role's capabilities in the user's role order,
  every role key true, then the user's individual capabilities over everything (false is a denial); empty for a user
  who is not a member. Network administration and the capabilities every user holds are not included; on a single site
  the site id is ignored.

A user id without a profile counts as a logged-out visitor. A check maps the capability to the primitive capabilities
it requires (WordPress's `map_meta_cap`), then:

- in a network, a network administrator passes every check that does not require `do_not_allow`, on every site,
  with or without membership; on a single site there is no such bypass;
- everyone else needs every required capability among their capabilities on the site: the roles' capabilities in
  role order (a later role wins), then the user's individual entries over them (`false` denies), plus WordPress's core
  grants (language installs, resuming plugins and themes, site health on a single site);
- `exist` is held by everyone, logged out or not; `do_not_allow` by nobody.

Meta capabilities about an object take a `CapObject`:

- posts: `PostFacts` (the post type's `PostTypeCapabilities`, the status, the author, the status before trashing,
  the effective status and its `PostVisibility`), built by the module that owns the posts (`PostFacts.of`;
  `PostFacts.ofAttachment` for attachments); `edit_post`, `delete_post`, `read_post`, `publish_post` and their page
  forms follow WordPress's tables (own and others' posts, published, scheduled, private and trashed ones, the front
  page, the page for posts and the privacy policy page). The posts module (`quarkword-posts`) builds them from stored
  posts (`PostCapabilityFacts`) and gives the meta capability names of the custom post types that map meta
  capabilities (a `MetaCapabilityNames` bean), so a type's `edit_book` maps as `edit_post` does;
- terms: `TermFacts` with the taxonomy's `TaxonomyCapabilities`; the taxonomy's default term cannot be deleted. The
  taxonomy module (`quarkword-taxonomy`) builds them from stored terms (`TermCapabilityFacts`);
- users: `UserTarget` for `edit_user`, `promote_user`, `remove_user`, `delete_user`;
- `MissingObject` for an id that resolves to nothing: refused.

A network restricts to its administrators what WordPress restricts: `unfiltered_html`, `edit_css`, the file editors,
plugin, theme, core and language updates and installs, `update_php`, `update_https`, `delete_users`,
`view_site_health_checks`, `setup_network`, the privacy capabilities, `edit_users`/`edit_user` of other users (they
need `manage_network_users`, see D20; editing a network administrator needs being one), `create_users` (unless the
network option `add_new_users` is on) and plugin activation (unless the network option `menu_items` enables the
plugins menu). The network capabilities themselves (`manage_network`, `manage_sites`, `manage_network_users`,
`manage_network_plugins`, `manage_network_themes`, `manage_network_options`, `upgrade_network`, `setup_network`,
`create_sites`, `delete_sites`) are held only by network administrators and the system identity (D20). `manage_links`
requires the site option `link_manager_enabled`. `delete_site` is refused on a single site. `customize` requires
`edit_theme_options`.

Checks read the database (nothing is cached: a change is seen by the next check). A check made inside the caller's
transaction sees what that transaction sees. QuarkWord's datasource reads committed data on both databases (see the
persistence README), so a check sees what others committed before it ran; an application that sets MySQL's repeatable
read for that datasource instead hides from checks what others committed after the transaction's first read, such as
a revoked network administrator, until the transaction ends. An identity's permission check made on an event-loop
thread runs its reads on a worker thread.

Work inside a `SiteScope` for another site runs in a fresh request context, without the caller's identity: checks
there are anonymous. Check before opening the scope, or use `canForSite`.

## Secured methods

Primitive capabilities:

```java
@PermissionsAllowed("edit_posts")
public void saveDraft(...) { ... }
```

Meta capabilities, with a `@PermissionChecker` whose parameters bind by name to the secured method's:

```java
@PermissionsAllowed("edit_post")
public void update(PostId postId, PostChanges changes) { ... }

@PermissionChecker("edit_post")
@Blocking
boolean canEdit(SecurityIdentity identity, PostId postId) {
    return capabilities.can(identity, "edit_post", Optional.of(facts(postId)));
}
```

A checker that reads data (every capability check does) must carry `@Blocking`
(`io.smallrye.common.annotation.Blocking`): Quarkus runs a checker without it on the calling thread, which is the event
loop for an endpoint-level `@PermissionsAllowed`.

Quarkus binds a `@PermissionChecker("x")` to every `@PermissionsAllowed("x")` of the application, so QuarkWord's
own services check site-targeted capabilities in code (with the same exceptions: `UnauthorizedException` for a
logged-out caller, `ForbiddenException` otherwise; an authenticated caller without a QuarkWord principal gets
`ForbiddenException`).

### Network services in a host application

The network services (`Sites`, `SiteDomains`) throw core's `CapabilityDeniedException` (a `SecurityException`);
`anonymous()` says whether nobody was authenticated (a call outside a request counts as anonymous). With Quarkus REST
(`quarkus-rest`) in the application, the extension maps it as a refused `@PermissionsAllowed` answers: 401 with
`WWW-Authenticate: Bearer` for an anonymous caller, 403 otherwise, both with an empty body. An application's own
`ExceptionMapper<CapabilityDeniedException>` at the default priority takes precedence. The shipped mapper matches
`CapabilityDeniedException` exactly, so it also takes precedence over a broader mapper of the application
(`ExceptionMapper<SecurityException>`, `<RuntimeException>` or `<Throwable>`): an application whose catch-all should
answer these refusals maps `CapabilityDeniedException` itself. Without Quarkus REST (for example with RESTEasy Classic
or a plain Vert.x route) nothing maps it: map it yourself from `anonymous()`.

## Roles

- `Roles` holds the default table: WordPress's administrator, editor, author, contributor and subscriber with their
  capabilities (the same table on a single site and in a network), then roles extensions register with
  `RoleBuildItem`, in key order, with capabilities extensions grant with `CapabilityBuildItem`.
- `SiteRoles` reads and changes a site's table. The first change stores the whole table, in normalised form, in the site
  option `qw_user_roles`; until then the site follows the default table of the running build, and a change that changes
  nothing stores nothing. Adding a role that exists changes nothing; removing a role resets a `default_role` that named
  it to `subscriber`; users keep a removed role's key as a plain capability. Adding a role with the key `""` or `0`
  changes nothing. Reads are unguarded (like WordPress's `get_role`); changes require `manage_options` on the site. On a
  single site every site id means the main site. The persistence module's `Options` refuses to write `qw_user_roles`
  (it reserves every name starting with `qw_` for QuarkWord's modules, D25): the table changes only through
  `SiteRoles`.

## Memberships

`Memberships` manages users' memberships of sites (`qw_site_membership`): a role list and individual capabilities.

- `add` sets the user's role (replacing their roles, keeping individual capabilities; an empty role makes a member
  without role) and gives a user without a primary site this one; `remove` ends the membership and, when it was the
  user's primary site, moves the primary site to the user's first other site (by id) that is not archived, spam or
  deleted; a user left with no such site has no primary site; `setRole`, `addRole`, `removeRole`, `setCapability`,
  `removeCapability` follow WordPress's user API. `remove` of a non-member returns false and fires no event. On a single
  site every membership is of the main site, whatever site id is given.
- Changes require `promote_user` on the target user (`remove_user` for removal) on the target site and fire
  `MembershipChanged` when the user's roles change (adding and removing always).
- What a change gives is checked (D24): the role must exist in the site's table, and only the system and network
  administrators may give any role or capability. Anyone else may give only roles whose capabilities they hold on the
  site and grant only capabilities they hold, and never a network capability, granted or denied; a role key stored
  as an individual entry (granted or denied) counts as giving the role. Removals are not checked: removing a stored
  denial restores only what the user's roles grant. `SiteRoles.add` and `setCapability` follow the same rule. On a
  single site, a user who can delete users may grant any name but a network capability. The check and the write are
  separate steps: a concurrent change between them is not detected.
- `isMember`: in a network, a membership row on a site that is not archived, spam or deleted; on a single site, every
  existing user.
- `members(site, query)` lists a site's members as WordPress's user query does, for the REST users routes: in a network
  the users with a membership row on the site; on a single site every user, whether it has a role or not (an application
  that has the multisite module with `quarkword.multisite.enabled=false` is a single site, so this includes every
  profile created while it ran as a network). A `MemberQuery` filters by roles and capabilities (one filter: the
  requested roles, the requested capability names and every role of the site's table that grants one of them form one
  list of names, and a member matches when it stores any of them among its roles or as a key of its individual
  capabilities, whatever the value; capabilities are not evaluated), by a case-insensitive substring of the chosen
  columns (`ID` matches a digits-only term exactly; `LOGIN` is the nicename; `URL` matches nothing), by `include` (which
  then ignores `exclude`), `exclude` and nicenames, and with `publishedPostTypes` only authors of a published post of
  those types on the site (this filter reads the posts module's table: use it only in an application that has the posts
  module). It orders by `ID`, `NAME` (display name), `SLUG`, `REGISTERED`, `EMAIL` (members without one first when
  ascending), `INCLUDE` (the position in the `include` list; without one, the nicename) or `INCLUDE_SLUGS` (the position
  in the slug list, always ascending); text orders ignore case, and names outside ASCII are ordered by the database's
  collation. Ties break by id. Filtering, ordering, counting and paging all run in the database, with every value bound
  as a parameter, and the answer is a `MemberPage` (the page's ids and the total). There is no capability check: any
  identity may call it, and the caller decides who may see which filters and fields.
- Adding or removing a user, or any other change that creates a membership (`setRole`, `addRole` or
  `setCapability` of a user who is not a member of the site yet), after another change of that user on a different
  site, inside one caller transaction, is refused with `IllegalStateException` on both databases (it would wait for
  the first change's lock on the user's profile; on MySQL until the lock wait timeout). A change of an existing
  membership is made. A change that meets a deadlock or lock timeout fails with `PessimisticLockException`: retry
  the whole transaction.
- `grantSuperAdmin`, `revokeSuperAdmin` (network administrators, `qw_network_admin`) require
  `manage_network_options`, return false on a single site and fire `SuperAdminChanged`. Revoking the last one is
  allowed, and with `initial-super-admins` empty there is then no recovery except code running as the system
  identity: list a subject and restart.
- `initial-super-admins` is applied at start after the application's startup observers of default priority, so those
  see the state of the previous run. A login that interleaves with the bootstrap can fail with a retryable deadlock.

## The system identity

`SystemIdentity.run(work)` and `call(work)` run background work (scheduling, imports, startup tasks) as the system:
every capability except `unfiltered_html`, never past `do_not_allow`, and no user (user-editing checks refuse it).
They refuse on an event-loop thread, inside an HTTP request and when a user is authenticated. These refusals are a
tripwire, not a boundary: a plain Vert.x handler, a websocket handler and work that hops threads are not recognised
as serving a request. The system identity is never derived from a token and cannot be forged, but `identity()` is
public: code that holds the bean (trusted, in-process code) can use it. A service that acts as the system for a
caller must check the caller's capability first, on the caller's thread. Inside a `SiteScope` for another site, call
`run` inside the scope's work.

## Running work as a user

`RunAs.call(user, work)` runs background work a user asked for, such as an import, as that stored user: the work gets
the identity a token of the user would get (the `QuarkWordPrincipal`, the user's role keys on the site in effect when
the work starts, and the capability checker), so capability checks, kses and `unfiltered_html` are the user's, as when
they save the content themselves. On a single site an administrator keeps markup; in a network only network
administrators do, and a site administrator can neither use `unfiltered_html` nor `create_users` (unless the network
option `add_new_users` is on), as on a WordPress network.

- **Inside the scope.** Call it inside the `SiteScope`'s work: a scope for another site runs on a thread of its own,
  which does not see an identity set outside it. Outside any scope the checks are for the request's binding.
- **Refusals.** As for the system identity: on an event-loop thread, inside an HTTP request, and when an identity
  other than nobody, the system or a run-as identity of the same user is current. The system identity may run work
  as a user. These refusals are a tripwire: the caller checks that the user may have the work done before it hops.
- **The user.** An id without profile throws `RunAs.UnknownUserException` before the work runs. The profile is read
  once, when the work starts: a user removed during the work keeps the identity until it ends, and a change of
  their roles or capabilities is seen by the next check.
- The previous identity is restored afterwards, also when the work throws; a request context is activated for the
  work when none is active.

## Dev mode

Dev Services for Keycloak imports `quarkword-dev-realm.json` (realm `quarkword`, client `quarkus-app` with secret
`secret`). The realm and its passwords (each user's password is the user name) are dev-only fixtures: never import
them into a real Keycloak.

| User | Password | Subject | Role on the main site |
|---|---|---|---|
| alice | alice | `a11ce000-0000-4000-8000-000000000001` | network administrator (single site: administrator) |
| bob | bob | `b0b00000-0000-4000-8000-000000000002` | editor |
| carol | carol | `ca401000-0000-4000-8000-000000000003` | author |
| dave | dave | `da7e0000-0000-4000-8000-000000000004` | contributor |
| erin | erin | `e4100000-0000-4000-8000-000000000005` | subscriber |

In dev mode (not in tests, not in production), `quarkword.dev.seed-memberships` (default true) creates their profiles
and roles at every startup, resetting the roles of these five users to the table above. Against a shared database this
inserts five users with fixed subjects and makes alice a network administrator (single site: administrator): set
`quarkword.dev.seed-memberships=false` there. Override `quarkus.keycloak.devservices.realm-path` and `realm-name` to
use another realm.

Bob also holds the Keycloak realm role `administrator`, on purpose: it is a probe that identity-provider roles are
ignored. His token carries it; his identity never does (he is an editor on the main site).

## Rules for module authors

- Describe your objects for capability checks with `PostFacts`, `TermFacts` or `UserTarget`; register custom post
  type meta capability names with a `MetaCapabilityNames` bean (the posts module registers those of the post types
  registered with it).
- Change the mapping with a `MetaCapabilityFilter` (it runs for network administrators too) and a user's
  capabilities for one check with a `UserCapabilitiesFilter` (not for network administrators or the system); both run
  in `@Priority` order, higher first, which is the reverse of WordPress's filters.
- Check capabilities before opening a `SiteScope` for another site, and run background work as `SystemIdentity`.
- Site-scoped tables that refer to a membership use the composite key `(site_id, user_id)`.
- Do not provide your own `CapabilityCheck` bean next to this module: the dependency is ambiguous.
- Names are derived by `UserNames` (runtime package, not API): `nicenameBase` is the gate that decides whether
  WordPress would refuse the username; `login` and `nicenameOfLogin` are raw steps and do not refuse.

## Save-time filters

WordPress filters a user's names when it saves a user (`pre_user_display_name`, `pre_user_first_name`,
`pre_user_last_name`): `sanitize_text_field` (tags with script and style content removed, white space collapsed and
trimmed, percent octets removed), kses with the basic tags only, then `&`, `<` and `>` HTML-escaped. A given name
`<script>x</script>Ann` is stored as `Ann`, `Tom & Jerry` as `Tom &amp; Jerry`. These filters do not depend on the
saving user's capabilities. Every path that writes a profile applies them once:

| Path | Field | Filters |
|---|---|---|
| first login (`UserProfileProvisioner.provision`) | display name from the claims | first- and last-name filters on the given and family name, then the display-name filter |
| first login of a profile made at start for `initial-super-admins` | display name from the claims | as a first login |
| import (`UserImports`, `UserProfileProvisioner.provisionImported`) | display name of the `NewUser`, else derived from its names | the display-name filter (a derived one as a first login) |
| any of these | nicename | WordPress's nicename rules (see Users) |
| any of these | e-mail | not filtered (D29) |
| import, when it creates the profile | biography, from the `NewUser`'s `description` | `pre_user_description`: kses with the basic tags, and `rel` and `target` on links |

The module provides the persistence module's `SiteRoleNames` from each site's role table, so a write of the
`default_role` option names a role of the site (else `subscriber`), as WordPress's `sanitize_option` decides.

The biography filter does not depend on the saving user's capabilities either: `Bio <em>line</em> one` keeps its
emphasis, `<script>x()</script>` is stored as `x()`, and `<a href="x" rel="me" target="_blank" onclick="y">` keeps
`href`, `rel` and `target`. An empty description, or `0`, stores none. Logins never write a biography, and an import of
a subject that already has a profile keeps its biography. MySQL stores the biography as `longtext`, as WordPress's user
meta value, so its length is unbounded on both databases. Later logins never change the names. The REST API's user
creation and update answer 501, and the Dev UI only reads users.

## Differences from WordPress

| Item | Difference |
|---|---|
| D1 | Meta capabilities for term, user and comment meta, `edit_comment` and `edit_block_binding` are not mapped yet (they arrive with their modules) and behave as unknown names: held only by network administrators and users given them. Post meta is checked by the posts module, whose `PostMeta` requires `edit_post` as WordPress maps the post meta capabilities; the names `edit_post_meta`, `add_post_meta` and `delete_post_meta` are still unknown names to a direct check. |
| D2 | Revisions are not posts: the post rules never see one; the revisions module checks a revision against its parent. |
| D3 | A page form (`edit_page`, `read_page`, `delete_page`) checked on a post of a type that does not map meta capabilities and does not name that form requires the empty name, which no role holds; WordPress requires an undefined property (null). The decision is the same; only the name a `MetaCapabilityFilter` sees differs. A type that names the form requires that name. |
| D4 | File editing and file modifications count as allowed and unfiltered uploads are always refused (WordPress's defaults); WordPress's `DISALLOW_FILE_EDIT`, `DISALLOW_FILE_MODS` and `ALLOW_UNFILTERED_UPLOADS` have no setting. |
| D5 | A username strict sanitizing empties, or whose nicename sanitizes to nothing, gives the nicename `user-<id>`; WordPress refuses to create the user. |
| D6 | Several users may have the same username (OIDC subjects tell them apart); their nicenames get suffixes. WordPress refuses an existing login (compared case-insensitively). |
| D7 | A username longer than 60 characters is accepted (its first 50 characters start the nicename); WordPress refuses the login. |
| D8 | Without names the display name is the `preferred_username`, trimmed and then filtered as a display name (WordPress uses the sanitized login); later logins never change it, except the first login of a profile made at start for `initial-super-admins`, which names it from the token's claims. |
| D9 | No `user_level` meta is kept and numeric capabilities (`current_user_can(8)`) are not supported; the `level_N` capabilities are in the role table. |
| D10 | A site whose roles never changed follows the default table of the running QuarkWord build; WordPress stores a copy of the defaults when the site is created. |
| D11 | Role and membership changes check capabilities (`manage_options`; `promote_user`, `remove_user`; `manage_network_options` for network administrator grants and revocations); WordPress's role, user and super-admin functions check nothing (its screens do). |
| D12 | Network administrators are kept by user id; WordPress lists logins in the network option `site_admins` (so renaming a login drops the status), treats a missing list as `admin`, and supports a `$super_admins` global. |
| D13 | `quarkword.security.initial-super-admins` on a single site gives the main site's administrator role; WordPress has no super-admin list on a single site. |
| D14 | A user removed from their primary site gets their first other site by id that is not archived, spam or deleted as primary site; WordPress takes the first site of its list. |
| D15 | Background work can run as a system identity with every capability except `unfiltered_html`; WordPress's cron runs as nobody and saves through functions that check nothing. |
| D16 | The identity's roles are the user's roles on the request's site when it authenticated; capability checks follow the binding in effect, as WordPress's `switch_to_blog` does. |
| D17 | Work in a `SiteScope` for another site runs without the caller's identity; WordPress's `switch_to_blog` keeps the current user. |
| D18 | `user_can` for a missing user or id 0 while the current user is a network administrator is false; WordPress answers true there (its `is_super_admin` treats 0 as the current user). |
| D19 | Changing a role's capabilities or a membership through QuarkWord is visible to the next check at once; WordPress's registry-level `add_cap`/`remove_cap` do not update a role object already built for the request. |
| D20 | In a network, the network capabilities (`manage_network`, `manage_sites`, `manage_network_users`, `manage_network_plugins`, `manage_network_themes`, `manage_network_options`, `upgrade_network`, `setup_network`, `create_sites`, `delete_sites`) are held only by network administrators and the system identity; a grant stored on a role or user is ignored, so it unlocks nothing (for example `edit_users` for a site administrator given `manage_network_users`). WordPress honours such grants. On a single site a stored grant is honoured. |
| D21 | (no longer a difference: given and family names go through WordPress's name filters, which trim them, before the test that treats an empty name or `0` as absent) |
| D22 | `Memberships.remove` of a user who is not a member returns false and fires no event; WordPress returns true and fires its hook. |
| D23 | On a single site, adding a user to the site gives them a primary site; WordPress has none there. |
| D24 | What a membership or role-table change gives is checked: a caller who is not the system or a network administrator may give only roles and capabilities they hold, and never a network capability (on a single site, a user who can delete users may grant any name but a network one); D11 covers the checks of the change itself. WordPress's functions check nothing. |
| D25 | A site's role table (`qw_user_roles`) cannot be written as an option: `Options` refuses names starting with `qw_`, so only `SiteRoles` changes it, with its checks. WordPress's `update_option` can replace `wp_user_roles`. |
| D26 | An imported username is sent to the identity provider unchanged, which may refuse it; WordPress's `wp_insert_user` strict-sanitizes and trims the login first (`O'Brien` becomes `OBrien`). A padded username is refused instead of trimmed. Importing an existing username returns that user unchanged, as WordPress's importer maps an existing login to its user; `wp_insert_user` itself refuses it. |
| D27 | An imported user's first and last name, which go to the identity provider, are plain text: tags, line breaks and padding are removed as WordPress removes them, but the names are not HTML-escaped and percent octets are kept (WordPress removes them); a display name derived from them is filtered from that plain text. A display name given has at most 250 characters (WordPress does not check), and one that the filters lengthen beyond 250 is cut there (WordPress's database refuses such a user). An e-mail WordPress's `is_email` refuses is refused; WordPress's `sanitize_email` silently changes or empties it. A local part ending in a line feed (`a\n@b.co`) is refused too, although WordPress's `is_email` accepts it (its `sanitize_email` then strips the line feed). An identity-provider user that already existed gets a profile without the importer's e-mail. |
| D28 | `UserLookups.byEmail` finds nobody when several profiles, or several identity-provider users, share the address; WordPress's `get_user_by('email')` returns one of them. |
| D29 | A profile's e-mail is stored as the identity provider's verified claim gives it (or as the importer's address, which must pass `is_email`); WordPress's `pre_user_email` filters trim it, run `sanitize_email` and kses, which can change an address holding `&` or other characters kses escapes. Wherever QuarkWord prints the address it escapes it (the REST API writes JSON, avatars hash it). |

The parity tests (`-Pwp-parity`) compare the user-name rules (`sanitize_user`, `remove_accents`, the nicename),
`map_meta_cap` on a matrix of capabilities, objects, users and both install types, the post-type capability names
and the role table with WordPress 7.1.3's functions (Tier A), and run user, role, membership, super-admin and
capability scenarios against a full WordPress 7.1.3 multisite in a MySQL container (Tier B, `testing/wp-scenario`).
Their skip lists name the items above.

## Design decisions

- One role table for both install types; the network restrictions apply when a capability is checked.
- Capability data is read for an explicit site, so a check works from any binding and any thread; nothing is cached.
- Multisite-specific rules live here and follow the build-time install type; the multisite module knows nothing of
  security and asks core's `CapabilityCheck`.
- Network capabilities are never satisfied by stored grants in a network (D20): a site administrator cannot grant
  themselves network rights, whatever the write checks let through.
- Membership and role-table changes run in a transaction bound to the target site, with the row locked; network
  administrator writes serialize on the network lock.
- Profiles are created with an insert that cannot fail on a unique key, so concurrent first logins never fail.
