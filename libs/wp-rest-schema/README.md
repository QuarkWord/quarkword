# quarkword-lib-wp-rest-schema

WordPress's REST schema validator and sanitizer for plain Java: `rest_validate_value_from_schema`, the check
WordPress's REST API runs on every request argument and the block editor's renderer runs on every block attribute,
and `rest_sanitize_value_from_schema`, the conversion that follows it, with the answers of WordPress 7.1.3, odd cases
included: valid, or the first error with WordPress's code, English message and data; the sanitized value, or
WordPress's error. One implementation for every caller: the REST API (`quarkword-rest-wp-v2`) validates and sanitizes
through it, and the block render pipeline (`quarkword-blocks-render`) validates through it. Stateless and thread-safe, no regular expressions, linear in
the value. Dependencies: Jackson (values and schemas are `JsonNode`s), `quarkword-lib-wp-kses` (the format
sanitisers the enum comparison uses) and `quarkword-lib-php-serialize` (PHP's float printing).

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
  <artifactId>quarkword-lib-wp-rest-schema</artifactId>
</dependency>
```

## Usage

```java
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Optional;
import org.quarkword.lib.wprestschema.*;

ObjectMapper json = new ObjectMapper();
JsonNode schema = json.readTree("""
        {"type": "object", "properties": {
            "per_page": {"type": "integer", "minimum": 1, "maximum": 100},
            "status": {"type": "array", "items": {"type": "string", "enum": ["publish", "draft"]}}}}""");

Optional<SchemaError> error = RestSchema.validate(json.readTree("{\"per_page\": \"0\"}"), schema, "query");
error.get().code();      // "rest_out_of_bounds"
error.get().message();   // "query[per_page] must be between 1 (inclusive) and 100 (inclusive)"

error = RestSchema.validate(json.readTree("{\"status\": \"publish,trash\"}"), schema, "query");
error.get().message();   // "query[status][1] is not one of publish and draft."

RestSchema.isValid(json.readTree("\"7\""), json.readTree("{\"type\": \"integer\"}"));   // true: validated, not changed

Sanitized sanitized = RestSchema.sanitize(json.readTree("{\"per_page\": \"20\", \"status\": \"publish,draft\"}"), schema);
sanitized.value();       // {"per_page":20,"status":["publish","draft"]}
sanitized = RestSchema.sanitize(json.readTree("[\"1\", \"01\"]"),
        json.readTree("{\"type\": \"array\", \"items\": {\"type\": \"integer\"}, \"uniqueItems\": true}"), "ids");
sanitized.error().get().message();   // "ids has duplicate items."
```

## WordPress mapping

| QuarkWord | WordPress |
|---|---|
| `RestSchema.validate(value, schema, param)` | `rest_validate_value_from_schema($value, $args, $param)` |
| `RestSchema.isValid(value, schema)` | `! is_wp_error( rest_validate_value_from_schema(...) )` |
| `RestSchema.sanitize(value, schema[, param])` | `rest_sanitize_value_from_schema($value, $args, $param)` |
| `Sanitized.value()`, `error()` | the sanitized value (a `WP_Error` as WordPress's JSON of it), or the `WP_Error` |
| `SchemaError.code()`, `message()`, `data()` | the `WP_Error`'s code, message and data |
| `RestSchema.matchingType(value, types)` | `rest_handle_multi_type_schema` |
| `RestSchema.arrayItems(value)` | the values of `rest_sanitize_array` |
| `RestSchema.hasUniqueItems(items)` | `rest_validate_array_contains_unique_items` |
| `PhpNumeric.isNumeric(text)` | PHP's `is_numeric` on a string |

## Behavior worth knowing

- Values are decoded JSON, as WordPress decodes a JSON request body: an object is a PHP array, so `[1]` and `{"0":1}`
  are the same value and `{}` is an empty list; an integer beyond 64 bits is a float. Values are validated, never
  changed: `"7"` is a valid `integer` and stays a string (sanitising is the caller's next step).
- The order is WordPress's: `anyOf`, then `oneOf` (each sub-schema inherits the parent's `type` when it has none; a
  parent without a type takes the match's), then the type with its keywords (numbers: `multipleOf`, then the bounds,
  and for `integer` the whole-number check last; strings: the lengths; arrays: each item, the counts, uniqueness;
  objects: the required properties, each property in the value's order, the counts), then `enum`, then the format.
  The first failure is the answer, named after the value's path (`p[0]`, `p[key]`).
- Types: a numeric string fits `integer` and `number`; `"true"`, `"false"`, `"1"`, `"0"` in any case and the
  integers 0 and 1 fit `boolean`; any list or map and `""` fit `object`; a list, a map with only PHP integer keys and
  any scalar (read as a comma or white-space separated list) fit `array`. A list of types takes the first one the
  value fits; when none fits, a listed name that is not built in accepts the value. Any other type name, and no type
  at all, accepts everything.
- Bound keywords compare as PHP compares: `"5"` is the number 5, a boolean bound compares as a boolean (`minimum:
  true` refuses only 0), a string bound that is not numeric compares as a string, and an array bound is greater
  than any number. Messages print a bound as PHP's `%d` does (`5.5` as 5, `1e20` as 7766279631452241920) and a
  count bound as `number_format_i18n` does (`1,000`, `2.5` as 3), choosing `item` or `items` by the bound's integer.
  `multipleOf` is PHP's `fmod`: `0` refuses every number, `1.0` is not a multiple of `0.1`.
- `enum`, when not PHP-empty, compares the value converted to the resolved type and sanitised by its format
  (`sanitize_text_field` for `text-field`, `date-time`, `email`, `ip` and `uuid`; `sanitize_textarea_field`,
  `sanitize_hex_color`, `esc_url_raw` for `uri`) with each listed value (a map's values count), numbers by value and
  arrays key by key. A non-empty `enum` that is not a list refuses everything with `p is not one of ` (WordPress's
  message for an empty list). The message prints strings, numbers and booleans as PHP casts them and null and arrays
  as `wp_json_encode` writes them.
- Formats are checked for a string and for a value without a built-in type: `hex-color` (`#` and 3 or 6 hex
  digits), `date-time` (`rest_parse_date`'s shape, then what `strtotime` takes), `email` (`is_email`), `ip` (IPv4 or
  IPv6), `uuid`. A `$`-anchored pattern in WordPress also matches before one final line feed, so `"#fff\n"` is a valid
  hex colour.
