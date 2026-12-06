# quarkword-lib-wp-kses

A plain-Java version of WordPress's kses HTML sanitizer: the same allowlists, URL-protocol handling,
inline-CSS filtering and output bytes as WordPress 7.1.3, so content saved or rendered through
QuarkWord is as safe as, and identical to, what WordPress produces. It also provides the attribute
sanitizer that `lib-wp-shortcode` needs. One dependency (`quarkword-lib-wp-blocks`, for WordPress's
block-attribute pre-filter, which brings Jackson), no reflection, no Quarkus.

## Coordinates

```xml
<dependency>
  <groupId>org.quarkword.lib</groupId>
  <artifactId>quarkword-lib-wp-kses</artifactId>
</dependency>
```

The version comes from `quarkword-bom`.

## Usage

```java
import java.util.Optional;
import org.quarkword.lib.wpkses.*;

Kses kses = Kses.wordPress();                    // WordPress's defaults, default filters on
String safe = kses.post(html);                   // wp_kses_post
String data = kses.data(html);                   // wp_kses_data
String bio  = kses.sanitize(html, KsesContext.USER_DESCRIPTION);
String own  = kses.sanitize(html, Allowlist.builder().attribute("a", "href").element("b").build());
String url  = kses.badProtocol(value);           // wp_kses_bad_protocol
String css  = kses.safeCss(style);               // safecss_filter_attr
Optional<String> attr = kses.oneAttr("a", "href=\"javascript:x\""); // wp_kses_one_attr; empty = nothing safe
String text = Kses.stripAllTags(html, false);    // wp_strip_all_tags
String norm = Kses.normalizeEntities(text);      // wp_kses_normalize_entities
String href = kses.escUrl(link);                 // esc_url (display)
String raw  = kses.escUrlRaw(link);              // esc_url_raw / sanitize_url (storage)
String esc  = Kses.escAttr(text);                // esc_attr (and esc_html)
String dec  = Kses.specialCharsDecode(text);     // wp_specialchars_decode($text, ENT_QUOTES)
String val  = HtmlDecoder.decodeAttribute(raw);  // WP_HTML_Decoder::decode_attribute (the HTML API's attribute reads)
String txt  = HtmlDecoder.decodeText(raw);       // WP_HTML_Decoder::decode_text_node (the HTML API's text reads)
String one  = TextFields.textField(input);       // sanitize_text_field
String many = TextFields.textareaField(input);   // sanitize_textarea_field
boolean mail  = Emails.isEmail(address);         // is_email
Optional<UrlParts> parts = UrlParts.parse(url);  // parse_url's scheme, user, pass, host, port (empty = false)
Optional<UrlParts> wp = UrlParts.wordPress(url); // wp_parse_url's, for // and / URLs too

// lib-wp-shortcode: HtmlAttributeSanitizer sanitizer = kses::oneAttr;
```

`null` arguments throw `NullPointerException`; no input throws otherwise.

## Configuration

Every WordPress filter that changes kses becomes a typed builder option, set once per instance:

| WordPress | `Kses.Builder` |
|---|---|
| `wp_kses_allowed_html` | `allowedHtmlFilter(AllowedHtmlFilter)`; `allowlist(KsesContext, Allowlist)` replaces a context's table |
| `kses_allowed_protocols` | `protocols(List<String>)` |
| `wp_kses_uri_attributes` | `uriAttributes(List<String>)` |
| `safe_style_css` | `safeStyleProperties(List<String>)` (an empty list keeps every declaration unfiltered, as in WordPress; it does not mean "allow no CSS") |
| `safecss_filter_attr_allow_css` | `cssAllowFilter(CssAllowFilter)` |
| `pre_kses` | `preFilter(PreKsesFilter)` |
| default filters (`wp_pre_kses_less_than`, `wp_pre_kses_block_attributes`, `_wp_kses_allow_note_mention_span`) | `preFilters(boolean)`, default `true`; `false` gives bare kses |
| `wp_upload_dir()` for PDF objects | `uploadBaseUrl(String)`; without it `<object>` never keeps `data`; an invalid URI throws `IllegalArgumentException`, and a host `java.net.URI` cannot parse (for example with underscores) makes PDF objects fail closed |

`Kses` instances are immutable and thread-safe. Built-in contexts and contexts registered with
`allowlist(...)` are resolved once, when the instance is built; other context names (for example a
WordPress filter name passed as context) resolve to the data table on each call, after the filters.

## Behaviour

The behaviour is WordPress's, including the parts that surprise:

- Bare kses turns a lone `<` into a tag (`a < b` becomes `a <b>`); WordPress's default less-than filter,
  on in `Kses.wordPress()`, escapes it instead.
- A colon before any `/?` makes the text before it a URL scheme: `/path?q=a:b` becomes `b`;
  `&Colon;` counts as a colon.
