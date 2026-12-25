package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * WordPress's {@code sanitize_title} for tests: a table of WordPress's answers, filled before a run from the driver's
 * {@code sanitize_title} over every text the run's cases hold. A text the table was not given throws, so a missing
 * text fails loudly instead of being guessed.
 */
final class PhpSanitizeTitle implements UnaryOperator<String> {

    private final Map<String, String> answers;

    private PhpSanitizeTitle(Map<String, String> answers) {
        this.answers = Map.copyOf(answers);
    }

    /** The CSS units and one title, with WordPress's answers recorded once from the driver. */
    static PhpSanitizeTitle ascii() {
        Map<String, String> known = new LinkedHashMap<>();
        for (String unit : List.of("rem", "px", "em", "vw", "vh")) {
            known.put(unit, unit);
        }
        known.put("%", "");
        known.put("Rem Units", "rem-units");
        return new PhpSanitizeTitle(known);
    }

    /** WordPress's answers for {@code texts}, from one php run on the session. */
    static PhpSanitizeTitle fromPhp(ParityCases.Session session, Collection<String> texts)
            throws IOException, InterruptedException {
        List<ParityCases.ParityCase> cases = new ArrayList<>();
        List<String> distinct = new ArrayList<>(new LinkedHashSet<>(texts));
        for (int i = 0; i < distinct.size(); i++) {
            cases.add(new ParityCases.ParityCase(
                    "sanitize-title-" + i,
                    "sanitize_title",
                    JsonNodeFactory.instance.objectNode().put("text", distinct.get(i)),
                    session));
        }
        Map<String, ParityCases.Answer> answers = ParityCases.run(cases);
        Map<String, String> known = new LinkedHashMap<>();
        for (int i = 0; i < distinct.size(); i++) {
            known.put(
                    distinct.get(i), answers.get("sanitize-title-" + i).value().asText());
        }
        return new PhpSanitizeTitle(known);
    }

    @Override
    public String apply(String text) {
        String answer = answers.get(text);
        if (answer == null) {
            throw new IllegalStateException("no WordPress answer for sanitize_title(\"" + text + "\")");
        }
        return answer;
    }
}
