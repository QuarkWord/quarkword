package org.quarkword.lib.wpkses;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.quarkword.testing.gen.Gens;
import org.quarkword.testing.wporacle.GeneratedCases;
import org.quarkword.testing.wporacle.OracleJson;
import org.quarkword.testing.wporacle.ParityRun;
import org.quarkword.testing.wporacle.ParitySkipList;
import org.quarkword.testing.wporacle.PhpOracle;
import org.quarkword.testing.wporacle.WordPressRelease;
import org.quarkword.testing.wporacle.WordPressSources;

/**
 * Compares {@link Emails#sanitizeEmail} with WordPress 7.1.3's {@code sanitize_email}, and {@link Emails#isEmail} of
 * the result with {@code is_email}: hand-written addresses and generated text of address characters, '@', dots,
 * hyphens, white space, markup, quotes and multibyte letters. Active only with {@code -Pwp-parity}.
 */
@EnabledIfSystemProperty(named = "wp.version", matches = ".+")
class EmailsParityTest {

    static final Path DRIVER = Path.of("src/test/php/email-driver.php");

    /** About half of what a run compares (2,846 at the time of writing). */
    static final int MIN_COMPARISONS = 1_400;

    @Test
    void matchesWordPress() throws Exception {
        Path sources = WordPressSources.ensure(WordPressRelease.fromSystemProperty(), "wp-includes/formatting.php");
        PhpOracle oracle = PhpOracle.create(sources);
        ParityRun run = new ParityRun(
                "wp-kses-emails", ParitySkipList.empty(), Path.of("target/wp-parity-emails-failures.json"));
        List<String> texts = new ArrayList<>(List.of(
                " user@example.com",
                "<user@example.com>",
                "user@example.com\n",
                "us er@example.com",
                "user@@example.com",
                "user@exa_mple.com",
                "x@-ex.test",
                "x@ex.test.",
                "x@ex.test-",
                "x@éx.test",
                "u\"x@ex.test",
                "x@ex.test<script>",
                ".x@ex.test",
                "u'x@ex.test",
                "u&s@example.com",
                "x@ex..test",
                "x@ex",
                "a@b.c",
                "ÿ@ex.test",
                "",
                "@ex.test",
                "@a@ex.test",
                "a\n@b.co",
                "a@b.c\n",
                "a@\t.b.c.\t",
                "a@...b...c",
                "a@b. .c",
                "a@--.b.c",
                "ééé",
                "a@" + "b.".repeat(2_000) + "c",
                "a".repeat(5_000) + "@b.co"));
        texts.addAll(GeneratedCases.sample(Gens.strings("ab.@-_ \t\n<>\"'&é日+!", 0, 24), "20261209-emails", 1_200));
        texts.addAll(GeneratedCases.sample(Gens.strings("a.@-", 4, 16), "20261209-emails-short", 200));
        List<PhpOracle.Case> cases = new ArrayList<>();
        for (int i = 0; i < texts.size(); i++) {
            cases.add(new PhpOracle.Case(
                    "e" + i, OracleJson.MAPPER.createObjectNode().put("text", texts.get(i))));
        }
        Map<String, JsonNode> out = oracle.run(DRIVER, cases);
        for (int i = 0; i < texts.size(); i++) {
            JsonNode wordpress = out.get("e" + i);
            String sanitized = Emails.sanitizeEmail(texts.get(i));
            run.compare("e" + i, "sanitize_email", wordpress.get("sanitized").asText(), sanitized);
            run.compare("e" + i, "is_email", wordpress.get("valid").asBoolean(), Emails.isEmail(sanitized));
        }
        System.out.println("wp-kses email parity: " + cases.size() + " cases, " + run.comparisons() + " comparisons, "
                + run.mismatches().size() + " differences");
        run.assertParity(MIN_COMPARISONS);
        assertThat(run.comparisons()).isGreaterThanOrEqualTo(MIN_COMPARISONS);
    }
}