- CSS declarations without a colon are kept; `rgb()` is dropped while `calc(1px & 2)` passes.
- A protocol list without `http` turns `http://x` into `//x`.
- `<!DOCTYPE html>` is removed, `<!doctype html>` kept.
- kses is not idempotent: a second pass can change WordPress's own output (in bare mode `<!a<b>>` gains a
  `&gt;` on every pass; with `Kses.wordPress()` the output is stable).
- `escUrl` and `escUrlRaw` are `esc_url` with the instance's protocols: a URL without a scheme that is not relative
  gains `http://`, always `http://` (as `esc_url($url)` without an explicit protocol list), so an instance whose
  protocols exclude `http` returns `""` for such a URL. `&` is written `&#038;` and `'` `&#039;` by `escUrl`, and
  kept by `escUrlRaw`. `quarkword-lib-wp-html` writes URI attributes through `escUrl`.
- `HtmlDecoder` is WordPress's HTML API decoder, not kses's entity normalisation: it decodes the full HTML5 named
  table with longest match, numeric references with or without `;`, and a legacy name without `;` (`&amp`, `&copy`)
  in text always, in an attribute only when not followed by `=`, a letter or a digit. It changes character
  references only; carriage returns and NUL are left to the caller.
- `Kses.specialCharsDecode` is `wp_specialchars_decode` with `ENT_QUOTES`: it decodes only `&amp; &lt; &gt; &quot;`
  (lowercase, with `;`), the decimal `&#38; &#60; &#62; &#34; &#39;` and the hexadecimal `&#x26; &#x22; &#x27;`
  (`x` or `X`), numbers with any leading zeros. Each reference is decoded once, so `&amp;lt;` becomes `&lt;`. The
  hexadecimal `&#x3C;` and `&#x3E;`, `&apos;`, `&AMP;` and every other reference are kept.

### E-mail addresses

`Emails.isEmail` is WordPress's `is_email`: at least 6 characters, an `@` after the first character, a local part of
ASCII letters, digits and ``!#$%&'*+/=?^_`{|}~.-``, and a domain of at least two dot-separated labels of ASCII
letters, digits and `-` (no label empty or starting or ending with `-`). Nothing is trimmed, so a padded address is
refused. It scans each character once. An address it accepts is one WordPress's `sanitize_email` leaves unchanged.
It refuses a local part that ends in a line feed, which WordPress accepts (difference 15). The security module
checks imported users' addresses with it, and the REST API its `email` format.

## Differences from WordPress

Checked by the `wp-parity` profile; each row is an entry of `src/test/resources/wp-parity-skip.txt`. Rows that
an input can show are pinned by cases in `src/test/resources/wp-parity-cases.json` or `WpKsesParityTest`; an
entry fails the build once none of the comparisons it covers differs from WordPress any more (the check is per
entry, not per case). Generated WordPress-mode soups often contain comments such as `<!-- wp:p >`
(difference 11); they are compared under a separate aspect that accepts only neutralized delimiters, so any
other change in them still fails.

| # | QuarkWord | WordPress | Reason |
|---|---|---|---|
| 1 | lone UTF-16 surrogates become U+FFFD; in `escUrl` and `escUrlRaw` a URL holding one is refused (`""`) unless it starts with `/`, where the protocol check is skipped and the surrogate stays; `HtmlDecoder` leaves surrogates in its input as they are | invalid UTF-8 bytes pass through | a Java `String` cannot hold invalid UTF-8 |
| 2 | with the `entities` context, a numeric start tag such as `<5>` or `<12 a=1>` is removed | PHP `TypeError` | fail safe |
| 3 | CSS of any size or nesting is processed, in linear time | PCRE's backtracking and recursion limits drop the declaration | robustness |
| 4 | allowed-HTML filters run once per instance (built-in and registered contexts) | once per tag | no runtime hooks; visible only through filter side effects |
| 5 | the protocol list belongs to the instance | a static cache frozen after `wp_loaded` | no global state |
| 6 | PDF objects need `uploadBaseUrl` | `wp_upload_dir()` | no WordPress runtime |
| 7 | the block pre-filter uses lib-wp-blocks, so its differences apply; for example attribute keys that become `0..n-1` stay an object, because a list would no longer read back as block attributes | PHP writes a list (`["a"]`) | reuse; no data loss |
| 8 | a non-empty array or object `tagName` in `core/template-part` becomes `""`; a numeric character reference beyond PHP's integer range in a URL scheme is decoded modulo 256, so the scheme survives only if the decoded text is an allowed protocol | PHP `TypeError` | fail safe |
| 9 | comments that WordPress keeps rewriting are dropped after 64 rounds without a fixed point. Comment recursion is also bounded by a depth of 32 and a work budget of 32 characters per input character (at least 1 Mi); past either, the comment is dropped, which can also drop comments in very deep legitimate nesting | never finishes on inputs such as `a<!-- <!a<b>> -->b` (bare mode; the default less-than filter avoids the known cases) | linear time; every call ends |
| 10 | when block markup exceeds the block parser's limits (nesting beyond 1024, or recovery of unclosed blocks that would repeat too much text), every block delimiter is neutralized (its `<` written as `&lt;`), then kses runs normally | parses it, with output that can grow quadratically | linear time; no unfiltered block attributes |
| 11 | with the block pre-filter on, a block delimiter that the filter did not process is neutralized the same way: (a) delimiters in the recovered text of unclosed blocks and after a closer that closes nothing, plain closers in that text included; (b) comments that kses rebuilds into a delimiter (for example `<!--\nwp:p {...} --->`); (c) comments that start like a delimiter but are not a complete delimiter on their own, such as `<!-- wp:more text -->` or `<!-- wp:p {"a":"x"}-->`, even when nothing later completes them; (d) closers with JSON (`<!-- /wp:p {"a":1} -->`) in classic content | leaves them live, some with unfiltered attributes | no unfiltered block attributes reach a renderer |
| 12 | above 32 `url()` or gradient removals in one declaration, matched spans are removed instead of every occurrence of each text, and the declaration is dropped if a removed text still occurs: some pathological style values that WordPress keeps are dropped | removes every occurrence with `str_replace` | linear time; fails closed |
| 13 | a `pre_kses` filter (`preFilter`) always runs after the default pre-filters | the block-attribute filter re-adds itself at the end of priority 10, so from the second kses call on, a host filter at priority 10 runs before it | fixed order, no global hook state |
| 14 | the attribute parser reads an unquoted value past `>` (`x=a>b c=d` gives `x` and `c`) | stops at `>` (`x=a` only) | unreachable: kses's tokenizer ends the attribute text at `>`, and `oneAttr` (whose text can contain `>`, as in `title=a>b c=d`) splits on `=` itself and never uses the parser |
| 15 | `Emails.isEmail` refuses a local part that ends in a line feed (`"a\n@b.co"`) | `is_email` accepts it, and `sanitize_email` then turns it into `a@b.co` | an address that changes when sanitized is not a valid address; pinned by `EmailsTest` |

