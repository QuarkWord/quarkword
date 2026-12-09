package org.quarkword.persistence.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.BooleanNode;
import com.fasterxml.jackson.databind.node.DoubleNode;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.LongNode;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.quarkword.core.runtime.PhpValues;
import org.quarkword.testing.gen.Gens;
import org.quarkword.testing.wporacle.GeneratedCases;
import org.quarkword.testing.wporacle.OracleJson;
import org.quarkword.testing.wporacle.ParityRun;
import org.quarkword.testing.wporacle.ParitySkipList;
import org.quarkword.testing.wporacle.PhpOracle;
import org.quarkword.testing.wporacle.WordPressRelease;
import org.quarkword.testing.wporacle.WordPressSources;

/**
 * Compares {@link OptionSanitizing} with WordPress 7.1.3's {@code sanitize_option}, with WordPress's default filters
 * loaded, for every option {@code sanitize_option} has a rule for: hostile text for every rule that works on text
 * (tags, scripts, entities, quotes, NUL, lone '<', percent octets, multibyte text, 10,000 characters), numbers,
 * numeric text, booleans, null and arrays for the integer, status, zone and language rules, addresses, URLs, lists and
 * permalink structures, and {@code default_role} against three role tables. A value WordPress refuses answers the
 * stored value. Applying WordPress's filter to its own result is compared too: it changes nothing.
 * Active only with {@code -Pwp-parity}.
 */
@EnabledIfSystemProperty(named = "wp.version", matches = ".+")
class OptionSaveParityTest {

    static final Path DRIVER = Path.of("src/test/php/save-driver.php");
    static final Path SKIPS = Path.of("src/test/resources/wp-parity-save-skip.txt");
    static final Path FAILURES = Path.of("target/wp-parity-option-save-failures.json");

    static final String[] WORDPRESS_FILES = {
        "wp-includes/default-filters.php",
        "wp-includes/functions.php",
        "wp-includes/load.php",
        "wp-includes/http.php",
        "wp-includes/compat.php",
        "wp-includes/formatting.php",
        "wp-includes/class-wp-token-map.php",
        "wp-includes/html-api/class-wp-html-attribute-token.php",
        "wp-includes/html-api/class-wp-html-span.php",
        "wp-includes/html-api/class-wp-html-text-replacement.php",
        "wp-includes/html-api/class-wp-html-decoder.php",
        "wp-includes/html-api/class-wp-html-doctype-info.php",
        "wp-includes/html-api/class-wp-html-unsupported-exception.php",
        "wp-includes/html-api/class-wp-html-tag-processor.php",
        "wp-includes/html-api/html5-named-character-references.php",
        "wp-includes/kses.php",
        "wp-includes/class-wp-block-parser-block.php",
        "wp-includes/class-wp-block-parser-frame.php",
        "wp-includes/class-wp-block-parser.php",
        "wp-includes/blocks.php",
        "wp-includes/class-wp-error.php"
    };

    static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    /** The stored value every case starts from, which a refusal answers. */
    static final String STORED = "qw-stored-value";

    /** The options whose rule works on text: every text input is written to each. */
    static final List<String> TEXT_OPTIONS = List.of(
            "blogname",
            "blogdescription",
            "date_format",
            "time_format",
            "mailserver_url",
            "mailserver_login",
            "mailserver_pass",
            "upload_path",
            "blog_charset",
            "permalink_structure",
            "category_base",
            "tag_base",
            "moderation_keys",
            "disallowed_keys",
            "ping_sites",
            "illegal_names",
            "banned_email_domains",
            "gmt_offset");

    /** The role tables the {@code default_role} cases run with. */
    static final List<String> ABSOLUTE_INTEGER_OPTIONS = List.of(
            "thumbnail_size_w",
            "thumbnail_size_h",
            "medium_size_w",
            "medium_size_h",
            "medium_large_size_w",
            "medium_large_size_h",
            "large_size_w",
            "large_size_h",
            "mailserver_port",
            "comment_max_links",
            "page_on_front",
            "page_for_posts",
            "rss_excerpt_length",
            "default_category",
            "default_email_category",
            "default_link_category",
            "close_comments_days_old",
            "comments_per_page",
            "thread_comments_depth",
            "users_can_register",
            "start_of_week",
            "site_icon",
            "fileupload_maxk");

    static final List<List<String>> ROLE_TABLES =
            List.of(List.of(), List.of("administrator", "editor", "subscriber"), List.of("editor"));

