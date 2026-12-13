package org.quarkword.lib.phpurl;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Supplier;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.quarkword.testing.gen.Gen;
import org.quarkword.testing.wporacle.GeneratedCases;
import org.quarkword.testing.wporacle.ParityRun;
import org.quarkword.testing.wporacle.ParitySkipList;
import org.quarkword.testing.wporacle.PhpOracle;
import org.quarkword.testing.wporacle.PhpTree;
import org.quarkword.testing.wporacle.WordPressRelease;
import org.quarkword.testing.wporacle.WordPressSources;

/**
 * Compares this library with PHP 8.4's {@code parse_url}, {@code parse_str}, {@code urlencode},
 * {@code rawurlencode}, {@code urldecode}, {@code rawurldecode} and {@code html_entity_decode}, and WordPress
 * 7.1.3's {@code build_query}, {@code add_query_arg}, {@code remove_query_arg}, {@code get_pagenum_link} and
 * {@code paginate_links} (testing/wp-oracle), on generated inputs: URLs built from the pieces PHP's parser decides on,
 * query strings with nested, unmatched, numeric and over-deep names and more pairs than PHP reads, URIs with and
 * without schemes, queries and fragments, encoded and multibyte text, request URIs for every permalink kind, and
 * paginate_links argument sets. Active only with {@code -Pwp-parity}.
 *
 * <p>Values are compared as PHP values: byte strings, arrays with PHP's integer and string keys in order, null and
 * false.
 */
@EnabledIfSystemProperty(named = "wp.version", matches = ".+")
class PhpUrlParityTest {

    static final Path DRIVER = Path.of("src/test/php/url-driver.php");
    static final Path SKIPS = Path.of("src/test/resources/wp-parity-skip.txt");
    static final Path FAILURES = Path.of("target/wp-parity-failures.json");
    static final Path MISMATCHES = Path.of("target/wp-parity-differences.txt");
    static final String[] WORDPRESS_FILES = {
        "wp-includes/functions.php",
        "wp-includes/formatting.php",
        "wp-includes/kses.php",
        "wp-includes/compat.php",
        "wp-includes/compat-utf8.php",
        "wp-includes/class-wp-token-map.php",
        "wp-includes/html-api/html5-named-character-references.php",
        "wp-includes/html-api/class-wp-html-attribute-token.php",
        "wp-includes/html-api/class-wp-html-span.php",
        "wp-includes/html-api/class-wp-html-text-replacement.php",
        "wp-includes/html-api/class-wp-html-decoder.php",
        "wp-includes/html-api/class-wp-html-doctype-info.php",
        "wp-includes/html-api/class-wp-html-unsupported-exception.php",
        "wp-includes/html-api/class-wp-html-tag-processor.php",
        "wp-includes/class-wp-locale.php",
        "wp-includes/class-wp-rewrite.php",
        "wp-includes/http.php",
        "wp-includes/load.php",
        "wp-includes/link-template.php",
        "wp-includes/general-template.php"
    };
    static final int PER_FAMILY = 2_000;
    /** About the run's size: 19,058 comparisons on 2026-12-07. */
    static final int MIN_COMPARISONS = 18_000;

    /** The families that must each compare at least {@link #PER_FAMILY} generated cases. */
    static final List<String> MAIN_FAMILIES = List.of("parse_url", "parse_str", "add_query_arg", "paginate_links");

    static final String HOME = "http://e.org";
    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    /** One oracle case: its input and what QuarkWord answers, as a PHP value text. */
    record UrlCase(String id, String aspect, ObjectNode input, Supplier<String> answer) {}

    @Test
    void matchesPhpAndWordPress() throws Exception {
        Path wordpress = WordPressSources.ensure(WordPressRelease.fromSystemProperty(), WORDPRESS_FILES);
        PhpOracle oracle = PhpOracle.create(wordpress);

        List<UrlCase> cases = new ArrayList<>();
        cases.addAll(handCases());
        cases.addAll(parseUrlCases());
        cases.addAll(parseStrCases());
        cases.addAll(encodingCases());
        cases.addAll(buildQueryCases());
        cases.addAll(addQueryArgCases());
        cases.addAll(removeQueryArgCases());
        cases.addAll(entityCases());
        cases.addAll(pagenumLinkCases());
        cases.addAll(paginateLinksCases());

        List<PhpOracle.Case> batch = new ArrayList<>();
        for (UrlCase c : cases) {
            batch.add(new PhpOracle.Case(c.id(), c.input()));
        }
        Map<String, JsonNode> results = oracle.run(DRIVER, batch);

        ParityRun run = new ParityRun("lib-php-url", ParitySkipList.load(SKIPS), FAILURES);
        Map<String, Integer> perFamily = new TreeMap<>();
        for (UrlCase c : cases) {
            JsonNode out = results.get(c.id());
            String expected = out == null || !out.has("value") ? "<no value: " + out + ">" : php(out.get("value"));
            String actual;
            try {
                actual = c.answer().get();
            } catch (RuntimeException e) {
                actual = "<threw " + e + ">";
            }
            run.compare(c.id(), c.aspect(), expected, actual);
            perFamily.merge(c.aspect(), 1, Integer::sum);
        }
        writeMismatches(run, cases);
        System.out.println("lib-php-url parity: " + cases.size() + " cases, " + run.comparisons() + " comparisons, "
                + run.mismatches().size() + " differences; per function " + perFamily);
        for (String family : MAIN_FAMILIES) {
            assertThat(perFamily.getOrDefault(family, 0))
                    .as("cases of %s", family)
                    .isGreaterThanOrEqualTo(PER_FAMILY);
        }
        run.assertParity(MIN_COMPARISONS);
    }

