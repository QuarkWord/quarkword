package org.quarkword.lib.wpthemejson;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Objects;

/** CSS rules as WordPress's {@code to_ruleset} writes them. */
final class Rulesets {

    private Rulesets() {}

    /** One declaration: a property name and its value as PHP holds it (text, a number, or anything else). */
    record Declaration(String name, JsonNode value) {
        Declaration {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(value, "value");
        }

        static Declaration of(String name, String value) {
            return new Declaration(name, PhpArrays.NODES.textNode(value));
        }
    }

    /**
     * {@code to_ruleset}: {@code selector{name: value;name: value;}}, a colon and one space after each name and a
     * semicolon after each value, without spaces or line breaks; numbers as PHP's string cast writes them; a value
     * that is neither text nor a number is left out; no declarations give {@code ""} (declarations that are all left
     * out still give the braces). Nothing is escaped or checked.
     */
    static String toRuleset(String selector, List<Declaration> declarations) {
        if (declarations.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder(selector).append('{');
        for (Declaration d : declarations) {
            JsonNode value = d.value();
            if (value.isTextual() || value.isNumber()) {
                out.append(d.name())
                        .append(": ")
                        .append(PhpArrays.toPhpString(value))
                        .append(';');
            }
        }
        return out.append('}').toString();
    }
}