    /** About half of what a run compares (12,998 at the time of writing). */
    static final int MIN_COMPARISONS = 6_450;

    @Test
    void matchesWordPress() throws Exception {
        Path sources = WordPressSources.ensure(WordPressRelease.fromSystemProperty(), WORDPRESS_FILES);
        PhpOracle oracle = PhpOracle.create(sources);
        ParityRun run = new ParityRun("persistence-option-save", ParitySkipList.load(SKIPS), FAILURES);

        List<String> texts = new ArrayList<>(List.of(
                "<script>x</script>A & \"B\"",
                "A & B <i>\"x\" 'y' &amp;",
                "  Tom's  <b>x</b> é &amp; &nbsp; &foo; \n",
                "&#150; &#x96; &#0; &#xD800; &#65536; &AMP; &;",
                "a <b",
                "a<b c>d",
                "<",
                "x <3 y",
                "\u0000a\u0000",
                "a\\b \\\" \\'",
                "%41%zz%",
                "<!-- c -->F j, Y",
                "<p onclick=\"x()\">g:i a</p>",
                "日本 😀 <b>é</b>",
                "",
                "0",
                " ",
                "x".repeat(10_000),
                "<b>".repeat(2_000) + "&".repeat(2_000)));
        String alphabet = "aZ09 _.-@<>/&;%#'\"!\n\r\t\u0000\\=" + "éß日€";
        texts.addAll(GeneratedCases.sample(Gens.strings(alphabet, 0, 40), "20261208-option-save-text", 450));
        texts.addAll(GeneratedCases.sample(
                Gens.strings("<>/&;#bscript pi\"'=x", 0, 60), "20261208-option-save-markup", 150));

        List<PhpOracle.Case> cases = new ArrayList<>();
        List<Object[]> compared = new ArrayList<>();
        for (int i = 0; i < texts.size(); i++) {
            for (String option : TEXT_OPTIONS) {
                String id = option + "-" + i;
                cases.add(new PhpOracle.Case(id, sanitize(option, TextNode.valueOf(texts.get(i)))));
                compared.add(new Object[] {id, option, TextNode.valueOf(texts.get(i)), List.of()});
            }
            cases.add(new PhpOracle.Case("twice-" + i, op("esc_html_twice").put("text", texts.get(i))));
        }
        for (Map.Entry<String, List<JsonNode>> family : values().entrySet()) {
            int n = 0;
            for (JsonNode value : family.getValue()) {
                String id = family.getKey() + "-v" + n++;
                cases.add(new PhpOracle.Case(id, sanitize(family.getKey(), value)));
                compared.add(new Object[] {id, family.getKey(), value, List.of()});
            }
        }
        int r = 0;
        for (List<String> roles : ROLE_TABLES) {
            for (String role : List.of("editor", "subscriber", "nope", "", "0", "Editor")) {
                String id = "default_role-r" + r++;
                ObjectNode in = sanitize("default_role", TextNode.valueOf(role));
                roles.forEach(in.putArray("roles")::add);
                cases.add(new PhpOracle.Case(id, in));
                compared.add(new Object[] {id, "default_role", TextNode.valueOf(role), roles});
            }
        }
        Map<String, JsonNode> out = oracle.run(DRIVER, cases);

        for (Object[] row : compared) {
            String id = (String) row[0];
            String option = (String) row[1];
            JsonNode value = (JsonNode) row[2];
            @SuppressWarnings("unchecked")
            List<String> roles = (List<String>) row[3];
            JsonNode wordpress = out.get(id);
            run.compare(
                    id,
                    "sanitize_option:" + option,
                    typed(wordpress.get("type").asText(), wordpress.get("value")),
                    quarkword(OptionSanitizing.stored(option, value, roles::contains)));
        }
        for (int i = 0; i < texts.size(); i++) {
            TextNode text = TextNode.valueOf(texts.get(i));
            JsonNode once = OptionSanitizing.stored("blogname", text).orElseThrow();
            boolean idempotent =
                    OptionSanitizing.stored("blogname", once).orElseThrow().equals(once);
            run.compare(
                    "twice-" + i,
                    "sanitize_option twice",
                    out.get("twice-" + i).get("value").asBoolean(),
                    idempotent);
        }
        System.out.println("persistence option save parity: " + cases.size() + " cases, " + run.comparisons()
                + " comparisons, " + run.mismatches().size() + " differences");
        run.assertParity(MIN_COMPARISONS);
        assertThat(run.comparisons()).isGreaterThanOrEqualTo(MIN_COMPARISONS);
    }