- Formats are named by a string; `format: true` is `hex-color` (PHP's `switch` compares loosely), for the check and
  for the sanitizing.
- `anyOf` and `oneOf` failures are WordPress's: the only failing sub-schema's error as the reason (named by its
  `title` when it has one, with its `position`), else the only one that is not the value's own type error, else, for
  object sub-schemas, the one that declares most of the value's keys, else every sub-schema's title, or a message
  without titles when one has none. Several `oneOf` matches give `rest_one_of_multiple_matches` with their positions.

## Sanitizing

`RestSchema.sanitize` is WordPress's conversion of a value for its schema, which WordPress's REST API runs after the
check (callers validate first, as WordPress's do; the value given is never changed):

- `anyOf`, then `oneOf`: the matching sub-schema sanitizes the value first and gives the parent its type when the
  parent has none; no match (or several for `oneOf`) is the answer, WordPress's error.
- The type: a list of types takes the first one the value fits as the check does (none of the built-in names fits:
  null; only names that are not built in: the value is kept). `array` re-indexes the items (a scalar is split as a
  comma or white-space separated list of strings, anything else is empty), sanitizes each by a non-empty `items`,
  and answers `rest_duplicate_items` when the sanitized items repeat under `uniqueItems` (`["1", "01"]` as integers);
  `object` keeps its keys in order, sanitizes each declared property and each other one by an `additionalProperties`
  schema, and drops the others under `additionalProperties: false` (`""` and any other scalar give `{}`); `null`,
  `integer` (PHP's `(int)`: integer strings saturate at the 64-bit limits, floats wrap), `number` and `boolean` (the
  strings `false` and `0` in any case are false) cast as PHP casts; `default` is not applied.
- For a string, a missing type or a type that is not built in, the format sanitizes the value: `hex-color` keeps a
  colour (or `""`), `text-field`, `date-time`, `email`, `ip` and `uuid` are `sanitize_text_field` (`""` for a list or
  a map), `textarea-field` is `sanitize_textarea_field`, `uri` is `esc_url_raw`; then a string is PHP's string cast
  (`Array` for a list) and any other value is kept.
- An error from a nested call stays where WordPress leaves it, as WordPress's JSON encoder writes a `WP_Error`:
  `[["1", "01"]]` under nested `uniqueItems` answers
  `[{"errors": {"rest_duplicate_items": ["p[0] has duplicate items."]}, "error_data": []}]`. Where the matched
  sub-schema of `anyOf` or `oneOf` answers an error, the parent's type then casts it as PHP casts an object (an `array`
  or `object` parent gives an empty one).

## Differences from WordPress

| Item | WordPress | QuarkWord | Why |
|---|---|---|---|
| D1 `pattern` and `patternProperties` | runs them with `preg_match`: `rest_invalid_pattern` for a string that does not match; a property a pattern matches is validated and sanitized with that pattern's schema, one it does not match may be an additional property | never refuses a string for its pattern; a property of a schema with `patternProperties` is accepted unchecked and kept as it is when sanitized, unless `properties` declares it (and never counts as an additional property) | no regular expressions on values; callers that need patterns refuse them at registration (rest-wp-v2 does) |
| D2 values and schemas WordPress stops on with a PHP error | a format check (`hex-color`, `date-time`, `email`) on a list or a map, `ip` on any value that is not a string, the enum comparison's `sanitize_hex_color` or `esc_url_raw` of a list or a map, a `multipleOf` that is not a number, a length or count bound that is not numeric when the check fails, a string where a schema belongs (the schema, an `items`, a property's schema, an `anyOf` or `oneOf` entry), a number or `true` as an `anyOf` or `oneOf` entry under a typed parent, a list inside a type list: a `TypeError` or `Error`, so the request fails with a 500 | refuses the value: with the format's error, `rest_not_in_enum`, `rest_invalid_multiple` or the count error (the bound printed as its integer), and `rest_invalid_schema` (`<param> cannot be validated: its schema is not valid.`) for the schema shapes; the sanitizing answers an error where WordPress's stops (`rest_invalid_type` "`<param>` is not of type string." for `hex-color` or `uri` given a list or a map, `rest_invalid_schema` for a string where a schema belongs) | PHP fatal errors are not copied |

