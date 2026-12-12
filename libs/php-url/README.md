# quarkword-lib-php-url

PHP's URL functions and WordPress's query-argument and pagination helpers for plain Java, with the output of PHP 8.4
and WordPress 7.1.3: `parse_url`, `parse_str`, `urlencode`, `rawurlencode`, `urldecode`, `rawurldecode`, and
WordPress's `build_query`, `urlencode_deep`, `rawurlencode_deep`, `add_query_arg`, `remove_query_arg`,
`trailingslashit`, `untrailingslashit`, `get_pagenum_link` and `paginate_links`. Stateless, thread-safe, no regular
expressions. Its one dependency is `quarkword-lib-wp-kses`, for `esc_url` and `esc_attr`.

## Coordinates

```xml
<dependencyManagement>
  <dependencies>
    <dependency>
      <groupId>org.quarkword</groupId>
      <artifactId>quarkword-bom</artifactId>
      <version>${quarkword.version}</version>
      <type>pom</type>
      <scope>import</scope>
    </dependency>
  </dependencies>
</dependencyManagement>

<dependency>
  <groupId>org.quarkword.lib</groupId>
  <artifactId>quarkword-lib-php-url</artifactId>
</dependency>
```

## Usage

```java
import org.quarkword.lib.phpurl.*;

PhpUrls.parseUrl("HTTP://Ex.com/a?q#f");                  // scheme "HTTP", host "Ex.com", path "/a", query "q", ...
PhpUrls.parseStr("a[]=1&a[]=2&b.c=3");                    // {a={0=1, 1=2}, b_c=3}
PhpUrls.addQueryArg("a", "b", "/x#f");                    // "/x?a=b#f"
PhpUrls.removeQueryArg(List.of("p", "post_type"), "p=1&post_type=book&x=1");   // "x=1"
PhpUrls.rawurlencode(PhpUrls.bytes("é"));                 // "%C3%A9"

// get_pagenum_link(2) for the current request
PagenumLinks.link("http://example.org", "/category/news/?x=1", "/%category%/%postname%/", 2, true);
// "http://example.org/category/news/page/2/?x=1"

// paginate_links with WordPress's defaults for that request
String here = PagenumLinks.link("http://example.org", "/category/news/?x=1", "/%category%/%postname%/", 1, true);
PaginateLinks.render(PaginateArgs.forRequest(here, "/%category%/%postname%/", 11, 2).withMidSize(1));

// paginate_links for a custom query's page key, with explicit base and format
PaginateLinks.pages(PaginateArgs.defaults("%_%", "?query-1-page=%#%", 4, 2)
        .withPrevNext(false)
        .withAddArgs(Map.of("cst", ""))
        .withPagenumLink(here));
```

### Byte strings

PHP strings are bytes. `PhpUrls` works on byte strings: Java strings with one `char` (0 to 255) per byte.
`PhpUrls.bytes` turns Java text into its UTF-8 bytes and `PhpUrls.text` reads bytes back as UTF-8. A `char` above
255 in an argument is not a byte, so it is read as its UTF-8 bytes: `rawurlencode("☃")` is `%E2%98%83`, while `"é"`
(U+00E9, which is also a byte value) must go through `bytes` to be encoded as `%C3%A9`.

`PagenumLinks` and `PaginateLinks` take and return Java text.

### What callers pass

- `PagenumLinks.link` takes the request URI as the client sent it. WordPress's own `REQUEST_URI` has passed through
  its magic quotes, which put a backslash before quotes; that step belongs to the caller, not to this library.
- `PaginateArgs.pagenumLink` is what `get_pagenum_link()` gives for the current request. `paginate_links` adds that
  request's query arguments to every link (except those its `format` sets), so a renderer on a request passes it; it
  is empty when there is no request.
- `PaginateArgs` takes `total` and `current` as numbers: WordPress's `(int)` casts and its reading of the main query
  are the caller's.

## Behaviour

`parse_url` follows PHP 8.4's parser:
- `host:port[/path]` reads as a host and a port when the colon comes before any `?` and `#`, even when the text
  before it cannot be a scheme;
- `//host` is a host without a scheme, and `file:///c:/x` keeps the drive letter in the path;
- a port is read as C's `strtol` reads at most five characters;
- control characters in the parts read as `_`;
- PHP's `false` (no host after `//`, a bad port) is `Optional.empty()`.

