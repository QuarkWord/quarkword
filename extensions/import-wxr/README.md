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
is ever written to the job's row or its problems. When the worker starts, it deletes spool files no job holds: only
names the spool gives (32 hex digits, `.wxr` or `.csv`), older than `resume-after` and at least an hour, and held by
no job of any node. A warning is logged when an existing spool directory grants access to others than its owner.

`ImportSource.Upload` and `ImportOptions.usersCsv` take files the server received (upload parts), read as they are:
never pass a path a client named there; that is what `ImportSource.ServerPath` and its allowed directories are for.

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
  object, so a re-run of the same export skips what is mapped, and a resumed job never finds half a batch.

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
   or https URL of file-path characters is left out of the map and reported; it never fails the remap.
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
| D12 | Blocks are read as the block parser reads them. So URL attributes are rewritten in the explicit `core/` namespace (`wp:core/image`) and in third-party blocks (`wp:acme/thing`), which WordPress's importer does not see as blocks; and they are left in what only the importer's own comment scanner takes for a block: a delimiter without its spaces (`<!--wp:image{…}-->`), a name with upper-case letters (`wp:Image`), and blocks inside two blocks left open at the end of the post. |
| D13 | A closer that does not match the open block does not stop the base URL rewrite: HTML, text and blocks after it are still rewritten. That is a closer with another name (`<!-- wp:group -->…<!-- /wp:columns -->`), or the closer of a block whose attributes are not valid JSON, which WordPress's importer does not take for a block. In WordPress it ends the rewrite for the rest of the post. After a closer with no open block at all, the rest of the post is text to the block parser, so block attributes there are left while HTML and text are rewritten. |
| D14 | A button's `linkTarget` is not read as a URL. WordPress reads it as a relative URL, so `"linkTarget":"_blank"` becomes `"/_blank"`. |
| D15 | In a CSS string inside `style`, a backslash before a line break continues the string and adds nothing, as CSS defines: `url('…/a.png\⏎')` is `…/a.png`. WordPress keeps the backslash, which the URL then reads as a slash (`…/a.png/`). |
| D16 | URL detection in plain text differs in edge shapes, and never corrupts the text. Glued to a word with `.` or `@` (`here.http://old/x`), the URL is rewritten cleanly (WordPress writes `here.http:http://new/x`); after `+` or a digit it is rewritten too (WordPress leaves it). The base host written without a scheme is left alone right after `-`, `.`, `/`, `:`, `@`, `\` or `_` (WordPress rewrites it and, after `/`, drops the slash), and rewritten after `%` or an emoji, as a punycode name, and when its last label is no public suffix such as `.local` (WordPress leaves those). A `\` right after a URL is not part of it, `http://@host/…` is read as the host's URL, and `http:host/…` without slashes is not a URL in text. |
| D17 | When the old base path holds percent-encoded bytes (`http://old/caf%C3%A9`), the rest of the path is kept: `…/café/x` becomes `http://new/x`. WordPress loses it and writes `http://new`. |
| D18 | A relative value whose rewritten form would begin with `//` is written in full, with the site's scheme and host: `/old//evil.example/x` becomes `http://new//evil.example/x`. WordPress writes `//evil.example/x`, which a browser reads as another host. |
| D19 | For an attachment whose name ends in `-scaled` or `-rotated` (WordPress's name for a large or turned upload), the sub-sizes WordPress named after the original (`photo-1024x683.jpg` for `photo-scaled.jpg`) are remapped to the new attachment's sub-sizes, unless another attachment is `photo.jpg` itself. WordPress's importer misses them. |

## Source policy

Written from a prose description of WordPress's importer and from the output of WordPress 7.1.3 with the WordPress
Importer 0.9.6. WordPress PHP was read to understand that behaviour and runs as a test oracle; no WordPress code,
regular expression or comment is copied (QUARKWORD-SPEC.md §13).
