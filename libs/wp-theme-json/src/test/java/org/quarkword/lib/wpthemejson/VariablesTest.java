package org.quarkword.lib.wpthemejson;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.quarkword.testing.wporacle.OracleJson;

/**
 * The {@code resolve-variables} transform of {@code wp_get_global_styles}. Unit tests run on own values; the parity
 * method ({@code -Pwp-parity}) compares whole merged styles with WordPress.
 */
class VariablesTest {

    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    /** What each text resolves to when the base colour is {@code #eee}, spacing 10 {@code 4px} and x {@code a b}. */
    private static final Map<String, String> RESOLVED = new LinkedHashMap<>();

    static {
        RESOLVED.put("var(--wp--preset--color--base)", "#eee");
        RESOLVED.put("1px solid var(--wp--preset--color--base)", "1px solid #eee");
        RESOLVED.put("var(--wp--preset--color--missing, red)", "var(--wp--preset--color--missing, red)");
        RESOLVED.put(
                "var(--wp--preset--color--missing,var(--wp--preset--color--base))",
                "var(--wp--preset--color--missing,#eee)");
        RESOLVED.put(
                "var(--wp--preset--color--missing, var(--wp--preset--color--base))",
                "var(--wp--preset--color--missing, #eee)");
        RESOLVED.put("calc(var(--wp--preset--spacing--10) * 2)", "calc(4px * 2)");
        RESOLVED.put("var( --wp--preset--color--base )", "var( --wp--preset--color--base )");
        RESOLVED.put("var(--wp--preset--color--base", "var(--wp--preset--color--base");
        RESOLVED.put("var(--wp--preset--color--base, )", "#eee");
        RESOLVED.put("x var(--wp--preset--color--base) var(--wp--preset--color--base)", "x #eee #eee");
        RESOLVED.put("var(--wp--preset--color--base,red)", "#eee");
        RESOLVED.put("var(--wp--preset--color--base)\tx)", "#eee\tx)");
        RESOLVED.put("var(--a\n)", "var(--a\n)");
        RESOLVED.put("var(--wp--custom--x)", "a b");
        RESOLVED.put("var()", "var()");
        RESOLVED.put("var(,)", "var(,)");
        RESOLVED.put("var(--wp--preset--color--base, red, blue)", "var(--wp--preset--color--base, red, blue)");
        RESOLVED.put("var(--wp--preset--color--base ,red)", "var(--wp--preset--color--base ,red)");
        RESOLVED.put("VAR(--wp--preset--color--base)", "VAR(--wp--preset--color--base)");
        RESOLVED.put("var(--wp--preset--color--base)var(--wp--preset--color--black)", "#eee");
        RESOLVED.put(
                "red, var(--wp--preset--color--missing,red) red", "red, var(--wp--preset--color--missing,red) red");
    }

    @Test
    void ha47ReferencesAsWordPressReadsThem() {
        Map<String, String> values = Map.of(
                "var(--wp--preset--color--base)", "#eee",
                "var(--wp--preset--spacing--10)", "4px",
                "var(--wp--custom--x)", "a b");
        RESOLVED.forEach((in, out) -> {
            String resolved = Variables.resolve(in, values);
            assertThat(resolved == null ? in : resolved).as(in).isEqualTo(out);
        });
        // each reference is applied again, also where a value brought the reference back
        assertThat(Variables.resolve(
                        "var(--wp--custom--a) var(--wp--custom--a)",
                        Map.of("var(--wp--custom--a)", "var(--wp--custom--a)x")))
                .isEqualTo("var(--wp--custom--a)xx var(--wp--custom--a)xx");
    }

    @Test
    void ha47LaterOriginsWinAndOtherValuesStay() {
        ThemeJson theme = SheetFixtures.document("{\"version\":3,\"settings\":{\"color\":{\"palette\":"
                + "[{\"slug\":\"base\",\"color\":\"#fff\",\"name\":\"B\"}]},\"custom\":{\"t\":true,\"lineHeight\":"
                + "{\"body\":1.6}}},\"styles\":{\"color\":{\"text\":\"var(--wp--preset--color--base)\"},"
                + "\"typography\":{\"lineHeight\":\"var(--wp--custom--line-height--body)\"},"
                + "\"outline\":{\"color\":\"var(--wp--custom--t)\"},\"spacing\":{\"blockGap\":2}}}");
        ThemeJson user = SheetFixtures.ENVIRONMENT.create(
                SheetFixtures.json("{\"version\":3,\"settings\":{\"color\":{\"palette\":"
                        + "[{\"slug\":\"base\",\"color\":\"#eee\",\"name\":\"B\"}]}}}"),
                Origin.CUSTOM);
        JsonNode styles = Variables.resolveStyles(theme.merge(user));
        assertThat(styles.path("color").path("text").asText()).isEqualTo("#eee");
        assertThat(styles.path("typography").path("lineHeight").asText()).isEqualTo("1.6");
        assertThat(styles.path("outline").path("color").asText()).isEqualTo("1");
        assertThat(styles.path("spacing").path("blockGap").isIntegralNumber()).isTrue();
        // the document is not changed
        assertThat(theme.rawData().path("styles").path("color").path("text").asText())
                .isEqualTo("var(--wp--preset--color--base)");
        assertThat(Variables.resolveStyles(SheetFixtures.document("{\"version\":3}")))
                .isEqualTo(NODES.objectNode());
    }