    private static void writeMismatches(ParityRun run, List<UrlCase> cases) throws IOException {
        Map<String, ObjectNode> inputs = new LinkedHashMap<>();
        cases.forEach(c -> inputs.put(c.id(), c.input()));
        StringBuilder out = new StringBuilder();
        for (ParityRun.Mismatch m : run.mismatches()) {
            out.append(m.caseId())
                    .append('\n')
                    .append("  in:  ")
                    .append(inputs.get(m.caseId()))
                    .append("\n  wp:  ")
                    .append(m.wordpress())
                    .append("\n  qw:  ")
                    .append(m.quarkword())
                    .append('\n');
        }
        Files.createDirectories(MISMATCHES.getParent());
        Files.writeString(MISMATCHES, out, StandardCharsets.UTF_8);
    }

    // ---- PHP values as text ---------------------------------------------------------------------------------------

    /** A typed tree from the driver as text. */
    static String php(JsonNode node) {
        return switch (PhpTree.type(node)) {
            case "null" -> "null";
            case "bool" -> node.get("v").asBoolean() ? "true" : "false";
            case "int" -> node.get("v").asText();
            case "string" -> quote(new String(PhpTree.bytes(node), StandardCharsets.ISO_8859_1));
            case "array" -> {
                StringBuilder out = new StringBuilder("[");
                for (JsonNode entry : node.get("e")) {
                    if (out.length() > 1) {
                        out.append(", ");
                    }
                    out.append(php(entry.get(0))).append(" => ").append(php(entry.get(1)));
                }
                yield out.append(']').toString();
            }
            default -> "<" + node + ">";
        };
    }