## Native images

The two data tables the library reads from its class path
(`org/quarkword/lib/wpkses/wordpress-tables.txt` and `org/quarkword/lib/wpkses/html5-named-references.txt`)
are registered for GraalVM native images by the library itself, in
`src/main/resources/META-INF/native-image/org.quarkword.lib/quarkword-lib-wp-kses/resource-config.json`
(GraalVM's embedded reachability metadata, `\Q...\E` literal patterns). `native-image` reads
`META-INF/native-image/**/resource-config.json` from every jar on its class path, and Quarkus puts the
application's runtime dependency jars on that class path, so every application that depends on the library
gets the registration without a build step in an extension (Quarkus's `quarkus.native.exclude-config` exists
precisely to opt out of such embedded configurations). See GraalVM's "Reachability Metadata" guide
(https://www.graalvm.org/latest/reference-manual/native-image/metadata/, "Embedding a configuration file")
and the Quarkus guide "Tips for writing native applications"
(https://quarkus.io/guides/writing-native-applications-tips). Nothing else in the library needs native
configuration: no reflection, no proxies, no resource bundles.

## Parity testing

`mvn verify -Pwp-parity` (needs `php` 8.4 with the `pcntl` extension, and network) downloads the
pinned WordPress 7.1.3 files into the repository's `.cache/wp-source/` and compares, through
`testing/wp-oracle`: the data tables (`WpKsesTablesParityTest`), every reference example in
`src/test/resources/examples/` (WordPress must still give the recorded value), the ruling and edge cases
(`wp-parity-cases.json`), the XSS corpus (`xss-corpus.json`) in three settings, and fixed-seed
generated inputs for every function, in bare and WordPress mode (`WpKsesParityTest`). WordPress cases
that run longer than 2 seconds (difference 9) are stopped with `pcntl_alarm`.

Data that comes from WordPress is regenerated, then reviewed as a diff, after a WordPress bump:

- `src/main/resources/org/quarkword/lib/wpkses/wordpress-tables.txt`:
  `php src/test/php/export-tables.php <wordpress-src-dir>`
- `src/test/resources/examples/*.json`:
  `php src/test/php/kses-examples.php <wordpress-src-dir> src/test/resources/examples` (needs `iconv`)
- `src/main/resources/org/quarkword/lib/wpkses/html5-named-references.txt`:
  `php src/test/php/export-html5-references.php <wordpress-src-dir>` (needs `iconv`)

`<wordpress-src-dir>` is the repository's `.cache/wp-source/7.1.3` after a parity run.

## Source policy

Written from a description of WordPress's observable behaviour, WordPress's output and the HTML5
specification. WordPress PHP was read to understand that behaviour and runs only as a test oracle; no
WordPress code is copied (QUARKWORD-SPEC.md §13). The tag-stripping state machine inside `stripAllTags` reproduces
the behaviour of PHP's own C `strip_tags` function (PHP License), which WordPress calls; it is not WordPress code.