    /** The other options' values: numbers, numeric text, statuses, zones, languages, addresses, URLs and lists. */
    private static Map<String, List<JsonNode>> values() {
        List<JsonNode> numbers = new ArrayList<>();
        for (long number : new long[] {0, 1, -1, -2, 9, -7, 1000, -1000, Integer.MAX_VALUE, -2147483649L}) {
            numbers.add(number == (int) number ? IntNode.valueOf((int) number) : LongNode.valueOf(number));
        }
        numbers.add(LongNode.valueOf(Long.MIN_VALUE));
        numbers.addAll(List.of(
                DoubleNode.valueOf(-2.7),
                DoubleNode.valueOf(3.5),
                DoubleNode.valueOf(5.7),
                DoubleNode.valueOf(-9.3e18),
                DoubleNode.valueOf(1e20),
                BooleanNode.TRUE,
                BooleanNode.FALSE,
                NullNode.getInstance(),
                NODES.arrayNode(),
                NODES.arrayNode().add(1)));
        numbers.addAll(texts(
                "12",
                "-5",
                "0",
                "",
                "12abc",
                " 7",
                "abc",
                "-0",
                "1e3",
                "-1",
                "9223372036854775808",
                "1e30",
                "5.9",
                "Tom & Jerry",
                "0x1A",
                " 1e3 "));
        List<JsonNode> empties = List.of(
                BooleanNode.FALSE,
                NullNode.getInstance(),
                IntNode.valueOf(0),
                DoubleNode.valueOf(0.0),
                DoubleNode.valueOf(-0.0),
                IntNode.valueOf(1),
                BooleanNode.TRUE,
                NODES.arrayNode(),
                NODES.arrayNode().add(""),
                NODES.objectNode().put("a", "b"));
        List<JsonNode> statuses = new ArrayList<>(texts("0", "", "open", "closed", "x", " 0", "00", "0.0"));
        statuses.addAll(empties);
        List<JsonNode> zones = new ArrayList<>(texts(
                "",
                "0",
                "UTC",
                "Etc/UTC",
                "GMT",
                "EST5EDT",
                "US/Eastern",
                "Europe/Kiev",
                "Europe/Kyiv",
                "Europe/Paris",
                "America/New_York",
                "Asia/Calcutta",
                "europe/paris",
                " Europe/Paris",
                "Europe/Paris ",
                "UTC+2",
                "SystemV/EST5",
                "Mars/Base",
                "EST",
                "MST",
                "HST",
                "ROC",
                "GMT+0",
                "GMT-0",
                "Factory",
                "<b>UTC</b>",
                "0.0"));
        zones.addAll(empties);
        List<JsonNode> languages = new ArrayList<>(texts("", "0", "en_US", "fr_FR", "<b>", "0.0"));
        languages.addAll(empties);
        List<JsonNode> emails = texts(
                "x@example.com",
                "b..c@example.com",
                "a@b",
                "nope",
                "",
                " x@example.com",
                "<x@example.com>",
                "x@example.com\n",
                " user@example.com",
                "<user@example.com>",
                "us er@example.com",
                "user@@example.com",
                "user@exa_mple.com",
                "x@-ex.test",
                "x@ex.test.",
                "x@ex.test-",
                "x@\u00e9x.test",
                "u\"x@ex.test",
                "x@ex.test<script>",
                ".x@ex.test",
                "u'x@ex.test",
                "u&s@example.com",
                "x@ex..test",
                "x@ex",
                "a@b.c",
                "\u00ff@ex.test",
                "@ex.test",
                "@a@ex.test");
        List<JsonNode> urls = texts(
                "http://Example.test/a/",
                "x.test",
                " http://y.test ",
                "HTTP://z.test",
                "https://b.test/?q=a b&c=<d>",
                "",
                "/rel",
                "javascript:alert(1)",
                "ftp://x.test",
                "http://a.test/<script>",
                "https://\u00e9.test/\u65e5",
                "see http://x.test",
                "http://\nx");
        List<JsonNode> charsets = List.of(
                TextNode.valueOf("UTF-8"),
                IntNode.valueOf(5),
                NullNode.getInstance(),
                BooleanNode.TRUE,
                NODES.arrayNode().add("a"));
        List<JsonNode> publics = new ArrayList<>(texts("1", "0", "abc", "-1", "2"));
        publics.addAll(empties);
        List<JsonNode> offsets = new ArrayList<>(texts(
                "12abc", "1e3", "-5.5", "+5", "a:b", "", "1:30", "5 ", " 5", "1-2", "1.2.3", "e5", "--1..2", "1e20",
                " 1e3 "));
        offsets.addAll(List.of(
                IntNode.valueOf(5),
                DoubleNode.valueOf(5.5),
                DoubleNode.valueOf(1e20),
                DoubleNode.valueOf(-0.5),
                BooleanNode.TRUE,
                NullNode.getInstance(),
                NODES.arrayNode()));
        List<JsonNode> lists = new ArrayList<>(texts(
                "a b  c",
                "",
                "0 a",
                "0 0",
                "a\n0\nb",
                "ex.test\nbad..test\n-a.test\nb_c.test\n  ok.test  \na--b.test"));
        lists.addAll(List.of(
                NODES.arrayNode().add("x").add(" y ").add(""),
                NODES.arrayNode().add(" a ").add(0).add("0").add(5),
                NODES.arrayNode().add("a.test").add("b..c"),
                NODES.objectNode().put("k", " v "),
                NullNode.getInstance(),
                IntNode.valueOf(5)));
        List<JsonNode> keys = texts("a\n b \na\n\nc ", "", "x\r\ny", "0\na\n0", "a\na\nb\na");
        List<JsonNode> pings = texts(
                "http://a.test\n  \nhttp://b.test/<x>\n\njavascript:alert(1)\nftp://c", "", " x ", "0\nhttp://a.test");
        List<JsonNode> structures = texts(
                "/%postname%/",
                "http://x/%year%/", "/%%/", "/%a/b%/", "%a%", "/a%b%", "/%year%/%monthnum%/", "a<b", "/topics/");
        Map<String, List<JsonNode>> families = new LinkedHashMap<>();
        for (String option : ABSOLUTE_INTEGER_OPTIONS) {
            families.put(option, numbers);
        }
        families.put("posts_per_page", numbers);
        families.put("posts_per_rss", numbers);
        families.put("blog_public", publics);
        families.put("default_comment_status", statuses);
        families.put("default_ping_status", statuses);
        families.put("timezone_string", zones);
        families.put("WPLANG", languages);
        families.put("admin_email", emails);
        families.put("new_admin_email", emails);
        families.put("siteurl", urls);
        families.put("home", urls);
        families.put("blog_charset", charsets);
        families.put("gmt_offset", offsets);
        families.put("illegal_names", lists);
        families.put("limited_email_domains", lists);
        families.put("banned_email_domains", lists);
        families.put("moderation_keys", keys);
        families.put("disallowed_keys", keys);
        families.put("ping_sites", pings);
        families.put("permalink_structure", structures);
        families.put("category_base", structures);
        families.put("tag_base", structures);
        families.put("show_on_front", texts("posts", "page", "<b>x</b>"));
        families.put("site_logo", List.of(IntNode.valueOf(-5), TextNode.valueOf("<b>")));
        return families;
    }