The cases of D1 are listed in `src/test/resources/wp-parity-skip.txt` and, for the sanitizing,
`wp-parity-sanitize-skip.txt`; the parity tier checks D2's cases as "refused where WordPress stops" (aspect `fatal`).

## Performance and safety

- No `java.util.regex` anywhere in the main code (a test enforces this): the formats are hand-written scanners and
  numeric strings are read in one pass.
- Linear in the value for a given schema: `uniqueItems` hashes each item's stabilised form once, a scalar is split as
  a list in one pass, and integer strings of any length are compared and converted without big-number arithmetic.
  As in WordPress, an `enum` under `anyOf` or `oneOf` validates the value again to sanitise it, so nested combining
  keywords with enums double the work per level; schemas come from code and block types, not from requests.
- Hostile-input tests run within 10 seconds and allocate less than 200 bytes per input character plus 10 MB, with
  WordPress's exact answers: 1 MB strings (a format, a length, an enum), a 1 MB integer string, 100,000-item lists
  with and without a duplicate, a 300,000-item comma list, a 100,000-key object, a 100,000-value enum, values and
  schemas nested 500 levels, 1,000 `anyOf` entries and `anyOf` nested 8 levels with enums.
- No recursion on the Java stack: the validation and the sanitizing walk the value and the schema with a stack of
  their own (so do the uniqueness and enum comparisons), so a value or a schema nested as deep as Jackson's default
  parser reads (1,000 levels; WordPress's JSON decoding stops at 512) is answered on a thread with a 1 MB stack, as
  a test checks.

## Parity testing

`mvn verify -Pwp-parity` (needs `php` 8.4 and network) downloads the pinned WordPress 7.1.3 files into
`.cache/wp-source/` and compares every answer (valid, or code, message and data) with WordPress's
`rest_validate_value_from_schema` on the cases of `src/test/resources/wp-parity-cases.json` (about 14,900 value and
schema pairs from the render pipeline's validator fuzzing and hand-written edges, WordPress's answers recorded, also
checked without `php` in the normal build), on the hostile inputs and on 6,000 generated pairs. Mismatches are written
to `target/wp-parity-failures.json`; the run also fails below a pinned minimum number of comparisons. The run ends with
a line such as `lib-wp-rest-schema parity: 20966 cases, 35909 comparisons, 0 differences`. The sanitizing has its own
family (`RestSchemaSanitizeParityTest`): every pair of the case file, the hostile inputs and 6,000 generated pairs
(every type and format, `anyOf`/`oneOf`, nested lists and maps, `additionalProperties`, `uniqueItems`, `default`)
against WordPress's `rest_sanitize_value_from_schema`, the value compared as PHP holds it (keys, integers, floats and
text exact); it ends with `lib-wp-rest-schema sanitize parity: 20966 cases, 20964 comparisons, 0 differences` and
writes its mismatches to `target/wp-parity-sanitize-failures.json`. In CI the parity step also
fails when the parity test did not run or was skipped (`.github/scripts/require-tests-ran.sh`). See
`testing/wp-oracle`.

## Source policy

Written from WordPress's observable behavior: every answer, message and edge above comes from php runs of
WordPress's own function. WordPress PHP runs as a test oracle; no WordPress code, regular expression or comment is
copied (QUARKWORD-SPEC.md §13).
