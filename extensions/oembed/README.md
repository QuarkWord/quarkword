# QuarkWord oEmbed

WordPress's oEmbed consumer for QuarkWord, shared by the REST oEmbed proxy (rest-wp-v2's `/oembed/1.0/proxy`) and the
content renderer's embeds: the registry of allow-listed providers, the provider exchange over the outbound module's
safe fetcher, the embed HTML WordPress builds from a provider's answer (rebuilt by type, titled, filtered for an
untrusted provider, stripped of newlines) and WordPress's embed handlers for audio, video and YouTube embed URLs. It
stands for WordPress's `WP_oEmbed::get_html` without discovery.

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
  <groupId>org.quarkword</groupId>
  <artifactId>quarkword-oembed</artifactId>
</dependency>
```

The extension (capability `org.quarkword.oembed`) brings `quarkword-core` (for its configuration keys only),
`quarkword-outbound` (the safe fetcher, see `extensions/outbound/README.md`), `quarkword-lib-wp-kses` (the untrusted
filter's sanitizing and esc_url) and `quarkus-jackson`. Everything lives in `org.quarkword.oembed`.

## Usage

Inject `OEmbed`:

```java
@Inject
OEmbed oembed;

Optional<ObjectNode> data = oembed.data("https://www.youtube.com/watch?v=x", 600, 750);
Optional<String> html = oembed.html("https://www.youtube.com/watch?v=x", 600, 750);
```

- `Optional<ObjectNode> data(String url, long width, long height)` asks the first provider whose scheme matches `url`
  (configured providers first, then the snapshot) with `maxwidth` `width` and `maxheight` `height`, and answers the
  provider's object, its members as received, with `html` replaced in place: built by type (a `photo` as a link around
  the image, a `video` or `rich` answer's own `html`, a `link` as a titled link), for a video or rich answer the title
  put into every iframe and, unless the provider is trusted, WordPress's filter for untrusted providers (one iframe,
  a blockquote only when it opens the sanitized HTML, a fresh secret on both, the sandbox attributes), then newlines
  stripped outside `pre` elements. `html` is `false` when no HTML can be built or the filter keeps none. Empty when no
  provider matches, or the exchange fails, or the answer is not a JSON object. Nothing is cached here.
- `Optional<String> html(String url, long width, long height)` is `data(...)`'s `html` when it is a non-empty string.
- `EmbedHandlers.match(url, width, height)` is WordPress's embed handlers, for a caller to try when no provider
  answered: a YouTube `/v/` or `/embed/` URL gives its watch URL (`YouTube`), an audio or video file URL the shortcode
  text the handlers answer with (`Shortcode`).
- `boolean hasProvider(String url)` is whether a provider's scheme matches `url`, so that `data` would ask it.
- `EmbedHandlers.matchInContent(url, width, height)` is the same handlers as the content's `[embed]` shortcode runs
  them, before any provider: the leftmost YouTube `/v/` or `/embed/` URL anywhere in the text gives its watch URL with
  the id URL-encoded (PHP's `urlencode`); an audio or video file URL (one final line feed allowed) gives the shortcode
  text with the URL escaped for display (`esc_url`), the video's `width` and `height` when both are given.
- `OEmbedProviders` (`find(url)`, `trusted(name)`, `of(...)` for a registry outside the container), `OEmbedFetch`
  (`fetch(endpoint, url, maxwidth, maxheight)`), `OEmbedHtml` (`build`, `titled`, `untrusted`, `stripNewlines`),
  `OEmbedSecrets` (`next()`, ten characters `a-zA-Z0-9`) and `WildcardScheme` are the steps, public for callers that
  need one of them alone.

The registry is built while the application starts, so a misconfiguration refuses the start.

## Configuration

| Key | Default | Meaning |
|---|---|---|
| `quarkword.oembed.registry` | `true` | Whether the bundled snapshot of the oembed.com provider registry (`providers.json`, 400 providers, fetched on 2026-11-12 by `extensions/oembed/scripts/refresh-oembed-providers.sh`, which also records the date in `providers.LICENSE` beside it, MIT) is used, after the configured providers. |
| `quarkword.oembed.provider-endpoints."<name>"` | none | A configured provider's oEmbed endpoint URL; `{format}` in it stands for `json`. A name present in the snapshot (`provider_name`) replaces that provider; configured providers are tried before the snapshot's, in name order. A name given here without `provider-schemes` fails the start. |
| `quarkword.oembed.provider-schemes."<name>"` | none | The same provider's URL schemes, comma-separated (a comma inside a scheme escaped `\,`): wildcard schemes as the registry writes them, `*` standing for one or more characters, matched ignoring ASCII case, a leading `http://` also matching `https://`. A name given here without `provider-endpoints` fails the start. |
| `quarkword.oembed.trusted-providers` | none | Provider names whose `html` is passed on unfiltered (titled and newline-stripped only); every other provider's goes through WordPress's filter for untrusted providers (D1). A name that is neither a configured provider nor a snapshot provider in use fails the start. WordPress trusts the 55 providers of its own list; QuarkWord trusts none by default. |
| `quarkword.oembed.max-response-size` | `1M` | The most bytes a provider's answer may have; a larger one is a failure (the REST proxy answers 404 `oembed_invalid_url`). |
| `quarkword.oembed.timeout` | `5s` | How long one provider exchange may take, redirects and body included. |
| `quarkword.oembed.default-width` | `600` | The `maxwidth` sent to a provider when the request names none, or zero (a non-numeric value reads as zero). |
| `quarkword.oembed.default-height` | `750` | The `maxheight` sent to a provider when the request names none, or zero. |