    /**
     * The merged styles of the own full theme, alone and with user styles holding every reference form above in root
     * and block positions over user presets and custom values, equal WordPress's {@code wp_get_global_styles()} with
     * the {@code resolve-variables} transform.
     */
    @Test
    @EnabledIfSystemProperty(named = "wp.version", matches = ".+")
    void ha47ResolveVariables() throws Exception {
        List<String> values = new ArrayList<>(RESOLVED.keySet());
        values.addAll(List.of(
                "var(--wp--preset--color--base) var(--wp--preset--color--black)",
                "var(--wp--preset--color--black, var(--wp--preset--color--base)) red",
                "var(--wp--preset--font-size--medium)",
                "var(--wp--preset--duotone--ink)",
                "var(--wp--preset--color--brand-primary)",
                "var(--wp--preset--color--brandPrimary)",
                "var(--wp--custom--arr)",
                "var(--wp--custom--t)"));
        String[][] slots = {
            {"color", "text"},
            {"color", "background"},
            {"border", "color"},
            {"outline", "color"},
            {"typography", "fontSize"},
            {"typography", "lineHeight"},
            {"typography", "letterSpacing"},
            {"spacing", "padding", "top"},
            {"spacing", "padding", "right"},
            {"spacing", "padding", "bottom"},
            {"spacing", "padding", "left"},
            {"spacing", "margin", "top"},
            {"spacing", "margin", "bottom"},
            {"spacing", "blockGap"}
        };
        List<String> contents = new ArrayList<>();
        contents.add(null);
        for (int from = 0; from < values.size(); from += 2 * slots.length) {
            ObjectNode user = NODES.objectNode().put("version", 3).put("isGlobalStylesUserThemeJSON", true);
            ObjectNode settings = user.putObject("settings");
            settings.putObject("custom")
                    .put("x", "a b")
                    .put("t", true)
                    .putArray("arr")
                    .add(1)
                    .add(2);
            settings.putObject("color")
                    .putObject("palette")
                    .putArray("custom")
                    .addObject()
                    .put("slug", "base")
                    .put("color", "#eee")
                    .put("name", "b");
            ObjectNode styles = user.putObject("styles");
            for (int i = from; i < Math.min(values.size(), from + 2 * slots.length); i++) {
                int k = i - from;
                ObjectNode at = k < slots.length ? styles : child(child(styles, "blocks"), "core/group");
                String[] slot = slots[k % slots.length];
                for (int j = 0; j < slot.length - 1; j++) {
                    at = child(at, slot[j]);
                }
                at.put(slot[slot.length - 1], values.get(i));
            }
            contents.add(OracleJson.MAPPER.writeValueAsString(user));
        }
        List<ParityCases.ParityCase> cases = new ArrayList<>();
        List<ThemeJsonEnvironment> environments = new ArrayList<>();
        List<ObjectNode> inputs = new ArrayList<>();
        for (String content : contents) {
            ParityCases.Session session = ParityCases.Session.of("qwtj-full").withUserContent(content);
            ObjectNode in = NODES.objectNode().put("stylesheet", "qwtj-full").put("template", "qwtj-full");
            in.put("userContent", content);
            cases.add(new ParityCases.ParityCase("resolve-" + cases.size(), "resolve_vars", in, session));
            environments.add(
                    ParityCases.environment(session, PhpSanitizeTitle.ascii()).withLimits(UserDataLimits.none()));
            inputs.add(in);
        }
        Map<String, ParityCases.Answer> answers = ParityCases.run(cases);
        for (int i = 0; i < cases.size(); i++) {
            JsonNode ours = Functions.ours("resolve_vars", inputs.get(i), environments.get(i));
            assertThat(Functions.comparable(ours))
                    .as(cases.get(i).id())
                    .isEqualTo(
                            Functions.comparable(answers.get(cases.get(i).id()).value()));
        }
        assertThat(cases).hasSize(3);
    }

    /**
     * Values of 60,000 references resolve in time linear in the value, where a replacement by the same text or a
     * search already shown absent would scan the whole value again: unknown references, distinct unknown names, and a
     * known reference repeated with a value that holds a reference itself.
     */
    @Test
    void hostileReferencesAreLinear() {
        Map<String, String> values = Map.of("var(--wp--custom--a)", "var(--wp--preset--color--b)");
        String unknown = "var(--nope) ".repeat(60_000);
        assertThat(HostileInputTest.boundedByOutput(
                        "60,000 unknown references", unknown.length(), () -> resolved(unknown, values)))
                .isEqualTo(unknown);
        StringBuilder names = new StringBuilder();
        for (int i = 0; i < 60_000; i++) {
            names.append("var(--nope-").append(i).append(") ");
        }
        String distinct = names.toString();
        assertThat(HostileInputTest.boundedByOutput(
                        "60,000 distinct unknown references", distinct.length(), () -> resolved(distinct, values)))
                .isEqualTo(distinct);
        String known = "var(--wp--custom--a) ".repeat(60_000);
        assertThat(HostileInputTest.boundedByOutput(
                        "60,000 known references", known.length(), () -> resolved(known, values)))
                .isEqualTo("var(--wp--preset--color--b) ".repeat(60_000));
    }

    /** The value resolved, or the value itself when it holds no reference. */
    private static String resolved(String value, Map<String, String> values) {
        String out = Variables.resolve(value, values);
        return out == null ? value : out;
    }

    private static ObjectNode child(ObjectNode parent, String key) {
        return parent.has(key) ? (ObjectNode) parent.get(key) : parent.putObject(key);
    }
}