    /** A Java value (byte strings, maps, lists, parsed URLs) as the same text. */
    static String java(Object value) {
        if (value == null) {
            return "null";
        }
        if (value instanceof Boolean flag) {
            return flag.toString();
        }
        if (value instanceof Number number) {
            return number.toString();
        }
        if (value instanceof String text) {
            return quote(PhpUrls.raw(text));
        }
        if (value instanceof Optional<?> optional) {
            return optional.isEmpty() ? "false" : java(optional.get());
        }
        if (value instanceof ParsedUrl url) {
            Map<String, Object> parts = new LinkedHashMap<>();
            url.scheme().ifPresent(v -> parts.put("scheme", v));
            url.host().ifPresent(v -> parts.put("host", v));
            if (url.port().isPresent()) {
                parts.put("port", url.port().getAsInt());
            }
            url.user().ifPresent(v -> parts.put("user", v));
            url.pass().ifPresent(v -> parts.put("pass", v));
            url.path().ifPresent(v -> parts.put("path", v));
            url.query().ifPresent(v -> parts.put("query", v));
            url.fragment().ifPresent(v -> parts.put("fragment", v));
            return java(parts);
        }
        if (value instanceof List<?> list) {
            Map<String, Object> indexed = new LinkedHashMap<>();
            for (int i = 0; i < list.size(); i++) {
                indexed.put(Integer.toString(i), list.get(i));
            }
            return java(indexed);
        }
        if (value instanceof Map<?, ?> map) {
            StringBuilder out = new StringBuilder("[");
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (out.length() > 1) {
                    out.append(", ");
                }
                String key = (String) entry.getKey();
                out.append(QueryArgs.integerKey(key) != null ? key : quote(key))
                        .append(" => ")
                        .append(java(entry.getValue()));
            }
            return out.append(']').toString();
        }
        return "<" + value.getClass().getName() + ">";
    }

    private static String quote(String bytes) {
        StringBuilder out = new StringBuilder("\"");
        for (int i = 0; i < bytes.length(); i++) {
            char c = bytes.charAt(i);
            if (c < 0x20 || c >= 0x7F || c == '"' || c == '\\') {
                out.append(String.format("\\x%02X", (int) c));
            } else {
                out.append(c);
            }
        }
        return out.append('"').toString();
    }

    // ---- driver inputs --------------------------------------------------------------------------------------------

    static ObjectNode fn(String name) {
        return NODES.objectNode().put("fn", name);
    }

    /** A byte string as a typed tree. */
    static ObjectNode str(String bytes) {
        return PhpTree.string(PhpUrls.raw(bytes).getBytes(StandardCharsets.ISO_8859_1));
    }

    /** A Java value as a typed tree, with PHP's integer keys where a key is a decimal integer. */
    static ObjectNode tree(Object value) {
        if (value == null) {
            return PhpTree.nul();
        }
        if (value instanceof Boolean flag) {
            return PhpTree.bool(flag);
        }
        if (value instanceof Integer number) {
            return PhpTree.integer(number);
        }
        if (value instanceof String text) {
            return str(text);
        }
        if (value instanceof List<?> list) {
            List<PhpTree.Entry> entries = new ArrayList<>();
            for (int i = 0; i < list.size(); i++) {
                entries.add(new PhpTree.Entry(PhpTree.integer(i), tree(list.get(i))));
            }
            return PhpTree.array(entries);
        }
        Map<?, ?> map = (Map<?, ?>) value;
        List<PhpTree.Entry> entries = new ArrayList<>();
        map.forEach((key, item) -> {
            Long integer = QueryArgs.integerKey((String) key);
            entries.add(new PhpTree.Entry(integer != null ? PhpTree.integer(integer) : str((String) key), tree(item)));
        });
        return PhpTree.array(entries);
    }

    /** Java text values (nested ones too) as their UTF-8 byte strings, for the PHP side of a text API. */
    static Map<String, Object> utf8(Map<String, Object> map) {
        Map<String, Object> out = new LinkedHashMap<>();
        map.forEach((key, value) -> {
            Object converted = value;
            if (value instanceof Map<?, ?> nested) {
                @SuppressWarnings("unchecked")
                Map<String, Object> typed = (Map<String, Object>) nested;
                converted = utf8(typed);
            } else if (value instanceof String text) {
                converted = PhpUrls.bytes(text);
            }
            out.put(PhpUrls.bytes(key), converted);
        });
        return out;
    }

    // ---- generators -----------------------------------------------------------------------------------------------

    @SafeVarargs
    static <T> T pick(RandomGenerator random, T... options) {
        return options[random.nextInt(options.length)];
    }

    /** {@code min} to {@code max} pieces from {@code pieces}, joined. */
    static String pieces(RandomGenerator random, int min, int max, String... pieces) {
        int count = min + random.nextInt(max - min + 1);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < count; i++) {
            out.append(pieces[random.nextInt(pieces.length)]);
        }
        return out.toString();
    }

    static final String[] URL_PIECES = {
        "http",
        "HTTP",
        "https",
        "file",
        "mailto",
        "a",
        "a.b",
        "a+b",
        "1a",
        "-x",
        "x y",
        "\u00C3\u00A9",
        ":",
        ":",
        "//",
        "//",
        "///",
        "/",
        "/",
        "@",
        ":@",
        "u:p@",
        "[::1]",
        "[",
        "]",
        "host",
        "h.example",
        "80",
        "8080",
        "65535",
        "65536",
        "000080",
        "123456",
        " 80",
        "+80",
        "-0",
        "-1",
        "x9",
        "?",
        "?",
        "#",
        "#",
        "&",
        "=",
        "a=b",
        "%41",
        "%zz",
        "\u0000",
        "\t",
        "\n",
        "\u007F",
        "\u0080",
        "\u00FF",
        "..",
        "index.php",
        "c:",
        "~",
        "\\",
        " ",
        "\u00C3",
        "0",
        "00000",
        "0x",
        "\u000B"
    };

    static Gen<String> urls() {
        return random -> {
            if (random.nextInt(3) == 0) {
                return pieces(random, 0, 10, URL_PIECES);
            }
            StringBuilder url = new StringBuilder();
            url.append(pick(random, "", "http:", "HTTPS:", "file:", "a+b.c-d:", "1:", "x y:", "mailto:", ":", "h:"));
            url.append(pick(random, "", "//", "//", "/", "///", "////"));
            if (random.nextInt(3) == 0) {
                url.append(pick(random, "u", "", "u:p", ":p", "u:", "a@b", "u:p:q", "\u0001"))
                        .append('@');
            }
            url.append(pick(random, "", "h", "ex.com", "EX.COM", "[::1]", "[::1", "::1]", "h\u0002x", "é", "h:"));
            if (random.nextInt(3) == 0) {
                url.append(':')
                        .append(pick(
                                random, "", "0", "80", "65535", "65536", "123456", " 8", "+8", "-0", "-8", "8x", "x",
                                "\t9", "00080", "1/2"));
            }
            url.append(pick(random, "", "/", "/a/b", "/a b", "/c:/x", "x", "/?", "/x?y?z", "/a#b", "/\u0003"));
            if (random.nextInt(2) == 0) {
                url.append('?').append(pick(random, "", "a=1", "a=1&b", "x?y", "#", "q\u0004"));
            }
            if (random.nextInt(3) == 0) {
                url.append('#').append(pick(random, "", "f", "a?b", "#", "f\u007F"));
            }
            return url.toString();
        };
    }

    static final String[] NAMES = {
        "a",
        "a",
        "b",
        "a b",
        " a",
        "  a",
        ".x",
        "x.y",
        "0",
        "5",
        "-5",
        "05",
        "-0",
        "9223372036854775807",
        "9223372036854775808",
        "1e3",
        "GLOBALS",
        "this",
        "%C3%A9",
        "%00",
        "a%00b",
        "%5B",
        "%5D",
        "a+b",
        "",
        "%20a"
    };
    static final String[] BRACKETS = {
        "[]",
        "[]",
        "[x]",
        "[0]",
        "[5]",
        "[05]",
        "[-1]",
        "[",
        "]",
        "[[",
        "[a b]",
        "[a.b]",
        "[%5D]",
        "[]z",
        "[x]y",
        "[9223372036854775807]",
        "[ 1]",
        "%5B%5D",
        "%5Bk%5D",
        "[ ]",
        "[\t]",
        "[\u000B]",
        "[  ]",
        "[ x]",
        "[%0C]",
        "[%0D]",
        "[%0A]"
    };
    static final String[] VALUES = {"", "1", "a+b", "%20", "%zz", "%E2%98%83", "=", "%00", "x=y", "a%26b", "\u00E9"};

    static Gen<String> queries() {
        return random -> {
            int pairs = random.nextInt(50) == 0 ? 990 + random.nextInt(30) : random.nextInt(7);
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < pairs; i++) {
                if (i > 0) {
                    out.append(random.nextInt(8) == 0 ? "&&" : "&");
                }
                out.append(pick(random, NAMES));
                int depth = random.nextInt(30) == 0 ? 60 + random.nextInt(10) : random.nextInt(4);
                for (int d = 0; d < depth; d++) {
                    out.append(depth > 10 ? pick(random, "[x]", "[]") : pick(random, BRACKETS));
                }
                if (random.nextInt(5) != 0) {
                    out.append('=').append(pick(random, VALUES));
                }
            }
            if (random.nextInt(40) == 0) {
                out.insert(random.nextInt(out.length() + 1), '\u0000');
            }
            return out.toString();
        };
    }

    static Gen<String> uris() {
        return random -> {
            if (random.nextInt(6) == 0) {
                return queries().next(random);
            }
            StringBuilder uri = new StringBuilder();
            uri.append(pick(random, "", "", "http://", "https://", "HTTPS://", "hTTp://", "ftp://", "//", "http:/"));
            uri.append(pick(random, "", "h", "ex.com", "EX.com:8080"));
            uri.append(pick(random, "", "/", "/a/b", "/a b", "/\u00C3\u00A9", "/?", "/x?y?z", "/a=b", "/javascript:x"));
            if (random.nextInt(3) != 0) {
                uri.append('?').append(queries().next(random));
            }
            if (random.nextInt(3) == 0) {
                uri.append(pick(random, "#", "#f", "#a?b=c", "#?", "#=&"));
            }
            return uri.toString();
        };
    }

    /** Argument values as a caller passes them: text, null, false, true, numbers and nested arrays. */
    static Object argValue(RandomGenerator random, int depth) {
        return switch (random.nextInt(depth > 1 ? 8 : 10)) {
            case 0 -> null;
            case 1 -> false;
            case 2 -> true;
            case 3 -> random.nextInt(-3, 20);
            case 8, 9 -> argMap(random, depth + 1);
            default -> pick(random, "", "0", "1", "a b", "x&y", "\u00C3\u00A9", "=", "?", "%20", "a#b", "v=", "=\n");
        };
    }

    static Map<String, Object> argMap(RandomGenerator random, int depth) {
        Map<String, Object> map = new LinkedHashMap<>();
        int size = random.nextInt(depth == 0 ? 5 : 3);
        for (int i = 0; i < size; i++) {
            map.put(
                    pick(random, "a", "b", "x", "p", "0", "5", "05", "", "a[b]", "a b", "q", "query-1-page", "cst"),
                    argValue(random, depth));
        }
        return map;
    }

    // ---- families -------------------------------------------------------------------------------------------------

    static List<UrlCase> parseUrlCases() {
        List<UrlCase> cases = new ArrayList<>();
        List<String> urls = GeneratedCases.sample(urls(), "20261207-parse_url", PER_FAMILY + 1_000);
        for (int i = 0; i < urls.size(); i++) {
            String url = urls.get(i);
            cases.add(new UrlCase(
                    "parse_url/" + i,
                    "parse_url",
                    fn("parse_url").set("url", str(url)),
                    () -> java(PhpUrls.parseUrl(url))));
        }
        return cases;
    }

    static List<UrlCase> parseStrCases() {
        List<UrlCase> cases = new ArrayList<>();
        List<String> queries = GeneratedCases.sample(queries(), "20261207-parse_str", PER_FAMILY + 1_000);
        for (int i = 0; i < queries.size(); i++) {
            String query = queries.get(i);
            cases.add(new UrlCase(
                    "parse_str/" + i,
                    "parse_str",
                    fn("parse_str").set("query", str(query)),
                    () -> java(PhpUrls.parseStr(query))));
        }
        return cases;
    }

    static List<UrlCase> encodingCases() {
        List<UrlCase> cases = new ArrayList<>();
        Gen<String> texts = random -> {
            StringBuilder out = new StringBuilder();
            int length = random.nextInt(12);
            for (int i = 0; i < length; i++) {
                out.append(
                        random.nextInt(3) == 0
                                ? pick(random, "%", "%4", "%41", "%zz", "%E2%98%83", "+", "%2B", "%%", "%0")
                                : String.valueOf((char) random.nextInt(256)));
            }
            return out.toString();
        };
        List<String> texts2 = GeneratedCases.sample(texts, "20261207-encoding", PER_FAMILY);
        String[] functions = {"urlencode", "rawurlencode", "urldecode", "rawurldecode"};
        for (int i = 0; i < texts2.size(); i++) {
            String text = texts2.get(i);
            String function = functions[i % 4];
            cases.add(new UrlCase(
                    function + "/" + i,
                    function,
                    fn(function).set("text", str(text)),
                    () -> java(
                            switch (function) {
                                case "urlencode" -> PhpUrls.urlencode(text);
                                case "rawurlencode" -> PhpUrls.rawurlencode(text);
                                case "urldecode" -> PhpUrls.urldecode(text);
                                default -> PhpUrls.rawurldecode(text);
                            })));
        }
        return cases;
    }

    static List<UrlCase> buildQueryCases() {
        List<UrlCase> cases = new ArrayList<>();
        List<Map<String, Object>> data =
                GeneratedCases.sample(random -> argMap(random, 0), "20261207-build_query", 1_000);
        for (int i = 0; i < data.size(); i++) {
            Map<String, Object> map = data.get(i);
            cases.add(new UrlCase(
                    "build_query/" + i,
                    "build_query",
                    fn("build_query").set("data", tree(map)),
                    () -> java(PhpUrls.buildQuery(map))));
        }
        return cases;
    }

    static List<UrlCase> addQueryArgCases() {
        List<UrlCase> cases = new ArrayList<>();
        List<String> uris = GeneratedCases.sample(uris(), "20261207-add_query_arg-uri", PER_FAMILY + 1_000);
        List<Map<String, Object>> args =
                GeneratedCases.sample(random -> argMap(random, 0), "20261207-add_query_arg-args", PER_FAMILY + 1_000);
        for (int i = 0; i < uris.size(); i++) {
            String uri = uris.get(i);
            Map<String, Object> map = args.get(i);
            if (i % 3 == 2) {
                String key = map.isEmpty() ? "k" : map.keySet().iterator().next();
                Object raw = map.isEmpty() ? "v" : map.get(key);
                String value = raw instanceof String text ? text : null;
                cases.add(new UrlCase(
                        "add_query_arg/key/" + i,
                        "add_query_arg",
                        fn("add_query_arg")
                                .<ObjectNode>set("key", str(key))
                                .<ObjectNode>set("value", tree(value))
                                .set("uri", str(uri)),
                        () -> java(PhpUrls.addQueryArg(key, value, uri))));
            } else {
                cases.add(new UrlCase(
                        "add_query_arg/array/" + i,
                        "add_query_arg",
                        fn("add_query_arg").<ObjectNode>set("args", tree(map)).set("uri", str(uri)),
                        () -> java(PhpUrls.addQueryArg(map, uri))));
            }
        }
        return cases;
    }

    static List<UrlCase> removeQueryArgCases() {
        List<UrlCase> cases = new ArrayList<>();
        List<String> uris = GeneratedCases.sample(uris(), "20261207-remove_query_arg", 1_000);
        List<List<String>> keys = GeneratedCases.sample(
                random -> {
                    List<String> list = new ArrayList<>();
                    int count = 1 + random.nextInt(3);
                    for (int i = 0; i < count; i++) {
                        list.add(pick(random, "a", "b", "x", "0", "5", "a b", "a_b", "", "a[b]", "paged"));
                    }
                    return list;
                },
                "20261207-remove_query_arg-keys",
                1_000);
        for (int i = 0; i < uris.size(); i++) {
            String uri = uris.get(i);
            List<String> list = keys.get(i);
            cases.add(new UrlCase(
                    "remove_query_arg/" + i,
                    "remove_query_arg",
                    fn("remove_query_arg").<ObjectNode>set("keys", tree(list)).set("uri", str(uri)),
                    () -> java(PhpUrls.removeQueryArg(list, uri))));
        }
        return cases;
    }

    static List<UrlCase> entityCases() {
        List<UrlCase> cases = new ArrayList<>();
        Gen<String> texts = random -> pieces(
                random,
                0,
                8,
                "&",
                "&amp;",
                "&AMP;",
                "&lt",
                "&#",
                "&#x",
                "&#38;",
                "&#x26;",
                "&#0;",
                "&#x0x41;",
                "&#xD800;",
                "&#xFFFE;",
                "&#1114111;",
                "&#1114112;",
                "&#99999999999999999999;",
                "&nbsp;",
                "&apos;",
                "&quot;",
                "&#039;",
                "&#39;",
                "&hellip;",
                "&bogus;",
                "&a;",
                ";",
                "a",
                "\u00C3\u00A9",
                "&#X41;",
                "&#65",
                "&euro;",
                "&Alpha;",
                "&alpha;",
                "&ALPHA;",
                "&#x1F600;",
                "&#9;",
                "&#13;",
                "&#x7F;",
                "&#x9F;",
                "&#xFDD0;",
                "&#8;",
                "&#0065;",
                "&#x;",
                "&#;",
                "&;",
                "&&lt;");
        List<String> list = GeneratedCases.sample(texts, "20261207-html_entity_decode", PER_FAMILY);
        for (int i = 0; i < list.size(); i++) {
            String text = list.get(i);
            cases.add(new UrlCase(
                    "html_entity_decode/" + i,
                    "html_entity_decode",
                    fn("html_entity_decode").set("text", str(text)),
                    () -> java(HtmlEntities.decode(PhpUrls.raw(text)))));
        }
        return cases;
    }

    static final String[] HOMES = {
        "http://e.org", "http://e.org/", "https://e.org/blog", "http://e.org/Blog/", "http://e.org:8080/a/b"
    };
    static final String[] STRUCTURES = {
        "",
        "",
        "/%postname%/",
        "/%postname%/",
        "/%year%/%postname%",
        "/index.php/%postname%/",
        "index.php",
        "/indexXphp/%postname%/",
        "0",
        "/%category%/%postname%.html",
        "//index.php/%postname%"
    };

    /** A request URI for {@code home}: its path in any case or none, segments, a query, rarely a line feed. */
    static String requestUri(RandomGenerator random, String home) {
        String homePath = PhpUrls.parseUrl(home).flatMap(ParsedUrl::path).orElse("");
        StringBuilder uri = new StringBuilder(pick(random, homePath, homePath, homePath.toUpperCase(), "", "/"));
        uri.append(pieces(
                random,
                0,
                4,
                "/",
                "x",
                "x/",
                "page/2",
                "page/2/",
                "/page/10/",
                "mypage/3",
                "page/",
                "page/a",
                "index.php",
                "INDEX.PHP/",
                "0",
                "0/",
                "%20",
                "é",
                "a b",
                "//"));
        if (random.nextInt(3) != 0) {
            uri.append('?')
                    .append(pieces(
                            random,
                            0,
                            3,
                            "paged=3&",
                            "paged[]=1&",
                            "a=1&",
                            "x=a b&",
                            "?",
                            "b=%20&",
                            "c[d]=e&",
                            "&",
                            "s=o&foo=bar&",
                            "p=1"));
        }
        if (random.nextInt(40) == 0) {
            uri.append(pick(random, "\n", "?a\n", "\nb"));
        }
        return uri.toString();
    }

    static List<UrlCase> pagenumLinkCases() {
        List<UrlCase> cases = new ArrayList<>();
        record Input(String home, String uri, String structure, int page, boolean escape) {}
        List<Input> inputs = GeneratedCases.sample(
                random -> {
                    String home = pick(random, HOMES);
                    return new Input(
                            home,
                            requestUri(random, home),
                            pick(random, STRUCTURES),
                            pick(random, -1, 0, 1, 1, 2, 3, 10, 1000),
                            random.nextInt(4) != 0);
                },
                "20261207-get_pagenum_link",
                PER_FAMILY);
        for (int i = 0; i < inputs.size(); i++) {
            Input in = inputs.get(i);
            ObjectNode node = site(fn("get_pagenum_link"), in.home(), in.uri(), in.structure())
                    .put("page", in.page())
                    .put("escape", in.escape());
            cases.add(new UrlCase(
                    "get_pagenum_link/" + i,
                    "get_pagenum_link",
                    node,
                    () -> java(PhpUrls.bytes(
                            PagenumLinks.link(in.home(), in.uri(), in.structure(), in.page(), in.escape())))));
        }
        return cases;
    }

    static ObjectNode site(ObjectNode node, String home, String uri, String structure) {
        node.put("home", home);
        node.set("request_uri", str(PhpUrls.bytes(uri)));
        node.put("permalink_structure", structure);
        return node;
    }

    static List<UrlCase> paginateLinksCases() {
        List<UrlCase> cases = new ArrayList<>();
        record Input(String home, String uri, String structure, Map<String, Object> args) {}
        List<Input> inputs = GeneratedCases.sample(
                random -> {
                    String home = pick(random, HOMES);
                    Map<String, Object> args = new LinkedHashMap<>();
                    if (random.nextInt(10) < 7) {
                        args.put(
                                "base",
                                pick(
                                        random,
                                        "%_%",
                                        "http://e.org/%_%",
                                        "http://e.org/x/%_%#y",
                                        "/a%_%/%#%",
                                        "%_%?q=1"));
                        args.put(
                                "format",
                                pick(
                                        random,
                                        "?paged=%#%",
                                        "page/%#%/",
                                        "?query-1-page=%#%",
                                        "&p=%#%",
                                        "%#%",
                                        "?a=%#%&b=%#%",
                                        "?x=1?y=%#%"));
                    }
                    args.put("total", pick(random, -1, 0, 1, 2, 3, 4, 5, 11, 20, 100, 1001));
                    args.put("current", pick(random, -1, 0, 1, 2, 3, 5, 6, 10, 11, 12, 1000, 99_999));
                    if (random.nextBoolean()) {
                        args.put("end_size", pick(random, -1, 0, 1, 2, 3));
                    }
                    if (random.nextBoolean()) {
                        args.put("mid_size", pick(random, -1, 0, 1, 2, 5));
                    }
                    if (random.nextInt(4) == 0) {
                        args.put("show_all", random.nextBoolean());
                    }
                    if (random.nextInt(3) == 0) {
                        args.put("prev_next", random.nextBoolean());
                    }
                    if (random.nextInt(4) == 0) {
                        args.put("prev_text", pick(random, "&lt;", "Prev", ""));
                        args.put("next_text", pick(random, "&gt;", "Next", ""));
                    }
                    args.put("type", pick(random, "plain", "plain", "list", "array", "array", "other"));
                    if (random.nextInt(3) == 0) {
                        Map<String, Object> add = argMap(random, 1);
                        add.values().removeIf(v -> v == null || v instanceof Boolean || v instanceof Integer);
                        args.put("add_args", add);
                    }
                    if (random.nextInt(4) == 0) {
                        args.put("add_fragment", pick(random, "#f", "#a b", "?x"));
                    }
                    if (random.nextInt(4) == 0) {
                        args.put("before_page_number", pick(random, "<b>", "Page "));
                        args.put("after_page_number", pick(random, "</b>", "."));
                    }
                    if (random.nextInt(4) == 0) {
                        args.put("aria_current", pick(random, "step", "a\"b<", "", "page"));
                    }
                    return new Input(home, requestUri(random, home), pick(random, STRUCTURES), args);
                },
                "20261207-paginate_links",
                PER_FAMILY);
        for (int i = 0; i < inputs.size(); i++) {
            Input in = inputs.get(i);
            ObjectNode node = site(fn("paginate_links"), in.home(), in.uri(), in.structure());
            node.set("args", tree(utf8(in.args())));
            cases.add(new UrlCase(
                    "paginate_links/" + i,
                    "paginate_links",
                    node,
                    () -> paginate(in.home(), in.uri(), in.structure(), in.args())));
        }
        return cases;
    }

    /** QuarkWord's paginate_links for the driver's arguments, as a PHP value. */
    @SuppressWarnings("unchecked")
    static String paginate(String home, String uri, String structure, Map<String, Object> args) {
        String pagenumLink = PagenumLinks.link(home, uri, structure, 1, true);
        int total = (Integer) args.get("total");
        int current = (Integer) args.get("current");
        PaginateArgs p = args.containsKey("base")
                ? PaginateArgs.defaults((String) args.get("base"), (String) args.get("format"), total, current)
                        .withPagenumLink(pagenumLink)
                : PaginateArgs.forRequest(pagenumLink, structure, total, current);
        if (args.containsKey("end_size")) {
            p = p.withEndSize((Integer) args.get("end_size"));
        }
        if (args.containsKey("mid_size")) {
            p = p.withMidSize((Integer) args.get("mid_size"));
        }
        if (args.containsKey("show_all")) {
            p = p.withShowAll((Boolean) args.get("show_all"));
        }
        if (args.containsKey("prev_next")) {
            p = p.withPrevNext((Boolean) args.get("prev_next"));
        }
        if (args.containsKey("prev_text")) {
            p = p.withPrevText((String) args.get("prev_text")).withNextText((String) args.get("next_text"));
        }
        p = p.withType((String) args.get("type"));
        if (args.containsKey("add_args")) {
            p = p.withAddArgs((Map<String, Object>) args.get("add_args"));
        }
        if (args.containsKey("add_fragment")) {
            p = p.withAddFragment((String) args.get("add_fragment"));
        }
        if (args.containsKey("before_page_number")) {
            p = p.withBeforePageNumber((String) args.get("before_page_number"))
                    .withAfterPageNumber((String) args.get("after_page_number"));
        }
        if (args.containsKey("aria_current")) {
            p = p.withAriaCurrent((String) args.get("aria_current"));
        }
        if (p.type().equals("array")) {
            List<String> pages = PaginateLinks.pages(p);
            return pages.isEmpty()
                    ? "null"
                    : java(pages.stream().map(PhpUrls::bytes).toList());
        }
        String html = PaginateLinks.render(p);
        return html.isEmpty() ? "null" : java(PhpUrls.bytes(html));
    }

    // ---- hand cases -----------------------------------------------------------------------------------------------

    static List<UrlCase> handCases() {
        List<UrlCase> cases = new ArrayList<>();
        int n = 0;
        for (String url : List.of(
                "HTTP://Ex.com/a",
                "http://u:p@h:1/x?q#f",
                "file:///c:/x",
                "file:///x",
                "file://h/x",
                "a.com:80",
                ":80",
                ":",
                "//",
                "http://[::1]:8080/x",
                "http://[::1]",
                "x:",
                "mailto:a@b",
                "a:65536",
                "a:123456/x",
                "http://h:/x",
                "http://h: 80/x",
                "http://h:+80/",
                "http://h:-0/",
                "",
                "/xa:80",
                "/xa:80?q",
                "/xa:80#q",
                "a b#:80",
                "a b:80/x#y",
                "8080....\u00C3\u00A9#]:8080")) {
            cases.add(new UrlCase(
                    "hand/parse_url/" + n++,
                    "parse_url",
                    fn("parse_url").set("url", str(url)),
                    () -> java(PhpUrls.parseUrl(url))));
        }
        for (String query : List.of(
                "a[b=1",
                "a[b.c[d e=1",
                "a=%00b",
                "a%00b=1&c=2",
                "a\u0000b=1&c=2",
                "a[x][y=1",
                "a[x]z=1",
                "a" + "[".repeat(100) + "=1",
                "a[]=1&a=s&a[]=2",
                "0[a]=1&5=x",
                "a[ ]=x",
                "a[]=1&a[ ]=2&a[%09]=3&a[x][%0D]=4",
                "a[  ]=1&a[ x]=2",
                "a[\u000B]=1&a[\f]=2&a[\r][\n]=3")) {
            cases.add(new UrlCase(
                    "hand/parse_str/" + n++,
                    "parse_str",
                    fn("parse_str").set("query", str(query)),
                    () -> java(PhpUrls.parseStr(query))));
        }
        String[][] keyForms = {
            {"a", "b", ""},
            {"a", "b", "?"},
            {"a", "b", "/x#f"},
            {"a", "b", "HTTP://EX.com/x"},
            {"query-1-page", "1", "/?x=\"><script>a</script>&y='z&query-1-page=2"},
            {"query-1-page", "3", "/javascript:alert(1)/?query-1-page=2"},
            {"a", "x=\n", "/"},
            {"a", "", "/?b=#"}
        };
        for (String[] form : keyForms) {
            cases.add(new UrlCase(
                    "hand/add_query_arg/" + n++,
                    "add_query_arg",
                    fn("add_query_arg")
                            .<ObjectNode>set("key", str(form[0]))
                            .<ObjectNode>set("value", str(form[1]))
                            .set("uri", str(form[2])),
                    () -> java(PhpUrls.addQueryArg(form[0], form[1], form[2]))));
        }
        String[][] requests = {
            {"http://example.org", "/?rest_route=/wp/v2/block-renderer/qwt/p4&context=edit", ""},
            {"http://example.org", "/wp-json/wp/v2/block-renderer/qwt/p4?context=edit", "/%postname%/"},
            {
                "http://example.org",
                "/wp-json/wp/v2/block-renderer/qwt/p4?context=edit&attributes%5Ba%5D=1&post_id=5",
                "/%postname%/"
            },
            {"http://e.org/blog", "/BLOG/index.php/page/3/?paged=2", "/index.php/%postname%/"},
            {"http://e.org", "/0/page/2", "/%postname%"}
        };
        for (String[] request : requests) {
            for (int page : new int[] {1, 2}) {
                cases.add(new UrlCase(
                        "hand/get_pagenum_link/" + n++,
                        "get_pagenum_link",
                        site(fn("get_pagenum_link"), request[0], request[1], request[2])
                                .put("page", page)
                                .put("escape", true),
                        () -> java(PhpUrls.bytes(PagenumLinks.link(request[0], request[1], request[2], page, true)))));
            }
        }
        // the query-pagination-numbers forms: the fake argument, and paged in the request replacing it
        Map<String, Object> numbers = new LinkedHashMap<>();
        numbers.put("base", "%_%");
        numbers.put("format", "?query-1-page=%#%");
        numbers.put("total", 4);
        numbers.put("current", 2);
        numbers.put("prev_next", false);
        numbers.put("type", "plain");
        numbers.put("add_args", Map.of("cst", ""));
        for (String uri : List.of("/?query-1-page=2", "/?x=1&query-1-page=2", "/category/news/?x=1&query-2-page=2")) {
            cases.add(new UrlCase(
                    "hand/paginate_links/" + n++,
                    "paginate_links",
                    site(fn("paginate_links"), HOME, uri, "").set("args", tree(utf8(numbers))),
                    () -> paginate(HOME, uri, "", numbers)));
        }
        Map<String, Object> paged = new LinkedHashMap<>(numbers);
        paged.put("add_args", Map.of("paged", "3"));
        String q45 = "/?foo=b%20ar&paged=3&query-1-page=2";
        cases.add(new UrlCase(
                "hand/paginate_links/" + n++,
                "paginate_links",
                site(fn("paginate_links"), HOME, q45, "").set("args", tree(utf8(paged))),
                () -> paginate(HOME, q45, "", paged)));
        // sizes past the total print what sizes equal to the total print; a million pages print only their window
        int[][] sizes = {
            {7, 4, Integer.MAX_VALUE, Integer.MAX_VALUE},
            {7, 4, 7, 7},
            {7, 4, Integer.MAX_VALUE, 0},
            {7, 1, 1, Integer.MAX_VALUE},
            {7, 9, Integer.MAX_VALUE, Integer.MAX_VALUE},
            {1_000_000, 500_000, 3, 3},
            {1_000_000, 2_000_000, 3, 3}
        };
        for (int[] size : sizes) {
            Map<String, Object> sized = new LinkedHashMap<>();
            sized.put("base", "%_%");
            sized.put("format", "?paged=%#%");
            sized.put("total", size[0]);
            sized.put("current", size[1]);
            sized.put("end_size", size[2]);
            sized.put("mid_size", size[3]);
            sized.put("prev_next", false);
            sized.put("type", "plain");
            cases.add(new UrlCase(
                    "hand/paginate_links/" + n++,
                    "paginate_links",
                    site(fn("paginate_links"), HOME, "/", "").set("args", tree(utf8(sized))),
                    () -> paginate(HOME, "/", "", sized)));
        }
        return cases;
    }
}