The `quarkword.oembed.*` keys are checked at start-up with the other `quarkword.*` keys: an unknown key fails the start.

## Native image

`OEmbedProcessor` registers `providers.json` and `providers.LICENSE` as native-image resources; the registry reads the
snapshot while the application starts. The REST integration tests (`integration-tests/rest-wp-v2`, the oEmbed proxy
and the embed cache) run in the native job of CI.

## Security notes

- Every exchange goes through the outbound module's safe fetcher: public addresses only, the connection pinned to the
  checked address, every redirect checked again, `max-response-size` and `timeout` enforced.
- Only allow-listed providers are asked (D1); the page a URL names is never fetched, so content cannot make the server
  request an arbitrary page (WordPress's discovery does). blocks-render asks while rendering, for anonymous visitors
  too, at most `quarkword.blocks-render.embed.max-fetches` exchanges per request, and caches each answer in the post's
  meta (blocks-render README, "Embeds" and Security notes).
- HTML of a provider not named in `trusted-providers` is reduced to one sandboxed iframe (or a blockquote) by
  WordPress's filter for untrusted providers, with fresh secrets.

## Testing

`OEmbedTest`, `OEmbedHtmlTest`, `OEmbedProvidersTest`, `EmbedHandlersTest` and `WildcardSchemeTest` pin WordPress's
values (recorded with php on WordPress 7.1.3). The REST proxy is compared with WordPress in rest-wp-v2's parity tier,
and the content's `[embed]` and autoembed in blocks-render's (`render-parity-cases.json`, canned provider answers, and
the generated `the_content` and `page` families).

## Differences

| # | Difference |
|---|---|
| D1 | The provider list (rest-wp-v2 D55 states it for the proxy): only allow-listed providers are asked, the configured ones (`quarkword.oembed.provider-endpoints.<name>` with `provider-schemes.<name>`, tried first, one named like a snapshot provider replacing it) and the bundled snapshot of the oembed.com provider registry (`providers.json`, about 400 providers with wildcard schemes, fetched on 2026-11-12 by `extensions/oembed/scripts/refresh-oembed-providers.sh`; MIT, its licence beside it; off with `quarkword.oembed.registry=false`). WordPress asks its own 55 providers and then discovers an endpoint on any other page; QuarkWord never discovers, so a URL no provider matches has no data. Every provider's `html` goes through WordPress's filter for untrusted providers unless the provider is named in `quarkword.oembed.trusted-providers`; WordPress trusts its 55. The filter finds the iframe whatever the case of its tag (`<IFRAME>` is kept and sandboxed, where WordPress's case-sensitive extraction answers `html: false`). A provider's 501 is a failure (WordPress retries with XML). |

## Source policy

Written from a prose description of WordPress's observable behavior and from WordPress's output. WordPress PHP
was read to understand that behavior and runs as a test oracle; no WordPress code, regular expression or
comment is copied (QUARKWORD-SPEC.md §13).
