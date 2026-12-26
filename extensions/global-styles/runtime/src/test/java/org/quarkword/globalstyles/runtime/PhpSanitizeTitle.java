package org.quarkword.globalstyles.runtime;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * WordPress's {@code sanitize_title} for the parity tests: a table of WordPress's answers, filled before a run from the
 * driver's {@code sanitize_title} over every text the run's documents hold where WordPress calls it (spacing scale
 * units). A text the table was not given throws, so a missing text fails loudly instead of being guessed.
 */
final class PhpSanitizeTitle implements UnaryOperator<String> {

    private final Map<String, String> answers;

    private PhpSanitizeTitle(Map<String, String> answers) {
        this.answers = Map.copyOf(answers);
    }

    /** WordPress's answers for {@code texts}, from one php run. */
    static PhpSanitizeTitle fromPhp(Collection<String> texts) throws IOException, InterruptedException {
        List<String> distinct = new ArrayList<>(new LinkedHashSet<>(texts));
        List<ParitySessions.Case> cases = new ArrayList<>();
        for (int i = 0; i < distinct.size(); i++) {
            ParitySessions.Case c = ParitySessions.Case.of("sanitize-title-" + i, "sanitize_title");
            c.in().put("text", distinct.get(i));
            cases.add(c);
        }
        ParitySessions.Answers answers =
                ParitySessions.run(new ParitySessions.Session("sanitize-title", "qwgs-block", null, null, null), cases);
        Map<String, String> known = new LinkedHashMap<>();
        for (int i = 0; i < distinct.size(); i++) {
            known.put(distinct.get(i), answers.value("sanitize-title-" + i).asText());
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