`parse_str` and the form reader follow PHP's `max_input_vars` (1000) and `max_input_nesting_level` (64), name
mangling (spaces and dots, an unmatched bracket and what follows it), next free index, and NUL bytes (a raw NUL ends
a query string, a decoded one ends a name). The brackets of a name are walked in order: an append that finds its
index taken drops the pair before a nesting level beyond the limit is noticed.

`add_query_arg` sets the fragment and an `http://` or `https://` prefix aside (the prefix is written back in lower
case), re-encodes the query it parses, and writes the new arguments as they are given.

`get_pagenum_link` builds from the request's own URI, as WordPress does. In a REST request it therefore points at the
REST route, not at the home page.

`paginate_links` runs in time proportional to what it prints: without `showAll`, at most
`2 × endSize + 2 × midSize + 5` items, so with small mid and end sizes a million pages print the same few items as
ten. Sizes near `Integer.MAX_VALUE` with a large `total` print (and allocate) that many items, as in WordPress: a
caller that takes the sizes from untrusted input bounds them first. Its default `base` and `format`
(`PaginateArgs.forRequest`) follow the permalink structure: with trailing slashes the base ends in a slash and the
page part is `page/N/`; without them the base has none and the page part is `/page/N`.

## Performance and safety

Every function reads its input once, in time and memory linear in its length; `paginate_links` is linear in the
items it prints, so its caller bounds `midSize` and `endSize` (or `total`) when they come from untrusted input.
`HostileUrlTest` bounds time and allocation for:
- a one-megabyte query string, URL and request URI;
- names with 10,000 brackets;
- 100,000 separators and 100,000 keys;
- a 10,000-page list with `showAll`;
- the largest and smallest page numbers and sizes.

## Differences from WordPress

`src/test/resources/wp-parity-skip.txt` lists each row, and `KnownDifferenceLabelsTest` checks that the two list the
same rows. No oracle case can show these rows, so each is a `none` line.

| Label | QuarkWord | WordPress | Reason |
|---|---|---|---|
| D1 | no filters run (`paginate_links`, `paginate_links_output`, `get_pagenum_link`, `user_trailingslashit`, `wp_parse_str`, `home_url`) | applies each filter | a plain library has no hooks; a caller that needs one applies it to the result |
| D2 | page numbers are grouped as en_US writes them (`1,000`) | uses the site locale's thousands separator | 1.0 ships en_US |
| D3 | PHP's ini settings are their defaults: `max_input_vars` 1000, `max_input_nesting_level` 64, `arg_separator.input` `&` | a site may change them in `php.ini` | there is no `php.ini` |
| D4 | `get_pagenum_link` builds the front-end form | uses the plain form (`?paged=N`) on admin requests | the library serves the front end and REST renders |
| D5 | `get_pagenum_link` splits a request's query string of any length off its path, in linear time | under a permalink structure, a query string of about 1,000,000 bytes or more makes its match give up (PCRE's backtrack limit): the query stays in the path and a trailing slash is written after it (`/?x=…b/`) | linear time on any input; the front end refuses request lines that long before any block renders |

## Parity testing

`mvn verify -Pwp-parity` needs `php` 8.4 and network. It downloads the pinned WordPress 7.1.3 files into
`.cache/wp-source/` and compares, on at least 2,000 generated cases for each of `parse_url`, `parse_str`,
`add_query_arg` and `paginate_links`, and more for the rest:
- URLs built from the pieces PHP's parser decides on (colons, slashes, brackets, ports, signs, control characters,
  bytes above 127);
- query strings with nested, unmatched, numeric and over-deep names, NUL bytes and more pairs than PHP reads;
- URIs with and without schemes, queries and fragments, encoded and multibyte text, and argument arrays with null,
  false, numbers and nested arrays;
- character references for `html_entity_decode`;
- request URIs for every permalink kind, home URLs with paths, and `paginate_links` argument sets.

See `testing/wp-oracle`.

## Source policy

WordPress PHP is run as a test oracle and was never copied into this library; the behaviour comes from documented
behaviour and recorded runs.

## Licence

Apache License 2.0.
