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

## Differences from WordPress

| Label | Difference |
|---|---|
| D1 | An import is a background job that commits after every batch and resumes after a restart, and a site runs one import at a time (a second start answers 409). WordPress imports inside the admin request, records no progress, and lets two imports of one site run at once. |
| D2 | The importing user's `import` capability is checked before every batch: a user who loses it, or is deleted, stops the job at its next batch (failed, `quarkword_import_forbidden`). WordPress checks it once, when the request starts. |

## Source policy

Written from a prose description of WordPress's importer and from the output of WordPress 7.1.3 with the WordPress
Importer 0.9.6. WordPress PHP was read to understand that behaviour and runs as a test oracle; no WordPress code,
regular expression or comment is copied (QUARKWORD-SPEC.md §13).