    private static List<JsonNode> texts(String... texts) {
        List<JsonNode> nodes = new ArrayList<>();
        for (String text : texts) {
            nodes.add(TextNode.valueOf(text));
        }
        return nodes;
    }

    /** QuarkWord's answer as PHP's type and value; a refusal answers the stored value, as WordPress does. */
    private static String quarkword(Optional<JsonNode> stored) {
        if (stored.isEmpty()) {
            return typed("string", TextNode.valueOf(STORED));
        }
        JsonNode value = stored.get();
        String type = value.isTextual()
                ? "string"
                : value.isIntegralNumber()
                        ? "integer"
                        : value.isNumber()
                                ? "double"
                                : value.isBoolean() ? "boolean" : value.isNull() ? "NULL" : "array";
        return typed(type, value);
    }

    /** A value as PHP's type and, for scalars, PHP's text of it; for arrays, their JSON. */
    private static String typed(String type, JsonNode value) {
        if (value.isContainerNode() || value.isBoolean() || value.isNull()) {
            return type + ":" + value;
        }
        return type + ":" + PhpValues.toPhpString(value);
    }

    private static ObjectNode sanitize(String option, JsonNode value) {
        ObjectNode in = op("sanitize_option").put("option", option).put("stored", STORED);
        in.set("value", value);
        return in;
    }

    private static ObjectNode op(String op) {
        return OracleJson.MAPPER.createObjectNode().put("op", op);
    }
}
