package org.quarkword.security.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.quarkword.lib.wpkses.KsesContext;
import org.quarkword.testing.gen.Gens;
import org.quarkword.testing.gen.Properties;
import org.quarkword.testing.wporacle.GeneratedCases;
import org.quarkword.testing.wporacle.OracleJson;
import org.quarkword.testing.wporacle.ParityRun;
import org.quarkword.testing.wporacle.ParitySkipList;
import org.quarkword.testing.wporacle.PhpOracle;
import org.quarkword.testing.wporacle.WordPressRelease;
import org.quarkword.testing.wporacle.WordPressSources;

/**
 * Compares the save filters of user names with WordPress 7.1.3, with WordPress's default filters loaded:
 * {@code sanitize_user_field} for the display, first and last name ({@link UserNames#savedName},
 * {@link UserNames#storedDisplayName}), and the display name {@code wp_insert_user} derives for a new user from the
 * first and last name ({@link UserNames#displayName}). Hostile text: tags, scripts, entities, quotes, NUL, lone '<',
 * percent octets, backslashes, multibyte text and long runs. Active only with {@code -Pwp-parity}.
 */
@EnabledIfSystemProperty(named = "wp.version", matches = ".+")
class UserSaveParityTest {

    static final Path DRIVER = Path.of("src/test/php/save-driver.php");
    static final Path SKIPS = Path.of("src/test/resources/wp-parity-save-skip.txt");
    static final Path FAILURES = Path.of("target/wp-parity-user-save-failures.json");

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
        "wp-includes/user.php"
    };

    static final Map<String, KsesContext> FIELDS = Map.of(
            "display_name", UserNames.DISPLAY_NAME,
            "first_name", UserNames.FIRST_NAME,
            "last_name", UserNames.LAST_NAME);

    /** About half of what a run compares (3,088 at the time of writing). */
    static final int MIN_COMPARISONS = 1_500;

    @Test
    void matchesWordPress() throws Exception {
        Path sources = WordPressSources.ensure(WordPressRelease.fromSystemProperty(), WORDPRESS_FILES);
        PhpOracle oracle = PhpOracle.create(sources);
        ParityRun run = new ParityRun("security-user-save", ParitySkipList.load(SKIPS), FAILURES);

        List<String> texts = new ArrayList<>(List.of(
                "<script>x</script>A & \"B\"",
                "<script>x</script>Ann",
                "Tom & Jerry",
                "Alice &amp; Co <b>bold</b>",
                "&lt;b&gt; &#150; &#0; &foo; &AMP; &;",
                "a <b",
                "a<b c>d",
                "<",
                "x <3 y",
                "\u0000a\u0000",
                "Al\\ice \\\" O'Hara",
                "100%25 %41b %zz",
                "<!-- c -->Ann",
                "<p onclick=\"x()\">Ann</p>",
                "日本 😀 <b>é</b>",
                "  Ann \t\n Lee  ",
                "",
                "0",
                " 0 ",
                " ",
                "x".repeat(240),
                "<b>".repeat(300) + "&".repeat(300)));
        String alphabet = "aZ09 _.-@<>/&;%#'\"!\n\r\t\u0000\\=" + "éß日€";
        texts.addAll(GeneratedCases.sample(Gens.strings(alphabet, 0, 40), "20261208-user-save-text", 450));
        texts.addAll(
                GeneratedCases.sample(Gens.strings("<>/&;#bscript pi\"'=x", 0, 60), "20261208-user-save-markup", 150));

        List<PhpOracle.Case> cases = new ArrayList<>();
        for (int i = 0; i < texts.size(); i++) {
            for (String field : FIELDS.keySet()) {
                cases.add(new PhpOracle.Case(
                        field + "-" + i,
                        op("sanitize_user_field").put("field", field).put("text", texts.get(i))));
            }
        }
        RandomGenerator random = Properties.random(Properties.seedOf("20261208-user-save-derived"));
        List<String[]> derived = new ArrayList<>();
        for (int i = 0; i < 600; i++) {
            String first = random.nextInt(4) == 0 ? "" : texts.get(random.nextInt(texts.size()));
            String last = random.nextInt(4) == 0 ? "" : texts.get(random.nextInt(texts.size()));
            derived.add(new String[] {first, last});
            cases.add(new PhpOracle.Case(
                    "derived-" + i,
                    op("display_name")
                            .put("display", "")
                            .put("first", first)
                            .put("last", last)
                            .put("login", "user" + i)));
        }
        Map<String, JsonNode> out = oracle.run(DRIVER, cases);

        for (int i = 0; i < texts.size(); i++) {
            String text = texts.get(i);
            for (Map.Entry<String, KsesContext> field : FIELDS.entrySet()) {
                String id = field.getKey() + "-" + i;
                run.compare(
                        id,
                        "sanitize_user_field:" + field.getKey(),
                        out.get(id).get("value").asText(),
                        UserNames.savedName(text, field.getValue()));
            }
            run.compare(
                    "display_name-" + i,
                    "stored display name",
                    cut(out.get("display_name-" + i).get("value").asText()),
                    UserNames.storedDisplayName(text));
        }
        for (int i = 0; i < derived.size(); i++) {
            String[] names = derived.get(i);
            run.compare(
                    "derived-" + i,
                    "wp_insert_user display_name",
                    cut(out.get("derived-" + i).get("value").asText()),
                    UserNames.displayName(
                            Optional.of(names[0]), Optional.of(names[1]), Optional.of("user" + i), "subject"));
        }
        System.out.println("security user save parity: " + cases.size() + " cases, " + run.comparisons()
                + " comparisons, " + run.mismatches().size() + " differences");
        run.assertParity(MIN_COMPARISONS);
        assertThat(run.comparisons()).isGreaterThanOrEqualTo(MIN_COMPARISONS);
    }

    /**
     * WordPress's value as the profile column holds it: a display name longer than 250 characters is cut there, where
     * WordPress's database refuses the user (README, D27).
     */
    private static String cut(String text) {
        if (text.codePointCount(0, text.length()) <= UserNames.MAX_DISPLAY_NAME) {
            return text;
        }
        return text.substring(0, text.offsetByCodePoints(0, UserNames.MAX_DISPLAY_NAME));
    }

    private static ObjectNode op(String op) {
        return OracleJson.MAPPER.createObjectNode().put("op", op);
    }
}
