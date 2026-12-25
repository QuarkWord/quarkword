package org.quarkword.lib.wpthemejson;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Named parity checks of the origin builders: each case's answer from WordPress (one php process per session) equals
 * the library's answer through {@link Functions#ours}. The theme contexts are those of the origin cases of
 * {@link ThemeJsonParityTest}.
 */
final class OriginsParity {

    private OriginsParity() {}

    /** Cases of one theme context, with what {@code get_theme_support} answers there asked from php first. */
    static List<ParityCases.ParityCase> cases(
            ThemeJsonParityTest.OriginContext context, Map<String, ObjectNode> casesByFn) throws Exception {
        ParityCases.ParityCase first = new ParityCases.ParityCase(
                context.id() + "-supports", "supports_settings", context.args(), context.session());
        JsonNode support =
                ParityCases.run(List.of(first)).get(first.id()).value().path("support");
        List<ParityCases.ParityCase> out = new ArrayList<>();
        casesByFn.forEach((id, in) -> {
            ObjectNode args = context.args().deepCopy();
            args.set("supportValues", support);
            args.setAll(in);
            out.add(new ParityCases.ParityCase(
                    context.id() + "-" + id, in.path("fn").asText(), args, context.session()));
        });
        return out;
    }

    /** Arguments of one case: its driver function and its own arguments. */
    static ObjectNode call(String fn, Object... keyValues) {
        ObjectNode in = PhpArrays.NODES.objectNode().put("fn", fn);
        for (int i = 0; i < keyValues.length; i += 2) {
            Object v = keyValues[i + 1];
            if (v instanceof Boolean b) {
                in.put((String) keyValues[i], b);
            } else {
                in.put((String) keyValues[i], String.valueOf(v));
            }
        }
        return in;
    }

    /** Runs the cases and asserts each answer equals WordPress's; returns the library's answers by case id. */
    static Map<String, JsonNode> assertMatch(List<ParityCases.ParityCase> cases) throws Exception {
        Map<String, ParityCases.Answer> answers = ParityCases.run(cases);
        Map<String, ThemeJsonEnvironment> environments = new HashMap<>();
        Map<String, JsonNode> ours = new LinkedHashMap<>();
        for (ParityCases.ParityCase c : cases) {
            ThemeJsonEnvironment environment = environments.get(c.session().key());
            if (environment == null) {
                environment = ParityCases.environment(c.session(), PhpSanitizeTitle.ascii())
                        .withLimits(UserDataLimits.none());
                environments.put(c.session().key(), environment);
            }
            JsonNode answer = Functions.ours(c.fn(), c.in(), environment);
            assertThat(Functions.comparable(answer))
                    .as(c.id())
                    .isEqualTo(Functions.comparable(answers.get(c.id()).value()));
            ours.put(c.id(), answer);
        }
        return ours;
    }

    /** One case per argument set. */
    static Map<String, ObjectNode> calls(Object... idsAndCalls) {
        Map<String, ObjectNode> out = new LinkedHashMap<>();
        for (int i = 0; i < idsAndCalls.length; i += 2) {
            out.put((String) idsAndCalls[i], (ObjectNode) idsAndCalls[i + 1]);
        }
        return out;
    }
}
