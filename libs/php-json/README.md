# quarkword-lib-php-json

PHP's `json_encode` and `json_decode($text, true)` for plain Java, as WordPress calls them, with PHP 8.4's output:
the flags WordPress passes, PHP's float texts, PHP's depth limits and error messages, and PHP's view of a decoded value
(an object whose keys are `"0"` to `"n-1"` in order is a list, an empty object is an empty array). The theme.json
library encodes and decodes through it, and the block renderer encodes through it.
Every entry point runs without regular expressions, and the decoder reads text of any depth without recursion.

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
  <artifactId>quarkword-lib-php-json</artifactId>
</dependency>
```

Package `org.quarkword.lib.phpjson`, automatic module name `org.quarkword.lib.phpjson`. Java 21. The one dependency,
`jackson-databind`, is optional: `PhpJson`'s `encode`, `decode` and `isList` take and give Jackson `JsonNode`s, so a
caller of those declares Jackson itself; `PhpJsonText` and `PhpNumbers` use no Jackson type and run without it.

## Usage

```java
Optional<String> json = PhpJson.encode(value, EnumSet.of(PhpJson.Flag.UNESCAPED_SLASHES, PhpJson.Flag.HEX_TAG));
PhpJson.Decoded decoded = PhpJson.decode(text); // value, or json_last_error_msg()'s text
String cast = PhpNumbers.stringCast(1e25);      // "1.0E+25"
```

An empty `encode` result is PHP's `false`.

## WordPress mapping

| QuarkWord | PHP and WordPress |
|---|---|
| `PhpJson.encode(value, flags)`, `Flag` | `json_encode($value, $flags)` as WordPress calls it, with any of `JSON_UNESCAPED_SLASHES`, `JSON_HEX_TAG` and `JSON_HEX_AMP` (`false` as empty) |
| `PhpJson.decode(text)`, `Decoded`, `DEPTH` | `json_decode($text, true)` with the default depth 512, and `json_last_error_msg()` |
| `PhpJson.isList(value)` | `array_is_list` |
| `PhpJsonText.appendString`, `appendFloat` | a string and a float as `json_encode` writes them, for writers of other value trees |
| `PhpNumbers.jsonFloat(d)`, `stringCast(d)` | a float in `json_encode` (`serialize_precision` -1) and as `(string) $d` (`precision` 14) |

## Behavior worth knowing

- **Values as PHP holds them.** A value is read as `json_decode($text, true)` gives it: an object is a PHP array, so
  one whose keys are `"0"`, `"1"`, ... in order is written as a list and an empty object as `[]`; other keys keep
  their order; an integer beyond 64 bits is the float PHP reads it as.
- **Escapes.** By default `/` is written as `\/`, every character outside ASCII as the six-character escape of its
  code point with lower-case hex digits (a pair for a character outside the basic plane), controls as `\b`, `\f`, `\n`,
  `\r`, `\t` or such an escape; `JSON_HEX_TAG` and `JSON_HEX_AMP` write `<`, `>` and `&` with upper-case digits.
- **Floats.** `json_encode` writes the shortest digits that read back as the same float (`2.0` as `2`, `-0.0` as `-0`,
  `1e25` as `1.0e+25`); the `(string)` cast writes 14 significant digits (`1.0E+25`, `0.33333333333333`, `NAN`, `INF`).
- **Failures.** `encode` is empty where PHP gives `false`: NaN, an infinity, or more than 512 nested containers.
  `decode` refuses 512 nested containers, a lone surrogate escape, a byte order mark and controls inside strings, with
  PHP's messages; `1e999` decodes as infinity and `-0` as the integer 0.

## Differences from WordPress

`src/test/resources/wp-parity-skip.txt` lists each row, and `KnownDifferenceLabelsTest` checks that the two list the
same rows. No oracle case can show D1, so it is a `none` line.

| Label | QuarkWord | PHP and WordPress | Reason |
|---|---|---|---|
| D1 | strings are Java strings: invalid UTF-8 cannot reach the library, and a lone surrogate is written as its escape; `decode` keeps a raw lone surrogate in its input, where PHP's `json_decode` of invalid UTF-8 returns `NULL` with "Malformed UTF-8 characters, possibly incorrectly encoded" | strings are bytes: a PHP string cannot hold a lone surrogate, and `json_encode` fails on invalid UTF-8 | Java strings |

## Thread safety

The library is stateless: static methods only, no static mutable state. `Decoded` is an immutable record; a decoded
tree belongs to the caller.

## Performance and safety

- No `java.util.regex` in the main code (a test enforces it): hand-written scanners.
- Encoding and decoding are linear in the text. The decoder keeps its open containers on a heap stack, so no input
  can overflow the thread's stack; the writer nests at most 512 calls deep, where PHP stops too.

## Parity testing

`mvn verify -Pwp-parity` (needs `php` 8.4) compares `json_encode` of every value of the unit tests under every set of
the three flags, and `json_decode` with `json_last_error_msg()` on every text of the decode tests, with PHP run through
`src/test/php/json-driver.php` (testing/wp-oracle, plain PHP without WordPress). The run ends with a line such as
`lib-php-json parity: 177 cases, 226 comparisons, 0 differences; json_encode 128, json_decode 49`.

## Source policy

Written from a prose description of PHP's and WordPress's observable behavior and from their output. PHP runs as a
test oracle; no PHP or WordPress code, regular expression or comment is copied (QUARKWORD-SPEC.md §13).
